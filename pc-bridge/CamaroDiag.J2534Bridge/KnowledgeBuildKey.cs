using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Same build-only AES-GCM envelope as Android. No extra runtime.</summary>
internal static partial class KnowledgeBuildKey
{
#if !KNOWLEDGE_BUILD_KEY
    internal const string Id = "";
    internal const string Wrap = "";
    internal const string Envelope = "";
#endif
    internal static bool Configured => Id.Length == 32;

    internal static byte[] Open(string expectedId) => Open(expectedId, Id, Wrap, Envelope);

    internal static byte[] Open(string expectedId, string configuredId, string wrapping, string envelope)
    {
        if (!Regex.IsMatch(expectedId, @"\A[a-f0-9]{32}\z") || expectedId != configuredId)
            throw new InvalidDataException("Knowledge key not configured or release key changed.");
        byte[] wrap = Decode(wrapping, 32);
        try
        {
            byte[] sealedKey = Decode(envelope, 60);
            byte[] result = new byte[32];
            try
            {
                using var aes = new AesGcm(wrap, 16);
                aes.Decrypt(sealedKey.AsSpan(0, 12), sealedKey.AsSpan(12, 32),
                    sealedKey.AsSpan(44, 16), result, Encoding.UTF8.GetBytes(configuredId));
                return result;
            }
            catch { CryptographicOperations.ZeroMemory(result); throw; }
            finally { CryptographicOperations.ZeroMemory(sealedKey); }
        }
        finally { CryptographicOperations.ZeroMemory(wrap); }
    }

    private static byte[] Decode(string value, int size)
    {
        if (value.Length != 4 * ((size + 2) / 3)) throw new InvalidDataException("Invalid build envelope.");
        byte[] bytes = Convert.FromBase64String(value);
        if (bytes.Length == size && Convert.ToBase64String(bytes) == value) return bytes;
        CryptographicOperations.ZeroMemory(bytes);
        throw new InvalidDataException("Invalid build envelope.");
    }
}
