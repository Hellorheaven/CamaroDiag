using System.Diagnostics;
using System.Text;
using System.Text.RegularExpressions;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;

/// <summary>Separate ISO 15031-5:2006 legacy emissions read campaign.
/// All records are correlated to one selected response header, not a
/// physically addressed request or a complete vehicle inventory.</summary>
internal static class ObdJ1979LegacyScan
{
    internal sealed record Evidence(string Source, string RawHex, string PayloadHex, uint Timestamp,
        string? InFrameResponseHex);
    internal sealed record Step(string RequestHex, string? TxHex, IReadOnlyList<Evidence> Responses,
        string Status, string? Detail, long DurationMs)
    {
        // ELM observations have checksums and no J2534 timestamps. Keep
        // their original representation separate from driver packet evidence.
        public string? RawElmResponse {get;init;}
        public IReadOnlyList<ObdJ1979LegacyDiscovery.ElmFrame>? ElmFrames {get;init;}
        internal string[] SelectedRecords(string source)
        {
            if(ElmFrames is {} frames)
                return frames.Where(f=>f.Source.ToString("X2")==source)
                    .Select(f=>Convert.ToHexString(f.Payload)).ToArray();
            // Preserve the original strict J2534 attribution rule.
            return Responses.All(f=>f.Source==source)?Responses.Select(f=>f.PayloadHex).ToArray():[];
        }
        internal string? SingleSelected(string source)
        {
            var rows=SelectedRecords(source);
            return rows.Length==1?rows[0]:null;
        }
    }
    internal sealed record Result(string? ObservedVin, string SelectedResponseSource,
        bool TransportObserved, bool Completed, string? StopReason, IReadOnlyList<Step> Steps,
        IReadOnlyList<string> NotExecuted, long DurationMs)
    {
        public string? DeclaredVin { get; init; }
        public int? ExpectedProtocol {get;init;}
        [System.Text.Json.Serialization.JsonIgnore]
        internal ObdLegacyJ2534Transport.Variant? DriverVariant {get;init;}
        public int? ObservedProtocol {get;init;}
        public IReadOnlyList<string> OtherSources {get;init;}=[];
        public bool PhysicalVehicleVerified=>false;
        public string ResponderAttribution=>"SELECTED_RESPONSE_HEADER";
        public IReadOnlyList<byte> AdvertisedControlTests=>Inventory.FirstOrDefault(x=>x.Mode==8)?.AdvertisedIds??[];
        // One selected response header only. Never infer physical addressing
        // or permission to send a control from a functional legacy scan.
        private string? VerifiedSelectedPdu(Step? row)
        {
            if(row is null||row.Status is not ("PASSED" or "RAW")||!TransportObserved)return null;
            var selected=row.SingleSelected(SelectedResponseSource);
            if(selected is null)return null;
            // Direct J2534 and ELM have different evidence formats.
            if(ExpectedProtocol is null){
                if(DriverVariant is not {} variant||row.ElmFrames is not null||row.RawElmResponse is not null||
                    row.Responses.Count!=1||row.TxHex is null||
                    !byte.TryParse(SelectedResponseSource,System.Globalization.NumberStyles.AllowHexSpecifier,
                        System.Globalization.CultureInfo.InvariantCulture,out byte source))return null;
                try{
                    var request=Convert.FromHexString(row.RequestHex);
                    if(Convert.ToHexString(ObdLegacyJ2534Transport.FrameRead(variant,request))!=row.TxHex)return null;
                    var record=row.Responses[0];
                    var packet=ObdLegacyJ2534Transport.Decode(variant,source,
                        new J2534StandardChannel.Frame(ObdLegacyJ2534Transport.Profile(variant).Id,0,
                            record.Timestamp,Convert.FromHexString(record.RawHex)));
                    return packet is not null&&Convert.ToHexString(packet.Payload)==selected?selected:null;
                }catch(Exception e) when(e is ArgumentException or FormatException or InvalidDataException){return null;}
            }
            if(ExpectedProtocol!=ObservedProtocol||row.ElmFrames is null||
                row.RawElmResponse is not {Length:>0 and <=32768} raw)return null;
            try{
                var decoded=ObdJ1979LegacyDiscovery.DecodeElmFrames(ExpectedProtocol.Value,row.RequestHex,raw)
                    .Where(frame=>frame.Source.ToString("X2")==SelectedResponseSource).ToArray();
                return decoded.Length==1&&Convert.ToHexString(decoded[0].Payload)==selected?selected:null;
            }catch(Exception e) when(e is ArgumentException or FormatException or InvalidDataException){return null;}
        }
        public IReadOnlyDictionary<int,string> Mode08Availability
        {
            get {
                var rows=Steps.Where(s=>s.RequestHex=="08000000000000").ToArray();
                var row=rows.Length==1?rows[0]:null;
                var verified=row?.Status=="PASSED"?VerifiedSelectedPdu(row):null;
                var events=ObdJ1979Mode08Definition.InventoryEvents(verified,verified is not null,legacy:true);
                return events.Where(ev=>ev.Tid is 2 or 3).ToDictionary(ev=>(int)ev.Tid,ev=>ev.Status switch {
                    ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED=>"ADVERTISED",
                    ObdJ1979Mode08Definition.TidStatus.UNSUPPORTED=>"NOT_ADVERTISED",
                    _=>"UNVERIFIED"
                });
            }
        }
        // Reconstruct the verified Mode 01 chain from the selected wire
        // records, not the cached aggregate inventory. Legacy application
        // PDUs are limited to seven bytes; long CAN-only records stay absent.
        private IReadOnlyList<ObdJ1979Mode08Definition.DpfObservation> Mode08Evidence()
        {
            var evidence=new List<ObdJ1979Mode08Definition.DpfObservation>();
            Step? Unique(string command){
                var rows=Steps.Where(s=>s.RequestHex==command).Take(2).ToArray();
                return rows.Length==1?rows[0]:null;
            }
            byte[]? Read(string command,bool inventory=false){
                var row=Unique(command);
                if(inventory&&row?.Status!="PASSED")return null;
                var raw=VerifiedSelectedPdu(row);
                if(raw is null||raw.Length is <2 or >14)return null;
                try{return Convert.FromHexString(raw);}catch(FormatException){return null;}
            }
            var control=Read("08000000000000",true);
            evidence.Add(new([8,0,0,0,0,0,0],control,control is not null));
            var advertised=new HashSet<byte>();
            for(int basis=0;basis<=0xe0;basis+=32){
                var page=Read($"01{basis:X2}",true);
                if(page is not {Length:6}||page[0]!=0x41||page[1]!=basis||
                    (basis==0xe0&&(page[5]&1)!=0))break;
                for(int bit=0;bit<31;bit++)
                    if((page[2+bit/8]&(0x80>>(bit%8)))!=0)advertised.Add((byte)(basis+bit+1));
                if((page[5]&1)==0)break;
            }
            foreach(byte pid in advertised.Where(p=>ObdJ1979Mode08Definition.IsDpfEvidencePid(p)||
                ObdJ1979Mode08Definition.IsInducementEvidencePid(p))){
                var pdu=Read($"01{pid:X2}");
                evidence.Add(new([1,pid],pdu,pdu is not null));
            }
            return evidence;
        }
        public ObdJ1979Mode08Definition.DpfAssessment DpfAssessment =>
            ObdJ1979Mode08Definition.AssessDpf(Mode08Evidence(),legacy:true);
        public ObdJ1979Mode08Definition.InducementAssessment InducementAssessment =>
            ObdJ1979Mode08Definition.AssessInducement(Mode08Evidence(),legacy:true);
        public bool Cancelled=>StopReason=="CANCELLED";
        public string VinMatch => DeclaredVin is null ? "NOT_REQUESTED" :
            ObservedVin is null ? "UNVERIFIED" : ObservedVin==DeclaredVin ? "MATCH" : "MISMATCH";
        public bool WholeVehicleCoverageVerified => false;
        public IReadOnlyList<InventorySummary> Inventory { get; init; }=[];
        public IReadOnlyList<DtcSummary> DtcModes { get; init; }=[];
        public IReadOnlyList<ObdJ1979PidValues.Value> Measurements { get; init; }=[];
        public IReadOnlyList<ObdJ1979MultiSignal.Record> MultiSignalRecords { get; init; }=[];
        public IReadOnlyList<ObdJ1979Status.Record> StatusRecords { get; init; }=[];
        public object OperatingContext => ObdJ1979OperatingContext.Evidence(ObdJ1979OperatingContext.Project(
            Steps.Select(s=>new ObdJ1979OperatingContext.Observation(s.RequestHex,
                s.SingleSelected(SelectedResponseSource),s.Status))));
        public ObdJ1979ScalingContext.Projection ContextualMeasurements => ObdJ1979ScalingContext.Project(
            Steps.Select(s=>new ObdJ1979ScalingContext.Observation(s.RequestHex,
                s.SingleSelected(SelectedResponseSource),s.Status)));
        public J1979CampaignSemantics.Readiness? Readiness { get; init; }
        public IReadOnlyList<Identification> IdentificationRecords { get; init; }=[];
        public IReadOnlyList<MonitorRecord> MonitorRecords { get; init; }=[];
        public IReadOnlyList<object> LegacyMonitorResults => ObdJ1979LegacyMonitorValues.Project(Steps,SelectedResponseSource)
            .Select(ObdJ1979LegacyMonitorValues.Evidence).ToArray();
        public FreezeTrigger? FreezeFrameTrigger { get; init; }
    }
    internal sealed record InventorySummary(byte Mode,byte? SensorMask,string State,int VerifiedPages,
        IReadOnlyList<byte> AdvertisedIds);
    internal sealed record DtcSummary(byte Mode,IReadOnlyList<string>? Codes,string? Status);
    internal sealed record Identification(byte InfoType,IReadOnlyList<string> Values,
        ObdJ1979ExtendedVehicleInfo.Record? Extended=null);
    internal sealed record MonitorRecord(byte Mode,byte TestId,byte? SensorMask,string EncodedDataHex,
        byte? ComponentAndLimitEncoded=null,ushort? ValueEncoded=null,ushort? LimitEncoded=null);
    internal sealed record FreezeTrigger(bool Present,string? Dtc);

    private sealed record ElmTransport(int Protocol,Func<string,int,string> Exchange,Func<int,int?> Confirm);
    internal static Result Run(byte source, Func<byte[], int, ObdLegacyJ2534Transport.Exchange> exchange,
        Action requireActive, TimeSpan budget, string? expectedVin=null,
        ObdLegacyJ2534Transport.Variant? driverVariant=null)
    {
        ArgumentNullException.ThrowIfNull(exchange);
        if(driverVariant.HasValue)_=ObdLegacyJ2534Transport.Profile(driverVariant.Value);
        return RunCore(source,exchange,null,requireActive,budget,expectedVin) with {DriverVariant=driverVariant};
    }

    // Native port of the Python selected-source ELM campaign, using the
    // existing C# diagnostic recipe and typed application decoders.
    internal static Result RunElmSelected(int protocol,byte source,Func<string,int,string> exchange,
        Func<int,int?> confirm,Action requireActive,TimeSpan budget,string? expectedVin=null)
    {
        if(protocol is <1 or >5)throw new ArgumentOutOfRangeException(nameof(protocol));
        ArgumentNullException.ThrowIfNull(exchange);
        ArgumentNullException.ThrowIfNull(confirm);
        return RunCore(source,null,new(protocol,exchange,confirm),requireActive,budget,expectedVin);
    }

    private static Result RunCore(byte source,Func<byte[],int,ObdLegacyJ2534Transport.Exchange>? exchange,
        ElmTransport? elm,Action requireActive,TimeSpan budget,string? expectedVin)
    {
        ArgumentNullException.ThrowIfNull(requireActive);
        if (source is 0 or 0xF1 or 0xFF || budget <= TimeSpan.Zero || budget > TimeSpan.FromMinutes(10))
            throw new ArgumentException("Invalid legacy campaign scope.");
        if(expectedVin is not null && !Regex.IsMatch(expectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z"))
            throw new ArgumentException("Invalid expected VIN.",nameof(expectedVin));
        var timer = Stopwatch.StartNew();
        var steps = new List<Step>();
        string? stop = null, vin = null;
        bool observed = false;
        int? observedProtocol=null;
        var otherSources=new SortedSet<byte>();
        int retained=0;
        var inventories=new List<InventorySummary>();
        var dtcs=new Dictionary<byte,string[]>();
        var measurements=new List<ObdJ1979PidValues.Value>();
        var multiSignals=new List<ObdJ1979MultiSignal.Record>();
        var statusRecords=new List<ObdJ1979Status.Record>();
        var identification=new List<Identification>();
        var monitors=new List<MonitorRecord>();
        J1979CampaignSemantics.Readiness? readiness=null;
        FreezeTrigger? freeze=null;
        Result Finish() => new(vin, source.ToString("X2"), observed, stop is null, stop,
            steps.ToArray(), ["MODE_04_CLEAR", "MODE_08_CONTROL"], timer.ElapsedMilliseconds)
        {
            DeclaredVin=expectedVin,ExpectedProtocol=elm?.Protocol,ObservedProtocol=observedProtocol,
            OtherSources=otherSources.Select(x=>x.ToString("X2")).ToArray(),Inventory=inventories.ToArray(),
            DtcModes=new byte[]{3,7,10}.Select(mode=>new DtcSummary(mode,dtcs.GetValueOrDefault(mode),
                steps.SingleOrDefault(x=>x.RequestHex==mode.ToString("X2"))?.Status)).ToArray(),
            Measurements=measurements.ToArray(),MultiSignalRecords=multiSignals.ToArray(),StatusRecords=statusRecords.ToArray(),Readiness=readiness,IdentificationRecords=identification.ToArray(),
            MonitorRecords=monitors.ToArray(),FreezeFrameTrigger=freeze
        };

        byte[][] Read(byte[] request, Func<byte[], bool> valid, bool single = false)
        {
            if (stop is not null) return [];
            try { requireActive(); }
            catch (OperationCanceledException) { stop = "CANCELLED"; return []; }
            if (!ObdLegacyJ2534Transport.AllowsRead(request))
                throw new InvalidOperationException("Non-read request in legacy campaign.");
            var remaining = budget - timer.Elapsed;
            if (remaining.TotalMilliseconds < (elm is null?100:1))
            {
                stop = "BUDGET_EXHAUSTED";
                return [];
            }
            var watch = Stopwatch.StartNew();
            ObdLegacyJ2534Transport.Exchange? result = null;
            Evidence[] evidence = [];
            string hex = Convert.ToHexString(request);
            string? raw=null;
            IReadOnlyList<ObdJ1979LegacyDiscovery.ElmFrame>? frames=null;
            void Add(Step step)=>steps.Add(elm is null?step:step with{RawElmResponse=raw,ElmFrames=frames??[]});
            try
            {
                byte[][] packets=[];
                if(elm is null){
                    result = exchange!(request, (int)Math.Min(1800, remaining.TotalMilliseconds));
                    requireActive();
                    evidence = result.Replies.Select(packet => new Evidence(packet.Source.ToString("X2"),
                        packet.RawHex, Convert.ToHexString(packet.Payload), packet.Timestamp,
                        packet.InFrameResponseHex)).ToArray();
                    packets=result.Replies.Select(p=>p.Payload).ToArray();
                }else{
                    raw=elm.Exchange(hex,(int)Math.Min(4000,remaining.TotalMilliseconds));
                    requireActive();
                    if(raw.Length>32768||raw.Length>8*1024*1024-retained){
                        raw=null;stop="RESPONSE_LIMIT";throw new InvalidDataException("ELM evidence limit");
                    }
                    retained+=raw.Length;
                    if(timer.Elapsed<budget){
                        frames=ObdJ1979LegacyDiscovery.DecodeElmFrames(elm.Protocol,hex,raw);
                        foreach(var frame in frames)if(frame.Source!=source)otherSources.Add(frame.Source);
                        packets=frames.Where(f=>f.Source==source).Select(f=>f.Payload).ToArray();
                    }
                }
                if(timer.Elapsed >= budget){
                    stop="BUDGET_EXHAUSTED";
                    Add(new(hex,result?.TxHex,evidence,"NOT_TESTED","LATE_RESPONSE",watch.ElapsedMilliseconds));
                    return [];
                }
                if (packets.Length == 0)
                {
                    Add(new(hex,result?.TxHex,evidence,"NOT_TESTED",elm is null?"NO_RESPONSE":"NO_SELECTED_RESPONSE",watch.ElapsedMilliseconds));
                    return [];
                }
                if (result is not null&&result.Replies.Any(p => p.Source != source)){
                    stop="RESPONSE_SOURCE_CHANGED";
                    throw new InvalidDataException("Response source changed.");
                }
                if ((elm is null||packets.Length==1)&&packets.All(p => p.Length == 3 && p[0] == 0x7F && p[1] == request[0] && p[2] is not (0 or 0x78)))
                {
                    Add(new(hex, result?.TxHex, evidence, "NOT_TESTED",
                        string.Join(",", packets.Select(p => $"NRC_{p[2]:X2}")), watch.ElapsedMilliseconds));
                    return [];
                }
                if (packets.Length > 128 || packets.Any(p => !valid(p)) || single && packets.Length != 1)
                    throw new InvalidDataException("Ambiguous or malformed legacy response.");
                Add(new(hex,result?.TxHex,evidence,"PASSED",null,watch.ElapsedMilliseconds));
                return packets;
            }
            catch (OperationCanceledException)
            {
                stop = "CANCELLED";
                Add(new(hex,result?.TxHex,evidence,"NOT_TESTED",stop,watch.ElapsedMilliseconds));
            }
            catch (TimeoutException)
            {
                Add(new(hex,result?.TxHex,evidence,"NOT_TESTED","TIMEOUT",watch.ElapsedMilliseconds));
            }
            catch (InvalidDataException error)
            {
                Add(new(hex,result?.TxHex,evidence,"FAILED",error.Message,watch.ElapsedMilliseconds));
            }
            catch(Exception error) when(elm is not null&&(error is ArgumentException or FormatException))
            {
                Add(new(hex,null,evidence,"FAILED",error.Message,watch.ElapsedMilliseconds));
            }
            catch (IOException error)
            {
                stop = "TRANSPORT_ERROR";
                Add(new(hex,result?.TxHex,evidence,"FAILED",error.GetType().Name,watch.ElapsedMilliseconds));
            }
            return [];
        }

        static bool Page(byte[] r, byte mode, int page, int offset, byte? filler) =>
            r.Length == offset + 4 && r[0] == mode + 0x40 && r[1] == page &&
            (!filler.HasValue || r[2] == filler.Value) &&
            (page != 0xE0 || (r[^1] & 1) == 0);

        SortedSet<byte> Inventory(byte mode, int offset, byte? filler, Func<byte, byte[]> request,
            byte[]? first = null)
        {
            var ids = new SortedSet<byte>();
            int pages=0;
            bool complete=false;
            for (int page = 0; page <= 0xE0 && stop is null; page += 32)
            {
                var rows = page == 0 && first is not null ? new byte[][] { first } :
                    Read(request((byte)page), r => Page(r, mode, page, offset, filler), single: true);
                if (rows.Length != 1) break;
                pages++;
                var data = rows[0];
                for (int bit = 0; bit < 31; bit++)
                    if ((data[offset + bit / 8] & (0x80 >> (bit % 8))) != 0)
                        ids.Add((byte)(page + bit + 1));
                if ((data[^1] & 1) == 0){complete=true;break;}
            }
            inventories.Add(new(mode,mode==5?filler:null,complete?"COMPLETE":pages>0?"PARTIAL":"UNAVAILABLE",
                pages,ids.ToArray()));
            return ids;
        }

        var initial = Read([1, 0], r => Page(r, 1, 0, 2, null), single: true);
        if (initial.Length != 1)
        {
            stop ??= "INITIAL_PID00_UNVERIFIED";
            return Finish();
        }
        if(elm is not null){
            try{
                requireActive();
                var left=budget-timer.Elapsed;
                if(left.TotalMilliseconds<1)stop="BUDGET_EXHAUSTED";
                else{
                    int? actual=elm.Confirm((int)Math.Min(2000,left.TotalMilliseconds));
                    requireActive();
                    if(timer.Elapsed>=budget)stop="BUDGET_EXHAUSTED";
                    else if(actual!=elm.Protocol)stop="PROTOCOL_MISMATCH";
                    else observedProtocol=actual;
                }
            }catch(OperationCanceledException){stop="CANCELLED";}
            catch(Exception e) when(e is IOException or ArgumentException or InvalidOperationException or TimeoutException){stop="PROTOCOL_UNVERIFIED";}
            if(stop is not null)return Finish();
        }
        observed = true;

        // Acquire identity early; the selected source, not arrival order
        // across multiple ECUs, binds the numbered fragments.
        var info = Inventory(9, 3, 1, page => [9, page]);
        var counts = new Dictionary<byte, byte>();
        foreach (byte type in info)
        {
            if (stop is not null) break;
            if (ObdJ1979ExtendedVehicleInfo.IsLegacyCount(type))
            {
                var rows = Read([9, type], r => r.Length == 3 && r[0] == 0x49 &&
                    r[1] == type && r[2] is > 0 and <= 128, single: true);
                if (rows.Length == 1) counts[type] = rows[0][2];
                continue;
            }
            var fragments = Read([9, type], r => r.Length == 7 && r[0] == 0x49 &&
                r[1] == type && r[2] > 0);
            if (fragments.Length == 0) continue;
            if (!counts.TryGetValue(ObdJ1979ExtendedVehicleInfo.CountType(type), out byte count) ||
                fragments.Length != count ||
                !fragments.Select(x => (int)x[2]).SequenceEqual(Enumerable.Range(1, count)))
            {
                steps[^1] = steps[^1] with { Status = "FAILED", Detail = "INCOMPLETE_OR_DUPLICATE_SEQUENCE" };
                continue;
            }
            if (type == 2)
            {
                var bytes = fragments.SelectMany(x => x.Skip(3)).ToArray();
                if (count == 5 && bytes.AsSpan(0, 3).SequenceEqual(new byte[3]))
                {
                    var candidate = Encoding.ASCII.GetString(bytes, 3, 17);
                    if (Regex.IsMatch(candidate, @"\A[A-HJ-NPR-Z0-9]{17}\z"))
                        vin = candidate;
                }
                if (vin is null)
                    steps[^1] = steps[^1] with { Status = "FAILED", Detail = "INVALID_VIN_RECORD" };
                else {
                    steps[^1] = steps[^1] with { Detail = vin };
                    identification.Add(new(2,[vin]));
                }
            }
            if (type == 4 && count % 4 != 0)
            {
                steps[^1] = steps[^1] with { Status = "FAILED", Detail = "INVALID_CALID_COUNT" };
                continue;
            }
            if (type == 4)
            {
                var bytes = fragments.SelectMany(x => x.Skip(3)).ToArray();
                var calibrationIds = bytes.Chunk(16).Select(x => Encoding.ASCII.GetString(x).TrimEnd(' ', '\0')).ToArray();
                // Four ordered legacy fragments of four data bytes are
                // required per 16-byte CALID. Never publish a partial final ID.
                if (count % 4 == 0 &&
                    bytes.All(x => x == 0 || x is >= 0x20 and <= 0x7E) &&
                    calibrationIds.All(x => x.Length > 0 && x.All(c => c is >= ' ' and <= '~')))
                {
                    steps[^1] = steps[^1] with { Detail = string.Join(",", calibrationIds) };
                    identification.Add(new(4,calibrationIds));
                }
                else steps[^1] = steps[^1] with { Status = "FAILED", Detail = "INVALID_CALID_RECORD" };
            }
            if (type == 6){
                var cvns=fragments.Select(x=>Convert.ToHexString(x.AsSpan(3))).ToArray();
                identification.Add(new(6,cvns));
                steps[^1]=steps[^1] with {Detail=string.Join(",",cvns)};
            }
            if(type==10||ObdJ1979ExtendedVehicleInfo.IsExtended(type)){
                try{
                    var extended=ObdJ1979ExtendedVehicleInfo.Legacy(type,count,fragments);
                    identification.Add(new(type,extended.Values,extended));
                    steps[^1]=steps[^1] with {Detail=ObdJ1979ExtendedVehicleInfo.Format(extended)};
                }catch(InvalidDataException){
                    steps[^1]=steps[^1] with {Status="FAILED",Detail="INVALID_EXTENDED_INFOTYPE"};
                }
            }else if(type is not (2 or 4 or 6))
                steps[^1]=steps[^1] with {Status="RAW",Detail="UNINTERPRETED_INFOTYPE"};
        }
        if(stop is null && expectedVin is not null && vin!=expectedVin){
            stop=vin is null?"VIN_UNVERIFIED":"VIN_MISMATCH";
            return Finish();
        }

        foreach (byte mode in new byte[] { 3, 7, 10 })
        {
            var rows = Read([mode], r => r.Length == 7 && r[0] == mode + 0x40);
            if (rows.Length > 0)
            {
                var codes = rows.SelectMany(r => ObdJ1979Dtc.DecodePairs(r.AsSpan(1)))
                    .Select(c => c.Display).Distinct().ToArray();
                dtcs[mode]=codes;
                steps[^1] = steps[^1] with { Detail = string.Join(",", codes) };
            }
        }

        static bool PidRecord(byte[] r, byte mode, byte pid)
        {
            int offset = mode == 2 ? 3 : 2;
            if (r.Length <= offset || r[0] != mode + 0x40 || r[1] != pid ||
                mode == 2 && r[2] != 0) return false;
            if(mode==2)return ObdJ1979PidValues.ValidFrozenWidth(pid,r.Length-offset);
            int? width = pid switch
            {
                1 => 4,
                0x13 or 0x1D => 1,
                2 when mode == 2 => 2,
                _ => ObdJ1979PidValues.DataLength(pid)
            };
            if(ObdJ1979OperatingContext.IsTrim(pid))return ObdJ1979OperatingContext.ValidTrim(pid,r.Length-offset);
            if(mode==1&&pid==1)return ObdJ1979OperatingContext.ValidReadiness(r.AsSpan(offset));
            if(mode==1&&pid==0x41)return ObdJ1979OperatingContext.DecodeCycle(r.AsSpan(offset).ToArray(),null) is not null;
            if(mode==1 && ObdJ1979ScalingContext.IsConfiguration(pid) &&
                !ObdJ1979ScalingContext.ValidConfiguration(pid,r.AsSpan(offset)))return false;
            if(mode==1 && ObdJ1979Status.Width(pid) is not null &&
                ObdJ1979Status.DecodeData(pid,r.AsSpan(offset)) is null)return false;
            if(mode==1 && ObdJ1979MultiSignal.Width(pid) is not null)
                return ObdJ1979MultiSignal.DecodeData(pid,r.AsSpan(offset)) is not null;
            return width is null || r.Length == offset + width.Value;
        }

        byte[][] ReadPid(byte mode,byte pid)
        {
            byte[] request=mode==2?[mode,pid,0]:[mode,pid];
            var rows=Read(request,r=>PidRecord(r,mode,pid),single:true);
            if(rows.Length!=1)return rows;
            if(ObdJ1979OperatingContext.IsTrim(pid)&&(pid>=0x55||rows[0].Length>(mode==2?4:3))){
                steps[^1]=steps[^1] with {Status="RAW",Detail="CONTEXTUAL_FUEL_TRIM"};
                return rows;
            }
            if(mode==1&&pid==0x41){
                steps[^1]=steps[^1] with {Status="RAW",Detail="CURRENT_MONITORING_CYCLE"};
                return rows;
            }
            var states=ObdJ1979Status.DecodeResponse(request,rows[0]);
            if(states is not null)statusRecords.Add(new(Convert.ToHexString(request),states));
            var multi=ObdJ1979MultiSignal.DecodeResponse(request,rows[0]);
            if(multi is not null){
                multiSignals.Add(new(Convert.ToHexString(request),multi));
                steps[^1]=steps[^1] with {Status="RAW",Detail=(states is null?"":ObdJ1979Status.Format(states)+"; ")+ObdJ1979MultiSignal.Format(multi)};
                return rows;
            }
            if(states is not null && pid is not (0x13 or 0x1D)){
                steps[^1]=steps[^1] with {Status="RAW",Detail=ObdJ1979Status.Format(states)};
                return rows;
            }
            var value=ObdJ1979PidValues.Decode(request,rows[0]);
            if(value is not null){
                measurements.Add(value);
                steps[^1]=steps[^1] with {Detail=FormattableString.Invariant(
                    $"{value.Name}={value.Number} {value.Unit}")};
            }else if(mode==1&&pid==1){
                readiness=J1979CampaignSemantics.DecodeObservation(request,rows[0])?.Readiness;
            }else if(pid is not (0x13 or 0x1D)){
                steps[^1]=steps[^1] with {Status="RAW",Detail="UNINTERPRETED_PID"};
            }
            return rows;
        }
        var sensors = new SortedSet<byte>();
        var pids = Inventory(1, 2, null, page => [1, page], initial[0]);
        foreach (byte pid in pids)
        {
            var rows = ReadPid(1,pid);
            if (rows.Length == 1 && pid is (0x13 or 0x1D))
                for (int bit = 0; bit < 8; bit++)
                    if ((rows[0][2] & (1 << bit)) != 0) sensors.Add((byte)(1 << bit));
        }
        var trigger = Read([2, 2, 0], r => PidRecord(r, 2, 2), single: true);
        if(trigger.Length==1){
            var present=trigger[0][3]!=0||trigger[0][4]!=0;
            freeze=new(present,present?ObdJ1979Dtc.DecodePairs(trigger[0].AsSpan(3)).Single().Display:null);
        }
        if(freeze is {Present:true})
            foreach(var pid in Inventory(2,3,0,page=>[2,page,0]).Where(p=>p!=2))
                ReadPid(2,pid);
        else inventories.Add(new(2,null,freeze is {Present:false}?"NOT_APPLICABLE":"UNAVAILABLE",0,[]));
        foreach (byte mask in sensors)
            foreach (byte tid in Inventory(5, 3, mask, page => [5, page, mask])){
                var rows=Read([5, tid, mask], r => r.Length == (tid is >= 1 and <= 4 ? 4 : 6) &&
                    r[0] == 0x45 && r[1] == tid && r[2] == mask);
                foreach(var row in rows)
                    monitors.Add(new(5,tid,mask,Convert.ToHexString(row.AsSpan(3))));
            }
        foreach (byte tid in Inventory(6, 3, 0xFF, page => [6, page])){
            var rows=Read([6, tid], r => r.Length == 7 && r[0] == 0x46 && r[1] == tid);
            foreach(var row in rows)
                monitors.Add(new(6,tid,null,Convert.ToHexString(row.AsSpan(2)),row[2],
                    System.Buffers.Binary.BinaryPrimitives.ReadUInt16BigEndian(row.AsSpan(3,2)),
                    System.Buffers.Binary.BinaryPrimitives.ReadUInt16BigEndian(row.AsSpan(5,2))));
        }
        _ = Inventory(8, 3, 0, page => [8, page, 0, 0, 0, 0, 0]);
        try { requireActive(); }
        catch (OperationCanceledException) { stop ??= "CANCELLED"; }
        return Finish();
    }

    internal sealed record AnonymousRecord<T>(string RequestHex,int ResponseIndex,T Value);
    internal sealed record AnonymousStep(string RequestHex,string? RawResponse,string Status,string? Detail,
        IReadOnlyList<string> RecordsHex,long DurationMs);
    internal sealed record AnonymousDtc(byte Mode,IReadOnlyList<IReadOnlyList<string>>? AnonymousRecords);
    internal sealed record AnonymousReport(int ExpectedProtocol,int? ObservedProtocol,string? AnonymousVinCandidate,
        bool Completed,string? StopReason,IReadOnlyList<AnonymousStep> Steps,IReadOnlyList<InventorySummary> Inventory,
        IReadOnlyList<AnonymousDtc> DtcModes,
        IReadOnlyList<AnonymousRecord<J1979CampaignSemantics.Measurement>> Measurements,
        IReadOnlyList<AnonymousRecord<ObdJ1979MultiSignal.Record>> MultiSignalRecords,
        IReadOnlyList<AnonymousRecord<ObdJ1979Status.Record>> StatusRecords,
        IReadOnlyList<AnonymousRecord<FreezeTrigger>>? FreezeTriggers,
        IReadOnlyList<AnonymousRecord<MonitorRecord>> MonitorRecords,
        IReadOnlyList<byte> AdvertisedControlTests,long DurationMs)
    {
        public string ResponderAttribution=>"ANONYMOUS";
        public string Scope=>"FUNCTIONAL_ANONYMOUS";
        public string? SelectedResponseSource=>null;
        public string? ObservedVin=>null;
        public J1979CampaignSemantics.Readiness? Readiness=>null;
        public bool WholeVehicleCoverageVerified=>false;
        public bool PhysicalVehicleVerified=>false;
        public string VinMatch=>"NOT_REQUESTED";
        public bool Cancelled=>StopReason=="CANCELLED";
        public IReadOnlyList<string> NotExecuted=>Array.AsReadOnly(new[]{"MODE_04_CLEAR","MODE_08_CONTROL"});
        public IReadOnlyList<ObdJ1979LegacyMonitorValues.Projected> LegacyMonitorResults
        {
            get{
                var results=new List<ObdJ1979LegacyMonitorValues.Projected>();
                foreach(var step in Steps){
                    if(step.Status!="PASSED"||step.RequestHex.Length is not (4 or 6))continue;
                    var request=Convert.FromHexString(step.RequestHex);
                    if(request[0] is not (5 or 6))continue;
                    var decoded=step.RecordsHex.Select(s=>ObdJ1979LegacyMonitorValues.Decode(request,Convert.FromHexString(s))).ToArray();
                    if(decoded.Any(r=>r is null))continue;
                    for(int i=0;i<decoded.Length;i++)results.Add(new(step.RequestHex,i,decoded[i]!));
                }
                return results.AsReadOnly();
            }
        }
    }

    // Python j1979_legacy.records: strip only an exact echo and the known
    // adapter status. A mixed error does not provide a partial record list.
    internal static IReadOnlyList<byte[]> AnonymousRecords(string command,string raw)
    {
        if(command.Length is <2 or >14||!Regex.IsMatch(command,@"\A(?:[0-9A-F]{2}){1,7}\z")||
            !ObdLegacyJ2534Transport.AllowsRead(Convert.FromHexString(command))||raw.Length>32768)
            throw new ArgumentException("Invalid anonymous legacy scope");
        var lines=raw.Split(new[]{'\r','\n','>'},StringSplitOptions.RemoveEmptyEntries)
            .Select(line=>new string(line.Where(c=>!char.IsWhiteSpace(c)).Select(char.ToUpperInvariant).ToArray()))
            .Where(line=>line.Length!=0&&line!=command&&line!="SEARCHING...").ToArray();
        if(lines.Length is <1 or >128)throw new ArgumentException("No or excessive legacy responses");
        if(lines.Any(line=>!Regex.IsMatch(line,@"\A(?:[0-9A-F]{2}){1,7}\z")))
            throw new ArgumentException("Malformed or unavailable legacy response");
        return lines.Select(Convert.FromHexString).ToArray();
    }

    // Native port of the anonymous Python ELM campaign, separate from
    // J2534 source-attributed traffic. This runner does not configure
    // hardware and never infers a source from the order of replies.
    internal static AnonymousReport RunAnonymous(int expectedProtocol,
        Func<string,int,string> exchange,Func<int,int?> protocolCheck,
        Action requireActive,int budgetMs=180000,Func<long>? clock=null)
    {
        if(expectedProtocol is <1 or >5||budgetMs is <1 or >600000)
            throw new ArgumentException("Invalid anonymous legacy campaign");
        ArgumentNullException.ThrowIfNull(exchange);
        ArgumentNullException.ThrowIfNull(protocolCheck);
        ArgumentNullException.ThrowIfNull(requireActive);
        clock??=()=>Environment.TickCount64;
        long start=clock();
        long Remaining()=>budgetMs-(clock()-start);
        var steps=new List<AnonymousStep>();
        var inventories=new List<InventorySummary>();
        var dtcs=new List<AnonymousDtc>();
        var measurements=new List<AnonymousRecord<J1979CampaignSemantics.Measurement>>();
        var multi=new List<AnonymousRecord<ObdJ1979MultiSignal.Record>>();
        var states=new List<AnonymousRecord<ObdJ1979Status.Record>>();
        var monitors=new List<AnonymousRecord<MonitorRecord>>();
        IReadOnlyList<AnonymousRecord<FreezeTrigger>>? freeze=null;
        string? stop=null,vin=null;
        int? protocol=null;
        static string Hex(params byte[] q)=>Convert.ToHexString(q);
        static ushort Word(byte[] row,int offset)=>(ushort)((row[offset]<<8)|row[offset+1]);
        static string Code(int value)=>$"{ "PCBU"[value>>14]}{(value>>12)&3:X}{value&0xFFF:X3}";
        static bool Echo(byte[] row,params byte[] prefix)=>row.AsSpan().StartsWith(prefix);
        byte[][] Read(string command,Func<byte[],bool> valid)
        {
            if(stop is not null)return [];
            if(Remaining()<=0){stop="BUDGET_EXHAUSTED";return [];}
            long begun=clock();
            string? raw=null,detail=null;
            string status="NOT_TESTED";
            byte[][] accepted=[];
            try{
                requireActive();
                raw=exchange(command,(int)Math.Min(Math.Max(Remaining(),1),4000));
                requireActive();
                if(Remaining()<=0){stop="BUDGET_EXHAUSTED";detail="LATE_RESPONSE";}
                else{
                    var parsed=AnonymousRecords(command,raw);
                    var matches=parsed.Where(valid).ToArray();
                    if(matches.Length==parsed.Count&&matches.Length>0){accepted=matches;status="PASSED";}
                    else{
                        detail="MIXED_OR_UNMATCHED_RECORDS";
                        if(matches.Length>0)status="FAILED";
                    }
                }
            }catch(OperationCanceledException){stop=detail="CANCELLED";}
            catch(Exception e) when(e is ArgumentException or FormatException){detail=e.Message;}
            catch(Exception e) when(e is IOException or InvalidOperationException or TimeoutException){
                stop="TRANSPORT_ERROR";status="FAILED";detail=e.GetType().Name;
            }
            steps.Add(new(command,raw,status,detail,accepted.Select(Convert.ToHexString).ToArray(),
                Math.Max(0,clock()-begun)));
            return accepted;
        }
        byte[] Inventory(byte mode,int offset,byte? filler,Func<byte,string> request,byte[][]? first=null)
        {
            var ids=new SortedSet<byte>();
            int pages=0;
            bool complete=false;
            for(int b=0;b<=224;b+=32){
                var rows=b==0&&first is not null?first:Read(request((byte)b),row=>
                    row.Length==offset+4&&row[0]==mode+0x40&&row[1]==b&&
                    (!filler.HasValue||row[2]==filler.Value)&&(b!=224||(row[^1]&1)==0));
                if(rows.Length==0)break;
                // Keep anonymous first-page observations, but do not
                // correlate continuation pages across unidentified ECUs.
                if(mode==8&&b!=0&&rows.Length!=1){
                    steps[^1]=steps[^1] with {Status="FAILED",
                        Detail="AMBIGUOUS_ANONYMOUS_CONTROL_CONTINUATION",RecordsHex=[]};
                    break;
                }
                pages++;
                foreach(var row in rows)for(int bit=0;bit<31;bit++)
                    if((row[offset+bit/8]&(0x80>>(bit%8)))!=0)ids.Add((byte)(b+bit+1));
                if(rows.All(row=>(row[^1]&1)==0)){complete=true;break;}
                if(mode==8&&rows.Length!=1)break;
            }
            var values=ids.ToArray();
            inventories.Add(new(mode,mode==5?filler:null,complete?"COMPLETE":pages>0?"PARTIAL":"UNAVAILABLE",pages,values));
            return values;
        }
        var first=Read("0100",row=>row.Length==6&&Echo(row,0x41,0));
        if(first.Length>0){
            try{
                requireActive();
                if(Remaining()<=0)stop="BUDGET_EXHAUSTED";
                else{
                    int? actual=protocolCheck((int)Math.Min(Remaining(),2000));
                    requireActive();
                    if(Remaining()<=0)stop="BUDGET_EXHAUSTED";
                    else if(actual!=expectedProtocol)stop="PROTOCOL_MISMATCH";
                    else protocol=actual;
                }
            }catch(OperationCanceledException){stop="CANCELLED";}
            catch(Exception e) when(e is IOException or ArgumentException or InvalidOperationException or TimeoutException){
                stop="PROTOCOL_UNVERIFIED";
            }
        }else if(stop is null)stop="NO_POSITIVE_PID00";
        byte[] pids=stop is null?Inventory(1,2,null,p=>Hex(1,p),first):[];
        foreach(byte mode in new byte[]{3,7,10}){
            var rows=Read(Hex(mode),r=>r.Length==7&&r[0]==mode+0x40);
            IReadOnlyList<IReadOnlyList<string>>? codes=rows.Length==0?null:
                rows.Select(row=>(IReadOnlyList<string>)Enumerable.Range(0,3)
                    .Select(i=>Word(row,1+2*i)).Where(v=>v!=0).Select(v=>Code(v)).ToArray()).ToArray();
            dtcs.Add(new(mode,codes));
        }
        byte[][] ReadPid(byte mode,byte pid)
        {
            byte[] request=mode==2?[2,pid,0]:[1,pid];
            string command=Hex(request);
            var rows=Read(command,row=>{
                var evidence=J1979CampaignSemantics.DecodeObservation(request,row);
                return (evidence?.Shape is "PASSED" or "RAW") &&
                    (mode!=2||ObdJ1979PidValues.ValidFrozenWidth(pid,row.Length-3))&&
                    (mode!=1||ObdJ1979MultiSignal.Width(pid) is null||ObdJ1979MultiSignal.DecodeResponse(request,row) is not null)&&
                    (mode!=1||pid==0x65||ObdJ1979Status.Width(pid) is null||ObdJ1979Status.DecodeResponse(request,row) is not null)&&
                    (mode!=1||!ObdJ1979ScalingContext.IsConfiguration(pid)||ObdJ1979ScalingContext.ValidConfiguration(pid,row.AsSpan(2)))&&
                    (mode!=1||pid!=1||ObdJ1979OperatingContext.ValidReadiness(row.AsSpan(2)))&&
                    (mode!=1||pid!=0x41||ObdJ1979OperatingContext.DecodeCycle(row[2..],null) is not null);
            });
            for(int i=0;i<rows.Length;i++){
                var row=rows[i];
                var evidence=J1979CampaignSemantics.DecodeObservation(request,row);
                if(evidence?.Measurement is {} m)measurements.Add(new(command,i,m));
                if(ObdJ1979MultiSignal.TryRecord(command,Hex(row),"PASSED") is {} sig)multi.Add(new(command,i,sig));
                if(pid!=0x65&&ObdJ1979Status.TryRecord(command,Hex(row),"PASSED") is {} state)states.Add(new(command,i,state));
            }
            return rows;
        }
        var sensors=new SortedSet<byte>();
        foreach(byte pid in pids){
            var rows=ReadPid(1,pid);
            if(pid is 0x13 or 0x1D)foreach(var row in rows)for(int bit=0;bit<8;bit++)
                if((row[2]&(1<<bit))!=0)sensors.Add((byte)(1<<bit));
        }
        var triggers=Read("020200",row=>row.Length==5&&Echo(row,0x42,2,0));
        if(triggers.Length>0)freeze=triggers.Select((row,index)=>{
            int value=Word(row,3);
            return new AnonymousRecord<FreezeTrigger>("020200",index,new(value!=0,value==0?null:Code(value)));
        }).ToArray();
        if(freeze?.Any(r=>r.Value.Present)==true)
            foreach(byte pid in Inventory(2,3,0,p=>Hex(2,p,0)))if(pid!=2)ReadPid(2,pid);
        foreach(byte sensor in sensors)foreach(byte tid in Inventory(5,3,sensor,p=>Hex(5,p,sensor))){
            string q=Hex(5,tid,sensor);
            var rows=Read(q,row=>row.Length==(tid is >=1 and <=4?4:6)&&Echo(row,0x45,tid,sensor));
            for(int i=0;i<rows.Length;i++)monitors.Add(new(q,i,new(5,tid,sensor,Hex(rows[i][3..]))));
        }
        foreach(byte tid in Inventory(6,3,255,p=>Hex(6,p))){
            string q=Hex(6,tid);
            var rows=Read(q,row=>row.Length==7&&Echo(row,0x46,tid));
            for(int i=0;i<rows.Length;i++)monitors.Add(new(q,i,new(6,tid,null,Hex(rows[i][2..]),
                rows[i][2],Word(rows[i],3),Word(rows[i],5))));
        }
        var controls=Inventory(8,3,0,p=>Hex(8,p,0,0,0,0,0));
        var counts=new Dictionary<int,int>();
        foreach(byte kind in Inventory(9,3,1,p=>Hex(9,p))){
            if(kind is 1 or 3 or 5 or 7 or 9 or 12 or 14){
                var countRows=Read(Hex(9,kind),row=>row.Length==3&&Echo(row,0x49,kind)&&row[2]>0);
                if(countRows.Length==1)counts[kind]=countRows[0][2];
                continue;
            }
            var rows=Read(Hex(9,kind),row=>row.Length==7&&Echo(row,0x49,kind)&&row[2]>0);
            if(rows.Length==0)continue;
            int count=counts.GetValueOrDefault(kind==11?7:kind-1);
            if(count==0||rows.Length!=count||!rows.Select(r=>(int)r[2]).SequenceEqual(Enumerable.Range(1,count))){
                steps[^1]=steps[^1] with{Status="NOT_TESTED",Detail="INCOMPLETE_OR_AMBIGUOUS_SEQUENCE"};continue;
            }
            if(kind==2){
                byte[] data=rows.SelectMany(row=>row.Skip(3)).ToArray();
                string candidate=Encoding.ASCII.GetString(data,3,data.Length-3);
                if(count==5&&data.AsSpan(0,3).SequenceEqual(new byte[3])&&Regex.IsMatch(candidate,@"\A[A-HJ-NPR-Z0-9]{17}\z"))
                    vin=candidate;
                else steps[^1]=steps[^1] with{Status="FAILED",Detail="INVALID_VIN_RECORD"};
            }
        }
        return new(expectedProtocol,protocol,vin,stop is null,stop,steps.ToArray(),inventories.ToArray(),dtcs.ToArray(),
            measurements.ToArray(),multi.ToArray(),states.ToArray(),freeze,monitors.ToArray(),controls,Math.Max(0,clock()-start));
    }
}
