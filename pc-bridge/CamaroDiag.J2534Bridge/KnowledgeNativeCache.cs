using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Same encrypted cache record as the internal Knowledge reference client.</summary>
internal static class KnowledgeNativeCache
{
    internal const int MaximumRecord = 24 * 1024 * 1024;
    internal sealed record Package(byte[] Manifest, byte[] Signature, byte[] Artifact)
    {
        internal KnowledgeNativeRelease.Head Head() => KnowledgeNativeRelease.VerifyManifest(Manifest, Encoding.UTF8.GetString(Signature));
    }
    private static string DirectoryPath => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "CamaroDiag", "Knowledge");
    private static string FilePath(string directory) => Path.Combine(directory, "knowledge-cache-v1.json");

    private static byte[] Decode(JsonElement root, string name, int maximum)
    {
        string encoded = root.GetProperty(name).GetString() ?? throw new InvalidDataException("Invalid cache.");
        if (encoded.Length == 0 || encoded.Length > 4 * ((maximum + 2) / 3)) throw new InvalidDataException("Invalid cache length.");
        byte[] bytes = Convert.FromBase64String(encoded);
        if (bytes.Length == 0 || bytes.Length > maximum || Convert.ToBase64String(bytes) != encoded) throw new InvalidDataException("Invalid cache encoding.");
        return bytes;
    }

    internal static Package? Read(string? directory = null)
    {
        string file = FilePath(directory ?? DirectoryPath);
        try
        {
            using var stream = new FileStream(file, FileMode.Open, FileAccess.Read, FileShare.Read | FileShare.Delete);
            if (stream.Length is <= 0 or > MaximumRecord) throw new InvalidDataException("Invalid cache size.");
            using var document = JsonDocument.Parse(stream);
            var root = document.RootElement;
            if (root.GetProperty("schema").GetString() != "camarodiag-desktop-cache-v1" ||
                root.EnumerateObject().Count() != 4) throw new InvalidDataException("Invalid cache format.");
            return new(Decode(root, "manifest", 65536), Decode(root, "signature", 256), Decode(root, "artifact", KnowledgeNativeRelease.MaximumCipher));
        }
        catch (FileNotFoundException) { return null; }
        catch (DirectoryNotFoundException) { return null; }
    }

    internal static byte[] Open(Package package, Func<string, byte[]>? resolve = null)
    {
        var head = package.Head();
        byte[] key = resolve is null ? KnowledgeBuildKey.Open(head.KeyId) : resolve(head.KeyId);
        try { return KnowledgeNativeRelease.Open(head, package.Artifact, key); }
        finally { CryptographicOperations.ZeroMemory(key); }
    }

    internal static void CheckProgress(KnowledgeNativeRelease.Head candidate, KnowledgeNativeRelease.Head previous)
    {
        if (candidate.Sequence < previous.Sequence ||
            candidate.Sequence == previous.Sequence && candidate.ManifestHash != previous.ManifestHash)
            throw new InvalidDataException("Knowledge version is older or conflicts with the cache.");
    }

    internal static KnowledgeNativeNetwork.CorpusInfo Install(Package package, string? directory = null, Func<string, byte[]>? resolve = null)
    {
        directory ??= DirectoryPath;
        Directory.CreateDirectory(directory);
        // FileShare.None releases automatically on process exit; keep the lock file.
        using var writer = new FileStream(Path.Combine(directory, "knowledge-cache-v1.lock"), FileMode.OpenOrCreate, FileAccess.ReadWrite, FileShare.None);
        var head = package.Head();
        var previous = Read(directory);
        if (previous != null) CheckProgress(head, previous.Head());
        byte[] plain = Open(package, resolve);
        KnowledgeNativeNetwork.CorpusInfo info;
        try { info = KnowledgeNativeNetwork.Summarize(head, plain); }
        finally { CryptographicOperations.ZeroMemory(plain); }
        string temp = Path.Combine(directory, ".knowledge-" + Guid.NewGuid().ToString("N") + ".tmp");
        try
        {
            using (var stream = new FileStream(temp, FileMode.CreateNew, FileAccess.Write, FileShare.None))
            {
                JsonSerializer.Serialize(stream, new { schema = "camarodiag-desktop-cache-v1",
                    manifest = Convert.ToBase64String(package.Manifest), signature = Convert.ToBase64String(package.Signature),
                    artifact = Convert.ToBase64String(package.Artifact) });
                if (stream.Length > MaximumRecord) throw new InvalidDataException("Encrypted cache exceeds maximum size.");
                stream.Flush(true);
            }
            File.Move(temp, FilePath(directory), true);
            return info;
        }
        finally { if (File.Exists(temp)) File.Delete(temp); }
    }

    internal static KnowledgeNativeNetwork.CorpusInfo Status()
    {
        var package = Read() ?? throw new InvalidDataException("No local Knowledge cache.");
        byte[] plain = Open(package);
        try { return KnowledgeNativeNetwork.Summarize(package.Head(), plain); }
        finally { CryptographicOperations.ZeroMemory(plain); }
    }
}
