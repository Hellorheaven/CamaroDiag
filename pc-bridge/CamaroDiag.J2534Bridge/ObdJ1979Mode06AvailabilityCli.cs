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
    internal const string TestsCommand="--inspect-j1979-mode06-tests";
    private static readonly Regex Hex=new(@"\A[0-9A-Fa-f]+\z",
        RegexOptions.Compiled|RegexOptions.CultureInvariant|RegexOptions.NonBacktracking);

    private static int Save(string destination,byte[] bytes,int maxBytes)
    {
        if(bytes.Length is <=0||bytes.Length>maxBytes)
            throw new InvalidDataException("Mode 06 report exceeds byte limit");
        using var output=new FileStream(destination,FileMode.CreateNew,FileAccess.Write,FileShare.None);
        output.Write(bytes);
        output.WriteByte((byte)'\n');
        output.Flush(flushToDisk:true);
        return 0;
    }
    internal static int Run(string[] args)
    {
        try
        {
            bool tests=args.Length>0&&args[0]==TestsCommand;
            if(args.Length!=4||args[0] is not (Command or TestsCommand)||
                args[1].Length!=4||
                (tests?(args[2].Length<20||args[2].Length>8190||args[2].Length%2!=0):args[2].Length!=12)||
                !Hex.IsMatch(args[1])||!Hex.IsMatch(args[2]))
                throw new ArgumentException("Expected Mode 06 request (4 hex), bounded response hex and new JSON output");
            byte[] request=Convert.FromHexString(args[1]);
            byte[] response=Convert.FromHexString(args[2]);
            if(tests)
            {
                var rows=ObdJ1979Mode06.DecodeTests(request,response);
                if(rows.Count is <1 or >455)throw new InvalidDataException("Mode 06 record limit");
                var records=rows.Select((record,index)=>(object)new {
                    request_hex=args[1].ToUpperInvariant(),
                    record_index=index,
                    monitor_id=(int)record.MonitorId,
                    test_id=(int)record.TestId,
                    unit_scaling_id=(int)record.UnitScalingId,
                    value_encoded=(int)record.Value,
                    minimum_encoded=(int)record.Minimum,
                    maximum_encoded=(int)record.Maximum,
                    scaled=record.Scaled is { } scaled?(object)new {
                        definition=scaled.Definition,unit=scaled.Unit,
                        value=scaled.Value,minimum=scaled.Minimum,maximum=scaled.Maximum,
                        numeric_relation=scaled.NumericRelation,monitor_verdict=(object?)null
                    }:null
                }).ToArray();
                var document=new {
                    schema="camarodiag-j1979-mode06-tests-v1",protocol="SAE-J1979",
                    source="OFFLINE_MODE06",
                    request_hex=args[1].ToUpperInvariant(),
                    response_hex=args[2].ToUpperInvariant(),
                    record_count=records.Length,records,
                    physical_vehicle_verified=false,ecu_attribution_verified=false,
                    monitor_verdict=(object?)null,diagnostic_verdict=(object?)null,
                    permits_programming=false
                };
                return Save(args[3],JsonSerializer.SerializeToUtf8Bytes(document),2*1024*1024);
            }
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
            return Save(args[3],JsonSerializer.SerializeToUtf8Bytes(report),4096);
        }
        catch(Exception e) when(e is ArgumentException or InvalidDataException or IOException or
            UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine(e.Message);
            return 2;
        }
    }
}
