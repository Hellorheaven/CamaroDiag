using System.Buffers.Binary;
using System.Linq;
using System.Security.Cryptography;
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
        bool vehicle_verified = false, bool permits_programming = false,
        string payload_sha256 = "")
    {
        public RepeatedReference[] repeated_references => !IsCanonical(this) ? Array.Empty<RepeatedReference>() : slots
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


    // Exact positional comparison of two candidate 92-byte payloads, with
    // identical manually chosen layout and byte order. No ECU chronologies.
    internal sealed record SlotDifference(int index, bool calibration_changed,
        bool cvn_changed, bool trailing_byte_changed);
    internal sealed record Comparison(string schema, bool header_changed,
        int[] changed_calibration_slots, int[] changed_cvn_slots, int[] changed_trailing_slots,
        bool identical_raw_layout, bool same_slot_records_regardless_of_order,
        bool reordered_records_only, bool layout_verified = false,
        bool vehicle_verified = false, bool permits_programming = false,
        string first_payload_sha256 = "", string second_payload_sha256 = "",
        int shared_cal_reference_count = 0, int shared_cal_raw_cvn_mismatch_count = 0);

    // Same canonical admission as Android: raw slot bytes, decoded fields,
    // manual interpretation and fingerprint must describe the same buffer.
    internal static bool IsCanonical(Preview preview)
    {
        if (preview.slots is not { Length: 10 } || preview.header_hex is not { Length: 4 } ||
            preview.slots.Any(s => s is null || s.raw_bytes_hex is not { Length: 18 }))
            return false;
        var packed = preview.header_hex + string.Concat(preview.slots.Select(s => s.raw_bytes_hex));
        var checkedPreview = Decode(packed, preview.layout, preview.byte_order);
        return checkedPreview is not null &&
            preview.schema == checkedPreview.schema &&
            preview.header_hex == checkedPreview.header_hex &&
            preview.event_count == checkedPreview.event_count &&
            preview.payload_sha256 == checkedPreview.payload_sha256 &&
            !preview.layout_verified && !preview.vehicle_verified && !preview.permits_programming &&
            preview.slots.SequenceEqual(checkedPreview.slots);
    }

    internal static Comparison? Compare(Preview first, Preview second)
    {
        if (first.layout != second.layout || first.byte_order != second.byte_order ||
            !IsCanonical(first) || !IsCanonical(second)) return null;
        var differences = new List<SlotDifference>();
        for (int i = 0; i < first.slots.Length; ++i)
        {
            var a = first.slots[i];
            var b = second.slots[i];
            if (a.index != i + 1 || b.index != i + 1) return null;
            bool cal = a.calibration_number != b.calibration_number;
            bool cvn = a.cvn != b.cvn;
            bool tail = a.trailing_byte != b.trailing_byte;
            if (cal || cvn || tail) differences.Add(new SlotDifference(i + 1, cal, cvn, tail));
        }
        bool header = first.header_hex != second.header_hex;
        bool sameRecords = first.slots.Select(x => x.raw_bytes_hex)
            .OrderBy(x => x, StringComparer.Ordinal).SequenceEqual(
                second.slots.Select(x => x.raw_bytes_hex).OrderBy(x => x, StringComparer.Ordinal));
        // Compare raw 32-bit values only. Matching numbers are not a
        // certified ECU calibration identity and no CVN coercion is allowed.
        var leftCal = first.slots.Where(s => s.calibration_number != 0 &&
            s.calibration_number != uint.MaxValue).GroupBy(s => s.calibration_number)
            .ToDictionary(g => g.Key, g => g.Select(s => s.cvn).OrderBy(v => v).ToArray());
        var rightCal = second.slots.Where(s => s.calibration_number != 0 &&
            s.calibration_number != uint.MaxValue).GroupBy(s => s.calibration_number)
            .ToDictionary(g => g.Key, g => g.Select(s => s.cvn).OrderBy(v => v).ToArray());
        int common = 0, mismatched = 0;
        foreach (var (cal, cvns) in leftCal)
        {
            if (!rightCal.TryGetValue(cal, out var otherCvns)) continue;
            common++;
            if (!cvns.SequenceEqual(otherCvns)) mismatched++;
        }
        return new Comparison("camarodiag-gds-calibration-history-comparison-v1", header,
            differences.Where(d => d.calibration_changed).Select(d => d.index).ToArray(),
            differences.Where(d => d.cvn_changed).Select(d => d.index).ToArray(),
            differences.Where(d => d.trailing_byte_changed).Select(d => d.index).ToArray(),
            !header && differences.Count == 0, sameRecords,
            !header && sameRecords && differences.Count > 0,
            first_payload_sha256: first.payload_sha256,
            second_payload_sha256: second.payload_sha256,
            shared_cal_reference_count: common,
            shared_cal_raw_cvn_mismatch_count: mismatched);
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
            Convert.ToHexString(bytes.AsSpan(0, 2)), layout == "global" ? bytes[0] : null, slots,
            payload_sha256: Convert.ToHexString(SHA256.HashData(bytes)).ToLowerInvariant());
    }

    internal static int Run(string[] args)
    {
        var preview = args.Length is 4 or 5 && args[0] == Command
            ? Decode(args[3], args[1], args[2]) : null;
        if (preview is null)
        {
            Console.Error.WriteLine("Usage: --inspect-gds-calibration-history per-slot|global be|le DATA_HEX [SECOND_DATA_HEX] (92 data bytes per buffer)");
            return 2;
        }
        if (args.Length == 5)
        {
            var second = Decode(args[4], args[1], args[2]);
            var comparison = second is null ? null : Compare(preview, second);
            if (comparison is null)
            {
                Console.Error.WriteLine("Invalid second calibration-history buffer.");
                return 2;
            }
            Console.WriteLine(JsonSerializer.Serialize(comparison));
        }
        else Console.WriteLine(JsonSerializer.Serialize(preview));
        return 0;
    }

    internal static void SelfTest()
    {
        // Cross-platform reference: SHA-256 of exactly 92 zero source bytes.
        const string zeroDigest = "62b14867e4e79d50673d2f7474335229f54c478f56d2a910235e1953c6d29206";
        var emptyHistory = Decode(new string('0', 184), "per-slot", "be");
        var emptyInOtherLayout = Decode(new string('0', 184), "global", "le");
        if (emptyHistory?.payload_sha256 != zeroDigest ||
            emptyInOtherLayout?.payload_sha256 != zeroDigest ||
            Compare(emptyHistory!, emptyInOtherLayout!) is not null)
            throw new InvalidOperationException("GDS buffer fingerprint cross-platform fixture failed");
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
            be.permits_programming || be.payload_sha256.Length != 64 ||
            be.payload_sha256 != le.payload_sha256 ||
            Decode(data + "00", "global", "be") is not null ||
            Decode(data, "auto", "be") is not null || Decode(data, "global", "auto") is not null ||
            Decode(new string('F', 184), "global", "be")?.slots[9].cvn != uint.MaxValue ||
            Decode("GG" + data[2..], "global", "be") is not null)
            throw new InvalidOperationException("GDS calibration history candidate preview fixture failed");

        // Construct a precise second image from the same first fixture:
        // header, slot 1 CAL, slot 1 CVN and slot 2 trailing byte.
        var edited = Convert.FromHexString(data);
        edited[0] = 4;
        edited[2] = 2;
        edited[6] = 0xAA;
        edited[19] = 5;
        var revised = Decode(Convert.ToHexString(edited), "per-slot", "be");
        var diff = revised is null || be is null ? null : Compare(be, revised);
        if (diff is null || !diff.header_changed || diff.identical_raw_layout ||
            !diff.changed_calibration_slots.SequenceEqual(new[] { 1 }) ||
            !diff.changed_cvn_slots.SequenceEqual(new[] { 1 }) ||
            !diff.changed_trailing_slots.SequenceEqual(new[] { 2 }) ||
            diff.layout_verified || diff.vehicle_verified || diff.permits_programming ||
            diff.first_payload_sha256 != be.payload_sha256 ||
            diff.second_payload_sha256 != revised!.payload_sha256 ||
            diff.first_payload_sha256 == diff.second_payload_sha256 ||
            Compare(be!, be!)?.identical_raw_layout != true ||
            Compare(be!, le!) is not null)
            throw new InvalidOperationException("GDS calibration history comparison fixture failed");

        // Alter decoded metadata without altering the underlying bytes.
        var forgedSlots = be.slots.ToArray();
        forgedSlots[0] = forgedSlots[0] with { calibration_number = 42 };
        var forged = be with { slots = forgedSlots };
        if (IsCanonical(forged) || Compare(be, forged) is not null ||
            forged.repeated_references.Length != 0 ||
            Compare(be, be with { payload_sha256 = new string('0', 64) }) is not null ||
            Compare(be, be with { permits_programming = true }) is not null ||
            Compare(le, le with { event_count = 99 }) is not null)
            throw new InvalidOperationException("GDS candidate history canonical admission fixture failed");

        var reordered = Convert.FromHexString(data);
        Array.Copy(Convert.FromHexString(data), 11, reordered, 2, 9);
        Array.Copy(Convert.FromHexString(data), 2, reordered, 11, 9);
        var moved = Decode(Convert.ToHexString(reordered), "per-slot", "be");
        var movement = moved is null || be is null ? null : Compare(be, moved);
        if (movement is null || !movement.same_slot_records_regardless_of_order ||
            !movement.reordered_records_only || movement.identical_raw_layout ||
            diff?.reordered_records_only != false)
            throw new InvalidOperationException("GDS candidate history reordering fixture failed");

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

        // Two shared raw CAL references remain visible despite moving records;
        // mismatched CVN values are counted without narrowing or identifying ECU software.
        var referenceHistory = Decode(repeatedData, "per-slot", "be");
        var changedReference = Convert.FromHexString(repeatedData);
        changedReference[16] = 2;  // slot 2 raw CVN 0x0001ACC0 -> 0x0002ACC0
        var changedHistory = Decode(Convert.ToHexString(changedReference), "per-slot", "be");
        var sharedComparison = referenceHistory is null || changedHistory is null
            ? null : Compare(referenceHistory, changedHistory);
        if (sharedComparison is null || sharedComparison.shared_cal_reference_count != 2 ||
            sharedComparison.shared_cal_raw_cvn_mismatch_count != 1 ||
            Compare(referenceHistory!, referenceHistory!)?.shared_cal_raw_cvn_mismatch_count != 0 ||
            Compare(referenceHistory!, le!) is not null)
            throw new InvalidOperationException("GDS raw CAL overlap/CVN multiplicity fixture failed");
    }
}
