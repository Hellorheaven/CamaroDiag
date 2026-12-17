using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>Local byte comparison, shared by WinForms and CLI. Never sends ECU commands.</summary>
internal static class KnowledgeNativeComparison
{
    internal const int MaximumFileSize = 64 * 1024 * 1024;
    internal sealed record Result(long ReferenceSize, long CandidateSize, long Compared,
        long Changed, long ChangedRanges, long ReferenceOnly, long CandidateOnly)
    {
        internal bool Equal => ReferenceSize == CandidateSize && Changed == 0;
    }

    internal static Result Compare(ReadOnlySpan<byte> reference, ReadOnlySpan<byte> candidate)
    {
        int compared = Math.Min(reference.Length, candidate.Length);
        long changed = 0, ranges = 0;
        bool previous = false;
        for (int i = 0; i < compared; i++)
        {
            bool different = reference[i] != candidate[i];
            if (different) { changed++; if (!previous) ranges++; }
            previous = different;
        }
        return new(reference.Length, candidate.Length, compared, changed, ranges,
            reference.Length - compared, candidate.Length - compared);
    }

    private static byte[] Read(string path)
    {
        using var stream = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
        long size = stream.Length;
        if (size <= 0 || size > MaximumFileSize) throw new InvalidDataException("Invalid local image length.");
        byte[] bytes = new byte[(int)size];
        try
        {
            stream.ReadExactly(bytes);
            if (stream.ReadByte() != -1) throw new InvalidDataException("Local image changed during read.");
            return bytes;
        }
        catch { CryptographicOperations.ZeroMemory(bytes); throw; }
    }

    internal static Result CompareFiles(string reference, string candidate) => CompareFilesDetailed(reference, candidate).Binary;

    internal static (Result Binary, NativeFlexFuelAnchors.Report? FlexFuel) CompareFilesDetailed(string reference, string candidate)
    {
        byte[] a = Read(reference);
        try
        {
            byte[] b = Read(candidate);
            try { return (Compare(a, b), NativeFlexFuelAnchors.Compare(a, b)); }
            finally { CryptographicOperations.ZeroMemory(b); }
        }
        finally { CryptographicOperations.ZeroMemory(a); }
    }

    internal static string Json(Result r) => JsonSerializer.Serialize(new
    {
        schema = "camarodiag-native-knowledge-comparison-v1",
        referenceSize = r.ReferenceSize, candidateSize = r.CandidateSize, compared = r.Compared,
        changed = r.Changed, changedRanges = r.ChangedRanges, referenceOnly = r.ReferenceOnly,
        candidateOnly = r.CandidateOnly, equal = r.Equal, tableDefinitionsVerified = false,
        executionAuthorized = false
    });

    internal static int Run(string[] args)
    {
        try
        {
            if (args.Length == 3 && args[0] == "--knowledge-compare" &&
                !args[1].StartsWith('-') && !args[2].StartsWith('-'))
            {
                Console.WriteLine(Json(CompareFiles(args[1], args[2])));
                return 0;
            }
            if (args.Length == 1 && args[0] == "--knowledge-key-status")
            {
                if (KnowledgeBuildKey.Configured)
                    CryptographicOperations.ZeroMemory(KnowledgeBuildKey.Open(KnowledgeBuildKey.Id));
                Console.WriteLine(JsonSerializer.Serialize(new { configured = KnowledgeBuildKey.Configured }));
                return 0;
            }
            throw new ArgumentException("Usage: --knowledge-compare REFERENCE CANDIDATE | --knowledge-key-status");
        }
        catch (Exception error) when (error is IOException or InvalidDataException or ArgumentException or UnauthorizedAccessException or NotSupportedException or CryptographicException or FormatException)
        {
            Console.Error.WriteLine("Knowledge operation failed. Check local files or build configuration.");
            return 2;
        }
    }
}
