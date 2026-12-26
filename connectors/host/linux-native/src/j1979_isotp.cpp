#define _POSIX_C_SOURCE 200809L
#include "j1979_isotp.h"
#include "j1979_pid_availability.hpp"
#include "j1979_can.h"
#include "j1979_freeze_scope.h"
#include "gmlan_identity.hpp"
#include "qualified_socket_internal.hpp"

#include <errno.h>
#include <fcntl.h>
#include <linux/can.h>
#include <linux/can/isotp.h>
#include <net/if.h>
#include <poll.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>
#include <array>
#include <memory>
#include <utility>

namespace {
// Own an opened socket until its descriptor is deliberately handed to the
// selected link. Every bind failure closes the descriptor automatically.
class UniqueSocket final {
public:
    explicit UniqueSocket(int fd) noexcept : fd_(fd) {}
    ~UniqueSocket() noexcept { if (fd_ >= 0) close(fd_); }
    UniqueSocket(const UniqueSocket &) = delete;
    UniqueSocket &operator=(const UniqueSocket &) = delete;
    int get() const noexcept { return fd_; }
    int release() noexcept { return std::exchange(fd_,-1); }
private:
    int fd_;
};
} // namespace

/* Linux ISO 15765-2 kernel socket: the only active transmitter is the
 * caller-selected CAN interface and physical ECU pair. No functional CAN
 * address, automatic discovery, 04/08 actuator operation or session retry.
 */
static uint64_t monotonic_ms(void) {
    struct timespec ts{};
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0;
    return (uint64_t)ts.tv_sec * 1000u + (uint64_t)ts.tv_nsec / 1000000u;
}
bool j1979_isotp_valid_interface(const char *name) {
    if (!name) return false;
    /* An external interface name may not be NUL-terminated. Never read
     * beyond the kernel's fixed IF_NAMESIZE boundary during validation. */
    size_t length = strnlen(name, IF_NAMESIZE);
    if (length == 0 || length >= IF_NAMESIZE) return false;
    for (size_t i = 0; i < length; ++i) {
        const char c = name[i];
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') ||
            (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.')
            continue;
        return false;
    }
    return true;
}
// OEM routes may use module pairs outside the standard J1979 7E0..7E7
// range. Only the private compiled-profile operation below can open those.
static bool qualified_pair(uint32_t tx,uint32_t rx){
    return tx>0&&rx>0&&tx!=rx&&tx<=0x1fffffffu&&rx<=0x1fffffffu&&
        (tx>0x7ffu)==(rx>0x7ffu)&&tx!=0x7dfu&&(tx&0x1fff0000u)!=0x18db0000u;
}
static bool open_impl(j1979_isotp_link *link,const char *name,uint32_t tx,uint32_t rx,
                      const volatile sig_atomic_t *cancel_flag,bool qualified) {
    if (!link) return false;
    *link = {};
    link->socket_fd = -1;
    if (!j1979_isotp_valid_interface(name) ||
        !(qualified?qualified_pair(tx,rx):j1979_can_physical_pair(tx, rx)) ||
        (cancel_flag && *cancel_flag))
        return false;
    unsigned index = if_nametoindex(name);
    if (!index) return false;
    UniqueSocket socket_owner{socket(PF_CAN,
        SOCK_DGRAM | SOCK_NONBLOCK | SOCK_CLOEXEC, CAN_ISOTP)};
    if (socket_owner.get() < 0) return false;
    /* Explicit physical IDs only; 29-bit extended CAN identity must be
     * encoded with the Linux CAN_EFF_FLAG on both ends. */
    uint32_t ext = tx > CAN_SFF_MASK ? CAN_EFF_FLAG : 0;
    struct sockaddr_can address = {};
    address.can_family = AF_CAN;
    address.can_ifindex = (int)index;
    address.can_addr.tp.rx_id = rx | ext;
    address.can_addr.tp.tx_id = tx | ext;
    if (bind(socket_owner.get(),
             reinterpret_cast<const sockaddr *>(&address),
             sizeof(address)) != 0) return false;
    link->socket_fd = socket_owner.release();
    link->interface_index = index;
    link->tx_can_id = tx;
    link->rx_can_id = rx;
    link->cancel_flag = cancel_flag;
    memcpy(link->interface_name, name, strlen(name) + 1u);
    return true;
}
bool j1979_isotp_open(j1979_isotp_link *link,const char *name,uint32_t tx,uint32_t rx,
                      const volatile sig_atomic_t *cancel_flag){
    return open_impl(link,name,tx,rx,cancel_flag,false);
}
static bool current_impl(void *context,bool qualified) {
    const auto *link = static_cast<const j1979_isotp_link *>(context);
    return link && link->socket_fd >= 0 && link->interface_index &&
        (!link->cancel_flag || !*link->cancel_flag) &&
        j1979_isotp_valid_interface(link->interface_name) &&
        (qualified?qualified_pair(link->tx_can_id,link->rx_can_id):j1979_can_physical_pair(link->tx_can_id, link->rx_can_id)) &&
        if_nametoindex(link->interface_name) == link->interface_index;
}
bool j1979_isotp_current(void *context){return current_impl(context,false);}
static int ready(const j1979_isotp_link *link, short events,
                 uint64_t deadline,bool qualified=false) {
    while (current_impl((void *)link,qualified)) {
        uint64_t now = monotonic_ms();
        if (!now || now >= deadline) return 1; /* timeout */
        uint64_t remaining = deadline - now;
        int wait_ms = remaining < 100u ? (int)remaining : 100;
        if (!wait_ms) wait_ms = 1;
        struct pollfd pfd{};
        pfd.fd=link->socket_fd;
        pfd.events=events;
        int rc = poll(&pfd, 1, wait_ms);
        if (rc < 0 && errno == EINTR) continue;
        if (rc < 0 || (pfd.revents & (POLLERR | POLLHUP | POLLNVAL))) return -1;
        if (rc == 0) continue;
        if (pfd.revents & events) return 0;
        return -1;
    }
    return -1;
}
static int exchange_scoped(void *context, const uint8_t *request,
                         size_t n, uint8_t *response,
                         size_t *response_size, unsigned timeout_ms,const cd::J1979FreezeScope* scope,unsigned mode=0,unsigned frame=0,bool gm_identity=false,bool gm_failure=false,bool flexfuel_candidate=false,bool qualified=false,const std::function<bool()>* qualified_before_send=nullptr,bool* qualified_send_attempted=nullptr) {
    auto *link = static_cast<j1979_isotp_link *>(context);
    if(!response_size)return -1;
    const auto capacity=*response_size;*response_size=0;
    if (!current_impl(link,qualified) ||
        !request || !(qualified?(n>=1&&n<=67):gm_identity?cd::gmlan::allowed_identity({request,n}):gm_failure?cd::gmlan::allowed_failure_query({request,n}):flexfuel_candidate?(cd::gmlan::allowed_flexfuel_candidate({request,n})||cd::gmlan::allowed_e39_calibration_read({request,n})||cd::gmlan::allowed_e39_boot_part_read({request,n})): scope?scope->allows(request,n):mode!=0?
            cd::j1979::pid::allows_bitmap({request,n},mode,frame):j1979_can_allowed_read(request,n)) ||
        !response || capacity == 0 ||
        capacity > J1979_CAN_MAX_PAYLOAD + 1u ||
        timeout_ms == 0 || timeout_ms > 2500)
        return -1;
    const uint64_t start = monotonic_ms();
    if (!start) return -1;
    const uint64_t deadline = start + timeout_ms;
    /* A queued prior response cannot be attributed to the current request.
     * Fail on a continuously busy socket rather than silently mixing ECUs. */
    bool queue_empty=false;
    for (unsigned drained = 0; drained < 64; ++drained) {
        std::array<uint8_t,J1979_CAN_MAX_PAYLOAD+1> stale{};
        ssize_t got = recv(link->socket_fd, stale.data(), stale.size(),
                           MSG_DONTWAIT);
        if (got < 0 && (errno == EAGAIN || errno == EWOULDBLOCK)) {queue_empty=true;break;}
        if (got < 0 && errno == EINTR) continue;
        if (got < 0 || !current_impl(link,qualified) || monotonic_ms() >= deadline)
            return -1;
        if (drained == 63) return -1;
    }
    if (!queue_empty || ready(link, POLLOUT, deadline,qualified) != 0 || !current_impl(link,qualified))
        return -1;
    // poll can wake after its requested timeout (scheduler latency).
    // Recheck immediately before the first and only transmission.
    if(qualified&&(!qualified_before_send||!(*qualified_before_send)()))return -1;
    if(!current_impl(link,qualified))return -1;
    const auto before_send = monotonic_ms();
    if (!before_send || before_send >= deadline) return -1;
    if(qualified&&qualified_send_attempted)*qualified_send_attempted=true;
    ssize_t sent = send(link->socket_fd, request, n, MSG_DONTWAIT);
    if (sent < 0 || (size_t)sent != n) return -1; /* No retry after uncertain TX */
    unsigned pending = 0;
    while (current_impl(link,qualified)) {
        int state = ready(link, POLLIN, deadline,qualified);
        if (state == 1) return pending ? -1 : 1;
        if (state != 0) return -1;
        ssize_t received = recv(link->socket_fd, response, capacity, MSG_DONTWAIT|MSG_TRUNC);
        if (received < 0 && errno == EINTR) continue;
        if (received < 0 && (errno == EAGAIN || errno == EWOULDBLOCK)) continue;
        if (received <= 0 || (size_t)received > J1979_CAN_MAX_PAYLOAD || (size_t)received > capacity)
            return -1;
        if (!current_impl(link,qualified) || monotonic_ms() >= deadline)
            return -1;
        /* A physically pinned ISO-TP socket still cannot attribute a
         * delayed or unsolicited payload to this particular request.
         * Validate the service, PID and (for Mode 02) the frame selector
         * before passing any answer to a caller or an evidence exporter. */
        if (response[0] == 0x7f) {
            if (received != 3 || response[1] != request[0] ||
                response[2] == 0) return -1;
            if (response[2] == 0x78) {
                if (++pending > 8) return -1;
                continue;
            }
        } else if (qualified) {
            if(!cd::qualified::matches_reply({request,n},{response,static_cast<size_t>(received)}))return -1;
        } else if (flexfuel_candidate && cd::gmlan::allowed_e39_boot_part_read({request,n})) {
            if(!cd::gmlan::decode_boot_part({response,static_cast<size_t>(received)}))return -1;
        } else if (flexfuel_candidate && cd::gmlan::allowed_e39_calibration_read({request,n})) {
            if(!cd::gmlan::matches_e39_memory_reply({request,n},{response,static_cast<size_t>(received)}))return -1;
        } else if (response[0] != static_cast<uint8_t>(request[0] + 0x40u) ||
                   (size_t)received < n ||
                   (n > 1 && memcmp(response + 1, request + 1, n - 1) != 0)) {
            return -1;
        }
        *response_size = (size_t)received;
        return 0;
    }
    return -1;
}
int j1979_isotp_exchange(void *context,const uint8_t *request,size_t n,uint8_t *response,size_t *size,unsigned timeout){
    return exchange_scoped(context,request,n,response,size,timeout,nullptr);
}
int j1979_isotp_exchange_pid_bitmap(void* context,const uint8_t* request,size_t n,uint8_t* response,size_t* size,unsigned timeout,unsigned mode,unsigned frame){
    if(mode!=1&&mode!=2&&mode!=8){if(size)*size=0;return -1;}
    return exchange_scoped(context,request,n,response,size,timeout,nullptr,mode,frame);
}
int j1979_isotp_exchange_gmlan_identity(void* context,const uint8_t* request,size_t n,
    uint8_t* response,size_t* size,unsigned timeout){
    return exchange_scoped(context,request,n,response,size,timeout,nullptr,0,0,true);
}
int j1979_isotp_exchange_gmlan_failure(void* context,const uint8_t* request,size_t n,
    uint8_t* response,size_t* size,unsigned timeout){
    return exchange_scoped(context,request,n,response,size,timeout,nullptr,0,0,false,true);
}
int j1979_isotp_exchange_flexfuel_candidate(void* context,const uint8_t* request,size_t n,
    uint8_t* response,size_t* size,unsigned timeout){
    const auto* link=static_cast<const j1979_isotp_link*>(context);
    if(!link||link->tx_can_id!=0x7e0||link->rx_can_id!=0x7e8){if(size)*size=0;return -1;}
    return exchange_scoped(context,request,n,response,size,timeout,nullptr,0,0,false,false,true);
}
namespace cd::hostfreeze {
int exchange(j1979_isotp_link& link,const J1979FreezeScope& scope,const uint8_t* request,size_t n,
    uint8_t* response,size_t* size,unsigned timeout){
    return exchange_scoped(&link,request,n,response,size,timeout,&scope);
}
}

bool j1979_isotp_close_checked(j1979_isotp_link *link) {
    if (!link) return false;
    const int fd=link->socket_fd;
    *link = {};
    link->socket_fd = -1;
    return fd<0||close(fd)==0;
}

void j1979_isotp_close(j1979_isotp_link *link) {
    (void)j1979_isotp_close_checked(link);
}

namespace cd::qualified::detail {
QualifiedSocket::QualifiedSocket(){link_.socket_fd=-1;}
QualifiedSocket::~QualifiedSocket(){
    close();
    // The target bytes are local temporary data; do not retain them.
    for(volatile std::uint8_t& b:write_)b=0;
}
bool QualifiedSocket::open(const char* interface,const Parameter& p,Bytes requested){
    if(ever_opened_||!p.route()||!p.default_session_verified()||!p.allows(requested)||
        std::none_of(qualified_parameters().begin(),qualified_parameters().end(),[&](const Parameter& candidate){return &candidate==&p;}))
        return false;
    ever_opened_=true;parameter_=&p;write_=p.write_request(requested);
    opened_=open_impl(&link_,interface,p.route()->tx(),p.route()->rx(),nullptr,true);
    return opened_;
}
bool QualifiedSocket::open(const char* interface,const Actuator& a){
    if(ever_opened_||!a.route()||
        std::none_of(qualified_actuators().begin(),qualified_actuators().end(),[&](const Actuator& candidate){return &candidate==&a;}))
        return false;
    ever_opened_=true;actuator_=&a;
    opened_=open_impl(&link_,interface,a.route()->tx(),a.route()->rx(),nullptr,true);
    return opened_;
}
bool QualifiedSocket::current()const noexcept{return opened_&&current_impl(const_cast<j1979_isotp_link*>(&link_),true);}
bool QualifiedSocket::close()noexcept{opened_=false;return j1979_isotp_close_checked(&link_);}
Data QualifiedSocket::exchange(Bytes q,unsigned timeout,const std::function<bool()>& before_send){
    if(!current()||q.empty()||timeout==0||timeout>2500||!before_send||!before_send())throw std::runtime_error("Physical scope unavailable");
    const auto& route=parameter_?*parameter_->route():*actuator_->route();
    bool allowed=false,identity=false,activating=false;
    if(q.size()==3&&q[0]==0x22){
        const auto did=static_cast<std::uint16_t>((unsigned(q[1])<<8)|q[2]);
        allowed=route.allows_read(did)||(parameter_&&did==parameter_->read_did());
    }else if(parameter_){
        if(cd::gmlan::allowed_identity(q)){allowed=true;identity=true;}
        else if(!write_attempted_&&std::equal(q.begin(),q.end(),write_.begin(),write_.end())){
            allowed=true;write_attempted_=true;
        }
    }else if(actuator_){
        const auto activate=actuator_->request();
        if(!activate_attempted_&&std::equal(q.begin(),q.end(),activate.begin(),activate.end())){
            allowed=true;activate_attempted_=true;activating=true;
        }else if(activation_may_have_transmitted_&&!cancel_attempted_&&q.size()==2&&q[0]==0xae&&q[1]==0){
            allowed=true;cancel_attempted_=true;
        }else if(activation_may_have_transmitted_&&cancel_attempted_&&!normal_attempted_&&q.size()==1&&q[0]==0x20){
            allowed=true;normal_attempted_=true;
        }
    }
    if(!allowed)throw std::runtime_error("Out-of-scope OEM request");
    std::array<std::uint8_t,J1979_CAN_MAX_PAYLOAD> buffer{};
    std::size_t n=buffer.size();
    const int rc=identity?j1979_isotp_exchange_gmlan_identity(&link_,q.data(),q.size(),buffer.data(),&n,timeout):
        exchange_scoped(&link_,q.data(),q.size(),buffer.data(),&n,timeout,nullptr,0,0,false,false,false,true,&before_send,activating?&activation_may_have_transmitted_:nullptr);
    if(rc||!n||!current())throw std::runtime_error("Unconfirmed physical exchange");
    return Data(buffer.begin(),buffer.begin()+n);
}
}
