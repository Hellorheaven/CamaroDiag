# E39 OS 12648907 — 0x7C indirect dispatch

17 December 2026. Read-only analysis of the ten experimental BINs. All images have identical bytes from file offset 0x80000 through 0x2fffff; SHA-256 of that region: 95922425e2ccea5f4ea5e0fc5abb6950d661952fc4564df60a12d4bcbbc4e543.

## New evidence

PowerPC disassembly of DID 0x7C handler at file offset 0x1f0fb0 confirms a bounded seven-case switch at 0x1f0ff0, with index from input byte 3 and unsigned upper bound 6. The seven table entries start at 0x1f0ff4. They select encoded values or conversions and reconverge before record updates; their count is not evidence of seven FlexFuel parameters.

At 0x1f1100–0x1f1114 the handler computes a destination from base 0x400010c4 plus 24 times the validated input record index (0–6). The explicitly computed record area is 0x400010c4–0x4000116b. The checksum pointer loaded from file offset 0x225b0c is 0x4000147e. These are runtime addresses, not file offsets. The disassembled stores in 0xc6458, 0xc64dc and 0xc657c modify respectively one, two and four bytes and adjust a 16-bit additive checksum. This proves ordinary record updates, not flash persistence or FlexFuel mapping.

## Development

Commit f1673a4d843454304020740ef8584918fb38d6a1 adds an exact-signature resolver for the verified indirect branch to the offline C++ diagnostic inspector. The existing OS fingerprint gate remains; unrecognized indirect branches remain unresolved. No live ECU service is sent. Compilation and grouped release testing remain outstanding.

## Next unresolved work

Trace record persistence and remaining computed calls; compare with the seven established calibration file offsets without equating file offsets and runtime addresses. No new individual FlexFuel writable DID has been demonstrated. No firmware or HPT original is published in this log.
