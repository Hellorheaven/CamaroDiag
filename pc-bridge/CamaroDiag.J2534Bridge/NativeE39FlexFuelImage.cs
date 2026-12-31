using System.Buffers.Binary;
using System.Security.Cryptography;

namespace CamaroDiag.J2534Bridge;

/// <summary>Offline image preparation for the rechecked 2012 LFX experimental
/// OS and calibration layout. Editor IDs are not diagnostic DIDs. No adapter
/// is opened; the resulting file is not qualified for physical programming.</summary>
internal static class NativeE39FlexFuelImage
{
    internal const string Command = "--prepare-e39-flexfuel";
    private const string OsSha256 = "95922425E2CCEA5F4EA5E0FC5ABB6950D661952FC4564DF60A12D4BCBBC4E543";
    // Only the experimentally observed choices are offered. The 3147 source
    // also changed one threshold byte: do not copy that unrelated change.
    private sealed record Field(int Offset, int Width, IReadOnlyDictionary<string, uint> Values);
    private static readonly Dictionary<int, Field> Fields = new()
    {
        [201] = new(0x48328, 1, new Dictionary<string, uint> { ["0"] = 0, ["1"] = 1 }),
        [20220] = new(0x48329, 1, new Dictionary<string, uint> { ["0"] = 0, ["1"] = 1 }),
        [330] = new(0x29B3E, 1, new Dictionary<string, uint> { ["0"] = 0, ["1"] = 1 }),
        [3145] = new(0x4831E, 2, new Dictionary<string, uint> { ["90"] = 720, ["100"] = 800, ["110"] = 880 }),
        [3146] = new(0x4831C, 2, new Dictionary<string, uint> { ["2"] = 1310, ["5"] = 3277 }),
        [3147] = new(0x48310, 4, new Dictionary<string, uint> { ["0.2"] = 0x000CCCCD, ["1"] = 0x00400000 }),
        [3148] = new(0x48314, 4, new Dictionary<string, uint> { ["0.65"] = 0x0029999A, ["2"] = 0x00800000 })
    };

    internal static NativeE39CalibrationRepair.Result Prepare(byte[] original,
        IReadOnlyDictionary<int, string> settings)
    {
        ArgumentNullException.ThrowIfNull(original);
        ArgumentNullException.ThrowIfNull(settings);
        if (settings.Count is < 1 or > 7)
            throw new ArgumentException("Select one to seven explicit FlexFuel settings.");
        var report = NativeE39ImageInspector.Inspect(original);
        if (report.Status != NativeE39ImageInspector.Verdict.Valid || report.OsIdentifier != 12648907u ||
            !Convert.ToHexString(SHA256.HashData(original.AsSpan(0x80000))).Equals(OsSha256, StringComparison.Ordinal))
            throw new InvalidDataException("Input does not match the rechecked OS 12648907 and checksum contract.");
        // Exact experimentally edited calibration cohort B, not every E39
        // using this OS. Retain the input's VIN, boot and other calibration data.
        var markers = new (int Offset, string Value)[]
        {
            (0x20010, "12639121"), (0x24010, "12649183"),
            (0x27810, "12645286"), (0x28010, "12655337"),
            (0x38010, "12650588"), (0xCB010, "12648907")
        };
        foreach (var marker in markers)
            if (!original.AsSpan(marker.Offset, 8).SequenceEqual(System.Text.Encoding.ASCII.GetBytes(marker.Value)))
                throw new InvalidDataException("Input is not the rechecked calibration cohort.");
        var edited = (byte[])original.Clone();
        foreach (var setting in settings)
        {
            if (!Fields.TryGetValue(setting.Key, out var field) ||
                !field.Values.TryGetValue(setting.Value, out var value))
                throw new ArgumentException("Unsupported setting or experimental value: " + setting.Key);
            var expected = original.AsSpan(field.Offset, field.Width);
            uint current = field.Width switch
            {
                1 => expected[0],
                2 => BinaryPrimitives.ReadUInt16BigEndian(expected),
                4 => BinaryPrimitives.ReadUInt32BigEndian(expected),
                _ => throw new InvalidOperationException("Unsupported field width.")
            };
            // 1311 was observed incidentally in the 3147 experiment; do not
            // propagate it and do not silently normalize an unselected field.
            if (!field.Values.Values.Contains(current) && !(setting.Key == 3146 && current == 1311))
                throw new InvalidDataException("Unrecognized original encoding for setting " + setting.Key);
            var destination = edited.AsSpan(field.Offset, field.Width);
            switch (field.Width)
            {
                case 1: destination[0] = checked((byte)value); break;
                case 2: BinaryPrimitives.WriteUInt16BigEndian(destination, checked((ushort)value)); break;
                case 4: BinaryPrimitives.WriteUInt32BigEndian(destination, value); break;
            }
        }
        // Reuse the same image inspector/repair, including independent
        // readback of all six SUM/CVN pairs and preservation of other bytes.
        return NativeE39CalibrationRepair.Repair(original, edited);
    }

    internal static int Run(string[] args)
    {
        string? output = null;
        bool created = false;
        try
        {
            if (args.Length is < 4 or > 10 || !args[0].Equals(Command, StringComparison.OrdinalIgnoreCase))
                throw new ArgumentException("Usage: --prepare-e39-flexfuel original.bin NEW-target.bin 201=1 20220=1 330=1 [3145=90|100|110] [3146=2|5] [3147=0.2|1] [3148=0.65|2]");
            var input = Path.GetFullPath(args[1]);
            output = Path.GetFullPath(args[2]);
            var settings = new Dictionary<int, string>();
            foreach (var arg in args.Skip(3))
            {
                var parts = arg.Split('=');
                if (parts.Length != 2 || !int.TryParse(parts[0], out int id) ||
                    !settings.TryAdd(id, parts[1]))
                    throw new ArgumentException("Expected unique editor IDs and explicit values.");
            }
            var original = NativeE39QualifiedBenchProfile.ReadBounded(input, NativeE39ImageInspector.ImageBytes);
            var result = Prepare(original, settings);
            using (var stream = new FileStream(output, FileMode.CreateNew, FileAccess.Write, FileShare.None))
            {
                created = true;
                stream.Write(result.RepairedImage);
                stream.Flush(true);
            }
            var reread = NativeE39QualifiedBenchProfile.ReadBounded(output, NativeE39ImageInspector.ImageBytes);
            if (!reread.AsSpan().SequenceEqual(result.RepairedImage) ||
                NativeE39ImageInspector.Inspect(reread).Status != NativeE39ImageInspector.Verdict.Valid)
                throw new IOException("Output image verification failed.");
            Console.WriteLine("FlexFuel target prepared OFFLINE: " + output);
            Console.WriteLine("OS: " + result.OperatingSystemId + "; edited bytes: " + result.EditedBytesChanged +
                "; checksum fields repaired: " + result.ChecksumFieldsUpdated);
            Console.WriteLine("SHA-256: " + result.RepairedSha256);
            Console.WriteLine("No vehicle accessed. This is not a direct OBD write or a flash qualification.");
            return 0;
        }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException or
            InvalidDataException or ArgumentException or InvalidOperationException or NotSupportedException)
        {
            if (created && output is not null)
            {
                try { File.Delete(output); }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
            }
            Console.Error.WriteLine("FlexFuel image preparation failed: " + error.Message);
            return 10;
        }
    }
}
