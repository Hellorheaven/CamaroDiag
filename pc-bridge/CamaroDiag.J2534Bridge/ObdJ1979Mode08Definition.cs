namespace CamaroDiag.J2534Bridge;

/// <summary>J1979-DA OCT2011 Annex F table F1. No transport or authorization.</summary>
internal static class ObdJ1979Mode08Definition
{
    internal const string Reference = "SAE-J1979DA-2011-F1";
    internal static string? Key(byte tid) => tid switch
    {
        1 => "evap-leak-test-preparation",
        2 => "diesel-particulate-filter-regeneration-request",
        _ => null
    };
    internal sealed record Reply(string Outcome, string? Reason = null);
    // Input must be a correlated single-ECU payload. ACK never proves completion.
    internal static Reply Classify(byte tid,bool legacy,ReadOnlySpan<byte> payload)
    {
        Reply uncertain = new("UNCERTAIN","INVALID_OR_INCOMPLETE_RESPONSE");
        if(Key(tid) is null)return uncertain;
        if(payload.Length==3&&payload[0]==0x7F&&payload[1]==8&&payload[2]!=0&&payload[2]!=0x78)
            return new("REFUSED",$"NRC_{payload[2]:X2}");
        if(payload.Length!=(legacy?7:2)||payload[0]!=0x48||payload[1]!=tid)
            return uncertain;
        if(!legacy)return new("ACKNOWLEDGED");
        for(var i=3;i<7;i++)if(payload[i]!=0)return uncertain;
        return payload[2]==0?new("ACKNOWLEDGED"):new("REFUSED",$"LEGACY_DATA_A_{payload[2]:X2}");
    }
}
