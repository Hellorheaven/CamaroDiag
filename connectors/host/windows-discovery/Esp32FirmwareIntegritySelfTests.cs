using System.Buffers.Binary;
using System.Security.Cryptography;
using System.Text;

namespace CamaroDiagConnectors.Windows;
internal static class Esp32FirmwareIntegritySelfTests
{
    private static void Check(bool ok){if(!ok)throw new Exception("Integrity fixture failed");}
    private static void Reject(Action action){try{action();}catch(IOException){return;}throw new Exception("Expected rejection");}
    private static int I32(byte[] data,int offset)=>BinaryPrimitives.ReadInt32LittleEndian(data.AsSpan(offset));
    private static uint U32(byte[] data,int offset)=>BinaryPrimitives.ReadUInt32LittleEndian(data.AsSpan(offset));
    private static void Put32(byte[] data,int offset,int value)=>BinaryPrimitives.WriteInt32LittleEndian(data.AsSpan(offset),value);
    private static string Hex(byte[] data)=>Convert.ToHexString(data).ToLowerInvariant();
    private static byte[] Image(int size){
        var b=Enumerable.Repeat((byte)0x42,size).ToArray();b[0]=0xe9;b[3]=0x20;b[12]=9;b[13]=0;return b;
    }
    private static uint Crc(ReadOnlySpan<byte> bytes){
        uint v=0xffffffff;foreach(byte b in bytes){
            v^=b;for(int bit=0;bit<8;bit++)v=(v>>1)^((v&1)!=0?0xedb88320u:0u);
        }
        return v^0xffffffff;
    }
    private sealed class RomPeer(bool wrongCapacity=false,bool corrupt=false):Esp32S3RomProbe.IUsbRomLink{
        private readonly byte[] memory=Enumerable.Repeat((byte)0xff,4194304).ToArray();
        private readonly Dictionary<int,int> registers=new();
        private readonly Queue<byte> rx=new();
        private int address,block,sequence;
        internal int Writes;
        internal bool Closed,Finished;
        private static byte[] Unslip(byte[] frame){
            Check(frame[0]==0xc0&&frame[^1]==0xc0);
            var raw=new List<byte>();
            for(int i=1;i<frame.Length-1;i++){
                byte b=frame[i];
                if(b==0xdb)b=frame[++i] switch{0xdc=>0xc0,0xdd=>0xdb,_=>throw new Exception("Bad SLIP")};
                raw.Add(b);
            }
            return raw.ToArray();
        }
        public void Write(byte[] bytes,int timeoutMs){
            Check(!Closed&&timeoutMs>0);
            byte[] raw=Unslip(bytes);byte op=raw[1];
            Check(raw[0]==0&&BinaryPrimitives.ReadUInt16LittleEndian(raw.AsSpan(2))==raw.Length-8);
            byte[] body=raw[8..],payload=[];int value=0;
            switch(op){
                case 8:Check(raw.Length==44);break;
                case 0x14:payload=new byte[20];Put32(payload,12,9);Put32(payload,16,3);break;
                case 0x0d:Check(body.Length==8);break;
                case 0x0b:Check(I32(body,4)==memory.Length);break;
                case 9:{
                    int reg=I32(body,0),v=I32(body,4);
                    Check(I32(body,8)==-1&&I32(body,12)==0&&reg is 0x60002000 or 0x60002018 or 0x60002020 or 0x60002028 or 0x60002058);
                    registers[reg]=v;
                    if(reg==0x60002000){
                        Check(v==(1<<18));registers[reg]=0;
                        registers[0x60002058]=wrongCapacity?0x1740ef:0x1640ef;
                    }
                    break;}
                case 10:value=registers.GetValueOrDefault(I32(body,0));break;
                case 0x13:{
                    int start=I32(body,0),count=I32(body,4);
                    string hash=Hex(MD5.HashData(memory.AsSpan(start,count)));
                    if(corrupt&&Writes>0)hash=(hash[0]=='0'?"1":"0")+hash[1..];
                    payload=Encoding.ASCII.GetBytes(hash);break;}
                case 2:{
                    int length=I32(body,0),blocks=I32(body,4);
                    block=I32(body,8);address=I32(body,12);sequence=0;
                    Check(length==blocks*block&&block==1024&&I32(body,16)==0);
                    Array.Fill(memory,(byte)0xff,address,length);Writes++;break;}
                case 3:{
                    Check(I32(body,0)==block&&I32(body,4)==sequence++&&I32(body,8)==0&&I32(body,12)==0);
                    int checksum=0xef;foreach(byte b in body.AsSpan(16))checksum^=b;
                    Check(I32(raw,4)==checksum&&body.Length==16+block);
                    body.AsSpan(16).CopyTo(memory.AsSpan(address+(sequence-1)*block));Writes++;break;}
                case 4:Check(I32(body,0)==1);Finished=true;break;
                default:throw new Exception("Unexpected ROM opcode");
            }
            var response=new byte[12+payload.Length];response[0]=1;response[1]=op;
            BinaryPrimitives.WriteUInt16LittleEndian(response.AsSpan(2),(ushort)(payload.Length+4));
            Put32(response,4,value);payload.CopyTo(response,8);
            foreach(byte b in Esp32S3RomProbe.Slip(response))rx.Enqueue(b);
        }
        public int ReadByte(int timeoutMs)=>rx.Count==0?-1:rx.Dequeue();
        public void Dispose()=>Closed=true;
    }
    private sealed class OtaPeer(bool corrupt=false,bool badAck=false):Esp32S3RomProbe.IUsbRomLink{
        private readonly Queue<byte> rx=new();
        private readonly List<byte> flash=new();
        private byte[] expected=[];
        private int size,sequence,phase,id;
        internal int Writes;
        internal bool Activated,Closed;
        public void Write(byte[] bytes,int timeoutMs){
            Check(!Closed&&timeoutMs>0&&bytes.AsSpan(0,3).SequenceEqual("CDI"u8)&&bytes[3]==1);
            byte op=bytes[4];Check(I32(bytes,6)==++id&&BinaryPrimitives.ReadUInt16LittleEndian(bytes.AsSpan(10))==bytes.Length-16);
            Check(Crc(bytes.AsSpan(0,bytes.Length-4))==U32(bytes,bytes.Length-4));
            byte[] body=bytes[12..^4];byte result=0;Writes++;
            switch(op){
                case 1:size=I32(body,0);expected=body[4..];phase=1;break;
                case 2:Check(I32(body,0)==sequence++&&I32(body,4)==flash.Count);flash.AddRange(body[8..]);break;
                case 3:{
                    var data=flash.ToArray();if(corrupt)data[0]^=1;
                    if(data.Length==size&&SHA256.HashData(data).AsSpan().SequenceEqual(expected))phase=2;
                    else{phase=5;result=12;}break;}
                case 4:Check(phase==2);phase=3;Activated=true;break;
                default:throw new Exception("Unexpected CDI operation");
            }
            byte[] ack=new byte[28];"CDI"u8.CopyTo(ack);ack[3]=1;ack[4]=(byte)(op|128);
            Put32(ack,6,id);BinaryPrimitives.WriteUInt16LittleEndian(ack.AsSpan(10),12);
            ack[12]=result;ack[13]=(byte)phase;Put32(ack,16,sequence);Put32(ack,20,flash.Count);
            BinaryPrimitives.WriteUInt32LittleEndian(ack.AsSpan(24),Crc(ack.AsSpan(0,24)));
            if(badAck)ack[27]^=1;
            foreach(byte b in ack)rx.Enqueue(b);
        }
        public int ReadByte(int timeoutMs)=>rx.Count==0?-1:rx.Dequeue();
        public void Dispose()=>Closed=true;
    }
    internal static void Run(){
        var directory=Directory.CreateTempSubdirectory("cd-integrity-");
        try{
            byte[] table=new byte[32];table[0]=0xaa;table[1]=0x50;table[3]=0x10;
            Put32(table,4,0x10000);Put32(table,8,0x140000);
            foreach(var (name,data) in new (string,byte[])[]{
                ("bootloader.bin",Image(128)),("partitions.bin",table),("boot_app0.bin",new byte[32]),("firmware.bin",Image(1025))}){
                File.WriteAllBytes(Path.Combine(directory.FullName,name),data);
                File.WriteAllText(Path.Combine(directory.FullName,name+".sha256"),Hex(SHA256.HashData(data))+"  "+name+"\n");
            }
            var bundle=Esp32FirstInstallFiles.Load(directory.FullName);Check(bundle.Capacity==4194304&&bundle.Images.Count==4);
            void Install(RomPeer peer,bool owner=true,bool confirm=true)=>Esp32FirstInstallRom.InstallIntegrity(
                peer,bundle.Capacity,bundle.Images,()=>owner,()=>confirm);
            var good=new RomPeer();Install(good);Check(good.Closed&&good.Finished&&good.Writes>0);
            var wrong=new RomPeer(wrongCapacity:true);Reject(()=>Install(wrong));Check(wrong.Closed&&wrong.Writes==0);
            var denied=new RomPeer();Reject(()=>Install(denied,false));Check(denied.Closed&&denied.Writes==0);
            var stopped=new RomPeer();Reject(()=>Install(stopped,true,false));Check(stopped.Closed&&stopped.Writes==0);
            var corrupt=new RomPeer(corrupt:true);Reject(()=>Install(corrupt));Check(corrupt.Closed&&!corrupt.Finished);
            var image=Image(1025);var hash=SHA256.HashData(image);
            var ota=new OtaPeer();Esp32FirmwareIntegrity.Update(ota,image,hash,()=>true);Check(ota.Closed&&ota.Activated);
            var bad=new OtaPeer(corrupt:true);Reject(()=>Esp32FirmwareIntegrity.Update(bad,image,hash,()=>true));Check(bad.Closed&&!bad.Activated);
            var invalid=new OtaPeer();Reject(()=>Esp32FirmwareIntegrity.Update(invalid,image,new byte[32],()=>true));Check(invalid.Closed&&invalid.Writes==0);
            var ack=new OtaPeer(badAck:true);Reject(()=>Esp32FirmwareIntegrity.Update(ack,image,hash,()=>true));Check(ack.Closed&&!ack.Activated);
            Console.WriteLine("C# keyless ROM and OTA readback fixtures passed");
        }finally{directory.Delete(true);}
    }
}
