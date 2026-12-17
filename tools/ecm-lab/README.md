# CamaroDiag — ECM research bench (external, offline)

Two independent backends. Neither is distributed in CamaroDiag nor constitutes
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
then inspect CPU state before any stepping. No inference of physical
programming support follows. Delete the staging directory after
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
never Hardware; start in Key-On Engine-Off. Use the existing CamaroDiag
Windows bridge device selector for the virtual shim. Select J2534 ISO15765.
Android and bridge virtual-device provenance must first be wired and
verified as simulation; do not connect through a production physical
session or reuse simulated ECU identity as physical validation. Do not
configure any guessed FlexFuel write DID. Explicitly record the simulator
configuration and distinguish synthetic responses from firmware execution.
Linux path is Renode/vcan after the FlexCAN implementation; the simulator
TCP mode is not assumed to be compatible with CamaroDiag's bridge protocol.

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
