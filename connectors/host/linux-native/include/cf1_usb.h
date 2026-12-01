#ifndef CAMARODIAG_LINUX_CF1_USB_H
#define CAMARODIAG_LINUX_CF1_USB_H

#include "cf1_transport.h"
#include <signal.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef struct {
    bool authenticated, client_proof_sent, terminal_received;
    bool capture_file_created;
    size_t raw_bytes_received;
    bool operator_cancelled;
    uint64_t host_elapsed_ms;
    char capture_sha256[65]; // Digest of bytes actually retained by the transport.
} cf1_usb_capture_result;

/* Physical USB CDC port must be explicitly selected, local operator approval
 * must be checked by the CLI before this call. Read-only CU/2 campaign only.
 * A syntactically valid terminal does NOT imply final replay validation.
 *
 * An interrupted capture file is deliberately retained for forensic analysis.
 * Cancellation never triggers automatic replay or ECU retransmission.
 */
int cf1_usb_capture(const char *port_path, const cf1_plan *plan,
                    const uint8_t key[32], const char *capture_path,
                    cf1_usb_capture_result *result,
                    char *error, size_t error_capacity);
void cf1_usb_request_cancel(void);
#ifdef __cplusplus
namespace cd::cu2 {
// Internal recorder on already opened descriptors. Production calls this
// only after local admission and exclusive serial/evidence reservation.
// Does not open, close or retry the descriptors; tests use socket pairs.
int record_stream(int serial,int output,const cf1_plan&,const uint8_t key[32],
    cf1_usb_capture_result&,char* error,size_t error_capacity);
}
#endif
#endif
