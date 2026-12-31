# CamaroDiag — 2012 LFX FlexFuel (read-only)

## What this observation does

For a selected **2012 Camaro with the LFX engine**, CamaroDiag reads fuel information **actually advertised** by the ECU through SAE Mode 01 OBD-II. This is a one-time survey and never sends a programming command.

## Equipment and connection

- A compatible, physically connected ELM/STN OBD adapter, or a physical Windows J2534 bridge with approved standard OBD read capability.
- The 2012 Gen 5 Camaro LFX vehicle selected in the garage.
- An ECU that actually responds to the requested PIDs. Not every 2012 LFX controller or calibration is assumed to support the ethanol PID.

## How to use it

1. Connect a real adapter and select the vehicle.
2. Open **Calibration Workshop → 2012 LFX FlexFuel**.
3. Select **Read ECU ethanol and fuel trims (read-only)**.
4. Inspect **ECU-reported ethanol content** (PID 52), plus bank 1 and bank 2 short/long-term fuel trims (PIDs 06, 07, 08 and 09).
5. For repeated live data where supported, use **Live Telemetry**. The workshop survey does not continuously poll the ECU.

Each PID is either shown with a value from a valid reply, **not advertised by the ECU**, or **advertised but no valid reply**. Missing information is **never displayed as a fake 0% reading**. The screen warns when the selected VIN has not been matched against an independently read physical ECU identity.

## Observation history and CSV export

You can press **Read ECU ethanol and fuel trims** repeatedly during the same connection. The workshop keeps **up to the 512 most recent observations** in memory, displays the number of valid ethanol readings and the observed minimum/maximum, and offers an **Export fuel readings (CSV)** action.

The detailed export uses CSV schema **V6** and preserves the VIN, session, source, timestamps, PIDs, availability, decoded values, raw bytes and raw OBD replies when present. The separate GMLAN VAT audit also preserves the physical transport epoch and the app connection/acquisition generations on each report; an export with no report explicitly states that no physical session was captured. `OBSERVATION` rows contain reported data; `EVIDENCE_SUMMARY` rows separately contain calculated counts, ranges and differences. `ENDPOINT_COMPARISON` rows mirror the first-to-last comparison: each endpoint's availability, exact timestamps and deltas only when both values are qualified. The `utc_millis` column on each `before` or `after` row uses that endpoint's own timestamp; delta rows use the final endpoint timestamp. Both calculated row types are marked `DERIVED_EVIDENCE` and must not be interpreted as raw measurements. An empty numeric cell never means zero.

The history export describes observations in the retained window (up to 512). The pinned-comparison export contains the two physical endpoint observations (the pinned reference and latest survey), while also including the aggregate evidence calculated from the complete rolling window shown in the panel. The observations, aggregate window and pinned timestamp are captured atomically; publication is refused if any of them changes during export. If a later read attempt fails while the verified physical history remains valid in the current session, the retained comparison can still be exported and is marked as not current in the UI. Each observation has an explicit role (`HISTORY`, `PINNED_REFERENCE`, `LATEST`). If the pinned reference has been evicted from the rolling window, the history export retains its timestamp and marks it as not included; the comparison export separately retains the pinned observation itself.

Changing vehicles or connections, or starting a nonchronological series, resets the current history. If an acquisition is cancelled by account or transport invalidation, new OBD/ECU reads remain blocked until the previous coroutine has fully completed transport cleanup; cancellation does not release the transport prematurely. This is not durable telemetry recording or continuous automatic acquisition.

**Release validation**: compilation, automated checks and physical hardware validation are intentionally grouped at the CamaroDiag 2.1.2 release gate; no intermediate test/build is run during development. These statistics do not establish FlexFuel activation.

## What it does not prove

A plausible ethanol reading does not establish a fitted physical ethanol sensor, enabled FlexFuel calibration, E85 compatibility, or valid ECU map. STFT/LTFT fuel trims are not ethanol measurements. Catalog ECU service part numbers do not identify the installed firmware.

**This operation does not enable E85, write any ECU value, change calibration maps or restore firmware.** A physical vehicle/hardware validation is needed before claiming such compatibility.

## Release functional tests

The existing Run All button performs one physical fuel survey when the selected vehicle and connection are compatible. The report separates the overall survey, ethanol reply (PID 52), recognized fuel type (PID 51), all four STFT/LTFT replies and all four operating context replies (fuel system status, load, coolant temperature and RPM). Missing results remain NOT_TESTED; one PID reply does not qualify the others. A physically reported 0% is a valid observation, but does not confirm the sensor or FlexFuel activation. No additional pre-release physical test is required.


Diagnostic admission now distinguishes an operation's owning job from competing operations: LFX acquisition, GMLAN identification, VAT reads and Mode 09 identification no longer block themselves when rechecking context after suspension. All other diagnostic jobs remain blocking until they have actually completed.


## Transport transitions and read cleanup

Physical adapter changes, explicit disconnect, and simulator switching now invalidate FlexFuel/identity read generations first. Before closing or reusing the transport, the connection ViewModel waits for the actual completion of the LFX acquisition, Mode 09 identity, and GMLAN/VAT identity jobs. It joins the coroutine jobs themselves rather than relying on UI activity flags, allowing already-started OBD/J2534 session cleanup to finish. A superseded transition remains cancellable and rechecks its generation before proceeding.

This change does not qualify any write profile. It adds no ECU exchange and does not alter the retained historical evidence.


## 2026-12-26 — serialize FlexFuel cleanup on account changes and transport loss

- Defect: account changes and communication-loss handling invalidated generations and cancelled reads, but immediately called `obdManager.disconnect()`. Coroutine cancellation is asynchronous, so the physical transport could close before LFX, Mode 09, or GMLAN/VAT OBD/J2534 sessions had exited.
- Fix: both paths capture the relevant diagnostic jobs before invalidation, cancel/invalidate the operations, and await completion with `join()` in a cleanup coroutine. The transport is disconnected and its UI state reset only afterward.
- Race protection: deferred cleanup checks the connection generation (and, for account changes, the account-session generation). If a newer connection or account takes ownership, stale cleanup cannot disconnect the replacement transport.
- `clearVehicleEvidence` now accepts `disconnectTransport=false` for account changes: evidence invalidation remains immediate while physical teardown is deferred until the diagnostic jobs finish.
- Modified file: `MainViewModel.kt`. Existing connection transitions retain their FlexFuel cleanup wait before transport reuse.
- Static inspection only. No tests, builds, compilation, CI, ECU communication, ECU writes, or Firebase access. Runtime validation remains grouped at milestone 2.1.2.


## 2026-12-26 — vehicle change during a FlexFuel acquisition

When the VIN or selected vehicle profile changes, evidence invalidation remains immediate: identity generations advance, the current history is cleared, and results from the previous context can no longer be published. J2534 bridge teardown is now deferred when an LFX acquisition, Mode 09 identification, GMLAN/VAT identity read, J2534 memory capture, or UDS/OBD scan still owns a scoped session. Cleanup waits for those jobs to finish before closing the bridge.

A vehicle-cleanup generation and the connection generation prevent stale cleanup from closing a bridge that a newer vehicle transition or connection has taken over. When no read job is active, the existing immediate J2534 disconnect behavior is preserved. Standard OBD adapters are not disconnected by this path, matching the previous behavior.

Static inspection only. No tests, builds, compilation, CI, ECU communication, ECU writes, or Firebase access. Runtime validation remains grouped at milestone 2.1.2.


### Transport cleanup during account and link transitions

Account changes and communication loss reserve the transport until diagnostic jobs that may own a session have completed: FlexFuel acquisition, Mode 09/GMLAN identification, J2534 memory capture, UDS read, OBD scan, mileage audit, history restore, functional campaign, and CAN capture/request (including detached jobs). Jobs are captured before invalidation/cancellation; deferred disconnect waits for their actual completion. A connection generation prevents cleanup from an older session from closing a replacement link. Local catalogue and FlexFuel archive operations are excluded because they do not hold a transport session.

On link loss, generations for UDS reads, OBD scans, mileage audits, Mode 09/GMLAN identification, and J2534 memory captures are also invalidated and their jobs cancelled before the disconnected state is shown. Cleanup then waits for the captured jobs to complete before closing the transport; suspended results from the old link cannot be published.

Explicit connection transitions (J2534, USB/Bluetooth/Wi-Fi, and simulator) capture read jobs before generation invalidation, wait for their completion, then stop CAN jobs and close the previous transport before opening the next one. The disconnect path follows the same order. `markAdapterDisconnected` can skip starting a second asynchronous teardown when the connection manager already owns the serialized close sequence; this prevents stale deferred cleanup from closing the replacement link.


## VAT attempt export without a report or GMLAN identity

An attempt context is captured when the read starts: selected vehicle VIN, model year, engine code, application timestamp, and connection/acquisition generations. These fields describe the selected profile and application operation; they are never presented as a physical ECM identity. If no GMLAN identity is available, the export explicitly marks ECU VIN, OSID, and responder as NOT_OBSERVED. If a prior GMLAN identity is retained, it remains in a separate row labelled as retained identity-observation context and is not attributed to the failed attempt.

A transport loss preserves the attempt context and generations as history. Account, profile, licence, vehicle, or VIN invalidation clears this context. No adapter, transport, protocol, endpoint, or physical epoch is inferred: without a VAT report, those fields remain NOT_CAPTURED_NO_REPORT. Historical BIN comparisons remain attached with their independent provenance.
