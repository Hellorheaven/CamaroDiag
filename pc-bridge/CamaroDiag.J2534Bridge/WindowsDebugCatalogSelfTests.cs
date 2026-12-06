using System.Text.Json;

namespace CamaroDiag.J2534Bridge;

internal static class WindowsDebugCatalogSelfTests
{
    internal static void Run()
    {
        foreach (var role in new[] { "admin_accounts", "owner_functional_tests" })
        {
            using var granted = JsonDocument.Parse(JsonSerializer.Serialize(
                new Dictionary<string, bool> { [role] = true }));
            if (!DesktopOwnerGoogleAuth.HasAdministratorRole(granted.RootElement))
                throw new InvalidOperationException("Equivalent administrator role rejected.");
        }
        foreach (var invalid in new[] { "{}", "{\"license_active\":true}",
            "{\"admin_accounts\":\"true\",\"owner_functional_tests\":false}" })
        {
            using var denied = JsonDocument.Parse(invalid);
            if (DesktopOwnerGoogleAuth.HasAdministratorRole(denied.RootElement))
                throw new InvalidOperationException("Invalid administrator role accepted.");
        }
        var now = DateTimeOffset.Parse("2026-11-29T12:00:00Z");
        var pull = new WindowsDebugCatalog.Pull(117, "chore/unified-ci");
        var sha = new string('a', 40);
        object Asset(long id, string prefix, string branch = "chore/unified-ci", bool expired = false,
            long size = 100, string? nameSha = null) => new
        {
            id, name = prefix + "-pr-117-" + (nameSha ?? sha), expired, size_in_bytes = size,
            created_at = "2026-11-28T12:00:00Z", expires_at = "2026-12-28T12:00:00Z",
            workflow_run = new { id = 123, head_branch = branch, head_sha = sha }
        };
        const string windows = "CamaroDiag-J2534-Bridge-debug-x64";
        using var mixed = JsonDocument.Parse(JsonSerializer.Serialize(new[]
        {
            Asset(1, "CamaroDiag-debug"), Asset(2, windows, branch: "main"),
            Asset(3, windows, expired: true), Asset(4, windows, size: 0),
            Asset(5, windows, nameSha: new string('b', 40)), Asset(6, windows),
            Asset(7, "CamaroDiag-J2534-Bridge-debug-x86"),
            Asset(8, "CamaroDiag-J2534-Bridge-debug")
        }));
        var result = WindowsDebugCatalog.SelectArtifact(mixed.RootElement, pull, now, "x64");
        if (result is null || result.Id != 6 || result.BrowserUrl !=
            "https://github.com/Hellorheaven/CamaroDiag/actions/runs/123/artifacts/6")
            throw new InvalidOperationException("Windows-only Debug filtering failed.");
        if (WindowsDebugCatalog.SelectArtifact(mixed.RootElement, pull, now.AddMonths(2), "x64") is not null ||
            WindowsDebugCatalog.SelectArtifact(mixed.RootElement, pull with { Number = 116 }, now, "x64") is not null)
            throw new InvalidOperationException("Expired or unrelated Windows Debug accepted.");
        if (WindowsDebugCatalog.SelectArtifact(mixed.RootElement, pull, now, "x86")?.Id != 7 ||
            WindowsDebugCatalog.SelectArtifact(mixed.RootElement, pull, now, "arm64") is not null)
            throw new InvalidOperationException("Windows Debug architecture isolation failed.");
    }
}
