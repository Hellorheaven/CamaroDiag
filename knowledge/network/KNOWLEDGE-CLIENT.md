# Android signed knowledge client

The owner-only Knowledge panel now reads legacy flat documentary records and the additive diagnostic_v2 structure. Original identifiers, evidence, restrictions and source links are preserved; alternative variants are not flattened into a continuous year range. Unresolved community codes are counted but not interpreted. Existing manual imports remain separate from the remote cache. The existing diagnostic context calls the same read-only search engine. Analogy fallback is explicit, never a confirmed vehicle match, limited to documented diagnostic topics and conservative generic powertrain-code matching; no flash/pinout/actuator authority is granted.

The panel loads the last verified local remote release, then attempts a refresh when the authenticated owner UI enters the foreground and about every 60 seconds while STARTED, backing off to 2, 4 and at most 5 minutes after consecutive failures. A successful refresh restores the normal interval. Manual and foreground refresh read signed metadata directly from GitHub at an immutable commit. The content key is injected under an AES-GCM envelope from the existing GitHub Actions secret during compilation. The wrapping material also ships with the application, so this is not protection against reverse engineering. No Firebase Knowledge endpoint or key service is used; the client pins the Ed25519 public key, immutable GitHub URL, signed sizes/hash, authenticated AES-GCM header and bounded zstd decompression. No signing/private publication key or GitHub token in the APK. The remote cache is protected by Android Keystore and AtomicFile; sequence and manifest digest are installed atomically with the corpus, retained on cache eviction, and cleared on account deletion. Failed refresh leaves the previous valid cache and manual import intact. Keys are not persisted. No diagnostic telemetry is sent to GitHub. Automatic refresh does not replace a currently selected manual import. Explicit remote cache eviction retains the signed watermark and suspends automatic refresh until a successful explicit sync, including after reopening the account. This is bounded foreground polling, not background push, differential sync or a permanent service.

The search dialog provides an observed-DTC inventory mode, with independent
documentary results for multiple codes, explicit matched codes and missing
combination conditions. Text mentions alone do not match a DTC; a related-only
code is not a primary match. The full OBD scan exposes the same local assistant
for a matching declared vehicle VIN, with separate attributed complete
responses per ECU and mode, no combining of modes, responders, ambiguous
retries or headerless records. No ECU action, provider call, VIN transfer or
publication is performed. The declared VIN match is not physical proof of
vehicle identity. Unsupported or incomplete data stays unavailable.

Dependencies: Android zstd-jni AAR (with JVM jar for unit-test runtime) and Bouncy Castle lightweight Ed25519 verification for Android API 29–32 (native Ed25519 Signature is not universally available before API 33). No security provider is globally installed. Production rollout requires dependency resolution/build on the Android CI and physical/API compatibility checks. No Firebase secret provisioning or callable deployment is needed for Knowledge. A build without the content secret cannot open new encrypted packages. Android release distribution, desktop integration, server-side contribution intake and independent evaluator remain separate. No change to release order or hardware access.

`KnowledgeReleaseAccess` isolates account assertion, signed release head and
release-key resolution. Android's `IndependentKnowledgeReleaseAccess` reads GitHub directly and opens the build-time envelope; `KnowledgeSyncClient` does not import the
Firebase SDK or accept arbitrary callable names. The local search, scan
assistant and comparison algorithms do not call Firebase. The existing owner-only UI and account policy remain in place. No Knowledge Firebase function, collection, deployment or diagnostic data flow is required.

## Guided diagnostic dialogue

The owner Knowledge panel exposes a local diagnostic dialogue with a fixed
vehicle context, up to 16 turns, current observed DTCs and optional symptom
text. Code and symptom inputs remain separate: symptoms rank existing DTC
matches but cannot satisfy an observed-code condition. Each new turn replaces
the previous observations, never silently joins scans. Source evidence and
bounded follow-up checks are displayed. Closing, resetting, vehicle change
or corpus replacement discards the in-memory session. No transcript is saved,
no Firebase or external model request is made by the dialogue, and no ECU
operation or community publication is triggered. This is a guided local UI,
not yet a free-form LLM chat. New tests are included in the existing final
acceptance campaign; device compilation and validation remain pending.

Published community rows now undergo exact field, canonical content digest,
source link and DTC validation at Android load. For signed corpus data, the
manual DTC inventory, scan assistant and guided dialogue can display separate
community source references only when all linked documented scopes and the
full observed code combination match. Finding and resolution IDs are still
unresolved until the independent catalogue is qualified; no repair inference
or automatic execution. Private unsigned imports do not expose community
leads. No new Firebase calls or publication side effects.

## Android technical chat

The owner Knowledge panel now offers a separate local free-text chat in
French or English. It can search DTC references, symptoms, firmware and
calibration metadata, and recall sources and suggested verification
categories from the previous documentary result. It never treats a
question's DTCs as physically observed, or merges them into a scan.
The existing structured physical-scan assistant remains distinct.
The chat is bounded to 16 exchanges in memory, and closes on corpus,
vehicle or admitted identity change. No Android generative runtime is
integrated yet.

For the LFX 2012, the host may pass a detached observation derived from
its current VIN-bracketed Mode 09 fingerprint. The VIN itself is not
retained by the chat. The catalogue matches the CALID and CVN inventories
independently, scoped to model/year/engine and a candidate family label
when present. Equal inventories are not evidence of positional CALID/CVN
pairing, equal binaries, a fitted controller family, compatibility or
active calibration. No file, hash, identity observation or dialogue is
sent to Knowledge or to a model. No new Firebase service is involved.

## Reviewed community descriptions

When an authenticated signed corpus includes `community_definitions`,
the client verifies the canonical definition IDs, strict bilingual
description shape, matching full code combination, source IDs and
standardized variant scope. Definitions must appear as a complete finding
and resolution pair attached to a community record. Old opaque reference
IDs stay unresolved. The diagnostic assistant and local chat present
the generalized observation and reported outcome separately from
documentary results, with sources and explicit limitations. The chat
does not treat codes mentioned in a question as measured codes.
No definition authorizes an ECU command or confirms a repair or
compatibility on the current vehicle. No draft or model conversation
is published by this reader.


## Local ECU file identification and comparison

The signed Knowledge library now allows explicit local file identification
without a network request. A SHA-256 digest is computed transiently and
matched only against reviewed generic indexed objects; it is not returned
or uploaded. Results distinguish exact documentary scope, incomplete
scope and another scope. The exact-scope same-size object count is not
a similarity measure. A missing match does not establish a modification.
The 16 MiB Android limit and the 64 MiB desktop limit remain.

For a downloaded and verified reference, the comparison also reports
aggregate changes in documented reference regions (program, calibration,
metadata, padding, other) and uncovered bytes, when a signed layout
is available for the selected binding. If lengths differ or no layout is
available, no region inference is made. Neither report establishes
the candidate's layout, active calibration, physical origin,
parameter values, ECU checksum validity or write compatibility.

The user may explicitly send an aggregate result to local chat if
the library filters still correspond to the current selected vehicle
context. The detached report contains counts and source IDs, not file
bytes, path, local digest or VIN. The chat can explain it and show
sources without a generative model. Closing/resetting chat or replacing
account, vehicle or signed corpus invalidates the report. No automatic
contribution or model upload is triggered. A manually browsed other
vehicle stays outside this chat handoff.


## Reviewed engineering-value comparisons

The optional signed `ecu_table_pairs` table permits a read-only numerical
comparison of two independently reviewed generic calibration images, even
when their file lengths, field offsets or byte encodings differ. Both
bindings must be raw-bin calibration objects, share a documented variant
and the exact controller manufacturer/family/module/hardware/OS identity,
and have common documentary source IDs. The selected reference is verified
against the signed object; the local candidate must match the exact
reviewed candidate digest and length. A different file, even one byte
different, is not decoded under that pair. No digest of an unknown local
file is transmitted or retained in the report.

Definitions describe bounded scalar/vector/matrix fields, optional X/Y axes,
signed/unsigned integers or F32, byte order, rational scale/bias and units.
Both axes for dimensions with more than one cell must be present, monotonic
and equal in decoded engineering values before cell-wise deltas are
computed. There is no interpolation, extrapolation or inferred axis.
Malformed, non-finite or repeated/nonmonotonic numeric axes are reported
separately. Numerical equality is exact in the decoded floating-point
representation, not an engineering tolerance or a claim that two
calibrations are equivalent.

The Android library and the explicitly attached local-chat report show
the number of differing values, minimum/maximum of each image, signed
delta range and unit. Axes can be compared even when a value grid cannot.
This is independent of the reference-region byte comparison and remains
read-only. A reviewed pair does not prove physical ECU origin, correct
active calibration, E85 activation, engine strategy or safety of flashing.
No real E39/E39A table definitions are included by this change.


## Optional Android generative synthesis

The Android chat has an optional system Gemini Nano backend through
`com.google.mlkit:genai-prompt:1.0.0`, using the direct on-device
generation API documented at
https://developers.google.com/ml-kit/genai/prompt/android/get-started .
The existing Kotlin 2.0.21 and minimum Android API 29 satisfy the documented
minimum (Kotlin 2.0 and Android API 26); this does not establish that the
dependency resolves, compiles, or that a specific device provides AICore.
No change to the project Kotlin/AGP versions, Firebase configuration,
network security policy or release packaging was made for this feature.

On an authorized signed-corpus session, explicitly check model availability,
download the system model if the device offers it, then enable local
synthesis for the current foreground chat. The application does not
automatically download a model, select a cloud endpoint or send questions
to an inference service. The Android system model download can use network
and disk space. Availability, device restrictions, model distribution,
system-level operational telemetry and quotas are controlled by AICore.
The application cancels its own observation/inference when closed or
backgrounded; it cannot promise cancellation or erasure of a system
download already initiated by AICore.

The optional inference packet contains only up to six bounded excerpts of
signed non-critical documentary evidence and transient E1..E6 tokens.
No free-text question, vehicle scope, source URL/identifier, account
information, chat history, community entry, raw capture, ECU identity,
binary report or file is included. Obvious sensitive/operational text is
excluded; these filters do not prove semantic anonymity or accuracy.
Only a bounded JSON claims list citing valid ephemeral evidence tokens is
admitted. The resulting unverified draft is separate from the documentary
result and is never used for publication, commands, repairs or ECU writes.
Timeout, unavailable model, malformed output and cancellation preserve
the underlying documentary answer.

Local synthesis is opt-in per session and resets on account replacement,
corpus replacement, backgrounding or closing. The SDK calls are serialized
and bounded; no model or generation transcript is persisted by this code.
Unsupported devices continue to use local documentary chat. A separately
packaged portable model for devices without AICore is not yet implemented.
Synthetic tests cover prompt projection, strict claim validation, fallback,
timeout and context cancellation. Compilation and actual-device inference
remain to be qualified.
