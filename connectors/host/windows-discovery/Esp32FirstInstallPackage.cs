using System.Buffers.Binary;
using System.Security.Cryptography;

namespace CamaroDiagConnectors.Windows;
internal static class Esp32FirstInstallPackage
{
    private static void Require(bool ok,string why){if(!ok)throw new IOException(why);}
    private static byte[] Exact(Stream stream,int size){
        Require(size>=0&&size<=Esp32FirstInstallPolicy.MaxFlash,"Package component bounds");
        var b=new byte[size];stream.ReadExactly(b);return b;
    }
    internal sealed class Package(Esp32FirstInstallPolicy.Permit permit,byte[] signature){
        internal object Details()=>new{kind="first_install",board=Convert.ToHexString(permit.Board).ToLowerInvariant(),
            version=permit.Version,revision=permit.Revision,flash_bytes=permit.FlashBytes,issued=permit.Issued,
            expires=permit.Expires,component_bytes=permit.Segments.Select(s=>s.Data.Length).ToArray(),
            signature_verified=false,usb_authenticated=false,write_authorized=false};
        internal Esp32FirstInstallPolicy.Verified Verify(RSA key,Esp32FirstInstallPolicy.Device device,long now,Func<bool> owner)=>
            Esp32FirstInstallPolicy.Verify(permit,signature,key,device,now,owner);
        internal Esp32FirstInstallPolicy.Verified VerifyPinned(RSA key,byte[] publisherPin,
            Esp32FirstInstallPolicy.Device device,long now,Func<bool> owner){
            Require(publisherPin.Length==32&&CryptographicOperations.FixedTimeEquals(publisherPin,
                SHA256.HashData(key.ExportSubjectPublicKeyInfo())),"Untrusted first-install publisher");
            return Verify(key,device,now,owner);
        }
        // The trust pin is provisioned independently of the signed package.
        internal ConnectorFirmwareUpdate.Identity Install(Esp32FirstInstallRom.IQualifiedRomLink link,RSA key,
            byte[] publisherPin,Func<long> now,Func<bool> owner,Func<byte[],bool> consumeNonce,Func<bool> confirm,Action<int,int>? progress=null){
            try{
                Require(owner()&&link.Current(),"Owner or qualified USB admission lost");
                _=VerifyPinned(key,publisherPin,link.Inspection(),now(),owner);
                Require(owner()&&link.Current(),"Owner or qualified USB admission lost");
            }catch{link.Dispose();throw;}
            return Esp32FirstInstallRom.Install(link,permit,signature,key,now,owner,consumeNonce,confirm,progress);
        }
    }
    internal static Package Read(Stream stream){
        var canonical=Exact(stream,252);
        int Read32(int i)=>BinaryPrimitives.ReadInt32LittleEndian(canonical.AsSpan(i));
        long Read64(int i)=>BinaryPrimitives.ReadInt64LittleEndian(canonical.AsSpan(i));
        Require(canonical.AsSpan(0,8).SequenceEqual("CDFI1MAN"u8)&&Read32(56)==9&&Read32(88)==4,"Unsupported first-install package");
        int cap=Read32(64);
        Require(cap is 4194304 or 8388608 or 16777216,"Unsupported flash capacity");
        int[] offsets=[0,0x8000,0xe000,0x10000],limits=[0x8000,0x1000,0x2000,cap-0x10000],sizes=new int[4];
        for(int i=0;i<4;i++){
            sizes[i]=Read32(96+40*i);
            Require(Read32(92+40*i)==offsets[i]&&sizes[i]>0&&sizes[i]<=limits[i],"Invalid package component region");
        }
        int n=BinaryPrimitives.ReadUInt16LittleEndian(Exact(stream,2));
        Require(n is >=256 and <=512,"Invalid signature size");
        var sig=Exact(stream,n);
        var segments=new List<Esp32FirstInstallPolicy.Segment>();
        for(int i=0;i<4;i++){
            var data=Exact(stream,sizes[i]);
            Require(CryptographicOperations.FixedTimeEquals(SHA256.HashData(data),canonical.AsSpan(100+40*i,32)),"Package component digest mismatch");
            segments.Add(new(offsets[i],data));
        }
        Require(stream.ReadByte()==-1,"Trailing package bytes");
        var p=new Esp32FirstInstallPolicy.Permit(canonical.AsSpan(8,16).ToArray(),canonical.AsSpan(24,32).ToArray(),
            Read32(60),cap,Read32(68),Read64(72),Read64(80),segments);
        Require(CryptographicOperations.FixedTimeEquals(Esp32FirstInstallPolicy.SigningBytes(p),canonical),"Noncanonical package");
        return new Package(p,sig);
    }
}
