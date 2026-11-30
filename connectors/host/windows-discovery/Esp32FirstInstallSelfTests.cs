using System.Buffers.Binary;
using System.Security.Cryptography;
namespace CamaroDiagConnectors.Windows;
internal static class Esp32FirstInstallSelfTests
{
    static void Check(bool value){if(!value)throw new Exception("First-install fixture failed");}
    static void Reject(Action action){try{action();}catch(IOException){return;}throw new Exception("Expected rejection");}
    static byte[] Image(){var b=new byte[32];b[0]=0xe9;b[12]=9;return b;}
    private static void LedgerTest(){
        var dir=Directory.CreateTempSubdirectory("cd-nonce-");
        try{
            var ledger=new Esp32FirstInstallNonceLedger(dir.FullName);
            byte[] n=[7,..new byte[31]];
            Check(!ledger.Consume(new byte[32]));
            Check(ledger.Consume(n));
            Check(!ledger.Consume(n));
            Check(!new Esp32FirstInstallNonceLedger(dir.FullName).Consume(n));
            n[0]=8;
            File.WriteAllBytes(Path.Combine(dir.FullName,Convert.ToHexString(n).ToLowerInvariant()+".used"),[]);
            Check(!ledger.Consume(n));
            n[0]=9;Check(ledger.Consume(n));
        }finally{dir.Delete(true);}
    }
    internal static void Run(){
        LedgerTest();
        var raw=new byte[32];raw[0]=1;raw[1]=0x14;raw[2]=24;raw[20]=9;raw[24]=3;
        var decoder=new Esp32S3RomProbe.Decoder();
        byte[]? decoded=null;
        foreach(byte b in Esp32S3RomProbe.Slip(raw))decoded=decoder.Feed(b)??decoded;
        Check(decoded!=null&&Esp32S3RomProbe.ParseSecurityInfo(decoded).EcoVersion==3);
        byte[] escaped=[0xc0,0xdb,1];decoder=new Esp32S3RomProbe.Decoder();decoded=null;
        foreach(byte b in Esp32S3RomProbe.Slip(escaped))decoded=decoder.Feed(b)??decoded;
        Check(decoded!=null&&decoded.AsSpan().SequenceEqual(escaped));
        Reject(()=>Esp32S3RomProbe.Request(2));
        raw[20]=5;Reject(()=>Esp32S3RomProbe.ParseSecurityInfo(raw));raw[20]=9;
        raw[28]=1;Reject(()=>Esp32S3RomProbe.ParseSecurityInfo(raw));
        byte[] board=[8,..new byte[15]],nonce=[2,..new byte[31]];
        var table=new byte[32];table[0]=0xaa;table[1]=0x50;table[3]=0x10;
        BinaryPrimitives.WriteInt32LittleEndian(table.AsSpan(4),0x10000);
        BinaryPrimitives.WriteInt32LittleEndian(table.AsSpan(8),0x140000);
        var p=new Esp32FirstInstallPolicy.Permit(board,nonce,3,8388608,1,100,300,
            [new(0,Image()),new(0x8000,table),new(0xe000,new byte[32]),new(0x10000,Image())]);
        byte[] Entry(byte type,byte subtype,int address,int size){
            var b=new byte[32];b[0]=0xaa;b[1]=0x50;b[2]=type;b[3]=subtype;
            BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(4),address);
            BinaryPrimitives.WriteInt32LittleEndian(b.AsSpan(8),size);
            return b;
        }
        Esp32FirstInstallPolicy.Permit WithTable(byte[] b)=>p with{
            Segments=p.Segments.Select((s,i)=>i==1?s with{Data=b}:s).ToArray()};
        byte[] valid=[..Entry(1,2,0x9000,0x5000),..Entry(1,0,0xe000,0x2000),..table];
        byte[] checksum=[0xeb,0xeb,..Enumerable.Repeat((byte)0xff,14),..MD5.HashData(valid)];
        Check(Esp32FirstInstallPolicy.SigningBytes(WithTable([..valid,..checksum,..Enumerable.Repeat((byte)0xff,32)])).Length==252);
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..table,..Entry(1,2,0x20000,0x1000)])));
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..table,..Entry(1,2,0xe000,0x2000)])));
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..table,..Entry(1,2,0x9001,0x1000)])));
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..table,..Entry(0,0x11,0x151000,0x1000)])));
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..table,..new byte[32]])));
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..table,1])));
        var invalidChecksum=checksum.ToArray();invalidChecksum[31]^=1;
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..valid,..invalidChecksum])));
        Reject(()=>Esp32FirstInstallPolicy.SigningBytes(WithTable([..valid,..checksum,..new byte[32]])));
        var expectedBytes=Enumerable.Repeat((byte)0xff,p.FlashBytes).ToArray();
        foreach(var segment in p.Segments)segment.Data.CopyTo(expectedBytes,segment.Address);
        string Digest(byte[] bytes)=>Convert.ToHexString(MD5.HashData(bytes)).ToLowerInvariant();
        string expectedDigest=Esp32FirstInstallRom.ExpectedFlashMd5(p.FlashBytes,p.Segments);
        Check(expectedDigest==Digest(expectedBytes));
        Check(expectedDigest==Esp32FirstInstallRom.ExpectedFlashMd5(p.FlashBytes,p.Segments.Reverse().ToArray()));
        expectedBytes[0x9000]=42;
        Check(expectedDigest!=Digest(expectedBytes));
        Reject(()=>Esp32FirstInstallRom.ExpectedFlashMd5(16,[new(15,new byte[2])]));
        var d=new Esp32FirstInstallPolicy.Device(board,nonce,3,8388608,true,true);
        using var key=RSA.Create(2048);
        var canonical=Esp32FirstInstallPolicy.SigningBytes(p);
        Check(canonical.Length==252&&canonical[56]==9&&canonical[88]==4);
        var sig=key.SignData(canonical,HashAlgorithmName.SHA256,RSASignaturePadding.Pkcs1);
        Esp32FirstInstallPolicy.Verified Verify(Esp32FirstInstallPolicy.Permit? permit=null,Esp32FirstInstallPolicy.Device? device=null,long now=150,bool owner=true)
            =>Esp32FirstInstallPolicy.Verify(permit??p,sig,key,device??d,now,()=>owner);
        byte[] package=[..canonical,(byte)sig.Length,(byte)(sig.Length>>8),..sig,..p.Segments.SelectMany(s=>s.Data)];
        Esp32FirstInstallPackage.Package Parse(byte[] bytes){
            using var stream=new MemoryStream(bytes,false);return Esp32FirstInstallPackage.Read(stream);
        }
        Check(Parse(package).Verify(key,d,150,()=>true).Consume(150,()=>true,()=>d,_=>true)[3].Data.AsSpan().SequenceEqual(p.Segments[3].Data));
        foreach(int size in new[]{0,251,package.Length-1})Reject(()=>Parse(package[..size]));
        Reject(()=>Parse([..package,1]));
        var damaged=package.ToArray();damaged[^1]^=1;Reject(()=>Parse(damaged));
        damaged=package.ToArray();damaged[99]=127;Reject(()=>Parse(damaged));
        damaged=package.ToArray();damaged[254]^=1;Reject(()=>Parse(damaged).Verify(key,d,150,()=>true));
        Reject(()=>Parse(package).Verify(key,d,150,()=>false));
        Reject(()=>Verify(owner:false));Reject(()=>Verify(now:300));
        Reject(()=>Verify(device:d with{BlankVerified=false}));Reject(()=>Verify(device:d with{QualifiedUsb=false}));
        Reject(()=>Verify(device:d with{Revision=4}));Reject(()=>Verify(p with{Version=2}));
        Reject(()=>Verify(p with{Segments=p.Segments.Take(3).ToArray()}));
        Reject(()=>Verify().Consume(150,()=>false,()=>d,_=>true));
        Reject(()=>Verify().Consume(150,()=>true,()=>d,_=>false));
        var verified=Verify();
        p.Segments[3].Data[1]=42;
        Check(verified.Consume(150,()=>true,()=>d,_=>true)[3].Data[1]==0);
        Reject(()=>verified.Consume(150,()=>true,()=>d,_=>true));Reject(()=>Verify());
        Console.WriteLine("C# ROM probe and first-install authorization fixtures passed");
    }
}
