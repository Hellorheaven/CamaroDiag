using System.Text;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Selected ISO 15765-4 CAN SAE J1979 Mode 09 vehicle information messages.
/// The caller provides the reassembled diagnostic application payload, not
/// individual CAN packets. Legacy J1850/K-Line message-count layouts and the
/// distinct SAE J1979-2 DID mapping are not handled here.
/// </summary>
internal static class ObdJ1979VehicleInfo
{
    internal sealed record Supported(IReadOnlyList<byte> InfoTypes, bool HasNextPage);
    internal sealed record CalibrationIds(IReadOnlyList<string> Identifiers);
    internal sealed record CalibrationVerificationNumbers(IReadOnlyList<string> HexValues);

    internal sealed record SupportedPage(byte BaseInfoType,
        IReadOnlyList<byte> InfoTypes, bool HasNextPage);

    internal static byte[] BuildSupportedPageRequest(byte baseInfoType)
    {
        ValidateSupportedPage(baseInfoType);
        return [0x09, baseInfoType];
    }

    // Historical callers for 09 00 remain supported. A later InfoType page
    // must instead be correlated with its own exact request via DecodeSupportedPage.
    internal static Supported DecodeSupported(ReadOnlySpan<byte> response)
    {
        var page = DecodeSupportedPage([0x09, 0x00], response);
        return new(page.InfoTypes, page.HasNextPage);
    }

    internal static SupportedPage DecodeSupportedPage(ReadOnlySpan<byte> request,
        ReadOnlySpan<byte> response)
    {
        if (request.Length != 2 || request[0] != 0x09)
            throw new ArgumentException("Expected a Mode 09 InfoType page request.", nameof(request));
        var baseInfoType = request[1];
        ValidateSupportedPage(baseInfoType);
        // 49 [echoed page] [four availability bytes]; no synthetic next page.
        if (response.Length != 6 || response[0] != 0x49 ||
            response[1] != baseInfoType)
            throw new InvalidDataException("Mode 09 InfoType bitmap must echo its page and contain four bytes.");
        var supported = new List<byte>(32);
        for (var bit = 0; bit < 32; bit++)
        {
            if ((response[2 + bit / 8] & (0x80 >> (bit % 8))) == 0)
                continue;
            var infoType = baseInfoType + bit + 1;
            if (infoType > byte.MaxValue)
                throw new InvalidDataException("Mode 09 InfoType bitmap extends beyond FF.");
            supported.Add((byte)infoType);
        }
        return new(baseInfoType, Array.AsReadOnly(supported.ToArray()),
            baseInfoType < 0xE0 && supported.Contains((byte)(baseInfoType + 0x20)));
    }

    private static void ValidateSupportedPage(byte baseInfoType)
    {
        if (baseInfoType > 0xE0 || baseInfoType % 0x20 != 0)
            throw new ArgumentException("Mode 09 availability pages are 00..E0, step 20.",
                nameof(baseInfoType));
    }

    internal static CalibrationIds DecodeCalibrationIds(ReadOnlySpan<byte> response)
    {
        // CAN record 49 04 count [count * 16 ASCII bytes].
        var count = ReadCount(response, 0x04, 16);
        var identifiers = new List<string>(count);
        for (var i = 0; i < count; i++)
        {
            identifiers.Add(ReadPaddedAscii(response.Slice(3 + i * 16, 16)));
        }
        return new(Array.AsReadOnly(identifiers.ToArray()));
    }

    internal static string DecodeEcuName(ReadOnlySpan<byte> response)
    {
        // J1979 Mode 09 InfoType 0A has two independently padded fields.
        if (ReadCount(response, 0x0A, 20) != 1 || response[7] != (byte)'-')
            throw new InvalidDataException("Invalid Mode 09 ECU name record.");
        var acronym = ReadPaddedAscii(response.Slice(3, 4));
        var description = ReadPaddedAscii(response.Slice(8, 15));
        return $"{acronym}-{description}";
    }

    private static string ReadPaddedAscii(ReadOnlySpan<byte> field)
    {
        var value = field.TrimEnd((byte)0);
        if (value.IsEmpty || value.IndexOfAnyExceptInRange((byte)0x20, (byte)0x7E) >= 0)
            throw new InvalidDataException("Invalid Mode 09 ASCII field or padding.");
        return Encoding.ASCII.GetString(value);
    }

    internal static CalibrationVerificationNumbers DecodeCvns(ReadOnlySpan<byte> response)
    {
        // CAN record 49 06 count [count * 4-byte CVN values].
        // Never mistake the CVN for an OEM signature or authenticated proof
        // that a calibration is the expected manufacturer image.
        var count = ReadCount(response, 0x06, 4);
        var values = new List<string>(count);
        for (var i = 0; i < count; i++)
            values.Add(Convert.ToHexString(response.Slice(3 + i * 4, 4)));
        return new(Array.AsReadOnly(values.ToArray()));
    }

    private static int ReadCount(ReadOnlySpan<byte> reply, byte infoType, int width)
    {
        if (reply.Length < 3 || reply[0] != 0x49 ||
            reply[1] != infoType)
            throw new InvalidDataException("Incorrect Mode 09 response info type.");
        var count = reply[2];
        if (reply.Length != 3 + count * width)
            throw new InvalidDataException("Mode 09 item count does not match data length.");
        return count;
    }
}
