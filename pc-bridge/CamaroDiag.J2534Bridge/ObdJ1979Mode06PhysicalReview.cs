using System.Security.Cryptography;
using System.Globalization;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Independent, no-adapter Mode 06 physical evidence replay. Every source
/// byte is checked against the same exact support-page and test decoders;
/// caller-provided classifications are never trusted as an ECU verdict.
/// </summary>
internal static class ObdJ1979Mode06PhysicalReview
{
    internal const string Command="--verify-j1979-mode06-report";
    internal const string InventoryCommand="--verify-j1979-mode06-inventory";
    internal const string ExtractCommand="--extract-j1979-mode06-campaign-mid";
    internal const string CampaignCommand="--verify-j1979-mode06-campaign";
    internal const string Schema="camarodiag-j1979-mode06-review-v1";

    private static InvalidDataException Invalid(string reason)=>
        new("SAE J1979 Mode 06 physical review: "+reason);

    private static void Strict(JsonElement value)
    {
        if(value.ValueKind==JsonValueKind.Object)
        {
            var seen=new HashSet<string>(StringComparer.Ordinal);
            foreach(var property in value.EnumerateObject())
            {
                if(!seen.Add(property.Name))
                    throw Invalid("duplicate source field: "+property.Name);
                Strict(property.Value);
            }
        }
        else if(value.ValueKind==JsonValueKind.Array)
            foreach(var element in value.EnumerateArray())Strict(element);
    }

    // Compare recursively with a freshly decoded canonical report, not just
    // its declared summary. Refuse unknown fields, wrong number types,
    // forged scaled values or silently changed physical addresses.
    private static void Match(JsonElement actual,JsonElement expected,bool engineering=false)
    {
        if(actual.ValueKind!=expected.ValueKind)
            throw Invalid("source field type differs from independent replay");
        switch(expected.ValueKind)
        {
            case JsonValueKind.Object:
            {
                var fields=expected.EnumerateObject().ToArray();
                if(actual.EnumerateObject().Count()!=fields.Length)
                    throw Invalid("source has missing or unrecognized fields");
                foreach(var field in fields)
                {
                    if(!actual.TryGetProperty(field.Name,out var value))
                        throw Invalid("required source field missing: "+field.Name);
                    Match(value,field.Value,engineering || field.Name=="scaled");
                }
                break;
            }
            case JsonValueKind.Array:
            {
                if(actual.GetArrayLength()!=expected.GetArrayLength())
                    throw Invalid("source record count differs from raw reply");
                for(var i=0;i<expected.GetArrayLength();i++)
                    Match(actual[i],expected[i],engineering);
                break;
            }
            case JsonValueKind.String:
                if(actual.GetString()!=expected.GetString())
                    throw Invalid("source label differs from decoded application bytes");
                break;
            case JsonValueKind.Number:
                // Linux C++ and Windows .NET can emit different shortest
                // decimal representations of the same IEEE-754 scaled value.
                // Encoded integers, CAN IDs, MID and byte offsets remain exact.
                if(engineering
                    ? actual.GetDouble()!=expected.GetDouble()
                    : actual.GetRawText()!=expected.GetRawText())
                    throw Invalid("noncanonical or altered numeric source field");
                break;
            case JsonValueKind.True:
            case JsonValueKind.False:
            case JsonValueKind.Null:
                break;
            default:throw Invalid("unsupported JSON value type");
        }
    }

    internal static byte[] Review(ReadOnlySpan<byte> source)
    {
        if(source.Length<2||source.Length>ObdJ1979Mode06Physical.MaximumReportBytes)
            throw Invalid("source evidence exceeds bounded 256 KiB");
        try
        {
            using var document=JsonDocument.Parse(source.ToArray(),
                new JsonDocumentOptions {MaxDepth=16,AllowTrailingCommas=false,
                    CommentHandling=JsonCommentHandling.Disallow});
            var original=document.RootElement;
            Strict(original);
            if(original.ValueKind!=JsonValueKind.Object ||
               original.GetProperty("schema").GetString() is not (ObdJ1979Mode06Physical.Schema or ObdJ1979Mode06Physical.InventorySchema) ||
               original.GetProperty("source").GetString() is not
                   ("J2534_PHYSICAL_CAN_LINK" or "SOCKETCAN_PHYSICAL_LINK" or
                    "ELM327_PHYSICAL_CAN_LINK"))
                throw Invalid("physical Mode 06 acquisition schema or provenance");
            var pages=original.GetProperty("availability");
            if(pages.ValueKind!=JsonValueKind.Array ||
               pages.GetArrayLength() is <1 or >8)
                throw Invalid("invalid physical support-page count");

            var exchanges=new List<ObdJ1979Mode06Physical.Exchange>();
            var inventory=new List<byte>();
            foreach(var entry in pages.EnumerateArray())
            {
                var baseMid=entry.GetProperty("base_mid").GetByte();
                var tx=entry.GetProperty("request_hex").GetString() ?? "";
                var rx=entry.GetProperty("response_hex").GetString() ?? "";
                var page=ObdJ1979Mode06.DecodeAvailability(
                    Convert.FromHexString(tx),Convert.FromHexString(rx));
                if(baseMid!=page.BaseId || tx!=Convert.ToHexString(
                    Convert.FromHexString(tx)) || rx!=Convert.ToHexString(
                    Convert.FromHexString(rx)))
                    throw Invalid("noncanonical support-page source");
                exchanges.Add(new(baseMid,tx,rx));
                inventory.AddRange(page.MonitorIds);
            }
            var supported=inventory.Distinct().Order().ToArray();
            var isInventory=original.GetProperty("schema").GetString()==ObdJ1979Mode06Physical.InventorySchema;
            var mid=isInventory?(byte)0:original.GetProperty("selected_mid").GetByte();
            var request=isInventory?"":original.GetProperty("request_hex").GetString() ?? "";
            var response=isInventory?"":original.GetProperty("response_hex").GetString() ?? "";
            IReadOnlyList<ObdJ1979Mode06.Test> tests=isInventory?Array.Empty<ObdJ1979Mode06.Test>():
                ObdJ1979Mode06.DecodeSelectedTests(Convert.FromHexString(request),Convert.FromHexString(response));
            var capture=new ObdJ1979Mode06Physical.Capture(
                Array.AsReadOnly(exchanges.ToArray()),
                Array.AsReadOnly(supported),mid,request,response,tests);
            var settings=new IsoTpCanFdSession.Settings(
                original.GetProperty("ecu_tx_can_id").GetUInt32(),
                original.GetProperty("ecu_rx_can_id").GetUInt32(),8,false);
            var baud=original.GetProperty("requested_baud").GetUInt32();
            var adapter=original.GetProperty("adapter").GetString() ?? "";
            var sourceClass=original.GetProperty("source").GetString()!;
            if(sourceClass=="ELM327_PHYSICAL_CAN_LINK" && adapter.StartsWith("ELM327:profile=",StringComparison.Ordinal))
            {
                var profile=adapter["ELM327:profile=".Length..];
                if(profile is not ("6" or "7" or "8" or "9") ||
                    baud!=(profile is "6" or "7"?500000u:250000u) ||
                    (settings.TxId>0x7ff)!=(profile is "7" or "9"))
                    throw Invalid("ELM profile contradicts bitrate or addressing");
            }
            var rederived=ObdJ1979Mode06Physical.Encode(
                capture,settings,baud,adapter,sourceClass);
            using var canonical=JsonDocument.Parse(rederived);
            Match(original,canonical.RootElement);
            if(isInventory)
                return JsonSerializer.SerializeToUtf8Bytes(new{
                    schema="camarodiag-j1979-mode06-availability-review-v1",
                    result="CONSISTENT_OFFLINE",source_sha256=Convert.ToHexString(SHA256.HashData(source)).ToLowerInvariant(),
                    supported_mids=supported.Select(x=>(int)x).ToArray(),page_count=exchanges.Count,
                    ecu_tx_can_id=settings.TxId,ecu_rx_can_id=settings.RxId,authenticity_verified=false,
                    physical_vehicle_verified=false,ecu_identity_verified=false,monitor_verdict=(string?)null,
                    permits_programming=false
                });
            var proof=new {
                schema=Schema,protocol="SAE-J1979",
                source_schema=ObdJ1979Mode06Physical.Schema,
                source_sha256=Convert.ToHexString(SHA256.HashData(source)),
                result="CONSISTENT_OFFLINE",
                selected_mid=(int)mid,availability_pages=pages.GetArrayLength(),
                record_count=tests.Count,ecu_tx_can_id=settings.TxId,
                ecu_rx_can_id=settings.RxId,
                physical_vehicle_verified=false,ecu_identity_verified=false,
                authenticity_verified=false,monitor_verdict=(string?)null,
                permits_programming=false
            };
            return JsonSerializer.SerializeToUtf8Bytes(proof);
        }
        catch(JsonException error){throw new InvalidDataException("Invalid Mode 06 source JSON",error);}
        catch(InvalidOperationException error){throw new InvalidDataException("Invalid Mode 06 source field type",error);}
        catch(KeyNotFoundException error){throw new InvalidDataException("Missing Mode 06 source field",error);}
        catch(ArgumentException error){throw new InvalidDataException("Invalid physical Mode 06 source fields",error);}
        catch(FormatException error){throw new InvalidDataException("Mode 06 nonhexadecimal source frames",error);}
        catch(OverflowException error){throw new InvalidDataException("Mode 06 source numeric field overflow",error);}
    }

    internal static byte[] ReviewCampaign(ReadOnlySpan<byte> source)
    {
        if(source.Length<2||source.Length>ObdJ1979Mode06Physical.MaximumCampaignBytes)
            throw Invalid("campaign size limit");
        try{
            using var document=JsonDocument.Parse(source.ToArray(),new JsonDocumentOptions{MaxDepth=16});
            var root=document.RootElement;Strict(root);
            if(root.GetProperty("schema").GetString()!=ObdJ1979Mode06Physical.CampaignSchema||
                root.GetProperty("result").GetString()!="OBSERVED_ALL_ADVERTISED_MONITORS")
                throw Invalid("campaign schema");
            var inventory=JsonNode.Parse(source)!.AsObject();
            inventory.Remove("monitor_count");inventory.Remove("record_count");inventory.Remove("observations");
            inventory["schema"]=ObdJ1979Mode06Physical.InventorySchema;
            inventory["result"]="OBSERVED_SUPPORT_PAGES";
            _=Review(JsonSerializer.SerializeToUtf8Bytes(inventory));
            var pages=root.GetProperty("availability").EnumerateArray().Select(page=>
                new ObdJ1979Mode06Physical.Exchange(page.GetProperty("base_mid").GetByte(),
                    page.GetProperty("request_hex").GetString()!,page.GetProperty("response_hex").GetString()!)).ToArray();
            var mids=root.GetProperty("supported_mids").EnumerateArray().Select(x=>x.GetByte()).ToArray();
            var capture=new ObdJ1979Mode06Physical.Capture(pages,mids,0,"","",Array.Empty<ObdJ1979Mode06.Test>());
            var targets=mids.Where(x=>x%32!=0).ToArray();
            var observations=root.GetProperty("observations");
            if(targets.Length>248||observations.GetArrayLength()!=targets.Length)
                throw Invalid("campaign does not cover all advertised test MIDs");
            var decoded=new List<ObdJ1979Mode06Physical.Capture>();
            for(var i=0;i<targets.Length;i++)
            {
                var row=observations[i];
                var request=row.GetProperty("request_hex").GetString()!;
                var response=row.GetProperty("response_hex").GetString()!;
                if(response.Length>8190||request.Length!=4||row.GetProperty("mid").GetByte()!=targets[i])
                    throw Invalid("campaign observation bounds or order");
                var tests=ObdJ1979Mode06.DecodeSelectedTests(Convert.FromHexString(request),Convert.FromHexString(response));
                decoded.Add(capture with {Mid=targets[i],RequestHex=request,ResponseHex=response,Tests=tests});
            }
            var settings=new IsoTpCanFdSession.Settings(root.GetProperty("ecu_tx_can_id").GetUInt32(),
                root.GetProperty("ecu_rx_can_id").GetUInt32(),8,false);
            var canonical=ObdJ1979Mode06Physical.EncodeCampaign(new(capture,decoded),settings,
                root.GetProperty("requested_baud").GetUInt32(),root.GetProperty("adapter").GetString()!,
                root.GetProperty("source").GetString()!);
            using var fresh=JsonDocument.Parse(canonical);Match(root,fresh.RootElement);
            return JsonSerializer.SerializeToUtf8Bytes(new{
                schema="camarodiag-j1979-mode06-campaign-review-v1",result="CONSISTENT_OFFLINE",
                source_sha256=Convert.ToHexString(SHA256.HashData(source)).ToLowerInvariant(),
                ecu_tx_can_id=settings.TxId,ecu_rx_can_id=settings.RxId,
                monitor_count=targets.Length,record_count=decoded.Sum(x=>x.Tests.Count),
                supported_mids=mids.Select(x=>(int)x).ToArray(),page_count=pages.Length,
                authenticity_verified=false,physical_vehicle_verified=false,ecu_identity_verified=false,
                monitor_verdict=(string?)null,permits_programming=false});
        }catch(Exception error) when(error is JsonException or InvalidOperationException or KeyNotFoundException
            or ArgumentException or FormatException or OverflowException)
        {throw new InvalidDataException("Invalid Mode 06 campaign source",error);}
    }

    // Reconstruct the selected report only after independent replay of the
    // entire campaign, including every other advertised monitor.
    internal static byte[] ExtractCampaignMid(ReadOnlySpan<byte> source,byte mid)
    {
        if(mid==0||mid%32==0)throw Invalid("selected MID is an availability page");
        _=ReviewCampaign(source);
        using var doc=JsonDocument.Parse(source.ToArray());
        var root=doc.RootElement;
        var row=root.GetProperty("observations").EnumerateArray()
            .SingleOrDefault(x=>x.GetProperty("mid").GetByte()==mid);
        if(row.ValueKind!=JsonValueKind.Object)throw Invalid("selected MID absent from campaign");
        var request=row.GetProperty("request_hex").GetString()!;
        var response=row.GetProperty("response_hex").GetString()!;
        var pages=root.GetProperty("availability").EnumerateArray().Select(p=>
            new ObdJ1979Mode06Physical.Exchange(p.GetProperty("base_mid").GetByte(),
                p.GetProperty("request_hex").GetString()!,p.GetProperty("response_hex").GetString()!)).ToArray();
        var mids=root.GetProperty("supported_mids").EnumerateArray().Select(x=>x.GetByte()).ToArray();
        var tests=ObdJ1979Mode06.DecodeSelectedTests(Convert.FromHexString(request),Convert.FromHexString(response));
        var capture=new ObdJ1979Mode06Physical.Capture(pages,mids,mid,request,response,tests);
        var settings=new IsoTpCanFdSession.Settings(root.GetProperty("ecu_tx_can_id").GetUInt32(),
            root.GetProperty("ecu_rx_can_id").GetUInt32(),8,false);
        var extracted=ObdJ1979Mode06Physical.Encode(capture,settings,root.GetProperty("requested_baud").GetUInt32(),
            root.GetProperty("adapter").GetString()!,root.GetProperty("source").GetString()!);
        _=Review(extracted);
        return extracted;
    }

    internal static byte[] ReviewAny(byte[] source)
    {
        if(source.Length<2||source.Length>ObdJ1979Mode06Physical.MaximumCampaignBytes)throw Invalid("report size limit");
        try{
            using var doc=JsonDocument.Parse(source,new JsonDocumentOptions{MaxDepth=16});
            return doc.RootElement.GetProperty("schema").GetString()==ObdJ1979Mode06Physical.CampaignSchema
                ?ReviewCampaign(source):Review(source);
        }catch(Exception error) when(error is JsonException or InvalidOperationException or KeyNotFoundException)
        {throw new InvalidDataException("Invalid Mode 06 report schema",error);}
    }

    internal static int Run(string[] args)
    {
        try
        {
            if(args.Length>0&&args[0].Equals(ExtractCommand,StringComparison.OrdinalIgnoreCase))
            {
                if(args.Length!=4||args[2].Length!=2||
                    !byte.TryParse(args[2],NumberStyles.HexNumber,CultureInfo.InvariantCulture,out var mid))
                    throw new ArgumentException("Usage: --extract-j1979-mode06-campaign-mid SOURCE.json MID NEW.json");
                var raw=ObdJ1979BoundedEvidenceFile.Read(args[1],ObdJ1979Mode06Physical.MaximumCampaignBytes);
                var selected=ExtractCampaignMid(raw,mid);
                if(!raw.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(args[1],ObdJ1979Mode06Physical.MaximumCampaignBytes)))
                    throw Invalid("campaign changed during extraction");
                ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[3],selected,ObdJ1979Mode06Physical.MaximumReportBytes);
                return 0;
            }
            if(args.Length!=3 ||
               (!args[0].Equals(Command,StringComparison.OrdinalIgnoreCase) &&
                !args[0].Equals(InventoryCommand,StringComparison.OrdinalIgnoreCase) &&
                !args[0].Equals(CampaignCommand,StringComparison.OrdinalIgnoreCase)) ||
               string.IsNullOrWhiteSpace(args[1]) ||
               string.IsNullOrWhiteSpace(args[2]))
                throw new ArgumentException("Usage: --verify-j1979-mode06-report SOURCE.json NEW_REVIEW.json");
            var campaign=args[0].Equals(CampaignCommand,StringComparison.OrdinalIgnoreCase);
            var limit=campaign?ObdJ1979Mode06Physical.MaximumCampaignBytes:ObdJ1979Mode06Physical.MaximumReportBytes;
            var bytes=ObdJ1979BoundedEvidenceFile.Read(args[1],limit);
            var result=campaign?ReviewCampaign(bytes):Review(bytes);
            using var reviewed=JsonDocument.Parse(result);
            var expected=campaign?"camarodiag-j1979-mode06-campaign-review-v1":args[0].Equals(InventoryCommand,StringComparison.OrdinalIgnoreCase)
                ?"camarodiag-j1979-mode06-availability-review-v1":Schema;
            if(reviewed.RootElement.GetProperty("schema").GetString()!=expected)
                throw Invalid("review command does not match source report kind");
            if(!bytes.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(args[1],limit)))
                throw Invalid("source changed during review");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[2],result);
            return 0;
        }
        catch(Exception error) when(error is ArgumentException or IOException or
            InvalidDataException or UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine("Mode 06 physical review: "+error.Message);
            return 2;
        }
    }
}
