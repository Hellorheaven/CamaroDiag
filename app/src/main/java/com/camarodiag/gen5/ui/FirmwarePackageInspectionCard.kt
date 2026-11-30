package com.camarodiag.gen5.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.camarodiag.connectors.ConnectorFirmwarePackage
import com.camarodiag.connectors.Esp32FirstInstallPackage
import com.camarodiag.gen5.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.PushbackInputStream
import java.time.Instant

internal sealed interface FirmwarePackagePreview {
    data class Update(val details:ConnectorFirmwarePackage.Details):FirmwarePackagePreview
    data class First(val details:Esp32FirstInstallPackage.Details):FirmwarePackagePreview
    companion object {
        fun read(input:java.io.InputStream):FirmwarePackagePreview {
            val source=PushbackInputStream(input,8)
            val magic=ByteArray(8)
            var offset=0
            while(offset<8){
                val n=source.read(magic,offset,8-offset)
                if(n<=0)throw java.io.IOException("Truncated firmware package")
                offset+=n
            }
            source.unread(magic)
            return when(magic.toString(Charsets.US_ASCII)){
                "CDFI1MAN"->First(Esp32FirstInstallPackage.read(source).details())
                "CDU1-MAN"->Update(ConnectorFirmwarePackage.read(source).details())
                else->throw java.io.IOException("Unknown firmware package format")
            }
        }
    }
}

/** Owner-only local package inspection. Import never opens USB or authorizes a write. */
@Composable
internal fun FirmwarePackageInspectionCard(accountUid:String?) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var picking by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf<FirmwarePackagePreview?>(null)}
    var error by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<Job?>(null)}
    var pickerOwner by remember{mutableStateOf<String?>(null)}
    var generation by remember{mutableStateOf(0L)}
    val latestOwner by rememberUpdatedState(accountUid)
    val auth=remember{com.google.firebase.auth.FirebaseAuth.getInstance()}
    DisposableEffect(auth){
        val listener=com.google.firebase.auth.FirebaseAuth.AuthStateListener { updated ->
            if(updated.currentUser?.uid!=latestOwner){
                generation++;job?.cancel();pickerOwner=null;preview=null;error=false
            }
        }
        auth.addAuthStateListener(listener)
        onDispose{job?.cancel();auth.removeAuthStateListener(listener)}
    }
    LaunchedEffect(accountUid){generation++;job?.cancel();pickerOwner=null;preview=null;error=false}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        picking=false
        val owner=pickerOwner;pickerOwner=null
        if(uri!=null&&owner!=null&&owner==latestOwner){
            val admittedGeneration=generation
            busy=true;preview=null;error=false
            job=scope.launch{
                try{
                    check(currentDebugOwnerUid()==owner&&latestOwner==owner&&generation==admittedGeneration)
                    val result=withContext(Dispatchers.IO){
                        val operation=currentCoroutineContext()
                        require(uri.scheme=="content")
                        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            FirmwarePackagePreview.read(object:java.io.FilterInputStream(input){
                                override fun read():Int{operation.ensureActive();return super.read()}
                                override fun read(b:ByteArray,off:Int,len:Int):Int{operation.ensureActive();return super.read(b,off,len)}
                            })
                        }
                    }
                    check(currentDebugOwnerUid()==owner&&latestOwner==owner&&generation==admittedGeneration)
                    preview=result
                }catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){if(latestOwner==owner&&generation==admittedGeneration)error=true}
                finally{busy=false;job=null}
            }
        }
    }
    Card(modifier=Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text(stringResource(R.string.firmware_package_title),style=MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.firmware_package_intro))
            OutlinedButton(onClick={
                if(latestOwner==null)return@OutlinedButton
                preview=null;error=false;picking=true;pickerOwner=latestOwner
                try{picker.launch(arrayOf("application/octet-stream","application/*"))}
                catch(_:Exception){picking=false;pickerOwner=null;error=true}
            },enabled=!busy&&!picking,modifier=Modifier.fillMaxWidth()){
                Text(stringResource(if(busy) R.string.firmware_package_reading else R.string.firmware_package_open))
            }
            if(busy)OutlinedButton(onClick={job?.cancel()},modifier=Modifier.fillMaxWidth()){
                Text(stringResource(R.string.debug_install_cancel))
            }
            when(val item=preview){
                is FirmwarePackagePreview.Update->{
                    val d=item.details
                    Text(stringResource(R.string.firmware_package_update))
                    Text(stringResource(R.string.firmware_package_board,d.boardHex))
                    Text(stringResource(R.string.firmware_package_version,d.version))
                    Text(stringResource(R.string.firmware_package_size,d.size))
                    Text("SHA-256: "+d.imageSha256,style=MaterialTheme.typography.bodySmall)
                }
                is FirmwarePackagePreview.First->{
                    val d=item.details
                    Text(stringResource(R.string.firmware_package_first))
                    Text(stringResource(R.string.firmware_package_board,d.boardHex))
                    Text(stringResource(R.string.firmware_package_version,d.version))
                    Text(stringResource(R.string.firmware_package_revision,d.revision))
                    Text(stringResource(R.string.firmware_package_size,d.componentBytes.sum()))
                    Text(stringResource(R.string.firmware_package_capacity,d.flashBytes))
                    val expiry=runCatching{Instant.ofEpochSecond(d.expires).toString()}.getOrElse{d.expires.toString()}
                    Text(stringResource(R.string.firmware_package_expiry,expiry))
                    if(Instant.now().epochSecond !in d.issued until d.expires)
                        Text(stringResource(R.string.firmware_package_expired),color=MaterialTheme.colorScheme.error)
                }
                null->Unit
            }
            if(preview!=null)Text(stringResource(R.string.firmware_package_not_authorized),
                color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
            if(error)Text(stringResource(R.string.firmware_package_invalid),color=MaterialTheme.colorScheme.error)
        }
    }
}
