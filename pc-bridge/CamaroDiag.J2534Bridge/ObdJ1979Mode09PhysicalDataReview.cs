using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Globalization;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Independent offline inspection of a saved physical Mode 09 data record
/// and its mandatory selected-ECU availability transcript. All requests are
/// reconstructed from exact application bytes; no J2534 driver is loaded.
/// </summary>
internal static class ObdJ1979Mode09PhysicalDataReview
{
    internal const string Command = "--verify-j1979-mode09-data-report";
    internal const string CampaignCommand="--verify-j1979-mode09-campaign";
    internal const string ExtractCommand="--extract-j1979-mode09-campaign-type";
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
            ObdJ1979Mode09EvidenceReview.ValidateIntegerEvidence(root);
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
                root.GetProperty("vin_observed").ValueKind != JsonValueKind.Null ||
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
                // Compare decoded string values and bounded integers, not
                // JSON escaping. The original source SHA still binds exact bytes.
                bool matches = a.ValueKind == b.ValueKind && (b.ValueKind switch
                {
                    JsonValueKind.String => string.Equals(a.GetString(),b.GetString(),StringComparison.Ordinal),
                    JsonValueKind.Number => a.TryGetUInt32(out var left) &&
                        b.TryGetUInt32(out var right) && left==right,
                    _ => false
                });
                if (!matches)
                    throw Invalid("data reading is not correlated to the availability ECU: "+field);
            }

            var type=root.GetProperty("info_type").GetInt32();
            if (!ObdJ1979Mode09PhysicalData.ImplementedRead(type))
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
        catch (Exception error) when(error is ArgumentException or FormatException or OverflowException)
        {
            throw new InvalidDataException("Invalid Mode 09 data value or field",error);
        }
    }

    private sealed record CampaignReplay(JsonElement Root,JsonElement Support,
        IReadOnlyList<int> Types,IReadOnlyList<int> Unimplemented,IReadOnlyList<int> Refused);
    private static CampaignReplay ReplayCampaign(ReadOnlySpan<byte> bytes)
    {
        if(bytes.Length is <2 or >64*1024)throw Invalid("campaign size");
        try{
            using var document=JsonDocument.Parse(bytes.ToArray(),new JsonDocumentOptions{MaxDepth=16});
            var root=document.RootElement;
            ObdJ1979Mode09EvidenceReview.ValidateIntegerEvidence(root);
            var schema=root.GetProperty("schema").GetString();
            bool v2=schema==ObdJ1979Mode09PhysicalData.CampaignSchemaV2;
            bool v3=schema==ObdJ1979Mode09PhysicalData.CampaignSchemaV3;
            bool v4=schema==ObdJ1979Mode09PhysicalData.CampaignSchemaV4;
            var status=root.GetProperty("result").GetString();
            bool partial=v3||(v4&&status=="PARTIAL_INFO_TYPES");
            if((!v2&&!v3&&!v4&&schema!=ObdJ1979Mode09PhysicalData.CampaignSchema)||
                status!=(partial?"PARTIAL_INFO_TYPES":"OBSERVED_IMPLEMENTED_INFO_TYPES"))throw Invalid("campaign schema");
            var inventory=JsonNode.Parse(bytes)!.AsObject();
            foreach(var key in new[]{"observed_count","observations","unimplemented_info_types"})inventory.Remove(key);
            inventory["schema"]=ObdJ1979VehicleInfoDiscoveryReport.Schema;
            inventory["result"]="OBSERVED_SUPPORT_PAGES";
            var supportBytes=JsonSerializer.SerializeToUtf8Bytes(inventory);
            _=ObdJ1979Mode09EvidenceReview.Review(supportBytes);
            using var support=JsonDocument.Parse(supportBytes);
            var all=support.RootElement.GetProperty("supported_info_types").EnumerateArray().Select(x=>x.GetInt32()).Where(x=>x%32!=0).ToArray();
            if(v4&&!all.Contains(0x14))throw Invalid("v4 campaign requires EVAP distance support");
            bool Included(int type)=>v4?ObdJ1979Mode09PhysicalData.ImplementedRead(type):(v2||v3)?ObdJ1979Mode09PhysicalData.ImplementedCampaign(type):ObdJ1979Mode09PhysicalData.Implemented(type);
            if(v2&&!all.Any(x=>ObdJ1979Mode09PhysicalData.ImplementedCampaign(x)&&!ObdJ1979Mode09PhysicalData.Implemented(x)))
                throw Invalid("v2 campaign requires additional advertised types");
            var targets=all.Where(Included).ToArray();
            var unknown=all.Where(x=>!Included(x)).ToArray();
            var rows=root.GetProperty("observations");
            if(rows.GetArrayLength()!=targets.Length||
                !root.GetProperty("unimplemented_info_types").EnumerateArray().Select(x=>x.GetInt32()).SequenceEqual(unknown))
                throw Invalid("incomplete or altered InfoType partition");
            var refused=new List<int>();
            for(var i=0;i<targets.Length;i++){
                var row=rows[i];
                Exact(row,"info_type","request_hex","response_hex","values");
                if(row.GetProperty("info_type").GetInt32()!=targets[i])throw Invalid("campaign InfoType order");
                var tx=row.GetProperty("request_hex").GetString()??"";
                var rx=row.GetProperty("response_hex").GetString()??"";
                if(partial&&ObdJ1979Mode09DataCli.TryDecodeRefusal(tx,rx,out var refusal)){
                    if(refusal.InfoType!=targets[i]||refusal.RequestHex!=tx||refusal.ResponseHex!=rx||
                        row.GetProperty("values").GetArrayLength()!=0)throw Invalid("invalid refusal evidence");
                    refused.Add(targets[i]);
                }else{
                    _=Review(SelectedReport(support.RootElement,row));
                    if(v3||v4)_=ObdJ1979Mode09DataCli.DecodeLive(tx,rx);
                }
            }
            if(partial!=(refused.Count>0)||root.GetProperty("observed_count").GetInt32()!=targets.Length-refused.Count)
                throw Invalid("campaign observation count or refusal schema");
            return new(root.Clone(),support.RootElement.Clone(),targets.Except(refused).ToArray(),unknown,refused);
        }catch(Exception e) when(e is JsonException or InvalidOperationException or KeyNotFoundException or
            ArgumentException or FormatException or OverflowException){throw new InvalidDataException("Invalid Mode 09 campaign",e);}
    }
    private static byte[] SelectedReport(JsonElement support,JsonElement row)
    {
        var root=new JsonObject();
        foreach(var key in new[]{"protocol","transport","source","adapter","requested_baud","ecu_tx_can_id","ecu_rx_can_id",
            "vin_observed","physical_vehicle_verified","ecu_identity_verified","permits_programming","writes_executed"})
            root[key]=JsonNode.Parse(support.GetProperty(key).GetRawText());
        root["schema"]=ObdJ1979Mode09PhysicalData.Schema;root["result"]="OBSERVED_INFO_TYPE";
        root["availability"]=JsonNode.Parse(support.GetRawText());
        foreach(var key in new[]{"info_type","request_hex","response_hex","values"})
            root[key]=JsonNode.Parse(row.GetProperty(key).GetRawText());
        return JsonSerializer.SerializeToUtf8Bytes(root);
    }
    internal static byte[] ReviewCampaign(ReadOnlySpan<byte> bytes)
    {
        var replay=ReplayCampaign(bytes);
        var result=JsonSerializer.SerializeToNode(new{
            schema="camarodiag-j1979-mode09-campaign-review-v1",result="CONSISTENT_OFFLINE",
            source_sha256=Convert.ToHexString(SHA256.HashData(bytes)).ToLowerInvariant(),
            ecu_tx_can_id=replay.Root.GetProperty("ecu_tx_can_id").GetUInt32(),
            ecu_rx_can_id=replay.Root.GetProperty("ecu_rx_can_id").GetUInt32(),
            page_count=replay.Root.GetProperty("page_count").GetInt32(),
            observed_info_types=replay.Types,unimplemented_info_types=replay.Unimplemented,
            physical_vehicle_verified=false,ecu_identity_verified=false,authenticity_verified=false,permits_programming=false})!.AsObject();
        if(replay.Refused.Count>0)result["refused_info_types"]=JsonSerializer.SerializeToNode(replay.Refused);
        return JsonSerializer.SerializeToUtf8Bytes(result);
    }
    internal static byte[] ExtractCampaignType(ReadOnlySpan<byte> bytes,byte type)
    {
        if(!ObdJ1979Mode09PhysicalData.ImplementedRead(type))throw Invalid("unsupported InfoType");
        var replay=ReplayCampaign(bytes);
        if(!replay.Types.Contains(type))throw Invalid("InfoType absent from complete campaign");
        var row=replay.Root.GetProperty("observations").EnumerateArray().Single(x=>x.GetProperty("info_type").GetByte()==type);
        var extracted=SelectedReport(replay.Support,row);
        _=Review(extracted);
        return extracted;
    }
    internal static byte[] ReviewAny(byte[] bytes)
    {
        if(bytes.Length is <2 or >64*1024)throw Invalid("source size");
        try{
            using var doc=JsonDocument.Parse(bytes,new JsonDocumentOptions{MaxDepth=16});
            return doc.RootElement.GetProperty("schema").GetString() is ObdJ1979Mode09PhysicalData.CampaignSchema or ObdJ1979Mode09PhysicalData.CampaignSchemaV2 or ObdJ1979Mode09PhysicalData.CampaignSchemaV3 or ObdJ1979Mode09PhysicalData.CampaignSchemaV4
                ?ReviewCampaign(bytes):Review(bytes);
        }catch(Exception e) when(e is JsonException or InvalidOperationException or KeyNotFoundException)
        {throw new InvalidDataException("Invalid Mode 09 source schema",e);}
    }

    internal static int Run(string[] args)
    {
        try
        {
            if(args.Length>0&&args[0].Equals(ExtractCommand,StringComparison.OrdinalIgnoreCase)){
                if(args.Length!=4||args[2].Length!=2||!byte.TryParse(args[2],NumberStyles.HexNumber,CultureInfo.InvariantCulture,out var type))
                    throw new ArgumentException("Usage: --extract-j1979-mode09-campaign-type SOURCE.json 06 NEW.json");
                var input=ObdJ1979BoundedEvidenceFile.Read(args[1],64*1024);
                var extracted=ExtractCampaignType(input,type);
                if(!input.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(args[1],64*1024)))throw Invalid("campaign source changed");
                ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[3],extracted);
                return 0;
            }
            if (args.Length!=3 ||
                (!args[0].Equals(Command,StringComparison.OrdinalIgnoreCase)&&!args[0].Equals(CampaignCommand,StringComparison.OrdinalIgnoreCase)) ||
                string.IsNullOrWhiteSpace(args[1]) ||
                string.IsNullOrWhiteSpace(args[2]))
                throw new ArgumentException("Usage: --verify-j1979-mode09-data-report INPUT.json NEW_REVIEW.json");
            var data=ObdJ1979BoundedEvidenceFile.Read(args[1],64*1024);
            var report=args[0].Equals(CampaignCommand,StringComparison.OrdinalIgnoreCase)?ReviewCampaign(data):Review(data);
            if(!data.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(args[1],64*1024)))throw Invalid("source changed during review");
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
