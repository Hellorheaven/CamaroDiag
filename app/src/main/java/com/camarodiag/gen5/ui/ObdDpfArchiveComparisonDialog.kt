package com.camarodiag.gen5.ui

import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.StringReader
import java.util.Locale

/** Android's JSONObject accepts repeated keys on some versions. Check the
 * document with the strict streaming parser before projecting the archive. */
private fun validateArchiveJson(bytes:ByteArray) {
    val text=Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    JsonReader(StringReader(text)).use { reader ->
        reader.isLenient=false
        fun value(depth:Int) {
            require(depth<=48)
            when(reader.peek()){
                JsonToken.BEGIN_OBJECT -> {
                    reader.beginObject()
                    val keys=HashSet<String>()
                    while(reader.hasNext()){
                        require(keys.add(reader.nextName()))
                        value(depth+1)
                    }
                    reader.endObject()
                }
                JsonToken.BEGIN_ARRAY -> {
                    reader.beginArray()
                    while(reader.hasNext())value(depth+1)
                    reader.endArray()
                }
                JsonToken.STRING,JsonToken.NUMBER -> reader.nextString()
                JsonToken.BOOLEAN -> reader.nextBoolean()
                JsonToken.NULL -> reader.nextNull()
                else -> error("Invalid JSON")
            }
        }
        require(reader.peek()==JsonToken.BEGIN_OBJECT)
        value(0)
        require(reader.peek()==JsonToken.END_DOCUMENT)
    }
}

@Composable
internal fun ObdDpfArchiveComparisonDialog(onClose:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var vin by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<Uri?>(null) }
    var second by remember { mutableStateOf<Uri?>(null) }
    var comparison by remember { mutableStateOf<ObdDpfArchiveJson.Comparison?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf(false) }
    fun reset(){comparison=null;failed=false;exported=false}
    fun read(uri:Uri,reference:String):ObdDpfArchiveJson.Source {
        val bytes=requireNotNull(context.contentResolver.openInputStream(uri)).use(ObdDpfArchiveJson::readBounded)
        validateArchiveJson(bytes)
        return ObdDpfArchiveJson.replay(bytes,reference)
    }
    val chooseFirst=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){
        if(it!=null){first=it;reset()}
    }
    val chooseSecond=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){
        if(it!=null){second=it;reset()}
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){ uri ->
        val result=comparison
        val a=first;val b=second
        if(uri!=null&&result!=null&&a!=null&&b!=null){
            busy=true;failed=false;exported=false
            scope.launch {
                try{
                    withContext(Dispatchers.IO){
                        require(uri!=a&&uri!=b)
                        require(read(a,result.first.snapshot.vin).sha256==result.first.sha256&&
                            read(b,result.second.snapshot.vin).sha256==result.second.sha256)
                        requireNotNull(context.contentResolver.openOutputStream(uri,"w")).use {
                            it.write(ObdDpfArchiveJson.encode(result).toByteArray(Charsets.UTF_8))
                        }
                    }
                    exported=true
                }catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){failed=true}
                finally{busy=false}
            }
        }
    }
    AlertDialog(
        onDismissRequest={if(!busy)onClose()},
        title={Text(stringResource(R.string.obd_dpf_archive_title))},
        text={
            Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(stringResource(R.string.obd_dpf_archive_scope),color=TextMuted)
                OutlinedTextField(vin,{vin=it.uppercase(Locale.ROOT).take(17);reset()},
                    enabled=!busy,singleLine=true,label={Text(stringResource(R.string.obd_dpf_archive_vin))},
                    modifier=Modifier.fillMaxWidth())
                Button(onClick={chooseFirst.launch(arrayOf("application/json","text/plain","application/octet-stream"))},
                    enabled=!busy,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(first==null)R.string.obd_dpf_archive_first else R.string.obd_dpf_archive_first_selected))
                }
                Button(onClick={chooseSecond.launch(arrayOf("application/json","text/plain","application/octet-stream"))},
                    enabled=!busy,modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(if(second==null)R.string.obd_dpf_archive_second else R.string.obd_dpf_archive_second_selected))
                }
                Button(onClick={
                    val a=requireNotNull(first);val b=requireNotNull(second);val reference=vin
                    reset();busy=true
                    scope.launch {
                        try{
                            comparison=withContext(Dispatchers.IO){
                                require(a!=b)
                                ObdDpfArchiveJson.compare(read(a,reference),read(b,reference))
                            }
                        }catch(cancelled:CancellationException){throw cancelled}
                        catch(_:Exception){failed=true}
                        finally{busy=false}
                    }
                },enabled=!busy&&first!=null&&second!=null&&first!=second&&
                    vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")),modifier=Modifier.fillMaxWidth()){
                    Text(stringResource(R.string.obd_dpf_archive_compare))
                }
                if(busy)Text(stringResource(R.string.obd_dpf_archive_busy))
                if(failed)Text(stringResource(R.string.obd_dpf_archive_failed),color=CamaroAmber)
                comparison?.let { result ->
                    result.changes.forEach { (source,change) ->
                        Text("$source — "+stringResource(when(change){
                            "OBSERVED_INACTIVE_TO_ACTIVE"->R.string.obd_dpf_compare_started
                            "OBSERVED_ACTIVE_TO_INACTIVE"->R.string.obd_dpf_compare_stopped
                            "NO_OBSERVED_STATE_CHANGE"->R.string.obd_dpf_compare_same
                            "FUEL_TYPE_CHANGED"->R.string.obd_dpf_compare_fuel_changed
                            else->R.string.obd_dpf_compare_insufficient
                        }))
                    }
                    Text(stringResource(R.string.obd_dpf_compare_scope),color=TextMuted)
                    Button(onClick={save.launch("CamaroDiag_DPF_comparison.json")},
                        enabled=!busy,modifier=Modifier.fillMaxWidth()){
                        Text(stringResource(R.string.obd_dpf_archive_export))
                    }
                }
                if(exported)Text(stringResource(R.string.obd_dpf_archive_saved))
            }
        },
        confirmButton={TextButton(onClick=onClose,enabled=!busy){Text(stringResource(R.string.obd_dtc_help_close))}}
    )
}
