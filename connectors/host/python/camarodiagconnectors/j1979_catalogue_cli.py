"""Offline catalogue inspection and replay projection; never opens a transport."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import sys

from .j1979_catalogue import read_catalogue, project, require, digest
from .j1979_freeze_catalogue import build_freeze_projection
from .recovery_bundle import _regular, _json
from .recovery_history import _compare_history_value

MAX_PROJECTION = 128 * 1024 * 1024
NATIVE_SCHEMA = "camarodiag-j1979-native-catalogue-projection-v1"

def build_native_projection(args):
    from .j1979_live_native import inspect_file, valid_vin
    require(valid_vin(args.vin), "Independently supplied VIN required")
    catalogue, catalogue_sha = read_catalogue(args.catalogue, args.reference, args.reference_sha256)
    source = inspect_file(args.capture)
    require(source["capture_integrity_verified"] and source["profile"]["expected_vin"] == args.vin,
            "Original independently replayed CL/1 capture with matching VIN required")
    result = project(source["result"], catalogue)
    result.update(schema=NATIVE_SCHEMA, catalogue_sha256=catalogue_sha,
                  source_capture_sha256=source["capture_sha256"], expected_vin_independently_supplied=True,
                  final_identity_verified=source["summary"]["final_identity_verified"],
                  native_capture_replayed=True, transport_frames_replayed=False)
    _, current_catalogue_sha = read_catalogue(args.catalogue, args.reference, args.reference_sha256)
    again = inspect_file(args.capture)
    require(catalogue_sha == current_catalogue_sha and source == again,
            "Native capture or catalogue changed during projection")
    return result


def write_new(path, result):
    # Serialize before exclusive creation so an invalid result does not leave
    # a newly created file with incomplete JSON.
    data = (json.dumps(result, ensure_ascii=False, allow_nan=False,
                       indent=2, sort_keys=True) + "\n").encode("utf-8")
    require(len(data) <= MAX_PROJECTION, "Projection exceeds output limit")
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        with os.fdopen(fd, "wb") as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
    except BaseException:
        # A failed write is not a valid export. Do not remove a path that
        # might have been replaced by another process.
        raise

def common(parser):
    parser.add_argument("--catalogue", type=Path, required=True)
    parser.add_argument("--reference", type=Path, required=True,
                        help="Local documented reference, supplied by operator")
    parser.add_argument("--reference-sha256", required=True,
                        help="Independently pinned lowercase SHA-256 of reference bytes")

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    native = commands.add_parser("project-native-live", help="Project original CL/1 capture")
    native_verify = commands.add_parser("verify-native-projection", help="Verify native CL/1 projection")
    freeze = commands.add_parser("project-native-freeze")
    freeze_verify = commands.add_parser("verify-native-freeze-projection")
    freeze.add_argument("--output", type=Path, required=True)
    freeze_verify.add_argument("--projection", type=Path, required=True)
    for command in (native, native_verify, freeze, freeze_verify):
        common(command)
        command.add_argument("--capture", type=Path, required=True)
        command.add_argument("--vin", required=True)
    native.add_argument("--output", type=Path, required=True)
    native_verify.add_argument("--projection", type=Path, required=True)
    args = parser.parse_args(argv)
    try:
        digest(args.reference_sha256)
        if args.command == "project-native-live":
            write_new(args.output, build_native_projection(args))
        elif args.command == "project-native-freeze":
            write_new(args.output, build_freeze_projection(args))
        else:
            raw, stamp = _regular(args.projection, MAX_PROJECTION)
            actual = _json(raw)
            expected = (build_freeze_projection(args) if args.command == "verify-native-freeze-projection" else
                        build_native_projection(args))
            _compare_history_value(actual, expected, "catalogue projection")
            again, final = _regular(args.projection, MAX_PROJECTION)
            require(raw == again and stamp == final, "Projection changed during verification")
            print(json.dumps({"verified": True,
                              "independent_source_replay_performed": True,
                              "projection_schema": expected["schema"],
                              "projection_sha256": stamp.digest,
                              **{key: expected[key] for key in ("source_report_sha256", "source_capture_sha256") if key in expected},
                              "catalogue_sha256": expected["catalogue_sha256"],
                              "normative_compliance_verified": False,
                              "physical_vehicle_verified": False}))
        return 0
    except (ValueError, OSError, TypeError, KeyError, OverflowError, RecursionError) as exc:
        print("Catalogue rejected: " + str(exc), file=sys.stderr)
        return 2

if __name__ == "__main__":
    raise SystemExit(main())
