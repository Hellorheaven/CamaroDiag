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
        Func<byte[],byte[]> reviewer)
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
        try
        {
            var report=await Task.Run(()=>{
                // Source cannot silently grow, and no input outside a
                // bounded, stable regular file is accepted by this workflow.
                using var stream=new FileStream(original,FileMode.Open,
                    FileAccess.Read,FileShare.Read);
                if(stream.Length is <2 or >64*1024)
                    throw new InvalidDataException("SAE J1979 evidence exceeds 64 KiB.");
                var bytes=new byte[checked((int)stream.Length)];
                stream.ReadExactly(bytes);
                if(stream.ReadByte()!=-1)
                    throw new InvalidDataException("Evidence size changed during reading.");
                return reviewer(bytes);
            });
            if(IsDisposed||Disposing)return;
            ObdJ1979VehicleInfoDiscoveryReport.WriteNew(destination,report);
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
    }
}
