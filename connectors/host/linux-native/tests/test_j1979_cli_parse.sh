#!/bin/sh
# Parser-only integration tests for the shipped Linux native CLI.
# stdin is never a TTY: accepted arguments stop at operator confirmation,
# before any file, adapter, CAN socket or vehicle can be accessed.
set -eu
binary="${1:-./camarodiag-native}"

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
rejected "$@" --discover-vin --journal capture.scj
rejected "$@" --vin INVALID
rejected "$@" --discover-vin --tx 7DF              # duplicate TX identity

# Mandatory physical channel confirmation stays required in discovery mode.
rejected --j1979-can --interface can0 --tx 7E0 --rx 7E8 --output evidence.json --discover-vin

# No relaxation for live Mode 01, which still requires a VIN and PIDs.
set -- --j1979-live --interface can0 --tx 7E0 --rx 7E8 --output live.json --confirm-physical-channel --pid 0C
accepted "$@" --vin 1G1FA1RXXR0123456
rejected "$@" --discover-vin
rejected "$@"                                     # no reference VIN
rejected --j1979-live --interface can0 --tx 7E0 --rx 7E8 --output live.json --confirm-physical-channel --vin 1G1FA1RXXR0123456

echo "J1979 CLI VIN discovery option checks passed (no ECU access)"
