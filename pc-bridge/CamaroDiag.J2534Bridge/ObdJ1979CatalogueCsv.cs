using System.Globalization;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Exact, bounded engineering CSV with the Android column contract.
/// Never converts rationals or unsigned 64-bit counters to floating point.</summary>
internal static class ObdJ1979CatalogueCsv
{
    internal const int MaximumBytes=32*1024*1024;
    private const string Header="pid_hex,frame,step_index,cycle,elapsed_ms,source_status,response_hex,"+
        "projection_status,definition_reference,signal_name,unit,signal_reference,signal_status,raw,enumeration,numerator,denominator,"+
        "vin,transport,tx,rx,legacy_protocol,legacy_source,source_sha256,catalogue_sha256,reference_sha256,"+
        "source_completed,final_identity_verified,source_replay_verified,source_application_replay_verified,"+
        "native_capture_replayed,normative_compliance_verified,physical_vehicle_verified";
    private static void Check(bool value,string reason)
    {
        if(!value)throw new InvalidDataException(reason);
    }
    private static JsonElement Get(JsonElement node,string key)=>
        node.ValueKind==JsonValueKind.Object&&node.TryGetProperty(key,out var value)?value:default;
    private static string? Text(JsonElement value)=>value.ValueKind==JsonValueKind.String?value.GetString():null;
    private static string? Exact(JsonElement value,bool signed)
    {
        var s=Text(value);
        if(value.ValueKind is JsonValueKind.Undefined or JsonValueKind.Null)return null;
        if(s is null)throw new InvalidDataException("Exact integer must be a string");
        Check(s.Length<=256&&Regex.IsMatch(s,signed?@"\A-?(0|[1-9][0-9]*)\z":@"\A(0|[1-9][0-9]*)\z"),"Invalid exact integer");
        return s;
    }
    private static string Num(JsonElement v)=>v.ValueKind==JsonValueKind.Undefined||v.ValueKind==JsonValueKind.Null?
        "":v.GetInt32().ToString(CultureInfo.InvariantCulture);
    private static string Quote(string? s,bool safeText=false)
    {
        if(s is null)return "";
        bool dangerous=s.Length>0&&"\t\r\n".Contains(s[0])||
            s.TrimStart() is {Length:>0} trimmed&&"=+-@".Contains(trimmed[0]);
        if(safeText&&dangerous)s="'"+s;
        return "\""+s.Replace("\"","\"\"",StringComparison.Ordinal)+"\"";
    }
    internal static byte[] Encode(Dictionary<string,object?> projection)
    {
        using var document=JsonDocument.Parse(JsonSerializer.SerializeToUtf8Bytes(projection));
        var root=document.RootElement;
        Check(Get(root,"physical_vehicle_verified").ValueKind==JsonValueKind.False&&
            Get(root,"normative_compliance_verified").ValueKind==JsonValueKind.False,"Unsupported verification claim");
        var vin=Text(Get(root,"declared_vin"));
        Check(vin is not null&&Regex.IsMatch(vin,@"\A[A-HJ-NPR-Z0-9]{17}\z"),"Invalid independent VIN");
        var scope=Get(root,"channel");var transport=Text(Get(scope,"kind"));
        Check(transport is "can" or "legacy","Invalid channel scope");
        var source=Text(Get(root,"source_capture_sha256"))??Text(Get(root,"source_report_sha256"));
        var catalogue=Text(Get(root,"catalogue_sha256"));var reference=Text(Get(root,"reference_sha256"));
        foreach(var digest in new[]{source,catalogue,reference})
            Check(digest is not null&&Regex.IsMatch(digest,@"\A[0-9a-f]{64}\z"),"Missing projection digest");
        bool identity=Get(root,"final_identity_verified").ValueKind==JsonValueKind.True;
        using var output=new MemoryStream();
        void Line(string line)
        {
            var bytes=Encoding.UTF8.GetBytes(line+"\r\n");
            Check(bytes.Length<=MaximumBytes-output.Length,"Catalogue CSV byte limit");
            output.Write(bytes);
        }
        Line(Header);
        var rows=Get(root,"rows");
        Check(rows.ValueKind==JsonValueKind.Array&&rows.GetArrayLength()<=100000,"Catalogue row limit");
        string Flag(string name)=>Get(root,name).ValueKind==JsonValueKind.True?"true":"false";
        foreach(var row in rows.EnumerateArray())
        {
            int pid=Get(row,"pid").GetInt32();
            Check(pid is >=1 and <=255&&pid%32!=0,"Invalid projected PID");
            var signals=Get(row,"signals");
            Check(signals.ValueKind==JsonValueKind.Array&&signals.GetArrayLength()<=128&&
                (identity||signals.GetArrayLength()==0),"Unverified identity carries engineering signals");
            void Emit(JsonElement s)
            {
                var value=Get(s,"value");
                var numerator=Exact(Get(value,"numerator"),true);
                var denominator=Exact(Get(value,"denominator"),false);
                Check((numerator is null)==(denominator is null)&&denominator!="0","Invalid rational");
                string Label(JsonElement v)=>Quote(Text(v),true);
                string Row(string key)=>Label(Get(row,key));
                string Signal(string key)=>Label(Get(s,key));
                Line(string.Join(",",new[]{
                    pid.ToString("X2",CultureInfo.InvariantCulture),
                    Num(Get(row,"frame")),Num(Get(row,"step_index")),Num(Get(row,"cycle")),Num(Get(row,"elapsed_ms")),
                    Row("source_status"),Quote(Text(Get(row,"response_hex"))),Row("projection_status"),Row("reference"),
                    Signal("name"),Signal("unit"),Signal("reference"),Signal("status"),Quote(Exact(Get(s,"raw"),false)),
                    Signal("enumeration"),Quote(numerator),Quote(denominator),Quote(vin),Quote(transport!.ToUpperInvariant()),
                    Num(Get(scope,"tx")),Num(Get(scope,"rx")),Num(Get(scope,"protocol")),Num(Get(scope,"source")),
                    Quote(source),Quote(catalogue),Quote(reference),Flag("source_completed"),Flag("final_identity_verified"),
                    Flag("source_replay_verified"),Flag("source_application_replay_verified"),Flag("native_capture_replayed"),
                    "false","false"}));
            }
            if(signals.GetArrayLength()==0)Emit(default);
            else foreach(var signal in signals.EnumerateArray())Emit(signal);
        }
        return output.ToArray();
    }
}
