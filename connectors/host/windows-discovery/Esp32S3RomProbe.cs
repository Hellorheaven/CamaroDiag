using System.Buffers.Binary;
namespace CamaroDiagConnectors.Windows;

/// <summary>Read-only ESP32-S3 ROM identification, not a flash authorization.</summary>
internal static class Esp32S3RomProbe
{
    internal const int MaxPacket=128;
    internal sealed record SecurityInfo(uint Flags,byte FlashCryptCount,byte[] KeyPurposes,uint ChipId,uint EcoVersion);
    internal interface IUsbRomLink:IDisposable{
        void Write(byte[] bytes,int timeoutMs);
        int ReadByte(int timeoutMs);
    }
    internal static byte[] Slip(ReadOnlySpan<byte> raw){
        if(raw.Length is <1 or >MaxPacket)throw new IOException("ROM packet size invalid");
        var b=new List<byte>(raw.Length+2){0xc0};
        foreach(byte v in raw){
            if(v==0xc0){b.Add(0xdb);b.Add(0xdc);}
            else if(v==0xdb){b.Add(0xdb);b.Add(0xdd);}
            else b.Add(v);
        }
        b.Add(0xc0);return b.ToArray();
    }
    internal static byte[] Request(byte command){
        byte[] payload=command switch{
            8=>[7,7,0x12,0x20,..Enumerable.Repeat((byte)0x55,32)],
            0x14=>[],
            _=>throw new IOException("ROM probe command not allowed")
        };
        var raw=new byte[8+payload.Length];raw[1]=command;
        BinaryPrimitives.WriteUInt16LittleEndian(raw.AsSpan(2),(ushort)payload.Length);
        payload.CopyTo(raw,8);return Slip(raw);
    }
    internal sealed class Decoder{
        private bool started,escaped;
        private int scanned;
        private readonly List<byte> packet=[];
        internal byte[]? Feed(int value){
            if(value<0||value>255||++scanned>2*MaxPacket+64)throw new IOException("Invalid ROM SLIP");
            if(value==0xc0){
                if(escaped)throw new IOException("Incomplete ROM escape");
                if(!started||packet.Count==0){started=true;return null;}
                var raw=packet.ToArray();packet.Clear();scanned=0;return raw;
            }
            if(!started)return null;
            if(escaped){
                packet.Add(value switch{0xdc=>(byte)0xc0,0xdd=>(byte)0xdb,_=>throw new IOException("Invalid ROM escape")});
                escaped=false;
            }else if(value==0xdb)escaped=true;else packet.Add((byte)value);
            if(packet.Count>MaxPacket)throw new IOException("ROM packet too large");
            return null;
        }
    }
    internal static byte[] Response(byte[] raw,byte command,int expectedData){
        if(raw.Length!=8+expectedData+4||raw[0]!=1||raw[1]!=command||
           BinaryPrimitives.ReadUInt16LittleEndian(raw.AsSpan(2))!=expectedData+4||
           raw[^4]!=0||raw[^3]!=0)throw new IOException("Invalid ROM response");
        return raw.AsSpan(8,expectedData).ToArray();
    }
    internal static SecurityInfo ParseSecurityInfo(byte[] raw){
        var b=Response(raw,0x14,20);
        var info=new SecurityInfo(BinaryPrimitives.ReadUInt32LittleEndian(b),b[4],b.AsSpan(5,7).ToArray(),
            BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(12)),BinaryPrimitives.ReadUInt32LittleEndian(b.AsSpan(16)));
        if(info.ChipId!=9)throw new IOException("Not ESP32-S3");
        return info;
    }
    internal static SecurityInfo Probe(IUsbRomLink link){
        using(link){
            var decoder=new Decoder();
            byte[] Packet(long deadline){
                while(true){
                    long remain=deadline-Environment.TickCount64;
                    if(remain<=0)throw new IOException("ROM response timeout");
                    int value=link.ReadByte((int)Math.Min(remain,1000));
                    if(value<0)throw new IOException("ROM disconnected");
                    var packet=decoder.Feed(value);if(packet!=null)return packet;
                }
            }
            link.Write(Request(8),1000);Response(Packet(Environment.TickCount64+3000),8,0);
            link.Write(Request(0x14),1000);
            long deadline=Environment.TickCount64+3000;
            for(int i=0;i<8;i++){
                var raw=Packet(deadline);
                if(raw.Length>1&&raw[1]==8)Response(raw,8,0);else return ParseSecurityInfo(raw);
            }
            throw new IOException("No ESP32-S3 security information");
        }
    }
}
