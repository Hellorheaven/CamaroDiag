#include "recovery_journal.hpp"
#include "native_evidence_io.hpp"
#include <algorithm>
#include <array>
#include <charconv>
#include <memory>
#include <optional>
#include <openssl/evp.h>
#include <set>
#include <stdexcept>
#include <vector>

namespace cd::recovery {
namespace {
using V=json::Value;
using Object=V::Object;
void require(bool ok,const char* why){if(!ok)throw std::invalid_argument(why);}
V str(std::string_view s){return V{std::string(s)};}
V num(std::uint64_t n){return V{json::Integer{std::to_string(n)}};}
V flag(bool b){return V{b};}
V optional_number(const std::optional<std::uint64_t>& n){return n?num(*n):V{};}
std::span<const std::uint8_t> bytes(std::string_view s){
    return {reinterpret_cast<const std::uint8_t*>(s.data()),s.size()};
}
int digit(char c){
    if(c>='0'&&c<='9')return c-'0';
    if(c>='a'&&c<='f')return c-'a'+10;
    if(c>='A'&&c<='F')return c-'A'+10;
    return -1;
}
std::string hex(std::span<const std::uint8_t> data,bool upper=false){
    const char* alphabet=upper?"0123456789ABCDEF":"0123456789abcdef";
    std::string result;result.reserve(data.size()*2);
    for(auto b:data){result+=alphabet[b>>4];result+=alphabet[b&15];}
    return result;
}
std::array<std::uint8_t,32> unhex(std::string_view s){
    require(s.size()==64,"Invalid SHA-256 field");
    std::array<std::uint8_t,32> out{};
    for(std::size_t i=0;i<out.size();++i){
        const auto a=digit(s[2*i]),b=digit(s[2*i+1]);
        require(a>=0&&b>=0,"Invalid SHA-256 field");
        out[i]=static_cast<std::uint8_t>((a<<4)|b);
    }
    return out;
}
bool region_valid(std::string_view s){
    return s=="CALIBRATION"||s=="PROGRAM_FLASH"||s=="DATA_FLASH"||s=="EXTERNAL_EEPROM"||s=="OTHER";
}
template<class T>T integer(std::string_view s){
    T n{};
    const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n);
    require(!s.empty()&&ec==std::errc{}&&end==s.data()+s.size(),"Invalid journal integer");
    return n;
}
std::vector<std::string_view> split(std::string_view s,char separator){
    std::vector<std::string_view> out;
    while(true){
        require(out.size()<8,"Too many journal fields");
        const auto i=s.find(separator);
        out.push_back(s.substr(0,i));
        if(i==s.npos)break;
        s.remove_prefix(i+1);
    }
    return out;
}
class Lines{
    std::string_view rest_;
public:
    explicit Lines(std::string_view raw):rest_(raw){
        require(!raw.empty()&&raw.size()<=max_journal&&raw.back()=='\n',"Incomplete or oversized recovery journal");
    }
    bool empty()const{return rest_.empty();}
    std::string_view next(){
        const auto end=rest_.find('\n');
        require(end!=rest_.npos&&end>0,"Empty recovery journal row");
        auto line=rest_.substr(0,end);rest_.remove_prefix(end+1);return line;
    }
};
std::string header_field(std::string_view s){
    require(!s.empty()&&s.size()<=87380&&s.size()%4!=1,"Invalid Android identity base64");
    std::string out;out.reserve(s.size()*3/4);
    unsigned pending=0,bits=0;
    for(char c:s){
        int n=-1;
        if(c>='A'&&c<='Z')n=c-'A';
        else if(c>='a'&&c<='z')n=c-'a'+26;
        else if(c>='0'&&c<='9')n=c-'0'+52;
        else if(c=='-')n=62;else if(c=='_')n=63;
        require(n>=0,"Invalid Android identity base64");
        pending=(pending<<6)|static_cast<unsigned>(n);bits+=6;
        if(bits>=8){bits-=8;out+=static_cast<char>((pending>>bits)&255u);}
        pending&=(1u<<bits)-1;
    }
    require(pending==0&&out.size()<=65535&&json::valid_text(out,65535),"Noncanonical Android identity");
    return out;
}
struct Baseline {
    SectorKey key;
    std::string before,after;
    bool operator==(const Baseline&)const=default;
};
std::string address_hex(std::uint64_t address,bool upper=false){
    char buffer[16];
    const auto r=std::to_chars(buffer,buffer+sizeof(buffer),address,16);
    require(r.ec==std::errc{},"Invalid sector address");
    std::string out(buffer,r.ptr);
    if(upper)for(auto& c:out)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
    return out;
}
void append_utf8(std::string& out,unsigned c){
    if(c<=0x7f)out+=static_cast<char>(c);
    else if(c<=0x7ff){
        out+=static_cast<char>(0xc0|(c>>6));out+=static_cast<char>(0x80|(c&63));
    }else if(c<=0xffff){
        out+=static_cast<char>(0xe0|(c>>12));out+=static_cast<char>(0x80|((c>>6)&63));out+=static_cast<char>(0x80|(c&63));
    }else{
        out+=static_cast<char>(0xf0|(c>>18));out+=static_cast<char>(0x80|((c>>12)&63));
        out+=static_cast<char>(0x80|((c>>6)&63));out+=static_cast<char>(0x80|(c&63));
    }
}
class Reader{
    std::span<const std::uint8_t> rest_;
public:
    explicit Reader(std::span<const std::uint8_t> data):rest_(data){}
    std::span<const std::uint8_t> take(std::size_t n){
        require(n<=rest_.size(),"Truncated Android sector envelope");
        const auto out=rest_.first(n);rest_=rest_.subspan(n);return out;
    }
    std::uint64_t number(unsigned n){
        std::uint64_t out=0;for(auto b:take(n))out=(out<<8)|b;return out;
    }
    bool empty()const{return rest_.empty();}
    std::string utf(){
        const auto length=number(2);
        const auto raw=take(static_cast<std::size_t>(length));
        std::vector<unsigned> units;units.reserve(raw.size());
        for(std::size_t i=0;i<raw.size();){
            unsigned c=raw[i++];
            if(c>=1&&c<=0x7f){}
            else if(c>=0xc0&&c<=0xdf){
                require(i<raw.size()&&(raw[i]&0xc0)==0x80,"Invalid modified UTF-8");
                c=((c&31)<<6)|(raw[i++]&63);
                require(c==0||c>=0x80,"Overlong modified UTF-8");
            }else if(c>=0xe0&&c<=0xef){
                require(i+1<raw.size()&&(raw[i]&0xc0)==0x80&&(raw[i+1]&0xc0)==0x80,"Invalid modified UTF-8");
                c=((c&15)<<12)|((raw[i]&63)<<6)|(raw[i+1]&63);i+=2;
                require(c>=0x800,"Overlong modified UTF-8");
            }else throw std::invalid_argument("Invalid modified UTF-8 code unit");
            units.push_back(c);
        }
        std::string out;
        for(std::size_t i=0;i<units.size();++i){
            unsigned c=units[i];
            if(c>=0xd800&&c<=0xdbff){
                require(i+1<units.size()&&units[i+1]>=0xdc00&&units[i+1]<=0xdfff,"Unpaired Java surrogate");
                c=0x10000+((c-0xd800)<<10)+(units[++i]-0xdc00);
            }else require(c<0xdc00||c>0xdfff,"Unpaired Java surrogate");
            append_utf8(out,c);
        }
        return out;
    }
};
void match(const Baselines& expected,const SectorKey& key,const std::string& digest,std::span<const std::uint8_t> payload){
    const auto it=expected.find(key);
    require(it!=expected.end()&&it->second==digest&&sha256(payload)==digest,"Sector descriptor or original bytes differ");
}
}
std::string normalize_digest(std::string_view value){return hex(unhex(value));}
std::string sha256(std::span<const std::uint8_t> value){
    char hash[65]{};
    if(!evidenceio::sha256(value,hash))throw std::runtime_error("Recovery SHA-256 unavailable");
    return hash;
}
std::string snapshot_digest(std::string_view journal,const std::map<std::string,std::string>& envelopes){
    using Context=std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)>;
    Context ctx(EVP_MD_CTX_new(),EVP_MD_CTX_free);
    if(!ctx||EVP_DigestInit_ex(ctx.get(),EVP_sha256(),nullptr)!=1)throw std::runtime_error("Recovery digest initialization failed");
    auto update=[&](std::span<const std::uint8_t> s){
        if(EVP_DigestUpdate(ctx.get(),s.data(),s.size())!=1)throw std::runtime_error("Recovery digest update failed");
    };
    update(unhex(journal));
    require(envelopes.size()<=max_sectors,"Too many sector envelopes");
    for(const auto& [name,digest]:envelopes){
        require(!name.empty()&&name.size()<=4096&&name.find_first_of("/\\")==name.npos&&
            json::valid_text(name,4096),"Invalid sector evidence filename");
        const auto n=static_cast<std::uint32_t>(name.size());
        const std::array<std::uint8_t,4> count{static_cast<std::uint8_t>(n),static_cast<std::uint8_t>(n>>8),
            static_cast<std::uint8_t>(n>>16),static_cast<std::uint8_t>(n>>24)};
        update(count);update(bytes(name));update(unhex(digest));
    }
    std::array<std::uint8_t,32> out{};unsigned length=0;
    if(EVP_DigestFinal_ex(ctx.get(),out.data(),&length)!=1||length!=out.size())
        throw std::runtime_error("Recovery digest finalization failed");
    return hex(out,true);
}
bool valid_vin(std::string_view s){
    return s.size()==17&&std::all_of(s.begin(),s.end(),[](char c){
        return (c>='0'&&c<='9')||(c>='A'&&c<='Z'&&c!='I'&&c!='O'&&c!='Q');
    });
}
void AndroidIdentity::validate()const{
    for(const auto* s:{&family,&controller,&firmware})
        require(s->size()<=65535&&json::valid_text(*s,65535),"Invalid explicit Android target identity");
    require(valid_vin(vin),"Invalid explicit Android VIN");
}
Journal android_journal(std::string_view raw,const AndroidIdentity& identity){
    identity.validate();Lines lines(raw);
    const auto header=lines.next();
    const auto fields=split(header,'\t');
    require(fields.size()==5&&fields[0]=="CAMARODIAG-ECU-JOURNAL-V1","Unsupported Android journal schema");
    const AndroidIdentity found{header_field(fields[1]),header_field(fields[2]),header_field(fields[3]),std::string(fields[4])};
    require(found==identity,"Journal identity does not match declared target");
    auto tail=sha256(bytes(header));
    std::vector<Baseline> baseline;
    std::optional<Baseline> flight;
    std::size_t records=0,completed=0,readbacks=0;
    bool erase=false,done=false;
    V last;
    while(!lines.empty()){
        const auto row=lines.next();const auto f=split(row,'\t');
        ++records;
        require(f.size()==8&&f[0]==std::to_string(records),"Invalid Android journal row");
        (void)integer<std::int64_t>(f[1]);
        const auto address=integer<std::uint64_t>(f[4]);
        require(address<=INT64_MAX&&region_valid(f[3]),"Invalid Android sector scope");
        const auto stage=f[2];
        Baseline sector{{std::string(f[3]),address},normalize_digest(f[5]),normalize_digest(f[6])};
        const auto prefix=row.substr(0,row.rfind('\t'));
        tail=sha256(bytes(tail+"\t"+std::string(prefix)));
        require(tail==f[7],"Android journal hash-chain mismatch");
        require(!done,"Record after completed Android transaction");
        if(stage=="BASELINE_CHECKED"){
            require(!erase&&!flight&&baseline.size()<max_sectors&&
                (baseline.empty()||(sector.key.region==baseline.front().key.region&&sector.key.address>baseline.back().key.address)),
                "Invalid Android original-sector sequence");
            baseline.push_back(sector);
        }else if(stage=="BEFORE_ERASE"){
            require(!flight&&completed<baseline.size()&&sector==baseline[completed],"Erase intent not tied to original");
            erase=true;flight=sector;
        }else if(stage=="VERIFIED_AFTER_WRITE"){
            require(flight&&*flight==sector,"Write receipt not tied to active sector");++completed;flight.reset();
        }else if(stage=="FINAL_READBACK_VERIFIED"){
            require(!flight&&!baseline.empty()&&completed==baseline.size()&&readbacks<baseline.size()&&
                sector==baseline[readbacks],"Final readback out of sequence");
            ++readbacks;
        }else if(stage=="TRANSACTION_COMPLETED"){
            require(!flight&&!baseline.empty()&&completed==baseline.size()&&readbacks==baseline.size()&&
                sector==baseline.back(),"Premature Android completion");
            done=true;
        }else throw std::invalid_argument("Unsupported Android journal stage");
        last=str(stage);
    }
    const auto disposition=flight?"ERASE_OR_WRITE_MAY_BE_INCOMPLETE":!completed?"NO_ERASE_RECORDED":
        completed<baseline.size()?"ADDITIONAL_BASELINES_NOT_WRITTEN":done?"TRANSACTION_COMPLETION_RECORDED":
        readbacks?"FINAL_READBACK_INCOMPLETE":"ALL_RECORDED_SECTORS_VERIFIED";
    Journal result{V{Object{{"sequence_valid",flag(true)},{"records",num(records)},{"last_stage",last},
        {"baseline_sectors",num(baseline.size())},{"verified_sectors",num(completed)},{"final_readback_sectors",num(readbacks)},
        {"completion_recorded",flag(done)},{"recovery_disposition",str(disposition)},
        {"uncertain_address",flight?num(flight->key.address):V{}},{"uncertain_region",flight?str(flight->key.region):V{}}}},{}};
    for(const auto& sector:baseline)result.originals.emplace(sector.key,sector.before);
    return result;
}
Journal windows_journal(std::string_view raw){
    Lines lines(raw);
    std::map<std::uint64_t,std::string> phases,expected;
    std::set<std::uint64_t> crc,verified;
    bool preflight=false,destructive=false,done=false;
    std::optional<std::uint64_t> flight,recovery;
    std::size_t records=0;
    std::string last;
    auto all=[&](auto predicate){
        return std::all_of(phases.begin(),phases.end(),[&](const auto& entry){return predicate(entry.second);});
    };
    while(!lines.empty()){
        const auto row=json::parse(lines.next(),max_journal);++records;
        json::fields(row,{"Schema","UtcTimestamp","Phase","Address","Detail"});
        require(row.at("Schema").unsigned_integer()==3,"Unsupported Windows journal schema");
        const auto address=row.at("Address").unsigned_integer();
        require(address<=UINT32_MAX,"Invalid Windows address");
        const auto& phase=row.at("Phase").string();const auto& detail=row.at("Detail").string();
        (void)row.at("UtcTimestamp").string();
        require(!done&&!recovery,"Record after terminal Windows journal phase");last=phase;
        auto advance=[&](std::string_view previous){
            auto it=phases.find(address);
            require(it!=phases.end()&&it->second==previous,"Windows sector phase out of sequence");
            it->second=phase;
        };
        if(phase=="Prepared"){
            require(!preflight&&!phases.contains(address)&&phases.size()<max_sectors,"Invalid Windows prepared sequence");
            expected.emplace(address,normalize_digest(detail));phases.emplace(address,phase);
        }else if(phase=="OriginalCrcVerified"){
            require(!destructive&&expected.contains(address)&&!crc.contains(address)&&detail.size()==8&&
                std::all_of(detail.begin(),detail.end(),[](char c){return digit(c)>=0;}),"Invalid Windows original CRC receipt");
            preflight=true;advance("Prepared");crc.insert(address);
        }else if(phase=="OriginalBytesVerified"){
            require(!destructive&&crc.contains(address)&&!verified.contains(address)&&
                normalize_digest(detail)==expected.at(address),"Invalid Windows original SHA receipt");
            advance("OriginalCrcVerified");verified.insert(address);
        }else if(phase=="TestWriteAccepted"){
            require(!destructive,"Late Windows test-write receipt");advance("OriginalBytesVerified");
        }else if(phase=="EraseStarted"){
            require(!flight&&!phases.empty()&&verified.size()==expected.size()&&
                all([](const auto& s){return s=="TestWriteAccepted"||s=="WrittenBytesVerified";}),"Erase before all original receipts");
            advance("TestWriteAccepted");destructive=true;flight=address;
        }else if(phase=="EraseAcknowledged"||phase=="WriteStarted"||phase=="WrittenCrcVerified"||phase=="WrittenBytesVerified"){
            require(flight&&*flight==address,"Windows active-sector mismatch");
            advance(phase=="EraseAcknowledged"?"EraseStarted":phase=="WriteStarted"?"EraseAcknowledged":
                phase=="WrittenCrcVerified"?"WriteStarted":"WrittenCrcVerified");
            if(phase=="WrittenBytesVerified")flight.reset();
        }else if(phase=="FinalBytesVerified"){
            require(destructive&&!flight&&all([](const auto& s){return s=="WrittenBytesVerified"||s=="FinalBytesVerified";}),
                "Windows final readback out of sequence");advance("WrittenBytesVerified");
        }else if(phase=="Completed"){
            require(address==0&&destructive&&!flight&&!phases.empty()&&all([](const auto& s){return s=="FinalBytesVerified";}),
                "Premature Windows completion");done=true;
        }else if(phase=="RecoveryRequired")recovery=address;
        else throw std::invalid_argument("Unsupported Windows journal phase");
    }
    require(!expected.empty()&&verified.size()==expected.size(),"Not all Windows originals have physical-read receipts");
    std::size_t written=0,final=0;
    for(const auto& [address,phase]:phases){
        (void)address;
        if(phase=="WrittenBytesVerified"||phase=="FinalBytesVerified")++written;
        if(phase=="FinalBytesVerified")++final;
    }
    Journal result{V{Object{{"sequence_valid",flag(!recovery)},{"records",num(records)},{"last_stage",str(last)},
        {"baseline_sectors",num(expected.size())},{"verified_sectors",num(written)},{"final_readback_sectors",num(final)},
        {"completion_recorded",flag(done)},{"recovery_disposition",str(recovery?"RECOVERY_REQUIRED":done?"COMPLETED":"INTERRUPTED")},
        {"uncertain_address",optional_number(recovery?recovery:flight)}}},{}};
    for(const auto& [address,digest]:expected)result.originals.emplace(SectorKey{"E39_MAIN_FLASH",address},digest);
    return result;
}
Envelope android_envelope(std::string_view name,std::span<const std::uint8_t> raw,const AndroidIdentity& identity,const Baselines& expected){
    identity.validate();Reader r(raw);
    require(r.utf()=="CAMARODIAG-PHYSICAL-BLOCK-V1","Unknown Android sector envelope");
    const AndroidIdentity found{r.utf(),r.utf(),r.utf(),r.utf()};
    require(found==identity,"Android sector identity mismatch");
    const auto region=r.utf();const auto address=r.number(8),length=r.number(8);
    const auto digest=normalize_digest(r.utf());const auto stored=r.number(4);
    require(region_valid(region)&&address<=INT64_MAX&&length>0&&length<=max_android_block&&
        length<=static_cast<std::uint64_t>(INT64_MAX)-address&&stored==length,"Invalid Android sector descriptor");
    require(name==region+"-"+address_hex(address)+"-"+std::to_string(length)+".ecu-block","Android sector filename mismatch");
    auto payload=r.take(static_cast<std::size_t>(length));require(r.empty(),"Trailing Android sector bytes");
    const SectorKey key{region,address};match(expected,key,digest,payload);return {key,digest,payload};
}
Envelope windows_envelope(std::string_view name,std::span<const std::uint8_t> raw,const Baselines& expected){
    const auto prefix=raw.first(std::min<std::size_t>(1025,raw.size()));
    const auto end=std::find(prefix.begin(),prefix.end(),'\n');
    require(end!=prefix.end()&&end!=prefix.begin(),"Invalid Windows sector metadata length");
    const auto n=static_cast<std::size_t>(end-prefix.begin());
    const auto info=json::parse({reinterpret_cast<const char*>(raw.data()),n},1024);
    json::fields(info,{"Schema","Region","Address","Length","OriginalSha256"});
    require(info.at("Schema").unsigned_integer()==1&&info.at("Region").string()=="E39_MAIN_FLASH","Unsupported Windows envelope");
    const auto address=info.at("Address").unsigned_integer(),length=info.at("Length").unsigned_integer();
    require(address<=e39_image_bytes&&length>0&&length<=max_windows_block&&length<=e39_image_bytes-address,
        "Invalid Windows sector extent");
    auto formatted=address_hex(address,true);formatted.insert(0,8-formatted.size(),'0');
    require(name==formatted+"-"+std::to_string(length)+".ecu-block","Windows sector filename mismatch");
    const auto payload=raw.subspan(n+1);require(payload.size()==length,"Windows original length mismatch");
    const auto digest=normalize_digest(info.at("OriginalSha256").string());
    const SectorKey key{"E39_MAIN_FLASH",address};match(expected,key,digest,payload);return {key,digest,payload};
}
}
