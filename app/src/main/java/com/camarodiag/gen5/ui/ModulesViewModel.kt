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

/** Owns the predicted module topology and its read-only inventory. */
internal class ModulesViewModel(private val host: MainViewModel) : ViewModel() {
    internal val _modules = MutableStateFlow<List<EcuModule>>(emptyList())
    val modules: StateFlow<List<EcuModule>> = _modules.asStateFlow()

    fun exportModuleInventory(epoch: Long, scan: ObdScanReport?, topology: List<EcuModule>, responders: List<String>) {
        return with(this@ModulesViewModel.host) {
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
    }

    internal fun refreshTopologyAndDefaults(runInitialScans: Boolean = false) {
        return with(this@ModulesViewModel.host) {
        _modules.value = if (_observedStandardVin.value != null && !hasMatchingPhysicalCamaro())
            emptyList() else CamaroUdsProtocol.buildTopology(_vehicle.value, _adapter.value)
        if (runInitialScans && obdManager.isObdCommandChannelAvailable) {
            // Read the ECU VIN immediately after a successful OBD connection so that
            // the selected vehicle profile can be checked before the user starts diagnosis.
            // Keep this request ahead of the initial scans to avoid competing for the ELM channel.
            val account = accountSessionGeneration
            val connection = connectionAttemptGeneration
            val request = calibrationViewModel.nextCalibrationIdentityGeneration()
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
    }
}
