using System.Drawing;
using System.Globalization;
using System.Text;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private static readonly byte[] Mode09DataTypes =
        [0x02,0x04,0x06,0x08,0x0A,0x0B,0x0D,0x0F,0x10,0x11,0x12];
    internal static byte? Mode09InfoTypeFromIndex(int index) =>
        index>=0&&index<Mode09DataTypes.Length?Mode09DataTypes[index]:null;

    private readonly Button functionalRunMode09 = Button(J1979RecipeText("Mode09Run"));
    private readonly Button functionalReviewMode09 = Button(J1979RecipeText("Mode09Review"));
    private readonly Button functionalRunMode09Data = Button(J1979RecipeText("Mode09DataRun"));
    private readonly Button functionalCampaignMode09=Button(J1979RecipeText("Mode09Campaign"));
    private readonly Button functionalExtractMode09=Button(J1979RecipeText("Mode09Extract"));
    private readonly Button functionalReviewMode09Data = Button(J1979RecipeText("Mode09DataReview"));
    private readonly ComboBox functionalMode09DataType = new()
    {
        Width = 200, DropDownStyle = ComboBoxStyle.DropDownList
    };

    /// <summary>
    /// Independent review of a saved Windows, Linux or Android Mode 09 report.
    /// No adapter is enumerated and no ECU frame is sent from this workflow.
    /// </summary>
    private async Task ReviewWindowsMode09Async() =>
        await ReviewWindowsJ1979EvidenceAsync(
            "Mode09Review","Mode09ReviewSaved","Mode09ReviewFailed",
            "CamaroDiag_Mode09_OfflineReview.json",
            bytes=>ObdJ1979Mode09EvidenceReview.Review(bytes));

    private async Task ReviewWindowsMode09DataAsync() =>
        await ReviewWindowsJ1979EvidenceAsync(
            "Mode09DataReview", "Mode09DataReviewSaved", "Mode09DataReviewFailed",
            "CamaroDiag_Mode09_Data_OfflineReview.json",
            bytes => ObdJ1979Mode09PhysicalDataReview.ReviewAny(bytes));

    private async Task ExtractWindowsMode09Async(){
        if(Mode09InfoTypeFromIndex(functionalMode09DataType.SelectedIndex) is not byte type)return;
        await ReviewWindowsJ1979EvidenceAsync("Mode09Extract","Mode09ExtractSaved","Mode09DataReviewFailed",
            $"CamaroDiag_Mode09_{type:X2}.json",bytes=>ObdJ1979Mode09PhysicalDataReview.ExtractCampaignType(bytes,type));
    }

    /// <summary>
    /// Read-only, operator-initiated Mode 09 availability discovery for the
    /// exact CAN ECU selected in the functional testing panel.
    /// </summary>
    private async Task RunWindowsMode09Async(byte? infoType = null,bool campaign=false)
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
        var selectedDataType = functionalMode09DataType.SelectedIndex;
        var expires = functionalAuthorizedUntil;
        if (infoType.HasValue &&
            (selectedDataType is < 0 or > 7 ||
             Mode09InfoTypeFromIndex(selectedDataType)!=infoType.Value))
        {
            ShowError(J1979RecipeText("InvalidChannel"));
            return;
        }
        using var dialog = new SaveFileDialog
        {
            Filter=J1979RecipeText("JsonFilter"), DefaultExt="json",
            AddExtension=true, FileName=campaign?"CamaroDiag_Mode09_Campaign.json":infoType.HasValue
                ? "CamaroDiag_Mode09_ECU_Data.json"
                : "CamaroDiag_Mode09_InfoTypes.json",
            OverwritePrompt=false, Title=J1979RecipeText("Mode09ChooseFile")
        };
        if (dialog.ShowDialog(this) != DialogResult.OK ||
            File.Exists(dialog.FileName) ||
            DateTimeOffset.UtcNow >= expires || functionalAuthorizedUntil != expires ||
            !ReferenceEquals(selected,adapter.SelectedItem) ||
            requestId.Text.Trim() != originalRequestText ||
            responseId.Text.Trim() != originalResponseText ||
            protocol.SelectedItem?.ToString() != originalProfileText ||
            !functionalEcmProfileConfirmed.Checked ||
            functionalMode09DataType.SelectedIndex != selectedDataType)
            return;
        var outputPath=dialog.FileName;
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
        functionalMode09DataType.Enabled = false;
        functionalCampaignMode09.Enabled=functionalExtractMode09.Enabled=false;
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
                if(campaign){
                    var all=await ObdJ1979Mode09PhysicalData.CampaignAsync(link,settings,TimeSpan.FromSeconds(30),cancellation.Token);
                    var evidence=ObdJ1979Mode09PhysicalData.EncodeCampaign(all,settings,baud,selected.Adapter.DisplayName);
                    driver.RequireLocalClose();
                    cancellation.Token.ThrowIfCancellationRequested();
                    _=ObdJ1979Mode09PhysicalDataReview.ReviewCampaign(evidence);
                    var rows=all.Observations.Select(item=>$"09 {item.InfoType:X2}: "+(item.Values.Count==0?"NRC "+item.ResponseHex[^2..]:string.Join(", ",item.Values))).ToList();
                    var unknown=all.Availability.SupportedInfoTypes.Where(x=>x%32!=0&&!ObdJ1979Mode09PhysicalData.ImplementedCampaign(x));
                    rows.Add(J1979RecipeText("Mode09Unimplemented")+": "+string.Join(", ",unknown.Select(x=>x.ToString("X2"))));
                    return (Descriptions:rows.ToArray(),Bytes:evidence);
                }
                if (infoType is byte chosenInfo)
                {
                    var capture = await ObdJ1979Mode09PhysicalData.ReadAsync(
                        link, settings, chosenInfo, TimeSpan.FromSeconds(10), cancellation.Token);
                    cancellation.Token.ThrowIfCancellationRequested();
                    var evidence = ObdJ1979Mode09PhysicalData.Encode(
                        capture, settings, baud, selected.Adapter.DisplayName);
                    // Independently replay the serialized record, including
                    // the matching ECU availability bitmap, before saving.
                    driver.RequireLocalClose();
                    cancellation.Token.ThrowIfCancellationRequested();
                    _ = ObdJ1979Mode09PhysicalDataReview.Review(evidence);
                    var rows = new[] {$"09 {chosenInfo:X2}: " +
                        string.Join(", ", capture.Data.Values)};
                    return (Descriptions: rows, Bytes: evidence);
                }
                var result=await ObdJ1979VehicleInfoDiscovery.DiscoverAsync(
                    link,settings,TimeSpan.FromSeconds(10),cancellation.Token);
                cancellation.Token.ThrowIfCancellationRequested();
                var availability=ObdJ1979VehicleInfoDiscoveryReport.Encode(
                    result,settings,baud,selected.Adapter.DisplayName);
                driver.RequireLocalClose();
                cancellation.Token.ThrowIfCancellationRequested();
                _ = ObdJ1979Mode09EvidenceReview.Review(availability);
                var descriptions = result.Pages.Select(page =>
                    $"09 {page.BaseInfoType:X2}: " +
                    string.Join(",",page.InfoTypes.Select(value=>value.ToString("X2"))))
                    .ToArray();
                return (Descriptions:descriptions,Bytes:availability);
            },cancellation.Token);
            if (IsDisposed || Disposing || cancellation.IsCancellationRequested ||
                DateTimeOffset.UtcNow >= expires || functionalAuthorizedUntil != expires ||
                !ReferenceEquals(selected,adapter.SelectedItem) ||
                requestId.Text.Trim() != originalRequestText ||
                responseId.Text.Trim() != originalResponseText ||
                protocol.SelectedItem?.ToString() != originalProfileText ||
                !functionalEcmProfileConfirmed.Checked ||
                functionalMode09DataType.SelectedIndex != selectedDataType)
                throw new OperationCanceledException();

            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(outputPath,found.Bytes);
            var message=new StringBuilder();
            message.AppendLine(J1979RecipeText(
                campaign?"Mode09CampaignSaved":infoType.HasValue ? "Mode09DataSaved" : "Mode09Saved"));
            message.AppendLine(outputPath);
            foreach (var description in found.Descriptions)
                message.AppendLine(description);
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
                functionalMode09DataType.Enabled = true;
                functionalExtractMode09.Enabled=true;
                functionalCampaignMode09.Enabled=DateTimeOffset.UtcNow<functionalAuthorizedUntil;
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
