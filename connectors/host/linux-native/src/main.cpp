#define _POSIX_C_SOURCE 200809L
#include "cf1.h"
#include "native_evidence_io.hpp"
#include "gds_calibration_history_preview.hpp"
#include "flexfuel_cross_os.hpp"
#include "e39_diagnostic_dispatch.hpp"
#include "vat_numeric_review.hpp"
#include "gmlan_envelope_preview.hpp"
#include "knowledge_native.hpp"
#include "connector_discovery.hpp"
#include "native_interrupt.hpp"
#include "programming_journal.hpp"
#include "offline_backup.hpp"
#include "recovery_bundle.hpp"
#include "offline_memory.hpp"
#include "connector_checkpoint.hpp"
#include "doip_archive.hpp"
#include "doip_discovery.hpp"
#include <stdexcept>
#include <map>
#include <optional>
#include <initializer_list>
#include "linux_release_catalog.hpp"
#include "linux_debug_catalog.hpp"
#include "firmware_rom_cli.hpp"
#include "firmware_package_cli.hpp"
#include "firmware_update_cli.hpp"
#include "firmware_first_install_cli.hpp"
#include "j1979_mode06_review.hpp"
#include "j1979_pid_availability.hpp"
#include "j1979_elm_monitor_evidence.hpp"
#include "j1979_mode09_data_review.hpp"
#include "j1979_mode09_data.hpp"
#include "j1979_mode09_availability.hpp"
#include "j1979_mode09_review.hpp"
#include "j1979_mode09_physical.hpp"
#include "j1979_host_freeze.hpp"
#include "cf1_usb.h"
#include "cl1.h"
#include "j1979_monitor_availability.hpp"
#include "j1979_monitor_scaling.h"
#include <cmath>
#include <sstream>
#include <iomanip>
#include <locale>
#include "cl1_usb.h"
#include "j1979_can_cli.h"
#include "j1979_gm_dpf_worksheet.hpp"
#include "j1979_mode08_definition.hpp"
#include "gmlan_identity.hpp"
#include "j1979_socket_campaign.hpp"
#include "j1979_live_export.hpp"
#include "j1979_live_options.hpp"
#include "j1979_live_progress.hpp"
#include "j1979_network_journal.hpp"
#include "j1979_can_network.hpp"
#include "j1979_elm_can.hpp"
#include "j1979_elm_can_trace.hpp"
#include "j1979_elm_can_journal.hpp"
#include "j1979_elm_can_campaign.hpp"
#include "j1979_catalogue_projection.hpp"
#include "j1979_isotp.h"
#include "j1979_socketcan_bitrate.hpp"
#include "j1979_cm1.hpp"
#include "j1979_host_maintenance.hpp"
#include "j1979_cu45_session.hpp"
#include "j1979_cj1.hpp"
#include "j1979_cj1_history.hpp"
#include "j1979_cf1_history.hpp"
#include "j1979_cu1.hpp"
#include "j1979_discovery.hpp"
#include "j1979_legacy_scan.hpp"
#include "j1979_legacy_scan_wire.hpp"
#include "j1979_legacy_journal.hpp"
#include "j1979_legacy_live_journal.hpp"
#include "j1979_legacy_mutation.hpp"
#include "j1979_legacy_mutation_inspection.hpp"
#include "j1979_can_history.hpp"
#include "j1979_network_history.hpp"
#include "j1979_native_live_inspection.hpp"
#include "j1979_live_evidence.hpp"
#include "j1979_historical_can_plan.hpp"
#include "j1979_legacy_discovery_history.hpp"
#include "j1979_legacy_scan_history.hpp"
#include "j1979_legacy_mutation_history.hpp"
#include "j1979_legacy_freeze_history.hpp"
#include "j1979_can_freeze_history.hpp"
#include "j1979_live_history.hpp"
#include "j1979_legacy_discovery_binding.hpp"
#include "j1979_legacy_freeze_wire.hpp"
#include "j1979_legacy_live_wire.hpp"
#include <time.h>
#include <array>
#include <algorithm>
#include <charconv>
#include <string_view>
#include <exception>

#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <openssl/evp.h>
#include <openssl/crypto.h>
#include <signal.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>
#include <memory>
#include <new>
#include <utility>
#include <filesystem>

#ifndef O_NOFOLLOW
#error "Native evidence input requires O_NOFOLLOW (POSIX Linux)"
#endif
#ifndef O_CLOEXEC
#error "Native evidence input requires O_CLOEXEC (POSIX Linux)"
#endif

using input=cd::evidenceio::Snapshot;
struct json_writer {
    std::unique_ptr<char[]> bytes;
    size_t used = 0;
    size_t capacity;
    bool failed = false;
    explicit json_writer(size_t maximum) : capacity(maximum) {}
};

static int error(const char *message) {
    fprintf(stderr, "CamaroDiag native J1979: %s\n", message);
    return 2;
}
static void sha256_hex(const unsigned char* bytes,std::size_t n,char (&digest)[65]){
    if(!cd::evidenceio::sha256({bytes,n},digest)){
        fprintf(stderr,"SHA-256 unavailable\n");exit(2);
    }
}
static bool load_regular(const char* path,std::size_t maximum,input* out){
    return cd::evidenceio::read_snapshot(path,maximum,*out);
}
static void free_input(input* v){*v=input{};}
static bool same_input(const input* a,const input* b){return cd::evidenceio::same_snapshot(*a,*b);}
static bool separate(const input* a,const input* b){return cd::evidenceio::separate(*a,*b);}
static void write_literal(json_writer *j, const char *text) {
    size_t length = strlen(text);
    if (j->failed || j->used >= j->capacity || length >= j->capacity - j->used) { j->failed = true; return; }
    memcpy(j->bytes.get() + j->used, text, length);
    j->used += length; j->bytes[j->used] = 0;
}
static void write_unsigned(json_writer *j, uint64_t n) {
    char b[32];
    snprintf(b, sizeof(b), "%" PRIu64, n);
    write_literal(j, b);
}
static void write_bool(json_writer *j, bool b) { write_literal(j, b ? "true" : "false"); }
static void write_string(json_writer *j, const char *value) {
    /* All values in this exporter come from fixed trusted strings, or from
     * the validated VIN. No untrusted filenames or arbitrary ECU bytes. */
    write_literal(j, "\""); write_literal(j, value); write_literal(j, "\"");
}
static void write_hex(json_writer *j, const uint8_t *bytes, size_t n) {
    static const char alphabet[] = "0123456789ABCDEF";
    char local[7] = {0};
    if (!bytes || n > 3) { j->failed = true; return; }
    for (size_t i = 0; i < n; ++i) {
        local[2*i] = alphabet[bytes[i] >> 4];
        local[2*i+1] = alphabet[bytes[i] & 15];
    }
    write_string(j, local);
}
static void write_can_hex(json_writer *j, uint32_t value) {
    char local[9];
    snprintf(local, sizeof(local), "%X", value);
    write_string(j, local);
}
static void write_array(json_writer *j, const uint8_t *values, size_t n) {
    write_literal(j, "[");
    for (size_t i = 0; i < n; ++i) {
        if (i) write_literal(j, ",");
        write_unsigned(j, values[i]);
    }
    write_literal(j, "]");
}
static void write_prefix(json_writer *j, const cf1_evidence *e, const char *capture_digest) {
    write_literal(j, "{\n"
        "\"schema\":\"camarodiag-j1979-native-freeze-prefix-linux-c-v1\","
        "\"protocol\":\"SAE-J1979\","
        "\"source\":\"OFFLINE_CF1_PREFIX\","
        "\"profile\":{"
        "\"request_can_id\":");
    write_can_hex(j, e->plan.tx);
    write_literal(j, ",\"response_can_id\":"); write_can_hex(j, e->plan.rx);
    write_literal(j, ",\"extended\":"); write_bool(j, e->plan.extended);
    write_literal(j, ",\"plan\":{\"expected_vin\":"); write_string(j, e->plan.vin);
    write_literal(j, ",\"frames\":"); write_array(j, e->plan.frames, e->plan.frame_count);
    write_literal(j, ",\"selected_pids\":"); write_array(j, e->plan.pids, e->plan.pid_count);
    write_literal(j, ",\"budget_ms\":"); write_unsigned(j, e->plan.budget_ms);
    write_literal(j, "}},"
        "\"expected_vin_independently_supplied\":true,"
        "\"prefix_integrity_verified\":true,"
        "\"capture_integrity_verified\":false,"
        "\"execution_completed\":false,"
        "\"terminal_present\":false,"
        "\"physical_vehicle_verified\":false,"
        "\"hardware_provenance_verified\":false,"
        "\"evidence_authenticated\":false,"
        "\"permits_programming\":false,"
        "\"unobserved_request_transmitted\":false,"
        "\"frame_states_are_provisional\":true,"
        "\"timing_independently_verified\":false,"
        "\"authenticated\":false,"
        "\"diagnostic_verdict\":null,"
        "\"complete_records\":");
    write_unsigned(j, e->record_count);
    write_literal(j, ",\"complete_observations\":");
    write_unsigned(j, e->observation_count);
    write_literal(j, ",\"last_complete_offset\":");
    write_unsigned(j, e->last_complete_offset);
    write_literal(j, ",\"discarded_tail_bytes\":");
    write_unsigned(j, e->discarded_tail_bytes);
    write_literal(j, ",\"interruption\":");
    write_string(j, e->interruption);
    write_literal(j, ",\"replay_terminated_by_missing_observation\":");
    write_bool(j, e->replay_missing_observation);
    write_literal(j, ",\"last_observed_request_hex\":");
    if (e->has_last_request) write_hex(j, e->last_request, e->last_request_length);
    else write_literal(j, "null");
    write_literal(j, ",\"next_unobserved_request_hex\":");
    if (e->has_next_request) write_hex(j, e->next_request, e->next_request_length);
    else write_literal(j, "null");
    write_literal(j, ",\"observed_initial_vin_in_prefix\":");
    if (e->initial_vin_observed) write_string(j, e->initial_vin);
    else write_literal(j, "null");
    write_literal(j, ",\"observed_final_vin_in_prefix\":");
    if (e->final_vin_observed) write_string(j, e->final_vin);
    else write_literal(j, "null");
    write_literal(j, ",\"visited_frame_numbers_in_prefix\":[");
    for (size_t i = 0; i < e->visited_frames; ++i) {
        if (i) write_literal(j, ",");
        write_unsigned(j, e->progress[i].number);
    }
    write_literal(j, "],\"unvisited_frame_numbers_in_prefix\":[");
    for (size_t i = e->visited_frames; i < e->plan.frame_count; ++i) {
        if (i != e->visited_frames) write_literal(j, ",");
        write_unsigned(j, e->plan.frames[i]);
    }
    write_literal(j, "],\"observed_frame_progress\":[");
    for (size_t i = 0; i < e->visited_frames; ++i) {
        const cf1_frame_progress *f = &e->progress[i];
        if (i) write_literal(j, ",");
        write_literal(j, "{\"frame\":"); write_unsigned(j, f->number);
        write_literal(j, ",\"provisional_status\":");
        write_string(j, f->provisional_status);
        write_literal(j, ",\"status_finalized\":false,\"inventory_complete_in_prefix\":");
        write_bool(j, f->inventory_complete);
        write_literal(j, ",\"trigger_stable_in_prefix\":");
        write_bool(j, f->trigger_stable);
        write_literal(j, ",\"advertised_measurement_count\":");
        write_unsigned(j, f->advertised_count);
        write_literal(j, ",\"measurement_observation_count\":");
        write_unsigned(j, f->measurement_count);
        write_literal(j, ",\"transmitted_measurement_count\":");
        write_unsigned(j, f->transmitted_count);
        write_literal(j, "}");
    }
    write_literal(j, "],\"recorded_observation_duration_ms\":");
    write_unsigned(j, e->total_duration_ms);
    write_literal(j, ",\"capture_sha256\":");
    write_string(j, capture_digest);
    write_literal(j, ",\"replay_stop_reason\":");
    if (e->recipe_stopped) write_string(j, e->recipe_stop_reason);
    else write_literal(j, "null");
    write_literal(j, "}\n");
}
static void write_complete(json_writer *j, const cf1_evidence *e, const char *digest,
                           bool live, bool authenticated, bool proof_sent) {
    write_literal(j, "{\n"
        "\"schema\":\"camarodiag-functional-j1979-native-freeze-linux-c-v1\","
        "\"protocol\":\"SAE-J1979\","
        "\"source\":");
    write_string(j, live ? "LIVE_USB_CU2" : "OFFLINE_CF1");
    write_literal(j, ",\"capture_integrity_verified\":");
    write_bool(j, e->capture_integrity_verified);
    write_literal(j, ",\"execution_completed\":"); write_bool(j, e->execution_completed);
    write_literal(j,
        ",\"terminal_present\":true,"
        "\"device_credential_authenticated\":");
    write_bool(j, authenticated);
    write_literal(j, ",\"client_proof_sent\":");
    write_bool(j, proof_sent);
    write_literal(j, ",\"physical_vehicle_verified\":false,"
        "\"hardware_provenance_verified\":false,"
        "\"permits_programming\":false,"
        "\"evidence_authenticated\":false,"
        "\"profile\":{\"request_can_id\":");
    write_can_hex(j, e->plan.tx);
    write_literal(j, ",\"response_can_id\":"); write_can_hex(j, e->plan.rx);
    write_literal(j, ",\"extended\":"); write_bool(j, e->plan.extended);
    write_literal(j, ",\"plan\":{\"expected_vin\":"); write_string(j, e->plan.vin);
    write_literal(j, ",\"frames\":"); write_array(j, e->plan.frames, e->plan.frame_count);
    write_literal(j, ",\"selected_pids\":"); write_array(j, e->plan.pids, e->plan.pid_count);
    write_literal(j, ",\"budget_ms\":"); write_unsigned(j, e->plan.budget_ms);
    write_literal(j, "}},\"observations\":"); write_unsigned(j, e->observation_count);
    write_literal(j, ",\"duration_ms\":"); write_unsigned(j, e->terminal_duration_ms);
    write_literal(j, ",\"stop_reason\":");
    if (e->recipe_stopped) write_string(j, e->terminal_stop_reason);
    else write_literal(j, "null");
    write_literal(j, ",\"initial_vin\":");
    if (e->initial_vin_observed) write_string(j, e->initial_vin);
    else write_literal(j, "null");
    write_literal(j, ",\"final_vin\":");
    if (e->final_vin_observed) write_string(j, e->final_vin);
    else write_literal(j, "null");
    write_literal(j, ",\"frame_states\":[");
    for (size_t i = 0; i < e->visited_frames; ++i) {
        if (i) write_literal(j, ",");
        write_string(j, e->progress[i].provisional_status);
    }
    write_literal(j, "],\"capture_sha256\":");
    write_string(j, digest);
    write_literal(j, "}\n");
}
static bool atomic_create(const char* path,const char* content,std::size_t n){
    return content&&cd::evidenceio::create_new(path,{reinterpret_cast<const unsigned char*>(content),n});
}
static bool report_prefix(const input *capture, const char *vin,
                          std::unique_ptr<char[]> *json_out, size_t *size_out) {
    cf1_evidence e{};
    char err[256] = {0};
    if (cf1_inspect_prefix(capture->bytes.get(), capture->length, vin, &e, err, sizeof(err))) {
        fprintf(stderr, "CF/1 rejected: %s\n", err);
        cf1_evidence_free(&e);
        return false;
    }
    json_writer writer{65536};
    writer.bytes.reset(new (std::nothrow) char[writer.capacity]{});
    if (writer.bytes) write_prefix(&writer, &e, capture->digest);
    bool ok = writer.bytes.get() && !writer.failed;
    cf1_evidence_free(&e);
    if (!ok) { writer.bytes.reset(); return false; }
    *json_out = std::move(writer.bytes);
    *size_out = writer.used;
    return true;
}
static int inspect(const char *capture_path, const char *vin, const char *output) {
    input original{}, again{};
    std::unique_ptr<char[]> report;
    size_t report_size = 0;
    bool ok = load_regular(capture_path, CF1_MAX_BYTES, &original);
    if (ok) ok = report_prefix(&original, vin, &report, &report_size);
    if (ok) ok = load_regular(capture_path, CF1_MAX_BYTES, &again) &&
                 same_input(&original, &again);
    if (ok) ok = atomic_create(output, report.get(), report_size);
    report.reset(); free_input(&again); free_input(&original);
    return ok ? 0 : error("CF/1 inspection failed, source changed, or output exists");
}
static int inspect_complete(const char *capture_path, const char *vin, const char *output) {
    input original{}, again{};
    bool ok = load_regular(capture_path, CF1_MAX_BYTES, &original);
    cf1_evidence evidence{};
    char err[256] = {0};
    if (ok) ok = cf1_inspect_complete(original.bytes.get(), original.length, vin,
                                     &evidence, err, sizeof(err)) == 0;
    if (!ok && *err) fprintf(stderr, "CF/1 rejected: %s\n", err);
    json_writer writer{65536};
    if (ok) {
        writer.bytes.reset(new (std::nothrow) char[writer.capacity]{});
        ok = writer.bytes.get() != NULL;
        if (ok) write_complete(&writer, &evidence, original.digest, false, false, false);
        if (writer.failed) ok = false;
    }
    if (ok) ok = load_regular(capture_path, CF1_MAX_BYTES, &again) &&
                 same_input(&original, &again);
    if (ok) ok = atomic_create(output, writer.bytes.get(), writer.used);
    writer.bytes.reset();
    cf1_evidence_free(&evidence);
    free_input(&again); free_input(&original);
    return ok ? 0 : error("Full CF/1 inspection failed or output exists");
}
/* Full-terminal verification also replays every observation. It cannot use
 * prefix verification (which rejects terminal records by design), and it
 * never inherits live USB authentication claims from a JSON report.
 */
static int verify_complete(const char *capture_path, const char *report_path,
                           const char *output_path, const char *vin) {
    input capture{}, saved{}, capture_again{}, report_again{};
    cf1_evidence evidence{};
    json_writer projection{65536};
    char failure[256] = {0};
    bool valid = load_regular(capture_path, CF1_MAX_BYTES, &capture) &&
                 load_regular(report_path, 67108864, &saved);
    if (valid) valid = separate(&capture, &saved);
    if (valid) valid = cf1_inspect_complete(capture.bytes.get(), capture.length,
                                          vin, &evidence,
                                          failure, sizeof(failure)) == 0;
    if (valid) {
        projection.bytes.reset(new (std::nothrow) char[projection.capacity]{});
        valid = projection.bytes.get() != NULL;
    }
    if (valid) write_complete(&projection, &evidence, capture.digest,
                              false, false, false);
    if (valid) valid = !projection.failed &&
                       projection.used == saved.length &&
                       !memcmp(projection.bytes.get(), saved.bytes.get(), projection.used);
    if (valid) valid = load_regular(capture_path, CF1_MAX_BYTES, &capture_again) &&
                       load_regular(report_path, 67108864, &report_again) &&
                       same_input(&capture, &capture_again) &&
                       same_input(&saved, &report_again);
    if (valid) {
        char proof[1200];
        int n = snprintf(proof, sizeof(proof),
            "{\"schema\":\"camarodiag-j1979-native-freeze-complete-verification-linux-c-v1\","
            "\"consistent\":true,\"capture_integrity_verified\":true,"
            "\"execution_completed\":%s,"
            "\"physical_vehicle_verified\":false,"
            "\"device_credential_authenticated\":false,"
            "\"permits_programming\":false,"
            "\"capture_sha256\":\"%s\",\"report_sha256\":\"%s\","
            "\"verification_scope\":\"CANONICAL_OFFLINE_CF1\"}\n",
            evidence.execution_completed ? "true" : "false",
            capture.digest, saved.digest);
        valid = n > 0 && (size_t)n < sizeof(proof) &&
                atomic_create(output_path, proof, (size_t)n);
    }
    if (!valid && failure[0]) fprintf(stderr, "CF/1 full verification rejected: %s\n", failure);
    projection.bytes.reset();
    cf1_evidence_free(&evidence);
    free_input(&capture_again); free_input(&report_again);
    free_input(&capture); free_input(&saved);
    return valid ? 0 : error("Full CF/1 verification refused: altered or inconsistent evidence");
}
static int verify(const char *capture_path, const char *report_path,
                  const char *output_path, const char *vin) {
    input capture{}, stored{}, recheck_capture{}, recheck_report{};
    std::unique_ptr<char[]> replayed;
    size_t length = 0;
    bool ok = load_regular(capture_path, CF1_MAX_BYTES, &capture) &&
              load_regular(report_path, 67108864, &stored);
    if (ok) ok = separate(&capture, &stored);
    if (ok) ok = report_prefix(&capture, vin, &replayed, &length);
    /* Native canonical verification deliberately compares the entire original
     * byte stream, not an untrusted subset of JSON fields. Alternative JSON
     * formatting/schema require an explicit, separately reviewed importer. */
    if (ok) ok = stored.length == length && !memcmp(stored.bytes.get(), replayed.get(), length);
    if (ok) ok = load_regular(capture_path, CF1_MAX_BYTES, &recheck_capture) &&
                 load_regular(report_path, 67108864, &recheck_report) &&
                 same_input(&capture, &recheck_capture) &&
                 same_input(&stored, &recheck_report);
    if (ok) {
        char verification[1600] = {0};
        int n = snprintf(verification, sizeof(verification),
            "{\"schema\":\"camarodiag-j1979-native-freeze-prefix-verification-linux-c-v1\","
            "\"consistent\":true,\"prefix_integrity_verified\":true,"
            "\"capture_integrity_verified\":false,\"execution_completed\":false,"
            "\"physical_vehicle_verified\":false,\"permits_programming\":false,"
            "\"capture_sha256\":\"%s\",\"report_sha256\":\"%s\","
            "\"verification_scope\":\"CANONICAL_NATIVE_PREFIX_ONLY\"}\n",
            capture.digest, stored.digest);
        ok = n > 0 && (size_t)n < sizeof(verification) &&
             atomic_create(output_path, verification, (size_t)n);
    }
    replayed.reset();
    free_input(&recheck_capture); free_input(&recheck_report);
    free_input(&capture); free_input(&stored);
    return ok ? 0 : error("CF/1 verification refused: wrong report, unstable inputs, or output exists");
}
typedef struct {
    cf1_plan plan;
    const char *port, *credential, *capture, *report, *historical;
    bool approved, compatibility;
} capture_options;
static bool hex_uint32(const char *value, uint32_t *out) {
    if (!value || !*value || *value == '-' || *value == '+') return false;
    if (value[0] == '0' && (value[1] == 'x' || value[1] == 'X'))
        value += 2;
    if (!*value) return false;
    for (const char *p = value; *p; ++p)
        if (!((*p >= '0' && *p <= '9') ||
              (*p >= 'a' && *p <= 'f') ||
              (*p >= 'A' && *p <= 'F'))) return false;
    errno = 0;
    char *end = NULL;
    unsigned long n = strtoul(value, &end, 16);
    if (errno || *end || n > UINT32_MAX) return false;
    *out = (uint32_t)n; return true;
}
static bool decimal_uint32(const char *value, uint32_t *out) {
    if (!value || !*value) return false;
    for (const char *p = value; *p; ++p)
        if (*p < '0' || *p > '9') return false;
    errno = 0;
    char *end = NULL;
    unsigned long n = strtoul(value, &end, 10);
    if (errno || *end || n > UINT32_MAX) return false;
    *out = (uint32_t)n; return true;
}
static bool parse_capture_options(int argc, char **argv, capture_options *o,bool socketcan=false,bool elm=false) {
    memset(o, 0, sizeof(*o));
    o->plan.budget_ms = 180000;
    o->compatibility=socketcan&&!elm&&std::string_view(argv[1])=="record-freeze";
    bool tx = false, rx = false, budget = false, vin = false, extended = false;
    for (int i = 2; i < argc; ++i) {
        const char *name = argv[i];
        if (!strcmp(name, "--extended")) {
            if (extended) return false;
            extended = o->plan.extended = true;
            continue;
        }
        if (!strcmp(name, "--confirm-physical-channel")) {
            if (o->approved) return false;
            o->approved = true; continue;
        }
        if (i + 1 >= argc || argv[i+1][0] == '-') return false;
        const char *value = argv[++i];
        if (!strcmp(name, socketcan&&!elm?"--interface":"--port")) {
            if (o->port) return false;
            o->port = value;
        } else if (!socketcan&&!elm&&!strcmp(name, "--key-file")) {
            if (o->credential) return false;
            o->credential = value;
        } else if (!strcmp(name, "--capture")) {
            if (o->capture) return false;
            o->capture = value;
        } else if (socketcan&&!elm&&!strcmp(name,"--historical-output")) {
            if(o->historical)return false;
            o->historical=value;
        } else if (!strcmp(name, "--output")) {
            if (o->report) return false;
            o->report = value;
        } else if (!strcmp(name, "--tx")) {
            if (tx || !hex_uint32(value, &o->plan.tx)) return false;
            tx = true;
        } else if (!strcmp(name, "--rx")) {
            if (rx || !hex_uint32(value, &o->plan.rx)) return false;
            rx = true;
        } else if (!strcmp(name, "--vin")) {
            if (vin || !cf1_valid_vin(value)) return false;
            memcpy(o->plan.vin, value, 18);
            vin = true;
        } else if (!strcmp(name, "--budget-ms")) {
            if (budget || !decimal_uint32(value, &o->plan.budget_ms))
                return false;
            budget = true;
        } else if (!strcmp(name, "--frame") || !strcmp(name, "--pid")) {
            uint32_t byte = 0;
            if (!hex_uint32(value, &byte) || byte > 255) return false;
            if (!strcmp(name, "--frame")) {
                if (o->plan.frame_count >= CF1_MAX_FRAMES) return false;
                o->plan.frames[o->plan.frame_count++] = (uint8_t)byte;
            } else {
                if (o->plan.pid_count >= CF1_MAX_PIDS) return false;
                o->plan.pids[o->plan.pid_count++] = (uint8_t)byte;
            }
        } else return false;
    }
    if(o->compatibility&&!extended)o->plan.extended=o->plan.tx>0x7ff;
    return o->approved && tx && rx && vin &&
           o->port && (elm||(socketcan?j1979_isotp_valid_interface(o->port):o->credential!=nullptr)) && (o->capture||o->compatibility) && o->report && *o->report &&
           (!o->capture||(*o->capture&&strcmp(o->capture, o->report))) &&
           (!o->historical||(*o->historical&&strcmp(o->historical,o->report)&&(!o->capture||strcmp(o->historical,o->capture)))) &&
           (socketcan||(strcmp(o->credential, o->report) && strcmp(o->credential, o->capture))) &&
           cf1_valid_plan(&o->plan);
}
static bool read_key_file(const char *path, uint8_t key[32]) {
    int fd = open(path, O_RDONLY | O_CLOEXEC | O_NOFOLLOW | O_NONBLOCK);
    if (fd < 0) return false;
    struct stat st;
    bool ok = fstat(fd, &st) == 0 && S_ISREG(st.st_mode) &&
        st.st_size == 32 && (st.st_mode & 0077) == 0;
    if (ok) {
        size_t n = 0;
        while (n < 32) {
            ssize_t got = read(fd, key + n, 32 - n);
            if (got < 0 && errno == EINTR) continue;
            if (got <= 0) { ok = false; break; }
            n += (size_t)got;
        }
    }
    if (close(fd) < 0) ok = false;
    if (!ok) OPENSSL_cleanse(key, 32);
    return ok;
}
static void cancel_handler(int signum) {
    (void)signum;
    cf1_usb_request_cancel();
}
static int capture_native(int argc, char **argv) {
    const bool historical=std::string_view(argv[1])=="record-native-freeze";
    capture_options o{};
    if (!parse_capture_options(argc, argv, &o))
        return error("Explicit physical scope, key, port, VIN, frame and --confirm-physical-channel required");
    if (!isatty(STDIN_FILENO))
        return error("CU/2 requires an interactive local operator approval");
    fprintf(stderr,
        "Selected real USB connector and physical ECU; read-only Mode 02, stationary vehicle? [yes/no] ");
    char answer[16] = {0};
    if (!fgets(answer, sizeof(answer), stdin) || strcmp(answer, "yes\n"))
        return error("No live CU/2 session without explicit confirmation");
    uint8_t key[32] = {0};
    if (!read_key_file(o.credential, key))
        return error("Invalid 32-byte credential file or unsafe file permissions");
    std::unique_ptr<cd::liveexport::Destination> reserved;
    try{
        reserved=std::make_unique<cd::liveexport::Destination>(o.report);
        reserved->check_empty();
    }catch(const std::exception& e){
        OPENSSL_cleanse(key,sizeof(key));return error(e.what());
    }
    struct sigaction action{}, oldint{}, oldterm{};
    action.sa_handler = cancel_handler;
    sigemptyset(&action.sa_mask);
    if(sigaction(SIGINT,&action,&oldint)!=0){
        OPENSSL_cleanse(key,sizeof(key));return error("CU/2 cancellation handler unavailable");
    }
    if(sigaction(SIGTERM,&action,&oldterm)!=0){
        sigaction(SIGINT,&oldint,nullptr);
        OPENSSL_cleanse(key,sizeof(key));return error("CU/2 termination handler unavailable");
    }
    cf1_usb_capture_result usb{};
    char failure[256] = {0};
    int transport = cf1_usb_capture(o.port, &o.plan, key, o.capture,
                                     &usb, failure, sizeof(failure));
    sigaction(SIGINT, &oldint, NULL);
    sigaction(SIGTERM, &oldterm, NULL);
    OPENSSL_cleanse(key, sizeof(key));
    input capture{}, again{};
    cf1_evidence evidence{};
    const bool bound=usb.capture_file_created&&usb.capture_sha256[0]&&
        cd::evidenceio::read_snapshot(o.capture,CF1_MAX_BYTES,capture,true)&&
        capture.length==usb.raw_bytes_received&&strcmp(capture.digest,usb.capture_sha256)==0&&
        cd::evidenceio::read_snapshot(o.capture,CF1_MAX_BYTES,again,true)&&same_input(&capture,&again);
    if(historical){
        try{
            cd::cfhistory::LiveMetadata host{transport==0&&bound,usb.authenticated,usb.client_proof_sent,
                usb.operator_cancelled,usb.host_elapsed_ms,
                bound?std::string(capture.digest):std::string{},
                usb.capture_file_created?std::filesystem::path(o.capture).filename().string():std::string{},
                transport!=0?std::string(failure[0]?failure:"CU/2 transport interrupted"):
                    !bound?std::string("Persisted CF/1 differs from bytes actually recorded"):std::string{}};
            const std::span<const uint8_t> bytes=bound?
                std::span<const uint8_t>(capture.bytes.get(),capture.length):std::span<const uint8_t>{};
            const auto report=cd::cfhistory::live_report(bytes,o.plan,host);
            const auto payload=cd::json::serialize(report,64u*1024u*1024u-1)+"\n";
            if(bound&&(!cd::evidenceio::read_snapshot(o.capture,CF1_MAX_BYTES,again,true)||!same_input(&capture,&again)))
                return error("CU/2 original changed before historical publication");
            reserved->persist(payload);
            using V=cd::json::Value;
            const auto summary=cd::json::serialize(V{V::Object{
                {"capture_integrity_verified",report.at("capture_integrity_verified")},
                {"observations_received",report.at("observations_received")},{"error",report.at("error")}
            }})+"\n";
            if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout)!=0)
                return error("CU/2 report persisted but summary stdout failed");
            const auto& terminal=report.at("summary");
            return report.at("capture_integrity_verified").boolean()&&!terminal.null()&&
                terminal.at("all_frames_stable").boolean()?0:2;
        }catch(const std::exception& e){return error(e.what());}
    }
    bool valid=transport==0&&bound;
    if (valid) {
        valid = cf1_inspect_complete(capture.bytes.get(), capture.length,
                                    o.plan.vin, &evidence,
                                    failure, sizeof(failure)) == 0;
    }
    if (valid) valid = load_regular(o.capture, CF1_MAX_BYTES, &again) &&
                       same_input(&capture, &again);
    json_writer writer{65536};
    writer.bytes.reset(new (std::nothrow) char[writer.capacity]{});
    if (!writer.bytes) valid = false;
    if (writer.bytes.get() && valid) {
        write_complete(&writer, &evidence, capture.digest, true,
                       usb.authenticated, usb.client_proof_sent);
    } else if (writer.bytes) {
        write_literal(&writer,
            "{\"schema\":\"camarodiag-functional-j1979-native-freeze-linux-c-v1\","
            "\"protocol\":\"SAE-J1979\","
            "\"source\":\"LIVE_USB_CU2\","
            "\"capture_integrity_verified\":false,"
            "\"execution_completed\":false,"
            "\"physical_vehicle_verified\":false,"
            "\"permits_programming\":false,"
            "\"device_credential_authenticated\":");
        write_bool(&writer, usb.authenticated);
        write_literal(&writer, ",\"client_proof_sent\":");
        write_bool(&writer, usb.client_proof_sent);
        write_literal(&writer, ",\"observations_received\":0,\"error\":");
        write_string(&writer, failure[0] ? failure : "Capture not fully validated");
        write_literal(&writer, "}\n");
    }
    bool persisted=false;
    if(writer.bytes.get()&&!writer.failed){
        try{
            reserved->persist({writer.bytes.get(),writer.used});persisted=true;
        }catch(const std::exception& e){fprintf(stderr,"CU/2 report persistence: %s\n",e.what());}
    }
    bool all_frames_stable = valid && evidence.execution_completed;
    for (size_t i = 0; i < evidence.visited_frames && all_frames_stable; ++i)
        if (strcmp(evidence.progress[i].provisional_status, "COMPLETE") &&
            strcmp(evidence.progress[i].provisional_status, "ABSENT"))
            all_frames_stable = false;
    int status = all_frames_stable && persisted ? 0 : 2;
    if (!persisted)
        fprintf(stderr, "Native CF/1 report could not be created; original capture is preserved\n");
    if (!valid)
        fprintf(stderr, "Native CF/1 not validated: %s\n", failure[0] ? failure : "Unexpected failure");
    writer.bytes.reset(); free_input(&capture); free_input(&again);
    cf1_evidence_free(&evidence);
    return status;
}

/* Native CL/1 offline replay reuses the same secure input loading, source
 * reread and exclusive 0600 publication as CF/1. It never contacts an ECU.
 * Prefix observations cannot be promoted to a complete terminal receipt.
 */
static bool cl1_project(const input *capture, const char *vin, bool prefix,
                        std::unique_ptr<char[]> *json_out, size_t *size_out, cl1_result *state) {
    char reason[256] = {0};
    memset(state, 0, sizeof(*state));
    int replay = prefix ?
        cl1_inspect_prefix(capture->bytes.get(), capture->length, vin,
                           state, reason, sizeof(reason)) :
        cl1_inspect_complete(capture->bytes.get(), capture->length, vin,
                             state, reason, sizeof(reason));
    if (replay != 0) {
        fprintf(stderr, "CL/1 replay rejected: %s\n", reason);
        return false;
    }
    json_writer w{65536};
    w.bytes.reset(new (std::nothrow) char[w.capacity]{});
    if (!w.bytes) return false;
    write_literal(&w, "{\"schema\":");
    write_string(&w, prefix ? "camarodiag-j1979-live-prefix-linux-c-v1" :
                             "camarodiag-j1979-live-complete-linux-c-v1");
    write_literal(&w, ",\"protocol\":\"SAE-J1979\","
        "\"transport\":\"OFFLINE_CL1\",\"source\":");
    write_string(&w, prefix ? "OFFLINE_CL1_PREFIX" : "OFFLINE_CL1");
    write_literal(&w, ",\"physical_vehicle_verified\":false,"
        "\"device_credential_authenticated\":false,"
        "\"hardware_provenance_verified\":false,"
        "\"permits_programming\":false,"
        "\"raw_only\":true,\"profile\":{\"request_can_id\":");
    write_can_hex(&w,state->plan.tx);
    write_literal(&w,",\"response_can_id\":");
    write_can_hex(&w,state->plan.rx);
    write_literal(&w,",\"extended\":");
    write_bool(&w,state->plan.extended);
    write_literal(&w,",\"expected_vin\":");
    write_string(&w,state->plan.vin);
    write_literal(&w,",\"selected_pids\":");
    write_array(&w,state->plan.pids,state->plan.pid_count);
    write_literal(&w,",\"requested_cycles\":");
    write_unsigned(&w,state->plan.cycles);
    write_literal(&w,",\"interval_ms\":");
    write_unsigned(&w,state->plan.interval_ms);
    write_literal(&w,",\"budget_ms\":");
    write_unsigned(&w,state->plan.budget_ms);
    write_literal(&w,"},\"terminal_present\":");
    write_bool(&w,state->terminal_present);
    write_literal(&w,",\"prefix_integrity_verified\":");
    write_bool(&w,state->prefix_integrity_verified);
    write_literal(&w,",\"capture_integrity_verified\":");
    write_bool(&w,state->capture_integrity_verified);
    write_literal(&w,",\"execution_completed\":");
    write_bool(&w,state->completed && !prefix);
    write_literal(&w,",\"initial_vin_verified\":");
    write_bool(&w,state->initial_vin);
    write_literal(&w,",\"final_vin_verified\":");
    write_bool(&w,state->final_vin);
    write_literal(&w,",\"inventory_complete\":");
    write_bool(&w,state->inventory_complete);
    write_literal(&w,",\"complete_records\":");
    write_unsigned(&w,state->records);
    write_literal(&w,",\"observed_steps\":");
    write_unsigned(&w,state->steps);
    write_literal(&w,",\"completed_cycles\":");
    write_unsigned(&w,state->completed_cycles);
    write_literal(&w,",\"samples\":");
    write_unsigned(&w,state->samples);
    write_literal(&w,",\"raw_samples\":");
    write_unsigned(&w,state->raw_samples);
    write_literal(&w,",\"negative_samples\":");
    write_unsigned(&w,state->negative_samples);
    write_literal(&w,",\"timeout_samples\":");
    write_unsigned(&w,state->timeout_samples);
    write_literal(&w,",\"raw_bytes\":");
    write_unsigned(&w,state->raw_bytes);
    write_literal(&w,",\"recorded_duration_ms\":");
    write_unsigned(&w,state->duration_ms);
    write_literal(&w,",\"last_complete_offset\":");
    write_unsigned(&w,state->last_complete_offset);
    write_literal(&w,",\"discarded_tail_bytes\":");
    write_unsigned(&w,state->discarded_tail_bytes);
    write_literal(&w,",\"interruption\":");
    if (prefix) write_string(&w,state->interruption);
    else write_literal(&w,"null");
    write_literal(&w,",\"stop_code\":");
    write_unsigned(&w,state->stop);
    write_literal(&w,",\"raw_per_selected_pid\":[");
    for (unsigned i=0;i<state->plan.pid_count;++i) {
        if (i) write_literal(&w,",");
        write_unsigned(&w,state->raw_per_pid[i]);
    }
    write_literal(&w,"],\"capture_sha256\":");
    write_string(&w,capture->digest);
    write_literal(&w,"}\n");
    if (w.failed) {w.bytes.reset();return false;}
    *json_out = std::move(w.bytes);
    *size_out=w.used;
    return true;
}
static int cl1_inspect_cli(const char *capture_path, const char *vin,
                           const char *output, bool prefix) {
    input capture{}, again{};
    cl1_result state{};
    std::unique_ptr<char[]> report;
    size_t n=0;
    bool ok=load_regular(capture_path,CL1_MAX_CAPTURE,&capture);
    if (ok) ok=cl1_project(&capture,vin,prefix,&report,&n,&state);
    if (ok) ok=load_regular(capture_path,CL1_MAX_CAPTURE,&again) &&
               same_input(&capture,&again);
    if (ok) ok=atomic_create(output,report.get(),n);
    report.reset();free_input(&capture);free_input(&again);
    return ok?0:error("CL/1 inspection refused: invalid capture, source changed or output exists");
}
static int cl1_verify_cli(const char *capture_path, const char *report_path,
                          const char *proof_path, const char *vin, bool prefix) {
    input capture{}, stored{}, reread_capture{}, reread_report{};
    cl1_result state{};
    std::unique_ptr<char[]> canonical;
    size_t size=0;
    bool ok=load_regular(capture_path,CL1_MAX_CAPTURE,&capture) &&
            load_regular(report_path,65536,&stored);
    if (ok) ok=separate(&capture,&stored);
    if (ok) ok=cl1_project(&capture,vin,prefix,&canonical,&size,&state);
    /* No JSON field can be independently asserted by an untrusted saved
     * report: exact canonical equality is required after strict CL/1 replay.
     */
    if (ok) ok=stored.length==size && !memcmp(stored.bytes.get(),canonical.get(),size);
    if (ok) ok=load_regular(capture_path,CL1_MAX_CAPTURE,&reread_capture) &&
               load_regular(report_path,65536,&reread_report) &&
               same_input(&capture,&reread_capture) &&
               same_input(&stored,&reread_report);
    if (ok) {
        char proof[1024];
        int n=snprintf(proof,sizeof(proof),
            "{\"schema\":\"camarodiag-j1979-live-verification-linux-c-v1\","
            "\"consistent\":true,\"prefix\":%s,"
            "\"capture_integrity_verified\":%s,"
            "\"execution_completed\":%s,"
            "\"physical_vehicle_verified\":false,"
            "\"device_credential_authenticated\":false,"
            "\"permits_programming\":false,"
            "\"capture_sha256\":\"%s\",\"report_sha256\":\"%s\","
            "\"verification_scope\":\"CANONICAL_OFFLINE_CL1\"}\n",
            prefix?"true":"false",
            state.capture_integrity_verified?"true":"false",
            state.completed && !prefix?"true":"false",
            capture.digest,stored.digest);
        ok=n>0 && (size_t)n<sizeof(proof) &&
            atomic_create(proof_path,proof,(size_t)n);
    }
    canonical.reset();
    free_input(&capture);free_input(&stored);
    free_input(&reread_capture);free_input(&reread_report);
    return ok?0:error("CL/1 verification refused: altered report, unstable input or output exists");
}


typedef struct {
    cl1_plan plan;
    const char *port,*credential,*capture,*output,*projection,*csv;
    bool approved,tx_set,rx_set,vin_set,budget_set,cycles_set,interval_set,extended_set;
} cl1_capture_options;
static bool parse_cl1_capture(int argc,char **argv,cl1_capture_options *o) {
    memset(o,0,sizeof(*o));
    o->plan.budget_ms=180000;
    o->plan.cycles=30;
    o->plan.interval_ms=1000;
    for (int i=2;i<argc;++i) {
        const char *flag=argv[i];
        if (!strcmp(flag,"--extended")) {
            if (o->extended_set) return false;
            o->extended_set=true;
            o->plan.extended=true;
            continue;
        }
        if (!strcmp(flag,"--confirm-physical-channel")) {
            if (o->approved) return false;
            o->approved=true;
            continue;
        }
        if (i+1>=argc || argv[i+1][0]=='-') return false;
        const char *value=argv[++i];
        if (!strcmp(flag,"--port")) {
            if (o->port) return false;
            o->port=value;
        } else if (!strcmp(flag,"--key-file")) {
            if (o->credential) return false;
            o->credential=value;
        } else if (!strcmp(flag,"--capture")) {
            if (o->capture) return false;
            o->capture=value;
        } else if (!strcmp(flag,"--output")) {
            if (o->output) return false;
            o->output=value;
        } else if (!strcmp(flag,"--projection-output")) {
            if(o->projection||!*value)return false;
            o->projection=value;
        } else if (!strcmp(flag,"--csv")) {
            if(o->csv||!*value)return false;
            o->csv=value;
        } else if (!strcmp(flag,"--tx")) {
            if (o->tx_set || !hex_uint32(value,&o->plan.tx)) return false;
            o->tx_set=true;
        } else if (!strcmp(flag,"--rx")) {
            if (o->rx_set || !hex_uint32(value,&o->plan.rx)) return false;
            o->rx_set=true;
        } else if (!strcmp(flag,"--vin")) {
            if (o->vin_set || !cf1_valid_vin(value)) return false;
            o->vin_set=true;
            memcpy(o->plan.vin,value,18);
        } else if (!strcmp(flag,"--budget-ms")) {
            if (o->budget_set || !decimal_uint32(value,&o->plan.budget_ms))
                return false;
            o->budget_set=true;
        } else if (!strcmp(flag,"--cycles")) {
            uint32_t n=0;
            if (o->cycles_set || !decimal_uint32(value,&n) || n>1000)
                return false;
            o->cycles_set=true;
            o->plan.cycles=(uint16_t)n;
        } else if (!strcmp(flag,"--interval-ms")) {
            uint32_t n=0;
            if (o->interval_set || !decimal_uint32(value,&n) || n>60000)
                return false;
            o->interval_set=true;
            o->plan.interval_ms=(uint16_t)n;
        } else if (!strcmp(flag,"--pid")) {
            uint32_t n=0;
            if (o->plan.pid_count>=CL1_MAX_PIDS ||
                !hex_uint32(value,&n) || n>255) return false;
            o->plan.pids[o->plan.pid_count++]=(uint8_t)n;
        } else return false;
    }
    const std::array<const char*,5> destinations{o->credential,o->capture,o->output,o->projection,o->csv};
    for(std::size_t a=0;a<destinations.size();++a)
        for(std::size_t b=a+1;b<destinations.size();++b)
            if(destinations[a]&&destinations[b]&&!strcmp(destinations[a],destinations[b]))return false;
    return o->approved && o->tx_set && o->rx_set && o->vin_set &&
        o->port && o->credential && o->capture && o->output &&
        strcmp(o->capture,o->output) && strcmp(o->capture,o->credential) &&
        strcmp(o->output,o->credential) &&
        cl1_valid_plan(&o->plan);
}
static std::string network_utc_label();
static int capture_cl1_native(int argc,char **argv,bool historical=false) {
    cl1_capture_options o{};
    if (!parse_cl1_capture(argc,argv,&o))
        return error("CU/3 requires explicit approved physical pair, VIN, PID, key, port, capture, output, cycles and interval");
    if (!isatty(STDIN_FILENO))
        return error("CU/3 requires a local interactive operator and a stationary vehicle");
    cd::evidenceio::DigestSnapshot key_before{};
    if(historical){
        try{
            namespace fs=std::filesystem;
            if(!*o.port||!cd::json::valid_text(o.port,1024)||!cd::json::valid_text(fs::path(o.capture).filename().string(),1024))
                return error("Invalid CU/3 connector or capture label");
            const auto key=fs::weakly_canonical(o.credential);
            const auto raw=fs::weakly_canonical(o.capture), report=fs::weakly_canonical(o.output);
            if(key==raw||key==report||raw==report||
                fs::symlink_status(o.capture).type()!=fs::file_type::not_found||
                fs::symlink_status(o.output).type()!=fs::file_type::not_found)
                return error("Distinct new CU/3 evidence paths required");
            if(!cd::evidenceio::digest_snapshot(o.credential,32,key_before)||key_before.length!=32)
                return error("CU/3 credential unavailable");
        }catch(const std::exception& e){return error(e.what());}
    }
    fprintf(stderr,
        "CU/3 native Mode 01 RAW recording, selected real USB connector and ECU; stationary vehicle? Type yes: ");
    char confirmation[16]={0};
    if (!fgets(confirmation,sizeof(confirmation),stdin) ||
        strcmp(confirmation,"yes\n"))
        return error("CU/3 physical consent refused, no bytes transmitted");
    struct Key {
        uint8_t bytes[32]{};
        ~Key(){OPENSSL_cleanse(bytes,sizeof(bytes));}
    } key;
    if (!read_key_file(o.credential,key.bytes))
        return error("CU/3 requires a private provisioned 32-byte key, no fallback");
    if(historical){
        cd::evidenceio::DigestSnapshot after{};
        char digest[65]{};
        if(!cd::evidenceio::digest_snapshot(o.credential,32,after)||
           !cd::evidenceio::same_digest_snapshot(key_before,after)||
           !cd::evidenceio::sha256(std::span<const uint8_t>(key.bytes,32),digest)||strcmp(digest,after.digest))
            return error("CU/3 credential changed before acquisition");
    }
    const auto started=historical?network_utc_label():std::string{};
    if(historical&&started.empty())return error("Cannot establish CU/3 acquisition time");
    // Reserve the independent report before the USB handshake. A destination
    // collision must never trigger an otherwise unnecessary vehicle read.
    std::unique_ptr<cd::liveexport::Destination> output,projection,csv;
    std::unique_ptr<cd::evidenceio::ReservedOutput> historical_output;
    try{
        if(historical)historical_output=std::make_unique<cd::evidenceio::ReservedOutput>(o.output);
        else output=std::make_unique<cd::liveexport::Destination>(o.output);
        projection=std::make_unique<cd::liveexport::Destination>(o.projection);
        csv=std::make_unique<cd::liveexport::Destination>(o.csv);
    }catch(const std::exception& e){return error(e.what());}
    constexpr std::size_t historical_report_limit=128u*1024u*1024u;
    const auto persist_output=[&](std::string_view data){
        if(!historical){output->persist(data);return;}
        if(data.empty()||data.size()>historical_report_limit||
           !historical_output->persist({reinterpret_cast<const unsigned char*>(data.data()),data.size()})||
           !historical_output->finish())
            throw std::runtime_error("Historical CU/3 report could not be durably published");
    };
    struct sigaction action{},oldint{},oldterm{};
    action.sa_handler=cancel_handler;
    sigemptyset(&action.sa_mask);
    bool registered=sigaction(SIGINT,&action,&oldint)==0;
    if (registered && sigaction(SIGTERM,&action,&oldterm)!=0) {
        sigaction(SIGINT,&oldint,NULL);
        registered=false;
    }
    cf1_usb_capture_result transport{};
    char failure[256]={0};
    int received=registered ?
        cl1_usb_capture(o.port,&o.plan,key.bytes,o.capture,
                         &transport,failure,sizeof(failure)) : -1;
    if (!registered)
        snprintf(failure,sizeof(failure),"Cannot register cancellation handlers");
    if (registered) {
        sigaction(SIGINT,&oldint,NULL);
        sigaction(SIGTERM,&oldterm,NULL);
    }
    OPENSSL_cleanse(key.bytes,sizeof(key.bytes));
    /* Live credential proof is not an offline hardware attestation.
     * The published schema records only independently replayed CL/1 bytes.
     */
    input capture{},again{};
    std::unique_ptr<char[]> report;
    size_t size=0;
    cl1_result replay{};
    bool complete=received==0 &&
        load_regular(o.capture,CL1_MAX_CAPTURE,&capture);
    // Compare the persisted plan with the approved scope, not only its VIN.
    // An inventory that ends early after all selected PIDs are advertised is
    // distinct from whole-inventory coverage; keep the reported flag intact.
    const bool replayed=complete&&cl1_project(&capture,o.plan.vin,false,&report,&size,&replay);
    const auto& approved=o.plan;const auto& observed=replay.plan;
    const bool captured=replayed&&replay.capture_integrity_verified&&
        observed.tx==approved.tx&&observed.rx==approved.rx&&observed.extended==approved.extended&&
        observed.budget_ms==approved.budget_ms&&observed.cycles==approved.cycles&&
        observed.interval_ms==approved.interval_ms&&observed.pid_count==approved.pid_count&&
        !memcmp(observed.pids,approved.pids,approved.pid_count);
    complete=captured&&replay.completed&&replay.initial_vin&&replay.final_vin;
    // Keep a valid negative terminal as a canonical report, with a nonzero
    // process exit code; only a rejected capture gets a failure envelope.
    const bool canonical=captured&&load_regular(o.capture,CL1_MAX_CAPTURE,&again)&&
        same_input(&capture,&again)&&transport.capture_file_created&&
        transport.authenticated&&transport.client_proof_sent&&!transport.operator_cancelled&&
        transport.terminal_received&&transport.raw_bytes_received==capture.length&&
        !strcmp(transport.capture_sha256,capture.digest);
    complete=complete&&canonical;
    const auto live_metadata=[&](cd::json::Value::Object fields,bool valid){
        using V=cd::json::Value;
        fields["source"]=V{std::string("LIVE_USB_CU3")};
        fields["device_credential_authenticated"]=V{transport.authenticated};
        fields["client_proof_sent"]=V{transport.client_proof_sent};
        fields["cancelled"]=V{transport.operator_cancelled};
        fields["host_elapsed_ms"]=V{cd::json::Integer{std::to_string(transport.host_elapsed_ms)}};
        fields["raw_capture_name"]=V{std::filesystem::path(o.capture).filename().string()};
        fields["version"]=V{std::string("native-cxx20")};
        fields["declared_connector"]=V{std::string(o.port)};
        std::ostringstream ecu;ecu.imbue(std::locale::classic());
        ecu<<"CAN "<<std::uppercase<<std::hex<<o.plan.tx<<'/'<<o.plan.rx;
        fields["declared_ecu"]=V{ecu.str()};
        fields["started_at_utc"]=V{started};
        fields["finished_at_utc"]=V{std::max(started,network_utc_label())};
        fields["observed_vin"]=valid&&replay.initial_vin?V{std::string(o.plan.vin)}:V{};
        return fields;
    };
    if (canonical) {
        try{
            if(historical){
                using V=cd::json::Value;
                auto fields=cd::network::history::portable_cl1_complete(
                    {capture.bytes.get(),capture.length},o.plan.vin,capture.digest).object();
                const auto data=cd::json::serialize(V{live_metadata(std::move(fields),true)},historical_report_limit-1)+"\n";
                if(!load_regular(o.capture,CL1_MAX_CAPTURE,&again)||!same_input(&capture,&again))
                    return error("CL/1 source changed before historical publication");
                persist_output(data);
            }else persist_output(std::string_view(report.get(),size));
        }
        catch(const std::exception& e){
            // Do not replace a partial report or retry the physical operation.
            return error(e.what());
        }
    }
    bool historical_failure_written=false;
    if(!canonical&&historical){
        // Re-read the original, including a failed transport after a complete
        // terminal. A failure receipt carries no measurements or verified flag.
        try{
            input retained{},checked{};
            if(transport.capture_file_created&&load_regular(o.capture,CL1_MAX_CAPTURE,&retained)&&
               retained.length==transport.raw_bytes_received&&!strcmp(retained.digest,transport.capture_sha256)){
                using V=cd::json::Value;
                auto fields=cd::network::history::portable_cl1_complete(
                    {retained.bytes.get(),retained.length},o.plan.vin,retained.digest,true).object();
                const auto& profile=fields.at("profile");
                const auto& pids=profile.at("selected_pids").array();
                if(profile.at("request_can_id").string()!=
                       [&]{std::ostringstream v;v.imbue(std::locale::classic());v<<std::uppercase<<std::hex<<o.plan.tx;return v.str();}()||
                   profile.at("response_can_id").string()!=
                       [&]{std::ostringstream v;v.imbue(std::locale::classic());v<<std::uppercase<<std::hex<<o.plan.rx;return v.str();}()||
                   profile.at("extended").boolean()!=o.plan.extended||
                   profile.at("requested_cycles").unsigned_integer()!=o.plan.cycles||
                   profile.at("interval_ms").unsigned_integer()!=o.plan.interval_ms||
                   profile.at("budget_ms").unsigned_integer()!=o.plan.budget_ms||pids.size()!=o.plan.pid_count)
                    throw std::invalid_argument("CL/1 failed capture scope differs from approval");
                for(std::size_t i=0;i<pids.size();++i)
                    if(pids[i].unsigned_integer()!=o.plan.pids[i])
                        throw std::invalid_argument("CL/1 failed capture PID differs from approval");
                fields["capture_integrity_verified"]=V{false};
                fields["summary"]=V{};fields["result"]=V{};
                fields["error"]=V{std::string(transport.operator_cancelled?"Cancelled":
                    received!=0?"USB_CAPTURE_INCOMPLETE":"INDEPENDENT_CL1_REPLAY_FAILED")};
                const auto data=cd::json::serialize(V{live_metadata(std::move(fields),false)},historical_report_limit-1)+"\n";
                if(!load_regular(o.capture,CL1_MAX_CAPTURE,&checked)||!same_input(&retained,&checked))
                    return error("CL/1 failure evidence changed before publication");
                persist_output(data);historical_failure_written=true;
            }
        }catch(const std::invalid_argument&){
            // No bound valid plan: keep the existing forensic failure envelope.
        }catch(const std::exception& e){return error(e.what());}
    }
    if (!canonical&&!historical_failure_written) {
        /* A failed live capture is still a valuable forensic prefix.
         * Never turn its incomplete/unsafe status into a successful report.
         */
        char failed_report[1200];
        int count=snprintf(failed_report,sizeof(failed_report),
            "{\"schema\":\"camarodiag-j1979-live-capture-failure-linux-c-v1\","
            "\"protocol\":\"SAE-J1979\",\"source\":\"LIVE_USB_CU3\","
            "\"execution_completed\":false,\"capture_integrity_verified\":false,"
            "\"physical_vehicle_verified\":false,\"permits_programming\":false,"
            "\"client_proof_sent\":%s,\"terminal_received\":%s,"
            "\"retained_bytes\":%zu,\"failure\":",
            transport.client_proof_sent?"true":"false",
            transport.terminal_received?"true":"false",
            transport.raw_bytes_received);
        if (count>0 && (size_t)count<sizeof(failed_report)-3) {
            size_t position=(size_t)count;
            /* Do not quote raw path, key, or external error text. */
            const char *reason=received!=0 ? "USB_CAPTURE_INCOMPLETE" :
                               "INDEPENDENT_CL1_REPLAY_FAILED";
            int written=snprintf(failed_report+position,
                sizeof(failed_report)-position,"\"%s\"}\n",reason);
            if (written>0 && (size_t)written<sizeof(failed_report)-position){
                try{persist_output(std::string_view(failed_report,position+(size_t)written));}
                catch(const std::exception& e){return error(e.what());}
            }
        }
        fprintf(stderr,"CU/3: no qualified complete report; raw capture retained when created (%s)\n",
                failure[0]?failure:"independent replay failed or output unavailable");
    }
    // Transport has closed. A valid negative terminal may still yield a
    // useful incomplete projection; torn captures require separate inspection.
    bool exports_complete=true;
    if(projection->requested()||csv->requested()){
        exports_complete=false;
        if(canonical){
            try{
                const auto projected=cd::network::history::bind_native_live_projection(
                    cd::network::history::project_cl1_live({capture.bytes.get(),capture.length},
                        {o.plan.tx,o.plan.rx},o.plan.vin),capture.digest);
                const auto numeric=projection->requested()?cd::json::serialize(projected.report)+"\n":std::string{};
                const auto table=csv->requested()?cd::network::history::native_live_csv(projected):std::string{};
                input checked{};
                if(!load_regular(o.capture,CL1_MAX_CAPTURE,&checked)||!same_input(&capture,&checked))
                    return error("CL/1 source changed before export");
                projection->check_empty();csv->check_empty();
                projection->persist(numeric);csv->persist(table);
                input final{};
                if(!load_regular(o.capture,CL1_MAX_CAPTURE,&final)||!same_input(&capture,&final))
                    return error("CL/1 source changed after export");
                exports_complete=projected.complete;
            }catch(const std::exception& e){return error(e.what());}
        }
    }
    report.reset();
    free_input(&capture);free_input(&again);
    if(historical){
        printf("{\"verified\":%s,\"execution_completed\":%s}\n",
            canonical?"true":"false",complete&&exports_complete?"true":"false");
        return !canonical?2:complete&&exports_complete?0:7;
    }
    return complete&&exports_complete?0:2;
}

static int cj1_inspect_cli(const char* capture_path,const char* vin,const char* output) {
    input original{},again{};
    try {
        if(!load_regular(capture_path,cd::cj1::max_capture,&original))return error("CJ/1 input invalid");
        const auto evidence=cd::cj1::inspect({original.bytes.get(),original.length});
        const auto report=cd::cj1::report(evidence,vin,original.digest);
        if(!load_regular(capture_path,cd::cj1::max_capture,&again)||!same_input(&original,&again))
            return error("CJ/1 source changed during inspection");
        if(!atomic_create(output,report.data(),report.size()))return error("CJ/1 output already exists or unavailable");
        return evidence.integrity_verified&&evidence.end==1&&evidence.vin==vin?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int cm1_cli(const char* journal_path,const char* report_path,const char* proof_path,
                   const char* vin,bool prefix,bool historical=false) {
    input original{},again{},stored{},stored_again{};
    try {
        if (!load_regular(journal_path,cd::cm1::max_journal,&original))
            return error("CM/1 input is not a bounded regular file");
        const auto evidence=cd::cm1::inspect({original.bytes.get(),original.length},vin,prefix);
        const auto canonical=cd::cm1::report(evidence,original.digest);
        if (proof_path) {
            if (!load_regular(report_path,cd::cm1::max_report,&stored)||!separate(&original,&stored)||
                !cd::cm1::report_matches(evidence,original.digest,
                    {reinterpret_cast<const char*>(stored.bytes.get()),stored.length}))
                return error("CM/1 report differs from canonical independent replay");
        }
        if (!load_regular(journal_path,cd::cm1::max_journal,&again)||!same_input(&original,&again))
            return error("CM/1 original changed");
        if (proof_path) {
            if (!load_regular(report_path,cd::cm1::max_report,&stored_again)||!same_input(&stored,&stored_again))
                return error("CM/1 report changed");
            const std::string proof=std::string(historical?"{\"schema\":\"camarodiag-j1979-native-maintenance-verification-v1\","
                "\"consistent\":true,\"journal_sha256\":\"":"{\"schema\":\"camarodiag-j1979-native-maintenance-verification-linux-v1\","
                "\"consistent\":true,\"verification_scope\":\"CANONICAL_OFFLINE_CM1\",\"journal_sha256\":\"")+
                original.digest+"\",\"report_sha256\":\""+stored.digest+"\",\"recovery_required\":"+
                (evidence.recovery_required()?"true":"false")+
                ",\"physical_vehicle_verified\":false,\"permits_automatic_retry\":false,\"replayed\":"+
                canonical.substr(0,canonical.size()-1)+"}\n";
            if (proof.size()>cd::cm1::max_report||!atomic_create(proof_path,proof.data(),proof.size()))
                return error("CM/1 proof path unavailable");
        } else if (!atomic_create(report_path,canonical.data(),canonical.size())) {
            return error("CM/1 report path unavailable");
        }
        if(historical){
            const auto summary=cd::json::serialize(cd::json::Value{cd::json::Value::Object{
                {"record_consistency_verified",cd::json::Value{!evidence.prefix}},
                {"prefix_integrity_verified",cd::json::Value{evidence.prefix}},
                {"terminal_present",cd::json::Value{evidence.terminal.has_value()}},
                {"recovery_required",cd::json::Value{evidence.recovery_required()}},
                {"permits_automatic_retry",cd::json::Value{false}}}});
            if(puts(summary.c_str())==EOF||fflush(stdout)!=0)return error("CM/1 summary output failed");
        }
        return evidence.recovery_required()?7:0;
    } catch(const std::exception& e) {
        return error(e.what());
    }
}

static int historical_cm1_offline(int argc,char** argv){
    if(argc<3)return error("Expected CM/1 inspect, verify, inspect-prefix or verify-prefix");
    const std::string_view action=argv[2];
    const bool prefix=action=="inspect-prefix"||action=="verify-prefix";
    const bool verify=action=="verify"||action=="verify-prefix";
    if(!verify&&action!="inspect"&&action!="inspect-prefix")return error("Unknown CM/1 action");
    const char *journal=nullptr,*vin=nullptr,*report=nullptr,*output=nullptr;
    for(int i=3;i<argc;++i){
        const std::string_view flag=argv[i];
        if(i+1>=argc||!*argv[i+1]||argv[i+1][0]=='-')return error("Missing CM/1 option value");
        const char* value=argv[++i];const char** slot=nullptr;
        if(flag=="--journal")slot=&journal;
        else if(flag=="--vin")slot=&vin;
        else if(flag=="--report"&&verify)slot=&report;
        else if(flag=="--output")slot=&output;
        if(!slot||*slot)return error("Unexpected or duplicate CM/1 option");
        *slot=value;
    }
    if(!journal||!vin||!output||(verify&&!report))return error("CM/1 journal, VIN and new output required");
    // All reads are regular snapshots and publication is exclusive; reject
    // canonical aliases here as well, even before inspecting the journal.
    try{
        const auto j=std::filesystem::weakly_canonical(journal),o=std::filesystem::weakly_canonical(output);
        if(j==o)return error("CM/1 input and output paths must differ");
        if(report){
            const auto r=std::filesystem::weakly_canonical(report);
            if(j==r||r==o)return error("CM/1 input and output paths must differ");
        }
        return cm1_cli(journal,verify?report:output,verify?output:nullptr,vin,prefix,true);
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_cu5_archive(const char* journal_path,const char* report_path,
    const char* proof_path,const char* vin){
    input journal{},saved{},journal_again{},saved_again{};
    try{
        if(!load_regular(journal_path,cd::cm1::max_journal,&journal)||
            !load_regular(report_path,cd::cm1::max_report,&saved)||!separate(&journal,&saved))
            return error("CU/5 review requires two distinct bounded input files");
        const auto review=cd::cu45::review_archive({journal.bytes.get(),journal.length},vin,
            journal.digest,{reinterpret_cast<const char*>(saved.bytes.get()),saved.length},saved.digest);
        if(!load_regular(journal_path,cd::cm1::max_journal,&journal_again)||
            !load_regular(report_path,cd::cm1::max_report,&saved_again)||
            !same_input(&journal,&journal_again)||!same_input(&saved,&saved_again))
            return error("CU/5 source changed during review");
        if(!atomic_create(proof_path,review.proof.data(),review.proof.size()))
            return error("CU/5 review requires a new private output file");
        return review.recovery_required?7:0;
    }catch(const std::exception& e){return error(e.what());}
}

namespace {std::uint64_t offline_number(std::string_view);}
struct Cu1Options {
    cd::cj1::Profile profile{0,0,60000,false};
    const char *port{},*credential{},*capture{},*output{},*vehicle{},*ecu{},*connector{};
    std::optional<std::string> vin;
    bool historical{},approved{},tx_set{},rx_set{},budget_set{},ext_set{};
};
static bool parse_cu1(int argc,char** argv,Cu1Options& o) {
    o.historical=std::string_view(argv[1])=="record-j1979-capture";
    const auto parse_can=[&](const char* value,std::uint32_t& result){
        if(!o.historical)return hex_uint32(value,&result);
        try{
            const auto number=offline_number(value);
            if(number>UINT32_MAX)return false;
            result=static_cast<std::uint32_t>(number);return true;
        }catch(const std::invalid_argument&){return false;}
    };
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--extended"){if(o.ext_set)return false;o.ext_set=true;o.profile.extended=true;continue;}
        if(flag=="--confirm-physical-channel"){if(o.approved)return false;o.approved=true;continue;}
        if(i+1>=argc||argv[i+1][0]=='-'||!*argv[i+1])return false;
        const char* value=argv[++i];
        if(flag=="--tx"){if(o.tx_set||!parse_can(value,o.profile.tx))return false;o.tx_set=true;}
        else if(flag=="--rx"){if(o.rx_set||!parse_can(value,o.profile.rx))return false;o.rx_set=true;}
        else if(flag=="--budget-ms"){if(o.budget_set||!decimal_uint32(value,&o.profile.budget))return false;o.budget_set=true;}
        else if(flag=="--vin"){
            if(o.vin)return false;
            std::string_view normalized(value);
            if(o.historical){
                constexpr std::string_view whitespace=" \t\r\n\v\f";
                const auto first=normalized.find_first_not_of(whitespace);
                if(first==std::string_view::npos)return false;
                normalized=normalized.substr(first,normalized.find_last_not_of(whitespace)-first+1);
            }
            o.vin=std::string(normalized);
            if(o.historical)for(char& ch:*o.vin)if(ch>='a'&&ch<='z')ch=static_cast<char>(ch-'a'+'A');
            if(!cf1_valid_vin(o.vin->c_str()))return false;
        }else{
            const char** target=nullptr;
            if(flag=="--port")target=&o.port;
            else if(flag=="--key-file")target=&o.credential;
            else if(flag=="--capture")target=&o.capture;
            else if(flag=="--output")target=&o.output;
            else if(o.historical&&flag=="--vehicle")target=&o.vehicle;
            else if(o.historical&&flag=="--ecu")target=&o.ecu;
            else if(o.historical&&flag=="--connector")target=&o.connector;
            if(!target||*target)return false;
            *target=value;
        }
    }
    const auto label=[](const char* value){
        if(!value)return false;
        const std::string_view s(value);
        return cd::json::valid_text(s,256)&&s.find_first_not_of(' ')!=std::string_view::npos&&
            std::none_of(s.begin(),s.end(),[](unsigned char ch){return ch<32||ch==127;});
    };
    if(o.historical&&(!label(o.vehicle)||!label(o.ecu)||!label(o.connector)))return false;
    return (o.historical||(o.approved&&o.vin))&&o.tx_set&&o.rx_set&&o.port&&o.credential&&o.capture&&o.output&&
        cd::cj1::valid_profile(o.profile)&&strcmp(o.capture,o.output)&&strcmp(o.credential,o.capture)&&strcmp(o.credential,o.output);
}
static int capture_cu1(int argc,char** argv) {
    Cu1Options options;
    if(!parse_cu1(argc,argv,options))return error("CU/1 requires explicit physical profile, independent VIN, key, port and separate output paths");
    std::string utc_stamp;
    if(options.historical){
        try{
            namespace fs=std::filesystem;
            const auto key=fs::weakly_canonical(fs::absolute(options.credential)),capture=fs::weakly_canonical(fs::absolute(options.capture)),
                report=fs::weakly_canonical(fs::absolute(options.output));
            if(key==capture||key==report||capture==report)
                return error("Key, capture and report paths must differ");
            if(fs::symlink_status(options.capture).type()!=fs::file_type::not_found||
                fs::symlink_status(options.output).type()!=fs::file_type::not_found)
                return error("New capture and report paths required");
            if(!cd::json::valid_text(fs::path(options.capture).filename().string(),255))
                return error("Invalid capture filename");
        }catch(const std::exception& e){return error(e.what());}
        const auto now=time(nullptr);struct tm utc{};char stamp[32]{};
        if(now==static_cast<time_t>(-1)||!gmtime_r(&now,&utc)||!strftime(stamp,sizeof(stamp),"%Y-%m-%dT%H:%M:%SZ",&utc))
            return error("UTC clock unavailable");
        utc_stamp=stamp;
    }
    if(!isatty(STDIN_FILENO))return error("Local interactive confirmation required");
    fputs("Read-only CU/1 test: confirm the selected physical ECU and stationary vehicle. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("CU/1 consent refused");
    struct Key {
        std::array<uint8_t,32> data{};
        ~Key(){OPENSSL_cleanse(data.data(),data.size());}
    } key;
    if(!read_key_file(options.credential,key.data.data()))return error("Private 32-byte CU/1 key required");
    try{
        cd::evidenceio::ReservedOutput output(options.output);
        struct sigaction action{},oldint{},oldterm{};
        action.sa_handler=cancel_handler;
        sigemptyset(&action.sa_mask);
        const bool interrupt=sigaction(SIGINT,&action,&oldint)==0;
        const bool terminate=interrupt&&sigaction(SIGTERM,&action,&oldterm)==0;
        cf1_usb_capture_result transport{};
        char failure[256]{};
        const int status=terminate?cd::cu1::capture(options.port,options.profile,key.data,
            options.capture,transport,failure,sizeof(failure)):-1;
        if(terminate)sigaction(SIGTERM,&oldterm,nullptr);
        if(interrupt)sigaction(SIGINT,&oldint,nullptr);
        OPENSSL_cleanse(key.data.data(),key.data.size());
        input raw{},again{};
        cd::cj1::Evidence evidence{};
        char digest[65]{};
        const bool available=transport.capture_file_created&&
            cd::evidenceio::read_snapshot(options.capture,cd::cj1::max_capture,raw,true);
        if(available){
            evidence=cd::cj1::inspect({raw.bytes.get(),raw.length});
            memcpy(digest,raw.digest,sizeof(digest));
        }else{
            evidence=cd::cj1::inspect({});
            sha256_hex(reinterpret_cast<const unsigned char*>(""),0,digest);
        }
        const bool stable=available&&cd::evidenceio::read_snapshot(options.capture,cd::cj1::max_capture,again,true)&&same_input(&raw,&again);
        const bool linked=stable&&raw.length==transport.raw_bytes_received&&strcmp(digest,transport.capture_sha256)==0;
        const bool scope=evidence.profile_verified&&evidence.profile==options.profile;
        const bool successful=terminate&&status==0&&linked&&scope&&transport.authenticated&&
            transport.client_proof_sent&&transport.terminal_received&&!transport.operator_cancelled&&evidence.integrity_verified;
        // Replayed terminal/observations are distinct from transport success.
        // Preserve them on a late local error rather than synthesizing a
        // truncated capture or pretending that an authenticated ECU exists.
        if(options.historical){
            const auto now=time(nullptr);struct tm utc{};char stamp[32]{};
            if(now!=static_cast<time_t>(-1)&&gmtime_r(&now,&utc)&&strftime(stamp,sizeof(stamp),"%Y-%m-%dT%H:%M:%SZ",&utc))
                utc_stamp=std::max(utc_stamp,std::string(stamp));
        }
        auto fields=options.historical?
            cd::cj1::export_historical(available?std::span<const std::uint8_t>(raw.bytes.get(),raw.length):std::span<const std::uint8_t>{},
                digest,options.vin,options.vehicle,options.ecu,options.connector,utc_stamp).report.object():
            cd::json::parse_report(cd::cj1::report(evidence,options.vin.value_or(""),digest,true,
                transport.authenticated,transport.client_proof_sent),cd::cj1::max_report).object();
        using V=cd::json::Value;
        const auto text=[](std::string value){return V{std::move(value)};};
        const auto number=[](std::uint64_t value){return V{cd::json::Integer{std::to_string(value)}};};
        fields["source"]=text("LIVE_USB_CU1");
        fields["device_credential_authenticated"]=V{transport.authenticated};
        fields["client_proof_sent"]=V{transport.client_proof_sent};
        if(options.historical)fields["raw_capture_name"]=text(std::filesystem::path(options.capture).filename().string());
        fields["capture_integrity_verified"]=V{successful};
        fields["cancelled"]=V{transport.operator_cancelled};
        fields["duration_ms"]=number(transport.host_elapsed_ms);
        fields["capture_file_created"]=V{transport.capture_file_created};
        fields["retained_bytes"]=number(transport.raw_bytes_received);
        fields["raw_capture_digest_available"]=V{available};
        fields["transport_capture_digest_matches"]=V{linked};
        if(!successful){
            fields["vin_match"]=text(options.vin?"UNVERIFIED":"NOT_REQUESTED");
            const char* cause=!terminate?"Cannot register cancellation handlers":
                status!=0?(*failure?failure:"CU/1 capture interrupted or refused"):
                !stable?"CJ/1 original missing or changed":!linked?"CJ/1 transport digest differs":
                !scope?"CJ/1 scope mismatch":transport.operator_cancelled?"CU/1 operator cancelled":
                !evidence.integrity_verified?evidence.error.c_str():"CU/1 terminal or credential proof unavailable";
            fields["error"]=text(cause);
        }
        const V result{std::move(fields)};
        const auto report=cd::network::history::encode_historical_json(result)+"\n";
        if(report.size()>cd::cj1::max_report)return error("CJ/1 report exceeds byte limit");
        const std::span<const std::uint8_t> bytes{reinterpret_cast<const std::uint8_t*>(report.data()),report.size()};
        if(!output.persist(bytes)||!output.preserved(bytes)||!output.finish())return error("CU/1 report persistence failed");
        if(options.historical){
            const auto& issue=result.at("error");
            printf("{\"capture_integrity_verified\":%s,\"steps\":%zu,\"error\":%s}\n",
                successful?"true":"false",evidence.steps.size(),
                issue.null()?"null":cd::json::quote(issue.string()).c_str());
        }
        return successful&&evidence.end==1&&(!options.vin||evidence.vin==*options.vin)?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int historical_cf1_inspection_cli(int argc,char** argv,bool prefix,bool verify){
    const char* capture=nullptr,*output=nullptr,*saved=nullptr,*vin=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing native freeze inspection option");
        const char* value=argv[i++];const char** slot=nullptr;
        if(key=="--capture")slot=&capture;
        else if(key=="--output")slot=&output;
        else if(key=="--report"&&verify)slot=&saved;
        else if(key=="--vin"&&prefix)slot=&vin;
        if(!slot||*slot)return error("Unknown or duplicate native freeze inspection option");
        *slot=value;
    }
    if(!capture||!output||(prefix&&(!vin||!cf1_valid_vin(vin)))||(verify&&!saved))
        return error("Explicit capture, output and independent VIN for prefix inspection required");
    try{
        constexpr std::size_t limit=64u*1024u*1024u;
        input raw{},again{},candidate{},candidate_again{};
        if(!load_regular(capture,CF1_MAX_BYTES,&raw))return error("Bounded original CF/1 required");
        const std::span<const uint8_t> bytes(raw.bytes.get(),raw.length);
        using V=cd::json::Value;
        V document;
        if(verify){
            if(!load_regular(saved,limit,&candidate)||!separate(&raw,&candidate))
                return error("Distinct original CF/1 and saved prefix report required");
            const auto parsed=cd::json::parse_report({reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length},limit);
            document=cd::cfhistory::verify_prefix(bytes,parsed,vin,raw.digest,candidate.digest);
        }else if(prefix)document=cd::cfhistory::decode_prefix(bytes,vin,raw.digest);
        else{
            auto fields=cd::cfhistory::decode(bytes).object();
            fields.emplace("capture_sha256",V{std::string(raw.digest)});
            document=V{std::move(fields)};
        }
        const auto report=cd::json::serialize(document,limit-1)+"\n";
        if(!load_regular(capture,CF1_MAX_BYTES,&again)||!same_input(&raw,&again)||
            (verify&&(!load_regular(saved,limit,&candidate_again)||!same_input(&candidate,&candidate_again))))
            return error("Native freeze inspection inputs changed");
        if(!atomic_create(output,report.data(),report.size()))return error("Native freeze inspection destination unavailable");
        // Preserve the Python offline command's concise stdout result.
        V::Object summary;
        if(prefix){
            for(const auto key:{"prefix_integrity_verified","complete_records","complete_observations",
                "interruption","capture_integrity_verified","execution_completed"})
                summary.emplace(key,document.at(key));
        }else{
            for(const auto key:{"capture_integrity_verified","observations_received","error"})
                summary.emplace(key,document.at(key));
        }
        const auto payload=cd::json::serialize(V{std::move(summary)})+"\n";
        if(fwrite(payload.data(),1,payload.size(),stdout)!=payload.size()||fflush(stdout)!=0)
            return error("Native freeze report persisted but summary stdout failed");
        if(prefix)return 0;
        const auto& terminal=document.at("summary");
        return document.at("capture_integrity_verified").boolean()&&!terminal.null()&&
            terminal.at("all_frames_stable").boolean()?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_historical_cf1_cli(int argc,char** argv){
    const char* capture=nullptr;const char* report=nullptr;const char* output=nullptr;
    std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing verify-native-freeze option value");
        const char* value=argv[i++];
        if(key=="--capture"&&!capture)capture=value;
        else if(key=="--report"&&!report)report=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else return error("Unexpected or duplicate verify-native-freeze option");
    }
    if(!capture||!report||!output)return error("verify-native-freeze requires capture, report and output");
    try{
        input raw{},stored{},again{},stored_again{};
        constexpr std::size_t max_report=64u*1024u*1024u;
        if(!load_regular(capture,CF1_MAX_BYTES,&raw)||!load_regular(report,max_report,&stored)||!separate(&raw,&stored))
            return error("Distinct bounded CF/1 and report inputs required");
        const auto saved=cd::json::parse_report({reinterpret_cast<const char*>(stored.bytes.get()),stored.length},max_report);
        const auto checked=cd::cfhistory::verify({raw.bytes.get(),raw.length},saved,raw.digest,stored.digest,vin);
        const auto proof=cd::network::history::encode_historical_json(checked.proof)+"\n";
        if(!load_regular(capture,CF1_MAX_BYTES,&again)||!same_input(&raw,&again)||
            !load_regular(report,max_report,&stored_again)||!same_input(&stored,&stored_again))
            return error("CF/1 input changed during historical verification");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Historical CF/1 proof destination unavailable");
        // Preserve the historical offline CLI contract: emit the same JSON
        // only after the exclusive evidence file has been published.
        if(fwrite(proof.data(),1,proof.size(),stdout)!=proof.size()||fflush(stdout)!=0)
            return error("Historical CF/1 proof persisted but stdout failed");
        return checked.verified?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int export_historical_cj1_cli(int argc,char** argv){
    const char *source=nullptr,*output=nullptr,*vehicle=nullptr,*ecu=nullptr,*connector=nullptr;
    std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))return error("Missing CJ/1 export option");
        const char* value=argv[i++];
        if(key=="--input"&&!source)source=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vehicle"&&!vehicle)vehicle=value;
        else if(key=="--ecu"&&!ecu)ecu=value;
        else if(key=="--connector"&&!connector)connector=value;
        else if(key=="--vin"&&!vin){
            // Preserve the historical capture CLI's case and surrounding
            // ASCII whitespace normalization, without accepting an invalid VIN.
            std::string_view normalized(value);
            constexpr std::string_view whitespace=" \t\r\n\v\f";
            const auto first=normalized.find_first_not_of(whitespace);
            if(first==std::string_view::npos)return error("Expected a valid VIN");
            normalized=normalized.substr(first,normalized.find_last_not_of(whitespace)-first+1);
            vin=std::string(normalized);
            for(char& c:*vin)if(c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
            if(!cf1_valid_vin(vin->c_str()))return error("Expected a valid VIN");
        }
        else return error("Unexpected or duplicate CJ/1 export option");
    }
    if(!source||!output||!vehicle||!ecu||!connector)return error("CJ/1 input, output and declared labels required");
    try{
        input raw{},again{};
        if(!load_regular(source,cd::cj1::max_capture,&raw))return error("Invalid bounded CJ/1 input");
        const auto now=time(nullptr);struct tm utc{};char stamp[32]{};
        if(now==static_cast<time_t>(-1)||!gmtime_r(&now,&utc)||!strftime(stamp,sizeof(stamp),"%Y-%m-%dT%H:%M:%SZ",&utc))
            return error("UTC clock unavailable");
        const auto exported=cd::cj1::export_historical({raw.bytes.get(),raw.length},raw.digest,vin,vehicle,ecu,connector,stamp);
        const auto json=cd::network::history::encode_historical_json(exported.report)+"\n";
        if(json.size()>cd::cj1::max_report)return error("Historical CJ/1 report exceeds byte limit");
        if(!load_regular(source,cd::cj1::max_capture,&again)||!same_input(&raw,&again))return error("CJ/1 source changed");
        if(!atomic_create(output,json.data(),json.size()))return error("New CJ/1 report destination unavailable");
        // Preserve the small machine-readable stdout summary of the old
        // standalone capture CLI. The full report remains in the new file.
        const auto& report=exported.report;
        const auto& issue=report.at("error");
        printf("{\"capture_integrity_verified\":%s,\"steps\":%zu,\"error\":%s}\n",
            report.at("capture_integrity_verified").boolean()?"true":"false",
            report.at("steps").array().size(),
            issue.null()?"null":cd::json::quote(issue.string()).c_str());
        return exported.complete?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_historical_cj1_cli(int argc,char** argv){
    const char* capture=nullptr;const char* report=nullptr;const char* output=nullptr;
    std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing verify-j1979-capture option value");
        const char* value=argv[i++];
        if(key=="--capture"&&!capture)capture=value;
        else if(key=="--report"&&!report)report=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else return error("Unexpected or duplicate verify-j1979-capture option");
    }
    if(!capture||!report||!output)return error("verify-j1979-capture requires capture, report and output");
    try{
        input raw{},stored{},again{},stored_again{};
        if(!cd::evidenceio::read_snapshot(capture,cd::cj1::max_capture,raw,true)||!load_regular(report,cd::cj1::max_report,&stored)||!separate(&raw,&stored))
            return error("Distinct bounded CJ/1 and report inputs required");
        const auto saved=cd::json::parse_report({reinterpret_cast<const char*>(stored.bytes.get()),stored.length},cd::cj1::max_report);
        const auto checked=cd::cj1::verify_historical({raw.bytes.get(),raw.length},saved,raw.digest,stored.digest,vin);
        const auto proof=cd::network::history::encode_historical_json(checked.proof)+"\n";
        if(!cd::evidenceio::read_snapshot(capture,cd::cj1::max_capture,again,true)||!same_input(&raw,&again)||
            !load_regular(report,cd::cj1::max_report,&stored_again)||!same_input(&stored,&stored_again))
            return error("CJ/1 input changed during historical verification");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Historical CJ/1 proof destination unavailable");
        // Preserve the retired Python offline CLI's machine-readable stdout.
        // Publish only after the independently recomputed proof is persisted.
        if(fputs(proof.c_str(),stdout)==EOF||fflush(stdout)==EOF)return error("CJ/1 proof console output failed");
        return checked.verified?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_cj1_cli(const char* capture_path,const char* report_path,const char* proof_path,const char* vin){
    input raw{},stored{},again{},stored_again{};
    try{
        if(!cf1_valid_vin(vin)||!load_regular(capture_path,cd::cj1::max_capture,&raw)||
           !load_regular(report_path,cd::cj1::max_report,&stored)||!separate(&raw,&stored))
            return error("CJ/1 verification requires independent VIN and distinct regular inputs");
        const auto evidence=cd::cj1::inspect({raw.bytes.get(),raw.length});
        if(!evidence.integrity_verified)return error("CJ/1 independent replay failed");
        const auto canonical=cd::cj1::report(evidence,vin,raw.digest);
        if(stored.length!=canonical.size()||memcmp(stored.bytes.get(),canonical.data(),canonical.size())||
           !load_regular(capture_path,cd::cj1::max_capture,&again)||!same_input(&raw,&again)||
           !load_regular(report_path,cd::cj1::max_report,&stored_again)||!same_input(&stored,&stored_again))
            return error("CJ/1 canonical report mismatch or input changed");
        const std::string proof=std::string("{\"schema\":\"camarodiag-j1979-campaign-verification-linux-v1\","
            "\"verification_scope\":\"CANONICAL_OFFLINE_CJ1\",\"consistent\":true,"
            "\"physical_vehicle_verified\":false,\"permits_programming\":false,\"capture_sha256\":\"")+
            raw.digest+"\",\"report_sha256\":\""+stored.digest+"\",\"vin_match\":\""+
            (evidence.vin.empty()?"UNVERIFIED":evidence.vin==vin?"MATCH":"MISMATCH")+"\"}\n";
        if(!atomic_create(proof_path,proof.data(),proof.size()))return error("CJ/1 proof path unavailable");
        return evidence.end==1&&evidence.vin==vin?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static volatile sig_atomic_t legacy_cancelled=0;
static void legacy_signal(int){legacy_cancelled=1;}
static bool legacy_discover_token(std::string_view token){
    // Historical Python CLI used source.lower() == "discover"; accept
    // mixed case without allowing whitespace, prefixes or other aliases.
    constexpr std::string_view expected="discover";
    if(token.size()!=expected.size())return false;
    for(std::size_t i=0;i<expected.size();++i){
        const char c=token[i];
        if((c>='A'&&c<='Z'?static_cast<char>(c-'A'+'a'):c)!=expected[i])return false;
    }
    return true;
}
struct LegacyOptions {
    const char* port{};
    const char* output{},*capture{};
    cd::legacy::Protocol protocol{};
    uint32_t baud{38400},budget{15000},source{};
    const char* vin{};bool source_set{};
    bool confirmed{},protocol_set{},baud_set{},budget_set{};
};
static bool parse_legacy(int argc,char** argv,LegacyOptions& o,bool scan){
    if(scan)o.budget=180000;
    for(int i=2;i<argc;++i){
        std::string_view flag=argv[i];
        if(flag=="--confirm-physical-channel"||flag=="--confirm-dedicated-adapter"){
            if(o.confirmed)return false;
            o.confirmed=true;continue;
        }
        if(i+1>=argc||argv[i+1][0]=='-')return false;
        const char* value=argv[++i];
        if(flag=="--port"){if(o.port)return false;o.port=value;}
        else if(flag=="--output"){if(o.output)return false;o.output=value;}
        else if(flag=="--capture"&&scan){if(o.capture)return false;o.capture=value;}
        else if(flag=="--protocol"){
            uint32_t n=0;if(o.protocol_set||!decimal_uint32(value,&n))return false;
            o.protocol=static_cast<cd::legacy::Protocol>(n);o.protocol_set=true;
        }else if(flag=="--source"){
            if(o.source_set)return false;
            if(scan){
                if(strlen(value)!=2||!hex_uint32(value,&o.source)||!cd::legacy::valid_source(o.source))return false;
            }else if(!legacy_discover_token(value))return false;
            o.source_set=true;
        }else if(flag=="--vin"&&scan){
            if(o.vin||!cf1_valid_vin(value))return false;
            o.vin=value;
        }else if(flag=="--baud"){
            if(o.baud_set||!decimal_uint32(value,&o.baud))return false;
            o.baud_set=true;
        }else if(flag=="--budget-ms"||flag=="--budget"){
            if(o.budget_set||(flag=="--budget"
                ?!cd::liveoptions::seconds_ms(value,o.budget)
                :!decimal_uint32(value,&o.budget)))return false;
            o.budget_set=true;
        }else return false;
    }
    // Reject unsupported baud rates at argument admission, before reserving
    // evidence or opening the serial adapter, as the Python reference did.
    return o.port&&o.output&&o.confirmed&&o.protocol_set&&cd::legacy::valid_protocol(o.protocol)
        &&cd::liveoptions::serial_baud(o.baud)&&o.budget>0&&o.budget<=600000u&&
        (!scan||(o.source_set?(!o.capture||(o.vin&&strcmp(o.capture,o.output))):(!o.vin&&!o.capture)));
}
static bool journal_matches(const std::string& path,cd::legacy::Protocol protocol,unsigned source,
    std::string_view vin,cd::legacy::Bytes raw){
    input original{},again{};
    if(!load_regular(path.c_str(),cd::legacy::journal_max_bytes,&original))return false;
    const auto evidence=cd::legacy::inspect_journal({original.bytes.get(),original.length},protocol,source,vin);
    return evidence.terminal&&evidence.capture.size()==raw.size()&&
        std::equal(evidence.capture.begin(),evidence.capture.end(),raw.begin())&&
        load_regular(path.c_str(),cd::legacy::journal_max_bytes,&again)&&same_input(&original,&again);
}
static int legacy_discovery_cli(int argc,char** argv,bool scan=false){
    LegacyOptions o;
    if(!parse_legacy(argc,argv,o,scan))return error("Legacy requires port, protocol 1..5, output and explicit confirmation; VIN and capture require a selected source");
    const bool anonymous=scan&&!o.source_set;
    const std::string_view invocation(argv[0]);
    const auto slash=invocation.find_last_of('/');
    const bool compatibility=invocation.substr(slash==invocation.npos?0:slash+1)=="camarodiagconnectors-j1979-legacy";
    if(!isatty(STDIN_FILENO))return error("Local interactive consent required");
    fputs(anonymous?"Confirm dedicated adapter and stationary vehicle, read-only anonymous scan. Type yes: ":
        scan?(o.vin?"Confirm selected legacy ECU, documented VIN and stationary vehicle. Type yes: ":
                    "Confirm selected legacy responder without declared VIN; observations are not physical identity proof. Type yes: "):
        "Confirm dedicated adapter and stationary vehicle, read-only PID00 discovery. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    const int fd=open(o.output,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
    if(fd<0)return error("Report destination unavailable");
    struct Output{int fd;~Output(){if(fd>=0)close(fd);}} output{fd};
    Output capture{o.capture?open(o.capture,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600):-1};
    if(o.capture&&capture.fd<0)return error("Scan capture destination unavailable");
    std::string started;
    if(compatibility){try{started=cd::evidenceio::utc_timestamp();}catch(const std::exception& e){return error(e.what());}}
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool interrupt{},terminate{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            interrupt=sigaction(SIGINT,&act,&oldint)==0;
            terminate=interrupt&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(terminate)sigaction(SIGTERM,&oldterm,nullptr);if(interrupt)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    cd::legacy::Discovery d{};d.protocol=o.protocol;
    cd::legacy::Scan s{};s.protocol=o.protocol;s.source=o.source;
    if(scan)s.budget_ms=o.budget;
    if(o.vin)s.expected_vin=o.vin;
    try{
        if(!signals.terminate)throw cd::legacy::TransportError("Signal handlers unavailable");
        const auto current=[](){return legacy_cancelled==0;};
        std::unique_ptr<cd::legacy::CaptureJournal> journal;
        if(scan&&!anonymous&&o.vin){
            const auto name=std::string(o.capture?o.capture:o.output)+".lj";
            journal=std::make_unique<cd::legacy::CaptureJournal>(name.c_str(),
                cd::legacy::ScanCapture{o.protocol,o.source,o.budget,o.vin,{}});
        }
        auto link=cd::legacy::serial_link(o.port,o.baud,current);
        cd::legacy::Elm elm(*link,o.protocol,!anonymous,current);
        elm.configure();
        if(anonymous)s=cd::legacy::scan_anonymous(elm,o.budget,cd::legacy::monotonic_ms,current);
        else if(scan){
            s=cd::legacy::scan_selected(elm,o.source,o.vin?o.vin:"",o.budget,cd::legacy::monotonic_ms,current,
                [&](const auto& row){if(journal)journal->append(row);});
            if(journal){
                journal->finish();
                const auto raw=cd::legacy::encode_scan_capture({s.protocol,s.source,s.budget_ms,s.expected_vin,s.trace});
                if(!journal_matches(std::string(o.capture?o.capture:o.output)+".lj",o.protocol,o.source,o.vin,raw))
                    throw std::runtime_error("Legacy scan journal differs from capture");
            }
        }
        else d=cd::legacy::discover(elm,o.budget,cd::legacy::monotonic_ms,current);
    }catch(const cd::legacy::Cancelled&){d.error="CANCELLED";s.error=d.error;}
    catch(const std::exception& e){d.error=e.what();s.error=d.error;s.completed=false;s.trace.clear();}
    try{
        if(scan&&o.capture&&!s.trace.empty()){
            const auto raw=cd::legacy::encode_scan_capture({s.protocol,s.source,s.budget_ms,s.expected_vin,s.trace});
            std::size_t offset=0;
            while(offset<raw.size()){
                const auto n=write(capture.fd,raw.data()+offset,raw.size()-offset);
                if(n<0&&errno==EINTR)continue;
                if(n<=0)return error("Scan capture write failed");
                offset+=static_cast<std::size_t>(n);
            }
            if(fsync(capture.fd))return error("Scan capture persistence failed");
            const int closed=close(capture.fd);capture.fd=-1;
            if(closed)return error("Scan capture close failed");
            input original{},again{};
            if(!load_regular(o.capture,cd::legacy::scan_max_capture,&original)||original.length!=raw.size()||
                memcmp(original.bytes.get(),raw.data(),raw.size())||
                !load_regular(o.capture,cd::legacy::scan_max_capture,&again)||!same_input(&original,&again))
                return error("Persisted scan capture changed");
            const auto replay=cd::legacy::inspect_scan_capture({original.bytes.get(),original.length},s.protocol,s.source,s.expected_vin);
            if(cd::legacy::scan_report(s)!=cd::legacy::scan_report(replay))return error("Scan result differs from independent replay");
        }
        auto report=scan?cd::legacy::scan_report(s):cd::legacy::discovery_report(d);
        std::string summary;bool compat_complete=true;
        if(compatibility){
            try{
                using V=cd::json::Value;
                auto fields=cd::json::parse_report(report,64u*1024u*1024u).object();
                const auto number=[](std::uint64_t n){return V{cd::json::Integer{std::to_string(n)}};};
                fields["native_migration"]=V{true};
                fields["historical_recipe_executed"]=V{false};
                fields["port"]=V{std::string(o.port)};
                fields["baud"]=number(o.baud);
                fields["started_at_utc"]=V{started};
                fields["finished_at_utc"]=V{cd::evidenceio::utc_timestamp()};
                fields["transport"]=V{std::string(anonymous?"ELM_SERIAL_LEGACY":"ELM_SERIAL_LEGACY_HEADERED")};
                if(!scan){
                    fields["expected_protocol"]=number(static_cast<unsigned>(o.protocol));
                    fields["observed_protocol"]=d.probed&&cd::legacy::fixed_protocol(d.probe)==o.protocol?
                        number(static_cast<unsigned>(o.protocol)):V{};
                    fields["scope"]=V{std::string("FUNCTIONAL_DISCOVERY")};
                    fields["completed"]=V{d.complete};
                    fields["stop_reason"]=d.error.empty()?V{}:V{d.error};
                    fields["cancelled"]=V{d.error=="CANCELLED"};
                    fields["declared_vin"]=V{};
                    fields["observed_vin"]=V{};
                    fields["selected_response_source"]=V{};
                    fields["whole_vehicle_coverage_verified"]=V{false};
                    V::Array steps;
                    if(d.queried){
                        // The actual query was attempted. Keep its raw reply
                        // and all frame observations; no fabricated duration.
                        const auto status=d.complete?"PASSED":
                            (d.error=="NO_RESPONSE"||d.error=="NO_UNAMBIGUOUS_POSITIVE_SOURCE"||
                             d.error=="CANCELLED"||d.error=="TRANSPORT_OR_BUDGET")?"NOT_TESTED":"FAILED";
                        steps.push_back(V{V::Object{{"request_hex",V{std::string("0100")}},
                            {"raw_response",d.response.empty()?V{}:V{d.response}},
                            {"frames",fields.at("observations")},{"status",V{std::string(status)}},
                            {"detail",fields.at("stop_reason")},{"duration_ms",V{}}}});
                    }
                    fields["steps"]=V{std::move(steps)};
                    fields["not_executed"]=V{V::Array{V{std::string("MODE_04_CLEAR")},V{std::string("MODE_08_CONTROL")}}};
                }
                summary=cd::json::serialize(V{V::Object{
                    {"completed",fields.at("completed")},{"stop_reason",fields.at("stop_reason")},
                    {"observed_protocol",fields.at("observed_protocol")},{"steps",number(fields.at("steps").array().size())}}})+"\n";
                report=cd::json::serialize(V{std::move(fields)},64u*1024u*1024u)+"\n";
            }catch(const std::exception& e){
                // Preserve the existing native evidence if a historical
                // projection cannot be produced. Never return success.
                fprintf(stderr,"Legacy historical export incomplete: %s\n",e.what());
                compat_complete=false;
            }
        }
        size_t written=0;
        while(written<report.size()){
            const auto n=write(output.fd,report.data()+written,report.size()-written);
            if(n<0&&errno==EINTR)continue;
            if(n<=0)return error("Discovery report write failed");
            written+=static_cast<size_t>(n);
        }
        if(fsync(output.fd))return error("Discovery report sync failed");
        const int result=close(output.fd);output.fd=-1;
        if(result)return error("Discovery report close failed");
        if(compatibility&&compat_complete&&
            (fputs(summary.c_str(),stdout)==EOF||fflush(stdout)==EOF))return error("Legacy summary output failed");
        return compat_complete&&(scan?s.completed:d.complete)?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int replay_legacy_discovery(const char* protocol,const char* response,const char* probe,const char* output){
    uint32_t n=0;
    if(!decimal_uint32(protocol,&n)||!cd::legacy::valid_protocol(static_cast<cd::legacy::Protocol>(n)))
        return error("Explicit legacy protocol 1..5 required");
    input r{},p{},r_again{},p_again{};
    try{
        if(!load_regular(response,32768,&r)||!load_regular(probe,4096,&p)||!separate(&r,&p))
            return error("Distinct raw response and ATDPN evidence files required");
        const auto d=cd::legacy::replay_discovery(static_cast<cd::legacy::Protocol>(n),
            {reinterpret_cast<const char*>(r.bytes.get()),r.length},{reinterpret_cast<const char*>(p.bytes.get()),p.length});
        auto report=cd::legacy::discovery_report(d);
        report.resize(report.size()-2);
        report+=std::string(",\"source\":\"OFFLINE_REPLAY\",\"raw_response_sha256\":\"")+r.digest+
            "\",\"raw_probe_sha256\":\""+p.digest+"\"}\n";
        if(!load_regular(response,32768,&r_again)||!same_input(&r,&r_again)||
            !load_regular(probe,4096,&p_again)||!same_input(&p,&p_again))return error("Raw evidence changed");
        if(!atomic_create(output,report.data(),report.size()))return error("Replay report destination unavailable");
        return d.complete?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static std::string network_utc_label();
struct Cu45Options{
    cd::cm1::Scope scope{};
    const char* port{},*key{},*journal{},*report{};
    bool operation{},tx{},rx{},budget{},extended{},confirmed{},warning{},historical{},french{};
};
static bool parse_cu45(int argc,char** argv,Cu45Options& o,cd::cu45::Mode mode){
    o.historical=std::string_view(argv[1])=="maintenance-journal";
    if(o.historical)o.scope.budget=60000;
    for(int i=o.historical?3:2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--fr"&&o.historical){if(o.french)return false;o.french=true;continue;}
        if(flag=="--extended"){
            if(o.extended)return false;
            o.extended=true;o.scope.extended=true;continue;
        }
        if(flag=="--confirm-physical-channel"){
            if(o.confirmed||o.historical)return false;
            o.confirmed=true;continue;
        }
        if(flag=="--acknowledge-maintenance-warning"){
            if(o.warning||o.historical||mode!=cd::cu45::Mode::maintenance)return false;
            o.warning=true;continue;
        }
        if(i+1>=argc||argv[i+1][0]=='-')return false;
        const char* value=argv[++i];
        if(!*value)return false;
        if(flag=="--operation"){
            if(o.operation)return false;
            o.operation=true;
            if(!strcmp(value,"clear"))o.scope.operation=1;
            else if(!strcmp(value,"evap"))o.scope.operation=2;
            else return false;
        }else if(flag=="--tx"){
            if(o.tx||!hex_uint32(value,&o.scope.tx))return false;
            o.tx=true;
        }else if(flag=="--rx"){
            if(o.rx||!hex_uint32(value,&o.scope.rx))return false;
            o.rx=true;
        }else if(flag=="--budget-ms"){
            if(o.budget||!decimal_uint32(value,&o.scope.budget))return false;
            o.budget=true;
        }else if(flag=="--vin"){
            if(!o.scope.vin.empty())return false;
            o.scope.vin=value;
        }else{
            const char** slot=nullptr;
            if(flag=="--port")slot=&o.port;
            else if(flag=="--key-file")slot=&o.key;
            else if(flag=="--journal")slot=&o.journal;
            else if(flag=="--output")slot=&o.report;
            if(!slot||*slot)return false;
            *slot=value;
        }
    }
    return o.operation&&o.tx&&o.rx&&(o.historical||(o.budget&&o.confirmed))&&o.port&&o.key&&o.journal&&o.report&&
        (o.historical||mode!=cd::cu45::Mode::maintenance||o.warning)&&cd::cu45::valid_scope(o.scope)&&
        strcmp(o.key,o.journal)&&strcmp(o.key,o.report)&&strcmp(o.journal,o.report);
}
static int capture_cu45(int argc,char** argv,cd::cu45::Mode mode){
    Cu45Options o;
    if(!parse_cu45(argc,argv,o,mode))return error("Explicit primary ECM scope, journal, key, report, budget and confirmation required");
    if(!isatty(STDIN_FILENO))return error("Interactive local approval required");
    struct Key{
        std::array<uint8_t,32> data{};
        ~Key(){OPENSSL_cleanse(data.data(),data.size());}
    } key;
    cd::evidenceio::DigestSnapshot initial{},after{};
    if(o.historical){
        try{
            namespace fs=std::filesystem;
            const auto journal=fs::weakly_canonical(o.journal),report=fs::weakly_canonical(o.report),credential=fs::weakly_canonical(o.key);
            const auto pending=fs::weakly_canonical(std::string(o.report)+".pending.json");
            if(journal==report||journal==credential||report==credential||
                (mode==cd::cu45::Mode::maintenance&&(pending==journal||pending==credential||pending==report)))
                return error("Distinct evidence and credential paths required");
            for(const auto* path:{o.journal,o.report})if(fs::symlink_status(path).type()!=fs::file_type::not_found)
                return error("New journal and report paths required");
            if(mode==cd::cu45::Mode::maintenance&&fs::symlink_status(std::string(o.report)+".pending.json").type()!=fs::file_type::not_found)
                return error("Pending maintenance marker already exists");
            if(!cd::json::valid_text(o.port,1024)||!cd::json::valid_text(fs::path(o.journal).filename().string(),255))
                return error("Invalid connector or journal label");
        }catch(const std::exception& e){return error(e.what());}
        if(!cd::evidenceio::digest_snapshot(o.key,32,initial)||initial.length!=32||!read_key_file(o.key,key.data.data()))
            return error("Private 32-byte device credential required");
        const auto answer=[](const char* expected){
            char line[128]{};
            if(!fgets(line,sizeof(line),stdin))return false;
            std::string_view value(line);
            if(value.empty()||value.back()!='\n')return false;
            const auto first=value.find_first_not_of(" \t\r\n");
            if(first==value.npos)return false;
            return value.substr(first,value.find_last_not_of(" \t\r\n")-first+1)==expected;
        };
        if(mode==cd::cu45::Mode::maintenance){
            if(o.scope.operation==1)
                fputs(o.french?"Effacement des données de diagnostic et des états de préparation. Ce n'est pas une réparation. ":
                    "Clearing diagnostic data and readiness states is not a repair. ",stderr);
            else fputs(o.french?"Préparation EVAP uniquement, pas un test de fuite. ":"EVAP preparation only, not a leak test. ",stderr);
            fputs(o.french?"Véhicule immobilisé, moteur arrêté, local ventilé, carte qualifiée et autorisation locale indépendante. OK : ":
                "Stationary vehicle, engine stopped, ventilated area, qualified board and independent local approval. Type OK: ",stderr);
            fflush(stderr);
            if(!answer("OK"))return error("Cancelled before USB transmission");
            fprintf(stderr,"%s %X/%X %s: %s",o.scope.vin.c_str(),o.scope.tx,o.scope.rx,o.scope.operation==1?"clear":"evap",
                o.french?"OUI/NON : ":"YES/NO: ");
        }else fprintf(stderr,o.french?"Exporter le journal existant de %s, sans commande de maintenance ? OUI/NON : ":
            "Export existing journal for %s without a maintenance command? YES/NO: ",o.scope.vin.c_str());
        fflush(stderr);
        if(!answer(o.french?"OUI":"YES"))return error("Cancelled before USB transmission");
        char digest[65]{};
        if(!cd::evidenceio::digest_snapshot(o.key,32,after)||!cd::evidenceio::same_digest_snapshot(initial,after)||
            !cd::evidenceio::sha256(key.data,digest)||strcmp(digest,after.digest))
            return error("Credential changed after confirmation");
    }else{
        if(mode==cd::cu45::Mode::maintenance){
            fputs("WARNING: clearing emissions DTCs can erase diagnostic and readiness data; EVAP is an active test. "
                  "Use only the stationary, authorized vehicle, with manufacturer safety conditions verified. "
                  "No automatic retry. Type AUTHORIZE MAINTENANCE: ",stderr);
        }else fputs("Read-only recovery of an existing journal, no maintenance command. Type READ ARCHIVE: ",stderr);
        char answer[64]{};
        const char* expected=mode==cd::cu45::Mode::maintenance?"AUTHORIZE MAINTENANCE\n":"READ ARCHIVE\n";
        if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,expected))return error("Explicit approval refused");
        if(!read_key_file(o.key,key.data.data()))return error("Private 32-byte device credential required");
    }
    // Reserve the report and a durable host intent before opening USB.
    // The intent survives interruption and is never silently cleared.
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    try{
        const auto started=network_utc_label();
        if(o.historical&&started.empty())return error("Cannot establish maintenance start time");
        cd::liveexport::Destination out(o.report);
        const std::string pending_path=std::string(o.report)+".pending.json";
        const bool maintenance=mode==cd::cu45::Mode::maintenance;
        std::unique_ptr<cd::liveexport::Destination> pending;
        std::string intent;
        if(maintenance){
            if(pending_path==o.journal||pending_path==o.key)return error("Pending marker must be distinct from journal and key");
            intent=cd::cu45::pending_report(o.scope,std::filesystem::path(o.journal).filename().string());
            pending=std::make_unique<cd::liveexport::Destination>(pending_path.c_str());
            pending->persist(intent);
        }
        const auto current=[&]{
            if(legacy_cancelled)return false;
            try{
                out.check_empty();
                if(pending)pending->check_preserved(intent);
                return true;
            }catch(const std::exception&){return false;}
        };
        cd::cu45::Result r{};r.scope=o.scope;r.mode=mode;
        if(signals.term)r=cd::cu45::capture_serial(mode,o.scope,key.data,o.port,o.journal,true,current);
        else r.error="SIGNAL_HANDLERS_UNAVAILABLE";
        OPENSSL_cleanse(key.data.data(),key.data.size());
        input first{},second{};
        std::string digest;
        if(r.file_created&&!r.journal.empty()){
            const bool stable=load_regular(o.journal,cd::cm1::max_journal,&first)&&
                first.length==r.journal.size()&&!memcmp(first.bytes.get(),r.journal.data(),first.length)&&
                load_regular(o.journal,cd::cm1::max_journal,&second)&&same_input(&first,&second);
            if(stable)digest=first.digest;
            else{
                r.inspection.reset();
                if(r.error.empty())r.error="PERSISTED_JOURNAL_MISSING_OR_CHANGED";
            }
        }else if(r.verified()){
            r.inspection.reset();r.error="NO_PERSISTED_JOURNAL";
        }
        if(legacy_cancelled){
            r.cancelled=true;r.inspection.reset();
            if(r.error.empty())r.error="CONTEXT_REVOKED";
        }
        const auto finished=std::max(started,network_utc_label());
        const auto report=o.historical?cd::cu45::historical_report(r,digest,o.port,
            std::filesystem::path(o.journal).filename().string(),started,finished):cd::cu45::report(r,digest);
        if(pending)pending->check_preserved(intent);
        out.persist(report);
        if(o.historical){
            const auto summary=cd::cu45::historical_summary(r);
            if(puts(summary.c_str())==EOF||fflush(stdout)!=0)return error("CM/1 summary output failed");
            const bool torn=mode==cd::cu45::Mode::archive&&r.inspection&&r.inspection->prefix;
            return !r.verified()||torn?2:r.recovery_required()?7:0;
        }
        if(!r.verified()||r.recovery_required())return 2;
        if(mode==cd::cu45::Mode::maintenance){
            const auto terminal=r.inspection->terminal;
            return terminal&&(terminal->outcome==5||terminal->outcome==6)&&terminal->reason==0?0:2;
        }
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}

struct LegacyFreezeOptions{
    cd::legacy::Protocol protocol{};
    unsigned source{};
    uint32_t baud{38400};
    cd::legacy::FreezePlan plan;
    const char* port{},*capture{},*output{},*historical{};
    bool protocol_set{},source_set{},baud_set{},budget_set{},approved{};
    bool compatibility{},dedicated{},functional{};
};
static bool parse_legacy_freeze(int argc,char** argv,LegacyFreezeOptions& o){
    o.compatibility=std::string_view(argv[1])=="record-legacy-freeze";
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(o.compatibility&&(flag=="--confirm-dedicated-adapter"||flag=="--confirm-functional-scope")){
            auto& seen=flag=="--confirm-dedicated-adapter"?o.dedicated:o.functional;
            if(seen)return false;
            seen=true;continue;
        }
        if(flag=="--confirm-physical-channel"){
            if(o.compatibility)return false;
            if(o.approved)return false;
            o.approved=true;continue;
        }
        if(i+1>=argc||argv[i+1][0]=='-')return false;
        const char* value=argv[++i];
        if(!*value)return false;
        if(flag=="--protocol"){
            uint32_t n=0;
            if(o.protocol_set||!decimal_uint32(value,&n))return false;
            o.protocol=static_cast<cd::legacy::Protocol>(n);o.protocol_set=true;
        }else if(flag=="--source"){
            uint32_t n=0;
            if(o.source_set||strlen(value)!=2||!hex_uint32(value,&n)||!cd::legacy::valid_source(n))return false;
            o.source=n;o.source_set=true;
        }else if(flag=="--baud"){
            if(o.baud_set||!decimal_uint32(value,&o.baud)||!cd::liveoptions::serial_baud(o.baud))return false;
            o.baud_set=true;
        }else if(flag=="--budget-ms"){
            uint32_t n=0;
            if(o.budget_set||!decimal_uint32(value,&n))return false;
            o.plan.budget_ms=n;o.budget_set=true;
        }else if(flag=="--vin"){
            if(!o.plan.vin.empty())return false;
            o.plan.vin=value;
        }else if(flag=="--frame"||flag=="--pid"){
            uint32_t n=0;
            if(!cd::liveoptions::hex_digits(value,2,2)||!hex_uint32(value,&n)||n>255)return false;
            auto& list=flag=="--frame"?o.plan.frames:o.plan.pids;
            if(list.size()>=(flag=="--frame"?8u:64u))return false;
            list.push_back(static_cast<uint8_t>(n));
        }else{
            const char** slot=nullptr;
            if(flag=="--port")slot=&o.port;
            else if(flag=="--capture")slot=&o.capture;
            else if(flag=="--output")slot=&o.output;
            else if(flag=="--historical-output")slot=&o.historical;
            if(!slot||*slot)return false;
            *slot=value;
        }
    }
    // Keep the explicit cross-platform compatibility alias on v1.
    // Native acquisition and its optional historical export use v2.
    o.plan.strict_frozen_widths=!o.compatibility;
    return (o.compatibility?(o.dedicated&&o.functional):o.approved)&&o.protocol_set&&o.source_set&&o.port&&
        strlen(o.port)<=1024&&std::string_view(o.port).find_first_not_of(" \t\r\n")!=std::string_view::npos&&
        (o.capture||o.compatibility)&&o.output&&(!o.capture||strcmp(o.capture,o.output))&&
        (!o.historical||(strcmp(o.historical,o.output)&&(!o.capture||strcmp(o.historical,o.capture))))&&
        cd::legacy::valid_protocol(o.protocol)&&o.plan.valid();
}
static bool write_owned_file(int& fd,const void* bytes,std::size_t size){
    const auto* data=static_cast<const unsigned char*>(bytes);
    while(size){
        const auto n=write(fd,data,size);
        if(n<0&&errno==EINTR)continue;
        if(n<=0)return false;
        data+=n;size-=static_cast<std::size_t>(n);
    }
    const bool synced=fsync(fd)==0;
    const bool closed=close(fd)==0;
    fd=-1;return synced&&closed;
}
static std::string network_utc_label();
static int legacy_freeze_cli(int argc,char** argv){
    LegacyFreezeOptions o;
    if(!parse_legacy_freeze(argc,argv,o))return error("Explicit selected legacy ECU, VIN, frames, capture and report required");
    std::string automatic_capture,automatic_native;
    if(o.compatibility){
        if(!o.capture){automatic_capture=std::string(o.output)+".lfr";o.capture=automatic_capture.c_str();}
        if(!o.historical){o.historical=o.output;automatic_native=std::string(o.output)+".native.json";o.output=automatic_native.c_str();}
    }
    const auto journal_path=std::string(o.capture)+".lj";
    const std::array<const char*,4> paths{o.capture,o.output,o.historical,journal_path.c_str()};
    for(std::size_t i=0;i<paths.size();++i)for(std::size_t j=i+1;j<paths.size();++j)
        if(paths[i]&&paths[j]&&!strcmp(paths[i],paths[j]))return error("Freeze capture and report destinations must differ");
    if(!isatty(STDIN_FILENO))return error("Interactive confirmation required");
    fputs("Legacy freeze: functional reads only, selected checksum-verified response source, stationary vehicle. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    std::unique_ptr<cd::liveexport::Destination> capture,output,historical;
    try{
        capture=std::make_unique<cd::liveexport::Destination>(o.capture);
        output=std::make_unique<cd::liveexport::Destination>(o.output);
        historical=std::make_unique<cd::liveexport::Destination>(o.historical);
    }catch(const std::exception& e){return error(e.what());}
    cd::network::history::FreezeHostMetadata host{o.port,"native-cxx20",network_utc_label(),{},{}};
    if(historical->requested()&&host.started_at_utc.empty())return error("UTC clock unavailable");
    const auto publish_summary=[&](const cd::json::Value& application){
        if(!o.compatibility)return true;
        using V=cd::json::Value;
        const auto& body=application.at("result");
        const auto summary=cd::json::serialize(V{V::Object{
            {"execution_completed",application.at("execution_completed")},
            {"frames",body.at("frames")},{"stop_reason",body.at("stop_reason")}
        }})+"\n";
        return fwrite(summary.data(),1,summary.size(),stdout)==summary.size()&&fflush(stdout)==0;
    };
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    bool journal_created=false,acquisition_entered=false,recipe_returned=false,journal_finalized=false;
    bool local_link_closed=false;
    try{
        if(!signals.term)return error("Cancellation handlers unavailable");
        const auto current=[](){return legacy_cancelled==0;};
        cd::legacy::CaptureJournal journal(journal_path.c_str(),cd::legacy::FreezeCapture{o.protocol,o.source,o.plan,{}});
        journal_created=true;
        cd::legacy::FreezeResult result;
        {
            auto link=cd::legacy::serial_link(o.port,o.baud,current);
            cd::legacy::Elm elm(*link,o.protocol,true,current);
            elm.configure();
            acquisition_entered=true;
            result=cd::legacy::acquire_freeze(elm,o.source,o.plan,cd::legacy::monotonic_ms,current,[&](const auto& row){journal.append(row);});
            recipe_returned=true;
            local_link_closed=link->finish();
        }
        host.finished_at_utc=network_utc_label();
        journal.finish();
        journal_finalized=true;
        const auto raw=cd::legacy::encode_freeze_capture({o.protocol,o.source,o.plan,result.trace});
        if(!journal_matches(journal_path,o.protocol,o.source,o.plan.vin,raw))return error("Legacy journal differs from capture");
        const auto raw_view=std::string_view(reinterpret_cast<const char*>(raw.data()),raw.size());
        capture->persist(raw_view);
        input original{},again{};
        if(!load_regular(o.capture,cd::legacy::freeze_max_capture,&original)||original.length!=raw.size()||
           memcmp(original.bytes.get(),raw.data(),raw.size())||
           !load_regular(o.capture,cd::legacy::freeze_max_capture,&again)||!same_input(&original,&again))
            return error("Persisted legacy freeze capture changed");
        const auto replay=cd::legacy::inspect_freeze_capture({original.bytes.get(),original.length},o.protocol,o.source,o.plan.vin);
        const auto report=cd::legacy::freeze_report(replay);
        if(report!=cd::legacy::freeze_report(result))return error("Freeze result differs from independent raw replay");
        output->persist(report);capture->check_preserved(raw_view);
        if(historical->requested()){
            if(legacy_cancelled)host.transport_problem="CANCELLED";
            else if(!local_link_closed)host.transport_problem="TRANSPORT_ERROR";
            const auto application=cd::legacy::history::historical_legacy_freeze(raw,o.protocol,o.source,o.plan.vin,o.baud,host);
            const auto json=cd::json::serialize(application,64u*1024u*1024u-1)+"\n";
            if(!journal_matches(journal_path,o.protocol,o.source,o.plan.vin,raw))return error("Legacy freeze journal changed");
            capture->check_preserved(raw_view);output->check_preserved(report);
            historical->persist(json);
            capture->check_preserved(raw_view);output->check_preserved(report);
            if(!journal_matches(journal_path,o.protocol,o.source,o.plan.vin,raw))return error("Legacy freeze journal changed");
            if(!publish_summary(application))return error("Freeze report persisted but summary stdout failed");
        }
        return replay.completed&&replay.all_frames_stable&&local_link_closed&&!legacy_cancelled?0:2;
    }catch(const std::exception& e){
        if(historical->requested()&&journal_created&&!acquisition_entered){
            try{
                host.finished_at_utc=network_utc_label();
                host.transport_problem=legacy_cancelled?"CANCELLED":"TRANSPORT_ERROR";
                const auto application=cd::legacy::history::historical_legacy_freeze_startup_failure(
                    o.plan,o.protocol,o.source,o.baud,host,legacy_cancelled!=0);
                historical->persist(cd::json::serialize(application,64u*1024u*1024u-1)+"\n");
                if(!publish_summary(application))return error("Freeze startup summary stdout failed");
            }catch(const std::exception& failed){return error(failed.what());}
        }else if(historical->requested()&&recipe_returned&&!journal_finalized){
            // The journal object has closed its descriptor during unwinding.
            // Retain a historical failure only if a fresh independent replay
            // of the intact journal consumes every recorded observation.
            // Do not publish a synthesized sealed LFR or a native success.
            try{
                input original{},again{};
                if(!load_regular(journal_path.c_str(),cd::legacy::journal_max_bytes,&original))
                    return error("Original legacy freeze journal unavailable after finalization failure");
                const auto inspected=cd::legacy::inspect_journal(
                    {original.bytes.get(),original.length},o.protocol,o.source,o.plan.vin);
                if(inspected.kind!=cd::legacy::JournalKind::freeze||inspected.torn_bytes||
                    !inspected.observations||(!inspected.terminal&&(!inspected.prefix_progress||
                        !inspected.prefix_progress->recipe_ended||inspected.prefix_progress->next_command)))
                    return error("Incomplete legacy journal retained; historical result unavailable");
                host.finished_at_utc=network_utc_label();
                host.transport_problem=legacy_cancelled?"CANCELLED":"TRANSPORT_ERROR";
                const auto application=cd::legacy::history::historical_legacy_freeze(
                    inspected.capture,o.protocol,o.source,o.plan.vin,o.baud,host);
                if(!load_regular(journal_path.c_str(),cd::legacy::journal_max_bytes,&again)||!same_input(&original,&again))
                    return error("Legacy freeze journal changed during failure replay");
                historical->persist(cd::json::serialize(application,64u*1024u*1024u-1)+"\n");
                if(!load_regular(journal_path.c_str(),cd::legacy::journal_max_bytes,&again)||!same_input(&original,&again))
                    return error("Legacy freeze journal changed after historical failure report");
                if(!publish_summary(application))return error("Freeze failure summary stdout failed");
            }catch(const std::exception& failed){return error(failed.what());}
        }
        return error(e.what());
    }
}
static int legacy_freeze_replay(const char* protocol,const char* source,const char* vin,
    const char* capture_path,const char* report_path,const char* proof_path){
    uint32_t p=0,n=0;
    if(!decimal_uint32(protocol,&p)||!cd::legacy::valid_protocol(static_cast<cd::legacy::Protocol>(p))||
        strlen(source)!=2||!hex_uint32(source,&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(vin))
        return error("Independent protocol, selected source and VIN required");
    input original{},again{},stored{},stored_again{};
    try{
        if(!load_regular(capture_path,cd::legacy::freeze_max_capture,&original))
            return error("Invalid bounded LFR/1 or LFR/2 capture");
        const auto replay=cd::legacy::inspect_freeze_capture({original.bytes.get(),original.length},
            static_cast<cd::legacy::Protocol>(p),n,vin);
        const auto canonical=cd::legacy::freeze_report(replay);
        if(proof_path){
            if(!load_regular(report_path,cd::legacy::freeze_max_capture*6,&stored)||!separate(&original,&stored)||
                stored.length!=canonical.size()||memcmp(stored.bytes.get(),canonical.data(),canonical.size())||
                !load_regular(report_path,cd::legacy::freeze_max_capture*6,&stored_again)||!same_input(&stored,&stored_again))
                return error("Legacy freeze report differs from independent replay");
        }
        if(!load_regular(capture_path,cd::legacy::freeze_max_capture,&again)||!same_input(&original,&again))
            return error("Legacy freeze capture changed during replay");
        if(proof_path){
            const auto proof=std::string("{\"schema\":\"camarodiag-j1979-legacy-freeze-verification-linux-v1\","
                "\"consistent\":true,\"physical_vehicle_verified\":false,\"capture_sha256\":\"")+original.digest+
                "\",\"report_sha256\":\""+stored.digest+"\",\"completed\":"+(replay.completed?"true":"false")+
                ",\"all_frames_stable\":"+(replay.all_frames_stable?"true":"false")+
                ",\"permits_programming\":false}\n";
            if(!atomic_create(proof_path,proof.data(),proof.size()))return error("Legacy freeze proof destination unavailable");
        }else if(!atomic_create(report_path,canonical.data(),canonical.size()))return error("Legacy freeze report destination unavailable");
        return replay.completed&&replay.all_frames_stable?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static bool sync_parent(const char* path);
struct LegacyLiveOptions{
    cd::legacy::Protocol protocol{};
    unsigned source{};
    uint32_t baud{38400};
    cd::legacy::LivePlan plan;
    const char* port{},*capture{},*output{},*csv{},*historical{};
    bool protocol_set{},source_set{},baud_set{},budget_set{},approved{},cycles_set{},interval_set{},quiet{};
    bool compatibility{},dedicated{},functional{};
};
static bool parse_legacy_live(int argc,char** argv,LegacyLiveOptions& o){
    o.compatibility=std::string_view(argv[1])=="record-legacy-live";
    o.plan.selected_inventory_only=o.compatibility;
    bool selected_flag=false;
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--quiet"){
            if(o.quiet)return false;
            o.quiet=true;continue;
        }
        if(flag=="--selected-inventory-only"){
            if(selected_flag)return false;
            selected_flag=true;o.plan.selected_inventory_only=true;continue;
        }
        if(flag=="--raw-only"){
            if(o.plan.raw_only)return false;
            o.plan.raw_only=true;continue;
        }
        if(o.compatibility&&(flag=="--confirm-dedicated-adapter"||flag=="--confirm-functional-scope")){
            auto& seen=flag=="--confirm-dedicated-adapter"?o.dedicated:o.functional;
            if(seen)return false;
            seen=true;continue;
        }
        if(flag=="--confirm-physical-channel"){
            if(o.compatibility)return false;
            if(o.approved)return false;
            o.approved=true;continue;
        }
        if(i+1>=argc||argv[i+1][0]=='-')return false;
        const char* value=argv[++i];
        if(!*value)return false;
        if(flag=="--protocol"){
            uint32_t n=0;
            if(o.protocol_set||!decimal_uint32(value,&n))return false;
            o.protocol=static_cast<cd::legacy::Protocol>(n);o.protocol_set=true;
        }else if(flag=="--source"){
            uint32_t n=0;
            if(o.source_set||strlen(value)!=2||!hex_uint32(value,&n)||!cd::legacy::valid_source(n))return false;
            o.source=n;o.source_set=true;
        }else if(flag=="--baud"){
            if(o.baud_set||!decimal_uint32(value,&o.baud)||!cd::liveoptions::serial_baud(o.baud))return false;
            o.baud_set=true;
        }else if(flag=="--budget-ms"||flag=="--budget"){
            uint32_t n=0;
            if(o.budget_set||(flag=="--budget"?!cd::liveoptions::seconds_ms(value,n):!decimal_uint32(value,&n)))return false;
            o.plan.budget_ms=n;o.budget_set=true;
        }else if(flag=="--vin"){
            if(!o.plan.vin.empty())return false;
            o.plan.vin=value;
        }else if(flag=="--cycles"||flag=="--interval-ms"||flag=="--interval"){
            auto& seen=flag=="--cycles"?o.cycles_set:o.interval_set;
            uint32_t n=0;if(seen||(flag=="--interval"?!cd::liveoptions::seconds_ms(value,n):!decimal_uint32(value,&n)))return false;
            seen=true;if(flag=="--cycles")o.plan.cycles=n;else o.plan.interval_ms=n;
        }else if(flag=="--pid"){
            uint32_t n=0;
            if(strlen(value)!=2||!hex_uint32(value,&n)||n>255)return false;
            auto& list=o.plan.pids;
            if(list.size()>=32)return false;
            list.push_back(static_cast<uint8_t>(n));
        }else{
            const char** slot=nullptr;
            if(flag=="--port")slot=&o.port;
            else if(flag=="--capture")slot=&o.capture;
            else if(flag=="--output")slot=&o.output;
            else if(flag=="--csv")slot=&o.csv;
            else if(flag=="--historical-output")slot=&o.historical;
            if(!slot||*slot)return false;
            *slot=value;
        }
    }
    return (o.compatibility?(o.dedicated&&o.functional):o.approved)&&o.protocol_set&&o.source_set&&o.port&&
        (o.capture||o.compatibility)&&o.output&&
        (!o.capture||strcmp(o.capture,o.output))&&
        (!o.csv||(strcmp(o.csv,o.output)&&(!o.capture||strcmp(o.csv,o.capture))))&&
        cd::legacy::valid_protocol(o.protocol)&&o.plan.valid();
}
static int legacy_live_cli(int argc,char** argv){
    LegacyLiveOptions o;
    if(!parse_legacy_live(argc,argv,o))return error("Explicit selected legacy ECU, VIN, PIDs, capture and report required");
    std::string automatic_capture,automatic_native;
    if(!o.capture){automatic_capture=std::string(o.output)+".llr";o.capture=automatic_capture.c_str();}
    const auto journal_path=std::string(o.capture)+".lj";
    if(o.compatibility&&!o.historical){
        o.historical=o.output;automatic_native=std::string(o.output)+".native.json";o.output=automatic_native.c_str();
    }
    const std::array<const char*,5> paths{o.capture,o.output,o.csv,o.historical,journal_path.c_str()};
    for(std::size_t i=0;i<paths.size();++i)for(std::size_t j=i+1;j<paths.size();++j)
        if(paths[i]&&paths[j]&&!strcmp(paths[i],paths[j]))
            return error("Legacy capture, journal and export destinations must differ");
    if(!isatty(STDIN_FILENO))return error("Interactive confirmation required");
    fputs("Legacy live: functional reads only, selected checksum-verified response source, stationary vehicle. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    std::unique_ptr<cd::liveexport::Destination> capture,output,csv,historical;
    try{
        capture=std::make_unique<cd::liveexport::Destination>(o.capture);
        output=std::make_unique<cd::liveexport::Destination>(o.output);
        csv=std::make_unique<cd::liveexport::Destination>(o.csv);
        historical=std::make_unique<cd::liveexport::Destination>(o.historical);
    }catch(const std::exception& e){return error(e.what());}
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    bool journal_created=false,acquisition_entered=false;
    try{
        if(!signals.term)return error("Cancellation handlers unavailable");
        const auto current=[](){return legacy_cancelled==0;};
        cd::legacy::CaptureJournal journal(journal_path.c_str(),cd::legacy::LiveCapture{o.protocol,o.source,o.plan,{}});
        journal_created=true;
        cd::legacy::LiveResult result;
        {
            auto link=cd::legacy::serial_link(o.port,o.baud,current);
            cd::legacy::Elm elm(*link,o.protocol,true,current);
            elm.configure();
            acquisition_entered=true;
            result=cd::legacy::acquire_live(elm,o.source,o.plan,cd::legacy::monotonic_ms,current,[](unsigned ms){
                struct timespec delay{static_cast<time_t>(ms/1000),static_cast<long>((ms%1000)*1000000)};
                nanosleep(&delay,nullptr);
            },[&](const auto& row){
                journal.append(row);
                if(!o.quiet&&row.phase==cd::legacy::LivePhase::sample&&row.exchange.command!="WAIT")
                    fprintf(stderr,"J1979 legacy pending identity: %u ms cycle %u request %s exchange outcome %u\n",
                        row.ended_ms,row.cycle,row.exchange.command.c_str(),static_cast<unsigned>(row.exchange.outcome));
            });
        }
        journal.finish();
        const auto raw=cd::legacy::encode_live_capture({o.protocol,o.source,o.plan,result.trace});
        if(!journal_matches(journal_path,o.protocol,o.source,o.plan.vin,raw))return error("Legacy journal differs from capture");
        const std::string_view raw_view(reinterpret_cast<const char*>(raw.data()),raw.size());
        capture->persist(raw_view);
        input original{},again{};
        if(!load_regular(o.capture,cd::legacy::live_max_capture,&original)||original.length!=raw.size()||
           memcmp(original.bytes.get(),raw.data(),raw.size())||
           !load_regular(o.capture,cd::legacy::live_max_capture,&again)||!same_input(&original,&again))
            return error("Persisted legacy live capture changed");
        const auto replay=cd::legacy::inspect_live_capture({original.bytes.get(),original.length},o.protocol,o.source,o.plan.vin);
        const auto report=cd::legacy::live_report(replay);
        if(report!=cd::legacy::live_report(result))return error("Live result differs from independent raw replay");
        output->persist(report);
        if(csv->requested()&&!o.compatibility){
            const auto table=replay.plan.raw_only?cd::legacy::raw_live_csv(replay):cd::legacy::live_csv(replay);
            input before{},after{};
            if(!load_regular(o.capture,cd::legacy::live_max_capture,&before)||!same_input(&original,&before))
                return error("Legacy capture changed before CSV export");
            output->check_preserved(report);capture->check_preserved(raw_view);
            csv->persist(table);
            output->check_preserved(report);capture->check_preserved(raw_view);
            if(!load_regular(o.capture,cd::legacy::live_max_capture,&after)||!same_input(&original,&after))
                return error("Legacy capture changed after CSV export");
        }
        bool historical_written=false,historical_complete=false;
        if(historical->requested()){
            try{
                if(!journal_matches(journal_path,o.protocol,o.source,o.plan.vin,raw))
                    throw std::invalid_argument("Legacy journal changed before historical export");
                output->check_preserved(report);capture->check_preserved(raw_view);
                const auto application=cd::network::history::historical_legacy_live(raw,o.protocol,o.source,o.plan.vin);
                const auto text=cd::json::serialize(application,64u*1024u*1024u-1)+"\n";
                const auto table=o.compatibility&&csv->requested()?cd::network::history::historical_live_csv(application,o.plan.vin):std::string{};
                historical->check_empty();if(o.compatibility)csv->check_empty();
                historical->persist(text);
                if(o.compatibility)csv->persist(table);
                output->check_preserved(report);capture->check_preserved(raw_view);
                if(!journal_matches(journal_path,o.protocol,o.source,o.plan.vin,raw))
                    throw std::invalid_argument("Legacy journal changed after historical export");
                historical_written=true;historical_complete=application.at("completed").boolean();
            }catch(const std::exception& e){
                fprintf(stderr,"Legacy original capture retained; historical export unavailable: %s\n",e.what());
            }
        }
        const bool completed=replay.completed&&replay.identity_rechecked&&(!historical->requested()||historical_complete);
        if(o.compatibility){
            using V=cd::json::Value;
            const auto num=[](std::size_t n){return V{cd::json::Integer{std::to_string(n)}};};
            const auto summary=cd::json::serialize(V{V::Object{
                {"completed",V{completed}},{"cycles",num(replay.completed_cycles)},
                {"observations",num(replay.samples.size())},
                {"stop_reason",replay.error.empty()?(completed?V{}:V{std::string("HISTORICAL_EXPORT_INCOMPLETE")}):V{replay.error}},
                {"native_report",V{std::string(o.output)}},{"capture",V{std::string(o.capture)}},
                {"journal",V{journal_path}},{"csv",o.csv&&historical_written?V{std::string(o.csv)}:V{}},
                {"historical_report",historical_written?V{std::string(o.historical)}:V{}},
                {"historical_completed",V{historical_complete}}
            }})+"\n";
            if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout)!=0)
                return error("Legacy live report persisted but summary stdout failed");
        }
        return completed?0:2;
    }catch(const std::exception& e){
        if(o.compatibility&&journal_created&&!acquisition_entered&&historical->requested()){
            try{
                cd::network::history::HistoricalLive failure{};
                failure.vin=o.plan.vin;failure.protocol=o.protocol;failure.source=o.source;
                failure.raw_only=o.plan.raw_only;failure.cycles=o.plan.cycles;
                failure.interval=o.plan.interval_ms;failure.budget=o.plan.budget_ms;
                failure.pids.assign(o.plan.pids.begin(),o.plan.pids.end());
                failure.stop=legacy_cancelled?"CANCELLED":"ADAPTER_CONFIGURATION_FAILED";
                const auto report=cd::network::history::historical_live_startup_failure(failure,o.port);
                const auto text=cd::json::serialize(report)+"\n";
                const auto table=csv->requested()?cd::network::history::historical_live_csv(report,o.plan.vin):std::string{};
                historical->persist(text);csv->persist(table);
                using V=cd::json::Value;
                const auto zero=V{cd::json::Integer{"0"}};
                const auto summary=cd::json::serialize(V{V::Object{
                    {"completed",V{false}},{"cycles",zero},{"observations",zero},{"stop_reason",V{failure.stop}},
                    {"native_report",V{}},{"capture",V{}},{"journal",V{journal_path}},{"capture_terminal",V{false}},
                    {"historical_report",V{std::string(o.historical)}},{"historical_completed",V{false}},
                    {"csv",o.csv?V{std::string(o.csv)}:V{}}
                }})+"\n";
                if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout)!=0)
                    return error("Legacy startup report persisted but summary stdout failed");
            }catch(const std::exception& failure){fprintf(stderr,"Legacy startup export unavailable: %s\n",failure.what());}
        }
        return error(e.what());
    }
}
static int legacy_live_replay(const char* protocol,const char* source,const char* vin,
    const char* capture_path,const char* report_path,const char* proof_path){
    uint32_t p=0,n=0;
    if(!decimal_uint32(protocol,&p)||!cd::legacy::valid_protocol(static_cast<cd::legacy::Protocol>(p))||
        strlen(source)!=2||!hex_uint32(source,&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(vin))
        return error("Independent protocol, selected source and VIN required");
    input original{},again{},stored{},stored_again{};
    try{
        if(!load_regular(capture_path,cd::legacy::live_max_capture,&original))
            return error("Invalid bounded LLR/1 capture");
        const auto replay=cd::legacy::inspect_live_capture({original.bytes.get(),original.length},
            static_cast<cd::legacy::Protocol>(p),n,vin);
        const auto canonical=cd::legacy::live_report(replay);
        if(proof_path){
            if(!load_regular(report_path,cd::legacy::live_max_capture*6,&stored)||!separate(&original,&stored)||
                stored.length!=canonical.size()||memcmp(stored.bytes.get(),canonical.data(),canonical.size())||
                !load_regular(report_path,cd::legacy::live_max_capture*6,&stored_again)||!same_input(&stored,&stored_again))
                return error("Legacy live report differs from independent replay");
        }
        if(!load_regular(capture_path,cd::legacy::live_max_capture,&again)||!same_input(&original,&again))
            return error("Legacy live capture changed during replay");
        if(proof_path){
            const auto proof=std::string("{\"schema\":\"camarodiag-j1979-legacy-live-verification-linux-v1\","
                "\"consistent\":true,\"physical_vehicle_verified\":false,\"capture_sha256\":\"")+original.digest+
                "\",\"report_sha256\":\""+stored.digest+"\",\"completed\":"+(replay.completed?"true":"false")+
                ",\"identity_rechecked\":"+(replay.identity_rechecked?"true":"false")+
                ",\"permits_programming\":false}\n";
            if(!atomic_create(proof_path,proof.data(),proof.size()))return error("Legacy live proof destination unavailable");
        }else if(!atomic_create(report_path,canonical.data(),canonical.size()))return error("Legacy live report destination unavailable");
        return replay.completed&&replay.identity_rechecked?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int legacy_live_csv_cli(int argc,char** argv,bool raw=false,bool verify=false){
    const char* protocol=nullptr;const char* source=nullptr;const char* vin=nullptr;
    const char* capture=nullptr;const char* output=nullptr;const char* saved=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing legacy CSV option value");
        const char* value=argv[i++];
        if(key=="--protocol"&&!protocol)protocol=value;
        else if(key=="--source"&&!source)source=value;
        else if(key=="--vin"&&!vin)vin=value;
        else if(key=="--capture"&&!capture)capture=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--csv"&&verify&&!saved)saved=value;
        else return error("Unexpected or duplicate legacy CSV option");
    }
    uint32_t p=0,n=0;
    if(!protocol||!source||!vin||!capture||!output||(verify&&!saved)||!decimal_uint32(protocol,&p)||
        p<1||p>5||strlen(source)!=2||!hex_uint32(source,&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(vin))
        return error("Legacy CSV requires independent protocol, source, VIN and capture");
    try{
        input original{},again{};
        if(!load_regular(capture,cd::legacy::live_max_capture,&original))return error("Bounded LLR/1 capture required");
        const auto replay=cd::legacy::inspect_live_capture({original.bytes.get(),original.length},
            static_cast<cd::legacy::Protocol>(p),n,vin);
        const auto csv=raw?cd::legacy::raw_live_csv(replay):cd::legacy::live_csv(replay);
        if(verify){
            input candidate{},candidate_again{};
            constexpr std::size_t limit=64u*1024u*1024u;
            if(!load_regular(saved,limit,&candidate)||!separate(&original,&candidate))
                return error("Distinct bounded legacy CSV required");
            const bool consistent=std::string_view(reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length)==csv;
            using V=cd::json::Value;
            const auto proof=cd::json::serialize(V{V::Object{
                {"schema",V{std::string(raw?"camarodiag-j1979-legacy-raw-csv-verification-v1":
                    "camarodiag-j1979-legacy-live-csv-verification-v1")}},
                {"consistent",V{consistent}},{"execution_completed",V{consistent&&replay.completed&&replay.identity_rechecked}},
                {"capture_sha256",V{std::string(original.digest)}},{"csv_sha256",V{std::string(candidate.digest)}},
                {"samples",V{cd::json::Integer{std::to_string(replay.samples.size())}}},
                {"physical_vehicle_verified",V{false}},{"authenticated",V{false}},{"permits_programming",V{false}}
            }})+"\n";
            if(!load_regular(saved,limit,&candidate_again)||!same_input(&candidate,&candidate_again)||
                !load_regular(capture,cd::legacy::live_max_capture,&again)||!same_input(&original,&again))
                return error("Legacy source or CSV changed");
            if(!atomic_create(output,proof.data(),proof.size()))return error("Legacy CSV proof unavailable");
            return !consistent?2:replay.completed&&replay.identity_rechecked?0:7;
        }
        if(!load_regular(capture,cd::legacy::live_max_capture,&again)||!same_input(&original,&again))
            return error("Legacy CSV source changed");
        if(!atomic_create(output,csv.data(),csv.size()))return error("Legacy CSV destination unavailable");
        return replay.completed&&replay.identity_rechecked?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int legacy_scan_replay(const char* protocol,const char* source,const char* vin,
    const char* capture_path,const char* report_path,const char* proof_path){
    uint32_t p=0,n=0;
    if(!decimal_uint32(protocol,&p)||!cd::legacy::valid_protocol(static_cast<cd::legacy::Protocol>(p))||
        strlen(source)!=2||!hex_uint32(source,&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(vin))
        return error("Independent protocol, selected source and VIN required");
    input original{},again{},stored{},stored_again{};
    try{
        if(!load_regular(capture_path,cd::legacy::scan_max_capture,&original))
            return error("Invalid bounded LSR/1 capture");
        const auto replay=cd::legacy::inspect_scan_capture({original.bytes.get(),original.length},
            static_cast<cd::legacy::Protocol>(p),n,vin);
        const auto canonical=cd::legacy::scan_report(replay);
        if(proof_path){
            if(!load_regular(report_path,cd::legacy::scan_max_capture*6,&stored)||!separate(&original,&stored)||
                stored.length!=canonical.size()||memcmp(stored.bytes.get(),canonical.data(),canonical.size())||
                !load_regular(report_path,cd::legacy::scan_max_capture*6,&stored_again)||!same_input(&stored,&stored_again))
                return error("Legacy scan report differs from independent replay");
        }
        if(!load_regular(capture_path,cd::legacy::scan_max_capture,&again)||!same_input(&original,&again))
            return error("Legacy scan capture changed during replay");
        if(proof_path){
            const auto proof=std::string("{\"schema\":\"camarodiag-j1979-legacy-scan-verification-linux-v1\","
                "\"consistent\":true,\"physical_vehicle_verified\":false,\"capture_sha256\":\"")+original.digest+
                "\",\"report_sha256\":\""+stored.digest+"\",\"completed\":"+(replay.completed?"true":"false")+
                ",\"identity_rechecked\":"+(replay.identity_rechecked?"true":"false")+
                ",\"permits_programming\":false}\n";
            if(!atomic_create(proof_path,proof.data(),proof.size()))return error("Legacy scan proof destination unavailable");
        }else if(!atomic_create(report_path,canonical.data(),canonical.size()))return error("Legacy scan report destination unavailable");
        return replay.completed&&replay.identity_rechecked?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

struct LegacyMaintenanceOptions{
    cd::legacy::MutationPlan plan;
    const char* port{},*baseline{},*intent{},*output{};
    uint32_t baud{38400};
    bool protocol{},operation{},engine{},baud_set{},budget_set{},confirmed{},warning{},historical{},french{};
};
static bool parse_legacy_maintenance(int argc,char** argv,LegacyMaintenanceOptions& o){
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--confirm-functional-scope"||flag=="--acknowledge-maintenance-warning"){
            auto& seen=flag=="--confirm-functional-scope"?o.confirmed:o.warning;
            if(seen)return false;
            seen=true;continue;
        }
        if(i+1>=argc||argv[i+1][0]=='-'||!*argv[i+1])return false;
        const char* value=argv[++i];
        if(flag=="--protocol"){
            uint32_t n=0;if(o.protocol||!decimal_uint32(value,&n)||n<1||n>5)return false;
            o.protocol=true;o.plan.protocol=static_cast<cd::legacy::Protocol>(n);
        }else if(flag=="--operation"){
            if(o.operation)return false;
            o.operation=true;
            if(!strcmp(value,"clear"))o.plan.operation=cd::legacy::MutationOperation::clear;
            else if(!strcmp(value,"evap"))o.plan.operation=cd::legacy::MutationOperation::evap;
            else return false;
        }else if(flag=="--engine-source"||flag=="--source"){
            uint32_t n=0;
            if(strlen(value)!=2||!hex_uint32(value,&n)||!cd::legacy::valid_source(n))return false;
            if(flag=="--engine-source"){
                if(o.engine)return false;
                o.engine=true;o.plan.engine=n;
            }else if(o.plan.sources.size()>=32||!o.plan.sources.insert(n).second)return false;
        }else if(flag=="--vin"){
            if(!o.plan.vin.empty())return false;
            o.plan.vin=value;
        }else if(flag=="--budget-ms"||flag=="--baud"){
            auto& seen=flag=="--baud"?o.baud_set:o.budget_set;
            uint32_t n=0;if(seen||!decimal_uint32(value,&n))return false;
            seen=true;if(flag=="--baud")o.baud=n;else o.plan.budget_ms=n;
        }else{
            const char** slot=nullptr;
            if(flag=="--port")slot=&o.port;
            else if(flag=="--baseline")slot=&o.baseline;
            else if(flag=="--intent")slot=&o.intent;
            else if(flag=="--output")slot=&o.output;
            if(!slot||*slot)return false;
            *slot=value;
        }
    }
    return o.protocol&&o.operation&&o.engine&&o.confirmed&&o.warning&&o.port&&o.baseline&&o.intent&&o.output&&
        strcmp(o.baseline,o.intent)&&strcmp(o.baseline,o.output)&&strcmp(o.intent,o.output)&&o.plan.valid();
}
static bool sync_parent(const char* path){
    const std::string name(path);
    const auto slash=name.find_last_of('/');
    const auto dir=slash==std::string::npos?std::string("."):slash==0?std::string("/"):name.substr(0,slash);
    const int fd=open(dir.c_str(),O_RDONLY|O_DIRECTORY|O_CLOEXEC);
    if(fd<0)return false;
    const bool synced=fsync(fd)==0;const bool closed=close(fd)==0;return synced&&closed;
}
static bool legacy_consent(std::string_view expected){
    char answer[64]{};
    if(!fgets(answer,sizeof(answer),stdin)||!strchr(answer,'\n'))return false;
    std::string_view value(answer);
    const auto first=value.find_first_not_of(" \t\r\n");
    if(first==value.npos)return false;
    value=value.substr(first,value.find_last_not_of(" \t\r\n")-first+1);
    std::string normalized(value);
    for(char& c:normalized)if(c>='a'&&c<='z')c=static_cast<char>(c-'a'+'A');
    return normalized==expected;
}
static int execute_legacy_maintenance(const LegacyMaintenanceOptions& o){
    if(!isatty(STDIN_FILENO))return error("Interactive local consent required");
    if(o.baud!=9600&&o.baud!=19200&&o.baud!=38400&&o.baud!=57600&&o.baud!=115200&&o.baud!=230400)
        return error("Unsupported ELM baud");
    try{
        namespace fs=std::filesystem;
        const std::array<fs::path,3> destinations{o.baseline,o.intent,o.output};
        for(std::size_t i=0;i<destinations.size();++i){
            if(fs::symlink_status(destinations[i]).type()!=fs::file_type::not_found)
                return error("New maintenance report, baseline and intent required");
            for(std::size_t j=0;j<i;++j)
                if(fs::weakly_canonical(destinations[i])==fs::weakly_canonical(destinations[j]))
                    return error("Distinct maintenance journal paths required");
            if(fs::weakly_canonical(destinations[i])==fs::weakly_canonical(o.port))
                return error("Maintenance evidence must be distinct from the adapter");
        }
    }catch(const std::exception& e){return error(e.what());}
    if(o.historical){
        const bool clear=o.plan.operation==cd::legacy::MutationOperation::clear;
        if(o.french){
            fputs("Requête fonctionnelle véhicule : même les calculateurs silencieux peuvent être affectés. "
                "Respectez la procédure constructeur, moteur arrêté, véhicule immobilisé. ",stderr);
            fputs(clear?"Exportez d’abord le diagnostic complet ; défauts, trames figées et états de préparation peuvent être effacés. ":
                "La préparation des conditions EVAP ne réalise pas le test de fuite. ",stderr);
            fputs("Aucune répétition automatique. Tapez OK : ",stderr);
        }else{
            fputs("Functional vehicle-wide request: silent ECUs may also be affected. "
                "Follow manufacturer procedure, engine stopped and vehicle stationary. ",stderr);
            fputs(clear?"Export original full scan first; emissions DTCs, freeze frames and readiness may be erased. ":
                "Preparing EVAP leak-test conditions does not perform a leak test. ",stderr);
            fputs("No automatic retry. Type OK: ",stderr);
        }
        if(!legacy_consent("OK"))return error("Consent refused");
        fprintf(stderr,o.french?"Confirmer UNE demande fonctionnelle véhicule %s (protocole %u) ? OUI/NON : ":
            "Confirm ONE vehicle-wide request on %s (protocol %u)? YES/NO: ",
            o.plan.vin.c_str(),static_cast<unsigned>(o.plan.protocol));
        if(!legacy_consent(o.french?"OUI":"YES"))return error("Consent refused");
    }else{
        fputs("WARNING: functional legacy requests may affect ECUs outside the observed set. "
            "Clearing DTCs can erase diagnostic and readiness data; EVAP prepares leak-test conditions only. "
            "Verify manufacturer safety conditions and authorized stationary vehicle. "
            "No automatic retry. Type AUTHORIZE VEHICLE WIDE: ",stderr);
        if(!legacy_consent("AUTHORIZE VEHICLE WIDE"))return error("Consent refused");
    }
    const auto started=network_utc_label();
    if(started.empty())return error("Cannot establish legacy maintenance session time");
    if(!cd::json::valid_text(o.port,1024)||!std::all_of(o.port,o.port+strlen(o.port),[](unsigned char c){return c>=32&&c<=126;}))
        return error("Invalid legacy adapter label");
    const auto decorate=[&](cd::legacy::MutationResult result){
        result.host=cd::legacy::MutationHostMetadata{o.port,"native-cxx20",started,
            std::max(started,network_utc_label()),o.baud};
        return cd::legacy::mutation_report(result);
    };
    struct File{
        cd::evidenceio::ReservedOutput reserved;
        std::string saved;
        explicit File(const char* path):reserved(path){}
        bool unchanged()const{
            return !saved.empty()&&reserved.preserved(
                {reinterpret_cast<const unsigned char*>(saved.data()),saved.size()});
        }
        bool persist(std::string text){
            if(!saved.empty()||!reserved.persist(
                {reinterpret_cast<const unsigned char*>(text.data()),text.size()}))return false;
            saved=std::move(text);return unchanged();
        }
    };
    // Each private file and its parent directory are synchronized before I/O.
    // Keep ownership of all three descriptors until the final report is sealed.
    try{
    File baseline(o.baseline),intent(o.intent),output(o.output);
    if(!baseline.reserved.empty()||!intent.reserved.empty()||!output.reserved.empty())
        return error("Maintenance journal paths unavailable");
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    cd::legacy::MutationResult r{};r.plan=o.plan;
    try{
        if(!signals.term)throw cd::legacy::TransportError("SIGNAL_HANDLERS_UNAVAILABLE");
        const auto current=[&](){
            // A replaced report, baseline or intent retires the admitted
            // operation before the next exchange. Never reopen a lost path.
            return legacy_cancelled==0&&output.reserved.empty()&&
                (baseline.saved.empty()?baseline.reserved.empty():baseline.unchanged())&&
                (intent.saved.empty()?intent.reserved.empty():intent.unchanged());
        };
        auto link=cd::legacy::serial_link(o.port,o.baud,current);
        cd::legacy::Elm elm(*link,o.plan.protocol,true,current);elm.configure();
        cd::legacy::MutationSession session(elm);
        r=session.run(o.plan,true,true,cd::legacy::monotonic_ms,current,
            [&](std::string_view stage,const cd::legacy::MutationResult& observed){
                auto snapshot=observed;snapshot.outcome=stage;
                auto& file=stage=="BASELINE"?baseline:intent;
                if((stage!="BASELINE"&&!baseline.unchanged())||
                    !file.persist(decorate(std::move(snapshot)))||
                    (stage!="BASELINE"&&!baseline.unchanged())||
                    !output.reserved.empty())
                    throw cd::legacy::TransportError("DURABLE_JOURNAL_WRITE_FAILED");
            });
        if(!link->finish()){
            r.reason="SERIAL_RETIREMENT_UNVERIFIED";
            if(r.attempted)r.outcome=r.complete_ack?"ACKNOWLEDGED_PARTIAL":"UNCERTAIN";
        }
    }catch(const std::exception& e){r.reason=e.what();}
    if((r.baseline_saved&&!baseline.unchanged())||(r.intent_saved&&!intent.unchanged())){
        r.reason="MAINTENANCE_EVIDENCE_CHANGED";
        r.outcome=r.attempted?(r.complete_ack?"ACKNOWLEDGED_PARTIAL":"UNCERTAIN"):"NOT_TESTED";
    }
    const auto report=decorate(r);
    if(!output.persist(report)||!output.reserved.finish())
        return error("Final maintenance report failed; retain intent and never retry automatically");
    if(o.historical){
        const auto summary=std::string("{\"outcome\":")+cd::json::quote(r.outcome)+
            ",\"reason\":"+(r.reason.empty()?std::string("null"):cd::json::quote(r.reason))+"}\n";
        if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout))
            return error("Maintenance report persisted but stdout failed");
    }
    return (r.outcome=="ACKNOWLEDGED_READBACK"&&r.reason.empty())||r.outcome=="ACKNOWLEDGED"?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int legacy_maintenance_cli(int argc,char** argv){
    LegacyMaintenanceOptions o;
    if(!parse_legacy_maintenance(argc,argv,o))return error("Explicit functional scope, documented ECU set, VIN, separate journals and warnings required");
    return execute_legacy_maintenance(o);
}

static int historical_legacy_maintenance_cli(int argc,char** argv,int first=2){
    LegacyMaintenanceOptions o;
    o.historical=true;
    if(argc==first||(argc==first+1&&(!strcmp(argv[first],"--help")||!strcmp(argv[first],"-h")))){
        puts("J1979 legacy functional maintenance (native C++20)\n"
             "  --port PORT [--baud 38400] --protocol 1..5 --operation clear|evap\n"
             "  --vin VIN --engine-source HH --sources HH,HH --output NEW.json\n"
             "  --confirm-dedicated-adapter [--fr]\n"
             "Two local confirmations: OK then YES/OUI. Native report, NEW.json.baseline.json\n"
             "and NEW.json.intent.json are exclusive; preserve all three. No automatic retry.");
        return 0;
    }
    bool sources_seen=false;
    for(int i=first;i<argc;++i){
        const std::string_view flag(argv[i]);
        if(flag=="--confirm-dedicated-adapter"){
            if(o.confirmed)return error("Duplicate dedicated adapter confirmation");
            o.confirmed=true;continue;
        }
        if(flag=="--fr"){if(o.french)return error("Duplicate language option");o.french=true;continue;}
        if(i+1>=argc||!*argv[i+1]||argv[i+1][0]=='-')return error("Missing legacy maintenance option value");
        const char* value=argv[++i];
        if(flag=="--port"&&!o.port)o.port=value;
        else if(flag=="--output"&&!o.output)o.output=value;
        else if(flag=="--vin"&&o.plan.vin.empty())o.plan.vin=value;
        else if(flag=="--protocol"&&!o.protocol){
            uint32_t n=0;if(!decimal_uint32(value,&n)||n<1||n>5)return error("Invalid legacy protocol");
            o.protocol=true;o.plan.protocol=static_cast<cd::legacy::Protocol>(n);
        }else if(flag=="--baud"&&!o.baud_set){
            if(!decimal_uint32(value,&o.baud)||!o.baud)return error("Invalid legacy baud");
            o.baud_set=true;
        }else if(flag=="--operation"&&!o.operation){
            if(!strcmp(value,"clear"))o.plan.operation=cd::legacy::MutationOperation::clear;
            else if(!strcmp(value,"evap"))o.plan.operation=cd::legacy::MutationOperation::evap;
            else return error("Invalid legacy operation");
            o.operation=true;
        }else if(flag=="--engine-source"&&!o.engine){
            uint32_t n=0;if(strlen(value)!=2||!hex_uint32(value,&n)||!cd::legacy::valid_source(n))
                return error("Invalid engine source");
            o.engine=true;o.plan.engine=n;
        }else if(flag=="--sources"&&!sources_seen){
            sources_seen=true;std::string_view remaining(value);
            while(true){
                const auto comma=remaining.find(',');
                auto item=remaining.substr(0,comma);
                const auto start=item.find_first_not_of(" \t");
                if(start==item.npos)return error("Invalid documented source");
                item=item.substr(start,item.find_last_not_of(" \t")-start+1);
                const std::string code(item);uint32_t n=0;
                if(code.size()!=2||!hex_uint32(code.c_str(),&n)||!cd::legacy::valid_source(n)||
                    o.plan.sources.size()>=32||!o.plan.sources.insert(n).second)
                    return error("Expected unique documented ECU sources");
                if(comma==remaining.npos)break;
                remaining.remove_prefix(comma+1);
            }
        }else return error("Unexpected or duplicate legacy maintenance option");
    }
    if(!o.confirmed||!o.protocol||!o.operation||!o.engine||!sources_seen||!o.port||!o.output||!o.plan.valid())
        return error("Documented VIN, engine response source, dedicated adapter and legacy scope required");
    const auto baseline=std::string(o.output)+".baseline.json",intent=std::string(o.output)+".intent.json";
    o.baseline=baseline.c_str();o.intent=intent.c_str();
    return execute_legacy_maintenance(o);
}

struct NetworkOptions{
    const char* interface{},*output{},*vin{},*journal_directory{};
    unsigned window_ms{1500},budget_ms{180000};
    bool extended{},addressing_set{},confirmed{},window_set{},budget_set{},discover_vin{};
    bool physical_confirmed{},discover_only{},scan{};
    std::vector<std::uint32_t> ids;
};
enum class NetworkMode {discover,scan,common};
static bool parse_network(int argc,char** argv,NetworkOptions& o,NetworkMode mode){
    const bool may_scan=mode!=NetworkMode::discover;
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--discover-vin"){
            if(!may_scan||o.discover_vin||o.vin)return false;
            o.discover_vin=true;continue;
        }
        if(flag=="--discover-only"){
            if(mode==NetworkMode::scan||o.discover_only)return false;
            o.discover_only=true;continue;
        }
        if(flag=="--confirm-physical-channels"){
            if(!may_scan||o.physical_confirmed)return false;
            o.physical_confirmed=true;continue;
        }
        if(flag=="--extended"){
            if(o.addressing_set)return false;
            o.addressing_set=true;o.extended=true;continue;
        }
        if(flag=="--confirm-functional-scope"||flag=="--confirm-functional-pid00"){
            if(o.confirmed)return false;
            o.confirmed=true;continue;
        }
        if(i+1>=argc||argv[i+1][0]=='-'||!*argv[i+1])return false;
        const char* value=argv[++i];
        if(flag=="--interface"){if(o.interface)return false;o.interface=value;}
        else if(flag=="--output"){if(o.output)return false;o.output=value;}
        else if(flag=="--journal-directory"&&may_scan){if(o.journal_directory)return false;o.journal_directory=value;}
        else if(flag=="--vin"&&may_scan){if(o.vin||o.discover_vin||!cf1_valid_vin(value))return false;o.vin=value;}
        else if(flag=="--addressing"){
            const std::string_view kind(value);
            if(o.addressing_set||(kind!="11bit"&&kind!="29bit"))return false;
            o.addressing_set=true;o.extended=kind=="29bit";
        }else if(flag=="--window-ms"||flag=="--discovery-ms"||flag=="--discovery-timeout"){
            unsigned n=0;
            if(o.window_set||(flag=="--discovery-timeout"?
                !cd::liveoptions::seconds_ms(value,n):!decimal_uint32(value,&n))||n<1||n>30000)return false;
            o.window_set=true;o.window_ms=n;
        }else if((flag=="--budget-ms"||flag=="--budget"||flag=="--budget-seconds")&&may_scan){
            unsigned n=0;
            if(o.budget_set||(flag!="--budget-ms"?
                !cd::liveoptions::seconds_ms(value,n):!decimal_uint32(value,&n))||n<1||n>600000)return false;
            o.budget_set=true;o.budget_ms=n;
        }else if((flag=="--rx"||flag=="--source")&&may_scan){
            uint32_t n=0;
            if(o.ids.size()>=cd::network::max_targets||!hex_uint32(value,&n)||
               std::find(o.ids.begin(),o.ids.end(),n)!=o.ids.end())return false;
            o.ids.push_back(n);
        }else return false;
    }
    o.scan=mode==NetworkMode::scan||(mode==NetworkMode::common&&!o.discover_only);
    if(!o.interface||!j1979_isotp_valid_interface(o.interface)||!o.output||!o.confirmed||
        o.budget_ms<o.window_ms)return false;
    if(!o.scan)return o.ids.empty()&&!o.vin&&!o.discover_vin&&!o.journal_directory&&!o.physical_confirmed;
    if(mode==NetworkMode::common&&!o.physical_confirmed)return false;
    return (o.vin||o.discover_vin)&&
        !o.ids.empty()&&std::all_of(o.ids.begin(),o.ids.end(),[&](auto id){
            return cd::network::response_pair(id,o.extended).has_value();
        });
}
static std::string network_utc_label(){
    const auto now=time(nullptr);
    struct tm utc{};char stamp[32]{};
    if(now==static_cast<time_t>(-1)||!gmtime_r(&now,&utc)||
        !strftime(stamp,sizeof(stamp),"%Y-%m-%dT%H:%M:%SZ",&utc))return {};
    return stamp;
}
static int network_cli(int argc,char** argv,NetworkMode mode){
    NetworkOptions o;
    if(!parse_network(argc,argv,o,mode))return error("Explicit CAN interface, addressing, scope, output and selected responders required; total budget must cover discovery window; use --vin or --discover-vin");
    const bool scan=o.scan;
    if(!isatty(STDIN_FILENO))return error("Interactive local consent required");
    fputs(scan?"Confirm stationary authorized vehicle, one functional PID00 discovery and subsequent selected physical read-only scans. Type yes: ":
        "Confirm stationary authorized vehicle and a single functional PID00 read on selected classic CAN interface. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    std::unique_ptr<cd::evidenceio::ReservedOutput> output;
    try{output=std::make_unique<cd::evidenceio::ReservedOutput>(o.output);}
    catch(const std::exception&){return error("Network evidence destination unavailable");}
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    try{
        if(!signals.term)return error("Cancellation handlers unavailable");
        const auto current=[&](){return legacy_cancelled==0&&output->empty();};
        // Match the historical network CLI: discovery and its durable
        // preparation consume the very same budget as physical reads.
        const auto campaign_start=scan?std::optional<std::uint64_t>{cd::legacy::monotonic_ms()}:std::nullopt;
        cd::network::CaptureMetadata metadata{o.interface,network_utc_label(),{},o.window_ms,o.budget_ms};
        std::unique_ptr<cd::network::JournalDirectory> journals;
        if(o.journal_directory)journals=std::make_unique<cd::network::JournalDirectory>(o.journal_directory);
        const auto discovery=cd::network::discover_socket(o.interface,o.extended,o.window_ms,current);
        if(journals)journals->save_discovery(discovery);
        std::string json,summary;bool completed=false;
        if(scan){
            const auto result=cd::network::scan_selected(discovery,o.ids,o.vin?o.vin:"",o.budget_ms,cd::legacy::monotonic_ms,
                current,[&](cd::network::Pair pair,unsigned budget){
                    if(journals)return journals->scan(pair,budget,o.interface,o.vin,&legacy_cancelled);
                    return cd::network::scan_socket(pair,budget,o.interface,o.vin,&legacy_cancelled);
                },campaign_start);
            metadata.finished_at_utc=network_utc_label();
            json=cd::network::report(result,&metadata);summary=cd::network::summary(result);completed=result.completed;
        }else{
            metadata.finished_at_utc=network_utc_label();
            json=cd::network::report(discovery,&metadata);summary=cd::network::summary(discovery);completed=discovery.completed;
        }
        const std::span<const unsigned char> bytes{reinterpret_cast<const unsigned char*>(json.data()),json.size()};
        if(!output->persist(bytes)||!output->finish())return error("Network evidence persistence failed");
        // Preserve the historical console contract after durable output.
        if(fputs(summary.c_str(),stdout)==EOF||fflush(stdout)==EOF)return error("Network summary output failed");
        return completed?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

struct ReferenceStamp{
    dev_t device{};
    ino_t inode{};
    off_t size{};
    timespec modified{},changed{};
    std::string digest;
    bool same(const ReferenceStamp& other)const{
        return device==other.device&&inode==other.inode&&size==other.size&&digest==other.digest&&
            modified.tv_sec==other.modified.tv_sec&&modified.tv_nsec==other.modified.tv_nsec&&
            changed.tv_sec==other.changed.tv_sec&&changed.tv_nsec==other.changed.tv_nsec;
    }
    bool separate_from(const input& other)const{return device!=other.device||inode!=other.inode;}
};
static ReferenceStamp reference_stamp(const char* path){
    struct File{int fd;~File(){if(fd>=0)close(fd);}} file{open(path,O_RDONLY|O_NOFOLLOW|O_CLOEXEC|O_NONBLOCK)};
    struct stat first{},last{};
    if(file.fd<0||fstat(file.fd,&first)!=0||!S_ISREG(first.st_mode)||first.st_size<=0||
        static_cast<std::uint64_t>(first.st_size)>cd::catalogue::max_reference)
        throw std::invalid_argument("Bounded regular reference file required");
    std::unique_ptr<EVP_MD_CTX,decltype(&EVP_MD_CTX_free)> context(EVP_MD_CTX_new(),EVP_MD_CTX_free);
    if(!context||EVP_DigestInit_ex(context.get(),EVP_sha256(),nullptr)!=1)
        throw std::runtime_error("Reference digest unavailable");
    std::array<unsigned char,65536> block{};
    std::size_t total=0;
    for(;;){
        const auto n=read(file.fd,block.data(),block.size());
        if(n<0&&errno==EINTR)continue;
        if(n<0)throw std::runtime_error("Reference read failed");
        if(!n)break;
        const auto got=static_cast<std::size_t>(n);
        if(got>static_cast<std::size_t>(first.st_size)-total||
            EVP_DigestUpdate(context.get(),block.data(),got)!=1)throw std::runtime_error("Reference changed or digest failed");
        total+=got;
    }
    if(total!=static_cast<std::size_t>(first.st_size)||fstat(file.fd,&last)||first.st_dev!=last.st_dev||
        first.st_ino!=last.st_ino||first.st_size!=last.st_size||
        first.st_mtim.tv_sec!=last.st_mtim.tv_sec||first.st_mtim.tv_nsec!=last.st_mtim.tv_nsec||
        first.st_ctim.tv_sec!=last.st_ctim.tv_sec||first.st_ctim.tv_nsec!=last.st_ctim.tv_nsec)
        throw std::runtime_error("Reference changed during digest");
    std::array<unsigned char,EVP_MAX_MD_SIZE> digest{};
    unsigned size=0;
    if(EVP_DigestFinal_ex(context.get(),digest.data(),&size)!=1||size!=32)throw std::runtime_error("Reference digest failed");
    constexpr char alphabet[]="0123456789abcdef";
    std::string hex;hex.reserve(64);
    for(unsigned i=0;i<size;++i){hex+=alphabet[digest[i]>>4];hex+=alphabet[digest[i]&15];}
    return {first.st_dev,first.st_ino,first.st_size,first.st_mtim,first.st_ctim,std::move(hex)};
}
static bool recheck_input(const char* path,std::size_t max,const input& original){
    input again{};return load_regular(path,max,&again)&&same_input(&original,&again);
}
static int catalogue_inventory_cli(const char* mode,const char* catalogue_path,const char* reference_path,const char* pin,const char* output){
    const std::string_view kind=mode;
    if(kind!="live"&&kind!="freeze")return error("Catalogue mode must be live or freeze");
    try{
        if(!cd::catalogue::valid_digest(pin))return error("Independent lowercase reference SHA-256 required");
        input catalogue{};
        if(!load_regular(catalogue_path,cd::catalogue::max_catalogue,&catalogue))return error("Invalid catalogue file");
        const auto ref=reference_stamp(reference_path);
        if(ref.digest!=pin||!ref.separate_from(catalogue))return error("Reference does not match pin or aliases catalogue");
        const auto parsed=cd::catalogue::parse_catalogue(
            {reinterpret_cast<const char*>(catalogue.bytes.get()),catalogue.length},
            kind=="live"?cd::catalogue::Mode::live:cd::catalogue::Mode::freeze,pin);
        const auto json=cd::catalogue::inventory(parsed,catalogue.digest);
        if(!recheck_input(catalogue_path,cd::catalogue::max_catalogue,catalogue)||!ref.same(reference_stamp(reference_path)))
            return error("Catalogue/reference changed");
        if(!atomic_create(output,json.data(),json.size()))return error("Catalogue inventory destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
// Named options matching the retired Python inventory commands. Reuse the
// native parser and pinned-reference verification, never an interpreter.
static int catalogue_inventory_options(int argc,char** argv,bool freeze){
    const char* catalogue=nullptr;const char* reference=nullptr;const char* pin=nullptr;const char* output=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing catalogue inventory option value");
        const char* value=argv[i++];
        const char** slot=nullptr;
        if(key=="--catalogue")slot=&catalogue;
        else if(key=="--reference")slot=&reference;
        else if(key=="--reference-sha256")slot=&pin;
        else if(key=="--output")slot=&output;
        if(!slot||*slot)return error("Unknown or duplicate catalogue inventory option");
        *slot=value;
    }
    if(!catalogue||!reference||!pin||!output)
        return error("Catalogue inventory requires --catalogue --reference --reference-sha256 --output");
    return catalogue_inventory_cli(freeze?"freeze":"live",catalogue,reference,pin,output);
}
static int catalogue_projection_cli(int argc,char** argv,bool verify,bool csv=false,
    bool historical_v1=false,bool local_v1=false){
    const int required=verify&&!historical_v1?10:9;
    if(argc<required)return error("Invalid catalogue projection arguments");
    const std::string_view kind=argv[2];
    const bool historical_can=kind=="historical-can",historical_legacy=kind=="historical-legacy";
    const bool archive_binary=historical_v1&&(kind=="cl1"||kind=="cf1");
    const bool archive_report=historical_v1&&kind=="historical-v1";
    const bool historical=historical_can||historical_legacy||archive_report;
    if((historical_v1&&!archive_report&&!archive_binary)||(!historical_v1&&kind=="historical-v1")||
        (local_v1&&!archive_report)||(csv&&historical_v1))
        return error("Invalid archived catalogue projection format");
    const bool legacy=kind=="llr1"||kind=="lj1"||historical_legacy,scj=kind=="scj1",ecp=kind=="ecp1";
    const bool application=kind=="report"||historical,can=scj||ecp||kind=="report"||historical_can;
    if((kind!="cl1"&&kind!="cf1"&&!legacy&&!can&&!historical_v1)||
        argc!=required+(ecp?3:legacy||can?2:0))
        return error("Explicit capture type and exact independent scope arguments required");
    const char* catalogue_path=argv[3],*reference_path=argv[4],*pin=argv[5],*capture_path=argv[6],
        *vin=argv[7],*output=argv[8],*proof=verify&&!historical_v1?argv[9]:nullptr;
    unsigned protocol=0,source=0,tx=0,rx=0,profile=0;
    if(can){
        if(!hex_uint32(argv[required],&tx)||!hex_uint32(argv[required+1],&rx)||
            !j1979_can_physical_pair(tx,rx)||
            (ecp&&(!decimal_uint32(argv[required+2],&profile)||profile<6||profile>9||
                (profile==7||profile==9)!=(tx>0x7ffu))))
            return error("Independent CAN pair and matching ELM profile required");
    }
    if(legacy){
        if(!decimal_uint32(argv[required],&protocol)||protocol<1||protocol>5||
            strlen(argv[required+1])!=2||!hex_uint32(argv[required+1],&source)||!cd::legacy::valid_source(source))
            return error("Legacy protocol and response source required");
    }
    if(!cd::catalogue::valid_digest(pin)||!cf1_valid_vin(vin))return error("Independent reference pin and VIN required");
    try{
        input catalogue{},capture{},stored{};
        const std::size_t capture_max=kind=="cf1"?static_cast<std::size_t>(CF1_MAX_BYTES):
            kind=="cl1"?static_cast<std::size_t>(CL1_MAX_CAPTURE):
            kind=="lj1"?cd::legacy::journal_max_bytes:
            (scj||ecp||application)?64u*1024u*1024u:cd::legacy::live_max_capture;
        if(!load_regular(catalogue_path,cd::catalogue::max_catalogue,&catalogue)||
            !load_regular(capture_path,capture_max,&capture)||!separate(&catalogue,&capture))
            return error("Separate bounded catalogue and original capture required");
        const auto ref=reference_stamp(reference_path);
        if(ref.digest!=pin||!ref.separate_from(catalogue)||!ref.separate_from(capture))
            return error("Reference digest mismatch or input alias");
        const auto parsed=cd::catalogue::parse_catalogue(
            {reinterpret_cast<const char*>(catalogue.bytes.get()),catalogue.length},
            kind=="cf1"?cd::catalogue::Mode::freeze:cd::catalogue::Mode::live,pin);
        const cd::catalogue::Bytes raw{capture.bytes.get(),capture.length};
        const auto projected=historical?cd::catalogue::project_historical_report(raw,vin,tx,rx,protocol,source,parsed,capture.digest,catalogue.digest,historical_v1):
            (scj||ecp||application)?cd::catalogue::project_can_recording(raw,vin,tx,rx,profile,parsed,capture.digest,catalogue.digest,application):
            kind=="cf1"?cd::catalogue::project_cf1(raw,vin,parsed,capture.digest,catalogue.digest,archive_binary):
            kind=="lj1"?cd::catalogue::project_lj1(raw,vin,protocol,source,parsed,capture.digest,catalogue.digest):
            legacy?cd::catalogue::project_llr1(raw,vin,protocol,source,parsed,capture.digest,catalogue.digest):
            cd::catalogue::project_cl1(raw,vin,parsed,capture.digest,catalogue.digest,archive_binary);
        const auto canonical=archive_binary?cd::catalogue::historical_binary_projection_report(parsed,projected):
            archive_report?cd::catalogue::historical_projection_report(parsed,projected,local_v1):
            csv?cd::catalogue::projection_csv(parsed,projected):cd::catalogue::report(parsed,projected);
        if(verify){
            const auto projection_limit=csv?cd::catalogue::max_catalogue_csv:cd::catalogue::max_projection;
            if(!load_regular(output,projection_limit,&stored)||!separate(&stored,&capture)||
                !separate(&stored,&catalogue)||!ref.separate_from(stored))
                return error("Separate original stored projection required");
            if(historical_v1){
                // Old JSON exports varied in whitespace and key order, but
                // every field, type and exact rational string must agree.
                const std::string_view saved(reinterpret_cast<const char*>(stored.bytes.get()),stored.length);
                if(cd::json::serialize(cd::json::parse(saved,projection_limit),projection_limit)!=
                    cd::json::serialize(cd::json::parse(canonical,projection_limit),projection_limit))
                    return error("Stored historical catalogue projection differs from replay");
            }else if(stored.length!=canonical.size()||memcmp(stored.bytes.get(),canonical.data(),canonical.size()))
                return error("Stored projection differs from independently replayed canonical native report");
            if(!recheck_input(output,projection_limit,stored))return error("Stored projection changed during verification");
        }
        if(!recheck_input(catalogue_path,cd::catalogue::max_catalogue,catalogue)||
            !recheck_input(capture_path,capture_max,capture)||!ref.same(reference_stamp(reference_path)))
            return error("Projection inputs changed");
        if(verify){
            if(!recheck_input(output,csv?cd::catalogue::max_catalogue_csv:cd::catalogue::max_projection,stored))
                return error("Saved projection changed before verification publication");
            using cd::json::Value;
            const auto text=[](std::string_view v){return Value{std::string(v)};};
            if(historical_v1){
                const auto result=cd::json::serialize(Value{Value::Object{
                    {"verified",Value{true}},{"independent_source_replay_performed",Value{true}},
                    {"projection_schema",text(archive_binary?(kind=="cf1"?
                        "camarodiag-j1979-native-freeze-catalogue-projection-v1":"camarodiag-j1979-native-catalogue-projection-v1"):
                        local_v1?"camarodiag-j1979-catalogue-local-projection-v1":"camarodiag-j1979-catalogue-projection-v1")},
                    {"projection_sha256",text(stored.digest)},
                    {archive_binary?"source_capture_sha256":"source_report_sha256",text(capture.digest)},
                    {"catalogue_sha256",text(catalogue.digest)},{"normative_compliance_verified",Value{false}},
                    {"physical_vehicle_verified",Value{false}}
                }})+"\n";
                if(fwrite(result.data(),1,result.size(),stdout)!=result.size()||fflush(stdout)!=0)
                    return error("Historical catalogue verification stdout failed");
                return 0;
            }
            Value::Object fields{
                {"schema",text("camarodiag-j1979-catalogue-verification-linux-v1")},
                {"verified",Value{true}},
                {application?"source_report_sha256":"source_capture_sha256",text(projected.reconstructed_capture_sha256.empty()?
                    projected.source_sha256:projected.reconstructed_capture_sha256)},
                {"catalogue_sha256",text(catalogue.digest)},{"reference_sha256",text(ref.digest)},
                {"projection_sha256",text(stored.digest)},{"projection_format",text(csv?"CSV":"JSON")},
                {"normative_compliance_verified",Value{false}},{"physical_vehicle_verified",Value{false}},
                {"authenticated",Value{false}},{"permits_programming",Value{false}}
            };
            if(scj||ecp||application){
                fields.emplace("source_recording_kind",text(projected.transport_recording_kind));
                fields.emplace("raw_report_sha256",text(projected.raw_report_sha256));
                fields.emplace("transport_recipe_replayed",Value{!application});
                if(application){
                    fields.emplace("source_application_replay_verified",Value{true});
                    fields.emplace("native_capture_replayed",Value{false});
                    if(historical)fields.emplace("historical_transport_transcript_replayed",Value{projected.historical_transcript_replayed});
                }
            }
            if(kind=="lj1"){
                fields.emplace("source_journal_sha256",text(capture.digest));
                fields.emplace("journal_terminal_verified",Value{true});
                fields.emplace("reconstructed_capture_sha256",text(projected.reconstructed_capture_sha256));
            }
            const auto result=cd::json::serialize(Value{std::move(fields)})+"\n";
            if(!atomic_create(proof,result.data(),result.size()))return error("Projection proof destination unavailable");
        }else if(!atomic_create(output,canonical.data(),canonical.size()))return error("Projection destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}

// The historical v1 command line did not request a second independent CAN
// pair or legacy source. Reuse its original report scope and keep the old
// output schema distinct from the explicit-scope native evidence commands.
static int historical_catalogue_options(int argc,char** argv,bool verify,bool local,const char* binary_kind=nullptr){
    const char* catalogue=nullptr;const char* reference=nullptr;const char* pin=nullptr;
    const char* report=nullptr;const char* vin=nullptr;const char* output=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing historical catalogue option value");
        const char* value=argv[i++];
        const char** slot=nullptr;
        if(key=="--catalogue")slot=&catalogue;
        else if(key=="--reference")slot=&reference;
        else if(key=="--reference-sha256")slot=&pin;
        else if(key==(binary_kind?"--capture":"--report"))slot=&report;
        else if(key=="--vin")slot=&vin;
        else if(key==(verify?"--projection":"--output"))slot=&output;
        if(!slot||*slot)return error("Unknown or duplicate historical catalogue option");
        *slot=value;
    }
    if(!catalogue||!reference||!pin||!report||!vin||!output)
        return error("Historical catalogue projection requires catalogue, reference, pin, report, VIN and destination");
    const char* args[]{argv[0],argv[1],binary_kind?binary_kind:"historical-v1",catalogue,reference,pin,report,vin,output};
    char* forwarded[9]{};
    for(std::size_t i=0;i<9;++i)forwarded[i]=const_cast<char*>(args[i]);
    return catalogue_projection_cli(9,forwarded,verify,false,true,local);
}

class AdapterJournalOutput{
    int fd_{-1};
    const char* path_{};
    std::unique_ptr<cd::elmcan::EvidenceJournal> journal_;
public:
    AdapterJournalOutput()=default;
    AdapterJournalOutput(const AdapterJournalOutput&)=delete;
    AdapterJournalOutput& operator=(const AdapterJournalOutput&)=delete;
    ~AdapterJournalOutput(){if(fd_>=0)close(fd_);}
    void begin(const char* path,cd::elmcan::Scope scope,std::string_view vin,cd::elmcan::TraceOperation op){
        if(!path)return;
        if(journal_||fd_>=0)throw std::logic_error("Adapter journal already reserved");
        path_=path;
        fd_=open(path,O_RDWR|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);
        if(fd_<0||!sync_parent(path))throw std::runtime_error("Adapter journal reservation unavailable");
        journal_=std::make_unique<cd::elmcan::EvidenceJournal>(fd_,scope,vin,op);
    }
    cd::elmcan::EvidenceSink sink(){
        if(!journal_)return {};
        return [this](const cd::elmcan::Observation& row){journal_->append(row);};
    }
    void finish(const cd::elmcan::Trace& expected){
        if(!journal_)return;
        journal_->finish();journal_.reset();
        const bool closed=close(fd_)==0;fd_=-1;
        if(!closed)throw std::runtime_error("Adapter journal close failed");
        input raw{};
        if(!load_regular(path_,cd::elmcan::journal_max_bytes,&raw))
            throw std::runtime_error("Persisted adapter journal unavailable");
        const auto recovered=cd::elmcan::recover_trace({raw.bytes.get(),raw.length});
        if(recovered!=cd::elmcan::encode_trace(expected)||!recheck_input(path_,cd::elmcan::journal_max_bytes,raw))
            throw std::runtime_error("Persisted adapter journal differs from session");
    }
};
struct DirectMaintenanceOptions {
    cd::hostmaint::Scope scope{};
    const char* interface{},*directory{},*journal{},*output{},*adapter_capture{},*adapter_journal{},*baseline_output{};
    unsigned profile{},baud{38400};
    bool profile_set{},baud_set{};
    bool operation{},tx{},rx{},budget{},extended{},vin{},confirmed{},warning{};
    bool historical{},french{};
};
static bool parse_direct_maintenance(int argc,char** argv,DirectMaintenanceOptions& o,bool elm){
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--extended"||flag=="--confirm-physical-channel"||flag=="--acknowledge-maintenance-warning"){
            auto& seen=flag=="--extended"?o.extended:flag=="--confirm-physical-channel"?o.confirmed:o.warning;
            if(seen)return false;
            seen=true;continue;
        }
        if(i+1>=argc||!*argv[i+1]||argv[i+1][0]=='-')return false;
        const char* value=argv[++i];
        if(flag=="--operation"){
            if(o.operation)return false;
            o.operation=true;
            if(!strcmp(value,"clear"))o.scope.operation=cd::hostmaint::Scope::Operation::Clear;
            else if(!strcmp(value,"evap"))o.scope.operation=cd::hostmaint::Scope::Operation::Evap;
            else return false;
        }else if(flag=="--tx"||flag=="--rx"){
            auto& seen=flag=="--tx"?o.tx:o.rx;
            auto& id=flag=="--tx"?o.scope.tx:o.scope.rx;
            if(seen||!hex_uint32(value,&id))return false;
            seen=true;
        }else if(elm&&(flag=="--profile"||flag=="--baud")){
            auto& seen=flag=="--profile"?o.profile_set:o.baud_set;
            auto& dest=flag=="--profile"?o.profile:o.baud;
            if(seen||!decimal_uint32(value,&dest))return false;
            seen=true;
        }else if(flag=="--budget-ms"){
            if(o.budget||!decimal_uint32(value,&o.scope.budgetMs))return false;
            o.budget=true;
        }else if(flag=="--vin"){
            if(o.vin||!cf1_valid_vin(value))return false;
            o.vin=true;memcpy(o.scope.vin,value,17);
        }else{
            const char** slot=nullptr;
            if(flag==(elm?"--port":"--interface"))slot=&o.interface;
            else if(flag=="--journal-directory")slot=&o.directory;
            else if(flag=="--journal-name")slot=&o.journal;
            else if(flag=="--output")slot=&o.output;
            else if(flag=="--baseline-output")slot=&o.baseline_output;
            else if(elm&&flag=="--adapter-capture")slot=&o.adapter_capture;
            else if(elm&&flag=="--adapter-journal")slot=&o.adapter_journal;
            if(!slot||*slot)return false;
            *slot=value;
        }
    }
    o.scope.extended=o.extended;
    return o.operation&&o.tx&&o.rx&&o.budget&&o.vin&&o.confirmed&&o.warning&&o.directory&&o.journal&&
        o.output&&o.scope.valid()&&(elm?(o.interface&&o.profile_set&&
        cd::elmcan::Scope{o.profile,o.scope.tx,o.scope.rx}.valid()&&
        cd::elmcan::Scope{o.profile,o.scope.tx,o.scope.rx}.extended()==o.scope.extended):
        j1979_isotp_valid_interface(o.interface));
}
static int execute_direct_maintenance(const DirectMaintenanceOptions& o,bool elm){
    if(o.historical){
        try{
            namespace fs=std::filesystem;
            if(fs::symlink_status(o.output).type()!=fs::file_type::not_found||
               fs::symlink_status(o.directory).type()!=fs::file_type::not_found||
               (o.baseline_output&&fs::symlink_status(o.baseline_output).type()!=fs::file_type::not_found))
                return error("New report, baseline and maintenance directory required; review existing recovery evidence");
            if(!fs::is_directory(fs::path(o.output).has_parent_path()?fs::path(o.output).parent_path():fs::path(".")))
                return error("Report parent directory unavailable");
        }catch(const std::exception& e){return error(e.what());}
    }
    if(o.baseline_output){
        try{
            namespace fs=std::filesystem;
            const auto baseline=fs::weakly_canonical(o.baseline_output);
            const auto journal=fs::path(o.directory)/o.journal;
            const auto recovery=fs::path(o.directory)/"RECOVERY_REQUIRED";
            if(fs::symlink_status(o.baseline_output).type()!=fs::file_type::not_found||
               baseline==fs::weakly_canonical(o.output)||baseline==fs::weakly_canonical(journal)||
               baseline==fs::weakly_canonical(recovery)||
               (o.adapter_capture&&baseline==fs::weakly_canonical(o.adapter_capture))||
               (o.adapter_journal&&baseline==fs::weakly_canonical(o.adapter_journal)))
                return error("Separate new baseline export required");
        }catch(const std::exception& e){return error(e.what());}
    }
    if(!isatty(STDIN_FILENO))return error("Interactive local approval required");
    if(o.historical){
        const auto answer=[](std::string_view expected){
            char line[128]{};
            if(!fgets(line,sizeof(line),stdin))return false;
            std::string_view value(line);
            if(value.empty()||value.back()!='\n')return false;
            const auto start=value.find_first_not_of(" \t\r\n");
            if(start==value.npos)return false;
            value=value.substr(start,value.find_last_not_of(" \t\r\n")-start+1);
            if(value.size()!=expected.size())return false;
            for(size_t i=0;i<value.size();++i){
                const char c=value[i]>='a'&&value[i]<='z'?char(value[i]-'a'+'A'):value[i];
                if(c!=expected[i])return false;
            }
            return true;
        };
        if(o.scope.operation==cd::hostmaint::Scope::Operation::Clear)
            fputs(o.french?"Effacement des défauts antipollution, trames figées et états de préparation. ":
                "Clearing emissions DTCs erases freeze frames and readiness data. ",stderr);
        else fputs(o.french?"Préparation EVAP uniquement, pas de test de fuite. ":
            "EVAP preparation only, not a leak test. ",stderr);
        fputs(o.french?"Véhicule autorisé immobilisé, moteur arrêté, local ventilé, conditions constructeur vérifiées. OK : ":
            "Authorized stationary vehicle, engine stopped, ventilated area, manufacturer conditions verified. Type OK: ",stderr);
        fflush(stderr);
        if(!answer("OK"))return error("Consent refused");
        fprintf(stderr,o.french?"Confirmer %.*s %X/%X ? OUI/NON : ":"Confirm %.*s %X/%X? YES/NO: ",
            17,reinterpret_cast<const char*>(o.scope.vin),o.scope.tx,o.scope.rx);
        fflush(stderr);
        if(!answer(o.french?"OUI":"YES"))return error("Consent refused");
        // A shared, private evidence directory prevents an implicit new
        // report name from bypassing the outstanding recovery marker.
        if(mkdir(o.directory,0700)||!sync_parent(o.directory))
            return error("Private maintenance directory unavailable; review existing evidence");
    }else{
        fputs("WARNING: clearing DTCs erases diagnostic data and readiness; EVAP is an active test. "
            "Use only an authorized stationary vehicle with manufacturer conditions verified. "
            "Local descriptor closure is not proof of physical transceiver shutdown. "
            "The recovery marker requires review; never retry automatically. Type AUTHORIZE MAINTENANCE: ",stderr);
        char answer[64]{};
        if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"AUTHORIZE MAINTENANCE\n"))return error("Consent refused");
    }
    struct Output{int fd;~Output(){if(fd>=0)close(fd);}} out{
        open(o.output,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600)};
    if(out.fd<0||!sync_parent(o.output))return error("Report destination unavailable");
    const auto started=o.historical?network_utc_label():std::string{};
    if(o.historical&&started.empty())return error("Cannot establish maintenance start time");
    Output trace_out{o.adapter_capture?open(o.adapter_capture,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600):-1};
    if(o.adapter_capture&&(trace_out.fd<0||!sync_parent(o.adapter_capture)))return error("Adapter trace destination unavailable");
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    cd::hostmaint::Result r{};r.evidence.scope=o.scope;r.elm_transport=elm;
    std::vector<cd::elmcan::Observation> adapter;
    AdapterJournalOutput journal;
    const auto decorate=[&](std::string report){
        if(!o.historical)return report;
        auto fields=cd::json::parse(report).object();
        fields["interface"]=cd::json::Value{std::string(o.interface)};
        fields["started_at_utc"]=cd::json::Value{started};
        const auto finished=network_utc_label();
        if(finished.empty())throw std::runtime_error("Cannot establish maintenance report time");
        fields["finished_at_utc"]=cd::json::Value{finished};
        fields["journal_path"]=cd::json::Value{std::string(o.directory)+"/"+o.journal};
        return cd::json::serialize(cd::json::Value{std::move(fields)})+"\n";
    };
    cd::hostmaint::BaselineSink baseline;
    if(o.baseline_output)baseline=[&](const cd::hostmaint::Campaign::Evidence& evidence){
        if(legacy_cancelled)return false;
        const auto report=decorate(cd::hostmaint::baseline_report(evidence));
        const auto bytes=std::span(reinterpret_cast<const unsigned char*>(report.data()),report.size());
        return cd::evidenceio::create_new(o.baseline_output,bytes)&&!legacy_cancelled;
    };
    try{
        if(!signals.term)throw std::runtime_error("SIGNAL_HANDLERS_UNAVAILABLE");
        if(elm){
            journal.begin(o.adapter_journal,{o.profile,o.scope.tx,o.scope.rx},{reinterpret_cast<const char*>(o.scope.vin),17},cd::elmcan::TraceOperation::maintenance);
            const auto current=[](){return legacy_cancelled==0;};
            auto link=cd::legacy::serial_link(o.interface,o.baud,current);
            auto result=cd::hostmaint::run_elm(o.scope,{o.profile,o.scope.tx,o.scope.rx},*link,current,
                o.directory,o.journal,true,true,journal.sink(),baseline);
            r=std::move(result.result);adapter=std::move(result.observations);
        }else r=cd::hostmaint::run_socket(o.scope,o.interface,o.directory,o.journal,true,true,&legacy_cancelled,baseline);
    }catch(const std::exception& e){r.error=e.what();}
    try{
        std::string digest,replay;
        const std::string vin_text(reinterpret_cast<const char*>(o.scope.vin),17);
        const cd::elmcan::Trace trace{{o.profile,o.scope.tx,o.scope.rx},vin_text,cd::elmcan::TraceOperation::maintenance,adapter};
        journal.finish(trace);
        if(o.adapter_capture){
            const auto bytes=cd::elmcan::encode_trace(trace);
            if(!write_owned_file(trace_out.fd,bytes.data(),bytes.size()))return error("Adapter trace persistence failed; recovery marker retained");
        }
        if(r.journal_created){
            const auto path=std::string(o.directory)+"/"+o.journal;
            const std::string vin(reinterpret_cast<const char*>(o.scope.vin),17);
            input raw{};
            if(load_regular(path.c_str(),cd::cm1::max_journal,&raw)){
                digest=raw.digest;
                try{
                    const auto evidence=cd::cm1::inspect({raw.bytes.get(),raw.length},vin,!r.evidence.terminalPersisted);
                    const cd::cm1::Scope expected{static_cast<unsigned>(o.scope.operation),o.scope.extended,o.scope.tx,o.scope.rx,o.scope.budgetMs,vin};
                    if(evidence.scope!=expected||!recheck_input(path.c_str(),cd::cm1::max_journal,raw))
                        throw std::runtime_error("JOURNAL_SCOPE_OR_BYTES_CHANGED");
                    if(r.evidence.terminalPersisted){
                        const auto& summary=r.evidence.summary;
                        if(!evidence.terminal||evidence.terminal->outcome!=static_cast<unsigned>(summary.outcome)||
                            evidence.terminal->reason!=static_cast<unsigned>(summary.reason)||
                            evidence.terminal->count!=r.evidence.count)
                            throw std::runtime_error("LIVE_AND_REPLAY_OUTCOME_DIFFER");
                    }
                    if(elm&&evidence.terminal&&r.evidence.summary.acknowledged)
                        (void)cd::elmcan::correlate_maintenance(trace,evidence);
                    replay=cd::cm1::report(evidence,digest);
                }catch(const std::exception& e){r.recovery_latched=true;r.error=e.what();}
            }else{r.recovery_latched=true;r.error="JOURNAL_MISSING_OR_EMPTY";}
        }
        auto json=decorate(cd::hostmaint::report(r,digest,replay));
        if(elm)json=cd::elmcan::report({o.profile,o.scope.tx,o.scope.rx},
            {reinterpret_cast<const char*>(o.scope.vin),17},"MAINTENANCE",json,adapter,r.error,
            r.error.empty()&&!r.recovery_latched&&r.evidence.terminalPersisted&&!replay.empty()&&r.evidence.summary.acknowledged&&
            r.evidence.summary.reason==cd::hostmaint::Campaign::Reason::None);
        if(!write_owned_file(out.fd,json.data(),json.size())||!sync_parent(o.output))
            return error("Report persistence failed; recovery marker retained");
        using Outcome=cd::hostmaint::Campaign::Outcome;
        if(o.historical){
            const auto fields=cd::json::parse(json);
            cd::json::Value::Object summary;
            summary["outcome"]=r.evidence.summary.outcome==Outcome::AcknowledgedEvap?
                cd::json::Value{std::string("ACKNOWLEDGED")}:fields.at("outcome");
            summary["reason"]=fields.at("reason");
            summary["acknowledged"]=fields.at("acknowledged");
            summary["monitor_completion_verified"]=cd::json::Value{false};
            const auto line=cd::json::serialize(cd::json::Value{std::move(summary)})+"\n";
            if(fputs(line.c_str(),stdout)==EOF||fflush(stdout))return error("Report persisted but stdout failed");
        }
        return r.error.empty()&&!r.recovery_latched&&r.evidence.terminalPersisted&&!replay.empty()&&
            (r.evidence.summary.outcome==Outcome::AcknowledgedReadback||
             r.evidence.summary.outcome==Outcome::AcknowledgedEvap)&&
            r.evidence.summary.reason==cd::hostmaint::Campaign::Reason::None?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int direct_maintenance_cli(int argc,char** argv,bool elm=false){
    DirectMaintenanceOptions o;
    if(!parse_direct_maintenance(argc,argv,o,elm))
        return error("Dedicated primary ECM, private journal directory, VIN and explicit maintenance authorization required");
    return execute_direct_maintenance(o,elm);
}
static int historical_direct_maintenance_cli(int argc,char** argv,bool clear,int first=2){
    DirectMaintenanceOptions o;
    o.historical=true;
    o.scope.operation=clear?cd::hostmaint::Scope::Operation::Clear:cd::hostmaint::Scope::Operation::Evap;
    o.scope.budgetMs=60000;
    for(int i=first;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--help"||flag=="-h"){
            if(argc!=first+1)return error("Unexpected argument with help");
            printf("%s --interface CAN --tx ID --rx ID --vin VIN --output NEW.json [--fr]\n"
                "Interactive OK then YES/OUI. A private .camarodiag-maintenance directory in the output parent retains CM/1 and recovery evidence.\n"
                "Native report schema; no automatic retry. Mode 04 also writes NEW.json.baseline.json.\n",first==1?argv[0]:argv[1]);
            return 0;
        }
        if(flag=="--fr"){if(o.french)return error("Duplicate language option");o.french=true;continue;}
        if(i+1>=argc||!*argv[i+1]||argv[i+1][0]=='-')return error("Missing maintenance option value");
        const char* value=argv[++i];
        if(flag=="--tx"||flag=="--rx"){
            auto& seen=flag=="--tx"?o.tx:o.rx;
            auto& id=flag=="--tx"?o.scope.tx:o.scope.rx;
            if(seen||!hex_uint32(value,&id))return error("Invalid or duplicate CAN identifier");
            seen=true;
        }else if(flag=="--vin"){
            if(o.vin||!cf1_valid_vin(value))return error("Invalid or duplicate VIN");
            o.vin=true;memcpy(o.scope.vin,value,17);
        }else if(flag=="--interface"&&!o.interface)o.interface=value;
        else if(flag=="--output"&&!o.output)o.output=value;
        else return error("Unexpected or duplicate maintenance option");
    }
    o.scope.extended=o.scope.tx>0x7ff;
    if(!o.tx||!o.rx||!o.vin||!o.output||!o.interface||!j1979_isotp_valid_interface(o.interface)||!o.scope.valid())
        return error("Primary physical ECM, interface, VIN and new report required");
    try{
        const std::filesystem::path target(o.output);
        const auto parent=target.has_parent_path()?target.parent_path():std::filesystem::path(".");
        const auto directory=(parent/".camarodiag-maintenance").string();
        const auto baseline=std::string(o.output)+".baseline.json";
        if(target.filename().empty()||std::filesystem::weakly_canonical(target)==std::filesystem::weakly_canonical(directory))
            return error("Report must be distinct from the private maintenance directory");
        if(!cd::json::valid_text(o.interface,1024)||!cd::json::valid_text(directory,4096))
            return error("Invalid maintenance path or interface label");
        o.directory=directory.c_str();o.journal="session.cm";
        o.baseline_output=clear?baseline.c_str():nullptr;
        return execute_direct_maintenance(o,false);
    }catch(const std::exception& e){return error(e.what());}
}

struct ElmCanOptions{
    cd::elmcan::Scope scope;
    const char* port{},*vin{},*output{},*adapter_capture{},*adapter_journal{},*campaign_capture{};
    const char* native_report{},*projection{},*csv{};
    unsigned baud{38400},budget{180000},cycles{30},interval{1000};
    std::vector<uint8_t> pids;
    bool profile{},tx{},rx{},confirmed{},baud_set{},budget_set{},cycles_set{},interval_set{},quiet{},raw_only{};
};
static bool parse_elm_can(int argc,char** argv,ElmCanOptions& o,bool live){
    for(int i=2;i<argc;++i){
        std::string_view flag=argv[i];
        if(flag=="--raw-only"&&live){
            if(o.raw_only)return false;
            o.raw_only=true;continue;
        }
        if(flag=="--quiet"&&live){
            if(o.quiet)return false;
            o.quiet=true;continue;
        }
        if(flag=="--confirm-physical-channel"){
            if(o.confirmed)return false;
            o.confirmed=true;continue;
        }
        if(i+1>=argc||!*argv[i+1]||argv[i+1][0]=='-')return false;
        const char* value=argv[++i];
        if(flag=="--tx"||flag=="--rx"){
            auto& seen=flag=="--tx"?o.tx:o.rx;
            auto& id=flag=="--tx"?o.scope.tx:o.scope.rx;
            if(seen||!hex_uint32(value,&id))return false;
            seen=true;
        }else if(flag=="--pid"&&live){
            uint32_t pid=0;
            if(o.pids.size()>=J1979_LIVE_MAX_PIDS||!hex_uint32(value,&pid)||!pid||pid>255||pid%32==0||
                std::find(o.pids.begin(),o.pids.end(),pid)!=o.pids.end())return false;
            o.pids.push_back(static_cast<uint8_t>(pid));
        }else if(flag=="--profile"||flag=="--baud"||flag=="--budget-ms"||
                 (live&&(flag=="--cycles"||flag=="--interval-ms"||flag=="--interval"||flag=="--budget"))){
            bool* seen=nullptr;unsigned* dest=nullptr;
            if(flag=="--profile"){seen=&o.profile;dest=&o.scope.profile;}
            else if(flag=="--baud"){seen=&o.baud_set;dest=&o.baud;}
            else if(flag=="--budget-ms"||flag=="--budget"){seen=&o.budget_set;dest=&o.budget;}
            else if(flag=="--cycles"){seen=&o.cycles_set;dest=&o.cycles;}
            else{seen=&o.interval_set;dest=&o.interval;}
            uint32_t n=0;if(*seen||((flag=="--interval"||flag=="--budget")?
                !cd::liveoptions::seconds_ms(value,n):!decimal_uint32(value,&n)))return false;
            *seen=true;*dest=n;
        }else{
            const char** dest=nullptr;
            if(flag=="--port")dest=&o.port;
            else if(flag=="--vin")dest=&o.vin;
            else if(flag=="--output")dest=&o.output;
            else if(flag=="--adapter-capture")dest=&o.adapter_capture;
            else if(flag=="--adapter-journal")dest=&o.adapter_journal;
            else if(flag=="--campaign-capture")dest=&o.campaign_capture;
            else if(live&&flag=="--native-report-output")dest=&o.native_report;
            else if(live&&flag=="--projection-output")dest=&o.projection;
            else if(live&&flag=="--csv")dest=&o.csv;
            if(!dest||*dest)return false;
            *dest=value;
        }
    }
    if((o.projection||o.csv)&&!o.native_report)return false;
    if(o.raw_only&&o.projection)return false;
    if(o.native_report&&(!o.campaign_capture||!o.adapter_journal))return false;
    const std::array<const char*,7> destinations{o.output,o.adapter_capture,o.adapter_journal,
        o.campaign_capture,o.native_report,o.projection,o.csv};
    for(std::size_t i=0;i<destinations.size();++i)
        for(std::size_t j=i+1;j<destinations.size();++j)
            if(destinations[i]&&destinations[j]&&!strcmp(destinations[i],destinations[j]))return false;
    return o.profile&&o.tx&&o.rx&&o.confirmed&&o.port&&o.vin&&cf1_valid_vin(o.vin)&&o.output&&o.scope.valid()&&
        o.budget>=1000&&o.budget<=600000&&(!live||(!o.pids.empty()&&o.cycles>=1&&o.cycles<=1000&&
        o.interval>=100&&o.interval<=60000&&o.pids.size()*o.cycles<=J1979_LIVE_MAX_SAMPLES));
}
static int elm_can_cli(int argc,char** argv,bool live){
    ElmCanOptions o;
    if(!parse_elm_can(argc,argv,o,live))return error("Explicit fixed ELM CAN profile, port, physical ECU, VIN and output required");
    if(!isatty(STDIN_FILENO))return error("Interactive local consent required");
    fputs("Confirm dedicated ELM adapter, documented physical ECU and stationary vehicle. Read only. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    struct File{int fd;~File(){if(fd>=0)close(fd);}} out{open(o.output,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600)};
    if(out.fd<0)return error("ELM CAN report destination unavailable");
    File trace_out{o.adapter_capture?open(o.adapter_capture,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600):-1};
    if(o.adapter_capture&&(trace_out.fd<0||!sync_parent(o.adapter_capture)))return error("Adapter transcript destination unavailable");
    File campaign_out{o.campaign_capture?open(o.campaign_capture,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600):-1};
    if(o.campaign_capture&&(campaign_out.fd<0||!sync_parent(o.campaign_capture)))return error("Campaign capture destination unavailable");
    std::unique_ptr<cd::liveexport::Destination> raw_output,projection,csv;
    try{
        raw_output=std::make_unique<cd::liveexport::Destination>(o.native_report);
        projection=std::make_unique<cd::liveexport::Destination>(o.projection);
        csv=std::make_unique<cd::liveexport::Destination>(o.csv);
    }catch(const std::exception& e){return error(e.what());}
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    std::unique_ptr<cd::legacy::Link> link;
    std::unique_ptr<cd::elmcan::Session> session;
    std::string native_report,reason,campaign_digest;
    AdapterJournalOutput journal;
    bool completed=false;
    try{
        if(!signals.term)throw std::runtime_error("SIGNAL_HANDLERS_UNAVAILABLE");
        const auto current=[](){return legacy_cancelled==0;};
        journal.begin(o.adapter_journal,o.scope,o.vin,live?cd::elmcan::TraceOperation::live:cd::elmcan::TraceOperation::scan);
        link=cd::legacy::serial_link(o.port,o.baud,current);
        session=std::make_unique<cd::elmcan::Session>(*link,o.scope,current,journal.sink());
        session->configure();
        const cd::elmcan::CampaignPlan plan{o.scope,o.vin,o.port,
            live?cd::elmcan::TraceOperation::live:cd::elmcan::TraceOperation::scan,
            o.budget,live?o.cycles:0,live?o.interval:0,live?o.pids:cd::elmcan::Data{},o.raw_only};
        cd::elmcan::CampaignCapture captured;
        auto result=cd::elmcan::record_campaign(*session,plan,cd::legacy::monotonic_ms,[&](unsigned ms){
            timespec delay{static_cast<time_t>(ms/1000),static_cast<long>((ms%1000)*1000000)};
            while(nanosleep(&delay,&delay)){
                if(errno!=EINTR||!current())return false;
            }
            return current();
        },captured,live&&!o.quiet?cd::liveoptions::show_sample:nullptr);
        if(o.campaign_capture){
            const auto bytes=cd::elmcan::encode_campaign(captured);
            if(!write_owned_file(campaign_out.fd,bytes.data(),bytes.size()))
                throw std::runtime_error("Campaign capture persistence failed");
            input persisted{};
            if(!load_regular(o.campaign_capture,cd::elmcan::campaign_max_bytes,&persisted)||
                persisted.length!=bytes.size()||memcmp(persisted.bytes.get(),bytes.data(),bytes.size()))
                throw std::runtime_error("Campaign capture readback differs");
            const auto replay=cd::elmcan::replay_campaign(cd::elmcan::decode_campaign({persisted.bytes.get(),persisted.length}));
            if(replay.native_report!=result.native_report||!recheck_input(o.campaign_capture,cd::elmcan::campaign_max_bytes,persisted))
                throw std::runtime_error("Persisted campaign replay differs");
            campaign_digest=persisted.digest;
        }
        native_report=std::move(result.native_report);reason=std::move(result.stop);completed=result.completed;
    }catch(const std::exception& e){reason=e.what();completed=false;}
    if(legacy_cancelled){completed=false;reason="CANCELLED";}
    try{
        const std::span<const cd::elmcan::Observation> evidence=session?
            std::span<const cd::elmcan::Observation>(session->evidence()):std::span<const cd::elmcan::Observation>{};
        const cd::elmcan::Trace trace{o.scope,o.vin,live?cd::elmcan::TraceOperation::live:cd::elmcan::TraceOperation::scan,
            std::vector<cd::elmcan::Observation>(evidence.begin(),evidence.end())};
        journal.finish(trace);
        const auto replay=cd::elmcan::replay_trace(trace);
        if(completed&&(!replay.configured||replay.terminal_fault))return error("Adapter raw evidence does not support completion");
        if(o.adapter_capture){
            const auto bytes=cd::elmcan::encode_trace(trace);
            if(!write_owned_file(trace_out.fd,bytes.data(),bytes.size()))return error("Adapter transcript persistence failed");
        }
        const auto json=cd::elmcan::report(o.scope,o.vin,live?"LIVE":"SCAN",native_report,evidence,reason,completed);
        if(!write_owned_file(out.fd,json.data(),json.size())||!sync_parent(o.output))return error("ELM CAN report persistence failed");
        // Release the serial channel before any offline interpretation.
        session.reset();link.reset();
        if(raw_output->requested()){
            if(native_report.empty())return error("No replayed ELM live report available");
            raw_output->persist(native_report);
            if(projection->requested()||csv->requested()){
                if(campaign_digest.empty())return error("No independently replayed ECP capture available");
                File original{open(o.campaign_capture,O_RDONLY|O_NOFOLLOW|O_CLOEXEC)};
                if(original.fd<0)return error("Persisted ECP capture unavailable");
                const auto exported=cd::liveexport::publish_recorded(original.fd,o.campaign_capture,
                    cd::network::history::LiveEvidenceKind::elm_campaign,campaign_digest,
                    raw_output->descriptor(),raw_output->path(),native_report,
                    {o.scope.tx,o.scope.rx},o.vin,o.scope.profile,*projection,*csv,o.raw_only);
                completed=completed&&exported.complete;
                fprintf(stderr,"J1979 ELM live export: %zu samples, source SHA-256 %s, %s\n",
                    exported.samples,exported.source_sha256.c_str(),exported.complete?"complete":"incomplete");
            }
        }
        return completed?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int socket_freeze_cli(int argc,char** argv){
    capture_options o{};
    if(!parse_capture_options(argc,argv,&o,true))return error("Explicit physical SocketCAN, VIN, frame list and output required");
    std::string automatic_capture,automatic_native;
    if(o.compatibility){
        if(!o.capture){automatic_capture=std::string(o.report)+".cf";o.capture=automatic_capture.c_str();}
        if(!o.historical){o.historical=o.report;automatic_native=std::string(o.report)+".native.json";o.report=automatic_native.c_str();}
    }
    const std::array<const char*,3> paths{o.capture,o.report,o.historical};
    for(std::size_t i=0;i<paths.size();++i)for(std::size_t j=i+1;j<paths.size();++j)
        if(paths[i]&&paths[j]&&!strcmp(paths[i],paths[j]))return error("Freeze capture and report destinations must differ");
    if(!isatty(STDIN_FILENO))return error("Interactive local consent required");
    fputs("Confirm dedicated SocketCAN interface and documented stationary vehicle. Read-only Mode 02. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    std::unique_ptr<cd::liveexport::Destination> capture,report,historical;
    try{
        capture=std::make_unique<cd::liveexport::Destination>(o.capture);
        report=std::make_unique<cd::liveexport::Destination>(o.report);
        historical=std::make_unique<cd::liveexport::Destination>(o.historical);
    }catch(const std::exception& e){return error(e.what());}
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    try{
        if(!signals.term)return error("Signal handlers unavailable");
        cd::network::history::FreezeHostMetadata host{o.port,"native-cxx20",network_utc_label(),{},{}};
        if(historical->requested()&&host.started_at_utc.empty())return error("UTC clock unavailable");
        const auto result=cd::hostfreeze::run_socket(o.plan,o.port,capture->descriptor(),&legacy_cancelled);
        host.finished_at_utc=network_utc_label();
        if(fsync(capture->descriptor())||!result.capture_started)return error("CF/1 capture incomplete or unavailable");
        input raw{},again{};
        if(!load_regular(o.capture,CF1_MAX_BYTES,&raw))return error("No persisted CF/1 evidence");
        struct Evidence{cf1_evidence value{};~Evidence(){cf1_evidence_free(&value);}} e;
        char failure[256]{};
        const int status=result.terminal_written?
            cf1_inspect_complete(raw.bytes.get(),raw.length,o.plan.vin,&e.value,failure,sizeof(failure)):
            cf1_inspect_prefix(raw.bytes.get(),raw.length,o.plan.vin,&e.value,failure,sizeof(failure));
        if(status)return error(failure);
        const auto& p=e.value.plan;
        if(p.tx!=o.plan.tx||p.rx!=o.plan.rx||p.extended!=o.plan.extended||p.budget_ms!=o.plan.budget_ms||
            p.frame_count!=o.plan.frame_count||p.pid_count!=o.plan.pid_count||
            memcmp(p.frames,o.plan.frames,p.frame_count)||memcmp(p.pids,o.plan.pids,p.pid_count))
            return error("Replayed CF/1 scope differs from approved plan");
        if(!load_regular(o.capture,CF1_MAX_BYTES,&again)||!same_input(&raw,&again))
            return error("Persisted CF/1 capture changed");
        json_writer writer{65536};
        writer.bytes.reset(new (std::nothrow) char[writer.capacity]{});
        if(!writer.bytes)return error("Report allocation failed");
        // Canonical offline report: never claim USB authentication for a
        // local SocketCAN recording. Existing verification command applies.
        if(result.terminal_written)write_complete(&writer,&e.value,raw.digest,false,false,false);
        else write_prefix(&writer,&e.value,raw.digest);
        if(writer.failed)return error("CF/1 report serialization failed");
        const auto source=std::string_view(reinterpret_cast<const char*>(raw.bytes.get()),raw.length);
        const auto native=std::string_view(writer.bytes.get(),writer.used);
        capture->check_preserved(source);report->persist(native);capture->check_preserved(source);
        const bool complete=result.terminal_written&&e.value.execution_completed&&result.summary.allFramesStable&&!legacy_cancelled;
        if(historical->requested()){
            using V=cd::json::Value;
            V application;
            if(legacy_cancelled)host.transport_problem="CANCELLED";
            if(result.terminal_written)
                application=cd::network::history::historical_socket_freeze({raw.bytes.get(),raw.length},{p.tx,p.rx},p.vin,host);
            else if(!result.transport_opened&&!e.value.observation_count){
                if(host.transport_problem.empty())host.transport_problem="TRANSPORT_ERROR";
                const cd::legacy::FreezePlan selected{p.vin,{p.frames,p.frames+p.frame_count},
                    {p.pids,p.pids+p.pid_count},p.budget_ms};
                const auto failure=cd::network::history::historical_freeze_startup_failure(selected,legacy_cancelled!=0);
                application=cd::network::history::historical_socket_freeze_report(failure,{p.tx,p.rx},host);
            }else{
                // Preserve the acquired result after a local close or
                // terminal-write failure only when every required observation
                // is independently present. The outer execution remains false.
                if(host.transport_problem.empty())host.transport_problem="TRANSPORT_ERROR";
                application=cd::network::history::historical_socket_freeze_prefix(
                    {raw.bytes.get(),raw.length},{p.tx,p.rx},p.vin,host);
            }
            const auto payload=cd::json::serialize(application,64u*1024u*1024u-1)+"\n";
            capture->check_preserved(source);report->check_preserved(native);
            historical->persist(payload);
            capture->check_preserved(source);report->check_preserved(native);
            if(o.compatibility){
                const auto& body=application.at("result");
                const auto summary=cd::json::serialize(V{V::Object{
                    {"completed",application.at("execution_completed")},
                    {"all_frames_stable",body.at("all_frames_stable")},
                    {"frames",V{cd::json::Integer{std::to_string(body.at("frames").array().size())}}},
                    {"stop_reason",body.at("stop_reason")},{"transport_problem",application.at("transport_problem")}
                }})+"\n";
                if(fwrite(summary.data(),1,summary.size(),stdout)!=summary.size()||fflush(stdout)!=0)
                    return error("Freeze report persisted but summary stdout failed");
            }
        }
        return complete?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int elm_freeze_cli(int argc,char** argv){
    capture_options o{};
    unsigned profile=0,baud=38400;
    bool profile_set=false,baud_set=false;
    const char* adapter_path=nullptr,*journal_path=nullptr;
    std::vector<char*> args{argv[0],argv[1]};
    // Consume the two adapter options; the common parser handles all
    // physical scope and capture options without replacing the serial path.
    for(int i=2;i<argc;++i){
        const std::string_view flag=argv[i];
        if(flag=="--adapter-capture"||flag=="--adapter-journal"){
            auto& path=flag=="--adapter-capture"?adapter_path:journal_path;
            if(path||i+1>=argc||!*argv[i+1]||argv[i+1][0]=='-')return error("Invalid adapter evidence destination");
            path=argv[++i];continue;
        }
        if(flag=="--profile"||flag=="--baud"){
            auto& seen=flag=="--profile"?profile_set:baud_set;
            auto& dest=flag=="--profile"?profile:baud;
            if(seen||i+1>=argc||!decimal_uint32(argv[++i],&dest))return error("Invalid fixed ELM profile or baud");
            seen=true;continue;
        }
        args.push_back(argv[i]);
        if(flag!="--extended"&&flag!="--confirm-physical-channel"){
            if(i+1>=argc)return error("Missing freeze option value");
            args.push_back(argv[++i]);
        }
    }
    if(!profile_set||!parse_capture_options(static_cast<int>(args.size()),args.data(),&o,true,true))
        return error("Explicit fixed ELM profile, serial port, VIN, frames and output required");
    const char* port=o.port;
    const cd::elmcan::Scope target{profile,o.plan.tx,o.plan.rx};
    if(!target.valid()||target.extended()!=o.plan.extended)return error("CAN profile and addressing disagree");
    if(!isatty(STDIN_FILENO))return error("Interactive local consent required");
    fputs("Confirm dedicated ELM CAN serial adapter and documented stationary vehicle. Read-only Mode 02. Type yes: ",stderr);
    char answer[16]{};
    if(!fgets(answer,sizeof(answer),stdin)||strcmp(answer,"yes\n"))return error("Consent refused");
    struct File{int fd;~File(){if(fd>=0)close(fd);}};
    File capture{open(o.capture,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600)};
    if(capture.fd<0)return error("Capture destination unavailable");
    File report{open(o.report,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600)};
    if(report.fd<0)return error("Report destination unavailable");
    File adapter{adapter_path?open(adapter_path,O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600):-1};
    if(adapter_path&&(adapter.fd<0||!sync_parent(adapter_path)))return error("Adapter transcript destination unavailable");
    if(!sync_parent(o.capture)||!sync_parent(o.report))return error("Output reservation not durable");
    legacy_cancelled=0;
    struct Signals{
        struct sigaction oldint{},oldterm{};
        bool intr{},term{};
        Signals(){
            struct sigaction act{};act.sa_handler=legacy_signal;sigemptyset(&act.sa_mask);
            intr=sigaction(SIGINT,&act,&oldint)==0;
            term=intr&&sigaction(SIGTERM,&act,&oldterm)==0;
        }
        ~Signals(){if(term)sigaction(SIGTERM,&oldterm,nullptr);if(intr)sigaction(SIGINT,&oldint,nullptr);}
    } signals;
    try{
        if(!signals.term)return error("Signal handlers unavailable");
        const auto current=[](){return legacy_cancelled==0;};
        AdapterJournalOutput journal;
        journal.begin(journal_path,target,o.plan.vin,cd::elmcan::TraceOperation::freeze);
        auto serial=cd::legacy::serial_link(port,baud,current);
        const auto acquired=cd::hostfreeze::run_elm(o.plan,target,*serial,current,capture.fd,journal.sink());
        serial.reset();
        const auto& result=acquired.capture;
        const cd::elmcan::Trace trace{target,o.plan.vin,cd::elmcan::TraceOperation::freeze,acquired.observations};
        journal.finish(trace);
        if(adapter_path){
            const auto bytes=cd::elmcan::encode_trace(trace);
            if(!write_owned_file(adapter.fd,bytes.data(),bytes.size()))return error("Adapter transcript persistence failed");
        }
        const bool synced=fsync(capture.fd)==0;
        const bool closed=close(capture.fd)==0;capture.fd=-1;
        if(!synced||!closed||!result.capture_started)return error("CF/1 capture incomplete or unavailable");
        input raw{},again{};
        if(!load_regular(o.capture,CF1_MAX_BYTES,&raw))return error("No persisted CF/1 evidence");
        struct Evidence{cf1_evidence value{};~Evidence(){cf1_evidence_free(&value);}} e;
        char failure[256]{};
        const int status=result.terminal_written?
            cf1_inspect_complete(raw.bytes.get(),raw.length,o.plan.vin,&e.value,failure,sizeof(failure)):
            cf1_inspect_prefix(raw.bytes.get(),raw.length,o.plan.vin,&e.value,failure,sizeof(failure));
        if(status)return error(failure);
        if(result.terminal_written&&e.value.execution_completed)(void)cd::elmcan::correlate_freeze(trace,e.value);
        const auto& p=e.value.plan;
        if(p.tx!=o.plan.tx||p.rx!=o.plan.rx||p.extended!=o.plan.extended||p.budget_ms!=o.plan.budget_ms||
            p.frame_count!=o.plan.frame_count||p.pid_count!=o.plan.pid_count||
            memcmp(p.frames,o.plan.frames,p.frame_count)||memcmp(p.pids,o.plan.pids,p.pid_count))
            return error("Replayed CF/1 scope differs from approved plan");
        if(!load_regular(o.capture,CF1_MAX_BYTES,&again)||!same_input(&raw,&again))
            return error("Persisted CF/1 capture changed");
        json_writer writer{65536};
        writer.bytes.reset(new (std::nothrow) char[writer.capacity]{});
        if(!writer.bytes)return error("Report allocation failed");
        // Canonical offline report: never claim USB authentication for a
        // local SocketCAN recording. Existing verification command applies.
        if(result.terminal_written)write_complete(&writer,&e.value,raw.digest,false,false,false);
        else write_prefix(&writer,&e.value,raw.digest);
        if(writer.failed)return error("CF/1 report not serialized");
        const bool completed=result.terminal_written&&e.value.execution_completed&&result.summary.allFramesStable&&!legacy_cancelled;
        const auto reason=legacy_cancelled?std::string("CANCELLED"):acquired.error;
        const auto json=cd::elmcan::report(target,o.plan.vin,"FREEZE",
            {writer.bytes.get(),writer.used},acquired.observations,reason,completed);
        if(!write_owned_file(report.fd,json.data(),json.size())||!sync_parent(o.report))
            return error("ELM CAN CF/1 report not persisted");
        return completed?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int legacy_live_journal_cli(int argc,char** argv,std::string_view command){
    const bool raw_verify=command=="--verify-j1979-legacy-live-journal-raw-csv";
    const bool raw_export=command=="--export-j1979-legacy-live-journal-raw-csv";
    const bool csv_verify=command=="--verify-j1979-legacy-live-journal-csv";
    const bool verify=command=="--verify-j1979-legacy-live-journal"||raw_verify||csv_verify;
    const bool csv=command=="--export-j1979-legacy-live-journal-csv"||raw_export;
    uint32_t p=0,n=0;
    if(argc!=(verify?8:7)||!decimal_uint32(argv[2],&p)||p<1||p>5||
        strlen(argv[3])!=2||!hex_uint32(argv[3],&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(argv[4]))
        return error("Independent legacy protocol, response source, VIN, sealed LJ/1 and output required");
    const char* path=argv[5];const char* output=argv[verify?7:6];
    try{
        constexpr std::size_t max_report=64u*1024u*1024u;
        input journal{},candidate{};
        if(!load_regular(path,cd::legacy::journal_max_bytes,&journal))return error("Invalid bounded legacy live journal");
        const auto result=cd::legacy::project_live_journal({journal.bytes.get(),journal.length},
            static_cast<cd::legacy::Protocol>(p),n,argv[4]);
        if(result.journal_sha256!=journal.digest)return error("Legacy journal digest differs");
        std::string bytes;bool consistent=true;
        if(verify){
            if(!load_regular(argv[6],max_report,&candidate)||!separate(&journal,&candidate))
                return error("Distinct bounded legacy live report required");
            const std::string_view supplied(reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length);
            const auto proof=raw_verify?cd::legacy::verify_raw_live_journal_csv(result,supplied,candidate.digest):
                csv_verify?cd::legacy::verify_live_journal_csv(result,supplied):
                cd::legacy::verify_live_journal(result,cd::json::parse_report(supplied,max_report),candidate.digest);
            if(csv_verify&&proof.at("csv_sha256").string()!=candidate.digest)return error("Legacy CSV digest differs");
            consistent=proof.at("consistent").boolean();
            bytes=cd::json::serialize(proof)+"\n";
            if(!recheck_input(argv[6],max_report,candidate))return error("Legacy live report changed");
        }else{
            if(raw_export&&!result.raw_only)return error("Original raw-only legacy journal required");
            bytes=csv?(raw_export?result.raw_csv:result.csv):cd::json::serialize(result.report)+"\n";
        }
        if(!recheck_input(path,cd::legacy::journal_max_bytes,journal))return error("Legacy live journal changed");
        if(!atomic_create(output,bytes.data(),bytes.size()))return error("Legacy live journal output unavailable");
        return !consistent?2:result.completed?0:(raw_verify||raw_export||csv_verify)?7:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int legacy_journal_capture_cli(int argc,char** argv,bool report_mode=false){
    uint32_t p=0,n=0;
    if(argc!=(report_mode?9:8)||!decimal_uint32(argv[2],&p)||p<1||p>5||
        strlen(argv[3])!=2||!hex_uint32(argv[3],&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(argv[4]))
        return error("Independent legacy protocol, source, VIN, sealed journal, capture and proof required");
    try{
        input journal{},capture{},report{};
        constexpr auto limit=cd::legacy::journal_max_bytes;
        constexpr auto report_limit=64u*1024u*1024u;
        if(!load_regular(argv[5],limit,&journal)||!load_regular(argv[6],limit,&capture)||!separate(&journal,&capture))
            return error("Distinct bounded journal and capture files required");
        if(report_mode&&(!load_regular(argv[7],report_limit,&report)||!separate(&journal,&report)||!separate(&capture,&report)))
            return error("Distinct bounded original legacy report required");
        const cd::legacy::Bytes j{journal.bytes.get(),journal.length},c{capture.bytes.get(),capture.length};
        const auto protocol=static_cast<cd::legacy::Protocol>(p);
        const auto proof=report_mode?cd::legacy::verify_journal_report(j,c,
            {reinterpret_cast<const char*>(report.bytes.get()),report.length},protocol,n,argv[4]):
            cd::legacy::verify_journal_capture(j,c,protocol,n,argv[4]);
        if(report_mode&&(proof.at("report_sha256").string()!=report.digest||!recheck_input(argv[7],report_limit,report)))
            return error("Original legacy report changed");
        if(proof.at("journal_sha256").string()!=journal.digest||proof.at("candidate_capture_sha256").string()!=capture.digest||
            !recheck_input(argv[5],limit,journal)||!recheck_input(argv[6],limit,capture))
            return error("Legacy journal or capture changed");
        const auto bytes=cd::json::serialize(proof)+"\n";
        if(!atomic_create(argv[report_mode?8:7],bytes.data(),bytes.size()))return error("Legacy capture proof unavailable");
        return !proof.at("consistent").boolean()?2:proof.at("execution_completed").boolean()?0:7;
    }catch(const std::exception& e){return error(e.what());}
}

static int legacy_journal_cli(const char* protocol,const char* source,const char* vin,const char* path,const char* output,bool recover){
    uint32_t p=0,n=0;
    if(!decimal_uint32(protocol,&p)||!cd::legacy::valid_protocol(static_cast<cd::legacy::Protocol>(p))||
        strlen(source)!=2||!hex_uint32(source,&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(vin))
        return error("Independent protocol, selected source and VIN required");
    input original{},again{};
    try{
        if(!load_regular(path,cd::legacy::journal_max_bytes,&original))return error("Invalid bounded LJ/1 journal");
        const auto evidence=cd::legacy::inspect_journal({original.bytes.get(),original.length},
            static_cast<cd::legacy::Protocol>(p),n,vin);
        if(!load_regular(path,cd::legacy::journal_max_bytes,&again)||!same_input(&original,&again))
            return error("Legacy journal changed during inspection");
        if(recover){
            if(!evidence.terminal||evidence.capture.empty())return error("Interrupted journal cannot become a completed capture");
            if(!atomic_create(output,reinterpret_cast<const char*>(evidence.capture.data()),evidence.capture.size()))
                return error("Recovery output unavailable");
        }else{
            const std::string json=std::string("{\"schema\":\"camarodiag-j1979-legacy-journal-v1\",\"journal_sha256\":\"")+
                original.digest+"\",\"kind\":"+std::to_string(static_cast<unsigned>(evidence.kind))+
                ",\"observations\":"+std::to_string(evidence.observations)+
                ",\"verified_bytes\":"+std::to_string(evidence.verified_bytes)+
                ",\"unverified_tail_bytes\":"+std::to_string(evidence.torn_bytes)+
                ",\"terminal_present\":"+(evidence.terminal?"true":"false")+
                ",\"prefix_recipe_replayed\":"+(evidence.prefix_progress?"true":"false")+
                ",\"recipe_ended_in_prefix\":"+(evidence.prefix_progress&&evidence.prefix_progress->recipe_ended?"true":"false")+
                ",\"next_unobserved_command\":"+(evidence.prefix_progress&&evidence.prefix_progress->next_command?
                    cd::json::quote(*evidence.prefix_progress->next_command):std::string("null"))+
                ",\"next_unobserved_command_transmitted\":false,\"physical_vehicle_verified\":false,\"permits_programming\":false}\n";
            if(!atomic_create(output,json.data(),json.size()))return error("Journal report unavailable");
        }
        return evidence.terminal?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int elm_trace_cli(int argc,char** argv,bool correlate,bool journal=false){
    if((!correlate&&argc!=8)||(correlate&&argc!=9))
        return error("Independent ELM profile, TX, RX, VIN, adapter evidence and output required; correlation also takes CF/1, CM/1 or ECP/1");
    uint32_t profile=0,tx=0,rx=0;
    if(!decimal_uint32(argv[2],&profile)||!hex_uint32(argv[3],&tx)||!hex_uint32(argv[4],&rx)||
        !cf1_valid_vin(argv[5]))return error("Invalid independent ELM scope");
    const cd::elmcan::Scope target{profile,tx,rx};
    if(!target.valid())return error("Invalid ELM CAN physical profile");
    input raw{},capture{};
    try{
        const auto source_max=journal?cd::elmcan::journal_max_bytes:cd::elmcan::trace_max_bytes;
        if(!load_regular(argv[6],source_max,&raw))return error("Invalid bounded adapter transcript");
        const cd::elmcan::Bytes source{raw.bytes.get(),raw.length};
        const auto trace=journal?cd::elmcan::inspect_journal(source,false).trace:cd::elmcan::decode_trace(source);
        if(trace.target.profile!=profile||trace.target.tx!=tx||trace.target.rx!=rx||trace.vin!=argv[5])
            return error("ECR/1 differs from independently selected target");
        auto replay=cd::elmcan::replay_trace(trace);
        std::string capture_digest,capture_kind;
        bool campaign_completed=false;
        size_t capture_max=0;
        if(correlate){
            if(trace.operation==cd::elmcan::TraceOperation::freeze){
                capture_max=CF1_MAX_BYTES;capture_kind="CF/1";
                if(!load_regular(argv[7],capture_max,&capture)||!separate(&raw,&capture))return error("Distinct CF/1 capture required");
                struct Evidence{cf1_evidence value{};~Evidence(){cf1_evidence_free(&value);}} e;
                char failure[256]{};
                if(cf1_inspect_complete(capture.bytes.get(),capture.length,argv[5],&e.value,failure,sizeof(failure)))
                    return error(failure);
                replay=cd::elmcan::correlate_freeze(trace,e.value);
            }else if(trace.operation==cd::elmcan::TraceOperation::maintenance){
                capture_max=cd::cm1::max_journal;capture_kind="CM/1";
                if(!load_regular(argv[7],capture_max,&capture)||!separate(&raw,&capture))
                    return error("Distinct CM/1 journal required");
                const auto e=cd::cm1::inspect({capture.bytes.get(),capture.length},argv[5],false);
                if(!e.terminal)return error("Complete CM/1 terminal required for correlation");
                replay=cd::elmcan::correlate_maintenance(trace,e);
            }else if(trace.operation==cd::elmcan::TraceOperation::scan||trace.operation==cd::elmcan::TraceOperation::live){
                capture_max=cd::elmcan::campaign_max_bytes;capture_kind="ECP/1";
                if(!load_regular(argv[7],capture_max,&capture)||!separate(&raw,&capture))
                    return error("Distinct ECP/1 campaign required");
                const auto campaign=cd::elmcan::decode_campaign({capture.bytes.get(),capture.length});
                campaign_completed=cd::elmcan::correlate_campaign(trace,campaign).completed;
            }else return error("Unsupported independent recipe correlation");
            if(!recheck_input(argv[7],capture_max,capture))return error("Original capture changed");
            capture_digest=capture.digest;
        }
        if(!recheck_input(argv[6],source_max,raw))return error("Adapter evidence changed during replay");
        const auto json=std::string("{\"schema\":\"camarodiag-j1979-elm-adapter-replay-v1\",\"transcript_consistent\":true,")+
            "\"physical_vehicle_verified\":false,\"evidence_authenticated\":false,\"permits_programming\":false,"
            "\"permits_automatic_retry\":false,\"adapter_configuration_replayed\":"+(replay.configured?"true":"false")+
            ",\"recipe_correlated\":"+(correlate?"true":"false")+",\"setup_rows\":"+std::to_string(replay.setup_rows)+
            ",\"diagnostic_rows\":"+std::to_string(replay.diagnostic_rows)+",\"positive\":"+std::to_string(replay.positive)+
            ",\"negative\":"+std::to_string(replay.negative)+",\"no_data\":"+std::to_string(replay.no_data)+
            ",\"faults\":"+std::to_string(replay.faults)+",\"transcript_sha256\":\""+raw.digest+
            ",\"capture_sha256\":"+(capture_digest.empty()?std::string("null"):"\""+capture_digest+"\"")+
            ",\"adapter_source_kind\":\""+(journal?"EJR/1":"ECR/1")+"\""+
            ",\"capture_kind\":"+(capture_kind.empty()?std::string("null"):"\""+capture_kind+"\"")+
            ",\"campaign_completed\":"+(capture_kind=="ECP/1"?(campaign_completed?"true":"false"):"null")+"}\n";
        if(!atomic_create(argv[correlate?8:7],json.data(),json.size()))return error("Replay proof destination unavailable");
        return replay.configured&&!replay.terminal_fault?(capture_kind=="ECP/1"&&!campaign_completed?7:0):2;
    }catch(const std::exception& e){return error(e.what());}
}

static int elm_journal_trace_cli(int argc,char** argv){
    if(argc!=9)return error("Independent ELM profile, TX, RX, VIN, sealed EJR/1, ECR/1 and proof required");
    uint32_t profile=0,tx=0,rx=0;
    if(!decimal_uint32(argv[2],&profile)||!hex_uint32(argv[3],&tx)||!hex_uint32(argv[4],&rx)||
        !cf1_valid_vin(argv[5])||!cd::elmcan::Scope{profile,tx,rx}.valid())
        return error("Invalid independent ELM CAN target");
    input journal{},trace{};
    try{
        if(!load_regular(argv[6],cd::elmcan::journal_max_bytes,&journal)||
            !load_regular(argv[7],cd::elmcan::trace_max_bytes,&trace)||!separate(&journal,&trace))
            return error("Distinct bounded EJR/1 and ECR/1 files required");
        const auto result=cd::elmcan::correlate_recovered_trace(
            {journal.bytes.get(),journal.length},{trace.bytes.get(),trace.length});
        if(result.trace.target.profile!=profile||result.trace.target.tx!=tx||
            result.trace.target.rx!=rx||result.trace.vin!=argv[5])
            return error("Evidence differs from independently selected target");
        if(!recheck_input(argv[6],cd::elmcan::journal_max_bytes,journal)||
            !recheck_input(argv[7],cd::elmcan::trace_max_bytes,trace))
            return error("Original adapter evidence changed");
        const auto proof=std::string(R"({"schema":"camarodiag-j1979-ejr-ecr-correlation-v1","transcript_consistent":true,"terminal_present":true,"physical_vehicle_verified":false,"evidence_authenticated":false,"recipe_correlated":false,"permits_programming":false,"permits_automatic_retry":false,"profile":)")+
            std::to_string(profile)+",\"tx\":"+std::to_string(tx)+",\"rx\":"+std::to_string(rx)+
            ",\"vin\":\""+argv[5]+"\",\"trace_operation\":"+std::to_string(static_cast<unsigned>(result.trace.operation))+
            ",\"journal_sha256\":\""+journal.digest+"\",\"trace_sha256\":\""+trace.digest+
            "\",\"verified_bytes\":"+std::to_string(result.verified_bytes)+
            ",\"observations\":"+std::to_string(result.trace.rows.size())+
            ",\"adapter_configuration_replayed\":"+(result.replay.configured?"true":"false")+
            ",\"terminal_fault\":"+(result.replay.terminal_fault?"true":"false")+"}\n";
        if(!atomic_create(argv[8],proof.data(),proof.size()))return error("Correlation proof destination unavailable");
        return result.replay.configured&&!result.replay.terminal_fault?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int elm_journal_cli(int argc,char** argv,bool recover){
    if(argc!=8)return error("Independent ELM profile, TX, RX, VIN, EJR/1 and destination required");
    uint32_t profile=0,tx=0,rx=0;
    if(!decimal_uint32(argv[2],&profile)||!hex_uint32(argv[3],&tx)||!hex_uint32(argv[4],&rx)||
        !cf1_valid_vin(argv[5])||!cd::elmcan::Scope{profile,tx,rx}.valid())
        return error("Invalid independent ELM CAN target");
    try{
        input raw{};
        if(!load_regular(argv[6],cd::elmcan::journal_max_bytes,&raw))
            return error("Invalid bounded EJR/1 journal");
        const cd::elmcan::Bytes bytes{raw.bytes.get(),raw.length};
        const auto e=cd::elmcan::inspect_journal(bytes,!recover);
        if(e.trace.target.profile!=profile||e.trace.target.tx!=tx||e.trace.target.rx!=rx||e.trace.vin!=argv[5])
            return error("EJR/1 differs from independently selected target");
        if(!recheck_input(argv[6],cd::elmcan::journal_max_bytes,raw))return error("EJR/1 changed during replay");
        if(recover){
            const auto canonical=cd::elmcan::encode_trace(e.trace);
            if(!atomic_create(argv[7],reinterpret_cast<const char*>(canonical.data()),canonical.size()))
                return error("ECR/1 destination unavailable");
            return 0;
        }
        const auto json=std::string("{\"schema\":\"camarodiag-j1979-elm-journal-replay-v1\","
            "\"verified_prefix\":true,\"physical_vehicle_verified\":false,\"evidence_authenticated\":false,"
            "\"recipe_correlated\":false,\"permits_programming\":false,\"permits_automatic_retry\":false,"
            "\"terminal_present\":")+(e.terminal?"true":"false")+
            ",\"torn_tail\":"+(e.torn?"true":"false")+
            ",\"verified_bytes\":"+std::to_string(e.verified_bytes)+
            ",\"total_bytes\":"+std::to_string(e.total_bytes)+
            ",\"adapter_configuration_replayed\":"+(e.replay.configured?"true":"false")+
            ",\"setup_rows\":"+std::to_string(e.replay.setup_rows)+
            ",\"diagnostic_rows\":"+std::to_string(e.replay.diagnostic_rows)+
            ",\"positive\":"+std::to_string(e.replay.positive)+
            ",\"negative\":"+std::to_string(e.replay.negative)+
            ",\"no_data\":"+std::to_string(e.replay.no_data)+
            ",\"faults\":"+std::to_string(e.replay.faults)+
            ",\"journal_sha256\":\""+raw.digest+"\"}\n";
        if(!atomic_create(argv[7],json.data(),json.size()))return error("Journal inspection destination unavailable");
        return e.terminal&&e.replay.configured&&!e.replay.terminal_fault?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int elm_campaign_cli(int argc,char** argv,bool verify){
    if(argc!=(verify?9:8))return error("Independent ELM profile, TX, RX, VIN, ECP/1 and output required");
    uint32_t profile=0,tx=0,rx=0;
    if(!decimal_uint32(argv[2],&profile)||!hex_uint32(argv[3],&tx)||!hex_uint32(argv[4],&rx)||
        !cf1_valid_vin(argv[5])||!cd::elmcan::Scope{profile,tx,rx}.valid())return error("Invalid independent ELM target");
    try{
        input raw{},stored{};
        if(!load_regular(argv[6],cd::elmcan::campaign_max_bytes,&raw))
            return error("Invalid ECP/1 campaign");
        const auto capture=cd::elmcan::decode_campaign({raw.bytes.get(),raw.length});
        if(capture.plan.target.profile!=profile||capture.plan.target.tx!=tx||capture.plan.target.rx!=rx||capture.plan.vin!=argv[5])
            return error("ECP/1 differs from independently selected target");
        const auto result=cd::elmcan::replay_campaign(capture);
        if(verify){
            if(!load_regular(argv[7],64*1024*1024,&stored)||!separate(&stored,&raw)||
                stored.length!=result.native_report.size()||memcmp(stored.bytes.get(),result.native_report.data(),stored.length)||
                !recheck_input(argv[7],64*1024*1024,stored))return error("Stored native report differs from replay");
        }
        if(!recheck_input(argv[6],cd::elmcan::campaign_max_bytes,raw))return error("Campaign capture changed during replay");
        if(verify){
            const auto proof=std::string("{\"schema\":\"camarodiag-j1979-elm-campaign-replay-v1\","
                "\"recipe_replayed\":true,\"physical_vehicle_verified\":false,\"evidence_authenticated\":false,"
                "\"permits_programming\":false,\"completed\":")+(result.completed?"true":"false")+
                ",\"steps\":"+std::to_string(result.steps)+",\"capture_sha256\":\""+raw.digest+
                "\",\"report_sha256\":\""+stored.digest+"\"}\n";
            if(!atomic_create(argv[8],proof.data(),proof.size()))return error("Campaign proof destination unavailable");
        }else if(!atomic_create(argv[7],result.native_report.data(),result.native_report.size()))
            return error("Campaign report destination unavailable");
        return result.completed?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int legacy_mutation_inspect_cli(int argc,char** argv){
    if(argc!=7||!cf1_valid_vin(argv[2]))return error("Independent VIN, final report, baseline, intent and proof required (use - for absent unattempted evidence)");
    try{
        input final{},baseline{},intent{};
        if(!load_regular(argv[3],cd::legacy::mutation_report_max,&final))
            return error("Invalid native legacy maintenance report");
        const bool has_baseline=strcmp(argv[4],"-")!=0,has_intent=strcmp(argv[5],"-")!=0;
        if(has_baseline&&(!load_regular(argv[4],cd::legacy::mutation_report_max,&baseline)||!separate(&final,&baseline)))
            return error("Distinct baseline report required");
        if(has_intent&&(!load_regular(argv[5],cd::legacy::mutation_report_max,&intent)||!separate(&final,&intent)||
            (has_baseline&&!separate(&baseline,&intent))))return error("Distinct intent report required");
        const auto view=[](const input& file){
            return file.length?std::string_view(reinterpret_cast<const char*>(file.bytes.get()),file.length):std::string_view{};
        };
        const auto e=cd::legacy::inspect_mutation(view(final),view(baseline),view(intent),argv[2]);
        if(!recheck_input(argv[3],cd::legacy::mutation_report_max,final)||
            (has_baseline&&!recheck_input(argv[4],cd::legacy::mutation_report_max,baseline))||
            (has_intent&&!recheck_input(argv[5],cd::legacy::mutation_report_max,intent)))return error("Maintenance evidence changed");
        const auto json=cd::legacy::inspection_report(e,final.digest,has_baseline?baseline.digest:"",has_intent?intent.digest:"");
        if(!atomic_create(argv[6],json.data(),json.size()))return error("Maintenance proof destination unavailable");
        return e.sequence_complete&&e.result.complete_ack&&e.baseline_correlated&&e.intent_correlated?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int historical_can_mutation_cli(int argc,char** argv){
    if(argc!=6||!cf1_valid_vin(argv[2]))return error("Independent VIN, historical CAN report, baseline or -, and output required");
    try{
        input original{},base{};
        if(!load_regular(argv[3],cd::canhistory::max_report,&original))return error("Invalid historical CAN report");
        const bool has_base=strcmp(argv[4],"-")!=0;
        if(has_base&&(!load_regular(argv[4],cd::canhistory::max_report,&base)||!separate(&original,&base)))
            return error("Independent historical baseline file required");
        const auto view=[](const input& f){return f.length?std::string_view(reinterpret_cast<const char*>(f.bytes.get()),f.length):std::string_view{};};
        const auto replay=cd::canhistory::inspect(view(original),view(base),argv[2]);
        if(!recheck_input(argv[3],cd::canhistory::max_report,original)||
            (has_base&&!recheck_input(argv[4],cd::canhistory::max_report,base)))return error("Historical CAN report changed");
        const auto json=cd::canhistory::report(replay,original.digest,has_base?base.digest:"");
        if(!atomic_create(argv[5],json.data(),json.size()))return error("Inspection output unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}

static int historical_maintenance_compat_cli(int argc,char** argv,bool can){
    const char* path=nullptr;const char* baseline=nullptr;const char* intent=nullptr;const char* output=nullptr;
    std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing historical maintenance option value");
        const char* value=argv[i++];
        if(key=="--report"&&!path)path=value;
        else if(key=="--baseline"&&!baseline)baseline=value;
        else if(key=="--intent"&&!can&&!intent)intent=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else return error("Unexpected or duplicate historical maintenance option");
    }
    if(!path||!output)return error("Historical maintenance report and output required");
    try{
        constexpr std::size_t maximum=8u*1024u*1024u;
        input original{},base{};
        if(!load_regular(path,maximum,&original)||(baseline&&(!load_regular(baseline,maximum,&base)||!base.length||!separate(&original,&base))))
            return error("Historical maintenance inputs must be distinct bounded files");
        const auto view=[](const input& f){return f.length?std::string_view(reinterpret_cast<const char*>(f.bytes.get()),f.length):std::string_view{};};
        const auto root=cd::json::parse_report(view(original),maximum);
        const auto* schema=root.find("schema");
        if(!can&&schema&&schema->string()=="camarodiag-j1979-legacy-maintenance-linux-v1"){
            if(!vin||!cf1_valid_vin(vin->c_str()))return error("Independent VIN required for native legacy maintenance");
            input intent_file{};
            if(intent&&(!load_regular(intent,maximum,&intent_file)||!separate(&original,&intent_file)||
                (baseline&&!separate(&base,&intent_file))))
                return error("Distinct bounded native intent required");
            const auto checked=cd::legacy::inspect_mutation(view(original),view(base),view(intent_file),*vin);
            if(!recheck_input(path,maximum,original)||(baseline&&!recheck_input(baseline,maximum,base))||
                (intent&&!recheck_input(intent,maximum,intent_file)))
                return error("Native legacy maintenance evidence changed");
            const auto proof=cd::legacy::inspection_report(checked,original.digest,baseline?base.digest:"",intent?intent_file.digest:"");
            if(!atomic_create(output,proof.data(),proof.size()))return error("Native legacy maintenance proof unavailable");
            if(fwrite(proof.data(),1,proof.size(),stdout)!=proof.size()||fflush(stdout))
                return error("Native legacy maintenance proof persisted but stdout failed");
            return checked.sequence_complete&&checked.result.complete_ack&&checked.baseline_correlated&&checked.intent_correlated?0:7;
        }
        if(intent)return error("Intent input applies only to native legacy maintenance reports");
        std::string proof;
        if(can){
            // Historical CAN inspection requires a VIN in scope, not
            // necessarily a separately supplied VIN; never attest provenance.
            if(!vin){
                const auto* v=root.find("expected_vin");if(!v)v=root.find("expectedVin");
                if(!v)v=root.find("selected_vin");
                if(!v)v=root.find("selectedVin");
                if(!v)return error("Historical CAN report lacks declared VIN");
                vin=v->string();
            }
            if(!cf1_valid_vin(vin->c_str()))return error("Invalid historical CAN VIN");
            const auto checked=cd::canhistory::inspect(view(original),view(base),*vin);
            proof=cd::canhistory::report(checked,original.digest,baseline?base.digest:"");
        }else{
            const auto b=baseline?std::optional{cd::json::parse_report(view(base),maximum)}:std::nullopt;
            const auto checked=cd::legacy::history::inspect_historical_maintenance(root,b?&*b:nullptr,vin,
                original.digest,baseline?base.digest:"");
            proof=cd::network::history::encode_historical_json(checked.proof)+"\n";
        }
        if(!recheck_input(path,maximum,original)||(baseline&&!recheck_input(baseline,maximum,base)))
            return error("Historical maintenance input changed");
        const bool missing_baseline=cd::json::parse_report(proof,maximum).at("baseline_required_missing").boolean();
        if(!atomic_create(output,proof.data(),proof.size()))return error("Historical maintenance proof destination unavailable");
        if(fwrite(proof.data(),1,proof.size(),stdout)!=proof.size()||fflush(stdout)!=0)
            return error("Historical maintenance proof persisted but stdout failed");
        // Preserve the offline CLI's negative result while keeping the proof.
        return missing_baseline?7:0;
    }catch(const std::exception& e){return error(e.what());}
}


namespace {
using OfflineValue=cd::json::Value;
using OfflineOptions=std::map<std::string,std::vector<std::string>,std::less<>>;
constexpr std::size_t offline_max_image=64u*1024u*1024u;
void offline_require(bool condition,const char* message){
    if(!condition)throw std::invalid_argument(message);
}
OfflineOptions offline_options(int argc,char** argv,std::initializer_list<std::string_view> singles,
                              std::initializer_list<std::string_view> repeated={}){
    OfflineOptions options;
    for(int i=2;i<argc;){
        std::string flag=argv[i++];
        const bool repeat=std::find(repeated.begin(),repeated.end(),flag)!=repeated.end();
        offline_require(repeat||std::find(singles.begin(),singles.end(),flag)!=singles.end(),"Unknown offline option");
        offline_require(i<argc&&*argv[i]&&!std::string_view(argv[i]).starts_with("--"),"Missing offline option value");
        auto& values=options[flag];
        offline_require(repeat||values.empty(),"Duplicate offline option");
        offline_require(values.size()<4096,"Too many offline option values");
        values.emplace_back(argv[i++]);
    }
    return options;
}
std::optional<std::string> offline_optional(const OfflineOptions& opts,std::string_view name){
    auto i=opts.find(name);
    if(i==opts.end())return {};
    return i->second.front();
}
std::string offline_required(const OfflineOptions& opts,std::string_view name){
    auto value=offline_optional(opts,name);
    if(!value)throw std::invalid_argument("Missing required offline option: "+std::string(name));
    return *value;
}
std::uint64_t offline_number(std::string_view value){
    // Historical int(text,0): explicit base prefixes, no ambiguous octal.
    if(value.starts_with("+"))value.remove_prefix(1);
    int base=10;
    if(value.starts_with("0x")||value.starts_with("0X")){base=16;value.remove_prefix(2);}
    else if(value.starts_with("0b")||value.starts_with("0B")){base=2;value.remove_prefix(2);}
    else if(value.starts_with("0o")||value.starts_with("0O")){base=8;value.remove_prefix(2);}
    offline_require(!value.empty(),"Missing numeric value");
    if(base==10&&value.size()>1&&value.front()=='0')
        offline_require(value.find_first_not_of('0')==std::string_view::npos,"Ambiguous leading zero");
    std::uint64_t result{};
    const auto [end,ec]=std::from_chars(value.data(),value.data()+value.size(),result,base);
    offline_require(ec==std::errc{}&&end==value.data()+value.size(),"Invalid offline integer");
    return result;
}
std::size_t offline_size(std::string_view value){
    const auto n=offline_number(value);
    offline_require(n<=SIZE_MAX,"Integer exceeds host address range");
    return static_cast<std::size_t>(n);
}
std::pair<std::string_view,std::string_view> offline_pair(std::string_view text){
    const auto separator=text.find(':');
    offline_require(separator!=std::string_view::npos&&separator>0&&separator+1<text.size(),"Expected START:END or OFFSET:HEXBYTES");
    return {text.substr(0,separator),text.substr(separator+1)};
}
std::vector<std::uint8_t> offline_hex(std::string_view data){
    std::vector<std::uint8_t> bytes;
    const auto digit=[](char c)->int{
        if(c>='0'&&c<='9')return c-'0';
        if(c>='a'&&c<='f')return c-'a'+10;
        if(c>='A'&&c<='F')return c-'A'+10;
        return -1;
    };
    for(std::size_t i=0;i<data.size();){
        if(std::string_view(" \t\r\n\v\f").find(data[i])!=std::string_view::npos){++i;continue;}
        offline_require(i+1<data.size(),"Incomplete patch byte");
        const auto hi=digit(data[i]),lo=digit(data[i+1]);
        offline_require(hi>=0&&lo>=0,"Invalid hexadecimal patch");
        bytes.push_back(static_cast<std::uint8_t>((hi<<4)|lo));i+=2;
    }
    offline_require(!bytes.empty(),"Empty patch");
    return bytes;
}
OfflineValue offline_json_number(std::uint64_t value){return OfflineValue{cd::json::Integer{std::to_string(value)}};}
std::span<const std::uint8_t> offline_bytes(const input& snapshot){return {snapshot.bytes.get(),snapshot.length};}
input offline_image(const std::string& path){
    input result;
    offline_require(load_regular(path.c_str(),offline_max_image,&result),"Cannot read bounded regular offline image");
    return result;
}
void offline_unchanged(const std::string& path,const input& original){
    const auto again=offline_image(path);
    offline_require(same_input(&original,&again),"Offline source changed");
}
void offline_publish(const std::string& path,std::span<const std::uint8_t> payload){
    const auto parent=std::filesystem::path(path).parent_path();
    if(!parent.empty())std::filesystem::create_directories(parent);
    offline_require(cd::evidenceio::create_new(path.c_str(),payload),"Cannot publish exclusive offline output");
}
void offline_publish_json(const std::string& path,const OfflineValue& result){
    const auto json=cd::json::serialize(result)+"\n";
    offline_publish(path,{reinterpret_cast<const std::uint8_t*>(json.data()),json.size()});
}
OfflineValue offline_backup_result(std::string_view command,const cd::offline_backup::Manifest& manifest){
    return OfflineValue{OfflineValue::Object{
        {"action",OfflineValue{std::string(command)}},{"manifest",cd::offline_backup::manifest_json(manifest)},
        {"physical_read_verified",OfflineValue{false}}}};
}
OfflineValue offline_backup_command(int argc,char** argv){
    const auto opts=offline_options(argc,argv,{"--target","--capacity","--offset","--input","--second-read","--output-prefix"});
    const auto path=offline_required(opts,"--input"),prefix=offline_required(opts,"--output-prefix");
    const auto target=offline_required(opts,"--target");
    const auto capacity=offline_number(offline_required(opts,"--capacity"));
    const auto offset=offline_number(offline_optional(opts,"--offset").value_or("0"));
    const auto original=offline_image(path);
    const auto secondary_path=offline_optional(opts,"--second-read");
    std::optional<input> secondary;
    if(secondary_path){
        secondary.emplace(offline_image(*secondary_path));
        offline_require(separate(&original,&*secondary),"Second read must be a distinct file");
    }
    const auto manifest=cd::offline_backup::backup_manifest(target,capacity,offset,offline_bytes(original),
        secondary?std::optional{offline_bytes(*secondary)}:std::nullopt);
    offline_unchanged(path,original);
    if(secondary)offline_unchanged(*secondary_path,*secondary);
    cd::offline_backup::write_bundle(prefix,offline_bytes(original),manifest);
    offline_unchanged(path,original);
    if(secondary)offline_unchanged(*secondary_path,*secondary);
    return offline_backup_result("backup",manifest);
}
OfflineValue offline_plan_command(int argc,char** argv){
    using namespace cd::offline_memory;
    const auto opts=offline_options(argc,argv,{"--target","--technology","--page-size","--erase-size","--input","--proposed-output"},{"--patch","--protected"});
    const auto path=offline_required(opts,"--input");
    const auto original=offline_image(path);
    Geometry geometry{offline_required(opts,"--target"),technology(offline_required(opts,"--technology")),
        original.length,offline_size(offline_required(opts,"--page-size")),{},{}};
    if(auto erase=offline_optional(opts,"--erase-size"))geometry.erase_size=offline_size(*erase);
    if(auto regions=opts.find("--protected");regions!=opts.end()){
        for(const auto& region:regions->second){
            const auto [start,end]=offline_pair(region);
            geometry.protected_regions.push_back({offline_size(start),offline_size(end)});
        }
    }
    const auto raw=opts.find("--patch");
    offline_require(raw!=opts.end(),"At least one patch required");
    std::vector<Patch> patches;
    for(const auto& spec:raw->second){
        const auto [offset,data]=offline_pair(spec);
        patches.push_back({offline_size(offset),offline_hex(data)});
    }
    const auto plan=plan_patches(geometry,offline_bytes(original),patches);
    OfflineValue::Array operations;
    for(const auto& o:plan.operations)
        operations.push_back(OfflineValue{OfflineValue::Object{
            {"start",offline_json_number(o.region.start)},{"end_exclusive",offline_json_number(o.region.end)},
            {"method",OfflineValue{o.method}},{"changed_bytes",offline_json_number(o.changed_bytes)},
            {"original_sha256",OfflineValue{o.original_sha256}},{"proposed_sha256",OfflineValue{o.proposed_sha256}}}});
    offline_unchanged(path,original);
    if(auto output=offline_optional(opts,"--proposed-output"))offline_publish(*output,plan.proposed_image);
    offline_unchanged(path,original);
    return OfflineValue{OfflineValue::Object{
        {"action",OfflineValue{std::string("plan")}},{"chip",OfflineValue{plan.chip}},
        {"changed_bytes",offline_json_number(plan.changed_bytes)},{"before_sha256",OfflineValue{plan.before_sha256}},
        {"after_sha256",OfflineValue{plan.after_sha256}},{"write_authorized",OfflineValue{false}},
        {"physical_read_verified",OfflineValue{false}},{"operations",OfflineValue{std::move(operations)}}}};
}
cd::recovery::Options offline_recovery_options(const OfflineOptions& opts){
    cd::recovery::Options options;
    options.platform=offline_required(opts,"--platform");
    options.expected_vin=offline_optional(opts,"--vin");
    options.expected_snapshot=offline_optional(opts,"--expected-snapshot");
    if(const auto osid=offline_optional(opts,"--osid")){
        const auto n=offline_number(*osid);
        offline_require(n>0&&n<=UINT32_MAX,"Invalid OSID");
        options.expected_osid=static_cast<std::uint32_t>(n);
    }
    if(const auto bin=offline_optional(opts,"--original-bin"))options.original_bin=*bin;
    if(options.platform=="android"){
        options.android=cd::recovery::AndroidIdentity{offline_required(opts,"--family"),
            offline_required(opts,"--controller"),offline_required(opts,"--firmware"),offline_required(opts,"--vin")};
    }else{
        offline_require(options.platform=="windows","Select android or windows");
        for(const auto key:{"--family","--controller","--firmware"})
            offline_require(!offline_optional(opts,key),"Windows target identity comes from E39 metadata");
    }
    return options;
}
OfflineValue offline_recovery_command(int argc,char** argv){
    const std::string_view command=argv[1];
    cd::interrupts::InterruptGuard signals;
    const bool history=command=="verify-recovery-history"||command=="verify-recovery-history-report";
    const bool replay=command=="verify-recovery-history-report";
    if(command=="verify-recovery-report"){
        const auto opts=offline_options(argc,argv,{"--report","--journal","--original-bin","--vin","--output"});
        const auto report=std::filesystem::path(offline_required(opts,"--report"));
        const auto journal=std::filesystem::path(offline_required(opts,"--journal"));
        const auto output=offline_required(opts,"--output");
        std::optional<std::filesystem::path> bin;
        if(auto p=offline_optional(opts,"--original-bin"))bin=*p;
        const std::array<std::filesystem::path,1> journals{journal};
        std::vector<std::filesystem::path> extra{report};
        if(bin)extra.push_back(*bin);
        cd::recovery::validate_output(output,journals,extra);
        const auto result=cd::recovery::verify_recovery_report(report,journal,bin,offline_optional(opts,"--vin"),cd::interrupts::current);
        cd::recovery::require_current(cd::interrupts::current);
        cd::recovery::validate_output(output,journals,extra);offline_publish_json(output,result);
        return result;
    }
    const auto opts=history?(replay?
        offline_options(argc,argv,{"--platform","--family","--controller","--firmware","--vin","--osid","--output","--report"},{"--journal"}):
        offline_options(argc,argv,{"--platform","--family","--controller","--firmware","--vin","--osid","--output"},{"--journal"})):
        offline_options(argc,argv,{"--platform","--journal","--family","--controller","--firmware",
            "--vin","--osid","--original-bin","--expected-snapshot","--output"});
    const auto output=offline_required(opts,"--output");
    auto options=offline_recovery_options(opts);
    options.current=cd::interrupts::current;
    const auto found=opts.find("--journal");
    offline_require(found!=opts.end(),"Missing recovery journal");
    std::vector<std::filesystem::path> journals,extra;
    for(const auto& path:found->second)journals.emplace_back(path);
    if(options.original_bin)extra.push_back(*options.original_bin);
    if(replay)extra.emplace_back(offline_required(opts,"--report"));
    cd::recovery::validate_output(output,journals,extra);
    const auto result=history?(replay?cd::recovery::verify_history_report(extra.back(),journals,options):
        cd::recovery::inspect_history(journals,options)):cd::recovery::inspect_bundle(journals.front(),options);
    if(result.at("verified").boolean())cd::recovery::require_current(cd::interrupts::current);
    cd::recovery::validate_output(output,journals,extra);offline_publish_json(output,result);
    return result;
}
OfflineValue offline_programming_journal(int argc,char** argv){
    namespace journal=cd::programming_journal;
    const auto opts=offline_options(argc,argv,{"--input"});
    const auto path=offline_required(opts,"--input");
    const auto no_sidecars=[&](){
        for(const auto suffix:{"-journal","-wal","-shm"}){
            std::error_code ec;
            const auto status=std::filesystem::symlink_status(std::string(path)+suffix,ec);
            offline_require(status.type()==std::filesystem::file_type::not_found&&
                (!ec||ec==std::errc::no_such_file_or_directory),"Close the journal before inspecting a standalone snapshot");
        }
    };
    no_sidecars();
    input original{},again{};
    offline_require(load_regular(path.c_str(),journal::max_snapshot_bytes,&original),
        "Bounded regular programming journal required");
    const auto checked=journal::Journal::inspect({original.bytes.get(),original.length});
    offline_require(load_regular(path.c_str(),journal::max_snapshot_bytes,&again)&&same_input(&original,&again),
        "Programming journal changed during inspection");
    no_sidecars();
    const auto str=[](std::string_view value){return OfflineValue{std::string(value)};};
    OfflineValue::Array history;
    for(auto state:checked.history)history.push_back(str(journal::state_name(state)));
    const auto& m=checked.metadata;
    return OfflineValue{OfflineValue::Object{
        {"schema",str("camarodiag-offline-programming-journal-v1")},
        {"source_sha256",str(original.digest)},{"target",str(m.target)},{"profile",str(m.profile)},
        {"original_sha256",str(m.original_sha256)},{"desired_sha256",str(m.desired_sha256)},
        {"recorded_state",str(journal::state_name(checked.history.back()))},{"history",OfflineValue{std::move(history)}},
        {"recovery_required",OfflineValue{checked.recovery_required}},
        {"physical_vehicle_verified",OfflineValue{false}},{"permits_programming",OfflineValue{false}},
        {"restore_authorized",OfflineValue{false}}}};
}
bool offline_command(std::string_view command){
    return command=="inspect-programming-journal"||command=="verify-recovery"||command=="verify-recovery-report"||command=="verify-recovery-history"||
        command=="verify-recovery-history-report"||command=="backup"||command=="verify"||command=="plan"||command=="verify-doip"||
        command=="inspect-checkpoint"||command=="inspect-checkpoint-history"||command=="verify-checkpoint-report";
}
void offline_usage(FILE* stream){
    fprintf(stream,
        "  camarodiag-native backup --target CHIP --capacity N [--offset N] --input FILE [--second-read FILE] --output-prefix PREFIX\n"
        "  camarodiag-native verify --prefix PREFIX\n"
        "  camarodiag-native plan --target CHIP --technology i2c_eeprom|spi_eeprom|microwire_eeprom|spi_nor --page-size N [--erase-size N] --input FILE --patch OFFSET:HEX [--patch OFFSET:HEX] [--protected START:END] [--proposed-output FILE]\n"
        "  camarodiag-native verify-doip --archive ZIP --profile JSON [--output NEW.json]\n"
        "  camarodiag-native inspect-programming-journal --input CLOSED.sqlite (read-only JSON on stdout)\n"
        "  camarodiag-native inspect-checkpoint --input CDJ [--transaction HEX] [--manifest SHA256] --output JSON\n"
        "  camarodiag-native inspect-checkpoint-history --input CDJ [--input CDJ] [--transaction HEX] [--manifest SHA256] --output JSON\n"
        "  camarodiag-native verify-checkpoint-report --input CDJ --report JSON --output JSON\n"
        "  camarodiag-native verify-recovery --platform android --journal TSV --family FAMILY --controller ECU --firmware ID --vin VIN [--expected-snapshot SHA256] --output JSON\n"
        "  camarodiag-native verify-recovery --platform windows --journal JSONL [--vin VIN] [--osid N] [--original-bin BIN] [--expected-snapshot SHA256] --output JSON\n"
        "  camarodiag-native verify-recovery-history --platform android|windows --journal OLD --journal NEW [target options] --output JSON\n"
        "  camarodiag-native verify-recovery-history-report --platform android|windows --journal OLD --journal NEW [target options] --report JSON --output JSON\n"
        "  camarodiag-native verify-recovery-report --report JSON --journal FILE [--original-bin BIN] [--vin VIN] --output JSON\n"
        "    Offline local files only; image limit 64 MiB; no ECU write or physical verification.\n");
}
int offline_cli(int argc,char** argv){
    const std::string_view command=argv[1];
    if(argc==3&&std::string_view(argv[2])=="--help"){offline_usage(stdout);return 0;}
    try{
        OfflineValue result;
        int status=0;
        if(command=="backup")result=offline_backup_command(argc,argv);
        else if(command=="verify"){
            const auto opts=offline_options(argc,argv,{"--prefix"});
            result=offline_backup_result(command,cd::offline_backup::verify_bundle(offline_required(opts,"--prefix")));
        }else if(command=="plan")result=offline_plan_command(argc,argv);
        else if(command=="inspect-programming-journal")result=offline_programming_journal(argc,argv);
        else if(command=="verify-recovery"||command=="verify-recovery-report"||command=="verify-recovery-history"||command=="verify-recovery-history-report"){
            result=offline_recovery_command(argc,argv);
            if(!result.at("verified").boolean())status=2;
        }else if(command=="verify-doip"){
            const auto opts=offline_options(argc,argv,{"--archive","--profile","--output"});
            const auto archive=offline_required(opts,"--archive"),profile=offline_required(opts,"--profile");
            const auto output=offline_optional(opts,"--output");
            const auto validate_output=[&](){
                if(!output)return;
                const auto normalize=[](const auto& path){
                    return std::filesystem::weakly_canonical(std::filesystem::absolute(path));
                };
                const auto dest=normalize(*output);
                offline_require(dest!=normalize(archive)&&dest!=normalize(profile),"Output aliases DoIP evidence");
            };
            validate_output();
            result=cd::doip_archive::verify_archive(archive,profile);
            if(output){validate_output();offline_publish_json(*output,result);}
        }else{
            const bool history=command=="inspect-checkpoint-history",verify=command=="verify-checkpoint-report";
            const auto opts=history?offline_options(argc,argv,{"--transaction","--manifest","--output"},{"--input"}):
                verify?offline_options(argc,argv,{"--input","--report","--output"}):
                offline_options(argc,argv,{"--input","--transaction","--manifest","--output"});
            const auto output=offline_required(opts,"--output");
            const auto files=opts.find("--input");
            offline_require(files!=opts.end(),"Missing checkpoint input");
            const cd::checkpoint::Identity scope{offline_optional(opts,"--transaction"),offline_optional(opts,"--manifest")};
            if(history){
                result=cd::checkpoint::inspect_history(files->second,scope);
                if(!result.at("consistent").boolean()||result.at("disposition").string()!="SAFE_BUT_BLOCKED")status=8;
            }else if(verify){
                result=cd::checkpoint::verify_report(files->second.front(),offline_required(opts,"--report"));
                if(result.at("inspection").at("status").string()!="SAFE_BUT_BLOCKED")status=8;
            }
            else{
                result=cd::checkpoint::inspect_file(files->second.front(),scope);
                if(result.at("inspection").at("status").string()!="SAFE_BUT_BLOCKED")status=8;
            }
            // Even a negative inspection must not create the previously missing
            // input, or publish a report over an input through a lexical alias.
            const auto normalize=[](const auto& path){
                return std::filesystem::weakly_canonical(std::filesystem::absolute(path));
            };
            const auto normalized=normalize(output);
            for(const auto& source:files->second)
                offline_require(normalized!=normalize(source),"Output aliases checkpoint input");
            if(verify)offline_require(normalized!=normalize(offline_required(opts,"--report")),"Output aliases report");
            offline_publish_json(output,result);
        }
        const auto json=cd::json::serialize(result);
        if(printf("%s\n",json.c_str())<0||fflush(stdout)!=0)throw std::runtime_error("Offline stdout failed");
        return status;
    }catch(const std::exception& e){fprintf(stderr,"OFFLINE ERROR: %s\n",e.what());return 2;}
}
} // namespace

static void usage(FILE *stream) {
    fprintf(stream,
        "CamaroDiag Linux native C++20 — SAE J1979 v" CAMARODIAG_VERSION "\\n"
        "Usage:\n"
        "  camarodiag-native --knowledge-compare REFERENCE CANDIDATE (local binary comparison)\n"
        "  camarodiag-native --knowledge-key-status\n"
        "  camarodiag-native --knowledge-head (signed GitHub metadata)\n"
        "  camarodiag-native --knowledge-inspect (download and decode in memory)\n"
        "  camarodiag-native --knowledge-sync (update encrypted local cache)\n"
        "  camarodiag-native --knowledge-status (offline)\n"
        "  camarodiag-native --knowledge-query DTC|FLEXFUEL|PID:01:52 [--vehicle MAKE MODEL YEAR ENGINE] [--en] (documentary lookup, offline)\n"
        "  camarodiag-native doip --help\n"
        "  camarodiag-native discover-connector --list-ports\n"
        "  camarodiag-native discover-connector --port /dev/ttyACM0 ping|caps|status|verify [--binary]\n");
    offline_usage(stream);
    fprintf(stream,
        "  camarodiag-native --first-install-connector-firmware /dev/ttyACM0 COMPONENT_DIRECTORY --isolated\n"
        "    Owner sign-in; blank ESP32-S3 ROM mode; four binary files and SHA-256 sidecars.\n"
        "  camarodiag-native --update-connector-firmware /dev/ttyACM0 --official --isolated\n"
        "  camarodiag-native --update-connector-firmware /dev/ttyACM0 firmware.bin firmware.bin.sha256 --isolated\n"
        "    Official mode downloads and verifies SHA-256 automatically; native USB only, no key or account required.\n"
        "  camarodiag-native --inspect-connector-package FILE.cdu|FILE.cdfi\n"
        "    Local structural review; no signature trust, USB connection or write authorization.\n"
        "  camarodiag-native --probe-connector-rom /dev/ttyACM0 --isolated\n"
        "    Owner sign-in; isolated ESP32-S3 in manual ROM mode; read-only, no flash.\n"
        "  camarodiag-native --check-debug-updates cli|desktop\n"
        "  camarodiag-native --open-debug-update cli|desktop RUN_ID ARTIFACT_ID\n"
        "  camarodiag-native --check-updates release INSTALLED_VERSION cli|desktop\n"
        "  camarodiag-native --download-update release INSTALLED_VERSION cli|desktop EXPECTED_VERSION NEW.deb\n"
        "  camarodiag-native --j1979-can-discover --interface can0 --window-ms 1500 --output responders.json --confirm-functional-scope [--extended]\n"
        "  camarodiag-native --inspect-j1979-elm-campaign PROFILE TX RX VIN CAPTURE.ecp REPORT.json\n"
        "  camarodiag-native --verify-j1979-elm-campaign PROFILE TX RX VIN CAPTURE.ecp REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-elm-journal PROFILE TX RX VIN TRACE.ejr PROOF.json\n"
        "  camarodiag-native --recover-j1979-elm-journal PROFILE TX RX VIN TRACE.ejr TRACE.ecr\n"
        "  camarodiag-native --verify-j1979-elm-recovered-trace PROFILE TX RX VIN TRACE.ejr TRACE.ecr PROOF.json\n"
        "  camarodiag-native --inspect-j1979-elm-trace PROFILE TX RX VIN TRACE.ecr PROOF.json\n"
        "  camarodiag-native --verify-j1979-elm-trace PROFILE TX RX VIN TRACE.ecr CAPTURE PROOF.json\n"
        "  camarodiag-native --verify-j1979-elm-journal PROFILE TX RX VIN TRACE.ejr CAPTURE PROOF.json\n"
        "      CAPTURE: ECP/1 scan/live, CF/1 freeze, CM/1 maintenance; sealed evidence required.\n"
        "  camarodiag-native --j1979-elm-can-freeze --port /dev/ttyUSB0 --profile 6 --tx 7E0 --rx 7E8 --vin VIN --frame 00 --pid 0C --capture freeze.cf --output freeze.json --confirm-physical-channel [--extended] [--adapter-capture trace.ecr] [--adapter-journal trace.ejr]\n"
        "  camarodiag-native --j1979-elm-can --profile 6 --port /dev/ttyUSB0 --tx 7E0 --rx 7E8 --vin VIN --output scan.json --confirm-physical-channel [--adapter-capture trace.ecr] [--adapter-journal trace.ejr] [--campaign-capture capture.ecp]\n"
        "  camarodiag-native --j1979-elm-live --profile 6 --port /dev/ttyUSB0 --tx 7E0 --rx 7E8 --vin VIN --pid 0C --output live.json --confirm-physical-channel [--adapter-capture trace.ecr] [--adapter-journal trace.ejr] [--campaign-capture capture.ecp] [--native-report-output RAW.json] [--projection-output NUMERIC.json] [--csv SAMPLES.csv]\n"
        "    Numeric ELM exports require --native-report-output, --campaign-capture and --adapter-journal.\n"
        "  camarodiag-native --j1979-can-network --interface can0 --rx 7E8 --rx 7E9 --vin VIN --output network.json --confirm-functional-scope [--extended] [--journal-directory NEW_DIR] [--window-ms 1500] [--budget-ms 180000]\n"
        "  camarodiag-native --j1979-can-network --interface can0 --rx 7E8 --rx 7E9 --discover-vin --output raw-network.json --confirm-functional-scope [--extended] [--journal-directory NEW_DIR]\n"
        "    Network budget includes discovery, durable preparation and every selected ECU scan; must cover discovery window. Raw VIN discovery is read-only; optional journals retain each ECU identity separately, without a declared reference.\n"
        "    Historical aliases: --addressing 11bit|29bit, --source RX (repeat), --discovery-timeout SECONDS, --budget SECONDS, --confirm-functional-pid00. Do not mix equivalent options.\n"
        "  camarodiag-native --j1979-network --interface can0 --addressing 11bit --discover-only --discovery-ms 1500 --budget-seconds 180 --output responders.json --confirm-functional-pid00\n"
        "  camarodiag-native --j1979-network --interface can0 --addressing 11bit --source 7E8 --vin VIN --output network.json --confirm-functional-pid00 --confirm-physical-channels\n"
        "  camarodiag-native --inspect-socketcan-link --interface can0\n"
        "  camarodiag-native --capture-socketcan-passive --interface can0 --baud 33333 --duration-ms 10000 --output NEW.csv\n"
        "  camarodiag-native probe-gmlan-identity --help\n"
        "  camarodiag-native scan-can --interface can0 --tx 7E0 --rx 7E8 --output evidence.json --confirm-physical-channel [--vin VIN] [--budget 180]\n"
        "  camarodiag-native --j1979-can --interface can0 --tx 7E0 --rx 7E8 --output evidence.json --vin VIN --budget-ms 180000 --confirm-physical-channel [--journal capture.scj]\n"
        "  camarodiag-native --j1979-can --interface can0 --tx 7E0 --rx 7E8 --output raw-discovery.json --discover-vin --confirm-physical-channel [--journal capture.scj] (read-only; no live)\n"
        "  camarodiag-native live-native inspect|inspect-prefix|verify|verify-prefix|export-csv|capture [options]\n"
        "  camarodiag-native --j1979-live-usb-native --port /dev/ttyACM0 --key-file key.bin --capture session.cl --output report.json --tx 7E0 --rx 7E8 --vin VIN --pid 0C --cycles 30 --interval-ms 1000 --budget-ms 180000 --confirm-physical-channel [--projection-output NUMERIC.json] [--csv SAMPLES.csv]\n"
        "  camarodiag-native export-live-csv --report ARCHIVED.json [--vin VIN] --output SAMPLES.csv\n"
        "  camarodiag-native export-live-report --capture SESSION.scj --tx 7E0 --rx 7E8 --vin VIN --output ARCHIVED.json\n"
        "  camarodiag-native verify-live-report --capture SESSION.scj --tx 7E0 --rx 7E8 --vin VIN --report ARCHIVED.json --output PROOF.json\n"
        "  camarodiag-native export-legacy-live-report --capture SESSION.llr|SESSION.lj --protocol 2 --source 10 --vin VIN --output ARCHIVED.json\n"
        "  camarodiag-native verify-legacy-live-report --capture SESSION.llr|SESSION.lj --protocol 2 --source 10 --vin VIN --report ARCHIVED.json --output PROOF.json\n"
        "  camarodiag-native record-live --interface can0 --tx 7E0 --rx 7E8 --vin VIN --pid 0C --cycles 30 --interval 1 --budget 180 --output live.json --confirm-physical-channel [--raw-only] [--quiet] [--csv SAMPLES.csv]\n"
        "  camarodiag-native record-legacy-live --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --pid 0C --output live.json --confirm-dedicated-adapter --confirm-functional-scope [--raw-only] [--quiet] [--csv SAMPLES.csv]\n"
        "    Native evidence format; automatic .scj or .llr/.lj sidecar when no capture path specified.\n"
        "    record-live numeric mode also writes .values.json unless --projection-output is set.\n"
        "    record-live and record-legacy-live write historical JSON to --output and raw native evidence to OUTPUT.native.json.\n"
        "    Explicit --historical-output FILE instead leaves --output as native JSON. Compatibility --csv keeps historical columns.\n"
        "    --j1979-live supports --historical-output FILE with an explicit --journal.\n"
        "    record-live and record-legacy-live stop the inventory once the selected PID scope is verified.\n"
        "    Native live commands accept --selected-inventory-only; inventory_complete remains false for partial pages.\n"
        "    Unconfirmed final VIN prevents attributed historical numeric export. Original capture is retained. Interactive approval remains required.\n"
        "  camarodiag-native --j1979-live --interface can0 --tx 7E0 --rx 7E8 --vin VIN --pid 0C --cycles 30 --interval-ms 1000 --budget-ms 180000 --output live.json --confirm-physical-channel [--journal capture.scj] [--projection-output NUMERIC.json] [--csv SAMPLES.csv]\n"
        "    Live SocketCAN, ELM CAN and legacy: --interval SECONDS and --budget SECONDS are exact aliases; do not combine with their millisecond variants. --quiet suppresses provisional sample progress.\n"
        "    SocketCAN exports require --journal. Raw evidence is never overwritten.\n"
        "    CAN/ELM live: --raw-only skips context reads and engineering values; --csv exports raw samples and --projection-output is forbidden.\n"
        "  camarodiag-native --inspect-j1979-live-native-prefix CAPTURE.cl VIN PREFIX.json\n"
        "  camarodiag-native --inspect-j1979-live-native CAPTURE.cl VIN REPORT.json\n"
        "  camarodiag-native --verify-j1979-live-native-prefix CAPTURE.cl PREFIX.json PROOF.json VIN\n"
        "  camarodiag-native --verify-j1979-live-native CAPTURE.cl REPORT.json PROOF.json VIN\n"
        "  camarodiag-native record-freeze --interface can0 --tx 7E0 --rx 7E8 --vin VIN --frame 00 --pid 0C --output freeze.json --confirm-physical-channel\n"
        "  camarodiag-native record-legacy-freeze --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --frame 00 --pid 0C --output freeze.json --confirm-dedicated-adapter --confirm-functional-scope\n"
        "    Historical output plus .cf or .lfr/.lj and .native.json sidecars; --capture and --historical-output override defaults.\n"
        "  camarodiag-native export-freeze-report --capture SESSION.cf --tx 7E0 --rx 7E8 --vin VIN --interface can0 --version VERSION --started-at UTC --finished-at UTC --output REPORT.json\n"
        "  camarodiag-native export-legacy-freeze-report --capture SESSION.lfr --protocol 2 --source 10 --vin VIN --port /dev/ttyUSB0 --baud 38400 --version VERSION --started-at UTC --finished-at UTC --output REPORT.json\n"
        "    verify-freeze-report and verify-legacy-freeze-report use the same options plus --report REPORT.json; --output is a separate proof.\n"
        "    Offline host metadata is explicitly supplied, not independently attested by the binary. Sealed LJ/1 is accepted for legacy.\n"
        "    For CF/1 or freeze LJ/1 with all observations but no terminal, use --unsealed-prefix --transport-problem TRANSPORT_ERROR|CANCELLED. Execution remains false.\n"
        "  camarodiag-native --j1979-freeze-can --interface can0 --tx 7E0 --rx 7E8 --vin VIN --frame 00 --pid 0C --capture capture.cf --output report.json --confirm-physical-channel\n"
        "  camarodiag-native record-native-freeze --port /dev/ttyACM0 --key-file key.bin --capture capture.cf --output historical.json --tx 7E0 --rx 7E8 --vin VIN --frame 00 --confirm-physical-channel\n"
        "  camarodiag-native --j1979-freeze-native --port /dev/ttyACM0 --key-file key.bin --capture capture.cf --output rapport.json --tx 7E0 --rx 7E8 --vin VIN --frame 00 --pid 0C --budget-ms 60000 --confirm-physical-channel\n"
        "  camarodiag-native --inspect-j1979-freeze-native-prefix CAPTURE.cf VIN PREFIX.json\n"
        "  camarodiag-native --inspect-j1979-freeze-native CAPTURE.cf VIN REPORT.json\n"
        "  camarodiag-native --verify-j1979-freeze-native-prefix CAPTURE.cf PREFIX.json PROOF.json VIN\n"
        "  camarodiag-native --verify-j1979-freeze-native CAPTURE.cf REPORT.json PROOF.json VIN\n"
        "  camarodiag-native --j1979-elm-can-maintenance --profile 6 --port /dev/ttyUSB0 --operation clear --tx 7E0 --rx 7E8 --vin VIN --budget-ms 60000 --journal-directory DIR --journal-name operation.cm --output report.json --confirm-physical-channel --acknowledge-maintenance-warning [--extended] [--adapter-capture trace.ecr] [--adapter-journal trace.ejr] [--baseline-output baseline.json]\n"
        "  camarodiag-native j1979-clear|j1979-evap --interface can0 --tx 7E0 --rx 7E8 --vin VIN --output report.json [--fr]\n"
        "  camarodiag-native --j1979-maintenance-can --operation clear --interface can0 --tx 7E0 --rx 7E8 --vin VIN --budget-ms 60000 --journal-directory PRIVATE_DIR --journal-name session.cm --output report.json --confirm-physical-channel --acknowledge-maintenance-warning [--baseline-output baseline.json]\n"
        "  camarodiag-native --j1979-maintenance-usb --operation clear --port /dev/ttyACM0 --key-file key.bin --journal session.cm --output report.json --tx 7E0 --rx 7E8 --vin VIN --budget-ms 60000 --confirm-physical-channel --acknowledge-maintenance-warning\n"
        "  camarodiag-native --j1979-maintenance-archive --operation clear --port /dev/ttyACM0 --key-file key.bin --journal recovered.cm --output recovery.json --tx 7E0 --rx 7E8 --vin VIN --budget-ms 60000 --confirm-physical-channel\n"
        "  camarodiag-native --inspect-j1979-maintenance JOURNAL.cm VIN REPORT.json\n"
        "  camarodiag-native --inspect-j1979-maintenance-prefix JOURNAL.cm VIN REPORT.json\n"
        "  camarodiag-native --verify-j1979-maintenance JOURNAL.cm REPORT.json PROOF.json VIN\n"
        "  camarodiag-native --verify-j1979-maintenance-prefix JOURNAL.cm REPORT.json PROOF.json VIN\n"
        "  camarodiag-native --verify-j1979-maintenance-archive JOURNAL.cm ARCHIVE.json PROOF.json VIN\n"
        "  camarodiag-native --j1979-usb --port /dev/ttyACM0 --key-file key.bin --capture session.cj --output report.json --tx 7E0 --rx 7E8 --vin VIN --budget-ms 60000 --confirm-physical-channel\n"
        "  camarodiag-native record-j1979-capture --port /dev/ttyACM0 --key-file FILE --tx 0x7E0 --rx 0x7E8 --vehicle LABEL --ecu LABEL --connector LABEL --capture RAW --output REPORT [--vin VIN] [--budget-ms N] [--extended]\n"
        "  camarodiag-native --inspect-j1979-campaign CAPTURE.cj VIN REPORT.json\n"
        "  camarodiag-native --verify-j1979-campaign CAPTURE.cj REPORT.json PROOF.json VIN\n"
        "  camarodiag-native --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --baud 38400 --output responders.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-legacy --port /dev/ttyUSB0 --protocol 2 --source discover --budget 15 --output responders.json --confirm-dedicated-adapter\n"
        "  camarodiag-native --j1979-legacy --port /dev/ttyUSB0 --protocol 2 --output anonymous.json --confirm-dedicated-adapter\n"
        "  Legacy CLI accepts --budget SECONDS (maximum 600) or --budget-ms MS; source discover is read-only PID00 and never auto-selects an ECU.\n"
        "  camarodiag-native --j1979-legacy --port /dev/ttyUSB0 --protocol 2 --source 10 --output selected-no-declared-vin.json --confirm-dedicated-adapter\n"
        "  Source-only scan is read-only and does not generate a VIN-bound LSR/1 capture or establish physical ECU authenticity.\n"
        "  camarodiag-native --j1979-legacy --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --capture scan.lsr --output scan.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-legacy-freeze --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --frame 00 --pid 0C --capture freeze.lfr --output freeze.json --confirm-physical-channel\n"
        "  camarodiag-native --inspect-j1979-legacy-freeze PROTOCOL SOURCE VIN CAPTURE.lfr REPORT.json\n"
        "  camarodiag-native --verify-j1979-legacy-freeze PROTOCOL SOURCE VIN CAPTURE.lfr REPORT.json PROOF.json\n"
        "  camarodiag-native --j1979-legacy-live --port /dev/ttyUSB0 --protocol 2 --source 10 --vin VIN --pid 0C --cycles 30 --interval-ms 1000 --capture session.llr --output live.json --confirm-physical-channel [--raw-only] [--csv SAMPLES.csv]\n"
        "  camarodiag-native --inspect-j1979-legacy-live PROTOCOL SOURCE VIN CAPTURE.llr REPORT.json\n"
        "  camarodiag-native --verify-j1979-legacy-live PROTOCOL SOURCE VIN CAPTURE.llr REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-legacy-journal PROTOCOL SOURCE VIN JOURNAL.lj REPORT.json\n"
        "  camarodiag-native --project-j1979-legacy-live-journal 2 10 VIN SESSION.lj NUMERIC.json\n"
        "  camarodiag-native --export-j1979-legacy-live-journal-csv 2 10 VIN SESSION.lj SAMPLES.csv\n"
        "  camarodiag-native --verify-j1979-legacy-live-journal-csv 2 10 VIN SESSION.lj SAMPLES.csv PROOF.json\n"
        "  camarodiag-native --verify-j1979-legacy-live-journal 2 10 VIN SESSION.lj NUMERIC.json PROOF.json\n"
        "  camarodiag-native --export-j1979-legacy-live-journal-raw-csv 2 10 VIN SESSION.lj RAW.csv\n"
        "  camarodiag-native --verify-j1979-legacy-live-journal-raw-csv 2 10 VIN SESSION.lj RAW.csv PROOF.json\n"
        "  camarodiag-native --recover-j1979-legacy-journal PROTOCOL SOURCE VIN JOURNAL.lj CAPTURE\n"
        "  camarodiag-native --verify-j1979-legacy-journal-capture PROTOCOL SOURCE VIN JOURNAL.lj CAPTURE PROOF.json\n"
        "  camarodiag-native --verify-j1979-legacy-journal-report PROTOCOL SOURCE VIN JOURNAL.lj CAPTURE REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-legacy-scan PROTOCOL SOURCE VIN CAPTURE.lsr REPORT.json\n"
        "  camarodiag-native --verify-j1979-legacy-scan PROTOCOL SOURCE VIN CAPTURE.lsr REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-historical-can-maintenance VIN REPORT.json BASELINE.json|- PROOF.json\n"
        "  camarodiag-native --inspect-j1979-legacy-maintenance VIN FINAL.json BASELINE.json INTENT.json PROOF.json\n"
        "  camarodiag-native legacy-mutation --help\n"
        "  camarodiag-native --j1979-legacy-maintenance --operation clear --port /dev/ttyUSB0 --protocol 2 --engine-source 10 --source 10 --vin VIN --baseline baseline.json --intent intent.json --output result.json --confirm-functional-scope --acknowledge-maintenance-warning\n"
        "  camarodiag-native --inspect-j1979-legacy-discovery PROTOCOL RAW_RESPONSE RAW_ATDPN REPORT.json\n"
        "  camarodiag-native inspect-socketcan-journal --journal CAPTURE.scj --tx 7E0 --rx 7E8 (--vin VIN | --discover-vin) --output PROOF.json\n"
        "  camarodiag-native recover-socketcan-report --journal CAPTURE.scj --tx 7E0 --rx 7E8 (--vin VIN | --discover-vin) --output REPORT.json\n"
        "  camarodiag-native verify-socketcan-journal --journal CAPTURE.scj --report REPORT.json --tx 7E0 --rx 7E8 (--vin VIN | --discover-vin) --output PROOF.json\n"
        "  camarodiag-native --inspect-j1979-native-live TX RX VIN REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-native-can-plan TX RX VIN REPORT.json PROOF.json\n"
        "  camarodiag-native --compare-j1979-dpf-reports TX RX VIN FIRST.json SECOND.json COMPARISON.json\n"
        "  camarodiag-native --assess-j1979-gm-dpf WORKSHEET.json (offline JSON assessment to stdout)\n"
        "  camarodiag-native --inspect-gmlan-envelope tx|rx DATA_HEX (assembled application payload, offline only)\n"
        "  camarodiag-native --inspect-flexfuel-cross-os FIRST_BIN SECOND_BIN (offline structural anchors)\n"
        "  camarodiag-native --inspect-e39-diagnostic-dispatch ORIGINAL_BIN (offline OS 12648907)\n"
        "  camarodiag-native --inspect-gds-calibration-history per-slot|global be|le DATA_HEX [SECOND_DATA_HEX] (92 data bytes each, offline preview or comparison)\n"
        "  camarodiag-native --audit-j1979-scr-history BEFORE_HEX AFTER_HEX DECLARED_KM (conditional offline review)\n"
        "      Linux, Windows or pinned Android CAN archives; ordered observations only, no verified chronology or activation.\n"
        "  camarodiag-native --inspect-j1979-dpf-report TX RX VIN REPORT.json ASSESSMENT.json\n"
        "      Read-only replay; no regeneration request, no manufacturer authorization.\n"
        "  camarodiag-native --inspect-j1979-native-can-discovery TX RX REPORT.json PROOF.json\n"
        "  camarodiag-native verify-legacy-discovery --report REPORT.json --output PROOF.json\n"
        "  camarodiag-native compare-legacy-discovery-scan --discovery DISCOVERY.json --scan SCAN.json --output PROOF.json\n"
        "  camarodiag-native verify-native-live-projection --report RAW.json --projection NUMERIC.json --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "  camarodiag-native project-native-live --report REPORT.json --tx 7E0 --rx 7E8 --vin VIN --output PROJECTION.json\n"
        "  camarodiag-native project-live-evidence --scj SESSION.scj --tx 7E0 --rx 7E8 --vin VIN --output NUMERIC.json\n"
        "  camarodiag-native export-raw-live-csv --scj SESSION.scj --tx 7E0 --rx 7E8 --vin VIN --output RAW.csv\n"
        "  camarodiag-native verify-raw-live-csv --ecp SESSION.ecp --profile 6 --tx 7E0 --rx 7E8 --vin VIN --csv RAW.csv --output PROOF.json\n"
        "  camarodiag-native export-live-evidence-csv --ecp SESSION.ecp --profile 6 --tx 7E0 --rx 7E8 --vin VIN --output SAMPLES.csv\n"
        "  camarodiag-native verify-live-evidence-csv --scj SESSION.scj --csv SAMPLES.csv --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "  camarodiag-native verify-live-evidence --scj SESSION.scj --projection NUMERIC.json --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "    Select exactly one of --scj, --ecp, --cl1, --report; --profile is required only for ECP.\n"
        "  camarodiag-native project-cl1-live --capture CAPTURE.cl --tx 7E0 --rx 7E8 --vin VIN --output NUMERIC.json\n"
        "  camarodiag-native export-cl1-live-csv --capture CAPTURE.cl --tx 7E0 --rx 7E8 --vin VIN --output SAMPLES.csv\n"
        "  camarodiag-native verify-cl1-live-projection --capture CAPTURE.cl --projection NUMERIC.json --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "  camarodiag-native --j1979-mode09-socketcan --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode09-read --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --info-type 06 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode06-discover --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode06-elm-discover --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode06-campaign --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 30000 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode06-elm-campaign --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 30000 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --verify-j1979-mode06-campaign REPORT.json REVIEW.json\n"
        "  camarodiag-native --extract-j1979-mode06-campaign-mid REPORT.json 21 NEW.json\n"
        "  camarodiag-native --verify-j1979-mode06-inventory REPORT.json REVIEW.json\n"
        "  camarodiag-native --j1979-mode06-read --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --mid 21 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode06-elm-read --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --mid 21 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode09-elm-discover --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode09-elm-read --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --info-type 06 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --verify-j1979-elm-monitor-trace REPORT.json TRACE.json REVIEW.json\n"
        "  camarodiag-native --verify-j1979-mode06-report SOURCE.json NEW_REVIEW.json\n"
        "  camarodiag-native --j1979-mode08-discover --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode08-elm-discover --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --verify-j1979-mode08-inventory SOURCE.json NEW_REVIEW.json\n"
        "  camarodiag-native --j1979-pids --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --j1979-mode 1 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-elm-pids --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --j1979-mode 2 --freeze-frame 7 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --verify-j1979-pids-report SOURCE.json NEW_REVIEW.json\n"
        "  camarodiag-native --j1979-mode09-campaign --interface can0 --tx 7E0 --rx 7E8 --baud 500000 --timeout-ms 10000 --output-json NEW.json --confirm-physical-channel\n"
        "  camarodiag-native --j1979-mode09-elm-campaign --port /dev/ttyUSB0 --serial-baud 38400 --profile 6 --tx 7E0 --rx 7E8 --timeout-ms 10000 --output-json NEW.json --trace-output TRACE.json --confirm-physical-channel\n"
        "  camarodiag-native --verify-j1979-mode09-campaign SOURCE.json REVIEW.json\n"
        "  camarodiag-native --extract-j1979-mode09-campaign-type SOURCE.json 06 NEW.json\n"
        "  camarodiag-native --verify-j1979-mode09-report MODE09-CAN.json REVIEW.json\n"
        "  camarodiag-native --inspect-j1979-mode09-data 0902 4902013147314641315258585230313233343536 mode09-data.json\n"
        "  camarodiag-native --verify-j1979-mode09-data-report PHYSICAL.json NEW_REVIEW.json\n"
        "  camarodiag-native --inspect-j1979-mode09-availability 0920 492080000001 mode09.json\n"
        "  camarodiag-native --inspect-j1979-mode06-availability 0600 460080000001 availability.json\n"
        "  camarodiag-native --inspect-j1979-application 010C 410C1AF8 application.json\n"
        "  camarodiag-native --inspect-j1979-mode06-tests 0621 462180240064000000C82181240065000000C8 tests.json\n"
        "  camarodiag-native --inspect-j1979-live-portable CAPTURE.cl VIN REPORT.json\n"
        "  camarodiag-native --verify-j1979-live-portable CAPTURE.cl VIN REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-live-portable-prefix CAPTURE.cl VIN REPORT.json\n"
        "  camarodiag-native --verify-j1979-live-portable-prefix CAPTURE.cl VIN REPORT.json PROOF.json\n"
        "  camarodiag-native --compare-j1979-cl1-scalar --capture A.cl --capture B.cl --tx 7E0 --rx 7E8 --vin VIN --output COMPARISON.json [--extended]\n"
        "  camarodiag-native --verify-j1979-cl1-scalar-comparison --capture A.cl --capture B.cl --tx 7E0 --rx 7E8 --vin VIN --comparison COMPARISON.json --output PROOF.json [--extended]\n"
        "  camarodiag-native project-cl1-scalar --capture CAPTURE.cl --tx 7E0 --rx 7E8 --vin VIN --output SCALAR.json\n"
        "  camarodiag-native export-cl1-scalar-csv --capture CAPTURE.cl --tx 7E0 --rx 7E8 --vin VIN --output SCALAR.csv\n"
        "  camarodiag-native verify-cl1-scalar --capture CAPTURE.cl --projection SCALAR.json --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "  camarodiag-native verify-cl1-scalar-csv --capture CAPTURE.cl --csv SCALAR.csv --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "  camarodiag-native --export-j1979-live-native-raw-csv CAPTURE.cl VIN RAW.csv\n"
        "  camarodiag-native --verify-j1979-live-native-raw-csv CAPTURE.cl VIN RAW.csv PROOF.json\n"
        "  camarodiag-native --project-j1979-live-native CAPTURE.cl VIN SCALAR.json\n"
        "  camarodiag-native --export-j1979-live-native-values-csv CAPTURE.cl VIN SCALAR.csv\n"
        "  camarodiag-native --verify-j1979-live-native-projection CAPTURE.cl VIN SCALAR.json [PROOF.json]\n"
        "  camarodiag-native --verify-j1979-live-native-values-csv CAPTURE.cl VIN SCALAR.csv [PROOF.json]\n"
        "    Shared offline Windows/Linux CLI: pair replayed from original plan, 0 complete, 7 incomplete, 2 rejected.\n"
        "    Scalar JSON is the portable Android/Windows contract. The enriched native projection is separate.\n"
        "  camarodiag-native export-native-live-csv --report REPORT.json --tx 7E0 --rx 7E8 --vin VIN --output SAMPLES.csv\n"
        "  camarodiag-native export-legacy-live-csv --capture CAPTURE.llr --protocol 2 --source 10 --vin VIN --output SAMPLES.csv\n"
        "  camarodiag-native verify-legacy-live-csv --capture CAPTURE.llr --protocol 2 --source 10 --vin VIN --csv SAMPLES.csv --output PROOF.json\n"
        "  camarodiag-native export-legacy-live-raw-csv --capture CAPTURE.llr --protocol 2 --source 10 --vin VIN --output RAW.csv\n"
        "  camarodiag-native verify-legacy-live-raw-csv --capture CAPTURE.llr --protocol 2 --source 10 --vin VIN --csv RAW.csv --output PROOF.json\n"
        "  camarodiag-native compare-native-live --report A.json --report B.json --tx 7E0 --rx 7E8 --vin VIN --output PROOF.json\n"
        "    Sources: --cl1 CAPTURE.cl, --scj JOURNAL.scj, --ecp CAMPAIGN.ecp or --report RAW.json; 2 to 16 sources.\n"
        "    Specify --profile 6/7/8/9 for all ECP sources. Identical replayed raw reports cannot count twice.\n"
        "  camarodiag-native compare-legacy-live --recording A.llr --recording B.lj --protocol 2 --source 10 --vin VIN --output PROOF.json\n"
        "  camarodiag-native verify-legacy-live-comparison --recording A.llr --recording B.lj --protocol 2 --source 10 --vin VIN --comparison COMPARISON.json --output PROOF.json\n"
        "    Compare 2 to 16 original numeric legacy recordings; no time alignment or diagnostic verdict.\n"
        "  camarodiag-native compare-live --report A.json --report B.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native inspect-native-freeze --capture CAPTURE.cf --output REPORT.json\n"
        "  camarodiag-native inspect-native-freeze-prefix --capture CAPTURE.cf --vin VIN --output PREFIX.json\n"
        "  camarodiag-native verify-native-freeze-prefix --capture CAPTURE.cf --report PREFIX.json --vin VIN --output PROOF.json\n"
        "  camarodiag-native verify-native-freeze --capture CAPTURE.cf --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native export-j1979-capture --input CAPTURE.cj --vehicle VEHICLE --ecu ECU --connector CONNECTOR [--vin VIN] --output REPORT.json\n"
        "    --j1979-capture is an equivalent alias; offline, no adapter or interpreter.\n"
        "  camarodiag-native verify-j1979-capture --capture CAPTURE.cj1 --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-can-mutation --report REPORT.json [--baseline BASE.json] [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-legacy-mutation --report REPORT.json [--baseline BASE.json] [--intent INTENT.json] [--vin VIN] --output PROOF.json\n"
        "    Native legacy reports require an independent VIN; attempted operations require baseline and intent.\n"
        "  camarodiag-native verify-live --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-freeze --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-legacy-freeze --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-legacy --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-network-journals --report NETWORK.json --journal-directory DIR --interface can0 (--vin VIN | --discover-vin) --output PROOF.json\n"
        "  camarodiag-native verify-network --report REPORT.json [--vin VIN] --output PROOF.json\n"
        "  camarodiag-native verify-scan-can --report REPORT.json --output PROOF.json [--vin VIN] [--tx TX --rx RX]\n"
        "    Supply independent TX/RX for a native scan; omit both for an original Python SocketCAN export.\n"
        "  camarodiag-native --inspect-j1979-historical-can-network VIN|- REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-historical-can-plan historical|android|socketcan VIN|- REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-can-discovery-report REPORT.json PROOF.json\n"
        "  camarodiag-native --inspect-j1979-historical-legacy-discovery REPORT.json PROOF.json\n"
        "  camarodiag-native --bind-j1979-historical-legacy-discovery PROTOCOL SOURCE VIN DISCOVERY.json CAPTURE.lsr PROOF.json\n"
        "  camarodiag-native --inspect-j1979-catalogue live|freeze CATALOGUE REFERENCE SHA256 OUTPUT\n"
        "  camarodiag-native inspect-catalogue|inspect-freeze-catalogue --catalogue FILE --reference FILE --reference-sha256 SHA256 --output JSON\n"
        "  camarodiag-native project-live --catalogue FILE --reference FILE --reference-sha256 SHA256 --report FILE --vin VIN --output JSON\n"
        "  camarodiag-native project-native-live|project-native-freeze --catalogue FILE --reference FILE --reference-sha256 SHA256 --capture FILE --vin VIN --output JSON\n"
        "  camarodiag-native verify-native-projection|verify-native-freeze-projection --catalogue FILE --reference FILE --reference-sha256 SHA256 --capture FILE --vin VIN --projection JSON\n"
        "  camarodiag-native verify-projection|verify-local-projection --catalogue FILE --reference FILE --reference-sha256 SHA256 --report FILE --vin VIN --projection JSON\n"
        "    Historical v1 catalogue reports; archived declared scope, no physical vehicle authentication.\n"
        "  camarodiag-native --project-j1979-catalogue cl1|cf1|llr1|lj1|scj1|ecp1|report|historical-can|historical-legacy CATALOGUE REFERENCE SHA256 CAPTURE VIN OUTPUT [PROTOCOL SOURCE | TX RX [PROFILE]]\n"
        "  camarodiag-native --verify-j1979-catalogue cl1|cf1|llr1|lj1|scj1|ecp1|report|historical-can|historical-legacy CATALOGUE REFERENCE SHA256 CAPTURE VIN PROJECTION PROOF [PROTOCOL SOURCE | TX RX [PROFILE]]\n"
        "  camarodiag-native --export-j1979-catalogue-csv cl1|cf1|llr1|lj1|scj1|ecp1|report|historical-can|historical-legacy CATALOGUE REFERENCE SHA256 CAPTURE VIN OUTPUT [PROTOCOL SOURCE | TX RX [PROFILE]]\n"
        "  camarodiag-native --verify-j1979-catalogue-csv cl1|cf1|llr1|lj1|scj1|ecp1|report|historical-can|historical-legacy CATALOGUE REFERENCE SHA256 CAPTURE VIN CSV PROOF [PROTOCOL SOURCE | TX RX [PROFILE]]\n"
        "  camarodiag-native --help\n"
        "Examples:\n"
        "  camarodiag-native --inspect-j1979-freeze-native-prefix incomplete.cf 2G1FA1E30D7654321 partial.json\n"
        "  camarodiag-native --verify-j1979-freeze-native-prefix incomplete.cf partial.json proof.json 2G1FA1E30D7654321\n"
        "Live acquisition: explicit CU/2 proof and local confirmation; offline commands send nothing.\n"
        "Never treats a CRC as cryptographic ECU proof. No automatic retry or write service.\n");
}
static int historical_legacy_discovery_cli(const char* path,const char* output){
    try{
        input original{},again{};
        constexpr std::size_t max_size=4*1024*1024;
        if(!load_regular(path,max_size,&original))return error("Bounded historical discovery report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const auto result=cd::legacy::history::inspect(cd::json::parse(raw,max_size));
        const auto proof=cd::legacy::history::report(result,original.digest);
        if(!load_regular(path,max_size,&again)||!same_input(&original,&again))return error("Historical report changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Discovery proof destination unavailable");
        if(fputs(proof.c_str(),stdout)==EOF||fflush(stdout)==EOF)return error("Discovery proof console output failed");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int bind_legacy_discovery_cli(const char* protocol_arg,const char* source_arg,const char* vin,
    const char* discovery_path,const char* capture_path,const char* output){
    try{
        uint32_t protocol_num=0;
        if(!decimal_uint32(protocol_arg,&protocol_num)||protocol_num<1||protocol_num>5)
            return error("Explicit protocol 1..5 required");
        const auto p=static_cast<cd::legacy::Protocol>(protocol_num);
        const auto source_bytes=cd::legacy::unhex(source_arg);
        if(source_bytes.size()!=1||!cd::legacy::valid_source(source_bytes[0]))
            return error("Explicit two-digit source required");
        input discovery{},capture{},d_again{},c_again{};
        constexpr std::size_t json_max=4*1024*1024;
        if(!load_regular(discovery_path,json_max,&discovery)||
            !load_regular(capture_path,cd::legacy::scan_max_capture,&capture))
            return error("Bounded regular discovery report and LSR/1 capture required");
        const std::string_view raw(reinterpret_cast<const char*>(discovery.bytes.get()),discovery.length);
        const auto verified=cd::legacy::history::inspect(cd::json::parse(raw,json_max));
        const auto result=cd::legacy::history::bind_capture(verified,
            cd::legacy::Bytes(capture.bytes.get(),capture.length),p,source_bytes[0],vin);
        const auto proof=cd::legacy::history::binding_report(result,discovery.digest,capture.digest);
        if(!load_regular(discovery_path,json_max,&d_again)||!same_input(&discovery,&d_again)||
            !load_regular(capture_path,cd::legacy::scan_max_capture,&c_again)||!same_input(&capture,&c_again))
            return error("Discovery or capture changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Binding proof destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int historical_can_discovery_cli(const char* path,const char* output){
    try{
        constexpr std::size_t maximum=4*1024*1024;
        input original{},again{};
        if(!load_regular(path,maximum,&original))return error("Bounded CAN discovery report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const auto inspected=cd::network::history::inspect_discovery(cd::json::parse(raw,maximum));
        const auto proof=cd::network::history::report(inspected,original.digest);
        if(!load_regular(path,maximum,&again)||!same_input(&original,&again))return error("CAN discovery report changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("CAN discovery proof destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int historical_can_plan_cli(const char* order,const char* vin,const char* path,const char* output){
    try{
        const std::string_view mode(order);
        if(mode!="historical"&&mode!="android"&&mode!="socketcan")
            return error("Explicit historical, android or socketcan format required");
        std::optional<std::string> expected;
        if(std::string_view(vin)!="-")expected=vin;
        constexpr std::size_t maximum=16*1024*1024;
        input original{},again{};
        if(!load_regular(path,maximum,&original))return error("Bounded physical report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const auto body=cd::json::parse_report(raw,maximum);
        const auto result=mode=="socketcan"?cd::network::history::inspect_socketcan_export(body,expected):
            cd::network::history::inspect_plan(body,mode=="android"?cd::network::history::PlanOrder::android:
                cd::network::history::PlanOrder::historical,expected);
        const auto proof=cd::network::history::plan_report(result,original.digest);
        if(!load_regular(path,maximum,&again)||!same_input(&original,&again))return error("Physical report changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Physical plan proof destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int historical_can_network_cli(const char* vin,const char* path,const char* output){
    try{
        std::optional<std::string> expected;
        if(std::string_view(vin)!="-")expected=vin;
        constexpr std::size_t maximum=32*1024*1024;
        input original{},again{};
        if(!load_regular(path,maximum,&original))return error("Bounded CAN network report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const auto result=cd::network::history::inspect_network(cd::json::parse_report(raw,maximum),expected);
        const auto proof=cd::network::history::report(result,original.digest);
        if(!load_regular(path,maximum,&again)||!same_input(&original,&again))return error("Network report changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Network proof destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int native_can_plan_cli(const char* tx_text,const char* rx_text,const char* vin,const char* path,const char* output,bool live=false,bool discovery=false,bool dpf=false){
    try{
        auto parse_id=[](std::string_view s){
            std::uint32_t n{};
            const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n,16);
            if(s.empty()||s.size()>8||ec!=std::errc{}||end!=s.data()+s.size()||n>0x1fffffffu)
                throw std::invalid_argument("Explicit hexadecimal CAN identifier required");
            return n;
        };
        const std::size_t maximum=live?64u*1024u*1024u:32u*1024u*1024u;
        input original{},again{};
        if(!load_regular(path,maximum,&original))return error("Bounded native physical report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const cd::network::Pair pair{parse_id(tx_text),parse_id(rx_text)};
        const auto root=cd::json::parse_report(raw,maximum);
        std::string inspection;
        if(live)inspection=cd::network::history::native_live_report(
            cd::network::history::inspect_native_live(root,pair,vin));
        else{
            const auto checked=discovery?cd::network::history::inspect_native_discovery(root,pair):
                cd::network::history::inspect_native_plan(root,pair,vin);
            inspection=dpf?cd::network::history::native_dpf_report(checked):
                cd::network::history::native_plan_report(checked);
        }
        const auto proof="{\"source_sha256\":"+cd::json::quote(original.digest)+",\"inspection\":"+inspection+"}\n";
        if(!load_regular(path,maximum,&again)||!same_input(&original,&again))return error("Native physical report changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Native physical proof destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int gm_dpf_worksheet_cli(int argc,char** argv){
    if(argc!=3||!*argv[2]||std::string_view(argv[2]).starts_with("--"))
        return error("Usage: --assess-j1979-gm-dpf WORKSHEET.json");
    try{
        input snapshot{};
        if(!load_regular(argv[2],65536,&snapshot))return error("Invalid worksheet file");
        const auto report=cd::j1979::mode08::evaluate_gm_worksheet(
            {reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length},snapshot.digest);
        printf("%s\n",report.c_str());
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int native_dpf_comparison_cli(const char* tx,const char* rx,const char* vin,
        const char* first_path,const char* second_path,const char* output){
    try{
        const auto parse_id=[](std::string_view s){
            std::uint32_t n{};
            const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n,16);
            if(s.empty()||s.size()>8||ec!=std::errc{}||end!=s.data()+s.size()||n>0x1fffffffu)
                throw std::invalid_argument("Explicit hexadecimal CAN identifier required");
            return n;
        };
        constexpr std::size_t maximum=32u*1024u*1024u;
        input first{},second{},again_first{},again_second{};
        if(!load_regular(first_path,maximum,&first)||!load_regular(second_path,maximum,&second)||
            !separate(&first,&second))
            return error("Two distinct bounded CAN scan reports required");
        const cd::network::Pair pair{parse_id(tx),parse_id(rx)};
        const auto inspect=[&](const input& snapshot){
            const auto root=cd::json::parse_report(
                {reinterpret_cast<const char*>(snapshot.bytes.get()),snapshot.length},maximum);
            return cd::network::history::inspect_dpf_archive(root,pair,vin);
        };
        const auto first_checked=inspect(first);
        const auto second_checked=inspect(second);
        const auto comparison=cd::network::history::native_dpf_comparison(first_checked,second_checked);
        const auto proof="{\"first_sha256\":"+cd::json::quote(first.digest)+
            ",\"second_sha256\":"+cd::json::quote(second.digest)+",\"comparison\":"+comparison+"}\n";
        if(!load_regular(first_path,maximum,&again_first)||!same_input(&first,&again_first)||
            !load_regular(second_path,maximum,&again_second)||!same_input(&second,&again_second))
            return error("Native DPF comparison input changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Native DPF comparison destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_network_journal_cli(int argc,char** argv){
    const char* report=nullptr;const char* directory=nullptr;const char* vin=nullptr;const char* interface=nullptr;const char* output=nullptr;
    bool discover=false;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(key=="--discover-vin"){
            if(discover||vin)return error("Choose exactly one independent VIN scope");
            discover=true;continue;
        }
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing network journal option value");
        const char* value=argv[i++];
        if(key=="--report"&&!report)report=value;
        else if(key=="--journal-directory"&&!directory)directory=value;
        else if(key=="--vin"&&!vin&&!discover&&cf1_valid_vin(value))vin=value;
        else if(key=="--interface"&&!interface)interface=value;
        else if(key=="--output"&&!output)output=value;
        else return error("Unexpected or duplicate network journal option");
    }
    if(!report||!directory||(!vin&&!discover)||!interface||!output)return error("Network report, directory, independent interface/VIN scope and output required");
    try{
        constexpr std::size_t maximum=64u*1024u*1024u;
        input original{},again{};
        if(!load_regular(report,maximum,&original))return error("Bounded native network report required");
        const auto root=cd::json::parse_report({reinterpret_cast<const char*>(original.bytes.get()),original.length},maximum);
        const auto scope=cd::network::history::inspect_network(root,discover?std::nullopt:std::optional<std::string>{vin});
        if(discover&&scope.vin)return error("Raw discovery verification requires an undeclared VIN");
        auto journals=cd::network::history::load_network_journals(directory,scope.selected);
        const auto proof=cd::network::history::verify_network_journals(root,journals,discover?"":vin,interface,original.digest);
        const auto encoded=cd::json::serialize(proof)+"\n";
        if(!load_regular(report,maximum,&again)||!same_input(&original,&again))return error("Network report changed");
        if(!atomic_create(output,encoded.data(),encoded.size()))return error("Network journal proof destination unavailable");
        return proof.at("completed").boolean()?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int socket_campaign_cli(int argc,char** argv,std::string_view command){
    const char* path=nullptr;const char* report=nullptr;const char* output=nullptr;
    const char* vin=nullptr;const char* tx=nullptr;const char* rx=nullptr;
    bool discover=false;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(key=="--discover-vin"){
            if(discover||vin)return error("Choose exactly one independent VIN scope");
            discover=true;continue;
        }
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing SocketCAN journal argument");
        const char* value=argv[i++];
        if(key=="--journal"&&!path)path=value;
        else if(key=="--report"&&!report&&command=="verify-socketcan-journal")report=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin&&!discover&&cf1_valid_vin(value))vin=value;
        else if(key=="--tx"&&!tx)tx=value;
        else if(key=="--rx"&&!rx)rx=value;
        else return error("Unexpected or duplicate SocketCAN journal option");
    }
    if(!path||!output||(!vin&&!discover)||!tx||!rx||(command=="verify-socketcan-journal"&&!report))
        return error("SocketCAN journal, independent TX/RX/VIN and new output required");
    try{
        const auto id=[](std::string_view s){
            std::uint32_t n{};const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n,16);
            if(s.empty()||s.size()>8||ec!=std::errc{}||end!=s.data()+s.size()||n>0x1fffffffu)
                throw std::invalid_argument("Invalid independent CAN ID");
            return n;
        };
        input original{},again{},saved{},saved_again{};
        if(!load_regular(path,cd::socketcampaign::max_journal,&original))return error("Invalid bounded SCJ file");
        const bool prefix=command=="inspect-socketcan-journal";
        const auto journal=cd::socketcampaign::decode({original.bytes.get(),original.length},prefix);
        if(journal.plan.vin!=(discover?"":vin)||journal.plan.tx!=id(tx)||journal.plan.rx!=id(rx))
            return error("SocketCAN journal differs from independent selected scope");
        const auto replay=cd::socketcampaign::replay(journal);
        std::string result;
        if(command=="recover-socketcan-report"){
            if(!journal.terminal||replay.prefix||replay.report.empty())return error("Cannot recover a report from a prefix");
            result=replay.report;
        }else{
            auto proof=cd::socketcampaign::proof(journal,replay,original.digest).object();
            if(report){
                if(!load_regular(report,cd::socketcampaign::max_report,&saved)||!separate(&original,&saved))
                    return error("Distinct bounded SCJ report required");
                const bool equal=saved.length==replay.report.size()&&
                    !memcmp(saved.bytes.get(),replay.report.data(),saved.length);
                proof.emplace("source_report_sha256",cd::json::Value{std::string(saved.digest)});
                proof.emplace("report_consistent",cd::json::Value{equal});
                if(!equal)return error("SCJ report differs from callback replay");
                if(!load_regular(report,cd::socketcampaign::max_report,&saved_again)||!same_input(&saved,&saved_again))
                    return error("SCJ report changed during verification");
            }
            result=cd::json::serialize(cd::json::Value{std::move(proof)})+"\n";
        }
        if(!load_regular(path,cd::socketcampaign::max_journal,&again)||!same_input(&original,&again))
            return error("SCJ changed during inspection");
        if(!atomic_create(output,result.data(),result.size()))return error("SCJ output unavailable");
        return replay.completed&&!replay.prefix?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
// Shared positional CL/1 CLI used by the Windows bridge. The CAN pair is
// replayed from the capture plan; the caller still supplies an independent
// VIN. This compatibility path is offline only and does not open an ECU.
static int cl1_raw_csv_cli(const char* source,const char* vin,const char* output,const char* saved=nullptr){
    if(!cf1_valid_vin(vin))return error("Independent CL/1 VIN required");
    try{
        input raw{};
        if(!load_regular(source,CL1_MAX_CAPTURE,&raw))return error("Invalid bounded CL/1 source");
        const auto exported=cd::network::history::export_cl1_raw_csv({raw.bytes.get(),raw.length},vin);
        if(saved){
            constexpr std::size_t csv_limit=40u*1024u*1024u;
            input candidate{};
            if(!load_regular(saved,csv_limit,&candidate)||!separate(&raw,&candidate))
                return error("Distinct bounded raw CSV required");
            const bool consistent=std::string_view(reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length)==exported.content;
            using V=cd::json::Value;
            const auto proof=cd::json::serialize(V{V::Object{
                {"schema",V{std::string("camarodiag-j1979-cl1-raw-csv-verification-v1")}},
                {"consistent",V{consistent}},{"execution_completed",V{consistent&&exported.source_completed}},
                {"samples",V{cd::json::Integer{std::to_string(exported.samples)}}},
                {"capture_sha256",V{std::string(raw.digest)}},{"csv_sha256",V{std::string(candidate.digest)}},
                {"physical_vehicle_verified",V{false}},{"authenticated",V{false}},{"permits_programming",V{false}}
            }})+"\n";
            if(!recheck_input(saved,csv_limit,candidate)||!recheck_input(source,CL1_MAX_CAPTURE,raw))
                return error("CL/1 or CSV changed during verification");
            if(!atomic_create(output,proof.data(),proof.size()))return error("New raw CSV proof unavailable");
            return !consistent?2:exported.source_completed?0:7;
        }
        if(!recheck_input(source,CL1_MAX_CAPTURE,raw))return error("CL/1 source changed");
        if(!atomic_create(output,exported.content.data(),exported.content.size()))
            return error("New raw CSV destination unavailable");
        printf("{\"schema\":\"camarodiag-j1979-native-live-csv-export-v1\","
            "\"verified\":true,\"execution_completed\":%s,\"capture_sha256\":\"%s\","
            "\"samples\":%zu,\"physical_vehicle_verified\":false,\"permits_programming\":false}\n",
            exported.source_completed?"true":"false",raw.digest,exported.samples);
        return exported.source_completed?0:7;
    }catch(const std::exception& e){return error(e.what());}
}
static int cl1_scalar_compat_cli(int argc,char** argv,std::string_view op){
    const bool verify_csv=op=="--verify-j1979-live-native-values-csv";
    const bool verify=op=="--verify-j1979-live-native-projection"||verify_csv;
    const bool csv=op=="--export-j1979-live-native-values-csv";
    if((verify&&(argc!=5&&argc!=6))||(!verify&&argc!=5))
        return error("Expected original CL/1 capture, independent VIN, JSON/CSV destination or projection and optional proof");
    const char* source=argv[2];const char* vin=argv[3];const char* target=argv[4];
    if(!cf1_valid_vin(vin)||!*source||!*target)return error("Independent CL/1 VIN and distinct files required");
    try{
        const std::size_t maximum=(verify_csv?40u:64u)*1024u*1024u;
        input raw{},stored{};
        if(!load_regular(source,CL1_MAX_CAPTURE,&raw))return error("Invalid bounded CL/1 source");
        cl1_result checked{};std::array<char,256> failure{};
        if(cl1_inspect_complete(raw.bytes.get(),raw.length,vin,&checked,failure.data(),failure.size()))
            return error(failure.data());
        const auto projected=cd::network::history::project_cl1_scalar(
            {raw.bytes.get(),raw.length},{checked.plan.tx,checked.plan.rx},vin,raw.digest);
        if(verify){
            if(!load_regular(target,maximum,&stored)||!separate(&raw,&stored))
                return error("Separate original capture and portable JSON or CSV report required");
            const std::string_view candidate{reinterpret_cast<const char*>(stored.bytes.get()),stored.length};
            const bool matches=verify_csv?cd::network::history::verify_cl1_scalar_csv(projected,candidate):
                cd::network::history::verify_cl1_scalar(projected,cd::json::parse_report(candidate,maximum));
            if(!matches)
                return error("Portable projection differs from independent CL/1 replay");
            if(!recheck_input(source,CL1_MAX_CAPTURE,raw)||!recheck_input(target,maximum,stored))
                return error("CL/1 capture or report changed during verification");
            const auto proof=std::string("{\"schema\":\"")+
                (verify_csv?"camarodiag-j1979-cl1-scalar-csv-verification-v1":"camarodiag-j1979-cl1-projection-verification-v1")+
                "\",\"consistent\":true,\"capture_sha256\":\""+raw.digest+"\",\"projection_sha256\":\""+stored.digest+
                "\",\"numeric_projection_complete\":"+(projected.complete?"true":"false")+
                ",\"physical_vehicle_verified\":false,\"authenticated\":false,\"permits_programming\":false}\n";
            if(argc==6&&!atomic_create(argv[5],proof.data(),proof.size()))return error("New proof destination unavailable");
            fputs(proof.c_str(),stdout);
        }else{
            const auto data=csv?cd::network::history::cl1_scalar_csv(projected):cd::json::serialize(projected.report)+"\n";
            if(!recheck_input(source,CL1_MAX_CAPTURE,raw))return error("CL/1 source changed");
            if(!atomic_create(target,data.data(),data.size()))return error("New scalar destination unavailable");
            printf("{\"identity_rechecked\":%s,\"numeric_projection_complete\":%s}\n",
                projected.report.at("identity_rechecked").boolean()?"true":"false",projected.complete?"true":"false");
        }
        return projected.complete?0:7;
    }catch(const std::exception& e){return error(e.what());}
}

static int portable_cl1_prefix_cli(int argc,char** argv,bool verify,bool prefix=true,bool historical=false){
    if(argc!=(verify?6:5))return error("Expected original CL/1 prefix, independent VIN, saved report when verifying and new output");
    const char* original=argv[2];const char* vin=argv[3];const char* destination=argv[argc-1];
    const std::size_t max_report=(historical?128u:64u)*1024u*1024u;
    try{
        input capture{},saved{};
        if(!cf1_valid_vin(vin)||!load_regular(original,CL1_MAX_CAPTURE,&capture))
            return error("Invalid bounded CL/1 prefix or independent VIN");
        const std::span<const std::uint8_t> bytes{capture.bytes.get(),capture.length};
        cd::json::Value report;
        if(verify){
            if(!load_regular(argv[4],max_report,&saved)||!separate(&capture,&saved))
                return error("Distinct bounded portable prefix report required");
            const auto parsed=cd::json::parse_report({reinterpret_cast<const char*>(saved.bytes.get()),saved.length},max_report);
            report=prefix?cd::network::history::verify_portable_cl1_prefix(bytes,vin,capture.digest,parsed,saved.digest):
                cd::network::history::verify_portable_cl1_complete(bytes,vin,capture.digest,parsed,saved.digest,historical);
            if(prefix&&historical){
                auto fields=report.object();
                fields["replayed"]=cd::network::history::portable_cl1_prefix(bytes,vin,capture.digest);
                report=cd::json::Value{std::move(fields)};
            }
        }else report=prefix?cd::network::history::portable_cl1_prefix(bytes,vin,capture.digest):
            cd::network::history::portable_cl1_complete(bytes,vin,capture.digest,historical);
        const auto output=cd::json::serialize(report,max_report-1)+"\n";
        if(output.size()>max_report||!recheck_input(original,CL1_MAX_CAPTURE,capture)||
            (verify&&!recheck_input(argv[4],max_report,saved)))
            return error("CL/1 prefix or report changed before publication");
        if(!atomic_create(destination,output.data(),output.size()))return error("New CL/1 prefix output required");
        if(prefix){
            if(historical){
                const auto& original=verify?report.at("replayed"):report;
                printf("{\"prefix_integrity_verified\":true,\"complete_records\":%llu,\"discarded_tail_bytes\":%llu,\"execution_completed\":false}\n",
                    static_cast<unsigned long long>(original.at("complete_records").unsigned_integer()),
                    static_cast<unsigned long long>(original.at("discarded_tail_bytes").unsigned_integer()));
            }
            return 7;
        }
        const bool valid=verify?report.at("verified").boolean():report.at("capture_integrity_verified").boolean();
        const bool completed=valid&&(verify?report.at("execution_completed"):report.at("summary").at("completed")).boolean();
        if(historical)printf("{\"verified\":%s,\"execution_completed\":%s}\n",valid?"true":"false",completed?"true":"false");
        return historical&&!valid?2:completed?0:7;
    }catch(const std::exception& e){return error(e.what());}
}
// One argument adapter for the six retired Python CU/3 commands. Acquisition,
// portable JSON and raw CSV continue to use their existing native engines.
static int historical_live_native_cli(int argc,char** argv,int first=2){
    if(argc==first||!strcmp(argv[first],"--help")||!strcmp(argv[first],"-h")){
        if(argc>first+1)return error("Unexpected argument with help");
        puts("CU/3 native Live and CL/1 offline evidence (historical CLI)\n"
             "  inspect|inspect-prefix|export-csv --capture FILE --vin VIN --output NEW\n"
             "  verify|verify-prefix --capture FILE --report JSON --vin VIN --output NEW\n"
             "  capture --port PORT --key-file FILE --tx ID --rx ID [--extended] --vin VIN\n"
             "    --pid HH [--pid HH ...] [--cycles 30] [--interval-ms 1000] [--budget-ms 180000]\n"
             "    --capture NEW.cl --output NEW.json --confirm-physical-channel\n"
             "Capture requires local interactive confirmation. Read-only, no retry.\n"
             "Exit status: 0 complete, 7 consistent incomplete/prefix, 2 rejected.");
        return 0;
    }
    const std::string_view action=argv[first];
    if(argc==first+2&&(!strcmp(argv[first+1],"--help")||!strcmp(argv[first+1],"-h"))){
        if(action=="capture")puts("capture --port PORT --key-file FILE --tx ID --rx ID [--extended] --vin VIN --pid HH [--cycles N] [--interval-ms N] [--budget-ms N] --capture NEW.cl --output NEW.json --confirm-physical-channel");
        else if(action=="verify"||action=="verify-prefix")puts("verify[-prefix] --capture FILE --report JSON --vin VIN --output NEW.json");
        else if(action=="inspect"||action=="inspect-prefix"||action=="export-csv")puts("inspect|inspect-prefix|export-csv --capture FILE --vin VIN --output NEW");
        else return error("Unknown historical CU/3 action");
        return 0;
    }
    if(action=="capture"){
        std::vector<char*> args{argv[0],argv[first]};
        for(int i=first+1;i<argc;++i){
            const std::string_view flag=argv[i];
            if(flag=="--projection-output"||flag=="--csv")return error("Unexpected historical CU/3 capture option");
            if(flag=="--pid"){
                if(i+1>=argc)return error("Missing CU/3 PID");
                const std::string_view pid=argv[i+1];
                if(pid.size()!=2||pid.find_first_not_of("0123456789abcdefABCDEF")!=pid.npos)
                    return error("Expected exactly two hexadecimal PID digits");
            }
            args.push_back(argv[i]);
        }
        return capture_cl1_native(static_cast<int>(args.size()),args.data(),true);
    }
    const bool verify=action=="verify"||action=="verify-prefix";
    const bool prefix=action=="inspect-prefix"||action=="verify-prefix";
    const bool csv=action=="export-csv";
    if(!verify&&!prefix&&!csv&&action!="inspect")return error("Unknown historical CU/3 action");
    const char *capture=nullptr,*vin=nullptr,*report=nullptr,*output=nullptr;
    for(int i=first+1;i<argc;++i){
        const std::string_view flag=argv[i];
        if(i+1>=argc||!*argv[i+1]||std::string_view(argv[i+1]).starts_with("--"))
            return error("Missing historical CL/1 option value");
        const char* value=argv[++i];const char** target=nullptr;
        if(flag=="--capture")target=&capture;
        else if(flag=="--vin")target=&vin;
        else if(flag=="--output")target=&output;
        else if(verify&&flag=="--report")target=&report;
        if(!target||*target)return error("Unexpected or duplicate historical CL/1 option");
        *target=value;
    }
    if(!capture||!vin||!output||(verify&&!report)||!cf1_valid_vin(vin))
        return error("CL/1 capture, independent VIN, new output and report when verifying required");
    try{
        namespace fs=std::filesystem;
        const auto source=fs::weakly_canonical(capture),destination=fs::weakly_canonical(output);
        if(source==destination||(verify&&(source==fs::weakly_canonical(report)||destination==fs::weakly_canonical(report))))
            return error("Distinct CL/1 evidence paths required");
    }catch(const std::exception& e){return error(e.what());}
    if(csv)return cl1_raw_csv_cli(capture,vin,output);
    char* args[]{argv[0],argv[first],const_cast<char*>(capture),const_cast<char*>(vin),
        const_cast<char*>(verify?report:output),const_cast<char*>(output)};
    return portable_cl1_prefix_cli(verify?6:5,args,verify,prefix,true);
}
static int cl1_comparison_cli(int argc,char** argv,bool verify){
    std::vector<const char*> paths;
    const char *vin=nullptr,*tx=nullptr,*rx=nullptr,*output=nullptr,*candidate=nullptr;
    bool extended=false;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(key=="--extended"){
            if(extended)return error("Duplicate extended flag");
            extended=true;continue;
        }
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))return error("Missing CL/1 comparison option");
        const char* value=argv[i++];
        if(key=="--capture"&&paths.size()<16)paths.push_back(value);
        else if(key=="--vin"&&!vin)vin=value;
        else if(key=="--tx"&&!tx)tx=value;
        else if(key=="--rx"&&!rx)rx=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--comparison"&&verify&&!candidate)candidate=value;
        else return error("Unexpected or duplicate CL/1 comparison option");
    }
    uint32_t t=0,r=0;
    if(paths.size()<2||!vin||!tx||!rx||!output||(verify&&!candidate)||
        strlen(tx)>8||strlen(rx)>8||!hex_uint32(tx,&t)||!hex_uint32(rx,&r)||!cf1_valid_vin(vin))
        return error("Two to sixteen CL/1 originals, independent VIN, CAN TX/RX and output required");
    try{
        constexpr std::size_t maximum=CL1_MAX_CAPTURE,total_limit=64u*1024u*1024u,report_limit=32u*1024u*1024u;
        std::size_t total=0;
        std::vector<input> snapshots(paths.size());
        std::vector<std::span<const std::uint8_t>> originals;
        for(std::size_t i=0;i<paths.size();++i){
            auto& snapshot=snapshots[i];
            if(!load_regular(paths[i],maximum,&snapshot)||snapshot.length>total_limit-total)
                return error("Bounded original CL/1 required");
            for(std::size_t j=0;j<i;++j)if(!separate(&snapshot,&snapshots[j]))
                return error("Original CL/1 paths alias the same file");
            total+=snapshot.length;originals.emplace_back(snapshot.bytes.get(),snapshot.length);
        }
        input saved{};
        if(verify){
            if(!load_regular(candidate,report_limit,&saved))return error("Bounded comparison report required");
            for(const auto& original:snapshots)if(!separate(&original,&saved))
                return error("Comparison report aliases original capture");
        }
        const cd::network::Pair pair{t,r};
        const auto result=verify?cd::network::history::verify_cl1_scalar_comparison(originals,pair,vin,extended,
            {saved.bytes.get(),saved.length}):cd::network::history::compare_cl1_scalar(originals,pair,vin,extended);
        const auto& hashes=result.at(verify?"capture_sha256":"recordings").array();
        for(std::size_t i=0;i<paths.size();++i){
            const auto& hash=verify?hashes.at(i):hashes.at(i).at("capture_sha256");
            if(hash.string()!=snapshots[i].digest||!recheck_input(paths[i],maximum,snapshots[i]))
                return error("Original CL/1 changed before publication");
        }
        if(verify&&(result.at("comparison_sha256").string()!=saved.digest||!recheck_input(candidate,report_limit,saved)))
            return error("Comparison report changed before publication");
        const auto data=cd::json::serialize(result)+"\n";
        if(!atomic_create(output,data.data(),data.size()))return error("CL/1 comparison output unavailable");
        return result.at("all_numeric_complete").boolean()?0:7;
    }catch(const std::exception& e){return error(e.what());}
}
static int cl1_numeric_cli(int argc,char** argv,std::string_view operation){
    const char *capture=nullptr,*vin=nullptr,*tx=nullptr,*rx=nullptr,*output=nullptr,*projection=nullptr;
    const bool scalar=operation=="project-cl1-scalar"||operation=="export-cl1-scalar-csv"||
        operation=="verify-cl1-scalar"||operation=="verify-cl1-scalar-csv";
    const bool verify_csv=operation=="verify-cl1-scalar-csv";
    const bool verify=operation=="verify-cl1-live-projection"||operation=="verify-cl1-scalar"||verify_csv;
    const bool csv=operation=="export-cl1-live-csv"||operation=="export-cl1-scalar-csv";
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing CL/1 numeric option value");
        const char* value=argv[i++];
        const char** slot=nullptr;
        if(key=="--capture")slot=&capture;
        else if(key=="--vin")slot=&vin;
        else if(key=="--tx")slot=&tx;
        else if(key=="--rx")slot=&rx;
        else if(key=="--output")slot=&output;
        else if((key=="--projection"&&verify&&!verify_csv)||(key=="--csv"&&verify_csv))slot=&projection;
        if(!slot||*slot)return error("Unexpected or duplicate CL/1 numeric option");
        *slot=value;
    }
    if(!capture||!vin||!tx||!rx||!output||(verify&&!projection))
        return error("CL/1 numeric replay requires capture, VIN, TX, RX, output and projection when verifying");
    const auto address=[](std::string_view value){
        std::uint32_t n{};
        const auto [end,ec]=std::from_chars(value.data(),value.data()+value.size(),n,16);
        if(value.empty()||value.size()>8||ec!=std::errc{}||end!=value.data()+value.size()||n>0x1fffffffu)
            throw std::invalid_argument("Explicit hexadecimal CAN address required");
        return n;
    };
    try{
        const std::size_t max_report=(verify_csv?40u:64u)*1024u*1024u;
        input raw{},stored{};
        if(!load_regular(capture,CL1_MAX_CAPTURE,&raw))return error("Invalid bounded CL/1 capture");
        const cd::network::Pair pair{address(tx),address(rx)};
        const std::span<const std::uint8_t> original{raw.bytes.get(),raw.length};
        auto result=scalar?cd::network::history::project_cl1_scalar(original,pair,vin,raw.digest):
            cd::network::history::bind_native_live_projection(
                cd::network::history::project_cl1_live(original,pair,vin),raw.digest);
        const auto canonical=cd::json::serialize(result.report)+"\n";
        if(verify){
            if(!load_regular(projection,max_report,&stored)||!separate(&raw,&stored))
                return error("Distinct bounded CL/1 projection required");
            const bool matches=verify_csv?cd::network::history::verify_cl1_scalar_csv(result,
                {reinterpret_cast<const char*>(stored.bytes.get()),stored.length}):scalar?cd::network::history::verify_cl1_scalar(result,
                cd::json::parse_report({reinterpret_cast<const char*>(stored.bytes.get()),stored.length},max_report)):
                stored.length==canonical.size()&&!memcmp(stored.bytes.get(),canonical.data(),canonical.size());
            if(!matches)return error("Stored CL/1 projection differs from independent replay");
            if(!recheck_input(projection,max_report,stored)||!recheck_input(capture,CL1_MAX_CAPTURE,raw))
                return error("CL/1 projection or capture changed during replay");
            const auto proof=std::string("{\"schema\":\"")+ (verify_csv?"camarodiag-j1979-cl1-scalar-csv-verification-v1":"camarodiag-j1979-cl1-projection-verification-v1")+"\",\""
                "consistent\":true,\"capture_sha256\":\""+raw.digest+"\",\"projection_sha256\":\""+stored.digest+
                "\",\"numeric_projection_complete\":"+(result.complete?"true":"false")+
                ",\"physical_vehicle_verified\":false,\"authenticated\":false,\"permits_programming\":false}\n";
            if(!atomic_create(output,proof.data(),proof.size()))return error("CL/1 proof destination unavailable");
            return scalar&&!result.complete?7:0;
        }
        const auto data=csv?(scalar?cd::network::history::cl1_scalar_csv(result):
            cd::network::history::native_live_csv(result)):canonical;
        if(!recheck_input(capture,CL1_MAX_CAPTURE,raw))return error("CL/1 source changed during numeric replay");
        if(!atomic_create(output,data.data(),data.size()))return error("CL/1 numeric destination unavailable");
        return result.complete?0:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int project_native_live_cli(int argc,char** argv,bool csv,bool verify=false){
    const char* path=nullptr;const char* output=nullptr;const char* vin=nullptr;const char* tx=nullptr;const char* rx=nullptr;const char* projection=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing native live projection option value");
        const char* value=argv[i++];
        if(key=="--report"&&!path)path=value;
        else if(key=="--projection"&&verify&&!projection)projection=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else if(key=="--tx"&&!tx)tx=value;
        else if(key=="--rx"&&!rx)rx=value;
        else return error("Unexpected or duplicate native live projection option");
    }
    if(!path||!output||!vin||!tx||!rx||(verify&&!projection))return error("Native live projection requires report, TX, RX, VIN, output and projection for verification");
    try{
        const auto id=[](std::string_view s){
            std::uint32_t n{};const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n,16);
            if(s.empty()||s.size()>8||ec!=std::errc{}||end!=s.data()+s.size()||n>0x1fffffffu)
                throw std::invalid_argument("Explicit hexadecimal CAN identifier required");
            return n;
        };
        constexpr std::size_t maximum=64u*1024u*1024u;
        input original{},again{};
        if(!load_regular(path,maximum,&original))return error("Bounded native live report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const auto root=cd::json::parse_report(raw,maximum);
        if(verify){
            input stored{},stored_again{};
            if(!load_regular(projection,maximum,&stored)||!separate(&original,&stored))
                return error("Distinct bounded native live projection required");
            const auto saved=cd::json::parse_report({reinterpret_cast<const char*>(stored.bytes.get()),stored.length},maximum);
            const auto checked=cd::network::history::verify_native_live_projection(root,saved,{id(tx),id(rx)},vin,original.digest,stored.digest);
            const auto proof=cd::json::serialize(checked)+"\n";
            if(!load_regular(path,maximum,&again)||!same_input(&original,&again)||
                !load_regular(projection,maximum,&stored_again)||!same_input(&stored,&stored_again))
                return error("Native projection or source changed");
            if(!atomic_create(output,proof.data(),proof.size()))return error("Native projection proof destination unavailable");
            return checked.at("verified").boolean()?0:2;
        }
        auto projected=cd::network::history::bind_native_live_projection(
            cd::network::history::project_native_live(root,{id(tx),id(rx)},vin),original.digest);
        const auto output_data=csv?cd::network::history::native_live_csv(projected):cd::json::serialize(projected.report)+"\n";
        if(!load_regular(path,maximum,&again)||!same_input(&original,&again))return error("Native live source changed");
        if(!atomic_create(output,output_data.data(),output_data.size()))return error("Native live projection output unavailable");
        return projected.complete?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int live_evidence_cli(int argc,char** argv,std::string_view command){
    using namespace cd::network::history;
    const bool verify=command=="verify-live-evidence";
    const bool csv=command=="export-live-evidence-csv";
    const bool csv_verify=command=="verify-live-evidence-csv";
    const bool raw=command=="export-raw-live-csv"||command=="verify-raw-live-csv";
    const bool raw_verify=command=="verify-raw-live-csv";
    const char *source=nullptr,*target=nullptr,*saved=nullptr,*vin=nullptr,*tx=nullptr,*rx=nullptr,*profile=nullptr;
    LiveEvidenceKind kind{};
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing live evidence option");
        const char* value=argv[i++];
        if(key=="--scj"||key=="--ecp"||key=="--cl1"||key=="--report"){
            if(source)return error("Exactly one original live evidence source required");
            source=value;
            kind=key=="--scj"?LiveEvidenceKind::socket_journal:key=="--ecp"?LiveEvidenceKind::elm_campaign:
                key=="--cl1"?LiveEvidenceKind::cl1:LiveEvidenceKind::report;
            continue;
        }
        const char** slot=nullptr;
        if(key=="--output")slot=&target;
        else if((key=="--projection"&&verify)||(key=="--csv"&&(raw_verify||csv_verify)))slot=&saved;
        else if(key=="--tx")slot=&tx;
        else if(key=="--rx")slot=&rx;
        else if(key=="--vin")slot=&vin;
        else if(key=="--profile")slot=&profile;
        if(!slot||*slot)return error("Unexpected or duplicate live evidence option");
        *slot=value;
    }
    uint32_t t=0,r=0,p=0;
    if(!source||!target||!vin||!tx||!rx||!cf1_valid_vin(vin)||!hex_uint32(tx,&t)||
        !hex_uint32(rx,&r)||!j1979_can_physical_pair(t,r)||((verify||raw_verify||csv_verify)&&!saved)||
        (raw&&kind!=LiveEvidenceKind::socket_journal&&kind!=LiveEvidenceKind::elm_campaign)||
        ((kind==LiveEvidenceKind::elm_campaign)!=bool(profile))||
        (profile&&(!decimal_uint32(profile,&p)||p<6||p>9)))
        return error("Explicit VIN, CAN pair, original evidence and matching ELM profile required");
    try{
        constexpr std::size_t maximum=64u*1024u*1024u;
        input original{},candidate{};
        if(!load_regular(source,maximum,&original))return error("Invalid bounded original live evidence");
        if(raw){
            const auto rebuilt=cd::liveexport::replay_raw({original.bytes.get(),original.length},kind,{t,r},vin,p);
            if(rebuilt.source_sha256!=original.digest)return error("Raw evidence digest differs");
            std::string bytes=rebuilt.csv;
            bool consistent=true;
            if(raw_verify){
                if(!load_regular(saved,maximum,&candidate)||!separate(&original,&candidate))
                    return error("Distinct bounded CSV required");
                consistent=std::string_view(reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length)==rebuilt.csv;
                using V=cd::json::Value;
                bytes=cd::json::serialize(V{V::Object{
                    {"schema",V{std::string("camarodiag-j1979-raw-live-csv-verification-v1")}},
                    {"consistent",V{consistent}},{"source_sha256",V{rebuilt.source_sha256}},
                    {"raw_report_sha256",V{rebuilt.report_sha256}},{"csv_sha256",V{std::string(candidate.digest)}},
                    {"samples",V{cd::json::Integer{std::to_string(rebuilt.samples)}}},
                    {"execution_completed",V{consistent&&rebuilt.completed}},
                    {"physical_vehicle_verified",V{false}},{"authenticated",V{false}},{"permits_programming",V{false}}
                }})+"\n";
                if(!recheck_input(saved,maximum,candidate))return error("Saved raw CSV changed");
            }
            if(!recheck_input(source,maximum,original))return error("Original raw evidence changed");
            if(!atomic_create(target,bytes.data(),bytes.size()))return error("New raw evidence destination unavailable");
            return !consistent?2:rebuilt.completed?0:7;
        }
        const auto result=project_live_evidence(kind,{original.bytes.get(),original.length},{t,r},vin,p);
        if(result.source_sha256!=original.digest)return error("Live evidence digest differs");
        std::string bytes;
        bool consistent=true;
        if(csv_verify){
            if(!load_regular(saved,maximum,&candidate)||!separate(&original,&candidate))
                return error("Distinct bounded saved numeric CSV required");
            const auto proof=verify_live_evidence_csv(result,
                {reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length});
            consistent=proof.at("consistent").boolean();
            bytes=cd::json::serialize(proof)+"\n";
            if(!recheck_input(saved,maximum,candidate))return error("Saved numeric CSV changed");
        }else if(verify){
            if(!load_regular(saved,maximum,&candidate)||!separate(&original,&candidate))
                return error("Distinct bounded saved projection required");
            const auto document=cd::json::parse_report(
                {reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length},maximum);
            const auto proof=verify_live_evidence(result,document,candidate.digest);
            consistent=proof.at("consistent").boolean();
            bytes=cd::json::serialize(proof)+"\n";
            if(!recheck_input(saved,maximum,candidate))return error("Saved projection changed");
        }else{
            bytes=csv?native_live_csv(result.projection):cd::json::serialize(result.projection.report)+"\n";
        }
        if(!recheck_input(source,maximum,original))return error("Original live evidence changed");
        if(!atomic_create(target,bytes.data(),bytes.size()))return error("New live evidence destination unavailable");
        return !consistent?2:result.projection.complete?0:csv_verify?7:2;
    }catch(const std::exception& e){return error(e.what());}
}

static int compare_native_live_cli(int argc,char** argv){
    using namespace cd::network::history;
    struct Source {const char* path;LiveEvidenceKind kind;};
    std::vector<Source> paths;
    const char* output=nullptr;const char* vin=nullptr;const char* tx=nullptr;const char* rx=nullptr;
    const char* profile=nullptr;bool ecp=false;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing native comparison option");
        const char* value=argv[i++];
        if((key=="--report"||key=="--cl1"||key=="--scj"||key=="--ecp")&&paths.size()<16){
            const auto kind=key=="--report"?LiveEvidenceKind::report:key=="--cl1"?LiveEvidenceKind::cl1:
                key=="--scj"?LiveEvidenceKind::socket_journal:LiveEvidenceKind::elm_campaign;
            paths.push_back({value,kind});ecp=ecp||kind==LiveEvidenceKind::elm_campaign;
        }
        else if(key=="--profile"&&!profile)profile=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else if(key=="--tx"&&!tx)tx=value;
        else if(key=="--rx"&&!rx)rx=value;
        else return error("Unexpected or duplicate native comparison option");
    }
    uint32_t selected_profile=0;
    if(paths.size()<2||!output||!vin||!tx||!rx||ecp!=bool(profile)||
        (profile&&(!decimal_uint32(profile,&selected_profile)||selected_profile<6||selected_profile>9)))
        return error("Comparison requires 2 to 16 original sources, independent TX/RX/VIN and ELM profile for ECP");
    try{
        auto id=[](std::string_view s){
            std::uint32_t n{};
            const auto [end,ec]=std::from_chars(s.data(),s.data()+s.size(),n,16);
            if(s.empty()||s.size()>8||ec!=std::errc{}||end!=s.data()+s.size()||n>0x1fffffffu)
                throw std::invalid_argument("Invalid explicit hexadecimal CAN identifier");
            return n;
        };
        const cd::network::Pair pair{id(tx),id(rx)};
        constexpr std::size_t maximum=64u*1024u*1024u,total_limit=128u*1024u*1024u;
        std::size_t total=0;
        std::vector<input> snapshots(paths.size());
        std::vector<cd::network::history::NativeLiveProjection> projections;
        std::vector<std::string> digests;
        for(std::size_t i=0;i<paths.size();++i){
            auto& in=snapshots[i];
            const auto& source=paths[i];
            const auto bound=source.kind==LiveEvidenceKind::cl1?static_cast<std::size_t>(CL1_MAX_CAPTURE):maximum;
            if(!load_regular(source.path,bound,&in)||in.length>total_limit-total)
                return error("Bounded native comparison inputs required");
            for(std::size_t previous=0;previous<i;++previous)
                if(!separate(&in,&snapshots[previous]))return error("Comparison inputs alias the same evidence");
            total+=in.length;
            auto evidence=project_live_evidence(source.kind,{in.bytes.get(),in.length},pair,vin,
                source.kind==LiveEvidenceKind::elm_campaign?selected_profile:0);
            if(evidence.source_sha256!=in.digest)return error("Comparison source digest differs");
            digests.push_back(evidence.source_sha256);
            projections.push_back(std::move(evidence.projection));
        }
        const auto result=cd::network::history::compare_native_live(projections,digests);
        const auto proof=cd::json::serialize(result)+"\n";
        for(std::size_t i=0;i<paths.size();++i){
            input again{};
            if(!load_regular(paths[i].path,paths[i].kind==LiveEvidenceKind::cl1?static_cast<std::size_t>(CL1_MAX_CAPTURE):maximum,&again)||!same_input(&snapshots[i],&again))
                return error("Native comparison input changed");
        }
        if(!atomic_create(output,proof.data(),proof.size()))return error("Native comparison output unavailable");
        return result.at("all_identities_rechecked").boolean()?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int compare_legacy_live_cli(int argc,char** argv,bool verify=false){
    const char* output=nullptr;const char* vin=nullptr;const char* protocol=nullptr;const char* source=nullptr;
    const char* candidate_path=nullptr;
    std::vector<const char*> paths;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing legacy comparison option");
        const char* value=argv[i++];
        if(key=="--recording"&&paths.size()<16)paths.push_back(value);
        else if(key=="--comparison"&&verify&&!candidate_path)candidate_path=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else if(key=="--protocol"&&!protocol)protocol=value;
        else if(key=="--source"&&!source)source=value;
        else return error("Unexpected or duplicate legacy comparison option");
    }
    uint32_t p=0,n=0;
    if(paths.size()<2||!output||!vin||!protocol||!source||(verify&&!candidate_path)||
        !decimal_uint32(protocol,&p)||p<1||p>5||strlen(source)!=2||
        !hex_uint32(source,&n)||!cd::legacy::valid_source(n)||!cf1_valid_vin(vin))
        return error("Select 2 to 16 original recordings and independent legacy protocol/source/VIN");
    try{
        constexpr auto maximum=cd::legacy::journal_max_bytes;
        constexpr std::size_t total_limit=128u*1024u*1024u;
        std::size_t total=0;
        std::vector<input> snapshots(paths.size());
        std::vector<cd::legacy::Bytes> originals;
        for(std::size_t i=0;i<paths.size();++i){
            auto& in=snapshots[i];
            if(!load_regular(paths[i],maximum,&in)||in.length>total_limit-total)
                return error("Bounded original legacy live input required");
            for(std::size_t j=0;j<i;++j)if(!separate(&in,&snapshots[j]))
                return error("Legacy recordings alias the same file");
            total+=in.length;originals.emplace_back(in.bytes.get(),in.length);
        }
        input candidate{};
        constexpr auto report_limit=64u*1024u*1024u;
        if(verify){
            if(!load_regular(candidate_path,report_limit,&candidate))return error("Bounded comparison report required");
            for(const auto& original:snapshots)if(!separate(&candidate,&original))
                return error("Comparison report aliases original evidence");
        }
        const auto selected=static_cast<cd::legacy::Protocol>(p);
        const auto result=verify?cd::legacy::verify_live_comparison(originals,{candidate.bytes.get(),candidate.length},selected,n,vin):
            cd::legacy::compare_live_recordings(originals,selected,n,vin);
        if(verify&&(result.at("comparison_sha256").string()!=candidate.digest||
            !recheck_input(candidate_path,report_limit,candidate)))return error("Legacy comparison report changed");
        const auto& recorded=result.at("recordings").array();
        for(std::size_t i=0;i<paths.size();++i)
            if(recorded.at(i).at("source_sha256").string()!=snapshots[i].digest||
                !recheck_input(paths[i],maximum,snapshots[i]))
                return error("Legacy recording changed");
        const auto proof=cd::json::serialize(result)+"\n";
        if(!atomic_create(output,proof.data(),proof.size()))return error("Legacy comparison output unavailable");
        if(verify&&!result.at("consistent").boolean())return 2;
        return result.at("all_identities_rechecked").boolean()?
            (result.at("all_recordings_complete").boolean()?0:7):2;
    }catch(const std::exception& e){return error(e.what());}
}
static int compare_live_compat_cli(int argc,char** argv){
    std::vector<const char*> paths;
    const char* output=nullptr;std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing compare-live option value");
        const char* value=argv[i++];
        if(key=="--report"&&paths.size()<16)paths.push_back(value);
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else return error("Unexpected or duplicate compare-live option");
    }
    if(paths.size()<2||!output)return error("compare-live requires 2 to 16 --report arguments and --output");
    try{
        constexpr std::size_t maximum=64u*1024u*1024u,total_maximum=128u*1024u*1024u;
        std::size_t total=0;
        std::vector<input> snapshots(paths.size());
        std::vector<cd::network::history::HistoricalLive> checked;
        std::vector<std::string> digests;
        checked.reserve(paths.size());digests.reserve(paths.size());
        for(std::size_t i=0;i<paths.size();++i){
            auto& original=snapshots[i];
            if(!load_regular(paths[i],maximum,&original)||original.length>total_maximum-total)
                return error("Bounded historical live inputs required");
            total+=original.length;
            const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
            checked.push_back(cd::network::history::inspect_historical_live(cd::json::parse_report(raw,maximum),vin));
            digests.emplace_back(original.digest);
        }
        const auto proof=cd::network::history::encode_historical_json(
            cd::network::history::compare_historical_live(checked,digests))+"\n";
        for(std::size_t i=0;i<paths.size();++i){
            input again{};
            if(!load_regular(paths[i],maximum,&again)||!same_input(&snapshots[i],&again))
                return error("Historical live recording changed during comparison");
        }
        if(!atomic_create(output,proof.data(),proof.size()))return error("Comparison proof destination unavailable");
        if(fwrite(proof.data(),1,proof.size(),stdout)!=proof.size()||fflush(stdout)!=0)
            return error("Historical live comparison persisted but stdout failed");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int historical_freeze_capture_cli(int argc,char** argv,bool verify,bool legacy){
    const char* capture=nullptr,*tx=nullptr,*rx=nullptr,*vin=nullptr,*output=nullptr,*saved=nullptr;
    const char* label=nullptr,*version=nullptr,*started=nullptr,*finished=nullptr,*baud=nullptr,*problem=nullptr;
    bool unsealed=false;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(key=="--unsealed-prefix"){
            if(unsealed)return error("Duplicate unsealed freeze option");
            unsealed=true;continue;
        }
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))return error("Missing freeze export option");
        const char* value=argv[i++];const char** slot=nullptr;
        if(key=="--capture")slot=&capture;
        else if(key==(legacy?"--protocol":"--tx"))slot=&tx;
        else if(key==(legacy?"--source":"--rx"))slot=&rx;
        else if(key=="--vin")slot=&vin;
        else if(key=="--output")slot=&output;
        else if(key=="--report"&&verify)slot=&saved;
        else if(key==(legacy?"--port":"--interface"))slot=&label;
        else if(key=="--version")slot=&version;
        else if(key=="--started-at")slot=&started;
        else if(key=="--finished-at")slot=&finished;
        else if(key=="--transport-problem")slot=&problem;
        else if(key=="--baud"&&legacy)slot=&baud;
        if(!slot||*slot)return error("Unknown or duplicate freeze export option");
        *slot=value;
    }
    uint32_t t=0,r=0,b=0;
    if(!capture||!tx||!rx||!vin||!output||!label||!version||!started||!finished||(verify&&!saved)||
        !hex_uint32(rx,&r)||!cf1_valid_vin(vin)||
        (legacy?(!decimal_uint32(tx,&t)||t<1||t>5||!cd::liveoptions::hex_digits(rx,2,2)||
            !cd::legacy::valid_source(r)||!baud||!decimal_uint32(baud,&b)||!cd::liveoptions::serial_baud(b)):
            (!hex_uint32(tx,&t)||!j1979_can_physical_pair(t,r))))
        return error("Freeze export requires original capture, independent scope and explicit host session metadata");
    if(unsealed&&(!problem||(strcmp(problem,"TRANSPORT_ERROR")&&strcmp(problem,"CANCELLED"))))
        return error("Unsealed freeze export requires explicit host transport problem");
    const cd::network::history::FreezeHostMetadata host{label,version,started,finished,problem?problem:""};
    try{
        constexpr std::size_t limit=64u*1024u*1024u;
        input original{},again{},candidate{},candidate_again{};
        if(!load_regular(capture,limit,&original))return error("Bounded original freeze capture required");
        std::span<const uint8_t> bytes(original.bytes.get(),original.length);
        cd::legacy::Data extracted;
        if(legacy&&bytes.size()>=4&&bytes[0]=='L'&&bytes[1]=='J'){
            const auto journal=cd::legacy::inspect_journal(bytes,static_cast<cd::legacy::Protocol>(t),r,vin);
            if(journal.kind!=cd::legacy::JournalKind::freeze||journal.torn_bytes)
                return error("Intact original freeze LJ/1 required");
            if(unsealed){
                if(journal.terminal||!journal.observations||!journal.prefix_progress||
                    !journal.prefix_progress->recipe_ended||journal.prefix_progress->next_command)
                    return error("Unsealed legacy journal lacks a complete observed freeze recipe");
            }else if(!journal.terminal)return error("Sealed original freeze LJ/1 required");
            extracted=journal.capture;bytes=extracted;
        }else if(legacy&&unsealed)return error("Unsealed legacy freeze export requires original LJ/1 journal");
        const auto report=legacy?cd::legacy::history::historical_legacy_freeze(bytes,
            static_cast<cd::legacy::Protocol>(t),r,vin,b,host):
            (unsealed?cd::network::history::historical_socket_freeze_prefix(bytes,{t,r},vin,host):
                cd::network::history::historical_socket_freeze(bytes,{t,r},vin,host));
        const auto canonical=cd::json::serialize(report,limit-1);
        if(verify){
            if(!load_regular(saved,limit,&candidate)||!separate(&candidate,&original))
                return error("Distinct historical freeze report required");
            const auto parsed=cd::json::parse_report({reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length},limit);
            const bool consistent=cd::json::serialize(parsed,limit-1)==canonical;
            if(!load_regular(saved,limit,&candidate_again)||!same_input(&candidate,&candidate_again)||
                !load_regular(capture,limit,&again)||!same_input(&original,&again))
                return error("Freeze report or original capture changed");
            using V=cd::json::Value;
            const auto proof=cd::json::serialize(V{V::Object{
                {"schema",V{std::string("camarodiag-j1979-historical-freeze-capture-verification-v1")}},
                {"consistent",V{consistent}},{"source_capture_sha256",V{std::string(original.digest)}},
                {"historical_report_sha256",V{std::string(candidate.digest)}},
                {"execution_completed",V{consistent&&report.at("execution_completed").boolean()}},
                {"all_frames_stable",V{consistent&&report.at("execution_completed").boolean()&&report.at("result").at("all_frames_stable").boolean()}},
                {"host_metadata_independently_verified",V{false}},
                {"source_terminal_verified",V{!unsealed}},
                {"physical_vehicle_verified",V{false}},{"authenticated",V{false}},{"permits_programming",V{false}}
            }})+"\n";
            if(!atomic_create(output,proof.data(),proof.size()))return error("Freeze proof destination unavailable");
            return consistent?0:2;
        }
        if(!load_regular(capture,limit,&again)||!same_input(&original,&again))return error("Original freeze capture changed");
        const auto payload=canonical+"\n";
        if(!atomic_create(output,payload.data(),payload.size()))return error("Freeze report destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int historical_socket_live_cli(int argc,char** argv,bool verify,bool legacy=false){
    const char* capture=nullptr;const char* tx=nullptr;const char* rx=nullptr;const char* vin=nullptr;
    const char* output=nullptr;const char* saved=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing historical SocketCAN export option");
        const char* value=argv[i++];
        const char** slot=nullptr;
        if(key=="--capture")slot=&capture;
        else if(key==(legacy?"--protocol":"--tx"))slot=&tx;
        else if(key==(legacy?"--source":"--rx"))slot=&rx;
        else if(key=="--vin")slot=&vin;
        else if(key=="--output")slot=&output;
        else if(key=="--report"&&verify)slot=&saved;
        if(!slot||*slot)return error("Unknown or duplicate historical live option");
        *slot=value;
    }
    uint32_t t=0,r=0;
    if(!capture||!tx||!rx||!vin||!output||(verify&&!saved)||
        !hex_uint32(rx,&r)||!cf1_valid_vin(vin)||
        (legacy?(!decimal_uint32(tx,&t)||t<1||t>5||strlen(rx)!=2||!cd::legacy::valid_source(r)):
            (!hex_uint32(tx,&t)||!j1979_can_physical_pair(t,r))))
        return error("Historical live export requires capture, independent transport scope, VIN and destination");
    try{
        constexpr std::size_t limit=64u*1024u*1024u;
        input original{},again{},candidate{},candidate_again{};
        if(!load_regular(capture,limit,&original))return error("Bounded original live capture required");
        const auto report=legacy?cd::network::history::historical_legacy_live({original.bytes.get(),original.length},
            static_cast<cd::legacy::Protocol>(t),r,vin):
            cd::network::history::historical_socket_live({original.bytes.get(),original.length},{t,r},vin);
        const auto canonical=cd::json::serialize(report,limit-1)+"\n";
        if(!load_regular(capture,limit,&again)||!same_input(&original,&again))
            return error("Original capture changed during historical replay");
        if(verify){
            if(!load_regular(saved,limit,&candidate)||!separate(&candidate,&original))
                return error("Distinct historical report required");
            const auto view=std::string_view(reinterpret_cast<const char*>(candidate.bytes.get()),candidate.length);
            const auto parsed=cd::json::parse_report(view,limit);
            const bool consistent=cd::json::serialize(parsed,limit)==cd::json::serialize(report,limit);
            if(!load_regular(saved,limit,&candidate_again)||!same_input(&candidate,&candidate_again)||
                !load_regular(capture,limit,&again)||!same_input(&original,&again))
                return error("Historical report or capture changed during verification");
            using V=cd::json::Value;
            const auto proof=cd::json::serialize(V{V::Object{
                {"schema",V{std::string(legacy?"camarodiag-j1979-historical-legacy-live-verification-v1":"camarodiag-j1979-historical-socket-live-verification-v1")}},
                {"consistent",V{consistent}},{"source_capture_sha256",V{std::string(original.digest)}},
                {"historical_report_sha256",V{std::string(candidate.digest)}},
                {"source_report_sha256",report.at("source_report_sha256")},
                {"completed",V{consistent&&report.at("completed").boolean()}},
                {"physical_vehicle_verified",V{false}},{"authenticated",V{false}},{"permits_programming",V{false}}
            }})+"\n";
            if(!atomic_create(output,proof.data(),proof.size()))return error("Historical verification destination unavailable");
            return consistent?0:2;
        }
        if(!atomic_create(output,canonical.data(),canonical.size()))return error("Historical report destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int historical_live_csv_cli(int argc,char** argv){
    const char* report=nullptr;const char* output=nullptr;std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!*argv[i]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing archived live CSV option value");
        const char* value=argv[i++];
        if(key=="--report"&&!report)report=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else return error("Unknown or duplicate archived live CSV option");
    }
    if(!report||!output)return error("Archived live CSV requires --report and --output");
    try{
        constexpr std::size_t limit=64u*1024u*1024u;
        input original{},again{};
        if(!load_regular(report,limit,&original))return error("Bounded original historical live report required");
        const auto root=cd::json::parse_report({reinterpret_cast<const char*>(original.bytes.get()),original.length},limit);
        const auto table=cd::network::history::historical_live_csv(root,vin);
        if(!load_regular(report,limit,&again)||!same_input(&original,&again))return error("Historical live report changed");
        if(!atomic_create(output,table.data(),table.size()))return error("Historical live CSV destination unavailable");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_legacy_compat_cli(int argc,char** argv,bool freeze=false,bool can_freeze=false,bool live=false){
    const char* path=nullptr;const char* output=nullptr;std::optional<std::string> vin;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing verify-legacy option value");
        const char* value=argv[i++];
        if(key=="--report"&&!path)path=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else return error("Unexpected or duplicate verify-legacy option");
    }
    if(!path||!output)return error("verify-legacy requires --report and --output");
    try{
        constexpr std::size_t maximum=64u*1024u*1024u;
        input original{},again{};
        if(!load_regular(path,maximum,&original))return error("Bounded selected-source legacy report required");
        const std::string_view raw(reinterpret_cast<const char*>(original.bytes.get()),original.length);
        const auto root=cd::json::parse_report(raw,maximum);
        const auto proof=live?cd::network::history::historical_live_report(cd::network::history::inspect_historical_live(root,vin),original.digest):
            can_freeze?cd::network::history::historical_can_freeze_report(
            cd::network::history::inspect_historical_can_freeze(root,vin),original.digest):
            freeze?cd::legacy::history::historical_freeze_report(
            cd::legacy::history::inspect_historical_freeze(root,vin),original.digest):
            cd::legacy::history::archived_scan_report(cd::legacy::history::inspect_historical_scan(root,vin),original.digest);
        if(!load_regular(path,maximum,&again)||!same_input(&original,&again))return error("Legacy report changed");
        // A consistent incomplete freeze campaign is useful negative evidence,
        // not a successful Mode 02 result. Preserve the Python CLI contract.
        const bool stable=(!freeze&&!can_freeze)||cd::json::parse_report(proof,maximum).at("all_frames_stable").boolean();
        if(!atomic_create(output,proof.data(),proof.size()))return error("Legacy proof destination unavailable");
        if(fwrite(proof.data(),1,proof.size(),stdout)!=proof.size()||fflush(stdout)!=0)
            return error("Legacy proof persisted but stdout failed");
        return stable?0:2;
    }catch(const std::exception& e){return error(e.what());}
}
static int verify_scan_can_cli(int argc,char** argv){
    const char *path=nullptr,*output=nullptr,*vin=nullptr,*tx=nullptr,*rx=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||!argv[i][0]||std::string_view(argv[i]).starts_with("--"))
            return error("Missing verify-scan-can option value");
        const char* value=argv[i++];
        if(key=="--report"&&!path)path=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin)vin=value;
        else if(key=="--tx"&&!tx)tx=value;
        else if(key=="--rx"&&!rx)rx=value;
        else return error("Unexpected or duplicate verify-scan-can option");
    }
    if(!path||!output)return error("verify-scan-can requires --report and --output");
    if(bool(tx)!=bool(rx))return error("Both independent CAN identifiers are required for a native scan");
    if(vin&&!j1979_can_valid_vin(vin))return error("Explicit VIN must be a VIN");
    // The pair selects the verifier, not a fallback. Never let an invalid
    // native report fall through to the historical verifier.
    return tx?native_can_plan_cli(tx,rx,vin?vin:"",path,output,false,!vin):
        historical_can_plan_cli("socketcan",vin?vin:"-",path,output);
}
static int verify_network_compat_cli(int argc,char** argv){
    const char* path=nullptr;const char* vin="-";const char* output=nullptr;
    bool vin_seen=false;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing verify-network option value");
        const char* value=argv[i++];
        if(key=="--report"&&!path)path=value;
        else if(key=="--output"&&!output)output=value;
        else if(key=="--vin"&&!vin_seen){vin=value;vin_seen=true;}
        else return error("Unexpected or duplicate verify-network option");
    }
    if(!path||!output)return error("verify-network requires --report and --output");
    if(vin_seen&&std::string_view(vin)=="-")return error("Explicit VIN must be a VIN");
    return historical_can_network_cli(vin,path,output);
}
static int historical_discovery_compat_cli(int argc,char** argv,bool bind){
    const char* discovery=nullptr;const char* scan=nullptr;const char* output=nullptr;
    for(int i=2;i<argc;){
        const std::string_view key(argv[i++]);
        if(i>=argc||std::string_view(argv[i]).starts_with("--"))return error("Missing discovery option value");
        const char* value=argv[i++];
        if(key==(bind?"--discovery":"--report")&&!discovery)discovery=value;
        else if(bind&&key=="--scan"&&!scan)scan=value;
        else if(key=="--output"&&!output)output=value;
        else return error("Unexpected or duplicate discovery option");
    }
    if(!discovery||!output||(bind&&!scan))return error("Discovery input and distinct proof destination required");
    if(!bind)return historical_legacy_discovery_cli(discovery,output);
    try{
        constexpr std::size_t discovery_limit=4u*1024u*1024u,scan_limit=64u*1024u*1024u;
        input d{},s{},da{},sa{};
        if(!load_regular(discovery,discovery_limit,&d)||!load_regular(scan,scan_limit,&s)||!separate(&d,&s))
            return error("Distinct bounded discovery and historical scan inputs required");
        const auto dv=cd::legacy::history::inspect(cd::json::parse_report(
            std::string_view(reinterpret_cast<const char*>(d.bytes.get()),d.length),discovery_limit));
        const auto sv=cd::legacy::history::inspect_historical_scan(cd::json::parse_report(
            std::string_view(reinterpret_cast<const char*>(s.bytes.get()),s.length),scan_limit));
        const auto result=cd::legacy::history::compare_historical_discovery_scan(dv,sv,d.digest,s.digest);
        const auto proof=cd::network::history::encode_historical_json(result)+"\n";
        if(!load_regular(discovery,discovery_limit,&da)||!same_input(&d,&da)||
            !load_regular(scan,scan_limit,&sa)||!same_input(&s,&sa))return error("Historical discovery or scan changed");
        if(!atomic_create(output,proof.data(),proof.size()))return error("Binding proof destination unavailable");
        if(fputs(proof.c_str(),stdout)==EOF||fflush(stdout)==EOF)return error("Binding proof console output failed");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}

static bool mode06_parse_hex(const char* raw,std::span<std::uint8_t> bytes){
    if(!raw||strlen(raw)!=bytes.size()*2)return false;
    for(std::size_t i=0;i<bytes.size();++i){
        unsigned value=0;
        for(std::size_t n=0;n<2;++n){
            const char ch=raw[i*2+n];
            if(ch>='0'&&ch<='9')value=value*16+static_cast<unsigned>(ch-'0');
            else if(ch>='A'&&ch<='F')value=value*16+static_cast<unsigned>(ch-'A'+10);
            else if(ch>='a'&&ch<='f')value=value*16+static_cast<unsigned>(ch-'a'+10);
            else return false;
        }
        bytes[i]=static_cast<std::uint8_t>(value);
    }
    return true;
}
static int mode06_availability_cli(int argc,char** argv){
    if(argc!=5)return error("Expected Mode 06 request hex, response hex and new output JSON");
    std::array<std::uint8_t,2> request{};
    std::array<std::uint8_t,6> response{};
    if(!mode06_parse_hex(argv[2],request)||!mode06_parse_hex(argv[3],response))
        return error("Expected exact 2-byte request and 6-byte response in hex");
    const auto decoded=cd::j1979::decode_mode06_availability(request,response);
    if(!decoded)return error("Invalid Mode 06 MID page, response echo or bitmap");
    try{
        using V=cd::json::Value;
        using Integer=cd::json::Integer;
        V::Array ids;
        for(const auto mid:decoded->monitor_ids)
            ids.push_back(V{Integer{std::to_string(mid)}});
        auto upper=[](std::string value){
            for(char& c:value)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
            return value;
        };
        const V report{V::Object{
            {"schema",V{std::string("camarodiag-j1979-mode06-availability-v1")}},
            {"protocol",V{std::string("SAE-J1979")}},
            {"source",V{std::string("OFFLINE_MODE06")}},
            {"request_hex",V{upper(argv[2])}},{"response_hex",V{upper(argv[3])}},
            {"base_mid",V{Integer{std::to_string(decoded->base_mid)}}},
            {"monitor_ids",V{std::move(ids)}},
            {"next_page_advertised",V{decoded->next_page_advertised}},
            {"physical_vehicle_verified",V{false}},
            {"ecu_attribution_verified",V{false}},
            {"monitor_verdict",V{}},{"diagnostic_verdict",V{}},
            {"permits_programming",V{false}}
        }};
        const auto output=cd::json::serialize(report,4096)+"\n";
        if(!atomic_create(argv[4],output.data(),output.size()))
            return error("A new Mode 06 report file is required");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}
static int mode06_tests_cli(int argc,char** argv){
    if(argc!=5)return error("Expected Mode 06 test request hex, response hex and new output JSON");
    const char* encoded=argv[3];
    if(!encoded)return error("Missing Mode 06 response");
    const std::size_t chars=strlen(encoded);
    if(chars<20||chars>8190||chars%2)return error("Mode 06 test response exceeds fixed bound");
    std::array<std::uint8_t,2> request{};
    std::vector<std::uint8_t> response(chars/2);
    if(!mode06_parse_hex(argv[2],request)||!mode06_parse_hex(encoded,response))
        return error("Malformed Mode 06 request/response hex");
    const std::size_t count=j1979_monitor_count(request.data(),response.data(),response.size());
    if(!count||count>455)return error("Mode 06 tests do not match the selected MID");
    try{
        using V=cd::json::Value;
        using Integer=cd::json::Integer;
        auto number=[](std::uint64_t x){return V{Integer{std::to_string(x)}};};
        auto decimal=[](double value){
            if(!std::isfinite(value))throw std::invalid_argument("Nonfinite Mode 06 engineering scale");
            std::ostringstream text;text.imbue(std::locale::classic());
            text<<std::scientific<<std::setprecision(16)<<value;
            return V{cd::json::Decimal{text.str()}};
        };
        auto upper=[](std::string value){
            for(char& c:value)if(c>='a'&&c<='f')c=static_cast<char>(c-'a'+'A');
            return value;
        };
        V::Array records;
        records.reserve(count);
        for(std::size_t index=0;index<count;++index){
            j1979_monitor_record record{};
            if(!j1979_monitor_decode(request.data(),response.data(),response.size(),index,&record))
                return error("Mode 06 monitor evidence differs from response bytes");
            V scaled;
            if(record.scaled){
                scaled=V{V::Object{
                    {"definition",V{std::string("ISO15031-5:2006-ANNEX-E-SUBSET")}},
                    {"unit",V{std::string(record.unit)}},
                    {"value",decimal(record.value)},
                    {"minimum",decimal(record.minimum)},
                    {"maximum",decimal(record.maximum)},
                    {"numeric_relation",V{std::string(j1979_monitor_relation_name(record.relation))}},
                    {"monitor_verdict",V{}}
                }};
            }
            records.push_back(V{V::Object{
                {"request_hex",V{upper(argv[2])}},{"record_index",number(index)},
                {"monitor_id",number(record.monitor_id)},{"test_id",number(record.test_id)},
                {"unit_scaling_id",number(record.scaling_id)},
                {"value_encoded",number(record.encoded_value)},
                {"minimum_encoded",number(record.encoded_minimum)},
                {"maximum_encoded",number(record.encoded_maximum)},
                {"scaled",std::move(scaled)}
            }});
        }
        const V report{V::Object{
            {"schema",V{std::string("camarodiag-j1979-mode06-tests-v1")}},
            {"protocol",V{std::string("SAE-J1979")}},
            {"source",V{std::string("OFFLINE_MODE06")}},
            {"request_hex",V{upper(argv[2])}},{"response_hex",V{upper(argv[3])}},
            {"record_count",number(count)},{"records",V{std::move(records)}},
            {"physical_vehicle_verified",V{false}},
            {"ecu_attribution_verified",V{false}},
            {"monitor_verdict",V{}},{"diagnostic_verdict",V{}},
            {"permits_programming",V{false}}
        }};
        const auto output=cd::json::serialize(report,2u*1024u*1024u)+"\n";
        if(!atomic_create(argv[4],output.data(),output.size()))
            return error("A new Mode 06 test evidence file is required");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}

static int application_evidence_cli(int argc,char** argv){
    if(argc!=5)return error("Expected J1979 request hex, response hex and new output JSON");
    const std::size_t qlen=strnlen(argv[2],7),rlen=strnlen(argv[3],8191);
    if(qlen<2||qlen>6||qlen%2||rlen<2||rlen>8190||rlen%2)
        return error("Invalid application evidence width");
    std::vector<std::uint8_t> request(qlen/2),response(rlen/2);
    if(!mode06_parse_hex(argv[2],request)||!mode06_parse_hex(argv[3],response))
        return error("Malformed application evidence hex");
    try{
        const auto evidence=cd::network::history::decode_historical_application(request,response);
        if(evidence=="null")return error("Invalid or unrelated historical J1979 response");
        const auto output=std::string("{\"schema\":\"camarodiag-j1979-application-offline-v1\",")+
            "\"protocol\":\"SAE-J1979\",\"historical_arithmetic_only\":true,"+
            "\"physical_vehicle_verified\":false,\"ecu_identity_verified\":false,"+
            "\"permits_programming\":false,\"request_hex\":"+cd::json::quote(argv[2])+
            ",\"response_hex\":"+cd::json::quote(argv[3])+",\"application_evidence\":"+evidence+"}\n";
        if(!atomic_create(argv[4],output.data(),output.size()))
            return error("A new application evidence file is required");
        return 0;
    }catch(const std::exception& e){return error(e.what());}
}

static int scr_history_review_cli(int argc,char** argv){
    if(argc!=5||std::string_view(argv[1])!="--audit-j1979-scr-history")
        return error("Usage: --audit-j1979-scr-history BEFORE_HEX AFTER_HEX DECLARED_KM");
    const std::string_view text(argv[4]);
    int distance{};
    const auto [end,ec]=std::from_chars(text.data(),text.data()+text.size(),distance);
    if(text.empty()||!std::all_of(text.begin(),text.end(),[](char c){return c>='0'&&c<='9';})||
        ec!=std::errc{}||end!=text.data()+text.size())
        return error("Invalid declared distance");
    const auto review=cd::j1979::mode08::review_scr_history_hex(argv[2],argv[3],distance);
    if(!review)return error("Expected two 15-byte uppercase application PDUs");
    printf("{\"schema\":\"camarodiag-j1979-scr-history-review-v1\",\"outcome\":\"%.*s\","
        "\"inducement_transition\":\"%.*s\",\"declared_distance_km\":%d,"
        "\"conditional_only\":true,\"context_verified\":false,"
        "\"reinitialization_verified\":false}\n",static_cast<int>(review->outcome.size()),
        review->outcome.data(),static_cast<int>(review->inducement_transition.size()),
        review->inducement_transition.data(),review->declared_distance_km);
    return 0;
}
int main(int argc, char **argv) {
    if(argc==2&&(!strcmp(argv[1],"--version")||!strcmp(argv[1],"-V"))){
        printf("CamaroDiag %s\\n",CAMARODIAG_VERSION);
        return 0;
    }
    // Reject mixed arguments before any hardware or network dispatch.
    for(int i=1;i<argc;++i)if(std::string_view(argv[i])==cd::gmlan_envelope::command)
        return cd::gmlan_envelope::cli(argc,argv);
    for(int i=1;i<argc;++i)if(std::string_view(argv[i])==cd::vat_numeric::command)
        return cd::vat_numeric::cli(argc,argv);
    for(int i=1;i<argc;++i)if(std::string_view(argv[i])==cd::e39_diagnostic_dispatch::command)
        return cd::e39_diagnostic_dispatch::cli(argc,argv);
    for(int i=1;i<argc;++i)if(std::string_view(argv[i])==cd::flexfuel_cross_os::command)
        return cd::flexfuel_cross_os::cli(argc,argv);
    for(int i=1;i<argc;++i)if(std::string_view(argv[i])==cd::gds_history::command)
        return cd::gds_history::cli(argc,argv);
    for(int i=1;i<argc;++i)if(!strcmp(argv[i],"--knowledge-compare")||!strcmp(argv[i],"--knowledge-key-status")||!strcmp(argv[i],"--knowledge-head")||!strcmp(argv[i],"--knowledge-inspect")||!strcmp(argv[i],"--knowledge-sync")||!strcmp(argv[i],"--knowledge-status")||!strcmp(argv[i],"--knowledge-query"))
        return cd::knowledge::cli(argc,argv);
    // Reject mixed hardware arguments before any compatibility dispatch.
    for(int i=1;i<argc;++i)if(!strcmp(argv[i],"--audit-j1979-scr-history"))
        return scr_history_review_cli(argc,argv);
    // Historical console names share the native dispatch and argument parsers.
    // Keep the synthetic argv alive until the selected command returns.
    std::vector<char*> compatibility_argv;
    std::string compatibility_command;
    if(argc>0&&argv[0]){
        const std::string_view invoked(argv[0]);
        const auto name=invoked.substr(invoked.find_last_of('/')==invoked.npos?0:invoked.find_last_of('/')+1);
        if(name=="camarodiagconnectors-j1979-live-native")return historical_live_native_cli(argc,argv,1);
        if(name=="camarodiagconnectors-j1979-legacy-mutation")return historical_legacy_maintenance_cli(argc,argv,1);
        if(name=="camarodiagconnectors-j1979-clear"||name=="camarodiagconnectors-j1979-evap")
            return historical_direct_maintenance_cli(argc,argv,name=="camarodiagconnectors-j1979-clear",1);
        if(name=="camarodiagconnectors-j1979")compatibility_command="scan-can";
        else if(name=="camarodiagconnectors-j1979-legacy")compatibility_command="--j1979-legacy";
        else if(name=="camarodiagconnectors-doip")compatibility_command="doip";
        if(!compatibility_command.empty()){
            compatibility_argv.reserve(static_cast<std::size_t>(argc)+2);
            compatibility_argv.push_back(argv[0]);
            compatibility_argv.push_back(compatibility_command.data());
            for(int i=1;i<argc;++i)compatibility_argv.push_back(argv[i]);
            compatibility_argv.push_back(nullptr);
            ++argc;
            argv=compatibility_argv.data();
        }
    }
    if(argc>=2&&!strcmp(argv[1],"live-native"))return historical_live_native_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"legacy-mutation"))return historical_legacy_maintenance_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"maintenance-journal")&&
        (argc==2||!strcmp(argv[2],"--help")||!strcmp(argv[2],"-h"))){
        puts("Native CM/1 maintenance journal (historical CLI compatibility)\n"
             "  maintenance-journal inspect|inspect-prefix --journal FILE --vin VIN --output NEW.json\n"
             "  maintenance-journal verify|verify-prefix --journal FILE --report REPORT --vin VIN --output NEW.json\n"
             "  maintenance-journal capture|archive --operation clear|evap --port PORT --key-file FILE\n"
             "    --vin VIN --tx HEX --rx HEX [--extended] [--budget-ms 60000] --journal NEW.cm --output NEW.json [--fr]\n"
             "Capture/archive require an interactive terminal and explicit approval; no automatic retry.\n"
             "Offline return codes: 0 consistent, 7 recovery required, 2 rejected.");
        return 0;
    }
    if(argc>=3&&!strcmp(argv[1],"maintenance-journal")&&!strcmp(argv[2],"capture"))return capture_cu45(argc,argv,cd::cu45::Mode::maintenance);
    if(argc>=3&&!strcmp(argv[1],"maintenance-journal")&&!strcmp(argv[2],"archive"))return capture_cu45(argc,argv,cd::cu45::Mode::archive);
    if(argc>=3&&!strcmp(argv[1],"maintenance-journal")&&
        (!strcmp(argv[2],"inspect")||!strcmp(argv[2],"verify")||!strcmp(argv[2],"inspect-prefix")||!strcmp(argv[2],"verify-prefix")))
        return historical_cm1_offline(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"doip"))return cd::doip::discovery_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"discover-connector")||!strcmp(argv[1],"--list-ports")||!strcmp(argv[1],"--port")))
        return cd::usbdiscovery::cli(argc,argv);
    if(argc>=2&&offline_command(argv[1]))return offline_cli(argc,argv);
    for(int i=1;i<argc;++i)if(!strcmp(argv[i],"--first-install-connector-firmware"))
        return cd::firmware_usb::first_install_cli::run(argc,argv);
    for(int i=1;i<argc;++i)if(!strcmp(argv[i],"--update-connector-firmware"))
        return cd::firmware_usb::update_cli::run(argc,argv);
    for(int i=1;i<argc;++i)if(!strcmp(argv[i],"--inspect-connector-package"))
        return cd::firmware_package_cli::run(argc,argv);
    for(int i=1;i<argc;++i)if(!strcmp(argv[i],"--probe-connector-rom"))
        return cd::firmware_usb::rom_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--check-debug-updates")||!strcmp(argv[1],"--open-debug-update")))return cd::debug::cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--check-updates")||!strcmp(argv[1],"--download-update")))return cd::updates::check_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--j1979-mode09-socketcan"))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--j1979-mode09-campaign")||!strcmp(argv[1],"--j1979-mode09-elm-campaign")))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-mode09-campaign"))return cd::j1979::mode09::verify_data_campaign_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--extract-j1979-mode09-campaign-type"))return cd::j1979::mode09::extract_data_campaign_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--j1979-mode09-read"))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--j1979-mode06-discover")||!strcmp(argv[1],"--j1979-mode06-elm-discover")))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--j1979-mode06-campaign")||!strcmp(argv[1],"--j1979-mode06-elm-campaign")))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-mode06-campaign"))return cd::j1979::mode06::verify_campaign_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--extract-j1979-mode06-campaign-mid"))return cd::j1979::mode06::extract_campaign_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-mode06-inventory"))return cd::j1979::mode06::verify_inventory_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--j1979-mode06-read"))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--j1979-mode06-elm-read")||
        !strcmp(argv[1],"--j1979-mode09-elm-discover")||
        !strcmp(argv[1],"--j1979-mode09-elm-read")))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-elm-monitor-trace"))return cd::elmcan::monitor::verify_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-mode06-report"))return cd::j1979::mode06::verify_physical_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--j1979-pids")||!strcmp(argv[1],"--j1979-elm-pids")||
        !strcmp(argv[1],"--j1979-mode08-discover")||!strcmp(argv[1],"--j1979-mode08-elm-discover")))return cd::j1979::mode09::socket_discovery_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"--verify-j1979-pids-report")||!strcmp(argv[1],"--verify-j1979-mode08-inventory")))return cd::j1979::pid::verify_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-mode09-report"))return cd::j1979::mode09::verify_can_report_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-mode09-data-report"))return cd::j1979::mode09::verify_physical_data_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-mode09-data"))return cd::j1979::mode09::inspect_data_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-mode09-availability"))return cd::j1979::mode09::inspect_offline(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-mode06-availability"))return mode06_availability_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-application"))return application_evidence_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-mode06-tests"))return mode06_tests_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-discovery"))return historical_discovery_compat_cli(argc,argv,false);
    if(argc>=2&&!strcmp(argv[1],"compare-legacy-discovery-scan"))return historical_discovery_compat_cli(argc,argv,true);
    if(argc==7&&!strcmp(argv[1],"--inspect-j1979-native-live"))return native_can_plan_cli(argv[2],argv[3],argv[4],argv[5],argv[6],true);
    if(argc==7&&!strcmp(argv[1],"--inspect-j1979-native-can-plan"))return native_can_plan_cli(argv[2],argv[3],argv[4],argv[5],argv[6]);
    if(argc>=2&&!strcmp(argv[1],"--assess-j1979-gm-dpf"))return gm_dpf_worksheet_cli(argc,argv);
    if(argc==8&&!strcmp(argv[1],"--compare-j1979-dpf-reports"))
        return native_dpf_comparison_cli(argv[2],argv[3],argv[4],argv[5],argv[6],argv[7]);
    if(argc==7&&!strcmp(argv[1],"--inspect-j1979-dpf-report"))
        return native_can_plan_cli(argv[2],argv[3],argv[4],argv[5],argv[6],false,false,true);
    if(argc==6&&!strcmp(argv[1],"--inspect-j1979-native-can-discovery"))
        return native_can_plan_cli(argv[2],argv[3],nullptr,argv[4],argv[5],false,true);
    if(argc>=2&&!strcmp(argv[1],"verify-native-live-projection"))return project_native_live_cli(argc,argv,false,true);
    if(argc>=2&&!strcmp(argv[1],"verify-network-journals"))return verify_network_journal_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"inspect-socketcan-journal")||!strcmp(argv[1],"recover-socketcan-report")||!strcmp(argv[1],"verify-socketcan-journal")))return socket_campaign_cli(argc,argv,argv[1]);
    if(argc==6&&!strcmp(argv[1],"--verify-j1979-live-native-raw-csv"))
        return cl1_raw_csv_cli(argv[2],argv[3],argv[5],argv[4]);
    if(argc==5&&(!strcmp(argv[1],"--export-j1979-live-native-raw-csv")||!strcmp(argv[1],"--export-j1979-live-native-csv")))
        return cl1_raw_csv_cli(argv[2],argv[3],argv[4]);
    if(argc>=2&&(!strcmp(argv[1],"--project-j1979-live-native")||
        !strcmp(argv[1],"--export-j1979-live-native-values-csv")||!strcmp(argv[1],"--verify-j1979-live-native-projection")||
        !strcmp(argv[1],"--verify-j1979-live-native-values-csv")))
        return cl1_scalar_compat_cli(argc,argv,argv[1]);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-live-portable"))return portable_cl1_prefix_cli(argc,argv,false,false);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-live-portable"))return portable_cl1_prefix_cli(argc,argv,true,false);
    if(argc>=2&&!strcmp(argv[1],"--inspect-j1979-live-portable-prefix"))return portable_cl1_prefix_cli(argc,argv,false);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-live-portable-prefix"))return portable_cl1_prefix_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"--compare-j1979-cl1-scalar"))return cl1_comparison_cli(argc,argv,false);
    if(argc>=2&&!strcmp(argv[1],"--verify-j1979-cl1-scalar-comparison"))return cl1_comparison_cli(argc,argv,true);
    if(argc>=2&&(!strcmp(argv[1],"project-cl1-live")||!strcmp(argv[1],"export-cl1-live-csv")||
        !strcmp(argv[1],"verify-cl1-live-projection")||!strcmp(argv[1],"project-cl1-scalar")||
        !strcmp(argv[1],"export-cl1-scalar-csv")||!strcmp(argv[1],"verify-cl1-scalar")||!strcmp(argv[1],"verify-cl1-scalar-csv")))
        return cl1_numeric_cli(argc,argv,argv[1]);
    if(argc>=2&&!strcmp(argv[1],"project-native-live")){
        // Preserve the established native --report command. Named catalogue
        // arguments select the archived binary projection contract.
        for(int i=2;i<argc;++i)if(std::string_view(argv[i])=="--catalogue"||std::string_view(argv[i])=="--capture")
            return historical_catalogue_options(argc,argv,false,false,"cl1");
        return project_native_live_cli(argc,argv,false);
    }
    if(argc>=2&&!strcmp(argv[1],"verify-native-projection"))return historical_catalogue_options(argc,argv,true,false,"cl1");
    if(argc>=2&&!strcmp(argv[1],"project-native-freeze"))return historical_catalogue_options(argc,argv,false,false,"cf1");
    if(argc>=2&&!strcmp(argv[1],"verify-native-freeze-projection"))return historical_catalogue_options(argc,argv,true,false,"cf1");
    if(argc>=2&&!strcmp(argv[1],"export-native-live-csv"))return project_native_live_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"export-legacy-live-csv"))return legacy_live_csv_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-live-csv"))return legacy_live_csv_cli(argc,argv,false,true);
    if(argc>=2&&!strcmp(argv[1],"export-legacy-live-raw-csv"))return legacy_live_csv_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-live-raw-csv"))return legacy_live_csv_cli(argc,argv,true,true);
    if(argc>=2&&(!strcmp(argv[1],"project-live-evidence")||!strcmp(argv[1],"export-live-evidence-csv")||
        !strcmp(argv[1],"verify-live-evidence")||!strcmp(argv[1],"verify-live-evidence-csv")||!strcmp(argv[1],"export-raw-live-csv")||
        !strcmp(argv[1],"verify-raw-live-csv")))return live_evidence_cli(argc,argv,argv[1]);
    if(argc>=2&&!strcmp(argv[1],"compare-native-live"))return compare_native_live_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"compare-legacy-live"))return compare_legacy_live_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-live-comparison"))return compare_legacy_live_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"compare-live"))return compare_live_compat_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-can-mutation"))return historical_maintenance_compat_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-mutation"))return historical_maintenance_compat_cli(argc,argv,false);
    if(argc>=2&&!strcmp(argv[1],"verify-live"))return verify_legacy_compat_cli(argc,argv,false,false,true);
    if(argc>=2&&!strcmp(argv[1],"verify-freeze"))return verify_legacy_compat_cli(argc,argv,false,true);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-freeze"))return verify_legacy_compat_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy"))return verify_legacy_compat_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-network"))return verify_network_compat_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--capture-socketcan-passive"))return cd::j1979::socketcan::passive_capture_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"--inspect-socketcan-link"))return cd::j1979::socketcan::inspect_link_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"probe-gmlan-identity"))return cd::gmlan::cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-scan-can"))return verify_scan_can_cli(argc,argv);
    if(argc==5&&!strcmp(argv[1],"--inspect-j1979-historical-can-network"))return historical_can_network_cli(argv[2],argv[3],argv[4]);
    if(argc==6&&!strcmp(argv[1],"--inspect-j1979-historical-can-plan"))return historical_can_plan_cli(argv[2],argv[3],argv[4],argv[5]);
    if(argc==4&&!strcmp(argv[1],"--inspect-j1979-can-discovery-report"))return historical_can_discovery_cli(argv[2],argv[3]);
    if(argc==8&&!strcmp(argv[1],"--bind-j1979-historical-legacy-discovery"))return bind_legacy_discovery_cli(argv[2],argv[3],argv[4],argv[5],argv[6],argv[7]);
    if(argc==4&&!strcmp(argv[1],"--inspect-j1979-historical-legacy-discovery"))return historical_legacy_discovery_cli(argv[2],argv[3]);
    if (argc == 2 && (!strcmp(argv[1], "--help") || !strcmp(argv[1], "-h"))) {
        usage(stdout); return 0;
    }
    if(argc>=2&&!strcmp(argv[1],"project-live"))return historical_catalogue_options(argc,argv,false,false);
    if(argc>=2&&!strcmp(argv[1],"verify-projection"))return historical_catalogue_options(argc,argv,true,false);
    if(argc>=2&&!strcmp(argv[1],"verify-local-projection"))return historical_catalogue_options(argc,argv,true,true);
    if(argc>=2&&!strcmp(argv[1],"inspect-catalogue"))return catalogue_inventory_options(argc,argv,false);
    if(argc>=2&&!strcmp(argv[1],"inspect-freeze-catalogue"))return catalogue_inventory_options(argc,argv,true);
    if (argc==7 && !strcmp(argv[1],"--inspect-j1979-catalogue"))return catalogue_inventory_cli(argv[2],argv[3],argv[4],argv[5],argv[6]);
    if (argc>=3 && !strcmp(argv[1],"--project-j1979-catalogue"))return catalogue_projection_cli(argc,argv,false);
    if (argc>=3 && !strcmp(argv[1],"--verify-j1979-catalogue"))return catalogue_projection_cli(argc,argv,true);
    if (argc>=3 && !strcmp(argv[1],"--export-j1979-catalogue-csv"))return catalogue_projection_cli(argc,argv,false,true);
    if (argc>=3 && !strcmp(argv[1],"--verify-j1979-catalogue-csv"))return catalogue_projection_cli(argc,argv,true,true);
    if (argc>=3 && !strcmp(argv[1],"--j1979-legacy-live"))return legacy_live_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"record-legacy-live"))return legacy_live_cli(argc,argv);
    if (argc==7 && !strcmp(argv[1],"--inspect-j1979-legacy-live"))return legacy_live_replay(argv[2],argv[3],argv[4],argv[5],argv[6],nullptr);
    if (argc==8 && !strcmp(argv[1],"--verify-j1979-legacy-live"))return legacy_live_replay(argv[2],argv[3],argv[4],argv[5],argv[6],argv[7]);
    if (argc>=3 && !strcmp(argv[1],"--j1979-legacy-freeze"))return legacy_freeze_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"record-legacy-freeze"))return legacy_freeze_cli(argc,argv);
    if (argc==7 && !strcmp(argv[1],"--inspect-j1979-legacy-freeze"))return legacy_freeze_replay(argv[2],argv[3],argv[4],argv[5],argv[6],nullptr);
    if (argc==8 && !strcmp(argv[1],"--verify-j1979-legacy-freeze"))return legacy_freeze_replay(argv[2],argv[3],argv[4],argv[5],argv[6],argv[7]);
    if(argc>=2&&(!strcmp(argv[1],"--project-j1979-legacy-live-journal")||
        !strcmp(argv[1],"--export-j1979-legacy-live-journal-csv")||!strcmp(argv[1],"--verify-j1979-legacy-live-journal-csv")||
        !strcmp(argv[1],"--verify-j1979-legacy-live-journal")||
        !strcmp(argv[1],"--export-j1979-legacy-live-journal-raw-csv")||!strcmp(argv[1],"--verify-j1979-legacy-live-journal-raw-csv")))
        return legacy_live_journal_cli(argc,argv,argv[1]);
    if (argc==7 && !strcmp(argv[1],"--inspect-j1979-legacy-journal"))return legacy_journal_cli(argv[2],argv[3],argv[4],argv[5],argv[6],false);
    if (argc>=2 && !strcmp(argv[1],"--verify-j1979-legacy-journal-capture"))return legacy_journal_capture_cli(argc,argv);
    if (argc>=2 && !strcmp(argv[1],"--verify-j1979-legacy-journal-report"))return legacy_journal_capture_cli(argc,argv,true);
    if (argc==7 && !strcmp(argv[1],"--recover-j1979-legacy-journal"))return legacy_journal_cli(argv[2],argv[3],argv[4],argv[5],argv[6],true);
    if (argc==7 && !strcmp(argv[1],"--inspect-j1979-legacy-scan"))return legacy_scan_replay(argv[2],argv[3],argv[4],argv[5],argv[6],nullptr);
    if (argc==8 && !strcmp(argv[1],"--verify-j1979-legacy-scan"))return legacy_scan_replay(argv[2],argv[3],argv[4],argv[5],argv[6],argv[7]);
    if (argc>=3 && !strcmp(argv[1],"--inspect-j1979-historical-can-maintenance"))return historical_can_mutation_cli(argc,argv);
    if (argc>=3 && !strcmp(argv[1],"--inspect-j1979-legacy-maintenance"))return legacy_mutation_inspect_cli(argc,argv);
    if (argc>=3 && !strcmp(argv[1],"--j1979-legacy-maintenance"))return legacy_maintenance_cli(argc,argv);
    if(argc==3&&!strcmp(argv[1],"--j1979-legacy")&&
       (!strcmp(argv[2],"--help")||!strcmp(argv[2],"-h"))){
        puts("Native SAE J1979 legacy read-only scan\n"
             "  --j1979-legacy --port DEVICE --protocol 1..5 --output NEW.json --confirm-physical-channel\n"
             "  [--source discover|HEX] [--vin VIN] [--budget SECONDS]\n"
             "A VIN requires an explicitly selected source; discovery never selects an ECU.\n"
             "A dedicated adapter and local interactive consent are required.");
        return 0;
    }
    if (argc>=3 && !strcmp(argv[1],"--j1979-legacy")){
        // Historical --source discover is a one-PID read-only discovery,
        // never an implicit selection of the first responding ECU.
        bool discovery=false;
        for(int i=2;i+1<argc;++i)
            if(!strcmp(argv[i],"--source")&&legacy_discover_token(argv[i+1]))discovery=true;
        return legacy_discovery_cli(argc,argv,!discovery);
    }
    if (argc>=3 && !strcmp(argv[1],"--j1979-legacy-discover"))return legacy_discovery_cli(argc,argv);
    if (argc==6 && !strcmp(argv[1],"--inspect-j1979-legacy-discovery"))return replay_legacy_discovery(argv[2],argv[3],argv[4],argv[5]);
    if (argc>=3 && !strcmp(argv[1],"--j1979-usb"))return capture_cu1(argc,argv);
    if(argc==3&&!strcmp(argv[1],"record-j1979-capture")&&(!strcmp(argv[2],"--help")||!strcmp(argv[2],"-h"))){
        puts("CU/1 read-only acquisition: record-j1979-capture --port PORT --key-file FILE --tx ID --rx ID\n"
             "  --vehicle LABEL --ecu LABEL --connector LABEL --capture NEW.cj --output NEW.json\n"
             "  [--vin VIN] [--budget-ms 60000] [--extended]\n"
             "CAN identifiers accept decimal or 0x-prefixed hexadecimal. Requires local interactive consent.\n"
             "Use qualified hardware; no maintenance or automatic retry.");
        return 0;
    }
    if(argc>=2&&!strcmp(argv[1],"record-j1979-capture"))return capture_cu1(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"inspect-native-freeze"))return historical_cf1_inspection_cli(argc,argv,false,false);
    if(argc>=2&&!strcmp(argv[1],"inspect-native-freeze-prefix"))return historical_cf1_inspection_cli(argc,argv,true,false);
    if(argc>=2&&!strcmp(argv[1],"verify-native-freeze-prefix"))return historical_cf1_inspection_cli(argc,argv,true,true);
    if(argc>=2&&!strcmp(argv[1],"verify-native-freeze"))return verify_historical_cf1_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"export-j1979-capture")||!strcmp(argv[1],"--j1979-capture")))
        return export_historical_cj1_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"verify-j1979-capture"))return verify_historical_cj1_cli(argc,argv);
    if (argc==6 && !strcmp(argv[1],"--verify-j1979-campaign"))return verify_cj1_cli(argv[2],argv[3],argv[4],argv[5]);
    if (argc==5 && !strcmp(argv[1],"--inspect-j1979-campaign"))
        return cj1_inspect_cli(argv[2],argv[3],argv[4]);
    if(argc>=2&&(!strcmp(argv[1],"j1979-clear")||!strcmp(argv[1],"j1979-evap")))
        return historical_direct_maintenance_cli(argc,argv,!strcmp(argv[1],"j1979-clear"));
    if (argc>=3 && !strcmp(argv[1],"--j1979-elm-can-maintenance"))return direct_maintenance_cli(argc,argv,true);
    if (argc>=3 && !strcmp(argv[1],"--j1979-maintenance-can"))return direct_maintenance_cli(argc,argv);
    if (argc>=3 && !strcmp(argv[1],"--j1979-maintenance-usb"))return capture_cu45(argc,argv,cd::cu45::Mode::maintenance);
    if (argc>=3 && !strcmp(argv[1],"--j1979-maintenance-archive"))return capture_cu45(argc,argv,cd::cu45::Mode::archive);
    if (argc==5 && !strcmp(argv[1],"--inspect-j1979-maintenance"))
        return cm1_cli(argv[2],argv[4],nullptr,argv[3],false);
    if (argc==5 && !strcmp(argv[1],"--inspect-j1979-maintenance-prefix"))
        return cm1_cli(argv[2],argv[4],nullptr,argv[3],true);
    if (argc==6 && !strcmp(argv[1],"--verify-j1979-maintenance"))
        return cm1_cli(argv[2],argv[3],argv[4],argv[5],false);
    if (argc==6 && !strcmp(argv[1],"--verify-j1979-maintenance-archive"))
        return verify_cu5_archive(argv[2],argv[3],argv[4],argv[5]);
    if (argc==6 && !strcmp(argv[1],"--verify-j1979-maintenance-prefix"))
        return cm1_cli(argv[2],argv[3],argv[4],argv[5],true);
    if (argc >= 3 && (!strcmp(argv[1], "--j1979-live-usb-native")||!strcmp(argv[1],"--j1979-live-native")))
        return capture_cl1_native(argc,argv);
    if (argc>=3 && !strcmp(argv[1],"--inspect-j1979-elm-campaign"))return elm_campaign_cli(argc,argv,false);
    if (argc>=3 && !strcmp(argv[1],"--verify-j1979-elm-campaign"))return elm_campaign_cli(argc,argv,true);
    if (argc>=3 && !strcmp(argv[1],"--inspect-j1979-elm-journal"))return elm_journal_cli(argc,argv,false);
    if (argc>=3 && !strcmp(argv[1],"--recover-j1979-elm-journal"))return elm_journal_cli(argc,argv,true);
    if (argc>=3 && !strcmp(argv[1],"--inspect-j1979-elm-trace"))return elm_trace_cli(argc,argv,false);
    if (argc>=3 && !strcmp(argv[1],"--verify-j1979-elm-trace"))return elm_trace_cli(argc,argv,true);
    if (argc>=3 && !strcmp(argv[1],"--verify-j1979-elm-journal"))return elm_trace_cli(argc,argv,true,true);
    if (argc>=2 && !strcmp(argv[1],"--verify-j1979-elm-recovered-trace"))return elm_journal_trace_cli(argc,argv);
    if (argc>=3 && !strcmp(argv[1],"--j1979-elm-can-freeze"))return elm_freeze_cli(argc,argv);
    if (argc>=3 && !strcmp(argv[1],"--j1979-elm-can"))return elm_can_cli(argc,argv,false);
    if (argc>=3 && !strcmp(argv[1],"--j1979-elm-live"))return elm_can_cli(argc,argv,true);
    if (argc>=3 && !strcmp(argv[1],"--j1979-can-discover"))return network_cli(argc,argv,NetworkMode::discover);
    if (argc>=3 && !strcmp(argv[1],"--j1979-can-network"))return network_cli(argc,argv,NetworkMode::scan);
    if (argc>=3 && !strcmp(argv[1],"--j1979-network"))return network_cli(argc,argv,NetworkMode::common);
    if(argc>=2&&!strcmp(argv[1],"export-live-report"))return historical_socket_live_cli(argc,argv,false);
    if(argc>=2&&!strcmp(argv[1],"verify-live-report"))return historical_socket_live_cli(argc,argv,true);
    if(argc>=2&&!strcmp(argv[1],"export-legacy-live-report"))return historical_socket_live_cli(argc,argv,false,true);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-live-report"))return historical_socket_live_cli(argc,argv,true,true);
    if(argc>=2&&!strcmp(argv[1],"export-live-csv"))return historical_live_csv_cli(argc,argv);
    if(argc>=2&&(!strcmp(argv[1],"record-live")||!strcmp(argv[1],"scan-can")))return j1979_can_cli(argc,argv);
    if (argc >= 3 && (!strcmp(argv[1], "--j1979-can") ||
                      !strcmp(argv[1], "--j1979-live")))
        return j1979_can_cli(argc, argv);
    if (argc >= 3 && !strcmp(argv[1], "--j1979-freeze-can"))return socket_freeze_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"record-freeze"))return socket_freeze_cli(argc,argv);
    if(argc>=2&&!strcmp(argv[1],"export-freeze-report"))return historical_freeze_capture_cli(argc,argv,false,false);
    if(argc>=2&&!strcmp(argv[1],"verify-freeze-report"))return historical_freeze_capture_cli(argc,argv,true,false);
    if(argc>=2&&!strcmp(argv[1],"export-legacy-freeze-report"))return historical_freeze_capture_cli(argc,argv,false,true);
    if(argc>=2&&!strcmp(argv[1],"verify-legacy-freeze-report"))return historical_freeze_capture_cli(argc,argv,true,true);
    if (argc >= 3 && (!strcmp(argv[1], "--j1979-freeze-native")||!strcmp(argv[1],"record-native-freeze")))
        return capture_native(argc, argv);
    if (argc == 5 && !strcmp(argv[1], "--inspect-j1979-live-native-prefix"))
        return cl1_inspect_cli(argv[2],argv[3],argv[4],true);
    if (argc == 5 && !strcmp(argv[1], "--inspect-j1979-live-native"))
        return cl1_inspect_cli(argv[2],argv[3],argv[4],false);
    if (argc == 6 && !strcmp(argv[1], "--verify-j1979-live-native-prefix"))
        return cl1_verify_cli(argv[2],argv[3],argv[4],argv[5],true);
    if (argc == 6 && !strcmp(argv[1], "--verify-j1979-live-native"))
        return cl1_verify_cli(argv[2],argv[3],argv[4],argv[5],false);
    if (argc == 5 && !strcmp(argv[1], "--inspect-j1979-freeze-native"))
        return inspect_complete(argv[2], argv[3], argv[4]);
    if (argc == 5 && !strcmp(argv[1], "--inspect-j1979-freeze-native-prefix"))
        return inspect(argv[2], argv[3], argv[4]);
    if (argc == 6 && !strcmp(argv[1], "--verify-j1979-freeze-native"))
        return verify_complete(argv[2], argv[3], argv[4], argv[5]);
    if (argc == 6 && !strcmp(argv[1], "--verify-j1979-freeze-native-prefix"))
        return verify(argv[2], argv[3], argv[4], argv[5]);
    usage(stderr);
    return 2;
}
