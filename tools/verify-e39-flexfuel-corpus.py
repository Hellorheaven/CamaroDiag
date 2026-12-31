#!/usr/bin/env python3
"""Verify the 2012 LFX/E39/OSID 12648907 BIN/HPT archive against its own manifest.

Usage:
  python tools/verify-e39-flexfuel-corpus.py /path/to/CamaroDiag_E39_12648907_FlexFuel_originaux_2026-12-17.zip

No third-party packages are required. VINs are never printed.
"""
from __future__ import annotations

import hashlib
import json
import sys
import zipfile
from pathlib import PurePosixPath


EXPECTED_OSID = 12648907
EXPECTED_BIN_BYTES = 3_145_728
EXPECTED_BIN_COUNT = 10
EXPECTED_HPT_COUNT = 2
MANIFEST_NAME = "manifest_sha256_et_differences.json"
ARCHIVE_PREFIX = "originaux/"


def fail(message: str) -> None:
    raise SystemExit(f"ERROR: {message}")


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    if len(sys.argv) != 2:
        fail("pass exactly one corpus ZIP path")
    archive_path = sys.argv[1]
    try:
        archive = zipfile.ZipFile(archive_path)
    except (OSError, zipfile.BadZipFile) as exc:
        fail(f"cannot open corpus ZIP: {exc}")

    with archive:
        names = set(archive.namelist())
        if MANIFEST_NAME not in names:
            fail(f"missing {MANIFEST_NAME}")
        try:
            manifest = json.loads(archive.read(MANIFEST_NAME))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            fail(f"invalid JSON manifest: {exc}")

        if manifest.get("osid") != EXPECTED_OSID:
            fail(f"OSID mismatch: expected {EXPECTED_OSID}")
        entries = manifest.get("files")
        if not isinstance(entries, list):
            fail("manifest files must be an array")
        if len({entry.get("filename") for entry in entries}) != len(entries):
            fail("duplicate filename in manifest")

        bins = [entry for entry in entries if str(entry.get("filename", "")).lower().endswith(".bin")]
        hpts = [entry for entry in entries if str(entry.get("filename", "")).lower().endswith(".hpt")]
        if len(bins) != EXPECTED_BIN_COUNT:
            fail(f"expected {EXPECTED_BIN_COUNT} BINs, found {len(bins)}")
        if len(hpts) != EXPECTED_HPT_COUNT:
            fail(f"expected {EXPECTED_HPT_COUNT} HPTs, found {len(hpts)}")

        reference_sha = manifest.get("reference_sha256")
        reference_entry = next((entry for entry in bins if entry.get("sha256") == reference_sha), None)
        if reference_entry is None:
            fail("reference BIN SHA-256 is not present in the BIN manifest")
        reference_name = ARCHIVE_PREFIX + reference_entry["filename"]
        if reference_name not in names:
            fail("reference BIN is missing from archive")
        reference = archive.read(reference_name)
        if len(reference) != EXPECTED_BIN_BYTES or sha256(reference) != reference_sha:
            fail("reference BIN size or SHA-256 mismatch")

        for entry in entries:
            filename = entry.get("filename")
            if not isinstance(filename, str) or PurePosixPath(filename).name != filename:
                fail("manifest contains an invalid archive filename")
            archive_name = ARCHIVE_PREFIX + filename
            if archive_name not in names:
                fail(f"manifest file is missing from archive: {filename}")
            data = archive.read(archive_name)
            if len(data) != entry.get("bytes"):
                fail(f"size mismatch: {filename}")
            if sha256(data) != entry.get("sha256"):
                fail(f"SHA-256 mismatch: {filename}")

            if filename.lower().endswith(".bin"):
                if len(data) != EXPECTED_BIN_BYTES:
                    fail(f"BIN is not a full-size 3 MiB image: {filename}")
                actual_offsets = [i for i, (left, right) in enumerate(zip(reference, data)) if left != right]
                expected_offsets = [int(item["offset"], 16) for item in entry.get("differences", [])]
                if actual_offsets != expected_offsets:
                    fail(f"byte-difference offsets mismatch: {filename}")
                if entry.get("os_identical") is not True:
                    fail(f"OS identity is not asserted by source manifest: {filename}")

        print(
            f"OK: OSID {EXPECTED_OSID}; {len(bins)} full-size BINs; "
            f"{len(hpts)} HPTs; SHA-256 and BIN byte offsets verified."
        )
        print("Checksum algorithm validation: NOT COMPUTED.")
        print("No VIN values are emitted.")


if __name__ == "__main__":
    main()
