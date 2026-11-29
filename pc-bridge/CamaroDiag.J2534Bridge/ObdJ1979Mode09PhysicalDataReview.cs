using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Independent offline inspection of a saved physical Mode 09 data record
/// and its mandatory selected-ECU availability transcript. All requests are
/// reconstructed from exact application bytes; no J2534 driver is loaded.
/// </summary>
internal static class ObdJ1979Mode09PhysicalDataReview
{
    internal const string Command = "--verify-j1979-mode09-data-report";
    internal const string Schema = "camarodiag-j1979-mode09-data-review-v1";

    private static InvalidDataException Invalid(string reason) =>
        new("Invalid SAE J1979 Mode 09 physical data evidence: "+reason);

    private static void Exact(JsonElement json, params string[] expected)
    {
        if (json.ValueKind != JsonValueKind.Object) throw Invalid("expected JSON object");
        var keys = new HashSet<string>(expected, StringComparer.Ordinal);
        foreach (var property in json.EnumerateObject())
        {
            if (!keys.Remove(property.Name))
                throw Invalid("unknown or duplicate JSON field: "+property.Name);
        }
        if (keys.Count != 0) throw Invalid("missing required JSON field");
    }

    private static void NoDuplicates(JsonElement json)
    {
        if (json.ValueKind == JsonValueKind.Object)
        {
            var seen = new HashSet<string>(StringComparer.Ordinal);
            foreach (var property in json.EnumerateObject())
            {
                if (!seen.Add(property.Name))
                    throw Invalid("ambiguous duplicate field: "+property.Name);
                NoDuplicates(property.Value);
            }
        }
        else if (json.ValueKind == JsonValueKind.Array)
            foreach (var element in json.EnumerateArray()) NoDuplicates(element);
    }

    internal static byte[] Review(ReadOnlySpan<byte> bytes)
    {
        if (bytes.Length is < 2 or > 64 * 1024) throw Invalid("bounded source size");
        try
        {
            using var document = JsonDocument.Parse(bytes.ToArray(), new JsonDocumentOptions
            {
                MaxDepth=16, AllowTrailingCommas=false,
                CommentHandling=JsonCommentHandling.Disallow
            });
            var root=document.RootElement;
            NoDuplicates(root);
            Exact(root,"schema","protocol","transport","source","adapter",
                "requested_baud","ecu_tx_can_id","ecu_rx_can_id","result",
                "info_type","request_hex","response_hex","values",
                "availability","vin_observed","physical_vehicle_verified",
                "ecu_identity_verified","permits_programming","writes_executed");
            if (root.GetProperty("schema").GetString()!=
                    ObdJ1979Mode09PhysicalData.Schema ||
                root.GetProperty("protocol").GetString()!="SAE-J1979" ||
                root.GetProperty("transport").GetString()!="ISO-15765-4-CLASSIC-CAN" ||
                root.GetProperty("result").GetString()!="OBSERVED_INFO_TYPE" ||
                !root.GetProperty("vin_observed").ValueKind.Equals(JsonValueKind.Null) ||
                root.GetProperty("physical_vehicle_verified").GetBoolean() ||
                root.GetProperty("ecu_identity_verified").GetBoolean() ||
                root.GetProperty("permits_programming").GetBoolean() ||
                root.GetProperty("writes_executed").GetBoolean())
                throw Invalid("unsupported acquisition schema or physical qualification.");

            var support=root.GetProperty("availability");
            var supportBytes=JsonSerializer.SerializeToUtf8Bytes(support);
            using var inspected=JsonDocument.Parse(
                ObdJ1979Mode09EvidenceReview.Review(supportBytes));
            if (inspected.RootElement.GetProperty("result").GetString() != "CONSISTENT_OFFLINE")
                throw Invalid("availability transcript is not independently consistent");

            foreach (var field in new[] {"protocol","transport","source","adapter",
                "requested_baud","ecu_tx_can_id","ecu_rx_can_id"})
            {
                var a=root.GetProperty(field);
                var b=support.GetProperty(field);
                if (a.ValueKind != b.ValueKind || a.GetRawText()!=b.GetRawText())
                    throw Invalid("data reading is not correlated to the availability ECU: "+field);
            }

            var type=root.GetProperty("info_type").GetInt32();
            if (type is not (2 or 4 or 6 or 10))
                throw Invalid("unsupported physical data InfoType");
            if (!support.GetProperty("supported_info_types")
                .EnumerateArray().Any(x=>x.GetInt32()==type))
                throw Invalid("selected ECU never advertised this InfoType");

            var req=root.GetProperty("request_hex").GetString() ?? "";
            var res=root.GetProperty("response_hex").GetString() ?? "";
            var replay=ObdJ1979Mode09DataCli.Decode(req,res);
            if (replay.InfoType!=type ||
                replay.RequestHex!=req || replay.ResponseHex!=res)
                throw Invalid("uncanonical or unrelated raw Mode 09 application response");
            var values=root.GetProperty("values");
            if (values.ValueKind!=JsonValueKind.Array ||
                values.GetArrayLength()!=replay.Values.Count)
                throw Invalid("decoded record count");
            for(var i=0;i<replay.Values.Count;++i)
                if(values[i].GetString()!=replay.Values[i])
                    throw Invalid("decoded data value differs from application bytes");

            var sha=Convert.ToHexString(SHA256.HashData(bytes));
            var report=new
            {
                schema=Schema, protocol="SAE-J1979",
                source_schema=ObdJ1979Mode09PhysicalData.Schema,
                source_sha256=sha,
                result="CONSISTENT_OFFLINE",
                info_type=type, values=replay.Values.ToArray(),
                availability_pages=support.GetProperty("page_count").GetInt32(),
                physical_vehicle_verified=false,
                ecu_identity_verified=false,
                authenticity_verified=false,
                permits_programming=false
            };
            return JsonSerializer.SerializeToUtf8Bytes(report);
        }
        catch (JsonException error)
        {
            throw new InvalidDataException("Invalid Mode 09 physical JSON",error);
        }
        catch (KeyNotFoundException error)
        {
            throw new InvalidDataException("Missing Mode 09 physical JSON field",error);
        }
        catch (InvalidOperationException error)
        {
            throw new InvalidDataException("Incorrect Mode 09 physical JSON field type",error);
        }
        catch (ArgumentException error) when (error is not InvalidDataException)
        {
            throw new InvalidDataException("Invalid Mode 09 data value or field",error);
        }
    }

    internal static int Run(string[] args)
    {
        try
        {
            if (args.Length!=3 ||
                !args[0].Equals(Command,StringComparison.OrdinalIgnoreCase) ||
                string.IsNullOrWhiteSpace(args[1]) ||
                string.IsNullOrWhiteSpace(args[2]))
                throw new ArgumentException("Usage: --verify-j1979-mode09-data-report INPUT.json NEW_REVIEW.json");
            var file=new FileInfo(args[1]);
            if(file.Length is < 2 or > 64*1024)throw Invalid("source size exceeds bound");
            var data=File.ReadAllBytes(args[1]);
            var report=Review(data);
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[2],report);
            return 0;
        }
        catch(Exception error) when(error is ArgumentException or
            InvalidDataException or IOException or UnauthorizedAccessException or
            NotSupportedException)
        {
            Console.Error.WriteLine("SAE J1979 Mode 09 data review: "+error.Message);
            return 2;
        }
    }
}
