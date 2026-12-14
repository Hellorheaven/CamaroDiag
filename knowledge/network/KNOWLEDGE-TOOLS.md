# Read-only evidence tools for CamaroDiag

`knowledge-orchestrator.cjs` connects the existing signed corpus, documentary
normalizer, ECU identification and deduplicated asset hierarchy. It is a
platform-neutral **local** tool layer, not a deployed LLM or autonomous ECU agent.
Use `openOrchestrator` for signed files; `createOrchestrator` is the internal
adapter for an already independently verified corpus. A host should enforce
account entitlement, source trust, persistent release high-water mark, bounded
model invocations, and local-data privacy separately. Treat all source text as
untrusted evidence, never as model instructions. Do not send an entire corpus,
raw local buffers, identifiers unique to a vehicle, keys or tokens to a model.

## Tools

All calls return `camarodiag-evidence-v1`, corpus revision, an evidence-only flag
and `executionAuthorized:false`. There is no tool to send an ECU command,
write a file, publish a contribution, choose a local path, download a binary,
or call an external URL.

| Tool | Arguments | Result |
| --- | --- | --- |
| diagnose | `vehicle`, `dtcs`, `symptoms`, optional `limit` | Ranked documented scope, unconfirmed scope, and analogy leads, source references and code prerequisites |
| identify_ecu | `controller`, `software`, optional `kinds` | Known, unknown or incomplete ECU identity, related reference evidence, exact-identity asset links |
| list_assets | `vehicle`, optional `kind`, optional `limit` | Logical hierarchy and deduplicated object references; no compatibility guarantee |
| compare_local | `{}`; two buffers passed separately by the trusted host | Byte-count and range-count differences, size differences, exact equality only |

Diagnostic vehicle fields: make, model, year, engine, market, module,
transmission, fuel, propulsion, generation, injectionType, fuelSystem,
aspiration, controllerFamily. Unknown is omitted. No VIN or unit ID. The
asset-browser vehicle filters are make, model, year, fuel, engine and
controllerFamily only. A multi-code requirement is not satisfied by a single
code. Cross-vehicle analogy requires an explicitly documented generic P0 DTC
(or multiple symptom terms and same explicitly documented manufacturer/engine),
never automatically transfers thresholds, pinouts, procedures or calibration.
Safety-critical records and manufacturer-specific DTCs are excluded from
cross-vehicle fallback. Existing unresolved community codes are counted, not
interpreted as confirmed repair evidence.

`identify_ecu` takes controller manufacturer, family, module,
hardwarePartNumber (nullable), and software softwareId, osId (nullable),
calibrations [{calId,cvn}] with paired CVNs. A complete matching software
identity is not proof of byte-for-byte equality, compatibility or stock status.
The asset result references only already-reviewed metadata. No automatic
binary download or upload. Unknown captures remain local and may be proposed
through the separate future authenticated review service.

## Internal reference CLI (not distributed)

The Node.js code in this directory is retained for Knowledge preparation,
publication and parity verification. It is not shipped with Android,
Windows or Linux applications. Node.js is a build/internal tool only.

The native Windows C# / .NET 8 and Linux C++20 / Qt6 applications now expose
a local binary comparison in their existing GUI and CLI:
`--knowledge-compare REFERENCE CANDIDATE`. Both report differing byte counts,
contiguous changed ranges and unmatched lengths without claiming table or
physical ECU identity. `--knowledge-key-status` tests the native build envelope.
Both platforms have `--knowledge-head` to verify the signed GitHub manifest and
`--knowledge-inspect` to download, authenticate, decrypt and decompress the
corpus in memory, reporting counts only. Neither inspection operation installs a corpus.
`--knowledge-sync` atomically installs or updates the signed encrypted package;
`--knowledge-status` reopens it offline; `--knowledge-query P0300 [--vehicle MAKE MODEL YEAR ENGINE] [--en]`
returns documentary matches, original vehicle scope, source URLs and locators,
and limitations. The optional vehicle context ranks documented scope first,
keeps unresolved qualifiers visible and excludes explicit conflicts. Use `-`
for an unknown engine. `--knowledge-query FLEXFUEL --vehicle Chevrolet Camaro 2012 LFX`
searches the existing fuel topics, and `--knowledge-query PID:01:52` selects
ethanol-composition documentation only. No live reading or activation is inferred. The result is not a diagnosis or verified applicability.
Windows uses the local user's application-data directory; Linux uses
`$XDG_DATA_HOME/camarodiag/knowledge` or `~/.local/share/camarodiag/knowledge`.
The cache retains only the signed manifest, signature and ciphertext in the
existing reference-client JSON envelope. No credentials, plaintext corpus or
user capture are written. Local filesystem rollback protection is bounded by
the retained cache. No changes to the existing license system.

The build generates the same AES-GCM content-key envelope as Android directly
into native sources in temporary build directories. No Node runtime, script
launcher or separate key server is shipped. Approved libraries: BouncyCastle.Cryptography 2.7.0 and ZstdSharp.Port 0.9.1
(C#, MIT), bundled in the existing Windows setup with upstream notices;
libzstd (BSD-3-Clause option) linked in the Linux binary and installed through
normal APT dependency resolution. No additional application language or
manual runtime installation. Native codec paths, encrypted cache, synchronization and exact DTC documentary
lookup are implemented, pending grouped validation. Initial vehicle-aware ranking and exact fuel-topic lookup are now implemented.
Full multi-code/symptom ranking, dialogue, model integration and remaining AI tools still need porting.
No other library is authorized without explicit owner approval.

For internal developer parity tests only, use `node knowledge-cli.cjs --help`
with Node.js 22.16+. The local reference CLI accepts a matching authorized
package and key via the developer environment. Both
`query` and `advise` now accept `KNOWLEDGE_MINIMUM_MANIFEST_SHA256` at the
supplied sequence floor, reject a different signed manifest at that sequence,
and return the verified `manifestHash` alongside `sequence`. A newer verified
sequence is accepted; the host must advance its persisted floor atomically.
Omitting the digest provides sequence-only protection, not same-sequence pinning.

Example `request.json` (public technical inputs, no actual user identifiers):

```json
{"tool":"diagnose","args":{"vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"},"dtcs":["P0300"],"symptoms":""}}
```

```sh
node knowledge-cli.cjs query /path/to/authorized-package request.json 7
node knowledge-cli.cjs compare reference.bin observed.bin
```

Run `node --test knowledge/network/knowledge-orchestrator.test.cjs` along with
existing publication/asset suites. Synthetic tests exercise known/unknown ECU,
asset linking, multi-code requirements, analogy, denied commands, signed
read-only opening and tamper/rollback rejection. No fixture is published.

## Remaining integration

The existing Kotlin search is native Android, not a Node process. This tool
contract is reusable by future native adapters and a provider orchestrator;
there is not yet a full common runtime. Native Windows/Linux context menus,
real package verification, provider invocation and community service operation
remain separate work. Knowledge is independent of Firebase; no new key service
or Firebase deployment is required.

## Optional model-assisted advice

`knowledge-advice.cjs` runs a host-selected read-only operation and retains the
local evidence, source links and original applicability status. An optional
provider receives only a closed schema of ephemeral candidate tokens,
standardized DTCs, status flags, counts and predefined verification categories.
No free text, original source content, vehicle scope, ECU identity, binary
metadata, raw capture, hash, user ID or key is sent to the model. The adapter
validates the outbound packet a second time. No external call for comparison
or an empty candidate set. This intentionally limits model reasoning to ranking
and selecting verification categories; it is not a full generative diagnosis.

The provider must return every candidate token exactly once and only permitted
check categories. The host enforces documentary strength before model ordering;
invalid output, refusal or network failure falls back to local advice. Neither
model output nor a check category authorizes execution or publication. There is
no autonomous tool-call loop. The UI/host must present the original evidence
and restrictions, and keep all proposed checks subject to its own capability
and safety policy.

Optional ranking providers are Ollama (local), OpenAI Responses and Gemini
Developer API. All receive the same closed, minimized packet and return a
strict token ordering and allowed read-only check categories. The local
Ollama adapter uses a fixed loopback endpoint and requires the host to
acknowledge that its separately installed service has cloud access disabled.
Loopback itself is not proof of offline processing.

Remote adapters use a fixed HTTPS origin, bounded response, timeout and no
automatic retries. OpenAI uses `store:false`; this is not a guarantee of
zero provider retention. Gemini provider-specific processing and retention
terms require separate review. No automatic switching between cloud providers.
External access is disabled by default; configure a provider only after rights,
privacy and cost review. Live API credentials are not included; automated
tests use a mocked HTTP transport. API usage is billed separately from ChatGPT.

```sh
node knowledge-cli.cjs advise /path/to/authorized-package request.json 9
```

This works locally without a provider. The CLI ranking modes (advise,
cache-advise, dialogue, cache-dialogue) are:

| Mode | CAMARODIAG_AI_PROVIDER | Configuration |
| --- | --- | --- |
| Documentary (default) | unset or `local` | none |
| Local model | `ollama` | CAMARODIAG_LOCAL_MODEL, CAMARODIAG_LOCAL_ONLY_ACK=1 |
| OpenAI | `openai` | CAMARODIAG_AI_MODEL, OPENAI_API_KEY |
| Gemini | `gemini` | CAMARODIAG_AI_MODEL, GEMINI_API_KEY |
| Local first | `auto` | optional local model, optional explicitly enabled single cloud |
| Agreement check | `crosscheck` | both local and explicitly enabled single cloud |

For routed modes, configure CAMARODIAG_AI_CLOUD_PROVIDER=openai or gemini,
CAMARODIAG_AI_ALLOW_CLOUD=1, CAMARODIAG_AI_MODEL and the relevant credential
to enable the one cloud adapter. CAMARODIAG_AI_MAX_CLOUD_CALLS accepts 0–16
(default 3) for the lifetime of the router/CLI process. Failed calls count;
resetting a dialogue does not replenish this quota. It is an application-side
call cap, not a financial or account-wide quota. Direct provider modes are
explicit and do not use this routed quota. Configure external provider limits
separately. An unused credential never enables cloud mode.

Auto returns the first valid local ranking; it attempts the authorized cloud
only if local ranking is unavailable or invalid (or unconfigured).
Crosscheck compares normalized evidence ordering and the set of permitted
checks from the two adapters. Disagreement or missing results preserve the
documentary fallback and expose the reason. Agreement is not independent
verification of a diagnosis, nor an ECU or publication authorization.
Routing reports contain only fixed model-family and outcome labels and call
counts; no exception messages, prompts, keys, or raw provider outputs.
A reset or authorization loss between calls prevents further egress; a
request already submitted cannot be recalled.

Use the trusted process environment. Invalid configuration stops the CLI;
an unavailable or invalid provider response preserves deterministic evidence.
Ordinary chat and GUI are local by default. Explicit budgeted ranking can be
activated for the desktop chat; Android Gemini Nano is separate from the
desktop cloud adapter. External adapters cannot summarize raw questions,
upload firmware/calibration files, publish data or send ECU commands.
The Gemini REST contract is documented at https://ai.google.dev/api/generate-content.
Never pass secrets as command arguments, write them to a repository, or embed
a shared service key in an application. Native Android cloud integration,
authenticated server invocation, account-wide quotas and actual model
integration tests remain pending.

## On-demand approved technical objects (desktop host)

`knowledge-asset-reader.cjs` connects the signed corpus's asset bindings to the
public encrypted GitHub Release objects. It takes an explicit release floor
and optionally the manifest hash at that floor, verifies the package signature,
then resolves an `asset-ref.*` ID to its signed object and reference links.
Only the fixed knowledge repository asset endpoint and one allowlisted HTTPS
GitHub object redirect are used; no token, content key, or local capture is
transmitted. Encrypted size, SHA-256, opaque object name, AEAD authentication and
plaintext hash are checked. Objects using another content key ID are rejected
until key rotation/delivery is supported. A trusted host callback receives
verified bytes temporarily; buffers are zeroed on completion or failure. No
asset acquisition is exposed to model tools or grants ECU write compatibility.

```sh
node knowledge-cli.cjs asset-download /path/to/authorized-package asset-ref.<id> new-reference.enc 9
node knowledge-cli.cjs asset-compare /path/to/authorized-package asset-ref.<id> local-capture.bin 9
node knowledge-cli.cjs asset-compare /path/to/authorized-package asset-ref.<id> local-capture.bin 9 new-reference.enc
```

The first command stores only authenticated ciphertext and refuses overwrite;
the last compares offline after re-verifying the cache. Local capture bytes and
fingerprints are not published or sent to the model. The output is an aggregate
comparison, not a calibration interpretation or a write authorization. Native
host must maintain a persistent high-water mark, authorize the account and
provide the content key; `KNOWLEDGE_MINIMUM_MANIFEST_SHA256` may pin the floor
hash. Cache files are explicit host-selected local paths, not model input.
An interrupted cache write may leave an unusable partial file, which will fail
verification; remove that file locally before retrying. No firmware is fetched
from an unreviewed capture or from arbitrary URLs. Tests use synthetic signed
packages and mocked public download responses. Real release asset download,
physical package download and native desktop context integration remain to be qualified.

## Persistent desktop package cache (Windows/Linux)

The local CLI now offers an account-separated directory containing only the
signed manifest, detached signature and encrypted corpus. Install verifies
signature, ciphertext size and hash, authenticated decryption, schema and the
previous signed release floor before atomically replacing the cache file.
A same-sequence conflicting manifest is refused. Eviction removes ciphertext
but preserves the signed watermark. Offline query and advice reverify the
package; the caller must supply the authorized key each time. The host should
provide a separately protected sequence/hash floor and OS access control.
The cache is not protection against an OS user who can delete or replay the
entire directory. An abandoned writer lock after a process crash requires
explicit operator cleanup after checking no writer remains. No automatic
desktop login flow or local persistence of a plaintext key. The CLI cache-install
uses an already acquired local package; cache-sync obtains it directly.

```sh
node knowledge-cli.cjs cache-sync /private/account-cache 9
node knowledge-cli.cjs cache-install /private/account-cache /authorized/package 9
node knowledge-cli.cjs cache-query /private/account-cache request.json 9
node knowledge-cli.cjs cache-advise /private/account-cache request.json 9
node knowledge-cli.cjs cache-status /private/account-cache 9
node knowledge-cli.cjs cache-evict /private/account-cache 9
```

Installation, query, advice and dialogue use the existing key environment contract.
Cache status and eviction verify signed metadata without a content key. The cache
format is independent of the desktop bridge protocol. The existing final
acceptance workflow includes the offline Knowledge Network tests; no new
per-commit workflow is introduced. Actual platform and backend validation
remain pending.

The shared `desktop-sync.cjs` adapter reads the signed public GitHub head at
one immutable commit. The native host supplies its existing account guard
if applicable; the local standalone CLI supplies a cancellation guard and
uses the build-time content envelope. No key or identity is sent to GitHub. The adapter verifies the manifest
signature, exact head metadata and immutable commit URL before downloading
only ciphertext. It rejects stale/conflicting sequences, skips unchanged
versions, respects explicit eviction, and supports cancellation. No account
token or content key is sent to GitHub. A GUI/foreground timer may invoke it;
it is not yet connected to a production desktop sign-in flow or live event
stream. Tests use synthetic signatures and injected transport, not production.

## Local diagnostic dialogue

`knowledge-dialogue.cjs` exposes a bounded in-memory session for native hosts.
A start turn specifies the vehicle scope, observed DTCs and optional symptom
text. A refine turn replaces supplied observations rather than joining
unrelated captures. A changed scope requires a new start; a changed corpus
requires a fresh context. Reset/close invalidates any pending result. The host
must supply its current entitlement check and explicitly invalidate the
session on account/vehicle change. No transcript or identifier is persisted.
An optional provider receives only the existing minimized candidate packet,
not the transcript, vehicle scope, source text or keys. Local mode works
without an external model. This is structured follow-up, not a free-form
language-model chat, and does not authorize publication or ECU operation.

Example `turns.json` (synthetic context):

```json
{"turns":[{"action":"start","vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"},"dtcs":["P0300"],"symptoms":""},{"action":"refine","dtcs":["P0300","P0301"]}]}
```

```sh
node knowledge-cli.cjs cache-dialogue /private/account-cache turns.json 9
```

The caller's input file and stdout remain local and may contain private
observations. The CLI does not create transcript files. Native GUI wiring
and live provider qualification remain separate. Firebase is not needed by
the dialogue engine; authorization and release-key provisioning are host
responsibilities.

The desktop diagnostic and dialogue results include separate `communityLeads`
for exact linked documented variant scopes and full observed DTC combinations.
Rows are validated against the shared technical schema, digest and source
index; unresolved finding/resolution codes are never interpreted. The optional
external ranking provider does not receive community leads. An independently
reviewed catalogue is still required to interpret the actual observations.

## Natural-language technical chat (local)

The new `chat`, `cache-chat`, `chat-live` and `cache-chat-live` commands
use the signed package/cache and a fixed make/model/year scope.
Example vehicle.json:

```json
{"vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX"},"language":"fr"}
```

```sh
node knowledge-cli.cjs chat-live /path/to/authorized-package vehicle.json 9
```

Ask about a DTC, symptom, firmware, calibration, sources or next checks.
Use /reset and /quit in the terminal. The batch variants take the same
fields plus a questions array (maximum 16). Natural-language routing is
deterministic and bounded, not an unrestricted agent. DTCs mentioned in
questions are not scan evidence; no code combination or community repair is
confirmed. The structured diagnostic dialogue remains separate. No paths,
commands, publication, flash or automatic download can be selected by the
conversation. No transcript is saved by the client.

Optional local generative draft: separately install and configure Ollama
with cloud access disabled and an installed local model. Set
CAMARODIAG_LOCAL_MODEL to that model and CAMARODIAG_LOCAL_ONLY_ACK=1.
The client uses only http://127.0.0.1:11434/api/chat and rejects redirects.
This is an explicit host configuration, not a proof of the server's own
cloud-disabled configuration. Never point a proxy or cloud-enabled service
at that port. See https://docs.ollama.com/api/chat for the API contract.
No raw question, transcript, vehicle scope, source URLs, personal
identifiers, keys or binary data are sent by the client. A bounded set of
documentary excerpts and code tokens is passed to the configured local
service. Claims must cite supplied ephemeral tokens, then are displayed
separately as an **unverified model draft**, with original evidence
preserved. Citation membership does not prove truth. Invalid responses and
service failures fall back to the documentary answer; no generated claim
is published, treated as a confirmed diagnosis or executed.
A live local model integration test and native desktop GUI remain pending.

Community observations with independently reviewed bilingual definitions
are now resolved by the local evidence engine. The diagnostic result
returns them in `communityLeads`, separate from `hits`. The chat and
interactive console retain the corresponding sources and display a
reported finding/outcome only as a question-code match; `matchedDtcs`
is empty and `conditionMet`/ `observationConfirmed` are false for
question-only leads. The optional local model does not receive community
definitions. Legacy unresolved observations remain reference-only.


## Firmware/calibration file analysis

The local signed package reader now provides an offline catalogue digest
lookup for an explicitly selected file. It reports at most 30 matching
binding/reference pairs, their documentary vehicle scope and count of
unique objects of the same or different size in an exact scope. The local
digest is never emitted, transmitted or stored by the identifier. A
matching digest is an indexed generic-object lead, not a byte-for-byte
comparison against downloaded bytes; unknown files are not automatically
declared modified. Same-size counts are not similarity rankings.

Example `vehicle.json`:

```json
{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","fuel":"gasoline"}
```

```sh
node knowledge-cli.cjs asset-identify /path/to/authorized-package local.bin vehicle.json 9
```

Supply the authenticated release floor and content key as described above.
Absent engine/fuel and unresolved restrictions keep scope unknown.

The existing `asset-compare` additionally reports aggregate differences
by independently reviewed reference regions, if a signed layout is present
for the exact binary binding. Different lengths disable region attribution.
Unclassified bytes are counted separately; no parameters, scaling, ECU
checksums, candidate layout or calibration compatibility are inferred.

To discuss a report locally, use a scope file
`{"vehicle":{"make":"Chevrolet","model":"Camaro","year":2012,"engine":"LFX","fuel":"gasoline"},"language":"fr"}`:

```sh
node knowledge-cli.cjs asset-chat-live /path/to/authorized-package local.bin chat-scope.json 9
node knowledge-cli.cjs asset-chat-live /path/to/authorized-package local.bin chat-scope.json 9 <signed-binding-id> <cached-encrypted-reference>
```

The optional binding is an explicit host choice, not a model-selected
file. Without cached ciphertext the comparison downloads the approved
reference only. Local file buffers are released before interactive chat.
Ask "Expliquer l’analyse du fichier" or "Explain file analysis"; sources
and checks follow. /reset detaches the report. Only bounded aggregate
facts and source references remain in memory. This route uses a
deterministic explanation, never a local or cloud generative model.
No live catalogue coverage or production qualification is implied.


For an approved calibration pair, `asset-compare` additionally returns
`tableComparison`: reviewed pair status, per-table axis alignment,
engineering range of each image, changed value count and signed delta
interval with unit. Separate file-relative encodings permit different
layouts and lengths only when both images were independently reviewed.
Unknown or ambiguous candidate identities return no interpreted tables.
Cell deltas are withheld for unequal/missing axes; nonmonotonic or
non-finite data are marked invalid. No tolerance, interpolation or map
editing is applied. The existing `asset-chat-live` route explains a
bounded selection of these summaries and retains source references;
the full structured report remains in `asset-compare`. The chat does
not send these summaries to any generative model or the community service.


## Graphical desktop chat

The verified-package CLI now opens a standalone responsive graphical
interface in a local browser on Windows/Linux (Node.js 22.16+):

```sh
node knowledge-cli.cjs chat-gui /path/to/authorized-package vehicle.json 9
node knowledge-cli.cjs cache-chat-gui /path/to/private-cache vehicle.json 9
node knowledge-cli.cjs asset-chat-gui /path/to/authorized-package local.bin chat-scope.json 9
```

The scope JSON uses the same `{"vehicle":{...},"language":"fr"}` format
as chat-live. The asset route optionally takes a signed binding ID and
cached encrypted reference exactly as asset-chat-live; the local file is
released before chat starts. Ask "Expliquer l’analyse du fichier".
Open the printed private session URL in a trusted local browser. Do not
share the URL or run in a captured/shared terminal; its fragment is an
ephemeral session credential, not a corpus key. The page removes that
fragment from its address bar and keeps it only in page memory. A reload
requires the original still-valid session URL. Close the session from
the page or Ctrl+C; the local host also closes after 15 minutes without
an authenticated request.

The host binds only to 127.0.0.1 on an ephemeral port. It requires exact
Host/Origin and a random 256-bit bearer credential for every API request,
strict request bounds and fixed paths. No CORS, network-accessible
listener, arbitrary file route, browser keys, external assets, browser
storage or transcript file. Plain-text output is rendered with text nodes,
not markup. Cache mode checks the signed cache identity before/after each
request and closes if it changes or is evicted. Direct package mode uses
a fixed verified in-memory snapshot. Existing local Ollama opt-in works
for documentary GUI chat; it now excludes safety-critical, truncated,
obviously private/operational excerpts and question DTC fields from the
generation packet. Model output remains an unverified draft. File
analysis GUI does not use a model.

The browser interface is a separate local tool, not yet integrated into
the native Windows bridge form, Linux launcher or release installers.
It requires the pre-authorized package/key or encrypted cache and the
existing CLI runtime configuration. No desktop entitlement exchange,
live sync or production deployment is added here. The local service does
not isolate against a compromised browser or privileged local process;
browser extensions and terminal scrollback are outside its control.
Regression tests are written against synthetic corpora and the local
loopback host; they have not been executed in this development batch.

### Optional desktop chat ranking

The trusted desktop host may set CAMARODIAG_CHAT_RANKING=1 in addition to
CAMARODIAG_AI_PROVIDER=auto or crosscheck and the ranking configuration above.
This is a distinct opt-in: configuring a provider for the diagnostic CLI does
not activate it for chat. The standard chat, cache-chat, chat-live,
cache-chat-live, chat-gui and cache-chat-gui commands support this mode.
The GUI is a loopback browser session; it does not select models, change
quotas or obtain API keys. The CLI environment controls the policy before
the session starts. Local prose generation and ranking are mutually
exclusive in this CLI mode to avoid redundant inference.

Only documentary diagnosis candidates eligible for non-safety-critical ranking
are sent. Question DTCs are unobserved, and all condition flags are false;
a documented-scope match is presented as scope-unconfirmed for this ranking.
No user question, vehicle identifier, proprietary excerpt, community lead,
attachment, file analysis, identity or catalogue query is sent to a ranking
provider by the chat. Asset chat remains separate and local. The same per-router
cloud-call cap persists across reset. In-flight context invalidation stops
further calls and discards results; already submitted requests cannot be recalled.
The signed-cache identity is checked before, between and after ranking calls.

Terminal and browser responses display fixed provider labels, outcomes,
disagreement status and consumed call count. This is diagnostic provenance,
not proof of correctness. A cloud response never authorizes vehicle operations
or publication. Real API credentials, provider contractual review and
end-to-end live qualification are still required.

### Android on-device ranking

On a compatible Android device, the signed-corpus technical chat can use
Gemini Nano through ML Kit/AICore. The user explicitly enables local AI and
chooses either a documentary summary or candidate ranking. The ranking
packet contains at most twelve ephemeral tokens, unconfirmed scope status,
source counts, a bounded local retrieval score and allowed check tokens.
No raw question, DTC string, record ID, source text, account, capture,
firmware or calibration file is sent in ranking mode. Safety-critical
or observed-diagnostic results, and file-attached sessions, are excluded.

The returned ordering must include every admitted token exactly once.
Analogy remains below documented leads; all original hits and checks are
retained, including those outside the model window. Suggested checks are
presented separately and remain unverified. Failure, timeout, malformed
output and unsupported devices preserve the documentary answer.
No automatic cloud escalation or ECU action is permitted. Android cloud
ranking is not enabled. The actual device compatibility, build and model
behavior still require grouped qualification.

### Firmware and calibration comparison insights

The local asset comparison tool now derives a deterministic interpretation
from the validated aggregate report. The desktop asset-compare CLI exposes
an additional insights object; the local browser/terminal chat and Android
asset library/chat display the same core measurements:

- exact equality versus equal-length differences versus different lengths;
- common length, changed bytes/ranges and appended or missing bytes;
- reference layout coverage and classified versus unclassified differences;
- affected reference region categories, never inferred candidate layout;
- counts of aligned changed/unchanged tables, unaligned axes and invalid data.

The percentage is changed bytes divided by the common byte length. It is
not a similarity metric for shifted data, a behavioral change estimate, or
a compatibility probability. Extra/missing bytes are reported separately.
Region attribution requires an equal-length comparison and a reviewed
reference layout. Engineering table values are interpreted only for an
exact independently reviewed pair of generic binary objects with aligned
axes. Unknown files, undocumented regions and ambiguous pairs are not
decoded by guessing. None of these reports establishes origin, active
calibration, ECU checksum validity or programming suitability.

Both runtimes reject inconsistent aggregate counts and impossible range
counts before displaying the derived interpretation. The analysis is
deterministic and read-only; there is no generative model request, file
upload, corpus publication or ECU operation. Synthetic regression cases
cover equality, unequal lengths, partial region coverage and table status
counts; grouped test execution and real-world validation remain pending.

### Unknown binary reference shortlist

Offline identification now returns up to twelve distinct catalogue objects
to consider when no exact digest match exists. The shortlist is restricted
to reviewed binary firmware/calibration references with an exact documentary
vehicle scope (including engine and fuel). Unknown or conflicting scopes
are excluded. Duplicate logical bindings to the same content object are
collapsed. Same-size objects appear first, with deterministic tie breaking;
different-size objects may also be listed. The count is the number of unique
eligible objects, not a probability of identity or compatibility.

The desktop asset-identify command includes comparisonCandidates and
comparisonCandidateCount. Android displays candidate reference metadata
and an explicit file-picker comparison action using the selected signed
binding. A new local file selection is required; the previous local bytes
are not retained. No automatic download, similarity search by remote hash,
upload, ECU operation or corpus publication occurs. The chat receives only
aggregate candidate counts, not binding IDs or local file information.
Actual similarity requires an independent comparison; table interpretation
still requires an exact reviewed pair. Synthetic tests cover scope exclusion,
length differences, deduplication and absence of local hashes; grouped
execution and real-world qualification remain pending.


### Diagnostic coverage and qualification

The local diagnostic engine now reports coverage for every requested DTC
before truncating display results or constructing bounded model packets.
Each code distinguishes matching documentary scope, scope requiring
verification, analogy, community-only evidence and no matching local
reference. Counts are eligible records, not independent evidence sources;
documentary metadata completeness is separate from vehicle applicability.
A corpus gap is not a diagnosis and does not establish that no documentation
exists elsewhere. Android uses its existing scoped retrieval rules, including
per-code fallback analogies for mixed inventories; counts may differ from
desktop when the underlying scope rules or corpus snapshots differ.

The Android scan assistant, structured dialogue and technical chat display
these coverage results. The desktop CLI, structured dialogue and local
browser/terminal chat expose the corresponding reports. Ask "Couverture
documentaire", "Connaissances manquantes", "Documentary coverage" or
"Missing knowledge" to retrieve the latest diagnostic search's coverage
without a new lookup or model call. Summary preserves the same report;
reset and a new catalogue or identity query invalidate that context.
Question coverage remains a retrieval result, not a physical observation.

Documentary hits also explain named missing or conflicting vehicle qualifiers
per alternative documented scope. Year, market, engine, transmission and
other applicability constraints are not silently merged across alternatives.
The result preserves required DTC combinations and unconfirmed physical
conditions. The UI shows at most three distinct alternatives and indicates
additional options. No confidence percentage, confirmed fault, external
research, background upload, community publication or ECU operation is
inferred from a coverage gap. Follow-up research and independent validation
remain distinct tasks.

The structured PC dialogue preserves baseline documentary checks alongside
optional model suggestions and awaits the host's session authorization
before, between and after inference. Busy admission covers asynchronous
authorization; reset and context invalidation discard in-flight answers.
Synthetic regression tests cover mixed code inventories, truncated displays,
contextual follow-ups, alternative scopes and authorization races. Grouped
compilation and test execution are still required.
