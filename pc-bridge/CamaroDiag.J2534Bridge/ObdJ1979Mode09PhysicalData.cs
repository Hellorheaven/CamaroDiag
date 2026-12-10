using System.Buffers.Binary;
using System.Diagnostics;
using System.Globalization;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Single physical classic CAN ECU, explicitly selected Mode 09 InfoType.
/// Discover the ECU's own support pages before sending one read request;
/// never broadcast, infer a supported type or issue programming commands.
/// </summary>
internal static class ObdJ1979Mode09PhysicalData
{
    internal const string Command = "--j1979-mode09-read";
    internal const string CampaignCommand="--j1979-mode09-campaign";
    internal const string CampaignSchema="camarodiag-j1979-mode09-campaign-can-v1";
    internal const string CampaignSchemaV2="camarodiag-j1979-mode09-campaign-can-v2";
    internal const string CampaignSchemaV3="camarodiag-j1979-mode09-campaign-can-v3";
    internal const string CampaignSchemaV4="camarodiag-j1979-mode09-campaign-can-v4";
    // The v1 campaign catalogue is frozen for independent replay.
    internal static bool Implemented(int type)=>type is 2 or 4 or 6 or 8 or 10 or 11 or 13 or 15;
    // Freeze v2/v3 campaign membership; new individual reads must not invalidate prior evidence.
    internal static bool ImplementedCampaign(int type)=>Implemented(type)||type is 0x10 or 0x11 or 0x12;
    internal static bool ImplementedRead(int type)=>ImplementedCampaign(type)||type==0x14;
    internal const string Schema = "camarodiag-j1979-mode09-read-can-v1";
    internal sealed record Options(
        StandardProtocolCli.J1979Mode09DiscoveryOptions Discovery,
        byte InfoType,bool All=false);
    internal sealed record Capture(
        ObdJ1979VehicleInfoDiscovery.Discovery Availability,
        ObdJ1979Mode09DataCli.Inspection Data);

    internal sealed record Campaign(ObdJ1979VehicleInfoDiscovery.Discovery Availability,
        IReadOnlyList<ObdJ1979Mode09DataCli.Inspection> Observations);

    internal static Options Parse(string[] args)
    {
        var all=args.Length>0&&args[0].Equals(CampaignCommand,StringComparison.OrdinalIgnoreCase);
        if (args.Length < 13 ||
            (!all&&!args[0].Equals(Command, StringComparison.OrdinalIgnoreCase)))
            throw new ArgumentException("Expected dedicated read-only Mode 09 data command.");
        var forwarded = new List<string> {StandardProtocolCli.J1979Mode09DiscoveryCommand};
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        byte? infoType = null;
        var confirmed=false;
        for (var index = 1; index < args.Length; index += 2)
        {
            if (index + 1 >= args.Length || !seen.Add(args[index]) ||
                !args[index].StartsWith("--", StringComparison.Ordinal) ||
                args[index + 1].StartsWith("--", StringComparison.Ordinal))
                throw new ArgumentException("Duplicate or invalid Mode 09 physical read option.");
            if(all&&args[index].Equals("--confirm-physical-channel",StringComparison.OrdinalIgnoreCase))
            {
                if(args[index+1]!="yes")throw new ArgumentException("Campaign requires explicit physical consent.");
                confirmed=true;
            }
            else if (args[index].Equals("--info-type", StringComparison.OrdinalIgnoreCase))
            {
                if (all||args[index + 1].Length != 2 ||
                    !byte.TryParse(args[index + 1], NumberStyles.HexNumber,
                        CultureInfo.InvariantCulture, out var value) ||
                    !ImplementedRead(value))
                    throw new ArgumentException("Implemented InfoTypes: 02, 04, 06, 08, 0A, 0B, 0D, 0F, 10, 11, 12, 14.");
                infoType = value;
            }
            else
            {
                forwarded.Add(args[index]);
                forwarded.Add(args[index + 1]);
            }
        }
        var discovery = StandardProtocolCli.ParseJ1979Mode09Discovery(forwarded.ToArray());
        if (discovery.OutputJson is null||(!all&&infoType is null)||
            (all&&(!confirmed||discovery.Link.TimeoutMs is <100 or >30000)))
            throw new ArgumentException("Selected InfoType or confirmed campaign and new JSON output required.");
        return new(discovery, infoType.GetValueOrDefault(),all);
    }

    internal static async Task<Capture> ReadAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,byte infoType,TimeSpan budget,CancellationToken token)
    {
        if(!ImplementedRead(infoType))throw new ArgumentException("Unsupported Mode 09 data read.",nameof(infoType));
        var capture=await AcquireAsync(link,settings,infoType,budget,token);
        return new(capture.Availability,capture.Observations.Single());
    }

    internal static Task<Campaign> CampaignAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,TimeSpan budget,CancellationToken token)
    {
        if(budget<TimeSpan.FromMilliseconds(100)||budget>TimeSpan.FromSeconds(30))
            throw new ArgumentOutOfRangeException(nameof(budget));
        return AcquireAsync(link,settings,null,budget,token);
    }

    private static async Task<Campaign> AcquireAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,byte? selected,TimeSpan budget,CancellationToken token)
    {
        ArgumentNullException.ThrowIfNull(link);
        if(budget<=TimeSpan.Zero)throw new ArgumentOutOfRangeException(nameof(budget));
        settings.Validate();
        if(settings.CanFd||settings.TxFrameLength!=8||settings.TxAddress.HasValue||
            settings.RxAddress.HasValue||settings.MixedAddressing||
            !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(settings.TxId,settings.RxId))
            throw new ArgumentException("Mode 09 read requires one physical classic CAN ECU pair.");
        var watch=Stopwatch.StartNew();
        var available=await ObdJ1979VehicleInfoDiscovery.DiscoverAsync(link,settings,budget,token);
        token.ThrowIfCancellationRequested();
        if(selected.HasValue&&!available.SupportedInfoTypes.Contains(selected.Value))
            throw new InvalidDataException("Selected ECU did not advertise this Mode 09 InfoType.");
        var targets=selected.HasValue?new[]{selected.Value}:
            available.SupportedInfoTypes.Where(x=>ImplementedRead(x)).ToArray();
        var observations=new List<ObdJ1979Mode09DataCli.Inspection>(targets.Length);
        foreach(var type in targets)
        {
            token.ThrowIfCancellationRequested();
            var totalRemaining=budget-watch.Elapsed;
            if(totalRemaining<=TimeSpan.Zero)throw new TimeoutException("Mode 09 data budget exhausted.");
            var limit=totalRemaining<TimeSpan.FromMilliseconds(2500)?totalRemaining:TimeSpan.FromMilliseconds(2500);
            var exchangeWatch=Stopwatch.StartNew();
            TimeSpan Remaining(){
                var total=budget-watch.Elapsed;
                var exchange=limit-exchangeWatch.Elapsed;
                return total<exchange?total:exchange;
            }
            var request=new byte[]{9,type};
            await IsoTpCanFdSession.SendAsync(link,settings,request,Remaining(),token);
            token.ThrowIfCancellationRequested();
            if(Remaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 09 data TX.");
            var response=await ObdJ1979PendingResponse.ReceiveFinalAsync(link,settings,9,Remaining,token);
            token.ThrowIfCancellationRequested();
            if(Remaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 09 data RX.");
            if(response.Length is <3 or >4095)throw new InvalidDataException("Unbounded Mode 09 reply.");
            var tx=Convert.ToHexString(request);
            var rx=Convert.ToHexString(response);
            // Campaigns retain correlated terminal refusals, without repeating
            // the request. Individual positive-only reports remain unchanged.
            var parsed=!selected.HasValue&&ObdJ1979Mode09DataCli.TryDecodeRefusal(tx,rx,out var refused)
                ?refused:ObdJ1979Mode09DataCli.DecodeLive(tx,rx);
            if(parsed.InfoType!=type)throw new InvalidDataException("Mode 09 reply type mismatch.");
            observations.Add(parsed);
        }
        token.ThrowIfCancellationRequested();
        if(watch.Elapsed>=budget)throw new TimeoutException("Mode 09 campaign expired.");
        return new(available,Array.AsReadOnly(observations.ToArray()));
    }

    internal static byte[] EncodeCampaign(Campaign capture,IsoTpCanFdSession.Settings settings,uint baud,string adapter)
    {
        var root=JsonNode.Parse(ObdJ1979VehicleInfoDiscoveryReport.Encode(capture.Availability,settings,baud,adapter))!.AsObject();
        var rows=new JsonArray();var unknown=new JsonArray();var index=0;var refusedCount=0;
        foreach(var type in capture.Availability.SupportedInfoTypes)
        {
            if(type%32==0)continue;
            if(!ImplementedRead(type)){unknown.Add((int)type);continue;}
            if(index>=capture.Observations.Count)throw new InvalidDataException("Missing Mode 09 type.");
            var row=capture.Observations[index++];
            var refused=ObdJ1979Mode09DataCli.TryDecodeRefusal(row.RequestHex,row.ResponseHex,out var negative);
            var decoded=refused?negative:ObdJ1979Mode09DataCli.DecodeLive(row.RequestHex,row.ResponseHex);
            if(refused)refusedCount++;
            if(row.InfoType!=type||decoded.InfoType!=type||row.RequestHex!=decoded.RequestHex||
                row.ResponseHex!=decoded.ResponseHex||!row.Values.SequenceEqual(decoded.Values))
                throw new InvalidDataException("Mode 09 campaign observation differs from raw bytes or order.");
            rows.Add(new JsonObject{["info_type"]=(int)type,["request_hex"]=row.RequestHex,
                ["response_hex"]=row.ResponseHex,["values"]=JsonSerializer.SerializeToNode(decoded.Values)});
        }
        if(index!=capture.Observations.Count)throw new InvalidDataException("Extra Mode 09 observation.");
        root["schema"]=capture.Availability.SupportedInfoTypes.Contains((byte)0x14)?CampaignSchemaV4:
            refusedCount>0?CampaignSchemaV3:
            capture.Availability.SupportedInfoTypes.Any(x=>ImplementedCampaign(x)&&!Implemented(x))?CampaignSchemaV2:CampaignSchema;
        root["result"]=refusedCount>0?"PARTIAL_INFO_TYPES":"OBSERVED_IMPLEMENTED_INFO_TYPES";
        root["observed_count"]=rows.Count-refusedCount;root["observations"]=rows;root["unimplemented_info_types"]=unknown;
        var bytes=JsonSerializer.SerializeToUtf8Bytes(root);
        if(bytes.Length>64*1024)throw new InvalidDataException("Mode 09 campaign size limit.");
        return bytes;
    }

    internal static byte[] Encode(Capture capture,
        IsoTpCanFdSession.Settings settings, uint baud, string adapter)
    {
        ArgumentNullException.ThrowIfNull(capture);
        var canonical = ObdJ1979Mode09DataCli.DecodeLive(
            capture.Data.RequestHex, capture.Data.ResponseHex);
        if (capture.Data.InfoType != canonical.InfoType ||
            capture.Data.RequestHex != canonical.RequestHex ||
            capture.Data.ResponseHex != canonical.ResponseHex ||
            !capture.Data.Values.SequenceEqual(canonical.Values) ||
            !capture.Availability.SupportedInfoTypes.Contains(canonical.InfoType))
            throw new InvalidDataException("Data record is not supported by the selected ECU.");

        var support = ObdJ1979VehicleInfoDiscoveryReport.Encode(
            capture.Availability, settings, baud, adapter);
        using var supportDocument = JsonDocument.Parse(support);
        var evidence = new
        {
            schema = Schema,
            protocol = "SAE-J1979",
            transport = "ISO-15765-4-CLASSIC-CAN",
            source = "J2534_PHYSICAL_CAN_LINK",
            adapter,
            requested_baud = baud,
            ecu_tx_can_id = settings.TxId,
            ecu_rx_can_id = settings.RxId,
            result = "OBSERVED_INFO_TYPE",
            info_type = (int)canonical.InfoType,
            request_hex = canonical.RequestHex,
            response_hex = canonical.ResponseHex,
            values = canonical.Values.ToArray(),
            availability = supportDocument.RootElement.Clone(),
            vin_observed = (string?)null,
            physical_vehicle_verified = false,
            ecu_identity_verified = false,
            permits_programming = false,
            writes_executed = false
        };
        var bytes = JsonSerializer.SerializeToUtf8Bytes(evidence);
        if (bytes.Length > 64 * 1024)
            throw new InvalidDataException("Physical Mode 09 data evidence exceeds 64 KiB.");
        return bytes;
    }

    internal static async Task<int> RunAsync(string[] args)
    {
        try
        {
            var options = Parse(args);
            var linkOptions = options.Discovery.Link;
            var adapters = J2534Registry.Discover();
            if (linkOptions.AdapterIndex >= adapters.Count)
                throw new ArgumentOutOfRangeException(nameof(linkOptions.AdapterIndex));

            using var cancellation = new CancellationTokenSource();
            ConsoleCancelEventHandler handler = (_, eventArgs) =>
            {
                eventArgs.Cancel = true;
                cancellation.Cancel();
            };
            Console.CancelKeyPress += handler;
            try
            {
                using var driver = J2534StandardChannel.Connect(
                    adapters[linkOptions.AdapterIndex], J2534StandardChannel.Can,
                    linkOptions.Baud, linkOptions.Extended ? 0x100u : 0u);
                var mask = new byte[4];
                var pattern = new byte[4];
                BinaryPrimitives.WriteUInt32BigEndian(
                    mask, linkOptions.Extended ? 0x1FFF_FFFFu : 0x7FFu);
                BinaryPrimitives.WriteUInt32BigEndian(
                    pattern, linkOptions.Settings.RxId);
                driver.ConfigureFilter(mask, pattern);
                var link = new IsoTpJ2534RawCanLink(
                    driver, canFd: false, extendedId: linkOptions.Extended,
                    bitRateSwitch: false);
                if(options.All){
                    var all=await CampaignAsync(link,linkOptions.Settings,TimeSpan.FromMilliseconds(linkOptions.TimeoutMs),cancellation.Token);
                    var evidence=EncodeCampaign(all,linkOptions.Settings,linkOptions.Baud,adapters[linkOptions.AdapterIndex].DisplayName);
                    driver.RequireLocalClose();
                    _=ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(evidence);
                    cancellation.Token.ThrowIfCancellationRequested();
                    ObdJ1979VehicleInfoDiscoveryReport.WriteNew(options.Discovery.OutputJson!,evidence);
                    Console.WriteLine("Implemented Mode 09 InfoTypes observed: "+all.Observations.Count(x=>x.Values.Count>0)+
                        "; refused: "+all.Observations.Count(x=>x.Values.Count==0)+
                        "; advertised without implemented decoder: "+all.Availability.SupportedInfoTypes.Count(x=>x%32!=0&&!ImplementedRead(x)));
                    return 0;
                }
                var capture = await ReadAsync(link, linkOptions.Settings,
                    options.InfoType,
                    TimeSpan.FromMilliseconds(linkOptions.TimeoutMs), cancellation.Token);
                cancellation.Token.ThrowIfCancellationRequested();
                var report = Encode(capture, linkOptions.Settings,
                    linkOptions.Baud, adapters[linkOptions.AdapterIndex].DisplayName);
                cancellation.Token.ThrowIfCancellationRequested();
                driver.RequireLocalClose();
                _=ObdJ1979Mode09PhysicalDataReview.Review(report);
                cancellation.Token.ThrowIfCancellationRequested();
                ObdJ1979VehicleInfoDiscoveryReport.WriteNew(
                    options.Discovery.OutputJson!, report);
                Console.WriteLine($"Mode 09 InfoType {options.InfoType:X2} observed on " +
                    $"one selected ECU; no vehicle identity or physical test qualification claimed.");
                return 0;
            }
            finally
            {
                Console.CancelKeyPress -= handler;
            }
        }
        catch (Exception error) when (error is ArgumentException or InvalidDataException or
            InvalidOperationException or IOException or TimeoutException or
            UnauthorizedAccessException or OperationCanceledException or
            DllNotFoundException or EntryPointNotFoundException or BadImageFormatException or
            NotSupportedException)
        {
            Console.Error.WriteLine("J1979 Mode 09 physical data: " + error.Message);
            return 6;
        }
    }
}
