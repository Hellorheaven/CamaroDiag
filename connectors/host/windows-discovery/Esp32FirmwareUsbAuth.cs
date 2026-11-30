using System.Buffers.Binary;
using System.Security.Cryptography;
namespace CamaroDiagConnectors.Windows;

/// <summary>Firmware-only CDA/1 host. Credentials are provisioned independently of Firebase and publisher keys.</summary>
internal static class Esp32FirmwareUsbAuth
{
    private const int Header=12,Tag=32,MaxFrame=1048,IdentitySize=57;
    private static void Require(bool ok,string why){if(!ok)throw new IOException(why);}
    private static bool Nonzero(byte[] b)=>b.Any(x=>x!=0);
    private static byte[] Prefix(byte kind)=>[0x43,0x44,0x41,kind];
    private static bool HasPrefix(ReadOnlySpan<byte> b,byte kind)=>b.Length>=4&&b[..4].SequenceEqual(Prefix(kind));
    private static byte[] Mac(byte[] key,byte[] data)=>HMACSHA256.HashData(key,data);
    private static byte[] Tagged(byte[] key,byte domain,byte[] transcript)=>Mac(key,[.."CDA1MAC"u8.ToArray(),domain,..transcript]);
    private static int Remaining(long end,Func<bool> current){
        long left=end-Environment.TickCount64;
        Require(current()&&left>0,"USB authentication deadline or authorization lost");
        return (int)Math.Min(left,120000);
    }
    private static long Deadline(int timeoutMs){
        Require(timeoutMs is >=1 and <=120000,"USB authentication timeout bounds");
        return Environment.TickCount64+timeoutMs;
    }
    private static byte[] Read(Esp32S3RomProbe.IUsbRomLink link,int size,long end,Func<bool> current){
        Require(size is >=1 and <=Header+MaxFrame+Tag,"USB authentication read bounds");
        var b=new byte[size];
        for(int i=0;i<size;i++){
            long left=end-Environment.TickCount64;
            Require(current()&&left>0,"USB authorization or deadline lost");
            int value=link.ReadByte((int)Math.Min(left,120000));
            Require(value is >=0 and <=255,"USB disconnected");
            b[i]=(byte)value;
        }
        Require(current(),"USB authorization revoked");return b;
    }
    private static uint Crc(ReadOnlySpan<byte> bytes){
        uint crc=0xffffffff;
        foreach(byte b in bytes){crc^=b;for(int i=0;i<8;i++)crc=(crc>>1)^((crc&1)!=0?0xedb88320u:0u);}
        return crc^0xffffffff;
    }
    private static bool ValidFrame(byte[] b,bool ack){
        if(b.Length is <16 or >MaxFrame||!b.AsSpan(0,3).SequenceEqual("CDU"u8)||b[3]!=1||b[5]!=0)return false;
        int op=b[4],length=BinaryPrimitives.ReadUInt16LittleEndian(b.AsSpan(10));
        return (op&0x7f) is >=1 and <=5&&((op&128)!=0)==ack&&
            BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(6))!=0&&length<=1032&&b.Length==16+length&&
            BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(b.Length-4))==Crc(b.AsSpan(0,b.Length-4));
    }
    internal sealed class Session(Esp32S3RomProbe.IUsbRomLink link,byte[] key,
        ConnectorFirmwareUpdate.Admission observed,Func<bool> current):IDisposable
    {
        private uint sent,received;
        private bool closed;
        internal ConnectorFirmwareUpdate.Admission ReadAdmission(){
            Require(!closed&&current(),"USB authentication revoked");
            return new(observed.Identity with{Board=observed.Identity.Board.ToArray(),Digest=observed.Identity.Digest.ToArray()},
                observed.Nonce.ToArray(),observed.Capacity);
        }
        internal byte[] Exchange(byte[] frame,int timeoutMs){
            try{
                Require(!closed&&current()&&ValidFrame(frame,false)&&sent<uint.MaxValue&&received<uint.MaxValue,
                    "Invalid authenticated CDU request");
                long end=Deadline(timeoutMs);
                var header=new byte[Header];Prefix(5).CopyTo(header,0);header[4]=1;
                BinaryPrimitives.WriteUInt32LittleEndian(header.AsSpan(6),sent+1);
                BinaryPrimitives.WriteUInt16LittleEndian(header.AsSpan(10),(ushort)frame.Length);
                byte[] authenticated=[..header,..frame];
                link.Write([..authenticated,..Mac(key,authenticated)],Remaining(end,current));sent++;
                var incoming=Read(link,Header,end,current);
                int length=BinaryPrimitives.ReadUInt16LittleEndian(incoming.AsSpan(10));
                Require(HasPrefix(incoming,5)&&incoming[4]==2&&incoming[5]==0&&
                    BinaryPrimitives.ReadUInt32LittleEndian(incoming.AsSpan(6))==received+1&&length is >=16 and <=MaxFrame,
                    "Invalid authenticated CDU header");
                var response=Read(link,length,end,current);
                var tag=Read(link,Tag,end,current);
                Require(CryptographicOperations.FixedTimeEquals(Mac(key,[..incoming,..response]),tag)&&ValidFrame(response,true),
                    "Invalid authenticated CDU response");
                received++;return response;
            }catch{Dispose();throw;}
        }
        public void Dispose(){
            if(closed)return;closed=true;CryptographicOperations.ZeroMemory(key);link.Dispose();
        }
    }
    internal static Session Authenticate(Esp32S3RomProbe.IUsbRomLink link,byte[] credential,byte[] expectedBoard,Func<bool> current,int timeoutMs=10000){
        var key=credential.ToArray();byte[]? session=null;
        try{
            var board=expectedBoard.ToArray();
            Require(key.Length==32&&Nonzero(key)&&board.Length==16&&Nonzero(board)&&current(),
                "Independent USB credential and expected board required");
            var host=RandomNumberGenerator.GetBytes(32);
            Require(Nonzero(host),"Invalid host challenge");
            long end=Deadline(timeoutMs);link.Write([..Prefix(1),..host],Remaining(end,current));
            var challenge=Read(link,4+IdentitySize+64,end,current);
            Require(HasPrefix(challenge,2),"Invalid device challenge");
            var identity=challenge.AsSpan(4,IdentitySize);
            var actual=identity[..16].ToArray();var digest=identity[20..52].ToArray();
            int version=BinaryPrimitives.ReadInt32LittleEndian(identity[16..]);
            int capacity=BinaryPrimitives.ReadInt32LittleEndian(identity[52..]);
            var nonce=challenge.AsSpan(4+IdentitySize,32).ToArray();
            Require(CryptographicOperations.FixedTimeEquals(actual,board)&&version>0&&Nonzero(digest)&&
                capacity is >0 and <=ConnectorFirmwareUpdate.MaxImage&&identity[56]==1&&Nonzero(nonce)&&
                !CryptographicOperations.FixedTimeEquals(host,nonce),"Invalid connector identity");
            byte[] transcript=[..host,..identity.ToArray(),..nonce];
            Require(CryptographicOperations.FixedTimeEquals(Tagged(key,(byte)'D',transcript),challenge.AsSpan(challenge.Length-Tag)),
                "Connector authentication failed");
            var derived=Tagged(key,(byte)'K',transcript);session=derived;
            Require(Nonzero(derived)&&current(),"Invalid USB session key or authorization");
            link.Write([..Prefix(3),..Tagged(key,(byte)'H',transcript)],Remaining(end,current));
            var ready=Read(link,36,end,current);
            Require(HasPrefix(ready,4)&&CryptographicOperations.FixedTimeEquals(Tagged(derived,(byte)'R',transcript),ready.AsSpan(4)),
                "Connector authentication confirmation failed");
            _=Remaining(end,current);
            var result=new Session(link,derived,new(new(actual,version,digest),nonce,capacity),current);
            session=null;return result;
        }catch{link.Dispose();throw;}
        finally{CryptographicOperations.ZeroMemory(key);if(session!=null)CryptographicOperations.ZeroMemory(session);}
    }
}
