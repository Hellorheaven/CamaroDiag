package com.camarodiag.gen5.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.camarodiag.gen5.auth.LicenseLevel
import com.camarodiag.gen5.domain.model.AdapterTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

internal class FirmwareUpdatesViewModel(private val host: MainViewModel) : ViewModel() {
    /** Read-only ROM inspection of a native ESP32-S3, including a blank board
     * which has no CamaroDiag product name. No vehicle adapter or flash command. */
    suspend fun inspectConnectorRom(
        device: android.hardware.usb.UsbDevice, controlId: Int, dataId: Int
    ): com.camarodiag.connectors.Esp32S3RomProbe.SecurityInfo {
        return with(this@FirmwareUpdatesViewModel.host) {
        check(_adapter.value.tier == AdapterTier.DISCONNECTED && !_isBusy.value && !_isObdScanning.value &&
            !_calibrationWorkspace.value.isJ2534BridgeConnected &&
            functionalTestJob?.isCompleted != false && nativeFunctionalCleanup?.isCompleted != false &&
            connectionAttemptJob?.isCompleted != false && enhancedUdsJob?.isCompleted != false &&
            canMonitorJob?.isCompleted != false && canRequestJob?.isCompleted != false &&
            detachedCanMonitorJob?.isCompleted != false && detachedCanRequestJob?.isCompleted != false)
        val owner = authenticatedAccountUid ?: error("Owner account required")
        val account = accountSessionGeneration
        val connection = nextConnectionGeneration()
        val usb = getApplication<Application>().getSystemService(android.hardware.usb.UsbManager::class.java)
            ?: error("USB unavailable")
        fun current(): Boolean = isCurrentAccountGeneration(account) &&
            connection == connectionAttemptGeneration && currentLicenseLevel == LicenseLevel.OWNER &&
            FirebaseAuth.getInstance().currentUser?.let { it.uid == owner && it.isEmailVerified } == true &&
            _adapter.value.tier == AdapterTier.DISCONNECTED &&
            !_calibrationWorkspace.value.isJ2534BridgeConnected && usb.hasPermission(device) &&
            usb.deviceList[device.deviceName] == device
        beginBusyOperation()
        try {
            check(confirmFunctionalTestOwner(owner) && current())
            val info = withContext(Dispatchers.IO) {
                val context = kotlinx.coroutines.currentCoroutineContext()
                com.camarodiag.connectors.AndroidFirmwareRomProbe.probe(usb, device, controlId, dataId) {
                    context.isActive && current()
                }
            }
            check(confirmFunctionalTestOwner(owner) && current())
            return info
        } finally {
            endBusyOperation()
        }
        }
    }


    /** Server reads the existing owner claim and revocation status live.
     * This is eligibility only; the USB installer checks the board and image locally. */
    private suspend fun checkFirmwareOwnerEligibility(expectedUid:String):Boolean {
        return with(this@FirmwareUpdatesViewModel.host) {
        if(currentDebugOwnerUid()!=expectedUid)return false
        return kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            com.google.firebase.functions.FirebaseFunctions.getInstance("europe-west1")
                .getHttpsCallable("checkConnectorFirstInstallOwner").call(emptyMap<String,Any>())
                .addOnCompleteListener { task ->
                    if(continuation.isActive){
                        val response=if(task.isSuccessful)task.result?.data as? Map<*,*> else null
                        continuation.resume(response?.get("ownerEligibilityVerified")==true&&
                            FirebaseAuth.getInstance().currentUser?.uid==expectedUid)
                    }
                }
        }
        }
    }

    /** First flash on a blank ESP32-S3, with the existing live Firebase owner check.
     * Only standard component checksums are used; no key or signed permit. */
    internal suspend fun firstInstallConnectorFirmware(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        directory:Uri,progress:(Int,Int)->Unit
    ){
        return with(this@FirmwareUpdatesViewModel.host) {
        check(_adapter.value.tier==AdapterTier.DISCONNECTED&&!_isBusy.value&&!_isObdScanning.value&&
            !_calibrationWorkspace.value.isJ2534BridgeConnected&&
            functionalTestJob?.isCompleted!=false&&nativeFunctionalCleanup?.isCompleted!=false&&
            connectionAttemptJob?.isCompleted!=false&&enhancedUdsJob?.isCompleted!=false&&
            canMonitorJob?.isCompleted!=false&&canRequestJob?.isCompleted!=false&&
            detachedCanMonitorJob?.isCompleted!=false&&detachedCanRequestJob?.isCompleted!=false)
        val uid=authenticatedAccountUid?:error("Owner account required")
        val account=accountSessionGeneration
        val connection=nextConnectionGeneration()
        val app=getApplication<Application>()
        val manager=app.getSystemService(android.hardware.usb.UsbManager::class.java)?:error("USB unavailable")
        fun current()=isCurrentAccountGeneration(account)&&connection==connectionAttemptGeneration&&
            FirebaseAuth.getInstance().currentUser?.let{it.uid==uid&&it.isEmailVerified}==true&&
            _adapter.value.tier==AdapterTier.DISCONNECTED&&!_calibrationWorkspace.value.isJ2534BridgeConnected
        beginBusyOperation()
        try{
            check(current()&&checkFirmwareOwnerEligibility(uid))
            withContext(Dispatchers.IO){
                val operation=currentCoroutineContext()
                fun admitted()=operation.isActive&&current()
                check(directory.scheme=="content"&&android.provider.DocumentsContract.isTreeUri(directory))
                val parent=android.provider.DocumentsContract.getTreeDocumentId(directory)
                val children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(directory,parent)
                val required=setOf("bootloader.bin","partitions.bin","boot_app0.bin","firmware.bin")
                    .flatMap{listOf(it,"$it.sha256")}.toSet()
                val files=mutableMapOf<String,Uri>()
                app.contentResolver.query(children,arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE),null,null,null)?.use{cursor->
                    while(cursor.moveToNext()){
                        operation.ensureActive();check(admitted())
                        val name=cursor.getString(1)
                        if(name in required){
                            check(cursor.getString(2)!=android.provider.DocumentsContract.Document.MIME_TYPE_DIR)
                            val file=android.provider.DocumentsContract.buildDocumentUriUsingTree(directory,cursor.getString(0))
                            check(files.put(name,file)==null){"Duplicate firmware file"}
                        }
                    }
                }?:throw java.io.IOException("Firmware directory unavailable")
                check(files.keys==required){"Firmware component or checksum missing"}
                val bundle=com.camarodiag.connectors.Esp32FirstInstallFiles.load{name->
                    operation.ensureActive();check(admitted())
                    app.contentResolver.openInputStream(files.getValue(name))?:throw java.io.IOException("Firmware component unavailable")
                }
                com.camarodiag.connectors.AndroidFirmwareIntegrityUsb.firstInstall(manager,selection,bundle,
                    ::admitted,confirm={
                        kotlinx.coroutines.runBlocking(operation+Dispatchers.Main.immediate){
                            admitted()&&checkFirmwareOwnerEligibility(uid)&&admitted()
                        }
                    },progress={done,total->
                        kotlinx.coroutines.runBlocking(operation+Dispatchers.Main.immediate){
                            check(admitted());progress(done,total)
                        }
                    })
            }
        }finally{endBusyOperation()}
        }
    }

    /** USB-only maintenance: no firmware key, account or publisher challenge. */
    internal suspend fun updateConnectorFirmware(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        imageUri:Uri,checksumUri:Uri,progress:(Int,Int)->Unit
    )=with(this@FirmwareUpdatesViewModel.host) { updateConnectorFirmwarePayload(selection,progress){app,admitted->
        fun read(uri:Uri,maximum:Int):ByteArray{
            check(uri.scheme=="content"&&admitted())
            val stream=app.contentResolver.openInputStream(uri)?:throw java.io.IOException("File unavailable")
            return com.camarodiag.connectors.Esp32FirmwareIntegrity.readBounded(stream,maximum)
        }
        val filename=app.contentResolver.query(imageUri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,null,null)?.use{cursor->if(cursor.moveToFirst())cursor.getString(0)else null}
            ?:throw java.io.IOException("Firmware filename unavailable")
        check(filename.endsWith(".bin",ignoreCase=true))
        val image=read(imageUri,com.camarodiag.connectors.Esp32FirmwareIntegrity.MAX_IMAGE_BYTES)
        val expected=com.camarodiag.connectors.Esp32FirmwareIntegrity.checksum(
            read(checksumUri,4096).toString(Charsets.US_ASCII),filename)
        image to expected
    } }

    /** The same USB path for the exact GitHub release chosen by the operator.
     * The GitHub asset digest replaces a manually selected sidecar file. */
    internal suspend fun updateConnectorFirmwareFromGitHub(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        release:CamaroDiagBenchFirmwareImage,progress:(Int,Int)->Unit
    )=with(this@FirmwareUpdatesViewModel.host) { updateConnectorFirmwarePayload(selection,progress){app,admitted->
        check(admitted())
        val cached=CamaroDiagFirmwareBenchDownloads.stageBenchImage(app,release)
        check(admitted())
        val image=com.camarodiag.connectors.Esp32FirmwareIntegrity.readBounded(cached.inputStream(),
            com.camarodiag.connectors.Esp32FirmwareIntegrity.MAX_IMAGE_BYTES)
        check(image.size.toLong()==release.expectedSize)
        image to com.camarodiag.connectors.Esp32FirmwareIntegrity.parseSha256(release.sha256)
    } }

    private suspend fun updateConnectorFirmwarePayload(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        progress:(Int,Int)->Unit,
        payload:suspend (Application,()->Boolean)->Pair<ByteArray,ByteArray>
    ){
        return with(this@FirmwareUpdatesViewModel.host) {
        check(_adapter.value.tier==AdapterTier.DISCONNECTED&&!_isBusy.value&&!_isObdScanning.value&&
            !_calibrationWorkspace.value.isJ2534BridgeConnected&&
            functionalTestJob?.isCompleted!=false&&nativeFunctionalCleanup?.isCompleted!=false&&
            connectionAttemptJob?.isCompleted!=false&&enhancedUdsJob?.isCompleted!=false&&
            canMonitorJob?.isCompleted!=false&&canRequestJob?.isCompleted!=false&&
            detachedCanMonitorJob?.isCompleted!=false&&detachedCanRequestJob?.isCompleted!=false)
        val connection=nextConnectionGeneration()
        val app=getApplication<Application>()
        val manager=app.getSystemService(android.hardware.usb.UsbManager::class.java)?:error("USB unavailable")
        fun current()=connection==connectionAttemptGeneration&&
            _adapter.value.tier==AdapterTier.DISCONNECTED&&!_calibrationWorkspace.value.isJ2534BridgeConnected
        beginBusyOperation()
        try{
            withContext(Dispatchers.IO){
                val operation=currentCoroutineContext()
                fun admitted()=operation.isActive&&current()
                val (image,expected)=payload(app,::admitted)
                check(admitted())
                com.camarodiag.connectors.AndroidFirmwareIntegrityUsb.update(manager,selection,image,expected,
                    ::admitted,{admitted()},progress={done,total->
                        kotlinx.coroutines.runBlocking(operation+Dispatchers.Main.immediate){
                            check(admitted());progress(done,total)
                        }
                    })
            }
        }finally{endBusyOperation()}
        }
    }

}
