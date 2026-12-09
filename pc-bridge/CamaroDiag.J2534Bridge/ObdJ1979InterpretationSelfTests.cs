using System.Text;

namespace CamaroDiag.J2534Bridge;

/// <summary>J1979 application response tests, no DLL, VCI or real ECU.</summary>
internal static class ObdJ1979InterpretationSelfTests
{
    internal static int Run()
    {
        var checks = 0;
        void Check(bool ok, string name)
        {
            checks++;
            if (!ok) throw new InvalidOperationException("J1979 live interpretation: " + name);
        }
        {
            (int Pid,string Hex,double[] Expected)[] fixtures=[
                (0xCE,"0F80007FFF0000FFFF",new double[]{-8.192,65.534,0,-0.002}),
                (0xCF,"0F00000190FFFF03E8",new double[]{-40,0,6513.5,60}),
                (0xD0,"07FFFF00640001",new double[]{65535,10,0.1}),
                (0xD1,"0064FFFF",new double[]{5,3276.75}),
                (0xD2,"03FF00",new double[]{100,0}),
                (0xD4,"FFF0BDC0",new double[]{-3.6}),
                (0xD9,"FFFFFFFF",new double[]{4294967.295}),
                (0xDA,"FFF0BDC0",new double[]{-3600})
            ];
            foreach(var fixture in fixtures){
                var data=Convert.FromHexString(fixture.Hex);
                var all=ObdJ1979MultiSignal.DecodeData(fixture.Pid,data)!;
                Check(all.Count==fixture.Expected.Length&&all.Select((s,i)=>Math.Abs(s.Number-fixture.Expected[i])<1e-8).All(x=>x),
                    "Later EVAP/catalyst/ESS scaling");
                Check(ObdJ1979MultiSignal.DecodeData(fixture.Pid,data[..^1]) is null&&
                    ObdJ1979MultiSignal.DecodeData(fixture.Pid,[..data,0]) is null,"Later PID exact length");
                int allowed=fixture.Pid switch{0xCE or 0xCF=>15,0xD0=>7,0xD2=>3,_=>0};
                if(allowed==0)continue;
                for(int mask=0;mask<256;mask++){
                    data[0]=(byte)mask;
                    var decoded=ObdJ1979MultiSignal.DecodeData(fixture.Pid,data);
                    Check((mask&~allowed)!=0?decoded is null:
                        decoded is not null&&decoded.SequenceEqual(all.Where((_,i)=>(mask&(1<<i))!=0)),
                        "Later PID support mask");
                }
            }
            Check(ObdJ1979MultiSignal.DecodeData(0xD9,[255,255,255,255])!.Single().RawEncoded==4294967295L,
                "32-bit capacity remains unsigned");
        }
        {
            (int Pid,string Hex,double[] Expected)[] fixtures=[
                (0xD3,"FFFFFFFF",new double[]{429496729.5}),
                (0xD5,"0F006407D0006400002710",new double[]{5,1,7.2,3.6}),
                (0xD6,"FFFF",new double[]{65535}),
                (0xD7,"07C8FE2710",new double[]{100,3}),
                (0xDC,"1F000000010000000200000003000000040000000500000006000000070000000800000009FFFFFFFF",new double[]{1,2,3,4,5,6,7,8,9,4294967295})
            ];
            foreach(var fixture in fixtures){
                var data=Convert.FromHexString(fixture.Hex);
                var all=ObdJ1979MultiSignal.DecodeData(fixture.Pid,data)!;
                Check(all.Count==fixture.Expected.Length&&all.Select((s,i)=>Math.Abs(s.Number-fixture.Expected[i])<1e-8).All(x=>x),
                    "Later engine/AECD/fuel-cell/doser scaling");
                Check(ObdJ1979MultiSignal.DecodeData(fixture.Pid,data[..^1]) is null&&
                    ObdJ1979MultiSignal.DecodeData(fixture.Pid,[..data,0]) is null,"Later PID exact length");
                int allowed=fixture.Pid switch{0xD5=>15,0xD7=>7,0xDC=>31,_=>0};
                if(allowed==0)continue;
                for(int mask=0;mask<256;mask++){
                    data[0]=(byte)mask;
                    var decoded=ObdJ1979MultiSignal.DecodeData(fixture.Pid,data);
                    Check((mask&~allowed)!=0?decoded is null:
                        decoded is not null&&decoded.SequenceEqual(all.Where((_,i)=>
                            (mask&(1<<(fixture.Pid==0xD7?2*i:fixture.Pid==0xDC?i/2:i)))!=0)),
                        "Later PID support mask");
                }
            }
            for(int raw=0;raw<256;raw++){
                string mode=raw switch{0=>"OFF",254=>"ERROR_NOT_DOSING",255=>"UNAVAILABLE",_=>"MANUFACTURER_SPECIFIC"};
                var state=ObdJ1979Status.DecodeData(0xD7,[2,0,(byte)raw,0,0])!.Single();
                Check(state.State==mode&&state.RawEncoded==raw,"Doser B state");
                Check(ObdJ1979Status.DecodeData(0xD7,[0,0,(byte)raw,0,0])!.Count==0,"Unsupported doser state");
                var capacity=ObdJ1979Status.DecodeData(0xD8,[(byte)raw])!.Single();
                Check(capacity.RawEncoded==raw&&capacity.State==(raw==0?"NOT_READY":raw==1?"READY":"UNKNOWN"),"Capacity calculation state");
            }
        }
        {
            byte[] oxygen=[255,255,255,0,0,128,0,255,255,32,0,64,0,0,0,255,255];
            double[] expected=[100,0,32768.0*100/65535,100,1,2,0,65535.0/8192];
            var all=ObdJ1979MultiSignal.DecodeData(0xC9,oxygen)!;
            Check(all.Count==8&&all.Select((s,i)=>Math.Abs(s.Number-expected[i])<1e-10).All(x=>x),"Downstream oxygen scales");
            for(int mask=0;mask<256;mask++){
                oxygen[0]=(byte)mask;
                Check(ObdJ1979MultiSignal.DecodeData(0xC9,oxygen)!.SequenceEqual(all.Where((_,i)=>(mask&(1<<i))!=0)),"Independent oxygen support");
            }
            byte[] pressure=[3,255,255,0,100];
            var both=ObdJ1979MultiSignal.DecodeData(0xCB,pressure)!;
            Check(both.Count==2&&Math.Abs(both[0].Number-655.35)<1e-10&&both[1].Number==1,"Downstream pressure");
            for(int mask=0;mask<256;mask++){
                pressure[0]=(byte)mask;
                var decoded=ObdJ1979MultiSignal.DecodeData(0xCB,pressure);
                Check(mask>3?decoded is null:decoded is not null&&decoded.SequenceEqual(both.Where((_,i)=>(mask&(1<<i))!=0)),"Pressure support");
            }
            Check(ObdJ1979MultiSignal.DecodeData(0xC9,oxygen[..^1]) is null&&
                ObdJ1979MultiSignal.DecodeData(0xCB,[..pressure,0]) is null,"Downstream width");
        }
        foreach(int pid in new[]{0xCC,0xCD}){
            int[] words=[0x8000,0xffff,0,1,0x7fff,0xfffe,100,0x8001];
            double[] expected=[-32768,-1,0,1,32767,-2,100,-32767];
            byte[] data=new byte[17];
            for(int i=0;i<8;i++){data[1+2*i]=(byte)(words[i]>>8);data[2+2*i]=(byte)words[i];}
            for(int mask=0;mask<256;mask++){
                data[0]=(byte)mask;
                var signals=ObdJ1979MultiSignal.DecodeData(pid,data)!;
                var selected=Enumerable.Range(0,8).Where(i=>(mask&(1<<i))!=0).ToArray();
                string kind=pid==0xCC?"speed":"torque",unit=pid==0xCC?"rpm":"N·m";
                Check(signals.Select(s=>s.Name).SequenceEqual(selected.Select(i=>$"electric-motor-{(char)('a'+i)}-{kind}"))&&
                    signals.Select(s=>s.Number).SequenceEqual(selected.Select(i=>expected[i]))&&
                    signals.Select(s=>s.RawEncoded).SequenceEqual(selected.Select(i=>(long)words[i]))&&
                    signals.All(s=>s.Unit==unit),"Electric motor signed channels and support bitmap");
            }
            Check(ObdJ1979MultiSignal.DecodeData(pid,data[..^1]) is null&&
                ObdJ1979MultiSignal.DecodeData(pid,[..data,0]) is null,"Electric motor width");
        }
        void Reject<T>(Action action, string name) where T : Exception
        {
            bool caught = false;
            try { action(); }
            catch (T) { caught = true; }
            Check(caught, name);
        }
        {
            ObdJ1979OperatingContext.LegacyObservation[] rows=[
                new("0106","10",["41068090"],"PASSED"),new("011D","12",["411D30"],"PASSED"),
                new("011D",null,["411D30"],"PASSED"),new("0101","10",["410180070100"],"PASSED"),
                new("0141","10",["414100110101"],"PASSED")];
            var isolated=ObdJ1979OperatingContext.LegacyProject(rows,"10");
            Check(isolated.FuelTrims.Single().Signals[1].Number is null&&isolated.DriveCycle?.SupportVerified==true,
                "legacy projection isolates layout and drive cycle");
            var local=new ObdJ1979OperatingContext.LegacyObservation("011D","10",["411D30"],"PASSED");
            Check(ObdJ1979OperatingContext.LegacyProject([..rows,local],"10").FuelTrims.Single().Signals[1].Number==12.5,
                "selected upper bank layout");
            Check(ObdJ1979OperatingContext.LegacyProject([..rows,local,local],"10").FuelTrims.Single().Signals[1].Number is null,
                "duplicate layout cannot verify bank");
            Check(ObdJ1979OperatingContext.LegacyProject(rows,null).FuelTrims.Count==0,"anonymous operating context omitted");
            ObdJ1979ScalingContext.LegacyObservation[] samples=[
                new("0100","10",["410000210001"],"PASSED"),new("0120","10",["412010001001"],"PASSED"),
                new("0140","10",["414010030000"],"PASSED"),new("0110","10",["4110FFFF"],"PASSED")];
            var config=new ObdJ1979ScalingContext.LegacyObservation("0150","10",["415064000000"],"RAW");
            var verified=ObdJ1979ScalingContext.LegacyProject([..samples,config],"10");
            Check(verified.Configuration[1].State=="ECU_CONFIGURATION"&&
                verified.Records.Single().Signals.Single().Number==1000,"selected scaling configuration");
            var foreign=ObdJ1979ScalingContext.LegacyProject([..samples,config with{SelectedResponseSource="12"}],"10");
            Check(foreign.Configuration[1].State=="UNVERIFIED"&&foreign.Records.Single().Signals.Single().Number is null,
                "foreign scale never borrowed");
            Check(ObdJ1979ScalingContext.LegacyProject([..samples,config,config],"10").Records.Single().Signals.Single().Number is null,
                "duplicate scale configuration rejected");
            Check(ObdJ1979ScalingContext.LegacyProject([..samples,config],null).Records.Count==0,"anonymous scaling omitted");
        }
        foreach(var fixture in new[]{
            (Pid:0x95,Raw:Convert.FromHexString("0F27104E207530FFFF"),Expected:new[]{1.0,2.0,3.0,6.5535}),
            (Pid:0x96,Raw:Convert.FromHexString("0704B0FF0064"),Expected:new[]{1.0,100.0,10.0}),
            (Pid:0x97,Raw:Convert.FromHexString("032710FFFF"),Expected:new[]{1.0,6.5535})}){
            var all=ObdJ1979MultiSignal.DecodeData(fixture.Pid,fixture.Raw);
            Check(all is not null&&all.Count==fixture.Expected.Length&&all.Select((x,i)=>Math.Abs(x.Number-fixture.Expected[i])<1e-9).All(x=>x),"95-97 physical scales");
            for(int mask=0;mask<256;mask++){
                byte[] raw=[..fixture.Raw];raw[0]=(byte)mask;
                var decoded=ObdJ1979MultiSignal.DecodeData(fixture.Pid,raw);
                Check(mask>fixture.Raw[0]?decoded is null:decoded is not null&&
                    decoded.SequenceEqual(all!.Where((_,i)=>(mask&(1<<i))!=0)),"95-97 independent support mask");
            }
            Check(ObdJ1979MultiSignal.DecodeData(fixture.Pid,fixture.Raw[..^1]) is null&&
                ObdJ1979MultiSignal.DecodeData(fixture.Pid,[..fixture.Raw,0]) is null,"95-97 lengths");
        }
        foreach(int value in new[]{0,1,32768,65535}){
            var distance=ObdJ1979MultiSignal.DecodeData(0xC7,[(byte)(value>>8),(byte)value])?.Single();
            Check(distance?.Number==value,"C7 unsigned reflash distance");
        }
        for(int a=0;a<256;a++)for(int b=0;b<256;b++){
            var abs=ObdJ1979Status.DecodeData(0xA9,[(byte)a,(byte)b,0xFF,0xA5]);
            Check(abs is not null&&((a&1)==0?abs.Count==0:abs.Count==1&&abs[0].State==((b&1)==0?"NO":"YES")),"A9 support and switch state");
        }
        foreach(int n in new[]{0,1,2,3,5})Check(ObdJ1979Status.DecodeData(0xA9,new byte[n]) is null,"A9 length");
        string[] warningCodes=["OFF","ON","BLINK","NOT_USED"];
        for(int raw=0;raw<256;raw++){
            var states=ObdJ1979Status.DecodeData(0xC8,[(byte)raw]);
            Check(states is not null&&states.Select(x=>x.State).SequenceEqual(
                new[]{4,2,0}.Select(shift=>warningCodes[(raw>>shift)&3])),"C8 independent lamp fields");
        }
        Check(ObdJ1979MultiSignal.DecodeData(0xC7,[0]) is null&&
            ObdJ1979MultiSignal.DecodeData(0xC7,[0,0,0]) is null&&
            ObdJ1979Status.DecodeData(0xC8,[]) is null&&
            ObdJ1979Status.DecodeData(0xC8,[0,0]) is null,"C7/C8 lengths");
        // Empty counted identity replies remain structurally readable by the low-level
        // decoder but cannot be reported as a successful diagnostic observation.
        foreach (byte kind in new byte[] { 0x04, 0x06 })
        {
            Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
                [0x09, kind], [0x49, kind, 0]), "Zero identity records are not a successful read.");
        }
        var populatedCvn = ObdJ1979Interpretation.Interpret(
            [0x09, 0x06], [0x49, 0x06, 1, 0, 0, 0, 0]);
        Check(populatedCvn.Positive && populatedCvn.Description.Contains("count=1 raw=00000000"),
            "A present all-zero CVN is distinct from an absent record.");
        var support = ObdJ1979Interpretation.Interpret(
            [0x01, 0x00], [0x41, 0x00, 0x80, 0, 0, 1]);
        Check(support.Positive && support.Description.Contains("supported=01,20") &&
            support.Description.Contains("next=True"), "PID bitmap interpreted.");

        var freeze = ObdJ1979Interpretation.Interpret(
            [0x02, 0x00, 0x01], [0x42, 0x00, 0x01, 0x80, 0, 0, 0]);
        Check(freeze.Positive && freeze.Description.Contains("freeze-frame=1"),
            "Mode 02 freeze-frame correlation.");

        var trigger = ObdJ1979Interpretation.Interpret(
            [0x02, 0x02, 1], [0x42, 0x02, 1, 0x01, 0x30]);
        Check(trigger.Positive && trigger.Description.EndsWith("freeze-frame=1 DTC=P0130"),
            "Freeze-frame number and stored trigger code are both preserved.");
        var manufacturerFrame=ObdJ1979Interpretation.Interpret(
            [2,0x0C,1],[0x42,0x0C,1,0x12,0x34,0x56]);
        Check(manufacturerFrame.Positive&&manufacturerFrame.Description.Contains("RAW=123456")&&
            manufacturerFrame.Description.Contains("freeze-frame=1")&&
            !manufacturerFrame.Description.Contains("rpm"),"Manufacturer frame data is not given a standard scale.");
        Reject<InvalidDataException>(()=>ObdJ1979Interpretation.Interpret(
            [2,0x0C,1],[0x42,0x0C,0,0x12,0x34]),"Manufacturer frame must echo its number.");
        Reject<InvalidDataException>(()=>ObdJ1979Interpretation.Interpret(
            [2,0x99,1],[0x42,0x99,1]),"Manufacturer frame requires data.");
        var unboundedFrame=ObdJ1979Interpretation.Interpret(
            [2,0x0C,1,0x05,1],[0x42,0x0C,1,0x12,0x34,0x56,0x05,1,0x64]);
        Check(unboundedFrame.Description.Contains("unparsed-from-PID=0C freeze-frame=1")&&
            unboundedFrame.Description.Contains("raw=0C01123456050164")&&
            !unboundedFrame.Description.Contains("rpm"),"No inferred widths in manufacturer multi-frame data.");
        var emptyFrame = ObdJ1979Interpretation.Interpret(
            [0x02, 0x02, 0], [0x42, 0x02, 0, 0, 0]);
        Check(emptyFrame.Positive && emptyFrame.Description.EndsWith("DTC=none"),
            "A zero DTC means no stored freeze frame.");
        Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
            [0x02, 0x02, 1], [0x42, 0x02, 0, 0x01, 0x30]), "Unrelated frame number.");
        Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
            [0x02, 0x02, 0], [0x42, 0x02, 0, 1]), "Truncated trigger code.");
        Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
            [0x02, 0x02, 0], [0x42, 0x02, 0, 1, 0x30, 0]), "Oversized trigger code.");

        var reordered = ObdJ1979Interpretation.Interpret(
            [0x01, 0x0C, 0x0D, 0x0D], [0x41, 0x0D, 30, 0x0C, 0x10, 0, 0x0D, 31]);
        Check(reordered.Positive && reordered.Description.Contains("30") &&
            reordered.Description.Contains("1024") && reordered.Description.Contains("31") &&
            !reordered.Description.Contains("not-returned"), "Reordered and repeated Mode 01 values.");
        var partial = ObdJ1979Interpretation.Interpret(
            [0x02, 0x02, 0, 0x02, 1], [0x42, 0x02, 1, 0x01, 0x30]);
        Check(partial.Positive && partial.Description.Contains("DTC=P0130") &&
            partial.Description.Contains("not-returned=02/00"), "Unanswered freeze frames stay missing.");
        var multiplePages = ObdJ1979Interpretation.Interpret(
            [0x01, 0x00, 0x20], [0x41, 0x20, 0x80, 0, 0, 0]);
        Check(multiplePages.Description.Contains("supported=21") &&
            multiplePages.Description.Contains("not-returned=00"), "A later requested page may answer first.");
        Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
            [0x01, 0x0C, 0x0D], [0x41, 0x0D, 0, 0x0D, 1]), "Extra unrequested duplicate.");
        Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
            [0x02, 0x0C, 0, 0x0C, 1], [0x42, 0x0C, 2, 0, 0]), "Unrequested freeze frame.");
        Reject<InvalidDataException>(() => ObdJ1979Interpretation.Interpret(
            [0x01, 0x0D, 0x0C], [0x41, 0x0D, 31, 0x0C, 0]), "Incomplete final data record.");
        Reject<ArgumentException>(() => ObdJ1979Interpretation.Interpret(
            [0x01, 0x00, 0x0D], [0x41, 0x0D, 0]), "Support pages and data cannot mix.");
        var unparsed = ObdJ1979Interpretation.Interpret(
            [0x01, 0x0D, 0xFE], [0x41, 0xFE, 0x0D, 0x40]);
        Check(unparsed.Description.Contains("unparsed-from-PID=FE raw=FE0D40") &&
            !unparsed.Description.Contains("not-returned"), "Unknown width keeps the tail uninterpreted.");
        var monitors = ObdJ1979Interpretation.Interpret(
            [0x06, 0x00], [0x46, 0, 0x80, 0, 0, 1]);
        Check(monitors.Positive &&
            monitors.Description.Contains("supported=01,20"),
            "Mode 06 monitor availability is interpreted.");
        var monitorTest = ObdJ1979Interpretation.Interpret(
            [0x06, 0x21],
            [0x46, 0x21, 0x80, 0x24, 0, 0x64, 0, 0, 0, 0xC8]);
        Check(monitorTest.Positive &&
            monitorTest.Description.Contains("TID=0x80") &&
            monitorTest.Description.Contains("UASID=0x24") &&
            monitorTest.Description.Contains("raw=100") &&
            monitorTest.Description.Contains("unit=count") &&
            monitorTest.Description.Contains("no monitor pass verdict"),
            "Mode 06 retains raw unit/scaling ID and exposes known engineering values.");
        foreach (var encoded in new[]{"00800100","00001100","00010110","00080400","00080004"})
        {
            var baseline=Convert.FromHexString(encoded);
            var cycle=ObdJ1979OperatingContext.DecodeCycle([0,(byte)(baseline[1]&8),1,0],baseline);
            Check(cycle is {SupportVerified:false} && cycle.Monitors.All(x=>x.Supported is null),
                "Malformed PID01 cannot establish monitor support.");
        }
        var ambiguous=ObdJ1979OperatingContext.Project(new ObdJ1979OperatingContext.Observation[]{
            new("0101","410100010100","PASSED"),new("0101","410100","RAW"),
            new("0141","414100010100","PASSED"),new("011D","411D30","PASSED"),
            new("011D","411D3030","RAW"),new("0106","41068090","PASSED")});
        Check(ambiguous.DriveCycle is {SupportVerified:false} &&
            ambiguous.FuelTrims.Single().Signals[1].Number is null,
            "Ambiguous operating context never establishes monitor or upper-bank support.");

        var readiness = ObdJ1979Interpretation.Interpret(
            [0x01, 0x01], [0x41, 0x01, 0x83, 0x08, 0xA5, 0x5A]);
        Check(readiness.Positive &&
            readiness.Description.Contains("MIL=ON") &&
            readiness.Description.Contains("confirmed-DTCs=3"),
            "Physical CAN PID 01 reply exposes MIL and stored-DTC count.");

        var vin = new byte[] { 0x49, 0x02, 0x01 }
            .Concat(Encoding.ASCII.GetBytes("1G1FF1R70C0100001")).ToArray();
        Check(ObdJ1979Interpretation.Interpret([0x09, 0x02], vin)
            .Description.Contains("1G1FF1R70C0100001"), "VIN decoded after ISO-TP.");

        var types = ObdJ1979Interpretation.Interpret(
            [0x09, 0x00], [0x49, 0x00, 0x54, 0, 0, 0x01]);
        Check(types.Positive && types.Description.Contains("02,04,06,20"),
            "Mode 09 supported InfoTypes interpreted from actual bitmap.");
        var nextTypes = ObdJ1979Interpretation.Interpret(
            [0x09, 0x20], [0x49, 0x20, 0x80, 0, 0, 1]);
        Check(nextTypes.Positive &&
            nextTypes.Description.Contains("page=0x20") &&
            nextTypes.Description.Contains("21,40") &&
            nextTypes.Description.Contains("next=True"),
            "Mode 09 extended InfoType page is integrated in the console interpreter.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret(
                [0x09, 0x20], [0x49, 0x00, 0x80, 0, 0, 1]),
            "Mode 09 extended page rejects an unrelated ECU response.");
        var calibrationId = new byte[] { 0x49, 0x04, 0x01 }
            .Concat(Encoding.ASCII.GetBytes("ECU-CAL-ALPHA001")).ToArray();
        var calResult = ObdJ1979Interpretation.Interpret([0x09, 0x04], calibrationId);
        Check(calResult.Positive &&
            calResult.Description.Contains("ECU-CAL-ALPHA001"),
            "Calibration ID decoded without inventing ECU identity.");
        var cvn = ObdJ1979Interpretation.Interpret(
            [0x09, 0x06], [0x49, 0x06, 0x01, 0x12, 0x34, 0xAB, 0xCD]);
        Check(cvn.Positive && cvn.Description.Contains("1234ABCD") &&
            cvn.Description.Contains("not manufacturer authenticity"),
            "CVN hexadecimal display does not imply OEM certificate.");

        var dtcs = ObdJ1979Interpretation.Interpret(
            [0x03], [0x43, 0x02, 0x01, 0x33, 0xC1, 0]);
        Check(dtcs.Positive && dtcs.Description.Contains("P0133,U0100") &&
            dtcs.Description.Contains("count=2"), "DTC pairs interpreted.");

        var pending = ObdJ1979Interpretation.Interpret(
            [0x07], [0x47, 0x01, 0x01, 0x33]);
        Check(pending.Positive && pending.Description.Contains("P0133") &&
            pending.Description.Contains("count=1"),
            "Pending DTC count decoded for Mode 07.");
        var permanent = ObdJ1979Interpretation.Interpret(
            [0x0A], [0x4A, 0x00]);
        Check(permanent.Positive && permanent.Description.Contains("count=0"),
            "Mode 0A empty permanent DTC list accepted.");
        var negative = ObdJ1979Interpretation.Interpret(
            [0x04], [0x7F, 0x04, 0x22]);
        Check(!negative.Positive && negative.Description.Contains("NRC=0x22"),
            "Negative reply cannot be reported as completed clear.");

        var clear = ObdJ1979Interpretation.Interpret([0x04], [0x44]);
        Check(clear.Positive && clear.Description.Contains("no scaling or ECU effect verified"),
            "Positive clear ACK never claims actual ECU operation succeeded.");

        var rpmInterpretation = ObdJ1979Interpretation.Interpret(
            [0x01, 0x0C], [0x41, 0x0C, 0x2E, 0xE0]);
        Check(rpmInterpretation.Positive && rpmInterpretation.Description.Contains("engine-rpm=3000 rpm"),
            "Known SAE J1979 RPM signal is scaled from A/B bytes.");
        // PID 0x90 is now a defined three-byte categorical emissions status.
        // A one-byte fixture is malformed and must not be classified as raw.
        var emissions = ObdJ1979Interpretation.Interpret(
            [0x01, 0x90], [0x41, 0x90, 0x00, 0x00, 0x00]);
        Check(emissions.Positive && emissions.Description.Contains("vehicle-mi=OFF") &&
            emissions.Description.Contains("emissions-readiness=COMPLETE"),
            "Known PID 90 is decoded as exact-width categorical status.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret([0x01, 0x90], [0x41, 0x90, 0x22]),
            "Truncated known categorical PID is never silently promoted as raw.");
        var unknown = ObdJ1979Interpretation.Interpret(
            [0x01, 0xFE], [0x41, 0xFE, 0x22]);
        Check(unknown.Positive && unknown.Description.Contains("data=FE22") &&
            !unknown.Description.Contains("rpm="),
            "Truly unknown PID remains raw without invented scale.");

        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret([0x01, 0x0C],
                [0x41, 0x0D, 0x00]),
            "Wrong PID on same service cannot be reported as success.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret([0x06, 0x01],
                [0x46, 0x02, 0x00]),
            "Wrong monitor identifier rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret([0x09, 0x02], [0x49, 0x02, 0x01]),
            "Incomplete VIN rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret([0x01, 0x00],
                [0x41, 0x20, 0, 0, 0, 0]),
            "Mismatched PID page rejected.");
        Reject<InvalidDataException>(() =>
            ObdJ1979Interpretation.Interpret([0x03], [0x43, 0x01]),
            "Partial DTC rejected.");

        var args = new string[]
        {
            StandardProtocolCli.RawIsoTpCommand, "--adapter-index", "0",
            "--tx-id", "7E0", "--rx-id", "7E8", "--baud", "500000",
            "--fd", "false", "--payload", "0100", "--j1979-decode", "true"
        };
        var parsed = StandardProtocolCli.ParseIsoTp(args);
        Check(parsed.InterpretJ1979 && parsed.Request.SequenceEqual(new byte[] {0x01, 0}),
            "Actual ISO-TP CLI can request J1979 interpretation.");

        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseIsoTp(new string[]
            {
                StandardProtocolCli.RawIsoTpCommand,
                "--adapter-index", "0", "--tx-id", "7E0",
                "--rx-id", "7E8", "--baud", "500000",
                "--fd", "false", "--payload", "22F190",
                "--j1979-decode", "true"
            }),
            "J1979 decode never parses classic 0x22 UDS as an emissions service.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseIsoTp(new string[]
            {
                StandardProtocolCli.RawIsoTpCommand,
                "--adapter-index", "0", "--tx-id", "7E0",
                "--rx-id", "7E8", "--baud", "500000",
                "--fd", "false", "--obd-did", "F810",
                "--j1979-decode", "true"
            }),
            "Classic J1979 decoder may not be combined with SAE J1979-2 UDS DID selector.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseIsoTp(new string[]
            {
                StandardProtocolCli.RawIsoTpCommand,
                "--adapter-index", "0", "--tx-id", "7E0",
                "--rx-id", "7E8", "--baud", "500000",
                "--fd", "true", "--payload", "0100",
                "--j1979-decode", "true"
            }),
            "Classic ISO 15765-4 J1979 requires classic CAN; FD uses another profile.");
        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseIsoTp(args.Concat(
                new[] { "--uds-validate", "true" }).ToArray()),
            "UDS and classic J1979 validators cannot be combined.");

        Reject<ArgumentException>(() =>
            StandardProtocolCli.ParseIsoTp(args.Concat(
                new[] { "--mode", "receive" }).ToArray()),
            "J1979 correlation needs outgoing request.");
        var fuel=ObdJ1979Status.DecodeResponse([1,3],[0x41,3,2,3]);
        Check(fuel is {Count:2}&&fuel[0].State=="CLOSED_FEEDBACK"&&fuel[1].State=="UNKNOWN",
            "fuel status retains unknown code");
        for(var emissionCode=0;emissionCode<=255;emissionCode++){
            var expected=emissionCode switch {14=>"EURO_IV_B1",15=>"EURO_V_B2",16=>"EURO_EEV_C",_=>"UNKNOWN"};
            var value=ObdJ1979Status.DecodeResponse([1,0x5F],[0x41,0x5F,(byte)emissionCode])?.Single();
            Check(value is not null&&value.Name=="declared-emission-requirement"&&
                value.RawEncoded==emissionCode&&value.State==expected,"Historical emissions category and raw encoding.");
        }
        Check(ObdJ1979Status.DecodeResponse([1,0x5F],[0x41,0x5F,14,0]) is null,
            "Incorrect emissions payload width rejected.");
        Check(ObdJ1979Interpretation.Interpret([1,0x5F],[0x41,0x5F,14]).Description.Contains("EURO_IV_B1"),
            "Historical emissions category is available in console.");
        for(var mask=0;mask<=3;mask++){
            var pm=ObdJ1979MultiSignal.DecodeResponse([1,0x86],[0x41,0x86,(byte)mask,0,80,255,255]);
            Check(pm is not null&&pm.Count==((mask&1)+(mask>>1))&&
                pm.All(x=>x.Unit=="mg/m3"&&x.Number==x.RawEncoded/80.0),
                "Independent historical PM sensor mass concentration.");
        }
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x86],[0x41,0x86,2,0,80,255,255])?.Single().Number==819.1875,
            "Unsigned PM mass concentration maximum.");
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x86],[0x41,0x86,4,0,80,255,255]) is null,
            "Reserved PM support bits rejected.");
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x86],[0x41,0x86,3,0,80,255]) is null,
            "Truncated PM record rejected.");
        Check(ObdJ1979Interpretation.Interpret([1,0x86],[0x41,0x86,3,0,80,255,255]).Description.Contains("mg/m3"),
            "Historical particulate data reachable through console.");
        var noxCounterReply=Convert.FromHexString("41943F73FFFF0000FFFE0001FFFF");
        var hybrid=ObdJ1979MultiSignal.DecodeData(0x9A,[15,5,100,0,255,246]);
        Check(hybrid is {Count:2}&&hybrid[0].Number==400&&hybrid[1].Number==-1,
            "PID 9A voltage and signed current");
        var hybridModes=ObdJ1979Status.DecodeData(0x9A,[15,5,100,0,255,246]);
        Check(hybridModes is {Count:2}&&hybridModes[0].State=="CHARGE_DEPLETING"&&
            hybridModes[1].State=="CHARGE_INCREASING","PID 9A charging mode states");
        Check(ObdJ1979Status.DecodeData(0x9A,[8,6,0,0,0,0])?.Single().State=="UNKNOWN",
            "PID 9A unknown enhanced state stays unknown");
        foreach(byte pid in new byte[]{0x83,0xA1,0xA7,0xA8}){
            for(int bit=0;bit<4;bit++){
                var record=new byte[9];record[0]=(byte)(1<<bit);
                Check(ObdJ1979MultiSignal.DecodeData(pid,record)?.Single().Number==0&&
                    ObdJ1979Status.DecodeData(pid,record)?.Single().State=="AVAILABLE","Valid zero NOx measurement");
                record[0]|=(byte)(1<<(bit+4));
                Check(ObdJ1979MultiSignal.DecodeData(pid,record) is {Count:0}&&
                    ObdJ1979Status.DecodeData(pid,record)?.Single().State=="NO_RESULT","NOx no-result flag suppresses reading");
            }
        }
        for(int mask=0;mask<256;mask++){
            var record=new byte[9];record[0]=(byte)mask;
            var supported=Enumerable.Range(0,4).Where(bit=>(mask&(1<<bit))!=0).ToArray();
            var available=supported.Where(bit=>(mask&(1<<(bit+4)))==0).ToArray();
            var signals=ObdJ1979MultiSignal.DecodeData(0x83,record);
            var states=ObdJ1979Status.DecodeData(0x83,record);
            Check(signals!=null&&signals.Count==available.Length&&signals.All(signal=>signal.Number==0)&&
                states!=null&&states.Select(state=>state.State).SequenceEqual(
                    supported.Select(bit=>available.Contains(bit)?"AVAILABLE":"NO_RESULT")),
                "PID 83 independent support and availability masks");
        }
        Check(ObdJ1979Status.DecodeData(0x83,new byte[8]) is null&&
            ObdJ1979Status.DecodeData(0x83,new byte[10]) is null,"PID 83 exact status width");
        byte[] alternative=[31,0,40,40,0,64,255,255,128];
        double[] alternativeExpected=[1.25,0,8,65535,0];
        var altValues=ObdJ1979MultiSignal.DecodeData(0xAB,alternative);
        Check(altValues!=null&&altValues.Select(x=>x.Number).SequenceEqual(alternativeExpected),"PID AB five alternative fuel signals");
        for(int bit=0;bit<5;bit++){
            alternative[0]=(byte)(1<<bit);
            Check(ObdJ1979MultiSignal.DecodeData(0xAB,alternative)?.Single().Number==alternativeExpected[bit],"PID AB independent support");
        }
        alternative[0]=0;
        Check(ObdJ1979MultiSignal.DecodeData(0xAB,alternative) is {Count:0},"PID AB unsupported");
        alternative[0]=32;
        Check(ObdJ1979MultiSignal.DecodeData(0xAB,alternative) is null,"PID AB reserved bits");
        for(int mode=0;mode<256;mode++){
            byte[] record=[3,(byte)mode,0,100];
            var state=ObdJ1979Status.DecodeData(0xAC,record)?.Single();
            var expectedMode=mode switch {0=>"OFF",254=>"ERROR_NOT_DOSING",255=>"UNAVAILABLE",_=>"MANUFACTURER_SPECIFIC"};
            Check(state!=null&&state.RawEncoded==mode&&state.State==expectedMode,"PID AC dosing mode and sentinels");
            Check(ObdJ1979MultiSignal.DecodeData(0xAC,record)?.Single().Number==0.03,"PID AC dosing rate");
            record[0]=1;
            Check(ObdJ1979MultiSignal.DecodeData(0xAC,record) is {Count:0},"PID AC unsupported rate");
            record[0]=2;
            Check(ObdJ1979Status.DecodeData(0xAC,record) is {Count:0},"PID AC unsupported mode");
        }
        Check(ObdJ1979Status.DecodeData(0xAC,[4,0,0,0]) is null&&
            ObdJ1979MultiSignal.DecodeData(0xAC,[4,0,0,0]) is null,"PID AC reserved bits");
        Check(ObdJ1979MultiSignal.DecodeData(0xAF,[255,255])?.Single().Number==3276.75,"PID AF mass flow");
        foreach(var pair in new[]{(Pid:0xAB,Width:9),(Pid:0xAC,Width:4),(Pid:0xAF,Width:2)})
            Check(ObdJ1979MultiSignal.DecodeData(pair.Pid,new byte[pair.Width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(pair.Pid,new byte[pair.Width+1]) is null,"Exact alternative fuel, dosing and air flow widths");
        foreach(var fixture in new[]{(Pid:0xB3,Step:2,Scale:1.0/20),(Pid:0xBB,Step:4,Scale:1.0/1),(Pid:0xBC,Step:4,Scale:1.0/1),(Pid:0xBD,Step:4,Scale:1.0/10),(Pid:0xBE,Step:1,Scale:2.0/5),(Pid:0xBF,Step:2,Scale:1.0/640),(Pid:0xC1,Step:2,Scale:1.0/640),(Pid:0xC2,Step:3,Scale:1.0/1000)}){
            int width=1+9*fixture.Step;
            Check(ObdJ1979MultiSignal.Width(fixture.Pid)==width,"Extended HV width");
            long maximum=(1L<<(8*fixture.Step))-1;
            for(int bit=0;bit<8;bit++){
                byte[] row=Enumerable.Repeat((byte)255,width).ToArray();row[0]=(byte)(1<<bit);
                var values=ObdJ1979MultiSignal.DecodeData(fixture.Pid,row);
                Check(values is {Count:2}&&values[0].RawEncoded==maximum&&values[1].RawEncoded==maximum&&
                    Math.Abs(values[1].Number-maximum*fixture.Scale)<1e-6&&values[1].Name.Contains("-pack-"+"abcdefgh"[bit]+"-"),
                    "Extended HV independent pack and unsigned count");
            }
            Check(ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[width]) is {Count:1}&&
                ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[width+1]) is null,"Extended HV widths and absent packs");
        }
        byte[] thermal=[63,30,50,40,60,45,1];
        Check(ObdJ1979MultiSignal.DecodeData(0xB7,thermal)?.Select(x=>x.Number).SequenceEqual(new[]{-10.0,10.0,0.0,20.0,5.0})==true&&
            ObdJ1979Status.DecodeData(0xB7,thermal)?.Single().State=="ACTIVE_COOLING","PID B7 thermal fields");
        Check(ObdJ1979Status.DecodeData(0xB7,[32,0,0,0,0,0,255])?.Single().State=="UNKNOWN"&&
            ObdJ1979Status.DecodeData(0xB7,[31,0,0,0,0,0,1]) is {Count:0}&&
            ObdJ1979Status.DecodeData(0xB7,[64,0,0,0,0,0,0]) is null&&
            ObdJ1979MultiSignal.DecodeData(0xB7,[64,0,0,0,0,0,0]) is null,"PID B7 unknown, absent and reserved");
        Check(ObdJ1979MultiSignal.DecodeData(0xB8,[255,255])?.Single().Number==65535&&
            ObdJ1979MultiSignal.DecodeData(0xB9,[12,128,16,104])?.Select(x=>x.Number).SequenceEqual(new[]{3.2,4.2})==true,
            "PID B8 balancing minutes and B9 cell voltages");
        var levelsC3=ObdJ1979MultiSignal.DecodeData(0xC3,[3,0,255]);
        Check(levelsC3 is {Count:2}&&levelsC3.Select(x=>x.Number).SequenceEqual(new[]{0.0,100.0}),"C3 independent levels");
        for(int mask=0;mask<=255;mask++){
            var levels=ObdJ1979MultiSignal.DecodeData(0xC3,[(byte)mask,0,255]);
            Check(mask>3?levels is null:levels is not null&&levels.Count==((mask&1)+(mask>>1)),"C3 support");
        }
        var countsC4=ObdJ1979MultiSignal.DecodeData(0xC4,[128,0,0,0,255,255,255,255]);
        Check(countsC4 is {Count:2}&&countsC4.Select(x=>x.RawEncoded).SequenceEqual(new long[]{2147483648L,4294967295L})&&
            countsC4.Select(x=>x.Number).SequenceEqual(new[]{2147483648.0,4294967295.0}),"C4 unsigned counters");
        byte[] particulateC6=[15,0x79,0,1,0,2,255,255];
        var hoursC6=ObdJ1979MultiSignal.DecodeData(0xC6,particulateC6);
        Check(hoursC6 is {Count:3}&&hoursC6.Select(x=>x.Number).SequenceEqual(new[]{1.0,2.0,65535.0}),"C6 independent engine hours");
        for(int mask=0;mask<=255;mask++){
            particulateC6[0]=(byte)mask;
            var nums=ObdJ1979MultiSignal.DecodeData(0xC6,particulateC6);
            var states=ObdJ1979Status.DecodeData(0xC6,particulateC6);
            Check(mask>15?nums is null&&states is null:nums is not null&&states is not null&&
                nums.Count==Enumerable.Range(1,3).Count(bit=>(mask&(1<<bit))!=0)&&states.Count==3+(mask&1),"C6 support");
        }
        particulateC6[0]=15;
        string[] induceC6=["INACTIVE","ENABLED","ACTIVE","UNSUPPORTED"];
        for(int state=0;state<=255;state++){
            particulateC6[1]=(byte)state;
            var nums=ObdJ1979MultiSignal.DecodeData(0xC6,particulateC6);
            var states=ObdJ1979Status.DecodeData(0xC6,particulateC6);
            Check(state>=128?nums is null&&states is null:nums is {Count:3}&&states is {Count:4}&&
                states[0].State==((state&1)!=0?"ACTIVE":"INACTIVE")&&
                Enumerable.Range(1,3).All(i=>states[i].State==induceC6[(state>>(2*i-1))&3]),"C6 states");
        }
        foreach(var fixture in new[]{(Pid:0xC3,Width:3),(Pid:0xC4,Width:8),(Pid:0xC6,Width:8)})
            Check(ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[fixture.Width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[fixture.Width+1]) is null,"C3/C4/C6 width");
        byte[] purge=[3,128,0,127,255];
        var purgeValues=ObdJ1979MultiSignal.DecodeData(0xAE,purge);
        Check(purgeValues is {Count:2}&&purgeValues[0].Number==-8.192&&purgeValues[1].Number==65.534,"AE signed pressures");
        for(int mask=0;mask<=255;mask++){
            purge[0]=(byte)mask;
            var values=ObdJ1979MultiSignal.DecodeData(0xAE,purge);
            Check(mask>3?values is null:values is not null&&values.Count==((mask&1)+(mask>>1)),"AE support");
        }
        byte[] compression=[63,0x52,0,128,255,64];
        var trims=ObdJ1979MultiSignal.DecodeData(0xB1,compression);
        Check(trims is {Count:4}&&trims.Select(x=>x.Number).SequenceEqual(new[]{-100.0,0.0,99.21875,-50.0}),"B1 trim scaling");
        for(int mask=0;mask<=255;mask++){
            compression[0]=(byte)mask;
            var values=ObdJ1979MultiSignal.DecodeData(0xB1,compression);
            var states=ObdJ1979Status.DecodeData(0xB1,compression);
            Check(mask>63?values is null&&states is null:values is not null&&states is not null&&
                values.Count==Enumerable.Range(2,4).Count(i=>(mask&(1<<i))!=0)&&states.Count==3*((mask&1)+((mask>>1)&1)),"B1 support");
        }
        for(int raw=0;raw<=255;raw++){
            var states=ObdJ1979Status.DecodeData(0xB1,[3,(byte)raw,0,0,0,0]);
            Check(states is {Count:6}&&states.Select(x=>x.State).SequenceEqual(
                new[]{0,1,2,4,5,6}.Select(bit=>(raw&(1<<bit))!=0?"ACTIVE":"INACTIVE")),"B1 independent states");
        }
        foreach(var fixture in new[]{(Pid:0xAE,Width:5),(Pid:0xB1,Width:6)})
            Check(ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[fixture.Width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(fixture.Pid,new byte[fixture.Width+1]) is null,"AE/B1 widths");
        var currentLimits=ObdJ1979MultiSignal.DecodeData(0xBA,[255,128,0,127,255]);
        Check(currentLimits is {Count:3}&&currentLimits.Select(x=>x.Number).SequenceEqual(new[]{100.0,-3276.8,3276.7})&&
            currentLimits.Select(x=>x.RawEncoded).SequenceEqual(new long[]{255,32768,32767}),"PID BA signed current limits and raw values");
        foreach(int raw in new[]{0,1,32767,32768,65534,65535}){
            byte[] row=[0,(byte)(raw>>8),(byte)(raw&255),(byte)(raw>>8),(byte)(raw&255)];
            double expected=(raw>=32768?raw-65536:raw)/10.0;
            var values=ObdJ1979MultiSignal.DecodeData(0xBA,row);
            Check(values is {Count:3}&&values[0].Number==0&&values[1].Number==expected&&values[2].Number==expected,
                "PID BA signed boundaries");
        }
        byte[] lowPressure=[3,0,100,255,255];
        var pressureValues=ObdJ1979MultiSignal.DecodeData(0xC5,lowPressure);
        Check(pressureValues is {Count:2}&&Math.Abs(pressureValues[0].Number-7.9)<1e-10&&
            Math.Abs(pressureValues[1].Number-5177.265)<1e-10,"PID C5 two independent fuel pressures");
        for(int bit=0;bit<2;bit++){
            lowPressure[0]=(byte)(1<<bit);
            Check(ObdJ1979MultiSignal.DecodeData(0xC5,lowPressure)?.Single()==pressureValues?[bit],"PID C5 support bit");
        }
        lowPressure[0]=0;
        Check(ObdJ1979MultiSignal.DecodeData(0xC5,lowPressure) is {Count:0},"PID C5 absent sensors");
        for(int mask=4;mask<256;mask++){
            lowPressure[0]=(byte)mask;
            Check(ObdJ1979MultiSignal.DecodeData(0xC5,lowPressure) is null,"PID C5 reserved bits");
        }
        foreach(int pid in new[]{0xBA,0xC5})
            Check(ObdJ1979MultiSignal.DecodeData(pid,new byte[4]) is null&&
                ObdJ1979MultiSignal.DecodeData(pid,new byte[6]) is null,"PID BA/C5 exact width");
        var egrFlow=ObdJ1979MultiSignal.DecodeData(0xB0,[3,0,20,255,255]);
        Check(egrFlow!=null&&egrFlow.Select(x=>x.Number).SequenceEqual(new[]{1.0,3276.75}),"PID B0 EGR flows");
        Check(ObdJ1979MultiSignal.DecodeData(0xB0,[2,0,20,255,255])?.Single().Number==3276.75&&
            ObdJ1979MultiSignal.DecodeData(0xB0,[0,0,20,255,255]) is {Count:0}&&
            ObdJ1979MultiSignal.DecodeData(0xB0,[4,0,20,255,255]) is null,"PID B0 independent support");
        for(int raw=0;raw<256;raw++)
            Check(Math.Abs((ObdJ1979MultiSignal.DecodeData(0xB2,[(byte)raw])?.Single().Number??-1)-raw*100.0/255)<1e-10,"PID B2 SOH");
        foreach(int pid in new[]{0xB4,0xB5,0xB6}){
            int width=ObdJ1979MultiSignal.Width(pid)!.Value,step=pid==0xB4?1:2;
            var baseline=new byte[width];
            if(pid==0xB4)baseline[1]=40;
            if(pid==0xB5)baseline[1]=125;
            for(int bit=0;bit<8;bit++){
                var row=(byte[])baseline.Clone();row[0]=(byte)(1<<bit);
                int offset=1+step*(bit+1);
                row[offset]=(byte)(pid==0xB4?65:pid==0xB5?125:0);
                if(step==2)row[offset+1]=20;
                var values=ObdJ1979MultiSignal.DecodeData(pid,row);
                Check(values is {Count:2}&&values[0].Number==0&&values[1].Name.Contains("-pack-"+"abcdefgh"[bit]+"-")&&
                    values[1].Number==(pid==0xB4?25:1),"HV aggregate and independent pack");
            }
            Check(ObdJ1979MultiSignal.DecodeData(pid,baseline) is {Count:1},"HV aggregate alone");
        }
        foreach(var pair in new[]{(Pid:0xB0,Width:5),(Pid:0xB2,Width:1),(Pid:0xB4,Width:10),(Pid:0xB5,Width:19),(Pid:0xB6,Width:19)})
            Check(ObdJ1979MultiSignal.DecodeData(pair.Pid,new byte[pair.Width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(pair.Pid,new byte[pair.Width+1]) is null,"Exact EGR and HV widths");
        var defSensors=ObdJ1979MultiSignal.DecodeData(0x9B,[0x3f,130,40,255]);
        Check(defSensors is {Count:3}&&defSensors.Select(x=>x.Number).SequenceEqual(new[]{32.5,0.0,100.0}),
            "PID 9B DEF concentration, temperature, level");
        Check(ObdJ1979Status.DecodeData(0x9B,[0x3f,130,40,255])?.Single().State=="PROPER_MIXTURE"&&
            ObdJ1979Status.DecodeData(0x9B,[0xe1,0,0,0])?.Single().State=="SENSOR_FAULT"&&
            ObdJ1979Status.DecodeData(0x9B,[0xf0,255,255,255]) is {Count:0}&&
            ObdJ1979MultiSignal.DecodeData(0x9B,[0xf0,255,255,255]) is {Count:0},"PID 9B support and type");
        var evapSensors=ObdJ1979MultiSignal.DecodeData(0xA3,[0x3f,0x80,0,0x7f,255,0,0,255,255]);
        Check(evapSensors is {Count:4}&&evapSensors.Select(x=>x.Number).SequenceEqual(new[]{-8.192,65.534,0.0,-0.002}),
            "PID A3 signed EVAP pressures");
        Check(ObdJ1979Status.DecodeData(0xA3,[0x3f,0x80,0,0x7f,255,0,0,255,255])?.Single().State=="SEALED"&&
            ObdJ1979Status.DecodeData(0xA3,[0x20,0,0,0,0,0,0,0,0]) is {Count:0}&&
            ObdJ1979Status.DecodeData(0xA3,[0x40,0,0,0,0,0,0,0,0]) is null&&
            ObdJ1979MultiSignal.DecodeData(0xA3,[0x40,0,0,0,0,0,0,0,0]) is null,"PID A3 seal support and reserved bits");
        for(int raw=0;raw<256;raw++)Check(ObdJ1979MultiSignal.DecodeData(0xAA,[(byte)raw])?.Single().Number==raw,
            "PID AA speed limit encoded km/h");
        foreach(var pair in new[]{(Pid:0x9B,Width:4),(Pid:0xA3,Width:9),(Pid:0xAA,Width:1)})
            Check(ObdJ1979MultiSignal.DecodeData(pair.Pid,new byte[pair.Width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(pair.Pid,new byte[pair.Width+1]) is null,"Exact new PID width");
        var fuelMass=ObdJ1979MultiSignal.DecodeResponse([1,0x9D],[0x41,0x9D,0,50,255,255]);
        Check(fuelMass is {Count:2}&&fuelMass[0].Name=="engine-fuel-mass-rate"&&fuelMass[0].Number==1&&
            fuelMass[1].Name=="vehicle-fuel-mass-rate"&&fuelMass[1].Number==1310.7,"PID 9D independent mass rates");
        Check(ObdJ1979MultiSignal.DecodeData(0x9E,[255,255])?.Single().Number==13107,"PID 9E kg/h");
        Check(ObdJ1979MultiSignal.DecodeData(0xA2,[255,255])?.Single().Number==2047.96875,"PID A2 mg/stroke");
        for(int bit=0;bit<8;bit++){
            byte[] data=[(byte)(1<<bit),255,255,255,255,255,255,255,255];
            var usage=ObdJ1979MultiSignal.DecodeData(0x9F,data);
            Check(usage is {Count:1}&&usage[0].Name=="fuel-system-"+(bit%2==0?"a":"b")+"-use-bank-"+(bit/2+1)&&
                usage[0].Number==100,"PID 9F individual bank/system support bit");
        }
        var actualGear=ObdJ1979MultiSignal.DecodeData(0xA4,[3,0xA0,3,232]);
        Check(actualGear is {Count:2}&&actualGear[0].Number==10&&actualGear[0].RawEncoded==10&&
            actualGear[1].Number==1,"PID A4 encoded gear and ratio");
        var def=ObdJ1979MultiSignal.DecodeData(0xA5,[3,255,255,255]);
        Check(def is {Count:2}&&def[0].Number==127.5&&def[1].Number==32.7675,"PID A5 dosing and cycle consumption");
        foreach(byte pid in new byte[]{0xA4,0xA5}){
            Check(ObdJ1979MultiSignal.DecodeData(pid,[0,255,255,255]) is {Count:0},"Unsupported slots are not readings");
            Check(ObdJ1979MultiSignal.DecodeData(pid,[4,255,255,255]) is null,"Unverified support bits rejected");
        }
        foreach(byte pid in new byte[]{0x9D,0x9E,0x9F,0xA2,0xA4,0xA5}){
            int width=ObdJ1979MultiSignal.Width(pid)!.Value;
            Check(ObdJ1979MultiSignal.DecodeData(pid,new byte[width-1]) is null&&
                ObdJ1979MultiSignal.DecodeData(pid,new byte[width+1]) is null,"Later PID exact length");
            Check(ObdJ1979Interpretation.Interpret([1,pid],new byte[]{0x41,pid}.Concat(new byte[width]).ToArray()).Positive,
                "Later PID routed into diagnostic interpreter");
        }
        for(int raw=0;raw<256;raw++){
            var torque=ObdJ1979MultiSignal.DecodeResponse([1,0x8E],[0x41,0x8E,(byte)raw]);
            Check(raw<125?torque is null:torque?.Single().Number==raw-125&&
                torque.Single().RawEncoded==raw,"PID 8E nonnegative physical friction torque");
        }
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x8E],[0x41,0x8E,125,0]) is null,
            "PID 8E requires exactly one byte");
        var configReply=ObdJ1979Interpretation.Interpret([1,0x4F,0x50,0x41,0x0C],
            [0x41,0x4F,4,16,0,77,0x50,100,0,0,0,0x41,0,0,0,0,0x0C,0x0C,0x80]);
        Check(configReply.Positive&&configReply.Description.Contains("PID 4F CONFIGURATION RAW=0410004D")&&
            configReply.Description.Contains("PID 50 CONFIGURATION RAW=64000000")&&
            configReply.Description.Contains("PID 41 RAW=00000000")&&
            configReply.Description.Contains("engine-rpm")&&!configReply.Description.Contains("unparsed"),
            "Historical configuration and monitoring records do not hide following RPM");
        Reject<InvalidDataException>(()=>ObdJ1979Interpretation.Interpret([1,0x50],[0x41,0x50,100,0,0,1]),
            "PID 50 reserved byte cannot be interpreted as configuration");
        Reject<InvalidDataException>(()=>ObdJ1979Interpretation.Interpret([1,0x4F],[0x41,0x4F,4,16,0]),
            "PID 4F truncated configuration rejected");
        var noxCounters=ObdJ1979MultiSignal.DecodeResponse([1,0x94],noxCounterReply);
        Check(noxCounters is not null&&noxCounters.Select(x=>x.Number).SequenceEqual(new double[]{0,65534,1}),
            "Unavailable NOx counters are not measured hours.");
        noxCounterReply[3]=0x80;
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x94],noxCounterReply) is null,
            "Reserved status bit rejects numeric NOx projection.");
        var noxIndependent=ObdJ1979Status.DecodeResponse([1,0x94],
            Convert.FromHexString("41940072FFFFFFFFFFFFFFFFFFFF"));
        Check(noxIndependent is {Count:3}&&noxIndependent.Select(x=>x.State)
            .SequenceEqual(new[]{"ENABLED","ACTIVE","UNSUPPORTED"}),
            "Inducement levels are independent of warning support.");
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x93],[0x41,0x93,0,255,255]) is {Count:0}&&
            ObdJ1979MultiSignal.DecodeResponse([1,0x93],[0x41,0x93,1,255,255])?.Single().Number==65535,
            "Cumulative MI counter has independent support and full unsigned range.");
        var wwhHours=ObdJ1979MultiSignal.DecodeResponse([1,0x91],[0x41,0x91,3,0,1,255,255]);
        Check(wwhHours is not null&&wwhHours.Select(x=>x.Number).SequenceEqual(new double[]{1,65535}),
            "Individual ECU WWH MI and B1 hour counters.");
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x90],[0x41,0x90,12,255,255])?.Single().Number==65535,
            "Vehicle WWH continuous MI hours.");
        Check(ObdJ1979MultiSignal.DecodeResponse([1,0x91],[0x41,0x91,16,0,1,255,255]) is null,
            "Reserved WWH bits rejected.");
        var signedPm=ObdJ1979MultiSignal.DecodeResponse([1,0x8F],[0x41,0x8F,10,0,128,0,0,127,255]);
        Check(signedPm is not null&&signedPm.Select(x=>x.Number).SequenceEqual(new double[]{-327.68,327.67}),
            "Signed PM normalized output, not unsigned concentration.");
        var scrReply=Convert.FromHexString("41888112840001000200030004FFFF");
        var scrNumbers=ObdJ1979MultiSignal.DecodeResponse([1,0x88],scrReply);
        Check(scrNumbers is not null&&scrNumbers.Select(x=>x.Number).SequenceEqual(new double[]{1,2,3,4,65535}),
            "SCR rolling distance counters retained separately.");
        var scrStates=ObdJ1979Status.TryRecord("0188",Convert.ToHexString(scrReply),"RAW")?.States;
        Check(scrStates is {Count:21}&&scrStates.Where(x=>x.State=="ACTIVE").Select(x=>x.Name)
            .SequenceEqual(new[]{"scr-inducement-active","scr-current-low-reagent","scr-history-1-incorrect-reagent",
                "scr-history-2-low-reagent","scr-history-3-consumption-deviation","scr-history-4-high-nox"}),
            "SCR current and historical flags kept separate.");
        Check(ObdJ1979Interpretation.Interpret([1,0x88],scrReply).Description.Contains("scr-history-4-active-distance"),
            "SCR history and status appear together in console.");
        scrReply[2]=1;
        Check(ObdJ1979Status.DecodeResponse([1,0x88],scrReply) is null&&
            ObdJ1979MultiSignal.DecodeResponse([1,0x88],scrReply) is null,
            "Inactive SCR with active reasons rejected.");
        foreach(var (mixedPid,mixedWidth,statusOffset) in new[]{(0x70,10,9),(0x71,6,5),(0x8B,7,1)}){
            for(var statusByte=0;statusByte<=255;statusByte++){
                var mixedPayload=new byte[mixedWidth];
                mixedPayload[0]=(byte)(mixedPid==0x8B?0x7F:0x3F);
                mixedPayload[statusOffset]=(byte)statusByte;
                var mixedNumeric=ObdJ1979MultiSignal.DecodeData(mixedPid,mixedPayload);
                var mixedStates=ObdJ1979Status.DecodeData(mixedPid,mixedPayload);
                Check((mixedNumeric is not null)==(statusByte<16)&&
                    (mixedStates is not null)==(mixedNumeric is not null)&&
                    (mixedNumeric is null||mixedNumeric.Count==(mixedPid==0x8B?3:4)),
                    "Mixed PID projections must agree on reserved state bits.");
            }
        }
        var boost=new byte[12];boost[0]=0x41;boost[1]=0x70;boost[2]=4;boost[11]=14;
        var boostStates=ObdJ1979Status.DecodeResponse([1,0x70],boost);
        Check(boostStates is {Count:1}&&boostStates[0].State=="CLOSED_LOOP","boost mask isolates status A");
        Check(ObdJ1979Interpretation.Interpret([1,0x70],boost).Description.Contains("CLOSED_LOOP"),
            "console includes categorical fields");
        boost[11]=0xFE;
        Check(ObdJ1979Status.DecodeResponse([1,0x70],boost) is null,"reserved boost bits rejected");
        return checks;
    }
}
