using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

// Structural file observations only; never opens an ECU or builds a write plan.
// Mirrors E39FlexFuelBinaryEvidence.compareCrossOsAnchors on Android.
internal static class NativeFlexFuelAnchors
{
    internal const string Command = "--inspect-flexfuel-cross-os";
    internal const int Size = 0x300000, MissingPrefix = 160;
    internal sealed record Field(string key, int candidateFileOffset, int equalBytes, int length);
    internal sealed record Window(string region, int[] matchCounts, int? candidateWindowOffset,
        int? equalWindowBytes, int windowBytes, Field[] fields);
    internal sealed record Report(long candidateOs, bool referenceIsFirst, Window[] windows)
    {
        public string schema => "camarodiag-flexfuel-cross-os-anchors-v1";
        public int matchedFieldCount => windows.Sum(w => w.fields.Length);
        public bool semanticIdentityVerified => false;
        public bool obdIdentifierVerified => false;
        public bool executionAuthorized => false;
    }

    private static readonly (long Os, string Diag, string Engine)[] Signatures = [
        (12655008, "12655334", "12656648"), (12655008, "12655333", "12656646"),
        (12644447, "12654295", "12659865"), (12644447, "12663232", "12663230"),
        (12644447, "12654296", "12659866"), (12654753, "12661085", "12661080") ];
    private static readonly (string Key, int Start, int Length)[] Fields = [
        ("activation", 0x48328, 1), ("sensor", 0x48329, 1),
        ("diagnostic", 0x29B3E, 1), ("frequency", 0x4831E, 2),
        ("composition-threshold", 0x4831C, 2), ("delay-volume", 0x48310, 4),
        ("transition-volume", 0x48314, 4) ];
    private static int? Prefix(int size) => size == Size ? 0 : size == Size - MissingPrefix ? MissingPrefix : null;
    private static bool At(byte[] bytes, int offset, string value)
    {
        for (int i = 0; i < value.Length; ++i) if (bytes[offset + i] != value[i]) return false;
        return true;
    }
    private static bool IsReference(byte[] b, int p) =>
        At(b, 0x20010-p, "12639121") && At(b, 0x24010-p, "12649183") &&
        At(b, 0xCB010-p, "12648907") &&
        ((At(b, 0x27810-p, "12645286") && At(b, 0x28010-p, "12655337") && At(b, 0x38010-p, "12650588")) ||
         (At(b, 0x27810-p, "12639126") && At(b, 0x28010-p, "12649180") && At(b, 0x38010-p, "12650587")));

    internal static Report? Compare(byte[] first, byte[] second)
    {
        if (Prefix(first.Length) is not int fp || Prefix(second.Length) is not int sp) return null;
        bool firstRef = IsReference(first, fp), secondRef = IsReference(second, sp);
        if (firstRef == secondRef) return null;
        var a = firstRef ? first : second;
        var b = firstRef ? second : first;
        int rp = firstRef ? fp : sp, cp = firstRef ? sp : fp;
        var signature = Signatures.SingleOrDefault(s => At(b, 0xCB010-cp, s.Os.ToString(System.Globalization.CultureInfo.InvariantCulture)) &&
            At(b, 0x28010-cp, s.Diag) && At(b, 0x38010-cp, s.Engine));
        if (signature.Os == 0) return null;
        return new(signature.Os, firstRef, [
            Find("Engine", a,b,rp,cp,0x48310,26,0x38000,0x80000),
            Find("EngineDiag",a,b,rp,cp,0x29B3E,1,0x28000,0x38000) ]);
    }

    private static bool Informative(ReadOnlySpan<byte> bytes)
    {
        foreach (byte value in bytes) if (value != 0 && value != 255) return true;
        return false;
    }
    private static int EqualCount(ReadOnlySpan<byte> a, ReadOnlySpan<byte> b)
    {
        int count = 0;
        for (int i=0;i<a.Length;++i) if (a[i]==b[i]) ++count;
        return count;
    }
    private static Window Find(string region, byte[] a, byte[] b, int rp, int cp,
        int logicalStart, int length, int min, int max)
    {
        int start=logicalStart-rp;
        int[] counts = new int[3], offsets = new int[3];
        int[] widths = [16,32,64];
        for (int i=0;i<widths.Length;++i)
        {
            int flank=widths[i];
            var left=a.AsSpan(start-flank,flank);
            var right=a.AsSpan(start+length,flank);
            if (!Informative(left)||!Informative(right)) continue;
            for (int offset=min-cp+flank;offset<=max-cp-length-flank;++offset)
                if (left.SequenceEqual(b.AsSpan(offset-flank,flank)) &&
                    right.SequenceEqual(b.AsSpan(offset+length,flank)))
                { ++counts[i]; offsets[i]=offset; }
        }
        if (counts.Any(n=>n!=1)||offsets.Any(n=>n!=offsets[0]))
            return new(region,counts,null,null,length,[]);
        int matched=offsets[0];
        var fields = Fields.Where(f=>f.Start>=logicalStart && f.Start+f.Length<=logicalStart+length)
            .Select(f=>new Field(f.Key,matched+f.Start-logicalStart,
                EqualCount(a.AsSpan(f.Start-rp,f.Length),b.AsSpan(matched+f.Start-logicalStart,f.Length)),f.Length)).ToArray();
        return new(region,counts,matched,EqualCount(a.AsSpan(start,length),b.AsSpan(matched,length)),length,fields);
    }
    private static byte[] Read(FileStream stream)
    {
        if (stream.Length != Size && stream.Length != Size-MissingPrefix) throw new InvalidDataException("Unsupported image length.");
        byte[] bytes=new byte[(int)stream.Length];
        try { stream.ReadExactly(bytes); if(stream.ReadByte()!=-1) throw new InvalidDataException("Image changed."); return bytes; }
        catch { CryptographicOperations.ZeroMemory(bytes); throw; }
    }
    internal static int Run(string[] args)
    {
        if (args.Length!=3 || !args[0].Equals(Command,StringComparison.OrdinalIgnoreCase) ||
            args.Skip(1).Any(a=>string.IsNullOrWhiteSpace(a)||a.StartsWith('-')))
        { Console.Error.WriteLine("Usage: "+Command+" FIRST_BIN SECOND_BIN"); return 2; }
        try
        {
            using var sa=new FileStream(args[1],FileMode.Open,FileAccess.Read,FileShare.Read);
            using var sb=new FileStream(args[2],FileMode.Open,FileAccess.Read,FileShare.Read);
            var a=Read(sa);
            try
            {
                var b=Read(sb);
                try
                {
                    var r=Compare(a,b);
                    if(r is null) throw new InvalidDataException("No recognized cross-OS pair.");
                    Console.WriteLine(JsonSerializer.Serialize(r)); return 0;
                }
                finally { CryptographicOperations.ZeroMemory(b); }
            }
            finally { CryptographicOperations.ZeroMemory(a); }
        }
        catch(Exception e) when(e is IOException or InvalidDataException or ArgumentException or UnauthorizedAccessException or NotSupportedException)
        { Console.Error.WriteLine("Cross-OS comparison failed: unsupported or unreadable local inputs."); return 2; }
    }

    internal static void SelfTest()
    {
        var a=new byte[Size]; var b=new byte[Size];
        void Put(byte[] bytes,int offset,string text)=>System.Text.Encoding.ASCII.GetBytes(text).CopyTo(bytes,offset);
        Put(a,0x20010,"12639121");Put(a,0x24010,"12649183");Put(a,0x27810,"12645286");
        Put(a,0x28010,"12655337");Put(a,0x38010,"12650588");Put(a,0xCB010,"12648907");
        Put(b,0x28010,"12655334");Put(b,0x38010,"12656648");Put(b,0xCB010,"12655008");
        for(int i=1;i<=64;++i){a[0x48310-i]=(byte)(i+1);a[0x48310+26+i-1]=(byte)(i+101);}
        a.AsSpan(0x48310-64,154).CopyTo(b.AsSpan(0x49000-64,154));
        var r=Compare(b[MissingPrefix..],a);
        if(r is null||r.referenceIsFirst||r.candidateOs!=12655008||r.matchedFieldCount!=6||
            r.windows[0].candidateWindowOffset!=0x49000-MissingPrefix||r.windows[0].equalWindowBytes!=26||
            r.windows[1].candidateWindowOffset is not null||r.executionAuthorized)
            throw new InvalidOperationException("Cross-OS anchor fixture failed.");
        a.AsSpan(0x48310-64,154).CopyTo(b.AsSpan(0x4A000-64,154));
        if(Compare(a,b)?.matchedFieldCount!=0) throw new InvalidOperationException("Ambiguous anchors accepted.");
        Put(b,0x28010,"12655333");
        if(Compare(a,b) is not null) throw new InvalidOperationException("Mixed signatures accepted.");
    }
}
