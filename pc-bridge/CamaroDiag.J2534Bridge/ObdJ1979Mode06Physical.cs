using System.Buffers.Binary;
using System.Diagnostics;
using System.Globalization;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// SAE J1979 Mode 06 physical CAN: discover THIS ECU's monitor IDs and
/// read exactly one explicitly selected, advertised MID. No broadcasting,
/// automatic ECU selection, actuator invocation or programming.
/// </summary>
internal static class ObdJ1979Mode06Physical
{
    internal const string Command = "--j1979-mode06-read";
    internal const string DiscoverCommand = "--j1979-mode06-discover";
    internal const string CampaignCommand = "--j1979-mode06-campaign";
    internal const string CampaignSchema = "camarodiag-j1979-mode06-campaign-can-v1";
    internal const int MaximumCampaignBytes=3*1024*1024;
    internal const string InventorySchema = "camarodiag-j1979-mode06-availability-can-v1";
    internal const int MaximumReportBytes = 256*1024;
    internal const string Schema = "camarodiag-j1979-mode06-read-can-v1";
    internal sealed record Options(
        StandardProtocolCli.J1979Mode09DiscoveryOptions Discovery, byte Mid,bool All=false);
    internal sealed record Exchange(byte BaseMid,string RequestHex,string ResponseHex);
    internal sealed record Capture(
        IReadOnlyList<Exchange> Availability,
        IReadOnlyList<byte> SupportedMids,
        byte Mid, string RequestHex, string ResponseHex,
        IReadOnlyList<ObdJ1979Mode06.Test> Tests);

    internal static Options Parse(string[] args)
    {
        var all=args.Length>0&&args[0].Equals(CampaignCommand,StringComparison.OrdinalIgnoreCase);
        var inventory=all||args.Length>0&&args[0].Equals(DiscoverCommand,StringComparison.OrdinalIgnoreCase);
        if (args.Length < (inventory?15:17) ||
            (!inventory&&!args[0].Equals(Command,StringComparison.OrdinalIgnoreCase)))
            throw new ArgumentException("Expected physical SAE J1979 Mode 06 monitor read.");
        var forwarded = new List<string>{StandardProtocolCli.J1979Mode09DiscoveryCommand};
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        byte? mid = null;
        var confirmed = false;
        for(var i=1;i<args.Length;i+=2)
        {
            if(i+1>=args.Length || !seen.Add(args[i]) ||
               !args[i].StartsWith("--",StringComparison.Ordinal) ||
               args[i+1].StartsWith("--",StringComparison.Ordinal))
                throw new ArgumentException("Duplicate or incomplete Mode 06 physical option.");
            if(args[i].Equals("--confirm-physical-channel",StringComparison.OrdinalIgnoreCase))
            {
                if(args[i+1]!="yes")
                    throw new ArgumentException("Physical Mode 06 requires explicit operator consent.");
                confirmed=true;
            }
            else if(args[i].Equals("--mid",StringComparison.OrdinalIgnoreCase))
            {
                if(inventory || args[i+1].Length!=2 ||
                   !byte.TryParse(args[i+1],NumberStyles.HexNumber,
                       CultureInfo.InvariantCulture,out var parsed) ||
                   parsed==0 || parsed%0x20==0)
                    throw new ArgumentException("An individual read-only test MID (01..FF, not a page) is required.");
                mid=parsed;
            }
            else
            {
                forwarded.Add(args[i]);
                forwarded.Add(args[i+1]);
            }
        }
        var discovery = StandardProtocolCli.ParseJ1979Mode09Discovery(forwarded.ToArray());
        if(!confirmed || (!inventory&&mid is null) || discovery.OutputJson is null)
            throw new ArgumentException("Explicit MID and new evidence destination are required.");
        return new(discovery,mid.GetValueOrDefault(),all);
    }

    internal static async Task<Capture> ReadAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings, byte mid, TimeSpan budget,
        CancellationToken token) => await AcquireAsync(link,settings,mid,budget,token,false);

    internal static Task<Capture> DiscoverAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings, TimeSpan budget,CancellationToken token) =>
        AcquireAsync(link,settings,0,budget,token,true);

    private static async Task<Capture> AcquireAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,byte mid,TimeSpan budget,CancellationToken token,bool inventory,List<Capture>? campaign=null)
    {
        ArgumentNullException.ThrowIfNull(link);
        if(!inventory&&(mid==0 || mid%0x20==0))
            throw new ArgumentException("Mode 06 selected MID must identify a test, not a bitmap.",nameof(mid));
        if(budget<=TimeSpan.Zero || budget>TimeSpan.FromSeconds(30))
            throw new ArgumentOutOfRangeException(nameof(budget));
        settings.Validate();
        if(settings.CanFd || settings.TxFrameLength!=8 ||
           settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
           settings.MixedAddressing ||
           !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(settings.TxId,settings.RxId))
            throw new ArgumentException("Selected physical classic CAN ECU required.");

        var watch=Stopwatch.StartNew();
        TimeSpan Remaining()=>budget-watch.Elapsed;
        void RequireCompletion(){
            token.ThrowIfCancellationRequested();
            if(Remaining()<=TimeSpan.Zero)throw new TimeoutException("Mode 06 campaign expired before completion.");
        }
        Func<TimeSpan> ExchangeRemaining(TimeSpan available){
            var limit=available<TimeSpan.FromMilliseconds(2500)?available:TimeSpan.FromMilliseconds(2500);
            var exchange=Stopwatch.StartNew();
            return ()=>{
                var total=Remaining();
                var local=limit-exchange.Elapsed;
                return total<local?total:local;
            };
        }
        var pages=new List<Exchange>(8);
        var observed=new List<byte>(255);
        var complete=false;
        for(var i=0;i<8;++i)
        {
            token.ThrowIfCancellationRequested();
            var remaining=Remaining();
            if(remaining<=TimeSpan.Zero)throw new TimeoutException("Mode 06 support discovery expired.");
            var request=new byte[]{0x06,checked((byte)(i*0x20))};
            var exchangeRemaining=ExchangeRemaining(remaining);
            await IsoTpCanFdSession.SendAsync(link,settings,request,exchangeRemaining(),token);
            token.ThrowIfCancellationRequested();
            if(exchangeRemaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 06 support TX.");
            var response=await ObdJ1979PendingResponse.ReceiveFinalAsync(
                link,settings,0x06,exchangeRemaining,token);
            token.ThrowIfCancellationRequested();
            if(exchangeRemaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 06 support RX.");
            var decoded=ObdJ1979Mode06.DecodeAvailability(request,response);
            pages.Add(new(decoded.BaseId,Convert.ToHexString(request),
                Convert.ToHexString(response)));
            observed.AddRange(decoded.MonitorIds);
            if(!decoded.HasNextPage){complete=true;break;}
        }
        if(!complete)
            throw new InvalidDataException("Incomplete selected ECU Mode 06 availability.");
        var inventoryResult=new Capture(Array.AsReadOnly(pages.ToArray()),
            Array.AsReadOnly(observed.Distinct().ToArray()),0,"","",Array.Empty<ObdJ1979Mode06.Test>());
        if(inventory&&campaign is null){RequireCompletion();return inventoryResult;}
        if(campaign is null&&!observed.Contains(mid))
            throw new InvalidDataException("Selected ECU did not advertise the requested Mode 06 MID.");
        var targets=campaign is null?new[]{mid}:observed.Where(x=>x%32!=0).Distinct().Order().ToArray();
        if(targets.Length>248)throw new InvalidDataException("Mode 06 inventory overflow.");
        foreach(var target in targets)
        {
            token.ThrowIfCancellationRequested();
            var available=Remaining();
            if(available<=TimeSpan.Zero)throw new TimeoutException("Mode 06 data budget exhausted.");
            var selected=new byte[]{0x06,target};
            var exchangeRemaining=ExchangeRemaining(available);
            await IsoTpCanFdSession.SendAsync(link,settings,selected,exchangeRemaining(),token);
            token.ThrowIfCancellationRequested();
            if(exchangeRemaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 06 test TX.");
            var actual=await ObdJ1979PendingResponse.ReceiveFinalAsync(link,settings,0x06,exchangeRemaining,token);
            token.ThrowIfCancellationRequested();
            if(exchangeRemaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 06 test RX.");
            var result=ObdJ1979Mode06.DecodeSelectedTests(selected,actual);
            if(actual.Length>4095||result.Count is <1 or >454)
                throw new InvalidDataException("Mode 06 test record count out of bounds.");
            var capture=inventoryResult with {Mid=target,RequestHex=Convert.ToHexString(selected),
                ResponseHex=Convert.ToHexString(actual),Tests=Array.AsReadOnly(result.ToArray())};
            if(campaign is null){RequireCompletion();return capture;}
            campaign.Add(capture);
        }
        RequireCompletion();
        return inventoryResult;
    }

    internal sealed record Campaign(Capture Inventory,IReadOnlyList<Capture> Observations);
    internal static async Task<Campaign> CampaignAsync(IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,TimeSpan budget,CancellationToken token)
    {
        var observations=new List<Capture>();
        var inventory=await AcquireAsync(link,settings,0,budget,token,true,observations);
        return new(inventory,Array.AsReadOnly(observations.ToArray()));
    }

    internal static byte[] EncodeCampaign(Campaign campaign,IsoTpCanFdSession.Settings settings,
        uint baud,string adapter,string source="J2534_PHYSICAL_CAN_LINK")
    {
        var root=JsonNode.Parse(Encode(campaign.Inventory,settings,baud,adapter,source))!.AsObject();
        if(campaign.Inventory.Mid!=0)throw new InvalidDataException("Campaign requires an inventory.");
        var mids=campaign.Inventory.SupportedMids.Where(x=>x%32!=0).ToArray();
        if(mids.Length>248||campaign.Observations.Count!=mids.Length)
            throw new InvalidDataException("Incomplete Mode 06 campaign.");
        var rows=new JsonArray();var records=0;
        for(var index=0;index<mids.Length;index++)
        {
            var row=campaign.Observations[index];
            if(row.Mid!=mids[index]||!row.Availability.SequenceEqual(campaign.Inventory.Availability)||
                !row.SupportedMids.SequenceEqual(campaign.Inventory.SupportedMids))
                throw new InvalidDataException("Mode 06 campaign MID or inventory mismatch.");
            _=Encode(row,settings,baud,adapter,source);
            records=checked(records+row.Tests.Count);
            rows.Add(new JsonObject{
                ["mid"]=(int)row.Mid,["request_hex"]=row.RequestHex,
                ["response_hex"]=row.ResponseHex,["record_count"]=row.Tests.Count});
        }
        root["schema"]=CampaignSchema;root["result"]="OBSERVED_ALL_ADVERTISED_MONITORS";
        root["monitor_count"]=mids.Length;root["record_count"]=records;root["observations"]=rows;
        var bytes=JsonSerializer.SerializeToUtf8Bytes(root);
        if(bytes.Length>MaximumCampaignBytes)throw new InvalidDataException("Mode 06 campaign size limit.");
        return bytes;
    }

    internal static byte[] Encode(Capture capture,IsoTpCanFdSession.Settings settings,
        uint baud,string adapter,string source="J2534_PHYSICAL_CAN_LINK")
    {
        ArgumentNullException.ThrowIfNull(capture);
        settings.Validate();
        if(settings.CanFd || settings.TxFrameLength!=8 ||
           settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
           settings.MixedAddressing ||
           !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(settings.TxId,settings.RxId) ||
           baud is not (250000u or 500000u) ||
           string.IsNullOrWhiteSpace(adapter) || adapter.Length>256 ||
           source is not ("J2534_PHYSICAL_CAN_LINK" or "SOCKETCAN_PHYSICAL_LINK" or
               "ELM327_PHYSICAL_CAN_LINK") ||
           (source=="SOCKETCAN_PHYSICAL_LINK" &&
               (adapter.Length<11 || !adapter.StartsWith("SocketCAN:",StringComparison.Ordinal) ||
                adapter.Length>25 ||
                adapter[10..].Any(ch=>!(ch is >= 'a' and <= 'z') &&
                    !(ch is >= 'A' and <= 'Z') &&
                    !(ch is >= '0' and <= '9') &&
                    ch is not ('_' or '-' or '.')))) ||
           capture.Availability.Count is <1 or >8)
            throw new InvalidDataException("Invalid physical Mode 06 acquisition context.");
        var advertised=new List<byte>(255);
        var serialized=new List<object>(capture.Availability.Count);
        for(var index=0;index<capture.Availability.Count;++index)
        {
            var exchange=capture.Availability[index];
            var request=Convert.FromHexString(exchange.RequestHex);
            var response=Convert.FromHexString(exchange.ResponseHex);
            var page=ObdJ1979Mode06.DecodeAvailability(request,response);
            if(page.BaseId!=index*0x20 || exchange.BaseMid!=page.BaseId ||
               exchange.RequestHex!=Convert.ToHexString(request) ||
               exchange.ResponseHex!=Convert.ToHexString(response) ||
               (index+1<capture.Availability.Count && !page.HasNextPage) ||
               (index+1==capture.Availability.Count && page.HasNextPage))
                throw new InvalidDataException("Mode 06 support page transcript is inconsistent.");
            advertised.AddRange(page.MonitorIds);
            serialized.Add(new{base_mid=(int)page.BaseId,
                request_hex=exchange.RequestHex,response_hex=exchange.ResponseHex});
        }
        var ids=advertised.Distinct().Order().ToArray();
        if(!capture.SupportedMids.SequenceEqual(ids))
            throw new InvalidDataException("Mode 06 MID inventory differs from raw support pages.");
        if(capture.Mid==0)
        {
            if(capture.RequestHex.Length!=0||capture.ResponseHex.Length!=0||capture.Tests.Count!=0)
                throw new InvalidDataException("Mode 06 inventory cannot contain a monitor reading.");
            return JsonSerializer.SerializeToUtf8Bytes(new{
                schema=InventorySchema,protocol="SAE-J1979",transport="ISO-15765-4-CLASSIC-CAN",
                source,adapter,requested_baud=baud,ecu_tx_can_id=settings.TxId,ecu_rx_can_id=settings.RxId,
                result="OBSERVED_SUPPORT_PAGES",page_count=serialized.Count,availability=serialized,
                supported_mids=ids.Select(x=>(int)x).ToArray(),vin_observed=(string?)null,
                monitor_verdict=(string?)null,physical_vehicle_verified=false,ecu_identity_verified=false,
                permits_programming=false,writes_executed=false
            });
        }
        if(capture.Mid%32==0 || !ids.Contains(capture.Mid))
            throw new InvalidDataException("Mode 06 MID is not proven by selected ECU.");
        var tx=Convert.FromHexString(capture.RequestHex);
        var rx=Convert.FromHexString(capture.ResponseHex);
        var records=ObdJ1979Mode06.DecodeSelectedTests(tx,rx);
        if(tx.Length!=2 || tx[1]!=capture.Mid ||
           capture.RequestHex!=Convert.ToHexString(tx) ||
           capture.ResponseHex!=Convert.ToHexString(rx) ||
           records.Count!=capture.Tests.Count ||
           !records.SequenceEqual(capture.Tests) || records.Count is <1 or >454)
            throw new InvalidDataException("Mode 06 raw tests do not match decoded records.");
        var report=new {
            schema=Schema,protocol="SAE-J1979",transport="ISO-15765-4-CLASSIC-CAN",
            source,adapter,requested_baud=baud,
            ecu_tx_can_id=settings.TxId,ecu_rx_can_id=settings.RxId,
            result="OBSERVED_MONITOR_TESTS",selected_mid=(int)capture.Mid,
            request_hex=capture.RequestHex,response_hex=capture.ResponseHex,
            supported_mids=ids.Select(x=>(int)x).ToArray(),
            availability=serialized,
            records=records.Select((row,index)=>(object)new {
                record_index=index,monitor_id=(int)row.MonitorId,
                test_id=(int)row.TestId,unit_scaling_id=(int)row.UnitScalingId,
                value_encoded=(int)row.Value,minimum_encoded=(int)row.Minimum,
                maximum_encoded=(int)row.Maximum,
                scaled=row.Scaled is { } value?(object)new{
                    definition=value.Definition,unit=value.Unit,
                    value=value.Value,minimum=value.Minimum,maximum=value.Maximum,
                    numeric_relation=value.NumericRelation,monitor_verdict=(string?)null}:null
            }).ToArray(),
            vin_observed=(string?)null,physical_vehicle_verified=false,
            ecu_identity_verified=false,monitor_verdict=(string?)null,
            permits_programming=false,writes_executed=false
        };
        var bytes=JsonSerializer.SerializeToUtf8Bytes(report);
        if(bytes.Length>MaximumReportBytes)throw new InvalidDataException("Mode 06 evidence exceeds 256 KiB.");
        return bytes;
    }

    internal static async Task<int> RunAsync(string[] args)
    {
        try
        {
            var options=Parse(args);
            var linkOptions=options.Discovery.Link;
            var adapters=J2534Registry.Discover();
            if(linkOptions.AdapterIndex>=adapters.Count)
                throw new ArgumentOutOfRangeException(nameof(linkOptions.AdapterIndex));
            using var cancellation=new CancellationTokenSource();
            ConsoleCancelEventHandler handler=(_,e)=>{e.Cancel=true;cancellation.Cancel();};
            Console.CancelKeyPress+=handler;
            try
            {
                using var driver=J2534StandardChannel.Connect(
                    adapters[linkOptions.AdapterIndex],J2534StandardChannel.Can,
                    linkOptions.Baud,linkOptions.Extended?0x100u:0u);
                var mask=new byte[4];
                var pattern=new byte[4];
                BinaryPrimitives.WriteUInt32BigEndian(mask,
                    linkOptions.Extended?0x1FFF_FFFFu:0x7FFu);
                BinaryPrimitives.WriteUInt32BigEndian(pattern,
                    linkOptions.Settings.RxId);
                driver.ConfigureFilter(mask,pattern);
                var link=new IsoTpJ2534RawCanLink(driver,
                    canFd:false,extendedId:linkOptions.Extended,bitRateSwitch:false);
                var budget=TimeSpan.FromMilliseconds(linkOptions.TimeoutMs);
                if(options.All)
                {
                    var all=await CampaignAsync(link,linkOptions.Settings,budget,cancellation.Token);
                    var report=EncodeCampaign(all,linkOptions.Settings,linkOptions.Baud,
                        adapters[linkOptions.AdapterIndex].DisplayName);
                    driver.RequireLocalClose();
                    _=ObdJ1979Mode06PhysicalReview.ReviewCampaign(report);
                    cancellation.Token.ThrowIfCancellationRequested();
                    ObdJ1979VehicleInfoDiscoveryReport.WriteNew(options.Discovery.OutputJson!,report,MaximumCampaignBytes);
                    Console.WriteLine("Mode 06 advertised test MIDs read: "+all.Observations.Count);
                    return 0;
                }
                var snapshot=options.Mid==0
                    ? await DiscoverAsync(link,linkOptions.Settings,budget,cancellation.Token)
                    : await ReadAsync(link,linkOptions.Settings,options.Mid,budget,cancellation.Token);
                cancellation.Token.ThrowIfCancellationRequested();
                var bytes=Encode(snapshot,linkOptions.Settings,linkOptions.Baud,
                    adapters[linkOptions.AdapterIndex].DisplayName);
                cancellation.Token.ThrowIfCancellationRequested();
                driver.RequireLocalClose();
                _=ObdJ1979Mode06PhysicalReview.Review(bytes);
                cancellation.Token.ThrowIfCancellationRequested();
                ObdJ1979VehicleInfoDiscoveryReport.WriteNew(options.Discovery.OutputJson!,bytes,MaximumReportBytes);
                Console.WriteLine(options.Mid==0
                    ? "Supported Mode 06 MIDs: "+string.Join(", ",snapshot.SupportedMids.Select(x=>x.ToString("X2",CultureInfo.InvariantCulture)))
                    : "Selected physical ECU Mode 06 MID observed; no monitor verdict, identity or hardware qualification asserted.");
                return 0;
            }
            finally{Console.CancelKeyPress-=handler;}
        }
        catch(Exception error) when(error is ArgumentException or InvalidDataException or
            InvalidOperationException or IOException or TimeoutException or
            UnauthorizedAccessException or OperationCanceledException or
            DllNotFoundException or EntryPointNotFoundException or BadImageFormatException or
            NotSupportedException)
        {
            Console.Error.WriteLine("SAE J1979 Mode 06 physical monitor: "+error.Message);
            return 6;
        }
    }
}
