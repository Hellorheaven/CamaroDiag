import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from camarodiagconnectors.doip_archive import verify_archive


class DoIpArchiveTests(unittest.TestCase):
    def test_cross_platform_profile_and_archive_verification(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            profile, archive = root / "profile.json", root / "backup.zip"
            p = {"vin": "1G1FA1RXXR0123456", "gateway": "1234", "tester": "0E80",
                 "ecu": "1234", "identityDid": "1235", "identityHex": "A1B2",
                 "startAddress": "100", "lengthBytes": 4, "blockSize": 2,
                 "region": "CALIBRATION"}
            profile.write_text(json.dumps(p))
            data = b"ABCD"
            manifest = {"format": "CamaroDiag-DoIP-memory-v1", "transport": "DoIP",
                        "coverage": "SCOPED_REGION_ONLY", "origin": "REPORTED_HARDWARE_READ",
                        "capturedAtUtc": "2026-11-24T12:00:00.1234567+00:00",
                        "scope": {"Vin": p["vin"], "Gateway": 0x1234, "Tester": 0xE80,
                                  "Ecu": 0x1234, "IdentityDid": 0x1235, "IdentityHex": "A1B2",
                                  "Start": 0x100, "Length": 4, "BlockSize": 2,
                                  "Region": "CALIBRATION"},
                        "sha256": hashlib.sha256(data).hexdigest().upper()}

            def save(second):
                with ZipFile(archive, "w") as zip:
                    zip.writestr("manifest.json", json.dumps(manifest))
                    zip.writestr("original.bin", data)
                    zip.writestr("verification.bin", second)

            save(data)
            result = verify_archive(archive, profile)
            self.assertTrue(result["archive_integrity_verified"])
            self.assertFalse(result["physical_read_verified"])
            self.assertFalse(result["write_authorized"])
            save(b"ABCE")
            with self.assertRaises(ValueError):
                verify_archive(archive, profile)
            save(data)
            valid = archive.read_bytes()
            directory = int.from_bytes(valid[-6:-2], "little")
            self.assertGreater(directory, 0)
            for broken in (valid[:directory], valid[:-1], valid + b"x"):
                archive.write_bytes(broken)
                with self.assertRaises(ValueError):
                    verify_archive(archive, profile)
            for offset in (16, 24, 34, 42):
                broken = bytearray(valid)
                broken[directory + offset] ^= 1
                archive.write_bytes(broken)
                with self.assertRaises(ValueError):
                    verify_archive(archive, profile)
            # Local metadata must agree even when the central directory is intact.
            for offset in (8, 14, 18, 22, 30):
                broken = bytearray(valid)
                broken[offset] ^= 1
                archive.write_bytes(broken)
                with self.assertRaises(ValueError):
                    verify_archive(archive, profile)
            # Android ZipOutputStream writes CRC and sizes after compressed
            # data. Reproduce that form with a non-seekable Python writer.
            import io
            from zipfile import ZIP_DEFLATED
            class NonSeekable(io.BytesIO):
                def seek(self, *args):
                    raise io.UnsupportedOperation("not seekable")
            output = NonSeekable()
            with ZipFile(output, "w", ZIP_DEFLATED) as zip:
                zip.writestr("manifest.json", json.dumps(manifest))
                zip.writestr("original.bin", data)
                zip.writestr("verification.bin", data)
            descriptor_zip = output.getvalue()
            archive.write_bytes(descriptor_zip)
            self.assertTrue(verify_archive(archive, profile)["archive_integrity_verified"])
            first_descriptor = descriptor_zip.index(b"PK\x07\x08")
            broken = bytearray(descriptor_zip)
            broken[first_descriptor + 4] ^= 1
            archive.write_bytes(broken)
            with self.assertRaises(ValueError):
                verify_archive(archive, profile)
            for invalid in ("2026-11-24", "2026-11-24 12:00:00+00:00",
                            "2026-11-24T12:00:00", "2026-11-24T12:00:00+0000"):
                original_time = manifest["capturedAtUtc"]
                manifest["capturedAtUtc"] = invalid
                save(data)
                with self.assertRaises(ValueError):
                    verify_archive(archive, profile)
                manifest["capturedAtUtc"] = original_time
            save(data)
            p["ecu"] = "1236"
            profile.write_text(json.dumps(p))
            with self.assertRaises(ValueError):
                verify_archive(archive, profile)

    def test_streamed_regions_in_reverse_order_and_last_byte_mismatch(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            profile, archive = root / "profile.json", root / "backup.zip"
            data = bytes(range(256)) * 513 + b"Z"
            p = {"vin": "1G1FA1RXXR0123456", "gateway": "1234", "tester": "0E80",
                 "ecu": "1234", "identityDid": "1235", "identityHex": "A1B2",
                 "startAddress": "100", "lengthBytes": len(data), "blockSize": 256,
                 "region": "CALIBRATION"}
            profile.write_text(json.dumps(p))
            from camarodiagconnectors.doip_archive import load_scope
            digest = hashlib.sha256(data).hexdigest().upper()
            manifest = {"format": "CamaroDiag-DoIP-memory-v1", "transport": "DoIP",
                        "coverage": "SCOPED_REGION_ONLY", "origin": "REPORTED_HARDWARE_READ",
                        "capturedAtUtc": "2026-11-24T12:00:00.123456789Z",
                        "scope": load_scope(profile), "sha256": digest}
            for second in (data, data[:-1] + b"Y"):
                with ZipFile(archive, "w") as zip:
                    zip.writestr("verification.bin", second)
                    zip.writestr("manifest.json", json.dumps(manifest))
                    zip.writestr("original.bin", data)
                if second == data:
                    self.assertEqual(verify_archive(archive, profile)["sha256"], digest)
                else:
                    with self.assertRaises(ValueError):
                        verify_archive(archive, profile)
