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

    internal sealed record ElmDiscoveryEvidence(int ExpectedProtocol,int? ObservedProtocol,
        string ProtocolName,bool Completed,string? StopReason,string? RawResponse,
        IReadOnlyList<ElmFrame> Frames,IReadOnlyList<ElmPid00Evidence> Responders,
        string StepStatus,long DurationMs)
    {
        public string Scope=>"FUNCTIONAL_DISCOVERY";
        public bool Cancelled=>StopReason=="CANCELLED";
        public bool WholeVehicleCoverageVerified=>false;
        public string? ObservedVin=>null;
        public string RequestHex=>"0100";
        public IReadOnlyList<string> NotExecuted=>Array.AsReadOnly(new[]{"MODE_04_CLEAR","MODE_08_CONTROL"});
    }

    // Port of the Python ELM discovery runner. No J2534 or serial device
    // is opened here; the platform supplies the transport callbacks.
    internal static ElmDiscoveryEvidence DiscoverElm(int protocol,Func<string,int,string> exchange,
        Func<int?> protocolCheck,int budgetMs=15000,Func<long>? clock=null,Func<bool>? current=null)
    {
        if(protocol is <1 or >5||budgetMs is <1 or >600000)
            throw new ArgumentOutOfRangeException(nameof(protocol));
        ArgumentNullException.ThrowIfNull(exchange);
        ArgumentNullException.ThrowIfNull(protocolCheck);
        clock??=()=>Environment.TickCount64;
        current??=()=>true;
        string[] names=["SAE J1850 PWM","SAE J1850 VPW","ISO 9141-2",
            "ISO 14230-4 slow init","ISO 14230-4 fast init"];
        long start=clock();
        string? raw=null,stop=null;
        int? actual=null;
        IReadOnlyList<ElmFrame> frames=Array.Empty<ElmFrame>();
        IReadOnlyList<ElmPid00Evidence> responders=Array.Empty<ElmPid00Evidence>();
        string? Interrupted()=>!current()?"CANCELLED":clock()-start>=budgetMs?"BUDGET_EXHAUSTED":null;
        try{
            stop=Interrupted();
            if(stop is null){
                raw=exchange("0100",Math.Min(budgetMs,4000));
                stop=Interrupted();
                if(stop is null){
                    frames=DecodeElmFrames(protocol,"0100",raw);
                    if(frames.Count==0)stop="NO_RESPONSE";
                    else{
                        int? candidate=protocolCheck();
                        stop=Interrupted();
                        if(stop is null){
                            if(candidate!=protocol)stop="PROTOCOL_MISMATCH";
                            else{
                                actual=candidate;
                                responders=ClassifyElmPid00(frames);
                                if(!responders.Any(r=>r.Status=="PASSED"))stop="NO_VERIFIED_SOURCE";
                            }
                        }
                    }
                }
            }
        }catch(OperationCanceledException){stop="CANCELLED";}
        catch(Exception e) when(e is ArgumentException or FormatException){stop="INVALID_RESPONSE_OR_PROTOCOL";}
        catch(Exception e) when(e is IOException or InvalidOperationException or TimeoutException){stop="TRANSPORT_ERROR";}
        string status=stop switch{
            null=>"PASSED",
            "NO_RESPONSE" or "NO_VERIFIED_SOURCE" or "CANCELLED" or "BUDGET_EXHAUSTED"=>"NOT_TESTED",
            _=>"FAILED"
        };
        return new(protocol,actual,names[protocol-1],stop is null,stop,raw,frames,responders,
            status,Math.Max(0,clock()-start));
    }

    // Port of Python LegacyElmSerial. A platform-specific serial adapter
    // supplies the wire, including exclusive access and bounded I/O.
    internal interface IElmSerialWire : IDisposable
    {
        void ResetInput();
        int Write(byte[] bytes,int timeoutMs);
        int ReadByte(int timeoutMs); // -1: no byte before the bounded read returns
    }

    // Own an explicitly selected COM port using the same 8-N-1 defaults
    // as Python pyserial. Never reuse the binary Connectors USB link.
    private sealed class WindowsElmWire : IElmSerialWire
    {
        private readonly System.IO.Ports.SerialPort port;
        private readonly Func<bool> current;
        private bool closed;
        internal WindowsElmWire(string portName,int baud,Func<bool> current)
        {
            this.current=current;
            if(!System.Text.RegularExpressions.Regex.IsMatch(portName,
                @"\ACOM[1-9][0-9]{0,4}\z",System.Text.RegularExpressions.RegexOptions.IgnoreCase))
                throw new ArgumentException("Explicit Windows COM port required");
            if(!current())throw new OperationCanceledException("Legacy context ended");
            port=new System.IO.Ports.SerialPort(portName,baud,System.IO.Ports.Parity.None,8,
                System.IO.Ports.StopBits.One){
                Handshake=System.IO.Ports.Handshake.None,ReadTimeout=100,WriteTimeout=1000,
                DtrEnable=false,RtsEnable=false
            };
            try{port.Open();Active();}
            catch{port.Dispose();throw;}
        }
        private void Active()
        {
            ObjectDisposedException.ThrowIf(closed,this);
            if(!current())throw new OperationCanceledException("Legacy context ended");
            if(!port.IsOpen)throw new IOException("ELM COM port closed");
        }
        public void ResetInput(){Active();port.DiscardInBuffer();}
        public int Write(byte[] bytes,int timeoutMs)
        {
            Active();
            if(bytes.Length==0||timeoutMs is <1 or >1000)throw new ArgumentException("Invalid serial write");
            port.WriteTimeout=timeoutMs;
            try{port.Write(bytes,0,bytes.Length);}
            catch(TimeoutException e){throw new IOException("ELM COM write timeout",e);}
            Active();
            return bytes.Length;
        }
        public int ReadByte(int timeoutMs)
        {
            Active();
            if(timeoutMs is <1 or >100)throw new ArgumentException("Invalid serial read");
            port.ReadTimeout=timeoutMs;
            try{int b=port.ReadByte();Active();return b;}
            catch(TimeoutException){Active();return -1;}
        }
        public void Dispose()
        {
            if(closed)return;
            closed=true;
            port.Dispose();
        }
    }

    internal static ElmSerialSession OpenElmSerial(string port,int protocol,int baud,bool headered,
        Func<bool>? current=null)
    {
        if(protocol is <1 or >5||baud is not (9600 or 19200 or 38400 or 57600 or 115200 or 230400))
            throw new ArgumentException("Unsupported legacy protocol or serial baud");
        current??=()=>true;
        var wire=new WindowsElmWire(port,baud,current);
        try{return new ElmSerialSession(wire,protocol,baud,headered,current:current);}
        catch{wire.Dispose();throw;}
    }

    internal sealed class ElmSerialSession : IDisposable
    {
        private readonly IElmSerialWire wire;
        private readonly Func<long> clock;
        private readonly Func<bool> current;
        private bool used,ready,closed;
        public int Protocol {get;}
        public int Baud {get;}
        public bool Headered {get;}
        internal ElmSerialSession(IElmSerialWire wire,int protocol,int baud,bool headered=false,
            Func<long>? clock=null,Func<bool>? current=null)
        {
            ArgumentNullException.ThrowIfNull(wire);
            if(protocol is <1 or >5||baud is not (9600 or 19200 or 38400 or 57600 or 115200 or 230400))
                throw new ArgumentException("Unsupported legacy protocol or serial baud");
            this.wire=wire;Protocol=protocol;Baud=baud;Headered=headered;
            this.clock=clock??(()=>Environment.TickCount64);
            this.current=current??(()=>true);
        }
        private void Active()
        {
            ObjectDisposedException.ThrowIf(closed,this);
            if(!current())throw new OperationCanceledException("Legacy context ended");
        }
        private string Command(string request,int timeoutMs)
        {
            Active();
            if(request.Length is <1 or >32||request.Any(c=>c is not (>= 'A' and <= 'Z' or >= '0' and <= '9'))||
                timeoutMs is <1 or >4000)throw new ArgumentException("Invalid ELM command");
            long start=clock();
            int Remaining()
            {
                Active();
                long left=timeoutMs-(clock()-start);
                if(left<=0)throw new IOException("ELM prompt timeout");
                return (int)left;
            }
            try{
                var outgoing=System.Text.Encoding.ASCII.GetBytes(request+"\r");
                if(wire.Write(outgoing,Math.Min(Remaining(),1000))!=outgoing.Length)
                    throw new IOException("Incomplete ELM write");
                var response=new System.Text.StringBuilder();
                while(true){
                    int b=wire.ReadByte(Math.Min(Remaining(),100));
                    _=Remaining();
                    if(b==-1)continue;
                    if(b=='>')return response.ToString();
                    if((b<32||b>126)&&b is not (9 or 10 or 13))
                        throw new IOException("Non-ASCII ELM response");
                    if(response.Length>=32768)throw new IOException("ELM response exceeds bound");
                    response.Append((char)b);
                }
            }catch{ready=false;throw;}
        }
        private static string[] Lines(string raw,string echo)=>raw.Split(new[]{'\r','\n'},
            StringSplitOptions.RemoveEmptyEntries).Select(x=>x.Trim().ToUpperInvariant())
            .Where(x=>x.Length!=0&&x!=echo).ToArray();

        internal void Configure()
        {
            if(used||closed)throw new InvalidOperationException("ELM session cannot be reused");
            used=true;
            try{
                Active();wire.ResetInput();
                string banner=Command("ATZ",4000).ToUpperInvariant();
                if(!banner.Contains("ELM")&&!banner.Contains("STN")&&!banner.Contains("OBDLINK"))
                    throw new ArgumentException("Unrecognized ELM-compatible adapter reset");
                var config=new List<string>{"ATE0","ATL0","ATS1",Headered?"ATH1":"ATH0",$"ATSP{Protocol}"};
                if(Headered)config.Add("ATSH"+(Protocol switch{1=>"616AF1",4 or 5=>"C033F1",_=>"686AF1"}));
                foreach(string request in config)
                    if(!Lines(Command(request,2000),request).SequenceEqual(new[]{"OK"}))
                        throw new ArgumentException("Adapter rejected configuration: "+request);
                ready=true;
            }catch{
                try{Dispose();}catch(Exception){/* Preserve the original configuration failure. */}
                throw;
            }
        }

        internal string Exchange(string request,int timeoutMs)
        {
            if(!ready||timeoutMs is <1 or >4000||request.Length is <2 or >14||request.Length%2!=0||
                request.Any(c=>c is not (>= '0' and <= '9' or >= 'A' and <= 'F'))||
                !ObdLegacyJ2534Transport.AllowsRead(Convert.FromHexString(request)))
                throw new ArgumentException("Unsupported legacy read");
            return Command(request,timeoutMs);
        }
        internal int ObservedProtocol(int timeoutMs=2000)
        {
            if(!ready)throw new InvalidOperationException("No synchronized ELM session");
            if(timeoutMs is <1 or >2000)throw new ArgumentOutOfRangeException(nameof(timeoutMs));
            if(!Lines(Command("ATDPN",timeoutMs),"ATDPN").SequenceEqual(new[]{Protocol.ToString(
                System.Globalization.CultureInfo.InvariantCulture)})){
                ready=false;
                throw new ArgumentException("Adapter did not confirm the selected fixed protocol");
            }
            return Protocol;
        }
        public void Dispose()
        {
            if(closed)return;
            closed=true;ready=false;wire.Dispose();
        }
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
