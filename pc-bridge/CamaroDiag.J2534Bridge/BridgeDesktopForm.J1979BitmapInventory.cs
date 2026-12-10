using System.Drawing;
using System.Globalization;
using System.Text;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private readonly Button functionalRunPid01=Button(J1979RecipeText("PidRun01"));
    private readonly Button functionalRunPid02=Button(J1979RecipeText("PidRun02"));
    private readonly Button functionalRunMode08=Button(J1979RecipeText("Mode08Inventory"));
    private readonly NumericUpDown functionalPidFrame=new(){Minimum=0,Maximum=255,Width=60};

    private async Task RunWindowsBitmapInventoryAsync(byte mode,byte freezeFrame)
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

        var originalRequestText = requestId.Text.Trim();
        var originalResponseText = responseId.Text.Trim();
        var originalProfileText = protocol.SelectedItem?.ToString();
        var selectedFrame = functionalPidFrame.Value;
        var expires = functionalAuthorizedUntil;
        if(mode is not (1 or 2 or 8) || (mode!=2&&freezeFrame!=0))return;
        using var dialog = new SaveFileDialog
        {
            Filter=J1979RecipeText("JsonFilter"), DefaultExt="json",
            AddExtension=true, FileName=$"CamaroDiag_Mode{mode:X2}_Inventory.json",
            OverwritePrompt=false, Title=J1979RecipeText("Mode09ChooseFile")
        };
        if (dialog.ShowDialog(this) != DialogResult.OK ||
            File.Exists(dialog.FileName) ||
            DateTimeOffset.UtcNow >= functionalAuthorizedUntil ||
            !ReferenceEquals(selected,adapter.SelectedItem) ||
            requestId.Text.Trim() != originalRequestText ||
            responseId.Text.Trim() != originalResponseText ||
            protocol.SelectedItem?.ToString() != originalProfileText ||
            !functionalEcmProfileConfirmed.Checked ||
            (mode==2&&functionalPidFrame.Value!=selectedFrame))
            return;
        var outputPath=dialog.FileName;
        var chosenCan=selectedChannel;
        using var cancellation=new CancellationTokenSource();
        functionalCancellation=cancellation;
        var remaining=expires-DateTimeOffset.UtcNow;
        if(remaining<=TimeSpan.Zero){functionalCancellation=null;return;}
        cancellation.CancelAfter(remaining<TimeSpan.FromSeconds(10)?remaining:TimeSpan.FromSeconds(10));
        busy=true;
        functionalRunLive.Enabled = functionalRunNetwork.Enabled =
            functionalRunNativeUsb.Enabled = functionalRunAll.Enabled =
            functionalRunJ1979.Enabled = functionalRunEvap.Enabled =
            functionalRunClear.Enabled = functionalRunLegacy.Enabled =
            functionalRunLegacyMutation.Enabled = functionalGoogleSignIn.Enabled =
            functionalExport.Enabled = false;
        functionalPidFrame.Enabled = false;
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
                var result=await ObdJ1979PidDiscovery.DiscoverAsync(
                    link,settings,mode,freezeFrame,TimeSpan.FromSeconds(10),cancellation.Token);
                driver.RequireLocalClose();
                cancellation.Token.ThrowIfCancellationRequested();
                var evidence=ObdJ1979PidEvidenceReport.Encode(result,settings,baud,selected.Adapter.DisplayName);
                _=ObdJ1979PidEvidenceReview.Review(evidence);
                var ids=mode==8?result.SupportedPids.Where(id=>id%32!=0):result.SupportedPids;
                string[] descriptions;
                if(mode==8){
                    var first=result.Exchanges.SingleOrDefault(x=>x.PageBase==0);
                    var events=ObdJ1979Mode08Definition.InventoryEvents(first?.ResponseHex,first is not null)
                        .Concat(result.Exchanges.Where(x=>x.PageBase!=0).SelectMany(x=>
                            ObdJ1979Mode08Definition.InventoryEvents(x.ResponseHex,true,x.PageBase))).ToArray();
                    descriptions=events.Select(ev=>$"TID {ev.Tid:X2}: {ev.Status} — "+
                        J1979RecipeText(ev.Status switch {
                            ObdJ1979Mode08Definition.TidStatus.SUPPORTED_VERIFIED=>"Mode08Verified",
                            ObdJ1979Mode08Definition.TidStatus.PROVISIONAL_UNVERIFIED=>"Mode08Provisional",
                            ObdJ1979Mode08Definition.TidStatus.UNSUPPORTED=>"Mode08Unsupported",
                            _=>"Mode08Unknown"
                        })).ToArray();
                }else descriptions=new[]{string.Join(" ",ids.Select(id=>id.ToString("X2")))};
                return (Descriptions:descriptions,Bytes:evidence);
            },cancellation.Token);
            if (IsDisposed || Disposing || cancellation.IsCancellationRequested ||
                DateTimeOffset.UtcNow >= expires || functionalAuthorizedUntil != expires ||
                !ReferenceEquals(selected,adapter.SelectedItem) ||
                requestId.Text.Trim() != originalRequestText ||
                responseId.Text.Trim() != originalResponseText ||
                protocol.SelectedItem?.ToString() != originalProfileText ||
                !functionalEcmProfileConfirmed.Checked ||
                (mode==2&&functionalPidFrame.Value!=selectedFrame))
                throw new OperationCanceledException();

            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(outputPath,found.Bytes);
            var message=new StringBuilder();
            message.AppendLine(J1979RecipeText("BitmapSaved"));
            message.AppendLine(outputPath);
            foreach (var description in found.Descriptions)
                message.AppendLine(description);
            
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
                functionalPidFrame.Enabled = true;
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
