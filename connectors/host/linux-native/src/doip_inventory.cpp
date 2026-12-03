#include "doip_session.hpp"
#include <set>
namespace cd::doip {
namespace {
using V=json::Value;using Object=V::Object;using Array=V::Array;
void require(bool ok,const char* why){if(!ok)throw Error(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
}
V inventory_ecus(const Route& input,std::span<const std::uint16_t> requested,const Discovery& discovery_input,
    const StreamFactory& factory,bool obd,InventoryTrace target_trace,InventoryProgress progress){
    // Freeze the scope before callbacks: progress and trace observers may
    // update their UI state, but not the selected targets or route.
    require(requested.size()>=1&&requested.size()<=16,"Invalid ECU inventory scope");
    const Route base=input;
    const Discovery discovery=discovery_input;
    const std::vector<std::uint16_t> targets(requested.begin(),requested.end());
    require(base.gateway.vin&&valid_vin(*base.gateway.vin)&&base.tester!=base.gateway.logical_address&&
        targets.size()>=1&&targets.size()<=16&&factory,"Invalid ECU inventory scope");
    std::set<std::uint16_t> unique;
    for(auto ecu:targets){
        require(ecu!=base.tester&&unique.insert(ecu).second,"Invalid or duplicate inventory target");
        auto target=base;target.ecu=ecu;target.validate();
    }
    const auto& expected=*base.gateway.vin;
    const auto current=[&](){return (!base.current||base.current())&&(!discovery.current||discovery.current());};
    auto revalidate=[&](const Trace& trace){
        require(current(),"CANCELLED");
        auto query=discovery;query.mode=Discovery::Mode::unicast;query.host=base.gateway.host;
        query.vin=expected;query.eid.reset();query.current=current;query.trace=trace;
        const auto found=discover(query);
        require(found.size()==1&&found.front().same_identity(base.gateway),"Gateway changed during inventory");
    };
    Array rows;unsigned verified_count=0,obd_count=0;
    for(auto ecu:targets){
        Trace sink;
        if(target_trace||discovery.trace)sink=[&,ecu](auto direction,auto transport,auto host,View raw){
            try{
                if(target_trace)target_trace(ecu,direction,transport,host,raw);
                else discovery.trace(direction,transport,host,raw);
            }catch(...){throw InventoryTraceError("ECU inventory trace failed");}
        };
        revalidate(sink);
        Object row{{"ecu",str(hex_number(ecu,4))}};
        bool verified=false,obd_verified=false;
        try{
            auto route=base;route.ecu=ecu;route.current=current;route.trace=sink;
            route.activation_deadline=std::chrono::steady_clock::now()+std::chrono::milliseconds(route.timeout_ms);
            Session session(route,factory(route,route.tls?3496:13400));
            if(obd){
                const auto identification=session.identify_obd(expected);
                row["protocol_value"]=identification.at("protocol_value");
                row["obd_on_uds"]=identification.at("obd_on_uds");
                obd_verified=row.at("obd_on_uds").boolean();
            }else (void)session.verify_vin(expected);
            session.finish();
            verified=true;
            row["vin"]=str(expected);row["status"]=str("vin_verified");
        }catch(const TlsError&){throw;}
        catch(const InventoryTraceError&){throw;}
        catch(const Refusal& e){row["reason"]=str(e.layer);row["failure_code"]=num(e.code);}
        catch(const NegativeResponse& e){
            row["reason"]=str("uds_negative_response");row["failure_code"]=num(e.code);
            row["nrc"]=num(e.code);row["requested_service"]=num(e.service);
        }catch(const DeadlineError&){row["reason"]=str("timeout");}
        catch(const Error&){row["reason"]=str("communication_or_identity_failure");}
        if(!verified){
            row.erase("vin");row.erase("protocol_value");row.erase("obd_on_uds");
            row["status"]=str("unverified");
        }
        // Cancellation and an altered gateway are fatal, not an ordinary row.
        revalidate(sink);
        if(verified){++verified_count;if(obd_verified)++obd_count;}
        rows.push_back(V{std::move(row)});
        if(progress){
            auto snapshot=rows;
            progress(snapshot,targets.size());
        }
        require(current(),"CANCELLED");
    }
    revalidate(discovery.trace);
    Object report{{"vin",str(expected)},{"complete",V{true}},{"targets",V{std::move(rows)}},
        {"identification",str(obd?"F802/F810":"F190")},{"verified_count",num(verified_count)},{"physical_qualification",V{false}}};
    if(obd)report["obd_on_uds_count"]=num(obd_count);
    return V{std::move(report)};
}
}
