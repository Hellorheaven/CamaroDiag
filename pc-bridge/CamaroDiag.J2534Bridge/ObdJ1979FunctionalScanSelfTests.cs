namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979FunctionalScanSelfTests
{
    private sealed class PortableSession(Func<byte[],int,byte[]> exchange,Action close):ObdJ1979CanNetwork.IPhysicalSession
    {
        public byte[] Exchange(byte[] request,int timeoutMs)=>exchange(request,timeoutMs);
        public void Dispose()=>close();
    }

    internal static int Run()
    {
        var checks = 0;
        void Assert(bool condition, string name)
        {
            checks++;
            if (!condition) throw new InvalidOperationException("J1979 recipe self-test: " + name);
        }
        {
            byte[] before=[0x41,0x88,0x81,0x21,0x43,0,10,0x27,0x0E,0,20,0,30,0,40];
            byte[] rotated=[0x41,0x88,0,0x30,0x32,0,0,0,0,0,12,0,20,0,30];
            string Audit(byte[] after,int distance=2,bool scope=true)=>
                ObdJ1979Mode08Definition.AuditScrHistory(before,after,scope,distance);
            byte[] Change(int index,byte value){
                var copy=(byte[])rotated.Clone();copy[index]=value;return copy;
            }
            Assert(Audit(rotated)=="CONSISTENT_SINGLE_ROTATION","SCR block rotation");
            var review=ObdJ1979Mode08Definition.ReviewScrHistoryHex(Convert.ToHexString(before),Convert.ToHexString(rotated),2);
            Assert(review.Outcome=="CONSISTENT_SINGLE_ROTATION"&&review.DeclaredDistanceKm==2&&
                review.ConditionalOnly&&!review.ContextVerified&&!review.ReinitializationVerified,
                "SCR offline review does not certify context");
            string a=Convert.ToHexString(before),b=Convert.ToHexString(rotated);
            string inactiveA=a[..4]+"00"+a[6..],activeB=b[..4]+"80"+b[6..];
            Assert(review.InducementTransition=="OBSERVED_ACTIVE_TO_INACTIVE","SCR current flag cleared");
            Assert(ObdJ1979Mode08Definition.ReviewScrHistoryHex(a,activeB,2).InducementTransition=="OBSERVED_STILL_ACTIVE","SCR still active");
            Assert(ObdJ1979Mode08Definition.ReviewScrHistoryHex(inactiveA,activeB,2).InducementTransition=="OBSERVED_INACTIVE_TO_ACTIVE","SCR current flag set");
            Assert(ObdJ1979Mode08Definition.ReviewScrHistoryHex(inactiveA,b,2).InducementTransition=="OBSERVED_STILL_INACTIVE","SCR still inactive");
            Assert(ObdJ1979Mode08Definition.ReviewScrHistoryHex("42"+a[2..],b,2).InducementTransition=="UNVERIFIED","SCR invalid PDU");
            Assert(ObdJ1979Mode08Definition.ReviewScrHistoryHex(a,b,3).InducementTransition=="OBSERVED_ACTIVE_TO_INACTIVE","SCR transition independent of declared distance");
            Assert(ObdJ1979Mode08Definition.ReviewScrHistoryHex(Convert.ToHexString(before),
                Convert.ToHexString(rotated),3).Outcome=="DISTANCE_COUNTER_MISMATCH","SCR declared distance");
            foreach(string bad in new[]{Convert.ToHexString(before)[..29],Convert.ToHexString(before).ToLowerInvariant(),"G"+Convert.ToHexString(before)[1..]}){
                bool rejected=false;
                try{ObdJ1979Mode08Definition.ReviewScrHistoryHex(bad,Convert.ToHexString(rotated),2);}
                catch(FormatException){rejected=true;}
                Assert(rejected,"SCR invalid hex rejected");
            }
            Assert(Audit(rotated,3)=="DISTANCE_COUNTER_MISMATCH","SCR rotated distance");
            Assert(Audit(Change(10,13))=="ACTIVE_COUNTER_MISMATCH","SCR rotated excessive count");
            Assert(Audit(Change(10,9))=="ACTIVE_COUNTER_MISMATCH","SCR rotated lost count");
            Assert(Audit(Change(3,0x20))=="CURRENT_HISTORY_BITS_LOST","SCR rotated lost cause");
            Assert(Audit(Change(4,0x42))=="OLDER_HISTORY_CHANGED","SCR rotated older flags");
            Assert(Audit(Change(12,21))=="OLDER_HISTORY_CHANGED","SCR rotated older count");
            Assert(Audit(rotated,30002)=="ROTATION_UNVERIFIED","SCR no retained overlap");
            byte[] twice=[0x41,0x88,0,0x50,0x23,0,0,0,0,0,70,0,12,0,20];
            byte[] thrice=[0x41,0x88,0,0x60,0x35,0,0,0,0,0,80,0,70,0,12];
            Assert(Audit(twice,10002)=="CONSISTENT_RETAINED_HISTORY","SCR two rotations");
            Assert(Audit(thrice,20002)=="CONSISTENT_RETAINED_HISTORY","SCR three rotations");
            twice[4]=0x22;
            Assert(Audit(twice,10002)=="CURRENT_HISTORY_BITS_LOST","SCR retained cause lost");
            twice[4]=0x23;twice[14]=21;
            Assert(Audit(twice,10002)=="OLDER_HISTORY_CHANGED","SCR retained older count changed");
            thrice[14]=13;
            Assert(Audit(thrice,20002)=="ACTIVE_COUNTER_MISMATCH","SCR completed block count exceeds distance");
            Assert(Audit(rotated,2,false)=="CONTEXT_UNVERIFIED","SCR unverified context");
            var next=Change(6,1);next[8]=1;
            Assert(Audit(next,3)=="CONSISTENT_SINGLE_ROTATION","SCR distance after rotation");
            var stationary=(byte[])before.Clone();stationary[3]=0x23;
            Assert(Audit(stationary,0)=="STATIONARY_HISTORY_CHANGE_UNVERIFIED","SCR zero whole km");
            stationary[14]=39;
            Assert(Audit(stationary,0)=="OLDER_HISTORY_CHANGED","SCR stationary change cannot hide lost historical distance");
            stationary[14]=before[14];stationary[3]=0x43;
            Assert(Audit(stationary,0)=="OLDER_HISTORY_CHANGED","SCR stationary change cannot hide altered historical reasons");
            Assert(Audit(before,0)=="CONSISTENT_WITHIN_BLOCK","SCR unchanged at zero km");
        }
        foreach(byte tid in new byte[]{2,3}){
            Assert(ObdJ1979Mode08Definition.Status(tid,true)==ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED,"Provisional control");
            foreach(byte nrc in new byte[]{0x11,0x12,0x13,0x31,0x22,0x33,0x78}){
                string raw=$"7E8 03 7F 08 {nrc:X2}";
                var ev=ObdJ1979Mode08Definition.ObserveTid(tid,true,raw,[0x7f,8,nrc],true);
                var expected=nrc switch {
                    0x11 or 0x12=>ObdJ1979Mode08Definition.TidStatus.UNSUPPORTED,
                    0x13 or 0x31=>ObdJ1979Mode08Definition.TidStatus.SPEC_INCOMPLETE,
                    _=>ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED
                };
                Assert(ev.Status==expected&&ev.Nrc==nrc&&ev.RawResponse==raw&&!ev.ExecutionAuthorized&&!ev.RetryAllowed,"Correlated NRC");
                Assert(ObdJ1979Mode08Definition.ObserveTid(tid,true,raw,[0x7f,8,nrc]).Nrc is null,"Uncorrelated NRC");
            }
        }
        Assert(ObdJ1979Mode08Definition.InventoryEvents("480060000000",true).Count(ev=>
            ev.Status==ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED)==2,"Provisional inventory");
        Assert(ObdJ1979Mode08Definition.InventoryEvents("480050000001",true).Any(ev=>
            ev.Tid==4&&ev.Status==ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED),"Additional first-page control");
        Assert(ObdJ1979Mode08Definition.InventoryEvents("482080000000",true,0x20).Single().Tid==33,"Continuation control");
        Assert(ObdJ1979Mode08Definition.InventoryEvents("48E080000001",true,0xe0).Length==0,"Invalid terminal continuation");
        Assert(ObdJ1979Mode08Definition.InventoryEvents("7F0811",false).All(ev=>
            ev.Status==ObdJ1979Mode08Definition.TidStatus.UNKNOWN),"Inventory NRC is not a TID refusal");
        var sent = new List<string>();
        byte[] Exchange(byte[] request, int timeout)
        {
            var hex = Convert.ToHexString(request);
            sent.Add(hex);
            Assert(timeout is >= 100 and <= 2500, "bounded timeout");
            return hex switch
            {
                "0100" => [0x41, 0, 0x80, 0x10, 0, 0],
                "0101" => [0x41, 1, 0, 0, 0, 0],
                "010C" => [0x41, 0x0C, 0, 0],
                "03" => [0x43, 0],
                "07" => [0x47, 0],
                "0A" => [0x7F, 0x0A, 0x11],
                "020200" => [0x42, 2, 0, 0, 0],
                "0600" => [0x46, 0, 0, 0, 0, 0],
                "0800" => [0x48, 0, 0x80, 0, 0, 0],
                "0900" => [0x49, 0, 0x40, 0, 0, 0],
                "0902" => [0x49, 2, 1, ..System.Text.Encoding.ASCII.GetBytes("1G1FA1RXXR0123456")],
                _ => throw new InvalidOperationException("Unexpected request: " + hex)
            };
        }
        // Inject monotonic elapsed time: no wall-clock sleeps or physical
        // adapter needed to exercise the strict exchange deadline.
        foreach(bool timeoutReply in new[]{false,true})
        foreach(int durationMs in new[]{2499,2500,2501}){
            var elapsed=TimeSpan.Zero;
            int calls=0;
            byte[] DeadlineExchange(byte[] q,int timeout){
                if(++calls==1){
                    Assert(timeout==2500,"initial request deadline");
                    elapsed+=TimeSpan.FromMilliseconds(durationMs);
                    if(timeoutReply)throw new TimeoutException("synthetic timeout");
                }
                return Exchange(q,timeout);
            }
            var deadline=ObdJ1979FunctionalScan.Run(DeadlineExchange,()=>{},TimeSpan.FromMinutes(1),
                elapsedClock:()=>elapsed);
            var first=deadline.Steps[0];
            bool admitted=timeoutReply?durationMs<=2500:durationMs<2500;
            Assert(first.DurationMs==durationMs,"observed duration retained");
            Assert(deadline.Completed==admitted,"strict per-request deadline");
            Assert(first.Status==(admitted?(timeoutReply?"NOT_TESTED":"PASSED"):"FAILED"),"deadline status");
            if(!admitted){
                Assert(calls==1&&deadline.StopReason=="TRANSPORT_ERROR","late response stops further requests");
                Assert(first.Detail=="EXCHANGE_DEADLINE_EXCEEDED","explicit local deadline fault");
                Assert(timeoutReply?first.ResponseHex is null:first.ResponseHex is not null,"raw late reply retained");
            }
        }
        foreach(bool timeoutReply in new[]{false,true}){
            var elapsed=TimeSpan.Zero;int calls=0;
            var deadline=ObdJ1979FunctionalScan.Run((q,timeout)=>{
                ++calls;Assert(timeout==2000,"remaining campaign budget bounds timeout");
                elapsed+=TimeSpan.FromMilliseconds(2000);
                if(timeoutReply)throw new TimeoutException("synthetic timeout");
                return Exchange(q,timeout);
            },()=>{},TimeSpan.FromMilliseconds(2000),elapsedClock:()=>elapsed);
            Assert(calls==1&&!deadline.Completed&&deadline.StopReason=="BUDGET_EXHAUSTED",
                "global budget wins over local deadline");
            Assert(deadline.Steps.Single().Status=="NOT_TESTED","expired campaign observation excluded");
            Assert(deadline.Steps.Single().Detail==(timeoutReply?"TIMEOUT_AT_BUDGET":"LATE_RESPONSE"),
                "attempted exchange distinguished from pre-dispatch budget refusal");
        }
        foreach(bool duringExchange in new[]{true,false}){
            int ticks=0,calls=0;
            TimeSpan Clock()=>TimeSpan.FromMilliseconds(++ticks switch{
                1=>100,2=>duringExchange?99:105,_=>99
            });
            var scan=ObdJ1979FunctionalScan.Run((q,timeout)=>{++calls;return Exchange(q,timeout);},
                ()=>{},TimeSpan.FromMinutes(1),elapsedClock:Clock);
            Assert(calls==1&&!scan.Completed&&scan.StopReason=="TRANSPORT_ERROR",
                "invalid clock prevents subsequent physical dispatch");
            Assert(scan.Steps.Last().Detail==(duringExchange?"CLOCK_INVALID":"CLOCK_INVALID_BEFORE_REQUEST"),
                "clock failure stage distinguished");
            Assert(scan.Steps.Last().Status==(duringExchange?"FAILED":"NOT_TESTED"),
                "clock failure preserves admission state");
            Assert(scan.DurationMs>=(duringExchange?100:105),"last attested campaign time retained");
        }
        foreach(bool valid in new[]{true,false}){
            byte[] FrozenExchange(byte[] q,int timeout)=>Convert.ToHexString(q) switch {
                "020200"=>[0x42,2,0,1,1],
                "020000"=>[0x42,0,0,0x40,0,1,0],
                "021800"=>valid?[0x42,0x18,0,0xff,0xff]:[0x42,0x18,0,0xff],
                _=>Exchange(q,timeout)
            };
            var frozen=ObdJ1979FunctionalScan.Run(FrozenExchange,()=>{},TimeSpan.FromMinutes(1));
            Assert(frozen.Steps.Single(s=>s.RequestHex=="021800").Status==(valid?"RAW":"FAILED"),
                "Current frozen compound record width");
        }
        sent.Clear();
        var report = ObdJ1979FunctionalScan.Run(Exchange, () => {}, TimeSpan.FromMinutes(1));
        Assert(report.Completed, "completed bounded campaign");
        Assert(!report.PhysicalVehicleVerified && report.AdvertisedControlTests.SequenceEqual(new[]{1}),
            "Python control availability is not control execution or physical verification");
        Assert(report.DurationMs>=0,"campaign duration retained");
        Assert(report.DpfAssessment.Support=="NOT_ADVERTISED"&&!report.DpfAssessment.ActivationAuthorized,
            "TID 01 does not establish DPF support");
        var mode08Row=report.Steps.Single(x=>x.RequestHex=="0800");
        var dpfReport=report with {Steps=report.Steps.Select(x=>x==mode08Row?
            x with{ResponseHex="480040000000"}:x).ToArray()};
        Assert(dpfReport.DpfAssessment.Support=="ADVERTISED"&&
            dpfReport.DpfAssessment.Reason=="OPERATING_EVIDENCE_INCOMPLETE",
            "Control evidence reconstructed from retained bytes");
        var inducementReport=report with {Steps=report.Steps.Select(x=>x==mode08Row?
            x with{ResponseHex="480020000000"}:x).Append(new("01C8","41C824","RAW",null,0)).ToArray()};
        Assert(inducementReport.InducementAssessment.Support=="ADVERTISED"&&
            inducementReport.InducementAssessment.States.Count==0&&
            !inducementReport.InducementAssessment.ActivationAuthorized,"Unadvertised PID cannot support TID 03 evidence");
        var duplicateControl=dpfReport with {Steps=dpfReport.Steps.Append(mode08Row).ToArray()};
        Assert(duplicateControl.DpfAssessment.Support=="UNVERIFIED","Repeated inventory cannot authorize DPF");
        var invalidControl=dpfReport with {Steps=dpfReport.Steps.Select(x=>x.RequestHex=="0800"?
            x with{Status="FAILED"}:x).ToArray()};
        Assert(invalidControl.DpfAssessment.Support=="UNVERIFIED","Failed inventory cannot authorize DPF");
        const string dpfVin="1G1FA1RXXR0123456";
        ObdJ1979FunctionalScan.Result DpfScan(bool active,byte fuel=4,string? expected=dpfVin,bool inducement=false,bool particulate=false)
        {
            byte[] DpfExchange(byte[] q,int timeout)
            {
                return Convert.ToHexString(q) switch {
                    "0902"=>[0x49,2,1,..System.Text.Encoding.ASCII.GetBytes(dpfVin)],
                    "0100"=>[0x41,0,0,0,0,1],
                    "0120"=>[0x41,0x20,0,0,0,1],
                    "0140"=>[0x41,0x40,0,0,0x80,1],
                    "0160"=>[0x41,0x60,0,0,0,1],
                    "0180"=>[0x41,0x80,(byte)((inducement?0x09:0)|(particulate?0x04:0)),0x20,(byte)(inducement?0x10:0),(byte)(particulate?1:0)],
                    "0186"=>[0x41,0x86,3,0,80,0,160],
                    "01A0"=>[0x41,0xA0,0,0,0,1],
                    "01C0"=>[0x41,0xC0,4,0,0,0],
                    "01C6"=>[0x41,0xC6,0x0E,0,0,5,0,6,0,7],
                    "0185"=>[0x41,0x85,0x04,0,0,0,0,0xFF,0,0,0,0],
                    "0188"=>[0x41,0x88,0x81,0,0,0,0,0,0,0,0,0,0,0,0],
                    "0194"=>[0x41,0x94,1,1,0,0,0,0,0,0,0,0,0,0],
                    "0151"=>[0x41,0x51,fuel],
                    "018B"=>[0x41,0x8B,3,(byte)(active?3:2),0,0,0,0,0],
                    "03"=>[0x43,0],"07"=>[0x47,0],"0A"=>[0x4A,0],
                    "020200"=>[0x42,2,0,0,0],
                    "0600"=>[0x46,0,0,0,0,0],
                    "0800"=>[0x48,0,(byte)(inducement?0x60:0x40),0,0,0],
                    "0900"=>[0x49,0,0x40,0,0,0],
                    _=>throw new InvalidOperationException("Unexpected DPF scan request "+Convert.ToHexString(q))
                };
            }
            return ObdJ1979FunctionalScan.Run(DpfExchange,()=>{},TimeSpan.FromMinutes(1),
                expectedVin:expected,requireFinalIdentity:true);
        }
        var particulateScan=DpfScan(false,particulate:true);
        Assert(particulateScan.Completed&&particulateScan.DpfAssessment.Measurements.Count==5,
            "Particulate evidence reaches the full selected scan");
        Assert(particulateScan.DpfAssessment.Measurements.Any(s=>s.Name=="pm-mass-concentration-bank-2-sensor-1"&&s.Number==2)&&
            particulateScan.DpfAssessment.Measurements.Any(s=>s.Name=="dpf-removal-blocked-engine-hours"&&s.Number==5),
            "Particulate sensor and counter values");
        Assert(!particulateScan.DpfAssessment.ActivationAuthorized,"Additional measurements never authorize regeneration");
        var rejectedParticulate=particulateScan with {Steps=particulateScan.Steps.Append(
            particulateScan.Steps.Single(s=>s.RequestHex=="01A0")).ToArray()};
        Assert(rejectedParticulate.DpfAssessment.Measurements.Count==2,
            "Broken inventory continuation rejects only dependent particulate counters");
        var iScan=DpfScan(false,inducement:true);
        Assert(iScan.Completed&&iScan.InducementAssessment.Support=="ADVERTISED"&&
            iScan.InducementAssessment.States.Any(s=>s.Name=="nox-warning"&&s.State=="ACTIVE"),
            "Advertised PID 94 decoded through the selected acquisition");
        Assert(iScan.InducementAssessment.States.Any(s=>s.Name=="scr-inducement-active"&&s.State=="ACTIVE"),
            "Full 15-byte PID 88 response retained");
        Assert(iScan.InducementAssessment.ScrHistoryPduHex=="418881000000000000000000000000","Exact validated SCR history record");
        var duplicateScr=iScan with {Steps=iScan.Steps.Append(iScan.Steps.Single(s=>s.RequestHex=="0188")).ToArray()};
        Assert(duplicateScr.InducementAssessment.ScrHistoryPduHex is null,"Duplicate SCR evidence not exported");
        var invalidCounter=ObdJ1979Mode08Definition.AssessInducement(new ObdJ1979Mode08Definition.DpfObservation[]{
            new([8,0],[0x48,0,0x20,0,0,0],true),
            new([1,0x88],[0x41,0x88,0x81,0,0,0,1,0,0,0,0,0,0,0,0],true)
        });
        Assert(invalidCounter.ScrHistoryPduHex is null&&invalidCounter.States.Count==0&&
            invalidCounter.Measurements.Count==0&&invalidCounter.Support=="ADVERTISED",
            "Invalid SCR counter excluded from TID 03 projections");
        foreach(int index in new[]{7,9,11,13}){
            byte[] excessive=[0x41,0x88,0x81,0,0,0,0,0,0,0,0,0,0,0,0];
            excessive[index]=0x27;excessive[index+1]=0x11;
            var checkedHistory=ObdJ1979Mode08Definition.AssessInducement(new ObdJ1979Mode08Definition.DpfObservation[]{
                new([8,0],[0x48,0,0x20,0,0,0],true),new([1,0x88],excessive,true),
                new([1,0x85],[0x41,0x85,4,0,0,0,0,255,0,0,0,0],true)
            });
            Assert(checkedHistory.ScrHistoryPduHex is null&&checkedHistory.States.All(s=>s.Pid!=0x88)&&
                checkedHistory.Measurements.Count==1&&checkedHistory.Measurements[0].Name=="reagent-level",
                "Invalid SCR history excluded without hiding independent reagent evidence");
        }
        Assert(iScan.InducementAssessment.Measurements.Any(s=>s.Name=="reagent-level"&&s.Number==100),
            "Advertised PID 85 reagent level retained");
        var iDuplicate=iScan with {Steps=iScan.Steps.Append(iScan.Steps.Single(s=>s.RequestHex=="0180")).ToArray()};
        Assert(iDuplicate.InducementAssessment.States.Count==0&&iDuplicate.InducementAssessment.Measurements.Count==0,
            "Ambiguous page cannot advertise PID 85, 88 or 94");
        var dpfInactive=DpfScan(false);
        var dpfActive=DpfScan(true);
        var ambiguousDpf=dpfActive with {Steps=dpfActive.Steps.Append(dpfActive.Steps.Single(s=>s.RequestHex=="0180")).ToArray()};
        Assert(ambiguousDpf.DpfAssessment.Regeneration=="UNVERIFIED",
            "Ambiguous PID 80 page cannot authorize PID 8B regeneration evidence");
        Assert(dpfInactive.IdentityRechecked&&dpfActive.IdentityRechecked,"DPF comparison final VIN checked");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfInactive,dpfActive)=="OBSERVED_INACTIVE_TO_ACTIVE","Observed start only");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfActive,dpfInactive)=="OBSERVED_ACTIVE_TO_INACTIVE","Observed stop only");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfActive,DpfScan(true))=="NO_OBSERVED_STATE_CHANGE","Unchanged state");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfInactive,DpfScan(true,1))=="FUEL_TYPE_CHANGED","Fuel mismatch");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfInactive,dpfActive with {Completed=false})=="INSUFFICIENT_EVIDENCE","Partial scan");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfInactive,dpfActive with {FinalVinChecked=false})=="INSUFFICIENT_EVIDENCE","Final identity absent");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfInactive,dpfActive with {DeclaredVin=null})=="INSUFFICIENT_EVIDENCE","Reference VIN absent");
        Assert(ObdJ1979FunctionalScan.CompareDpfCampaigns(dpfInactive,dpfActive with {FinalVin="2G1FA1RXXR0123456"})=="INSUFFICIENT_EVIDENCE","Identity changed");
        byte[] Archive(ObdJ1979FunctionalScan.Result scan,int profile=33,string tx="7E0",string rx="7E8")=>
            System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(new{
                schema="camarodiag-functional-j1979-can-v1",protocol="SAE-J1979",
                version="test",adapter="fixture",protocolNumber=profile,requestCanId=tx,responseCanId=rx,
                startedAtUtc=DateTimeOffset.UnixEpoch,finishedAtUtc=DateTimeOffset.UnixEpoch.AddSeconds(1),
                result=scan
            },new System.Text.Json.JsonSerializerOptions{PropertyNamingPolicy=System.Text.Json.JsonNamingPolicy.CamelCase});
        var firstArchive=Archive(dpfInactive);
        var secondArchive=Archive(dpfActive);
        var comparison=ObdJ1979DpfReportComparison.Compare(firstArchive,secondArchive,dpfVin);
        Assert(comparison.StateChange=="OBSERVED_INACTIVE_TO_ACTIVE","Offline replay of complete desktop archives");
        Assert(comparison.FirstSha256!=comparison.SecondSha256&&comparison.FirstSha256.Length==64,
            "Both archived inputs are hash-bound");
        Assert(!comparison.ActivationAuthorized&&!comparison.PhysicalVehicleVerified&&!comparison.ChronologyVerified&&
            !comparison.RegenerationCompletionVerified&&!comparison.CommandCausalityVerified,"No physical or causal proof");
        Assert(ObdJ1979DpfReportComparison.Compare(secondArchive,firstArchive,dpfVin).StateChange==
            "OBSERVED_ACTIVE_TO_INACTIVE","Caller order is not verified chronology");
        void RejectArchive(Action attempt,string name)
        {
            bool rejected=false;
            try{attempt();}catch(Exception error) when(error is InvalidDataException or FormatException or
                System.Text.Json.JsonException or InvalidOperationException or ArgumentException or KeyNotFoundException){
                rejected=true;
            }
            Assert(rejected,name);
        }
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,firstArchive,dpfVin),"Duplicate archive rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,Archive(dpfActive,35),dpfVin),"Different CAN rate rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,Archive(dpfActive,33,"7E1","7E9"),dpfVin),"Different ECU rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,Archive(dpfActive,33,"7DF","7E8"),dpfVin),"Functional channel rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,secondArchive,"2G1FA1RXXR0123456"),"Independent VIN mismatch");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(Archive(dpfActive with {Completed=false}),dpfVin),"Partial report rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(Archive(dpfActive with {Steps=dpfActive.Steps.Reverse().ToArray()}),dpfVin),"Wrong sequence rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(Archive(dpfActive with {Steps=dpfActive.Steps.SkipLast(1).ToArray()}),dpfVin),"Missing final VIN rejected");
        var modified=System.Text.Encoding.UTF8.GetString(secondArchive);
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(System.Text.Encoding.UTF8.GetBytes(
            modified.Insert(1,"\"schema\":\"duplicate\",")),dpfVin),"Duplicate JSON key rejected");
        var rawState=dpfActive.Steps.Single(s=>s.RequestHex=="018B");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(Archive(dpfActive with {Steps=dpfActive.Steps.Select(s=>
            s==rawState?s with {RequestHex="0802"}:s).ToArray()}),dpfVin),"Mutating archived request rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(Archive(dpfActive with {Steps=dpfActive.Steps.Select(s=>
            s==rawState?s with {Status="PASSED"}:s).ToArray()}),dpfVin),"Forged status rejected");
        byte[] LinuxArchive(ObdJ1979FunctionalScan.Result scan,string tx="7E0",string rx="7E8")=>
            System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(new{
                schema="camarodiag-functional-j1979-can-linux-c-v1",protocol="SAE-J1979",
                transport="LINUX_SOCKETCAN_ISOTP",@interface="vcan0",
                tx_can_id=tx,rx_can_id=rx,completed=scan.Completed,cancelled=scan.Cancelled,
                stop_reason=scan.StopReason,declared_vin=scan.DeclaredVin,observed_vin=scan.ObservedVin,
                final_vin=scan.FinalVin,final_vin_checked=scan.FinalVinChecked,
                vin_match=scan.VinMatch,final_vin_match=scan.IdentityRechecked?"MATCH":"UNVERIFIED",
                physical_vehicle_verified=false,duration_ms=scan.DurationMs,
                steps=scan.Steps.Select(s=>new{
                    request_hex=s.RequestHex,response_hex=s.ResponseHex,status=s.Status,
                    detail=(string?)null,duration_ms=s.DurationMs
                }).ToArray()
            });
        var linuxInactive=LinuxArchive(dpfInactive);
        var linuxActive=LinuxArchive(dpfActive);
        var mixed=ObdJ1979DpfReportComparison.Compare(firstArchive,linuxActive,dpfVin);
        Assert(mixed.StateChange=="OBSERVED_INACTIVE_TO_ACTIVE"&&mixed.Protocol is null&&
            !mixed.BothCanRatesDeclared&&!mixed.CanRateVerified&&!mixed.TransportProvenanceVerified,
            "Mixed archive comparison does not invent Linux CAN bitrate");
        Assert(mixed.FirstSourceSchema=="camarodiag-functional-j1979-can-v1"&&
            mixed.SecondSourceSchema=="camarodiag-functional-j1979-can-linux-c-v1","Original schemas retained");
        Assert(ObdJ1979DpfReportComparison.Compare(linuxActive,firstArchive,dpfVin).StateChange==
            "OBSERVED_ACTIVE_TO_INACTIVE","Mixed archive reverse order");
        Assert(ObdJ1979DpfReportComparison.Compare(linuxInactive,linuxActive,dpfVin).StateChange==
            "OBSERVED_INACTIVE_TO_ACTIVE","Two Linux archives replayed independently on Windows");
        Assert(comparison.BothCanRatesDeclared&&!comparison.CanRateVerified,"Declared rates are not physically verified");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(secondArchive,linuxActive,dpfVin),
            "Same raw capture in another format rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,LinuxArchive(dpfActive,"7E1","7E9"),dpfVin),
            "Foreign CAN pair rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(LinuxArchive(dpfActive with {Completed=false}),dpfVin),
            "Partial Linux archive rejected");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(LinuxArchive(dpfActive with {Steps=dpfActive.Steps.Select(s=>
            s==rawState?s with {ResponseHex="7F0111"}:s).ToArray()}),dpfVin),"Foreign positive status requires positive replay");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(LinuxArchive(dpfActive with {Steps=dpfActive.Steps.Select(s=>
            s==rawState?s with {Status="NOT_TESTED"}:s).ToArray()}),dpfVin),"Foreign failed status not admitted");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(LinuxArchive(dpfActive with {Steps=dpfActive.Steps.SkipLast(1).ToArray()}),dpfVin),
            "Linux archive missing final VIN rejected");
        byte[] AndroidArchive(bool active,string source="7E8"){
            string vinPdu="490201"+Convert.ToHexString(System.Text.Encoding.ASCII.GetBytes(dpfVin));
            string state=active?"418B03030000000000":"418B03020000000000";
            string[] log=[
                "> 0100 -> 410000000001","> 0120 -> 412000000001",
                "> 0140 -> 414000008001","> 0160 -> 416000000001","> 0180 -> 418000200000",
                "> 0151 -> 415104","> 018B -> "+state,"> 0902 -> "+vinPdu,"> 0800 -> 480040000000"
            ];
            int[] pids=[0x51,0x8B];int[] controls=[2];int[] bitmap=[0x48,0,0x40,0,0,0];
            object Read(int pid,string raw)=>new{pid,rawResponse=raw,observations=new[]{
                new{responder=source,raw=Convert.FromHexString(raw)[2..].Select(x=>(int)x).ToArray(),
                    eligibleForDecode=true,wireRecordCount=1,decodedValueCount=1}}};
            return System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(new{
                schema="camarodiag-obd-scan-v1",vin=dpfVin,simulated=false,nativeUsbEvidence=(object?)null,
                negotiatedElmProtocol=(int?)null,pidInventoryComplete=true,pidAttributionIncomplete=false,
                firstUnresolvedPid=(int?)null,physicalCanResponder=source,adapterInfo=new{IDENTIFICATION="J2534"},
                supportedPids=pids,supportedPidsByResponder=new Dictionary<string,int[]>{{source,pids}},
                mode09IdentityEvidence=new Dictionary<string,object>{{"02",new{
                    recordsByResponder=new Dictionary<string,string[]>{{source,[dpfVin]}},
                    unresolvedResponders=Array.Empty<string>(),headerlessValues=Array.Empty<string>(),
                    headerlessResponse=(string?)null,physicalAttributionIncomplete=false,physicalResponse=vinPdu}}},
                mode08=new{complete=true,actuationPerformed=false,physicalResponder=source,
                    supportedTests=controls,supportedTestsByResponder=new Dictionary<string,int[]>{{source,controls}},
                    pages=new[]{new{ @base=0,command="0800",rawResponse="480040000000",
                        positiveRecords=new[]{bitmap},recordsByResponder=new Dictionary<string,int[]>{{source,bitmap}}}}},
                mode01Reads=new[]{Read(0x51,"415104"),Read(0x8B,state)},rawLog=log
            });
        }
        var androidInactive=AndroidArchive(false);
        var androidActive=AndroidArchive(true);
        var androidMixed=ObdJ1979DpfReportComparison.Compare(firstArchive,androidActive,dpfVin);
        Assert(androidMixed.StateChange=="OBSERVED_INACTIVE_TO_ACTIVE"&&androidMixed.FirstRequestAddressRecorded&&
            !androidMixed.SecondRequestAddressRecorded&&!androidMixed.CanRateVerified&&!androidMixed.DistinctPhysicalCapturesVerified,
            "Android source reports no recorded TX, CAN rate or authenticated capture");
        Assert(ObdJ1979DpfReportComparison.Compare(androidActive,linuxInactive,dpfVin).StateChange==
            "OBSERVED_ACTIVE_TO_INACTIVE","Android to Linux mixed archive");
        Assert(ObdJ1979DpfReportComparison.Compare(androidInactive,androidActive,dpfVin).StateChange==
            "OBSERVED_INACTIVE_TO_ACTIVE","Two Android pinned archives");
        Assert(ObdJ1979DpfReportComparison.Replay(AndroidArchive(true,"18DAF110"),dpfVin).Tx==0x18DA10F1,
            "29-bit Android response has standard inferred counterpart");
        RejectArchive(()=>ObdJ1979DpfReportComparison.Compare(firstArchive,AndroidArchive(true,"7E9"),dpfVin),
            "Android wrong ECU rejected");
        void RejectAndroid(string before,string after,string name){
            var original=System.Text.Encoding.UTF8.GetString(androidActive);
            var modified=original.Replace(before,after,StringComparison.Ordinal);
            Assert(modified!=original,"Android fixture mutation present");
            RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(System.Text.Encoding.UTF8.GetBytes(modified),dpfVin),name);
        }
        RejectAndroid("\"simulated\":false","\"simulated\":true","Simulated Android capture rejected");
        RejectAndroid("\"physicalCanResponder\":\"7E8\"","\"physicalCanResponder\":null","Unpinned Android capture rejected");
        RejectAndroid("\"pidInventoryComplete\":true","\"pidInventoryComplete\":false","Partial Android inventory rejected");
        RejectAndroid("0140","0141","Android inventory continuation rejected");
        RejectAndroid("0800","0802","Android actuation rejected");
        foreach(string extra in new[]{"> 010C -> 410C0000","> 018B -> 418B03020000000000",
            "> 010D -> 410D00"}){
            var original=System.Text.Encoding.UTF8.GetString(androidActive);
            var modifiedRawLog=original.Replace("\"rawLog\":[","\"rawLog\":["+
                System.Text.Json.JsonSerializer.Serialize(extra)+",",StringComparison.Ordinal);
            Assert(modifiedRawLog!=original,"Additional raw DPF fixture evidence inserted");
            RejectArchive(()=>ObdJ1979DpfReportComparison.Replay(
                System.Text.Encoding.UTF8.GetBytes(modifiedRawLog),dpfVin),"Unlisted raw DPF observation rejected");
        }
        var withAttempts=System.Text.Encoding.UTF8.GetString(androidActive)
            .Replace("\"rawResponse\":\"480040000000\"","\"rawResponse\":\"480040000000\",\"rawAttempts\":[\"480040000000\"]",StringComparison.Ordinal)
            .Replace("\"rawResponse\":\"415104\"","\"rawResponse\":\"415104\",\"rawAttempts\":[\"415104\"]",StringComparison.Ordinal);
        Assert(ObdJ1979DpfReportComparison.Replay(System.Text.Encoding.UTF8.GetBytes(withAttempts),dpfVin).Tx==0x7E0,
            "Consistent additive attempt evidence accepted");
        RejectAndroid("\"rawResponse\":\"480040000000\"",
            "\"rawResponse\":\"480040000000\",\"rawAttempts\":[\"7F0811\",\"480040000000\"]","Pinned control retries rejected");
        RejectAndroid("\"rawResponse\":\"415104\"",
            "\"rawResponse\":\"415104\",\"rawAttempts\":[\"415105\"]","Pinned read attempt mismatch rejected");
        RejectAndroid("\"rawResponse\":\"415104\"",
            "\"rawResponse\":\"415104\",\"rawAttempts\":null","Invalid attempt field rejected");
        RejectAndroid("\"wireRecordCount\":1","\"wireRecordCount\":2","Repeated Android evidence rejected");
        RejectAndroid("\"eligibleForDecode\":true","\"eligibleForDecode\":false","Ineligible Android observation rejected");
        RejectAndroid("490201"+Convert.ToHexString(System.Text.Encoding.ASCII.GetBytes(dpfVin)),
            "490201"+Convert.ToHexString(System.Text.Encoding.ASCII.GetBytes("2G1FA1RXXR0123456")),"Android contradictory raw VIN rejected");
        var archiveDirectory=Path.Combine(Path.GetTempPath(),"camarodiag-dpf-test-"+Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(archiveDirectory);
        try{
            var firstFile=Path.Combine(archiveDirectory,"first.json");
            var secondFile=Path.Combine(archiveDirectory,"second.json");
            var outputFile=Path.Combine(archiveDirectory,"comparison.json");
            File.WriteAllBytes(firstFile,firstArchive);File.WriteAllBytes(secondFile,secondArchive);
            string[] arguments=[ObdJ1979DpfReportComparison.Command,"7E0","7E8",dpfVin,firstFile,secondFile,outputFile];
            Assert(ObdJ1979DpfReportComparison.Run([..arguments,"--adapter-index","0"])==2&&!File.Exists(outputFile),
                "Mixed CLI flags rejected before output");
            var wrongPair=arguments.ToArray();wrongPair[1]="7E1";wrongPair[2]="7E9";
            Assert(ObdJ1979DpfReportComparison.Run(wrongPair)==2&&!File.Exists(outputFile),"Independent CAN pair required");
            Assert(ObdJ1979DpfReportComparison.Run(arguments)==0,"Offline CLI produces comparison");
            using(var proof=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(outputFile))){
                var row=proof.RootElement.GetProperty("comparison");
                Assert(row.GetProperty("stateChange").GetString()=="OBSERVED_INACTIVE_TO_ACTIVE"&&
                    row.GetProperty("firstSha256").GetString()==comparison.FirstSha256&&
                    row.GetProperty("secondSha256").GetString()==comparison.SecondSha256,"Comparison JSON bound to both sources");
                Assert(!row.GetProperty("activationAuthorized").GetBoolean()&&
                    !row.GetProperty("regenerationCompletionVerified").GetBoolean(),"No completion or TX in exported proof");
            }
            var saved=File.ReadAllBytes(outputFile);
            Assert(ObdJ1979DpfReportComparison.Run(arguments)==2&&saved.SequenceEqual(File.ReadAllBytes(outputFile)),
                "Existing output unchanged");
            File.WriteAllBytes(secondFile,firstArchive);
            bool changed=false;
            try{ObdJ1979DpfReportComparison.WriteComparison(Path.Combine(archiveDirectory,"changed.json"),
                firstFile,secondFile,comparison);}catch(InvalidDataException){changed=true;}
            Assert(changed&&!File.Exists(Path.Combine(archiveDirectory,"changed.json")),"Changed archive prevents publication");
        }finally{Directory.Delete(archiveDirectory,true);}
        Assert(sent.Take(4).SequenceEqual(new[] { "0902", "03", "07", "0A" }), "identity and DTC priority");
        Assert(report.ObservedVin == "1G1FA1RXXR0123456", "actual VIN only");
        Assert(sent.Contains("010C") && !sent.Contains("010D"), "only advertised PID read");
        Assert(sent.Contains("0800") && !sent.Contains("0801") && !sent.Contains("04"),
            "no control execution or clear");
        Assert(report.Steps.Single(x => x.RequestHex == "0A").Status == "NOT_TESTED",
            "negative is not positive evidence");
        Assert(report.Steps.Single(x => x.RequestHex == "03").Status == "PASSED",
            "positive zero count is evidence");
        Assert(!sent.Contains("020000"), "no freeze-frame inventory without trigger");
        Assert(report.Inventory.Single(x=>x.Mode==1) is {State:"COMPLETE",VerifiedPages:1} p &&
            p.AdvertisedIds.SequenceEqual(new[]{1,12}),"Structured advertised PID inventory");
        Assert(report.Inventory.Single(x=>x.Mode==2).State=="NOT_APPLICABLE","Verified absence distinct from missing");
        Assert(report.DtcModes.Single(x=>x.Mode==3).Codes?.Count==0 &&
            report.DtcModes.Single(x=>x.Mode==10).Codes is null,"Positive empty DTC vs unknown");
        Assert(report.Measurements.Single(x=>x.Pid==12).Number==0,"Decoded zero RPM retained");
        Assert(report.MonitorAndInfoReads.Single() is
            {Mode:9,Identifier:2,InitialStatus:"PASSED",Observations.Count:1},
            "Advertised VIN binds the independently acquired initial observation");
        // A retained projection is a cache, not authority over the response bytes.
        var rpm=report.Steps.Single(x=>x.RequestHex=="010C");
        var replaced=report with {Steps=report.Steps.Select(x=>x==rpm?
            x with{ResponseHex="410C0FA0"}:x).ToArray()};
        Assert(replaced.Measurements.Single(x=>x.Pid==12).Number==1000,
            "Report measures current retained bytes, not stale zero-RPM cache");
        var malformedRpm=report with {Steps=report.Steps.Select(x=>x==rpm?
            x with{ResponseHex="410C0F"}:x).ToArray()};
        Assert(!malformedRpm.Measurements.Any(x=>x.Pid==12),
            "Truncated bytes cannot retain stale measurement");
        var dtc=report.Steps.Single(x=>x.RequestHex=="03");
        var failedDtc=report with {Steps=report.Steps.Select(x=>x==dtc?
            x with{Status="FAILED"}:x).ToArray()};
        Assert(failedDtc.DtcModes.Single(x=>x.Mode==3).Codes is null,
            "Failed DTC request cannot retain positive zero count");
        var pageRow=report.Steps.Single(x=>x.RequestHex=="0100");
        var invalidPage=report with {Steps=report.Steps.Select(x=>x==pageRow?
            x with{ResponseHex="412080100000"}:x).ToArray()};
        Assert(invalidPage.Inventory.Single(x=>x.Mode==1).State=="UNAVAILABLE",
            "Wrong page echo cannot retain cached inventory");
        var repeatedDtc=report with {Steps=report.Steps.Append(dtc).ToArray()};
        Assert(repeatedDtc.DtcModes.Single(x=>x.Mode==3) is {Codes:null,Status:"FAILED"},
            "Duplicate DTC records cannot claim an empty or complete result");
        var repeatedPage=report with {Steps=report.Steps.Append(pageRow).ToArray()};
        Assert(repeatedPage.Inventory.Single(x=>x.Mode==1) is {State:"UNAVAILABLE",VerifiedPages:0},
            "Duplicate support bitmap is unavailable, not an exception");
        var freezeTrigger=report.Steps.Single(x=>x.RequestHex=="020200");
        var repeatedTrigger=report with {Steps=report.Steps.Append(freezeTrigger).ToArray()};
        Assert(repeatedTrigger.Inventory.Single(x=>x.Mode==2).State=="UNAVAILABLE",
            "Duplicate freeze trigger cannot establish not applicable");
        var portable=ObdJ1979FunctionalScan.PortableReport(malformedRpm);
        using(var json=System.Text.Json.JsonDocument.Parse(System.Text.Json.JsonSerializer.Serialize(portable))){
            var row=json.RootElement.GetProperty("steps").EnumerateArray()
                .Single(x=>x.GetProperty("request_hex").GetString()=="010C");
            Assert(row.GetProperty("application_evidence").ValueKind==System.Text.Json.JsonValueKind.Null&&
                row.GetProperty("decoded").ValueKind==System.Text.Json.JsonValueKind.Null&&
                row.GetProperty("response_hex").GetString()=="410C0F",
                "Portable report preserves malformed bytes without stale projections");
        }
        var interruptedMonitors=ObdJ1979FunctionalScan.Run((request,timeout)=>
            Convert.ToHexString(request) switch {
                "0600"=>[0x46,0,0xC0,0,0,0],
                "0601"=>throw new IOException("Disconnected after discovery"),
                _=>Exchange(request,timeout)
            },()=>{},TimeSpan.FromMinutes(1));
        Assert(interruptedMonitors.MonitorAndInfoReads.Count==2 &&
            interruptedMonitors.MonitorAndInfoReads[0] is
                {Mode:6,Identifier:1,InitialStatus:"FAILED",Observations.Count:1} &&
            interruptedMonitors.MonitorAndInfoReads[1] is
                {Mode:6,Identifier:2,InitialStatus:"NOT_QUERIED",Observations.Count:0},
            "Advertised but unqueried monitors differ from transport failures");
        var conflictingReply=Convert.FromHexString("460101240064000000C80101240032000000C8");
        sent.Clear();
        var conflict=ObdJ1979FunctionalScan.Run((request,timeout)=>{
            var q=Convert.ToHexString(request);
            if(q=="0600"){sent.Add(q);return [0x46,0,0xC0,0,0,0];}
            if(q=="0601"){sent.Add(q);return conflictingReply;}
            return Exchange(request,timeout);
        },()=>{},TimeSpan.FromMinutes(1));
        Assert(!conflict.Completed&&conflict.StopReason=="INVALID_MODE06_SELECTED_DATA"&&
            sent.Last()=="0601"&&conflict.Steps.Last().Status=="FAILED"&&
            conflict.Steps.Last().ResponseHex==Convert.ToHexString(conflictingReply)&&
            conflict.Steps.Last().ApplicationEvidence is null&&conflict.MonitorTests.Count==0&&
            conflict.ScaledMonitorRecords.Count==0,"Contradictory selected Mode 06 stops scan, preserves raw bytes");
        foreach(var valid in new[]{"460101240064000000C80101240064000000C8",
            "460101240064000000C80101FF0032000000C8"}){
            var good=ObdJ1979FunctionalScan.Run((request,timeout)=>Convert.ToHexString(request) switch{
                "0600"=>[0x46,0,0x80,0,0,0],"0601"=>Convert.FromHexString(valid),
                _=>Exchange(request,timeout)},()=>{},TimeSpan.FromMinutes(1));
            Assert(good.Completed&&good.MonitorTests.Count==2&&good.ScaledMonitorRecords.Count==2,
                "Repeated coherent records or distinct UASID preserved");
        }
        var budgetGuard=interruptedMonitors with{
            Steps=interruptedMonitors.Steps.Select(step=>step.RequestHex=="0601"?
                step with{Status="NOT_TESTED",Detail="BUDGET_EXHAUSTED",ResponseHex=null,DurationMs=0}:step).ToArray()
        };
        Assert(budgetGuard.MonitorAndInfoReads[0] is
            {InitialStatus:"NOT_QUERIED",Observations.Count:1} &&
            budgetGuard.MonitorAndInfoReads[0].Observations[0].Detail=="BUDGET_EXHAUSTED",
            "A budget guard records why the request was not dispatched");


        Assert(report.Steps.Single(x=>x.RequestHex=="0101").ApplicationEvidence?.Readiness?.MilOn==false,
            "Readiness structured without claiming test results");

        {
            string dir=Path.Combine(Path.GetTempPath(),"j1979-portable-"+Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(dir);
            try{
                string path=Path.Combine(dir,"report.json");
                string[] args=["--interface","explicit-adapter","--tx","7E0","--rx","7E8","--output",path,
                    "--confirm-physical-channel","--budget","2.5","--vin","1G1FA1RXXR0123456"];
                var options=ObdJ1979FunctionalScan.ParsePortable(args);
                Assert(options is {Tx:0x7E0,Rx:0x7E8,BudgetMs:2500},"translated physical CLI arguments");
                Assert(ObdJ1979FunctionalScan.PythonPhysicalPair(0x18DAFDF1,0x18DAF1FD),"historical extended pair");
                Assert(!ObdJ1979FunctionalScan.PythonPhysicalPair(0x18DAF1F1,0x18DAF1F1)&&
                    !ObdJ1979FunctionalScan.PythonPhysicalPair(0x7DF,0x7E8),"functional broadcast and tester destination rejected");
                int opens=0,closes=0;
                ObdJ1979CanNetwork.IPhysicalSession Open(ObdJ1979FunctionalScan.PortableOptions o){
                    opens++;
                    Assert(File.Exists(o.Output),"output reserved before opening physical session");
                    return new PortableSession(Exchange,()=>closes++);
                }
                sent.Clear();
                var receipt=ObdJ1979FunctionalScan.ExecutePortable(options,"SYNTHETIC",Open,CancellationToken.None);
                Assert(Equals(receipt["completed"],true)&&opens==1&&closes==1,"portable physical receipt after close");
                Assert(Equals(receipt["vin_rechecked"],true)&&Equals(receipt["final_vin"],options.ExpectedVin)&&
                    sent.Count(x=>x=="0902")==2&&sent.Last()=="0902","same ECU VIN required at end of portable scan");
                using(var doc=System.Text.Json.JsonDocument.Parse(File.ReadAllText(path))){
                    var root=doc.RootElement;
                    Assert(root.GetProperty("schema").GetString()=="camarodiag-functional-j1979-can-v1"&&
                        root.GetProperty("transport").GetString()=="SYNTHETIC"&&
                        !root.GetProperty("physical_vehicle_verified").GetBoolean(),"native receipt does not invent Linux or hardware evidence");
                    Assert(root.GetProperty("steps")[0].GetProperty("decoded").GetString()==options.ExpectedVin,
                        "historical VIN decoded field");
                    var nrc=root.GetProperty("steps")[3].GetProperty("application_evidence");
                    Assert(nrc.GetProperty("shape").GetString()=="NEGATIVE"&&nrc.GetProperty("negative_response_code").GetInt32()==17&&
                        nrc.EnumerateObject().Count()==2,"historical negative response shape");
                    Assert(root.GetProperty("advertised_control_tests")[0].GetInt32()==1,"control discovery only");
                    var identity=root.GetProperty("monitor_and_info_reads")[0];
                    Assert(identity.GetProperty("mode").GetInt32()==9 &&
                        identity.GetProperty("identifier").GetInt32()==2 &&
                        identity.GetProperty("initial_status").GetString()=="PASSED" &&
                        identity.GetProperty("observations").GetArrayLength()==2 &&
                        identity.GetProperty("observations")[1].GetProperty("response_hex").GetString()==
                            Convert.ToHexString(new byte[]{0x49,2,1}.Concat(
                                System.Text.Encoding.ASCII.GetBytes(options.ExpectedVin!)).ToArray()),
                        "VIN recheck remains distinct from initial observation in JSON");

                }
                var prior=File.ReadAllBytes(path);
                bool collided=false;
                try{ObdJ1979FunctionalScan.ExecutePortable(options,"SYNTHETIC",Open,CancellationToken.None);}
                catch(IOException){collided=true;}
                Assert(collided&&opens==1&&File.ReadAllBytes(path).SequenceEqual(prior),"exclusive physical report");
                var closeFailure=options with{Output=Path.Combine(dir,"close-failure.json")};
                var failed=ObdJ1979FunctionalScan.ExecutePortable(closeFailure,"SYNTHETIC",
                    _=>new PortableSession(Exchange,()=>throw new IOException("close failure")),CancellationToken.None);
                Assert(Equals(failed["completed"],false)&&Equals(failed["transport_error"],"IOException")&&
                    ((System.Collections.IEnumerable)failed["steps"]!).Cast<object>().Any(),
                    "close failure preserves acquired evidence and marks campaign incomplete");
                int vinReads=0;
                var changed=options with{Output=Path.Combine(dir,"changed-vin.json")};
                var changedReport=ObdJ1979FunctionalScan.ExecutePortable(changed,"SYNTHETIC",
                    _=>new PortableSession((request,timeout)=>{
                        if(request.SequenceEqual(new byte[]{9,2})&&++vinReads==2)
                            return [0x49,2,1,..System.Text.Encoding.ASCII.GetBytes("1G1FF3D36C9104199")];
                        return Exchange(request,timeout);
                    },()=>{}),CancellationToken.None);
                Assert(Equals(changedReport["completed"],false)&&Equals(changedReport["vin_rechecked"],false)&&
                    Equals(changedReport["stop_reason"],"FINAL_VIN_MISMATCH")&&vinReads==2,
                    "changed final VIN retains raw receipt without identity claim");
                var absent=options with{Output=Path.Combine(dir,"no-final-vin.json")};
                vinReads=0;
                var absentReport=ObdJ1979FunctionalScan.ExecutePortable(absent,"SYNTHETIC",
                    _=>new PortableSession((request,timeout)=>{
                        if(request.SequenceEqual(new byte[]{9,2})&&++vinReads==2)
                            return [0x7F,9,0x31];
                        return Exchange(request,timeout);
                    },()=>{}),CancellationToken.None);
                Assert(Equals(absentReport["completed"],false)&&Equals(absentReport["stop_reason"],"FINAL_VIN_UNVERIFIED")&&
                    Equals(absentReport["vin_rechecked"],false),"missing final VIN is incomplete");
                var cancel=options with{Output=Path.Combine(dir,"cancel.json")};
                var interrupted=ObdJ1979FunctionalScan.ExecutePortable(cancel,"SYNTHETIC",
                    _=>throw new Exception("unexpected open"),new CancellationToken(true));
                Assert(Equals(interrupted["cancelled"],true)&&Equals(interrupted["stop_reason"],"CANCELLED"),
                    "cancelled before opening physical channel");
            }finally{Directory.Delete(dir,true);}
        }

        {
            string[] vendorArgs=["scan-can","--adapter-index","0","--protocol","33","--tx","7E0",
                "--rx","7E8","--confirm-physical-channel","--output","scan.json","--budget","2.5"];
            var vendor=ObdJ1979FunctionalScan.ParseVendor(vendorArgs);
            Assert(vendor.AdapterIndex==0&&vendor.Profile==33&&vendor.Portable.BudgetMs==2500&&
                vendor.Portable.Interface=="J2534:0","Windows physical command contract");
            var millisecondArgs=vendorArgs.Select(x=>x=="--budget"?"--budget-ms":x=="2.5"?"2500":x).ToArray();
            Assert(ObdJ1979FunctionalScan.ParseVendor(millisecondArgs).Portable.BudgetMs==2500,
                "Linux-compatible millisecond budget alias");
            foreach(string[] invalidVendorArgs in new string[][]{
                [..vendorArgs,"--adapter-index","1"],
                [..vendorArgs,"--budget-ms","2500"],
                [..vendorArgs,"--interface","can0"],
                vendorArgs.Where(x=>x!="--confirm-physical-channel").ToArray(),
                vendorArgs.Select(x=>x=="33"?"34":x).ToArray(),
                vendorArgs.Select(x=>x=="7E0"?"7DF":x).ToArray()
            }){
                bool rejected=false;
                try{ObdJ1979FunctionalScan.ParseVendor(invalidVendorArgs);}catch(ArgumentException){rejected=true;}
                Assert(rejected,"Reject invalid vendor command without touching hardware");
            }
        }

        var rawReport=ObdJ1979FunctionalScan.Run((request,timeout)=>
            Convert.ToHexString(request) switch {
                "0100"=>[0x41,0,0x80,0,0,0x01],
                "0120"=>[0x41,0x20,0x80,0,0,0],
                "0121"=>[0x41,0x21,0,1],
                "0101"=>[0x41,1,0,0,0,0],
                "0900"=>[0x49,0,0x80,0,0,0],
                "0901"=>[0x49,1,1],
                _=>Exchange(request,timeout)
            },()=>{},TimeSpan.FromMinutes(1));
        Assert(rawReport.Steps.Single(x=>x.RequestHex=="0901") is
            {Status:"RAW",ApplicationEvidence:{Shape:"RAW",Measurement:null}},
            "unknown InfoType retained as raw, not passed");
        Assert(rawReport.Measurements.Any(x=>x.Pid==0x21),"known measurement remains typed");

        byte[] extendedResponse = [0x49,8,16,0xff,0xff,0x9c,0x40,0,12,0,6,0,1,0,0,
            ..new byte[20]];
        var extendedReport=ObdJ1979FunctionalScan.Run((request,timeout)=>
            Convert.ToHexString(request) switch {
                "0900"=>[0x49,0,0x41,0,0,0],
                "0908"=>extendedResponse,
                _=>Exchange(request,timeout)
            },()=>{},TimeSpan.FromMinutes(1));
        var iptStep=extendedReport.Steps.Single(s=>s.RequestHex=="0908");
        var repeatedIpt=extendedReport with {Steps=extendedReport.Steps.Append(iptStep).ToArray()};
        Assert(repeatedIpt.ExtendedVehicleInfo.Count==1,"Identical IPT records projected once");
        var changedIptBytes=extendedResponse.ToArray();changedIptBytes[6]^=1;
        foreach(var contradiction in new[]{
            iptStep with {ResponseHex=Convert.ToHexString(changedIptBytes)},
            iptStep with {Status="FAILED"},
            iptStep with {ResponseHex=null}
        }){
            var iptConflict=extendedReport with {Steps=extendedReport.Steps.Append(contradiction).ToArray()};
            Assert(iptConflict.ExtendedVehicleInfo.Count==0&&iptConflict.Steps.Count==extendedReport.Steps.Count+1,
                "Conflicting IPT observations retained but not projected");
        }
        var ipt=extendedReport.ExtendedVehicleInfo.Single();
        Assert(ipt is {GeneralDenominator:65535,IgnitionCycles:40000,CounterCount:16} &&
            ipt.Monitors is {Count:>1} monitors && monitors[0] is {Ratio:2d} && monitors[1].Ratio is null,
            "Extended IPT engineering view is independent of CJ/1 historical RAW state");
        Assert(extendedReport.Steps.Single(x=>x.RequestHex=="0908") is {Status:"RAW",Detail:"EXTENDED_INFOTYPE_DECODED"},
            "Retain historical application shape");
        Assert(ObdJ1979Interpretation.Interpret([9,8],extendedResponse).Description.Contains("catalyst-bank-1=12/6"),
            "Console displays counters");
        var invalid=ObdJ1979FunctionalScan.Run((request,timeout)=>
            Convert.ToHexString(request) switch {
                "0900"=>[0x49,0,0x41,0,0,0],
                "0908"=>extendedResponse[..^1],
                _=>Exchange(request,timeout)
            },()=>{},TimeSpan.FromMinutes(1));
        Assert(invalid.ExtendedVehicleInfo.Count==0 &&
            invalid.Steps.Single(x=>x.RequestHex=="0908").Status=="FAILED",
            "Malformed extended counter vector rejected");
        byte[] NewInfo(string q)=>q switch{
            "0910"=>[0x49,0x10,1,2],
            "0911"=>[0x49,0x11,1,..System.Text.Encoding.ASCII.GetBytes("GTR_001.002")],
            "0912"=>[0x49,0x12,1,9,0x56],
            _=>throw new InvalidOperationException()
        };
        var newInfo=ObdJ1979FunctionalScan.Run((request,timeout)=>
            Convert.ToHexString(request) switch{
                "0900"=>[0x49,0,0x40,0x01,0xC0,0],
                "0910" or "0911" or "0912"=>NewInfo(Convert.ToHexString(request)),
                _=>Exchange(request,timeout)
            },()=>{},TimeSpan.FromMinutes(1));
        Assert(newInfo.Completed&&newInfo.AdditionalMode09Records.Select(r=>r.Values.Single())
            .SequenceEqual(new[]{"2","GTR_001.002","2390"}),"Additional Mode 09 records reach current scan");
        Assert(!ObdJ1979FunctionalScan.PortableReport(newInfo).ContainsKey("additional_mode09_records"),
            "Historical portable report retains its contract");
        var newRow=newInfo.Steps.Single(s=>s.RequestHex=="0910");
        var contradicted=newInfo with{Steps=newInfo.Steps.Append(newRow with{ResponseHex="49100103"}).ToArray()};
        Assert(contradicted.AdditionalMode09Records.All(r=>r.InfoType!=0x10),"Contradictory InfoType is not projected");
        var unsupported=newInfo with{Steps=newInfo.Steps.Select(s=>s.RequestHex=="0900"?
            s with{ResponseHex="490040000000"}:s).ToArray()};
        Assert(unsupported.AdditionalMode09Records.Count==0,"Unadvertised InfoTypes are not projected");
        foreach(string bad in new[]{"0910","0911","0912"}){
            var invalidInfo=ObdJ1979FunctionalScan.Run((request,timeout)=>
                Convert.ToHexString(request) switch{
                    "0900"=>[0x49,0,0x40,0x01,0xC0,0],
                    "0910" or "0911" or "0912"=>Convert.ToHexString(request)==bad?
                        NewInfo(bad)[..^1]:NewInfo(Convert.ToHexString(request)),
                    _=>Exchange(request,timeout)
                },()=>{},TimeSpan.FromMinutes(1));
            Assert(invalidInfo.Steps.Single(s=>s.RequestHex==bad).Status=="FAILED"&&
                invalidInfo.AdditionalMode09Records.All(r=>r.RequestHex!=bad),
                "Malformed additional InfoType is not projected");
        }
        foreach(int value in Enumerable.Range(0,256)){
            byte v=(byte)value;
            Assert(ObdJ1979OperatingContext.ValidReadiness([v,0,0,0]),"MIL/DTC octet fully defined");
            Assert(ObdJ1979OperatingContext.ValidReadiness([0,v,0,0])==((v&0x80)==0),"Readiness B reserved bit");
            foreach(byte b in new byte[]{0,8}){
                int reserved=b==8?0x14:0x10;
                Assert(ObdJ1979OperatingContext.ValidReadiness([0,b,v,0])==((v&reserved)==0),"Readiness C layout");
                Assert(ObdJ1979OperatingContext.ValidReadiness([0,b,0,v])==((v&reserved)==0),"Readiness D layout");
            }
        }
        var invalidReadiness=ObdJ1979FunctionalScan.Run((request,timeout)=>
            Convert.ToHexString(request)=="0101"?[0x41,1,0xff,8,4,0]:Exchange(request,timeout),
            ()=>{},TimeSpan.FromMinutes(1));
        Assert(invalidReadiness.Steps.Single(x=>x.RequestHex=="0101") is
            {Status:"FAILED",ResponseHex:"4101FF080400",ApplicationEvidence:null},
            "Malformed live readiness cannot become verified but raw evidence remains");
        var malformed = ObdJ1979FunctionalScan.Run((request, _) =>
            request[0] == 1 ? [0x41, 0x20, 0, 0, 0, 0] : [0x7F, request[0], 0x11],
            () => {}, TimeSpan.FromMinutes(1));
        Assert(malformed.Steps.Single(x => x.RequestHex == "0100").Status == "FAILED", "wrong identifier rejected");
        Assert(malformed.ObservedVin is null, "missing VIN not inferred");
        Assert(malformed.Inventory.Single(x=>x.Mode==1).State=="UNAVAILABLE","Invalid page is not complete");
        var faultCalls = 0;
        var partial = ObdJ1979FunctionalScan.Run((request, _) =>
        {
            faultCalls++;
            if (faultCalls == 1)
                return [0x49, 2, 1, ..System.Text.Encoding.ASCII.GetBytes("1G1FA1RXXR0123456")];
            throw new IOException("Disconnected");
        }, () => {}, TimeSpan.FromMinutes(1));
        Assert(faultCalls == 2 && !partial.Completed && partial.StopReason == "TRANSPORT_ERROR",
            "terminal transport failure stops all following requests");
        Assert(partial.ObservedVin == "1G1FA1RXXR0123456" && partial.Steps.Count == 2 &&
            partial.Steps[1].Status == "FAILED", "partial evidence retained");
        var tx = 0;
        try
        {
            ObdJ1979FunctionalScan.Run((_, _) => { tx++; return [0x41, 0, 0, 0, 0, 0]; },
                () => { if (tx != 0) throw new OperationCanceledException(); }, TimeSpan.FromMinutes(1));
            throw new InvalidOperationException("Cancellation not propagated.");
        }
        catch (OperationCanceledException) { Assert(tx == 1, "no late request after cancellation"); }

        sent.Clear();
        var wrongVin=ObdJ1979FunctionalScan.Run(Exchange,()=>{},TimeSpan.FromMinutes(1),
            expectedVin:"1FA6P8TH0L5100000");
        Assert(!wrongVin.Completed&&wrongVin.VinMatch=="MISMATCH"&&sent.SequenceEqual(new[]{"0902"}),
            "expected VIN mismatch stops before subsequent requests");
        sent.Clear();
        var noVin=ObdJ1979FunctionalScan.Run((request,_)=>{
            sent.Add(Convert.ToHexString(request));return [0x7F,9,0x11];
        },()=>{},TimeSpan.FromMinutes(1),expectedVin:"1G1FA1RXXR0123456");
        Assert(noVin.VinMatch=="UNVERIFIED"&&!noVin.Completed&&sent.Count==1,"missing VIN stops scoped campaign");
        int cancelCalls=0;
        var cancelled=ObdJ1979FunctionalScan.Run((request,timeout)=>{
            cancelCalls++;
            return Exchange(request,timeout);
        },()=>{if(cancelCalls==2)throw new OperationCanceledException();},
            TimeSpan.FromMinutes(1),retainCancelledEvidence:true);
        Assert(cancelCalls==2&&cancelled.Cancelled&&!cancelled.Completed&&
            cancelled.Steps.Count==1&&cancelled.ObservedVin=="1G1FA1RXXR0123456",
            "operator cancellation preserves only accepted prefix");
        return checks;
    }
}
