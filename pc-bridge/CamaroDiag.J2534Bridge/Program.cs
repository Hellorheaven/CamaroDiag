using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;

namespace CamaroDiag.J2534Bridge;

internal static class Program
{
    // Launching from the Windows Start menu is graphical. Console commands
    // are kept as an explicitly invoked compatibility and CI interface.
    [STAThread]
    private static int Main(string[] args)
    {
        if (OperatingSystem.IsWindows() &&
            (args.Length == 0 ||
             (args.Length == 1 && args[0].Equals("--ui", StringComparison.OrdinalIgnoreCase))))
        {
            BridgeConsoleWindow.HideOnlyStandaloneConsole();
            ApplicationConfiguration.Initialize();
            Application.Run(new BridgeDesktopForm());
            return 0;
        }
        return RunCommandLineAsync(args).GetAwaiter().GetResult();
    }

    private static async Task<int> RunCommandLineAsync(string[] args)
    {
        if (!OperatingSystem.IsWindows())
        {
            Console.Error.WriteLine("CamaroDiag J2534 Bridge requires Windows 10/11.");
            return 2;
        }

        // Help is intentionally resolved before updater, DLL enumeration,
        // network listener and *all* protocol/ECU command dispatch.
        // A mixed --help + destructive option is rejected without I/O.
        if (BridgeCommandLineHelp.IsHelpRequest(args))
            return BridgeCommandLineHelp.Run(args);
        // Offline GM envelope preview must never fall through to hardware dispatch.
        if (args.Contains(GmlanEnvelopePreview.Command, StringComparer.OrdinalIgnoreCase))
            return GmlanEnvelopePreview.Run(args);
        // Offline GDS2 preview must never fall through to hardware dispatch.
        if (args.Contains(NativeVatNumericReview.Command, StringComparer.OrdinalIgnoreCase))
            return NativeVatNumericReview.Run(args);
        if (args.Contains(NativeFlexFuelAnchors.Command, StringComparer.OrdinalIgnoreCase))
            return NativeFlexFuelAnchors.Run(args);
        if (args.Contains(GdsCalibrationHistoryPreview.Command, StringComparer.OrdinalIgnoreCase))
            return GdsCalibrationHistoryPreview.Run(args);
        // Native Knowledge commands must never reach hardware dispatch.
        if (args.Contains("--knowledge-head", StringComparer.OrdinalIgnoreCase) ||
            args.Contains("--knowledge-inspect", StringComparer.OrdinalIgnoreCase) ||
            args.Contains("--knowledge-sync", StringComparer.OrdinalIgnoreCase) ||
            args.Contains("--knowledge-status", StringComparer.OrdinalIgnoreCase) ||
            args.Contains("--knowledge-query", StringComparer.OrdinalIgnoreCase))
            return await KnowledgeNativeNetwork.RunAsync(args);
        if (args.Contains("--knowledge-compare", StringComparer.OrdinalIgnoreCase) ||
            args.Contains("--knowledge-key-status", StringComparer.OrdinalIgnoreCase))
            return KnowledgeNativeComparison.Run(args);
        if(args.Contains("--audit-j1979-scr-history",StringComparer.OrdinalIgnoreCase)){
            try{
                if(args.Length!=4||args[0]!="--audit-j1979-scr-history"||
                    args[3].Length==0||args[3].Any(c=>c<'0'||c>'9')||
                    !int.TryParse(args[3],System.Globalization.NumberStyles.None,
                        System.Globalization.CultureInfo.InvariantCulture,out int distance))
                    throw new ArgumentException("Usage: --audit-j1979-scr-history BEFORE_HEX AFTER_HEX DECLARED_KM");
                var review=ObdJ1979Mode08Definition.ReviewScrHistoryHex(args[1],args[2],distance);
                Console.WriteLine(System.Text.Json.JsonSerializer.Serialize(new{
                    schema="camarodiag-j1979-scr-history-review-v1",outcome=review.Outcome,
                    inducement_transition=review.InducementTransition,
                    declared_distance_km=review.DeclaredDistanceKm,conditional_only=true,
                    context_verified=false,reinitialization_verified=false
                }));
                return 0;
            }catch(ArgumentException error){
                Console.Error.WriteLine(error.Message);return 2;
            }catch(FormatException error){
                Console.Error.WriteLine(error.Message);return 2;
            }
        }
        // Archive comparison must never fall through to adapter or TX dispatch.
        if(args.Contains(ObdGmDpfWorksheetCli.Command,StringComparer.OrdinalIgnoreCase))
            return ObdGmDpfWorksheetCli.Run(args);
        if(args.Contains(ObdJ1979DpfReportComparison.Command,StringComparer.OrdinalIgnoreCase))
            return ObdJ1979DpfReportComparison.Run(args);
        // Parse the dedicated command before token-based dispatch of other operations.
        if (args.Length > 0 && args[0] == ObdJ1979FunctionalScan.Command)
            return ObdJ1979FunctionalScan.RunVendor(args);
        if (args.Length > 0 && args[0].Equals(ObdJ1979LegacyCli.Command,StringComparison.OrdinalIgnoreCase))
            return ObdJ1979LegacyCli.RunDedicated(args);
        // File-only CJ/1 conversion must reject mixed hardware flags
        // before any adapter discovery or ECU command.
        if (CamaroDiagConnectors.Windows.J1979UsbCli.IsExportCommand(args))
            return CamaroDiagConnectors.Windows.J1979UsbCli.Export(args);
        if (ConnectorFirmwareIntegrityCli.IsCommand(args))
            return await ConnectorFirmwareIntegrityCli.RunAsync(args);
        if (args.Contains(ConnectorFirmwarePackageCli.Command,StringComparer.OrdinalIgnoreCase))
            return ConnectorFirmwarePackageCli.Run(args);
        if (args.Contains(ConnectorFirmwareRomCli.Command,StringComparer.OrdinalIgnoreCase))
            return await ConnectorFirmwareRomCli.RunAsync(args);

        if (args.Contains(ObdJ1979Mode06PhysicalReview.ExtractCommand,StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode06PhysicalReview.Command,
                StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode06PhysicalReview.CampaignCommand,StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode06PhysicalReview.InventoryCommand,
                StringComparer.OrdinalIgnoreCase))
            return ObdJ1979Mode06PhysicalReview.Run(args);
        if (args.Contains(ObdJ1979Mode09PhysicalDataReview.CampaignCommand,StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode09PhysicalDataReview.ExtractCommand,StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode09PhysicalDataReview.Command,
                StringComparer.OrdinalIgnoreCase))
            return ObdJ1979Mode09PhysicalDataReview.Run(args);

        // Independently verify an existing Mode 09 report entirely offline.
        if (args.Contains(ObdJ1979Mode09EvidenceReview.Command,
                StringComparer.OrdinalIgnoreCase))
            return ObdJ1979Mode09EvidenceReview.Run(args);

        // Mode 01/02 PID availability reports are replayed offline before any
        // diagnostic hardware can be enumerated or contacted.
        if(args.Contains(ObdJ1979PidEvidenceReview.Command,
                StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979PidEvidenceReview.Mode08Command,StringComparer.OrdinalIgnoreCase))
            return ObdJ1979PidEvidenceReview.Run(args);

        // Complete Mode 09 data records are inspected offline before hardware routing.
        if (args.Contains(ObdJ1979Mode09DataCli.Command,
                StringComparer.OrdinalIgnoreCase))
            return ObdJ1979Mode09DataCli.Run(args);

        // Mode 09 bitmap inspection is offline and always wins over any driver path.
        if (args.Contains(ObdJ1979Mode09AvailabilityCli.Command,
                StringComparer.OrdinalIgnoreCase))
            return ObdJ1979Mode09AvailabilityCli.Run(args);

        // Mode 06 bitmap decoding is entirely offline. A mixed driver or TX command
        // is rejected by the strict parser before J2534 provider discovery.
        if(args.Contains(ObdJ1979Mode06AvailabilityCli.Command,StringComparer.OrdinalIgnoreCase)||
            args.Contains(ObdJ1979Mode06AvailabilityCli.TestsCommand,StringComparer.OrdinalIgnoreCase))
            return ObdJ1979Mode06AvailabilityCli.Run(args);

        // Offline catalogue processing rejects mixed flags before any driver I/O.
        if (args.Contains(ObdJ1979CatalogueCli.Command, StringComparer.OrdinalIgnoreCase)||
            args.Contains(ObdJ1979CatalogueCli.VerifyCommand, StringComparer.OrdinalIgnoreCase)||
            args.Contains(ObdJ1979CatalogueCli.CsvCommand, StringComparer.OrdinalIgnoreCase)||
            args.Contains(ObdJ1979CatalogueCli.VerifyCsvCommand, StringComparer.OrdinalIgnoreCase))
            return ObdJ1979CatalogueCli.Run(args);

        // Reject mixed native live options before any other driver path.
        if ((args.Contains(CamaroDiagConnectors.Windows.J1979MaintenanceUsbCli.Command,StringComparer.OrdinalIgnoreCase)||args.Contains(CamaroDiagConnectors.Windows.J1979MaintenanceUsbCli.ArchiveCommand,StringComparer.OrdinalIgnoreCase)))
            return CamaroDiagConnectors.Windows.J1979MaintenanceUsbCli.Run(args);
        if (args.Contains(CamaroDiagConnectors.Windows.J1979MaintenanceJournal.Command,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979MaintenanceJournal.PrefixCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979MaintenanceJournal.VerifyCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979MaintenanceJournal.VerifyPrefixCommand,StringComparer.OrdinalIgnoreCase))
            return CamaroDiagConnectors.Windows.J1979MaintenanceJournal.Run(args);
        if (args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.CaptureCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.InspectCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.CsvCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.RawCsvCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.VerifyRawCsvCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.ScalarCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.ScalarCsvCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.VerifyScalarCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.VerifyScalarCsvCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.CompareScalarCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.VerifyComparisonCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.PortableCompleteCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.VerifyPortableCompleteCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.PortablePrefixCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.VerifyPortablePrefixCommand,StringComparer.OrdinalIgnoreCase) ||
            args.Contains(CamaroDiagConnectors.Windows.J1979LiveNativeCli.PrefixCommand,StringComparer.OrdinalIgnoreCase))
            return CamaroDiagConnectors.Windows.J1979LiveNativeCli.Run(args);

        // Parse the complete backup invocation first; a mixed command never
        // falls through to an unrelated driver, programming or network path.
        if (args.Contains(DoIpBackupCli.BackupCommand, StringComparer.OrdinalIgnoreCase) ||
            args.Contains(DoIpBackupCli.VerifyCommand, StringComparer.OrdinalIgnoreCase))
            return await DoIpBackupCli.RunAsync(args);

        // Offline COM enumeration must win over every active diagnostic or
        // programming flag. The handler rejects mixed invocations, rather
        // than allowing any protocol handler to open a driver accidentally.
        if (args.Contains(ConnectorDiscoveryCli.ListCommand, StringComparer.OrdinalIgnoreCase))
            return ConnectorDiscoveryCli.ListPorts(args);

        // Explicit public CD/1 prototype discovery rejects any extra flags.
        if (args.Contains(ConnectorDiscoveryCli.Command, StringComparer.OrdinalIgnoreCase))
            return ConnectorDiscoveryCli.Run(args);

        // Explicit bidirectional ISO/SAE exchanges. No default startup
        // programming and no network-listener fallback on malformed CLI.
        if (args.Length > 0 && args[0] is CamaroDiagConnectors.Windows.J1979FreezeNativeCli.CaptureCommand or CamaroDiagConnectors.Windows.J1979FreezeNativeCli.InspectCommand or CamaroDiagConnectors.Windows.J1979FreezeNativeCli.PrefixCommand or CamaroDiagConnectors.Windows.J1979FreezeNativeCli.VerifyPrefixCommand)
            return CamaroDiagConnectors.Windows.J1979FreezeNativeCli.Run(args);
        if (args.Contains(ObdJ1979LegacyFreezeCli.Command, StringComparer.OrdinalIgnoreCase))
            return ObdJ1979LegacyFreezeCli.Run(args);
        if (args.Contains(ObdJ1979FreezeCli.Command, StringComparer.OrdinalIgnoreCase))
            return ObdJ1979FreezeCli.Run(args);
        if (args.Contains(ObdJ1979LiveCli.Command, StringComparer.OrdinalIgnoreCase) ||
            args.Contains(ObdJ1979LiveCli.LegacyCommand, StringComparer.OrdinalIgnoreCase))
            return ObdJ1979LiveCli.Run(args);
        if (args.Contains(ObdJ1979CanNetworkCli.Command, StringComparer.OrdinalIgnoreCase))
            return await ObdJ1979CanNetworkCli.RunAsync(args);
        if (args.Contains(ObdJ1979LegacyMutationCli.Command, StringComparer.OrdinalIgnoreCase))
            return ObdJ1979LegacyMutationCli.Run(args);
        if (args.Contains(StandardProtocolCli.J1939FdCmdtCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1939FdAsync(args);
        if (args.Contains(StandardProtocolCli.J1939FdBamCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1939FdAsync(args);
        if (args.Contains(StandardProtocolCli.J1939FdCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1939FdAsync(args);
        if (args.Contains(StandardProtocolCli.J1939Command,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1939Async(args);
        if (args.Contains(StandardProtocolCli.RawIsoTpCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunIsoTpAsync(args);
        // Entirely offline: never discover or open a J2534 adapter.
        if (args.Contains(IsoTpClassicCaptureAudit.Command,
            StringComparer.OrdinalIgnoreCase) ||
            args.Contains(IsoTpClassicCaptureAudit.CommandFd,
                StringComparer.OrdinalIgnoreCase))
            return IsoTpClassicCaptureAudit.Run(args);
        if (args.Contains(StandardProtocolCli.ObdProtocolAutoDetectCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunObdProtocolAutoDetectAsync(args);
        if (args.Contains(StandardProtocolCli.J1979FunctionalDiscoveryCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1979FunctionalDiscoveryAsync(args);
        if (args.Contains(ObdJ1979Mode06Physical.Command,
                StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode06Physical.CampaignCommand,StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode06Physical.DiscoverCommand,
                StringComparer.OrdinalIgnoreCase))
            return await ObdJ1979Mode06Physical.RunAsync(args);
        if (args.Contains(ObdJ1979Mode09PhysicalData.CampaignCommand,StringComparer.OrdinalIgnoreCase)||args.Contains(ObdJ1979Mode09PhysicalData.Command,
                StringComparer.OrdinalIgnoreCase))
            return await ObdJ1979Mode09PhysicalData.RunAsync(args);
        if (args.Contains(StandardProtocolCli.J1979Mode09DiscoveryCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1979Mode09DiscoveryAsync(args);
        if (args.Contains(StandardProtocolCli.J1979PidDiscoveryCommand,
            StringComparer.OrdinalIgnoreCase)||args.Contains(StandardProtocolCli.J1979Mode08DiscoveryCommand,StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunJ1979PidDiscoveryAsync(args);
        if (args.Contains(StandardProtocolCli.ObdCanDiscoverCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunObdCanDiscoveryAsync(args);
        if (args.Contains(StandardProtocolCli.DoIpStatusCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunDoIpStatusAsync(args);
        if (args.Contains(StandardProtocolCli.DoIpDiscoverCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunDoIpDiscoveryAsync(args);
        if (args.Contains(StandardProtocolCli.DoIpCommand,
            StringComparer.OrdinalIgnoreCase))
            return await StandardProtocolCli.RunDoIpAsync(args);
        if (args.Contains(StandardProtocolCli.PassThruCommand,
            StringComparer.OrdinalIgnoreCase))
            return StandardProtocolCli.RunJ2534(args);

        // Offline verification must never load a vendor DLL, contact an ECU,
        // start the network bridge or launch the updater.
        if (args.Contains(NativeScopedBackupImportCli.Command, StringComparer.OrdinalIgnoreCase))
            return NativeScopedBackupImportCli.Run(args);

        // Explicit local programming path; malformed invocations cannot fall
        // through to a network listener, updater or another CLI operation.
        if (args.Contains(NativeE39QualifiedBenchCli.Command, StringComparer.OrdinalIgnoreCase))
            return await NativeE39QualifiedBenchCli.RunAsync(args);

        // Dedicated synthetic export for cross-platform CI, no driver or network access.
        if (args.Length>0 && args[0]=="--self-test-j1979-network-export"){
            if(args.Length!=2)return 2;
            return ObdJ1979CanNetworkSelfTests.WriteReplayFixtures(args[1]);
        }
        // Offline, no-driver validation for Windows CI. Never starts a bridge listener.
        if (args.Contains("--self-test", StringComparer.OrdinalIgnoreCase))
            return BridgeSelfTests.Run();

        if (args.Contains(ConnectorCheckpoint.Command, StringComparer.OrdinalIgnoreCase))
            return ConnectorCheckpoint.Run(args);

        // Offline recovery inspection must never load a J2534 driver or
        // trigger the updater. Invalid or incomplete evidence is not success.
        if (args.Contains("--inspect-write-journal", StringComparer.OrdinalIgnoreCase))
            return InspectWriteJournal(args);

        // Driver verification is explicitly requested by the operator. Do not
        // contact an ECU, start the network bridge or run the updater here.
        if (args.Contains("--probe-drivers", StringComparer.OrdinalIgnoreCase))
            return J2534DriverProbe.RunAll();

        // Read-only local hardware test. Requires an explicit J2534 adapter,
        // CAN addressing and transport profile. No TCP bridge or updater.
        if (args.Contains(NativeFlexFuelVatProbe.Command, StringComparer.OrdinalIgnoreCase))
            return NativeFlexFuelVatProbe.Run(args);

        if (args.Contains(NativeGmlanBenchProbe.Command, StringComparer.OrdinalIgnoreCase))
            return NativeGmlanBenchProbe.Run(args);

        // Local, read-only physical comparison before any programming qualification.
        if (args.Contains(NativeE39BackupQualification.Command, StringComparer.OrdinalIgnoreCase))
            return await NativeE39BackupQualification.RunAsync(args);

        if (args.Contains(NativeE39WritePreviewCli.Command, StringComparer.OrdinalIgnoreCase))
            return NativeE39WritePreviewCli.Run(args);

        // Offline image check: native, no ECU, no vendor driver or network.
        if (args.Contains("--inspect-e39-image", StringComparer.OrdinalIgnoreCase))
            return InspectE39Image(args);

        // Explicit offline calibration checksum repair. No J2534 adapter,
        // network listener or external programming software is involved.
        if (args.Contains(NativeE39FlexFuelImage.Command, StringComparer.OrdinalIgnoreCase))
            return NativeE39FlexFuelImage.Run(args);
        if (args.Contains(NativeE39CalibrationRepairCli.Command,
                StringComparer.OrdinalIgnoreCase))
            return NativeE39CalibrationRepairCli.Run(args);


        // Never silently reinterpret a mistyped CLI argument as "start the
        // bridge on the default port". Parse before any updater, DLL lookup,
        // vehicle connection or network listener.
        if (!BridgeLaunchArguments.TryParse(args, out var launch, out var argumentError))
        {
            Console.Error.WriteLine(argumentError);
            Console.Error.WriteLine("Run --help alone for valid command examples.");
            return 6;
        }
        var port = launch!.Port;
        var allowObdClear = launch.AllowObdClear;
        J2534MemoryReadScope? memoryReadScope = null;
        if (launch.MemoryReadProfile is { } profilePath)
        {
            try { memoryReadScope = J2534MemoryReadScope.Load(profilePath); }
            catch (Exception ex)
            {
                Console.Error.WriteLine("Invalid ECU memory read profile: " + ex.Message);
                return 6;
            }
        }
        if (await BridgeUpdateManager.CheckAndOfferUpdateAsync()) return 0;
        var adapters = J2534Registry.Discover();
        if (adapters.Count == 0)
        {
            Console.Error.WriteLine("No installed J2534 driver was found.");
            Console.Error.WriteLine(@"Install the VXDIAG Windows driver/VX Manager, then check HKLM\SOFTWARE\PassThruSupport.04.04 or .05.00.");
            return 3;
        }

        Console.WriteLine("Installed J2534 adapters:");
        for (var i = 0; i < adapters.Count; i++)
            Console.WriteLine($"  [{i}] {adapters[i].DisplayName}");

        var selectedIndex = 0;
        if (adapters.Count > 1)
        {
            Console.Write($"Select adapter [0-{adapters.Count - 1}] (default 0): ");
            var input = Console.ReadLine();
            if (!string.IsNullOrWhiteSpace(input) &&
                (!int.TryParse(input, out selectedIndex) || selectedIndex < 0 || selectedIndex >= adapters.Count))
            {
                Console.Error.WriteLine("Invalid adapter selection.");
                return 4;
            }
        }

        // New TLS identity and token on each launch: no unencrypted fallback,
        // no private key persistence, and no reuse of a previously leaked code.
        using var tlsIdentity = BridgeTlsIdentity.Create();
        var tokenBytes = RandomNumberGenerator.GetBytes(32);
        var token = Convert.ToBase64String(tokenBytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        Console.WriteLine();
        Console.WriteLine($"Selected: {adapters[selectedIndex].Name}");
        Console.WriteLine($"Secure pairing code (paste in Android token field): {token}.{tlsIdentity.Fingerprint}");
        Console.WriteLine("TLS: required (minimum version 1.2); certificate SHA-256 pinned in pairing code.");
        Console.WriteLine("A new pairing code is required every time the bridge restarts.");
        Console.WriteLine($"Port: {port}");
        Console.WriteLine("Available: physical standard OBD data/diagnostic reads, Mode 09 identity, UDS reads and TesterPresent.");
        if (allowObdClear) Console.WriteLine("Explicit emissions DTC reset enabled; engine off and stationary required. Readiness data will be reset.");
        Console.WriteLine("Standard background diagnostics remain read-only. Explicit paired raw UDS exchanges can send ECU services; actual ECU protocol restrictions apply.");
        if (memoryReadScope != null)
            Console.WriteLine("Memory read profile enabled: every 0x23 read is restricted to the configured " +
                "range and requires an exact live ECU VIN match. No write privileges are granted.");
        Console.WriteLine();

        try
        {
            await new BridgeServer(
                adapters[selectedIndex], token, port, tlsIdentity, memoryReadScope,
                allowStandardObdClear: allowObdClear).RunAsync();
            return 0;
        }
        catch (SocketException ex)
        {
            Console.Error.WriteLine($"Could not listen on TCP port {port}: {ex.Message}");
            return 5;
        }
    }

    private static int InspectWriteJournal(string[] args)
    {
        if (args.Length is < 2 or > 3 ||
            !args[0].Equals("--inspect-write-journal", StringComparison.OrdinalIgnoreCase) ||
            string.IsNullOrWhiteSpace(args[1]) ||
            (args.Length == 3 && string.IsNullOrWhiteSpace(args[2])))
        {
            Console.Error.WriteLine("Usage: --inspect-write-journal <journal.jsonl> [original-3MiB.bin]");
            return 6;
        }

        try
        {
            var report = NativeE39FileWriteJournal.InspectDetailed(args[1]);
            Console.WriteLine("ECU journal: " + report.State);
            if (report.SequenceValid)
            {
                Console.WriteLine($"Prepared sectors: {report.PreparedSectors}; written and verified: {report.WrittenSectors}; final reread: {report.FinalReadbackSectors}");
                Console.WriteLine("Last phase: " + (report.LastPhase ?? "none"));
            }
            else Console.WriteLine("Journal sequence is incomplete, invalid, or contains an explicit recovery marker.");
            if (report.PossiblyIncompleteAddress is uint address)
                Console.WriteLine($"Potentially incomplete sector: 0x{address:X8}");
            var target = NativeE39SavedBlockAssessment.InspectTargetMetadata(args[1]);
            Console.WriteLine("Target recovery metadata: " +
                (target.Verified ? $"VIN {target.Vin}; ECU {target.Family}; OSID {target.OsId}" :
                    "UNVERIFIED (" + target.Problem + ")"));
            Console.WriteLine("Metadata is an offline target hint, not current live ECU identity.");
            var backups = NativeE39SavedBlockAssessment.Inspect(args[1]);
            Console.WriteLine($"Verified original ECU backup sectors: {backups.Blocks.Count}/{backups.ExpectedSectors}");
            Console.WriteLine("Physical sector backups: " +
                (backups.Verified ? "integrity verified" : "UNVERIFIED"));
            var geometryConsistent = backups.Verified &&
                EcuPostFlashAssessment.MatchesSiliconEraseGeometry(backups.Blocks);
            if (backups.Verified)
            {
                Console.WriteLine("Known MPC5566 silicon erase boundaries: " +
                    (geometryConsistent
                        ? "consistent (not ECU board qualification)" : "mismatch / not qualified"));
                foreach (var block in backups.Blocks)
                    Console.WriteLine($"  0x{block.Address:X8}  {block.Length} bytes  SHA-256 {block.OriginalSha256}");
            }
            else Console.Error.WriteLine("Physical backup error: " + backups.Problem);
            var referenceVerified = true;
            if (args.Length == 3)
            {
                var reference = NativeE39RecoveryImageAssessment.Inspect(args[1], args[2]);
                referenceVerified = reference.Verified;
                Console.WriteLine("Original full BIN vs live physical sector captures: " +
                    (referenceVerified ? $"MATCH ({reference.VerifiedSectors} sectors)" :
                        "UNVERIFIED (" + reference.Problem + ")"));
                if (reference.FailedSectorAddress is uint mismatchedAddress)
                    Console.Error.WriteLine($"Unverified original sector: 0x{mismatchedAddress:X8}");
            }
            Console.WriteLine("Offline evidence only; no ECU contact, reset, programming or automatic restoration.");
            if (!report.RequiresAssessment && backups.Verified && target.Verified &&
                geometryConsistent && referenceVerified) return 0;
            if (!target.Verified)
                Console.Error.WriteLine("Original ECU identity metadata unavailable; verify VIN/OSID independently.");
            if (!backups.Verified)
                Console.Error.WriteLine("Physical originals incomplete or changed; do NOT attempt restoration.");
            if (backups.Verified && !geometryConsistent)
                Console.Error.WriteLine("Saved sectors do not match known silicon erase geometry; no restoration qualified.");
            if (!referenceVerified)
                Console.Error.WriteLine("Selected BIN differs from the recovery evidence; do NOT use it for ECU restoration.");
            Console.Error.WriteLine(report.RequiresAssessment
                ? "The ECU write journal does not prove a completed transaction; preserve its recovery evidence."
                : "The ECU write journal is complete, but offline recovery evidence is incomplete or inconsistent.");
            return 8;
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException or ArgumentException
            or NotSupportedException)
        {
            Console.Error.WriteLine("Unable to inspect ECU journal: " + error.Message);
            return 6;
        }
    }

    private static int InspectE39Image(string[] args)
    {
        if (args.Length != 2 || !args[0].Equals("--inspect-e39-image", StringComparison.OrdinalIgnoreCase))
        {
            Console.Error.WriteLine("Usage: CamaroDiag.J2534Bridge.exe --inspect-e39-image <original-3MiB.bin>");
            return 10;
        }

        try
        {
            var path = Path.GetFullPath(args[1]);
            var bytes = new FileInfo(path);
            if (bytes.Length != NativeE39ImageInspector.ImageBytes)
            {
                Console.Error.WriteLine("Expected exact E39/E39A raw image length: 0x300000 bytes.");
                return 10;
            }
            var report = NativeE39ImageInspector.Inspect(File.ReadAllBytes(path));
            Console.WriteLine($"E39/E39A image status: {report.Status}");
            if (report.OsIdentifier.HasValue)
                Console.WriteLine($"OS ID: {report.OsIdentifier.Value}");
            foreach (var segment in report.Segments)
                Console.WriteLine($"  {segment.Name,-12} 0x{segment.Start:X6}..0x{segment.EndInclusive:X6}");
            foreach (var check in report.Checks)
                Console.WriteLine($"  {check.Name,-12} {check.Kind}: stored=0x{check.Stored:X4}, computed=0x{check.Computed:X4} " +
                    (check.Matches ? "OK" : "MISMATCH"));
            if (report.Reason is not null)
                Console.Error.WriteLine("Invalid image: " + report.Reason);
            if (report.Status == NativeE39ImageInspector.Verdict.CvnMismatch)
                Console.Error.WriteLine("CVN mismatch: inspect the file's provenance before any programming.");
            return report.Status switch
            {
                NativeE39ImageInspector.Verdict.Valid => 0,
                NativeE39ImageInspector.Verdict.CvnMismatch => 9,
                _ => 10
            };
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException or ArgumentException)
        {
            Console.Error.WriteLine("Could not inspect image: " + error.Message);
            return 10;
        }
    }

}
