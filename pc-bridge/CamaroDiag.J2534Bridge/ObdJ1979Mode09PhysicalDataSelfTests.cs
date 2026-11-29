using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Fake CAN link only; deferred to the single SAE J1979 closing gate.</summary>
internal static class ObdJ1979Mode09PhysicalDataSelfTests
{
    private sealed class FakeLink : IsoTpCanFdSession.ICanLink
    {
        internal readonly Queue<IsoTpCanFdSession.CanFrame> Frames = new();
        internal readonly List<string> Requests = new();
        internal Action? OnReceive;
        public Task SendAsync(IsoTpCanFdSession.CanFrame frame,CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if(frame.Id!=0x7E0 || frame.IsFd || frame.Data.Length!=8 ||
               frame.Data[0]!=2 || frame.Data[1]!=9)
                throw new InvalidOperationException("Unexpected physical CAN request.");
            Requests.Add(Convert.ToHexString(frame.Data.AsSpan(1,2)));
            return Task.CompletedTask;
        }
        public Task<IsoTpCanFdSession.CanFrame> ReceiveAsync(
            TimeSpan timeout,CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if(Frames.Count==0)throw new TimeoutException("Mock ECU unavailable.");
            var next=Frames.Dequeue();
            OnReceive?.Invoke();
            return Task.FromResult(next);
        }
        public Task WaitMinimumSeparationAsync(
            TimeSpan minimum,CancellationToken token)=>Task.CompletedTask;
        internal void Reply(params byte[] app)
        {
            if(app.Length>7)throw new ArgumentException("Test uses single-frame ISO-TP.");
            var data=new byte[8];
            data[0]=(byte)app.Length;
            Array.Copy(app,0,data,1,app.Length);
            Frames.Enqueue(new(0x7E8,false,data));
        }
    }

    internal static int Run()
    {
        var checks=0;
        void Check(bool yes,string reason)
        {
            checks++;
            if(!yes)throw new InvalidOperationException("Mode09 physical read: "+reason);
        }
        void Reject<T>(Action action,string reason) where T:Exception
        {
            var rejected=false;
            try{action();}catch(T){rejected=true;}
            Check(rejected,reason);
        }
        var resources = new System.Resources.ResourceManager(
            "CamaroDiag.J2534Bridge.BridgeJ1979Recipe",
            typeof(ObdJ1979Mode09PhysicalDataSelfTests).Assembly);
        foreach (var key in new[] {"Mode09DataRun", "Mode09DataReview",
            "Mode09DataReviewSaved", "Mode09DataReviewFailed",
            "Mode09DataSaved", "Mode09DataType02", "Mode09DataType04",
            "Mode09DataType06", "Mode09DataType0A"})
        {
            Check(!string.IsNullOrWhiteSpace(resources.GetString(key,
                System.Globalization.CultureInfo.GetCultureInfo("fr-FR"))) &&
                !string.IsNullOrWhiteSpace(resources.GetString(key,
                System.Globalization.CultureInfo.GetCultureInfo("en-US"))),
                "complete localized Mode 09 physical data UI resources.");
        }
        var cli=new[]{
            ObdJ1979Mode09PhysicalData.Command,
            "--adapter-index","0","--tx-id","7E0","--rx-id","7E8",
            "--baud","500000","--timeout-ms","5000",
            "--info-type","06","--output-json","new.json"
        };
        var options=ObdJ1979Mode09PhysicalData.Parse(cli);
        Check(options.InfoType==6&&options.Discovery.OutputJson=="new.json",
            "explicitly bound physical ECU and output path.");
        Reject<ArgumentException>(()=>ObdJ1979Mode09PhysicalData.Parse(
            cli.Concat(new[]{"--info-type","02"}).ToArray()),
            "duplicate InfoType forbidden before driver access.");
        Reject<ArgumentException>(()=>ObdJ1979Mode09PhysicalData.Parse(
            cli.Concat(new[]{"--j1979-mode","4"}).ToArray()),
            "unsafe mutating Mode 04 selector refused.");
        Reject<ArgumentException>(()=>ObdJ1979Mode09PhysicalData.Parse(
            cli.Concat(new[]{"--payload","0400"}).ToArray()),
            "arbitrary diagnostic payload refused.");
        Reject<ArgumentException>(()=>ObdJ1979Mode09PhysicalData.Parse(
            cli.Where((v,i)=>i!=11&&i!=12).ToArray()),
            "missing selected InfoType refused.");
        Reject<ArgumentException>(()=>ObdJ1979Mode09PhysicalData.Parse(
            cli.Select(v=>v=="06"?"08":v).ToArray()),
            "Mode 08 cannot be selected as an identification InfoType.");
        var link=new FakeLink();
        link.Reply(0x49,0x00,0x04,0x00,0x00,0x00);
        link.Reply(0x49,0x06,0x01,0x01,0x23,0x45,0x67);
        var settings=new IsoTpCanFdSession.Settings(0x7E0,0x7E8,8,false);
        var capture=ObdJ1979Mode09PhysicalData.ReadAsync(link,settings,6,
            TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        Check(link.Requests.SequenceEqual(["0900","0906"]) &&
            capture.Data.Values.SequenceEqual(["01234567"]) &&
            capture.Availability.SupportedInfoTypes.SequenceEqual([6]),
            "availability is proven before a single physical CVN read.");
        using(var document=JsonDocument.Parse(ObdJ1979Mode09PhysicalData.Encode(
            capture,settings,500000,"SIMULATED_J2534")))
        {
            var root=document.RootElement;
            Check(root.GetProperty("schema").GetString()==
                ObdJ1979Mode09PhysicalData.Schema &&
                root.GetProperty("request_hex").GetString()=="0906" &&
                root.GetProperty("availability").GetProperty("exchanges")
                    .GetArrayLength()==1 &&
                !root.GetProperty("ecu_identity_verified").GetBoolean() &&
                !root.GetProperty("physical_vehicle_verified").GetBoolean(),
                "physical evidence includes its actual per-ECU support-page transcript.");
        }
        var unavailable=new FakeLink();
        unavailable.Reply(0x49,0,0x80,0,0,0);
        Reject<InvalidDataException>(()=>
            ObdJ1979Mode09PhysicalData.ReadAsync(unavailable,settings,6,
                TimeSpan.FromSeconds(2),CancellationToken.None)
                .GetAwaiter().GetResult(),
            "nonadvertised InfoType is never transmitted.");
        Check(unavailable.Requests.SequenceEqual(["0900"]),
            "physical transport remains read-only and advertised-only.");
        var cancelled=new FakeLink();
        var token=new CancellationTokenSource();
        cancelled.Reply(0x49,0,0x04,0,0,0);
        cancelled.OnReceive=()=>token.Cancel();
        Reject<OperationCanceledException>(()=>
            ObdJ1979Mode09PhysicalData.ReadAsync(cancelled,settings,6,
                TimeSpan.FromSeconds(2),token.Token)
                .GetAwaiter().GetResult(),
            "context cancellation after discovery RX stops before data TX.");
        Check(cancelled.Requests.SequenceEqual(["0900"]),
            "cancellation never sends an identification read.");
        var malformed=new FakeLink();
        malformed.Reply(0x49,0,0x04,0,0,0);
        malformed.Reply(0x49,0x04,1,0,0,0);
        Reject<InvalidDataException>(()=>
            ObdJ1979Mode09PhysicalData.ReadAsync(malformed,settings,6,
                TimeSpan.FromSeconds(2),CancellationToken.None)
                .GetAwaiter().GetResult(),
            "another InfoType reply is rejected after the one physical request.");
        return checks;
    }
}
