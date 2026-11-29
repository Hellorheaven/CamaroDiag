using System.Drawing;
using System.Globalization;
using System.Text;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private readonly Button functionalRunMode09 = Button(J1979RecipeText("Mode09Run"));
    private readonly Button functionalReviewMode09 = Button(J1979RecipeText("Mode09Review"));

    /// <summary>
    /// Independent review of a saved Windows, Linux or Android Mode 09 report.
    /// No adapter is enumerated and no ECU frame is sent from this workflow.
    /// </summary>
    private async Task ReviewWindowsMode09Async()
    {
        if (busy || functionalCancellation is not null || IsDisposed || Disposing)
            return;
        using var input = new OpenFileDialog
        {
            Filter = J1979RecipeText("JsonFilter"),
            Title = J1979RecipeText("Mode09Review"),
            CheckFileExists = true, Multiselect = false
        };
        if (input.ShowDialog(this) != DialogResult.OK)
            return;
        using var output = new SaveFileDialog
        {
            Filter = J1979RecipeText("JsonFilter"),
            Title = J1979RecipeText("Mode09Review"),
            FileName = "CamaroDiag_Mode09_OfflineReview.json",
            AddExtension = true, DefaultExt = "json", OverwritePrompt = false
        };
        if (output.ShowDialog(this) != DialogResult.OK)
            return;
        var original = input.FileName;
        var destination = output.FileName;
        try
        {
            var report = await Task.Run(() =>
            {
                // Read no more than 64 KiB. Even if another process grows the
                // source after the FileInfo check, a second byte is rejected.
                using var stream = new FileStream(original, FileMode.Open,
                    FileAccess.Read, FileShare.Read);
                if (stream.Length is < 2 or > 64 * 1024)
                    throw new InvalidDataException("Mode 09 evidence size limit.");
                var bytes = new byte[checked((int)stream.Length)];
                stream.ReadExactly(bytes);
                if (stream.ReadByte() != -1)
                    throw new InvalidDataException("Mode 09 evidence changed during reading.");
                return ObdJ1979Mode09EvidenceReview.Review(bytes);
            });
            if (IsDisposed || Disposing)
                return;
            // FileMode.CreateNew refuses an existing file even if it appeared
            // while the user was selecting the output destination.
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(destination, report);
            functionalResults.Text = J1979RecipeText("Mode09ReviewSaved") +
                Environment.NewLine + destination +
                Environment.NewLine + J1979RecipeText("Mode09Limits");
        }
        catch (Exception failure) when (failure is ArgumentException or IOException or
            InvalidDataException or UnauthorizedAccessException or
            System.Text.Json.JsonException or NotSupportedException)
        {
            if (!IsDisposed && !Disposing)
                functionalResults.Text = J1979RecipeText("Mode09ReviewFailed");
        }
    }

    /// <summary>
    /// Read-only, operator-initiated Mode 09 availability discovery for the
    /// exact CAN ECU selected in the functional testing panel.
    /// </summary>
    private async Task RunWindowsMode09Async()
    {
        if (functionalCancellation is not null || busy ||
            DateTimeOffset.UtcNow >= functionalAuthorizedUntil ||
            bridgeTask is {IsCompleted:false} || consoleDevice is not null ||
            adapter.SelectedItem is not AdapterChoice selected ||
            !functionalEcmProfileConfirmed.Checked)
        {
            ShowError(J1979RecipeText("Prerequisites"));
            return;
        }
        NativeGmlanBenchProbe.Options selectedChannel;
        try
        {
            selectedChannel = NativeGmlanBenchProbe.Parse([
                NativeGmlanBenchProbe.Command,
                "--adapter-index", adapter.SelectedIndex.ToString(CultureInfo.InvariantCulture),
                "--request-can-id", requestId.Text.Trim(),
                "--response-can-id", responseId.Text.Trim(),
                "--protocol", protocol.SelectedItem?.ToString() ?? ""
            ]);
            if (!StandardObdPhysicalPolicy.SupportsChannel(
                selectedChannel.RequestCanId, selectedChannel.ResponseCanId,
                selectedChannel.ProtocolNumber) ||
                ObdJ1979CanNetwork.Baud(selectedChannel.ProtocolNumber) == 0 ||
                !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(
                    checked((uint)selectedChannel.RequestCanId),
                    checked((uint)selectedChannel.ResponseCanId)))
                throw new ArgumentException("Unsupported physical OBD CAN channel.");
        }
        catch (ArgumentException)
        {
            ShowError(J1979RecipeText("InvalidChannel"));
            return;
        }

        using var dialog = new SaveFileDialog
        {
            Filter=J1979RecipeText("JsonFilter"), DefaultExt="json",
            AddExtension=true, FileName="CamaroDiag_Mode09_InfoTypes.json",
            OverwritePrompt=false, Title=J1979RecipeText("Mode09ChooseFile")
        };
        if (dialog.ShowDialog(this) != DialogResult.OK ||
            File.Exists(dialog.FileName) ||
            DateTimeOffset.UtcNow >= functionalAuthorizedUntil ||
            !ReferenceEquals(selected,adapter.SelectedItem))
            return;
        var outputPath=dialog.FileName;
        var originalRequestText=requestId.Text.Trim();
        var originalResponseText=responseId.Text.Trim();
        var originalProfileText=protocol.SelectedItem?.ToString();
        var expires=functionalAuthorizedUntil;
        var chosenCan=selectedChannel;
        using var cancellation=new CancellationTokenSource();
        functionalCancellation=cancellation;
        busy=true;
        functionalRunLive.Enabled = functionalRunNetwork.Enabled =
            functionalRunNativeUsb.Enabled = functionalRunAll.Enabled =
            functionalRunJ1979.Enabled = functionalRunEvap.Enabled =
            functionalRunClear.Enabled = functionalRunLegacy.Enabled =
            functionalRunLegacyMutation.Enabled = functionalGoogleSignIn.Enabled =
            functionalExport.Enabled = false;
        functionalCancel.Enabled=true;
        functionalResults.Text=J1979RecipeText("Running");

        try
        {
            var found = await Task.Run(async () =>
            {
                cancellation.Token.ThrowIfCancellationRequested();
                var baud=ObdJ1979CanNetwork.Baud(chosenCan.ProtocolNumber);
                var extended=ObdJ1979CanNetwork.Extended(chosenCan.ProtocolNumber);
                var settings=new IsoTpCanFdSession.Settings(
                    checked((uint)chosenCan.RequestCanId),
                    checked((uint)chosenCan.ResponseCanId),8,false);
                settings.Validate();
                using var driver=J2534StandardChannel.Connect(selected.Adapter,
                    J2534StandardChannel.Can,baud,extended?0x100u:0u);
                var mask=new byte[4];
                var pattern=new byte[4];
                System.Buffers.Binary.BinaryPrimitives.WriteUInt32BigEndian(
                    mask,extended?0x1FFF_FFFFu:0x7FFu);
                System.Buffers.Binary.BinaryPrimitives.WriteUInt32BigEndian(
                    pattern,checked((uint)chosenCan.ResponseCanId));
                driver.ConfigureFilter(mask,pattern);
                var link=new IsoTpJ2534RawCanLink(driver,false,extended,false);
                var result=await ObdJ1979VehicleInfoDiscovery.DiscoverAsync(link,
                    settings,TimeSpan.FromSeconds(10),cancellation.Token);
                cancellation.Token.ThrowIfCancellationRequested();
                var evidence=ObdJ1979VehicleInfoDiscoveryReport.Encode(
                    result,settings,baud,selected.Adapter.DisplayName);
                return (Result:result,Bytes:evidence);
            },cancellation.Token);
            if (IsDisposed || Disposing || cancellation.IsCancellationRequested ||
                DateTimeOffset.UtcNow >= expires || functionalAuthorizedUntil != expires ||
                !ReferenceEquals(selected,adapter.SelectedItem) ||
                requestId.Text.Trim() != originalRequestText ||
                responseId.Text.Trim() != originalResponseText ||
                protocol.SelectedItem?.ToString() != originalProfileText)
                throw new OperationCanceledException();

            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(outputPath,found.Bytes);
            var message=new StringBuilder();
            message.AppendLine(J1979RecipeText("Mode09Saved"));
            message.AppendLine(outputPath);
            foreach (var page in found.Result.Pages)
                message.AppendLine($"09 {page.BaseInfoType:X2}: " +
                    string.Join(",",page.InfoTypes.Select(value=>value.ToString("X2"))));
            message.AppendLine(J1979RecipeText("Mode09Limits"));
            functionalResults.Text=message.ToString();
        }
        catch (OperationCanceledException)
        {
            if (!IsDisposed&&!Disposing)functionalResults.Text=J1979RecipeText("Cancelled");
        }
        catch (Exception failure) when (failure is ArgumentException or InvalidDataException or
            IOException or UnauthorizedAccessException or InvalidOperationException or
            TimeoutException or DllNotFoundException or EntryPointNotFoundException or
            BadImageFormatException or NotSupportedException)
        {
            if (!IsDisposed&&!Disposing)
                functionalResults.Text=J1979RecipeText("Failed")+" "+failure.GetType().Name;
        }
        finally
        {
            functionalCancellation=null;
            busy=false;
            if(!IsDisposed&&!Disposing)
            {
                functionalCancel.Enabled=false;
                functionalGoogleSignIn.Enabled=true;
                functionalRunLive.Enabled = functionalRunNetwork.Enabled =
                    functionalRunNativeUsb.Enabled = functionalRunAll.Enabled =
                    functionalRunJ1979.Enabled = functionalRunEvap.Enabled =
                    functionalRunClear.Enabled = functionalRunLegacy.Enabled =
                    functionalRunLegacyMutation.Enabled =
                        DateTimeOffset.UtcNow < functionalAuthorizedUntil;
            }
        }
    }
}
