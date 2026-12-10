using System.Diagnostics;
using System.Globalization;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;

/// <summary>Read-only, physical ECU Mode 01 numeric recording. One
/// timestamp per exchange, no inferred simultaneous or cached samples.</summary>
internal static class ObdJ1979LiveRecorder
{
    internal static bool RawPid(byte pid)=>pid!=0&&pid%32!=0;
    internal static bool NumericPid(byte pid)=>ObdJ1979PidValues.DataLength(pid) is not null ||
        ObdJ1979MultiSignal.Width(pid) is not null || ObdJ1979OperatingContext.IsTrim(pid);
    internal static bool LegacyNumericPid(byte pid)=>NumericPid(pid) &&
        (ObdJ1979MultiSignal.Width(pid)??0)<=5;
    internal sealed record Plan(byte[] Pids,string ExpectedVin,int Cycles=30,int IntervalMs=1000,int BudgetMs=180000,bool RawOnly=false)
    {
        internal Plan Validate(){
            if(Pids is null||Pids.Length is <1 or >32||Pids.Distinct().Count()!=Pids.Length||
                Pids.Any(x=>RawOnly?!RawPid(x):!NumericPid(x))||
                !System.Text.RegularExpressions.Regex.IsMatch(ExpectedVin??"",@"\A[A-HJ-NPR-Z0-9]{17}\z")||
                Cycles is <1 or >1000||Cycles*Pids.Length>10000||IntervalMs is <100 or >60000||
                BudgetMs is <1 or >600000)throw new ArgumentException("Invalid selected PID/VIN/time plan.");
            return this with {Pids=Pids.ToArray()};
        }
    }
    internal sealed record Observation(string Phase,int? Cycle,byte? Pid,string RequestHex,string? ResponseHex,
        long StartedElapsedMs,long ElapsedMs,long DurationMs,string Status,string? Detail,
        ObdJ1979PidValues.Value? Measurement,J1979CampaignSemantics.Observation? ApplicationEvidence,
        IReadOnlyList<ObdJ1979MultiSignal.Signal>? MultiSignals=null);
    internal sealed record Summary(byte Pid,string? Name,string? Unit,int Attempted,
        IReadOnlyDictionary<string,int> StatusCounts,double? Minimum,double? Maximum,double? Mean,
        double? LastVerifiedValue,long? LastVerifiedElapsedMs);
    internal sealed record ChannelSummary(int Pid,string Name,string Unit,int Count,int Attempted,int Missing,
        double Minimum,double Maximum,double Mean,double LastVerifiedValue,long LastVerifiedElapsedMs);
    internal sealed record Result(string DeclaredVin,string? ObservedVin,byte[] SelectedPids,
        IReadOnlyList<byte> AdvertisedPids,IReadOnlyList<ObdJ1979PidSupport.Page> InventoryPages,
        bool InventoryComplete,int RequestedCycles,int CompletedCycles,int IntervalMs,int BudgetMs,
        IReadOnlyList<Observation> Admission,IReadOnlyList<Observation> Observations,
        IReadOnlyList<Summary> Summary,bool Completed,string? StopReason,long DurationMs)
    {
        public bool RawOnly {get;init;}
        public IReadOnlyList<ChannelSummary> MultiSignalSummary {get;init;}=[];
        public IReadOnlyList<ObdJ1979ScalingContext.Configuration>? ScalingConfiguration {get;init;}
        public ObdJ1979OperatingContext.Layout? TrimLayout {get;init;}
        public string VinMatch=>ObservedVin is null?"UNVERIFIED":ObservedVin==DeclaredVin?"MATCH":"MISMATCH";
        public IReadOnlyList<byte> UnverifiedSelectedPids=>SelectedPids.Except(AdvertisedPids).ToArray();
        public bool Cancelled=>StopReason=="CANCELLED";
        public bool WholeVehicleCoverageVerified=>false;
        public bool PhysicalVehicleVerified=>false;
        public string[] NotExecuted=>["MODE_04_CLEAR","MODE_08_CONTROL"];
    }

    private sealed class Accumulator(byte pid)
    {
        private readonly Dictionary<string,int> counts=new(StringComparer.Ordinal);
        private string? name,unit;
        private double? minimum,maximum,mean,last;
        private long? lastElapsed;
        internal void Add(Observation observation){
            counts[observation.Status]=counts.GetValueOrDefault(observation.Status)+1;
            if(observation.Status!="PASSED"||observation.Measurement is not {} value)return;
            if(!double.IsFinite(value.Number))throw new InvalidDataException("Nonfinite measurement.");
            name=value.Name;unit=value.Unit;
            minimum=minimum.HasValue?Math.Min(minimum.Value,value.Number):value.Number;
            maximum=maximum.HasValue?Math.Max(maximum.Value,value.Number):value.Number;
            mean=mean.HasValue?mean.Value+(value.Number-mean.Value)/counts["PASSED"]:value.Number;
            last=value.Number;lastElapsed=observation.ElapsedMs;
        }
        internal Summary Report()=>new(pid,name,unit,counts.Values.Sum(),
            new Dictionary<string,int>(counts),minimum,maximum,mean,last,lastElapsed);
    }

    private sealed class ChannelAccumulator(ObdJ1979MultiSignal.Signal first)
    {
        private int count;
        private double minimum,maximum,mean,last;
        private long lastTime;
        internal void Add(ObdJ1979MultiSignal.Signal signal,long elapsed){
            if(signal.Unit!=first.Unit||!double.IsFinite(signal.Number))
                throw new InvalidDataException("Invalid multi-channel sample.");
            var value=signal.Number;
            count++;
            minimum=count==1?value:Math.Min(minimum,value);
            maximum=count==1?value:Math.Max(maximum,value);
            mean=count==1?value:mean+(value-mean)/count;
            last=value;lastTime=elapsed;
        }
        internal ChannelSummary Report(int attempts)=>new(first.Pid,first.Name,first.Unit,count,attempts,
            attempts-count,minimum,maximum,mean,last,lastTime);
    }

    internal static Result Run(Func<byte[],int,byte[]> exchange,Plan requested,Action requireActive,
        Action<Observation>? onObservation=null,Func<long>? clock=null,Action<int>? delay=null,
        Func<byte[],int>? requestTimeout=null,bool legacy=false)
    {
        var plan=requested.Validate();
        var watch=Stopwatch.StartNew();
        clock??=()=>watch.ElapsedMilliseconds;
        delay??=Thread.Sleep;
        long started=clock();
        long previousTick=started,lastElapsed=0;
        bool clockRegressed=false;
        long Elapsed(){
            long tick=clock(),duration=unchecked(tick-started);
            if(clockRegressed||tick<previousTick||duration<0||duration>3600000){
                clockRegressed=true;return lastElapsed;
            }
            previousTick=tick;lastElapsed=duration;return duration;
        }
        long Remaining(){
            long spent=Elapsed();
            return clockRegressed?0:Math.Max(0,plan.BudgetMs-spent);
        }
        string BudgetReason()=>clockRegressed?"CLOCK_REGRESSED":"BUDGET_EXHAUSTED";
        var admission=new List<Observation>();
        var observations=new List<Observation>();
        var stats=plan.Pids.ToDictionary(x=>x,x=>new Accumulator(x));
        var channels=new Dictionary<(int Pid,string Name),ChannelAccumulator>();
        var pages=new List<ObdJ1979PidSupport.Page>();
        var advertised=new SortedSet<byte>();
        string? vin=null,stop=null;
        long? lastIdentity=null;
        int completedCycles=0;
        bool inventoryComplete=false;
        var requiredConfigs=plan.RawOnly?Array.Empty<int>():plan.Pids.Select(p=>ObdJ1979ScalingContext.Dependency(p)).OfType<int>().Distinct().Order().ToArray();
        ObdJ1979ScalingContext.Context? scaling=null;
        bool needsTrim=!plan.RawOnly&&plan.Pids.Any(pid=>ObdJ1979OperatingContext.IsTrim(pid));
        ObdJ1979OperatingContext.Layout? layout=null;
        ObdJ1979OperatingContext.Layout BuildLayout()=>ObdJ1979OperatingContext.ResolveLayout(admission.Select(
            s=>new ObdJ1979OperatingContext.Observation(s.RequestHex,s.ResponseHex,s.Status)));
        ObdJ1979ScalingContext.Context BuildScaling()=>ObdJ1979ScalingContext.Context.Build(admission.Select(
            s=>new ObdJ1979ScalingContext.Observation(s.RequestHex,s.ResponseHex,s.Status)));
        long rawBytes=0;
        bool Active(){
            if(stop is not null)return false;
            requireActive();
            if(Remaining()<=0){stop=BudgetReason();return false;}
            return true;
        }
        Observation? Query(byte[] request,string phase,int? cycle=null,byte? pid=null){
            if(!Active())return null;
            if(!(request.SequenceEqual(new byte[]{9,2})||request.Length==2&&request[0]==1))
                throw new InvalidOperationException("Read-only live recorder.");
            var begun=Elapsed();
            byte[]? raw=null;
            string status="NOT_TESTED";
            string? detail=null;
            ObdJ1979PidValues.Value? value=null;
            IReadOnlyList<ObdJ1979MultiSignal.Signal>? multi=null;
            J1979CampaignSemantics.Observation? evidence=null;
            try{
                var limit=requestTimeout?.Invoke(request)??2500;
                if(limit is <100 or >30000)throw new ArgumentException("Invalid logical request deadline.");
                requireActive();
                long sentAt=Elapsed();
                long allowance=plan.BudgetMs-sentAt;
                if(clockRegressed||allowance<100){
                    stop=detail=BudgetReason();
                }else{
                int timeout=(int)Math.Min(limit,allowance);
                raw=exchange(request,timeout);
                if(raw is null||raw.Length==0){
                    raw=null;
                    throw new InvalidDataException("Invalid live payload size.");
                }
                if(raw.Length>4095){
                    raw=null;
                    throw new InvalidDataException("Invalid live payload size.");
                }
                rawBytes+=raw.Length;
                if(rawBytes>16L*1024*1024){raw=null;throw new InvalidDataException("Live payload evidence budget exceeded.");}
                requireActive();
                long receivedAt=Elapsed();
                if(clockRegressed){stop=detail="CLOCK_REGRESSED";raw=null;}
                else if(receivedAt>=plan.BudgetMs||receivedAt-sentAt>=timeout){
                    stop=receivedAt>=plan.BudgetMs?"BUDGET_EXHAUSTED":"EXCHANGE_DEADLINE_EXCEEDED";
                    detail="LATE_RESPONSE";
                }
                else if(raw.Length==3&&raw[0]==0x7f&&raw[1]==request[0]&&raw[2]==0x78){
                    stop=detail="PENDING_WITHOUT_FINAL_RESPONSE";
                }
                else if(plan.RawOnly&&phase=="SAMPLE"){
                    if(raw.Length<3||legacy&&raw.Length>7)throw new InvalidDataException("Invalid raw response envelope.");
                    if(raw.Length==3&&raw[0]==0x7f&&raw[1]==1&&raw[2] is not (0 or 0x78)){
                        status="NEGATIVE";detail=$"NRC_{raw[2]:X2}";
                    }else if(raw[0]==0x41&&raw[1]==request[1]){
                        status="RAW";detail="RAW_UNINTERPRETED";
                    }else throw new InvalidDataException("Wrong raw response service or PID.");
                }
                else{
                    evidence=J1979CampaignSemantics.DecodeObservation(request,raw);
                    if(evidence is null)throw new InvalidDataException("Uncorrelated response.");
                    status=evidence.Shape;
                    if(status=="NEGATIVE"){
                        var nrc=ObdJ1979Transaction.Decode(request,raw).NegativeResponseCode;
                        detail=$"NRC_{nrc:X2}";
                    }else if(phase=="SCALING"&&status is ("RAW" or "PASSED") &&
                        !ObdJ1979ScalingContext.ValidConfiguration(request[1],raw.AsSpan(2))){
                        throw new InvalidDataException("Invalid ECU measurement configuration.");
                    }else if(phase=="SAMPLE"&&status is ("RAW" or "PASSED") &&
                        pid is byte trimPid&&ObdJ1979OperatingContext.IsTrim(trimPid)){
                        multi=ObdJ1979OperatingContext.LiveSignals(request,raw,layout??BuildLayout())
                            ?? throw new InvalidDataException("Invalid fuel trim response.");
                        if(multi.Count<raw.Length-2)detail="UPPER_BANK_UNVERIFIED";
                    }else if(phase=="SAMPLE"&&status is ("RAW" or "PASSED") &&
                        pid is byte selected&&ObdJ1979MultiSignal.Width(selected) is not null){
                        if(ObdJ1979Status.Width(selected) is not null &&
                            ObdJ1979Status.DecodeResponse(request,raw) is null)
                            throw new InvalidDataException("Invalid categorical fields in multi-signal response.");
                        multi=ObdJ1979MultiSignal.DecodeResponse(request,raw)
                            ?? throw new InvalidDataException("Invalid multi-signal response.");
                        if(scaling is not null&&ObdJ1979ScalingContext.Dependency(selected) is not null){
                            var contextual=scaling.Decode(request,raw);
                            if(contextual is null||contextual.Signals.Count!=multi.Count||
                                contextual.Signals.Any(x=>x.Number is null))
                                throw new InvalidDataException("Missing ECU scaling.");
                            multi=multi.Select((signal,index)=>signal with {Number=contextual.Signals[index].Number!.Value}).ToArray();
                        }
                    }else if(phase=="SAMPLE"&&status=="PASSED"){
                        value=ObdJ1979PidValues.Decode(request,raw);
                        if(value is null||value.Pid!=pid||value.Mode!=1)throw new InvalidDataException("Uncorrelated measurement.");
                        if(scaling is not null&&ObdJ1979ScalingContext.Dependency(value.Pid) is not null){
                            if(scaling.Decode(request,raw)?.Signals.Single().Number is not double number)
                                throw new InvalidDataException("Missing ECU scaling.");
                            value=value with {Number=number};
                        }
                    }
                }
                }
            }catch(OperationCanceledException){stop=detail="CANCELLED";status="NOT_TESTED";evidence=null;value=null;multi=null;}
            catch(TimeoutException){status="TIMEOUT";detail="TIMEOUT";if(Remaining()<=0)stop=BudgetReason();}
            catch(InvalidDataException){status="FAILED";stop=detail="INVALID_APPLICATION_RESPONSE";evidence=null;value=null;multi=null;}
            catch(Exception e) when(e is IOException or ArgumentException or InvalidOperationException){
                status="FAILED";stop="TRANSPORT_OR_CONTEXT_ERROR";detail=e.GetType().Name;evidence=null;value=null;multi=null;
            }
            var elapsed=Elapsed();
            if(clockRegressed){
                stop=detail="CLOCK_REGRESSED";status="FAILED";raw=null;
                evidence=null;value=null;multi=null;
            }
            var row=new Observation(phase,cycle,pid,Convert.ToHexString(request),
                raw is null?null:Convert.ToHexString(raw),begun,elapsed,elapsed-begun,status,detail,value,evidence,multi);
            if(phase=="SAMPLE"){
                observations.Add(row);
                stats[pid!.Value].Add(row);
                foreach(var signal in multi??[]){
                    var key=(signal.Pid,signal.Name);
                    if(!channels.TryGetValue(key,out var accumulator)){
                        accumulator=new(signal);channels.Add(key,accumulator);
                    }
                    accumulator.Add(signal,elapsed);
                }
                onObservation?.Invoke(row);
            }else admission.Add(row);
            return row;
        }
        bool Identity(string phase){
            var row=Query([9,2],phase);
            if(row is null||stop is not null)return false;
            string? observed=null;
            if(row.Status=="PASSED"&&row.ResponseHex is not null)
                observed=ObdJ1979Vin.DecodeIsoTp(Convert.FromHexString(row.ResponseHex));
            if(phase=="INITIAL_VIN")vin=observed;
            if(observed!=plan.ExpectedVin){
                stop=observed is null?"VIN_UNVERIFIED":"VIN_MISMATCH";return false;
            }
            lastIdentity=Elapsed();
            return true;
        }
        void Inventory(){
            for(int basePid=0;basePid<=0xE0;basePid+=32){
                var req=new byte[]{1,(byte)basePid};
                var row=Query(req,"INVENTORY");
                if(row is null||stop is not null)return;
                if(row.Status!="PASSED"||row.ResponseHex is null)break;
                var page=ObdJ1979PidSupport.Decode(req,Convert.FromHexString(row.ResponseHex));
                pages.Add(page);
                advertised.UnionWith(page.SupportedPids.Where(x=>x%32!=0));
                if(!page.HasNextPage){inventoryComplete=true;break;}
                if(plan.Pids.All(advertised.Contains)&&(requiredConfigs.Length==0||basePid>=0x40))break;
            }
            if(!plan.Pids.All(advertised.Contains))stop="SELECTED_PID_NOT_VERIFIED";
        }
        bool Pause(long target){
            while(Active()){
                long left=target-Elapsed();
                if(left<=0)return true;
                long before=Elapsed();
                long remaining=Remaining();
                if(remaining<=0){stop=BudgetReason();return false;}
                delay((int)Math.Min(200,Math.Min(left,remaining)));
                if(Elapsed()<=before){stop=clockRegressed?"CLOCK_REGRESSED":"CLOCK_STALLED";return false;}
            }
            return false;
        }
        try{
            if(Identity("INITIAL_VIN"))Inventory();
            if(stop is null&&requiredConfigs.Length>0){
                foreach(int config in requiredConfigs){
                    if(advertised.Contains((byte)config))Query([1,(byte)config],"SCALING");
                    if(stop is not null)break;
                }
                scaling=BuildScaling();
                if(stop is null&&scaling.Configurations.Any(c=>requiredConfigs.Contains(c.Pid)&&c.State=="UNVERIFIED"))
                    stop="SCALING_UNVERIFIED";
            }
            if(stop is null&&needsTrim){
                if(advertised.Contains(0x1D))Query([1,0x1D],"TRIM_LAYOUT");
                layout=BuildLayout();
            }
            if(stop is null){
                long next=Elapsed();
                for(int cycle=1;cycle<=plan.Cycles;cycle++){
                    if(!Pause(next))break;
                    if(lastIdentity.HasValue&&Elapsed()-lastIdentity.Value>=30000&&!Identity("PERIODIC_VIN"))break;
                    long actual=Elapsed();
                    bool done=true;
                    foreach(var pid in plan.Pids){
                        var row=Query([1,pid],"SAMPLE",cycle,pid);
                        if(row is null||stop is not null){done=false;break;}
                    }
                    if(!done)break;
                    completedCycles++;
                    next=Math.Max(actual+plan.IntervalMs,Elapsed());
                }
            }
            if(stop is null&&completedCycles==plan.Cycles)Identity("FINAL_VIN");
            if(stop is null){
                if(plan.RawOnly){
                    if(plan.Pids.Any(pid=>!observations.Any(row=>row.Pid==pid&&row.Status=="RAW")))
                        stop="SELECTED_RAW_PID_NO_RESPONSE";
                }else if(!observations.Any(x=>x.Measurement is not null||x.MultiSignals is {Count:>0}))
                    stop="NO_VERIFIED_MEASUREMENT";
            }
        }catch(OperationCanceledException){stop="CANCELLED";}
        catch(Exception e) when(e is IOException or InvalidDataException or ArgumentException or InvalidOperationException){
            stop="CONTEXT_OR_SINK_ERROR";
        }
        long total=Elapsed();
        if(clockRegressed&&stop is null)stop="CLOCK_REGRESSED";
        return new(plan.ExpectedVin,vin,plan.Pids,advertised.ToArray(),pages.ToArray(),inventoryComplete,
            plan.Cycles,completedCycles,plan.IntervalMs,plan.BudgetMs,admission.ToArray(),observations.ToArray(),
            plan.Pids.Select(pid=>stats[pid].Report()).ToArray(),stop is null&&completedCycles==plan.Cycles,stop,total){
                RawOnly=plan.RawOnly,
                TrimLayout=needsTrim?layout??BuildLayout():null,
                ScalingConfiguration=requiredConfigs.Length==0?null:(scaling??BuildScaling()).Configurations,
                MultiSignalSummary=channels.OrderBy(x=>x.Key.Pid).ThenBy(x=>x.Key.Name,StringComparer.Ordinal)
                    .Select(x=>x.Value.Report(stats[(byte)x.Key.Pid].Report().Attempted)).ToArray()
            };
    }

    internal static IEnumerable<string> Csv(Result report)
    {
        static string Escape(string? field)=>field is null?"":"\""+field.Replace("\"","\"\"")+"\"";
        static string Number(double? value)=>value?.ToString("R",CultureInfo.InvariantCulture)??"";
        bool multi=!report.RawOnly&&report.SelectedPids.Any(pid=>ObdJ1979MultiSignal.Width(pid) is not null||ObdJ1979OperatingContext.IsTrim(pid));
        const string header="cycle,pid_hex,started_elapsed_ms,elapsed_ms,duration_ms,status,value,unit,request_hex,response_hex,detail";
        yield return multi?header+",signal_name,raw_encoded":header;
        foreach(var row in report.Observations){
            string Build(double? value,string? unit,string? name,long? raw){
                string fields=string.Join(",",row.Cycle?.ToString(CultureInfo.InvariantCulture),row.Pid?.ToString("X2"),
                    row.StartedElapsedMs.ToString(CultureInfo.InvariantCulture),row.ElapsedMs.ToString(CultureInfo.InvariantCulture),
                    row.DurationMs.ToString(CultureInfo.InvariantCulture),Escape(row.Status),Number(value),
                    Escape(unit),Escape(row.RequestHex),Escape(row.ResponseHex),Escape(row.Detail));
                return multi?fields+","+Escape(name)+","+raw?.ToString(CultureInfo.InvariantCulture):fields;
            }
            if(row.MultiSignals is {Count:>0} signals){
                foreach(var signal in signals)
                    yield return Build(signal.Number,signal.Unit,signal.Name,signal.RawEncoded);
            }else yield return Build(row.Measurement?.Number,row.Measurement?.Unit,row.Measurement?.Name,null);
        }
    }
}
