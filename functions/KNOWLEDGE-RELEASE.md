# Owner-only knowledge release discovery and key delivery

This adds two Firebase callable functions in `europe-west1`. It does not collect
or store diagnostic data. No new database or dedicated server is required.

- `getKnowledgeHead({})`: returns the signed current manifest (exact bytes in
  `manifestBase64`), detached signature, SHA-256, sequence, content key ID, and
  the immutable GitHub commit/artifact URL. No keys in this response.
- `getKnowledgeReleaseKey({sequence, contentKeyId})`: returns the current AES
  key only for a valid signed release using the explicitly configured key ID.
  An outdated request must refresh HEAD. No previous release wildcard lookup.

Both endpoints enforce Firebase Auth, App Check, a freshly read verified owner
account and session revocation. They do not grant licenses or modify Firestore.
Desktop clients lacking a supported App Check credential are not enabled by
this change; their authentication design requires separate qualification.
The client must independently verify the manifest using the pinned Ed25519
public key, persist the greatest accepted sequence/hash across restarts,
verify ciphertext size/hash and AEAD, and install the local corpus atomically.
Server rollback/equivocation checks are per warm instance; they are not a
replacement for the client-persisted high-water mark. HEAD metadata is cached
for 15 seconds per instance and concurrent requests share the same fetch.
GitHub public API limits apply. A network failure leaves the local corpus intact.
No polling or notification client is added by this commit.

## Deployment prerequisites

The existing GitHub Actions secret is NOT automatically accessible to Firebase.
Set the identical existing content key in the Firebase project's Secret Manager
using the Firebase CLI from a trusted terminal (`firebase functions:secrets:set
KNOWLEDGE_ENCRYPTION_KEY`); enter its value interactively, never as an argument
or in logs. Do not copy the signing private key or GitHub token into this service.
The public key and public content-key ID correspond to the current seed-01
release series. Key rotation requires a versioned trust/key policy change.
Deploy only after the owner has configured the secret and qualified App Check.
Example explicit deployment: `firebase deploy --only
functions:getKnowledgeHead,functions:getKnowledgeReleaseKey` (select the intended
project first). Deployment may require Firebase billing/Secret Manager; no promise
of zero cost. No deployment or secret provisioning is performed by tests.

The contribution admission/AI evaluator, native readers, and notification path
remain separate work. The GitHub publisher is unchanged. Tests: `node --test
functions/knowledge-release-policy.test.js`.
