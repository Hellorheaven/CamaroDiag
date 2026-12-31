namespace CamaroDiag.J2534Bridge;

/// <summary>Legacy GM 23/63 qualification, never generic UDS ALFI or programming.</summary>
internal static class NativeE39CalibrationRead
{
    internal sealed record Field(int editorNumber, uint address, byte width);
    internal sealed record Observation(Field field, string status, uint? unsignedRaw = null,
        byte? negativeCode = null);
    internal static IReadOnlyList<Field> Fields { get; } = Array.AsReadOnly(new Field[] {
        new(201,0x48328,1), new(20220,0x48329,1), new(330,0x29B3E,1),
        new(3145,0x4831E,2), new(3146,0x4831C,2), new(3147,0x48310,4),
        new(3148,0x48314,4)
    });

    internal static byte[] Request(Field field)
    {
        if (!Fields.Contains(field)) throw new ArgumentException("Unknown E39 reference window.");
        return [0x23,(byte)(field.address>>24),(byte)(field.address>>16),
            (byte)(field.address>>8),(byte)field.address,0,field.width];
    }

    internal static bool Allows(byte[] request) =>
        request.Length==7 && Fields.Any(field=>request.AsSpan().SequenceEqual(Request(field)));

    internal static Observation Classify(Field field, byte[] response)
    {
        var request=Request(field);
        if(response.Length==3 && response[0]==0x7F && response[1]==0x23 && response[2]!=0)
            return new(field,response[2]==0x78?"PENDING":"NEGATIVE",negativeCode:response[2]);
        if(response.Length!=5+field.width || response[0]!=0x63 ||
            !response.AsSpan(1,4).SequenceEqual(request.AsSpan(1,4)))
            return new(field,"MALFORMED");
        uint raw=0;
        foreach(byte b in response.AsSpan(5)) raw=(raw<<8)|b;
        return new(field,"POSITIVE",raw);
    }
}
