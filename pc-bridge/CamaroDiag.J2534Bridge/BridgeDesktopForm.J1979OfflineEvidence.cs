using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private readonly Button functionalReviewPid=Button(J1979RecipeText("PidReview"));

    private async Task ReviewWindowsPidAsync() =>
        await ReviewWindowsJ1979EvidenceAsync(
            "PidReview","PidReviewSaved","PidReviewFailed",
            "CamaroDiag_PID_OfflineReview.json",
            bytes=>ObdJ1979PidEvidenceReview.Review(bytes));

    /// <summary>
    /// One reusable, strictly offline GUI workflow for the independent Mode
    /// 01/02 and 09 physical-Ecu report decoders. No shared CAN transport or
    /// connector context is opened, and an existing report is never replaced.
    /// </summary>
    private async Task ReviewWindowsJ1979EvidenceAsync(
        string titleKey,string savedKey,string failedKey,string suggestedName,
        Func<byte[],byte[]> reviewer,int maximumBytes=64*1024)
    {
        if(busy||functionalCancellation is not null||IsDisposed||Disposing)
            return;
        using var input=new OpenFileDialog{
            Filter=J1979RecipeText("JsonFilter"),
            Title=J1979RecipeText(titleKey),
            CheckFileExists=true,Multiselect=false
        };
        if(input.ShowDialog(this)!=DialogResult.OK)return;
        using var output=new SaveFileDialog{
            Filter=J1979RecipeText("JsonFilter"),
            Title=J1979RecipeText(titleKey),
            FileName=suggestedName,
            AddExtension=true,DefaultExt="json",OverwritePrompt=false
        };
        if(output.ShowDialog(this)!=DialogResult.OK)return;
        var original=input.FileName;
        var destination=output.FileName;
        // Keep the offline review UI exclusive while its file snapshot and
        // digest are computed. A second click or a live CAN workflow cannot
        // concurrently replace the result shown to the operator.
        busy=true;
        try
        {
            var report=await Task.Run(()=>{
                var bytes=ObdJ1979BoundedEvidenceFile.Read(original,maximumBytes);
                var result=reviewer(bytes);
                if(!bytes.AsSpan().SequenceEqual(ObdJ1979BoundedEvidenceFile.Read(original,maximumBytes)))
                    throw new InvalidDataException("Evidence changed during review.");
                return result;
            });
            if(IsDisposed||Disposing)return;
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(destination,report,maximumBytes);
            functionalResults.Text=J1979RecipeText(savedKey)+
                Environment.NewLine+destination+
                Environment.NewLine+J1979RecipeText("Mode09Limits");
        }
        catch(Exception failure) when(failure is ArgumentException or IOException or
            InvalidDataException or UnauthorizedAccessException or
            System.Text.Json.JsonException or NotSupportedException)
        {
            if(!IsDisposed&&!Disposing)
                functionalResults.Text=J1979RecipeText(failedKey);
        }
        finally
        {
            busy=false;
        }
    }
}
