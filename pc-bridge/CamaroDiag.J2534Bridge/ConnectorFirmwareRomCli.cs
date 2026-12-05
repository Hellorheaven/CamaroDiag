using System.Text.Json;
using System.Text.RegularExpressions;
using CamaroDiagConnectors.Windows;
namespace CamaroDiag.J2534Bridge;

internal static class ConnectorFirmwareRomCli
{
    internal const string Command="--probe-connector-rom";
    internal static bool Valid(string[] args)=>args.Length==3&&
        string.Equals(args[0],Command,StringComparison.OrdinalIgnoreCase)&&
        Regex.IsMatch(args[1],@"\ACOM[1-9][0-9]{0,3}\z",RegexOptions.CultureInvariant|RegexOptions.IgnoreCase)&&
        args[2]=="--isolated";
    internal static async Task<int> RunAsync(string[] args){
        if(!Valid(args)){
            Console.Error.WriteLine("Use --probe-connector-rom COM5 --isolated; no mixed options.");
            return 2;
        }
        try{
            var expiry=await DesktopOwnerGoogleAuth.SignInAsync();
            if(DateTimeOffset.UtcNow>=expiry)throw new IOException("Owner authorization expired");
            var info=await Task.Run(()=>FirmwareUsbSerial.Probe(args[1],()=>DateTimeOffset.UtcNow<expiry));
            if(DateTimeOffset.UtcNow>=expiry)throw new IOException("Owner authorization expired");
            Console.WriteLine(JsonSerializer.Serialize(new{
                status="rom_detected",chip_id=info.ChipId,eco_version=info.EcoVersion,
                security_flags=info.Flags,flash_crypt_count=info.FlashCryptCount,
                blank_verified=false,authenticated=false,first_install_authorized=false
            }));
            return 0;
        }catch(Exception){
            Console.Error.WriteLine("Owner sign-in or native ROM inspection failed.");
            return 2;
        }
    }
}
