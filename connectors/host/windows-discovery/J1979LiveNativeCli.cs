using System.Globalization;
using System.IO.Ports;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Text.Json;

namespace CamaroDiagConnectors.Windows;

internal static class J1979LiveNativeCli
{
    internal const string CaptureCommand="--j1979-live-native",InspectCommand="--inspect-j1979-live-native",CsvCommand="--export-j1979-live-native-csv",PrefixCommand="--inspect-j1979-live-prefix";
    internal const string PortableCompleteCommand="--inspect-j1979-live-portable",VerifyPortableCompleteCommand="--verify-j1979-live-portable";
    internal const string PortablePrefixCommand="--inspect-j1979-live-portable-prefix",VerifyPortablePrefixCommand="--verify-j1979-live-portable-prefix";
    internal const string CompareScalarCommand="--compare-j1979-cl1-scalar",VerifyComparisonCommand="--verify-j1979-cl1-scalar-comparison";
    internal const string ScalarCommand="--project-j1979-live-native",ScalarCsvCommand="--export-j1979-live-native-values-csv";
    internal const string VerifyScalarCommand="--verify-j1979-live-native-projection",VerifyScalarCsvCommand="--verify-j1979-live-native-values-csv";
    internal const string RawCsvCommand="--export-j1979-live-native-raw-csv",VerifyRawCsvCommand="--verify-j1979-live-native-raw-csv";
    internal sealed record RawVerification(bool Consistent,bool ExecutionCompleted,int Samples,string CaptureSha256,string CsvSha256);
    private const int MaximumRawCsvBytes=40*1024*1024;
    internal sealed record Options(string Port,string KeyPath,string CapturePath,string OutputPath,J1979LiveNative.Profile Profile);

    internal static Options Parse(string[] args)
    {
        var values=new Dictionary<string,string>(StringComparer.Ordinal);
        var pids=new List<int>();bool extended=false,confirmed=false;
        for(int i=0;i<args.Length;i++)
        {
            string name=args[i];
            if(name=="--extended"){if(extended)throw new ArgumentException("Duplicate extended flag");extended=true;continue;}
            if(name=="--confirm-physical-channel")
            {if(confirmed)throw new ArgumentException("Duplicate confirmation");confirmed=true;continue;}
            if(name is not ("--port" or "--key-file" or "--capture" or "--output" or "--tx" or "--rx" or
                "--vin" or "--pid" or "--cycles" or "--interval-ms" or "--budget-ms")||
                i+1>=args.Length||args[i+1].StartsWith("--",StringComparison.Ordinal))
                throw new ArgumentException("Unknown or incomplete CU/3 option");
            string value=args[++i];
            if(name=="--pid")
            {
                if(value.Length!=2||!byte.TryParse(value,NumberStyles.AllowHexSpecifier,CultureInfo.InvariantCulture,out byte pid)||
                    pids.Count>=32)throw new ArgumentException("Expected selected hexadecimal byte");
                pids.Add(pid);
            }
            else if(!values.TryAdd(name,value))throw new ArgumentException("Duplicate CU/3 option");
        }
        string Required(string name)=>values.TryGetValue(name,out var value)&&!string.IsNullOrWhiteSpace(value)?
            value:throw new ArgumentException("Missing "+name);
        int Number(string name,string fallback)=>int.TryParse(values.GetValueOrDefault(name,fallback),
            NumberStyles.None,CultureInfo.InvariantCulture,out var n)?n:throw new ArgumentException("Invalid "+name);
        uint Id(string name)
        {
            string value=Required(name);
            if(value.StartsWith("0x",StringComparison.OrdinalIgnoreCase))value=value[2..];
            if(value.Length is <1 or >8||!uint.TryParse(value,NumberStyles.AllowHexSpecifier,
                CultureInfo.InvariantCulture,out var id))throw new ArgumentException("Invalid physical CAN ID");
            return id;
        }
        string port=Required("--port");
        if(!confirmed||!Regex.IsMatch(port,@"\ACOM[1-9][0-9]{0,3}\z",RegexOptions.IgnoreCase|RegexOptions.CultureInvariant))
            throw new ArgumentException("Explicit COM and confirmation required");
        var profile=new J1979LiveNative.Profile(Id("--tx"),Id("--rx"),extended,Required("--vin"),
            pids.ToArray(),Number("--cycles","30"),Number("--interval-ms","1000"),Number("--budget-ms","180000")).Validate();
        string key=Path.GetFullPath(Required("--key-file")),capture=Path.GetFullPath(Required("--capture")),
            output=Path.GetFullPath(Required("--output"));
        if(new[]{key,capture,output}.Distinct(StringComparer.OrdinalIgnoreCase).Count()!=3)
            throw new ArgumentException("Credential and evidence paths must differ");
        return new(port,key,capture,output,profile);
    }

    private static (J1979LiveNative.Report Report,string Digest) ReplayPersisted(FileStream input,J1979LiveNative.Profile? expected=null)
    {
        if(input.Length>J1979LiveNative.MaximumCapture)throw new InvalidDataException("CL/1 exceeds capture byte limit");
        string hash=Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant();
        input.Position=0;var report=J1979LiveNative.Decode(input,expected);
        input.Position=0;
        if(hash!=Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant())
            throw new InvalidDataException("CL/1 capture changed during replay");
        return (report,hash);
    }
    private static void Write(FileStream output,J1979LiveNative.Report report,string? digest=null,string? name=null,
        IReadOnlyDictionary<string,object?>? metadata=null)
    {
        using var writer=new StreamWriter(output,leaveOpen:true);
        writer.WriteLine(J1979LiveNative.EncodeReport(report,digest,name,metadata));
        writer.Flush();output.Flush(true);
    }
    private static J1979LiveNative.Report Failure(J1979LiveNative.Report report,Exception e,bool cancelled=false)=>
        report with{CaptureIntegrityVerified=false,Summary=null,Result=null,
            Cancelled=report.Cancelled||cancelled||e is OperationCanceledException,Error=e.Message};
    internal static J1979LiveNative.Report Capture(Options options,Func<bool> current)
    {
        var profile=options.Profile.Validate();
        var started=DateTime.UtcNow;
        byte[] key=new byte[32];
        try
        {
            if(!current())throw new OperationCanceledException("Owner revoked");
            using(var credential=new FileStream(options.KeyPath,FileMode.Open,FileAccess.Read,FileShare.Read))
            {
                if((File.GetAttributes(options.KeyPath)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
                    throw new InvalidDataException("Regular credential file required");
                credential.ReadExactly(key);
                if(credential.ReadByte()!=-1)throw new IOException("Invalid credential size");
            }
            if(!current())throw new OperationCanceledException("Owner revoked");
            using var output=new FileStream(options.OutputPath,FileMode.CreateNew,FileAccess.Write,FileShare.None);
            using var empty=new MemoryStream();
            var report=J1979LiveNative.Decode(empty,profile) with{Source="LIVE_USB_CU3"};
            bool created=false;
            try
            {
                using var raw=new FileStream(options.CapturePath,FileMode.CreateNew,FileAccess.Write,FileShare.None);
                created=true;
                if(!current())throw new OperationCanceledException("Owner revoked");
                using var serial=new SerialPort(options.Port,115200,Parity.None,8,StopBits.One){
                    Handshake=Handshake.None,DtrEnable=true,RtsEnable=false,ReadTimeout=100,WriteTimeout=1000};
                serial.Open();
                report=new J1979LiveUsbCapture(new J1979SerialPortLink(serial,current)).Run(profile,key,raw,current);
                raw.Flush(true);
            }
            catch(Exception e) when(e is InvalidDataException or IOException or TimeoutException or UnauthorizedAccessException or
                InvalidOperationException or OperationCanceledException or ArgumentException)
            {report=Failure(report,e,!current());}
            string? digest=null;
            if(created)
            {
                try
                {
                    using var saved=new FileStream(options.CapturePath,FileMode.Open,FileAccess.Read,FileShare.Read);
                    var persisted=ReplayPersisted(saved,profile);digest=persisted.Digest;
                    if(report.CaptureIntegrityVerified)
                    {
                        var adjusted=persisted.Report with{
                            Source=report.Source,DeviceCredentialAuthenticated=report.DeviceCredentialAuthenticated,
                            ClientProofSent=report.ClientProofSent,Cancelled=report.Cancelled,HostElapsedMs=report.HostElapsedMs};
                        if(!persisted.Report.CaptureIntegrityVerified||
                            J1979LiveNative.EncodeReport(adjusted)!=J1979LiveNative.EncodeReport(report))
                            throw new InvalidDataException("Persisted CL/1 differs from live replay");
                    }
                }
                catch(Exception e) when(e is IOException or InvalidDataException or UnauthorizedAccessException or OverflowException)
                {report=Failure(report,e);}
            }
            if(!current())report=Failure(report,new OperationCanceledException("Owner revoked"),true);
            var finished=DateTime.UtcNow;
            var version=typeof(J1979LiveNativeCli).Assembly.GetName().Version?.ToString()??"source";
            var metadata=new Dictionary<string,object?>{
                ["version"]=version,["declared_connector"]=options.Port,
                ["declared_ecu"]=$"CAN {profile.Tx:X}/{profile.Rx:X}",
                ["started_at_utc"]=started.ToString("O",CultureInfo.InvariantCulture),
                ["finished_at_utc"]=(finished<started?started:finished).ToString("O",CultureInfo.InvariantCulture),
                ["observed_vin"]=report.CaptureIntegrityVerified&&report.Summary?.InitialIdentityVerified==true?profile.Vin:null
            };
            Write(output,report,digest,created?Path.GetFileName(options.CapturePath):null,metadata);
            return report;
        }
        finally{CryptographicOperations.ZeroMemory(key);}
    }

    internal static J1979LiveNative.Report Inspect(string source,string vin,string destination,Func<bool>? current=null,bool portable=false)
    {
        if(portable&&(File.GetAttributes(source)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
            throw new InvalidDataException("Regular original CL/1 source required");
        if(!J1979LiveNative.ValidVin(vin)||Path.GetFullPath(source).Equals(Path.GetFullPath(destination),StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Independent VIN and distinct new output required");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        using var input=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        var (report,digest)=ReplayPersisted(input);
        if(report.Profile?.ExpectedVin!=vin)throw new InvalidDataException("CL/1 plan differs from independently supplied VIN");
        if(portable)
        {
            J1979LiveNative.Require(report.CaptureIntegrityVerified&&report.Summary is not null,"Valid terminal required");
            byte[] data=Encoding.UTF8.GetBytes(J1979LiveNative.EncodeReport(report,digest,indented:false));
            J1979LiveNative.Require(data.Length<=MaximumProjectionBytes,"Portable CL/1 report size limit");
            input.Position=0;
            J1979LiveNative.Require(digest==Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant(),"Original CL/1 changed");
            if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
            using var saved=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
            saved.Write(data);saved.Flush(true);return report;
        }
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        using var output=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        Write(output,report,digest,Path.GetFileName(source));return report;
    }

    internal static byte[] Csv(J1979LiveNative.Report report)
    {
        if(!report.CaptureIntegrityVerified||report.Profile is null||report.Summary is null||report.Result is null)
            throw new InvalidDataException("Verified CL/1 required");
        var p=report.Profile;var result=report.Result;
        var builder=new StringBuilder("cycle,pid_hex,elapsed_ms,status,response_hex,request_can_id,response_can_id,vin,source_completed\r\n");
        foreach(var row in result.Samples)
        {
            builder.Append(row.Cycle.ToString(CultureInfo.InvariantCulture)).Append(',')
                .Append(row.Pid.ToString("X2",CultureInfo.InvariantCulture)).Append(',')
                .Append(row.ElapsedMs.ToString(CultureInfo.InvariantCulture)).Append(',')
                .Append(row.Status).Append(',').Append(row.ResponseHex??"").Append(',')
                .Append(p.RequestCanId).Append(',').Append(p.ResponseCanId).Append(',')
                .Append(p.ExpectedVin).Append(',').Append(result.Completed?"true":"false").Append("\r\n");
            if(builder.Length>MaximumRawCsvBytes)throw new InvalidDataException("Native CSV size limit exceeded");
        }
        return Encoding.ASCII.GetBytes(builder.ToString());
    }
    internal static J1979LiveNative.Report ExportCsv(string source,string vin,string destination,Func<bool>? current=null)
    {
        if(!J1979LiveNative.ValidVin(vin)||Path.GetFullPath(source).Equals(Path.GetFullPath(destination),StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Independent VIN and distinct new output required");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        using var input=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        var (report,digest)=ReplayPersisted(input);
        if(report.Profile?.ExpectedVin!=vin)throw new InvalidDataException("CL/1 plan differs from independently supplied VIN");
        byte[] csv=Csv(report);input.Position=0;
        if(digest!=Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant())
            throw new InvalidDataException("CL/1 changed during export");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        using var output=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        output.Write(csv);output.Flush(true);return report;
    }

    internal static RawVerification VerifyRawCsv(string source,string vin,string csvPath,string proofPath,Func<bool>? current=null)
    {
        if(!J1979LiveNative.ValidVin(vin)||new[]{source,csvPath,proofPath}.Select(Path.GetFullPath)
            .Distinct(StringComparer.OrdinalIgnoreCase).Count()!=3)
            throw new ArgumentException("Independent VIN and distinct capture, CSV and proof required");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        foreach(string path in new[]{source,csvPath})
            if((File.GetAttributes(path)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
                throw new InvalidDataException("Regular original capture and CSV required");
        using var capture=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        using var candidate=new FileStream(csvPath,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(candidate.Length is <=0 or >MaximumRawCsvBytes)
            throw new InvalidDataException("Invalid raw CSV byte length");
        var (replay,digest)=ReplayPersisted(capture);
        if(replay.Profile?.ExpectedVin!=vin)throw new InvalidDataException("CL/1 scope differs from independent VIN");
        byte[] expected=Csv(replay);
        byte[] supplied=new byte[(int)candidate.Length];
        candidate.ReadExactly(supplied);
        if(candidate.ReadByte()!=-1)throw new InvalidDataException("Raw CSV changed during read");
        bool consistent=expected.AsSpan().SequenceEqual(supplied);
        byte[] csvDigest=SHA256.HashData(supplied);
        candidate.Position=0;capture.Position=0;
        if(!CryptographicOperations.FixedTimeEquals(csvDigest,SHA256.HashData(candidate))||
            digest!=Convert.ToHexString(SHA256.HashData(capture)).ToLowerInvariant())
            throw new InvalidDataException("Original CL/1 or CSV changed during verification");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        var checkedResult=new RawVerification(consistent,consistent&&replay.Summary?.Completed==true,
            replay.Result!.Samples.Length,digest,Convert.ToHexString(csvDigest).ToLowerInvariant());
        byte[] proof=JsonSerializer.SerializeToUtf8Bytes(new{
            schema="camarodiag-j1979-cl1-raw-csv-verification-v1",consistent=checkedResult.Consistent,
            execution_completed=checkedResult.ExecutionCompleted,samples=checkedResult.Samples,
            capture_sha256=checkedResult.CaptureSha256,csv_sha256=checkedResult.CsvSha256,
            physical_vehicle_verified=false,authenticated=false,permits_programming=false
        });
        using var output=new FileStream(proofPath,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        output.Write(proof);output.Flush(true);
        return checkedResult;
    }

    internal static J1979LiveScalarProjection.Projection ExportScalar(string source,string vin,string destination,bool csv,Func<bool>? current=null)
    {
        if(!J1979LiveNative.ValidVin(vin)||Path.GetFullPath(source).Equals(Path.GetFullPath(destination),StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Independent VIN and distinct new output required");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        if((File.GetAttributes(source)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
            throw new InvalidDataException("Regular capture file required");
        using var input=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        var (replay,digest)=ReplayPersisted(input);
        var projection=J1979LiveScalarProjection.Project(replay,vin);
        byte[] bytes=csv?J1979LiveScalarProjection.Csv(projection,digest):EncodeScalarJson(projection,digest);
        if(bytes.Length>MaximumProjectionBytes)throw new InvalidDataException("Projection exceeds byte limit");
        input.Position=0;
        if(digest!=Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant())
            throw new InvalidDataException("CL/1 changed during projection");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        using var output=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        output.Write(bytes);output.Flush(true);
        return projection;
    }

    private const int MaximumProjectionBytes=64*1024*1024;

    private static byte[] EncodeScalarJson(J1979LiveScalarProjection.Projection projection,string digest)
    {
        var options=new JsonSerializerOptions{PropertyNamingPolicy=JsonNamingPolicy.SnakeCaseLower,WriteIndented=true};
        var payload=JsonSerializer.SerializeToElement(projection,options);
        var fields=payload.EnumerateObject().ToDictionary(p=>p.Name,p=>(object?)p.Value);
        fields["capture_sha256"]=digest;
        fields["expected_vin_independently_supplied"]=true;
        return JsonSerializer.SerializeToUtf8Bytes(fields,options);
    }

    internal static J1979LiveScalarProjection.Projection VerifyScalar(string source,string vin,string projectionPath,string? proofPath=null,Func<bool>? current=null,bool csv=false)
    {
        if(!J1979LiveNative.ValidVin(vin)||
            Path.GetFullPath(source).Equals(Path.GetFullPath(projectionPath),StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Independent VIN and distinct capture and projection files required");
        if(proofPath is not null&&(Path.GetFullPath(source).Equals(Path.GetFullPath(proofPath),StringComparison.OrdinalIgnoreCase)||
            Path.GetFullPath(projectionPath).Equals(Path.GetFullPath(proofPath),StringComparison.OrdinalIgnoreCase)))
            throw new ArgumentException("Proof must be a separate new file");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        foreach(string path in new[]{source,projectionPath})
            if((File.GetAttributes(path)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
                throw new InvalidDataException("Regular capture and projection files required");

        using var capture=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        using var candidate=new FileStream(projectionPath,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(candidate.Length is <=0 or >MaximumProjectionBytes)
            throw new InvalidDataException("Invalid projection byte length");

        var (replay,digest)=ReplayPersisted(capture);
        var projection=J1979LiveScalarProjection.Project(replay,vin);
        byte[] expected=csv?J1979LiveScalarProjection.Csv(projection,digest):EncodeScalarJson(projection,digest);
        byte[] supplied=new byte[(int)candidate.Length];
        candidate.ReadExactly(supplied);
        if(candidate.ReadByte()!=-1)throw new InvalidDataException("Projection changed during verification");
        if(csv)J1979PortableScalarVerification.VerifyCsv(expected,supplied);
        else J1979PortableScalarVerification.Verify(expected,supplied);
        byte[] candidateDigest=SHA256.HashData(supplied);
        candidate.Position=0;
        if(!CryptographicOperations.FixedTimeEquals(candidateDigest,SHA256.HashData(candidate)))
            throw new InvalidDataException("Projection changed during verification");
        capture.Position=0;
        if(digest!=Convert.ToHexString(SHA256.HashData(capture)).ToLowerInvariant())
            throw new InvalidDataException("CL/1 changed during verification");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        if(proofPath is not null)
        {
            byte[] proof=JsonSerializer.SerializeToUtf8Bytes(new{
                schema=csv?"camarodiag-j1979-cl1-scalar-csv-verification-v1":"camarodiag-j1979-cl1-projection-verification-v1",consistent=true,
                capture_sha256=digest,projection_sha256=Convert.ToHexString(candidateDigest).ToLowerInvariant(),
                numeric_projection_complete=projection.NumericProjectionComplete,
                physical_vehicle_verified=false,authenticated=false,permits_programming=false
            });
            // Both original streams remain locked for read until proof is durable.
            using var output=new FileStream(proofPath,FileMode.CreateNew,FileAccess.Write,FileShare.None);
            output.Write(proof);output.Flush(true);
        }
        return projection;
    }

    internal static Dictionary<string,object?> InspectPrefix(string source,string vin,string destination,Func<bool>? current=null)
    {
        if(!J1979LiveNative.ValidVin(vin)||Path.GetFullPath(source).Equals(Path.GetFullPath(destination),StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Independent VIN and distinct new output required");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        if((File.GetAttributes(source)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
            throw new InvalidDataException("Regular capture file required");
        using var input=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(input.Length is <=0 or >J1979LiveNative.MaximumCapture)
            throw new InvalidDataException("Invalid CL/1 input size");
        byte[] raw=new byte[(int)input.Length];input.ReadExactly(raw);
        if(input.ReadByte()!=-1)throw new InvalidDataException("CL/1 grew during read");
        string digest=Convert.ToHexString(SHA256.HashData(raw)).ToLowerInvariant();
        var report=J1979LiveNative.InspectPrefix(raw,vin);report["capture_sha256"]=digest;
        input.Position=0;
        if(digest!=Convert.ToHexString(SHA256.HashData(input)).ToLowerInvariant())
            throw new InvalidDataException("CL/1 changed during prefix inspection");
        byte[] data=JsonSerializer.SerializeToUtf8Bytes(report,new JsonSerializerOptions{
            PropertyNamingPolicy=JsonNamingPolicy.SnakeCaseLower});
        if(data.Length>MaximumProjectionBytes)throw new InvalidDataException("Prefix report exceeds byte limit");
        if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");
        using var output=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        output.Write(data);output.Flush(true);return report;
    }

    internal static Dictionary<string,object?> VerifyPrefix(string source,string vin,string reportPath,string destination,Func<bool>? current=null,bool prefix=true)
    {
        if(!J1979LiveNative.ValidVin(vin)||new[]{source,reportPath,destination}.Select(Path.GetFullPath)
            .Distinct(StringComparer.OrdinalIgnoreCase).Count()!=3)
            throw new ArgumentException("Independent VIN and distinct original prefix, report and proof required");
        void Check(){if(current is not null&&!current())throw new OperationCanceledException("Owner revoked");}
        Check();
        foreach(var path in new[]{source,reportPath})
            if((File.GetAttributes(path)&(FileAttributes.ReparsePoint|FileAttributes.Directory))!=0)
                throw new InvalidDataException("Regular original and report required");
        using var capture=new FileStream(source,FileMode.Open,FileAccess.Read,FileShare.Read);
        using var candidate=new FileStream(reportPath,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(capture.Length is <=0 or >J1979LiveNative.MaximumCapture||candidate.Length is <=0 or >MaximumProjectionBytes)
            throw new InvalidDataException("CL/1 prefix or report exceeds byte limit");
        byte[] raw=new byte[(int)capture.Length];capture.ReadExactly(raw);
        if(capture.ReadByte()!=-1)throw new InvalidDataException("Original prefix changed");
        byte[] supplied=new byte[(int)candidate.Length];candidate.ReadExactly(supplied);
        if(candidate.ReadByte()!=-1)throw new InvalidDataException("Candidate prefix report changed");
        byte[] captureHash=SHA256.HashData(raw),reportHash=SHA256.HashData(supplied);
        string captureDigest=Convert.ToHexString(captureHash).ToLowerInvariant();
        string reportDigest=Convert.ToHexString(reportHash).ToLowerInvariant();
        if(captureDigest==reportDigest)throw new InvalidDataException("Report aliases original prefix");
        Check();
        Dictionary<string,object?> proof;
        if(prefix)
        {
            var expected=J1979LiveNative.InspectPrefix(raw,vin);
        expected["capture_sha256"]=captureDigest;
        byte[] canonical=JsonSerializer.SerializeToUtf8Bytes(expected,new JsonSerializerOptions{
            PropertyNamingPolicy=JsonNamingPolicy.SnakeCaseLower});
        J1979PortableScalarVerification.Verify(canonical,supplied);
            proof=new Dictionary<string,object?>{
            ["schema"]="camarodiag-j1979-native-live-prefix-verification-v1",["consistent"]=true,
            ["prefix_integrity_verified"]=true,["capture_integrity_verified"]=false,["execution_completed"]=false,
            ["terminal_present"]=false,["physical_vehicle_verified"]=false,["hardware_provenance_verified"]=false,
            ["evidence_authenticated"]=false,["permits_programming"]=false,["capture_sha256"]=captureDigest,
            ["report_sha256"]=reportDigest,["complete_records"]=expected["complete_records"],
            ["discarded_tail_bytes"]=expected["discarded_tail_bytes"]};
        }
        else proof=VerifyCompleteDocument(raw,vin,captureDigest,supplied,reportDigest);
        capture.Position=0;candidate.Position=0;
        if(!CryptographicOperations.FixedTimeEquals(captureHash,SHA256.HashData(capture))||
            !CryptographicOperations.FixedTimeEquals(reportHash,SHA256.HashData(candidate)))
            throw new InvalidDataException("Original CL/1 or report changed before publication");
        var proofBytes=JsonSerializer.SerializeToUtf8Bytes(proof);
        J1979LiveNative.Require(proofBytes.Length<=MaximumProjectionBytes,"CL/1 proof size limit");
        Check();
        using var output=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        output.Write(proofBytes);output.Flush(true);
        return proof;
    }

    private static Dictionary<string,object?> VerifyCompleteDocument(byte[] raw,string vin,string captureDigest,
        byte[] supplied,string reportDigest)
    {
        using var input=new MemoryStream(raw,false);
        var replay=J1979LiveNative.Decode(input);
        J1979LiveNative.Require(replay.CaptureIntegrityVerified&&replay.Profile?.ExpectedVin==vin&&replay.Summary is not null,
            "Valid CL/1 terminal and independent VIN required");
        var canonical=J1979LiveNative.EncodeReport(replay,captureDigest,indented:false);
        using var expected=JsonDocument.Parse(canonical);
        using var saved=JsonDocument.Parse(supplied,new JsonDocumentOptions{MaxDepth=64});
        J1979LiveNative.Require(saved.RootElement.ValueKind==JsonValueKind.Object,"CL/1 report must be an object");
        var fields=new Dictionary<string,JsonElement>(StringComparer.Ordinal);
        foreach(var p in saved.RootElement.EnumerateObject())
            J1979LiveNative.Require(fields.TryAdd(p.Name,p.Value)&&fields.Count<=64,"Repeated or excessive CL/1 fields");
        JsonElement Required(string key)=>fields.TryGetValue(key,out var value)?value:
            throw new InvalidDataException("Missing CL/1 field "+key);
        bool Flag(string key,bool required=false)
        {
            if(!fields.TryGetValue(key,out var value))
            {
                J1979LiveNative.Require(!required,"Missing CL/1 flag "+key);return false;
            }
            J1979LiveNative.Require(value.ValueKind is JsonValueKind.True or JsonValueKind.False,"Invalid CL/1 flag");
            return value.GetBoolean();
        }
        string? source=Required("source").GetString();
        bool live=source=="LIVE_USB_CU3";
        J1979LiveNative.Require(live||source=="OFFLINE_CL1","Unknown CL/1 report source");
        bool declared=Flag("device_credential_authenticated",true),sent=Flag("client_proof_sent",live),cancelled=Flag("cancelled",live);
        bool claimed=Flag("capture_integrity_verified",true);
        JsonElement error=Required("error");
        J1979LiveNative.Require(!sent||declared,"Client proof cannot precede declared server authentication");
        if(!live)
            J1979LiveNative.Require(claimed&&!declared&&!sent&&!cancelled&&error.ValueKind==JsonValueKind.Null,
                "Offline CL/1 must preserve original terminal result");
        else if(claimed)
            J1979LiveNative.Require(declared&&sent&&!cancelled&&error.ValueKind==JsonValueKind.Null,
                "Claimed live CL/1 integrity lacks host credential declaration");
        else
            J1979LiveNative.Require(Required("summary").ValueKind==JsonValueKind.Null&&
                Required("result").ValueKind==JsonValueKind.Null&&
                (error.ValueKind is JsonValueKind.Null or JsonValueKind.String)&&
                (cancelled||error.ValueKind==JsonValueKind.String),
                "Failed live host must declare cancellation or a bounded error, not verified results");
        static bool Text(JsonElement value,int limit)
        {
            if(value.ValueKind!=JsonValueKind.String)return false;
            string s=value.GetString()!;
            return s.Length>0&&s.Length<=limit&&s.All(c=>c>=32&&c!=127);
        }
        if(!claimed&&error.ValueKind==JsonValueKind.String)
            J1979LiveNative.Require(Text(error,8192),"Invalid CU/3 host failure description");
        foreach(string key in new[]{"version","declared_connector","declared_ecu"})
            if(fields.TryGetValue(key,out var value))J1979LiveNative.Require(Text(value,1024),"Invalid CL/1 declared metadata");
        foreach(string key in new[]{"connection_generation","host_elapsed_ms"})
            if(fields.TryGetValue(key,out var value))
                J1979LiveNative.Require(value.ValueKind==JsonValueKind.Number&&
                    long.TryParse(value.GetRawText(),NumberStyles.None,CultureInfo.InvariantCulture,out long n)&&
                    n>=(key=="connection_generation"?1:0),"Invalid CL/1 declared integer");
        if(fields.TryGetValue("raw_capture_name",out var name))
            J1979LiveNative.Require(name.ValueKind==JsonValueKind.Null||Text(name,1024),"Invalid CL/1 capture filename");
        if(fields.TryGetValue("observed_vin",out var observed))
            J1979LiveNative.Require(claimed&&replay.Summary!.InitialIdentityVerified?
                observed.ValueKind==JsonValueKind.String&&observed.GetString()==vin:observed.ValueKind==JsonValueKind.Null,
                "Observed VIN differs from replay");
        static (DateTimeOffset Whole,int Nano) Instant(JsonElement value)
        {
            J1979LiveNative.Require(value.ValueKind==JsonValueKind.String,"Invalid UTC declaration");
            string text=value.GetString()!;
            var match=Regex.Match(text,@"\A([0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2})(?:\.([0-9]{1,9}))?(?:Z|\+00:00)\z",
                RegexOptions.CultureInvariant);
            J1979LiveNative.Require(match.Success,"UTC declaration required");
            J1979LiveNative.Require(DateTimeOffset.TryParseExact(match.Groups[1].Value,"yyyy-MM-dd'T'HH:mm:ss",
                CultureInfo.InvariantCulture,DateTimeStyles.AssumeUniversal|DateTimeStyles.AdjustToUniversal,out var whole),
                "Invalid UTC calendar date");
            return (whole,match.Groups[2].Success?int.Parse(match.Groups[2].Value.PadRight(9,'0'),CultureInfo.InvariantCulture):0);
        }
        (DateTimeOffset Whole,int Nano)? start=fields.TryGetValue("started_at_utc",out var a)?Instant(a):null,
            finish=fields.TryGetValue("finished_at_utc",out var b)?Instant(b):null;
        if(start.HasValue&&finish.HasValue)
            J1979LiveNative.Require(start.Value.CompareTo(finish.Value)<=0,"Declared UTC timestamps reversed");
        foreach(string key in new[]{"client_proof_sent","cancelled","host_elapsed_ms","raw_capture_name","version","declared_connector",
            "declared_ecu","connection_generation","started_at_utc","finished_at_utc","observed_vin"})fields.Remove(key);
        fields["source"]=JsonSerializer.SerializeToElement("OFFLINE_CL1");
        fields["device_credential_authenticated"]=JsonSerializer.SerializeToElement(false);
        var normalized=JsonSerializer.Deserialize<Dictionary<string,JsonElement>>(canonical)!;
        if(!claimed)
        {
            normalized["capture_integrity_verified"]=JsonSerializer.SerializeToElement(false);
            normalized["summary"]=JsonSerializer.SerializeToElement<object?>(null);
            normalized["result"]=JsonSerializer.SerializeToElement<object?>(null);
            normalized["error"]=error;
        }
        J1979PortableScalarVerification.Verify(JsonSerializer.SerializeToUtf8Bytes(normalized),
            JsonSerializer.SerializeToUtf8Bytes(fields));
        return new(){
            ["schema"]="camarodiag-j1979-native-live-verification-v1",["consistent"]=true,["verified"]=claimed,
            ["execution_completed"]=claimed&&replay.Summary!.Completed,
            ["original_terminal_completed"]=replay.Summary!.Completed,
            ["host_failure_declared"]=live&&!claimed,["host_cancellation_declared"]=live&&cancelled,
            ["capture_sha256"]=captureDigest,["report_sha256"]=reportDigest,
            ["expected_vin_independently_supplied"]=true,["declared_live_credential_authenticated"]=live&&declared,
            ["credential_independently_verified"]=false,["physical_vehicle_verified"]=false,["hardware_provenance_verified"]=false,
            ["permits_programming"]=false,["replayed"]=expected.RootElement.Clone()
        };
    }

    internal static int Run(string[] args)
    {
        try
        {
            if(args.Length==0)return 2;
            if(args[0] is CompareScalarCommand or VerifyComparisonCommand)return J1979ScalarComparison.Run(args,args[0]==VerifyComparisonCommand);
            if(args[0]==VerifyRawCsvCommand)
            {
                if(args.Length!=5)throw new ArgumentException("Expected CL/1 source, independent VIN, raw CSV and new proof");
                var result=VerifyRawCsv(args[1],args[2],args[3],args[4]);
                Console.WriteLine(JsonSerializer.Serialize(result));
                return !result.Consistent?2:result.ExecutionCompleted?0:7;
            }
            if(args[0] is VerifyScalarCommand or VerifyScalarCsvCommand)
            {
                if(args.Length is not (4 or 5))throw new ArgumentException(
                    "Expected CL/1 source, independent VIN, portable JSON/CSV projection and optional new proof");
                var projection=VerifyScalar(args[1],args[2],args[3],args.Length==5?args[4]:null,csv:args[0]==VerifyScalarCsvCommand);
                Console.WriteLine(JsonSerializer.Serialize(new{
                    projection_verified=true,projection.IdentityRechecked,projection.NumericProjectionComplete}));
                return projection.NumericProjectionComplete?0:7;
            }
            if(args[0] is ScalarCommand or ScalarCsvCommand)
            {
                if(args.Length!=4)throw new ArgumentException("Expected CL/1 source, independently supplied VIN and new output");
                var projection=ExportScalar(args[1],args[2],args[3],args[0]==ScalarCsvCommand);
                Console.WriteLine(JsonSerializer.Serialize(new{projection.IdentityRechecked,projection.NumericProjectionComplete}));
                return projection.NumericProjectionComplete?0:7;
            }
            if(args[0] is VerifyPortablePrefixCommand or VerifyPortableCompleteCommand)
            {
                if(args.Length!=5)throw new ArgumentException("Expected CL/1 prefix, VIN, saved JSON report and new proof");
                var proof=VerifyPrefix(args[1],args[2],args[3],args[4],prefix:args[0]==VerifyPortablePrefixCommand);
                Console.WriteLine(JsonSerializer.Serialize(new{consistent=true,execution_completed=proof["execution_completed"]}));
                return Equals(proof["execution_completed"],true)?0:7;
            }
            if(args[0] is PrefixCommand or PortablePrefixCommand)
            {
                if(args.Length!=4)throw new ArgumentException("Expected CL/1 source, independent VIN and new JSON output");
                var prefix=InspectPrefix(args[1],args[2],args[3]);
                Console.WriteLine(JsonSerializer.Serialize(new{
                    prefix_integrity_verified=true,execution_completed=false,
                    complete_records=prefix["complete_records"],discarded_tail_bytes=prefix["discarded_tail_bytes"]}));
                return 7;
            }
            J1979LiveNative.Report report;
            if(args[0] is CsvCommand or RawCsvCommand)
            {
                if(args.Length!=4)throw new ArgumentException("Expected CL/1 source, independently supplied VIN and new CSV output");
                report=ExportCsv(args[1],args[2],args[3]);
            }
            else if(args[0] is InspectCommand or PortableCompleteCommand)
            {
                if(args.Length!=4)throw new ArgumentException("Expected CL/1 source, independently supplied VIN and new JSON output");
                report=Inspect(args[1],args[2],args[3],portable:args[0]==PortableCompleteCommand);
            }
            else
            {
                if(args[0]!=CaptureCommand||!OperatingSystem.IsWindows())return 2;
                var options=Parse(args[1..]);
                if(File.Exists(options.CapturePath)||File.Exists(options.OutputPath))
                    throw new IOException("New evidence paths required");
                Console.Write("Qualified locally approved connector, stationary vehicle, exact VIN and scope? [yes/no] ");
                if(Console.ReadLine()!="yes")return 2;
                using var cancel=new CancellationTokenSource();
                ConsoleCancelEventHandler handler=(_,e)=>{e.Cancel=true;cancel.Cancel();};
                Console.CancelKeyPress+=handler;
                try{report=Capture(options,()=>!cancel.IsCancellationRequested);}
                finally{Console.CancelKeyPress-=handler;}
            }
            Console.WriteLine(J1979LiveNative.EncodeReport(report));
            return !report.CaptureIntegrityVerified||report.Cancelled?2:report.Summary?.Completed==true?0:7;
        }
        catch(Exception e) when(e is InvalidDataException or ArgumentException or IOException or UnauthorizedAccessException or
            TimeoutException or InvalidOperationException or OperationCanceledException or OverflowException or JsonException)
        {Console.Error.WriteLine(e.Message);return 2;}
    }
}
