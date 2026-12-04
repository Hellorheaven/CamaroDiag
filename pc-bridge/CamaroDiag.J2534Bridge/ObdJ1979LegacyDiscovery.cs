namespace CamaroDiag.J2534Bridge;

/// <summary>Observe emissions ECU response headers on one documented legacy
/// transport. This is a bounded discovery, not proof of the complete network.
/// Never select a source silently or infer a module from its numeric address.</summary>
internal static class ObdJ1979LegacyDiscovery
{
    internal sealed record Source(string ResponseSource, string Status, string? Detail,
        IReadOnlyList<ObdJ1979LegacyScan.Evidence> Records);
    internal sealed record Result(string RequestHex, string TxHex, IReadOnlyList<Source> Sources)
    {
        public bool HasVerifiedSource => Sources.Any(x => x.Status == "PASSED");
    }

    // ELM text frames include a link checksum, unlike J2534 packet payloads.
    // This native port deliberately does not change the existing J2534 route.
    internal sealed record ElmFrame(byte Source,string RawHex,byte[] Payload);
    internal sealed record ElmPid00Evidence(string Source,string Status,string? Detail,
        IReadOnlyList<int>? SupportedPids,bool? HasNextPage,IReadOnlyList<ElmFrame> Frames);

    internal static bool ValidElmSource(int source)=>source is >=1 and <=254 && source!=0xF1;

    internal static byte ElmChecksum(int protocol,ReadOnlySpan<byte> data)
    {
        if(protocol is <1 or >5)throw new ArgumentOutOfRangeException(nameof(protocol));
        int value=protocol<=2?255:0;
        foreach(byte b in data){
            if(protocol<=2){
                value^=b;
                for(int i=0;i<8;i++)value=((value<<1)^((value&128)!=0?0x1D:0))&255;
            }else value=(value+b)&255;
        }
        return (byte)(protocol<=2?value^255:value);
    }

    internal static IReadOnlyList<ElmFrame> DecodeElmFrames(int protocol,string command,string raw)
    {
        if(protocol is <1 or >5 || raw.Length>32768)
            throw new ArgumentException("Invalid legacy scope");
        static string Compact(string line)=>new string(line.Where(c=>!char.IsWhiteSpace(c))
            .Select(char.ToUpperInvariant).ToArray());
        string echo=Compact(command);
        var lines=raw.Split(new[]{'\r','\n','>'},StringSplitOptions.RemoveEmptyEntries)
            .Select(Compact).Where(x=>x.Length!=0&&x!=echo&&x!="SEARCHING...").ToArray();
        if(lines.Length==0||(lines.Length==1&&lines[0]=="NODATA"))return Array.Empty<ElmFrame>();
        if(lines.Length>128)throw new ArgumentException("Too many legacy frames");
        var result=new List<ElmFrame>(lines.Length);
        foreach(string line in lines){
            if(line.Length<10||line.Length>22||line.Length%2!=0)
                throw new ArgumentException("Invalid legacy frame width");
            var data=Convert.FromHexString(line);
            if(!ValidElmSource(data[2]))throw new ArgumentException("Invalid legacy response source");
            if(protocol>=4){
                if((data[0]&0xC0)!=0x80||data[1]!=0xF1||(data[0]&0x3F)!=data.Length-4)
                    throw new ArgumentException("Invalid addressed KWP response");
            }else if(data[0]!=(protocol==1?0x41:0x48)||data[1]!=0x6B)
                throw new ArgumentException("Unexpected legacy response header");
            if(ElmChecksum(protocol,data.AsSpan(0,data.Length-1))!=data[^1])
                throw new ArgumentException("Legacy checksum mismatch");
            result.Add(new(data[2],line,data[3..^1]));
        }
        return result.AsReadOnly();
    }

    internal static IReadOnlyList<ElmPid00Evidence> ClassifyElmPid00(IReadOnlyList<ElmFrame> frames)
    {
        if(frames.Count>128||frames.Any(f=>!ValidElmSource(f.Source)))
            throw new ArgumentException("Invalid legacy observations");
        return frames.GroupBy(f=>f.Source).OrderBy(g=>g.Key).Select(g=>{
            var rows=g.Select(f=>new ElmFrame(f.Source,f.RawHex,(byte[])f.Payload.Clone())).ToArray();
            var data=rows.Length==1?rows[0].Payload:null;
            string source=g.Key.ToString("X2");
            if(data is {Length:6}&&data[0]==0x41&&data[1]==0)
                return new ElmPid00Evidence(source,"PASSED",null,
                    Enumerable.Range(0,31).Where(i=>(data[2+i/8]&(0x80>>(i%8)))!=0)
                        .Select(i=>i+1).ToArray(),(data[^1]&1)!=0,rows);
            if(data is {Length:3}&&data[0]==0x7F&&data[1]==1&&data[2]!=0&&data[2]!=0x78)
                return new ElmPid00Evidence(source,"NOT_TESTED",$"NRC_{data[2]:X2}",null,null,rows);
            return new ElmPid00Evidence(source,"FAILED","AMBIGUOUS_OR_INVALID_PID00",null,null,rows);
        }).ToArray();
    }

    internal static Result Run(Func<byte[], int, ObdLegacyJ2534Transport.Exchange> exchange, Action requireActive,
        int timeoutMs = 1800)
    {
        if (timeoutMs is < 1 or > 4000) throw new ArgumentOutOfRangeException(nameof(timeoutMs));
        requireActive();
        var result = exchange([1, 0], timeoutMs);
        requireActive();
        var rows = result.Replies.GroupBy(x => x.Source).OrderBy(g => g.Key).Select(group =>
        {
            var evidence = group.Select(packet => new ObdJ1979LegacyScan.Evidence(packet.Source.ToString("X2"),
                packet.RawHex, Convert.ToHexString(packet.Payload), packet.Timestamp,
                packet.InFrameResponseHex)).ToArray();
            var payloads = group.Select(p => Convert.ToHexString(p.Payload)).Distinct().ToArray();
            var allPositive = group.All(packet => packet.Payload.Length == 6 &&
                packet.Payload[0] == 0x41 && packet.Payload[1] == 0);
            var uniquePositive = allPositive && payloads.Length == 1;
            var negative = group.All(packet => packet.Payload.Length == 3 &&
                packet.Payload[0] == 0x7F && packet.Payload[1] == 1 && packet.Payload[2] != 0);
            return new Source(group.Key.ToString("X2"), uniquePositive ? "PASSED" : negative ? "NOT_TESTED" : "FAILED",
                uniquePositive ? payloads[0][4..] : negative ? "NEGATIVE_RESPONSE" : "CONFLICTING_OR_MALFORMED_RESPONSE",
                evidence);
        }).ToArray();
        return new("0100", result.TxHex, rows);
    }
}
