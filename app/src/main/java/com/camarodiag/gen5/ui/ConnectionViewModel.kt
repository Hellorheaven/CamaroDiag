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

/** Owns adapter selection, connection transitions and transport discovery. */
internal class ConnectionViewModel(private val host: MainViewModel) : ViewModel() {
    internal val _adapter = MutableStateFlow(AdapterCapabilities())
    val adapter = _adapter.asStateFlow()
    internal val _pairedDevices = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val pairedDevices = _pairedDevices.asStateFlow()
    internal val _usbDevices = MutableStateFlow<List<String>>(emptyList())
    val usbDevices = _usbDevices.asStateFlow()
    internal val _connectionMessage = MutableStateFlow<String?>(null)
    val connectionMessage = _connectionMessage.asStateFlow()
    @Volatile internal var connectionAttemptGeneration: Long = 0L
    internal val _connectionGeneration = MutableStateFlow(0L)
    internal var pendingUsbPermissionRetry: UsbPermissionReconnectPolicy.Pending? = null
    val connectionGeneration: StateFlow<Long> = _connectionGeneration.asStateFlow()

    @Volatile internal var connectionAttemptJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    internal var bluetoothDiscoveryJob: Job? = null

    /**
     * Connection changes invalidate these reads before the transport is reused.
     * Cancellation is asynchronous: wait until their scoped OBD/J2534 sessions
     * have completed cleanup, not merely until their UI busy flags are cleared.
     */
    private fun captureDiagnosticReadJobs(): List<Job> = listOfNotNull(
        host.fuelSnapshotJob, host.calibrationIdentityJob, host.gmlanIdentityJob,
        host.memoryCaptureJob, host.enhancedUdsJob, host.fullObdScanJob,
        host.mileageAuditJob, host.mileageHistoryRestoreJob,
        host.nativeFunctionalCleanup
    ).distinct()

    private suspend fun awaitDiagnosticReadCleanup(pending: List<Job>) {
        pending.forEach { it.join() }
    }

    fun connectJ2534Bridge(
        host: String,
        portText: String,
        pairingToken: String,
        requestCanIdHex: String,
        responseCanIdHex: String,
        protocolNumberText: String
    ) {
        return with(this@ConnectionViewModel.host) {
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
        val nativeCleanup = nativeFunctionalCleanup
        nativeCleanup?.cancel()
        val pendingReadCleanup = captureDiagnosticReadJobs()
        val previousDiscovery = bluetoothDiscoveryJob
        previousDiscovery?.cancel()
        val attempt = nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        previousAttempt?.cancel()
        connectionAttemptJob = this@ConnectionViewModel.host.viewModelScope.launch {
            beginBusyOperation()
            try {
                try {
                    previousAttempt?.join()
                    previousDiscovery?.join()
                    awaitDiagnosticReadCleanup(pendingReadCleanup)
                    if (attempt != connectionAttemptGeneration) return@launch
                    val activeMonitor = canMonitorJob
                    val activeRequest = detachCanRequest()
                    markAdapterDisconnected(disconnectTransport = false)
                    val detachedMonitor = detachedCanMonitorJob
                    val detachedRequest = detachedCanRequestJob
                    activeMonitor?.join()
                    activeRequest?.join()
                    detachedMonitor?.join()
                    detachedRequest?.join()
                    if (attempt != connectionAttemptGeneration) return@launch
                    obdManager.disconnect()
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
                            j2534BridgeMessage = when (error.message?.trim()) {
                                "No compatible HS-CAN J2534 profile returned a complete positive Mode 01 PID 00 response." ->
                                    localizedContext.getString(R.string.msg_j2534_auto_no_profile)
                                "More than one HS-CAN J2534 profile returned a positive ECU response; automatic selection is ambiguous. Use the manual profile selection." ->
                                    localizedContext.getString(R.string.msg_j2534_auto_ambiguous)
                                "The uniquely responding J2534 profile did not answer the final confirmation request." ->
                                    localizedContext.getString(R.string.msg_j2534_auto_confirmation_failed)
                                else -> localizedContext.getString(R.string.msg_j2534_bridge_connect_failed)
                            }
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
    }

    /** Disconnect any selected adapter (USB, BLE, Wi-Fi, J2534 or simulation).
     * Obsolete connection attempts and console jobs must complete teardown
     * before the manager socket/USB handle can be closed.
     */
    fun disconnectSelectedAdapter() {
        return with(this@ConnectionViewModel.host) {
        val nativeCleanup = nativeFunctionalCleanup
        nativeCleanup?.cancel()
        val pendingReadCleanup = captureDiagnosticReadJobs()
        val previousDiscovery = bluetoothDiscoveryJob
        previousDiscovery?.cancel()
        val attempt = nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        previousAttempt?.cancel()
        // Register the disconnect itself as the active transition. A subsequent
        // connection must cancel/join this cleanup before opening new hardware.
        connectionAttemptJob = this@ConnectionViewModel.host.viewModelScope.launch {
            beginBusyOperation()
            try {
                previousAttempt?.join()
                previousDiscovery?.join()
                awaitDiagnosticReadCleanup(pendingReadCleanup)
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
                markAdapterDisconnected(disconnectTransport = false)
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
    }

    /** The bridge uses the same serialized teardown as USB, BLE and Wi-Fi. */

    /** Retire a VAT transport after interruption while retaining its last read-only report as history. */
    internal fun markAdapterDisconnectedAfterFlexFuelVatTransportRetirement() {
        return with(this@ConnectionViewModel.host) {
            val before = _calibrationWorkspace.value
            val retainedReport = before.flexFuelVatRead
            val retainedLatestAttempt = before.flexFuelVatReadFromLatestAttempt
            val retainedFailureIdentity = before.flexFuelVatFailureIdentity ?: before.gmlanIdentity
            val retainedFailureReason = before.flexFuelVatFailureReason
                ?: FlexFuelVatFailureReason.INTERRUPTED
            val failureDetail = before.flexFuelVatFailureDetail
                ?: localizedContext.getString(R.string.flexfuel_identity_vat_cancelled_detail)
            markAdapterDisconnected(disconnectTransport = false)
            _calibrationWorkspace.update { state ->
                state.copy(
                    flexFuelVatRead = retainedReport,
                    flexFuelVatFailureIdentity = retainedFailureIdentity,
                    flexFuelVatReadFailed = true,
                    flexFuelVatReadFromLatestAttempt = retainedLatestAttempt,
                    flexFuelVatFailureReason = retainedFailureReason,
                    flexFuelVatFailureDetail = failureDetail
                )
            }
        }
    }

    /** Retire a channel after a completed but identity-unconfirmed VAT capture.
     * Preserve its completed result status; boot-part mismatch is not a timeout.
     */
    internal fun markAdapterDisconnectedAfterFlexFuelVatCompletedTransportRetirement() {
        return with(this@ConnectionViewModel.host) {
            val before = _calibrationWorkspace.value
            val retainedReport = before.flexFuelVatRead
            val retainedFailed = before.flexFuelVatReadFailed
            val retainedLatestAttempt = before.flexFuelVatReadFromLatestAttempt
            val retainedFailureReason = before.flexFuelVatFailureReason
            val retainedFailureDetail = before.flexFuelVatFailureDetail
            markAdapterDisconnected(disconnectTransport = false)
            _calibrationWorkspace.update { state ->
                state.copy(
                    flexFuelVatRead = retainedReport,
                    flexFuelVatReadFailed = retainedFailed,
                    flexFuelVatReadFromLatestAttempt = retainedLatestAttempt,
                    flexFuelVatFailureReason = retainedFailureReason,
                    flexFuelVatFailureDetail = retainedFailureDetail
                )
            }
        }
    }

    internal fun markAdapterDisconnected(
        disconnectTransport: Boolean = true,
        preserveCanConsole: Boolean = true
    ) {
        return with(this@ConnectionViewModel.host) {
        // Capture read-only VAT evidence before clearVehicleEvidence invalidates
        // the live ECU identity. A plain adapter disconnect is not a vehicle/VIN
        // change: keep the report as VIN-scoped history, while never carrying the
        // old identity into the next connection.
        val vatBeforeDisconnect = _calibrationWorkspace.value
        val retainedVatReport = vatBeforeDisconnect.flexFuelVatRead
        val vatWasReading = vatBeforeDisconnect.isFlexFuelVatReading
        val retainedVatLatestAttempt = vatBeforeDisconnect.flexFuelVatReadFromLatestAttempt
        val retainedVatReadFailed = vatBeforeDisconnect.flexFuelVatReadFailed
        val retainedVatFailureIdentity = vatBeforeDisconnect.flexFuelVatFailureIdentity
            ?: vatBeforeDisconnect.gmlanIdentity
        val retainedVatFailureReason = vatBeforeDisconnect.flexFuelVatFailureReason
        val retainedVatFailureDetail = vatBeforeDisconnect.flexFuelVatFailureDetail
        val retainedVatAttemptConnectionGeneration = vatBeforeDisconnect.flexFuelVatAttemptConnectionGeneration
        val retainedVatAttemptAcquisitionGeneration = vatBeforeDisconnect.flexFuelVatAttemptAcquisitionGeneration
        val retainedVatAttemptContext = vatBeforeDisconnect.flexFuelVatAttemptContext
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
        clearVehicleEvidence(preserveCanConsole = preserveCanConsole, disconnectTransport = disconnectTransport)
        if (vatWasReading || retainedVatReport != null || retainedVatReadFailed) {
            _calibrationWorkspace.update { state ->
                state.copy(
                    flexFuelVatRead = retainedVatReport,
                    flexFuelVatFailureIdentity = retainedVatFailureIdentity,
                    flexFuelVatReadFailed = if (vatWasReading) true else retainedVatReadFailed,
                    flexFuelVatReadFromLatestAttempt = vatWasReading && retainedVatLatestAttempt,
                    flexFuelVatFailureReason = if (vatWasReading)
                        retainedVatFailureReason ?: FlexFuelVatFailureReason.INTERRUPTED
                    else retainedVatFailureReason,
                    flexFuelVatFailureDetail = if (vatWasReading)
                        retainedVatFailureDetail
                            ?: localizedContext.getString(R.string.flexfuel_identity_vat_cancelled_detail)
                    else retainedVatFailureDetail,
                    // A no-report failure still belongs to the attempt that was
                    // interrupted before adapter teardown; retain its app-level
                    // generations without treating them as a live connection.
                    flexFuelVatAttemptConnectionGeneration = retainedVatAttemptConnectionGeneration,
                    flexFuelVatAttemptAcquisitionGeneration = retainedVatAttemptAcquisitionGeneration,
                    flexFuelVatAttemptContext = retainedVatAttemptContext
                )
            }
        }
        _isObdScanning.value = false
        }
    }

    /** Shared revision for all physical/simulated adapter transitions.
     * A consent dialog from an older revision can never authorize a write.
     */
    internal fun nextConnectionGeneration(): Long {
        return with(this@ConnectionViewModel.host) {
        if(_obdScanReport.value?.nativeUsbEvidence!=null) {
            _obdScanReport.value=null
            _obdScanMessage.value=null
        }
        resetLiveAndDtcEvidence()
        invalidateEnhancedUdsReads()
        // Adapter transitions invalidate live ECU identity, not already
        // captured VIN-scoped VAT evidence. Preserve the latter as history so
        // disconnect/reconnect does not silently erase a completed or partial
        // read; explicit vehicle/VIN changes use clearVehicleEvidence instead.
        val vatBeforeTransition = _calibrationWorkspace.value
        val retainedVatReport = vatBeforeTransition.flexFuelVatRead
        val vatWasReading = vatBeforeTransition.isFlexFuelVatReading
        val retainedVatLatestAttempt = vatBeforeTransition.flexFuelVatReadFromLatestAttempt
        val retainedVatReadFailed = vatBeforeTransition.flexFuelVatReadFailed
        val retainedVatFailureIdentity = vatBeforeTransition.flexFuelVatFailureIdentity
            ?: vatBeforeTransition.gmlanIdentity
        val retainedVatFailureReason = vatBeforeTransition.flexFuelVatFailureReason
        val retainedVatFailureDetail = vatBeforeTransition.flexFuelVatFailureDetail
        // invalidateGmlanIdentity() clears attempt generations with live identity.
        // Preserve the app-level provenance alongside the retained historical report.
        val retainedVatAttemptConnectionGeneration = vatBeforeTransition.flexFuelVatAttemptConnectionGeneration
        val retainedVatAttemptAcquisitionGeneration = vatBeforeTransition.flexFuelVatAttemptAcquisitionGeneration
        val retainedVatAttemptContext = vatBeforeTransition.flexFuelVatAttemptContext
        val next = ++connectionAttemptGeneration
        calibrationViewModel.invalidateCalibrationIdentity()
        calibrationViewModel.invalidateGmlanIdentity()
        calibrationViewModel.invalidateMemoryCapture()
        // Clear generic Mode 09 fields at the same revision boundary as
        // attributed evidence, before asynchronous disconnect/reconnect work.
        // Otherwise an export begun during the transition can copy old IDs
        // under the new connection generation.
        _calibrationWorkspace.update { state ->
            state.copy(
                fuelIdentityCurrent = null, isReading = false, isJ2534MemoryCapturing = false,
                gmlanIdentity = null, isGmlanReading = false, gmlanIdentityFailed = false,
                fuelOsIdentityCurrent = null, ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                ecuIdentityFromSimulation = false, vinComparison = null, vinModelYear = null,
                ecuNameResponse = "", respondingEcuAddresses = emptyList(),
                calibrationIdResponse = "", cvnResponse = "",
                flexFuelVatRead = retainedVatReport,
                flexFuelVatFailureIdentity = retainedVatFailureIdentity,
                flexFuelVatReadFailed = if (vatWasReading) true else retainedVatReadFailed,
                flexFuelVatReadFromLatestAttempt = vatWasReading && retainedVatLatestAttempt,
                flexFuelVatFailureReason = if (vatWasReading)
                    retainedVatFailureReason ?: FlexFuelVatFailureReason.INTERRUPTED
                else retainedVatFailureReason,
                flexFuelVatFailureDetail = if (vatWasReading)
                    retainedVatFailureDetail
                        ?: localizedContext.getString(R.string.flexfuel_identity_vat_cancelled_detail)
                else retainedVatFailureDetail,
                flexFuelVatAttemptConnectionGeneration = retainedVatAttemptConnectionGeneration,
                flexFuelVatAttemptAcquisitionGeneration = retainedVatAttemptAcquisitionGeneration,
                flexFuelVatAttemptContext = retainedVatAttemptContext
            )
        }
        pendingUsbPermissionRetry = null
        _connectionGeneration.value = next
        return next
        }
    }
    private fun connectWithResult(
        connect: suspend () -> Result<AdapterCapabilities>,
        fallbackMessage: String,
        transport: String,
        endpoint: String,
        discoveryOnly: Boolean = false
    ) {
        return with(this@ConnectionViewModel.host) {
        val nativeCleanup = nativeFunctionalCleanup
        nativeCleanup?.cancel()
        val pendingReadCleanup = captureDiagnosticReadJobs()
        val attempt = nextConnectionGeneration()
        pendingUsbPermissionRetry = UsbPermissionReconnectPolicy.forSelection(
            transport, endpoint, attempt
        )
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        val previousDiscovery = bluetoothDiscoveryJob
        previousDiscovery?.cancel()
        previousAttempt?.cancel()
        connectionAttemptJob = this@ConnectionViewModel.host.viewModelScope.launch {
            beginBusyOperation()
            try {
                // Stop any previously requested BLE scan before opening the socket.
                previousDiscovery?.join()
                // A cancelled transport handshake may still be closing its
                // socket. Wait for that cleanup before opening the replacement.
                previousAttempt?.join()
                awaitDiagnosticReadCleanup(pendingReadCleanup)
                if (attempt != connectionAttemptGeneration) return@launch
                _connectionMessage.value = null
                val activeMonitor = canMonitorJob
                val activeRequest = detachCanRequest()
                markAdapterDisconnected(disconnectTransport = false)
                val detachedMonitor = detachedCanMonitorJob
                val detachedRequest = detachedCanRequestJob
                activeMonitor?.join()
                activeRequest?.join()
                detachedMonitor?.join()
                detachedRequest?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                obdManager.disconnect()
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
    }

    /** USB discovery does not require Bluetooth or location permissions. */
    fun refreshUsbDevices() {
        return with(this@ConnectionViewModel.host) {
        this@ConnectionViewModel.host.viewModelScope.launch {
            try {
                _usbDevices.value = obdManager.getUsbDevices()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _connectionMessage.value = localizedContext.getString(R.string.msg_refresh_adapters_failed)
            }
        }
        }
    }

    fun refreshPairedDevices() {
        return with(this@ConnectionViewModel.host) {
        // Cancellation is asynchronous: a cancelled scan/handshake still owns
        // adapter resources until its coroutine has completed its cleanup.
        if (bluetoothDiscoveryJob?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false) return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        fun current() = account == accountSessionGeneration && connection == connectionAttemptGeneration
        // Use LAZY so the handle is installed before a fast completion.
        val job = this@ConnectionViewModel.host.viewModelScope.launch(start = CoroutineStart.LAZY) {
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
    }

    fun connectWifi(host: String, port: Int) {
        return with(this@ConnectionViewModel.host) {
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
    }

    fun discoverCamaroDiagConnector(deviceLabel: String, binary: Boolean = false) {
        return with(this@ConnectionViewModel.host) {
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
    }

    /** CDJ/1 physical acquisition is not implemented in the connector
     * firmware. Do not switch transports or produce a placeholder backup.
     */
    @Suppress("UNUSED_PARAMETER")
    fun captureConnectorCheckpoint(deviceLabel: String) {
        return with(this@ConnectionViewModel.host) {
        _connectionMessage.value = localizedContext.getString(R.string.status_not_verified)
        }
    }

    fun connectUsb(deviceLabel: String) {
        return with(this@ConnectionViewModel.host) {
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
    }

    fun selectSimulatedAdapter(preset: String) {
        return with(this@ConnectionViewModel.host) {
        val nativeCleanup = nativeFunctionalCleanup
        nativeCleanup?.cancel()
        val pendingReadCleanup = captureDiagnosticReadJobs()
        val previousDiscovery = bluetoothDiscoveryJob
        previousDiscovery?.cancel()
        val attempt = nextConnectionGeneration()
        invalidateFuelHistoryForConnectionChange()
        val previousAttempt = connectionAttemptJob
        previousAttempt?.cancel()
        connectionAttemptJob = this@ConnectionViewModel.host.viewModelScope.launch {
            beginBusyOperation()
            try {
                // Do not activate the simulator while a cancelled physical
                // handshake is still closing its transport.
                previousAttempt?.join()
                previousDiscovery?.join()
                awaitDiagnosticReadCleanup(pendingReadCleanup)
                if (attempt != connectionAttemptGeneration) return@launch
                val activeMonitor = canMonitorJob
                val activeRequest = detachCanRequest()
                markAdapterDisconnected(disconnectTransport = false)
                val detachedMonitor = detachedCanMonitorJob
                val detachedRequest = detachedCanRequestJob
                activeMonitor?.join()
                activeRequest?.join()
                detachedMonitor?.join()
                detachedRequest?.join()
                if (attempt != connectionAttemptGeneration) return@launch
                obdManager.disconnect()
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
    }

    fun connectRealBluetooth(macAddress: String) {
        return with(this@ConnectionViewModel.host) {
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
    }

}
