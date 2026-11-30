using System.Globalization;
using System.Windows.Forms;
using CamaroDiagConnectors.Windows;

namespace CamaroDiag.J2534Bridge;
internal sealed partial class BridgeDesktopForm
{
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
        WideRow(fields,panel,325);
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
    }
}
