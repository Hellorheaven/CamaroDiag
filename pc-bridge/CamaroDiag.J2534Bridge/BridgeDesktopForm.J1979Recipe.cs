using System.Globalization;
using System.Reflection;
using System.Resources;
using System.Text;
using System.Text.Json;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private sealed record WindowsJ1979Report(string Schema, string Protocol,
        string Version, string Adapter, int ProtocolNumber,
        string RequestCanId, string ResponseCanId, DateTimeOffset StartedAtUtc,
        DateTimeOffset FinishedAtUtc, ObdJ1979FunctionalScan.Result Result);

    // Scope the previous scan to the authorization under which it was acquired.
    private DateTimeOffset? completedJ1979Authorization;

    private static readonly ResourceManager J1979RecipeResources =
        new("CamaroDiag.J2534Bridge.BridgeJ1979Recipe",
            typeof(BridgeDesktopForm).Assembly);
    private static string J1979RecipeText(string key) =>
        J1979RecipeResources.GetString(key, CultureInfo.CurrentUICulture)
        ?? throw new InvalidOperationException("Missing J1979 resource: " + key);

    private async Task RunWindowsJ1979Async()
    {
        if (functionalCancellation is not null) return;
        if (DateTimeOffset.UtcNow >= functionalAuthorizedUntil)
        {
            functionalRunLive.Enabled = functionalRunNetwork.Enabled = functionalRunNativeUsb.Enabled = functionalRunAll.Enabled = functionalRunJ1979.Enabled = functionalRunEvap.Enabled = functionalRunClear.Enabled = functionalRunLegacy.Enabled = functionalRunLegacyMutation.Enabled = false;
            return;
        }
        if (busy || bridgeTask is { IsCompleted: false } || consoleDevice is not null ||
            adapter.SelectedItem is not AdapterChoice selected || !functionalEcmProfileConfirmed.Checked)
        {
            ShowError(J1979RecipeText("Prerequisites"));
            return;
        }
        NativeGmlanBenchProbe.Options options;
        try
        {
            // Reuse the physical CAN address/profile parser, not a GMLAN request.
            options = NativeGmlanBenchProbe.Parse([
                NativeGmlanBenchProbe.Command,
                "--adapter-index", adapter.SelectedIndex.ToString(CultureInfo.InvariantCulture),
                "--request-can-id", requestId.Text.Trim(),
                "--response-can-id", responseId.Text.Trim(),
                "--protocol", protocol.SelectedItem?.ToString() ?? ""
            ]);
            if (!StandardObdPhysicalPolicy.SupportsChannel(options.RequestCanId,
                    options.ResponseCanId, options.ProtocolNumber))
                throw new ArgumentException();
        }
        catch (ArgumentException)
        {
            ShowError(J1979RecipeText("InvalidChannel"));
            return;
        }
        var enteredVin=functionalEvapVin.Text.Trim();
        if(enteredVin.Length>0 && !System.Text.RegularExpressions.Regex.IsMatch(enteredVin,@"\A[A-HJ-NPR-Z0-9]{17}\z")){
            ShowError(J1979RecipeText("ScanVinInvalid"));
            return;
        }
        string? expectedVin=enteredVin.Length==0?null:enteredVin;
        var expires = functionalAuthorizedUntil;
        var previousDpf = completedJ1979Authorization==expires ? completedJ1979 : null;
        completedJ1979Authorization=null;
        using var cancellation = new CancellationTokenSource();
        functionalCancellation = cancellation;
        busy = true;
        completedJ1979 = null; completedNetwork = null; completedLive = null;
        completedEvap = null;
        completedClear = null;
        completedLegacy = null;
        completedFunctionalChecks = [];
        functionalRunLive.Enabled = functionalRunNetwork.Enabled = functionalRunNativeUsb.Enabled = functionalRunAll.Enabled = functionalRunJ1979.Enabled = functionalRunEvap.Enabled = functionalRunClear.Enabled = functionalRunLegacy.Enabled = functionalRunLegacyMutation.Enabled =
            functionalGoogleSignIn.Enabled = functionalExport.Enabled = functionalEvapVin.Enabled = false;
        functionalCancel.Enabled = true;
        functionalResults.Text = J1979RecipeText("Running");
        void RequireActive()
        {
            cancellation.Token.ThrowIfCancellationRequested();
            if (DateTimeOffset.UtcNow >= expires)
                throw new OperationCanceledException();
        }
        try
        {
            var started = DateTimeOffset.UtcNow;
            var result = await Task.Run(() =>
            {
                RequireActive();
                ObdJ1979FunctionalScan.Result? retained=null;
                try{
                    using var session=ObdJ1979CanNetwork.OpenPhysical(selected.Adapter,options.ProtocolNumber,
                        (uint)options.RequestCanId,(uint)options.ResponseCanId);
                    RequireActive();
                    retained=ObdJ1979FunctionalScan.Run(session.Exchange,RequireActive,
                        TimeSpan.FromMinutes(3),retainCancelledEvidence:true,expectedVin:expectedVin,
                        requireFinalIdentity:true);
                }catch(IOException) when(retained is not null){
                    // A real vendor close failure must not erase the already
                    // acquired bytes or be presented as a complete campaign.
                    retained=retained with{Completed=false,StopReason=retained.StopReason??"TRANSPORT_CLOSE_ERROR"};
                }
                return retained??throw new IOException("Missing native scan result.");
            });
            // Do not publish a prefix after expiry or replacement of the
            // authorization. Explicit operator cancellation may retain it.
            if(DateTimeOffset.UtcNow>=expires || functionalAuthorizedUntil!=expires)
                throw new OperationCanceledException();
            if(cancellation.IsCancellationRequested && !result.Cancelled)
                result=result with {Completed=false,StopReason="CANCELLED"};
            var report = new WindowsJ1979Report("camarodiag-functional-j1979-can-v1",
                "SAE-J1979", typeof(BridgeDesktopForm).Assembly.GetName().Version?.ToString() ?? "",
                selected.Adapter.DisplayName, options.ProtocolNumber,
                options.RequestCanId.ToString("X"), options.ResponseCanId.ToString("X"),
                started, DateTimeOffset.UtcNow, result);
            var output = new StringBuilder();
            output.AppendLine(J1979RecipeText(result.Cancelled ? "ScanCancelledPartial" :
                result.Completed ? "Completed" : "Partial"));
            output.AppendLine("VIN: " + (result.ObservedVin ?? J1979RecipeText("Unavailable")));
            output.AppendLine(J1979RecipeText(result.VinMatch switch {
                "MATCH"=>"ScanVinMatch","MISMATCH"=>"ScanVinMismatch",
                "UNVERIFIED"=>"ScanVinUnverified",_=>"ScanVinNotRequested"}));
            output.AppendLine(string.Format(CultureInfo.CurrentUICulture,
                J1979RecipeText("ScanFinalVin"),result.FinalVin??J1979RecipeText("Unavailable")));
            output.AppendLine(J1979RecipeText(result.IdentityRechecked?"ScanIdentityRechecked":"ScanIdentityNotRechecked"));
            if(!result.Completed&&result.StopReason is not null)output.AppendLine(result.StopReason);
            output.AppendLine(J1979RecipeText("ScanInventory"));
            foreach(var item in result.Inventory)
                output.AppendLine(string.Format(CultureInfo.CurrentUICulture,J1979RecipeText("ScanInventoryRow"),
                    item.Mode.ToString("X2"),item.AdvertisedIds.Count,J1979RecipeText(item.State switch {
                        "COMPLETE"=>"ScanInventoryComplete","NOT_APPLICABLE"=>"ScanInventoryNotApplicable",
                        "UNAVAILABLE"=>"ScanInventoryUnavailable",
                        _=>"ScanInventoryPartial"})));
            foreach(var dtc in result.DtcModes)
                output.AppendLine(string.Format(CultureInfo.CurrentUICulture,J1979RecipeText("ScanDtcMode"),
                    dtc.Mode.ToString("X2"),dtc.Codes is null?J1979RecipeText("Unavailable"):
                    dtc.Codes.Count==0?J1979RecipeText("NativeUsbZeroDtc"):string.Join(", ",dtc.Codes)));
            foreach(var line in ObdJ1979OperatingContext.Display(ObdJ1979OperatingContext.Project(
                result.Steps.Select(step=>new ObdJ1979OperatingContext.Observation(step.RequestHex,step.ResponseHex,step.Status)))))
                output.AppendLine(line);
            foreach(var record in result.MultiSignalRecords)
                output.AppendLine(record.RequestHex+": "+ObdJ1979MultiSignal.Format(record.Signals));
            foreach(var record in result.ExtendedVehicleInfo)
                output.AppendLine(ObdJ1979ExtendedVehicleInfo.Format(record));
            foreach(var record in result.AdditionalMode09Records)
                output.AppendLine($"InfoType {record.InfoType:X2}: {string.Join(", ",record.Values)}");
            var dpf=result.DpfAssessment;
            output.AppendLine($"DPF / TID 02: {dpf.Support}; PID 8B: {dpf.Regeneration} / {dpf.RegenerationType}");
            output.AppendLine($"PID 51: {dpf.FuelType?.ToString("X2")??"—"}; "+
                $"PID 0D: {dpf.SpeedKmh?.ToString()??"—"} km/h; PID 0C: {dpf.Rpm?.ToString()??"—"} rpm");
            foreach(var signal in dpf.Measurements)
                output.AppendLine($"PID {signal.Pid:X2}: {signal.Name}={signal.Number.ToString("0.######",CultureInfo.InvariantCulture)} {signal.Unit}");
            output.AppendLine($"DPF: {dpf.Reason}; activation authorized: false");
            var inducement=result.InducementAssessment;
            if(inducement.Support=="ADVERTISED"){
                output.AppendLine($"TID 03: {inducement.Support}; {inducement.Reason}");
                foreach(var state in inducement.States)
                    output.AppendLine($"PID {state.Pid:X2}: {state.Name}={state.State}");
                foreach(var signal in inducement.Measurements)
                    output.AppendLine($"PID {signal.Pid:X2}: {signal.Name}={signal.Number.ToString("0.######",CultureInfo.InvariantCulture)} {signal.Unit}");
                output.AppendLine("TID 03: activation authorized: false");
            }
            if(previousDpf is not null){
                output.AppendLine(J1979RecipeText("DpfCompareTitle"));
                var compatible=previousDpf.ProtocolNumber==report.ProtocolNumber&&
                    previousDpf.RequestCanId==report.RequestCanId&&
                    previousDpf.ResponseCanId==report.ResponseCanId&&
                    previousDpf.Adapter==report.Adapter&&previousDpf.FinishedAtUtc<=report.StartedAtUtc;
                var change=compatible?
                    ObdJ1979FunctionalScan.CompareDpfCampaigns(previousDpf.Result,result):
                    "INSUFFICIENT_EVIDENCE";
                output.AppendLine(J1979RecipeText(change switch {
                    "OBSERVED_INACTIVE_TO_ACTIVE"=>"DpfCompareStarted",
                    "OBSERVED_ACTIVE_TO_INACTIVE"=>"DpfCompareStopped",
                    "NO_OBSERVED_STATE_CHANGE"=>"DpfCompareSame",
                    "FUEL_TYPE_CHANGED"=>"DpfCompareFuelChanged",
                    _=>"DpfCompareInsufficient"
                }));
                output.AppendLine(J1979RecipeText("DpfCompareScope"));
            }
            foreach (var step in result.Steps)
                output.AppendLine($"{step.RequestHex} [{step.Status}] {step.ResponseHex} {step.Detail}");
            output.AppendLine(J1979RecipeText("MutationsNotTested"));
            functionalResults.Text = output.ToString();
            completedJ1979 = report;
            completedJ1979Authorization=expires;
            functionalExport.Enabled = true;
        }
        catch (OperationCanceledException)
        {
            functionalResults.Text = J1979RecipeText("Cancelled");
        }
        catch (Exception error)
        {
            functionalResults.Text = J1979RecipeText("Failed") + " " + error.GetType().Name;
        }
        finally
        {
            functionalCancellation = null;
            busy = false;
            functionalCancel.Enabled = false;
            functionalGoogleSignIn.Enabled = functionalEvapVin.Enabled = true;
            functionalRunLive.Enabled = functionalRunNetwork.Enabled = functionalRunNativeUsb.Enabled = functionalRunAll.Enabled = functionalRunJ1979.Enabled = functionalRunEvap.Enabled = functionalRunClear.Enabled = functionalRunLegacy.Enabled = functionalRunLegacyMutation.Enabled =
                DateTimeOffset.UtcNow < functionalAuthorizedUntil;
        }
    }

    private async Task CompareWindowsDpfFilesAsync()
    {
        if(functionalCancellation is not null||busy||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
        var vin=functionalEvapVin.Text.Trim();
        if(!System.Text.RegularExpressions.Regex.IsMatch(vin,@"\A[A-HJ-NPR-Z0-9]{17}\z")){
            ShowError(J1979RecipeText("DpfCompareVinRequired"));return;
        }
        var expires=functionalAuthorizedUntil;
        string? Select(string title){
            using var dialog=new OpenFileDialog{Title=J1979RecipeText(title),
                Filter=J1979RecipeText("JsonFilter"),CheckFileExists=true,Multiselect=false};
            return dialog.ShowDialog(this)==DialogResult.OK?dialog.FileName:null;
        }
        var first=Select("DpfCompareFirst");
        if(first is null)return;
        var second=Select("DpfCompareSecond");
        if(second is null||DateTimeOffset.UtcNow>=expires||functionalAuthorizedUntil!=expires||
            busy||functionalCancellation is not null)return;
        functionalCompareDpfFiles.Enabled=false;
        using var offlineCancellation=new CancellationTokenSource();
        functionalCancellation=offlineCancellation;
        busy=true;
        try{
            var comparison=await Task.Run(()=>ObdJ1979DpfReportComparison.Compare(
                ObdJ1979DpfReportComparison.ReadFile(first),
                ObdJ1979DpfReportComparison.ReadFile(second),vin));
            if(DateTimeOffset.UtcNow>=expires||functionalAuthorizedUntil!=expires||
                offlineCancellation.IsCancellationRequested)return;
            var text=J1979RecipeText(comparison.StateChange switch{
                "OBSERVED_INACTIVE_TO_ACTIVE"=>"DpfCompareStarted",
                "OBSERVED_ACTIVE_TO_INACTIVE"=>"DpfCompareStopped",
                "NO_OBSERVED_STATE_CHANGE"=>"DpfCompareSame",
                "FUEL_TYPE_CHANGED"=>"DpfCompareFuelChanged",
                _=>"DpfCompareInsufficient"
            });
            if(MessageBox.Show(this,text+"\n"+J1979RecipeText("DpfCompareScope")+"\n"+
                J1979RecipeText("DpfCompareSave"),J1979RecipeText("DpfCompareFiles"),
                MessageBoxButtons.YesNo,MessageBoxIcon.Information)!=DialogResult.Yes)return;
            using var save=new SaveFileDialog{Filter=J1979RecipeText("JsonFilter"),
                FileName="CamaroDiag_DPF_comparison.json",DefaultExt="json",AddExtension=true,OverwritePrompt=false};
            if(save.ShowDialog(this)!=DialogResult.OK||DateTimeOffset.UtcNow>=expires||
                functionalAuthorizedUntil!=expires)return;
            // Bind the output to the actual selected source bytes, not a path
            // that may have been replaced while the dialogs were open.
            if(offlineCancellation.IsCancellationRequested)return;
            ObdJ1979DpfReportComparison.WriteComparison(save.FileName,first,second,comparison);
        }catch(Exception error){
            ShowError(J1979RecipeText("DpfCompareFileFailed")+" "+error.GetType().Name);
        }finally{
            functionalCancellation=null;
            busy=false;
            functionalCompareDpfFiles.Enabled=functionalRunJ1979.Enabled&&DateTimeOffset.UtcNow<functionalAuthorizedUntil;
        }
    }

    private void ExportWindowsJ1979(WindowsJ1979Report report)
    {
        using var dialog = new SaveFileDialog
        {
            Filter = J1979RecipeText("JsonFilter"),
            AddExtension = true, DefaultExt = "json",
            FileName = "CamaroDiag_SAE-J1979_CAN.json", OverwritePrompt = false
        };
        if (dialog.ShowDialog(this) != DialogResult.OK ||
            DateTimeOffset.UtcNow >= functionalAuthorizedUntil ||
            !ReferenceEquals(completedJ1979, report)) return;
        try
        {
            var json = JsonSerializer.Serialize(report, new JsonSerializerOptions
            {
                WriteIndented = true, PropertyNamingPolicy = JsonNamingPolicy.CamelCase
            });
            using var output=new FileStream(dialog.FileName,FileMode.CreateNew,FileAccess.Write,FileShare.None);
            var bytes=Encoding.UTF8.GetBytes(json+"\n");
            output.Write(bytes);
            output.Flush(true);
        }
        catch (Exception)
        {
            ShowError(J1979RecipeText("ExportFailed"));
        }
    }
}
