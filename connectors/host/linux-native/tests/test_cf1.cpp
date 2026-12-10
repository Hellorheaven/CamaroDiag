#include "cf1.h"
#include "j1979_cf1_history.hpp"
#include "j1979_can_freeze_history.hpp"
#include <stdexcept>
#include <string>

#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* Purely synthetic CF/1 fixtures. No actual vehicle/ECU access is needed.
 * Keep tests in source, but run only during final protocol gate.
 */
static const char vin[] = "2G1FA1E30D7654321";
static uint8_t data[6000];
static size_t position;
static uint16_t sequence;
static void put16(uint8_t *p, uint16_t v) {
    p[0] = (uint8_t)v; p[1] = (uint8_t)(v >> 8);
}
static void put32(uint8_t *p, uint32_t v) {
    for (size_t i = 0; i < 4; ++i) p[i] = (uint8_t)(v >> (8*i));
}
static void append(uint8_t type, const uint8_t *payload, size_t size) {
    assert(position + size + 12 <= sizeof(data) && size <= CF1_MAX_BODY);
    uint8_t *p = data + position;
    p[0] = 'C'; p[1] = 'F'; p[2] = 1; p[3] = type;
    put16(p + 4, sequence++);
    put16(p + 6, (uint16_t)size);
    memcpy(p + 8, payload, size);
    put32(p + 8 + size, cf1_crc32(p, 8 + size));
    position += 12 + size;
}
static void append_observation(uint8_t result, int attempted,
                               const uint8_t *request, size_t rlen,
                               const uint8_t *response, size_t length) {
    uint8_t p[CF1_MAX_BODY];
    assert(rlen <= 3 && length <= CF1_MAX_RESPONSE);
    memset(p, 0, sizeof(p));
    p[0] = result; p[1] = (uint8_t)attempted;
    p[2] = (uint8_t)rlen;
    put32(p + 4, 12);
    put16(p + 8, (uint16_t)length);
    memcpy(p + 10, request, rlen);
    if (length) memcpy(p + 10 + rlen, response, length);
    append(2, p, 10 + rlen + length);
}
static void prepare_plan(bool multiple=false) {
    uint8_t plan[CF1_PLAN_SIZE] = {0};
    position = sequence = 0;
    put32(plan, 0x7e0); put32(plan + 4, 0x7e8);
    put32(plan + 9, 60000);
    memcpy(plan + 13, vin, 17);
    plan[30] = 1; plan[31] = 0;
    plan[39] = 1; plan[40] = 0x0c;
    if(multiple){plan[30]=2;plan[32]=1;plan[39]=2;plan[41]=0x0d;}
    append(1, plan, sizeof(plan));
}
static void make_capture(bool changed_trigger=false,bool wrong_final=false) {
    const uint8_t vin_req[] = {9, 2};
    uint8_t vin_response[20] = {0x49, 2, 1};
    const uint8_t support_req[] = {2, 0, 0};
    const uint8_t support_response[] = {0x42, 0, 0, 0x40, 0x10, 0, 0};
    const uint8_t trigger_req[] = {2, 2, 0};
    const uint8_t trigger_response[] = {0x42, 2, 0, 0x12, 0x34};
    const uint8_t measurement_req[] = {2, 0x0c, 0};
    const uint8_t measurement_response[] = {0x42, 0x0c, 0, 0x10, 0};
    prepare_plan();
    memcpy(vin_response + 3, vin, 17);
    append_observation(1, 1, vin_req, 2, vin_response, sizeof(vin_response));
    append_observation(1, 1, support_req, 3, support_response, sizeof(support_response));
    append_observation(1, 1, trigger_req, 3, trigger_response, sizeof(trigger_response));
    append_observation(1, 1, measurement_req, 3, measurement_response, sizeof(measurement_response));
    const uint8_t changed_response[] = {0x42,2,0,0x03,0x02};
    append_observation(1, 1, trigger_req, 3, changed_trigger?changed_response:trigger_response, sizeof(trigger_response));
    if(wrong_final)vin_response[19]='2';
    append_observation(1, 1, vin_req, 2, vin_response, sizeof(vin_response));
}
static void allowed(const uint8_t *bytes, size_t length) {
    cf1_evidence e{}; char err[200] = {0};
    int status = cf1_inspect_prefix(bytes, length, vin, &e, err, sizeof(err));
    if (status) fprintf(stderr, "Unexpected native CF/1 denial: %s\n", err);
    assert(status == 0);
    assert(e.execution_completed == false && e.capture_integrity_verified == false);
    assert(e.physical_vehicle_verified == false);
    cf1_evidence_free(&e);
}
static void refused(const uint8_t *bytes, size_t length, const char *expected) {
    cf1_evidence e{}; char err[200] = {0};
    assert(cf1_inspect_prefix(bytes, length, expected, &e, err, sizeof(err)) != 0);
    assert(!e.execution_completed);
    cf1_evidence_free(&e);
}
static void checks(void) {
    assert(cf1_valid_vin(vin));
    assert(!cf1_valid_vin("2G1FA1E30D765432Q")); /* Q is forbidden in VIN. */
    assert(!cf1_valid_vin("2G1FA1E30D765432I"));
    assert(!cf1_valid_vin("2G1FA1E30D765432O"));
    assert(!cf1_valid_vin("2G1FA1E30D765432"));
    assert(cf1_crc32((const uint8_t *)"123456789", 9) == 0xcbf43926u);
    make_capture();
    size_t full_size = position;
    allowed(data, position);
    cf1_evidence e{}; char err[200] = {0};
    assert(cf1_inspect_prefix(data, position, vin, &e, err, sizeof(err)) == 0);
    assert(e.record_count == 7 && e.observation_count == 6);
    assert(e.visited_frames == 1 && !strcmp(e.progress[0].provisional_status, "COMPLETE"));
    assert(e.progress[0].inventory_complete && e.progress[0].trigger_stable);
    assert(e.progress[0].advertised_count == 1 && e.progress[0].measurement_count == 1);
    assert(e.initial_vin_observed && e.final_vin_observed);
    assert(!e.has_next_request && !e.replay_missing_observation);
    assert(!strcmp(e.interruption, "MISSING_TERMINAL"));
    cf1_evidence_free(&e);

    /* Only the canonical plan is complete: next request is theoretical VIN. */
    size_t just_plan = 12 + CF1_PLAN_SIZE;
    assert(cf1_inspect_prefix(data, just_plan, vin, &e, err, sizeof(err)) == 0);
    assert(e.record_count == 1 && !e.observation_count);
    assert(e.replay_missing_observation && e.has_next_request &&
           e.next_request_length == 2 && e.next_request[0] == 9 && e.next_request[1] == 2);
    assert(!e.has_last_request);
    cf1_evidence_free(&e);

    assert(cf1_inspect_prefix(data, full_size - 1, vin, &e, err, sizeof(err)) == 0);
    assert(e.observation_count == 5 && e.discarded_tail_bytes > 0);
    assert(!strcmp(e.interruption, "TRUNCATED_RECORD") && e.has_next_request);
    assert(e.next_request[0] == 9 && e.next_request[1] == 2);
    cf1_evidence_free(&e);

    /* Complete records must have valid CRC; partial headers must be canonical. */
    data[just_plan - 1] ^= 1;
    refused(data, full_size, vin);
    data[just_plan - 1] ^= 1;
    data[4] = 1;
    refused(data, full_size, vin);
    data[4] = 0;
    data[just_plan] = 'X';
    refused(data, full_size, vin);
    data[just_plan] = 'C';

    refused(data, full_size, "1G1FA1E30D7654321");
    refused(data, full_size, "2G1FA1E30D765432Q");
    data[just_plan + 8 + 10] ^= 1; /* Wrong request and CRC. */
    refused(data, full_size, vin);
    data[just_plan + 8 + 10] ^= 1;

    /* Recompute CRC so wrong request order cannot hide behind checksum. */
    size_t second_record = just_plan;
    uint16_t second_body = (uint16_t)(data[second_record + 6] |
                                      (data[second_record + 7] << 8));
    data[second_record + 8 + 10] = 2;
    put32(data + second_record + 8 + second_body,
          cf1_crc32(data + second_record, 8 + second_body));
    refused(data, full_size, vin);
    data[second_record + 8 + 10] = 9;
    put32(data + second_record + 8 + second_body,
          cf1_crc32(data + second_record, 8 + second_body));

    /* A well-formed terminal record must NOT be promoted via prefix path. */
    uint8_t terminal[20] = {0};
    append(3, terminal, sizeof(terminal));
    refused(data, position, vin);
    allowed(data, full_size);

    /* The distinct full inspector must recompute a coherent terminal. */
    make_capture();
    size_t prefix_size = position;
    memset(terminal, 0, sizeof(terminal));
    terminal[0] = 0; terminal[1] = 1; terminal[2] = 7;
    put32(terminal + 4, 6); put32(terminal + 8, 100);
    terminal[12] = 2; /* COMPLETE frame 00 */
    append(3, terminal, sizeof(terminal));
    assert(cf1_inspect_complete(data, position, vin, &e, err, sizeof(err)) == 0);
    assert(e.capture_integrity_verified && e.execution_completed);
    assert(!e.physical_vehicle_verified && e.terminal_present);
    assert(e.terminal_duration_ms == 100);
    cf1_evidence_free(&e);
    /* Even with an updated CRC, a forged completion flag is rejected. */
    size_t terminal_at = prefix_size;
    data[terminal_at + 8 + 2] ^= 4;
    put32(data + terminal_at + 8 + sizeof(terminal),
          cf1_crc32(data + terminal_at, 8 + sizeof(terminal)));
    refused(data, position, vin);
    assert(cf1_inspect_complete(data, position, vin, &e, err, sizeof(err)) != 0);
    cf1_evidence_free(&e);
    data[terminal_at + 8 + 2] ^= 4;
    put32(data + terminal_at + 8 + sizeof(terminal),
          cf1_crc32(data + terminal_at, 8 + sizeof(terminal)));
    assert(cf1_inspect_complete(data, position - 1, vin, &e, err, sizeof(err)) != 0);
    cf1_evidence_free(&e);
    assert(cf1_inspect_complete(data, prefix_size, vin, &e, err, sizeof(err)) != 0);
    cf1_evidence_free(&e);

    /* No valid profile can be invented from an incomplete first record. */
    refused(data, just_plan - 1, vin);
    refused(data, 0, vin);
}

static void historical_checks(){
    using cd::json::Value;
    make_capture();
    const auto prefix=position;
    uint8_t terminal[20]={};
    terminal[1]=1;terminal[2]=7;
    put32(terminal+4,6);put32(terminal+8,100);terminal[12]=2;
    append(3,terminal,sizeof(terminal));
    const std::string digest(64,'a'),report_digest(64,'b');
    const auto bytes=std::span<const uint8_t>(data,position);
    const auto decoded=cd::cfhistory::decode(bytes);
    assert(decoded.at("capture_integrity_verified").boolean());
    assert(decoded.at("execution_completed").boolean());
    assert(decoded.at("result").at("all_frames_stable").boolean());
    const auto& step=decoded.at("result").at("steps").array()[3];
    assert(step.at("evidence").at("measurement").at("number").finite_number()==1024);
    const auto checked=cd::cfhistory::verify(bytes,decoded,digest,report_digest,std::string(vin));
    assert(checked.verified&&checked.completed&&!checked.proof.at("credential_independently_verified").boolean());
    auto denied=[&](const Value& host){
        bool bad=false;try{(void)cd::cfhistory::verify(bytes,host,digest,report_digest,std::string(vin));}
        catch(const std::invalid_argument&){bad=true;}assert(bad);
    };
    // Historical Python verifier contract: reject altered metadata and
    // derived values even when the binary itself is intact.
    auto fields=decoded.object();
    fields["capture_sha256"]=Value{std::string(64,'A')};
    const auto bound=cd::cfhistory::verify(bytes,Value{fields},digest,report_digest,std::string(vin));
    assert(bound.verified&&bound.proof.at("host_digest_matched").boolean());
    assert(bound.proof.at("report_sha256").string()==report_digest);
    assert(bound.proof.at("expected_vin_independently_supplied").boolean());
    for(const auto* claim:{"physical_vehicle_verified","hardware_provenance_verified","evidence_authenticated","permits_programming"}){
        fields=decoded.object();fields[claim]=Value{true};denied(Value{fields});
    }
    fields=decoded.object();fields["device_credential_authenticated"]=Value{true};denied(Value{fields});
    fields=decoded.object();fields["cancelled"]=Value{true};denied(Value{fields});
    fields=decoded.object();fields["unexpected_field"]=Value{false};denied(Value{fields});
    fields=decoded.object();fields.erase("profile");denied(Value{fields});
    fields=decoded.object();fields["execution_completed"]=Value{false};denied(Value{fields});
    fields=decoded.object();fields["summary"]=Value{};denied(Value{fields});
    fields=decoded.object();fields["result"]=Value{};denied(Value{fields});
    fields=decoded.object();
    auto summary=fields.at("summary").object();
    summary["all_frames_stable"]=Value{false};fields["summary"]=Value{summary};denied(Value{fields});
    fields=decoded.object();
    auto profile=fields.at("profile").object();
    auto plan=profile.at("plan").object();
    plan["frames"]=Value{Value::Array{Value{cd::json::Integer{"1"}}}};
    profile["plan"]=Value{plan};fields["profile"]=Value{profile};denied(Value{fields});
    fields=decoded.object();
    auto result=fields.at("result").object();
    auto steps=result.at("steps").array();
    auto initial=steps.front().object();
    initial["response_hex"]=Value{std::string("490201")};
    steps.front()=Value{initial};result["steps"]=Value{steps};
    fields["result"]=Value{result};denied(Value{fields});
    bool wrong_vin=false;
    try{(void)cd::cfhistory::verify(bytes,decoded,digest,report_digest,std::string("1G1FA1E30D7654321"));}
    catch(const std::invalid_argument&){wrong_vin=true;}
    assert(wrong_vin);
    fields=decoded.object();fields["capture_sha256"]=Value{std::string(64,'c')};denied(Value{fields});
    fields=decoded.object();fields["source"]=Value{std::string("LIVE_USB_CU2")};
    fields["device_credential_authenticated"]=Value{true};fields["client_proof_sent"]=Value{true};fields["cancelled"]=Value{false};
    auto live=cd::cfhistory::verify(bytes,Value{fields},digest,report_digest,std::string(vin));
    assert(live.verified&&live.proof.at("declared_live_credential_authenticated").boolean());
    assert(!live.proof.at("credential_independently_verified").boolean());
    fields["client_proof_sent"]=Value{false};denied(Value{fields});
    const auto partial=cd::cfhistory::decode(bytes.first(prefix));
    assert(!partial.at("capture_integrity_verified").boolean()&&partial.at("result").null());
    assert(partial.at("observations_received").unsigned_integer()==6);
    const auto partial_check=cd::cfhistory::verify(bytes.first(prefix),partial,digest,report_digest,std::string(vin));
    assert(!partial_check.verified&&!partial_check.completed);
    // Corrupt the terminal, then recompute CRC. The independently replayed
    // final state must reject the fabricated completion, not merely its CRC.
    data[prefix+8+2]^=4;
    put32(data+prefix+8+sizeof(terminal),cf1_crc32(data+prefix,8+sizeof(terminal)));
    assert(!cd::cfhistory::decode(bytes).at("capture_integrity_verified").boolean());
    data[prefix+8+2]^=4;
    put32(data+prefix+8+sizeof(terminal),cf1_crc32(data+prefix,8+sizeof(terminal)));

    // A changed freeze frame remains an authentic wire capture, but the
    // application recipe is incomplete even when the final VIN matches.
    make_capture(true);
    uint8_t changed_terminal[20]{};
    changed_terminal[1]=1;changed_terminal[2]=3;
    put32(changed_terminal+4,6);put32(changed_terminal+8,100);changed_terminal[12]=4;
    append(3,changed_terminal,sizeof(changed_terminal));
    const auto changed_bytes=std::span<const uint8_t>(data,position);
    const auto changed=cd::cfhistory::decode(changed_bytes);
    assert(changed.at("capture_integrity_verified").boolean());
    assert(!changed.at("execution_completed").boolean());
    assert(changed.at("summary").at("completed").boolean());
    assert(!changed.at("result").at("completed").boolean());
    assert(changed.at("result").at("stop_reason").string()=="FREEZE_FRAME_INCOMPLETE");
    auto verify_changed=[&](const Value& report){
        const auto verified=cd::cfhistory::verify(changed_bytes,report,digest,report_digest,std::string(vin));
        assert(verified.verified&&!verified.completed&&!verified.proof.at("execution_completed").boolean());
    };
    verify_changed(changed);
    auto latest=changed.object();latest["execution_completed"]=Value{false};
    verify_changed(Value{latest});
    auto strict_summary=changed.at("summary").object();
    strict_summary["completed"]=Value{false};strict_summary["identity_rechecked"]=Value{false};
    strict_summary["stop_reason"]=Value{std::string("FREEZE_FRAME_INCOMPLETE")};
    latest["summary"]=Value{strict_summary};verify_changed(Value{latest});
    auto historic=changed.object();auto historic_result=changed.at("result").object();
    historic_result["completed"]=Value{true};historic_result["identity_rechecked"]=Value{true};
    historic_result["stop_reason"]=Value{};historic["result"]=Value{historic_result};
    historic["execution_completed"]=Value{true};verify_changed(Value{historic});
    latest["execution_completed"]=Value{true};
    bool false_completion_denied=false;
    try{verify_changed(Value{latest});}catch(const std::invalid_argument&){false_completion_denied=true;}
    assert(false_completion_denied);
}

// Reuse the canonical synthetic capture for the shipped CLI regression.
static void historical_multiframe_and_scope_checks(){
    using cd::cfhistory::decode;
    prepare_plan(true);
    const uint8_t vq[]{9,2};uint8_t identity[20]{0x49,2,1};
    memcpy(identity+3,vin,17);
    append_observation(1,1,vq,2,identity,sizeof(identity));
    const uint8_t support0[]{2,0,0},support0_reply[]{0x42,0,0,0x40,0x18,0,0};
    const uint8_t trigger0[]{2,2,0},absent[]{0x42,2,0,0,0};
    append_observation(1,1,support0,3,support0_reply,sizeof(support0_reply));
    append_observation(1,1,trigger0,3,absent,sizeof(absent));
    const uint8_t support1[]{2,0,1},support1_reply[]{0x42,0,1,0x40,0x18,0,0};
    const uint8_t trigger1[]{2,2,1},trigger_reply[]{0x42,2,1,0x03,0x01};
    const uint8_t rpm[]{2,12,1},rpm_reply[]{0x42,12,1,0x1f,0x40};
    const uint8_t speed[]{2,13,1},speed_reply[]{0x42,13,1,80};
    append_observation(1,1,support1,3,support1_reply,sizeof(support1_reply));
    append_observation(1,1,trigger1,3,trigger_reply,sizeof(trigger_reply));
    append_observation(1,1,rpm,3,rpm_reply,sizeof(rpm_reply));
    append_observation(1,1,speed,3,speed_reply,sizeof(speed_reply));
    append_observation(1,1,trigger1,3,trigger_reply,sizeof(trigger_reply));
    append_observation(1,1,vq,2,identity,sizeof(identity));
    uint8_t terminal[20]{};terminal[1]=2;terminal[2]=7;terminal[12]=1;terminal[13]=2;
    put32(terminal+4,9);put32(terminal+8,108);
    append(3,terminal,sizeof(terminal));
    const auto full=std::span<const uint8_t>(data,position);
    const auto report=decode(full);
    assert(report.at("capture_integrity_verified").boolean());
    const auto& frames=report.at("result").at("frames").array();
    assert(frames.size()==2&&frames[0].at("status").string()=="ABSENT"&&frames[1].at("status").string()=="COMPLETE");
    assert(frames[0].at("measurement_steps").array().empty()&&frames[1].at("measurement_steps").array().size()==2);
    assert(report.at("summary").at("all_frames_stable").boolean());
    // Tampered padding must not be accepted even with corrected CRC.
    for(const std::size_t offset:{std::size_t{8+33},std::size_t{8+42}}){
        data[offset]=17;
        put32(data+8+CF1_PLAN_SIZE,cf1_crc32(data,8+CF1_PLAN_SIZE));
        assert(!decode(full).at("capture_integrity_verified").boolean());
        data[offset]=0;
        put32(data+8+CF1_PLAN_SIZE,cf1_crc32(data,8+CF1_PLAN_SIZE));
    }
    assert(decode(full).at("capture_integrity_verified").boolean());
    // Initial mismatch is a valid sealed failure, not a valid vehicle match.
    prepare_plan();
    identity[19]='2';
    append_observation(1,1,vq,2,identity,sizeof(identity));
    memset(terminal,0,sizeof(terminal));terminal[0]=5;
    put32(terminal+4,1);put32(terminal+8,12);
    append(3,terminal,sizeof(terminal));
    const auto mismatch=decode({data,position});
    assert(mismatch.at("capture_integrity_verified").boolean());
    assert(mismatch.at("observations_received").unsigned_integer()==1);
    assert(mismatch.at("summary").at("stop_reason").string()=="VIN_MISMATCH");
    assert(!mismatch.at("result").at("completed").boolean());
    assert(mismatch.at("result").at("frames").array().empty());
}
static void historical_live_checks(){
    using namespace cd::cfhistory;
    make_capture();
    const auto prefix=position;
    uint8_t terminal[20]{};
    terminal[1]=1;terminal[2]=7;terminal[12]=2;
    put32(terminal+4,6);put32(terminal+8,100);
    append(3,terminal,sizeof(terminal));
    const auto full=std::span<const uint8_t>(data,position);
    cf1_plan approved{};
    approved.tx=0x7e0;approved.rx=0x7e8;approved.budget_ms=60000;
    memcpy(approved.vin,vin,sizeof(vin));approved.frame_count=1;approved.frames[0]=0;
    approved.pid_count=1;approved.pids[0]=12;
    const std::string capture_digest(64,'a'),report_digest(64,'b');
    const LiveMetadata host{true,true,true,false,120,capture_digest,"original.cf",""};
    const auto good=live_report(full,approved,host);
    assert(good.at("capture_integrity_verified").boolean());
    assert(good.at("execution_completed").boolean());
    assert(good.at("source").string()=="LIVE_USB_CU2");
    assert(good.at("device_credential_authenticated").boolean()&&good.at("client_proof_sent").boolean());
    assert(good.at("raw_capture_name").string()=="original.cf");
    assert(good.at("host_elapsed_ms").unsigned_integer()==120);
    assert(good.at("capture_sha256").string()==capture_digest);
    assert(good.at("result").at("all_frames_stable").boolean());
    for(const auto key:{"hardware_provenance_verified","evidence_authenticated","physical_vehicle_verified","permits_programming"})
        assert(!good.at(key).boolean());
    const auto verified=verify(full,good,capture_digest,report_digest,std::string(vin));
    assert(verified.verified&&verified.completed&&!verified.proof.at("credential_independently_verified").boolean());
    for(unsigned variant=0;variant<9;++variant){
        auto metadata=host;
        auto selected=approved;
        auto bytes=full;
        switch(variant){
            case 0:metadata.transport_completed=false;metadata.error="Local close failed";break;
            case 1:metadata.cancelled=true;break;
            case 2:metadata.client_proof_sent=false;metadata.device_credential_authenticated=false;break;
            case 3:metadata.capture_digest.clear();break;
            case 4:selected.budget_ms+=1000;break;
            case 5:bytes=full.first(prefix);break;
            case 6:bytes=full.first(0);break;
            case 7:metadata.error="Local serial error";break;
            case 8:selected.pids[0]=13;break;
        }
        const auto report=live_report(bytes,selected,metadata);
        assert(!report.at("capture_integrity_verified").boolean());
        assert(!report.at("execution_completed").boolean());
        assert(!report.at("error").null());
        assert(!report.at("physical_vehicle_verified").boolean()&&!report.at("evidence_authenticated").boolean());
        if(variant==4||variant==8)assert(report.at("result").null()&&report.at("summary").null());
        if(variant==0||variant==1||variant==2||variant==7){
            const auto checked=verify(bytes,report,capture_digest,report_digest,std::string(vin));
            assert(!checked.verified&&!checked.completed);
        }
    }
    auto invalid=host;invalid.device_credential_authenticated=false;
    bool rejected=false;
    try{(void)live_report(full,approved,invalid);}catch(const std::invalid_argument&){rejected=true;}
    assert(rejected);
}
static void historical_prefix_checks(){
    using cd::json::Value;
    const std::string capture_digest(64,'a'),report_digest(64,'b');
    make_capture();
    const auto unsealed=position;
    uint8_t terminal[20]{};
    terminal[1]=1;terminal[2]=7;terminal[12]=2;
    put32(terminal+4,6);put32(terminal+8,100);
    append(3,terminal,sizeof(terminal));
    const auto full=std::span<const uint8_t>(data,position);
    const auto plan_end=static_cast<std::size_t>(CF1_PLAN_SIZE+12);
    // Test every possible truncation after the plan, including all partial
    // headers, payloads, CRCs and the final record. No torn row is evidence.
    for(std::size_t cut=plan_end;cut<full.size();++cut){
        const auto raw=full.first(cut);
        cf1_evidence e{};char failure[256]{};
        assert(cf1_inspect_prefix(raw.data(),raw.size(),vin,&e,failure,sizeof(failure))==0);
        const auto report=cd::cfhistory::decode_prefix(raw,vin,capture_digest);
        assert(report.at("schema").string()=="camarodiag-j1979-native-freeze-prefix-v1");
        assert(report.at("prefix_integrity_verified").boolean());
        for(auto key:{"capture_integrity_verified","execution_completed","terminal_present","physical_vehicle_verified",
            "hardware_provenance_verified","evidence_authenticated","permits_programming","unobserved_request_transmitted"})
            assert(!report.at(key).boolean());
        assert(report.at("diagnostic_verdict").null());
        assert(report.at("complete_records").unsigned_integer()==e.record_count);
        assert(report.at("complete_observations").unsigned_integer()==e.observation_count);
        assert(report.at("last_complete_offset").unsigned_integer()==e.last_complete_offset);
        assert(report.at("discarded_tail_bytes").unsigned_integer()==e.discarded_tail_bytes);
        assert(report.at("recorded_observation_duration_ms").unsigned_integer()==e.total_duration_ms);
        assert(report.at("independently_replayed_steps").array().size()==e.observation_count);
        assert(report.at("replay_terminated_by_missing_observation").boolean()==e.has_next_request);
        assert(report.at("interruption").string()==e.interruption);
        for(const auto& frame:report.at("observed_frame_progress").array())
            assert(!frame.at("status_finalized").boolean());
        if(cut==plan_end){
            assert(report.at("last_observed_request_hex").null());
            assert(report.at("next_unobserved_request_hex").string()=="0902");
            assert(report.at("observed_frame_progress").array().empty());
        }
        if(cut==unsealed){
            assert(report.at("observed_final_vin_in_prefix").string()==vin);
            assert(report.at("next_unobserved_request_hex").null());
            assert(report.at("last_observed_request_hex").string()=="0902");
            const auto& f=report.at("observed_frame_progress").array().front();
            assert(f.at("provisional_status").string()=="COMPLETE");
            assert(f.at("trigger_dtc_in_prefix").string()=="P1234");
            assert(f.at("trigger_stable_in_prefix").boolean());
            assert(f.at("measurement_observation_count").unsigned_integer()==1);
        }
        const auto proof=cd::cfhistory::verify_prefix(raw,report,vin,capture_digest,report_digest);
        assert(proof.at("consistent").boolean()&&!proof.at("execution_completed").boolean());
        assert(proof.at("capture_sha256").string()==capture_digest);
        assert(proof.at("report_sha256").string()==report_digest);
        cf1_evidence_free(&e);
    }
    const auto raw=full.first(unsealed);
    const auto report=cd::cfhistory::decode_prefix(raw,vin,capture_digest);
    auto denies=[&](auto operation){
        bool failed=false;try{operation();}catch(const std::invalid_argument&){failed=true;}assert(failed);
    };
    denies([&]{(void)cd::cfhistory::decode_prefix(full,vin);});
    denies([&]{(void)cd::cfhistory::decode_prefix(raw,"1G1FA1E30D7654321");});
    denies([&]{(void)cd::cfhistory::decode_prefix(raw.first(plan_end-1),vin);});
    denies([&]{(void)cd::cfhistory::verify_prefix(raw.first(unsealed-1),report,vin,capture_digest,report_digest);});
    for(auto key:{"execution_completed","physical_vehicle_verified","permits_programming","unobserved_request_transmitted"}){
        auto forged=report.object();forged[key]=Value{true};
        denies([&]{(void)cd::cfhistory::verify_prefix(raw,Value{forged},vin,capture_digest,report_digest);});
    }
    auto forged=report.object();forged["capture_sha256"]=Value{std::string(64,'c')};
    denies([&]{(void)cd::cfhistory::verify_prefix(raw,Value{forged},vin,capture_digest,report_digest);});
    forged=report.object();forged["independently_replayed_steps"]=Value{Value::Array{}};
    denies([&]{(void)cd::cfhistory::verify_prefix(raw,Value{forged},vin,capture_digest,report_digest);});
    // A corrupted complete observation cannot be dismissed as a torn tail.
    data[plan_end+8+4]^=1;
    denies([&]{(void)cd::cfhistory::decode_prefix(raw,vin);});
    data[plan_end+8+4]^=1;
}
static int write_cli_fixture(const char* capture_path,const char* report_path){
    make_capture();
    uint8_t terminal[20]={};
    terminal[1]=1;terminal[2]=7;
    put32(terminal+4,6);put32(terminal+8,100);terminal[12]=2;
    append(3,terminal,sizeof(terminal));
    const auto decoded=cd::cfhistory::decode(std::span<const uint8_t>(data,position));
    if(!decoded.at("capture_integrity_verified").boolean()){
        cf1_evidence evidence{};char why[256]{};
        cf1_inspect_complete(data,position,vin,&evidence,why,sizeof(why));
        cf1_evidence_free(&evidence);
        std::fprintf(stderr,"CF/1 fixture replay: %s\n",why);
        return 2;
    }
    const auto json=cd::json::serialize(decoded)+"\n";
    auto write=[](const char* path,const void* bytes,size_t length){
        FILE* file=fopen(path,"wbx");
        if(!file)return false;
        const bool ok=fwrite(bytes,1,length,file)==length;
        const bool closed=fclose(file)==0;
        return ok&&closed;
    };
    return write(capture_path,data,position)&&write(report_path,json.data(),json.size())?0:2;
}

static void make_multi_catalogue_capture(bool incomplete,bool unvisited){
    prepare_plan(true);
    const uint8_t vq[]{9,2};uint8_t identity[20]{0x49,2,1};
    memcpy(identity+3,vin,17);
    if(unvisited)identity[19]='2';
    append_observation(1,1,vq,2,identity,sizeof(identity));
    uint8_t terminal[20]{};
    if(unvisited){
        terminal[0]=5;put32(terminal+4,1);put32(terminal+8,12);
        append(3,terminal,sizeof(terminal));return;
    }
    unsigned count=2;
    for(uint8_t frame:{uint8_t(0),uint8_t(1)}){
        const uint8_t sq[]{2,0,frame},support[]{0x42,0,frame,0x40,0x18,0,
            static_cast<uint8_t>(incomplete&&frame==0?1:0)};
        const uint8_t tq[]{2,2,frame},trigger[]{0x42,2,frame,0x12,0x34};
        const uint8_t rq[]{2,12,frame},rpm[]{0x42,12,frame,0x1f,0x40};
        const uint8_t kq[]{2,13,frame},speed[]{0x42,13,frame,100};
        append_observation(1,1,sq,3,support,sizeof(support));
        append_observation(1,1,tq,3,trigger,sizeof(trigger));
        if(incomplete&&frame==0){
            const uint8_t next[]{2,32,frame};
            append_observation(2,1,next,3,nullptr,0);++count;
        }
        append_observation(1,1,rq,3,rpm,sizeof(rpm));
        append_observation(1,1,kq,3,speed,sizeof(speed));
        append_observation(1,1,tq,3,trigger,sizeof(trigger));
        count+=5;
    }
    append_observation(1,1,vq,2,identity,sizeof(identity));
    terminal[1]=2;terminal[2]=incomplete?3:7;terminal[12]=incomplete?3:2;terminal[13]=2;
    put32(terminal+4,count);put32(terminal+8,count*12);
    append(3,terminal,sizeof(terminal));
}
static int write_catalogue_fixture(std::string_view variant,const char* path){
    const bool multi=variant=="multi"||variant=="incomplete"||variant=="unvisited";
    if(!multi&&variant!="success"&&variant!="changed-trigger"&&variant!="wrong-final")return 2;
    if(multi)make_multi_catalogue_capture(variant=="incomplete",variant=="unvisited");
    else{
    const bool changed=variant=="changed-trigger",wrong=variant=="wrong-final";
    make_capture(changed,wrong);
    uint8_t terminal[20]{};
    terminal[0]=wrong?7:0;terminal[1]=1;terminal[2]=wrong?0:changed?3:7;
    put32(terminal+4,6);put32(terminal+8,100);terminal[12]=changed?4:2;
    append(3,terminal,sizeof(terminal));
    }
    const auto decoded=cd::cfhistory::decode(std::span<const uint8_t>(data,position));
    if(!decoded.at("capture_integrity_verified").boolean()){
        cf1_evidence evidence{};char why[256]{};
        cf1_inspect_complete(data,position,vin,&evidence,why,sizeof(why));
        cf1_evidence_free(&evidence);
        std::fprintf(stderr,"CF/1 fixture replay: %s\n",why);
        return 2;
    }
    FILE* file=fopen(path,"wbx");
    if(!file)return 2;
    const bool ok=fwrite(data,1,position,file)==position;
    const bool closed=fclose(file)==0;
    return ok&&closed?0:2;
}
// Current Android/Windows application reports are not CF/1 wire terminals.
// Their explicit failure reasons must remain replayable without adding any
// fictional request after an unresolved NRC or a bad response.
static void current_interruption_checks(){
    using cd::json::Value;
    using cd::network::history::replay_historical_freeze;
    make_capture();
    uint8_t terminal[20]{};
    terminal[1]=1;terminal[2]=7;terminal[12]=2;
    put32(terminal+4,6);put32(terminal+8,100);
    append(3,terminal,sizeof(terminal));
    const auto decoded=cd::cfhistory::decode(std::span<const uint8_t>(data,position));
    assert(decoded.at("capture_integrity_verified").boolean());
    const auto& original=decoded.at("result");
    const auto text=[](std::string_view s){return Value{std::string(s)};};
    const auto number=[](unsigned n){return Value{cd::json::Integer{std::to_string(n)}};};
    const auto empty=Value{Value::Array{}};
    const auto denied=[&](const Value& report){
        bool failed=false;
        try{(void)replay_historical_freeze(report,std::string(vin));}
        catch(const std::invalid_argument&){failed=true;}
        assert(failed);
    };
    for(unsigned variant=0;variant<3;++variant){
        auto result=original.object();
        auto steps=original.at("steps").array();
        const bool clock=variant==2;
        steps.resize(clock?1:2);
        auto step=steps.back().object();
        step["response_hex"]=clock?Value{}:text(variant==0?"7F0278":"420100000000");
        step["transport_outcome"]=text(clock?"CLOCK_REGRESSED":"RECEIVED");
        step["status"]=text(variant==1?"FAILED":"NOT_TESTED");
        step["detail"]=text(clock?"CLOCK_REGRESSED":variant==0?
            "PENDING_WITHOUT_FINAL_RESPONSE":"WRONG_SERVICE_PID_OR_FRAME");
        step["evidence"]=Value{};
        if(clock)step["transmission_attempted"]=Value{false};
        steps.back()=Value{step};
        result["steps"]=Value{steps};
        result["completed"]=Value{false};
        result["identity_rechecked"]=Value{false};
        result["all_frames_stable"]=Value{false};
        result["final_vin"]=Value{};
        result["stop_reason"]=text(clock?"CLOCK_REGRESSED":variant==0?
            "PENDING_WITHOUT_FINAL_RESPONSE":"INVALID_APPLICATION_RESPONSE");
        result["duration_ms"]=number(clock?12:24);
        if(clock){
            result["initial_vin"]=Value{};
            result["frames"]=empty;
            result["unvisited_frames"]=Value{Value::Array{number(0)}};
        }else{
            auto frame=original.at("frames").array().front().object();
            frame["status"]=text("UNAVAILABLE");
            frame["trigger_dtc"]=Value{};frame["final_trigger_dtc"]=Value{};
            frame["trigger_stable"]=Value{false};frame["inventory_complete"]=Value{false};
            frame["detail"]=text("PID00_UNVERIFIED");
            for(const auto key:{"verified_pages","advertised_pids","read_pids",
                "unadvertised_selected_pids","not_read_selected_pids","measurement_steps"})frame[key]=empty;
            result["frames"]=Value{Value::Array{Value{frame}}};
        }
        const auto verified=replay_historical_freeze(Value{result},std::string(vin));
        assert(!verified.completed&&!verified.all_frames_stable);
        assert(verified.replayed.at("stop_reason").string()==result.at("stop_reason").string());
        auto forged=result;forged["completed"]=Value{true};denied(Value{forged});
        forged=result;
        auto extra=steps;extra.push_back(original.at("steps").array().back());
        forged["steps"]=Value{extra};forged["duration_ms"]=number(100);
        denied(Value{forged});
        auto false_detail=step;false_detail["detail"]=text("NRC_22");
        steps.back()=Value{false_detail};
        forged=result;forged["steps"]=Value{steps};denied(Value{forged});
    }
}
static void historical_socket_checks(){
    using namespace cd::network::history;
    const FreezeHostMetadata host{"vcan0","synthetic-native-test","2026-11-30T12:00:00Z","2026-11-30T12:00:01Z",""};
    for(bool changed:{false,true})for(bool wrong:{false,true}){
        make_capture(changed,wrong);
        const auto prefix=position;
        uint8_t terminal[20]{};
        terminal[0]=wrong?7:0;terminal[1]=1;terminal[2]=wrong?0:changed?3:7;
        put32(terminal+4,6);put32(terminal+8,100);terminal[12]=changed?4:2;
        append(3,terminal,sizeof(terminal));
        const auto bytes=std::span<const uint8_t>(data,position);
        const auto report=historical_socket_freeze(bytes,{0x7e0,0x7e8},vin,host);
        const auto check=inspect_historical_can_freeze(report,std::string(vin));
        assert(check.execution_completed==(!wrong&&!changed));
        assert(check.all_frames_stable==(!changed&&!wrong));
        assert(report.at("result").at("steps").array().size()==6);
        assert(report.at("started_at_utc").string()==host.started_at_utc);
        assert(!report.at("result").at("physical_vehicle_verified").boolean());
        if(changed&&!wrong){
            using cd::json::Value;
            // Accept an exact historical loop-completion report without
            // treating it as successful in a current inspection.
            auto old=report.object();
            auto result=old.at("result").object();
            result["completed"]=Value{true};result["identity_rechecked"]=Value{true};
            result["stop_reason"]=Value{};old["result"]=Value{result};
            old["execution_completed"]=Value{true};
            const auto checked_old=inspect_historical_can_freeze(Value{old},std::string(vin));
            assert(checked_old.result.completed&&!checked_old.execution_completed&&!checked_old.all_frames_stable);
            auto forged=report.object();forged["execution_completed"]=Value{true};
            bool refused=false;
            try{(void)inspect_historical_can_freeze(Value{forged},std::string(vin));}
            catch(const std::invalid_argument&){refused=true;}
            assert(refused);
        }
        for(const auto problem:{"TRANSPORT_ERROR","CANCELLED"}){
            auto metadata=host;metadata.transport_problem=problem;
            const auto incomplete=historical_socket_freeze_prefix(bytes.first(prefix),{0x7e0,0x7e8},vin,metadata);
            const auto inspection=inspect_historical_can_freeze(incomplete,std::string(vin));
            assert(!inspection.execution_completed&&!inspection.all_frames_stable);
            assert(inspection.result.completed==!wrong);
            assert(incomplete.at("transport_problem").string()==problem);
            const auto& original_steps=report.at("result").at("steps");
            assert(cd::json::serialize(incomplete.at("result").at("steps"))==cd::json::serialize(original_steps));
            assert(incomplete.at("result").at("duration_ms").unsigned_integer()==72);
            for(unsigned invalid=0;invalid<6;++invalid){
                bool denied=false;
                try{
                    const auto input=invalid==0?bytes:invalid==1?bytes.first(prefix-1):
                        invalid==2?bytes.first(prefix+1):bytes.first(prefix);
                    (void)historical_socket_freeze_prefix(input,
                        invalid==3?cd::network::Pair{0x7e1,0x7e9}:cd::network::Pair{0x7e0,0x7e8},
                        invalid==4?"1G1FA1E30D7654321":vin,invalid==5?host:metadata);
                }catch(const std::invalid_argument&){denied=true;}
                assert(denied);
            }
        }
        for(unsigned variant=0;variant<3;++variant){
            bool rejected=false;
            try{
                (void)historical_socket_freeze(variant==0?bytes.first(prefix):bytes,
                    variant==1?cd::network::Pair{0x7e1,0x7e9}:cd::network::Pair{0x7e0,0x7e8},
                    variant==2?"1G1FA1E30D7654321":vin,host);
            }catch(const std::invalid_argument&){rejected=true;}
            assert(rejected);
        }
    }
    const cd::legacy::FreezePlan selected{vin,{0},{12},60000};
    for(bool cancelled:{false,true}){
        auto metadata=host;metadata.transport_problem=cancelled?"CANCELLED":"TRANSPORT_ERROR";
        const auto startup=historical_freeze_startup_failure(selected,cancelled);
        const auto report=historical_socket_freeze_report(startup,{0x7e0,0x7e8},metadata);
        assert(!report.at("execution_completed").boolean());
        const auto& row=report.at("result").at("steps").array().front();
        assert(!row.at("transmission_attempted").boolean()&&row.at("response_hex").null());
        assert(report.at("result").at("frames").array().empty());
        assert(report.at("result").at("unvisited_frames").array().size()==1);
    }
}
int main(int argc,char** argv) {
    if(argc==4&&std::string_view(argv[1])=="--write-catalogue-cli-fixture")
        return write_catalogue_fixture(argv[2],argv[3]);
    if(argc==4&&std::string_view(argv[1])=="--write-cli-fixtures")
        return write_cli_fixture(argv[2],argv[3]);
    if(argc!=1)return 2;
    historical_checks();
    current_interruption_checks();
    historical_socket_checks();
    historical_prefix_checks();
    historical_live_checks();
    historical_multiframe_and_scope_checks();
    checks();
    puts("CF/1 native C++ fixture assertions passed (offline simulation only)");
    return 0;
}
