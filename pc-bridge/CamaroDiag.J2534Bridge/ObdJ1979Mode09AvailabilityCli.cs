using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Offline SAE J1979 Mode 09 page decoder. No CAN bus, J2534 provider or ECU is
/// ever opened. Raw request/response pairs are supplied explicitly by the user.
/// </summary>
internal static class ObdJ1979Mode09AvailabilityCli
{
    internal const string Command = "--inspect-j1979-mode09-availability";

    internal static int Run(string[] args)
    {
        try
        {
            if (args.Length != 4 ||
                !args[0].Equals(Command, StringComparison.OrdinalIgnoreCase) ||
                args[1].Length != 4 || args[2].Length != 12 ||
                !args[1].All(Uri.IsHexDigit) || !args[2].All(Uri.IsHexDigit) ||
                string.IsNullOrWhiteSpace(args[3]))
                throw new ArgumentException(
                    "Expected Mode 09 request (4 hex), response (12 hex), and a new JSON path.");

            var request = Convert.FromHexString(args[1]);
            var response = Convert.FromHexString(args[2]);
            var decoded = ObdJ1979VehicleInfo.DecodeSupportedPage(request, response);
            var result = new
            {
                schema = "camarodiag-j1979-mode09-availability-offline-v1",
                protocol = "SAE-J1979",
                source = "OFFLINE_RAW_APPLICATION_PAYLOADS",
                request_hex = Convert.ToHexString(request),
                response_hex = Convert.ToHexString(response),
                base_info_type = (int)decoded.BaseInfoType,
                info_types = decoded.InfoTypes.Select(i => (int)i).ToArray(),
                next_page_advertised = decoded.HasNextPage,
                ecu_tx_can_id = (uint?)null,
                ecu_rx_can_id = (uint?)null,
                vin_observed = (string?)null,
                ecu_identity_verified = false,
                physical_vehicle_verified = false,
                permits_programming = false,
                writes_executed = false
            };
            var json = JsonSerializer.SerializeToUtf8Bytes(result);
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[3], json);
            return 0;
        }
        catch (Exception error) when (error is ArgumentException or FormatException or
            InvalidDataException or IOException or UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine("SAE J1979 offline Mode 09 inspection: " + error.Message);
            return 2;
        }
    }
}
