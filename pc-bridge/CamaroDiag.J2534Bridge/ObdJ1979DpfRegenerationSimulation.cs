using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>Offline fixture kernel only. No transport, production profile or
/// permission is connected. An ACK is not proof of regeneration completion.</summary>
internal sealed class ObdJ1979DpfRegenerationSimulation
{
    internal sealed record Scope(string Vin,string Responder,bool Legacy)
    {
        internal bool Valid => Regex.IsMatch(Vin,@"\A[A-HJ-NPR-Z0-9]{17}\z") &&
            (Legacy ? Regex.IsMatch(Responder,@"\A[0-9A-F]{2}\z") &&
                Responder is not ("00" or "F1" or "FF") :
                Regex.IsMatch(Responder,@"\A7E[8-F]\z") ||
                Regex.IsMatch(Responder,@"\A18DAF1[0-9A-F]{2}\z") &&
                Responder[^2..] is not ("F1" or "FE" or "FF"));
    }
    internal sealed record Preflight(Scope Scope,ObdJ1979Mode08Definition.DpfAssessment Baseline,
        long CapturedAtMs,long ValidUntilMs,bool ProfileConditionsMet,bool StopProcedureKnown,
        bool Consent,bool BaselinePersisted,bool IntentPersisted);
    internal enum Phase { NotTested,AwaitingReply,ResponsePending,Refused,Uncertain,
        Acknowledged,RegenerationObserved,ReturnToInactiveObserved,AcknowledgedReadbackUncertain }
    private readonly Scope scope;
    private readonly long deadline,readbackDeadline;
    private long lastTime=-1,lastEvidenceTime=-1;
    private byte[]? request;
    private ObdJ1979Mode08Definition.DpfAssessment? baseline,active;
    internal Phase State {get;private set;}
    internal string? Reason {get;private set;}
    internal bool Attempted {get;private set;}
    internal bool RetryAllowed=>false;
    internal bool PhysicalExecutionAuthorized=>false;
    internal bool CompletionVerified=>false;

    internal ObdJ1979DpfRegenerationSimulation(Scope scope,long deadline,long readbackDeadline)
    {
        if(!scope.Valid||deadline<=0||readbackDeadline<=deadline)throw new ArgumentException("Valid simulation scope and separate deadlines required.");
        this.scope=scope;this.deadline=deadline;this.readbackDeadline=readbackDeadline;
    }
    private static bool ValidOperatingEvidence(ObdJ1979Mode08Definition.DpfAssessment b)=>
        b.FuelType is >=0x01 and <=0x17 && b.SpeedKmh is >=0 and <=255 &&
        b.Rpm is double rpm && double.IsFinite(rpm)&&rpm>=0&&rpm<=16383.75;

    internal byte[]? Begin(Preflight p,long now)
    {
        if(Attempted)return null;
        var b=p.Baseline;
        if(p.Scope!=scope||now<0||p.CapturedAtMs<0||now<p.CapturedAtMs||
            now>=p.ValidUntilMs||now>=deadline||b.Support!="ADVERTISED"||
            b.Regeneration!="NOT_IN_PROGRESS"||!ValidOperatingEvidence(b)||
            !p.ProfileConditionsMet||!p.StopProcedureKnown||!p.Consent||
            !p.BaselinePersisted||!p.IntentPersisted){
            Reason="PREFLIGHT_NOT_ESTABLISHED";return null;
        }
        var payload=ObdJ1979Mode08Definition.RequestPayload(2,scope.Legacy)!;
        request=payload.ToArray();baseline=b;lastTime=lastEvidenceTime=now;Attempted=true;
        State=Phase.AwaitingReply;Reason=null;return payload;
    }
    internal void ObserveReply(Scope observed,ReadOnlySpan<byte> original,ReadOnlySpan<byte> response,long now)
    {
        if(State is not (Phase.AwaitingReply or Phase.ResponsePending))return;
        if(observed!=scope||now<lastTime||now>=deadline||request is null||!original.SequenceEqual(request)){
            Interrupt("RESPONSE_CONTEXT_UNVERIFIED");return;
        }
        lastTime=lastEvidenceTime=now;
        var reply=ObdJ1979Mode08Definition.ClassifyExchange(original,scope.Legacy,response);
        Reason=reply.Reason;
        State=reply.Outcome switch {
            "ACKNOWLEDGED"=>Phase.Acknowledged,"REFUSED"=>Phase.Refused,
            _ when reply.Reason=="NRC_78_PENDING"=>Phase.ResponsePending,_=>Phase.Uncertain
        };
    }
    internal void ObserveReadback(Scope observed,ObdJ1979Mode08Definition.DpfAssessment observation,long now)
    {
        if(State is not (Phase.Acknowledged or Phase.RegenerationObserved))return;
        if(observed!=scope||now<lastTime||now<=lastEvidenceTime||now>=readbackDeadline||!ValidOperatingEvidence(observation)){
            Interrupt("READBACK_CONTEXT_UNVERIFIED");return;
        }
        var first=active??baseline!;
        lastTime=lastEvidenceTime=now;
        switch(ObdJ1979Mode08Definition.CompareDpfState(first,observation)){
            case "OBSERVED_INACTIVE_TO_ACTIVE":active=observation;State=Phase.RegenerationObserved;break;
            case "OBSERVED_ACTIVE_TO_INACTIVE":State=Phase.ReturnToInactiveObserved;break;
            case "NO_OBSERVED_STATE_CHANGE":break;
            default:Interrupt("READBACK_EVIDENCE_INCOMPLETE");break;
        }
    }
    internal void AdvanceTime(long now)
    {
        bool waiting=State is Phase.AwaitingReply or Phase.ResponsePending;
        bool reading=State is Phase.Acknowledged or Phase.RegenerationObserved;
        if(!waiting&&!reading)return;
        if(now<lastTime)Interrupt("CLOCK_REGRESSION");
        else if(waiting&&now>=deadline)Interrupt("RESPONSE_DEADLINE_EXPIRED");
        else if(reading&&now>=readbackDeadline)Interrupt("READBACK_DEADLINE_EXPIRED");
        else lastTime=now;
    }
    internal void Interrupt(string detail)
    {
        if(State is Phase.AwaitingReply or Phase.ResponsePending)State=Phase.Uncertain;
        else if(State is Phase.Acknowledged or Phase.RegenerationObserved)State=Phase.AcknowledgedReadbackUncertain;
        else return;
        Reason=detail;
    }
}
