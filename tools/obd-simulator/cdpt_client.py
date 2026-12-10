#!/usr/bin/env python3
"""CamaroDiag CDPT/1 virtual bench client. Not a native J2534 driver."""
import argparse
import ipaddress
import re
import socket
import sys

BENCH_NETWORKS = tuple(ipaddress.IPv4Network(n) for n in
                       ("127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16"))
HANDSHAKE = "OK CDPT/1 SYNTHETIC ISO15765"


def bench_address(value):
    try:
        addr = ipaddress.IPv4Address(value)
    except ipaddress.AddressValueError as exc:
        raise argparse.ArgumentTypeError("explicit IPv4 address required") from exc
    if not any(addr in network for network in BENCH_NETWORKS):
        raise argparse.ArgumentTypeError("use loopback or a trusted RFC1918 bench")
    return str(addr)


def pdu(value):
    value = value.upper()
    if not re.fullmatch(r"(?:[0-9A-F]{2}){1,32}", value):
        raise argparse.ArgumentTypeError("expected 1–32 complete hex bytes")
    return value


class Session:
    def __init__(self, sock):
        self.sock = sock
        self.pending = bytearray()

    def exchange(self, command):
        self.sock.sendall(command.encode("ascii") + b"\r")
        while b">" not in self.pending:
            chunk = self.sock.recv(512)
            if not chunk:
                raise ConnectionError("bench disconnected")
            self.pending.extend(chunk)
            if len(self.pending) > 1024:
                raise ValueError("invalid or oversized bench response")
        raw, _, rest = self.pending.partition(b">")
        if rest:
            raise ValueError("unexpected data after prompt")
        self.pending.clear()
        if not raw.endswith(b"\r") or b"\r" in raw[:-1]:
            raise ValueError("invalid CDPT/1 response framing")
        return raw[:-1].decode("ascii")

    def expect(self, command, expected="OK"):
        reply = self.exchange(command)
        if reply != expected:
            raise ValueError(f"{command}: {reply}")

    def read(self, allowed_ids):
        reply = self.exchange("READ")
        if reply == "ERR_BUFFER_EMPTY":
            return None
        match = re.fullmatch(r"OK ([0-9A-F]{8}) ((?:[0-9A-F]{2}){1,128})", reply)
        if not match or match[1] not in allowed_ids:
            raise ValueError(f"invalid CDPT/1 reply: {reply}")
        return match[1], match[2]


def parser():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--host", type=bench_address, default="127.0.0.1",
                   help="explicit loopback or private IPv4 address")
    p.add_argument("--port", type=int, default=35000)
    p.add_argument("--bits", type=int, choices=(11, 29), default=11)
    p.add_argument("--rate", type=int, choices=(250000, 500000), default=500000)
    p.add_argument("--target", choices=("functional", "ecm", "tcm"), default="functional")
    p.add_argument("--tcm", action="store_true", help="also accept the synthetic TCM")
    p.add_argument("--request", type=pdu, action="append", required=True,
                   help="hex PDU; repeat for several requests (no automatic retry)")
    p.add_argument("--timeout", type=float, default=12.0, help="socket timeout in seconds")
    return p


def run(args):
    if not 1 <= args.port <= 65535 or not 0.1 <= args.timeout <= 60:
        raise ValueError("port or timeout outside bounds")
    if len(args.request) > 128:
        raise ValueError("maximum 128 requests per session")
    if args.bits == 11:
        destinations = {"functional": "000007DF", "ecm": "000007E0", "tcm": "000007E1"}
        ecm, tcm = "000007E8", "000007E9"
    else:
        destinations = {"functional": "18DB33F1", "ecm": "18DA10F1", "tcm": "18DA11F1"}
        ecm, tcm = "18DAF110", "18DAF111"
    allowed = {ecm}
    if args.tcm or args.target == "tcm":
        allowed.add(tcm)
    with socket.create_connection((args.host, args.port), args.timeout) as sock:
        sock.settimeout(args.timeout)
        s = Session(sock)
        s.expect("HELLO", HANDSHAKE)  # no diagnostic request before exact identity
        s.expect("OPEN")
        s.expect(f"CONNECT 6 {args.bits} {args.rate}")
        for source in sorted(allowed):
            s.expect(f"FILTER {source}")
        for request in args.request:
            status = s.exchange(f"WRITE {destinations[args.target]} {request}")
            print(f"TX {request}: {status}")
            if status != "OK":
                if status not in {"ERR_NOT_SUPPORTED", "ERR_FAILED", "ERR_NO_FLOW_CONTROL"}:
                    raise ValueError(f"unexpected write status: {status}")
                continue
            for _ in range(33):
                item = s.read(allowed)
                if item is None:
                    break
                print(f"RX {item[0]} {item[1]}")
            else:
                raise ValueError("receive queue exceeded documented capacity")
        s.expect("DISCONNECT")
        s.expect("CLOSE")


def main():
    args = parser().parse_args()
    try:
        run(args)
    except (OSError, ValueError) as exc:
        print(f"CDPT/1: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
