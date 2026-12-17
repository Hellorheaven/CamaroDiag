#!/usr/bin/env bash
# Private offline preparation. No flash write, network, or auto-start.
set -euo pipefail
umask 077
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# -ge 1 && $# -le 2 ]] || die 'Usage: bash prepare-renode.sh ORIGINAL_BIN [--launch]'
[[ $# -eq 1 || "$2" == --launch ]] || die 'Unknown option'
[[ -f "$1" ]] || die 'Original BIN not found'
command -v git >/dev/null || die 'git required for corpus identity'
command -v sha256sum >/dev/null || die 'sha256sum required'
base=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
[[ -f "$base/mpc5566-research.repl" ]] || die 'Missing platform'
# Controlled private path for Renode monitor syntax; no user path interpolation.
stage=$(mktemp -d /tmp/camarodiag-e39.XXXXXXXX)
trap 'rm -rf -- "$stage"' EXIT
cp -- "$1" "$stage/image.bin"
size=$(wc -c < "$stage/image.bin" | tr -d '[:space:]')
blob=$(git hash-object --no-filters -- "$stage/image.bin")
case "$blob:$size" in
  5feb09f8214929e82e19ee99d5ee0f7bb7dd084f:3145728) offset=0x0;;
  95cba02ae57bd07b805885b8cacc647f35ac6d2d:3145568|ee1d6a7a536003409b2c3bd52f83d325bf208a6a:3145568) offset=0xA0;;
  *) die 'Not one of the three exact OS12648907 corpus images; rejected';;
esac
cp -- "$base/mpc5566-research.repl" "$stage/platform.repl"
chmod 400 "$stage/image.bin" "$stage/platform.repl"
cat > "$stage/load.resc" <<EOF
mach create "CamaroDiag-E39-research"
machine LoadPlatformDescription @$stage/platform.repl
sysbus LoadBinary @$stage/image.bin $offset
EOF
digest=$(sha256sum "$stage/image.bin" | cut -d ' ' -f1)
printf 'OS cohort=12648907\nblob=%s\nsize=%s\nsha256=%s\nload_offset=%s\nstatus=PREPARED_NOT_BOOTED\n' "$blob" "$size" "$digest" "$offset" > "$stage/manifest.txt"
if [[ $# -eq 2 ]]; then
  command -v renode >/dev/null || die 'Install Renode separately; no emulator run'
  cat "$stage/manifest.txt"
  printf '%s\n' 'Machine will be loaded, not started. No CAN or GDB listener created.'
  renode --console --disable-gui "$stage/load.resc"
  # EXIT trap removes the private temporary source copy after Renode exits.
else
  cat "$stage/manifest.txt"
  printf 'Private staged session: %s\n' "$stage"
  printf 'Load manually: renode --console --disable-gui %s/load.resc\n' "$stage"
  printf 'Remove after use: rm -rf -- %s\n' "$stage"
  trap - EXIT
fi
