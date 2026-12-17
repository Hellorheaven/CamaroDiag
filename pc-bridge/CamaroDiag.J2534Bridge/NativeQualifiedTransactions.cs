using System.Security.Cryptography;

namespace CamaroDiag.J2534Bridge;

/// <summary>Native transaction core. Only reviewed in-code OEM profiles may
/// enter this engine; no JSON/CLI/raw-console profile loader is provided.
/// The transport owner must reserve one endpoint for the whole callback.
/// The current production catalogue intentionally contains no qualified IDs.</summary>
internal static class NativeQualifiedTransactions
{
    internal sealed record Identity(string Vin,string Family,string Hardware,uint Os,string Calibration,string Cvn)
    {
        internal bool Complete => Vin.Length==17 && Vin.All(c=>c is >= '0' and <= '9' or >= 'A' and <= 'H' or >= 'J' and <= 'N' or 'P' or >= 'R' and <= 'Z') &&
            Os!=0&&Os!=uint.MaxValue&&new[]{Family,Hardware,Calibration,Cvn}.All(v=>!string.IsNullOrWhiteSpace(v));
        internal bool SameEndpoint(Identity other)=>Vin==other.Vin&&Family==other.Family&&Hardware==other.Hardware&&
            Os==other.Os&&Calibration==other.Calibration;
    }
    internal enum Dialect { Gmlan3B,Uds2E }
    // Source-reviewed decoders receive ONLY exact, positively correlated DID data
    // from the selected physical endpoint. No arbitrary request sender.
    internal sealed class PhysicalRoute
    {
        internal int Tx {get;}
        internal int Rx {get;}
        internal int Protocol {get;}
        private readonly HashSet<ushort> readDids;
        internal Func<Func<ushort,byte[]>,Identity?> DecodeIdentity {get;}
        internal Func<Func<ushort,byte[]>,bool> ReadAdmission {get;}
        internal Func<Func<ushort,byte[]>,bool>? ReadEffect {get;}
        internal PhysicalRoute(int tx,int rx,int protocol,IEnumerable<ushort> dids,
            Func<Func<ushort,byte[]>,Identity?> decodeIdentity,Func<Func<ushort,byte[]>,bool> readAdmission,
            Func<Func<ushort,byte[]>,bool>? readEffect=null)
        {
            bool ext=protocol is 34 or 36 or 64;
            int maximum=ext?0x1FFFFFFF:0x7FF;
            readDids=dids.Take(65).ToHashSet();
            if(protocol is not (33 or 34 or 35 or 36 or 63 or 64)||tx<=0||rx<=0||tx>maximum||rx>maximum||
                tx==rx||tx==0x7DF||(tx&0x1FFF0000)==0x18DB0000||readDids.Count is <1 or >64)
                throw new ArgumentException("Incomplete OEM physical route.");
            Tx=tx;Rx=rx;Protocol=protocol;DecodeIdentity=decodeIdentity;ReadAdmission=readAdmission;ReadEffect=readEffect;
        }
        internal bool AllowsRead(ushort did)=>readDids.Contains(did);
    }
    internal sealed class Parameter
    {
        internal int Editor {get;}
        internal Identity Expected {get;}
        internal ushort ReadDid {get;}
        internal ushort WriteDid {get;}
        internal Dialect Service {get;}
        internal int Width {get;}
        internal string Source {get;}
        // A compiled OEM profile must explicitly prove the default-session contract.
        internal bool DefaultSessionNoSecurityVerified {get;}
        internal PhysicalRoute? Route {get;}
        private readonly byte[][] values;
        internal Parameter(int editor,Identity expected,ushort readDid,ushort writeDid,Dialect service,
            int width,IEnumerable<byte[]> allowed,string source,bool defaultSessionNoSecurityVerified=false,PhysicalRoute? route=null)
        {
            values=allowed.Take(257).Select(v=>v.ToArray()).ToArray();
            if(editor is not (201 or 20220 or 330 or 3145 or 3146 or 3147 or 3148)||
                !expected.Complete||expected.Family is not ("E39" or "E39A")||
                service is not (Dialect.Gmlan3B or Dialect.Uds2E)||
                (service==Dialect.Gmlan3B&&writeDid>255)||width is <1 or >64||
                values.Length is <1 or >256||values.Any(v=>v.Length!=width)||string.IsNullOrWhiteSpace(source))
                throw new ArgumentException("Incomplete OEM parameter contract.");
            Editor=editor;Expected=expected;ReadDid=readDid;WriteDid=writeDid;Service=service;Width=width;Source=source;
            DefaultSessionNoSecurityVerified=defaultSessionNoSecurityVerified;Route=route;
            if(route!=null&&(route.Tx!=0x7E0||route.Rx!=0x7E8||route.Protocol!=33))
                throw new ArgumentException("Targeted E39/E39A write requires physical ECM route 7E0/7E8/33.");
        }
        internal bool Allows(byte[] v)=>v.Length==Width&&values.Any(x=>x.AsSpan().SequenceEqual(v));
        internal byte[] ReadRequest()=>[0x22,(byte)(ReadDid>>8),(byte)ReadDid];
        internal byte[] WriteRequest(byte[] target)
        {
            if(!Allows(target))throw new UnauthorizedAccessException("Value outside qualified contract.");
            byte[] header=Service==Dialect.Gmlan3B?[0x3B,(byte)WriteDid]:[0x2E,(byte)(WriteDid>>8),(byte)WriteDid];
            return [..header,..target];
        }
        internal byte[] Ack()=>Service==Dialect.Gmlan3B?[0x7B,(byte)WriteDid]:[0x6E,(byte)(WriteDid>>8),(byte)WriteDid];
    }
    internal interface IParameterSession
    {
        // Exclusive reservation must cover identity, backup, read/write and readback.
        T Exclusive<T>(Func<T> callback);
        bool SameConnection {get;}
        bool OwnerStationaryAndConsented {get;}
        Identity? ReadIdentity();
        byte[] Exchange(byte[] request,int timeoutMs);
        bool PersistOriginal(Parameter definition,byte[] original);
    }
    internal sealed record WriteResult(string Outcome,bool Attempted=false,bool Acknowledged=false,bool Backup=false)
    {
        public bool ParameterReadbackVerified=>Outcome=="REQUESTED_VALUE_OBSERVED";
        public bool FlexFuelActivationVerified=>false;
    }
    internal static IReadOnlyList<Parameter> QualifiedParameters {get;}=Array.AsReadOnly(Array.Empty<Parameter>());
    // Production entry point is not an arbitrary caller-supplied profile.
    // The testable core below is used only by this entry point and fixtures.
    internal static WriteResult ExecuteQualified(int editor,Identity expected,byte[] reviewedOriginal,
        byte[] requested,IParameterSession session)
    {
        var matches=QualifiedParameters.Where(p=>p.Editor==editor&&p.Expected==expected&&p.DefaultSessionNoSecurityVerified).Take(2).ToArray();
        return matches.Length==1?Execute(matches[0],reviewedOriginal,requested,session):new("REFUSED");
    }
    internal static WriteResult Execute(Parameter definition,byte[] reviewedOriginal,byte[] requested,IParameterSession session)
    {
        if(reviewedOriginal.Length!=definition.Width||!definition.Allows(requested)||!session.OwnerStationaryAndConsented)
            return new("REFUSED");
        byte[] original=reviewedOriginal.ToArray(),target=requested.ToArray();
        try{return session.Exclusive(()=>{
            bool Current()=>session.SameConnection&&session.OwnerStationaryAndConsented;
            bool IdentityMatches()
            {
                try{return Current()&&session.ReadIdentity()==definition.Expected&&Current();}
                catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){return false;}
            }
            byte[]? Read()
            {
                if(!Current())return null;
                try{
                    byte[] r=session.Exchange(definition.ReadRequest(),2500);
                    if(!Current()||r.Length!=definition.Width+3||r[0]!=0x62||
                        r[1]!=(byte)(definition.ReadDid>>8)||r[2]!=(byte)definition.ReadDid)return null;
                    return r[3..];
                }catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){return null;}
            }
            if(!IdentityMatches())return new WriteResult("REFUSED");
            byte[]? actual=Read();
            if(actual==null)return new WriteResult(Current()?"READ_FAILED":"REFUSED");
            try{
                if(!actual.AsSpan().SequenceEqual(original))return new WriteResult("ORIGINAL_CHANGED");
                if(actual.AsSpan().SequenceEqual(target))return new WriteResult("NO_CHANGE");
                bool persisted=false;byte[] backup=actual.ToArray();
                try{persisted=session.PersistOriginal(definition,backup);}
                catch(Exception e) when(e is IOException or UnauthorizedAccessException or InvalidOperationException){}
                finally{CryptographicOperations.ZeroMemory(backup);}
                if(!persisted)return new WriteResult("BACKUP_FAILED");
                if(!IdentityMatches())return new WriteResult("REFUSED",Backup:true);
                byte[]? check=Read();
                if(check==null)return new WriteResult(Current()?"READ_FAILED":"REFUSED",Backup:true);
                try{
                    if(!Current())return new WriteResult("REFUSED",Backup:true);
                    if(!check.AsSpan().SequenceEqual(actual))return new WriteResult("ORIGINAL_CHANGED",Backup:true);
                }
                finally{CryptographicOperations.ZeroMemory(check);}
                if(!Current())return new WriteResult("REFUSED",Backup:true);
                bool ack=false;byte[] request=definition.WriteRequest(target);
                try{ack=session.Exchange(request,2500).AsSpan().SequenceEqual(definition.Ack());}
                catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){}
                finally{CryptographicOperations.ZeroMemory(request);}
                if(!Current())return new WriteResult("READBACK_UNCONFIRMED",true,ack,true);
                byte[]? observed=null;
                try{if(session.ReadIdentity() is Identity i&&definition.Expected.SameEndpoint(i)&&Current())observed=Read();}
                catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){}
                try{
                    if(!ack)return new WriteResult("WRITE_UNCONFIRMED",true,false,true);
                    if(observed==null||!Current())return new WriteResult("READBACK_UNCONFIRMED",true,true,true);
                    return new WriteResult(observed.AsSpan().SequenceEqual(target)?"REQUESTED_VALUE_OBSERVED":"READBACK_MISMATCH",true,true,true);
                }finally{if(observed!=null)CryptographicOperations.ZeroMemory(observed);}
            }finally{CryptographicOperations.ZeroMemory(actual);}
        });}finally{CryptographicOperations.ZeroMemory(original);CryptographicOperations.ZeroMemory(target);}
    }
    // HVAC engine intentionally accepts only an internally constructed OEM action,
    // with an independent physical state/readback implementation supplied by its caller.
    internal sealed class Actuator
    {
        internal string Name{get;}
        internal Identity Expected{get;}
        internal byte Cpid{get;}
        internal int HoldMilliseconds{get;}
        internal PhysicalRoute? Route{get;}
        private readonly byte[] payload;
        internal Actuator(string name,Identity expected,byte cpid,byte[] data,int holdMilliseconds,string source,PhysicalRoute? route=null)
        {
            if(!name.StartsWith("HVAC_",StringComparison.Ordinal)||!expected.Complete||cpid is 0 or 255||
                data.Length is <1 or >5||holdMilliseconds is <1 or >750||string.IsNullOrWhiteSpace(source))
                throw new ArgumentException("Incomplete OEM actuator contract.");
            Name=name;Expected=expected;Cpid=cpid;HoldMilliseconds=holdMilliseconds;payload=data.ToArray();Route=route;
            if(route!=null&&route.ReadEffect==null)throw new ArgumentException("Independent effect decoder required.");
        }
        internal byte[] Request()=>[0xAE,Cpid,..payload];
    }
    internal interface IActuatorSession
    {
        T Exclusive<T>(Func<T> callback);
        bool SameConnection{get;}
        // Must re-acquire independent state, equipment, VIN, exact module and
        // HVAC air-mode interlocks (including defrost/recirculation).
        bool FreshAdmission(Actuator action);
        byte[] Exchange(byte[] request,int timeoutMs);
        bool ObserveEffect(Actuator action,int budgetMs);
    }
    internal sealed record ControlResult(string Outcome,bool Acknowledged=false,bool Effect=false,bool Restored=false);
    internal static IReadOnlyList<Actuator> QualifiedActuators{get;}=Array.AsReadOnly(Array.Empty<Actuator>());
    internal static ControlResult ExecuteQualified(string name,Identity expected,IActuatorSession session)
    {
        var matches=QualifiedActuators.Where(a=>a.Name==name&&a.Expected==expected).Take(2).ToArray();
        return matches.Length==1?Execute(matches[0],session):new("REFUSED");
    }
    internal static ControlResult Execute(Actuator action,IActuatorSession session)=>session.Exclusive(()=>{
        if(!session.SameConnection||!session.FreshAdmission(action)||!session.SameConnection)
            return new ControlResult("REFUSED");
        bool ack=false,rejected=false,effect=false,cancel=false,normal=false;
        try{
            byte[] response=session.Exchange(action.Request(),2500);
            ack=response.AsSpan().SequenceEqual(new byte[]{0xEE,action.Cpid});
            rejected=response.Length==3&&response[0]==0x7F&&response[1]==0xAE&&response[2]!=0&&response[2]!=0x78;
            if(ack&&session.SameConnection)effect=session.ObserveEffect(action,action.HoldMilliseconds)&&session.SameConnection;
        }catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){}
        finally{
            if(session.SameConnection){
                try{cancel=session.Exchange([0xAE,0],2500).AsSpan().SequenceEqual(new byte[]{0xEE,0});}
                catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){}
                if(session.SameConnection)
                {
                    try{normal=session.Exchange([0x20],2500).AsSpan().SequenceEqual(new byte[]{0x60});}
                    catch(Exception e) when(e is IOException or TimeoutException or InvalidOperationException or UnauthorizedAccessException){}
                }
            }
        }
        bool restored=cancel&&normal&&session.SameConnection;
        return new ControlResult(!restored?"CLEANUP_FAILED":!ack?(rejected?"ECU_REJECTED":"ACTUATION_UNCONFIRMED"):effect?"OBSERVED_ACTUATION":"ECU_ACK_ONLY",
            ack,effect,restored);
    });
}
