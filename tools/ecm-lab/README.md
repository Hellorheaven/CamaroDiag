# CamaroDiag — ECM research bench (external, offline)

Two external backends and one standalone native synthetic bench. None constitutes
physical ECU validation. No external code is vendored; no firmware is copied
into this repository. Do not connect any real CAN adapter or vehicle.

## A. Renode: actual firmware research

Install Renode separately from https://github.com/renode/renode/releases.
Linux preparation: Git, Bash, sha256sum. The upstream MPC5567 platform
(platforms/cpus/mpc5567.repl, blob ada38437f33b8b0813f6346ddd204b6068622f18)
has the e200z6 CPU and 2 MiB flash, but no FlexCAN declaration.
Our initial MPC5566 research platform uses 3 MiB mapped memory and 128 KiB SRAM
per NXP MPC5566 RM, retaining candidate INTC/eSCI models. Mapped memory does
not emulate flash protection, ECC or erase/programming. Board identity is not verified. The full image has a corroborated BAM
reset-vector candidate (see below); this is not a successful boot.

Obtain the three original BINs locally from the authorized Knowledge corpus.
Run for each independently (never pad or alter the original):

    bash tools/ecm-lab/prepare-renode.sh /private/path/original.bin
    bash tools/ecm-lab/prepare-renode.sh /private/path/original.bin --launch
    bash tools/ecm-lab/prepare-renode.sh /private/path/full-original.bin --launch-step

The script checks exact Git blob identity and size, stages a private copy,
records SHA-256, loads the full image at 0 or the short image at 0xA0.
The missing 160 bytes are NOT recovered; the short images cannot establish
boot behavior. No PC is guessed, no start or GDB/network listener is issued.
Prefer the full image for boot analysis. Direct inspection of all three
corpus blobs on 2026-12-17 found boot identifier 0x5A at logical 0x4001
and vector 0x4010 at 0x4004 in the full image only; the two short images
have no matching identifier at this position after +160 alignment. The
full image's first instruction at the candidate vector has PPC major
opcode 18 (branch). NXP RM sections 4.4.3.5 and 16.4 corroborate LAS1
0x4000 and vector at +4. The loader independently checks these two fields
and reports the candidate. It does NOT run BAM, set MMU/VLE state, or
execute the image. For an explicitly controlled first step in an isolated
Renode instance, the candidate monitor command is `sysbus.cpu PC 0x4010`;
then inspect CPU state before any stepping. The optional --launch-step script
selects SingleStepBlocking, prints PC, requests exactly one instruction and
prints PC again. It refuses short images. See https://renode.readthedocs.io/en/latest/basic/control.html .
The experiment is not a successful boot, and the monitor remains interactive.
No inference of physical programming support follows. Delete the staging directory after
manual sessions; never publish logs containing firmware or personal identifiers.

Milestones (all NOT RUN):
1. Load and confirm CPU/memory map against the original. Identify boot entry
   from the full dump and BAM documentation, then set PC explicitly.
2. Execute single steps, record missing MMIO / exceptions. Do not mask them
   with fabricated success. Implement only proven clock/INTC/watchdog behavior.
3. Add a validated legacy FlexCAN model (MPC5566 A/B/C/D at
   0xFFFC0000/0xFFFC4000/0xFFFC8000/0xFFFCC000). Confirm buffer, IRQ,
   endianness and timing against NXP reference manual. Do not assume a
   modern S32K model is register-compatible.
4. Only then attach a Linux virtual-only SocketCAN interface (vcan),
   never can0 or hardware; no forwarding to a physical adapter.
5. In isolated VM, manually enable GDB and source flexfuel-watchpoints.gdb.
   Use one read watchpoint at a time; log the PC and access, not raw dumps.
   Correlate any diagnostic request and response with a firmware access.
   Repeat with other same-OS images. Do not infer a DID from an offset.

An opt-in initialization-only model is now provided separately:
`Mpc5566FlexCan2Init.cs`, `mpc5566-flexcan2-init.repl` and
`flexcan2-init-check.resc`. It covers the four FlexCAN2 instances, MCR
freeze/disable and reset configuration, masks and 64 message-buffer storage.
Undefined words are rejected until initialized. The internal LPB loopback
subset now moves classic 11/29-bit data frames between initialized
mailboxes, with acceptance masks, RX full/overrun, read lock/unlock,
self-reception disable, TX/RX flags and write-one-to-clear behavior.
The model drives 18 level IRQ outputs per controller from IFLAG & IMASK:
MB0..15 individual, MB16..31 and MB32..63 grouped. The platform connects
all 72 outputs to the documented INTC vectors (A 155..172, B 283..300,
C 176..193, D 311..328). This reuses Renode's existing MPC5567 INTC;
CPU interrupt delivery and its priority/acknowledge semantics are not yet
validated for MPC5566. Error/warning/bus-off interrupts remain unmodeled.
The frame-event counter is not a real timer or bus clock. Handshakes and
frame completion are instantaneous model approximations. Multiple matching RX mailboxes now follow the documented first-free /
last-overwritten queue rule in individual-mask mode. An explicit two-node
laboratory link is also available: connect two frozen instances in the
same paused machine, initialize their mailboxes, enter normal mode and
call StepLaboratoryBus on the sender to process its single armed TX.
The receiver must be active in the peer mode and configured with matching
bit-timing fields (a conservative equality approximation, not physical
timing). Without an eligible peer TX stays pending and no completion flag
is set. An eligible peer acknowledges the idealized frame even if no RX
filter matches. Simultaneous classic data TX now arbitrates on the 11-bit base identifier,
standard data versus extended SRR at equal base, then the remaining 18 bits.
The lower arbitration field wins; the loser remains armed for a subsequent
explicit step, with no TX completion flag. The result is prefixed PEER_WON_
when the initiating node loses. Equal arbitration fields remain unsupported
(no invented ACK, collision or completion). This does not model bit-level
timing, controller-internal mailbox arbitration or error confinement.
Reference: Bosch CAN 2.0 part B pp.43–45 and
https://canopen.nl/en/technology/can/message_format/ .
Cancellation uses inactive TX CODE 8. `AdvanceLaboratoryBus(1|2)` advances pending frames from either node, even
if the invoking node has no TX. It stops on the first no-progress result,
reports DRAINED, LIMIT or BLOCKED with the count, and never retries a missing
ACK automatically. This is a manually advanced in-process model, not CANHub,
vCAN, a real bus or automatic delivery while the CPU executes.
A matching frame selected for a locked mailbox is now deferred in a
single internal receive slot; later matching frames replace it. The old
mailbox remains unchanged until TIMER or another CS read unlocks it.
Unlock publishes the latest frame with its arrival counter and sets the RX
flag; deactivating the locked mailbox discards the deferred frame.
This is an atomic-event approximation, not the hardware's two SMBs or BUSY
cycle-level behavior. Actual error confinement/retries, remote frames,
listen-only mode, real timing and verified CPU interrupt service remain
unsupported. No claim of successful boot. Run the independent model assertions, without a firmware image:

    cd tools/ecm-lab
    renode --console --disable-gui flexcan2-init-check.resc

To exercise the two registered Renode instances rather than the isolated
method fixtures, in a fresh paused machine run:

    cd tools/ecm-lab
    renode --console --disable-gui flexcan2-peer-demo.resc

The demo arms A while B is frozen, checks pending TX without ACK, then
enables B and explicitly advances the modeled frame. It displays the two
flags and RX data, then clears the flags. Expected values are comments,
not a captured successful execution. No physical adapter or firmware.

Or load a verified original with the initialization subset (no CPU start):

    bash tools/ecm-lab/prepare-renode.sh /private/path/original.bin --launch-flexcan-init

Register and IRQ source: NXP MPC5566RM rev 2, Table 10-9 (pp.10-22..23,
10-26..28), ch.22 pp.22-4, 22-7..9, 22-13, 22-22..29,
https://www.nxp.com/docs/pcn_attachments/15160_MPC5566RM.pdf .
Renode C# peripheral and preinit loading: https://renode.readthedocs.io/en/latest/advanced/writing-peripherals.html
and https://renode.readthedocs.io/en/latest/advanced/platform_description_format.html .
These source assertions have not been executed.

References: https://www.nxp.com/products/MPC5566 ;
https://renode.readthedocs.io/en/latest/basic/machines.html ;
https://renode.readthedocs.io/en/latest/debugging/gdb.html ;
https://renode.readthedocs.io/en/latest/host-integration/can.html

## B. GM ECU Simulator: synthetic protocol tests

External Windows VM only: https://github.com/hjtrbo/GM-ECU-Simulator .
Upstream describes J2534 04.04 (32/64 bit), ISO15765, raw CAN localhost
and DPS simulator mode. It is not a CPU emulator; its BIN replay is logger
data, not a GM flash image. Upstream declares personal/noncommercial AGPL
use and a separate commercial license; confirm use rights before running
for a business. No bundling, paid license, registry change or installation
is performed by this project.

See gm-simulator-preflight.ps1 for read-only inspection of both registry
views. Install/register the external shim only inside a dedicated Windows
VM with no physical adapter; follow upstream setup. Select J2534 mode,
never Hardware; start in Key-On Engine-Off. The known GmEcuSim registration is now excluded from normal physical
CamaroDiag bridge discovery, like the existing CamaroDiag virtual PassThru
provider. Do not route it through a production physical session.
Android and bridge virtual-device provenance must first be wired and
verified as simulation; do not connect through a production physical
session or reuse simulated ECU identity as physical validation. Do not
configure any guessed FlexFuel write DID. Explicitly record the simulator
configuration and distinguish synthetic responses from firmware execution.
Linux path is Renode/vcan after the FlexCAN implementation; the simulator
TCP mode is not assumed to be compatible with CamaroDiag's bridge protocol.

## C. Native synthetic bench (no external simulator license required)

Build independently with a C++20 compiler: make -C tools/ecm-lab.
Portable stdin/stdout: tools/ecm-lab/synthetic-ecu --stdio normal.
Enter one hex PDU per line, e.g. 0902, 221234, 3BA101, 221234.
The synthetic fault can be normal, reject, wrong-ack, lost-ack or no-effect.
Append `--denied` after the fault name to start with admission refused,
for example `--stdio normal --denied` (or `--vcan normal --denied` in the
isolated namespace). The admission readback is false and all supported
mutation requests are refused without changing RAM state.
The 1234/1235/1236, A1 and 63 identifiers are fictional fixtures, not GM
identifiers. The state exists only in RAM. The tool does not open firmware,
persist changes, unlock security or expose a production profile. The Android
owner simulator supports the same three initial read-only fixtures; mutation
remains refused there. Neither synthetic backend qualifies any OEM mapping.

Linux virtual ISO-TP: use a dedicated namespace containing exactly lo and
an UP vcan0, following the existing tools/obd-simulator/README.md lab setup.
Run tools/ecm-lab/synthetic-ecu --vcan normal as non-root within that
namespace. The existing vcan_guard is reused, rejects physical/master/link
interfaces, and checks topology before request dispatch and reply. The
endpoint binds only 7E0/7E8; no hardware fallback. Do not
forward this bus to hardware. No other transport is opened. Idle limit 60s,
1000 requests per process. ISO-TP and fault behavior require grouped bench
validation; no production bridge integration is implied. The portable
make -C tools/ecm-lab self-test target is for the grouped recipe.

### Windows transaction recipe against the same native process

Build synthetic_ecu.cpp with a C++20 compiler on Windows (for example MSVC
`cl /std:c++20 /EHsc synthetic_ecu.cpp /Fe:synthetic-ecu.exe` from the lab
directory). Then run the standalone .NET 8 recipe:

    dotnet run --project tools/ecm-lab/windows-recipe -- C:\absolute\path\synthetic-ecu.exe

It links the real native transaction core from the Windows bridge, but not
its driver, network, or installer. The process receives only fixed synthetic
PDUs via stdin/stdout, and checks the lab marker. Run only your own reviewed
local executable. Every scenario gets a fresh RAM-only state. It exercises
GMLAN 3B, UDS 2E and HVAC across the five faults, with explicit synthetic
result labels and independent readback after cleanup. It also checks denied
HVAC admission across all five faults: no control command is sent and the
synthetic actuator remains inactive. Denied admission is also covered for both
FlexFuel transaction dialects (3B and 2E), with zero write and backup attempts
and an independent read of the unchanged synthetic parameter. Linux's grouped
native test exercises the same matrix in memory; Android's owner simulator
has a live admission switch and keeps the three fixture reads read-only.
Android transaction fixtures cover denial before entry and revocation during
backup. These are source assertions, not observed test results. This is not a J2534
shim test, durable backup or physical validation. No commercial GM ECU
Simulator license or third-party code is required for our own lab.

Acceptance matrix:
- Windows bridge: virtual device discovery, connect, OBD reads, disconnect.
- Android: bridge virtual-session provenance, no physical qualification.
- Linux: vcan-only transport, frame capture and no real interface access.
- GDS2/DPS: legal standalone VM, synthetic data only, no real ECU.
- FlexFuel: evidence of actual OS dispatch and persistence required;
  synthetic responses never qualify a read/write definition.

Status: source preparation only; Renode not installed in authoring
environment, GM ECU Simulator not installed, no emulator or release test
executed, no verified boot, CAN connection, or OEM write profile.
