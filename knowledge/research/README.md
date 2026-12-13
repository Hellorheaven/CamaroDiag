# Research intake — not the signed production corpus

Collected 2026-12-13 for subsequent independent technical qualification.

| Collection | Observed intake |
|---|---:|
| Generic OBDex DTC title and citation records | 9,532 |
| Retained DTC source link occurrences (not distinct URLs) | 30,799 |
| OBDex Mode 01 and Mode 09 PID definitions | 132 |
| OBDb model/brand repositories discovered | 382 |
| OBDb model signal snapshots | 14 |
| OBDb selected signal definitions across those snapshots | 1,977 |
| Distinct external file references by extension and Git blob SHA | 252 |

The seven DTC families are split into JSONL parts with source paths, source
blob hashes and per-family counts. These are titles in English and German
with source citations and upstream review dates, not full translated service
manuals or confirmed vehicle diagnoses. The upstream README reports 9,533
DTCs; the retrieved family files contain 9,532, including 625 C0 records
rather than the advertised 626. Do not invent the missing record.
Upstream review does not establish independent CamaroDiag verification.
The 132 PID definitions are staged as source snapshots, with the CC0 license.

The OBDb derived snapshots are CC BY-SA 4.0, credited to OBDb contributors,
with original source blob hashes and the license. The selection retains only
Mode 01 and 22 definitions and excludes identifier-related signals. Debug
flags and year exclusions remain intact; do not infer applicability from
a model label or treat encoded bounds as a diagnostic threshold.
The upstream project requests contact before launching products using its
data. Review attribution/share-alike and contact before integration.

The asset index contains reference metadata only: 93 BIN, 46 XDF, 19 MSQ,
93 INI and one HEX, after filtering and Git-blob deduplication. No external
binary content has been downloaded or placed in this repository. BIN is an
unclassified format and may contain a calibration, firmware, or both. Git
blob identifiers are not SHA-256 content hashes or proof of authenticity.
The source archive license does not necessarily cover its archived files.
Speeduino tunes have noncommercial terms; OEM redistribution requires
separate authorization. Do not publish, execute or flash these candidates.

## Next intake steps

1. Build independently verified model/year/engine/fuel/ECU scope from
   manufacturer references and official vehicle datasets.
2. Review original citations (priority: GM OBD diagnostic parameter index
   1995–2025; NHTSA manufacturer communications; GM service information).
   Store factual original summaries and exact applicability, including
   restrictions. Public availability alone does not grant republication
   rights to OEM manuals.
3. Review generic definitions separately from manufacturer-specific codes.
   Translate reviewed summaries to French without inventing scope or causes.
4. For authorized binary material only, inspect provenance and privacy,
   identify exact controller and software/calibration versions, compute
   SHA-256 from the bytes, and submit to the existing reviewed asset workflow.
5. Publish through the existing independent review and signed-corpus process.
   Keep the research directory out of released client packages until
   qualification. This collection does not alter knowledge.enc, the signed
   manifest, or the production release.

No device operation, compatibility guarantee, deployment, independent
technical approval, or production corpus update is implied by these files.
