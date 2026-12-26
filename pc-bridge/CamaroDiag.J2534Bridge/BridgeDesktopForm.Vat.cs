using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace CamaroDiag.J2534Bridge;

internal sealed partial class BridgeDesktopForm
{
    private CancellationTokenSource? vatInspectionCancellation;
    private CancellationTokenSource? vatPhysicalCancellation;

    private TabPage BuildVatTab()
    {
        bool fr=CultureInfo.CurrentUICulture.TwoLetterISOLanguageName=="fr";
        string T(string f,string e)=>fr?f:e;
        var tab=new TabPage(T("VAT / FlexFuel","VAT / FlexFuel"));
        var grid=new TableLayoutPanel{Dock=DockStyle.Fill,ColumnCount=1,RowCount=7,Padding=new Padding(12)};
        grid.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,100));
        for(int i=0;i<6;i++)grid.RowStyles.Add(new RowStyle(SizeType.AutoSize));
        grid.RowStyles.Add(new RowStyle(SizeType.Percent,100));
        var notice=new Label{AutoSize=true,Dock=DockStyle.Fill,Text=T(
            "Analyse locale GM ZIP ou vatbin.bin : définitions ECM/HVAC, clés, positions, conversions et parents de contrôle. Aucun identifiant d’écriture déduit.",
            "Local GM ZIP or vatbin.bin analysis: ECM/HVAC definitions, keys, positions, conversions and control parents. No inferred write identifier.")};
        var path=new TextBox{ReadOnly=true,Dock=DockStyle.Fill};
        var choose=Button(T("Ouvrir une archive…","Open archive…"));
        var analyze=Button(T("Analyser VAT hors ligne","Inspect VAT offline"));
        var stop=Button(T("Annuler","Cancel"));
        var fileRow=new TableLayoutPanel{AutoSize=true,Dock=DockStyle.Fill,ColumnCount=2};
        fileRow.ColumnStyles.Add(new ColumnStyle(SizeType.Percent,100));
        fileRow.ColumnStyles.Add(new ColumnStyle(SizeType.AutoSize));
        fileRow.Controls.Add(path,0,0);fileRow.Controls.Add(choose,1,0);
        var buttons=new FlowLayoutPanel{AutoSize=true,Dock=DockStyle.Fill,WrapContents=true};
        buttons.Controls.Add(analyze);buttons.Controls.Add(stop);
        var physicalNotice=new Label{AutoSize=true,Dock=DockStyle.Fill,Text=T(
            "ECM physique 7E0 / 7E8, profil 33 : OS 12648907. 20A3 renvoie un octet selon le BIN. 4D04 est une piste VAT absente de la table. Sept fenêtres mémoire GM 23/63 sont aussi observées, sans écriture. Sélectionnez le pilote J2534 dans Connexion Android et arrêtez le pont ainsi que la console.",
            "Physical ECM 7E0 / 7E8, profile 33: OS 12648907. The BIN lists one byte for 20A3. VAT candidate 4D04 is absent from the table. Seven GM 23/63 memory windows are also observed, without writing. Select the J2534 driver in Android connection and stop the bridge and console.")};
        var vin=new TextBox{CharacterCasing=CharacterCasing.Upper,MaxLength=17,Width=200,
            PlaceholderText=T("VIN attendu (17 caractères)","Expected VIN (17 characters)")};
        var read=Button(T("Lire les candidats ECU","Read ECU candidates"));
        var cancelRead=Button(T("Arrêter la lecture","Stop reading"));
        var physicalRow=new FlowLayoutPanel{AutoSize=true,Dock=DockStyle.Fill,WrapContents=true};
        physicalRow.Controls.Add(vin);physicalRow.Controls.Add(read);physicalRow.Controls.Add(cancelRead);
        var status=new Label{AutoSize=true,Dock=DockStyle.Fill};
        var output=new TextBox{Multiline=true,ReadOnly=true,Dock=DockStyle.Fill,ScrollBars=ScrollBars.Both,WordWrap=false};
        bool LocalBusy()=>vatInspectionCancellation!=null||vatPhysicalCancellation!=null;
        bool ValidVin()=>Regex.IsMatch(vin.Text,@"\A[A-HJ-NPR-Z0-9]{17}\z",RegexOptions.CultureInvariant);
        void Controls()
        {
            choose.Enabled=!LocalBusy();
            analyze.Enabled=!LocalBusy()&&!string.IsNullOrEmpty(path.Text);
            stop.Enabled=vatInspectionCancellation!=null;
            vin.Enabled=!LocalBusy();
            read.Enabled=!LocalBusy()&&ValidVin();
            cancelRead.Enabled=vatPhysicalCancellation!=null;
        }
        choose.Click+=(_,_)=>{
            if(LocalBusy())return;
            using var dialog=new OpenFileDialog{CheckFileExists=true,Filter="GM VAT (*.zip;*.bin)|*.zip;*.bin|Tous les fichiers (*.*)|*.*"};
            if(dialog.ShowDialog(this)!=DialogResult.OK)return;
            path.Text=dialog.FileName;output.Clear();status.Text="";Controls();
        };
        analyze.Click+=async (_,_)=>{
            if(LocalBusy()||string.IsNullOrEmpty(path.Text))return;
            using var cancellation=new CancellationTokenSource();
            vatInspectionCancellation=cancellation;Controls();output.Clear();
            string selected=path.Text;
            status.Text=T("Analyse locale…","Local inspection…");
            try
            {
                string json=await Task.Run(()=>NativeVatNumericReview.InspectLocalFile(selected,cancellation.Token));
                if(IsDisposed||Disposing||cancellation.IsCancellationRequested)return;
                if(json.Length>16*1024*1024){status.Text=T("Rapport trop volumineux pour cet aperçu.","Report exceeds preview limit.");return;}
                output.Text=json;status.Text=T("Analyse documentaire terminée, sans qualification véhicule.","Documentary inspection complete, no vehicle qualification.");
            }
            catch(OperationCanceledException){if(!IsDisposed&&!Disposing)status.Text=T("Analyse annulée.","Inspection cancelled.");}
            catch(Exception e) when(e is IOException or InvalidDataException or ArgumentException or OverflowException or UnauthorizedAccessException)
            {if(!IsDisposed&&!Disposing)status.Text=T("Fichier illisible ou format non pris en charge.","Unreadable file or unsupported format.");}
            finally{vatInspectionCancellation=null;if(!IsDisposed&&!Disposing)Controls();}
        };
        stop.Click+=(_,_)=>vatInspectionCancellation?.Cancel();
        vin.TextChanged+=(_,_)=>{output.Clear();status.Text="";Controls();};
        cancelRead.Click+=(_,_)=>vatPhysicalCancellation?.Cancel();
        read.Click+=async (_,_)=>{
            if(LocalBusy()||!ValidVin()||busy||bridgeTask is {IsCompleted:false}||consoleDevice!=null||
                doIpConsoleDiscoveryCancellation!=null||adapter.SelectedItem is not AdapterChoice choice)
            {status.Text=T("Arrêtez les autres opérations et sélectionnez un pilote.","Stop other operations and select a driver.");return;}
            if(MessageBox.Show(this,T("Véhicule immobile, contact et alimentation stables ? Lecture seule, référence de démarrage, deux candidats VAT et sept fenêtres mémoire, aucun résultat ne vaut autorisation d’écriture.",
                "Stationary vehicle, stable ignition and power? Read-only: boot part, two VAT candidates and seven memory windows; no result authorizes writing."),
                T("Confirmer la lecture","Confirm read"),MessageBoxButtons.YesNo,MessageBoxIcon.Question,MessageBoxDefaultButton.Button2)!=DialogResult.Yes)return;
            if(busy||bridgeTask is {IsCompleted:false}||consoleDevice!=null||
                doIpConsoleDiscoveryCancellation!=null||!ValidVin()||adapter.SelectedItem is not AdapterChoice current||current!=choice)return;
            string expected=vin.Text;
            using var cancellation=new CancellationTokenSource();
            vatPhysicalCancellation=cancellation;Controls();output.Clear();
            adapter.Enabled=false;
            status.Text=T("Lecture physique en cours…","Physical read in progress…");
            try { await RunBusyAsync(async ()=>{
                try
                {
                    var report=await Task.Run(()=>NativeFlexFuelVatProbe.ReadPhysical(choice.Adapter,expected,cancellation.Token));
                    if(IsDisposed||Disposing)return;
                    output.Text=JsonSerializer.Serialize(report,new JsonSerializerOptions{WriteIndented=true,PropertyNamingPolicy=JsonNamingPolicy.SnakeCaseLower});
                    status.Text=report.completed?T("Lecture terminée. Sémantique non vérifiée.","Read complete. Semantics unverified."):
                        T("Lecture incomplète : ","Incomplete read: ")+report.stopReason;
                }
                catch(OperationCanceledException){if(!IsDisposed&&!Disposing)status.Text=T("Lecture arrêtée.","Read stopped.");}
            }); } finally {
                vatPhysicalCancellation=null;
                if(!IsDisposed&&!Disposing){adapter.Enabled=true;Controls();}
            }
        };
        grid.Controls.Add(notice,0,0);grid.Controls.Add(fileRow,0,1);grid.Controls.Add(buttons,0,2);
        grid.Controls.Add(physicalNotice,0,3);grid.Controls.Add(physicalRow,0,4);grid.Controls.Add(status,0,5);
        grid.Controls.Add(output,0,6);tab.Controls.Add(grid);Controls();return tab;
    }
}
