#ifndef CAMARODIAG_LINUX_NATIVE_J1979_ISOTP_H
#define CAMARODIAG_LINUX_NATIVE_J1979_ISOTP_H
#ifdef __cplusplus
extern "C" {
#endif
#include <stdbool.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>

typedef struct {
    int socket_fd;
    unsigned interface_index;
    char interface_name[16];
    uint32_t tx_can_id, rx_can_id;
    const volatile sig_atomic_t *cancel_flag;
} j1979_isotp_link;

bool j1979_isotp_valid_interface(const char *name);
bool j1979_isotp_open(j1979_isotp_link *link, const char *interface_name,
                      uint32_t tx, uint32_t rx,
                      const volatile sig_atomic_t *cancel_flag);
bool j1979_isotp_current(void *context);
int j1979_isotp_exchange(void *context, const uint8_t *request,
                         size_t request_size, uint8_t *response,
                         size_t *response_size, unsigned timeout_ms);
/* Dedicated read-only bitmap path, pinned to mode and freeze selector. */
int j1979_isotp_exchange_pid_bitmap(void*,const uint8_t*,size_t,uint8_t*,size_t*,unsigned,unsigned mode,unsigned frame);
/* Dedicated GM identity scope; standard J1979 admission is unchanged. */
int j1979_isotp_exchange_gmlan_identity(void*,const uint8_t*,size_t,uint8_t*,size_t*,unsigned);
/* Only GMW3110 failure inventory and exact record reads; no write services. */
int j1979_isotp_exchange_gmlan_failure(void*,const uint8_t*,size_t,uint8_t*,size_t*,unsigned);
/* Exact two candidate 0x22 requests only, independent from standard J1979. */
int j1979_isotp_exchange_flexfuel_candidate(void*,const uint8_t*,size_t,uint8_t*,size_t*,unsigned);
/* Consumes the descriptor even on error; never retry close on Linux. */
bool j1979_isotp_close_checked(j1979_isotp_link *link);
void j1979_isotp_close(j1979_isotp_link *link);
#ifdef __cplusplus
}
#endif
#endif
