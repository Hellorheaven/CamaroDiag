using System.Diagnostics;
using System.Net.Http.Headers;
using System.Reflection;
using System.Security.Cryptography;
using System.Text.RegularExpressions;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

/// <summary>
/// Native updater for the official CamaroDiag Windows setup packages.
/// The UI initiates checks and confirms an update; neither a third-party
/// ECU programmer nor an arbitrary installer URL can be invoked.
/// </summary>
internal static class BridgeUpdateManager
{
    private const string Api = "https://api.github.com/repos/Hellorheaven/CamaroDiag/releases/latest";
    private const long MaximumInstallerBytes = 256L * 1024 * 1024;
    private static readonly HttpClient Http = CreateHttp();

    internal sealed record Candidate(Version Current, Version Latest,
        string Architecture, Uri InstallerUrl, string FileName, long Size, string Sha256);

    internal static Version InstalledVersion
    {
        get
        {
            var version = Assembly.GetExecutingAssembly().GetName().Version ??
                new Version(0, 0, 0);
            return new Version(version.Major, version.Minor, Math.Max(0, version.Build));
        }
    }

    private static HttpClient CreateHttp()
    {
        var client = new HttpClient { Timeout = TimeSpan.FromMinutes(2) };
        client.DefaultRequestHeaders.UserAgent.Add(
            new ProductInfoHeaderValue("CamaroDiag-J2534-Bridge", "1.0"));
        client.DefaultRequestHeaders.Accept.Add(
            new MediaTypeWithQualityHeaderValue("application/vnd.github+json"));
        return client;
    }

    internal static async Task<Candidate?> CheckLatestAsync(
        CancellationToken cancellationToken = default)
    {
        var arch = RuntimeInformation.ProcessArchitecture switch
        {
            Architecture.X64 => "win-x64",
            Architecture.X86 => "win-x86",
            _ => null
        };
        if (arch is null) return null;
        // APK-only releases must not hide a compatible Windows release.
        // Bound the search to 100 published releases; never install another product.
        using var response = await Http.GetAsync(Api.Replace("/latest", "?per_page=100"),
            cancellationToken);
        response.EnsureSuccessStatusCode();
        await using var remote = await response.Content.ReadAsStreamAsync(cancellationToken);
        using var document = await JsonDocument.ParseAsync(remote,
            cancellationToken: cancellationToken);
        return SelectCandidate(document.RootElement, InstalledVersion, arch);
    }

    internal static Candidate? SelectCandidate(JsonElement releases, Version current, string arch)
    {
        if (arch is not ("win-x64" or "win-x86")) return null;
        if (releases.ValueKind != JsonValueKind.Array)
            throw new InvalidDataException("Invalid CamaroDiag release catalogue.");
        Candidate? best = null;
        var expected = $"CamaroDiag-J2534-Bridge-Setup-release-{arch}.exe";
        foreach (var root in releases.EnumerateArray())
        {
            if (root.GetProperty("draft").GetBoolean() ||
                root.GetProperty("prerelease").GetBoolean()) continue;
            var tag = root.GetProperty("tag_name").GetString();
            if (tag is null || !tag.StartsWith('v') ||
                !Version.TryParse(tag[1..], out var release) ||
                release.Build < 0 || release.Revision >= 0 ||
                tag != $"v{release.Major}.{release.Minor}.{release.Build}") continue;
            if (release <= current || (best is not null && release <= best.Latest)) continue;
            foreach (var asset in root.GetProperty("assets").EnumerateArray())
            {
                if (!string.Equals(asset.GetProperty("name").GetString(), expected,
                    StringComparison.Ordinal)) continue;
                var url = asset.GetProperty("browser_download_url").GetString();
                var canonical = $"https://github.com/Hellorheaven/CamaroDiag/releases/download/{tag}/{expected}";
                if (!string.Equals(url, canonical, StringComparison.Ordinal))
                    throw new InvalidDataException("Invalid official Windows installer URL.");
                if (!asset.TryGetProperty("size", out var sizeElement) ||
                    !sizeElement.TryGetInt64(out var size) || size < 1024 || size > MaximumInstallerBytes ||
                    !asset.TryGetProperty("digest", out var digestElement) ||
                    digestElement.ValueKind != JsonValueKind.String ||
                    digestElement.GetString() is not string digest ||
                    !Regex.IsMatch(digest, @"\Asha256:[a-f0-9]{64}\z", RegexOptions.CultureInvariant))
                    continue;
                best = new Candidate(current, release, arch, new Uri(canonical), expected, size, digest[7..]);
                break;
            }
        }
        return best;
    }

    internal static async Task<string> DownloadAndScheduleInstallAsync(
        Candidate candidate, CancellationToken cancellationToken = default)
    {
        ArgumentNullException.ThrowIfNull(candidate);
        var expectedArchitecture = RuntimeInformation.ProcessArchitecture switch
        {
            Architecture.X64 => "win-x64",
            Architecture.X86 => "win-x86",
            _ => null
        };
        if (candidate.Architecture != expectedArchitecture || candidate.Size < 1024 ||
            candidate.Size > MaximumInstallerBytes || !Regex.IsMatch(candidate.Sha256, @"\A[a-f0-9]{64}\z") ||
            candidate.Latest <= InstalledVersion ||
            candidate.InstallerUrl.AbsoluteUri !=
                $"https://github.com/Hellorheaven/CamaroDiag/releases/download/v{candidate.Latest}/{candidate.FileName}" ||
            candidate.Architecture is not ("win-x64" or "win-x86") ||
            candidate.FileName !=
                $"CamaroDiag-J2534-Bridge-Setup-release-{candidate.Architecture}.exe")
            throw new UnauthorizedAccessException("Unapproved CamaroDiag Windows update package.");

        var temp = Path.Combine(Path.GetTempPath(),
            $"CamaroDiag-Bridge-{candidate.Architecture}-{candidate.Latest}-{Guid.NewGuid():N}.exe");
        var script = Path.Combine(Path.GetTempPath(),
            $"CamaroDiag-Bridge-Update-{Guid.NewGuid():N}.ps1");

        var started = false;
        try
        {
            using (var response = await Http.GetAsync(candidate.InstallerUrl,
                HttpCompletionOption.ResponseHeadersRead, cancellationToken))
            {
                response.EnsureSuccessStatusCode();
                if (response.RequestMessage?.RequestUri?.Scheme != Uri.UriSchemeHttps ||
                    (response.Content.Headers.ContentLength is long declared && declared != candidate.Size))
                    throw new InvalidDataException("Installer metadata or HTTPS redirect is invalid.");
                await using var stream = new FileStream(temp, FileMode.CreateNew,
                    FileAccess.Write, FileShare.None, 65536, FileOptions.WriteThrough);
                await using var remote = await response.Content.ReadAsStreamAsync(cancellationToken);
                var buffer = new byte[65536];
                long total = 0;
                using var hash = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
                while (true)
                {
                    var count = await remote.ReadAsync(buffer, cancellationToken);
                    if (count == 0) break;
                    total += count;
                    if (total > candidate.Size)
                        throw new InvalidDataException("Installer exceeds the declared size.");
                    hash.AppendData(buffer, 0, count);
                    await stream.WriteAsync(buffer.AsMemory(0, count), cancellationToken);
                }
                await stream.FlushAsync(cancellationToken);
                stream.Flush(flushToDisk: true);
                if (total != candidate.Size || !CryptographicOperations.FixedTimeEquals(
                    hash.GetHashAndReset(), Convert.FromHexString(candidate.Sha256)))
                    throw new InvalidDataException("Installer length or SHA-256 mismatch.");
            }

            // A downloaded error page must not be launched as a Windows setup.
            using (var binary = File.OpenRead(temp))
            {
                if (binary.ReadByte() != 'M' || binary.ReadByte() != 'Z')
                    throw new InvalidDataException("Downloaded file is not a Windows executable.");
            }

            var destination = AppContext.BaseDirectory.TrimEnd(Path.DirectorySeparatorChar);
            var log = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "CamaroDiag", "Bridge-update.log");
            Directory.CreateDirectory(Path.GetDirectoryName(log)!);

            static string Ps(string value) => value.Replace("'", "''");
            var code = "$ErrorActionPreference='Stop'\n" +
                $"$log='{Ps(log)}'\n" +
                "try {\n" +
                $"  Wait-Process -Id {Environment.ProcessId} -ErrorAction SilentlyContinue\n" +
                $"  $installer='{Ps(temp)}'\n" +
                $"  $target='{Ps(destination)}'\n" +
                $"  if ((Get-Item -LiteralPath $installer).Length -ne {candidate.Size} -or (Get-FileHash -LiteralPath $installer -Algorithm SHA256).Hash -ne '{candidate.Sha256}') {{ throw 'Installer integrity changed' }}\n" +
                "  $arguments=@('/SILENT','/NORESTART',('/DIR=' + [char]34 + $target + [char]34))\n" +
                "  $result=Start-Process -FilePath $installer -ArgumentList $arguments -PassThru -Wait\n" +
                "  if ($result.ExitCode -ne 0) { throw ('Installer exit code: ' + $result.ExitCode) }\n" +
                "  Set-Content -Path $log -Value 'Mise à jour CamaroDiag installée.'\n" +
                "} catch { Set-Content -Path $log -Value ('Échec mise à jour : ' + $_.Exception.Message) }\n" +
                $"finally {{ Remove-Item '{Ps(temp)}' -Force -ErrorAction SilentlyContinue; " +
                $"Remove-Item '{Ps(script)}' -Force -ErrorAction SilentlyContinue }}\n";
            await File.WriteAllTextAsync(script, code, Encoding.UTF8, cancellationToken);

            var start = new ProcessStartInfo("powershell.exe")
            {
                UseShellExecute = false, CreateNoWindow = true,
                WindowStyle = ProcessWindowStyle.Hidden,
                WorkingDirectory = destination
            };
            foreach (var arg in new[]
            {
                "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden", "-File", script
            })
                start.ArgumentList.Add(arg);
            var process = Process.Start(start);
            if (process is null)
                throw new IOException("Could not launch the Windows update assistant.");
            process.Dispose();
            started = true;
            return log; // Caller must now exit so the setup can replace files.
        }
        finally
        {
            if (!started)
            {
                try { File.Delete(temp); } catch (IOException) { }
                try { File.Delete(script); } catch (IOException) { }
            }
        }
    }

    internal const string ConnectorBinaryName="CamaroDiag-Connecteur-firmware.bin";
    internal sealed record ConnectorImage(string Url,int Size,string Sha256);
    internal static ConnectorImage? SelectConnectorImage(JsonElement releases,string expectedCommit)
    {
        var expectedTag = "v" + InstalledVersion;
        if(!Regex.IsMatch(expectedCommit,@"\A[a-f0-9]{40}\z"))return null;
        foreach(var release in releases.EnumerateArray()){
            if(release.GetProperty("draft").GetBoolean()||release.GetProperty("prerelease").GetBoolean())continue;
            var tag=release.GetProperty("tag_name").GetString()??"";
            var commit=release.GetProperty("target_commitish").GetString()??"";
            if(tag!=expectedTag||!string.Equals(commit,expectedCommit,StringComparison.Ordinal))continue;
            foreach(var asset in release.GetProperty("assets").EnumerateArray()){
                if(asset.GetProperty("name").GetString()!=ConnectorBinaryName)continue;
                var url=$"https://github.com/Hellorheaven/CamaroDiag/releases/download/{tag}/{ConnectorBinaryName}";
                if(asset.GetProperty("browser_download_url").GetString()!=url||
                    !asset.GetProperty("size").TryGetInt32(out int size)||size<24||
                    size>CamaroDiagConnectors.Windows.Esp32FirmwareIntegrity.MaxImageBytes||
                    !asset.TryGetProperty("digest",out var field)||field.ValueKind!=JsonValueKind.String||
                    field.GetString() is not string digest||!Regex.IsMatch(digest,@"\Asha256:[a-f0-9]{64}\z"))continue;
                return new(url,size,digest[7..]);
            }
        }
        return null;
    }
    private static async Task<string> FetchOfficialTagCommitAsync(string tag,CancellationToken token)
    {
        if(!Regex.IsMatch(tag,@"\Av[0-9]+\.[0-9]+\.[0-9]+\z"))
            throw new InvalidDataException("Invalid official connector release tag.");
        var url=$"https://api.github.com/repos/Hellorheaven/CamaroDiag/git/ref/tags/{Uri.EscapeDataString(tag)}";
        using var response=await Http.GetAsync(url,token);
        response.EnsureSuccessStatusCode();
        await using var remote=await response.Content.ReadAsStreamAsync(token);
        using var document=await JsonDocument.ParseAsync(remote,cancellationToken:token);
        var root=document.RootElement;
        if(root.GetProperty("ref").GetString()!="refs/tags/"+tag)
            throw new InvalidDataException("GitHub returned a different connector release tag.");
        var target=root.GetProperty("object");
        if(target.GetProperty("type").GetString()!="commit")
            throw new InvalidDataException("Official connector release tag is not a lightweight commit tag.");
        var commit=target.GetProperty("sha").GetString()??"";
        if(!Regex.IsMatch(commit,@"\A[a-f0-9]{40}\z"))
            throw new InvalidDataException("Official connector release tag has an invalid commit identifier.");
        return commit;
    }

    private static async Task<byte[]> FetchConnectorBytes(string url,int limit,CancellationToken token)
    {
        using var response=await Http.GetAsync(url,HttpCompletionOption.ResponseHeadersRead,token);
        response.EnsureSuccessStatusCode();
        if(response.RequestMessage?.RequestUri?.Scheme!=Uri.UriSchemeHttps||
            response.Content.Headers.ContentLength>limit)throw new IOException("Invalid firmware download metadata");
        await using var remote=await response.Content.ReadAsStreamAsync(token);
        using var output=new MemoryStream();
        var buffer=new byte[32768];
        while(true){
            int n=await remote.ReadAsync(buffer,token);
            if(n==0)break;
            if(n>limit-output.Length)throw new IOException("Firmware download exceeds bound");
            output.Write(buffer,0,n);
        }
        return output.ToArray();
    }
    internal static async Task<(byte[] Image,byte[] Digest)> DownloadConnectorFirmwareAsync(CancellationToken token)
    {
        var metadata=await FetchConnectorBytes(Api.Replace("/latest","?per_page=20"),1024*1024,token);
        using var json=JsonDocument.Parse(metadata);
        var expectedCommit=await FetchOfficialTagCommitAsync("v"+InstalledVersion,token);
        var selected=SelectConnectorImage(json.RootElement,expectedCommit)??throw new IOException("Official connector binary unavailable or not built from the tagged release commit");
        var bytes=await FetchConnectorBytes(selected.Url,selected.Size,token);
        var digest=Convert.FromHexString(selected.Sha256);
        if(bytes.Length!=selected.Size||!CryptographicOperations.FixedTimeEquals(SHA256.HashData(bytes),digest))
            throw new IOException("Firmware SHA-256 mismatch");
        return (bytes,digest);
    }

    // Backward-compatible explicit CLI mode. Default GUI startup does not
    // ask questions in a hidden console or perform unsolicited updates.
    public static async Task<bool> CheckAndOfferUpdateAsync()
    {
        try
        {
            var candidate = await CheckLatestAsync();
            if (candidate is null) return false;
            Console.WriteLine($"CamaroDiag Windows: {candidate.Current} -> {candidate.Latest}");
            Console.Write("Download and install official update? [y/N]: ");
            if (Console.ReadLine()?.Trim().ToLowerInvariant() is not ("y" or "yes"))
                return false;
            await DownloadAndScheduleInstallAsync(candidate);
            return true;
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine("Update check unavailable: " + ex.Message);
            return false;
        }
    }
}
