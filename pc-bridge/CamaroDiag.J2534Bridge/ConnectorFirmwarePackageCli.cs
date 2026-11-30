using System.Text.Json;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;

internal static class ConnectorFirmwarePackageCli
{
    internal const string Command="--inspect-connector-package";
    // Pure local inspection, no authentication token, network connection or USB command.
    internal static object Inspect(string path){
        using var stream=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read);
        if(stream.Length<8||stream.Length>16L*1024*1024+1024)throw new IOException("Invalid package length");
        Span<byte> magic=stackalloc byte[8];stream.ReadExactly(magic);stream.Position=0;
        if(magic.SequenceEqual("CDFI1MAN"u8))return Esp32FirstInstallPackage.Read(stream).Details();
        if(magic.SequenceEqual("CDU1-MAN"u8))return ConnectorFirmwarePackage.Read(stream).Details();
        throw new IOException("Unsupported package format");
    }
    internal static int Run(string[] args){
        if(args.Length!=2||!string.Equals(args[0],Command,StringComparison.OrdinalIgnoreCase)||
            string.IsNullOrWhiteSpace(args[1])||args[1].StartsWith("--",StringComparison.Ordinal)){
            Console.Error.WriteLine("Use --inspect-connector-package FILE.cdu|FILE.cdfi");return 2;
        }
        try{
            Console.WriteLine(JsonSerializer.Serialize(Inspect(args[1])));
            return 0;
        }catch(Exception){
            Console.Error.WriteLine("Invalid or unreadable connector firmware package.");return 2;
        }
    }
}
