using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Offline, explicitly supplied documentary evidence. Never opens a
/// diagnostic adapter. Unknown inputs cannot authorize a physical routine.</summary>
internal static class ObdGmDpfWorksheetCli
{
    internal const string Command="--assess-j1979-gm-dpf";
    internal const int MaximumBytes=65536;
    private static void Fields(JsonElement e,params string[] allowed)
    {
        if(e.ValueKind!=JsonValueKind.Object)throw new InvalidDataException("Expected object.");
        var keys=new HashSet<string>(StringComparer.Ordinal);
        foreach(var p in e.EnumerateObject())
            if(!keys.Add(p.Name)||!allowed.Contains(p.Name,StringComparer.Ordinal))
                throw new InvalidDataException("Unknown or duplicate property.");
    }
    private static JsonElement? Get(JsonElement e,string key)=>
        e.TryGetProperty(key,out var v)&&v.ValueKind!=JsonValueKind.Null?v:null;
    private static bool? Flag(JsonElement e,string key)=>Get(e,key)?.GetBoolean();
    private static double? Number(JsonElement e,string key)
    {
        var value=Get(e,key)?.GetDouble();
        if(value is double d&&!double.IsFinite(d))throw new InvalidDataException("Nonfinite input.");
        return value;
    }
    private static string Text(JsonElement e,string key)
    {
        var value=Get(e,key)?.GetString()??throw new InvalidDataException("Missing text.");
        if(value.Length is <1 or >256||value.Any(char.IsControl))throw new InvalidDataException("Invalid text.");
        return value;
    }
    private static ObdGmDpfServicePreflight.CompletionSample? Sample(JsonElement? e)
    {
        if(e is not {} row)return null;
        Fields(row,"vin","ecu_identity","calibration_id","captured_at_ms","completed_regenerations");
        return new(Text(row,"vin"),Text(row,"ecu_identity"),Text(row,"calibration_id"),
            Get(row,"captured_at_ms")?.GetInt64()??throw new InvalidDataException("Missing timestamp."),
            Get(row,"completed_regenerations")?.GetInt64());
    }
    internal static string Evaluate(byte[] bytes)
    {
        if(bytes.Length is <1 or >MaximumBytes)throw new InvalidDataException("Invalid worksheet size.");
        using var doc=JsonDocument.Parse(bytes,new JsonDocumentOptions{MaxDepth=12});
        var root=doc.RootElement;
        Fields(root,"schema","profile","preflight","completion");
        if(Text(root,"schema")!="camarodiag-gm-dpf-worksheet-v1")
            throw new InvalidDataException("Unsupported worksheet schema.");
        var profile=Text(root,"profile");
        var e=Get(root,"preflight")??throw new InvalidDataException("Missing preflight.");
        if(profile==ObdChevroletCaptivaDpfPreflight.Profile){
            if(Get(root,"completion") is not null)throw new InvalidDataException("Captiva completion worksheet not supported.");
            Fields(e,"applicability_confirmed","diagnostic_system_checked","coolant_level_correct","dtc_check_clear","mechanical_condition_clear","dpf_no_soot_leak","workshop_safety","soot_mass_grams");
            var result=ObdChevroletCaptivaDpfPreflight.Assess(new(Flag(e,"applicability_confirmed")==true,
                Flag(e,"diagnostic_system_checked"),Flag(e,"coolant_level_correct"),Flag(e,"dtc_check_clear"),Flag(e,"mechanical_condition_clear"),Flag(e,"dpf_no_soot_leak"),Flag(e,"workshop_safety"),Number(e,"soot_mass_grams")));
            return JsonSerializer.Serialize(new{
                schema="camarodiag-gm-dpf-worksheet-assessment-v1",profile,
                source=ObdChevroletCaptivaDpfPreflight.Source,input_sha256=Convert.ToHexString(SHA256.HashData(bytes)).ToLowerInvariant(),
                verification_scope="DECLARED_DOCUMENTARY_EVIDENCE_ONLY",
                activation_authorized=false,mode08_binding_verified=false,physical_completion_verified=false,
                preflight=new{all_checks_satisfied=result.AllChecksSatisfied,diagnostic_checks_satisfied=result.DiagnosticChecksSatisfied,
                    checks=result.Checks.ToDictionary(x=>x.Key,x=>x.Value.ToString())},
                completion=(object?)null
            });
        }
        if(profile!=ObdGmDpfServicePreflight.Profile)throw new InvalidDataException("Unsupported worksheet profile.");
        Fields(e,"applicability_confirmed","active_dtcs","battery_volts","rpm","egt1_c","egt2_c","ect1_c",
            "pedals_released","parked_with_brake","fuel_percent","service_procedure_indicated",
            "workshop_safety_verified","fluid_levels_verified");
        string[]? dtcs=null;
        if(Get(e,"active_dtcs") is {} codes){
            if(codes.ValueKind!=JsonValueKind.Array||codes.GetArrayLength()>256)throw new InvalidDataException("Invalid DTC array.");
            dtcs=codes.EnumerateArray().Select(x=>x.GetString()??throw new InvalidDataException("Invalid DTC.")).ToArray();
            if(dtcs.Any(x=>!System.Text.RegularExpressions.Regex.IsMatch(x,@"\A[PCBU][0-3][0-9A-F]{3}\z"))||
                dtcs.Distinct(StringComparer.Ordinal).Count()!=dtcs.Length)throw new InvalidDataException("Invalid or duplicate DTC.");
        }
        var applicable=Flag(e,"applicability_confirmed")==true;
        var pre=ObdGmDpfServicePreflight.Assess(new(applicable,dtcs,Number(e,"battery_volts"),Number(e,"rpm"),
            Number(e,"egt1_c"),Number(e,"egt2_c"),Number(e,"ect1_c"),Flag(e,"pedals_released"),
            Flag(e,"parked_with_brake"),Number(e,"fuel_percent"),Flag(e,"service_procedure_indicated"),
            Flag(e,"workshop_safety_verified"),Flag(e,"fluid_levels_verified")));
        ObdGmDpfServicePreflight.CompletionAssessment? post=null;
        if(Get(root,"completion") is {} completion){
            Fields(completion,"before","after","procedure_completed","p2002_verification_passed","post_service_fluid_levels_verified",
                "regeneration_completed_at_ms","p2002_check_started_at_ms","ignition_off_at_ms","ignition_on_at_ms");
            var evidence=new ObdGmDpfServicePreflight.CompletionEvidence(Sample(Get(completion,"before")),Sample(Get(completion,"after")),
                Flag(completion,"procedure_completed"),Flag(completion,"p2002_verification_passed"),Flag(completion,"post_service_fluid_levels_verified"),
                Get(completion,"regeneration_completed_at_ms")?.GetInt64(),Get(completion,"p2002_check_started_at_ms")?.GetInt64(),
                Get(completion,"ignition_off_at_ms")?.GetInt64(),Get(completion,"ignition_on_at_ms")?.GetInt64());
            if(applicable)post=ObdGmDpfServicePreflight.AssessCompletion(evidence);
        }
        return JsonSerializer.Serialize(new{
            schema="camarodiag-gm-dpf-worksheet-assessment-v1",profile=ObdGmDpfServicePreflight.Profile,
            source=ObdGmDpfServicePreflight.Source,input_sha256=Convert.ToHexString(SHA256.HashData(bytes)).ToLowerInvariant(),
            verification_scope="DECLARED_DOCUMENTARY_EVIDENCE_ONLY",
            activation_authorized=false,mode08_binding_verified=false,physical_completion_verified=false,
            preflight=new{all_checks_satisfied=pre.AllChecksSatisfied,checks=pre.Checks.ToDictionary(x=>x.Key,x=>x.Value.ToString())},
            completion=post is null?null:new{counter_state=post.CounterState,documentary_checks_satisfied=post.DocumentaryChecksSatisfied,
                checks=post.Checks.ToDictionary(x=>x.Key,x=>x.Value.ToString())}
        });
    }
    internal static int Run(string[] args)
    {
        try{
            if(args.Length!=2||args[0]!=Command||string.IsNullOrWhiteSpace(args[1])||args[1].StartsWith("--"))
                throw new ArgumentException("Usage: "+Command+" WORKSHEET.json");
            using var stream=new FileStream(args[1],FileMode.Open,FileAccess.Read,FileShare.Read);
            if(stream.Length is <1 or >MaximumBytes)throw new InvalidDataException("Invalid worksheet size.");
            var bytes=new byte[(int)stream.Length];stream.ReadExactly(bytes);
            if(stream.ReadByte()!=-1)throw new InvalidDataException("Worksheet changed.");
            Console.WriteLine(Evaluate(bytes));return 0;
        }catch(Exception e){Console.Error.WriteLine("GM worksheet rejected: "+e.GetType().Name);return 2;}
    }
}
