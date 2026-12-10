namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979EvapTestSelfTests
{
    internal static int Run()
    {
        int checks = ObdJ1979DpfRegenerationSimulationSelfTests.Run();
        void Assert(bool condition, string name)
        {
            checks++;
            if (!condition) throw new InvalidOperationException("EVAP recipe test: " + name);
        }
        for (var tid = 0; tid <= 255; tid++){
            Assert((ObdJ1979Mode08Definition.Key((byte)tid) is not null) == (tid is 1 or 2), "historical catalogue");
            Assert((ObdJ1979Mode08Definition.DocumentaryKey((byte)tid) is not null)==(tid is 1 or 2 or 3),
                "documentary inventory catalogue");
        }
        Assert(ObdJ1979Mode08Definition.DocumentaryKey(3)=="inducement-system-reinitialization","documentary TID 03");
        Assert(!StandardObdPhysicalPolicy.AllowsRead([8,3]),"TID 03 is not a read command");
        for(var tid=0;tid<=255;tid++)foreach(var legacy in new[]{false,true}){
            var request=ObdJ1979Mode08Definition.RequestPayload((byte)tid,legacy);
            if(tid is not (1 or 2)){
                Assert(request is null,"Reserved TID has no standard request");
                continue;
            }
            byte[] expected=legacy?[8,(byte)tid,0,0,0,0,0]:[8,(byte)tid];
            Assert(request is not null&&request.SequenceEqual(expected),"Exact F1 request");
            var response=expected.ToArray();response[0]=0x48;
            Assert(ObdJ1979Mode08Definition.ClassifyExchange(expected,legacy,response).Outcome=="ACKNOWLEDGED","Correlated exchange");
            Assert(ObdJ1979Mode08Definition.ClassifyExchange(expected,!legacy,response).Reason=="INVALID_OR_INCOMPLETE_REQUEST","Wrong transport layout");
            Assert(ObdJ1979Mode08Definition.ClassifyExchange([..expected,0],legacy,response).Reason=="INVALID_OR_INCOMPLETE_REQUEST","Trailing request byte");
            var wrongService=expected.ToArray();wrongService[0]=9;
            Assert(ObdJ1979Mode08Definition.ClassifyExchange(wrongService,legacy,response).Reason=="INVALID_OR_INCOMPLETE_REQUEST","Wrong request service");
            if(legacy){
                var filler=expected.ToArray();filler[6]=1;
                Assert(ObdJ1979Mode08Definition.ClassifyExchange(filler,true,response).Reason=="INVALID_OR_INCOMPLETE_REQUEST","Nonzero request filler");
            }
        }
        foreach (byte tid in new byte[]{1,2})
        {
            ObdJ1979Mode08Definition.Reply Reply(bool legacy,params byte[] bytes) =>
                ObdJ1979Mode08Definition.Classify(tid,legacy,bytes);
            Assert(Reply(false,0x48,tid).Outcome=="ACKNOWLEDGED","CAN acknowledgement");
            Assert(Reply(true,0x48,tid,0,0,0,0,0).Outcome=="ACKNOWLEDGED","legacy acknowledgement");
            Assert(Reply(false,0x7F,8,0x22).Reason=="NRC_22","CAN refusal");
            Assert(Reply(true,0x48,tid,0x9A,0,0,0,0).Reason=="LEGACY_DATA_A_9A","legacy refusal reason retained");
            foreach (var legacy in new[]{false,true})
            {
                for(int nrc=0;nrc<=255;nrc++){
                    var result=Reply(legacy,0x7F,8,(byte)nrc);
                    Assert(result.Outcome==(nrc is 0 or 0x78?"UNCERTAIN":"REFUSED"),"NRC finality");
                    Assert(result.Reason==(nrc switch{0=>"INVALID_OR_INCOMPLETE_RESPONSE",
                        0x78=>"NRC_78_PENDING",_=>$"NRC_{nrc:X2}"}),"NRC reason");
                }
                Assert(Reply(legacy,0x7F,8,0x78,0).Reason=="INVALID_OR_INCOMPLETE_RESPONSE","Malformed pending");
                Assert(Reply(legacy,0x7F,9,0x78).Reason=="INVALID_OR_INCOMPLETE_RESPONSE","Wrong service pending");
                Assert(Reply(legacy,0x7F,9,0x22).Outcome=="UNCERTAIN","unrelated service");
                Assert(Reply(legacy).Outcome=="UNCERTAIN","missing response");
            }
            Assert(Reply(false,0x48,(byte)(3-tid)).Outcome=="UNCERTAIN","wrong TID");
            Assert(Reply(false,0x48,tid,0).Outcome=="UNCERTAIN","extra CAN byte");
            Assert(Reply(true,0x48,tid,0,0,1,0,0).Outcome=="UNCERTAIN","legacy filler");
            Assert(Reply(true,0x48,tid).Outcome=="UNCERTAIN","truncated legacy");
        }
        Assert(ObdJ1979Mode08Definition.Classify(3,false,[0x48,3]).Outcome=="UNCERTAIN","unknown TID");
        ObdJ1979Mode08Definition.DpfObservation Row(byte mode,byte id,params byte[] bytes)=>
            new([mode,id],[(byte)(mode+0x40),id,..bytes],true);
        var iBitmap=Row(8,0,0x20,0,0,0);
        var legacyInducement=new ObdJ1979Mode08Definition.DpfObservation(
            [8,0,0,0,0,0,0],[0x48,0,0,0x20,0,0,0],true);
        var legacyAssessment=ObdJ1979Mode08Definition.AssessInducement([legacyInducement],true);
        Assert(legacyAssessment.Support=="ADVERTISED"&&!legacyAssessment.ActivationAuthorized,
            "Legacy TID 03 inventory");
        Assert(ObdJ1979Mode08Definition.AssessInducement([legacyInducement]).Support=="UNVERIFIED","CAN cannot admit legacy page");
        Assert(ObdJ1979Mode08Definition.AssessInducement([legacyInducement,legacyInducement],true).Support=="UNVERIFIED","Duplicate legacy inventory");
        Assert(ObdJ1979Mode08Definition.AssessInducement([legacyInducement with {Response=[0x48,0,1,0x20,0,0,0]}],true).Support=="UNVERIFIED","Invalid legacy fixed byte");
        Assert(ObdJ1979Mode08Definition.AssessInducement([legacyInducement with {Response=[0x48,0,0,0,0,0,0]}],true).Support=="NOT_ADVERTISED","Legacy TID absent");
        Assert(ObdJ1979Mode08Definition.AssessInducement([legacyInducement with {Accepted=false}],true).Support=="UNVERIFIED","Unaccepted legacy page");
        var iLamps=Row(1,0xC8,0x24);
        var iNox=Row(1,0x94,1,1,0,0,0,0,0,0,0,0,0,0);
        var iPart=Row(1,0xC6,1,1,0,0,0,0,0,0);
        var iScr=Row(1,0x88,0x81,0,0,0,0,0,0,0,0,0,0,0,0);
        var scr=ObdJ1979Mode08Definition.AssessInducement([iBitmap,iScr]);
        Assert(scr.States.Single(s=>s.Name=="scr-inducement-active").State=="ACTIVE"&&
            scr.Measurements.Count==5&&!scr.ActivationAuthorized,"Historical SCR evidence");
        Assert(ObdJ1979Mode08Definition.AssessInducement([iBitmap,iScr,iScr]).States.Count==0,"Duplicate SCR evidence");
        var badScr=Row(1,0x88,1,0,0,0,0,0,0,0,0,0,0,0,0);
        var invalidScr=ObdJ1979Mode08Definition.AssessInducement([iBitmap,badScr]);
        Assert(invalidScr.States.Count==0&&invalidScr.Measurements.Count==0,"Invalid SCR state");
        var inducement=ObdJ1979Mode08Definition.AssessInducement([iBitmap,iLamps,iNox,iPart]);
        Assert(inducement.Support=="ADVERTISED"&&!inducement.ActivationAuthorized&&
            inducement.Reason=="WIRE_CONTRACT_AND_OEM_CONDITIONS_REQUIRED","TID 03 documentary support only");
        Assert(inducement.States.Single(s=>s.Name=="nox-warning").State=="ACTIVE"&&
            inducement.States.Single(s=>s.Name=="particulate-warning").State=="ACTIVE"&&
            inducement.States.Single(s=>s.Name=="particulate-control-warning-lamp").State=="BLINK","Inducement states");
        Assert(ObdJ1979Mode08Definition.AssessInducement([iBitmap,iBitmap]).Support=="UNVERIFIED","Duplicate bitmap");
        Assert(ObdJ1979Mode08Definition.AssessInducement([iBitmap,iLamps,iLamps]).States.Count==0,"Duplicate state");
        Assert(ObdJ1979Mode08Definition.AssessInducement([iBitmap,iLamps with {Accepted=false}]).States.Count==0,"Failed state");
        var bitmap=Row(8,0,0x40,0,0,0);
        var fuel=Row(1,0x51,4);
        var state=Row(1,0x8B,3,2,0,0,0,0,0);
        var speed=Row(1,0x0D,0);
        var rpm=Row(1,0x0C,0x0C,0x80);
        ObdJ1979Mode08Definition.DpfObservation[] baseline=[bitmap,fuel,state,speed,rpm];
        var assessment=ObdJ1979Mode08Definition.AssessDpf(baseline);
        var active=assessment with {Regeneration="IN_PROGRESS"};
        Assert(ObdJ1979Mode08Definition.CompareDpfState(assessment,active)=="OBSERVED_INACTIVE_TO_ACTIVE","Observed activation only");
        Assert(ObdJ1979Mode08Definition.CompareDpfState(active,assessment)=="OBSERVED_ACTIVE_TO_INACTIVE","Observed cessation only");
        Assert(ObdJ1979Mode08Definition.CompareDpfState(active,active)=="NO_OBSERVED_STATE_CHANGE","No observed state change");
        Assert(ObdJ1979Mode08Definition.CompareDpfState(assessment,active with {FuelType=1})=="FUEL_TYPE_CHANGED","Fuel mismatch");
        foreach(var invalid in new[]{active with {FuelType=null},active with {Regeneration="UNVERIFIED"},
            active with {Regeneration="UNKNOWN"},active with {Support="NOT_ADVERTISED"}}){
            Assert(ObdJ1979Mode08Definition.CompareDpfState(assessment,invalid)=="INSUFFICIENT_EVIDENCE","Incomplete second observation");
            Assert(ObdJ1979Mode08Definition.CompareDpfState(invalid,active)=="INSUFFICIENT_EVIDENCE","Incomplete first observation");
        }
        Assert(!active.ActivationAuthorized&&!assessment.ActivationAuthorized,"Comparison never authorizes TX");
        Assert(assessment.Support=="ADVERTISED"&&assessment.FuelType==4&&assessment.Regeneration=="NOT_IN_PROGRESS"&&
            assessment.RegenerationType=="ACTIVE"&&assessment.SpeedKmh==0&&assessment.Rpm==800&&
            assessment.Reason=="OEM_CONDITIONS_REQUIRED"&&!assessment.ActivationAuthorized,"DPF baseline not authorization");
        Assert(ObdJ1979Mode08Definition.AssessDpf([Row(8,0,0x80,0,0,0)]).Reason=="TID_02_NOT_ADVERTISED","TID 01 does not advertise TID 02");
        var pressure=Row(1,0x7A,1,0xFF,0x9C,0,0,0,0);
        var thermal=Row(1,0x7C,1,0x01,0xF4,0,0,0,0,0,0);
        var egt=Row(1,0x98,1,0x01,0xF4,0,0,0,0,0,0);
        var stats=Row(1,0x8B,0x70,0,255,1,44,0,100);
        var particles=Row(1,0x86,3,0,80,0,160);
        var counters=Row(1,0xC6,0x0E,0,0,5,0,6,0,7);
        var extra=ObdJ1979Mode08Definition.AssessDpf([particles,counters]);
        var extraValues=extra.Measurements.ToDictionary(s=>s.Name);
        Assert(extraValues.Count==5&&extraValues["pm-mass-concentration-bank-1-sensor-1"].Number==1&&
            extraValues["pm-mass-concentration-bank-2-sensor-1"].Number==2&&
            extraValues["dpf-removal-blocked-engine-hours"].Number==5&&
            extraValues["particulate-control-monitoring-fault-engine-hours"].Number==7&&
            !extra.ActivationAuthorized,"Additional particulate evidence");
        Assert(ObdJ1979Mode08Definition.AssessDpf([particles,particles,counters with {Accepted=false}]).Measurements.Count==0,
            "Ambiguous or rejected particulate evidence");
        var thermalReport=ObdJ1979Mode08Definition.AssessDpf([pressure,thermal,egt,stats]);
        var values=thermalReport.Measurements.ToDictionary(s=>s.Name);
        Assert(values.Count==6&&values["dpf-bank-1-delta"].Number==-1&&
            values["dpf-bank-1-inlet-temperature"].Number==10&&values["egt-bank-1-sensor-5"].Number==10&&
            values["dpf-regeneration-trigger"].Number==100&&values["dpf-regeneration-interval"].Number==300&&
            values["dpf-regeneration-distance"].Number==100&&!thermalReport.ActivationAuthorized&&
            thermalReport.Regeneration=="UNVERIFIED","Independent DPF and EGT signals, no fabricated state");
        Assert(ObdJ1979Mode08Definition.AssessDpf([pressure,pressure]).Measurements.Count==0&&
            ObdJ1979Mode08Definition.AssessDpf([pressure with {Accepted=false}]).Measurements.Count==0&&
            ObdJ1979Mode08Definition.AssessDpf([Row(1,0x7A,0x80,0,0,0,0,0,0)]).Measurements.Count==0,
            "No duplicated or invalid DPF measurements");
        Assert(ObdJ1979Mode08Definition.AssessDpf([..baseline,bitmap]).Reason=="TID_02_UNVERIFIED","duplicate bitmap");
        Assert(ObdJ1979Mode08Definition.AssessDpf([..baseline,state]).Reason=="OPERATING_EVIDENCE_INCOMPLETE","duplicate status");
        Assert(ObdJ1979Mode08Definition.AssessDpf([bitmap,fuel,state,speed,rpm with {Accepted=false}]).Reason=="OPERATING_EVIDENCE_INCOMPLETE","unaccepted rpm");
        for(int a=0;a<256;a++)for(int b=0;b<256;b++){
            var r=ObdJ1979Mode08Definition.AssessDpf([Row(1,0x8B,(byte)a,(byte)b,0,0,0,0,0)]);
            bool valid=(a&0x80)==0&&(b&0xF0)==0;
            Assert(r.Regeneration==(!valid||(a&1)==0?"UNVERIFIED":(b&1)!=0?"IN_PROGRESS":"NOT_IN_PROGRESS")&&
                r.RegenerationType==(!valid||(a&2)==0?"UNVERIFIED":(b&2)!=0?"ACTIVE":"PASSIVE")&&
                !r.ActivationAuthorized,"8B support and reserved bits");
        }
        Assert(ObdJ1979Mode08Definition.AssessDpf([bitmap,fuel,Row(1,0x8B,1,1,0,0,0,0,0),speed,rpm]).Reason==
            "REGENERATION_ALREADY_IN_PROGRESS","observed running regeneration");
        ObdJ1979Mode08Definition.DpfObservation legacyBitmap=new([8,0,0,0,0,0,0],[0x48,0,0,0x40,0,0,0],true);
        Assert(ObdJ1979Mode08Definition.AssessDpf([legacyBitmap],true).Support=="ADVERTISED"&&
            ObdJ1979Mode08Definition.AssessDpf([legacyBitmap]).Support=="UNVERIFIED"&&
            ObdJ1979Mode08Definition.AssessDpf([legacyBitmap with {Response=[0x48,0,1,0x40,0,0,0]}],true).Support=="UNVERIFIED",
            "legacy support layout");
        foreach(var legacy in new[]{false,true}){
            string Page(byte basis,string bitmap)=>$"48{basis:X2}"+(legacy?"00":"")+bitmap;
            var events=ObdJ1979Mode08Definition.InventoryEvents(Page(0,"E0000000"),true,legacy:legacy);
            Assert(events.Length==3&&events[0].Status==ObdJ1979Mode08Definition.TidStatus.SUPPORTED_VERIFIED&&
                events.Skip(1).All(e=>e.Status==ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED&&!e.ExecutionAuthorized),
                "Inventory support remains distinct from permission");
            var absent=ObdJ1979Mode08Definition.InventoryEvents(Page(0,"00000000"),true,legacy:legacy);
            Assert(absent.All(e=>e.Status==ObdJ1979Mode08Definition.TidStatus.UNSUPPORTED),"Valid empty bitmap");
            foreach(var bad in new[]{Page(0,"E0000000")+"00",Page(0x20,"E0000000"),"GG"+Page(0,"E0000000")[2..]})
                Assert(ObdJ1979Mode08Definition.InventoryEvents(bad,true,legacy:legacy).All(e=>e.Status==
                    ObdJ1979Mode08Definition.TidStatus.UNKNOWN),"Malformed inventory remains unknown");
            Assert(ObdJ1979Mode08Definition.InventoryEvents(Page(0,"E0000000"),false,legacy:legacy).All(e=>e.Status==
                ObdJ1979Mode08Definition.TidStatus.UNKNOWN),"Rejected inventory remains unknown");
            Assert(ObdJ1979Mode08Definition.InventoryEvents(Page(0xE0,"00000002"),true,0xE0,legacy).Single().Tid==255,
                "Final page preserves TID FF");
            Assert(ObdJ1979Mode08Definition.InventoryEvents(Page(0xE0,"80000001"),true,0xE0,legacy).Length==0,
                "Final page cannot wrap");
            Assert(ObdJ1979Mode08Definition.InventoryEvents(Page(0xFF,"80000000"),true,0xFF,legacy).Length==0,
                "Unaligned page rejected");
        }
        Assert(ObdJ1979Mode08Definition.InventoryEvents("480001E0000000",true,legacy:true).All(e=>e.Status==
            ObdJ1979Mode08Definition.TidStatus.UNKNOWN),"Legacy reserved byte rejected");
        const string vin = "1G1FA1RXXR0123456";
        var sent = new List<string>();
        var replies = new Dictionary<string, byte[]>
        {
            ["0902"] = [0x49, 2, 1, ..System.Text.Encoding.ASCII.GetBytes(vin)],
            ["0800"] = [0x48, 0, 0x80, 0, 0, 0],
            ["010D"] = [0x41, 0x0D, 0],
            ["010C"] = [0x41, 0x0C, 0, 0]
        };
        byte[] Read(byte[] request, int _) {
            var hex = Convert.ToHexString(request);
            sent.Add(hex);
            return replies[hex];
        }
        int commands = 0;
        byte[] Send() { commands++; return [0x48, 0x01]; }
        ObdJ1979EvapTest.Result Run(string expected = vin, Func<byte[]>? transmit = null) =>
            ObdJ1979EvapTest.Run(expected, true, true, true, () => {}, Read, transmit ?? Send);

        foreach (var (primary, ok, yes) in new[] { (false,true,true), (true,false,true), (true,true,false) })
        {
            try
            {
                ObdJ1979EvapTest.Run(vin, primary, ok, yes, () => {}, Read, Send);
                throw new InvalidOperationException("No consent gate.");
            }
            catch (UnauthorizedAccessException) { Assert(sent.Count == 0 && commands == 0, "no TX without consent"); }
        }
        var mismatch = Run("1G1FA1RXXR0123457");
        Assert(!mismatch.CommandAttempted && mismatch.Reason == "VIN_MISMATCH" && commands == 0,
            "different vehicle denied");
        replies["0800"] = [0x48, 0, 0, 0, 0, 0];
        Assert(Run().Reason == "TID_01_NOT_ADVERTISED" && commands == 0, "unadvertised test denied");
        replies["0800"] = [0x48, 0, 0x80, 0, 0, 0];
        replies["010C"] = [0x41, 0x0C, 0, 1];
        Assert(Run().Reason == "STATIONARY_EVIDENCE_REQUIRED" && commands == 0, "running engine denied");
        replies["010C"] = [0x41, 0x0C, 0, 0];
        sent.Clear();
        var pass = Run();
        Assert(pass.Outcome == "ACKNOWLEDGED" && commands == 1 && pass.CommandAttempted &&
            sent.SequenceEqual(new[] { "0902", "0800", "010D", "010C" }), "one consented request");
        Assert(pass.Exchanges.Last() == new ObdJ1979EvapTest.ExchangeEvidence("0801", "4801"),
            "actual ACK retained");
        var refusal = Run(transmit: () => { commands++; return [0x7F, 8, 0x22]; });
        Assert(refusal.Outcome == "REFUSED" && commands == 2, "ECU refuses conditions");
        var lost = Run(transmit: () => { commands++; throw new TimeoutException(); });
        Assert(lost.Outcome == "UNCERTAIN" && lost.CommandAttempted && commands == 3 &&
            lost.Exchanges.Last().ResponseHex is null, "no retry on missing acknowledgement");
        var wrongTid = Run(transmit: () => { commands++; return [0x48, 0x02]; });
        Assert(wrongTid.Outcome == "UNCERTAIN" && commands == 4, "wrong TID not accepted");
        foreach (var reply in new byte[][] { [0x48,1], [0x7F,8,0x22] })
        {
            bool current = true;
            int attempts = 0;
            var changed = ObdJ1979EvapTest.Run(vin,true,true,true,
                () => { if (!current) throw new InvalidOperationException("Context changed."); },
                Read, () => { attempts++; current = false; return reply; });
            Assert(changed.Outcome=="UNCERTAIN" && changed.CommandAttempted && attempts==1 &&
                changed.Exchanges.Last().ResponseHex==Convert.ToHexString(reply),
                "context invalidated after TX retains raw reply without correlated ACK");
        }
        return checks;
    }
}
