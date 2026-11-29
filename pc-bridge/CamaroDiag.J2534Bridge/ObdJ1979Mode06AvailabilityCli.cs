using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Pure, read-only Mode 06 MID bitmap decoder. This command accepts only two
/// raw frames explicitly supplied by the operator; no J2534 driver is opened.
/// </summary>
internal static class ObdJ1979Mode06AvailabilityCli
{
    internal const string Command="--inspect-j1979-mode06-availability";
    private static readonly Regex Hex=new(@"\A[0-9A-Fa-f]+\z",
        RegexOptions.Compiled|RegexOptions.CultureInvariant|RegexOptions.NonBacktracking);

    internal static int Run(string[] args)
    {
        try
        {
            if(args.Length!=4||args[0]!=Command||
                args[1].Length!=4||args[2].Length!=12||
                !Hex.IsMatch(args[1])||!Hex.IsMatch(args[2]))
                throw new ArgumentException("Expected Mode 06 request (4 hex), response (12 hex) and new JSON output");
            byte[] request=Convert.FromHexString(args[1]);
            byte[] response=Convert.FromHexString(args[2]);
            var decoded=ObdJ1979Mode06.DecodeAvailability(request,response);
            var report=new {
                schema="camarodiag-j1979-mode06-availability-v1",
                protocol="SAE-J1979",
                source="OFFLINE_MODE06",
                request_hex=args[1].ToUpperInvariant(),
                response_hex=args[2].ToUpperInvariant(),
                base_mid=(int)decoded.BaseId,
                monitor_ids=decoded.MonitorIds.Select(mid=>(int)mid).ToArray(),
                next_page_advertised=decoded.HasNextPage,
                physical_vehicle_verified=false,
                ecu_attribution_verified=false,
                monitor_verdict=(object?)null,
                diagnostic_verdict=(object?)null,
                permits_programming=false
            };
            var bytes=JsonSerializer.SerializeToUtf8Bytes(report);
            if(bytes.Length>4096)throw new InvalidDataException("Unexpected Mode 06 report size");
            using var output=new FileStream(args[3],FileMode.CreateNew,FileAccess.Write,FileShare.None);
            output.Write(bytes);
            output.WriteByte((byte)'\n');
            output.Flush(flushToDisk:true);
            return 0;
        }
        catch(Exception e) when(e is ArgumentException or InvalidDataException or IOException or
            UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine(e.Message);
            return 2;
        }
    }
}
