#pragma once
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <cstdio>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <vector>
#include <openssl/crypto.h>

namespace cd::flexfuel_cross_os {
inline constexpr std::string_view command="--inspect-flexfuel-cross-os";
inline constexpr int size=0x300000, missing_prefix=160;
using Bytes=std::span<const unsigned char>;
struct Field { std::string_view key; int candidate_file_offset{}, equal_bytes{}, length{}; };
struct Window {
    std::string_view region;
    std::array<int,3> counts{};
    std::optional<int> offset, equal;
    int length{};
    std::vector<Field> fields;
};
struct Report { long os{}; bool reference_first{}; std::array<Window,2> windows; };
struct Signature { long os; std::string_view diag,engine; };
inline constexpr std::array signatures{
    Signature{12655008,"12655334","12656648"}, Signature{12655008,"12655333","12656646"},
    Signature{12644447,"12654295","12659865"}, Signature{12644447,"12663232","12663230"},
    Signature{12644447,"12654296","12659866"}, Signature{12654753,"12661085","12661080"}};
struct Definition { std::string_view key; int start,length; };
inline constexpr std::array definitions{
    Definition{"activation",0x48328,1},Definition{"sensor",0x48329,1},
    Definition{"diagnostic",0x29B3E,1},Definition{"frequency",0x4831E,2},
    Definition{"composition-threshold",0x4831C,2},Definition{"delay-volume",0x48310,4},
    Definition{"transition-volume",0x48314,4}};
inline std::optional<int> prefix(std::size_t n) {
    if(n==size)return 0;
    if(n==size-missing_prefix)return missing_prefix;
    return std::nullopt;
}
inline bool at(Bytes b,int offset,std::string_view value) {
    return std::equal(value.begin(),value.end(),b.begin()+offset);
}
inline bool is_reference(Bytes b,int p) {
    return at(b,0x20010-p,"12639121")&&at(b,0x24010-p,"12649183")&&at(b,0xCB010-p,"12648907")&&
        ((at(b,0x27810-p,"12645286")&&at(b,0x28010-p,"12655337")&&at(b,0x38010-p,"12650588"))||
         (at(b,0x27810-p,"12639126")&&at(b,0x28010-p,"12649180")&&at(b,0x38010-p,"12650587")));
}
inline bool informative(Bytes b) {
    return std::any_of(b.begin(),b.end(),[](unsigned char v){return v!=0&&v!=255;});
}
inline int equal_count(Bytes a,Bytes b) {
    int count=0;
    for(std::size_t i=0;i<a.size();++i)if(a[i]==b[i])++count;
    return count;
}
inline Window find(std::string_view region,Bytes a,Bytes b,int rp,int cp,
    int logical_start,int length,int min,int max) {
    Window w{};w.region=region;w.length=length;
    const int start=logical_start-rp;
    const std::array<int,3> widths{16,32,64};
    std::array<int,3> offsets{};
    for(std::size_t i=0;i<widths.size();++i){
        const int flank=widths[i];
        const auto left=a.subspan(start-flank,flank), right=a.subspan(start+length,flank);
        if(!informative(left)||!informative(right))continue;
        for(int offset=min-cp+flank;offset<=max-cp-length-flank;++offset){
            if(std::equal(left.begin(),left.end(),b.begin()+offset-flank)&&
                std::equal(right.begin(),right.end(),b.begin()+offset+length)){
                ++w.counts[i];offsets[i]=offset;
            }
        }
    }
    if(w.counts!=std::array<int,3>{1,1,1}||offsets[0]!=offsets[1]||offsets[0]!=offsets[2])return w;
    const int matched=offsets[0];
    w.offset=matched;w.equal=equal_count(a.subspan(start,length),b.subspan(matched,length));
    for(const auto& f:definitions){
        if(f.start<logical_start||f.start+f.length>logical_start+length)continue;
        const int dest=matched+f.start-logical_start;
        w.fields.push_back(Field{f.key,dest,equal_count(a.subspan(f.start-rp,f.length),b.subspan(dest,f.length)),f.length});
    }
    return w;
}
inline std::optional<Report> compare(Bytes first,Bytes second) {
    const auto fp=prefix(first.size()),sp=prefix(second.size());
    if(!fp||!sp)return std::nullopt;
    const bool fr=is_reference(first,*fp),sr=is_reference(second,*sp);
    if(fr==sr)return std::nullopt;
    const auto a=fr?first:second,b=fr?second:first;
    const int rp=fr?*fp:*sp,cp=fr?*sp:*fp;
    for(const auto& s:signatures){
        if(!at(b,0xCB010-cp,std::to_string(s.os))||!at(b,0x28010-cp,s.diag)||!at(b,0x38010-cp,s.engine))continue;
        return Report{s.os,fr,{find("Engine",a,b,rp,cp,0x48310,26,0x38000,0x80000),
            find("EngineDiag",a,b,rp,cp,0x29B3E,1,0x28000,0x38000)}};
    }
    return std::nullopt;
}
inline std::string json(const Report& r) {
    const auto nullable=[](std::optional<int> n){return n?std::to_string(*n):std::string("null");};
    int total=0;
    std::string windows="[";
    for(const auto& w:r.windows){
        if(windows.size()>1)windows+=',';
        windows+="{\"region\":\""+std::string(w.region)+"\",\"matchCounts\":["+
            std::to_string(w.counts[0])+","+std::to_string(w.counts[1])+","+std::to_string(w.counts[2])+
            "],\"candidateWindowOffset\":"+nullable(w.offset)+",\"equalWindowBytes\":"+nullable(w.equal)+
            ",\"windowBytes\":"+std::to_string(w.length)+",\"fields\":[";
        bool first=true;
        for(const auto& f:w.fields){
            if(!first)windows+=',';
            first=false;
            windows+="{\"key\":\""+std::string(f.key)+"\",\"candidateFileOffset\":"+std::to_string(f.candidate_file_offset)+
                ",\"equalBytes\":"+std::to_string(f.equal_bytes)+",\"length\":"+std::to_string(f.length)+"}";
            ++total;
        }
        windows+="]}";
    }
    return "{\"candidateOs\":"+std::to_string(r.os)+",\"referenceIsFirst\":"+(r.reference_first?"true":"false")+
        ",\"windows\":"+windows+"],\"schema\":\"camarodiag-flexfuel-cross-os-anchors-v1\",\"matchedFieldCount\":"+
        std::to_string(total)+",\"semanticIdentityVerified\":false,\"obdIdentifierVerified\":false,\"executionAuthorized\":false}";
}
inline int cli(int argc,char** argv){
    if(argc!=4||std::string_view(argv[1])!=command||!argv[2][0]||!argv[3][0]||argv[2][0]=='-'||argv[3][0]=='-'){
        std::fputs("Usage: --inspect-flexfuel-cross-os FIRST_BIN SECOND_BIN\n",stderr);return 2;
    }
    struct PrivateSnapshot {
        cd::evidenceio::Snapshot data;
        ~PrivateSnapshot(){if(data.bytes)OPENSSL_cleanse(data.bytes.get(),data.length);}
    } a,b;
    try{
        if(!cd::evidenceio::read_snapshot(argv[2],size,a.data)||!cd::evidenceio::read_snapshot(argv[3],size,b.data)){
            std::fputs("Cross-OS comparison failed: unsupported or unreadable local inputs.\n",stderr);return 2;
        }
        const auto report=compare(Bytes(a.data.bytes.get(),a.data.length),Bytes(b.data.bytes.get(),b.data.length));
        if(!report){std::fputs("No recognized cross-OS pair.\n",stderr);return 2;}
        std::puts(json(*report).c_str());return 0;
    }catch(...){std::fputs("Cross-OS comparison failed.\n",stderr);return 2;}
}
}
