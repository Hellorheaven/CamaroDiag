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

/** Owns standard OBD scan state and operations. */
internal class ObdScanViewModel(private val host: MainViewModel) : ViewModel() {
    internal val _obdScanReport = MutableStateFlow<ObdScanReport?>(null)
    val obdScanReport: StateFlow<ObdScanReport?> = _obdScanReport.asStateFlow()

    internal val _obdScanMessage = MutableStateFlow<String?>(null)
    val obdScanMessage: StateFlow<String?> = _obdScanMessage.asStateFlow()

    internal val _isObdScanning = MutableStateFlow(false)
    val isObdScanning: StateFlow<Boolean> = _isObdScanning.asStateFlow()
    @Volatile internal var fullObdScanJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    @Volatile internal var fullObdScanGeneration=0L

    fun runNativeUsbObdScan(
        device: android.hardware.usb.UsbDevice,
        target: com.camarodiag.gen5.data.obd.CamaroDiagConnectorNativeCampaign.Target,
        keyUri: Uri, confirmedConnection: Long, confirmedVehicle: VehicleProfile
    ) {
        return with(host) {
        if (!requirePremiumLicense()) return
        runNativeUsbCampaign(device,target,keyUri,confirmedConnection,confirmedVehicle,true)
    
        }
    }

    fun exportFullObdScan(report: ObdScanReport) {
        return with(host) {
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
    }

    fun canStopFullObdScan(): Boolean = with(host) { _isObdScanning.value && fullObdScanJob?.isActive == true }

    fun stopFullObdScan() {
        return with(host) {
        val job = fullObdScanJob ?: return
        if (!_isObdScanning.value || !job.isActive) return
        _obdScanMessage.value = localizedContext.getString(R.string.control_scan_cancelled)
        job.cancel()
    
        }
    }

    fun runFullObdScan() {
        return with(host) {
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
    }
}
