using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Immutable, bounded application TX/RX evidence for physical ECU PID support
/// discovery in SAE J1979 Mode 01 or Mode 02. This is an availability report,
/// not a measurement, a PID catalogue or an ECU hardware qualification.
/// </summary>
internal static class ObdJ1979PidEvidenceReport
{
    internal const string Schema="camarodiag-j1979-pid-availability-can-v1";
    internal const string Mode08Schema="camarodiag-j1979-mode08-availability-can-v1";

    internal static byte[] Encode(ObdJ1979PidDiscovery.Discovery discovery,
        IsoTpCanFdSession.Settings settings,uint baud,string adapter)
    {
        ArgumentNullException.ThrowIfNull(discovery);
        ArgumentException.ThrowIfNullOrWhiteSpace(adapter);
        settings.Validate();
        if (discovery.Mode is not (0x01 or 0x02 or 0x08) ||
            discovery.Mode!=2&&discovery.FreezeFrame!=0 ||
            settings.CanFd || settings.TxFrameLength!=8 ||
            settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
            settings.MixedAddressing ||
            !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(settings.TxId,settings.RxId) ||
            baud is not (250000 or 500000) ||
            adapter.Length>256 ||
            discovery.Pages.Count is <1 or >8 ||
            discovery.Pages.Count!=discovery.Exchanges.Count ||
            discovery.SupportedPids.Count>256)
            throw new InvalidDataException("Invalid physical SAE J1979 Mode 01/02 ECU evidence.");

        var observed=new List<byte>(256);
        for(var index=0;index<discovery.Pages.Count;index++)
        {
            var expectedBase=checked((byte)(index*0x20));
            var page=discovery.Pages[index];
            var exchange=discovery.Exchanges[index];
            var request=ObdJ1979PidSupport.BuildRequest(discovery.Mode,expectedBase,
                discovery.FreezeFrame);
            if(page.Mode!=discovery.Mode || page.RequestedBase!=expectedBase ||
                (discovery.Mode==2&&page.FreezeFrameNumber!=discovery.FreezeFrame) ||
                exchange.PageBase!=expectedBase ||
                exchange.RequestHex!=Convert.ToHexString(request) ||
                !ObdJ1979VehicleInfoDiscoveryReport.CanonicalUpperHex(exchange.ResponseHex) ||
                exchange.ResponseHex.Length!=(discovery.Mode==2?14:12))
                throw new InvalidDataException("SAE J1979 PID evidence has missing or reordered pages.");
            byte[] response;
            try { response=Convert.FromHexString(exchange.ResponseHex); }
            catch(FormatException e)
            {
                throw new InvalidDataException("Malformed Mode 01/02 ECU evidence hexadecimal.",e);
            }
            var decoded=ObdJ1979PidSupport.Decode(request,response);
            if(!decoded.SupportedPids.SequenceEqual(page.SupportedPids) ||
                decoded.HasNextPage!=page.HasNextPage ||
                (index+1<discovery.Pages.Count&&!decoded.HasNextPage) ||
                (index+1==discovery.Pages.Count&&decoded.HasNextPage&&index<7))
                throw new InvalidDataException("Mode 01/02 ECU support page differs from raw response.");
            observed.AddRange(decoded.SupportedPids);
        }
        if(!observed.SequenceEqual(discovery.SupportedPids))
            throw new InvalidDataException("Mode 01/02 reported PID inventory differs from ECU raw evidence.");

        var report=new {
            schema=discovery.Mode==8?Mode08Schema:Schema,
            protocol="SAE-J1979",
            transport="ISO-15765-4-CLASSIC-CAN",
            adapter,
            requested_baud=baud,
            ecu_tx_can_id=settings.TxId,
            ecu_rx_can_id=settings.RxId,
            source="J2534_PHYSICAL_CAN_LINK",
            result="OBSERVED_SUPPORT_PAGES",
            mode=(int)discovery.Mode,
            freeze_frame=discovery.Mode==2?(int?)discovery.FreezeFrame:null,
            page_count=discovery.Pages.Count,
            supported_pids=observed.Select(pid=>(int)pid).ToArray(),
            exchanges=discovery.Exchanges.Select(value=>new {
                page_base=(int)value.PageBase,
                request_hex=value.RequestHex,
                response_hex=value.ResponseHex
            }).ToArray(),
            vin_observed=(string?)null,
            physical_vehicle_verified=false,
            ecu_identity_verified=false,
            permits_programming=false,
            writes_executed=false
        };
        var node=JsonSerializer.SerializeToNode(report)!.AsObject();
        if(discovery.Mode==8)
        {
            node.Remove("supported_pids");
            node["supported_tests"]=JsonSerializer.SerializeToNode(observed.Where(id=>id%32!=0).Select(id=>(int)id).ToArray());
        }
        var bytes=JsonSerializer.SerializeToUtf8Bytes(node);
        if(bytes.Length>64*1024)
            throw new InvalidDataException("Mode 01/02 proof exceeds 64KiB.");
        return bytes;
    }
}
