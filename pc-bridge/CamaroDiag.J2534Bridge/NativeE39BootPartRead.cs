namespace CamaroDiag.J2534Bridge;

// OEM local 1A C0, separately qualified from memory windows and generic UDS.
internal static class NativeE39BootPartRead
{
    internal const uint ReferencePart=12632286;
    internal static byte[] Request()=>[0x1A,0xC0];
    internal static bool Allows(ReadOnlySpan<byte> q)=>q.Length==2&&q[0]==0x1A&&q[1]==0xC0;
    internal sealed record Observation(string status,uint? partNumber=null,byte? negativeCode=null);
    internal static Observation Classify(ReadOnlySpan<byte> r)
    {
        if(r.Length==3&&r[0]==0x7F&&r[1]==0x1A&&r[2]!=0)
            return new(r[2]==0x78?"PENDING":"NEGATIVE",negativeCode:r[2]);
        if(r.Length==6&&r[0]==0x5A&&r[1]==0xC0)
        {
            uint part=System.Buffers.Binary.BinaryPrimitives.ReadUInt32BigEndian(r[2..]);
            if(part!=0&&part!=uint.MaxValue)return new("POSITIVE",part);
        }
        return new("MALFORMED");
    }
}
