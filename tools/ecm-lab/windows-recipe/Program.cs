using System.Diagnostics;
using System.Text;
using CamaroDiag.J2534Bridge;
using static CamaroDiag.J2534Bridge.NativeQualifiedTransactions;

// Lab executable only: no driver, registry, socket, production profile,
// OEM firmware, arbitrary command line, or bridge server dependency.
internal static class Program
{
    private static readonly Identity Fixture =
        new("1G1ZZZZZ0C0000001","E39","synthetic-hw",12648907,"synthetic-cal","synthetic-cvn");
    private static readonly string[] Faults=["normal","reject","wrong-ack","lost-ack","no-effect"];

    private sealed class LabSession : IParameterSession,IActuatorSession,IDisposable
    {
        private readonly Process process;
        private bool entered,failed;
        private readonly bool admissionAllowed;
        private int requests;
        internal int Writes,Backups,Controls;
        internal LabSession(string executable,string fault,bool denied=false)
        {
            admissionAllowed=!denied;
            if(!Faults.Contains(fault,StringComparer.Ordinal))throw new ArgumentException("Unknown fixture");
            var start=new ProcessStartInfo(executable){
                UseShellExecute=false,RedirectStandardInput=true,RedirectStandardOutput=true,
                RedirectStandardError=true,CreateNoWindow=true,StandardInputEncoding=Encoding.ASCII,
                StandardOutputEncoding=Encoding.ASCII
            };
            start.ArgumentList.Add("--stdio");start.ArgumentList.Add(fault);
            if(denied)start.ArgumentList.Add("--denied");
            process=Process.Start(start)??throw new IOException("Synthetic process not started");
            try {
                // Read the fixed lab marker before use; no other output is expected.
                using var deadline=new CancellationTokenSource(2500);
                if(ReadBoundedLine(process.StandardError,deadline.Token).GetAwaiter().GetResult()
                    !="SYNTHETIC_ONLY; one hex PDU per line, RAM state only")
                    throw new IOException("Synthetic process marker missing");
                // The known native fixture emits no further stderr in stdio mode.
                // A failed exchange terminates the child; no unbounded output is collected.
            }catch{Dispose();throw;}
        }
        private static async Task<string> ReadBoundedLine(StreamReader reader,CancellationToken cancel)
        {
            var line=new StringBuilder();char[] one=new char[1];
            while(line.Length<=256){
                if(await reader.ReadAsync(one.AsMemory(),cancel)!=1)throw new IOException("Synthetic process ended");
                if(one[0]=='\n')return line.ToString().TrimEnd('\r');
                line.Append(one[0]);
            }
            throw new IOException("Oversized synthetic reply");
        }
        public bool SameConnection=>entered&&!failed&&!process.HasExited;
        public bool OwnerStationaryAndConsented=>admissionAllowed&&!failed&&!process.HasExited;
        public T Exclusive<T>(Func<T> callback)
        {
            if(entered||failed)throw new InvalidOperationException("Synthetic session unavailable");
            entered=true;try{return callback();}finally{entered=false;}
        }
        public Identity? ReadIdentity()
        {
            if(!SameConnection)return null;
            byte[] vin=Exchange([0x09,0x02],2500);
            byte[] expected=[0x49,2,1,..Encoding.ASCII.GetBytes(Fixture.Vin)];
            return vin.AsSpan().SequenceEqual(expected)?Fixture:null;
        }
        public byte[] Exchange(byte[] request,int timeoutMs)
        {
            if(!SameConnection||timeoutMs<=0||timeoutMs>2500||request.Length is <1 or >128||++requests>64)
                throw new IOException("Synthetic exchange unavailable");
            if(request[0] is 0x3B or 0x2E)++Writes;
            if(request[0]==0xAE&&request.Length>1&&request[1]!=0)++Controls;
            try{
                using var deadline=new CancellationTokenSource(timeoutMs);
                process.StandardInput.WriteLineAsync(Convert.ToHexString(request).AsMemory(),deadline.Token).GetAwaiter().GetResult();
                process.StandardInput.FlushAsync(deadline.Token).GetAwaiter().GetResult();
                string line=ReadBoundedLine(process.StandardOutput,deadline.Token).GetAwaiter().GetResult();
                if(line=="NO_RESPONSE")return [];
                if(line.Length is <2 or >256||line.Length%2!=0||line.Any(c=>c is not (>= '0' and <= '9' or >= 'A' and <= 'F')))
                    throw new IOException("Invalid synthetic response");
                return Convert.FromHexString(line);
            }catch(Exception e) when(e is IOException or OperationCanceledException or InvalidOperationException){
                failed=true;
                throw new IOException("Synthetic process exchange failed",e);
            }
        }
        public bool PersistOriginal(Parameter definition,byte[] original)
        {
            ++Backups;
            // Deliberately simulated storage; never evidence of durable backup.
            return SameConnection&&definition.Editor==201&&original.AsSpan().SequenceEqual(new byte[]{0});
        }
        public bool FreshAdmission(Actuator action)=>SameConnection&&ReadIdentity()==Fixture&&
            Exchange([0x22,0x12,0x36],2500).AsSpan().SequenceEqual(new byte[]{0x62,0x12,0x36,1});
        public bool ObserveEffect(Actuator action,int budgetMs)=>SameConnection&&budgetMs is >0 and <=750&&
            Exchange([0x22,0x12,0x35],budgetMs).AsSpan().SequenceEqual(new byte[]{0x62,0x12,0x35,1});
        public void Dispose()
        {
            try{process.StandardInput.Close();if(!process.WaitForExit(1000)){process.Kill(entireProcessTree:true);process.WaitForExit(1000);}}
            catch(InvalidOperationException){}catch(IOException){}
            finally{process.Dispose();}
        }
    }

    private static int Main(string[] args)
    {
        if(args.Length!=1||!Path.IsPathFullyQualified(args[0])||!File.Exists(args[0])){
            Console.Error.WriteLine("Usage: WindowsEcmRecipe ABSOLUTE_PATH_TO_OWN_BUILT_SYNTHETIC_ECU");
            return 2;
        }
        try{
            var legacy=new Parameter(201,Fixture,0x1234,0xA1,Dialect.Gmlan3B,1,new byte[][]{[0],[1]},"synthetic");
            var uds=new Parameter(201,Fixture,0x1234,0x1234,Dialect.Uds2E,1,new byte[][]{[0],[1]},"synthetic");
            var actuator=new Actuator("HVAC_FIXTURE",Fixture,0x63,[1],500,"synthetic");
            foreach(string fault in Faults){
                foreach(var definition in new[]{legacy,uds}){
                    using var lab=new LabSession(args[0],fault);
                    var result=Execute(definition,[0],[1],lab);
                    string expected=fault=="normal"?"REQUESTED_VALUE_OBSERVED":
                        fault=="no-effect"?"READBACK_MISMATCH":"WRITE_UNCONFIRMED";
                    if(result.Outcome!=expected||lab.Writes!=1||lab.Backups!=1||result.FlexFuelActivationVerified)
                        throw new InvalidOperationException("Unexpected synthetic parameter outcome");
                    Console.WriteLine($"SYNTHETIC_ONLY {fault} {definition.Service}: {result.Outcome}");
                }
                using(var lab=new LabSession(args[0],fault)){
                    var result=Execute(actuator,lab);
                    string expected=fault switch{"normal"=>"OBSERVED_ACTUATION","no-effect"=>"ECU_ACK_ONLY",
                        "reject"=>"ECU_REJECTED",_=>"ACTUATION_UNCONFIRMED"};
                    bool restored=lab.Exclusive(()=>lab.Exchange([0x22,0x12,0x35],2500)
                        .AsSpan().SequenceEqual(new byte[]{0x62,0x12,0x35,0}));
                    if(result.Outcome!=expected||!result.Restored||!restored)
                        throw new InvalidOperationException("Unexpected synthetic control outcome");
                    Console.WriteLine($"SYNTHETIC_ONLY {fault} HVAC: {result.Outcome}");
                }
            }
            foreach(string fault in Faults){
                foreach(var definition in new[]{legacy,uds}){
                    using var denied=new LabSession(args[0],fault,true);
                    var write=Execute(definition,[0],[1],denied);
                    bool unchangedParameter=denied.Exclusive(()=>
                        denied.Exchange([0x22,0x12,0x36],2500).AsSpan().SequenceEqual(new byte[]{0x62,0x12,0x36,0})&&
                        denied.Exchange([0x22,0x12,0x34],2500).AsSpan().SequenceEqual(new byte[]{0x62,0x12,0x34,0}));
                    if(write.Outcome!="REFUSED"||denied.Writes!=0||denied.Backups!=0||!unchangedParameter)
                        throw new InvalidOperationException("Denied synthetic parameter admission must not write or back up");
                    Console.WriteLine($"SYNTHETIC_ONLY {fault} {definition.Service} admission denied: {write.Outcome}");
                }
                using var lab=new LabSession(args[0],fault,true);
                var result=Execute(actuator,lab);
                bool unchanged=lab.Exclusive(()=>lab.Exchange([0x22,0x12,0x35],2500)
                    .AsSpan().SequenceEqual(new byte[]{0x62,0x12,0x35,0}));
                if(result.Outcome!="REFUSED"||result.Acknowledged||result.Effect||lab.Controls!=0||!unchanged)
                    throw new InvalidOperationException("Denied synthetic admission must not send a control request");
                Console.WriteLine($"SYNTHETIC_ONLY {fault} HVAC admission denied: {result.Outcome}");
            }
            Console.WriteLine("SYNTHETIC_ONLY: no physical validation, no durable backup, no OEM qualification.");
            return 0;
        }catch(Exception e){Console.Error.WriteLine(e.Message);return 1;}
    }
}
