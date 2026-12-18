# Cross-make diagnostic record v2

`diagnostic_v2` is an additive, versioned technical projection inside each existing
signed corpus entry. Original fields, IDs and source records remain unchanged;
no widening of vehicle applicability is authorized. This is an internal format,
not a claim of ISO/SAE certification.

- `applicability.variants`: OR across separate exact vehicle variants; each variant
  is an AND of its documented constraints. A null or empty field means unknown,
  not unrestricted. Generic model lists and extra makes require verification.
- `powertrain`: propulsion (combustion/hybrid/plug_in_hybrid/electric/fuel_cell),
  fuels (gasoline/diesel/ethanol/lpg/cng/hydrogen etc.), fuel system (carburetor,
  injection, none), injection type (port/direct/dual/other), aspiration, engine
  identifier with namespace, flex-fuel capability, ethanol limit and conversion
  state. Unknown fields are null/empty; no inference from a manufacturer code
  without a qualified engine catalogue. Transmission, body, equipment, market,
  vehicle class and production cutoffs are separate constraints.
- `diagnostic`: primary DTC namespace and code, related DTCs (not prerequisites),
  explicit code condition with minimum count, symptom bytes, ECU/protocol fields,
  safety flags. Legacy numeric codes are not OBD-II codes.
- `content`: original text, optional bilingual summary/limitations, structured
  causes, checks and measurements. Empty lists mean not yet extracted; do not
  invent steps or translate by copying a string into a different language.
- `evidence`: exact original references and verification status; a snippet is
  not a fully reviewed manual. No record grants ECU execution authorization.

The migration is deterministic and additive. It does not certify legacy facts,
repair results, fuel compatibility or data rights beyond the original evidence.
The publisher checks the previous record digest, and the same encrypted queue
and Git CAS apply. Existing readers may ignore the additive field during the
transition. Readers must explicitly implement multi-variant/unknown semantics
before using it for automatic applicability. Community records remain separately
coded and require a trusted catalogue mapping; never infer scope from IDs.
New reviewed documentary patches are normalized against the merged source
index by the publication engine before idempotency comparison and commit. A
supplied inconsistent projection is rejected, and existing normalized rows
are checked when opening and before sealing a package. A source correction
that affects a projection must explicitly update the dependent rows in the
same reviewed patch; inconsistent projections are held for review. Legacy
packages remain readable. Community codes still require catalogue resolution.
