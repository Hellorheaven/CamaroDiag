namespace CamaroDiag.J2534Bridge;

internal static class NativeQualifiedTransactionsTests
{
    // All IDs and identities in this file are synthetic. No hardware.
    private static readonly NativeQualifiedTransactions.Identity Identity=
        new("1G1FA1RXXR0123456","E39","fixture-hw",12648907,"fixture-cal","fixture-cvn");
    private sealed class ParameterFake(int mode):NativeQualifiedTransactions.IParameterSession
    {
        internal int Writes,Reads,Backups;
        private bool entered,changed;
        public bool SameConnection=>entered&&!(mode==5&&Writes>0);
        public bool OwnerStationaryAndConsented=>mode!=6&&!(mode==7&&Reads>=2);
        public T Exclusive<T>(Func<T> callback)
        {
            if(entered)throw new InvalidOperationException("Nested session");
            entered=true;try{return callback();}finally{entered=false;}
        }
        public NativeQualifiedTransactions.Identity? ReadIdentity()
        {
            if(mode==8)throw new IOException("Synthetic identity failure");
            return entered?changed?Identity with {Cvn="changed-cvn"}:Identity:null;
        }
        public byte[] Exchange(byte[] request,int timeoutMs)
        {
            if(!entered||timeoutMs<=0)throw new InvalidOperationException("Out of session");
            if(request.AsSpan().SequenceEqual(new byte[]{0x22,0x12,0x34}))
            {
                ++Reads;
                return [0x62,0x12,0x34,(byte)(mode==2&&Reads==2?2:changed&&mode!=4?1:0)];
            }
            if(!request.AsSpan().SequenceEqual(new byte[]{0x3B,0xA1,1}))
                throw new InvalidOperationException("Unexpected fixture request");
            ++Writes;changed=true;
            return mode==3?[0x7F,0x3B,0x31]:[0x7B,0xA1];
        }
        public bool PersistOriginal(NativeQualifiedTransactions.Parameter definition,byte[] original)
        {
            ++Backups;
            return entered&&mode!=1&&definition.Editor==201&&original.AsSpan().SequenceEqual(new byte[]{0});
        }
    }
    private sealed class ActuatorFake(int mode):NativeQualifiedTransactions.IActuatorSession
    {
        internal readonly List<byte[]> Requests=[];
        private bool entered;
        public bool SameConnection=>entered&&!(mode==4&&Requests.Count>0);
        public T Exclusive<T>(Func<T> callback){entered=true;try{return callback();}finally{entered=false;}}
        public bool FreshAdmission(NativeQualifiedTransactions.Actuator action)=>entered&&mode!=5;
        public byte[] Exchange(byte[] request,int timeoutMs)
        {
            if(!SameConnection||timeoutMs<=0)throw new InvalidOperationException();
            Requests.Add(request.ToArray());
            if(request.AsSpan().SequenceEqual(new byte[]{0xAE,0x63,1}))return mode switch {
                2=>[0x7F,0xAE,0x31],6=>[],7=>[0xEE,0x64],8=>[0x7F,0xAE,0x78],_=>[0xEE,0x63]};
            if(request.AsSpan().SequenceEqual(new byte[]{0xAE,0}))return mode==3?[0x7F,0xAE,0x31]:[0xEE,0];
            if(request.AsSpan().SequenceEqual(new byte[]{0x20}))return [0x60];
            throw new InvalidOperationException("Unexpected fixture request");
        }
        public bool ObserveEffect(NativeQualifiedTransactions.Actuator action,int budgetMs)=>budgetMs<=750&&mode==0;
    }
    internal static void SelfTest()
    {
        // Synthetic response shapes: write ACKs echo only their identifiers,
        // never the requested data; a different DID/CPID is not success.
        if(!J2534Device.QualifiedReplyMatches([0x3B,0xA1,1],[0x7B,0xA1])||
            J2534Device.QualifiedReplyMatches([0x3B,0xA1,1],[0x7B,0xA1,1])||
            !J2534Device.QualifiedReplyMatches([0x2E,0x12,0x34,1],[0x6E,0x12,0x34])||
            J2534Device.QualifiedReplyMatches([0x2E,0x12,0x34,1],[0x6E,0x12,0x35])||
            !J2534Device.QualifiedReplyMatches([0xAE,0x63,1],[0xEE,0x63])||
            J2534Device.QualifiedReplyMatches([0xAE,0x63,1],[0xEE,0x64])||
            !J2534Device.QualifiedReplyMatches([0xAE,0],[0xEE,0])||
            !J2534Device.QualifiedReplyMatches([0x20],[0x60])||
            J2534Device.QualifiedReplyMatches([0x20],[0x60,0])||
            !J2534Device.QualifiedReplyMatches([0x22,0x12,0x34],[0x62,0x12,0x34,1])||
            J2534Device.QualifiedReplyMatches([0x22,0x12,0x34],[0x62,0x12,0x34])||
            !J2534Device.QualifiedReplyMatches([0xAE,0x63,1],[0x7F,0xAE,0x78])||
            J2534Device.QualifiedReplyMatches([0xAE,0x63,1],[0x7F,0x22,0x78]))
            throw new InvalidOperationException("Qualified physical response fixture failed.");
        var p=new NativeQualifiedTransactions.Parameter(201,Identity,0x1234,0xA1,
            NativeQualifiedTransactions.Dialect.Gmlan3B,1,new byte[][]{[0],[1]},"synthetic");
        string[] outcomes=["REQUESTED_VALUE_OBSERVED","BACKUP_FAILED","ORIGINAL_CHANGED","WRITE_UNCONFIRMED",
            "READBACK_MISMATCH","READBACK_UNCONFIRMED","REFUSED"];
        for(int mode=0;mode<outcomes.Length;mode++)
        {
            var f=new ParameterFake(mode);
            var result=NativeQualifiedTransactions.Execute(p,[0],[1],f);
            if(result.Outcome!=outcomes[mode]||f.Writes!=(mode is 0 or 3 or 4 or 5?1:0)||
                result.FlexFuelActivationVerified)throw new InvalidOperationException("Parameter transaction fixture failed");
        }
        foreach(int mode in new[]{7,8}){
            var f=new ParameterFake(mode);
            var result=NativeQualifiedTransactions.Execute(p,[0],[1],f);
            if(result.Outcome!="REFUSED"||f.Writes!=0||f.Backups!=(mode==7?1:0)||
                f.Reads!=(mode==7?2:0))throw new InvalidOperationException("Lost admission/identity fixture failed");
        }
        var unavailable=new ParameterFake(0);
        if(NativeQualifiedTransactions.ExecuteQualified(201,Identity,[0],[1],unavailable).Outcome!="REFUSED"||
            unavailable.Reads!=0||unavailable.Writes!=0||unavailable.Backups!=0)
            throw new InvalidOperationException("Unqualified production parameter admitted.");
        var noActuator=new ActuatorFake(0);
        if(NativeQualifiedTransactions.ExecuteQualified("HVAC_FIXTURE",Identity,noActuator).Outcome!="REFUSED"||
            noActuator.Requests.Count!=0)
            throw new InvalidOperationException("Unqualified production actuator admitted.");
        var a=new NativeQualifiedTransactions.Actuator("HVAC_FIXTURE",Identity,0x63,[1],500,"synthetic");
        string[] control=["OBSERVED_ACTUATION","ECU_ACK_ONLY","ECU_REJECTED","CLEANUP_FAILED","CLEANUP_FAILED","REFUSED",
            "ACTUATION_UNCONFIRMED","ACTUATION_UNCONFIRMED","ACTUATION_UNCONFIRMED"];
        for(int mode=0;mode<control.Length;mode++){
            var f=new ActuatorFake(mode);
            var result=NativeQualifiedTransactions.Execute(a,f);
            if(result.Outcome!=control[mode]||f.Requests.Count!=(mode==5?0:mode==4?1:3))
                throw new InvalidOperationException("Actuator transaction fixture failed");
        }
        if(NativeQualifiedTransactions.QualifiedParameters.Count!=0||NativeQualifiedTransactions.QualifiedActuators.Count!=0)
            throw new InvalidOperationException("No production profile has yet been qualified.");
    }
}
