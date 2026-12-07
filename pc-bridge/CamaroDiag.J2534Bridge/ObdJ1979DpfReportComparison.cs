using System.Globalization;
using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Offline replay of complete desktop CAN scan exports. No device,
/// network, or actuation dependency. An archive is not authenticated evidence.</summary>
internal static class ObdJ1979DpfReportComparison
{
    internal const int MaximumBytes=32*1024*1024;
    internal const string Command="--compare-j1979-dpf-reports";

    // Match the Linux argument layout, while accepting the Windows desktop
    // archive schema. An invocation mixed with hardware flags is rejected.
    internal static int Run(string[] args)
    {
        try{
            Require(args.Length==7&&args[0]==Command&&args.Skip(1).All(s=>!string.IsNullOrWhiteSpace(s)&&!s.StartsWith("--")),
                "Usage: --compare-j1979-dpf-reports TX RX VIN FIRST.json SECOND.json COMPARISON.json");
            int ParseId(string text){
                if(text.Length is <1 or >8||!int.TryParse(text,NumberStyles.AllowHexSpecifier,
                    CultureInfo.InvariantCulture,out int id)||id<0||id>0x1FFFFFFF)
                    throw new InvalidDataException("Explicit hexadecimal CAN identifier required.");
                return id;
            }
            int tx=ParseId(args[1]),rx=ParseId(args[2]);
            var comparison=Compare(ReadFile(args[4]),ReadFile(args[5]),args[3]);
            Require(comparison.Tx==tx&&comparison.Rx==rx,"Independent CAN pair mismatch.");
            WriteComparison(args[6],args[4],args[5],comparison);
            return 0;
        }catch(Exception error){
            Console.Error.WriteLine("DPF comparison failed: "+error.GetType().Name);
            return 2;
        }
    }

    internal static void WriteComparison(string output,string first,string second,Comparison comparison)
    {
        Require(Convert.ToHexString(SHA256.HashData(ReadFile(first)))==comparison.FirstSha256&&
            Convert.ToHexString(SHA256.HashData(ReadFile(second)))==comparison.SecondSha256,
            "Archived report changed.");
        var json=JsonSerializer.SerializeToUtf8Bytes(new{schema="camarodiag-j1979-dpf-comparison-v1",comparison},
            new JsonSerializerOptions{WriteIndented=true,PropertyNamingPolicy=JsonNamingPolicy.CamelCase});
        var target=Path.GetFullPath(output);
        var directory=Path.GetDirectoryName(target)??throw new InvalidDataException("Output directory required.");
        var temporary=Path.Combine(directory,".camarodiag-dpf-"+Guid.NewGuid().ToString("N")+".tmp");
        bool created=false;
        try{
            using(var stream=new FileStream(temporary,FileMode.CreateNew,FileAccess.Write,FileShare.None)){
                created=true;stream.Write(json);stream.Flush(true);
            }
            Require(Convert.ToHexString(SHA256.HashData(ReadFile(first)))==comparison.FirstSha256&&
                Convert.ToHexString(SHA256.HashData(ReadFile(second)))==comparison.SecondSha256,
                "Archived report changed before publication.");
            File.Move(temporary,target,overwrite:false);
            created=false;
        }finally{
            if(created)File.Delete(temporary);
        }
    }
    internal sealed record Snapshot(string Sha256,int Protocol,int Tx,int Rx,
        ObdJ1979FunctionalScan.Result Scan);
    internal sealed record Comparison(string StateChange,string FirstSha256,string SecondSha256,
        string Vin,int Protocol,int Tx,int Rx,
        ObdJ1979Mode08Definition.DpfAssessment First,ObdJ1979Mode08Definition.DpfAssessment Second)
    {
        public string VerificationScope => "ORDERED_HISTORICAL_OBSERVATIONS_ONLY";
        public bool ChronologyVerified => false;
        public bool PhysicalVehicleVerified => false;
        public bool ActivationAuthorized => false;
        public bool RegenerationCompletionVerified => false;
        public bool CommandCausalityVerified => false;
    }

    private static void Require(bool condition,string message)
    {
        if(!condition)throw new InvalidDataException(message);
    }

    private static void RejectDuplicateProperties(JsonElement element)
    {
        if(element.ValueKind==JsonValueKind.Object){
            var names=new HashSet<string>(StringComparer.Ordinal);
            foreach(var item in element.EnumerateObject()){
                Require(names.Add(item.Name),"Duplicate JSON property.");
                RejectDuplicateProperties(item.Value);
            }
        }else if(element.ValueKind==JsonValueKind.Array)
            foreach(var item in element.EnumerateArray())RejectDuplicateProperties(item);
    }

    internal static byte[] ReadFile(string path)
    {
        using var stream=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read);
        Require(stream.Length>0&&stream.Length<=MaximumBytes,"Report exceeds size limit.");
        var bytes=new byte[(int)stream.Length];
        stream.ReadExactly(bytes);
        Require(stream.ReadByte()==-1,"Report changed while reading.");
        return bytes;
    }

    internal static Snapshot Replay(byte[] bytes,string expectedVin)
    {
        Require(bytes.Length>0&&bytes.Length<=MaximumBytes,"Report exceeds size limit.");
        Require(System.Text.RegularExpressions.Regex.IsMatch(expectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z"),"Independent VIN required.");
        using var json=JsonDocument.Parse(bytes,new JsonDocumentOptions{MaxDepth=48});
        var root=json.RootElement;
        RejectDuplicateProperties(root);
        Require(root.GetProperty("schema").GetString()=="camarodiag-functional-j1979-can-v1"&&
            root.GetProperty("protocol").GetString()=="SAE-J1979","Unsupported desktop CAN report.");
        int Id(string name){
            var value=root.GetProperty(name).GetString();
            if(value is null||value.Length is <1 or >8||
                !int.TryParse(value,NumberStyles.AllowHexSpecifier,CultureInfo.InvariantCulture,out int id)||
                id<0||id>0x1FFFFFFF)throw new InvalidDataException("Invalid CAN identifier.");
            return id;
        }
        int profile=root.GetProperty("protocolNumber").GetInt32(),tx=Id("requestCanId"),rx=Id("responseCanId");
        Require(StandardObdPhysicalPolicy.SupportsChannel(tx,rx,profile),"Unsupported physical CAN scope.");
        var result=root.GetProperty("result");
        Require(result.GetProperty("completed").GetBoolean()&&
            !result.GetProperty("cancelled").GetBoolean()&&
            result.GetProperty("stopReason").ValueKind==JsonValueKind.Null&&
            result.GetProperty("nativeFinalIdentityRequired").GetBoolean()&&
            result.GetProperty("finalVinChecked").GetBoolean()&&
            result.GetProperty("declaredVin").GetString()==expectedVin&&
            result.GetProperty("observedVin").GetString()==expectedVin&&
            result.GetProperty("finalVin").GetString()==expectedVin,
            "Complete reference-VIN campaign required.");
        var steps=result.GetProperty("steps");
        Require(steps.GetArrayLength() is >=2 and <=2048,"Invalid step count.");
        var rows=steps.EnumerateArray().Select(row=>{
            var request=row.GetProperty("requestHex").GetString()??"";
            var response=row.GetProperty("responseHex").GetString();
            var status=row.GetProperty("status").GetString()??"";
            var detail=row.GetProperty("detail").GetString();
            Require(request.Length is >=2 and <=6&&request.Length%2==0&&
                (response is null||(response.Length<=8190&&response.Length%2==0))&&
                status is "PASSED" or "RAW" or "FAILED" or "NOT_TESTED",
                "Invalid archived exchange.");
            byte[] q=Convert.FromHexString(request);
            Require(Convert.ToHexString(q)==request&&StandardObdPhysicalPolicy.AllowsRead(q),
                "Non-read or noncanonical archived request.");
            byte[]? p=response is null?null:Convert.FromHexString(response);
            Require(p is null||Convert.ToHexString(p)==response,"Noncanonical archived response.");
            if(p is null)Require(status=="NOT_TESTED"&&detail=="TIMEOUT","Unsupported missing response.");
            return (Request:request,Response:response,Status:status,Detail:detail,Payload:p);
        }).ToArray();
        int index=0;
        var replay=ObdJ1979FunctionalScan.Run((request,_)=>{
            // A mismatch is not converted into a synthetic ECU failure.
            if(index>=rows.Length||rows[index].Request!=Convert.ToHexString(request))
                throw new FormatException("Archived request sequence does not match the scan recipe.");
            var row=rows[index++];
            if(row.Payload is null)throw new TimeoutException();
            return row.Payload;
        },()=>{},TimeSpan.FromMinutes(10),expectedVin:expectedVin,requireFinalIdentity:true);
        Require(index==rows.Length&&replay.Steps.Count==rows.Length&&replay.IdentityRechecked&&
            replay.StopReason is null,"Incomplete or contradictory offline replay.");
        for(int i=0;i<rows.Length;i++){
            var actual=replay.Steps[i];var recorded=rows[i];
            Require(actual.RequestHex==recorded.Request&&actual.ResponseHex==recorded.Response&&
                actual.Status==recorded.Status&&
                (actual.Status is "PASSED" or "RAW"||actual.Detail==recorded.Detail),
                "Archived status or exchange differs from replay.");
        }
        Require(replay.Inventory.Where(x=>x.Mode is 1 or 8).All(x=>x.State=="COMPLETE"),
            "Complete PID and control inventory required.");
        return new(Convert.ToHexString(SHA256.HashData(bytes)),profile,tx,rx,replay);
    }

    internal static Comparison Compare(byte[] first,byte[] second,string expectedVin)
    {
        var a=Replay(first,expectedVin);var b=Replay(second,expectedVin);
        Require(a.Sha256!=b.Sha256,"Two distinct files required.");
        Require(a.Protocol==b.Protocol&&a.Tx==b.Tx&&a.Rx==b.Rx,"CAN scopes differ.");
        // Do not mistake a re-export of identical raw exchanges for a new observation.
        Require(!a.Scan.Steps.Select(s=>(s.RequestHex,s.ResponseHex,s.Status))
            .SequenceEqual(b.Scan.Steps.Select(s=>(s.RequestHex,s.ResponseHex,s.Status))),
            "Two distinct sets of archived exchanges required.");
        return new(ObdJ1979FunctionalScan.CompareDpfCampaigns(a.Scan,b.Scan),
            a.Sha256,b.Sha256,expectedVin,a.Protocol,a.Tx,a.Rx,a.Scan.DpfAssessment,b.Scan.DpfAssessment);
    }
}
