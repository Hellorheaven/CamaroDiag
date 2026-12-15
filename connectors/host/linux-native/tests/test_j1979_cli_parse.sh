#!/bin/sh
# Parser-only integration tests for the shipped Linux native CLI.
# stdin is never a TTY: accepted arguments stop at operator confirmation,
# before any file, adapter, CAN socket or vehicle can be accessed.
set -eu
binary="${1:-./camarodiag-native}"
fixture_writer="${2:-./test-j1979-cj1}"
network_fixture_writer="${3:-./test-j1979-historical-can-network}"
legacy_fixture_writer="${4:-./test-j1979-legacy-scan-history}"
cf1_fixture_writer="${5:-./test-cf1}"
freeze_fixture_writer="${6:-./test-j1979-historical-freeze}"
can_history_fixture_writer="${7:-./test-j1979-can-history}"
legacy_mutation_fixture_writer="${8:-./test-j1979-legacy-mutation-history}"
historical_live_fixture_writer="${9:-./test-j1979-historical-live}"
cl1_catalogue_fixture_writer="${10:-./test-j1979-cl1}"
socket_live_fixture_writer="${11:-./test-j1979-socket-campaign}"
legacy_live_fixture_writer="${12:-./test-j1979-legacy-live}"
legacy_freeze_fixture_writer="${13:-./test-j1979-legacy-freeze}"
cm1_fixture_writer="${14:-./test-j1979-cm1}"
native_legacy_mutation_fixture_writer="${15:-./test-j1979-legacy-mutation}"
journal_fixture_writer="${16:-./test-programming-journal}"

accepted() {
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful command: $*" >&2
        exit 1
    fi
    case "$message" in
        *"interactive local physical operator approval required"*) ;;
        *) echo "CLI rejected an accepted option set: $*; $message" >&2; exit 1 ;;
    esac
}
rejected() {
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful command: $*" >&2
        exit 1
    fi
    case "$message" in
        *"Native J1979: --interface, --tx, --rx, --output"*) ;;
        *) echo "CLI accepted a forbidden option set: $*; $message" >&2; exit 1 ;;
    esac
}

# GDS2 offline provenance uses the SHA-256 of exactly 92 data bytes,
# independently of the manually selected candidate layout or byte order.
# Do not open a CAN socket, J2534 VCI or ECU for this fixture.
gds_zero=$(printf '%0184d' 0)
gds_sha=62b14867e4e79d50673d2f7474335229f54c478f56d2a910235e1953c6d29206
"$binary" --inspect-gds-calibration-history per-slot be "$gds_zero" |
    grep -q "\"payload_sha256\":\"$gds_sha\""
"$binary" --inspect-gds-calibration-history global le "$gds_zero" |
    grep -q "\"payload_sha256\":\"$gds_sha\""
"$binary" --inspect-gds-calibration-history per-slot be "$gds_zero" "$gds_zero" |
    grep -q "\"second_payload_sha256\":\"$gds_sha\""
if "$binary" --inspect-gds-calibration-history auto be "$gds_zero" >/dev/null 2>&1; then
    echo "GDS2 decoder accepted automatic layout without provenance" >&2
    exit 1
fi

# SCR history review has no adapter access and rejects mixed command arguments.
scr_before=4188812143000A270E0014001E0028
scr_after=418800303200000000000C0014001E
"$binary" --audit-j1979-scr-history "$scr_before" "$scr_after" 2 | grep -q '"outcome":"CONSISTENT_SINGLE_ROTATION"'
"$binary" --audit-j1979-scr-history "$scr_before" "$scr_after" 2 | grep -q '"context_verified":false'
"$binary" --audit-j1979-scr-history "$scr_before" "$scr_after" 2 | grep -q '"inducement_transition":"OBSERVED_ACTIVE_TO_INACTIVE"'
"$binary" --audit-j1979-scr-history "$scr_before" "$scr_after" 3 | grep -q '"outcome":"DISTANCE_COUNTER_MISMATCH"'
for distance in -1 +2 2x 2147483648; do
    if "$binary" --audit-j1979-scr-history "$scr_before" "$scr_after" "$distance" >/dev/null 2>&1; then
        exit 1
    fi
done
if "$binary" --audit-j1979-scr-history "$scr_before" "$scr_after" 2 --interface can0 >/dev/null 2>&1; then
    exit 1
fi

# Explicitly selected ECU pair: new discovery and conventional VIN modes
# must both parse without ever sending a frame.
set -- --j1979-can --interface can0 --tx 7E0 --rx 7E8 --output evidence.json --confirm-physical-channel
accepted "$@" --discover-vin
accepted "$@" --vin 1G1FA1RXXR0123456
accepted "$@" --discover-vin --budget 2.125
accepted "$@" --vin 1G1FA1RXXR0123456 --budget 180
accepted "$@" --discover-vin --budget-ms 1
rejected "$@" --discover-vin --budget 0
rejected "$@" --discover-vin --budget 600.001
rejected "$@" --discover-vin --budget 0.0001
rejected "$@" --discover-vin --budget NaN
rejected "$@" --discover-vin --budget 1 --budget-ms 1000
rejected "$@" --discover-vin --budget-ms 1000 --budget 1
rejected "$@"                                     # neither VIN nor discovery
rejected "$@" --discover-vin --discover-vin       # duplicate discovery
rejected "$@" --discover-vin --vin 1G1FA1RXXR0123456
rejected "$@" --vin 1G1FA1RXXR0123456 --discover-vin
accepted "$@" --discover-vin --journal capture.scj
rejected "$@" --discover-vin --journal capture.scj --budget-ms 999
rejected "$@" --discover-vin --journal capture.scj --vin 1G1FA1RXXR0123456
rejected "$@" --vin INVALID
rejected "$@" --discover-vin --tx 7DF              # duplicate TX identity

# Mandatory physical channel confirmation stays required in discovery mode.
rejected --j1979-can --interface can0 --tx 7E0 --rx 7E8 --output evidence.json --discover-vin

# GM identity uses its own explicit read-only scope and never broadens J1979.
"$binary" probe-gmlan-identity --help | grep -q 'probe-gmlan-identity'
accepted probe-gmlan-identity --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output gm.json --confirm-physical-channel
for bad in 7DF 7E1; do
    if message=$("$binary" probe-gmlan-identity --interface can0 --tx "$bad" --rx 7E8 --vin 1G1FA1RXXR0123456 --output gm.json --confirm-physical-channel </dev/null 2>&1); then exit 1; fi
    case "$message" in *"Invalid explicit GMLAN physical scope"*) ;; *) exit 1 ;; esac
done

# Native desktop replacement for the Python single-target reader. Omission
# of the VIN means raw discovery; it does not bypass interactive consent.
"$binary" scan-can --help | grep -q 'Without VIN, output is raw discovery'
set -- scan-can --interface can0 --tx 7E0 --rx 7E8 --output scan.json --confirm-physical-channel
accepted "$@"
accepted "$@" --vin 1G1FA1RXXR0123456 --budget 2.125
accepted "$@" --discover-vin --budget-ms 1000
rejected "$@" --vin 1G1FA1RXXR0123456 --discover-vin
rejected "$@" --journal scan.scj --vin 1G1FA1RXXR0123456
rejected "$@" --pid 0C
rejected "$@" --tx 7DF
rejected "$@" --budget 0
rejected scan-can --interface can0 --tx 7E0 --rx 7E8 --output scan.json

# A nonexistent local interface cannot reach a vehicle. This checks output
# reservation, transport failure, summary and scope replay at the real CLI.
if command -v script >/dev/null 2>&1; then
    (
        workspace=$(mktemp -d)
        trap 'rm -rf "$workspace"' EXIT HUP INT TERM
        case "$binary" in
            /*) native="$binary" ;;
            *) native="$(pwd)/$binary" ;;
        esac
        cd "$workspace"
        iface=cdnoif0000
        test ! -e "/sys/class/net/$iface"
        export native iface
        run_scan() {
            status=0
            printf 'yes\n' | script -q -e -c "$1" /dev/null > terminal.txt || status=$?
            test "$status" -eq 2
            tr -d '\r' < terminal.txt > terminal-unix.txt
        }
        printf 'KEEP\n' > existing.json
        run_scan '"$native" scan-can --interface "$iface" --tx 7E0 --rx 7E8 --output existing.json --confirm-physical-channel'
        grep -q 'output already exists or is not safe' terminal-unix.txt
        grep -qx KEEP existing.json
        ! grep -q 'ISO-TP unavailable' terminal-unix.txt
        ln -s existing.json symlink.json
        run_scan '"$native" scan-can --interface "$iface" --tx 7E0 --rx 7E8 --output symlink.json --confirm-physical-channel'
        grep -q 'output already exists or is not safe' terminal-unix.txt
        test -L symlink.json
        grep -qx KEEP existing.json

        run_scan '"$native" scan-can --interface "$iface" --tx 7E0 --rx 7E8 --output raw.json --historical-output historical-projections.json --confirm-physical-channel'
        grep -q '"schema":"camarodiag-j1979-native-historical-projections-v1"' historical-projections.json
        grep -q '"historical_recipe_executed":false' historical-projections.json
        grep -q '"native_identity_rechecked":false' historical-projections.json
        grep -q '"steps":\[\]' historical-projections.json
        grep -q 'ISO-TP unavailable' terminal-unix.txt
        grep -qx '{"completed":false,"steps":0,"stop_reason":"TRANSPORT_UNAVAILABLE"}' terminal-unix.txt
        grep -q '"interface":"cdnoif0000"' raw.json
        grep -q '"declared_vin":null' raw.json
        grep -q '"vin_match":"NOT_REQUESTED"' raw.json
        test "$(stat -c '%a' raw.json)" = 600
        "$native" --inspect-j1979-native-can-discovery 7E0 7E8 raw.json raw-proof.json
        grep -q '"verification_scope":"UNVERIFIED_EMPTY_STARTUP_OUTCOME"' raw-proof.json
        grep -q '"independent_plan_replay":false' raw-proof.json
        "$native" verify-scan-can --tx 7E0 --rx 7E8 --report raw.json --output named-raw-proof.json
        cmp raw-proof.json named-raw-proof.json
        if "$native" verify-scan-can --report raw.json --output wrong-format.json; then exit 1; fi
        test ! -e wrong-format.json

        run_scan '"$native" scan-can --interface "$iface" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --budget 3.5 --output pinned.json --confirm-physical-channel'
        grep -qx '{"completed":false,"steps":0,"stop_reason":"TRANSPORT_UNAVAILABLE"}' terminal-unix.txt
        grep -q '"declared_vin":"1G1FA1RXXR0123456"' pinned.json
        grep -q '"vin_match":"UNVERIFIED"' pinned.json
        "$native" --inspect-j1979-native-can-plan 7E0 7E8 1G1FA1RXXR0123456 pinned.json pinned-proof.json
        grep -q '"verification_scope":"UNVERIFIED_EMPTY_STARTUP_OUTCOME"' pinned-proof.json
        "$native" verify-scan-can --report pinned.json --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output named-pinned-proof.json
        cmp pinned-proof.json named-pinned-proof.json
        if "$native" verify-scan-can --report pinned.json --tx 7E0 --rx 7E8 --output no-vin-proof.json; then exit 1; fi
        test ! -e no-vin-proof.json
        sed 's/"completed":false/"completed":true/' pinned.json > forged.json
        if "$native" --inspect-j1979-native-can-plan 7E0 7E8 1G1FA1RXXR0123456 forged.json forged-proof.json; then exit 1; fi
        test ! -e forged-proof.json
    )
else
    echo "Single-target startup test skipped: script(1) unavailable" >&2
fi
echo "Native single-target CAN scan CLI checks passed"
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    # Legacy Python CLI report from failure to open SocketCAN. No traffic.
    cat > "$workspace/old.json" <<'EOF'
{"schema":"camarodiag-functional-j1979-can-v1","protocol":"SAE-J1979","transport":"LINUX_SOCKETCAN_ISOTP","interface":"can0","tx_can_id":"7E0","rx_can_id":"7E8","physical_channel_confirmed_by_operator":true,"physical_vehicle_verified":false,"declared_vin":null,"observed_vin":null,"vin_match":"NOT_REQUESTED","completed":false,"cancelled":false,"stop_reason":"OSError","transport_error":"OSError","steps":[]}
EOF
    "$binary" --inspect-j1979-historical-can-plan socketcan - "$workspace/old.json" "$workspace/old-proof.json"
    "$binary" verify-scan-can --report "$workspace/old.json" --output "$workspace/named.json"
    cmp "$workspace/old-proof.json" "$workspace/named.json"
    if "$binary" verify-scan-can --report "$workspace/old.json" --tx 7E0 --output "$workspace/partial.json"; then exit 1; fi
    test ! -e "$workspace/partial.json"
    if "$binary" verify-scan-can --report "$workspace/old.json" --tx 7E0 --rx 7E8 --output "$workspace/wrong.json"; then exit 1; fi
    test ! -e "$workspace/wrong.json"
    if "$binary" verify-scan-can --report "$workspace/old.json" --vin - --output "$workspace/placeholder.json"; then exit 1; fi
    test ! -e "$workspace/placeholder.json"
    if "$binary" verify-scan-can --report "$workspace/old.json" --output "$workspace/named.json"; then exit 1; fi
    cmp "$workspace/old-proof.json" "$workspace/named.json"
)
echo "Named verification of native and historical CAN scans passed"

# Migration from the historical Python J1979 legacy CLI: accept its
# seconds-based budget and dedicated-adapter consent spelling. Discovery is
# an explicit PID00 read; never silently select the first responsive ECU.
legacy_cli_accepted() {
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful legacy invocation: $*" >&2; exit 1
    fi
    case "$message" in
        *"Local interactive consent required"*) ;;
        *) echo "Legacy CLI rejected valid arguments: $*; $message" >&2; exit 1 ;;
    esac
}
legacy_cli_rejected() {
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected accepted legacy invocation: $*" >&2; exit 1
    fi
    case "$message" in
        *"Legacy requires port, protocol"*) ;;
        *) echo "Legacy CLI returned unexpected rejection: $*; $message" >&2; exit 1 ;;
    esac
}
for protocol in 1 2 3 4 5; do
    set -- --j1979-legacy --port /dev/ttyUSB0 --protocol "$protocol" --output untouched.json --confirm-dedicated-adapter
    legacy_cli_accepted "$@"
    legacy_cli_accepted "$@" --budget 2.125
    legacy_cli_rejected "$@" --vin 1G1FA1RXXR0123456
    legacy_cli_rejected "$@" --capture no-anonymous-lsr.lsr
    legacy_cli_accepted "$@" --source discover
    legacy_cli_accepted "$@" --source DiScOvEr
    legacy_cli_accepted "$@" --source DISCOVER
    legacy_cli_accepted "$@" --source discover --budget 600
    # Python selected-source without --vin is read-only; the native CLI
    # must expose it without creating a VIN-bound LSR/1 capture.
    legacy_cli_accepted "$@" --source 10
    legacy_cli_accepted "$@" --source 10 --budget 2.125
    legacy_cli_rejected "$@" --source 10 --capture cannot-archive-without-vin.lsr
    legacy_cli_accepted "$@" --source 10 --vin 1G1FA1RXXR0123456 --budget 2.125
    legacy_cli_accepted "$@" --source 10 --vin 1G1FA1RXXR0123456 --budget-ms 180000
    legacy_cli_accepted "$@" --source 10 --vin 1G1FA1RXXR0123456 --baud 230400
    legacy_cli_rejected "$@" --source 10 --vin 1G1FA1RXXR0123456 --baud 10400
    legacy_cli_rejected "$@" --source 10 --vin 1G1FA1RXXR0123456 --baud 0
    legacy_cli_rejected "$@" --source discover --vin 1G1FA1RXXR0123456
    legacy_cli_rejected "$@" --source discover --source 10
    legacy_cli_accepted "$@" --source 10 --budget 3
    legacy_cli_rejected "$@" --source 10 --vin INVALID
    legacy_cli_rejected "$@" --source 10 --vin 1G1FA1RXXR0123456 --budget 600.001
    legacy_cli_rejected "$@" --source 10 --vin 1G1FA1RXXR0123456 --budget 0
    legacy_cli_rejected "$@" --source 10 --vin 1G1FA1RXXR0123456 --budget 1 --budget-ms 1000
done
legacy_cli_accepted --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --output responders.json --confirm-physical-channel --budget 600
legacy_cli_accepted --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --output responders.json --source discover --confirm-dedicated-adapter
legacy_cli_accepted --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --output responders.json --source DISCOVER --confirm-dedicated-adapter
legacy_cli_rejected --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --output responders.json --source 10 --confirm-dedicated-adapter
legacy_cli_rejected --j1979-legacy-discover --port /dev/ttyUSB0 --protocol 2 --output responders.json --confirm-dedicated-adapter --confirm-physical-channel
echo "Native legacy Python CLI option compatibility checks passed"

# No relaxation for live Mode 01, which still requires a VIN and PIDs.
set -- --j1979-live --interface can0 --tx 7E0 --rx 7E8 --output live.json --confirm-physical-channel --pid 0C
accepted "$@" --vin 1G1FA1RXXR0123456
rejected "$@" --discover-vin
rejected "$@"                                     # no reference VIN
rejected --j1979-live --interface can0 --tx 7E0 --rx 7E8 --output live.json --confirm-physical-channel --vin 1G1FA1RXXR0123456

# Compatibility commands route to the same native engines and never open
# hardware during parser testing. The automatic sidecars are reserved only
# after the existing interactive operator confirmation.
set -- record-live --interface can0 --tx 7E0 --rx 7E8 --output compat-live.json --confirm-physical-channel --vin 1G1FA1RXXR0123456
accepted "$@" --pid 0C --csv compat-live.csv
accepted "$@" --pid 0C --selected-inventory-only
rejected "$@" --pid 0C --selected-inventory-only --selected-inventory-only
accepted --j1979-live --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output selected-native.json --pid 0C --selected-inventory-only --confirm-physical-channel
rejected --j1979-can --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output selected-native.json --selected-inventory-only --confirm-physical-channel
accepted "$@" --pid 0c --interval 0.125 --budget 3.5 --cycles 2 --quiet
accepted "$@" --pid 0C --journal compat-live.scj --projection-output compat-values.json
accepted "$@" --pid FF --raw-only
accepted "$@" --pid FF --raw-only --csv compat-raw.csv
rejected "$@" --pid FF
rejected "$@" --pid C
rejected "$@" --pid 0x0C
rejected "$@" --pid 00
rejected "$@" --pid 20
rejected "$@" --pid 0C --pid 0c
rejected "$@" --pid 0C --cycles 0
rejected "$@" --pid 0C --cycles 1001
rejected "$@" --pid 0C --interval 0.099
rejected "$@" --pid 0C --interval 0.1251
rejected "$@" --pid 0C --interval 0.1 --interval-ms 100
rejected "$@" --pid 0C --budget 0.999
rejected "$@" --pid 0C --budget 600.001
rejected "$@" --pid 0C --budget 1 --budget-ms 1000
rejected "$@" --pid 0C --csv compat-live.json
rejected "$@" --pid 0C --raw-only --projection-output compat-values.json
rejected record-live --interface can0 --tx 0x7E0 --rx 7E8 --output compat-live.json --confirm-physical-channel --vin 1G1FA1RXXR0123456 --pid 0C
rejected record-live --interface can0 --tx 7E0 --rx 7E8 --output compat-live.json --vin 1G1FA1RXXR0123456 --pid 0C
compat_sidecar_rejected(){
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful sidecar alias: $*" >&2; exit 1
    fi
    case "$message" in
        *"generated journal or projection destination aliases export"*) ;;
        *) echo "Unexpected sidecar diagnostic: $message" >&2; exit 1 ;;
    esac
}
compat_sidecar_rejected "$@" --pid 0C --csv compat-live.json.scj
compat_sidecar_rejected "$@" --pid 0C --csv compat-live.json.values.json
compat_sidecar_rejected "$@" --pid 0C --journal compat-live.json.values.json
compat_sidecar_rejected "$@" --pid 0C --csv compat-live.json.native.json
compat_sidecar_rejected "$@" --pid 0C --journal compat-live.json.native.json
accepted "$@" --pid 0C --historical-output compat-archive.json
rejected "$@" --pid 0C --historical-output compat-live.json
rejected "$@" --pid 0C --historical-output compat-archive.json --historical-output second.json
accepted --j1979-live --interface can0 --tx 7E0 --rx 7E8 --output native-live.json --confirm-physical-channel --vin 1G1FA1RXXR0123456 --pid 0C --journal native.scj --historical-output native-archive.json
rejected --j1979-live --interface can0 --tx 7E0 --rx 7E8 --output native-live.json --confirm-physical-channel --vin 1G1FA1RXXR0123456 --pid 0C --historical-output native-archive.json

legacy_live_accepted(){
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful legacy live command: $*" >&2; exit 1
    fi
    case "$message" in
        *"Interactive confirmation required"*) ;;
        *) echo "Legacy live parser refused valid options: $message" >&2; exit 1 ;;
    esac
}
legacy_live_rejected(){
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful legacy live command: $*" >&2; exit 1
    fi
    case "$message" in
        *"Explicit selected legacy ECU, VIN, PIDs, capture and report required"*|*"Legacy capture, journal and export destinations must differ"*) ;;
        *) echo "Legacy live parser accepted invalid options: $message" >&2; exit 1 ;;
    esac
}
for protocol in 1 2 3 4 5; do
    set -- record-legacy-live --port /dev/ttyUSB0 --protocol "$protocol" --source 10 --vin 1G1FA1RXXR0123456 --output compat-legacy.json --confirm-dedicated-adapter --confirm-functional-scope
    legacy_live_accepted "$@" --pid 0C --csv compat-legacy.csv
    legacy_live_accepted "$@" --pid 0C --selected-inventory-only
    legacy_live_rejected "$@" --pid 0C --selected-inventory-only --selected-inventory-only
    legacy_live_accepted "$@" --pid 67 --interval 0.125 --budget 3.5 --quiet
    legacy_live_accepted "$@" --pid FF --raw-only
    legacy_live_rejected "$@" --pid FF
    legacy_live_rejected "$@" --pid 7F
    legacy_live_rejected "$@" --pid 0C --pid 0C
    legacy_live_rejected "$@" --pid C
    legacy_live_rejected "$@" --pid 0C --baud 12345
    legacy_live_rejected "$@" --pid 0C --budget 0.999
    legacy_live_rejected "$@" --pid 0C --interval 0.1 --interval-ms 100
    legacy_live_rejected "$@" --pid 0C --confirm-functional-scope
    legacy_live_rejected "$@" --pid 0C --confirm-physical-channel
    legacy_live_rejected "$@" --pid 0C --csv compat-legacy.json.llr
    legacy_live_rejected "$@" --pid 0C --csv compat-legacy.json.llr.lj
    legacy_live_rejected "$@" --pid 0C --csv compat-legacy.json.native.json
    legacy_live_rejected "$@" --pid 0C --historical-output compat-legacy.json
    legacy_live_rejected "$@" --pid 0C --historical-output compat-legacy.json.llr
    legacy_live_accepted "$@" --pid 0C --historical-output compat-archive.json
    legacy_live_rejected "$@" --pid 0C --capture compat-legacy.json
done
legacy_live_rejected record-legacy-live --port /dev/ttyUSB0 --protocol 2 --source 10 --vin 1G1FA1RXXR0123456 --output compat-legacy.json --pid 0C --confirm-dedicated-adapter
legacy_live_rejected record-legacy-live --port /dev/ttyUSB0 --protocol 2 --source 10 --vin 1G1FA1RXXR0123456 --output compat-legacy.json --pid 0C --confirm-functional-scope
legacy_live_accepted --j1979-legacy-live --port /dev/ttyUSB0 --protocol 2 --source 10 --vin 1G1FA1RXXR0123456 --output native-legacy.json --capture native-legacy.llr --pid 0C --confirm-physical-channel

echo "J1979 CLI VIN discovery option checks passed (no ECU access)"

# Network aliases use the same validated parser as the native options.
network_accepted() {
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful network command: $*" >&2; exit 1
    fi
    case "$message" in
        *"Interactive local consent required"*) ;;
        *) echo "Network parser refused valid options: $*; $message" >&2; exit 1 ;;
    esac
}
network_rejected() {
    if message=$("$binary" "$@" </dev/null 2>&1); then
        echo "Unexpected successful network command: $*" >&2; exit 1
    fi
    case "$message" in
        *"Explicit CAN interface, addressing, scope, output and selected responders required"*) ;;
        *) echo "Network parser accepted invalid options: $*; $message" >&2; exit 1 ;;
    esac
}
set -- --j1979-can-network --interface can0 --output network.json --confirm-functional-pid00 --discover-vin
network_accepted "$@" --addressing 11bit --source 7E8 --source 7E9 --discovery-timeout 1.5 --budget 180
network_accepted "$@" --addressing 29bit --source 18DAF110
network_accepted "$@" --extended --rx 18DAF110
network_rejected "$@" --addressing 11bit --extended --source 7E8
network_rejected "$@" --extended --addressing 29bit --source 18DAF110
network_rejected "$@" --addressing 29bit --source 7E8
network_rejected "$@" --source 7E8 --rx 7E8
network_rejected "$@" --source 7E8 --discovery-timeout 1.5 --window-ms 1500
network_rejected "$@" --source 7E8 --budget 180 --budget-ms 180000
network_rejected "$@" --source 7E8 --budget 1 --discovery-timeout 1.5
network_rejected "$@" --source 7E8 --confirm-functional-scope
network_accepted "$@" --source 7E8 --journal-directory journals
network_rejected "$@" --source 7E8 --journal-directory journals --vin 1G1FA1RXXR0123456
network_accepted --j1979-can-discover --interface can0 --addressing 11bit --discovery-timeout 1.5 --output responders.json --confirm-functional-pid00
network_rejected --j1979-can-discover --interface can0 --source 7E8 --output responders.json --confirm-functional-pid00
network_rejected --j1979-can-discover --interface can0 --addressing 29bit --discovery-timeout 30.001 --output responders.json --confirm-functional-pid00
echo "J1979 network CLI compatibility checks passed (no ECU access)"

# Shared Windows/Linux network command vocabulary; interface selection remains
# platform-specific. All checks execute before interactive physical consent.
set -- --j1979-network --interface can0 --addressing 11bit --output shared-network.json --confirm-functional-pid00
network_accepted "$@" --discover-only --discovery-ms 1500 --budget-seconds 180
network_accepted "$@" --source 7E8 --vin 1G1FA1RXXR0123456 --confirm-physical-channels
network_accepted "$@" --source 7E8 --discover-vin --confirm-physical-channels
network_accepted "$@" --source 7E8 --discover-vin --confirm-physical-channels --journal-directory journals
network_rejected "$@" --source 7E8 --discover-vin
network_rejected "$@" --source 7E8 --confirm-physical-channels
network_rejected "$@" --discover-only --source 7E8
network_rejected "$@" --discover-only --confirm-physical-channels
network_rejected "$@" --discover-only --discover-only
network_rejected "$@" --discover-only --vin 1G1FA1RXXR0123456
network_rejected "$@" --discover-only --journal-directory journals
network_rejected "$@" --discover-only --discovery-ms 1500 --window-ms 1500
network_rejected "$@" --discover-only --budget-seconds 1 --discovery-ms 1500
network_rejected "$@" --source 7E8 --discover-vin --confirm-physical-channels --confirm-physical-channels
echo "Shared J1979 network CLI vocabulary checks passed (no ECU access)"

# Port the historical Python exclusive-output regression. A deliberately
# absent interface plus a pre-existing destination prevent vehicle access
# even if the CLI regresses. script(1) supplies the required local TTY.
if command -v script >/dev/null 2>&1; then
    (
        sandbox=$(mktemp -d)
        trap 'rm -rf "$sandbox"' EXIT HUP INT TERM
        case "$binary" in
            /*) native="$binary" ;;
            *) native="$(pwd)/$binary" ;;
        esac
        cd "$sandbox"
        printf 'existing evidence\n' > reserved.json
        cp reserved.json original.json
        absent=cdnoif0000
        test ! -e "/sys/class/net/$absent"
        # Quote the executable through an exported shell variable, not
        # through string interpolation in the child command.
        export native absent
        if message=$(printf 'yes\n' | script -q -e -c '"$native" --j1979-network --interface "$absent" --addressing 11bit --discover-only --confirm-functional-pid00 --output reserved.json' /dev/null 2>&1); then
            echo "Existing network output unexpectedly accepted" >&2; exit 1
        fi
        case "$message" in
            *"Network evidence destination unavailable"*) ;;
            *) echo "Network reservation did not fail before transport: $message" >&2; exit 1 ;;
        esac
        cmp original.json reserved.json
        ln -s original.json linked.json
        if message=$(printf 'yes\n' | script -q -e -c '"$native" --j1979-network --interface "$absent" --addressing 11bit --discover-only --confirm-functional-pid00 --output linked.json' /dev/null 2>&1); then
            echo "Network output symlink unexpectedly accepted" >&2; exit 1
        fi
        case "$message" in
            *"Network evidence destination unavailable"*) ;;
            *) echo "Network symlink reservation did not fail before transport: $message" >&2; exit 1 ;;
        esac
        cmp original.json reserved.json
        test -L linked.json
    )
else
    echo "Network TTY reservation test skipped: script(1) unavailable" >&2
fi

# Port of Python test_cli_new_file_and_declared_labels. The original C++
# fixture generator supplies the same bytes to unit and CLI tests.
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT HUP INT TERM
"$fixture_writer" --write-cli-fixture "$tmp/source.cj"
set -- --input "$tmp/source.cj" --vehicle "Camaro 2012" --ecu ECM --connector bench
summary=$("$binary" --j1979-capture "$@" --vin " 1g1fc3dd0c9000001 " --output "$tmp/report.json")
case "$summary" in
    *'"capture_integrity_verified":true'*'"steps":9'*'"error":null'*) ;;
    *) echo "Unexpected CJ/1 stdout summary: $summary" >&2; exit 1 ;;
esac
grep -q '"declared_vehicle":"Camaro 2012"' "$tmp/report.json"
grep -q '"vin_match":"MATCH"' "$tmp/report.json"
grep -q '"hardware_provenance_verified":false' "$tmp/report.json"
cp "$tmp/report.json" "$tmp/original.json"
if "$binary" --j1979-capture "$@" --output "$tmp/report.json" >/dev/null 2>&1; then
    echo "Existing CJ/1 report overwritten" >&2; exit 1
fi
cmp "$tmp/original.json" "$tmp/report.json"
"$binary" verify-j1979-capture --capture "$tmp/source.cj" --report "$tmp/report.json" --vin 1G1FC3DD0C9000001 --output "$tmp/proof.json"
grep -q '"verified":true' "$tmp/proof.json"
# The verifier must preserve original bytes, refuse an existing destination,
# and retain negative consistency evidence rather than promote it to success.
cp "$tmp/proof.json" "$tmp/original-proof.json"
if "$binary" verify-j1979-capture --capture "$tmp/source.cj" --report "$tmp/report.json" --output "$tmp/proof.json" >/dev/null 2>&1; then exit 1; fi
cmp "$tmp/proof.json" "$tmp/original-proof.json"
if "$binary" verify-j1979-capture --capture "$tmp/source.cj" --report "$tmp/report.json" --output "$tmp/source.cj" >/dev/null 2>&1; then exit 1; fi
if "$binary" verify-j1979-capture --capture "$tmp/source.cj" --report "$tmp/report.json" --output "$tmp/report.json" >/dev/null 2>&1; then exit 1; fi
cmp "$tmp/report.json" "$tmp/original.json"
if "$binary" verify-j1979-capture --capture "$tmp/source.cj" --report "$tmp/report.json" --vin 1G1FA1RXXR0123456 --output "$tmp/refused-proof.json" >/dev/null 2>&1; then exit 1; fi
grep -q '"verified":false' "$tmp/refused-proof.json"
grep -q '"vin_match":"MISMATCH"' "$tmp/refused-proof.json"
for malformed in '{"schema":1,"schema":2}' '{"value":NaN}' '[]'; do
    printf '%s\n' "$malformed" > "$tmp/malformed.json"
    if "$binary" verify-j1979-capture --capture "$tmp/source.cj" --report "$tmp/malformed.json" --output "$tmp/malformed-proof.json" >/dev/null 2>&1; then exit 1; fi
    test ! -e "$tmp/malformed-proof.json"
done
"$binary" export-j1979-capture "$@" --output "$tmp/no-vin.json" >/dev/null
grep -q '"vin_match":"NOT_REQUESTED"' "$tmp/no-vin.json"
if "$binary" --j1979-capture "$@" --vin INVALID --output "$tmp/invalid.json" >/dev/null 2>&1; then exit 1; fi
test ! -e "$tmp/invalid.json"
if "$binary" --j1979-capture "$@" --vin 1G1FA1RXXR0123456 --output "$tmp/mismatch.json" >/dev/null 2>&1; then exit 1; fi
grep -q '"vin_match":"MISMATCH"' "$tmp/mismatch.json"
if "$binary" --j1979-capture "$@" --output "$tmp/source.cj" >/dev/null 2>&1; then exit 1; fi
"$fixture_writer" --write-cli-fixture "$tmp/original.cj"
cmp "$tmp/source.cj" "$tmp/original.cj"
echo "Native CJ/1 historical capture CLI regression checks passed"

# Port of Python offline verify-network entry point: use one historical
# synthetic report, without invoking a network interface or Python.
"$network_fixture_writer" --write-cli-fixture "$tmp/old-network.json"
"$binary" verify-network --report "$tmp/old-network.json" --vin 1G1FF3D36C9104199 --output "$tmp/network-proof.json"
grep -q '"consistent":true' "$tmp/network-proof.json"
grep -q '"completed":true' "$tmp/network-proof.json"
grep -q '"physical_vehicle_verified":false' "$tmp/network-proof.json"
grep -q '"source_sha256":"[0-9a-f]\{64\}"' "$tmp/network-proof.json"
cp "$tmp/network-proof.json" "$tmp/old-proof.json"
if "$binary" verify-network --report "$tmp/old-network.json" --vin 1G1FF3D36C9104199 --output "$tmp/network-proof.json"; then
    echo "Existing network proof overwritten" >&2; exit 1
fi
cmp "$tmp/network-proof.json" "$tmp/old-proof.json"
"$binary" verify-network --report "$tmp/old-network.json" --output "$tmp/optional-vin-proof.json"
if "$binary" verify-network --report "$tmp/old-network.json" --vin 1G1FA1RXXR0123456 --output "$tmp/wrong-vin.json"; then
    echo "Wrong independent network VIN accepted" >&2; exit 1
fi
test ! -e "$tmp/wrong-vin.json"
sed 's/"number":60/"number":0/' "$tmp/old-network.json" > "$tmp/modified-network.json"
if "$binary" verify-network --report "$tmp/modified-network.json" --output "$tmp/modified-proof.json"; then
    echo "Modified network measurements accepted" >&2; exit 1
fi
test ! -e "$tmp/modified-proof.json"
cp "$tmp/old-network.json" "$tmp/unchanged-network.json"
if "$binary" verify-network --report "$tmp/old-network.json" --output "$tmp/old-network.json"; then
    echo "Network report overwritten with proof" >&2; exit 1
fi
cmp "$tmp/old-network.json" "$tmp/unchanged-network.json"
echo "Native historical network CLI regression checks passed"

# Historical legacy discovery and selected-source comparison, from one
# shared synthetic fixture pair. These commands never open a transport.
"$legacy_fixture_writer" --write-cli-fixtures "$tmp/legacy-discovery.json" "$tmp/legacy-scan.json"
"$binary" verify-legacy-discovery --report "$tmp/legacy-discovery.json" --output "$tmp/legacy-discovery-proof.json" > "$tmp/legacy-discovery-stdout.json"
cmp "$tmp/legacy-discovery-proof.json" "$tmp/legacy-discovery-stdout.json"
grep -q '"eligible_sources":\["10"\]' "$tmp/legacy-discovery-proof.json"
"$binary" compare-legacy-discovery-scan --discovery "$tmp/legacy-discovery.json" --scan "$tmp/legacy-scan.json" --output "$tmp/legacy-binding.json" > "$tmp/legacy-binding-stdout.json"
cmp "$tmp/legacy-binding.json" "$tmp/legacy-binding-stdout.json"
grep -q '"bitmap_unchanged":true' "$tmp/legacy-binding.json"
grep -q '"current_authorization_verified":false' "$tmp/legacy-binding.json"
cp "$tmp/legacy-discovery.json" "$tmp/legacy-original.json"
if "$binary" verify-legacy-discovery --report "$tmp/legacy-discovery.json" --output "$tmp/legacy-discovery.json" >/dev/null 2>&1; then exit 1; fi
cmp "$tmp/legacy-original.json" "$tmp/legacy-discovery.json"
if "$binary" compare-legacy-discovery-scan --discovery "$tmp/legacy-discovery.json" --scan "$tmp/legacy-scan.json" --output "$tmp/legacy-binding.json" >/dev/null 2>&1; then exit 1; fi
cmp "$tmp/legacy-binding.json" "$tmp/legacy-binding-stdout.json"
ln "$tmp/legacy-discovery.json" "$tmp/legacy-alias.json"
if "$binary" compare-legacy-discovery-scan --discovery "$tmp/legacy-discovery.json" --scan "$tmp/legacy-alias.json" --output "$tmp/legacy-invalid-proof.json" >/dev/null 2>&1; then exit 1; fi
test ! -e "$tmp/legacy-invalid-proof.json"
echo "Native historical legacy discovery CLI regression checks passed"

# Historical CF/1 Python verifier CLI parity, using the existing C++ fixture.
"$cf1_fixture_writer" --write-cli-fixtures "$tmp/source.cf" "$tmp/cf1-host.json"
cp "$tmp/source.cf" "$tmp/cf1-source-original.cf"
cp "$tmp/cf1-host.json" "$tmp/cf1-host-original.json"
"$binary" verify-native-freeze --capture "$tmp/source.cf" --report "$tmp/cf1-host.json" --vin 2G1FA1E30D7654321 --output "$tmp/cf1-proof.json" > "$tmp/cf1-stdout.json"
cmp "$tmp/cf1-proof.json" "$tmp/cf1-stdout.json"
grep -q '"verified":true' "$tmp/cf1-proof.json"
grep -q '"credential_independently_verified":false' "$tmp/cf1-proof.json"
grep -q '"physical_vehicle_verified":false' "$tmp/cf1-proof.json"
grep -q '"capture_sha256":"[0-9a-f]\{64\}"' "$tmp/cf1-proof.json"
grep -q '"report_sha256":"[0-9a-f]\{64\}"' "$tmp/cf1-proof.json"

# A refused proof must not overwrite originals or any prior proof.
cf1_reject() {
    if "$binary" verify-native-freeze "$@" > "$tmp/cf1-refused-stdout" 2>/dev/null; then
        echo "Unexpected successful CF/1 verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/cf1-refused-stdout"
}
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-host.json" --output "$tmp/cf1-proof.json"
cmp "$tmp/cf1-proof.json" "$tmp/cf1-stdout.json"
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-host.json" --output "$tmp/source.cf"
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-host.json" --output "$tmp/cf1-host.json"
ln "$tmp/source.cf" "$tmp/cf1-alias.cf"
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-alias.cf" --output "$tmp/cf1-alias-proof.json"
test ! -e "$tmp/cf1-alias-proof.json"
ln -s "$tmp/cf1-host.json" "$tmp/cf1-output-link.json"
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-host.json" --output "$tmp/cf1-output-link.json"
test -L "$tmp/cf1-output-link.json"
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-host.json" --vin 1G1FA1E30D7654321 --output "$tmp/cf1-wrong-vin.json"
test ! -e "$tmp/cf1-wrong-vin.json"
sed 's/"physical_vehicle_verified":false/"physical_vehicle_verified":true/g' "$tmp/cf1-host.json" > "$tmp/cf1-forged.json"
cf1_reject --capture "$tmp/source.cf" --report "$tmp/cf1-forged.json" --output "$tmp/cf1-forged-proof.json"
test ! -e "$tmp/cf1-forged-proof.json"
cmp "$tmp/source.cf" "$tmp/cf1-source-original.cf"
cmp "$tmp/cf1-host.json" "$tmp/cf1-host-original.json"
echo "Native historical CF/1 verifier CLI regression checks passed"

# Native historical Mode 02 selected-source legacy verifier. Never open an ECU.
"$freeze_fixture_writer" --write-cli-fixture "$tmp/legacy-freeze.json"
cp "$tmp/legacy-freeze.json" "$tmp/legacy-freeze-original.json"
"$binary" verify-legacy-freeze --report "$tmp/legacy-freeze.json" --vin 1G1FA1RXXR0123456 --output "$tmp/legacy-freeze-proof.json" > "$tmp/legacy-freeze-stdout.json"
cmp "$tmp/legacy-freeze-proof.json" "$tmp/legacy-freeze-stdout.json"
grep -q '"all_frames_stable":true' "$tmp/legacy-freeze-proof.json"
grep -q '"physically_addressed":false' "$tmp/legacy-freeze-proof.json"
grep -q '"source_sha256":"[0-9a-f]\{64\}"' "$tmp/legacy-freeze-proof.json"
# An interrupted but internally consistent report is retained with status 2.
sed 's/"transport_problem":null/"transport_problem":"CANCELLED"/;s/"execution_completed":true/"execution_completed":false/' "$tmp/legacy-freeze.json" > "$tmp/legacy-freeze-interrupted.json"
rc=0
"$binary" verify-legacy-freeze --report "$tmp/legacy-freeze-interrupted.json" --output "$tmp/legacy-freeze-interrupted-proof.json" > "$tmp/legacy-freeze-interrupted-stdout.json" || rc=$?
test "$rc" -eq 2
cmp "$tmp/legacy-freeze-interrupted-proof.json" "$tmp/legacy-freeze-interrupted-stdout.json"
grep -q '"all_frames_stable":false' "$tmp/legacy-freeze-interrupted-proof.json"
# A falsified input, incorrect VIN or occupied output must not publish a proof.
legacy_freeze_reject(){
    if "$binary" verify-legacy-freeze "$@" > "$tmp/legacy-freeze-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful legacy Mode 02 verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/legacy-freeze-rejected-stdout"
}
legacy_freeze_reject --report "$tmp/legacy-freeze.json" --output "$tmp/legacy-freeze-proof.json"
cmp "$tmp/legacy-freeze-proof.json" "$tmp/legacy-freeze-stdout.json"
legacy_freeze_reject --report "$tmp/legacy-freeze.json" --output "$tmp/legacy-freeze.json"
legacy_freeze_reject --report "$tmp/legacy-freeze.json" --vin 2G1FA1E30D7654321 --output "$tmp/legacy-freeze-wrong-vin.json"
test ! -e "$tmp/legacy-freeze-wrong-vin.json"
sed 's/"physically_addressed":false/"physically_addressed":true/' "$tmp/legacy-freeze.json" > "$tmp/legacy-freeze-forged.json"
legacy_freeze_reject --report "$tmp/legacy-freeze-forged.json" --output "$tmp/legacy-freeze-forged-proof.json"
test ! -e "$tmp/legacy-freeze-forged-proof.json"
ln -s "$tmp/legacy-freeze.json" "$tmp/legacy-freeze-link.json"
legacy_freeze_reject --report "$tmp/legacy-freeze.json" --output "$tmp/legacy-freeze-link.json"
test -L "$tmp/legacy-freeze-link.json"
cmp "$tmp/legacy-freeze.json" "$tmp/legacy-freeze-original.json"
echo "Native historical legacy freeze CLI regression checks passed"

# Historical CAN maintenance evidence, entirely offline.
"$can_history_fixture_writer" --write-cli-fixtures "$tmp/can-maintenance.json" "$tmp/can-baseline.json"
cp "$tmp/can-maintenance.json" "$tmp/can-maintenance-original.json"
cp "$tmp/can-baseline.json" "$tmp/can-baseline-original.json"
"$binary" verify-can-mutation --report "$tmp/can-maintenance.json" --baseline "$tmp/can-baseline.json" --vin 1G1FA1RXXR0123456 --output "$tmp/can-maintenance-proof.json" > "$tmp/can-maintenance-stdout.json"
cmp "$tmp/can-maintenance-proof.json" "$tmp/can-maintenance-stdout.json"
grep -q '"baseline_consistent":true' "$tmp/can-maintenance-proof.json"
grep -q '"permits_automatic_retry":false' "$tmp/can-maintenance-proof.json"
grep -q '"durable_before_tx_verified":false' "$tmp/can-maintenance-proof.json"
grep -q '"report_sha256":"[0-9a-f]\{64\}"' "$tmp/can-maintenance-proof.json"
grep -q '"baseline_sha256":"[0-9a-f]\{64\}"' "$tmp/can-maintenance-proof.json"
rc=0
"$binary" verify-can-mutation --report "$tmp/can-maintenance.json" --output "$tmp/can-maintenance-missing-proof.json" > "$tmp/can-maintenance-missing-stdout.json" || rc=$?
test "$rc" -eq 7
cmp "$tmp/can-maintenance-missing-proof.json" "$tmp/can-maintenance-missing-stdout.json"
grep -q '"baseline_required_missing":true' "$tmp/can-maintenance-missing-proof.json"
can_maintenance_reject(){
    if "$binary" verify-can-mutation "$@" > "$tmp/can-maintenance-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful historical CAN maintenance verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/can-maintenance-rejected-stdout"
}
can_maintenance_reject --report "$tmp/can-maintenance.json" --baseline "$tmp/can-baseline.json" --output "$tmp/can-baseline.json"
can_maintenance_reject --report "$tmp/can-maintenance.json" --baseline "$tmp/can-baseline.json" --output "$tmp/can-maintenance.json"
can_maintenance_reject --report "$tmp/can-maintenance.json" --baseline "$tmp/can-baseline.json" --output "$tmp/can-maintenance-proof.json"
cmp "$tmp/can-maintenance-proof.json" "$tmp/can-maintenance-stdout.json"
can_maintenance_reject --report "$tmp/can-maintenance.json" --baseline "$tmp/can-baseline.json" --vin 2G1FA1E30D7654321 --output "$tmp/can-maintenance-wrong-vin.json"
test ! -e "$tmp/can-maintenance-wrong-vin.json"
: > "$tmp/can-empty-baseline.json"
can_maintenance_reject --report "$tmp/can-maintenance.json" --baseline "$tmp/can-empty-baseline.json" --output "$tmp/can-empty-baseline-proof.json"
test ! -e "$tmp/can-empty-baseline-proof.json"
ln "$tmp/can-maintenance.json" "$tmp/can-maintenance-alias.json"
can_maintenance_reject --report "$tmp/can-maintenance.json" --baseline "$tmp/can-maintenance-alias.json" --output "$tmp/can-maintenance-alias-proof.json"
test ! -e "$tmp/can-maintenance-alias-proof.json"
cmp "$tmp/can-maintenance.json" "$tmp/can-maintenance-original.json"
cmp "$tmp/can-baseline.json" "$tmp/can-baseline-original.json"
echo "Native historical CAN maintenance CLI regression checks passed"

# Historical legacy Mode 04/08 evidence: only files, never a transport.
"$legacy_mutation_fixture_writer" --write-cli-fixtures "$tmp/legacy-maintenance.json" "$tmp/legacy-maintenance-baseline.json"
cp "$tmp/legacy-maintenance.json" "$tmp/legacy-maintenance-original.json"
cp "$tmp/legacy-maintenance-baseline.json" "$tmp/legacy-maintenance-baseline-original.json"
"$binary" verify-legacy-mutation --report "$tmp/legacy-maintenance.json" --baseline "$tmp/legacy-maintenance-baseline.json" --vin 1G1FA1RXXR0123456 --output "$tmp/legacy-maintenance-proof.json" > "$tmp/legacy-maintenance-stdout.json"
cmp "$tmp/legacy-maintenance-proof.json" "$tmp/legacy-maintenance-stdout.json"
grep -q '"baseline_consistent":true' "$tmp/legacy-maintenance-proof.json"
grep -q '"complete_acknowledgment":true' "$tmp/legacy-maintenance-proof.json"
grep -q '"durable_before_tx_verified":false' "$tmp/legacy-maintenance-proof.json"
grep -q '"permits_automatic_retry":false' "$tmp/legacy-maintenance-proof.json"
grep -q '"report_sha256":"[0-9a-f]\{64\}"' "$tmp/legacy-maintenance-proof.json"
grep -q '"baseline_sha256":"[0-9a-f]\{64\}"' "$tmp/legacy-maintenance-proof.json"
rc=0
"$binary" verify-legacy-mutation --report "$tmp/legacy-maintenance.json" --output "$tmp/legacy-maintenance-missing-proof.json" > "$tmp/legacy-maintenance-missing-stdout.json" || rc=$?
test "$rc" -eq 7
cmp "$tmp/legacy-maintenance-missing-proof.json" "$tmp/legacy-maintenance-missing-stdout.json"
grep -q '"baseline_required_missing":true' "$tmp/legacy-maintenance-missing-proof.json"
legacy_maintenance_reject(){
    if "$binary" verify-legacy-mutation "$@" > "$tmp/legacy-maintenance-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful historical legacy maintenance verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/legacy-maintenance-rejected-stdout"
}
legacy_maintenance_reject --report "$tmp/legacy-maintenance.json" --baseline "$tmp/legacy-maintenance-baseline.json" --output "$tmp/legacy-maintenance.json"
legacy_maintenance_reject --report "$tmp/legacy-maintenance.json" --baseline "$tmp/legacy-maintenance-baseline.json" --output "$tmp/legacy-maintenance-baseline.json"
legacy_maintenance_reject --report "$tmp/legacy-maintenance.json" --baseline "$tmp/legacy-maintenance-baseline.json" --output "$tmp/legacy-maintenance-proof.json"
cmp "$tmp/legacy-maintenance-proof.json" "$tmp/legacy-maintenance-stdout.json"
legacy_maintenance_reject --report "$tmp/legacy-maintenance.json" --baseline "$tmp/legacy-maintenance-baseline.json" --vin 2G1FA1E30D7654321 --output "$tmp/legacy-maintenance-wrong-vin.json"
test ! -e "$tmp/legacy-maintenance-wrong-vin.json"
ln -s "$tmp/legacy-maintenance-baseline.json" "$tmp/legacy-maintenance-link.json"
legacy_maintenance_reject --report "$tmp/legacy-maintenance.json" --baseline "$tmp/legacy-maintenance-baseline.json" --output "$tmp/legacy-maintenance-link.json"
test -L "$tmp/legacy-maintenance-link.json"
cmp "$tmp/legacy-maintenance.json" "$tmp/legacy-maintenance-original.json"
cmp "$tmp/legacy-maintenance-baseline.json" "$tmp/legacy-maintenance-baseline-original.json"
echo "Native historical legacy maintenance CLI regression checks passed"

# Reuse the historical freeze fixture writer for a 29-bit Android CAN report.
"$freeze_fixture_writer" --write-can-cli-fixture "$tmp/can-freeze-history.json"
cp "$tmp/can-freeze-history.json" "$tmp/can-freeze-history-original.json"
"$binary" verify-freeze --report "$tmp/can-freeze-history.json" --vin 1G1FA1RXXR0123456 --output "$tmp/can-freeze-history-proof.json" > "$tmp/can-freeze-history-stdout.json"
cmp "$tmp/can-freeze-history-proof.json" "$tmp/can-freeze-history-stdout.json"
grep -q '"all_frames_stable":true' "$tmp/can-freeze-history-proof.json"
grep -q '"adapter_transcript_replayed":true' "$tmp/can-freeze-history-proof.json"
grep -q '"rx_can_id":"18DAF110"' "$tmp/can-freeze-history-proof.json"
grep -q '"source_sha256":"[0-9a-f]\{64\}"' "$tmp/can-freeze-history-proof.json"
sed 's/"transport_problem":null/"transport_problem":"TRANSPORT_ERROR"/;s/"execution_completed":true/"execution_completed":false/' "$tmp/can-freeze-history.json" > "$tmp/can-freeze-history-interrupted.json"
rc=0
"$binary" verify-freeze --report "$tmp/can-freeze-history-interrupted.json" --output "$tmp/can-freeze-history-interrupted-proof.json" > "$tmp/can-freeze-history-interrupted-stdout.json" || rc=$?
test "$rc" -eq 2
cmp "$tmp/can-freeze-history-interrupted-proof.json" "$tmp/can-freeze-history-interrupted-stdout.json"
grep -q '"all_frames_stable":false' "$tmp/can-freeze-history-interrupted-proof.json"
can_freeze_history_reject(){
    if "$binary" verify-freeze "$@" > "$tmp/can-freeze-history-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful historical CAN freeze verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/can-freeze-history-rejected-stdout"
}
can_freeze_history_reject --report "$tmp/can-freeze-history.json" --output "$tmp/can-freeze-history-proof.json"
cmp "$tmp/can-freeze-history-proof.json" "$tmp/can-freeze-history-stdout.json"
can_freeze_history_reject --report "$tmp/can-freeze-history.json" --output "$tmp/can-freeze-history.json"
can_freeze_history_reject --report "$tmp/can-freeze-history.json" --vin 2G1FA1E30D7654321 --output "$tmp/can-freeze-history-wrong-vin.json"
test ! -e "$tmp/can-freeze-history-wrong-vin.json"
ln "$tmp/can-freeze-history.json" "$tmp/can-freeze-history-alias.json"
can_freeze_history_reject --report "$tmp/can-freeze-history.json" --output "$tmp/can-freeze-history-alias.json"
cmp "$tmp/can-freeze-history.json" "$tmp/can-freeze-history-original.json"
echo "Historical CAN freeze CLI regression checks passed"

# Independently replay and compare two historical live captures. A whitespace
# difference creates two distinct evidence digests, not two vehicle sessions.
"$historical_live_fixture_writer" --write-cli-fixtures "$tmp/live-history-a.json" "$tmp/live-history-b.json"
cp "$tmp/live-history-a.json" "$tmp/live-history-a-original.json"
cp "$tmp/live-history-b.json" "$tmp/live-history-b-original.json"
"$binary" verify-live --report "$tmp/live-history-a.json" --vin 1G1FA1RXXR0123456 --output "$tmp/live-history-proof.json" > "$tmp/live-history-stdout.json"
cmp "$tmp/live-history-proof.json" "$tmp/live-history-stdout.json"
grep -q '"verified":true' "$tmp/live-history-proof.json"
grep -q '"completed":true' "$tmp/live-history-proof.json"
grep -q '"source_sha256":"[0-9a-f]\{64\}"' "$tmp/live-history-proof.json"
"$binary" compare-live --report "$tmp/live-history-a.json" --report "$tmp/live-history-b.json" --vin 1G1FA1RXXR0123456 --output "$tmp/live-history-comparison.json" > "$tmp/live-history-comparison-stdout.json"
cmp "$tmp/live-history-comparison.json" "$tmp/live-history-comparison-stdout.json"
grep -q '"time_aligned":false' "$tmp/live-history-comparison.json"
grep -q '"diagnostic_verdict":null' "$tmp/live-history-comparison.json"
grep -q '"shared_pids":\[5,12\]' "$tmp/live-history-comparison.json"
historical_live_reject(){
    if "$binary" "$@" > "$tmp/live-history-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful historical live verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/live-history-rejected-stdout"
}
historical_live_reject verify-live --report "$tmp/live-history-a.json" --output "$tmp/live-history-proof.json"
historical_live_reject verify-live --report "$tmp/live-history-a.json" --output "$tmp/live-history-a.json"
historical_live_reject verify-live --report "$tmp/live-history-a.json" --vin 2G1FA1E30D7654321 --output "$tmp/live-history-wrong-vin.json"
test ! -e "$tmp/live-history-wrong-vin.json"
historical_live_reject compare-live --report "$tmp/live-history-a.json" --report "$tmp/live-history-a.json" --output "$tmp/live-history-duplicate.json"
test ! -e "$tmp/live-history-duplicate.json"
cp "$tmp/live-history-a.json" "$tmp/live-history-copy.json"
historical_live_reject compare-live --report "$tmp/live-history-a.json" --report "$tmp/live-history-copy.json" --output "$tmp/live-history-duplicate-copy.json"
test ! -e "$tmp/live-history-duplicate-copy.json"
historical_live_reject compare-live --report "$tmp/live-history-a.json" --report "$tmp/live-history-b.json" --output "$tmp/live-history-b.json"
historical_live_reject compare-live --report "$tmp/live-history-a.json" --report "$tmp/live-history-b.json" --output "$tmp/live-history-comparison.json"
cmp "$tmp/live-history-comparison.json" "$tmp/live-history-comparison-stdout.json"
sed 's/"rx_can_id":"7E8"/"rx_can_id":"7E9"/' "$tmp/live-history-b.json" > "$tmp/live-history-invalid.json"
historical_live_reject compare-live --report "$tmp/live-history-a.json" --report "$tmp/live-history-invalid.json" --output "$tmp/live-history-invalid-proof.json"
test ! -e "$tmp/live-history-invalid-proof.json"
cmp "$tmp/live-history-a.json" "$tmp/live-history-a-original.json"
cmp "$tmp/live-history-b.json" "$tmp/live-history-b-original.json"
echo "Historical live CLI regression checks passed"

# Native catalogue inventory uses the historical named-option contract.
printf '%s' 'synthetic PID catalogue reference' > "$tmp/catalogue-reference.txt"
catalogue_pin=$(sha256sum "$tmp/catalogue-reference.txt" | cut -d ' ' -f1)
catalogue_definition='{"pid":12,"payload_bytes":2,"protocols":["CAN"],"reference":"synthetic RPM","signals":[{"name":"rpm","unit":"rpm","reference":"fixture","bits":{"offset":0,"width":16,"order":"MSB0"},"signed":false,"scale":[1,4],"offset":[0,1]}]}'
printf '{"schema":"camarodiag-j1979-pid-catalogue-v1","edition":"fixture","reference_name":"fixture","reference_sha256":"%s","definitions":[%s]}\n' "$catalogue_pin" "$catalogue_definition" > "$tmp/catalogue-live.json"
printf '{"schema":"camarodiag-j1979-freeze-catalogue-v1","edition":"fixture","reference_name":"fixture","reference_sha256":"%s","frames":[{"frame":0,"definitions":[%s]}]}\n' "$catalogue_pin" "$catalogue_definition" > "$tmp/catalogue-freeze.json"
for mode in live freeze; do
    command=inspect-catalogue
    if test "$mode" = freeze; then command=inspect-freeze-catalogue; fi
    "$binary" "$command" --output "$tmp/catalogue-$mode-named.json" --reference-sha256 "$catalogue_pin" --reference "$tmp/catalogue-reference.txt" --catalogue "$tmp/catalogue-$mode.json"
    "$binary" --inspect-j1979-catalogue "$mode" "$tmp/catalogue-$mode.json" "$tmp/catalogue-reference.txt" "$catalogue_pin" "$tmp/catalogue-$mode-positional.json"
    cmp "$tmp/catalogue-$mode-named.json" "$tmp/catalogue-$mode-positional.json"
    grep -q '"normative_compliance_verified":false' "$tmp/catalogue-$mode-named.json"
    grep -q '"reference_authenticity_verified":false' "$tmp/catalogue-$mode-named.json"
    grep -q '"signals":\["rpm"\]' "$tmp/catalogue-$mode-named.json"
done
catalogue_inventory_reject(){
    if "$binary" "$@" > "$tmp/catalogue-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful catalogue inventory: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/catalogue-rejected-stdout"
}
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-mode-error.json"
test ! -e "$tmp/catalogue-mode-error.json"
catalogue_inventory_reject inspect-freeze-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-mode-error.json"
test ! -e "$tmp/catalogue-mode-error.json"
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-live-named.json"
cmp "$tmp/catalogue-live-named.json" "$tmp/catalogue-live-positional.json"
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-live.json"
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-reference.txt"
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-duplicate.json" --catalogue "$tmp/catalogue-live.json"
test ! -e "$tmp/catalogue-duplicate.json"
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --output "$tmp/catalogue-missing-pin.json"
test ! -e "$tmp/catalogue-missing-pin.json"
printf 'changed' >> "$tmp/catalogue-reference.txt"
catalogue_inventory_reject inspect-catalogue --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --output "$tmp/catalogue-pin-error.json"
test ! -e "$tmp/catalogue-pin-error.json"
echo "Historical catalogue inventory CLI regression checks passed"

# Archived v1 live and local catalogue projection compatibility.
printf '%s' 'synthetic PID catalogue reference' > "$tmp/catalogue-reference.txt"
"$historical_live_fixture_writer" --write-catalogue-cli-fixture "$tmp/catalogue-raw-live.json"
cp "$tmp/catalogue-raw-live.json" "$tmp/catalogue-raw-live-original.json"
"$binary" project-live --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --report "$tmp/catalogue-raw-live.json" --vin 1G1FA1RXXR0123456 --output "$tmp/catalogue-v1-projection.json"
grep -q '"schema":"camarodiag-j1979-catalogue-projection-v1"' "$tmp/catalogue-v1-projection.json"
grep -q '"numerator":"2000"' "$tmp/catalogue-v1-projection.json"
grep -q '"source_replay_verified":true' "$tmp/catalogue-v1-projection.json"
grep -q '"NO_DOCUMENTED_DEFINITION":2' "$tmp/catalogue-v1-projection.json"
{
    printf '\n '
    cat "$tmp/catalogue-v1-projection.json"
    printf '\n'
} > "$tmp/catalogue-v1-reformatted.json"
"$binary" verify-projection --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --report "$tmp/catalogue-raw-live.json" --vin 1G1FA1RXXR0123456 --projection "$tmp/catalogue-v1-reformatted.json" > "$tmp/catalogue-v1-proof.json"
grep -q '"independent_source_replay_performed":true' "$tmp/catalogue-v1-proof.json"
grep -q '"verified":true' "$tmp/catalogue-v1-proof.json"
grep -q '"physical_vehicle_verified":false' "$tmp/catalogue-v1-proof.json"
sed 's/^{/{"final_identity_verified":true,"source_application_replay_verified":true,/;s/"source_replay_verified":true/"source_replay_verified":false/;s/camarodiag-j1979-catalogue-projection-v1/camarodiag-j1979-catalogue-local-projection-v1/' "$tmp/catalogue-v1-projection.json" > "$tmp/catalogue-v1-local.json"
"$binary" verify-local-projection --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --report "$tmp/catalogue-raw-live.json" --vin 1G1FA1RXXR0123456 --projection "$tmp/catalogue-v1-local.json" > "$tmp/catalogue-v1-local-proof.json"
grep -q '"projection_schema":"camarodiag-j1979-catalogue-local-projection-v1"' "$tmp/catalogue-v1-local-proof.json"
for mutation in 's/"numerator":"2000"/"numerator":"0"/' 's/"physical_vehicle_verified":false/"physical_vehicle_verified":true/' 's/"final_identity_verified":true/"final_identity_verified":false/' 's/"rx":2024/"rx":2025/' 's/"PROJECTED":2/"PROJECTED":3/' 's/"source_replay_verified":false/"source_replay_verified":true/'; do
    sed "$mutation" "$tmp/catalogue-v1-local.json" > "$tmp/catalogue-v1-forged.json"
    catalogue_inventory_reject verify-local-projection --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --report "$tmp/catalogue-raw-live.json" --vin 1G1FA1RXXR0123456 --projection "$tmp/catalogue-v1-forged.json"
done
catalogue_inventory_reject verify-projection --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --report "$tmp/catalogue-raw-live.json" --vin 1G1FA1RXXR0123456 --projection "$tmp/catalogue-v1-local.json"
catalogue_inventory_reject project-live --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --report "$tmp/catalogue-raw-live.json" --vin 1G1FA1RXXR0123456 --output "$tmp/catalogue-v1-projection.json"
cmp "$tmp/catalogue-raw-live.json" "$tmp/catalogue-raw-live-original.json"
echo "Historical catalogue projection CLI regression checks passed"

# Archived binary catalogue projections retain original JSON contracts.
for variant in success timeout wrong-final early-inventory unknown-width; do
    "$cl1_catalogue_fixture_writer" --write-catalogue-cli-fixture "$variant" "$tmp/catalogue-$variant.cl"
    "$binary" project-native-live --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-$variant.cl" --vin 1G1FA1RXXR0123456 --output "$tmp/catalogue-$variant-cl.json"
    "$binary" verify-native-projection --catalogue "$tmp/catalogue-live.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-$variant.cl" --vin 1G1FA1RXXR0123456 --projection "$tmp/catalogue-$variant-cl.json" > "$tmp/catalogue-$variant-cl-proof.json"
    grep -q '"projection_schema":"camarodiag-j1979-native-catalogue-projection-v1"' "$tmp/catalogue-$variant-cl-proof.json"
    grep -q '"source_capture_sha256":"[0-9a-f]\{64\}"' "$tmp/catalogue-$variant-cl-proof.json"
    grep -q '"physical_vehicle_verified":false' "$tmp/catalogue-$variant-cl.json"
    case "$variant" in
        success|early-inventory) grep -q '"numerator":"1726"' "$tmp/catalogue-$variant-cl.json" ;;
        timeout) grep -q '"projection_status":"NO_CORRELATED_RAW_PAYLOAD"' "$tmp/catalogue-$variant-cl.json" ;;
        wrong-final)
            grep -q '"final_identity_verified":false' "$tmp/catalogue-$variant-cl.json"
            grep -q '"source_completed":false' "$tmp/catalogue-$variant-cl.json"
            ;;
        unknown-width) grep -q '"projection_status":"DOCUMENTED_WIDTH_MISMATCH"' "$tmp/catalogue-$variant-cl.json" ;;
    esac
done
for variant in success changed-trigger wrong-final; do
    "$cf1_fixture_writer" --write-catalogue-cli-fixture "$variant" "$tmp/catalogue-$variant.cf"
    "$binary" project-native-freeze --catalogue "$tmp/catalogue-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-$variant.cf" --vin 2G1FA1E30D7654321 --output "$tmp/catalogue-$variant-cf.json"
    "$binary" verify-native-freeze-projection --catalogue "$tmp/catalogue-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-$variant.cf" --vin 2G1FA1E30D7654321 --projection "$tmp/catalogue-$variant-cf.json" > "$tmp/catalogue-$variant-cf-proof.json"
    grep -q '"projection_schema":"camarodiag-j1979-native-freeze-catalogue-projection-v1"' "$tmp/catalogue-$variant-cf-proof.json"
    grep -q '"trigger_dtc":"P1234"' "$tmp/catalogue-$variant-cf.json"
    grep -q '"unvisited_frames":\[\]' "$tmp/catalogue-$variant-cf.json"
    case "$variant" in
        success)
            grep -q '"source_status":"PASSED"' "$tmp/catalogue-$variant-cf.json"
            grep -q '"numerator":"1024"' "$tmp/catalogue-$variant-cf.json"
            ;;
        changed-trigger)
            grep -q '"trigger_stable":false' "$tmp/catalogue-$variant-cf.json"
            grep -q '"source_completed":false' "$tmp/catalogue-$variant-cf.json"
            grep -q '"final_identity_verified":false' "$tmp/catalogue-$variant-cf.json"
            grep -q '"projection_status":"IDENTITY_NOT_RECHECKED"' "$tmp/catalogue-$variant-cf.json"
            ;;
        wrong-final)
            grep -q '"final_identity_verified":false' "$tmp/catalogue-$variant-cf.json"
            grep -q '"projection_status":"IDENTITY_NOT_RECHECKED"' "$tmp/catalogue-$variant-cf.json"
            ;;
    esac
done
for kind in cl cf; do
    if test "$kind" = cl; then
        project=project-native-live; verify=verify-native-projection; mode=live; vin=1G1FA1RXXR0123456
        numerator=1726
    else
        project=project-native-freeze; verify=verify-native-freeze-projection; mode=freeze; vin=2G1FA1E30D7654321
        numerator=1024
    fi
    capture="$tmp/catalogue-success.$kind"
    projection="$tmp/catalogue-success-$kind.json"
    cp "$capture" "$capture.original"
    { printf '\n '; cat "$projection"; printf '\n'; } > "$projection.reformatted"
    "$binary" "$verify" --catalogue "$tmp/catalogue-$mode.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$capture" --vin "$vin" --projection "$projection.reformatted" > "$projection.proof"
    grep -q '"verified":true' "$projection.proof"
    sed "s/\"numerator\":\"$numerator\"/\"numerator\":\"0\"/" "$projection" > "$projection.forged"
    catalogue_inventory_reject "$verify" --catalogue "$tmp/catalogue-$mode.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$capture" --vin "$vin" --projection "$projection.forged"
    catalogue_inventory_reject "$project" --catalogue "$tmp/catalogue-$mode.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$capture" --vin "$vin" --output "$projection"
    catalogue_inventory_reject "$project" --catalogue "$tmp/catalogue-$mode.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$capture" --vin "$vin" --output "$capture"
    head -c -1 "$capture" > "$capture.truncated"
    catalogue_inventory_reject "$project" --catalogue "$tmp/catalogue-$mode.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$capture.truncated" --vin "$vin" --output "$projection.invalid"
    test ! -e "$projection.invalid"
    cmp "$capture" "$capture.original"
done
echo "Historical binary catalogue projection CLI regression checks passed"

# Separate Mode 02 definitions for the same PID and frame-specific coverage.
catalogue_speed='{"pid":13,"payload_bytes":1,"protocols":["CAN"],"reference":"synthetic speed","signals":[{"name":"speed","unit":"km/h","reference":"fixture","bits":{"offset":0,"width":8,"order":"MSB0"},"signed":false,"scale":[1,1],"offset":[0,1]}]}'
catalogue_rpm_second=$(printf '%s' "$catalogue_definition" | sed 's/"offset":\[0,1\]/"offset":[100,1]/')
printf '{"schema":"camarodiag-j1979-freeze-catalogue-v1","edition":"fixture","reference_name":"fixture","reference_sha256":"%s","frames":[{"frame":0,"definitions":[%s,%s]},{"frame":1,"definitions":[%s]}]}\n' "$catalogue_pin" "$catalogue_definition" "$catalogue_speed" "$catalogue_rpm_second" > "$tmp/catalogue-multi-freeze.json"
for variant in multi incomplete unvisited; do
    "$cf1_fixture_writer" --write-catalogue-cli-fixture "$variant" "$tmp/catalogue-$variant.cf"
    "$binary" project-native-freeze --catalogue "$tmp/catalogue-multi-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-$variant.cf" --vin 2G1FA1E30D7654321 --output "$tmp/catalogue-$variant-projection.json"
    "$binary" verify-native-freeze-projection --catalogue "$tmp/catalogue-multi-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-$variant.cf" --vin 2G1FA1E30D7654321 --projection "$tmp/catalogue-$variant-projection.json" > "$tmp/catalogue-$variant-proof.json"
    grep -q '"verified":true' "$tmp/catalogue-$variant-proof.json"
    case "$variant" in
        multi)
            grep -q '"numerator":"2000"' "$tmp/catalogue-$variant-projection.json"
            grep -q '"numerator":"2100"' "$tmp/catalogue-$variant-projection.json"
            grep -q '"advertised_without_documentation":\[13\]' "$tmp/catalogue-$variant-projection.json"
            grep -q '"PROJECTED":3' "$tmp/catalogue-$variant-projection.json"
            grep -q '"NO_DOCUMENTED_DEFINITION":1' "$tmp/catalogue-$variant-projection.json"
            ;;
        incomplete)
            grep -q '"documented_without_advertisement":null' "$tmp/catalogue-$variant-projection.json"
            grep -q '"inventory_complete":false' "$tmp/catalogue-$variant-projection.json"
            ;;
        unvisited)
            grep -q '"unvisited_frames":\[0,1\]' "$tmp/catalogue-$variant-projection.json"
            grep -q '"frames":\[\]' "$tmp/catalogue-$variant-projection.json"
            grep -q '"rows":\[\]' "$tmp/catalogue-$variant-projection.json"
            grep -q '"documented_without_advertisement":null' "$tmp/catalogue-$variant-projection.json"
            ;;
    esac
done
# A different documented width is not evidence that the actual ECU responded
# incorrectly. The catalogue cannot force a numeric interpretation.
sed 's/"payload_bytes":2/"payload_bytes":1/;s/"width":16/"width":8/' "$tmp/catalogue-freeze.json" > "$tmp/catalogue-width-freeze.json"
"$binary" project-native-freeze --catalogue "$tmp/catalogue-width-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-success.cf" --vin 2G1FA1E30D7654321 --output "$tmp/catalogue-width-freeze-projection.json"
grep -q '"projection_status":"DOCUMENTED_WIDTH_MISMATCH"' "$tmp/catalogue-width-freeze-projection.json"
grep -q '"signals":\[\]' "$tmp/catalogue-width-freeze-projection.json"
catalogue_inventory_reject project-native-freeze --catalogue "$tmp/catalogue-freeze.json" --reference "$tmp/catalogue-reference.txt" --reference-sha256 "$catalogue_pin" --capture "$tmp/catalogue-success.cf" --vin 1G1FA1RXXR0123456 --output "$tmp/catalogue-wrong-vin-freeze.json"
test ! -e "$tmp/catalogue-wrong-vin-freeze.json"
echo "Historical multi-frame catalogue coverage regression checks passed"

# Archived selected-source CLI output preserves the original flat schema.
cp "$tmp/legacy-scan.json" "$tmp/legacy-scan-original.json"
"$binary" verify-legacy --report "$tmp/legacy-scan.json" --vin 1G1FA1RXXR0123456 --output "$tmp/legacy-scan-proof.json" > "$tmp/legacy-scan-stdout.json"
cmp "$tmp/legacy-scan-proof.json" "$tmp/legacy-scan-stdout.json"
grep -q '"schema":"camarodiag-j1979-legacy-inspection-v1"' "$tmp/legacy-scan-proof.json"
grep -q '"verified":true' "$tmp/legacy-scan-proof.json"
grep -q '"vin_match":"MATCH"' "$tmp/legacy-scan-proof.json"
grep -q '"link_checksum_verified":true' "$tmp/legacy-scan-proof.json"
grep -q '"physical_vehicle_verified":false' "$tmp/legacy-scan-proof.json"
grep -q '"source_sha256":"[0-9a-f]\{64\}"' "$tmp/legacy-scan-proof.json"
legacy_scan_reject(){
    if "$binary" verify-legacy "$@" > "$tmp/legacy-scan-rejected-stdout" 2>/dev/null; then
        echo "Unexpected successful historical legacy verification: $*" >&2
        exit 1
    fi
    test ! -s "$tmp/legacy-scan-rejected-stdout"
}
legacy_scan_reject --report "$tmp/legacy-scan.json" --output "$tmp/legacy-scan-proof.json"
legacy_scan_reject --report "$tmp/legacy-scan.json" --output "$tmp/legacy-scan.json"
legacy_scan_reject --report "$tmp/legacy-scan.json" --vin 2G1FA1E30D7654321 --output "$tmp/legacy-scan-wrong-vin.json"
test ! -e "$tmp/legacy-scan-wrong-vin.json"
sed 's/"number":50.0/"number":51.0/' "$tmp/legacy-scan.json" > "$tmp/legacy-scan-forged.json"
legacy_scan_reject --report "$tmp/legacy-scan-forged.json" --output "$tmp/legacy-scan-forged-proof.json"
test ! -e "$tmp/legacy-scan-forged-proof.json"
cmp "$tmp/legacy-scan-proof.json" "$tmp/legacy-scan-stdout.json"
cmp "$tmp/legacy-scan.json" "$tmp/legacy-scan-original.json"
echo "Historical selected-source legacy CLI regression checks passed"

# Export original historical application reports without Python or transport.
for kind in numeric raw legacy multi; do
    "$historical_live_fixture_writer" --write-historical-csv-fixture "$kind" "$tmp/historical-csv-$kind.json"
    cp "$tmp/historical-csv-$kind.json" "$tmp/historical-csv-$kind.original"
    "$binary" export-live-csv --report "$tmp/historical-csv-$kind.json" --vin 1G1FA1RXXR0123456 --output "$tmp/historical-csv-$kind.csv"
    cmp "$tmp/historical-csv-$kind.json" "$tmp/historical-csv-$kind.original"
    case "$kind" in
        numeric|legacy)
            grep -q 'PASSED,60.0,degC,0105,410564,' "$tmp/historical-csv-$kind.csv"
            grep -q 'PASSED,2000.0,rpm,010C,410C1F40,' "$tmp/historical-csv-$kind.csv"
            ;;
        raw)
            grep -q 'RAW,,,0105,410564,RAW_UNINTERPRETED' "$tmp/historical-csv-$kind.csv"
            if grep -q 'degC' "$tmp/historical-csv-$kind.csv"; then exit 1; fi
            ;;
        multi)
            grep -q 'detail,signal_name,raw_encoded' "$tmp/historical-csv-$kind.csv"
            grep -q 'coolant-1,90' "$tmp/historical-csv-$kind.csv"
            grep -q 'coolant-2,40' "$tmp/historical-csv-$kind.csv"
            ;;
    esac
done
cmp "$tmp/historical-csv-numeric.csv" "$tmp/historical-csv-legacy.csv"
cp "$tmp/historical-csv-numeric.csv" "$tmp/historical-csv-numeric-original.csv"
catalogue_inventory_reject export-live-csv --report "$tmp/historical-csv-numeric.json" --output "$tmp/historical-csv-numeric.csv"
catalogue_inventory_reject export-live-csv --report "$tmp/historical-csv-numeric.json" --output "$tmp/historical-csv-numeric.json"
catalogue_inventory_reject export-live-csv --report "$tmp/historical-csv-numeric.json" --vin 2G1FA1RXXR0123456 --output "$tmp/historical-csv-wrong-vin.csv"
test ! -e "$tmp/historical-csv-wrong-vin.csv"
sed 's/"number":60/"number":0/' "$tmp/historical-csv-numeric.json" > "$tmp/historical-csv-tampered.json"
catalogue_inventory_reject export-live-csv --report "$tmp/historical-csv-tampered.json" --output "$tmp/historical-csv-tampered.csv"
test ! -e "$tmp/historical-csv-tampered.csv"
cmp "$tmp/historical-csv-numeric.csv" "$tmp/historical-csv-numeric-original.csv"
cmp "$tmp/historical-csv-numeric.json" "$tmp/historical-csv-numeric.original"
echo "Historical live CSV archive regression checks passed"

# Historical application JSON and CSV are reconstructed from a sealed SCJ,
# not a second acquisition or a user-supplied engineering summary.
for variant in numeric raw timeout prefix wrong-vin; do
    "$socket_live_fixture_writer" --write-historical-live-fixture "$variant" "$tmp/socket-history-$variant.scj"
    cp "$tmp/socket-history-$variant.scj" "$tmp/socket-history-$variant.original"
    if test "$variant" = prefix || test "$variant" = wrong-vin; then
        catalogue_inventory_reject export-live-report --capture "$tmp/socket-history-$variant.scj" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$tmp/socket-history-$variant.json"
        test ! -e "$tmp/socket-history-$variant.json"
    else
        "$binary" export-live-report --capture "$tmp/socket-history-$variant.scj" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$tmp/socket-history-$variant.json"
        "$binary" verify-live-report --capture "$tmp/socket-history-$variant.scj" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --report "$tmp/socket-history-$variant.json" --output "$tmp/socket-history-$variant-proof.json"
        grep -q '"consistent":true' "$tmp/socket-history-$variant-proof.json"
        grep -q '"schema":"camarodiag-j1979-live-v1"' "$tmp/socket-history-$variant.json"
        grep -q '"physical_vehicle_verified":false' "$tmp/socket-history-$variant.json"
        "$binary" export-live-csv --report "$tmp/socket-history-$variant.json" --vin 1G1FA1RXXR0123456 --output "$tmp/socket-history-$variant.csv"
        case "$variant" in
            numeric) grep -q 'PASSED,1726.0,rpm,010C,410C1AF8,' "$tmp/socket-history-$variant.csv" ;;
            raw) grep -q 'RAW,,,010C,410C1AF8,RAW_UNINTERPRETED' "$tmp/socket-history-$variant.csv" ;;
            timeout)
                grep -q '"completed":false' "$tmp/socket-history-$variant.json"
                grep -q '"stop_reason":"INCOMPLETE_SAMPLES"' "$tmp/socket-history-$variant.json"
                grep -q 'TIMEOUT,,,010D,,' "$tmp/socket-history-$variant.csv"
                ;;
        esac
    fi
    cmp "$tmp/socket-history-$variant.scj" "$tmp/socket-history-$variant.original"
done
catalogue_inventory_reject export-live-report --capture "$tmp/socket-history-numeric.scj" --tx 7E1 --rx 7E9 --vin 1G1FA1RXXR0123456 --output "$tmp/socket-wrong-pair.json"
test ! -e "$tmp/socket-wrong-pair.json"
catalogue_inventory_reject export-live-report --capture "$tmp/socket-history-numeric.scj" --tx 7E0 --rx 7E8 --vin 2G1FA1RXXR0123456 --output "$tmp/socket-wrong-pair.json"
test ! -e "$tmp/socket-wrong-pair.json"
catalogue_inventory_reject export-live-report --capture "$tmp/socket-history-numeric.scj" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$tmp/socket-history-numeric.scj"
sed 's/"native_capture_replayed":true/"native_capture_replayed":false/' "$tmp/socket-history-numeric.json" > "$tmp/socket-history-forged.json"
catalogue_inventory_reject verify-live-report --capture "$tmp/socket-history-numeric.scj" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --report "$tmp/socket-history-forged.json" --output "$tmp/socket-history-forged-proof.json"
grep -q '"consistent":false' "$tmp/socket-history-forged-proof.json"
cmp "$tmp/socket-history-numeric.scj" "$tmp/socket-history-numeric.original"
echo "Historical SocketCAN application report export and binding regressions passed"

# Reconstruct the historical legacy report from original selected-source
# LLR/1 and sealed LJ/1 captures, without reopening the serial adapter.
for protocol in 1 2 3 4 5; do
    for kind in numeric raw timeout journal prefix wrong-vin; do
        original="$tmp/legacy-history-$protocol-$kind.capture"
        report="$tmp/legacy-history-$protocol-$kind.json"
        "$legacy_live_fixture_writer" --write-historical-live-fixture "$protocol" "$kind" "$original"
        cp "$original" "$original.original"
        if test "$kind" = prefix || test "$kind" = wrong-vin; then
            catalogue_inventory_reject export-legacy-live-report --capture "$original" --protocol "$protocol" --source 10 --vin 1G1FA1E30D1234567 --output "$report"
            test ! -e "$report"
        else
            "$binary" export-legacy-live-report --capture "$original" --protocol "$protocol" --source 10 --vin 1G1FA1E30D1234567 --output "$report"
            "$binary" verify-legacy-live-report --capture "$original" --protocol "$protocol" --source 10 --vin 1G1FA1E30D1234567 --report "$report" --output "$report.proof"
            grep -q '"consistent":true' "$report.proof"
            grep -q '"schema":"camarodiag-j1979-legacy-live-v1"' "$report"
            grep -q '"physically_addressed":false' "$report"
            grep -q '"physical_vehicle_verified":false' "$report"
            grep -q '"selected_response_source":"10"' "$report"
            grep -q '"other_response_sources":\["20"\]' "$report"
            if test "$kind" = raw; then
                identity=false
            else
                identity=true
            fi
            grep -q '"operating_context":{[^}]*"identity_rechecked":'"$identity" "$report"
            "$binary" export-live-csv --report "$report" --vin 1G1FA1E30D1234567 --output "$report.csv"
            case "$kind" in
                numeric|journal) grep -q 'PASSED,2000.0,rpm,010C,410C1F40,' "$report.csv" ;;
                raw) grep -q 'RAW,,,010C,410C1F40,RAW_UNINTERPRETED' "$report.csv" ;;
                timeout)
                    grep -q 'TIMEOUT,,,010C,,NO_SELECTED_RESPONSE' "$report.csv"
                    grep -q 'PASSED,2100.0,rpm,010C,410C20D0,' "$report.csv"
                    ;;
            esac
        fi
        cmp "$original" "$original.original"
    done
    cmp "$tmp/legacy-history-$protocol-numeric.json.csv" "$tmp/legacy-history-$protocol-journal.json.csv"
done
original="$tmp/legacy-history-2-numeric.capture"
report="$tmp/legacy-history-2-numeric.json"
catalogue_inventory_reject export-legacy-live-report --capture "$original" --protocol 1 --source 10 --vin 1G1FA1E30D1234567 --output "$tmp/legacy-wrong-scope.json"
catalogue_inventory_reject export-legacy-live-report --capture "$original" --protocol 2 --source 20 --vin 1G1FA1E30D1234567 --output "$tmp/legacy-wrong-scope.json"
catalogue_inventory_reject export-legacy-live-report --capture "$original" --protocol 2 --source 10 --vin 1G1FA1E30D1234568 --output "$tmp/legacy-wrong-scope.json"
test ! -e "$tmp/legacy-wrong-scope.json"
catalogue_inventory_reject export-legacy-live-report --capture "$original" --protocol 2 --source 10 --vin 1G1FA1E30D1234567 --output "$original"
sed 's/"native_capture_replayed":true/"native_capture_replayed":false/' "$report" > "$report.forged"
catalogue_inventory_reject verify-legacy-live-report --capture "$original" --protocol 2 --source 10 --vin 1G1FA1E30D1234567 --report "$report.forged" --output "$report.forged.proof"
grep -q '"consistent":false' "$report.forged.proof"
cmp "$original" "$original.original"
echo "Historical legacy live report reconstruction and independent scope regressions passed"

# Functional freeze export is offline and retains the original binary.
freeze_can_args(){
    "$binary" "$@" --tx 7E0 --rx 7E8 --vin 2G1FA1E30D7654321 --interface vcan0 \
        --version native-test --started-at 2026-11-30T12:00:00Z --finished-at 2026-11-30T12:00:01Z
}
"$cf1_fixture_writer" --write-catalogue-cli-fixture success "$tmp/functional-freeze.cf"
cp "$tmp/functional-freeze.cf" "$tmp/functional-freeze.original"
freeze_can_args export-freeze-report --capture "$tmp/functional-freeze.cf" --output "$tmp/functional-freeze.json"
grep -q '"execution_completed":true' "$tmp/functional-freeze.json"
grep -q '"all_frames_stable":true' "$tmp/functional-freeze.json"
freeze_can_args verify-freeze-report --capture "$tmp/functional-freeze.cf" --report "$tmp/functional-freeze.json" --output "$tmp/functional-freeze-proof.json"
grep -q '"consistent":true' "$tmp/functional-freeze-proof.json"
grep -q '"host_metadata_independently_verified":false' "$tmp/functional-freeze-proof.json"
sed 's/"execution_completed":true/"execution_completed":false/' "$tmp/functional-freeze.json" > "$tmp/functional-freeze-forged.json"
if freeze_can_args verify-freeze-report --capture "$tmp/functional-freeze.cf" --report "$tmp/functional-freeze-forged.json" --output "$tmp/functional-freeze-forged-proof.json"; then exit 1; fi
grep -q '"consistent":false' "$tmp/functional-freeze-forged-proof.json"
if freeze_can_args export-freeze-report --capture "$tmp/functional-freeze.cf" --output "$tmp/functional-freeze.cf"; then exit 1; fi
cmp "$tmp/functional-freeze.cf" "$tmp/functional-freeze.original"
# A terminal-only loss is recoverable as a functional failure report.
# A torn observation, forged success or implicit prefix mode is not.
size=$(wc -c < "$tmp/functional-freeze.cf")
dd if="$tmp/functional-freeze.cf" of="$tmp/functional-unsealed.cf" bs=1 count=$((size-32)) 2>/dev/null
cp "$tmp/functional-unsealed.cf" "$tmp/functional-unsealed.original"
# Historical Python CF/1 inspect, inspect-prefix and verify-prefix vocabulary.
"$binary" inspect-native-freeze --capture "$tmp/functional-freeze.cf" --output "$tmp/native-freeze-history.json"
grep -q '"schema":"camarodiag-functional-j1979-native-freeze-v1"' "$tmp/native-freeze-history.json"
grep -q '"capture_integrity_verified":true' "$tmp/native-freeze-history.json"
"$binary" verify-native-freeze --capture "$tmp/functional-freeze.cf" --report "$tmp/native-freeze-history.json" --vin 2G1FA1E30D7654321 --output "$tmp/native-freeze-history.proof"
grep -q '"verified":true' "$tmp/native-freeze-history.proof"
prefix="$tmp/native-freeze-prefix.json"
"$binary" inspect-native-freeze-prefix --capture "$tmp/functional-unsealed.cf" --vin 2G1FA1E30D7654321 --output "$prefix"
grep -q '"schema":"camarodiag-j1979-native-freeze-prefix-v1"' "$prefix"
grep -q '"complete_observations":6' "$prefix"
grep -q '"execution_completed":false' "$prefix"
grep -q '"terminal_present":false' "$prefix"
grep -q '"next_unobserved_request_hex":null' "$prefix"
"$binary" verify-native-freeze-prefix --capture "$tmp/functional-unsealed.cf" --report "$prefix" --vin 2G1FA1E30D7654321 --output "$prefix.proof"
grep -q '"consistent":true' "$prefix.proof"
grep -q '"capture_integrity_verified":false' "$prefix.proof"
cp "$prefix" "$prefix.original"
catalogue_inventory_reject inspect-native-freeze-prefix --capture "$tmp/functional-unsealed.cf" --vin 2G1FA1E30D7654321 --output "$prefix"
cmp "$prefix" "$prefix.original"
catalogue_inventory_reject inspect-native-freeze-prefix --capture "$tmp/functional-freeze.cf" --vin 2G1FA1E30D7654321 --output "$tmp/complete-as-prefix.json"
catalogue_inventory_reject inspect-native-freeze-prefix --capture "$tmp/functional-unsealed.cf" --vin 1G1FA1E30D7654321 --output "$tmp/wrong-prefix-vin.json"
sed 's/"execution_completed":false/"execution_completed":true/' "$prefix" > "$prefix.forged"
catalogue_inventory_reject verify-native-freeze-prefix --capture "$tmp/functional-unsealed.cf" --report "$prefix.forged" --vin 2G1FA1E30D7654321 --output "$prefix.forged.proof"
cp "$tmp/functional-unsealed.cf" "$tmp/native-prefix-changed.cf"
printf C >> "$tmp/native-prefix-changed.cf"
catalogue_inventory_reject verify-native-freeze-prefix --capture "$tmp/native-prefix-changed.cf" --report "$prefix" --vin 2G1FA1E30D7654321 --output "$prefix.changed.proof"
test ! -e "$prefix.forged.proof"
test ! -e "$prefix.changed.proof"
cmp "$tmp/functional-unsealed.cf" "$tmp/functional-unsealed.original"
if freeze_can_args export-freeze-report --capture "$tmp/functional-unsealed.cf" --output "$tmp/implicit-unsealed.json"; then exit 1; fi
if freeze_can_args export-freeze-report --capture "$tmp/functional-unsealed.cf" --unsealed-prefix --output "$tmp/no-problem.json"; then exit 1; fi
test ! -e "$tmp/implicit-unsealed.json"
test ! -e "$tmp/no-problem.json"
for problem in TRANSPORT_ERROR CANCELLED; do
    report="$tmp/unsealed-$problem.json"
    freeze_can_args export-freeze-report --capture "$tmp/functional-unsealed.cf" --unsealed-prefix --transport-problem "$problem" --output "$report"
    grep -q '"execution_completed":false' "$report"
    grep -q '"transport_problem":"'"$problem"'"' "$report"
    freeze_can_args verify-freeze-report --capture "$tmp/functional-unsealed.cf" --unsealed-prefix --transport-problem "$problem" --report "$report" --output "$report.proof"
    grep -q '"consistent":true' "$report.proof"
    grep -q '"source_terminal_verified":false' "$report.proof"
    grep -q '"execution_completed":false' "$report.proof"
    sed 's/"execution_completed":false/"execution_completed":true/' "$report" > "$report.forged"
    if freeze_can_args verify-freeze-report --capture "$tmp/functional-unsealed.cf" --unsealed-prefix --transport-problem "$problem" --report "$report.forged" --output "$report.forged.proof"; then exit 1; fi
    grep -q '"consistent":false' "$report.forged.proof"
done
dd if="$tmp/functional-freeze.cf" of="$tmp/functional-torn.cf" bs=1 count=$((size-33)) 2>/dev/null
if freeze_can_args export-freeze-report --capture "$tmp/functional-torn.cf" --unsealed-prefix --transport-problem TRANSPORT_ERROR --output "$tmp/torn.json"; then exit 1; fi
test ! -e "$tmp/torn.json"
if freeze_can_args export-freeze-report --capture "$tmp/functional-freeze.cf" --unsealed-prefix --transport-problem TRANSPORT_ERROR --output "$tmp/sealed-as-prefix.json"; then exit 1; fi
test ! -e "$tmp/sealed-as-prefix.json"
cmp "$tmp/functional-unsealed.cf" "$tmp/functional-unsealed.original"
for protocol in 1 2 3 4 5; do
    for kind in complete changed wrong-vin timeout journal prefix; do
        original="$tmp/functional-legacy-$protocol-$kind.bin"
        report="$tmp/functional-legacy-$protocol-$kind.json"
        "$legacy_freeze_fixture_writer" --write-historical-freeze-fixture "$protocol" "$kind" "$original"
        cp "$original" "$original.original"
        set -- --capture "$original" --protocol "$protocol" --source 10 --vin 1G1FA1E30D1234567 \
            --port /dev/ttyTEST --baud 38400 --version native-test \
            --started-at 2026-11-30T12:00:00Z --finished-at 2026-11-30T12:00:01Z
        if test "$kind" = prefix; then
            catalogue_inventory_reject export-legacy-freeze-report "$@" --output "$report"
            test ! -e "$report"
            catalogue_inventory_reject export-legacy-freeze-report "$@" --unsealed-prefix --output "$report"
            test ! -e "$report"
            "$binary" export-legacy-freeze-report "$@" --unsealed-prefix --transport-problem TRANSPORT_ERROR --output "$report"
            grep -q '"execution_completed":false' "$report"
            "$binary" verify-legacy-freeze-report "$@" --unsealed-prefix --transport-problem TRANSPORT_ERROR --report "$report" --output "$report.proof"
            grep -q '"consistent":true' "$report.proof"
            grep -q '"source_terminal_verified":false' "$report.proof"
            grep -q '"execution_completed":false' "$report.proof"
        else
            catalogue_inventory_reject export-legacy-freeze-report "$@" --unsealed-prefix --transport-problem TRANSPORT_ERROR --output "$report"
            test ! -e "$report"
            "$binary" export-legacy-freeze-report "$@" --output "$report"
            "$binary" verify-legacy-freeze-report "$@" --report "$report" --output "$report.proof"
            grep -q '"consistent":true' "$report.proof"
            case "$kind" in
                complete|journal) grep -q '"all_frames_stable":true' "$report.proof" ;;
                changed|timeout) grep -q '"execution_completed":false' "$report"; grep -q '"execution_completed":false' "$report.proof"; grep -q '"all_frames_stable":false' "$report.proof" ;;
                wrong-vin) grep -q '"execution_completed":false' "$report.proof" ;;
            esac
            catalogue_inventory_reject export-legacy-freeze-report "$@" --output "$report"
        fi
        cmp "$original" "$original.original"
    done
    cmp "$tmp/functional-legacy-$protocol-complete.json" "$tmp/functional-legacy-$protocol-journal.json"
done
# Parse acquisition options without opening a device (stdin is noninteractive).
freeze_parse(){
    expected="$1"; shift
    if message=$("$binary" "$@" </dev/null 2>&1); then exit 1; fi
    case "$message" in *"$expected"*) ;; *) echo "Unexpected freeze parser result: $message" >&2; exit 1;; esac
}
set -- record-freeze --interface can0 --tx 7E0 --rx 7E8 --vin 2G1FA1E30D7654321 --frame 00 --pid 0C --output compat-freeze.json --confirm-physical-channel
freeze_parse "Interactive local consent required" "$@"
freeze_parse "Freeze capture and report destinations must differ" "$@" --capture compat-freeze.json.native.json
freeze_parse "Explicit physical SocketCAN" "$@" --frame 00
freeze_parse "Explicit physical SocketCAN" "$@" --pid 20
freeze_parse "Interactive local consent required" record-freeze --interface can0 --tx 18DA10F1 --rx 18DAF110 --vin 2G1FA1E30D7654321 --frame 00 --output extended-freeze.json --confirm-physical-channel
set -- record-legacy-freeze --port /dev/ttyUSB0 --protocol 2 --source 10 --vin 1G1FA1E30D1234567 --frame 00 --pid 0C --output compat-legacy-freeze.json --confirm-dedicated-adapter --confirm-functional-scope
freeze_parse "Interactive confirmation required" "$@"
freeze_parse "Freeze capture and report destinations must differ" "$@" --historical-output compat-legacy-freeze.json.lfr.lj
freeze_parse "Explicit selected legacy ECU" "$@" --baud 12345
freeze_parse "Explicit selected legacy ECU" "$@" --confirm-functional-scope
freeze_parse "Explicit selected legacy ECU" "$@" --frame 0
# Replace Python AcquisitionCliTests with a real native CLI invocation.
# No ECU is reachable: the interface is absent and legacy points to a
# nonexistent file in a private directory. Test both initial failure
# reporting and protection against overwriting a previous report.
if command -v script >/dev/null 2>&1; then
    (
        sandbox=$(mktemp -d)
        trap 'rm -rf "$sandbox"' EXIT HUP INT TERM
        case "$binary" in
            /*) native="$binary" ;;
            *) native="$(pwd)/$binary" ;;
        esac
        cd "$sandbox"
        absent=cdnoif0000
        test ! -e "/sys/class/net/$absent"
        export native absent
        for kind in can legacy; do
            if test "$kind" = can; then
                command='"$native" record-freeze --interface "$absent" --tx 7E0 --rx 7E8 --vin 2G1FA1E30D7654321 --frame 00 --frame 01 --confirm-physical-channel --output failure.json'
            else
                command='"$native" record-legacy-freeze --port "$PWD/absent-serial" --protocol 2 --source 10 --vin 2G1FA1E30D7654321 --frame 00 --frame 01 --confirm-dedicated-adapter --confirm-functional-scope --output failure.json'
            fi
            mkdir "$kind"
            (
                cd "$kind"
                test ! -e absent-serial
                if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then
                    echo "Absent freeze transport unexpectedly succeeded" >&2; exit 1
                fi
                test -s failure.json
                grep -q '"execution_completed":false' failure.json
                grep -q '"transport_problem":"TRANSPORT_ERROR"' failure.json
                grep -q '"transmission_attempted":false' failure.json
                grep -q '"response_hex":null' failure.json
                grep -q '"unvisited_frames":\[0,1\]' failure.json
                cp failure.json original.json
                if printf 'yes\n' | script -q -e -c "$command" /dev/null > retry 2>&1; then
                    echo "Existing freeze evidence unexpectedly overwritten" >&2; exit 1
                fi
                cmp failure.json original.json
                # A symlink destination must not be followed either.
                rm failure.json
                ln -s original.json failure.json
                if printf 'yes\n' | script -q -e -c "$command" /dev/null > retry-link 2>&1; then
                    echo "Freeze output symlink unexpectedly accepted" >&2; exit 1
                fi
                test -L failure.json
                grep -q '"execution_completed":false' original.json
            )
        done
    )
else
    echo "Freeze TTY reservation test skipped: script(1) unavailable" >&2
fi
# CU/2 capture must reserve the original and the report before opening
# the selected serial device. This fixture never talks to a real device.
if command -v script >/dev/null 2>&1 && test ! -e /dev/ttyACM999 && test ! -L /dev/ttyACM999; then
    (
        sandbox=$(mktemp -d)
        trap 'rm -rf "$sandbox"' EXIT HUP INT TERM
        case "$binary" in
            /*) native="$binary" ;;
            *) native="$(pwd)/$binary" ;;
        esac
        cd "$sandbox"
        umask 077
        dd if=/dev/zero of=fixture-key.bin bs=32 count=1 2>/dev/null
        export native
        command='"$native" --j1979-freeze-native --port /dev/ttyACM999 --key-file fixture-key.bin --capture raw.cf --output report.json --tx 7E0 --rx 7E8 --vin 2G1FA1E30D7654321 --frame 00 --confirm-physical-channel'
        printf 'existing report\n' > report.json
        cp report.json original
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        cmp original report.json
        test ! -e raw.cf
        rm report.json
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        test -f raw.cf
        test ! -s raw.cf
        grep -q '"capture_integrity_verified":false' report.json
        grep -q '"execution_completed":false' report.json
        grep -q '"device_credential_authenticated":false' report.json
        cp report.json original
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        cmp original report.json
        test ! -s raw.cf
        # The replacement for the Python live CLI preserves the historical
        # schema even on failure before the serial port can be opened.
        command='"$native" record-native-freeze --port /dev/ttyACM999 --key-file fixture-key.bin --capture historical.cf --output historical.json --tx 0x7E0 --rx 0x7E8 --vin 2G1FA1E30D7654321 --frame 00 --confirm-physical-channel'
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        test -f historical.cf
        test ! -s historical.cf
        grep -q '"schema":"camarodiag-functional-j1979-native-freeze-v1"' historical.json
        grep -q '"source":"LIVE_USB_CU2"' historical.json
        grep -q '"capture_integrity_verified":false' historical.json
        grep -q '"device_credential_authenticated":false' historical.json
        grep -q '"client_proof_sent":false' historical.json
        grep -q '"raw_capture_name":"historical.cf"' historical.json
        grep -q '"capture_sha256":"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"' historical.json
        cp historical.json historical.original
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        cmp historical.original historical.json
        test ! -s historical.cf
    )
else
    echo "CU/2 reservation regression skipped: absent device or script(1) prerequisite not met" >&2
fi
echo "Historical freeze acquisition option and sealed capture export checks passed"


# Offline command integration: original fixtures only, no transport or hardware.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    case "$binary" in
        /*) native="$binary" ;;
        *) native="$(pwd)/$binary" ;;
    esac
    cd "$workspace"
    umask 077
    fails_with() {
        expected="$1"
        shift
        status=0
        "$native" "$@" > failure.stdout 2> failure.stderr || status=$?
        test "$status" -eq "$expected"
    }
    printf '\252\252\252\252\252\252\252\252' > original.bin
    cp original.bin second.bin
    "$native" backup --target test-eeprom --capacity 0x8 --input original.bin --second-read second.bin --output-prefix backup > backup.stdout
    cmp original.bin backup.bin
    grep -q '"secondary_read_matched":true' backup.stdout
    grep -q '"complete_coverage":true' backup.stdout
    grep -q '"physical_read_verified":false' backup.stdout
    grep -q '"physical_origin_verified":false' backup.json
    "$native" verify --prefix backup > verify.stdout
    grep -q '"action":"verify"' verify.stdout
    grep -q '"physical_read_verified":false' verify.stdout
    cp backup.json original-manifest
    fails_with 2 backup --target test-eeprom --capacity 8 --input original.bin --output-prefix backup
    cmp original-manifest backup.json
    cmp original.bin backup.bin
    printf '\000' > mismatched-read.bin
    fails_with 2 backup --target test-eeprom --capacity 8 --input original.bin --second-read mismatched-read.bin --output-prefix disagreement
    test ! -e disagreement.json && test ! -e disagreement.bin
    fails_with 2 backup --target test-eeprom --capacity 7 --input original.bin --output-prefix wrong-capacity
    test ! -e wrong-capacity.bin
    fails_with 2 backup --target test-eeprom --capacity 8 --input original.bin --output-prefix original
    cmp original.bin second.bin
    ln -s original.bin link.bin
    fails_with 2 backup --target test-eeprom --capacity 8 --input link.bin --output-prefix linked-input
    test ! -e linked-input.bin
    printf '\000' >> backup.bin
    fails_with 2 verify --prefix backup

    "$native" plan --target chip --technology i2c_eeprom --page-size 0b100 --input original.bin \
        --patch '0x1:01 02' --patch '0o4:03' --proposed-output preview.bin > plan.stdout
    printf '\252\001\002\252\003\252\252\252' > expected.bin
    cmp expected.bin preview.bin
    cmp original.bin second.bin
    grep -q '"changed_bytes":3' plan.stdout
    grep -q '"write_authorized":false' plan.stdout
    grep -q '"physical_read_verified":false' plan.stdout
    grep -q '"method":"page-update"' plan.stdout
    # Preview the full NOR erase sector, without touching the input.
    dd if=/dev/zero of=nor.bin bs=64 count=1 2>/dev/null
    cp nor.bin nor-original.bin
    cp nor.bin nor-expected.bin
    "$native" plan --target chip --technology spi_nor --page-size 8 --erase-size 32 \
        --input nor.bin --patch '0x2:AA' --protected 32:64 --proposed-output nor-preview.bin > nor.stdout
    grep -q '"end_exclusive":32' nor.stdout
    grep -q '"method":"sector-read-erase-rewrite"' nor.stdout
    printf '\252' | dd of=nor-expected.bin bs=1 seek=2 conv=notrunc 2>/dev/null
    cmp nor-expected.bin nor-preview.bin
    cmp nor-original.bin nor.bin
    fails_with 2 plan --target chip --technology spi_nor --page-size 8 --erase-size 32 \
        --input nor.bin --patch 2:aa --protected 0x10:17 --proposed-output nor-forbidden.bin
    test ! -e nor-forbidden.bin
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 4 --input original.bin --patch 1:ff --protected 3:4 --proposed-output forbidden.bin
    test ! -e forbidden.bin
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 4 --input original.bin --patch 1:ff --proposed-output original.bin
    cmp original.bin second.bin
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 4 --input original.bin --patch '1:f f'
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 4 --input original.bin --patch 1:ff --page-size 8
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 04 --input original.bin --patch 1:ff
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 4 --input original.bin --patch 18446744073709551616:ff
    fails_with 2 plan --target chip --technology i2c_eeprom --page-size 4 --input original.bin --patch 1:ff --unknown value

    dd if=/dev/zero of=corrupt.cdj bs=64 count=1 2>/dev/null
    fails_with 8 inspect-checkpoint --input corrupt.cdj --output corrupt.json
    cmp failure.stdout corrupt.json
    grep -q '"status":"UNAVAILABLE_OR_CORRUPT"' corrupt.json
    grep -q '"permits_programming":false' corrupt.json
    fails_with 8 inspect-checkpoint-history --input corrupt.cdj --input corrupt.cdj --output history.json
    cmp failure.stdout history.json
    grep -q '"consistent":false' history.json
    fails_with 2 inspect-checkpoint --input missing.cdj --output ./missing.cdj
    test ! -e missing.cdj
    cp corrupt.json retained.json
    fails_with 2 inspect-checkpoint --input corrupt.cdj --output corrupt.json
    cmp retained.json corrupt.json
    fails_with 2 verify-checkpoint-report --input corrupt.cdj --report missing.json --output proof.json
    test ! -e proof.json
    fails_with 2 verify-doip --archive absent.zip --profile absent.json
    fails_with 2 backup --target test-eeprom --capacity 8 --input original.bin --second-read original.bin --output-prefix same
    test ! -e same.bin
    ln original.bin hardlink.bin
    fails_with 2 backup --target test-eeprom --capacity 8 --input original.bin --second-read hardlink.bin --output-prefix same-inode
    test ! -e same-inode.bin
    fails_with 2 plan --target chip --technology spi_eeprom --page-size 4 --input original.bin --patch 4:ff --protected 4:8
    fails_with 2 plan --target chip --technology spi_eeprom --page-size 4 --input original.bin --patch 1:ff --patch 1:bb
    fails_with 2 plan --target chip --technology spi_eeprom --page-size 4 --input original.bin --patch 1:f
    fails_with 2 plan --target chip --technology spi_eeprom --page-size 4 --input original.bin --patch 1:ff --proposed-output link.bin
    test -L link.bin
    fails_with 2 verify --prefix backup --prefix backup
    fails_with 2 verify --prefix
    fails_with 2 inspect-checkpoint-history --output empty-history.json
    test ! -e empty-history.json
    cmp original.bin second.bin
    "$native" plan --help | grep -q 'Offline local files only'
)
echo "Native offline backup, memory planning and checkpoint CLI checks passed"

# Offline SQLite model. No driver, transport or original-database writes.
(
    sandbox=$(mktemp -d)
    trap 'rm -rf "$sandbox"' EXIT HUP INT TERM
    "$journal_fixture_writer" --write-cli-fixture "$sandbox/source.sqlite"
    cp "$sandbox/source.sqlite" "$sandbox/original.sqlite"
    "$binary" inspect-programming-journal --input "$sandbox/source.sqlite" > "$sandbox/report.json"
    grep -q '"recorded_state":"erase_intent"' "$sandbox/report.json"
    grep -q '"history":\["prepared","erase_intent"\]' "$sandbox/report.json"
    grep -q '"recovery_required":true' "$sandbox/report.json"
    grep -q '"permits_programming":false' "$sandbox/report.json"
    grep -q '"restore_authorized":false' "$sandbox/report.json"
    grep -q '"physical_vehicle_verified":false' "$sandbox/report.json"
    cmp "$sandbox/source.sqlite" "$sandbox/original.sqlite"
    test ! -e "$sandbox/source.sqlite-journal"
    for sidecar in -journal -wal -shm; do
        touch "$sandbox/source.sqlite$sidecar"
        if "$binary" inspect-programming-journal --input "$sandbox/source.sqlite" > "$sandbox/refused.json"; then exit 1; fi
        test ! -s "$sandbox/refused.json"
        rm "$sandbox/source.sqlite$sidecar"
    done
    if "$binary" inspect-programming-journal --input "$sandbox/absent.sqlite" > "$sandbox/refused.json"; then exit 1; fi
    test ! -s "$sandbox/refused.json" && test ! -e "$sandbox/absent.sqlite"
    printf 'not SQLite\n' > "$sandbox/malformed.sqlite"
    if "$binary" inspect-programming-journal --input "$sandbox/malformed.sqlite" > "$sandbox/refused.json"; then exit 1; fi
    test ! -s "$sandbox/refused.json"
    cmp "$sandbox/source.sqlite" "$sandbox/original.sqlite"
)
echo "Native programming journal read-only CLI checks passed"

# Recovery CLI admission and failure publication, entirely offline.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    case "$binary" in
        /*) native="$binary" ;;
        *) native="$(pwd)/$binary" ;;
    esac
    cd "$workspace"
    reject_recovery() {
        status=0
        "$native" "$@" > failure.stdout 2> failure.stderr || status=$?
        test "$status" -eq 2
    }
    printf 'invalid journal\n' > journal.tsv
    reject_recovery verify-recovery --platform android --journal journal.tsv --family E39 \
        --controller ECM --firmware OS-A --vin 1G1FA1RXXR0123456 --output negative.json
    test -s negative.json
    grep -q '"verified":false' negative.json
    grep -q '"restore_authorized":false' negative.json
    cmp negative.json failure.stdout
    cp negative.json previous.json
    reject_recovery verify-recovery --platform android --journal journal.tsv --family E39 \
        --controller ECM --firmware OS-A --vin 1G1FA1RXXR0123456 --output negative.json
    cmp negative.json previous.json
    reject_recovery verify-recovery --platform android --journal missing.tsv --family E39 \
        --controller ECM --firmware OS-A --vin 1G1FA1RXXR0123456 --output ./missing.tsv
    test ! -e missing.tsv
    mkdir journal.tsv.blocks
    reject_recovery verify-recovery --platform windows --journal journal.tsv --output journal.tsv.blocks/report.json
    test ! -e journal.tsv.blocks/report.json
    ln -s journal.tsv.blocks alias
    reject_recovery verify-recovery --platform windows --journal journal.tsv --output alias/report.json
    test ! -e journal.tsv.blocks/report.json
    reject_recovery verify-recovery-history --platform windows --journal journal.tsv --output history.json
    test ! -e history.json
    reject_recovery verify-recovery-history --platform windows --journal journal.tsv --journal ./journal.tsv --output history.json
    test ! -e history.json
    reject_recovery verify-recovery-report --report negative.json --journal journal.tsv --output proof.json
    test ! -e proof.json
    reject_recovery verify-recovery-history-report --platform windows --journal journal.tsv --journal missing.tsv --report negative.json --output proof.json
    test ! -e proof.json
    reject_recovery verify-recovery --platform windows --journal journal.tsv --family E39 --output invalid.json
    test ! -e invalid.json
    "$native" verify-recovery-history-report --help | grep -q 'verify-recovery-history-report'
    grep -qx 'invalid journal' journal.tsv
)
echo "Native recovery CLI admission and negative report checks passed"

# CU/1 compatibility and transport-retirement contract. No physical device.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    case "$binary" in
        /*) native="$binary" ;;
        *) native="$(pwd)/$binary" ;;
    esac
    cd "$workspace"
    umask 077
    dd if=/dev/zero of=credential bs=32 count=1 2>/dev/null
    base_args='--port /dev/ttyACM999 --key-file credential --tx 0x7E0 --rx 0x7E8 --capture raw.cj --output report.json'
    "$native" record-j1979-capture --help | grep -q 'record-j1979-capture'
    for pair in './credential:report.json' 'raw.cj:./raw.cj'; do
        capture=${pair%%:*}
        report=${pair#*:}
        status=0
        "$native" record-j1979-capture --port /dev/ttyACM999 --key-file credential --tx 0x7E0 --rx 0x7E8 --capture "$capture" --output "$report" --vehicle Camaro --ecu ECM --connector USB </dev/null > transcript 2>&1 || status=$?
        test "$status" -eq 2
        grep -q 'paths must differ' transcript
        test ! -e raw.cj
        test ! -e report.json
    done
    test "$(wc -c < credential)" -eq 32

    for invalid in missing-label missing-vin-format functional-address; do
        status=0
        case "$invalid" in
            missing-label) "$native" record-j1979-capture $base_args --vehicle Camaro --ecu ECM </dev/null > transcript 2>&1 || status=$? ;;
            missing-vin-format) "$native" record-j1979-capture $base_args --vehicle Camaro --ecu ECM --connector USB --vin INVALID </dev/null > transcript 2>&1 || status=$? ;;
            functional-address) "$native" record-j1979-capture --port /dev/ttyACM999 --key-file credential --tx 0x7DF --rx 0x7E8 --capture raw.cj --output report.json --vehicle Camaro --ecu ECM --connector USB </dev/null > transcript 2>&1 || status=$? ;;
        esac
        test "$status" -eq 2
        grep -q 'requires explicit physical profile' transcript
        test ! -e raw.cj
        test ! -e report.json
    done
    status=0
    "$native" record-j1979-capture $base_args --vehicle Camaro --ecu ECM --connector USB </dev/null > transcript 2>&1 || status=$?
    test "$status" -eq 2
    grep -q 'Local interactive confirmation required' transcript
    test ! -e raw.cj
    test ! -e report.json
    if command -v script >/dev/null 2>&1 && test ! -e /dev/ttyACM999 && test ! -L /dev/ttyACM999; then
        export native
        command='"$native" record-j1979-capture --port /dev/ttyACM999 --key-file credential --tx 2016 --rx 0x7E8 --capture raw.cj --output report.json --vehicle Camaro --ecu ECM --connector USB --vin " 2g1fa1e30d7654321 "'
        printf 'existing report\n' > report.json
        cp report.json original
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        cmp original report.json
        test ! -e raw.cj
        rm report.json
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        test -f raw.cj
        test ! -s raw.cj
        grep -q '"schema":"camarodiag-functional-j1979-embedded-evidence-v1"' report.json
        grep -q '"source":"LIVE_USB_CU1"' report.json
        grep -q '"declared_vin":"2G1FA1E30D7654321"' report.json
        grep -q '"vin_match":"UNVERIFIED"' report.json
        grep -q '"capture_integrity_verified":false' report.json
        grep -q '"device_credential_authenticated":false' report.json
        grep -q '"client_proof_sent":false' report.json
        grep -q '"raw_capture_name":"raw.cj"' report.json
        grep -q '"raw_capture_digest_available":true' report.json
        grep -q '"transport_capture_digest_matches":true' report.json
        grep -q '"capture_sha256":"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"' report.json
        status=0
        "$native" verify-j1979-capture --capture raw.cj --report report.json --output proof.json </dev/null > transcript 2>&1 || status=$?
        test "$status" -eq 2
        test -s proof.json
        grep -q '"verified":false' proof.json
        grep -q '"report_consistent":true' proof.json
        cp report.json original
        if printf 'yes\n' | script -q -e -c "$command" /dev/null > transcript 2>&1; then exit 1; fi
        cmp original report.json
        test ! -s raw.cj
    else
        echo "CU/1 absent-device TTY regression skipped: prerequisite missing" >&2
    fi
)
echo "Native CU/1 historical live CLI and failed evidence checks passed"


# Native public USB discovery CLI. No existing serial device is opened.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    "$binary" discover-connector --help > "$workspace/help"
    grep -q 'Enumeration never opens serial devices' "$workspace/help"
    grep -q 'No account, key or ECU access' "$workspace/help"
    discovery_reject(){
        status=0
        "$binary" "$@" > "$workspace/stdout" 2> "$workspace/stderr" || status=$?
        test "$status" -eq 2
        grep -q 'CONNECTOR DISCOVERY ERROR:' "$workspace/stderr"
        test ! -s "$workspace/stdout"
    }
    discovery_reject discover-connector
    discovery_reject discover-connector --port /dev/null verify
    discovery_reject discover-connector --port /dev/ttyACM0 ping --binary
    discovery_reject discover-connector --list-ports --port /dev/ttyUSB0
    discovery_reject --list-ports verify
    discovery_reject --port /dev/ttyUSB0 --port /dev/ttyUSB1 verify
    if test ! -e /dev/ttyACM999 && test ! -L /dev/ttyACM999; then
        discovery_reject discover-connector --port /dev/ttyACM999 verify
        grep -q 'CDC_OPEN_FAILED' "$workspace/stderr"
        discovery_reject --port /dev/ttyACM999 verify --binary
        grep -q 'CDC_OPEN_FAILED' "$workspace/stderr"
    fi
)
echo "Native public USB discovery CLI admission checks passed"


# Native DoIP discovery admission. No real network request is necessary.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    "$binary" doip --help > "$workspace/help"
    grep -q 'UDP discovery, status and power' "$workspace/help"
    "$binary" doip --fr --help > "$workspace/help"
    grep -q 'découverte UDP' "$workspace/help"
    refuse_doip(){
        status=0
        "$binary" doip "$@" > "$workspace/stdout" 2> "$workspace/stderr" || status=$?
        test "$status" -eq 2
        grep -q '^DoIP:' "$workspace/stderr"
        test ! -s "$workspace/stdout"
    }
    refuse_doip discover
    refuse_doip --host localhost discover
    refuse_doip --host 0.0.0.0 discover
    refuse_doip --host fe80::1 discover
    refuse_doip --host 127.0.0.1 --listen discover
    refuse_doip --listen --broadcast-ip 127.0.0.1 discover
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --eid 010203040506 discover
    refuse_doip --host 127.0.0.1 --eid 000000000000 status
    refuse_doip --host 127.0.0.1 --timeout 0.099 discover
    refuse_doip --host 127.0.0.1 --timeout 30.001 discover
    refuse_doip --host 127.0.0.1 --timeout nan discover
    refuse_doip --host 127.0.0.1 --host 127.0.0.2 discover
    refuse_doip --host 127.0.0.1 --tcp discover
    refuse_doip --host 127.0.0.1 --tester 0E00 discover
    refuse_doip --host 127.0.0.1 --listen-host 127.0.0.1 discover
    refuse_doip --multicast-ipv6-ifindex 0 discover
    refuse_doip --host 127.0.0.1 did --did F190
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 0E00 vin
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 --p2-ms 1000 --p2-star-ms 500 vin
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 --tcp --ca-file "$workspace/missing.pem" vin
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 --ca-file "$workspace/missing.pem" vin
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 obd-did --did F190
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 obd-dids --layout F190:17,F40D:1
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 dids --layout F40D:1,F40D:1
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 --routing-oem-data ABCD vin
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 --client-key "$workspace/missing.pem" vin
    refuse_doip --host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00 --ecu 1234 --ca-file "$workspace/missing.pem" --trace-file "$workspace/missing.pem" vin
    test ! -e "$workspace/missing.pem"
    # Routed DTC, monitor and inventory options rejected before network activity.
    scope="--host 127.0.0.1 --vin 1G1FA1RXXR0123456 --tester 0E00"
    refuse_doip $scope --ecu 1234 monitor --did F40D --samples 0
    refuse_doip $scope --ecu 1234 monitor --did F40D --samples 3601
    refuse_doip $scope --ecu 1234 monitor --did F40D --interval 0.249
    refuse_doip $scope --ecu 1234 monitor --did F40D --interval 60.001
    refuse_doip $scope --ecu 1234 obd-monitor --did F190
    refuse_doip $scope --ecu 1234 monitor-dids --layout F40D:4096,F40C:1
    refuse_doip $scope --ecu 1234 did --did F40D --samples 1
    refuse_doip $scope --ecu 1234 snapshot --dtc 123456 --record 00
    refuse_doip $scope --ecu 1234 snapshot-decoded --dtc 123456 --record 01
    refuse_doip $scope --ecu 1234 extended-decoded --dtc 123456 --record 01 --record-lengths 02:2
    refuse_doip $scope --ecu 1234 stored-record --record FF
    refuse_doip $scope --ecu 1234 stored-records
    refuse_doip $scope --ecu 1234 memory-dtcs --memory 01
    refuse_doip $scope --ecu 1234 severity-dtcs --mask FF
    refuse_doip $scope --ecu 1234 obd-wwh-readiness
    refuse_doip $scope --ecu 1234 extended-record-data --record 01 --size 4091
    refuse_doip $scope --ecu 1234 ecu-inventory --ecus 1234,1235
    refuse_doip $scope ecu-inventory --ecus 1234,1234
    refuse_doip $scope ecu-inventory --ecus 1234,0E00
    refuse_doip $scope obd-ecu-inventory
    refuse_doip $scope --ecu 1234 dtcs --record 01
    # Profile must be admitted before any discovery, and destinations must
    # not alias evidence, credentials or other output.
    cat > "$workspace/profile.json" <<'CD_DOIP_SCOPE'
{"vin":"1G1FA1RXXR0123456","gateway":"1234","tester":"0E00","ecu":"1235","identityDid":"F187","identityHex":"2A","startAddress":"100","lengthBytes":257,"blockSize":256,"region":"CALIBRATION"}
CD_DOIP_SCOPE
    refuse_doip --host 127.0.0.1 backup --profile "$workspace/absent.json" --output "$workspace/backup.zip"
    refuse_doip --host 127.0.0.1 backup --profile "$workspace/profile.json"
    refuse_doip --host 127.0.0.1 --ecu 1236 backup --profile "$workspace/profile.json" --output "$workspace/backup.zip"
    refuse_doip --host 127.0.0.1 --trace-file "$workspace/backup.zip" backup --profile "$workspace/profile.json" --output "$workspace/backup.zip"
    refuse_doip --host 127.0.0.1 backup --profile "$workspace/profile.json" --output "$workspace/profile.json"
    refuse_doip --host 127.0.0.1 backup --profile "$workspace/profile.json" --output "$workspace/absent/backup.zip"
    test ! -e "$workspace/backup.zip"
    # A pipe is not interactive consent, even with both exact tokens.
    status=0
    printf 'OK\nYES\n' | "$binary" doip $scope --ecu 1234 sequence --commands '22F190' > "$workspace/stdout" 2> "$workspace/stderr" || status=$?
    test "$status" -eq 2
    grep -q 'Interactive terminal required' "$workspace/stderr"
    test ! -s "$workspace/stdout"
    refuse_doip $scope --ecu 1234 sequence
    refuse_doip $scope --ecu 1234 did --did F190 --commands 22F190
    refuse_doip $scope --ecu 1234 sequence --commands '22F190;'



    printf 'retain original\n' > "$workspace/trace.jsonl"
    refuse_doip --host 127.0.0.1 --trace-file "$workspace/trace.jsonl" discover
    grep -qx 'retain original' "$workspace/trace.jsonl"
    ln -s "$workspace/trace.jsonl" "$workspace/linked.jsonl"
    refuse_doip --host 127.0.0.1 --trace-file "$workspace/linked.jsonl" discover
    grep -qx 'retain original' "$workspace/trace.jsonl"
)
echo "Native DoIP network admission and exclusive trace checks passed"


# Native Mode 04/08 independent pre-command export: no vehicle access.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    mkdir -m 700 "$workspace/journal"
    reject_maintenance(){
        expected=$1; shift
        status=0
        printf 'AUTHORIZE MAINTENANCE\n' | "$binary" "$@" > "$workspace/stdout" 2> "$workspace/stderr" || status=$?
        test "$status" -eq 2
        grep -q "$expected" "$workspace/stderr"
        test ! -s "$workspace/stdout"
    }
    for operation in clear evap; do
        set -- --j1979-maintenance-can --operation "$operation" --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --budget-ms 60000 --journal-directory "$workspace/journal" --journal-name session.cm --output "$workspace/report.json" --confirm-physical-channel --acknowledge-maintenance-warning
        reject_maintenance 'Interactive local approval required' "$@" --baseline-output "$workspace/baseline.json"
        reject_maintenance 'Separate new baseline export required' "$@" --baseline-output "$workspace/report.json"
        reject_maintenance 'Separate new baseline export required' "$@" --baseline-output "$workspace/journal/../report.json"
        reject_maintenance 'Separate new baseline export required' "$@" --baseline-output "$workspace/journal/session.cm"
        reject_maintenance 'Separate new baseline export required' "$@" --baseline-output "$workspace/journal/RECOVERY_REQUIRED"
        reject_maintenance 'Dedicated primary ECM' "$@" --baseline-output "$workspace/baseline.json" --baseline-output "$workspace/other.json"
        printf 'original\n' > "$workspace/existing.json"
        ln -s "$workspace/absent.json" "$workspace/link.json"
        reject_maintenance 'Separate new baseline export required' "$@" --baseline-output "$workspace/existing.json"
        reject_maintenance 'Separate new baseline export required' "$@" --baseline-output "$workspace/link.json"
        grep -qx original "$workspace/existing.json"
        rm "$workspace/existing.json" "$workspace/link.json"
        test ! -e "$workspace/report.json"
        test ! -e "$workspace/baseline.json"
        test ! -e "$workspace/journal/session.cm"
        test ! -e "$workspace/journal/RECOVERY_REQUIRED"
    done
    set -- --j1979-elm-can-maintenance --operation clear --profile 6 --port /dev/ttyUSB0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --budget-ms 60000 --journal-directory "$workspace/journal" --journal-name session.cm --output "$workspace/report.json" --confirm-physical-channel --acknowledge-maintenance-warning
    reject_maintenance 'Interactive local approval required' "$@" --baseline-output "$workspace/baseline.json"
    reject_maintenance 'Separate new baseline export required' "$@" --adapter-capture "$workspace/trace.ecr" --baseline-output "$workspace/trace.ecr"
    reject_maintenance 'Separate new baseline export required' "$@" --adapter-journal "$workspace/trace.ejr" --baseline-output "$workspace/trace.ejr"
    test ! -e "$workspace/report.json"
    test ! -e "$workspace/baseline.json"
    test ! -e "$workspace/trace.ecr"
    test ! -e "$workspace/trace.ejr"
)
echo "Native Mode 04/08 baseline export admission checks passed"


# Historical CM/1 compatibility, offline only.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    "$cm1_fixture_writer" --write-cli-fixtures "$workspace/complete.cm" "$workspace/prefix.cm"
    cp "$workspace/complete.cm" "$workspace/original.cm"
    vin=1G1FA1RXXR0123456
    "$binary" maintenance-journal inspect --journal "$workspace/complete.cm" --vin "$vin" --output "$workspace/report.json" > "$workspace/summary.json"
    grep -q '"record_consistency_verified":true' "$workspace/summary.json"
    grep -q '"terminal_present":true' "$workspace/summary.json"
    grep -q '"permits_automatic_retry":false' "$workspace/report.json"
    "$binary" maintenance-journal verify --journal "$workspace/complete.cm" --report "$workspace/report.json" --vin "$vin" --output "$workspace/proof.json" > "$workspace/verified-summary.json"
    cmp "$workspace/summary.json" "$workspace/verified-summary.json"
    grep -q '"schema":"camarodiag-j1979-native-maintenance-verification-v1"' "$workspace/proof.json"
    grep -q '"consistent":true' "$workspace/proof.json"
    rc=0
    "$binary" maintenance-journal inspect-prefix --journal "$workspace/prefix.cm" --vin "$vin" --output "$workspace/prefix.json" > "$workspace/prefix-summary.json" || rc=$?
    test "$rc" -eq 7
    grep -q '"prefix_integrity_verified":true' "$workspace/prefix-summary.json"
    grep -q '"recovery_required":true' "$workspace/prefix-summary.json"
    rc=0
    "$binary" maintenance-journal verify-prefix --journal "$workspace/prefix.cm" --report "$workspace/prefix.json" --vin "$vin" --output "$workspace/prefix-proof.json" > "$workspace/prefix-verified-summary.json" || rc=$?
    test "$rc" -eq 7
    cmp "$workspace/prefix-summary.json" "$workspace/prefix-verified-summary.json"
    reject_cm1(){
        rc=0
        "$binary" maintenance-journal "$@" > "$workspace/rejected" 2>/dev/null || rc=$?
        test "$rc" -eq 2
        test ! -s "$workspace/rejected"
    }
    reject_cm1 inspect --journal "$workspace/complete.cm" --vin "$vin" --output "$workspace/complete.cm"
    reject_cm1 inspect --journal "$workspace/complete.cm" --vin "$vin" --output "$workspace/report.json"
    reject_cm1 inspect --journal "$workspace/complete.cm" --vin 1FA6P8TH0L5100000 --output "$workspace/wrong.json"
    reject_cm1 inspect-prefix --journal "$workspace/complete.cm" --vin "$vin" --output "$workspace/not-prefix.json"
    sed 's/"permits_automatic_retry":false/"permits_automatic_retry":true/' "$workspace/report.json" > "$workspace/altered.json"
    reject_cm1 verify --journal "$workspace/complete.cm" --report "$workspace/altered.json" --vin "$vin" --output "$workspace/altered-proof.json"
    sed 's/"unverified_trailing_bytes":17/"unverified_trailing_bytes":0/' "$workspace/prefix.json" > "$workspace/altered-prefix.json"
    reject_cm1 verify-prefix --journal "$workspace/prefix.cm" --report "$workspace/altered-prefix.json" --vin "$vin" --output "$workspace/altered-prefix-proof.json"
    cmp "$workspace/complete.cm" "$workspace/original.cm"
    for action in capture archive; do
        rc=0
        printf 'OK\nYES\n' | "$binary" maintenance-journal "$action" --operation clear --port /dev/null --key-file "$workspace/no-key" --vin "$vin" --tx 7E0 --rx 7E8 --journal "$workspace/new.cm" --output "$workspace/new.json" > "$workspace/rejected" 2> "$workspace/error" || rc=$?
        test "$rc" -eq 2
        grep -q 'Interactive local approval required' "$workspace/error"
        test ! -e "$workspace/new.cm"
        test ! -e "$workspace/new.json"
    done
)
echo "Native historical CM/1 CLI checks passed"


# Python Mode 04/08 console-entry compatibility: parser, aliases and
# consent only. Never open a CAN socket or create a recovery journal here.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    real_binary=$(realpath "$binary")
    reject(){
        expected=$1; shift
        status=0
        printf 'OK\nYES\n' | "$@" > "$workspace/stdout" 2> "$workspace/stderr" || status=$?
        test "$status" -eq 2
        grep -q "$expected" "$workspace/stderr"
        test ! -s "$workspace/stdout"
    }
    for operation in clear evap; do
        alias="$workspace/camarodiagconnectors-j1979-$operation"
        ln -s "$real_binary" "$alias"
        "$alias" --help > "$workspace/help"
        grep -q -- '--interface CAN --tx ID --rx ID --vin VIN --output' "$workspace/help"
        grep -q 'Interactive OK then YES/OUI' "$workspace/help"
        "$binary" "j1979-$operation" -h > "$workspace/help"
        grep -q 'Native report schema' "$workspace/help"
        set -- --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$workspace/report.json"
        reject 'Interactive local approval required' "$alias" "$@"
        reject 'Interactive local approval required' "$binary" "j1979-$operation" "$@" --fr
        reject 'Unexpected or duplicate' "$alias" "$@" --interface can1
        reject 'Invalid or duplicate VIN' "$alias" "$@" --vin 1G1FA1RXXR0123456
        reject 'Duplicate language' "$alias" "$@" --fr --fr
        reject 'Unexpected or duplicate' "$alias" "$@" --yes YES
        reject 'Primary physical ECM' "$alias" --interface can0 --tx 7E0 --rx 7E9 --vin 1G1FA1RXXR0123456 --output "$workspace/report.json"
        reject 'Primary physical ECM' "$alias" --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$workspace/report.json"
        reject 'Interactive local approval required' "$alias" --interface can0 --tx 18DA10F1 --rx 18DAF110 --vin 1G1FA1RXXR0123456 --output "$workspace/report.json"
        reject 'Report must be distinct' "$alias" --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$workspace/.camarodiag-maintenance"
        printf 'original\n' > "$workspace/report.json"
        reject 'New report, baseline and maintenance directory required' "$alias" "$@"
        grep -qx original "$workspace/report.json"
        rm "$workspace/report.json"
        ln -s "$workspace/missing" "$workspace/report.json"
        reject 'New report, baseline and maintenance directory required' "$alias" "$@"
        rm "$workspace/report.json"
        mkdir -m 700 "$workspace/.camarodiag-maintenance"
        printf 'unresolved\n' > "$workspace/.camarodiag-maintenance/RECOVERY_REQUIRED"
        reject 'review existing recovery evidence' "$alias" "$@"
        grep -qx unresolved "$workspace/.camarodiag-maintenance/RECOVERY_REQUIRED"
        rm "$workspace/.camarodiag-maintenance/RECOVERY_REQUIRED"
        rmdir "$workspace/.camarodiag-maintenance"
        if command -v script >/dev/null 2>&1; then
            # Explicit refusal at the second prompt, despite first approval.
            status=0
            printf 'OK\nNO\n' | script -qec "'$alias' --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output '$workspace/report.json'" /dev/null > "$workspace/tty" 2>&1 || status=$?
            test "$status" -eq 2
            grep -q 'Consent refused' "$workspace/tty"
        fi
        test ! -e "$workspace/report.json"
        test ! -e "$workspace/report.json.baseline.json"
        test ! -e "$workspace/.camarodiag-maintenance"
    done
    printf 'original baseline\n' > "$workspace/report.json.baseline.json"
    reject 'New report, baseline and maintenance directory required' "$workspace/camarodiagconnectors-j1979-clear" --interface can0 --tx 7E0 --rx 7E8 --vin 1G1FA1RXXR0123456 --output "$workspace/report.json"
    grep -qx 'original baseline' "$workspace/report.json.baseline.json"
)
echo "Native historical Mode 04/08 console entry and consent checks passed"


# All historical CU/3 / CL/1 actions now dispatch through the installed
# C++20 binary. Exercise the exact named arguments, raw evidence and verdicts.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    alias="$workspace/camarodiagconnectors-j1979-live-native"
    ln -s "$(realpath "$binary")" "$alias"
    vin=1G1FA1RXXR0123456
    "$alias" --help > "$workspace/help"
    grep -q 'inspect|inspect-prefix|export-csv' "$workspace/help"
    "$binary" live-native --help > "$workspace/help"
    grep -q 'verify|verify-prefix' "$workspace/help"
    for kind in complete incomplete prefix bad-crc; do
        "$cl1_catalogue_fixture_writer" --write-live-cli-fixture "$kind" "$workspace/$kind.cl"
    done
    run_status(){
        wanted=$1;shift
        status=0
        "$@" > "$workspace/stdout" 2> "$workspace/stderr" || status=$?
        test "$status" -eq "$wanted"
    }
    run_status 0 "$alias" inspect --capture "$workspace/complete.cl" --vin "$vin" --output "$workspace/report.json"
    grep -q '"verified":true' "$workspace/stdout"
    grep -q '"execution_completed":true' "$workspace/stdout"
    grep -q '"schema":"camarodiag-functional-j1979-native-live-v1"' "$workspace/report.json"
    grep -q '"device_credential_authenticated":false' "$workspace/report.json"
    run_status 0 "$binary" live-native verify --capture "$workspace/complete.cl" --report "$workspace/report.json" --vin "$vin" --output "$workspace/proof.json"
    grep -q '"consistent":true' "$workspace/proof.json"
    grep -q '"credential_independently_verified":false' "$workspace/proof.json"
    run_status 0 "$alias" export-csv --capture "$workspace/complete.cl" --vin "$vin" --output "$workspace/live.csv"
    grep -q 'cycle,pid_hex,elapsed_ms,status,response_hex,request_can_id,response_can_id,vin,source_completed' "$workspace/live.csv"
    grep -q 'RAW,410550' "$workspace/live.csv"
    run_status 7 "$alias" inspect --capture "$workspace/incomplete.cl" --vin "$vin" --output "$workspace/incomplete.json"
    grep -q '"execution_completed":false' "$workspace/stdout"
    run_status 7 "$alias" verify --capture "$workspace/incomplete.cl" --vin "$vin" --report "$workspace/incomplete.json" --output "$workspace/incomplete-proof.json"
    run_status 7 "$alias" export-csv --capture "$workspace/incomplete.cl" --vin "$vin" --output "$workspace/incomplete.csv"
    grep -q 'TIMEOUT,' "$workspace/incomplete.csv"
    run_status 7 "$alias" inspect-prefix --capture "$workspace/prefix.cl" --vin "$vin" --output "$workspace/prefix.json"
    grep -q '"prefix_integrity_verified":true' "$workspace/stdout"
    grep -q '"execution_completed":false' "$workspace/stdout"
    run_status 7 "$alias" verify-prefix --capture "$workspace/prefix.cl" --vin "$vin" --report "$workspace/prefix.json" --output "$workspace/prefix-proof.json"
    grep -q '"terminal_present":false' "$workspace/prefix-proof.json"
    grep -q '"complete_records":' "$workspace/stdout"
    grep -q '"replayed":' "$workspace/prefix-proof.json"
    cp "$workspace/prefix.cl" "$workspace/prefix-changed.cl"
    printf 'CL' >> "$workspace/prefix-changed.cl"
    run_status 2 "$alias" verify-prefix --capture "$workspace/prefix-changed.cl" --report "$workspace/prefix.json" --vin "$vin" --output "$workspace/rejected.json"
    run_status 2 "$alias" inspect --capture "$workspace/prefix.cl" --vin "$vin" --output "$workspace/failed.json"
    grep -q '"capture_integrity_verified":false' "$workspace/failed.json"
    grep -q '"result":null' "$workspace/failed.json"
    grep -q '"verified":false' "$workspace/stdout"
    run_status 2 "$alias" verify --capture "$workspace/prefix.cl" --vin "$vin" --report "$workspace/failed.json" --output "$workspace/failed-proof.json"
    grep -q '"consistent":true' "$workspace/failed-proof.json"
    grep -q '"verified":false' "$workspace/failed-proof.json"
    run_status 2 "$alias" inspect-prefix --capture "$workspace/complete.cl" --vin "$vin" --output "$workspace/rejected.json"
    run_status 2 "$alias" inspect --capture "$workspace/bad-crc.cl" --vin "$vin" --output "$workspace/corrupt.json"
    grep -q '"capture_integrity_verified":false' "$workspace/corrupt.json"
    grep -q '"summary":null' "$workspace/corrupt.json"
    run_status 2 "$alias" verify --capture "$workspace/bad-crc.cl" --vin "$vin" --report "$workspace/corrupt.json" --output "$workspace/corrupt-proof.json"
    grep -q '"consistent":true' "$workspace/corrupt-proof.json"
    grep -q '"execution_completed":false' "$workspace/corrupt-proof.json"
    run_status 2 "$alias" inspect --capture "$workspace/complete.cl" --vin 2G1FA1RXXR0123456 --output "$workspace/rejected.json"
    sed 's/"device_credential_authenticated":false/"device_credential_authenticated":true/' "$workspace/report.json" > "$workspace/forged.json"
    run_status 2 "$alias" verify --capture "$workspace/complete.cl" --report "$workspace/forged.json" --vin "$vin" --output "$workspace/rejected.json"
    cp "$workspace/report.json" "$workspace/original.json"
    run_status 2 "$alias" inspect --capture "$workspace/complete.cl" --vin "$vin" --output "$workspace/report.json"
    cmp "$workspace/original.json" "$workspace/report.json"
    run_status 2 "$alias" inspect --capture "$workspace/complete.cl" --vin "$vin" --output "$workspace/complete.cl"
    ln -s "$workspace/missing" "$workspace/link.json"
    run_status 2 "$alias" inspect --capture "$workspace/complete.cl" --vin "$vin" --output "$workspace/link.json"
    run_status 2 "$alias" inspect --capture "$workspace/complete.cl" --vin "$vin" --vin "$vin" --output "$workspace/rejected.json"
    run_status 2 "$alias" capture --port /dev/ttyACM0 --key-file "$workspace/key" --tx 7E0 --rx 7E8 --vin "$vin" --pid 0C --capture "$workspace/new.cl" --output "$workspace/new.json" --confirm-physical-channel </dev/null
    grep -q 'local interactive operator' "$workspace/stderr"
    run_status 2 "$alias" capture --port /dev/ttyACM0 --key-file "$workspace/key" --tx 7E0 --rx 7E8 --vin "$vin" --pid C --capture "$workspace/new.cl" --output "$workspace/new.json" --confirm-physical-channel </dev/null
    grep -q 'exactly two hexadecimal' "$workspace/stderr"
    test ! -e "$workspace/rejected.json"
    test ! -e "$workspace/new.cl"
    test ! -e "$workspace/new.json"
)
echo "Native CU/3 historical CLI, offline replay, CSV and consent checks passed"


# Compatibility console for the existing functional legacy mutation engine.
# No test transmits to a vehicle. The only approved interactive run names a
# missing adapter in a private temporary directory.
(
    workspace=$(mktemp -d)
    trap 'rm -rf "$workspace"' EXIT HUP INT TERM
    native=$(realpath "$binary")
    alias="$workspace/camarodiagconnectors-j1979-legacy-mutation"
    ln -s "$native" "$alias"
    "$alias" --help > "$workspace/help"
    grep -q 'OK then YES/OUI' "$workspace/help"
    grep -q 'intent.json' "$workspace/help"
    "$native" legacy-mutation --help > "$workspace/help"
    grep -q 'sources HH,HH' "$workspace/help"
    reject(){
        expected=$1;shift
        rc=0
        "$@" </dev/null > "$workspace/stdout" 2> "$workspace/stderr" || rc=$?
        test "$rc" -eq 2
        grep -q "$expected" "$workspace/stderr"
    }
    vin=1G1YY22G965109876
    for proto in 1 2 3 4 5; do
        for op in clear evap; do
            reject 'Interactive local consent required' "$alias" --port "$workspace/absent" --protocol "$proto" --operation "$op" --vin "$vin" --engine-source 10 --sources '10, 20' --output "$workspace/report.json" --confirm-dedicated-adapter
        done
    done
    set -- --port "$workspace/absent" --protocol 2 --operation clear --vin "$vin" --engine-source 10 --sources 10,20 --output "$workspace/report.json" --confirm-dedicated-adapter
    reject 'Unexpected or duplicate' "$alias" "$@" --operation evap
    reject 'Unexpected or duplicate' "$alias" "$@" --sources 10,20
    reject 'Duplicate language' "$alias" "$@" --fr --fr
    reject 'Duplicate dedicated' "$alias" "$@" --confirm-dedicated-adapter
    for sources in 10,10 10,F1 10,FF 10,00 10, 10,,20 10,2 10,GG; do
        reject 'source' "$alias" --port "$workspace/absent" --protocol 2 --operation clear --vin "$vin" --engine-source 10 --sources "$sources" --output "$workspace/report.json" --confirm-dedicated-adapter
    done
    reject 'Documented VIN' "$alias" --port "$workspace/absent" --protocol 2 --operation clear --vin "$vin" --engine-source 11 --sources 10,20 --output "$workspace/report.json" --confirm-dedicated-adapter
    test ! -e "$workspace/report.json"
    test ! -e "$workspace/report.json.baseline.json"
    test ! -e "$workspace/report.json.intent.json"
    if command -v script >/dev/null 2>&1; then
        command_line="'$alias' --port '$workspace/absent' --protocol 2 --operation clear --vin '$vin' --engine-source 10 --sources 10,20 --output '$workspace/report.json' --confirm-dedicated-adapter"
        rc=0
        printf 'OK\nNO\n' | script -qec "$command_line" /dev/null > "$workspace/tty" 2>&1 || rc=$?
        test "$rc" -eq 2
        grep -q 'Consent refused' "$workspace/tty"
        test ! -e "$workspace/report.json"
        rc=0
        printf 'OK\nNON\n' | script -qec "$command_line --fr" /dev/null > "$workspace/tty" 2>&1 || rc=$?
        test "$rc" -eq 2
        grep -q 'OUI/NON' "$workspace/tty"
        test ! -e "$workspace/report.json"
        for suffix in '' .baseline.json .intent.json; do
            printf 'retained\n' > "$workspace/report.json$suffix"
            rc=0
            printf 'OK\nYES\n' | script -qec "$command_line" /dev/null > "$workspace/tty" 2>&1 || rc=$?
            test "$rc" -eq 2
            grep -q 'New maintenance report, baseline and intent required' "$workspace/tty"
            grep -qx retained "$workspace/report.json$suffix"
            rm "$workspace/report.json$suffix"
        done
        ln -s "$workspace/nonexistent" "$workspace/report.json.intent.json"
        rc=0
        printf 'OK\nYES\n' | script -qec "$command_line" /dev/null > "$workspace/tty" 2>&1 || rc=$?
        test "$rc" -eq 2
        grep -q 'New maintenance report, baseline and intent required' "$workspace/tty"
        test -L "$workspace/report.json.intent.json"
        rm "$workspace/report.json.intent.json"
        rc=0
        printf 'OK\nYES\n' | script -qec "$command_line" /dev/null > "$workspace/tty" 2>&1 || rc=$?
        test "$rc" -eq 2
        grep -q '"outcome":"NOT_TESTED"' "$workspace/report.json"
        grep -q '"command_attempted":false' "$workspace/report.json"
        grep -q '"baud":38400' "$workspace/report.json"
        grep -q '"variant":2' "$workspace/report.json"
        test ! -s "$workspace/report.json.baseline.json"
        test ! -s "$workspace/report.json.intent.json"
    fi
    "$native_legacy_mutation_fixture_writer" --write-native-cli-fixture "$workspace/final.json" "$workspace/base.json" "$workspace/intent.json"
    "$native" verify-legacy-mutation --report "$workspace/final.json" --baseline "$workspace/base.json" --intent "$workspace/intent.json" --vin "$vin" --output "$workspace/proof.json" > "$workspace/stdout"
    cmp "$workspace/proof.json" "$workspace/stdout"
    grep -q '"baseline_correlated":true' "$workspace/proof.json"
    grep -q '"intent_correlated":true' "$workspace/proof.json"
    grep -q '"physical_vehicle_verified":false' "$workspace/proof.json"
    grep -q '"permits_automatic_retry":false' "$workspace/proof.json"
    reject 'Attempted maintenance requires both' "$native" verify-legacy-mutation --report "$workspace/final.json" --baseline "$workspace/base.json" --vin "$vin" --output "$workspace/rejected.json"
    reject 'Independent VIN required' "$native" verify-legacy-mutation --report "$workspace/final.json" --baseline "$workspace/base.json" --intent "$workspace/intent.json" --output "$workspace/rejected.json"
    reject 'differs from independent VIN' "$native" verify-legacy-mutation --report "$workspace/final.json" --baseline "$workspace/base.json" --intent "$workspace/intent.json" --vin 1G1YY22G965109877 --output "$workspace/rejected.json"
    sed 's/"baud":38400/"baud":115200/' "$workspace/intent.json" > "$workspace/changed.json"
    reject 'Host declarations\|host declarations' "$native" verify-legacy-mutation --report "$workspace/final.json" --baseline "$workspace/base.json" --intent "$workspace/changed.json" --vin "$vin" --output "$workspace/rejected.json"
    test ! -e "$workspace/rejected.json"
)
echo "Native legacy maintenance compatibility CLI, journal replay and consent cases passed"

# Standalone migrated decoder: no device access and no overwrite of evidence.
(
    work=$(mktemp -d)
    trap 'rm -rf "$work"' EXIT HUP INT TERM
    "$binary" --inspect-j1979-application 010C 410C1AF8 "$work/app.json"
    grep -q '"number":1726' "$work/app.json"
    grep -q '"historical_arithmetic_only":true' "$work/app.json"
    if "$binary" --inspect-j1979-application 010C 410C0000 "$work/app.json"; then exit 1; fi
    grep -q '"number":1726' "$work/app.json"
    if "$binary" --inspect-j1979-application 04 44 "$work/invalid.json"; then exit 1; fi
    test ! -e "$work/invalid.json"
)
