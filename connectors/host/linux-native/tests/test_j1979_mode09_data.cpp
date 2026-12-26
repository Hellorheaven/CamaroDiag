// Final-gate synthetic fixtures, never a claim of a real ECU test.
#include "j1979_mode09_data.hpp"
#include "gds_calibration_history_preview.hpp"
#include "gmlan_envelope_preview.hpp"
#include <cassert>
#include <cstdint>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <string>
#include <string_view>
#include <stdexcept>
#include <utility>
#include <vector>
namespace {
std::string hex(std::string_view raw){
    constexpr char alphabet[]="0123456789ABCDEF";
    std::string result;result.reserve(raw.size()*2);
    for(unsigned char c:raw){result+=alphabet[c>>4];result+=alphabet[c&15];}
    return result;
}
std::string reply(unsigned type,std::string_view payload,unsigned count=1){
    const std::string header{char(0x49),char(type),char(count)};
    return hex(header+std::string(payload));
}
bool rejected(std::string_view req,std::string_view rx){
    cd::j1979::mode09::DataRecord record;
    return !cd::j1979::mode09::decode_data(req,rx,record)&&
        record.values.empty()&&record.request_hex.empty();
}
}
int main(){
    {
        namespace gm = cd::gmlan_envelope;
        const std::string body(184,'F');
        const auto h=gm::decode("rx","5a29"+body);
        assert(h&&h->kind=="HISTORY_BUFFER_CANDIDATE"&&h->history_body==body);
        const auto extra=gm::decode("rx","5A29"+body+"00");
        assert(extra&&extra->kind=="READ_5A_REPLY"&&!extra->history_body);
        const auto ae=gm::decode("tx","ae 01"),ee=gm::decode("rx","EE01");
        assert(ae&&ae->kind=="CONTROL_AE_REQUEST"&&ee&&ee->kind=="CONTROL_EE_REPLY_CANDIDATE");
        const auto negative=gm::decode("rx","7FA978"),wrong=gm::decode("rx","AE01");
        assert(negative&&negative->kind=="NEGATIVE_REPLY"&&wrong&&wrong->kind=="UNCLASSIFIED");
        assert(!gm::decode("unknown","A901")&&!gm::decode("tx","X1"));
        assert(!gm::decode("rx",std::string(8192,'0')));
        assert(gm::json(*h).find("\"paired\":false")!=std::string::npos);
        assert(gm::json(*h).find("\"permits_transmission\":false")!=std::string::npos);
    }
    {
        namespace gds = cd::gds_history;
        const std::string data="035501020304FEDCBA9807"+std::string(160,'0')+"09";
        const auto be=gds::decode(data,"per-slot","be"), le=gds::decode(data,"global","le");
        assert(be&&le&&be->header=="0355"&&be->slots.size()==10&&!be->events);
        assert(be->slots[0].calibration==0x01020304u&&be->slots[0].cvn==0xFEDCBA98u);
        assert(be->slots[0].raw=="01020304FEDCBA9807"&&be->slots[0].counter==7u&&be->slots[9].counter==9u);
        assert(le->events==3u&&le->slots[0].calibration==0x04030201u&&le->slots[0].cvn==0x98BADCFEu);
        assert(!le->slots[0].counter&&le->slots[0].tail==7u);
        const auto report=gds::json(*be);
        assert(report.find("\"cvn_hex\":\"FEDCBA98\"")!=std::string::npos);
        assert(report.find("\"layout_verified\":false")!=std::string::npos);
        assert(report.find("\"permits_programming\":false")!=std::string::npos);
        assert(!gds::decode(data+"00","global","be")&&!gds::decode(data,"auto","be"));
        assert(!gds::decode(data,"global","auto")&&!gds::decode("GG"+data.substr(2),"global","be"));
        const auto all=gds::decode(std::string(184,'F'),"global","be");
        assert(all&&all->slots[9].cvn==0xffffffffu);
    }
    using namespace cd::j1979::mode09;
    const auto vin=reply(2,"1G1FA1RXXR0123456");
    DataRecord item;
    const std::string type17="491701000030E0000030EB0000724A0000727E";
    const std::vector<std::string> raw_words{"layout_status=UNVERIFIED","raw_word_1=000030E0",
        "raw_word_2=000030EB","raw_word_3=0000724A","raw_word_4=0000727E"};
    assert(decode_data("0917",type17,item)&&item.values==raw_words);
    const std::vector<std::string> projection{"layout_status=UNVERIFIED","recent_distance_km=1251.2",
        "lifetime_distance_km=1252.3","recent_fuel_l=292.58","lifetime_fuel_l=293.10"};
    std::vector<std::string> candidate;
    assert(decode_type17_candidate("0917",type17,candidate)&&candidate==projection);
    const auto candidateReport=data_report(item);
    assert(candidateReport.find("camarodiag-j1979-mode09-data-offline-v2")!=std::string::npos);
    assert(candidateReport.find("\"candidate_projection\"")!=std::string::npos);
    assert(candidateReport.find("recent_distance_km=1251.2")!=std::string::npos);
    assert(candidateReport.find("raw_word_1=000030E0")!=std::string::npos);
    assert(decode_type17_candidate("0917","491701FFFFFFFFFFFFFFFE0000000100000000",candidate));
    const std::vector<std::string> boundary{"layout_status=UNVERIFIED","recent_distance_km=UNAVAILABLE",
        "lifetime_distance_km=429496729.4","recent_fuel_l=0.01","lifetime_fuel_l=0.00"};
    assert(candidate==boundary);
    assert(!decode_type17_candidate("0918",type17,candidate)&&candidate.empty());
    assert(!decode_type17_candidate("0917",type17.substr(0,type17.size()-2),candidate)&&candidate.empty());
    assert(!decode_type17_candidate("0917",type17+"00",candidate));
    assert(!decode_type17_candidate("0917",type17.substr(0,4)+"02"+type17.substr(6),candidate));
    assert(!decode_type17_candidate("0914","491401007B",candidate));
    assert(data_report(item).find("layout_status=UNVERIFIED")!=std::string::npos);
    assert(decode_data("0917",type17.substr(0,type17.size()-8)+"FFFFFFFF",item));
    assert(item.values.back()=="raw_word_4=FFFFFFFF");
    assert(rejected("0917",type17.substr(0,type17.size()-2)));
    assert(rejected("0917",type17+"00"));
    assert(rejected("0917",type17.substr(0,4)+"02"+type17.substr(6)));
    assert(rejected("0918",type17));
    assert(!decode_live_data("0917",type17,item));
    for(const auto& [type,kind]:std::vector<std::pair<std::string,std::string>>{
        {"13","certification_test_group_or_engine_family"},
        {"15","motorcycle_type_approval_category"},
        {"16","ignition_counters_engine_run_idle_time"},
        {"18","positive_kinetic_energy_engine_output_energy"},
        {"19","propulsion_system_active_time"}
    }){
        const std::string request="09"+type,prefix="49"+type;
        for(const auto& body:{std::string("00"),std::string("01AABBCC"),"FF"+std::string(8184,'A')}){
            assert(decode_data(request,prefix+body,item));
            const std::vector<std::string> rawExpected{"layout_status=UNKNOWN","semantic_type="+kind,"raw_body_hex="+body};
            assert(item.values==rawExpected);
            const auto report=data_report(item);
            assert(report.find("candidate_projection")==std::string::npos);
            assert(report.find("raw_body_hex="+body)!=std::string::npos);
            assert(!decode_live_data(request,prefix+body,item));
            assert(!decode_obfcm_candidate(request,prefix+body,candidate));
        }
        for(const auto& invalid:{prefix,prefix+"A",prefix+std::string(8188,'0'),std::string("7F0931"),std::string("491401007B")})
            assert(rejected(request,invalid));
    }
    struct HybridFixture {
        std::string request,raw;
        std::vector<std::string> values;
    };
    const HybridFixture hybridFixtures[]={
        {"091A","491A01000000010000000A0000007B000003E8FFFFFFFEFFFFFFFF",{"layout_status=UNVERIFIED","cd_engine_off_recent_distance_km=0.1","cd_engine_off_lifetime_distance_km=1.0","cd_engine_running_recent_distance_km=12.3","cd_engine_running_lifetime_distance_km=100.0","ci_recent_distance_km=429496729.4","ci_lifetime_distance_km=UNAVAILABLE"}},
        {"091B","491B010000000100000064FFFFFFFEFFFFFFFF",{"layout_status=UNVERIFIED","cd_recent_fuel_l=0.01","cd_lifetime_fuel_l=1.00","ci_recent_fuel_l=42949672.94","ci_lifetime_fuel_l=UNAVAILABLE"}},
        {"091C","491C01000000010000000A0000007B000003E8FFFFFFFEFFFFFFFF",{"layout_status=UNVERIFIED","cd_engine_off_recent_grid_energy_kwh=0.1","cd_engine_off_lifetime_grid_energy_kwh=1.0","cd_engine_running_recent_grid_energy_kwh=12.3","cd_engine_running_lifetime_grid_energy_kwh=100.0","recent_grid_energy_into_battery_kwh=429496729.4","lifetime_grid_energy_into_battery_kwh=UNAVAILABLE"}}
    };
    for(const auto& fixture:hybridFixtures){
        assert(decode_obfcm_candidate(fixture.request,fixture.raw,candidate)&&candidate==fixture.values);
        assert(decode_data(fixture.request,fixture.raw,item));
        const auto report=data_report(item);
        assert(report.find("camarodiag-j1979-mode09-data-offline-v2")!=std::string::npos);
        assert(report.find("\"candidate_projection\"")!=std::string::npos);
        assert(report.find("raw_word_1=00000001")!=std::string::npos);
        for(const auto& field:fixture.values)assert(report.find(field)!=std::string::npos);
        assert(!decode_obfcm_candidate(fixture.request,fixture.raw.substr(0,fixture.raw.size()-2),candidate)&&candidate.empty());
        assert(!decode_obfcm_candidate(fixture.request,fixture.raw+"00",candidate));
        assert(!decode_obfcm_candidate(fixture.request,fixture.raw.substr(0,4)+"02"+fixture.raw.substr(6),candidate));
        assert(!decode_type17_candidate(fixture.request,fixture.raw,candidate));
        assert(!decode_live_data(fixture.request,fixture.raw,item));
    }
    assert(!decode_obfcm_candidate("0914","491401007B",candidate));
    for(const auto& type: {std::string("1A"),std::string("1B"),std::string("1C")}){
        const unsigned words=type=="1B"?4:6;
        const std::string req="09"+type;
        std::string rx="49"+type+"01";
        for(unsigned i=1;i<words;++i)rx+="01020304";
        rx+="FFFFFFFF";
        assert(decode_data(req,rx,item));
        assert(item.values.size()==words+1&&item.values.front()=="layout_status=UNVERIFIED");
        assert(item.values.back()=="raw_word_"+std::to_string(words)+"=FFFFFFFF");
        assert(data_report(item).find("layout_status=UNVERIFIED")!=std::string::npos);
        assert(rejected(req,rx.substr(0,rx.size()-2)));
        assert(rejected(req,rx+"00"));
        assert(rejected(req,rx.substr(0,4)+"02"+rx.substr(6)));
        assert(rejected("0917",rx));
        assert(!decode_live_data(req,rx,item));
    }
    assert(decode_data("0910","49100102",item)&&item.values==std::vector<std::string>{"2"});
    assert(decode_data("0911","4911014754525F3030312E303032",item)&&item.values==std::vector<std::string>{"GTR_001.002"});
    assert(decode_data("0912","4912010956",item)&&item.values==std::vector<std::string>{"2390"});
    assert(!decode_data("0912","4912020956",item));
    assert(decode_live_data("0914","4914010000",item)&&item.values==std::vector<std::string>{"0 km"});
    assert(decode_live_data("0914","491401007B",item)&&item.values==std::vector<std::string>{"123 km"});
    assert(decode_live_data("0914","491401FFFE",item)&&item.values==std::vector<std::string>{"65534 km"});
    assert(decode_live_data("0914","491401FFFF",item)&&item.values==std::vector<std::string>{"MAX_OR_RESET"});
    assert(!decode_live_data("0914","491402007B",item));
    assert(!decode_live_data("0914","49140100",item));
    assert(!decode_live_data("0914","491401007B00",item));
    assert(!decode_data("0910","4910010200",item));
    assert(!decode_data("0911","4911014754525F3030312E3030",item));
    assert(decode_data("0902",vin,item));
    assert(item.info_type==2&&item.values.size()==1&&
        item.values[0]=="1G1FA1RXXR0123456");
    const auto json=data_report(item);
    assert(json.find("\"schema\":\"camarodiag-j1979-mode09-data-offline-v1\"")!=std::string::npos);
    assert(json.find("\"vin_observed\":null")!=std::string::npos);
    assert(json.find("\"physical_vehicle_verified\":false")!=std::string::npos);
    const auto calid=reply(4,std::string("CALID-123")+std::string(7,'\0'));
    assert(decode_data("0904",calid,item)&&item.values.size()==1&&
        item.values[0]=="CALID-123");
    const auto cvn=reply(6,std::string{char(1),char(0x23),char(0x45),char(0x67)});
    assert(decode_data("0906",cvn,item)&&item.values[0]=="01234567");
    const auto full_calid=reply(4,std::string(255*16,'A'),255);
    assert(full_calid.size()==8166&&decode_data("0904",full_calid,item));
    assert(item.values==std::vector<std::string>(255,std::string(16,'A')));
    assert(data_report(item).size()<64u*1024u);
    assert(rejected("0904",full_calid.substr(0,full_calid.size()-2)));
    assert(rejected("0904",full_calid+std::string(26,'0')));
    assert(decode_data("0906",reply(6,std::string(255*4,'\0'),255),item));
    assert(item.values==std::vector<std::string>(255,"00000000"));
    assert(rejected("0906","490600"));
    const auto name=reply(10,std::string("ECM1-Powertrain")+std::string(5,'\0'));
    assert(decode_data("090A",name,item)&&item.values[0]=="ECM1-Powertrain");
    std::string spark(32,'\0');
    spark[1]=10;spark[3]=20;spark[5]=3;spark[7]=6;
    const auto spark_rx=reply(8,spark,16);
    assert(decode_data("0908",spark_rx,item));
    assert(item.values.size()==9&&
        item.values[0]=="general_denominator=10"&&
        item.values[1]=="ignition_cycles=20"&&
        item.values[2]=="catalyst-bank-1=3/6"&&
        item.values[3]=="catalyst-bank-2=0/0");
    const auto diesel_rx=reply(11,std::string(36,'\0'),18);
    assert(decode_data("090B",diesel_rx,item)&&item.values.size()==10&&
        item.values.back()=="fuel-system=0/0");
    const auto record13=reply(13,std::string(2,'\0')+"MODULE-BUILD-01");
    assert(decode_data("090D",record13,item)&&item.values.size()==1&&
        item.values[0]=="MODULE-BUILD-01");
    const auto record15=reply(15,"ABCDEFGHIJKLMNOPQ");
    assert(decode_data("090F",record15,item)&&
        item.values[0]=="ABCDEFGHIJKLMNOPQ");
    assert(rejected("0908",spark_rx.substr(0,spark_rx.size()-2)));
    assert(rejected("090D",record15));
    // The full count-byte limit is common to selected and archive paths.
    // Blank strings must remain readable as old raw evidence, never as
    // selected identity. A failed decode must clear the previous result.
    assert(decode_live_data("0904",full_calid,item)&&item.values.size()==255);
    assert(decode_live_data("0906",reply(6,std::string(255*4,'\0'),255),item)&&item.values.size()==255);
    for(const auto& [req,rx]:std::vector<std::pair<std::string,std::string>>{
        {"0904",reply(4,std::string(254*16,'A')+std::string(16,' '),255)},
        {"090A",reply(10,"    -"+std::string(15,'A'))},
        {"090A",reply(10,"ECM1-"+std::string(15,' '))},
        {"090D",reply(13,std::string(17,' '))},
        {"090F",reply(15,std::string(16,'\0')+" ")}}){
        assert(decode_data(req,rx,item));
        assert(!decode_live_data(req,rx,item));
        assert(item.values.empty()&&item.request_hex.empty()&&item.response_hex.empty());
    }
    assert(decode_live_data("090D",record13,item));
    assert(decode_live_data("090F",record15,item));
    assert(decode_live_data("090A",name,item));
    const auto metachar=reply(4,std::string("A\\\"B")+std::string(12,'\0'));
    assert(decode_data("0904",metachar,item));
    assert(data_report(item).find("A\\\\\\\"B")!=std::string::npos);
    item.values[0]="FORGED";
    bool refused=false;
    try{(void)data_report(item);}catch(const std::invalid_argument&){refused=true;}
    assert(refused);
    assert(rejected("0902",reply(4,"1G1FA1RXXR0123456")));
    assert(rejected("0902",vin.substr(0,vin.size()-2)));
    assert(rejected("0902",reply(2,"1G1FA1RXXR01234I6")));
    assert(rejected("0904",reply(4,std::string("ABC\0DEF",7)+std::string(9,'\0'))));
    assert(rejected("0906",reply(6,std::string{char(1),char(2),char(3),char(4)},2)));
    assert(rejected("090A",reply(10,std::string("ECM1/Powertrain")+std::string(5,'\0'))));
    assert(rejected("0900","490080000001"));
    assert(rejected("0902","7F0912"));
    assert(rejected("0902","4902GG"));
    char dir[]="/tmp/camarodiag-mode09-data-XXXXXX";
    assert(mkdtemp(dir)!=nullptr);
    const auto output=(std::filesystem::path(dir)/"data.json").string();
    std::vector<char> buffer(output.begin(),output.end());buffer.push_back(0);
    char app[]="camarodiag-native",command[]="--inspect-j1979-mode09-data",
         request[]="0902";
    std::vector<char> response(vin.begin(),vin.end());response.push_back(0);
    char* args[]{app,command,request,response.data(),buffer.data()};
    assert(inspect_data_cli(5,args)==0);
    std::ifstream saved(output,std::ios::binary);
    const std::string data((std::istreambuf_iterator<char>(saved)),
                            std::istreambuf_iterator<char>());
    assert(data.find("\"values\":[\"1G1FA1RXXR0123456\"]")!=std::string::npos);
    assert(inspect_data_cli(5,args)==2);
    assert(inspect_data_cli(4,args)==2);
    assert(std::filesystem::remove(output));
    assert(std::filesystem::remove(dir));
    return 0;
}
