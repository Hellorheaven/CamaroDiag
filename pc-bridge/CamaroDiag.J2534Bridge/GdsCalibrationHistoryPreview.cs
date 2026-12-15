using System.Buffers.Binary;
using System.Linq;
using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

// Candidate offline data layout only; never opens an adapter or performs I/O to an ECU.
internal static class GdsCalibrationHistoryPreview
{
    internal const string Command = "--inspect-gds-calibration-history";
    internal sealed record Slot(int index, uint calibration_number, uint cvn, string cvn_hex,
        string raw_bytes_hex, int trailing_byte, int? counter);
    internal sealed record Preview(string schema, string layout, string byte_order, string header_hex,
        int? event_count, Slot[] slots, bool layout_verified = false,
        bool vehicle_verified = false, bool permits_programming = false)
    {
        public RepeatedReference[] repeated_references => slots
            .Where(s => s.calibration_number != 0 && s.calibration_number != uint.MaxValue)
            .GroupBy(s => s.calibration_number)
            .Where(g => g.Count() > 1)
            .Select(g => new RepeatedReference(g.Key, g.Select(s => s.index).ToArray(),
                g.Select(s => s.cvn).Distinct().ToArray())).ToArray();
    }
    // Raw comparisons only: neither the layout nor an installed calibration is verified.
    internal sealed record RepeatedReference(uint calibration_number, int[] slot_indices, uint[] distinct_cvns)
    {
        public string[] cvns_hex => distinct_cvns.Select(v => v.ToString("X8")).ToArray();
        public bool has_different_raw_cvns => distinct_cvns.Length > 1;
    }

    internal static Preview? Decode(string input, string layout, string order)
    {
        if (input.Length > 1024 || layout is not ("per-slot" or "global") ||
            order is not ("be" or "le")) return null;
        var compact = new StringBuilder(184);
        foreach (char c in input)
        {
            if (c is ' ' or '\t' or '\r' or '\n') continue;
            if (compact.Length == 184 || !Uri.IsHexDigit(c)) return null;
            compact.Append(c);
        }
        if (compact.Length != 184) return null;
        byte[] bytes = Convert.FromHexString(compact.ToString());
        uint U32(int offset) => order == "be"
            ? BinaryPrimitives.ReadUInt32BigEndian(bytes.AsSpan(offset, 4))
            : BinaryPrimitives.ReadUInt32LittleEndian(bytes.AsSpan(offset, 4));
        var slots = new Slot[10];
        for (int i = 0; i < slots.Length; ++i)
        {
            int offset = 2 + i * 9;
            int tail = bytes[offset + 8];
            uint cvn = U32(offset + 4);
            slots[i] = new Slot(i + 1, U32(offset), cvn, cvn.ToString("X8"),
                Convert.ToHexString(bytes.AsSpan(offset, 9)), tail,
                layout == "per-slot" ? tail : null);
        }
        return new Preview("camarodiag-gds-calibration-history-preview-v1", layout, order,
            Convert.ToHexString(bytes.AsSpan(0, 2)), layout == "global" ? bytes[0] : null, slots);
    }

    internal static int Run(string[] args)
    {
        var preview = args.Length == 4 && args[0] == Command
            ? Decode(args[3], args[1], args[2]) : null;
        if (preview is null)
        {
            Console.Error.WriteLine("Usage: --inspect-gds-calibration-history per-slot|global be|le DATA_HEX (92 data bytes only)");
            return 2;
        }
        Console.WriteLine(JsonSerializer.Serialize(preview));
        return 0;
    }

    internal static void SelfTest()
    {
        string data = "035501020304FEDCBA9807" + new string('0', 160) + "09";
        var be = Decode(data, "per-slot", "be");
        var le = Decode(data, "global", "le");
        if (be is null || le is null || be.header_hex != "0355" ||
            be.slots.Length != 10 || be.slots[0].calibration_number != 0x01020304 ||
            be.slots[0].cvn_hex != "FEDCBA98" || be.slots[0].counter != 7 ||
            be.slots[9].counter != 9 || be.event_count is not null ||
            le.event_count != 3 || le.slots[0].calibration_number != 0x04030201 ||
            le.slots[0].cvn_hex != "98BADCFE" || le.slots[0].counter is not null ||
            le.slots[0].trailing_byte != 7 || be.layout_verified || be.vehicle_verified ||
            be.permits_programming || Decode(data + "00", "global", "be") is not null ||
            Decode(data, "auto", "be") is not null || Decode(data, "global", "auto") is not null ||
            Decode(new string('F', 184), "global", "be")?.slots[9].cvn != uint.MaxValue ||
            Decode("GG" + data[2..], "global", "be") is not null)
            throw new InvalidOperationException("GDS calibration history candidate preview fixture failed");

        string repeatedData = "0000" + "010203040000ACC000" + "010203040001ACC000" +
            "010203040000ACC001" + "050607080000000000" + "05060708FFFFFFFF00" +
            string.Concat(Enumerable.Repeat("000000000000000000", 3)) +
            string.Concat(Enumerable.Repeat("FFFFFFFFFFFFFFFF00", 2));
        var repeated = Decode(repeatedData, "per-slot", "be")?.repeated_references;
        if (repeated is null || repeated.Length != 2 ||
            repeated[0].calibration_number != 0x01020304 ||
            !repeated[0].slot_indices.SequenceEqual(new[] { 1, 2, 3 }) ||
            !repeated[0].cvns_hex.SequenceEqual(new[] { "0000ACC0", "0001ACC0" }) ||
            !repeated[0].has_different_raw_cvns ||
            !repeated[1].cvns_hex.SequenceEqual(new[] { "00000000", "FFFFFFFF" }) ||
            !repeated[1].has_different_raw_cvns)
            throw new InvalidOperationException("GDS repeated calibration reference fixture failed");
    }
}
