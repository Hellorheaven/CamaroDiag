using System.Net;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Direct read-only GitHub transport. No credentials or keys leave the client.</summary>
internal static class KnowledgeNativeNetwork
{
    private const string Repository = "Hellorheaven/CamaroDiag-Knowledge";
    private static readonly HttpClient Client = new(new HttpClientHandler
    {
        AllowAutoRedirect = false,
        AutomaticDecompression = DecompressionMethods.None,
        UseCookies = false
    }) { Timeout = TimeSpan.FromSeconds(30) };

    internal sealed record CorpusInfo(long Sequence, int Revision, int Entries, int Sources);

    private static async Task<byte[]> GetAsync(string url, int maximum, CancellationToken cancellation)
    {
        using var budget = CancellationTokenSource.CreateLinkedTokenSource(cancellation);
        budget.CancelAfter(TimeSpan.FromSeconds(30));
        using var request = new HttpRequestMessage(HttpMethod.Get, url);
        request.Headers.UserAgent.ParseAdd("CamaroDiag-Knowledge");
        request.Headers.Accept.ParseAdd(url.StartsWith("https://api.github.com/", StringComparison.Ordinal)
            ? "application/vnd.github+json" : "application/octet-stream");
        using var response = await Client.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, budget.Token);
        if (response.StatusCode != HttpStatusCode.OK ||
            response.Content.Headers.ContentLength is long length && (length <= 0 || length > maximum))
            throw new InvalidDataException("Knowledge GitHub response unavailable.");
        using var stream = await response.Content.ReadAsStreamAsync(budget.Token);
        using var result = new MemoryStream();
        byte[] chunk = new byte[16384];
        while (true)
        {
            int read = await stream.ReadAsync(chunk.AsMemory(), budget.Token);
            if (read == 0) break;
            if (result.Length + read > maximum) throw new InvalidDataException("Knowledge download exceeds limit.");
            result.Write(chunk, 0, read);
        }
        if (result.Length == 0 || response.Content.Headers.ContentLength is long expected && result.Length != expected)
            throw new InvalidDataException("Incomplete Knowledge download.");
        return result.ToArray();
    }

    private static async Task<(KnowledgeNativeRelease.Head Head, string Root, byte[] Manifest, byte[] Signature)> ReadHeadAsync(CancellationToken cancellation)
    {
        byte[] reference = await GetAsync("https://api.github.com/repos/" + Repository + "/git/ref/heads/main", 65536, cancellation);
        using var json = JsonDocument.Parse(reference);
        var obj = json.RootElement.GetProperty("object");
        string commit = obj.GetProperty("sha").GetString() ?? "";
        if (obj.GetProperty("type").GetString() != "commit" || !Regex.IsMatch(commit, @"\A[a-f0-9]{40}\z"))
            throw new InvalidDataException("Invalid Knowledge Git commit.");
        string root = "https://raw.githubusercontent.com/" + Repository + "/" + commit + "/";
        byte[] manifest = await GetAsync(root + "manifest.json", 65536, cancellation);
        byte[] signature = await GetAsync(root + "manifest.sig", 256, cancellation);
        return (KnowledgeNativeRelease.VerifyManifest(manifest, Encoding.UTF8.GetString(signature)), root, manifest, signature);
    }

    internal static async Task<KnowledgeNativeRelease.Head> HeadAsync(CancellationToken cancellation = default) =>
        (await ReadHeadAsync(cancellation)).Head;

    internal static CorpusInfo Summarize(KnowledgeNativeRelease.Head head, byte[] plain)
    {
        using var corpus = JsonDocument.Parse(plain);
        if (corpus.RootElement.GetProperty("schema").GetString() != "camarodiag-knowledge-seed-v1" ||
            corpus.RootElement.GetProperty("revision").GetInt64() != head.Revision)
            throw new InvalidDataException("Knowledge schema or revision mismatch.");
        int entries = corpus.RootElement.GetProperty("entries").GetArrayLength();
        int sources = corpus.RootElement.GetProperty("sources").GetArrayLength();
        if (entries is < 1 or > 10000 || sources is < 1 or > 5000)
            throw new InvalidDataException("Invalid Knowledge corpus counts.");
        return new(head.Sequence, head.Revision, entries, sources);
    }

    private static async Task<KnowledgeNativeCache.Package> DownloadAsync(CancellationToken cancellation)
    {
        var (head, root, manifest, signature) = await ReadHeadAsync(cancellation);
        byte[] artifact = await GetAsync(root + "knowledge.enc", head.ArtifactSize, cancellation);
        return new(manifest, signature, artifact);
    }

    internal static async Task<CorpusInfo> InspectAsync(CancellationToken cancellation = default)
    {
        var package = await DownloadAsync(cancellation);
        byte[] plain = KnowledgeNativeCache.Open(package);
        try { return Summarize(package.Head(), plain); }
        finally { CryptographicOperations.ZeroMemory(plain); }
    }

    internal static async Task<CorpusInfo> SyncAsync(CancellationToken cancellation = default)
    {
        var package = await DownloadAsync(cancellation);
        cancellation.ThrowIfCancellationRequested();
        return await Task.Run(() =>
        {
            cancellation.ThrowIfCancellationRequested();
            return KnowledgeNativeCache.Install(package);
        }, cancellation);
    }

    internal static async Task<int> RunAsync(string[] args)
    {
        try
        {
            if (args.Length >= 1 && args[0] == "--knowledge-query")
            {
                bool french = args[^1] != "--en";
                int end = args.Length - (french ? 0 : 1);
                KnowledgeNativeScope.Vehicle? vehicle = null;
                if (end == 7 && args[2] == "--vehicle" &&
                    int.TryParse(args[5], System.Globalization.NumberStyles.None, System.Globalization.CultureInfo.InvariantCulture, out int year))
                    vehicle = new(args[3], args[4], year, args[6] == "-" ? "" : args[6]);
                else if (end != 2)
                    throw new ArgumentException("Usage: --knowledge-query DTC [--vehicle MAKE MODEL YEAR ENGINE] [--en]");
                Console.WriteLine(KnowledgeNativeSearch.Json(KnowledgeNativeSearch.QueryCache(args[1], french, vehicle)));
                return 0;
            }
            if (args.Length != 1) throw new ArgumentException("Usage: --knowledge-head | --knowledge-inspect | --knowledge-sync | --knowledge-status");
            if (args[0] == "--knowledge-head")
            {
                var h = await HeadAsync();
                Console.WriteLine(JsonSerializer.Serialize(new { schema = "camarodiag-knowledge-head-v1", sequence = h.Sequence,
                    revision = h.Revision, signatureVerified = true, corpusInstalled = false }));
                return 0;
            }
            if (args[0] == "--knowledge-inspect")
            {
                var c = await InspectAsync();
                Console.WriteLine(JsonSerializer.Serialize(new { schema = "camarodiag-knowledge-inspection-v1",
                    sequence = c.Sequence, revision = c.Revision, entries = c.Entries, sources = c.Sources,
                    corpusDecoded = true, corpusInstalled = false }));
                return 0;
            }
            if (args[0] is "--knowledge-sync" or "--knowledge-status")
            {
                var c = args[0] == "--knowledge-sync" ? await SyncAsync() : KnowledgeNativeCache.Status();
                Console.WriteLine(JsonSerializer.Serialize(new { schema = "camarodiag-knowledge-inspection-v1",
                    sequence = c.Sequence, revision = c.Revision, entries = c.Entries, sources = c.Sources,
                    corpusDecoded = true, corpusInstalled = true }));
                return 0;
            }
            throw new ArgumentException("Unknown Knowledge command.");
        }
        catch (Exception ex) when (ex is IOException or InvalidDataException or HttpRequestException or
            OperationCanceledException or CryptographicException or JsonException or ArgumentException or
            InvalidOperationException or FormatException or KeyNotFoundException or ZstdSharp.ZstdException)
        {
            Console.Error.WriteLine("Knowledge inspection failed. Check connectivity, package and build configuration.");
            return 2;
        }
    }
}
