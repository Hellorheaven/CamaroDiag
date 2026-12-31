package com.camarodiag.gen5.ui

import android.app.Application
import com.camarodiag.gen5.R
import androidx.lifecycle.viewModelScope
import com.camarodiag.gen5.data.obd.DiagnosticRouteSelector
import com.camarodiag.gen5.data.obd.CanTraceAnalyzer
import com.camarodiag.gen5.data.obd.CanTraceAnalysisReport
import com.camarodiag.gen5.data.obd.SafeObdRequestPolicy
import com.camarodiag.gen5.data.obd.RawCanFrameParser
import com.camarodiag.gen5.data.obd.SafeRawCanTransmitPolicy
import com.camarodiag.gen5.data.obd.CanConsoleRecordParser
import com.camarodiag.gen5.data.obd.CanConsoleCapabilityPolicy
import com.camarodiag.gen5.data.obd.EcuWriteConsentFlow
import com.camarodiag.gen5.data.obd.CanConsoleDiagnosticStatus
import com.camarodiag.gen5.data.obd.CanAdapterRestorationException
import com.camarodiag.gen5.data.obd.CanConsoleDisplayFilter
import com.camarodiag.gen5.data.obd.CanConsoleStreamFramer
import com.camarodiag.gen5.data.obd.CanCaptureArchiveWriteException
import com.camarodiag.gen5.data.obd.CanConsoleRawArchiveWriter
import com.camarodiag.gen5.data.obd.CanConsolePhysicalExchangeException
import com.camarodiag.gen5.data.obd.CanConsolePhysicalExchangeCancelled
import com.camarodiag.gen5.data.obd.CanConsoleExportPolicy
import com.camarodiag.gen5.data.obd.ObservedCanId
import com.camarodiag.gen5.data.obd.ParsedCanConsoleRecord
import com.camarodiag.gen5.domain.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import androidx.lifecycle.ViewModel
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

data class CanConsoleHistoryEntry(
    val id: Long,
    val direction: String,
    val timestampMillis: Long,
    val content: String,
    val succeeded: Boolean = true
)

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

/** Owns CAN capture, requests, archive and journal. The parent owns the shared vehicle/adapter session and coroutine lifetime. */
internal class CanConsoleViewModel(cacheDir: File, private val host: MainViewModel) : ViewModel() {
    internal val mutableState = MutableStateFlow(LiveCanMonitorState())
    val state = mutableState.asStateFlow()
    internal var canConsoleContextGeneration = 0L
    private val _liveCanMonitorState get() = mutableState
    private val eventIds = AtomicLong()
    internal val journal = CanConsoleEventJournalStore(cacheDir)
    val journalFailed get() = journal.hasFailed()

    fun nextCanConsoleEventId(): Long = eventIds.incrementAndGet()

    fun recordConsoleEvents(events: List<CanConsoleHistoryEntry>, journalToken: Long = journal.sessionToken()) {
        if (events.isEmpty()) return
        try {
            journal.appendForSession(journalToken, events)
        } catch (_: Exception) {
            // The journal invalidates only the affected session.
        }
    }

    fun resetConsoleEventJournal() = journal.reset()
    fun appendCanConsoleSystemEvent(message: String, succeeded: Boolean = true) {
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
        mutableState.update { live ->
            live.copy(consoleHistory = (live.consoleHistory + event).takeLast(300))
        }
    }

    /**
     * Converts adapter monitor output into truthful console events. Only validated
     * arbitration-ID/DLC/data records are RX; prompts, status text and malformed
     * records remain SYSTEM entries instead of being presented as ECU traffic.
     */
    fun parseCanConsoleReceiveEvents(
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

    fun retainObservedCanIds(
        known: Set<ObservedCanId>,
        events: List<CanConsoleHistoryEntry>
    ): Set<ObservedCanId> = CanConsoleDisplayFilter.accumulateObserved(
        known,
        events.map { ParsedCanConsoleRecord(it.direction, it.content, it.succeeded) }
    )

    // Read shared state at operation time; do not cache session generations or license state.
    private val obdManager get() = host.obdManager
    private val authenticatedAccountUid get() = host.authenticatedAccountUid
    private val currentSimulationProfile get() = host.currentSimulationProfile
    private val accountSessionGeneration get() = host.accountSessionGeneration
    private val localizedContext get() = host.localizedContext
    private val _vehicle get() = host._vehicle
    private val _adapter get() = host._adapter
    private val functionalTestJob get() = host.functionalTestJob
    private val nativeFunctionalCleanup get() = host.nativeFunctionalCleanup
    private val mileageAuditJob get() = host.mileageAuditJob
    private val fullObdScanJob get() = host.fullObdScanJob
    private val calibrationIdentityJob get() = host.calibrationIdentityJob
    private val gmlanIdentityJob get() = host.gmlanIdentityJob
    private val fuelSnapshotJob get() = host.fuelSnapshotJob
    private val enhancedUdsJob get() = host.enhancedUdsJob
    private val memoryCaptureJob get() = host.memoryCaptureJob
    private val connectionAttemptJob get() = host.connectionAttemptJob
    private val connectionAttemptGeneration get() = host.connectionAttemptGeneration
    private val _connectionGeneration get() = host._connectionGeneration
    private val _connectionMessage get() = host.connectionMessage
    private val consoleScope get() = host.viewModelScope
    private fun requirePremiumLicense() = host.requirePremiumLicense()
    private fun hasPremiumLicense() = host.hasPremiumLicense()
    private fun isCurrentAccountGeneration(started: Long) = host.isCurrentAccountGeneration(started)
    private fun canResumeExport(started: Long, owner: String) = host.canResumeExport(started, owner)
    private fun reportConnectionLoss(error: Throwable) = host.reportConnectionLoss(error)
    private fun diagnosticCampaignPending() = host.diagnosticCampaignPending()
    private fun functionalCampaignBlocked() = host.functionalCampaignBlocked()
    private fun cancelDirectDoIp() = host.cancelDirectDoIp()

    private val consoleEventJournal get() = journal
    private val consoleEventJournalFailed get() = journalFailed

    @Volatile internal var canMonitorJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    /** Complete raw recording on private storage; rawText is only a bounded UI preview. */
    @Volatile private var activeCanCaptureFile: File? = null
    @Volatile internal var canRequestJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }

    @Volatile internal var detachedCanMonitorJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    @Volatile internal var detachedCanRequestJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }

    /** Detach reservations before cancelling them in the parent shutdown barrier. */
    fun takeJobsForShutdown(): List<Job> {
        val jobs = listOfNotNull(canMonitorJob, canRequestJob, detachedCanMonitorJob, detachedCanRequestJob).distinct()
        canMonitorJob = null
        canRequestJob = null
        detachedCanMonitorJob = null
        detachedCanRequestJob = null
        return jobs
    }

    fun availableRawCanProfiles(): Set<Int> = obdManager.availableRawCanProfiles()

    fun availableMonitorCanProfiles(): Set<Int> = obdManager.availableMonitorCanProfiles()

    fun canMonitorAvailable(): Boolean = !obdManager.passiveCanMonitorExplicitlyRefused &&
        availableMonitorCanProfiles().isNotEmpty()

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

    /** Standard OBD read availability is distinct from raw CAN monitor/transmit support. */
    fun canConsoleReadObd(): Boolean = obdManager.isStandardObdReadAvailable()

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

    suspend fun probeAutoCanCandidate(candidate:AutoCanProbePolicy.Candidate,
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
        // An explicit passive-monitor refusal is terminal for this adapter
        // session. Do not retry the monitor command under another profile;
        // standard OBD remains available and the operator can reconnect.
        if (obdManager.passiveCanMonitorExplicitlyRefused) {
            val message = localizedContext.getString(R.string.can_monitor_command_rejected)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.update { live -> live.copy(
                autoCanProfileFailed = live.autoCanProfile,
                autoCanProfileConfirmed = false,
                autoCanProfileLocked = false,
                passiveMonitorCommandRejected = true,
                message = message
            ) }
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
                autoCanProfileConfirmed = false, capturePhase = CanCapturePhase.PREPARING, isCapturing = false,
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
        monitorJob = consoleScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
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
                                isCapturing = false, capturePhase = CanCapturePhase.PREPARING, autoCanProfileFailed = true,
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
                    File.createTempFile("camarodiag-can-", ".log", host.getApplication<Application>().cacheDir)
                } catch (error: java.io.IOException) {
                    throw CanCaptureArchiveWriteException(error)
                }
                val previousArchive = activeCanCaptureFile
                activeCanCaptureFile = archive
                previousArchive?.delete()
                val archiveStream = try {
                    CanConsoleRawArchiveWriter(archive.bufferedWriter(Charsets.UTF_8))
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
                            isCapturing = false, capturePhase = CanCapturePhase.PREPARING, rawText = raw,report = report,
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
                            isCapturing = false, capturePhase = CanCapturePhase.PREPARING, autoCanProfileFailed = false,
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
                                isCapturing = false, capturePhase = CanCapturePhase.PREPARING, rawText = raw,report = report,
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
                            isCapturing = false, capturePhase = CanCapturePhase.PREPARING, rawText = raw,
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

    fun discardCanMonitor(deleteArchive: Boolean = true) {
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

    fun detachCanRequest(): Job? {
        val activeJob = canRequestJob ?: return null
        canRequestJob = null
        detachedCanRequestJob = activeJob
        activeJob.cancel()
        return activeJob
    }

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
            captureArchiveRequired = false,
            capturePhase = CanCapturePhase.PREPARING,
            message = null
        )
    }

    fun stopConsoleFromOtherScreen(expectedGeneration:Long) {
        val state=_liveCanMonitorState.value
        if(state.consoleContextGeneration!=expectedGeneration)return
        if(state.isDoIpActive) cancelDirectDoIp()
        else if(state.isCapturing && state.capturePhase!=CanCapturePhase.RESTORING) stopCanMonitor()
    }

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
        consoleScope.launch {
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
                    else live.copy(isCapturing=false, capturePhase=CanCapturePhase.PREPARING,
                        rawArchiveFailed=CanConsoleExportPolicy.archiveFailedAfterStop(live.rawArchiveFailed,writerCompleted=false),
                        message=failureMessage,consoleHistory=(live.consoleHistory+event).takeLast(300))
                }
                // Release the operation slot only after the terminal state.
                if(canMonitorJob===activeJob)canMonitorJob=null
            }
        }
        // Do not detach: a later request must not overtake the adapter cleanup.
    }

    fun reportConsoleBusy() {
        val message = localizedContext.getString(R.string.can_sniffer_busy)
        appendCanConsoleSystemEvent(message, succeeded = false)
        _liveCanMonitorState.update { it.copy(message = message) }
    }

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

    fun sendRawCanConsoleFrame(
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
        // This entrypoint is internal but callable outside the confirmation
        // dialog. Revalidate the exact bytes and context here as well: a stale
        // dialog or an alternate caller must not bypass the UI confirmation gate.
        val parsedInput = RawCanFrameParser.parse(input)
        if (parsedInput == null || parsedInput.canId != frame.canId ||
            parsedInput.isExtended != frame.isExtended ||
            !parsedInput.data.contentEquals(frame.data)) {
            val message = localizedContext.getString(R.string.can_console_unsafe_can_payload)
            appendCanConsoleSystemEvent(message, succeeded = false)
            _liveCanMonitorState.update { it.copy(message = message) }
            return
        }
        val currentlyAdmitted = CanConsoleCapabilityPolicy.canConfirmPhysicalTx(
            frame = frame,
            pendingContextGeneration = confirmedConsoleGeneration,
            currentContextGeneration = currentState.consoleContextGeneration,
            monitorAvailable = (!currentState.autoCanProfile || currentState.autoCanProfileConfirmed) &&
                currentState.bitrate in setOf(250_000, 500_000) &&
                DiagnosticRouteSelector.rawCanProfile(frame.isExtended, currentState.bitrate) in availableRawCanProfiles(),
            canTransmit = _adapter.value.supportsCanTransmit,
            busy = functionalCampaignBlocked()
        )
        if (!currentlyAdmitted) {
            reportConsoleBusy()
            return
        }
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
        requestJob = consoleScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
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
        requestJob = consoleScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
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
                state.consoleHistory == snapshot.consoleHistory && state.rawText == snapshot.rawText &&
                state.bitrate == snapshot.bitrate && state.monitorCan29Bit == snapshot.monitorCan29Bit &&
                state.autoCanProfile == snapshot.autoCanProfile &&
                state.autoCanProfileConfirmed == snapshot.autoCanProfileConfirmed &&
                state.autoCanProfileFailed == snapshot.autoCanProfileFailed &&
                state.passiveMonitorCommandRejected == snapshot.passiveMonitorCommandRejected &&
                state.captureArchiveRequired == snapshot.captureArchiveRequired &&
                state.rawArchiveFailed == snapshot.rawArchiveFailed &&
                state.receivedFrameCount == snapshot.receivedFrameCount &&
                state.report?.frames == snapshot.report?.frames
        }
        if (!current() || (snapshot.consoleHistory.isEmpty() && snapshot.rawText.isBlank())) return
        consoleScope.launch(Dispatchers.IO) {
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
                    put("rawArchiveIncluded", false)
                    put("eventJournalIncluded", false)
                    put("autoProfileStatus", when {
                        !snapshot.autoCanProfile -> "MANUAL"
                        snapshot.autoCanProfileConfirmed && !snapshot.autoCanProfileFailed -> "CONFIRMED"
                        snapshot.autoCanProfileFailed -> "FAILED"
                        else -> "UNCONFIRMED"
                    })
                    put("bitrate", snapshot.bitrate)
                    put("canIdBits", if (snapshot.monitorCan29Bit) 29 else 11)
                    put("selectedCanProfile", DiagnosticRouteSelector.rawCanProfile(
                        snapshot.monitorCan29Bit, snapshot.bitrate
                    ))
                    put("decodedPhysicalRxFrames", snapshot.receivedFrameCount)
                    put("analysisFrameCount", snapshot.report?.frames?.size ?: 0)
                    put("analysisWindowTruncated",
                        (snapshot.report?.frames?.size ?: 0).toLong() < snapshot.receivedFrameCount)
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
                val path = CamaroDiagExportStorage.write(host.getApplication<Application>(),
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
        consoleScope.launch(Dispatchers.IO) {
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
                    // Machine-readable capture facts make a partial console session
                    // distinguishable from a complete physical archive after export.
                    // These fields describe local capture state, never ECU success.
                    appendLine("capture_status=" + when {
                        archive != null && snapshot.captureArchiveRequired -> "COMPLETE_RAW_CAPTURE_ARCHIVE"
                        archive != null -> "RAW_ARCHIVE_INCLUDED"
                        else -> "CONSOLE_EVENTS_ONLY"
                    })
                    appendLine("auto_profile_status=" + when {
                        !snapshot.autoCanProfile -> "MANUAL"
                        snapshot.autoCanProfileConfirmed && !snapshot.autoCanProfileFailed -> "CONFIRMED"
                        snapshot.autoCanProfileFailed -> "FAILED"
                        else -> "UNCONFIRMED"
                    })
                    appendLine("passive_monitor_command_rejected=" + snapshot.passiveMonitorCommandRejected)
                    appendLine("capture_archive_required=" + snapshot.captureArchiveRequired)
                    appendLine("raw_archive_included=" + (archive != null))
                    appendLine("event_journal_included=" + (journalSnapshot != null))
                    appendLine("decoded_physical_rx_frames=" + snapshot.receivedFrameCount)
                    appendLine("analysis_frame_count=" + (snapshot.report?.frames?.size ?: 0))
                    appendLine("analysis_window_truncated=" +
                        ((snapshot.report?.frames?.size ?: 0).toLong() < snapshot.receivedFrameCount))
                    appendLine(localizedContext.getString(
                        if (journalSnapshot != null) R.string.can_console_export_events_full
                        else R.string.can_console_export_events_limited
                    ))
                    appendLine(localizedContext.getString(R.string.can_console_export_direction_legend))
                }
                val savedPath = CamaroDiagExportStorage.write(host.getApplication<Application>(), fileName, "text/plain",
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

}
