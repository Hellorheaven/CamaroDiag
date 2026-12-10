using System.Diagnostics;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Read-only SAE J1979 classic Mode 09 supported InfoType discovery for one
/// selected physical CAN ECU. Never broadcasts, switches ECU, or infers absent
/// pages. This exchanges real ISO-TP application payloads through the caller's
/// currently selected link; it does not certify the underlying adapter.
/// </summary>
internal static class ObdJ1979VehicleInfoDiscovery
{
    internal sealed record Exchange(byte PageBase, string RequestHex, string ResponseHex);
    internal sealed record Discovery(
        IReadOnlyList<ObdJ1979VehicleInfo.SupportedPage> Pages,
        IReadOnlyList<byte> SupportedInfoTypes,
        IReadOnlyList<Exchange> Exchanges);

    // Exact SAE J1979 physical CAN pair (never a functional broadcast address).
    internal static bool IsPhysicalPair(uint tx, uint rx)
    {
        if (tx <= 0x7FF)
            return tx is >= 0x7E0 and <= 0x7E7 && rx == tx + 8;
        if (tx > 0x1FFFFFFF || rx > 0x1FFFFFFF ||
            (tx & 0x1FFF00FF) != 0x18DA00F1)
            return false;
        var ecu = (tx >> 8) & 0xFF;
        return ecu < 0xF0 && rx == (0x18DAF100 | ecu);
    }

    internal static async Task<Discovery> DiscoverAsync(
        IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,
        TimeSpan timeout, CancellationToken token)
    {
        ArgumentNullException.ThrowIfNull(link);
        if (timeout <= TimeSpan.Zero)
            throw new ArgumentOutOfRangeException(nameof(timeout));
        settings.Validate();
        if (settings.CanFd || settings.TxFrameLength != 8 ||
            settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
            settings.MixedAddressing ||
            !IsPhysicalPair(settings.TxId, settings.RxId))
            throw new ArgumentException(
                "SAE J1979 Mode 09 discovery requires a classic physical CAN ECU pair.",
                nameof(settings));

        var pages = new List<ObdJ1979VehicleInfo.SupportedPage>(8);
        var types = new List<byte>();
        var exchanges = new List<Exchange>(8);
        var watch = Stopwatch.StartNew();

        for (var index = 0; index < 8; index++)
        {
            token.ThrowIfCancellationRequested();
            var remaining = timeout - watch.Elapsed;
            if (remaining <= TimeSpan.Zero)
                throw new TimeoutException("SAE J1979 Mode 09 availability discovery timed out.");

            var limit=remaining<TimeSpan.FromMilliseconds(2500)?remaining:TimeSpan.FromMilliseconds(2500);
            var exchange=Stopwatch.StartNew();
            TimeSpan Remaining(){
                var total=timeout-watch.Elapsed;
                var local=limit-exchange.Elapsed;
                return total<local?total:local;
            }
            var request = ObdJ1979VehicleInfo.BuildSupportedPageRequest(
                checked((byte)(index * 0x20)));
            await IsoTpCanFdSession.SendAsync(link, settings, request,
                Remaining(), token);

            token.ThrowIfCancellationRequested();
            remaining = Remaining();
            if (remaining <= TimeSpan.Zero)
                throw new TimeoutException("Mode 09 availability discovery timed out after TX.");

            var response = await ObdJ1979PendingResponse.ReceiveFinalAsync(
                link, settings, 0x09, Remaining, token);
            token.ThrowIfCancellationRequested();
            if(Remaining()<=TimeSpan.Zero)throw new TimeoutException("Late Mode 09 availability response.");

            var page = ObdJ1979VehicleInfo.DecodeSupportedPage(request, response);
            // Preserve the exact application payloads, not a later reconstruction
            // from decoded ECU capabilities. Strings are immutable snapshots.
            exchanges.Add(new Exchange(page.BaseInfoType,
                Convert.ToHexString(request), Convert.ToHexString(response)));
            pages.Add(page);
            types.AddRange(page.InfoTypes);

            if (!page.HasNextPage){
                var result=new Discovery(Array.AsReadOnly(pages.ToArray()),
                    Array.AsReadOnly(types.ToArray()),
                    Array.AsReadOnly(exchanges.ToArray()));
                token.ThrowIfCancellationRequested();
                if(watch.Elapsed>=timeout)throw new TimeoutException("Mode 09 inventory expired.");
                return result;
            }
        }

        token.ThrowIfCancellationRequested();
        throw new InvalidDataException("Mode 09 support-page chain exceeds its address space.");
    }
}
