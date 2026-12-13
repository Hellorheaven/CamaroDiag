# Research quarantine migration

The original research intake was removed from the active software branch.
The exact recoverable source snapshot is `10407ba24de6630658d5a1ceb858dae2e131d439`, path
`knowledge/research/`. This is a historical plaintext snapshot, not an
encrypted backup. Do not purge it until the encrypted copy is verified.

Run from a trusted checkout with the snapshot available in Git:

```sh
node knowledge/network/migrate-research-quarantine.cjs
```

Supply existing protected `KNOWLEDGE_QUEUE_KEY` and
`KNOWLEDGE_REPO_TOKEN` through the trusted host environment. Do not
copy either into source code, arguments, or chat. The script archives
the pinned snapshot in memory, derives a domain-separated key from the
existing server-only queue key, and uses the existing AES-256-GCM queue
envelope codec. It uploads only encrypted chunks and an encrypted
manifest to the separate Knowledge release `research-quarantine-v1`.
The release is not a production client release and no signed corpus
or queue files are modified. Source names and plaintext hashes remain
inside encrypted objects. The command verifies remote bytes and the
full archive digest before emitting an encrypted manifest receipt.
Retain that receipt and the protected queue key.

Status at implementation: migration command added; actual transfer
requires the protected host. Git history still contains the original
plaintext data. Coordinate history cleanup across existing branches,
pull requests, clones and caches only after verified encrypted backup.
Never add research snapshots in plaintext to the software repository.

## Restore and guard

Keep the JSON receipt returned by migration in a protected directory. To
recover the exact gzip archive, with the same server queue key and repo token:

```sh
node knowledge/network/migrate-research-quarantine.cjs restore /private/receipt.json /private/research.tar.gz
```

The restore command verifies the encrypted manifest, every chunk and the
full archive digest, then writes a new 0600 file in a private directory
outside a Git checkout. It never extracts files automatically. Keep the
queue key version needed to decrypt the archive. The repository guard
rejects any tracked file under the old plaintext intake directory.

## Protected GitHub execution

The main-only `Encrypt historical research quarantine` workflow runs
native Node tests before the step that receives the existing repository
token and queue key. It checks the fixed historical snapshot, never
executes code from that snapshot, and uploads only the encrypted archive.
A successful run retains an opaque receipt as a workflow artifact for
90 days; download and retain it securely with the key version. The
workflow never receives the production signing key or content key. No
history rewrite is automated. A failed or skipped run is not proof of
migration.

## Migration verified on 2026-12-13

GitHub Actions run 49081140563 on main completed successfully: two
native Node tests, the pinned snapshot check, and encrypted transfer
with remote read-back verification. The 56 original files are in one
compressed encrypted data chunk plus the encrypted manifest in the
Knowledge prerelease `research-quarantine-v1`. Receipt artifact
16662331982 expires on 2027-03-13. The plaintext guard also passed on main.

A receipt can be reconstructed without the expiring artifact or the old
Git snapshot by using the existing protected queue key and repo token:

```sh
node knowledge/network/migrate-research-quarantine.cjs recover-receipt
```

This scans only bounded candidate encrypted manifests in the isolated
quarantine release, authenticates the fixed snapshot's manifest, verifies
every chunk and returns an opaque receipt. It refuses ambiguous archives,
incorrect keys, damaged data and excessive downloads. No plaintext is
written. History cleanup has not been performed.
