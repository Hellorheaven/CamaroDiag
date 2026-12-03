"""Legacy typed J1979 response observations used by the remaining Python scans.

Binary CJ/1 captures are decoded by the native host; this module only
interprets individual application responses and summarizes scan rows.
"""
from __future__ import annotations

import re
import struct

from .j1979_drive_cycle import TRIMS, trim_width


def _read_only(req):
    if not req:
        return False
    return (len(req) == 1 and req[0] in (3, 7, 10) or
            len(req) == 2 and (req[0] in (1, 6, 9) or req[0] == 8 and req[1] % 32 == 0) or
            len(req) == 3 and req[0] == 2 and req[2] == 0)


# Mirror the firmware's known application record widths. Unknown PID
# definitions are retained as RAW only; a capture cannot upgrade them.
_ONE = {0x04,0x05,0x06,0x07,0x08,0x09,0x0A,0x0B,0x0D,0x0E,0x0F,0x11,
        0x13,0x1D,0x2C,0x2D,0x2E,0x2F,0x30,0x33,0x45,0x46,0x47,0x48,
        0x49,0x4A,0x4B,0x4C,0x52,0x5A,0x5B,0x5C,0x61,0x62}
_TWO = {0x0C,0x10,0x1F,0x21,0x22,0x23,0x31,0x32,0x3C,0x3D,0x3E,0x3F,
        0x42,0x43,0x44,0x4D,0x4E,0x53,0x54,0x59,0x5D,0x5E,0x63}


def _positive_state(req, res):
    mode = req[0]
    echo = req[1:] if mode == 2 else req[1:2]
    if not res.startswith(bytes((mode + 0x40,)) + echo):
        return None
    if mode in (3, 7, 10):
        return 1 if len(res) >= 2 and len(res) == 2 + 2 * res[1] and all(
            res[i:i+2] != bytes(2) for i in range(2, len(res), 2)) else None
    pid = req[1]
    offset = 3 if mode == 2 else 2
    if pid % 32 == 0:
        return 1 if len(res) == offset + 4 and not (pid == 0xE0 and res[-1] & 1) else None
    if mode in (1, 2):
        # Preserve historical scalar classification for one-byte primary trims.
        # Two-byte trims and secondary trims use separate derived evidence.
        if pid in TRIMS:
            return (1 if pid < 0x55 and len(res)==offset+1 else 2) if trim_width(pid,len(res)-offset) else None
        width = 2 if mode == 2 and pid == 2 else 4 if pid in (1, 0xA6) else 1 if pid in _ONE else 2 if pid in _TWO else 0
        return (1 if len(res) == offset + width else None) if width else (2 if len(res) > offset else None)
    if mode == 6:
        return 1 if len(res) >= 10 and (len(res)-1) % 9 == 0 and all(
            res[i] == pid for i in range(1, len(res), 9)) else None
    if mode == 9:
        if pid == 2:
            return 1 if re.fullmatch(rb"\x49\x02\x01[A-HJ-NPR-Z0-9]{17}", res) else None
        width = {4: 16, 6: 4, 10: 20}.get(pid)
        if width:
            return 1 if len(res) >= 3 and res[2] and len(res) == 3 + res[2]*width else None
        return 2 if len(res) > 2 else None
    return None


def _measurement(req, res):
    """Selected classic Mode 01/02 numeric definitions; no OEM inference."""
    mode = req[0]
    if mode not in (1, 2):
        return None
    pid = req[1]
    offset = 3 if mode == 2 else 2
    if len(res) <= offset:
        return None
    a = res[offset]
    b = res[offset + 1] if len(res) > offset + 1 else 0
    signed = a * 256 + b
    if signed >= 32768:
        signed -= 65536
    values = {
        0x04: ("calculated-engine-load", a * 100.0 / 255, "%"),
        0x05: ("coolant-temperature", float(a) - 40, "degC"),
        0x06: ("short-term-fuel-trim-bank-1", a * 100.0 / 128 - 100, "%"),
        0x07: ("long-term-fuel-trim-bank-1", a * 100.0 / 128 - 100, "%"),
        0x08: ("short-term-fuel-trim-bank-2", a * 100.0 / 128 - 100, "%"),
        0x09: ("long-term-fuel-trim-bank-2", a * 100.0 / 128 - 100, "%"),
        0x0C: ("engine-rpm", (a * 256.0 + b) / 4, "rpm"),
        0x0D: ("vehicle-speed", float(a), "km/h"),
        0x0E: ("timing-advance", a / 2.0 - 64, "degBTDC"),
        0x0F: ("intake-air-temperature", float(a) - 40, "degC"),
        0x10: ("mass-air-flow", (a * 256.0 + b) / 100, "g/s"),
        0x11: ("throttle-position", a * 100.0 / 255, "%"),
        0x1F: ("engine-runtime", a * 256.0 + b, "s"),
        0x2F: ("fuel-tank-level", a * 100.0 / 255, "%"),
        0x33: ("barometric-pressure", float(a), "kPa"),
        0x42: ("control-module-voltage", (a * 256.0 + b) / 1000, "V"),
        0x46: ("ambient-air-temperature", float(a) - 40, "degC"),
        0x52: ("ethanol-content", a * 100.0 / 255, "%"),
        0x5C: ("engine-oil-temperature", float(a) - 40, "degC"),
        0x5E: ("engine-fuel-rate", (a * 256.0 + b) / 20, "L/h"),
        0x0A: ("fuel-pressure-gauge", a * 3.0, "kPa"),
        0x0B: ("intake-manifold-absolute-pressure", float(a), "kPa"),
        0x21: ("distance-with-mil-on", a * 256.0 + b, "km"),
        0x22: ("fuel-rail-pressure-relative-vacuum", (a * 256.0 + b) * 0.079, "kPa"),
        0x23: ("fuel-rail-pressure-direct-injection", (a * 256.0 + b) * 10, "kPa"),
        0x2C: ("commanded-egr", a * 100.0 / 255, "%"),
        0x2D: ("egr-error", (a - 128) * 100.0 / 128, "%"),
        0x2E: ("commanded-evaporative-purge", a * 100.0 / 255, "%"),
        0x30: ("warm-ups-since-dtc-clear", float(a), "count"),
        0x31: ("distance-since-dtc-clear", a * 256.0 + b, "km"),
        0x32: ("evap-vapor-pressure", signed / 4.0, "Pa"),
        0x3C: ("catalyst-temperature-bank-1-sensor-1", (a * 256.0 + b) / 10 - 40, "degC"),
        0x3D: ("catalyst-temperature-bank-2-sensor-1", (a * 256.0 + b) / 10 - 40, "degC"),
        0x3E: ("catalyst-temperature-bank-1-sensor-2", (a * 256.0 + b) / 10 - 40, "degC"),
        0x3F: ("catalyst-temperature-bank-2-sensor-2", (a * 256.0 + b) / 10 - 40, "degC"),
        0x43: ("absolute-engine-load", (a * 256.0 + b) * 100 / 255, "%"),
        0x44: ("commanded-equivalence-ratio", (a * 256.0 + b) / 32768, "ratio"),
        0x45: ("relative-throttle-position", a * 100.0 / 255, "%"),
        0x47: ("absolute-throttle-position-b", a * 100.0 / 255, "%"),
        0x48: ("absolute-throttle-position-c", a * 100.0 / 255, "%"),
        0x49: ("accelerator-pedal-position-d", a * 100.0 / 255, "%"),
        0x4A: ("accelerator-pedal-position-e", a * 100.0 / 255, "%"),
        0x4B: ("accelerator-pedal-position-f", a * 100.0 / 255, "%"),
        0x4C: ("commanded-throttle-actuator", a * 100.0 / 255, "%"),
        0x4D: ("time-run-with-mil-on", a * 256.0 + b, "min"),
        0x4E: ("time-since-dtc-clear", a * 256.0 + b, "min"),
        0x53: ("absolute-evap-vapor-pressure", (a * 256.0 + b) / 200, "kPa"),
        0x54: ("evap-vapor-pressure-offset", (a * 256.0 + b) - 32767, "Pa"),
        0x59: ("fuel-rail-pressure-absolute", (a * 256.0 + b) * 10, "kPa"),
        0x5A: ("relative-accelerator-pedal-position", a * 100.0 / 255, "%"),
        0x5B: ("hybrid-battery-pack-remaining-life", a * 100.0 / 255, "%"),
        0x5D: ("fuel-injection-timing", ((a * 256.0 + b) - 26880) / 128, "deg"),
        0x61: ("driver-demand-engine-torque", float(a) - 125, "%"),
        0x62: ("actual-engine-torque", float(a) - 125, "%"),
        0x63: ("engine-reference-torque", a * 256.0 + b, "Nm"),
    }
    if pid == 0xA6:
        return {"mode": mode, "pid": pid, "name": "odometer",
                "number": int.from_bytes(res[offset:offset+4], "big") / 10.0, "unit": "km"}
    if pid not in values:
        return None
    name, number, unit = values[pid]
    return {"mode": mode, "pid": pid, "name": name, "number": number, "unit": unit}


def _monitor_records(req, res):
    # Only called for a shape-validated positive CAN Mode 06 response.
    if req[0] != 6 or req[1] % 32 == 0:
        return None
    records = []
    for offset in range(1, len(res), 9):
        mid, tid, uas, value, minimum, maximum = struct.unpack_from(">BBBHHH", res, offset)
        records.append({"monitor_id": mid, "test_id": tid, "unit_scaling_id": uas,
                        "value_encoded": value, "minimum_encoded": minimum,
                        "maximum_encoded": maximum})
    return records


def _vehicle_info(req, res):
    """Decode known CAN InfoTypes only; invalid ASCII remains raw evidence."""
    if req[0] != 9 or req[1] not in (2, 4, 6, 10):
        return None
    kind = req[1]

    def padded_ascii(data):
        value = data.rstrip(bytes(1))
        if not value or any(c < 32 or c > 126 for c in value):
            raise ValueError("Invalid ASCII field")
        return value.decode("ascii")

    try:
        if kind == 2:
            values = [res[3:].decode("ascii")]
        elif kind == 4:
            values = [padded_ascii(res[i:i+16]) for i in range(3, len(res), 16)]
        elif kind == 6:
            values = [res[i:i+4].hex().upper() for i in range(3, len(res), 4)]
        else:
            if res[2] != 1 or res[7] != ord("-"):
                return None
            values = [padded_ascii(res[3:7]) + "-" + padded_ascii(res[8:23])]
    except ValueError:
        return None
    return {"info_type": kind, "values": values}


def _readiness(req, res):
    # Same Mode 01 PID 01 semantics as the existing bridge monitor decoder.
    if req != bytes((1, 1)):
        return None
    a, b, c, d = res[2:6]
    compression = bool(b & 8)
    monitors = {}

    def add(names, support, incomplete):
        for bit, name in enumerate(names):
            if name is not None and support & (1 << bit):
                monitors[name] = not bool(incomplete & (1 << bit))

    add(("misfire", "fuel-system", "components"), b, b >> 4)
    add(("nmhc-catalyst", "nox-aftertreatment", None, "boost-pressure", None,
         "exhaust-gas-sensor", "particulate-filter", "egr-vvt") if compression else
        ("catalyst", "heated-catalyst", "evaporative-system", "secondary-air", None,
         "oxygen-sensor", "oxygen-sensor-heater", "egr-vvt"), c, d)
    return {"mil_on": bool(a & 128), "confirmed_dtc_count": a & 127,
            "compression_ignition": compression, "byte_b": b, "byte_c": c, "byte_d": d,
            "supported_monitors": monitors}


def _supported_page(req, res):
    if len(req) < 2 or req[1] % 32:
        return None
    mode, base = req[:2]
    offset = 3 if mode == 2 else 2
    bitmap = res[offset:offset+4]
    return {"mode": mode, "base": base,
            "supported_ids": [base + i + 1 for i in range(31)
                              if bitmap[i // 8] & (128 >> (i % 8))],
            "has_next_page": bool(bitmap[3] & 1)}


def _freeze_trigger(req, res):
    if req != bytes((2, 2, 0)):
        return None
    a, b = res[3:5]
    present = bool(a or b)
    return {"present": present,
            "dtc": f"{'PCBU'[a >> 6]}{(a >> 4) & 3:X}{a & 15:X}{b:02X}" if present else None}


def decode_observation(req: bytes, res: bytes):
    """Typed application evidence for a correlated CAN response.
    Does not establish transport, campaign integrity or physical provenance.
    """
    if not _read_only(req) or not 0 < len(res) <= 4095:
        return None
    if res[0] == 0x7F:
        if len(res) != 3 or res[1] != req[0] or res[2] in (0, 0x78):
            return None
        return {"shape": "NEGATIVE", "negative_response_code": res[2]}
    state = _positive_state(req, res)
    if state not in (1, 2):
        return None
    if state == 2:
        return {"shape": "RAW"}
    codes = None
    if req[0] in (3, 7, 10):
        codes = [f"{'PCBU'[a >> 6]}{(a >> 4) & 3:X}{a & 15:X}{b:02X}"
                 for a, b in zip(res[2::2], res[3::2])]
    return {"shape": "PASSED", "measurement": _measurement(req, res),
            "dtc_codes": codes, "negative_response_code": None,
            "monitor_records": _monitor_records(req, res),
            "vehicle_info": _vehicle_info(req, res), "readiness": _readiness(req, res),
            "supported_page": _supported_page(req, res), "freeze_trigger": _freeze_trigger(req, res),
            "observed_vin": res[3:].decode("ascii") if req == b"\x09\x02" else None}


def summarize_observations(steps):
    """Report complete availability chains independently of transport completion."""
    by_request = {row["request_hex"]: row for row in steps}
    def evidence(req):
        row = by_request.get(req, {})
        return row.get("application_evidence") if row.get("status") == "PASSED" else None
    inventories = []
    trigger = (evidence("020200") or {}).get("freeze_trigger")
    for mode in (1, 2, 6, 8, 9):
        ids = set()
        pages = 0
        complete = False
        if mode == 2 and trigger and not trigger["present"]:
            inventories.append({"mode": mode, "state": "NOT_APPLICABLE", "advertised_ids": [], "verified_pages": 0})
            continue
        for base in range(0, 256, 32):
            request = f"{mode:02X}{base:02X}" + ("00" if mode == 2 else "")
            page = (evidence(request) or {}).get("supported_page")
            if page is None or page["mode"] != mode or page["base"] != base:
                break
            ids.update(page["supported_ids"])
            pages += 1
            if not page["has_next_page"]:
                complete = True
                break
        inventories.append({"mode": mode, "state": "COMPLETE" if complete else "PARTIAL" if pages else "UNAVAILABLE",
                            "advertised_ids": sorted(ids), "verified_pages": pages})
    dtcs = [{"mode": mode, "codes": (evidence(f"{mode:02X}") or {}).get("dtc_codes"),
             "status": by_request.get(f"{mode:02X}", {}).get("status")} for mode in (3, 7, 10)]
    measurements = [row["application_evidence"]["measurement"] for row in steps
                    if row["status"] == "PASSED" and (row.get("application_evidence") or {}).get("measurement")]
    return {"inventory": inventories, "dtc_modes": dtcs, "measurements": measurements}
