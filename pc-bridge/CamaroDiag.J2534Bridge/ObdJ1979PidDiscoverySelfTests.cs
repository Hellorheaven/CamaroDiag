namespace CamaroDiag.J2534Bridge;

/// <summary>Link-simulated SAE J1979 PID discovery; no J2534 DLL or real ECU.</summary>
internal static class ObdJ1979PidDiscoverySelfTests
{
    private sealed class FakeLink : IsoTpCanFdSession.ICanLink
    {
        internal readonly Queue<IsoTpCanFdSession.CanFrame> Responses = new();
        internal Action? AfterReceive;
        internal readonly List<byte[]> SentPayloads = new();
        internal readonly List<TimeSpan> ReceiveBudgets = new();

        public Task SendAsync(IsoTpCanFdSession.CanFrame frame,
            CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if (frame.Id != 0x7E0 || frame.IsFd || frame.Data.Length != 8)
                throw new InvalidOperationException("Unexpected test CAN link identity.");
            var length = frame.Data[0];
            if (length == 0 || length > 7)
                throw new InvalidOperationException("Expected one ISO-TP single frame.");
            SentPayloads.Add(frame.Data.AsSpan(1, length).ToArray());
            return Task.CompletedTask;
        }

        public Task<IsoTpCanFdSession.CanFrame> ReceiveAsync(
            TimeSpan timeout, CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            ReceiveBudgets.Add(timeout);
            if (Responses.Count == 0)
                throw new TimeoutException("Mock ECU did not reply.");
            var frame = Responses.Dequeue();
            AfterReceive?.Invoke();
            return Task.FromResult(frame);
        }

        public Task WaitMinimumSeparationAsync(
            TimeSpan minimum, CancellationToken token) => Task.CompletedTask;

        internal void AddResponse(params byte[] application)
        {
            var frame = new byte[8];
            frame[0] = checked((byte)application.Length);
            application.CopyTo(frame, 1);
            Responses.Enqueue(new(0x7E8, false, frame));
        }
    }

    internal static int Run()
    {
        var count = 0;
        void Check(bool ok, string label)
        {
            count++;
            if (!ok) throw new InvalidOperationException("J1979 discovery: " + label);
        }
        void Reject<T>(Action action, string label) where T : Exception
        {
            bool threw = false;
            try { action(); }
            catch (T) { threw = true; }
            Check(threw, label);
        }
        static ObdJ1979PidDiscovery.Discovery Discover(FakeLink link,
            byte mode = 0x01, byte freezeFrame = 0) =>
            ObdJ1979PidDiscovery.DiscoverAsync(link,
                new(0x7E0, 0x7E8, 8, false),
                mode, freezeFrame, TimeSpan.FromSeconds(2),
                CancellationToken.None).GetAwaiter().GetResult();

        var resources=new System.Resources.ResourceManager(
            "CamaroDiag.J2534Bridge.BridgeJ1979Recipe",
            typeof(ObdJ1979PidDiscoverySelfTests).Assembly);
        foreach(var key in new[]{"PidReview","PidReviewSaved","PidReviewFailed"})
            Check(!string.IsNullOrWhiteSpace(resources.GetString(key,
                System.Globalization.CultureInfo.GetCultureInfo("fr-FR"))) &&
                !string.IsNullOrWhiteSpace(resources.GetString(key,
                System.Globalization.CultureInfo.GetCultureInfo("en-US"))),
                "Windows physical PID review GUI has localized FR/EN resources.");
        var cli = new[]
        {
            StandardProtocolCli.J1979PidDiscoveryCommand,
            "--adapter-index", "0", "--tx-id", "7E0", "--rx-id", "7E8",
            "--baud", "500000", "--j1979-mode", "2",
            "--freeze-frame", "1", "--timeout-ms", "2000"
        };
        var options = StandardProtocolCli.ParseJ1979PidDiscovery(cli);
        Check(options.AdapterIndex == 0 && options.Settings.TxId == 0x7E0 &&
            options.Settings.RxId == 0x7E8 && options.Mode == 2 &&
            options.FreezeFrame == 1 && !options.Extended,
            "Explicit physical CAN options parsed without driver.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979PidDiscovery(
                cli.Concat(new[] { "--payload", "04" }).ToArray()),
            "PID discovery cannot smuggle a mutating raw payload.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979PidDiscovery(
                new[] { StandardProtocolCli.J1979PidDiscoveryCommand, "--adapter-index", "0", "--tx-id", "FFFFFFFF", "--rx-id", "7E8", "--baud", "500000" }),
            "Out of range CAN ID rejected.");
        var modeOne = new[] {
            StandardProtocolCli.J1979PidDiscoveryCommand,
            "--adapter-index", "0", "--tx-id", "7E0", "--rx-id", "7E8",
            "--baud", "500000", "--freeze-frame", "1"
        };
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979PidDiscovery(modeOne),
            "Mode 01 cannot request a freeze frame.");
        var unrelatedSource = new FakeLink();
        Reject<ArgumentException>(() =>
            ObdJ1979PidDiscovery.DiscoverAsync(unrelatedSource,
                new(0x7DF, 0x7E8, 8, false), 1, 0,
                TimeSpan.FromSeconds(2), CancellationToken.None)
                .GetAwaiter().GetResult(),
            "Functional broadcast is never accepted as a physical PID discovery.");
        Check(unrelatedSource.SentPayloads.Count == 0,
            "Invalid physical ECU scope is rejected before any CAN transmission.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979PidDiscovery(
                cli.Select(x => x == "7E8" ? "7E9" : x).ToArray()),
            "Windows PID CLI rejects an unrelated response CAN identifier.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979PidDiscovery(
                cli.Select(x => x == "500000" ? "125000" : x).ToArray()),
            "Windows PID CLI refuses a non-ISO15765-4 CAN bitrate.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseJ1979PidDiscovery(
                cli.Concat(new[]{"--extended","true"}).ToArray()),
            "11-bit physical ECU identifiers cannot be used with the 29-bit flag.");
        var extendedCli = new[] {
            StandardProtocolCli.J1979PidDiscoveryCommand,
            "--adapter-index", "0", "--tx-id", "18DA10F1", "--rx-id", "18DAF110",
            "--baud", "250000", "--extended", "true", "--j1979-mode", "1"
        };
        Check(StandardProtocolCli.ParseJ1979PidDiscovery(extendedCli).Extended,
            "29-bit physical CAN Mode 01 PID discovery remains supported.");

        var illegalFrame = new FakeLink();
        Reject<ArgumentException>(() => Discover(illegalFrame, 0x01, 0x01),
            "Library rejects Mode 01 freeze-frame misuse even without CLI validation.");
        Check(illegalFrame.SentPayloads.Count == 0,
            "Invalid Mode 01 context cannot emit an ISO-TP request.");
        var twoPages = new FakeLink();
        twoPages.AddResponse(0x41, 0x00, 0x80, 0, 0, 1);
        twoPages.AddResponse(0x41, 0x20, 0x80, 0, 0, 0);
        var list = Discover(twoPages);
        Check(list.Pages.Count == 2 &&
            list.SupportedPids.SequenceEqual(new byte[] { 0x01, 0x20, 0x21 }),
            "Continuation bit fetches exactly two pages in order.");
        Check(list.Exchanges.Count==2 &&
            list.Exchanges[0].RequestHex=="0100" &&
            list.Exchanges[0].ResponseHex=="410080000001" &&
            list.Exchanges[1].RequestHex=="0120" &&
            list.Exchanges[1].ResponseHex=="412080000000",
            "Exact Mode 01 physical ECU application TX/RX is retained.");
        Reject<NotSupportedException>(() =>
            ((IList<ObdJ1979PidDiscovery.Exchange>)list.Exchanges).Clear(),
            "Mode 01 source evidence cannot be erased by a caller.");
        Reject<NotSupportedException>(() =>
            ((IList<byte>)list.SupportedPids).Clear(),
            "Discovered PID set is a fixed ECU observation.");
        Reject<NotSupportedException>(() =>
            ((IList<ObdJ1979PidSupport.Page>)list.Pages).Clear(),
            "Discovered page history cannot be erased by a caller.");
        Check(list.SupportedPids.Count == 3 && list.Pages.Count == 2,
            "Discovery remains intact after a rejected edit.");
        Check(twoPages.SentPayloads.Count == 2 &&
            twoPages.SentPayloads[0].SequenceEqual(new byte[] {0x01, 0x00}) &&
            twoPages.SentPayloads[1].SequenceEqual(new byte[] {0x01, 0x20}),
            "Requests sent through the real ISO-TP SendAsync path.");

        var proof = ObdJ1979PidEvidenceReport.Encode(list,
            new(0x7E0,0x7E8,8,false),500000,"SIMULATED_J2534");
        using (var document = System.Text.Json.JsonDocument.Parse(proof))
        {
            var report=document.RootElement;
            Check(report.GetProperty("schema").GetString()==ObdJ1979PidEvidenceReport.Schema &&
                report.GetProperty("mode").GetInt32()==1 &&
                report.GetProperty("freeze_frame").ValueKind==System.Text.Json.JsonValueKind.Null &&
                report.GetProperty("supported_pids").GetArrayLength()==3 &&
                report.GetProperty("exchanges")[1].GetProperty("response_hex").GetString()=="412080000000" &&
                !report.GetProperty("physical_vehicle_verified").GetBoolean() &&
                !report.GetProperty("permits_programming").GetBoolean(),
                "Physical Mode 01 evidence contains exact ECU TX/RX and no hardware claims.");
        }
        var originalText=System.Text.Encoding.UTF8.GetString(proof);
        var socketText=originalText.Replace("J2534_PHYSICAL_CAN_LINK","SOCKETCAN_PHYSICAL_LINK",StringComparison.Ordinal)
            .Replace("SIMULATED_J2534","SocketCAN:can0",StringComparison.Ordinal);
        var elmText=originalText.Replace("J2534_PHYSICAL_CAN_LINK","ELM327_PHYSICAL_CAN_LINK",StringComparison.Ordinal)
            .Replace("SIMULATED_J2534","ELM327:profile=6",StringComparison.Ordinal);
        foreach(var portable in new[]{socketText,elmText})
        {
            using var portableProof=System.Text.Json.JsonDocument.Parse(
                ObdJ1979PidEvidenceReview.Review(System.Text.Encoding.UTF8.GetBytes(portable)));
            Check(portableProof.RootElement.GetProperty("supported_pids").GetArrayLength()==3,
                "Linux physical PID evidence replays in the Windows host.");
        }
        Reject<InvalidDataException>(()=>ObdJ1979PidEvidenceReview.Review(System.Text.Encoding.UTF8.GetBytes(
            socketText.Replace("SocketCAN:can0","SocketCAN:bad/name",StringComparison.Ordinal))),
            "invalid SocketCAN interface attribution rejected.");
        Reject<InvalidDataException>(()=>ObdJ1979PidEvidenceReview.Review(System.Text.Encoding.UTF8.GetBytes(
            elmText.Replace("profile=6","profile=7",StringComparison.Ordinal))),
            "contradictory ELM addressing rejected.");
        var reviewed = ObdJ1979PidEvidenceReview.Review(proof);
        using(var result=System.Text.Json.JsonDocument.Parse(reviewed))
        {
            var document=result.RootElement;
            Check(document.GetProperty("result").GetString()=="CONSISTENT_OFFLINE" &&
                document.GetProperty("supported_pids").GetArrayLength()==3 &&
                document.GetProperty("source_sha256").GetString()==
                    Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(proof)) &&
                !document.GetProperty("authenticity_verified").GetBoolean(),
                "Offline PID review independently replays source bytes and binds their digest.");
        }
        var folder=Directory.CreateTempSubdirectory("j1979-pid-review-");
        try
        {
            var source=Path.Combine(folder.FullName,"pid.json");
            var destination=Path.Combine(folder.FullName,"proof.json");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(source,proof);
            Check(ObdJ1979PidEvidenceReview.Run(
                [ObdJ1979PidEvidenceReview.Command,source,destination])==0 &&
                File.Exists(destination),
                "Offline replay CLI writes new JSON without any J2534 driver.");
            Check(ObdJ1979PidEvidenceReview.Run(
                [ObdJ1979PidEvidenceReview.Command,source,destination])==2,
                "Offline PID proof cannot overwrite an existing report.");
            var tampered=System.Text.Encoding.UTF8.GetString(proof)
                .Replace("\"response_hex\":\"412080000000\"",
                    "\"response_hex\":\"412000000000\"",StringComparison.Ordinal);
            Reject<InvalidDataException>(()=>
                ObdJ1979PidEvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(tampered)),
                "PID replay rejects changed raw ECU data.");
            var forgedEcu=System.Text.Encoding.UTF8.GetString(proof)
                .Replace("\"ecu_rx_can_id\":2024",
                    "\"ecu_rx_can_id\":2025",StringComparison.Ordinal);
            Reject<InvalidDataException>(()=>
                ObdJ1979PidEvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(forgedEcu)),
                "PID replay rejects another ECU's CAN identity.");
            var duplicate=System.Text.Encoding.UTF8.GetString(proof)
                .Replace("\"protocol\":\"SAE-J1979\",",
                    "\"protocol\":\"SAE-J1979\",\"protocol\":\"SAE-J1979\",",
                    StringComparison.Ordinal);
            Reject<InvalidDataException>(()=>
                ObdJ1979PidEvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(duplicate)),
                "PID replay refuses duplicate source fields.");
            var negative=System.Text.Encoding.UTF8.GetString(proof)
                .Replace("\"response_hex\":\"410080000001\"",
                    "\"response_hex\":\"7F0178000000\"",StringComparison.Ordinal);
            Reject<InvalidDataException>(()=>
                ObdJ1979PidEvidenceReview.Review(
                    System.Text.Encoding.UTF8.GetBytes(negative)),
                "A pending NRC cannot impersonate a valid PID availability page.");
        }
        finally
        {
            folder.Delete(recursive:true);
        }

        var forged = list with {
            Exchanges = Array.AsReadOnly(new[]{
                new ObdJ1979PidDiscovery.Exchange(0,"0100","410080000001"),
                new ObdJ1979PidDiscovery.Exchange(0x20,"0120","412000000000")
            })
        };
        Reject<InvalidDataException>(() =>
            ObdJ1979PidEvidenceReport.Encode(forged,new(0x7E0,0x7E8,8,false),
                500000,"SIMULATED_J2534"),
            "A changed ECU response cannot be masked by the decoded PID inventory.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidEvidenceReport.Encode(list,new(0x7E0,0x7E9,8,false),
                500000,"SIMULATED_J2534"),
            "A forged response CAN address cannot be exported as physical evidence.");
        Reject<InvalidDataException>(() =>
            ObdJ1979PidEvidenceReport.Encode(list,new(0x7E0,0x7E8,8,false),
                125000,"SIMULATED_J2534"),
            "Unlisted CAN bitrate cannot masquerade as physical J1979 evidence.");

        var frameMode = new FakeLink();
        frameMode.AddResponse(0x42, 0x00, 0x02, 0x80, 0, 0, 0);
        var freeze = Discover(frameMode, 0x02, 0x02);
        Check(freeze.FreezeFrame == 2 && freeze.Pages.Count == 1 &&
            frameMode.SentPayloads[0].SequenceEqual(new byte[] {0x02, 0x00, 0x02}),
            "Mode 02 frame number is explicitly emitted and checked.");
        Check(freeze.Exchanges.Single().RequestHex=="020002" &&
            freeze.Exchanges.Single().ResponseHex=="42000280000000",
            "Mode 02 evidence retains exact frozen-frame request and reply.");
        var proof02=ObdJ1979PidEvidenceReport.Encode(freeze,
            new(0x7E0,0x7E8,8,false),500000,"SIMULATED_J2534");
        using(var parsed02=System.Text.Json.JsonDocument.Parse(proof02))
        {
            var frame=parsed02.RootElement;
            Check(frame.GetProperty("mode").GetInt32()==2 &&
                frame.GetProperty("freeze_frame").GetInt32()==2 &&
                frame.GetProperty("exchanges")[0].GetProperty("request_hex").GetString()=="020002",
                "Mode 02 reports frame identity without borrowing Mode 01 support.");
        }

        var controls = new FakeLink();
        controls.AddResponse(0x48,0,0x80,0,0,1);
        controls.AddResponse(0x48,0x20,0x40,0,0,0);
        var inventory=Discover(controls,8);
        Check(controls.SentPayloads.Select(x=>Convert.ToHexString(x)).SequenceEqual(new[]{"0800","0820"}),
            "Mode 08 emits support bitmaps only, never a control request.");
        var controlProof=ObdJ1979PidEvidenceReport.Encode(inventory,new(0x7E0,0x7E8,8,false),500000,"SIMULATED_J2534");
        using(var doc=System.Text.Json.JsonDocument.Parse(ObdJ1979PidEvidenceReview.Review(controlProof)))
        {
            Check(doc.RootElement.GetProperty("schema").GetString()==ObdJ1979PidEvidenceReview.Mode08Schema &&
                doc.RootElement.GetProperty("supported_tests").EnumerateArray().Select(x=>x.GetInt32()).SequenceEqual(new[]{1,34}) &&
                !doc.RootElement.GetProperty("permits_programming").GetBoolean(),
                "Mode 08 replay distinguishes control IDs from continuation pages.");
        }
        Reject<ArgumentException>(()=>ObdJ1979PidSupport.BuildRequest(8,1),"Actuator request cannot enter inventory codec.");
        Reject<ArgumentException>(()=>Discover(new FakeLink(),8,1),"Mode 08 has no frame selector.");
        var mode08Cli=new[]{StandardProtocolCli.J1979Mode08DiscoveryCommand,"--adapter-index","0","--tx-id","7E0",
            "--rx-id","7E8","--baud","500000","--confirm-physical-channel","yes","--output-json","mode08.json"};
        Check(StandardProtocolCli.ParseJ1979PidDiscovery(mode08Cli).Mode==8,"Dedicated Mode 08 physical CLI.");
        Reject<ArgumentException>(()=>StandardProtocolCli.ParseJ1979PidDiscovery(mode08Cli.Concat(new[]{"--j1979-mode","1"}).ToArray()),
            "Mode 08 CLI rejects mode override.");
        Reject<ArgumentException>(()=>StandardProtocolCli.ParseJ1979PidDiscovery(mode08Cli.Select(x=>x=="yes"?"no":x).ToArray()),
            "Mode 08 CLI requires explicit channel confirmation.");

        var pendingMode01 = new FakeLink();
        pendingMode01.AddResponse(0x7F, 0x01, 0x78);
        pendingMode01.AddResponse(0x41, 0x00, 0x80, 0, 0, 0);
        var settled01 = Discover(pendingMode01);
        Check(settled01.Pages.Count == 1 &&
            settled01.SupportedPids.SequenceEqual(new byte[] {0x01}) &&
            pendingMode01.SentPayloads.Count == 1,
            "Mode 01 pending response is not a second TX and needs a final positive page.");

        var pendingMode02 = new FakeLink();
        pendingMode02.AddResponse(0x7F, 0x02, 0x78);
        pendingMode02.AddResponse(0x42, 0x00, 0x02, 0x80, 0, 0, 0);
        var settled02 = Discover(pendingMode02, 0x02, 0x02);
        Check(settled02.Pages.Count == 1 && settled02.FreezeFrame == 2 &&
            pendingMode02.SentPayloads.Count == 1,
            "Mode 02 pending response preserves the requested freeze-frame selector.");

        var wrongPendingService = new FakeLink();
        wrongPendingService.AddResponse(0x7F, 0x02, 0x78);
        wrongPendingService.AddResponse(0x41, 0x00, 0x80, 0, 0, 0);
        Reject<InvalidDataException>(() => Discover(wrongPendingService),
            "A pending NRC for a different service cannot be ignored.");
        Check(wrongPendingService.SentPayloads.Count == 1,
            "An unrelated negative response never prompts a second TX.");

        var excessivePending = new FakeLink();
        for (var i = 0; i < 9; i++)
            excessivePending.AddResponse(0x7F, 0x01, 0x78);
        Reject<InvalidDataException>(() => Discover(excessivePending),
            "Nine pending replies cannot extend a Mode 01 discovery indefinitely.");
        Check(excessivePending.SentPayloads.Count == 1,
            "Pending-limit failures are never retried as a new request.");

        var missingTerminal = new FakeLink();
        missingTerminal.AddResponse(0x7F, 0x01, 0x78);
        Reject<TimeoutException>(() => Discover(missingTerminal),
            "A pending response without a terminal reply remains a timeout.");

        using (var cancelPending = new CancellationTokenSource())
        {
            var interruptedPending = new FakeLink();
            interruptedPending.AddResponse(0x7F, 0x01, 0x78);
            interruptedPending.AfterReceive = cancelPending.Cancel;
            Reject<OperationCanceledException>(() =>
                ObdJ1979PidDiscovery.DiscoverAsync(interruptedPending,
                    new(0x7E0, 0x7E8, 8, false), 1, 0,
                    TimeSpan.FromSeconds(2), cancelPending.Token)
                    .GetAwaiter().GetResult(),
                "Cancelling while receiving a pending reply stops the campaign.");
            Check(interruptedPending.SentPayloads.Count == 1,
                "Cancellation after pending never transmits another request.");
        }

        var unsupported = new FakeLink();
        unsupported.AddResponse(0x7F, 0x01, 0x12);
        Reject<InvalidDataException>(() => Discover(unsupported),
            "Negative ECU response does not return false success.");

        var absent = new FakeLink();
        Reject<TimeoutException>(() => Discover(absent),
            "Silent ECU results in timeout, not empty supported PID set.");

        var malformed = new FakeLink();
        malformed.AddResponse(0x41, 0x20, 0, 0, 0, 0);
        Reject<InvalidDataException>(() => Discover(malformed),
            "Unexpected support base rejected.");

        var late = new FakeLink();
        late.AddResponse(0x41, 0x00, 0x80, 0, 0, 0);
        late.AfterReceive = () => System.Threading.Thread.Sleep(40);
        Reject<TimeoutException>(() =>
            ObdJ1979PidDiscovery.DiscoverAsync(late,
                new(0x7E0, 0x7E8, 8, false), 1, 0,
                TimeSpan.FromMilliseconds(5), CancellationToken.None)
                .GetAwaiter().GetResult(),
            "Late reply cannot be published as completed supported-PID discovery.");
        Check(late.SentPayloads.Count == 1,
            "Deadline expiry is detected after the first actual TX/RX exchange.");
        using var cancelledDuringRead = new CancellationTokenSource();
        var callbackLink = new FakeLink();
        callbackLink.AddResponse(0x41, 0x00, 0x80, 0, 0, 0);
        callbackLink.AfterReceive = cancelledDuringRead.Cancel;
        Reject<OperationCanceledException>(() =>
            ObdJ1979PidDiscovery.DiscoverAsync(callbackLink,
                new(0x7E0, 0x7E8, 8, false), 1, 0,
                TimeSpan.FromSeconds(2), cancelledDuringRead.Token)
                .GetAwaiter().GetResult(),
            "Cancellation during ECU receive must suppress publication of PID support.");
        Check(callbackLink.SentPayloads.Count == 1,
            "Cancellation after RX prevents any next-page transmission.");
        using var stop = new CancellationTokenSource();
        stop.Cancel();
        var noSend = new FakeLink();
        Reject<OperationCanceledException>(() =>
            ObdJ1979PidDiscovery.DiscoverAsync(noSend,
                new(0x7E0, 0x7E8, 8, false),
                1, 0, TimeSpan.FromSeconds(2), stop.Token)
                .GetAwaiter().GetResult(),
            "Cancelled discovery aborts before transmission.");
        Check(noSend.SentPayloads.Count == 0, "No TX after cancellation.");
        Reject<ArgumentException>(() => Discover(new FakeLink(), 3),
            "Non-support mode rejected before transmission.");
        foreach(byte mode in new byte[]{1,2,8}){
            byte frame=mode==2?(byte)7:(byte)0;
            var bounded=new FakeLink();
            bounded.AddResponse(0x7F,mode,0x78);
            var positive=new List<byte>{(byte)(mode+0x40),0};
            if(mode==2)positive.Add(frame);
            positive.AddRange(new byte[]{0x80,0,0,0});
            bounded.AddResponse(positive.ToArray());
            var result=ObdJ1979PidDiscovery.DiscoverAsync(bounded,
                new(0x7E0,0x7E8,8,false),mode,frame,TimeSpan.FromSeconds(10),
                CancellationToken.None).GetAwaiter().GetResult();
            Check(result.Pages.Count==1&&bounded.SentPayloads.Count==1&&
                bounded.ReceiveBudgets.Count==2&&bounded.ReceiveBudgets.All(t=>t>TimeSpan.Zero&&t<=TimeSpan.FromMilliseconds(2500)),
                "Read-only PID discovery respects a local exchange budget even with pending replies and a long campaign.");
        }
        return count;
    }
}
