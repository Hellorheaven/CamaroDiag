using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Offline independent replay of one physical ECU's SAE J1979 Mode 01 or 02
/// supported PID report. No adapter enumeration, ELM commands or ECU TX.
/// This is a structural evidence check, never ECU authentication.
/// </summary>
internal static class ObdJ1979PidEvidenceReview
{
    internal const string Command="--verify-j1979-pids-report";
    internal const string Mode08Command="--verify-j1979-mode08-inventory";
    internal const string Mode08Schema="camarodiag-j1979-mode08-availability-review-v1";
    internal const string Schema="camarodiag-j1979-pid-evidence-review-v1";
    private const int MaxBytes=64*1024;

    private static InvalidDataException Bad(string text) =>
        new("Invalid SAE J1979 PID availability evidence: "+text);

    private static void Exactly(JsonElement element,params string[] keys)
    {
        if(element.ValueKind!=JsonValueKind.Object)
            throw Bad("expected object");
        var missing=new HashSet<string>(keys,StringComparer.Ordinal);
        foreach(var property in element.EnumerateObject())
            if(!missing.Remove(property.Name))
                throw Bad("unknown or duplicate field: "+property.Name);
        if(missing.Count>0)throw Bad("missing required field");
    }

    private static void NoDuplicates(JsonElement value)
    {
        if(value.ValueKind==JsonValueKind.Object)
        {
            var keys=new HashSet<string>(StringComparer.Ordinal);
            foreach(var property in value.EnumerateObject())
            {
                if(!keys.Add(property.Name))throw Bad("duplicate JSON field");
                NoDuplicates(property.Value);
            }
        }
        else if(value.ValueKind==JsonValueKind.Array)
        {
            foreach(var item in value.EnumerateArray())NoDuplicates(item);
        }
    }

    internal static byte[] Review(ReadOnlySpan<byte> input)
    {
        if(input.Length is <2 or >MaxBytes)
            throw Bad("source exceeds the maximum supported size");
        try
        {
            using var document=JsonDocument.Parse(input.ToArray(),new JsonDocumentOptions{
                MaxDepth=16,AllowTrailingCommas=false,
                CommentHandling=JsonCommentHandling.Disallow
            });
            var root=document.RootElement;
            NoDuplicates(root);
            var mode08=root.GetProperty("schema").GetString()==ObdJ1979PidEvidenceReport.Mode08Schema;
            var listKey=mode08?"supported_tests":"supported_pids";
            Exactly(root,"schema","protocol","transport","adapter",
                "requested_baud","ecu_tx_can_id","ecu_rx_can_id",
                "source","result","mode","freeze_frame","page_count",
                listKey,"exchanges","vin_observed",
                "physical_vehicle_verified","ecu_identity_verified",
                "permits_programming","writes_executed");

            if(root.GetProperty("schema").GetString()!=(mode08?ObdJ1979PidEvidenceReport.Mode08Schema:ObdJ1979PidEvidenceReport.Schema) ||
                root.GetProperty("protocol").GetString()!="SAE-J1979" ||
                root.GetProperty("transport").GetString()!="ISO-15765-4-CLASSIC-CAN" ||
                root.GetProperty("source").GetString() is not ("J2534_PHYSICAL_CAN_LINK" or "SOCKETCAN_PHYSICAL_LINK" or "ELM327_PHYSICAL_CAN_LINK") ||
                root.GetProperty("result").GetString()!="OBSERVED_SUPPORT_PAGES" ||
                root.GetProperty("vin_observed").ValueKind!=JsonValueKind.Null ||
                root.GetProperty("physical_vehicle_verified").GetBoolean() ||
                root.GetProperty("ecu_identity_verified").GetBoolean() ||
                root.GetProperty("permits_programming").GetBoolean() ||
                root.GetProperty("writes_executed").GetBoolean())
                throw Bad("source, schema or unsupported qualification claim");

            var adapter=root.GetProperty("adapter").GetString();
            var baud=root.GetProperty("requested_baud").GetUInt32();
            var tx=root.GetProperty("ecu_tx_can_id").GetUInt32();
            var rx=root.GetProperty("ecu_rx_can_id").GetUInt32();
            if(string.IsNullOrWhiteSpace(adapter)||adapter.Length>256 ||
                baud is not (250000 or 500000) ||
                !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(tx,rx))
                throw Bad("nonphysical ECU scope or CAN bitrate");

            var source=root.GetProperty("source").GetString();
            if(source=="SOCKETCAN_PHYSICAL_LINK" &&
                (!adapter.StartsWith("SocketCAN:",StringComparison.Ordinal) ||
                 adapter.Length is <11 or >25 ||
                 adapter[10..].Any(c=>!(char.IsAsciiLetterOrDigit(c)||c=='_'||c=='-'||c=='.'))))
                throw Bad("invalid SocketCAN interface attribution");
            if(source=="ELM327_PHYSICAL_CAN_LINK" &&
                adapter.StartsWith("ELM327:profile=",StringComparison.Ordinal))
            {
                var profile=adapter["ELM327:profile=".Length..];
                if(profile is not ("6" or "7" or "8" or "9") ||
                    baud!=(profile is "6" or "7"?500000u:250000u) ||
                    (tx>0x7ff)!=(profile is "7" or "9"))
                    throw Bad("ELM profile contradicts physical CAN scope");
            }
            var number=root.GetProperty("mode").GetInt32();
            if(mode08?number!=8:number is not (1 or 2))throw Bad("unsupported PID availability mode");
            var mode=(byte)number;
            var selector=root.GetProperty("freeze_frame");
            if(mode!=2&&selector.ValueKind!=JsonValueKind.Null)
                throw Bad("Mode 01 cannot include a freeze frame");
            var freezeFrame=mode==2?
                checked((byte)selector.GetInt32()):(byte)0;

            var count=root.GetProperty("page_count").GetInt32();
            var exchangeList=root.GetProperty("exchanges");
            var pids=root.GetProperty(listKey);
            if(count is <1 or >8 || exchangeList.ValueKind!=JsonValueKind.Array ||
                pids.ValueKind!=JsonValueKind.Array ||
                exchangeList.GetArrayLength()!=count || pids.GetArrayLength()>256)
                throw Bad("unbounded or inconsistent page inventory");

            var rebuilt=new List<byte>(256);
            for(var index=0;index<count;index++)
            {
                var entry=exchangeList[index];
                Exactly(entry,"page_base","request_hex","response_hex");
                var basePid=checked((byte)(index*32));
                var request=ObdJ1979PidSupport.BuildRequest(mode,basePid,freezeFrame);
                var expected=Convert.ToHexString(request);
                var actual=entry.GetProperty("request_hex").GetString();
                var responseHex=entry.GetProperty("response_hex").GetString();
                if(entry.GetProperty("page_base").GetInt32()!=basePid ||
                    actual!=expected || responseHex is null ||
                    responseHex.Length!=(mode==2?14:12) ||
                    !ObdJ1979VehicleInfoDiscoveryReport.CanonicalUpperHex(responseHex))
                    throw Bad("inconsistent page request or response encoding");
                var reply=Convert.FromHexString(responseHex);
                var page=ObdJ1979PidSupport.Decode(request,reply);
                if(index+1<count&&!page.HasNextPage ||
                    index+1==count&&page.HasNextPage&&index<7)
                    throw Bad("missing or invented continuation");
                rebuilt.AddRange(page.SupportedPids);
            }
            var listed=mode08?rebuilt.Where(id=>id%32!=0).ToArray():rebuilt.ToArray();
            if(listed.Length!=pids.GetArrayLength())throw Bad("supported identifier count");
            for(var index=0;index<listed.Length;index++)
                if(pids[index].GetInt32()!=listed[index])
                    throw Bad("supported PID list is not derived from raw ECU responses");

            var node=JsonSerializer.SerializeToNode(new{
                schema=mode08?Mode08Schema:Schema,
                protocol="SAE-J1979",
                source_schema=mode08?ObdJ1979PidEvidenceReport.Mode08Schema:ObdJ1979PidEvidenceReport.Schema,
                source_sha256=Convert.ToHexString(SHA256.HashData(input)),
                result="CONSISTENT_OFFLINE",
                mode=number,
                freeze_frame=mode==2?(int?)freezeFrame:null,
                page_count=count,
                supported_pids=listed.Select(pid=>(int)pid).ToArray(),
                physical_vehicle_verified=false,
                ecu_identity_verified=false,
                permits_programming=false,
                authenticity_verified=false
            })!.AsObject();
            if(mode08)
            {
                node.Remove("supported_pids");
                node["supported_tests"]=JsonSerializer.SerializeToNode(listed.Select(id=>(int)id).ToArray());
            }
            return JsonSerializer.SerializeToUtf8Bytes(node);
        }
        catch(JsonException error){throw new InvalidDataException("Invalid J1979 PID JSON",error);}
        catch(InvalidOperationException error){throw new InvalidDataException("Invalid J1979 PID JSON data",error);}
        catch(KeyNotFoundException error){throw new InvalidDataException("Missing J1979 PID source fields",error);}
        catch(OverflowException error){throw new InvalidDataException("J1979 PID selector out of range",error);}
        catch(FormatException error){throw new InvalidDataException("J1979 PID response hex malformed",error);}
    }

    internal static int Run(string[] args)
    {
        try
        {
            if(args.Length!=3 || !(args[0].Equals(Command,StringComparison.OrdinalIgnoreCase)||
                    args[0].Equals(Mode08Command,StringComparison.OrdinalIgnoreCase)) ||
                string.IsNullOrWhiteSpace(args[1]) || string.IsNullOrWhiteSpace(args[2]))
                throw new ArgumentException("Expected source PID report and new offline review JSON destination.");
            var source=ObdJ1979BoundedEvidenceFile.Read(args[1],MaxBytes);
            var proof=Review(source);
            using var parsed=JsonDocument.Parse(proof);
            if((parsed.RootElement.GetProperty("schema").GetString()==Mode08Schema)!=
                args[0].Equals(Mode08Command,StringComparison.OrdinalIgnoreCase))
                throw Bad("review command does not match source inventory mode");
            if(!source.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(args[1],MaxBytes)))
                throw Bad("source changed during review");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[2],proof);
            return 0;
        }
        catch(Exception error) when(error is ArgumentException or InvalidDataException or
            IOException or UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine("SAE J1979 PID offline review: "+error.Message);
            return 2;
        }
    }
}
