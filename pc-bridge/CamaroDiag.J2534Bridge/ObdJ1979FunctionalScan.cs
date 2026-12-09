using System.Diagnostics;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;

/// <summary>Independent, read-only J1979 physical CAN recipe. One selected
/// responder, explicit request/response evidence, no simulated fallback.
/// The exchange delegate is responsible for transport/address correlation.</summary>
internal static class ObdJ1979FunctionalScan
{
    internal sealed record Step(string RequestHex, string? ResponseHex,
        string Status, string? Detail, long DurationMs,
        J1979CampaignSemantics.Observation? ApplicationEvidence = null);
    // Derive report fields from the retained application bytes, not from a
    // mutable or stale decoded object. This does not authenticate the capture.
    private static J1979CampaignSemantics.Observation? CorrelatedApplication(Step step)
    {
        if(step.Status is not ("PASSED" or "RAW" or "NEGATIVE" or "NOT_TESTED") ||
            step.RequestHex.Length is <2 or >6 ||
            step.ResponseHex is null || step.ResponseHex.Length is <2 or >8190)
            return null;
        try{
            var request=Convert.FromHexString(step.RequestHex);
            var response=Convert.FromHexString(step.ResponseHex);
            var decoded=J1979CampaignSemantics.DecodeObservation(request,response);
            if(decoded is null)return null;
            if(step.Status is "NEGATIVE" or "NOT_TESTED")
                return decoded.Shape=="NEGATIVE" && step.Detail==$"NRC_{decoded.NegativeResponseCode:X2}"?decoded:null;
            if(decoded.Shape!=step.Status)return null;
            if(request.Length==2&&request[0]==6&&request[1]%32!=0)
                _=ObdJ1979Mode06.DecodeSelectedTests(request,response);
            if(request.Length==2&&request[0]==1){
                if(ObdJ1979Status.Width(request[1]) is not null &&
                    ObdJ1979Status.TryRecord(step.RequestHex,step.ResponseHex,step.Status) is null)return null;
                if(ObdJ1979MultiSignal.Width(request[1]) is not null &&
                    ObdJ1979MultiSignal.TryRecord(step.RequestHex,step.ResponseHex,step.Status) is null)return null;
            }
            return decoded;
        }catch(FormatException){return null;}
         catch(InvalidDataException){return null;}
    }

    internal sealed record Result(string? ObservedVin, IReadOnlyList<Step> Steps,
        bool Completed, string[] NotExecuted, string? StopReason, string? DeclaredVin=null)
    {
        public string VinMatch => DeclaredVin is null ? "NOT_REQUESTED" :
            ObservedVin is null ? "UNVERIFIED" :
            ObservedVin==DeclaredVin ? "MATCH" : "MISMATCH";
        public string? FinalVin {get;init;}
        public bool FinalVinChecked {get;init;}
        public bool NativeFinalIdentityRequired {get;init;}
        public bool IdentityRechecked => Completed && DeclaredVin is not null && ObservedVin==DeclaredVin && FinalVinChecked && FinalVin==DeclaredVin;
        public bool CancellationObserved {get;init;}
        public bool Cancelled => CancellationObserved||StopReason=="CANCELLED";
        public long DurationMs {get;init;}
        public bool PhysicalVehicleVerified => false;
        public IReadOnlyList<int> AdvertisedControlTests => Inventory.Single(i=>i.Mode==8).AdvertisedIds;
        // Derived presentation only: do not modify CJ/1 or historical JSON
        // contracts. Admission must be independently re-established for TX.
        internal ObdJ1979Mode08Definition.TidEvent[] Mode08TidEvents {
            get {
                var rows=Steps.Where(s=>s.RequestHex=="0800").ToArray();
                var row=rows.Length==1?rows[0]:null;
                var result=ObdJ1979Mode08Definition.InventoryEvents(row?.ResponseHex,
                    row is not null&&(row.Status is "PASSED" or "RAW")&&CorrelatedApplication(row) is not null).ToList();
                var verified=VerifiedAdvertisedIds(8);
                for(int basis=32;basis<=0xe0;basis+=32){
                    var page=Steps.Where(s=>s.RequestHex==$"08{basis:X2}").ToArray();
                    if(page.Length!=1)break;
                    var current=page[0];
                    result.AddRange(ObdJ1979Mode08Definition.InventoryEvents(current.ResponseHex,
                        (current.Status is "PASSED" or "RAW")&&CorrelatedApplication(current) is not null,(byte)basis)
                        .Where(ev=>verified.Contains(ev.Tid)));
                }
                return result.ToArray();
            }
        }
        internal ObdJ1979Mode08Definition.DpfAssessment DpfAssessment =>
            ObdJ1979Mode08Definition.AssessDpf(Mode08Evidence(ObdJ1979Mode08Definition.IsDpfEvidencePid,22,VerifiedMode01Ids()));
        internal ObdJ1979Mode08Definition.InducementAssessment InducementAssessment =>
            ObdJ1979Mode08Definition.AssessInducement(Mode08Evidence(
                ObdJ1979Mode08Definition.IsInducementEvidencePid,30,VerifiedMode01Ids()));

        // Re-establish the continuous advertised PID chain from retained
        // bytes. A duplicate page is ambiguous, not an invitation to select
        // one of the two bitmaps. Retain only the verified prefix.
        private IReadOnlySet<int> VerifiedMode01Ids()=>VerifiedAdvertisedIds(1);
        private IReadOnlySet<int> VerifiedAdvertisedIds(int mode)
        {
            var ids=new HashSet<int>();
            for(int page=0;page<=0xE0;page+=32){
                var rows=Steps.Where(s=>s.RequestHex==$"{mode:X2}{page:X2}").ToArray();
                if(rows.Length!=1||rows[0].Status!="PASSED")break;
                var evidence=CorrelatedApplication(rows[0])?.SupportedPage;
                if(evidence is null||evidence.Mode!=mode||evidence.Base!=page)break;
                ids.UnionWith(evidence.SupportedIds);
                if(!evidence.HasNextPage)break;
            }
            return ids;
        }

        private IReadOnlyList<ObdJ1979Mode08Definition.DpfObservation> Mode08Evidence(
            Func<byte,bool> isEvidencePid,int maxHexLength,IReadOnlySet<int>? advertised=null) => Steps.SelectMany(step=>{
                if(step.RequestHex.Length!=4)return Array.Empty<ObdJ1979Mode08Definition.DpfObservation>();
                byte[] request;
                try{request=Convert.FromHexString(step.RequestHex);}
                catch(FormatException){return Array.Empty<ObdJ1979Mode08Definition.DpfObservation>();}
                if(!(request[0]==8&&request[1]==0)&&
                   !(request[0]==1&&isEvidencePid(request[1])&&
                     (advertised is null||advertised.Contains(request[1]))))
                    return Array.Empty<ObdJ1979Mode08Definition.DpfObservation>();
                byte[]? response=null;
                if(step.ResponseHex is { } text&&text.Length<=maxHexLength){
                    try{response=Convert.FromHexString(text);}catch(FormatException){}
                }
                bool accepted=response is not null&&(step.Status is "PASSED" or "RAW")&&
                    CorrelatedApplication(step) is not null;
                return new[]{new ObdJ1979Mode08Definition.DpfObservation(request,response,accepted)};
            }).ToArray();
        public IReadOnlyList<InventorySummary> Inventory => SummarizeInventory(Steps);
        // Report only advertised data members, not support-page selectors.
        // Mode 09 VIN is sampled separately before (and optionally after) discovery.
        public IReadOnlyList<MemberRead> MonitorAndInfoReads => Inventory
            .Where(i=>i.Mode is 6 or 9)
            .SelectMany(i=>i.AdvertisedIds.Select(id=>{
                string request=$"{i.Mode:X2}{id:X2}";
                var reads=Steps.Where(s=>s.RequestHex==request).ToArray();
                // The budget guard can emit a step without dispatching a request.
                bool notDispatched=reads.Length==0 || reads[0] is
                    {Status:"NOT_TESTED",Detail:"BUDGET_EXHAUSTED" or "CLOCK_INVALID_BEFORE_REQUEST",ResponseHex:null};
                return new MemberRead(i.Mode,id,notDispatched?"NOT_QUERIED":reads[0].Status,
                    Array.AsReadOnly(reads));
            })).ToArray();
        public IReadOnlyList<DtcModeSummary> DtcModes => new[]{3,7,10}.Select(mode=>{
            var rows=Steps.Where(s=>s.RequestHex==mode.ToString("X2")).Take(2).ToArray();
            if(rows.Length>1)return new DtcModeSummary(mode,null,"FAILED");
            var step=rows.SingleOrDefault();
            return new DtcModeSummary(mode,step is null?null:CorrelatedApplication(step)?.DtcCodes,step?.Status);
        }).ToArray();
        // Keep the native CJ/1 evidence schema unchanged; this is a derived
        // engineering view of correlated physical CAN Mode 06 scan records.
        public object OperatingContext => ObdJ1979OperatingContext.Evidence(ObdJ1979OperatingContext.Project(
            Steps.Select(s=>new ObdJ1979OperatingContext.Observation(s.RequestHex,s.ResponseHex,s.Status))));
        public ObdJ1979ScalingContext.Projection ContextualMeasurements => ObdJ1979ScalingContext.Project(
            Steps.Select(s=>new ObdJ1979ScalingContext.Observation(s.RequestHex,s.ResponseHex,s.Status)));
        public IReadOnlyList<ObdJ1979Status.Record> StatusRecords => Steps
            .Select(s=>ObdJ1979Status.TryRecord(s.RequestHex,s.ResponseHex,s.Status))
            .OfType<ObdJ1979Status.Record>().ToArray();
        public IReadOnlyList<ObdJ1979MultiSignal.Record> MultiSignalRecords => Steps
            .Select(s=>ObdJ1979MultiSignal.TryRecord(s.RequestHex,s.ResponseHex,s.Status))
            .OfType<ObdJ1979MultiSignal.Record>().ToArray();
        // A contradictory repeated response cannot contribute a decoded
        // InfoType. Identical accepted repeats contribute exactly one value.
        // The original observations remain in Steps for audit.
        public IReadOnlyList<ObdJ1979ExtendedVehicleInfo.Record> ExtendedVehicleInfo => Steps
            .GroupBy(s=>s.RequestHex,StringComparer.Ordinal)
            .Where(rows=>rows.All(s=>s.Status=="RAW"&&s.ResponseHex is not null)&&
                rows.Select(s=>s.ResponseHex).Distinct(StringComparer.Ordinal).Count()==1)
            .Select(rows=>rows.First())
            .Select(s=>ObdJ1979ExtendedVehicleInfo.TryRaw(s.RequestHex,s.ResponseHex,s.Status))
            .OfType<ObdJ1979ExtendedVehicleInfo.Record>().ToArray();
        // Current UI/CLI projection, separate from the frozen PortableReport.
        // Never promote unadvertised, failed, or contradictory records.
        internal IReadOnlyList<ObdJ1979Mode09DataCli.Inspection> AdditionalMode09Records {
            get {
                var ids=VerifiedAdvertisedIds(9);
                var records=new List<ObdJ1979Mode09DataCli.Inspection>();
                foreach(int type in new[]{0x10,0x11,0x12}){
                    if(!ids.Contains(type))continue;
                    var rows=Steps.Where(s=>s.RequestHex==$"09{type:X2}").ToArray();
                    if(rows.Length==0||rows.Any(s=>s.Status!="RAW"||s.ResponseHex is null)||
                        rows.Select(s=>s.ResponseHex).Distinct().Count()!=1)continue;
                    try{
                        records.Add(ObdJ1979Mode09DataCli.DecodeLive(rows[0].RequestHex,rows[0].ResponseHex!));
                    }catch(InvalidDataException){}
                }
                return records.AsReadOnly();
            }
        }
        public IReadOnlyList<object> ScaledMonitorRecords => Steps.SelectMany(s=>
            ObdJ1979Mode06.ProjectSelected(s.RequestHex,s.ResponseHex,s.Status)).Select(ObdJ1979Mode06.Evidence).ToArray();
        public IReadOnlyList<ObdJ1979Mode06.Test> MonitorTests => Steps
            .SelectMany(s=>ObdJ1979Mode06.ProjectSelected(s.RequestHex,s.ResponseHex,s.Status))
            .Select(row=>new ObdJ1979Mode06.Test(row.MonitorId,row.TestId,row.UnitScalingId,
                row.ValueEncoded,row.MinimumEncoded,row.MaximumEncoded)).ToArray();
        public IReadOnlyList<J1979CampaignSemantics.Measurement> Measurements => Steps
            .Where(s=>s.Status=="PASSED").Select(s=>CorrelatedApplication(s)?.Measurement)
            .OfType<J1979CampaignSemantics.Measurement>().ToArray();
    }
    // Caller checks the physical channel and scope. No inference of cause or success.
    internal static string CompareDpfCampaigns(Result first,Result second)
    {
        if(!first.IdentityRechecked||!second.IdentityRechecked||first.DeclaredVin!=second.DeclaredVin)
            return "INSUFFICIENT_EVIDENCE";
        return ObdJ1979Mode08Definition.CompareDpfState(first.DpfAssessment,second.DpfAssessment);
    }

    internal sealed record InventorySummary(int Mode,string State,IReadOnlyList<int> AdvertisedIds,int VerifiedPages);
    internal sealed record DtcModeSummary(int Mode,IReadOnlyList<string>? Codes,string? Status);
    internal sealed record MemberRead(int Mode,int Identifier,string InitialStatus,IReadOnlyList<Step> Observations);
    private static IReadOnlyList<InventorySummary> SummarizeInventory(IReadOnlyList<Step> steps)
    {
        var summaries=new List<InventorySummary>();
        var triggers=steps.Where(s=>s.RequestHex=="020200").Take(2).ToArray();
        var trigger=triggers.Length==1?CorrelatedApplication(triggers[0])?.FreezeTrigger:null;
        foreach(int mode in new[]{1,2,6,8,9}){
            if(mode==2&&trigger is {Present:false}){
                summaries.Add(new(mode,"NOT_APPLICABLE",[],0));continue;
            }
            var ids=new SortedSet<int>();int count=0;bool complete=false;
            for(int page=0;page<=0xE0;page+=32){
                string req=mode.ToString("X2")+page.ToString("X2")+(mode==2?"00":"");
                var rows=steps.Where(s=>s.RequestHex==req).Take(2).ToArray();
                if(rows.Length!=1)break;
                var row=rows[0];
                var evidence=CorrelatedApplication(row)?.SupportedPage;
                if(row.Status!="PASSED"||evidence is null||evidence.Mode!=mode||evidence.Base!=page)break;
                ids.UnionWith(evidence.SupportedIds);count++;
                if(!evidence.HasNextPage){complete=true;break;}
            }
            summaries.Add(new(mode,complete?"COMPLETE":count>0?"PARTIAL":"UNAVAILABLE",ids.ToArray(),count));
        }
        return summaries.AsReadOnly();
    }

    internal static Result Run(Func<byte[], int, byte[]> exchange,
        Action requireActive, TimeSpan budget, bool retainCancelledEvidence=false, string? expectedVin=null,
        bool requireFinalIdentity=false, Func<TimeSpan>? elapsedClock=null)
    {
        ArgumentNullException.ThrowIfNull(exchange);
        ArgumentNullException.ThrowIfNull(requireActive);
        if (budget <= TimeSpan.Zero || budget > TimeSpan.FromMinutes(10)) throw new ArgumentOutOfRangeException(nameof(budget));
        if(expectedVin is not null && !System.Text.RegularExpressions.Regex.IsMatch(expectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z"))
            throw new ArgumentException("Invalid expected VIN.",nameof(expectedVin));
        var watch = Stopwatch.StartNew();
        TimeSpan Elapsed()=>elapsedClock?.Invoke()??watch.Elapsed;
        var lastAttested=TimeSpan.Zero;
        var steps = new List<Step>();
        string? vin = null, finalVin=null;
        bool finalVinChecked=false;
        bool expired = false;
        string? stopReason = null;

        byte[]? Read(byte[] request, Func<byte[], string>? decode = null)
        {
            requireActive();
            if (!StandardObdPhysicalPolicy.AllowsRead(request))
                throw new InvalidOperationException("Non-read request in physical recipe.");
            var begin=Elapsed();
            if(begin<lastAttested){
                expired=true;stopReason="TRANSPORT_ERROR";
                steps.Add(new(Convert.ToHexString(request),null,"NOT_TESTED","CLOCK_INVALID_BEFORE_REQUEST",0));
                return null;
            }
            lastAttested=begin;
            var remaining = budget - begin;
            if (remaining.TotalMilliseconds < 100)
            {
                expired = true;
                stopReason = "BUDGET_EXHAUSTED";
                steps.Add(new(Convert.ToHexString(request), null, "NOT_TESTED",
                    stopReason, 0));
                return null;
            }
            var timeout=(int)Math.Min(2500,remaining.TotalMilliseconds);
            byte[]? response = null;
            long duration=0;
            bool ExpiredExchange(bool received){
                var end=Elapsed();
                duration=Math.Max(0,(long)(end-begin).TotalMilliseconds);
                string? detail=null;
                if(end<lastAttested){
                    stopReason="TRANSPORT_ERROR";detail="CLOCK_INVALID";
                }else if(end>=budget){
                    stopReason="BUDGET_EXHAUSTED";detail=received?"LATE_RESPONSE":"TIMEOUT_AT_BUDGET";
                }else if(end-begin>TimeSpan.FromMilliseconds(timeout)||
                    received&&end-begin==TimeSpan.FromMilliseconds(timeout)){
                    stopReason="TRANSPORT_ERROR";detail="EXCHANGE_DEADLINE_EXCEEDED";
                }
                if(end>=lastAttested)lastAttested=end;
                if(detail is null)return false;
                expired=true;
                steps.Add(new(Convert.ToHexString(request),
                    response is null?null:Convert.ToHexString(response),
                    stopReason=="BUDGET_EXHAUSTED"?"NOT_TESTED":"FAILED",detail,duration));
                return true;
            }
            try
            {
                response = exchange(request, timeout);
                requireActive();
                if(ExpiredExchange(true))return null;
                var reply = ObdJ1979Transaction.Decode(request, response,
                    expectIdentifierEcho: request.Length >= 2);
                var application=J1979CampaignSemantics.DecodeObservation(request,response);
                if(application is null)throw new InvalidDataException("Invalid application record.");
                if (reply.Kind == ObdJ1979Transaction.ReplyKind.Negative)
                {
                    steps.Add(new(Convert.ToHexString(request), Convert.ToHexString(response),
                        "NOT_TESTED", $"NRC_{reply.NegativeResponseCode:X2}", duration,application));
                    return null;
                }
                if(request.Length==2&&request[0]==6&&request[1]%32!=0){
                    try{_=ObdJ1979Mode06.DecodeSelectedTests(request,response);}
                    catch(InvalidDataException){
                        expired=true;stopReason="INVALID_MODE06_SELECTED_DATA";
                        steps.Add(new(Convert.ToHexString(request),Convert.ToHexString(response),
                            "FAILED",stopReason,duration));
                        return null;
                    }
                }
                // Unknown records must still carry data beyond the echoed
                // identifier (and frame number for Mode 02).
                if (request[0] is 1 or 2 or 9 &&
                    response.Length <= (request[0] == 2 ? 3 : 2))
                    throw new InvalidDataException("Missing diagnostic record data.");
                if(request.Length==3 && request[0]==2 &&
                    !ObdJ1979PidValues.ValidFrozenWidth(request[1],response.Length-3))
                    throw new InvalidDataException("Invalid frozen PID data width.");
                if(request[0]==1 && request.Length==2 && ObdJ1979Status.Width(request[1]) is not null &&
                    ObdJ1979Status.DecodeResponse(request,response) is null)
                    throw new InvalidDataException("Invalid categorical PID record.");
                if(request[0]==1 && request.Length==2 && ObdJ1979ScalingContext.IsConfiguration(request[1]) &&
                    !ObdJ1979ScalingContext.ValidConfiguration(request[1],response.AsSpan(2)))
                    throw new InvalidDataException("Invalid ECU measurement configuration.");
                if(request.AsSpan().SequenceEqual(new byte[]{1,1}) &&
                    !ObdJ1979OperatingContext.ValidReadiness(response.AsSpan(2)))
                    throw new InvalidDataException("Invalid readiness monitor response.");
                if(request.AsSpan().SequenceEqual(new byte[]{1,0x41}) &&
                    ObdJ1979OperatingContext.DecodeCycle(response[2..],null) is null)
                    throw new InvalidDataException("Invalid current-cycle monitor response.");
                if(request.Length==2&&request[0]==9&&ObdJ1979Mode09PhysicalData.ImplementedRead(request[1]))
                    _=ObdJ1979Mode09DataCli.DecodeLive(Convert.ToHexString(request),Convert.ToHexString(response));
                if(application.Shape=="RAW"){
                    string? rawDetail = null;
                    if(request[0]==1 && ObdJ1979MultiSignal.Width(request[1]) is not null){
                        var signals=ObdJ1979MultiSignal.DecodeResponse(request,response)
                            ?? throw new InvalidDataException("Invalid multi-signal record.");
                        rawDetail=ObdJ1979MultiSignal.Format(signals);
                    }
                    if(request[0]==1 && ObdJ1979Status.DecodeResponse(request,response) is { } states)
                        rawDetail=(rawDetail is null?"":rawDetail+"; ")+ObdJ1979Status.Format(states);
                    if(request[0]==9 && ObdJ1979ExtendedVehicleInfo.IsCanExtended(request[1])){
                        _=ObdJ1979ExtendedVehicleInfo.Can(request[1],response);
                        rawDetail="EXTENDED_INFOTYPE_DECODED";
                    }
                    steps.Add(new(Convert.ToHexString(request),Convert.ToHexString(response),
                        "RAW",rawDetail,duration,application));
                    return null;
                }
                var detail = decode is null
                    ? ObdJ1979Interpretation.Interpret(request, response).Description
                    : decode(response);
                steps.Add(new(Convert.ToHexString(request), Convert.ToHexString(response),
                    "PASSED", detail, duration,application));
                return response;
            }
            catch (OperationCanceledException) { throw; }
            catch (TimeoutException)
            {
                requireActive();
                if(ExpiredExchange(false))return null;
                steps.Add(new(Convert.ToHexString(request), null, "NOT_TESTED",
                    "TIMEOUT", duration));
                return null;
            }
            catch (InvalidDataException)
            {
                requireActive();
                if(response is null&&ExpiredExchange(false))return null;
                steps.Add(new(Convert.ToHexString(request),
                    response is null ? null : Convert.ToHexString(response),
                    "FAILED", "INVALID_RESPONSE", duration));
                return null;
            }
            catch (IOException error)
            {
                requireActive();
                if(ExpiredExchange(response is not null))return null;
                expired = true; // Stop after a terminal transport fault; no retry.
                stopReason = "TRANSPORT_ERROR";
                steps.Add(new(Convert.ToHexString(request),
                    response is null ? null : Convert.ToHexString(response),
                    "FAILED", stopReason + ":" + error.GetType().Name,
                    duration));
                return null;
            }
        }

        try {
        // Prioritize VIN and DTC evidence before the potentially large
        // supported-PID inventory consumes the campaign budget.
        Read([9, 2], data => vin = ObdJ1979Vin.DecodeIsoTp(data));
        if(!expired && ((expectedVin is not null && vin!=expectedVin)||(requireFinalIdentity&&vin is null))){
            expired=true;
            stopReason=vin is null?"VIN_UNVERIFIED":"VIN_MISMATCH";
        }
        foreach (byte mode in new byte[] { 3, 7, 10 })
        {
            if (expired) break;
            Read([mode]);
        }

        // Discover standard PID support before reading any PID values.
        var pids = new SortedSet<byte>();
        for (int page = 0; page <= 0xE0 && !expired; page += 32)
        {
            var request = new byte[] { 1, (byte)page };
            ObdJ1979PidSupport.Page? decoded = null;
            var response = Read(request, data =>
            {
                decoded = ObdJ1979PidSupport.Decode(request, data);
                return string.Join(",", decoded.SupportedPids.Select(x => x.ToString("X2")));
            });
            if (response is null || decoded is null) break;
            foreach (var pid in decoded.SupportedPids.Where(x => x % 32 != 0)) pids.Add(pid);
            if (!decoded.HasNextPage) break;
        }
        foreach (var pid in pids)
        {
            if (expired) break;
            Read([1, pid]);
        }

        // Frame 00 only: without a verified triggering DTC there is no
        // basis for reading a freeze-frame inventory.
        if (!expired)
        {
            var trigger = Read([2, 2, 0]);
            if (trigger is { Length: 5 } && (trigger[3] != 0 || trigger[4] != 0))
            {
                var frozen = new SortedSet<byte>();
                for (int page = 0; page <= 0xE0 && !expired; page += 32)
                {
                    var req = new byte[] { 2, (byte)page, 0 };
                    ObdJ1979PidSupport.Page? decoded = null;
                    if (Read(req, data =>
                    {
                        decoded = ObdJ1979PidSupport.Decode(req, data);
                        return string.Join(",", decoded.SupportedPids.Select(x => x.ToString("X2")));
                    }) is null || decoded is null) break;
                    foreach (var pid in decoded.SupportedPids.Where(x => x % 32 != 0 && x != 2))
                        frozen.Add(pid);
                    if (!decoded.HasNextPage) break;
                }
                foreach (var pid in frozen)
                {
                    if (expired) break;
                    Read([2, pid, 0]);
                }
            }
        }

        // CAN Mode 06 and Mode 08/09 availability share four-byte bitmaps
        // but each service has its own namespace and interpretation.
        SortedSet<byte> Inventory(byte mode)
        {
            var ids = new SortedSet<byte>();
            for (int page = 0; page <= 0xE0 && !expired; page += 32)
            {
                var req = new byte[] { mode, (byte)page };
                bool more = false;
                if (Read(req, data =>
                {
                    var decoded=ObdJ1979PidSupport.Decode(req,data);
                    // The shared decoder retains the continuation selector
                    // for compatibility; it is not an advertised data ID.
                    ids.UnionWith(decoded.SupportedPids.Where(id=>id%32!=0));
                    more=decoded.HasNextPage;
                    return Convert.ToHexString(data.AsSpan(2));
                }) is null || !more) break;
            }
            return ids;
        }
        foreach (var mid in Inventory(6))
        {
            if (expired) break;
            Read([6, mid]);
        }
        Inventory(8); // Discovery only; never emit a control command.
        var info = Inventory(9);
        // VIN was independently attempted before the inventory.
        foreach (var type in info.Where(x => x != 2))
        {
            if (expired) break;
            Read([9, type]);
        }
        if(!expired&&requireFinalIdentity){
            requireActive();
            finalVinChecked=true;
            Read([9,2],data=>finalVin=ObdJ1979Vin.DecodeIsoTp(data));
            if(!expired && (finalVin is null||finalVin!=vin)){
                expired=true;
                stopReason=finalVin is null?"FINAL_VIN_UNVERIFIED":"FINAL_VIN_MISMATCH";
            }
        }
        requireActive();
        } catch(OperationCanceledException) when(retainCancelledEvidence) {
            expired=true;
            stopReason="CANCELLED";
        }
        return new(vin, steps.ToArray(), !expired,
            ["MODE_04_CLEAR", "MODE_05_LEGACY", "MODE_08_CONTROL"], stopReason,expectedVin){
                DurationMs=Math.Max((long)lastAttested.TotalMilliseconds,(long)Elapsed().TotalMilliseconds),
                FinalVin=finalVin,FinalVinChecked=finalVinChecked,
                NativeFinalIdentityRequired=requireFinalIdentity};
    }

    // Python j1979.physical_pair: distinguish direct addressing from
    // functional broadcast. This is a historical recipe contract; the
    // platform adapter still needs to admit the chosen address and profile.
    internal static bool PythonPhysicalPair(uint tx,uint rx)
    {
        if(tx is >=0x7E0 and <=0x7E7)return rx==tx+8;
        if(tx>0x1FFFFFFF||(tx&0xFFFF00FF)!=0x18DA00F1)return false;
        uint address=(tx>>8)&255;
        return address is not (0xF1 or 0xFE or 0xFF)&&rx==(0x18DAF100|address);
    }

    internal sealed record PortableOptions(string Interface,uint Tx,uint Rx,string Output,int BudgetMs,string? ExpectedVin)
    {
        internal void Validate()
        {
            if(string.IsNullOrWhiteSpace(Interface)||Interface.Length>512||Interface.Any(char.IsControl)||
                !PythonPhysicalPair(Tx,Rx)||string.IsNullOrWhiteSpace(Output)||BudgetMs is <1 or >600000||
                ExpectedVin is not null&&!System.Text.RegularExpressions.Regex.IsMatch(ExpectedVin,@"\A[A-HJ-NPR-Z0-9]{17}\z"))
                throw new ArgumentException("Invalid documented physical CAN scope");
        }
    }

    // Native argument contract. The platform interface label identifies the
    // caller's explicitly selected adapter; do not reinterpret it as SocketCAN.
    internal static PortableOptions ParsePortable(string[] args)
    {
        var values=new Dictionary<string,string>(StringComparer.Ordinal);
        bool confirmed=false;
        for(int i=0;i<args.Length;i++){
            string key=args[i];
            if(key=="--confirm-physical-channel"&&!confirmed){confirmed=true;continue;}
            if(key is not ("--interface" or "--tx" or "--rx" or "--output" or "--budget" or "--vin")||
                i+1>=args.Length||args[i+1].StartsWith("--",StringComparison.Ordinal)||!values.TryAdd(key,args[++i]))
                throw new ArgumentException("Unexpected or duplicate physical CAN option");
        }
        if(!confirmed)throw new ArgumentException("Documented physical channel confirmation required");
        string Required(string key)=>values.TryGetValue(key,out var value)?value:throw new ArgumentException("Missing "+key);
        uint CanId(string key){
            string value=Required(key);
            if(value.StartsWith("0x",StringComparison.OrdinalIgnoreCase))value=value[2..];
            if(value.Length is <1 or >8||!uint.TryParse(value,System.Globalization.NumberStyles.AllowHexSpecifier,
                System.Globalization.CultureInfo.InvariantCulture,out uint id)||id>0x1FFFFFFF)
                throw new ArgumentException("Invalid hexadecimal CAN identifier");
            return id;
        }
        int budget=180000;
        if(values.TryGetValue("--budget",out string? text)){
            if(!decimal.TryParse(text,System.Globalization.NumberStyles.AllowDecimalPoint|System.Globalization.NumberStyles.AllowExponent,
                System.Globalization.CultureInfo.InvariantCulture,out decimal seconds)||seconds<=0||seconds>600)
                throw new ArgumentException("Invalid campaign budget");
            budget=(int)Math.Ceiling(seconds*1000);
        }
        var options=new PortableOptions(Required("--interface"),CanId("--tx"),CanId("--rx"),
            Required("--output"),budget,values.GetValueOrDefault("--vin"));
        options.Validate();
        return options;
    }

    private static object? PortableApplication(J1979CampaignSemantics.Observation? e)
    {
        if(e is null)return null;
        if(e.Shape=="RAW")return new {shape="RAW"};
        if(e.Shape=="NEGATIVE")return new {shape="NEGATIVE",negative_response_code=e.NegativeResponseCode};
        return e;
    }

    private static object? PortableDecoded(Step step)
    {
        if(step.Status=="RAW")
            return ObdJ1979ExtendedVehicleInfo.TryRaw(step.RequestHex,step.ResponseHex,step.Status) is {} ext?
                ObdJ1979ExtendedVehicleInfo.Evidence(ext):null;
        if(step.Status!="PASSED"||CorrelatedApplication(step) is not {} e||step.ResponseHex is null)return null;
        if(e.SupportedPage is {} page)return new {ids=page.SupportedIds,next=page.HasNextPage};
        if(e.ObservedVin is not null)return e.ObservedVin;
        if(e.FreezeTrigger is not null)
            return Convert.ToInt32(step.ResponseHex[^4..],16);
        if(step.RequestHex=="01A6"&&e.Measurement is {} m)
            return new {name=m.Name,number=m.Number,unit=m.Unit};
        if(e.MonitorRecords is {} monitors)return monitors.Select(m=>new{
            mid=m.MonitorId,tid=m.TestId,uasid=m.UnitScalingId,raw=m.ValueEncoded,
            min_raw=m.MinimumEncoded,max_raw=m.MaximumEncoded,
            scaled=ObdJ1979Mode06.DecodeScale((byte)m.UnitScalingId,(ushort)m.ValueEncoded,
                (ushort)m.MinimumEncoded,(ushort)m.MaximumEncoded) is {} scale?new{
                    definition=scale.Definition,unit=scale.Unit,value=scale.Value,minimum=scale.Minimum,
                    maximum=scale.Maximum,numeric_relation=scale.NumericRelation,monitor_verdict=(string?)null
                }:null
        }).ToArray();
        return step.ResponseHex;
    }

    internal static Dictionary<string,object?> PortableReport(Result result)
        =>new(){
            ["observed_vin"]=result.ObservedVin,["declared_vin"]=result.DeclaredVin,["vin_match"]=result.VinMatch,
            ["final_vin"]=result.FinalVin,["final_vin_checked"]=result.FinalVinChecked,
            ["vin_rechecked"]=result.IdentityRechecked,
            ["measurement_scope"]="HISTORICAL_ARITHMETIC_ONLY",
            ["permits_programming"]=false,
            ["steps"]=result.Steps.Select(s=>new{
                request_hex=s.RequestHex,response_hex=s.ResponseHex,status=s.Status,
                detail=s.Status=="PASSED"||s.Status=="RAW"?null:s.Detail,
                decoded=PortableDecoded(s),application_evidence=PortableApplication(CorrelatedApplication(s)),
                duration_ms=s.DurationMs
            }).ToArray(),
            ["advertised_control_tests"]=result.AdvertisedControlTests,["inventory"]=result.Inventory,
            ["dtc_modes"]=result.DtcModes,["measurements"]=result.Measurements,
            ["monitor_and_info_reads"]=result.MonitorAndInfoReads.Select(member=>new{
                mode=member.Mode,identifier=member.Identifier,initial_status=member.InitialStatus,
                observations=member.Observations.Select(step=>new{
                    request_hex=step.RequestHex,response_hex=step.ResponseHex,status=step.Status,
                    detail=step.Detail,duration_ms=step.DurationMs
                }).ToArray()
            }).ToArray(),
            ["cancelled"]=result.Cancelled,["completed"]=result.Completed,["stop_reason"]=result.StopReason,
            ["duration_ms"]=result.DurationMs,["multi_signal_records"]=result.MultiSignalRecords,
            ["status_records"]=result.StatusRecords,
            ["contextual_measurements"]=ObdJ1979ScalingContext.Evidence(result.ContextualMeasurements),
            ["operating_context"]=result.OperatingContext,["scaled_monitor_records"]=result.ScaledMonitorRecords,
            ["extended_vehicle_info"]=result.ExtendedVehicleInfo.Select(ObdJ1979ExtendedVehicleInfo.Evidence).ToArray(),
            ["not_executed"]=result.NotExecuted,["physical_vehicle_verified"]=false
        };

    // Native replacement for j1979_cli.run. The host supplies the selected
    // transport factory, which must not perform discovery or fallback.
    internal const string Command="scan-can";
    internal sealed record VendorOptions(int AdapterIndex,int Profile,PortableOptions Portable);

    // The Windows host must select a J2534 driver and an explicit CAN bitrate
    // profile; a SocketCAN interface name has no meaning on this platform.
    internal static VendorOptions ParseVendor(string[] args)
    {
        if(args.Length==0||args[0]!=Command)throw new ArgumentException("Expected scan-can");
        int? index=null,profile=null;
        var portable=new List<string>();
        for(int i=1;i<args.Length;i++){
            string key=args[i];
            if(key is "--adapter-index" or "--protocol"){
                if(i+1>=args.Length||!int.TryParse(args[++i],System.Globalization.NumberStyles.None,
                    System.Globalization.CultureInfo.InvariantCulture,out int value))
                    throw new ArgumentException("Expected integer: "+key);
                if(key=="--adapter-index"){
                    if(index.HasValue)throw new ArgumentException("Duplicate adapter index");
                    index=value;
                }else{
                    if(profile.HasValue)throw new ArgumentException("Duplicate profile");
                    profile=value;
                }
                continue;
            }
            if(key=="--interface")throw new ArgumentException("Use --adapter-index on Windows");
            if(key=="--confirm-physical-channel"){portable.Add(key);continue;}
            if(key is not ("--tx" or "--rx" or "--output" or "--budget" or "--budget-ms" or "--vin")||
                i+1>=args.Length||args[i+1].StartsWith("--",StringComparison.Ordinal))
                throw new ArgumentException("Unexpected scan-can option");
            string valueText=args[++i];
            if(key=="--budget-ms"){
                if(!int.TryParse(valueText,System.Globalization.NumberStyles.None,
                    System.Globalization.CultureInfo.InvariantCulture,out int milliseconds)||milliseconds is <1 or >600000)
                    throw new ArgumentException("Invalid millisecond budget");
                key="--budget";valueText=(milliseconds/1000m).ToString(System.Globalization.CultureInfo.InvariantCulture);
            }
            portable.Add(key);portable.Add(valueText);
        }
        if(index is null||profile is null||index<0)
            throw new ArgumentException("Explicit adapter index and profile required");
        portable.Add("--interface");portable.Add("J2534:"+index.Value.ToString(System.Globalization.CultureInfo.InvariantCulture));
        var options=ParsePortable(portable.ToArray());
        if(!StandardObdPhysicalPolicy.SupportsChannel((int)options.Tx,(int)options.Rx,profile.Value))
            throw new ArgumentException("Physical CAN pair and profile differ");
        return new(index.Value,profile.Value,options);
    }

    internal static int RunVendor(string[] args)
    {
        try{
            var options=ParseVendor(args);
            var adapters=J2534Registry.Discover();
            if(options.AdapterIndex>=adapters.Count)throw new ArgumentException("Adapter index out of range");
            var adapter=adapters[options.AdapterIndex];
            using var cancel=new CancellationTokenSource();
            ConsoleCancelEventHandler handler=(_,e)=>{e.Cancel=true;cancel.Cancel();};
            Console.CancelKeyPress+=handler;
            try{
                var report=ExecutePortable(options.Portable,"WINDOWS_J2534_ISOTP",
                    p=>ObdJ1979CanNetwork.OpenPhysical(adapter,options.Profile,p.Tx,p.Rx),cancel.Token,
                    options.Profile,adapter.DisplayName);
                Console.WriteLine(System.Text.Json.JsonSerializer.Serialize(new{
                    completed=report["completed"],stop_reason=report["stop_reason"],
                    steps=((System.Collections.IEnumerable)report["steps"]!).Cast<object>().Count()
                }));
                return Equals(report["completed"],true)?0:2;
            }finally{Console.CancelKeyPress-=handler;}
        }catch(Exception e) when(e is ArgumentException or IOException or UnauthorizedAccessException){
            Console.Error.WriteLine("J1979: "+e.Message);return 2;
        }
    }

    internal static Dictionary<string,object?> ExecutePortable(PortableOptions options,string transport,
        Func<PortableOptions,ObdJ1979CanNetwork.IPhysicalSession> open,CancellationToken token,
        int? profile=null,string? adapter=null)
    {
        options.Validate();
        ArgumentNullException.ThrowIfNull(open);
        if(transport is not ("WINDOWS_J2534_ISOTP" or "SYNTHETIC"))
            throw new ArgumentException("Explicit native transport required");
        if(transport=="WINDOWS_J2534_ISOTP"&&(profile is null||string.IsNullOrWhiteSpace(adapter)||
            !StandardObdPhysicalPolicy.SupportsChannel((int)options.Tx,(int)options.Rx,profile.Value)))
            throw new ArgumentException("Explicit compatible J2534 adapter and profile required");
        using var stream=new FileStream(options.Output,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        var started=DateTimeOffset.UtcNow;
        Result? result=null;
        string? error=null;
        try{
            token.ThrowIfCancellationRequested();
            using var session=open(options);
            result=Run(session.Exchange,token.ThrowIfCancellationRequested,TimeSpan.FromMilliseconds(options.BudgetMs),
                retainCancelledEvidence:true,expectedVin:options.ExpectedVin,requireFinalIdentity:true);
        }catch(Exception e) when(e is IOException or UnauthorizedAccessException or ArgumentException or
            InvalidOperationException or TimeoutException or OperationCanceledException or DllNotFoundException or
            EntryPointNotFoundException or BadImageFormatException or System.Runtime.InteropServices.SEHException){
            error=e.GetType().Name;
            string stop=result?.StopReason??(e is OperationCanceledException?"CANCELLED":error);
            result=result is null?new Result(null,[],false,["MODE_04_CLEAR","MODE_05_LEGACY","MODE_08_CONTROL"],
                stop,options.ExpectedVin):result with{Completed=false,StopReason=stop,
                    CancellationObserved=result.Cancelled||e is OperationCanceledException};
        }
        var fields=PortableReport(result??throw new InvalidOperationException("Missing physical report"));
        // Keep the historical envelope for existing Windows consumers, but
        // explicitly identify the additional native VIN recheck. This is not
        // an original Python traversal or a claim of a verified vehicle.
        fields["schema"]="camarodiag-functional-j1979-can-v1";
        // Optional derived view for new native CLI acquisitions only.
        // PortableReport and historical desktop archives stay unchanged.
        fields["mode08_tid_events"]=result.Mode08TidEvents.Select(ev=>new{
            tid=ev.Tid,status=ev.Status.ToString(),nrc=ev.Nrc,reason=ev.Reason,
            raw_response=ev.RawResponse,execution_authorized=false
        }).ToArray();
        var inducement=result.InducementAssessment;
        if(inducement.Support=="ADVERTISED")fields["inducement_assessment"]=new{
            support=inducement.Support,reason=inducement.Reason,
            activation_authorized=false,reinitialization_verified=false,
            scr_history_pdu_hex=inducement.ScrHistoryPduHex,scr_history_chronology_verified=false,
            states=inducement.States,measurements=inducement.Measurements
        };
        var additionalInfo=result.AdditionalMode09Records;
        if(additionalInfo.Count!=0)fields["additional_mode09_records"]=additionalInfo.Select(record=>new{
            info_type=(int)record.InfoType,request_hex=record.RequestHex,
            response_hex=record.ResponseHex,values=record.Values,ecu_identity_verified=false
        }).ToArray();
        fields["native_final_identity_required"]=true;
        fields["historical_recipe_executed"]=false;
        fields["protocol"]="SAE-J1979";
        fields["transport"]=transport;
        fields["version"]=typeof(ObdJ1979FunctionalScan).Assembly.GetName().Version?.ToString()??"";
        fields["interface"]=options.Interface;
        if(profile.HasValue)fields["can_profile"]=profile.Value;
        if(adapter is not null)fields["adapter"]=adapter;
        fields["tx_can_id"]=options.Tx.ToString("X");
        fields["rx_can_id"]=options.Rx.ToString("X");
        fields["physical_channel_confirmed_by_operator"]=true;
        fields["started_at_utc"]=started;
        fields["finished_at_utc"]=DateTimeOffset.UtcNow;
        if(error is not null)fields["transport_error"]=error;
        using(var writer=new StreamWriter(stream,new System.Text.UTF8Encoding(false),leaveOpen:true)){
            writer.WriteLine(System.Text.Json.JsonSerializer.Serialize(fields,new System.Text.Json.JsonSerializerOptions{
                PropertyNamingPolicy=System.Text.Json.JsonNamingPolicy.SnakeCaseLower,WriteIndented=true}));
            writer.Flush();
        }
        stream.Flush(true);
        return fields;
    }
}
