#define CD_PROVISION_KEYS_TEST
#include "../tools/provision_esp32_keys.cpp"
#include <cassert>
#include <cstdlib>

int main(){
    char dir[]="/tmp/cd-provision-XXXXXX";
    require(mkdtemp(dir)!=nullptr,"Cannot create private test root");
    const std::filesystem::path root(dir);
    struct Cleanup{
        std::filesystem::path path;
        ~Cleanup(){std::error_code ec;std::filesystem::remove_all(path,ec);}
    } cleanup{root};
    const auto publisher=root/"publisher";
    // Ephemeral fixture only: never used as a production credential.
    constexpr std::string_view pass="temporary-ci-fixture-passphrase";
    initialize_publisher(publisher,{reinterpret_cast<const unsigned char*>(pass.data()),pass.size()});
    Directory trusted(publisher,false);
    const auto der=trusted.read("publisher.der",1,2048);
    const auto pin=trusted.read("publisher.sha256",32,32);
    const auto pem=trusted.read("publisher.pem",1,65536);
    const std::string pem_text(pem.begin(),pem.end());
    assert(pem_text.starts_with("-----BEGIN ENCRYPTED PRIVATE KEY-----"));
    const auto actual=digest(der);
    assert(CRYPTO_memcmp(pin.data(),actual.data(),actual.size())==0);
    const auto id1=initialize_board(publisher,root/"one");
    const auto id2=initialize_board(publisher,root/"two");
    assert(id1!=id2&&id1.size()==32&&id2.size()==32);
    Directory one(root/"one",false),two(root/"two",false);
    auto a=one.read((id1+".key").c_str(),32,32);
    auto b=two.read((id2+".key").c_str(),32,32);
    assert(a!=b);
    OPENSSL_cleanse(a.data(),a.size());OPENSSL_cleanse(b.data(),b.size());
    assert(one.read("publisher.der",1,2048)==der&&two.read("publisher.sha256",32,32)==pin);
    auto fails=[](auto&& action){try{action();return false;}catch(const std::exception&){return true;}};
    assert(fails([&]{(void)initialize_board(publisher,root/"one");}));
    assert(fails([&]{initialize_publisher(publisher,{reinterpret_cast<const unsigned char*>(pass.data()),pass.size()});}));
    std::filesystem::create_directory_symlink(publisher,root/"alias");
    assert(fails([&]{(void)initialize_board(root/"alias",root/"three");}));
    assert(chmod((publisher/"publisher.sha256").c_str(),0644)==0);
    assert(fails([&]{(void)initialize_board(publisher,root/"three");}));
    assert(chmod((publisher/"publisher.sha256").c_str(),0600)==0);
    // Tamper the pin without changing its length.
    {
        Fd fd(open((publisher/"publisher.sha256").c_str(),O_WRONLY|O_NOFOLLOW|O_CLOEXEC));
        const unsigned char changed=static_cast<unsigned char>(pin[0]^1);
        assert(write(fd.n,&changed,1)==1);
    }
    assert(fails([&]{(void)initialize_board(publisher,root/"three");}));
    assert(!std::filesystem::exists(root/"three"));
    std::cout<<"Offline provisioning tests passed (ephemeral keys only).\n";
}
