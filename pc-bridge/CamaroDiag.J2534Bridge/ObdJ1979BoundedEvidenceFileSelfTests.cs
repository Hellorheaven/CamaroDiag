namespace CamaroDiag.J2534Bridge;

/// <summary>File-only regressions. Never opens a CAN, J2534 or ECU connection.</summary>
internal static class ObdJ1979BoundedEvidenceFileSelfTests
{
    internal static int Run()
    {
        var checks = 0;
        void Check(bool condition, string reason)
        {
            checks++;
            if (!condition)
                throw new InvalidOperationException("J1979 evidence snapshot: " + reason);
        }
        void Reject<TException>(Action action, string reason) where TException : Exception
        {
            var thrown = false;
            try { action(); }
            catch (TException) { thrown = true; }
            Check(thrown, reason);
        }
        var folder = Directory.CreateTempSubdirectory("j1979-bounded-evidence-");
        try
        {
            var file = Path.Combine(folder.FullName, "input.json");
            var small = new byte[] {0x7B, 0x7D};
            File.WriteAllBytes(file, small);
            Check(ObdJ1979BoundedEvidenceFile.Read(file, 64 * 1024)
                .SequenceEqual(small), "exact minimal two-byte snapshot.");
            Reject<ArgumentOutOfRangeException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(file, 1),
                "bounds below two bytes are refused.");
            // Invalid maximum is a caller error rather than an unbounded read.
            Reject<ArgumentOutOfRangeException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(file, ObdJ1979BoundedEvidenceFile.MaximumAllowedBytes + 1),
                "caller cannot bypass the maximum allocation limit.");
            var maximum = Enumerable.Repeat((byte)0x41, 64 * 1024).ToArray();
            File.WriteAllBytes(file, maximum);
            Check(ObdJ1979BoundedEvidenceFile.Read(file, 64 * 1024)
                .SequenceEqual(maximum), "exact 64 KiB upper bound is accepted.");
            using (var append = new FileStream(file, FileMode.Append, FileAccess.Write))
                append.WriteByte(0x42);
            Reject<InvalidDataException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(file, 64 * 1024),
                "64 KiB plus one byte is never allocated or accepted.");
            File.WriteAllBytes(file, new byte[] {0x41});
            Reject<InvalidDataException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(file, 64 * 1024),
                "incomplete one-byte sources cannot be hashed.");
            File.WriteAllBytes(file, Array.Empty<byte>());
            Reject<InvalidDataException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(file, 64 * 1024),
                "empty evidence is rejected.");
            File.Delete(file);
            Reject<FileNotFoundException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(file, 64 * 1024),
                "missing evidence does not create output.");
            Reject<ArgumentException>(() =>
                ObdJ1979BoundedEvidenceFile.Read(" ", 64 * 1024),
                "blank source path is not meaningful.");
        }
        finally
        {
            folder.Delete(recursive: true);
        }
        return checks;
    }
}
