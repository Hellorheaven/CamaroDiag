using System.Drawing;
using System.Globalization;
using System.Text;
using System.Text.RegularExpressions;
using System.Windows.Forms;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private readonly Button functionalProjectCatalogue=Button(J1979RecipeText("CatalogueProject"));
    private readonly Button functionalVerifyCatalogue=Button(J1979RecipeText("CatalogueVerify"));
    private sealed record CatalogueInputs(string Catalogue,string Reference,string Pin,string Report,string Vin,string Output,string? Projection,bool Csv);

    private CatalogueInputs? ChooseCatalogueProjection(bool verify)
    {
        var action=J1979RecipeText(verify?"CatalogueVerify":"CatalogueProject");
        int extra=verify?1:0;
        using var dialog=new Form{Text=action,StartPosition=FormStartPosition.CenterParent,
            ClientSize=new Size(700,452+32*extra),MinimumSize=new Size(600,452+32*extra),MaximizeBox=false,MinimizeBox=false};
        using var grid=new TableLayoutPanel{Dock=DockStyle.Fill,Padding=new Padding(12),ColumnCount=3,RowCount=10+extra};
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,30));
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,55));
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,15));
        for(int i=0;i<7+extra;i++)grid.RowStyles.Add(new RowStyle(SizeType.Absolute,32));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent,100));
        grid.RowStyles.Add(new RowStyle(SizeType.Absolute,32));grid.RowStyles.Add(new RowStyle(SizeType.Absolute,42));
        TextBox Field(string key,int index,string value="",int maxLength=32767)
        {
            grid.Controls.Add(new Label{Text=J1979RecipeText(key),Dock=DockStyle.Fill,
                TextAlign=ContentAlignment.MiddleLeft},0,index);
            var field=new TextBox{Text=value,MaxLength=maxLength,Dock=DockStyle.Fill};
            grid.Controls.Add(field,1,index);return field;
        }
        var catalogue=Field("CatalogueFile",0);
        var reference=Field("CatalogueReference",1);
        var pin=Field("CataloguePin",2,maxLength:64);
        var report=Field("CatalogueRawReport",3);
        var vin=Field("LiveVin",4,functionalEvapVin.Text.Trim(),17);
        vin.CharacterCasing=CharacterCasing.Upper;
        var candidate=verify?Field("CatalogueProjectionInput",5):null;
        var output=Field(verify?"CatalogueProofOutput":"CatalogueOutput",5+extra);
        grid.SetColumnSpan(pin,2);grid.SetColumnSpan(vin,2);
        var csv=new CheckBox{Text=J1979RecipeText("CatalogueCsv"),Dock=DockStyle.Fill};
        grid.Controls.Add(csv,0,6+extra);grid.SetColumnSpan(csv,3);
        void Browse(TextBox field,int row,bool isOutput=false,bool any=false)
        {
            var button=new Button{Text=J1979RecipeText("CatalogueBrowse"),Dock=DockStyle.Fill};
            button.Click+=(_,_)=>
            {
                if(isOutput)
                {
                    using var picker=new SaveFileDialog{Filter=csv.Checked&&!verify?J1979RecipeText("CatalogueCsvFilter"):J1979RecipeText("JsonFilter"),
                        FileName=verify?"CamaroDiag_J1979_Catalogue_Verification.json":csv.Checked?"CamaroDiag_J1979_Catalogue.csv":"CamaroDiag_J1979_Catalogue.json",
                        AddExtension=true,DefaultExt=csv.Checked&&!verify?"csv":"json",OverwritePrompt=false};
                    if(picker.ShowDialog(dialog)==DialogResult.OK)field.Text=picker.FileName;
                }
                else
                {
                    using var picker=new OpenFileDialog{CheckFileExists=true,Multiselect=false,
                        Filter=any?J1979RecipeText("CatalogueAnyFile"):field==candidate&&csv.Checked?J1979RecipeText("CatalogueCsvFilter"):J1979RecipeText("JsonFilter")};
                    if(picker.ShowDialog(dialog)==DialogResult.OK)field.Text=picker.FileName;
                }
            };
            grid.Controls.Add(button,2,row);
        }
        Browse(catalogue,0);Browse(reference,1,any:true);Browse(report,3,any:true);
        if(candidate is not null)Browse(candidate,5);
        Browse(output,5+extra,true);
        var note=new Label{Text=J1979RecipeText(verify?"CatalogueVerifyScope":"CatalogueScope"),Dock=DockStyle.Fill};
        grid.Controls.Add(note,0,7+extra);grid.SetColumnSpan(note,3);
        var confirm=new CheckBox{Text=J1979RecipeText("CatalogueConfirm"),Dock=DockStyle.Fill};
        grid.Controls.Add(confirm,0,8+extra);grid.SetColumnSpan(confirm,3);
        var run=Button(action);
        var cancel=Button(J1979RecipeText("LegacyCancel"));cancel.DialogResult=DialogResult.Cancel;
        var buttons=new FlowLayoutPanel{Dock=DockStyle.Fill};
        buttons.Controls.Add(run);buttons.Controls.Add(cancel);grid.Controls.Add(buttons,0,9+extra);grid.SetColumnSpan(buttons,3);
        CatalogueInputs? Candidate()
        {
            if(!confirm.Checked||!Regex.IsMatch(pin.Text,@"\A[0-9a-f]{64}\z")||
                !Regex.IsMatch(vin.Text,@"\A[A-HJ-NPR-Z0-9]{17}\z"))return null;
            try
            {
                var rawPaths=new[]{catalogue.Text,reference.Text,report.Text,candidate?.Text,output.Text}
                    .OfType<string>().ToArray();
                if(rawPaths.Any(string.IsNullOrWhiteSpace))return null;
                var paths=rawPaths.Select(Path.GetFullPath).ToArray();
                if(paths.Distinct(StringComparer.OrdinalIgnoreCase).Count()!=paths.Length||
                    !paths.Take(paths.Length-1).All(File.Exists)||File.Exists(paths[^1])||Directory.Exists(paths[^1]))return null;
                return new(paths[0],paths[1],pin.Text,paths[2],vin.Text,paths[^1],verify?paths[3]:null,csv.Checked);
            }
            catch(ArgumentException){return null;}
            catch(NotSupportedException){return null;}
        }
        void Refresh()=>run.Enabled=Candidate() is not null;
        foreach(var field in new[]{catalogue,reference,pin,report,vin,output,candidate}.OfType<TextBox>())
            field.TextChanged+=(_,_)=>{confirm.Checked=false;Refresh();};
        confirm.CheckedChanged+=(_,_)=>Refresh();
        csv.CheckedChanged+=(_,_)=>{confirm.Checked=false;output.Clear();candidate?.Clear();Refresh();};
        CatalogueInputs? selected=null;
        run.Click+=(_,_)=>{if((selected=Candidate()) is not null)dialog.DialogResult=DialogResult.OK;};
        dialog.Controls.Add(grid);dialog.CancelButton=cancel;Refresh();
        return dialog.ShowDialog(this)==DialogResult.OK?selected:null;
    }

    private async Task ProjectWindowsCatalogueAsync(bool verify=false)
    {
        if(functionalCancellation is not null||busy||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
        var expiry=functionalAuthorizedUntil;
        var options=ChooseCatalogueProjection(verify);
        if(options is null||DateTimeOffset.UtcNow>=expiry||functionalAuthorizedUntil!=expiry||busy)return;
        using var cancellation=new CancellationTokenSource();
        functionalCancellation=cancellation;busy=true;
        functionalVerifyCatalogue.Enabled=functionalProjectCatalogue.Enabled=false;
        functionalRunLive.Enabled=functionalRunNetwork.Enabled=functionalRunNativeUsb.Enabled=
            functionalRunAll.Enabled=functionalRunJ1979.Enabled=functionalRunEvap.Enabled=
            functionalRunClear.Enabled=functionalRunLegacy.Enabled=functionalRunLegacyMutation.Enabled=
            functionalGoogleSignIn.Enabled=functionalExport.Enabled=false;
        functionalCancel.Enabled=true;
        bool Current()=>!cancellation.IsCancellationRequested&&DateTimeOffset.UtcNow<expiry&&
            functionalAuthorizedUntil==expiry;
        // No device or bridge API is touched. The same offline engine is
        // available from the CLI. Do not write a projection after private
        // access has expired or changed while the inputs were being read.
        try
        {
            var result=await Task.Run(()=>options.Projection is null?
                ObdJ1979CatalogueProjection.PublishFiles(options.Catalogue,options.Reference,options.Pin,
                    options.Report,options.Vin,options.Output,Current,options.Csv):
                ObdJ1979CatalogueProjection.VerifyFiles(options.Catalogue,options.Reference,options.Pin,
                    options.Report,options.Vin,options.Projection,options.Output,Current,options.Csv));
            if(!Current()||IsDisposed)return;
            var output=new StringBuilder();
            output.AppendLine(J1979RecipeText(verify?"CatalogueVerified":"CatalogueSaved"));
            output.AppendLine(options.Output);
            if(result.TryGetValue("counts",out var countValue)&&countValue is SortedDictionary<string,int> counts)
                foreach(var entry in counts)output.AppendLine(entry.Key+" : "+entry.Value.ToString(CultureInfo.CurrentCulture));
            // Mode 02 frame coverage belongs to the original CF/1 replay;
            // unknown document definitions are not an absence of ECU support.
            if(result.TryGetValue("catalogue_coverage",out var coverageValue)&&
                coverageValue is Dictionary<string,object?> coverage&&
                coverage.TryGetValue("frames",out var frameValue)&&
                frameValue is List<Dictionary<string,object?>> audited)
            {
                output.AppendLine(J1979RecipeText("CatalogueFrameCoverage"));
                foreach(var frame in audited)
                {
                    int number=(int)frame["frame"]!;
                    int unknown=((int[])frame["advertised_without_documentation"]!).Length;
                    int unrequested=((int[])frame["advertised_not_requested"]!).Length;
                    string inventory=(bool)frame["inventory_complete"]!?
                        J1979RecipeText("CatalogueInventoryComplete"):
                        J1979RecipeText("CatalogueInventoryIncomplete");
                    output.AppendLine(string.Format(CultureInfo.CurrentCulture,
                        J1979RecipeText("CatalogueFrameCoverageRow"),number.ToString("X2",CultureInfo.InvariantCulture),
                        unknown,unrequested,inventory));
                }
            }
            output.AppendLine(J1979RecipeText(verify?"CatalogueVerifyScope":"CatalogueScope"));
            MessageBox.Show(this,output.ToString(),J1979RecipeText(verify?"CatalogueVerify":"CatalogueProject"),MessageBoxButtons.OK,MessageBoxIcon.Information);
        }
        catch(OperationCanceledException){if(!IsDisposed&&!Disposing)functionalResults.Text=J1979RecipeText("Cancelled");}
        catch(Exception e) when(e is IOException or InvalidDataException or UnauthorizedAccessException or ArgumentException or
            System.Text.Json.JsonException or FormatException or InvalidOperationException or KeyNotFoundException or OverflowException)
        {
            if(!IsDisposed&&DateTimeOffset.UtcNow<expiry&&functionalAuthorizedUntil==expiry)
                ShowError(J1979RecipeText("CatalogueRejected")+" ("+e.GetType().Name+")");
        }
        finally
        {
            functionalCancellation=null;busy=false;
            if(!IsDisposed&&!Disposing)
            {
                functionalCancel.Enabled=false;functionalGoogleSignIn.Enabled=true;
                functionalRunLive.Enabled=functionalRunNetwork.Enabled=functionalRunNativeUsb.Enabled=
                    functionalRunAll.Enabled=functionalRunJ1979.Enabled=functionalRunEvap.Enabled=
                    functionalRunClear.Enabled=functionalRunLegacy.Enabled=functionalRunLegacyMutation.Enabled=
                    functionalVerifyCatalogue.Enabled=functionalProjectCatalogue.Enabled=
                    DateTimeOffset.UtcNow<functionalAuthorizedUntil;
            }
        }
    }
}
