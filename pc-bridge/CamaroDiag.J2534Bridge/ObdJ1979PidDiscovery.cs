using System.Diagnostics;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Sequential SAE J1979 Mode 01/02 supported-PID discovery for one physically
/// addressed ECU over an existing ISO-TP CAN link. Does not broadcast, infer
/// PID scaling, perform any mutation, or automatically try missing ECUs.
/// </summary>
internal static class ObdJ1979PidDiscovery
{
    internal sealed record Exchange(byte PageBase,string RequestHex,string ResponseHex);
    internal sealed record Discovery(byte Mode, byte FreezeFrame,
        IReadOnlyList<ObdJ1979PidSupport.Page> Pages,
        IReadOnlyList<byte> SupportedPids,
        IReadOnlyList<Exchange> Exchanges);

    internal static async Task<Discovery> DiscoverAsync(
        IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings,
        byte mode, byte freezeFrame,
        TimeSpan timeout, CancellationToken token)
    {
        ArgumentNullException.ThrowIfNull(link);
        if (mode is not (0x01 or 0x02 or 0x08))
            throw new ArgumentException("Discovery requires J1979 mode 01, 02 or 08.", nameof(mode));
        if (mode != 0x02 && freezeFrame != 0)
            throw new ArgumentException(
                "SAE J1979 Mode 01 has no freeze-frame selector.", nameof(freezeFrame));
        if (timeout <= TimeSpan.Zero || timeout > TimeSpan.FromSeconds(30))
            throw new ArgumentOutOfRangeException(nameof(timeout));
        settings.Validate();
        if (settings.CanFd || settings.TxFrameLength != 8 ||
            settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
            settings.MixedAddressing ||
            !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(
                settings.TxId, settings.RxId))
            throw new ArgumentException(
                "Mode 01/02 availability requires an explicit classic CAN physical ECU pair.",
                nameof(settings));

        var pages = new List<ObdJ1979PidSupport.Page>(8);
        var pids = new List<byte>();
        var exchanges = new List<Exchange>(8);
        var watch = Stopwatch.StartNew();
        for (var index = 0; index < 8; index++)
        {
            token.ThrowIfCancellationRequested();
            var remaining = timeout - watch.Elapsed;
            if (remaining <= TimeSpan.Zero)
                throw new TimeoutException("SAE J1979 PID discovery timed out.");
            var request = ObdJ1979PidSupport.BuildRequest(
                mode, checked((byte)(index * 0x20)), freezeFrame);
            await IsoTpCanFdSession.SendAsync(link, settings, request,
                remaining, token);
            remaining = timeout - watch.Elapsed;
            if (remaining <= TimeSpan.Zero)
                throw new TimeoutException("SAE J1979 PID discovery timed out after TX.");
            var response = await ObdJ1979PendingResponse.ReceiveFinalAsync(
                link, settings, mode, () => timeout - watch.Elapsed, token);
            var page = ObdJ1979PidSupport.Decode(request, response);
            exchanges.Add(new Exchange(page.RequestedBase,
                Convert.ToHexString(request),Convert.ToHexString(response)));
            pages.Add(page);
            pids.AddRange(page.SupportedPids);
            if (!page.HasNextPage)
                return new Discovery(mode, freezeFrame,
                    Array.AsReadOnly(pages.ToArray()), Array.AsReadOnly(pids.ToArray()),
                    Array.AsReadOnly(exchanges.ToArray()));
        }

        // All eight possible pages were read. A bit beyond FF is invalid
        // and is rejected by ObdJ1979PidSupport, not wrapped into PID 00.
        return new Discovery(mode, freezeFrame,
                    Array.AsReadOnly(pages.ToArray()), Array.AsReadOnly(pids.ToArray()),
                    Array.AsReadOnly(exchanges.ToArray()));
    }
}
