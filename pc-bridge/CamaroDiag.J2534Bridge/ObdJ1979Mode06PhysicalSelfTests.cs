using System.Text.Json;
using System.Globalization;

namespace CamaroDiag.J2534Bridge;

/// <summary>Pure simulated ISO-TP transport. The J1979 final gate is deferred.</summary>
internal static class ObdJ1979Mode06PhysicalSelfTests
{
    private sealed class Link : IsoTpCanFdSession.ICanLink
    {
        internal readonly Queue<IsoTpCanFdSession.CanFrame> Incoming=new();
        internal readonly List<string> Requests=new();
        internal Action? OnReceive;
        internal int FlowControls;
        internal readonly List<TimeSpan> ReceiveBudgets=new();
        public Task SendAsync(IsoTpCanFdSession.CanFrame frame,CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if(frame.Id!=0x7E0 || frame.IsFd || frame.Data.Length!=8)
                throw new InvalidOperationException("Wrong physical ECU.");
            if(frame.Data[0]==0x30){FlowControls++;return Task.CompletedTask;}
            if(frame.Data[0]!=2 || frame.Data[1]!=6)
                throw new InvalidOperationException("Only read-only Mode 06 TX is permitted.");
            Requests.Add(Convert.ToHexString(frame.Data.AsSpan(1,2)));
            return Task.CompletedTask;
        }
        public Task<IsoTpCanFdSession.CanFrame> ReceiveAsync(TimeSpan remaining,CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            ReceiveBudgets.Add(remaining);
            if(Incoming.Count==0)throw new TimeoutException("No synthetic response.");
            var next=Incoming.Dequeue();
            OnReceive?.Invoke();
            return Task.FromResult(next);
        }
        public Task WaitMinimumSeparationAsync(TimeSpan duration,CancellationToken token)=>
            Task.CompletedTask;
        internal void Reply(params byte[] payload)
        {
            if(payload.Length>7)throw new ArgumentException("Single frame only.");
            var bytes=new byte[8];bytes[0]=(byte)payload.Length;
            Array.Copy(payload,0,bytes,1,payload.Length);
            Incoming.Enqueue(new(0x7E8,false,bytes));
        }
        internal void ReplySegmented(params byte[] payload)
        {
            if(payload.Length<8||payload.Length>4095)
                throw new ArgumentException("Multi-frame only.");
            var first=new byte[8];
            first[0]=(byte)(0x10|(payload.Length>>8));
            first[1]=(byte)payload.Length;
            Array.Copy(payload,0,first,2,6);
            Incoming.Enqueue(new(0x7E8,false,first));
            var offset=6;byte sequence=1;
            while(offset<payload.Length)
            {
                var chunk=new byte[8];chunk[0]=(byte)(0x20|(sequence&0x0F));
                var size=Math.Min(7,payload.Length-offset);
                Array.Copy(payload,offset,chunk,1,size);
                Incoming.Enqueue(new(0x7E8,false,chunk));
                offset+=size;sequence++;
            }
        }
    }

    internal static int Run()
    {
        var checks=0;
        void Check(bool ok,string reason)
        {
            checks++;if(!ok)throw new InvalidOperationException("Mode 06 physical: "+reason);
        }
        void Reject<T>(Action action,string reason) where T:Exception
        {
            var thrown=false;try{action();}catch(T){thrown=true;}
            Check(thrown,reason);
        }
        var resources=new System.Resources.ResourceManager(
            "CamaroDiag.J2534Bridge.BridgeJ1979Recipe",
            typeof(ObdJ1979Mode06PhysicalSelfTests).Assembly);
        foreach(var key in new[]{"Mode06Run","Mode06Review","Mode06Mid",
            "Mode06ChooseFile","Mode06Saved","Mode06ReviewSaved",
            "Mode06ReviewFailed","Mode06Limits"})
            Check(!string.IsNullOrWhiteSpace(resources.GetString(key,
                CultureInfo.GetCultureInfo("en-US"))) &&
                !string.IsNullOrWhiteSpace(resources.GetString(key,
                    CultureInfo.GetCultureInfo("fr-FR"))),
                "Mode 06 physical GUI is localized in both supported languages.");
        var args=new[]{ObdJ1979Mode06Physical.Command,
            "--adapter-index","0","--tx-id","7E0","--rx-id","7E8",
            "--baud","500000","--timeout-ms","5000","--mid","21",
            "--output-json","new.json","--confirm-physical-channel","yes"};
        Reject<ArgumentException>(()=>ObdJ1979Mode06Physical.Parse(
            args[..^2]),"physical ECU command requires explicit operator consent.");
        Reject<ArgumentException>(()=>ObdJ1979Mode06Physical.Parse(
            args.Select(x=>x=="yes"?"no":x).ToArray()),
            "physical consent cannot be inferred from a flag name alone.");
        Check(ObdJ1979Mode06Physical.Parse(args).Mid==0x21,
            "explicit physical ECU and selected test MID.");
        Reject<ArgumentException>(()=>ObdJ1979Mode06Physical.Parse(
            args.Select(x=>x=="21"?"20":x).ToArray()),
            "availability page cannot be selected as monitor test.");
        Reject<ArgumentException>(()=>ObdJ1979Mode06Physical.Parse(
            args.Concat(new[]{"--mid","22"}).ToArray()),"ambiguous MID is blocked.");
        Reject<ArgumentException>(()=>ObdJ1979Mode06Physical.Parse(
            args.Concat(new[]{"--payload","0400"}).ToArray()),"no raw/mutating payload accepted.");
        var settings=new IsoTpCanFdSession.Settings(0x7E0,0x7E8,8,false);
        var inventoryLink=new Link();
        inventoryLink.Reply(0x46,0,0x80,0,0,1);
        inventoryLink.Reply(0x46,0x20,0x80,0,0,0);
        var inventory=ObdJ1979Mode06Physical.DiscoverAsync(inventoryLink,settings,
            TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        Check(inventoryLink.Requests.SequenceEqual(["0600","0620"])&&inventory.Mid==0&&
            inventory.Tests.Count==0&&inventory.SupportedMids.Contains((byte)0x21),"inventory sends only support pages");
        var inventoryBytes=ObdJ1979Mode06Physical.Encode(inventory,settings,500000,"SIMULATED");
        using(var inventoryProof=JsonDocument.Parse(ObdJ1979Mode06PhysicalReview.Review(inventoryBytes)))
            Check(inventoryProof.RootElement.GetProperty("page_count").GetInt32()==2,"independent inventory replay");
        // Use an explicit option vector rather than inferring physical consent.
        var discoverArgs=new[]{ObdJ1979Mode06Physical.DiscoverCommand,
            "--adapter-index","0","--tx-id","7E0","--rx-id","7E8","--baud","500000",
            "--timeout-ms","5000","--output-json","new.json","--confirm-physical-channel","yes"};
        Check(ObdJ1979Mode06Physical.Parse(discoverArgs).Mid==0,"inventory CLI requires no selected MID");
        Reject<ArgumentException>(()=>ObdJ1979Mode06Physical.Parse(discoverArgs.Concat(new[]{"--mid","21"}).ToArray()),"inventory cannot read selected MID");
        var link=new Link();
        link.Reply(0x46,0,0x80,0,0,1); // MID 01 and continuation 20
        link.Reply(0x46,0x20,0x80,0,0,0); // MID 21
        link.ReplySegmented(0x46,0x21,0x80,0x24,0,100,0,0,0,200);
        var capture=ObdJ1979Mode06Physical.ReadAsync(link,settings,0x21,
            TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        Check(link.Requests.SequenceEqual(["0600","0620","0621"]) &&
            link.FlowControls==1 && capture.Tests.Count==1 &&
            capture.Tests[0].Value==100 && capture.Tests[0].Scaled?.Unit=="count",
            "only advertised physical MID read, multiframe ISO-TP with FC.");
        var bytes=ObdJ1979Mode06Physical.Encode(capture,settings,500000,"SIMULATED");
        using(var document=JsonDocument.Parse(bytes))
        {
            var root=document.RootElement;
            Check(root.GetProperty("schema").GetString()==ObdJ1979Mode06Physical.Schema &&
                root.GetProperty("availability").GetArrayLength()==2 &&
                root.GetProperty("records")[0].GetProperty("value_encoded").GetInt32()==100 &&
                root.GetProperty("supported_mids").EnumerateArray().Any(x=>x.GetInt32()==0x21) &&
                !root.GetProperty("physical_vehicle_verified").GetBoolean() &&
                root.GetProperty("monitor_verdict").ValueKind==JsonValueKind.Null,
                "bounded physical report carries exact TX/RX, no invented verdict.");
        }
        Reject<InvalidDataException>(()=>ObdJ1979Mode06Physical.Encode(
            capture with {ResponseHex="462180240065000000C8"},
            settings,500000,"SIMULATED"),"raw test bytes cannot change under decoded values.");
        var noMid=new Link();
        noMid.Reply(0x46,0,0x80,0,0,0);
        Reject<InvalidDataException>(()=>
            ObdJ1979Mode06Physical.ReadAsync(noMid,settings,0x21,
                TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult(),
            "unadvertised MID rejected before physical test request.");
        Check(noMid.Requests.SequenceEqual(["0600"]),"no unadvertised test TX.");
        var cancelled=new Link();
        using(var cancellation=new CancellationTokenSource())
        {
            cancelled.Reply(0x46,0,0x80,0,0,0);
            cancelled.OnReceive=()=>cancellation.Cancel();
            Reject<OperationCanceledException>(()=>
                ObdJ1979Mode06Physical.ReadAsync(cancelled,settings,0x21,
                    TimeSpan.FromSeconds(2),cancellation.Token).GetAwaiter().GetResult(),
                "cancelled ECU context stops before next request.");
        }
        Check(cancelled.Requests.SequenceEqual(["0600"]),"cancellation never sends test.");
        var pending=new Link();
        pending.Reply(0x7F,6,0x78);
        pending.Reply(0x46,0,0x80,0,0,0);
        Reject<InvalidDataException>(()=>
            ObdJ1979Mode06Physical.ReadAsync(pending,settings,0x21,
                TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult(),
            "pending NRC is not mistaken for advertised test MID.");
        Check(pending.Requests.SequenceEqual(["0600"]),"no duplicate TX on response pending.");
        var malformed=new Link();
        malformed.Reply(0x46,0,0x80,0,0,1);
        malformed.Reply(0x46,0x21,0x80,0,0,0);
        Reject<InvalidDataException>(()=>
            ObdJ1979Mode06Physical.ReadAsync(malformed,settings,0x21,
                TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult(),
            "unrelated MID bitmap cannot satisfy exact-page discovery.");
        Check(malformed.Requests.SequenceEqual(["0600","0620"]),"no data read after bad page echo.");
        var bounded=new Link();
        bounded.Reply(0x7F,6,0x78);
        bounded.Reply(0x46,0,0x80,0,0,0);
        bounded.ReplySegmented(0x46,1,0x80,0x24,0,100,0,0,0,200);
        var boundedResult=ObdJ1979Mode06Physical.ReadAsync(bounded,settings,1,
            TimeSpan.FromSeconds(10),CancellationToken.None).GetAwaiter().GetResult();
        Check(boundedResult.Tests.Count==1&&bounded.Requests.SequenceEqual(["0600","0601"])&&
            bounded.ReceiveBudgets.Count>=3&&bounded.ReceiveBudgets.All(t=>t>TimeSpan.Zero&&t<=TimeSpan.FromMilliseconds(2500)),
            "A long campaign never extends the per-exchange receive budget, including pending and segmented replies.");
        return checks;
    }
}
