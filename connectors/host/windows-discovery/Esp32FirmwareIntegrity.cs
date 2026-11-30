using System.Buffers.Binary;
using System.Security.Cryptography;

namespace CamaroDiagConnectors.Windows;
internal static class Esp32FirmwareIntegrity
{
    internal const int MaxImageBytes=16*1024*1024;
    private const int Block=1024;
    private static void Require(bool ok,string why){if(!ok)throw new IOException(why);}
    internal static byte[] Checksum(string record,string filename){
        if(record.EndsWith('\n'))record=record[..^1];
        if(record.EndsWith('\r'))record=record[..^1];
        Require(record.Length==66+filename.Length&&record[64]==' '&&record[65] is ' ' or '*'&&
            record[66..]==filename&&!record.Contains('\r')&&!record.Contains('\n'),"Invalid SHA-256 sidecar");
        return Convert.FromHexString(record[..64]);
    }
    internal static byte[] ReadBounded(Stream input,int maximum){
        using(input){
            Require(maximum>0&&maximum<=MaxImageBytes,"Invalid file bound");
            using var output=new MemoryStream();
            byte[] buffer=new byte[8192];
            int n;
            while((n=input.Read(buffer,0,buffer.Length))>0){
                Require(n<=maximum-output.Length,"Firmware file exceeds bounds");
                output.Write(buffer,0,n);
            }
            return output.ToArray();
        }
    }
    private static uint Crc(ReadOnlySpan<byte> data){
        uint v=0xffffffff;
        foreach(byte b in data){
            v^=b;
            for(int i=0;i<8;i++)v=(v>>1)^((v&1)!=0?0xedb88320u:0u);
        }
        return v^0xffffffff;
    }
    internal static byte[] Frame(byte op,int id,byte[] payload){
        Require(op is >=1 and <=5&&id>0&&payload.Length<=1032,"Invalid CDI frame");
        byte[] b=new byte[16+payload.Length];
        "CDI"u8.CopyTo(b);b[3]=1;b[4]=op;
        BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(6),id);
        BinaryPrimitives.WriteUInt16LittleEndian(b.AsSpan(10),(ushort)payload.Length);
        payload.CopyTo(b,12);
        BinaryPrimitives.WriteUInt32LittleEndian(b.AsSpan(b.Length-4),Crc(b.AsSpan(0,b.Length-4)));
        return b;
    }
    internal static void Ack(byte[] b,byte op,int id,int phase,int seq,int accepted){
        Require(b.Length==28&&b.AsSpan(0,3).SequenceEqual("CDI"u8)&&b[3]==1&&
            b[4]==(op|128)&&b[5]==0&&BinaryPrimitives.ReadInt32LittleEndian(b.AsSpan(6))==id&&
            BinaryPrimitives.ReadUInt16LittleEndian(b.AsSpan(10))==12&&b[12]==0&&b[13]==phase&&
            b[14]==0&&b[15]==0&&BinaryPrimitives.ReadInt32LittleEndian(b.AsSpan(16))==seq&&
            BinaryPrimitives.ReadInt32LittleEndian(b.AsSpan(20))==accepted&&
            BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(24))==Crc(b.AsSpan(0,24)),
            "Firmware rejected or readback mismatch; do not reboot");
    }
    internal static void Update(Esp32S3RomProbe.IUsbRomLink link,byte[] image,byte[] expected,
        Func<bool> confirm,Action<int,int>? progress=null){
        using(link){
            Require(image.Length is >=24 and <=MaxImageBytes&&image[0]==0xe9&&image[12]==9&&image[13]==0,
                "Not an ESP32-S3 application");
            byte[] snapshot=image.ToArray(),digest=SHA256.HashData(snapshot);
            Require(CryptographicOperations.FixedTimeEquals(digest,expected),"Downloaded firmware SHA-256 mismatch");
            Require(confirm(),"Firmware update cancelled");
            int id=0,seq=0,offset=0;
            void Request(byte op,byte[] payload,int phase,int blocks,int accepted,int timeout){
                long end=Environment.TickCount64+timeout;
                link.Write(Frame(op,++id,payload),1000);
                byte[] reply=new byte[28];
                for(int i=0;i<reply.Length;i++){
                    long remaining=end-Environment.TickCount64;
                    Require(remaining>0,"Firmware response timeout");
                    int v=link.ReadByte((int)remaining);
                    Require(v is >=0 and <=255,"USB disconnected");reply[i]=(byte)v;
                }
                Ack(reply,op,id,phase,blocks,accepted);
            }
            byte[] begin=new byte[36];BinaryPrimitives.WriteInt32LittleEndian(begin,snapshot.Length);digest.CopyTo(begin,4);
            Request(1,begin,1,0,0,120000);
            while(offset<snapshot.Length){
                int n=Math.Min(Block,snapshot.Length-offset);
                byte[] payload=new byte[8+n];
                BinaryPrimitives.WriteInt32LittleEndian(payload,seq);
                BinaryPrimitives.WriteInt32LittleEndian(payload.AsSpan(4),offset);
                snapshot.AsSpan(offset,n).CopyTo(payload.AsSpan(8));
                Request(2,payload,1,seq+1,offset+n,10000);
                seq++;offset+=n;progress?.Invoke(offset,snapshot.Length);
            }
            Request(3,[],2,seq,offset,120000);
            Request(4,[],3,seq,offset,10000);
        }
    }
}
