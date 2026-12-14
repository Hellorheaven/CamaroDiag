using System.Security.Cryptography;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Local documentary lookup only. A matching DTC is not a diagnosis or
/// a verified applicability decision. No provider, network or ECU action.</summary>
internal static class KnowledgeNativeSearch
{
    internal sealed record Hit(string Id, string Topic, string Summary, string[] SourceIds);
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

    internal static Result Query(byte[] plain, KnowledgeNativeRelease.Head head, string code, bool french = true)
    {
        code = code.Trim().ToUpperInvariant();
        if (!Regex.IsMatch(code, @"\A[PBCU][0-3][0-9A-F]{3}\z"))
            throw new ArgumentException("Expected a five-character DTC, for example P0300.");
        _ = KnowledgeNativeNetwork.Summarize(head, plain);
        using var document = JsonDocument.Parse(plain);
        var root = document.RootElement;
        var sourceIds = new HashSet<string>(StringComparer.Ordinal);
        foreach (var row in root.GetProperty("sources").EnumerateArray())
            if (!sourceIds.Add(Text(row, "id", 160))) throw new InvalidDataException("Duplicate source.");
        var ids = new HashSet<string>(StringComparer.Ordinal);
        var hits = new List<Hit>();
        bool truncated = false;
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
            if (!matches.Contains(code, StringComparer.OrdinalIgnoreCase)) continue;
            if (row.TryGetProperty("evidence_status", out var evidence) && evidence.GetString() != "documented_reference")
                continue;
            string[] refs = legacy ? Strings(row, "source_ids").ToArray()
                : row.GetProperty("references").EnumerateArray().Select(r => Text(r, "source_id", 160)).ToArray();
            if (refs.Length is < 1 or > 32 || refs.Any(r => !sourceIds.Contains(r))) throw new InvalidDataException("Unknown source reference.");
            string summary = legacy ? Text(row, "text", 4096) : Text(row.GetProperty("summary"), french ? "fr" : "en", 4096);
            if (hits.Count >= 30) { truncated = true; continue; }
            hits.Add(new(id, Text(row, "topic", 160), summary, refs.Distinct(StringComparer.Ordinal).ToArray()));
        }
        return new(head.Sequence, head.Revision, code, hits, truncated);
    }

    internal static Result QueryCache(string code, bool french = true)
    {
        var package = KnowledgeNativeCache.Read() ?? throw new InvalidDataException("No local Knowledge cache.");
        byte[] plain = KnowledgeNativeCache.Open(package);
        try { return Query(plain, package.Head(), code, french); }
        finally { CryptographicOperations.ZeroMemory(plain); }
    }

    internal static string Json(Result result) => JsonSerializer.Serialize(new
    {
        schema = "camarodiag-native-documentary-lookup-v1", sequence = result.Sequence, revision = result.Revision,
        code = result.Code, hits = result.Hits.Select(h => new { id = h.Id, topic = h.Topic, summary = h.Summary, sourceIds = h.SourceIds }),
        truncated = result.Truncated, applicabilityVerified = false, diagnosisConfirmed = false, executionAuthorized = false
    });
}
