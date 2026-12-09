using System.Buffers.Binary;

namespace CamaroDiagConnectors.Windows;

// Caller supplies an exclusively owned, bounded USB channel; no discovery fallback.
internal sealed class J1979UsbCapture(J1979UsbCapture.ILink link,Func<long>? clock=null)
{
    internal interface ILink : IDisposable
    {
        int Read(byte[] data,int offset,int size,int timeoutMs);
        void Write(byte[] data,int timeoutMs);
        void CheckNoBufferedInput();
    }
    internal sealed record Profile(uint Tx,uint Rx,bool Extended,int BudgetMs);
    internal sealed record Result(bool DeviceCredentialAuthenticated,bool FrameIntegrityVerified,
        int Records,string? Error)
    {
        public bool EvidenceAuthenticated=>false;
        public bool PhysicalVehicleVerified=>false;
        public bool CaptureIntegrityVerified=>FrameIntegrityVerified&&Summary is not null;
        internal Profile? CaptureProfile{get;init;}
        public IReadOnlyList<J1979CampaignSemantics.Step> Steps{get;init;}=[];
        public J1979CampaignSemantics.Summary? Summary{get;init;}
        public string? ObservedVin=>Steps.Select(s=>s.ObservedVin).LastOrDefault(s=>s is not null);
    }
    private readonly Func<long> now=clock??(()=>Environment.TickCount64);
    private bool used;
    private int Remaining(long start,int budget)
    {
        long spent=now()-start;
        if(spent<0||spent>=budget)throw new TimeoutException("CU/1 deadline exceeded");
        return budget-(int)spent;
    }
    private byte[] Exact(int size,long start,int budget,Stream? raw)
    {
        byte[] data=new byte[size];int offset=0;
        while(offset<size){
            int n=link.Read(data,offset,size-offset,Remaining(start,budget));
            if(n<=0||n>size-offset)throw new IOException("Truncated CU/1 capture");
            raw?.Write(data,offset,n);offset+=n;_ = Remaining(start,budget);
        }
        return data;
    }
    internal Result Run(uint tx,uint rx,bool ext,int budget,byte[] key,Stream raw)=>
        RunRequest(J1979UsbAuth.Hello(tx,rx,ext,budget),budget,key,raw);
    // A single CJ/1 decoder serves USB capture and offline inspection.
    // The byte reader and terminal boundary are supplied by the caller;
    // offline replay never initializes a serial port or claims credentials.
    private static Result Decode(Func<int,byte[]> exact,Action checkEnd,byte[]? expectedProfile)
    {
        int records=0;Profile? profile=null;string? error=null;
        var steps=new List<J1979CampaignSemantics.Step>();
        J1979CampaignSemantics.Summary? summary=null;
        try{
            var counts=new uint[6];
            for(int seq=0;seq<2048;seq++){
                byte[] head=exact(8);
                int kind=head[3],len=BinaryPrimitives.ReadUInt16LittleEndian(head.AsSpan(6));
                if(head[0]!='C'||head[1]!='J'||head[2]!=1||
                    BinaryPrimitives.ReadUInt16LittleEndian(head.AsSpan(4))!=seq||len>4110)
                    throw new IOException("Invalid CJ/1 frame");
                byte[] tail=exact(len+4);
                byte[] combined=new byte[len+8];head.CopyTo(combined,0);tail.AsSpan(0,len).CopyTo(combined.AsSpan(8));
                if(BinaryDiscovery.Crc32(combined)!=BinaryPrimitives.ReadUInt32LittleEndian(tail.AsSpan(len)))
                    throw new IOException("CJ/1 CRC mismatch");
                uint U32(int at)=>BinaryPrimitives.ReadUInt32LittleEndian(tail.AsSpan(at));
                if(seq==0){
                    if(kind!=1||len!=13||tail[8]>1||
                        (expectedProfile is not null&&!tail.AsSpan(0,13).SequenceEqual(expectedProfile)))
                        throw new IOException("Unexpected CJ/1 campaign profile");
                    uint tx=U32(0),rx=U32(4),budget=U32(9);bool ext=tail[8]==1;
                    if(!J1979UsbAuth.PhysicalPair(tx,rx,ext)||budget is <1 or >600000)
                        throw new IOException("Invalid CJ/1 physical profile");
                    profile=new(tx,rx,ext,(int)budget);
                }else if(kind==2){
                    int state=tail[0];
                    if(len<9||state is <1 or >5)throw new IOException("Invalid CJ/1 observation");
                    int req=tail[1],res=BinaryPrimitives.ReadUInt16LittleEndian(tail.AsSpan(6));
                    if(req is <1 or >7||res>4095||len!=8+req+res||((state<=3)!=(res>0)))
                        throw new IOException("Invalid CJ/1 observation length");
                    steps.Add(new(seq,state,U32(2),tail[8..(8+req)],tail[(8+req)..len]));
                    counts[state]++;
                }else if(kind==3){
                    if(len!=22||tail[0] is <1 or >5||U32(2)!=(uint)(seq-1)||
                        U32(6)!=counts[1]||U32(10)!=counts[2]||U32(14)!=counts[3]||U32(18)!=counts[4])
                        throw new IOException("Inconsistent CJ/1 summary");
                    checkEnd();
                    summary=J1979CampaignSemantics.Verify(steps,tail[0],tail[1]);
                    return new(false,true,records+1,null){
                        CaptureProfile=profile,Steps=steps.AsReadOnly(),Summary=summary};
                }else throw new IOException("Unexpected CJ/1 record");
                records++;
            }
            throw new IOException("CJ/1 record limit exceeded");
        }catch(Exception ex) when(ex is IOException or TimeoutException or UnauthorizedAccessException or InvalidOperationException){
            error=ex.Message;
        }
        return new(false,false,records,error){CaptureProfile=profile,Steps=steps.AsReadOnly()};
    }

    internal static Result Inspect(Stream capture)
    {
        if(!capture.CanRead)throw new ArgumentException("Readable CJ/1 stream required");
        // Each read is limited by the record format; the decoder caps
        // records, payload length and terminal position for all streams.
        return Decode(size=>{
            var bytes=new byte[size];capture.ReadExactly(bytes);return bytes;
        },()=>{
            if(capture.ReadByte()!=-1)throw new IOException("Trailing CJ/1 bytes");
        },null);
    }

    internal Result RunRequest(byte[] hello,int budget,byte[] key,Stream raw)
    {
        if(used)throw new IOException("Fresh CU/1 session required");
        if(key.Length!=32||budget is <1 or >600000||!raw.CanWrite)throw new ArgumentException("Invalid capture parameters");
        used=true;bool authenticated=false;
        Result result=new(false,false,0,"USB campaign not started");
        try{
            long start=now();
            link.Write(hello,Remaining(start,5000));
            byte[] challenge=Exact(J1979UsbAuth.ChallengeSize,start,5000,null);
            byte[] proof=J1979UsbAuth.Proof(hello,challenge,key);authenticated=true;
            link.CheckNoBufferedInput();link.Write(proof,Remaining(start,5000));
            start=now();int limit=budget+15000;
            result=Decode(size=>Exact(size,start,limit,raw),()=>{
                link.CheckNoBufferedInput();_ = Remaining(start,limit);
            },hello[4..17]) with {DeviceCredentialAuthenticated=authenticated};
        }catch(Exception ex) when(ex is IOException or TimeoutException or UnauthorizedAccessException or InvalidOperationException){
            result=result with {DeviceCredentialAuthenticated=authenticated,FrameIntegrityVerified=false,Summary=null,Error=ex.Message};
        }finally{
            try{link.Dispose();}catch(Exception ex) when(ex is IOException or TimeoutException or InvalidOperationException){
                result=result with {FrameIntegrityVerified=false,Summary=null,Error=result.Error??ex.Message};
            }
            try{raw.Flush();}catch(IOException ex){
                result=result with {FrameIntegrityVerified=false,Summary=null,Error=result.Error??ex.Message};
            }
        }
        return result;
    }
}
