#include "j1979_isotp.h"
#include "j1979_can.h"
#include <assert.h>
#include <cerrno>
#include <stdio.h>
#include <string.h>
#include <net/if.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <sys/time.h>
#include <unistd.h>
#include <initializer_list>
#include <vector>

/* Never opens a real CAN interface, even when vcan is installed. */

/* Real UNIX datagram sockets, no CAN interface or vehicle access: exercise
 * the production ISO-TP exchange loop with a peer process. The live lo
 * interface is used only for the existing link-current index check. */
static int simulated_exchange(std::vector<uint8_t> request,
    std::initializer_list<std::vector<uint8_t>> replies,
    uint8_t *response, size_t *size, unsigned stale_frames=0) {
    const unsigned loopback = if_nametoindex("lo");
    assert(loopback != 0);
    int pair[2]{-1, -1};
    assert(socketpair(AF_UNIX, SOCK_DGRAM, 0, pair) == 0);
    // A regression that rejects the request before TX must fail the test
    // rather than leave the peer blocked forever in recv() or send().
    const timeval io_limit{3, 0};
    assert(setsockopt(pair[1], SOL_SOCKET, SO_RCVTIMEO, &io_limit, sizeof(io_limit)) == 0);
    assert(setsockopt(pair[1], SOL_SOCKET, SO_SNDTIMEO, &io_limit, sizeof(io_limit)) == 0);
    // Different payload from the current answer, preloaded before TX.
    constexpr uint8_t stale[]{0x41,0x0c,0,0};
    for(unsigned i=0;i<stale_frames;++i)
        assert(send(pair[1],stale,sizeof(stale),0)==sizeof(stale));
    const pid_t child = fork();
    assert(child >= 0);
    if (child == 0) {
        close(pair[0]);
        uint8_t received[8]{};
        if(stale_frames>=64){
            // Block only for the bounded peer timeout. A request here
            // would mean that the busy queue was ignored, not drained.
            const timeval short_limit{0,100000};
            if(setsockopt(pair[1],SOL_SOCKET,SO_RCVTIMEO,&short_limit,sizeof(short_limit))!=0)
                _exit(4);
            const auto count=recv(pair[1],received,sizeof(received),0);
            _exit(count<0&&(errno==EAGAIN||errno==EWOULDBLOCK)?0:5);
        }
        const auto count = recv(pair[1], received, sizeof(received), 0);
        if (count != static_cast<ssize_t>(request.size()) ||
            memcmp(received, request.data(), request.size()) != 0)
            _exit(2);
        for (const auto& payload : replies) {
            if (send(pair[1], payload.data(), payload.size(), 0) !=
                static_cast<ssize_t>(payload.size()))
                _exit(3);
        }
        close(pair[1]);
        _exit(0);
    }
    close(pair[1]);
    j1979_isotp_link link{};
    link.socket_fd = pair[0];
    link.interface_index = loopback;
    link.tx_can_id = 0x7e0;
    link.rx_can_id = 0x7e8;
    memcpy(link.interface_name, "lo", 3);
    assert(j1979_isotp_current(&link));
    auto invalid = link;
    memset(invalid.interface_name, 'x', sizeof(invalid.interface_name));
    assert(!j1979_isotp_current(&invalid));
    invalid = link;
    invalid.tx_can_id = 0x7df;
    assert(!j1979_isotp_current(&invalid));
    invalid = link;
    invalid.rx_can_id = 0x7e9;
    assert(!j1979_isotp_current(&invalid));
    invalid = link;
    volatile sig_atomic_t cancelled = 1;
    invalid.cancel_flag = &cancelled;
    assert(!j1979_isotp_current(&invalid));
    const int result = j1979_isotp_exchange(
        &link, request.data(), request.size(), response, size, 2000);
    j1979_isotp_close(&link);
    int status = 0;
    assert(waitpid(child, &status, 0) == child);
    assert(WIFEXITED(status) && WEXITSTATUS(status) == 0);
    return result;
}

int main(void) {
    assert(j1979_isotp_valid_interface("can0"));
    assert(j1979_isotp_valid_interface("vcan2"));
    assert(j1979_isotp_valid_interface("can_if.2"));
    assert(!j1979_isotp_valid_interface(NULL));
    assert(!j1979_isotp_valid_interface(""));
    assert(!j1979_isotp_valid_interface("../can0/path"));
    assert(!j1979_isotp_valid_interface("can\n0"));
    assert(j1979_isotp_valid_interface("123456789012345"));
    assert(!j1979_isotp_valid_interface("1234567890123456"));
    char unterminatedInterface[IF_NAMESIZE];
    memset(unterminatedInterface, 'x', sizeof(unterminatedInterface));
    assert(!j1979_isotp_valid_interface(unterminatedInterface));
    j1979_isotp_link link{}; link.socket_fd=-1;
    /* Function must reject an unapproved physical pair before socket(). */
    assert(!j1979_isotp_open(&link,"can0",0x7df,0x7e8,NULL));
    assert(link.socket_fd==-1);
    assert(!j1979_isotp_current(&link));
    uint8_t request[2]={4,0},response[3]={0};
    size_t n=sizeof(response);
    assert(j1979_isotp_exchange(&link,request,1,response,&n,200)<0);
    j1979_isotp_close(&link);

    // Local pipe only: test that close errors retire the descriptor and
    // never retry it. No CAN interface or vehicle is needed.
    int handles[2]{};
    assert(pipe(handles)==0);
    link.socket_fd=handles[0];link.interface_index=1;
    assert(close(handles[0])==0);
    assert(!j1979_isotp_close_checked(&link)&&link.socket_fd==-1&&link.interface_index==0);
    assert(j1979_isotp_close_checked(&link));
    link.socket_fd=handles[1];
    assert(j1979_isotp_close_checked(&link)&&link.socket_fd==-1);

    /* A matching answer and a matching negative response reach the decoder. */
    uint8_t output[32]{};
    size_t length=sizeof(output);
    assert(simulated_exchange({1,0x0c},{{0x41,0x0c,0x1a,0xf8}},
                              output,&length)==0);
    assert(length==4 && output[0]==0x41 && output[1]==0x0c);
    length=sizeof(output);
    assert(simulated_exchange({1,0x0c},{{0x7f,1,0x11}},
                              output,&length)==0);
    assert(length==3 && output[2]==0x11);
    /* 0x78 is a non-terminal response pending; its deadline is not renewed. */
    length=sizeof(output);
    assert(simulated_exchange({1,0x0c},
                              {{0x7f,1,0x78},{0x41,0x0c,0x1a,0xf8}},
                              output,&length)==0);
    assert(length==4 && output[0]==0x41);
    // Port the Python stale/busy queue checks through the real native
    // transport loop, with local UNIX datagrams and no vehicle adapter.
    length=sizeof(output);
    assert(simulated_exchange({1,0x0c},
        {{0x7f,1,0x78},{0x41,0x0c,0x1a,0xf8}},output,&length,1)==0);
    assert(length==4&&output[2]==0x1a&&output[3]==0xf8);
    length=sizeof(output);
    assert(simulated_exchange({1,0x0c},{},output,&length,64)<0&&length==0);

    /* A socket bound to the right ECU must still reject a foreign service,
     * PID, freeze selector and malformed or uncorrelated negative answer. */
    for (const auto& wrong : std::vector<std::vector<uint8_t>>{
            {0x42,0x0c,0x1a,0xf8},
            {0x41,0x0d,0x1a,0xf8},
            {0x7f,3,0x11},
            {0x7f,1},
            {0x7f,1,0x00},
            {0x7f,1,0x78,0x00}}) {
        length=sizeof(output);
        assert(simulated_exchange({1,0x0c},{wrong},
                                  output,&length)<0);
        assert(length==0);
    }
    length=sizeof(output);
    assert(simulated_exchange({2,2,0},{{0x42,2,1,0x00,0x00}},
                              output,&length)<0);
    assert(length==0);
    length=sizeof(output);
    assert(simulated_exchange({2,2,0},{{0x42,2,0,0x00,0x00}},
                              output,&length)==0);
    assert(length==5 && output[2]==0);
    puts("Native Linux ISO-TP interface, physical scope and response attribution checks passed");
    return 0;
}
