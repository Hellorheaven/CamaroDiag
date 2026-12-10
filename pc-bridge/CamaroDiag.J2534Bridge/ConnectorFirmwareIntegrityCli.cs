using System.Text.RegularExpressions;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;
internal static class ConnectorFirmwareIntegrityCli
{
    internal const string UpdateCommand="--update-connector-firmware";
    internal const string InstallCommand="--first-install-connector-firmware";
    internal static bool IsCommand(string[] args)=>args.Any(a=>a.Equals(UpdateCommand,StringComparison.OrdinalIgnoreCase)||
        a.Equals(InstallCommand,StringComparison.OrdinalIgnoreCase));
    private static bool Port(string s)=>Regex.IsMatch(s,@"\ACOM[1-9][0-9]{0,3}\z",
        RegexOptions.IgnoreCase|RegexOptions.CultureInvariant);
    internal static bool Valid(string[] args)=>args.Length>=2&&Port(args[1])&&
        ((args.Length==4&&args[0].Equals(InstallCommand,StringComparison.OrdinalIgnoreCase)&&
        !string.IsNullOrWhiteSpace(args[2])&&args[3]=="--isolated")||
        (args.Length==4&&args[0].Equals(UpdateCommand,StringComparison.OrdinalIgnoreCase)&&
        args[2]=="--official"&&args[3]=="--isolated")||
        (args.Length==5&&args[0].Equals(UpdateCommand,StringComparison.OrdinalIgnoreCase)&&
        string.Equals(Path.GetExtension(args[2]),".bin",StringComparison.OrdinalIgnoreCase)&&
        string.Equals(Path.GetExtension(args[3]),".sha256",StringComparison.OrdinalIgnoreCase)&&args[4]=="--isolated"));
    internal static async Task<int> RunAsync(string[] args){
        if(!Valid(args)){
            Console.Error.WriteLine("Use --update-connector-firmware COM5 --official --isolated (or explicit firmware.bin firmware.bin.sha256 --isolated)");
            Console.Error.WriteLine(" or --first-install-connector-firmware COM5 COMPONENT_DIRECTORY --isolated");
            return 2;
        }
        try{
            using var cancellation=new CancellationTokenSource();
            ConsoleCancelEventHandler cancel=(_,e)=>{e.Cancel=true;cancellation.Cancel();};
            Console.CancelKeyPress+=cancel;
            try{
                bool Current()=>!cancellation.IsCancellationRequested;
                void Progress(int done,int total)=>Console.Write($"\r{done} / {total}");
                if(args[0].Equals(InstallCommand,StringComparison.OrdinalIgnoreCase)){
                    var bundle=Esp32FirstInstallFiles.Load(args[2]);
                    var owner=await DesktopOwnerGoogleAuth.SignInFirmwareAsync();
                    bool OwnerCurrent()=>Current()&&DateTimeOffset.UtcNow<owner.Expires;
                    await Task.Run(()=>{
                        Esp32FirstInstallRom.InstallIntegrity(new FirmwareUsbSerial(args[1],OwnerCurrent),
                            bundle.Capacity,bundle.Images,OwnerCurrent,()=>{
                                Console.Write("Blank CamaroDiag Connector, disconnected from vehicle, USB-C only. Type INSTALL: ");
                                return Console.ReadLine()=="INSTALL"&&OwnerCurrent()&&
                                    owner.CheckAsync(cancellation.Token).GetAwaiter().GetResult()&&OwnerCurrent();
                            },Progress);
                    },cancellation.Token);
                    Console.WriteLine("\nFlash MD5 verified. Restart manually and check operation.");
                }else{
                    byte[] bytes,expected;
                    if(args.Length==4){
                        if(!FirmwareUsbSerial.EnumerateNativePorts().Contains(args[1],StringComparer.OrdinalIgnoreCase))
                            throw new IOException("Native Espressif USB required");
                        Console.WriteLine("Downloading official firmware and checking SHA-256...");
                        (bytes,expected)=await BridgeUpdateManager.DownloadConnectorFirmwareAsync(cancellation.Token);
                    }else{
                        bytes=Esp32FirmwareIntegrity.ReadBounded(File.OpenRead(args[2]),Esp32FirmwareIntegrity.MaxImageBytes);
                        expected=Esp32FirmwareIntegrity.Checksum(System.Text.Encoding.ASCII.GetString(
                            Esp32FirmwareIntegrity.ReadBounded(File.OpenRead(args[3]),4096)),Path.GetFileName(args[2]));
                    }
                    if(!Current()||!FirmwareUsbSerial.EnumerateNativePorts().Contains(args[1],StringComparer.OrdinalIgnoreCase))
                        throw new IOException("Native Espressif USB unavailable");
                    await Task.Run(()=>{
                        Esp32FirmwareIntegrity.Update(new FirmwareUsbSerial(args[1],Current),bytes,expected,()=>{
                            Console.Write("Disconnect the connector from the vehicle; USB-C only. Type UPDATE: ");
                            return Console.ReadLine()=="UPDATE"&&Current();
                        },Progress);
                    },cancellation.Token);
                    Console.WriteLine("\nFlash SHA-256 verified; new partition selected. Restart manually and check operation.");
                }
                return 0;
            }finally{Console.CancelKeyPress-=cancel;}
        }catch(Exception e){
            Console.Error.WriteLine("\n"+e.Message);return 2;
        }
    }
}
