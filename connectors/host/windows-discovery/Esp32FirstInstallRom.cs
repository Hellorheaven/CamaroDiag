using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;
namespace CamaroDiagConnectors.Windows;
internal static class Esp32FirstInstallRom
{
    private const int Block=1024;
    internal interface IQualifiedRomLink:Esp32S3RomProbe.IUsbRomLink{
        Esp32FirstInstallPolicy.Device Inspection();
        bool Current();
        ConnectorFirmwareUpdate.Identity RebootAndVerify(int timeoutMs);
    }
    private static void Require(bool ok,string why){if(!ok)throw new IOException(why);}
    private static byte[] Words(params int[] values){
        var data=new byte[values.Length*4];
        for(int i=0;i<values.Length;i++)BinaryPrimitives.WriteInt32LittleEndian(data.AsSpan(4*i),values[i]);
        return data;
    }
    private static byte[] Encode(byte op,byte[] data,uint checksum){
        Require(op is 8 or 0x14 or 0x0d or 0x0b or 0x13 or 9 or 10 or 2 or 3 or 4 &&data.Length<=16+Block,"Invalid ROM command");
        var raw=new byte[8+data.Length];raw[1]=op;
        BinaryPrimitives.WriteUInt16LittleEndian(raw.AsSpan(2),(ushort)data.Length);
        BinaryPrimitives.WriteUInt32LittleEndian(raw.AsSpan(4),checksum);data.CopyTo(raw,8);
        var output=new List<byte>(raw.Length+2){0xc0};
        foreach(byte b in raw){
            if(b==0xc0){output.Add(0xdb);output.Add(0xdc);}
            else if(b==0xdb){output.Add(0xdb);output.Add(0xdd);}
            else output.Add(b);
        }
        output.Add(0xc0);return output.ToArray();
    }
    private sealed class Protocol(Esp32S3RomProbe.IUsbRomLink link,Action check){
        private readonly Esp32S3RomProbe.Decoder decoder=new();
        private uint responseValue;
        internal byte[] Command(byte op,byte[] data,int expected,int timeoutMs,uint checksum=0,bool skipSync=false){
            check();link.Write(Encode(op,data,checksum),1000);
            long deadline=Environment.TickCount64+timeoutMs;
            for(int i=0;i<(skipSync?8:1);i++){
                byte[]? raw=null;
                while(raw==null){
                    check();long remaining=deadline-Environment.TickCount64;
                    Require(remaining>0,"ROM timeout");
                    raw=decoder.Feed(link.ReadByte((int)remaining));
                }
                if(skipSync&&raw.Length>1&&raw[1]==8)Esp32S3RomProbe.Response(raw,8,0);
                else {var b=Esp32S3RomProbe.Response(raw,op,expected);responseValue=BinaryPrimitives.ReadUInt32LittleEndian(raw.AsSpan(4));check();return b;}
            }
            throw new IOException("ROM command response missing");
        }
        internal Esp32S3RomProbe.SecurityInfo Identify(){
            byte[] sync=[7,7,0x12,0x20,..Enumerable.Repeat((byte)0x55,32)];
            Command(8,sync,0,3000);
            var b=Command(0x14,[],20,3000,skipSync:true);
            var info=new Esp32S3RomProbe.SecurityInfo(BinaryPrimitives.ReadUInt32LittleEndian(b),b[4],b.AsSpan(5,7).ToArray(),
                BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(12)),BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(16)));
            Require(info.ChipId==9,"Unexpected ROM chip");return info;
        }
        // ESP32-S3 JEDEC RDID via the SPI1 controller, no flash write.
        internal int FlashCapacity(){
            Command(0x0d,Words(0,0),0,3000);
            const int spi=0x60002000,usr=spi+0x18,usr2=spi+0x20,miso=spi+0x28,w0=spi+0x58,trigger=1<<18;
            uint Read(int address){Command(10,Words(address),0,3000);return responseValue;}
            void Write(int address,uint value)=>Command(9,Words(address,unchecked((int)value),-1,0),0,3000);
            uint oldUsr=Read(usr),oldUsr2=Read(usr2),oldMiso=Read(miso),oldW0=Read(w0);
            Write(miso,23);Write(usr,0x90000000);Write(usr2,0x7000009f);Write(w0,0);Write(spi,trigger);
            bool done=false;
            for(int i=0;i<10;i++){if((Read(spi)&trigger)==0){done=true;break;}}
            Require(done,"SPI flash identification timeout");
            uint id=Read(w0);
            Write(usr,oldUsr);Write(usr2,oldUsr2);Write(miso,oldMiso);Write(w0,oldW0);
            uint manufacturer=id&255,kind=(id>>8)&255,capacity=(id>>16)&255;
            Require(manufacturer is >0 and <255&&kind is >0 and <255&&capacity is >=22 and <=24,
                "Unsupported JEDEC flash capacity");
            return 1<<(int)capacity;
        }
        internal void Attach(int capacity){
            Command(0x0d,Words(0,0),0,3000);Command(0x0b,Words(0,capacity,65536,4096,256,0xffff),0,3000);
        }
        internal string Md5(int address,int size){
            var hash=Encoding.ASCII.GetString(Command(0x13,Words(address,size,0,0),32,120000));
            Require(hash.Length==32&&hash.All(Uri.IsHexDigit),"Invalid ROM readback hash");return hash.ToLowerInvariant();
        }
        internal void Segment(Esp32FirstInstallPolicy.Segment s,Action<int> progress){
            int size=s.Data.Length,count=(size+Block-1)/Block;
            Command(2,Words(count*Block,count,Block,s.Address,0),0,120000);
            for(int seq=0;seq<count;seq++){
                int off=seq*Block,n=Math.Min(Block,size-off);
                var data=new byte[16+Block];Array.Fill(data,(byte)0xff);
                Words(Block,seq,0,0).CopyTo(data,0);s.Data.AsSpan(off,n).CopyTo(data.AsSpan(16));
                uint checksum=0xef;foreach(byte b in data.AsSpan(16))checksum^=b;
                Command(3,data,0,10000,checksum);progress(n);
            }
        }
        internal void Finish()=>Command(4,Words(1),0,3000);
    }
    private static string Md5(byte[] bytes)=>Convert.ToHexString(MD5.HashData(bytes)).ToLowerInvariant();
    private static string Blank(int size){
        using var hash=IncrementalHash.CreateHash(HashAlgorithmName.MD5);
        var bytes=new byte[4096];Array.Fill(bytes,(byte)0xff);
        while(size>0){int n=Math.Min(size,bytes.Length);hash.AppendData(bytes,0,n);size-=n;}
        return Convert.ToHexString(hash.GetHashAndReset()).ToLowerInvariant();
    }
    internal static string ExpectedFlashMd5(int size,IReadOnlyList<Esp32FirstInstallPolicy.Segment> segments){
        using var hash=IncrementalHash.CreateHash(HashAlgorithmName.MD5);
        var blank=new byte[4096];Array.Fill(blank,(byte)0xff);
        int at=0;
        void Gap(int until){
            Require(until>=at&&until<=size,"Invalid flash verification region");
            while(at<until){int n=Math.Min(until-at,blank.Length);hash.AppendData(blank,0,n);at+=n;}
        }
        foreach(var s in segments.OrderBy(s=>s.Address)){
            Gap(s.Address);
            Require(s.Data.Length>0&&s.Data.Length<=size-at,"Invalid flash verification segment");
            hash.AppendData(s.Data);at+=s.Data.Length;
        }
        Gap(size);
        return Convert.ToHexString(hash.GetHashAndReset()).ToLowerInvariant();
    }
    internal sealed record IntegrityImage(Esp32FirstInstallPolicy.Segment Segment,byte[] ExpectedSha256);
    // Keyless ROM install: source checksum, hardware readback, no automatic boot.
    internal static void InstallIntegrity(Esp32S3RomProbe.IUsbRomLink link,int measuredCapacity,
        IReadOnlyList<IntegrityImage> images,Func<bool> current,Func<bool> confirm,Action<int,int>? progress=null){
        using(link){
            Require(current()&&images.Count==4,"Owner admission or image set unavailable");
            var segments=images.Select(image=>{
                Require(image.Segment.Data.Length>0&&image.Segment.Data.Length<=Esp32FirstInstallPolicy.MaxFlash,"Invalid image size");
                var data=image.Segment.Data.ToArray();
                Require(CryptographicOperations.FixedTimeEquals(SHA256.HashData(data),image.ExpectedSha256),
                    "Downloaded firmware SHA-256 mismatch");
                return new Esp32FirstInstallPolicy.Segment(image.Segment.Address,data);
            }).ToArray();
            Esp32FirstInstallPolicy.ImageLayout(measuredCapacity,segments);
            void Check()=>Require(current(),"Owner or exclusive USB admission lost");
            var protocol=new Protocol(link,Check);var info=protocol.Identify();
            Require(info.Flags==0&&info.FlashCryptCount==0,"Unsupported ROM security profile");
            Require(protocol.FlashCapacity()==measuredCapacity,"Detected flash capacity does not match image profile");
            protocol.Attach(measuredCapacity);
            Require(protocol.Md5(0,measuredCapacity)==Blank(measuredCapacity),"Flash is not blank");
            Require(confirm(),"First install cancelled");Check();
            int total=segments.Sum(s=>s.Data.Length),done=0;
            foreach(int index in new[]{1,2,3,0}){
                Check();var segment=segments[index];
                protocol.Segment(segment,n=>{done+=n;progress?.Invoke(done,total);});
                Require(protocol.Md5(segment.Address,segment.Data.Length)==Md5(segment.Data),
                    "ROM flash readback mismatch; do not boot");
            }
            Require(protocol.Md5(0,measuredCapacity)==ExpectedFlashMd5(measuredCapacity,segments),
                "Unexpected bytes in flash; recovery required");
            protocol.Finish();Check();
        }
    }
    internal static ConnectorFirmwareUpdate.Identity Install(IQualifiedRomLink link,Esp32FirstInstallPolicy.Permit permit,
        byte[] signature,RSA publisher,Func<long> now,Func<bool> owner,Func<byte[],bool> consumeNonce,
        Func<bool> confirm,Action<int,int>? progress=null){
        using(link){
            var d=link.Inspection();
            var verified=Esp32FirstInstallPolicy.Verify(permit,signature,publisher,d,now(),owner);
            void Check(){long t=now();Require(t>=permit.Issued&&t<permit.Expires&&owner()&&link.Current(),"Owner or USB admission lost");}
            var protocol=new Protocol(link,Check);var info=protocol.Identify();
            Require(info.EcoVersion==(uint)d.Revision&&info.FlashCryptCount==0&&info.Flags==0,"Unsupported blank ROM security profile");
            protocol.Attach(d.FlashBytes);Require(protocol.Md5(0,d.FlashBytes)==Blank(d.FlashBytes),"Flash is not blank");
            Require(confirm(),"First install cancelled");
            var segments=verified.Consume(now(),owner,link.Inspection,consumeNonce);
            var digest=SHA256.HashData(segments[3].Data);int total=segments.Sum(s=>s.Data.Length),done=0;
            foreach(int index in new[]{1,2,3,0}){
                Check();var segment=segments[index];
                protocol.Segment(segment,n=>{done+=n;progress?.Invoke(done,total);});
                Require(protocol.Md5(segment.Address,segment.Data.Length)==Md5(segment.Data),"ROM readback mismatch");
            }
            Require(protocol.Md5(0,d.FlashBytes)==ExpectedFlashMd5(d.FlashBytes,segments),
                "Unexpected bytes outside signed firmware regions; recovery required");
            protocol.Finish();Check();var fresh=link.RebootAndVerify(60000);
            Require(fresh.Board.AsSpan().SequenceEqual(d.Board)&&fresh.Version==permit.Version&&
                CryptographicOperations.FixedTimeEquals(fresh.Digest,digest),"First-install post-reboot identity mismatch");
            return fresh;
        }
    }
}
