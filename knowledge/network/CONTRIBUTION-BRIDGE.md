# Private contribution review to shared publication

`contribution-publication-bridge.cjs` connects the existing proposal/consent
policy, independent evaluation contract, technical catalogue projection and
existing encrypted Git publication queue. The AI advice adapter has no access
to this bridge. It is not a public callable endpoint, an evaluator, a storage
engine or a production service.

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

No new private database or Firebase resource is introduced. A durable private
store meeting these contracts, an actual independent evaluator and a reviewed
catalogue, authenticated intake and client confirmation UI are required before
production activation. Do not substitute an in-memory production store or use
Firestore for diagnostic data. Tests use an in-memory fixture only, with the
real encrypted queue logic and a simulated atomic Git repository; no live
community contribution is published. Only the server-side glue is implemented.

## Automatic validation and technical follow-up

`catalogue-evaluator.cjs` implements a deterministic automatic evaluator for
exact matches against an independently authenticated, current private rule
catalogue. Each rule binds the normalized technical template and generalized
candidate digests to an independently reviewed low-risk attestation. Before
returning acceptance, it invokes a fresh candidate-only publication privacy
review (including linkage and catalogue descriptions) and duplicate check.
Unknown templates, unavailable checks and uncertain mappings never inherit
approval from similar records. The configured rule source and both checkers
must be qualified independently; fixture rules are not production evidence.
The worker must never load rules or assessment flags from client inputs.

`validation-policy.cjs` now separates technical review from privacy
remediation, rights review and independent assessment. The existing
`approval_required` status does not by itself permit participant approval.
`contribution-review-response.cjs` accepts only an authenticated owner's
confirm/withdraw response to an exact private record revision and digest.
A technical confirmation queues a fresh independent evaluation, never a
publication job. Privacy and rights cannot be waived. Withdrawal remains
available for private review records; production store CAS and outbox
cancellation still need implementation and qualification. No endpoint,
production store, catalogue data or Firebase deployment is introduced.

Before encrypted corpus publication or local consumption, every community row
must have the exact generalized technical schema, content-derived identifier,
sorted unique codes and nonempty references to existing documentary sources.
Unexpected private fields, detached references and tampered content reject the
package. These structural checks are additional to, not a replacement for,
independent anonymity and catalogue review.
