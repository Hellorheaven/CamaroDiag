using System.Globalization;
using System.Text.Json;
using System.Text;
using System.Text.RegularExpressions;

namespace CamaroDiagConnectors.Windows;

/// <summary>Strict cross-host verification of the CL/1 scalar JSON contract.
/// Only engineering quantities may vary in their finite decimal representation.
/// No caller-supplied report is treated as an authority for ECU identity.</summary>
internal static class J1979PortableScalarVerification
{
    private static readonly HashSet<string> Continuous=new(StringComparer.Ordinal)
    {
        "number","minimum","maximum","mean","last_verified_value","mean_range"
    };
    private const int MaxNodes=2_000_000;
    private const int MaxBytes=64*1024*1024;

    internal static void Verify(ReadOnlyMemory<byte> expected,ReadOnlyMemory<byte> supplied)
    {
        if(expected.Length is <=0 or >MaxBytes||supplied.Length is <=0 or >MaxBytes)
            throw new InvalidDataException("Scalar JSON exceeds byte limit");
        var options=new JsonDocumentOptions{MaxDepth=64,AllowTrailingCommas=false,CommentHandling=JsonCommentHandling.Disallow};
        try
        {
            using var canonical=JsonDocument.Parse(expected,options);
            using var candidate=JsonDocument.Parse(supplied,options);
            int nodes=0;
            if(!Same(canonical.RootElement,candidate.RootElement,"",ref nodes))
                throw new InvalidDataException("Projection differs from independent CL/1 scalar replay");
        }
        catch(JsonException e){throw new InvalidDataException("Invalid scalar JSON",e);}
    }
    private const int MaxCsvBytes=40*1024*1024;
    private static readonly UTF8Encoding StrictUtf8=new(false,true);
    private static readonly Regex DecimalCell=new(@"\A-?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?\z",
        RegexOptions.CultureInvariant|RegexOptions.NonBacktracking);
    private static bool NextRow(string source,ref int position,out string row)
    {
        int end=source.IndexOf("\r\n",position,StringComparison.Ordinal);
        if(end<0){row="";return false;}
        row=source[position..end];position=end+2;return true;
    }
    private static string[] Cells(string line)
    {
        var fields=new string[13];int pos=0;
        for(int field=0;field<fields.Length;field++)
        {
            int begin=pos;
            if(pos<line.Length&&line[pos]=='"')
            {
                pos++;bool closed=false;
                while(pos<line.Length)
                {
                    char ch=line[pos++];
                    if(ch is '\r' or '\n' or '\0')throw new InvalidDataException("Invalid CSV cell");
                    if(ch!='"')continue;
                    if(pos<line.Length&&line[pos]=='"'){pos++;continue;}
                    closed=true;break;
                }
                if(!closed)throw new InvalidDataException("Unclosed CSV field");
            }
            else while(pos<line.Length&&line[pos]!=',')
            {
                if(line[pos++] is '"' or '\r' or '\n' or '\0')throw new InvalidDataException("Invalid CSV cell");
            }
            fields[field]=line[begin..pos];
            if(field+1==fields.Length)
            {
                if(pos!=line.Length)throw new InvalidDataException("Extra CSV fields");
            }
            else if(pos>=line.Length||line[pos++]!=',')throw new InvalidDataException("Missing CSV fields");
        }
        return fields;
    }
    private static bool NumericCell(string expected,string actual)
    {
        if(expected.Length==0)return actual.Length==0;
        return actual.Length is >0 and <=128&&DecimalCell.IsMatch(actual)&&
            double.TryParse(expected,NumberStyles.Float,CultureInfo.InvariantCulture,out double e)&&
            double.TryParse(actual,NumberStyles.Float,CultureInfo.InvariantCulture,out double a)&&
            double.IsFinite(e)&&double.IsFinite(a)&&!UnderflowedNonzero(actual,a)&&
            Math.Abs(e-a)<=Math.Max(1e-9,Math.Abs(e)*1e-9);
    }
    private static bool UnderflowedNonzero(string text,double parsed)
    {
        if(parsed!=0)return false;
        foreach(char c in text)
        {
            if(c is 'e' or 'E')break;
            if(c is >='1' and <='9')return true;
        }
        return false;
    }
    internal static void VerifyCsv(byte[] expected,byte[] supplied)
    {
        if(expected.Length is <=0 or >MaxCsvBytes||supplied.Length is <=0 or >MaxCsvBytes)
            throw new InvalidDataException("Scalar CSV exceeds byte limit");
        string canonical,candidate;
        try{canonical=StrictUtf8.GetString(expected);candidate=StrictUtf8.GetString(supplied);}
        catch(DecoderFallbackException e){throw new InvalidDataException("Invalid CSV UTF-8",e);}
        int a=0,b=0;
        if(!NextRow(canonical,ref a,out string header)||!NextRow(candidate,ref b,out string savedHeader)||header!=savedHeader)
            throw new InvalidDataException("Scalar CSV header differs");
        while(a<canonical.Length)
        {
            if(!NextRow(canonical,ref a,out string expectedRow)||!NextRow(candidate,ref b,out string suppliedRow))
                throw new InvalidDataException("Scalar CSV truncated");
            string[] wanted=Cells(expectedRow),actual=Cells(suppliedRow);
            for(int i=0;i<wanted.Length;i++)
                if(!(i==6?NumericCell(wanted[i],actual[i]):wanted[i]==actual[i]))
                    throw new InvalidDataException("Scalar CSV differs from independent CL/1 replay");
        }
        if(b!=candidate.Length)throw new InvalidDataException("Extra CSV rows");
    }
    private static bool Same(JsonElement expected,JsonElement actual,string field,ref int nodes)
    {
        if(++nodes>MaxNodes)throw new InvalidDataException("Scalar JSON node limit");
        if(expected.ValueKind!=actual.ValueKind)return false;
        switch(expected.ValueKind)
        {
            case JsonValueKind.Object:
            {
                var fields=new Dictionary<string,JsonElement>(StringComparer.Ordinal);
                foreach(var p in actual.EnumerateObject())
                {
                    if(p.Name.Length>256||!fields.TryAdd(p.Name,p.Value))
                        throw new InvalidDataException("Repeated or oversized scalar JSON property");
                    if(fields.Count>128)throw new InvalidDataException("Scalar JSON object field limit");
                }
                int count=0;
                foreach(var p in expected.EnumerateObject())
                {
                    count++;
                    if(!fields.TryGetValue(p.Name,out var value)||!Same(p.Value,value,p.Name,ref nodes))return false;
                }
                return count==fields.Count;
            }
            case JsonValueKind.Array:
            {
                if(expected.GetArrayLength()!=actual.GetArrayLength())return false;
                var a=expected.EnumerateArray();var b=actual.EnumerateArray();
                while(a.MoveNext())
                    if(!b.MoveNext()||!Same(a.Current,b.Current,field,ref nodes))return false;
                return !b.MoveNext();
            }
            case JsonValueKind.Number:
            {
                var e=expected.GetRawText();var a=actual.GetRawText();
                if(e.Length>64||a.Length>64)return false;
                if(Continuous.Contains(field))
                {
                    if(!expected.TryGetDouble(out var x)||!actual.TryGetDouble(out var y)||
                        !double.IsFinite(x)||!double.IsFinite(y)||UnderflowedNonzero(a,y))return false;
                    return Math.Abs(x-y)<=Math.Max(1e-9,Math.Abs(x)*1e-9);
                }
                // Strict JSON integer representation, not a decimal or exponent
                // that happens to round to the same numerical identifier.
                return e==a&&long.TryParse(a,NumberStyles.AllowLeadingSign,CultureInfo.InvariantCulture,out _);
            }
            case JsonValueKind.String:return string.Equals(expected.GetString(),actual.GetString(),StringComparison.Ordinal);
            case JsonValueKind.True:case JsonValueKind.False:case JsonValueKind.Null:return true;
            default:return false;
        }
    }
}
