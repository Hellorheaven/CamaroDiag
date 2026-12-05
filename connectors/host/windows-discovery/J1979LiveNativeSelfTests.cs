using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;

namespace CamaroDiagConnectors.Windows;

internal static class J1979LiveNativeSelfTests
{
    private const string Vin="1G1FA1RXXR0123456";
    private static void Check(bool condition,string detail)
    {if(!condition)throw new InvalidOperationException("Native live regression: "+detail);}
    private static void P16(byte[] b,int at,int n)=>BinaryPrimitives.WriteUInt16LittleEndian(b.AsSpan(at),checked((ushort)n));
    private static void P32(byte[] b,int at,int n)=>BinaryPrimitives.WriteUInt32LittleEndian(b.AsSpan(at),checked((uint)n));
    private static byte[] Frame(int kind,int sequence,byte[] body)
    {
        var data=new byte[12+body.Length];data[0]=(byte)'C';data[1]=(byte)'L';data[2]=1;data[3]=(byte)kind;
        P16(data,4,sequence);P16(data,6,body.Length);body.CopyTo(data,8);
        BinaryPrimitives.WriteUInt32LittleEndian(data.AsSpan(8+body.Length),BinaryDiscovery.Crc32(data.AsSpan(0,8+body.Length)));
        return data;
    }
    private static byte[] Observation(int phase,int state,int cycle,int pid,int start,byte[] request,byte[] response)
    {
        var data=new byte[26+response.Length];
        data[0]=(byte)phase;data[1]=(byte)state;data[2]=1;P16(data,4,cycle);data[6]=(byte)pid;
        P32(data,8,start);P32(data,12,start+5);P16(data,16,100);P16(data,18,response.Length);P32(data,20,5);
        request.CopyTo(data,24);response.CopyTo(data,26);return data;
    }
    private static List<byte[]> Bodies(J1979LiveNative.Profile profile)
    {
        byte[] vin=[0x49,2,1,..Encoding.ASCII.GetBytes(Vin)];
        var terminal=new byte[128];terminal[1]=15;P16(terminal,2,2);
        P32(terminal,4,7);P32(terminal,8,4);P32(terminal,12,4);
        P32(terminal,24,125);P32(terminal,28,60);
        terminal[32]=32;terminal[33]=16;P16(terminal,64,2);P16(terminal,66,2);
        return [
            profile.Encode(),
            Observation(1,1,0,0,0,[9,2],vin),
            Observation(2,1,0,0,5,[1,0],[0x41,0,8,0x10,0,0]),
            Observation(4,2,1,5,10,[1,5],[0x41,5,0x50]),
            Observation(4,2,1,12,15,[1,12],[0x41,12,0x12,0x34]),
            Observation(4,2,2,5,110,[1,5],[0x41,5,0x51]),
            Observation(4,2,2,12,115,[1,12],[0x41,12,0x12,0x35]),
            Observation(5,1,0,0,120,[9,2],vin),
            terminal
        ];
    }
    private static byte[] Capture(List<byte[]> bodies)=>bodies.SelectMany((b,i)=>Frame(i==0?1:i==bodies.Count-1?3:2,i,b)).ToArray();
    private sealed class Sim(byte[] bytes):J1979UsbCapture.ILink
    {
        internal int Writes,Offset;
        internal bool Closed;
        public int Read(byte[] target,int offset,int count,int timeout)
        {
            int n=Math.Min(7,Math.Min(count,bytes.Length-Offset));
            Array.Copy(bytes,Offset,target,offset,n);Offset+=n;return n;
        }
        public void Write(byte[] data,int timeout){Writes++;}
        public void CheckNoBufferedInput()
        {
            if(Writes==2&&Offset!=bytes.Length)throw new IOException("Trailing CL/1 bytes");
        }
        public void Dispose(){Closed=true;}
    }
    private static void Prefix(J1979LiveNative.Profile profile,byte[] full)
    {
        var bodies=Bodies(profile);
        byte[] original=bodies.Take(bodies.Count-1).SelectMany((b,i)=>Frame(i==0?1:2,i,b)).ToArray();
        byte[] terminal=Frame(3,bodies.Count-1,bodies[^1]);
        foreach(var (tail,reason) in new (byte[],string)[]{
            (Array.Empty<byte>(),"MISSING_TERMINAL"),(terminal[..5],"TRUNCATED_HEADER"),
            (terminal[..^1],"TRUNCATED_RECORD")})
        {
            var prefix=J1979LiveNative.InspectPrefix([..original,..tail],Vin);
            Check(Equals(prefix["prefix_integrity_verified"],true)&&Equals(prefix["capture_integrity_verified"],false)&&
                Equals(prefix["execution_completed"],false)&&Equals(prefix["terminal_present"],false),"prefix is not completed");
            Check(Equals(prefix["complete_records"],8)&&Equals(prefix["complete_observations"],7)&&
                Equals(prefix["discarded_tail_bytes"],tail.Length)&&Equals(prefix["last_complete_offset"],original.Length)&&
                Equals(prefix["interruption"],reason),"prefix offsets and interruption");
            Check(Equals(prefix["raw_samples_in_prefix"],4)&&Equals(prefix["final_identity_observed_in_prefix"],true),
                "prefix observations retained without terminal claim");
        }
        void Reject(byte[] source,string vin=Vin)
        {
            bool rejected=false;
            try{J1979LiveNative.InspectPrefix(source,vin);}
            catch(InvalidDataException){rejected=true;}
            Check(rejected,"invalid prefix rejected");
        }
        var directory=Directory.CreateTempSubdirectory("camarodiag-cl1-prefix-");
        try
        {
            string source=Path.Combine(directory.FullName,"partial.cl"),report=Path.Combine(directory.FullName,"report.json");
            string proof=Path.Combine(directory.FullName,"proof.json");
            File.WriteAllBytes(source,[..original,..terminal[..5]]);
            J1979LiveNativeCli.InspectPrefix(source,Vin,report);
            var verified=J1979LiveNativeCli.VerifyPrefix(source,Vin,report,proof);
            Check(Equals(verified["consistent"],true)&&Equals(verified["execution_completed"],false),"prefix proof remains partial");
            string text=File.ReadAllText(report);
            File.WriteAllText(report,text.Replace("\"execution_completed\":false","\"execution_completed\":true"));
            bool refused=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,report,proof+".bad");}
            catch(InvalidDataException){refused=true;}
            Check(refused&&!File.Exists(proof+".bad"),"prefix completion claim rejected");
            File.WriteAllText(report,text);
            File.WriteAllBytes(source,full);
            refused=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,report,proof+".full");}
            catch(InvalidDataException){refused=true;}
            Check(refused&&!File.Exists(proof+".full"),"terminal cannot enter prefix verifier");
        }
        finally{directory.Delete(true);}
        byte[] corrupt=original.ToArray();corrupt[^1]^=1;
        Reject(corrupt);Reject(full);Reject([..full,0]);Reject([..original,(byte)'X']);
        Reject([..original,(byte)'C',(byte)'L',2]);Reject(original,"1FA6P8TH0L5100000");
        (bodies[3],bodies[4])=(bodies[4],bodies[3]);
        Reject(bodies.Take(bodies.Count-1).SelectMany((b,i)=>Frame(i==0?1:2,i,b)).ToArray());
    }

    private static void VerifyScalarExport(byte[] capture)
    {
        var directory=Directory.CreateTempSubdirectory("camarodiag-live-");
        try
        {
            string source=Path.Combine(directory.FullName,"live.cl");
            string report=Path.Combine(directory.FullName,"projection.json");
            File.WriteAllBytes(source,capture);
            var changedBodies=Bodies(new J1979LiveNative.Profile(0x7e0,0x7e8,false,Vin,[5,12],2,100,1000));
            changedBodies[3][28]=0x52;changedBodies[5][28]=0x53;
            string second=Path.Combine(directory.FullName,"second.cl");
            File.WriteAllBytes(second,Capture(changedBodies));
            string complete=Path.Combine(directory.FullName,"complete.json"),terminalProof=Path.Combine(directory.FullName,"terminal-proof.json");
            J1979LiveNativeCli.Inspect(source,Vin,complete,portable:true);
            var terminal=J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof,prefix:false);
            Check(Equals(terminal["execution_completed"],true)&&Equals(terminal["credential_independently_verified"],false),
                "terminal receipt does not prove host credential");
            string completeText=File.ReadAllText(complete);
            var liveFields=System.Text.Json.JsonSerializer.Deserialize<Dictionary<string,object?>>(completeText)!;
            liveFields["source"]="LIVE_USB_CU3";liveFields["device_credential_authenticated"]=true;
            liveFields["client_proof_sent"]=true;liveFields["cancelled"]=false;liveFields["observed_vin"]=Vin;
            liveFields["started_at_utc"]="2026-11-28T10:00:00.100Z";
            liveFields["finished_at_utc"]="2026-11-28T10:00:00.2000000+00:00";
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            var liveProof=J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".live",prefix:false);
            Check(Equals(liveProof["declared_live_credential_authenticated"],true)&&
                Equals(liveProof["credential_independently_verified"],false),"declared live authentication is not replayed");
            object? priorSummary=liveFields["summary"],priorResult=liveFields["result"],priorError=liveFields["error"];
            liveFields["capture_integrity_verified"]=false;
            liveFields["summary"]=null;liveFields["result"]=null;
            liveFields["error"]="CU/3 cancelled after retaining the complete original";
            liveFields["client_proof_sent"]=false;liveFields["cancelled"]=true;
            liveFields["observed_vin"]=null;
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            var failed=J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".failed",prefix:false);
            Check(Equals(failed["consistent"],true)&&Equals(failed["verified"],false)&&
                Equals(failed["execution_completed"],false)&&
                Equals(failed["original_terminal_completed"],true)&&
                Equals(failed["host_failure_declared"],true)&&
                Equals(failed["host_cancellation_declared"],true),
                "failed host report retains original completion only as separately declared replay");
            string failedJson=File.ReadAllText(terminalProof+".failed");
            Check(failedJson.Contains("\"replayed\"")&&failedJson.Contains("\"summary\""),
                "failed host proof still retains independent raw replay");
            liveFields["cancelled"]=false;
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            var errorOnly=J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,
                terminalProof+".error",prefix:false);
            Check(Equals(errorOnly["host_failure_declared"],true)&&
                Equals(errorOnly["host_cancellation_declared"],false)&&
                Equals(errorOnly["execution_completed"],false),
                "explicit CU/3 host failure without cancellation remains incomplete");
            liveFields["error"]=null;
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            bool missingFailureRejected=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".no-reason",prefix:false);}
            catch(InvalidDataException){missingFailureRejected=true;}
            Check(missingFailureRejected&&!File.Exists(terminalProof+".no-reason"),
                "unverified CU/3 report without cancellation or error rejected");
            liveFields["error"]=new string('X',8193);
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            bool oversizedFailureRejected=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".too-long",prefix:false);}
            catch(InvalidDataException){oversizedFailureRejected=true;}
            Check(oversizedFailureRejected&&!File.Exists(terminalProof+".too-long"),
                "oversized CU/3 failure description rejected");
            liveFields["error"]="CU/3 cancelled after retaining the complete original";
            liveFields["cancelled"]=true;
            liveFields["summary"]=priorSummary;
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            bool refusedFailed=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".forged",prefix:false);}
            catch(InvalidDataException){refusedFailed=true;}
            Check(refusedFailed&&!File.Exists(terminalProof+".forged"),"unverified report cannot inject a full summary");
            liveFields["summary"]=null;liveFields["result"]=priorResult;
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            refusedFailed=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".forged-result",prefix:false);}
            catch(InvalidDataException){refusedFailed=true;}
            Check(refusedFailed&&!File.Exists(terminalProof+".forged-result"),"unverified report cannot inject a full result");
            liveFields["summary"]=priorSummary;liveFields["result"]=priorResult;liveFields["error"]=priorError;
            liveFields["capture_integrity_verified"]=true;liveFields["client_proof_sent"]=true;
            liveFields["cancelled"]=false;liveFields["observed_vin"]=Vin;
            liveFields["finished_at_utc"]="2026-11-28T10:00:00.010Z";
            File.WriteAllText(complete,System.Text.Json.JsonSerializer.Serialize(liveFields));
            bool terminalRejected=false;
            try{J1979LiveNativeCli.VerifyPrefix(source,Vin,complete,terminalProof+".bad",prefix:false);}
            catch(InvalidDataException){terminalRejected=true;}
            Check(terminalRejected&&!File.Exists(terminalProof+".bad"),"reversed declared UTC rejected");
            string comparison=Path.Combine(directory.FullName,"comparison.json");
            var compared=J1979ScalarComparison.Export([source,second],Vin,0x7e0,0x7e8,false,comparison);
            Check(compared.AllNumericComplete&&compared.AllIdentitiesRechecked,"comparison complete");
            using(var comparedJson=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(comparison)))
            {
                var root=comparedJson.RootElement;
                var coolant=root.GetProperty("channel_comparison")[0];
                Check(coolant.GetProperty("comparable").GetBoolean()&&coolant.GetProperty("mean_range").GetDouble()==2&&
                    !root.GetProperty("time_aligned").GetBoolean()&&!root.GetProperty("physical_vehicle_verified").GetBoolean(),
                    "comparison preserves scalar semantics");
            }
            string comparisonProof=Path.Combine(directory.FullName,"comparison-proof.json");
            J1979ScalarComparison.Export([source,second],Vin,0x7e0,0x7e8,false,comparisonProof,candidatePath:comparison);
            Check(File.Exists(comparisonProof),"comparison verification proof");
            bool wrongComparison=false;
            try{J1979ScalarComparison.Export([second,source],Vin,0x7e0,0x7e8,false,comparisonProof+".bad",candidatePath:comparison);}
            catch(InvalidDataException){wrongComparison=true;}
            Check(wrongComparison&&!File.Exists(comparisonProof+".bad"),"comparison source order is bound");
            string duplicate=Path.Combine(directory.FullName,"duplicate.cl");File.WriteAllBytes(duplicate,capture);
            bool duplicateRejected=false;
            try{J1979ScalarComparison.Export([source,duplicate],Vin,0x7e0,0x7e8,false,comparisonProof+".dup");}
            catch(InvalidDataException){duplicateRejected=true;}
            Check(duplicateRejected&&!File.Exists(comparisonProof+".dup"),"duplicate original bytes refused");
            J1979LiveNativeCli.ExportScalar(source,Vin,report,csv:false);
            string proof=Path.Combine(directory.FullName,"proof.json");
            Check(J1979LiveNativeCli.VerifyScalar(source,Vin,report,proof).NumericProjectionComplete,
                "canonical scalar export is reproducible");
            using(var receipt=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(proof)))
            {
                var root=receipt.RootElement;
                Check(root.GetProperty("consistent").GetBoolean()&&
                    !root.GetProperty("physical_vehicle_verified").GetBoolean()&&
                    root.GetProperty("projection_sha256").GetString()==
                    Convert.ToHexString(SHA256.HashData(File.ReadAllBytes(report))).ToLowerInvariant(),"portable proof scope");
            }
            string csv=Path.Combine(directory.FullName,"values.csv");
            J1979LiveNativeCli.ExportScalar(source,Vin,csv,csv:true);
            var csvOriginal=File.ReadAllText(csv);
            Check(J1979LiveNativeCli.VerifyScalar(source,Vin,csv,csv:true).NumericProjectionComplete,"scalar CSV replay");
            File.WriteAllText(csv,csvOriginal.Replace(",40,",",4.0000000000000000e+01,"));
            Check(J1979LiveNativeCli.VerifyScalar(source,Vin,csv,csv:true).NumericProjectionComplete,"cross-host decimal");
            File.WriteAllText(csv,csvOriginal.Replace(",40,",",41,"));
            bool csvRejected=false;
            try{J1979LiveNativeCli.VerifyScalar(source,Vin,csv,csv:true);}catch(InvalidDataException){csvRejected=true;}
            Check(csvRejected,"modified scalar CSV rejected");
            const string numericHeader="cycle,pid_hex,elapsed_ms,source_status,interpretation,name,number,unit,response_hex,vin,tx_can_id,rx_can_id,capture_sha256\r\n";
            string zero=numericHeader+"1,0C,10,RAW,DOCUMENTED_SCALAR,\"engine-rpm\",0.0,\"rpm\",410C0000,"+Vin+",7E0,7E8,"+new string('a',64)+"\r\n";
            J1979PortableScalarVerification.VerifyCsv(Encoding.UTF8.GetBytes(zero),Encoding.UTF8.GetBytes(zero.Replace(",0.0,",",-0.0e+10,")));
            foreach(string value in new[]{"1e-999","-1e-999","0.001e-999"})
            {
                bool rejected=false;
                try{J1979PortableScalarVerification.VerifyCsv(Encoding.UTF8.GetBytes(zero),Encoding.UTF8.GetBytes(zero.Replace(",0.0,",","+value+",")));}
                catch(InvalidDataException){rejected=true;}
                Check(rejected,"nonzero underflow must not masquerade as zero");
            }
            bool collision=false;
            try{J1979LiveNativeCli.VerifyScalar(source,Vin,report,proof);}
            catch(IOException){collision=true;}
            Check(collision,"existing proof not overwritten");

            void Reject(string vin,string reason)
            {
                try{_ = J1979LiveNativeCli.VerifyScalar(source,vin,report);}
                catch(InvalidDataException){return;}
                throw new InvalidOperationException(reason);
            }

            Reject("1FA6P8TH0L5100000","projection verification accepted a different VIN");
            byte[] original=File.ReadAllBytes(report);
            using(var json=System.Text.Json.JsonDocument.Parse(original))
            {
                // Different property order and whitespace are valid across hosts.
                var reordered=json.RootElement.EnumerateObject().Reverse().ToDictionary(p=>p.Name,p=>p.Value);
                File.WriteAllBytes(report,System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(reordered));
                Check(J1979LiveNativeCli.VerifyScalar(source,Vin,report).NumericProjectionComplete,"portable property order");
            }
            string text=Encoding.UTF8.GetString(original);
            File.WriteAllText(report,text.Replace("\"count\": 2","\"count\": 2.0"));
            Reject(Vin,"integer counters accepted as decimals");
            File.WriteAllText(report,text.Insert(text.IndexOf('{')+1,"\"vin\":\""+Vin+"\","));
            Reject(Vin,"duplicate JSON property accepted");
            var tampered=(byte[])original.Clone();
            tampered[1]=(byte)(tampered[1]^1);
            File.WriteAllBytes(report,tampered);
            Reject(Vin,"projection verification accepted a same-length change");
            File.WriteAllBytes(report,[..original,0]);
            Reject(Vin,"projection verification accepted trailing bytes");
        }
        finally{directory.Delete(recursive:true);}
    }

    private static void VerifyRawExport(byte[] capture)
    {
        var directory=Directory.CreateTempSubdirectory("camarodiag-raw-csv-");
        try
        {
            string source=Path.Combine(directory.FullName,"source.cl"),csv=Path.Combine(directory.FullName,"samples.csv"),
                proof=Path.Combine(directory.FullName,"proof.json");
            File.WriteAllBytes(source,capture);
            var report=J1979LiveNativeCli.ExportCsv(source,Vin,csv);
            Check(report.Summary?.Completed==true,"raw CSV source complete");
            string tail=",7E0,7E8,"+Vin+",true\r\n";
            string expected="cycle,pid_hex,elapsed_ms,status,response_hex,request_can_id,response_can_id,vin,source_completed\r\n"+
                "1,05,15,RAW,410550"+tail+"1,0C,20,RAW,410C1234"+tail+
                "2,05,115,RAW,410551"+tail+"2,0C,120,RAW,410C1235"+tail;
            Check(File.ReadAllBytes(csv).SequenceEqual(Encoding.ASCII.GetBytes(expected)),"portable exact raw CSV");
            var verified=J1979LiveNativeCli.VerifyRawCsv(source,Vin,csv,proof);
            Check(verified.Consistent&&verified.ExecutionCompleted&&verified.Samples==4,"raw CSV replay verification");
            Check(verified.CaptureSha256==Convert.ToHexString(SHA256.HashData(capture)).ToLowerInvariant(),"capture digest");
            using(var parsed=System.Text.Json.JsonDocument.Parse(File.ReadAllBytes(proof)))
            {
                Check(!parsed.RootElement.GetProperty("physical_vehicle_verified").GetBoolean(),"offline proof scope");
                Check(parsed.RootElement.GetProperty("csv_sha256").GetString()==verified.CsvSha256,"CSV proof digest");
            }
            bool collision=false;
            try{_ = J1979LiveNativeCli.VerifyRawCsv(source,Vin,csv,proof);}catch(IOException){collision=true;}
            Check(collision,"existing proof protected");
            File.Delete(proof);
            File.WriteAllBytes(csv,Encoding.ASCII.GetBytes(expected.Replace("\r\n","\n",StringComparison.Ordinal)));
            verified=J1979LiveNativeCli.VerifyRawCsv(source,Vin,csv,proof);
            Check(!verified.Consistent&&!verified.ExecutionCompleted,"line endings are part of exact raw CSV contract");
            File.Delete(proof);
            bool wrong=false;
            try{_ = J1979LiveNativeCli.VerifyRawCsv(source,"1FA6P8TH0L5100000",csv,proof);}
            catch(InvalidDataException){wrong=true;}
            Check(wrong&&!File.Exists(proof),"independent VIN mismatch");
        }
        finally{directory.Delete(recursive:true);}
    }

    internal static void Run()
    {
        var profile=new J1979LiveNative.Profile(0x7e0,0x7e8,false,Vin,[5,12],2,100,1000);
        byte[] key=Enumerable.Range(0,32).Select(i=>(byte)i).ToArray();
        byte[] nonce=Enumerable.Repeat((byte)'H',32).ToArray();
        byte[] device=Enumerable.Repeat((byte)'D',32).ToArray();
        byte[] hello=J1979LiveNative.Hello(profile,nonce);
        Check(hello.Length==107&&J1979LiveNative.Profile.DecodeAuth(profile.EncodeAuth()).Encode().SequenceEqual(profile.Encode()),"scope round trip");
        byte[] transcript=[(byte)'L',..hello[4..],..device];
        byte[] challenge=[(byte)'C',(byte)'U',3,2,..device,..HMACSHA256.HashData(key,transcript)];
        transcript[0]=(byte)'l';
        Check(J1979LiveNative.Proof(hello,challenge,key).SequenceEqual(
            new byte[]{(byte)'C',(byte)'U',3,3}.Concat(HMACSHA256.HashData(key,transcript))),"CU/3 proof");
        byte[] capture=Capture(Bodies(profile));
        Prefix(profile,capture);
        VerifyScalarExport(capture);
        VerifyRawExport(capture);
        var replay=J1979LiveNative.Decode(new MemoryStream(capture),profile);
        Check(replay.CaptureIntegrityVerified&&replay.Summary?.Completed==true&&replay.Summary.Raw==4,"complete recording");
        Check(replay.Result?.Samples.Length==4&&replay.Result.Observations.Length==7,"all samples and admission retained");
        Check(!replay.DeviceCredentialAuthenticated&&!replay.PhysicalVehicleVerified&&!replay.PermitsProgramming,"offline provenance");
        var projection=J1979LiveScalarProjection.Project(replay,Vin);
        Check(projection.IdentityRechecked&&projection.NumericProjectionComplete&&projection.Samples.Count==4,"scalar projection");
        Check(projection.Channels[0].Mean==40.5&&projection.Channels[0].Count==2,"temperature statistics");
        Check(projection.Channels[1].Mean==1165.125&&projection.Channels[1].Missing==0,"RPM statistics");
        Check(!projection.PhysicalVehicleVerified&&!projection.PermitsProgramming,"projection scope");
        Check(Encoding.UTF8.GetString(J1979LiveScalarProjection.Csv(projection,new string('a',64))).Contains("DOCUMENTED_SCALAR"),"numeric CSV");
        bool wrongVin=false;
        try{_ = J1979LiveScalarProjection.Project(replay,"1FA6P8TH0L5100000");}
        catch(InvalidDataException){wrongVin=true;}
        Check(wrongVin,"projection VIN required");
        var noFinal=replay with{Summary=replay.Summary! with{FinalIdentityVerified=false},
            Result=replay.Result! with{FinalIdentityVerified=false}};
        var partial=J1979LiveScalarProjection.Project(noFinal,Vin);
        Check(!partial.IdentityRechecked&&!partial.NumericProjectionComplete&&partial.Samples.All(s=>s.Number is null),
            "unverified identity cannot produce numbers");
        foreach(var (index,offset,value) in new (int,int,byte)[]{(3,25,6),(4,6,5),(5,8,20),(8,12,5),(1,3,1),(2,28,0),(7,27,0)})
        {
            var bodies=Bodies(profile);bodies[index][offset]=value;
            Check(!J1979LiveNative.Decode(new MemoryStream(Capture(bodies)),profile).CaptureIntegrityVerified,"semantic tamper despite CRC");
        }
        foreach(byte[] bad in new[]{capture[..^1],capture.Concat(new byte[]{0}).ToArray(),capture[..8]})
            Check(!J1979LiveNative.Decode(new MemoryStream(bad),profile).CaptureIntegrityVerified,"truncated/trailing stream");
        Check(!J1979LiveNative.Decode(new MemoryStream(capture),profile with{Pids=[12,5]}).CaptureIntegrityVerified,"exact ordered PID scope");
        var sim=new Sim(challenge.Concat(capture).ToArray());
        using var raw=new MemoryStream();
        var live=new J1979LiveUsbCapture(sim).Run(profile,key,raw,()=>true,nonce);
        Check(live.CaptureIntegrityVerified&&live.DeviceCredentialAuthenticated&&live.ClientProofSent&&
            sim.Writes==2&&sim.Closed&&raw.ToArray().SequenceEqual(capture),"live capture");
        challenge[^1]^=1;
        var denied=new Sim(challenge);
        using var rejected=new MemoryStream();
        var failure=new J1979LiveUsbCapture(denied).Run(profile,key,rejected,()=>true,nonce);
        Check(!failure.CaptureIntegrityVerified&&!failure.DeviceCredentialAuthenticated&&denied.Writes==1&&denied.Closed,"bad credential");
        var revoked=new Sim(challenge);
        using var unused=new MemoryStream();
        var cancel=new J1979LiveUsbCapture(revoked).Run(profile,key,unused,()=>false,nonce);
        Check(cancel.Cancelled&&!cancel.CaptureIntegrityVerified&&revoked.Writes==0&&revoked.Closed,"pre-I/O revocation");
    }
}
