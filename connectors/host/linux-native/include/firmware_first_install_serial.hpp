#pragma once
#include "esp32_first_install_rom.hpp"
#include "firmware_usb_authenticated.hpp"

namespace cd::firmware_usb {
namespace first=cd::esp32_first_install;

// Composition of the first-install ROM engine with the exclusive native
// USB transport. The provisioner, not the package or USB descriptor, must
// independently establish the board, nonce, capacity and blank admission.
// The ROM transaction independently verifies the entire blank flash.
class QualifiedFirstInstallSerial final:public first::QualifiedRomLink {
    using Clock=std::chrono::steady_clock;
    using Device=first::Device;
    std::function<Device()> independent_inspection_;
    std::function<bool()> retained_;
    std::function<std::string(unsigned)> reconnect_;
    Device bound_{};
    auth::Key credential_{};
    std::unique_ptr<Serial> serial_;
    bool closed_{},restart_attempted_{};

    static bool valid(const Device& d){
        return d.qualified_usb&&d.blank_verified&&fw::nonzero(d.board)&&fw::nonzero(d.nonce)&&
            (d.flash_bytes==4194304||d.flash_bytes==8388608||d.flash_bytes==first::max_flash);
    }
    static bool same(const Device& a,const Device& b){
        return valid(a)&&valid(b)&&fw::equal(a.board,b.board)&&fw::equal(a.nonce,b.nonce)&&
            a.revision==b.revision&&a.flash_bytes==b.flash_bytes;
    }
    bool retained()const noexcept{
        try{return !closed_&&retained_&&retained_();}
        catch(...){return false;}
    }
public:
    QualifiedFirstInstallSerial(const std::string& path,const auth::Key& credential,
        std::function<Device()> independent_inspection,std::function<bool()> retained,
        std::function<std::string(unsigned)> reconnect):
        independent_inspection_(std::move(independent_inspection)),retained_(std::move(retained)),
        reconnect_(std::move(reconnect)){
        require(independent_inspection_&&reconnect_&&this->retained()&&fw::nonzero(credential),
            "Independent first-install admission and provisioned credential required");
        bound_=independent_inspection_();
        require(valid(bound_)&&current(),"Independent blank board admission required");
        serial_=std::make_unique<Serial>(path,[this]{return current();});
        credential_=credential;
    }
    QualifiedFirstInstallSerial(const QualifiedFirstInstallSerial&)=delete;
    QualifiedFirstInstallSerial& operator=(const QualifiedFirstInstallSerial&)=delete;
    ~QualifiedFirstInstallSerial()override{close();}
    bool current()override{
        try{return !restart_attempted_&&retained()&&independent_inspection_&&
            same(bound_,independent_inspection_());}
        catch(...){return false;}
    }
    Device inspection()override{
        require(current(),"Qualified ROM board admission lost");return bound_;
    }
    void write(std::span<const std::uint8_t> data,unsigned timeout)override{
        require(serial_&&current(),"Qualified ROM link unavailable");
        serial_->write(data,timeout);
    }
    int read_byte(unsigned timeout)override{
        require(serial_&&current(),"Qualified ROM link unavailable");
        return serial_->read_byte(timeout);
    }
    fw::Identity reboot_and_verify(unsigned timeout)override{
        require(serial_&&current()&&timeout>0&&timeout<=60000,"First-install restart not admitted");
        restart_attempted_=true;
        const auto end=Clock::now()+std::chrono::milliseconds(timeout);
        serial_.reset();
        try{
            // The caller must observe the physical restart and explicitly
            // select the native USB connection. No automatic reset or retry.
            const auto path=reconnect_(timeout);
            const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(end-Clock::now()).count();
            require(retained()&&left>0,"First-install reconnection expired");
            AuthenticatedSession fresh(std::make_unique<Serial>(path,[this]{return retained();}),
                credential_,bound_.board,[this]{return retained();},
                static_cast<unsigned>(std::min<std::int64_t>(left,10000)));
            const auto admission=fresh.admission();
            require(retained()&&Clock::now()<end&&fw::equal(admission.identity.board,bound_.board)&&
                !fw::equal(admission.nonce,bound_.nonce),"Fresh authenticated board identity not proved");
            close();
            return admission.identity;
        }catch(...){close();throw;}
    }
    void close()noexcept override{
        if(closed_)return;
        closed_=true;serial_.reset();auth::clear(credential_);
    }
};
}
