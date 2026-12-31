package com.camarodiag.gen5.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.core.content.edit
import com.camarodiag.gen5.R
import androidx.lifecycle.viewModelScope
import com.camarodiag.gen5.data.db.DiagnosticDatabase
import com.camarodiag.gen5.data.db.SavedSessionEntity
import com.camarodiag.gen5.data.obd.BluetoothObdManager
import com.camarodiag.gen5.data.obd.DoIpDirectRead
import com.camarodiag.gen5.data.obd.DoIpMemoryBackup
import com.google.firebase.auth.FirebaseAuth
import com.camarodiag.gen5.auth.AccountAccessSnapshot
import com.camarodiag.gen5.auth.LicenseLevel
import com.camarodiag.gen5.auth.LicenseRolloutConfig
import com.camarodiag.gen5.auth.AccountStorageKeys
import com.camarodiag.gen5.data.obd.CamaroUdsProtocol
import com.camarodiag.gen5.data.obd.Obd2FeatureEngine
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory
import com.camarodiag.gen5.data.obd.EcuBenchExpertPlan
import com.camarodiag.gen5.data.obd.J2534LiveMemoryBackup
import com.camarodiag.gen5.data.obd.ObdbCamaroSignalSet
import com.camarodiag.gen5.data.obd.CamaroSignalCatalog
import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdTransportFailurePolicy
import com.camarodiag.gen5.data.obd.ObdSupersededSessionException
import com.camarodiag.gen5.data.obd.EcuWriteConsentFlow
import com.camarodiag.gen5.data.obd.DoIpClientCertificateSelection
import com.camarodiag.gen5.data.obd.CanAdapterRestorationException
import com.camarodiag.gen5.data.obd.J2534BridgeConnectionForm
import com.camarodiag.gen5.data.obd.AdapterEndpointPreflight
import com.camarodiag.gen5.data.obd.AdapterConnectionFailurePolicy
import com.camarodiag.gen5.data.obd.UsbPermissionResultBus
import com.camarodiag.gen5.data.obd.UsbPermissionReconnectPolicy
import com.camarodiag.gen5.data.obd.CanConsolePhysicalExchangeException
import com.camarodiag.gen5.data.obd.CanConsoleExportPolicy
import com.camarodiag.gen5.mileageaudit.MileageAuditEngine
import com.camarodiag.gen5.mileageaudit.MileageHistoryCodec
import com.camarodiag.gen5.domain.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random
import java.security.MessageDigest
import kotlin.coroutines.resume
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import androidx.lifecycle.ViewModel

/** Functional test campaigns and their results, shared with Pilotage and OBD scan through the façade. */
internal class FunctionalTestsViewModel(private val host: MainViewModel) : ViewModel() {
    internal val _functionalTestState = MutableStateFlow(FunctionalTestState())
    val functionalTestState: StateFlow<FunctionalTestState> = _functionalTestState.asStateFlow()
    internal var functionalCatalogueJob: Job? = null

    fun runNativeFreezeFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorFreezeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
        return with(this@FunctionalTestsViewModel.host) {
        if (!requested.valid) return
        val target = requested.pinned()
        val channel = target.channel
        if (channel.connectionGeneration != maxOf(1L,confirmedConnection) ||
            confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            channel.vehicle != confirmedVehicle.vin || channel.connector != device.deviceName) return
        if (_adapter.value.tier != AdapterTier.DISCONNECTED || _isBusy.value || _isObdScanning.value ||
            _calibrationWorkspace.value.isJ2534BridgeConnected ||
            functionalTestJob?.isCompleted == false || nativeFunctionalCleanup?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false || enhancedUdsJob?.isCompleted == false ||
            canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
            detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false) {
            _connectionMessage.value = localizedContext.getString(R.string.functional_native_usb_disconnected)
            return
        }
        val owner = authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(owner)) return
        val account = accountSessionGeneration
        val connection = nextConnectionGeneration()
        val approved = target.copy(channel=channel.copy(connectionGeneration=connection))
        val execution = ++functionalTestGeneration
        fun current() = isCurrentAccountGeneration(account) && execution == functionalTestGeneration &&
            connection == connectionAttemptGeneration && confirmedVehicle == _vehicle.value &&
            FirebaseAuth.getInstance().currentUser?.uid == owner && currentLicenseLevel == LicenseLevel.OWNER
        val job = viewModelScope.launch(start=CoroutineStart.LAZY) {
            if (!confirmFunctionalTestOwner(owner) || !current()) return@launch
            val context=getApplication<Application>()
            val usb=context.getSystemService(android.hardware.usb.UsbManager::class.java) ?: return@launch
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=FunctionalProtocol.J1979,checks=FunctionalTestPlanner.j1979Checks(),
                context=FunctionalTestContext(confirmedVehicle.vin,device.deviceName,"NATIVE_USB_CU2",connection),
                nativeFreezeTarget=approved)
            beginBusyOperation()
            try {
                val evidence=withContext(Dispatchers.IO) {
                    check(current() && usb.hasPermission(device))
                    val key=ByteArray(32)
                    try {
                        val input=context.contentResolver.openInputStream(keyUri) ?: error("Credential unavailable")
                        java.io.DataInputStream(input).use { it.readFully(key); check(it.read()==-1) }
                        check(current())
                        val accountKey=MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
                            .joinToString("") { "%02x".format(it) }
                        val folder=File(context.filesDir,"native-usb-evidence-"+accountKey)
                        check(folder.isDirectory || folder.mkdirs())
                        com.camarodiag.gen5.data.obd.CamaroDiagConnectorFreezeCampaign.run(
                            usb,device,approved,key,folder
                        ) { generation -> generation==connection && current() }
                    } finally { key.fill(0) }
                }
                if(current()) {
                    val report=evidence.report
                    val checks=report?.frames?.map { frame ->
                        val label="%02X".format(java.util.Locale.ROOT,frame.frame)
                        val outcome=when {
                            frame.status=="CHANGED" -> FunctionalTestOutcome.FAILED
                            evidence.executionCompleted && frame.status in setOf("COMPLETE","ABSENT") ->
                                FunctionalTestOutcome.PASSED
                            else -> FunctionalTestOutcome.NOT_TESTED
                        }
                        FunctionalTestCheck("freeze:$label","j1979_freeze",label,label,outcome,
                            frame.detail ?: frame.status,frame.detail ?: frame.status)
                    }
                    _functionalTestState.update { state -> state.copy(
                        nativeFreezeEvidence=evidence,checks=checks?.takeIf { it.isNotEmpty() } ?: state.checks,
                        context=state.context?.copy(observedVin=report?.initialVin),
                        error=if(evidence.executionCompleted && report?.allFramesStable==true) null else
                            localizedContext.getString(R.string.j1979_freeze_incomplete)) }
                }
            } catch(cancelled:CancellationException) { throw cancelled }
            catch(_:Exception) {
                if(current())_functionalTestState.update { it.copy(
                    error=localizedContext.getString(R.string.j1979_freeze_incomplete)) }
            } finally {
                endBusyOperation()
                if(execution==functionalTestGeneration && isCurrentAccountGeneration(account))
                    _functionalTestState.update { it.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        error=if(current()) it.error else localizedContext.getString(R.string.functional_tests_cancelled)) }
            }
        }
        functionalTestJob=job
        nativeFunctionalCleanup=job
        job.start()
    
        }
    }

    fun runNativeMaintenanceFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorMaintenanceCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
        return with(this@FunctionalTestsViewModel.host) {
        if(!requested.valid||keyUri.scheme!="content")return
        val channel=requested.channel
        if(channel.connectionGeneration!=maxOf(1L,confirmedConnection) ||
            confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            channel.vehicle!=confirmedVehicle.vin||channel.connector!=device.deviceName)return
        if(_adapter.value.tier!=AdapterTier.DISCONNECTED||_isBusy.value||_isObdScanning.value||
            _calibrationWorkspace.value.isJ2534BridgeConnected||
            functionalCatalogueJob?.isActive==true||functionalTestJob?.isCompleted==false||
            nativeFunctionalCleanup?.isCompleted==false||connectionAttemptJob?.isCompleted==false||
            enhancedUdsJob?.isCompleted==false||canMonitorJob?.isCompleted==false||canRequestJob?.isCompleted==false||
            detachedCanMonitorJob?.isCompleted==false||detachedCanRequestJob?.isCompleted==false){
            _connectionMessage.value=localizedContext.getString(R.string.functional_native_usb_disconnected)
            return
        }
        val owner=authenticatedAccountUid?:return
        if (!confirmFunctionalTestOwner(owner)) return
        val account=accountSessionGeneration
        val connection=nextConnectionGeneration()
        val approved=requested.copy(channel=channel.copy(connectionGeneration=connection))
        val execution=++functionalTestGeneration
        fun current()=isCurrentAccountGeneration(account)&&execution==functionalTestGeneration&&
            connection==connectionAttemptGeneration&&confirmedVehicle==_vehicle.value&&
            FirebaseAuth.getInstance().currentUser?.uid==owner&&currentLicenseLevel==LicenseLevel.OWNER
        val job=viewModelScope.launch(start=CoroutineStart.LAZY){
            if(!confirmFunctionalTestOwner(owner)||!current())return@launch
            val context=getApplication<Application>()
            val usb=context.getSystemService(android.hardware.usb.UsbManager::class.java)?:return@launch
            val labelEn=if(approved.archive)"Native maintenance archive (read-only)" else if(approved.operation==1)"Native Mode 04" else "Native Mode 08 EVAP"
            val labelFr=if(approved.archive)"Archive de maintenance native (lecture seule)" else if(approved.operation==1)"Mode 04 natif" else "Mode 08 EVAP natif"
            fun row(outcome:FunctionalTestOutcome,detail:String)=FunctionalTestCheck(
                "j1979-native-maintenance","j1979",labelEn,labelFr,outcome,detail,detail)
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=FunctionalProtocol.J1979,checks=listOf(row(FunctionalTestOutcome.NOT_TESTED,"")),
                context=FunctionalTestContext(confirmedVehicle.vin,device.deviceName,if(approved.archive)"READ_ONLY_USB_CU5" else "NATIVE_USB_CU4",connection),
                nativeMaintenanceTarget=approved)
            beginBusyOperation()
            try{
                val evidence=withContext(Dispatchers.IO){
                    check(current()&&usb.hasPermission(device))
                    val key=ByteArray(32)
                    try{
                        val input=context.contentResolver.openInputStream(keyUri)?:error("Credential unavailable")
                        java.io.DataInputStream(input).use { it.readFully(key);check(it.read()==-1) }
                        check(current())
                        val accountKey=MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
                            .joinToString(""){"%02x".format(it)}
                        val folder=File(context.filesDir,"native-usb-evidence-"+accountKey)
                        check(folder.isDirectory||folder.mkdirs())
                        com.camarodiag.gen5.data.obd.CamaroDiagConnectorMaintenanceCampaign.run(
                            usb,device,approved,key,folder,com.camarodiag.gen5.BuildConfig.VERSION_NAME
                        ){generation -> generation==connection&&current()}
                    }finally{key.fill(0)}
                }
                if(current()){
                    val terminal=evidence.terminal
                    // PASSED means the exact functional acknowledgment/readback
                    // was recorded, not an actual leak test or repair.
                    val outcome=when{
                        !evidence.verified||approved.archive||evidence.recoveryRequired->FunctionalTestOutcome.NOT_TESTED
                        terminal?.get("outcome")=="REFUSED"->FunctionalTestOutcome.FAILED
                        terminal?.get("outcome") in setOf("ACKNOWLEDGED_READBACK","ACKNOWLEDGED_EVAP")->FunctionalTestOutcome.PASSED
                        else->FunctionalTestOutcome.NOT_TESTED
                    }
                    val detail=localizedContext.getString(when{
                        evidence.recoveryRequired->R.string.j1979_native_maintenance_recovery
                        evidence.verified->R.string.j1979_native_maintenance_journal_checked
                        else->R.string.j1979_native_maintenance_unverified
                    })
                    _functionalTestState.update { state -> state.copy(nativeMaintenanceEvidence=evidence,
                        checks=listOf(row(outcome,detail)),
                        context=state.context?.copy(observedVin=confirmedVehicle.vin.takeIf{!approved.archive&&terminal?.get("initial_vin")==true}),
                        error=detail.takeIf{!evidence.verified||evidence.recoveryRequired||(!approved.archive&&outcome!=FunctionalTestOutcome.PASSED)}) }
                }
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){
                if(current())_functionalTestState.update{it.copy(error=localizedContext.getString(
                    R.string.j1979_native_maintenance_recovery))}
            }finally{
                endBusyOperation()
                if(execution==functionalTestGeneration&&isCurrentAccountGeneration(account))
                    _functionalTestState.update{it.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        error=if(current())it.error else localizedContext.getString(R.string.j1979_native_maintenance_recovery))}
            }
        }
        functionalTestJob=job;nativeFunctionalCleanup=job;job.start()
    
        }
    }

    fun runNativeLiveFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
        return with(this@FunctionalTestsViewModel.host) {
        if (!requested.valid) return
        val target = requested.pinned()
        val channel = target.channel
        if (channel.connectionGeneration != maxOf(1L,confirmedConnection) ||
            confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            channel.vehicle != confirmedVehicle.vin || channel.connector != device.deviceName) return
        if (_adapter.value.tier != AdapterTier.DISCONNECTED || _isBusy.value || _isObdScanning.value ||
            _calibrationWorkspace.value.isJ2534BridgeConnected ||
            functionalTestJob?.isCompleted == false || nativeFunctionalCleanup?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false || enhancedUdsJob?.isCompleted == false ||
            canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
            detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false) {
            _connectionMessage.value = localizedContext.getString(R.string.functional_native_usb_disconnected)
            return
        }
        val owner = authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(owner)) return
        val account = accountSessionGeneration
        val connection = nextConnectionGeneration()
        val approved = target.copy(channel=channel.copy(connectionGeneration=connection))
        val execution = ++functionalTestGeneration
        fun current() = isCurrentAccountGeneration(account) && execution == functionalTestGeneration &&
            connection == connectionAttemptGeneration && confirmedVehicle == _vehicle.value &&
            FirebaseAuth.getInstance().currentUser?.uid == owner && currentLicenseLevel == LicenseLevel.OWNER
        val job = viewModelScope.launch(start=CoroutineStart.LAZY) {
            if (!confirmFunctionalTestOwner(owner) || !current()) return@launch
            val context=getApplication<Application>()
            val usb=context.getSystemService(android.hardware.usb.UsbManager::class.java) ?: return@launch
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=FunctionalProtocol.J1979,checks=FunctionalTestPlanner.j1979Checks(),
                context=FunctionalTestContext(confirmedVehicle.vin,device.deviceName,"NATIVE_USB_CU3",connection),
                nativeLiveTarget=approved)
            beginBusyOperation()
            try {
                val evidence=withContext(Dispatchers.IO) {
                    check(current() && usb.hasPermission(device))
                    val key=ByteArray(32)
                    try {
                        val input=context.contentResolver.openInputStream(keyUri) ?: error("Credential unavailable")
                        java.io.DataInputStream(input).use { it.readFully(key); check(it.read()==-1) }
                        check(current())
                        val accountKey=MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
                            .joinToString("") { "%02x".format(it) }
                        val folder=File(context.filesDir,"native-usb-evidence-"+accountKey)
                        check(folder.isDirectory || folder.mkdirs())
                        com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.run(
                            usb,device,approved,key,folder
                        ) { generation -> generation==connection && current() }
                    } finally { key.fill(0) }
                }
                if(current()) {
                    val summary=evidence.replay?.summary
                    val counts=(summary?.get("raw_per_pid") as? List<*>).orEmpty()
                    val checks=approved.pids.map { pid ->
                        val label="%02X".format(java.util.Locale.ROOT,pid)
                        val count=counts.mapNotNull { it as? Map<*,*> }
                            .firstOrNull { (it["pid"] as? Number)?.toInt()==pid }
                            ?.get("count") as? Number
                        val outcome=if(evidence.executionCompleted && (count?.toInt() ?: 0)>0)
                            FunctionalTestOutcome.PASSED else FunctionalTestOutcome.NOT_TESTED
                        val detail=localizedContext.getString(R.string.j1979_native_live_samples,count?.toInt() ?: 0)
                        FunctionalTestCheck("live-native:$label","j1979_live",label,label,outcome,detail,detail)
                    }
                    _functionalTestState.update { state -> state.copy(
                        nativeLiveEvidence=evidence,checks=checks,
                        context=state.context?.copy(observedVin=approved.channel.vehicle.takeIf {
                            summary?.get("initial_identity_verified")==true }),
                        error=if(evidence.executionCompleted) null else
                            localizedContext.getString(R.string.j1979_native_live_incomplete)) }
                }
            } catch(cancelled:CancellationException) { throw cancelled }
            catch(_:Exception) {
                if(current())_functionalTestState.update { it.copy(
                    error=localizedContext.getString(R.string.j1979_native_live_incomplete)) }
            } finally {
                endBusyOperation()
                if(execution==functionalTestGeneration && isCurrentAccountGeneration(account))
                    _functionalTestState.update { it.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        error=if(current()) it.error else localizedContext.getString(R.string.functional_tests_cancelled)) }
            }
        }
        functionalTestJob=job
        nativeFunctionalCleanup=job
        job.start()
    
        }
    }

    fun runNativeUsbFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) = with(this@FunctionalTestsViewModel.host) { runNativeUsbCampaign(device,target,keyUri,confirmedConnection,confirmedVehicle,false) }

    fun runFunctionalTests(protocol: FunctionalProtocol? = null, doIpTarget: DoIpFunctionalTarget? = null) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        if (protocol != null && !protocol.implemented) return
        if (protocol == FunctionalProtocol.DOIP && doIpTarget?.valid != true) return
        if (functionalTestJob?.isCompleted == false || enhancedUdsJob?.isCompleted == false ||
            fullObdScanJob?.isCompleted==false || mileageAuditJob?.isCompleted==false ||
            _liveCanMonitorState.value.isCapturing || _liveCanMonitorState.value.isSendingRequest) return
        val accountUid = authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(accountUid)) {
            _functionalTestState.value = FunctionalTestState(
                error = localizedContext.getString(R.string.functional_tests_denied))
            return
        }
        val sessionGeneration = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val selectedProfile = _vehicle.value
        val selectedVin = selectedProfile.vin
        val adapterName = _adapter.value.deviceName
        val execution = ++functionalTestGeneration
        functionalTestJob = viewModelScope.launch {
            if (!confirmFunctionalTestOwner(accountUid)) {
                if (execution == functionalTestGeneration) {
                    _functionalTestState.value = FunctionalTestState(
                        error = localizedContext.getString(R.string.functional_tests_denied)
                    )
                }
                return@launch
            }
            if (!isCurrentAccountGeneration(sessionGeneration) || execution != functionalTestGeneration ||
                connection != connectionAttemptGeneration || selectedProfile != _vehicle.value) {
                return@launch
            }
            val connected = !obdManager.isDemoMode && !obdManager.isSimulationActive &&
                (obdManager.isObdCommandChannelAvailable || obdManager.isJ2534BridgeConnected())
            val transport = obdManager.currentTransportKind
            val topology = if (com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(selectedVin))
                _modules.value.ifEmpty { CamaroUdsProtocol.buildTopology(selectedProfile, _adapter.value) }
            else emptyList()
            _functionalTestState.value = FunctionalTestState(
                running = true, startedAtMillis = System.currentTimeMillis(),
                checks = when {
                    protocol?.isJ1979Recipe == true -> FunctionalTestPlanner.j1979Checks()
                    protocol == FunctionalProtocol.DOIP -> FunctionalTestPlanner.doIpChecks()
                    else -> FunctionalTestPlanner.accountChecks(currentAccess()) +
                        FunctionalTestPlanner.initial(topology, transport, connected) + FunctionalTestPlanner.releaseReadChecks() + FunctionalTestPlanner.j1979Checks()
                },
                context = if (protocol == FunctionalProtocol.DOIP)
                    FunctionalTestContext(requireNotNull(doIpTarget).vin, "Direct Ethernet", "DOIP", connection)
                    else FunctionalTestContext(selectedVin, adapterName, transport, connection),
                protocol = protocol, doIpTarget = doIpTarget
            )
            fun current(): Boolean = execution == functionalTestGeneration &&
                isCurrentAccountGeneration(sessionGeneration) &&
                connection == connectionAttemptGeneration && selectedProfile == _vehicle.value &&
                confirmFunctionalTestOwner(accountUid)
            fun mark(
                key: String, outcome: FunctionalTestOutcome,
                english: String, french: String
            ) {
                if (current()) {
                    _functionalTestState.value = _functionalTestState.value.copy(
                        checks = FunctionalTestPlanner.updated(
                            _functionalTestState.value.checks, key, outcome, english, french
                        )
                    )
                }
            }
            val runContext=currentCoroutineContext()
            fun guardScan(){
                runContext.ensureActive()
                if(!current()||!confirmFunctionalTestOwner(accountUid))
                    throw CancellationException("Functional diagnostic scope changed")
            }
            suspend fun <T> withRecordedObd(read: suspend (Obd2FeatureEngine) -> T): T =
                obdManager.withScopedObdCommandSession(::guardScan) { engine ->
                    try {
                        read(engine)
                    } finally {
                        if (current()) {
                            _functionalTestState.value = FunctionalTestPlanner.appendRawObdExchanges(
                                _functionalTestState.value, engine.rawExchangeLog())
                        }
                    }
                }
            suspend fun checkRead(
                key: String, outcome: (Pair<String,String>) -> FunctionalTestOutcome = { FunctionalTestOutcome.PASSED },
                read: suspend () -> Pair<String, String>
            ) {
                guardScan()
                try {
                    val (english, french) = read()
                    guardScan()
                    mark(key, outcome(english to french), english, french)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    guardScan()
                    val offline = key in setOf("release:flex-archive","release:flex-layout","release:backup-integrity")
                    mark(
                        key, FunctionalTestOutcome.FAILED,
                        (if(offline) "Local verification failed (" else "Physical read failed (") + failure.javaClass.simpleName + ").",
                        (if(offline) "Vérification locale échouée (" else "Lecture physique échouée (") + failure.javaClass.simpleName + ")."
                    )
                    // A storage error is not an adapter failure. A real link
                    // loss or failed restoration must retire the old channel.
                    if(!offline && protocol!=FunctionalProtocol.DOIP &&
                        ObdTransportFailurePolicy.isConnectionLoss(failure)) {
                        reportConnectionLoss(failure)
                        throw CancellationException("Physical transport lost; partial evidence retained")
                    }
                }
            }
            var cancelledRun = false
            try {
                if (protocol == FunctionalProtocol.DOIP) {
                    val input = requireNotNull(doIpTarget)
                    DoIpDirectRead.Target.parse(input.host, input.tester, input.ecu, input.vin, input.tls)
                    val trace = java.util.Collections.synchronizedList(mutableListOf<String>())
                    fun control(pdu: DoIpDirectRead.ControlTrace) {
                        trace.add("${pdu.observedAtUtcMillis} ${pdu.transport} ${pdu.direction} ${pdu.payloadHex}")
                    }
                    fun diagnostic(pdu: DoIpDirectRead.Trace) {
                        trace.add("${pdu.observedAtUtcMillis} UDS ${pdu.direction} ${pdu.payloadHex}")
                    }
                    fun publishTrace() {
                        if (current()) _functionalTestState.update {
                            it.copy(rawObdExchanges = synchronized(trace) { trace.toList() })
                        }
                    }
                    try {
                        var gateway: DoIpDirectRead.Gateway? = null
                        checkRead("protocol:discovery") {
                            val result = DoIpDirectRead.inspectGateway(input.host, input.vin,
                                DoIpDirectRead.GatewayOperation.DISCOVER, onControlTrace = ::control)
                            require(result.gateway.vin == input.vin) { "Gateway VIN not verified" }
                            gateway = result.gateway
                            "Gateway VIN verified; address %04X".format(result.gateway.logicalAddress) to
                                "VIN passerelle vérifié ; adresse %04X".format(result.gateway.logicalAddress)
                        }
                        publishTrace()
                        gateway?.let { observed ->
                            val target = DoIpDirectRead.Target.parse(input.host, input.tester, input.ecu,
                                input.vin, input.tls, observed.logicalAddress, observed)
                            checkRead("protocol:status") {
                                val status = requireNotNull(DoIpDirectRead.inspectGateway(input.host, input.vin,
                                    DoIpDirectRead.GatewayOperation.STATUS, selectedGateway = observed,
                                    onControlTrace = ::control).status)
                                "Sockets ${status.currentSockets}/${status.maxSockets}" to
                                    "Sockets ${status.currentSockets}/${status.maxSockets}"
                            }
                            publishTrace()
                            checkRead("protocol:power") {
                                val power = requireNotNull(DoIpDirectRead.inspectGateway(input.host, input.vin,
                                    DoIpDirectRead.GatewayOperation.POWER, selectedGateway = observed,
                                    onControlTrace = ::control).power)
                                "Power mode response: $power" to "Réponse mode alimentation : $power"
                            }
                            publishTrace()
                            var verifiedVin: String? = null
                            checkRead("protocol:vin") {
                                val result = DoIpDirectRead.read(target, DoIpDirectRead.Operation.VIN,
                                    onTrace = ::diagnostic, onControlTrace = ::control, isReadContextCurrent = ::current)
                                require(result.vin == input.vin)
                                verifiedVin = result.vin
                                if (current()) _functionalTestState.update { state ->
                                    state.copy(context = state.context?.copy(observedVin = result.vin))
                                }
                                "ECU VIN verified: ${result.vin}" to "VIN ECU vérifié : ${result.vin}"
                            }
                            publishTrace()
                            if (verifiedVin != null) {
                                checkRead("protocol:dtc_count") {
                                    val result = DoIpDirectRead.read(target, DoIpDirectRead.Operation.DTC_COUNT,
                                        onTrace = ::diagnostic, onControlTrace = ::control, isReadContextCurrent = ::current)
                                    require(result.vin == verifiedVin && result.dtcCount != null)
                                    "Valid DTC count response." to "Réponse de comptage DTC valide."
                                }
                                publishTrace()
                                checkRead("protocol:dtcs") {
                                    val result = DoIpDirectRead.read(target, DoIpDirectRead.Operation.DTC,
                                        onTrace = ::diagnostic, onControlTrace = ::control, isReadContextCurrent = ::current)
                                    require(result.vin == verifiedVin && result.dtcs != null)
                                    "Valid DTC read; no clear." to "Lecture DTC valide ; sans effacement."
                                }
                            }
                        }
                    } finally { publishTrace() }
                } else if (protocol?.isJ1979Recipe == true && connected && obdManager.isStandardObdReadAvailable()) {
                    val expectedLegacy = protocol.expectedLegacyElmProtocol
                    if (expectedLegacy != null && !obdManager.isObdCommandChannelAvailable) {
                        mark("protocol:transport", FunctionalTestOutcome.NOT_TESTED,
                            "Legacy ELM-compatible transport required.", "Interface ELM legacy compatible requise.")
                    } else {
                        val report = if (expectedLegacy == null && obdManager.isJ2534StandardObdAvailable())
                            obdManager.fullJ2534StandardObdScan(::guardScan)
                        else withRecordedObd { it.fullReadOnlyScan(expectedLegacy) }
                        if (current()) _functionalTestState.value =
                            FunctionalTestPlanner.j1979Results(_functionalTestState.value, report)
                        if (expectedLegacy != null && current() &&
                            report.negotiatedElmProtocol == expectedLegacy &&
                            obdManager.legacyMutationProtocol == expectedLegacy) {
                            val discovery = obdManager.discoverElmLegacySources(expectedLegacy,::current)
                            if (current()) _functionalTestState.value =
                                FunctionalTestPlanner.withLegacyDiscovery(_functionalTestState.value,discovery)
                        }
                    }
                } else if (protocol != null || !connected) {
                    if (current() && protocol != null) _functionalTestState.value = _functionalTestState.value.copy(
                        error = localizedContext.getString(R.string.functional_tests_not_connected)
                    )
                    // Run All still completes the account checks without OBD;
                    // physical rows retain NOT_TESTED and their explicit reasons.
                } else if (obdManager.isObdCommandChannelAvailable) {
                    // A generic OBD reply is never an OEM module identity. Read VIN first
                    // and retain the physical observation independently of the saved profile.
                    checkRead("service:vin") {
                        val vin = withRecordedObd { it.readVinForVerification() }
                            ?.trim()?.uppercase(java.util.Locale.ROOT)
                            ?.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
                            ?: error("VIN missing from physical response")
                        if (!current()) throw CancellationException("Account or run changed")
                        _functionalTestState.value = FunctionalTestPlanner.withObservedIdentity(_functionalTestState.value, vin)
                        "Physical vehicle VIN received: $vin" to "VIN physique reçu : $vin"
                    }
                    if (current()) {
                        // Without verified Camaro identity, omit model-specific topology entirely.
                        if (_functionalTestState.value.context?.observedVin == null)
                            _functionalTestState.value = FunctionalTestPlanner.withObservedIdentity(_functionalTestState.value, null)
                        try {
                            val responders = withRecordedObd { it.discoverFunctionalObdResponders() }
                            if (!current()) throw CancellationException("Account or run changed")
                            _functionalTestState.value = _functionalTestState.value.copy(
                                checks = FunctionalTestPlanner.withStandardResponders(_functionalTestState.value.checks, responders)
                            )
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            guardScan()
                            if(ObdTransportFailurePolicy.isConnectionLoss(failure)) {
                                mark("service:pids",FunctionalTestOutcome.FAILED,
                                    "Transport lost during responder discovery.","Transport perdu durant la découverte des répondants.")
                                reportConnectionLoss(failure)
                                throw CancellationException("Responder discovery interrupted")
                            }
                            // No responder evidence is not a pass.
                        }
                    }
                    checkRead("service:pids") {
                        val discovery = withRecordedObd { it.discoverPidAvailability() }
                        require(discovery.firstUnresolvedPid != 1) { "No positive PID 00 response" }
                        require(discovery.firstUnresolvedPid == null) { "Incomplete supported PID bitmap" }
                        ("ECU responded with " + discovery.supported.size + " supported PIDs.") to
                            ("Réponse OBD physique : " + discovery.supported.size + " PID pris en charge.")
                    }
                    var partialDtcEvidence = false
                    checkRead("service:dtcs") {
                        val known = _functionalTestState.value.checks.filter {
                            it.group == "obd_responder" && it.outcome == FunctionalTestOutcome.PASSED &&
                                it.key.startsWith("obd_responder:")
                        }.map { it.key.substringAfter(':') }.toSet()
                        val snapshot = withRecordedObd { it.readFunctionalDtcSnapshot(known) }
                        if (!current()) throw CancellationException("Account or run changed")
                        val state = _functionalTestState.value
                        _functionalTestState.value = state.copy(checks =
                            FunctionalTestPlanner.withDtcModeEvidence(state.checks,
                                snapshot.modeCounts.mapValues { (mode,count) ->
                                    count.takeIf { mode !in snapshot.unavailableModes }
                                }))
                        require(snapshot.reads.any {
                            it.recordsByResponder.isNotEmpty() || it.anonymousRecords != null
                        }) { "No positive physical DTC service response" }
                        val count = snapshot.records.size
                        val unavailable = snapshot.unavailableModes
                        if (unavailable.isNotEmpty()) {
                            partialDtcEvidence = true
                            val missing = unavailable.joinToString("/") { "%02X".format(it) }
                            ("Partial physical DTC response: $count codes; modes $missing not confirmed, no clearing.") to
                                ("Réponse DTC physique partielle : $count défauts ; modes $missing non confirmés, sans effacement.")
                        } else {
                            "Physical DTC response verified: $count codes, no clearing." to
                                "Réponse physique DTC vérifiée : $count défauts, sans effacement."
                        }
                    }
                    if (partialDtcEvidence && current()) {
                        val partial = _functionalTestState.value.checks.first { it.key == "service:dtcs" }
                        mark("service:dtcs", FunctionalTestOutcome.NOT_TESTED, partial.detailEn, partial.detailFr)
                    }
                    checkRead("service:readiness") {
                        val response = withRecordedObd { it.readReadiness() }
                        require(!response.isNullOrBlank()) { "Readiness response missing" }
                        "Physical emissions readiness response received." to
                            "Réponse physique des moniteurs antipollution reçue."
                    }
                    // Functional 7DF/Mode 09 responses cannot prove which individual
                    // GM controller answered. Keep all per-ECU rows NOT TESTED until
                    // VIN-specific physical addresses have been independently verified.
                } else if (obdManager.isJ2534BridgeConnected()) {
                    checkRead("service:vin") {
                        val identity = obdManager.readCalibrationIdentification()
                        val vin = identity.vin?.trim()?.uppercase(java.util.Locale.ROOT)
                            ?.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
                            ?: error("J2534 ECU VIN missing")
                        if (!current()) throw CancellationException("Account or run changed")
                        _functionalTestState.value = FunctionalTestPlanner.withObservedIdentity(_functionalTestState.value, vin)
                        "ECU VIN received over the selected physical J2534 UDS profile." to
                            "VIN reçu via le profil UDS J2534 physique sélectionné."
                    }
                    if (current() && _functionalTestState.value.context?.observedVin == null) {
                        _functionalTestState.value = FunctionalTestPlanner.withObservedIdentity(_functionalTestState.value, null)
                    }
                    // A capable bridge now offers standard OBD payloads without
                    // an ELM command channel. Test each service independently.
                    if (obdManager.isJ2534StandardObdAvailable()) {
                        checkRead("service:pids") {
                            val pids = obdManager.probeJ2534StandardPids()
                            // A successfully decoded empty bitmap is still a physical reply.
                            ("Physical J2534 PID bitmap: " + pids.size + " supported PIDs.") to
                                ("Bitmap physique J2534 : " + pids.size + " PID pris en charge.")
                        }
                        var partialJ2534Dtcs = false
                        checkRead("service:dtcs") {
                            val snapshot = obdManager.readJ2534StandardDtcs()
                            if (!current()) throw CancellationException("Account or run changed")
                            val state = _functionalTestState.value
                            _functionalTestState.value = state.copy(checks =
                                FunctionalTestPlanner.withDtcModeEvidence(state.checks, snapshot.modeCounts))
                            require(snapshot.modeCounts.values.any { it != null }) {
                                "No positive physical DTC service response"
                            }
                            partialJ2534Dtcs = snapshot.unavailableModes.isNotEmpty()
                            if (partialJ2534Dtcs) {
                                val missing = snapshot.unavailableModes.sorted().joinToString("/") {
                                    "%02X".format(java.util.Locale.ROOT, it)
                                }
                                ("Partial physical J2534 DTC response: " + snapshot.records.size + " codes; modes $missing not confirmed.") to
                                    ("Réponse DTC J2534 physique partielle : " + snapshot.records.size + " défauts ; modes $missing non confirmés.")
                            } else {
                                ("Physical J2534 DTC reads verified: " + snapshot.records.size + " codes, no clearing.") to
                                    ("Lectures physiques J2534 vérifiées : " + snapshot.records.size + " défauts, sans effacement.")
                            }
                        }
                        if (partialJ2534Dtcs && current()) {
                            val partial = _functionalTestState.value.checks.first { it.key == "service:dtcs" }
                            mark("service:dtcs", FunctionalTestOutcome.NOT_TESTED, partial.detailEn, partial.detailFr)
                        }
                        checkRead("service:readiness") {
                            obdManager.probeJ2534StandardReadiness()
                            "Physical J2534 emissions readiness response verified." to
                                "Réponse physique J2534 des moniteurs antipollution vérifiée."
                        }
                    }
                    // A physical standard OBD read is not proof of every GM
                    // module or of programming, actuation or DTC reset.
                }
                // "Run all" includes the complete applicable read-only J1979 recipe,
                // not only the four generic OBD checks. No mutation or manual DoIP
                // target may be inferred from the current connection.
                if (protocol == null && connected && current() &&
                    obdManager.isStandardObdReadAvailable()) {
                    val beforeRecipe = _functionalTestState.value.rawObdExchanges
                    try {
                        val report = if (obdManager.isJ2534StandardObdAvailable())
                            obdManager.fullJ2534StandardObdScan(::guardScan)
                        else withRecordedObd { it.fullReadOnlyScan(null) }
                        if (current()) {
                            _functionalTestState.update { state ->
                                FunctionalTestPlanner.combinedJ1979Results(state, report, beforeRecipe)
                            }
                            val legacy = report.negotiatedElmProtocol
                            if (legacy != null && legacy in 1..5 &&
                                obdManager.isObdCommandChannelAvailable &&
                                obdManager.legacyMutationProtocol == legacy && current()) {
                                val discovery = obdManager.discoverElmLegacySources(legacy, ::current)
                                if (current()) _functionalTestState.update { state ->
                                    FunctionalTestPlanner.withLegacyDiscovery(state, discovery)
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        guardScan()
                        mark("protocol:transport", FunctionalTestOutcome.FAILED,
                            "Read-only protocol campaign failed; no write attempted.",
                            "Campagne protocole en lecture seule échouée ; aucune écriture tentée.")
                        if(ObdTransportFailurePolicy.isConnectionLoss(failure)) {
                            reportConnectionLoss(failure)
                            throw CancellationException("J1979 transport lost")
                        }
                    }
                }
                // Release checks use the same exclusive driver as the normal screens.
                // No nested UI jobs, writes, inferred addresses, or simulated results.
                if (protocol == null && connected && current() &&
                    obdManager.isStandardObdReadAvailable()) {
                    val expected = selectedVin.trim().uppercase(java.util.Locale.ROOT)
                    if (expected.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
                        checkRead("release:odometer", { detail ->
                            if (detail.first.startsWith("UNVERIFIED:")) FunctionalTestOutcome.NOT_TESTED
                            else FunctionalTestOutcome.PASSED
                        }) {
                            val observation = if (obdManager.isJ2534StandardObdAvailable()) {
                                val raw = obdManager.readJ2534OdometerObservation(::guardScan)
                                val km = raw.a6?.let { CamaroUdsProtocol.parseOdometerPidA6(it) }
                                    ?.takeIf { raw.responder != null && raw.verifiedVin == expected }
                                Triple(raw.verifiedVin, km,
                                    "A6=${raw.a6}; D3=${raw.d3}; responder=${raw.responder}; " +
                                    "inventoryComplete=${raw.inventoryComplete}; A6Advertised=${0xA6 in raw.supportedPids}; " +
                                    "D3Advertised=${0xD3 in raw.supportedPids}; firstUnresolvedPid=${raw.firstUnresolvedPid}; " +
                                    "vinMatched=${raw.verifiedVin==expected}; invalidPidReplies=${raw.invalidPidReplies}; attempts=" +
                                    raw.rawPidAttempts.toSortedMap().entries.joinToString("; ") { (pid,replies) ->
                                        "%02X".format(java.util.Locale.ROOT,pid) + "=" +
                                            replies.mapIndexed { index, reply -> "${index+1}:${reply.take(512)}" }.joinToString(" | ")
                                    })
                            } else {
                                val raw = withRecordedObd { it.readStandardOdometerObservation(::guardScan) }
                                val attempts = raw.rawPidAttempts.toSortedMap().entries.joinToString("; ") { (pid,replies) ->
                                    "%02X".format(java.util.Locale.ROOT,pid) + "=" +
                                        replies.mapIndexed { index, reply -> "${index+1}:${reply.take(512)}" }.joinToString(" | ")
                                }
                                Triple(raw.verifiedVin, raw.a6Km.takeIf { raw.a6Responders.isNotEmpty() },
                                    "A6=${raw.a6}; D3=${raw.d3}; responders=${raw.a6Responders}; status=${raw.a6Status}; " +
                                    "inventoryComplete=${raw.inventoryComplete}; advertisedA6Responders=${raw.advertisedA6Responders}; " +
                                    "firstUnresolvedPid=${raw.firstUnresolvedPid}; vinMatched=${raw.verifiedVin==expected}; attempts=$attempts")
                            }
                            guardScan()
                            val detail = observation.third
                            val km = observation.second.takeIf { observation.first == expected }
                            if (km != null) "Verified OBD mileage: $km km; $detail" to
                                "Kilométrage OBD vérifié : $km km ; $detail"
                            else "UNVERIFIED: $detail" to "NON VÉRIFIÉ : $detail"
                        }

                    }
                    if (Lfx2012FuelReadOnly.isTargetProfile(selectedProfile.modelYear, selectedProfile.engine.rpo, expected) &&
                        obdManager.isPhysicalFuelSurveyAvailable() && current()) {
                        var fingerprint: Lfx2012IdentityComparison.Capture? = null
                        checkRead("release:flex-identity", { detail ->
                            if (detail.first.startsWith("UNVERIFIED:")) FunctionalTestOutcome.NOT_TESTED
                            else FunctionalTestOutcome.PASSED
                        }) {
                            val acquisition = obdManager.readLfx2012CalibrationIdentity(expected,::guardScan)
                            guardScan()
                            val identity=acquisition.identity
                            fingerprint=acquisition.fingerprint
                            val detail="VIN match=${identity.vin==expected}; responders=${identity.respondingEcuAddresses}; CALIDs=${identity.calibrationIds}; CVNs=${identity.calibrationVerificationNumbers}; ECU names=${identity.ecuNames}"
                            if (fingerprint!=null) "Verified Mode 09 fingerprint; $detail" to
                                "Empreinte Mode 09 vérifiée ; $detail"
                            else "UNVERIFIED: $detail" to "NON VÉRIFIÉ : $detail"
                        }
                        if (fingerprint!=null && obdManager.isJ2534BridgeConnected() && current()) {
                            checkRead("release:flex-os") {
                                val identity = obdManager.readGmlanIdentification(::guardScan)
                                val os = requireNotNull(Lfx2012IdentityComparison.captureOperatingSystem(
                                    identity,expected,System.currentTimeMillis()))
                                require(os.identity.responseCanId==fingerprint?.responder)
                                guardScan()
                                "Physical OS ${identity.operatingSystemId}; responder ${identity.responseCanId}; no write qualification." to
                                    "OS physique ${identity.operatingSystemId} ; répondant ${identity.responseCanId} ; aucune qualification d'écriture."
                            }
                        }
                        checkRead("release:flex-fuel", { detail ->
                            if (detail.first.startsWith("UNVERIFIED:")) FunctionalTestOutcome.NOT_TESTED
                            else FunctionalTestOutcome.PASSED
                        }) {
                            val survey = obdManager.readPhysicalFuelSurvey(expected, ::guardScan)
                            val sample = Lfx2012FuelReadOnly.inspectVerified(survey, expected, System.currentTimeMillis())
                            guardScan()
                            val evidence = com.camarodiag.gen5.data.obd.Lfx2012FuelEvidence.summarize(
                                listOf(Lfx2012FuelSessionHistory.Sample(
                                    Lfx2012FuelSessionHistory.SessionIdentity(expected,"release-survey",
                                        sample.source,sample.verifiedResponder),sample)))
                            val ethanol=evidence.ethanolEvidence
                            for (signal in FunctionalTestPlanner.flexFuelSignalChecks(sample, expected)) {
                                mark(signal.key, signal.outcome, signal.detailEn, signal.detailFr)
                            }
                            val context=sample.operatingContext.joinToString("; ") { row ->
                                "PID %02X".format(java.util.Locale.ROOT,row.pid) +
                                    "=${row.availability}, raw=${row.raw}, value=${row.value}, loop1=${row.fuelSystem1}, loop2=${row.fuelSystem2}"
                            }
                            val detail = sample.readings.joinToString("; ") {
                                "PID %02X".format(java.util.Locale.ROOT,it.pid) + "=${it.availability}, raw=${it.raw}, percent=${it.percent}"
                            } + "; fuelType=${sample.fuelType}; responder=${sample.verifiedResponder}" +
                                "; firstUnresolvedPid=${survey.firstUnresolvedPid}; requestedInventoryComplete=${survey.firstUnresolvedPid?.let{it>0x52}?:true}" +
                                "; requestedSupportPages=00/20/40; contextRequested=${survey.contextRequested}; context=[$context]" +
                                "; ethanolCoverage=$ethanol; activationVerified=false"
                            if (sample.hasReportedFlexFuelSignal)
                                "Verified fuel observation; $detail" to "Relevé carburant vérifié ; $detail"
                            else "UNVERIFIED: $detail" to "NON VÉRIFIÉ : $detail"
                        }

                    }
                }
                // BCM identity only: same prequalified route and two VIN reads as
                // Pilotage. Do not enumerate DIDs or actuate any body function.
                if (protocol == null && connected && current() &&
                    selectedProfile.modelYear == 2012 &&
                    VehicleVinMatcher.modelYearFromVin(selectedVin)==2012 &&
                    VehicleVinMatcher.admitsCamaroSpecificRead(selectedVin,
                        _functionalTestState.value.context?.observedVin) &&
                    mileageRouteAvailability(MileageAuditEngine.Route.BCM) == MileageAuditEngine.RouteAvailability.AVAILABLE) {
                    checkRead("release:bcm", { detail ->
                        if (detail.first.startsWith("UNVERIFIED:")) FunctionalTestOutcome.NOT_TESTED
                        else FunctionalTestOutcome.PASSED
                    }) {
                        val route = MileageAuditEngine.Route.BCM
                        val vin = selectedVin.trim().uppercase(java.util.Locale.ROOT)
                        val plan = MileageAuditEngine.ExplorePlan(vin,route,emptyList(),0.0,
                            budgetMs=10_000,includeFaultHistory=false,identityOnly=true)
                        val started = System.currentTimeMillis()
                        val report = obdManager.withSelectedUdsReadSession(route.tx,route.rx,route.stnProtocol,
                            plan.timeoutMs,setOf(0xF190)) { client ->
                            suspend fun observe() = MileageAuditEngine.collectContext(plan,false,
                                exchange={ payload,timeout ->
                                    guardScan()
                                    kotlinx.coroutines.withTimeoutOrNull(timeout) {
                                        if (payload.contentEquals(byteArrayOf(0x22,0xF1.toByte(),0x90.toByte())))
                                            client.observeDataByIdentifier(0xF190,timeout)
                                        else client.observeMileageContext(payload,timeout)
                                    } ?: throw java.util.concurrent.TimeoutException("BCM identity deadline")
                                },wait={delay(it)},guard=::guardScan,clock={System.nanoTime()/1000000},
                                wallClock={System.currentTimeMillis()})
                            val first = observe()
                            val final = if (first.stopReason == null &&
                                first.rows.any { it.status=="POSITIVE" && it.vin==vin }) {
                                delay(plan.intervalMs)
                                observe()
                            } else null
                            val rows = first.rows + final?.rows.orEmpty().map {
                                it.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN)
                            }
                            val reason = first.stopReason ?: final?.stopReason ?:
                                if (final?.rows?.any { it.status=="POSITIVE" && it.vin==vin } != true)
                                    "VIN_UNVERIFIED" else null
                            MileageAuditEngine.Exploration(plan,started,emptyList(),reason==null,reason,rows)
                        }
                        guardScan()
                        val detail = report.context.joinToString("; ") {
                            "${it.kind} ${it.requestHex} -> ${it.responseHex ?: "?"} [${it.status}]"
                        } + "; reason=${report.stopReason}"
                        if (report.vinRechecked) "BCM VIN verified twice; $detail" to
                            "VIN BCM vérifié deux fois ; $detail"
                        else "UNVERIFIED: $detail" to "NON VÉRIFIÉ : $detail"
                    }
                }
                // Test the same admitted candidate order, passive observation,
                // and restoration path used by the console's Auto button.
                if (protocol == null && connected && current()) {
                    val candidates = AutoCanProbePolicy.candidates(
                        obdManager.negotiatedMonitorCanProfile(),availableMonitorCanProfiles())
                    if (candidates.isNotEmpty()) {
                        val diagnostics = mutableListOf<String>()
                        val ioContext=currentCoroutineContext()
                        fun guardProbe(){ioContext.ensureActive();guardScan()}
                        try {
                            val detection = AutoCanProbePolicy.detect(candidates,
                                admitted=::availableMonitorCanProfiles,guard=::guardProbe) { candidate ->
                                if (diagnostics.size<128) diagnostics.add("PROFILE ${candidate.protocol}")
                                probeAutoCanCandidate(candidate,::guardProbe) { message,ok ->
                                    if (diagnostics.size<128)
                                        diagnostics.add("${if(ok) "OK" else "ERR"} $message")
                                }
                            }
                            guardProbe()
                            val selected=detection.selected
                            // The probe restores its transport before returning.
                            // Verify the ordinary OBD path independently of AT ACKs.
                            val restoredVin = if (obdManager.isStandardObdReadAvailable())
                                withRecordedObd { it.readVinForVerification() } else null
                            guardProbe()
                            val restored = VehicleVinMatcher.normalize(restoredVin) ==
                                VehicleVinMatcher.normalize(selectedVin) &&
                                VehicleVinMatcher.normalize(selectedVin)!=null
                            val evidence = detection.observations.joinToString("; ") {
                                "profile=${it.candidate.protocol}, DLC=${it.dlcVerified}, refused=${it.monitorRejected}, explicitRefusal=${it.explicitRefusal}, frame=${it.matchingRecord}"
                            }
                            val detail = "selected=${selected?.protocol}; restoredVinMatch=$restored; $evidence"
                            val outcome = when {
                                !restored || detection.observations.any { it.explicitRefusal } -> FunctionalTestOutcome.FAILED
                                selected==null -> FunctionalTestOutcome.NOT_TESTED
                                else -> FunctionalTestOutcome.PASSED
                            }
                            mark("release:can-passive",outcome,detail,detail)
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) {
                            guardProbe()
                            val detail = "Auto CAN discovery or restoration failed: ${failure.javaClass.simpleName}"
                            mark("release:can-passive",FunctionalTestOutcome.FAILED,detail,detail)
                            if(ObdTransportFailurePolicy.isConnectionLoss(failure)) {
                                val proof=diagnostics.joinToString("\n").take(8192)
                                mark("release:can-passive",FunctionalTestOutcome.FAILED,detail+"\n"+proof,detail+"\n"+proof)
                                reportConnectionLoss(failure)
                                throw CancellationException("CAN restoration failed; partial evidence retained")
                            }
                        } finally {
                            if (current()) {
                                val proof = diagnostics.joinToString("\n").take(8192)
                                val row = _functionalTestState.value.checks.firstOrNull { it.key=="release:can-passive" }
                                if (row!=null) mark(row.key,row.outcome,row.detailEn+"\n"+proof,row.detailFr+"\n"+proof)
                            }
                        }
                    }
                }
                // Local archive checks are independent of a live ECU. No file
                // is modified, selected, exported or treated as a valid restore image.
                if (protocol==null && current() && flexFuelArchiveJob?.isCompleted!=false) {
                    flexFuelArchiveContext()?.let { token ->
                        checkRead("release:flex-archive", { detail ->
                            when {
                                detail.first.startsWith("UNVERIFIED:")->FunctionalTestOutcome.NOT_TESTED
                                detail.first.startsWith("FAILED:")->FunctionalTestOutcome.FAILED
                                else->FunctionalTestOutcome.PASSED
                            }
                        }) {
                            val audit=withContext(Dispatchers.IO) {
                                val io=currentCoroutineContext()
                                flexFuelArchiveStore.audit(token.scope) {
                                    io.ensureActive();guardScan()
                                    if(!archiveContextCurrent(token)) throw CancellationException("Archive context changed")
                                }
                            }
                            guardScan()
                            val details="entries=${audit.rows.size}; verified=${audit.verifiedCount}; duplicates=${audit.duplicateGroups.size}; statuses=${audit.rows.joinToString { it.entry.role.name+":"+it.status.name }}"
                            when {
                                audit.rows.isEmpty()->"UNVERIFIED: no archived BIN" to "NON VÉRIFIÉ : aucun BIN archivé"
                                audit.verifiedCount!=audit.rows.size->"FAILED: $details" to "ÉCHEC : $details"
                                else->"Local byte integrity only; $details" to "Intégrité locale des octets uniquement ; $details"
                            }
                        }
                    }
                }
                // Decode only recognized experimental structures from verified
                // local BINs. Unknown layouts remain unqualified, not failures.
                if (protocol==null && current() && flexFuelArchiveJob?.isCompleted!=false &&
                    _functionalTestState.value.checks.any {
                        it.key=="release:flex-archive" && it.outcome==FunctionalTestOutcome.PASSED
                    }) {
                    flexFuelArchiveContext()?.let { token ->
                        checkRead("release:flex-layout", { detail ->
                            if(detail.first.startsWith("UNVERIFIED:"))FunctionalTestOutcome.NOT_TESTED
                            else FunctionalTestOutcome.PASSED
                        }) {
                            val rows=withContext(Dispatchers.IO) {
                                val io=currentCoroutineContext()
                                flexFuelArchiveStore.auditExperimentalLayouts(token.scope) {
                                    io.ensureActive();guardScan()
                                    if(!archiveContextCurrent(token)) throw CancellationException("Archive context changed")
                                }
                            }
                            guardScan()
                            val recognized=rows.count{it.observation!=null}
                            val details=rows.joinToString("; ") { row ->
                                val observation=row.observation
                                if(observation==null) "${row.entry.role.name}: layout unrecognized"
                                else "${row.entry.role.name}: ${observation.snapshot}; additiveRegions=${observation.regionMatches}"
                            }
                            if(recognized==0) "UNVERIFIED: no recognized layout; compatible sizes=${rows.size}" to
                                "NON VÉRIFIÉ : aucune structure reconnue ; tailles compatibles=${rows.size}"
                            else "Experimental observation only; recognized=$recognized/${rows.size}; $details; no complete checksum or write qualification" to
                                "Observation expérimentale uniquement ; structures reconnues=$recognized/${rows.size} ; $details ; aucune qualification checksum complet ni écriture"
                        }
                    }
                }
                // Reinspect the previously selected local backup source rather
                // than treating a cached report or a BIN as recovery qualification.
                if (protocol==null && current()) {
                    val workspace=_calibrationWorkspace.value
                    val identity=workspace.physicalRecoveryIdentity
                    val source=workspace.physicalRecoveryFolderUri
                    val prior=workspace.physicalRecoveryResult
                    if (!workspace.physicalRecoveryReading && !workspace.physicalRecoveryExporting &&
                        identity!=null && source!=null && prior!=null && identity.valid &&
                        identity.vin==VehicleVinMatcher.normalize(selectedVin)) {
                        checkRead("release:backup-integrity", { detail ->
                            if(detail.first.startsWith("FAILED:"))FunctionalTestOutcome.FAILED
                            else FunctionalTestOutcome.PASSED
                        }) {
                            fun sourceCurrent():Boolean {
                                val state=_calibrationWorkspace.value
                                return current() && !state.physicalRecoveryReading &&
                                    !state.physicalRecoveryExporting && state.physicalRecoveryIdentity==identity &&
                                    state.physicalRecoveryFolderUri==source && state.physicalRecoveryResult===prior
                            }
                            val fresh=withContext(Dispatchers.IO) {
                                guardScan()
                                val app=getApplication<Application>()
                                PhysicalRecoveryFolder.inspect(app.contentResolver,source,app.cacheDir,identity,::sourceCurrent)
                            }
                            guardScan()
                            check(sourceCurrent())
                            if(fresh.verified && prior.verified && fresh==prior &&
                                fresh.snapshotSha256!=null && fresh.journalSha256!=null &&
                                fresh.journalAudit?.valid==true) {
                                val details="sectors=${fresh.sectors.size}; bytes=${fresh.verifiedBytes}; snapshot=${fresh.snapshotSha256}; journal=${fresh.journalSha256}; disposition=${fresh.journalDisposition}"
                                "Local backup evidence reverified; $details; physical restoration not tested" to
                                    "Preuves locales de sauvegarde revérifiées ; $details ; restauration physique non testée"
                            } else {
                                "FAILED: backup evidence invalid or changed; disposition=${fresh.journalDisposition}" to
                                    "ÉCHEC : preuves de sauvegarde invalides ou modifiées ; état=${fresh.journalDisposition}"
                            }
                        }
                    }
                }
                // The AI audit is independent of the presence of a physical
                // vehicle. It reads only signed metadata/cache and an already
                // installed local model; never uploads an actual diagnostic.
                if (protocol == null && current()) {
                    val access = com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(accountUid)
                    val store = com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(
                        getApplication<Application>(),accountUid)
                    val publishKnowledgeCheck:(com.camarodiag.gen5.knowledge.KnowledgeFunctionalAudit.Check)->Unit = { check ->
                        val outcome = when(check.outcome) {
                            com.camarodiag.gen5.knowledge.KnowledgeFunctionalAudit.Outcome.PASSED -> FunctionalTestOutcome.PASSED
                            com.camarodiag.gen5.knowledge.KnowledgeFunctionalAudit.Outcome.FAILED -> FunctionalTestOutcome.FAILED
                            com.camarodiag.gen5.knowledge.KnowledgeFunctionalAudit.Outcome.NOT_TESTED -> FunctionalTestOutcome.NOT_TESTED
                        }
                        mark("release:"+check.id,outcome,check.detail,check.detail)
                    }
                    com.camarodiag.gen5.knowledge.KnowledgeFunctionalAudit.run(
                        access=access,readCache=store::load,
                        context=com.camarodiag.gen5.knowledge.knowledgeContext(selectedProfile),
                        guard=::guardScan,publish=publishKnowledgeCheck)
                    guardScan()
                    val community = com.camarodiag.gen5.BuildConfig.COMMUNITY_ORIGIN
                        .takeIf { it.isNotBlank() }
                        ?.let { com.camarodiag.gen5.knowledge.CommunityContributionClient(it,accountUid) }
                    com.camarodiag.gen5.knowledge.KnowledgeFunctionalAudit.runCommunity(
                        access=access,
                        readPermission=community?.let { client -> { client.participation() } },
                        readReviews=community?.let { client -> { client.reviews() } },
                        guard=::guardScan,publish=publishKnowledgeCheck)
                }
            } catch (cancelled: CancellationException) {
                cancelledRun = true
                throw cancelled
            } catch (failure: Exception) {
                if (current()) {
                    _functionalTestState.update { it.copy(error = localizedContext.getString(R.string.functional_protocol_failed)) }
                    if(protocol?.isJ1979Recipe == true && ObdTransportFailurePolicy.isConnectionLoss(failure))
                        reportConnectionLoss(failure)
                }
            } finally {
                if (execution == functionalTestGeneration && isCurrentAccountGeneration(sessionGeneration)) {
                    _functionalTestState.value = _functionalTestState.value.copy(
                        running = false, finishedAtMillis = System.currentTimeMillis(),
                        error = _functionalTestState.value.error ?:
                            if (cancelledRun || !current()) localizedContext.getString(R.string.functional_tests_cancelled) else null
                    )
                }
            }
        }
    
        }
    }

    fun canRunFunctionalEvapTest(): Boolean = with(this@FunctionalTestsViewModel.host) { obdManager.isElmEvapCandidate }

    fun functionalLegacyMutationProtocol(): Int? = with(this@FunctionalTestsViewModel.host) { obdManager.legacyMutationProtocol }

    fun functionalLiveProtocol(): Int? = with(this@FunctionalTestsViewModel.host) { obdManager.j1979LiveProtocol }

    fun runFunctionalNetwork(requested: com.camarodiag.gen5.data.obd.J1979NetworkPlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        val plan=requested.copy(selectedResponseIds=requested.selectedResponseIds.toList())
        if(!plan.valid||plan.vin!=confirmedVehicle.vin||
            confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            functionalTestJob?.isCompleted==false||enhancedUdsJob?.isCompleted==false||
            nativeFunctionalCleanup?.isCompleted==false||_liveCanMonitorState.value.isCapturing||
            _liveCanMonitorState.value.isSendingRequest||obdManager.j1979LiveProtocol!=plan.protocol)return
        val account=authenticatedAccountUid?:return
        if (!confirmFunctionalTestOwner(account)) return
        val generation=accountSessionGeneration
        val execution=++functionalTestGeneration
        fun current()=execution==functionalTestGeneration&&isCurrentAccountGeneration(generation)&&
            authenticatedAccountUid==account&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&currentLicenseLevel==LicenseLevel.OWNER
        functionalTestJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=FunctionalProtocol.J1979,networkPlan=plan,checks=FunctionalTestPlanner.j1979Checks(),
                context=FunctionalTestContext(confirmedVehicle.vin,_adapter.value.deviceName,
                    obdManager.currentTransportKind,confirmedConnection))
            var report:com.camarodiag.gen5.data.obd.J1979NetworkReport?=null
            var failure:String?=null
            try {
                report=obdManager.runJ1979Network(plan,::current){report=it}
            }catch(cancelled:CancellationException){
                failure="CANCELLED";throw cancelled
            }catch(e:Exception){failure=e.javaClass.simpleName}
            finally {
                if(current()){
                    val retained=report?.let { if(failure==null)it else it.copy(completed=false,stopReason=failure) }
                    val rows=retained?.let { r->
                        r.discovery.responders.map {
                            val label="%X".format(it.responseId)
                            FunctionalTestCheck("network:discovery:$label","j1979_network",label,label,
                                when(it.status){
                                    "PASSED"->FunctionalTestOutcome.PASSED
                                    "FAILED"->FunctionalTestOutcome.FAILED
                                    else->FunctionalTestOutcome.NOT_TESTED
                                },it.detail?:it.status,it.detail?:it.status)
                        }+r.ecus.map {
                            val label="%X".format(it.responseId)
                            FunctionalTestCheck("network:ecu:$label","j1979_network",label,label,
                                when(it.status){
                                    "PASSED"->FunctionalTestOutcome.PASSED
                                    "FAILED"->FunctionalTestOutcome.FAILED
                                    else->FunctionalTestOutcome.NOT_TESTED
                                },it.stopReason?:it.status,it.stopReason?:it.status)
                        }
                    }
                    _functionalTestState.update { state->state.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        networkReport=retained,checks=rows?.takeIf { it.isNotEmpty() }?:state.checks,
                        context=state.context?.copy(observedVin=retained?.ecus?.mapNotNull { it.observedVin }
                            ?.distinct()?.singleOrNull()),
                        error=if(retained?.completed==true)null else localizedContext.getString(R.string.j1979_network_incomplete)) }
                }
            }
        }
    
        }
    }

    fun runFunctionalPhysicalScan(target:com.camarodiag.gen5.data.obd.J1979LiveTarget,
        budgetMs:Long,confirmedConnection:Long,confirmedVehicle:VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        val previous=_functionalTestState.value
        if(!target.valid||target.legacy||budgetMs !in 1..600000||
            target.vin!=confirmedVehicle.vin||confirmedVehicle!=_vehicle.value||
            confirmedConnection!=connectionAttemptGeneration||
            previous.context?.connectionGeneration!=confirmedConnection||
            previous.context?.selectedVin!=target.vin||
            previous.networkReport?.let { report->
                report.plan.protocol==target.protocol&&report.plan.vin==target.vin&&
                    target.responseId in report.discovery.eligibleResponseIds
            }!=true||obdManager.j1979LiveProtocol!=target.protocol||
            functionalTestJob?.isCompleted==false||enhancedUdsJob?.isCompleted==false||
            nativeFunctionalCleanup?.isCompleted==false||_liveCanMonitorState.value.isCapturing||
            _liveCanMonitorState.value.isSendingRequest)return
        val account=authenticatedAccountUid?:return
        if (!confirmFunctionalTestOwner(account)) return
        val generation=accountSessionGeneration
        val execution=++functionalTestGeneration
        fun current()=execution==functionalTestGeneration&&isCurrentAccountGeneration(generation)&&
            authenticatedAccountUid==account&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&currentLicenseLevel==LicenseLevel.OWNER
        functionalTestJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            val receipt=File(getApplication<Application>().cacheDir,
                "j1979-physical-"+UUID.randomUUID()+".json")
            val start=System.currentTimeMillis()
            val check=FunctionalTestCheck("j1979:physical-scan","j1979_network",
                "Physical CAN scan","Scan CAN physique",FunctionalTestOutcome.NOT_TESTED,"","")
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=start,
                protocol=FunctionalProtocol.J1979,checks=listOf(check),
                context=FunctionalTestContext(confirmedVehicle.vin,_adapter.value.deviceName,
                    obdManager.currentTransportKind,confirmedConnection))
            var failure:String?=null
            try{
                obdManager.runJ1979PhysicalScanToFile(target,budgetMs,true,receipt.toPath(),
                    com.camarodiag.gen5.BuildConfig.VERSION_NAME,::current)
            }catch(cancelled:CancellationException){failure="CANCELLED";throw cancelled}
            catch(error:Exception){failure=error.javaClass.simpleName}
            finally{
                // The native acquisition persists an exclusive private receipt
                // even on failure. Consume only that file, not a previous report.
                val evidence=withContext(kotlinx.coroutines.NonCancellable+Dispatchers.IO){
                    try{
                        if(receipt.isFile&&receipt.length() in 1..(32L*1024*1024))
                            receipt.readText(Charsets.UTF_8).takeIf { raw->
                                val json=JSONObject(raw)
                                json.optString("schema")=="camarodiag-j1979-physical-scan-android-v1"&&
                                    json.optString("declared_vin")==target.vin&&
                                    json.optString("rx_can_id")==target.idHex(target.responseId)&&
                                    json.optString("tx_can_id")==target.idHex(requireNotNull(target.requestId))&&
                                    !json.optBoolean("physical_vehicle_verified",true)&&
                                    !json.optBoolean("permits_programming",true)
                            }
                        else null
                    }catch(_:Exception){null}
                    finally{receipt.delete()}
                }
                if(current()){
                    val json=evidence?.let(::JSONObject)
                    val complete=failure==null&&json?.optBoolean("completed")==true&&
                        json.optBoolean("vin_rechecked")
                    val detail=if(complete)"COMPLETE"else failure?:json?.optString("stop_reason")
                        ?.takeIf { it.isNotBlank()&&it!="null" }?:"NO_VALID_RECEIPT"
                    _functionalTestState.update { state->state.copy(running=false,
                        finishedAtMillis=System.currentTimeMillis(),physicalScanEvidence=evidence,
                        checks=listOf(check.copy(outcome=if(complete)FunctionalTestOutcome.PASSED
                            else FunctionalTestOutcome.NOT_TESTED,detailEn=detail,detailFr=detail)),
                        context=state.context?.copy(observedVin=json?.optString("observed_vin")
                            ?.takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }),
                        error=if(complete)null else detail) }
                }
            }
        }
    
        }
    }

    fun runFunctionalFreeze(requested: com.camarodiag.gen5.data.obd.J1979FreezePlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        if (!requested.valid) return
        val plan = requested.pinned()
        if (plan.target.vin != confirmedVehicle.vin || confirmedConnection != connectionAttemptGeneration ||
            confirmedVehicle != _vehicle.value || functionalTestJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || nativeFunctionalCleanup?.isCompleted == false ||
            _liveCanMonitorState.value.isCapturing || _liveCanMonitorState.value.isSendingRequest ||
            obdManager.j1979LiveProtocol != plan.target.protocol) return
        val account = authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(account)) return
        val generation = accountSessionGeneration
        val execution = ++functionalTestGeneration
        fun current() = execution == functionalTestGeneration && isCurrentAccountGeneration(generation) &&
            authenticatedAccountUid == account && confirmedConnection == connectionAttemptGeneration &&
            confirmedVehicle == _vehicle.value && currentLicenseLevel == LicenseLevel.OWNER
        functionalTestJob = viewModelScope.launch {
            if (!confirmFunctionalTestOwner(account) || !current()) return@launch
            _functionalTestState.value = FunctionalTestState(running = true,
                startedAtMillis = System.currentTimeMillis(),protocol = FunctionalProtocol.J1979,
                freezePlan = plan,checks = FunctionalTestPlanner.j1979Checks(),
                context = FunctionalTestContext(confirmedVehicle.vin,_adapter.value.deviceName,
                    obdManager.currentTransportKind,confirmedConnection))
            var report: com.camarodiag.gen5.data.obd.J1979FreezeReport? = null
            var failure: String? = null
            try {
                report = obdManager.runJ1979Freeze(plan,::current) { report = it }
            } catch (cancelled: CancellationException) {
                failure = "CANCELLED"
                throw cancelled
            } catch (_: Exception) {
                failure = "TRANSPORT_ERROR"
            } finally {
                if (current()) {
                    val retained = report?.let { if (failure == null) it else it.copy(transportProblem=failure) }
                    val rows = retained?.result?.frames?.map { frame ->
                        val label = "%02X".format(java.util.Locale.ROOT,frame.frame)
                        val outcome = when (frame.status) {
                            "COMPLETE", "ABSENT" -> if (retained.executionCompleted)
                                FunctionalTestOutcome.PASSED else FunctionalTestOutcome.NOT_TESTED
                            "CHANGED" -> FunctionalTestOutcome.FAILED
                            else -> FunctionalTestOutcome.NOT_TESTED
                        }
                        FunctionalTestCheck("freeze:$label","j1979_freeze",label,label,outcome,
                            frame.detail ?: frame.status,frame.detail ?: frame.status)
                    }
                    _functionalTestState.update { state -> state.copy(running = false,
                        finishedAtMillis = System.currentTimeMillis(),freezeReport = retained,
                        checks = rows?.takeIf { it.isNotEmpty() } ?: state.checks,
                        context = state.context?.copy(observedVin=retained?.result?.initialVin),
                        error = if (retained?.executionCompleted == true && retained.result.allFramesStable) null
                            else localizedContext.getString(R.string.j1979_freeze_incomplete)) }
                }
            }
        }
    
        }
    }

    fun runFunctionalLive(requested: com.camarodiag.gen5.data.obd.J1979LivePlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        val plan=requested.copy(pids=requested.pids.toList())
        if(!plan.valid||plan.target.vin!=confirmedVehicle.vin||
            confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            functionalTestJob?.isCompleted==false||enhancedUdsJob?.isCompleted==false||
            nativeFunctionalCleanup?.isCompleted==false||_liveCanMonitorState.value.isCapturing||
            _liveCanMonitorState.value.isSendingRequest||obdManager.j1979LiveProtocol!=plan.target.protocol)return
        val account=authenticatedAccountUid?:return
        if (!confirmFunctionalTestOwner(account)) return
        val accountGeneration=accountSessionGeneration
        val execution=++functionalTestGeneration
        fun current()=execution==functionalTestGeneration&&isCurrentAccountGeneration(accountGeneration)&&
            authenticatedAccountUid==account&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&currentLicenseLevel==LicenseLevel.OWNER
        functionalTestJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=if(plan.target.legacy)FunctionalProtocol.entries.single {
                    it.expectedLegacyElmProtocol==plan.target.protocol
                } else FunctionalProtocol.J1979,livePlan=plan,checks=FunctionalTestPlanner.j1979Checks(),
                context=FunctionalTestContext(confirmedVehicle.vin,_adapter.value.deviceName,
                    obdManager.currentTransportKind,confirmedConnection))
            var report: com.camarodiag.gen5.data.obd.J1979LiveReport?=null
            var failure: String?=null
            var lastUpdate=-1000L
            try {
                report=obdManager.runJ1979Live(plan,::current,onSample={ row ->
                    if(current()&&row.elapsedMs-lastUpdate>=150){
                        lastUpdate=row.elapsedMs
                        _functionalTestState.update { it.copy(liveRecent=(it.liveRecent+row).takeLast(40)) }
                    }
                },retain={report=it})
            }catch(cancelled:CancellationException){
                failure="CANCELLED"
                throw cancelled
            }catch(error:Exception){failure=error.javaClass.simpleName}
            finally {
                if(current()){
                    val retained=report?.let { if(failure!=null)it.copy(completed=false,stopReason=failure) else it }
                    val checks=retained?.summaries?.map { item ->
                        val passed=item.statusCounts[if(plan.rawOnly)"RAW" else "PASSED"]?:0
                        val failed=item.statusCounts["FAILED"]?:0
                        val name="%02X".format(java.util.Locale.ROOT,item.pid)
                        FunctionalTestCheck("live:$name","j1979_live",name,name,
                            if(failed>0)FunctionalTestOutcome.FAILED else if(passed>0)FunctionalTestOutcome.PASSED
                            else FunctionalTestOutcome.NOT_TESTED,
                            "$passed/${item.attempted}","${passed}/${item.attempted}")
                    }
                    _functionalTestState.update { state -> state.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        liveReport=retained,liveRecent=retained?.observations?.takeLast(40)?:state.liveRecent,
                        checks=checks?.takeIf { it.isNotEmpty() }?:state.checks,
                        context=state.context?.copy(observedVin=retained?.observedVin),
                        error=if(retained?.completed==true)null else localizedContext.getString(R.string.j1979_live_incomplete)) }
                }
            }
        }
    
        }
    }

    fun runFunctionalLegacyRead(target: com.camarodiag.gen5.data.obd.LegacyReadTarget,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        if(!target.valid || confirmedConnection!=connectionAttemptGeneration ||
            confirmedVehicle!=_vehicle.value || target.expectedVin!=confirmedVehicle.vin ||
            functionalTestJob?.isCompleted==false || enhancedUdsJob?.isCompleted==false ||
            _liveCanMonitorState.value.isCapturing || _liveCanMonitorState.value.isSendingRequest ||
            obdManager.legacyMutationProtocol!=target.protocol) return
        val account=authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(account)) return
        val accountGeneration=accountSessionGeneration
        val execution=++functionalTestGeneration
        fun current()=execution==functionalTestGeneration &&
            isCurrentAccountGeneration(accountGeneration) && authenticatedAccountUid==account &&
            confirmedConnection==connectionAttemptGeneration && confirmedVehicle==_vehicle.value && confirmFunctionalTestOwner(account)
        functionalTestJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            val protocol=FunctionalProtocol.entries.single { it.expectedLegacyElmProtocol==target.protocol }
            _functionalTestState.value=FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=protocol,checks=FunctionalTestPlanner.j1979Checks(),
                context=FunctionalTestContext(confirmedVehicle.vin,_adapter.value.deviceName,
                    obdManager.currentTransportKind,confirmedConnection))
            try {
                val report=obdManager.runElmLegacyRead(target,::current)
                if(current()) {
                    val checks=report.steps.map { step ->
                        FunctionalTestCheck("legacy-read:"+step.requestHex,"legacy_read",step.requestHex,step.requestHex,
                            when(step.status) {
                                "PASSED" -> FunctionalTestOutcome.PASSED
                                "FAILED" -> FunctionalTestOutcome.FAILED
                                else -> FunctionalTestOutcome.NOT_TESTED
                            },step.detail?:step.status,step.detail?:step.status)
                    }
                    _functionalTestState.update { state ->
                        state.copy(legacyRead=report,checks=checks.ifEmpty { state.checks },
                            context=state.context?.copy(observedVin=report.observedVin),
                            rawObdExchanges=report.steps.map { "> ${it.requestHex} -> ${it.rawResponse.orEmpty()}" },
                            error=if(report.completed)null else localizedContext.getString(R.string.legacy_read_incomplete))
                    }
                }
            } catch(cancelled:CancellationException) { throw cancelled }
            catch(_:Exception) {
                if(current())_functionalTestState.update { it.copy(error=localizedContext.getString(R.string.functional_protocol_failed)) }
            } finally {
                if(execution==functionalTestGeneration && isCurrentAccountGeneration(accountGeneration))
                    _functionalTestState.update { it.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        error=if(!current())localizedContext.getString(R.string.functional_tests_cancelled) else it.error) }
            }
        }
    
        }
    }

    fun runFunctionalLegacyMutation(target: com.camarodiag.gen5.data.obd.LegacyMutationTarget,
        approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        if (functionalCampaignBlocked()) {
            _connectionMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        if (!target.valid || !approval.warningAcknowledged || !approval.confirmedYes ||
            confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            !confirmedVehicle.vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) ||
            functionalTestJob?.isCompleted == false || enhancedUdsJob?.isCompleted == false ||
            _liveCanMonitorState.value.isCapturing || _liveCanMonitorState.value.isSendingRequest ||
            obdManager.legacyMutationProtocol != target.protocol) return
        val account = authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(account)) return
        val accountGeneration = accountSessionGeneration
        val execution = ++functionalTestGeneration
        val immutableTarget = target.copy(sources=target.sources.toList())
        fun current() = execution == functionalTestGeneration &&
            isCurrentAccountGeneration(accountGeneration) && authenticatedAccountUid == account &&
            confirmedConnection == connectionAttemptGeneration && confirmedVehicle == _vehicle.value && confirmFunctionalTestOwner(account)
        functionalTestJob = viewModelScope.launch {
            if (!confirmFunctionalTestOwner(account) || !current()) return@launch
            val started = System.currentTimeMillis()
            val protocol = FunctionalProtocol.entries.single { it.expectedLegacyElmProtocol == immutableTarget.protocol }
            _functionalTestState.value = FunctionalTestState(running=true,startedAtMillis=started,
                checks=FunctionalTestPlanner.legacyMutationChecks(),
                context=FunctionalTestContext(confirmedVehicle.vin,_adapter.value.deviceName,
                    obdManager.currentTransportKind,confirmedConnection),
                protocol=protocol,legacyTarget=immutableTarget)
            var baselineSaved = false
            try {
                val result = obdManager.runElmLegacyMutation(immutableTarget,confirmedVehicle.vin,approval,::current) { baseline ->
                    withContext(Dispatchers.IO) {
                        check(current())
                        val directory = File(getApplication<Application>().filesDir,"legacy-mutation-evidence")
                        check(directory.isDirectory || directory.mkdirs())
                        val file = File(directory,"legacy-$started-${java.util.UUID.randomUUID()}.baseline.json")
                        val json = LegacyMutationEvidenceJson.encode(baseline)
                            .put("schema","camarodiag-j1979-legacy-baseline-v1")
                            .put("expectedVin",confirmedVehicle.vin)
                            .put("appVersion",com.camarodiag.gen5.BuildConfig.VERSION_NAME)
                            .put("createdAtMillis",System.currentTimeMillis())
                        check(file.createNewFile())
                        try {
                            java.io.FileOutputStream(file).use {
                                it.write(json.toString(2).toByteArray(Charsets.UTF_8))
                                it.flush()
                                it.fd.sync()
                            }
                            check(current())
                        } catch (error: Exception) {
                            file.delete()
                            throw error
                        }
                    }
                    check(current())
                    baselineSaved = true
                    // Preserve the verified pre-operation evidence in the
                    // report even if the user cancels after transmission.
                    _functionalTestState.update { it.copy(legacyBaseline=baseline) }
                }
                if (current()) _functionalTestState.value = FunctionalTestPlanner.legacyMutationResults(
                    _functionalTestState.value,result,baselineSaved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _functionalTestState.update {
                    it.copy(error=localizedContext.getString(R.string.functional_legacy_mutation_uncertain))
                }
            } finally {
                if (execution == functionalTestGeneration && isCurrentAccountGeneration(accountGeneration))
                    _functionalTestState.update { it.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        error=if (!current()) localizedContext.getString(R.string.functional_legacy_mutation_uncertain) else it.error) }
            }
        }
    
        }
    }

    fun runFunctionalEvapTest(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile) = with(this@FunctionalTestsViewModel.host) { runFunctionalObdMutation(approval, confirmedConnection, confirmedVehicle, clear = false) }

    fun runFunctionalClearTest(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile) = with(this@FunctionalTestsViewModel.host) { runFunctionalObdMutation(approval, confirmedConnection, confirmedVehicle, clear = true) }

    internal fun runFunctionalObdMutation(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile, clear: Boolean) {
        return with(this@FunctionalTestsViewModel.host) {
        if (confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            !confirmedVehicle.vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) ||
            !canRunPilotageEvap()) return
        val account = authenticatedAccountUid ?: return
        if (!confirmFunctionalTestOwner(account)) return
        val accountGeneration = accountSessionGeneration
        val execution = ++functionalTestGeneration
        fun current() = execution == functionalTestGeneration &&
            isCurrentAccountGeneration(accountGeneration) && authenticatedAccountUid == account &&
            confirmedConnection == connectionAttemptGeneration && confirmedVehicle == _vehicle.value && confirmFunctionalTestOwner(account)
        functionalTestJob = viewModelScope.launch {
            if (!confirmFunctionalTestOwner(account) || !current()) return@launch
            _functionalTestState.value = FunctionalTestState(
                running = true, startedAtMillis = System.currentTimeMillis(),
                checks = if (clear) FunctionalTestPlanner.clearChecks() else FunctionalTestPlanner.evapChecks(),
                context = FunctionalTestContext(confirmedVehicle.vin, _adapter.value.deviceName,
                    obdManager.currentTransportKind, confirmedConnection),
                protocol = FunctionalProtocol.J1979, evapCampaign = !clear, clearCampaign = clear)
            val uncertainMessage = if (clear) R.string.functional_clear_uncertain else R.string.functional_evap_uncertain
            try {
                if (clear) {
                    val result = obdManager.runElmClearRecipe(confirmedVehicle.vin, approval, ::current) { baseline ->
                        withContext(Dispatchers.IO) {
                            check(current())
                            val directory=File(getApplication<Application>().filesDir,"can-clear-evidence")
                            check(directory.isDirectory || directory.mkdirs())
                            val file=File(directory,"clear-"+java.util.UUID.randomUUID()+".baseline.json")
                            val json=CanClearEvidenceJson.encode(baseline)
                                .put("schema","camarodiag-j1979-can-clear-baseline-v1")
                                .put("expectedVin",confirmedVehicle.vin)
                                .put("appVersion",com.camarodiag.gen5.BuildConfig.VERSION_NAME)
                                .put("createdAtMillis",System.currentTimeMillis())
                            check(file.createNewFile())
                            try {
                                java.io.FileOutputStream(file).use {
                                    it.write(json.toString(2).toByteArray(Charsets.UTF_8))
                                    it.flush();it.fd.sync()
                                }
                                check(current())
                            } catch(error:Exception) {
                                file.delete();throw error
                            }
                        }
                        check(current())
                        _functionalTestState.update { it.copy(clearBaseline=baseline) }
                    }
                    if (current()) _functionalTestState.value =
                        FunctionalTestPlanner.clearResults(_functionalTestState.value, result)
                } else {
                    val result = obdManager.runElmEvapTest(confirmedVehicle.vin, approval, ::current)
                    if (current()) _functionalTestState.value =
                        FunctionalTestPlanner.evapResults(_functionalTestState.value, result)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    _functionalTestState.update { it.copy(error = localizedContext.getString(uncertainMessage)) }
                    reportConnectionLoss(error)
                }
            } finally {
                if (execution == functionalTestGeneration && isCurrentAccountGeneration(accountGeneration)) {
                    _functionalTestState.update {
                        it.copy(running = false, finishedAtMillis = System.currentTimeMillis(),
                            error = if (!current()) localizedContext.getString(uncertainMessage) else it.error)
                    }
                }
            }
        }
    
        }
    }

    fun cancelFunctionalTests() {
        return with(this@FunctionalTestsViewModel.host) {
        // Read-only release, live and network campaigns retain their prefix
        // and remain busy until exclusive transport restoration finishes.
        // Account/connection changes still invalidate the generation.
        val active = _functionalTestState.value
        if(active.running&&(active.livePlan!=null||active.networkPlan!=null||
            active.checks.any { it.key.startsWith("release:") })){
            functionalTestJob?.cancel()
            return
        }
        functionalTestGeneration++
        // Retain the cancelled job until transport cleanup actually finishes.
        functionalTestJob?.cancel()
        if (_functionalTestState.value.running) {
            _functionalTestState.value = _functionalTestState.value.copy(
                running = false,
                finishedAtMillis = System.currentTimeMillis(),
                error = localizedContext.getString(when {
                    _functionalTestState.value.legacyTarget != null -> R.string.functional_legacy_mutation_uncertain
                    _functionalTestState.value.clearCampaign -> R.string.functional_clear_uncertain
                    _functionalTestState.value.evapCampaign -> R.string.functional_evap_uncertain
                    else -> R.string.functional_tests_cancelled
                })
            )
        }
    
        }
    }

    fun exportFunctionalTests(fileName: String) {
        return with(this@FunctionalTestsViewModel.host) {
        val accountUid = authenticatedAccountUid ?: return
        val sessionGeneration = accountSessionGeneration
        viewModelScope.launch {
            if (!confirmFunctionalTestOwner(accountUid) ||
                !isCurrentAccountGeneration(sessionGeneration)) return@launch
            val snapshot = _functionalTestState.value
            if (!snapshot.canExport) return@launch
            val evidenceContext = snapshot.context ?: return@launch
            snapshot.nativeMaintenanceEvidence?.let { evidence ->
                fun current()=isCurrentAccountGeneration(sessionGeneration)&&authenticatedAccountUid==accountUid&&
                    currentLicenseLevel==LicenseLevel.OWNER&&_functionalTestState.value===snapshot
                val context=getApplication<Application>()
                try{
                    val maximum=com.camarodiag.connectors.J1979MaintenanceJournal.MAX_JOURNAL.toLong()
                    var journalPath:String?=null
                    if(evidence.sha256!=null){
                        val before=withContext(Dispatchers.IO){evidence.journal.inputStream().use{
                            CamaroDiagExportStorage.fingerprint(it,maximum)
                        }}
                        check(before.sha256==evidence.sha256&&current())
                        journalPath=CamaroDiagExportStorage.write(context,
                            "CamaroDiag_SAE-J1979_NATIVE_MAINTENANCE_${snapshot.startedAtMillis}.cm",
                            "application/octet-stream",category=CamaroDiagExportStorage.Category.TESTS,
                            beforePublish={check(current())},verifyStaged={input->
                                check(CamaroDiagExportStorage.fingerprint(input,maximum)==before)
                            }){output->evidence.journal.inputStream().use{it.copyTo(output)}}
                    }
                    check(current())
                    val json=JSONObject(evidence.document).apply{
                        put("raw_journal_name",journalPath?.substringAfterLast('/')?:JSONObject.NULL)
                    }
                    val bytes=json.toString(2).toByteArray(Charsets.UTF_8)
                    val reportPath=CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_NATIVE_MAINTENANCE_${snapshot.startedAtMillis}.json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={check(current())},verifyStaged={input->
                            PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)
                        }){it.write(bytes)}
                    if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+
                        "\n"+listOfNotNull(journalPath,reportPath).joinToString("\n")
                }catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)}
                return@launch
            }
            if(snapshot.nativeMaintenanceTarget!=null)return@launch
            snapshot.nativeLiveEvidence?.let { evidence ->
                fun current()=isCurrentAccountGeneration(sessionGeneration) &&
                    authenticatedAccountUid==accountUid && currentLicenseLevel==LicenseLevel.OWNER &&
                    _functionalTestState.value===snapshot
                val context=getApplication<Application>()
                try {
                    var capturePath:String?=null
                    val digest=evidence.sha256
                    if(digest!=null) {
                        val maximum=com.camarodiag.connectors.J1979LiveNativeReplay.MAX_CAPTURE.toLong()
                        val file=evidence.capture
                        val before=withContext(Dispatchers.IO) { file.inputStream().use {
                            CamaroDiagExportStorage.fingerprint(it,maximum)
                        } }
                        check(before.sha256==digest && current())
                        capturePath=CamaroDiagExportStorage.write(context,
                            "CamaroDiag_SAE-J1979_NATIVE_LIVE_${snapshot.startedAtMillis}.cl",
                            "application/octet-stream",category=CamaroDiagExportStorage.Category.TESTS,
                            beforePublish={check(current())},verifyStaged={input ->
                                check(CamaroDiagExportStorage.fingerprint(input,maximum)==before)
                            }) { output -> file.inputStream().use { it.copyTo(output) } }
                    }
                    check(current())
                    val json=JSONObject(evidence.report()).apply {
                        put("version",com.camarodiag.gen5.BuildConfig.VERSION_NAME)
                        put("raw_capture_name",capturePath?.substringAfterLast('/') ?: JSONObject.NULL)
                    }
                    val bytes=json.toString(2).toByteArray(Charsets.UTF_8)
                    val reportPath=CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_NATIVE_LIVE_${snapshot.startedAtMillis}.json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={check(current())},verifyStaged={input ->
                            PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)
                        }) { it.write(bytes) }
                    if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+
                        "\n"+listOfNotNull(capturePath,reportPath).joinToString("\n")
                } catch(cancelled:CancellationException) { throw cancelled }
                catch(_:Exception) {
                    if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)
                }
                return@launch
            }
            if(snapshot.nativeLiveTarget!=null)return@launch
            snapshot.nativeFreezeEvidence?.let { evidence ->
                fun current()=isCurrentAccountGeneration(sessionGeneration) &&
                    authenticatedAccountUid==accountUid && currentLicenseLevel==LicenseLevel.OWNER &&
                    _functionalTestState.value===snapshot
                val context=getApplication<Application>()
                try {
                    var capturePath:String?=null
                    val digest=evidence.sha256
                    if(digest!=null) {
                        val file=evidence.capture
                        val maximum=com.camarodiag.connectors.J1979FreezeUsbCapture.MAX_CAPTURE
                        val before=withContext(Dispatchers.IO) { file.inputStream().use {
                            CamaroDiagExportStorage.fingerprint(it,maximum)
                        } }
                        check(before.sha256==digest && current())
                        capturePath=CamaroDiagExportStorage.write(context,
                            "CamaroDiag_SAE-J1979_NATIVE_FREEZE_${snapshot.startedAtMillis}.cf",
                            "application/octet-stream",category=CamaroDiagExportStorage.Category.TESTS,
                            beforePublish={check(current())},verifyStaged={input ->
                                check(CamaroDiagExportStorage.fingerprint(input,maximum)==before)
                            }) { output ->
                                file.inputStream().use { input -> input.copyTo(output) }
                            }
                    }
                    check(current())
                    val json=J1979FreezeEvidenceJson.encodeNative(evidence,
                        com.camarodiag.gen5.BuildConfig.VERSION_NAME,capturePath?.substringAfterLast('/'))
                    val bytes=json.toString(2).toByteArray(Charsets.UTF_8)
                    val reportPath=CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_NATIVE_FREEZE_${snapshot.startedAtMillis}.json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={check(current())},verifyStaged={input ->
                            PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)
                        }) { it.write(bytes) }
                    if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+
                        "\n"+listOfNotNull(capturePath,reportPath).joinToString("\n")
                } catch(cancelled:CancellationException) { throw cancelled }
                catch(_:Exception) {
                    if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)
                }
                return@launch
            }
            if(snapshot.nativeFreezeTarget!=null)return@launch
            snapshot.freezeReport?.let { report ->
                fun current() = isCurrentAccountGeneration(sessionGeneration) &&
                    authenticatedAccountUid == accountUid && currentLicenseLevel == LicenseLevel.OWNER &&
                    _functionalTestState.value === snapshot
                try {
                    val bytes = J1979FreezeEvidenceJson.encode(report,evidenceContext.adapterName,
                        com.camarodiag.gen5.BuildConfig.VERSION_NAME).toString(2).toByteArray(Charsets.UTF_8)
                    val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(),
                        "CamaroDiag_SAE-J1979_FREEZE_${snapshot.startedAtMillis}.json","application/json",
                        category = CamaroDiagExportStorage.Category.TESTS,beforePublish={check(current())},
                        verifyStaged={input -> PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)}) {
                        it.write(bytes)
                    }
                    if (current()) _connectionMessage.value =
                        localizedContext.getString(R.string.export_folder_success) + "\n" + savedPath
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    if (current()) _connectionMessage.value = localizedContext.getString(R.string.export_folder_failed)
                }
                return@launch
            }
            if (snapshot.freezePlan != null) return@launch
            snapshot.physicalScanEvidence?.let { evidence->
                fun current()=isCurrentAccountGeneration(sessionGeneration)&&
                    authenticatedAccountUid==accountUid&&currentLicenseLevel==LicenseLevel.OWNER&&
                    _functionalTestState.value===snapshot
                try{
                    val bytes=evidence.toByteArray(Charsets.UTF_8)
                    val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                        "CamaroDiag_SAE-J1979_PHYSICAL_${snapshot.startedAtMillis}.json","application/json",
                        category=CamaroDiagExportStorage.Category.TESTS,beforePublish={check(current())},
                        verifyStaged={input->PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)}) {
                        it.write(bytes)
                    }
                    if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+"\n"+path
                }catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)}
                return@launch
            }
            val json = JSONObject()
                .put("schema", when {
                    snapshot.livePlan?.target?.legacy == true -> "camarodiag-j1979-legacy-live-v1"
                    snapshot.livePlan != null -> "camarodiag-j1979-live-v1"
                    snapshot.nativeUsbEvidence != null -> "camarodiag-functional-j1979-native-usb-v1"
                    snapshot.legacyRead != null -> "camarodiag-functional-j1979-legacy-source-v1"
                    snapshot.legacyTarget != null -> "camarodiag-functional-j1979-legacy-mutation-v1"
                    snapshot.clearCampaign -> "camarodiag-functional-j1979-clear-v1"
                    snapshot.evapCampaign -> "camarodiag-functional-j1979-evap-v1"
                    else -> "camarodiag-functional-test-v1"
                })
                .put("protocol", snapshot.protocol?.id ?: JSONObject.NULL)
                .put("appVersion", com.camarodiag.gen5.BuildConfig.VERSION_NAME)
                .put("startedAtMillis", snapshot.startedAtMillis)
                .put("finishedAtMillis", snapshot.finishedAtMillis)
                .put("vin", evidenceContext.observedVin ?: "")
                .put("selectedVin", evidenceContext.selectedVin)
                .put("observedVin", evidenceContext.observedVin ?: JSONObject.NULL)
                .put("allChecksPassed", snapshot.error == null && snapshot.checks.all { it.outcome == FunctionalTestOutcome.PASSED })
                .put("failedChecks", snapshot.checks.count { it.outcome == FunctionalTestOutcome.FAILED })
                .put("passedChecks", snapshot.checks.count { it.outcome == FunctionalTestOutcome.PASSED })
                .put("notTestedChecks", snapshot.checks.count { it.outcome == FunctionalTestOutcome.NOT_TESTED })
                .put("totalChecks", snapshot.checks.size)
                .put("adapter", evidenceContext.adapterName)
                .put("transport", evidenceContext.transport)
                .put("connectionGeneration", evidenceContext.connectionGeneration)
                .put("completedWithoutError", snapshot.error == null)
                .put("warning", when {
                    snapshot.legacyTarget != null -> "Functional vehicle-wide scope; silent ECUs may be affected. No automatic retry or whole-vehicle coverage claim."
                    snapshot.clearCampaign -> "Mode 04 ACK is not evidence of all faults being absent. Permanent DTCs are observed only. Do not retry uncertain commands automatically."
                    snapshot.evapCampaign -> "TEMPORARY_MODE08_ACTUATION_REQUEST: an EVAP component may be actuated; acknowledgment is not leak-test or monitor completion. No calibration write or persistent setting change is performed by this recipe. Do not retry uncertain commands automatically."
                    else -> "NOT_TESTED is not a PASS. No write or actuation was tested."
                })
            val checks = JSONArray()
            snapshot.checks.forEach { check ->
                checks.put(
                    JSONObject()
                        .put("key", check.key)
                        .put("group", check.group)
                        .put("outcome", check.outcome.name)
                        .put("label", check.labelEn)
                        .put("detail", check.detailEn)
                )
            }
            json.put("checks", checks)
            json.put("rawObdExchanges", JSONArray(snapshot.rawObdExchanges))
            snapshot.liveReport?.let { json.put("live",J1979LiveEvidenceJson.encode(it)) }
            snapshot.networkReport?.let { json.put("network",J1979NetworkEvidenceJson.encode(it)) }
            snapshot.nativeUsbEvidence?.let { json.put("nativeUsb", JSONObject(it)) }
            snapshot.legacyRead?.let { json.put("legacyRead", LegacyReadEvidenceJson.encode(it)) }
            json.put("error", snapshot.error ?: JSONObject.NULL)
            snapshot.doIpTarget?.let { target ->
                json.put("doIp", JSONObject().put("host", target.host).put("tester", target.tester)
                    .put("ecu", target.ecu).put("tls", target.tls)
                    .put("physicalVehicleDeclaredByOperator", target.physicalVehicleConfirmed)
                    .put("expectedVin", target.vin))
            }
            snapshot.obdScan?.let { json.put("obdScan", JSONObject(ObdScanJsonExport.encode(it, System.currentTimeMillis()))) }
            snapshot.legacyDiscovery?.let { discovery ->
                json.put("legacySourceDiscovery",JSONObject()
                    .put("selectedProtocol",discovery.protocol)
                    .put("observedProtocol",discovery.observedProtocol ?: JSONObject.NULL)
                    .put("rawResponse",discovery.rawResponse)
                    .put("rawProtocolResponse",discovery.rawProtocolResponse)
                    .put("wholeVehicleCoverageVerified",false)
                    .put("error",discovery.error ?: JSONObject.NULL)
                    .put("verifiedSources",JSONArray(discovery.verifiedSources))
                    .put("sources",JSONArray(discovery.sources.map {
                        JSONObject().put("source",it.source).put("status",it.status)
                            .put("supportedPidBitmap",it.supportedPidBitmap ?: JSONObject.NULL)
                            .put("rawFrames",JSONArray(it.rawFrames))
                    })))
            }
            if (snapshot.evapCampaign) {
                json.put("monitorCompletionVerified", false)
                    .put("commandSemantics", "TEMPORARY_MODE08_ACTUATION_REQUEST")
                    .put("calibrationWritePerformed", false)
                    .put("persistentSettingChangePerformed", false)
                json.put("evap", snapshot.evapResult?.let { result ->
                    JSONObject().put("outcome", result.outcome).put("commandAttempted", result.attempted)
                        .put("reason", result.reason ?: JSONObject.NULL)
                        .put("elmProtocol", result.protocol).put("requestCanId", result.requestCanId)
                        .put("responseCanId", result.responseCanId)
                        .put("exchanges", JSONArray(result.exchanges.map { exchange ->
                            JSONObject().put("requestHex", exchange.requestHex)
                                .put("responseHex", exchange.responseHex ?: JSONObject.NULL)
                        }))
                } ?: JSONObject.NULL)
            }
            if (snapshot.clearCampaign) {
                json.put("clear",snapshot.clearResult?.let(CanClearEvidenceJson::encode)?:JSONObject.NULL)
                    .put("clearBaseline",snapshot.clearBaseline?.let(CanClearEvidenceJson::encode)?:JSONObject.NULL)
            }
            snapshot.legacyTarget?.let { target ->
                json.put("legacyMutation",snapshot.legacyResult?.let(LegacyMutationEvidenceJson::encode) ?: JSONObject.NULL)
                    .put("legacyBaseline",snapshot.legacyBaseline?.let(LegacyMutationEvidenceJson::encode) ?: JSONObject.NULL)
                    .put("legacyOperation",if (target.clear) "CLEAR" else "EVAP_PREPARATION")
                    .put("legacyEngineSource","%02X".format(java.util.Locale.ROOT,target.engineSource))
                    .put("legacyDocumentedSources",JSONArray(target.sources.map { "%02X".format(java.util.Locale.ROOT,it) }))
                    .put("legacyProtocol",target.protocol).put("wholeVehicleCoverageVerified",false)
            }
            val exportName = if (snapshot.livePlan != null)
                "CamaroDiag_SAE-J1979_${if(snapshot.livePlan.target.legacy)"LEGACY_" else ""}LIVE_${snapshot.startedAtMillis}.json"
                else if (snapshot.nativeUsbEvidence != null)
                "CamaroDiag_SAE-J1979_NATIVE_USB_" + snapshot.startedAtMillis + ".json"
                else if (snapshot.legacyRead != null)
                "CamaroDiag_SAE-J1979_LEGACY_${snapshot.legacyRead.target.protocol}_${snapshot.legacyRead.target.sourceHex}_${snapshot.startedAtMillis}.json"
                else if (snapshot.legacyTarget != null)
                "CamaroDiag_SAE-J1979_LEGACY_${snapshot.legacyTarget.protocol}_${if (snapshot.legacyTarget.clear) "CLEAR" else "EVAP"}_${snapshot.startedAtMillis}.json"
                else if (snapshot.clearCampaign) "CamaroDiag_SAE-J1979_CLEAR_${snapshot.startedAtMillis}.json"
                else if (snapshot.evapCampaign) "CamaroDiag_SAE-J1979_EVAP_${snapshot.startedAtMillis}.json"
                else snapshot.protocol?.let { "CamaroDiag_protocol_${it.id}_${snapshot.startedAtMillis}.json" } ?: fileName
            fun currentExport() = isCurrentAccountGeneration(sessionGeneration) &&
                authenticatedAccountUid == accountUid && confirmFunctionalTestOwner(accountUid) &&
                _functionalTestState.value === snapshot
            try {
                check(currentExport())
                val bytes=json.toString(2).toByteArray(Charsets.UTF_8)
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), exportName, "application/json",
                    category = CamaroDiagExportStorage.Category.TESTS,
                    beforePublish = { check(currentExport()) },
                    verifyStaged = { input -> PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes) }
                ) { it.write(bytes) }
                if (currentExport()) {
                    _connectionMessage.value = localizedContext.getString(R.string.export_folder_success) + "\n" + savedPath
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (currentExport()) {
                    _connectionMessage.value = localizedContext.getString(R.string.export_folder_failed)
                }
            }
        }
    
        }
    }

    fun projectFunctionalCatalogue(catalogue: Uri, reference: Uri, report: Uri, referencePin: String,
                                   confirmedConnection: Long, confirmedVehicle: VehicleProfile, projection:Uri?=null, csv:Boolean=false) {
        return with(this@FunctionalTestsViewModel.host) {
        val account = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        if (functionalCatalogueJob?.isActive == true || _functionalTestState.value.running ||
            confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value) return
        val input = J1979CatalogueFiles.Inputs(catalogue, reference, report, referencePin)
        if (projection!=null&&(projection.scheme!="content"||projection in setOf(catalogue,reference,report)))return
        if (runCatching { input.validate() }.isFailure ||
            !J1979CatalogueProjection.validVin(confirmedVehicle.vin)) return
        fun current() = isCurrentAccountGeneration(generation) && authenticatedAccountUid == account &&
            currentLicenseLevel == LicenseLevel.OWNER && confirmedConnection == connectionAttemptGeneration &&
            confirmedVehicle == _vehicle.value && !_functionalTestState.value.running
        functionalCatalogueJob = viewModelScope.launch {
            if (!confirmFunctionalTestOwner(account) || !current()) return@launch
            _connectionMessage.value = localizedContext.getString(R.string.j1979_catalogue_working)
            try {
                val path = withContext(Dispatchers.IO) {
                    val context = getApplication<Application>()
                    val resolver = context.contentResolver
                    val job = currentCoroutineContext()[Job]
                    fun requireCurrent() {
                        check(job?.isActive == true && current())
                    }
                    val prepared = if(projection==null)
                        J1979CatalogueFiles.prepare(resolver,input,confirmedVehicle.vin,::requireCurrent,csv)
                    else J1979CatalogueFiles.prepareVerification(resolver,input,projection,confirmedVehicle.vin,::requireCurrent,csv)
                    requireCurrent()
                    CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_CATALOGUE_" + (if(projection==null)"" else "VERIFICATION_")+
                            System.currentTimeMillis() + (if(csv&&projection==null)".csv" else ".json"),
                        if(csv&&projection==null)"text/csv" else "application/json", category = CamaroDiagExportStorage.Category.TESTS,
                        beforePublish = {
                            requireCurrent()
                            if(projection==null)J1979CatalogueFiles.revalidate(resolver,input,prepared.result,::requireCurrent)
                            else J1979CatalogueFiles.revalidateVerification(resolver,input,projection,prepared.result,
                                requireNotNull(prepared.candidateSha),::requireCurrent)
                        },verifyStaged={ stream ->
                            PhysicalRecoveryEvidenceJson.requireExactJson(stream,prepared.bytes)
                        }) {
                        it.write(prepared.bytes)
                    }
                }
                if (current()) _connectionMessage.value = localizedContext.getString(R.string.export_folder_success) + "\n" + path
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _connectionMessage.value = localizedContext.getString(R.string.j1979_catalogue_rejected)
            }
        }
    
        }
    }

    fun inspectFunctionalNativeLivePrefix(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) = with(this@FunctionalTestsViewModel.host) { inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,false) }

    fun inspectFunctionalNativeMaintenance(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) = with(this@FunctionalTestsViewModel.host) { inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,true) }

    fun inspectFunctionalNativeMaintenancePrefix(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) = with(this@FunctionalTestsViewModel.host) { inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,true,true) }

    fun verifyFunctionalNativeFreezePrefix(capture: Uri,report: Uri,
                                           confirmedConnection: Long,confirmedVehicle: VehicleProfile) {
        return with(this@FunctionalTestsViewModel.host) {
        val account=authenticatedAccountUid ?: return
        val generation=accountSessionGeneration
        if(capture.scheme!="content"||report.scheme!="content"||capture==report||
            functionalCatalogueJob?.isActive==true||_functionalTestState.value.running||
            confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            !J1979CatalogueProjection.validVin(confirmedVehicle.vin))return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&!_functionalTestState.value.running
        functionalCatalogueJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            _connectionMessage.value=localizedContext.getString(R.string.j1979_catalogue_working)
            try {
                val path=withContext(Dispatchers.IO) {
                    val context=getApplication<Application>()
                    val resolver=context.contentResolver
                    val job=currentCoroutineContext()[Job]
                    fun requireCurrent(){check(job?.isActive==true&&current())}
                    val prepared=J1979NativePrefixFiles.prepareFreezeVerification(
                        resolver,capture,report,confirmedVehicle.vin,::requireCurrent)
                    requireCurrent()
                    CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_FREEZE_PREFIX_VERIFICATION_"+
                            System.currentTimeMillis()+".json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={
                            requireCurrent()
                            J1979NativePrefixFiles.revalidateFreezeVerification(resolver,
                                capture,report,prepared.captureSha,prepared.reportSha,::requireCurrent)
                        },verifyStaged={
                            input -> PhysicalRecoveryEvidenceJson.requireExactJson(input,prepared.bytes)
                        }) { stream -> stream.write(prepared.bytes) }
                }
                if(current())_connectionMessage.value=localizedContext.getString(
                    R.string.j1979_freeze_prefix_verify_saved)+"\n"+path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){
                if(current())_connectionMessage.value=localizedContext.getString(
                    R.string.j1979_freeze_prefix_verify_rejected)
            }
        }
    
        }
    }

    fun compareFunctionalNativeScalar(requested:List<Uri>,tx:Int,rx:Int,extended:Boolean,
        confirmedConnection:Long,confirmedVehicle:VehicleProfile,candidate:Uri?=null) {
        return with(this@FunctionalTestsViewModel.host) {
        val captures=requested.toList()
        val account=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        if(!J1979ScalarComparisonFiles.validCount(captures.size)||captures.distinct().size!=captures.size||captures.any { it.scheme!="content" }||
            (candidate!=null&&(candidate.scheme!="content"||candidate in captures))||
            !com.camarodiag.connectors.J1979ScalarComparison.validPair(tx,rx,extended)||
            functionalCatalogueJob?.isActive==true||_functionalTestState.value.running||
            confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            !J1979CatalogueProjection.validVin(confirmedVehicle.vin))return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&!_functionalTestState.value.running
        functionalCatalogueJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            _connectionMessage.value=localizedContext.getString(R.string.j1979_catalogue_working)
            try {
                val (path,complete)=withContext(Dispatchers.IO) {
                    val context=getApplication<Application>()
                    val job=currentCoroutineContext()[Job]
                    fun requireCurrent(){check(job?.isActive==true&&current())}
                    val prepared=J1979ScalarComparisonFiles.prepare(context.contentResolver,captures,
                        confirmedVehicle.vin,tx,rx,extended,::requireCurrent,candidate)
                    val saved=CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_CL1_"+(if(candidate==null)"COMPARISON_" else "COMPARISON_PROOF_")+System.currentTimeMillis()+".json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={
                            requireCurrent()
                            J1979ScalarComparisonFiles.revalidate(context.contentResolver,captures,prepared.hashes,::requireCurrent,candidate,prepared.candidateHash)
                        },verifyStaged={input->PhysicalRecoveryEvidenceJson.requireExactJson(input,prepared.bytes)}) {
                        stream->stream.write(prepared.bytes)
                    }
                    saved to prepared.complete
                }
                if(current())_connectionMessage.value=localizedContext.getString(
                    if(candidate!=null) { if(complete)R.string.j1979_compare_cl1_verified else R.string.j1979_compare_cl1_verified_partial }
                    else if(complete)R.string.j1979_compare_cl1_saved else R.string.j1979_compare_cl1_partial)+"\n"+path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){if(current())_connectionMessage.value=localizedContext.getString(R.string.j1979_compare_cl1_rejected)}
        }
    
        }
    }

    fun verifyFunctionalNativeScalar(capture: Uri,report: Uri,
                                           confirmedConnection: Long,confirmedVehicle: VehicleProfile,raw:Boolean=false,csv:Boolean=false) = with(this@FunctionalTestsViewModel.host) { verifyFunctionalNativeEvidence(capture,report,confirmedConnection,confirmedVehicle,raw,false,false,csv) }

    fun verifyFunctionalNativeMaintenance(capture:Uri,report:Uri,confirmedConnection:Long,
        confirmedVehicle:VehicleProfile,prefix:Boolean) = with(this@FunctionalTestsViewModel.host) { verifyFunctionalNativeEvidence(capture,report,confirmedConnection,confirmedVehicle,false,true,prefix) }

    fun verifyFunctionalNativeLivePrefix(capture:Uri,report:Uri,confirmedConnection:Long,confirmedVehicle:VehicleProfile,prefix:Boolean=true) = with(this@FunctionalTestsViewModel.host) { verifyFunctionalNativeEvidence(capture,report,confirmedConnection,confirmedVehicle,false,false,false,livePrefix=prefix,liveComplete=!prefix) }

    internal fun verifyFunctionalNativeEvidence(capture:Uri,report:Uri,confirmedConnection:Long,
        confirmedVehicle:VehicleProfile,raw:Boolean,maintenance:Boolean,prefix:Boolean,csv:Boolean=false,livePrefix:Boolean=false,liveComplete:Boolean=false) {
        return with(this@FunctionalTestsViewModel.host) {
        val liveReport=livePrefix||liveComplete
        require(!(livePrefix&&liveComplete)&&!(csv&&(raw||maintenance||liveReport))&&!(liveReport&&(raw||maintenance||prefix)))
        val account=authenticatedAccountUid ?: return
        val generation=accountSessionGeneration
        if(capture.scheme!="content"||report.scheme!="content"||capture==report||
            functionalCatalogueJob?.isActive==true||_functionalTestState.value.running||
            confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            !J1979CatalogueProjection.validVin(confirmedVehicle.vin))return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&!_functionalTestState.value.running
        functionalCatalogueJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            _connectionMessage.value=localizedContext.getString(R.string.j1979_catalogue_working)
            try {
                val (path,outcome)=withContext(Dispatchers.IO) {
                    val context=getApplication<Application>()
                    val resolver=context.contentResolver
                    val job=currentCoroutineContext()[Job]
                    fun requireCurrent(){check(job?.isActive==true&&current())}
                    val prepared=if(liveReport)J1979NativePrefixFiles.prepareLiveVerification(
                        resolver,capture,report,confirmedVehicle.vin,::requireCurrent,livePrefix)
                    else if(maintenance)J1979NativePrefixFiles.prepareMaintenanceVerification(
                        resolver,capture,report,confirmedVehicle.vin,::requireCurrent,prefix)
                    else J1979NativePrefixFiles.prepareScalarVerification(
                        resolver,capture,report,confirmedVehicle.vin,::requireCurrent,raw,csv)
                    requireCurrent()
                    val saved=CamaroDiagExportStorage.write(context,
                        (if(livePrefix)"CamaroDiag_SAE-J1979_CL1_PREFIX_VERIFICATION_" else if(liveComplete)"CamaroDiag_SAE-J1979_CL1_REPORT_VERIFICATION_" else if(maintenance) {
                            if(prefix)"CamaroDiag_SAE-J1979_CM1_PREFIX_VERIFICATION_" else "CamaroDiag_SAE-J1979_CM1_VERIFICATION_"
                        } else if(raw)"CamaroDiag_SAE-J1979_CL1_RAW_CSV_VERIFICATION_" else if(csv)"CamaroDiag_SAE-J1979_CL1_SCALAR_CSV_VERIFICATION_" else "CamaroDiag_SAE-J1979_CL1_SCALAR_VERIFICATION_")+
                            System.currentTimeMillis()+".json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={
                            requireCurrent()
                            if(liveReport)J1979NativePrefixFiles.revalidateLiveVerification(resolver,
                                capture,report,prepared.captureSha,prepared.reportSha,::requireCurrent)
                            else if(maintenance)J1979NativePrefixFiles.revalidateMaintenanceVerification(resolver,
                                capture,report,prepared.captureSha,prepared.reportSha,::requireCurrent)
                            else J1979NativePrefixFiles.revalidateScalarVerification(resolver,
                                capture,report,prepared.captureSha,prepared.reportSha,::requireCurrent,raw,csv)
                        },verifyStaged={
                            input -> PhysicalRecoveryEvidenceJson.requireExactJson(input,prepared.bytes)
                        }) { stream -> stream.write(prepared.bytes) }
                    saved to Triple(prepared.consistent,prepared.hostVerified,prepared.originalTerminalCompleted)
                }
                val (consistent,hostVerified,originalCompleted)=outcome
                if(current())_connectionMessage.value=localizedContext.getString(
                    if(livePrefix)R.string.j1979_live_prefix_verify_saved else if(liveComplete) {
                        if(hostVerified==true)R.string.j1979_live_complete_verify_saved
                        else if(originalCompleted==true)R.string.j1979_live_complete_verify_host_failed_terminal_ok
                        else R.string.j1979_live_complete_verify_host_failed
                    } else if(maintenance)R.string.j1979_cm1_verify_saved else if(raw) {
                        if(consistent)R.string.j1979_raw_csv_verify_saved else R.string.j1979_raw_csv_verify_mismatch
                    } else R.string.j1979_scalar_verify_saved)+"\n"+path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){
                if(current())_connectionMessage.value=localizedContext.getString(
                    if(livePrefix)R.string.j1979_live_prefix_verify_rejected else if(liveComplete)R.string.j1979_live_complete_verify_rejected else if(maintenance)R.string.j1979_cm1_verify_rejected else if(raw)R.string.j1979_raw_csv_verify_rejected else R.string.j1979_scalar_verify_rejected)
            }
        }
    
        }
    }

    fun inspectFunctionalNativeFreezePrefix(source: Uri,confirmedConnection: Long,
                                            confirmedVehicle: VehicleProfile) = with(this@FunctionalTestsViewModel.host) { inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,false,false,true) }

    fun inspectFunctionalNativeLiveComplete(source:Uri,confirmedConnection:Long,confirmedVehicle:VehicleProfile) = with(this@FunctionalTestsViewModel.host) { inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,false,liveComplete=true) }

    internal fun inspectFunctionalNativeFile(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile,
                                            maintenance: Boolean,interrupted:Boolean=false,freeze:Boolean=false,liveComplete:Boolean=false) {
        return with(this@FunctionalTestsViewModel.host) {
        val account=authenticatedAccountUid ?: return
        val generation=accountSessionGeneration
        if(source.scheme!="content" || functionalCatalogueJob?.isActive==true || _functionalTestState.value.running ||
            confirmedConnection!=connectionAttemptGeneration || confirmedVehicle!=_vehicle.value ||
            !J1979CatalogueProjection.validVin(confirmedVehicle.vin))return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&confirmedConnection==connectionAttemptGeneration&&
            confirmedVehicle==_vehicle.value&&!_functionalTestState.value.running
        functionalCatalogueJob=viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            _connectionMessage.value=localizedContext.getString(R.string.j1979_catalogue_working)
            try {
                val (path,progress)=withContext(Dispatchers.IO) {
                    val context=getApplication<Application>()
                    val resolver=context.contentResolver
                    val job=currentCoroutineContext()[Job]
                    fun requireCurrent(){check(job?.isActive==true&&current())}
                    val prepared=when {
                        freeze -> J1979NativePrefixFiles.prepareFreeze(resolver,source,confirmedVehicle.vin,::requireCurrent)
                        maintenance -> J1979NativePrefixFiles.prepareMaintenance(resolver,source,confirmedVehicle.vin,::requireCurrent,interrupted)
                        else -> J1979NativePrefixFiles.prepare(resolver,source,confirmedVehicle.vin,::requireCurrent,!liveComplete)
                    }
                    val outputPath=CamaroDiagExportStorage.write(context,
                        "CamaroDiag_SAE-J1979_NATIVE_"+(if(liveComplete) "LIVE_REPORT_" else if(freeze) "FREEZE_PREFIX_" else if(interrupted) "MAINTENANCE_PREFIX_" else if(maintenance) "MAINTENANCE_" else "PREFIX_")+System.currentTimeMillis()+".json",
                        "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                        beforePublish={
                            requireCurrent()
                            check(J1979NativePrefixFiles.digest(resolver,source,::requireCurrent,
                                if(maintenance) com.camarodiag.connectors.J1979MaintenanceJournal.MAX_JOURNAL
                                else if(freeze) com.camarodiag.connectors.J1979FreezeUsbCapture.MAX_CAPTURE.toInt()
                                else com.camarodiag.connectors.J1979LiveNativeReplay.MAX_CAPTURE)==prepared.sha256)
                        },verifyStaged={input -> PhysicalRecoveryEvidenceJson.requireExactJson(input,prepared.bytes)}) {
                        it.write(prepared.bytes)
                    }
                    val summary=if(freeze) {
                        val frames=J1979CatalogueJson.array(prepared.document["observed_frame_progress"],0,8)
                        val observations=prepared.document["complete_observations"] as Int
                        val ignored=prepared.document["discarded_tail_bytes"] as Int
                        localizedContext.getString(R.string.j1979_freeze_prefix_summary,frames.size,observations,ignored)
                    } else null
                    outputPath to summary
                }
                if(current()) {
                    _connectionMessage.value=localizedContext.getString(
                        if(liveComplete) R.string.j1979_live_complete_inspect_saved else if(freeze) R.string.j1979_freeze_prefix_saved
                        else if(maintenance) R.string.j1979_native_maintenance_saved
                        else R.string.j1979_native_prefix_saved)+"\n"+path+
                        (progress?.let { "\n"+it } ?: "")
                }
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){
                if(current())_connectionMessage.value=localizedContext.getString(
                    if(liveComplete) R.string.j1979_live_complete_verify_rejected else if(freeze) R.string.j1979_freeze_prefix_rejected
                    else if(maintenance) R.string.j1979_native_maintenance_rejected
                    else R.string.j1979_native_prefix_rejected)
            }
        }
    
        }
    }

    fun exportFunctionalNativeScalar(csv:Boolean) {
        return with(this@FunctionalTestsViewModel.host) {
        val account=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val snapshot=_functionalTestState.value
        val evidence=snapshot.nativeLiveEvidence?:return
        if(snapshot.running||!snapshot.canExport||!evidence.captureIntegrityVerified)return
        val sourceDigest=evidence.sha256?:return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&_functionalTestState.value===snapshot
        viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            try {
                val bytes=withContext(Dispatchers.IO) {
                    check(current())
                    val replay=com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.verifiedReplay(evidence)
                    val projection=com.camarodiag.connectors.J1979LiveScalarProjection.project(replay,evidence.target.channel.vehicle)
                    check(current())
                    if(csv) com.camarodiag.connectors.J1979LiveScalarProjection.csv(projection,sourceDigest)
                    else JSONObject(projection.report()).apply {
                        put("capture_sha256",sourceDigest)
                        put("expected_vin_independently_supplied",true)
                    }.toString(2).toByteArray(Charsets.UTF_8)
                }
                val extension=if(csv)"csv" else "json"
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_SAE-J1979_CL1_SCALAR_"+snapshot.startedAtMillis+"."+extension,
                    if(csv)"text/csv" else "application/json",category=CamaroDiagExportStorage.Category.TESTS,
                    beforePublish={
                        check(current()&&com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.digest(evidence.capture)==sourceDigest)
                    },verifyStaged={input ->
                        val read=input.readBytes()
                        check(read.contentEquals(bytes))
                    }){it.write(bytes)}
                if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+"\n"+path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)}
        }
    
        }
    }

    fun exportFunctionalNativeLiveCsv() {
        return with(this@FunctionalTestsViewModel.host) {
        val account=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val snapshot=_functionalTestState.value
        val evidence=snapshot.nativeLiveEvidence?:return
        if(snapshot.running||!snapshot.canExport||!evidence.captureIntegrityVerified)return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&_functionalTestState.value===snapshot
        viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            try {
                val bytes=withContext(Dispatchers.IO) {
                    check(current())
                    val replay=com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.verifiedReplay(evidence)
                    val output=J1979NativeLiveCsv.encode(replay)
                    check(current())
                    output
                }
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_SAE-J1979_NATIVE_LIVE_${snapshot.startedAtMillis}.csv","text/csv",
                    category=CamaroDiagExportStorage.Category.TESTS,beforePublish={
                        check(current() && com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.digest(evidence.capture)==evidence.sha256)
                    }){it.write(bytes)}
                if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+"\n"+path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)}
        }
    
        }
    }

    fun exportFunctionalLiveCsv() {
        return with(this@FunctionalTestsViewModel.host) {
        if(_functionalTestState.value.nativeLiveEvidence!=null) {
            exportFunctionalNativeLiveCsv()
            return
        }
        val account=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val snapshot=_functionalTestState.value
        val report=snapshot.liveReport?:return
        if(snapshot.running||!snapshot.canExport)return
        fun current()=isCurrentAccountGeneration(generation)&&authenticatedAccountUid==account&&
            currentLicenseLevel==LicenseLevel.OWNER&&_functionalTestState.value===snapshot
        viewModelScope.launch {
            if(!confirmFunctionalTestOwner(account)||!current())return@launch
            try {
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_SAE-J1979_LIVE_${snapshot.startedAtMillis}.csv","text/csv",
                    category=CamaroDiagExportStorage.Category.TESTS,beforePublish={check(current())}){
                    it.write(J1979LiveEvidenceJson.csv(report).toByteArray(Charsets.UTF_8))
                }
                if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_success)+"\n"+path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){if(current())_connectionMessage.value=localizedContext.getString(R.string.export_folder_failed)}
        }
    
        }
    }
}
