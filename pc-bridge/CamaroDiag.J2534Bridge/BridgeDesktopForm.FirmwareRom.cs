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
        panel.Controls.AddRange([heading,instructions,port,refresh,isolated,probeRom,package,status]);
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

        var timer=new System.Windows.Forms.Timer{Interval=500};
        timer.Tick+=(_,_)=>Update();timer.Start();
        Disposed+=(_,_)=>{cancellation?.Cancel();timer.Dispose();};
        Update();
        AddFirmwareIntegritySection(fields);
    }
    private void AddFirmwareIntegritySection(TableLayoutPanel fields){
        var panel=new FlowLayoutPanel{Dock=DockStyle.Fill,FlowDirection=FlowDirection.TopDown,WrapContents=false,AutoScroll=true};
        var title=new Label{Text=DebugText("IntegrityTitle"),AutoSize=true};
        var intro=new Label{Text=DebugText("IntegrityIntro"),AutoSize=true,MaximumSize=new System.Drawing.Size(700,0)};
        var port=new ComboBox{DropDownStyle=ComboBoxStyle.DropDownList,Width=250};
        var refresh=Button(DebugText("RomRefresh"));
        var chooseImage=Button(DebugText("IntegrityImage"));
        var chooseChecksum=Button(DebugText("IntegrityChecksum"));
        var isolated=new CheckBox{Text=DebugText("RomIsolated"),AutoSize=true,MaximumSize=new System.Drawing.Size(700,0)};
        var start=Button(DebugText("UsbUpdateStart"));
        var cancel=Button(DebugText("UsbUpdateCancel"));
        var progress=new ProgressBar{Width=250,Minimum=0,Maximum=100};
        var status=new Label{AutoSize=true,MaximumSize=new System.Drawing.Size(700,0)};
        panel.Controls.AddRange([title,intro,port,refresh,chooseImage,chooseChecksum,isolated,start,cancel,progress,status]);
        WideRow(fields,panel,440);
        string? imagePath=null,checksumPath=null;
        CancellationTokenSource? cancellation=null;
        bool running=false;
        bool Idle()=>!busy&&bridgeTask is not {IsCompleted:false}&&!bridgeListening&&consoleDevice is null&&functionalCancellation is null;
        void Update(){
            if(IsDisposed||Disposing)return;
            bool ready=Idle()&&!running;
            refresh.Enabled=port.Enabled=chooseImage.Enabled=chooseChecksum.Enabled=isolated.Enabled=ready;
            start.Enabled=ready&&isolated.Checked&&port.SelectedItem is string&&imagePath!=null&&checksumPath!=null;
            cancel.Enabled=running&&cancellation!=null;
        }
        refresh.Click+=(_,_)=>{
            if(!Idle()||running)return;
            try{
                port.Items.Clear();isolated.Checked=false;
                port.Items.AddRange(FirmwareUsbSerial.EnumerateNativePorts().Cast<object>().ToArray());
            }catch(Exception){status.Text=DebugText("RomError");}
            Update();
        };
        port.SelectedIndexChanged+=(_,_)=>{isolated.Checked=false;Update();};
        isolated.CheckedChanged+=(_,_)=>Update();
        chooseImage.Click+=(_,_)=>{
            using var dialog=new OpenFileDialog{Filter="Firmware (*.bin)|*.bin",CheckFileExists=true};
            if(dialog.ShowDialog(this)==DialogResult.OK){imagePath=dialog.FileName;chooseImage.Text=Path.GetFileName(imagePath);}
            Update();
        };
        chooseChecksum.Click+=(_,_)=>{
            using var dialog=new OpenFileDialog{Filter="SHA-256 (*.sha256)|*.sha256",CheckFileExists=true};
            if(dialog.ShowDialog(this)==DialogResult.OK){checksumPath=dialog.FileName;chooseChecksum.Text=Path.GetFileName(checksumPath);}
            Update();
        };
        cancel.Click+=(_,_)=>cancellation?.Cancel();
        start.Click+=async(_,_)=>{
            if(!Idle()||running||!isolated.Checked||port.SelectedItem is not string selected||
                imagePath is not string image||checksumPath is not string checksum)return;
            running=true;progress.Value=0;status.Text="";
            cancellation=new CancellationTokenSource();var token=cancellation.Token;Update();
            bool Current()=>!token.IsCancellationRequested&&!bridgeListening&&
                bridgeTask is not {IsCompleted:false}&&consoleDevice is null&&functionalCancellation is null;
            try{
                await RunBusyAsync(async()=>{
                    try{
                        await Task.Run(()=>{
                            var bytes=Esp32FirmwareIntegrity.ReadBounded(File.OpenRead(image),Esp32FirmwareIntegrity.MaxImageBytes);
                            var expected=Esp32FirmwareIntegrity.Checksum(
                                System.Text.Encoding.ASCII.GetString(Esp32FirmwareIntegrity.ReadBounded(File.OpenRead(checksum),4096)),
                                Path.GetFileName(image));
                            Esp32FirmwareIntegrity.Update(new FirmwareUsbSerial(selected,Current),bytes,expected,Current,(done,total)=>{
                                if(!Current())throw new OperationCanceledException();
                                int percent=(int)((long)done*100/Math.Max(total,1));
                                if(!IsDisposed&&!Disposing)BeginInvoke(new Action(()=>{
                                    if(!IsDisposed&&!Disposing)progress.Value=Math.Clamp(percent,0,100);
                                }));
                            });
                        },token);
                        if(!IsDisposed&&!Disposing)status.Text=DebugText("IntegritySuccess");
                    }catch(Exception){
                        if(!IsDisposed&&!Disposing)status.Text=DebugText("IntegrityFailed");
                        throw;
                    }
                });
            }finally{running=false;cancellation?.Dispose();cancellation=null;isolated.Checked=false;Update();}
        };
        var timer=new System.Windows.Forms.Timer{Interval=500};
        timer.Tick+=(_,_)=>Update();timer.Start();
        Disposed+=(_,_)=>{cancellation?.Cancel();timer.Dispose();};
        Update();
    }
}
