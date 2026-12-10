using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Strict, transport-free SAE J1979 Mode 09 data record inspection.
/// Consumes complete ISO-TP application data only; neither a decoded VIN nor
/// an ECU label proves that a particular vehicle or CAN responder was tested.
/// </summary>
internal static class ObdJ1979Mode09DataCli
{
    internal const string Command = "--inspect-j1979-mode09-data";
    internal const string Schema = "camarodiag-j1979-mode09-data-offline-v1";

    internal sealed record Inspection(byte InfoType, string RequestHex,
        string ResponseHex, IReadOnlyList<string> Values);

    private static string[] ExtendedValues(byte type, ReadOnlySpan<byte> response)
    {
        var decoded = ObdJ1979ExtendedVehicleInfo.Can(type, response);
        if (decoded.CounterCount is null)
            return decoded.Values.ToArray();
        if (decoded.GeneralDenominator is not int general ||
            decoded.IgnitionCycles is not int cycles ||
            decoded.Monitors is null)
            throw new InvalidDataException("Incomplete Mode 09 performance tracking counters.");
        var values = new List<string>
        {
            "general_denominator=" + general.ToString(System.Globalization.CultureInfo.InvariantCulture),
            "ignition_cycles=" + cycles.ToString(System.Globalization.CultureInfo.InvariantCulture)
        };
        foreach (var monitor in decoded.Monitors)
            values.Add(monitor.Name + "=" +
                monitor.Numerator.ToString(System.Globalization.CultureInfo.InvariantCulture) +
                "/" + monitor.Denominator.ToString(System.Globalization.CultureInfo.InvariantCulture));
        return values.ToArray();
    }

    internal static Inspection Decode(string requestHex, string responseHex)
    {
        ArgumentNullException.ThrowIfNull(requestHex);
        ArgumentNullException.ThrowIfNull(responseHex);
        if (requestHex.Length != 4 || responseHex.Length is < 6 or > 8190 ||
            (responseHex.Length & 1) != 0)
            throw new InvalidDataException("Mode 09 request or response length is invalid.");
        byte[] request, response;
        try
        {
            request = Convert.FromHexString(requestHex);
            response = Convert.FromHexString(responseHex);
        }
        catch (FormatException ex)
        {
            throw new InvalidDataException("Mode 09 raw evidence must be hexadecimal.", ex);
        }
        if (request[0] != 0x09 ||
            (!ObdJ1979Mode09PhysicalData.ImplementedRead(request[1]) && request[1] is not (0x13 or 0x15 or 0x16 or 0x17 or 0x18 or 0x19 or 0x1A or 0x1B or 0x1C)) ||
            response[0] != 0x49 || response[1] != request[1])
            throw new InvalidDataException("Unrelated Mode 09 service or InfoType.");

        string[] values = request[1] switch
        {
            0x02 => [ObdJ1979Vin.DecodeIsoTp(response)],
            0x04 => ObdJ1979VehicleInfo.DecodeCalibrationIds(response).Identifiers.ToArray(),
            0x06 => ObdJ1979VehicleInfo.DecodeCvns(response).HexValues.ToArray(),
            0x0A => [ObdJ1979VehicleInfo.DecodeEcuName(response)],
            0x08 or 0x0B or 0x0D or 0x0F or 0x10 or 0x11 or 0x12 or 0x14 => ExtendedValues(request[1], response),
            0x13 or 0x15 or 0x16 or 0x18 or 0x19 => UnspecifiedLayout(request[1],response),
            0x17 => ProvisionalType17(response),
            0x1A or 0x1B or 0x1C => ProvisionalHybridObfcm(request[1], response),
            _ => throw new InvalidDataException("Unsupported Mode 09 InfoType.")
        };
        if (values.Length is < 1 or > 255)
            throw new InvalidDataException("Unbounded or empty Mode 09 record count.");

        return new Inspection(request[1], Convert.ToHexString(request),
            Convert.ToHexString(response), Array.AsReadOnly(values));
    }

    // Known semantics only; no assertion about NODI, offsets or data width.
    private static string[] UnspecifiedLayout(byte type,byte[] response)
    {
        string kind=type switch {
            0x13 => "certification_test_group_or_engine_family",
            0x15 => "motorcycle_type_approval_category",
            0x16 => "ignition_counters_engine_run_idle_time",
            0x18 => "positive_kinetic_energy_engine_output_energy",
            0x19 => "propulsion_system_active_time",
            _ => throw new InvalidDataException("Unknown observation type.")
        };
        return ["layout_status=UNKNOWN","semantic_type="+kind,
            "raw_body_hex="+Convert.ToHexString(response.AsSpan(2))];
    }

    // Observed 19-byte CAN PDU, not a normative field assignment or scaling.
    private static string[] ProvisionalType17(byte[] response)
    {
        if(response.Length!=19||response[2]!=1)throw new InvalidDataException("Invalid observed Type 17 layout.");
        return new[]{"layout_status=UNVERIFIED"}.Concat(Enumerable.Range(0,4).Select(i=>
            "raw_word_"+(i+1).ToString(System.Globalization.CultureInfo.InvariantCulture)+"="+
            Convert.ToHexString(response.AsSpan(3+4*i,4)))).ToArray();
    }

    // Paired Ford capture and reported VCDS resolutions; not a normative layout.
    // Keep historical raw values intact and make the candidate projection explicit.
    internal static string[] DecodeType17Candidate(string requestHex,string responseHex)
    {
        if(!string.Equals(requestHex,"0917",StringComparison.OrdinalIgnoreCase))
            throw new InvalidDataException("Expected InfoType 17.");
        return DecodeObfcmCandidate(requestHex,responseHex);
    }

    // Hybrid ordering and aggregate lengths from Au Group 2025;
    // individual offsets/scales/sentinels remain candidate assumptions.
    internal static string[] DecodeObfcmCandidate(string requestHex,string responseHex)
    {
        var record=Decode(requestHex,responseHex);
        byte[] response=Convert.FromHexString(record.ResponseHex);
        string[] names=record.InfoType switch {
            0x17 => ["recent_distance_km", "lifetime_distance_km", "recent_fuel_l", "lifetime_fuel_l"],
            0x1A => ["cd_engine_off_recent_distance_km", "cd_engine_off_lifetime_distance_km", "cd_engine_running_recent_distance_km", "cd_engine_running_lifetime_distance_km", "ci_recent_distance_km", "ci_lifetime_distance_km"],
            0x1B => ["cd_recent_fuel_l", "cd_lifetime_fuel_l", "ci_recent_fuel_l", "ci_lifetime_fuel_l"],
            0x1C => ["cd_engine_off_recent_grid_energy_kwh", "cd_engine_off_lifetime_grid_energy_kwh", "cd_engine_running_recent_grid_energy_kwh", "cd_engine_running_lifetime_grid_energy_kwh", "recent_grid_energy_into_battery_kwh", "lifetime_grid_energy_into_battery_kwh"],
            _ => throw new InvalidDataException("Expected OBFCM InfoType.")
        };
        var result=new string[names.Length+1];
        result[0]="layout_status=UNVERIFIED";
        var invariant=System.Globalization.CultureInfo.InvariantCulture;
        for(int i=0;i<names.Length;i++){
            uint raw=System.Buffers.Binary.BinaryPrimitives.ReadUInt32BigEndian(response.AsSpan(3+4*i,4));
            uint scale=names[i].EndsWith("_l",StringComparison.Ordinal)?100u:10u;
            string value=raw==uint.MaxValue?"UNAVAILABLE":
                (raw/scale).ToString(invariant)+"."+(raw%scale).ToString(scale==10?"D1":"D2",invariant);
            result[i+1]=names[i]+"="+value;
        }
        return result;
    }

    // Au Group Rev B table 4-13 gives data widths, not normative count or scaling.
    private static string[] ProvisionalHybridObfcm(byte type, byte[] response)
    {
        int words = type == 0x1B ? 4 : 6;
        if (response.Length != 3 + 4 * words || response[2] != 1)
            throw new InvalidDataException("Invalid candidate hybrid OBFCM envelope.");
        return new[]{"layout_status=UNVERIFIED"}.Concat(Enumerable.Range(0, words).Select(i =>
            "raw_word_"+(i+1).ToString(System.Globalization.CultureInfo.InvariantCulture)+"="+
            Convert.ToHexString(response.AsSpan(3+4*i,4)))).ToArray();
    }

    // A terminal negative response has no decoded value. Its InfoType comes
    // from the request on the selected channel, not from the NRC itself.
    internal static bool TryDecodeRefusal(string requestHex,string responseHex,out Inspection record)
    {
        record=null!;
        if(requestHex.Length!=4||responseHex.Length!=6)return false;
        byte[] request,response;
        try{request=Convert.FromHexString(requestHex);response=Convert.FromHexString(responseHex);}
        catch(FormatException){return false;}
        if(request[0]!=9||!ObdJ1979Mode09PhysicalData.ImplementedRead(request[1])||
            response[0]!=0x7F||response[1]!=9||response[2] is 0 or 0x78)return false;
        record=new(request[1],Convert.ToHexString(request),Convert.ToHexString(response),Array.Empty<string>());
        return true;
    }

    // New acquisition admission; keep the offline decoder and old reports
    // stable, including their original full count-byte limit.
    internal static Inspection DecodeLive(string requestHex,string responseHex)
    {
        var record=Decode(requestHex,responseHex);
        if(!ObdJ1979Mode09PhysicalData.ImplementedRead(record.InfoType))
            throw new InvalidDataException("Provisional layout is not live-qualified.");
        if(record.Values.Any(string.IsNullOrWhiteSpace))
            throw new InvalidDataException("Blank Mode 09 identification.");
        if(record.InfoType==0x0A){
            var bytes=Convert.FromHexString(record.ResponseHex);
            static bool HasText(ReadOnlySpan<byte> field){
                foreach(var value in field)if(value!=0&&value!=0x20)return true;
                return false;
            }
            if(!HasText(bytes.AsSpan(3,4))||!HasText(bytes.AsSpan(8,15)))
                throw new InvalidDataException("Blank Mode 09 ECU name field.");
        }
        return record;
    }

    internal static byte[] Encode(Inspection inspection)
    {
        ArgumentNullException.ThrowIfNull(inspection);
        var verified = Decode(inspection.RequestHex, inspection.ResponseHex);
        if (verified.InfoType != inspection.InfoType ||
            !verified.Values.SequenceEqual(inspection.Values))
            throw new InvalidDataException("Decoded record differs from raw Mode 09 evidence.");

        var json = new
        {
            schema = Schema,
            protocol = "SAE-J1979",
            source = "OFFLINE_RAW_APPLICATION_PAYLOADS",
            request_hex = verified.RequestHex,
            response_hex = verified.ResponseHex,
            info_type = (int)verified.InfoType,
            values = verified.Values.ToArray(),
            ecu_tx_can_id = (int?)null,
            ecu_rx_can_id = (int?)null,
            vin_observed = (string?)null,
            physical_vehicle_verified = false,
            ecu_identity_verified = false,
            permits_programming = false,
            writes_executed = false
        };
        // V1 remains unchanged for all other types. V2 carries only an
        // explicitly unverified offline projection, with the original raw fields.
        var result = verified.InfoType is 0x17 or 0x1A or 0x1B or 0x1C
            ? EncodeObfcmReport(json,verified)
            : JsonSerializer.SerializeToUtf8Bytes(json);
        if (result.Length > 64 * 1024)
            throw new InvalidDataException("Mode 09 report exceeds maximum evidence size.");
        return result;
    }

    private static byte[] EncodeObfcmReport<T>(T raw,Inspection verified)
    {
        var node=JsonSerializer.SerializeToNode(raw)!.AsObject();
        node["schema"]="camarodiag-j1979-mode09-data-offline-v2";
        node["candidate_projection"]=JsonSerializer.SerializeToNode(
            DecodeObfcmCandidate(verified.RequestHex,verified.ResponseHex));
        return JsonSerializer.SerializeToUtf8Bytes(node);
    }

    internal static int Run(string[] args)
    {
        try
        {
            if (args.Length != 4 ||
                !args[0].Equals(Command, StringComparison.OrdinalIgnoreCase) ||
                string.IsNullOrWhiteSpace(args[3]))
                throw new ArgumentException(
                    "Usage: --inspect-j1979-mode09-data REQUEST_HEX RESPONSE_HEX NEW.json");
            var data = Encode(Decode(args[1], args[2]));
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[3], data);
            return 0;
        }
        catch (Exception error) when (error is ArgumentException or InvalidDataException or
            IOException or UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine("SAE J1979 Mode 09 data inspection: " + error.Message);
            return 2;
        }
    }
}
