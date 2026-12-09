namespace CamaroDiag.J2534Bridge;

/// <summary>J1979-DA OCT2011 Annex F table F1. No transport or authorization.</summary>
internal static class ObdJ1979Mode08Definition
{
    internal const string Reference = "SAE-J1979DA-2011-F1";
    internal enum TidStatus { UNKNOWN, UNSUPPORTED, SUPPORTED_VERIFIED, PROVISIONAL_UNVERIFIED, SPEC_INCOMPLETE }
    internal sealed record TidEvent(byte Tid,TidStatus Status,byte? Nrc,string Reason,string RawResponse)
    {
        public bool RetryAllowed=>false;
        public bool ExecutionAuthorized=>false;
    }
    // One application bitmap page, independent of transport authorization.
    internal static bool? BitmapSupport(int tid,int basis,bool legacy,ReadOnlySpan<byte> payload)
    {
        int offset=legacy?3:2;
        if(basis<0||basis>0xe0||basis%32!=0||tid<=basis||tid>basis+31||
            payload.Length!=offset+4||payload[0]!=0x48||payload[1]!=basis||
            (legacy&&payload[2]!=0)||(basis==0xe0&&(payload[^1]&1)!=0))return null;
        int bit=tid-basis-1;
        return (payload[offset+bit/8]&(0x80>>(bit%8)))!=0;
    }
    internal static TidEvent[] InventoryEvents(string? raw,bool accepted,byte basis=0,bool legacy=false)
    {
        if(basis%32!=0)return [];
        byte[]? pdu=null;
        if(accepted&&raw is not null&&raw.Length==(legacy?14:12)){
            try{pdu=Convert.FromHexString(raw);}catch(FormatException){}
        }
        bool verified=pdu is not null&&BitmapSupport(basis+1,basis,legacy,pdu).HasValue;
        bool Advertised(int bit)=>verified&&BitmapSupport(basis+bit+1,basis,legacy,pdu!)==true;
        return Enumerable.Range(0,31).Where(bit=>(basis==0&&bit<3)||Advertised(bit))
            .Select(bit=>new TidEvent((byte)(basis+bit+1),
                Status((byte)(basis+bit+1),verified?Advertised(bit):null),
                null,"INVENTORY_ONLY",raw??"")).ToArray();
    }
    internal static TidStatus Status(byte tid,bool? advertised)=>tid==0||tid%32==0||advertised is null
        ?TidStatus.UNKNOWN:advertised==false?TidStatus.UNSUPPORTED:
        tid==1?TidStatus.SUPPORTED_VERIFIED:TidStatus.PROVISIONAL_UNVERIFIED;

    // Caller must correlate the original request and the sole responder.
    // The negative response carries no TID. Never infer a missing parameter
    // or launch SecurityAccess from the NRC alone.
    internal static TidEvent ObserveTid(byte tid,bool? advertised,string raw,ReadOnlySpan<byte> pdu,
        bool correlated=false)
    {
        byte? nrc=correlated&&tid!=0&&tid%32!=0&&pdu.Length==3&&pdu[0]==0x7f&&pdu[1]==8&&pdu[2]!=0
            ?pdu[2]:null;
        var status=nrc switch {
            0x11 or 0x12=>TidStatus.UNSUPPORTED,
            0x13 or 0x31=>TidStatus.SPEC_INCOMPLETE,
            _=>Status(tid,advertised)
        };
        var reason=nrc switch {
            0x11=>"SERVICE_NOT_SUPPORTED",0x12=>"SUBFUNCTION_NOT_SUPPORTED",
            0x13=>"INVALID_LENGTH_OR_FORMAT",0x31=>"REQUEST_OUT_OF_RANGE",
            0x22=>"CONDITIONS_NOT_CORRECT",0x33=>"SECURITY_ACCESS_DENIED",
            0x78=>"RESPONSE_PENDING",null=>"UNVERIFIED_RESPONSE",_=>"ECU_REFUSAL"
        };
        return new(tid,status,nrc,reason,raw);
    }
    internal static string? Key(byte tid) => tid switch
    {
        1 => "evap-leak-test-preparation",
        2 => "diesel-particulate-filter-regeneration-request",
        _ => null
    };
    // Documentary recognition is not an implemented control wire contract.
    internal static string? DocumentaryKey(byte tid)=>tid==3
        ?"inducement-system-reinitialization":Key(tid);
    // F1 application PDU only; no permission or transport is implied.
    internal static byte[]? RequestPayload(byte tid,bool legacy)
    {
        if(Key(tid) is null)return null;
        return legacy ? [8,tid,0,0,0,0,0] : [8,tid];
    }
    internal static Reply ClassifyExchange(ReadOnlySpan<byte> request,bool legacy,ReadOnlySpan<byte> response)
    {
        if(request.Length<2||RequestPayload(request[1],legacy) is not { } expected||
            !request.SequenceEqual(expected))
            return new("UNCERTAIN","INVALID_OR_INCOMPLETE_REQUEST");
        return Classify(request[1],legacy,response);
    }
    internal sealed record Reply(string Outcome, string? Reason = null);

    // Raw, correlated observations from one ECU in one capture only.
    internal sealed record DpfObservation(byte[] Request,byte[]? Response,bool Accepted);
    internal sealed record DpfAssessment(string Support,int? FuelType,string Regeneration,
        string RegenerationType,int? SpeedKmh,double? Rpm,IReadOnlyList<ObdJ1979MultiSignal.Signal> Measurements)
    {
        public bool ActivationAuthorized => false;
        public string Reason => Support=="NOT_ADVERTISED"?"TID_02_NOT_ADVERTISED":
            Support!="ADVERTISED"?"TID_02_UNVERIFIED":
            Regeneration=="IN_PROGRESS"?"REGENERATION_ALREADY_IN_PROGRESS":
            FuelType is null||Regeneration=="UNVERIFIED"||SpeedKmh is null||Rpm is null?
                "OPERATING_EVIDENCE_INCOMPLETE":"OEM_CONDITIONS_REQUIRED";
    }

    // The caller must correlate the two observations. No inference of cause or completion.
    internal static string CompareDpfState(DpfAssessment first,DpfAssessment second)
    {
        if(first.Support!="ADVERTISED"||second.Support!="ADVERTISED"||
            first.FuelType is null||second.FuelType is null)return "INSUFFICIENT_EVIDENCE";
        if(first.FuelType!=second.FuelType)return "FUEL_TYPE_CHANGED";
        if(first.Regeneration is not ("IN_PROGRESS" or "NOT_IN_PROGRESS")||
            second.Regeneration is not ("IN_PROGRESS" or "NOT_IN_PROGRESS"))return "INSUFFICIENT_EVIDENCE";
        if(first.Regeneration==second.Regeneration)return "NO_OBSERVED_STATE_CHANGE";
        return second.Regeneration=="IN_PROGRESS"?"OBSERVED_INACTIVE_TO_ACTIVE":"OBSERVED_ACTIVE_TO_INACTIVE";
    }

    private static readonly byte[] DpfMeasurementPids=[0x78,0x79,0x7A,0x7B,0x7C,0x86,0x8B,0x98,0x99,0xC6];
    internal static bool IsDpfEvidencePid(byte pid)=>pid is 0x51 or 0x0D or 0x0C||DpfMeasurementPids.Contains(pid);

    // Documentary assessment only. A matching bitmap and live PID values
    // are not the manufacturer's regeneration admission/stop criteria.
    internal static DpfAssessment AssessDpf(IReadOnlyList<DpfObservation> observations,bool legacy=false)
    {
        byte[]? Read(byte[] request,byte[] prefix,int length)
        {
            var rows=observations.Where(row=>row.Request.AsSpan().SequenceEqual(request)).ToArray();
            if(rows.Length!=1||!rows[0].Accepted||rows[0].Response is not { } data||
                data.Length!=length||!data.AsSpan(0,prefix.Length).SequenceEqual(prefix))return null;
            return data;
        }
        var bitmap=legacy?Read([8,0,0,0,0,0,0],[0x48,0,0],7):
            Read([8,0],[0x48,0],6);
        string support=bitmap is null?"UNVERIFIED":BitmapSupport(2,0,legacy,bitmap) switch {
            true=>"ADVERTISED",false=>"NOT_ADVERTISED",null=>"UNVERIFIED"};
        int? fuel=Read([1,0x51],[0x41,0x51],3)?[2];
        var aftertreatment=Read([1,0x8B],[0x41,0x8B],9);
        // B118: support and reserved bits are independent of data values.
        var states=aftertreatment is null?null:ObdJ1979Status.DecodeResponse([1,0x8B],aftertreatment);
        string regeneration=states?.SingleOrDefault(s=>s.Name=="dpf-regeneration")?.State switch
        {
            "ACTIVE"=>"IN_PROGRESS",
            "INACTIVE"=>"NOT_IN_PROGRESS",
            _=>"UNVERIFIED"
        };
        string type=states?.SingleOrDefault(s=>s.Name=="dpf-regeneration-type")?.State??"UNVERIFIED";
        int? speed=Read([1,0x0D],[0x41,0x0D],3)?[2];
        var rpm=Read([1,0x0C],[0x41,0x0C],4);
        var measurements=new List<ObdJ1979MultiSignal.Signal>();
        foreach(var pid in DpfMeasurementPids){
            if(ObdJ1979MultiSignal.Width(pid) is not int width)continue;
            var raw=Read([1,pid],[0x41,pid],width+2);
            if(raw is null)continue;
            var signals=ObdJ1979MultiSignal.DecodeResponse([1,pid],raw);
            if(signals is not null)measurements.AddRange(signals);
        }
        return new(support,fuel,regeneration,type,speed,rpm is null?null:(rpm[2]*256+rpm[3])/4.0,
            measurements.AsReadOnly());
    }
    // J1979-DA OCT2011 B115. Only independently correlated observations
    // within one block or across retained 10,000 km rotations. No reset or repair authorization.
    internal static string AuditScrHistory(byte[] before,byte[] after,
        bool sameScopeAndChronologyVerified,int? distanceKm)
    {
        if(!sameScopeAndChronologyVerified||distanceKm is not int distance||distance<0)
            return "CONTEXT_UNVERIFIED";
        static int Word(byte[] p,int i)=>(p[i]<<8)|p[i+1];
        static bool Valid(byte[] p)=>ObdJ1979Status.DecodeResponse([1,0x88],p) is not null&&
            Word(p,7)<10000&&Word(p,5)<=Word(p,7)&&Word(p,9)<=10000&&
            Word(p,11)<=10000&&Word(p,13)<=10000;
        if(!Valid(before)||!Valid(after))return "INVALID_HISTORY_RECORD";
        long expected=(long)Word(before,7)+distance;
        if(expected>=40000)return "ROTATION_UNVERIFIED";
        if(expected>=20000){
            int rotations=(int)(expected/10000);
            if(Word(after,7)!=expected%10000)return "DISTANCE_COUNTER_MISMATCH";
            int completed=Word(after,7+2*rotations)-Word(before,5);
            if(completed<0||completed>10000-Word(before,7))return "ACTIVE_COUNTER_MISMATCH";
            static int Cause(byte[] p,int block)=>(p[3+block/2]>>(4*(block%2)))&0x0F;
            if((Cause(before,0)&~Cause(after,rotations))!=0)return "CURRENT_HISTORY_BITS_LOST";
            for(int block=1;block<=3-rotations;block++)
                if(Cause(before,block)!=Cause(after,block+rotations)||
                    Word(before,7+2*block)!=Word(after,7+2*(block+rotations)))
                    return "OLDER_HISTORY_CHANGED";
            return "CONSISTENT_RETAINED_HISTORY";
        }
        if(expected>=10000){
            if(Word(after,7)!=expected-10000)return "DISTANCE_COUNTER_MISMATCH";
            int completed=Word(after,9)-Word(before,5);
            if(completed<0||completed>10000-Word(before,7))return "ACTIVE_COUNTER_MISMATCH";
            if(((before[3]&0x0F)&~(after[3]>>4))!=0)return "CURRENT_HISTORY_BITS_LOST";
            if((before[3]>>4)!=(after[4]&0x0F)||(before[4]&0x0F)!=(after[4]>>4)||
                Word(before,9)!=Word(after,11)||Word(before,11)!=Word(after,13))
                return "OLDER_HISTORY_CHANGED";
            return "CONSISTENT_SINGLE_ROTATION";
        }
        if(Word(after,7)!=expected)return "DISTANCE_COUNTER_MISMATCH";
        int increment=Word(after,5)-Word(before,5);
        if(increment<0||increment>distance)return "ACTIVE_COUNTER_MISMATCH";
        if((before[3]&0x0F&~after[3])!=0)return "CURRENT_HISTORY_BITS_LOST";
        // Report a definite historical contradiction before an inconclusive change.
        if((before[3]&0xF0)!=(after[3]&0xF0)||before[4]!=after[4]||
            !before.AsSpan(9,6).SequenceEqual(after.AsSpan(9,6)))return "OLDER_HISTORY_CHANGED";
        if(distance==0&&(before[3]&0x0F)!=(after[3]&0x0F))
            return "STATIONARY_HISTORY_CHANGE_UNVERIFIED";
        return "CONSISTENT_WITHIN_BLOCK";
    }
    // Conditional review only: context and distance are declared, not authenticated.
    internal sealed record ScrHistoryReview(string Outcome,int DeclaredDistanceKm,string InducementTransition)
    {
        public bool ConditionalOnly=>true;
        public bool ContextVerified=>false;
        public bool ReinitializationVerified=>false;
    }
    internal static ScrHistoryReview ReviewScrHistoryHex(string before,string after,int distanceKm)
    {
        if(distanceKm<0)throw new ArgumentOutOfRangeException(nameof(distanceKm));
        static byte[] Bytes(string hex){
            if(hex.Length!=30||hex.Any(c=>!(c is >= '0' and <= '9' or >= 'A' and <= 'F')))
                throw new FormatException("Expected 15-byte uppercase application PDU");
            return Convert.FromHexString(hex);
        }
        var first=Bytes(before);var second=Bytes(after);
        var outcome=AuditScrHistory(first,second,true,distanceKm);
        bool a=(first[2]&0x80)!=0,b=(second[2]&0x80)!=0;
        var transition=outcome=="INVALID_HISTORY_RECORD"?"UNVERIFIED":
            a?(b?"OBSERVED_STILL_ACTIVE":"OBSERVED_ACTIVE_TO_INACTIVE"):
                (b?"OBSERVED_INACTIVE_TO_ACTIVE":"OBSERVED_STILL_INACTIVE");
        return new(outcome,distanceKm,transition);
    }
    internal static bool IsInducementEvidencePid(byte pid)=>pid is 0x85 or 0x88 or 0x94 or 0xC6 or 0xC8;
    internal sealed record InducementAssessment(string Support,
        IReadOnlyList<ObdJ1979Status.StatusValue> States,
        IReadOnlyList<ObdJ1979MultiSignal.Signal> Measurements,string? ScrHistoryPduHex=null)
    {
        public bool ActivationAuthorized=>false;
        public string Reason=>Support=="ADVERTISED"?"WIRE_CONTRACT_AND_OEM_CONDITIONS_REQUIRED":
            Support=="NOT_ADVERTISED"?"TID_03_NOT_ADVERTISED":"TID_03_UNVERIFIED";
    }
    // Correlated CAN observations only; no reinitialization command or proof.
    internal static InducementAssessment AssessInducement(IReadOnlyList<DpfObservation> observations,bool legacy=false)
    {
        byte[]? Read(byte mode,byte pid,int width)
        {
            var rows=observations.Where(row=>row.Request.Length==2&&row.Request[0]==mode&&row.Request[1]==pid).ToArray();
            if(rows.Length!=1||!rows[0].Accepted||rows[0].Response is not { } data||
                data.Length!=width+2||data[0]!=mode+0x40||data[1]!=pid)return null;
            return data;
        }
        // Legacy availability is not a verified TID 03 command contract.
        byte[]? bitmap;
        if(legacy){
            var rows=observations.Where(row=>row.Request.AsSpan().SequenceEqual(new byte[]{8,0,0,0,0,0,0})).ToArray();
            bitmap=rows.Length==1&&rows[0].Accepted&&rows[0].Response is {Length:7} data&&
                data[0]==0x48&&data[1]==0&&data[2]==0?data:null;
        }else bitmap=Read(8,0,4);
        string support=bitmap is null?"UNVERIFIED":BitmapSupport(3,0,legacy,bitmap) switch {
            true=>"ADVERTISED",false=>"NOT_ADVERTISED",null=>"UNVERIFIED"};
        var states=new List<ObdJ1979Status.StatusValue>();
        var measurements=new List<ObdJ1979MultiSignal.Signal>();
        var scr=Read(1,0x88,13);
        bool validScr=scr is not null&&AuditScrHistory(scr,scr,true,0)=="CONSISTENT_WITHIN_BLOCK";
        foreach(byte pid in new byte[]{0x85,0x88,0x94,0xC6,0xC8}){
            if(pid==0x88&&!validScr)continue;
            if(ObdJ1979Status.Width(pid) is int sw&&Read(1,pid,sw) is { } sr&&
                ObdJ1979Status.DecodeResponse([1,pid],sr) is { } decodedStates)
                states.AddRange(decodedStates);
            if(ObdJ1979MultiSignal.Width(pid) is int mw&&Read(1,pid,mw) is { } mr&&
                ObdJ1979MultiSignal.DecodeResponse([1,pid],mr) is { } decodedSignals)
                measurements.AddRange(decodedSignals);
        }
        var history=validScr?Convert.ToHexString(scr!):null;
        return new(support,states.AsReadOnly(),measurements.AsReadOnly(),history);
    }
    // Input must be a correlated single-ECU payload. ACK never proves completion.
    internal static Reply Classify(byte tid,bool legacy,ReadOnlySpan<byte> payload)
    {
        Reply uncertain = new("UNCERTAIN","INVALID_OR_INCOMPLETE_RESPONSE");
        if(Key(tid) is null)return uncertain;
        if(payload.Length==3&&payload[0]==0x7F&&payload[1]==8&&payload[2]!=0)
        {
            // Keep the historical UNCERTAIN outcome: pending is not final.
            if(payload[2]==0x78)return new("UNCERTAIN","NRC_78_PENDING");
            return new("REFUSED",$"NRC_{payload[2]:X2}");
        }
        if(payload.Length!=(legacy?7:2)||payload[0]!=0x48||payload[1]!=tid)
            return uncertain;
        if(!legacy)return new("ACKNOWLEDGED");
        for(var i=3;i<7;i++)if(payload[i]!=0)return uncertain;
        return payload[2]==0?new("ACKNOWLEDGED"):new("REFUSED",$"LEGACY_DATA_A_{payload[2]:X2}");
    }
}
