using System.Diagnostics;
using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class J2534Device
{
    // One privately owned device per operation; never borrow the network
    // bridge's raw console or the UI's concurrently polled channel.
    internal static NativeQualifiedTransactions.WriteResult RunQualifiedParameter(
        J2534Adapter adapter,int editor,NativeQualifiedTransactions.Identity expected,byte[] reviewedOriginal,
        byte[] requested,Func<bool> ownerAndConsentCurrent)
    {
        var matches=NativeQualifiedTransactions.QualifiedParameters.Where(p=>p.Editor==editor&&p.Expected==expected&&
            p.DefaultSessionNoSecurityVerified&&p.Route!=null).Take(2).ToArray();
        if(matches.Length!=1||!ownerAndConsentCurrent())return new("REFUSED");
        var profile=matches[0];
        if(!profile.Allows(requested)||reviewedOriginal.Length!=profile.Width)return new("REFUSED");
        using var session=new QualifiedSession(adapter,profile,requested,ownerAndConsentCurrent);
        var result=NativeQualifiedTransactions.ExecuteQualified(editor,expected,reviewedOriginal,requested,session);
        return session.CloseConfirmed()?result:result with {Outcome="CLEANUP_FAILED"};
    }

    internal static NativeQualifiedTransactions.ControlResult RunQualifiedActuator(
        J2534Adapter adapter,string name,NativeQualifiedTransactions.Identity expected,Func<bool> ownerAndConsentCurrent)
    {
        var matches=NativeQualifiedTransactions.QualifiedActuators.Where(a=>a.Name==name&&a.Expected==expected&&
            a.Route!=null).Take(2).ToArray();
        if(matches.Length!=1||!ownerAndConsentCurrent())return new("REFUSED");
        using var session=new QualifiedSession(adapter,matches[0],ownerAndConsentCurrent);
        var result=NativeQualifiedTransactions.ExecuteQualified(name,expected,session);
        return session.CloseConfirmed()?result:result with {Outcome="CLEANUP_FAILED",Restored=false};
    }

    private sealed class QualifiedSession:NativeQualifiedTransactions.IParameterSession,
        NativeQualifiedTransactions.IActuatorSession,IDisposable
    {
        private readonly J2534Device device;
        private readonly NativeQualifiedTransactions.PhysicalRoute route;
        private readonly NativeQualifiedTransactions.Parameter? parameter;
        private readonly NativeQualifiedTransactions.Actuator? actuator;
        private readonly Func<bool> consent;
        private readonly byte[]? writePdu;
        private bool entered,everEntered,closed,writeAttempted,activationAttempted,activationMayHaveTransmitted,cancelAttempted,normalAttempted;
        private long effectDeadline;
        private NativeQualifiedParameterBackup? backup;
        internal QualifiedSession(J2534Adapter adapter,NativeQualifiedTransactions.Parameter profile,
            byte[] requested,Func<bool> consent)
        {
            device=new J2534Device(adapter);parameter=profile;route=profile.Route!;
            this.consent=consent;writePdu=profile.WriteRequest(requested);
        }
        internal QualifiedSession(J2534Adapter adapter,NativeQualifiedTransactions.Actuator action,Func<bool> consent)
        {
            device=new J2534Device(adapter);actuator=action;route=action.Route!;
            this.consent=consent;
        }
        public bool SameConnection=>entered&&!closed&&device.IsOpen&&device._channelConnected&&
            device._requestCanId==route.Tx&&device._responseCanId==route.Rx&&device._protocolNumber==route.Protocol;
        public bool OwnerStationaryAndConsented=>!closed&&consent()&&(!entered||SameConnection);
        public T Exclusive<T>(Func<T> callback)
        {
            if(everEntered||closed||!consent())throw new UnauthorizedAccessException("Operation no longer current.");
            everEntered=true;
            device.Open(route.Tx,route.Rx,route.Protocol is 34 or 36 or 64,route.Protocol);
            entered=true;
            try{return callback();}
            finally{entered=false;}
        }
        private void RequireCurrent()
        {
            if(!SameConnection||!consent())throw new UnauthorizedAccessException("Physical operation context changed.");
        }
        private byte[] ScopedExchange(byte[] q,int timeout,bool cleanup=false,bool requireBackup=false,bool activating=false)
            =>device.ExchangeCore(q,timeout,nativeBenchReply:false,qualifiedReply:true,
                qualifiedBeforeSend:()=>{
                    if(!SameConnection||(!cleanup&&!consent())||(requireBackup&&backup?.Preserved()!=true))return false;
                    return true;
                },qualifiedOnSend:()=>{if(activating)activationMayHaveTransmitted=true;});

        private byte[] ReadDid(ushort did)
        {
            RequireCurrent();
            if(!route.AllowsRead(did))throw new UnauthorizedAccessException("DID outside OEM observation scope.");
            int timeout=2500;
            if(effectDeadline!=0)
            {
                timeout=(int)Math.Min(750L,(effectDeadline-Stopwatch.GetTimestamp())*1000L/Stopwatch.Frequency);
                if(timeout<100)throw new TimeoutException("Actuator observation budget exhausted.");
            }
            byte[] q=[0x22,(byte)(did>>8),(byte)did];
            var r=ScopedExchange(q,timeout);
            RequireCurrent();
            if(r.Length<4||r[0]!=0x62||r[1]!=q[1]||r[2]!=q[2])throw new InvalidDataException("No positive DID observation.");
            return r[3..];
        }
        public NativeQualifiedTransactions.Identity? ReadIdentity()
        {
            RequireCurrent();
            var decoded=route.DecodeIdentity(ReadDid);
            RequireCurrent();
            // The profile decoder must independently read the exact ECU fields,
            // not fill missing hardware/CAL/CVN from the compiled expectation.
            if(decoded==null||!decoded.Complete)return null;
            if(parameter!=null)
            {
                var a=device.ReadFreshGmlanIdentityForFlexFuel();
                RequireCurrent();
                var b=device.ReadFreshGmlanIdentityForFlexFuel();
                RequireCurrent();
                var stable=NativeGmlanBenchProbe.RequireStableIdentity(a,b);
                if(!stable.PhysicalRead||stable.Vin!=decoded.Vin||stable.OperatingSystemId!=decoded.Os)return null;
            }
            return decoded;
        }
        public bool FreshAdmission(NativeQualifiedTransactions.Actuator action)
        {
            if(!ReferenceEquals(action,actuator)||!SameConnection||!consent())return false;
            return ReadIdentity()==action.Expected&&route.ReadAdmission(ReadDid)&&SameConnection&&consent();
        }
        public bool ObserveEffect(NativeQualifiedTransactions.Actuator action,int budgetMs)
        {
            if(!ReferenceEquals(action,actuator)||!activationAttempted||route.ReadEffect==null||budgetMs is <1 or >750)
                return false;
            effectDeadline=Stopwatch.GetTimestamp()+budgetMs*Stopwatch.Frequency/1000;
            try{
                while(SameConnection&&consent()&&Stopwatch.GetTimestamp()<effectDeadline)
                {
                    if(route.ReadEffect(ReadDid))return SameConnection&&consent()&&Stopwatch.GetTimestamp()<effectDeadline;
                    Thread.Sleep(20);
                }
                return false;
            }finally{effectDeadline=0;}
        }
        public byte[] Exchange(byte[] request,int timeoutMs)
        {
            if(!SameConnection)throw new IOException("Original physical channel lost.");
            if(timeoutMs is <100 or >2500)throw new ArgumentOutOfRangeException(nameof(timeoutMs));
            // No retries or generic request forwarding. The one scoped write
            // and the two control cleanup messages each have a separate slot.
            if(parameter!=null)
            {
                RequireCurrent();
                if(request.AsSpan().SequenceEqual(parameter.ReadRequest()))
                {
                    var r=ScopedExchange(request,timeoutMs);
                    RequireCurrent();return r;
                }
                if(writeAttempted||writePdu==null||!request.AsSpan().SequenceEqual(writePdu)||backup?.Preserved()!=true)
                    throw new UnauthorizedAccessException("Out-of-scope parameter request.");
                if(!route.ReadAdmission(ReadDid))throw new UnauthorizedAccessException("Physical admission not current.");
                RequireCurrent();writeAttempted=true;
                return ScopedExchange(request,timeoutMs,requireBackup:true);
            }
            if(actuator!=null)
            {
                if(!activationAttempted&&request.AsSpan().SequenceEqual(actuator.Request()))
                {
                    RequireCurrent();
                    if(!route.ReadAdmission(ReadDid))throw new UnauthorizedAccessException("Physical admission not current.");
                    RequireCurrent();activationAttempted=true;
                }
                else if(activationMayHaveTransmitted&&!cancelAttempted&&request.AsSpan().SequenceEqual(new byte[]{0xAE,0}))
                    cancelAttempted=true;
                else if(activationMayHaveTransmitted&&cancelAttempted&&!normalAttempted&&request.AsSpan().SequenceEqual(new byte[]{0x20}))
                    normalAttempted=true;
                else throw new UnauthorizedAccessException("Out-of-scope actuator request.");
                // Cleanup is intentionally independent of revoked consent, but
                // still bound to the exact original open device and route.
                bool cleanup=request.AsSpan().SequenceEqual(new byte[]{0xAE,0})||request.AsSpan().SequenceEqual(new byte[]{0x20});
                return ScopedExchange(request,timeoutMs,cleanup:cleanup,activating:!cleanup);
            }
            throw new UnauthorizedAccessException("No selected OEM profile.");
        }
        public bool PersistOriginal(NativeQualifiedTransactions.Parameter definition,byte[] original)
        {
            RequireCurrent();
            if(!ReferenceEquals(definition,parameter)||original.Length!=definition.Width||writeAttempted)return false;
            if(backup!=null)return false;
            backup=NativeQualifiedParameterBackup.Persist(definition,original);
            return backup?.Preserved()==true;
        }
        internal bool CloseConfirmed()
        {
            if(closed)return false;
            closed=true;
            try{device.CloseChecked();return true;}catch(IOException){return false;}
        }
        public void Dispose()
        {
            if(writePdu!=null)CryptographicOperations.ZeroMemory(writePdu);
            backup?.Dispose();
            if(!closed)CloseConfirmed();
            device.Dispose();
        }
    }
}

internal sealed class NativeQualifiedParameterBackup:IDisposable
{
    // Local user-profile storage only, no network/AI/corpus path. CreateNew,
    // exclusive handle, durable Flush(true), exact readback. A failure cannot
    // authorize writing; preserve any partial file as an uncertain receipt.
    private readonly FileStream file;
    private readonly byte[] encoded;
    private NativeQualifiedParameterBackup(FileStream file,byte[] encoded)
    {this.file=file;this.encoded=encoded;}
    internal bool Preserved()
    {
        try
        {
            if(file.Length!=encoded.Length)return false;
            file.Position=0;byte[] read=new byte[encoded.Length];
            try{file.ReadExactly(read);return CryptographicOperations.FixedTimeEquals(read,encoded);}
            finally{CryptographicOperations.ZeroMemory(read);}
        }
        catch(IOException){return false;}
    }
    public void Dispose()
    {
        try{file.Dispose();}finally{CryptographicOperations.ZeroMemory(encoded);}
    }
    internal static NativeQualifiedParameterBackup? Persist(NativeQualifiedTransactions.Parameter d,byte[] original)
    {
        if(original.Length!=d.Width)return null;
        string root=Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        if(string.IsNullOrWhiteSpace(root)||!Path.IsPathFullyQualified(root))return null;
        string app=Path.Combine(root,"CamaroDiag"),dir=Path.Combine(app,"FlexFuelOriginals");
        byte[] encoded=JsonSerializer.SerializeToUtf8Bytes(new {
            schema="camarodiag-flexfuel-parameter-original-v1",state="ORIGINAL_SAVED_WRITE_STATUS_UNKNOWN",
            editorNumber=d.Editor,vin=d.Expected.Vin,controllerFamily=d.Expected.Family,hardwarePartNumber=d.Expected.Hardware,
            operatingSystemId=d.Expected.Os,calibrationId=d.Expected.Calibration,calibrationVerificationNumber=d.Expected.Cvn,
            readDid=d.ReadDid,writeDid=d.WriteDid,writeService=d.Service.ToString(),evidenceReference=d.Source,
            originalHex=Convert.ToHexString(original),originalSha256=Convert.ToHexString(SHA256.HashData(original))
        });
        FileStream? stream=null;bool retained=false;
        try
        {
            foreach(string path in new[]{app,dir})
            {
                Directory.CreateDirectory(path);
                if((File.GetAttributes(path)&FileAttributes.ReparsePoint)!=0)return null;
            }
            string destination=Path.Combine(dir,"parameter-"+Guid.NewGuid().ToString("N")+".json");
            stream=new FileStream(destination,FileMode.CreateNew,FileAccess.ReadWrite,FileShare.None,
                4096,FileOptions.WriteThrough);
            stream.Write(encoded);stream.Flush(flushToDisk:true);
            var result=new NativeQualifiedParameterBackup(stream,encoded);
            if(!result.Preserved())return null;
            retained=true;return result;
        }
        catch(Exception e) when(e is IOException or UnauthorizedAccessException or ArgumentException or NotSupportedException)
        {return null;}
        finally{if(!retained){try{stream?.Dispose();}finally{CryptographicOperations.ZeroMemory(encoded);}}}
    }
}
