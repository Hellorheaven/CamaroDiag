namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979CanNetworkSelfTests
{
    private const string Vin="1G1FA1RXXR0123456";
    private sealed class Link(IEnumerable<IsoTpCanFdSession.CanFrame> frames):IsoTpCanFdSession.ICanLink
    {
        private readonly Queue<IsoTpCanFdSession.CanFrame> queue=new(frames);
        public List<IsoTpCanFdSession.CanFrame> Sent {get;}=[];
        public Task SendAsync(IsoTpCanFdSession.CanFrame frame,CancellationToken token){
            token.ThrowIfCancellationRequested();Sent.Add(frame);return Task.CompletedTask;
        }
        public Task<IsoTpCanFdSession.CanFrame> ReceiveAsync(TimeSpan timeout,CancellationToken token){
            token.ThrowIfCancellationRequested();
            if(queue.Count==0)throw new TimeoutException();return Task.FromResult(queue.Dequeue());
        }
        public Task WaitMinimumSeparationAsync(TimeSpan delay,CancellationToken token)=>Task.CompletedTask;
    }
    private sealed class Physical(string vin,string dtc):ObdJ1979CanNetwork.IPhysicalSession
    {
        public List<string> Sent {get;}=[];
        public string? FinalVin {get;init;}
        public bool FinalVinUnavailable {get;init;}
        public bool RichFixture {get;init;}
        public byte[] Exchange(byte[] req,int timeout){
            var command=Convert.ToHexString(req);Sent.Add(command);
            return command switch {
                "0902" when Sent.Count(x=>x=="0902")>1 && FinalVinUnavailable=>[0x7F,9,0x31],
                "0902"=>[0x49,2,1,..System.Text.Encoding.ASCII.GetBytes(Sent.Count(x=>x=="0902")>1?FinalVin??vin:vin)],
                "03" when RichFixture=>[0x43,40,..Convert.FromHexString(dtc),
                    ..Enumerable.Range(1,39).SelectMany(i=>new byte[]{0x02,(byte)i})],
                "03"=>[0x43,1,..Convert.FromHexString(dtc)],
                "07"=>[0x47,0],"0A"=>[0x4A,0],"020200"=>[0x42,2,0,0,0],
                "0100" when RichFixture=>[0x41,0,8,0,0,1],
                "0120" when RichFixture=>[0x41,0x20,0,0,0,1],
                "0140" when RichFixture=>[0x41,0x40,0,0,0,1],
                "0160" when RichFixture=>[0x41,0x60,8,0,0,1],
                "0180" when RichFixture=>[0x41,0x80,0,0,0,0x10],
                "019C" when RichFixture=>[0x41,0x9C,0xFF,
                    ..Enumerable.Repeat((byte)1,16)],
                "0105" when RichFixture=>[0x41,5,100],
                "0165" when RichFixture=>[0x41,0x65,2,2],
                "0600" when RichFixture=>[0x46,0,0x80,0,0,0],
                // Standard arithmetic, a documented GM candidate and a 2011 addition.
                "0601" when RichFixture=>[0x46,1,1,7,0,2,0,1,0,3,
                    1,0x82,0x20,0,2,0,1,0,3,
                    1,0x03,0x3A,0,2,0,1,0,3],
                "0900" when RichFixture=>[0x49,0,0x55,0x6A,0,0],
                "0904" when RichFixture=>[0x49,4,16,
                    ..Enumerable.Range(0,16).SelectMany(i=>System.Text.Encoding.ASCII.GetBytes($"SYNTHETIC-CAL{i:D3}"))],
                "0906" when RichFixture=>[0x49,6,32,0x12,0x34,0x56,0x78,
                    ..Enumerable.Range(1,31).SelectMany(i=>new byte[]{0,0,0,(byte)i})],
                "0908" when RichFixture=>[0x49,8,16,
                    ..Enumerable.Range(0,16).SelectMany(i=>new byte[]{0,(byte)(i==3?0:i)})],
                "090A" when RichFixture=>[0x49,10,1,..System.Text.Encoding.ASCII.GetBytes("ECM -SYNTHETIC ECU  ")],
                "090B" when RichFixture=>[0x49,11,18,
                    ..Enumerable.Range(0,18).SelectMany(i=>new byte[]{0,(byte)i})],
                "090D" when RichFixture=>[0x49,13,1,..System.Text.Encoding.ASCII.GetBytes("SYNTHETIC-TRACK01")],
                "090F" when RichFixture=>[0x49,15,1,..System.Text.Encoding.ASCII.GetBytes("SYNTHETIC-TRACK02")],
                _=>[(byte)(req[0]+0x40),req[1],0,0,0,0]
            };
        }
        public Action? OnDispose {get;init;}
        public void Dispose()=>OnDispose?.Invoke();
    }
    private static IsoTpCanFdSession.CanFrame Positive(uint id,byte first=0x80)=>
        new(id,false,[6,0x41,0,first,0,0,0,0xCC]);
    // CI-only synthetic fixtures: exercise the actual acquisition recipe
    // and production JSON serializer without loading a driver.
    internal static int WriteReplayFixtures(string directory)
    {
        if(!Directory.Exists(directory))throw new ArgumentException("Existing fixture directory required.");
        var discovery=ObdJ1979CanNetwork.DiscoverAsync(new Link([Positive(0x7E8),Positive(0x7E9)]),
            false,TimeSpan.FromSeconds(1),CancellationToken.None,()=>{}).GetAwaiter().GetResult();
        foreach(var variant in new[]{"complete","mismatch","unavailable","cancelled","raw"}){
            string? reference=variant=="raw"?null:Vin;
            var network=variant=="cancelled"?
                ObdJ1979CanNetwork.Scan(discovery,[0x7E8,0x7E9],_=>throw new OperationCanceledException(),
                    reference,TimeSpan.FromSeconds(20),()=>{}):
                ObdJ1979CanNetwork.Scan(discovery,[0x7E8,0x7E9],pair=>
                    new Physical(Vin,pair.ResponseId==0x7E8?"0123":"0456"){
                        FinalVin=variant=="mismatch"?"1FA6P8TH0L5100000":null,
                        FinalVinUnavailable=variant=="unavailable",RichFixture=true
                    },reference,TimeSpan.FromSeconds(20),()=>{});
            var report=new ObdJ1979CanNetworkCli.Report("camarodiag-functional-j1979-can-network-v1",
                "SAE-J1979","synthetic-ci","SYNTHETIC",33,500000,false,
                DateTimeOffset.UnixEpoch,DateTimeOffset.UnixEpoch,discovery,network,null);
            ObdJ1979CanNetworkCli.WriteNew(Path.Combine(directory,variant+".json"),report);
        }
        return 0;
    }
    internal static int Run()
    {
        int count=0;
        void Check(bool test,string message){if(!test)throw new InvalidOperationException("J1979 network: "+message);count++;}
        ObdJ1979CanNetwork.Discovery Discover(Link link,bool extended=false)=>
            ObdJ1979CanNetwork.DiscoverAsync(link,extended,TimeSpan.FromSeconds(1),CancellationToken.None,()=>{}).GetAwaiter().GetResult();
        var pending=new IsoTpCanFdSession.CanFrame(0x7E8,false,[3,0x7F,1,0x78,0,0,0,0]);
        var link=new Link([pending,Positive(0x7E8),Positive(0x7E8),Positive(0x7E9),Positive(0x7E9,0x40),
            new(0x7EA,false,[3,0x7F,1,0x11,0,0,0,0]),Positive(0x123)]);
        var discovery=Discover(link);
        Check(link.Sent.Count==1&&link.Sent[0].Id==0x7DF,"single functional request");
        Check(discovery.EligibleResponseIds.SequenceEqual(new[]{"7E8"}),"conflicting response excluded");
        Check(discovery.Responders.Single(x=>x.RxCanId=="7E8").Frames.Count==3,"duplicate and pending evidence");
        Check(discovery.Responders.Single(x=>x.RxCanId=="7E9").Detail=="CONFLICTING_RESPONSES","conflict retained");
        Check(discovery.Responders.Single(x=>x.RxCanId=="7EA").NegativeResponseCode==0x11,"terminal NRC");
        Check(discovery.IgnoredFrames==1,"unrelated frame ignored");
        var oversized=new IsoTpCanFdSession.CanFrame(0x7E8,false,new byte[9]);
        var malformed=Discover(new Link([oversized,Positive(0x7E8)]));
        Check(malformed.Completed&&malformed.IgnoredFrames==1&&malformed.RawFrames.Count==1&&
            ObdJ1979CanNetwork.ConsistentDiscovery(malformed),"oversized non-classic frame excluded");
        var ext=new Link([Positive(0x18DAF110),Positive(0x18DAF1F1),Positive(0x7E8)]);
        var d29=Discover(ext,true);
        Check(ext.Sent.Single().Id==0x18DB33F1&&d29.EligibleResponseIds.SequenceEqual(new[]{"18DAF110"}),"29-bit family");
        Check(ObdJ1979CanNetwork.AddressPair(0x18DAF110,true)?.RequestId==0x18DA10F1,"29-bit physical mapping");
        var capped=Discover(new Link(Enumerable.Repeat(Positive(0x7E8),512)));
        Check(!capped.Completed&&capped.EligibleResponseIds.Count==0,"bounded observation");
        var both=Discover(new Link([Positive(0x7E8),Positive(0x7E9),Positive(0x7EA)]));
        Check(ObdJ1979CanNetwork.ConsistentDiscovery(both),"canonical discovery");
        Check(ObdJ1979CanNetwork.ConsistentDiscovery(discovery),"conflict and pending replay");
        Check(ObdJ1979CanNetwork.ConsistentDiscovery(d29),"29-bit replay");
        Check(ObdJ1979CanNetwork.ConsistentDiscovery(capped),"incomplete capped replay");
        var badDiscoveries=new[]{
            both with {Responders=[..both.Responders,new("7E7","7EF","PASSED",null,[],false,null,[])]},
            both with {RawFrames=both.RawFrames.Skip(1).ToArray()},
            both with {Responders=both.Responders.Reverse().ToArray()},
            both with {RequestSent=false},
            both with {IgnoredFrames=512},
            both with {RawFrames=[..both.RawFrames,new("7E8","not-hex")]},
            both with {Responders=[both.Responders[0] with {SupportedPids=[5]},..both.Responders.Skip(1)]}
        };
        foreach(var forged in badDiscoveries){
            Check(!ObdJ1979CanNetwork.ConsistentDiscovery(forged),"modified discovery rejected");
            bool denied=false;
            try{ObdJ1979CanNetwork.Scan(forged,[0x7E8],
                _=>throw new Exception("unexpected open"),Vin,TimeSpan.FromSeconds(20),()=>{});}
            catch(ArgumentException){denied=true;}
            Check(denied,"modified discovery rejected before opening physical channel");
        }
        var opened=new List<int>();var sessions=new List<Physical>();
        var network=ObdJ1979CanNetwork.Scan(both,[0x7E8,0x7E9],pair=>{
            opened.Add(pair.ResponseId);var p=new Physical(Vin,pair.ResponseId==0x7E8?"0123":"0456");sessions.Add(p);return p;
        },Vin,TimeSpan.FromSeconds(20),()=>{});
        Check(network.Completed&&opened.SequenceEqual(new[]{0x7E8,0x7E9}),"explicit selected physical scans only");
        var serialized=System.Text.Json.JsonSerializer.SerializeToElement(network,
            new System.Text.Json.JsonSerializerOptions{PropertyNamingPolicy=System.Text.Json.JsonNamingPolicy.CamelCase});
        Check(serialized.GetProperty("nativeNetworkContract").GetString()=="PER_ECU_FINAL_VIN_V1"&&
            serialized.GetProperty("ecuReports").GetArrayLength()==2&&
            serialized.GetProperty("ecuReports")[0].GetProperty("report").GetProperty("nativeFinalIdentityRequired").GetBoolean(),
            "network wire report carries current identity and selection contract");
        Check(network.EcuReports[0].Report!.DtcModes[0].Codes!.SequenceEqual(new[]{"P0123"})&&
            network.EcuReports[1].Report!.DtcModes[0].Codes!.SequenceEqual(new[]{"P0456"}),"DTC separation");
        Check(network.EcuReports.All(x=>x.Report is {NativeFinalIdentityRequired:true,IdentityRechecked:true})&&
            sessions.All(x=>x.Sent.Count(q=>q=="0902")==2&&x.Sent.Last()=="0902"),
            "declared VIN rechecked on every physical ECU");
        foreach(bool unavailable in new[]{false,true}){
            opened.Clear();
            var changed=ObdJ1979CanNetwork.Scan(both,[0x7E8,0x7E9],pair=>{
                opened.Add(pair.ResponseId);
                return new Physical(Vin,"0123"){FinalVin="1FA6P8TH0L5100000",FinalVinUnavailable=unavailable};
            },Vin,TimeSpan.FromSeconds(20),()=>{});
            Check(!changed.Completed&&changed.StopReason==(unavailable?"FINAL_VIN_UNVERIFIED":"FINAL_VIN_MISMATCH")&&
                opened.SequenceEqual(new[]{0x7E8})&&changed.EcuReports[1].Report is null&&
                changed.EcuReports[0].Report is {NativeFinalIdentityRequired:true,IdentityRechecked:false},
                "lost final identity stops later selected targets");
        }
        var raw=ObdJ1979CanNetwork.Scan(both,[0x7E8],_=>new Physical(Vin,"0123"){FinalVinUnavailable=true},
            null,TimeSpan.FromSeconds(20),()=>{});
        Check(raw.Completed&&raw.EcuReports[0].Report is {NativeFinalIdentityRequired:false,FinalVinChecked:false,IdentityRechecked:false},
            "raw discovery does not claim declared VIN recheck");
        Check(!network.WholeVehicleCoverageVerified&&!network.PhysicalVehicleVerified,"no vehicle claim");
        Check(sessions.All(x=>!x.Sent.Contains("04")&&!x.Sent.Contains("0801")),"no mutations");
        var expired=ObdJ1979CanNetwork.NotStarted(both,[0x7E9,0x7E8],Vin);
        Check(!expired.Completed&&expired.StopReason=="BUDGET_EXHAUSTED"&&expired.DurationMs==0,
            "discovery exhausted total campaign budget");
        Check(expired.SelectedResponseIds.SequenceEqual(new[]{"7E9","7E8"})&&
            expired.EcuReports.Select(x=>x.TxCanId).SequenceEqual(new[]{"7E1","7E0"})&&
            expired.EcuReports.All(x=>x.Status=="NOT_TESTED"&&x.Report is null&&x.Error==expired.StopReason),
            "expired network preserves ordered unattempted targets");
        var ineligible=ObdJ1979CanNetwork.NotStarted(both,[0x7E8,0x7EF],null);
        Check(ineligible.StopReason=="SELECTED_RESPONDER_UNVERIFIED"&&
            ineligible.EcuReports.All(x=>x.Report is null),"ineligible discovery never admitted at expiry");
        var absent=ObdJ1979CanNetwork.Scan(both,[0x7E8,0x7EF],_=>throw new Exception("unexpected open"),
            null,TimeSpan.FromSeconds(20),()=>{});
        Check(absent.StopReason=="SELECTED_RESPONDER_UNVERIFIED"&&absent.EcuReports.All(x=>x.Report is null),"all selected targets verified before open");
        opened.Clear();
        var mismatch=ObdJ1979CanNetwork.Scan(both,[0x7E8,0x7E9],pair=>{
            opened.Add(pair.ResponseId);return new Physical("1FA6P8TH0L5100000","0123");
        },Vin,TimeSpan.FromSeconds(20),()=>{});
        Check(mismatch.StopReason=="VIN_MISMATCH"&&opened.SequenceEqual(new[]{0x7E8}),"mismatch stops later targets");
        opened.Clear();
        bool contextWithdrawn=false;
        var retired=ObdJ1979CanNetwork.Scan(both,[0x7E8,0x7E9],pair=>{
            opened.Add(pair.ResponseId);
            return new Physical(Vin,"0123"){OnDispose=()=>contextWithdrawn=true};
        },Vin,TimeSpan.FromSeconds(20),()=>{
            if(contextWithdrawn)throw new OperationCanceledException();
        });
        Check(!retired.Completed&&retired.StopReason=="CANCELLED"&&opened.SequenceEqual(new[]{0x7E8}),
            "context retired on close stops network");
        Check(retired.EcuReports[0].Report is {Completed:false,StopReason:"CANCELLED"} retained&&
            retained.Steps.Count>1&&retired.EcuReports[1].Report is null,
            "accepted prefix retained after cancellation on close");
        var args=new[]{"--j1979-network","--adapter-index","0","--protocol","33","--source","7E8","--source","7E9",
            "--confirm-functional-pid00","--confirm-physical-channels","--output","new.json"};
        Check(ObdJ1979CanNetworkCli.Parse(args).Sources.SequenceEqual(new uint[]{0x7E8,0x7E9}),"CLI multiple sources");
        bool rejected=false;
        try{ObdJ1979CanNetworkCli.Parse([..args,"--source","7E8"]);}catch(ArgumentException){rejected=true;}
        Check(rejected,"duplicate source rejected");
        rejected=false;
        try{ObdJ1979CanNetworkCli.Parse(args.Where(x=>x!="--confirm-physical-channels").ToArray());}
        catch(ArgumentException){rejected=true;}
        Check(rejected,"physical confirmation required");
        return count;
    }
}
