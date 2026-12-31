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

/** Owns live polling, signal presentation and recording. */
internal class LiveTelemetryViewModel(private val host: MainViewModel) : ViewModel() {
    internal val _livePids = MutableStateFlow<List<LivePidValue>>(emptyList())
    val livePids = _livePids.asStateFlow()
    internal val _detectedLiveSensors = MutableStateFlow<List<LiveSensorDefinition>>(emptyList())
    val detectedLiveSensors = _detectedLiveSensors.asStateFlow()
    internal var liveEvidenceGeneration = 0L
    internal val _isStreamingLive = MutableStateFlow(true)
    val isStreamingLive = _isStreamingLive.asStateFlow()
    internal val _liveTelemetryMessage = MutableStateFlow<String?>(null)
    val liveTelemetryMessage = _liveTelemetryMessage.asStateFlow()
    internal val recordedLiveSamples = mutableListOf<RecordedLiveSample>()
    internal var recordingObservedVin: String? = null
    internal var recordingEvidenceGeneration: Long = -1L
    internal val maxLiveRecordingSamples = 10_000
    internal val _liveRecordingState = MutableStateFlow(LiveRecordingState())
    val liveRecordingState = _liveRecordingState.asStateFlow()

    internal fun invalidateLiveRecordingForVehicleChange() {
        return with(this@LiveTelemetryViewModel.host) {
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
    }

    fun toggleLiveStream() {
        return with(this@LiveTelemetryViewModel.host) {
        _isStreamingLive.value = !_isStreamingLive.value
    
        }
    }

    fun toggleLiveRecording() {
        return with(this@LiveTelemetryViewModel.host) {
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
    }

    fun stopLiveRecording() {
        return with(this@LiveTelemetryViewModel.host) {
        if (!_liveRecordingState.value.isRecording) return
        _liveRecordingState.value = _liveRecordingState.value.copy(
            isRecording = false,
            stoppedAtMillis = System.currentTimeMillis(),
            message = localizedContext.getString(R.string.msg_live_recording_stopped_count, recordedLiveSamples.size)
        )
    
        }
    }

    fun exportLiveRecording(fileName: String) {
        return with(this@LiveTelemetryViewModel.host) {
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
    }

    internal fun captureLiveTelemetrySample(values: List<LivePidValue>) {
        return with(this@LiveTelemetryViewModel.host) {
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
    }

    internal fun startLiveTelemetryLoop() {
        return with(this@LiveTelemetryViewModel.host) {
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
    }
}
