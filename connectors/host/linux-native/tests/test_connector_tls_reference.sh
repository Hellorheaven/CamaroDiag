#!/bin/sh
# Synthetic one-day fixture certificates; never production credentials.
set -eu
binary=$(realpath "$1")
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT HUP INT TERM
umask 077
cd "$tmp"
for name in host-ca device-ca foreign-ca; do
    openssl req -x509 -newkey rsa:2048 -nodes -days 1 \
        -subj "/CN=$name" -keyout "$name.key" -out "$name.crt" \
        -addext 'basicConstraints=critical,CA:TRUE' -addext 'keyUsage=critical,keyCertSign,cRLSign' >/dev/null 2>&1
done
for name in connector host second-host foreign; do
    case "$name" in
      connector) ca=device-ca; usage=serverAuth ;;
      foreign) ca=foreign-ca; usage=clientAuth ;;
      *) ca=host-ca; usage=clientAuth ;;
    esac
    openssl req -newkey rsa:2048 -nodes -subj "/CN=$name" -keyout "$name.key" -out "$name.csr" >/dev/null 2>&1
    printf 'basicConstraints=CA:FALSE\nextendedKeyUsage=%s\nkeyUsage=digitalSignature\nsubjectAltName=DNS:%s\n' "$usage" "$name" > "$name.ext"
    openssl x509 -req -in "$name.csr" -CA "$ca.crt" -CAkey "$ca.key" -CAcreateserial \
        -days 1 -extfile "$name.ext" -out "$name.crt" >/dev/null 2>&1
done
"$binary" "$tmp"
