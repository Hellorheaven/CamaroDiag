package com.camarodiag.gen5.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.camarodiag.gen5.R
import kotlinx.coroutines.launch

private fun needsSimulatorNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
        Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

@Composable
internal fun OwnerObdSimulatorScreen(viewModel:MainViewModel){
    val state by viewModel.ownerObdSimulatorState.collectAsState()
    var diesel by remember{mutableStateOf(state.diesel)}
    var mode by remember{mutableStateOf(state.transportMode)}
    var interfaceProfile by remember{mutableStateOf(state.interfaceProfile)}
    var bus by remember{mutableStateOf(state.bus)}
    var interfaceMenu by remember{mutableStateOf(false)}
    var busMenu by remember{mutableStateOf(false)}
    val selectedInterface=if(state.active)state.interfaceProfile else interfaceProfile
    val selectedBus=if(state.active)state.bus else bus
    val context=LocalContext.current
    val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ }
    val bluetoothPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ }
    val scope=rememberCoroutineScope()
    var pending by remember{mutableStateOf<OwnerSimulatorViewModel.OwnerSimulatorExportTicket?>(null)}
    var saving by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf<Int?>(null)}
    val saveDocument=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/tab-separated-values")){uri->
        val ticket=pending;pending=null
        if(uri!=null&&ticket!=null){
            saving=true
            scope.launch{
                try{
                    message=if(viewModel.saveOwnerSimulatorExport(ticket,uri))R.string.owner_simulator_saved
                        else R.string.owner_simulator_save_failed
                }finally{saving=false}
            }
        }
    }
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),modifier=Modifier.fillMaxSize()){
        item{
            Text(stringResource(R.string.tab_obd_simulator),style=MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.owner_simulator_notice))
            val ready=state.status in setOf(OwnerObdSimulator.Status.LISTENING,OwnerObdSimulator.Status.CONNECTED)
            if(ready&&state.transportMode!=OwnerSimTransportMode.BLUETOOTH){
                Text(stringResource(R.string.owner_simulator_network_endpoint,state.address,state.port))
                Text(state.interfaceProfile.label)
            }else if(ready){
                Text(stringResource(R.string.owner_simulator_bluetooth_endpoint))
                Text(state.interfaceProfile.label)
            }
            Text(stringResource(R.string.owner_simulator_background))
        }
        item{
            Card{
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(stringResource(when(state.status){
                        OwnerObdSimulator.Status.STOPPED->R.string.owner_simulator_stopped
                        OwnerObdSimulator.Status.STARTING->R.string.owner_simulator_starting
                        OwnerObdSimulator.Status.LISTENING->R.string.owner_simulator_listening
                        OwnerObdSimulator.Status.CONNECTED->R.string.owner_simulator_connected
                        OwnerObdSimulator.Status.ERROR->R.string.owner_simulator_error
                        OwnerObdSimulator.Status.LIMIT->R.string.owner_simulator_limit
                    }))
                    Row{
                        RadioButton(selected=!diesel,onClick={diesel=false},enabled=!state.active)
                        Text(stringResource(R.string.owner_simulator_gasoline),Modifier.padding(top=12.dp))
                    }
                    Row{
                        RadioButton(selected=diesel,onClick={diesel=true},enabled=!state.active)
                        Text(stringResource(R.string.owner_simulator_diesel),Modifier.padding(top=12.dp))
                    }
                    Text(stringResource(R.string.owner_simulator_interface),style=MaterialTheme.typography.titleMedium)
                    Box{
                        OutlinedButton(onClick={interfaceMenu=true},enabled=!state.active,modifier=Modifier.fillMaxWidth()){
                            Text(selectedInterface.label)
                        }
                        DropdownMenu(expanded=interfaceMenu&&!state.active,onDismissRequest={interfaceMenu=false},
                            modifier=Modifier.heightIn(max=360.dp)){
                            for(choice in OwnerSimInterface.entries){
                                DropdownMenuItem(text={
                                    Text(choice.label+if(choice.implemented)"" else " — "+stringResource(R.string.owner_simulator_planned))
                                },onClick={interfaceProfile=choice;interfaceMenu=false;message=null})
                            }
                        }
                    }
                    if(selectedInterface==OwnerSimInterface.STN)Text(stringResource(R.string.owner_simulator_stn_note))
                    if(selectedInterface==OwnerSimInterface.J2534)Text(stringResource(R.string.owner_simulator_cdpt_note))
                    if(selectedInterface==OwnerSimInterface.SLCAN)Text(stringResource(R.string.owner_simulator_slcan_note))
                    if(selectedInterface==OwnerSimInterface.VCI)Text(stringResource(R.string.owner_simulator_vci_note))
                    if(!selectedInterface.implemented)Text(stringResource(when(selectedInterface){
                        OwnerSimInterface.J2534,OwnerSimInterface.D_PDU,OwnerSimInterface.RP1210->R.string.owner_simulator_api_pending
                        else->R.string.owner_simulator_interface_pending
                    }))
                    Text(stringResource(R.string.owner_simulator_bus),style=MaterialTheme.typography.titleMedium)
                    Box{
                        OutlinedButton(onClick={busMenu=true},enabled=!state.active,modifier=Modifier.fillMaxWidth()){
                            Text(selectedBus.label)
                        }
                        DropdownMenu(expanded=busMenu&&!state.active,onDismissRequest={busMenu=false},
                            modifier=Modifier.heightIn(max=360.dp)){
                            for(choice in OwnerSimBus.entries){
                                DropdownMenuItem(text={
                                    Text(choice.label+if(choice.implemented)"" else " — "+stringResource(R.string.owner_simulator_planned))
                                },onClick={bus=choice;busMenu=false;message=null})
                            }
                        }
                    }
                    if(!selectedBus.implemented)Text(stringResource(R.string.owner_simulator_bus_pending))
                    if(selectedInterface==OwnerSimInterface.J2534){
                        Text(stringResource(R.string.owner_simulator_cdpt_bus))
                    }else if(selectedInterface in setOf(OwnerSimInterface.SLCAN,OwnerSimInterface.VCI)){
                        Text(stringResource(R.string.owner_simulator_slcan_bus))
                    }else Text(stringResource(R.string.owner_simulator_bus_note))
                    Text(stringResource(R.string.owner_simulator_transport),style=MaterialTheme.typography.titleMedium)
                    for(choice in OwnerSimTransportMode.entries){
                        Row{
                            RadioButton(selected=(if(state.active)state.transportMode else mode)==choice,
                                onClick={mode=choice},enabled=!state.active)
                            Text(stringResource(when(choice){
                                OwnerSimTransportMode.LOOPBACK->R.string.owner_simulator_local_mode
                                OwnerSimTransportMode.WIFI->R.string.owner_simulator_wifi_mode
                                OwnerSimTransportMode.BLUETOOTH->R.string.owner_simulator_bluetooth_mode
                            }),Modifier.padding(top=12.dp))
                        }
                    }
                    if((if(state.active)state.transportMode else mode)==OwnerSimTransportMode.WIFI){
                        Text(stringResource(R.string.owner_simulator_wifi_note))
                    }
                    if((if(state.active)state.transportMode else mode)==OwnerSimTransportMode.BLUETOOTH){
                        Text(stringResource(R.string.owner_simulator_bluetooth_note))
                        OutlinedButton(onClick={runCatching{context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))}},
                            enabled=!state.active){Text(stringResource(R.string.owner_simulator_pair))}
                    }
                    Button(onClick={
                        message=null
                        if(mode==OwnerSimTransportMode.BLUETOOTH&&Build.VERSION.SDK_INT>=31&&
                            !OwnerObdAndroidTransport.bluetoothPermission(context)){
                            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            message=R.string.owner_simulator_bluetooth_permission
                        }else if(!viewModel.startOwnerObdSimulator(diesel,mode,interfaceProfile,bus))message=when(mode){
                            OwnerSimTransportMode.LOOPBACK->R.string.owner_simulator_start_unavailable
                            OwnerSimTransportMode.WIFI->R.string.owner_simulator_wifi_unavailable
                            OwnerSimTransportMode.BLUETOOTH->R.string.owner_simulator_bluetooth_unavailable
                        }
                        else if(needsSimulatorNotificationPermission(context)){
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },enabled=!state.active&&!saving&&pending==null&&selectedInterface.permits(mode,selectedBus),
                        modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.owner_simulator_start))}
                    OutlinedButton(onClick=viewModel::stopOwnerObdSimulator,enabled=state.active,
                        modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.owner_simulator_stop))}
                    OutlinedButton(onClick={
                        viewModel.ownerObdSimulatorCapture()?.let { capture->
                            val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.tab_obd_simulator),capture))
                        }
                    },enabled=state.recordCount>0&&state.captureChars<=64*1024,modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.owner_simulator_copy))
                    }
                    OutlinedButton(onClick={
                        message=null
                        val ticket=viewModel.prepareOwnerSimulatorExport()
                        if(ticket==null)message=R.string.owner_simulator_save_failed
                        else{
                            pending=ticket
                            saveDocument.launch("CamaroDiag_OBD_"+ticket.captureId+".tsv")
                        }
                    },enabled=!state.active&&state.recordCount>0&&!saving&&pending==null,
                        modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.owner_simulator_save_file))
                    }
                    if(saving)Text(stringResource(R.string.owner_simulator_saving))
                    message?.let{Text(stringResource(it))}
                    Text(stringResource(R.string.owner_simulator_records,state.recordCount))
                    Text(stringResource(R.string.owner_simulator_export_note))
                }
            }
        }
        item{
            val p=state.parameters
            val editable=state.status in setOf(OwnerObdSimulator.Status.LISTENING,OwnerObdSimulator.Status.CONNECTED)
            Card{
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(stringResource(R.string.owner_simulator_parameters),style=MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.owner_simulator_parameters_note))
                    var faultMenu by remember{mutableStateOf(false)}
                    fun faultLabel(fault:OwnerSimFault):Int=when(fault){
                        OwnerSimFault.NONE->R.string.owner_simulator_fault_none
                        OwnerSimFault.NO_DATA->R.string.owner_simulator_fault_no_data
                        OwnerSimFault.BUS_ERROR->R.string.owner_simulator_fault_bus_error
                        OwnerSimFault.UNABLE_TO_CONNECT->R.string.owner_simulator_fault_unable
                        OwnerSimFault.STOPPED->R.string.owner_simulator_fault_stopped
                    }
                    Text(stringResource(R.string.owner_simulator_fault_title))
                    Box{
                        OutlinedButton(onClick={faultMenu=true},enabled=editable,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(faultLabel(p.fault)))
                        }
                        DropdownMenu(expanded=faultMenu&&editable,onDismissRequest={faultMenu=false}){
                            for(fault in OwnerSimFault.entries){
                                DropdownMenuItem(text={Text(stringResource(faultLabel(fault)))},onClick={
                                    viewModel.updateOwnerSimulatorParameters(p.copy(fault=fault))
                                    faultMenu=false
                                })
                            }
                        }
                    }
                    Text(stringResource(R.string.owner_simulator_fault_note))
                    Text(stringResource(R.string.owner_simulator_delay,p.delayMs))
                    Slider(value=p.delayMs.toFloat(),onValueChange={
                        viewModel.updateOwnerSimulatorParameters(p.copy(delayMs=(it.toInt()/100)*100))
                    },valueRange=0f..10000f,enabled=editable)
                    var linkMenu by remember{mutableStateOf(false)}
                    fun linkLabel(fault:OwnerSimLinkFault):Int=when(fault){
                        OwnerSimLinkFault.NONE->R.string.owner_simulator_link_none
                        OwnerSimLinkFault.SILENT->R.string.owner_simulator_link_silent
                        OwnerSimLinkFault.DISCONNECT->R.string.owner_simulator_link_disconnect
                    }
                    Text(stringResource(R.string.owner_simulator_link_title))
                    Box{
                        OutlinedButton(onClick={linkMenu=true},enabled=editable,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(linkLabel(p.linkFault)))
                        }
                        DropdownMenu(expanded=linkMenu&&editable,onDismissRequest={linkMenu=false}){
                            for(fault in OwnerSimLinkFault.entries){
                                DropdownMenuItem(text={Text(stringResource(linkLabel(fault)))},onClick={
                                    viewModel.updateOwnerSimulatorParameters(p.copy(linkFault=fault))
                                    linkMenu=false
                                })
                            }
                        }
                    }
                    Text(stringResource(R.string.owner_simulator_link_note))
                    Text(stringResource(R.string.owner_simulator_lab_admission_note))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Text(stringResource(R.string.owner_simulator_lab_admission),Modifier.weight(1f).padding(top=12.dp))
                        Switch(checked=p.labAdmission,onCheckedChange={
                            if(!viewModel.updateOwnerSimulatorParameters(p.copy(labAdmission=it)))
                                message=R.string.owner_simulator_lab_admission_failed
                        },enabled=editable)
                    }
                    Text(stringResource(R.string.owner_simulator_rpm,p.rpm))
                    Slider(value=p.rpm.toFloat(),onValueChange={
                        viewModel.updateOwnerSimulatorParameters(p.copy(rpm=(it.toInt()/50)*50))
                    },valueRange=0f..8000f,enabled=editable)
                    Text(stringResource(R.string.owner_simulator_coolant,p.coolant))
                    Slider(value=p.coolant.toFloat(),onValueChange={
                        viewModel.updateOwnerSimulatorParameters(p.copy(coolant=it.toInt()))
                    },valueRange=-40f..215f,enabled=editable)
                    Text(stringResource(R.string.owner_simulator_speed,p.speed))
                    Slider(value=p.speed.toFloat(),onValueChange={
                        viewModel.updateOwnerSimulatorParameters(p.copy(speed=it.toInt()))
                    },valueRange=0f..255f,enabled=editable)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Text(stringResource(R.string.owner_simulator_dtc),Modifier.weight(1f).padding(top=12.dp))
                        Switch(checked=p.engineDtc,onCheckedChange={
                            viewModel.updateOwnerSimulatorParameters(p.copy(engineDtc=it))
                        },enabled=editable)
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Text(stringResource(R.string.owner_simulator_tcm),Modifier.weight(1f).padding(top=12.dp))
                        Switch(checked=p.transmission,onCheckedChange={
                            viewModel.updateOwnerSimulatorParameters(p.copy(transmission=it))
                        },enabled=editable)
                    }
                }
            }
        }
        item{
            val summary=state.commandSummary
            Card{
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(stringResource(R.string.owner_simulator_observed_title),style=MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.owner_simulator_observed_note))
                    Text(stringResource(R.string.owner_simulator_commands,summary.commands,summary.repeats))
                    Text(stringResource(R.string.owner_simulator_tid_count,"00",summary.inventory))
                    Text(stringResource(R.string.owner_simulator_tid_count,"01",summary.tid01))
                    Text(stringResource(R.string.owner_simulator_tid_count,"02",summary.tid02))
                    Text(stringResource(R.string.owner_simulator_tid_count,"03",summary.tid03))
                    Text(stringResource(R.string.owner_simulator_other08,summary.other08))
                    Text(stringResource(R.string.owner_simulator_unhandled,summary.unhandledResponses))
                    Text(stringResource(R.string.owner_simulator_dropped,summary.droppedRequests))
                    Text(stringResource(R.string.owner_simulator_injected_disconnects,summary.injectedDisconnects))
                }
            }
        }
        items(state.rows.takeLast(40).asReversed()){row->
            Text(row,fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall)
        }
    }
}
