using System.Drawing;
using System.Globalization;
using System.Text;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private readonly Button functionalDiscoverMode06=Button(J1979RecipeText("Mode06Discover"));
    private readonly Button functionalRunMode06=Button(J1979RecipeText("Mode06Run"));
    private readonly Button functionalCampaignMode06=Button(J1979RecipeText("Mode06Campaign"));
    private readonly Button functionalExtractMode06=Button(J1979RecipeText("Mode06Extract"));
    private readonly Button functionalReviewMode06=Button(J1979RecipeText("Mode06Review"));
    private readonly TextBox functionalMode06Mid=new() {
        Width=62,MaxLength=2,PlaceholderText=J1979RecipeText("Mode06Mid")
    };

    private async Task ReviewWindowsMode06Async() =>
        await ReviewWindowsJ1979EvidenceAsync(
            "Mode06Review","Mode06ReviewSaved","Mode06ReviewFailed",
            "CamaroDiag_Mode06_OfflineReview.json",
            bytes=>ObdJ1979Mode06PhysicalReview.ReviewAny(bytes),ObdJ1979Mode06Physical.MaximumCampaignBytes);

    private async Task ExtractWindowsMode06Async()
    {
        if(busy||functionalCancellation is not null||IsDisposed||Disposing)return;
        var value=functionalMode06Mid.Text.Trim();
        if(value.Length!=2||!byte.TryParse(value,NumberStyles.HexNumber,CultureInfo.InvariantCulture,out var mid)||mid==0||mid%32==0)
        {
            ShowError(J1979RecipeText("InvalidChannel"));return;
        }
        await ReviewWindowsJ1979EvidenceAsync("Mode06Extract","Mode06ExtractSaved",
            "Mode06ReviewFailed",$"CamaroDiag_Mode06_{mid:X2}.json",
            bytes=>ObdJ1979Mode06PhysicalReview.ExtractCampaignMid(bytes,mid),
            ObdJ1979Mode06Physical.MaximumCampaignBytes);
    }

    /// <summary>
    /// One user-confirmed CAN ECU, one previously advertised monitor MID.
    /// All application frames are independently replayed before writing
    /// any evidence. This does not assert monitor completion or ECU identity.
    /// </summary>
    private async Task RunWindowsMode06Async(bool inventory=false,bool campaign=false)
    {
        if(functionalCancellation is not null || busy ||
           DateTimeOffset.UtcNow>=functionalAuthorizedUntil ||
           bridgeTask is {IsCompleted:false} || consoleDevice is not null ||
           adapter.SelectedItem is not AdapterChoice selected ||
           !functionalEcmProfileConfirmed.Checked)
        {
            ShowError(J1979RecipeText("Prerequisites"));
            return;
        }
        var midText=functionalMode06Mid.Text.Trim();
        byte mid=0;
        if(!inventory&&!campaign&&(midText.Length!=2 || !byte.TryParse(midText,
            NumberStyles.HexNumber,CultureInfo.InvariantCulture,out mid) ||
            mid==0 || mid%32==0))
        {
            ShowError(J1979RecipeText("InvalidChannel"));
            return;
        }
        NativeGmlanBenchProbe.Options channel;
        try
        {
            channel=NativeGmlanBenchProbe.Parse([
                NativeGmlanBenchProbe.Command,
                "--adapter-index",adapter.SelectedIndex.ToString(CultureInfo.InvariantCulture),
                "--request-can-id",requestId.Text.Trim(),
                "--response-can-id",responseId.Text.Trim(),
                "--protocol",protocol.SelectedItem?.ToString()??""
            ]);
            if(!StandardObdPhysicalPolicy.SupportsChannel(
                    channel.RequestCanId,channel.ResponseCanId,
                    channel.ProtocolNumber) ||
                ObdJ1979CanNetwork.Baud(channel.ProtocolNumber)==0 ||
                !ObdJ1979VehicleInfoDiscovery.IsPhysicalPair(
                    checked((uint)channel.RequestCanId),
                    checked((uint)channel.ResponseCanId)))
                throw new ArgumentException("Unsupported physical CAN ECU.");
        }
        catch(ArgumentException)
        {
            ShowError(J1979RecipeText("InvalidChannel"));
            return;
        }
        var requestText=requestId.Text.Trim();
        var responseText=responseId.Text.Trim();
        var protocolText=protocol.SelectedItem?.ToString();
        var selectedMid=midText;
        var expires=functionalAuthorizedUntil;
        using var dialog=new SaveFileDialog{
            Filter=J1979RecipeText("JsonFilter"),DefaultExt="json",
            AddExtension=true,OverwritePrompt=false,
            FileName=campaign?"CamaroDiag_Mode06_Campaign.json":inventory?"CamaroDiag_Mode06_Inventory.json":"CamaroDiag_Mode06_Monitor.json",
            Title=J1979RecipeText("Mode06ChooseFile")
        };
        if(dialog.ShowDialog(this)!=DialogResult.OK || File.Exists(dialog.FileName) ||
           DateTimeOffset.UtcNow>=expires || functionalAuthorizedUntil!=expires ||
           !ReferenceEquals(selected,adapter.SelectedItem) ||
           requestText!=requestId.Text.Trim() ||
           responseText!=responseId.Text.Trim() ||
           protocolText!=protocol.SelectedItem?.ToString() ||
           !functionalEcmProfileConfirmed.Checked ||
           selectedMid!=functionalMode06Mid.Text.Trim())
            return;
        var output=dialog.FileName;
        using var cancellation=new CancellationTokenSource();
        functionalCancellation=cancellation;
        busy=true;
        functionalDiscoverMode06.Enabled=false;
        functionalRunMode06.Enabled=false;
        functionalCampaignMode06.Enabled=false;
        functionalExtractMode06.Enabled=false;
        functionalReviewMode06.Enabled=false;
        functionalMode06Mid.Enabled=false;
        functionalCancel.Enabled=true;
        functionalResults.Text=J1979RecipeText("Running");
        try
        {
            var captured=await Task.Run(async ()=>
            {
                cancellation.Token.ThrowIfCancellationRequested();
                var baud=ObdJ1979CanNetwork.Baud(channel.ProtocolNumber);
                var extended=ObdJ1979CanNetwork.Extended(channel.ProtocolNumber);
                var settings=new IsoTpCanFdSession.Settings(
                    checked((uint)channel.RequestCanId),
                    checked((uint)channel.ResponseCanId),8,false);
                settings.Validate();
                using var driver=J2534StandardChannel.Connect(
                    selected.Adapter,J2534StandardChannel.Can,baud,
                    extended?0x100u:0u);
                var mask=new byte[4];var pattern=new byte[4];
                System.Buffers.Binary.BinaryPrimitives.WriteUInt32BigEndian(
                    mask,extended?0x1FFF_FFFFu:0x7FFu);
                System.Buffers.Binary.BinaryPrimitives.WriteUInt32BigEndian(
                    pattern,checked((uint)channel.ResponseCanId));
                driver.ConfigureFilter(mask,pattern);
                var link=new IsoTpJ2534RawCanLink(driver,false,extended,false);
                if(campaign)
                {
                    var all=await ObdJ1979Mode06Physical.CampaignAsync(link,settings,TimeSpan.FromSeconds(30),cancellation.Token);
                    cancellation.Token.ThrowIfCancellationRequested();
                    var encoded=ObdJ1979Mode06Physical.EncodeCampaign(all,settings,baud,selected.Adapter.DisplayName);
                    driver.RequireLocalClose();
                    cancellation.Token.ThrowIfCancellationRequested();
                    _=ObdJ1979Mode06PhysicalReview.ReviewCampaign(encoded);
                    return (bytes:encoded,testCount:all.Observations.Sum(x=>x.Tests.Count),mids:all.Inventory.SupportedMids);
                }
                var proof=inventory
                    ? await ObdJ1979Mode06Physical.DiscoverAsync(link,settings,TimeSpan.FromSeconds(10),cancellation.Token)
                    : await ObdJ1979Mode06Physical.ReadAsync(link,settings,mid,TimeSpan.FromSeconds(10),cancellation.Token);
                cancellation.Token.ThrowIfCancellationRequested();
                var raw=ObdJ1979Mode06Physical.Encode(
                    proof,settings,baud,selected.Adapter.DisplayName);
                // Independent replay of EVERY support page and result is a
                // prerequisite for presenting a saved acquisition.
                driver.RequireLocalClose();
                cancellation.Token.ThrowIfCancellationRequested();
                _=ObdJ1979Mode06PhysicalReview.Review(raw);
                return (bytes:raw,testCount:proof.Tests.Count,mids:proof.SupportedMids);
            },cancellation.Token);
            if(IsDisposed||Disposing||cancellation.IsCancellationRequested ||
               DateTimeOffset.UtcNow>=expires || functionalAuthorizedUntil!=expires ||
               !ReferenceEquals(selected,adapter.SelectedItem) ||
               requestText!=requestId.Text.Trim() ||
               responseText!=responseId.Text.Trim() ||
               protocolText!=protocol.SelectedItem?.ToString() ||
               selectedMid!=functionalMode06Mid.Text.Trim() ||
               !functionalEcmProfileConfirmed.Checked)
                throw new OperationCanceledException();
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(output,captured.bytes,
                campaign?ObdJ1979Mode06Physical.MaximumCampaignBytes:ObdJ1979Mode06Physical.MaximumReportBytes);
            var message=new StringBuilder();
            message.AppendLine(J1979RecipeText(campaign?"Mode06CampaignSaved":inventory?"Mode06InventorySaved":"Mode06Saved"));
            message.AppendLine(output);
            message.AppendLine(campaign?string.Format(CultureInfo.CurrentCulture,J1979RecipeText("Mode06CampaignCounts"),captured.mids.Count(x=>x%32!=0),captured.testCount):inventory?string.Join(", ",captured.mids.Select(x=>x.ToString("X2",CultureInfo.InvariantCulture))):$"06 {mid:X2}: {captured.testCount}");
            foreach(var id in (campaign||inventory?captured.mids.Where(x=>x%32!=0):new[]{mid}))
                if(ObdJ1979Mode06.MonitorKey2011(id) is { } key)
                    message.AppendLine($"MID {id:X2}: {key} (J1979-DA 2011)");
            message.AppendLine(J1979RecipeText("Mode06Limits"));
            functionalResults.Text=message.ToString();
        }
        catch(OperationCanceledException)
        {
            if(!IsDisposed&&!Disposing)
                functionalResults.Text=J1979RecipeText("Cancelled");
        }
        catch(Exception failure) when(failure is ArgumentException or
            InvalidDataException or IOException or UnauthorizedAccessException or
            InvalidOperationException or TimeoutException or DllNotFoundException or
            EntryPointNotFoundException or BadImageFormatException or NotSupportedException)
        {
            if(!IsDisposed&&!Disposing)
                functionalResults.Text=J1979RecipeText("Failed")+" "+
                    failure.GetType().Name;
        }
        finally
        {
            functionalCancellation=null;
            busy=false;
            if(!IsDisposed&&!Disposing)
            {
                functionalCancel.Enabled=false;
                functionalMode06Mid.Enabled=true;
                functionalReviewMode06.Enabled=true;
                functionalExtractMode06.Enabled=true;
                functionalCampaignMode06.Enabled=functionalDiscoverMode06.Enabled=functionalRunMode06.Enabled=DateTimeOffset.UtcNow<functionalAuthorizedUntil;
            }
        }
    }
}
