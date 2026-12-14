#include "knowledge_native.hpp"
#include <cassert>
#include <array>
#include <string>
#include <stdexcept>
#include <openssl/crypto.h>
int main(){
    const std::string id(32,'a');
    constexpr auto wrap="ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";
    const std::string envelope="QEFCQ0RFRkdISUpLwlW/glRzwwxaO1ojiUdffQOfj5DhVbHJdueOG3z30R2UUK388oDUi61Tbp3Z2TqR";
    auto key=cd::knowledge::open_build_key(id,id,wrap,envelope);
    assert(key.size()==32);
    for(std::size_t i=0;i<key.size();++i)assert(key[i]==i);
    OPENSSL_cleanse(key.data(),key.size());
    auto rejects=[](auto operation){bool rejected=false;try{operation();}catch(const std::exception&){rejected=true;}assert(rejected);};
    rejects([&]{(void)cd::knowledge::open_build_key(std::string(32,'b'),id,wrap,envelope);});
    auto bad=envelope;bad.back()='A';
    rejects([&]{(void)cd::knowledge::open_build_key(id,id,wrap,bad);});
    rejects([&]{(void)cd::knowledge::verify_manifest("{}",std::string(88,'A'));});
    const std::array<unsigned char,6> a{0,1,2,3,4,5};
    const std::array<unsigned char,7> b{0,9,8,3,7,5,6};
    const auto r=cd::knowledge::compare(a,b);
    assert(r.changed==3&&r.changed_ranges==2&&r.compared==6&&r.reference_only==0&&r.candidate_only==1&&!r.equal());
    assert(cd::knowledge::compare(a,a).equal());
    assert(!cd::knowledge::compare(b,a).equal());
    assert(cd::knowledge::comparison_json(r).find("\"executionAuthorized\":false")!=std::string::npos);
}
