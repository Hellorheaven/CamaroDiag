#include "linux_debug_catalog.hpp"
#include <cassert>
using namespace cd::debug;
int main(){
    const std::string sha(40,'a');
    const Pull p{117,"chore/unified-ci"};
    auto item=[&](int id,std::string prefix,std::string branch="chore/unified-ci",bool expired=false){
        return "{\"id\":"+std::to_string(id)+",\"name\":\""+prefix+sha+"\",\"expired\":"+(expired?"true":"false")+",\"size_in_bytes\":100,\"created_at\":\"2026-11-28T12:00:00Z\",\"expires_at\":\"2026-12-28T12:00:00Z\",\"workflow_run\":{\"id\":123,\"head_branch\":\""+branch+"\",\"head_sha\":\""+sha+"\"}}";
    };
    const auto good="CamaroDiag-Linux-desktop-debug-arm64-debian13-pr-117-";
    const auto rows=cd::json::parse("["+item(1,"CamaroDiag-debug-pr-117-")+","+item(2,"CamaroDiag-Linux-cli-debug-arm64-debian13-pr-117-")+","+item(3,good,"main")+","+item(4,good,"chore/unified-ci",true)+","+item(5,good)+"]");
    const auto result=select_artifact(rows,p,"desktop","arm64","debian13","2026-11-29T12:00:00Z");
    assert(result&&result->id==5&&result->url()=="https://github.com/Hellorheaven/CamaroDiag/actions/runs/123/artifacts/5");
    assert(!select_artifact(rows,p,"desktop","amd64","debian13","2026-11-29T12:00:00Z"));
    assert(!select_artifact(rows,p,"desktop","arm64","ubuntu24","2026-11-29T12:00:00Z"));
    assert(!select_artifact(rows,p,"desktop","arm64","debian13","2027-01-01T12:00:00Z"));
    const auto claims=cd::json::parse(R"({"iat":1000,"auth_time":990,"exp":4600,"sub":"owner","aud":"project","iss":"https://securetoken.google.com/project","email_verified":true,"owner_functional_tests":true,"firebase":{"sign_in_provider":"google.com"}})");
    assert(owner_claims(claims,"project",1010));assert(!owner_claims(claims,"other",1010));assert(!owner_claims(claims,"project",1300));
    auto modified=claims;auto& role=std::get<cd::json::Value::Object>(modified.data);
    role["owner_functional_tests"].data=false;assert(!owner_claims(modified,"project",1010));
    role["admin_accounts"].data=true;assert(owner_claims(modified,"project",1010));
    role.erase("owner_functional_tests");assert(owner_claims(modified,"project",1010));
    role["admin_accounts"].data=false;assert(!owner_claims(modified,"project",1010));
}
