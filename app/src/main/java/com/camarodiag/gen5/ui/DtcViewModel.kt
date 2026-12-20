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

/** Owns standard and enhanced trouble-code inventory and clear readback. */
internal class DtcViewModel(private val host: MainViewModel) : ViewModel() {
    internal val _dtcs = MutableStateFlow<List<DiagnosticDtc>>(emptyList())
    val dtcs: StateFlow<List<DiagnosticDtc>> = _dtcs.asStateFlow()
    internal val _dtcScanNotice = MutableStateFlow<String?>(null)
    val dtcScanNotice = _dtcScanNotice.asStateFlow()

    internal fun replaceScopedUdsDtcs(moduleId: String, records: List<DiagnosticDtc>, current: () -> Boolean) {
        return with(this@DtcViewModel.host) {
        _dtcs.update { old -> if (current()) old.filterNot { it.module == moduleId } + records else old }
    
        }
    }

    fun scanDtcs() {
        return with(this@DtcViewModel.host) {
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
    }

    internal fun replaceStandardDtcRecords(records: List<ObdDtc>, unavailableModes: Set<Int>) {
        return with(this@DtcViewModel.host) {
        val module = obdManager.standardObdDtcModule()
        _dtcs.value = StandardObdDtcInventory.replace(_dtcs.value, mapObdDtcs(records), module, unavailableModes)
    
        }
    }

    internal fun unavailableDtcNotice(modes: Set<Int>): String? = with(this@DtcViewModel.host) { modes.takeIf { it.isNotEmpty() }?.let {
            localizedContext.getString(R.string.obd_data_unavailable) + ": OBD " +
                it.sorted().joinToString(" / ") { mode -> "%02X".format(java.util.Locale.ROOT, mode) }
        } }

    internal fun mapObdDtcs(records: List<ObdDtc>): List<DiagnosticDtc> = with(this@DtcViewModel.host) { records.distinctBy { it.code to it.status }.map { dtc ->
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
        } }

    internal fun standardDtcDescription(code: String, isFr: Boolean): String {
        return with(this@DtcViewModel.host) {
        val entry = DtcCatalogRegistry.genericDescription(code)
            ?: return if (isFr) {
                "Description normalisée indisponible ; vérifier la documentation du constructeur correspondant au VIN et au calculateur."
            } else {
                "Generic description unavailable; check manufacturer service information for this VIN and reporting ECU."
            }
        return if (isFr) entry.second else entry.first
    
        }
    }

    private var clearJob: Job? = null

    fun clearDtcs(
        approval: EcuWriteConsentFlow.Approval,
        confirmedConnection: Long,
        confirmedVehicle: VehicleProfile
    ) {
        return with(this@DtcViewModel.host) {
        require(approval.warningAcknowledged && approval.confirmedYes) {
            "The ECU write warning OK and subsequent YES are required."
        }
        // The warning, YES and eventual command must refer to exactly the
        // same connection and vehicle identity, including VIN/profile changes.
        if (confirmedConnection != connectionAttemptGeneration ||
            confirmedVehicle != _vehicle.value) return
        if (clearJob?.isActive == true || _isBusy.value || diagnosticAdmissionBlocked()) {
            val message = localizedContext.getString(R.string.msg_dtc_clear_busy)
            _connectionMessage.value = message
            _dtcScanNotice.value = message
            return
        }
        val account = accountSessionGeneration
        val connection = confirmedConnection
        fun current() = isCurrentAccountGeneration(account) &&
            connection == connectionAttemptGeneration &&
            confirmedVehicle == _vehicle.value
        clearJob = viewModelScope.launch {
            if (!current()) return@launch
            beginBusyOperation()
            try {
                if (obdManager.isSimulationActive) {
                    _dtcs.value = emptyList()
                    _connectionMessage.value = localizedContext.getString(R.string.msg_dtc_demo_cleared)
                    _dtcScanNotice.value = _connectionMessage.value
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
                    _dtcScanNotice.value = _connectionMessage.value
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
            } catch (error: com.camarodiag.gen5.data.obd.ObdClearReadbackException) {
                if (current()) {
                    reportConnectionLoss(error.cause ?: error)
                    _connectionMessage.value = localizedContext.getString(R.string.msg_dtc_clear_readback_failed)
                    _dtcScanNotice.value = _connectionMessage.value
                }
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
    }

    internal fun publishClearReadback(snapshot: com.camarodiag.gen5.data.obd.PhysicalObdDtcSnapshot) {
        return with(this@DtcViewModel.host) {
        replaceStandardDtcRecords(snapshot.records, snapshot.unavailableModes)
        val message = localizedContext.getString(
            R.string.msg_dtc_clear_readback,
            snapshot.confirmed?.size?.toString() ?: localizedContext.getString(R.string.obd_not_available),
            snapshot.pending?.size?.toString() ?: localizedContext.getString(R.string.obd_not_available),
            snapshot.permanent?.size?.toString() ?: localizedContext.getString(R.string.obd_not_available)
        )
        val outcome = when (com.camarodiag.gen5.data.obd.StandardDtcClearAssessment.evaluate(snapshot)) {
            com.camarodiag.gen5.data.obd.StandardDtcClearAssessment.Outcome.ACTIVE_CODES_REMAIN -> R.string.dtc_clear_outcome_active
            com.camarodiag.gen5.data.obd.StandardDtcClearAssessment.Outcome.INCOMPLETE -> R.string.dtc_clear_outcome_incomplete
            com.camarodiag.gen5.data.obd.StandardDtcClearAssessment.Outcome.PERMANENT_ONLY -> R.string.dtc_clear_outcome_permanent
            com.camarodiag.gen5.data.obd.StandardDtcClearAssessment.Outcome.NO_CODES_REPORTED -> R.string.dtc_clear_outcome_empty
        }
        val notice = message + "\n" + localizedContext.getString(outcome)
        _connectionMessage.value = notice
        _dtcScanNotice.value = notice
    
        }
    }
}
