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

data class SavedObdConnectionProfile(
    val transport: String,
    val adapterName: String,
    val endpoint: String
)

data class SavedVehicleProfile(
    val id: String,
    val name: String,
    val vehicle: VehicleProfile,
    val requiresReview: Boolean = false
)

/** Identity-verified samples; completion describes the run, not sample validity. */
data class DoIpMonitorReport(val vin: String, val gateway: Int, val tester: Int, val ecu: Int,
    val did: Int, val tls: Boolean, val completedAtUtcMillis: Long,
    val samples: List<DoIpMonitorRow>, val obdOnUds: Boolean = false,
    val complete: Boolean = true, val requestedSamples: Int = samples.size) {
    fun appendVerified(row: DoIpMonitorRow, observedVin: String, observedGateway: Int,
        nowMillis: Long): DoIpMonitorReport {
        require(!complete && vin == observedVin && gateway == observedGateway)
        require(row.index == samples.size + 1 && row.index <= requestedSamples)
        require(samples.lastOrNull()?.let { row.elapsedMs >= it.elapsedMs } != false)
        return copy(samples = samples + row, completedAtUtcMillis = nowMillis)
    }
}
data class DoIpMonitorValue(val did: Int, val payloadHex: String)
data class DoIpMonitorRow(val index: Int, val elapsedMs: Long, val payloadHex: String,
    val values: List<DoIpMonitorValue> = emptyList())

class MainViewModel(application: Application) : AndroidViewModel(application) {

    internal val settingsPreferences = application.getSharedPreferences("camarodiag_settings", Context.MODE_PRIVATE)
    internal val obdManager = BluetoothObdManager(application)
    // Initialize the console owner before init starts any session observers.
    private val canConsoleViewModel = CanConsoleViewModel(application.cacheDir, this)
    internal val calibrationViewModel = CalibrationViewModel(application.noBackupFilesDir, this)
    @Volatile internal var authenticatedAccountUid: String? = FirebaseAuth.getInstance().currentUser?.uid
    @Volatile private var accessSnapshot = AccountAccessSnapshot()

    internal fun currentAccess(): AccountAccessSnapshot =
        accessSnapshot.forAccount(authenticatedAccountUid, FirebaseAuth.getInstance().currentUser?.uid)

    private val ownerObdSimulator = OwnerObdSimulator()
    internal val ownerObdSimulatorState = ownerObdSimulator.state
    internal fun startOwnerObdSimulator(diesel:Boolean,mode:OwnerSimTransportMode=OwnerSimTransportMode.LOOPBACK,
        interfaceProfile:OwnerSimInterface=OwnerSimInterface.ELM327,bus:OwnerSimBus=OwnerSimBus.AUTO):Boolean{
        if(!interfaceProfile.permits(mode,bus))return false
        val uid=authenticatedAccountUid ?: return false
        val generation=accountSessionGeneration
        if(!confirmFunctionalTestOwner(uid))return false
        val app=getApplication<Application>()
        val transport=when(mode){
            OwnerSimTransportMode.LOOPBACK->OwnerSimTcpTransport.loopback()
            OwnerSimTransportMode.WIFI->OwnerObdAndroidTransport.wifi(app)
            OwnerSimTransportMode.BLUETOOTH->OwnerObdAndroidTransport.bluetooth(app)
        }?:return false
        return OwnerObdServiceGate.request(app,ownerObdSimulator,diesel,transport,interfaceProfile,bus){
            isCurrentAccountGeneration(generation)&&confirmFunctionalTestOwner(uid)
        }
    }
    internal fun updateOwnerSimulatorParameters(parameters:OwnerSimParameters):Boolean{
        val uid=authenticatedAccountUid ?: return false
        val generation=accountSessionGeneration
        return ownerObdSimulator.updateParameters(parameters){
            isCurrentAccountGeneration(generation)&&confirmFunctionalTestOwner(uid)
        }
    }
    internal fun stopOwnerObdSimulator(){OwnerObdServiceGate.cancel(ownerObdSimulator,clear=false)}
    internal fun ownerObdSimulatorCapture():String? =
        ownerObdSimulator.exportText{currentAccess().permitsOwnerTests()&&
            ownerObdSimulator.state.value.captureChars<=64*1024}
    internal data class OwnerSimulatorExportTicket(val uid:String,val accountGeneration:Long,val captureId:String)
    internal fun prepareOwnerSimulatorExport():OwnerSimulatorExportTicket?{
        val uid=authenticatedAccountUid ?: return null
        val s=ownerObdSimulator.state.value
        val id=s.captureId ?: return null
        if(!confirmFunctionalTestOwner(uid)||s.active||s.recordCount==0)return null
        return OwnerSimulatorExportTicket(uid,accountSessionGeneration,id)
    }
    internal suspend fun saveOwnerSimulatorExport(ticket:OwnerSimulatorExportTicket,uri:Uri):Boolean =
        withContext(Dispatchers.IO){
            fun allowed():Boolean =
                canResumeExport(ticket.accountGeneration,ticket.uid)&&confirmFunctionalTestOwner(ticket.uid)&&
                    !ownerObdSimulator.state.value.active&&ownerObdSimulator.state.value.captureId==ticket.captureId
            if(uri.scheme!="content"||!allowed())return@withContext false
            val data=ownerObdSimulator.exportText(ticket.captureId,::allowed)?.toByteArray(Charsets.UTF_8)
                ?:return@withContext false
            try{
                if(!allowed())return@withContext false
                val resolver=getApplication<Application>().contentResolver
                val output=resolver.openOutputStream(uri,"wt") ?: return@withContext false
                output.use{
                    var offset=0
                    while(offset<data.size){
                        currentCoroutineContext().ensureActive()
                        if(!allowed())return@withContext false
                        val n=minOf(64*1024,data.size-offset)
                        it.write(data,offset,n);offset+=n
                    }
                    it.flush()
                }
                allowed()
            }catch(e:CancellationException){throw e}
            catch(_:Exception){false}
        }

    internal val currentLicenseLevel: LicenseLevel get() = currentAccess().level
    internal val currentSimulationProfile get() = currentAccess().profile

    /**
     * Only CamaroAuthGate supplies this tier, from a signed Firebase token
     * and, for paying customers, a freshly fetched SERVER Firestore document.
     * Device-side checks are defense in depth; the backend enforces billing.
     */
    fun setLicenseLevel(level: LicenseLevel, accountUid: String?,
        simulation: com.camarodiag.gen5.auth.AccountSimulationProfile =
            com.camarodiag.gen5.auth.AccountSimulationProfile.REAL,
        confirmed: Boolean? = true) {
        val next = AccountAccessSnapshot.fromGate(accountUid, level, simulation, confirmed)
            .forAccount(authenticatedAccountUid, FirebaseAuth.getInstance().currentUser?.uid)
        val previous = accessSnapshot
        if (previous == next) return
        accessSnapshot = next
        if (!next.permitsOwnerTests()) OwnerObdServiceGate.cancel(ownerObdSimulator,clear=true)
        if (previous.level == next.level && previous.profile == next.profile && previous.uid == next.uid) return
        if (previous.permitsOwnerTests() && !next.permitsOwnerTests()) {
            functionalTestGeneration++
            functionalTestJob?.cancel()
            functionalCatalogueJob?.cancel()
            _functionalTestState.value = FunctionalTestState()
        }
        if (!next.permitsPremium(LicenseRolloutConfig.ENABLED)) {
            invalidateEnhancedUdsReads()
            calibrationViewModel.invalidateGmlanIdentity()
            calibrationViewModel.invalidateMemoryCapture()
            calibrationViewModel.invalidateCalibrationIdentity()
            invalidateFuelHistoryForConnectionChange()
            calibrationViewModel.invalidateFlexFuelArchive()
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isGmlanReading = false, gmlanIdentity = null, flexFuelVatRead = null, flexFuelVatReadFailed = false, gmlanIdentityFailed = false,
                isReading = false, isJ2534MemoryCapturing = false, fuelIdentityCurrent = null, fuelIdentityBaseline = null,
                fuelOsIdentityCurrent = null, fuelOsIdentityBaseline = null
            )
            if (_liveRecordingState.value.isRecording) stopLiveRecording()
            discardCanMonitor()
            detachCanRequest()
        } else if (previous.profile != next.profile) {
            // A preview change is a new permission context even when both
            // profiles admit Premium reads. Stop older diagnostic work.
            invalidateEnhancedUdsReads()
            _mileageReport.value=null
        }
    }

    internal fun hasPremiumLicense(): Boolean =
        currentAccess().permitsPremium(LicenseRolloutConfig.ENABLED)

    internal fun requirePremiumLicense(): Boolean {
        if (hasPremiumLicense()) return true
        val access = currentAccess()
        val status = com.camarodiag.gen5.auth.LicensePresentationPolicy.resolve(
            access.level, access.confirmed)
        val message = when (status) {
            com.camarodiag.gen5.auth.LicensePresentation.CHECKING -> R.string.license_status_checking
            com.camarodiag.gen5.auth.LicensePresentation.UNAVAILABLE -> R.string.license_status_unavailable
            else -> R.string.license_required_for_feature
        }
        _connectionMessage.value = localizedContext.getString(message)
        return false
    }

    internal fun hasMatchingPhysicalCamaro(): Boolean =
        !obdManager.isDemoMode && !obdManager.isSimulationActive &&
            VehicleVinMatcher.admitsCamaroSpecificRead(_vehicle.value.vin, _observedStandardVin.value)

    internal fun requireMatchingPhysicalCamaro(): Boolean {
        if (hasMatchingPhysicalCamaro()) return true
        _connectionMessage.value = localizedContext.getString(R.string.msg_gm_identity_required)
        return false
    }

    @Volatile internal var accountSessionGeneration: Long = 0L
    internal fun isCurrentAccountGeneration(started: Long): Boolean =
        started == accountSessionGeneration && authenticatedAccountUid != null

    /** A pending folder-picker action is valid only in the original login session. */
    internal fun exportAccountGeneration(): Long = accountSessionGeneration
    internal fun canResumeExport(started: Long, owner: String): Boolean =
        isCurrentAccountGeneration(started) && authenticatedAccountUid == owner &&
            FirebaseAuth.getInstance().currentUser?.uid == owner

    private val _activeAccountUid = MutableStateFlow(authenticatedAccountUid)
    val activeAccountUid: StateFlow<String?> = _activeAccountUid.asStateFlow()

    /**
     * Keep existing pre-authentication vehicles untouched in the legacy settings.
     * Each authenticated Firebase UID receives a distinct local garage. Old data
     * can only be imported through an explicit user action.
     */
    internal fun accountVehiclePreferences(
        ownerUid: String? = authenticatedAccountUid
    ): android.content.SharedPreferences = vehicleViewModel.accountVehiclePreferences(ownerUid)

    internal fun selectedVehiclePreference(): String? = vehicleViewModel.selectedVehiclePreference()


    /**
     * A login change must never leave an OBD operation running in the background,
     * including when the Firebase SDK revokes a previously valid session.
     */
    fun onAccountSessionChanged(accountUid: String?) {
        if (authenticatedAccountUid == accountUid) return
        authenticatedAccountUid = accountUid
        accessSnapshot = AccountAccessSnapshot()
        OwnerObdServiceGate.cancel(ownerObdSimulator,clear=true)
        accountSessionGeneration++
        calibrationViewModel.cancelTraceAnalysis()
        functionalTestGeneration++
        functionalTestJob?.cancel()
        functionalCatalogueJob?.cancel()
        // Keep the cancelled operation reserved until its transport cleanup finishes.
        _functionalTestState.value = FunctionalTestState()
        // A connection started under another Firebase account must never
        // complete after the garage and session ownership have changed.
        nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        // Retain the cancelled job until the next connection can join its
        // transport cleanup; clearing it would allow overlapping handshakes.
        connectionAttemptJob?.cancel()
        bluetoothDiscoveryJob?.cancel()
        _savedSessions.value = emptyList()
        _activeAccountUid.value = accountUid
        discardCanMonitor()
        detachCanRequest()
        _liveCanMonitorState.value = _liveCanMonitorState.value.copy(
            isCapturing = false,
            isSendingRequest = false
        )
        _isStreamingLive.value = false
        if (_liveRecordingState.value.isRecording) stopLiveRecording()
        recordedLiveSamples.clear()
        _liveRecordingState.value = LiveRecordingState()
        obdManager.disconnect()
        clearVehicleEvidence()
        _calibrationWorkspace.value = CalibrationWorkspaceState()
        calibrationViewModel.cancelFlexFuelArchive()
        _flexFuelArchive.value = FlexFuelArchiveState()
        _savedVehicles.value = loadSavedVehicleProfiles()
        _selectedSavedVehicleId.value = selectedVehiclePreference()
        _legacyVehicleImportAvailable.value = canImportLegacyVehicles()
        refreshLegacyImportAvailability()
        _vehicle.value = loadVehicleProfile()
        _lastConnectionProfile.value = loadLastConnectionProfile()
        _connectionMessage.value = null
        _connectionLossMessage.value = null
        _isObdScanning.value = false
    }

    /** Invoked only after Firebase confirms the remote account was deleted. */
    fun onAccountDeleted(deletedUid: String) {
        if (deletedUid.isBlank()) return
        val prefs = accountVehiclePreferences(deletedUid)
        prefs.edit { clear() }
        if (settingsPreferences.getString("legacy_vehicles_claimed_uid", null) == deletedUid) {
            settingsPreferences.edit {
                remove("saved_vehicle_profiles")
                remove("selected_vehicle_id")
                remove("vehicle_year")
                remove("vehicle_engine")
                remove("vehicle_transmission")
                remove("vehicle_market")
                remove("vehicle_vin")
                remove("last_connection_transport")
                remove("last_connection_adapter")
                remove("last_connection_endpoint")
                // Do not offer deleted pre-login records to another account.
                putString("legacy_vehicles_claimed_uid", "deleted")
            }
        }
        // Invalidate the active identity before scheduling the asynchronous
        // database purge: a deleted account must not keep an OBD session alive.
        if (authenticatedAccountUid == deletedUid) {
            onAccountSessionChanged(null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                sessionDao.deleteAllForOwner(deletedUid)
            } finally {
                try {
                    mileageHistoryStore.deleteOwner(deletedUid)
                } finally {
                    try {
                        flexFuelArchiveStore.deleteOwner(deletedUid)
                    } finally {
                        com.camarodiag.gen5.knowledge.PrivateKnowledgeStore(getApplication<Application>(), deletedUid).delete()
                    }
                }
            }
        }
    }

    @Volatile private var obdbCamaroSignalSet: ObdbCamaroSignalSet? = null
    internal fun resolveObdbSignalSet() = obdbCamaroSignalSet ?: ObdbCamaroSignalSet.load(getApplication<Application>()).also {
        obdbCamaroSignalSet = it
    }
    @Volatile private var camaroSignalCatalog: CamaroSignalCatalog? = null
    internal val sessionDao = DiagnosticDatabase.getInstance(application).sessionDao()

    private val _language = MutableStateFlow(
        AppLanguage.entries.firstOrNull { it.code == settingsPreferences.getString("language", null) }
            ?: AppLanguage.fromLocale(application.resources.configuration.locales[0])
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()
    internal val localizedContext: Context
        get() = getApplication<Application>().forAppLanguage(_language.value)
    // No saved manual override means follow the device language.
    private val _followSystemLanguage = MutableStateFlow(
        settingsPreferences.getString("language", null) == null
    )
    val followSystemLanguage: StateFlow<Boolean> = _followSystemLanguage.asStateFlow()

    private val _unitSystem = MutableStateFlow(
        runCatching { UnitSystem.valueOf(settingsPreferences.getString("unit_system", UnitSystem.METRIC.name)!!) }
            .getOrDefault(UnitSystem.METRIC)
    )
    val unitSystem: StateFlow<UnitSystem> = _unitSystem.asStateFlow()

    private val vehicleViewModel by lazy { VehicleViewModel(this) }
    internal val _vehicle get() = vehicleViewModel.mutableVehicle
    val vehicle: StateFlow<VehicleProfile> get() = vehicleViewModel.vehicle

    private val connectionViewModel = ConnectionViewModel(this)
    internal val _adapter get() = connectionViewModel._adapter
    val adapter get() = connectionViewModel.adapter

    private val _lastConnectionProfile = MutableStateFlow(loadLastConnectionProfile())
    val lastConnectionProfile: StateFlow<SavedObdConnectionProfile?> = _lastConnectionProfile.asStateFlow()

    internal val _savedVehicles get() = vehicleViewModel.mutableSavedVehicles
    val savedVehicles: StateFlow<List<SavedVehicleProfile>> get() = vehicleViewModel.savedVehicles
    internal val _selectedSavedVehicleId get() = vehicleViewModel.mutableSelectedId
    val selectedSavedVehicleId: StateFlow<String?> get() = vehicleViewModel.selectedId
    internal val _legacyVehicleImportAvailable get() = vehicleViewModel.mutableLegacyImportAvailable
    val legacyVehicleImportAvailable: StateFlow<Boolean> get() = vehicleViewModel.legacyImportAvailable

    internal fun canImportLegacyVehicles(): Boolean { return vehicleViewModel.canImportLegacyVehicles()
    }

    internal fun refreshLegacyImportAvailability() { return vehicleViewModel.refreshLegacyImportAvailability()
    }

    /** The unassigned garage remains untouched until the user claims it. */
    internal var legacyImportInProgress: Boolean
        get() = vehicleViewModel.legacyImportInProgress
        set(value) { vehicleViewModel.legacyImportInProgress = value }

    fun importLegacyVehicles() { return vehicleViewModel.importLegacyVehicles()
    }

    internal val _pairedDevices get() = connectionViewModel._pairedDevices
    val pairedDevices get() = connectionViewModel.pairedDevices
    internal val _usbDevices get() = connectionViewModel._usbDevices
    val usbDevices get() = connectionViewModel.usbDevices
    internal val _connectionMessage get() = connectionViewModel._connectionMessage
    val connectionMessage get() = connectionViewModel.connectionMessage

    private val _connectionLossMessage = MutableStateFlow<String?>(null)
    val connectionLossMessage: StateFlow<String?> = _connectionLossMessage.asStateFlow()

    fun dismissConnectionLoss() {
        _connectionLossMessage.value = null
    }

    internal fun reportConnectionLoss(error: Throwable) {
        // An operation from an earlier connection may fail after a new one
        // succeeds. Never tear down the replacement adapter for that old error.
        if (error is ObdSupersededSessionException) return
        if (!ObdTransportFailurePolicy.isConnectionLoss(error)) return
        nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        // Retain the cancelled job until the next connection can join its
        // transport cleanup; clearing it would allow overlapping handshakes.
        connectionAttemptJob?.cancel()
        val interruptedCapture = canMonitorJob != null || _liveCanMonitorState.value.isCapturing
        discardCanMonitor(deleteArchive = false)
        detachCanRequest()
        _liveCanMonitorState.value = _liveCanMonitorState.value.copy(
            isCapturing = false,
            isSendingRequest = false,
            rawArchiveFailed = CanConsoleExportPolicy.archiveFailedAfterDisconnect(
                    _liveCanMonitorState.value.rawArchiveFailed, interruptedCapture
                )
        )
        _isStreamingLive.value = false
        _livePids.value = emptyList()
        if (_liveRecordingState.value.isRecording) {
            stopLiveRecording()
        }
        _liveTelemetryMessage.value = localizedContext.getString(R.string.msg_live_recording_channel_lost)
        _isObdScanning.value = false
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isReading = false,
            isUdsReading = false,
            isObdbSignalReading = false,
            isJ2534BridgeConnecting = false,
            isJ2534BridgeConnected = false,
            isJ2534MemoryReadAvailable = false
        )
        val restoration = when (error) {
            is CanAdapterRestorationException -> error
            is CanConsolePhysicalExchangeException -> error.cause as? CanAdapterRestorationException
            else -> null
        }
        val failureTransport = restoration?.originalTransportKind ?: obdManager.currentTransportKind
        val messageId = when (failureTransport) {
            "BLUETOOTH", "BLE" -> R.string.connection_lost_bluetooth
            "USB" -> R.string.connection_lost_usb
            "WIFI" -> R.string.connection_lost_wifi
            "J2534_BRIDGE" -> R.string.connection_lost_pc_bridge
            else -> R.string.connection_lost_vehicle
        }
        _connectionLossMessage.value = localizedContext.getString(messageId)
        // Reset the physical transport too; USB/Wi-Fi availability otherwise remains optimistic.
        obdManager.disconnect()
        markAdapterDisconnected()
    }

    // Observe the actual coroutine reservation, not merely its busy UI flag.
    // Completion can occur after restoration and after the last visible result.
    private val _diagnosticAdmissionRevision = MutableStateFlow(0L)
    val diagnosticAdmissionRevision = _diagnosticAdmissionRevision.asStateFlow()
    internal fun admissionChanged(job:Job?) {
        _diagnosticAdmissionRevision.update { it+1L }
        if(job!=null) job.invokeOnCompletion { _diagnosticAdmissionRevision.update { it+1L } }
    }

    internal val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()
    private var activeBusyOperations = 0

    internal fun beginBusyOperation() {
        activeBusyOperations += 1
        _isBusy.value = true
    }

    internal fun endBusyOperation() {
        activeBusyOperations = (activeBusyOperations - 1).coerceAtLeast(0)
        _isBusy.value = activeBusyOperations > 0
    }

    private val functionalTestsViewModel = FunctionalTestsViewModel(this)
    internal val _functionalTestState get() = functionalTestsViewModel._functionalTestState
    val functionalTestState: StateFlow<FunctionalTestState> get() = functionalTestsViewModel.functionalTestState
    @Volatile internal var functionalTestJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile internal var functionalTestGeneration: Long = 0L
    @Volatile internal var nativeFunctionalCleanup: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }

    private val modulesViewModel = ModulesViewModel(this)
    internal val _modules get() = modulesViewModel._modules
    val modules: StateFlow<List<EcuModule>> get() = modulesViewModel.modules

    private val dtcViewModel = DtcViewModel(this)
    private val controlViewModel = ControlViewModel(this)
    internal val _dtcs get() = dtcViewModel._dtcs
    val dtcs: StateFlow<List<DiagnosticDtc>> get() = dtcViewModel.dtcs
    internal fun replaceScopedUdsDtcs(moduleId: String, records: List<DiagnosticDtc>, current: () -> Boolean) { return dtcViewModel.replaceScopedUdsDtcs(moduleId, records, current)
    }

    private val liveTelemetryViewModel = LiveTelemetryViewModel(this)
    internal val _livePids get() = liveTelemetryViewModel._livePids
    val livePids get() = liveTelemetryViewModel.livePids
    internal val _detectedLiveSensors get() = liveTelemetryViewModel._detectedLiveSensors
    val detectedLiveSensors get() = liveTelemetryViewModel.detectedLiveSensors
    // null = no complete scan, empty = all requested modes positively answered.
    internal val _dtcScanNotice get() = dtcViewModel._dtcScanNotice
    val dtcScanNotice get() = dtcViewModel.dtcScanNotice
    internal var liveEvidenceGeneration: Long
        get() = liveTelemetryViewModel.liveEvidenceGeneration
        set(value) { liveTelemetryViewModel.liveEvidenceGeneration = value }
    internal val _observedStandardVin = MutableStateFlow<String?>(null)
    val observedStandardVin: StateFlow<String?> = _observedStandardVin.asStateFlow()
    internal val _observedObdResponders = MutableStateFlow<List<String>>(emptyList())
    val observedObdResponders: StateFlow<List<String>> = _observedObdResponders.asStateFlow()

    internal fun resetLiveAndDtcEvidence() {
        _observedStandardVin.value = null
        _observedObdResponders.value = emptyList()
        liveEvidenceGeneration++
        _livePids.value = emptyList()
        _detectedLiveSensors.value = emptyList()
        _dtcScanNotice.value = null
    }

    internal val _isStreamingLive get() = liveTelemetryViewModel._isStreamingLive
    val isStreamingLive get() = liveTelemetryViewModel.isStreamingLive
    internal val _liveTelemetryMessage get() = liveTelemetryViewModel._liveTelemetryMessage
    val liveTelemetryMessage get() = liveTelemetryViewModel.liveTelemetryMessage
    internal val recordedLiveSamples get() = liveTelemetryViewModel.recordedLiveSamples
    internal var recordingObservedVin: String?
        get() = liveTelemetryViewModel.recordingObservedVin
        set(value) { liveTelemetryViewModel.recordingObservedVin = value }
    internal var recordingEvidenceGeneration: Long
        get() = liveTelemetryViewModel.recordingEvidenceGeneration
        set(value) { liveTelemetryViewModel.recordingEvidenceGeneration = value }
    internal val maxLiveRecordingSamples get() = liveTelemetryViewModel.maxLiveRecordingSamples
    internal val _liveRecordingState get() = liveTelemetryViewModel._liveRecordingState
    val liveRecordingState get() = liveTelemetryViewModel.liveRecordingState

    private val mileageViewModel = MileageViewModel(application, this)
    internal val _mileageReport get() = mileageViewModel._mileageReport
    val mileageReport: StateFlow<MileageAuditReport?> get() = mileageViewModel.mileageReport
    internal val _lastVerifiedMileageReport get() = mileageViewModel._lastVerifiedMileageReport
    val lastVerifiedMileageReport get() = mileageViewModel.lastVerifiedMileageReport
    internal val _mileageAuditBusy get() = mileageViewModel._mileageAuditBusy
    val mileageAuditBusy get() = mileageViewModel.mileageAuditBusy
    internal val _mileageAuditMessage get() = mileageViewModel._mileageAuditMessage
    val mileageAuditMessage get() = mileageViewModel.mileageAuditMessage
    internal var mileageAuditJob: Job?
        get() = mileageViewModel.mileageAuditJob
        set(value) { mileageViewModel.mileageAuditJob = value }
    internal var mileageAuditGeneration: Long
        get() = mileageViewModel.mileageAuditGeneration
        set(value) { mileageViewModel.mileageAuditGeneration = value }
    internal val _mileageExploration get() = mileageViewModel._mileageExploration
    val mileageExploration get() = mileageViewModel.mileageExploration
    internal val _mileageExploreBusy get() = mileageViewModel._mileageExploreBusy
    val mileageExploreBusy get() = mileageViewModel.mileageExploreBusy
    internal val _mileageExploreMessage get() = mileageViewModel._mileageExploreMessage
    val mileageExploreMessage get() = mileageViewModel.mileageExploreMessage
    internal val _mileageExploreHistory get() = mileageViewModel._mileageExploreHistory
    val mileageExploreHistory get() = mileageViewModel.mileageExploreHistory
    internal var mileageRouteAttempts
        get() = mileageViewModel.mileageRouteAttempts
        set(value) { mileageViewModel.mileageRouteAttempts = value }
    internal val mileageHistoryStore get() = mileageViewModel.mileageHistoryStore
    internal var mileageHistoryRestoreJob: Job?
        get() = mileageViewModel.mileageHistoryRestoreJob
        set(value) { mileageViewModel.mileageHistoryRestoreJob = value }
    internal val _mileageCandidates get() = mileageViewModel._mileageCandidates
    val mileageCandidates get() = mileageViewModel.mileageCandidates

    private val obdScanViewModel = ObdScanViewModel(this)
    internal val _obdScanReport get() = obdScanViewModel._obdScanReport
    val obdScanReport: StateFlow<ObdScanReport?> get() = obdScanViewModel.obdScanReport
    internal val _obdScanMessage get() = obdScanViewModel._obdScanMessage
    val obdScanMessage get() = obdScanViewModel.obdScanMessage
    internal val _isObdScanning get() = obdScanViewModel._isObdScanning
    val isObdScanning: StateFlow<Boolean> get() = obdScanViewModel.isObdScanning
    internal var fullObdScanJob: Job?
        get() = obdScanViewModel.fullObdScanJob
        set(value) { obdScanViewModel.fullObdScanJob = value }
    internal var fullObdScanGeneration: Long
        get() = obdScanViewModel.fullObdScanGeneration
        set(value) { obdScanViewModel.fullObdScanGeneration = value }

    private val _savedSessions = MutableStateFlow<List<SavedSessionEntity>>(emptyList())
    val savedSessions: StateFlow<List<SavedSessionEntity>> = _savedSessions.asStateFlow()

    init {
        refreshLegacyImportAvailability()
        viewModelScope.launch {
            _activeAccountUid.collectLatest { uid ->
                _savedSessions.value = emptyList()
                if (uid != null) {
                    sessionDao.observeSessionsForOwner(uid).collect { rows ->
                        if (authenticatedAccountUid == uid) _savedSessions.value = rows
                    }
                }
            }
        }
        viewModelScope.launch {
            UsbPermissionResultBus.results.collect { outcome ->
                val pending = pendingUsbPermissionRetry ?: return@collect
                if (pending.deviceId != outcome.deviceId) return@collect
                // Wait for the original USB handshake to release its handle.
                connectionAttemptJob?.join()
                if (pendingUsbPermissionRetry != pending) return@collect
                if (!outcome.granted) {
                    pendingUsbPermissionRetry = null
                    if (pending.generation == connectionAttemptGeneration) {
                        _connectionMessage.value = localizedContext.getString(R.string.msg_usb_permission_denied)
                    }
                    return@collect
                }
                val devices = runCatching { obdManager.getUsbDevices() }.getOrDefault(emptyList())
                _usbDevices.value = devices
                val mayResume = UsbPermissionReconnectPolicy.mayResume(
                    pending, outcome.deviceId, outcome.granted, connectionAttemptGeneration, devices
                )
                pendingUsbPermissionRetry = null
                if (!mayResume) {
                    if (pending.generation == connectionAttemptGeneration) {
                        _connectionMessage.value = localizedContext.getString(R.string.msg_usb_identifier_unavailable)
                    }
                    return@collect
                }
                when (pending.transport) {
                    "usb" -> connectUsb(pending.endpoint)
                    "connector_usb" -> discoverCamaroDiagConnector(pending.endpoint)
                    "connector_usb_binary" -> discoverCamaroDiagConnector(pending.endpoint, binary = true)
                }
            }
        }
        refreshTopologyAndDefaults()
        loadObdbSignalCatalog()
        loadNativeCamaroSignalCatalog()
        startLiveTelemetryLoop()
    }

    internal fun loadVehicleProfile(
        settingsPreferences: android.content.SharedPreferences = accountVehiclePreferences()
    ): VehicleProfile { return vehicleViewModel.loadVehicleProfile(settingsPreferences)
    }

    internal fun persistVehicleProfile(profile: VehicleProfile) { return vehicleViewModel.persistVehicleProfile(profile)
    }

    private fun loadLastConnectionProfile(): SavedObdConnectionProfile? {
        val settingsPreferences = accountVehiclePreferences()
        val transport = settingsPreferences.getString("last_connection_transport", null) ?: return null
        val adapterName = settingsPreferences.getString("last_connection_adapter", null) ?: return null
        val endpoint = settingsPreferences.getString("last_connection_endpoint", "").orEmpty()
        return SavedObdConnectionProfile(transport, adapterName, endpoint)
    }

    internal fun loadSavedVehicleProfiles(
        source: String = accountVehiclePreferences().getString("saved_vehicle_profiles", "[]").orEmpty()
    ): List<SavedVehicleProfile> = vehicleViewModel.loadSavedVehicleProfiles(source)

    internal fun persistSavedVehicleProfiles(
        profiles: List<SavedVehicleProfile>,
        ownerUid: String? = authenticatedAccountUid,
        durable: Boolean = false
    ): Boolean { return vehicleViewModel.persistSavedVehicleProfiles(profiles, ownerUid, durable)
    }

    fun saveCurrentVehicle(name: String) { return vehicleViewModel.saveCurrentVehicle(name)
    }

    fun selectSavedVehicle(id: String) { return vehicleViewModel.selectSavedVehicle(id)
    }

    fun deleteSavedVehicle(id: String) { return vehicleViewModel.deleteSavedVehicle(id)
    }

    fun syncVehicleVinFromEcu(ecuVin: String) { return vehicleViewModel.syncVehicleVinFromEcu(ecuVin)
    }

    fun createVehicleFromEcuVin(ecuVin: String) { return vehicleViewModel.createVehicleFromEcuVin(ecuVin)
    }

    internal fun rememberConnectionProfile(transport: String, capabilities: AdapterCapabilities, endpoint: String) {
        val profile = SavedObdConnectionProfile(transport, capabilities.deviceName, endpoint)
        _lastConnectionProfile.value = profile
        accountVehiclePreferences().edit {
            putString("last_connection_transport", profile.transport)
            putString("last_connection_adapter", profile.adapterName)
            putString("last_connection_endpoint", profile.endpoint)
        }
    }

    fun setLanguage(lang: AppLanguage) {
        _followSystemLanguage.value = false
        _language.value = lang
        settingsPreferences.edit { putString("language", lang.code) }
    }

    /** Restore automatic language choice and remove any saved manual override. */
    fun setFollowSystemLanguage(systemLocale: java.util.Locale) {
        settingsPreferences.edit { remove("language") }
        _followSystemLanguage.value = true
        _language.value = AppLanguage.fromLocale(systemLocale)
    }

    /** Update automatic language after Android reports a device configuration change. */
    fun refreshSystemLanguage(systemLocale: java.util.Locale) {
        if (_followSystemLanguage.value) {
            _language.value = AppLanguage.fromLocale(systemLocale)
        }
    }

    internal fun localizedMileageSummaryForStorage(report: com.camarodiag.gen5.domain.model.MileageAuditReport): String { return mileageViewModel.localizedMileageSummaryForStorage(report)
    }

    private fun isSystemFrench(): Boolean =
        getApplication<Application>().resources.configuration.locales[0].language.equals("fr", ignoreCase = true)
    fun setUnitSystem(units: UnitSystem) {
        _unitSystem.value = units
        settingsPreferences.edit { putString("unit_system", units.name) }
    }

    internal fun markSavedVehicleSelectionDirty() { return vehicleViewModel.markSavedVehicleSelectionDirty()
    }

    fun updateVehicle(
        year: Int = _vehicle.value.modelYear,
        engine: CamaroEngine = _vehicle.value.engine,
        transmission: TransmissionType = _vehicle.value.transmission,
        market: MarketRegion = _vehicle.value.market
    ) { return vehicleViewModel.updateVehicle(year, engine, transmission, market)
    }

    fun updateVin(vin: String) { return vehicleViewModel.updateVin(vin)
    }

    internal fun invalidateLiveRecordingForVehicleChange() { return liveTelemetryViewModel.invalidateLiveRecordingForVehicleChange()
    }

    internal val calibrationIdentityGeneration get() = calibrationViewModel.calibrationIdentityGeneration
    internal val calibrationIdentityJob get() = calibrationViewModel.calibrationIdentityJob
    internal val gmlanIdentityJob get() = calibrationViewModel.gmlanIdentityJob
    internal val fuelSnapshotJob get() = calibrationViewModel.fuelSnapshotJob

    /** Drop observations immediately when the authenticated/transport context changes. */
    internal fun invalidateFuelHistoryForConnectionChange() {
        calibrationViewModel.clearFuelAcquisition()
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isFuelSnapshotReading = false,
            fuelReadOnlySnapshot = null,
            fuelHistoryCount = 0,
            fuelHistorySummary = null,
            fuelSnapshotError = ""
        )
    }


    internal fun clearVehicleEvidence(preserveCanConsole: Boolean = false) {
        calibrationViewModel.invalidateFlexFuelArchive()
        resetLiveAndDtcEvidence()
        invalidateEnhancedUdsReads()
        calibrationViewModel.invalidateCalibrationIdentity()
        calibrationViewModel.invalidateGmlanIdentity()
        calibrationViewModel.invalidateMemoryCapture()
        calibrationViewModel.clearFuelAcquisition()
        val newCanContext = ++canConsoleContextGeneration
        val interruptedCapture = canMonitorJob != null || _liveCanMonitorState.value.isCapturing
        discardCanMonitor(deleteArchive = !preserveCanConsole)
        detachCanRequest()
        _liveCanMonitorState.value = if (preserveCanConsole) {
            _liveCanMonitorState.value.copy(
                consoleContextGeneration = newCanContext,
                autoCanProfile = true, autoCanProfileFailed = false, autoCanProfileConfirmed = false,
                autoCanProfileLocked = false,
                isCapturing = false,
                isSendingRequest = false,
                rawArchiveFailed = CanConsoleExportPolicy.archiveFailedAfterDisconnect(
                    _liveCanMonitorState.value.rawArchiveFailed, interruptedCapture
                )
            )
        } else {
            resetConsoleEventJournal()
            LiveCanMonitorState(consoleContextGeneration = newCanContext)
        }
        obdManager.invalidateObdPidSupportCache()
        if (obdManager.isJ2534BridgeConnected()) {
            obdManager.disconnect()
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isJ2534BridgeConnecting = false,
                isJ2534BridgeConnected = false,
                isJ2534MemoryReadAvailable = false,
                j2534BridgeMessage = localizedContext.getString(R.string.vm_bridge_disconnected_vehicle_changed)
            )
        }
        _dtcs.value = emptyList()
        _livePids.value = emptyList()
        _mileageReport.value = null
        _obdScanReport.value = null
        _obdScanMessage.value = null
        _liveTelemetryMessage.value = null
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isReading = false,
            isGmlanReading = false,
            isJ2534MemoryCapturing = false,
            isFuelSnapshotReading = false,
            fuelReadOnlySnapshot = null,
            fuelHistoryCount = 0,
            fuelHistorySummary = null,
            fuelSnapshotError = "",
            fuelIdentityCurrent = null,
            fuelIdentityBaseline = if (preserveCanConsole) _calibrationWorkspace.value.fuelIdentityBaseline else null,
            fuelOsIdentityCurrent = null,
            fuelOsIdentityBaseline = if (preserveCanConsole) _calibrationWorkspace.value.fuelOsIdentityBaseline else null,
            gmlanIdentity = null, flexFuelVatRead = null, flexFuelVatReadFailed = false,
            gmlanIdentityFailed = false,
            ecuVinResponse = "", physicalEcmVinMode09Matched = false,
            ecuIdentityFromSimulation = false,
            vinComparison = null,
            vinModelYear = null,
            ecuNameResponse = "",
            respondingEcuAddresses = emptyList(),
            calibrationIdResponse = "",
            cvnResponse = "",
            udsDidResponse = "",
            udsDtcResponse = "",
            udsMessage = ""
        )
    }

    internal val flexFuelArchiveStore get() = calibrationViewModel.flexFuelArchiveStore
    internal val _flexFuelArchive get() = calibrationViewModel.mutableArchive
    internal val flexFuelArchive get() = calibrationViewModel.archive
    internal val flexFuelArchiveJob get() = calibrationViewModel.flexFuelArchiveJob

    internal fun flexFuelArchiveContext(): FlexFuelArchiveContext? { return calibrationViewModel.flexFuelArchiveContext()
    }

    internal fun archiveContextCurrent(token: FlexFuelArchiveContext): Boolean = calibrationViewModel.archiveContextCurrent(token)

    internal fun runFlexFuelArchive(
        token: FlexFuelArchiveContext,
        cancellable: Boolean = false,
        action: suspend (FlexFuelArchiveStore.Scope, () -> Unit) -> FlexFuelArchiveOutcome?
    ) { return calibrationViewModel.runFlexFuelArchive(token, cancellable, action)
    }

    internal fun refreshFlexFuelArchive(token: FlexFuelArchiveContext) = calibrationViewModel.refreshFlexFuelArchive(token)

    internal fun auditFlexFuelArchive(token: FlexFuelArchiveContext) = calibrationViewModel.auditFlexFuelArchive(token)

    internal fun importFlexFuelArchive(token: FlexFuelArchiveContext, role: FlexFuelArchiveStore.Role, uri: Uri) { return calibrationViewModel.importFlexFuelArchive(token, role, uri)
    }

    internal fun selectFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry?) = calibrationViewModel.selectFlexFuelArchive(token, entry)

    internal fun exportFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry) = calibrationViewModel.exportFlexFuelArchive(token, entry)

    internal fun inspectFlexFuelStructure(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry) = calibrationViewModel.inspectFlexFuelStructure(token, entry)

    internal fun identifyFlexFuelArchive(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus) = calibrationViewModel.identifyFlexFuelArchive(token, entry, corpus)

    internal fun compareFlexFuelCatalogue(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,family:String) { return calibrationViewModel.compareFlexFuelCatalogue(token, entry, corpus, family)
    }

    internal fun detailFlexFuelCatalogue(token:FlexFuelArchiveContext,
        batch:FlexFuelArchiveOutcome.CatalogueComparison,
        lead:com.camarodiag.gen5.knowledge.KnowledgeAssetAnalysis.ComparisonCandidate) { return calibrationViewModel.detailFlexFuelCatalogue(token, batch, lead)
    }

    internal fun corroborateFlexFuelArchive(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,
        selection:com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.Selection) = calibrationViewModel.corroborateFlexFuelArchive(token, entry, corpus, selection)

    internal fun compareFlexFuelCohort(token:FlexFuelArchiveContext,reference:FlexFuelArchiveStore.Entry,
        candidates:List<FlexFuelArchiveStore.Entry>) = calibrationViewModel.compareFlexFuelCohort(token, reference, candidates)

    internal fun compareFlexFuelArchive(token: FlexFuelArchiveContext,
        reference: FlexFuelArchiveStore.Entry, candidate: FlexFuelArchiveStore.Entry) = calibrationViewModel.compareFlexFuelArchive(token, reference, candidate)

    /** Export precisely the selected comparison, not a result produced after
     * an asynchronous destination picker or an account/vehicle change. */
    internal fun exportFlexFuelComparison(token:FlexFuelArchiveContext,expected:FlexFuelArchiveStore.Compared) { return calibrationViewModel.exportFlexFuelComparison(token, expected)
    }

    internal fun exportFlexFuelCohort(token:FlexFuelArchiveContext,expected:FlexFuelArchiveStore.ComparedCohort) { return calibrationViewModel.exportFlexFuelCohort(token, expected)
    }

    internal fun cancelFlexFuelArchiveComparison(token: FlexFuelArchiveContext) { return calibrationViewModel.cancelFlexFuelArchiveComparison(token)
    }

    internal fun correlateFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry,
        baseAddress: Long, region: com.camarodiag.gen5.data.obd.EcuBackupCoverage.Region,
        expectedReceipt: FlexFuelArchiveOutcome.Recovery? = null) { return calibrationViewModel.correlateFlexFuelArchive(token, entry, baseAddress, region, expectedReceipt)
    }

    internal fun deleteFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry) = calibrationViewModel.deleteFlexFuelArchive(token, entry)

    internal val _calibrationWorkspace get() = calibrationViewModel.mutableWorkspace
    val calibrationWorkspace: StateFlow<CalibrationWorkspaceState> get() = calibrationViewModel.workspace

    internal val _liveCanMonitorState get() = canConsoleViewModel.mutableState
    internal var canConsoleContextGeneration: Long
        get() = canConsoleViewModel.canConsoleContextGeneration
        set(value) { canConsoleViewModel.canConsoleContextGeneration = value }
    val liveCanMonitorState: StateFlow<LiveCanMonitorState> get() = canConsoleViewModel.state
    internal val canMonitorJob get() = canConsoleViewModel.canMonitorJob
    internal val canRequestJob get() = canConsoleViewModel.canRequestJob
    internal val detachedCanMonitorJob get() = canConsoleViewModel.detachedCanMonitorJob
    internal val detachedCanRequestJob get() = canConsoleViewModel.detachedCanRequestJob
    internal fun nextCanConsoleEventId(): Long = canConsoleViewModel.nextCanConsoleEventId()
    internal val consoleEventJournal get() = canConsoleViewModel.journal
    internal val consoleEventJournalFailed get() = canConsoleViewModel.journalFailed
    internal fun recordConsoleEvents(events: List<CanConsoleHistoryEntry>,
        journalToken: Long = consoleEventJournal.sessionToken()) =
        canConsoleViewModel.recordConsoleEvents(events, journalToken)
    internal fun resetConsoleEventJournal() = canConsoleViewModel.resetConsoleEventJournal()
    private fun loadNativeCamaroSignalCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().assets.open(CamaroSignalCatalog.ASSET_NAME)
                    .bufferedReader(Charsets.UTF_8).use { CamaroSignalCatalog.fromJson(it.readText()) }
            }.onSuccess { catalog ->
                camaroSignalCatalog = catalog
                val signals = catalog.forYear(_vehicle.value.modelYear)
                withContext(Dispatchers.Main) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        nativeSignals = signals,
                        nativeSignalMessage = localizedContext.resources.getQuantityString(R.plurals.vm_native_catalog_loaded, signals.size, signals.size, _vehicle.value.modelYear)
                    )
                }
            }.onFailure { error ->
                withContext(Dispatchers.Main) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        nativeSignalMessage = localizedContext.getString(R.string.msg_native_catalog_load_failed)
                    )
                }
            }
        }
    }

    private fun loadObdbSignalCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ObdbCamaroSignalSet.load(getApplication<Application>()) }
                .onSuccess { catalog ->
                    obdbCamaroSignalSet = catalog
                    val signals = catalog.forYear(_vehicle.value.modelYear)
                    withContext(Dispatchers.Main) {
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            obdbSignals = signals,
                            obdbSignalMessage = localizedContext.resources.getQuantityString(R.plurals.vm_community_catalog_loaded, signals.size, signals.size, _vehicle.value.modelYear)
                        )
                    }
                }
                .onFailure { error ->
                    withContext(Dispatchers.Main) {
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            obdbSignalMessage = localizedContext.getString(R.string.msg_obdb_catalog_load_failed)
                        )
                    }
                }
        }
    }

    internal fun refreshNativeSignalYear() {
        val catalog = camaroSignalCatalog ?: return
        val signals = catalog.forYear(_vehicle.value.modelYear)
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            nativeSignals = signals,
            nativeSignalMessage = localizedContext.resources.getQuantityString(
                R.plurals.vm_native_catalog_loaded,
                signals.size,
                signals.size,
                _vehicle.value.modelYear
            )
        )
    }

    internal fun refreshObdbSignalYear() {
        val catalog = obdbCamaroSignalSet ?: return
        val signals = catalog.forYear(_vehicle.value.modelYear)
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            obdbSignals = signals,
            obdbSignalValue = "",
            obdbSignalMessage = localizedContext.resources.getQuantityString(
                R.plurals.vm_community_catalog_loaded,
                signals.size,
                signals.size,
                _vehicle.value.modelYear
            )
        )
    }

    @Volatile internal var enhancedUdsJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var enhancedUdsGeneration = 0L

    internal fun invalidateEnhancedUdsReads() {
        synchronized(consoleEventJournal) {
            enhancedUdsGeneration++
            _liveCanMonitorState.update { it.copy(isDoIpActive = false) }
        }
        // The generation invalidates publication, not the cleanup reservation.
        enhancedUdsJob?.cancel()
        fullObdScanGeneration++
        fullObdScanJob?.cancel()
        _isObdScanning.value=false
        mileageAuditGeneration++
        mileageAuditJob?.cancel()
        // Both the fresh reading and the retained session observation belong
        // to the invalidated connection. Keeping the fresh report would
        // also suppress the automatic audit when a new connection opens.
        _mileageReport.value=null
        _lastVerifiedMileageReport.value=null
        _mileageAuditBusy.value=false
        _mileageAuditMessage.value=null
        _mileageExploreBusy.value=false
        _mileageExploration.value=null
        _mileageCandidates.value=emptyList()
        _mileageExploreMessage.value=""
        _mileageExploreHistory.value=emptyList()
        mileageRouteAttempts=emptyMap()
        mileageHistoryRestoreJob?.cancel()
        mileageHistoryRestoreJob=null
        _calibrationWorkspace.update {
            it.copy(isUdsReading = false, isObdbSignalReading = false,
                udsDidResponse = "", udsDtcResponse = "", udsMessage = "",
                obdbSignalValue = "", obdbSignalMessage = "",
                doIpReading = false, doIpResult = "", doIpTrace = emptyList(),
                doIpBackupScope = null, doIpBackupBytes = 0, doIpMonitorReport = null, doIpLiveSamples = emptyList(),
                doIpGatewayReading = false, doIpDiscoveredVin = "", doIpGatewayHost = "", doIpGatewayIdentity = null, doIpGatewayResult = "")
        }
    }

    // The three read-only entrypoints share one context-bound operation slot.
    // Cancellation propagates through the adapter session and prevents queued
    // work or returned bytes from being attached to a replacement vehicle.
    internal fun launchEnhancedUdsRead(journalDoIp: Boolean = false, block: suspend (() -> Boolean) -> Unit): Boolean {
        if (enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            mileageAuditJob?.isCompleted == false || fullObdScanJob?.isCompleted==false ||
            fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || nativeFunctionalCleanup?.isCompleted == false || connectionAttemptJob?.isCompleted == false) return false
        if (_liveCanMonitorState.value.isCapturing || _liveCanMonitorState.value.isSendingRequest ||
                canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
                detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false) return false
        val generation = ++enhancedUdsGeneration
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val vehicle = _vehicle.value
        val profile = currentSimulationProfile
        fun current() = generation == enhancedUdsGeneration &&
            isCurrentAccountGeneration(account) && connection == connectionAttemptGeneration &&
            vehicle == _vehicle.value && profile == currentSimulationProfile && hasPremiumLicense()
        if (journalDoIp) _liveCanMonitorState.update {
            it.copy(isDoIpActive = true, consoleContextGeneration = ++canConsoleContextGeneration)
        }
        enhancedUdsJob = viewModelScope.launch {
            try {
                if (current()) block(::current)
            } finally {
                if (journalDoIp && generation == enhancedUdsGeneration)
                    _liveCanMonitorState.update { it.copy(isDoIpActive = false) }
            }
        }
        return true
    }

    fun cancelDirectDoIp() {
        if (!_calibrationWorkspace.value.doIpReading) return
        // A user cancellation is not a vehicle/account change: keep already
        // received trace and samples visible, but invalidate every late callback.
        synchronized(consoleEventJournal) {
            enhancedUdsGeneration++
            if (_liveCanMonitorState.value.isDoIpActive) {
                appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_cancel), succeeded = false)
                _liveCanMonitorState.update { it.copy(isDoIpActive = false) }
            }
        }
        enhancedUdsJob?.cancel()
        _calibrationWorkspace.update {
            val message = localizedContext.getString(R.string.cal_doip_cancel)
            if (it.doIpGatewayReading) it.copy(doIpReading = false, doIpGatewayReading = false,
                doIpGatewayResult = message)
            else it.copy(doIpReading = false,
                doIpBackupBytes = 0, doIpResult = message)
        }
    }

    fun inspectDirectDoIpGateway(host: String, operation: DoIpDirectRead.GatewayOperation, eid: String?) =
        calibrationViewModel.inspectDirectDoIpGateway(host, operation, eid)

    fun importDoIpBackupProfile(uri: Uri) = calibrationViewModel.importDoIpBackupProfile(uri)

    fun verifyDirectDoIpBackup(uri: Uri, scope: DoIpMemoryBackup.Scope) =
        calibrationViewModel.verifyDirectDoIpBackup(uri, scope)

    fun captureDirectDoIpBackup(host: String, tester: String, ecu: String, tls: Boolean,
        scope: DoIpMemoryBackup.Scope, certificate: DoIpClientCertificateSelection? = null,
        options: DoIpDirectRead.SessionOptions = DoIpDirectRead.SessionOptions()) =
        calibrationViewModel.captureDirectDoIpBackup(host, tester, ecu, tls, scope, certificate, options)

    fun exportDoIpMonitoring(report: DoIpMonitorReport) = calibrationViewModel.exportDoIpMonitoring(report)

    fun confirmDirectDoIpCommand(command: DoIpConsoleCommand, approval: EcuWriteConsentFlow.Approval) =
        calibrationViewModel.confirmDirectDoIpCommand(command, approval)

    fun readDirectDoIp(host: String, tester: String, ecu: String, didHex: String,
        tls: Boolean, operation: DoIpDirectRead.Operation, sampleCount: Int = 10, intervalMs: Int = 1000,
        commands: List<ByteArray>? = null, approval: EcuWriteConsentFlow.Approval? = null,
        certificate: DoIpClientCertificateSelection? = null,
        options: DoIpDirectRead.SessionOptions = DoIpDirectRead.SessionOptions()) =
        calibrationViewModel.readDirectDoIp(host, tester, ecu, didHex, tls, operation, sampleCount, intervalMs,
            commands, approval, certificate, options)

    /** Logical DoIP addresses are deliberately not formatted as CAN IDs.
     * Every observed diagnostic PDU is persisted before the UI ring trims it.
     * The shared lock prevents a cancelled context appending to a cleared journal.
     */
    internal fun journalDoIpTrace(target: DoIpDirectRead.Target, trace: DoIpDirectRead.Trace,
        current: () -> Boolean) {
        synchronized(consoleEventJournal) {
            check(current() && _liveCanMonitorState.value.isDoIpActive)
            val source = if (trace.direction == "TX") target.tester else target.ecu
            val destination = if (trace.direction == "TX") target.ecu else target.tester
            val content = "DoIP " + (if (target.tls) "TLS" else "TCP") +
                " ${target.address.hostAddress} %04X>%04X ".format(source, destination) + trace.payloadHex
            val event = CanConsoleHistoryEntry(nextCanConsoleEventId(), trace.direction,
                trace.observedAtUtcMillis, content)
            recordConsoleEvents(listOf(event))
            _liveCanMonitorState.update { it.copy(consoleHistory = (it.consoleHistory + event).takeLast(300)) }
        }
    }

    /** DoIP transport control PDUs are not CAN frames or UDS service data. */
    internal fun journalDoIpControlTrace(trace: DoIpDirectRead.ControlTrace, current: () -> Boolean) {
        synchronized(consoleEventJournal) {
            check(current() && _liveCanMonitorState.value.isDoIpActive)
            val content = "DoIP " + trace.transport + " " + trace.host + " PDU " + trace.payloadHex
            val event = CanConsoleHistoryEntry(nextCanConsoleEventId(), trace.direction,
                trace.observedAtUtcMillis, content)
            recordConsoleEvents(listOf(event))
            _liveCanMonitorState.update { it.copy(consoleHistory = (it.consoleHistory + event).takeLast(300)) }
        }
    }

    fun readObdbSignal(signalId: String, protocolNumberText: String) =
        calibrationViewModel.readObdbSignal(signalId, protocolNumberText)

    /** Opens the Windows J2534 PC bridge for a real VXDIAG PassThru provider. */
    fun connectJ2534Bridge(host: String, portText: String, pairingToken: String,
        requestCanIdHex: String, responseCanIdHex: String, protocolNumberText: String) =
        connectionViewModel.connectJ2534Bridge(host, portText, pairingToken, requestCanIdHex, responseCanIdHex, protocolNumberText)
    fun disconnectSelectedAdapter() = connectionViewModel.disconnectSelectedAdapter()
    fun disconnectJ2534Bridge() = disconnectSelectedAdapter()

    internal val memoryCaptureJob get() = calibrationViewModel.memoryCaptureJob

    fun captureJ2534Memory(fileName: String, request: J2534LiveMemoryBackup.Request) =
        calibrationViewModel.captureJ2534Memory(fileName, request)

    fun readUdsDid(requestCanIdHex: String, responseCanIdHex: String, didHex: String, protocolNumberText: String) =
        calibrationViewModel.readUdsDid(requestCanIdHex, responseCanIdHex, didHex, protocolNumberText)

    fun readUdsDtcs(requestCanIdHex: String, responseCanIdHex: String, protocolNumberText: String) =
        calibrationViewModel.readUdsDtcs(requestCanIdHex, responseCanIdHex, protocolNumberText)

    fun exportEcuIdentification(fileName: String) = calibrationViewModel.exportEcuIdentification(fileName)

    /**
     * C4: one physical, read-only fuel composition/trim survey for the selected
     * 2012 LFX. No changes to ECU calibration, adaptive fuel cells or VIN.
     * The UI never promotes this reading to proof of an installed sensor.
     */
    fun canReadPhysicalFuelSurvey(): Boolean = calibrationViewModel.canReadPhysicalFuelSurvey()

    fun readLfx2012FuelSnapshot() { return calibrationViewModel.readLfx2012FuelSnapshot()
    }

    /** Pin a physical survey only while its exact displayed sample is current.
     * The baseline is local and is invalidated with the connection history. */
    fun pinLfx2012FuelReference() { return calibrationViewModel.pinLfx2012FuelReference()
    }

    fun clearLfx2012FuelReference() { return calibrationViewModel.clearLfx2012FuelReference()
    }

    /** Stop only the pending survey; retain exclusive ownership until cleanup. */
    fun stopLfx2012FuelSnapshot() { return calibrationViewModel.stopLfx2012FuelSnapshot()
    }

    /**
     * Export only readings captured in the active vehicle/connection context.
     * This uses the same private export store as ECU identity reports.
     */
    fun exportLfx2012FuelHistory(fileName: String,pinnedComparison:Boolean=false) { return calibrationViewModel.exportLfx2012FuelHistory(fileName, pinnedComparison)
    }

    /** A pinned, real ECM Mode 09 responder is mandatory for Android direct
     * GMLAN identity. A CAN address listed in the profile alone does not count
     * as evidence that the physical ECU uses that endpoint. */
    fun canReadGmlanIdentification(): Boolean { return calibrationViewModel.canReadGmlanIdentification()
    }

    fun canReadFlexFuelVatCandidates(): Boolean { return calibrationViewModel.canReadFlexFuelVatCandidates()
    }

    /** Explicitly invoked candidate read only; no background transmission. */
    fun readFlexFuelVatCandidates() { return calibrationViewModel.readFlexFuelVatCandidates()
    }

    /** Keep the legacy GM observation separate from generic OBD Mode 09. */
    fun readGmlanIdentification() { return calibrationViewModel.readGmlanIdentification()
    }

    /** One explicit request, sequential read-only identification. Never carry a
     * request across another read, vehicle, adapter or login. The GM OS query
     * is attempted only on the already supported physical J2534 route. */
    fun readFlexFuelIdentification() { return calibrationViewModel.readFlexFuelIdentification()
    }

    fun readCalibrationIdentification() { return calibrationViewModel.readCalibrationIdentification()
    }

    /** Pin only a fresh, attributed observation, not a local file or a simulation. */
    fun pinFlexFuelIdentityBaseline() { return calibrationViewModel.pinFlexFuelIdentityBaseline()
    }

    fun clearFlexFuelIdentityBaseline() { return calibrationViewModel.clearFlexFuelIdentityBaseline()
    }

    fun pinFlexFuelOperatingSystemBaseline() { return calibrationViewModel.pinFlexFuelOperatingSystemBaseline()
    }

    fun clearFlexFuelOperatingSystemBaseline() { return calibrationViewModel.clearFlexFuelOperatingSystemBaseline()
    }

    fun analyzeCanTrace(uri: Uri) = calibrationViewModel.analyzeCanTrace(uri)

    /** Current software capability only. Never infer a live ECU from a reference route. */
    internal fun mileageRouteAvailability(route:MileageAuditEngine.Route):MileageAuditEngine.RouteAvailability { return mileageViewModel.mileageRouteAvailability(route)
    }

    fun availableRawCanProfiles(): Set<Int> = canConsoleViewModel.availableRawCanProfiles()
    fun availableMonitorCanProfiles(): Set<Int> = canConsoleViewModel.availableMonitorCanProfiles()
    fun canMonitorAvailable(): Boolean = canConsoleViewModel.canMonitorAvailable()
    fun canMonitorUnavailableReason(): Int? = canConsoleViewModel.canMonitorUnavailableReason()
    fun inspectCanConsoleConnection() = canConsoleViewModel.inspectCanConsoleConnection()
    fun canConsoleReadObd(): Boolean = canConsoleViewModel.canConsoleReadObd()
    internal fun appendCanConsoleSystemEvent(message: String, succeeded: Boolean = true) =
        canConsoleViewModel.appendCanConsoleSystemEvent(message, succeeded)

    fun mileageRouteInventory():List<MileageAuditEngine.RouteInventoryEntry> { return mileageViewModel.mileageRouteInventory()
    }

    /** Read-only UDS transport candidates; physical target responses remain authoritative. */
    fun canReadEnhancedUds(): Boolean =
        obdManager.isEnhancedUdsReadAvailable

    fun availableUdsReadProfiles(requestHex: String, responseHex: String): Set<Int> {
        val request = requestHex.trim().toIntOrNull(16)
        val response = responseHex.trim().toIntOrNull(16)
        if ((requestHex.isNotBlank() && request == null) ||
            (responseHex.isNotBlank() && response == null)) return emptySet()
        return obdManager.availableUdsReadProfiles(request, response)
    }

    /** Changing the physical network invalidates outstanding raw TX consent and
     * observed-ID attribution, while preserving the global event history.
     */
    fun setCanConsoleMonitorProfile(can29Bit: Boolean, bitrate: Int) { return canConsoleViewModel.setCanConsoleMonitorProfile(can29Bit, bitrate)
    }

    /** Legacy bitrate-only callers retain the currently selected ID width. */
    fun setCanConsoleBitrate(bitrate: Int) =
        setCanConsoleMonitorProfile(_liveCanMonitorState.value.monitorCan29Bit, bitrate)

    /** UI starts only the profile that survived the current session's admission
     * checks, not an outdated Compose callback captured before recomposition. */
    fun selectAutomaticCanProfile() { return canConsoleViewModel.selectAutomaticCanProfile()
    }

    fun startSelectedCanMonitor() { return canConsoleViewModel.startSelectedCanMonitor()
    }

    /** One bounded probe used by both the actual Auto console and Run All.
     * Each candidate completes the driver's restoration before another can start. */
    internal suspend fun probeAutoCanCandidate(candidate:AutoCanProbePolicy.Candidate,
        guard:()->Unit,onDiagnostic:(String,Boolean)->Unit):AutoCanProbePolicy.Observation { return canConsoleViewModel.probeAutoCanCandidate(candidate, guard, onDiagnostic)
    }

    /** Starts passive monitoring until Stop, disconnect, adapter exit or an explicit timeout. */
    fun startCanMonitor(durationMs: Long = Long.MAX_VALUE, can29Bit: Boolean = false, automatic: Boolean = false) { return canConsoleViewModel.startCanMonitor(durationMs, can29Bit, automatic)
    }

    /**
     * Cancels and detaches a capture when its vehicle/adapter context is being discarded.
     * Detaching first prevents the cancelled job from publishing buffered frames into the
     * newly selected vehicle's empty CAN monitor state.
     */
    // Detached jobs no longer own the console UI, but their transport cleanup
    // must finish before a new adapter or CAN command can use the channel.
    private fun discardCanMonitor(deleteArchive: Boolean = true) { return canConsoleViewModel.discardCanMonitor(deleteArchive)
    }

    /** Detaches and cancels a manual console request so its result cannot leak into a new vehicle context. */
    internal fun detachCanRequest(): Job? { return canConsoleViewModel.detachCanRequest()
    }

    /** Clears the single chronological console history and its raw capture buffer. */
    fun clearCanConsoleHistory() { return canConsoleViewModel.clearCanConsoleHistory()
    }

    /** Explicit cross-screen stop, bound to the exact console generation.
     * Never stop a replacement capture or an unrelated diagnostic job. */
    fun stopConsoleFromOtherScreen(expectedGeneration:Long) { return canConsoleViewModel.stopConsoleFromOtherScreen(expectedGeneration)
    }

    /** Cancels monitor capture; the transport sends ESC in a non-cancellable cleanup block. */
    fun stopCanMonitor() { return canConsoleViewModel.stopCanMonitor()
    }

    /** Cancellation is not completion: session restoration may still own the bus. */
    internal fun diagnosticCampaignPending(): Boolean =
        fullObdScanJob?.isCompleted == false || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            nativeFunctionalCleanup?.isCompleted == false || connectionAttemptJob?.isCompleted == false ||
            fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false

    internal fun functionalCampaignBlocked(): Boolean = diagnosticCampaignPending() ||
        canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
        detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false ||
        _liveCanMonitorState.value.let { it.isCapturing || it.isSendingRequest || it.isDoIpActive }

    /** UI-only snapshot, re-evaluated on diagnosticAdmissionRevision changes. */
    fun diagnosticAdmissionBlocked():Boolean = functionalCampaignBlocked()

    internal fun reportConsoleBusy() { return canConsoleViewModel.reportConsoleBusy()
    }

    /**
     * Public console input accepts read-only OBD directly. A raw CAN frame is
     * never transmitted here: it must pass through the session-bound explicit
     * confirmation entry point, even if another UI caller invokes this method.
     */
    fun sendCanConsoleInput(input: String) { return canConsoleViewModel.sendCanConsoleInput(input)
    }

    /**
     * A confirmation dialog must not authorize TX on a replacement adapter or
     * another vehicle. Recheck the live generation when the user confirms.
     */
    fun confirmRawCanConsoleFrame(
        input: String,
        expectedContextGeneration: Long,
        approval: EcuWriteConsentFlow.Approval
    ) { return canConsoleViewModel.confirmRawCanConsoleFrame(input, expectedContextGeneration, approval)
    }

    internal fun sendRawCanConsoleFrame(
        input: String,
        frame: com.camarodiag.gen5.data.obd.RawCanFrame,
        confirmedConsoleGeneration: Long,
        approval: EcuWriteConsentFlow.Approval
    ) { return canConsoleViewModel.sendRawCanConsoleFrame(input, frame, confirmedConsoleGeneration, approval)
    }

    /** Sends only a whitelisted, read-only SAE J1979 request; arbitrary CAN/UDS payloads are rejected. */
    fun sendSafeObdRequest(input: String) { return canConsoleViewModel.sendSafeObdRequest(input)
    }

    /** The console button and the export worker must enforce identical archive rules. */
    fun canExportCanCapture(): Boolean { return canConsoleViewModel.canExportCanCapture()
    }

    /** A failed capture is still useful to debug an adapter. This deliberately
     * exports only the bounded visible journal, not a purported complete archive. */
    fun exportRecentCanDiagnostics(snapshot: LiveCanMonitorState, epoch: Long) { return canConsoleViewModel.exportRecentCanDiagnostics(snapshot, epoch)
    }

    /** Export the latest raw CAN capture without transforming adapter output. */
    fun exportCanCapture(fileName: String) { return canConsoleViewModel.exportCanCapture(fileName)
    }

    fun inspectPhysicalRecoveryFolder(uri: Uri, identity: PhysicalRecoveryIdentity) { return calibrationViewModel.inspectPhysicalRecoveryFolder(uri, identity)
    }

    fun exportPhysicalRecoveryInspection(identity: PhysicalRecoveryIdentity,
        report: com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.Report) { return calibrationViewModel.exportPhysicalRecoveryInspection(identity, report)
    }

    fun inspectPhysicalRecoveryHistory(identity: PhysicalRecoveryIdentity, trees: List<Uri>) { return calibrationViewModel.inspectPhysicalRecoveryHistory(identity, trees)
    }

    fun exportPhysicalRecoveryHistory(report: PhysicalRecoveryHistory.Report) { return calibrationViewModel.exportPhysicalRecoveryHistory(report)
    }

    fun verifyEcuBackup(uri: Uri) { return calibrationViewModel.verifyEcuBackup(uri)
    }


    fun importCalibrationFile(uri: Uri) { return calibrationViewModel.importCalibrationFile(uri)
    }

    /** Imports a second raw BIN image and compares it byte-for-byte with the loaded reference. */
    fun importComparisonCalibrationFile(uri: Uri) { return calibrationViewModel.importComparisonCalibrationFile(uri)
    }

    /**
     * Calculates a read-only preview of physical erase-sector impact.
     * Geometry is user supplied and remains UNVERIFIED, even when the calculation succeeds.
     */
    fun previewPartialCalibrationWrite(
        regionStartAddress: Long,
        eraseBlockBytes: Int,
        programBlockBytes: Int
    ) { return calibrationViewModel.previewPartialCalibrationWrite(regionStartAddress, eraseBlockBytes, programBlockBytes)
    }

    fun exportCalibrationDefinitionTemplate(fileName: String) { return calibrationViewModel.exportCalibrationDefinitionTemplate(fileName)
    }

    /** Imports a semicolon-separated table-definition file supplied for the exact calibration image. */
    fun importCalibrationDefinitions(uri: Uri) { return calibrationViewModel.importCalibrationDefinitions(uri)
    }

    fun selectCalibrationMap(mapId: String) = calibrationViewModel.selectCalibrationMap(mapId)

    fun updateCalibrationCell(row: Int, column: Int, value: String) { return calibrationViewModel.updateCalibrationCell(row, column, value)
    }

    fun discardCalibrationTableChanges() { return calibrationViewModel.discardCalibrationTableChanges()
    }

    /** Saves edited cells to a new local BIN image. No ECU programming command is sent. */
    fun applyCalibrationTableEdits() { return calibrationViewModel.applyCalibrationTableEdits()
    }

    fun clearCalibrationFile() { return calibrationViewModel.clearCalibrationFile()
    }

    /** Exports the selected local calibration file through Android's Storage Access Framework. */
    fun exportExternalDumpPair(
        method: EcuBenchExpertPlan.AccessMethod,
        region: EcuBenchExpertPlan.MemoryRegion,
        startAddress: Long,
        originalPath: String,
        comparisonPath: String
    ) { return calibrationViewModel.exportExternalDumpPair(method, region, startAddress, originalPath, comparisonPath)
    }

    fun exportCalibrationFile(fileName: String) { return calibrationViewModel.exportCalibrationFile(fileName)
    }

    internal fun markAdapterDisconnected() = connectionViewModel.markAdapterDisconnected()
    internal var connectionAttemptGeneration: Long
        get() = connectionViewModel.connectionAttemptGeneration
        set(value) { connectionViewModel.connectionAttemptGeneration = value }
    internal val _connectionGeneration get() = connectionViewModel._connectionGeneration
    val connectionGeneration get() = connectionViewModel.connectionGeneration
    internal var pendingUsbPermissionRetry: UsbPermissionReconnectPolicy.Pending?
        get() = connectionViewModel.pendingUsbPermissionRetry
        set(value) { connectionViewModel.pendingUsbPermissionRetry = value }
    internal fun nextConnectionGeneration(): Long = connectionViewModel.nextConnectionGeneration()
    internal var connectionAttemptJob: Job?
        get() = connectionViewModel.connectionAttemptJob
        set(value) { connectionViewModel.connectionAttemptJob = value }
    internal var bluetoothDiscoveryJob: Job?
        get() = connectionViewModel.bluetoothDiscoveryJob
        set(value) { connectionViewModel.bluetoothDiscoveryJob = value }
    fun refreshUsbDevices() = connectionViewModel.refreshUsbDevices()
    fun refreshPairedDevices() = connectionViewModel.refreshPairedDevices()
    fun connectWifi(host: String, port: Int) = connectionViewModel.connectWifi(host, port)

    /** Read-only ROM inspection of a native ESP32-S3, including a blank board
     * which has no CamaroDiag product name. No vehicle adapter or flash command. */
    suspend fun inspectConnectorRom(
        device: android.hardware.usb.UsbDevice, controlId: Int, dataId: Int
    ): com.camarodiag.connectors.Esp32S3RomProbe.SecurityInfo {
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


    /** Server reads the existing owner claim and revocation status live.
     * This is eligibility only; the USB installer checks the board and image locally. */
    private suspend fun checkFirmwareOwnerEligibility(expectedUid:String):Boolean {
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

    /** First flash on a blank ESP32-S3, with the existing live Firebase owner check.
     * Only standard component checksums are used; no key or signed permit. */
    internal suspend fun firstInstallConnectorFirmware(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        directory:Uri,progress:(Int,Int)->Unit
    ){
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

    /** USB-only maintenance: no firmware key, account or publisher challenge. */
    internal suspend fun updateConnectorFirmware(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        imageUri:Uri,checksumUri:Uri,progress:(Int,Int)->Unit
    )=updateConnectorFirmwarePayload(selection,progress){app,admitted->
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
    }

    /** The same USB path for the exact GitHub release chosen by the operator.
     * The GitHub asset digest replaces a manually selected sidecar file. */
    internal suspend fun updateConnectorFirmwareFromGitHub(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        release:CamaroDiagBenchFirmwareImage,progress:(Int,Int)->Unit
    )=updateConnectorFirmwarePayload(selection,progress){app,admitted->
        check(admitted())
        val cached=CamaroDiagFirmwareBenchDownloads.stageBenchImage(app,release)
        check(admitted())
        val image=com.camarodiag.connectors.Esp32FirmwareIntegrity.readBounded(cached.inputStream(),
            com.camarodiag.connectors.Esp32FirmwareIntegrity.MAX_IMAGE_BYTES)
        check(image.size.toLong()==release.expectedSize)
        image to com.camarodiag.connectors.Esp32FirmwareIntegrity.parseSha256(release.sha256)
    }

    private suspend fun updateConnectorFirmwarePayload(
        selection:com.camarodiag.connectors.AndroidFirmwareUsbSelection,
        progress:(Int,Int)->Unit,
        payload:suspend (Application,()->Boolean)->Pair<ByteArray,ByteArray>
    ){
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

    fun discoverCamaroDiagConnector(deviceLabel: String, binary: Boolean = false) =
        connectionViewModel.discoverCamaroDiagConnector(deviceLabel, binary)
    fun captureConnectorCheckpoint(deviceLabel: String) = connectionViewModel.captureConnectorCheckpoint(deviceLabel)
    fun connectUsb(deviceLabel: String) = connectionViewModel.connectUsb(deviceLabel)
    fun selectSimulatedAdapter(preset: String) = connectionViewModel.selectSimulatedAdapter(preset)
    fun connectRealBluetooth(macAddress: String) = connectionViewModel.connectRealBluetooth(macAddress)

    fun toggleLiveStream() { return liveTelemetryViewModel.toggleLiveStream()
    }

    /** Records actual live OBD samples; demo values are deliberately excluded. */
    fun toggleLiveRecording() { return liveTelemetryViewModel.toggleLiveRecording()
    }

    fun stopLiveRecording() { return liveTelemetryViewModel.stopLiveRecording()
    }

    fun exportLiveRecording(fileName: String) { return liveTelemetryViewModel.exportLiveRecording(fileName)
    }

    internal fun captureLiveTelemetrySample(values: List<LivePidValue>) { return liveTelemetryViewModel.captureLiveTelemetrySample(values)
    }

    fun scanDtcs() { return dtcViewModel.scanDtcs()
    }

    /** Keep the prior records for an explicitly unavailable optional read mode. */
    internal fun replaceStandardDtcRecords(records: List<ObdDtc>, unavailableModes: Set<Int>) { return dtcViewModel.replaceStandardDtcRecords(records, unavailableModes)
    }

    internal fun unavailableDtcNotice(modes: Set<Int>): String? = dtcViewModel.unavailableDtcNotice(modes)

    /** Converts standard OBD DTC records once for both the quick and full scan screens. */
    internal fun mapObdDtcs(records: List<ObdDtc>): List<DiagnosticDtc> = dtcViewModel.mapObdDtcs(records)

    internal fun standardDtcDescription(code: String, isFr: Boolean): String { return dtcViewModel.standardDtcDescription(code, isFr)
    }

    fun clearDtcs(
        approval: EcuWriteConsentFlow.Approval,
        confirmedConnection: Long,
        confirmedVehicle: VehicleProfile
    ) { return dtcViewModel.clearDtcs(approval, confirmedConnection, confirmedVehicle)
    }

    /** Replace only modes positively reread after an ACK; permanent records
     * are never inferred erased, and unrelated enhanced ECU rows survive. */
    internal fun publishClearReadback(snapshot: com.camarodiag.gen5.data.obd.PhysicalObdDtcSnapshot) { return dtcViewModel.publishClearReadback(snapshot)
    }

    /** Pilotage may use only the existing read-only 2012 Camaro BCM identity path.
     * Recheck the selection and transport after the confirmation dialog. */
    fun probePilotageBody(confirmedConnection: Long, confirmedVehicle: VehicleProfile): String? { return controlViewModel.probePilotageBody(confirmedConnection, confirmedVehicle)
    }

    /** Explicit single-route identity probe. Only the already implemented
     * VIN services may run, with no arbitrary DID or fault-history request. */
    fun probeMileageRoute(route:MileageAuditEngine.Route,confirmed:Boolean) { return mileageViewModel.probeMileageRoute(route, confirmed)
    }

    /** Explicit, single-ECU read-only GMLAN candidate pass. The existing
     * enhanced diagnostic job owns the connection epoch and transport lock. */
    fun exploreMileageDids(route:MileageAuditEngine.Route,didText:String,
        displayedKm:String,notes:String,intervalText:String,confirmed:Boolean,
        includeFaultHistory:Boolean=true) { return mileageViewModel.exploreMileageDids(route, didText, displayedKm, notes, intervalText, confirmed, includeFaultHistory)
    }

    internal fun runMileageExploration(route:MileageAuditEngine.Route,didText:String,
        displayedKm:String,notes:String,intervalText:String,confirmed:Boolean,
        includeFaultHistory:Boolean,identityOnly:Boolean):String? { return mileageViewModel.runMileageExploration(route, didText, displayedKm, notes, intervalText, confirmed, includeFaultHistory, identityOnly)
    }

    fun stopMileageExploration() { return mileageViewModel.stopMileageExploration()
    }

    /** Only the active BCM identity probe can be stopped from Pilotage. */
    fun stopPilotageBodyProbe(confirmedConnection:Long,confirmedVehicle:VehicleProfile) { return controlViewModel.stopPilotageBodyProbe(confirmedConnection, confirmedVehicle)
    }

    /** Local history is a past observation, never a new ECU exchange.
     * The account and vehicle scope are independent of OBD availability. */
    fun restoreMileageExploration() { return mileageViewModel.restoreMileageExploration()
    }

    /** Select a past route before preparing its after-drive DID capture.
     * The selected pass does not create any live transport activity. */
    fun selectMileageHistoryCapture(startedAtMs:Long,route:MileageAuditEngine.Route) { return mileageViewModel.selectMileageHistoryCapture(startedAtMs, route)
    }

    /** Snapshot export, not a scan: include unavailable routes and old evidence
     * even if no diagnostic adapter is currently attached. */
    fun exportMileageRouteInventory() { return mileageViewModel.exportMileageRouteInventory()
    }

    fun exportMileageExploration(jsonl:Boolean=false) { return mileageViewModel.exportMileageExploration(jsonl)
    }

    fun stopMileageAudit() { return mileageViewModel.stopMileageAudit()
    }

    fun runMileageAudit(): Boolean { return mileageViewModel.runMileageAudit()
    }

    /** Executes a complete, standards-based read-only OBD-II scan on the connected Camaro. */

    /** Local functional tests use the rights already resolved for this account.
     * No Firebase request, token refresh or adapter-dependent authentication.
     * Remote operations and official first flash retain their server checks.
     */
    internal fun confirmFunctionalTestOwner(expectedUid: String): Boolean =
        authenticatedAccountUid == expectedUid &&
            FirebaseAuth.getInstance().currentUser?.uid == expectedUid &&
            currentAccess().permitsOwnerTests()


    /** Explicit online diagnostic, not tied to the OBD transport. */
    fun canRunFirebaseTests(uid: String): Boolean = confirmFunctionalTestOwner(uid)

    fun runNativeFreezeFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorFreezeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) { return functionalTestsViewModel.runNativeFreezeFunctionalTest(device, requested, keyUri, confirmedConnection, confirmedVehicle)
    }

    fun runNativeMaintenanceFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorMaintenanceCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) { return functionalTestsViewModel.runNativeMaintenanceFunctionalTest(device, requested, keyUri, confirmedConnection, confirmedVehicle)
    }

    fun runNativeLiveFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) { return functionalTestsViewModel.runNativeLiveFunctionalTest(device, requested, keyUri, confirmedConnection, confirmedVehicle)
    }

    fun runNativeUsbFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) = functionalTestsViewModel.runNativeUsbFunctionalTest(device, target, keyUri, confirmedConnection, confirmedVehicle)

    fun runNativeUsbObdScan(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) { return obdScanViewModel.runNativeUsbObdScan(device, target, keyUri, confirmedConnection, confirmedVehicle)
    }

    internal fun runNativeUsbCampaign(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile, publishScan:Boolean
    ) {
        if (!target.valid || target.connectionGeneration != maxOf(1L,confirmedConnection) ||
            confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            target.vehicle != confirmedVehicle.vin || target.connector != device.deviceName) return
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
        val approved = target.copy(connectionGeneration=connection)
        val execution = ++functionalTestGeneration
        fun current() = isCurrentAccountGeneration(account) && execution == functionalTestGeneration &&
            connection == connectionAttemptGeneration && confirmedVehicle == _vehicle.value &&
            confirmFunctionalTestOwner(owner)
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            if (!confirmFunctionalTestOwner(owner) || !current()) {
                if(publishScan&&current()) _obdScanMessage.value=localizedContext.getString(R.string.functional_tests_denied)
                return@launch
            }
            if(publishScan&&!hasPremiumLicense()) return@launch
            val context = getApplication<Application>()
            val usb = context.getSystemService(android.hardware.usb.UsbManager::class.java) ?: return@launch
            _functionalTestState.value = FunctionalTestState(running=true,startedAtMillis=System.currentTimeMillis(),
                protocol=FunctionalProtocol.J1979,checks=NativeUsbFunctionalEvidence.initial(),
                context=FunctionalTestContext(confirmedVehicle.vin,device.deviceName,"NATIVE_USB_CU1",connection))
            if(publishScan) {
                _isObdScanning.value=true
                _obdScanReport.value=null
                _obdScanMessage.value=null
            }
            beginBusyOperation()
            try {
                val json = withContext(Dispatchers.IO) {
                    check(current() && usb.hasPermission(device))
                    val key = ByteArray(32)
                    try {
                        val input = context.contentResolver.openInputStream(keyUri) ?: error("Credential unavailable")
                        java.io.DataInputStream(input).use {
                            it.readFully(key)
                            check(it.read() == -1)
                        }
                        check(current())
                        val accountKey = MessageDigest.getInstance("SHA-256").digest(owner.toByteArray(Charsets.UTF_8))
                            .joinToString("") { "%02x".format(it) }
                        val folder = File(context.filesDir,"native-usb-evidence-" + accountKey)
                        check(folder.isDirectory || folder.mkdirs())
                        val result = com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.run(
                            usb,device,approved,key,folder,com.camarodiag.gen5.BuildConfig.VERSION_NAME
                        ) { generation -> generation == connection && current() }
                        JSONObject(result.report.readText(Charsets.UTF_8))
                    } finally { key.fill(0) }
                }
                if (current()) {
                    val result = NativeUsbFunctionalEvidence.results(_functionalTestState.value,json)
                    val complete = json.optBoolean("capture_integrity_verified") &&
                        json.optJSONObject("summary")?.optString("end") == "COMPLETE" &&
                        result.context?.observedVin == confirmedVehicle.vin
                    _functionalTestState.value = result.copy(error=if (complete) null else
                        localizedContext.getString(R.string.functional_native_usb_incomplete))
                    if(publishScan&&hasPremiumLicense()) {
                        val scan=NativeUsbObdScanProjection.project(json,confirmedVehicle.vin,approved.tx,approved.rx,approved.extended)
                        _obdScanReport.value=scan
                        // A single-ECU capture must not replace global DTCs, establish
                        // an active connection or authorize Camaro-specific operations.
                        _obdScanMessage.value=localizedContext.getString(when {
                            scan==null -> R.string.functional_native_usb_scan_rejected
                            complete -> R.string.functional_native_usb_scan_complete
                            else -> R.string.functional_native_usb_scan_partial
                        })
                    }
                }
            } catch (cancelled: CancellationException) {
                if(publishScan&&isCurrentAccountGeneration(account)&&connection==connectionAttemptGeneration)
                    _obdScanMessage.value=localizedContext.getString(R.string.functional_tests_cancelled)
                throw cancelled
            }
            catch (_: Exception) {
                if(publishScan&&current()) _obdScanMessage.value=localizedContext.getString(R.string.functional_native_usb_scan_rejected)
                if (current()) _functionalTestState.update {
                    it.copy(error=localizedContext.getString(R.string.functional_native_usb_incomplete))
                }
            } finally {
                endBusyOperation()
                if(publishScan&&isCurrentAccountGeneration(account)) _isObdScanning.value=false
                if (execution == functionalTestGeneration && isCurrentAccountGeneration(account))
                    _functionalTestState.update { it.copy(running=false,finishedAtMillis=System.currentTimeMillis(),
                        error=if (current()) it.error else localizedContext.getString(R.string.functional_tests_cancelled)) }
            }
        }
        functionalTestJob = job
        nativeFunctionalCleanup = job
        job.start()
    }

    /** Independent of OBD state, vehicle selection and any running physical test.
     * Does not replace or cancel the existing vehicle campaign or its evidence. */
    fun runLocalAccountChecks(): List<FunctionalTestCheck> {
        val access = currentAccess()
        return FunctionalTestPlanner.accountChecks(access)
    }

    fun runFunctionalTests(protocol: FunctionalProtocol? = null, doIpTarget: DoIpFunctionalTarget? = null) { return functionalTestsViewModel.runFunctionalTests(protocol, doIpTarget)
    }

    /** Pilotage and owner recipes share one exclusive, consent-bound active test path.
     * An adapter candidate is not proof that the ECU implements the EVAP routine. */
    fun canRunPilotageEvap(): Boolean = controlViewModel.canRunPilotageEvap()

    fun canRunFunctionalEvapTest(): Boolean = functionalTestsViewModel.canRunFunctionalEvapTest()

    fun functionalLegacyMutationProtocol(): Int? = functionalTestsViewModel.functionalLegacyMutationProtocol()

    fun functionalLiveProtocol(): Int? = functionalTestsViewModel.functionalLiveProtocol()

    fun runFunctionalNetwork(requested: com.camarodiag.gen5.data.obd.J1979NetworkPlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) { return functionalTestsViewModel.runFunctionalNetwork(requested, confirmedConnection, confirmedVehicle)
    }

    /** Native counterpart of the former Python physical scan command. The
     * selected responder must come from this connection's observed discovery.
     * The existing Android driver owns the exclusive transport and receipt. */
    fun runFunctionalPhysicalScan(target:com.camarodiag.gen5.data.obd.J1979LiveTarget,
        budgetMs:Long,confirmedConnection:Long,confirmedVehicle:VehicleProfile) { return functionalTestsViewModel.runFunctionalPhysicalScan(target, budgetMs, confirmedConnection, confirmedVehicle)
    }

    fun runFunctionalFreeze(requested: com.camarodiag.gen5.data.obd.J1979FreezePlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) { return functionalTestsViewModel.runFunctionalFreeze(requested, confirmedConnection, confirmedVehicle)
    }

    fun runFunctionalLive(requested: com.camarodiag.gen5.data.obd.J1979LivePlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) { return functionalTestsViewModel.runFunctionalLive(requested, confirmedConnection, confirmedVehicle)
    }

    fun runFunctionalLegacyRead(target: com.camarodiag.gen5.data.obd.LegacyReadTarget,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) { return functionalTestsViewModel.runFunctionalLegacyRead(target, confirmedConnection, confirmedVehicle)
    }

    fun runFunctionalLegacyMutation(target: com.camarodiag.gen5.data.obd.LegacyMutationTarget,
        approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long, confirmedVehicle: VehicleProfile) { return functionalTestsViewModel.runFunctionalLegacyMutation(target, approval, confirmedConnection, confirmedVehicle)
    }

    fun runFunctionalEvapTest(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile) = functionalTestsViewModel.runFunctionalEvapTest(approval, confirmedConnection, confirmedVehicle)

    fun runFunctionalClearTest(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile) = functionalTestsViewModel.runFunctionalClearTest(approval, confirmedConnection, confirmedVehicle)

    internal fun runFunctionalObdMutation(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile, clear: Boolean) { return functionalTestsViewModel.runFunctionalObdMutation(approval, confirmedConnection, confirmedVehicle, clear)
    }

    fun cancelFunctionalTests() { return functionalTestsViewModel.cancelFunctionalTests()
    }

    fun exportFunctionalTests(fileName: String) { return functionalTestsViewModel.exportFunctionalTests(fileName)
    }

    internal var functionalCatalogueJob: Job?
        get() = functionalTestsViewModel.functionalCatalogueJob
        set(value) { functionalTestsViewModel.functionalCatalogueJob = value }

    fun projectFunctionalCatalogue(catalogue: Uri, reference: Uri, report: Uri, referencePin: String,
                                   confirmedConnection: Long, confirmedVehicle: VehicleProfile, projection:Uri?=null, csv:Boolean=false) { return functionalTestsViewModel.projectFunctionalCatalogue(catalogue, reference, report, referencePin, confirmedConnection, confirmedVehicle, projection, csv)
    }

    fun inspectFunctionalNativeLivePrefix(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) = functionalTestsViewModel.inspectFunctionalNativeLivePrefix(source, confirmedConnection, confirmedVehicle)

    fun inspectFunctionalNativeMaintenance(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) = functionalTestsViewModel.inspectFunctionalNativeMaintenance(source, confirmedConnection, confirmedVehicle)

    fun inspectFunctionalNativeMaintenancePrefix(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) = functionalTestsViewModel.inspectFunctionalNativeMaintenancePrefix(source, confirmedConnection, confirmedVehicle)

    fun verifyFunctionalNativeFreezePrefix(capture: Uri,report: Uri,
                                           confirmedConnection: Long,confirmedVehicle: VehicleProfile) { return functionalTestsViewModel.verifyFunctionalNativeFreezePrefix(capture, report, confirmedConnection, confirmedVehicle)
    }

    fun compareFunctionalNativeScalar(requested:List<Uri>,tx:Int,rx:Int,extended:Boolean,
        confirmedConnection:Long,confirmedVehicle:VehicleProfile,candidate:Uri?=null) { return functionalTestsViewModel.compareFunctionalNativeScalar(requested, tx, rx, extended, confirmedConnection, confirmedVehicle, candidate)
    }

    fun verifyFunctionalNativeScalar(capture: Uri,report: Uri,
                                           confirmedConnection: Long,confirmedVehicle: VehicleProfile,raw:Boolean=false,csv:Boolean=false) = functionalTestsViewModel.verifyFunctionalNativeScalar(capture, report, confirmedConnection, confirmedVehicle, raw, csv)

    fun verifyFunctionalNativeMaintenance(capture:Uri,report:Uri,confirmedConnection:Long,
        confirmedVehicle:VehicleProfile,prefix:Boolean) = functionalTestsViewModel.verifyFunctionalNativeMaintenance(capture, report, confirmedConnection, confirmedVehicle, prefix)

    fun verifyFunctionalNativeLivePrefix(capture:Uri,report:Uri,confirmedConnection:Long,confirmedVehicle:VehicleProfile,prefix:Boolean=true) = functionalTestsViewModel.verifyFunctionalNativeLivePrefix(capture, report, confirmedConnection, confirmedVehicle, prefix)

    internal fun verifyFunctionalNativeEvidence(capture:Uri,report:Uri,confirmedConnection:Long,
        confirmedVehicle:VehicleProfile,raw:Boolean,maintenance:Boolean,prefix:Boolean,csv:Boolean=false,livePrefix:Boolean=false,liveComplete:Boolean=false) { return functionalTestsViewModel.verifyFunctionalNativeEvidence(capture, report, confirmedConnection, confirmedVehicle, raw, maintenance, prefix, csv, livePrefix, liveComplete)
    }

    fun inspectFunctionalNativeFreezePrefix(source: Uri,confirmedConnection: Long,
                                            confirmedVehicle: VehicleProfile) = functionalTestsViewModel.inspectFunctionalNativeFreezePrefix(source, confirmedConnection, confirmedVehicle)

    fun inspectFunctionalNativeLiveComplete(source:Uri,confirmedConnection:Long,confirmedVehicle:VehicleProfile) = functionalTestsViewModel.inspectFunctionalNativeLiveComplete(source, confirmedConnection, confirmedVehicle)

    internal fun inspectFunctionalNativeFile(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile,
                                            maintenance: Boolean,interrupted:Boolean=false,freeze:Boolean=false,liveComplete:Boolean=false) { return functionalTestsViewModel.inspectFunctionalNativeFile(source, confirmedConnection, confirmedVehicle, maintenance, interrupted, freeze, liveComplete)
    }

    fun exportFunctionalNativeScalar(csv:Boolean) { return functionalTestsViewModel.exportFunctionalNativeScalar(csv)
    }

    fun exportFunctionalNativeLiveCsv() { return functionalTestsViewModel.exportFunctionalNativeLiveCsv()
    }

    fun exportFunctionalLiveCsv() { return functionalTestsViewModel.exportFunctionalLiveCsv()
    }

    /** Read-only snapshot of the ECU page. Generic responders remain separate
     * from predicted OEM topology; anonymous Mode 09 names are not assigned to IDs. */
    fun exportModuleInventory(epoch: Long, scan: ObdScanReport?, topology: List<EcuModule>, responders: List<String>) { return modulesViewModel.exportModuleInventory(epoch, scan, topology, responders)
    }

    fun exportFullObdScan(report: ObdScanReport) { return obdScanViewModel.exportFullObdScan(report)
    }

    fun canStopFullObdScan(): Boolean = obdScanViewModel.canStopFullObdScan()

    /** Cancel only the standard OBD scan. Keep the job reservation until the
     * adapter/session cleanup has finished; never cancel a different campaign. */
    fun stopFullObdScan() { return obdScanViewModel.stopFullObdScan()
    }

    fun runFullObdScan() { return obdScanViewModel.runFullObdScan()
    }

    fun saveCurrentSession() {
        if (!requirePremiumLicense()) return
        // Capture the identity and evidence at the user's action, never after
        // a queued coroutine may have crossed a Firebase account switch.
        val ownerUid = authenticatedAccountUid ?: return
        val exportGeneration = accountSessionGeneration
        val v = _vehicle.value
        val report = _mileageReport.value
        val selectedReport = report?.let { MileageAuditEngine.forSelectedVehicle(v.vin, it) }
        val adapterName = _adapter.value.deviceName
        val diagnosticCodes = _dtcs.value.map { it.code }
        viewModelScope.launch {
            try {
                if (authenticatedAccountUid != ownerUid) return@launch
                val entity = SavedSessionEntity(
                    ownerUid = ownerUid,
                    timestamp = System.currentTimeMillis(),
                    vehicleLabel = "${v.modelYear} Camaro ${v.engine.rpo} (${v.market.code})",
                    vin = v.vin,
                    adapterName = adapterName,
                    dtcSummary = if (diagnosticCodes.isEmpty()) "0 DTC" else diagnosticCodes.joinToString(", "),
                    mileageSummary = selectedReport?.let {
                        localizedMileageSummaryForStorage(it)
                    } ?: localizedContext.getString(R.string.mileage_audit_not_run),
                    hasMileageDiscrepancy = selectedReport?.hasDiscrepancy ?: false,
                    maxDeltaKm = selectedReport?.maxDeltaKm ?: 0.0
                )
                if (authenticatedAccountUid != ownerUid ||
                    !isCurrentAccountGeneration(exportGeneration) || !hasPremiumLicense()) return@launch
                val backup = JSONObject()
                    .put("schema", "camarodiag-diagnostic-session-v1")
                    .put("timestamp", entity.timestamp)
                    .put("vehicle", entity.vehicleLabel)
                    .put("vin", entity.vin)
                    .put("adapter", entity.adapterName)
                    .put("dtcs", JSONArray(diagnosticCodes))
                    .put("mileageAuditPerformed", report != null)
                    .put("mileageEvidence", report?.let { MileageSessionEvidenceJson.encode(v.vin, it) } ?: JSONObject.NULL)
                    .put("mileageSummary", entity.mileageSummary)
                    .put("hasMileageDiscrepancy", entity.hasMileageDiscrepancy)
                    .put("maxDeltaKm", entity.maxDeltaKm)
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_session_${entity.timestamp}.json", "application/json",
                    category = CamaroDiagExportStorage.Category.DIAGNOSTIC_SESSIONS, beforePublish = { check(authenticatedAccountUid == ownerUid &&
                        isCurrentAccountGeneration(exportGeneration) && hasPremiumLicense()) }
                ) { it.write(backup.toString(2).toByteArray(Charsets.UTF_8)) }
                if (authenticatedAccountUid != ownerUid ||
                    !isCurrentAccountGeneration(exportGeneration) || !hasPremiumLicense()) return@launch
                sessionDao.insertSession(entity)
                if (isCurrentAccountGeneration(exportGeneration)) {
                    _connectionMessage.value = localizedContext.getString(R.string.msg_session_saved) +
                        "\n" + savedPath
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _connectionMessage.value = localizedContext.getString(R.string.msg_session_save_failed)
            }
        }
    }

    fun deleteSavedSession(session: SavedSessionEntity) {
        val ownerUid = authenticatedAccountUid ?: return
        if (session.ownerUid != ownerUid) return
        viewModelScope.launch {
            try {
                if (authenticatedAccountUid != ownerUid) return@launch
                sessionDao.deleteSessionForOwner(session.id, ownerUid)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _connectionMessage.value = localizedContext.getString(R.string.msg_session_delete_failed)
            }
        }
    }

    internal fun refreshTopologyAndDefaults(runInitialScans: Boolean = false) { return modulesViewModel.refreshTopologyAndDefaults(runInitialScans)
    }

    internal fun startLiveTelemetryLoop() { return liveTelemetryViewModel.startLiveTelemetryLoop()
    }

    override fun onCleared() {
        OwnerObdServiceGate.cancel(ownerObdSimulator,clear=true)
        nextConnectionGeneration()
        val activeJobs = (canConsoleViewModel.takeJobsForShutdown() +
            listOfNotNull(connectionAttemptJob, bluetoothDiscoveryJob)).distinct()
        connectionAttemptJob = null
        bluetoothDiscoveryJob = null
        activeJobs.forEach(Job::cancel)
        consoleEventJournal.dispose()
        if (activeJobs.isEmpty()) {
            obdManager.disconnect()
        } else {
            val remainingJobs = java.util.concurrent.atomic.AtomicInteger(activeJobs.size)
            activeJobs.forEach { job ->
                job.invokeOnCompletion {
                    if (remainingJobs.decrementAndGet() == 0) obdManager.disconnect()
                }
            }
        }
        super.onCleared()
    }
}
