package com.camarodiag.gen5.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.camarodiag.gen5.R
import com.camarodiag.gen5.domain.model.VehicleProfile
import java.util.Locale

@Composable
internal fun J1979ScalarComparisonPanel(enabled:Boolean,vehicle:VehicleProfile,generation:Long,
    compare:(List<Uri>,Int,Int,Boolean,Long,VehicleProfile,Uri?)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    var sources by remember(vehicle,generation) { mutableStateOf<List<Uri>>(emptyList()) }
    var pending by remember { mutableStateOf<Pair<VehicleProfile,Long>?>(null) }
    var verify by remember(vehicle,generation) { mutableStateOf(false) }
    var candidate by remember(vehicle,generation) { mutableStateOf<Uri?>(null) }
    var candidatePending by remember { mutableStateOf<Pair<VehicleProfile,Long>?>(null) }
    var tx by remember(vehicle,generation) { mutableStateOf("7E0") }
    var rx by remember(vehicle,generation) { mutableStateOf("7E8") }
    var extended by remember(vehicle,generation) { mutableStateOf(false) }
    var confirmed by remember(vehicle,generation) { mutableStateOf(false) }
    val current by rememberUpdatedState(vehicle to generation)
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if(pending==current) {
            sources=uris.takeIf { J1979ScalarComparisonFiles.validCount(it.size)&&it.distinct().size==it.size&&it.all { u->u.scheme=="content" } }.orEmpty()
            confirmed=false
        }
        pending=null
    }
    val reportPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(candidatePending==current) {
            candidate=uri?.takeIf { it.scheme=="content" }
            confirmed=false
        }
        candidatePending=null
    }
    val picking=pending!=null||candidatePending!=null
    fun id(s:String)=s.takeIf { it.matches(Regex("[0-9A-Fa-f]{1,8}")) }?.toIntOrNull(16)
    val t=id(tx);val r=id(rx)
    val valid=t!=null&&r!=null&&com.camarodiag.connectors.J1979ScalarComparison.validPair(t,r,extended)&&
        J1979CatalogueProjection.validVin(vehicle.vin)&&J1979ScalarComparisonFiles.validCount(sources.size)&&(!verify||(candidate!=null&&candidate !in sources))
    OutlinedButton(onClick={expanded=!expanded},modifier=Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.j1979_compare_cl1_title))
    }
    if(!expanded)return
    Column {
        OutlinedButton(onClick={pending=current;picker.launch(arrayOf("*/*"))},enabled=enabled&&!picking,
            modifier=Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.j1979_compare_cl1_select,sources.size))
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(verify,{verify=it;candidate=null;confirmed=false},enabled=enabled&&!picking)
            Text(stringResource(R.string.j1979_compare_cl1_verify_mode))
        }
        if(verify)OutlinedButton(onClick={candidatePending=current;reportPicker.launch(arrayOf("application/json","*/*"))},
            enabled=enabled&&!picking,modifier=Modifier.fillMaxWidth()) {
            Text(stringResource(if(candidate==null)R.string.j1979_compare_cl1_select_report else R.string.j1979_compare_cl1_report_selected))
        }
        OutlinedTextField(tx,{tx=it.take(8).uppercase(Locale.ROOT);confirmed=false},singleLine=true,
            label={Text(stringResource(R.string.j1979_compare_cl1_tx))},enabled=enabled,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(rx,{rx=it.take(8).uppercase(Locale.ROOT);confirmed=false},singleLine=true,
            label={Text(stringResource(R.string.j1979_compare_cl1_rx))},enabled=enabled,modifier=Modifier.fillMaxWidth())
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(extended,{extended=it;confirmed=false},enabled=enabled)
            Text(stringResource(R.string.j1979_compare_cl1_extended))
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(confirmed,{confirmed=it},enabled=enabled&&!picking)
            Text(stringResource(R.string.j1979_compare_cl1_confirm,vehicle.vin))
        }
        OutlinedButton(onClick={
            if(t!=null&&r!=null&&confirmed&&valid) {
                confirmed=false
                compare(sources.toList(),t,r,extended,generation,vehicle,if(verify)candidate else null)
            }
        },enabled=enabled&&!picking&&confirmed&&valid,modifier=Modifier.fillMaxWidth()) {
            Text(stringResource(if(verify)R.string.j1979_compare_cl1_verify_run else R.string.j1979_compare_cl1_run))
        }
        Text(stringResource(R.string.j1979_compare_cl1_scope))
    }
}
