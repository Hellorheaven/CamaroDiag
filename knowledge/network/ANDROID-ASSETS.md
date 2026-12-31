# Android technical asset library

The owner Knowledge screen exposes documentary ECU references from the existing
corpus, with make/model/model-year/fuel and kind filters. It resolves variant
IDs, canonical reference/binding IDs and unique object metadata, rejects broken
links, and never claims programming compatibility. References with no documented
vehicle variant are not included in this vehicle browser. Private imports can
be browsed but cannot trigger remote downloads. A reference can exist without
an available binary. Source identifiers and calibration ID/CVN pairs remain
visible. Unknown fuels are not inferred.

For an explicitly selected binding in the signed remote corpus, the owner can
choose a local file through Android's document picker. The sync client resolves
the binding again from its account-scoped verified cache, checks the current
signed manifest and requests the authorized key from Firebase. A newer release
requires refresh and reselection; unsupported old object keys fail closed. It
requests only the encrypted public GitHub asset ID with a bounded download and
allowlisted HTTPS redirect, no token or local filename/data. SHA-256, HKDF and
AES-GCM match the publisher wire format; the plaintext digest is independently
checked. Only aggregate byte/range/size differences are returned. The operation
never writes to an ECU or publishes an observation. Decrypted bytes and keys
are transient; no persistent binary cache on Android in this first version.
The mobile operation is bounded to 16 MiB per file (desktop: 64 MiB).

Tests: cross-language synthetic ciphertext fixture, browsing and comparison;
additional Android JUnit fixture covers publisher catalogue parsing and detached
binding rejection. No real binary, account credential or API key in fixtures.
Local pure JVM smoke checks passed; Android Gradle/Compose, JSON parser tests,
Firebase and actual GitHub downloads require the full build and deployment
qualification. No new infrastructure or branch; no corpus publication.

### Multi-candidate local analysis

In the ECU library choose **Compare candidate references automatically** and
select a single local capture. The signed catalogue is searched again from
that capture and the selected documentary scope; at most 12 deduplicated
candidate objects are fetched sequentially. An exact catalogue digest hit
does not initiate a candidate search. No local digest, URI, filename or
capture is uploaded. Android retains its 16 MiB per-image limit.

Results distinguish successfully compared references, unavailable objects,
and unequal sizes. Equal-size firmware and calibration groups are ranked
separately by positional differing-byte counts, including ties. No ECU
compatibility or file origin follows from this ranking. For individual
reference region/table analysis use the existing explicit single-reference
comparison. The local chat receives only aggregate counts, minimum
distances and documentary source IDs; model synthesis remains disabled for
attached file evidence.

Desktop equivalents (same signed release and key configuration as
asset-identify):

```sh
node knowledge-cli.cjs asset-compare-candidates <package-directory> <local-file> <vehicle.json> <minimum-sequence>
node knowledge-cli.cjs asset-candidates-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
node knowledge-cli.cjs asset-candidates-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
```

The desktop limit remains 64 MiB per image. The chat scope contains
`{vehicle,language}`; supported languages are `fr` and `en`.
The ranking covers only successfully downloaded shortlisted references,
not the entire catalogue. It never authorizes publishing or programming.

### Unknown binary structure inspection

The Android library now offers **Inspect local binary structure** independently
of signed catalogue access. The desktop command below likewise needs no
catalogue, key, network connection or vehicle identity:

```sh
node knowledge-cli.cjs asset-inspect-local <local-file>
```

The inspector divides the local image into blocks of at most 4096 bytes.
It counts uniform 00, FF and other uniform blocks and classifies non-uniform
blocks by Shannon byte entropy: below 3, from 3 to below 7, or at least 7
bits per byte. A final block smaller than 256 bytes is counted separately.
The global 00 and FF counts include the final block. Maximum file size is
16 MiB on Android and 64 MiB on desktop.

The output has no offsets, raw bytes, filename, local digest or inferred
table definitions. Entropy is not proof of encryption, compression, program
code or calibration data. The analysis does not authorize any ECU operation
or automatic publication.

For an existing signed desktop chat session, the following commands attach
only the aggregate report; they still require signed-package configuration:

```sh
node knowledge-cli.cjs asset-inspect-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
node knowledge-cli.cjs asset-inspect-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
```

On Android, the corresponding button opens the deterministic local chat
without model synthesis. No documentary source is attributed to these
statistical observations. A validated reference layout or table pair remains
a separate, reviewed knowledge object.

### Numeric sequence motifs in unknown images

The same local inspection now reports strictly increasing and decreasing
numeric sequences of 16 words under four 16-bit interpretations:
U16LE, U16BE, S16LE and S16BE. Each interpretation separates constant
nonzero step sequences from variable step sequences. The windows are
32 bytes long, non-overlapping and aligned from the start of the file.
Trailing bytes are counted but not inspected as a partial sequence.

The four interpretations concern the same underlying bytes; their counts
are not additive evidence. Flat and non-monotone windows are excluded.
The detector can miss shorter, differently aligned or non-monotone
structures; it can also flag unrelated program code or test patterns.
No offset, decoded value, scaling, unit or table definition is returned.
The counts may help prioritize subsequent documentary review, but cannot
identify a physical ECU axis, imply a tune, or authorize publication.

The existing Android inspection UI and both local desktop chat modes
display the detached counts. No generative model receives the binary.

### Extended numeric sequence scan

The original aligned 16-word window report remains available. A separate
`numericRuns` section now describes maximal strictly monotone sequences
with at least 16 values, under U8, S8, U16LE, U16BE, S16LE, S16BE,
U32LE, U32BE, S32LE and S32BE interpretations.

Every byte alignment is examined for each word width (one, two or four
alignments). A repeated value ends a run, and a change of direction shares
the turning value between adjacent runs. A constant step is evaluated
across the entire run. The report retains counts and longest qualifying
length per encoding, never the positions, values or file digests.
Signed and unsigned 32-bit values and their differences are represented
without 32-bit arithmetic overflow.

The scan is linear in file length for each fixed encoding/width, with
constant-size aggregate state. Android preserves its 16 MiB limit and
desktop its 64 MiB limit; cancellation is checked during scanning.
Counts across alignments or interpretations must not be added as
independent evidence. This does not discover verified axes, physical
units, table dimensions or calibration semantics. Older reports without
the additional numericRuns section remain readable by the desktop chat.

### Two-axis grid hypotheses and reviewed geometry overlap

The local inspection additionally reports ordered pairs of dimensions
from {4, 8, 12, 16, 24, 32}. It scans both byte alignments and increasing
and decreasing directions for U16LE, U16BE, S16LE and S16BE.
A candidate is two adjacent reset-separated strict monotone runs in the
same direction, followed by enough words for a rectangular grid.
Up to eight evenly distributed grid samples are examined for variation.
At most 4096 eligible candidates are sampled per encoding; the report
explicitly records the full eligible count and whether sampling was
truncated. Different encodings, directions and alignments can overlap.

This heuristic cannot recognize arbitrary layouts, mixed-width tables,
axes separated by gaps, constant sampled grids or every possible dimension.
It does not establish a map's existence, units, axis scaling or ECU function.
No offset or value is exported into the inspection or chat report.

After local inspection, Android can compare the aggregate shape hints
against a specifically selected signed calibration binding. Desktop:

```sh
node knowledge-cli.cjs asset-review-shapes <package-directory> <binding-id> <local-file> <minimum-sequence>
```

This geometry-only review does not download the reference image. It uses
reviewed table-pair metadata for the chosen binding, including when that
binding appears on the candidate side. Both axes and grid must be
contiguous in that image, use the same supported 16-bit encoding, and have
supported dimensions. The result deduplicates geometry and lists the
documentary source IDs. Common geometry is not identification of a
particular table, and no overlap is not proof of absence.

### Bidirectional reviewed table comparisons

A single independently reviewed table pair can be used in either direction.
Both exact image digests are still required. When comparing in reverse,
the two independently reviewed encodings are exchanged, and the reported
numeric deltas are relative to the selected reference. Two separate
matching directional definitions are treated as ambiguous rather than
chosen silently. Unknown local images remain ineligible for engineering
value interpretation. Existing axis alignment and numeric validation rules
continue to apply.

### Exact raw field identity in another image

An explicit detailed comparison against a signed calibration reference now
checks for raw identity hints if the local image is absent from reviewed
table pairs. The reference-side field ranges are taken only from reviewed
definitions involving that exact signed image, in either orientation.
Equivalent reference-side raw definitions are deduplicated.

The values field is the search anchor. A candidate must preserve its exact
bytes, every documented axis field and their relative spacing. Required
missing axes, overlapping fields, anchors shorter than 16 bytes or anchors
with fewer than four distinct byte values are not searched. Unique matches
at the original file position and unique relocated matches are distinguished
from multiple matches and no match. The result is a raw-byte observation,
not a verified definition of the unknown image.

The local matcher uses a linear-time byte-pattern search, with a limit of
64 definitions, 256 MiB of cumulative file-scan budget and 256 anchor hits
per definition. Incomplete searches cannot report unique identity. The
report contains only documentary names, dimensions and status; no local
offset, raw values, digest or filename is returned. The detailed Android
comparison and the desktop asset-compare command display these hints;
the local comparison chat receives a detached report. Existing multicandidate
ranking does not trigger this additional scan. No publication or ECU operation
is authorized by a raw match.

### Unchanged axes with a potentially modified region

When the exact values-field search finds no match or its anchor is too weak,
the local matcher may perform a separate search of the reviewed axes. The
required axes must exist and all reviewed fields must be nonoverlapping.
The largest axis must contain at least eight bytes and four distinct byte
values, and the total axis size must be at least sixteen bytes. Scalar
definitions are not eligible. The same relative spacing is required and
the entire presumed values field must fit in the local image.

The axis search shares the existing 256 MiB cumulative scan budget and
256-hit cap per search. A unique complete axis match permits only a count
of changed and compared bytes in the presumed values region. Multiple
matches, missing axes, weak patterns, exhausted budgets and incomplete
searches do not produce a numerical difference count. Exact matching and
axis-only observations remain separate statuses; the latter cannot promote
an unknown file to a reviewed table pair. No local displacement, decoded
value, physical unit or calibration instruction is returned. The detailed
comparison and local chat display the observations on Android and desktop.

Thresholds are conservative heuristics, not a calibrated confidence score.
They may miss valid tables or find unrelated repeated axes, and do not
establish that the presumed region implements the reviewed table's function.

### Unchanged values with changed axes

When an exact values-and-axes match is not found, and the separate axes
search is either unavailable or returns no match, the matcher can search
for the exact reviewed values field alone. Its anchor must meet the
existing minimum length and diversity thresholds; all required axes must
exist in the reviewed definition and all presumed fields must fit at the
same relative displacement in the local image.

The result is a separate `valuesHint` observation. Only a complete unique
match may include the aggregate number of compared and changed axis bytes
and the number of differing axis fields. Ambiguous, absent, budget-limited
and incomplete matches carry no counts. This extra search shares the
existing cumulative scan budget and hit limit, and does not run after an
ambiguous or incomplete exact/axis search.

Desktop and Android show these observations separately from exact
identity and unchanged-axis hints. Both local chat implementations check
the report dimensions, status and file-size bounds before interpretation.
A raw match is not a calibrated probability or a verified local table
definition. If both values and axes differ, no identity is established.
No address, physical value, scale or publication permission is provided.

### Cross-reference corroboration and local chat

The explicit Android operation "Corroborate tables across references" and
desktop command `asset-corroborate-tables` examine at most four distinct
calibration binaries from a dedicated twelve-object exact-scope shortlist.
Eligibility is applied before object deduplication and truncation, so general
firmware candidates cannot hide reviewed calibration references. A binary
with eligible aliases in different controller/OS/variant groups is excluded.
Comparable groups are prioritized by their distinct object count (capped at
four for ordering), then same-size object count. Only authenticated bindings
with reviewed table definitions and an unambiguous scope are eligible.
Candidate counts in the corroboration report refer to the dedicated eligible
selection, not all firmware and calibration candidates. Each reference is
processed sequentially against the same local snapshot.

The matcher emits unique-match geometry only to a trusted in-process
aggregator. Identical reviewed table identity, dimensions, controller
scope and role-aware local field ranges are required for corroboration.
A binary is counted once per geometry regardless of repeated definitions.
Competing geometries remain visible; absence of a match is not a
contradiction. Complete raw matches are distinguished from partial
axis-only or payload-only observations. Distinct binaries do not establish
independent documentary sources.

The detached report exposes documentary labels, dimensions, counts and
coverage only. It never contains offsets, object IDs, local digests or raw
bytes. Desktop commands `asset-corroboration-chat-live` and
`asset-corroboration-chat-gui` use the same arguments as
`asset-candidates-chat-live`; Android offers an explicit local-chat button
for the matching vehicle context. Both validate report bounds and
consistency before explanation. No model provider receives the report,
and no result is eligible for automatic publication or programming.

The reference cap, shortlist cap and per-reference scan budget can leave
unexamined definitions; a report is not an exhaustive catalogue search.
The Android operation refuses a signed-release change during the batch.

### Qualitative corroboration levels

The local report distinguishes isolated observations, concordant field
geometry, complementary partial support (axis and payload observations
from different binaries at the same local geometry), repeated full raw
identity, and competing local geometries. Duplicate observations from the
same binary do not qualify as complementary or repeated support. Competing
geometry takes priority even when a particular location has repeated full
identity.

These levels describe observed evidence, not calibrated confidence
probabilities or independent-source verification. The local chat validates
the reported level against its support flags and counts. No level bypasses
the independent documentary, privacy and rights review already required by
the publication queue for ECU table definitions.

### Enriching reviewed table definitions

A trusted maintainer can inspect a pair of existing signed generic calibration
bindings with:

```sh
node knowledge/network/enqueue-table-review.cjs inspect <binding-a> <binding-b>
node knowledge/network/enqueue-table-review.cjs enqueue <job-uuid> <reviewed-change.json>
```

The first command requires the protected repository token and authorized
content key; the second additionally requires the separate queue key. The
CLI verifies the current signed package using the embedded release public
key. No signing private key is needed for admission. It is not a client
endpoint and must not receive vehicle captures or model-generated review
attestations.

Inspection returns the canonical orientation of a new pair or the existing
orientation, permitted shared documentary sources, image sizes, prior pair
ID and already reviewed table IDs. A legacy pair defined in both directions
is held for independent review. The inspector does not generate engineering
definitions.

For a new pair, an independently reviewed `ecu_table_pair` change is used.
For an additive extension, use `ecu_table_pair_extension` with
`expectedPairId`, the full next pair input and an independent assessment
containing the existing eight review flags plus an `extensionDigest`
computed as the canonical digest of
`{expectedPairId,pairId:makePair(input,corpus).id}`.
The assessment must be derived from an actual review of both generic images
and supporting documentation, not from local matching scores. Existing
definitions and source IDs must be preserved; renamed duplicates with the
same paired value-field ranges are rejected. Shared axes alone do not count
as duplicate definitions.

Both change types use the existing encrypted `pending/definitions` queue.
At publication, the worker rechecks against the current signed corpus.
An equivalent reverse pair or exact extension replay is a no-op; stale or
conflicting changes move to `review/definitions`. Legacy double-direction
records remain readable but cannot be extended automatically. The wire
format of the published pair does not change, so clients can consume an
extended pair through their existing signed-release synchronization.

This implements trusted review intake and publication, not automatic
upload of local discoveries. Unknown user files and their fingerprints
remain local. An independently verified, redistributable generic artifact
must already be present before table definitions can be admitted.

### Community requests for documentary table coverage

The Android community panel now offers compatible documentary calibration
pairs drawn from the signed catalogue. The desktop contribution adapter
offers `requestTableReview(requestId, referenceBindingId, candidateBindingId)`.
Both submit through the existing authenticated `/v1/community/submit` route
using the separate `camarodiag-table-review-request-v1` contract.

The request contains exactly the schema, request UUID, kind, explicit
confirmation and two canonical catalogue binding IDs. It carries no local
file, fingerprint, offset, byte count, match score, vehicle context, free
text or client assessment. The server verifies the current signed catalogue
and shared documentary scope before admission. Existing participation,
entitlement, daily rate limits, private encrypted storage, UUID idempotency
and withdrawal checks apply. No new Firebase database is introduced.

The worker routes these requests to `documentary_table_review`, without
calling the model evaluator, creating a community mapping or creating a
publication outbox. User confirmation cannot resolve the review. The
trusted runtime's `tableReviewTargets(limit)` method deduplicates active
requests by their catalogue pair and resolves those targets against the
latest signed package. It returns documentary target descriptions, not
account IDs, private proposal IDs, request counts or timestamps. This
method is not exposed as an HTTP route.

An independent maintainer can then review the generic images and use
`enqueue-table-review.cjs` to submit the verified definition or additive
extension. That documentary publication is independent of private request
records. No user request can automatically authorize it. Automatic
resolution of new requests after verified documentary enrichment is now
implemented as described below. The bounded documentary draft generator and optional signed-review worker
are described below. Independent source review remains required.
No raw discovery or unknown user artifact is uploaded by this workflow.

### Automatic documentary coverage reconciliation

For new requests the trusted admission service records a private baseline
from the current signed package: sequence, canonical pair orientation,
prior pair ID (or absence), prior table IDs and sources. The client cannot
supply this baseline. It is not part of the idempotency digest, and a retry
with the same request UUID cannot replace the original baseline.

During the existing private runtime's worker tick, a newer verified
package may satisfy a pending documentary request. A new pair must exist,
or an extension must contain more tables and reconstruct the exact old
pair using its original sources, orientation and table definitions. A
newer sequence alone, a replacement, a missing table or an ambiguous
double-direction pair is insufficient. Legacy requests lacking a baseline
remain held; no retrospective baseline is invented.

The private store rechecks participation, entitlement and pending status,
then atomically records `documentary_resolved`, the release sequence and
added table count, removing the private payload and baseline. This is
not the `published` status of a community contribution. No outbox or
remote write is created by reconciliation. Withdrawal and participation
revocation still prevent closure of pending requests. Android displays
the new status and the signed release to synchronize; the desktop client
receives the same status from the existing review API.

### Numeric preflight for documentary definitions

The trusted maintainer CLI now provides:

```sh
node knowledge/network/enqueue-table-review.cjs preflight <independently-reviewed-change.json>
```

The CLI verifies the signed catalogue and both exact generic calibration
images through the existing authenticated object reader. New tables are
checked independently on both images for complete required axes,
nonoverlapping fields, finite decoded values and strictly monotonic axes.
Changed axis values are allowed: this is a validity check of each image,
not a cell-by-cell comparison. An additive extension checks only the new
tables; an exact already-integrated replay requires no image download.
The CLI's enqueue command requires a passing preflight for a new change.
Direct trusted queue APIs remain subject to the independent review
contract and publication worker checks.

The report contains table IDs and check statuses, not decoded values or
file offsets. Numeric validity does not prove a table's engine function,
units, documentary origin or redistribution rights, and never generates
independent review attestations. No programming or automatic publication
authority is conferred by the preflight.

### Documentary draft generation and signed review worker

A trusted maintainer can ask for a candidate definition using:

```sh
node knowledge/network/enqueue-table-review.cjs draft <binding-a> <binding-b>
```

The draft generator uses only previously reviewed table pairs in the
verified catalogue. It composes two definitions through the exact same
generic intermediary binding, with matching table ID, labels, dimensions,
units and complete intermediary field encodings. Each proposed path must
have a common documented controller, OS, variant and source across all
three bindings. It examines at most 32 intermediary bindings, preserves
existing tables and sources, and holds conflicting definitions and
duplicate value geometries. Limits on tables, cells and sources are
reported as truncation. Witness paths are documentary provenance, not
independent evidence or a new numerical calibration measurement.

The draft is not a reviewed change and contains no assessment flags or
publication authority. It does not infer a table's function, offsets or
units from an unknown binary. The trusted runtime also exposes
`tableReviewDraft(request)` to its host, not to clients or model tools.

An optional `documentaryReview` configuration of
`openContributionRuntime` enables processing of at most four distinct
catalogue targets per tick. The private store supplies only the canonical
pair IDs of still-admitted requests; a rotating in-memory cursor prevents
one waiting target from monopolizing the batch. The cursor resets on
restart. The worker accepts either a trusted `resolveReview` callback or
an isolated `directory`, plus `trustedReviewers`, a Map of independent
Ed25519 public keys. Exactly one provider must be configured.

For the directory provider, the administrator provisions an absolute
private directory outside any Git checkout (0700 on POSIX). Files are
named using `reviewFileName(target)` from
`table-review-directory.cjs`: a digest of the two sorted public
catalogue binding IDs. Dossiers are regular 0600 files, at most 1 MiB,
with no symbolic or hard links. Missing files mean a review is still
awaited. Reviewers should write a temporary file and atomically rename
it into place. Windows ACLs need independent deployment qualification.

The independent reviewer must actually inspect the documentation, both
generic images, technical applicability, privacy and redistribution
rights. The application cannot assert that those checks occurred merely
because a draft or statistical match exists. After independent review,
the external reviewer can use `statement(corpus, sequence, request,
change, keyId, documents)` and `signedBytes(statement)` from
`table-review-attestation.cjs` to construct the signed statement.
`documents` is the ordered list of reviewed source IDs and SHA-256
digests of the reviewed documents; source catalogue records are also
bound by digest. The independent reviewer signs the returned bytes using
their separately held Ed25519 private key. The dossier format is exactly
`{statement, change, signature}`, with a canonical base64 signature.
No private key belongs in the dossier, runtime or directory. The runtime
verifies the signature and source metadata, not the contents of the
external source document; responsibility for the document digest and
semantic review remains with the independent signer.

The worker verifies the current signed package, checks the independent
signature, and repeats the existing authenticated numeric preflight on
both generic images before enqueueing. It uses a deterministic job UUID
derived from the generalized reviewed change, not from a participant or
request. The queue's attested admission verifies the proof again
against the exact signed package in the Git CAS snapshot.

Attested queue envelopes (schema 2) retain the statement and signature.
The final publisher rechecks the allowed reviewer key, the proof and
source metadata, and the exact additive change. Later unrelated releases
are allowed only if the relevant source records and the change remain
valid; rollback, source changes, conflicting definitions and removed
reviewer keys hold the job for review. A new valid proof may re-admit the
same held change. Unsigned replacement of an attested job is rejected.
The encrypted publication receipt retains the statement and signature.
Existing explicitly trusted manual review jobs (schema 1) retain their
existing behavior; the new automated path does not use that legacy
admission method.

Configure the same independent reviewer public keys in the host and the
main-only publisher. The optional GitHub repository configuration
`KNOWLEDGE_DOCUMENTARY_REVIEWERS` is a JSON object mapping reviewer
IDs to Ed25519 public PEM strings, supplied through the workflow secret
of that name. Release signing keys cannot also be reviewer keys.
Without configured reviewer keys, attested jobs remain deferred rather
than being published without verification. Deploy the compatible final
publisher before enabling the optional documentary worker. No new
Firebase database or client API is required.

The draft generator and review orchestration are implemented, but no
independent evaluator is provisioned by this change. Autonomous
interpretation of previously undocumented tables, acquisition of
redistributable source documents, external semantic review and the
production deployment remain separate work.

### Unsigned review dossiers and automated preparation

For a candidate documentary pair, the trusted maintainer can run:

```sh
node knowledge/network/enqueue-table-review.cjs dossier <binding-a> <binding-b>
node knowledge/network/enqueue-table-review.cjs verify-signed <signed-dossier.json>
node knowledge/network/enqueue-table-review.cjs enqueue-signed <signed-dossier.json>
```

The dossier command derives a documentary draft from previously reviewed
pairs and preflights the proposed additions against both authenticated
generic images. Only additions passing numeric validation appear in
`proposal.input`; failed additions remain visible in the draft and
numeric report. Existing definitions and their sources are retained.
The proposal identifies its exact prior pair and canonical next pair
digest. Its source list is limited to sources needed by the retained
proposal, and identifies the catalogue digest and required external
document digest for each source.

The dossier contains no independent assessment, signature or authority
to publish. Numeric validation alone never establishes documentary
meaning, scope, privacy or redistribution rights. A dossier can be used
as a starting point for the independent review described above, not as
a reviewed change. Signed verification and signed enqueue both require
`KNOWLEDGE_DOCUMENTARY_REVIEWERS` and check the current signed package,
independent signature and numeric preflight. Signed enqueue uses the
attested queue admission and its deterministic job ID.

The trusted runtime exposes `tableReviewDossier(request, {signal})`
for explicit preparation. With the optional documentary worker configured,
`documentaryReview.prepareDossiers: true` additionally prepares a dossier
when the independent provider returns no signed review. When using the
private directory provider, the runtime writes a separate
`draft-<pair-digest>.json` file with mode 0600 on POSIX, atomic replacement
and a 1 MiB size bound. The signed provider reads only
`review-<pair-digest>.json`, never the draft. A callback-based provider
must supply a trusted `deliverDossier` callback to enable this option.

Automatic preparation is off by default and bounded by the existing
four-target worker tick. Waiting targets use a bounded in-memory delivery cache described below;
there is no persistent draft cache. No user snapshot, fingerprint,
account identity or private request record is supplied to the dossier
provider. The separate independent reviewer and production keys must
still be provisioned; the worker does not autonomously attest previously
unknown engineering definitions.

### Cached dossiers, source file verification and local semantic advice

The optional documentary worker keeps an in-memory LRU of successfully
delivered dossier targets (64 entries by default, configurable via
`documentaryReview.dossierCacheLimit` from 0 to 256). It is invalidated
whenever the signed release sequence or canonical catalogue digest changes.
Ordinary deliveries expire after six hours; deliveries whose optional model
was unavailable expire after ten minutes, avoiding repeated binary downloads
during a model outage. A failed delivery is not cached. The independent
signed-review provider is still consulted on every selected target. The
cache contains no raw bytes or private request records, is not persistent
across a restart and does not authorize or accelerate signed publication.

For optional local verification of source evidence, configure
`documentaryReview.documentsDirectory` on the trusted runtime, or
`KNOWLEDGE_DOCUMENTARY_DIRECTORY` for the signed review CLI commands.
The administrator provisions the exact independently reviewed source
documents in a private absolute directory outside Git. The filename is
`documentFileName(sourceId)` from `table-review-documents.cjs`, not a
user-provided path or original filename. It is derived from the canonical
source ID. The verifier checks regular private files (0600 on POSIX),
rejects symlinks and hard links, streams SHA-256 without exporting document
contents, and limits each document to 32 MiB, each review to eight documents
and a total of 128 MiB. A missing or mismatching file holds the review
before numeric preflight and queue admission. This optional gate runs
on the admitting host, not on the final GitHub publisher; the latter
continues to verify the attestation and source catalogue records.
A matching file proves byte identity only, not origin, semantic accuracy,
privacy clearance or redistribution rights.

For optional semantic advice on unsigned dossiers, the trusted host may
configure:

```js
documentaryReview: {
  // Existing signed-review provider and independent public keys required.
  directory: "/srv/camarodiag/private-reviews",
  trustedReviewers: reviewerPublicKeys,
  prepareDossiers: true,
  dossierCacheLimit: 64,
  documentsDirectory: "/srv/camarodiag/private-documents",
  localAdvisor: {
    model: "your-installed-local-model",
    localOnlyAcknowledged: true,
    timeoutMs: 30000
  }
}
```

The existing local Ollama adapter uses the fixed loopback endpoint. The
host must independently ensure the installed model is local-only; loopback
alone is not proof of no upstream access. No remote model fallback is
enabled for this review path. The model receives at most twelve proposed
table labels and units and three short excerpts per table from signed
documentary records with shared sources and exact documented variants.
It never receives image bytes, field offsets, binding IDs, private request
records or vehicle captures. Generic lexical matches, sensitive strings
and operational instructions are excluded from excerpt selection. Each
proposed table must have a real reviewed intermediary witness: both
catalogue pairs must be unambiguous and their table IDs, labels, shapes
and intermediary field encodings must agree with the exact proposal.
An excerpt must cite a source shared by that table's witness, with a
documented variant common to all three bindings. Sources carried over
from previously reviewed tables do not qualify on that basis alone.

The normalized record and source metadata must both declare the source
reviewed (`document_reviewed`) and provide a nonblank source locator.
Indexed excerpts, diagnostic-code-dependent records, protocol or
symptom conditions, explicitly safety-critical content and records
requiring individual applicability verification are excluded. This is
a conservative evidence selection policy, not a guarantee of document
accuracy. No eligible evidence is a valid outcome.

The production adapter receives only a validated token packet. The host
keeps the mapping to catalogue records and validates all returned tokens.
The local provider also validates the packet again at its own egress
boundary; additional fields or unknown tokens are rejected. The older
trusted host advisor interface remains supported with detached copies,
but the built-in provider does not receive the corpus or full dossier
when called by the annotation path.

The model returns only table and excerpt tokens and one of three statuses:
`possible_support`, `possible_conflict` or `insufficient_evidence`.
The host validates the token references and adds the advisory to the
unsigned dossier, with independent review and publication restrictions
unchanged. A missing model or invalid response leaves the original
proposal available with `model_unavailable`; no model output can sign
or publish a definition. This is documentary label/units triage, not
autonomous reverse engineering, nor an independent semantic attestation.

These options are disabled unless configured by the trusted host. No
production model, evidence files, reviewer keys or cloud deployment
are provisioned by this change.

### Explicit local documentary advisory command

The trusted maintainer can prepare an annotated unsigned dossier without
starting the community runtime:

```sh
# Configure the already installed local-only Ollama model.
export CAMARODIAG_LOCAL_MODEL=your-installed-local-model
export CAMARODIAG_LOCAL_ONLY_ACK=1
node knowledge/network/enqueue-table-review.cjs dossier-advice <binding-a> <binding-b>
```

The same protected signed catalogue configuration as the ordinary
`dossier` command is required. The model path is opt-in; the original
`dossier` command does not invoke a model. No queue key or reviewer private
key is needed. The command performs authenticated numeric preflight,
selects only qualifying documentary evidence, and returns an unsigned
dossier with the advisory or a no-evidence/model-unavailable status.
It never enqueues a publication. The local model and source corpus
must be provisioned independently.

### Desktop community operator commands (Windows and Linux)

The local knowledge CLI now exposes the existing authenticated community API.
Run `node knowledge-cli.cjs --help` for the participation notice and commands.
The host supplies `CAMARODIAG_COMMUNITY_ORIGIN` and an already authenticated
`CAMARODIAG_COMMUNITY_TOKEN` through the process environment. The CLI does not
perform Firebase sign-in or persist the token. Use a private terminal.

```sh
node knowledge-cli.cjs community-status
node knowledge-cli.cjs community-enable --accept-community-sharing-v1
node knowledge-cli.cjs community-reviews 0 25
node knowledge-cli.cjs community-request-table <request-uuid> <binding-a> <binding-b> --confirm
node knowledge-cli.cjs community-withdraw <proposal-uuid> <revision> --confirm
node knowledge-cli.cjs community-disable --confirm
```

A table review sends only the canonical generic catalogue binding IDs and
request UUID. Repeat the same UUID after an uncertain response. No local
file is sent and no model can invoke these commands. The server independently
checks participation, entitlement, current catalogue and review state.
The existing `community-confirm` command cannot resolve a documentary review.
Use `community-detail <proposal-uuid>` to inspect the exact validated technical
payload and current revision before confirming an eligible technical observation.

For a separate graphical session, supply a signed package and a local
`chat-scope.json` containing exactly `{vehicle,language}` with make, model,
year, engine and fuel in the vehicle scope:

```sh
node knowledge-cli.cjs asset-review-targets <package-directory> <vehicle.json> <minimum-sequence>
node knowledge-cli.cjs community-gui <package-directory> <chat-scope.json> <minimum-sequence>
```

Open the printed private loopback URL. The browser receives a temporary
session token, not the authenticated account bearer. The host preselects
at most twelve documentary pairs from the signed catalogue; no file capture
or binary download is needed. The GUI supports participation, requests,
review history, detail, technical confirmation and withdrawal. A request
UUID remains stable during the session; copy it if a lost acknowledgement
requires explicit retry from the CLI. The GUI closes on credential change
or inactivity. No browser storage, remote browser API or chat/model access
is enabled. This does not implement desktop account login.

### Documentary request retries across catalogue releases

For a previously admitted request, a retry using the same account, UUID and
canonical payload retrieves the existing private status before checking the
current catalogue. This works even if a later signed release removes the
target or the catalogue service is temporarily unavailable. New requests
still require the current signed catalogue check. A changed payload under
the same UUID is rejected. The read rechecks entitlement and enabled
participation under the current revision; a withdrawn request remains
withdrawn and is never restarted by a retry. The original signed baseline
is not replaced. No extra private request data is returned.
