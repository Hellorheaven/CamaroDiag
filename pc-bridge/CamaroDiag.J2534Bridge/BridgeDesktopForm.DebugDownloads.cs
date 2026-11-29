using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.Resources;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private static readonly ResourceManager DebugResources =
        new("CamaroDiag.J2534Bridge.WindowsDebugDownloads", typeof(BridgeDesktopForm).Assembly);
    private static string DebugText(string key) =>
        DebugResources.GetString(key, CultureInfo.CurrentUICulture) ?? key;

    private readonly Label debugBuildAuthStatus = new() { AutoSize = true, Dock = DockStyle.Fill };
    private readonly Button debugBuildGoogleSignIn = Button(DebugText("SignIn"));
    private readonly Button debugBuildRefresh = Button(DebugText("Refresh"));
    private readonly Button debugBuildWindowsOpen = Button(DebugText("Download"));
    private readonly TextBox debugBuildResults = new()
    {
        Multiline = true, ScrollBars = ScrollBars.Vertical, ReadOnly = true,
        Dock = DockStyle.Fill, Font = new Font("Consolas", 9.5f)
    };
    private WindowsDebugCatalog.Artifact? currentWindowsDebug;
    private bool debuggingBuildRefreshInProgress;
    private bool debuggingBuildSignInInProgress;
    private int debugSessionGeneration;

    private void AddDebugDownloadsSection(TableLayoutPanel panel)
    {
        Row(panel, DebugText("PrivateAccount"), debugBuildAuthStatus, debugBuildGoogleSignIn, 56);
        WideRow(panel, debugBuildRefresh, 43);
        WideRow(panel, debugBuildWindowsOpen, 47);
        WideRow(panel, debugBuildResults, 130);
        debugBuildGoogleSignIn.Click += async (_, _) =>
        {
            if (debuggingBuildRefreshInProgress || debuggingBuildSignInInProgress) return;
            debuggingBuildSignInInProgress = true;
            debugBuildGoogleSignIn.Enabled = false;
            try
            {
                await FunctionalGoogleSignInAsync();
                UpdateDebugBuildAuthentication();
                if (DateTimeOffset.UtcNow < functionalAuthorizedUntil)
                    await RefreshDebugBuildsAsync();
            }
            finally
            {
                debuggingBuildSignInInProgress = false;
                if (!IsDisposed && !Disposing) debugBuildGoogleSignIn.Enabled = true;
            }
        };
        debugBuildRefresh.Click += async (_, _) => await RefreshDebugBuildsAsync();
        debugBuildWindowsOpen.Click += (_, _) => OpenDebugArtifact();
        var timer = new System.Windows.Forms.Timer { Interval = 1000 };
        timer.Tick += (_, _) => UpdateDebugBuildAuthentication();
        timer.Start();
        Disposed += (_, _) => timer.Dispose();
        UpdateDebugBuildAuthentication();
    }

    private void UpdateDebugBuildAuthentication()
    {
        if (IsDisposed || Disposing) return;
        var allowed = DateTimeOffset.UtcNow < functionalAuthorizedUntil;
        debugBuildAuthStatus.Text = DebugText(allowed ? "Authorized" : "NotAuthorized");
        if (!allowed)
        {
            if (currentWindowsDebug is not null || debugBuildResults.Text.Length > 0)
                debugSessionGeneration++;
            currentWindowsDebug = null;
            debugBuildResults.Clear();
        }
        debugBuildRefresh.Visible = debugBuildWindowsOpen.Visible = debugBuildResults.Visible = allowed;
        debugBuildRefresh.Enabled = allowed && !debuggingBuildRefreshInProgress;
        debugBuildWindowsOpen.Enabled = allowed && !debuggingBuildRefreshInProgress &&
            currentWindowsDebug?.ExpiresAt > DateTimeOffset.UtcNow;
    }

    private async Task RefreshDebugBuildsAsync()
    {
        if (debuggingBuildRefreshInProgress || DateTimeOffset.UtcNow >= functionalAuthorizedUntil) return;
        var expiry = functionalAuthorizedUntil;
        var generation = debugSessionGeneration;
        debuggingBuildRefreshInProgress = true;
        currentWindowsDebug = null;
        UpdateDebugBuildAuthentication();
        debugBuildResults.Text = DebugText("Searching");
        try
        {
            var result = await WindowsDebugCatalog.FetchAsync();
            if (IsDisposed || Disposing || expiry != functionalAuthorizedUntil ||
                generation != debugSessionGeneration || DateTimeOffset.UtcNow >= expiry) return;
            currentWindowsDebug = result;
            debugBuildResults.Text = result is null ? DebugText("Empty") :
                string.Format(CultureInfo.CurrentCulture, DebugText("Details"),
                    result.Sha[..12], result.CreatedAt.ToString("u"), result.ExpiresAt.ToString("u"));
        }
        catch (Exception)
        {
            if (!IsDisposed && !Disposing && expiry == functionalAuthorizedUntil &&
                generation == debugSessionGeneration && DateTimeOffset.UtcNow < expiry)
                debugBuildResults.Text = DebugText("Error");
        }
        finally
        {
            debuggingBuildRefreshInProgress = false;
            UpdateDebugBuildAuthentication();
        }
    }

    private void OpenDebugArtifact()
    {
        var item = currentWindowsDebug;
        if (item is null || DateTimeOffset.UtcNow >= functionalAuthorizedUntil ||
            item.ExpiresAt <= DateTimeOffset.UtcNow)
        {
            UpdateDebugBuildAuthentication();
            ShowError(DebugText("Unavailable"));
            return;
        }
        try { Process.Start(new ProcessStartInfo(item.BrowserUrl) { UseShellExecute = true }); }
        catch (Exception) { ShowError(DebugText("Error")); }
    }
}
