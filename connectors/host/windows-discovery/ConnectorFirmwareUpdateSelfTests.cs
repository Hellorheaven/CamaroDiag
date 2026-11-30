using System.Buffers.Binary;
using System.Security.Cryptography;
namespace CamaroDiagConnectors.Windows;
internal static class ConnectorFirmwareUpdateSelfTests
{
    private static readonly byte[] Board=[8,..new byte[15]],Nonce=[2,..new byte[31]];
    private static readonly byte[] Image=Enumerable.Range(0,1025).Select(i=>(byte)(i&255)).ToArray();
    private static readonly byte[] Digest=SHA256.HashData(Image);
    private static readonly ConnectorFirmwareUpdate.Identity Old=new(Board,1,Enumerable.Repeat((byte)9,32).ToArray()),Fresh=new(Board,2,Digest);
    private static void Check(bool b){if(!b)throw new Exception("CDU fixture assertion failed");}
    private static void Reject(Action f){try{f();}catch(IOException){return;}throw new Exception("Expected CDU rejection");}
    private static uint Crc(ReadOnlySpan<byte> bytes){
        uint v=0xffffffff;
        foreach(var b in bytes){v^=b;for(int i=0;i<8;i++)v=(v>>1)^((v&1)!=0?0xedb88320u:0u);}
        return v^0xffffffff;
    }
    private sealed class Link(bool badAck=false,bool badReboot=false,bool wrongNonce=false):ConnectorFirmwareUpdate.IAuthenticatedUsb
    {
        internal int Commands,Accepted,Seq;
        internal bool Closed,Activated;
        public ConnectorFirmwareUpdate.Admission ReadAdmission()=>new(Old,wrongNonce?new byte[32]:Nonce,2048);
        public byte[] Exchange(byte[] frame,int timeoutMs)
        {
            Check(timeoutMs==10000);
            byte op=frame[4];
            Check(BinaryPrimitives.ReadInt32LittleEndian(frame.AsSpan(6))==++Commands);
            Check(BinaryPrimitives.ReadUInt16LittleEndian(frame.AsSpan(10))==frame.Length-16);
            Check(BinaryPrimitives.ReadUInt32LittleEndian(frame.AsSpan(frame.Length-4))==Crc(frame.AsSpan(0,frame.Length-4)));
            byte result=0,phase;
            switch(op){
                case 1:
                    Check(frame.AsSpan(12,88).SequenceEqual(ConnectorFirmwareUpdate.SigningBytes(Board,2,Image.Length,Digest,Nonce).AsSpan(8)));
                    phase=1;break;
                case 2:
                    Check(BinaryPrimitives.ReadInt32LittleEndian(frame.AsSpan(12))==Seq&&
                        BinaryPrimitives.ReadInt32LittleEndian(frame.AsSpan(16))==Accepted);
                    int n=frame.Length-24;
                    Check(frame.AsSpan(20,n).SequenceEqual(Image.AsSpan(Accepted,n)));
                    Accepted+=n;Seq++;phase=1;break;
                case 3:Check(Accepted==Image.Length);phase=2;break;
                case 4:Activated=true;phase=3;break;
                case 5:result=8;phase=5;break;
                default:throw new Exception("Unexpected op");
            }
            var a=new byte[28];
            "CDU"u8.CopyTo(a);a[3]=1;a[4]=(byte)(op|128);a[12]=result;a[13]=phase;
            BinaryPrimitives.WriteInt32LittleEndian(a.AsSpan(6),Commands);
            BinaryPrimitives.WriteUInt16LittleEndian(a.AsSpan(10),12);
            BinaryPrimitives.WriteInt32LittleEndian(a.AsSpan(16),Seq);
            BinaryPrimitives.WriteInt32LittleEndian(a.AsSpan(20),Accepted);
            BinaryPrimitives.WriteUInt32LittleEndian(a.AsSpan(24),Crc(a.AsSpan(0,24)));
            if(badAck)a[24]^=1;
            return a;
        }
        public ConnectorFirmwareUpdate.Identity RebootAndReadAuthenticatedIdentity(int timeoutMs){
            Check(timeoutMs==60000&&Activated);return badReboot?Old:Fresh;
        }
        public void Dispose(){Closed=true;}
    }
    internal static void Run()
    {
        using var key=RSA.Create(2048);
        var canonical=ConnectorFirmwareUpdate.SigningBytes(Board,2,Image.Length,Digest,Nonce);
        Check(canonical.Length==96&&canonical[8]==8&&canonical[24]==2&&canonical[28]==1&&canonical[29]==4);
        var sig=key.SignData(canonical,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
        byte[] packageBytes=[..canonical,(byte)sig.Length,(byte)(sig.Length>>8),..sig,..Image];
        ConnectorFirmwarePackage.Package Parse(byte[] bytes){
            using var stream=new MemoryStream(bytes,false);return ConnectorFirmwarePackage.Read(stream);
        }
        var admission=new Link().ReadAdmission();
        var publisherPin=SHA256.HashData(key.ExportSubjectPublicKeyInfo());
        var txLink=new Link();
        using(var tx=new ConnectorFirmwareTransaction(txLink,()=>true)){
            Check(tx.ReadChallenge().NonceHex.StartsWith("02")&&txLink.Commands==0);
            Check(tx.Install(Parse(packageBytes),key,publisherPin,()=>true,()=>true).Version==2);
            Check(tx.Status==ConnectorFirmwareTransaction.Phase.Complete&&txLink.Closed);
        }
        var wrongPin=new Link();
        using(var tx=new ConnectorFirmwareTransaction(wrongPin,()=>true)){
            Reject(()=>tx.Install(Parse(packageBytes),key,new byte[32],()=>throw new Exception("Unexpected approval"),()=>true));
            Check(wrongPin.Closed&&wrongPin.Commands==0);
        }
        var declined=new Link();
        using(var tx=new ConnectorFirmwareTransaction(declined,()=>true)){
            Reject(()=>tx.Install(Parse(packageBytes),key,publisherPin,()=>false,()=>throw new Exception("Unexpected activation")));
            Check(tx.Status==ConnectorFirmwareTransaction.Phase.Closed&&declined.Closed&&declined.Commands==0);
        }
        var revoked=new Link();bool allowedNow=true;
        using(var tx=new ConnectorFirmwareTransaction(revoked,()=>allowedNow)){
            Reject(()=>tx.Install(Parse(packageBytes),key,publisherPin,()=>{allowedNow=false;return true;},()=>true));
            Check(revoked.Closed&&revoked.Commands==0);
        }
        var during=new Link();allowedNow=true;
        using(var tx=new ConnectorFirmwareTransaction(during,()=>allowedNow)){
            Reject(()=>tx.Install(Parse(packageBytes),key,publisherPin,()=>true,()=>true,(_,_)=>allowedNow=false));
            Check(during.Closed&&!during.Activated&&during.Commands==2);
        }
        var aborted=new Link();
        using(var tx=new ConnectorFirmwareTransaction(aborted,()=>true)){
            Reject(()=>tx.Install(Parse(packageBytes),key,publisherPin,()=>true,()=>true,(_,_)=>tx.Cancel()));
            Check(aborted.Commands==2&&!aborted.Activated&&aborted.Closed&&tx.Status==ConnectorFirmwareTransaction.Phase.Closed);
        }
        var preCancelled=new Link();
        using(var tx=new ConnectorFirmwareTransaction(preCancelled,()=>true)){
            tx.Cancel();
            Reject(()=>tx.Install(Parse(packageBytes),key,publisherPin,()=>throw new Exception("Unexpected approval"),()=>true));
            Check(preCancelled.Closed&&preCancelled.Commands==0);
        }
        Parse(packageBytes).Verify(key,admission);
        var packageLink=new Link();Check(Parse(packageBytes).Install(packageLink,key,()=>true).Version==2&&packageLink.Commands==5);
        foreach(int n in new[]{0,95,96,97,packageBytes.Length-1})Reject(()=>Parse(packageBytes[..n]));
        Reject(()=>Parse([..packageBytes,1]));
        var changed=packageBytes.ToArray();changed[^1]^=1;Reject(()=>Parse(changed));
        changed=packageBytes.ToArray();changed[98]^=1;Reject(()=>Parse(changed).Verify(key,admission));
        Reject(()=>Parse(packageBytes).Verify(key,new Link(wrongNonce:true).ReadAdmission()));
        Reject(()=>Parse(packageBytes).Verify(key,admission with{Identity=admission.Identity with{Version=2}}));
        Reject(()=>Parse(packageBytes).Verify(key,admission with{Capacity=1024}));
        ConnectorFirmwareUpdate.Identity Run(Link link,bool allowed=true,byte[]? proof=null)=>
            ConnectorFirmwareUpdate.Update(link,key,Image,Board,2,Nonce,proof??sig,()=>allowed);
        var good=new Link();Check(Run(good).Version==2&&good.Closed&&good.Commands==5&&good.Activated);
        var cancel=new Link();Reject(()=>Run(cancel,false));Check(cancel.Closed&&!cancel.Activated&&cancel.Commands==5);
        var bad=new Link(badAck:true);Reject(()=>Run(bad));Check(bad.Closed&&!bad.Activated&&bad.Commands==1);
        var reboot=new Link(badReboot:true);Reject(()=>Run(reboot));Check(reboot.Closed&&reboot.Activated);
        var nonce=new Link(wrongNonce:true);Reject(()=>Run(nonce));Check(nonce.Closed&&nonce.Commands==0);
        var tampered=sig.ToArray();tampered[0]^=1;
        var invalid=new Link();Reject(()=>Run(invalid,proof:tampered));Check(invalid.Closed&&invalid.Commands==0);
        Console.WriteLine("C# CDU signed transfer fixtures passed");
    }
}
