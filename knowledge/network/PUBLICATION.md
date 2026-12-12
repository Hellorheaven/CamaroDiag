# Encrypted GitHub publication queue

No PostgreSQL or branch per submission is required for the Git publication queue. Community intake now additionally needs a separately provisioned private service. All writers must use the same Git branch CAS; do not use a whole-tree replacement or force-push. The knowledge distribution repository retains the three signed package files plus encrypted `pending/`, `review/`, `receipts/` objects with server-generated random UUID names. No source names or user information in paths, messages, logs or issues. The repository is public: ciphertext, activity, sizes and historical copies are visible. Never put personal or pseudonymous data in Git, even encrypted. Raw proposals, account/consent records, and any mapping from a person to a queue UUID remain outside this public repository.

## Admission and review

The server-side authenticated evaluator must independently check entitlement, participation, evidence, technical scope, rights, privacy and safety, normalize a patch and bind the review to its exact digest. `enqueueReviewed(id,change)` is a **trusted server API**, not a callable client endpoint: client-supplied assessment flags must never be accepted. Documentary imports use `enqueue-documentary.cjs UUID /private/reviewed-patch.json` (use a stable random UUID for retries). Community jobs contain normalized catalogue codes and trusted assessment only; use arrays for catalogue sets. Never enqueue raw observations, identifiers, VIN, hashes of VIN/UID or personal metadata. Independent assessment of reidentification risk is mandatory. The existing private admission/participation contract and no-diagnostic-data-in-Firestore rule remain. The separate private contribution runtime implements authenticated intake contracts, encrypted private mapping, and guarded worker admission; it is not a deployed Firebase service. The adapter exposes `cancel(id)` and `replaceReviewed(id,expectedHash,change)` for trusted documentary/ECU jobs. Community jobs use `pending/community/` and `review/community/`; they cannot be replaced by the generic review API or processed by the generic drain. Their worker must hold private admission through `processOne` and recheck entitlement before CAS. A cancelled UUID has a tombstone even if the submission arrives later. A successful cancellation commit before the publication commit prevents publication. A private consent change is not atomic with Git: the intake service must coordinate cancellation and acknowledge it only after CAS; publication that already won cannot be retroactively recalled. Do not enable client admission until this is wired and qualified.

## Publication and concurrency

`github-package-store.cjs` pins a snapshot and writes against its exact parent with a fast-forward-only ref update. A concurrent arrival, review, cancellation, or package update forces a new read and retry. A successful publication commits all three package files, removes the pending object and writes an authenticated encrypted receipt atomically. Exact replays do not create a new revision. Contradictions move to review; corrections require the prior technical record digest. A lost acknowledgement is recovered from the receipt, not by repeating an already-applied change. No whole-tree replacements: preserve untouched queue files. No raw submissions in issues or PRs. Receipts contain a technical patch hash and status only; retention/scale policy and sharding remain future work (Git recursive tree limits). A malformed envelope fails closed and stays pending for operator investigation; errors are aggregate counts only. Protect both main branches against force pushes and restrict queue/publisher credentials.

## Workflow and keys

`.github/workflows/knowledge-publisher.yml` is in the application repo; only trusted main code executes with secrets. It serializes publication, handles repository_dispatch/manual triggers and checks the durable queue every 30 minutes as a recovery path. Scheduled workflows may be delayed or disabled by GitHub; triggers are hints, not the durable queue. At most 50 jobs per run. Uses Node 22.16 for zstd. The existing four secrets are reused. Add independent `KNOWLEDGE_QUEUE_KEY` (32 random bytes, canonical base64) to GitHub Actions and the separately provisioned private service secret store; never share with clients. For example generate with `openssl rand -base64 32` privately; do not print into CI or chat. The existing package AES key is retained for compatibility with the deployed seed; each seal uses a fresh random 96-bit nonce. Fresh per-release keys remain supported by the codec default, but automated rotation and entitlement provisioning are not wired. Signing key stays with publisher. Dispatch to the application repo needs separate authorization; periodic/manual recovery works without it. Public standard runners are subject to GitHub service policies, quotas and availability. The private service has separate hosting, storage and operational costs; no production host has been selected.

## Activation gates

Workflow becomes runnable on main after merge and configuration. Configure the independent queue secret and separate private contribution runtime (see CONTRIBUTION-BRIDGE.md), qualify live GitHub transport and branch rules, deploy entitlement/key delivery, and align Android/Windows/Linux readers with actual corpus schema. The currently published legacy records and community collection are not compatible with all current readers. Full package sync only; deltas and notification transport remain separate. The existing corpus and keys are unchanged by this code commit. No production queue write is made by unit tests. Run `node --test knowledge/network/publication-engine.test.cjs knowledge/network/github-publication-queue.test.cjs`.

## ECU technical reference jobs

The same queue supports `kind: ecu_reference` with independently reviewed normalized reference metadata and a digest-bound optional source patch. See `ECU-REFERENCE.md`. Existing corpus releases without `ecu_references` remain readable. The publisher validates all links and canonical IDs and atomically adds metadata with the existing signed package. No raw image, unit identifier, user fingerprint or executable authority is accepted by this path. Client capture routing, independent evaluator and separate authorized binary asset distribution remain activation gates.

## Binary catalogue jobs

The publisher also accepts `ecu_artifact` metadata jobs produced by the trusted
asset importer. The signed index uses one content object and separate vehicle
bindings; filenames on the release are opaque. The same CAS/receipt mechanism
applies to typed firmware/cartography/definition queues and review folders,
with compatibility for older flat paths. Generic bytes must be independently
inspected and redistribution-authorized before upload. The storage adapter
checks a previously uploaded object by authenticated byte comparison before
queueing, never overwrites or automatically deletes assets, and uses the
existing GitHub token. The live transport and native download path still need
qualification. See `ECU-REFERENCE.md`; do not use the CLI as a client upload API.


### Reviewed reference-region layouts

The optional signed `ecu_comparison_layouts` table associates a
content-addressed `camarodiag-reference-layout-v1` record with one existing
reviewed raw-bin firmware/calibration binding. A trusted
`ecu_comparison_layout` queue change supplies a bounded sorted non-overlapping
list of reference-relative regions, the exact reference size and source IDs
already linked to that binding. Independent assessment binds the layout
digest and must attest reviewed reference bytes, documentary layout,
privacy, redistribution rights and absence of executable instructions.
No raw file from a user, VIN, personal fingerprint or local file name
is allowed. One immutable layout per binding; conflicts go to review.
Generic queue processing validates the layout against the current
signed corpus before the atomic package update.

Regions describe only the approved generic reference, not the memory
addresses of an ECU or a candidate binary's validated map structure.
Readers return aggregate counts, including uncovered bytes. No
parameter decoding or checksum algorithm is inferred. No actual
manufacturer layout or firmware data was added by this implementation.
Synthetic tests were written but not executed; production layout
provenance, rights and live package delivery remain qualification gates.


### Reviewed calibration table pairs

`ecu_table_pair` is a trusted definitions-queue change for a pair of
already approved generic raw-bin calibration objects. The new
`camarodiag-reviewed-table-pair-v1` record contains the exact signed
reference/candidate binding IDs and sizes, common source IDs, up to 128
sorted unique table definitions (at most 4,096 cells each and 65,536 cells
per pair), and `executionAuthorized:false`. Each field has a unit and a
separate reviewed file-relative encoding for each image. Coefficients use
bounded integer numerators and a positive denominator for reproducible
canonical JSON. File-relative offsets are not ECU addresses.

The assessment must bind the canonical pair digest and attest independent
inspection of both generic images, documented definitions, verified axes
and units, exact scope, privacy, redistribution rights and absence of
executable instructions. At publication, references must resolve to
different signed generic objects with common controller hardware, OS,
variant and documentary sources. Exact replays are no-ops; conflicting
definitions for one ordered pair are held for review. The corpus signature
and encrypted queue cover the complete record. An arbitrary local file or
client/model-generated assessment is not eligible. No private dump,
private digest, VIN, personal identifier, or ECU command is admitted.

Clients verify the exact candidate identity locally before numerical
interpretation; the reference layout alone is insufficient. Neither
matching CAL IDs nor similar bytes qualify an unknown image. No actual
manufacturer map definitions, vehicle programming logic or checksum
correction was introduced. Independent documentary acquisition and
qualification, grouped compilation/tests and live service configuration
remain necessary.
