namespace CamaroDiag.J2534Bridge;

/// <summary>Software-only Mode 09 CAN availability exchange; no adapter/ECU used.</summary>
internal static class ObdJ1979VehicleInfoDiscoverySelfTests
{
    private sealed class FakeLink : IsoTpCanFdSession.ICanLink
    {
        internal readonly Queue<IsoTpCanFdSession.CanFrame> Responses = new();
        internal readonly List<byte[]> Requests = new();
        internal Action? AfterReceive;

        public Task SendAsync(IsoTpCanFdSession.CanFrame frame, CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if (frame.Id != 0x7E0 || frame.IsFd || frame.Data.Length != 8)
                throw new InvalidOperationException("Unexpected physical ECU or CAN frame.");
            var length = frame.Data[0];
            if (length is < 1 or > 7)
                throw new InvalidOperationException("Expected one ISO-TP single frame.");
            Requests.Add(frame.Data.AsSpan(1, length).ToArray());
            return Task.CompletedTask;
        }

        public Task<IsoTpCanFdSession.CanFrame> ReceiveAsync(
            TimeSpan timeout, CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if (Responses.Count == 0)
                throw new TimeoutException("Mock ECU silent.");
            var frame = Responses.Dequeue();
            AfterReceive?.Invoke();
            return Task.FromResult(frame);
        }

        public Task WaitMinimumSeparationAsync(
            TimeSpan minimum, CancellationToken token) => Task.CompletedTask;

        internal void Add(params byte[] payload)
        {
            var frame = new byte[8];
            frame[0] = checked((byte)payload.Length);
            payload.CopyTo(frame, 1);
            Responses.Enqueue(new(0x7E8, false, frame));
        }
    }

    internal static int Run()
    {
        var checks = 0;
        void Check(bool condition, string title)
        {
            checks++;
            if (!condition) throw new InvalidOperationException("J1979 Mode09 discovery: " + title);
        }
        void Reject<T>(Action action, string title) where T : Exception
        {
            var rejected = false;
            try { action(); } catch (T) { rejected = true; }
            Check(rejected, title);
        }
        static ObdJ1979VehicleInfoDiscovery.Discovery Discover(
            FakeLink fake, CancellationToken token = default) =>
            ObdJ1979VehicleInfoDiscovery.DiscoverAsync(fake,
                new(0x7E0, 0x7E8, 8, false),
                TimeSpan.FromSeconds(2), token).GetAwaiter().GetResult();

        var resource = new System.Resources.ResourceManager(
            "CamaroDiag.J2534Bridge.BridgeJ1979Recipe",
            typeof(ObdJ1979VehicleInfoDiscoverySelfTests).Assembly);
        foreach (var key in new[] {"Mode09Run", "Mode09ChooseFile",
            "Mode09Saved", "Mode09Limits", "Mode09Review",
            "Mode09ReviewSaved", "Mode09ReviewFailed"})
        {
            Check(!string.IsNullOrWhiteSpace(resource.GetString(key,
                System.Globalization.CultureInfo.GetCultureInfo("fr-FR"))) &&
                !string.IsNullOrWhiteSpace(resource.GetString(key,
                System.Globalization.CultureInfo.GetCultureInfo("en-US"))),
                "Mode 09 graphical workflow has complete FR/EN resources.");
        }
        foreach (var (tx, rx, expected) in new (uint Tx, uint Rx, bool Expected)[] {
            (0x7E0, 0x7E8, true), (0x7E7, 0x7EF, true),
            (0x18DA10F1, 0x18DAF110, true),
            (0x18DAEFF1, 0x18DAF1EF, true),
            (0x7DF, 0x7E8, false), (0x7E0, 0x7E9, false),
            (0x18DA10F1, 0x18DAF111, false),
            (0x18DAF1F1, 0x18DAF1F1, false),
            (0x18DAF0F1, 0x18DAF1F0, false),
            (0x1FFFFFFF, 0x18DAF110, false),
            (0x7E0, 0x18DAF110, false)
        })
            Check(ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(tx, rx) == expected,
                "Only canonical 11/29-bit physical Mode 09 CAN pairs are accepted.");
        var cliArguments = new[] {
            StandardProtocolCli.J1979Mode09DiscoveryCommand,
            "--adapter-index", "0", "--tx-id", "7E0", "--rx-id", "7E8",
            "--baud", "500000", "--timeout-ms", "2000"
        };
        var parsed = StandardProtocolCli.ParseJ1979Mode09Discovery(cliArguments);
        Check(parsed.Link.Settings.TxId == 0x7E0 && parsed.Link.Settings.RxId == 0x7E8 &&
            parsed.Link.Mode == 1 && parsed.Link.FreezeFrame == 0 && parsed.OutputJson is null,
            "Mode 09 CLI reuses validated physical J2534 CAN settings.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] {"--j1979-mode", "2"}).ToArray()),
            "Mode 09 CLI rejects a Mode 02 selector.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] {"--j1979-mode", "1"}).ToArray()),
            "Mode 09 CLI rejects even a default Mode 01 selector.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] {"--freeze-frame", "0"}).ToArray()),
            "Mode 09 CLI rejects an irrelevant freeze-frame selector.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] {"--payload", "04"}).ToArray()),
            "Mode 09 discovery cannot carry an arbitrary mutating payload.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Select(x => x == "7E8" ? "7E9" : x).ToArray()),
            "Mode 09 must reject unrelated physical CAN response IDs before opening any driver.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] { "--extended", "true" }).ToArray()),
            "11-bit CAN identifiers cannot be presented as 29-bit J2534 mode.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Select(x => x == "500000" ? "125000" : x).ToArray()),
            "SAE J1979 Mode 09 rejects unsupported physical CAN bitrates.");
        var extendedArgs = new[] {
            StandardProtocolCli.J1979Mode09DiscoveryCommand,
            "--adapter-index", "0", "--tx-id", "18DA10F1",
            "--rx-id", "18DAF110", "--baud", "250000",
            "--timeout-ms", "5000", "--extended", "true"
        };
        var parsedExtended = StandardProtocolCli.ParseJ1979Mode09Discovery(extendedArgs);
        Check(parsedExtended.Link.Extended &&
            parsedExtended.Link.Settings.RxId == 0x18DAF110,
            "A correlated 29-bit physical Mode 09 ECU pair is accepted.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                extendedArgs.Select(x => x == "18DAF110" ? "18DAF111" : x).ToArray()),
            "Mismatched 29-bit ECU addressing must fail before transport.");
        var jsonOptions = StandardProtocolCli.ParseJ1979Mode09Discovery(
            cliArguments.Concat(new[] {"--output-json", "evidence.json"}).ToArray());
        Check(jsonOptions.OutputJson == "evidence.json",
            "Mode 09 CLI accepts an explicit new JSON evidence destination.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] {"--output-json", "one.json",
                    "--output-json", "two.json"}).ToArray()),
            "Duplicate evidence destinations are rejected before any driver is opened.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979Mode09Discovery(
                cliArguments.Concat(new[] {"--unknown-option", "true"}).ToArray()),
            "Unknown CLI options are rejected before opening J2534.");
        var link = new FakeLink();
        link.Add(0x49, 0x00, 0x80, 0, 0, 1);
        link.Add(0x49, 0x20, 0x80, 0, 0, 0);
        var found = Discover(link);
        Check(found.Pages.Count == 2 &&
            found.SupportedInfoTypes.SequenceEqual(new byte[] {1, 0x20, 0x21}),
            "Mode 09 follows exactly the announced page.");
        Check(found.Exchanges.Count == 2 &&
            found.Exchanges[0] is { PageBase: 0, RequestHex: "0900",
                ResponseHex: "490080000001" } &&
            found.Exchanges[1] is { PageBase: 0x20, RequestHex: "0920",
                ResponseHex: "492080000000" },
            "Exact per-page application TX/RX evidence survives discovery.");
        Reject<NotSupportedException>(() =>
            ((IList<ObdJ1979VehicleInfoDiscovery.Exchange>)found.Exchanges).Clear(),
            "Mode 09 exchange evidence cannot be removed by the caller.");
        Check(link.Requests.Count == 2 &&
            link.Requests[0].SequenceEqual(new byte[] {9, 0}) &&
            link.Requests[1].SequenceEqual(new byte[] {9, 0x20}),
            "Next Mode 09 page is sent to the same physical ECU.");
        Reject<NotSupportedException>(() =>
            ((IList<byte>)found.SupportedInfoTypes).Clear(),
            "Mode 09 discovery is a fixed observation.");

        var canonicalLink = new FakeLink();
        canonicalLink.Add(0x49, 0, 0xA0, 0, 0, 0);
        var canonicalFound = Discover(canonicalLink);
        var canonicalEvidence = ObdJ1979VehicleInfoDiscoveryReport.Encode(
            canonicalFound,new(0x7E0,0x7E8,8,false),500000,"SIMULATED_VCI");
        var lowerResponse = System.Text.Encoding.UTF8.GetString(canonicalEvidence)
            .Replace("4900A0000000", "4900a0000000", StringComparison.Ordinal);
        Reject<InvalidDataException>(() =>
            ObdJ1979Mode09EvidenceReview.Review(
                System.Text.Encoding.UTF8.GetBytes(lowerResponse)),
            "Replayer rejects noncanonical response case to match Linux/Android.");
        var forgedLowercase = canonicalFound with {
            Exchanges = Array.AsReadOnly(new[] {
                new ObdJ1979VehicleInfoDiscovery.Exchange(0,"0900","4900a0000000")
            })
        };
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfoDiscoveryReport.Encode(forgedLowercase,
                new(0x7E0,0x7E8,8,false),500000,"SIMULATED_VCI"),
            "Publisher cannot emit noncanonical raw hex accepted by only one host.");

        var evidence = ObdJ1979VehicleInfoDiscoveryReport.Encode(found,
            new(0x7E0, 0x7E8, 8, false), 500000, "SIMULATED_VCI");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfoDiscoveryReport.Encode(found,
                new(0x7E0, 0x7E9, 8, false), 500000, "SIMULATED_VCI"),
            "Export rejects noncorrelated physical ECU addresses.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfoDiscoveryReport.Encode(found,
                new(0x7E0, 0x7E8, 8, true), 500000, "SIMULATED_VCI"),
            "CAN-FD cannot be mislabeled as classic SAE J1979 evidence.");
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfoDiscoveryReport.Encode(found,
                new(0x7E0, 0x7E8, 8, false), 125000, "SIMULATED_VCI"),
            "Unsupported bitrate cannot be mislabeled as ISO 15765-4.");
        var incorrectLink = new FakeLink();
        Reject<ArgumentException>(() =>
            ObdJ1979VehicleInfoDiscovery.DiscoverAsync(incorrectLink,
                new(0x7E0, 0x7E8, 8, true), TimeSpan.FromSeconds(1),
                CancellationToken.None).GetAwaiter().GetResult(),
            "Mode 09 rejects CAN-FD without emitting an ECU request.");
        Check(incorrectLink.Requests.Count == 0,
            "Invalid CAN transport cannot transmit.");
        using (var json = System.Text.Json.JsonDocument.Parse(evidence))
        {
            var root = json.RootElement;
            Check(root.GetProperty("schema").GetString() ==
                ObdJ1979VehicleInfoDiscoveryReport.Schema &&
                root.GetProperty("ecu_rx_can_id").GetUInt32() == 0x7E8 &&
                root.GetProperty("exchanges").GetArrayLength() == 2 &&
                root.GetProperty("exchanges")[1].GetProperty("request_hex").GetString() == "0920" &&
                !root.GetProperty("physical_vehicle_verified").GetBoolean() &&
                !root.GetProperty("ecu_identity_verified").GetBoolean() &&
                !root.GetProperty("permits_programming").GetBoolean(),
                "Portable JSON identifies exact physical target and never claims ECU qualification.");
        }
        var folder = Directory.CreateTempSubdirectory("j1979-mode09-evidence-");
        try
        {
            var output = Path.Combine(folder.FullName, "mode09.json");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(output, evidence);
            Check(File.ReadAllBytes(output).AsSpan(0, evidence.Length).SequenceEqual(evidence),
                "Mode 09 report persists exact previously validated bytes.");
            Reject<IOException>(() =>
                ObdJ1979VehicleInfoDiscoveryReport.WriteNew(output, evidence),
                "Evidence file cannot be overwritten or silently replaced.");
        }
        finally
        {
            folder.Delete(recursive: true);
        }
        var elmEvidence = System.Text.Encoding.UTF8.GetString(evidence)
            .Replace("J2534_PHYSICAL_CAN_LINK", "ELM327_PHYSICAL_CAN_LINK",
                StringComparison.Ordinal);
        var elmReview = ObdJ1979Mode09EvidenceReview.Review(
            System.Text.Encoding.UTF8.GetBytes(elmEvidence));
        Check(elmReview.Length > 100 &&
            System.Text.Json.JsonDocument.Parse(elmReview).RootElement
                .GetProperty("result").GetString() == "CONSISTENT_OFFLINE",
            "Windows verifies portable Android ECU-local ELM327 Mode 09 evidence.");
        var scopedElm = elmEvidence.Replace("SIMULATED_VCI", "ELM327:profile=6", StringComparison.Ordinal);
        Check(ObdJ1979Mode09EvidenceReview.Review(System.Text.Encoding.UTF8.GetBytes(scopedElm)).Length > 100,
            "Fixed ELM profile is consistent with 11-bit 500 kbit/s CAN.");
        foreach (var profile in new[] { "7", "8", "06", "10" })
            Reject<InvalidDataException>(() => ObdJ1979Mode09EvidenceReview.Review(
                System.Text.Encoding.UTF8.GetBytes(scopedElm.Replace("profile=6", "profile=" + profile,
                    StringComparison.Ordinal))), "Inconsistent ELM profile rejected.");
        var socketEvidence = System.Text.Encoding.UTF8.GetString(evidence)
            .Replace("J2534_PHYSICAL_CAN_LINK", "SOCKETCAN_PHYSICAL_LINK", StringComparison.Ordinal);
        Reject<InvalidDataException>(() => ObdJ1979Mode09EvidenceReview.Review(
            System.Text.Encoding.UTF8.GetBytes(socketEvidence)), "SocketCAN interface label required.");
        Check(ObdJ1979Mode09EvidenceReview.Review(System.Text.Encoding.UTF8.GetBytes(
            socketEvidence.Replace("SIMULATED_VCI", "SocketCAN:can0", StringComparison.Ordinal))).Length > 100,
            "Linux SocketCAN evidence remains interoperable.");
        Reject<InvalidDataException>(() => ObdJ1979Mode09EvidenceReview.Review(
            System.Text.Encoding.UTF8.GetBytes(elmEvidence.Replace("\"page_base\":0",
                "\"extra\":0,\"page_base\":0", StringComparison.Ordinal))), "Unknown exchange property rejected.");
        var reviewed = ObdJ1979Mode09EvidenceReview.Review(evidence);
        using (var document = System.Text.Json.JsonDocument.Parse(reviewed))
        {
            var proof = document.RootElement;
            Check(proof.GetProperty("result").GetString() == "CONSISTENT_OFFLINE" &&
                proof.GetProperty("page_count").GetInt32() == 2 &&
                proof.GetProperty("info_type_count").GetInt32() == 3 &&
                proof.GetProperty("source_sha256").GetString() ==
                    Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(evidence)) &&
                !proof.GetProperty("authenticity_verified").GetBoolean() &&
                !proof.GetProperty("physical_vehicle_verified").GetBoolean(),
                "Offline review binds the original bytes without claiming ECU authenticity.");
        }
        var reviewFolder = Directory.CreateTempSubdirectory("j1979-mode09-review-");
        try
        {
            var input = Path.Combine(reviewFolder.FullName, "observed.json");
            var output = Path.Combine(reviewFolder.FullName, "review.json");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(input, evidence);
            Check(ObdJ1979Mode09EvidenceReview.Run(
                [ObdJ1979Mode09EvidenceReview.Command, input, output]) == 0 &&
                File.Exists(output), "Offline CLI replays saved evidence without a J2534 adapter.");
            Check(ObdJ1979Mode09EvidenceReview.Run(
                [ObdJ1979Mode09EvidenceReview.Command, input, output]) == 2,
                "Existing offline replay cannot be overwritten.");
            var unmatchedPair = System.Text.Encoding.UTF8.GetString(evidence)
                .Replace("\"ecu_rx_can_id\":2024", "\"ecu_rx_can_id\":2025",
                    StringComparison.Ordinal);
            Reject<InvalidDataException>(() =>
                ObdJ1979Mode09EvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(unmatchedPair)),
                "Offline review rejects an ECU response ID unrelated to the requested ECU.");
            var corrupted = System.Text.Encoding.UTF8.GetString(evidence)
                .Replace("490080000001", "490040000001", StringComparison.Ordinal);
            Reject<InvalidDataException>(() =>
                ObdJ1979Mode09EvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(corrupted)),
                "Tampering with raw response but not advertised InfoTypes is rejected.");
            var fabricated = System.Text.Encoding.UTF8.GetString(evidence)
                .Replace("\"physical_vehicle_verified\":false",
                    "\"physical_vehicle_verified\":true", StringComparison.Ordinal);
            Reject<InvalidDataException>(() =>
                ObdJ1979Mode09EvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(fabricated)),
                "Unqualified source cannot claim a real-vehicle test.");
            var missing = System.Text.Encoding.UTF8.GetString(evidence)
                .Replace("\"response_hex\":", "\"not_the_response_hex\":",
                    StringComparison.Ordinal);
            Reject<InvalidDataException>(() =>
                ObdJ1979Mode09EvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(missing)),
                "Missing physical TX/RX evidence is not accepted as success.");
            var duplicate = System.Text.Encoding.UTF8.GetString(evidence)
                .Replace("\"protocol\":\"SAE-J1979\",",
                    "\"protocol\":\"SAE-J1979\",\"protocol\":\"SAE-J1979\",",
                    StringComparison.Ordinal);
            Reject<InvalidDataException>(() =>
                ObdJ1979Mode09EvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(duplicate)),
                "Ambiguous duplicate source fields are rejected.");
            var extraProperty = System.Text.Encoding.UTF8.GetString(evidence)
                .Replace("\"result\":\"OBSERVED_SUPPORT_PAGES\",",
                    "\"result\":\"OBSERVED_SUPPORT_PAGES\",\"unexpected\":\"x\",",
                    StringComparison.Ordinal);
            Reject<InvalidDataException>(() =>
                ObdJ1979Mode09EvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(extraProperty)),
                "Unexpected fields cannot silently influence a strict cross-host schema.");
            var mixedOutput = Path.Combine(reviewFolder.FullName, "mixed.json");
            Check(ObdJ1979Mode09EvidenceReview.Run(
                [ObdJ1979Mode09EvidenceReview.Command, input, mixedOutput,
                    "--j2534-standard"]) == 2 && !File.Exists(mixedOutput),
                "A mixed verification/transmission command cannot access hardware.");
        }
        finally
        {
            reviewFolder.Delete(recursive: true);
        }
        var forged = found with {
            Exchanges = Array.AsReadOnly(new[] {
                new ObdJ1979VehicleInfoDiscovery.Exchange(0, "0900", "490080000001"),
                new ObdJ1979VehicleInfoDiscovery.Exchange(0x20, "0920", "490000000000")
            })
        };
        Reject<InvalidDataException>(() =>
            ObdJ1979VehicleInfoDiscoveryReport.Encode(forged,
                new(0x7E0, 0x7E8, 8, false), 500000, "SIMULATED_VCI"),
            "Export redecodes ECU evidence rather than trusting decoded flags.");
        var noNext = new FakeLink();
        noNext.Add(0x49, 0, 0x40, 0, 0, 0);
        Check(Discover(noNext).Pages.Count == 1 && noNext.Requests.Count == 1,
            "Unannounced follow-up page is never requested.");

        var wrongPage = new FakeLink();
        wrongPage.Add(0x49, 0, 0, 0, 0, 1);
        wrongPage.Add(0x49, 0, 0x80, 0, 0, 0);
        Reject<InvalidDataException>(() => Discover(wrongPage),
            "An ECU cannot answer a previous page as the requested next page.");

        var pending = new FakeLink();
        pending.Add(0x7F, 0x09, 0x78);
        pending.Add(0x49, 0x00, 0x80, 0, 0, 1);
        pending.Add(0x7F, 0x09, 0x78);
        pending.Add(0x49, 0x20, 0x80, 0, 0, 0);
        var settled = Discover(pending);
        Check(settled.Pages.Count == 2 &&
            settled.Exchanges[0].ResponseHex == "490080000001" &&
            settled.Exchanges[1].ResponseHex == "492080000000",
            "Mode 09 pending replies do not masquerade as available information.");
        Check(pending.Requests.Count == 2,
            "Each Mode 09 page transmits once despite repeated response-pending NRCs.");

        var tooManyPending = new FakeLink();
        for (var i = 0; i < 9; i++)
            tooManyPending.Add(0x7F, 0x09, 0x78);
        Reject<InvalidDataException>(() => Discover(tooManyPending),
            "Nine Mode 09 pending responses cannot produce a completed report.");
        Check(tooManyPending.Requests.Count == 1,
            "No retransmission after an excessive pending-response sequence.");

        var unrelatedPending = new FakeLink();
        unrelatedPending.Add(0x7F, 0x01, 0x78);
        unrelatedPending.Add(0x49, 0, 0x80, 0, 0, 0);
        Reject<InvalidDataException>(() => Discover(unrelatedPending),
            "Only the requested Mode 09 pending NRC may be consumed.");
        Check(unrelatedPending.Requests.Count == 1,
            "A Mode 01 pending NRC cannot change an active Mode 09 campaign.");

        var pendingNoFinal = new FakeLink();
        pendingNoFinal.Add(0x7F, 0x09, 0x78);
        Reject<TimeoutException>(() => Discover(pendingNoFinal),
            "Mode 09 must reject a pending reply without terminal ECU evidence.");

        using (var cancelPending = new CancellationTokenSource())
        {
            var pendingCancelled = new FakeLink();
            pendingCancelled.Add(0x7F, 0x09, 0x78);
            pendingCancelled.AfterReceive = cancelPending.Cancel;
            Reject<OperationCanceledException>(() =>
                ObdJ1979VehicleInfoDiscovery.DiscoverAsync(pendingCancelled,
                    new(0x7E0, 0x7E8, 8, false), TimeSpan.FromSeconds(2),
                    cancelPending.Token).GetAwaiter().GetResult(),
                "Mode 09 cancellation interrupts receipt of a pending ECU reply.");
            Check(pendingCancelled.Requests.Count == 1,
                "No further request may be transmitted after cancellation.");
        }

        var negative = new FakeLink();
        negative.Add(0x7F, 0x09, 0x12);
        Reject<InvalidDataException>(() => Discover(negative),
            "Negative ECU reply cannot become an empty availability bitmap.");

        var silent = new FakeLink();
        Reject<TimeoutException>(() => Discover(silent),
            "Silent ECU is reported as a timeout.");

        using var cancelOnReceive = new CancellationTokenSource();
        var interrupted = new FakeLink();
        interrupted.Add(0x49, 0, 0x80, 0, 0, 1);
        interrupted.AfterReceive = cancelOnReceive.Cancel;
        Reject<OperationCanceledException>(() => Discover(interrupted, cancelOnReceive.Token),
            "Cancellation after receiving but before recording data suppresses the result.");
        Check(interrupted.Requests.Count == 1,
            "Cancellation cannot trigger a further request.");

        using var preCancel = new CancellationTokenSource();
        preCancel.Cancel();
        var noSend = new FakeLink();
        Reject<OperationCanceledException>(() => Discover(noSend, preCancel.Token),
            "Cancellation before discovery suppresses TX.");
        Check(noSend.Requests.Count == 0, "No frame emitted after pre-cancellation.");
        return checks;
    }
}
