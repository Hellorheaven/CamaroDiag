package com.camarodiag.gen5.ui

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
