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
        AuthHostTest();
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
        var publisherPin=SHA256.HashData(key.ExportSubjectPublicKeyInfo());
        Check(Parse(package).VerifyPinned(key,publisherPin,d,150,()=>true).Consume(150,()=>true,()=>d,_=>true).Count==4);
        Reject(()=>Parse(package).VerifyPinned(key,new byte[32],d,150,()=>true));
        var badPinLink=new PreflightLink(d,true);
        Reject(()=>Parse(package).Install(badPinLink,key,new byte[32],()=>150,()=>true,_=>throw new Exception("No nonce consumption"),()=>throw new Exception("No confirmation")));
        Check(badPinLink.Closed);
        var disconnected=new PreflightLink(d,false);
        Reject(()=>Parse(package).Install(disconnected,key,publisherPin,()=>150,()=>true,_=>false,()=>false));
        Check(disconnected.Closed);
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
    // Independent simulated peer; never a production credential or hardware claim.
    private sealed class AuthPeer(byte[] key,byte[] board):Esp32S3RomProbe.IUsbRomLink{
        private readonly Queue<byte> rx=new();
        private byte[] transcript=[],session=[];
        private int stage,sequence;
        internal bool Closed,BadMac,Replay,BadChallenge;
        private static byte[] Prefix(byte kind)=>[0x43,0x44,0x41,kind];
        private static byte[] Tag(byte[] key,byte domain,byte[] t)=>
            HMACSHA256.HashData(key,(byte[])[.."CDA1MAC"u8.ToArray(),domain,..t]);
        private void Enqueue(byte[] b){foreach(byte value in b)rx.Enqueue(value);}
        private static uint Crc(ReadOnlySpan<byte> b){
            uint crc=0xffffffff;
            foreach(byte value in b){crc^=value;for(int i=0;i<8;i++)crc=(crc>>1)^((crc&1)!=0?0xedb88320u:0u);}
            return crc^0xffffffff;
        }
        public void Write(byte[] b,int timeoutMs){
            Check(!Closed&&timeoutMs>0);
            if(stage==0){
                Check(b.Length==36&&b.AsSpan(0,4).SequenceEqual(Prefix(1)));
                var identity=new byte[57];board.CopyTo(identity,0);
                BinaryPrimitives.WriteInt32LittleEndian(identity.AsSpan(16),1);
                Array.Fill(identity,(byte)0x33,20,32);
                BinaryPrimitives.WriteInt32LittleEndian(identity.AsSpan(52),4096);identity[56]=1;
                var nonce=Enumerable.Repeat((byte)0x7a,32).ToArray();
                transcript=[..b.AsSpan(4).ToArray(),..identity,..nonce];
                var proof=Tag(key,(byte)'D',transcript);if(BadChallenge)proof[0]^=1;
                Enqueue([..Prefix(2),..identity,..nonce,..proof]);stage++;return;
            }
            if(stage==1){
                Check(b.AsSpan().SequenceEqual((byte[])[..Prefix(3),..Tag(key,(byte)'H',transcript)]));
                session=Tag(key,(byte)'K',transcript);
                Enqueue([..Prefix(4),..Tag(session,(byte)'R',transcript)]);stage++;return;
            }
            int length=BinaryPrimitives.ReadUInt16LittleEndian(b.AsSpan(10));
            Check(b.Length==12+length+32&&b[4]==1&&BinaryPrimitives.ReadInt32LittleEndian(b.AsSpan(6))==sequence+1);
            Check(CryptographicOperations.FixedTimeEquals(HMACSHA256.HashData(session,b.AsSpan(0,12+length)),b.AsSpan(12+length)));
            byte op=b[16];int id=BinaryPrimitives.ReadInt32LittleEndian(b.AsSpan(18));
            var ack=ConnectorFirmwareUpdate.Frame(op,id,new byte[12]);
            ack[4]=(byte)(op|128);BinaryPrimitives.WriteUInt32LittleEndian(ack.AsSpan(ack.Length-4),Crc(ack.AsSpan(0,ack.Length-4)));
            var header=new byte[12];Prefix(5).CopyTo(header,0);header[4]=2;sequence++;
            BinaryPrimitives.WriteInt32LittleEndian(header.AsSpan(6),Replay?1:sequence);
            BinaryPrimitives.WriteUInt16LittleEndian(header.AsSpan(10),(ushort)ack.Length);
            byte[] response=[..header,..ack];var tag=HMACSHA256.HashData(session,response);
            if(BadMac)tag[0]^=1;
            Enqueue([..response,..tag]);
        }
        public int ReadByte(int timeoutMs)=>rx.Count==0?-1:rx.Dequeue();
        public void Dispose(){Closed=true;}
    }
    private static void AuthHostTest(){
        var key=Enumerable.Repeat((byte)0x42,32).ToArray();var board=Enumerable.Repeat((byte)0x19,16).ToArray();
        bool current=true;
        var noBudget=new AuthPeer(key,board);
        Reject(()=>Esp32FirmwareUsbAuth.Authenticate(noBudget,key,board,()=>true,0));Check(noBudget.Closed);
        var tooLong=new AuthPeer(key,board);
        Reject(()=>Esp32FirmwareUsbAuth.Authenticate(tooLong,key,board,()=>true,120001));Check(tooLong.Closed);
        var peer=new AuthPeer(key,board);
        using var channel=Esp32FirmwareUsbAuth.Authenticate(peer,key,board,()=>current);
        Check(channel.ReadAdmission().Identity.Board.AsSpan().SequenceEqual(board));
        Array.Clear(channel.ReadAdmission().Identity.Board);
        Check(channel.ReadAdmission().Identity.Board.AsSpan().SequenceEqual(board));
        var request=ConnectorFirmwareUpdate.Frame(3,1,[]);
        Check(ConnectorFirmwareUpdate.ParseAck(channel.Exchange(request,1000),3,1).Result==0);
        peer.Replay=true;Reject(()=>channel.Exchange(ConnectorFirmwareUpdate.Frame(3,2,[]),1000));Check(peer.Closed);
        var wrong=new AuthPeer(key,board);
        Reject(()=>Esp32FirmwareUsbAuth.Authenticate(wrong,key,new byte[16],()=>true));Check(wrong.Closed);
        var corrupt=new AuthPeer(key,board){BadChallenge=true};
        Reject(()=>Esp32FirmwareUsbAuth.Authenticate(corrupt,key,board,()=>true));Check(corrupt.Closed);
        var bad=new AuthPeer(key,board);
        using var tamper=Esp32FirmwareUsbAuth.Authenticate(bad,key,board,()=>true);
        bad.BadMac=true;Reject(()=>tamper.Exchange(request,1000));Check(bad.Closed);
        var revoked=new AuthPeer(key,board);
        using var stale=Esp32FirmwareUsbAuth.Authenticate(revoked,key,board,()=>current);
        current=false;Reject(()=>stale.Exchange(request,1000));Check(revoked.Closed);
    }

    private sealed class PreflightLink(Esp32FirstInstallPolicy.Device device,bool retained):Esp32FirstInstallRom.IQualifiedRomLink{
        internal bool Closed;
        public bool Current()=>retained;
        public Esp32FirstInstallPolicy.Device Inspection()=>device;
        public void Write(byte[] bytes,int timeoutMs)=>throw new Exception("No ROM write allowed");
        public int ReadByte(int timeoutMs)=>throw new Exception("No ROM read allowed");
        public ConnectorFirmwareUpdate.Identity RebootAndVerify(int timeoutMs)=>throw new Exception("No reboot allowed");
        public void Dispose()=>Closed=true;
    }

}
