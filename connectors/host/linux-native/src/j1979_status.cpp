#include "j1979_status.hpp"
#include <array>
#include <span>
#include <utility>
#include <sstream>
#include <locale>

namespace cd::j1979 {
namespace {
using Code=std::pair<unsigned,std::string_view>;
constexpr Code loop[]={{0,"RESERVED"},{1,"OPEN_LOOP"},{2,"CLOSED_LOOP"},{3,"FAULT"}};
constexpr Code fuel_loop[]={{0,"UNAVAILABLE"},{1,"OPEN_WARMUP"},{2,"CLOSED_FEEDBACK"},
    {4,"OPEN_DRIVING"},{8,"OPEN_FAULT"},{16,"CLOSED_SENSOR_FAULT"}};
constexpr Code on[]={{0,"INACTIVE"},{1,"ACTIVE"}};
constexpr Code automatic_gear[]={{0,"PARK_OR_NEUTRAL"},{1,"IN_GEAR"}};
constexpr Code manual_gear[]={{0,"NEUTRAL"},{1,"IN_GEAR"}};
constexpr Code lamp[]={{0,"OFF"},{1,"ON"}};
constexpr Code present[]={{0,"ABSENT"},{1,"PRESENT"}};
constexpr Code induce[]={{0,"INACTIVE"},{1,"ENABLED"},{2,"ACTIVE"},{3,"UNSUPPORTED"}};
constexpr Code air[]={{1,"UPSTREAM"},{2,"DOWNSTREAM"},{4,"ATMOSPHERE_OR_OFF"},{8,"DIAGNOSTIC"}};
constexpr Code regen[]={{0,"PASSIVE"},{1,"ACTIVE"}};
constexpr Code ready[]={{0,"COMPLETE"},{1,"INCOMPLETE"}};
constexpr Code display[]={{0,"NONDISCRIMINATORY"},{1,"DISCRIMINATORY"},{3,"UNAVAILABLE"}};
constexpr Code closed[]={{0,"NOT_CLOSED_LOOP"},{1,"CLOSED_LOOP"}};
constexpr Code mi[]={{0,"OFF"},{1,"ON_DEMAND"},{2,"SHORT"},{3,"CONTINUOUS"},{14,"ERROR"},{15,"UNAVAILABLE"}};
constexpr Code emission_requirement[]={{0x0e,"EURO_IV_B1"},{0x0f,"EURO_V_B2"},{0x10,"EURO_EEV_C"}}; // J1979DA_201110 B76
constexpr Code obd[]={{1,"OBD_II"},{2,"OBD"},{3,"OBD_AND_OBD_II"},{4,"OBD_I"},{5,"NOT_COMPLIANT"},
    {6,"EOBD"},{7,"EOBD_OBD_II"},{8,"EOBD_OBD"},{9,"EOBD_OBD_OBD_II"},{10,"JOBD"},
    {11,"JOBD_OBD_II"},{12,"JOBD_EOBD"},{13,"JOBD_EOBD_OBD_II"},{17,"EMD"},{18,"EMD_PLUS"},
    {19,"HD_OBD_PARTIAL"},{20,"HD_OBD"},{21,"WWH_OBD"},{23,"HD_EOBD_I_NO_NOX"},{24,"HD_EOBD_I_NOX"},
    {25,"HD_EOBD_II_NO_NOX"},{26,"HD_EOBD_II_NOX"},{28,"BR_OBD_I"},{29,"BR_OBD_II"},{30,"KOBD"},
    {31,"INDIA_OBD_I"},{32,"INDIA_OBD_II"},{33,"HD_EOBD_VI"}};
constexpr std::array<std::string_view,24> fuel{"UNAVAILABLE","GASOLINE","METHANOL","ETHANOL","DIESEL",
    "LPG","CNG","PROPANE","ELECTRIC","BIFUEL_GASOLINE","BIFUEL_METHANOL","BIFUEL_ETHANOL",
    "BIFUEL_LPG","BIFUEL_CNG","BIFUEL_PROPANE","BIFUEL_ELECTRIC","BIFUEL_COMBINED",
    "HYBRID_GASOLINE","HYBRID_ETHANOL","HYBRID_DIESEL","HYBRID_ELECTRIC","HYBRID_COMBINED",
    "HYBRID_REGENERATION","BIFUEL_DIESEL"};
constexpr auto fuel_codes=[]{
    std::array<Code,fuel.size()> result{};
    for(unsigned i=0;i<fuel.size();++i)result[i]={i,fuel[i]};
    return result;
}();
struct Width {unsigned pid,width;};
constexpr Width widths[]={{0x03,2},{0x12,1},{0x13,1},{0x1c,1},{0x1d,1},{0x1e,1},{0x51,1},
    {0x5f,1},{0x65,2},{0x70,10},{0x71,6},{0x7d,1},{0x7e,1},{0x88,13},{0x8b,7},{0x8f,7},{0x90,3},{0x91,5},{0x92,2},{0x94,12},{0x83,9},{0x9a,6},{0x9b,4},{0xb1,6},{0xb7,7},{0xc6,8},{0xc8,1},{0xac,4},{0xa3,9},{0xa1,9},{0xa7,9},{0xa8,9},{0xa9,4},{0xd7,5},{0xd8,1}};
std::string_view name_for(std::span<const Code> codes,unsigned raw) {
    for(const auto& [value,label]:codes)if(value==raw)return label;
    return "UNKNOWN";
}
struct Reader {
    Bytes data;
    StatusRecord result;
    void field(std::string name,unsigned offset,unsigned shift,unsigned mask,std::span<const Code> codes,int support=-1) {
        if(support>=0&&!(data[0]&(1u<<support)))return;
        const unsigned raw=(data[offset]>>shift)&mask;
        result.states.push_back({std::move(name),raw,name_for(codes,raw)});
    }
    bool reserved(std::initializer_list<std::pair<unsigned,unsigned>> bits) const {
        for(const auto& [offset,mask]:bits)if(data[offset]&mask)return true;
        return false;
    }
};
void write_json_string(std::ostream& out,std::string_view s) {
    out<<'"';for(char c:s){if(c=='"'||c=='\\')out<<'\\';out<<c;}out<<'"';
}
}
std::optional<unsigned> status_width(unsigned pid) {
    for(const auto& w:widths)if(w.pid==pid)return w.width;
    return {};
}
std::optional<StatusRecord> status_record(const Observation& row) {
    if(row.request.size()!=2||row.request[0]!=1)return {};
    const auto data=payload(row);
    const unsigned pid=row.request[1];
    const auto width=status_width(pid);
    if(!data||!width||data->size()!=*width)return {};
    Reader r{*data,{pid,{}}};
    switch(pid){
    case 0x03:
        r.field("fuel-system-1",0,0,255,fuel_loop);
        r.field("fuel-system-2",1,0,255,fuel_loop);break;
    case 0x12:r.field("secondary-air",0,0,255,air);break;
    case 0x13:case 0x1d:{
        const unsigned slots=pid==0x13?4:2;
        for(unsigned i=0;i<8;++i)
            r.field("oxygen-bank-"+std::to_string(i/slots+1)+"-sensor-"+std::to_string(i%slots+1),0,i,1,present);
        break;}
    case 0x1c:r.field("declared-obd-standard",0,0,255,obd);break;
    case 0x1e:
        if(r.reserved({{0,0xfe}}))return {};
        r.field("power-take-off",0,0,1,on);break;
    case 0x51:r.field("current-fuel-type",0,0,255,fuel_codes);break;
    case 0x5f:r.field("declared-emission-requirement",0,0,255,emission_requirement);break;
    case 0x65:
        if(r.reserved({{0,0xf0},{1,0xf0}}))return {};
        r.field("aux-power-take-off",1,0,1,on,0);
        r.field("automatic-transmission-gear-state",1,1,1,automatic_gear,1);
        r.field("manual-transmission-gear-state",1,2,1,manual_gear,2);
        r.field("glow-plug-lamp",1,3,1,lamp,3);
        break;
    case 0x70:case 0x71:{
        const unsigned at=pid==0x70?9:5;
        if(r.reserved({{0,0xc0},{at,0xf0}}))return {};
        const std::string prefix=pid==0x70?"boost-control-":"vgt-control-";
        r.field(prefix+"a",at,0,3,loop,2);
        r.field(prefix+"b",at,2,3,loop,5);break;}
    case 0x7d:case 0x7e:{
        if(r.reserved({{0,0xf0}}))return {};
        constexpr std::array names{"inside","outside","carve-out","deficiency"};
        const std::string prefix=pid==0x7d?"nox-nte-":"pm-nte-";
        for(unsigned i=0;i<names.size();++i)r.field(prefix+names[i],0,i,1,on);
        break;}
    case 0x88:
        if(r.reserved({{0,0x70}})||(!(r.data[0]&0x80)&&(r.data[0]&0x0f)))return {};
        r.field("scr-inducement-active",0,7,1,on);
        r.field("scr-current-low-reagent",0,0,1,on);
        r.field("scr-current-incorrect-reagent",0,1,1,on);
        r.field("scr-current-consumption-deviation",0,2,1,on);
        r.field("scr-current-high-nox",0,3,1,on);
        r.field("scr-history-1-low-reagent",1,0,1,on);
        r.field("scr-history-1-incorrect-reagent",1,1,1,on);
        r.field("scr-history-1-consumption-deviation",1,2,1,on);
        r.field("scr-history-1-high-nox",1,3,1,on);
        r.field("scr-history-2-low-reagent",1,4,1,on);
        r.field("scr-history-2-incorrect-reagent",1,5,1,on);
        r.field("scr-history-2-consumption-deviation",1,6,1,on);
        r.field("scr-history-2-high-nox",1,7,1,on);
        r.field("scr-history-3-low-reagent",2,0,1,on);
        r.field("scr-history-3-incorrect-reagent",2,1,1,on);
        r.field("scr-history-3-consumption-deviation",2,2,1,on);
        r.field("scr-history-3-high-nox",2,3,1,on);
        r.field("scr-history-4-low-reagent",2,4,1,on);
        r.field("scr-history-4-incorrect-reagent",2,5,1,on);
        r.field("scr-history-4-consumption-deviation",2,6,1,on);
        r.field("scr-history-4-high-nox",2,7,1,on);
        break;
    case 0x8b:
        if(r.reserved({{0,0x80},{1,0xf0}}))return {};
        r.field("dpf-regeneration",1,0,1,on,0);
        r.field("dpf-regeneration-type",1,1,1,regen,1);
        r.field("nox-adsorber-regeneration",1,2,1,on,2);
        r.field("nox-adsorber-desulfurization",1,3,1,on,3);break;
    case 0x8f:
        if(r.reserved({{0,0xf0},{1,0xfc},{4,0xfc}}))return {};
        for(unsigned bank=1;bank<=2;++bank){
            const auto prefix="pm-sensor-bank-"+std::to_string(bank)+"-";
            const unsigned offset=bank==1?1:4;
            const int support=bank==1?0:2;
            r.field(prefix+"measuring",offset,0,1,on,support);
            r.field(prefix+"regenerating",offset,1,1,on,support);
        }break;
    case 0x90:
        if(r.reserved({{0,0x80}}))return {};
        r.field("vehicle-mi",0,2,15,mi);
        r.field("emissions-readiness",0,6,1,ready);
        r.field("mi-display-strategy",0,0,3,display);break;
    case 0x91:
        if(r.reserved({{0,0xf0}}))return {};
        r.field("ecu-mi",0,0,15,mi);break;
    case 0x92:{
        constexpr std::array names{"pressure","quantity","timing","idle-balance"};
        for(unsigned bank=1;bank<=2;++bank)for(unsigned i=0;i<names.size();++i){
            const unsigned bit=(bank-1)*4+i;
            r.field(std::string("fuel-")+names[i]+"-"+std::to_string(bank),1,bit,1,closed,static_cast<int>(bit));
        }break;}
    case 0x94:
        if(r.reserved({{0,0xc0},{1,0x80}}))return {};
        r.field("nox-warning",1,0,1,on,0);
        for(unsigned i=1;i<=3;++i)r.field("inducement-level-"+std::to_string(i),1,2*i-1,3,induce);
        break;
    case 0xc6:
        if(r.reserved({{0,0xf0},{1,0x80}}))return {};
        r.field("particulate-warning",1,0,1,on,0);
        for(unsigned i=1;i<=3;++i)r.field("particulate-inducement-level-"+std::to_string(i),1,2*i-1,3,induce);
        break;
    case 0xa9:{
        constexpr Code yes_no[]={{0,"NO"},{1,"YES"}};
        r.field("abs-disable-switch",1,0,1,yes_no,0);
        break;}
    case 0xc8:{
        constexpr Code warning[]={{0,"OFF"},{1,"ON"},{2,"BLINK"},{3,"NOT_USED"}};
        r.field("particulate-control-warning-lamp",0,4,3,warning);
        r.field("nox-control-warning-lamp",0,2,3,warning);
        r.field("shared-nox-particulate-warning-lamp",0,0,3,warning);
        break;}
    case 0xd7:{
        if(r.reserved({{0,0xf8}}))return {};
        if((*data)[0]&2u){
            const unsigned raw=(*data)[2];
            r.result.states.push_back({"def-doser-b-mode",raw,
                raw==0?"OFF":raw==254?"ERROR_NOT_DOSING":raw==255?"UNAVAILABLE":"MANUFACTURER_SPECIFIC"});
        }
        break;}
    case 0xd8:{
        constexpr Code capacity[]={{0,"NOT_READY"},{1,"READY"}};
        r.field("battery-capacity-calculation",0,0,255,capacity);
        break;}
    case 0xac:{
        if(r.reserved({{0,0xfc}}))return {};
        if((*data)[0]&1u){
            const unsigned raw=(*data)[1];
            r.result.states.push_back({"def-doser-a-mode",raw,
                raw==0?"OFF":raw==254?"ERROR_NOT_DOSING":raw==255?"UNAVAILABLE":"MANUFACTURER_SPECIFIC"});
        }
        break;}
    case 0xb1:{
        if(r.reserved({{0,0xc0}}))return {};
        r.field("compression-ignition-bank-1-open-loop",1,0,1,on,0);
        r.field("compression-ignition-bank-1-closed-loop",1,1,1,on,0);
        r.field("compression-ignition-bank-1-open-loop-fault",1,2,1,on,0);
        r.field("compression-ignition-bank-2-open-loop",1,4,1,on,1);
        r.field("compression-ignition-bank-2-closed-loop",1,5,1,on,1);
        r.field("compression-ignition-bank-2-open-loop-fault",1,6,1,on,1);
        break;}
    case 0xb7:{
        if(r.reserved({{0,0xc0}}))return {};
        constexpr Code thermal[]={{0,"OFF"},{1,"ACTIVE_COOLING"},{2,"PASSIVE_COOLING"},{3,"ACTIVE_HEATING"},{4,"PASSIVE_HEATING"}};
        r.field("hv-battery-thermal-mode",6,0,255,thermal,5);
        break;}
    case 0x9b:{
        constexpr Code types[]={{0,"UREA_TOO_HIGH"},{1,"UREA_TOO_LOW"},{2,"DIESEL_OR_OTHER"},{3,"PROPER_MIXTURE"},{13,"UNKNOWN"},{14,"SENSOR_FAULT"}};
        r.field("def-fluid-type",0,4,15,types,0);
        break;}
    case 0xa3:{
        if(r.reserved({{0,0xc0}}))return {};
        constexpr Code seal[]={{0,"NOT_SEALED"},{1,"SEALED"}};
        r.field("evap-system-sealed",0,5,1,seal,4);
        break;}
    case 0x9a:{
        if(r.reserved({{0,0xf0}}))return {};
        constexpr Code mode[]={{0,"CHARGE_SUSTAINING"},{1,"CHARGE_DEPLETING"}};
        constexpr Code enhanced[]={{0,"CHARGE_SUSTAINING"},{1,"CHARGE_DEPLETING"},{2,"CHARGE_INCREASING"}};
        r.field("hybrid-ev-charging-mode",1,0,1,mode,0);
        r.field("hybrid-ev-enhanced-charging-mode",1,1,3,enhanced,3);
        break;}
    case 0x83:case 0xa1:case 0xa7:case 0xa8:{
        constexpr Code available[]={{0,"AVAILABLE"},{1,"NO_RESULT"}};
        const auto prefix=(pid==0x83||pid==0xa7)?"nox":"corrected-nox";
        const unsigned first=(pid==0x83||pid==0xa1)?1:3;
        for(unsigned i=0;i<4;++i)
            r.field(std::string(prefix)+"-bank-"+std::to_string(i/2+1)+"-sensor-"+
                std::to_string(first+i%2)+"-result",0,i+4,1,available,static_cast<int>(i));
        break;}
    default:return {};
    }
    return std::move(r.result);
}
void write_status_json(std::ostream& out,std::span<const Observation> rows) {
    constexpr std::string_view digits="0123456789ABCDEF";
    bool first=true;
    out<<'[';
    for(const auto& row:rows){
        const auto decoded=status_record(row);
        if(!decoded)continue;
        if(!first)out<<',';
        first=false;
        out<<"{\"request_hex\":\"";
        for(auto b:row.request)out<<digits[b>>4]<<digits[b&15];
        out<<"\",\"states\":[";
        bool first_state=true;
        for(const auto& value:decoded->states){
            if(!first_state)out<<',';
            first_state=false;
            out<<"{\"pid\":"<<decoded->pid<<",\"name\":";write_json_string(out,value.name);
            out<<",\"raw_encoded\":"<<value.raw<<",\"state\":";write_json_string(out,value.state);out<<'}';
        }
        out<<"]}";
    }
    out<<']';
}
std::string readiness_json(const Observation& row) {
    if(!row.accepted||!row.admission||row.request.size()!=2||row.request[0]!=1||row.request[1]!=1)
        return "null";
    const auto data=payload(row);
    if(!data)return "null";
    const auto decoded=readiness(*data);
    if(!decoded)return "null";
    std::ostringstream out;
    out.imbue(std::locale::classic());
    out<<"{\"mil_on\":"<<(decoded->mil_on?"true":"false")
       <<",\"confirmed_dtc_count\":"<<decoded->confirmed_dtc_count
       <<",\"compression_ignition\":"<<(decoded->compression_ignition?"true":"false")
       <<",\"byte_b\":"<<unsigned(decoded->raw[1])
       <<",\"byte_c\":"<<unsigned(decoded->raw[2])
       <<",\"byte_d\":"<<unsigned(decoded->raw[3])<<",\"supported_monitors\":{";
    bool first=true;
    for(const auto& monitor:decoded->monitors){
        if(!first)out<<',';
        first=false;
        write_json_string(out,monitor.name);
        out<<':'<<(monitor.complete?"true":"false");
    }
    out<<"}}";
    return out.str();
}

std::string selected_readiness_json(std::span<const Observation> rows,bool identity_rechecked) {
    if(!identity_rechecked)return "null";
    const Observation* candidate=nullptr;
    for(const auto& row:rows){
        if(!row.admission||row.request.size()!=2||row.request[0]!=1||row.request[1]!=1)
            continue;
        if(candidate)return "null";
        candidate=&row;
    }
    return candidate?readiness_json(*candidate):"null";
}

}
