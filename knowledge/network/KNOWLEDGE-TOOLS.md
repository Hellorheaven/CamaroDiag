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

## Local CLI for Windows and Linux

`node knowledge-cli.cjs --help` (Node.js 22.16+). Use an authorized local
package directory containing the three existing encrypted distribution files.
Set the matching content key and key ID in the local process environment
(`KNOWLEDGE_ENCRYPTION_KEY`, `KNOWLEDGE_CONTENT_KEY_ID`) through an authorized
host; never place them in a command, script, repository or issue. No publisher
private signing key or GitHub token is necessary. CLI does not implement a
Firebase sign-in flow or download releases. Native desktop clients must
persist the greatest accepted release sequence and digest themselves.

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
there is not yet a full common runtime. Windows/Linux native UI and authorized
key retrieval, Android ECU asset browsing, provider invocation, contribution
admission/independent evaluation, and live Firebase deployment remain separate
work. No workflow, server resource, new branch, release or user capture is
created by this implementation.
