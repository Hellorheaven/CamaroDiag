using System.Security.Cryptography;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Independent offline replay of a previously written physical SAE J1979
/// Mode 09 availability report. The digest binds review to the exact input
/// bytes; neither a digest nor a coherent ECU response authenticates the ECU.
/// No adapter is enumerated and no transmit operation is possible here.
/// </summary>
internal static class ObdJ1979Mode09EvidenceReview
{
    internal const string Command = "--verify-j1979-mode09-report";
    internal const string Schema = "camarodiag-j1979-mode09-evidence-review-v1";
    private const int MaxEvidenceBytes = 64 * 1024;

    private static InvalidDataException Invalid(string detail) =>
        new("Invalid SAE J1979 Mode 09 evidence: " + detail);

    private static void RequireExactly(JsonElement value, params string[] keys)
    {
        if (value.ValueKind != JsonValueKind.Object)
            throw Invalid("expected a JSON object");
        var remaining = new HashSet<string>(keys, StringComparer.Ordinal);
        foreach (var property in value.EnumerateObject())
            if (!remaining.Remove(property.Name))
                throw Invalid("unexpected property: " + property.Name);
        if (remaining.Count != 0)
            throw Invalid("required JSON evidence properties missing");
    }

    internal static void ValidateIntegerEvidence(JsonElement value)
    {
        if (value.ValueKind == JsonValueKind.Object)
        {
            var seen = new HashSet<string>(StringComparer.Ordinal);
            foreach (var property in value.EnumerateObject())
            {
                if (!seen.Add(property.Name))
                    throw Invalid("ambiguous duplicate JSON field: " + property.Name);
                ValidateIntegerEvidence(property.Value);
            }
        }
        else if (value.ValueKind == JsonValueKind.Array)
        {
            foreach (var item in value.EnumerateArray())
                ValidateIntegerEvidence(item);
        }
        else if (value.ValueKind == JsonValueKind.Number)
        {
            // Validate original numeric tokens before any nested report is serialized.
            var token = value.GetRawText();
            if (token.Length == 0 || token.Any(ch => ch < '0' || ch > '9'))
                throw Invalid("noncanonical unsigned integer evidence");
        }
    }

    internal static byte[] Review(ReadOnlySpan<byte> source)
    {
        if (source.Length is < 2 or > MaxEvidenceBytes)
            throw Invalid("file size");

        try
        {
            using var document = JsonDocument.Parse(source.ToArray(), new JsonDocumentOptions
            {
                AllowTrailingCommas = false,
                CommentHandling = JsonCommentHandling.Disallow,
                MaxDepth = 16
            });
            var root = document.RootElement;
            ValidateIntegerEvidence(root);
            RequireExactly(root, "schema", "protocol", "transport", "adapter",
                "requested_baud", "ecu_tx_can_id", "ecu_rx_can_id", "source",
                "result", "page_count", "supported_info_types", "exchanges",
                "vin_observed", "physical_vehicle_verified", "ecu_identity_verified",
                "permits_programming", "writes_executed");
            if (root.ValueKind != JsonValueKind.Object ||
                root.GetProperty("schema").GetString() !=
                    ObdJ1979VehicleInfoDiscoveryReport.Schema ||
                root.GetProperty("protocol").GetString() != "SAE-J1979" ||
                root.GetProperty("transport").GetString() != "ISO-15765-4-CLASSIC-CAN" ||
                root.GetProperty("source").GetString() is not
                    ("J2534_PHYSICAL_CAN_LINK" or "SOCKETCAN_PHYSICAL_LINK" or
                     "ELM327_PHYSICAL_CAN_LINK") ||
                root.GetProperty("result").GetString() != "OBSERVED_SUPPORT_PAGES" ||
                root.GetProperty("physical_vehicle_verified").GetBoolean() ||
                root.GetProperty("ecu_identity_verified").GetBoolean() ||
                root.GetProperty("permits_programming").GetBoolean() ||
                root.GetProperty("writes_executed").GetBoolean() ||
                root.GetProperty("vin_observed").ValueKind != JsonValueKind.Null)
                throw Invalid("schema, source, or unsupported physical qualification");

            var baud = root.GetProperty("requested_baud").GetUInt32();
            var tx = root.GetProperty("ecu_tx_can_id").GetUInt32();
            var rx = root.GetProperty("ecu_rx_can_id").GetUInt32();
            var adapter = root.GetProperty("adapter").GetString();
            if (baud is not (250000 or 500000) ||
                !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(tx, rx) ||
                string.IsNullOrWhiteSpace(adapter) || adapter.Length > 256)
                throw Invalid("ECU CAN address, adapter, or bitrate");

            var sourceKind = root.GetProperty("source").GetString();
            if (sourceKind == "SOCKETCAN_PHYSICAL_LINK" &&
                !System.Text.RegularExpressions.Regex.IsMatch(adapter, @"\ASocketCAN:[A-Za-z0-9_.-]{1,15}\z"))
                throw Invalid("SocketCAN adapter scope");
            if (sourceKind == "ELM327_PHYSICAL_CAN_LINK" &&
                adapter.StartsWith("ELM327:profile=", StringComparison.Ordinal))
            {
                var profile = adapter["ELM327:profile=".Length..];
                if (profile is not ("6" or "7" or "8" or "9") ||
                    baud != (profile is "6" or "7" ? 500000u : 250000u) ||
                    (tx > 0x7FF) != (profile is "7" or "9"))
                    throw Invalid("ELM fixed profile disagrees with CAN scope");
            }

            var exchanges = root.GetProperty("exchanges");
            var listed = root.GetProperty("supported_info_types");
            var count = root.GetProperty("page_count").GetInt32();
            if (count is < 1 or > 8 ||
                exchanges.ValueKind != JsonValueKind.Array ||
                listed.ValueKind != JsonValueKind.Array ||
                exchanges.GetArrayLength() != count ||
                listed.GetArrayLength() > 256)
                throw Invalid("page count or inventory bounds");

            var reconstructed = new List<byte>(256);
            for (var i = 0; i < count; i++)
            {
                var entry = exchanges[i];
                RequireExactly(entry, "page_base", "request_hex", "response_hex");
                var baseInfoType = checked((byte)(i * 0x20));
                var request = ObdJ1979VehicleInfo.BuildSupportedPageRequest(baseInfoType);
                if (entry.GetProperty("page_base").GetInt32() != baseInfoType ||
                    entry.GetProperty("request_hex").GetString() !=
                        Convert.ToHexString(request))
                    throw Invalid("page order or transmitted request");

                var hex = entry.GetProperty("response_hex").GetString();
                if (hex is null || hex.Length != 12 ||
                    !ObdJ1979VehicleInfoDiscoveryReport.CanonicalUpperHex(hex))
                    throw Invalid("canonical uppercase response hexadecimal encoding");
                byte[] response;
                try { response = Convert.FromHexString(hex); }
                catch (FormatException) { throw Invalid("response hexadecimal encoding"); }

                var page = ObdJ1979VehicleInfo.DecodeSupportedPage(request, response);
                if (i + 1 < count && !page.HasNextPage ||
                    i + 1 == count && page.HasNextPage)
                    throw Invalid("truncated or surplus continuation page");
                reconstructed.AddRange(page.InfoTypes);
            }
            if (reconstructed.Count != listed.GetArrayLength())
                throw Invalid("InfoType count differs from raw responses");
            for (var i = 0; i < reconstructed.Count; i++)
            {
                if (listed[i].GetInt32() != reconstructed[i])
                    throw Invalid("InfoTypes differ from raw responses");
            }

            var review = new
            {
                schema = Schema,
                protocol = "SAE-J1979",
                source_schema = ObdJ1979VehicleInfoDiscoveryReport.Schema,
                source_sha256 = Convert.ToHexString(SHA256.HashData(source)),
                result = "CONSISTENT_OFFLINE",
                page_count = count,
                info_type_count = reconstructed.Count,
                supported_info_types = reconstructed.Select(value => (int)value).ToArray(),
                physical_vehicle_verified = false,
                ecu_identity_verified = false,
                permits_programming = false,
                authenticity_verified = false
            };
            var bytes = JsonSerializer.SerializeToUtf8Bytes(review);
            if (bytes.Length > MaxEvidenceBytes)
                throw Invalid("review output size");
            return bytes;
        }
        catch (JsonException error)
        {
            throw new InvalidDataException("Invalid Mode 09 JSON evidence", error);
        }
        catch (KeyNotFoundException error)
        {
            throw new InvalidDataException("Missing Mode 09 evidence property", error);
        }
        catch (InvalidOperationException error)
        {
            throw new InvalidDataException("Incorrect Mode 09 evidence field type", error);
        }
        catch (FormatException error)
        {
            throw new InvalidDataException("Mode 09 numeric evidence exceeds its field bounds", error);
        }
        catch (OverflowException error)
        {
            throw new InvalidDataException("Mode 09 numeric evidence exceeds its field bounds", error);
        }
    }

    internal static int Run(string[] args)
    {
        try
        {
            if (args.Length != 3 ||
                !args[0].Equals(Command, StringComparison.OrdinalIgnoreCase) ||
                string.IsNullOrWhiteSpace(args[1]) || string.IsNullOrWhiteSpace(args[2]))
                throw new ArgumentException(
                    "Expected saved Mode 09 CAN report and a new offline review JSON path.");
            var source = ObdJ1979BoundedEvidenceFile.Read(args[1], MaxEvidenceBytes);
            var review = Review(source);
            if (!source.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(args[1],MaxEvidenceBytes)))
                throw Invalid("source changed during review");
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(args[2], review);
            return 0;
        }
        catch (Exception error) when (error is ArgumentException or InvalidDataException or
            IOException or UnauthorizedAccessException or NotSupportedException)
        {
            Console.Error.WriteLine("J1979 Mode 09 offline replay: " + error.Message);
            return 2;
        }
    }
}
