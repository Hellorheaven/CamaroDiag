#include "gmlan_identity.hpp"
#include "gmlan_envelope_preview.hpp"
#include "gds_calibration_history_preview.hpp"
#include <cassert>
using namespace cd::gmlan;
namespace {
constexpr std::string_view vin="1G1FA1RXXR0123456";
Data vin_reply(){Data d{0x5a,0x90};d.insert(d.end(),vin.begin(),vin.end());return d;}
struct Fake {
    unsigned calls{},mode{};
    bool active=true;
    int exchange(Bytes q,Data& r){
        assert(allowed_identity(q));++calls;
        if(q[1]==0x90)r=vin_reply();
        else if(q[1]==0xc1){
            r={0x5a,0xc1,0,0xc1,0x3d,0x3d};
            if(mode==1)r={0x7f,0x1a,0x31};
            if(mode==2)r={0x7f,0x1a,0x33};
            if(mode==3)r={0x5a,0xc1,1};
            if(mode==4&&calls>2)r.back()=0x3e;
        }else r={0x5a,0xc9,0,0xc1,0x3d,0x3d};
        if(mode==5&&calls==1)active=false;
        if(mode==6&&calls==1){r.clear();return 1;}
        return 0;
    }
};
Result run(Fake& f,std::string_view expected=vin){
    return read_stable(expected,[&](Bytes q,Data& r){return f.exchange(q,r);},[&]{return f.active;});
}
void flexfuel_tests(){
    assert(allowed_flexfuel_candidate(Data{0x22,0x20,0xa3}));
    assert(allowed_flexfuel_candidate(Data{0x22,0x4d,4}));
    for(const auto& q:{Data{0x22,0x20,0xa4},Data{0x22,0x20,0xa3,0},Data{0x2e,0x20,0xa3,1},Data{0x3b,0x20,1}})
        assert(!allowed_flexfuel_candidate(q));
    for(unsigned mode=0;mode<7;++mode){
        unsigned calls=0,candidate_calls=0;
        const auto result=read_flexfuel_candidates(vin,[&](Bytes q,Data& r){
            ++calls;
            if(allowed_identity(q)){
                if(q[1]==0x90){
                    r=vin_reply();if(mode==4&&calls>6)r.back()='7';
                }else{
                    const unsigned os=mode==1?12648908u:12648907u;
                    r={0x5a,q[1],static_cast<std::uint8_t>(os>>24),static_cast<std::uint8_t>(os>>16),
                        static_cast<std::uint8_t>(os>>8),static_cast<std::uint8_t>(os)};
                }
                return 0;
            }
            assert(allowed_flexfuel_candidate(q));++candidate_calls;
            if(q[1]==0x20){
                r={0x62,0x20,0xa3,90};
                if(mode==2)r={0x7f,0x22,0x78};
                if(mode==3)r={0x62,0x20,0xa4,90};
                if(mode==5)return 1;
                if(mode==6)r.push_back(0);
            }else r={0x7f,0x22,0x31};
            return 0;
        },[]{return true;});
        if(mode==0){
            assert(result.completed&&candidate_calls==2&&calls==10);
            assert(result.observations[0].status=="POSITIVE"&&result.observations[1].status=="NEGATIVE");
        }else{
            constexpr std::string_view reasons[]{"","OTHER_OS","PENDING","MALFORMED","VIN_MISMATCH","TIMEOUT","MALFORMED"};
            assert(!result.completed&&result.stop_reason==reasons[mode]);
            assert(candidate_calls==(mode==1?0u:mode==4?2u:1u));
        }
    }
}
void calibration_tests(){
    for(const auto& field:calibration_windows){
        auto q=calibration_request(field);
        assert(allowed_e39_calibration_read(q));
        auto wrong=q;wrong[6]=0;assert(!allowed_e39_calibration_read(wrong));
        wrong=q;wrong[0]=0x3b;assert(!allowed_e39_calibration_read(wrong));
        Data r{0x63,q[1],q[2],q[3],q[4]};r.insert(r.end(),field.width,0xff);
        assert(matches_e39_memory_reply(q,r));r[4]^=1;assert(!matches_e39_memory_reply(q,r));
    }
    for(unsigned mode=0;mode<4;++mode){
        unsigned memory_calls=0;
        const auto result=read_flexfuel_candidates(vin,[&](Bytes q,Data& r){
            if(allowed_identity(q)){
                if(q[1]==0x90)r=vin_reply();
                else {const unsigned os=mode==3?12648908u:12648907u;
                    r={0x5a,q[1],std::uint8_t(os>>24),std::uint8_t(os>>16),std::uint8_t(os>>8),std::uint8_t(os)};}
            }else if(allowed_flexfuel_candidate(q))r={0x7f,0x22,0x31};
            else {
                assert(allowed_e39_calibration_read(q));
                const auto expected=calibration_request(calibration_windows[memory_calls++]);
                for(std::size_t i=0;i<7;++i)assert(q[i]==expected[i]);
                if(mode==1)r={0x7f,0x23,0x78};
                else {r={0x63,q[1],q[2],q[3],q[4]};r.insert(r.end(),q[6],0xff);
                    if(mode==2)r[4]^=1;}
            }
            return 0;
        },[]{return true;},true);
        assert(result.memory_transport_available);
        assert(result.completed==(mode==0));
        assert(memory_calls==(mode==0?7u:mode==3?0u:1u));
        if(mode==0)assert(result.memory_observations.back().unsigned_raw==0xffffffffu);
    }
}
void boot_part_tests(){
    assert(!allowed_identity(Data{0x1a,0xc0}));
    assert(allowed_e39_boot_part_read(Data{0x1a,0xc0}));
    assert(!allowed_e39_boot_part_read(Data{0x1a,0xc0,0}));
    assert(!allowed_e39_boot_part_read(Data{0x1a,0xc1}));
    assert(decode_boot_part(Data{0x5a,0xc0,0,0xc0,0xc0,0xde})==reference_boot_part);
    assert(!decode_boot_part(Data{0x5a,0xc0,0,0,0,0}));
    assert(!decode_boot_part(Data{0x5a,0xc0,0xff,0xff,0xff,0xff}));
    for(unsigned mode=0;mode<7;++mode){
        unsigned boot_calls=0,candidate_calls=0;
        const auto result=read_flexfuel_candidates(vin,[&](Bytes q,Data& response){
            if(allowed_identity(q)){
                if(q[1]==0x90)response=vin_reply();
                else {const unsigned os=mode==6?12648908u:12648907u;
                    response={0x5a,q[1],std::uint8_t(os>>24),std::uint8_t(os>>16),std::uint8_t(os>>8),std::uint8_t(os)};}
            }else if(allowed_e39_boot_part_read(q)){
                ++boot_calls;
                if(mode==2)response={0x7f,0x1a,0x31};
                else if(mode==3)response={0x7f,0x1a,0x78};
                else if(mode==4)response={0x5a,0xc1,0,0xc0,0xc0,0xde};
                else response={0x5a,0xc0,0,0xc0,0xc0,std::uint8_t(mode==1||(mode==5&&boot_calls==2)?0xdf:0xde)};
            }else{
                assert(allowed_flexfuel_candidate(q));++candidate_calls;response={0x7f,0x22,0x31};
            }
            return 0;
        },[]{return true;},false,true);
        const std::string expected=mode<3?"":mode==3?"PENDING":mode==4?"MALFORMED":mode==5?"BOOT_PART_CHANGED":"OTHER_OS";
        assert(result.boot_part_transport_available&&result.stop_reason==expected);
        assert(result.completed==(mode<3));
        assert(result.boot_part_changed()==(mode==5));
        assert(result.boot_part_stable()==(mode<2));
        if(result.boot_part_stable())assert((result.boot_part_before->part_number==reference_boot_part)==(mode==0));
        assert(boot_calls==(mode==6?0u:mode==3||mode==4?1u:2u));
        assert(candidate_calls==(mode==3||mode==4||mode==6?0u:2u));
    }
}
void failure_tests(){
    const RecordId id{0,3,0,0};
    assert(allowed_failure_query(Data{0x12,1}));
    assert(allowed_failure_query(Data{0x12,2,0,3,0,0}));
    for(const auto& bad:{Data{0x12},Data{0x12,1,0},Data{0x12,2,0,3,0},Data{0x12,3},Data{0x14}})
        assert(!allowed_failure_query(bad));
    FailureIndex index;
    assert(decode_failure_index(Data{0x52,1,0},index)&&index.ids.empty());
    assert(decode_failure_index(Data{0x52,1,1,0,3,0,0},index)&&index.ids.size()==1&&index.ids.front()==id);
    for(const auto& bad:{Data{0x52,1,2},Data{0x52,2,0},Data{0x52,1,0,1},
                         Data{0x52,1,1,0,3,0,0,0,3,0,0}})
        assert(!decode_failure_index(bad,index)&&index.ids.empty());
    Data max{0x52,1,1};
    for(unsigned i=0;i<32;++i)max.insert(max.end(),{0,0,0,static_cast<std::uint8_t>(i)});
    assert(decode_failure_index(max,index)&&index.ids.size()==32);
    max.insert(max.end(),{0,0,0,32});
    assert(!decode_failure_index(max,index));
    const Data payload{0x52,2,0,3,0,0,0x12,0x34,0x56};
    assert(matches_failure_record(id,payload));
    assert(!matches_failure_record(id,Data{0x52,2,0,4,0,0}));
    assert(!matches_failure_record(id,Data{0x52,2,0,3,0}));
    for(unsigned mode=0;mode<=8;++mode){
        std::vector<Data> requests;bool active=true;
        const auto result=read_failure_records(vin,[&](Bytes q,Data& r){
            requests.emplace_back(q.begin(),q.end());
            if(q[0]==0x1a){
                assert(q.size()==2&&q[1]==0x90);
                r=vin_reply();
                if((mode==6&&requests.size()>1)||mode==7)r.back()='7';
            }else if(q[1]==1){
                r={0x52,1,1,0,3,0,0};
                if(mode==1)r={0x52,1,0};
                if(mode==2)r={0x52,1,1,0,3,0,0,0,3,0,0};
                if(mode==4)r={0x7f,0x12,0x33};
                if(mode==5)return 1;
                if(mode==8)active=false;
            }else{
                assert(requests.back()==Data({0x12,2,0,3,0,0}));
                r=payload;if(mode==3)r[3]=4;
            }
            return 0;
        },[&]{return active;});
        assert(result.steps.size()==requests.size());
        if(mode<2){
            assert(result.completed&&result.first_vin==vin&&result.final_vin==vin&&result.index_observed);
            assert(requests.size()==(mode==0?4u:3u));
            if(mode==0)assert(result.steps[2].response==payload);
        }else{
            constexpr std::string_view errors[]{"","","MALFORMED_FAILURE_INDEX","MALFORMED_FAILURE_RECORD",
                "SERVICE_DENIED","TIMEOUT","VIN_MISMATCH","VIN_MISMATCH","CONTEXT_CHANGED"};
            constexpr unsigned counts[]{0,0,2,3,2,2,4,1,2};
            assert(!result.completed&&result.stop_reason==errors[mode]&&requests.size()==counts[mode]);
        }
    }
}
}
int main(){
    using cd::gmlan_envelope::decode;
    using cd::gmlan_envelope::compare;
    assert(decode("tx","3400000000")->kind=="BOOT_34_REFERENCE_REQUEST");
    assert(decode("rx","74")->kind=="BOOT_74_REFERENCE_REPLY");
    const auto part=compare("1AC0","5AC000C0C0DE");
    assert(part&&part->status=="POSITIVE_SHAPE"&&part->boot_part==12632286u);
    assert(compare("1AC0","5AC000C0C0")->status=="MISMATCH");
    assert(compare("1AC0","5AC000C0C0DF")->boot_part==12632287u);
    assert(cd::gmlan_envelope::comparison_json(*part).find("\"boot_state_verified\":false")!=std::string::npos);
    const auto transfer=compare("360000048328AABB","76");
    assert(transfer&&transfer->status=="POSITIVE_SHAPE"&&transfer->boot);
    assert(transfer->boot->data_bytes==2&&transfer->boot->numeric_destination=="CALIBRATION_FILE_POSITION");
    assert((transfer->boot->overlapping==std::vector<int>{201,20220}));
    assert(transfer->boot->fully_covered==transfer->boot->overlapping);
    assert(compare("360000048328AA","7601")->status=="MISMATCH");
    assert(compare("360000048328AA","7F3678")->status=="PENDING");
    assert(compare("3600FFFFFFFFAABB","76")->status=="UNSUPPORTED");
    assert(compare("3400000000","74")->status=="POSITIVE_SHAPE");
    const auto received_transfer=decode("rx","36FFAA");
    assert(received_transfer&&cd::gmlan_envelope::json(*received_transfer).find("36FFAA")==std::string::npos);
    const auto preview=decode("tx","360000048328AABB");
    assert(preview&&cd::gmlan_envelope::json(*preview).find("AABB")==std::string::npos);
    assert(cd::gmlan_envelope::json(*preview).find("\"payload_redacted\":true")!=std::string::npos);
    assert(cd::gmlan_envelope::comparison_json(*transfer).find("\"permits_writing\":false")!=std::string::npos);
    assert(decode("tx","1201")->kind=="FAILURE_INDEX_REQUEST");
    assert(decode("tx","120200030000")->kind=="FAILURE_RECORD_REQUEST");
    assert(decode("rx","520100")->kind=="FAILURE_INDEX_REPLY_CANDIDATE");
    assert(decode("rx","52020004000001")->kind=="FAILURE_RECORD_REPLY_CANDIDATE");
    assert(decode("rx","7F1231")->kind=="NEGATIVE_REPLY");
    for(const auto* raw:{"520102","52010001","5202000300","7F1200","1201"})
        assert(decode("rx",raw)->kind=="UNCLASSIFIED");
    assert(decode("tx","120100")->kind=="UNCLASSIFIED");
    assert(decode("tx","2C 03")->kind=="DYNAMIC_2C_REQUEST");
    assert(decode("tx","2c01F20003")->kind=="DYNAMIC_2C_REQUEST");
    assert(decode("rx","6c03")->kind=="DYNAMIC_6C_REPLY_CANDIDATE");
    assert(decode("rx","6C01F200")->kind=="DYNAMIC_6C_REPLY_CANDIDATE");
    assert(decode("rx","7F2C78")->kind=="NEGATIVE_REPLY");
    assert(decode("rx","7F2C00")->kind=="UNCLASSIFIED");
    assert(decode("tx","2C")->kind=="UNCLASSIFIED");
    assert(decode("rx","6C")->kind=="UNCLASSIFIED");
    assert(decode("rx","2C03")->kind=="UNCLASSIFIED");
    assert(!decode("unknown","2C03"));
    assert(decode("rx","5A29"+std::string(184,'A'))->history_body.has_value());
    // Offline calibration-history dual-buffer parity with Android/Windows.
    const std::string firstBuffer="0355" "01020304FEDCBA9807"+std::string(160,'0')+"09";
    const auto first=cd::gds_history::decode(firstBuffer,"per-slot","be");
    assert(first.has_value());
    auto secondBuffer=firstBuffer;
    secondBuffer[1]='4'; // header
    secondBuffer[5]='2'; // slot 1 CAL
    secondBuffer[12]='A'; // slot 1 CVN
    secondBuffer[39]='5'; // slot 2 trailing byte
    const auto second=cd::gds_history::decode(secondBuffer,"per-slot","be");
    assert(second.has_value());
    const auto difference=cd::gds_history::compare(*first,*second);
    assert(difference.has_value()&&difference->header_changed);
    assert(difference->calibration_changed[0]&&difference->cvn_changed[0]&&difference->tail_changed[1]);
    assert(!difference->calibration_changed[1]&&!difference->cvn_changed[1]&&
           !difference->tail_changed[0]&&!difference->identical_raw_layout);
    assert(cd::gds_history::comparison_json(*difference).find("\"permits_programming\":false")!=std::string::npos);
    assert(cd::gds_history::compare(*first,*first)->identical_raw_layout);
    // Raw record provenance must agree with the decoded fields and digest.
    auto forged=*first;
    forged.slots[0].calibration=42;
    assert(!cd::gds_history::is_canonical(forged));
    assert(!cd::gds_history::compare(*first,forged));
    assert(cd::gds_history::json(forged)=="{}");
    forged=*first;
    forged.payload_sha256=std::string(64,'0');
    assert(!cd::gds_history::compare(*first,forged));
    forged=*first;
    forged.slots[0].counter=99;
    assert(!cd::gds_history::compare(*first,forged));
    forged=*first;
    forged.events=1;
    assert(!cd::gds_history::compare(*first,forged));
    assert(cd::gds_history::is_canonical(*first));
    auto reorderedBuffer=firstBuffer;
    reorderedBuffer.replace(4,18,firstBuffer.substr(22,18));
    reorderedBuffer.replace(22,18,firstBuffer.substr(4,18));
    const auto reordered=cd::gds_history::decode(reorderedBuffer,"per-slot","be");
    assert(reordered.has_value());
    const auto moved=cd::gds_history::compare(*first,*reordered);
    assert(moved.has_value()&&moved->same_slot_records_regardless_of_order&&
           moved->reordered_records_only&&!moved->identical_raw_layout);
    assert(cd::gds_history::comparison_json(*moved).find(
        "\"reordered_records_only\":true")!=std::string::npos);
    assert(moved->shared_cal_reference_count==1u &&
           moved->shared_cal_raw_cvn_mismatch_count==0u);
    // Raw 32-bit CVN changes are signalled without treating the candidate
    // CAL association as installed ECU identity or a firmware revision.
    auto differingCvnBuffer=reorderedBuffer;
    differingCvnBuffer.replace(30,8,"F0DCBA98");
    const auto differing=cd::gds_history::decode(differingCvnBuffer,"per-slot","be");
    assert(differing.has_value());
    const auto shared=cd::gds_history::compare(*first,*differing);
    assert(shared.has_value() && shared->shared_cal_reference_count==1u &&
           shared->shared_cal_raw_cvn_mismatch_count==1u);
    assert(cd::gds_history::comparison_json(*shared).find(
        "\"shared_cal_raw_cvn_mismatch_count\":1")!=std::string::npos);
    const auto wrongLayout=cd::gds_history::decode(firstBuffer,"global","be");
    const auto wrongOrder=cd::gds_history::decode(firstBuffer,"per-slot","le");
    assert(!cd::gds_history::compare(*first,*wrongLayout));
    assert(!cd::gds_history::compare(*first,*wrongOrder));
    assert(!cd::gds_history::decode(firstBuffer+"00","per-slot","be"));
    failure_tests();
    flexfuel_tests();
    boot_part_tests();
    calibration_tests();
    assert(allowed_identity(Data{0x1a,0x90}));
    for(const auto& bad:{Data{4},Data{0x1a,0x91},Data{0x1a,0xc1,0},Data{0x27,1}})
        assert(!allowed_identity(bad));
    assert(cd::gmlan::decode(0x90,vin_reply()).vin==vin);
    assert(cd::gmlan::decode(0xc1,Data{0x5a,0xc1,0,0,0,0}).state==State::empty_slot);
    assert(cd::gmlan::decode(0xc1,Data{0x5a,0xc1,0xff,0xff,0xff,0xff}).state==State::empty_slot);
    assert(cd::gmlan::decode(0xc1,Data{0x7f,0x1a,0x78}).state==State::malformed);
    for(unsigned mode=0;mode<=6;++mode){
        Fake f{};f.mode=mode;const auto r=run(f);
        assert(r.steps.size()==f.calls);
        if(mode<2){
            assert(r.completed&&r.first==r.second&&r.first.osid==0x00c13d3d);
            assert(r.first.did==(mode?0xc9:0xc1)&&f.calls==(mode?6:4));
        }else{
            constexpr std::string_view errors[]{"","","IDENTITY_DENIED","MALFORMED_IDENTITY",
                "IDENTITY_CHANGED","CONTEXT_CHANGED","TIMEOUT"};
            assert(!r.completed&&r.stop_reason==errors[mode]);
            if(mode==2||mode==3)assert(f.calls==2);
            if(mode>=5)assert(f.calls==1);
        }
    }
    Fake wrong{};const auto mismatch=run(wrong,"2G1FA1RXXR0123456");
    assert(!mismatch.completed&&mismatch.stop_reason=="VIN_MISMATCH"&&wrong.calls==1);
    Fake invalid{};assert(run(invalid,"bad").stop_reason=="INVALID_SCOPE"&&invalid.calls==0);
}
