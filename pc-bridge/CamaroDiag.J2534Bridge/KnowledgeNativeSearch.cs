using System.Security.Cryptography;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Local documentary lookup only. A matching DTC is not a diagnosis or
/// a verified applicability decision. No provider, network or ECU action.</summary>
internal static class KnowledgeNativeSearch
{
    internal sealed record Source(string Id, string Url, string Locator);
    internal sealed record Hit(string Id, string Topic, string Summary, string[] SourceIds, Source[] Sources, string Scope, string Limitations, string ScopeStatus);
    internal sealed record Result(long Sequence, int Revision, string Code, IReadOnlyList<Hit> Hits, bool Truncated);

    private static string Text(JsonElement row, string name, int maximum)
    {
        if (!row.TryGetProperty(name, out var value) || value.ValueKind != JsonValueKind.String)
            throw new InvalidDataException("Invalid Knowledge entry.");
        string text = value.GetString() ?? "";
        if (string.IsNullOrWhiteSpace(text) || text.Length > maximum)
            throw new InvalidDataException("Invalid Knowledge text.");
        return text;
    }

    private static IEnumerable<string> Strings(JsonElement row, string name)
    {
        if (!row.TryGetProperty(name, out var value)) yield break;
        if (value.ValueKind != JsonValueKind.Array || value.GetArrayLength() > 128)
            throw new InvalidDataException("Invalid Knowledge list.");
        foreach (var item in value.EnumerateArray())
        {
            if (item.ValueKind != JsonValueKind.String) throw new InvalidDataException("Invalid Knowledge list element.");
            string s = item.GetString() ?? "";
            if (s.Length is < 1 or > 512) throw new InvalidDataException("Invalid Knowledge list text.");
            yield return s;
        }
    }

    private static string OptionalText(JsonElement row, string name, int maximum)
    {
        if (!row.TryGetProperty(name, out var value) || value.ValueKind == JsonValueKind.Null) return "";
        return Text(row, name, maximum);
    }

    private static Source Reference(JsonElement source, string id, string locator)
    {
        string url = Text(source, "url", 2048);
        if (!Uri.TryCreate(url, UriKind.Absolute, out var parsed) || parsed.Scheme != "https" ||
            string.IsNullOrEmpty(parsed.Host) || !string.IsNullOrEmpty(parsed.UserInfo))
            throw new InvalidDataException("Invalid Knowledge source URL.");
        return new(id, url, locator.Length == 0 ? OptionalText(source, "locator", 512) : locator);
    }

    private static string Scope(JsonElement row, bool legacy)
    {
        JsonElement scope = legacy ? row : row.GetProperty("scope");
        var parts = new List<string>();
        // Preserve the published constraints, never use them as a positive match.
        string[] fields = ["make", "model", "year", "year_from", "year_to", "year_min", "year_max",
            "engine", "engine_rpo_any", "market", "generation", "module", "transmission", "equipment",
            "rpo", "body_scope", "build_until", "applications", "applicable_makes", "applicability",
            "protocol_status", "symptom_bytes", "unverified_scope"];
        foreach (string field in fields)
        {
            if (!scope.TryGetProperty(field, out var value) || value.ValueKind == JsonValueKind.Null) continue;
            string label = value.ValueKind == JsonValueKind.String ? value.GetString() ?? "" : value.GetRawText();
            if (label.Length > 16384) throw new InvalidDataException("Knowledge scope exceeds limit.");
            if (!string.IsNullOrWhiteSpace(label)) parts.Add(field + ": " + label);
        }
        if (row.TryGetProperty("diagnostic_v2", out var structured) && structured.TryGetProperty("applicability", out var applicability))
        {
            string label = applicability.GetRawText();
            if (label.Length > 65536) throw new InvalidDataException("Knowledge applicability exceeds limit.");
            parts.Add("diagnostic_v2: " + label);
        }
        return string.Join(" · ", parts);
    }

    private static readonly HashSet<string> FuelTopics = new(StringComparer.OrdinalIgnoreCase)
    {
        "flexfuel", "pid:01:03", "pid:01:04", "pid:01:05", "pid:01:06", "pid:01:07",
        "pid:01:08", "pid:01:09", "pid:01:0c", "pid:01:51", "pid:01:52"
    };

    internal static Result Query(byte[] plain, KnowledgeNativeRelease.Head head, string code, bool french = true, KnowledgeNativeScope.Vehicle? vehicle = null)
    {
        vehicle?.Validate();
        code = code.Trim().ToUpperInvariant();
        bool fuel = FuelTopics.Contains(code);
        if (!fuel && !Regex.IsMatch(code, @"\A[PBCU][0-3][0-9A-F]{3}\z"))
            throw new ArgumentException("Expected a five-character DTC or documented FlexFuel/PID topic.");
        _ = KnowledgeNativeNetwork.Summarize(head, plain);
        using var document = JsonDocument.Parse(plain);
        var root = document.RootElement;
        var sources = new Dictionary<string, JsonElement>(StringComparer.Ordinal);
        foreach (var row in root.GetProperty("sources").EnumerateArray())
            if (!sources.TryAdd(Text(row, "id", 160), row)) throw new InvalidDataException("Duplicate source.");
        var ids = new HashSet<string>(StringComparer.Ordinal);
        var ranked = new List<(KnowledgeNativeScope.Rank Rank, Hit Hit)>();
        foreach (var row in root.GetProperty("entries").EnumerateArray())
        {
            string id = Text(row, "id", 160);
            if (!ids.Add(id)) throw new InvalidDataException("Duplicate entry.");
            if (!row.TryGetProperty("execution_authorized", out var execution) || execution.ValueKind != JsonValueKind.False)
                throw new InvalidDataException("Invalid documentary evidence.");
            if (row.TryGetProperty("vehicle_verified", out var verified) && verified.ValueKind != JsonValueKind.False)
                throw new InvalidDataException("Invalid vehicle evidence.");
            bool legacy = row.TryGetProperty("text", out _) || row.TryGetProperty("source_ids", out _);
            string[] matches = legacy ? Strings(row, "dtcs").Concat(Strings(row, "related_dtc")).ToArray() : Strings(row, "keywords").ToArray();
            if (fuel)
            {
                string topic = Text(row, "topic", 160);
                if (code == "FLEXFUEL" ? !FuelTopics.Contains(topic) : !string.Equals(topic,code,StringComparison.OrdinalIgnoreCase)) continue;
                if (legacy && Strings(row,"dtcs").Any()) continue;
                if (row.TryGetProperty("diagnostic_v2",out var normalized) &&
                    normalized.TryGetProperty("diagnostic",out var diag) &&
                    (diag.TryGetProperty("primary_dtc",out var primary)&&primary.ValueKind!=JsonValueKind.Null ||
                     diag.TryGetProperty("condition",out var condition)&&Strings(condition,"codes").Any())) continue;
            }
            else if (!matches.Contains(code, StringComparer.OrdinalIgnoreCase)) continue;
            if (row.TryGetProperty("evidence_status", out var evidence) && evidence.GetString() != "documented_reference")
                continue;
            var rank = KnowledgeNativeScope.Evaluate(row, legacy, vehicle, fuel ? "" : code);
            if (rank == KnowledgeNativeScope.Rank.Conflict) continue;
            var refs = legacy
                ? Strings(row, "source_ids").Select(sourceId => (Id: sourceId, Locator: "")).ToArray()
                : row.GetProperty("references").EnumerateArray().Select(r => (Id: Text(r, "source_id", 160), Locator: OptionalText(r, "locator", 512))).ToArray();
            if (refs.Length is < 1 or > 32 || refs.Any(r => !sources.ContainsKey(r.Id)))
                throw new InvalidDataException("Unknown source reference.");
            string summary = legacy ? Text(row, "text", 4096) : Text(row.GetProperty("summary"), french ? "fr" : "en", 4096);
            string limitations = legacy
                ? (french ? "Référence documentaire non vérifiée sur véhicule." : "Documentary reference, not vehicle-verified.")
                : Text(row.GetProperty("limitations"), french ? "fr" : "en", 4096);
            var linked = refs.Select(r => Reference(sources[r.Id], r.Id, r.Locator)).Distinct().ToArray();
            ranked.Add((rank, new(id, Text(row, "topic", 160), summary, linked.Select(r => r.Id).Distinct(StringComparer.Ordinal).ToArray(),
                linked, Scope(row, legacy), limitations, KnowledgeNativeScope.Label(rank))));
        }
        bool truncated = ranked.Count > 30;
        return new(head.Sequence, head.Revision, code, ranked.OrderBy(x => x.Rank).Take(30).Select(x=>x.Hit).ToArray(), truncated);
    }

    internal static Result QueryCache(string code, bool french = true, KnowledgeNativeScope.Vehicle? vehicle = null)
    {
        var package = KnowledgeNativeCache.Read() ?? throw new InvalidDataException("No local Knowledge cache.");
        byte[] plain = KnowledgeNativeCache.Open(package);
        try { return Query(plain, package.Head(), code, french, vehicle); }
        finally { CryptographicOperations.ZeroMemory(plain); }
    }

    internal static string Json(Result result) => JsonSerializer.Serialize(new
    {
        schema = "camarodiag-native-documentary-lookup-v1", sequence = result.Sequence, revision = result.Revision,
        code = result.Code, queryKind = FuelTopics.Contains(result.Code) ? "fuel_documentation" : "dtc", hits = result.Hits.Select(h => new { id = h.Id, topic = h.Topic, summary = h.Summary, sourceIds = h.SourceIds, sources = h.Sources.Select(r => new { id = r.Id, url = r.Url, locator = r.Locator }), scope = h.Scope, limitations = h.Limitations, scopeStatus = h.ScopeStatus }),
        truncated = result.Truncated, applicabilityVerified = false, diagnosisConfirmed = false, executionAuthorized = false
    });
}
