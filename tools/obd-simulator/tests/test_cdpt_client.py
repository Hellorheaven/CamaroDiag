"""Local-only client tests; no vehicle, no physical adapter."""
import importlib.util
import pathlib
import socket
import unittest
from unittest.mock import patch
import io
import contextlib

MODULE_PATH = pathlib.Path(__file__).resolve().parents[1] / "cdpt_client.py"
SPEC = importlib.util.spec_from_file_location("cdpt_client", MODULE_PATH)
CLIENT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(CLIENT)


class FakeSocket:
    def __init__(self, chunks):
        self.chunks = list(chunks)
        self.sent = []
        self.timeout = None

    def sendall(self, value):
        self.sent.append(value)

    def recv(self, _):
        return self.chunks.pop(0) if self.chunks else b""

    def settimeout(self, value):
        self.timeout = value

    def __enter__(self):
        return self

    def __exit__(self, *_):
        return False


class ClientTests(unittest.TestCase):
    def test_exact_identity_before_any_other_command(self):
        fake = FakeSocket([b"ELM327 v1.5\r>"])
        args = CLIENT.parser().parse_args(["--request", "010C"])
        with patch.object(socket, "create_connection", return_value=fake):
            with self.assertRaises(ValueError):
                CLIENT.run(args)
        self.assertEqual(fake.sent, [b"HELLO\r"])

    def test_success_and_explicit_research_probe_without_retry(self):
        fake = FakeSocket([
            b"OK CDPT/1 SYN", b"THETIC ISO15765\r>", b"OK\r>",
            b"OK\r>", b"OK\r>", b"OK\r>", b"OK 000007E8 410C0C80\r>",
            b"ERR_BUFFER_EMPTY\r>", b"ERR_NOT_SUPPORTED\r>", b"OK\r>", b"OK\r>",
        ])
        args = CLIENT.parser().parse_args(["--request", "010c", "--request", "0802"])
        out = io.StringIO()
        with patch.object(socket, "create_connection", return_value=fake):
            with contextlib.redirect_stdout(out):
                CLIENT.run(args)
        self.assertIn("RX 000007E8 410C0C80", out.getvalue())
        self.assertIn("TX 0802: ERR_NOT_SUPPORTED", out.getvalue())
        self.assertEqual(fake.sent.count(b"WRITE 000007DF 0802\r"), 1)
        self.assertEqual(fake.sent[-2:], [b"DISCONNECT\r", b"CLOSE\r"])

    def test_malformed_and_oversize_response(self):
        for chunks in ([b"OK>"], [b"OK\r>trailing"], [b"X" * 1025], [b""]):
            s = CLIENT.Session(FakeSocket(chunks))
            with self.assertRaises((ValueError, ConnectionError)):
                s.exchange("HELLO")

    def test_private_explicit_ipv4_only(self):
        for address in ("127.0.0.1", "192.168.1.10", "10.1.2.3", "172.16.0.1"):
            self.assertEqual(CLIENT.bench_address(address), address)
        for address in ("8.8.8.8", "example.com", "::1", "0.0.0.0", "169.254.1.1"):
            with self.assertRaises(CLIENT.argparse.ArgumentTypeError):
                CLIENT.bench_address(address)


if __name__ == "__main__":
    unittest.main()
