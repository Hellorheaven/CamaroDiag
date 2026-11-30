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

/** Real update operation, separate from the read-only ROM/package inspectors.
 * Only an independently provisioned owner can open a physical CDA session. */
@Composable
internal fun FirmwareUsbUpdateCard(available:Boolean,accountUid:String?,viewModel:MainViewModel){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(UsbManager::class.java)}?:return
    val scope=rememberCoroutineScope()
    val owner by rememberUpdatedState(accountUid)
    val auth=remember{com.google.firebase.auth.FirebaseAuth.getInstance()}
    val action=context.packageName+".FIRMWARE_UPDATE_USB_PERMISSION"
    var boards by remember{mutableStateOf<List<String>>(emptyList())}
    var board by remember{mutableStateOf<String?>(null)}
    var devices by remember{mutableStateOf(romUsbDevices(manager))}
    var selected by remember{mutableStateOf<RomUsbSelection?>(null)}
    var isolated by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var challenge by remember{mutableStateOf<com.camarodiag.connectors.ConnectorFirmwareTransaction.Challenge?>(null)}
    var fileWait by remember{mutableStateOf<kotlinx.coroutines.CompletableDeferred<android.net.Uri?>?>(null)}
    var pickerRequest by remember{mutableStateOf<kotlinx.coroutines.CompletableDeferred<android.net.Uri?>?>(null)}
    var approval by remember{mutableStateOf<kotlinx.coroutines.CompletableDeferred<Boolean>?>(null)}
    var activation by remember{mutableStateOf(false)}
    var reconnect by remember{mutableStateOf<kotlinx.coroutines.CompletableDeferred<com.camarodiag.connectors.AndroidFirmwareUsbSelection?>?>(null)}
    var original by remember{mutableStateOf<UsbDevice?>(null)}
    var detached by remember{mutableStateOf(false)}
    var revision by remember{mutableStateOf(0)}
    var done by remember{mutableStateOf(0)}
    var total by remember{mutableStateOf(0)}
    var installed by remember{mutableStateOf<Int?>(null)}
    var failed by remember{mutableStateOf(false)}
    val running=job!=null
    fun refreshDevices(){
        devices=romUsbDevices(manager)
        if(selected !in devices)selected=null
        revision++
    }
    fun cancel(){
        fileWait?.cancel();approval?.cancel();reconnect?.cancel();job?.cancel()
    }
    DisposableEffect(manager,action,auth){
        val listener=com.google.firebase.auth.FirebaseAuth.AuthStateListener{
            if(it.currentUser?.uid!=owner)cancel()
        }
        val receiver=object:BroadcastReceiver(){
            @Suppress("DEPRECATION")
            override fun onReceive(ctx:Context,intent:Intent){
                if(intent.action==UsbManager.ACTION_USB_DEVICE_DETACHED){
                    val device=intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    if(device!=null&&device==original)detached=true
                }
                refreshDevices()
            }
        }
        auth.addAuthStateListener(listener)
        ContextCompat.registerReceiver(context,receiver,IntentFilter().apply{
            addAction(action);addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose{cancel();auth.removeAuthStateListener(listener);context.unregisterReceiver(receiver)}
    }
    LaunchedEffect(accountUid){
        cancel();boards=emptyList();board=null;selected=null;isolated=false;installed=null;failed=false
        val uid=accountUid
        if(uid!=null&&currentDebugOwnerUid()==uid){
            val list=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                AndroidFirmwareTrustStore.forOwner(context,uid).boards()
            }
            if(owner==uid)boards=list
        }
        refreshDevices()
    }
    val picker=rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){uri->
        val request=pickerRequest;pickerRequest=null
        if(request!=null&&request===fileWait)request.complete(uri)
    }
    val target=selected
    val granted=remember(target,revision){target?.device?.let(manager::hasPermission)==true}
    val canSelect=(!running&&available)||reconnect!=null
    Card(modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(stringResource(R.string.firmware_update_usb_title),style=MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.firmware_update_usb_intro))
            if(boards.isEmpty())Text(stringResource(R.string.firmware_update_usb_no_trust),color=MaterialTheme.colorScheme.error)
            if(!running){
                for(id in boards)OutlinedButton(onClick={board=id;installed=null;failed=false},
                    enabled=available,modifier=Modifier.fillMaxWidth()){
                    Text((if(board==id)"✓ " else "")+id)
                }
            }
            if(!running||reconnect!=null){
                OutlinedButton(onClick={refreshDevices()},enabled=canSelect,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.firmware_rom_refresh))
                }
                for(device in devices)OutlinedButton(onClick={selected=device;revision++},
                    enabled=canSelect,modifier=Modifier.fillMaxWidth()){
                    Text((if(selected==device)"✓ " else "")+stringResource(R.string.firmware_rom_device,device.device.deviceId))
                }
                if(target!=null&&!granted)OutlinedButton(onClick={
                    try{
                        val intent=Intent(action).setPackage(context.packageName)
                        val pending=PendingIntent.getBroadcast(context,5049,intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                        manager.requestPermission(target.device,pending)
                    }catch(_:Exception){failed=true}
                },enabled=canSelect,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.firmware_rom_permission))}
            }
            if(!running){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(checked=isolated,onCheckedChange={isolated=it},enabled=available)
                    Text(stringResource(R.string.firmware_rom_isolated))
                }
                OutlinedButton(onClick={
                    val id=board?:return@OutlinedButton
                    val device=selected?:return@OutlinedButton
                    val uid=owner?:return@OutlinedButton
                    if(!available||!isolated||!manager.hasPermission(device.device)||job!=null)return@OutlinedButton
                    failed=false;installed=null;done=0;total=0;original=device.device;detached=false
                    job=scope.launch(start=kotlinx.coroutines.CoroutineStart.LAZY){
                        try{
                            val result=viewModel.updateConnectorFirmware(
                                com.camarodiag.connectors.AndroidFirmwareUsbSelection(device.device,device.control,device.data),id,
                                awaitPackage={value->
                                    challenge=value
                                    val pending=kotlinx.coroutines.CompletableDeferred<android.net.Uri?>()
                                    fileWait=pending
                                    try{pending.await()}finally{fileWait=null;challenge=null}
                                },
                                confirmTransfer={
                                    activation=false
                                    val pending=kotlinx.coroutines.CompletableDeferred<Boolean>()
                                    approval=pending
                                    try{kotlinx.coroutines.withTimeout(120_000L){pending.await()}}finally{approval=null}
                                },
                                confirmActivation={
                                    activation=true
                                    val pending=kotlinx.coroutines.CompletableDeferred<Boolean>()
                                    approval=pending
                                    try{kotlinx.coroutines.withTimeout(120_000L){pending.await()}}finally{approval=null}
                                },
                                awaitReconnected={
                                    val pending=kotlinx.coroutines.CompletableDeferred<com.camarodiag.connectors.AndroidFirmwareUsbSelection?>()
                                    reconnect=pending;selected=null;refreshDevices()
                                    try{pending.await()}finally{reconnect=null}
                                },
                                progress={accepted,size->done=accepted;total=size}
                            )
                            if(owner==uid)installed=result.version
                        }catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){if(owner==uid)failed=true}
                        finally{job=null;original=null;challenge=null;fileWait=null;approval=null;reconnect=null;isolated=false}
                    }
                    job?.start()
                },enabled=available&&owner!=null&&board!=null&&target!=null&&granted&&isolated&&pickerRequest==null,
                    modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.firmware_update_usb_start))}
            }
            challenge?.let{value->
                Text(stringResource(R.string.firmware_update_usb_challenge,value.boardHex,value.installedVersion,value.capacity))
                Text(value.nonceHex,style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={
                    val clipboard=context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("CDA challenge",
                        "board="+value.boardHex+"\nnonce="+value.nonceHex+"\nversion="+value.installedVersion+"\ncapacity="+value.capacity))
                },modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.firmware_update_usb_copy))}
                OutlinedButton(onClick={
                    val request=fileWait?:return@OutlinedButton
                    pickerRequest=request
                    try{picker.launch(arrayOf("application/octet-stream","application/*"))}
                    catch(_:Exception){pickerRequest=null;request.complete(null)}
                },enabled=pickerRequest==null,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.firmware_update_usb_package))
                }
            }
            if(total>0)Text(stringResource(R.string.firmware_update_usb_progress,done,total))
            if(approval!=null){
                Text(stringResource(if(activation)R.string.firmware_update_usb_activate else R.string.firmware_update_usb_transfer))
                OutlinedButton(onClick={approval?.complete(true)},modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(activation)R.string.firmware_update_usb_activate_yes else R.string.firmware_update_usb_transfer_yes))
                }
            }
            if(reconnect!=null){
                Text(stringResource(R.string.firmware_update_usb_reconnect))
                OutlinedButton(onClick={
                    val choice=selected?:return@OutlinedButton
                    if(detached&&manager.hasPermission(choice.device))
                        reconnect?.complete(com.camarodiag.connectors.AndroidFirmwareUsbSelection(choice.device,choice.control,choice.data))
                },enabled=detached&&target!=null&&granted,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.firmware_update_usb_verify))
                }
            }
            if(running)OutlinedButton(onClick={cancel()},modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.debug_install_cancel))
            }
            installed?.let{Text(stringResource(R.string.firmware_update_usb_success,it))}
            if(failed)Text(stringResource(R.string.firmware_update_usb_failed),color=MaterialTheme.colorScheme.error)
        }
    }
}
