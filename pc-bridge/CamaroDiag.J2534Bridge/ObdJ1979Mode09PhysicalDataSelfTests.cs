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
        internal int FlowControls;
        public Task SendAsync(IsoTpCanFdSession.CanFrame frame,CancellationToken token)
        {
            token.ThrowIfCancellationRequested();
            if(frame.Id!=0x7E0 || frame.IsFd || frame.Data.Length!=8)
                throw new InvalidOperationException("Unexpected physical CAN target.");
            if(frame.Data[0]==0x30)
            {
                FlowControls++;
                return Task.CompletedTask;
            }
            if(frame.Data[0]!=2 || frame.Data[1]!=9)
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
        internal void ReplySegmented(byte[] app)
        {
            if (app.Length is < 8 or > 4095)
                throw new ArgumentException("Expected a bounded ISO-TP multiframe response.");
            var first=new byte[8];
            first[0]=(byte)(0x10|((app.Length>>8)&15));
            first[1]=(byte)app.Length;
            Array.Copy(app,0,first,2,6);
            Frames.Enqueue(new(0x7E8,false,first));
            var offset=6;
            var sequence=1;
            while(offset<app.Length)
            {
                var next=Enumerable.Repeat((byte)0xCC,8).ToArray();
                next[0]=(byte)(0x20|(sequence&15));
                var amount=Math.Min(7,app.Length-offset);
                Array.Copy(app,offset,next,1,amount);
                Frames.Enqueue(new(0x7E8,false,next));
                offset+=amount;
                sequence++;
            }
        }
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
        var expectedTypes=new byte[]{0x02,0x04,0x06,0x08,0x0A,0x0B,0x0D,0x0F,0x10,0x11,0x12,0x14};
        for(var index=0;index<expectedTypes.Length;index++)
            Check(BridgeDesktopForm.Mode09InfoTypeFromIndex(index)==expectedTypes[index],
                "all twelve displayed Mode 09 data types are operable in the GUI.");
        Check(BridgeDesktopForm.Mode09InfoTypeFromIndex(-1) is null &&
            BridgeDesktopForm.Mode09InfoTypeFromIndex(expectedTypes.Length) is null,
            "invalid Mode 09 GUI selections never trigger an ECU request.");
        var resources = new System.Resources.ResourceManager(
            "CamaroDiag.J2534Bridge.BridgeJ1979Recipe",
            typeof(ObdJ1979Mode09PhysicalDataSelfTests).Assembly);
        foreach (var key in new[] {"Mode09DataRun", "Mode09DataReview",
            "Mode09DataReviewSaved", "Mode09DataReviewFailed",
            "Mode09DataSaved", "Mode09DataType02", "Mode09DataType04",
            "Mode09DataType06", "Mode09DataType08",
            "Mode09DataType0A", "Mode09DataType0B",
            "Mode09DataType0D", "Mode09DataType0F", "Mode09DataType10", "Mode09DataType11", "Mode09DataType12", "Mode09DataType14"})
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
        foreach (var advertisedType in new[]
            {"02","04","06","08","0A","0B","0D","0F","10","11","12","14"})
        {
            var candidate=ObdJ1979Mode09PhysicalData.Parse(
                cli.Select(value=>value=="06"?advertisedType:value).ToArray());
            Check(candidate.InfoType==Convert.ToByte(advertisedType,16),
                "Each supported extended Mode 09 InfoType is parsed explicitly.");
        }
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
            cli.Select(v=>v=="06"?"05":v).ToArray()),
            "Unsupported identification InfoType 05 is refused before hardware access.");
        var link=new FakeLink();
        link.Reply(0x49,0x00,0x04,0x00,0x00,0x00);
        link.Reply(0x49,0x06,0x01,0x01,0x23,0x45,0x67);
        var settings=new IsoTpCanFdSession.Settings(0x7E0,0x7E8,8,false);
        var capture=ObdJ1979Mode09PhysicalData.ReadAsync(link,settings,6,
            TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        Check(link.Requests.SequenceEqual(["0900","0906"]) &&
            capture.Data.Values.SequenceEqual(["01234567"]) &&
            capture.Availability.SupportedInfoTypes.SequenceEqual(new byte[]{6}),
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
        foreach(var pair in new (byte Type,string Label)[]{
            (4,new string(' ',16)),(10,"    -"+new string('X',15)),
            (10,"A-B1-"+new string(' ',15)),(13,new string(' ',17))}){
            var raw=new byte[]{0x49,pair.Type,1}.Concat(System.Text.Encoding.ASCII.GetBytes(pair.Label)).ToArray();
            var req=$"09{pair.Type:X2}";
            Check(ObdJ1979Mode09DataCli.Decode(req,Convert.ToHexString(raw)).Values.Count==1,
                "Historical blank identification remains readable.");
            var blank=new FakeLink();
            var bitmap=new byte[]{0x49,0,0,0,0,0};
            var bit=pair.Type-1;
            bitmap[2+bit/8]=(byte)(0x80>>(bit%8));
            blank.Reply(bitmap);blank.ReplySegmented(raw);
            Reject<InvalidDataException>(()=>ObdJ1979Mode09PhysicalData.ReadAsync(blank,settings,pair.Type,
                TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult(),
                "Blank identification is not a successful live read.");
            Check(blank.Requests.SequenceEqual(["0900",req]),"No additional request after invalid identification.");
        }
        var extendedCli=ObdJ1979Mode09PhysicalData.Parse(
            cli.Select(value=>value=="06"?"08":value).ToArray());
        Check(extendedCli.InfoType==8, "Mode 09 InfoType 08 is selectable only as read-only data.");
        var segmented=new FakeLink();
        segmented.Reply(0x49,0,0x01,0,0,0);
        var spark=new byte[35];
        spark[0]=0x49; spark[1]=8; spark[2]=16;
        spark[4]=10; spark[6]=20; spark[8]=3; spark[10]=6;
        segmented.ReplySegmented(spark);
        var extendedCapture=ObdJ1979Mode09PhysicalData.ReadAsync(
            segmented,settings,8,TimeSpan.FromSeconds(2),CancellationToken.None)
            .GetAwaiter().GetResult();
        Check(segmented.Requests.SequenceEqual(["0900","0908"]) &&
            segmented.FlowControls==1 &&
            extendedCapture.Data.Values.Count==9 &&
            extendedCapture.Data.Values[2]=="catalyst-bank-1=3/6",
            "Extended 35-byte IPT records require one correlated ISO-TP FC and no extra request.");
        using(var observed=JsonDocument.Parse(ObdJ1979Mode09PhysicalData.Encode(
            extendedCapture,settings,500000,"SIMULATED_J2534")))
        {
            Check(observed.RootElement.GetProperty("info_type").GetInt32()==8 &&
                observed.RootElement.GetProperty("values").GetArrayLength()==9 &&
                observed.RootElement.GetProperty("availability")
                    .GetProperty("supported_info_types")[0].GetInt32()==8,
                "Mode 09 multiframe records retain the selected ECU availability transcript.");
        }
        var fullCalid=new FakeLink();
        fullCalid.Reply(0x49,0,0x10,0,0,0);
        fullCalid.ReplySegmented(new byte[]{0x49,4,255}
            .Concat(Enumerable.Repeat((byte)'A',255*16)).ToArray());
        var full=ObdJ1979Mode09PhysicalData.ReadAsync(fullCalid,settings,4,
            TimeSpan.FromSeconds(10),CancellationToken.None).GetAwaiter().GetResult();
        Check(fullCalid.Requests.SequenceEqual(["0900","0904"])&&
            full.Data.Values.SequenceEqual(Enumerable.Repeat(new string('A',16),255)),
            "Full count CALID response with wrapping ISO-TP sequence numbers.");
        Check(ObdJ1979Mode09PhysicalData.Encode(full,settings,500000,"SIMULATED_J2534").Length<64*1024,
            "Full count physical report remains bounded.");
        var blankLast=ObdJ1979Mode09DataCli.Decode("0904",
            full.Data.ResponseHex[..^32]+string.Concat(Enumerable.Repeat("20",16)));
        Reject<InvalidDataException>(()=>ObdJ1979Mode09PhysicalData.Encode(
            full with { Data=blankLast },settings,500000,"SIMULATED_J2534"),
            "A historically decodable blank CALID cannot become a new selected physical report.");
        var alphaCvn=ObdJ1979Mode09DataCli.Decode("0906","490601ABCDEF01");
        Reject<InvalidDataException>(()=>ObdJ1979Mode09PhysicalData.Encode(
            capture with { Data=alphaCvn with { ResponseHex=alphaCvn.ResponseHex.ToLowerInvariant() } },
            settings,500000,"SIMULATED_J2534"),
            "A noncanonical raw response cannot become a new selected physical report.");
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
        var allArgs=cli.Where((_,i)=>i!=11&&i!=12).ToArray();
        allArgs[0]=ObdJ1979Mode09PhysicalData.CampaignCommand;
        Reject<ArgumentException>(()=>ObdJ1979Mode09PhysicalData.Parse(allArgs),"campaign requires consent");
        Check(ObdJ1979Mode09PhysicalData.Parse(allArgs.Concat(new[]{"--confirm-physical-channel","yes"}).ToArray()).All,
            "explicit campaign accepted");
        var multi=new FakeLink();multi.Reply(0x49,0,0xC4,0,0,0);
        multi.ReplySegmented(new byte[]{0x49,2,1}.Concat(System.Text.Encoding.ASCII.GetBytes("1G1FA1RXXR0123456")).ToArray());
        multi.Reply(0x49,6,1,1,0x23,0x45,0x67);
        var all=ObdJ1979Mode09PhysicalData.CampaignAsync(multi,settings,TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        Check(multi.Requests.SequenceEqual(["0900","0902","0906"])&&all.Observations.Select(x=>x.InfoType).SequenceEqual(new byte[]{2,6}),
            "one inventory and only implemented advertised types in order");
        var allReport=ObdJ1979Mode09PhysicalData.EncodeCampaign(all,settings,500000,"SIMULATED");
        using(var review=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(allReport)))
            Check(review.RootElement.GetProperty("unimplemented_info_types")[0].GetInt32()==1,"unknown advertised type retained without transmission");
        // Same eight-page synthetic inventory as Linux; the unknown
        // IDs remain explicit gaps, not extra commands or decoded values.
        var high=new FakeLink();
        string[] pages=["490044001241","492000800001","494080000021","496080000401",
            "498000000201","49A000020005","49C000000001","49E000000002"];
        foreach(var page in pages)high.Reply(Convert.FromHexString(page));
        high.ReplySegmented(new byte[]{0x49,2,1}.Concat(
            System.Text.Encoding.ASCII.GetBytes("1G1FA1RXXR0123456")).ToArray());
        high.Reply(0x49,6,1,1,0x23,0x45,0x67);
        high.Reply(0x49,0x14,1,0,123);
        var highCampaign=ObdJ1979Mode09PhysicalData.CampaignAsync(high,settings,
            TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        Check(high.Requests.SequenceEqual(Enumerable.Range(0,8).Select(i=>$"09{i*32:X2}")
             .Concat(new[]{"0902","0906","0914"})),"No request for an unknown advertised high InfoType");
        var highReport=ObdJ1979Mode09PhysicalData.EncodeCampaign(highCampaign,settings,500000,"SIMULATED");
        using(var proof=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(highReport))){
            Check(proof.RootElement.GetProperty("unimplemented_info_types").EnumerateArray()
                .Select(x=>x.GetInt32()).SequenceEqual(new[]{23,26,41,65,91,97,118,151,175,190,255}),
                "All high advertised IDs are retained independently of decoded data");
            Check(proof.RootElement.GetProperty("observed_info_types").EnumerateArray()
                .Select(x=>x.GetInt32()).SequenceEqual(new[]{2,6,20}),"VIN, CVN and EVAP distance are decoded");
        }
        using(var v4=JsonDocument.Parse(highReport))
            Check(v4.RootElement.GetProperty("schema").GetString()==ObdJ1979Mode09PhysicalData.CampaignSchemaV4,
                "EVAP selects the v4 catalogue");
        using(var extracted=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(highReport,0x14)))
            Check(extracted.RootElement.GetProperty("values")[0].GetString()=="123 km","EVAP extraction preserves distance");
        var evapRefused=new FakeLink();
        evapRefused.Reply(0x49,0,0,0,0x10,0);
        evapRefused.Reply(0x7F,9,0x22);
        var ev=ObdJ1979Mode09PhysicalData.CampaignAsync(evapRefused,settings,TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
        var evBytes=ObdJ1979Mode09PhysicalData.EncodeCampaign(ev,settings,500000,"SIMULATED");
        using(var refusedV4=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(evBytes)))
            Check(refusedV4.RootElement.GetProperty("refused_info_types")[0].GetInt32()==20,"EVAP refusal remains distinct");
        foreach(var nrc in new byte[]{0x11,0x12,0x22,0x31,0x33}){
            var refusal=new FakeLink();refusal.Reply(0x49,0,0xC4,0,0,0);
            refusal.ReplySegmented(new byte[]{0x49,2,1}.Concat(System.Text.Encoding.ASCII.GetBytes("1G1FA1RXXR0123456")).ToArray());
            refusal.Reply(0x7F,9,nrc);
            var partial=ObdJ1979Mode09PhysicalData.CampaignAsync(refusal,settings,TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
            Check(refusal.Requests.SequenceEqual(["0900","0902","0906"])&&partial.Observations.Count==2&&
                partial.Observations[1].Values.Count==0,"terminal refusal retained without retry");
            var bytes=ObdJ1979Mode09PhysicalData.EncodeCampaign(partial,settings,500000,"SIMULATED");
            using var doc=JsonDocument.Parse(bytes);
            Check(doc.RootElement.GetProperty("schema").GetString()==ObdJ1979Mode09PhysicalData.CampaignSchemaV3&&
                doc.RootElement.GetProperty("observed_count").GetInt32()==1,"partial schema distinguishes successful data");
            using var proof=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(bytes));
            Check(proof.RootElement.GetProperty("refused_info_types")[0].GetInt32()==6&&
                proof.RootElement.GetProperty("observed_info_types")[0].GetInt32()==2,"replay distinguishes refused type");
            _=ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(bytes,2);
            Reject<InvalidDataException>(()=>ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(bytes,6),"refusal cannot be extracted as positive data");
        }
        // A refusal is not a campaign stop: the next advertised type is
        // independently queried once. Even an all-refused campaign has no values.
        foreach(bool allRefused in new[]{false,true}){
            var early=new FakeLink();early.Reply(0x49,0,0x44,0,0,0);
            early.Reply(0x7F,9,0x22);
            if(allRefused)early.Reply(0x7F,9,0x31);
            else early.Reply(0x49,6,1,1,0x23,0x45,0x67);
            var partial=ObdJ1979Mode09PhysicalData.CampaignAsync(early,settings,TimeSpan.FromSeconds(2),CancellationToken.None).GetAwaiter().GetResult();
            Check(early.Requests.SequenceEqual(["0900","0902","0906"]),"Refusal does not stop subsequent advertised read");
            var bytes=ObdJ1979Mode09PhysicalData.EncodeCampaign(partial,settings,500000,"SIMULATED");
            using var proof=JsonDocument.Parse(ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(bytes));
            Check(proof.RootElement.GetProperty("observed_info_types").GetArrayLength()==(allRefused?0:1)&&
                proof.RootElement.GetProperty("refused_info_types").GetArrayLength()==(allRefused?2:1),"Refused and positive partition");
            if(!allRefused)_=ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(bytes,6);
        }
        return checks;
    }
}
