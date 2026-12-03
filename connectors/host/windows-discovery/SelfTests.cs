using System.Text;

namespace CamaroDiagConnectors.Windows;

internal static class SelfTests
{
    private sealed class Simulation(bool corrupt, bool wrongSequence, bool zeroRead = false, bool timeoutException = false) : Stream
    {
        private byte[] reply=[];
        private int cursor;
        private bool gapUsed;
        private int readTimeout = 1500, writeTimeout = 1500;
        public override bool CanTimeout => zeroRead || timeoutException;
        public override int ReadTimeout { get => readTimeout; set => readTimeout = value; }
        public override int WriteTimeout { get => writeTimeout; set => writeTimeout = value; }
        internal int Commands {get;private set;}
        public override bool CanRead=>true;
        public override bool CanWrite=>true;
        public override bool CanSeek=>false;
        public override long Length=>throw new NotSupportedException();
        public override long Position {get=>throw new NotSupportedException();set=>throw new NotSupportedException();}
        public override void Flush(){}
        public override long Seek(long offset,SeekOrigin origin)=>throw new NotSupportedException();
        public override void SetLength(long value)=>throw new NotSupportedException();
        public override void Write(byte[] buffer,int offset,int count)
        {
            if(count!=12||buffer[offset+3]!=Commands+1||buffer[offset+4]!=Commands)
                throw new IOException("Invalid request");
            string[] payloads=[
              "PONG CamaroDiagConnectors 0.1.0",
              "CAPS hs_can=disabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled",
              "STATUS mode=prototype write=disabled"];
            reply=BinaryDiscovery.Encode((byte)(Commands+1),(ushort)(wrongSequence?Commands+1:Commands),
                                          Encoding.ASCII.GetBytes(payloads[Commands]));
            if(corrupt)reply[8]^=1;
            cursor=0;Commands++;
        }
        public override int Read(byte[] buffer,int offset,int count)
        {
            if(!gapUsed && (zeroRead || timeoutException))
            {
                gapUsed=true;
                if(timeoutException)throw new TimeoutException("Transient serial read gap");
                return 0;
            }
            int n=Math.Min(3,Math.Min(count,reply.Length-cursor));
            Array.Copy(reply,cursor,buffer,offset,n);cursor+=n;return n;
        }
    }
    private static void Require(bool condition)
    {
        if(!condition)throw new Exception("Self-test assertion failed");
    }
    private static void ExpectFailure(Action action)
    {
        try{action();}
        catch(IOException){return;}
        throw new Exception("Expected protocol failure");
    }
    private sealed class AsciiFixture(params string[] replies) : Stream
    {
        private byte[] response = [];
        private int position, commands;
        private int readTimeout = 1500, writeTimeout = 1500;
        internal int Commands => commands;
        internal int LastWriteTimeout {get; private set;}
        internal int LastReadTimeout {get; private set;}
        internal bool FailRead {get;set;}
        public override bool CanRead => true;
        public override bool CanWrite => true;
        public override bool CanTimeout => true;
        public override bool CanSeek => false;
        public override long Length => throw new NotSupportedException();
        public override long Position {get => throw new NotSupportedException();set => throw new NotSupportedException();}
        public override int ReadTimeout {get => readTimeout;set => readTimeout=value;}
        public override int WriteTimeout {get => writeTimeout;set => writeTimeout=value;}
        public override void Flush() {}
        public override void SetLength(long length) => throw new NotSupportedException();
        public override long Seek(long offset, SeekOrigin origin) => throw new NotSupportedException();
        public override void Write(byte[] bytes, int offset, int count)
        {
            string[] names = ["PING\n","CAPS\n","STATUS\n"];
            if (commands >= replies.Length || Encoding.ASCII.GetString(bytes,offset,count)!=names[commands])
                throw new IOException("Unsafe or unexpected ASCII discovery command");
            response=Encoding.ASCII.GetBytes(replies[commands++]);
            position=0;
            LastWriteTimeout=WriteTimeout;
        }
        public override int Read(byte[] buffer,int offset,int count)
        {
            LastReadTimeout=ReadTimeout;
            if(FailRead)throw new IOException("Simulated disconnected USB device");
            if(position>=response.Length)return 0;
            buffer[offset]=response[position++];
            return 1;
        }
    }
    private static void AsciiAndCliMigrationTests()
    {
        const string pong="PONG CamaroDiagConnectors 0.1.0\n";
        const string caps="CAPS hs_can=disabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled\r\n";
        const string status="STATUS mode=prototype write=disabled\n";
        using(var serial=new AsciiFixture(pong,caps,status))
        {
            var discovery=new AsciiDiscovery(serial);
            Require(discovery.Verify().Length==3 && serial.Commands==3);
            Require(serial.LastReadTimeout is >0 and <=2000 &&
                serial.LastWriteTimeout is >0 and <=2000);
            Require(serial.ReadTimeout==1500 && serial.WriteTimeout==1500);
        }
        foreach(var bad in new[]
        {
            "PONG CamaroDiagConnectors 0.2.0\n",
            "PONG CamaroDiagConnectors 0.1.0\nSTATUS mode=prototype write=disabled\n",
            "PONG CamaroDiagConnectors\u00000.1.0\n",
            "PONG CamaroDiagConnectors 0.1.0",
            "PONG CamaroDiagConnectors\t0.1.0\n",
            "PONG CamaroDiagConnectors 0.1.0\rEXTRA\n"
        })
        {
            using var serial=new AsciiFixture(bad);
            bool rejected=false;
            try{_ = new AsciiDiscovery(serial).Execute("PING");}
            catch(IOException){rejected=true;}
            catch(TimeoutException){rejected=true;}
            Require(rejected && serial.Commands==1 && serial.ReadTimeout==1500 &&
                serial.WriteTimeout==1500);
        }
        using(var unsafeStatus=new AsciiFixture(pong,
            "CAPS hs_can=enabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled\n",
            status))
        {
            bool rejected=false;
            try{_ = new AsciiDiscovery(unsafeStatus).Verify();}
            catch(IOException){rejected=true;}
            Require(rejected && unsafeStatus.Commands==2);
        }
        using(var unsafeRequest=new AsciiFixture(pong))
        {
            bool rejected=false;
            try{_ = new AsciiDiscovery(unsafeRequest).Execute("EEPROM_WRITE");}
            catch(ArgumentException){rejected=true;}
            Require(rejected && unsafeRequest.Commands==0);
        }
        using(var broken=new AsciiFixture(pong){FailRead=true})
        {
            bool rejected=false;
            try{_ = new AsciiDiscovery(broken).Execute("PING");}
            catch(IOException){rejected=true;}
            Require(rejected && broken.Commands==1 &&
                broken.ReadTimeout==1500 && broken.WriteTimeout==1500);
        }

        var options=PrototypeDiscoveryCli.Parse(["--port","COM5","verify"]);
        Require(options.Port=="COM5" && options.Action=="verify" && !options.Binary);
        options=PrototypeDiscoveryCli.Parse(["--port","COM5"]);
        Require(options.Binary && options.Action=="verify"); // old native invocation
        options=PrototypeDiscoveryCli.Parse(["--port","COM5","--binary","verify"]);
        Require(options.Binary && options.Action=="verify");
        Require(PrototypeDiscoveryCli.Parse(["--help"]).Help);
        Require(PrototypeDiscoveryCli.Parse(["--list-ports"]).List);
        foreach(string[] invalid in new[]
        {
            Array.Empty<string>(),
            ["--port","COM5"], // covered above; intentionally accepted
            ["--port","COM5","--binary","ping"],
            ["--port","COM5","verify","status"],
            ["--port","COM5","--port","COM6","verify"],
            ["--list-ports","--port","COM5"],
            ["--list-ports","--binary"],
            ["--port","/dev/ttyACM0","verify"],
            ["--port","COM0","verify"],
            ["--port","COM5","EEPROM_WRITE"]
        })
        {
            if(invalid.SequenceEqual(new[]{"--port","COM5"}))continue;
            bool rejected=false;
            try{_ = PrototypeDiscoveryCli.Parse(invalid);}
            catch(ArgumentException){rejected=true;}
            Require(rejected);
        }
        using(var summary=System.Text.Json.JsonDocument.Parse(PrototypeDiscoveryCli.PortJson("COM15")))
        {
            var root=summary.RootElement;
            Require(root.GetProperty("port").GetString()=="COM15" &&
                root.GetProperty("vid").ValueKind==System.Text.Json.JsonValueKind.Null &&
                !root.GetProperty("authenticated").GetBoolean() &&
                !root.GetProperty("ecu_access").GetBoolean());
        }
        Console.WriteLine("PASS: native Windows ASCII/binary USB prototype discovery and CLI parity.");
    }

    internal static int Run()
    {
        AsciiAndCliMigrationTests();
        ConnectorFirmwareUpdateSelfTests.Run();
        ConnectorTlsReferenceSelfTests.Run();
        J1979UsbSelfTests.Run();
        J1979FreezeNativeSelfTests.Run();
        J1979LiveNativeSelfTests.Run();
        J1979MaintenanceSelfTests.Run();
        Require(BinaryDiscovery.Crc32("123456789"u8)==0xcbf43926u);
        using(var link=new Simulation(false,false))
        {
            var client=new BinaryDiscovery(link);
            Require(client.Verify().Length==3&&link.Commands==3);
            ExpectFailure(()=>client.Verify());
        }
        foreach(var gap in new[]{(true,false),(false,true)})
        {
            using var link=new Simulation(false,false,gap.Item1,gap.Item2);
            var client=new BinaryDiscovery(link);
            Require(client.Verify().Length==3 && link.Commands==3);
            Require(link.ReadTimeout == 1500 && link.WriteTimeout == 1500);
        }
        foreach(var bad in new[]{(true,false),(false,true)})
        {
            using var link=new Simulation(bad.Item1,bad.Item2);
            var client=new BinaryDiscovery(link);
            ExpectFailure(()=>client.Verify());
            ExpectFailure(()=>client.Verify());
            Require(link.Commands==1);
        }
        using (var broken = new Simulation(true, false, zeroRead: true))
        {
            var client = new BinaryDiscovery(broken);
            ExpectFailure(() => client.Verify());
            Require(broken.ReadTimeout == 1500 && broken.WriteTimeout == 1500);
        }
        using (var slow = new Simulation(false, false))
        {
            long ticks = 0;
            var client = new BinaryDiscovery(slow, () => ticks += 500);
            bool timeout = false;
            try { client.Verify(); }
            catch (TimeoutException) { timeout = true; }
            Require(timeout && slow.Commands == 1);
            ExpectFailure(() => client.Verify());
        }
        Console.WriteLine("Windows protocol self-tests passed (simulation).");
        return 0;
    }
}
