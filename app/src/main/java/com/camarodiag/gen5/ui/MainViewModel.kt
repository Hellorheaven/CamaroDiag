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
import com.camarodiag.gen5.data.obd.DiagnosticRouteSelector
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import com.google.firebase.auth.FirebaseAuth
import com.camarodiag.gen5.auth.AccountAccessSnapshot
import com.camarodiag.gen5.auth.LicenseLevel
import com.camarodiag.gen5.auth.LicenseRolloutConfig
import com.camarodiag.gen5.auth.AccountStorageKeys
import com.camarodiag.gen5.data.obd.CamaroUdsProtocol
import com.camarodiag.gen5.data.obd.Obd2FeatureEngine
import com.camarodiag.gen5.data.obd.CalibrationFileInspector
import com.camarodiag.gen5.data.obd.CalibrationFileFormat
import com.camarodiag.gen5.data.obd.CalibrationFileInspection
import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import com.camarodiag.gen5.data.obd.EcuBackupArchive
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.EcuBackupManifest
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory
import com.camarodiag.gen5.data.obd.Lfx2012FuelHistoryWindow
import com.camarodiag.gen5.data.obd.Lfx2012FuelHistoryCsv
import com.camarodiag.gen5.data.obd.Lfx2012FuelHistoryExportPolicy
import com.camarodiag.gen5.data.obd.EcuExternalDumpPair
import com.camarodiag.gen5.data.obd.EcuBenchExpertPlan
import com.camarodiag.gen5.data.obd.EcuPartialWritePlanner
import com.camarodiag.gen5.data.obd.J2534LiveMemoryBackup
import com.camarodiag.gen5.data.obd.CalibrationTableCodec
import com.camarodiag.gen5.data.obd.ObdbCamaroSignalSet
import com.camarodiag.gen5.data.obd.CamaroSignalCatalog
import com.camarodiag.gen5.data.obd.toDiagnosticDtc
import com.camarodiag.gen5.data.obd.UdsDtcFilter
import com.camarodiag.gen5.data.obd.UdsDtcReport
import com.camarodiag.gen5.data.obd.UdsDtcCountReport
import com.camarodiag.gen5.data.obd.DecodedUdsDtcRecord
import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdTransportFailurePolicy
import com.camarodiag.gen5.data.obd.ObdTransportDisconnectedException
import com.camarodiag.gen5.data.obd.ObdSupersededSessionException
import com.camarodiag.gen5.data.obd.CanTraceAnalyzer
import com.camarodiag.gen5.data.obd.CanTraceAnalysisReport
import com.camarodiag.gen5.data.obd.SafeObdRequestPolicy
import com.camarodiag.gen5.data.obd.RawCanFrameParser
import com.camarodiag.gen5.data.obd.SafeRawCanTransmitPolicy
import com.camarodiag.gen5.data.obd.CanConsoleRecordParser
import com.camarodiag.gen5.data.obd.CanConsoleCapabilityPolicy
import com.camarodiag.gen5.data.obd.EcuWriteConsentFlow
import com.camarodiag.gen5.data.obd.DoIpClientTls
import com.camarodiag.gen5.data.obd.DoIpClientCertificateSelection
import com.camarodiag.gen5.data.obd.DoIpClientCertificateException
import com.camarodiag.gen5.data.obd.CanConsoleDiagnosticStatus
import com.camarodiag.gen5.data.obd.CanAdapterRestorationException
import com.camarodiag.gen5.data.obd.CanConsoleDisplayFilter
import com.camarodiag.gen5.data.obd.CanConsoleStreamFramer
import com.camarodiag.gen5.data.obd.CanCaptureArchiveWriteException
import com.camarodiag.gen5.data.obd.CanConsoleRawArchiveWriter
import com.camarodiag.gen5.data.obd.J2534BridgeConnectionForm
import com.camarodiag.gen5.data.obd.AdapterEndpointPreflight
import com.camarodiag.gen5.data.obd.AdapterConnectionFailurePolicy
import com.camarodiag.gen5.data.obd.UsbPermissionResultBus
import com.camarodiag.gen5.data.obd.UsbPermissionReconnectPolicy
import com.camarodiag.gen5.data.obd.CanConsolePhysicalExchangeException
import com.camarodiag.gen5.data.obd.CanConsolePhysicalExchangeCancelled
import com.camarodiag.gen5.data.obd.CanConsoleExportPolicy
import com.camarodiag.gen5.data.obd.ObservedCanId
import com.camarodiag.gen5.data.obd.ParsedCanConsoleRecord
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

data class CanConsoleHistoryEntry(
    val id: Long,
    val direction: String,
    val timestampMillis: Long,
    val content: String,
    val succeeded: Boolean = true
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

enum class CanCapturePhase { PREPARING, MONITORING, RESTORING }

data class LiveCanMonitorState(
    val isCapturing: Boolean = false,
    val isDoIpActive: Boolean = false,
    val bitrate: Int = 500_000,
    /** Explicit passive CAN framing selection, not inferred from bitrate alone. */
    val monitorCan29Bit: Boolean = false,
    val autoCanProfile: Boolean = true,
    val autoCanProfileFailed: Boolean = false,
    /** A failed automatic probe stays disabled until the connection context is reset. */
    val autoCanProfileLocked: Boolean = false,
    val autoCanProfileConfirmed: Boolean = false,
    val rawText: String = "",
    /** Number of physically parsed frames in this capture, independent of the
     * bounded 300-event UI window and truncated raw trace preview. */
    val receivedFrameCount: Long = 0L,
    val report: CanTraceAnalysisReport? = null,
    val isSendingRequest: Boolean = false,
    val consoleHistory: List<CanConsoleHistoryEntry> = emptyList(),
    val observedCanIds: Set<ObservedCanId> = emptySet(),
    val rawArchiveFailed: Boolean = false,
    val captureArchiveRequired: Boolean = false,
    /** Definitive monitor refusal for this capture only; not cumulative journal history. */
    val passiveMonitorCommandRejected: Boolean = false,
    /** Invalidates any CAN TX confirmation opened under an older adapter or vehicle. */
    val consoleContextGeneration: Long = 0L,
    val message: String? = null,
    val capturePhase: CanCapturePhase = CanCapturePhase.PREPARING
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsPreferences = application.getSharedPreferences("camarodiag_settings", Context.MODE_PRIVATE)
    private val obdManager = BluetoothObdManager(application)
    @Volatile private var authenticatedAccountUid: String? = FirebaseAuth.getInstance().currentUser?.uid
    @Volatile private var accessSnapshot = AccountAccessSnapshot()

    private fun currentAccess(): AccountAccessSnapshot =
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

    private val currentLicenseLevel: LicenseLevel get() = currentAccess().level
    private val currentSimulationProfile get() = currentAccess().profile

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
            gmlanIdentityGeneration++
            gmlanIdentityJob?.cancel()
            memoryCaptureGeneration++
            memoryCaptureJob?.cancel()
            calibrationIdentityGeneration++
            calibrationIdentityJob?.cancel()
            invalidateFuelHistoryForConnectionChange()
            flexFuelArchiveContextGeneration++
            flexFuelArchiveJob?.cancel()
            _flexFuelArchive.value = FlexFuelArchiveState()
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

    private fun hasPremiumLicense(): Boolean =
        currentAccess().permitsPremium(LicenseRolloutConfig.ENABLED)

    private fun requirePremiumLicense(): Boolean {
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

    private fun hasMatchingPhysicalCamaro(): Boolean =
        !obdManager.isDemoMode && !obdManager.isSimulationActive &&
            VehicleVinMatcher.admitsCamaroSpecificRead(_vehicle.value.vin, _observedStandardVin.value)

    private fun requireMatchingPhysicalCamaro(): Boolean {
        if (hasMatchingPhysicalCamaro()) return true
        _connectionMessage.value = localizedContext.getString(R.string.msg_gm_identity_required)
        return false
    }

    @Volatile private var accountSessionGeneration: Long = 0L
    private fun isCurrentAccountGeneration(started: Long): Boolean =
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
    private fun accountVehiclePreferences(
        ownerUid: String? = authenticatedAccountUid
    ): android.content.SharedPreferences =
        getApplication<Application>().getSharedPreferences(
            AccountStorageKeys.garageName(ownerUid),
            Context.MODE_PRIVATE
        )

    private fun selectedVehiclePreference(): String? =
        accountVehiclePreferences().getString("selected_vehicle_id", null)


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
        traceAnalysisJob?.cancel()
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
        flexFuelArchiveJob?.cancel()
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
    @Volatile private var camaroSignalCatalog: CamaroSignalCatalog? = null
    private val sessionDao = DiagnosticDatabase.getInstance(application).sessionDao()

    private val _language = MutableStateFlow(
        AppLanguage.entries.firstOrNull { it.code == settingsPreferences.getString("language", null) }
            ?: AppLanguage.fromLocale(application.resources.configuration.locales[0])
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()
    private val localizedContext: Context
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

    private val _vehicle = MutableStateFlow(loadVehicleProfile())
    val vehicle: StateFlow<VehicleProfile> = _vehicle.asStateFlow()

    private val _adapter = MutableStateFlow(AdapterCapabilities())
    val adapter: StateFlow<AdapterCapabilities> = _adapter.asStateFlow()

    private val _lastConnectionProfile = MutableStateFlow(loadLastConnectionProfile())
    val lastConnectionProfile: StateFlow<SavedObdConnectionProfile?> = _lastConnectionProfile.asStateFlow()

    private val _savedVehicles = MutableStateFlow(loadSavedVehicleProfiles())
    val savedVehicles: StateFlow<List<SavedVehicleProfile>> = _savedVehicles.asStateFlow()

    private val _selectedSavedVehicleId = MutableStateFlow(selectedVehiclePreference())
    val selectedSavedVehicleId: StateFlow<String?> = _selectedSavedVehicleId.asStateFlow()

    private val _legacyVehicleImportAvailable = MutableStateFlow(canImportLegacyVehicles())
    val legacyVehicleImportAvailable: StateFlow<Boolean> = _legacyVehicleImportAvailable.asStateFlow()

    private fun canImportLegacyVehicles(): Boolean {
        if (authenticatedAccountUid == null) return false
        if (settingsPreferences.contains("legacy_vehicles_claimed_uid")) return false
        return loadSavedVehicleProfiles(
            settingsPreferences.getString("saved_vehicle_profiles", "[]").orEmpty()
        ).isNotEmpty() ||
            settingsPreferences.contains("vehicle_vin") ||
            settingsPreferences.contains("vehicle_year")
    }

    private fun refreshLegacyImportAvailability() {
        val uid = authenticatedAccountUid ?: return
        viewModelScope.launch {
            val hasHistory = runCatching { sessionDao.countUnassignedSessions() > 0 }.getOrDefault(false)
            if (authenticatedAccountUid == uid &&
                !settingsPreferences.contains("legacy_vehicles_claimed_uid")
            ) {
                _legacyVehicleImportAvailable.value = canImportLegacyVehicles() || hasHistory
            }
        }
    }

    /** The unassigned garage remains untouched until the user claims it. */
    private var legacyImportInProgress = false

    fun importLegacyVehicles() {
        val uid = authenticatedAccountUid ?: return
        val importGeneration = accountSessionGeneration
        if (legacyImportInProgress || settingsPreferences.contains("legacy_vehicles_claimed_uid")) return
        legacyImportInProgress = true
        _legacyVehicleImportAvailable.value = false
        val legacy = loadSavedVehicleProfiles(
            settingsPreferences.getString("saved_vehicle_profiles", "[]").orEmpty()
        )
        viewModelScope.launch {
            try {
                val historyCount = sessionDao.countUnassignedSessions()
                // A sign-out or account switch while Room is loading must not
                // assign unclaimed legacy data to a stale identity.
                if (authenticatedAccountUid != uid ||
                    accountSessionGeneration != importGeneration
                ) return@launch
                val hasLegacyCurrentVehicle = settingsPreferences.contains("vehicle_vin") ||
                    settingsPreferences.contains("vehicle_year")
                if (legacy.isEmpty() && historyCount == 0 && !hasLegacyCurrentVehicle) return@launch
                // Keep retries idempotent: a partial import must never create
                // duplicate vehicles when Room or settings persistence fails.
                val existing = loadSavedVehicleProfiles(
                    accountVehiclePreferences(uid).getString("saved_vehicle_profiles", "[]").orEmpty()
                )
                val ids = existing.mapTo(mutableSetOf()) { it.id }
                val imported = legacy.filter { profile -> ids.add(profile.id) }
                val oldCurrent = if (hasLegacyCurrentVehicle) {
                    loadVehicleProfile(settingsPreferences)
                } else null
                val missingCurrent = oldCurrent?.takeUnless { vehicle ->
                    val stableId = UUID.nameUUIDFromBytes(
                        "legacy-current:$uid:${vehicle.modelYear}:${vehicle.engine}:${vehicle.transmission}:${vehicle.market}:${vehicle.vin}".toByteArray(Charsets.UTF_8)
                    ).toString()
                    (existing + imported).any { it.id == stableId ||
                        (vehicle.vin.isNotBlank() && it.vehicle.vin.equals(vehicle.vin, ignoreCase = true)) }
                }
                val currentProfile = missingCurrent?.let { vehicle ->
                    SavedVehicleProfile(
                        id = UUID.nameUUIDFromBytes(
                            "legacy-current:$uid:${vehicle.modelYear}:${vehicle.engine}:${vehicle.transmission}:${vehicle.market}:${vehicle.vin}".toByteArray(Charsets.UTF_8)
                        ).toString(),
                        name = localizedContext.getString(R.string.saved_vehicle_legacy_default_name),
                        vehicle = vehicle,
                        requiresReview = true
                    )
                }
                val merged = existing + imported + listOfNotNull(currentProfile)
                if (!persistSavedVehicleProfiles(merged, ownerUid = uid, durable = true)) {
                    throw IllegalStateException("Unable to persist imported garage")
                }
                // Claim the historical Room rows only after the destination garage
                // is persisted; a failure remains retryable without duplicates.
                // Do not claim history if the account changed during preparation.
                if (authenticatedAccountUid != uid ||
                    accountSessionGeneration != importGeneration
                ) return@launch
                sessionDao.claimUnassignedSessions(uid)
                settingsPreferences.edit(commit = true) { putString("legacy_vehicles_claimed_uid", uid) }
                if (authenticatedAccountUid == uid) {
                    _savedVehicles.value = merged
                    _legacyVehicleImportAvailable.value = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _connectionMessage.value =
                    localizedContext.getString(R.string.msg_session_save_failed)
            } finally {
                legacyImportInProgress = false
                if (authenticatedAccountUid == uid &&
                    !settingsPreferences.contains("legacy_vehicles_claimed_uid")
                ) {
                    refreshLegacyImportAvailability()
                }
            }
        }
    }

    private val _pairedDevices = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val pairedDevices: StateFlow<List<Pair<String, String>>> = _pairedDevices.asStateFlow()
    private val _usbDevices = MutableStateFlow<List<String>>(emptyList())
    val usbDevices: StateFlow<List<String>> = _usbDevices.asStateFlow()

    private val _connectionMessage = MutableStateFlow<String?>(null)
    val connectionMessage: StateFlow<String?> = _connectionMessage.asStateFlow()

    private val _connectionLossMessage = MutableStateFlow<String?>(null)
    val connectionLossMessage: StateFlow<String?> = _connectionLossMessage.asStateFlow()

    fun dismissConnectionLoss() {
        _connectionLossMessage.value = null
    }

    private fun reportConnectionLoss(error: Throwable) {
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
    private fun admissionChanged(job:Job?) {
        _diagnosticAdmissionRevision.update { it+1L }
        if(job!=null) job.invokeOnCompletion { _diagnosticAdmissionRevision.update { it+1L } }
    }

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()
    private var activeBusyOperations = 0

    private fun beginBusyOperation() {
        activeBusyOperations += 1
        _isBusy.value = true
    }

    private fun endBusyOperation() {
        activeBusyOperations = (activeBusyOperations - 1).coerceAtLeast(0)
        _isBusy.value = activeBusyOperations > 0
    }

    private val _functionalTestState = MutableStateFlow(FunctionalTestState())
    val functionalTestState: StateFlow<FunctionalTestState> = _functionalTestState.asStateFlow()
    @Volatile private var functionalTestJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var functionalTestGeneration: Long = 0L
    @Volatile private var nativeFunctionalCleanup: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }

    private val _modules = MutableStateFlow<List<EcuModule>>(emptyList())
    val modules: StateFlow<List<EcuModule>> = _modules.asStateFlow()

    private val _dtcs = MutableStateFlow<List<DiagnosticDtc>>(emptyList())
    val dtcs: StateFlow<List<DiagnosticDtc>> = _dtcs.asStateFlow()

    private val _livePids = MutableStateFlow<List<LivePidValue>>(emptyList())
    val livePids: StateFlow<List<LivePidValue>> = _livePids.asStateFlow()
    private val _detectedLiveSensors = MutableStateFlow<List<LiveSensorDefinition>>(emptyList())
    val detectedLiveSensors: StateFlow<List<LiveSensorDefinition>> = _detectedLiveSensors.asStateFlow()
    // null = no complete scan, empty = all requested modes positively answered.
    private val _dtcScanNotice = MutableStateFlow<String?>(null)
    val dtcScanNotice: StateFlow<String?> = _dtcScanNotice.asStateFlow()
    private var liveEvidenceGeneration = 0L
    private val _observedStandardVin = MutableStateFlow<String?>(null)
    val observedStandardVin: StateFlow<String?> = _observedStandardVin.asStateFlow()
    private val _observedObdResponders = MutableStateFlow<List<String>>(emptyList())
    val observedObdResponders: StateFlow<List<String>> = _observedObdResponders.asStateFlow()

    private fun resetLiveAndDtcEvidence() {
        _observedStandardVin.value = null
        _observedObdResponders.value = emptyList()
        liveEvidenceGeneration++
        _livePids.value = emptyList()
        _detectedLiveSensors.value = emptyList()
        _dtcScanNotice.value = null
    }

    private val _isStreamingLive = MutableStateFlow(true)
    val isStreamingLive: StateFlow<Boolean> = _isStreamingLive.asStateFlow()
    private val _liveTelemetryMessage = MutableStateFlow<String?>(null)
    val liveTelemetryMessage: StateFlow<String?> = _liveTelemetryMessage.asStateFlow()

    private val recordedLiveSamples = mutableListOf<RecordedLiveSample>()
    private var recordingObservedVin: String? = null
    private var recordingEvidenceGeneration: Long = -1L
    private val maxLiveRecordingSamples = 10_000
    private val _liveRecordingState = MutableStateFlow(LiveRecordingState())
    val liveRecordingState: StateFlow<LiveRecordingState> = _liveRecordingState.asStateFlow()

    private val _mileageReport = MutableStateFlow<MileageAuditReport?>(null)
    val mileageReport: StateFlow<MileageAuditReport?> = _mileageReport.asStateFlow()
    // One dated observation in the same live context, separate from a
    // failed/current audit. Never used as the current result or export.
    private val _lastVerifiedMileageReport=MutableStateFlow<MileageAuditReport?>(null)
    val lastVerifiedMileageReport=_lastVerifiedMileageReport.asStateFlow()
    private val _mileageAuditBusy=MutableStateFlow(false)
    val mileageAuditBusy=_mileageAuditBusy.asStateFlow()
    private val _mileageAuditMessage = MutableStateFlow<String?>(null)
    val mileageAuditMessage = _mileageAuditMessage.asStateFlow()
    @Volatile private var mileageAuditJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var mileageAuditGeneration=0L
    private val _mileageExploration=MutableStateFlow<MileageAuditEngine.Exploration?>(null)
    val mileageExploration=_mileageExploration.asStateFlow()
    private val _mileageExploreBusy=MutableStateFlow(false)
    val mileageExploreBusy=_mileageExploreBusy.asStateFlow()
    private val _mileageExploreMessage=MutableStateFlow("")
    val mileageExploreMessage=_mileageExploreMessage.asStateFlow()
    private val _mileageExploreHistory=MutableStateFlow<List<MileageAuditEngine.Exploration>>(emptyList())
    val mileageExploreHistory=_mileageExploreHistory.asStateFlow()
    // Bounded to one lightweight status per route in the current session.
    // No-reply attempts are not stored as historical physical evidence.
    private var mileageRouteAttempts=emptyMap<MileageAuditEngine.Route,MileageAuditEngine.RouteAttemptSummary>()
    private val mileageHistoryStore=MileageHistoryStore(application)
    private var mileageHistoryRestoreJob:Job?=null
    private val _mileageCandidates=MutableStateFlow<List<MileageAuditEngine.Candidate>>(emptyList())
    val mileageCandidates=_mileageCandidates.asStateFlow()

    private val _obdScanReport = MutableStateFlow<ObdScanReport?>(null)
    val obdScanReport: StateFlow<ObdScanReport?> = _obdScanReport.asStateFlow()

    private val _obdScanMessage = MutableStateFlow<String?>(null)
    val obdScanMessage: StateFlow<String?> = _obdScanMessage.asStateFlow()

    private val _isObdScanning = MutableStateFlow(false)
    val isObdScanning: StateFlow<Boolean> = _isObdScanning.asStateFlow()
    @Volatile private var fullObdScanJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var fullObdScanGeneration=0L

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

    private fun loadVehicleProfile(
        settingsPreferences: android.content.SharedPreferences = accountVehiclePreferences()
    ): VehicleProfile {
        val year = settingsPreferences.getInt("vehicle_year", 2012).coerceIn(2010, 2024)
        val savedEngine = runCatching {
            CamaroEngine.valueOf(settingsPreferences.getString("vehicle_engine", CamaroEngine.LFX.name)!!)
        }.getOrDefault(CamaroEngine.LFX)
        val engine = if (year in savedEngine.years) savedEngine else CamaroEngine.entries.first { year in it.years }
        val transmission = runCatching {
            TransmissionType.valueOf(settingsPreferences.getString("vehicle_transmission", TransmissionType.MANUAL.name)!!)
        }.getOrDefault(TransmissionType.MANUAL)
        val market = runCatching {
            MarketRegion.valueOf(settingsPreferences.getString("vehicle_market", MarketRegion.EU_ECE.name)!!)
        }.getOrDefault(MarketRegion.EU_ECE)
        val vin = settingsPreferences.getString("vehicle_vin", "").orEmpty()
            .uppercase().filter { it.isLetterOrDigit() }.take(17)
        return VehicleProfile(year, engine, transmission, market, vin)
    }

    private fun persistVehicleProfile(profile: VehicleProfile) {
        accountVehiclePreferences().edit {
            putInt("vehicle_year", profile.modelYear)
            putString("vehicle_engine", profile.engine.name)
            putString("vehicle_transmission", profile.transmission.name)
            putString("vehicle_market", profile.market.name)
            putString("vehicle_vin", profile.vin)
        }
    }

    private fun loadLastConnectionProfile(): SavedObdConnectionProfile? {
        val settingsPreferences = accountVehiclePreferences()
        val transport = settingsPreferences.getString("last_connection_transport", null) ?: return null
        val adapterName = settingsPreferences.getString("last_connection_adapter", null) ?: return null
        val endpoint = settingsPreferences.getString("last_connection_endpoint", "").orEmpty()
        return SavedObdConnectionProfile(transport, adapterName, endpoint)
    }

    private fun loadSavedVehicleProfiles(
        source: String = accountVehiclePreferences().getString("saved_vehicle_profiles", "[]").orEmpty()
    ): List<SavedVehicleProfile> = runCatching {
        val array = JSONArray(source)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                val year = item.optInt("year", 2012).coerceIn(2010, 2024)
                val storedEngine = runCatching {
                    CamaroEngine.valueOf(item.optString("engine", CamaroEngine.LFX.name))
                }.getOrDefault(CamaroEngine.LFX)
                val engine = if (year in storedEngine.years) storedEngine
                    else CamaroEngine.entries.first { year in it.years }
                val transmission = runCatching {
                    TransmissionType.valueOf(item.optString("transmission", TransmissionType.MANUAL.name))
                }.getOrDefault(TransmissionType.MANUAL)
                val market = runCatching {
                    MarketRegion.valueOf(item.optString("market", MarketRegion.EU_ECE.name))
                }.getOrDefault(MarketRegion.EU_ECE)
                val vin = item.optString("vin").uppercase().filter { it.isLetterOrDigit() }.take(17)
                add(
                    SavedVehicleProfile(
                        id = id,
                        name = name,
                        vehicle = VehicleProfile(year, engine, transmission, market, vin),
                        requiresReview = item.optBoolean("requiresReview", false)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistSavedVehicleProfiles(
        profiles: List<SavedVehicleProfile>,
        ownerUid: String? = authenticatedAccountUid,
        durable: Boolean = false
    ): Boolean {
        val array = JSONArray()
        profiles.forEach { saved ->
            array.put(
                JSONObject().apply {
                    put("id", saved.id)
                    put("name", saved.name)
                    put("year", saved.vehicle.modelYear)
                    put("engine", saved.vehicle.engine.name)
                    put("transmission", saved.vehicle.transmission.name)
                    put("market", saved.vehicle.market.name)
                    put("vin", saved.vehicle.vin)
                    put("requiresReview", saved.requiresReview)
                }
            )
        }
        if (durable) {
            accountVehiclePreferences(ownerUid).edit(commit = true) {
                putString("saved_vehicle_profiles", array.toString())
            }
        } else {
            accountVehiclePreferences(ownerUid).edit {
                putString("saved_vehicle_profiles", array.toString())
            }
        }
        return true
    }

    fun saveCurrentVehicle(name: String) {
        val cleanName = name.trim().take(60)
        if (cleanName.isBlank()) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_profile_name_required)
            return
        }
        val current = _vehicle.value
        val existingId = _selectedSavedVehicleId.value
            ?.takeIf { id -> _savedVehicles.value.any { it.id == id } }
            ?: current.vin.takeIf { it.isNotBlank() }?.let { vin ->
                _savedVehicles.value.firstOrNull { it.vehicle.vin.equals(vin, ignoreCase = true) }?.id
            }
        val profile = SavedVehicleProfile(
            id = existingId ?: UUID.randomUUID().toString(),
            name = cleanName,
            vehicle = current,
            requiresReview = false
        )
        val updated = if (_savedVehicles.value.any { it.id == profile.id }) {
            _savedVehicles.value.map { if (it.id == profile.id) profile else it }
        } else {
            _savedVehicles.value + profile
        }
        _savedVehicles.value = updated
        persistSavedVehicleProfiles(updated)
        _selectedSavedVehicleId.value = profile.id
        accountVehiclePreferences().edit { putString("selected_vehicle_id", profile.id) }
        _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_profile_saved)
    }

    fun selectSavedVehicle(id: String) {
        val saved = _savedVehicles.value.firstOrNull { it.id == id } ?: return
        updateVehicle(
            year = saved.vehicle.modelYear,
            engine = saved.vehicle.engine,
            transmission = saved.vehicle.transmission,
            market = saved.vehicle.market
        )
        updateVin(saved.vehicle.vin)
        _selectedSavedVehicleId.value = saved.id
        accountVehiclePreferences().edit { putString("selected_vehicle_id", saved.id) }
        _connectionMessage.value = if (saved.requiresReview) {
            localizedContext.getString(R.string.msg_vehicle_profile_review_required)
        } else {
            localizedContext.getString(R.string.msg_vehicle_profile_loaded, saved.name)
        }
    }

    fun deleteSavedVehicle(id: String) {
        val updated = _savedVehicles.value.filterNot { it.id == id }
        if (updated.size == _savedVehicles.value.size) return
        _savedVehicles.value = updated
        persistSavedVehicleProfiles(updated)
        if (_selectedSavedVehicleId.value == id) {
            _selectedSavedVehicleId.value = null
            accountVehiclePreferences().edit { remove("selected_vehicle_id") }
        }
    }

    fun syncVehicleVinFromEcu(ecuVin: String) {
        val normalizedVin = VehicleVinMatcher.normalize(ecuVin)
        if (normalizedVin == null) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_ecu_vin_invalid)
            return
        }
        if (!VehicleVinMatcher.isCamaroCandidate(normalizedVin)) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_non_camaro_vin)
            return
        }
        val selectedId = _selectedSavedVehicleId.value
        updateVin(normalizedVin)
        if (selectedId != null) {
            val updated = _savedVehicles.value.map { saved ->
                if (saved.id == selectedId) saved.copy(vehicle = _vehicle.value) else saved
            }
            _savedVehicles.value = updated
            persistSavedVehicleProfiles(updated)
            _selectedSavedVehicleId.value = selectedId
            accountVehiclePreferences().edit { putString("selected_vehicle_id", selectedId) }
        }
    }

    fun createVehicleFromEcuVin(ecuVin: String) {
        val normalizedVin = VehicleVinMatcher.normalize(ecuVin)
        if (normalizedVin == null) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_ecu_vin_invalid)
            return
        }
        if (!VehicleVinMatcher.isCamaroCandidate(normalizedVin)) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_non_camaro_vin)
            return
        }
        val vehicleFromEcu = _vehicle.value.copy(vin = normalizedVin)
        val suffix = normalizedVin.takeLast(6)
        val saved = SavedVehicleProfile(
            id = UUID.randomUUID().toString(),
            name = localizedContext.getString(R.string.saved_vehicle_ecu_default_name, suffix),
            vehicle = vehicleFromEcu,
            requiresReview = true
        )
        val updated = _savedVehicles.value + saved
        _savedVehicles.value = updated
        persistSavedVehicleProfiles(updated)
        updateVin(normalizedVin)
        _selectedSavedVehicleId.value = saved.id
        accountVehiclePreferences().edit { putString("selected_vehicle_id", saved.id) }
        _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_profile_review_required)
    }

    private fun rememberConnectionProfile(transport: String, capabilities: AdapterCapabilities, endpoint: String) {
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

    private fun localizedMileageSummaryForStorage(report: com.camarodiag.gen5.domain.model.MileageAuditReport): String {
        // Preserve the exact engine verdict, including exclusions for
        // conflicting or unverified readings. Do not recalculate it here.
        return if (localizedContext.resources.configuration.locales[0].language == "fr")
            report.summaryFr else report.summaryEn
    }

    private fun isSystemFrench(): Boolean =
        getApplication<Application>().resources.configuration.locales[0].language.equals("fr", ignoreCase = true)
    fun setUnitSystem(units: UnitSystem) {
        _unitSystem.value = units
        settingsPreferences.edit { putString("unit_system", units.name) }
    }

    private fun markSavedVehicleSelectionDirty() {
        if (_selectedSavedVehicleId.value == null) return
        _selectedSavedVehicleId.value = null
        accountVehiclePreferences().edit { remove("selected_vehicle_id") }
    }

    fun updateVehicle(
        year: Int = _vehicle.value.modelYear,
        engine: CamaroEngine = _vehicle.value.engine,
        transmission: TransmissionType = _vehicle.value.transmission,
        market: MarketRegion = _vehicle.value.market
    ) {
        val compatibleEngines = CamaroEngine.entries.filter { year in it.years }
        val safeEngine = if (engine in compatibleEngines) engine else compatibleEngines.first()
        val updated = _vehicle.value.copy(
            modelYear = year,
            engine = safeEngine,
            transmission = transmission,
            market = market
        )
        if (updated == _vehicle.value) return
        markSavedVehicleSelectionDirty()
        _vehicle.value = updated
        persistVehicleProfile(updated)
        invalidateLiveRecordingForVehicleChange()
        clearVehicleEvidence()
        refreshTopologyAndDefaults()
        refreshObdbSignalYear()
        refreshNativeSignalYear()
    }

    fun updateVin(vin: String) {
        val normalizedVin = vin.uppercase().filter { it.isLetterOrDigit() }.take(17)
        if (normalizedVin == _vehicle.value.vin) return
        markSavedVehicleSelectionDirty()
        _vehicle.value = _vehicle.value.copy(vin = normalizedVin)
        accountVehiclePreferences().edit { putString("vehicle_vin", normalizedVin) }
        invalidateLiveRecordingForVehicleChange()
        clearVehicleEvidence()
    }

    private fun invalidateLiveRecordingForVehicleChange() {
        val wasRecording = _liveRecordingState.value.isRecording
        val previousSampleCount = recordedLiveSamples.size
        recordedLiveSamples.clear()
        _liveRecordingState.value = if (wasRecording) {
            _liveRecordingState.value.copy(
                isRecording = false,
                sampleCount = 0,
                stoppedAtMillis = System.currentTimeMillis(),
                message = localizedContext.getString(
                    R.string.msg_live_recording_stopped_count,
                    previousSampleCount
                )
            )
        } else {
            LiveRecordingState()
        }
    }

    private var traceAnalysisJob: Job? = null
    @Volatile private var calibrationIdentityGeneration = 0L
    @Volatile private var calibrationIdentityJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var gmlanIdentityGeneration = 0L
    @Volatile private var gmlanIdentityJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var fuelSnapshotGeneration = 0L
    @Volatile private var fuelSnapshotJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    private val fuelHistory = Lfx2012FuelHistoryWindow()

    /** Drop observations immediately when the authenticated/transport context changes. */
    private fun invalidateFuelHistoryForConnectionChange() {
        fuelSnapshotGeneration++
        fuelSnapshotJob?.cancel()
        fuelHistory.clear()
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isFuelSnapshotReading = false,
            fuelReadOnlySnapshot = null,
            fuelHistoryCount = 0,
            fuelHistorySummary = null,
            fuelSnapshotError = ""
        )
    }


    private fun clearVehicleEvidence(preserveCanConsole: Boolean = false) {
        flexFuelArchiveContextGeneration++
        flexFuelArchiveJob?.cancel()
        _flexFuelArchive.value = FlexFuelArchiveState()
        resetLiveAndDtcEvidence()
        invalidateEnhancedUdsReads()
        calibrationIdentityGeneration++
        calibrationIdentityJob?.cancel()
        gmlanIdentityGeneration++
        gmlanIdentityJob?.cancel()
        memoryCaptureGeneration++
        memoryCaptureJob?.cancel()
        fuelSnapshotGeneration++
        fuelSnapshotJob?.cancel()
        fuelHistory.clear()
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

    private val flexFuelArchiveStore = FlexFuelArchiveStore(File(application.noBackupFilesDir, "flexfuel-archive-v1"))
    private val _flexFuelArchive = MutableStateFlow(FlexFuelArchiveState())
    internal val flexFuelArchive = _flexFuelArchive.asStateFlow()
    private var flexFuelArchiveJob: Job? = null
    @Volatile private var flexFuelArchiveContextGeneration = 0L

    internal fun flexFuelArchiveContext(): FlexFuelArchiveContext? {
        val owner = authenticatedAccountUid ?: return null
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (vehicle.modelYear != 2012 || vehicle.engine.rpo != "LFX" ||
            !vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) ||
            vin[9] != 'C' || !VehicleVinMatcher.isCamaroCandidate(vin)) return null
        val key = listOf(vin, vehicle.modelYear.toString(), vehicle.engine.rpo,
            vehicle.transmission.name, vehicle.market.code).joinToString("|")
        return FlexFuelArchiveContext(FlexFuelArchiveStore.Scope(owner, key), accountSessionGeneration, flexFuelArchiveContextGeneration, vehicle)
    }

    private fun archiveContextCurrent(token: FlexFuelArchiveContext): Boolean =
        flexFuelArchiveContext() == token &&
            canResumeExport(token.accountGeneration, token.scope.owner) && hasPremiumLicense()

    private fun runFlexFuelArchive(
        token: FlexFuelArchiveContext,
        cancellable: Boolean = false,
        action: suspend (FlexFuelArchiveStore.Scope, () -> Unit) -> FlexFuelArchiveOutcome?
    ) {
        if (!requirePremiumLicense() || !archiveContextCurrent(token)) return
        if (flexFuelArchiveJob?.isCompleted == false && _flexFuelArchive.value.context == token) return
        flexFuelArchiveJob?.cancel()
        val previous = _flexFuelArchive.value.takeIf { it.context == token }
        _flexFuelArchive.value = FlexFuelArchiveState(token, busy = true, entries = previous?.entries.orEmpty(),
            workingSelection = previous?.workingSelection, canCancel = cancellable)
        lateinit var job: Job
        fun guard() {
            // Cancellation and account/vehicle invalidation are independent.
            // A cancelled IO task must not publish files even if its token
            // still happens to describe the currently selected vehicle.
            job.ensureActive()
            if (!archiveContextCurrent(token)) throw CancellationException("Archive context changed")
        }
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = withContext(Dispatchers.IO) {
                    guard()
                    val outcome = action(token.scope, ::guard)
                    guard()
                    FlexFuelArchiveState(token, entries = flexFuelArchiveStore.list(token.scope),
                        comparison = (outcome as? FlexFuelArchiveOutcome.Binary)?.comparison,
                        recovery = outcome as? FlexFuelArchiveOutcome.Recovery,
                        workingSelection = flexFuelArchiveStore.selected(token.scope, ::guard),
                        exportedPath = (outcome as? FlexFuelArchiveOutcome.Exported)?.path
                            ?: (outcome as? FlexFuelArchiveOutcome.Binary)?.receiptPath
                            ?: (outcome as? FlexFuelArchiveOutcome.Cohort)?.receiptPath,
                        integrityAudit = (outcome as? FlexFuelArchiveOutcome.Integrity)?.audit,
                        identification=outcome as? FlexFuelArchiveOutcome.Identification,
                        catalogueComparison=(outcome as? FlexFuelArchiveOutcome.CatalogueComparison)
                            ?: (outcome as? FlexFuelArchiveOutcome.CatalogueDetail)?.batch,
                        catalogueDetail=outcome as? FlexFuelArchiveOutcome.CatalogueDetail,
                        structure=outcome as? FlexFuelArchiveOutcome.Structure,
                        corroboration=outcome as? FlexFuelArchiveOutcome.Corroboration,
                        cohort=(outcome as? FlexFuelArchiveOutcome.Cohort)?.comparison)
                }
                if (flexFuelArchiveJob === job && archiveContextCurrent(token)) _flexFuelArchive.value = result
            } catch (cancelled: CancellationException) {
                // Keep the reservation until cleanup; never restore a result
                // to a replacement context. No successful export is claimed.
                if (flexFuelArchiveJob === job && archiveContextCurrent(token))
                    _flexFuelArchive.update { it.copy(busy = false, failed = !cancellable, cancelled = cancellable, canCancel = false) }
                throw cancelled
            } catch (_: Exception) {
                // A failed operation may have exposed a missing/changed file,
                // or completed a mutation before a later inventory read failed.
                // Re-read local inventory and verify selection rather than
                // republishing the previous snapshot as if still current.
                if (flexFuelArchiveJob === job && archiveContextCurrent(token)) {
                    val refreshed = try {
                        withContext(Dispatchers.IO) {
                            guard()
                            val entries=flexFuelArchiveStore.list(token.scope)
                            val selection=try {
                                flexFuelArchiveStore.selected(token.scope,::guard)
                            } catch (cancelled:CancellationException) { throw cancelled }
                            catch (_:Exception) { null }
                            guard()
                            entries to selection
                        }
                    } catch (cancelled:CancellationException) { throw cancelled }
                    catch (_:Exception) { null }
                    if (flexFuelArchiveJob === job && archiveContextCurrent(token))
                        _flexFuelArchive.value = FlexFuelArchiveState(token,
                            entries=refreshed?.first.orEmpty(),failed=true,
                            workingSelection=refreshed?.second)
                }
            } finally {
                if (flexFuelArchiveJob === job && archiveContextCurrent(token))
                    _flexFuelArchive.update { it.copy(busy = false, canCancel = false) }
            }
        }
        flexFuelArchiveJob = job
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException && flexFuelArchiveJob === job && archiveContextCurrent(token)) {
                _flexFuelArchive.update { state ->
                    if (state.context==token && state.busy) state.copy(busy=false,canCancel=false,
                        failed=!cancellable,cancelled=cancellable) else state
                }
            }
        }
        job.start()
    }

    internal fun refreshFlexFuelArchive(token: FlexFuelArchiveContext) =
        runFlexFuelArchive(token) { _, _ -> null }

    internal fun auditFlexFuelArchive(token: FlexFuelArchiveContext) =
        runFlexFuelArchive(token, cancellable = true) { scope, guard ->
            FlexFuelArchiveOutcome.Integrity(flexFuelArchiveStore.audit(scope,guard))
        }

    internal fun importFlexFuelArchive(token: FlexFuelArchiveContext, role: FlexFuelArchiveStore.Role, uri: Uri) {
        if (uri.scheme != "content") return
        runFlexFuelArchive(token) { scope, guard ->
            val resolver = getApplication<Application>().contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                ?: error("No binary filename")
            resolver.openInputStream(uri)?.use { input ->
                if (name.endsWith(".phz", ignoreCase = true)) {
                    flexFuelArchiveStore.importPhzMain(scope, role,
                        token.vehicle.vin.trim().uppercase(java.util.Locale.ROOT), input, guard)
                } else flexFuelArchiveStore.importBinary(scope, role, name, input, guard)
            } ?: error("Cannot open local binary or PHZ package")
            null
        }
    }

    internal fun selectFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry?) =
        runFlexFuelArchive(token) { scope, guard -> flexFuelArchiveStore.select(scope, entry, guard); null }

    internal fun exportFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry) =
        runFlexFuelArchive(token) { scope, guard ->
            val bytes = flexFuelArchiveStore.exportBytes(scope, entry, guard)
            try {
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_local_${entry.id}.bin", "application/octet-stream",
                    category = CamaroDiagExportStorage.Category.CALIBRATIONS,
                    beforePublish = { guard() }) { target ->
                    guard()
                    target.write(bytes)
                    guard()
                }
                FlexFuelArchiveOutcome.Exported(path)
            } finally { bytes.fill(0) }
        }

    internal fun inspectFlexFuelStructure(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry)=
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            FlexFuelArchiveOutcome.Structure(entry,flexFuelArchiveStore.inspectStructure(scope,entry,guard))
        }

    internal fun identifyFlexFuelArchive(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus)=
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val bytes=flexFuelArchiveStore.exportBytes(scope,entry,guard)
            try{
                val report=com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.identify(
                    corpus.assets,bytes,com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),guard)
                FlexFuelArchiveOutcome.Identification(entry,corpus,report)
            }finally{bytes.fill(0)}
        }

    internal fun compareFlexFuelCatalogue(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,family:String){
        if(family !in setOf("E39","E39A"))return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val bytes=flexFuelArchiveStore.exportBytes(scope,entry,guard)
            try{
                require(bytes.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX)
                val report=com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.identify(
                    corpus.assets,bytes,com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),guard)
                val candidates=report.batch(family)
                require(candidates.comparisonCandidates.isNotEmpty())
                val client=com.camarodiag.gen5.knowledge.KnowledgeSyncClient(
                    com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(token.scope.owner),
                    com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(getApplication<Application>(),token.scope.owner))
                val compared=client.compareCandidates(corpus,candidates,bytes,guard)
                FlexFuelArchiveOutcome.CatalogueComparison(entry,corpus,family,compared)
            }finally{bytes.fill(0)}
        }
    }

    internal fun detailFlexFuelCatalogue(token:FlexFuelArchiveContext,
        batch:FlexFuelArchiveOutcome.CatalogueComparison,
        lead:com.camarodiag.gen5.knowledge.KnowledgeAssetAnalysis.ComparisonCandidate){
        val current=_flexFuelArchive.value
        if(current.context!=token||current.catalogueComparison!==batch||current.busy)return
        val attempted=batch.report.groups.flatMap{it.ranked+it.unranked}
        if(attempted.none{it.lead==lead&&it.comparison!=null})return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val bytes=flexFuelArchiveStore.exportBytes(scope,batch.entry,guard)
            try{
                require(bytes.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX)
                val identified=com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.identify(
                    batch.corpus.assets,bytes,com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),guard)
                require(identified.detailedCandidate(batch.family,lead.bindingId,lead.referenceId)==lead)
                val client=com.camarodiag.gen5.knowledge.KnowledgeSyncClient(
                    com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(token.scope.owner),
                    com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(getApplication<Application>(),token.scope.owner))
                val result=client.compareAssetDetailed(lead.bindingId,batch.corpus,bytes,guard)
                val previous=attempted.single{it.lead==lead}.comparison!!
                require(result.referenceSize==previous.referenceSize&&result.observedSize==previous.observedSize&&
                    result.changedBytes==previous.changedBytes&&result.changedRanges==previous.changedRanges&&
                    result.identical==previous.identical)
                val sources=batch.corpus.assets.references.single{it.id==lead.referenceId}.sourceIds
                val evidence=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.comparison(result,sources)
                FlexFuelArchiveOutcome.CatalogueDetail(batch,lead,evidence)
            }finally{bytes.fill(0)}
        }
    }

    internal fun corroborateFlexFuelArchive(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,
        selection:com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.Selection)=
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val context=com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle)
            require(selection in com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.selections(corpus.assets,context))
            val bytes=flexFuelArchiveStore.exportBytes(scope,entry,guard)
            try{
                require(bytes.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX)
                val client=com.camarodiag.gen5.knowledge.KnowledgeSyncClient(
                    com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(token.scope.owner),
                    com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(getApplication<Application>(),token.scope.owner))
                val result=client.corroborateTablesForFamily(corpus,bytes,context,selection.fuel,selection.family,guard)
                FlexFuelArchiveOutcome.Corroboration(entry,corpus,selection,result)
            }finally{bytes.fill(0)}
        }

    internal fun compareFlexFuelCohort(token:FlexFuelArchiveContext,reference:FlexFuelArchiveStore.Entry,
        candidates:List<FlexFuelArchiveStore.Entry>)=
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            FlexFuelArchiveOutcome.Cohort(flexFuelArchiveStore.compareCohort(scope,reference,candidates.toList(),guard))
        }

    internal fun compareFlexFuelArchive(token: FlexFuelArchiveContext,
        reference: FlexFuelArchiveStore.Entry, candidate: FlexFuelArchiveStore.Entry) =
        runFlexFuelArchive(token, cancellable = true) { scope, guard -> FlexFuelArchiveOutcome.Binary(flexFuelArchiveStore.compare(scope, reference, candidate, guard)) }

    /** Export precisely the selected comparison, not a result produced after
     * an asynchronous destination picker or an account/vehicle change. */
    internal fun exportFlexFuelComparison(token:FlexFuelArchiveContext,expected:FlexFuelArchiveStore.Compared) {
        val state=_flexFuelArchive.value
        if(state.context!=token||state.busy||state.failed||state.cancelled||state.comparison!==expected)return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val actual=flexFuelArchiveStore.compare(scope,expected.reference,expected.candidate,guard)
            check(actual.result==expected.result && actual.experimentalLayout==expected.experimentalLayout &&
                actual.alignedLfx2012==expected.alignedLfx2012 &&
                actual.sameLengthLfx2012==expected.sameLengthLfx2012)
            val receipt=FlexFuelComparisonReceipt.encode(actual,System.currentTimeMillis())
                .toString(2).toByteArray(Charsets.UTF_8)
            val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                "CamaroDiag_FlexFuel_binary_comparison.json","application/json",
                category=CamaroDiagExportStorage.Category.REPORTS,beforePublish=guard){output->
                guard()
                output.write(receipt)
                guard()
            }
            FlexFuelArchiveOutcome.Binary(actual,path)
        }
    }

    internal fun exportFlexFuelCohort(token:FlexFuelArchiveContext,expected:FlexFuelArchiveStore.ComparedCohort) {
        val state=_flexFuelArchive.value
        if(state.context!=token||state.busy||state.failed||state.cancelled||state.cohort!==expected)return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val actual=flexFuelArchiveStore.compareCohort(scope,expected.reference,expected.candidates,guard)
            check(actual.result==expected.result && actual.candidates==expected.candidates &&
                actual.experimentalLayouts==expected.experimentalLayouts)
            val receipt=FlexFuelComparisonReceipt.encodeCohort(actual,System.currentTimeMillis())
                .toString(2).toByteArray(Charsets.UTF_8)
            val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                "CamaroDiag_FlexFuel_cohort_comparison.json","application/json",
                category=CamaroDiagExportStorage.Category.REPORTS,beforePublish=guard){output->
                guard()
                output.write(receipt)
                guard()
            }
            FlexFuelArchiveOutcome.Cohort(actual,path)
        }
    }

    internal fun cancelFlexFuelArchiveComparison(token: FlexFuelArchiveContext) {
        val current=_flexFuelArchive.value
        if(current.context==token && current.busy && current.canCancel && archiveContextCurrent(token)) {
            _flexFuelArchive.update { it.copy(canCancel=false) }
            flexFuelArchiveJob?.cancel()
        }
    }

    internal fun correlateFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry,
        baseAddress: Long, region: com.camarodiag.gen5.data.obd.EcuBackupCoverage.Region,
        expectedReceipt: FlexFuelArchiveOutcome.Recovery? = null) {
        if (expectedReceipt != null && (_flexFuelArchive.value.context != token ||
                _flexFuelArchive.value.recovery !== expectedReceipt ||
                expectedReceipt.entry != entry || expectedReceipt.result.baseAddress != baseAddress ||
                expectedReceipt.result.region != region)) return
        val state = _calibrationWorkspace.value
        val identity = state.physicalRecoveryIdentity ?: return
        val source = state.physicalRecoveryFolderUri ?: return
        val report = state.physicalRecoveryResult ?: return
        val vin = token.vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!report.verified || identity.vin != vin ||
            identity.family.uppercase(java.util.Locale.ROOT) !in setOf("E39", "E39A")) return
        fun evidenceCurrent(): Boolean {
            val current = _calibrationWorkspace.value
            return archiveContextCurrent(token) && current.physicalRecoveryIdentity == identity &&
                current.physicalRecoveryFolderUri == source && current.physicalRecoveryResult === report &&
                !current.physicalRecoveryReading
        }
        runFlexFuelArchive(token) { scope, guard ->
            guard()
            check(evidenceCurrent())
            val app = getApplication<Application>()
            val fresh = PhysicalRecoveryFolder.inspect(app.contentResolver, source, app.cacheDir, identity, ::evidenceCurrent)
            com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.requireSameVerifiedEvidence(report, fresh)
            fun verifyCurrent() { guard(); check(evidenceCurrent()) }
            val outcome = flexFuelArchiveStore.correlate(scope, entry, baseAddress, region, fresh, ::verifyCurrent)
            if (expectedReceipt == null) outcome else {
                // A delayed export dialog must not substitute newer evidence
                // for the report the operator originally selected.
                check(outcome.entry == expectedReceipt.entry && outcome.result == expectedReceipt.result)
                val bytes = FlexFuelRecoveryReceipt.encode(outcome, fresh, System.currentTimeMillis())
                    .toString(2).toByteArray(Charsets.UTF_8)
                val path = CamaroDiagExportStorage.write(app,
                    "CamaroDiag_FlexFuel_recovery_comparison.json", "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = ::verifyCurrent) { output ->
                    verifyCurrent()
                    output.write(bytes)
                    verifyCurrent()
                }
                outcome.copy(receiptPath = path)
            }
        }
    }

    internal fun deleteFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry) =
        runFlexFuelArchive(token) { scope, guard -> flexFuelArchiveStore.delete(scope, entry, guard); null }

    private val _calibrationWorkspace = MutableStateFlow(CalibrationWorkspaceState())
    val calibrationWorkspace: StateFlow<CalibrationWorkspaceState> = _calibrationWorkspace.asStateFlow()

    private val _liveCanMonitorState = MutableStateFlow(LiveCanMonitorState())
    private var canConsoleContextGeneration = 0L
    val liveCanMonitorState: StateFlow<LiveCanMonitorState> = _liveCanMonitorState.asStateFlow()
    @Volatile private var canMonitorJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    /** Complete raw recording on private storage; rawText is only a bounded UI preview. */
    @Volatile private var activeCanCaptureFile: File? = null
    private val consoleEventIds = java.util.concurrent.atomic.AtomicLong()
    private fun nextCanConsoleEventId():Long = consoleEventIds.incrementAndGet()
    private val consoleEventJournal = CanConsoleEventJournalStore(application.cacheDir)
    private val consoleEventJournalFailed get() = consoleEventJournal.hasFailed()

    /** Persistence failures affect export completeness, never adapter communications.
     * The journal itself latches failures under the same lock as append/reset. */
    private fun recordConsoleEvents(events: List<CanConsoleHistoryEntry>,
        journalToken:Long=consoleEventJournal.sessionToken()) {
        if(events.isEmpty())return
        try {
            consoleEventJournal.appendForSession(journalToken,events)
        } catch (_: Exception) {
            // The store has already invalidated this journal; do not mark
            // a replacement session failed because an old callback threw.
        }
    }

    private fun resetConsoleEventJournal() {
        consoleEventJournal.reset()
    }
    @Volatile private var canRequestJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }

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

    private fun refreshNativeSignalYear() {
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

    private fun refreshObdbSignalYear() {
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

    @Volatile private var enhancedUdsJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var enhancedUdsGeneration = 0L

    private fun invalidateEnhancedUdsReads() {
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
    private fun launchEnhancedUdsRead(journalDoIp: Boolean = false, block: suspend (() -> Boolean) -> Unit): Boolean {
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

    fun inspectDirectDoIpGateway(host: String, operation: DoIpDirectRead.GatewayOperation, eid: String?) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead(journalDoIp = true) { current ->
            val snapshot = _calibrationWorkspace.value
            val selected = snapshot.doIpGatewayIdentity?.takeIf {
                operation in setOf(DoIpDirectRead.GatewayOperation.STATUS, DoIpDirectRead.GatewayOperation.POWER) &&
                    runCatching { DoIpDirectRead.sameHost(host, snapshot.doIpGatewayHost) }.getOrDefault(false)
            }
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpGatewayReading = true,
                doIpGatewayResult = "", doIpDiscoveredVin = "", doIpGatewayHost = host, doIpGatewayIdentity = selected) }
            try {
                val multicast = operation in setOf(DoIpDirectRead.GatewayOperation.DISCOVER_IPV6,
                    DoIpDirectRead.GatewayOperation.LISTEN_IPV6, DoIpDirectRead.GatewayOperation.LISTEN_IPV4)
                val lock = if (multicast) {
                    val wifi = getApplication<Application>().applicationContext
                        .getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                    wifi?.createMulticastLock("CamaroDiag-DoIP")?.apply { setReferenceCounted(false); acquire() }
                } else null
                val result = try {
                    DoIpDirectRead.inspectGateway(host, _vehicle.value.vin, operation, eid = eid,
                        selectedGateway = selected,
                        onControlTrace = { trace -> journalDoIpControlTrace(trace, current) })
                } finally { lock?.release() }
                if (!current()) return@launchEnhancedUdsRead
                val unavailable = localizedContext.getString(R.string.cal_status_unresolved)
                val identity = localizedContext.getString(R.string.cal_doip_gateway_identity,
                    "%04X".format(result.gateway.logicalAddress), "%02X".format(result.gateway.version),
                    result.gateway.vin ?: unavailable)
                val status = result.status?.let { observed ->
                    localizedContext.getString(R.string.cal_doip_gateway_status,
                        observed.nodeType, observed.currentSockets, observed.maxSockets,
                        observed.maxDataSize?.toString() ?: unavailable)
                }
                val power = result.power?.let { observed ->
                    localizedContext.getString(when (observed) {
                        0 -> R.string.cal_doip_power_not_ready
                        1 -> R.string.cal_doip_power_ready
                        else -> R.string.cal_doip_power_unsupported
                    })
                }
                _calibrationWorkspace.update { it.copy(doIpReading = false, doIpGatewayReading = false,
                    doIpGatewayHost = result.host ?: host,
                    doIpGatewayIdentity = result.gateway,
                    doIpDiscoveredVin = if (result.host != null) result.gateway.vin.orEmpty() else "",
                    doIpGatewayResult = listOfNotNull(identity,
                        localizedContext.getString(R.string.cal_doip_gateway_eid_gid, result.gateway.eid, result.gateway.gid),
                        localizedContext.getString(R.string.cal_doip_gateway_announcement_state,
                            "%02X".format(result.gateway.furtherAction), result.gateway.syncStatus?.let { "%02X".format(it) } ?: unavailable),
                        status, power).joinToString("\n")) }
                if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpGatewayReading = false) }
                throw cancelled
            } catch (error: Exception) {
                val message = doIpFailureMessage(error, R.string.cal_doip_failed)
                if (current()) appendCanConsoleSystemEvent(message, succeeded = false)
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpGatewayReading = false,
                    doIpGatewayResult = message) }
            }
        }
    }

    fun importDoIpBackupProfile(uri: Uri) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpBackupScope = null,
                doIpResult = "", doIpTrace = emptyList(), doIpBackupBytes = 0) }
            try {
                val scope = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    requireNotNull(resolver.openInputStream(uri)).use(DoIpMemoryBackup::load)
                }
                if (!current()) return@launchEnhancedUdsRead
                require(scope.vin == _vehicle.value.vin.uppercase())
                _calibrationWorkspace.update { it.copy(doIpReading = false, doIpBackupScope = scope) }
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false) }
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_profile_failed)) }
            }
        }
    }

    fun verifyDirectDoIpBackup(uri: Uri, scope: DoIpMemoryBackup.Scope) {
        if (!requirePremiumLicense() || _calibrationWorkspace.value.doIpBackupScope != scope) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpResult = "",
                doIpBackupBytes = 0, doIpTrace = emptyList()) }
            try {
                require(scope.vin == _vehicle.value.vin.uppercase())
                val result = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    requireNotNull(resolver.openInputStream(uri)).use {
                        DoIpMemoryBackup.verify(it, scope)
                    }
                }
                if (!current() || _calibrationWorkspace.value.doIpBackupScope != scope)
                    return@launchEnhancedUdsRead
                _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_backup_verified,
                        result.scope.length, result.sha256)) }
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false) }
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_verify_failed)) }
            }
        }
    }

    /** An observed endpoint is bound to the selected vehicle and numeric IP.
     * Explicit new endpoints remain available, but a prior selection cannot
     * silently be replaced on the same endpoint before routing activation. */
    private suspend fun resolveSelectedDoIpTarget(host: String, tester: String, ecu: String, vin: String,
        tls: Boolean, expectedGateway: Int? = null, onTrace: (DoIpDirectRead.ControlTrace) -> Unit): DoIpDirectRead.Target {
        val snapshot = _calibrationWorkspace.value
        val selected = snapshot.doIpGatewayIdentity?.takeIf {
            (it.vin == null || it.vin == vin.uppercase(java.util.Locale.ROOT)) &&
                host.isNotBlank() && snapshot.doIpGatewayHost.isNotBlank() &&
                runCatching { DoIpDirectRead.sameHost(host, snapshot.doIpGatewayHost) }.getOrDefault(false)
        }
        return if (selected != null)
            DoIpDirectRead.Target.parse(host, tester, ecu, vin, tls, expectedGateway, selected)
        else DoIpDirectRead.resolveTarget(host, tester, ecu, vin, tls, expectedGateway, onTrace)
    }

    fun captureDirectDoIpBackup(host: String, tester: String, ecu: String, tls: Boolean,
        scope: DoIpMemoryBackup.Scope, certificate: DoIpClientCertificateSelection? = null,
        options: DoIpDirectRead.SessionOptions = DoIpDirectRead.SessionOptions()) {
        if (!requirePremiumLicense() || _calibrationWorkspace.value.doIpBackupScope != scope) return
        launchEnhancedUdsRead(journalDoIp = true) { current ->
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpResult = "",
                doIpTrace = emptyList(), doIpBackupBytes = 0) }
            try {
                require(current() && _calibrationWorkspace.value.doIpBackupScope == scope)
                scope.validateCapture()
                val target = resolveSelectedDoIpTarget(host, tester, ecu, _vehicle.value.vin, tls,
                    expectedGateway = scope.gateway, onTrace = { trace -> journalDoIpControlTrace(trace, current) })
                check(current())
                require(scope.vin == target.expectedVin && scope.tester == target.tester && scope.ecu == target.ecu)
                val clientTls = certificate?.let { DoIpClientTls.open(getApplication<Application>(), it, target) }
                check(current())
                val result = DoIpDirectRead.read(target, DoIpDirectRead.Operation.BACKUP,
                    timeoutMs = options.timeoutMs, sessionOptions = options,
                    clientTls = clientTls, backupScope = scope,
                    isReadContextCurrent = { current() && _calibrationWorkspace.value.doIpBackupScope == scope },
                    onBackupProgress = { pass, offset ->
                        check(current())
                        _calibrationWorkspace.update { if (current()) it.copy(doIpBackupBytes = (pass - 1) * scope.length + offset) else it }
                    }, onTrace = { trace ->
                        journalDoIpTrace(target, trace, current)
                        check(current())
                        _calibrationWorkspace.update {
                            if (current()) it.copy(doIpTrace = (it.doIpTrace + doIpTraceLine(trace)).takeLast(128)) else it
                        }
                    }, onControlTrace = { trace -> journalDoIpControlTrace(trace, current) })
                if (!current()) return@launchEnhancedUdsRead
                val capture = checkNotNull(result.capture)
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_DoIP_${scope.vin}_${System.currentTimeMillis()}.zip", "application/zip",
                    category = CamaroDiagExportStorage.Category.ECU_BACKUPS,
                    beforePublish = { check(current() && _calibrationWorkspace.value.doIpBackupScope == scope) },
                    verifyStaged = { input ->
                        check(current())
                        DoIpMemoryBackup.verifyStaged(input, capture)
                    }) { output ->
                    check(current())
                    DoIpMemoryBackup.write(output, capture)
                }
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_backup_saved,
                        scope.length, capture.sha256, path),
                    doIpTrace = result.trace.map(::doIpTraceLine)) }
                if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpBackupBytes = 0) }
                throw cancelled
            } catch (error: Exception) {
                val message = doIpFailureMessage(error, R.string.cal_doip_backup_failed)
                if (current()) appendCanConsoleSystemEvent(message, succeeded = false)
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpBackupBytes = 0,
                    doIpResult = message) }
            }
        }
    }

    private fun doIpFailureMessage(error: Exception, fallback: Int): String {
        val base = localizedContext.getString(when (error) {
            is DoIpClientCertificateException, is javax.net.ssl.SSLException -> R.string.cal_doip_tls_error
            is DoIpDirectRead.Refusal -> when (error.layer) {
                DoIpDirectRead.RefusalLayer.HEADER -> R.string.cal_doip_inventory_reason_header
                DoIpDirectRead.RefusalLayer.ROUTING -> R.string.cal_doip_inventory_reason_routing
                DoIpDirectRead.RefusalLayer.DIAGNOSTIC_ACK -> R.string.cal_doip_inventory_reason_ack
            }
            is com.camarodiag.gen5.data.obd.UdsNegativeResponseException -> R.string.cal_doip_inventory_reason_nrc
            is java.net.SocketTimeoutException -> R.string.cal_doip_inventory_reason_timeout
            else -> fallback
        })
        val code = when (error) {
            is DoIpDirectRead.Refusal -> error.code
            is com.camarodiag.gen5.data.obd.UdsNegativeResponseException -> error.negativeResponseCode
            else -> null
        }
        return base + (code?.let { " (0x%02X)".format(java.util.Locale.ROOT, it) } ?: "")
    }

    /** Logical DoIP addresses are deliberately not formatted as CAN IDs.
     * Every observed diagnostic PDU is persisted before the UI ring trims it.
     * The shared lock prevents a cancelled context appending to a cleared journal.
     */
    private fun journalDoIpTrace(target: DoIpDirectRead.Target, trace: DoIpDirectRead.Trace,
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
    private fun journalDoIpControlTrace(trace: DoIpDirectRead.ControlTrace, current: () -> Boolean) {
        synchronized(consoleEventJournal) {
            check(current() && _liveCanMonitorState.value.isDoIpActive)
            val content = "DoIP " + trace.transport + " " + trace.host + " PDU " + trace.payloadHex
            val event = CanConsoleHistoryEntry(nextCanConsoleEventId(), trace.direction,
                trace.observedAtUtcMillis, content)
            recordConsoleEvents(listOf(event))
            _liveCanMonitorState.update { it.copy(consoleHistory = (it.consoleHistory + event).takeLast(300)) }
        }
    }

    private fun doIpTraceLine(trace: DoIpDirectRead.Trace): String =
        "${trace.observedAtUtcMillis} ${if (trace.direction == "TX") "TX_REQUEST" else "RX"} ${trace.payloadHex}"

    private fun doIpSampleRow(sample: DoIpDirectRead.Sample) = DoIpMonitorRow(sample.index,
        sample.elapsedMs, sample.data.joinToString("") { "%02X".format(it.toInt() and 255) },
        sample.values.map { value -> DoIpMonitorValue(value.did,
            value.data.joinToString("") { "%02X".format(it.toInt() and 255) }) })

    fun exportDoIpMonitoring(report: DoIpMonitorReport) {
        if (!requirePremiumLicense() || _calibrationWorkspace.value.doIpMonitorReport !== report) return
        val owner = authenticatedAccountUid ?: return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val vehicle = _vehicle.value
        fun current() = canResumeExport(account, owner) && hasPremiumLicense() &&
            connection == connectionAttemptGeneration && _vehicle.value == vehicle &&
            report.vin == vehicle.vin.uppercase() && !_calibrationWorkspace.value.doIpReading &&
            _calibrationWorkspace.value.doIpMonitorReport === report
        viewModelScope.launch(Dispatchers.IO) {
            try {
                check(current() && report.samples.isNotEmpty())
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_DoIP_monitor_${report.completedAtUtcMillis}.csv", "text/csv",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = { check(current()) }) { output ->
                    val writer = output.bufferedWriter(Charsets.UTF_8)
                    writer.appendLine("vin,gateway_logical,tester_logical,ecu_logical,did,transport,completed_utc_ms,sample,elapsed_ms,payload_hex,service_protocol,capture_complete,requested_samples,verified_samples")
                    for (sample in report.samples) {
                        check(current())
                        val values = sample.values.ifEmpty { listOf(DoIpMonitorValue(report.did, sample.payloadHex)) }
                        for (value in values) {
                            check(current())
                            writer.appendLine(listOf(report.vin, "%04X".format(report.gateway),
                                "%04X".format(report.tester), "%04X".format(report.ecu),
                                "%04X".format(value.did), if (report.tls) "TLS" else "TCP",
                                report.completedAtUtcMillis, sample.index, sample.elapsedMs, value.payloadHex,
                                if (report.obdOnUds) "OBDonUDS" else "UDS", report.complete,
                                report.requestedSamples, report.samples.size).joinToString(","))
                        }
                    }
                    writer.flush()
                }
                _calibrationWorkspace.update { if (current()) it.copy(doIpResult =
                    localizedContext.getString(R.string.cal_doip_monitor_exported, path)) else it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _calibrationWorkspace.update { if (current()) it.copy(doIpResult =
                    localizedContext.getString(R.string.cal_doip_monitor_export_failed)) else it }
            }
        }
    }

    fun confirmDirectDoIpCommand(command: DoIpConsoleCommand, approval: EcuWriteConsentFlow.Approval) {
        if (!requirePremiumLicense() || command.vehicle != _vehicle.value ||
            command.generation != _liveCanMonitorState.value.consoleContextGeneration) return
        val payload = runCatching { DoIpDirectRead.parseCommands(command.payload) }.getOrNull() ?: return
        readDirectDoIp(command.host, command.tester, command.ecu, "", command.tls,
            DoIpDirectRead.Operation.EXCHANGE, commands = payload, approval = approval,
            certificate = command.certificate, options = command.options)
    }

    fun readDirectDoIp(host: String, tester: String, ecu: String, didHex: String,
        tls: Boolean, operation: DoIpDirectRead.Operation, sampleCount: Int = 10, intervalMs: Int = 1000,
        commands: List<ByteArray>? = null, approval: EcuWriteConsentFlow.Approval? = null,
        certificate: DoIpClientCertificateSelection? = null,
        options: DoIpDirectRead.SessionOptions = DoIpDirectRead.SessionOptions()) {
        if (!requirePremiumLicense() || (operation == DoIpDirectRead.Operation.EXCHANGE &&
                (commands == null || approval == null))) return
        val fixedCommands = commands?.map { it.copyOf() }
        launchEnhancedUdsRead(journalDoIp = true) { current ->
            // Callback replies are provisional until the socket and the
            // entire command sequence have completed cleanly.
            val sequenceProgress = if (operation == DoIpDirectRead.Operation.EXCHANGE)
                DoIpCommandProgress(requireNotNull(fixedCommands).size) else null
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpResult = "", doIpTrace = emptyList(), doIpBackupBytes = 0,
                doIpMonitorReport = null, doIpLiveSamples = emptyList()) }
            try {
                val multiMonitor = operation in setOf(DoIpDirectRead.Operation.MULTI_MONITOR, DoIpDirectRead.Operation.OBD_MULTI_MONITOR)
                val multi = multiMonitor || operation in setOf(DoIpDirectRead.Operation.MULTI_DID, DoIpDirectRead.Operation.OBD_MULTI_DID)
                val layout = if (multi) com.camarodiag.gen5.data.obd.DoIpMultiDid.parse(didHex) else null
                if (multiMonitor) com.camarodiag.gen5.data.obd.DoIpMultiDid.validateMonitor(requireNotNull(layout))
                require(operation !in setOf(DoIpDirectRead.Operation.OBD_MULTI_DID, DoIpDirectRead.Operation.OBD_MULTI_MONITOR) ||
                    requireNotNull(layout).all { DoIpDirectRead.isObdDid(it.did) })
                val legacyFilter = operation in setOf(DoIpDirectRead.Operation.MIRROR_DTCS, DoIpDirectRead.Operation.MIRROR_COUNT,
                    DoIpDirectRead.Operation.LEGACY_EMISSIONS_COUNT, DoIpDirectRead.Operation.LEGACY_EMISSIONS_DTCS)
                val legacyDetail = operation == DoIpDirectRead.Operation.MIRROR_EXTENDED
                if (legacyFilter) require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                if (legacyDetail) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{8}")))
                    val selected = didHex.takeLast(2).toInt(16)
                    require(selected != 0 && selected !in 0xF0..0xFD)
                }
                val decodedStored = operation == DoIpDirectRead.Operation.DECODED_STORED_RECORD
                val storedParts = if (decodedStored) didHex.split('|').also { require(it.size == 2) } else emptyList()
                val storedRecord = if (decodedStored) {
                    require(storedParts[0].matches(Regex("[0-9A-Fa-f]{2}")))
                    storedParts[0].toInt(16).also { require(it in 0..254) }
                } else if (operation == DoIpDirectRead.Operation.STORED_RECORD) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                    didHex.toInt(16).also { require(it in 0..254) }
                } else null
                val decodedMemory = operation in setOf(DoIpDirectRead.Operation.MEMORY_DECODED_SNAPSHOT, DoIpDirectRead.Operation.MEMORY_DECODED_EXTENDED)
                val decodedSnapshot = operation in setOf(DoIpDirectRead.Operation.DECODED_SNAPSHOT, DoIpDirectRead.Operation.OBD_DECODED_SNAPSHOT, DoIpDirectRead.Operation.MEMORY_DECODED_SNAPSHOT)
                val decodedExtended = operation in setOf(DoIpDirectRead.Operation.DECODED_EXTENDED, DoIpDirectRead.Operation.OBD_DECODED_EXTENDED, DoIpDirectRead.Operation.MEMORY_DECODED_EXTENDED)
                val snapshotParts = if (decodedSnapshot || decodedExtended) didHex.split('|').also {
                    require(it.size == 2 && it[0].matches(Regex(if (decodedMemory) "[0-9A-Fa-f]{10}" else "[0-9A-Fa-f]{8}")))
                } else emptyList()
                val extendedCatalog = if (decodedExtended)
                    com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseExtendedRecordLengths(snapshotParts[1]).also {
                        com.camarodiag.gen5.data.obd.UdsDtcDecoder.extendedRecordsRequest(
                            snapshotParts[0].take(6).toInt(16), snapshotParts[0].substring(6, 8).toInt(16), it)
                    } else null
                val storedCatalog = when {
                    decodedStored -> com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseStoredDidLengths(storedParts[1])
                    decodedSnapshot -> com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseStoredDidLengths(snapshotParts[1])
                    operation == DoIpDirectRead.Operation.ALL_STORED_RECORDS ->
                        com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseStoredDidLengths(didHex)
                    else -> null
                }
                val extendedSupport = operation == DoIpDirectRead.Operation.EXTENDED_RECORD_SUPPORT
                val extendedData = operation == DoIpDirectRead.Operation.EXTENDED_RECORD_DATA
                val extendedParts = if (extendedData) didHex.split(':') else listOf(didHex)
                val extendedRecordSize = if (extendedData) {
                    require(extendedParts.size == 2 && extendedParts[1].matches(Regex("[0-9]{1,4}")))
                    extendedParts[1].toInt().also { require(it in 1..4090) }
                } else null
                val extendedRecord = if (extendedSupport || extendedData) {
                    require(extendedParts[0].matches(Regex("[0-9A-Fa-f]{2}")))
                    extendedParts[0].toInt(16).also { require(it in 1..0xEF) }
                } else null
                val memoryList = operation == DoIpDirectRead.Operation.MEMORY_DTCS
                val memoryDetail = operation in setOf(DoIpDirectRead.Operation.MEMORY_SNAPSHOT, DoIpDirectRead.Operation.MEMORY_EXTENDED)
                if (memoryList || memoryDetail) require(didHex.matches(Regex(if (memoryList) "[0-9A-Fa-f]{4}" else "[0-9A-Fa-f]{10}")))
                val memory = if (decodedMemory) snapshotParts[0].takeLast(2).toInt(16) else if (memoryList || memoryDetail) didHex.takeLast(2).toInt(16) else null
                if (memoryDetail) {
                    val record = didHex.substring(6, 8).toInt(16)
                    require(record != 0 && (operation != DoIpDirectRead.Operation.MEMORY_EXTENDED || record !in 0xF0..0xFD))
                }
                val target = resolveSelectedDoIpTarget(host, tester, ecu, _vehicle.value.vin, tls,
                    onTrace = { trace -> journalDoIpControlTrace(trace, current) })
                check(current())
                val did = if (operation in setOf(DoIpDirectRead.Operation.DID, DoIpDirectRead.Operation.SCALING_DID, DoIpDirectRead.Operation.MONITOR, DoIpDirectRead.Operation.OBD_DID, DoIpDirectRead.Operation.OBD_MONITOR)) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{4}")))
                    didHex.toInt(16)
                } else 0xF190
                val mask = if (legacyFilter || operation in setOf(DoIpDirectRead.Operation.DTC, DoIpDirectRead.Operation.DTC_COUNT, DoIpDirectRead.Operation.OBD_DTC, DoIpDirectRead.Operation.OBD_DTC_COUNT)) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                    didHex.toInt(16)
                } else 255
                val severityFilter = operation in setOf(DoIpDirectRead.Operation.SEVERITY_COUNT, DoIpDirectRead.Operation.SEVERITY_LIST)
                val severityInfo = operation == DoIpDirectRead.Operation.SEVERITY_INFO
                if (severityFilter) require(didHex.matches(Regex("[0-9A-Fa-f]{4}")))
                if (severityInfo) require(didHex.matches(Regex("[0-9A-Fa-f]{6}")))
                val wwhMask = operation == DoIpDirectRead.Operation.OBD_WWH_MASK
                val wwhReadiness = operation == DoIpDirectRead.Operation.OBD_WWH_READINESS
                if (wwhMask) require(didHex.matches(Regex("[0-9A-Fa-f]{4}")))
                if (wwhReadiness) require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                val isDetail = operation in setOf(DoIpDirectRead.Operation.DTC_SNAPSHOT, DoIpDirectRead.Operation.DTC_EXTENDED, DoIpDirectRead.Operation.OBD_DTC_SNAPSHOT, DoIpDirectRead.Operation.OBD_DTC_EXTENDED)
                if (isDetail) require(didHex.matches(Regex("[0-9A-Fa-f]{8}")))
                val detailDtc = if (decodedSnapshot || decodedExtended) snapshotParts[0].take(6).toInt(16) else if (isDetail || severityInfo || memoryDetail || legacyDetail) didHex.take(6).toInt(16) else 0
                val detailRecord = if (decodedSnapshot || decodedExtended) snapshotParts[0].substring(6, 8).toInt(16) else if (memoryDetail) didHex.substring(6, 8).toInt(16) else if (isDetail || legacyDetail) didHex.takeLast(2).toInt(16) else 1
                val clientTls = certificate?.let { DoIpClientTls.open(getApplication<Application>(), it, target) }
                check(current())
                if (operation in setOf(DoIpDirectRead.Operation.INVENTORY, DoIpDirectRead.Operation.OBD_INVENTORY)) {
                    val addresses = DoIpDirectRead.parseInventoryAddresses(didHex)
                    fun renderInventory(rows: List<DoIpDirectRead.InventoryEntry>, total: Int, complete: Boolean): String {
                        val title = localizedContext.getString(
                            if (complete) R.string.cal_doip_inventory_result else R.string.cal_doip_inventory_progress,
                            rows.count { it.vin != null }, total)
                        return title + rows.joinToString("\n", prefix = "\n") { row ->
                            if (row.vin == null) {
                                val reason = when (row.failure) {
                                    DoIpDirectRead.InventoryFailure.VIN_MISMATCH -> R.string.cal_doip_inventory_reason_vin
                                    DoIpDirectRead.InventoryFailure.PROTOCOL_IDENTITY -> R.string.cal_doip_inventory_reason_protocol
                                    DoIpDirectRead.InventoryFailure.NEGATIVE_RESPONSE -> R.string.cal_doip_inventory_reason_nrc
                                    DoIpDirectRead.InventoryFailure.TIMEOUT -> R.string.cal_doip_inventory_reason_timeout
                                    DoIpDirectRead.InventoryFailure.HEADER_NACK -> R.string.cal_doip_inventory_reason_header
                                    DoIpDirectRead.InventoryFailure.ROUTING_DENIED -> R.string.cal_doip_inventory_reason_routing
                                    DoIpDirectRead.InventoryFailure.DIAGNOSTIC_NACK -> R.string.cal_doip_inventory_reason_ack
                                    DoIpDirectRead.InventoryFailure.COMMUNICATION, null -> R.string.cal_doip_inventory_reason_io
                                }
                                localizedContext.getString(R.string.cal_doip_inventory_unverified, row.ecu) +
                                    " — " + localizedContext.getString(reason) +
                                    (row.failureCode?.let { " (0x%02X)".format(java.util.Locale.ROOT, it) } ?: "")
                            } else localizedContext.getString(R.string.cal_doip_inventory_verified, row.ecu, row.vin) +
                                (row.protocolValue?.let { protocol -> "\n" + localizedContext.getString(
                                    if (protocol == 1) R.string.cal_doip_inventory_obd_supported else R.string.cal_doip_inventory_obd_unknown,
                                    row.ecu, protocol) } ?: "")
                        }
                    }
                    val rows = DoIpDirectRead.inventory(target, addresses, options, clientTls,
                        onTrace = { selected, trace ->
                            journalDoIpTrace(selected, trace, current)
                            check(current())
                            _calibrationWorkspace.update { state ->
                                if (current()) state.copy(doIpTrace = (state.doIpTrace +
                                    ("%04X ".format(selected.ecu) + doIpTraceLine(trace))).takeLast(128)) else state
                            }
                        }, onControlTrace = { trace -> journalDoIpControlTrace(trace, current) }, current = current,
                        obd = operation == DoIpDirectRead.Operation.OBD_INVENTORY,
                        onProgress = { observed, total ->
                            check(current())
                            val partial = renderInventory(observed, total, false)
                            _calibrationWorkspace.update { state ->
                                if (current()) state.copy(doIpResult = partial) else state
                            }
                        })
                    if (!current()) return@launchEnhancedUdsRead
                    val rendered = renderInventory(rows, addresses.size, true)
                    _calibrationWorkspace.update { state -> if (current())
                        state.copy(doIpReading = false, doIpResult = rendered) else state }
                    if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
                    return@launchEnhancedUdsRead
                }
                val result = DoIpDirectRead.read(target, operation, did, mask = if (memoryList) didHex.take(2).toInt(16) else if (wwhMask || severityFilter) didHex.takeLast(2).toInt(16) else mask,
                    memory = memory, extendedRecordSize = extendedRecordSize, storedDidLengths = storedCatalog, extendedRecordLengths = extendedCatalog,
                    severityMask = if (severityFilter) didHex.take(2).toInt(16) else 255,
                    wwhSeverity = if (wwhMask) didHex.take(2).toInt(16) else 255,
                    wwhReadinessGroup = if (wwhReadiness) didHex.toInt(16) else null, multiLayout = layout,
                    sampleCount = sampleCount, intervalMs = intervalMs,
                    timeoutMs = options.timeoutMs, sessionOptions = options, clientTls = clientTls,
                    onTrace = { trace ->
                        journalDoIpTrace(target, trace, current)
                        check(current())
                        _calibrationWorkspace.update {
                            if (current()) it.copy(doIpTrace = (it.doIpTrace + doIpTraceLine(trace)).takeLast(128))
                            else it
                        }
                    }, onSample = { sample ->
                        check(current())
                        _calibrationWorkspace.update {
                            if (!current()) it else {
                                val row = doIpSampleRow(sample)
                                val observedVin = requireNotNull(sample.verifiedVin)
                                val observedGateway = requireNotNull(sample.gatewayLogicalAddress)
                                require(observedVin == target.expectedVin)
                                val previous = it.doIpMonitorReport ?: DoIpMonitorReport(
                                    observedVin, observedGateway, target.tester, target.ecu, did, tls,
                                    System.currentTimeMillis(), emptyList(),
                                    obdOnUds = operation in setOf(DoIpDirectRead.Operation.OBD_MONITOR,
                                        DoIpDirectRead.Operation.OBD_MULTI_MONITOR),
                                    complete = false, requestedSamples = sampleCount)
                                val report = previous.appendVerified(row, observedVin, observedGateway,
                                    System.currentTimeMillis())
                                it.copy(doIpLiveSamples = report.samples, doIpMonitorReport = report)
                            }
                        }
                    }, onControlTrace = { trace -> journalDoIpControlTrace(trace, current) },
                    commands = fixedCommands, approval = approval, isContextCurrent = current,
                    isReadContextCurrent = current,
                    dtc = detailDtc, record = storedRecord ?: extendedRecord ?: detailRecord, onCommandReply = { index, reply ->
                        check(current())
                        requireNotNull(sequenceProgress).record(index, reply)
                        val line = localizedContext.getString(R.string.cal_doip_sequence_reply, index,
                            reply.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                        _calibrationWorkspace.update { if (current()) it.copy(doIpResult =
                            (it.doIpResult + "\n" + line).trimStart()) else it }
                    })
                if (!current()) return@launchEnhancedUdsRead
                if (operation == DoIpDirectRead.Operation.EXCHANGE) {
                    requireNotNull(sequenceProgress).requireComplete(result.commandReplies.size)
                }
                val module = "DoIP 0x" + ecu.uppercase()
                val report = result.dtcs
                // A filtered report is not a complete replacement of the ECU's DTC list.
                if (report != null && operation == DoIpDirectRead.Operation.DTC &&
                    UdsDtcFilter(mask, report.statusAvailabilityMask).canReplaceInventory) {
                    val mapped = report.records.map { it.toDiagnosticDtc(module) }
                    _dtcs.update { old -> if (current()) old.filterNot { it.module == module } + mapped else old }
                }
                val count = result.dtcCount
                val detail = result.dtcDetail
                val rendered = when {
                    operation == DoIpDirectRead.Operation.OBD_IDENTIFY -> localizedContext.getString(
                        if (result.obdProtocolValue == 1) R.string.cal_doip_obd_verified else R.string.cal_doip_obd_unknown,
                        result.obdProtocolValue ?: 0, result.vin.orEmpty())
                    operation == DoIpDirectRead.Operation.OBD_DID -> localizedContext.getString(R.string.cal_doip_obd_data,
                        did, result.data?.joinToString(" ") { "%02X".format(it.toInt() and 255) }.orEmpty())
                    operation == DoIpDirectRead.Operation.SCALING_DID -> localizedContext.getString(
                        R.string.cal_doip_scaling_result, did,
                        result.data?.joinToString(" ") { "%02X".format(it.toInt() and 255) }.orEmpty())
                    result.multiValues.isNotEmpty() -> result.multiValues.joinToString("\n") { row ->
                        localizedContext.getString(R.string.cal_doip_multi_result, row.did, row.data.size,
                            row.data.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    }
                    result.wwhReport != null -> requireNotNull(result.wwhReport).let { wwh ->
                        val unavailable = localizedContext.getString(R.string.cal_status_unresolved)
                        localizedContext.getString(R.string.cal_doip_wwh_result, wwh.kind.subfunction, wwh.records.size,
                            wwh.statusAvailability, wwh.format) + "\n" +
                            localizedContext.getString(R.string.cal_doip_wwh_metadata,
                                wwh.severityAvailability?.let { "%02X".format(it) } ?: unavailable,
                                wwh.readinessGroup?.let { "%02X".format(it) } ?: unavailable) +
                            (wwh.effectiveStatusMask?.let { effective ->
                                "\n" + localizedContext.getString(R.string.cal_doip_wwh_filters,
                                    requireNotNull(wwh.requestedStatusMask), effective,
                                    requireNotNull(wwh.requestedSeverityMask), requireNotNull(wwh.effectiveSeverityMask)) +
                                    (if (wwh.filterAvailable == false) "\n" +
                                        localizedContext.getString(R.string.cal_doip_wwh_filter_unavailable) else "")
                            } ?: "") +
                            wwh.records.joinToString(separator = "") { row ->
                                "\n" + localizedContext.getString(R.string.cal_doip_wwh_record, row.dtc, row.status,
                                    row.severity?.let { "%02X".format(it) } ?: unavailable) +
                                    " — " + renderUdsDtcStatus(row.status, wwh.statusAvailability)
                            }
                    }
                    result.commandReplies.isNotEmpty() ->
                        localizedContext.getString(R.string.cal_doip_sequence_complete,
                            requireNotNull(sequenceProgress).verified, requireNotNull(fixedCommands).size) + "\n" +
                            result.commandReplies.mapIndexed { index, reply ->
                                localizedContext.getString(R.string.cal_doip_sequence_reply, index + 1,
                                    reply.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            }.joinToString("\n")
                    result.decodedExtended != null -> requireNotNull(result.decodedExtended).let { report ->
                        val heading = (result.decodedMemory?.let { localizedContext.getString(R.string.cal_doip_decoded_memory, it) + "\n" } ?: "") +
                            localizedContext.getString(R.string.cal_doip_decoded_extended_result, report.dtc, report.status, report.records.size)
                        (listOf(heading) + report.records.map { row ->
                            localizedContext.getString(R.string.cal_doip_decoded_extended_record_row, row.number,
                                row.data.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                        }).joinToString("\n")
                    }
                    result.decodedSnapshot != null -> requireNotNull(result.decodedSnapshot).let { report ->
                        val heading = (result.decodedMemory?.let { localizedContext.getString(R.string.cal_doip_decoded_memory, it) + "\n" } ?: "") +
                            localizedContext.getString(R.string.cal_doip_decoded_snapshot_result, report.dtc, report.status, report.records.size)
                        (listOf(heading) + report.records.flatMap { row ->
                            listOf(localizedContext.getString(R.string.cal_doip_snapshot_record_result, row.record)) +
                                row.dids.map { item -> localizedContext.getString(R.string.cal_doip_multi_result,
                                    item.did, item.data.size, item.data.joinToString(" ") { "%02X".format(it.toInt() and 255) }) }
                        }).joinToString("\n")
                    }
                    result.allStoredReport != null -> requireNotNull(result.allStoredReport).let { report ->
                        val heading = (result.requestedStoredRecord?.takeIf { it != 255 }?.let {
                            localizedContext.getString(R.string.cal_doip_stored_record_result, it) + "\n"
                        } ?: "") + localizedContext.getString(R.string.cal_doip_all_stored_result, report.records.size)
                        (listOf(heading) + report.records.flatMap { row ->
                            listOf(localizedContext.getString(R.string.cal_doip_stored_record_result, row.record),
                                localizedContext.getString(R.string.cal_doip_detail_result, row.dtc, row.status,
                                    row.rawRecord.joinToString(" ") { "%02X".format(it.toInt() and 255) })) +
                                row.dids.map { item ->
                                    localizedContext.getString(R.string.cal_doip_multi_result, item.did, item.data.size,
                                        item.data.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                                }
                        }).joinToString("\n")
                    }
                    result.storedReport != null -> requireNotNull(result.storedReport).let { stored ->
                        val heading = localizedContext.getString(R.string.cal_doip_stored_record_result, stored.record)
                        val detail = stored.detail
                        heading + "\n" + if (detail == null) localizedContext.getString(R.string.cal_doip_stored_record_empty)
                        else localizedContext.getString(R.string.cal_doip_stored_record_count,
                            detail.records.first().toInt() and 255) + "\n" +
                            localizedContext.getString(R.string.cal_doip_detail_result, detail.dtc, detail.status,
                                detail.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    }
                    result.legacyReport != null -> requireNotNull(result.legacyReport).let { legacy ->
                        val heading = localizedContext.getString(if (legacy.subfunction in 0x0F..0x11)
                            R.string.cal_doip_legacy_mirror_result else R.string.cal_doip_legacy_emissions_result)
                        val list = legacy.list
                        val count = legacy.count
                        val detail = legacy.detail
                        heading + "\n" + when {
                            list != null -> renderUdsDtcList(list, mask)
                            count != null -> renderUdsDtcCount(count, mask)
                            detail != null -> localizedContext.getString(R.string.cal_doip_detail_result, detail.dtc, detail.status,
                                detail.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            else -> error("Missing legacy DTC result")
                        }
                    }
                    result.extendedRecordReport != null -> requireNotNull(result.extendedRecordReport).let { report ->
                        val heading = localizedContext.getString(R.string.cal_doip_extended_record_result, report.record, report.entries.size)
                        heading + (report.availability?.let { "\n" + localizedContext.getString(R.string.cal_doip_extended_record_mask, it) } ?: "") +
                            report.entries.joinToString("\n", prefix = "\n") { entry ->
                                if (report.availability != null) "0x%06X — 0x%02X".format(entry.dtc, entry.status)
                                else localizedContext.getString(R.string.cal_doip_detail_result, entry.dtc, entry.status,
                                    entry.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            }
                    }
                    result.memoryReport != null -> requireNotNull(result.memoryReport).let { memoryReport ->
                        val heading = localizedContext.getString(R.string.cal_doip_memory_result, memoryReport.memory)
                        val list = memoryReport.list
                        val memoryDetailResult = memoryReport.detail
                        heading + "\n" + when {
                            list != null -> renderUdsDtcList(list, didHex.take(2).toInt(16))
                            memoryDetailResult != null -> localizedContext.getString(R.string.cal_doip_detail_result,
                                memoryDetailResult.dtc, memoryDetailResult.status,
                                memoryDetailResult.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            else -> error("Missing memory DTC result")
                        }
                    }
                    detail != null -> localizedContext.getString(R.string.cal_doip_detail_result,
                        detail.dtc, detail.status, detail.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    count != null -> renderUdsDtcCount(count, mask)
                    result.samples.isNotEmpty() -> localizedContext.getString(R.string.cal_doip_monitor_complete, result.samples.size)
                    operation in setOf(DoIpDirectRead.Operation.FIRST_FAILED_DTC, DoIpDirectRead.Operation.FIRST_CONFIRMED_DTC,
                        DoIpDirectRead.Operation.RECENT_FAILED_DTC, DoIpDirectRead.Operation.RECENT_CONFIRMED_DTC) && report != null -> {
                        val title = localizedContext.getString(when (operation) {
                            DoIpDirectRead.Operation.FIRST_FAILED_DTC -> R.string.cal_doip_first_failed
                            DoIpDirectRead.Operation.FIRST_CONFIRMED_DTC -> R.string.cal_doip_first_confirmed
                            DoIpDirectRead.Operation.RECENT_FAILED_DTC -> R.string.cal_doip_recent_failed
                            else -> R.string.cal_doip_recent_confirmed
                        })
                        title + ": " + (report.records.singleOrNull()?.let {
                            renderUdsDtcRecord(it, report.statusAvailabilityMask)
                        } ?: localizedContext.getString(R.string.cal_doip_no_historical_dtc))
                    }
                    operation in setOf(DoIpDirectRead.Operation.SUPPORTED_DTCS, DoIpDirectRead.Operation.PERMANENT_DTCS) && report != null ->
                        localizedContext.getString(if (operation == DoIpDirectRead.Operation.PERMANENT_DTCS)
                            R.string.cal_doip_permanent_result else R.string.cal_doip_supported_result,
                            report.records.size, report.statusAvailabilityMask) +
                            report.records.joinToString(separator = "\n", prefix = "\n") {
                                renderUdsDtcRecord(it, report.statusAvailabilityMask)
                            }
                    result.severityReport != null -> requireNotNull(result.severityReport).let { report ->
                        if (report.count != null)
                            localizedContext.getString(R.string.cal_doip_severity_count_result, report.count,
                                report.availabilityMask, report.formatIdentifier ?: 0)
                        else localizedContext.getString(R.string.cal_doip_severity_list_result, report.records.size, report.availabilityMask) +
                            report.records.joinToString(separator = "\n", prefix = "\n") { row ->
                                localizedContext.getString(R.string.cal_doip_severity_record, row.dtc, row.severity, row.functionalUnit, row.status)
                            }
                    }
                    result.faultCounters != null -> requireNotNull(result.faultCounters).let { rows ->
                        localizedContext.getString(R.string.cal_doip_fault_counters_result, rows.size) +
                            rows.joinToString(separator = "\n", prefix = "\n") {
                                "0x%06X — %d".format(it.dtc, it.counter)
                            }
                    }
                    result.snapshotIndex != null -> requireNotNull(result.snapshotIndex).let { rows ->
                        localizedContext.getString(R.string.cal_doip_snapshot_index_result, rows.size) +
                            rows.joinToString(separator = "\n", prefix = "\n") { "0x%06X — 0x%02X".format(it.dtc, it.record) }
                    }
                    report != null -> renderUdsDtcList(report, mask)
                    operation == DoIpDirectRead.Operation.VIN -> result.vin.orEmpty()
                    else -> result.data?.joinToString(" ") { "%02X".format(it.toInt() and 255) }.orEmpty()
                }
                val monitorReport = if (multiMonitor || operation in setOf(DoIpDirectRead.Operation.MONITOR, DoIpDirectRead.Operation.OBD_MONITOR))
                    DoIpMonitorReport(checkNotNull(result.vin), result.gateway.logicalAddress,
                        target.tester, target.ecu, did, tls, System.currentTimeMillis(),
                        result.samples.map(::doIpSampleRow), obdOnUds = operation in setOf(
                            DoIpDirectRead.Operation.OBD_MONITOR, DoIpDirectRead.Operation.OBD_MULTI_MONITOR),
                        complete = result.samples.size == sampleCount, requestedSamples = sampleCount) else null
                _calibrationWorkspace.update { if (current()) it.copy(doIpReading = false, doIpResult = rendered,
                    doIpTrace = result.trace.map(::doIpTraceLine), doIpMonitorReport = monitorReport) else it }
                if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update {
                    val summary = if (operation == DoIpDirectRead.Operation.EXCHANGE && fixedCommands != null)
                        localizedContext.getString(R.string.cal_doip_sequence_incomplete,
                            requireNotNull(sequenceProgress).verified, fixedCommands.size) else ""
                    it.copy(doIpReading = false, doIpResult =
                        (it.doIpResult + "\n" + summary).trim())
                }
                throw cancelled
            } catch (error: Exception) {
                val baseMessage = doIpFailureMessage(error, R.string.cal_doip_failed)
                val message = if (operation == DoIpDirectRead.Operation.EXCHANGE && fixedCommands != null)
                    localizedContext.getString(R.string.cal_doip_sequence_incomplete,
                        requireNotNull(sequenceProgress).verified, fixedCommands.size) + "\n" + baseMessage else baseMessage
                if (current()) appendCanConsoleSystemEvent(message, succeeded = false)
                if (current()) _calibrationWorkspace.update {
                    val error = message
                    it.copy(doIpReading = false, doIpResult =
                        if (operation in setOf(DoIpDirectRead.Operation.EXCHANGE,
                            DoIpDirectRead.Operation.INVENTORY, DoIpDirectRead.Operation.OBD_INVENTORY) &&
                            it.doIpResult.isNotBlank())
                            it.doIpResult + "\n" + error else error)
                }
            }
        }
    }

    /** Reads and decodes one read-only Camaro signal from the imported OBDb signalset. */
    fun readObdbSignal(signalId: String, protocolNumberText: String) {
        if (!requirePremiumLicense() || !requireMatchingPhysicalCamaro()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isObdbSignalReading = true,
                obdbSignalValue = "",
                obdbSignalMessage = ""
            )
            try {
                check(current() && hasMatchingPhysicalCamaro()) { "Physical Camaro identity required." }
                val catalog = obdbCamaroSignalSet ?: ObdbCamaroSignalSet.load(getApplication<Application>()).also {
                    obdbCamaroSignalSet = it
                }
                val signal = catalog.find(signalId) ?: error("Signal OBDb inconnu : $signalId")
                require(signal.isAvailableForYear(_vehicle.value.modelYear)) {
                    "Cette définition n'est pas disponible pour l'année du véhicule sélectionné."
                }
                require(signal.hasSupportedPhysicalCanAddressing) {
                    "Adresse CAN non résolue dans la source OBDb : lecture désactivée pour éviter d'inventer une adresse."
                }
                require(signal.service == 0x22) { "Seuls les DID UDS 0x22 de ce catalogue sont actuellement pris en charge." }
                val requestId = signal.requestCanId!!
                val responseId = signal.responseCanId!!
                val did = signal.identifierHex.toInt(16)
                val protocolNumber = protocolNumberText.toIntOrNull()
                    ?: error("Profil CAN invalide.")
                // Imported OBDb headers currently describe normal 11-bit ISO 15765.
                // A different physical bus/format must not be inferred from the UI.
                require(protocolNumber in setOf(33, 35) &&
                    protocolNumber in obdManager.availableUdsReadProfiles(requestId, responseId)) {
                    "The selected profile is incompatible with this OBDb signal."
                }
                val raw = obdManager.withSelectedUdsReadSession(
                        requestCanId = requestId,
                        responseCanId = responseId,
                        protocolNumber = protocolNumber,
                        timeoutMs = 5000L,
                        readDids = setOf(did)
                    ) { client ->
                        check(current() && hasMatchingPhysicalCamaro()) { "Physical Camaro identity changed." }
                        client.readDataByIdentifier(did)
                    }
                if (!current() || !hasMatchingPhysicalCamaro()) return@launchEnhancedUdsRead
                val decoded = signal.decode(raw)
                val rendered = when {
                    decoded.unavailable -> localizedContext.getString(R.string.vm_sentinel_unavailable)
                    decoded.mappedLabel != null -> decoded.mappedLabel
                    decoded.value != null -> {
                        val number = java.text.DecimalFormat("0.###", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT))
                            .format(decoded.value)
                        "$number ${decoded.unit}"
                    }
                    else -> decoded.raw
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isObdbSignalReading = false,
                    obdbSignalValue = "$rendered\nRAW_DEC=${decoded.raw} • DID=0x${signal.identifierHex}",
                    obdbSignalMessage = localizedContext.getString(
                        R.string.vm_obdb_signal_read, signal.name,
                        requestId.toString(16).uppercase(), responseId.toString(16).uppercase()
                    )
                )
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isObdbSignalReading = false)
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launchEnhancedUdsRead
                reportConnectionLoss(error)
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isObdbSignalReading = false,
                    obdbSignalValue = "",
                    obdbSignalMessage = localizedContext.getString(R.string.msg_obdb_signal_read_failed)
                )
            }
        }
    }

    /** Opens the Windows J2534 PC bridge for a real VXDIAG PassThru provider. */
    fun connectJ2534Bridge(
        host: String,
        portText: String,
        pairingToken: String,
        requestCanIdHex: String,
        responseCanIdHex: String,
        protocolNumberText: String
    ) {
        if (!requirePremiumLicense()) return
        // Validate all form fields BEFORE invalidating an active OBD/J2534
        // session; malformed input must not disconnect a working adapter.
        val connectionForm = try {
            J2534BridgeConnectionForm.parse(
                host, portText, pairingToken,
                requestCanIdHex, responseCanIdHex, protocolNumberText
            )
        } catch (_: IllegalArgumentException) {
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                j2534BridgeMessage = localizedContext.getString(
                    R.string.msg_j2534_bridge_invalid_form
                )
            )
            return
        }
        val attempt = nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        previousAttempt?.cancel()
        connectionAttemptJob = viewModelScope.launch {
            beginBusyOperation()
            try {
                try {
                    previousAttempt?.join()
                    if (attempt != connectionAttemptGeneration) return@launch
                    val activeMonitor = canMonitorJob
                    val activeRequest = detachCanRequest()
                    markAdapterDisconnected()
                    val detachedMonitor = detachedCanMonitorJob
                    val detachedRequest = detachedCanRequestJob
                    activeMonitor?.join()
                    activeRequest?.join()
                    detachedMonitor?.join()
                    detachedRequest?.join()
                    if (attempt != connectionAttemptGeneration) return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isJ2534BridgeConnecting = true,
                    isJ2534BridgeConnected = false,
                    isJ2534MemoryReadAvailable = false,
                    j2534BridgeMessage = ""
                )
                try {
                    val result = obdManager.connectJ2534Bridge(
                        host = connectionForm.host,
                        port = connectionForm.port,
                        pairingToken = connectionForm.pairingCode,
                        requestCanId = connectionForm.requestCanId,
                        responseCanId = connectionForm.responseCanId,
                        can29Bit = connectionForm.can29Bit,
                        protocolNumber = connectionForm.protocolNumber
                    ).getOrThrow()
                    if (attempt != connectionAttemptGeneration) {
                        obdManager.disconnect()
                        return@launch
                    }
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        isJ2534BridgeConnecting = false,
                        isJ2534BridgeConnected = true,
                        isJ2534MemoryReadAvailable = obdManager.isJ2534MemoryReadAvailable(),
                        j2534BridgeMessage = localizedContext.getString(R.string.vm_j2534_connected, result)
                    )
                    _isStreamingLive.value = obdManager.isStandardObdReadAvailable()
                } catch (cancelled: CancellationException) {
                    if (attempt == connectionAttemptGeneration) {
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isJ2534BridgeConnecting = false)
                    }
                    throw cancelled
                } catch (error: Exception) {
                    if (attempt == connectionAttemptGeneration) {
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            isJ2534BridgeConnecting = false,
                            isJ2534BridgeConnected = false,
                            isJ2534MemoryReadAvailable = false,
                            j2534BridgeMessage = localizedContext.getString(R.string.msg_j2534_bridge_connect_failed)
                        )
                    }
                } finally {
                    if (attempt == connectionAttemptGeneration) {
                        connectionAttemptJob = null
                    }
                }
            } finally {
                endBusyOperation()
            }
        }
    }

    /** Disconnect any selected adapter (USB, BLE, Wi-Fi, J2534 or simulation).
     * Obsolete connection attempts and console jobs must complete teardown
     * before the manager socket/USB handle can be closed.
     */
    fun disconnectSelectedAdapter() {
        val nativeCleanup = nativeFunctionalCleanup
        nativeCleanup?.cancel()
        val attempt = nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        previousAttempt?.cancel()
        // Register the disconnect itself as the active transition. A subsequent
        // connection must cancel/join this cleanup before opening new hardware.
        connectionAttemptJob = viewModelScope.launch {
            beginBusyOperation()
            try {
                previousAttempt?.join()
                nativeCleanup?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                val activeMonitor = canMonitorJob
                val activeRequest = detachCanRequest()
                stopCanMonitor()
                val detachedMonitor = detachedCanMonitorJob
                val detachedRequest = detachedCanRequestJob
                activeMonitor?.join()
                activeRequest?.join()
                detachedMonitor?.join()
                detachedRequest?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                obdManager.disconnect()
                markAdapterDisconnected()
                _connectionMessage.value = null
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isJ2534BridgeConnecting = false,
                    isJ2534BridgeConnected = false,
                    isJ2534MemoryReadAvailable = false,
                    j2534BridgeMessage = localizedContext.getString(R.string.vm_pc_bridge_disconnected)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (attempt == connectionAttemptGeneration) connectionAttemptJob = null
                endBusyOperation()
            }
        }
    }

    /** The bridge uses the same serialized teardown as USB, BLE and Wi-Fi. */
    fun disconnectJ2534Bridge() = disconnectSelectedAdapter()

    /**
     * Runs two REAL ECU memory reads through a connected J2534 PC bridge, then
     * saves the resulting integrity-checked ZIP through Android SAF. The PC
     * must independently authorize the target VIN, channel and address map.
     */
    @Volatile private var memoryCaptureGeneration = 0L
    @Volatile private var memoryCaptureJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }

    fun captureJ2534Memory(fileName: String, request: J2534LiveMemoryBackup.Request) {
        if (!requirePremiumLicense()) return
        if (functionalCampaignBlocked() || _calibrationWorkspace.value.isJ2534MemoryCapturing) {
            _calibrationWorkspace.update { it.copy(j2534MemoryCaptureMessage = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        val captureGeneration = ++memoryCaptureGeneration
        val accountGeneration = accountSessionGeneration
        val connectionGeneration = connectionAttemptGeneration
        val selected = _vehicle.value
        fun current() = captureGeneration == memoryCaptureGeneration &&
            isCurrentAccountGeneration(accountGeneration) &&
            connectionGeneration == connectionAttemptGeneration &&
            _vehicle.value == selected && request.expectedVin == selected.vin.uppercase(java.util.Locale.ROOT) && hasPremiumLicense()
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isJ2534MemoryCapturing = true,
            j2534MemoryCaptureBytesRead = 0L,
            j2534MemoryCaptureTotalBytes = request.lengthBytes.toLong() * 2,
            j2534MemoryCaptureMessage = ""
        )
        memoryCaptureJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                check(current()) {
                    "Selected vehicle VIN has changed."
                }
                check(obdManager.isJ2534BridgeConnected()) {
                    "A real J2534 adapter must be connected."
                }
                var acquired: J2534LiveMemoryBackup.CaptureResult? = null
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), fileName, "application/zip",
                    category = CamaroDiagExportStorage.Category.ECU_BACKUPS,
                    beforePublish = { check(current()) },
                    verifyStaged = { staged ->
                        check(current()) { "ECU backup context changed before ZIP verification." }
                        val capture = checkNotNull(acquired) {
                            "No complete ECU acquisition was returned for this ZIP."
                        }
                        val restored = EcuBackupArchive.import(
                            staged, EcuBackupArchive.MAX_J2534_IMPORT_UNCOMPRESSED_BYTES
                        )
                        val original = capture.manifest.entries.single()
                        val entry = restored.manifest.entries.single()
                        check(restored.verification.consistent &&
                            restored.manifest.vehicleVin == request.expectedVin &&
                            restored.manifest.channel == capture.manifest.channel &&
                            restored.manifest.channel?.diagnosticSession == request.diagnosticSession &&
                            restored.manifest.firmwareEvidence == capture.manifest.firmwareEvidence &&
                            restored.manifest.createdAtUtcMillis == capture.manifest.createdAtUtcMillis &&
                            restored.manifest.controllerLabel == capture.manifest.controllerLabel &&
                            entry == original &&
                            entry.origin == EcuBackupManifest.Origin.REPORTED_HARDWARE_READ &&
                            entry.region == request.region &&
                            entry.startAddress == request.address &&
                            entry.expectedBytes == request.lengthBytes.toLong() &&
                            restored.manifest.coverage.status == EcuBackupCoverage.Status.PARTIAL &&
                            !restored.manifest.hardwareProvenanceVerified
                        ) { "Staged ECU backup ZIP differs from the verified physical acquisition." }
                    }
                ) { output ->
                    acquired = obdManager.captureAndExportJ2534Memory(request, output) { progress ->
                        check(current()) { "Vehicle or account changed while ECU memory was being read." }
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            j2534MemoryCaptureBytesRead = progress.totalBytesRead,
                            j2534MemoryCaptureTotalBytes = progress.requiredBytesRead
                        )
                    }
                }
                check(current()) {
                    "Vehicle or account changed during ECU capture."
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isJ2534MemoryCapturing = false,
                    j2534MemoryCaptureMessage =
                        localizedContext.getString(R.string.cal_live_memory_saved) + "\n" +
                            localizedContext.getString(R.string.cal_live_memory_partial_notice) + "\n" +
                            savedPath
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launch
                // A full folder/revoked grant is not an ECU disconnection.
                if (error !is CamaroDiagExportStorage.ExportStorageException) reportConnectionLoss(error)
                if (!current()) return@launch
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isJ2534MemoryCapturing = false,
                    j2534MemoryCaptureMessage =
                        localizedContext.getString(R.string.cal_live_memory_failed) +
                            " " + error.message.orEmpty().take(160)
                )
            } finally {
                // A disconnected capture must release its busy flag, without
                // allowing an old operation to clear a new account's capture.
                if (captureGeneration == memoryCaptureGeneration &&
                    isCurrentAccountGeneration(accountGeneration)) {
                    _calibrationWorkspace.update { it.copy(isJ2534MemoryCapturing = false) }
                }
            }
        }
    }

    /** Reads one UDS DID using the selected physical transport and service-data CAN IDs. */
    fun readUdsDid(requestCanIdHex: String, responseCanIdHex: String, didHex: String, protocolNumberText: String) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isUdsReading = true,
                udsDidResponse = "",
                udsMessage = ""
            )
            try {
                fun parseHex(value: String, maxDigits: Int): Int {
                    val normalized = value.trim().removePrefix("0x").removePrefix("0X")
                    require(normalized.isNotEmpty() && normalized.length <= maxDigits &&
                        normalized.all { it.digitToIntOrNull(16) != null }) { "Identifiant hexadécimal invalide : $value" }
                    return normalized.toInt(16)
                }
                val requestId = parseHex(requestCanIdHex, 8)
                val responseId = parseHex(responseCanIdHex, 8)
                val did = parseHex(didHex, 4)
                require(requestId != responseId) { "Les CAN ID de requête et de réponse doivent être différents." }
                val protocolNumber = protocolNumberText.toIntOrNull()
                    ?: error("Profil CAN invalide.")
                require(protocolNumber in setOf(33, 34, 35, 36, 63, 64)) { "Profil CAN non pris en charge." }
                val data = obdManager.withSelectedUdsReadSession(
                        requestCanId = requestId,
                        responseCanId = responseId,
                        protocolNumber = protocolNumber,
                        timeoutMs = 5000L,
                        readDids = setOf(did)
                    ) { client -> client.readDataByIdentifier(did) }
                if (!current()) return@launchEnhancedUdsRead
                val hex = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                val isVinDid = did == 0xF190
                val rendered = if (isVinDid) {
                    val ascii = data.toString(Charsets.US_ASCII).trim().trim('\u0000')
                    if (ascii.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) "$ascii\n$hex" else hex
                } else hex
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDidResponse = rendered,
                    udsMessage = localizedContext.getString(
                        R.string.vm_uds_response_received, responseId.toString(16).uppercase()
                    )
                )
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isUdsReading = false)
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launchEnhancedUdsRead
                reportConnectionLoss(error)
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDidResponse = "",
                    udsMessage = localizedContext.getString(R.string.msg_uds_read_failed)
                )
            }
        }
    }

    private fun renderUdsDtcStatus(status: Int, availability: Int): String {
        val keys = listOf(R.string.cal_uds_bit_failed, R.string.cal_uds_bit_failed_cycle,
            R.string.cal_uds_bit_pending, R.string.cal_uds_bit_confirmed,
            R.string.cal_uds_bit_incomplete_since_clear, R.string.cal_uds_bit_failed_since_clear,
            R.string.cal_uds_bit_incomplete_cycle, R.string.cal_uds_bit_warning)
        val labels = keys.mapIndexedNotNull { bit, key ->
            if ((status and availability and (1 shl bit)) != 0) localizedContext.getString(key) else null
        }
        return when {
            availability == 0 -> localizedContext.getString(R.string.cal_uds_status_unavailable)
            labels.isEmpty() -> localizedContext.getString(R.string.cal_uds_status_none_asserted)
            else -> labels.joinToString(", ")
        }
    }

    private fun renderUdsDtcRecord(record: DecodedUdsDtcRecord, availability: Int): String =
        "0x%06X — 0x%02X — %s".format(record.rawDtc, record.statusByte,
            renderUdsDtcStatus(record.statusByte, availability))

    private fun renderUdsDtcFilter(filter: UdsDtcFilter): String =
        "\n" + localizedContext.getString(R.string.cal_uds_effective_mask, filter.effectiveMask) +
            (if (filter.available) "" else "\n" + localizedContext.getString(R.string.cal_uds_filter_unavailable))

    private fun renderUdsDtcList(report: UdsDtcReport, requestedMask: Int): String =
        localizedContext.getString(R.string.cal_doip_filtered_dtc_result,
            report.records.size, requestedMask, report.statusAvailabilityMask) +
            renderUdsDtcFilter(UdsDtcFilter(requestedMask, report.statusAvailabilityMask)) +
            report.records.joinToString(separator = "", prefix = "") {
                "\n" + renderUdsDtcRecord(it, report.statusAvailabilityMask)
            }

    private fun renderUdsDtcCount(report: UdsDtcCountReport, requestedMask: Int): String =
        localizedContext.getString(R.string.cal_doip_count_result,
            report.count, requestedMask, report.availabilityMask, report.formatIdentifier) +
            renderUdsDtcFilter(UdsDtcFilter(requestedMask, report.availabilityMask))

    /** Reads UDS ReadDTCInformation (0x19/0x02) from the selected physical ECU. */
    fun readUdsDtcs(requestCanIdHex: String, responseCanIdHex: String, protocolNumberText: String) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isUdsReading = true,
                udsDtcResponse = "",
                udsMessage = ""
            )
            try {
                fun parseHex(value: String): Int {
                    val normalized = value.trim().removePrefix("0x").removePrefix("0X")
                    require(normalized.isNotEmpty() && normalized.length <= 8 &&
                        normalized.all { it.digitToIntOrNull(16) != null }) { "CAN ID hexadécimal invalide : $value" }
                    return normalized.toInt(16)
                }
                val requestId = parseHex(requestCanIdHex)
                val responseId = parseHex(responseCanIdHex)
                require(requestId != responseId)
                val protocolNumber = protocolNumberText.toIntOrNull()
                    ?: error("Profil CAN invalide.")
                require(protocolNumber in setOf(33, 34, 35, 36, 63, 64)) { "Profil CAN non pris en charge." }
                val report = obdManager.withSelectedUdsReadSession(
                        requestCanId = requestId,
                        responseCanId = responseId,
                        protocolNumber = protocolNumber,
                        timeoutMs = 5000L
                    ) { client -> client.readDtcReport() }
                if (!current()) return@launchEnhancedUdsRead
                val moduleId = "ECU ${responseCanIdHex.uppercase()}"
                val mappedDtcs = report.records.map { record ->
                    val baseCode = record.code.substringBefore('-')
                    val standard = DtcCatalogRegistry.genericDescription(baseCode)
                    // A raw CAN response address is not an identified ECU family.
                    // Keep UDS results generic until module discovery confirms ECM identity.
                    val vehicleSpecific = if (moduleId == "ECM") {
                        CamaroDtcCatalog.find(baseCode, _vehicle.value)
                    } else {
                        null
                    }
                    val rawCode = "0x${record.rawDtc.toString(16).uppercase().padStart(6, '0')}"
                    record.toDiagnosticDtc(moduleId).copy(
                        descEn = vehicleSpecific?.meaningEn ?: standard?.first
                            ?: "Raw OEM DTC $rawCode; no verified definition is loaded for this ECU.",
                        descFr = vehicleSpecific?.meaningFr ?: standard?.second
                            ?: "DTC constructeur brut $rawCode ; aucune définition vérifiée n'est chargée pour ce calculateur."
                    )
                }
                if (UdsDtcFilter(255, report.statusAvailabilityMask).canReplaceInventory)
                    _dtcs.update { old -> if (current()) old.filterNot { it.module == moduleId } + mappedDtcs else old }
                val rendered = renderUdsDtcList(report, 255)
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDtcResponse = rendered,
                    udsMessage = localizedContext.getString(R.string.vm_uds_read_complete)
                )
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isUdsReading = false)
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launchEnhancedUdsRead
                reportConnectionLoss(error)
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDtcResponse = "",
                    udsMessage = localizedContext.getString(R.string.msg_uds_dtc_read_failed)
                )
            }
        }
    }

    /** Reads only standardized OBD Mode 09 calibration identifiers; this is not a binary map read. */
    /**
     * Export SAE Mode 09 identification only; this is explicitly NOT an ECU-memory
     * backup and never grants any permission to write calibrations.
     */
    fun exportEcuIdentification(fileName: String) {
        if (!requirePremiumLicense()) return
        val accountUid = authenticatedAccountUid ?: return
        val profile = _vehicle.value
        val observation = _calibrationWorkspace.value
        val accountGeneration = accountSessionGeneration
        val connectionGeneration = connectionAttemptGeneration
        val mode09Generation = calibrationIdentityGeneration
        val gmGeneration = gmlanIdentityGeneration
        fun current() = authenticatedAccountUid == accountUid &&
            isCurrentAccountGeneration(accountGeneration) &&
            connectionGeneration == connectionAttemptGeneration &&
            mode09Generation == calibrationIdentityGeneration &&
            gmGeneration == gmlanIdentityGeneration &&
            _vehicle.value == profile && hasPremiumLicense()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                require(observation.canExportIdentification) { "No completed ECU identity can be exported." }
                fun lines(value: String) = JSONArray(value.lines().map(String::trim).filter(String::isNotEmpty))
                val report = JSONObject().apply {
                    put("format", "CamaroDiag-ecu-identity-v1")
                    put("source", if (observation.hasMode09Identification) "SAE-J1979-Mode09-read-only" else "J2534-GMLAN-read-only")
                    observation.gmlanIdentity?.let { identity ->
                        put("gmlanIdentity", JSONObject().apply {
                            put("source", "GMLAN-1A-physical-J2534")
                            put("vin", identity.vin)
                            put("operatingSystemId", identity.operatingSystemId)
                            put("osDid", identity.osDid)
                            put("responseCanId", identity.responseCanId)
                            put("physicalRead", true)
                            put("readOnly", true)
                            put("flashQualified", false)
                        })
                    }
                    put("exportedAtUtcMillis", System.currentTimeMillis())
                    put("vehicleYear", profile.modelYear)
                    put("vehicleEngine", profile.engine.rpo)
                    put("selectedVehicleVin", profile.vin)
                    put("observedEcuVin", observation.ecuVinResponse.trim().takeIf(String::isNotEmpty) ?: JSONObject.NULL)
                    put("ecuNames", lines(observation.ecuNameResponse))
                    put("calibrationIds", lines(observation.calibrationIdResponse))
                    put("calibrationVerificationNumbers", lines(observation.cvnResponse))
                    put("respondingCanAddresses", JSONArray(observation.respondingEcuAddresses))
                    put("observationFromSimulation", observation.ecuIdentityFromSimulation)
                    put(
                        "responderAttribution",
                        Lfx2012ControllerReferences
                            .classifyResponderAttribution(observation.respondingEcuAddresses).name
                    )
                    // Mode 09 aggregated fields do not prove that each identifier
                    // was returned by the same ECU, even with one responder address.
                    put("calibrationIdCvnAttributionVerified", false)
                    // Separate attributed subset; flattened Mode 09 fields above
                    // remain unqualified, including positional CALID/CVN association.
                    observation.fuelIdentityCurrent?.takeIf {
                        !observation.ecuIdentityFromSimulation &&
                            it.vin == profile.vin.trim().uppercase(java.util.Locale.ROOT)
                    }?.let { captured ->
                        put("primaryMode09Evidence", JSONObject().apply {
                            put("source", captured.source.name)
                            put("vin", captured.vin)
                            put("responseCanId", captured.responder)
                            put("capturedAtUtcMillis", captured.capturedAtUtcMillis)
                            put("calibrationIds", JSONArray(captured.calibrationIds))
                            put("calibrationVerificationNumbers", JSONArray(captured.cvns))
                            put("ecuName", captured.ecuName ?: JSONObject.NULL)
                            put("readOnly", true)
                            put("firmwareCompatibilityValidated", false)
                        })
                    }
                    put(
                        "observedFingerprintComplete",
                        Lfx2012ControllerReferences.hasCompleteReadOnlyFingerprint(
                            Lfx2012ControllerReferences.ObservedIdentity(
                                ecuName = observation.ecuNameResponse.trim().takeIf(String::isNotEmpty),
                                calibrationIds = observation.calibrationIdResponse.lines(),
                                calibrationVerificationNumbers = observation.cvnResponse.lines(),
                                simulated = observation.ecuIdentityFromSimulation
                            )
                        )
                    )
                    put("ecuMemoryBackedUp", false)
                    put("firmwareCompatibilityValidated", false)
                    put("calibrationWritingPermitted", false)
                }
                if (!current()) return@launch
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), fileName, "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS, beforePublish = { check(current() && hasPremiumLicense()) }
                ) { it.write(report.toString(2).toByteArray(Charsets.UTF_8)) }
                if (current()) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        message = getApplication<Application>()
                            .getString(R.string.flexfuel_lfx2012_export_success) + "\n" + savedPath
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        message = getApplication<Application>()
                            .getString(R.string.flexfuel_lfx2012_export_failed)
                    )
                }
            }
        }
    }

    /**
     * C4: one physical, read-only fuel composition/trim survey for the selected
     * 2012 LFX. No changes to ECU calibration, adaptive fuel cells or VIN.
     * The UI never promotes this reading to proof of an installed sensor.
     */
    fun canReadPhysicalFuelSurvey(): Boolean = obdManager.isPhysicalFuelSurveyAvailable()

    fun readLfx2012FuelSnapshot() {
        if (!requirePremiumLicense()) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = _connectionMessage.value.orEmpty()) }
            return
        }
        val vehicle = _vehicle.value
        val expectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!Lfx2012FuelReadOnly.isTargetProfile(vehicle.modelYear, vehicle.engine.rpo, expectedVin)) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = localizedContext.getString(R.string.flexfuel_lfx2012_profile_required)) }
            return
        }
        if (functionalCampaignBlocked() || _calibrationWorkspace.value.isReading) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        if (!canReadPhysicalFuelSurvey()) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = localizedContext.getString(R.string.flexfuel_lfx2012_channel_required)) }
            return
        }
        if (_calibrationWorkspace.value.isFuelSnapshotReading) return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val generation = ++fuelSnapshotGeneration
        val profile = currentSimulationProfile
        fun current() = isCurrentAccountGeneration(account) &&
            currentSimulationProfile == profile && !obdManager.isSimulationActive &&
            generation == fuelSnapshotGeneration &&
            connection == connectionAttemptGeneration &&
            _vehicle.value == vehicle && hasPremiumLicense()
        // Retain only the prior verified sample from this context for a
        // manual cancellation. Never publish it after identity or link loss.
        val previousSnapshot = _calibrationWorkspace.value.fuelReadOnlySnapshot
            ?.takeIf { it.verifiedVin == expectedVin && it.verifiedResponder != null }
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isFuelSnapshotReading = true, fuelReadOnlySnapshot = null,
            fuelSnapshotError = ""
        )
        fuelSnapshotJob = viewModelScope.launch {
            try {
                if (!current()) return@launch
                check(canReadPhysicalFuelSurvey()) {
                    localizedContext.getString(R.string.flexfuel_lfx2012_channel_required)
                }
                fun guard() { if (!current()) throw CancellationException("Fuel acquisition context changed") }
                val survey = withContext(Dispatchers.IO) {
                    obdManager.readPhysicalFuelSurvey(expectedVin, ::guard)
                }
                guard()
                val captured = Lfx2012FuelReadOnly.inspectVerified(survey, expectedVin, System.currentTimeMillis())
                // Serialize publishing a completed physical read with vehicle/
                // connection changes on the UI dispatcher. Otherwise the VIN
                // could change between the IO-thread guard and history append.
                withContext(Dispatchers.Main) {
                    if (current() && captured.verifiedVin == expectedVin) {
                        _observedStandardVin.value = expectedVin
                        val validVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
                            .takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
                        val historySummary = if (validVin != null) {
                            fuelHistory.append(
                                Lfx2012FuelSessionHistory.SessionIdentity(
                                    validVin, "account-$account-connection-$connection",
                                    captured.source, captured.verifiedResponder
                                ), captured
                            )
                        } else null
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            isFuelSnapshotReading = false,
                            fuelReadOnlySnapshot = captured,
                            fuelHistoryCount = historySummary?.count ?: 0,
                            fuelHistorySummary = historySummary,
                            fuelSnapshotError = ""
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(fuelReadOnlySnapshot = previousSnapshot,
                        fuelSnapshotError = localizedContext.getString(R.string.flexfuel_lfx2012_cancelled))
                }
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    if (current()) _calibrationWorkspace.value =
                        _calibrationWorkspace.value.copy(
                            isFuelSnapshotReading = false,
                            fuelReadOnlySnapshot = null,
                            fuelSnapshotError = error.message.orEmpty().take(180)
                        )
                }
            } finally {
                if (current() && _calibrationWorkspace.value.isFuelSnapshotReading) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        isFuelSnapshotReading = false
                    )
                }
            }
        }
    }

    /** Pin a physical survey only while its exact displayed sample is current.
     * The baseline is local and is invalidated with the connection history. */
    fun pinLfx2012FuelReference() {
        if(!hasPremiumLicense()||obdManager.isSimulationActive||!canReadPhysicalFuelSurvey()||
            fuelSnapshotJob?.isCompleted==false)return
        val state=_calibrationWorkspace.value
        if(state.isFuelSnapshotReading||state.fuelSnapshotError.isNotBlank())return
        val sample=state.fuelReadOnlySnapshot?:return
        val history=state.fuelHistorySummary?:return
        val selected=_vehicle.value
        val vin=selected.vin.trim().uppercase(java.util.Locale.ROOT)
        if(!Lfx2012FuelReadOnly.isTargetProfile(selected.modelYear,selected.engine.rpo,vin)||
            sample.verifiedVin!=vin||history.session.vin!=vin||
            history.session.sessionId!="account-$accountSessionGeneration-connection-$connectionAttemptGeneration"||
            history.session.source!=sample.source||history.session.responder!=sample.verifiedResponder)return
        val pinned=fuelHistory.pinLatest(history.session,sample.observedAtUtcMillis)?:return
        _calibrationWorkspace.update{it.copy(fuelHistorySummary=pinned)}
    }

    fun clearLfx2012FuelReference() {
        if(!hasPremiumLicense()||fuelSnapshotJob?.isCompleted==false||_calibrationWorkspace.value.isFuelSnapshotReading)return
        val report=fuelHistory.clearReference()
        _calibrationWorkspace.update{it.copy(fuelHistorySummary=report)}
    }

    /** Stop only the pending survey; retain exclusive ownership until cleanup. */
    fun stopLfx2012FuelSnapshot() {
        fuelSnapshotJob?.cancel()
    }

    /**
     * Export only readings captured in the active vehicle/connection context.
     * This uses the same private export store as ECU identity reports.
     */
    fun exportLfx2012FuelHistory(fileName: String,pinnedComparison:Boolean=false) {
        if (!requirePremiumLicense()) return
        val vehicle = _vehicle.value
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val generation = fuelSnapshotGeneration
        val profile = currentSimulationProfile
        fun selectedSamples()=if(pinnedComparison)fuelHistory.copyPinnedPair()else fuelHistory.copySamples()
        val observed = selectedSamples()
        val decision = Lfx2012FuelHistoryExportPolicy.evaluate(
            observed, selectedSamples(), _calibrationWorkspace.value.isFuelSnapshotReading
        )
        if (decision != Lfx2012FuelHistoryExportPolicy.Decision.READY) {
            val message = when (decision) {
                Lfx2012FuelHistoryExportPolicy.Decision.READING -> R.string.fuel_history_export_reading
                Lfx2012FuelHistoryExportPolicy.Decision.EMPTY -> R.string.fuel_history_export_empty
                Lfx2012FuelHistoryExportPolicy.Decision.UNVERIFIED -> R.string.fuel_history_export_unverified
                Lfx2012FuelHistoryExportPolicy.Decision.CHANGED -> R.string.fuel_history_export_changed
                else -> R.string.flexfuel_lfx2012_history_failed
            }
            _calibrationWorkspace.update { it.copy(message = localizedContext.getString(message)) }
            return
        }
        fun current() = isCurrentAccountGeneration(account) &&
            currentSimulationProfile == profile && !obdManager.isSimulationActive &&
            connectionAttemptGeneration == connection &&
            fuelSnapshotGeneration == generation &&
            _vehicle.value == vehicle && hasPremiumLicense() &&
            Lfx2012FuelHistoryExportPolicy.canPublish(
                observed, selectedSamples(),
                _calibrationWorkspace.value.isFuelSnapshotReading
            )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                check(observed.isNotEmpty()) { "No fuel observations to export" }
                val expectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
                check(observed.all {
                    it.identity.vin == expectedVin &&
                        it.identity.sessionId == "account-$account-connection-$connection"
                }) { "Fuel history session no longer matches the selected vehicle" }
                val path = CamaroDiagExportStorage.write(
                    getApplication<Application>(), fileName, "text/csv",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = { check(current()) }
                ) { stream ->
                    java.io.OutputStreamWriter(stream, Charsets.UTF_8).apply {
                        if(pinnedComparison||observed.any{it.snapshot.operatingContext.isNotEmpty()})
                            Lfx2012FuelHistoryCsv.exportDetailed(observed,this)
                        else Lfx2012FuelHistoryCsv.export(observed, this)
                        flush()
                    }
                }
                withContext(Dispatchers.Main){
                    if(current())_calibrationWorkspace.update{it.copy(
                        message=getApplication<Application>().getString(R.string.flexfuel_lfx2012_history_saved)+"\n"+path)}
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                withContext(Dispatchers.Main){
                    if(current())_calibrationWorkspace.update{it.copy(
                        message=getApplication<Application>().getString(R.string.flexfuel_lfx2012_history_failed))}
                }
            }
        }
    }

    /** A pinned, real ECM Mode 09 responder is mandatory for Android direct
     * GMLAN identity. A CAN address listed in the profile alone does not count
     * as evidence that the physical ECU uses that endpoint. */
    fun canReadGmlanIdentification(): Boolean {
        if (!hasMatchingPhysicalCamaro() || obdManager.isDemoMode ||
            obdManager.isSimulationActive) return false
        if (obdManager.isJ2534BridgeConnected()) return true
        val workspace = _calibrationWorkspace.value
        val vin = _vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        return !workspace.ecuIdentityFromSimulation &&
            workspace.physicalEcmVinMode09Matched &&
            workspace.ecuVinResponse.trim().uppercase(java.util.Locale.ROOT) == vin &&
            workspace.vinComparison?.matches == true &&
            workspace.respondingEcuAddresses.any { address ->
                address.trim().removePrefix("0x").removePrefix("0X")
                    .equals("7E8",ignoreCase=true)
            } &&
            33 in obdManager.availableUdsReadProfiles(0x7E0,0x7E8)
    }

    fun canReadFlexFuelVatCandidates(): Boolean {
        val vehicle = _vehicle.value
        val state = _calibrationWorkspace.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        return Lfx2012FuelReadOnly.isTargetProfile(vehicle.modelYear,vehicle.engine.rpo,vin) &&
            hasMatchingPhysicalCamaro() && !obdManager.isDemoMode && !obdManager.isSimulationActive &&
            !state.ecuIdentityFromSimulation && state.physicalEcmVinMode09Matched &&
            state.ecuVinResponse == vin && state.vinComparison?.matches == true &&
            !state.gmlanIdentityFailed && state.gmlanIdentity?.let {
                it.vin == vin && it.operatingSystemId == "12648907" &&
                    it.responseCanId.removePrefix("0x").removePrefix("0X").equals("7E8",true)
            } == true && 33 in obdManager.availableUdsReadProfiles(0x7E0,0x7E8)
    }

    /** Explicitly invoked candidate read only; no background transmission. */
    fun readFlexFuelVatCandidates() {
        if (!requirePremiumLicense() || !requireMatchingPhysicalCamaro() ||
            functionalCampaignBlocked() || _calibrationWorkspace.value.isGmlanReading ||
            !canReadFlexFuelVatCandidates()) return
        val account=accountSessionGeneration
        val connection=connectionAttemptGeneration
        val vehicle=_vehicle.value
        val generation=++gmlanIdentityGeneration
        fun current() = isCurrentAccountGeneration(account) &&
            connection==connectionAttemptGeneration && generation==gmlanIdentityGeneration &&
            vehicle==_vehicle.value && hasPremiumLicense()
        _calibrationWorkspace.update { it.copy(isGmlanReading=true,
            flexFuelVatRead=null,flexFuelVatReadFailed=false) }
        gmlanIdentityJob=viewModelScope.launch {
            try {
                fun guard() {
                    if(!current() || !canReadFlexFuelVatCandidates())
                        throw CancellationException("FlexFuel candidate read context changed")
                }
                guard()
                val report=obdManager.readSelectedFlexFuelVatCandidates(
                    vehicle.vin.trim().uppercase(java.util.Locale.ROOT),::guard)
                guard()
                _calibrationWorkspace.update { it.copy(flexFuelVatRead=report) }
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                if(current()) _calibrationWorkspace.update { it.copy(flexFuelVatReadFailed=true) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if(current()) {
                    reportConnectionLoss(error)
                    if(current()) _calibrationWorkspace.update { it.copy(flexFuelVatReadFailed=true) }
                }
            } finally {
                if(current()) _calibrationWorkspace.update { it.copy(isGmlanReading=false) }
            }
        }
    }

    /** Keep the legacy GM observation separate from generic OBD Mode 09. */
    fun readGmlanIdentification() {
        if (!requirePremiumLicense() || !requireMatchingPhysicalCamaro()) return
        if (functionalCampaignBlocked() || _calibrationWorkspace.value.isGmlanReading) {
            _calibrationWorkspace.update { it.copy(message = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val vehicle = _vehicle.value
        val generation = ++gmlanIdentityGeneration
        fun current(): Boolean =
            isCurrentAccountGeneration(account) &&
                generation == gmlanIdentityGeneration &&
                connection == connectionAttemptGeneration &&
                _vehicle.value == vehicle &&
                hasPremiumLicense()
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isGmlanReading = true, gmlanIdentity = null, flexFuelVatRead = null, flexFuelVatReadFailed = false, gmlanIdentityFailed = false,
            fuelOsIdentityCurrent = null
        )
        gmlanIdentityJob = viewModelScope.launch {
            try {
                if (!current()) return@launch
                check(canReadGmlanIdentification())
                val guard = {
                    if (!current() || !canReadGmlanIdentification())
                        throw CancellationException("GMLAN identity context changed")
                }
                val identity = if (obdManager.isJ2534BridgeConnected()) {
                    obdManager.readGmlanIdentification(guard)
                } else {
                    // The ECM route is pinned to a fresh physical Mode 09 7E8
                    // responder; it is never derived from model year alone.
                    obdManager.readSelectedGmlanIdentity(
                        vehicle.vin.trim().uppercase(java.util.Locale.ROOT),
                        0x7E0, 0x7E8, 33, guard
                    )
                }
                if (current() && canReadGmlanIdentification()) {
                    check(VehicleVinMatcher.admitsCamaroSpecificRead(vehicle.vin, identity.vin)) {
                        "GMLAN identity differs from selected physical Camaro."
                    }
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        isGmlanReading = false, gmlanIdentity = identity,
                        fuelOsIdentityCurrent = if (Lfx2012FuelReadOnly.isTargetProfile(
                            vehicle.modelYear, vehicle.engine.rpo, vehicle.vin))
                            Lfx2012IdentityComparison.captureOperatingSystem(identity,
                                vehicle.vin.trim().uppercase(java.util.Locale.ROOT), System.currentTimeMillis())
                        else null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        isGmlanReading = false, gmlanIdentity = null, flexFuelVatRead = null, flexFuelVatReadFailed = false, gmlanIdentityFailed = true
                    )
                }
            } finally {
                if (current() && _calibrationWorkspace.value.isGmlanReading) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isGmlanReading = false)
                }
            }
        }
    }

    /** One explicit request, sequential read-only identification. Never carry a
     * request across another read, vehicle, adapter or login. The GM OS query
     * is attempted only on the already supported physical J2534 route. */
    fun readFlexFuelIdentification() {
        val selected = _vehicle.value
        val expectedVin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!requirePremiumLicense() || functionalCampaignBlocked() ||
            _calibrationWorkspace.value.isReading || _calibrationWorkspace.value.isGmlanReading) return
        // Start with standard physical Mode 09. The follow-up GM read is
        // admitted only after the actual VIN and ECM responder from that
        // acquisition are verified; ELM/STN and J2534 follow the same rule.
        if (!Lfx2012FuelReadOnly.isTargetProfile(selected.modelYear, selected.engine.rpo, expectedVin) ||
            !obdManager.isPhysicalFuelSurveyAvailable()) {
            readCalibrationIdentification()
            return
        }
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val before = calibrationIdentityGeneration
        readCalibrationIdentification()
        val request = calibrationIdentityGeneration
        val job = calibrationIdentityJob ?: return
        if (request == before) return
        viewModelScope.launch {
            job.join()
            if (!isCurrentAccountGeneration(account) || connection != connectionAttemptGeneration ||
                request != calibrationIdentityGeneration || calibrationIdentityJob !== job ||
                job.isCancelled || selected != _vehicle.value || !hasPremiumLicense() ||
                functionalCampaignBlocked() || !hasMatchingPhysicalCamaro() ||
                !canReadGmlanIdentification()) return@launch
            val state = _calibrationWorkspace.value
            if (state.isReading || state.isGmlanReading || state.ecuIdentityFromSimulation ||
                state.ecuVinResponse != expectedVin || state.vinComparison?.matches != true) return@launch
            readGmlanIdentification()
        }
    }

    fun readCalibrationIdentification() {
        if (!requirePremiumLicense()) return
        if (functionalCampaignBlocked() || _calibrationWorkspace.value.isReading) {
            _calibrationWorkspace.update { it.copy(message = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        // A fresh Mode 09 request must not reuse a previously observed OSID as
        // current evidence. Preserve the explicitly pinned comparison baseline.
        _calibrationWorkspace.update { it.copy(gmlanIdentity = null, flexFuelVatRead = null, flexFuelVatReadFailed = false,
            gmlanIdentityFailed = false, fuelOsIdentityCurrent = null) }
        val startedGeneration = accountSessionGeneration
        val requestId = ++calibrationIdentityGeneration
        val startedConnection = connectionAttemptGeneration
        val selected = _vehicle.value
        fun current() = isCurrentAccountGeneration(startedGeneration) && startedConnection == connectionAttemptGeneration &&
            requestId == calibrationIdentityGeneration && selected == _vehicle.value && hasPremiumLicense()
        calibrationIdentityJob = viewModelScope.launch {
            if (!current()) return@launch
            if (!obdManager.isObdCommandChannelAvailable && !obdManager.isJ2534BridgeConnected()) {
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isReading = false,
                    fuelIdentityCurrent = null,
                    ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                    ecuIdentityFromSimulation = false,
                    vinComparison = null,
                    vinModelYear = null,
                    ecuNameResponse = "",
                    respondingEcuAddresses = emptyList(),
                    calibrationIdResponse = "",
                    cvnResponse = "",
                    message = localizedContext.getString(R.string.vm_no_obd_data_read)
                )
                return@launch
            }
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isReading = true,
                fuelIdentityCurrent = null,
                ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                ecuIdentityFromSimulation = false,
                vinComparison = null,
                vinModelYear = null,
                ecuNameResponse = "",
                respondingEcuAddresses = emptyList(),
                calibrationIdResponse = "",
                cvnResponse = "",
                message = ""
            )
            try {
                val sourceWasSimulated = obdManager.isSimulationActive || obdManager.isDemoMode
                val expectedVin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
                fun guard() {
                    if (!current()) throw CancellationException("Calibration identity context changed")
                }
                val flexFuelObservation = if (Lfx2012FuelReadOnly.isTargetProfile(
                        selected.modelYear, selected.engine.rpo, expectedVin) &&
                    obdManager.isPhysicalFuelSurveyAvailable())
                    obdManager.readLfx2012CalibrationIdentity(expectedVin, ::guard)
                else null
                val identity = flexFuelObservation?.identity ?: obdManager.readCalibrationIdentification(::guard)
                if (!current()) return@launch
                val ecuVin = identity.vin
                if (!sourceWasSimulated && !obdManager.isSimulationActive && !obdManager.isDemoMode) {
                    _observedStandardVin.value = VehicleVinMatcher.normalize(ecuVin)
                    if (ecuVin != null && !VehicleVinMatcher.admitsCamaroSpecificRead(_vehicle.value.vin, ecuVin))
                        _modules.value = emptyList()
                }
                val validCal = identity.calibrationIds.isNotEmpty()
                val validCvn = identity.calibrationVerificationNumbers.isNotEmpty()
                val vinComparison = VehicleVinMatcher.compare(_vehicle.value.vin, ecuVin)
                // Only the bracketed physical path can publish a FlexFuel
                // fingerprint. Ordinary identification remains informational.
                val fingerprint = flexFuelObservation?.fingerprint
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isReading = false,
                    fuelIdentityCurrent = fingerprint,
                    ecuVinResponse = ecuVin.orEmpty(),
                    physicalEcmVinMode09Matched =
                        com.camarodiag.gen5.data.obd.GmlanMode09Admission.physicallyAttributedEcmVin(
                            identity, expectedVin,
                            !sourceWasSimulated && !obdManager.isDemoMode && !obdManager.isSimulationActive
                        ),
                    ecuIdentityFromSimulation = sourceWasSimulated ||
                        obdManager.isSimulationActive || obdManager.isDemoMode,
                    vinComparison = vinComparison,
                    vinModelYear = VehicleVinMatcher.modelYearFromVin(ecuVin),
                    ecuNameResponse = identity.ecuNames.joinToString("\n"),
                    respondingEcuAddresses = identity.respondingEcuAddresses,
                    calibrationIdResponse = identity.calibrationIds.joinToString("\n"),
                    cvnResponse = identity.calibrationVerificationNumbers.joinToString("\n"),
                    message = localizedContext.getString(
                        if (validCal || validCvn) R.string.msg_cal_identifiers_read
                        else R.string.msg_cal_identifiers_unavailable
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launch
                reportConnectionLoss(error)
                if (!current()) return@launch
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isReading = false,
                    fuelIdentityCurrent = null,
                    ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                    ecuIdentityFromSimulation = false,
                    vinComparison = null,
                    vinModelYear = null,
                    ecuNameResponse = "",
                    respondingEcuAddresses = emptyList(),
                    calibrationIdResponse = "",
                    cvnResponse = "",
                    message = localizedContext.getString(R.string.msg_cal_identifiers_failed)
                )
            } finally {
                if (current()) _calibrationWorkspace.update { it.copy(isReading = false) }
            }
        }
    }

    /** Pin only a fresh, attributed observation, not a local file or a simulation. */
    fun pinFlexFuelIdentityBaseline() {
        if (!requirePremiumLicense()) return
        val selected = _vehicle.value
        val state = _calibrationWorkspace.value
        val current = state.fuelIdentityCurrent ?: return
        if (state.isReading || state.isGmlanReading || state.isFuelSnapshotReading ||
            state.isJ2534MemoryCapturing || state.ecuIdentityFromSimulation ||
            obdManager.isSimulationActive || obdManager.isDemoMode ||
            !obdManager.isPhysicalFuelSurveyAvailable() || !hasMatchingPhysicalCamaro() ||
            state.vinComparison?.matches != true || state.ecuVinResponse != current.vin ||
            !Lfx2012FuelReadOnly.isTargetProfile(selected.modelYear, selected.engine.rpo, selected.vin) ||
            current.vin != selected.vin.trim().uppercase(java.util.Locale.ROOT)) return
        _calibrationWorkspace.update { it.copy(fuelIdentityBaseline = current) }
    }

    fun clearFlexFuelIdentityBaseline() {
        _calibrationWorkspace.update { it.copy(fuelIdentityBaseline = null) }
    }

    fun pinFlexFuelOperatingSystemBaseline() {
        if (!requirePremiumLicense()) return
        val selected = _vehicle.value
        val state = _calibrationWorkspace.value
        val current = state.fuelOsIdentityCurrent ?: return
        if (state.isGmlanReading || state.isReading || state.isFuelSnapshotReading ||
            state.isJ2534MemoryCapturing || state.ecuIdentityFromSimulation ||
            obdManager.isSimulationActive || obdManager.isDemoMode ||
            !obdManager.isJ2534BridgeConnected() || !hasMatchingPhysicalCamaro() ||
            state.vinComparison?.matches != true || state.ecuVinResponse != current.identity.vin ||
            !Lfx2012FuelReadOnly.isTargetProfile(
                selected.modelYear, selected.engine.rpo, selected.vin) ||
            current.identity.vin != selected.vin.trim().uppercase(java.util.Locale.ROOT)) return
        _calibrationWorkspace.update { it.copy(fuelOsIdentityBaseline = current) }
    }

    fun clearFlexFuelOperatingSystemBaseline() {
        _calibrationWorkspace.update { it.copy(fuelOsIdentityBaseline = null) }
    }

    /** Imports and analyzes a local Vector ASC or CSV CAN trace without connecting to a vehicle. */
    fun analyzeCanTrace(uri: Uri) {
        if (!requirePremiumLicense()) return
        traceAnalysisJob?.cancel()
        traceAnalysisJob = viewModelScope.launch {
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isTraceAnalyzing = true,
                canTraceReport = null,
                traceMessage = ""
            )
            try {
                val report = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val displayName = resolver.query(
                        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: uri.lastPathSegment ?: "can-trace.asc"
                    val trace = resolver.openInputStream(uri)?.use { it.readCanTraceText(32 * 1024 * 1024) }
                        ?: throw CanTraceInputException(R.string.msg_trace_open_failed)
                    CanTraceAnalyzer.analyze(trace, displayName)
                }
                val localizedErrors = report.errors.map(::localizedCanTraceError)
                val localizedReport = report.copy(errors = localizedErrors)
                val summary = if (report.frames.isEmpty()) {
                    localizedContext.getString(R.string.vm_trace_no_frames)
                } else {
                    localizedContext.getString(
                        R.string.vm_trace_summary,
                        report.frames.size,
                        report.messages.size,
                        report.readDidCandidates.size,
                        report.incompleteIsoTpMessages,
                        report.errors.size
                    )
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isTraceAnalyzing = false,
                    canTraceReport = localizedReport,
                    traceMessage = summary
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                val message = when (error) {
                    is CanTraceInputException -> error.messageRes
                    is java.io.IOException, is SecurityException -> R.string.msg_trace_open_failed
                    else -> R.string.msg_trace_analysis_failed
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isTraceAnalyzing = false,
                    canTraceReport = null,
                    traceMessage = localizedContext.getString(message)
                )
            }
        }
    }

    fun availableRawCanProfiles(): Set<Int> = obdManager.availableRawCanProfiles()

    fun availableMonitorCanProfiles(): Set<Int> = obdManager.availableMonitorCanProfiles()

    fun canMonitorAvailable(): Boolean = availableMonitorCanProfiles().isNotEmpty()

    /** The capture button may be disabled before startCanMonitor() is called.
     * Explain the real admission reason in the screen as well as the journal. */
    fun canMonitorUnavailableReason(): Int? = when {
        !obdManager.isObdCommandChannelAvailable -> R.string.can_monitor_no_physical_channel
        !_adapter.value.supportsCanHeaders -> R.string.can_monitor_no_header_capability
        obdManager.passiveCanMonitorExplicitlyRefused -> R.string.can_monitor_command_rejected
        availableMonitorCanProfiles().isEmpty() -> R.string.can_monitor_profile_not_admitted
        else -> null
    }

    /**
     * Explain why a connected ELM/STN adapter can read standard OBD but cannot
     * enter raw CAN monitor mode. Reading the last negotiation snapshot is safe
     * even if the capture action is disabled. This sends NO AT or ECU command.
     */
    fun inspectCanConsoleConnection() {
        val adapter = _adapter.value
        val profiles = availableMonitorCanProfiles().sorted()
        val channelAvailable = obdManager.isObdCommandChannelAvailable
        appendCanConsoleSystemEvent(localizedContext.getString(
            R.string.can_console_connection_snapshot,
            channelAvailable.toString(),
            adapter.supportsCanHeaders.toString(),
            if (profiles.isEmpty()) "—" else profiles.joinToString(", ")
        ))
        val failure = canMonitorUnavailableReason()
        appendCanConsoleSystemEvent(localizedContext.getString(
            failure ?: R.string.can_console_connection_candidates_only
        ), succeeded = failure == null)
        // An ELM handshake may have failed before capabilities could be published.
        // Include the current connection error rather than showing only an empty log.
        _connectionMessage.value?.takeIf { it.isNotBlank() }?.let { problem ->
            appendCanConsoleSystemEvent(problem.take(384), succeeded = false)
        }
        // The adapter's discovery replies were already acquired during connect.
        // Never retry ATTP / 0100 merely to show diagnostics; do not reveal MAC,
        // Firebase identity or any vehicle VIN in these bounded preview lines.
        val prior = adapter.rawProbeLog
        if (prior.isEmpty()) {
            appendCanConsoleSystemEvent(
                localizedContext.getString(R.string.can_console_connection_no_probe),
                succeeded = false
            )
        } else {
            prior.take(32).forEach { line ->
                appendCanConsoleSystemEvent("ELM/STN " + line.take(384))
            }
        }
    }

    /** Current software capability only. Never infer a live ECU from a reference route. */
    private fun mileageRouteAvailability(route:MileageAuditEngine.Route):MileageAuditEngine.RouteAvailability {
        return when {
            obdManager.isSimulationActive->MileageAuditEngine.RouteAvailability.SIMULATION
            obdManager.isDemoMode||!(obdManager.isObdCommandChannelAvailable||obdManager.isJ2534BridgeConnected())->
                MileageAuditEngine.RouteAvailability.DISCONNECTED
            route.stnProtocol in obdManager.availableUdsReadProfiles(route.tx,route.rx)->
                MileageAuditEngine.RouteAvailability.AVAILABLE
            obdManager.isJ2534BridgeConnected()->MileageAuditEngine.RouteAvailability.RECONFIGURE_BRIDGE
            else->MileageAuditEngine.RouteAvailability.HARDWARE_UNSUPPORTED
        }
    }

    fun mileageRouteInventory():List<MileageAuditEngine.RouteInventoryEntry> {
        val vin=_vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        val observations=(listOfNotNull(_mileageExploration.value)+_mileageExploreHistory.value)
            .distinctBy { it.startedAtMs to it.plan.route }
        return MileageAuditEngine.routeInventory(vin,observations,
            MileageAuditEngine.Route.entries.associateWith(::mileageRouteAvailability),mileageRouteAttempts)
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

    private fun appendCanConsoleSystemEvent(message: String, succeeded: Boolean = true) {
        val event = CanConsoleHistoryEntry(
            id = nextCanConsoleEventId(),
            direction = "SYSTEM",
            timestampMillis = System.currentTimeMillis(),
            content = message,
            succeeded = succeeded
        )
        recordConsoleEvents(listOf(event))
        // CAN RX and setup/restore diagnostics can arrive from different callbacks.
        // Never publish a snapshot captured before another event was appended.
        _liveCanMonitorState.update { live ->
            live.copy(consoleHistory = (live.consoleHistory + event).takeLast(300))
        }
    }

    /**
     * Converts adapter monitor output into truthful console events. Only validated
     * arbitration-ID/DLC/data records are RX; prompts, status text and malformed
     * records remain SYSTEM entries instead of being presented as ECU traffic.
     */
    private fun parseCanConsoleReceiveEvents(
        output: String, dlcVerified: Boolean = true
    ): List<CanConsoleHistoryEntry> =
        CanConsoleRecordParser.parse(output, dlcVerified = dlcVerified).map { record ->
            CanConsoleHistoryEntry(
                id = nextCanConsoleEventId(),
                direction = record.direction,
                timestampMillis = System.currentTimeMillis(),
                content = record.content,
                succeeded = record.succeeded
            )
        }

    private fun retainObservedCanIds(
        known: Set<ObservedCanId>,
        events: List<CanConsoleHistoryEntry>
    ): Set<ObservedCanId> = CanConsoleDisplayFilter.accumulateObserved(
        known,
        events.map { ParsedCanConsoleRecord(it.direction, it.content, it.succeeded) }
    )

    /** Changing the physical network invalidates outstanding raw TX consent and
     * observed-ID attribution, while preserving the global event history.
     */
    fun setCanConsoleMonitorProfile(can29Bit: Boolean, bitrate: Int) {
        if (bitrate !in setOf(250_000, 500_000, DiagnosticRouteSelector.SW_CAN_BITRATE) ||
            DiagnosticRouteSelector.rawCanProfile(can29Bit, bitrate) !in
                (availableMonitorCanProfiles() + availableRawCanProfiles())) return
        val state = _liveCanMonitorState.value
        if (state.isDoIpActive || state.isCapturing || state.isSendingRequest ||
            (!state.autoCanProfile && state.bitrate == bitrate && state.monitorCan29Bit == can29Bit) ||
            canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
            detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false) return
        // An archive or RAW preview from the previous CAN bus must not be
        // offered as evidence for the newly selected 11/29-bit network.
        // The global console journal remains available with a profile-change event.
        activeCanCaptureFile?.delete()
        activeCanCaptureFile = null
        _liveCanMonitorState.value = state.copy(
            bitrate = bitrate, monitorCan29Bit = can29Bit,
            autoCanProfile = false, autoCanProfileFailed = false, autoCanProfileConfirmed = false,
            consoleContextGeneration = ++canConsoleContextGeneration,
            rawText = "", captureArchiveRequired = false, rawArchiveFailed = false,
            passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused,
            observedCanIds = emptySet(), report = null, receivedFrameCount = 0L
        )
        appendCanConsoleSystemEvent(if (bitrate == DiagnosticRouteSelector.SW_CAN_BITRATE)
            localizedContext.getString(R.string.can_console_swcan_profile, if (can29Bit) 29 else 11)
            else localizedContext.getString(R.string.can_console_capture_profile, bitrate / 1000, if (can29Bit) 29 else 11))
    }

    /** Legacy bitrate-only callers retain the currently selected ID width. */
    fun setCanConsoleBitrate(bitrate: Int) =
        setCanConsoleMonitorProfile(_liveCanMonitorState.value.monitorCan29Bit, bitrate)

    /** UI starts only the profile that survived the current session's admission
     * checks, not an outdated Compose callback captured before recomposition. */
    fun selectAutomaticCanProfile() {
        val state = _liveCanMonitorState.value
        if (state.autoCanProfileLocked || state.isCapturing || state.isSendingRequest || state.isDoIpActive ||
            canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
            detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false) return
        // Auto selection is a new, unconfirmed capture context, just like
        // a manual bus change. Keep the global journal, not the old capture
        // or its RX attribution under the newly selected profile.
        activeCanCaptureFile?.delete()
        activeCanCaptureFile = null
        _liveCanMonitorState.value = state.copy(autoCanProfile = true, autoCanProfileFailed = false,
            autoCanProfileConfirmed = false, consoleContextGeneration = ++canConsoleContextGeneration,
            rawText = "", captureArchiveRequired = false, rawArchiveFailed = false,
            passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused,
            observedCanIds = emptySet(), report = null, receivedFrameCount = 0L,
            message = null)
        appendCanConsoleSystemEvent(localizedContext.getString(R.string.can_auto_profile))
    }

    fun startSelectedCanMonitor() {
        startCanMonitor(can29Bit = _liveCanMonitorState.value.monitorCan29Bit,
            automatic = _liveCanMonitorState.value.autoCanProfile)
    }

    /** One bounded probe used by both the actual Auto console and Run All.
     * Each candidate completes the driver's restoration before another can start. */
    private suspend fun probeAutoCanCandidate(candidate:AutoCanProbePolicy.Candidate,
        guard:()->Unit,onDiagnostic:(String,Boolean)->Unit):AutoCanProbePolicy.Observation {
        val framer = CanConsoleStreamFramer()
        var dlcVerified = true
        var matchingRecord: String? = null
        var monitorRejected = false
        fun observe(lines:String) {
            if (!dlcVerified) return
            if (matchingRecord == null) matchingRecord = CanConsoleRecordParser.parse(lines).firstOrNull {
                isMatchingAutoCanFrame(it.direction,it.succeeded,it.content,candidate.extended)
            }?.content
        }
        fun observeBatch(batch:CanConsoleStreamFramer.Batch) {
            if(batch.discardedLines>0)monitorRejected=true
            observe(batch.completeLines)
        }
        try {
            guard()
            obdManager.captureCanMonitor(4_000L,candidate.extended,candidate.bitrate,
                onDiagnostic=onDiagnostic,onUnparsedMonitor={dlcVerified=false},
                onMonitorFailure={monitorRejected=true}) { chunk ->
                observeBatch(framer.append(chunk))
            }
            observeBatch(framer.drainTrailing())
        } catch (cancelled:CancellationException) { throw cancelled }
        catch (failure:IllegalStateException) {
            // A restoration failure or a lost transport is terminal, not a
            // candidate mismatch. Never probe another bus after that.
            if (failure is CanAdapterRestorationException || !obdManager.isObdCommandChannelAvailable) throw failure
            guard()
            monitorRejected=true
            onDiagnostic(failure.javaClass.simpleName,false)
        }
        guard()
        return AutoCanProbePolicy.Observation(candidate,matchingRecord!=null,dlcVerified,
            monitorRejected,obdManager.passiveCanMonitorExplicitlyRefused,matchingRecord)
    }

    /** Starts passive monitoring until Stop, disconnect, adapter exit or an explicit timeout. */
    fun startCanMonitor(durationMs: Long = Long.MAX_VALUE, can29Bit: Boolean = false, automatic: Boolean = false) {
        if (!requirePremiumLicense()) {
            val message = localizedContext.getString(R.string.license_required_for_feature)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.update { it.copy(message = message) }
            return
        }
        if (_liveCanMonitorState.value.let { it.isDoIpActive || it.isCapturing || it.isSendingRequest } ||
            canMonitorJob != null || detachedCanMonitorJob?.isCompleted == false ||
            canRequestJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false ||
            fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || fullObdScanJob?.isCompleted == false || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            nativeFunctionalCleanup?.isCompleted == false || connectionAttemptJob?.isCompleted == false
        ) {
            reportConsoleBusy()
            return
        }
        if (_liveCanMonitorState.value.isSendingRequest) {
            reportConsoleBusy()
            return
        }
        if (automatic && _liveCanMonitorState.value.autoCanProfileLocked) {
            val message = localizedContext.getString(R.string.can_auto_profile_failed)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.update { it.copy(message = message) }
            return
        }
        val autoCandidates = if (automatic) {
            val admitted = availableMonitorCanProfiles()
            AutoCanProbePolicy.candidates(obdManager.negotiatedMonitorCanProfile(),admitted)
        } else emptyList()
        val autoProfile = autoCandidates.firstOrNull()
        if (automatic && autoCandidates.isEmpty()) {
            val message = localizedContext.getString(when {
                !obdManager.isObdCommandChannelAvailable -> R.string.can_monitor_no_physical_channel
                !_adapter.value.supportsCanHeaders -> R.string.can_monitor_no_header_capability
                obdManager.passiveCanMonitorExplicitlyRefused -> R.string.can_monitor_command_rejected
                else -> R.string.can_auto_profile_failed
            })
            _liveCanMonitorState.update { it.copy(autoCanProfileFailed = true, autoCanProfileLocked = false,
                autoCanProfileConfirmed = false,
                passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused,
                message = message) }
            appendCanConsoleSystemEvent(message, succeeded = false)
            return
        }
        val captureExtended = autoProfile?.extended ?: can29Bit
        val captureBitrate = autoProfile?.bitrate
            ?: _liveCanMonitorState.value.bitrate
        if (DiagnosticRouteSelector.rawCanProfile(captureExtended, captureBitrate) !in availableMonitorCanProfiles()) {
            val unavailable = when {
                !obdManager.isObdCommandChannelAvailable ->
                    localizedContext.getString(R.string.can_monitor_no_physical_channel)
                !_adapter.value.supportsCanHeaders ->
                    localizedContext.getString(R.string.can_monitor_no_header_capability)
                obdManager.passiveCanMonitorExplicitlyRefused ->
                    localizedContext.getString(R.string.can_monitor_command_rejected)
                else -> localizedContext.getString(R.string.can_monitor_profile_not_admitted)
            }
            appendCanConsoleSystemEvent(unavailable, succeeded = false)
            _liveCanMonitorState.update {
                it.copy(message = unavailable,
                    passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused)
            }
            return
        }
        if (_liveCanMonitorState.value.isSendingRequest) {
            reportConsoleBusy()
            return
        }
        // A cancelled-before-start session must not leave an earlier session's
        // archive exportable as if it belonged to this recording.
        activeCanCaptureFile?.delete()
        activeCanCaptureFile = null
        val previousState = _liveCanMonitorState.value.copy(bitrate = captureBitrate, monitorCan29Bit = captureExtended)
        val startEvent = CanConsoleHistoryEntry(
            id = nextCanConsoleEventId(),
            direction = "SYSTEM",
            timestampMillis = System.currentTimeMillis(),
            content = if (automatic) localizedContext.getString(R.string.can_auto_profile)
                else if (previousState.bitrate == DiagnosticRouteSelector.SW_CAN_BITRATE)
                localizedContext.getString(R.string.can_console_swcan_profile, if (captureExtended) 29 else 11)
                else localizedContext.getString(R.string.can_console_capture_profile, previousState.bitrate / 1000, if (captureExtended) 29 else 11)
        )
        _liveCanMonitorState.value = previousState.copy(
            consoleContextGeneration = ++canConsoleContextGeneration,
            isCapturing = true,
            autoCanProfileFailed = false, autoCanProfileConfirmed = false,
            capturePhase = CanCapturePhase.PREPARING,
            rawArchiveFailed = false,
            passiveMonitorCommandRejected = false,
            captureArchiveRequired = true,
            rawText = "",
            receivedFrameCount = 0L,
            observedCanIds = emptySet(),
            report = null,
            message = null,
            consoleHistory = (previousState.consoleHistory + startEvent).takeLast(300)
        )
        val journalToken=consoleEventJournal.sessionToken()
        recordConsoleEvents(listOf(startEvent),journalToken)
        val captureGeneration = _liveCanMonitorState.value.consoleContextGeneration
        // Install the job reference before it can execute. A lazy start also lets the
        // finally block compare its identity, so an older cancelled capture cannot clear
        // or overwrite the state of a newer capture started immediately afterward.
        lateinit var monitorJob: Job
        monitorJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val framer = CanConsoleStreamFramer()
            val preview = CanConsolePreviewAccumulator()
            val autoTrafficSeen = java.util.concurrent.atomic.AtomicBoolean(false)
            val autoTimedOut = java.util.concurrent.atomic.AtomicBoolean(false)
            val unparsedDlc = java.util.concurrent.atomic.AtomicBoolean(false)
            val monitorAttempted = java.util.concurrent.atomic.AtomicBoolean(false)
            val monitorFailed = java.util.concurrent.atomic.AtomicBoolean(false)
            // The physical bus can be silent for minutes. Show progress after
            // an initial quiet period, but do NOT stop the capture or invent RX.
            val validatedRxSeen = java.util.concurrent.atomic.AtomicBoolean(false)
            var monitorSilenceNotice: Job? = null
            var autoProbeTimeout: Job? = null
            fun ownsCapture(live:LiveCanMonitorState):Boolean =
                canMonitorJob===monitorJob&&live.isCapturing&&live.consoleContextGeneration==captureGeneration
            fun publishCaptureDiagnostic(message:String,accepted:Boolean){
                if(!ownsCapture(_liveCanMonitorState.value))return
                val event=CanConsoleHistoryEntry(nextCanConsoleEventId(),"SYSTEM",System.currentTimeMillis(),message,accepted)
                recordConsoleEvents(listOf(event),journalToken)
                _liveCanMonitorState.update{live->
                    if(!ownsCapture(live))live else live.copy(consoleHistory=(live.consoleHistory+event).takeLast(300))
                }
            }
            fun publishPreview(batch:CanConsolePreviewAccumulator.Batch) {
                _liveCanMonitorState.update { live ->
                    if (!ownsCapture(live)) live
                    else live.copy(
                        rawText = (live.rawText + batch.rawText).takeLast(131_072),
                        consoleHistory = (live.consoleHistory + batch.events).takeLast(300),
                        receivedFrameCount = live.receivedFrameCount + batch.received,
                        autoCanProfileConfirmed = automatic && autoTrafficSeen.get() &&
                            !unparsedDlc.get() && !monitorFailed.get(),
                        observedCanIds = (live.observedCanIds.asSequence()+batch.observedIds.asSequence())
                            .distinct().take(4_096).toSet()
                    )
                }
            }
            val previewPublisher=launch {
                while(isActive) {
                    delay(100L)
                    preview.drain(::publishPreview)
                }
            }
            fun finishPreview() {
                previewPublisher.cancel()
                autoProbeTimeout?.cancel()
                monitorSilenceNotice?.cancel()
                preview.close(::publishPreview)
            }
            fun invalidateAutoConfirmation() {
                _liveCanMonitorState.update { live ->
                    if(!ownsCapture(live))live else live.copy(autoCanProfileConfirmed=false)
                }
            }
            fun setCapturePhase(phase: CanCapturePhase) {
                _liveCanMonitorState.update { live ->
                    if (canMonitorJob !== monitorJob || !live.isCapturing ||
                        live.consoleContextGeneration != captureGeneration ||
                        (live.capturePhase == CanCapturePhase.RESTORING && phase != CanCapturePhase.RESTORING)) live
                    else live.copy(capturePhase = phase)
                }
            }
            fun framedEvents(batch: CanConsoleStreamFramer.Batch): List<CanConsoleHistoryEntry> {
                val frames = parseCanConsoleReceiveEvents(batch.completeLines, dlcVerified = !unparsedDlc.get())
                if (frames.any { it.direction == "RX" }) validatedRxSeen.set(true)
                if (batch.discardedLines == 0) return frames
                return frames + CanConsoleHistoryEntry(
                    id = nextCanConsoleEventId(),
                    direction = "SYSTEM",
                    timestampMillis = System.currentTimeMillis(),
                    content = localizedContext.getString(
                        R.string.can_console_oversized_line, batch.discardedLines
                    ),
                    succeeded = false
                )
            }
            var captureArchive: CanConsoleRawArchiveWriter? = null
            try {
                // A quickly cancelled or superseded session must not create or claim a new archive.
                if (canMonitorJob !== monitorJob || !currentCoroutineContext().isActive) return@launch
                var selectedExtended = captureExtended
                var selectedBitrate = previousState.bitrate
                if (automatic) {
                    // Each candidate has a bounded passive monitor window. The transport
                    // restores and verifies the original OBD configuration before returning.
                    // Probe traffic is not mixed into the final capture archive or RX count.
                    val probeContext = currentCoroutineContext()
                    fun guardProbe() {
                        probeContext.ensureActive()
                        if (!ownsCapture(_liveCanMonitorState.value))
                            throw CancellationException("CAN discovery context changed")
                    }
                    val detection = AutoCanProbePolicy.detect(autoCandidates,
                        admitted=::availableMonitorCanProfiles,guard=::guardProbe) { candidate ->
                        val width = if (candidate.extended) 29 else 11
                        val label = if (candidate.bitrate == DiagnosticRouteSelector.SW_CAN_BITRATE)
                            localizedContext.getString(R.string.can_console_swcan_profile, width)
                        else localizedContext.getString(R.string.can_console_capture_profile, candidate.bitrate / 1000, width)
                        publishCaptureDiagnostic(label,true)
                        probeAutoCanCandidate(candidate,::guardProbe,::publishCaptureDiagnostic)
                    }
                    val selected = detection.selected
                    if (!ownsCapture(_liveCanMonitorState.value)) return@launch
                    if (selected == null) {
                        val refused = obdManager.passiveCanMonitorExplicitlyRefused
                        val disconnected = !obdManager.isObdCommandChannelAvailable
                        val message = localizedContext.getString(when {
                            disconnected -> R.string.can_monitor_no_physical_channel
                            refused -> R.string.can_monitor_command_rejected
                            else -> R.string.can_auto_profile_failed
                        })
                        publishCaptureDiagnostic(message, false)
                        _liveCanMonitorState.update { live ->
                            if (!ownsCapture(live)) live else live.copy(
                                isCapturing = false, autoCanProfileFailed = true,
                                autoCanProfileLocked = detection.exhaustiveFailure && !refused && !disconnected,
                                autoCanProfileConfirmed = false, captureArchiveRequired = false,
                                passiveMonitorCommandRejected = refused,
                                message = message
                            )
                        }
                        return@launch
                    }
                    selectedExtended = selected.extended
                    selectedBitrate = selected.bitrate
                    _liveCanMonitorState.update { live ->
                        if (!ownsCapture(live)) live else live.copy(
                            bitrate = selectedBitrate, monitorCan29Bit = selectedExtended
                        )
                    }
                }
                val archive = try {
                    File.createTempFile("camarodiag-can-", ".log", getApplication<Application>().cacheDir)
                } catch (error: java.io.IOException) {
                    throw CanCaptureArchiveWriteException(error)
                }
                val previousArchive = activeCanCaptureFile
                activeCanCaptureFile = archive
                previousArchive?.delete()
                val archiveStream = try {
                    CanConsoleRawArchiveWriter(archive.bufferedWriter(Charsets.US_ASCII))
                } catch (error: java.io.IOException) {
                    throw CanCaptureArchiveWriteException(error)
                }
                captureArchive = archiveStream
                val captured = archiveStream.use { writer ->
                    obdManager.captureCanMonitor(durationMs, selectedExtended, selectedBitrate,
                        onDiagnostic = { message, accepted ->
                            preview.drain(::publishPreview)
                            publishCaptureDiagnostic(message,accepted)
                        },
                        onUnparsedMonitor = {
                            preview.drain(::publishPreview)
                            unparsedDlc.set(true)
                            invalidateAutoConfirmation()
                            publishCaptureDiagnostic(localizedContext.getString(R.string.can_sniffer_dlc_unavailable),false)
                        }, onMonitorAttempt = {
                            monitorAttempted.set(true)
                            setCapturePhase(CanCapturePhase.MONITORING)
                            if (!automatic) monitorSilenceNotice = launch {
                                delay(6_000L)
                                val live = _liveCanMonitorState.value
                                if (ownsCapture(live) &&
                                    live.capturePhase == CanCapturePhase.MONITORING &&
                                    !monitorFailed.get() && !validatedRxSeen.get()) {
                                    val notice = localizedContext.getString(
                                        R.string.can_monitor_silent_bus_notice)
                                    publishCaptureDiagnostic(notice, false)
                                    _liveCanMonitorState.update { state ->
                                        if (!ownsCapture(state) || state.capturePhase !=
                                            CanCapturePhase.MONITORING || validatedRxSeen.get())
                                            state else state.copy(message = notice)
                                    }
                                }
                            }
                            if (automatic) autoProbeTimeout = launch {
                                delay(4_000L)
                                val live = _liveCanMonitorState.value
                                if (ownsCapture(live) && live.capturePhase == CanCapturePhase.MONITORING &&
                                    !monitorFailed.get() && !autoTrafficSeen.get()) {
                                    autoTimedOut.set(true)
                                    monitorJob.cancel()
                                }
                            }
                        }, onMonitorFailure = {
                            monitorFailed.set(true)
                            invalidateAutoConfirmation()
                        },
                        onRestoring = {
                            // Discovery silence applies to streaming only, not to
                            // the bounded adapter cleanup after a reply or Stop.
                            setCapturePhase(CanCapturePhase.RESTORING)
                            monitorSilenceNotice?.cancel()
                            autoProbeTimeout?.cancel()
                        }) { chunk ->
                    if (ownsCapture(_liveCanMonitorState.value)) {
                        writer.append(chunk)
                        // Keep the raw stream unchanged, but decode only complete lines:
                        // Bluetooth/USB reads may split a CAN record at any character.
                        // Parse complete lines before enforcing the incomplete-line limit.
                        // The raw archive always receives the original unmodified chunk.
                        val receiveEvents = framedEvents(framer.append(chunk))
                        if (automatic && receiveEvents.any { isMatchingAutoCanFrame(it.direction, it.succeeded, it.content, selectedExtended) }) autoTrafficSeen.set(true)
                        recordConsoleEvents(receiveEvents,journalToken)
                        preview.append(chunk,receiveEvents)
                    }
                    }
                }
                finishPreview()
                // Publication of a complete CAN capture requires successful
                // final flush and close, not merely a returned transport string.
                check(archiveStream.isComplete) {
                    "CAN capture archive did not finish writing successfully"
                }
                if (ownsCapture(_liveCanMonitorState.value)) {
                    val raw = captured.takeLast(131_072)
                    val trailingEvents = framedEvents(framer.drainTrailing())
                    val archiveFailed = !monitorAttempted.get() || monitorFailed.get() ||
                        obdManager.passiveCanMonitorExplicitlyRefused
                    val autoConfirmed = automatic && !unparsedDlc.get() && !archiveFailed &&
                        (autoTrafficSeen.get() || trailingEvents.any {
                            isMatchingAutoCanFrame(it.direction, it.succeeded, it.content, selectedExtended)
                        })
                    val report = if (unparsedDlc.get() || archiveFailed) null else CanTraceAnalyzer.analyze(
                        CanConsoleTracePreview.canonicalText(raw),
                        "live-can-monitor.txt"
                    )
                    if(!ownsCapture(_liveCanMonitorState.value))return@launch
                    val completeEvent = CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = "SYSTEM",
                        timestampMillis = System.currentTimeMillis(),
                        content = localizedContext.getString(when {
                            automatic && !autoConfirmed -> R.string.can_auto_profile_failed
                            archiveFailed -> R.string.can_sniffer_capture_failed
                            else -> R.string.can_sniffer_capture_complete
                        }),
                        succeeded = !archiveFailed && (!automatic || autoConfirmed)
                    )
                    recordConsoleEvents(trailingEvents+completeEvent,journalToken)
                    _liveCanMonitorState.update { live ->
                        if(!ownsCapture(live))live else live.copy(
                            isCapturing = false,rawText = raw,report = report,
                            autoCanProfileConfirmed = autoConfirmed,
                            autoCanProfileFailed = automatic && !autoConfirmed,
                            receivedFrameCount = live.receivedFrameCount + trailingEvents.count { it.direction == "RX" },
                            message = completeEvent.content,rawArchiveFailed=archiveFailed,
                            passiveMonitorCommandRejected=obdManager.passiveCanMonitorExplicitlyRefused,
                            consoleHistory = (live.consoleHistory + trailingEvents + completeEvent).takeLast(300),
                            observedCanIds = retainObservedCanIds(live.observedCanIds,trailingEvents)
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                finishPreview()
                // Stop during automatic discovery is not an exhausted search
                // or a failed recording: no capture archive has started yet.
                if (automatic && captureArchive == null && !autoTimedOut.get() &&
                    ownsCapture(_liveCanMonitorState.value)) {
                    val message = localizedContext.getString(R.string.can_sniffer_stop)
                    publishCaptureDiagnostic(message, true)
                    _liveCanMonitorState.update { live ->
                        if (!ownsCapture(live)) live else live.copy(
                            isCapturing = false, autoCanProfileFailed = false,
                            autoCanProfileConfirmed = false, captureArchiveRequired = false,
                            message = message
                        )
                    }
                    throw cancelled
                }
                if (ownsCapture(_liveCanMonitorState.value)) {
                    val current = _liveCanMonitorState.value
                    // Raw chunks were archived before parsing. Drain only the
                    // unframed final line; do not append it to rawText a second time.
                    val raw = current.rawText.takeLast(131_072)
                    val trailingEvents = framedEvents(framer.drainTrailing())
                    val archiveFailed = CanConsoleExportPolicy.archiveFailedAfterStop(
                        current.rawArchiveFailed,
                        captureArchive?.isComplete == true && monitorAttempted.get() &&
                            !monitorFailed.get() && !obdManager.passiveCanMonitorExplicitlyRefused
                    )
                    val stoppedEvent = CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = "SYSTEM",
                        timestampMillis = System.currentTimeMillis(),
                        content = localizedContext.getString(
                            if (automatic && autoTimedOut.get()) R.string.can_auto_profile_failed
                            else if (archiveFailed) R.string.can_sniffer_capture_failed
                            else R.string.can_sniffer_stop
                        ),
                        succeeded = !archiveFailed && !(automatic && autoTimedOut.get())
                    )
                    val report = if (unparsedDlc.get() || archiveFailed) null else runCatching {
                        CanTraceAnalyzer.analyze(
                            CanConsoleTracePreview.canonicalText(raw),
                            "live-can-monitor.txt"
                        )
                    }.getOrNull()
                    if(ownsCapture(_liveCanMonitorState.value)){
                        recordConsoleEvents(trailingEvents + stoppedEvent,journalToken)
                        _liveCanMonitorState.update { live ->
                            if(!ownsCapture(live))live else live.copy(
                                isCapturing = false,rawText = raw,report = report,
                                receivedFrameCount = live.receivedFrameCount + trailingEvents.count { it.direction == "RX" },
                                autoCanProfileFailed = automatic && (autoTimedOut.get() || archiveFailed),
                                autoCanProfileConfirmed = automatic && !archiveFailed && !autoTimedOut.get() && !unparsedDlc.get() &&
                                    (autoTrafficSeen.get() || trailingEvents.any {
                                        isMatchingAutoCanFrame(it.direction,it.succeeded,it.content,current.monitorCan29Bit)
                                    }),
                                message = stoppedEvent.content,rawArchiveFailed = archiveFailed,
                                passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused,
                                consoleHistory = (live.consoleHistory + trailingEvents + stoppedEvent).takeLast(300),
                                observedCanIds = retainObservedCanIds(live.observedCanIds, trailingEvents)
                            )
                        }
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                finishPreview()
                if (ownsCapture(_liveCanMonitorState.value)) {
                    val current = _liveCanMonitorState.value
                    // Raw chunks were archived before parsing. Drain only the
                    // unframed final line; do not append it to rawText a second time.
                    val raw = current.rawText.takeLast(131_072)
                    val trailingEvents = framedEvents(framer.drainTrailing())
                    val failureMessage = localizedContext.getString(R.string.can_sniffer_capture_failed) +
                        (error.message?.takeIf { it.isNotBlank() }?.let { ": " + it.take(256) } ?: "")
                    val failureEvent = CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = "SYSTEM",
                        timestampMillis = System.currentTimeMillis(),
                        content = failureMessage,
                        succeeded = false
                    )
                    recordConsoleEvents(trailingEvents + failureEvent,journalToken)
                    _liveCanMonitorState.update { live ->
                        if(!ownsCapture(live))live else live.copy(
                            isCapturing = false,rawText = raw,
                            receivedFrameCount = live.receivedFrameCount + trailingEvents.count { it.direction == "RX" },
                            autoCanProfileFailed = automatic, autoCanProfileConfirmed = false,
                            message = failureMessage,rawArchiveFailed = true,
                            passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused,
                            consoleHistory = (live.consoleHistory + trailingEvents + failureEvent).takeLast(300),
                            observedCanIds = retainObservedCanIds(live.observedCanIds, trailingEvents)
                        )
                    }
                    // An old transport failure must not disconnect a replacement session.
                    if(canMonitorJob===monitorJob&&_liveCanMonitorState.value.consoleContextGeneration==captureGeneration)
                        reportConnectionLoss(error)
                }
            } finally {
                finishPreview()
                if (canMonitorJob === monitorJob) canMonitorJob = null
            }
        }
        canMonitorJob = monitorJob
        monitorJob.start()
    }

    /**
     * Cancels and detaches a capture when its vehicle/adapter context is being discarded.
     * Detaching first prevents the cancelled job from publishing buffered frames into the
     * newly selected vehicle's empty CAN monitor state.
     */
    // Detached jobs no longer own the console UI, but their transport cleanup
    // must finish before a new adapter or CAN command can use the channel.
    @Volatile private var detachedCanMonitorJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    @Volatile private var detachedCanRequestJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }

    private fun discardCanMonitor(deleteArchive: Boolean = true) {
        // Vehicle/VIN changes delete old evidence; link disconnects retain it.
        if (deleteArchive) {
            activeCanCaptureFile?.delete()
            activeCanCaptureFile = null
        }
        val activeJob = canMonitorJob ?: return
        canMonitorJob = null
        detachedCanMonitorJob = activeJob
        activeJob.cancel()
    }

    /** Detaches and cancels a manual console request so its result cannot leak into a new vehicle context. */
    private fun detachCanRequest(): Job? {
        val activeJob = canRequestJob ?: return null
        canRequestJob = null
        detachedCanRequestJob = activeJob
        activeJob.cancel()
        return activeJob
    }

    /** Clears the single chronological console history and its raw capture buffer. */
    fun clearCanConsoleHistory() {
        val current = _liveCanMonitorState.value
        // Keep an in-flight TX paired with its eventual RX/SYSTEM result.
        // The UI disables Clear while sending; this guard protects other callers too.
        if (current.isDoIpActive || current.isSendingRequest || current.isCapturing ||
            canMonitorJob?.isCompleted == false || detachedCanMonitorJob?.isCompleted == false ||
            canRequestJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false) return
        activeCanCaptureFile?.delete()
        activeCanCaptureFile = null
        resetConsoleEventJournal()
        _liveCanMonitorState.value = current.copy(
            consoleContextGeneration = ++canConsoleContextGeneration,
            rawText = "",
            receivedFrameCount = 0L,
            report = null,
            consoleHistory = emptyList(),
            observedCanIds = emptySet(),
            rawArchiveFailed = false,
            passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused,
            captureArchiveRequired = false
        )
    }

    /** Explicit cross-screen stop, bound to the exact console generation.
     * Never stop a replacement capture or an unrelated diagnostic job. */
    fun stopConsoleFromOtherScreen(expectedGeneration:Long) {
        val state=_liveCanMonitorState.value
        if(state.consoleContextGeneration!=expectedGeneration)return
        if(state.isDoIpActive) cancelDirectDoIp()
        else if(state.isCapturing && state.capturePhase!=CanCapturePhase.RESTORING) stopCanMonitor()
    }

    /** Cancels monitor capture; the transport sends ESC in a non-cancellable cleanup block. */
    fun stopCanMonitor() {
        val activeJob = canMonitorJob ?: return
        val stoppedGeneration=_liveCanMonitorState.value.consoleContextGeneration
        val journalToken=consoleEventJournal.sessionToken()
        _liveCanMonitorState.update { live ->
            if (live.isCapturing && canMonitorJob === activeJob)
                live.copy(capturePhase = CanCapturePhase.RESTORING) else live
        }
        activeJob.cancel()
        // Leave capture marked active until ESC cleanup and the file writer have closed.
        // If the lazy job was cancelled before entering its body, no finally block runs:
        // the join fallback clears that case without enabling export too early.
        viewModelScope.launch {
            activeJob.join()
            if(canMonitorJob===activeJob){
                // A LAZY coroutine cancelled before its first instruction never
                // executes its use/finally cleanup or appends a Stop event.
                // Treat that case as an aborted capture, not a successful one.
                val current=_liveCanMonitorState.value
                if(current.consoleContextGeneration!=stoppedGeneration||!current.isCapturing){
                    if(canMonitorJob===activeJob)canMonitorJob=null
                    return@launch
                }
                val failureMessage = localizedContext.getString(R.string.can_sniffer_capture_failed)
                val event = CanConsoleHistoryEntry(
                    id = nextCanConsoleEventId(),
                    direction = "SYSTEM",
                    timestampMillis = System.currentTimeMillis(),
                    content = failureMessage,
                    succeeded = false
                )
                recordConsoleEvents(listOf(event),journalToken)
                _liveCanMonitorState.update{live->
                    if(canMonitorJob!==activeJob||live.consoleContextGeneration!=stoppedGeneration||!live.isCapturing)live
                    else live.copy(isCapturing=false,
                        rawArchiveFailed=CanConsoleExportPolicy.archiveFailedAfterStop(live.rawArchiveFailed,writerCompleted=false),
                        message=failureMessage,consoleHistory=(live.consoleHistory+event).takeLast(300))
                }
                // Release the operation slot only after the terminal state.
                if(canMonitorJob===activeJob)canMonitorJob=null
            }
        }
        // Do not detach: a later request must not overtake the adapter cleanup.
    }

    /** Standard OBD read availability is distinct from raw CAN monitor/transmit support. */
    fun canConsoleReadObd(): Boolean = obdManager.isStandardObdReadAvailable()

    /** Cancellation is not completion: session restoration may still own the bus. */
    private fun diagnosticCampaignPending(): Boolean =
        fullObdScanJob?.isCompleted == false || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            nativeFunctionalCleanup?.isCompleted == false || connectionAttemptJob?.isCompleted == false ||
            fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false

    private fun functionalCampaignBlocked(): Boolean = diagnosticCampaignPending() ||
        canMonitorJob?.isCompleted == false || canRequestJob?.isCompleted == false ||
        detachedCanMonitorJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false ||
        _liveCanMonitorState.value.let { it.isCapturing || it.isSendingRequest || it.isDoIpActive }

    /** UI-only snapshot, re-evaluated on diagnosticAdmissionRevision changes. */
    fun diagnosticAdmissionBlocked():Boolean = functionalCampaignBlocked()

    private fun reportConsoleBusy() {
        val message = localizedContext.getString(R.string.can_sniffer_busy)
        appendCanConsoleSystemEvent(message, succeeded = false)
        _liveCanMonitorState.update { it.copy(message = message) }
    }

    /**
     * Public console input accepts read-only OBD directly. A raw CAN frame is
     * never transmitted here: it must pass through the session-bound explicit
     * confirmation entry point, even if another UI caller invokes this method.
     */
    fun sendCanConsoleInput(input: String) {
        if (!requirePremiumLicense()) {
            appendCanConsoleSystemEvent(localizedContext.getString(R.string.license_required_for_feature), succeeded = false)
            return
        }
        if (_liveCanMonitorState.value.isDoIpActive) {
            appendCanConsoleSystemEvent(localizedContext.getString(R.string.can_sniffer_busy), succeeded = false)
            return
        }
        if (RawCanFrameParser.parse(input) != null) {
            val message = localizedContext.getString(R.string.can_console_raw_tx_confirm_title)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.value = _liveCanMonitorState.value.copy(message = message)
            return
        }
        sendSafeObdRequest(input)
    }

    /**
     * A confirmation dialog must not authorize TX on a replacement adapter or
     * another vehicle. Recheck the live generation when the user confirms.
     */
    fun confirmRawCanConsoleFrame(
        input: String,
        expectedContextGeneration: Long,
        approval: EcuWriteConsentFlow.Approval
    ) {
        if (!requirePremiumLicense()) return
        val state = _liveCanMonitorState.value
        val frame = RawCanFrameParser.parse(input)
        if (!CanConsoleCapabilityPolicy.canConfirmPhysicalTx(
                frame = frame,
                pendingContextGeneration = expectedContextGeneration,
                currentContextGeneration = state.consoleContextGeneration,
                monitorAvailable = frame != null && (!state.autoCanProfile || state.autoCanProfileConfirmed) && state.bitrate in setOf(250_000, 500_000) &&
                    DiagnosticRouteSelector.rawCanProfile(frame.isExtended, state.bitrate) in availableRawCanProfiles(),
                canTransmit = _adapter.value.supportsCanTransmit,
                busy = functionalCampaignBlocked()
            )) {
            if (functionalCampaignBlocked()) reportConsoleBusy()
            return
        }
        sendRawCanConsoleFrame(input, requireNotNull(frame), expectedContextGeneration, approval)
    }

    private fun sendRawCanConsoleFrame(
        input: String,
        frame: com.camarodiag.gen5.data.obd.RawCanFrame,
        confirmedConsoleGeneration: Long,
        approval: EcuWriteConsentFlow.Approval
    ) {
        if (!SafeRawCanTransmitPolicy.allows(frame)) {
            val message = localizedContext.getString(R.string.can_console_unsafe_can_payload)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.value = _liveCanMonitorState.value.copy(message = message)
            return
        }
        val currentState = _liveCanMonitorState.value
        if (diagnosticCampaignPending() || currentState.isDoIpActive || currentState.isSendingRequest ||
            canRequestJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false
        ) {
            reportConsoleBusy()
            return
        }
        // Raw CAN transmission requires a verified header-capable adapter, not
        // merely an open OBD command channel (which may support OBD only).
        if (!obdManager.isObdCommandChannelAvailable || !_adapter.value.supportsCanHeaders ||
            currentState.isCapturing || canMonitorJob?.isCompleted == false ||
            detachedCanMonitorJob?.isCompleted == false
        ) {
            val message = localizedContext.getString(R.string.can_sniffer_unavailable)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.value = _liveCanMonitorState.value.copy(message = message)
            return
        }
        val confirmedAccountGeneration = accountSessionGeneration
        val confirmedAdapterGeneration = connectionAttemptGeneration
        val confirmedVehicle = _vehicle.value
        val confirmedProfile=currentSimulationProfile
        val journalToken=consoleEventJournal.sessionToken()
        val txEvent = CanConsoleHistoryEntry(
            id = nextCanConsoleEventId(),
            direction = "TX",
            timestampMillis = System.currentTimeMillis(),
            content = input.trim(),
            succeeded = false // Pending until the adapter operation completes.
        )
        _liveCanMonitorState.value = currentState.copy(
            isSendingRequest = true,
            message = null,
            consoleHistory = (currentState.consoleHistory + txEvent).takeLast(300)
        )
        recordConsoleEvents(listOf(txEvent),journalToken)
        lateinit var requestJob: Job
        requestJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val rawRxStream = CanConsoleRawRxStream()
            var rxStreamFinished = false
            fun ownsRequest(live:LiveCanMonitorState):Boolean =
                canRequestJob===requestJob&&confirmedConsoleGeneration==live.consoleContextGeneration&&
                    isCurrentAccountGeneration(confirmedAccountGeneration)&&
                    confirmedAdapterGeneration==connectionAttemptGeneration&&confirmedVehicle==_vehicle.value&&
                    confirmedProfile==currentSimulationProfile&&hasPremiumLicense()
            fun persistResponseBatch(batch: CanConsoleRawRxStream.Batch) {
                if(!ownsRequest(_liveCanMonitorState.value))return
                val records = batch.records.map { received ->
                    CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = received.direction,
                        timestampMillis = batch.receivedAtMillis,
                        content = received.content,
                        succeeded = received.succeeded
                    )
                }
                val discarded = if (batch.discardedOversizedLines > 0) {
                    listOf(CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = "SYSTEM",
                        timestampMillis = batch.receivedAtMillis,
                        content = localizedContext.getString(
                            R.string.can_console_oversized_line, batch.discardedOversizedLines
                        ),
                        succeeded = false
                    ))
                } else emptyList()
                // Persist the complete journal first, then publish the same
                // physical RX immediately to the bounded on-screen history.
                // Terminal success/error must not append these events a second time.
                val arriving = records + discarded
                recordConsoleEvents(arriving,journalToken)
                if (arriving.isNotEmpty()) _liveCanMonitorState.update { live ->
                    if (!ownsRequest(live)) live
                    else live.copy(
                        consoleHistory = (live.consoleHistory + arriving).takeLast(300),
                        observedCanIds = retainObservedCanIds(live.observedCanIds, records)
                    )
                }
            }
            fun drainResponseStream() {
                if (!rxStreamFinished) {
                    rxStreamFinished = true
                    persistResponseBatch(rawRxStream.finish())
                }
            }
            try {
                if(!ownsRequest(_liveCanMonitorState.value))return@launch
                val transmission = obdManager.sendRawCanFrameWithStatus(
                    frame, approval,
                    bitrate = currentState.bitrate,
                    onPhysicalResponseChunk = { chunk, receivedAtMillis ->
                        persistResponseBatch(rawRxStream.append(chunk, receivedAtMillis))
                    }
                ) {
                    ownsRequest(_liveCanMonitorState.value)&&currentState.bitrate==_liveCanMonitorState.value.bitrate
                }
                drainResponseStream()
                val response = transmission.adapterOutput
                if (ownsRequest(_liveCanMonitorState.value)) {
                    val diagnosticStatus = transmission.diagnosticStatus
                    val streamedRecords = transmission.receivedRecords
                    // Only frames observed through the physical receive callback
                    // have a trustworthy RX provenance and reception timestamp.
                    // Adapter output alone can contain echoes, prompts or truncated
                    // text; never reconstruct ECU RX from that fallback string.
                    val receivedEvents = streamedRecords.map { timed ->
                        CanConsoleHistoryEntry(
                            id = nextCanConsoleEventId(),
                            direction = timed.record.direction,
                            timestampMillis = timed.timestampMillis,
                            content = timed.record.content,
                            succeeded = timed.record.succeeded
                        )
                    }
                    val displayedReceivedEvents = receivedEvents.ifEmpty {
                        listOf(CanConsoleHistoryEntry(
                            id = nextCanConsoleEventId(),
                            direction = "SYSTEM",
                            timestampMillis = System.currentTimeMillis(),
                            content = localizedContext.getString(
                                R.string.can_console_adapter_ack,
                                response.ifBlank {
                                    localizedContext.getString(R.string.can_console_no_adapter_text)
                                }
                            )
                        ))
                    }
                    // Callback RX is already visible and journaled; append
                    // only the fallback result when the physical stream was empty.
                    val terminalEvents = if (rawRxStream.recordCount == 0L) displayedReceivedEvents else emptyList()
                    if (terminalEvents.isNotEmpty()) recordConsoleEvents(terminalEvents,journalToken)
                    _liveCanMonitorState.update{live->
                        if(!ownsRequest(live))live else live.copy(
                            isSendingRequest = false,
                            consoleHistory = (live.consoleHistory.map{
                                if(it.id==txEvent.id)it.copy(succeeded=true)else it
                            }+terminalEvents).takeLast(300),
                            observedCanIds=retainObservedCanIds(live.observedCanIds,terminalEvents),
                            message=localizedContext.getString(when(diagnosticStatus){
                                CanConsoleDiagnosticStatus.POSITIVE->R.string.can_sniffer_request_complete
                                CanConsoleDiagnosticStatus.NEGATIVE->R.string.can_console_negative_ecu_response
                                CanConsoleDiagnosticStatus.NONE->R.string.can_console_tx_ack_only
                            })
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                drainResponseStream()
                if (ownsRequest(_liveCanMonitorState.value)) {
                    val receivedEvents = (cancelled as? CanConsolePhysicalExchangeCancelled)
                        ?.receivedRecords.orEmpty().map { timed ->
                            CanConsoleHistoryEntry(
                                id = nextCanConsoleEventId(),
                                direction = timed.record.direction,
                                timestampMillis = timed.timestampMillis,
                                content = timed.record.content,
                                succeeded = timed.record.succeeded
                            )
                        }
                    val terminalEvents = if (rawRxStream.recordCount == 0L) receivedEvents else emptyList()
                    if (terminalEvents.isNotEmpty()) recordConsoleEvents(terminalEvents,journalToken)
                    // A cancelled TX stays unsuccessful. Do not lose concurrent journal events.
                    _liveCanMonitorState.update{live->
                        if(!ownsRequest(live))live else live.copy(isSendingRequest=false,
                            consoleHistory=(live.consoleHistory+terminalEvents).takeLast(300),
                            observedCanIds=retainObservedCanIds(live.observedCanIds,terminalEvents))
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                drainResponseStream()
                if (ownsRequest(_liveCanMonitorState.value)) {
                    val receivedEvents = (error as? CanConsolePhysicalExchangeException)
                        ?.receivedRecords.orEmpty().map { timed ->
                            CanConsoleHistoryEntry(
                                id = nextCanConsoleEventId(),
                                direction = timed.record.direction,
                                timestampMillis = timed.timestampMillis,
                                content = timed.record.content,
                                succeeded = timed.record.succeeded
                            )
                        }
                    val errorMessage = localizedContext.getString(
                        if ((error as? CanConsolePhysicalExchangeException)?.isResponseTimeout() == true ||
                            error is java.net.SocketTimeoutException
                        ) R.string.can_console_response_timeout
                        else R.string.can_sniffer_request_failed
                    ) + (error.message?.takeIf { it.isNotBlank() }?.let { ": " + it.take(256) } ?: "")
                    val errorEvent = CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = "SYSTEM",
                        timestampMillis = System.currentTimeMillis(),
                        content = errorMessage,
                        succeeded = false
                    )
                    // Physical RX was published as it arrived; only a
                    // missing fallback and the terminal error are new.
                    val terminalEvents = if (rawRxStream.recordCount == 0L) receivedEvents else emptyList()
                    recordConsoleEvents(terminalEvents+errorEvent,journalToken)
                    _liveCanMonitorState.update{live->
                        if(!ownsRequest(live))live else live.copy(
                            isSendingRequest=false,
                            consoleHistory=(live.consoleHistory.map{
                                if(it.id==txEvent.id)it.copy(succeeded=false)else it
                            }+terminalEvents+errorEvent).takeLast(300),
                            observedCanIds=retainObservedCanIds(live.observedCanIds,terminalEvents),
                            message=errorMessage
                        )
                    }
                    if(ownsRequest(_liveCanMonitorState.value))reportConnectionLoss(error)
                }
            } finally {
                if(canRequestJob===requestJob){
                    _liveCanMonitorState.update{live->
                        if(live.consoleContextGeneration!=confirmedConsoleGeneration)live else live.copy(isSendingRequest=false)
                    }
                    canRequestJob=null
                }
            }
        }
        canRequestJob = requestJob
        requestJob.start()
    }

    /** Sends only a whitelisted, read-only SAE J1979 request; arbitrary CAN/UDS payloads are rejected. */
    fun sendSafeObdRequest(input: String) {
        if (!requirePremiumLicense()) return
        if (_liveCanMonitorState.value.isDoIpActive) {
            reportConsoleBusy()
            return
        }
        val request = SafeObdRequestPolicy.parse(input)
        if (request == null) {
            val message = localizedContext.getString(R.string.can_sniffer_invalid_request)
            // Invalid input is still part of the operator's console session: retain it
            // as a failed SYSTEM event rather than silently dropping it from the history.
            appendCanConsoleSystemEvent("$message — ${input.trim().take(120)}", succeeded = false)
            _liveCanMonitorState.value = _liveCanMonitorState.value.copy(message = message)
            return
        }
        val currentState = _liveCanMonitorState.value
        if (diagnosticCampaignPending() || currentState.isDoIpActive || currentState.isSendingRequest ||
            canRequestJob?.isCompleted == false || detachedCanRequestJob?.isCompleted == false
        ) {
            reportConsoleBusy()
            return
        }
        if (!obdManager.isStandardObdReadAvailable() ||
            currentState.isCapturing ||
            canMonitorJob?.isCompleted == false ||
            detachedCanMonitorJob?.isCompleted == false
        ) {
            val message = localizedContext.getString(R.string.can_sniffer_unavailable)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.value = _liveCanMonitorState.value.copy(message = message)
            return
        }
        // Claim the request slot synchronously before dispatching to IO. A lazy job lets
        // us install its identity before it can complete, preventing duplicate sends and
        // stale results from a request cancelled during vehicle/adapter changes.
        val requestGeneration=currentState.consoleContextGeneration
        val requestAccount=accountSessionGeneration
        val requestConnection=connectionAttemptGeneration
        val requestVehicle=_vehicle.value
        val requestProfile=currentSimulationProfile
        val journalToken=consoleEventJournal.sessionToken()
        val txEvent = CanConsoleHistoryEntry(
            id = nextCanConsoleEventId(),
            direction = "TX",
            timestampMillis = System.currentTimeMillis(),
            content = request.elmCommand,
            succeeded = false // Pending until a response is received.
        )
        _liveCanMonitorState.value = currentState.copy(
            isSendingRequest = true,
            message = null,
            consoleHistory = (currentState.consoleHistory + txEvent).takeLast(300)
        )
        recordConsoleEvents(listOf(txEvent),journalToken)
        lateinit var requestJob: Job
        requestJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            fun ownsRequest(live:LiveCanMonitorState):Boolean =
                canRequestJob===requestJob&&live.consoleContextGeneration==requestGeneration&&
                    requestAccount==accountSessionGeneration&&requestConnection==connectionAttemptGeneration&&
                    requestVehicle==_vehicle.value&&requestProfile==currentSimulationProfile&&hasPremiumLicense()
            try {
                if(!ownsRequest(_liveCanMonitorState.value))return@launch
                val response = obdManager.sendReadOnlyConsoleCommand(request)
                if (ownsRequest(_liveCanMonitorState.value)) {
                    val kind = SafeObdRequestPolicy.classifyResponse(request, response)
                    val hasEcuResponse = kind == SafeObdRequestPolicy.ReadResponseKind.POSITIVE_ECU
                    // An ECU negative response proves the TX was delivered,
                    // although the requested diagnostic read was refused.
                    val isEcuTraffic = kind != SafeObdRequestPolicy.ReadResponseKind.UNMATCHED_OR_ADAPTER
                    val responseEvent = CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = if (isEcuTraffic) "RX" else "SYSTEM",
                        timestampMillis = System.currentTimeMillis(),
                        content = if (isEcuTraffic) {
                            response
                        } else {
                            localizedContext.getString(
                                R.string.can_console_adapter_ack,
                                response.ifBlank { localizedContext.getString(R.string.can_console_no_adapter_text) }
                            )
                        },
                        succeeded = hasEcuResponse
                    )
                    recordConsoleEvents(listOf(responseEvent),journalToken)
                    _liveCanMonitorState.update{live->
                        if(!ownsRequest(live))live else live.copy(
                            isSendingRequest = false,
                            consoleHistory = (live.consoleHistory.map {
                                if (it.id == txEvent.id) it.copy(succeeded = isEcuTraffic) else it
                            }+responseEvent).takeLast(300),
                            message = localizedContext.getString(when(kind){
                                SafeObdRequestPolicy.ReadResponseKind.POSITIVE_ECU->R.string.can_sniffer_request_complete
                                SafeObdRequestPolicy.ReadResponseKind.UNMATCHED_OR_ADAPTER->R.string.can_sniffer_request_failed
                                else->R.string.can_console_negative_ecu_response
                            })
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                _liveCanMonitorState.update{live->if(!ownsRequest(live))live else live.copy(isSendingRequest=false)}
                throw cancelled
            } catch (error: Exception) {
                if (ownsRequest(_liveCanMonitorState.value)) {
                    val errorEvent = CanConsoleHistoryEntry(
                        id = nextCanConsoleEventId(),
                        direction = "SYSTEM",
                        timestampMillis = System.currentTimeMillis(),
                        content = localizedContext.getString(R.string.can_sniffer_request_failed) +
                            (error.message?.takeIf { it.isNotBlank() }?.let { ": " + it.take(256) } ?: ""),
                        succeeded = false
                    )
                    recordConsoleEvents(listOf(errorEvent),journalToken)
                    _liveCanMonitorState.update{live->
                        if(!ownsRequest(live))live else live.copy(
                            isSendingRequest=false,
                            consoleHistory=(live.consoleHistory.map{
                                if(it.id==txEvent.id)it.copy(succeeded=false)else it
                            }+errorEvent).takeLast(300),
                            message=errorEvent.content
                        )
                    }
                    if(ownsRequest(_liveCanMonitorState.value))reportConnectionLoss(error)
                }
            } finally {
                if(canRequestJob===requestJob){
                    _liveCanMonitorState.update{live->
                        if(live.consoleContextGeneration!=requestGeneration)live else live.copy(isSendingRequest=false)
                    }
                    canRequestJob=null
                }
            }
        }
        canRequestJob = requestJob
        requestJob.start()
    }

    /** The console button and the export worker must enforce identical archive rules. */
    fun canExportCanCapture(): Boolean {
        val state = _liveCanMonitorState.value
        val archive = activeCanCaptureFile?.takeIf { it.isFile }
        return !state.isDoIpActive && !consoleEventJournalFailed && !consoleEventJournal.hasFailed() &&
            (state.consoleHistory.isEmpty() || consoleEventJournal.isAvailable()) &&
            CanConsoleExportPolicy.canExport(
            isCapturing = state.isCapturing,
            archiveFailed = state.rawArchiveFailed,
            hasHistory = state.consoleHistory.isNotEmpty(),
            hasRawData = state.rawText.isNotBlank() || (archive?.length() ?: 0L) > 0L,
            isSendingRequest = state.isSendingRequest,
            requiresRawArchive = state.captureArchiveRequired,
            hasRawArchive = archive != null
        )
    }

    /** A failed capture is still useful to debug an adapter. This deliberately
     * exports only the bounded visible journal, not a purported complete archive. */
    fun exportRecentCanDiagnostics(snapshot: LiveCanMonitorState, epoch: Long) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val account = accountSessionGeneration
        val profile = _vehicle.value
        fun current(): Boolean {
            val state = _liveCanMonitorState.value
            return canResumeExport(account, owner) && hasPremiumLicense() &&
                _connectionGeneration.value == epoch && _vehicle.value == profile &&
                state.consoleContextGeneration == snapshot.consoleContextGeneration &&
                !state.isCapturing && !state.isSendingRequest && !state.isDoIpActive &&
                state.consoleHistory == snapshot.consoleHistory && state.rawText == snapshot.rawText
        }
        if (!current() || (snapshot.consoleHistory.isEmpty() && snapshot.rawText.isBlank())) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                check(current())
                val json = JSONObject().apply {
                    put("schema", "camarodiag-can-recent-diagnostics-v1")
                    put("exportedAtMillis", System.currentTimeMillis())
                    put("completeCapture", false)
                    put("scope", "bounded-recent-memory-window")
                    put("rawArchiveFailed", snapshot.rawArchiveFailed)
                    // A failed monitor does not prove a disk-write failure or a silent vehicle bus.
                    put("passiveMonitorCommandRejected", snapshot.passiveMonitorCommandRejected)
                    put("captureCompletenessVerified", false)
                    put("captureArchiveRequired", snapshot.captureArchiveRequired)
                    put("bitrate", snapshot.bitrate)
                    put("canIdBits", if (snapshot.monitorCan29Bit) 29 else 11)
                    put("selectedCanProfile", DiagnosticRouteSelector.rawCanProfile(
                        snapshot.monitorCan29Bit, snapshot.bitrate
                    ))
                    put("decodedPhysicalRxFrames", snapshot.receivedFrameCount)
                    put("contextGeneration", snapshot.consoleContextGeneration)
                    put("events", JSONArray(snapshot.consoleHistory.map { event ->
                        JSONObject().apply {
                            put("timestampMillis", event.timestampMillis)
                            put("direction", event.direction)
                            put("content", event.content)
                            put("succeeded", event.succeeded)
                        }
                    }))
                    put("recentRawRx", snapshot.rawText)
                }
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_CAN_recent_${System.currentTimeMillis()}.json", "application/json",
                    category = CamaroDiagExportStorage.Category.CONSOLE, beforePublish = { check(current()) }) {
                    it.write(json.toString(2).toByteArray(Charsets.UTF_8))
                }
                if (current()) _liveCanMonitorState.update {
                    it.copy(message = localizedContext.getString(R.string.export_folder_success) + "\n" + path)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _liveCanMonitorState.update {
                    it.copy(message = localizedContext.getString(R.string.export_folder_failed))
                }
            }
        }
    }

    /** Export the latest raw CAN capture without transforming adapter output. */
    fun exportCanCapture(fileName: String) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val exportGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val snapshot = _liveCanMonitorState.value
        val history = snapshot.consoleHistory.toList()
        val selectedArchive = activeCanCaptureFile
        // The UI must never flush and SHA-256 hash a multi-hour event archive.
        // Capture only a cheap journal revision; the worker reads and hashes
        // the actual bytes on Dispatchers.IO before publishing the export.
        val journalRevisionAtClick = consoleEventJournal.revision()
        var expectedJournalSnapshot: CanConsoleEventJournalStore.Snapshot? = null
        var expectedRawArchiveSnapshot: CanConsoleRawArchiveIntegrity.Snapshot? = null
        // Do not publish an old snapshot after Clear, a new recording, or a
        // new physical TX has changed the active console since export started.
        fun sameConsoleContext() = canResumeExport(exportGeneration, owner) &&
            _vehicle.value == profile && hasPremiumLicense() &&
            activeCanCaptureFile == selectedArchive &&
            _liveCanMonitorState.value.consoleContextGeneration == snapshot.consoleContextGeneration
        fun current() = sameConsoleContext() &&
            (expectedRawArchiveSnapshot?.let { CanConsoleRawArchiveIntegrity.isCurrent(it) } != false) &&
            !consoleEventJournalFailed && !consoleEventJournal.hasFailed() &&
            consoleEventJournal.revision() == journalRevisionAtClick &&
            (expectedJournalSnapshot?.let { consoleEventJournal.isCurrent(it) } != false) &&
            !_liveCanMonitorState.value.isDoIpActive &&
            !_liveCanMonitorState.value.isCapturing &&
            !_liveCanMonitorState.value.isSendingRequest &&
            !_liveCanMonitorState.value.rawArchiveFailed &&
            _liveCanMonitorState.value.captureArchiveRequired == snapshot.captureArchiveRequired &&
            _liveCanMonitorState.value.consoleContextGeneration == snapshot.consoleContextGeneration &&
            _liveCanMonitorState.value.consoleHistory == history &&
            _liveCanMonitorState.value.rawText == snapshot.rawText
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                val journalSnapshot = consoleEventJournal.snapshot()
                expectedJournalSnapshot = journalSnapshot
                check(current()) { "Console event journal changed before export" }
                val archive = selectedArchive?.takeIf { it.isFile }
                check(selectedArchive == null || archive != null) {
                    "The selected complete CAN raw archive disappeared before export"
                }
                check(history.isEmpty() || journalSnapshot != null) {
                    "Complete console event journal is unavailable"
                }
                check(CanConsoleExportPolicy.canExport(
                    isCapturing = snapshot.isCapturing,
                    archiveFailed = snapshot.rawArchiveFailed,
                    hasHistory = history.isNotEmpty(),
                    hasRawData = snapshot.rawText.isNotBlank() || (archive?.length() ?: 0L) > 0L,
                    isSendingRequest = snapshot.isSendingRequest,
                    requiresRawArchive = snapshot.captureArchiveRequired,
                    hasRawArchive = archive != null
                )) {
                    "CAN capture export is not available."
                }
                // The raw capture must have the same exact bytes at export
                // completion as it had at the start. This hashes on IO only;
                // no entire CAN archive is loaded into RAM.
                expectedRawArchiveSnapshot = archive?.let {
                    CanConsoleRawArchiveIntegrity.capture(it)
                }
                check(current()) { "CAN raw archive changed before export" }
                val outputText = buildString {
                    appendLine(localizedContext.getString(R.string.can_console_export_header))
                    appendLine(localizedContext.getString(R.string.can_console_export_active_profile,
                        snapshot.bitrate, if (snapshot.monitorCan29Bit) 29 else 11,
                        snapshot.receivedFrameCount))
                    appendLine(localizedContext.getString(
                        if (journalSnapshot != null) R.string.can_console_export_events_full
                        else R.string.can_console_export_events_limited
                    ))
                    appendLine(localizedContext.getString(R.string.can_console_export_direction_legend))
                }
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), fileName, "text/plain",
                    category = CamaroDiagExportStorage.Category.CONSOLE, beforePublish = { check(current()) }
                ) { sink ->
                    sink.write(outputText.toByteArray(Charsets.UTF_8))
                    if (journalSnapshot != null) {
                        journalSnapshot.file.inputStream().use { source -> source.copyTo(sink) }
                    }
                    if (archive != null || snapshot.rawText.isNotBlank()) {
                        val rawHeader = "\n" + localizedContext.getString(
                            if (archive != null) R.string.can_console_export_full_raw_rx
                            else R.string.can_console_export_recent_raw_rx
                        ) + "\n"
                        sink.write(rawHeader.toByteArray(Charsets.UTF_8))
                    }
                    if (archive != null) {
                        archive.inputStream().use { source -> source.copyTo(sink) }
                    } else if (snapshot.rawText.isNotBlank()) {
                        sink.write(snapshot.rawText.toByteArray(Charsets.UTF_8))
                    }
                }
                if (current()) _liveCanMonitorState.update {
                    it.copy(message = localizedContext.getString(R.string.can_sniffer_capture_complete) + "\n" + savedPath)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A corrupted journal or changed raw archive intentionally
                // makes current() false. Still tell the user that this export
                // failed, but never overwrite a new account/vehicle/session.
                if (sameConsoleContext() &&
                    !_liveCanMonitorState.value.isCapturing &&
                    !_liveCanMonitorState.value.isSendingRequest
                ) _liveCanMonitorState.update {
                    it.copy(message = localizedContext.getString(R.string.can_sniffer_capture_failed))
                }
            }
        }
    }

    private fun localizedCanTraceError(message: String): String {
        val app = localizedContext
        val lineMatch = Regex("^Line (\\d+): (.*)$").matchEntire(message)
        val line = lineMatch?.groupValues?.get(1)?.toIntOrNull()
        val detail = lineMatch?.groupValues?.get(2)
        if (line != null && detail != null) {
            if (detail.startsWith("ISO-TP sequence mismatch")) {
                val values = Regex("expected (\\d+), got (\\d+)").find(detail)
                if (values != null) return app.getString(
                    R.string.trace_error_sequence,
                    line,
                    values.groupValues[1].toInt(),
                    values.groupValues[2].toInt()
                )
            }
            if (detail.startsWith("unsupported ISO-TP PCI type 0x")) {
                val value = Regex("0x([0-9A-Fa-f]+)").find(detail)?.groupValues?.get(1).orEmpty()
                return app.getString(R.string.trace_error_pci, line, value)
            }
            return app.getString(R.string.trace_error_invalid_line, line)
        }
        return when {
            message.startsWith("No ELM327 header records") -> app.getString(R.string.trace_error_elm_no_records)
            message == "CSV trace is empty." -> app.getString(R.string.trace_error_csv_empty)
            message.startsWith("CSV needs a CAN ID column") -> app.getString(R.string.trace_error_csv_columns)
            else -> app.getString(R.string.trace_error_generic)
        }
    }

    /** Imports a local calibration file for inventory and integrity checks only. */
    private fun localizedInspectionFormat(format: CalibrationFileFormat): String {
        val resource = when (format) {
            CalibrationFileFormat.RAW_BINARY -> R.string.cal_format_raw_binary
            CalibrationFileFormat.INTEL_HEX -> R.string.cal_format_intel_hex
            CalibrationFileFormat.MOTOROLA_S_RECORD -> R.string.cal_format_motorola_srecord
            CalibrationFileFormat.ZIP_ARCHIVE -> R.string.cal_format_zip_archive
            CalibrationFileFormat.GM_DPS_UTILITY -> R.string.cal_format_gm_dps_utility
            CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA -> R.string.cal_format_gm_dps_xsd
            CalibrationFileFormat.EXTERNAL_DEFINITION -> R.string.cal_format_external_definition
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT -> R.string.cal_format_external_tune_project
            CalibrationFileFormat.UNKNOWN -> R.string.cal_format_unknown
        }
        return localizedContext.getString(resource)
    }

    private fun localizedInspectionSummary(inspection: CalibrationFileInspection, fileName: String): String {
        val context = localizedContext
        if (inspection.maintenanceUtilityNotCalibration)
            return context.getString(R.string.cal_summary_dps_utility)
        inspection.gmDpsSchemaEvidence?.let { schema ->
            return context.getString(R.string.cal_summary_gm_dps_xsd, schema.schemaVersion)
        }
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (!inspection.valid && inspection.format !in setOf(
                CalibrationFileFormat.EXTERNAL_TUNE_PROJECT,
                CalibrationFileFormat.EXTERNAL_DEFINITION,
                CalibrationFileFormat.UNKNOWN
            )
        ) return context.getString(R.string.cal_summary_invalid)
        return when (inspection.format) {
            CalibrationFileFormat.RAW_BINARY -> context.getString(R.string.cal_summary_raw_binary)
            CalibrationFileFormat.INTEL_HEX -> context.getString(R.string.cal_summary_intel_hex, inspection.recordCount, inspection.payloadBytes)
            CalibrationFileFormat.MOTOROLA_S_RECORD -> context.getString(R.string.cal_summary_motorola_srecord, inspection.recordCount, inspection.payloadBytes)
            CalibrationFileFormat.ZIP_ARCHIVE -> context.getString(R.string.cal_summary_zip_archive, inspection.recordCount, inspection.payloadBytes)
            CalibrationFileFormat.EXTERNAL_DEFINITION -> context.getString(R.string.cal_summary_external_definition, extension)
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT -> context.getString(R.string.cal_summary_external_tune, extension)
            CalibrationFileFormat.GM_DPS_UTILITY -> context.getString(R.string.cal_summary_dps_utility)
            CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA ->
                context.getString(R.string.cal_summary_gm_dps_xsd,
                    inspection.gmDpsSchemaEvidence?.schemaVersion ?: "?")
            CalibrationFileFormat.UNKNOWN -> context.getString(R.string.cal_summary_unknown)
        }
    }

    private fun localizedInspectionChecksum(inspection: CalibrationFileInspection): String {
        val resource = when {
            inspection.format == CalibrationFileFormat.RAW_BINARY -> R.string.cal_checksum_none
            inspection.format == CalibrationFileFormat.ZIP_ARCHIVE && inspection.valid -> R.string.cal_checksum_zip_readable
            inspection.valid && inspection.format in setOf(CalibrationFileFormat.INTEL_HEX, CalibrationFileFormat.MOTOROLA_S_RECORD) -> R.string.cal_checksum_records_valid
            inspection.format == CalibrationFileFormat.ZIP_ARCHIVE -> R.string.cal_checksum_interrupted
            else -> R.string.cal_checksum_not_verified
        }
        return localizedContext.getString(resource)
    }

    private fun localizedInspectionWarnings(inspection: CalibrationFileInspection): List<String> {
        val context = localizedContext
        inspection.gmDpsSchemaEvidence?.let { schema ->
            return listOf(
                context.getString(R.string.cal_warning_gm_dps_xsd),
                context.getString(if (schema.matchesSuppliedOriginalBytes)
                    R.string.cal_gm_dps_exact_source_match
                    else R.string.cal_gm_dps_known_layout_different_source),
                when (schema.family) {
                    com.camarodiag.gen5.data.obd.DpsConfigurationSchemaReview.Family.GM_DID_CONFIGURATION ->
                        context.getString(R.string.cal_gm_dps_schema_did,
                            schema.didWriteScopeChoices)
                    com.camarodiag.gen5.data.obd.DpsConfigurationSchemaReview.Family.PSA_MARKED_MESSAGE_CONFIGURATION ->
                        context.getString(R.string.cal_gm_dps_schema_psa,
                            schema.parameterSourceChoices)
                }
            ) + listOfNotNull(when {
                schema.grammar.didReadSection && schema.grammar.didWriteSection &&
                    schema.grammar.rpoList && schema.grammar.modelDesignator ->
                    context.getString(R.string.cal_gm_dps_grammar_did)
                schema.grammar.readConfigMessage && schema.grammar.writeConfigMessage &&
                    schema.grammar.securityAccessMethod && schema.grammar.checksum ->
                    context.getString(R.string.cal_gm_dps_grammar_messages)
                else -> null
            })
        }
        if (inspection.maintenanceUtilityNotCalibration) return buildList {
            add(context.getString(R.string.cal_warning_dps_utility))
            inspection.gmDpsArchiveEvidence?.let { evidence ->
                evidence.utilityFraming?.let { shape ->
                    add(context.getString(R.string.cal_gm_dps_archive_framing,
                        shape.headerBytes, shape.sequentialNumberedInstructions,
                        shape.bytesPerInstruction, shape.remainingUninterpretedBytes))
                }
                if (evidence.moduleNameMismatch) add(
                    context.getString(R.string.cal_gm_dps_archive_name_difference))
            }
            inspection.gmDpsStandaloneBinaryFraming?.let { shape ->
                add(context.getString(R.string.cal_gm_dps_archive_framing,
                    shape.headerBytes, shape.sequentialNumberedInstructions,
                    shape.bytesPerInstruction, shape.remainingUninterpretedBytes))
            }
            inspection.gmDpsTemplateEvidence?.let { template ->
                add(context.getString(R.string.cal_gm_dps_template_rows,
                    template.declaredArchiveEntries,template.utilityFileDescriptionCount,
                    template.calibrationDescriptionCount))
            }
            inspection.gmDpsTemplateBundleEvidence?.let { bundle ->
                add(context.getString(R.string.cal_gm_dps_template_bundle,
                    bundle.templates,bundle.minimumDeclaredItems,
                    bundle.maximumDeclaredItems,bundle.totalCalibrationDescriptions))
                add(context.getString(if (bundle.matchesSuppliedOriginalZipBytes)
                    R.string.cal_gm_dps_exact_source_match
                    else R.string.cal_gm_dps_known_layout_different_source))
            }
        }
        if (!inspection.valid && inspection.format in setOf(CalibrationFileFormat.INTEL_HEX, CalibrationFileFormat.MOTOROLA_S_RECORD)) {
            return listOf(context.getString(R.string.cal_warning_invalid_file))
        }
        return when (inspection.format) {
            CalibrationFileFormat.RAW_BINARY -> listOf(context.getString(R.string.cal_warning_binary_integrity))
            CalibrationFileFormat.UNKNOWN -> listOf(context.getString(R.string.cal_warning_unknown_format))
            CalibrationFileFormat.GM_DPS_UTILITY -> listOf(context.getString(R.string.cal_warning_dps_utility))
            CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA ->
                listOf(context.getString(R.string.cal_warning_gm_dps_xsd))
            CalibrationFileFormat.ZIP_ARCHIVE -> {
                if (!inspection.valid) {
                    val warning = inspection.warnings.firstOrNull().orEmpty()
                    listOf(context.getString(
                        if (warning.contains("limite", ignoreCase = true)) R.string.cal_warning_archive_limit
                        else R.string.cal_warning_original_file_preserved
                    ))
                } else {
                    buildList {
                        add(context.getString(R.string.cal_warning_archive_preserved))
                        inspection.warnings.firstOrNull { it.startsWith("Fichiers détectés :") }?.let {
                            add(context.getString(R.string.cal_warning_archive_files, it.substringAfter(':').trim()))
                        }
                    }
                }
            }
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT -> listOf(context.getString(R.string.cal_warning_external_project))
            CalibrationFileFormat.EXTERNAL_DEFINITION -> listOf(context.getString(R.string.cal_warning_external_definition))
            CalibrationFileFormat.INTEL_HEX -> if (inspection.warnings.isNotEmpty()) listOf(context.getString(R.string.cal_warning_address_span_large)) else emptyList()
            CalibrationFileFormat.MOTOROLA_S_RECORD -> emptyList()
        }
    }

    fun inspectPhysicalRecoveryFolder(uri: Uri, identity: PhysicalRecoveryIdentity) {
        if (!requirePremiumLicense() || !identity.valid) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        if (_calibrationWorkspace.value.physicalRecoveryReading || _calibrationWorkspace.value.physicalRecoveryExporting) return
        fun current() = canResumeExport(generation, owner) && hasPremiumLicense()
        _calibrationWorkspace.update { it.copy(physicalRecoveryReading = true, physicalRecoveryResult = null,
            physicalRecoveryFolderUri = null, physicalRecoveryIdentity = identity,
            physicalRecoveryFailed = false, physicalRecoveryExportMessage = null,
            physicalRecoveryHistory = null, physicalRecoveryHistoryUris = emptyList(),
            physicalRecoveryHistoryMessage = null) }
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    PhysicalRecoveryFolder.inspect(app.contentResolver, uri, app.cacheDir, identity, ::current)
                }
                if (current()) _calibrationWorkspace.update {
                    it.copy(physicalRecoveryResult = report,physicalRecoveryFolderUri = uri)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(physicalRecoveryFailed = true) }
            } finally {
                if (isCurrentAccountGeneration(generation))
                    _calibrationWorkspace.update { it.copy(physicalRecoveryReading = false) }
            }
        }
    }

    fun exportPhysicalRecoveryInspection(identity: PhysicalRecoveryIdentity,
        report: com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.Report) {
        if (!requirePremiumLicense() || !report.verified || report.snapshotSha256 == null ||
            report.journalSha256 == null) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val source = _calibrationWorkspace.value.physicalRecoveryFolderUri ?: return
        fun current(): Boolean {
            val state = _calibrationWorkspace.value
            return canResumeExport(generation, owner) && hasPremiumLicense() &&
                !state.physicalRecoveryReading && state.physicalRecoveryIdentity == identity &&
                state.physicalRecoveryResult === report && state.physicalRecoveryFolderUri == source
        }
        if (!current() || _calibrationWorkspace.value.physicalRecoveryExporting) return
        _calibrationWorkspace.update { it.copy(physicalRecoveryExporting = true,physicalRecoveryExportMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            var evidenceChanged=false
            suspend fun requireSourceUnchanged() {
                check(current())
                try {
                    val app=getApplication<Application>()
                    val fresh=PhysicalRecoveryFolder.inspect(app.contentResolver,source,app.cacheDir,identity,::current)
                    com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.requireSameVerifiedEvidence(report,fresh)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { evidenceChanged=true;throw error }
                check(current())
            }
            try {
                requireSourceUnchanged()
                val now=System.currentTimeMillis()
                val bytes=PhysicalRecoveryEvidenceJson.encode(identity,report,now,
                    com.camarodiag.gen5.BuildConfig.VERSION_NAME).toByteArray(Charsets.UTF_8)
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_ECU_recovery_inspection_${now}.json","application/json",
                    category=CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish={check(current())},
                    verifyStaged={ input ->
                        PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)
                        // Source may have changed while the report was staged.
                        requireSourceUnchanged()
                    }) { it.write(bytes) }
                _calibrationWorkspace.update { state ->
                    if(current() && state.physicalRecoveryResult === report)
                        state.copy(physicalRecoveryExportMessage=localizedContext.getString(R.string.cal_recovery_export_success,path))
                    else state
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                _calibrationWorkspace.update { state ->
                    if(current() && state.physicalRecoveryResult === report) {
                        if(evidenceChanged) state.copy(physicalRecoveryResult=null,physicalRecoveryFolderUri=null,
                            physicalRecoveryFailed=true,physicalRecoveryExportMessage=localizedContext.getString(R.string.recovery_source_changed))
                        else state.copy(physicalRecoveryExportMessage=localizedContext.getString(R.string.cal_recovery_export_failed))
                    } else state
                }
            } finally {
                if(isCurrentAccountGeneration(generation))
                    _calibrationWorkspace.update { it.copy(physicalRecoveryExporting=false) }
            }
        }
    }

    fun inspectPhysicalRecoveryHistory(identity: PhysicalRecoveryIdentity, trees: List<Uri>) {
        if (!requirePremiumLicense() || !identity.valid ||
            trees.size !in 2..PhysicalRecoveryHistory.MAX_SNAPSHOTS) return
        val sources = trees.toList()
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        if (_calibrationWorkspace.value.physicalRecoveryReading ||
            _calibrationWorkspace.value.physicalRecoveryExporting) return
        fun current() = canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && _calibrationWorkspace.value.physicalRecoveryHistoryUris == sources
        _calibrationWorkspace.update { it.copy(
            physicalRecoveryReading = true,
            physicalRecoveryHistory = null,
            physicalRecoveryHistoryUris = sources,
            physicalRecoveryHistoryMessage = null,
            physicalRecoveryResult = null,
            physicalRecoveryFolderUri = null,
            physicalRecoveryIdentity = null,
            physicalRecoveryFailed = false,
            physicalRecoveryExportMessage = null) }
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    PhysicalRecoveryHistory.inspect(app.contentResolver, sources, app.cacheDir,
                        identity, ::current)
                }
                if (current()) _calibrationWorkspace.update { it.copy(physicalRecoveryHistory = report) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(
                    physicalRecoveryHistoryMessage = localizedContext.getString(R.string.cal_recovery_folder_failed)) }
            } finally {
                if (isCurrentAccountGeneration(generation)) _calibrationWorkspace.update {
                    it.copy(physicalRecoveryReading = false)
                }
            }
        }
    }

    fun exportPhysicalRecoveryHistory(report: PhysicalRecoveryHistory.Report) {
        if (!requirePremiumLicense() || !report.verified) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val sources = _calibrationWorkspace.value.physicalRecoveryHistoryUris.toList()
        fun current(): Boolean {
            val state = _calibrationWorkspace.value
            return canResumeExport(generation, owner) && hasPremiumLicense() &&
                _vehicle.value == profile && !state.physicalRecoveryReading &&
                state.physicalRecoveryHistory === report &&
                state.physicalRecoveryHistoryUris == sources
        }
        if (!current() || sources.size !in 2..PhysicalRecoveryHistory.MAX_SNAPSHOTS ||
            _calibrationWorkspace.value.physicalRecoveryExporting) return
        _calibrationWorkspace.update { it.copy(physicalRecoveryExporting = true,
            physicalRecoveryHistoryMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            var evidenceChanged = false
            suspend fun requireSourceUnchanged() {
                check(current())
                try {
                    val app = getApplication<Application>()
                    val fresh = PhysicalRecoveryHistory.inspect(app.contentResolver, sources,
                        app.cacheDir, report.identity, ::current)
                    PhysicalRecoveryHistory.requireSameVerifiedEvidence(report, fresh)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    evidenceChanged = true
                    throw error
                }
                check(current())
            }
            try {
                requireSourceUnchanged()
                val bytes = PhysicalRecoveryHistoryJson.encode(report).toByteArray(Charsets.UTF_8)
                val now = System.currentTimeMillis()
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_ECU_recovery_history_${now}.json", "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = { check(current()) },
                    verifyStaged = { input ->
                        PhysicalRecoveryEvidenceJson.requireExactJson(input, bytes)
                        requireSourceUnchanged()
                    }) { it.write(bytes) }
                _calibrationWorkspace.update { state ->
                    if (current()) state.copy(physicalRecoveryHistoryMessage =
                        localizedContext.getString(R.string.cal_recovery_export_success, path))
                    else state
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _calibrationWorkspace.update { state ->
                    if (!current()) state
                    else if (evidenceChanged) state.copy(physicalRecoveryHistory = null,
                        physicalRecoveryHistoryMessage = localizedContext.getString(R.string.recovery_source_changed))
                    else state.copy(physicalRecoveryHistoryMessage =
                        localizedContext.getString(R.string.cal_recovery_export_failed))
                }
            } finally {
                if (isCurrentAccountGeneration(generation)) _calibrationWorkspace.update {
                    it.copy(physicalRecoveryExporting = false)
                }
            }
        }
    }

    fun verifyEcuBackup(uri: Uri) {
        if (!requirePremiumLicense()) return
        if (_calibrationWorkspace.value.archiveVerification == ArchiveVerification.Reading) return
        val generation = accountSessionGeneration
        _calibrationWorkspace.update { it.copy(archiveVerification = ArchiveVerification.Reading) }
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val stream = requireNotNull(resolver.openInputStream(uri))
                    // The mobile importer keeps both reads in memory. The limit includes the manifest.
                    val manifest = stream.use {
                        EcuBackupArchive.import(
                            it, EcuBackupArchive.MAX_J2534_IMPORT_UNCOMPRESSED_BYTES
                        ).manifest
                    }
                    ArchiveVerification.Verified(manifest)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ArchiveVerification.Failed
            }
            if (generation == accountSessionGeneration) {
                _calibrationWorkspace.update { it.copy(archiveVerification = result) }
            }
        }
    }

    @Volatile private var calibrationFileImportGeneration = 0L

    fun importCalibrationFile(uri: Uri) {
        if (!requirePremiumLicense()) return
        if (_calibrationWorkspace.value.mapDirty) return
        val owner = authenticatedAccountUid ?: return
        val accountGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val importGeneration = ++calibrationFileImportGeneration
        fun current() = canResumeExport(accountGeneration, owner) &&
            _vehicle.value == profile && importGeneration == calibrationFileImportGeneration &&
            hasPremiumLicense()
        viewModelScope.launch(Dispatchers.IO) {
            var staged: File? = null
            try {
                if (!current()) return@launch
                val resolver = getApplication<Application>().contentResolver
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: uri.lastPathSegment ?: "calibration.bin"
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        check(current())
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 32 * 1024 * 1024) { "Fichier trop volumineux (limite locale : 32 Mio)." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: error("Impossible d'ouvrir le fichier sélectionné.")
                require(bytes.isNotEmpty()) { "Le fichier sélectionné est vide." }
                val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes)
                    .joinToString("") { "%02x".format(it) }
                val phz = if (displayName.endsWith(".phz", ignoreCase = true)) {
                    val context = currentCoroutineContext()
                    PcmHammerPackageInspection.inspect(bytes) { context.ensureActive(); check(current()) }
                } else null
                val inspection = if (phz != null) CalibrationFileInspection(
                    CalibrationFileFormat.ZIP_ARCHIVE, true, "PHZ v1",
                    phz.verifiedBytes, phz.images.size, emptyList(), "SHA-256", emptyList()
                ) else CalibrationFileInspector.inspect(displayName, bytes)
                val phzWarnings = phz?.let { packageReport ->
                    buildList {
                        add(localizedContext.getString(R.string.cal_phz_notice))
                        add(localizedContext.getString(R.string.cal_phz_counts,
                            packageReport.embeddedCount, packageReport.unresolvedReferences))
                        packageReport.declaredVin?.let { vin ->
                            if (vin != profile.vin.trim().uppercase(java.util.Locale.ROOT))
                                add(localizedContext.getString(R.string.cal_phz_vin_unmatched))
                        }
                        packageReport.images.take(20).forEach { image ->
                            val detail = listOfNotNull(image.moduleType, image.target,
                                image.osid?.let { "OSID $it" }, image.partNumber?.let { "PN $it" },
                                image.size?.let { "$it B" }).joinToString(" · ")
                            add(detail + " · " + localizedContext.getString(
                                if (image.embedded) R.string.cal_phz_embedded else R.string.cal_phz_reference))
                        }
                        if (packageReport.images.size > 20)
                            add(localizedContext.getString(R.string.cal_phz_more, packageReport.images.size - 20))
                    }
                }
                val storageDir = File(getApplication<Application>().filesDir, "calibrations")
                check(storageDir.exists() || storageDir.mkdirs()) { "Impossible de créer le dossier local des cartographies." }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "calibration.bin" }
                val storedFile = File.createTempFile("original_", "_$safeName", storageDir)
                staged = storedFile
                storedFile.writeBytes(bytes)
                // GM DPS utility opcodes/action bytes are not ECU maps and
                // must not appear in the calibration hex preview.
                val preview = if (inspection.maintenanceUtilityNotCalibration ||
                    inspection.gmDpsSchemaEvidence != null) ""
                    else bytes.take(64).joinToString(" ") { "%02X".format(it) }
                withContext(Dispatchers.Main) {
                    if (!current()) return@withContext
                    val previousState = _calibrationWorkspace.value
                    if (previousState.mapDirty) return@withContext
                previousState.importedFilePath?.let { previousPath ->
                    if (previousPath != storedFile.absolutePath) runCatching { File(previousPath).delete() }
                }
                previousState.activeFilePath?.takeIf { it != previousState.importedFilePath }?.let { activePath ->
                    if (activePath != storedFile.absolutePath) runCatching { File(activePath).delete() }
                }
                _calibrationWorkspace.value.comparisonFilePath?.let { comparisonPath ->
                    runCatching { File(comparisonPath).delete() }
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    importedFileName = displayName,
                    importedFileSize = bytes.size.toLong(),
                    importedFileSha256 = sha256,
                    importedFilePreview = preview,
                    importedFilePath = storedFile.absolutePath,
                    activeFilePath = storedFile.absolutePath,
                    mapDefinitions = emptyList(),
                    selectedMapId = null,
                    mapValues = emptyList(),
                    mapXAxisValues = emptyList(),
                    mapYAxisValues = emptyList(),
                    mapDefinitionsWarnings = emptyList(),
                    mapDirty = false,
                    mapError = null,
                    inspectionFormat = inspection.format.name,
                    inspectionSummary = if (phz != null) localizedContext.getString(R.string.cal_phz_summary)
                        else localizedInspectionSummary(inspection, displayName),
                    inspectionPayloadBytes = inspection.payloadBytes,
                    inspectionRecordCount = inspection.recordCount,
                    inspectionChecksumStatus = if (phz != null) localizedContext.getString(R.string.cal_phz_checksum)
                        else localizedInspectionChecksum(inspection),
                    inspectionAddressRanges = inspection.addressRanges.map { localizedContext.getString(R.string.cal_address_range, it.start.toString(16).uppercase(), it.endInclusive.toString(16).uppercase(), it.length) },
                    inspectionWarnings = phzWarnings ?: localizedInspectionWarnings(inspection),
                    comparisonFileName = null,
                    comparisonFilePath = null,
                    comparisonFileSize = null,
                    comparisonSummary = null,
                    comparisonChangedBytes = null,
                    comparisonAppendedBytes = null,
                    comparisonMissingBytes = null,
                    comparisonRanges = emptyList(),
                    comparisonIdentical = null,
                    partialWriteSummary = null,
                    partialWriteChangedBytes = null,
                    partialWriteSectorAddresses = emptyList(),
                    message = localizedContext.getString(R.string.msg_cal_file_imported)
                )
                    staged = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.msg_cal_file_import_failed))
                }
            } finally {
                staged?.let { runCatching { it.delete() } }
            }
        }
    }

    /** Imports a second raw BIN image and compares it byte-for-byte with the loaded reference. */
    fun importComparisonCalibrationFile(uri: Uri) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val accountGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val snapshot = _calibrationWorkspace.value
        val importGeneration = ++calibrationFileImportGeneration
        fun current() = canResumeExport(accountGeneration, owner) &&
            _vehicle.value == profile && importGeneration == calibrationFileImportGeneration &&
            hasPremiumLicense() && _calibrationWorkspace.value.importedFilePath == snapshot.importedFilePath &&
            _calibrationWorkspace.value.activeFilePath == snapshot.activeFilePath
        viewModelScope.launch(Dispatchers.IO) {
            var staged: File? = null
            try {
                if (!current()) return@launch
                require(snapshot.importedFilePath != null && snapshot.inspectionFormat == "RAW_BINARY") {
                    "Charge d'abord une image de référence BIN brute."
                }
                val resolver = getApplication<Application>().contentResolver
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?: uri.lastPathSegment ?: "modified.bin"
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        check(current())
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 32 * 1024 * 1024) { "Fichier trop volumineux (limite locale : 32 Mio)." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: error("Impossible d'ouvrir le second fichier.")
                require(bytes.isNotEmpty()) { "Le fichier sélectionné est vide." }
                val inspection = CalibrationFileInspector.inspect(displayName, bytes)
                require(inspection.format.name == "RAW_BINARY") {
                    "La comparaison octet par octet nécessite un second fichier BIN brut."
                }
                val reference = File(snapshot.activeFilePath ?: snapshot.importedFilePath)
                check(reference.isFile && reference.exists()) { "Le fichier BIN de référence est introuvable." }
                val referenceBytes = reference.readBytes()
                val comparison = CalibrationBinaryComparer.compare(referenceBytes, bytes)
                val storageDir = File(getApplication<Application>().filesDir, "calibrations")
                check(storageDir.exists() || storageDir.mkdirs()) { "Impossible de créer le dossier local des cartographies." }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "modified.bin" }
                val storedFile = File.createTempFile("comparison_", "_$safeName", storageDir)
                staged = storedFile
                storedFile.writeBytes(bytes)
                val summary = when {
                    comparison.identical -> localizedContext.getString(R.string.cal_comparison_identical)
                    comparison.referenceSize != comparison.modifiedSize -> localizedContext.getString(
                        R.string.cal_comparison_size_diff, comparison.comparedBytes
                    )
                    else -> localizedContext.getString(
                        R.string.cal_comparison_different_ranges,
                        comparison.changedBytes,
                        comparison.changedRanges.size + comparison.omittedRangeCount
                    )
                }
                val ranges = comparison.changedRanges.take(25).map {
                    localizedContext.getString(
                        R.string.cal_comparison_range,
                        it.startOffset.toString(16).uppercase().padStart(8, '0'),
                        it.endOffsetInclusive.toString(16).uppercase().padStart(8, '0'),
                        it.changedBytes
                    )
                } + if (comparison.omittedRangeCount > 0) listOf(
                    localizedContext.getString(R.string.cal_comparison_more_ranges, comparison.omittedRangeCount)
                ) else emptyList()
                withContext(Dispatchers.Main) {
                    if (!current()) return@withContext
                    val previous = _calibrationWorkspace.value
                    _calibrationWorkspace.value = previous.copy(
                    comparisonFileName = displayName,
                    comparisonFilePath = storedFile.absolutePath,
                    comparisonFileSize = bytes.size.toLong(),
                    comparisonSummary = summary,
                    comparisonChangedBytes = comparison.changedBytes,
                    comparisonAppendedBytes = comparison.appendedBytes,
                    comparisonMissingBytes = comparison.missingBytes,
                    comparisonRanges = ranges,
                    comparisonIdentical = comparison.identical,
                    partialWriteSummary = null,
                    partialWriteChangedBytes = null,
                    partialWriteSectorAddresses = emptyList(),
                    message = localizedContext.getString(R.string.msg_cal_comparison_complete)
                )
                    staged = null
                    previous.comparisonFilePath?.let { previousPath ->
                        if (previousPath != storedFile.absolutePath) runCatching { File(previousPath).delete() }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.msg_cal_comparison_failed))
                }
            } finally {
                staged?.let { runCatching { it.delete() } }
            }
        }
    }

    /**
     * Calculates a read-only preview of physical erase-sector impact.
     * Geometry is user supplied and remains UNVERIFIED, even when the calculation succeeds.
     */
    fun previewPartialCalibrationWrite(
        regionStartAddress: Long,
        eraseBlockBytes: Int,
        programBlockBytes: Int
    ) {
        if (!requirePremiumLicense()) return
        val ownerGeneration = accountSessionGeneration
        viewModelScope.launch(Dispatchers.IO) {
            val snapshot = _calibrationWorkspace.value
            try {
                require(snapshot.inspectionFormat == "RAW_BINARY" &&
                    snapshot.comparisonFilePath != null) { "Two raw BIN files are required." }
                val original = File(
                    snapshot.activeFilePath ?: snapshot.importedFilePath
                    ?: error("No original image is available.")
                )
                val modified = File(snapshot.comparisonFilePath)
                require(original.isFile && modified.isFile &&
                    original.length() in 1..(32L * 1024 * 1024) &&
                    modified.length() in 1..(32L * 1024 * 1024)
                ) { "Unsupported or missing ECU image." }
                val originalBytes = original.readBytes()
                val modifiedBytes = modified.readBytes()
                val plan = EcuPartialWritePlanner.preview(
                    EcuPartialWritePlanner.Layout(
                        regionStartAddress = regionStartAddress,
                        regionSize = originalBytes.size.toLong(),
                        eraseBlockBytes = eraseBlockBytes,
                        programBlockBytes = programBlockBytes,
                        mapVerifiedForTargetEcu = false
                    ),
                    originalBytes,
                    modifiedBytes
                )
                if (!isCurrentAccountGeneration(ownerGeneration)) return@launch
                if (_calibrationWorkspace.value.comparisonFilePath != snapshot.comparisonFilePath ||
                    _calibrationWorkspace.value.importedFilePath != snapshot.importedFilePath
                ) return@launch
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    partialWriteSummary = localizedContext.getString(
                        R.string.cal_expert_patch_summary,
                        plan.changedBytes,
                        plan.affectedSectors.size
                    ),
                    partialWriteChangedBytes = plan.changedBytes,
                    partialWriteSectorAddresses = plan.affectedSectors.take(16).map {
                        "0x" + it.absoluteAddress.toString(16).uppercase()
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!isCurrentAccountGeneration(ownerGeneration)) return@launch
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    partialWriteSummary = getApplication<Application>()
                        .getString(R.string.cal_expert_patch_invalid),
                    partialWriteChangedBytes = null,
                    partialWriteSectorAddresses = emptyList()
                )
            }
        }
    }

    fun exportCalibrationDefinitionTemplate(fileName: String) {
        if (!requirePremiumLicense()) return
        val exportGeneration = accountSessionGeneration
        viewModelScope.launch {
            try {
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), fileName, "text/tab-separated-values",
                    category = CamaroDiagExportStorage.Category.CALIBRATIONS, beforePublish = { check(isCurrentAccountGeneration(exportGeneration) && hasPremiumLicense()) }
                ) { it.write(CalibrationTableCodec.template.toByteArray(Charsets.UTF_8)) }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    message = localizedContext.getString(R.string.msg_cal_template_exported) + "\n" + savedPath
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    mapError = localizedContext.getString(R.string.msg_cal_template_export_failed)
                )
            }
        }
    }

    /** Imports a semicolon-separated table-definition file supplied for the exact calibration image. */
    fun importCalibrationDefinitions(uri: Uri) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val current = _calibrationWorkspace.value
        fun stillCurrent() = canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && fileGeneration == calibrationFileImportGeneration
        if (current.mapDirty) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                check(stillCurrent())
                require(current.importedFilePath != null && current.inspectionFormat == "RAW_BINARY") {
                    "Importe d'abord une image BIN brute."
                }
                val resolver = getApplication<Application>().contentResolver
                val text = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val result = StringBuilder()
                    val buffer = CharArray(4096)
                    var total = 0
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        check(stillCurrent())
                        val count = reader.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 1024 * 1024) { "Le fichier de définitions dépasse 1 Mio." }
                        result.append(buffer, 0, count)
                    }
                    result.toString()
                } ?: error("Impossible d'ouvrir le fichier de définitions.")
                val parsed = CalibrationTableCodec.parseDefinitions(text)
                val metadata = parsed.metadata
                    ?: error("Métadonnées obligatoires absentes : VIN, CAL ID, CVN, OS, matériel et SHA-256 source requis.")
                val workingFile = File(current.activeFilePath ?: current.importedFilePath!!)
                check(workingFile.isFile && workingFile.exists()) { "L'image BIN active est introuvable." }
                val binary = workingFile.readBytes()
                val validationIssues = CalibrationTableCodec.validateMetadataForImage(
                    metadata = metadata,
                    selectedVin = profile.vin,
                    ecuVin = current.ecuVinResponse,
                    binary = binary,
                    ecuCalibrationIds = current.calibrationIdResponse.lineSequence().toList(),
                    ecuCvns = current.cvnResponse.lineSequence().toList()
                )
                require(validationIssues.isEmpty()) {
                    "Définitions refusées : " + validationIssues.joinToString(" ")
                }
                val first = parsed.definitions.first()
                val decoded = CalibrationTableCodec.decode(binary, first)
                val next = current.copy(
                    mapDefinitions = parsed.definitions,
                    selectedMapId = first.id,
                    mapValues = decoded.values.map { row -> row.map(CalibrationTableCodec::formatEngineeringValue) },
                    mapXAxisValues = decoded.xAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapYAxisValues = decoded.yAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapDefinitionsWarnings = parsed.warnings.map { warning ->
                        when {
                            warning.startsWith("Métadonnées de calibration absentes") ->
                                localizedContext.getString(R.string.cal_warning_metadata_missing)
                            warning.startsWith("OS et référence matérielle saisis") ->
                                localizedContext.getString(R.string.cal_warning_os_hardware_metadata)
                            warning.startsWith("Des zones de tables ou d'axes") ->
                                localizedContext.getString(R.string.cal_warning_overlapping_regions)
                            else -> localizedContext.getString(R.string.cal_warning_import_review)
                        }
                    } + localizedContext.getString(R.string.cal_warning_os_hardware_not_read),
                    mapDirty = false,
                    mapError = null,
                    message = localizedContext.getString(R.string.msg_cal_definitions_loaded, parsed.definitions.size)
                )
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, next)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, current.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_definitions_import_failed),
                        message = localizedContext.getString(R.string.msg_cal_definitions_import_failed)
                    ))
                }
            }
        }
    }

    fun selectCalibrationMap(mapId: String) = loadCalibrationMap(mapId, discardEdits = false)

    private fun loadCalibrationMap(mapId: String, discardEdits: Boolean) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val current = _calibrationWorkspace.value
        fun stillCurrent() = canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && fileGeneration == calibrationFileImportGeneration
        if (current.mapDirty && (!discardEdits || mapId != current.selectedMapId)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
            check(stillCurrent())
            val definition = current.mapDefinitions.firstOrNull { it.id == mapId }
                ?: error("Définition de table introuvable.")
            val path = current.activeFilePath ?: current.importedFilePath
                ?: error("Aucun fichier BIN chargé.")
            val file = File(path)
            check(file.isFile && file.exists()) { "Le fichier BIN actif est introuvable." }
            val decoded = CalibrationTableCodec.decode(file.readBytes(), definition)
            val next = current.copy(
                selectedMapId = mapId,
                mapValues = decoded.values.map { row -> row.map(CalibrationTableCodec::formatEngineeringValue) },
                mapXAxisValues = decoded.xAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                mapYAxisValues = decoded.yAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                mapDirty = false,
                mapError = null
            )
            withContext(Dispatchers.Main) {
                if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, next)
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, current.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_map_read_failed)
                    ))
                }
            }
        }
    }

    fun updateCalibrationCell(row: Int, column: Int, value: String) {
        if (!requirePremiumLicense()) return
        val current = _calibrationWorkspace.value
        if (row !in current.mapValues.indices || column !in current.mapValues[row].indices) return
        val updated = current.mapValues.mapIndexed { rowIndex, cells ->
            if (rowIndex != row) cells else cells.mapIndexed { columnIndex, old ->
                if (columnIndex == column) value else old
            }
        }
        _calibrationWorkspace.value = current.copy(mapValues = updated, mapDirty = true, mapError = null)
    }

    fun discardCalibrationTableChanges() {
        _calibrationWorkspace.value.selectedMapId?.let { loadCalibrationMap(it, discardEdits = true) }
    }

    /** Saves edited cells to a new local BIN image. No ECU programming command is sent. */
    fun applyCalibrationTableEdits() {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val current = _calibrationWorkspace.value
        fun stillCurrent() = canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && fileGeneration == calibrationFileImportGeneration
        if (!current.mapDirty) return
        viewModelScope.launch(Dispatchers.IO) {
            var createdFile: File? = null
            try {
                check(stillCurrent())
                val mapId = current.selectedMapId ?: error("Aucune table sélectionnée.")
                val definition = current.mapDefinitions.firstOrNull { it.id == mapId }
                    ?: error("Définition de table introuvable.")
                val activePath = current.activeFilePath ?: current.importedFilePath
                    ?: error("Aucun fichier BIN chargé.")
                val source = File(activePath)
                check(source.isFile && source.exists()) { "Fichier BIN actif introuvable." }
                val editedValues = current.mapValues.mapIndexed { row, cells ->
                    cells.mapIndexed { column, value ->
                        value.replace(',', '.').toDoubleOrNull()
                            ?: error("Valeur non numérique à la cellule ligne ${row + 1}, colonne ${column + 1}.")
                    }
                }
                val modifiedBytes = CalibrationTableCodec.applyEdits(source.readBytes(), definition, editedValues)
                val directory = File(getApplication<Application>().filesDir, "calibrations")
                check(directory.exists() || directory.mkdirs()) { "Impossible de créer le dossier de cartographies." }
                val name = current.importedFileName.orEmpty().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "calibration.bin" }
                createdFile = File.createTempFile("edited_", "_${name.take(100)}", directory)
                createdFile!!.writeBytes(modifiedBytes)
                val hash = MessageDigest.getInstance("SHA-256").digest(modifiedBytes)
                    .joinToString("") { "%02x".format(it) }
                val inspection = CalibrationFileInspector.inspect(current.importedFileName ?: "calibration.bin", modifiedBytes)
                val decoded = CalibrationTableCodec.decode(modifiedBytes, definition)
                val next = current.copy(
                    activeFilePath = createdFile!!.absolutePath,
                    importedFileSize = modifiedBytes.size.toLong(),
                    importedFileSha256 = hash,
                    importedFilePreview = modifiedBytes.take(64).joinToString(" ") { "%02X".format(it) },
                    inspectionSummary = localizedInspectionSummary(inspection, current.importedFileName ?: "calibration.bin"),
                    inspectionPayloadBytes = inspection.payloadBytes,
                    inspectionRecordCount = inspection.recordCount,
                    inspectionChecksumStatus = localizedInspectionChecksum(inspection),
                    inspectionAddressRanges = inspection.addressRanges.map {
                        localizedContext.getString(R.string.cal_address_range, it.start.toString(16).uppercase(), it.endInclusive.toString(16).uppercase(), it.length)
                    },
                    inspectionWarnings = localizedInspectionWarnings(inspection),
                    mapValues = decoded.values.map { row -> row.map(CalibrationTableCodec::formatEngineeringValue) },
                    mapXAxisValues = decoded.xAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapYAxisValues = decoded.yAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapDirty = false,
                    mapError = null,
                    message = localizedContext.getString(R.string.msg_cal_table_saved)
                )
                withContext(Dispatchers.Main) {
                    if (stillCurrent() && _calibrationWorkspace.compareAndSet(current, next)) {
                        createdFile = null
                        if (activePath != current.importedFilePath) runCatching { source.delete() }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, current.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_table_edit_failed),
                        message = localizedContext.getString(R.string.msg_cal_table_edit_failed)
                    ))
                }
            } finally {
                createdFile?.let { runCatching { it.delete() } }
            }
        }
    }

    fun clearCalibrationFile() {
        calibrationFileImportGeneration++
        _calibrationWorkspace.value.importedFilePath?.let { path -> runCatching { File(path).delete() } }
        _calibrationWorkspace.value.activeFilePath?.takeIf { it != _calibrationWorkspace.value.importedFilePath }?.let { path ->
            runCatching { File(path).delete() }
        }
        _calibrationWorkspace.value.comparisonFilePath?.let { path -> runCatching { File(path).delete() } }
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            importedFileName = null,
            importedFileSize = null,
            importedFileSha256 = null,
            importedFilePreview = null,
            importedFilePath = null,
            activeFilePath = null,
            mapDefinitions = emptyList(),
            selectedMapId = null,
            mapValues = emptyList(),
            mapXAxisValues = emptyList(),
            mapYAxisValues = emptyList(),
            mapDefinitionsWarnings = emptyList(),
            mapDirty = false,
            mapError = null,
            inspectionFormat = null,
            inspectionSummary = null,
            inspectionPayloadBytes = null,
            inspectionRecordCount = null,
            inspectionChecksumStatus = null,
            inspectionAddressRanges = emptyList(),
            inspectionWarnings = emptyList(),
            comparisonFileName = null,
            comparisonFilePath = null,
            comparisonFileSize = null,
            comparisonSummary = null,
            comparisonChangedBytes = null,
            comparisonAppendedBytes = null,
            comparisonMissingBytes = null,
            comparisonRanges = emptyList(),
            comparisonIdentical = null,
            partialWriteSummary = null,
            partialWriteChangedBytes = null,
            partialWriteSectorAddresses = emptyList(),
            message = ""
        )
    }

    /** Exports the selected local calibration file through Android's Storage Access Framework. */
    fun exportExternalDumpPair(
        method: EcuBenchExpertPlan.AccessMethod,
        region: EcuBenchExpertPlan.MemoryRegion,
        startAddress: Long,
        originalPath: String,
        comparisonPath: String
    ) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val snapshot = _calibrationWorkspace.value
        fun current() = canResumeExport(generation, owner) &&
            _vehicle.value == profile && hasPremiumLicense() &&
            _calibrationWorkspace.value.importedFilePath == originalPath &&
            _calibrationWorkspace.value.activeFilePath == originalPath &&
            _calibrationWorkspace.value.comparisonFilePath == comparisonPath &&
            _calibrationWorkspace.value.comparisonIdentical == true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                require(snapshot.inspectionFormat == "RAW_BINARY")
                val original = File(originalPath)
                val repeated = File(comparisonPath)
                require(original.isFile && repeated.isFile && original.canonicalFile != repeated.canonicalFile)
                val length = original.length()
                require(length in 1L..EcuExternalDumpPair.MAX_DUMP_BYTES.toLong() &&
                    repeated.length() == length)
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_ECU_import_${method.name}_${System.currentTimeMillis()}.zip",
                    "application/zip", category = CamaroDiagExportStorage.Category.ECU_BACKUPS, beforePublish = { check(current()) }
                ) { output ->
                    original.inputStream().use { first ->
                        repeated.inputStream().use { second ->
                            EcuExternalDumpPair.export(output, first, second, method, region,
                                startAddress, length.toInt(),
                                controllerLabel = profile.engine.ecmType + " / " + method.name)
                        }
                    }
                }
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.export_folder_success) + "\n" + savedPath)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.export_folder_failed))
                }
            }
        }
    }

    fun exportCalibrationFile(fileName: String) {
        if (!requirePremiumLicense()) return
        if (_calibrationWorkspace.value.mapDirty) return
        val owner = authenticatedAccountUid ?: return
        val exportGeneration = accountSessionGeneration
        val profile = _vehicle.value
        fun current() = canResumeExport(exportGeneration, owner) &&
            _vehicle.value == profile && hasPremiumLicense()
        val workspace = _calibrationWorkspace.value
        val selectedPath = workspace.activeFilePath ?: workspace.importedFilePath
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                val sourcePath = selectedPath ?: error("Aucun fichier de calibration n'est chargé.")
                val source = File(sourcePath)
                check(source.isFile && source.exists()) { "Le fichier local de calibration est introuvable." }
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), fileName, "application/octet-stream",
                    category = CamaroDiagExportStorage.Category.CALIBRATIONS, beforePublish = { check(current()) }
                ) { target -> source.inputStream().use { it.copyTo(target) } }
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.msg_cal_file_exported) + "\n" + savedPath)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.msg_cal_file_export_failed))
                }
            }
        }
    }

    private fun markAdapterDisconnected() {
        // Capture the active state *before* Stop can complete asynchronously.
        // Otherwise a partially archived monitor session could be exported as complete.
        val wasCapturing = canMonitorJob != null || _liveCanMonitorState.value.isCapturing
        stopCanMonitor()
        // Keep RX/TX history and the raw archive across adapter disconnects;
        // explicit vehicle/VIN changes still clear both to prevent data mixing.
        _liveCanMonitorState.value = _liveCanMonitorState.value.copy(
            isCapturing = false,
            isSendingRequest = false,
            rawArchiveFailed = CanConsoleExportPolicy.archiveFailedAfterDisconnect(
                _liveCanMonitorState.value.rawArchiveFailed, wasCapturing
            )
        )
        _adapter.value = AdapterCapabilities()
        _modules.value = CamaroUdsProtocol.buildTopology(_vehicle.value, _adapter.value)
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isJ2534BridgeConnecting = false,
            isJ2534BridgeConnected = false,
            isJ2534MemoryReadAvailable = false
        )
        clearVehicleEvidence(preserveCanConsole = true)
        _isObdScanning.value = false
    }

    @Volatile private var connectionAttemptGeneration: Long = 0L
    private val _connectionGeneration = MutableStateFlow(0L)
    private var pendingUsbPermissionRetry: UsbPermissionReconnectPolicy.Pending? = null
    val connectionGeneration: StateFlow<Long> = _connectionGeneration.asStateFlow()

    /** Shared revision for all physical/simulated adapter transitions.
     * A consent dialog from an older revision can never authorize a write.
     */
    private fun nextConnectionGeneration(): Long {
        if(_obdScanReport.value?.nativeUsbEvidence!=null) {
            _obdScanReport.value=null
            _obdScanMessage.value=null
        }
        resetLiveAndDtcEvidence()
        invalidateEnhancedUdsReads()
        val next = ++connectionAttemptGeneration
        calibrationIdentityGeneration++
        calibrationIdentityJob?.cancel()
        gmlanIdentityGeneration++
        gmlanIdentityJob?.cancel()
        memoryCaptureGeneration++
        memoryCaptureJob?.cancel()
        // Clear generic Mode 09 fields at the same revision boundary as
        // attributed evidence, before asynchronous disconnect/reconnect work.
        // Otherwise an export begun during the transition can copy old IDs
        // under the new connection generation.
        _calibrationWorkspace.update { it.copy(fuelIdentityCurrent = null, isReading = false, isJ2534MemoryCapturing = false,
            gmlanIdentity = null, flexFuelVatRead = null, flexFuelVatReadFailed = false, isGmlanReading = false, gmlanIdentityFailed = false,
            fuelOsIdentityCurrent = null, ecuVinResponse = "", physicalEcmVinMode09Matched = false, ecuIdentityFromSimulation = false,
            vinComparison = null, vinModelYear = null, ecuNameResponse = "",
            respondingEcuAddresses = emptyList(), calibrationIdResponse = "", cvnResponse = "") }
        pendingUsbPermissionRetry = null
        _connectionGeneration.value = next
        return next
    }
    @Volatile private var connectionAttemptJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            admissionChanged(value)
        }
    private var bluetoothDiscoveryJob: Job? = null

    private fun connectWithResult(
        connect: suspend () -> Result<AdapterCapabilities>,
        fallbackMessage: String,
        transport: String,
        endpoint: String,
        discoveryOnly: Boolean = false
    ) {
        val nativeCleanup = nativeFunctionalCleanup
        nativeCleanup?.cancel()
        val attempt = nextConnectionGeneration()
        pendingUsbPermissionRetry = UsbPermissionReconnectPolicy.forSelection(
            transport, endpoint, attempt
        )
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        val previousDiscovery = bluetoothDiscoveryJob
        previousDiscovery?.cancel()
        previousAttempt?.cancel()
        connectionAttemptJob = viewModelScope.launch {
            beginBusyOperation()
            try {
                // Stop any previously requested BLE scan before opening the socket.
                previousDiscovery?.join()
                nativeCleanup?.join()
                // A cancelled transport handshake may still be closing its
                // socket. Wait for that cleanup before opening the replacement.
                previousAttempt?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                _connectionMessage.value = null
                val activeMonitor = canMonitorJob
                val activeRequest = detachCanRequest()
                markAdapterDisconnected()
                val detachedMonitor = detachedCanMonitorJob
                val detachedRequest = detachedCanRequestJob
                activeMonitor?.join()
                activeRequest?.join()
                detachedMonitor?.join()
                detachedRequest?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                val logCanHandshake = !discoveryOnly && transport.uppercase(java.util.Locale.ROOT) in
                    setOf("BLUETOOTH", "BLE", "USB", "WIFI")
                if (logCanHandshake) appendCanConsoleSystemEvent("Adapter connection: $transport")
                connect()
                    .onSuccess { capabilities ->
                        if (attempt == connectionAttemptGeneration) {
                            pendingUsbPermissionRetry = null
                            _adapter.value = capabilities
                            if (logCanHandshake) {
                                // Adapter acknowledgments and negotiated capability evidence
                                // are SYSTEM records, never vehicle RX or proof of raw CAN.
                                capabilities.rawProbeLog.forEach { line ->
                                    appendCanConsoleSystemEvent(line.take(2048))
                                }
                                val monitorProfiles = availableMonitorCanProfiles().sorted()
                                appendCanConsoleSystemEvent(
                                    "CAN monitor profiles: ${monitorProfiles.joinToString(", ").ifBlank { "none" }} (candidates only; streaming not verified); " +
                                        "CAN headers: ${capabilities.supportsCanHeaders}; " +
                                        "ELM protocol: ${capabilities.reportedElmProtocol ?: "unknown"}",
                                    succeeded = monitorProfiles.isNotEmpty()
                                )
                            }
                            if (!discoveryOnly) {
                                // A new explicitly selected connection begins
                                // a new read-only live session, even after
                                // account change or previous link loss.
                                _isStreamingLive.value = obdManager.isStandardObdReadAvailable()
                                rememberConnectionProfile(transport, capabilities, endpoint)
                                refreshTopologyAndDefaults(runInitialScans = true)
                            }
                        }
                    }
                    .onFailure { error ->
                        if (attempt == connectionAttemptGeneration) {
                            val permissionRequired = AdapterConnectionFailurePolicy.classify(error) ==
                                AdapterConnectionFailurePolicy.Kind.USB_PERMISSION_REQUIRED
                            if (!permissionRequired) pendingUsbPermissionRetry = null
                            if (logCanHandshake) appendCanConsoleSystemEvent(
                                "Adapter connection: ${AdapterConnectionFailurePolicy.classify(error).name}", succeeded = false)
                            _connectionMessage.value = if (permissionRequired) {
                                localizedContext.getString(R.string.msg_usb_permission_pending)
                            } else fallbackMessage
                        }
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (attempt == connectionAttemptGeneration) {
                    pendingUsbPermissionRetry = null
                    _connectionMessage.value = fallbackMessage
                }
            } finally {
                if (attempt == connectionAttemptGeneration) {
                    connectionAttemptJob = null
                }
                endBusyOperation()
            }
        }
    }

    /** USB discovery does not require Bluetooth or location permissions. */
    fun refreshUsbDevices() {
        viewModelScope.launch {
            try {
                _usbDevices.value = obdManager.getUsbDevices()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _connectionMessage.value = localizedContext.getString(R.string.msg_refresh_adapters_failed)
            }
        }
    }

    fun refreshPairedDevices() {
        if (bluetoothDiscoveryJob?.isActive == true || connectionAttemptJob?.isActive == true) return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        fun current() = account == accountSessionGeneration && connection == connectionAttemptGeneration
        // Use LAZY so the handle is installed before a fast completion.
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val paired = withContext(Dispatchers.IO) { obdManager.getPairedDevices() }
                val usb = withContext(Dispatchers.IO) { obdManager.getUsbDevices() }
                if (!current()) return@launch
                _pairedDevices.value = paired
                _usbDevices.value = usb
                val nearbyBle = obdManager.scanNearbyBleDevices()
                if (!current()) return@launch
                _pairedDevices.value = (paired + nearbyBle)
                    .distinctBy { it.second }
                    .sortedByDescending {
                        it.first.contains("OBD", true) ||
                            it.first.contains("ELM", true) ||
                            it.first.contains("vLinker", true)
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _connectionMessage.value =
                    localizedContext.getString(R.string.msg_refresh_adapters_failed)
            }
        }
        bluetoothDiscoveryJob = job
        job.start()
    }

    fun connectWifi(host: String, port: Int) {
        val endpoint = try {
            AdapterEndpointPreflight.wifi(host, port)
        } catch (_: IllegalArgumentException) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_wifi_connection_failed)
            return
        }
        connectWithResult(
            connect = { obdManager.connectWifi(endpoint.host, endpoint.port) },
            fallbackMessage = localizedContext.getString(R.string.msg_wifi_connection_failed),
            transport = "wifi",
            endpoint = "${endpoint.host}:${endpoint.port}"
        )
    }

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

    fun discoverCamaroDiagConnector(deviceLabel: String, binary: Boolean = false) {
        val id = com.camarodiag.gen5.data.obd.CamaroDiagConnectorDiscovery.deviceIdFromLabel(deviceLabel)
        if (id == null || !com.camarodiag.gen5.data.obd.CamaroDiagConnectorDiscovery
                .allowsDedicatedUsbDiscovery(id, _usbDevices.value)) {
            // Reject a mismatched/stale UI entry without switching away from
            // an active OBD/J2534 adapter. Manager rechecks the live USB list.
            _connectionMessage.value = localizedContext.getString(R.string.msg_usb_identifier_unavailable)
            return
        }
        connectWithResult(
            connect = { obdManager.discoverCamaroDiagConnector(id, binary) },
            fallbackMessage = localizedContext.getString(R.string.msg_usb_connection_failed),
            transport = if (binary) "connector_usb_binary" else "connector_usb",
            endpoint = deviceLabel,
            discoveryOnly = true
        )
    }

    /** CDJ/1 physical acquisition is not implemented in the connector
     * firmware. Do not switch transports or produce a placeholder backup.
     */
    @Suppress("UNUSED_PARAMETER")
    fun captureConnectorCheckpoint(deviceLabel: String) {
        _connectionMessage.value = localizedContext.getString(R.string.status_not_verified)
    }

    fun connectUsb(deviceLabel: String) {
        val enumerated = _usbDevices.value
        if (deviceLabel !in enumerated) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_usb_identifier_unavailable)
            return
        }
        if (com.camarodiag.gen5.data.obd.CamaroDiagConnectorDiscovery.isLegacyKklUsbLabel(deviceLabel)) {
            _connectionMessage.value = localizedContext.getString(R.string.status_not_verified)
            return
        }
        if (deviceLabel.contains("CamaroDiagConnectors", ignoreCase = true)) {
            discoverCamaroDiagConnector(deviceLabel)
            return
        }
        val id = com.camarodiag.gen5.data.obd.CamaroDiagConnectorDiscovery.deviceIdFromLabel(deviceLabel)
        if (id == null) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_usb_identifier_unavailable)
            return
        }
        val baudRate = if (deviceLabel.contains("OBDLink", true)) 115200 else 38400
        connectWithResult(
            connect = { obdManager.connectUsb(id, baudRate) },
            fallbackMessage = localizedContext.getString(R.string.msg_usb_connection_failed),
            transport = "usb",
            endpoint = deviceLabel
        )
    }

    fun selectSimulatedAdapter(preset: String) {
        val attempt = nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        previousAttempt?.cancel()
        connectionAttemptJob = viewModelScope.launch {
            beginBusyOperation()
            try {
                // Do not activate the simulator while a cancelled physical
                // handshake is still closing its transport.
                previousAttempt?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                val activeMonitor = canMonitorJob
                val activeRequest = detachCanRequest()
                markAdapterDisconnected()
                val detachedMonitor = detachedCanMonitorJob
                val detachedRequest = detachedCanRequestJob
                activeMonitor?.join()
                activeRequest?.join()
                detachedMonitor?.join()
                detachedRequest?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                    ecuIdentityFromSimulation = false,
                    calibrationIdResponse = "",
                    cvnResponse = ""
                )
                val caps = obdManager.activateSimulatedAdapter(preset)
                if (attempt != connectionAttemptGeneration) return@launch
                _adapter.value = caps
                _isStreamingLive.value = true
                _connectionMessage.value = null
                refreshTopologyAndDefaults()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (attempt == connectionAttemptGeneration) {
                    _connectionMessage.value = localizedContext.getString(R.string.msg_simulation_activation_failed)
                }
            } finally {
                if (attempt == connectionAttemptGeneration) {
                    connectionAttemptJob = null
                }
                endBusyOperation()
            }
        }
    }

    fun connectRealBluetooth(macAddress: String) {
        val selectedAddress = try {
            AdapterEndpointPreflight.bluetoothMac(macAddress)
        } catch (_: IllegalArgumentException) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_bluetooth_connection_failed)
            return
        }
        val selectedName = _pairedDevices.value.firstOrNull {
            it.second.equals(selectedAddress, ignoreCase = true)
        }?.first.orEmpty()
        // An OBDLink CX may support standard OBD over its BLE UART even when
        // GM enhanced services are unavailable. Let the physical BLE probe
        // determine capabilities instead of refusing the adapter by product name.
        connectWithResult(
            connect = { obdManager.connectAndProbe(selectedAddress) },
            fallbackMessage = localizedContext.getString(R.string.msg_bluetooth_connection_failed),
            transport = "bluetooth",
            endpoint = "$selectedName ($selectedAddress)"
        )
    }

    fun toggleLiveStream() {
        _isStreamingLive.value = !_isStreamingLive.value
    }

    /** Records actual live OBD samples; demo values are deliberately excluded. */
    fun toggleLiveRecording() {
        if (!requirePremiumLicense()) return
        if (_liveRecordingState.value.isRecording) {
            stopLiveRecording()
            return
        }
        if (!obdManager.isStandardObdReadAvailable()) {
            _liveRecordingState.value = _liveRecordingState.value.copy(
                message = localizedContext.getString(if (obdManager.isJ2534BridgeConnected()) R.string.msg_live_recording_j2534_block else R.string.msg_live_recording_unavailable)
            )
            return
        }
        recordedLiveSamples.clear()
        recordingObservedVin = _observedStandardVin.value
        recordingEvidenceGeneration = liveEvidenceGeneration
        _isStreamingLive.value = true
        val now = System.currentTimeMillis()
        _liveRecordingState.value = LiveRecordingState(
            isRecording = true,
            sampleCount = 0,
            startedAtMillis = now,
            message = localizedContext.getString(R.string.msg_live_recording_real_started)
        )
    }

    fun stopLiveRecording() {
        if (!_liveRecordingState.value.isRecording) return
        _liveRecordingState.value = _liveRecordingState.value.copy(
            isRecording = false,
            stoppedAtMillis = System.currentTimeMillis(),
            message = localizedContext.getString(R.string.msg_live_recording_stopped_count, recordedLiveSamples.size)
        )
    }

    fun exportLiveRecording(fileName: String) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val exportGeneration = accountSessionGeneration
        val profile = _vehicle.value
        fun current() = canResumeExport(exportGeneration, owner) &&
            _vehicle.value == profile && hasPremiumLicense()
        viewModelScope.launch {
            try {
                if (!current()) return@launch
                if (_liveRecordingState.value.isRecording) stopLiveRecording()
                val snapshot = recordedLiveSamples.toList()
                check(snapshot.isNotEmpty()) { "Aucune donnée enregistrée à exporter." }
                val observed = recordingObservedVin
                val v = profile
                val matched = observed != null && VehicleVinMatcher.admitsCamaroSpecificRead(v.vin, observed)
                val csv = LiveTelemetryCsv.encode(
                    samples = snapshot,
                    vin = observed.orEmpty(),
                    vehicleLabel = if (matched) "${v.modelYear} Camaro ${v.engine.rpo} • ${v.generation.label} • ${v.transmission.name}"
                        else localizedContext.getString(R.string.live_recording_observed_vehicle)
                )
                val savedPath = CamaroDiagExportStorage.write(getApplication<Application>(), fileName, "text/csv",
                    category = CamaroDiagExportStorage.Category.TELEMETRY, beforePublish = { check(current()) }
                ) { it.write(csv.toByteArray(Charsets.UTF_8)) }
                if (current()) _liveRecordingState.update {
                    it.copy(message = localizedContext.getString(R.string.msg_live_csv_exported, snapshot.size) + "\n" + savedPath)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _liveRecordingState.update {
                    it.copy(message = localizedContext.getString(R.string.msg_live_csv_export_failed))
                }
            }
        }
    }

    private fun captureLiveTelemetrySample(values: List<LivePidValue>) {
        if (!_liveRecordingState.value.isRecording) return
        if (!obdManager.isStandardObdReadAvailable()) {
            stopLiveRecording()
            _liveRecordingState.value = _liveRecordingState.value.copy(
                message = localizedContext.getString(R.string.msg_live_recording_channel_lost)
            )
            return
        }
        // The identity may arrive asynchronously just before the first sample.
        // Once samples exist, never relabel them with a later VIN.
        if (recordingObservedVin == null && recordedLiveSamples.isEmpty())
            recordingObservedVin = _observedStandardVin.value
        if (recordingEvidenceGeneration != liveEvidenceGeneration || _observedStandardVin.value != recordingObservedVin) {
            stopLiveRecording()
            _liveRecordingState.update { it.copy(message = localizedContext.getString(R.string.live_recording_identity_changed)) }
            return
        }
        if (values.isEmpty()) return
        if (recordedLiveSamples.size >= maxLiveRecordingSamples) {
            _liveRecordingState.value = _liveRecordingState.value.copy(
                isRecording = false,
                stoppedAtMillis = System.currentTimeMillis(),
                sampleCount = recordedLiveSamples.size,
                message = localizedContext.getString(R.string.msg_live_recording_max_samples, maxLiveRecordingSamples)
            )
            return
        }
        val snapshot = values.map { pid ->
            RecordedLivePid(
                id = pid.id,
                label = pid.labelEn,
                value = pid.metricValue,
                unit = pid.metricUnit
            )
        }
        recordedLiveSamples += RecordedLiveSample(System.currentTimeMillis(), snapshot)
        _liveRecordingState.value = _liveRecordingState.value.copy(
            sampleCount = recordedLiveSamples.size,
            message = localizedContext.getString(R.string.msg_live_recording_started, recordedLiveSamples.size)
        )
    }

    fun scanDtcs() {
        val startedGeneration = accountSessionGeneration
        val evidenceGeneration = liveEvidenceGeneration
        fun current() = isCurrentAccountGeneration(startedGeneration) && evidenceGeneration == liveEvidenceGeneration
        viewModelScope.launch {
            if (!current()) return@launch
            _dtcScanNotice.value = null
            beginBusyOperation()
            try {
                if (obdManager.isSimulationActive) {
                    val (confirmed, pending, permanent) =
                        obdManager.createSimulatedObd2FeatureEngine().readDtcs()
                    if (!current()) return@launch
                    _dtcs.value = mapObdDtcs(confirmed + pending + permanent)
                    _connectionMessage.value = localizedContext.getString(R.string.msg_dtc_simulated_lfx)
                    _dtcScanNotice.value = _connectionMessage.value
                } else if (!obdManager.isStandardObdReadAvailable()) {
                    // No SAE OBD channel is available; keep independently read UDS ECU records.
                    _dtcs.value = _dtcs.value.filterNot { it.standardObd }
                    _connectionMessage.value = if (obdManager.isJ2534BridgeConnected())
                        localizedContext.getString(R.string.msg_dtc_j2534_unavailable)
                    else localizedContext.getString(R.string.msg_dtc_adapter_required)
                    _dtcScanNotice.value = _connectionMessage.value
                } else {
                    if (obdManager.isJ2534StandardObdAvailable()) {
                        val snapshot = obdManager.readJ2534StandardDtcs()
                        if (!current()) return@launch
                        replaceStandardDtcRecords(snapshot.records, snapshot.unavailableModes)
                        _connectionMessage.value = unavailableDtcNotice(snapshot.unavailableModes)
                        _dtcScanNotice.value = _connectionMessage.value.orEmpty()
                    } else {
                        val modes = obdManager.withObdCommandSession { engine -> engine.readDtcModeEvidence() }
                        if (!current()) return@launch
                        val unavailable = modes.filterValues { it == null }.keys
                        replaceStandardDtcRecords(modes.values.filterNotNull().flatten(), unavailable)
                        _connectionMessage.value = unavailableDtcNotice(unavailable)
                        _dtcScanNotice.value = _connectionMessage.value.orEmpty()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    _connectionMessage.value = localizedContext.getString(R.string.msg_dtc_scan_failed)
                    if (current()) _dtcScanNotice.value = _connectionMessage.value
                }
            } finally {
                endBusyOperation()
            }
        }
    }

    /** Keep the prior records for an explicitly unavailable optional read mode. */
    private fun replaceStandardDtcRecords(records: List<ObdDtc>, unavailableModes: Set<Int>) {
        val module = obdManager.standardObdDtcModule()
        _dtcs.value = StandardObdDtcInventory.replace(_dtcs.value, mapObdDtcs(records), module, unavailableModes)
    }

    private fun unavailableDtcNotice(modes: Set<Int>): String? =
        modes.takeIf { it.isNotEmpty() }?.let {
            localizedContext.getString(R.string.obd_data_unavailable) + ": OBD " +
                it.sorted().joinToString(" / ") { mode -> "%02X".format(java.util.Locale.ROOT, mode) }
        }

    /** Converts standard OBD DTC records once for both the quick and full scan screens. */
    private fun mapObdDtcs(records: List<ObdDtc>): List<DiagnosticDtc> =
        records.distinctBy { it.code to it.status }.map { dtc ->
            DiagnosticDtc(
                code = dtc.code,
                module = obdManager.standardObdDtcModule(),
                statusEn = when (dtc.status) {
                    "pending" -> "Pending"
                    "permanent" -> "Permanent"
                    else -> "Confirmed"
                },
                statusFr = when (dtc.status) {
                    "pending" -> "En attente"
                    "permanent" -> "Permanent"
                    else -> "Confirmé"
                },
                descEn = standardDtcDescription(dtc.code, false),
                descFr = standardDtcDescription(dtc.code, true),
                isPending = dtc.status == "pending",
                standardObd = true
            )
        }

    private fun standardDtcDescription(code: String, isFr: Boolean): String {
        val entry = DtcCatalogRegistry.genericDescription(code)
            ?: return if (isFr) {
                "Description normalisée indisponible ; vérifier la documentation du constructeur correspondant au VIN et au calculateur."
            } else {
                "Generic description unavailable; check manufacturer service information for this VIN and reporting ECU."
            }
        return if (isFr) entry.second else entry.first
    }

    fun clearDtcs(
        approval: EcuWriteConsentFlow.Approval,
        confirmedConnection: Long,
        confirmedVehicle: VehicleProfile
    ) {
        require(approval.warningAcknowledged && approval.confirmedYes) {
            "The ECU write warning OK and subsequent YES are required."
        }
        // The warning, YES and eventual command must refer to exactly the
        // same connection and vehicle identity, including VIN/profile changes.
        if (confirmedConnection != connectionAttemptGeneration ||
            confirmedVehicle != _vehicle.value) return
        val account = accountSessionGeneration
        val connection = confirmedConnection
        fun current() = isCurrentAccountGeneration(account) &&
            connection == connectionAttemptGeneration &&
            confirmedVehicle == _vehicle.value
        viewModelScope.launch {
            if (!current()) return@launch
            beginBusyOperation()
            try {
                if (obdManager.isSimulationActive) {
                    _dtcs.value = emptyList()
                    _connectionMessage.value = localizedContext.getString(R.string.msg_dtc_demo_cleared)
                } else if (obdManager.isJ2534StandardObdClearAvailable()) {
                    val snapshot = obdManager.clearJ2534StandardDtcs(approval) {
                        EcuWriteConsentFlow.requireCurrentForTransmit(approval) { current() }
                    }
                    if (!current()) return@launch
                    publishClearReadback(snapshot)
                } else if (!obdManager.isObdCommandChannelAvailable) {
                    _connectionMessage.value = when {
                        obdManager.isJ2534StandardObdAvailable() ->
                            localizedContext.getString(R.string.msg_dtc_j2534_clear_requires_permission)
                        obdManager.isJ2534BridgeConnected() ->
                            localizedContext.getString(R.string.msg_dtc_clear_j2534_unavailable)
                        else -> localizedContext.getString(R.string.msg_dtc_clear_adapter_required)
                    }
                } else {
                    val result = obdManager.clearElmStandardDtcs(approval) {
                        EcuWriteConsentFlow.requireCurrentForTransmit(approval) { current() }
                    }
                    if (!current()) return@launch
                    val snapshot = result.snapshot
                    if (snapshot != null) {
                        publishClearReadback(snapshot)
                    } else {
                        _connectionMessage.value = localizedContext.getString(
                            R.string.msg_dtc_clear_not_confirmed, result.rawResponse)
                        _dtcScanNotice.value = _connectionMessage.value
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    _connectionMessage.value = localizedContext.getString(
                        if (error is com.camarodiag.gen5.data.obd.ObdStationaryEvidenceRequiredException)
                            R.string.msg_dtc_clear_stationary_required else R.string.msg_dtc_clear_failed)
                    _dtcScanNotice.value = _connectionMessage.value
                }
            } finally {
                endBusyOperation()
            }
        }
    }

    /** Replace only modes positively reread after an ACK; permanent records
     * are never inferred erased, and unrelated enhanced ECU rows survive. */
    private fun publishClearReadback(snapshot: com.camarodiag.gen5.data.obd.PhysicalObdDtcSnapshot) {
        replaceStandardDtcRecords(snapshot.records, snapshot.unavailableModes)
        val message = localizedContext.getString(
            R.string.msg_dtc_clear_readback,
            snapshot.confirmed?.size?.toString() ?: localizedContext.getString(R.string.obd_not_available),
            snapshot.pending?.size?.toString() ?: localizedContext.getString(R.string.obd_not_available),
            snapshot.permanent?.size?.toString() ?: localizedContext.getString(R.string.obd_not_available)
        )
        _connectionMessage.value = message
        _dtcScanNotice.value = message
    }

    /** Pilotage may use only the existing read-only 2012 Camaro BCM identity path.
     * Recheck the selection and transport after the confirmation dialog. */
    fun probePilotageBody(confirmedConnection: Long, confirmedVehicle: VehicleProfile): String? {
        if (!requirePremiumLicense()) {
            _mileageExploreMessage.value = _connectionMessage.value.orEmpty().ifBlank {
                localizedContext.getString(R.string.license_required_for_feature)
            }
            return _mileageExploreMessage.value
        }
        if (confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            confirmedVehicle.modelYear != 2012 ||
            !VehicleVinMatcher.isCamaroCandidate(confirmedVehicle.vin) ||
            VehicleVinMatcher.modelYearFromVin(confirmedVehicle.vin) != 2012) {
            _mileageExploreMessage.value = localizedContext.getString(R.string.control_body_profile_mismatch)
            return _mileageExploreMessage.value
        }
        if (functionalCampaignBlocked()) {
            _mileageExploreMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return _mileageExploreMessage.value
        }
        if (mileageRouteAvailability(MileageAuditEngine.Route.BCM) != MileageAuditEngine.RouteAvailability.AVAILABLE) {
            _mileageExploreMessage.value = localizedContext.getString(R.string.control_body_route_unavailable)
            return _mileageExploreMessage.value
        }
        return runMileageExploration(MileageAuditEngine.Route.BCM,"","","","100",true,false,true)
    }

    /** Explicit single-route identity probe. Only the already implemented
     * VIN services may run, with no arbitrary DID or fault-history request. */
    fun probeMileageRoute(route:MileageAuditEngine.Route,confirmed:Boolean) {
        runMileageExploration(route,"","","","100",confirmed,false,true)
    }

    /** Explicit, single-ECU read-only GMLAN candidate pass. The existing
     * enhanced diagnostic job owns the connection epoch and transport lock. */
    fun exploreMileageDids(route:MileageAuditEngine.Route,didText:String,
        displayedKm:String,notes:String,intervalText:String,confirmed:Boolean,
        includeFaultHistory:Boolean=true) {
        runMileageExploration(route,didText,displayedKm,notes,intervalText,confirmed,includeFaultHistory,false)
    }

    private fun runMileageExploration(route:MileageAuditEngine.Route,didText:String,
        displayedKm:String,notes:String,intervalText:String,confirmed:Boolean,
        includeFaultHistory:Boolean,identityOnly:Boolean):String? {
        fun rejected(message:String):String {
            _mileageExploreMessage.value=message
            return message
        }
        if(!requirePremiumLicense())return rejected(_connectionMessage.value.orEmpty().ifBlank{
            localizedContext.getString(R.string.control_body_route_unavailable)
        })
        if(!confirmed)return rejected(localizedContext.getString(R.string.control_body_route_unavailable))
        if (fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || _mileageExploreBusy.value || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            fullObdScanJob?.isCompleted == false || nativeFunctionalCleanup?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false || canMonitorJob?.isCompleted == false ||
            canRequestJob?.isCompleted == false || detachedCanMonitorJob?.isCompleted == false ||
            detachedCanRequestJob?.isCompleted == false || _liveCanMonitorState.value.isDoIpActive) {
            return rejected(localizedContext.getString(R.string.can_sniffer_busy))
        }
        val selected=_vehicle.value
        // Model-year selection alone does not establish that the entered VIN
        // belongs to the Camaro 2012 route table. Same scope as Pilotage.
        if (selected.modelYear != 2012 || !VehicleVinMatcher.isCamaroCandidate(selected.vin) ||
            VehicleVinMatcher.modelYearFromVin(selected.vin) != 2012)
            return rejected(localizedContext.getString(R.string.control_body_profile_mismatch))
        val plan=runCatching {
            MileageAuditEngine.ExplorePlan(selected.vin.trim().uppercase(),route,
                if(identityOnly)emptyList()else MileageAuditEngine.parseDidList(didText),
                if(identityOnly)0.0 else displayedKm.trim().replace(',','.').toDouble(),notes.take(256),
                intervalText.toLong(),includeFaultHistory=includeFaultHistory,identityOnly=identityOnly)
                .also { require(it.valid&&selected.modelYear==2012) }
        }.getOrElse {
            return rejected("INVALID_PLAN (Camaro 2012 / VIN / DID / km / interval)")
        }
        val owner=authenticatedAccountUid?:return rejected(localizedContext.getString(R.string.control_body_route_unavailable))
        mileageHistoryRestoreJob?.cancel()
        val admitted=launchEnhancedUdsRead { current->
            _mileageExploreBusy.value=true
            _mileageExploreMessage.value=""
            _mileageExploration.value=null
            _mileageCandidates.value=emptyList()
            beginBusyOperation()
            fun guard(){if(!current())throw CancellationException("Diagnostic context changed")}
            val started=System.currentTimeMillis()
            var contextRows=emptyList<MileageAuditEngine.ContextObservation>()
            var connectionFailure: Exception? = null
            fun retain(report:MileageAuditEngine.Exploration,running:Boolean=true){
                if(current()){
                    val scoped=report.copy(plan=plan,context=contextRows,startedAtMs=started)
                    mileageRouteAttempts=mileageRouteAttempts+
                        (route to MileageAuditEngine.summarizeRouteAttempt(scoped,running))
                    _mileageExploration.value=scoped
                }
            }
            retain(MileageAuditEngine.Exploration(plan,started,emptyList(),false,null))
            val deadline=System.nanoTime()/1000000+plan.budgetMs
            fun remainingPlan():MileageAuditEngine.ExplorePlan? {
                val left=deadline-System.nanoTime()/1000000
                return if(left<1000)null else plan.copy(budgetMs=minOf(plan.budgetMs,left))
            }
            suspend fun pass(available:Boolean,
                unavailable:MileageAuditEngine.ReplyStatus=MileageAuditEngine.ReplyStatus.HW_UNSUPPORTED,
                read:suspend (Int,Long)->ByteArray):MileageAuditEngine.Exploration {
                val scoped=if(available)remainingPlan() else plan
                if(scoped==null)return MileageAuditEngine.Exploration(plan,started,emptyList(),false,"BUDGET_EXHAUSTED")
                return MileageAuditEngine.explore(scoped,available,read,wait={delay(it)},requireCurrent=::guard,
                    clock={System.nanoTime()/1000000},wallClock={System.currentTimeMillis()},
                    onUpdate={retain(it)},unavailableStatus=unavailable)
            }
            try{
                guard()
                // Recover a stationary before-drive baseline even if the
                // connector was disconnected or Android restarted meanwhile.
                val previous=try {
                    withContext(Dispatchers.IO) { mileageHistoryStore.load(owner,plan.vin) }
                } catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){emptyList()}
                guard()
                val retained=_mileageExploreHistory.value.filter { it.plan.vin==plan.vin }
                _mileageExploreHistory.value=MileageHistoryCodec.merge(plan.vin,retained,previous)
                val availability=mileageRouteAvailability(route)
                val available=availability==MileageAuditEngine.RouteAvailability.AVAILABLE
                val unavailable=when(availability) {
                    MileageAuditEngine.RouteAvailability.DISCONNECTED,MileageAuditEngine.RouteAvailability.SIMULATION->
                        MileageAuditEngine.ReplyStatus.NO_PHYSICAL_CONNECTION
                    MileageAuditEngine.RouteAvailability.RECONFIGURE_BRIDGE->
                        MileageAuditEngine.ReplyStatus.ROUTE_RECONFIGURATION_REQUIRED
                    else->MileageAuditEngine.ReplyStatus.HW_UNSUPPORTED
                }
                val result=if(!available)pass(false,unavailable){_,_->error("No physical route")}
                else obdManager.withSelectedUdsReadSession(route.tx,route.rx,route.stnProtocol,
                    plan.timeoutMs,plan.dids.toSet()+0xF190) { client->
                    val initialPlan=remainingPlan()
                        ?:return@withSelectedUdsReadSession MileageAuditEngine.Exploration(plan,started,emptyList(),false,"BUDGET_EXHAUSTED")
                    val context=MileageAuditEngine.collectContext(initialPlan,true,
                        exchange={payload,timeout->
                            guard()
                            kotlinx.coroutines.withTimeoutOrNull(timeout){
                                if(payload.contentEquals(byteArrayOf(0x22,0xF1.toByte(),0x90.toByte())))
                                    client.observeDataByIdentifier(0xF190,timeout)
                                else client.observeMileageContext(payload,timeout)
                            }?:throw java.util.concurrent.TimeoutException("Context exchange deadline")
                        },wait={delay(it)},guard=::guard,clock={System.nanoTime()/1000000},
                        wallClock={System.currentTimeMillis()},onUpdate={rows->
                            contextRows=rows
                            retain(MileageAuditEngine.Exploration(plan,started,emptyList(),false,null))
                        })
                    contextRows=context.rows
                    if(context.stopReason!=null){
                        MileageAuditEngine.Exploration(plan,started,emptyList(),false,context.stopReason,contextRows)
                    }else{
                    guard()
                    delay(plan.intervalMs)
                    pass(true){did,timeout->
                        // A timeout may leave a late response in the adapter.
                        // Cancel this pass, never proceed to a different DID.
                        kotlinx.coroutines.withTimeoutOrNull(timeout){client.observeDataByIdentifier(did,timeout)}
                            ?:throw java.util.concurrent.TimeoutException("DID exchange deadline")
                    }.copy(context=contextRows,startedAtMs=started).also { scan ->
                        // Completion is not publishable until the final VIN exchange finishes.
                        retain(if(scan.completed)scan.copy(completed=false) else scan)
                    }.let { scan->
                        if(!scan.completed)scan else {
                            guard()
                            delay(plan.intervalMs)
                            val initialRows=contextRows
                            val finalPlan=remainingPlan()
                                ?:return@withSelectedUdsReadSession scan.copy(completed=false,stopReason="BUDGET_EXHAUSTED")
                            val final=MileageAuditEngine.collectContext(finalPlan,false,
                                exchange={payload,timeout->
                                    guard()
                                    kotlinx.coroutines.withTimeoutOrNull(timeout){
                                        if(payload.contentEquals(byteArrayOf(0x22,0xF1.toByte(),0x90.toByte())))
                                            client.observeDataByIdentifier(0xF190,timeout)
                                        else client.observeMileageContext(payload,timeout)
                                    }?:throw java.util.concurrent.TimeoutException("Final VIN deadline")
                                },wait={delay(it)},guard=::guard,clock={System.nanoTime()/1000000},
                                wallClock={System.currentTimeMillis()},onUpdate={rows->
                                    contextRows=initialRows+rows.map { it.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN) }
                                    retain(scan.copy(completed=false))
                                })
                            contextRows=initialRows+final.rows.map { it.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN) }
                            val reason=final.stopReason?.let { "FINAL_"+it }?:
                                if(final.rows.none { it.vin==plan.vin&&it.status=="POSITIVE" })
                                    "FINAL_VIN_UNVERIFIED" else if(scan.initialVin!=plan.vin)
                                    "INITIAL_VIN_UNVERIFIED" else null
                            scan.copy(context=contextRows,completed=reason==null,stopReason=reason)
                        }
                    }
                    }
                }
                guard()
                retain(result,running=false)
                _mileageExploreMessage.value=result.stopReason?:"COMPLETE"
            }catch(cancelled:CancellationException){
                if(current()){
                    val prefix=_mileageExploration.value
                    val reason=if(cancelled is kotlinx.coroutines.TimeoutCancellationException)"TIMEOUT"else "CANCELLED"
                    retain(prefix?.copy(completed=false,stopReason=reason)
                        ?:MileageAuditEngine.Exploration(plan,started,emptyList(),false,reason),running=false)
                    _mileageExploreMessage.value=reason
                }
                throw cancelled
            }catch(error:Exception){
                if(current()){
                    val prefix=_mileageExploration.value
                    retain(prefix?.copy(completed=false,stopReason=prefix.stopReason?:"TRANSPORT_ERROR")
                        ?:MileageAuditEngine.Exploration(plan,started,emptyList(),false,"TRANSPORT_ERROR"),running=false)
                    _mileageExploreMessage.value=error.javaClass.simpleName
                    // Save already captured wire evidence before connection-loss
                    // cleanup invalidates the session and clears live reports.
                    if (ObdTransportFailurePolicy.isConnectionLoss(error))
                        connectionFailure = error
                }
            }finally{
                try {
                    if(current())_mileageExploration.value?.let { report->
                        val history=_mileageExploreHistory.value.filter { it.plan.vin==report.plan.vin }
                        _mileageCandidates.value=emptyList()
                        fun publishCandidates(retained:List<MileageAuditEngine.Exploration>){
                            _mileageCandidates.value=runCatching {
                                MileageAuditEngine.correlateHistory(retained.filter { it.startedAtMs<report.startedAtMs },report)
                            }.getOrDefault(emptyList())
                        }
                        // Do not fill the history with attempts made without any
                        // physical exchange. Store actual raw or wire evidence,
                        // including incomplete/cancelled passes.
                        val observed=report.context.any { it.responseHex!=null || it.wireEvidence!=null } ||
                            report.attempts.any { it.rawHex!=null || it.wireEvidence!=null }
                        if(observed) {
                            val next=MileageHistoryCodec.append(report.plan.vin,history,report)
                            _mileageExploreHistory.value=next
                            publishCandidates(next)
                            val stored=withContext(kotlinx.coroutines.NonCancellable) {
                                withContext(Dispatchers.IO) {
                                    mileageHistoryStore.append(owner,report,next,::guard)
                                }
                            }
                            if(current()){
                                _mileageExploreHistory.value=stored
                                publishCandidates(stored)
                            }
                        }
                    }
                } catch(error:Exception) {
                    if(current())_mileageExploreMessage.value=localizedContext.getString(
                        R.string.mileage_history_save_failed,error.javaClass.simpleName)
                } finally {
                    if(current())_mileageExploreBusy.value=false
                    endBusyOperation()
                    connectionFailure?.let { failure ->
                        if (current()) {
                            val message = _mileageExploreMessage.value
                            reportConnectionLoss(failure)
                            // Retain the diagnostic explanation, not a stale live
                            // measurement. Saved captures are recoverable as history.
                            if (authenticatedAccountUid == owner && _vehicle.value == selected)
                                _mileageExploreMessage.value = message
                        }
                    }
                }
            }
        }
        return if(admitted)null else rejected(localizedContext.getString(R.string.can_sniffer_busy))
    }

    fun stopMileageExploration(){
        if(_mileageExploreBusy.value)enhancedUdsJob?.cancel()
    }

    /** Only the active BCM identity probe can be stopped from Pilotage. */
    fun stopPilotageBodyProbe(confirmedConnection:Long,confirmedVehicle:VehicleProfile){
        if(confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            !_mileageExploreBusy.value)return
        val plan=_mileageExploration.value?.plan?:return
        if(!plan.identityOnly||plan.route!=MileageAuditEngine.Route.BCM||
            plan.vin!=confirmedVehicle.vin.trim().uppercase(java.util.Locale.ROOT))return
        stopMileageExploration()
    }

    /** Local history is a past observation, never a new ECU exchange.
     * The account and vehicle scope are independent of OBD availability. */
    fun restoreMileageExploration() {
        if(!hasPremiumLicense() || _mileageExploreBusy.value ||
            mileageHistoryRestoreJob?.isActive==true)return
        val owner=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val vin=_vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        if(!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
            _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_vin_required)
            return
        }
        val original=_mileageExploration.value
        val profile=currentSimulationProfile
        val connection=connectionAttemptGeneration
        fun current()=canResumeExport(generation,owner)&&hasPremiumLicense()&&
            connection==connectionAttemptGeneration&&
            profile==currentSimulationProfile&&!_mileageExploreBusy.value&&
            _vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)==vin&&
            _mileageExploration.value===original
        mileageHistoryRestoreJob=viewModelScope.launch {
            try {
                val reports=withContext(Dispatchers.IO){mileageHistoryStore.load(owner,vin)}
                if(!current())return@launch
                val retained=_mileageExploreHistory.value.filter { it.plan.vin==vin }
                val merged=MileageHistoryCodec.merge(vin,retained,reports)
                val latest=merged.lastOrNull()
                if(latest==null) {
                    _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_empty)
                    return@launch
                }
                _mileageExploreHistory.value=merged
                _mileageCandidates.value=MileageAuditEngine.correlateHistory(merged.dropLast(1),latest)
                _mileageExploration.value=latest
                _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_restored,merged.size)
            } catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){
                if(current())_mileageExploreMessage.value=localizedContext.getString(
                    R.string.mileage_history_load_failed,error.javaClass.simpleName)
            }
        }
    }

    /** Select a past route before preparing its after-drive DID capture.
     * The selected pass does not create any live transport activity. */
    fun selectMileageHistoryCapture(startedAtMs:Long,route:MileageAuditEngine.Route) {
        if(!requirePremiumLicense()||_mileageExploreBusy.value)return
        val vin=_vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        val history=_mileageExploreHistory.value.filter { it.plan.vin==vin }
        val report=history.singleOrNull { it.startedAtMs==startedAtMs&&it.plan.route==route }?:return
        mileageHistoryRestoreJob?.cancel()
        _mileageCandidates.value=MileageAuditEngine.correlateHistory(
            history.filter { it.startedAtMs<report.startedAtMs },report)
        _mileageExploration.value=report
        _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_selected)
    }

    /** Snapshot export, not a scan: include unavailable routes and old evidence
     * even if no diagnostic adapter is currently attached. */
    fun exportMileageRouteInventory(){
        if(!requirePremiumLicense()||_mileageExploreBusy.value||_mileageAuditBusy.value)return
        val owner=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val connection=connectionAttemptGeneration
        val selected=_vehicle.value
        val profile=currentSimulationProfile
        val vin=selected.vin.trim().uppercase(java.util.Locale.ROOT)
        if(!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))||selected.modelYear!=2012){
            _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_vin_required)
            return
        }
        val stamp=System.currentTimeMillis()
        val snapshot=mileageRouteInventory()
        fun current()=canResumeExport(generation,owner)&&hasPremiumLicense()&&
            profile==currentSimulationProfile&&connection==connectionAttemptGeneration&&selected==_vehicle.value&&
            !_mileageExploreBusy.value&&!_mileageAuditBusy.value
        viewModelScope.launch(Dispatchers.IO){
            try{
                check(current())
                val encoded=MileageAuditEngine.routeInventoryJson(vin,stamp,snapshot)
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_Mileage_Routes_$stamp.json","application/json",
                    category=CamaroDiagExportStorage.Category.REPORTS,beforePublish={check(current())}){
                    it.write(encoded.toByteArray(Charsets.UTF_8))
                }
                if(current())_mileageExploreMessage.value=path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){if(current())_mileageExploreMessage.value=error.javaClass.simpleName}
        }
    }

    fun exportMileageExploration(jsonl:Boolean=false){
        if(!requirePremiumLicense()||_mileageExploreBusy.value)return
        val report=_mileageExploration.value?:return
        val reports=(listOf(report)+_mileageExploreHistory.value.filter { it.plan.vin==report.plan.vin })
            .distinctBy { it.startedAtMs to it.plan.route }.sortedBy { it.startedAtMs }
        val owner=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        fun current()=canResumeExport(generation,owner)&&hasPremiumLicense()&&
            _mileageExploration.value===report&&_vehicle.value.vin.trim().uppercase()==report.plan.vin
        viewModelScope.launch(Dispatchers.IO){
            try{
                check(current())
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_DID_${report.startedAtMs}."+(if(jsonl)"jsonl"else "csv"),
                    if(jsonl)"application/x-ndjson"else "text/csv",
                    category=CamaroDiagExportStorage.Category.REPORTS,beforePublish={check(current())}){
                    val encoded=if(jsonl)MileageAuditEngine.explorationsJsonl(reports)
                        else MileageAuditEngine.explorationsCsv(reports)
                    it.write(encoded.toByteArray(Charsets.UTF_8))
                }
                if(current())_mileageExploreMessage.value=path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){if(current())_mileageExploreMessage.value=error.javaClass.simpleName}
        }
    }

    fun stopMileageAudit() {
        if (_mileageAuditBusy.value) mileageAuditJob?.cancel()
    }

    fun runMileageAudit(): Boolean {
        if (!requirePremiumLicense()) {
            // A refused fresh audit must not leave the previous report on
            // screen as current. Verified history is retained independently.
            _mileageReport.value = null
            // The odometer page owns its error presentation. Do not leave it
            // empty when account rights are still loading or unavailable.
            _mileageAuditMessage.value = _connectionMessage.value
                ?.takeIf { it.isNotBlank() }
                ?: localizedContext.getString(R.string.license_required_for_feature)
            return false
        }
        if (fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            fullObdScanJob?.isCompleted==false || nativeFunctionalCleanup?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false || canMonitorJob?.isCompleted == false ||
            canRequestJob?.isCompleted == false || detachedCanMonitorJob?.isCompleted == false ||
            detachedCanRequestJob?.isCompleted == false ||
            _liveCanMonitorState.value.let { it.isDoIpActive || it.isCapturing || it.isSendingRequest }) {
            // No current result was acquired: keep only separately dated
            // verified history instead of displaying an old report as fresh.
            _mileageReport.value = null
            _mileageAuditMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return false
        }
        val generation=++mileageAuditGeneration
        val startedGeneration = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val selectedVehicle = _vehicle.value
        val selectedVin = selectedVehicle.vin
        val startedProfile = currentSimulationProfile
        fun current() = generation==mileageAuditGeneration &&
            isCurrentAccountGeneration(startedGeneration) && hasPremiumLicense() &&
            startedProfile == currentSimulationProfile &&
            connection == connectionAttemptGeneration && selectedVehicle == _vehicle.value
        fun guard() {
            if (!current()) throw CancellationException("Mileage audit context changed")
        }
        mileageAuditJob=viewModelScope.launch {
            if (!current()) return@launch
            _mileageAuditBusy.value=true
            _mileageAuditMessage.value=null
            beginBusyOperation()
            _mileageReport.value = null
            val readings = mutableListOf<MileageSourceReading>()
            var auditVin: String? = null
            try {
                val unavailable = MileageAuditEngine.unavailableStandardReading(
                    obdManager.isSimulationActive, obdManager.isStandardObdReadAvailable(),
                    obdManager.isJ2534BridgeConnected())
                if (unavailable != null) {
                    readings += unavailable
                } else {
                    guard()
                    val observation = if (obdManager.isJ2534StandardObdAvailable()) {
                        val physical = obdManager.readJ2534OdometerObservation(::guard)
                        val km = physical.a6?.let { CamaroUdsProtocol.parseOdometerPidA6(it) }
                            ?.takeIf { physical.verifiedVin != null && physical.responder != null }
                        Obd2FeatureEngine.StandardOdometerObservation(
                            physical.a6, physical.d3, physical.verifiedVin, km,
                            if (km != null) setOfNotNull(physical.responder) else emptySet(),
                            physical.supportedPids, inventoryComplete = physical.inventoryComplete,
                            a6Status=when {
                                km!=null -> Obd2FeatureEngine.OdometerEvidenceStatus.VERIFIED
                                0xA6 !in physical.supportedPids -> if(physical.inventoryComplete)
                                    Obd2FeatureEngine.OdometerEvidenceStatus.NOT_ADVERTISED
                                    else Obd2FeatureEngine.OdometerEvidenceStatus.INVENTORY_INCOMPLETE
                                0xA6 in physical.invalidPidReplies -> Obd2FeatureEngine.OdometerEvidenceStatus.INCOMPLETE_RESPONSE
                                physical.verifiedVin==null -> Obd2FeatureEngine.OdometerEvidenceStatus.VIN_UNVERIFIED
                                else -> Obd2FeatureEngine.OdometerEvidenceStatus.NO_VALID_RESPONSE
                            },advertisedA6Responders=if(0xA6 in physical.supportedPids) setOfNotNull(physical.responder) else emptySet(),
                            firstUnresolvedPid=physical.firstUnresolvedPid,rawPidAttempts=physical.rawPidAttempts)
                    } else obdManager.withScopedObdCommandSession(::guard) { engine ->
                        engine.readStandardOdometerObservation(::guard)
                    }
                    guard()
                    auditVin = observation.verifiedVin
                    val vinMatchesSelection = MileageAuditEngine.standardVinStatus(selectedVin, auditVin) ==
                        MileageAuditEngine.StandardVinStatus.MATCHED
                    val a6Km = observation.a6Km
                    val responderText = observation.a6Responders.sorted().joinToString(", ")
                    // Keep the reason for an empty row distinct from a
                    // supported PID with a missing response or incomplete inventory.
                    fun pidDetail(pid: Int, raw: String?): String {
                        val attempts = observation.rawPidAttempts[pid].orEmpty()
                        if (attempts.size > 1) return attempts.mapIndexed { index, reply ->
                            "${index + 1}: $reply"
                        }.joinToString("\n")
                        return raw ?: attempts.singleOrNull() ?: when {
                            observation.notAdvertised(pid) -> "not advertised by ECU"
                            pid in observation.supportedPids -> "advertised PID without response"
                            else -> "PID inventory incomplete"
                        }
                    }
                    val evidenceReason=when {
                        a6Km!=null && !vinMatchesSelection ->
                            "The physically read VIN does not match the selected valid VIN." to
                            "Le VIN lu ne correspond pas au VIN valide du véhicule sélectionné."
                        else -> when(observation.a6Status) {
                            Obd2FeatureEngine.OdometerEvidenceStatus.VERIFIED ->
                                "ECU-reported value from VIN-corroborated, PID-advertising responder(s). Not an independent cross-module check." to
                                "Valeur déclarée par le ou les répondants ayant annoncé le PID et corroboré le VIN. Pas de comparaison intermodules indépendante."
                            Obd2FeatureEngine.OdometerEvidenceStatus.NOT_ADVERTISED ->
                                "The completed standard PID inventory does not advertise A6. No unadvertised PID was queried." to
                                "L’inventaire complet des PID standard n’annonce pas A6. Aucun PID non annoncé n’a été interrogé."
                            Obd2FeatureEngine.OdometerEvidenceStatus.INVENTORY_INCOMPLETE ->
                                "Incomplete PID inventory; A6 support could not be established." to
                                "Inventaire des PID incomplet ; prise en charge d’A6 non établie."
                            Obd2FeatureEngine.OdometerEvidenceStatus.VIN_UNVERIFIED ->
                                "The VIN could not be corroborated before and after the read." to
                                "Le VIN n’a pas pu être corroboré avant et après la lecture."
                            Obd2FeatureEngine.OdometerEvidenceStatus.OTHER_RESPONDER ->
                                "A6 was advertised by a different responder from the VIN-corroborated ECU." to
                                "A6 a été annoncé par un autre répondant que le calculateur ayant corroboré le VIN."
                            Obd2FeatureEngine.OdometerEvidenceStatus.INCOMPLETE_RESPONSE ->
                                "The A6 exchange was incomplete or contained unresolved responder evidence." to
                                "L’échange A6 est incomplet ou contient des réponses dont la provenance reste incertaine."
                            Obd2FeatureEngine.OdometerEvidenceStatus.CONFLICTING_VALUES ->
                                "Corroborated A6 replies contain conflicting mileage values." to
                                "Les réponses A6 corroborées contiennent des valeurs kilométriques contradictoires."
                            Obd2FeatureEngine.OdometerEvidenceStatus.NO_VALID_RESPONSE ->
                                "No valid A6 response could be decoded. Raw replies are retained." to
                                "Aucune réponse A6 valide n’a pu être décodée. Les réponses brutes sont conservées."
                        }
                    }
                    val advertising=observation.advertisedA6Responders.sorted().joinToString(", ")
                    val unresolved=observation.firstUnresolvedPid?.let { "%02X".format(java.util.Locale.ROOT,it) }
                    readings += MileageSourceReading(
                        "OBD_A6", "OBD odometer (PID A6)", "Odomètre OBD (PID A6)",
                        "Mode 01 PID A6 • ${pidDetail(0xA6, observation.a6)}" +
                            (if (responderText.isNotEmpty()) " • CAN $responderText" else "") +
                            (if (advertising.isNotEmpty()) " • A6 support CAN $advertising" else "") +
                            (unresolved?.let { " • PID $it ?" } ?: ""),
                        a6Km,
                        if (a6Km != null && vinMatchesSelection) ConfidenceLevel.MODERATE else ConfidenceLevel.UNAVAILABLE,
                        evidenceReason.first,evidenceReason.second
                    )
                    // A four-byte D3 response alone does not establish a GM
                    // lifetime odometer definition or its scaling for this VIN.
                    readings += MileageSourceReading(
                        "OBD_D3", "PID D3 (raw observation)", "PID D3 (observation brute)",
                        "Mode 01 PID D3 • ${pidDetail(0xD3, observation.d3)}", null, ConfidenceLevel.UNAVAILABLE,
                        "Raw response only; no verified vehicle-specific lifetime odometer definition and scale.",
                        "Réponse brute uniquement ; définition et échelle kilométriques constructeur non vérifiées pour ce véhicule."
                    )
                    // Explicitly report unavailable module sources instead of implying they were read.
                    readings += MileageSourceReading(
                        "BCM", "Body Control Module", "Calculateur habitacle (BCM)",
                        "Non lu : adressage/DID GM validé requis", null, ConfidenceLevel.UNAVAILABLE,
                        "BCM odometer data was not queried: no verified VIN-specific address/DID profile is installed.",
                        "Donnée BCM non interrogée : aucun profil VIN avec adresse/DID vérifié n'est installé."
                    )
                    readings += MileageSourceReading(
                        "IPC", "Instrument Panel Cluster", "Combiné d'instruments (IPC)",
                        "Non lu : adressage/DID GM validé requis", null, ConfidenceLevel.UNAVAILABLE,
                        "IPC odometer data was not queried: no verified VIN-specific address/DID profile is installed.",
                        "Donnée IPC non interrogée : aucun profil VIN avec adresse/DID vérifié n'est installé."
                    )
                }
                if (!current()) return@launch
                val evaluated=MileageAuditEngine.evaluate(auditVin.orEmpty(),readings)
                _mileageReport.value=evaluated
                if(!obdManager.isSimulationActive&&
                    MileageAuditEngine.standardVinStatus(selectedVin,evaluated.vin)==MileageAuditEngine.StandardVinStatus.MATCHED&&
                    evaluated.readings.any{it.moduleId=="OBD_A6"&&it.usableKmValue!=null})
                    _lastVerifiedMileageReport.value=evaluated
                auditVin?.let { vin ->
                    _observedStandardVin.value = vin
                    // A different Camaro VIN is a conflict too. Do not retain
                    // the earlier ECM Mode09 proof merely because the WMI/model fits.
                    if (!VehicleVinMatcher.admitsCamaroSpecificRead(selectedVin, vin)) {
                        _modules.value = emptyList()
                        _calibrationWorkspace.update { it.copy(ecuVinResponse = vin,
                            physicalEcmVinMode09Matched = false,
                            ecuIdentityFromSimulation = false,
                            vinComparison = VehicleVinMatcher.compare(selectedVin, vin),
                            vinModelYear = VehicleVinMatcher.modelYearFromVin(vin)) }
                    }
                }
                _connectionMessage.value = null
            } catch (cancelled: CancellationException) {
                // Keep the separately dated last verified observation, not
                // a stale report presented as the current audit.
                if(current()){
                    _mileageReport.value=null
                    _mileageAuditMessage.value=localizedContext.getString(R.string.mileage_attempt_cancelled)
                }
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    // Connection-loss cleanup invalidates this generation and clears
                    // evidence. Never publish an old report into that replacement context.
                    if (!current()) {
                        if (isCurrentAccountGeneration(startedGeneration) && selectedVehicle == _vehicle.value)
                            _mileageAuditMessage.value = localizedContext.getString(R.string.msg_mileage_audit_failed)
                        return@launch
                    }
                    if (readings.isEmpty()) readings += MileageSourceReading(
                        "AUDIT_FAILED", "Odometer read failed", "Lecture kilométrique en échec",
                        "No verified odometer observation", null, ConfidenceLevel.UNAVAILABLE,
                        "The diagnostic exchange failed before a mileage result could be established. Check the adapter and try again.",
                        "L'échange diagnostique a échoué avant l'établissement d'une valeur kilométrique. Vérifiez l'adaptateur puis relancez la lecture."
                    )
                    _mileageReport.value = MileageAuditEngine.evaluate(auditVin.orEmpty(), readings)
                    _mileageAuditMessage.value = localizedContext.getString(R.string.msg_mileage_audit_failed)
                    _connectionMessage.value = _mileageAuditMessage.value
                }
            } finally {
                if(generation==mileageAuditGeneration)_mileageAuditBusy.value=false
                endBusyOperation()
            }
        }
        return true
    }

    /** Executes a complete, standards-based read-only OBD-II scan on the connected Camaro. */

    /** Local functional tests use the rights already resolved for this account.
     * No Firebase request, token refresh or adapter-dependent authentication.
     * Remote operations and official first flash retain their server checks.
     */
    private fun confirmFunctionalTestOwner(expectedUid: String): Boolean =
        authenticatedAccountUid == expectedUid &&
            FirebaseAuth.getInstance().currentUser?.uid == expectedUid &&
            currentAccess().permitsOwnerTests()


    /** Explicit online diagnostic, not tied to the OBD transport. */
    fun canRunFirebaseTests(uid: String): Boolean = confirmFunctionalTestOwner(uid)

    fun runNativeFreezeFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorFreezeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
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

    fun runNativeMaintenanceFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorMaintenanceCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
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

    fun runNativeLiveFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        requested: com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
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

    fun runNativeUsbFunctionalTest(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) = runNativeUsbCampaign(device,target,keyUri,confirmedConnection,confirmedVehicle,false)

    fun runNativeUsbObdScan(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
        if (!requirePremiumLicense()) return
        runNativeUsbCampaign(device,target,keyUri,confirmedConnection,confirmedVehicle,true)
    }

    private fun runNativeUsbCampaign(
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

    fun runFunctionalTests(protocol: FunctionalProtocol? = null, doIpTarget: DoIpFunctionalTarget? = null) {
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
                            if (sample.hasReportedFuelData)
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

    /** Pilotage and owner recipes share one exclusive, consent-bound active test path.
     * An adapter candidate is not proof that the ECU implements the EVAP routine. */
    fun canRunPilotageEvap(): Boolean =
        authenticatedAccountUid?.let(::confirmFunctionalTestOwner) == true &&
            obdManager.isElmEvapCandidate && !_isBusy.value && !_isObdScanning.value &&
            functionalTestJob?.isCompleted != false && nativeFunctionalCleanup?.isCompleted != false &&
            fullObdScanJob?.isCompleted != false && mileageAuditJob?.isCompleted != false &&
            enhancedUdsJob?.isCompleted != false && fuelSnapshotJob?.isCompleted != false && calibrationIdentityJob?.isCompleted != false && gmlanIdentityJob?.isCompleted != false && memoryCaptureJob?.isCompleted != false &&
            connectionAttemptJob?.isCompleted != false &&
            canMonitorJob?.isCompleted != false && canRequestJob?.isCompleted != false &&
            detachedCanMonitorJob?.isCompleted != false && detachedCanRequestJob?.isCompleted != false &&
            !_liveCanMonitorState.value.isCapturing && !_liveCanMonitorState.value.isSendingRequest &&
            !_liveCanMonitorState.value.isDoIpActive &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode

    fun canRunFunctionalEvapTest(): Boolean = obdManager.isElmEvapCandidate

    fun functionalLegacyMutationProtocol(): Int? = obdManager.legacyMutationProtocol

    fun functionalLiveProtocol(): Int? = obdManager.j1979LiveProtocol

    fun runFunctionalNetwork(requested: com.camarodiag.gen5.data.obd.J1979NetworkPlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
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

    /** Native counterpart of the former Python physical scan command. The
     * selected responder must come from this connection's observed discovery.
     * The existing Android driver owns the exclusive transport and receipt. */
    fun runFunctionalPhysicalScan(target:com.camarodiag.gen5.data.obd.J1979LiveTarget,
        budgetMs:Long,confirmedConnection:Long,confirmedVehicle:VehicleProfile) {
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

    fun runFunctionalFreeze(requested: com.camarodiag.gen5.data.obd.J1979FreezePlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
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

    fun runFunctionalLive(requested: com.camarodiag.gen5.data.obd.J1979LivePlan,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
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

    fun runFunctionalLegacyRead(target: com.camarodiag.gen5.data.obd.LegacyReadTarget,
        confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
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

    fun runFunctionalLegacyMutation(target: com.camarodiag.gen5.data.obd.LegacyMutationTarget,
        approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long, confirmedVehicle: VehicleProfile) {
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

    fun runFunctionalEvapTest(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile) =
        runFunctionalObdMutation(approval, confirmedConnection, confirmedVehicle, clear = false)

    fun runFunctionalClearTest(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile) =
        runFunctionalObdMutation(approval, confirmedConnection, confirmedVehicle, clear = true)

    private fun runFunctionalObdMutation(approval: EcuWriteConsentFlow.Approval, confirmedConnection: Long,
        confirmedVehicle: VehicleProfile, clear: Boolean) {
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

    fun cancelFunctionalTests() {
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

    fun exportFunctionalTests(fileName: String) {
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
                    snapshot.evapCampaign -> "EVAP acknowledgment is not monitor completion. Do not retry uncertain commands automatically."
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

    private var functionalCatalogueJob: Job? = null

    fun projectFunctionalCatalogue(catalogue: Uri, reference: Uri, report: Uri, referencePin: String,
                                   confirmedConnection: Long, confirmedVehicle: VehicleProfile, projection:Uri?=null, csv:Boolean=false) {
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

    fun inspectFunctionalNativeLivePrefix(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) =
        inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,false)

    fun inspectFunctionalNativeMaintenance(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) =
        inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,true)

    fun inspectFunctionalNativeMaintenancePrefix(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile) =
        inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,true,true)

    fun verifyFunctionalNativeFreezePrefix(capture: Uri,report: Uri,
                                           confirmedConnection: Long,confirmedVehicle: VehicleProfile) {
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

    fun compareFunctionalNativeScalar(requested:List<Uri>,tx:Int,rx:Int,extended:Boolean,
        confirmedConnection:Long,confirmedVehicle:VehicleProfile,candidate:Uri?=null) {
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

    fun verifyFunctionalNativeScalar(capture: Uri,report: Uri,
                                           confirmedConnection: Long,confirmedVehicle: VehicleProfile,raw:Boolean=false,csv:Boolean=false) =
        verifyFunctionalNativeEvidence(capture,report,confirmedConnection,confirmedVehicle,raw,false,false,csv)

    fun verifyFunctionalNativeMaintenance(capture:Uri,report:Uri,confirmedConnection:Long,
        confirmedVehicle:VehicleProfile,prefix:Boolean) =
        verifyFunctionalNativeEvidence(capture,report,confirmedConnection,confirmedVehicle,false,true,prefix)

    fun verifyFunctionalNativeLivePrefix(capture:Uri,report:Uri,confirmedConnection:Long,confirmedVehicle:VehicleProfile,prefix:Boolean=true) =
        verifyFunctionalNativeEvidence(capture,report,confirmedConnection,confirmedVehicle,false,false,false,livePrefix=prefix,liveComplete=!prefix)

    private fun verifyFunctionalNativeEvidence(capture:Uri,report:Uri,confirmedConnection:Long,
        confirmedVehicle:VehicleProfile,raw:Boolean,maintenance:Boolean,prefix:Boolean,csv:Boolean=false,livePrefix:Boolean=false,liveComplete:Boolean=false) {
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

    fun inspectFunctionalNativeFreezePrefix(source: Uri,confirmedConnection: Long,
                                            confirmedVehicle: VehicleProfile) =
        inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,false,false,true)

    fun inspectFunctionalNativeLiveComplete(source:Uri,confirmedConnection:Long,confirmedVehicle:VehicleProfile) =
        inspectFunctionalNativeFile(source,confirmedConnection,confirmedVehicle,false,liveComplete=true)

    private fun inspectFunctionalNativeFile(source: Uri,confirmedConnection: Long,confirmedVehicle: VehicleProfile,
                                            maintenance: Boolean,interrupted:Boolean=false,freeze:Boolean=false,liveComplete:Boolean=false) {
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

    fun exportFunctionalNativeScalar(csv:Boolean) {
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

    fun exportFunctionalNativeLiveCsv() {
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

    fun exportFunctionalLiveCsv() {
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

    /** Read-only snapshot of the ECU page. Generic responders remain separate
     * from predicted OEM topology; anonymous Mode 09 names are not assigned to IDs. */
    fun exportModuleInventory(epoch: Long, scan: ObdScanReport?, topology: List<EcuModule>, responders: List<String>) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val account = accountSessionGeneration
        val profile = _vehicle.value
        val adapter = _adapter.value
        val observedVin = _observedStandardVin.value
        val simulated = obdManager.isSimulationActive || obdManager.isDemoMode
        // Capture capability evidence once, before the asynchronous report write.
        // These are adapter claims/candidates, never proof that a GM ECU replied.
        val commandChannel = !simulated && obdManager.isObdCommandChannelAvailable
        val passiveCandidates = if (commandChannel) obdManager.availableMonitorCanProfiles().sorted()
            else emptyList()
        val passiveMonitorRefused = commandChannel && obdManager.passiveCanMonitorExplicitlyRefused
        fun currentResponders() = (scan?.respondingEcuAddresses ?: (_observedObdResponders.value +
            FunctionalTestPlanner.currentResponders(_functionalTestState.value, epoch, profile.vin))).distinct().sorted()
        fun current() = canResumeExport(account, owner) && hasPremiumLicense() &&
            currentResponders() == responders && _connectionGeneration.value == epoch && _vehicle.value == profile &&
            _adapter.value == adapter && _obdScanReport.value === scan &&
            passiveMonitorRefused == (commandChannel && obdManager.passiveCanMonitorExplicitlyRefused) &&
            _modules.value == topology && !_isObdScanning.value &&
            _observedStandardVin.value == observedVin
        if (!current() || (topology.isEmpty() && responders.isEmpty())) return
        val timestamp = System.currentTimeMillis()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                check(current())
                val json = JSONObject().apply {
                    put("schema", "camarodiag-ecu-inventory-v1")
                    put("exportedAtMillis", timestamp)
                    put("selectedVin", profile.vin)
                    put("observedVin", observedVin ?: JSONObject.NULL)
                    put("adapter", adapter.deviceName)
                    put("simulated", simulated)
                    put("connectionGeneration", epoch)
                    put("readOnly", true)
                    put("completeVehicleCoverageVerified", false)
                    put("adapterCanNegotiation", JSONObject().apply {
                        put("physicalObdChannelAvailable", commandChannel)
                        put("canHeadersAccepted", adapter.supportsCanHeaders)
                        put("rawCanTransmissionCandidate", !simulated && adapter.supportsCanTransmit)
                        put("reportedElmProtocol", adapter.reportedElmProtocol ?: JSONObject.NULL)
                        put("passiveMonitorCandidates", JSONArray(passiveCandidates))
                        put("passiveMonitorExplicitlyRefused", passiveMonitorRefused)
                        put("passiveMonitorCapability", if (passiveMonitorRefused) "COMMAND_REJECTED"
                            else if (passiveCandidates.isNotEmpty()) "CANDIDATE_ONLY" else "UNAVAILABLE")
                        put("rawCanCaptureVerifiedByThisExport", false)
                        put("scope", "adapter-negotiation-only; not an ECU discovery or CAN capture")
                        put("probeReplies", JSONArray(adapter.rawProbeLog.take(32).map { it.take(384) }))
                    })
                    put("responders", JSONArray(responders.distinct().sorted().map { address ->
                        JSONObject().apply {
                            put("address", address)
                            put("source", if (simulated) "simulation" else "standard-diagnostic-observation")
                            put("oemIdentityVerified", false)
                            scan?.mode09IdentityEvidence?.let { fields ->
                                fun addField(type: Int, name: String) {
                                    val field = fields[type] ?: return
                                    field.recordsByResponder[address]?.let { put(name, JSONArray(it)) }
                                    if (address in field.unresolvedResponders) put(name + "Unresolved", true)
                                }
                                addField(0x0A, "declaredEcuNames")
                                addField(0x04, "calibrationIds")
                                addField(0x06, "cvns")
                            }
                            scan?.supportedPidsByResponder?.get(address)?.let {
                                put("supportedPids", JSONArray(it.sorted()))
                            }
                        }
                    }))
                    put("topology", JSONArray(topology.map { module ->
                        JSONObject().apply {
                            put("id", module.id)
                            put("shortName", module.shortName)
                            put("nameEn", module.nameEn)
                            put("nameFr", module.nameFr)
                            put("bus", module.bus.name)
                            put("pinout", module.bus.pinout)
                            put("txHeader", module.txHeader)
                            put("rxHeader", module.rxHeader)
                            put("status", module.status.name)
                            put("notes", module.notesEn)
                        }
                    }))
                    put("unattributedMode09EcuNames", JSONArray(
                        scan?.mode09IdentityEvidence?.get(0x0A)?.unattributedValues ?: scan?.ecuNames.orEmpty()))
                    put("unattributedCalibrationIds", JSONArray(
                        scan?.mode09IdentityEvidence?.get(0x04)?.unattributedValues ?: scan?.calibrationIds.orEmpty()))
                    put("unattributedCvns", JSONArray(
                        scan?.mode09IdentityEvidence?.get(0x06)?.unattributedValues ?: scan?.calibrationVerificationNumbers.orEmpty()))
                    put("mode09HeaderlessObservations", JSONObject().apply {
                        scan?.mode09IdentityEvidence?.forEach { (type, field) ->
                            put("%02X".format(java.util.Locale.ROOT, type), JSONArray(field.headerlessValues))
                        }
                    })
                    // Preserve Mode 09-only responders even when they did not
                    // answer the initial functional Mode 01 discovery.
                    put("mode09IdentityEvidence", JSONObject().apply {
                        scan?.mode09IdentityEvidence?.toSortedMap()?.forEach { (type, field) ->
                            put("%02X".format(java.util.Locale.ROOT, type), JSONObject().apply {
                                put("recordsByResponder", JSONObject().apply {
                                    field.recordsByResponder.toSortedMap().forEach { (address, records) ->
                                        put(address, JSONArray(records))
                                    }
                                })
                                put("unresolvedResponders", JSONArray(field.unresolvedResponders.sorted()))
                                put("headerlessResponse", field.headerlessResponse ?: JSONObject.NULL)
                                put("physicalAttributionIncomplete", field.physicalAttributionIncomplete)
                                put("physicalResponse", field.physicalResponse ?: JSONObject.NULL)
                                put("rawAttempts", JSONArray(field.rawAttempts))
                                put("unattributedValues", JSONArray(field.unattributedValues))
                                put("oemIdentityVerified", false)
                            })
                        }
                    })
                }
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_ECU_inventory_$timestamp.json", "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS, beforePublish = { check(current()) }) {
                    it.write(json.toString(2).toByteArray(Charsets.UTF_8))
                }
                if (current()) _obdScanMessage.value = localizedContext.getString(R.string.modules_export_success, path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _obdScanMessage.value = localizedContext.getString(R.string.modules_export_failed)
            }
        }
    }

    fun exportFullObdScan(report: ObdScanReport) {
        if (!requirePremiumLicense() || _obdScanReport.value !== report) return
        val owner = authenticatedAccountUid ?: return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        fun current() = canResumeExport(account, owner) && hasPremiumLicense() &&
            connection == connectionAttemptGeneration && _obdScanReport.value === report && !_isObdScanning.value
        viewModelScope.launch(Dispatchers.IO) {
            try {
                check(current())
                val json = ObdScanJsonExport.encode(report, System.currentTimeMillis())
                val path = CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_OBD_scan_${System.currentTimeMillis()}.json", "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS, beforePublish = { check(current()) }) {
                    it.write(json.toByteArray(Charsets.UTF_8))
                }
                if (current()) _obdScanMessage.value = localizedContext.getString(R.string.obd_export_full_scan_success, path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _obdScanMessage.value = localizedContext.getString(R.string.obd_export_full_scan_failed)
            }
        }
    }

    fun canStopFullObdScan(): Boolean =
        _isObdScanning.value && fullObdScanJob?.isActive == true

    /** Cancel only the standard OBD scan. Keep the job reservation until the
     * adapter/session cleanup has finished; never cancel a different campaign. */
    fun stopFullObdScan() {
        val job = fullObdScanJob ?: return
        if (!_isObdScanning.value || !job.isActive) return
        _obdScanMessage.value = localizedContext.getString(R.string.control_scan_cancelled)
        job.cancel()
    }

    fun runFullObdScan() {
        if (!requirePremiumLicense()) {
            _obdScanMessage.value = _connectionMessage.value
            return
        }
        if (fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || _isObdScanning.value || fullObdScanJob?.isCompleted==false ||
            nativeFunctionalCleanup?.isCompleted==false || functionalTestJob?.isCompleted==false ||
            enhancedUdsJob?.isCompleted==false || mileageAuditJob?.isCompleted==false ||
            connectionAttemptJob?.isCompleted==false || canMonitorJob?.isCompleted==false ||
            canRequestJob?.isCompleted==false || detachedCanMonitorJob?.isCompleted==false ||
            detachedCanRequestJob?.isCompleted==false || _liveCanMonitorState.value.isDoIpActive) {
            _obdScanMessage.value=localizedContext.getString(R.string.can_sniffer_busy)
            return
        }
        val generation=++fullObdScanGeneration
        val startedGeneration = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val selectedVehicle = _vehicle.value
        val selectedVin = selectedVehicle.vin
        val profile=currentSimulationProfile
        fun current() = generation==fullObdScanGeneration &&
            isCurrentAccountGeneration(startedGeneration) && hasPremiumLicense() &&
            connection == connectionAttemptGeneration && selectedVehicle == _vehicle.value &&
            profile==currentSimulationProfile
        fun guard(){if(!current())throw CancellationException("OBD scan context changed")}
        fullObdScanJob=viewModelScope.launch {
            if (!current()) return@launch
            if (!obdManager.isSimulationActive && !obdManager.isStandardObdReadAvailable()) {
                _obdScanReport.value = null
                _obdScanMessage.value = if (obdManager.isJ2534BridgeConnected())
                    localizedContext.getString(R.string.msg_full_scan_j2534_only)
                else localizedContext.getString(R.string.msg_full_scan_adapter_required)
                return@launch
            }
            if (_isObdScanning.value) return@launch
            _isObdScanning.value = true
            _obdScanReport.value = null
            _obdScanMessage.value = null
            try {
                val report = if (obdManager.isSimulationActive) {
                    obdManager.createSimulatedObd2FeatureEngine().fullReadOnlyScan()
                } else if (obdManager.isJ2534StandardObdAvailable()) {
                    obdManager.fullJ2534StandardObdScan(::guard)
                } else {
                    obdManager.withScopedObdCommandSession(::guard) { engine ->
                        engine.fullReadOnlyScan()
                    }
                }
                if (!current()) return@launch
                _obdScanReport.value = report
                if (!obdManager.isSimulationActive && !obdManager.isDemoMode) {
                    _observedStandardVin.value = VehicleVinMatcher.normalize(report.vin)
                    _observedObdResponders.value = report.respondingEcuAddresses.distinct().sorted()
                    if (!VehicleVinMatcher.admitsCamaroSpecificRead(selectedVin, report.vin))
                        _modules.value = emptyList()
                }
                if (!obdManager.isSimulationActive && !obdManager.isDemoMode && report.vin != null &&
                    !VehicleVinMatcher.admitsCamaroSpecificRead(selectedVin, report.vin)) {
                    _modules.value = emptyList()
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(ecuVinResponse = report.vin.orEmpty(),
                        physicalEcmVinMode09Matched = false,
                        ecuIdentityFromSimulation = false, vinComparison = VehicleVinMatcher.compare(selectedVin, report.vin),
                        vinModelYear = VehicleVinMatcher.modelYearFromVin(report.vin))
                }
                if (report.physicalCanResponder == null &&
                    com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(report.vin) &&
                    com.camarodiag.gen5.domain.model.VehicleVinMatcher.normalize(selectedVin) == report.vin) {
                    _modules.value = CamaroUdsProtocol.applyStandardObdDiscovery(
                        topology = _modules.value,
                        respondingAddresses = report.respondingEcuAddresses
                    )
                }
                val allDtcs = report.confirmedDtcs + report.pendingDtcs + report.permanentDtcs
                if (obdManager.isSimulationActive) {
                    _dtcs.value = mapObdDtcs(allDtcs)
                } else {
                    replaceStandardDtcRecords(allDtcs, report.unavailableDtcModes)
                }
                _dtcScanNotice.value = if (obdManager.isSimulationActive)
                    localizedContext.getString(R.string.msg_dtc_simulated_lfx)
                else unavailableDtcNotice(report.unavailableDtcModes).orEmpty()
                _obdScanMessage.value = if (obdManager.isSimulationActive) {
                    localizedContext.getString(R.string.msg_full_scan_simulation_complete, report.supportedPids.size, allDtcs.size)
                } else {
                    listOfNotNull(
                        localizedContext.getString(R.string.msg_full_scan_complete, report.supportedPids.size, allDtcs.size),
                        unavailableDtcNotice(report.unavailableDtcModes)
                    ).joinToString("\n")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    // A transport failure may replace the diagnostic context itself.
                    // Do not publish a stale scan error in the replacement session.
                    if (current()) _obdScanMessage.value = localizedContext.getString(R.string.msg_full_scan_failed)
                }
            } finally {
                // An old scan finishing after account switch must not reset
                // the busy state of a new scan already started for that user.
                if (generation==fullObdScanGeneration) {
                    _isObdScanning.value = false
                }
            }
        }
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

    private fun refreshTopologyAndDefaults(runInitialScans: Boolean = false) {
        _modules.value = if (_observedStandardVin.value != null && !hasMatchingPhysicalCamaro())
            emptyList() else CamaroUdsProtocol.buildTopology(_vehicle.value, _adapter.value)
        if (runInitialScans && obdManager.isObdCommandChannelAvailable) {
            // Read the ECU VIN immediately after a successful OBD connection so that
            // the selected vehicle profile can be checked before the user starts diagnosis.
            // Keep this request ahead of the initial scans to avoid competing for the ELM channel.
            val account = accountSessionGeneration
            val connection = connectionAttemptGeneration
            val request = ++calibrationIdentityGeneration
            val profile = _vehicle.value
            fun current() = account == accountSessionGeneration && connection == connectionAttemptGeneration &&
                request == calibrationIdentityGeneration && profile == _vehicle.value
            viewModelScope.launch {
                if (!current()) return@launch
                try {
                    val sourceWasSimulated = obdManager.isSimulationActive || obdManager.isDemoMode
                    val identity = obdManager.withObdCommandSession { engine -> engine.readEcuIdentification() }
                    if (!current()) return@launch
                    val comparison = VehicleVinMatcher.compare(profile.vin, identity.vin)
                    if (!sourceWasSimulated && !obdManager.isSimulationActive && !obdManager.isDemoMode) {
                        _observedStandardVin.value = VehicleVinMatcher.normalize(identity.vin)
                        _observedObdResponders.value = identity.respondingEcuAddresses.distinct().sorted()
                        if (!VehicleVinMatcher.admitsCamaroSpecificRead(profile.vin, identity.vin))
                            _modules.value = emptyList()
                    }
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        ecuVinResponse = identity.vin.orEmpty(),
                        physicalEcmVinMode09Matched =
                            com.camarodiag.gen5.data.obd.GmlanMode09Admission.physicallyAttributedEcmVin(
                                identity, profile.vin,
                                !sourceWasSimulated && !obdManager.isDemoMode && !obdManager.isSimulationActive
                            ),
                        ecuIdentityFromSimulation = sourceWasSimulated ||
                        obdManager.isSimulationActive || obdManager.isDemoMode,
                        vinComparison = comparison,
                        vinModelYear = VehicleVinMatcher.modelYearFromVin(identity.vin),
                        ecuNameResponse = identity.ecuNames.joinToString("\n"),
                        respondingEcuAddresses = identity.respondingEcuAddresses,
                        calibrationIdResponse = identity.calibrationIds.joinToString("\n"),
                        cvnResponse = identity.calibrationVerificationNumbers.joinToString("\n")
                    )
                    // Do not automatically interpret or audit data against the wrong saved vehicle.
                    // The user can resolve the mismatch first, then start diagnostics explicitly.
                    if (comparison?.matches == true && VehicleVinMatcher.isCamaroCandidate(identity.vin)) {
                        scanDtcs()
                        runMileageAudit()
                    } else if (!sourceWasSimulated && identity.vin != null && !VehicleVinMatcher.isCamaroCandidate(identity.vin)) {
                        _modules.value = emptyList()
                        _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_non_camaro_vin)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (!current()) return@launch
                    val connectionLost = ObdTransportFailurePolicy.isConnectionLoss(error)
                    if (connectionLost) reportConnectionLoss(error)
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                        ecuIdentityFromSimulation = false,
                        vinComparison = null,
                        vinModelYear = null,
                        ecuNameResponse = "",
                        respondingEcuAddresses = emptyList(),
                        calibrationIdResponse = "",
                        cvnResponse = ""
                    )
                    // Identification failed: do not automatically run Camaro-specific scans.
                }
            }
        }
    }

    private fun startLiveTelemetryLoop() {
        viewModelScope.launch {
            var tick = 0.0
            var consecutiveFailures = 0
            var activeTelemetryBatch = 0
            val histories = mutableMapOf<String, ArrayDeque<Double>>()
            var sensorRecency = LiveSignalRecency()
            var lastEvidenceGeneration = -1L
            var batchEvidenceGeneration = -1L
            var liveSources = com.camarodiag.gen5.data.obd.StableLivePidSources()
            var lastReadResponder: String? = null
            val signalSources = mutableMapOf<String, String>()

            fun push(id: String, value: Double): List<Double> {
                lastReadResponder?.let { signalSources[id] = it }
                val queue = histories.getOrPut(id) { ArrayDeque() }
                if (queue.size >= 24) queue.removeFirst()
                queue.addLast(value)
                return queue.toList()
            }

            suspend fun read(pid: String): IntArray? {
                val pidValue = pid.toIntOrNull(16)
                    ?: throw IllegalArgumentException("PID OBD invalide : $pid")
                // Spread the supported PID catalogue across four polling batches. This avoids
                // flooding slower ELM327 adapters with every optional sensor on each refresh.
                if (pidValue % 4 != activeTelemetryBatch) return null
                if (batchEvidenceGeneration != liveEvidenceGeneration) return null
                val observations = obdManager.readMode01PidObservationsIfSupported(pidValue)
                if (batchEvidenceGeneration != liveEvidenceGeneration) return null
                // Generic live data may come from an explicitly selected
                // secondary ECU even on a Camaro; fuel analysis has its own
                // primary powertrain restriction. Only advertised responders
                // may contribute when the transport knows their PID bitmaps.
                val observation = liveSources.select(pidValue, observations)
                lastReadResponder = observation?.responder
                return observation?.bytes?.toIntArray()
            }

            while (currentCoroutineContext().isActive) {
                if (_isStreamingLive.value && connectionAttemptJob?.isActive != true) {
                    batchEvidenceGeneration = liveEvidenceGeneration
                    if (lastEvidenceGeneration != batchEvidenceGeneration) {
                        histories.clear()
                        sensorRecency = LiveSignalRecency()
                        liveSources = com.camarodiag.gen5.data.obd.StableLivePidSources()
                        signalSources.clear()
                        lastReadResponder = null
                        lastEvidenceGeneration = batchEvidenceGeneration
                    }
                    activeTelemetryBatch = (activeTelemetryBatch + 1) % 4
                    var valuesForRecording = emptyList<LivePidValue>()
                    try {
                        when {
                            obdManager.isSimulationActive -> {
                                tick += 0.35
                                val rpm = (740.0 + sin(tick) * 45.0 + Random.nextDouble(-12.0, 12.0)).coerceAtLeast(620.0)
                                val coolantC = (91.0 + sin(tick * 0.2) * 2.5).coerceIn(85.0, 104.0)
                                val oilKpa = (245.0 + sin(tick * 0.8) * 18.0).coerceIn(180.0, 380.0)
                                val stft = (1.6 + sin(tick * 0.6) * 2.1).coerceIn(-6.0, 6.0)
                                val voltage = 14.1 + sin(tick * 0.3) * 0.15
                                _livePids.value = listOf(
                                    LivePidValue("RPM", "Engine Speed (DEMO)", "Régime moteur (DÉMO)", rpm, "tr/min", rpm, "RPM", 600.0, 7000.0, push("RPM", rpm)),
                                    LivePidValue("ECT", "Coolant Temp (DEMO)", "Temp. liquide (DÉMO)", coolantC, "°C", coolantC * 1.8 + 32.0, "°F", 40.0, 120.0, push("ECT", coolantC)),
                                    LivePidValue("OIL", "Oil Pressure (DEMO)", "Pression huile (DÉMO)", oilKpa, "kPa", oilKpa * 0.145038, "PSI", 100.0, 500.0, push("OIL", oilKpa)),
                                    LivePidValue("STFT", "Short Term Fuel Trim B1 (DEMO)", "Correction carburant B1 (DÉMO)", stft, "%", stft, "%", -6.0, 6.0, push("STFT", stft)),
                                    LivePidValue("BAT", "Control Module Voltage (DEMO)", "Tension calculateur (DÉMO)", voltage, "V", voltage, "V", 11.5, 15.2, push("BAT", voltage))
                                )
                                valuesForRecording = _livePids.value
                                _liveTelemetryMessage.value = localizedContext.getString(R.string.msg_live_simulation_active)
                            }
                            obdManager.isDemoMode -> {
                                _livePids.value = emptyList()
                                _liveTelemetryMessage.value = localizedContext.getString(R.string.msg_live_no_adapter)
                            }
                            !obdManager.isStandardObdReadAvailable() -> {
                                _livePids.value = emptyList()
                                _liveTelemetryMessage.value = localizedContext.getString(R.string.msg_live_j2534_only)
                            }
                            else -> {
                                val values = mutableListOf<LivePidValue>()
                                read("0C")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = (b[0] * 256 + b[1]) / 4.0
                                    values += LivePidValue("RPM", "Engine Speed", "Régime moteur", v, "tr/min", v, "RPM", 0.0, 7000.0, push("RPM", v))
                                }
                                read("05")?.firstOrNull()?.let { b ->
                                    val v = (b - 40).toDouble()
                                    values += LivePidValue("ECT",
                                        if (b == 0 || b == 255) "Coolant Temperature (encoding limit)" else "Coolant Temperature",
                                        if (b == 0 || b == 255) "Température liquide (limite de codage)" else "Température liquide", v, "°C", v * 1.8 + 32.0, "°F", -40.0, 215.0, push("ECT", v))
                                }
                                read("0D")?.firstOrNull()?.let { b ->
                                    val v = b.toDouble()
                                    values += LivePidValue("SPD", "Vehicle Speed", "Vitesse véhicule", v, "km/h", v / 1.609344, "mph", 0.0, 255.0, push("SPD", v))
                                }
                                read("11")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("TPS", "Throttle Position", "Position papillon", v, "%", v, "%", 0.0, 100.0, push("TPS", v))
                                }
                                read("04")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("LOAD", "Calculated Engine Load", "Charge moteur calculée", v, "%", v, "%", 0.0, 100.0, push("LOAD", v))
                                }
                                read("0B")?.firstOrNull()?.let { b ->
                                    val v = b.toDouble()
                                    values += LivePidValue("MAP", "Intake Manifold Pressure", "Pression collecteur admission", v, "kPa", v * 0.145038, "PSI", 0.0, 255.0, push("MAP", v))
                                }
                                read("0F")?.firstOrNull()?.let { b ->
                                    val v = (b - 40).toDouble()
                                    values += LivePidValue("IAT",
                                        if (b == 0 || b == 255) "Intake Air Temperature (encoding limit)" else "Intake Air Temperature",
                                        if (b == 0 || b == 255) "Température air admission (limite de codage)" else "Température air admission", v, "°C", v * 1.8 + 32.0, "°F", -40.0, 215.0, push("IAT", v))
                                }
                                read("10")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = (b[0] * 256 + b[1]) / 100.0
                                    values += LivePidValue("MAF", "Mass Air Flow", "Débit massique d'air", v, "g/s", v * 0.002205, "lb/s", 0.0, 655.35, push("MAF", v))
                                }
                                read("06")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 128.0 - 100.0
                                    values += LivePidValue("STFT", "Short Term Fuel Trim B1", "Correction carburant court terme B1", v, "%", v, "%", -100.0, 99.2, push("STFT", v))
                                }
                                read("07")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 128.0 - 100.0
                                    values += LivePidValue("LTFT", "Long Term Fuel Trim B1", "Correction carburant long terme B1", v, "%", v, "%", -100.0, 99.2, push("LTFT", v))
                                }
                                read("08")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 128.0 - 100.0
                                    values += LivePidValue("STFT_B2", "Short Term Fuel Trim B2", "Correction carburant court terme B2", v, "%", v, "%", -100.0, 99.2, push("STFT_B2", v))
                                }
                                read("09")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 128.0 - 100.0
                                    values += LivePidValue("LTFT_B2", "Long Term Fuel Trim B2", "Correction carburant long terme B2", v, "%", v, "%", -100.0, 99.2, push("LTFT_B2", v))
                                }
                                // SAE J1979 Mode 01 PID 0x52: ethanol fuel percentage (A * 100 / 255).
                                // This is reported only when the ECU advertises/supports the PID; trims are not an ethanol sensor.
                                CamaroUdsProtocol.decodeEthanolPercent(read("52"))?.let { ethanolPercent ->
                                    values += LivePidValue(
                                        "ETHANOL",
                                        "Ethanol content (SAE PID 0x52)",
                                        "Teneur en éthanol (PID SAE 0x52)",
                                        ethanolPercent,
                                        "%",
                                        ethanolPercent,
                                        "%",
                                        0.0,
                                        100.0,
                                        push("ETHANOL", ethanolPercent)
                                    )
                                }
                                read("0A")?.firstOrNull()?.let { b ->
                                    val v = b * 3.0
                                    values += LivePidValue("FUEL_PRESS", "Fuel Pressure", "Pression carburant", v, "kPa", v * 0.145038, "PSI", 0.0, 765.0, push("FUEL_PRESS", v))
                                }
                                read("0E")?.firstOrNull()?.let { b ->
                                    val v = b / 2.0 - 64.0
                                    values += LivePidValue("TIMING", "Ignition Timing Advance", "Avance à l'allumage", v, "°", v, "°", -64.0, 63.5, push("TIMING", v))
                                }
                                read("14")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = b[0] / 200.0
                                    values += LivePidValue("O2_B1S1", "Oxygen Sensor B1S1 Voltage", "Sonde lambda B1S1 - tension", v, "V", v, "V", 0.0, 1.275, push("O2_B1S1", v))
                                }
                                read("15")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = b[0] / 200.0
                                    values += LivePidValue("O2_B1S2", "Oxygen Sensor B1S2 Voltage", "Sonde lambda B1S2 - tension", v, "V", v, "V", 0.0, 1.275, push("O2_B1S2", v))
                                }
                                read("16")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = b[0] / 200.0
                                    values += LivePidValue("O2_B1S3", "Oxygen Sensor B1S3 Voltage", "Sonde lambda B1S3 - tension", v, "V", v, "V", 0.0, 1.275, push("O2_B1S3", v))
                                }
                                read("17")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = b[0] / 200.0
                                    values += LivePidValue("O2_B1S4", "Oxygen Sensor B1S4 Voltage", "Sonde lambda B1S4 - tension", v, "V", v, "V", 0.0, 1.275, push("O2_B1S4", v))
                                }
                                // Two-bank SAE J1979 wideband voltage family:
                                // 24/25 = B1S1/B1S2, 28/29 = B2S1/B2S2.
                                for ((pid, id) in listOf(
                                    "24" to "WBO2_B1S1", "25" to "WBO2_B1S2",
                                    "28" to "WBO2_B2S1", "29" to "WBO2_B2S2"
                                )) {
                                    CamaroUdsProtocol.decodeWidebandLambda(read(pid))?.let { v ->
                                        values += LivePidValue(id, id, id, v, "λ", v, "λ",
                                            0.0, 2.0, push(id, v))
                                    }
                                }
                                // The current family is distinct: 34/35 = B1, 38/39 = B2.
                                // Do not pass these amperage readings off as voltage data.
                                for ((pid, id) in listOf(
                                    "34" to "WBO2_I_B1S1", "35" to "WBO2_I_B1S2",
                                    "38" to "WBO2_I_B2S1", "39" to "WBO2_I_B2S2"
                                )) {
                                    CamaroUdsProtocol.decodeWidebandCurrent(read(pid))?.let { v ->
                                        values += LivePidValue(id, id, id, v, "mA", v, "mA",
                                            -128.0, 128.0, push(id, v))
                                    }
                                }
                                CamaroUdsProtocol.decodeAbsoluteLoadPercent(read("43"))?.let { v ->
                                    // Graph-scale ceiling is not the SAE encoded maximum (25700%). 
                                    // Keep normal engine-load changes visible without clipping measured values.
                                    values += LivePidValue("ABS_LOAD", "Absolute Engine Load", "Charge moteur absolue", v, "%", v, "%", 0.0, maxOf(300.0, v * 1.2), push("ABS_LOAD", v))
                                }
                                CamaroUdsProtocol.decodeCommandedEquivalenceRatio(read("44"))?.let { v ->
                                    values += LivePidValue("EQ_RATIO", "Commanded Equivalence Ratio", "Rapport d'équivalence demandé", v, "λ", v, "λ", 0.0, 2.0, push("EQ_RATIO", v))
                                }
                                read("45")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("REL_TPS", "Relative Throttle Position", "Position relative du papillon", v, "%", v, "%", 0.0, 100.0, push("REL_TPS", v))
                                }
                                read("46")?.firstOrNull()?.let { b ->
                                    val v = (b - 40).toDouble()
                                    values += LivePidValue("AMBIENT",
                                        if (b == 0 || b == 255) "Ambient Air Temperature (encoding limit)" else "Ambient Air Temperature",
                                        if (b == 0 || b == 255) "Température ambiante (limite de codage)" else "Température ambiante", v, "°C", v * 1.8 + 32.0, "°F", -40.0, 215.0, push("AMBIENT", v))
                                }
                                read("47")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("ABS_TPS_B", "Absolute Throttle Position B", "Position absolue papillon B", v, "%", v, "%", 0.0, 100.0, push("ABS_TPS_B", v))
                                }
                                read("48")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("ABS_TPS_C", "Absolute Throttle Position C", "Position absolue papillon C", v, "%", v, "%", 0.0, 100.0, push("ABS_TPS_C", v))
                                }
                                read("49")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("APP_D", "Accelerator Pedal Position D", "Position pédale accélérateur D", v, "%", v, "%", 0.0, 100.0, push("APP_D", v))
                                }
                                read("4A")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("APP_E", "Accelerator Pedal Position E", "Position pédale accélérateur E", v, "%", v, "%", 0.0, 100.0, push("APP_E", v))
                                }
                                read("4B")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("APP_F", "Accelerator Pedal Position F", "Position pédale accélérateur F", v, "%", v, "%", 0.0, 100.0, push("APP_F", v))
                                }
                                read("4C")?.firstOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("CMD_TPS", "Commanded Throttle Actuator", "Commande actionneur papillon", v, "%", v, "%", 0.0, 100.0, push("CMD_TPS", v))
                                }
                                read("42")?.takeIf { it.size >= 2 }?.let { b ->
                                    val v = (b[0] * 256 + b[1]) / 1000.0
                                    values += LivePidValue("BAT", "Control Module Voltage", "Tension calculateur", v, "V", v, "V", 9.0, 16.0, push("BAT", v))
                                }
                                read("A6")?.takeIf { it.size == 4 }?.let { b ->
                                    val km = b.fold(0L) { acc, byte -> (acc shl 8) or byte.toLong() } / 10.0
                                    values += LivePidValue("ODOMETER", "OBD total odometer (PID A6)",
                                        "Kilométrage total OBD (PID A6)", km, "km",
                                        km / 1.609344, "mi", 0.0, maxOf(1.0, km * 1.05), push("ODOMETER", km))
                                }
                                read("5B")?.singleOrNull()?.let { b ->
                                    val v = b * 100.0 / 255.0
                                    values += LivePidValue("HYBRID_BAT_LIFE",
                                        "Reported traction battery remaining (PID 5B)",
                                        "Niveau restant déclaré batterie de traction (PID 5B)",
                                        v, "%", v, "%", 0.0, 100.0, push("HYBRID_BAT_LIFE", v))
                                }
                                if (batchEvidenceGeneration != liveEvidenceGeneration) continue
                                val attributedValues = values.map { value ->
                                    val source = signalSources[value.id]
                                    if (source == null) value else value.copy(
                                        labelEn = "${value.labelEn} [${source}]",
                                        labelFr = "${value.labelFr} [${source}]")
                                }
                                val mergedValues = _livePids.value.associateBy { it.id }.toMutableMap()
                                val now = System.currentTimeMillis()
                                attributedValues.forEach {
                                    mergedValues[it.id] = it
                                    sensorRecency.record(it.id, now)
                                }
                                _livePids.value = mergedValues.values.filter {
                                    sensorRecency.isRecent(it.id, now)
                                }
                                valuesForRecording = attributedValues
                                _liveTelemetryMessage.value = if (_livePids.value.isEmpty()) {
                                    localizedContext.getString(R.string.msg_live_no_pid_response)
                                } else {
                                    null
                                }
                            }
                        }
                        if (batchEvidenceGeneration == liveEvidenceGeneration) {
                            _detectedLiveSensors.value = LiveSensorCatalog.mergeObserved(
                                _detectedLiveSensors.value,
                                valuesForRecording.map { LiveSensorDefinition(it.id, it.labelEn, it.labelFr) }
                            )
                            captureLiveTelemetrySample(valuesForRecording)
                        }
                        consecutiveFailures = 0
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (batchEvidenceGeneration != liveEvidenceGeneration) continue
                        val connectionLost = ObdTransportFailurePolicy.isConnectionLoss(error)
                        if (connectionLost) {
                            // A physical disconnect stops polling; retain the dedicated
                            // connection-loss message instead of displaying a generic PID error.
                            reportConnectionLoss(error)
                        } else {
                            consecutiveFailures++
                            _liveTelemetryMessage.value =
                                localizedContext.getString(R.string.msg_live_read_failed)
                            if (_liveRecordingState.value.isRecording) {
                                stopLiveRecording()
                                _liveRecordingState.value = _liveRecordingState.value.copy(
                                    message = localizedContext.getString(R.string.msg_live_recording_stopped)
                                )
                            }
                        }
                    }
                }

                val pauseMs = when {
                    obdManager.isSimulationActive -> 450L
                    consecutiveFailures == 0 -> 900L
                    else -> (900L * (1L shl consecutiveFailures.coerceAtMost(3))).coerceAtMost(5_000L)
                }
                delay(pauseMs)
            }
        }
    }

    override fun onCleared() {
        OwnerObdServiceGate.cancel(ownerObdSimulator,clear=true)
        nextConnectionGeneration()
        val activeJobs = listOfNotNull(
            canMonitorJob, canRequestJob, detachedCanMonitorJob,
            detachedCanRequestJob, connectionAttemptJob, bluetoothDiscoveryJob
        )
            .distinct()
        canMonitorJob = null
        canRequestJob = null
        detachedCanMonitorJob = null
        detachedCanRequestJob = null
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
