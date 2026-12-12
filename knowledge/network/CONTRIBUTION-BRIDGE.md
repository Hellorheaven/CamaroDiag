# Private contribution review to shared publication

`contribution-publication-bridge.cjs` connects the existing proposal/consent
policy, independent evaluation contract, technical catalogue projection and
existing encrypted Git publication queue. The AI advice adapter has no access
to this bridge. The bridge itself is not a public callable endpoint or evaluator. The private
runtime, storage and HTTP adapter described below now implement its local
contracts; production provisioning and independent evidence review are still required.

1. A private worker reads a pending record. Its exact normalized payload digest
   and participation revision must match. A trusted independent evaluator
   receives the private proposal inside the trusted service boundary (do not
   forward that payload to an external model). It supplies the existing risk
   assessment, mapping to a trusted technical catalogue and independent review
   bound to the exact candidate digest. No client or generative advice result
   is accepted as an evaluator. The bridge does not manufacture approval flags.
2. If the policy accepts but the mapping, evidence, rights or digest are
   invalid, the proposal stays in private review. A prohibited contribution or
   revoked participation is rejected. Accepted results are reduced to shared
   catalogue codes and the minimal matching catalogue memberships. The private
   record ID, request ID, subject, proposal digest, source text and raw repair
   narrative never enter the queue.
3. `reviewAndStage` passes the existing CAS transition plus `publicationChange`
   to the private store. The store MUST persist that change and an unrelated
   random publication UUID in the same transaction as the accepted decision,
   with a CAS on record digest/revision and participation revision.
4. `flushReviewed` obtains a persisted ticket through
   `store.withPublicationAdmission(outboxId, callback)` and calls the existing
   `queue.enqueueReviewed`. The store must serialize admission with withdrawal,
   recheck entitlement/participation, retain the random UUID on retries, and
   persist the receipt. `cancelReviewed` uses `withCancellationAdmission` and
   the same Git cancellation/tombstone API. The private service must enumerate
   all affected outbox jobs and cancel/tombstone them before acknowledging
   withdrawal. The Git CAS determines whether publication or cancellation won;
   a published receipt cannot be recalled. No private mapping in Git.

## Private service implementation

`private-contribution-store.cjs` now implements the transactional contract
with a bounded AES-256-GCM encrypted snapshot, a process-lifetime exclusive
lock, staged fsync and atomic replacement. An existing private absolute
directory with restricted permissions must be provisioned outside Git.
Creation is explicit; wrong key, malformed snapshot or missing existing
store never silently initializes a replacement. A write with uncertain
durability poisons the instance and retains its lock. This is a single-host
adapter, not a distributed database. Crash recovery requires an operator
to prove no process is active, inspect the durable snapshot and reconcile
Git receipts before removing a stale lock. Do not restore an older snapshot
without independent rollback and revocation reconciliation.

The private store persists account participation, proposal revision and
digest, 20 new requests per UTC day per account, stable request ID
deduplication, and an atomically staged outbox with separate random queue
UUID. Terminal publication or withdrawal clears the live raw proposal
payload; this is not secure disk erasure. Bounded capacity (16 MiB snapshot,
10,000 rows per collection) deliberately fails closed. Production
retention/deletion, protected backup, monitoring, filesystem/OS durability
qualification and migration/scale policy remain necessary.

`contribution-service.cjs` composes authenticated intake and a worker tick.
It prioritizes persisted withdrawal tombstones, then independent evaluations,
queue admission and actual publication. A single private serialization
boundary holds through Git CAS; the publisher checks current entitlement
before proceeding and again before commit. Generic Git-only drain cannot
process community jobs. Revocation is persisted before remote cancellation;
a lost acknowledgement remains pending and retryable. An already completed
publication is reported as published, not recalled. A review conflict is held
and cannot be replaced by the generic review API.

`contribution-http.cjs` provides a bounded POST-only adapter, and
`contribution-runtime.cjs` composes it with the encrypted store, reviewed
catalogue, actual Git adapter and signed corpus codec. It does not start a
listener or scheduler. The trusted host must supply authentication (verify
issuer, audience, signature, expiry, revocation and account), current
entitlement, independent evaluator, catalogue, three distinct 32-byte keys
(private snapshot, encrypted queue and corpus), pinned Ed25519 public key,
matching signing private key and content key ID. The host must mount the
handler behind HTTPS with request timeouts, rate limits and authorization/body
log redaction, and schedule non-overlapping worker ticks. Stop intake and
await the worker before closing the runtime. Never pass a request body to a
worker or allow a client to configure any of these dependencies.

Routes under /v1/community (all POST JSON, bearer authenticated, 16 KiB
request bound, no-store responses):

| Route | Request |
| --- | --- |
| participation | {} |
| participation/change | choice, noticeVersion |
| submit | exact contribution-v2 proposal |
| reviews | offset, limit (max 100) |
| review/detail | proposalId |
| confirm | proposalId, revision |
| withdraw | proposalId, revision |

Only the account's own status and explicitly requested review details are
returned. No credentials, account IDs, raw errors or stack traces in
responses. Withdrawal remains possible for authenticated enabled accounts
that lost contribution entitlement. Local authorization and the Git CAS
serialize participation changes; an external account revocation cannot be
made atomic with the remote Git ref update. A genuinely anonymous already
published record cannot necessarily be recalled.

Android has a native FR/EN participation and confirmed-result panel, using
the existing Firebase ID token only as an authentication credential sent to
the reviewed service origin. Configure the public origin at build time with
`-PcommunityOrigin=https://<approved-host>`; default is empty/disabled.
No runtime URL selector, diagnostic payload in Firestore, or new Firebase
function. A signed corpus is required for submitting from this owner-only
panel; participation status and withdrawal remain available even without a
corpus. The desktop `contribution-client.cjs` is a typed HTTPS host adapter,
not yet a native GUI or desktop authentication implementation. No automatic
upload from free-text chat or scan. A single technical confirmation submits
the result when standing participation is enabled. Explicit retry of an
unchanged form preserves requestId in memory; there is no durable client
offline submission queue.

Tests cover encrypted restart, cross-account access, idempotency, rate
limits, pending revocation, actual queue admission, HTTP bounds, desktop
adapter and Android proposal contract. They use synthetic fixtures and
simulated Git CAS, not production data. The live service, independent
reviewed catalogue, actual evidence checks, authentication integration,
retention policy, operational qualification and deployment are still gates.
No production service, secret, public queue object or Firebase resource has
been created by these changes.

## Automatic validation and technical follow-up

`catalogue-evaluator.cjs` implements a deterministic automatic evaluator for
exact matches against an independently authenticated, current private rule
catalogue. Each rule binds the normalized technical template and generalized
candidate digests to an independently reviewed low-risk attestation. Before
returning acceptance, it invokes a fresh candidate-only publication privacy
review (including linkage and catalogue descriptions) and duplicate check.
Unknown templates, unavailable checks and uncertain mappings never inherit
approval from similar records. In addition to candidate privacy and duplicate
checks, an independent observation verifier must corroborate each exact
private proposal digest; template similarity or repeated participant
confirmation alone is insufficient. New concepts require independently
reviewed generalization and catalogue definitions before publication. The configured rule source and both checkers
must be qualified independently; fixture rules are not production evidence.
The worker must never load rules or assessment flags from client inputs.

`validation-policy.cjs` now separates technical review from privacy
remediation, rights review and independent assessment. The existing
`approval_required` status does not by itself permit participant approval.
`contribution-review-response.cjs` accepts only an authenticated owner's
confirm/withdraw response to an exact private record revision and digest.
A technical confirmation queues a fresh independent evaluation, never a
publication job. Privacy and rights cannot be waived. Withdrawal remains
available for private review records; store CAS and outbox cancellation are implemented in the private adapter;
qualification and a real independently reviewed catalogue remain required.
No deployed endpoint, production data or Firebase deployment is introduced.

Before encrypted corpus publication or local consumption, every community row
must have the exact generalized technical schema, content-derived identifier,
sorted unique codes and nonempty references to existing documentary sources.
Unexpected private fields, detached references and tampered content reject the
package. These structural checks are additional to, not a replacement for,
independent anonymity and catalogue review.

## New technical concepts, beyond exact known templates

`novel-community-evaluator.cjs` wraps the exact-template evaluator. Only
an explicitly unmatched template can enter the new-concept route; a known
template with an unresolved evidence, rights or privacy check cannot use it
as a fallback. The private draft provider proposes generalized bilingual
finding and resolution descriptions for one **existing** signed vehicle
variant, all submitted DTCs and existing source IDs. The included
`createTerminologyDraftProvider` recognizes independently curated aliases
and combines their reviewed descriptions even when their combination has
never appeared in the exact repair template catalogue. It never echoes
unknown narrative. A completely new term can be supplied by a trusted
private draft provider; there is no unrestricted external model or
automatic acceptance of unknown text. This route currently requires at
least one DTC and one documentary source.

A separate reviewer must provide an Ed25519-signed
`camarodiag-private-novel-review-v1` statement over canonical JSON, bound to
the exact private normalized proposal digest, generalized bundle digest
and current corpus revision. It attests independent evidence, scope,
source consistency, anonymity/linkage, rights, safety and non-duplication.
The statement has an expiration of at most 24 hours; the reviewer public
key is independent of the corpus signing configuration. The service
rechecks the signature, current revision, candidate-only privacy review
and duplicate state before staging. Private review signatures, statement
timestamps, proposal digests and raw narratives never enter Knowledge.
The trusted runtime owner must configure the draft and review providers,
reviewer public key, live corpus revision reader and independent publication
and duplicate checks. No production review key, catalogue or service
configuration is supplied by these commits.

The shared optional `community_definitions` table contains exactly two
content-addressed declarative definitions per new observation (finding and
resolution); identical definitions may be shared. Each definition binds
the variant ID, sorted full DTC combination, sorted sources and FR/EN
text. Its ID is the kind plus SHA-256 of canonical JSON of that technical
body, never of private input. The publisher validates both definitions
and independent bundle attestation before persisting a queue job. It
adds the definitions and observation in the same encrypted signed package
CAS. Partial bundles, missing sources, missing standardized variants,
dangling definitions and mismatched digests fail closed. Legacy opaque
finding/resolution IDs without definitions remain readable and unresolved.
Reserved content-addressed definition IDs require both definitions.

The host-only `runtime.independentReviews(limit)` and
`runtime.requeueIndependent({id,revision,digest})` allow re-evaluation of
a held independent review when new evidence arrives, with exact CAS and
current entitlement/participation. They do not accept approval flags and
are not HTTP routes. The host still needs to connect evidence-arrival
events or its own scheduling to these methods. A user cannot bypass the
independent reviewer. Review of publication conflicts, retention, scale,
production privacy/rights and external identity verification remain
operational qualification gates.

Both Android and the PC evidence engine resolve these technical
descriptions separately from documentary records, only for a complete
code combination and exact applicable signed scope. A free-text chat
question can retrieve them as question-only leads, never as physical
observations or confirmed repair. Generated model answers still do not
receive the community definitions or become publication evidence.
Synthetic regression tests are written for signed review, private
outbox recovery, atomic signed package publication, tampering and client
retrieval. They have not been executed by this development batch.


## Community overlap and alternative outcomes

The final publication merge rechecks the currently opened verified corpus
on every Git CAS attempt. An equivalent technical record requires the same
kind, exact standardized variant, complete DTC set and matching finding
and resolution IDs (or exactly equal reviewed bilingual definitions).
A reference subset already covered by an equivalent row is a no-op for the
corpus revision. A record carrying additional or different references
enters publication review with
`community_reference_reconciliation_required`; the merge does not silently
discard references or fabricate a new independent observation. The private
outbox and existing cancellation rules remain in force. Reconciliation of
a held publication with new reviewed references still requires a trusted
operator workflow; no automated reference union or historical deletion is
introduced.

An evaluator-reported conflict, or a missing conflict assessment, now
requires independent assessment rather than another participant
confirmation. Different resolutions for the same fully scoped finding can
also be legitimate alternatives, so the reader does not infer a conflict
from text differences. Android and desktop both identify these alternatives
before applying the display limit and present them as unconfirmed leads,
not a confidence score, popularity ranking or proven contradiction.
No model output or user vote promotes a community lead to documentary
evidence. The new synthetic tests remain to be executed in grouped
qualification.
