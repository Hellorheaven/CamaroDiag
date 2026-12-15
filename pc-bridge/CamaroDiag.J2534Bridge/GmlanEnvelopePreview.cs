using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

// Offline review of a caller-supplied assembled application PDU only.
// No address inference, matching, adapter access or command generation.
internal static class GmlanEnvelopePreview
{
    internal const string Command = "--inspect-gmlan-envelope";
    internal sealed record Preview(string schema, string direction, string kind, string raw_hex,
        string? candidate_history_body_hex, bool paired = false, bool layout_verified = false,
        bool vehicle_verified = false, bool permits_transmission = false);
    internal static Preview? Decode(string direction, string input)
    {
        if (direction is not ("tx" or "rx") || input.Length > 16384) return null;
        var compact = new StringBuilder(Math.Min(input.Length, 8190));
        foreach (char c in input)
        {
            if (c is ' ' or '\t' or '\r' or '\n') continue;
            if (compact.Length == 8190 || !Uri.IsHexDigit(c)) return null;
            compact.Append(char.ToUpperInvariant(c));
        }
        if (compact.Length < 2 || compact.Length % 2 != 0) return null;
        string raw = compact.ToString();
        var p = Convert.FromHexString(raw);
        string? kind = direction == "tx" ? p[0] switch
        {
            0x1A when p.Length == 2 => "READ_1A_REQUEST",
            0xA9 when p.Length >= 2 => "DTC_REQUEST",
            0xAE when p.Length >= 2 => "CONTROL_AE_REQUEST",
            0x2C when p.Length >= 2 => "DYNAMIC_2C_REQUEST",
            _ => null
        } : p[0] switch
        {
            0x5A when p.Length == 94 && p[1] == 0x29 => "HISTORY_BUFFER_CANDIDATE",
            0x5A when p.Length >= 2 => "READ_5A_REPLY",
            0xE9 => "DTC_REPLY_CANDIDATE",
            0xEE => "CONTROL_EE_REPLY_CANDIDATE",
            0x6C when p.Length >= 2 => "DYNAMIC_6C_REPLY_CANDIDATE",
            0x7F when p.Length == 3 && (p[1] is 0x1A or 0xA9 or 0xAE or 0x2C) && p[2] != 0 => "NEGATIVE_REPLY",
            _ => null
        };
        return new Preview("camarodiag-gmlan-envelope-preview-v1", direction, kind ?? "UNCLASSIFIED", raw,
            kind == "HISTORY_BUFFER_CANDIDATE" ? raw[4..] : null);
    }

    internal static int Run(string[] args)
    {
        var result = args.Length == 3 && args[0] == Command ? Decode(args[1], args[2]) : null;
        if (result is null)
        {
            Console.Error.WriteLine("Usage: --inspect-gmlan-envelope tx|rx DATA_HEX (assembled application payload only)");
            return 2;
        }
        Console.WriteLine(JsonSerializer.Serialize(result));
        return 0;
    }

    internal static void SelfTest()
    {
        var body = new string('F', 184);
        var h = Decode("rx", "5a29" + body);
        if (h is null || h.kind != "HISTORY_BUFFER_CANDIDATE" || h.candidate_history_body_hex != body ||
            h.paired || h.layout_verified || h.vehicle_verified || h.permits_transmission ||
            Decode("rx", "5A29" + body + "00")?.candidate_history_body_hex is not null ||
            Decode("tx", "ae 01")?.kind != "CONTROL_AE_REQUEST" ||
            Decode("rx", "EE01")?.kind != "CONTROL_EE_REPLY_CANDIDATE" ||
            Decode("rx", "7FA978")?.kind != "NEGATIVE_REPLY" ||
            Decode("tx", "2C03")?.kind != "DYNAMIC_2C_REQUEST" ||
            Decode("tx", "2C01F20003")?.kind != "DYNAMIC_2C_REQUEST" ||
            Decode("rx", "6C03")?.kind != "DYNAMIC_6C_REPLY_CANDIDATE" ||
            Decode("rx", "6C01F200")?.kind != "DYNAMIC_6C_REPLY_CANDIDATE" ||
            Decode("rx", "7F2C78")?.kind != "NEGATIVE_REPLY" ||
            Decode("rx", "7F2C00")?.kind != "UNCLASSIFIED" ||
            Decode("tx", "2C")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "6C")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "2C03")?.kind != "UNCLASSIFIED" ||
            Decode("rx", "AE01")?.kind != "UNCLASSIFIED" ||
            Decode("tx", "1A")?.kind != "UNCLASSIFIED" ||
            Decode("unknown", "A901") is not null || Decode("tx", "X1") is not null ||
            Decode("rx", new string('0', 8192)) is not null)
            throw new InvalidOperationException("GMLAN envelope offline fixture failed");
    }
}
