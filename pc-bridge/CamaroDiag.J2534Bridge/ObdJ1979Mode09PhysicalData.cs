using System.Buffers.Binary;
using System.Diagnostics;
using System.Globalization;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Single physical classic CAN ECU, explicitly selected Mode 09 InfoType.
/// Discover the ECU's own support pages before sending one read request;
/// never broadcast, infer a supported type or issue programming commands.
/// </summary>
internal static class ObdJ1979Mode09PhysicalData
{
    internal const string Command = "--j1979-mode09-read";
    internal const string Schema = "camarodiag-j1979-mode09-read-can-v1";
    internal sealed record Options(
        StandardProtocolCli.J1979Mode09DiscoveryOptions Discovery,
        byte InfoType);
    internal sealed record Capture(
        ObdJ1979VehicleInfoDiscovery.Discovery Availability,
        ObdJ1979Mode09DataCli.Inspection Data);

    internal static Options Parse(string[] args)
    {
        if (args.Length < 13 ||
            !args[0].Equals(Command, StringComparison.OrdinalIgnoreCase))
            throw new ArgumentException("Expected dedicated read-only Mode 09 data command.");
        var forwarded = new List<string> {StandardProtocolCli.J1979Mode09DiscoveryCommand};
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        byte? infoType = null;
        for (var index = 1; index < args.Length; index += 2)
        {
            if (index + 1 >= args.Length || !seen.Add(args[index]) ||
                !args[index].StartsWith("--", StringComparison.Ordinal) ||
                args[index + 1].StartsWith("--", StringComparison.Ordinal))
                throw new ArgumentException("Duplicate or invalid Mode 09 physical read option.");
            if (args[index].Equals("--info-type", StringComparison.OrdinalIgnoreCase))
            {
                if (args[index + 1].Length != 2 ||
                    !byte.TryParse(args[index + 1], NumberStyles.HexNumber,
                        CultureInfo.InvariantCulture, out var value) ||
                    value is not (0x02 or 0x04 or 0x06 or 0x08 or 0x0A or 0x0B or 0x0D or 0x0F))
                    throw new ArgumentException("Only InfoType 02, 04, 06 and 0A can be read.");
                infoType = value;
            }
            else
            {
                forwarded.Add(args[index]);
                forwarded.Add(args[index + 1]);
            }
        }
        var discovery = StandardProtocolCli.ParseJ1979Mode09Discovery(forwarded.ToArray());
        if (infoType is null || discovery.OutputJson is null)
            throw new ArgumentException("A selected InfoType and new JSON output are required.");
        return new(discovery, infoType.Value);
    }

    internal static async Task<Capture> ReadAsync(
        IsoTpCanFdSession.ICanLink link,
        IsoTpCanFdSession.Settings settings, byte infoType,
        TimeSpan budget, CancellationToken token)
    {
        ArgumentNullException.ThrowIfNull(link);
        if (infoType is not (0x02 or 0x04 or 0x06 or 0x08 or 0x0A or 0x0B or 0x0D or 0x0F))
            throw new ArgumentException("Unsafe or unsupported Mode 09 data read.", nameof(infoType));
        if (budget <= TimeSpan.Zero)
            throw new ArgumentOutOfRangeException(nameof(budget));
        settings.Validate();
        if (settings.CanFd || settings.TxFrameLength != 8 ||
            settings.TxAddress.HasValue || settings.RxAddress.HasValue ||
            settings.MixedAddressing ||
            !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(settings.TxId, settings.RxId))
            throw new ArgumentException("Mode 09 read requires one physical classic CAN ECU pair.");

        var watch = Stopwatch.StartNew();
        var available = await ObdJ1979VehicleInfoDiscovery.DiscoverAsync(
            link, settings, budget, token);
        token.ThrowIfCancellationRequested();
        if (!available.SupportedInfoTypes.Contains(infoType))
            throw new InvalidDataException("Selected ECU did not advertise this Mode 09 InfoType.");

        TimeSpan Remaining() => budget - watch.Elapsed;
        var remaining = Remaining();
        if (remaining <= TimeSpan.Zero)
            throw new TimeoutException("Mode 09 availability exhausted the physical read deadline.");

        var request = new byte[] {0x09, infoType};
        await IsoTpCanFdSession.SendAsync(link, settings, request, remaining, token);
        token.ThrowIfCancellationRequested();
        if (Remaining() <= TimeSpan.Zero)
            throw new TimeoutException("Mode 09 data request exceeded its total deadline.");

        var response = await ObdJ1979PendingResponse.ReceiveFinalAsync(
            link, settings, 0x09, Remaining, token);
        token.ThrowIfCancellationRequested();
        if (Remaining() <= TimeSpan.Zero)
            throw new TimeoutException("Late Mode 09 data reply cannot be qualified.");

        var parsed = ObdJ1979Mode09DataCli.Decode(
            Convert.ToHexString(request), Convert.ToHexString(response));
        return new(available, parsed);
    }

    internal static byte[] Encode(Capture capture,
        IsoTpCanFdSession.Settings settings, uint baud, string adapter)
    {
        ArgumentNullException.ThrowIfNull(capture);
        var canonical = ObdJ1979Mode09DataCli.Decode(
            capture.Data.RequestHex, capture.Data.ResponseHex);
        if (capture.Data.InfoType != canonical.InfoType ||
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
                var capture = await ReadAsync(link, linkOptions.Settings,
                    options.InfoType,
                    TimeSpan.FromMilliseconds(linkOptions.TimeoutMs), cancellation.Token);
                cancellation.Token.ThrowIfCancellationRequested();
                var report = Encode(capture, linkOptions.Settings,
                    linkOptions.Baud, adapters[linkOptions.AdapterIndex].DisplayName);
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
