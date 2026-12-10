#define _POSIX_C_SOURCE 200809L
#include "j1979_can.h"
#include "j1979_policy.h"
#include "j1979_monitor_scaling.h"
#include "j1979_vehicle_info.h"
#include "j1979_measurement.h"
#include "j1979_context.hpp"
#include "j1979_status.hpp"
#include "j1979_projection.hpp"
#include "j1979_mode08_definition.hpp"
#include <ctype.h>
#include <errno.h>
#include <limits.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <array>
#include <algorithm>
#include <memory>
#include <new>

static uint64_t monotonic_ms(void) {
    struct timespec now{};
    if (clock_gettime(CLOCK_MONOTONIC, &now)) return 0;
    return (uint64_t)now.tv_sec * 1000u + (uint64_t)now.tv_nsec / 1000000u;
}
static uint64_t now_ms(const j1979_can_plan *p) {
    return p->clock ? p->clock(p->context) : monotonic_ms();
}
bool j1979_can_physical_pair(uint32_t tx, uint32_t rx) {
    return cd_j1979_native_physical_pair(tx,rx,tx>0x7ffu);
}
bool j1979_can_valid_vin(const char *vin) {
    /* Exactly 17 VIN bytes plus terminator are accepted; reject a
     * non-terminated/oversized external buffer without scanning past 18. */
    return vin && cd_j1979_native_vin(vin,strnlen(vin,18u));
}
bool j1979_can_allowed_read(const uint8_t *request,size_t count) {
    return cd_j1979_native_read_only(request,count);
}
static void stop(j1979_can_result *r, const char *reason) {
    if (!r->stop_reason[0]) {
        const auto count=strnlen(reason,sizeof(r->stop_reason)-1);
        memcpy(r->stop_reason,reason,count);
        r->stop_reason[count]='\0';
    }
}
static int pid_width(unsigned service, uint8_t pid) {
    if (pid % 32u == 0) return 4;
    if (service == 2 && pid == 2) return 2;
    switch (pid) {
        case 0x01: case 0x24: case 0x25: case 0x28: case 0x29:
        case 0x26: case 0x27: case 0x2a: case 0x2b:
        case 0x34: case 0x35: case 0x36: case 0x37: case 0x38: case 0x39:
        case 0x3a: case 0x3b: case 0x41: case 0x4f: case 0x50: case 0xa6: return 4;
        case 0x0c: case 0x10: case 0x14: case 0x15: case 0x16:
        case 0x17: case 0x1f: case 0x42: case 0x43: case 0x44: return 2;
        case 0x04: case 0x05: case 0x0a: case 0x0b: case 0x0d:
        case 0x0e: case 0x0f: case 0x11: case 0x13: case 0x1d:
        case 0x45: case 0x46: case 0x47: case 0x48: case 0x49:
        case 0x4a: case 0x4b: case 0x4c: case 0x52: case 0x5b: return 1;
        case 0x06: case 0x07: case 0x08: case 0x09:
        case 0x55: case 0x56: case 0x57: case 0x58: return -2; /* one or two trims */
        default: {
            const auto width=j1979_measurement_width(pid);
            if(width)return static_cast<int>(width);
            // Mode 02 still has a known application width even when a
            // live-context decoder cannot interpret the frozen measurement.
            if(service==2){
                if(const auto multi=cd::j1979::multi_width(pid))return static_cast<int>(*multi);
                if(const auto status=cd::j1979::status_width(pid))return static_cast<int>(*status);
            }
            return -1;
        } /* Unknown RAW records do not acquire an invented width. */
    }
}
static bool classify_read_impl(const uint8_t *request, size_t count,
                            const uint8_t *response, size_t n,
                            j1979_can_step *step,bool full_info_count) {
    if (!step) return false;
    snprintf(step->status,sizeof(step->status),"FAILED");
    step->detail[0]='\0';
    if (!j1979_can_allowed_read(request,count)) {
        snprintf(step->detail,sizeof(step->detail),"UNSAFE_SERVICE_REJECTED");
        return false;
    }
    if (!response || n == 0 || n > J1979_CAN_MAX_PAYLOAD) {
        snprintf(step->detail, sizeof(step->detail), "INVALID_LENGTH");
        return false;
    }
    if (response[0] == 0x7f) {
        if (n != 3 || response[1] != request[0] ||
            response[2] == 0 || response[2] == 0x78) {
            snprintf(step->detail, sizeof(step->detail), "INVALID_NEGATIVE_RESPONSE");
            return false;
        }
        snprintf(step->status, sizeof(step->status), "NOT_TESTED");
        snprintf(step->detail, sizeof(step->detail), "NRC_%02X", response[2]);
        return true;
    }
    if (response[0] != (uint8_t)(request[0] + 0x40u) ||
        (count > 1 && (n < count ||
            memcmp(response + 1, request + 1, count - 1)))) {
        snprintf(step->detail, sizeof(step->detail), "WRONG_ECU_SERVICE_OR_PID");
        return false;
    }
    if (request[0] == 3 || request[0] == 7 || request[0] == 10) {
        if (!cd::j1979::valid_can_dtcs(request[0],{response,n})) {
            snprintf(step->detail, sizeof(step->detail), "INVALID_DTC_RECORDS");
            return false;
        }
        snprintf(step->status, sizeof(step->status), "PASSED");
        return true;
    }
    if (n <= count) {
        snprintf(step->detail, sizeof(step->detail), "MISSING_RESPONSE_DATA");
        return false;
    }
    if (request[0] == 1 || request[0] == 2) {
        int width = pid_width(request[0], request[1]);
        size_t data = n - count;
        if ((width >= 0 && data != (size_t)width) ||
            (width == -2 && data != 1 && data != 2)) {
            snprintf(step->detail, sizeof(step->detail), "INVALID_PID_WIDTH");
            return false;
        }
    }
    // Inventory selectors are not ordinary raw PID records. Validate the
    // exact bitmap and terminal-page rule before publishing a RAW response.
    if (request[1]%32u==0 &&
        !cd::j1979::support_page({request,count},{response,n})) {
        snprintf(step->detail,sizeof(step->detail),"INVALID_SUPPORT_BITMAP");
        return false;
    }
    if (request[0]==6 && request[1]%32u!=0) {
        if(!j1979_monitor_count(request,response,n)){
            snprintf(step->detail,sizeof(step->detail),"INVALID_MODE06_RECORDS");
            return false;
        }
        if(!j1979_monitor_selected_count(request,response,n)){
            snprintf(step->detail,sizeof(step->detail),"INVALID_MODE06_SELECTED_DATA");
            return false;
        }
    }
    if (request[0]==1 && request[1]==0x50 &&
        (response[3]||response[4]||response[5])) {
        snprintf(step->detail,sizeof(step->detail),"INVALID_PID50_CONFIGURATION");
        return false;
    }
    if (request[0]==1 && request[1]==1 &&
        !cd::j1979::readiness({response+2,n-2})) {
        snprintf(step->detail,sizeof(step->detail),"INVALID_READINESS_RECORD");
        return false;
    }
    if (request[0]==1 && request[1]==0x41 &&
        !cd::j1979::drive_cycle({response+2,n-2},std::nullopt)) {
        snprintf(step->detail,sizeof(step->detail),"INVALID_DRIVE_CYCLE_RECORD");
        return false;
    }
    if (request[0]==9 &&
        (request[1]==8 || request[1]==11 ||
         request[1]==13 || request[1]==15 ||
         request[1]==0x10 || request[1]==0x11 || request[1]==0x12)) {
        j1979_vehicle_info info{};
        if (!j1979_vehicle_info_decode(request[1],response,n,&info)) {
            snprintf(step->detail,sizeof(step->detail),"INVALID_MODE09_INFO");
            return false;
        }
    }
    if (request[0]==1 && count==2 && !cd::j1979::known_shape({{request,count},{response,n},true,true})) {
        snprintf(step->detail,sizeof(step->detail),"INVALID_KNOWN_PID_DEFINITION");
        return false;
    }
    if (request[0] == 9 && (request[1] == 4 || request[1] == 6 ||
                            request[1] == 10)) {
        size_t width = request[1] == 4 ? 16u : request[1] == 6 ? 4u : 20u;
        if (n < 3 || response[2] == 0 || n != 3u + (size_t)response[2] * width) {
            snprintf(step->detail, sizeof(step->detail), "INVALID_INFO_COUNT");
            return false;
        }
    }
    // The policy layer independently validates raw CAN Mode 09 records.
    // A superficially correct count must not promote embedded NULs, a
    // malformed VIN or an unrelated ECU label to a live observation.
    if (request[0]==9 && (request[1]==2 || request[1]==4 ||
                          request[1]==6 || request[1]==10) &&
        (full_info_count&&(request[1]==4||request[1]==6)?
            !cd::j1979::basic_vehicle_info(request[1],{response,n},
                cd::j1979::IdentificationScope::historical).has_value():
            cd_j1979_native_classify(request,count,response,n)==CD_J1979_NATIVE_INVALID)) {
        snprintf(step->detail,sizeof(step->detail),"INVALID_MODE09_DATA");
        return false;
    }
    snprintf(step->status, sizeof(step->status), "RAW");
    return true;
}
bool j1979_can_classify_read(const uint8_t *request,size_t count,
        const uint8_t *response,size_t n,j1979_can_step *step){
    return classify_read_impl(request,count,response,n,step,false);
}
bool j1979_can_classify_live_read(const uint8_t *request,size_t count,
        const uint8_t *response,size_t n,j1979_can_step *step){
    if(!classify_read_impl(request,count,response,n,step,true))return false;
    if(count!=2||request[0]!=9||strcmp(step->status,"RAW"))return true;
    const bool valid=cd::j1979::identity_fields_nonblank(request[1],{response,n});
    if(!valid){
        snprintf(step->status,sizeof(step->status),"FAILED");
        snprintf(step->detail,sizeof(step->detail),"INVALID_MODE09_EMPTY_IDENTITY");
    }
    return valid;
}
// One nonrenewable clock for all observations in a native CAN scan.
struct ScanClock {
    uint64_t start,previous;
    bool admit(uint64_t now,unsigned budget){
        if(now<previous||now-start>=budget)return false;
        previous=now;
        return true;
    }
};
static j1979_can_step *read_one(const j1979_can_plan *p, j1979_can_result *r,
        ScanClock& clock, const uint8_t *request, size_t count) {
    if (r->stop_reason[0]) return NULL;
    if (!j1979_can_allowed_read(request, count)) {
        stop(r, "UNSAFE_SERVICE_REJECTED");
        return NULL;
    }
    if (!p->current(p->context)) {
        stop(r, "CONTEXT_CHANGED"); return NULL;
    }
    const auto now=now_ms(p);
    if (!clock.admit(now,p->budget_ms)) {
        stop(r, "BUDGET_EXHAUSTED"); return NULL;
    }
    if (r->step_count >= J1979_CAN_MAX_STEPS) {
        stop(r, "RECORD_LIMIT"); return NULL;
    }
    size_t capacity = J1979_CAN_MAX_PAYLOAD + 1;
    std::array<uint8_t,J1979_CAN_MAX_PAYLOAD+1> answer{};
    // Preparation and any context check are charged to the original scan.
    // Do not create a transmitted observation before admission succeeds.
    if(!p->current(p->context)){stop(r,"CONTEXT_CHANGED");return NULL;}
    const auto begin=now_ms(p);
    if(!clock.admit(begin,p->budget_ms)){stop(r,"BUDGET_EXHAUSTED");return NULL;}
    const uint64_t remaining=p->budget_ms-(begin-clock.start);
    const unsigned timeout=remaining>2500?2500:static_cast<unsigned>(remaining);
    j1979_can_step *step = &r->steps[r->step_count++];
    memcpy(step->request, request, count);
    step->request_size = (uint8_t)count;
    snprintf(step->status, sizeof(step->status), "NOT_TESTED");
    int rc = p->exchange(p->context, request, count, answer.data(), &capacity, timeout);
    const auto end=now_ms(p);
    step->duration_ms=end>=begin&&end-begin<UINT32_MAX?
        static_cast<uint32_t>(end-begin):0;
    /* The extra sentinel byte is not a legal ISO-TP payload. On a
     * transport failure the output length is not part of the contract. */
    if (rc == 0 && capacity > J1979_CAN_MAX_PAYLOAD) {
        snprintf(step->status, sizeof(step->status), "FAILED");
        snprintf(step->detail, sizeof(step->detail), "UNBOUNDED_TRANSPORT_REPLY");
        stop(r, "TRANSPORT_ERROR"); return step;
    }
    if (rc == 0) {
        std::unique_ptr<uint8_t[]> owned{
            new (std::nothrow) uint8_t[capacity ? capacity : 1u]};
        if (!owned) {
            stop(r, "MEMORY_EXHAUSTED"); return step;
        }
        std::copy_n(answer.begin(),capacity,owned.get());
        step->response = owned.release(); /* Legacy ABI ownership -> result_free. */
        step->response_size = capacity;
    }
    /* A response obtained after expiration cannot be projected as a valid
     * current observation, even if its content looks syntactically correct. */
    if (!clock.admit(end,p->budget_ms)) {
        snprintf(step->detail, sizeof(step->detail), "LATE_RESPONSE");
        stop(r, "BUDGET_EXHAUSTED"); return step;
    }
    if (!p->current(p->context)) {
        snprintf(step->detail, sizeof(step->detail), "CONTEXT_CHANGED");
        stop(r, "CONTEXT_CHANGED"); return step;
    }
    const auto admitted=now_ms(p);
    if(!clock.admit(admitted,p->budget_ms)){
        snprintf(step->detail,sizeof(step->detail),"LATE_RESPONSE");
        stop(r,"BUDGET_EXHAUSTED");return step;
    }
    // Match the live acquisition contract: a successful reply must
    // arrive strictly before its deadline. A timeout at the boundary is
    // valid; a callback returning after its allowance is a transport error.
    if (admitted-begin>timeout ||
        (rc==0&&admitted-begin==timeout)) {
        snprintf(step->status, sizeof(step->status), "FAILED");
        snprintf(step->detail, sizeof(step->detail), "EXCHANGE_DEADLINE_EXCEEDED");
        stop(r, "TRANSPORT_ERROR"); return step;
    }
    if (rc == 1) {
        snprintf(step->detail, sizeof(step->detail), "TIMEOUT");
        return step;
    }
    if (rc != 0) {
        snprintf(step->status, sizeof(step->status), "FAILED");
        snprintf(step->detail, sizeof(step->detail), "TRANSPORT_ERROR");
        stop(r, "TRANSPORT_ERROR"); return step;
    }
    if (!j1979_can_classify_live_read(request, count, answer.data(), capacity, step)) {
        snprintf(step->status, sizeof(step->status), "FAILED");
        if(!strcmp(step->detail,"INVALID_MODE06_SELECTED_DATA"))
            stop(r,step->detail);
    }
    return step;
}
static bool positive(const j1979_can_step *s) {
    return s && !strcmp(s->status, "RAW");
}
static int inventory(const j1979_can_plan *p, j1979_can_result *r,
                     ScanClock& clock, unsigned mode, bool freeze) {
    /* Support pages remain separate per service (01/02/06/08/09). */
    if (mode >= 10) return -1;
    bool complete = false;
    for (unsigned base = 0; base <= 0xe0 && !r->stop_reason[0]; base += 0x20) {
        uint8_t req[] = {(uint8_t)mode, (uint8_t)base, 0};
        size_t request_size = freeze ? 3u : 2u;
        j1979_can_step *s = read_one(p, r, clock, req, request_size);
        const auto page=positive(s)?cd::j1979::support_page(
            {req,request_size},{s->response,s->response_size}):std::nullopt;
        if (!page) {
            if (s && !strcmp(s->status, "RAW")) {
                snprintf(s->status, sizeof(s->status), "FAILED");
                snprintf(s->detail, sizeof(s->detail), "INVALID_SUPPORT_BITMAP");
            }
            break;
        }
        for(unsigned i=0;i<page->count;++i){
            r->advertised[mode][page->ids[i]]=1;
            ++r->advertised_count[mode];
        }
        const bool next=page->next;
        snprintf(s->status, sizeof(s->status), "PASSED");
        if (!next) {complete = true; break;}
    }
    r->inventory_state[mode] = complete ? 1 : 2;
    return complete ? 0 : 1;
}
static void measure_inventory(const j1979_can_plan *p, j1979_can_result *r,
                    ScanClock& clock, unsigned mode, bool freeze) {
    inventory(p, r, clock, mode, freeze);
    if (r->inventory_state[mode] != 1) return;
    for (unsigned id = 1; id <= 255 && !r->stop_reason[0]; ++id) {
        if (!r->advertised[mode][id] || id % 32 == 0) continue;
        uint8_t req[] = {(uint8_t)mode, (uint8_t)id, 0};
        if (mode == 9 && id == 2) continue; /* VIN read independently at start */
        if (mode == 8) continue; /* inventory only; 08xx can actuate hardware */
        j1979_can_step *s = read_one(p, r, clock, req, freeze ? 3u : 2u);
        (void)s;
    }
}
int j1979_can_scan(const j1979_can_plan *p, j1979_can_result *r) {
    if (!r) return -1;
    *r = {};
    /* Read-only VIN discovery can start without a declared VIN, but a
     * selected physical pair and a current() check remain mandatory.
     * Explicitly supplied VINs must still be well-formed. */
    if (!p || !p->exchange || !p->current ||
        !j1979_can_physical_pair(p->tx, p->rx) ||
        p->budget_ms == 0 || p->budget_ms > 600000 ||
        (p->expected_vin && !j1979_can_valid_vin(p->expected_vin)))
        return -1;
    std::unique_ptr<j1979_can_step[]> owned{
        new (std::nothrow) j1979_can_step[J1979_CAN_MAX_STEPS]{}};
    if (!owned) return -1;
    r->steps = owned.release(); /* C ABI requires final result_free. */
    snprintf(r->vin_match, sizeof(r->vin_match), "%s",
             p->expected_vin ? "UNVERIFIED" : "NOT_REQUESTED");
    snprintf(r->final_vin_match, sizeof(r->final_vin_match), "NOT_TESTED");
    const auto start=now_ms(p);
    ScanClock clock{start,start};
    const uint8_t req_vin[2] = {9, 2};
    j1979_can_step *s = read_one(p, r, clock, req_vin, 2);
    if (positive(s)) {
        if (s->response_size == 20 && s->response[2] == 1) {
            memcpy(r->observed_vin, s->response + 3, 17);
            r->observed_vin[17] = '\0';
            if (j1979_can_valid_vin(r->observed_vin)) {
                r->vin_valid = true;
                snprintf(s->status, sizeof(s->status), "PASSED");
            }
        }
        if (!r->vin_valid) {
            memset(r->observed_vin, 0, sizeof(r->observed_vin));
            snprintf(s->status, sizeof(s->status), "FAILED");
            snprintf(s->detail, sizeof(s->detail), "INVALID_VIN_RECORD");
        }
    }
    /* Never continue to DTCs or PID inventories without a valid observed
     * identity, including when no reference VIN was supplied. */
    if (!r->vin_valid) {
        stop(r, "VIN_UNVERIFIED");
    } else if (p->expected_vin) {
        if (!strcmp(r->observed_vin, p->expected_vin))
            snprintf(r->vin_match, sizeof(r->vin_match), "MATCH");
        else {
            snprintf(r->vin_match, sizeof(r->vin_match), "MISMATCH");
            stop(r, "VIN_MISMATCH");
        }
    }
    for (size_t i = 0; i < 3 && !r->stop_reason[0]; ++i) {
        static const uint8_t services[3] = {3, 7, 10};
        read_one(p, r, clock, &services[i], 1);
    }
    if (!r->stop_reason[0]) measure_inventory(p, r, clock, 1, false);
    if (!r->stop_reason[0]) {
        const uint8_t freeze_dtc[3] = {2, 2, 0};
        s = read_one(p, r, clock, freeze_dtc, 3);
        const auto trigger=positive(s)?cd::j1979::freeze_trigger(
            {freeze_dtc,3},{s->response,s->response_size}):std::nullopt;
        if (trigger) {
            r->freeze_trigger_verified = true;
            r->freeze_present = trigger->present;
            snprintf(s->status, sizeof(s->status), "PASSED");
            if (r->freeze_present) measure_inventory(p, r, clock, 2, true);
        } else if (positive(s)) {
            snprintf(s->status, sizeof(s->status), "FAILED");
            snprintf(s->detail, sizeof(s->detail), "INVALID_FREEZE_TRIGGER");
        }
    }
    if (!r->stop_reason[0]) measure_inventory(p, r, clock, 6, false);
    if (!r->stop_reason[0]) inventory(p, r, clock, 8, false);
    if (!r->stop_reason[0]) measure_inventory(p, r, clock, 9, false);
    /* Re-read Mode 09 PID 02 on the very same selected physical channel.
     * Software continuity only: this does NOT prove physical ECU provenance.
     * Never emit new requests after transport/context retirement.
     */
    if (!r->stop_reason[0] && r->vin_valid) {
        const uint8_t final_request[2] = {9, 2};
        s = read_one(p, r, clock, final_request, sizeof(final_request));
        r->final_vin_checked = s != NULL;
        if (positive(s) && s->response_size == 20 && s->response[2] == 1) {
            memcpy(r->final_vin, s->response + 3, 17);
            r->final_vin[17] = '\0';
            if (j1979_can_valid_vin(r->final_vin)) {
                r->final_vin_valid = true;
                snprintf(s->status, sizeof(s->status), "PASSED");
            }
        }
        if (!r->final_vin_valid) {
            snprintf(r->final_vin_match, sizeof(r->final_vin_match),
                     "UNVERIFIED");
            stop(r, "FINAL_VIN_UNVERIFIED");
        } else if (strcmp(r->final_vin, r->observed_vin) ||
                   (p->expected_vin && strcmp(r->final_vin, p->expected_vin))) {
            snprintf(r->final_vin_match, sizeof(r->final_vin_match), "MISMATCH");
            stop(r, "VIN_CHANGED");
        } else {
            snprintf(r->final_vin_match, sizeof(r->final_vin_match), "MATCH");
        }
    }
    for (size_t i = 0; i < r->step_count; ++i) {
        const char *status = r->steps[i].status;
        if (!strcmp(status, "FAILED")) ++r->failed_responses;
        else if (!strcmp(status, "NOT_TESTED")) {
            if (!strncmp(r->steps[i].detail, "NRC_", 4))
                ++r->negative_responses;
            else ++r->timeout_responses;
        }
    }
    if (!r->stop_reason[0] &&
        (r->inventory_state[1] != 1 ||
         (r->freeze_present && r->inventory_state[2] != 1) ||
         r->inventory_state[6] != 1 ||
         r->inventory_state[8] != 1 ||
         r->inventory_state[9] != 1))
        stop(r, "INVENTORY_INCOMPLETE");
    if (!r->stop_reason[0] && !r->freeze_trigger_verified)
        stop(r, "FREEZE_TRIGGER_UNVERIFIED");
    if (!r->stop_reason[0] &&
        (r->failed_responses || r->negative_responses || r->timeout_responses))
        stop(r, "OBSERVATION_INCOMPLETE");
    // A report assembled after the last admitted response can still
    // expire or lose its channel. Keep the observations, not completion.
    if(!r->stop_reason[0]&&!p->current(p->context))stop(r,"CONTEXT_CHANGED");
    const auto end=now_ms(p);
    if(!r->stop_reason[0]&&!clock.admit(end,p->budget_ms))
        stop(r,"BUDGET_EXHAUSTED");
    r->duration_ms=std::max(end,clock.previous)-start;
    r->cancelled = !strcmp(r->stop_reason, "CANCELLED");
    r->completed = !r->stop_reason[0] && r->final_vin_valid;
    return 0;
}
void j1979_can_note_transport_close_failure(j1979_can_result* r){
    if(!r)return;
    r->completed=false;
    stop(r,"TRANSPORT_CLOSE_ERROR");
}
void j1979_can_startup_failure(j1979_can_result* r,bool declared_vin,bool unavailable){
    // No read was attempted. Initialise the same identity and scope fields
    // as a real scan without manufacturing an observation or a terminal ACK.
    if(!r||r->steps||r->step_count)return;
    *r={};
    snprintf(r->vin_match,sizeof(r->vin_match),"%s",declared_vin?"UNVERIFIED":"NOT_REQUESTED");
    snprintf(r->final_vin_match,sizeof(r->final_vin_match),"NOT_TESTED");
    snprintf(r->stop_reason,sizeof(r->stop_reason),"%s",unavailable?"TRANSPORT_UNAVAILABLE":"CAMPAIGN_FAILED");
}
void j1979_can_result_free(j1979_can_result *r) {
    if (!r) return;
    if (r->steps) {
        for (size_t i = 0; i < r->step_count; ++i)
            delete[] r->steps[i].response;
        delete[] r->steps;
    }
    *r = {};
}
static bool quoted(FILE *f, const char *v) {
    if (fputc('"', f) == EOF) return false;
    if (v) for (const unsigned char *p = (const unsigned char *)v; *p; ++p) {
        if (*p < 0x20 || *p == 0x7f) return false;
        if (*p == '"' || *p == '\\') {
            if (fputc('\\', f) == EOF) return false;
        }
        if (fputc(*p, f) == EOF) return false;
    }
    return fputc('"', f) != EOF;
}
static bool hex(FILE *f, const uint8_t *data, size_t n) {
    static const char map[] = "0123456789ABCDEF";
    if (fputc('"', f) == EOF) return false;
    for (size_t i = 0; i < n; ++i) {
        if (fputc(map[data[i] >> 4], f) == EOF ||
            fputc(map[data[i] & 15], f) == EOF) return false;
    }
    return fputc('"', f) != EOF;
}
// The public result ABI is not an authoritative decoded observation.
// Recheck positive claims before writing any part of the JSON document.
// Preserve failure/timeout rows verbatim, including malformed payloads.
static bool valid_report_step(const j1979_can_step& step){
    if(!j1979_can_allowed_read(step.request,step.request_size))return false;
    const bool raw=!strcmp(step.status,"RAW"),passed=!strcmp(step.status,"PASSED");
    if(!raw&&!passed){
        if(!strcmp(step.status,"FAILED"))return true;
        if(strcmp(step.status,"NOT_TESTED"))return false;
        if(strncmp(step.detail,"NRC_",4))return true;
        j1979_can_step decoded{};
        return j1979_can_classify_read(step.request,step.request_size,
            step.response,step.response_size,&decoded)&&
            !strcmp(decoded.status,"NOT_TESTED")&&!strcmp(decoded.detail,step.detail);
    }
    j1979_can_step decoded{};
    // Revalidate live scan observations with the same bounded classifier
    // used during acquisition. The legacy classifier has smaller CALID/CVN
    // limits and cannot validate the full Mode 09 live report contract.
    if(!j1979_can_classify_live_read(step.request,step.request_size,
        step.response,step.response_size,&decoded))return false;
    if(!strcmp(decoded.status,"PASSED"))return passed;
    if(strcmp(decoded.status,"RAW"))return false;
    const unsigned mode=step.request[0];
    const unsigned pid=step.request[1];
    // The scan promotes only these structurally verified RAW observations
    // to PASSED. No promotion of an unknown measurement is permitted.
    if(pid%32==0)
        return passed&&cd::j1979::support_page(
            {step.request,step.request_size},{step.response,step.response_size}).has_value();
    if(mode==9&&pid==2)
        return passed&&cd_j1979_native_classify(step.request,step.request_size,
            step.response,step.response_size)!=CD_J1979_NATIVE_INVALID;
    if(mode==2&&pid==2)
        return cd::j1979::freeze_trigger(
            {step.request,step.request_size},{step.response,step.response_size}).has_value();
    return raw;
}
// Independently bind aggregate fields to the retained read campaign. An
// interrupted inventory may be marked PARTIAL even if admission stopped
// immediately before the first page was dispatched. It cannot claim IDs.
static bool valid_report_aggregates(const j1979_can_result& r){
    unsigned failed=0,negative=0,timeout=0,vin_reads=0;
    bool initial_valid=false,final_valid=false,freeze_verified=false,freeze_present=false;
    bool trigger_attempted=false;
    std::array<bool,11> dtc_attempted{};
    std::array<unsigned,10> next_base{},last_member{};
    std::array<std::array<bool,256>,10> members{};
    std::array<bool,10> attempted{},complete{},blocked{};
    std::array<std::array<uint8_t,256>,10> advertised{};
    std::array<unsigned,10> counts{};
    for(size_t i=0;i<r.step_count;++i){
        const auto& step=r.steps[i];
        const bool passed=!strcmp(step.status,"PASSED");
        if(!strcmp(step.status,"FAILED"))++failed;
        else if(!strcmp(step.status,"NOT_TESTED")){
            if(!strncmp(step.detail,"NRC_",4))++negative;
            else ++timeout;
        }
        const unsigned mode=step.request[0],pid=step.request_size>=2?step.request[1]:0;
        if((i==0&&!(mode==9&&pid==2))||(i>0&&!initial_valid))return false;
        if(step.request_size==1){
            if(dtc_attempted[mode])return false;
            dtc_attempted[mode]=true;
        }
        if(mode==9&&pid==2){
            ++vin_reads;
            if(vin_reads>2||(vin_reads==1&&i!=0)||
               (vin_reads==2&&i+1!=r.step_count))return false;
            if(passed){
                const char* claimed=vin_reads==1?r.observed_vin:r.final_vin;
                if(step.response_size!=20||memcmp(step.response+3,claimed,17))return false;
                if(vin_reads==1)initial_valid=true;
                else final_valid=true;
            }
        }
        if(mode==2&&pid==2&&!trigger_attempted){
            trigger_attempted=true;
            if(passed){
                const auto trigger=cd::j1979::freeze_trigger(
                    {step.request,step.request_size},{step.response,step.response_size});
                if(!trigger)return false;
                freeze_verified=true;freeze_present=trigger->present;
            }
            continue;
        }
        if(step.request_size<2||!(mode==1||mode==2||mode==6||mode==8||mode==9))continue;
        if(mode==9&&pid==2)continue;
        if(mode==2&&!freeze_present)return false;
        if(pid%32){
            // The Linux recipe finishes the service inventory before
            // requesting its advertised members, once each, in ID order.
            if(mode==8||!complete[mode]||!advertised[mode][pid]||
               members[mode][pid]||pid<=last_member[mode]||passed)return false;
            members[mode][pid]=true;
            last_member[mode]=pid;
            continue;
        }
        if(complete[mode]||blocked[mode]||pid!=next_base[mode])return false;
        attempted[mode]=true;
        if(!passed){blocked[mode]=true;continue;}
        const auto page=cd::j1979::support_page(
            {step.request,step.request_size},{step.response,step.response_size});
        if(!page)return false;
        for(unsigned j=0;j<page->count;++j){
            advertised[mode][page->ids[j]]=1;
            ++counts[mode];
        }
        complete[mode]=!page->next;
        next_base[mode]+=32;
    }
    if(failed!=r.failed_responses||negative!=r.negative_responses||
       timeout!=r.timeout_responses||initial_valid!=r.vin_valid||
       final_valid!=r.final_vin_valid||(vin_reads==2)!=r.final_vin_checked||
       freeze_verified!=r.freeze_trigger_verified||freeze_present!=r.freeze_present)
        return false;
    for(unsigned mode=0;mode<10;++mode){
        const auto state=r.inventory_state[mode];
        const bool inventory_mode=mode==1||mode==2||mode==6||mode==8||mode==9;
        if(state>2||(!inventory_mode&&state!=0)||
           counts[mode]!=r.advertised_count[mode]||
           memcmp(advertised[mode].data(),r.advertised[mode],256))return false;
        if(complete[mode]){if(state!=1)return false;}
        else if(attempted[mode]){if(state!=2)return false;}
        else if(state!=0&&!(inventory_mode&&state==2&&r.stop_reason[0]))return false;
    }
    if(r.completed){
        if(!initial_valid||!final_valid||!freeze_verified||
           failed||negative||timeout||!complete[1]||!complete[6]||
           !complete[8]||!complete[9]||(freeze_present&&!complete[2])||
           !dtc_attempted[3]||!dtc_attempted[7]||!dtc_attempted[10])return false;
        for(unsigned mode:{1u,2u,6u,9u}){
            if(mode==2&&!freeze_present)continue;
            for(unsigned id=1;id<256;++id){
                if(id%32==0||(mode==9&&id==2))continue;
                if(advertised[mode][id]&&!members[mode][id])return false;
            }
        }
    }
    return true;
}
bool j1979_can_write_json_transport(FILE *f,const j1979_can_plan *p,
    const j1979_can_result *r,const char *interface_name,const char *transport) {
    if (!f || !p || !r || !interface_name || !transport || (r->step_count&&!r->steps) ||
        r->step_count>J1979_CAN_MAX_STEPS ||
        (p->expected_vin && !j1979_can_valid_vin(p->expected_vin)) ||
        (r->vin_valid && !j1979_can_valid_vin(r->observed_vin)) ||
        (r->final_vin_valid && !j1979_can_valid_vin(r->final_vin)) ||
        !memchr(r->vin_match,0,sizeof(r->vin_match)) ||
        !memchr(r->final_vin_match,0,sizeof(r->final_vin_match)) ||
        !memchr(r->stop_reason,0,sizeof(r->stop_reason))) return false;
    // Validate the public ABI's bounded records before writing anything or
    // dereferencing a payload. A malformed result is not a partial report.
    for (size_t i=0;i<r->step_count;++i) {
        const auto& step=r->steps[i];
        if (!step.request_size || step.request_size>sizeof(step.request) ||
            step.response_size>J1979_CAN_MAX_PAYLOAD ||
            (step.response_size && !step.response) ||
            !memchr(step.status,0,sizeof(step.status)) ||
            !memchr(step.detail,0,sizeof(step.detail))) return false;
        if(!valid_report_step(step))return false;
    }
    if(!valid_report_aggregates(*r))return false;
    // Do not turn externally supplied result flags into verified values.
    // The independently selected reference and both observed identities
    // must agree, even when a caller invokes the serializer directly.
    if (!j1979_can_physical_pair(p->tx,p->rx) ||
        (r->final_vin_valid&&!r->final_vin_checked) ||
        (r->completed&&(r->stop_reason[0]||!r->vin_valid||!r->final_vin_valid)) ||
        (r->cancelled&&strcmp(r->stop_reason,"CONTEXT_CHANGED")&&strcmp(r->stop_reason,"CANCELLED")))
        return false;
    const bool initial_match=p->expected_vin&&r->vin_valid&&
        !strcmp(p->expected_vin,r->observed_vin);
    const bool final_match=r->vin_valid&&r->final_vin_valid&&
        !strcmp(r->observed_vin,r->final_vin);
    const char* initial_state=!p->expected_vin?"NOT_REQUESTED":
        !r->vin_valid?"UNVERIFIED":initial_match?"MATCH":"MISMATCH";
    if(strcmp(r->vin_match,initial_state))return false;
    if(r->final_vin_valid&&strcmp(r->final_vin_match,final_match?"MATCH":"MISMATCH"))return false;
    if(r->completed&&(!final_match||(p->expected_vin&&!initial_match)))return false;
    /* A completed raw scan does not verify attribution to a declared VIN.
     * Keep all wire bytes, but withhold interpreted engineering quantities
     * until the VIN is checked both initially and at the end of the run. */
    const bool identity=initial_match&&final_match&&r->final_vin_checked;
    if (fprintf(f, "{\"schema\":\"camarodiag-functional-j1979-can-linux-c-v1\","
      "\"protocol\":\"SAE-J1979\",\"transport\":") < 0 || !quoted(f,transport) ||
        fprintf(f,","
      "\"physical_vehicle_verified\":false,\"permits_programming\":false,"
      "\"tx_can_id\":\"%X\",\"rx_can_id\":\"%X\",\"interface\":",p->tx,p->rx) < 0 ||
        !quoted(f, interface_name)) return false;
    if (fprintf(f, ",\"declared_vin\":") < 0) return false;
    if (p->expected_vin ? !quoted(f,p->expected_vin) : fputs("null",f) == EOF) return false;
    if (fputs(",\"observed_vin\":",f) == EOF) return false;
    if (r->vin_valid ? !quoted(f,r->observed_vin) : fputs("null",f) == EOF) return false;
    if (fputs(",\"vin_match\":",f) == EOF || !quoted(f,r->vin_match)) return false;
    if (fputs(",\"final_vin\":",f) == EOF) return false;
    if (r->final_vin_valid ? !quoted(f,r->final_vin) : fputs("null",f) == EOF) return false;
    if (fputs(",\"final_vin_match\":",f) == EOF || !quoted(f,r->final_vin_match)) return false;
    if (fprintf(f,",\"final_vin_checked\":%s,\"final_vin_valid\":%s,"
        "\"negative_responses\":%u,\"timeout_responses\":%u,\"failed_responses\":%u",
        r->final_vin_checked ? "true" : "false",
        r->final_vin_valid ? "true" : "false",r->negative_responses,
        r->timeout_responses,r->failed_responses) < 0) return false;
    if (fprintf(f, ",\"completed\":%s,\"duration_ms\":%llu,\"cancelled\":%s,"
        "\"stop_reason\":", r->completed ? "true":"false",
        (unsigned long long)r->duration_ms, r->cancelled ? "true":"false") < 0) return false;
    if (r->stop_reason[0] ? !quoted(f,r->stop_reason) : fputs("null",f) == EOF) return false;
    if (fprintf(f, ",\"freeze_trigger_verified\":%s,\"freeze_present\":%s,"
        "\"not_executed\":[\"MODE_04_CLEAR\",\"MODE_05_LEGACY\",\"MODE_08_CONTROL\"],"
        "\"inventory\":[",r->freeze_trigger_verified ? "true":"false",
        r->freeze_present ? "true":"false") < 0) return false;
    const unsigned modes[] = {1,2,6,8,9};
    for (size_t i = 0; i < sizeof(modes)/sizeof(modes[0]); ++i) {
        unsigned mode = modes[i];
        if (i && fputc(',',f) == EOF) return false;
        if (fprintf(f, "{\"mode\":%u,\"state\":",mode) < 0) return false;
        if (!quoted(f, r->inventory_state[mode] == 1 ? "COMPLETE" :
                         r->inventory_state[mode] == 2 ? "PARTIAL" : "NOT_TESTED"))
            return false;
        if (fputs(",\"advertised_ids\":[",f) == EOF) return false;
        bool first = true;
        for (unsigned id=1;id<256;++id) if (r->advertised[mode][id]) {
            if ((!first && fputc(',',f)==EOF) || fprintf(f,"%u",id)<0) return false;
            first=false;
        }
        if (fputs("]}",f)==EOF) return false;
    }
    // Python's J1979 advertised_control_tests describes availability
    // only. Never interpret Mode 08 test IDs as authorization to actuate.
    // Require a complete Mode 08 support bitmap before asserting any ID.
    if(fputs("],\"advertised_control_tests\":[",f)==EOF)return false;
    bool first_control=true;
    if(r->inventory_state[8]==1)for(unsigned id=1;id<256;++id)
        if(r->advertised[8][id]){
            if((!first_control&&fputc(',',f)==EOF)||fprintf(f,"%u",id)<0)
                return false;
            first_control=false;
        }
    // Derived inventory status. Preserve each advertised TID's actual
    // admitted page; never follow a missing or ambiguous continuation.
    if(fputs("],\"mode08_tid_events\":[",f)==EOF)return false;
    bool first_event=true;
    for(unsigned basis=0;basis<=0xe0;basis+=32){
        const j1979_can_step* page=nullptr;
        unsigned count=0;
        for(size_t i=0;i<r->step_count;++i){
            const auto& row=r->steps[i];
            if(row.request_size==2&&row.request[0]==8&&row.request[1]==basis){++count;page=&row;}
        }
        const bool verified=count==1&&page->response&&page->response_size==6&&
            page->response[0]==0x48&&page->response[1]==basis&&
            (basis!=0xe0||!(page->response[5]&1))&&
            (!strcmp(page->status,"PASSED")||!strcmp(page->status,"RAW"));
        for(unsigned bit=0;bit<31;++bit){
            const unsigned tid=basis+bit+1;
            const bool advertised=verified&&(page->response[2+bit/8]&(0x80u>>(bit%8)));
            if(tid>3&&!advertised)continue;
            const auto state=cd::j1979::mode08::status_name(cd::j1979::mode08::status(tid,
                verified?std::optional<bool>(advertised):std::nullopt));
            if((!first_event&&fputc(',',f)==EOF)||fprintf(f,"{\"tid\":%u,\"status\":\"%.*s\","
                "\"reason\":\"INVENTORY_ONLY\",\"nrc\":null,\"execution_authorized\":false,\"raw_response\":",
                tid,static_cast<int>(state.size()),state.data())<0)return false;
            first_event=false;
            if(count==1&&page->response){
                if(!hex(f,page->response,page->response_size))return false;
            }else if(fputs("null",f)==EOF)return false;
            if(fputc('}',f)==EOF)return false;
        }
        if(!verified||!(page->response[5]&1))break;
    }
    if (fputs("],\"steps\":[",f)==EOF) return false;
    for (size_t i=0;i<r->step_count;++i) {
        const j1979_can_step *s=&r->steps[i];
        if (i && fputc(',',f)==EOF) return false;
        if (fputs("{\"request_hex\":",f)==EOF || !hex(f,s->request,s->request_size))
            return false;
        if (fputs(",\"response_hex\":",f)==EOF) return false;
        if (s->response ? !hex(f,s->response,s->response_size) :
            fputs("null",f)==EOF) return false;
        if (fputs(",\"measurement\":",f)==EOF) return false;
        j1979_measurement m{};
        if (s->response && (!strcmp(s->status,"RAW") ||
                            !strcmp(s->status,"PASSED")) &&
            j1979_measurement_decode(s->request,s->request_size,
                                     s->response,s->response_size,&m)) {
            if (fprintf(f,"{\"mode\":%u,\"pid\":%u,\"frame\":%u,"
                          "\"name\":",m.mode,m.pid,m.frame)<0 ||
                !quoted(f,m.name) ||
                fputs(",\"unit\":",f)==EOF || !quoted(f,m.unit) ||
                fprintf(f,",\"context_required\":%s,"
                          "\"upper_trim_unverified\":%s,\"number\":",
                          m.context_required?"true":"false",
                          m.upper_trim_unverified?"true":"false")<0)
                return false;
            if (m.interpreted && identity) {
                if (!cd::j1979::write_json_number(f,m.number)) return false;
            } else if (fputs("null",f)==EOF) return false;
            if (fputc('}',f)==EOF) return false;
        } else if (fputs("null",f)==EOF) return false;
        /* Mode 06: retain every complete MID/TID/UASID and 16-bit
         * comparison; unknown UASIDs remain RAW, never a monitor verdict.
         */
        if (fputs(",\"monitor_records\":[",f)==EOF) return false;
        if (s->request_size==2 && s->request[0]==6 &&
            !strcmp(s->status,"RAW") && s->response) {
            size_t record_count=j1979_monitor_selected_count(s->request,s->response,
                                                    s->response_size);
            for (size_t j=0;j<record_count;++j) {
                j1979_monitor_record monitor{};
                if (!j1979_monitor_decode(s->request,s->response,
                                         s->response_size,j,&monitor)) return false;
                if ((j&&fputc(',',f)==EOF) ||
                    fprintf(f,"{\"record_index\":%zu,\"monitor_id\":%u,"
                              "\"test_id\":%u,\"unit_scaling_id\":%u,"
                              "\"value_encoded\":%u,\"minimum_encoded\":%u,"
                              "\"maximum_encoded\":%u,\"scaled\":",
                              j,monitor.monitor_id,monitor.test_id,
                              monitor.scaling_id,monitor.encoded_value,
                              monitor.encoded_minimum,monitor.encoded_maximum)<0)
                    return false;
                if (monitor.scaled && identity) {
                    if (fputs("{\"definition\":\"ISO15031-5:2006-ANNEX-E-SUBSET\","
                              "\"unit\":",f)==EOF ||
                        !quoted(f,monitor.unit) ||
                        fputs(",\"value\":",f)==EOF ||
                        !cd::j1979::write_json_number(f,monitor.value) ||
                        fputs(",\"minimum\":",f)==EOF ||
                        !cd::j1979::write_json_number(f,monitor.minimum) ||
                        fputs(",\"maximum\":",f)==EOF ||
                        !cd::j1979::write_json_number(f,monitor.maximum) ||
                        fputs(",\"numeric_relation\":",f)==EOF ||
                        !quoted(f,j1979_monitor_relation_name(monitor.relation)) ||
                        fputs(",\"monitor_verdict\":null}",f)==EOF)
                        return false;
                } else if (fputs("null",f)==EOF) return false;
                if (fputc('}',f)==EOF) return false;
            }
        }
        if (fputc(']',f)==EOF) return false;
        /* Mode 09 counters and identification text are exactly decoded
         * from one correlated CAN reply. A VIN or printed ECU name is not
         * a hardware provenance proof.
         */
        if (fputs(",\"vehicle_info\":",f)==EOF) return false;
        j1979_vehicle_info info{};
        const bool info_response=s->request_size==2&&s->request[0]==9&&s->response&&
            (!strcmp(s->status,"RAW")||!strcmp(s->status,"PASSED"));
        const auto basic=info_response?cd::j1979::basic_vehicle_info(
            s->request[1],{s->response,s->response_size},
            cd::j1979::IdentificationScope::historical):std::nullopt;
        if(basic){
            if(fprintf(f,"{\"info_type\":%u,\"regulatory_verdict\":null,"
                         "\"physical_ecu_verified\":false,\"values\":[",s->request[1])<0)return false;
            for(std::size_t j=0;j<basic->size();++j){
                if((j&&fputc(',',f)==EOF)||!quoted(f,basic->at(j).c_str()))return false;
            }
            if(fputs("]}",f)==EOF)return false;
        } else if (s->request_size==2 && s->request[0]==9 &&
            !strcmp(s->status,"RAW") && s->response &&
            j1979_vehicle_info_decode(s->request[1],s->response,
                                      s->response_size,&info)) {
            if (fprintf(f,"{\"info_type\":%u,\"regulatory_verdict\":null,"
                          "\"physical_ecu_verified\":false",
                        info.info_type)<0) return false;
            if (info.counter_vector) {
                if (fprintf(f,",\"counter_count\":%u,"
                              "\"general_denominator\":%u,\"ignition_cycles\":%u,"
                              "\"monitors\":[",
                            info.counter_count,info.general_denominator,
                            info.ignition_cycles)<0) return false;
                for (unsigned j=0;j<info.monitor_count;++j) {
                    const j1979_info_monitor *m=&info.monitors[j];
                    if ((j&&fputc(',',f)==EOF) ||
                        fputs("{\"name\":",f)==EOF || !quoted(f,m->name) ||
                        fprintf(f,",\"numerator\":%u,\"denominator\":%u,"
                                  "\"ratio\":",m->numerator,m->denominator)<0)
                        return false;
                    /* Ratios are interpreted observations, not raw counts.
                     * Never attribute them without a declared VIN that
                     * remained stable throughout the scan. */
                    if (m->ratio_valid && identity) {
                        if (!cd::j1979::write_json_number(f,m->ratio)) return false;
                    } else if (fputs("null",f)==EOF) return false;
                    if (fputc('}',f)==EOF) return false;
                }
                if (fputc(']',f)==EOF) return false;
            } else if (info.printable_text) {
                if (fputs(",\"values\":[",f)==EOF ||
                    !quoted(f,info.text) || fputc(']',f)==EOF) return false;
            }
            if (fputc('}',f)==EOF) return false;
        } else if (fputs("null",f)==EOF) return false;
        /* SAE J1979 Mode 03/07/0A two-byte DTC encoding: retain raw
         * evidence and expose a textual code only on validated records.
         * A code string is not a diagnosis, an ECU attribution or a repair.
         */
        if (fputs(",\"dtc_codes\":[",f)==EOF) return false;
        if (s->request_size==1 &&
            (s->request[0]==3 || s->request[0]==7 || s->request[0]==10) &&
            !strcmp(s->status,"PASSED") &&
            s->response && cd::j1979::valid_can_dtcs(s->request[0],{s->response,s->response_size})) {
            for (size_t j=2;j<s->response_size;j+=2) {
                char code[6]{};
                if (!cd_j1979_native_dtc_code(s->response+j,code) ||
                    (j!=2 && fputc(',',f)==EOF) || !quoted(f,code))
                    return false;
            }
        }
        if (fputs("],\"status\":",f)==EOF || !quoted(f,s->status)) return false;
        if (fputs(",\"detail\":",f)==EOF) return false;
        if (s->detail[0] ? !quoted(f,s->detail) : fputs("null",f)==EOF) return false;
        if (fprintf(f,",\"duration_ms\":%u}",s->duration_ms)<0) return false;
    }
    if (fputs("],\"operating_context\":",f)==EOF) return false;
    std::vector<cd::j1979::Observation> observations;
    observations.reserve(r->step_count);
    for (size_t i=0;i<r->step_count;++i) {
        const auto& step=r->steps[i];
        observations.push_back({{step.request,step.request_size},{step.response,step.response_size},
            !strcmp(step.status,"RAW") || !strcmp(step.status,"PASSED"),true});
    }
    if (!cd::j1979::write_context_json(f,observations,identity) ||
        !cd::j1979::write_projections(f,observations,identity)) return false;
    // SAE J1979 Mode01/PID01 readiness uses the same tested parser as ELM
    // legacy and historical replay. A CAN payload cannot establish an ECU's
    // readiness unless the pinned physical identity survived final recheck.
    if(fputs(",\"readiness\":",f)==EOF)return false;
    const auto readiness=cd::j1979::selected_readiness_json(observations,identity);
    if(fwrite(readiness.data(),1,readiness.size(),f)!=readiness.size())return false;
    return fputs("}\n",f)!=EOF;
}

bool j1979_can_write_json(FILE *f,const j1979_can_plan *p,const j1979_can_result *r,const char *iface){
    return j1979_can_write_json_transport(f,p,r,iface,"LINUX_SOCKETCAN_ISOTP");
}
