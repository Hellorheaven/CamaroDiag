using System.Buffers.Binary;

namespace CamaroDiagConnectors.Windows;

internal static class J1979UsbSelfTests
{
    private static void Require(bool ok){if(!ok)throw new Exception("CU/1 test failed");}
    private static byte[] Frame(byte kind,ushort seq,byte[] body){
        byte[] data=new byte[12+body.Length];"CJ"u8.CopyTo(data);data[2]=1;data[3]=kind;
        BinaryPrimitives.WriteUInt16LittleEndian(data.AsSpan(4),seq);
        BinaryPrimitives.WriteUInt16LittleEndian(data.AsSpan(6),(ushort)body.Length);
        body.CopyTo(data,8);
        BinaryPrimitives.WriteUInt32LittleEndian(data.AsSpan(data.Length-4),BinaryDiscovery.Crc32(data.AsSpan(0,data.Length-4)));
        return data;
    }
    private static byte[] Complete(byte[] profile,string vin)
    {
        using var data=new MemoryStream();
        data.Write(Frame(1,0,profile));
        ushort sequence=1;
        void Observe(byte[] request,byte[] response){
            byte[] body=new byte[8+request.Length+response.Length];
            body[0]=1;body[1]=(byte)request.Length;
            BinaryPrimitives.WriteUInt32LittleEndian(body.AsSpan(2),21);
            BinaryPrimitives.WriteUInt16LittleEndian(body.AsSpan(6),(ushort)response.Length);
            request.CopyTo(body,8);response.CopyTo(body,8+request.Length);
            data.Write(Frame(2,sequence++,body));
        }
        Observe([1,0],[0x41,0,0,0,0,0]);
        Observe([9,2],[0x49,2,1,..System.Text.Encoding.ASCII.GetBytes(vin)]);
        Observe([3],[0x43,0]);Observe([7],[0x47,0]);Observe([10],[0x4a,0]);
        Observe([2,2,0],[0x42,2,0,0,0]);
        Observe([6,0],[0x46,0,0,0,0,0]);Observe([8,0],[0x48,0,0,0,0,0]);Observe([9,0],[0x49,0,0,0,0,0]);
        byte[] summary=new byte[22];summary[0]=1;summary[1]=231;
        BinaryPrimitives.WriteUInt32LittleEndian(summary.AsSpan(2),9);
        BinaryPrimitives.WriteUInt32LittleEndian(summary.AsSpan(6),9);
        data.Write(Frame(3,sequence,summary));
        return data.ToArray();
    }
    private sealed class Sim(byte[] input):J1979UsbCapture.ILink {
        private int pos;
        internal int Writes;
        internal bool Closed;
        public int Read(byte[] data,int offset,int size,int timeoutMs){
            int n=Math.Min(7,Math.Min(size,input.Length-pos));Array.Copy(input,pos,data,offset,n);pos+=n;return n;
        }
        public void Write(byte[] data,int timeoutMs)=>Writes++;
        public void CheckNoBufferedInput(){if(Writes==2&&pos!=input.Length)throw new IOException("Trailing bytes");}
        public void Dispose()=>Closed=true;
    }
    internal static void Run(){
        J1979CampaignSemantics.ObservationRow[] rows=[
            new("0100","410080000001","PASSED"),new("0120","412080000000","PASSED"),
            new("010C","410C1AF8","PASSED"),new("010C","410C0FA0","PASSED"),
            new("020200","4202000000","PASSED"),new("03","43010301","PASSED"),
            new("07",null,"TIMEOUT"),new("0600","460080000001","PASSED"),
            new("0800","480080000000","PASSED"),new("0900","490040000000","PASSED")];
        var observed=J1979CampaignSemantics.SummarizeObservations(rows);
        Require(observed.Inventory.Select(i=>i.State).SequenceEqual(
            new[]{"COMPLETE","NOT_APPLICABLE","PARTIAL","COMPLETE","COMPLETE"}));
        Require(observed.Inventory[0].AdvertisedIds.SequenceEqual(new[]{1,33})&&observed.Inventory[0].VerifiedPages==2);
        Require(observed.DtcModes[0].Codes!.SequenceEqual(new[]{"P0301"})&&observed.DtcModes[1].Status=="TIMEOUT");
        Require(observed.DtcModes[1].Codes is null&&observed.DtcModes[2].Status is null);
        Require(observed.Measurements.Select(m=>m.Number).SequenceEqual(new[]{1726.0,1000.0}));
        var invalidSummary=J1979CampaignSemantics.SummarizeObservations([..rows,new("0120","4120800000","PASSED")]);
        Require(invalidSummary.Inventory[0].State=="PARTIAL"&&invalidSummary.Inventory[0].AdvertisedIds.SequenceEqual(new[]{1}));
        byte[] key=Enumerable.Range(0,32).Select(i=>(byte)i).ToArray();
        byte[] hello=J1979UsbAuth.Hello(0x7e0,0x7e8,false,10000,Enumerable.Repeat((byte)'H',32).ToArray());
        byte[] challenge=[.. "CU\x01\x02"u8,.. Enumerable.Repeat((byte)'D',32),
            .. Convert.FromHexString("b97b539ae306e6525316479277660def5260ffaa27908b36a82d071cd3f51694")];
        byte[] proof=[.. "CU\x01\x03"u8,.. Convert.FromHexString("effe75029406a796ee6bc3a18c55a59298f7d4760996d8a3e40ff660ac691590")];
        Require(J1979UsbAuth.Proof(hello,challenge,key).SequenceEqual(proof));
        byte[] summary=new byte[22];summary[0]=4;
        byte[] capture=[.. Frame(1,0,hello[4..17]),.. Frame(3,1,summary)];
        var good=new Sim([.. challenge,.. capture]);using var raw=new MemoryStream();
        var result=new J1979UsbCapture(good).RunRequest(hello,10000,key,raw);
        Require(result.DeviceCredentialAuthenticated&&result.FrameIntegrityVerified&&result.CaptureIntegrityVerified&&!result.PhysicalVehicleVerified&&good.Closed&&good.Writes==2);
        Require(raw.ToArray().SequenceEqual(capture));
        using(var offline=new MemoryStream(capture)){
            var replay=J1979UsbCapture.Inspect(offline);
            Require(replay.CaptureIntegrityVerified&&!replay.DeviceCredentialAuthenticated&&
                !replay.PhysicalVehicleVerified&&!replay.EvidenceAuthenticated);
            Require(replay.CaptureProfile==new J1979UsbCapture.Profile(0x7e0,0x7e8,false,10000)&&
                replay.Summary==result.Summary&&replay.Records==result.Records);
            using var json=new MemoryStream();
            string digest=Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(capture)).ToLowerInvariant();
            J1979NativeReport.WriteOffline(json,replay,"Camaro","ECM","offline","fixture.cj",digest,"1G1FA1RXXR0123456");
            using var doc=System.Text.Json.JsonDocument.Parse(json.ToArray());
            var root=doc.RootElement;
            Require(root.GetProperty("schema").GetString()=="camarodiag-functional-j1979-embedded-evidence-v1");
            Require(root.GetProperty("source").GetString()=="OFFLINE_CAPTURE"&&root.GetProperty("capture_sha256").GetString()==digest);
            Require(root.GetProperty("capture_integrity_verified").GetBoolean()&&
                !root.GetProperty("device_credential_authenticated").GetBoolean()&&
                !root.GetProperty("hardware_provenance_verified").GetBoolean()&&
                !root.GetProperty("permits_programming").GetBoolean());
            Require(root.GetProperty("vin_match").GetString()=="UNVERIFIED"&&
                root.GetProperty("summary").GetProperty("counts").GetProperty("PASSED").GetInt32()==0);
            bool refused=false;
            try{J1979NativeReport.WriteOffline(Stream.Null,result,"Camaro","ECM","USB","fixture.cj",digest,null);}
            catch(ArgumentException){refused=true;}
            Require(refused);
        }
        foreach(var damaged in new[]{capture[..^1],capture.Concat(new byte[]{0}).ToArray()}){
            using var offline=new MemoryStream(damaged);
            var replay=J1979UsbCapture.Inspect(offline);
            Require(!replay.CaptureIntegrityVerified&&replay.CaptureProfile is not null&&replay.Error is not null);
        }
        var invalidProfile=hello[4..17];invalidProfile[8]=2;
        using(var offline=new MemoryStream([..Frame(1,0,invalidProfile),..Frame(3,1,summary)])){
            var replay=J1979UsbCapture.Inspect(offline);
            Require(!replay.CaptureIntegrityVerified&&replay.CaptureProfile is null);
        }
        Require(J1979NativeReport.VinMatch(result,null)=="NOT_REQUESTED");
        Require(J1979NativeReport.VinMatch(result,"1G1FA1RXXR0123456")=="UNVERIFIED");
        using(var json=new MemoryStream()){
            J1979NativeReport.Write(json,result,"test","synthetic","ECM","sim",0x7e0,0x7e8,false,10000,0,"sim.cj");
            using var document=System.Text.Json.JsonDocument.Parse(json.ToArray());
            var modes=document.RootElement.GetProperty("service_observations").EnumerateArray().ToArray();
            Require(modes.Length==8&&modes.All(m=>m.GetProperty("attempted").GetInt32()==0));
        }
        byte[] bad=challenge.ToArray();bad[^1]^=1;
        var wrong=new Sim([.. bad,.. capture]);using var badRaw=new MemoryStream();
        result=new J1979UsbCapture(wrong).RunRequest(hello,10000,key,badRaw);
        Require(!result.DeviceCredentialAuthenticated&&!result.FrameIntegrityVerified&&wrong.Closed&&wrong.Writes==1);
        byte[] forged=summary.ToArray();forged[0]=1;forged[1]=3;
        var fake=new Sim([.. challenge,.. Frame(1,0,hello[4..17]),.. Frame(3,1,forged)]);
        using var fakeRaw=new MemoryStream();
        result=new J1979UsbCapture(fake).RunRequest(hello,10000,key,fakeRaw);
        Require(!result.CaptureIntegrityVerified&&result.Summary is null);
        byte[] initial=[1,2,1,0,0,0,6,0,1,0,0x41,0,0,0,0,0];
        byte[] missing=new byte[22];missing[0]=1;missing[1]=3;missing[2]=1;missing[6]=1;
        var incomplete=new Sim([.. challenge,.. Frame(1,0,hello[4..17]),.. Frame(2,1,initial),.. Frame(3,2,missing)]);
        using var incompleteRaw=new MemoryStream();
        result=new J1979UsbCapture(incomplete).RunRequest(hello,10000,key,incompleteRaw);
        Require(!result.CaptureIntegrityVerified&&result.Steps.Count==1);
        using(var offline=new MemoryStream([..Frame(1,0,hello[4..17]),..Frame(2,1,initial),..Frame(3,2,missing)])){
            var replay=J1979UsbCapture.Inspect(offline);
            Require(!replay.CaptureIntegrityVerified&&replay.Steps.Count==1&&
                replay.Steps[0].RequestHex=="0100"&&replay.Summary is null);
        }
        var rpm=new J1979CampaignSemantics.Step(6,1,1,[1,12],[0x41,12,0x1a,0xf8]);
        Require(rpm.PidMeasurement is { Number:1726, Unit:"rpm" });
        var freeze=new J1979CampaignSemantics.Step(7,1,1,[2,5,0],[0x42,5,0,90]);
        Require(freeze.PidMeasurement is { Mode:2,Number:50 });
        Require(new J1979CampaignSemantics.Step(8,2,1,[1,0xa1],[0x41,0xa1,1]).PidMeasurement is null);
        var codes=new J1979CampaignSemantics.Step(3,1,1,[3],[0x43,4,1,0x23,0x45,0x67,0x89,0xab,0xcd,0xef]);
        Require(codes.DtcCodes!.SequenceEqual(new[]{"P0123","C0567","B09AB","U0DEF"}));
        var denied=new J1979CampaignSemantics.Step(4,3,1,[7],[0x7f,7,0x11]);
        Require(denied.DtcCodes is null&&denied.NegativeResponseCode==0x11);
        Require(new J1979CampaignSemantics.Step(5,1,1,[10],[0x4a,0]).DtcCodes!.Count==0);
        var monitor=new J1979CampaignSemantics.Step(9,1,1,[6,1],Convert.FromHexString("4601010212340000FFFF01030280000001FFFE"));
        Require(monitor.MonitorRecords is {Count:2} records&&records[0].ValueEncoded==0x1234&&
            records[1].MinimumEncoded==1&&records[1].MaximumEncoded==65534);
        Require(new J1979CampaignSemantics.Step(9,1,1,[6,0],Convert.FromHexString("460080000000")).MonitorRecords is null);
        var cal=new J1979CampaignSemantics.Step(10,1,1,[9,4],Convert.FromHexString("49040143414C31000000000000000000000000"));
        Require(cal.Identification?.Values.SequenceEqual(new[]{"CAL1"})==true);
        var cvn=new J1979CampaignSemantics.Step(11,1,1,[9,6],Convert.FromHexString("49060201020304FFFFFFFF"));
        Require(cvn.Identification?.Values.SequenceEqual(new[]{"01020304","FFFFFFFF"})==true);
        byte[] fullCal=[0x49,4,255,..Enumerable.Repeat((byte)'A',255*16)];
        byte[] fullCvn=[0x49,6,255,..new byte[255*4]];
        Require(new J1979CampaignSemantics.Step(11,1,1,[9,4],fullCal).Identification?.Values.Count==255);
        Require(new J1979CampaignSemantics.Step(11,1,1,[9,6],fullCvn).Identification?.Values.Count==255);
        byte[] blankLast=fullCal.ToArray();Array.Fill(blankLast,(byte)' ',blankLast.Length-16,16);
        byte[] embeddedZero=fullCal.ToArray();embeddedZero[^2]=0;
        foreach(byte[] malformedCal in new[]{fullCal[..^1],fullCal.Concat(new byte[]{0}).ToArray(),blankLast,embeddedZero}){
            bool rejected=false;
            try{_ = new J1979CampaignSemantics.Step(11,1,1,[9,4],malformedCal);}
            catch(IOException){rejected=true;}
            Require(rejected);
        }
        Require(new J1979CampaignSemantics.Step(12,1,1,[9,4],
            Convert.FromHexString("49040143004131000000000000000000000000")).Identification is null);
        var ready=new J1979CampaignSemantics.Step(13,1,1,[1,1],Convert.FromHexString("410182112105")).MonitorReadiness!;
        Require(ready.MilOn&&ready.ConfirmedDtcCount==2&&!ready.CompressionIgnition);
        Require(!ready.SupportedMonitors["misfire"]&&!ready.SupportedMonitors["catalyst"]&&
            ready.SupportedMonitors["oxygen-sensor"]&&!ready.SupportedMonitors.ContainsKey("evaporative-system"));
        var diesel=new J1979CampaignSemantics.Step(14,1,1,[1,1],Convert.FromHexString("410100084040")).MonitorReadiness!;
        Require(diesel.CompressionIgnition&&!diesel.SupportedMonitors["particulate-filter"]&&
            !diesel.SupportedMonitors.ContainsKey("oxygen-sensor-heater"));
        var page=new J1979CampaignSemantics.Step(15,1,1,[1,0],Convert.FromHexString("410080000003")).InventoryPage!;
        Require(page.HasNextPage&&page.SupportedIds.SequenceEqual(new[]{1,31}));
        var trigger=new J1979CampaignSemantics.Step(16,1,1,[2,2,0],Convert.FromHexString("4202000123")).FreezeFrameTrigger!;
        Require(trigger.Present&&trigger.Dtc=="P0123");
        Require(new J1979CampaignSemantics.Step(17,1,1,[2,2,0],Convert.FromHexString("4202000000")).FreezeFrameTrigger is {Present:false,Dtc:null});
        var odo=new J1979CampaignSemantics.Step(18,1,1,[1,0xA6],Convert.FromHexString("41A60012D687"));
        Require(odo.PidMeasurement is {Number:123456.7,Unit:"km"});
        Require(new J1979CampaignSemantics.Step(19,1,1,[1,0xA6],Convert.FromHexString("41A6FFFFFFFF")).PidMeasurement?.Number==429496729.5);
        Require(new J1979CampaignSemantics.Step(20,2,1,[1,0xA6],Convert.FromHexString("41A60012D687")).PidMeasurement is null);
        // Port the successful Python CLI fixture as well as a partial
        // campaign: both must have the proper file and exit-code semantics.
        const string documentedVin="1G1FA1RXXR0123456";
        byte[] complete=Complete(hello[4..17],documentedVin);
        string folder=Path.Combine(Path.GetTempPath(),"cd-cj1-"+Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(folder);
        try{
            string source=Path.Combine(folder,"source.cj"),target=Path.Combine(folder,"report.json");
            File.WriteAllBytes(source,complete);
            string[] args=[J1979UsbCli.ExportAlias,"--input",source,"--output",target,
                "--vehicle","Camaro 2012","--ecu","ECM","--connector","bench","--vin"," 1g1fa1rxxr0123456 "];
            Require(J1979UsbCli.Export(args)==0&&File.Exists(target));
            byte[] saved=File.ReadAllBytes(target);
            using(var doc=System.Text.Json.JsonDocument.Parse(saved)){
                var root=doc.RootElement;
                Require(root.GetProperty("declared_vehicle").GetString()=="Camaro 2012"&&
                    root.GetProperty("declared_vin").GetString()==documentedVin&&
                    root.GetProperty("source").GetString()=="OFFLINE_CAPTURE"&&
                    root.GetProperty("capture_integrity_verified").GetBoolean()&&
                    root.GetProperty("observed_vin").GetString()==documentedVin&&
                    root.GetProperty("vin_match").GetString()=="MATCH"&&
                    root.GetProperty("steps").GetArrayLength()==9&&
                    root.GetProperty("summary").GetProperty("end").GetString()=="COMPLETE");
            }
            Require(J1979UsbCli.Export(args)==2&&File.ReadAllBytes(target).SequenceEqual(saved));
            string refused=Path.Combine(folder,"refused.json");
            var mixed=args.ToArray();mixed[4]=refused;
            Require(J1979UsbCli.Export([..mixed,"--port","COM5"])==2&&!File.Exists(refused));
            var invalid=mixed.ToArray();invalid[^1]="INVALID";
            Require(J1979UsbCli.Export(invalid)==2&&!File.Exists(refused));
            var same=args.ToArray();same[4]=source;
            Require(J1979UsbCli.Export(same)==2&&File.ReadAllBytes(source).SequenceEqual(complete));
            var mismatch=mixed.ToArray();mismatch[^1]="1FA6P8TH0L5100000";
            Require(J1979UsbCli.Export(mismatch)==2&&File.Exists(refused));
            using(var doc=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(refused)))
                Require(doc.RootElement.GetProperty("vin_match").GetString()=="MISMATCH");
            File.Delete(refused);
            File.WriteAllBytes(source,capture);
            Require(J1979UsbCli.Export(mixed)==2&&File.Exists(refused));
            using(var doc=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(refused)))
                Require(doc.RootElement.GetProperty("summary").GetProperty("end").GetString()=="LINK_FAULT");
        }finally{Directory.Delete(folder,true);}
        var partial=new Sim([.. challenge,.. capture[..^1]]);using var partialRaw=new MemoryStream();
        result=new J1979UsbCapture(partial).RunRequest(hello,10000,key,partialRaw);
        Require(result.DeviceCredentialAuthenticated&&!result.FrameIntegrityVerified&&partial.Closed&&partialRaw.Length==capture.Length-1);
    }
}
