using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Org.BouncyCastle.Crypto.Parameters;
using Org.BouncyCastle.Crypto.Signers;
using ZstdSharp;

namespace CamaroDiag.J2534Bridge;

/// <summary>Native counterpart of the Android signed encrypted package reader.</summary>
internal static class KnowledgeNativeRelease
{
    internal const int MaximumCipher = 16 * 1024 * 1024;
    internal const int MaximumPlain = 32 * 1024 * 1024;
    private const string PublicKey = "MCowBQYDK2VwAyEA0aSwn2Hi2ukB2kWvivAzP/aBSLsROzbcwtYZEzuTOwY=";
    private static readonly string[] Fields = ("schema sequence release_tag published_at signing_key_id content_key_id corpus_schema corpus_revision compression cipher nonce plaintext_size_bytes compressed_size_bytes").Split(' ');
    internal sealed record Head(long Sequence, int Revision, string KeyId, string ManifestHash,
        string ArtifactHash, int ArtifactSize, int CompressedSize, int PlainSize, byte[] Nonce, byte[] Aad);

    private static void Require(bool value)
    {
        if (!value) throw new InvalidDataException("Invalid Knowledge release.");
    }

    private static string Text(JsonElement row, string key) =>
        row.GetProperty(key).GetString() ?? throw new InvalidDataException("Invalid Knowledge text.");
    private static long Number(JsonElement row, string key, long max)
    {
        long value = row.GetProperty(key).GetInt64();
        Require(value > 0 && value <= max);
        return value;
    }
    private static bool Hex(string value, int count) =>
        value.Length == count && value.All(c => c is >= 'a' and <= 'f' or >= '0' and <= '9');
    private static bool Token(string value) =>
        Regex.IsMatch(value, @"\A[A-Za-z0-9_.:+/=-]+\z");
    private static byte[] Base64(string text, int length)
    {
        Require(text.Length == 4 * ((length + 2) / 3));
        byte[] bytes = Convert.FromBase64String(text);
        Require(bytes.Length == length && Convert.ToBase64String(bytes) == text);
        return bytes;
    }
    private static string Hash(ReadOnlySpan<byte> bytes) =>
        Convert.ToHexString(SHA256.HashData(bytes)).ToLowerInvariant();

    internal static Head VerifyManifest(byte[] manifest, string signature)
    {
        Require(manifest.Length is > 0 and <= 65536);
        byte[] der = Convert.FromBase64String(PublicKey);
        var verifier = new Ed25519Signer();
        verifier.Init(false, new Ed25519PublicKeyParameters(der, der.Length - 32));
        verifier.BlockUpdate(manifest, 0, manifest.Length);
        Require(verifier.VerifySignature(Base64(signature.Trim(), 64)));
        using var doc = JsonDocument.Parse(manifest);
        var root = doc.RootElement;
        var artifact = root.GetProperty("artifact");
        Require(Text(root, "schema") == "camarodiag-knowledge-encrypted-manifest-v1" &&
            Text(root, "corpus_schema") == "camarodiag-knowledge-seed-v1" &&
            Text(root, "signing_key_id") == "seed-01" && Text(root, "cipher") == "aes-256-gcm" &&
            Text(root, "compression") == "zstd" && Text(artifact, "name") == "knowledge.enc");
        long sequence = Number(root, "sequence", 9007199254740991);
        int revision = (int)Number(root, "corpus_revision", int.MaxValue);
        int size = (int)Number(artifact, "size_bytes", MaximumCipher);
        int compressed = (int)Number(root, "compressed_size_bytes", MaximumCipher - 16);
        int plain = (int)Number(root, "plaintext_size_bytes", MaximumPlain);
        string id = Text(root, "content_key_id"), digest = Text(artifact, "sha256");
        Require(size == compressed + 16 && Hex(id, 32) && Hex(digest, 64));
        byte[] nonce = Base64(Text(root, "nonce"), 12);
        // Same ASCII-token JSON array used as AAD on Android and the publisher.
        string aad = "[" + string.Join(",", Fields.Select(field =>
        {
            var value = root.GetProperty(field);
            if (value.ValueKind == JsonValueKind.Number)
                return value.GetInt64().ToString(System.Globalization.CultureInfo.InvariantCulture);
            string token = value.GetString() ?? "";
            Require(Token(token));
            return "\"" + token + "\"";
        })) + "]";
        return new(sequence, revision, id, Hash(manifest), digest, size, compressed, plain, nonce, Encoding.UTF8.GetBytes(aad));
    }

    internal static byte[] Open(Head h, byte[] artifact, byte[] key)
    {
        Require(h.CompressedSize is > 0 and <= MaximumCipher - 16 &&
            h.PlainSize is > 0 and <= MaximumPlain && h.ArtifactSize == h.CompressedSize + 16 &&
            artifact.Length == h.ArtifactSize && key.Length == 32 && h.Nonce.Length == 12 &&
            Hash(artifact) == h.ArtifactHash);
        byte[] compressed = new byte[h.CompressedSize], plain = new byte[h.PlainSize];
        try
        {
            using (var cipher = new AesGcm(key, 16))
                cipher.Decrypt(h.Nonce, artifact.AsSpan(0, h.CompressedSize),
                    artifact.AsSpan(h.CompressedSize, 16), compressed, h.Aad);
            using var decoder = new Decompressor();
            Require(decoder.Unwrap(compressed.AsSpan(), plain.AsSpan()) == plain.Length);
            // Validate UTF-8 before parsing, including text outside selected fields.
            _ = new UTF8Encoding(false, true).GetCharCount(plain);
            using var doc = JsonDocument.Parse(plain);
            Require(Text(doc.RootElement, "schema") == "camarodiag-knowledge-seed-v1" &&
                Number(doc.RootElement, "revision", int.MaxValue) == h.Revision);
            return plain;
        }
        catch { CryptographicOperations.ZeroMemory(plain); throw; }
        finally { CryptographicOperations.ZeroMemory(compressed); }
    }
}
