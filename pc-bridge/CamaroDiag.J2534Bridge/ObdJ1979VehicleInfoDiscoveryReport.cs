using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Bounded, independently inspectable Mode 09 availability evidence for exactly
/// one physical CAN responder. The report never claims an ECU or vehicle was
/// hardware-qualified, nor does an availability bitmap authorize a write.
/// </summary>
internal static class ObdJ1979VehicleInfoDiscoveryReport
{
    internal const string Schema = "camarodiag-j1979-mode09-availability-can-v1";

    internal static bool CanonicalUpperHex(string? hex) =>
        hex is not null && hex.All(value =>
            value is >= '0' and <= '9' or >= 'A' and <= 'F');

    internal static byte[] Encode(
        ObdJ1979VehicleInfoDiscovery.Discovery discovery,
        IsoTpCanFdSession.Settings settings, uint baud,
        string adapterName)
    {
        ArgumentNullException.ThrowIfNull(discovery);
        ArgumentException.ThrowIfNullOrWhiteSpace(adapterName);
        settings.Validate();
        if (settings.CanFd || settings.TxFrameLength != 8 ||
            settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
            settings.MixedAddressing ||
            !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(settings.TxId, settings.RxId) ||
            baud is not (250000 or 500000))
            throw new InvalidDataException(
                "SAE J1979 Mode 09 evidence requires exact classic CAN addressing and bitrate.");
        if (adapterName.Length == 0 || adapterName.Length > 256 ||
            discovery.Pages.Count is < 1 or > 8 ||
            discovery.Pages.Count != discovery.Exchanges.Count ||
            discovery.SupportedInfoTypes.Count > 256)
            throw new InvalidDataException("Invalid or unbounded Mode 09 discovery evidence.");

        var observed = new List<byte>(256);
        for (var i = 0; i < discovery.Pages.Count; i++)
        {
            var expectedBase = checked((byte)(i * 0x20));
            var page = discovery.Pages[i];
            var exchange = discovery.Exchanges[i];
            if (exchange.PageBase != expectedBase || page.BaseInfoType != expectedBase ||
                exchange.RequestHex != Convert.ToHexString(
                    ObdJ1979VehicleInfo.BuildSupportedPageRequest(expectedBase)))
                throw new InvalidDataException("Mode 09 page request evidence is out of order.");
            if (!CanonicalUpperHex(exchange.ResponseHex) ||
                exchange.ResponseHex.Length != 12)
                throw new InvalidDataException(
                    "Mode 09 source responses must use canonical uppercase hexadecimal.");
            byte[] response;
            try { response = Convert.FromHexString(exchange.ResponseHex); }
            catch (FormatException e)
            {
                throw new InvalidDataException("Malformed Mode 09 response evidence.", e);
            }
            var verified = ObdJ1979VehicleInfo.DecodeSupportedPage(
                ObdJ1979VehicleInfo.BuildSupportedPageRequest(expectedBase), response);
            if (verified.HasNextPage != page.HasNextPage ||
                !verified.InfoTypes.SequenceEqual(page.InfoTypes) ||
                (i + 1 < discovery.Pages.Count && !page.HasNextPage) ||
                (i + 1 == discovery.Pages.Count && page.HasNextPage && i < 7))
                throw new InvalidDataException("Mode 09 reported page and raw evidence disagree.");
            observed.AddRange(verified.InfoTypes);
        }
        if (!observed.SequenceEqual(discovery.SupportedInfoTypes))
            throw new InvalidDataException("Mode 09 reported types disagree with the raw ECU responses.");

        var report = new
        {
            schema = Schema,
            protocol = "SAE-J1979",
            transport = "ISO-15765-4-CLASSIC-CAN",
            adapter = adapterName,
            requested_baud = baud,
            ecu_tx_can_id = settings.TxId,
            ecu_rx_can_id = settings.RxId,
            source = "J2534_PHYSICAL_CAN_LINK",
            result = "OBSERVED_SUPPORT_PAGES",
            page_count = discovery.Pages.Count,
            supported_info_types = observed.Select(type => (int)type).ToArray(),
            exchanges = discovery.Exchanges.Select(item => new
            {
                page_base = (int)item.PageBase,
                request_hex = item.RequestHex,
                response_hex = item.ResponseHex
            }).ToArray(),
            vin_observed = (string?)null,
            physical_vehicle_verified = false,
            ecu_identity_verified = false,
            permits_programming = false,
            writes_executed = false
        };
        var bytes = JsonSerializer.SerializeToUtf8Bytes(report);
        if (bytes.Length > 64 * 1024)
            throw new InvalidDataException("Mode 09 evidence exceeds maximum report size.");
        return bytes;
    }

    /// <summary>Refuses to overwrite a pre-existing evidence file.</summary>
    internal static void WriteNew(string path, ReadOnlySpan<byte> report)
    {
        if (string.IsNullOrWhiteSpace(path) || report.Length is < 2 or > 64 * 1024)
            throw new ArgumentException("Invalid Mode 09 evidence destination or size.", nameof(path));
        using var stream = new FileStream(path, FileMode.CreateNew,
            FileAccess.Write, FileShare.None);
        stream.Write(report);
        stream.WriteByte((byte)'\n');
        stream.Flush(flushToDisk: true);
    }
}
