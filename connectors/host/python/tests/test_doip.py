import socket
import json
import io
from contextlib import redirect_stderr
import tempfile
from pathlib import Path
import threading
import unittest
from unittest.mock import patch
from camarodiagconnectors.doip_cli import run

from camarodiagconnectors.doip import (
    Gateway, Session, DoIpError, NegativeResponse, TransportRefusal, decode, encode, parse_identity, positive,
    discover, discover_ipv4, discover_ipv6, discovery_request, discover_unique_vin, parse_commands, confirm_commands,
    endpoint, tls_server_name, status, parse_did_layout, decode_did_layout,
    parse_ecu_inventory, inventory_ecus, parse_stored_did_lengths, decode_all_stored_records
)

VIN = "1G1FA1RXXR0123456"
TESTER = bytes.fromhex("0E80")
ECU = bytes.fromhex("1234")
GATEWAY = Gateway("127.0.0.1", VIN, 0x1234, 2, "000000000000", "000000000000", 0, None)


def read_exact(sock, n):
    result = b""
    while len(result) < n:
        part = sock.recv(n - len(result))
        if not part:
            raise EOFError()
        result += part
    return result


def receive(sock):
    h = read_exact(sock, 8)
    return decode(h + read_exact(sock, int.from_bytes(h[4:8], "big")))


class DoIpTests(unittest.TestCase):
    def test_inventory_separates_verified_and_unverified_targets(self):
        with patch("camarodiagconnectors.doip.discover", return_value=GATEWAY) as discover_mock, \
             patch("camarodiagconnectors.doip.Session") as session:
            session.return_value.__enter__.return_value.verify_vin.side_effect = [VIN, NegativeResponse(0x22, 0x31)]
            result = inventory_ecus(GATEWAY, VIN, 0x0E80, (0x1234, 0x1235))
            self.assertEqual([row["status"] for row in result["targets"]], ["vin_verified", "unverified"])
            self.assertEqual(result["targets"][1]["nrc"], 0x31)
            self.assertEqual(result["verified_count"], 1)
            self.assertEqual(discover_mock.call_count, 5)
            self.assertEqual([call.args[2] for call in session.call_args_list], [0x1234, 0x1235])
            self.assertTrue(all(call.kwargs["tls"] for call in session.call_args_list))

    def test_scoped_ipv6_discovery_filters_interface_and_source(self):
        body = VIN.encode() + ECU + bytes(13)
        announcement = encode(2, 4, body)
        for passive in (False, True):
            with self.subTest(passive=passive), patch("camarodiagconnectors.doip.socket.socket") as factory:
                sock = factory.return_value.__enter__.return_value
                sock.recvfrom.side_effect = [
                    (announcement, ("fe80::2", 13400, 0, 4)),
                    (announcement, ("2001:db8::2", 13400, 0, 3)),
                    (announcement, ("fe80::2", 9999, 0, 3)),
                    (announcement, ("fe80::2", 13400, 0, 3)),
                    (announcement, ("fe80::2", 13400, 0, 3)),
                    TimeoutError(),
                ]
                trace = []
                found = discover_ipv6(3, 0.5, lambda *event: trace.append(event),
                                      passive=passive, vin=VIN)
                self.assertEqual(len(found), 1)
                self.assertEqual(found[0].host, "fe80::2%3")
                if passive:
                    sock.bind.assert_called_once_with(("::", 13400))
                    sock.sendto.assert_not_called()
                    self.assertFalse(any(row[0] == "TX" for row in trace))
                else:
                    sock.sendto.assert_called_once_with(encode(255, 3, VIN.encode()),
                                                        ("ff02::1", 13400, 0, 3))
                sock.send.assert_not_called()
        with self.assertRaises(DoIpError):
            discover_ipv6(0)
        with self.assertRaises(DoIpError):
            endpoint("fe80::2")
        self.assertEqual(endpoint("fe80::2%3"), "fe80::2%3")
        self.assertEqual(tls_server_name("fe80::2%3"), "fe80::2")

    def test_ipv6_discovery_cli_is_explicit_and_read_only(self):
        with patch("camarodiagconnectors.doip_cli.discover_ipv6", return_value=[GATEWAY]) as discover_mock:
            result = run(["--multicast-ipv6-ifindex", "3", "discover"])
            self.assertEqual(len(result["gateways"]), 1)
            self.assertFalse(result["ecu_authenticated"])
            discover_mock.assert_called_once_with(3, 3, None, passive=False, vin=None, eid=None)
        with patch("camarodiagconnectors.doip_cli.discover_ipv6") as discover_mock:
            with self.assertRaises(SystemExit):
                run(["--listen-ipv6-ifindex", "3", "--host", "127.0.0.1", "discover"])
            discover_mock.assert_not_called()

    def test_extended_record_support_and_data(self):
        for size, payload, expected in (
            (None, "591A0801", []),
            (None, "591A08010102030001020408", [{"dtc": "010203", "status": 0}, {"dtc": "010204", "status": 8}]),
            (2, "59160101020308AABB01020400CCDD", [{"dtc": "010203", "status": 8, "data": "AABB"},
                                                   {"dtc": "010204", "status": 0, "data": "CCDD"}]),
            (2, "591601", []),
        ):
            fake = unittest.mock.Mock(spec=Session)
            fake.exchange.return_value = bytes.fromhex(payload)
            report = Session.read_extended_record(fake, VIN, 1, size=size)
            self.assertEqual(report["records"], expected)
            fake.exchange.assert_called_once_with(bytes((0x19, 0x1A if size is None else 0x16, 1)))
            self.assertEqual(fake.verify_vin.call_count, 2)
        for size, payload in ((None, "591A0802"), (None, "591A080101020301"),
                              (None, "591A08010102030801020300"), (2, "59160101020308AA"),
                              (2, "591602"), (2, "59160101020308AABB01020308CCDD")):
            fake = unittest.mock.Mock(spec=Session)
            fake.exchange.return_value = bytes.fromhex(payload)
            with self.assertRaises(DoIpError):
                Session.read_extended_record(fake, VIN, 1, size=size)
            fake.close.assert_called_once()
        fake = unittest.mock.Mock(spec=Session)
        with self.assertRaises(DoIpError):
            Session.read_extended_record(fake, VIN, 0xFF, size=2)
        fake.verify_vin.assert_not_called()
        with patch("camarodiagconnectors.doip_cli.discover", return_value=GATEWAY), \
             patch("camarodiagconnectors.doip_cli.Session") as session:
            opened = session.return_value.__enter__.return_value
            opened.read_extended_record.return_value = {"records": []}
            run(["--host", GATEWAY.host, "--vin", VIN, "--tester", "0E80", "--ecu", "1234",
                 "extended-record-data", "--record", "01", "--size", "2"])
            opened.read_extended_record.assert_called_once_with(VIN, 1, size=2)
            self.assertTrue(session.call_args.kwargs["tls"])

    def test_deadlines_extend_only_on_pending_and_never_beyond_overall(self):
        req = bytes.fromhex("221234")
        pending = (0x8001, ECU + TESTER + bytes.fromhex("7F2278"))
        ack = (0x8002, ECU + TESTER + b"\x00" + req)
        reply = (0x8001, ECU + TESTER + bytes.fromhex("62123401"))
        cases = [
            ([(0.25, ack), (0.5, pending), (1.0, pending), (1.5, reply)], True),
            ([(0.25, ack), (0.8, reply)], False),
            ([(0.5, pending), (1.25, pending), (2.1, reply)], False),
            ([(0.6, pending), (1.0, reply)], False),
        ]
        # Use a deterministic clock: no timing-sensitive sleeps in unit tests.
        for events, expected in cases:
            with self.subTest(events=events):
                client = Session.__new__(Session)
                client.tester, client.ecu = 0xE80, 0x1234
                client.timeout, client.p2, client.p2_star = 2.0, 0.55, 1.0
                client._busy = False
                client._operation_lock = threading.Lock()
                client._drain_ready = lambda *_: None
                clock = [0.0]
                closed = []
                received_deadlines = []
                queue = iter(events)
                client._send = lambda *_: None
                client.close = lambda: closed.append(True)
                def receive_frame(deadline):
                    received_deadlines.append(deadline)
                    clock[0], frame = next(queue)
                    return frame
                client._receive = receive_frame
                with patch("camarodiagconnectors.doip.time.monotonic", side_effect=lambda: clock[0]):
                    if expected:
                        self.assertEqual(client.exchange(req), bytes.fromhex("62123401"))
                        self.assertEqual(received_deadlines, [0.55, 0.55, 1.5, 2.0])
                        self.assertFalse(closed)
                    else:
                        with self.assertRaises(TimeoutError):
                            client.exchange(req)
                        self.assertTrue(closed)
                self.assertFalse(client._busy)

    def test_idle_interval_expiring_before_read_does_not_close_session(self):
        client = Session.__new__(Session)
        client._busy = False
        client._operation_lock = threading.Lock()
        wire = unittest.mock.Mock()
        client._wire = lambda: wire
        client.close = unittest.mock.Mock()
        with patch("camarodiagconnectors.doip.time.monotonic", side_effect=[0.0, 0.25]):
            client.wait(.25)
        wire.recv.assert_not_called()
        client.close.assert_not_called()


if __name__ == "__main__":
    unittest.main()
