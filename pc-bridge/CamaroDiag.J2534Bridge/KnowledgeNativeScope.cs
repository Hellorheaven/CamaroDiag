using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Conservative documentary scope ranking. This is not vehicle identity
/// evidence. Unsupported qualifiers stay unknown; conflicting rows are excluded.</summary>
internal static class KnowledgeNativeScope
{
    internal sealed record Vehicle(string Make, string Model, int Year, string Engine)
    {
        internal void Validate()
        {
            foreach (string value in new[] { Make, Model, Engine })
                if (value.Length > 96 || value.Any(char.IsControl) || value.Contains('@') ||
                    System.Text.RegularExpressions.Regex.IsMatch(value, @"\b[A-HJ-NPR-Z0-9]{17}\b", System.Text.RegularExpressions.RegexOptions.IgnoreCase))
                    throw new ArgumentException("Invalid technical vehicle descriptor.");
            if (string.IsNullOrWhiteSpace(Make) || string.IsNullOrWhiteSpace(Model) || Year is < 1886 or > 2100)
                throw new ArgumentException("Make, model and model year are required.");
        }
    }

    internal enum Rank { DocumentedScope, Unconfirmed, Conflict }
    internal static string Label(Rank rank) => rank switch
    {
        Rank.DocumentedScope => "documented_scope", Rank.Unconfirmed => "scope_unconfirmed", _ => "conflict"
    };
    private static bool Has(JsonElement row, string name) =>
        row.TryGetProperty(name, out var value) && value.ValueKind != JsonValueKind.Null &&
        !(value.ValueKind == JsonValueKind.Array && value.GetArrayLength() == 0) &&
        !(value.ValueKind == JsonValueKind.String && string.IsNullOrWhiteSpace(value.GetString()));
    private static string Get(JsonElement row, string name) => Has(row, name) ? row.GetProperty(name).GetString() ?? "" : "";
    private static bool Equal(string a,string b) => string.Equals(a.Trim(), b.Trim(), StringComparison.OrdinalIgnoreCase);
    private static bool Generic(string s) => new[] { "", "all", "all engines", "all documented", "unknown", "inconnu" }.Any(x=>Equal(x,s));
    private static Rank Worst(Rank a, Rank b) => (Rank)Math.Max((int)a,(int)b);
    private static Rank Field(string documented, string observed, bool mandatory = false)
    {
        if (Generic(documented)) return mandatory ? Rank.Unconfirmed : Rank.DocumentedScope;
        if (string.IsNullOrWhiteSpace(observed)) return Rank.Unconfirmed;
        return Equal(documented, observed) ? Rank.DocumentedScope : Rank.Conflict;
    }
    private static Rank Years(int? from,int? to,int year)
    {
        if (from is null || to is null) return Rank.Unconfirmed;
        if (from < 1886 || to > 2100 || from > to) throw new InvalidDataException("Invalid documentary years.");
        return year >= from && year <= to ? Rank.DocumentedScope : Rank.Conflict;
    }
    private static int? Year(JsonElement row,string key) => Has(row,key) ? row.GetProperty(key).GetInt32() : null;
    private static Rank Engine(JsonElement row,string list,string descriptor,string observed)
    {
        if (Has(row,list))
        {
            var values=row.GetProperty(list).EnumerateArray().Select(x=>x.GetString()??"").Where(x=>!Generic(x)).ToArray();
            if (values.Length == 0 || string.IsNullOrWhiteSpace(observed)) return Rank.Unconfirmed;
            return values.Any(x=>Equal(x,observed)) ? Rank.DocumentedScope : Rank.Unconfirmed;
        }
        return Generic(Get(row,descriptor)) ? Rank.Unconfirmed : Field(Get(row,descriptor),observed);
    }

    private static Rank Basic(JsonElement row, Vehicle v, bool legacy)
    {
        Rank rank=Worst(Field(Get(row,"make"),v.Make,true),Field(Get(row,"model"),v.Model,true));
        int? from=Year(row,"year_from"),to=Year(row,"year_to");
        if (Has(row,"year_min") || Has(row,"year_max"))
            rank=Worst(rank,Years(Year(row,"year_min"),Year(row,"year_max"),v.Year));
        if (Has(row,"year")) rank=Worst(rank,Years(Year(row,"year"),Year(row,"year"),v.Year));
        else if (from is not null || to is not null || !Has(row,"year_min")) rank=Worst(rank,Years(from,to,v.Year));
        rank=Worst(rank,Engine(row,"engine_rpo_any","engine",v.Engine));
        string[] known=["make","model","year","year_from","year_to","year_min","year_max","engine","engine_rpo_any"];
        if (legacy)
        {
            string[] unresolved=["market","module","transmission","generation","equipment","body_scope","build_until","applicability",
                "protocol_status","symptom_bytes","rpo","applications","applicable_makes"];
            if(unresolved.Any(k=>Has(row,k))) rank=Worst(rank,Rank.Unconfirmed);
        }
        else if(row.EnumerateObject().Any(p=>!known.Contains(p.Name)&&Has(row,p.Name))) rank=Worst(rank,Rank.Unconfirmed);
        return rank;
    }
    internal static Rank Evaluate(JsonElement row,bool legacy,Vehicle? vehicle,string code)
    {
        if(vehicle is null)return Rank.Unconfirmed;
        var scope=legacy?row:row.GetProperty("scope");
        Rank result=Basic(scope,vehicle,legacy);
        // Structured alternatives require a complete port of the reference
        // normalizer. Preserve them in display, but never upgrade such a row
        // by flattening or guessing its applicability.
        if(row.TryGetProperty("diagnostic_v2",out _) || Has(row,"applications"))result=Rank.Unconfirmed;
        if(Has(row,"minimum_matching_dtcs")&&row.GetProperty("minimum_matching_dtcs").GetInt32()>1)
            result=Worst(result,Rank.Unconfirmed);
        if(legacy&&(!Has(row,"dtcs")||!row.GetProperty("dtcs").EnumerateArray().Any(x=>Equal(x.GetString()??"",code))))
            result=Worst(result,Rank.Unconfirmed);
        return result;
    }
}
