using System.Security.Cryptography;

namespace CamaroDiag.J2534Bridge;

internal static class KnowledgeNativeSelfTests
{
    internal static void Run()
    {
        void Check(bool valid) { if (!valid) throw new InvalidOperationException("Native Knowledge self-test failed."); }
        const string wrap = "ICEiIyQlJicoKSorLC0uLzAxMjM0NTY3ODk6Ozw9Pj8=";
        const string envelope = "QEFCQ0RFRkdISUpLwlW/glRzwwxaO1ojiUdffQOfj5DhVbHJdueOG3z30R2UUK388oDUi61Tbp3Z2TqR";
        string id = new('a', 32);
        byte[] key = KnowledgeBuildKey.Open(id, id, wrap, envelope);
        try { Check(key.SequenceEqual(Enumerable.Range(0, 32).Select(x => (byte)x))); }
        finally { CryptographicOperations.ZeroMemory(key); }
        bool refused = false;
        try { _ = KnowledgeBuildKey.Open(new string('b', 32), id, wrap, envelope); }
        catch (InvalidDataException) { refused = true; }
        Check(refused);
        refused = false;
        try { _ = KnowledgeBuildKey.Open(id, id, wrap, envelope[..^1] + "A"); }
        catch (CryptographicException) { refused = true; }
        Check(refused);
        var comparison = KnowledgeNativeComparison.Compare([0,1,2,3,4,5], [0,9,8,3,7,5,6]);
        Check(comparison.Changed == 3 && comparison.ChangedRanges == 2 &&
            comparison.Compared == 6 && comparison.ReferenceOnly == 0 &&
            comparison.CandidateOnly == 1 && !comparison.Equal);
        Check(KnowledgeNativeComparison.Compare([1,2], [1,2]).Equal);
        Check(!KnowledgeNativeComparison.Compare([1,2], [1]).Equal);
        Check(KnowledgeNativeComparison.Run(["--knowledge-compare","--write","test"]) == 2);
    }
}
