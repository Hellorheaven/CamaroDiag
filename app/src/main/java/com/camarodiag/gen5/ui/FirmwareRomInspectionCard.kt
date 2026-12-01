package com.camarodiag.gen5.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.camarodiag.connectors.Esp32S3RomProbe
import com.camarodiag.gen5.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class RomUsbSelection(val device:UsbDevice,val control:Int,val data:Int)

private fun romUsbDevices(manager:UsbManager):List<RomUsbSelection> =
    manager.deviceList.values.mapNotNull { device ->
        if(device.vendorId!=0x303a||device.productId!=0x1001)return@mapNotNull null
        val all=(0 until device.interfaceCount).map(device::getInterface)
        val control=all.singleOrNull{it.interfaceClass==UsbConstants.USB_CLASS_COMM}
            ?:return@mapNotNull null
        val data=all.singleOrNull{it.interfaceClass==UsbConstants.USB_CLASS_CDC_DATA}
            ?:return@mapNotNull null
        if(control.id==data.id)return@mapNotNull null
        RomUsbSelection(device,control.id,data.id)
    }.sortedBy{it.device.deviceId}

/** Owner-only ROM probe. Permission grants never trigger a flash or auto-retry. */
@Composable
internal fun FirmwareRomInspectionCard(
    available:Boolean,
    accountUid:String?,
    connectionGeneration:Long,
    onInspect:suspend (UsbDevice,Int,Int)->Esp32S3RomProbe.SecurityInfo
){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(UsbManager::class.java)} ?:return
    val scope=rememberCoroutineScope()
    var devices by remember(manager){mutableStateOf(romUsbDevices(manager))}
    var selected by remember(manager){mutableStateOf<RomUsbSelection?>(null)}
    var isolated by remember{mutableStateOf(false)}
    var running by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    var info by remember{mutableStateOf<Esp32S3RomProbe.SecurityInfo?>(null)}
    var permissionRevision by remember{mutableStateOf(0)}
    var selectionGeneration by remember{mutableStateOf(0L)}
    var probeJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    val latestAccount by rememberUpdatedState(accountUid)
    val action=context.packageName+".FIRMWARE_ROM_USB_PERMISSION"
    fun invalidate(){
        selectionGeneration++
        probeJob?.cancel()
        selected=null;isolated=false;info=null;error=false
    }
    fun refresh(){
        val fresh=romUsbDevices(manager)
        devices=fresh
        if(selected != null && selected !in fresh)invalidate()
        permissionRevision++
    }
    DisposableEffect(manager,action){
        val receiver=object:BroadcastReceiver(){
            override fun onReceive(ctx:Context,intent:Intent){
                if(intent.action==UsbManager.ACTION_USB_DEVICE_DETACHED){
                    // Even a rapid detach/reattach can reuse an Android device name.
                    // Invalidate an ongoing inspection before enumerating again.
                    invalidate()
                    refresh()
                }else if(intent.action==action||intent.action==UsbManager.ACTION_USB_DEVICE_ATTACHED)refresh()
            }
        }
        ContextCompat.registerReceiver(context,receiver,IntentFilter().apply{
            addAction(action);addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose{probeJob?.cancel();context.unregisterReceiver(receiver)}
    }
    LaunchedEffect(accountUid){invalidate();refresh()}
    // The probe itself acquires a connection generation. Ignore that transition
    // while it owns the USB link, but discard cached results after another operation.
    LaunchedEffect(connectionGeneration){if(!running){info=null;isolated=false}}
    val selection=selected
    val granted=remember(selection,permissionRevision){selection?.device?.let(manager::hasPermission)==true}
    Card(modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(stringResource(R.string.firmware_rom_title),style=MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.firmware_rom_intro),style=MaterialTheme.typography.bodyMedium)
            if(!available&&!running)Text(stringResource(R.string.firmware_rom_disconnect))
            OutlinedButton(onClick={refresh();error=false},enabled=!running,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.firmware_rom_refresh))
            }
            if(devices.isEmpty())Text(stringResource(R.string.firmware_rom_none))
            for(device in devices){
                OutlinedButton(onClick={selectionGeneration++;selected=device;isolated=false;info=null;error=false;permissionRevision++},
                    enabled=available&&!running,modifier=Modifier.fillMaxWidth()){
                    Text((if(selected==device)"✓ " else "")+
                        stringResource(R.string.firmware_rom_device,device.device.deviceId))
                }
            }
            if(selection!=null){
                if(!granted)OutlinedButton(onClick={
                    val intent=Intent(action).setPackage(context.packageName)
                    val pending=PendingIntent.getBroadcast(context,5048,intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    try{manager.requestPermission(selection.device,pending)}catch(_:Exception){error=true}
                },enabled=available&&!running,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.firmware_rom_permission))
                }
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=isolated,onCheckedChange={isolated=it;info=null},enabled=available&&!running)
                    Text(stringResource(R.string.firmware_rom_isolated),style=MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick={
                    if(!isolated||!manager.hasPermission(selection.device)||latestAccount==null)return@OutlinedButton
                    val generation=selectionGeneration
                    val owner=latestAccount
                    running=true;error=false;info=null
                    probeJob=scope.launch{
                        try{
                            val result=onInspect(selection.device,selection.control,selection.data)
                            if(selectionGeneration==generation&&latestAccount==owner&&selected==selection&&isolated&&manager.hasPermission(selection.device)&&
                                manager.deviceList[selection.device.deviceName]==selection.device)info=result
                        }catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){if(selectionGeneration==generation&&latestAccount==owner)error=true}
                        finally{running=false;probeJob=null}
                    }
                },enabled=available&&!running&&isolated&&granted,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(running)R.string.firmware_rom_running else R.string.firmware_rom_probe))
                }
            }
            info?.let{
                Text(stringResource(R.string.firmware_rom_result,it.chipId,it.ecoVersion,
                    "0x"+it.flags.toString(16),it.flashCryptCount))
                Text(stringResource(R.string.firmware_rom_not_authorized),style=MaterialTheme.typography.bodySmall)
            }
            if(error)Text(stringResource(R.string.firmware_rom_error),color=MaterialTheme.colorScheme.error)
        }
    }
}

/** Public connector maintenance. USB permission and explicit vehicle isolation,
 * no owner key, challenge or signing service. */
@Composable
internal fun FirmwareUsbUpdateCard(
    available:Boolean,
    ownerTestsAllowed:Boolean,
    viewModel:MainViewModel,
    romInspection:(@Composable () -> Unit)?=null
){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(UsbManager::class.java)}?:return
    val scope=rememberCoroutineScope()
    val action=context.packageName+".FIRMWARE_UPDATE_USB_PERMISSION"
    var devices by remember{mutableStateOf(romUsbDevices(manager))}
    var selected by remember{mutableStateOf<RomUsbSelection?>(null)}
    var isolated by remember{mutableStateOf(false)}
    var image by remember{mutableStateOf<android.net.Uri?>(null)}
    var checksum by remember{mutableStateOf<android.net.Uri?>(null)}
    var directory by remember{mutableStateOf<android.net.Uri?>(null)}
    var official by remember{mutableStateOf<CamaroDiagBenchFirmwareImage?>(null)}
    var checking by remember{mutableStateOf(false)}
    var lookupJob by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var firstInstall by remember{mutableStateOf(false)}
    var selectFirstInstall by remember{mutableStateOf(false)}
    var showRomInspection by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var revision by remember{mutableStateOf(0)}
    var done by remember{mutableStateOf(0)}
    var total by remember{mutableStateOf(0)}
    var success by remember{mutableStateOf(false)}
    var firstInstallSuccess by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    val running=job!=null
    fun refresh(){
        devices=romUsbDevices(manager)
        if(selected !in devices){selected=null;isolated=false}
        revision++
    }
    DisposableEffect(manager,action){
        val receiver=object:BroadcastReceiver(){
            override fun onReceive(ctx:Context,intent:Intent){
                if(intent.action==UsbManager.ACTION_USB_DEVICE_DETACHED){
                    val detached=androidx.core.content.IntentCompat.getParcelableExtra(intent,UsbManager.EXTRA_DEVICE,UsbDevice::class.java)
                    if(detached==null||detached.deviceName==selected?.device?.deviceName){
                        job?.cancel();selected=null;isolated=false
                    }
                }
                refresh()
            }
        }
        ContextCompat.registerReceiver(context,receiver,IntentFilter().apply{
            addAction(action);addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose{job?.cancel();lookupJob?.cancel();context.unregisterReceiver(receiver)}
    }
    val imagePicker=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){
        image=it;official=null;success=false;failed=false
    }
    val checksumPicker=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){
        checksum=it;official=null;success=false;failed=false
    }
    LaunchedEffect(ownerTestsAllowed){
        if(!ownerTestsAllowed){
            if(firstInstall)job?.cancel()
            directory=null
            selectFirstInstall=false
            showRomInspection=false
        }
    }
    val directoryPicker=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()){
        directory=it;success=false;failed=false
    }
    val target=selected
    val granted=remember(target,revision){target?.device?.let(manager::hasPermission)==true}
    Card(modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(stringResource(R.string.firmware_update_usb_title),style=MaterialTheme.typography.titleLarge)
            if (ownerTestsAllowed) {
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=selectFirstInstall,onCheckedChange={
                        selectFirstInstall=it;isolated=false;success=false;failed=false
                    },enabled=available&&!running&&!checking)
                    Text(stringResource(R.string.firmware_first_install_title))
                }
            }
            if(selectFirstInstall) Text(stringResource(R.string.firmware_first_install_intro))
            else Text(stringResource(R.string.firmware_integrity_intro))
            OutlinedButton(onClick={refresh()},enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.firmware_rom_refresh))
            }
            if(devices.isEmpty())Text(stringResource(R.string.firmware_rom_none))
            for(device in devices)OutlinedButton(onClick={selected=device;isolated=false;revision++},
                enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){
                Text((if(selected==device)"✓ " else "")+stringResource(R.string.firmware_rom_device,device.device.deviceId))
            }
            if(target!=null&&!granted)OutlinedButton(onClick={
                try{
                    val intent=Intent(action).setPackage(context.packageName)
                    val pending=PendingIntent.getBroadcast(context,5049,intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    manager.requestPermission(target.device,pending)
                }catch(_:Exception){failed=true}
            },enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.firmware_rom_permission))}
            Row(verticalAlignment=Alignment.CenterVertically){
                Checkbox(checked=isolated,onCheckedChange={isolated=it},enabled=available&&!running)
                Text(stringResource(R.string.firmware_rom_isolated))
            }
            if(!selectFirstInstall){
            for((asset,label) in listOf(
                CamaroDiagFirmwareBenchPolicy.ASCII_IMAGE to R.string.firmware_integrity_github_ascii,
                CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE to R.string.firmware_integrity_github_binary)){
                OutlinedButton(onClick={
                    if(checking||running)return@OutlinedButton
                    checking=true;official=null;image=null;checksum=null;success=false;failed=false
                    lookupJob=scope.launch{
                        try{
                            official=CamaroDiagFirmwareBenchDownloads.latestBenchImage(asset)
                            failed=official==null
                        }catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){failed=true}
                        finally{checking=false;lookupJob=null}
                    }
                },enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(label))
                }
            }
            if(checking)Text(stringResource(R.string.firmware_integrity_github_checking))
            official?.let{
                Text(stringResource(R.string.firmware_integrity_github_selected,it.assetName,it.sourceSha.take(10)))
            }
            OutlinedButton(onClick={imagePicker.launch(arrayOf("*/*"))},enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){
                Text((if(image!=null)"✓ " else "")+stringResource(R.string.firmware_integrity_image))
            }
            OutlinedButton(onClick={checksumPicker.launch(arrayOf("*/*"))},enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){
                Text((if(checksum!=null)"✓ " else "")+stringResource(R.string.firmware_integrity_checksum))
            }

            OutlinedButton(onClick={
                val device=selected?:return@OutlinedButton
                val release=official
                val binary=image
                val sha=checksum
                if(release==null&&(binary==null||sha==null))return@OutlinedButton
                if(!available||checking||!isolated||!manager.hasPermission(device.device)||job!=null)return@OutlinedButton
                failed=false;success=false;firstInstallSuccess=false;done=0;total=0
                job=scope.launch(start=kotlinx.coroutines.CoroutineStart.LAZY){
                    try{
                        val selection=com.camarodiag.connectors.AndroidFirmwareUsbSelection(device.device,device.control,device.data)
                        if(release!=null)viewModel.updateConnectorFirmwareFromGitHub(selection,release){accepted,size->done=accepted;total=size}
                        else viewModel.updateConnectorFirmware(selection,requireNotNull(binary),requireNotNull(sha)){
                            accepted,size->done=accepted;total=size
                        }
                        success=true
                    }catch(cancelled:CancellationException){failed=true;throw cancelled}
                    catch(_:Exception){failed=true}
                    finally{job=null;isolated=false}
                }
                job?.start()
            },enabled=available&&!running&&!checking&&target!=null&&granted&&isolated&&(official!=null||(image!=null&&checksum!=null)),
                modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.firmware_update_usb_start))}
            }
            if(ownerTestsAllowed){
                if(selectFirstInstall){

                OutlinedButton(onClick={directoryPicker.launch(null)},enabled=available&&!running&&!checking,modifier=Modifier.fillMaxWidth()){
                    Text((if(directory!=null)"✓ " else "")+stringResource(R.string.firmware_first_install_directory))
                }
                OutlinedButton(onClick={
                    val device=selected?:return@OutlinedButton
                    val folder=directory?:return@OutlinedButton
                    if(!available||checking||!isolated||!manager.hasPermission(device.device)||job!=null||!ownerTestsAllowed)return@OutlinedButton
                    failed=false;success=false;firstInstallSuccess=false;done=0;total=0;firstInstall=true
                    job=scope.launch(start=kotlinx.coroutines.CoroutineStart.LAZY){
                        try{
                            viewModel.firstInstallConnectorFirmware(
                                com.camarodiag.connectors.AndroidFirmwareUsbSelection(device.device,device.control,device.data),
                                folder){accepted,size->done=accepted;total=size}
                            firstInstallSuccess=true;success=true
                        }catch(cancelled:CancellationException){failed=true;throw cancelled}
                        catch(_:Exception){failed=true}
                        finally{job=null;isolated=false;firstInstall=false}
                    }
                    job?.start()
                },enabled=available&&!running&&!checking&&target!=null&&granted&&isolated&&directory!=null,
                    modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.firmware_first_install_start))}
                }
            }
            if(total>0)Text(stringResource(R.string.firmware_update_usb_progress,done,total))
            if(running)OutlinedButton(onClick={job?.cancel()},modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.debug_install_cancel))
            }
            if(success)Text(stringResource(if(firstInstallSuccess)R.string.firmware_first_install_success else R.string.firmware_integrity_success))
            if(failed)Text(stringResource(R.string.firmware_integrity_failed),color=MaterialTheme.colorScheme.error)
            // Keep the expert ROM probe inside the sole Communicator maintenance panel.
            // Neither this control nor the identification probe performs a flash.
            if(ownerTestsAllowed && romInspection != null){
                TextButton(onClick={showRomInspection=!showRomInspection},enabled=!running,
                    modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.firmware_rom_title))
                }
                // Never offer a second USB owner session while update or release lookup is active.
                if(showRomInspection && !running && !checking)romInspection()
            }
        }
    }
}
