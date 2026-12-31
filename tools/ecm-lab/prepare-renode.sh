#!/usr/bin/env bash
# Private offline preparation. No flash write, network, or auto-start.
set -euo pipefail
umask 077
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# -ge 1 && $# -le 2 ]] || die 'Usage: bash prepare-renode.sh ORIGINAL_BIN [--launch|--launch-step|--launch-flexcan-init]'
[[ $# -eq 1 || "$2" == --launch || "$2" == --launch-step || "$2" == --launch-flexcan-init ]] || die 'Unknown option'
[[ -f "$1" ]] || die 'Original BIN not found'
command -v git >/dev/null || die 'git required for corpus identity'
command -v sha256sum >/dev/null || die 'sha256sum required'
base=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
[[ -f "$base/mpc5566-research.repl" ]] || die 'Missing platform'
# Controlled private path for Renode monitor syntax; no user path interpolation.
stage=$(mktemp -d /tmp/camarodiag-e39.XXXXXXXX)
trap 'rm -rf -- "$stage"' EXIT
source_size=$(wc -c < "$1" | tr -d '[:space:]')
[[ "$source_size" == 3145728 || "$source_size" == 3145568 ]] || die 'Unexpected source size'
cp -- "$1" "$stage/image.bin"
size=$(wc -c < "$stage/image.bin" | tr -d '[:space:]')
blob=$(git -C "$stage" hash-object --no-filters -- "$stage/image.bin")
case "$blob:$size" in
  5feb09f8214929e82e19ee99d5ee0f7bb7dd084f:3145728|95b99765b75218a7799809b15d27c0e8e4c9090b:3145728) offset=0x0;;
  95cba02ae57bd07b805885b8cacc647f35ac6d2d:3145568|ee1d6a7a536003409b2c3bd52f83d325bf208a6a:3145568) offset=0xA0;;
  *) die 'Not an exact OS12648907 corpus or rechecked experimental original; rejected';;
esac
boot_candidate=unavailable
if [[ "$offset" == 0x0 ]]; then
  boot_id=$(od -An -v -tx1 -j 16385 -N 1 "$stage/image.bin" | tr -d '[:space:]')
  vector=$(od -An -v -tx1 -j 16388 -N 4 "$stage/image.bin" | tr -d '[:space:]')
  [[ "$boot_id" == 5a && "$vector" == 00004010 ]] || die 'Full-image boot evidence mismatch'
  boot_candidate=0x4010
fi
cp -- "$base/mpc5566-research.repl" "$stage/platform.repl"
chmod 400 "$stage/image.bin" "$stage/platform.repl"
cat > "$stage/load.resc" <<EOF
mach create "CamaroDiag-E39-research"
machine LoadPlatformDescription @$stage/platform.repl
sysbus LoadBinary @$stage/image.bin $offset
EOF
digest=$(sha256sum "$stage/image.bin" | cut -d ' ' -f1)
printf 'OS cohort=12648907\nblob=%s\nsize=%s\nsha256=%s\nload_offset=%s\nstatus=PREPARED_NOT_BOOTED\n' "$blob" "$size" "$digest" "$offset" > "$stage/manifest.txt"
printf 'boot_entry_candidate=%s\n' "$boot_candidate" >> "$stage/manifest.txt"
if [[ $# -eq 2 ]]; then
  command -v renode >/dev/null || die 'Install Renode separately; no emulator run'
  cat "$stage/manifest.txt"
  printf '%s\n' 'No CAN or GDB listener created.'
  if [[ "$2" == --launch-step ]]; then
    [[ "$boot_candidate" == 0x4010 ]] || die 'Single step requires the full verified image'
    cp -- "$stage/load.resc" "$stage/step.resc"
    cat >> "$stage/step.resc" <<'EOF'
sysbus.cpu PC 0x4010
sysbus.cpu ExecutionMode SingleStepBlocking
sysbus.cpu PC
sysbus.cpu Step
sysbus.cpu PC
EOF
    printf '%s\n' 'EXPERIMENT: one step from candidate entry, not BAM boot or ECU validation.'
    renode --console --disable-gui "$stage/step.resc"
  elif [[ "$2" == --launch-flexcan-init ]]; then
    # Stage only our reviewed model files. Do not execute the loaded firmware.
    cp -- "$base/Mpc5566FlexCan2Init.cs" "$stage/Mpc5566FlexCan2Init.cs"
    cp -- "$base/mpc5566-research.repl" "$stage/mpc5566-research.repl"
    cp -- "$base/mpc5566-flexcan2-init.repl" "$stage/flexcan-init.repl"
    cat > "$stage/flexcan-init.resc" <<EOF
mach create "CamaroDiag-E39-flexcan-init-research"
machine LoadPlatformDescription @$stage/flexcan-init.repl
sysbus LoadBinary @$stage/image.bin $offset
EOF
    printf '%s\n' 'EXPERIMENT: FlexCAN2 configuration subset only, loaded not started.'
    renode --console --disable-gui "$stage/flexcan-init.resc"
  else
    renode --console --disable-gui "$stage/load.resc"
  fi
  # EXIT trap removes the private temporary source copy after Renode exits.
else
  cat "$stage/manifest.txt"
  printf 'Private staged session: %s\n' "$stage"
  printf 'Load manually: renode --console --disable-gui %s/load.resc\n' "$stage"
  printf 'Remove after use: rm -rf -- %s\n' "$stage"
  trap - EXIT
fi
