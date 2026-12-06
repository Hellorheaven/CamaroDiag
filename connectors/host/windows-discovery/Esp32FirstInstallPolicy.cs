using System.Buffers.Binary;
using System.Security.Cryptography;
namespace CamaroDiagConnectors.Windows;

internal static class Esp32FirstInstallPolicy
{
    internal const int ChipId=9,MaxFlash=16*1024*1024;
    internal sealed record Device(byte[] Board,byte[] Nonce,int Revision,int FlashBytes,bool BlankVerified,bool QualifiedUsb);
    internal sealed record Segment(int Address,byte[] Data);
    internal sealed record Permit(byte[] Board,byte[] Nonce,int Revision,int FlashBytes,int Version,long Issued,long Expires,IReadOnlyList<Segment> Segments);
    private static void Require(bool ok,string message){if(!ok)throw new IOException(message);}
    private static bool Nonzero(byte[] b)=>b.Any(x=>x!=0);
    internal static void ImageLayout(int flashBytes,IReadOnlyList<Segment> segments){
        Require(flashBytes is 4194304 or 8388608 or MaxFlash,"Invalid flash capacity");
        int[] offsets=[0,0x8000,0xe000,0x10000],limits=[0x8000,0x1000,0x2000,flashBytes-0x10000];
        Require(segments.Count==4,"Incomplete image set");
        for(int i=0;i<4;i++)Require(segments[i].Address==offsets[i]&&segments[i].Data.Length>0&&segments[i].Data.Length<=limits[i],"Unexpected image region");
        foreach(int i in new[]{0,3}){
            var b=segments[i].Data;
            Require(b.Length>=24&&b[0]==0xe9&&b[12]==ChipId&&b[13]==0,"Image header does not target ESP32-S3");
        }
        var table=segments[1].Data;
        Require(table.Length>=32&&table[0]==0xaa&&table[1]==0x50,"Invalid partition table");
        int appSize=0;
        var regions=new List<(long Start,long End)>();
        Require(table.Length%32==0,"Truncated partition entry");
        for(int i=0;i+32<=table.Length;i+=32){
            int magic=BinaryPrimitives.ReadUInt16LittleEndian(table.AsSpan(i));
            if(magic==0xffff){
                Require(table.AsSpan(i).ToArray().All(x=>x==0xff),"Invalid partition padding");
                break;
            }
            if(magic==0xebeb){
                Require(table.AsSpan(i+2,14).ToArray().All(x=>x==0xff)&&
                    CryptographicOperations.FixedTimeEquals(MD5.HashData(table.AsSpan(0,i)),table.AsSpan(i+16,16))&&
                    table.AsSpan(i+32).ToArray().All(x=>x==0xff),"Invalid partition table checksum or padding");
                break;
            }
            Require(magic==0x50aa,"Unknown partition entry");
            int address=BinaryPrimitives.ReadInt32LittleEndian(table.AsSpan(i+4));
            int size=BinaryPrimitives.ReadInt32LittleEndian(table.AsSpan(i+8));
            long end=(long)address+size;
            int type=table[i+2],subtype=table[i+3];
            Require(address>=0x9000&&size>0&&end<=flashBytes&&address%4096==0&&size%4096==0&&
                (type!=0||address%65536==0),"Partition outside flash or unaligned");
            Require(!regions.Any(x=>address<x.End&&x.Start<end),"Overlapping partition regions");
            regions.Add((address,end));
            if(address<0x10000&&end>0xe000)
                Require(type==1&&subtype==0&&address==0xe000&&end==0x10000,"Bootstrap OTA data would overlap another partition");
            if(type==0&&(subtype==0||subtype==0x10)&&address==0x10000){
                Require(appSize==0,"Duplicate initial app partition");appSize=size;
            }
        }
        Require(appSize>0&&((segments[3].Data.Length+4095L)/4096)*4096<=appSize,"Application exceeds partition");
    }
    private static void Layout(Permit p){
        Require(p.Board.Length==16&&Nonzero(p.Board)&&p.Nonce.Length==32&&Nonzero(p.Nonce)&&
            p.Revision>=0&&p.FlashBytes is 4194304 or 8388608 or MaxFlash&&p.Version>0&&
            p.Issued>0&&p.Expires>p.Issued&&p.Expires-p.Issued<=300,"Invalid first-install permit");
        ImageLayout(p.FlashBytes,p.Segments);
    }
    internal static byte[] SigningBytes(Permit p){
        Layout(p);
        var b=new byte[252];
        "CDFI1MAN"u8.CopyTo(b);p.Board.CopyTo(b,8);p.Nonce.CopyTo(b,24);
        BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(56),ChipId);
        BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(60),p.Revision);
        BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(64),p.FlashBytes);
        BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(68),p.Version);
        BinaryPrimitives.WriteInt64LittleEndian(b.AsSpan(72),p.Issued);
        BinaryPrimitives.WriteInt64LittleEndian(b.AsSpan(80),p.Expires);
        BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(88),4);
        for(int i=0;i<4;i++){
            var s=p.Segments[i];int off=92+40*i;
            BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(off),s.Address);
            BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(off+4),s.Data.Length);
            SHA256.HashData(s.Data).CopyTo(b,off+8);
        }
        return b;
    }
    private static bool Matches(Permit p,Device d)=>d.QualifiedUsb&&d.BlankVerified&&
        p.Board.AsSpan().SequenceEqual(d.Board)&&p.Nonce.AsSpan().SequenceEqual(d.Nonce)&&
        p.Revision==d.Revision&&p.FlashBytes==d.FlashBytes;
    internal sealed class Verified(Permit permit){
        private int used;
        internal IReadOnlyList<Segment> Consume(long now,Func<bool> currentOwner,Func<Device> currentDevice,Func<byte[],bool> consumeNonce){
            Require(Interlocked.Exchange(ref used,1)==0,"Permit already used");
            Require(currentOwner()&&now>=permit.Issued&&now<permit.Expires&&Matches(permit,currentDevice()),"First-install admission no longer valid");
            Require(consumeNonce(permit.Nonce.ToArray()),"Nonce already consumed or unavailable");
            return permit.Segments.Select(s=>new Segment(s.Address,s.Data.ToArray())).ToArray();
        }
    }
    internal static Verified Verify(Permit p,byte[] signature,RSA key,Device d,long now,Func<bool> owner){
        Require(owner()&&Matches(p,d)&&now>=p.Issued&&now<p.Expires&&key.KeySize is >=2048 and <=4096&&
            signature.Length==(key.KeySize+7)/8,"First-install admission denied");
        Layout(p);
        var copy=p with{Board=p.Board.ToArray(),Nonce=p.Nonce.ToArray(),Segments=p.Segments.Select(s=>new Segment(s.Address,s.Data.ToArray())).ToArray()};
        Require(key.VerifyData(SigningBytes(copy),signature.ToArray(),HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1),"Invalid publisher signature");
        return new Verified(copy);
    }
}
