# ECU firmware, calibration and technical assets

This contract extends the multi-make knowledge model beyond diagnostic sheets. It does not enable binary reading, flashing, security access, or automatic firmware uploads. Existing capture/inspection tools remain local until their own ECU-specific qualification is complete.

## First observation

1. Read supported technical identification fields without assuming the nominal controller family is correct. Keep raw captures and hashes of raw captures in the user's private local backup. A complete capture can contain VIN, immobilizer/security material, serial numbers, learned values or proprietary software; encrypted Git history is not a suitable repository for it.
2. Compare manufacturer/controller family/module, hardware part number, software and OS IDs, and paired calibration IDs/CVNs. An incomplete identity is not an exact match. An exact identity is not proof of byte-for-byte equality, stock status, or write compatibility.
3. For an unknown identity, propose only generalized technical metadata. An independent trusted evaluator must verify references, provenance, scope, rights and actual anonymization, including rare combinations. Never accept a client-supplied assessment. Missing source or unclear identity remains local pending review. Keep observations distinct from OEM documentation.
4. After admission, submit the reviewed reference to the same encrypted GitHub queue and atomic publisher, not a second writer. The `ecu_reference` queue job is supported by the publisher. It atomically adds a reviewed metadata reference and optional newly reviewed public source metadata. Exact repeated references are idempotent even under different queue UUIDs. Variant links use `variant.` plus the canonical digest of a documented diagnostic_v2 vehicle scope; unqualified scope links are rejected. A changed scope requires re-review of dependent references. Distinct evidence records for the same software identity remain available and lookup reports the matching reference IDs; no binary equivalence is inferred.
5. A binary may be considered for shared storage only when the exact bytes have independently passed inspection, provenance, redistribution permission and privacy/secret checks. Do not copy raw user dumps, unit-specific fingerprints, EEPROM/NVRAM or unknown regions into shared storage. An authorized generic program/calibration or definition can be indexed by its own SHA-256, size and format. The artifact gate is policy only; no binary store is active. Never infer authorization from a matching CAL ID/CVN or a checkbox.

## Planned catalogue families

- ECU software references and hardware compatibility: hardware and software IDs, OS, paired CAL ID/CVN, software revisions, supersessions, read/write compatibility (separate qualified evidence).
- Firmware images: generic program vs calibration vs bootloader; binary/HEX/S-record import; provenance, exact version, segment completeness, cryptographic integrity; no automatic execution.
- Calibration definitions: A2L/ASAP2, CDF, XDF, supported technical formats; table semantics, units, scaling, axes, layout and exact software-version qualification. Modified maps remain separate from verified factory references.
- Diagnostic definitions: ODX, PID/DID/MID/TID, data types, units, scaling, supported modes, session and ECU applicability, diagnostic subcodes and read-only tests.
- Network/topology and electrical information: protocol, module addresses, documented message definitions, connectors and pinouts; never treat recordings as universally portable. No raw vehicle traffic or private identifiers in shared data.
- Technical documents and software updates: manufacturer bulletins, recall applicability, hardware revisions, official firmware release references, authorized repair procedures, and source/rights status.

## Storage decision

Retain compact encrypted metadata in the signed knowledge corpus and distribute independently verified, redistributable binary assets separately (e.g. encrypted GitHub Release assets if repository permissions, policy and scale allow). Do not grow the corpus or clone history by embedding firmware files. A separate signed index should bind asset ID, byte size, hash, format, provenance and authorized download location. Uploads and index publication must reconcile atomic Git state and orphan assets; use one publication queue. No new server or repository is provisioned by this module. For large-scale storage assess quotas/retention before activation. GitHub public storage exposes sizes/activity and historical copies even for encrypted files. No raw captures in public Git or releases.

Reference formats: https://www.asam.net/standards/detail/mcd-2-mc/ and https://www.asam.net/standards/detail/mcd-2-d/. GitHub storage constraints: https://docs.github.com/en/repositories/working-with-files/managing-large-files/about-large-files-on-github and https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases.

## Current implementation

`ecu-reference.cjs` defines a read-only technical reference, deterministic digest, exact paired identification, local routing and independent-review gate for redistributable artifacts. `node --test knowledge/network/ecu-reference.test.cjs` covers seven synthetic tests. No real firmware collected, no new corpus release, no native-client integration, no independent evaluator or artifact upload service implemented by this commit. No client secrets are included. Unknown identities are suggestions for enrichment, not authorization to flash.

## Encrypted publication integration

`ecu-reference-integration.cjs` validates the optional `ecu_references` array when opening a corpus, reconstructs each canonical ID, checks source and documented variant links, and rejects duplicate or malformed records. `ecu_reference` jobs have exactly `kind`, `input`, `assessment`, and `sources`. The independent review must also bind `sourcePatchDigest` to the canonical digest of the proposed new source rows; existing sources may be cited with an empty source patch. New sources are append-only and referenced by the candidate; conflicting changes are held for review. The same queue CAS and receipt semantics apply. This is server-side wiring only: no user uploads, native clients, binary asset store, production workflow activation or actual firmware collected.

## Encrypted asset library and typed queues

`ecu-asset-library.cjs` connects independently reviewed generic firmware,
calibration and definitions to signed corpus tables `ecu_binary_objects` and
`ecu_asset_bindings`. It derives a logical hierarchy
`firmware|cartography|definitions/make/model/year/fuel/engine/controller/version`
from documented variant references, preserving unknown fuel and distinct model
years. One object (reviewed SHA-256 + size) may be referenced by multiple
vehicles, versions or categories. Identical bytes are verified before reuse;
changed bytes remain separate. This does not establish flash compatibility.

`github-asset-store.cjs` implements a release-object transport. The trusted
maintainer command `node knowledge/network/enqueue-asset.cjs UUID /private/review.json /private/generic.bin`
requires the existing content, signing, queue and GitHub credentials and an
independently reviewed descriptor and binding digest. It does not accept a
raw user request. On first actual authorized upload it uses an opaque asset
name in `technical-objects-v1` (not the latest release); objects are encrypted
with domain-separated HKDF keys derived from the content key and random GCM
nonces. No vehicle names or plaintext hash in GitHub asset names. Reuse an
existing object only after reading it back, authenticating it and comparing
its exact bytes. Cap individual plaintext objects at 64 MiB and the active
release at 900 assets initially. No automatic release rollover, garbage
collection, independent key rotation or destructive cleanup. A remotely
uploaded authorized object not yet indexed can be reused on retry; an
incomplete/starter asset requires operator reconciliation. The shared
publisher atomically commits the signed metadata, removes the queued job and
writes the receipt. Staging and index publication are separate remote operations.

Queue metadata paths now distinguish `pending/firmware/`,
`pending/cartography/`, `pending/definitions/` and matching `review/` paths;
legacy flat UUID paths and common receipts remain valid. They are created by
real jobs (Git cannot track empty directories). These paths contain only
already privacy-cleared, reviewed metadata, never raw captures. Unknown raw
firmware and cartography stay in the local private backup/validation workflow
until generic bytes and redistribution rights have independently passed review.
The server evaluator, local private intake UI, native client asset download,
key rotation and real release qualification remain to be implemented/qualified.
No physical release is created by the tests or by adding this code.
