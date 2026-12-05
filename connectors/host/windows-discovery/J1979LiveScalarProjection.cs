using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;

namespace CamaroDiagConnectors.Windows;

/// <summary>
/// A separate, context-free engineering projection of a verified CL/1 raw
/// capture. Never assumes an ECU-specific scale or upper-bank attribution.
/// </summary>
internal static class J1979LiveScalarProjection
{
    internal sealed record Sample(int Cycle,int Pid,long ElapsedMs,string SourceStatus,
        string? ResponseHex,string Interpretation,string? Name,string? Unit,double? Number);
    internal sealed record Channel(int Pid,string? Name,string? Unit,int Requested,int Attempted,
        int Count,int Missing,double? Minimum,double? Maximum,double? Mean,double? LastVerifiedValue,
        long? LastVerifiedElapsedMs,IReadOnlyDictionary<string,int> Outcomes);
    internal sealed record Projection(string Schema,string Vin,uint Tx,uint Rx,bool IdentityRechecked,
        bool SourceCompleted,bool NumericProjectionComplete,IReadOnlyList<Sample> Samples,
        IReadOnlyList<Channel> Channels)
    {
        public bool PhysicalVehicleVerified=>false;
        public bool Authenticated=>false;
        public bool PermitsProgramming=>false;
    }
    private static bool Contextual(int pid)=>pid is 0x0B or 0x10 or 0x44 or 0x4F or 0x50 or
        >=6 and <=9 or >=0x24 and <=0x2B or >=0x34 and <=0x3B or >=0x55 and <=0x58;
    private sealed class Accumulator(int pid,int requested)
    {
        private int attempted,count;
        private string? name,unit;
        private double? min,max,mean,last;
        private long? elapsed;
        private readonly Dictionary<string,int> outcomes=new(StringComparer.Ordinal);
        internal void Add(Sample s)
        {
            attempted++;
            outcomes[s.Interpretation]=outcomes.GetValueOrDefault(s.Interpretation)+1;
            if(s.Number is not double number)return;
            J1979LiveNative.Require(double.IsFinite(number)&&s.Name is not null&&s.Unit is not null&&
                (name is null||name==s.Name&&unit==s.Unit),"Inconsistent engineering channel");
            name=s.Name;unit=s.Unit;count++;
            min=min is double lo?Math.Min(lo,number):number;
            max=max is double hi?Math.Max(hi,number):number;
            mean=mean is double average?average+(number-average)/count:number;
            last=number;elapsed=s.ElapsedMs;
        }
        internal Channel Result()
        {
            J1979LiveNative.Require(count<=attempted&&attempted<=requested,"Invalid sample accounting");
            return new(pid,name,unit,requested,attempted,count,requested-count,min,max,mean,last,elapsed,
                new Dictionary<string,int>(outcomes));
        }
    }
    internal static Projection Project(J1979LiveNative.Report replay,string expectedVin)
    {
        if(!replay.CaptureIntegrityVerified||replay.Cancelled||replay.Profile is not {} profile||
            replay.Summary is not {} summary||replay.Result is not {} result||
            !J1979LiveNative.ValidVin(expectedVin)||profile.ExpectedVin!=expectedVin||
            result.DeclaredVin!=expectedVin||!result.RawOnly||!result.Verified)
            throw new InvalidDataException("Verified CL/1 scope and independent VIN required");
        bool identity=summary.InitialIdentityVerified&&summary.FinalIdentityVerified;
        J1979LiveNative.Require(result.FinalIdentityVerified==summary.FinalIdentityVerified&&
            result.Samples.Length<=J1979LiveNative.MaximumSamples&&profile.SelectedPids.Length is >=1 and <=32&&
            profile.RequestedCycles is >=1 and <=1000,"Invalid CL/1 replay dimensions");
        int[] selected=profile.SelectedPids;
        var stats=selected.ToDictionary(pid=>pid,pid=>new Accumulator(pid,profile.RequestedCycles));
        var samples=new List<Sample>(result.Samples.Length);
        long previous=-1;
        for(int i=0;i<result.Samples.Length;i++)
        {
            var row=result.Samples[i];
            int pid=row.Pid;
            J1979LiveNative.Require(row.Cycle==i/selected.Length+1&&row.Cycle<=profile.RequestedCycles&&
                pid==selected[i%selected.Length]&&row.ElapsedMs>=previous&&row.ElapsedMs<=604000,
                "CL/1 sample order or elapsed time differs");
            previous=row.ElapsedMs;
            string status=row.Status;
            string? response=row.ResponseHex;
            J1979LiveNative.Require(status is "RAW" or "NEGATIVE" or "TIMEOUT","Invalid CL/1 sample status");
            J1979LiveNative.Require((response is null)==(status=="TIMEOUT")&&
                (response is null||response.Length is >=6 and <=8190&&response.Length%2==0&&
                    Regex.IsMatch(response,@"\A[0-9A-F]+\z")),"Invalid CL/1 sample bytes");
            if(status=="RAW")J1979LiveNative.Require(response?.StartsWith($"41{pid:X2}",StringComparison.Ordinal)==true,
                "CL/1 sample response differs");
            if(status=="NEGATIVE")J1979LiveNative.Require(response is {Length:6}&&
                response.StartsWith("7F01",StringComparison.Ordinal)&&response[4..] is not ("00" or "78"),
                "Invalid CL/1 negative response");
            var decoded=identity&&status=="RAW"&&!Contextual(pid)?
                J1979CampaignSemantics.DecodeObservation([1,(byte)pid],Convert.FromHexString(response!))?.Measurement:null;
            string interpretation=status!="RAW"?status:!identity?"IDENTITY_UNVERIFIED":
                Contextual(pid)?"CONTEXT_REQUIRED":decoded is null?"RAW_UNINTERPRETED":"DOCUMENTED_SCALAR";
            var sample=new Sample(row.Cycle,pid,row.ElapsedMs,status,response,interpretation,
                decoded?.Name,decoded?.Unit,decoded?.Number);
            stats[pid].Add(sample);samples.Add(sample);
        }
        var channels=selected.Select(pid=>stats[pid].Result()).ToArray();
        bool complete=summary.Completed;
        return new("camarodiag-j1979-cl1-scalar-projection-v1",expectedVin,
            Convert.ToUInt32(profile.RequestCanId,16),Convert.ToUInt32(profile.ResponseCanId,16),identity,complete,
            complete&&identity&&channels.All(c=>c.Count==c.Requested),samples.AsReadOnly(),channels);
    }
    internal static byte[] Csv(Projection p,string captureSha256)
    {
        J1979LiveNative.Require(Regex.IsMatch(captureSha256,@"\A[0-9a-f]{64}\z"),"Invalid capture digest");
        var output=new StringBuilder("cycle,pid_hex,elapsed_ms,source_status,interpretation,name,number,unit,response_hex,vin,tx_can_id,rx_can_id,capture_sha256\r\n");
        static string Quote(string? s)=>s is null?"":"\""+s.Replace("\"","\"\"")+"\"";
        foreach(var s in p.Samples)
        {
            output.Append(s.Cycle.ToString(CultureInfo.InvariantCulture)).Append(',')
                .Append(s.Pid.ToString("X2",CultureInfo.InvariantCulture)).Append(',')
                .Append(s.ElapsedMs.ToString(CultureInfo.InvariantCulture)).Append(',').Append(s.SourceStatus).Append(',')
                .Append(s.Interpretation).Append(',').Append(Quote(s.Name)).Append(',')
                .Append(s.Number?.ToString("R",CultureInfo.InvariantCulture)).Append(',')
                .Append(Quote(s.Unit)).Append(',').Append(s.ResponseHex).Append(',').Append(p.Vin).Append(',')
                .Append(p.Tx.ToString("X",CultureInfo.InvariantCulture)).Append(',')
                .Append(p.Rx.ToString("X",CultureInfo.InvariantCulture)).Append(',').Append(captureSha256).Append("\r\n");
            J1979LiveNative.Require(output.Length<=40*1024*1024,"Projection CSV exceeds byte limit");
        }
        return Encoding.UTF8.GetBytes(output.ToString());
    }
}


/// <summary>Compare original CL/1 files on the same explicitly selected CAN pair.
/// All engineering values are recomputed by the scalar replay, never imported.</summary>
internal static class J1979ScalarComparison
{
    internal const long MaximumTotalBytes=64L*1024*1024;
    private sealed record Recording(string Hash,bool IdentityRechecked,bool SourceCompleted,
        bool NumericProjectionComplete,IReadOnlyList<J1979LiveScalarProjection.Channel> Channels);
    internal sealed record Result(bool AllNumericComplete,bool AllIdentitiesRechecked,Dictionary<string,object?> Document)
    {
        internal byte[] Encode()=>System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(Document);
    }
    private static Dictionary<string,object?> Channel(J1979LiveScalarProjection.Channel c)=>new()
    {
        ["requested"]=c.Requested,["attempted"]=c.Attempted,["count"]=c.Count,["missing"]=c.Missing,
        ["minimum"]=c.Minimum,["maximum"]=c.Maximum,["mean"]=c.Mean,
        ["last_verified_value"]=c.LastVerifiedValue,["last_verified_elapsed_ms"]=c.LastVerifiedElapsedMs,
        ["outcomes"]=c.Outcomes.OrderBy(kv=>kv.Key,StringComparer.Ordinal).ToDictionary(kv=>kv.Key,kv=>kv.Value)
    };
    private static Result Compare(IReadOnlyList<Recording> recordings,string vin,uint tx,uint rx,bool extended,Action current)
    {
        var indexed=recordings.Select(r=>r.Channels.ToDictionary(c=>c.Pid)).ToArray();
        var union=indexed.SelectMany(i=>i.Keys).Distinct().OrderBy(i=>i).ToArray();
        var shared=union.Where(pid=>indexed.All(i=>i.ContainsKey(pid))).ToArray();
        bool identity=recordings.All(r=>r.IdentityRechecked),
            sourceComplete=recordings.All(r=>r.SourceCompleted),
            numericComplete=recordings.All(r=>r.NumericProjectionComplete);
        var comparison=new List<Dictionary<string,object?>>();
        foreach(int pid in union)
        {
            current();
            var selected=indexed.Select(i=>i.GetValueOrDefault(pid)).ToArray();
            var usable=selected.OfType<J1979LiveScalarProjection.Channel>().Where(c=>c.Count>0).ToArray();
            var definitions=usable.Select(c=>(c.Name,c.Unit)).Distinct().ToArray();
            bool comparable=identity&&usable.Length==recordings.Count&&definitions.Length==1;
            double? range=comparable?usable.Max(c=>c.Mean!.Value)-usable.Min(c=>c.Mean!.Value):null;
            J1979LiveNative.Require(range is null||double.IsFinite(range.Value),"Nonfinite comparison range");
            comparison.Add(new(){
                ["pid"]=pid,["name"]=definitions.Length==1?definitions[0].Name:null,
                ["unit"]=definitions.Length==1?definitions[0].Unit:null,
                ["recordings"]=selected.Select(c=>c is null?null:Channel(c)).ToArray(),
                ["recordings_with_numeric_values"]=usable.Length,["comparable"]=comparable,["mean_range"]=range
            });
        }
        current();
        return new(numericComplete,identity,new(){
            ["schema"]="camarodiag-j1979-cl1-scalar-comparison-v1",["vin"]=vin,["tx"]=tx,["rx"]=rx,["extended"]=extended,
            ["recordings"]=recordings.Select(r=>new Dictionary<string,object?>{
                ["capture_sha256"]=r.Hash,["original_capture_replayed"]=true,
                ["identity_rechecked"]=r.IdentityRechecked,["source_completed"]=r.SourceCompleted,
                ["numeric_projection_complete"]=r.NumericProjectionComplete,
                ["selected_pids"]=r.Channels.Select(c=>c.Pid).ToArray()
            }).ToArray(),
            ["shared_pids"]=shared,["channel_comparison"]=comparison,["all_identities_rechecked"]=identity,
            ["all_recordings_complete"]=sourceComplete,["all_numeric_complete"]=numericComplete,
            ["scope_independently_supplied"]=true,["time_aligned"]=false,["diagnostic_verdict"]=null,
            ["physical_vehicle_verified"]=false,["authenticated"]=false,["permits_programming"]=false
        });
    }
    private static string Hash(Stream source)=>Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(source)).ToLowerInvariant();
    private static FileStream Open(string path,long maximum)
    {
        if((File.GetAttributes(path)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
            throw new InvalidDataException("Regular original file required");
        var stream=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(stream.Length>0&&stream.Length<=maximum)return stream;
        stream.Dispose();throw new InvalidDataException("Original file size limit");
    }
    internal static Result Export(string[] sources,string vin,uint tx,uint rx,bool extended,string destination,
        Func<bool>? current=null,string? candidatePath=null)
    {
        J1979LiveNative.Require(sources.Length is >=2 and <=16&&J1979LiveNative.ValidVin(vin)&&
            J1979UsbAuth.PhysicalPair(tx,rx,extended),"Explicit comparison scope required");
        var paths=sources.Select(Path.GetFullPath).ToArray();
        var all=paths.Append(Path.GetFullPath(destination)).Concat(candidatePath is null?
            Array.Empty<string>():new[]{Path.GetFullPath(candidatePath)}).ToArray();
        J1979LiveNative.Require(all.Distinct(StringComparer.OrdinalIgnoreCase).Count()==all.Length,"Distinct paths required");
        void Check(){if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");}
        var streams=new List<FileStream>();
        try
        {
            var recordings=new List<Recording>();
            var hashes=new HashSet<string>(StringComparer.Ordinal);
            long total=0;
            foreach(string path in paths)
            {
                Check();
                var stream=Open(path,Math.Min(J1979LiveNative.MaximumCapture,MaximumTotalBytes-total));streams.Add(stream);
                total+=stream.Length;
                string digest=Hash(stream);stream.Position=0;
                J1979LiveNative.Require(hashes.Add(digest),"Duplicate original CL/1 capture");
                var replay=J1979LiveNative.Decode(stream,null);
                var profile=replay.Profile??throw new InvalidDataException("Missing original CL/1 scope");
                J1979LiveNative.Require(Convert.ToUInt32(profile.RequestCanId,16)==tx&&
                    Convert.ToUInt32(profile.ResponseCanId,16)==rx&&profile.Extended==extended,"Physical CAN pair differs");
                var projected=J1979LiveScalarProjection.Project(replay,vin);
                recordings.Add(new(digest,projected.IdentityRechecked,projected.SourceCompleted,
                    projected.NumericProjectionComplete,projected.Channels));
                stream.Position=0;
                J1979LiveNative.Require(Hash(stream)==digest,"CL/1 changed during replay");
            }
            var result=Compare(recordings,vin,tx,rx,extended,Check);
            byte[] output=result.Encode();
            using var candidate=candidatePath is null?null:Open(candidatePath,32*1024*1024);
            string? candidateHash=null;
            if(candidate is not null)
            {
                byte[] bytes=new byte[checked((int)candidate.Length)];candidate.ReadExactly(bytes);
                J1979LiveNative.Require(candidate.ReadByte()==-1,"Candidate changed");
                candidate.Position=0;candidateHash=Hash(candidate);
                J1979LiveNative.Require(!hashes.Contains(candidateHash)&&candidateHash==
                    Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(bytes)).ToLowerInvariant(),"Candidate changed or aliases original");
                J1979PortableScalarVerification.Verify(output,bytes);
                output=System.Text.Json.JsonSerializer.SerializeToUtf8Bytes(new{
                    schema="camarodiag-j1979-cl1-scalar-comparison-verification-v1",consistent=true,
                    capture_sha256=recordings.Select(r=>r.Hash).ToArray(),comparison_sha256=candidateHash,
                    all_numeric_complete=result.AllNumericComplete,all_identities_rechecked=result.AllIdentitiesRechecked,
                    physical_vehicle_verified=false,authenticated=false,permits_programming=false});
            }
            for(int i=0;i<streams.Count;i++)
            {
                Check();streams[i].Position=0;
                J1979LiveNative.Require(Hash(streams[i])==recordings[i].Hash,"Original CL/1 changed before publication");
            }
            if(candidate is not null){candidate.Position=0;J1979LiveNative.Require(Hash(candidate)==candidateHash,"Candidate changed before publication");}
            Check();
            using var saved=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
            saved.Write(output);saved.Flush(true);
            return result;
        }
        finally{foreach(var stream in streams)stream.Dispose();}
    }
    internal static int Run(string[] args,bool verify)
    {
        var sources=new List<string>();var options=new Dictionary<string,string>(StringComparer.Ordinal);
        bool extended=false;
        for(int i=1;i<args.Length;i++)
        {
            string flag=args[i];
            if(flag=="--extended"){if(extended)throw new ArgumentException("Duplicate extended flag");extended=true;continue;}
            if(i+1>=args.Length||args[i+1].StartsWith("--",StringComparison.Ordinal))
                throw new ArgumentException("Missing comparison option value");
            string value=args[++i];
            if(flag=="--capture"&&sources.Count<16){sources.Add(value);continue;}
            if(flag is not ("--vin" or "--tx" or "--rx" or "--output" or "--comparison")||
                flag=="--comparison"&&!verify||!options.TryAdd(flag,value))
                throw new ArgumentException("Unexpected or duplicate comparison option");
        }
        string Required(string name)=>options.TryGetValue(name,out string? value)&&!string.IsNullOrWhiteSpace(value)?
            value:throw new ArgumentException("Missing "+name);
        uint Id(string name)
        {
            string text=Required(name);
            if(text.Length is <1 or >8||!uint.TryParse(text,NumberStyles.AllowHexSpecifier,CultureInfo.InvariantCulture,out uint value))
                throw new ArgumentException("Explicit hexadecimal CAN ID required");
            return value;
        }
        using var cancel=new CancellationTokenSource();
        ConsoleCancelEventHandler handler=(_,e)=>{e.Cancel=true;cancel.Cancel();};
        Console.CancelKeyPress+=handler;
        try
        {
            var result=Export(sources.ToArray(),Required("--vin"),Id("--tx"),Id("--rx"),extended,
                Required("--output"),()=>!cancel.IsCancellationRequested,verify?Required("--comparison"):null);
            Console.WriteLine(System.Text.Json.JsonSerializer.Serialize(new{result.AllIdentitiesRechecked,result.AllNumericComplete}));
            return result.AllNumericComplete?0:7;
        }
        finally{Console.CancelKeyPress-=handler;}
    }
}
