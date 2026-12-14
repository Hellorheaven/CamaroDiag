# Private Knowledge import

Unreviewed research is plaintext **only on a trusted private POSIX host**.
It must not be committed to CamaroDiag, Knowledge, uploaded as a GitHub
artifact, or shared with ordinary clients. The historical encrypted research
archive remains unchanged. This importer does not accept raw user ECU
captures over a network. Windows and Android clients do not host the
private intake; Windows ACL qualification is not implemented.

```sh
install -d -m 700 /srv/camarodiag-intake
export KNOWLEDGE_INTAKE_DIR=/srv/camarodiag-intake
node knowledge/network/knowledge-import.cjs --help
node knowledge/network/knowledge-import.cjs import /private/source.pdf /private/metadata.json
node knowledge/network/knowledge-import.cjs batch /private/manifest.json
node knowledge/network/knowledge-import.cjs list
```

Files are identified by their SHA-256 inside the private host. Exact bytes
are stored once even when different sources refer to them. Provenance records
and immutable submission receipts are separate. A format hint is not a
semantic classification or permission to redistribute. No archive is
automatically extracted. Batch manifests list at most 100 explicit relative
files, and each file is bounded to 64 MiB.

A trusted independent reviewer prepares a documentary patch in the existing
`{kind:"documentary",entries,sources,assessment}` format (entries and
sources use `{expectedDigest,record}` operations), or an asset review in
`{kind:"asset",descriptor,assessment,referenceIds}` format. Review the
actual source bytes, provenance, scope, privacy, rights and technical output.
The application does not assert these checks merely because the model
suggests them. The reviewer signs the exact statement from:

```sh
node knowledge/network/knowledge-import.cjs review-statement <record-id> /private/approved-payload.json <reviewer-key-id>
node knowledge/network/knowledge-import.cjs promote <record-id> /private/signed-review.json
```

The signed review is exactly `{statement,payload,signature}` with the
base64 Ed25519 signature over the returned UTF-8 signingBytes. The host
uses the existing independent public-key allowlist. It requires the
existing protected repository token and content key, and for promotion
the existing queue key. No production signing private key is required.
The local review binds the original bytes and exact approved output;
raw source IDs and private provenance are never copied to the queue.
Documentary patches are prevalidated against the signed catalogue.
Approved generic assets use the existing encrypted object store and
deduplication; the existing publisher signs the next corpus. A local
submission receipt is not a publication receipt. It prevents exact
replays from duplicating work after an acknowledged admission.

This is a trusted host CLI, not an Internet upload endpoint or a deployed
service. Keep the directory on a protected host and back it up according
to the local data policy. No automated semantic approval, source acquisition
or client binary upload is enabled by this change.

### Historical research recovery

On the protected intake host, `knowledge-import.cjs recover-historical`
recovers and authenticates the existing encrypted historical archive, then
imports its individual files into the private plaintext intake. It uses
only the existing protected queue key and repo token. Alternatively,
`import-archive <restored-research.tar.gz>` reads a local restored archive.
The bounded tar parser checks every member before importing any content,
rejects links, traversal and duplicate paths, and does not extract paths
onto disk. Each source remains awaiting review. Reruns deduplicate bytes
and source records. The historical remote backup is unchanged.

### Local research candidate inventory

`knowledge-import.cjs analyze <record-id> [offset] [limit]` provides a
bounded private review inventory for OBDex DTC JSONL and OBDb research
signal JSON. The parser preserves original title, source references,
license attribution, format and scope hints. Exact duplicate candidates
are counted and conflicting definitions are explicitly held. The inventory
never runs a diagnostic command or evaluates a supplied formula. It does
not infer vehicle applicability from source names or upstream review.
Unsupported documents, archives and binaries remain manual review items.
These reports are private and unsigned; they cannot be promoted as-is.

### Durable promotion retries

Before submitting a reviewed change, the local host stores an immutable
intent containing the queue job ID and exact approved change digest. If an
acknowledgement is lost, the same signed review can recover the authenticated
remote status without re-uploading. An earlier review may recover an existing
job but cannot admit a new job after the catalogue changes; a current
signature is required when the remote job is absent. Neither the local
intent nor raw source metadata is copied into the shared corpus.

### Global inventory

`knowledge-import.cjs inventory [all|dtc|signal] [offset] [limit]` scans the private intake once per invocation. It groups generic DTC candidates by code and exact normalized bilingual label, and signal candidates by upstream repository, request header, mode, parameter and signal ID. Different format or scope constraints remain separate variants. Every variant retains its per-file source evidence; conflicting alternatives are not discarded. No group proves applicability or grants publication rights. Inventory is bounded to 1000 files, 256 MiB read and 50000 observations; it fails explicitly rather than silently dropping excess records.

### Corpus coverage comparison

`knowledge-import.cjs compare-corpus [priority] [offset] [limit]` reads the current signed catalogue using the existing content key. It distinguishes an exact primary DTC reference, a related/conditional mention, and an absent identifier. Signal matches require an explicit structured `signal_reference` with the exact upstream repository and addressing identity. Matching a label or URL never implies the same vehicle scope or proves a new candidate. Conflicts, new coverage and existing-definition checks are ranked separately. The report remains local and does not enqueue anything.

### Generic PID definitions

The collected OBDex Mode 01 and Mode 09 YAML subset is parsed without a general YAML runtime. Formula text is preserved, never evaluated. Generic PID identities are separate from manufacturer-specific signal definitions; the corpus comparison only recognizes explicit `pid:<mode>:<parameter>` topics. Identifier-bearing Mode 09 definitions are tagged; no VIN or serial values are read or collected. The parser reports the exact Git blob hash of the input without asserting its upstream provenance or license. All definitions remain unsigned review candidates.

### Firmware and calibration source references

The historical asset source index is integrated as `asset_reference` groups. The parser retains repository, branch, pinned tree, path, claimed rights, declared size and Git blob SHA. Empty, malformed or unsupported files are excluded with a count. References are not downloads. Identical SHA-1/extension/size metadata is only an index grouping, not verified binary deduplication. The corpus comparison counts same-size objects but never claims binary identity or compatibility. Source review is required before actual authorized files can be imported and checked.

### Multiple reviewed batches per source

A private source may be reviewed incrementally. Each independently signed output has an immutable local intent and receipt keyed by its approved payload digest. Legacy single-submission records remain replayable. `knowledge-import.cjs submissions <record-id>` lists each job and whether it is prepared or submitted. A receipt does not mark the entire source as reviewed, and does not prove publication. At most 100 additional distinct review slots are permitted per source.

### Review dossiers and documentary drafts

`knowledge-import.cjs review-dossier <record-id> [offset] [limit]` reopens the exact local source and relates every candidate to the global inventory and current signed catalogue. Each row exposes its selection IDs, conflicting alternatives count, source evidence and required review checks. `draft-documentary <record-id> <selection.json>` accepts `{items:[{groupId,variantId,candidateDigest,sourceUrl}]}` for up to 100 selected rows. It reconstructs the exact source candidate, prepares only generic documentary labels with unknown vehicle scope and holds conflicts, existing generic references, identifier definitions, manufacturer signals and binary references for specialized review. The draft has no assessment or authority; the existing publication engine rejects it as-is. Formula values and active signal definitions are not inserted. Complete the source, rights, meaning and scope review, then sign the exact approved output using the existing workflow.

### Private binary identification and comparison

`knowledge-import.cjs asset-check <record-id> [vehicle.json]` compares an imported file's verified local SHA-256 and length against the signed generic asset catalogue. Exact matches include documented logical vehicle paths; same-size counts alone never establish identity. The optional scope uses the existing exact vehicle identification rules. `asset-structure <record-id>` and `asset-compare <reference-record-id> <candidate-record-id>` run locally without keys or network, returning aggregate binary structure or positional comparison. Raw bytes, fingerprints and decoded values are not exported. A comparison cannot establish physical origin, ECU compatibility or publication rights. Text formats and archives are not treated as raw binary images.

### Publication status after admission

`knowledge-import.cjs publication-status <record-id>` checks all exact prepared batches in one authenticated remote queue snapshot using only the existing queue key and repo token. It distinguishes pending, held for review, published (with signed release sequence), cancelled, missing and changed review. Local receipts are not modified; legacy jobs without the original change digest remain unconfirmed. The operation never resubmits, writes to Git, decrypts the production corpus or declares the entire source reviewed.

### Organized Knowledge firmware and cartography intake

For an existing, authorized local checkout of CamaroDiag-Knowledge, use
the existing `index-local-assets` command with the actual pinned tree SHA.
Then `plan-organized-assets <index-record-id>` finds normalized files under
`pending/firmware` and `pending/cartography`, retains all model years,
and lists private same-reference comparison cohorts across years. A cohort
is only a review lead, not a declaration of binary equivalence. Unknown
classification stays visible and is not included in comparison cohorts.

When copying is authorized, run
`acquire-organized-assets <index-record-id> <absolute-local-checkout> --permission-to-copy`.
This reuses the existing verified local Git acquisition in bounded batches.
No remote fetch, raw file upload, automatic approval or deletion occurs.
The current public raw deposit must not be interpreted as a validated
corpus or as evidence that its contents are safe to redistribute.
Keep raw inputs in private intake and use the existing independent review
and encrypted object publication process for verified generic assets only.

After private acquisition, `compare-organized-assets <index-record-id>`
compares every pair in the raw .bin reference groups, bounded to 256 pairs
and 512 MiB of pair input. Missing private acquisitions are reported rather
than fetched; each matched source is rechecked against its pinned Git blob.
For unequal lengths differing by at most 4096 bytes, the private comparison
also reports end-aligned overlap statistics. A boundary alignment is a
hypothesis only; no bytes are removed or changed, and neither overlap nor
reference identity authorizes deduplication of nonidentical objects.
