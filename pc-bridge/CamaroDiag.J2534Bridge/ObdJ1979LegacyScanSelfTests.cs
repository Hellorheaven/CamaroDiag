namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979LegacyScanSelfTests
{
    private sealed class PythonSerialFixture(int protocol):ObdJ1979LegacyDiscovery.IElmSerialWire
    {
        internal readonly List<string> Sent=[];
        internal int ResetCount,CloseCount;
        internal long Now;
        internal bool ShortWrite;
        internal string? ResponseOverride;
        private readonly Queue<byte> input=new();
        public void ResetInput(){ResetCount++;input.Clear();}
        public int Write(byte[] bytes,int timeoutMs){
            if(timeoutMs is <1 or >1000)throw new Exception("Invalid write budget");
            string cmd=System.Text.Encoding.ASCII.GetString(bytes);
            if(!cmd.EndsWith("\r"))throw new Exception("Missing ELM delimiter");
            string request=cmd[..^1];Sent.Add(request);
            if(ShortWrite)return bytes.Length-1;
            string reply=ResponseOverride??(request switch{
                "ATZ"=>"ELM327 v1.5\r>","ATDPN"=>$"{protocol}\r>","0100"=>"41 00 80 00 00 00\r>",
                _=>request+"\rOK\r>"});
            foreach(byte b in System.Text.Encoding.ASCII.GetBytes(reply))input.Enqueue(b);
            return bytes.Length;
        }
        public int ReadByte(int timeoutMs){
            if(timeoutMs is <1 or >100)throw new Exception("Invalid read budget");
            if(input.Count==0){Now+=timeoutMs;return -1;}
            return input.Dequeue();
        }
        public void Dispose()=>CloseCount++;
    }

    internal static int Run()
    {
        int checks = 0;
        void Check(bool value, string label)
        {
            checks++;
            if (!value) throw new InvalidOperationException("Legacy J1979: " + label);
        }
        void Reject(Action action, string label)
        {
            try { action(); }
            catch (Exception error) when (error is ArgumentException or InvalidDataException)
            { checks++; return; }
            throw new InvalidOperationException("Expected rejection: " + label);
        }
        {
            string folder=Path.Combine(Path.GetTempPath(),"python-elm-cli-"+Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(folder);
            try{
                string output=Path.Combine(folder,"discovery.json");
                string[] args=["--port","COM7","--protocol","2","--output",output,
                    "--source","discover","--budget","1.25","--confirm-dedicated-adapter"];
                var options=ObdJ1979LegacyCli.ParseElm(args);
                Check(ObdJ1979LegacyCli.UsesElm([ObdJ1979LegacyCli.Command,..args])&&
                    !ObdJ1979LegacyCli.UsesElm([ObdJ1979LegacyCli.Command,"--adapter-index","0"]),
                    "serial and J2534 command routes are distinct");
                var aliasArgs=args.Select(x=>x=="--budget"?"--budget-ms":x=="1.25"?"1250":
                    x=="--confirm-dedicated-adapter"?"--confirm-physical-channel":x).ToArray();
                Check(ObdJ1979LegacyCli.ParseElm(aliasArgs)==options,"Linux legacy option aliases");
                Reject(()=>ObdJ1979LegacyCli.ParseElm([..args,"--budget-ms","1250"]),"ambiguous budget");
                Reject(()=>ObdJ1979LegacyCli.ParseElm([..args,"--confirm-physical-channel"]),"ambiguous confirmation");
                Reject(()=>ObdJ1979LegacyCli.ParseElm([..args,"--adapter-index","0"]),"mixed transport rejected");
                Check(options is {Port:"COM7",Baud:38400,Protocol:2,BudgetMs:1250,Discovery:true,Headered:true},
                    "Python legacy CLI option parity");
                Reject(()=>ObdJ1979LegacyCli.ParseElm([..args,"--vin","1G1FA1RXXR0123456"]),
                    "discovery cannot assert VIN");
                Reject(()=>ObdJ1979LegacyCli.ParseElm([..args,"--budget","2"]),"duplicate budget");
                Reject(()=>ObdJ1979LegacyCli.ParseElm(args.Where(x=>x!="--confirm-dedicated-adapter").ToArray()),
                    "dedicated adapter confirmation required");
                Reject(()=>ObdJ1979LegacyCli.ParseElm(args.Select(x=>x=="1.25"?"NaN":x).ToArray()),"finite budget");
                Reject(()=>ObdJ1979LegacyCli.ParseElm(args.Select(x=>x=="discover"?"F1":x).ToArray()),"tester source rejected");
                var wire=new PythonSerialFixture(2);
                int opens=0;
                ObdJ1979LegacyDiscovery.ElmSerialSession Open(ObdJ1979LegacyCli.ElmOptions o){
                    opens++;
                    Check(File.Exists(o.Output),"output reserved before serial open");
                    return new(wire,o.Protocol,o.Baud,o.Headered,()=>wire.Now);
                }
                // The fixture answers headerless PID00; headered discovery must
                // preserve that failure rather than inventing a responder.
                var receipt=ObdJ1979LegacyCli.ExecuteElm(options,Open,CancellationToken.None);
                Check(Equals(receipt["completed"],false)&&opens==1&&wire.CloseCount==1,
                    "invalid headered response produces incomplete receipt");
                using(var json=System.Text.Json.JsonDocument.Parse(File.ReadAllText(output))){
                    var root=json.RootElement;
                    Check(root.GetProperty("schema").GetString()=="camarodiag-functional-j1979-legacy-discovery-v1"&&
                        root.GetProperty("transport").GetString()=="ELM_SERIAL_LEGACY_HEADERED"&&
                        !root.GetProperty("physical_vehicle_verified").GetBoolean(),
                        "native legacy discovery report contract");
                    Check(root.GetProperty("steps").GetArrayLength()==1&&root.GetProperty("responders").GetArrayLength()==0,
                        "no fabricated ELM response header");
                }
                byte[] previous=File.ReadAllBytes(output);
                bool collision=false;
                try{ObdJ1979LegacyCli.ExecuteElm(options,Open,CancellationToken.None);}
                catch(IOException){collision=true;}
                Check(collision&&opens==1&&File.ReadAllBytes(output).SequenceEqual(previous),
                    "exclusive output admission before adapter open");
                var anonymous=options with{Discovery=false,Output=Path.Combine(folder,"anonymous.json")};
                var secondWire=new PythonSerialFixture(2);
                var report=ObdJ1979LegacyCli.ExecuteElm(anonymous,o=>new(secondWire,o.Protocol,o.Baud,o.Headered,
                    ()=>secondWire.Now),CancellationToken.None);
                using(var json=System.Text.Json.JsonDocument.Parse(File.ReadAllText(anonymous.Output))){
                    var root=json.RootElement;
                    Check(root.GetProperty("scope").GetString()=="FUNCTIONAL_ANONYMOUS"&&
                        root.GetProperty("observed_vin").ValueKind==System.Text.Json.JsonValueKind.Null&&
                        root.GetProperty("selected_response_source").ValueKind==System.Text.Json.JsonValueKind.Null,
                        "anonymous report remains unattributed");
                    Check(root.GetProperty("inventory")[0].GetProperty("advertised_ids")[0].GetInt32()==1,
                        "PID inventory exports numeric JSON values rather than binary data");
                }
                var wrongScope=options with{Output=Path.Combine(folder,"wrong-scope.json")};
                var wrongWire=new PythonSerialFixture(1);
                var rejectedScope=ObdJ1979LegacyCli.ExecuteElm(wrongScope,
                    _=>new(wrongWire,1,wrongScope.Baud,true,()=>wrongWire.Now),CancellationToken.None);
                Check(Equals(rejectedScope["completed"],false)&&wrongWire.Sent.Count==0&&wrongWire.CloseCount==1,
                    "opened adapter scope mismatch rejected before reset or TX");
                var failed=options with{Output=Path.Combine(folder,"failed.json")};
                var error=ObdJ1979LegacyCli.ExecuteElm(failed,_=>throw new IOException("port offline"),CancellationToken.None);
                Check(Equals(error["completed"],false)&&Equals(error["transport_error"],"IOException"),
                    "transport initialization failure retained in report");
                var cancelled=options with{Output=Path.Combine(folder,"cancelled.json")};
                var cancelledReceipt=ObdJ1979LegacyCli.ExecuteElm(cancelled,_=>throw new Exception("unexpected open"),
                    new CancellationToken(true));
                Check(Equals(cancelledReceipt["cancelled"],true)&&Equals(cancelledReceipt["stop_reason"],"CANCELLED"),
                    "cancellation before open still creates incomplete receipt");
            }finally{Directory.Delete(folder,true);}
        }
        for(int protocol=1;protocol<=5;protocol++){
            string Elm(byte source,params byte[] payload){
                byte[] data=protocol>=4?[(byte)(0x80|payload.Length),0xF1,source,..payload]:
                    [(byte)(protocol==1?0x41:0x48),0x6B,source,..payload];
                return Convert.ToHexString(data)+ObdJ1979LegacyDiscovery.ElmChecksum(protocol,data).ToString("X2");
            }
            string good=Elm(0x10,0x41,0,0x80,0,0,1);
            string duplicate=Elm(0x11,0x41,0,0,0,0,0);
            string negative=Elm(0x12,0x7F,1,0x11);
            string pending=Elm(0x13,0x7F,1,0x78);
            var frames=ObdJ1979LegacyDiscovery.DecodeElmFrames(protocol,"0100",
                string.Join("\n",new[]{good,duplicate,duplicate,negative,pending}));
            var sources=ObdJ1979LegacyDiscovery.ClassifyElmPid00(frames);
            Check(sources.Select(s=>s.Status).SequenceEqual(new[]{"PASSED","FAILED","NOT_TESTED","FAILED"}),
                "Python ELM discovery classification");
            Check(sources[0].SupportedPids!.SequenceEqual(new[]{1})&&sources[0].HasNextPage==true,
                "PID00 bitmap excludes continuation");
            Check(sources[1].Frames.Count==2&&sources[2].Detail=="NRC_11","duplicate and NRC evidence");
            int calls=0,confirmations=0;
            long now=0;
            var discovery=ObdJ1979LegacyDiscovery.DiscoverElm(protocol,(req,timeout)=>{
                Check(req=="0100"&&timeout==4000,"one discovery request");calls++;return good;
            },()=>{confirmations++;return protocol;},clock:()=>now);
            Check(discovery.Completed&&calls==1&&confirmations==1&&discovery.ObservedProtocol==protocol,
                "Python discovery success");
            Check(discovery.StepStatus=="PASSED"&&!discovery.WholeVehicleCoverageVerified&&discovery.ObservedVin is null,
                "discovery claims bounded");
            var late=ObdJ1979LegacyDiscovery.DiscoverElm(protocol,(_,timeout)=>{now+=timeout;return good;},
                ()=>throw new Exception("Late response must not confirm protocol"),200,()=>now);
            Check(late.StopReason=="BUDGET_EXHAUSTED"&&late.Frames.Count==0&&late.ObservedProtocol is null,
                "Python discovery late response");
            var empty=ObdJ1979LegacyDiscovery.DiscoverElm(protocol,(_,_)=>"NO DATA",
                ()=>throw new Exception("No response must not confirm protocol"),clock:()=>now);
            Check(empty.StopReason=="NO_RESPONSE"&&empty.StepStatus=="NOT_TESTED","empty response");
            var conflict=ObdJ1979LegacyDiscovery.DiscoverElm(protocol,(_,_)=>good+"\n"+good,
                ()=>protocol,clock:()=>now);
            Check(conflict.StopReason=="NO_VERIFIED_SOURCE"&&conflict.Responders[0].Frames.Count==2,"duplicate response");
            var mismatch=ObdJ1979LegacyDiscovery.DiscoverElm(protocol,(_,_)=>good,()=>0,clock:()=>now);
            Check(mismatch.StopReason=="PROTOCOL_MISMATCH"&&mismatch.Responders.Count==0,"protocol mismatch");
            string corrupted=good[..^2]+(good.EndsWith("00")?"01":"00");
            Reject(()=>ObdJ1979LegacyDiscovery.DecodeElmFrames(protocol,"0100",corrupted),"checksum mismatch");
        }
        for(int variant=1;variant<=5;variant++){
            const string anonymousVin="1G1FA1RXXR0123456";
            var sent=new List<string>();
            var reply=new Dictionary<string,string>{
                ["0100"]="410008000000\n410000100000",
                ["0105"]="41055A\n410564",["010C"]="410C0FA0\n410C1AF8",
                ["03"]="43030100000000\n43420700000000",["07"]="47000000000000",
                ["020200"]="4202000000\n4202000301",
                ["020000"]="42000008000000",["020500"]="42050050",
                ["0600"]="4600FF80000000",["0601"]="46018100010002",
                ["08000000000000"]="48000080000000",["0900"]="490001C0000000",
                ["0901"]="490105"};
            byte[] vinBytes=[0,0,0,..System.Text.Encoding.ASCII.GetBytes(anonymousVin)];
            reply["0902"]=string.Join("\n",vinBytes.Chunk(4).Select((chunk,index)=>
                Convert.ToHexString((byte[])[0x49,2,(byte)(index+1),..chunk])));
            var anonymous=ObdJ1979LegacyScan.RunAnonymous(variant,(req,_)=>{
                sent.Add(req);Check(ObdLegacyJ2534Transport.AllowsRead(Convert.FromHexString(req)),"anonymous read-only");
                return reply.GetValueOrDefault(req,"NO DATA");
            },_=>variant,()=>{});
            Check(anonymous.Completed&&anonymous.ObservedProtocol==variant,"anonymous completed");
            Check(anonymous.AnonymousVinCandidate==anonymousVin&&anonymous.ObservedVin is null&&
                anonymous.SelectedResponseSource is null&&anonymous.Readiness is null,"anonymous VIN not attributed");
            Check(sent.Take(6).SequenceEqual(new[]{"0100","03","07","0A","0105","010C"})&&
                sent.TakeLast(3).SequenceEqual(new[]{"0900","0901","0902"}),"Python anonymous request order");
            var codes=anonymous.DtcModes[0].AnonymousRecords!;
            Check(codes.Count==2&&codes[0].SequenceEqual(new[]{"P0301"})&&codes[1].SequenceEqual(new[]{"C0207"}),
                "no DTC merge across anonymous responses");
            Check(anonymous.Measurements.Select(m=>m.Value.Number).SequenceEqual(new[]{50.0,60.0,1000.0,1726.0,40.0}),
                "anonymous scalar parity");
            Check(anonymous.Measurements.Select(m=>m.ResponseIndex).SequenceEqual(new[]{0,1,0,1,0}),
                "anonymous per-response indices");
            Check(anonymous.FreezeTriggers!.Select(f=>f.Value.Present).SequenceEqual(new[]{false,true}),
                "independent freeze triggers");
            Check(anonymous.LegacyMonitorResults.Count==1&&anonymous.AdvertisedControlTests.SequenceEqual(new byte[]{1}),
                "monitor and control inventory");
            Check(!anonymous.WholeVehicleCoverageVerified&&!sent.Contains("04")&&!sent.Contains("08010000000000"),
                "anonymous no mutation or identity claim");
        }
        for(int variant=1;variant<=5;variant++)foreach(int kind in new[]{0,1,2,3}){
            var requests=new List<string>();
            var controls=ObdJ1979LegacyScan.RunAnonymous(variant,(req,_)=>{
                requests.Add(req);
                return req switch{
                    "0100"=>"410000000000",
                    "08000000000000"=>kind==0?"48000080000001\n48000040000000":
                        kind==3?"48000080000000\n48000040000000":"48000080000001",
                    "08200000000000"=>kind==1?"48200080000000\n48200040000000":"48200080000000",
                    _=>"NO DATA"
                };
            },_=>variant,()=>{});
            var inventory=controls.Inventory.Single(i=>i.Mode==8);
            Check(inventory.State==(kind is 0 or 1?"PARTIAL":"COMPLETE"),"anonymous control chain state");
            Check(requests.Contains("08200000000000")== (kind is 1 or 2),"only follow unique anonymous page");
            Check(controls.AdvertisedControlTests.SequenceEqual(kind switch{
                0 or 3=>new byte[]{1,2},1=>new byte[]{1},_=>new byte[]{1,33}
            }),"no unidentified control continuation union");
            if(kind==1)Check(controls.Steps.Single(s=>s.RequestHex=="08200000000000") is
                {Status:"FAILED",RecordsHex.Count:0},"ambiguous control page rejected");
        }
        var mixedAnonymous=ObdJ1979LegacyScan.RunAnonymous(2,(req,_)=>req switch{
            "0100"=>"410008000000","0105"=>"41055A\n410D20",_=>"NO DATA"
        },_=>2,()=>{});
        Check(mixedAnonymous.Measurements.Count==0&&mixedAnonymous.Steps.Single(s=>s.RequestHex=="0105").Status=="FAILED",
            "no partial mixed anonymous measurement");
        var emptyAnonymous=ObdJ1979LegacyScan.RunAnonymous(2,(_,_)=>"NO DATA",
            _=>throw new Exception("Protocol probe after empty PID00"),()=>{});
        Check(emptyAnonymous.StopReason=="NO_POSITIVE_PID00"&&emptyAnonymous.Steps.Count==1,"empty anonymous abort");
        for(int protocol=1;protocol<=5;protocol++)foreach(bool headered in new[]{false,true}){
            var wire=new PythonSerialFixture(protocol);
            using var session=new ObdJ1979LegacyDiscovery.ElmSerialSession(wire,protocol,38400,headered,()=>wire.Now);
            session.Configure();
            var config=new List<string>{"ATZ","ATE0","ATL0","ATS1",headered?"ATH1":"ATH0",$"ATSP{protocol}"};
            if(headered)config.Add("ATSH"+(protocol switch{1=>"616AF1",4 or 5=>"C033F1",_=>"686AF1"}));
            Check(wire.Sent.SequenceEqual(config)&&wire.ResetCount==1,"Python serial configuration");
            Check(session.Exchange("0100",1000)=="41 00 80 00 00 00\r"&&session.ObservedProtocol()==protocol,
                "Python serial exchange and fixed protocol");
            int count=wire.Sent.Count;
            Reject(()=>session.Exchange("04",1000),"serial read-only admission");
            Check(wire.Sent.Count==count,"no rejected write");
            session.Dispose();session.Dispose();
            Check(wire.CloseCount==1,"single serial close");
        }
        {
            var wire=new PythonSerialFixture(2);
            using var session=new ObdJ1979LegacyDiscovery.ElmSerialSession(wire,2,9600,clock:()=>wire.Now);
            session.Configure();wire.ShortWrite=true;
            bool failed=false;
            try{session.Exchange("0100",100);}catch(IOException){failed=true;}
            Check(failed,"partial serial write rejected");
            int count=wire.Sent.Count;
            Reject(()=>session.Exchange("0100",100),"retired session");
            Check(wire.Sent.Count==count,"no serial retry");
        }
        {
            var wire=new PythonSerialFixture(2);
            using var session=new ObdJ1979LegacyDiscovery.ElmSerialSession(wire,2,115200,clock:()=>wire.Now);
            session.Configure();wire.ResponseOverride="410080000000";
            bool failed=false;
            try{session.Exchange("0100",200);}catch(IOException){failed=true;}
            Check(failed&&wire.Now==200,"missing serial prompt retires session");
        }
        {
            var wire=new PythonSerialFixture(2){ResponseOverride="UNKNOWN>"};
            using var session=new ObdJ1979LegacyDiscovery.ElmSerialSession(wire,2,38400,clock:()=>wire.Now);
            Reject(()=>session.Configure(),"unrecognized adapter");
            Check(wire.CloseCount==1,"configuration error closes link");
        }
        for(int variant=1;variant<=5;variant++){
            const string selectedVin="1G1FA1RXXR0123456";
            string Frame(byte source,byte[] payload){
                byte[] data=variant>=4?[(byte)(0x80|payload.Length),0xF1,source,..payload]:
                    [(byte)(variant==1?0x41:0x48),0x6B,source,..payload];
                return Convert.ToHexString(data)+ObdJ1979LegacyDiscovery.ElmChecksum(variant,data).ToString("X2");
            }
            var sent=new List<string>();
            int confirms=0;
            var reply=new Dictionary<string,string[]>{
                ["0100"]=["410008000000"],["0105"]=["41055A"],
                ["03"]=["43030100000000"],["07"]=["47000000000000"],["0A"]=["7F0A11"],
                ["020200"]=["4202000000"],["0600"]=["4600FF80000000"],["0601"]=["46018100010002"],
                ["08000000000000"]=["48000080000000"],["0900"]=["490001C0000000"],["0901"]=["490105"]};
            byte[] vinBytes=[0,0,0,..System.Text.Encoding.ASCII.GetBytes(selectedVin)];
            reply["0902"]=vinBytes.Chunk(4).Select((chunk,index)=>
                Convert.ToHexString((byte[])[0x49,2,(byte)(index+1),..chunk])).ToArray();
            string Exchange(string req,int timeout){
                sent.Add(req);
                Check(timeout is >=1 and <=4000,"bounded ELM exchange");
                if(!reply.TryGetValue(req,out var rows))return "NO DATA";
                var frames=rows.Select(row=>Frame(0x10,Convert.FromHexString(row))).ToList();
                if(req=="0100")frames.Insert(0,Frame(0x12,[0x41,0,0x80,0,0,0]));
                if(req=="0105")frames.Add(Frame(0x12,[0x41,5,0xFF]));
                return string.Join("\r",frames);
            }
            var selected=ObdJ1979LegacyScan.RunElmSelected(variant,0x10,Exchange,_=>{
                confirms++;Check(sent.SequenceEqual(new[]{"0100"}),"protocol before identity");
                return variant;
            },()=>{},TimeSpan.FromSeconds(10),selectedVin);
            Check(selected.Completed&&selected.ObservedProtocol==variant&&selected.ExpectedProtocol==variant&&
                confirms==1&&selected.ObservedVin==selectedVin,"selected Python ELM identity and protocol");
            Check(selected.OtherSources.SequenceEqual(new[]{"12"}),"other source retained but not selected");
            Check(selected.Steps[0].ElmFrames?.Count==2&&selected.Steps[0].Responses.Count==0&&
                selected.Steps[0].RawElmResponse is not null,"original ELM frames without invented driver timestamps");
            Check(selected.Measurements.Single().Number==50,"selected coolant value only");
            Check(selected.DtcModes[0].Codes!.SequenceEqual(new[]{"P0301"})&&selected.DtcModes[2].Codes is null,
                "selected DTC evidence");
            Check(selected.LegacyMonitorResults.Count==1&&selected.AdvertisedControlTests.SequenceEqual(new byte[]{1}),
                "selected monitor and control availability");
            Check(!selected.PhysicalVehicleVerified&&!selected.WholeVehicleCoverageVerified,"no physical attribution claim");
            Check(selected.Mode08Availability.Values.All(x=>x=="NOT_ADVERTISED"),
                "TID 02/03 absent in selected legacy inventory");
            reply["08000000000000"]=["480000E0000000"];
            sent.Clear();
            var advertised=ObdJ1979LegacyScan.RunElmSelected(variant,0x10,Exchange,_=>variant,
                ()=>{},TimeSpan.FromSeconds(10),selectedVin);
            Check(advertised.Mode08Availability.Values.All(x=>x=="ADVERTISED"),
                "TID 02 and 03 supported by selected header");
            var duplicated=advertised with {Steps=advertised.Steps.Append(
                advertised.Steps.Single(s=>s.RequestHex=="08000000000000")).ToArray()};
            Check(duplicated.Mode08Availability.Values.All(x=>x=="UNVERIFIED"),
                "Duplicate Mode 08 inventory cannot establish availability");
            Check((advertised with {ObservedProtocol=null}).Mode08Availability.Values.All(x=>x=="UNVERIFIED"),
                "Unverified protocol cannot establish control availability");
            var controlPage=advertised.Steps.Single(s=>s.RequestHex=="08000000000000");
            foreach(string? raw in new string?[]{null,"NO DATA",
                Frame(0x10,[0x48,0,0,0x80,0,0,0]),
                Frame(0x12,[0x48,0,0,0xE0,0,0,0]),
                Frame(0x10,[0x48,0,0,0xE0,0,0,0])+"\r"+Frame(0x10,[0x48,0,0,0xE0,0,0,0])}){
                var tampered=advertised with {Steps=advertised.Steps.Select(s=>s==controlPage?
                    s with {RawElmResponse=raw}:s).ToArray()};
                Check(tampered.Mode08Availability.Values.All(x=>x=="UNVERIFIED"),
                    "Selected Mode 08 projection must match unique raw wire evidence");
            }
            reply["0100"]=["410000180001"];
            reply["0120"]=["412000000001"];
            reply["0140"]=["414000008000"];
            reply["010C"]=["410C0FA0"];
            reply["010D"]=["410D00"];
            reply["0151"]=["415104"];
            var assessed=ObdJ1979LegacyScan.RunElmSelected(variant,0x10,Exchange,_=>variant,
                ()=>{},TimeSpan.FromSeconds(10),selectedVin);
            var dpf=assessed.DpfAssessment;
            Check(dpf.Support=="ADVERTISED"&&dpf.FuelType==4&&dpf.SpeedKmh==0&&dpf.Rpm==1000,
                "Legacy DPF assessment uses selected advertised scalar PIDs");
            Check(!dpf.ActivationAuthorized&&dpf.Regeneration=="UNVERIFIED"&&
                assessed.InducementAssessment.Support=="ADVERTISED"&&!assessed.InducementAssessment.ActivationAuthorized,
                "Read-only assessment cannot qualify OEM action");
            var withoutPage=assessed with {Steps=assessed.Steps.Where(s=>s.RequestHex!="0120").ToArray()};
            Check(withoutPage.DpfAssessment.FuelType is null&&withoutPage.DpfAssessment.Rpm==1000,
                "Missing continuation removes later advertised data");
            var rpmStep=assessed.Steps.Single(s=>s.RequestHex=="010C");
            var repeatedRpm=assessed with {Steps=assessed.Steps.Append(rpmStep).ToArray()};
            Check(repeatedRpm.DpfAssessment.Rpm is null,"Duplicate legacy evidence rejected");
            var wrongRpm=assessed with {Steps=assessed.Steps.Select(s=>s==rpmStep?
                s with {RawElmResponse=Frame(0x10,[0x41,0x0C,0,0])}:s).ToArray()};
            Check(wrongRpm.DpfAssessment.Rpm is null,"Changed raw legacy PID cannot corroborate cached value");
            reply["0100"]=["410008000000"];
            foreach(string req in new[]{"0120","0140","010C","010D","0151"})reply.Remove(req);
            reply["08000000000000"]=["48000080000000"];
            sent.Clear();
            var mismatch=ObdJ1979LegacyScan.RunElmSelected(variant,0x10,Exchange,_=>0,()=>{},TimeSpan.FromSeconds(10));
            Check(mismatch.StopReason=="PROTOCOL_MISMATCH"&&mismatch.ObservedProtocol is null&&sent.Count==1,
                "mismatched fixed protocol prevents subsequent requests");
            var duplicate=ObdJ1979LegacyScan.RunElmSelected(variant,0x10,(req,_)=>{
                var f=Frame(0x10,[0x41,0,0,0,0,0]);return f+"\r"+f;
            },_=>throw new Exception("Protocol check after ambiguous page"),()=>{},TimeSpan.FromSeconds(10));
            Check(!duplicate.Completed&&duplicate.Steps.Count==1&&duplicate.Steps[0].Status=="FAILED",
                "duplicate selected PID00 cannot establish identity");
        }
        usingScope();
        void usingScope()
        {
            const byte source = 0x10;
            var vpw = ObdLegacyJ2534Transport.Variant.Vpw;
            var pwm = ObdLegacyJ2534Transport.Variant.Pwm;
            var slow = ObdLegacyJ2534Transport.Variant.KwpSlow;
            var fast = ObdLegacyJ2534Transport.Variant.KwpFast;
            var iso = ObdLegacyJ2534Transport.Variant.Iso9141;
            Check(ObdLegacyJ2534Transport.Profile(pwm) == (2u, 41600u), "PWM J2534 ID");
            Check(ObdLegacyJ2534Transport.Profile(vpw) == (1u, 10400u), "VPW J2534 ID");
            Check(ObdLegacyJ2534Transport.Profile(iso) == (3u, 10400u), "ISO9141 J2534 ID");
            Check(ObdLegacyJ2534Transport.Profile(slow) == (4u, 10400u) &&
                ObdLegacyJ2534Transport.Profile(fast) == (4u, 10400u), "KWP J2534 ID");
            Check(Convert.ToHexString(ObdLegacyJ2534Transport.FrameRead(pwm, [1, 0])) == "616AF10100", "PWM TX header");
            Check(Convert.ToHexString(ObdLegacyJ2534Transport.FrameRead(vpw, [1, 0])) == "686AF10100", "VPW TX header");
            Check(Convert.ToHexString(ObdLegacyJ2534Transport.FrameRead(iso, [1, 0])) == "686AF10100", "ISO9141 TX header");
            Check(Convert.ToHexString(ObdLegacyJ2534Transport.FrameRead(fast, [1, 0])) == "C233F10100", "KWP functional TX header");
            Reject(() => ObdLegacyJ2534Transport.FrameRead(vpw, [4]), "clear denied in read recipe");
            Reject(() => ObdLegacyJ2534Transport.FrameRead(vpw, [8, 1, 0, 0, 0, 0, 0]), "control denied");
            Reject(() => ObdLegacyJ2534Transport.FrameRead(vpw, [8, 0]), "CAN format denied");
            byte[] vpwResponse = [0x48, 0x6B, source, 0x41, 0, 0x80, 0, 0, 0];
            var frame = new J2534StandardChannel.Frame(1, 0, 100, vpwResponse);
            var packet = ObdLegacyJ2534Transport.Decode(vpw, source, frame);
            Check(packet is not null && packet.Source == source &&
                Convert.ToHexString(packet.Payload) == "410080000000", "exact VPW responder");
            Check(ObdLegacyJ2534Transport.Decode(vpw, 0x11, frame) is null, "other responder rejected");
            Check(ObdLegacyJ2534Transport.Decode(pwm, source, frame) is null, "other protocol rejected");
            Check(ObdLegacyJ2534Transport.Decode(vpw, source, frame with { RxStatus = 1 }) is null, "TX echo rejected");
            var kwp = new J2534StandardChannel.Frame(4, 0, 1, [0x86, 0xF1, source, 0x41, 0, 0x80, 0, 0, 0]);
            Check(ObdLegacyJ2534Transport.Decode(fast, source, kwp)?.Payload.Length == 6, "KWP length and physical response");
            Reject(() => ObdLegacyJ2534Transport.Decode(fast, source, kwp with { Data = [0x87,0xF1,source,0x41,0] }), "KWP invalid length");
            byte[] pwmWithIfr = [0x41,0x6B,source,0x41,0,0x80,0,0,0,0xF1];
            var withIfr = J2534StandardChannel.DecodeReceiveData(2, 0, 2, pwmWithIfr, 10, 9, true);
            var pwmPacket = ObdLegacyJ2534Transport.Decode(pwm, source, withIfr);
            Check(pwmPacket is { InFrameResponseHex: "F1" } && pwmPacket.Payload.Length == 6,
                "PWM IFR never interpreted as payload");
            Reject(() => J2534StandardChannel.DecodeReceiveData(2, 0, 2, pwmWithIfr, 10, 9), "opt-in IFR only");
            Reject(() => J2534StandardChannel.DecodeReceiveData(1, 0, 2, pwmWithIfr, 10, 9, true), "IFR not allowed for VPW");
            Reject(() => J2534StandardChannel.DecodeReceiveData(2, 0, 2, pwmWithIfr, 10, 11, true), "extra offset bounded");

            const string vin = "1G1FA1RXXR0123456";
            byte[] vinBytes = [0,0,0,..System.Text.Encoding.ASCII.GetBytes(vin)];
            byte[][] vinRows = vinBytes.Chunk(4).Select((chunk,i) =>
                (byte[])[0x49, 2, (byte)(i+1), ..chunk]).ToArray();
            var sent = new List<string>();
            var replies = new Dictionary<string, byte[][]>
            {
                ["0100"] = [[0x41,0,0x80,0,0x20,0]],
                ["0900"] = [[0x49,0,1,0xC0,0,0,0]],
                ["0901"] = [[0x49,1,5]], ["0902"] = vinRows,
                ["03"] = [[0x43,1,0x23,0,0,0,0]], ["07"] = [[0x47,0,0,0,0,0,0]],
                ["0A"] = [], ["0101"] = [[0x41,1,0,0,0,0]], ["0113"] = [[0x41,0x13,1]],
                ["020200"] = [[0x42,2,0,0,0]], ["050001"] = [[0x45,0,1,0x80,0,0,0]],
                ["050101"] = [[0x45,1,1,0x2A]], ["0600"] = [[0x46,0,0xFF,0x80,0,0,0]],
                ["0601"] = [[0x46,1,0x81,0,1,0,2]], ["08000000000000"] = [[0x48,0,0,0x80,0,0,0]]
            };
            byte packetSource = source;
            string? failAt = null;
            var cancel = false;
            ObdLegacyJ2534Transport.Exchange Exchange(byte[] request, int timeout)
            {
                var hex = Convert.ToHexString(request);
                sent.Add(hex);
                Check(timeout is >= 1 and <= 1800, "bounded request");
                if (hex == failAt) throw new IOException("driver lost");
                return new(Convert.ToHexString(ObdLegacyJ2534Transport.FrameRead(vpw, request)),
                    replies[hex].Select((data,i) => new ObdLegacyJ2534Transport.Packet(packetSource,
                        Convert.ToHexString((byte[])[0x48,0x6B,packetSource,..data]), data, (uint)i)).ToArray());
            }
            ObdJ1979LegacyScan.Result Run() => ObdJ1979LegacyScan.Run(source, Exchange,
                () => { if (cancel) throw new OperationCanceledException(); }, TimeSpan.FromSeconds(10),driverVariant:vpw);
            var complete = Run();
            Check(complete.Mode08Availability.Values.All(x=>x=="NOT_ADVERTISED"),
                "Driver Mode 08 inventory independently verified");
            var control=complete.Steps.Single(s=>s.RequestHex=="08000000000000");
            var advertisedPacket=control.Responses.Single() with {
                PayloadHex="480000E0000000",RawHex="486B10480000E0000000"};
            var validControl=control with {Responses=[advertisedPacket]};
            ObdJ1979LegacyScan.Result WithControl(ObdJ1979LegacyScan.Step replacement)=>
                complete with {Steps=complete.Steps.Select(s=>s==control?replacement:s).ToArray()};
            Check(WithControl(validControl).Mode08Availability.Values.All(x=>x=="ADVERTISED"),
                "Driver selected frame and payload corroborate supported tests");
            foreach(var bad in new[]{
                validControl with {TxHex="686AF108020000000000"},
                validControl with {Responses=[advertisedPacket with {RawHex="486B11480000E0000000"}]},
                validControl with {Responses=[advertisedPacket with {RawHex="486B1048000080000000"}]},
                validControl with {Responses=[advertisedPacket with {RawHex="416B10480000E0000000"}]},
                validControl with {Responses=[advertisedPacket,advertisedPacket]}}){
                var invalid=WithControl(bad);
                Check(invalid.Mode08Availability.Values.All(x=>x=="UNVERIFIED")&&
                    invalid.DpfAssessment.Support=="UNVERIFIED","Invalid driver transcript rejected");
            }
            Check((complete with {DriverVariant=null}).Mode08Availability.Values.All(x=>x=="UNVERIFIED"),
                "Missing driver profile cannot validate archived headers");

            Check(complete.TransportObserved && complete.Completed && complete.ObservedVin == vin, "complete selected ECU recipe");
            Check(sent.ToHashSet().SetEquals(replies.Keys) && sent.Distinct().Count() == sent.Count, "only advertised reads");
            Check(complete.Steps.Single(x => x.RequestHex == "03").Detail == "P0123", "legacy DTC without count");
            Check(complete.DtcModes.Single(x=>x.Mode==3).Codes!.SequenceEqual(new[]{"P0123"})&&
                complete.DtcModes.Single(x=>x.Mode==7).Codes!.Count==0&&complete.DtcModes.Single(x=>x.Mode==10).Codes is null,
                "Structured DTC evidence distinguishes empty from unavailable");
            Check(complete.Inventory.Single(x=>x.Mode==1).AdvertisedIds.SequenceEqual(new byte[]{1,19})&&
                complete.Inventory.Single(x=>x.Mode==2).State=="NOT_APPLICABLE"&&
                complete.Inventory.Single(x=>x.Mode==8).AdvertisedIds.SequenceEqual(new byte[]{1}),
                "Independent structured service inventories");
            Check(complete.Readiness is {MilOn:false}&&complete.FreezeFrameTrigger is {Present:false},
                "Structured readiness and absent freeze trigger");
            replies["0101"]=[[0x41,1,0xff,8,4,0]];
            sent.Clear();
            var invalidReadiness=Run();
            Check(invalidReadiness.Readiness is null&&invalidReadiness.Steps.Single(x=>x.RequestHex=="0101").Status=="FAILED",
                "Malformed readiness rejected in selected legacy acquisition");
            replies["0101"]=[[0x41,1,0,0,0,0]];
            sent.Clear();
            Check(complete.IdentificationRecords.Single(x=>x.InfoType==2).Values.Single()==vin,
                "Structured selected-source identity");
            Check(complete.MonitorRecords.Single(x=>x.Mode==5).EncodedDataHex=="2A"&&
                complete.MonitorRecords.Single(x=>x.Mode==6) is {ValueEncoded:1,LimitEncoded:2},
                "Monitor encoded values retained without verdict");
            var legacyMonitors=ObdJ1979LegacyMonitorValues.Project(complete.Steps,complete.SelectedResponseSource);
            Check(legacyMonitors.Count==2,"Both legacy monitor services projected");
            Check(legacyMonitors.Single(x=>x.Record.Mode==5).Record.Scaled is
                { Unit:"V",Minimum:null,Maximum:null } oxygen &&
                Math.Abs(oxygen.Value-0.21d)<1e-9,"Mode 05 constant conversion");
            var rawMonitor=ObdJ1979LegacyMonitorValues.Decode([6,1],[0x46,1,0x81,0,1,0,2]);
            Check(rawMonitor is {ComponentId:1,LimitType:"MINIMUM",EncodedRelation:"BELOW",Scaled:null},
                "Mode 06 legacy component and limit direction, no guessed unit");
            Check(ObdJ1979LegacyMonitorValues.Decode([5,0x81,1],[0x45,0x81,1,1,2,3]) is {Scaled:null},
                "Manufacturer-specific unit retained raw");
            foreach(var (first,last,unit,factor) in new[]{
                (0x21,0x2f,"s",0.004),
                (0x30,0x3f,"s",0.04),
                (0x41,0x4f,"V",0.005),
                (0x50,0x5f,"V",0.05),
                (0x61,0x6f,"Hz",0.1),
                (0x70,0x7f,"counts",1.0)}){
                for(int tid=first;tid<=last;tid++){
                    var record=ObdJ1979LegacyMonitorValues.Decode([5,(byte)tid,1],[0x45,(byte)tid,1,255,0,255]);
                    Check(record?.Scaled is {Name:"manufacturer-test",NumericRelation:"WITHIN"} scale&&
                        scale.Unit==unit&&Math.Abs(scale.Value-255*factor)<1e-9,"Manufacturer Mode 05 standard scale");
                }
            }
            Check(ObdJ1979LegacyMonitorValues.Decode([5,1,1],[0x45,1,2,42]) is null,
                "Wrong oxygen sensor rejected");
            // Diesel IPT is an odd-numbered data type, not a count. The
            // shared count is InfoType 07, and only the selected source counts.
            replies["0900"]=[[0x49,0,1,0xC2,0x20,0,0]];
            replies["0907"]=[[0x49,7,9]];
            byte[] dieselBytes=Enumerable.Range(0,18).SelectMany(n=>new byte[]{0,(byte)n}).ToArray();
            replies["090B"]=dieselBytes.Chunk(4).Select((chunk,i)=>
                (byte[])[0x49,11,(byte)(i+1),..chunk]).ToArray();
            sent.Clear();
            var diesel=Run().IdentificationRecords.Single(x=>x.InfoType==11).Extended;
            Check(diesel is {CounterCount:18,GeneralDenominator:0,IgnitionCycles:1} &&
                diesel.Monitors!.Last().Name=="fuel-system","Legacy diesel data reconstructed using 07 count");
            var malformedDiesel=replies["090B"];
            replies["090B"]=malformedDiesel.AsEnumerable().Reverse().ToArray();
            var invalidDiesel=Run();
            Check(invalidDiesel.IdentificationRecords.All(x=>x.InfoType!=11)&&
                invalidDiesel.Steps.Single(x=>x.RequestHex=="090B").Status=="FAILED",
                "Unordered legacy counter fragments rejected");
            replies.Remove("0907");replies.Remove("090B");
            // Legacy CALID must contain complete 16-byte fields, not just
            // an internally consistent count of 4-byte fragments.
            replies["0900"]=[[0x49,0,1,0xF0,0,0,0]];
            foreach(int count in new[]{1,2,3,4,5,7,8}){
                replies["0903"]=[[0x49,3,(byte)count]];
                replies["0904"]=Enumerable.Range(1,count).Select(n=>
                    new byte[]{0x49,4,(byte)n,(byte)'A',(byte)'B',(byte)'C',(byte)'D'}).ToArray();
                sent.Clear();
                var cal=Run();
                Check(cal.Steps.Single(x=>x.RequestHex=="0904").Status==
                    (count%4==0?"PASSED":"FAILED"),"Legacy CALID requires full four-fragment groups");
                var ids=cal.IdentificationRecords.Where(x=>x.InfoType==4).ToArray();
                Check(count%4==0?ids.Length==1&&ids[0].Values.Count==count/4&&
                    ids[0].Values.All(x=>x=="ABCDABCDABCDABCD"):ids.Length==0,
                    "No partial CALID or truncated last field published");
            }
            replies.Remove("0903");replies.Remove("0904");
            // The Linux legacy decoder and ELM admission bound a message batch
            // to 128 fragments. A J2534 provider must not bypass that bound.
            replies["0900"]=[[0x49,0,1,0xCC,0,0,0]];
            foreach(int count in new[]{128,129})
            {
                replies["0905"]=[[0x49,5,(byte)count]];
                replies["0906"]=Enumerable.Range(1,count).Select(n=>
                    new byte[]{0x49,6,(byte)n,0,0,0,(byte)n}).ToArray();
                sent.Clear();
                var bounded=Run();
                Check(bounded.Steps.Single(x=>x.RequestHex=="0905").Status==
                    (count==128?"PASSED":"FAILED"),"Legacy count obeys local fragment bound");
                Check(bounded.Steps.Single(x=>x.RequestHex=="0906").Status==
                    (count==128?"PASSED":"FAILED"),"Legacy CVN batch obeys local fragment bound");
                Check(count==128
                    ? bounded.IdentificationRecords.Single(x=>x.InfoType==6).Values.Count==128
                    : bounded.IdentificationRecords.All(x=>x.InfoType!=6),
                    "Oversized batch cannot publish decoded CVNs");
            }
            replies.Remove("0905");replies.Remove("0906");
            replies["0900"]=[[0x49,0,1,0xC0,0,0,0]];
            sent.Clear();
            var mismatch=ObdJ1979LegacyScan.Run(source,Exchange,()=>{},TimeSpan.FromSeconds(10),"1FA6P8TH0L5100000");
            Check(mismatch.VinMatch=="MISMATCH"&&!mismatch.Completed&&
                sent.SequenceEqual(new[]{"0100","0900","0901","0902"}),"Expected VIN stops before diagnostic values");
            Check(complete.Steps.Single(x => x.RequestHex == "0A").Status == "NOT_TESTED", "silence not zero");
            Check(complete.Steps.Single(x => x.RequestHex == "0902").Responses.All(x => x.Source == "10"), "VIN evidence attributed");
            sent.Clear();
            replies["0902"] = vinRows.AsEnumerable().Reverse().ToArray();
            var badVin = Run();
            Check(badVin.ObservedVin is null && badVin.Steps.Single(x => x.RequestHex == "0902").Status == "FAILED", "unordered VIN rejected");
            replies["0902"] = vinRows;
            sent.Clear(); packetSource = 0x11;
            var badSource = Run();
            Check(!badSource.TransportObserved && !badSource.Completed && sent.SequenceEqual(new[] {"0100"}), "no other source fallback");
            packetSource = source; sent.Clear();
            replies["03"]=[[0x7F,3,0x78]];
            var pending=Run();
            Check(pending.Steps.Single(x=>x.RequestHex=="03").Status=="FAILED",
                "unfinished pending response is not terminal NRC");
            replies["03"]=[[0x43,1,0x23,0,0,0,0]];
            sent.Clear(); failAt = "03";
            var lost = Run();
            Check(lost.StopReason == "TRANSPORT_ERROR" && lost.ObservedVin == vin && sent.Last() == "03", "partial evidence on driver fault");
            failAt = null; sent.Clear(); cancel = true;
            var cancelled = Run();
            Check(cancelled.StopReason == "CANCELLED" && sent.Count == 0, "cancelled before TX");

            string[] cli = [ObdJ1979LegacyCli.Command, "--adapter-index", "0", "--variant", "2", "--source", "10",
                "--confirm-legacy-profile", "--output", "new.json"];
            Check(ObdJ1979LegacyCli.Parse(cli).Variant == vpw, "independent CLI variant");
            Check(ObdJ1979LegacyCli.Parse([..cli,"--vin",vin]).ExpectedVin==vin,"CLI optional documented VIN");
            Reject(()=>ObdJ1979LegacyCli.Parse([..cli.Select(x=>x=="10"?"discover":x),"--vin",vin]),
                "VIN binding cannot be requested during discovery");
            var discoveryOptions = ObdJ1979LegacyCli.Parse(cli.Select(x => x == "10" ? "discover" : x).ToArray());
            Check(discoveryOptions.Source is null, "explicit unpinned discovery");
            var discovery = ObdJ1979LegacyDiscovery.Run((request, _) =>
            {
                Check(request.SequenceEqual(new byte[] {1,0}), "discovery only PID00");
                return new("686AF10100", [
                    new(0x10, "486B10410080000000", [0x41,0,0x80,0,0,0], 1),
                    new(0x11, "486B11410040000000", [0x41,0,0x40,0,0,0], 2),
                    new(0x11, "486B11410080000000", [0x41,0,0x80,0,0,0], 3),
                    new(0x12, "486B127F0111", [0x7F,1,0x11], 4)
                ]);
            }, () => {});
            Check(discovery.HasVerifiedSource && discovery.Sources.Single(x => x.ResponseSource == "10").Status == "PASSED",
                "verified source retained");
            Check(discovery.Sources.Single(x => x.ResponseSource == "11").Status == "FAILED" &&
                discovery.Sources.Single(x => x.ResponseSource == "12").Status == "NOT_TESTED",
                "conflicts and refusals do not become verified sources");
            Check(discovery.Sources.Single(x => x.ResponseSource == "11").Records.Count == 2, "conflict evidence retained");
            Reject(() => ObdJ1979LegacyCli.Parse([..cli, "--allow-obd-clear"]), "mixed command denied");
            Reject(() => ObdJ1979LegacyCli.Parse(cli.Where(x => x != "--confirm-legacy-profile").ToArray()), "explicit profile required");
            Reject(() => ObdJ1979LegacyCli.Parse([..cli, "--source", "11"]), "duplicate source denied");
        }
        return checks;
    }
}
