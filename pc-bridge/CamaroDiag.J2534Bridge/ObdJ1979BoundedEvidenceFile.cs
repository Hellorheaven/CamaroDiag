namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Snapshot an untrusted J1979 evidence file through one read-only handle.
/// A preflight FileInfo.Length followed by File.ReadAllBytes is not a limit:
/// the path could be replaced or grown before the second operation.
/// A shared-read handle excludes cooperative writers during the snapshot.
/// No adapter, network link or ECU is opened by this reader.
/// </summary>
internal static class ObdJ1979BoundedEvidenceFile
{
    internal const int MaximumAllowedBytes = 3 * 1024 * 1024;

    internal static byte[] Read(string path, int maximumBytes)
    {
        ArgumentException.ThrowIfNullOrWhiteSpace(path);
        if (maximumBytes is < 2 or > MaximumAllowedBytes)
            throw new ArgumentOutOfRangeException(nameof(maximumBytes));

        using var file = new FileStream(path, FileMode.Open, FileAccess.Read,
            FileShare.Read, 4096, FileOptions.SequentialScan);
        var length = file.Length;
        if (length < 2 || length > maximumBytes)
            throw new InvalidDataException(
                "SAE J1979 evidence source has invalid or unbounded length.");

        var snapshot = new byte[checked((int)length)];
        file.ReadExactly(snapshot);
        // Detect an unexpectedly growing file rather than returning a prefix
        // whose digest would not bind to the entire persisted source.
        if (file.ReadByte() != -1 || file.Length != length)
            throw new InvalidDataException(
                "SAE J1979 evidence changed while its snapshot was read.");
        return snapshot;
    }
}
