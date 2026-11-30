using System.Buffers.Binary;
using System.Security.Cryptography;

namespace CamaroDiagConnectors.Windows;

internal static class ConnectorFirmwareUpdate
{
    internal const int Block = 1024, MaxImage = 16 * 1024 * 1024;
    internal sealed record Identity(byte[] Board, int Version, byte[] Digest);
    internal sealed record Admission(Identity Identity, byte[] Nonce, int Capacity);
    internal interface IAuthenticatedUsb : IDisposable
    {
        // Must authenticate an exclusive USB-C connection to an isolated connector.
        Admission ReadAdmission();
        byte[] Exchange(byte[] frame, int timeoutMs);
        Identity RebootAndReadAuthenticatedIdentity(int timeoutMs);
    }
    internal sealed record Ack(byte Result, byte Phase, int Sequence, int Accepted);
    private static void Require(bool value, string message)
    {
        if (!value) throw new IOException(message);
    }
    private static uint Crc(ReadOnlySpan<byte> bytes)
    {
        uint v=0xffffffff;
        foreach(var b in bytes)
        {
            v^=b;
            for(int i=0;i<8;i++)v=(v>>1)^((v&1)!=0?0xedb88320u:0u);
        }
        return v^0xffffffff;
    }
    internal static byte[] SigningBytes(byte[] board,int version,int size,byte[] digest,byte[] nonce)
    {
        Require(board.Length==16&&board.Any(b=>b!=0)&&version>0&&size is >0 and <=MaxImage&&
            digest.Length==32&&digest.Any(b=>b!=0)&&nonce.Length==32&&nonce.Any(b=>b!=0),"Invalid firmware manifest");
        var data=new byte[96];
        "CDU1-MAN"u8.CopyTo(data);
        board.CopyTo(data,8);
        BinaryPrimitives.WriteInt32LittleEndian(data.AsSpan(24),version);
        BinaryPrimitives.WriteInt32LittleEndian(data.AsSpan(28),size);
        digest.CopyTo(data,32);nonce.CopyTo(data,64);
        return data;
    }
    internal static byte[] Frame(byte op,int id,ReadOnlySpan<byte> payload)
    {
        Require(op is >=1 and <=5&&id>0&&payload.Length<=1032,"Invalid CDU request");
        var data=new byte[16+payload.Length];
        "CDU"u8.CopyTo(data);data[3]=1;data[4]=op;
        BinaryPrimitives.WriteInt32LittleEndian(data.AsSpan(6),id);
        BinaryPrimitives.WriteUInt16LittleEndian(data.AsSpan(10),(ushort)payload.Length);
        payload.CopyTo(data.AsSpan(12));
        BinaryPrimitives.WriteUInt32LittleEndian(data.AsSpan(data.Length-4),Crc(data.AsSpan(0,data.Length-4)));
        return data;
    }
    internal static Ack ParseAck(byte[] data,byte op,int id)
    {
        Require(data.Length==28&&data.AsSpan(0,3).SequenceEqual("CDU"u8)&&data[3]==1&&
            data[4]==(op|128)&&data[5]==0&&BinaryPrimitives.ReadInt32LittleEndian(data.AsSpan(6))==id&&
            BinaryPrimitives.ReadUInt16LittleEndian(data.AsSpan(10))==12&&data[14]==0&&data[15]==0&&
            BinaryPrimitives.ReadUInt32LittleEndian(data.AsSpan(24))==Crc(data.AsSpan(0,24)),"Invalid CDU acknowledgement");
        var a=new Ack(data[12],data[13],BinaryPrimitives.ReadInt32LittleEndian(data.AsSpan(16)),BinaryPrimitives.ReadInt32LittleEndian(data.AsSpan(20)));
        Require(a.Result<=13&&a.Phase<=6&&a.Sequence is >=0 and <=16384&&a.Accepted is >=0 and <=MaxImage,"Invalid CDU status");
        return a;
    }
    // Publisher key is trusted provisioning, never supplied by a downloaded bundle.
    internal static Identity Update(IAuthenticatedUsb link,RSA publisherKey,byte[] image,byte[] board,
        int version,byte[] nonce,byte[] signature,Func<bool> confirmActivation,Action<int,int>? progress=null)
    {
        using(link)
        {
            Require(image.Length is >0 and <=MaxImage&&publisherKey.KeySize is >=2048 and <=4096&&
                signature.Length==(publisherKey.KeySize+7)/8,"Invalid firmware package size or key");
            var snapshot=image.ToArray();var target=board.ToArray();var proof=signature.ToArray();var challenge=nonce.ToArray();
            var digest=SHA256.HashData(snapshot);
            var signed=SigningBytes(target,version,snapshot.Length,digest,challenge);
            Require(publisherKey.VerifyData(signed,proof,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1),"Firmware signature invalid");
            var admission=link.ReadAdmission();var before=admission.Identity;
            Require(before.Board.AsSpan().SequenceEqual(target)&&before.Version>0&&before.Version<version&&
                before.Digest.Length==32&&before.Digest.Any(b=>b!=0)&&admission.Nonce.AsSpan().SequenceEqual(challenge)&&
                admission.Capacity>=snapshot.Length,"Wrong connector, session, capacity or downgrade");
            int id=0;
            Ack Send(byte op,byte[] payload)=>ParseAck(link.Exchange(Frame(op,++id,payload),10000),op,id);
            void Request(byte op,byte[] payload,int phase,int seq,int accepted)
            {
                var ack=Send(op,payload);
                Require(ack.Result==0&&ack.Phase==phase&&ack.Sequence==seq&&ack.Accepted==accepted,"Firmware transfer rejected");
            }
            var begin=new byte[90+proof.Length];
            signed.AsSpan(8).CopyTo(begin);
            BinaryPrimitives.WriteUInt16LittleEndian(begin.AsSpan(88),(ushort)proof.Length);
            proof.CopyTo(begin,90);
            Request(1,begin,1,0,0);
            int offset=0,seq=0;
            while(offset<snapshot.Length)
            {
                int n=Math.Min(Block,snapshot.Length-offset);
                var payload=new byte[8+n];
                BinaryPrimitives.WriteInt32LittleEndian(payload,seq);
                BinaryPrimitives.WriteInt32LittleEndian(payload.AsSpan(4),offset);
                snapshot.AsSpan(offset,n).CopyTo(payload.AsSpan(8));
                Request(2,payload,1,seq+1,offset+n);
                seq++;offset+=n;progress?.Invoke(offset,snapshot.Length);
            }
            Request(3,[],2,seq,offset);
            if(!confirmActivation())
            {
                var cancelled=Send(5,[]);
                Require(cancelled.Result==8&&cancelled.Phase==5&&cancelled.Sequence==seq&&cancelled.Accepted==offset,"Cancellation not acknowledged");
                throw new IOException("Activation cancelled");
            }
            Request(4,[],3,seq,offset);
            var after=link.RebootAndReadAuthenticatedIdentity(60000);
            Require(after.Board.AsSpan().SequenceEqual(target)&&after.Version==version&&
                CryptographicOperations.FixedTimeEquals(after.Digest,digest),"Post-reboot identity mismatch");
            return after;
        }
    }
}


// Signed CDU1-MAN container, bound to one authenticated device session.
// No USB access or implicit trust in a key shipped inside the package.
internal static class ConnectorFirmwarePackage
{
    private static void Require(bool ok,string why){if(!ok)throw new IOException(why);}
    private static byte[] Exact(Stream input,int size){
        Require(size is >0 and <=ConnectorFirmwareUpdate.MaxImage,"Firmware package bounds");
        var bytes=new byte[size];input.ReadExactly(bytes);return bytes;
    }
    internal sealed class Package(byte[] board,int version,byte[] nonce,byte[] image,byte[] signature,byte[] canonical){
        internal object Details()=>new{kind="update",board=Convert.ToHexString(board).ToLowerInvariant(),
            version,image_bytes=image.Length,image_sha256=Convert.ToHexString(canonical.AsSpan(32,32)).ToLowerInvariant(),
            signature_verified=false,usb_authenticated=false,write_authorized=false};
        internal void Verify(RSA publisher,ConnectorFirmwareUpdate.Admission admission){
            Require(publisher.KeySize is >=2048 and <=4096&&signature.Length==(publisher.KeySize+7)/8,"Invalid publisher key");
            Require(admission.Identity.Board.AsSpan().SequenceEqual(board)&&admission.Nonce.AsSpan().SequenceEqual(nonce)&&
                admission.Identity.Version>0&&admission.Identity.Version<version&&admission.Capacity>=image.Length&&
                admission.Identity.Digest.Length==32&&admission.Identity.Digest.Any(x=>x!=0),
                "Firmware package does not match current authenticated connector");
            Require(publisher.VerifyData(canonical,signature,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1),
                "Invalid firmware publisher signature");
        }
        internal ConnectorFirmwareUpdate.Identity Install(ConnectorFirmwareUpdate.IAuthenticatedUsb link,RSA publisher,
            Func<bool> confirm,Action<int,int>? progress=null)=>
            ConnectorFirmwareUpdate.Update(link,publisher,image,board,version,nonce,signature,confirm,progress);
    }
    internal static Package Read(Stream input){
        var canonical=Exact(input,96);
        Require(canonical.AsSpan(0,8).SequenceEqual("CDU1-MAN"u8),"Not a connector update package");
        var board=canonical.AsSpan(8,16).ToArray();
        int version=BinaryPrimitives.ReadInt32LittleEndian(canonical.AsSpan(24));
        int size=BinaryPrimitives.ReadInt32LittleEndian(canonical.AsSpan(28));
        var digest=canonical.AsSpan(32,32).ToArray();var nonce=canonical.AsSpan(64,32).ToArray();
        Require(version>0&&size is >0 and <=ConnectorFirmwareUpdate.MaxImage&&
            board.Any(x=>x!=0)&&digest.Any(x=>x!=0)&&nonce.Any(x=>x!=0),"Invalid firmware manifest");
        int sigSize=BinaryPrimitives.ReadUInt16LittleEndian(Exact(input,2));
        Require(sigSize is >=256 and <=512,"Invalid publisher signature length");
        var signature=Exact(input,sigSize);var image=Exact(input,size);
        Require(input.ReadByte()==-1,"Trailing firmware package bytes");
        Require(CryptographicOperations.FixedTimeEquals(digest,SHA256.HashData(image)),"Firmware image digest mismatch");
        Require(CryptographicOperations.FixedTimeEquals(canonical,
            ConnectorFirmwareUpdate.SigningBytes(board,version,size,digest,nonce)),"Noncanonical firmware package");
        return new(board,version,nonce,image,signature,canonical);
    }
}


// Owns exactly one authenticated, isolated USB session while the publisher
// signs its challenge. No flash command before explicit transfer approval.
internal sealed class ConnectorFirmwareTransaction:IDisposable
{
    internal enum Phase{WaitingPackage,Transferring,Complete,Closed}
    internal sealed record Challenge(string BoardHex,string NonceHex,int InstalledVersion,int Capacity);
    private readonly ConnectorFirmwareUpdate.IAuthenticatedUsb usb;
    private readonly Func<bool> admitted;
    private readonly ConnectorFirmwareUpdate.Admission initial;
    private Phase phase=Phase.WaitingPackage;
    private int released,cancelled;
    private readonly object gate=new();
    private static void Require(bool ok,string message){if(!ok)throw new IOException(message);}
    private void Current()=>Require(System.Threading.Volatile.Read(ref cancelled)==0&&admitted(),"Firmware USB authorization lost");
    internal ConnectorFirmwareTransaction(ConnectorFirmwareUpdate.IAuthenticatedUsb usb,Func<bool> admitted){
        this.usb=usb;this.admitted=admitted;
        try{
            Current();
            var a=usb.ReadAdmission();
            Require(a.Identity.Board.Length==16&&a.Identity.Board.Any(x=>x!=0)&&a.Identity.Version>0&&
                a.Identity.Digest.Length==32&&a.Identity.Digest.Any(x=>x!=0)&&
                a.Nonce.Length==32&&a.Nonce.Any(x=>x!=0)&&a.Capacity is >0 and <=ConnectorFirmwareUpdate.MaxImage,
                "Invalid authenticated admission");
            initial=new(a.Identity with{Board=a.Identity.Board.ToArray(),Digest=a.Identity.Digest.ToArray()},a.Nonce.ToArray(),a.Capacity);
        }catch{usb.Dispose();throw;}
    }
    internal Phase Status{get{lock(gate)return phase;}}
    internal Challenge ReadChallenge(){lock(gate){
        Require(phase==Phase.WaitingPackage,"Firmware transaction is not awaiting a package");
        try{
            Current();
            var a=usb.ReadAdmission();
            Require(a.Identity.Board.AsSpan().SequenceEqual(initial.Identity.Board)&&a.Identity.Version==initial.Identity.Version&&
                a.Identity.Digest.AsSpan().SequenceEqual(initial.Identity.Digest)&&a.Nonce.AsSpan().SequenceEqual(initial.Nonce)&&
                a.Capacity==initial.Capacity,"USB session changed");
            return new(Convert.ToHexString(initial.Identity.Board).ToLowerInvariant(),
                Convert.ToHexString(initial.Nonce).ToLowerInvariant(),initial.Identity.Version,initial.Capacity);
        }catch{Dispose();throw;}
    }}
    private sealed class Guarded(ConnectorFirmwareTransaction owner):ConnectorFirmwareUpdate.IAuthenticatedUsb{
        public ConnectorFirmwareUpdate.Admission ReadAdmission(){owner.Current();return owner.usb.ReadAdmission();}
        public byte[] Exchange(byte[] frame,int timeoutMs){
            owner.Current();var result=owner.usb.Exchange(frame,timeoutMs);owner.Current();return result;
        }
        public ConnectorFirmwareUpdate.Identity RebootAndReadAuthenticatedIdentity(int timeoutMs){
            owner.Current();var result=owner.usb.RebootAndReadAuthenticatedIdentity(timeoutMs);owner.Current();return result;
        }
        public void Dispose()=>owner.Release();
    }
    internal ConnectorFirmwareUpdate.Identity Install(ConnectorFirmwarePackage.Package package,RSA publisher,
        byte[] publisherPin,Func<bool> confirmTransfer,Func<bool> confirmActivation,Action<int,int>? progress=null){lock(gate){
        Require(phase==Phase.WaitingPackage,"Firmware transaction is not awaiting a package");
        try{
            _=ReadChallenge();
            Require(publisherPin.Length==32&&CryptographicOperations.FixedTimeEquals(publisherPin,
                SHA256.HashData(publisher.ExportSubjectPublicKeyInfo())),"Untrusted publisher key");
            package.Verify(publisher,initial);Current();
            Require(confirmTransfer(),"Firmware transfer cancelled before writing");
            _=ReadChallenge();phase=Phase.Transferring;
            var result=package.Install(new Guarded(this),publisher,()=>{Current();return confirmActivation();},progress);
            phase=Phase.Complete;return result;
        }catch{Dispose();throw;}
        finally{Release();}
    }}
    private void Release(){if(System.Threading.Interlocked.Exchange(ref released,1)==0)usb.Dispose();}
    internal void Cancel()=>System.Threading.Interlocked.Exchange(ref cancelled,1);
    public void Dispose(){Cancel();lock(gate){if(phase!=Phase.Complete)phase=Phase.Closed;Release();}}
}
