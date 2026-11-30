using System.Net.Http;
using System.Runtime.InteropServices;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

internal static class WindowsDebugCatalog
{
    private const string Repo = "Hellorheaven/CamaroDiag";
    private const string Api = "https://api.github.com/repos/" + Repo;
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(20) };
    internal sealed record Pull(int Number, string Branch);
    internal sealed record Artifact(long Id, long RunId, string Sha, DateTimeOffset CreatedAt, DateTimeOffset ExpiresAt)
    {
        internal string BrowserUrl => "https://github.com/" + Repo + "/actions/runs/" + RunId + "/artifacts/" + Id;
    }

    private static async Task<JsonDocument> FetchJsonAsync(string endpoint)
    {
        using var request = new HttpRequestMessage(HttpMethod.Get, endpoint);
        request.Headers.TryAddWithoutValidation("User-Agent", "CamaroDiag-Windows-Debug");
        request.Headers.TryAddWithoutValidation("Accept", "application/vnd.github+json");
        using var response = await Http.SendAsync(request, HttpCompletionOption.ResponseHeadersRead);
        response.EnsureSuccessStatusCode();
        const int limit = 4 * 1024 * 1024;
        if (response.Content.Headers.ContentLength > limit) throw new InvalidDataException("Catalogue too large.");
        await using var remote = await response.Content.ReadAsStreamAsync();
        using var output = new MemoryStream();
        var buffer = new byte[32768];
        using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(20));
        while (true)
        {
            var n = await remote.ReadAsync(buffer.AsMemory(), timeout.Token);
            if (n == 0) break;
            if (output.Length + n > limit) throw new InvalidDataException("Catalogue too large.");
            output.Write(buffer, 0, n);
        }
        return JsonDocument.Parse(output.ToArray());
    }

    internal static Pull? SelectPull(JsonElement entries)
    {
        Pull? active = null;
        foreach (var item in entries.EnumerateArray())
        {
            if (!item.TryGetProperty("base", out var basePr) || basePr.GetProperty("ref").GetString() != "main" ||
                !item.TryGetProperty("head", out var head) || !head.TryGetProperty("repo", out var repo) ||
                repo.ValueKind != JsonValueKind.Object || repo.GetProperty("full_name").GetString() != Repo) continue;
            var number = item.GetProperty("number").GetInt32();
            var branch = head.GetProperty("ref").GetString();
            if (number <= 0 || string.IsNullOrWhiteSpace(branch)) continue;
            if (active is not null) throw new InvalidDataException("Multiple active CamaroDiag PRs.");
            active = new Pull(number, branch);
        }
        return active;
    }

    internal static Artifact? SelectArtifact(JsonElement entries, Pull pull, DateTimeOffset now, string architecture)
    {
        Artifact? best = null;
        if (architecture is not ("x64" or "x86")) return null;
        var pattern = new Regex("^CamaroDiag-J2534-Bridge-debug-" + architecture + "-pr-" + pull.Number + "-([0-9a-f]{40})$",
            RegexOptions.CultureInvariant);
        foreach (var item in entries.EnumerateArray())
        {
            var match = pattern.Match(item.GetProperty("name").GetString() ?? "");
            if (!match.Success || !item.TryGetProperty("workflow_run", out var run) ||
                run.ValueKind != JsonValueKind.Object || item.GetProperty("expired").GetBoolean() ||
                run.GetProperty("head_branch").GetString() != pull.Branch ||
                run.GetProperty("head_sha").GetString() != match.Groups[1].Value ||
                item.GetProperty("size_in_bytes").GetInt64() <= 0) continue;
            var id = item.GetProperty("id").GetInt64();
            var runId = run.GetProperty("id").GetInt64();
            if (id <= 0 || runId <= 0 ||
                !DateTimeOffset.TryParse(item.GetProperty("created_at").GetString(), out var created) ||
                !DateTimeOffset.TryParse(item.GetProperty("expires_at").GetString(), out var expires) ||
                expires <= now || created > now || expires <= created) continue;
            if (best is null || created > best.CreatedAt || (created == best.CreatedAt && id > best.Id))
                best = new Artifact(id, runId, match.Groups[1].Value, created, expires);
        }
        return best;
    }

    internal static async Task<Artifact?> FetchAsync()
    {
        // Match the running bridge architecture, not OS bitness: the driver
        // and bridge may deliberately be x86 on 64-bit Windows.
        var arch = RuntimeInformation.ProcessArchitecture switch
        {
            Architecture.X64 => "x64",
            Architecture.X86 => "x86",
            _ => null
        };
        if (arch is null) return null;
        using var pulls = await FetchJsonAsync(Api + "/pulls?state=open&per_page=100");
        var pull = SelectPull(pulls.RootElement);
        if (pulls.RootElement.GetArrayLength() >= 100)
            throw new InvalidDataException("Active pull request catalogue incomplete.");
        if (pull is null) return null;
        Artifact? best = null;
        bool complete = false;
        for (var page = 1; page <= 10; page++)
        {
            using var data = await FetchJsonAsync(Api + "/actions/artifacts?per_page=100&page=" + page);
            var entries = data.RootElement.GetProperty("artifacts");
            var selected = SelectArtifact(entries, pull, DateTimeOffset.UtcNow, arch);
            if (selected is not null && (best is null || selected.CreatedAt > best.CreatedAt ||
                (selected.CreatedAt == best.CreatedAt && selected.Id > best.Id))) best = selected;
            if (entries.GetArrayLength() < 100) { complete = true; break; }
        }
        if (best is null && !complete)
            throw new InvalidDataException("Debug catalogue scan incomplete; availability unknown.");
        return best;
    }
}
