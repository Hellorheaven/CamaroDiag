using System.Globalization;
using System.Runtime.InteropServices;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979LegacyCli
{
    internal const string Command = "--j1979-legacy";
    internal sealed record Options(int AdapterIndex, ObdLegacyJ2534Transport.Variant Variant,
        byte? Source, string Output, int BudgetSeconds, string? ExpectedVin=null);
    internal sealed record Report(string Schema, string Protocol, string Version, string Adapter,
        string Variant, uint J2534ProtocolId, uint Baud, string? SelectedResponseSource,
        string? InitializationEvidence, DateTimeOffset StartedAtUtc, DateTimeOffset FinishedAtUtc,
        bool PhysicalVehicleVerified, ObdJ1979LegacyScan.Result? Result, string? Error,
        ObdJ1979LegacyDiscovery.Result? Discovery = null);

    internal static Options Parse(string[] args)
    {
        if (args.Length < 2 || !args[0].Equals(Command, StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Expected dedicated legacy command.");
        var values = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        bool confirmed = false;
        for (int i = 1; i < args.Length; i++)
        {
            var key = args[i];
            if (key == "--confirm-legacy-profile" && !confirmed)
            {
                confirmed = true;
                continue;
            }
            if (key is not ("--adapter-index" or "--variant" or "--source" or "--output" or "--budget-seconds" or "--vin") ||
                i + 1 >= args.Length || args[i + 1].StartsWith("--", StringComparison.Ordinal) ||
                !values.TryAdd(key, args[++i]))
                throw new ArgumentException("Unexpected or duplicate legacy argument.");
        }
        if (!confirmed ||
            !values.TryGetValue("--adapter-index", out var indexText) ||
            !int.TryParse(indexText, NumberStyles.None, CultureInfo.InvariantCulture, out int index) || index < 0 ||
            !values.TryGetValue("--variant", out var variantText) ||
            !int.TryParse(variantText, NumberStyles.None, CultureInfo.InvariantCulture, out int number) || number is < 1 or > 5 ||
            !values.TryGetValue("--source", out var sourceText) ||
            !values.TryGetValue("--output", out var output) || string.IsNullOrWhiteSpace(output))
            throw new ArgumentException("Documented legacy variant, adapter, response source and new JSON path required.");
        byte? source = null;
        if (!sourceText.Equals("discover", StringComparison.OrdinalIgnoreCase))
        {
            if (sourceText.Length != 2 || !byte.TryParse(sourceText, NumberStyles.AllowHexSpecifier,
                    CultureInfo.InvariantCulture, out byte parsed) || parsed is 0 or 0xF1 or 0xFF)
                throw new ArgumentException("Use a documented two-digit hex source or discover.");
            source = parsed;
        }
        int budget = 180;
        if (values.TryGetValue("--budget-seconds", out var budgetText) &&
            (!int.TryParse(budgetText, NumberStyles.None, CultureInfo.InvariantCulture, out budget) ||
             budget is < 1 or > 600))
            throw new ArgumentException("Invalid legacy budget.");
        var vin=values.GetValueOrDefault("--vin");
        if(vin is not null && (source is null ||
            !System.Text.RegularExpressions.Regex.IsMatch(vin,@"\A[A-HJ-NPR-Z0-9]{17}\z")))
            throw new ArgumentException("Expected VIN requires one selected response source.");
        return new(index, (ObdLegacyJ2534Transport.Variant)number, source, output, budget,vin);
    }

    internal static Report Execute(J2534Adapter adapter, ObdLegacyJ2534Transport.Variant variant,
        byte? source, TimeSpan budget, Action requireActive, string? expectedVin=null)
    {
        if(expectedVin is not null && (source is null ||
            !System.Text.RegularExpressions.Regex.IsMatch(expectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z")))
            throw new ArgumentException("Expected VIN requires one selected response source.");
        var (id, baud) = ObdLegacyJ2534Transport.Profile(variant);
        var started = DateTimeOffset.UtcNow;
        ObdJ1979LegacyScan.Result? result = null;
        ObdJ1979LegacyDiscovery.Result? discovery = null;
        string? initialization = null, error = null;
        try
        {
            using var session = ObdLegacyJ2534Transport.Open(adapter, variant, source, requireActive);
            initialization = session.InitEvidence;
            if (source.HasValue)
                result = ObdJ1979LegacyScan.Run(source.Value, session.Read, requireActive, budget,expectedVin,variant);
            else discovery = ObdJ1979LegacyDiscovery.Run(session.Read, requireActive,
                (int)Math.Min(1800, budget.TotalMilliseconds));
        }
        catch (Exception failure) when (failure is IOException or InvalidDataException or
            InvalidOperationException or ArgumentException or TimeoutException or
            DllNotFoundException or BadImageFormatException or EntryPointNotFoundException or
            OperationCanceledException or SEHException)
        {
            error = failure.GetType().Name;
            if(result is not null)result=result with {Completed=false,StopReason=result.StopReason??"TRANSPORT_CLOSE_ERROR"};
        }
        return new(source.HasValue ? "camarodiag-functional-j1979-legacy-v1" :
            "camarodiag-functional-j1979-legacy-discovery-v1", "SAE-J1979",
            typeof(ObdJ1979LegacyCli).Assembly.GetName().Version?.ToString() ?? "",
            adapter.DisplayName, variant.ToString(), id, baud, source?.ToString("X2"),
            initialization, started, DateTimeOffset.UtcNow, false, result, error, discovery);
    }

    internal static string Encode(Report report) => JsonSerializer.Serialize(report,
        new JsonSerializerOptions { WriteIndented = true, PropertyNamingPolicy = JsonNamingPolicy.CamelCase });

    internal static int Run(string[] args)
    {
        try
        {
            var options = Parse(args);
            var adapters = J2534Registry.Discover();
            if (options.AdapterIndex >= adapters.Count)
                throw new ArgumentException("Adapter index out of range.");
            // Reserve the new output before any vehicle communication.
            using var stream = new FileStream(options.Output, FileMode.CreateNew, FileAccess.Write, FileShare.None);
            using var writer = new StreamWriter(stream);
            using var cancellation = new CancellationTokenSource();
            ConsoleCancelEventHandler cancel = (_, e) => { e.Cancel = true; cancellation.Cancel(); };
            Console.CancelKeyPress += cancel;
            try
            {
                var report = Execute(adapters[options.AdapterIndex], options.Variant, options.Source,
                    TimeSpan.FromSeconds(options.BudgetSeconds), cancellation.Token.ThrowIfCancellationRequested,options.ExpectedVin);
                writer.WriteLine(Encode(report));
                writer.Flush();
                stream.Flush(true);
                if (report.Discovery is { } discovery)
                {
                    foreach (var source in discovery.Sources)
                        Console.WriteLine($"{source.ResponseSource} [{source.Status}] {source.Detail}");
                    return discovery.HasVerifiedSource && report.Error is null ? 0 : 7;
                }
                Console.WriteLine(report.Result is null ? report.Error :
                    $"SAE J1979 {report.Variant}: {report.Result.Steps.Count} observations; {report.Result.StopReason ?? "campaign completed"}.");
                return report.Error is null && report.Result is { Completed: true, TransportObserved: true } ? 0 : 7;
            }
            finally { Console.CancelKeyPress -= cancel; }
        }
        catch (Exception error) when (error is ArgumentException or IOException or UnauthorizedAccessException)
        {
            Console.Error.WriteLine("SAE J1979 legacy: " + error.Message);
            return 6;
        }
    }

    // Native translation of j1979_legacy_cli.py. The dedicated command
    // selects serial ELM or J2534 explicitly, never by transport fallback.
    internal static bool UsesElm(string[] args)=>args.Skip(1).Any(x=>x is "--port" or "--confirm-dedicated-adapter");

    internal static int RunDedicated(string[] args)
    {
        if(args.Length==0||!args[0].Equals(Command,StringComparison.OrdinalIgnoreCase))return 2;
        return UsesElm(args)?RunElm(args[1..]):Run(args);
    }
    internal sealed record ElmOptions(string Port,int Baud,int Protocol,string Output,
        int BudgetMs,byte? Source,bool Discovery,string? ExpectedVin)
    {
        public bool Headered=>Discovery||Source.HasValue;
        public void Validate(){
            if(!System.Text.RegularExpressions.Regex.IsMatch(Port,@"\ACOM[1-9][0-9]{0,4}\z",
                System.Text.RegularExpressions.RegexOptions.IgnoreCase)||
                Baud is not (9600 or 19200 or 38400 or 57600 or 115200 or 230400)||
                Protocol is <1 or >5||BudgetMs is <1 or >600000||string.IsNullOrWhiteSpace(Output)||
                Discovery&&Source.HasValue||Source is 0 or 0xF1 or 0xFF||
                ExpectedVin is not null&&(!Source.HasValue||
                    !System.Text.RegularExpressions.Regex.IsMatch(ExpectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z")))
                throw new ArgumentException("Invalid dedicated ELM campaign scope.");
        }
    }

    internal static ElmOptions ParseElm(string[] args)
    {
        var values=new Dictionary<string,string>(StringComparer.Ordinal);
        bool confirmed=false;
        for(int i=0;i<args.Length;i++){
            string flag=args[i];
            if(flag is "--confirm-dedicated-adapter" or "--confirm-physical-channel"){
                if(confirmed)throw new ArgumentException("Duplicate dedicated confirmation.");
                confirmed=true;continue;
            }
            if(flag is not ("--port" or "--baud" or "--protocol" or "--output" or "--budget" or "--budget-ms" or "--source" or "--vin")||
                i+1>=args.Length||args[i+1].StartsWith("--",StringComparison.Ordinal)||
                !values.TryAdd(flag,args[++i]))
                throw new ArgumentException("Unexpected or duplicate ELM option.");
        }
        if(!confirmed||!values.TryGetValue("--port",out var port)||
            !values.TryGetValue("--protocol",out var protocolText)||
            !int.TryParse(protocolText,NumberStyles.None,CultureInfo.InvariantCulture,out int protocol)||
            !values.TryGetValue("--output",out var output))
            throw new ArgumentException("Dedicated adapter confirmation, COM port, protocol and new output required.");
        int baud=38400,budget=180000;
        if(values.TryGetValue("--baud",out var baudText)&&
            !int.TryParse(baudText,NumberStyles.None,CultureInfo.InvariantCulture,out baud))
            throw new ArgumentException("Invalid ELM baud.");
        if(values.ContainsKey("--budget")&&values.ContainsKey("--budget-ms"))
            throw new ArgumentException("Duplicate campaign budget.");
        if(values.TryGetValue("--budget-ms",out var milliseconds)&&
            (!int.TryParse(milliseconds,NumberStyles.None,CultureInfo.InvariantCulture,out budget)||budget is <1 or >600000))
            throw new ArgumentException("Invalid millisecond budget.");
        if(values.TryGetValue("--budget",out var budgetText)){
            if(!decimal.TryParse(budgetText,NumberStyles.AllowDecimalPoint|NumberStyles.AllowExponent,
                CultureInfo.InvariantCulture,out decimal seconds)||seconds<=0||seconds>600)
                throw new ArgumentException("Invalid campaign budget.");
            budget=(int)Math.Ceiling(seconds*1000);
        }
        byte? source=null;
        string? sourceText=values.GetValueOrDefault("--source");
        bool discovery=string.Equals(sourceText,"discover",StringComparison.OrdinalIgnoreCase);
        if(sourceText is not null&&!discovery){
            if(sourceText.Length!=2||!byte.TryParse(sourceText,NumberStyles.AllowHexSpecifier,
                CultureInfo.InvariantCulture,out byte address)||!ObdJ1979LegacyDiscovery.ValidElmSource(address))
                throw new ArgumentException("Expected two-digit source or discover.");
            source=address;
        }
        var result=new ElmOptions(port,baud,protocol,output,budget,source,discovery,values.GetValueOrDefault("--vin"));
        result.Validate();
        return result;
    }

    private static readonly JsonSerializerOptions ElmJson=new(){
        WriteIndented=true,PropertyNamingPolicy=JsonNamingPolicy.SnakeCaseLower
    };
    private static object Frame(ObdJ1979LegacyDiscovery.ElmFrame f)=>new{
        source=f.Source.ToString("X2"),raw_hex=f.RawHex,payload_hex=Convert.ToHexString(f.Payload)
    };
    private static object Inventory(ObdJ1979LegacyScan.InventorySummary i,string? source)=>new{
        mode=i.Mode,sensor_mask=i.SensorMask,state=i.State,verified_pages=i.VerifiedPages,
        advertised_ids=i.AdvertisedIds.Select(p=>(int)p),
        responder_attribution=source is null?"ANONYMOUS":"SELECTED_RESPONSE_HEADER",source
    };
    private static Dictionary<string,object?> Attributed<T>(T value,string? source,int index)
    {
        var fields=JsonSerializer.SerializeToElement(value,ElmJson).EnumerateObject()
            .ToDictionary(p=>p.Name,p=>(object?)p.Value);
        fields["response_index"]=index;
        fields["source"]=source;
        fields["responder_attribution"]=source is null?"ANONYMOUS":"SELECTED_RESPONSE_HEADER";
        return fields;
    }

    private static void ProjectDiscovery(Dictionary<string,object?> fields,ObdJ1979LegacyDiscovery.ElmDiscoveryEvidence d)
    {
        fields["observed_protocol"]=d.ObservedProtocol;
        fields["scope"]=d.Scope;
        fields["completed"]=d.Completed;
        fields["stop_reason"]=d.StopReason;
        fields["cancelled"]=d.Cancelled;
        fields["duration_ms"]=d.DurationMs;
        fields["responders"]=d.Responders.Select(r=>new{
            source=r.Source,status=r.Status,detail=r.Detail,supported_pids=r.SupportedPids,
            has_next_page=r.HasNextPage,frames=r.Frames.Select(Frame)
        });
        fields["steps"]=new[]{new{
            request_hex=d.RequestHex,raw_response=d.RawResponse,frames=d.Frames.Select(Frame),
            status=d.StepStatus,detail=d.StopReason,duration_ms=d.DurationMs
        }};
    }

    private static void ProjectSelected(Dictionary<string,object?> fields,ObdJ1979LegacyScan.Result r)
    {
        string source=r.SelectedResponseSource;
        fields["observed_protocol"]=r.ObservedProtocol;
        fields["scope"]="FUNCTIONAL_SELECTED_RESPONSE";
        fields["responder_attribution"]=r.ResponderAttribution;
        fields["other_response_sources"]=r.OtherSources;
        fields["observed_vin"]=r.ObservedVin;
        fields["anonymous_vin_candidate"]=null;
        fields["vin_match"]=r.VinMatch;
        fields["completed"]=r.Completed;
        fields["stop_reason"]=r.StopReason;
        fields["cancelled"]=r.Cancelled;
        fields["duration_ms"]=r.DurationMs;
        fields["inventory"]=r.Inventory.Select(i=>Inventory(i,source));
        fields["dtc_modes"]=r.DtcModes;
        fields["measurements"]=r.Measurements.Select(x=>Attributed(x,source,0));
        fields["multi_signal_records"]=r.MultiSignalRecords.Select(x=>Attributed(x,source,0));
        fields["status_records"]=r.StatusRecords.Select(x=>Attributed(x,source,0));
        fields["identification"]=r.IdentificationRecords.Where(x=>x.Values.Count>0)
            .Select(x=>new{info_type=x.InfoType,values=x.Values,source});
        fields["extended_vehicle_info"]=r.IdentificationRecords.Where(x=>x.Extended is not null)
            .Select(x=>new{info_type=x.InfoType,source,record=x.Extended});
        fields["readiness"]=r.Readiness;
        fields["monitor_records"]=r.MonitorRecords.Select(x=>Attributed(x,source,
            r.MonitorRecords.TakeWhile(y=>!ReferenceEquals(y,x)).Count(y=>y.Mode==x.Mode&&
                y.TestId==x.TestId&&y.SensorMask==x.SensorMask)));
        fields["legacy_monitor_results"]=r.LegacyMonitorResults;
        fields["freeze_triggers"]=r.FreezeFrameTrigger is {} f?new[]{Attributed(f,source,0)}:null;
        fields["advertised_control_tests"]=r.AdvertisedControlTests.Select(p=>(int)p);
        fields["mode08_availability"]=r.Mode08Availability;
        fields["dpf_assessment"]=r.DpfAssessment;
        fields["inducement_assessment"]=r.InducementAssessment;
        fields["operating_context"]=r.OperatingContext;
        fields["contextual_measurements"]=ObdJ1979ScalingContext.Evidence(r.ContextualMeasurements);
        fields["steps"]=r.Steps.Select(s=>new{
            request_hex=s.RequestHex,raw_response=s.RawElmResponse,frames=(s.ElmFrames??[]).Select(Frame),
            records_hex=s.Status is "PASSED" or "RAW"?s.SelectedRecords(source):[],
            status=s.Status,detail=s.Detail,duration_ms=s.DurationMs,selected_response_source=source
        });
    }

    private static void ProjectAnonymous(Dictionary<string,object?> fields,ObdJ1979LegacyScan.AnonymousReport r)
    {
        fields["observed_protocol"]=r.ObservedProtocol;
        fields["scope"]=r.Scope;
        fields["responder_attribution"]=r.ResponderAttribution;
        fields["other_response_sources"]=Array.Empty<string>();
        fields["anonymous_vin_candidate"]=r.AnonymousVinCandidate;
        fields["vin_match"]=r.VinMatch;
        fields["completed"]=r.Completed;
        fields["stop_reason"]=r.StopReason;
        fields["cancelled"]=r.Cancelled;
        fields["duration_ms"]=r.DurationMs;
        fields["inventory"]=r.Inventory.Select(i=>Inventory(i,null));
        fields["dtc_modes"]=r.DtcModes;
        fields["measurements"]=r.Measurements.Select(x=>Attributed(x.Value,null,x.ResponseIndex));
        fields["multi_signal_records"]=r.MultiSignalRecords.Select(x=>Attributed(x.Value,null,x.ResponseIndex));
        fields["status_records"]=r.StatusRecords.Select(x=>Attributed(x.Value,null,x.ResponseIndex));
        fields["identification"]=Array.Empty<object>();
        fields["extended_vehicle_info"]=Array.Empty<object>();
        fields["readiness"]=null;
        fields["monitor_records"]=r.MonitorRecords.Select(x=>Attributed(x.Value,null,x.ResponseIndex));
        fields["legacy_monitor_results"]=r.LegacyMonitorResults.Select(ObdJ1979LegacyMonitorValues.Evidence);
        fields["freeze_triggers"]=r.FreezeTriggers?.Select(x=>Attributed(x.Value,null,x.ResponseIndex));
        fields["advertised_control_tests"]=r.AdvertisedControlTests.Select(p=>(int)p);
        fields["operating_context"]=ObdJ1979OperatingContext.Evidence(
            ObdJ1979OperatingContext.Project(Array.Empty<ObdJ1979OperatingContext.Observation>()));
        fields["contextual_measurements"]=ObdJ1979ScalingContext.Evidence(
            ObdJ1979ScalingContext.LegacyProject(r.Steps.Select(s=>new ObdJ1979ScalingContext.LegacyObservation(
                s.RequestHex,null,s.RecordsHex,s.Status)),null));
        fields["steps"]=r.Steps.Select(s=>new{
            request_hex=s.RequestHex,raw_response=s.RawResponse,frames=Array.Empty<object>(),
            records_hex=s.RecordsHex,status=s.Status,detail=s.Detail,duration_ms=s.DurationMs,
            selected_response_source=(string?)null
        });
    }

    internal static Dictionary<string,object?> ExecuteElm(ElmOptions options,
        Func<ElmOptions,ObdJ1979LegacyDiscovery.ElmSerialSession> open,CancellationToken token)
    {
        options.Validate();
        ArgumentNullException.ThrowIfNull(open);
        // Reserve before opening even a simulated transport. A failed output
        // admission cannot cause any adapter reset or ECU request.
        using var file=new FileStream(options.Output,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        var fields=new Dictionary<string,object?>{
            ["schema"]=options.Discovery?"camarodiag-functional-j1979-legacy-discovery-v1":
                "camarodiag-functional-j1979-legacy-v1",
            ["protocol"]="SAE-J1979",
            ["version"]=typeof(ObdJ1979LegacyCli).Assembly.GetName().Version?.ToString()??"",
            ["transport"]=options.Headered?"ELM_SERIAL_LEGACY_HEADERED":"ELM_SERIAL_LEGACY",
            ["selected_response_source"]=options.Source?.ToString("X2"),
            ["declared_vin"]=options.ExpectedVin,["port"]=options.Port,["baud"]=options.Baud,
            ["expected_protocol"]=options.Protocol,["observed_protocol"]=null,["observed_vin"]=null,
            ["protocol_name"]=new[]{"SAE J1850 PWM","SAE J1850 VPW","ISO 9141-2",
                "ISO 14230-4 slow init","ISO 14230-4 fast init"}[options.Protocol-1],
            ["physical_vehicle_verified"]=false,["whole_vehicle_coverage_verified"]=false,
            ["started_at_utc"]=DateTimeOffset.UtcNow,["steps"]=Array.Empty<object>(),
            ["completed"]=false,["stop_reason"]=null,["cancelled"]=false,
            ["not_executed"]=new[]{"MODE_04_CLEAR","MODE_08_CONTROL"}
        };
        try{
            token.ThrowIfCancellationRequested();
            using var session=open(options);
            if(session.Protocol!=options.Protocol||session.Baud!=options.Baud||session.Headered!=options.Headered)
                throw new ArgumentException("Opened ELM session differs from approved scope");
            session.Configure();
            if(options.Discovery)ProjectDiscovery(fields,ObdJ1979LegacyDiscovery.DiscoverElm(
                options.Protocol,session.Exchange,()=>session.ObservedProtocol(),options.BudgetMs,
                current:()=>!token.IsCancellationRequested));
            else if(options.Source.HasValue)ProjectSelected(fields,ObdJ1979LegacyScan.RunElmSelected(
                options.Protocol,options.Source.Value,session.Exchange,ms=>session.ObservedProtocol(ms),
                token.ThrowIfCancellationRequested,TimeSpan.FromMilliseconds(options.BudgetMs),options.ExpectedVin));
            else ProjectAnonymous(fields,ObdJ1979LegacyScan.RunAnonymous(options.Protocol,session.Exchange,
                ms=>session.ObservedProtocol(ms),token.ThrowIfCancellationRequested,options.BudgetMs));
        }catch(Exception e) when(e is IOException or InvalidDataException or UnauthorizedAccessException or ArgumentException or
            InvalidOperationException or TimeoutException or OperationCanceledException){
            fields["completed"]=false;
            fields["cancelled"]=e is OperationCanceledException||Equals(fields["cancelled"],true);
            fields["stop_reason"]??=e is OperationCanceledException?"CANCELLED":e.GetType().Name;
            fields["transport_error"]=e.GetType().Name;
        }
        fields["finished_at_utc"]=DateTimeOffset.UtcNow;
        using(var writer=new StreamWriter(file,new System.Text.UTF8Encoding(false),leaveOpen:true)){
            writer.WriteLine(JsonSerializer.Serialize(fields,ElmJson));
            writer.Flush();
        }
        file.Flush(true);
        return fields;
    }

    internal static int RunElm(string[] args)
    {
        using var cancellation=new CancellationTokenSource();
        ConsoleCancelEventHandler cancel=(_,e)=>{e.Cancel=true;cancellation.Cancel();};
        Console.CancelKeyPress+=cancel;
        try{
            var options=ParseElm(args);
            var report=ExecuteElm(options,o=>ObdJ1979LegacyDiscovery.OpenElmSerial(
                o.Port,o.Protocol,o.Baud,o.Headered,()=>!cancellation.IsCancellationRequested),cancellation.Token);
            if(report.TryGetValue("responders",out var responders)){
                foreach(var row in JsonSerializer.SerializeToElement(responders,ElmJson).EnumerateArray())
                    Console.WriteLine($"{row.GetProperty("source").GetString()} [{row.GetProperty("status").GetString()}] {row.GetProperty("detail").GetString()}");
            }
            Console.WriteLine(JsonSerializer.Serialize(new{
                completed=report["completed"],stop_reason=report["stop_reason"],
                observed_protocol=report["observed_protocol"],
                steps=((System.Collections.IEnumerable)report["steps"]!).Cast<object>().Count()
            }));
            return Equals(report["completed"],true)?0:2;
        }catch(Exception e) when(e is ArgumentException or IOException or UnauthorizedAccessException){
            Console.Error.WriteLine("J1979 legacy: "+e.Message);return 2;
        }finally{Console.CancelKeyPress-=cancel;}
    }
}
