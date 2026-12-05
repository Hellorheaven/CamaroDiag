using Microsoft.Win32;
using System.IO.Ports;
using System.Runtime.InteropServices;
using System.Runtime.Versioning;
using System.Text.RegularExpressions;

namespace CamaroDiagConnectors.Windows;

// Native Windows USB CDC transport. Only a present Espressif native USB
// serial/JTAG PnP instance may be used; arbitrary serial ports are rejected.
// PnP descriptors alone do not authenticate a board.
[SupportedOSPlatform("windows")]
internal sealed class FirmwareUsbSerial : Esp32S3RomProbe.IUsbRomLink
{
    private const uint Started=0x00000008;
    [DllImport("cfgmgr32.dll",CharSet=CharSet.Unicode)]
    private static extern uint CM_Locate_DevNodeW(out uint node,string instanceId,uint flags);
    [DllImport("cfgmgr32.dll")]
    private static extern uint CM_Get_DevNode_Status(out uint status,out uint problem,uint node,uint flags);

    private readonly string portName,instanceId;
    private readonly Func<bool> retained;
    private readonly SerialPort port;
    private bool closed;

    private static bool Present(string instance){
        return CM_Locate_DevNodeW(out uint node,instance,0)==0&&
            CM_Get_DevNode_Status(out uint status,out uint problem,node,0)==0&&
            (status&Started)!=0&&problem==0;
    }
    private static string FindInstance(string portName){
        if(!Regex.IsMatch(portName,@"\ACOM[1-9][0-9]{0,3}\z",RegexOptions.CultureInvariant|RegexOptions.IgnoreCase))
            throw new IOException("Explicit COM port required");
        using var usb=Registry.LocalMachine.OpenSubKey(@"SYSTEM\CurrentControlSet\Enum\USB",false);
        if(usb==null)throw new IOException("USB PnP inventory unavailable");
        var matches=new List<string>();
        foreach(string hardware in usb.GetSubKeyNames()){
            if(!Regex.IsMatch(hardware,@"\AVID_303A&PID_1001(?:&MI_[0-9A-F]{2})?\z",RegexOptions.IgnoreCase|RegexOptions.CultureInvariant))continue;
            using var model=usb.OpenSubKey(hardware,false);
            if(model==null)continue;
            foreach(string instance in model.GetSubKeyNames()){
                using var parameters=model.OpenSubKey(instance+@"\Device Parameters",false);
                if(!string.Equals(parameters?.GetValue("PortName") as string,portName,StringComparison.OrdinalIgnoreCase))continue;
                string id=@"USB\"+hardware+@"\"+instance;
                if(Present(id))matches.Add(id);
            }
        }
        return matches.Count==1?matches[0]:throw new IOException("Missing or ambiguous native ESP32 USB device");
    }
    internal static IReadOnlyList<string> EnumerateNativePorts(){
        var ports=new List<string>();
        foreach(string name in SerialPort.GetPortNames().Distinct(StringComparer.OrdinalIgnoreCase)){
            try{_ = FindInstance(name);ports.Add(name);}
            catch(IOException){}
            catch(UnauthorizedAccessException){}
            catch(System.Security.SecurityException){}
        }
        return ports.OrderBy(p=>p,StringComparer.OrdinalIgnoreCase).ToArray();
    }
    internal FirmwareUsbSerial(string portName,Func<bool> retained){
        if(!retained())throw new IOException("USB admission denied");
        this.portName=portName;this.retained=retained;instanceId=FindInstance(portName);
        port=new SerialPort(portName,115200,Parity.None,8,StopBits.One){
            Handshake=Handshake.None,DtrEnable=false,RtsEnable=false,ReadTimeout=100,WriteTimeout=1000
        };
        try{
            // Manual ROM entry must already have been performed by the operator.
            port.Open();Check();
            if(!string.Equals(FindInstance(portName),instanceId,StringComparison.OrdinalIgnoreCase))
                throw new IOException("USB identity changed");
        }catch{port.Dispose();throw;}
    }
    private void Check(){
        if(closed||!port.IsOpen||!retained()||!Present(instanceId))
            throw new IOException("USB session revoked or disconnected");
    }
    public void Write(byte[] bytes,int timeoutMs){
        if(bytes.Length is <1 or >4096||timeoutMs is <1 or >120000)
            throw new IOException("USB transfer bounds");
        Check();port.WriteTimeout=Math.Min(timeoutMs,1000);
        port.Write(bytes,0,bytes.Length);Check();
    }
    public int ReadByte(int timeoutMs){
        if(timeoutMs is <1 or >120000)throw new IOException("USB read bounds");
        long deadline=Environment.TickCount64+timeoutMs;
        while(true){
            Check();long remaining=deadline-Environment.TickCount64;
            if(remaining<=0)throw new TimeoutException("USB read deadline");
            port.ReadTimeout=(int)Math.Min(remaining,100);
            try{int result=port.ReadByte();Check();return result;}
            catch(TimeoutException){/* retain original deadline */}
        }
    }
    internal byte[] Exchange(byte[] frame,int timeoutMs){
        long deadline=Environment.TickCount64+timeoutMs;
        Write(frame,timeoutMs);
        var ack=new byte[28];
        for(int i=0;i<ack.Length;i++){
            long left=deadline-Environment.TickCount64;
            if(left<=0)throw new TimeoutException("CDU ACK deadline");
            int value=ReadByte((int)left);
            if(value<0)throw new IOException("USB disconnected");
            ack[i]=(byte)value;
        }
        return ack;
    }
    public void Dispose(){
        if(closed)return;
        closed=true;port.Dispose();
    }
    internal static Esp32S3RomProbe.SecurityInfo Probe(string portName,Func<bool> ownerCurrent)=>
        Esp32S3RomProbe.Probe(new FirmwareUsbSerial(portName,ownerCurrent));
}


/// <summary>Native ESP32 USB firmware session, with explicit restart and fresh peer authentication.
/// A caller must provide a trusted per-board credential and a physically observed reconnection.</summary>
[SupportedOSPlatform("windows")]
internal sealed class WindowsFirmwareAuthenticatedUsb:ConnectorFirmwareUpdate.IAuthenticatedUsb
{
    private readonly byte[] key,board;
    private readonly Func<bool> admitted;
    private readonly Func<int,string> awaitReconnected;
    private Esp32FirmwareUsbAuth.Session? session;
    private bool closed,rebootAttempted;

    internal WindowsFirmwareAuthenticatedUsb(string port,byte[] credential,byte[] expectedBoard,
        Func<bool> admitted,Func<int,string> awaitReconnected){
        key=credential.ToArray();board=expectedBoard.ToArray();
        this.admitted=admitted;this.awaitReconnected=awaitReconnected;
        try{session=Connect(port);}catch{System.Security.Cryptography.CryptographicOperations.ZeroMemory(key);throw;}
    }
    private Esp32FirmwareUsbAuth.Session Connect(string port,int timeoutMs=10000)=>
        Esp32FirmwareUsbAuth.Authenticate(new FirmwareUsbSerial(port,admitted),key,board,admitted,timeoutMs);
    public ConnectorFirmwareUpdate.Admission ReadAdmission()=>
        (session??throw new IOException("Firmware USB session closed")).ReadAdmission();
    public byte[] Exchange(byte[] frame,int timeoutMs)=>
        (session??throw new IOException("Firmware USB session closed")).Exchange(frame,timeoutMs);
    public ConnectorFirmwareUpdate.Identity RebootAndReadAuthenticatedIdentity(int timeoutMs){
        if(closed||rebootAttempted||!admitted()||timeoutMs is <1 or >60000)
            throw new IOException("Firmware restart not admitted");
        rebootAttempted=true;long end=Environment.TickCount64+timeoutMs;
        var before=ReadAdmission();
        session?.Dispose();session=null;
        try{
            string port=awaitReconnected(timeoutMs);
            if(!admitted()||Environment.TickCount64>=end)throw new IOException("Firmware reconnection deadline");
            long remaining=end-Environment.TickCount64;
            if(remaining<=0)throw new IOException("Firmware reconnection deadline");
            var fresh=Connect(port,(int)Math.Min(remaining,10000));session=fresh;
            var observed=fresh.ReadAdmission();
            if(Environment.TickCount64>=end||
                System.Security.Cryptography.CryptographicOperations.FixedTimeEquals(before.Nonce,observed.Nonce))
                throw new IOException("Fresh authenticated USB session not proved");
            return observed.Identity;
        }catch{Dispose();throw;}
    }
    public void Dispose(){
        if(closed)return;closed=true;
        System.Security.Cryptography.CryptographicOperations.ZeroMemory(key);
        try{session?.Dispose();}finally{session=null;}
    }
}

/// <summary>First-install ROM transaction over a selected native ESP32 USB COM port.
/// Independent factory admission must bind the physical selection, identity and
/// challenge; a package or PnP descriptor alone cannot provide that admission.</summary>
[SupportedOSPlatform("windows")]
internal sealed class WindowsFirmwareFirstInstallUsb:Esp32FirstInstallRom.IQualifiedRomLink
{
    private readonly Func<Esp32FirstInstallPolicy.Device> independentInspection;
    private readonly Func<bool> admitted;
    private readonly Func<int,string> awaitReconnected;
    private readonly Esp32FirstInstallPolicy.Device bound;
    private readonly byte[] key;
    private FirmwareUsbSerial? serial;
    private bool closed,restarting;

    private static Esp32FirstInstallPolicy.Device Snapshot(Esp32FirstInstallPolicy.Device d)=>
        d with{Board=d.Board.ToArray(),Nonce=d.Nonce.ToArray()};
    private static bool Valid(Esp32FirstInstallPolicy.Device d)=>d.QualifiedUsb&&d.BlankVerified&&
        d.Board.Length==16&&d.Board.Any(b=>b!=0)&&d.Nonce.Length==32&&d.Nonce.Any(b=>b!=0)&&
        d.Revision>=0&&(d.FlashBytes is 4194304 or 8388608 or Esp32FirstInstallPolicy.MaxFlash);
    private static bool Same(byte[] a,byte[] b)=>
        System.Security.Cryptography.CryptographicOperations.FixedTimeEquals(a,b);
    internal WindowsFirmwareFirstInstallUsb(string port,byte[] credential,
        Func<Esp32FirstInstallPolicy.Device> independentInspection,Func<bool> admitted,
        Func<int,string> awaitReconnected){
        this.independentInspection=independentInspection;this.admitted=admitted;
        this.awaitReconnected=awaitReconnected;
        if(!Retained()||credential.Length!=32||!credential.Any(b=>b!=0))
            throw new IOException("Independent owner admission and provisioned credential required");
        bound=Snapshot(independentInspection());
        if(!Valid(bound)||!Current())throw new IOException("Independent blank board admission required");
        key=credential.ToArray();
        try{serial=new FirmwareUsbSerial(port,Current);}
        catch{System.Security.Cryptography.CryptographicOperations.ZeroMemory(key);throw;}
    }
    private bool Retained(){
        try{return !closed&&admitted();}
        catch(Exception){return false;}
    }
    public bool Current(){
        if(restarting||!Retained())return false;
        try{
            var d=independentInspection();
            return Valid(d)&&d.Revision==bound.Revision&&d.FlashBytes==bound.FlashBytes&&
                Same(d.Board,bound.Board)&&Same(d.Nonce,bound.Nonce);
        }catch(Exception){return false;}
    }
    public Esp32FirstInstallPolicy.Device Inspection(){
        if(!Current())throw new IOException("Qualified ROM board admission lost");
        return Snapshot(bound);
    }
    public void Write(byte[] bytes,int timeoutMs){
        if(!Current())throw new IOException("Qualified ROM admission lost");
        (serial??throw new IOException("ROM link closed")).Write(bytes,timeoutMs);
    }
    public int ReadByte(int timeoutMs){
        if(!Current())throw new IOException("Qualified ROM admission lost");
        return (serial??throw new IOException("ROM link closed")).ReadByte(timeoutMs);
    }
    public ConnectorFirmwareUpdate.Identity RebootAndVerify(int timeoutMs){
        if(!Current()||serial==null||timeoutMs is <1 or >60000)
            throw new IOException("ROM restart not admitted");
        restarting=true;
        long end=Environment.TickCount64+timeoutMs;
        try{
            serial.Dispose();serial=null;
            string port=awaitReconnected(timeoutMs);
            long left=end-Environment.TickCount64;
            if(!Retained()||left<=0)throw new IOException("First-install reconnection expired");
            ConnectorFirmwareUpdate.Identity identity;
            using(var fresh=Esp32FirmwareUsbAuth.Authenticate(new FirmwareUsbSerial(port,Retained),
                key,bound.Board,Retained,(int)Math.Min(left,10000))){
                var observed=fresh.ReadAdmission();
                if(!Retained()||Environment.TickCount64>=end||!Same(observed.Identity.Board,bound.Board)||
                    Same(observed.Nonce,bound.Nonce))
                    throw new IOException("Fresh authenticated board identity not proved");
                identity=observed.Identity;
            }
            Dispose();return identity;
        }catch{Dispose();throw;}
    }
    public void Dispose(){
        if(closed)return;
        closed=true;System.Security.Cryptography.CryptographicOperations.ZeroMemory(key);
        try{serial?.Dispose();}finally{serial=null;}
    }
}

[SupportedOSPlatform("windows")]
internal sealed class WindowsFirmwareUpdateOperation:IDisposable
{
    private readonly ConnectorFirmwareTransaction transaction;
    private readonly System.Security.Cryptography.RSA publisher;
    private readonly byte[] pin;
    private WindowsFirmwareUpdateOperation(ConnectorFirmwareTransaction transaction,
        System.Security.Cryptography.RSA publisher,byte[] pin){
        this.transaction=transaction;this.publisher=publisher;this.pin=pin;
    }
    internal static WindowsFirmwareUpdateOperation Open(string port,byte[] credential,byte[] board,
        System.Security.Cryptography.RSA publisher,byte[] publisherPin,Func<bool> admitted,
        Func<int,string> awaitReconnected){
        var pin=publisherPin.ToArray();
        var encoded=publisher.ExportSubjectPublicKeyInfo();
        if(pin.Length!=32||encoded.Length is <1 or >8192||publisher.KeySize is <2048 or >4096||
            !System.Security.Cryptography.CryptographicOperations.FixedTimeEquals(pin,
                System.Security.Cryptography.SHA256.HashData(encoded))||!admitted())
            throw new IOException("Firmware publisher or admission unavailable");
        var trusted=System.Security.Cryptography.RSA.Create();
        try{
            trusted.ImportSubjectPublicKeyInfo(encoded,out int consumed);
            if(consumed!=encoded.Length)throw new IOException("Invalid publisher key");
            var usb=new WindowsFirmwareAuthenticatedUsb(port,credential,board,admitted,awaitReconnected);
            return new WindowsFirmwareUpdateOperation(new ConnectorFirmwareTransaction(usb,admitted),trusted,pin);
        }catch{trusted.Dispose();throw;}
    }
    internal ConnectorFirmwareTransaction.Challenge ReadChallenge()=>transaction.ReadChallenge();
    internal ConnectorFirmwareUpdate.Identity Install(Stream input,Func<bool> confirmTransfer,
        Func<bool> confirmActivation,Action<int,int>? progress=null){
        try{
            ConnectorFirmwarePackage.Package package;
            using(input){package=ConnectorFirmwarePackage.Read(input);}
            return transaction.Install(package,publisher,pin,confirmTransfer,confirmActivation,progress);
        }catch{Dispose();throw;}
    }
    internal void Cancel()=>transaction.Cancel();
    public void Dispose(){try{transaction.Dispose();}finally{publisher.Dispose();}}
}
