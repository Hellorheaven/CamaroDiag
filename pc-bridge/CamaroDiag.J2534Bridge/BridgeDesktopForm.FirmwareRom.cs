using System.Globalization;
using System.Windows.Forms;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;
internal sealed partial class BridgeDesktopForm
{
    private string? SelectFirmwareChoice(string title,string[] options){
        using var dialog=new Form{Text=title,Width=550,Height=220,StartPosition=FormStartPosition.CenterParent};
        var list=new ComboBox{DropDownStyle=ComboBoxStyle.DropDownList,Dock=DockStyle.Top};
        list.Items.AddRange(options.Cast<object>().ToArray());
        var ok=new Button{Text="OK",Dock=DockStyle.Bottom,DialogResult=DialogResult.OK,Enabled=false};
        list.SelectedIndexChanged+=(_,_)=>ok.Enabled=list.SelectedIndex>=0;
        dialog.Controls.Add(list);dialog.Controls.Add(ok);
        return dialog.ShowDialog(this)==DialogResult.OK?list.SelectedItem as string:null;
    }
    private void AddFirmwareRomSection(TableLayoutPanel fields){
        var panel=new FlowLayoutPanel{Dock=DockStyle.Fill,FlowDirection=FlowDirection.TopDown,WrapContents=false,AutoScroll=true};
        var heading=new Label{Text=DebugText("RomTitle"),AutoSize=true};
        var instructions=new Label{Text=DebugText("RomInstructions"),AutoSize=true,MaximumSize=new System.Drawing.Size(700,0)};
        var port=new ComboBox{DropDownStyle=ComboBoxStyle.DropDownList,Width=250};
        var refresh=Button(DebugText("RomRefresh"));
        var isolated=new CheckBox{Text=DebugText("RomIsolated"),AutoSize=true,MaximumSize=new System.Drawing.Size(700,0)};
        var probeRom=Button(DebugText("RomProbe"));
        var package=Button(DebugText("PackageInspect"));
        var status=new Label{AutoSize=true,MaximumSize=new System.Drawing.Size(700,0)};
        var updateFirmware=Button(DebugText("UsbUpdateStart"));
        var cancelUpdate=Button(DebugText("UsbUpdateCancel"));
        var progress=new ProgressBar{Width=250,Minimum=0,Maximum=100};
        panel.Controls.AddRange([heading,instructions,port,refresh,isolated,probeRom,package,updateFirmware,cancelUpdate,progress,status]);
        WideRow(fields,panel,440);
        bool running=false,wasAllowed=false;
        CancellationTokenSource? cancellation=null;
        bool Idle()=>!busy&&bridgeTask is not { IsCompleted:false }&&!bridgeListening&&consoleDevice is null&&functionalCancellation is null;
        void Reset(){port.Items.Clear();isolated.Checked=false;status.Text="";}
        void Update(){
            if(IsDisposed||Disposing)return;
            bool allowed=DateTimeOffset.UtcNow<functionalAuthorizedUntil;
            if(!allowed){
                cancellation?.Cancel();
                if(wasAllowed)Reset();
            }
            wasAllowed=allowed;
            panel.Visible=allowed;
            refresh.Enabled=port.Enabled=isolated.Enabled=allowed&&!running&&Idle();
            package.Enabled=allowed&&!running&&Idle();
            updateFirmware.Enabled=allowed&&!running&&Idle()&&isolated.Checked&&port.SelectedItem is string;
            cancelUpdate.Enabled=running&&cancellation!=null;
            probeRom.Enabled=allowed&&!running&&Idle()&&isolated.Checked&&port.SelectedItem is string;
        }
        refresh.Click+=(_,_)=>{
            if(!Idle()||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
            Reset();
            try{port.Items.AddRange(FirmwareUsbSerial.EnumerateNativePorts().Cast<object>().ToArray());}
            catch(Exception){status.Text=DebugText("RomError");}
            Update();
        };
        port.SelectedIndexChanged+=(_,_)=>{isolated.Checked=false;status.Text="";Update();};
        isolated.CheckedChanged+=(_,_)=>Update();
        package.Click+=async(_,_)=>{
            if(!Idle()||running||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
            using var dialog=new OpenFileDialog{Title=DebugText("PackageInspect"),Filter="Firmware (*.cdu;*.cdfi)|*.cdu;*.cdfi|All files (*.*)|*.*",CheckFileExists=true};
            if(dialog.ShowDialog(this)!=DialogResult.OK||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
            running=true;Update();
            try{
                var details=await Task.Run(()=>ConnectorFirmwarePackageCli.Inspect(dialog.FileName));
                if(IsDisposed||Disposing||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
                var json=System.Text.Json.JsonSerializer.Serialize(details,new System.Text.Json.JsonSerializerOptions{WriteIndented=true});
                MessageBox.Show(this,json,DebugText("PackageInspect"),MessageBoxButtons.OK,MessageBoxIcon.Information);
                status.Text=DebugText("PackageReviewed");
            }catch(Exception){if(!IsDisposed&&!Disposing)status.Text=DebugText("PackageInvalid");}
            finally{running=false;Update();}
        };
        probeRom.Click+=async(_,_)=>{
            if(!Idle()||!isolated.Checked||port.SelectedItem is not string selected||DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
            running=true;
            cancellation=new CancellationTokenSource();var token=cancellation.Token;
            Update();
            try{
                await RunBusyAsync(async()=>{
                    // A fresh existing Firebase owner sign-in, no storage or new role.
                    var expires=await DesktopOwnerGoogleAuth.SignInAsync();
                    if(token.IsCancellationRequested||DateTimeOffset.UtcNow>=expires||bridgeListening||
                        bridgeTask is { IsCompleted:false }||consoleDevice is not null||functionalCancellation is not null)
                        throw new IOException(DebugText("RomBusy"));
                    var result=await Task.Run(()=>FirmwareUsbSerial.Probe(selected,()=>!token.IsCancellationRequested&&DateTimeOffset.UtcNow<expires));
                    if(token.IsCancellationRequested||DateTimeOffset.UtcNow>=expires||IsDisposed||Disposing)return;
                    status.Text=string.Format(CultureInfo.CurrentCulture,DebugText("RomResult"),result.ChipId,result.EcoVersion,result.Flags,result.FlashCryptCount);
                });
            }catch(Exception){if(!IsDisposed&&!Disposing)status.Text=DebugText("RomError");}
            finally{running=false;cancellation?.Dispose();cancellation=null;Update();}
        };

        cancelUpdate.Click+=(_,_)=>cancellation?.Cancel();
        updateFirmware.Click+=async(_,_)=>{
            if(!Idle()||running||!isolated.Checked||port.SelectedItem is not string selected||
                DateTimeOffset.UtcNow>=functionalAuthorizedUntil)return;
            running=true;progress.Value=0;
            cancellation=new CancellationTokenSource();var token=cancellation.Token;
            Update();
            try{
                await RunBusyAsync(async()=>{
                    var session=await DesktopOwnerGoogleAuth.SignInFirmwareAsync();
                    var store=new WindowsFirmwareTrustStore(session.Uid);
                    bool Current()=>!token.IsCancellationRequested&&DateTimeOffset.UtcNow<session.Expires&&
                        DateTimeOffset.UtcNow<functionalAuthorizedUntil&&!bridgeListening&&
                        bridgeTask is not {IsCompleted:false}&&consoleDevice is null&&functionalCancellation is null;
                    if(!Current())throw new IOException(DebugText("RomBusy"));
                    string[] boards=store.Boards();
                    if(boards.Length==0)throw new IOException(DebugText("UsbUpdateNoTrust"));
                    string board=SelectFirmwareChoice(DebugText("UsbUpdateBoard"),boards)??throw new OperationCanceledException();
                    using var trust=store.Load(board);
                    // A fresh server-side rights check at every approval. The
                    // USB worker never writes without live local admission.
                    bool Approve(string label){
                        if(!Current()||!session.CheckAsync(token).GetAwaiter().GetResult())return false;
                        bool yes=(bool)Invoke(new Func<bool>(()=>Current()&&MessageBox.Show(this,
                            DebugText(label),DebugText("UsbUpdateStart"),MessageBoxButtons.YesNo,
                            MessageBoxIcon.Warning)==DialogResult.Yes));
                        return yes&&Current()&&session.CheckAsync(token).GetAwaiter().GetResult();
                    }
                    string Reconnect(int timeout){
                        long end=Environment.TickCount64+timeout;
                        // Observe disappearance of the old native USB port
                        // before allowing explicit selection and reauthentication.
                        bool detached=false;
                        while(Current()&&Environment.TickCount64<end){
                            var ports=FirmwareUsbSerial.EnumerateNativePorts();
                            if(!ports.Contains(selected,StringComparer.OrdinalIgnoreCase))detached=true;
                            if(detached&&ports.Count>0){
                                string? choice=(string?)Invoke(new Func<string?>(()=>SelectFirmwareChoice(
                                    DebugText("UsbUpdateReconnect"),ports.ToArray())));
                                if(choice!=null&&Current()&&Environment.TickCount64<end)return choice;
                                throw new OperationCanceledException();
                            }
                            token.WaitHandle.WaitOne(150);
                        }
                        throw new IOException("USB reconnection deadline");
                    }
                    var identity=await Task.Run(()=>{
                        using var operation=WindowsFirmwareUpdateOperation.Open(selected,trust.Credential,trust.Board,
                            trust.Publisher,trust.Pin,Current,Reconnect);
                        var challenge=operation.ReadChallenge();
                        string? path=(string?)Invoke(new Func<string?>(()=>{
                            if(!Current())return null;
                            var challengeText=$"board={challenge.BoardHex}\nnonce={challenge.NonceHex}\nversion={challenge.InstalledVersion}\ncapacity={challenge.Capacity}";
                            using var prompt=new Form{Text=DebugText("UsbUpdateChallenge"),Width=650,Height=240,
                                StartPosition=FormStartPosition.CenterParent};
                            var details=new TextBox{Multiline=true,ReadOnly=true,Dock=DockStyle.Fill,Text=challengeText};
                            var copy=new Button{Text=DebugText("UsbUpdateCopy"),Dock=DockStyle.Bottom};
                            copy.Click+=(_,_)=>Clipboard.SetText(challengeText);
                            var choose=new Button{Text=DebugText("UsbUpdatePackage"),Dock=DockStyle.Bottom,DialogResult=DialogResult.OK};
                            prompt.Controls.Add(details);prompt.Controls.Add(copy);prompt.Controls.Add(choose);
                            using var timer=new System.Windows.Forms.Timer{Interval=250};
                            timer.Tick+=(_,_)=>{if(!Current())prompt.Close();};timer.Start();
                            if(prompt.ShowDialog(this)!=DialogResult.OK||!Current())return null;
                            using var dialog=new OpenFileDialog{Filter="Signed firmware (*.cdu)|*.cdu",CheckFileExists=true};
                            return dialog.ShowDialog(this)==DialogResult.OK&&Current()?dialog.FileName:null;
                        }));
                        if(path==null||!Current())throw new OperationCanceledException();
                        return operation.Install(new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read),
                            ()=>Approve("UsbUpdateTransfer"),()=>Approve("UsbUpdateActivate"),(done,total)=>{
                                if(!Current())throw new OperationCanceledException();
                                int percent=(int)((long)done*100/Math.Max(total,1));
                                if(!IsDisposed&&!Disposing)BeginInvoke(new Action(()=>{
                                    if(!IsDisposed&&!Disposing)progress.Value=Math.Clamp(percent,0,100);
                                }));
                            });
                    },token);
                    if(Current()&&!IsDisposed&&!Disposing)
                        status.Text=string.Format(CultureInfo.CurrentCulture,DebugText("UsbUpdateSuccess"),identity.Version);
                });
            }catch(Exception){if(!IsDisposed&&!Disposing)status.Text=DebugText("UsbUpdateFailed");}
            finally{running=false;cancellation?.Dispose();cancellation=null;Update();}
        };
        var timer=new System.Windows.Forms.Timer{Interval=500};
        timer.Tick+=(_,_)=>Update();timer.Start();
        Disposed+=(_,_)=>{cancellation?.Cancel();timer.Dispose();};
        Update();
    }
}
