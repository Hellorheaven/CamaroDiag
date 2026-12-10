using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

internal static class ObdJ1979FreezeSelfTests
{
    private const string Vin = "1G1FA1E30D1234567";
    private static byte[] VinReply(string vin = Vin) =>
        new byte[]{0x49,2,1}.Concat(Encoding.ASCII.GetBytes(vin)).ToArray();

    private static byte[] Reply(byte[] request)
    {
        if (request.SequenceEqual(new byte[]{9,2})) return VinReply();
        var payload = request[1] switch
        {
            0 => new byte[]{0x40,0x18,0,0},
            2 => new byte[]{3,1},
            12 => new byte[]{0x1f,0x40},
            13 => new byte[]{80},
            _ => throw new InvalidOperationException("Unexpected fixture request.")
        };
        return new byte[]{0x42,request[1],request[2]}.Concat(payload).ToArray();
    }

    public static int Run()
    {
        int checks = 0;
        void Assert(bool value,string label)
        {
            checks++;
            if (!value) throw new InvalidOperationException("J1979 freeze self-test: " + label);
        }
        void Reject(Action action,string label)
        {
            try { action(); }
            catch (ArgumentException) { checks++; return; }
            throw new InvalidOperationException("J1979 freeze self-test accepted: " + label);
        }
        var plan = new ObdJ1979FreezeCampaign.Plan(Vin,[0,1],[12,13,42],60000);
        List<string> requests = [];
        var result = ObdJ1979FreezeCampaign.Execute(plan, req =>
        {
            requests.Add(Convert.ToHexString(req));
            return new("RECEIVED",Reply(req),5,true);
        },() => requests.Count*5);
        Assert(result.Completed && result.IdentityRechecked && result.AllFramesStable,"complete explicit frames");
        Assert(result.Frames.Length==2 && result.Frames.All(frame=>frame.Status=="COMPLETE"),"per-frame completion");
        Assert(result.Frames.All(frame=>frame.UnadvertisedSelectedPids.SequenceEqual(new[]{42})),"per-frame missing PID");
        Assert(requests.SequenceEqual(new[]{"0902","020000","020200","020C00","020D00","020200",
            "020001","020201","020C01","020D01","020201","0902"}),"exact recipe order");
        Assert(result.Steps.Single(s=>s.RequestHex=="020C00").Status=="PASSED","standard scalar");
        Assert(result.Steps.Single(s=>s.RequestHex=="020C01").Status=="RAW","manufacturer raw");
        Assert(!result.Authenticated && !result.PhysicalVehicleVerified && !result.PermitsProgramming,"no provenance claim");

        var mismatch = ObdJ1979FreezeCampaign.Execute(plan,_ =>
            new("RECEIVED",VinReply("1G1FA1E30D7654321"),5,true));
        Assert(mismatch.StopReason=="VIN_MISMATCH" && mismatch.Steps.Length==1,"VIN mismatch blocks frame acquisition");
        var absent = ObdJ1979FreezeCampaign.Execute(plan,req=>new("RECEIVED",
            req.SequenceEqual(new byte[]{2,2,0}) ? new byte[]{0x42,2,0,0,0} : Reply(req),5,true));
        Assert(absent.Frames[0].Status=="ABSENT" && absent.Frames[0].ReadPids.Length==0,"zero trigger blocks reads");
        int triggerCount=0;
        var changed=ObdJ1979FreezeCampaign.Execute(plan,req=>new("RECEIVED",
            req.SequenceEqual(new byte[]{2,2,0}) && ++triggerCount==2
            ? new byte[]{0x42,2,0,3,2} : Reply(req),5,true));
        Assert(changed.Frames[0].Status=="CHANGED" && !changed.AllFramesStable &&
            !changed.Completed && changed.StopReason=="FREEZE_FRAME_INCOMPLETE",
            "trigger change prevents a falsely completed whole recipe");
        foreach(var requestHex in new[]{"","02","020D","020D0000","0904","080200"})
            foreach(var replyHex in new[]{"7F0278","7F0822","420D0050"})
            {
                var malformed=ObdJ1979FreezeCampaign.Classify(Convert.FromHexString(requestHex),
                    new("RECEIVED",Convert.FromHexString(replyHex),5,true));
                Assert(malformed.Status=="FAILED"&&malformed.Detail=="INVALID_FREEZE_REQUEST"&&malformed.Evidence is null,
                    "malformed request cannot supply a correlated NRC");
            }
        var wrong = ObdJ1979FreezeCampaign.Classify([2,13,1],new("RECEIVED",[0x42,13,0,80],5,true));
        Assert(wrong.Status=="FAILED" && wrong.Evidence is null,"wrong frame echo rejected");
        foreach(var (pid,width) in new (byte,int)[]{(3,2),(0x14,2),(0x41,4),(0x4F,4),(0x66,5),(0x88,13),(0xC6,8)}){
            byte[] request=[2,pid,0];
            foreach(int size in new[]{width-1,width,width+1}){
                byte[] response=[0x42,pid,0,..Enumerable.Repeat((byte)0xFF,size)];
                var row=ObdJ1979FreezeCampaign.Classify(request,new("RECEIVED",response,5,true));
                Assert(row.Status==(size==width?"RAW":"FAILED")&&
                    row.Detail==(size==width?"STORED_RAW_VALUE":"INVALID_PID_DATA_WIDTH"),
                    "standard frozen complex/status PID width must match the documented layout");
                Assert(row.Evidence is null||!row.Evidence.ContainsKey("measurement"),
                    "frozen context-dependent bytes must not acquire a live engineering value");
                Assert(ObdJ1979FreezeCampaign.Classify(request,new("RECEIVED",response,5,true),
                    historicalWidths:true).Status=="RAW","older structural freeze captures remain replayable");
                byte[] otherRequest=[2,pid,1];response[2]=1;
                Assert(ObdJ1979FreezeCampaign.Classify(otherRequest,new("RECEIVED",response,5,true)).Status=="RAW",
                    "explicit OEM frame keeps raw bytes without adopting standard frame layout");
            }
        }
        Assert(ObdJ1979FreezeCampaign.Classify([2,0xAD,0],new("RECEIVED",[0x42,0xAD,0,0xFF],5,true)).Status=="RAW",
            "unknown standard-frame definition remains raw, not a decoded value");
        List<string> invalidRequests = [];
        var invalid = ObdJ1979FreezeCampaign.Execute(plan,req =>
        {
            invalidRequests.Add(Convert.ToHexString(req));
            return new("RECEIVED",req.SequenceEqual(new byte[]{2,0,0})
                ? new byte[]{0x42,1,0,0,0,0,0} : Reply(req),5,true);
        });
        Assert(invalid.StopReason=="INVALID_APPLICATION_RESPONSE" &&
            !invalid.Completed && invalidRequests.SequenceEqual(new[]{"0902","020000"}),
            "malformed Mode 02 payload prevents continuing with another ECU query");
        List<string> pendingRequests = [];
        var pending=ObdJ1979FreezeCampaign.Execute(plan,req=>
        {
            pendingRequests.Add(Convert.ToHexString(req));
            return new("RECEIVED",req.SequenceEqual(new byte[]{2,0,0})
                ? new byte[]{0x7F,2,0x78} : Reply(req),5,true);
        });
        Assert(!pending.Completed && pending.StopReason=="PENDING_WITHOUT_FINAL_RESPONSE" &&
            pendingRequests.SequenceEqual(new[]{"0902","020000"}) &&
            pending.Steps[^1].Status=="NOT_TESTED",
            "pending NRC 78 cannot initiate a new freeze frame transaction");
        long resetClock=100;
        int clockSends=0;
        var clockReset=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>{
            clockSends++;
            resetClock=99;
            return VinReply();
        },()=>{},monotonicMs:()=>resetClock);
        Assert(!clockReset.Completed && clockReset.StopReason=="CLOCK_REGRESSED" &&
            clockSends==1 && clockReset.Steps.Single().ResponseHex is null,
            "monotonic clock regression discards the received VIN and stops the ECU");
        foreach (long delay in new long[]{2500,2501})
        {
            long tick=100;
            int sends=0;
            var late=ObdJ1979FreezeCampaign.Run(plan,(_,timeout)=>{
                Assert(timeout==2500,"individual timeout passed to adapter");
                sends++;
                tick+=delay;
                return VinReply();
            },()=>{},monotonicMs:()=>tick);
            Assert(sends==1 && !late.Completed && late.InitialVin is null &&
                late.Steps.Single().TransportOutcome=="LATE_RESPONSE" &&
                late.Steps.Single().Status=="NOT_TESTED" &&
                late.Steps.Single().ResponseHex==Convert.ToHexString(VinReply()),
                "VIN received at or after individual deadline retained as evidence only");
        }
        long impossibleTick=100;
        var impossible=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>{
            impossibleTick+=3600001L;
            return VinReply();
        },()=>{},monotonicMs:()=>impossibleTick);
        Assert(!impossible.Completed&&impossible.StopReason=="CLOCK_REGRESSED"&&
            impossible.Steps.Single().ResponseHex is null&&impossible.DurationMs is >=0 and <=3600000&&
            impossible.Steps.Single().DurationMs<=impossible.DurationMs,
            "impossible clock jump cannot create unbounded freeze evidence");
        long beforeDispatch=100;
        int forbiddenSends=0;
        var rollback=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>{
            forbiddenSends++;return VinReply();
        },()=>{},monotonicMs:()=>beforeDispatch,requestTimeout:_=>{
            beforeDispatch=99;return 2500;
        });
        Assert(forbiddenSends==0&&rollback.StopReason=="CLOCK_REGRESSED"&&
            !rollback.Steps.Single().TransmissionAttempted,
            "clock rollback before dispatch never transmits");
        long timelyTick=100;
        var timely=ObdJ1979FreezeCampaign.Run(plan,(request,timeout)=>{
            timelyTick+=timeout-1;
            return Reply(request);
        },()=>{},monotonicMs:()=>timelyTick);
        Assert(timely.Completed && timely.AllFramesStable && timely.InitialVin==Vin,
            "reply before individual deadline remains valid");
        var budget=ObdJ1979FreezeCampaign.Execute(plan,_=>new("BUDGET",null,0,false));
        Assert(budget.StopReason=="BUDGET_EXHAUSTED" && !budget.Steps[0].TransmissionAttempted,"pre-TX budget exhaustion");
        var cancelled=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>throw new OperationCanceledException(),()=>{});
        Assert(cancelled.StopReason=="CANCELLED","cancel without retry");
        int attemptedReads=0;
        var localDeadline=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>{
            attemptedReads++;return VinReply();},()=>{},requestTimeout:_=>99);
        Assert(localDeadline.StopReason=="CONTEXT_CHANGED"&&attemptedReads==0&&
            !localDeadline.Steps[0].TransmissionAttempted,
            "invalid local timeout never reaches adapter");
        bool current=true;
        var changedDuringRead=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>{
            attemptedReads++;current=false;return VinReply();
        },()=>{if(!current)throw new InvalidOperationException("Vehicle changed");});
        Assert(changedDuringRead.StopReason=="CONTEXT_CHANGED"&&
            changedDuringRead.Steps[0].TransmissionAttempted&&
            changedDuringRead.Steps[0].ResponseHex is null&&
            changedDuringRead.InitialVin is null,
            "revoked route cannot accept a valid VIN from the old ECU");
        current=true;
        var timeoutAfterRevoke=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>{
            current=false;throw new TimeoutException();
        },()=>{if(!current)throw new InvalidOperationException("ECU changed");});
        Assert(timeoutAfterRevoke.StopReason=="CONTEXT_CHANGED"&&
            timeoutAfterRevoke.Steps[0].TransmissionAttempted,
            "timeout after session revocation is not a repeatable read");
        var ordinaryTimeout=ObdJ1979FreezeCampaign.Run(plan,(_,_)=>throw new TimeoutException(),()=>{});
        Assert(ordinaryTimeout.Steps[0].TransportOutcome=="TIMEOUT"&&
            ordinaryTimeout.Steps[0].TransmissionAttempted,
            "ordinary ECU timeout remains distinguishable from route revocation");
        foreach (var request in new byte[][]{[4],[8,0],[0x22,0xf1,0x90],[2,13,2]})
            Assert(!ObdJ1979FreezeCampaign.Allows(request,plan.Frames),"deny outside explicit read scope");
        Reject(()=> (plan with { Frames=[0,0] }).Validate(),"duplicate frame");
        Reject(()=> (plan with { SelectedPids=[2] }).Validate(),"trigger as data PID");
        Reject(()=> (plan with { SelectedPids=[32] }).Validate(),"bitmap as data PID");
        string[] args=[ObdJ1979FreezeCli.Command,"--adapter-index","0","--protocol","33","--tx","7E0",
            "--rx","7E8","--vin",Vin,"--frame","00","--frame","01","--pid","0C",
            "--confirm-physical-channel","--output","freeze-test.json"];
        var parsed=ObdJ1979FreezeCli.Parse(args);
        Assert(parsed.Plan.Frames.SequenceEqual(new[]{0,1}) && parsed.Plan.SelectedPids.SequenceEqual(new[]{12}),"CLI explicit scope");
        Reject(()=>ObdJ1979FreezeCli.Parse(args.Where(a=>a!="--confirm-physical-channel").ToArray()),"missing confirmation");
        Reject(()=>ObdJ1979FreezeCli.Parse(args.Concat(new[]{"--frame","00"}).ToArray()),"duplicate CLI frame");
        var report=new ObdJ1979FreezeCli.Report("camarodiag-functional-j1979-freeze-v1","SAE-J1979",
            "WINDOWS_J2534_ISOTP","test","fixture",33,"7E0","7E8",true,
            DateTimeOffset.UnixEpoch,DateTimeOffset.UnixEpoch,null,result);
        using var json=JsonDocument.Parse(ObdJ1979FreezeCli.Encode(report));
        Assert(json.RootElement.GetProperty("execution_completed").GetBoolean(),"portable completion");
        Assert(json.RootElement.GetProperty("result").GetProperty("plan").GetProperty("frames").GetArrayLength()==2,
            "portable integer array");
        return checks;
    }
}
