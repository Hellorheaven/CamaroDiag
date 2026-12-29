package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guard the separate, always-visible CAN capture and transmit controls. */
class CanConsolePrimaryActionsTest {
    private val source by lazy {
        File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
            .substringAfter("fun CanSnifferScreen(").substringBefore("\n@Composable")
    }

    @Test fun portraitHistoryHeadingDoesNotCompeteWithActionButtons() {
        val history = source.substringAfter("Text(stringResource(R.string.can_console_history)")
            .substringBefore("if (onExportRecent")
        assertTrue(history.contains("modifier = Modifier.fillMaxWidth()"))
        assertFalse(history.contains("Modifier.weight(1f)"))
        assertTrue(history.contains("OutlinedButton(onClick = onExport"))
        assertTrue(history.contains("onClick = onClearHistory"))
    }

    @Test fun liveHeadingHasItsOwnFullWidthBeforeControls() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val header = ui.substringAfter("SectionTitle(stringResource(R.string.live_engine_telemetry))")
            .substringBefore("Card(")
        assertTrue(header.contains("Row(Modifier.fillMaxWidth()"))
        assertTrue(header.contains("OutlinedButton(onClick = onToggleStream, modifier = Modifier.weight(1f))"))
        assertTrue(header.contains("R.string.live_resume"))
        assertTrue(ui.contains("containerColor = UpdateCardSurface"))
    }

    @Test fun captureAndSendArePrimaryActionsNotHiddenUnderExpertTools() {
        val capture = source.indexOf("onStart()")
        val send = source.indexOf("can_console_transmit_heading")
        val history = source.indexOf("can_console_history")
        assertTrue("Capture action must be in the foreground", capture >= 0)
        assertTrue("Visible transmit panel must follow the capture controls", send > capture)
        assertTrue("Historical log must not conceal CAN transmission", history > send)
        assertEquals(1, Regex("can_console_transmit_heading").findAll(source).count())
    }

    @Test fun rawFramesRemainVisibleWithoutOpeningTheCommandHistory() {
        assertTrue(source.contains("mutableStateOf(false)"))
        assertTrue(source.contains("var showConsoleHistory by remember { mutableStateOf(true) }"))
        assertTrue(source.indexOf("if (showConsoleHistory || state.isCapturing || state.isSendingRequest) {") in 0 until source.indexOf("items(visibleFrames"))
        assertTrue(source.contains("var requestInput by remember { mutableStateOf(\"\") }"))
        assertTrue(source.contains("selectedObservedCanId != null,"))
    }

    @Test fun liveCaptureOpensAndFollowsTheActualAdapterJournal() {
        assertTrue(source.contains("captureListState.scrollToItem(2)"))
        assertTrue(source.contains("consoleJournalState.scrollToItem(count-1)"))
        assertTrue(source.contains("items(visibleConsoleHistory,key={it.id})"))
        assertTrue(source.contains("kotlinx.coroutines.delay(250L)"))
        assertTrue(source.contains("Checkbox(checked=followConsole"))
        assertFalse(source.contains("visibleConsoleHistory.forEach"))
        assertTrue(source.contains("state.isCapturing && state.rawText.isNotBlank()"))
        assertTrue(source.contains("state.rawText.takeLast(1200)"))
        assertTrue(source.contains("profile(it.isExtended, state.bitrate) in transmitRawCanProfiles"))
        assertFalse(source.contains("profile(it.isExtended, state.bitrate) in availableRawCanProfiles"))
    }

    @Test fun liveCanFrameCounterDoesNotDependOnTruncatedHistoryOrPostCaptureReport() {
        assertTrue(source.contains("can_capture_frame_summary, state.receivedFrameCount"))
        assertFalse(source.contains("maxOf(state.receivedFrameCount"))
        assertTrue(source.contains("report.frames.size.toLong() < state.receivedFrameCount"))
        assertTrue(source.contains("R.string.can_capture_analysis_window"))
        val model = viewModelSources()
        val monitor = model.substringAfter("fun startCanMonitor(").substringBefore("fun discardCanMonitor(")
        assertTrue(monitor.contains("receivedFrameCount = 0L"))
        assertTrue(monitor.contains("preview.append(chunk,receiveEvents)"))
        assertTrue(monitor.contains("receivedFrameCount = live.receivedFrameCount + batch.received"))
        assertEquals(3, Regex("receivedFrameCount = live\\.receivedFrameCount \\+ trailingEvents")
            .findAll(monitor).count())
        assertFalse(monitor.contains("receivedFrameCount = current.consoleHistory.size"))
        assertTrue(model.contains("report = null, receivedFrameCount = 0L"))
    }

    @Test fun monitorRxAndSystemJournalUseAtomicStateUpdates() {
        val model = viewModelSources()
        val system = model.substringAfter("fun appendCanConsoleSystemEvent(")
            .substringBefore("fun parseCanConsoleReceiveEvents(")
        assertTrue(system.contains("mutableState.update { live ->"))
        assertTrue(system.contains("(live.consoleHistory + event).takeLast(300)"))
        assertFalse(system.contains("val current = _liveCanMonitorState.value"))

        val monitor = model.substringAfter("fun startCanMonitor(")
            .substringBefore("fun discardCanMonitor(")
        val rx = monitor.substringAfter("fun publishPreview(batch:CanConsolePreviewAccumulator.Batch)")
            .substringBefore("val previewPublisher=launch")
        assertTrue(monitor.contains("val captureGeneration = _liveCanMonitorState.value.consoleContextGeneration"))
        assertTrue(rx.contains("_liveCanMonitorState.update { live ->"))
        assertTrue(rx.contains("!ownsCapture(live)"))
        assertTrue(monitor.contains("canMonitorJob===monitorJob&&live.isCapturing&&live.consoleContextGeneration==captureGeneration"))
        assertTrue(rx.contains("(live.consoleHistory + batch.events).takeLast(300)"))
        assertTrue(rx.contains("(live.rawText + batch.rawText).takeLast(131_072)"))
        assertFalse(rx.contains("_liveCanMonitorState.value = current.copy("))
        val chunk=monitor.substringAfter("val receiveEvents = framedEvents(framer.append(chunk))")
            .substringBefore("// Publication of a complete CAN capture")
        assertTrue(chunk.indexOf("recordConsoleEvents(receiveEvents,journalToken)") in 0 until chunk.indexOf("preview.append(chunk,receiveEvents)"))
        assertTrue(chunk.contains("finishPreview()"))
        assertTrue(monitor.contains("delay(100L)"))
        val console = File("src/main/java/com/camarodiag/gen5/ui/CanConsoleViewModel.kt").readText()
        assertTrue(console.contains("eventIds.incrementAndGet()"))
    }

    @Test fun deniedPassiveCaptureStillAllowsExplicitAdapterNavigationWithoutTransmitting() {
        val recovery = source.substringAfter("// A refused passive monitor is not a failed standard OBD")
            .substringBefore("Text(\n                        stringResource(when {")
        assertTrue(recovery.contains("state.passiveMonitorCommandRejected"))
        assertTrue(recovery.contains("state.autoCanProfileFailed"))
        assertTrue(recovery.contains("onOpenAdapter != null"))
        assertTrue(recovery.contains("onClick = onOpenAdapter"))
        assertTrue(recovery.contains("!state.isCapturing && !state.isSendingRequest && !state.isDoIpActive"))
        assertFalse(recovery.contains("enabled = !externalBusy"))
        assertFalse(recovery.contains("obdManager.disconnect()"))
        assertFalse(recovery.contains("sendRawCanFrame"))
    }

    @Test fun deniedCanCaptureStillExposesReadOnlyPhysicalProbeLog() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        assertTrue(ui.contains("onInspectConnection = { viewModel.inspectCanConsoleConnection() }"))
        assertTrue(source.contains("onInspectConnection: () -> Unit"))
        assertTrue(source.contains("onInspectConnection()"))
        assertTrue(source.contains("R.string.can_console_inspect_connection"))
        assertTrue(source.contains("showConsoleHistory = true"))
        assertTrue(source.contains("captureListState.scrollToItem(2)"))

        val model = viewModelSources()
        val inspection = model.substringAfter("fun inspectCanConsoleConnection()")
            .substringBefore("fun canConsoleReadObd(): Boolean")
        assertTrue(inspection.contains("adapter.rawProbeLog"))
        assertTrue(inspection.contains("availableMonitorCanProfiles().sorted()"))
        assertTrue(inspection.contains("appendCanConsoleSystemEvent"))
        assertTrue(inspection.contains("R.string.can_console_connection_no_probe"))
        assertTrue(inspection.contains("_connectionMessage.value?.takeIf"))
        assertFalse(inspection.contains("sendAtCommand"))
        assertFalse(inspection.contains("captureCanMonitor("))
        assertFalse(inspection.contains("sendRawCanFrame"))
        assertFalse(inspection.contains("obdManager.disconnect()"))
        for (locale in listOf("values", "values-fr")) {
            val strings = File("src/main/res/$locale/strings.xml").readText()
            for (name in listOf("can_console_inspect_connection",
                "can_console_connection_snapshot", "can_console_connection_candidates_only",
                "can_console_connection_no_probe")) {
                assertTrue("$locale missing $name", strings.contains("name=\"$name\""))
            }
        }
    }

    @Test fun liveFramesHaveDirectNavigationAndAnalysisIsOptional() {
        assertTrue(source.contains("can_capture_frame_summary"))
        assertTrue(source.contains("captureListState.scrollToItem(3)"))
        assertTrue(source.contains("captureListState.scrollToItem(0)"))
        assertTrue(source.contains("if (showDecodedObservations) {"))
        assertTrue(source.indexOf("items(visibleFrames") < source.indexOf("if (showDecodedObservations) {"))
        assertTrue(source.contains("inputPresent = requestInput.isNotBlank() && !unsafeRawCanInput"))
    }

    @Test fun frameViewKeepsStopAndExportAccessible() {
        val frames = source.substringAfter("can_capture_back_controls").substringBefore("items(visibleFrames")
        assertTrue(frames.contains("onClick = onStop"))
        assertTrue(frames.contains("onClick = onExport"))
        assertTrue(frames.contains("enabled = canExportAvailable"))
        assertTrue(frames.contains("can_capture_no_matching_frames"))
    }

    @Test fun transmitGateAndPerFrameConsentRemain() {
        assertTrue(source.contains("CanConsoleCapabilityPolicy.canSubmit("))
        assertTrue(source.contains("EcuWriteConsentFlow.Step.WARNING"))
        assertTrue(source.contains("onConfirmRawFrame("))
        assertTrue(source.contains("onSendRequest(requestInput)"))
    }

    @Test fun sameBitrateElevenToTwentyNineBitSwitchInvalidatesPhysicalContext() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        assertTrue(ui.contains("onProfileChange = viewModel::setCanConsoleMonitorProfile"))
        assertTrue(ui.contains("onStart = { viewModel.startSelectedCanMonitor() }"))
        assertTrue(source.contains("onStart: () -> Unit"))
        assertTrue(source.contains("onStart()"))
        val selected = viewModelSources()
            .substringAfter("fun startSelectedCanMonitor()")
            .substringBefore("fun startCanMonitor(")
        assertTrue(selected.contains("_liveCanMonitorState.value.monitorCan29Bit"))
        assertTrue(source.contains("val monitorCan29Bit = state.monitorCan29Bit"))
        assertTrue(source.contains("onProfileChange(extended, speed)"))
        assertFalse(source.contains("var monitorCan29Bit by remember"))
        val model = viewModelSources()
        val selector = model.substringAfter("fun setCanConsoleMonitorProfile(")
            .substringBefore("fun selectAutomaticCanProfile()")
        assertTrue(selector.contains("DiagnosticRouteSelector.rawCanProfile(can29Bit, bitrate)"))
        assertTrue(selector.contains("state.bitrate == bitrate && state.monitorCan29Bit == can29Bit"))
        assertFalse(selector.contains("|| state.bitrate == bitrate ||"))
        assertTrue(selector.contains("monitorCan29Bit = can29Bit"))
        assertTrue(selector.contains("consoleContextGeneration = ++canConsoleContextGeneration"))
        assertTrue(selector.contains("activeCanCaptureFile?.delete()"))
        assertTrue(selector.contains("rawText = \"\""))
        assertTrue(selector.contains("captureArchiveRequired = false"))
        assertTrue(selector.contains("observedCanIds = emptySet()"))
        assertTrue(selector.contains("receivedFrameCount = 0L"))
        assertTrue(selector.contains("appendCanConsoleSystemEvent("))
    }

    @Test fun passiveCaptureRefusalKeepsManualInspectionButNeverStartsUnqualifiedMonitor() {
        // The development branch exposes a dedicated read-only inspection action.
        val inspection = source.substringAfter("selectedObservedCanId = null\n                            onInspectConnection()")
            .substringBefore("if(externalBusy")
        assertTrue(source.contains("selectedObservedCanId = null\n                            onInspectConnection()"))
        assertTrue(inspection.contains("enabled = !state.isDoIpActive && !state.isCapturing && !state.isSendingRequest"))
        assertTrue(inspection.contains("stringResource(R.string.can_console_inspect_connection)"))
        assertTrue(source.contains("else selectedMonitorProfile in availableRawCanProfiles) && !state.isDoIpActive"))
        assertTrue(source.contains("profile(it.isExtended, state.bitrate) in transmitRawCanProfiles"))
    }

    @Test fun automaticDefaultKeepsManualProfilesVisibleAndHardwareGated() {
        val model = viewModelSources()
        assertTrue(model.contains("val autoCanProfile: Boolean = true"))
        assertTrue(source.contains("val listedCanProfiles = setOf(6, 7, 8, 9)"))
        assertTrue(source.contains("listedCanProfiles.sorted().forEach"))
        assertTrue(source.contains("enabled = selected in selectableCanProfiles"))
        assertTrue(source.contains("onAutomaticProfile()"))
        assertFalse(source.contains("selectableCanProfiles.minOrNull()"))
    }

    @Test fun automaticProfileReselectionClearsOnlyCaptureSpecificEvidence() {
        val model = viewModelSources()
        val auto = model.substringAfter("fun selectAutomaticCanProfile()")
            .substringBefore("fun startSelectedCanMonitor()")
        assertTrue(auto.contains("activeCanCaptureFile?.delete()"))
        assertTrue(auto.contains("activeCanCaptureFile = null"))
        assertTrue(auto.contains("autoCanProfileConfirmed = false"))
        assertTrue(auto.contains("consoleContextGeneration = ++canConsoleContextGeneration"))
        assertTrue(auto.contains("rawText = \"\""))
        assertTrue(auto.contains("captureArchiveRequired = false"))
        assertTrue(auto.contains("observedCanIds = emptySet(), report = null, receivedFrameCount = 0L"))
        assertTrue(auto.contains("passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused"))
        assertTrue(auto.contains("appendCanConsoleSystemEvent("))
        assertFalse(auto.contains("resetConsoleEventJournal()"))
        assertFalse(auto.contains("obdManager.disconnect()"))
        val manual = model.substringAfter("fun setCanConsoleMonitorProfile(")
            .substringBefore("fun selectAutomaticCanProfile()")
        assertTrue(manual.contains("passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused"))
    }

    @Test fun automaticFailureLocksOnlyAutomaticModeUntilContextReset() {
        val model = viewModelSources()
        assertTrue(model.contains("val autoCanProfileLocked: Boolean = false"))
        assertTrue(model.contains("if (state.autoCanProfileLocked || state.isCapturing"))
        assertTrue(model.contains("isCapturing = false, autoCanProfileFailed = true,"))
        assertTrue(model.contains("autoCanProfileLocked = detection.exhaustiveFailure && !refused && !disconnected"))
        assertFalse(model.contains("autoCanProfileLocked = live.autoCanProfileLocked || automatic"))
        assertTrue(model.contains("autoCanProfileLocked = false,"))
        assertTrue(source.contains("enabled = !state.autoCanProfileLocked"))
        val manual = model.substringAfter("fun setCanConsoleMonitorProfile(")
            .substringBefore("fun selectAutomaticCanProfile()")
        assertFalse(manual.contains("autoCanProfileLocked = false"))
        assertTrue(source.contains("enabled = selected in selectableCanProfiles"))
    }

    @Test fun autoLabelShowsSpeedAndFormatOnlyWhenTrafficConfirmsTheProfile() {
        assertTrue(source.contains("state.autoCanProfile && state.autoCanProfileConfirmed && !state.autoCanProfileFailed"))
        assertTrue(source.contains("\$automaticLabel — \$profileLabel"))
        assertTrue(source.contains("state.bitrate / 1000, if (monitorCan29Bit) 29 else 11"))
        assertTrue(source.contains("state.autoCanProfileFailed -> R.string.can_auto_profile_failed"))
        assertTrue(source.contains("onProfileChange(extended, speed)"))
        assertTrue(source.contains("onExportRecent"))
        val model = viewModelSources()
        assertTrue(model.contains("obdManager.negotiatedMonitorCanProfile()"))
        assertTrue(model.contains("autoCanProfileConfirmed = automatic && autoTrafficSeen.get() &&"))
        assertTrue(model.contains("!unparsedDlc.get() && !monitorFailed.get()"))
        assertTrue(model.contains("autoCanProfileFailed = automatic && (autoTimedOut.get() || archiveFailed)"))
    }

    @Test fun automaticSilenceTimerDoesNotCancelAdapterRestoration() {
        val model = viewModelSources()
        val monitor = model.substringAfter("fun startCanMonitor(").substringBefore("fun discardCanMonitor(")
        val timeout = monitor.substringAfter("if (automatic) autoProbeTimeout = launch {")
            .substringBefore("}, onMonitorFailure")
        assertTrue(timeout.contains("live.capturePhase == CanCapturePhase.MONITORING"))
        assertTrue(timeout.contains("!monitorFailed.get() && !autoTrafficSeen.get()"))
        val restoring = monitor.substringAfter("onRestoring = {")
            .substringBefore("}) { chunk ->")
        assertTrue(restoring.contains("setCapturePhase(CanCapturePhase.RESTORING)"))
        assertTrue(restoring.contains("autoProbeTimeout?.cancel()"))
        assertFalse(restoring.contains("monitorJob.cancel()"))
    }

    @Test fun monitorRefusalDoesNotRevokeTransmitProfileSelectionOrHideStop() {
        assertTrue(source.contains("val selectableCanProfiles = availableRawCanProfiles + transmitRawCanProfiles"))
        assertTrue(source.contains("listedCanProfiles.sorted().forEach"))
        assertTrue(source.contains("isAvailable && (if (state.autoCanProfile) !state.autoCanProfileLocked else selectedMonitorProfile in availableRawCanProfiles)"))
        assertTrue(source.contains("enabled = state.isDoIpActive || (state.isCapturing && state.capturePhase != CanCapturePhase.RESTORING)"))
        val start = source.substringAfter("// Keep Start/Stop and the adapter status in view during setup.")
            .substringBefore("enabled = !externalBusy && isAvailable")
        assertFalse(start.contains("scrollToItem"))
    }

    @Test fun transmitAdmissionDoesNotDependOnPassiveCapturePermission() {
        val submit = source.substringAfter("enabled = CanConsoleCapabilityPolicy.canSubmit(")
            .substringBefore("modifier = Modifier.fillMaxWidth()")
        assertTrue(submit.contains("monitorAvailable = rawProfileAvailable"))
        assertTrue(submit.contains("canTransmit = canTransmitAvailable"))
        assertFalse(submit.contains("isAvailable"))
        val confirm = source.substringAfter("val canConfirm = CanConsoleCapabilityPolicy.canConfirmPhysicalTx(")
            .substringBefore("AlertDialog(")
        assertTrue(confirm.contains("in transmitRawCanProfiles"))
        assertTrue(confirm.contains("canTransmit = canTransmitAvailable"))
        assertTrue(confirm.contains("currentContextGeneration = state.consoleContextGeneration"))
        assertTrue(confirm.contains("state.bitrate != 33_333"))
        assertFalse(confirm.contains("isAvailable"))
        assertTrue(source.contains("R.string.can_console_tx_profile_unavailable"))
        for (locale in listOf("values", "values-fr")) {
            val strings = File("src/main/res/$locale/strings.xml").readText()
            assertTrue(strings.contains("name=\"can_console_tx_profile_unavailable\""))
        }
    }

    @Test fun standardRequestOpensUnfilteredJournalAndFollowsTerminalResponse() {
        val send = source.substringAfter("pendingRawFrameInput =").substringBefore("enabled = CanConsoleCapabilityPolicy.canSubmit(")
        assertTrue(send.contains("showConsoleHistory = true"))
        assertTrue(send.contains("selectedObservedCanId = null"))
        assertTrue(send.contains("captureListState.scrollToItem(2)"))
        val follow = source.substringAfter("LaunchedEffect(followConsole,state.consoleContextGeneration,consoleJournalState)")
            .substringBefore("val journalLocale=")
        assertTrue(follow.contains("if(followConsole)"))
        assertTrue(follow.contains("last!=null && last!=followedId && count>0 && !consoleJournalState.isScrollInProgress"))
        assertTrue(follow.contains("consoleJournalState.scrollToItem(count-1)"))
        assertTrue(follow.contains("followedId=last"))
    }

    @Test fun monitorFailureIsRecordedBeforeDisconnectDetachesTheJob() {
        val model = viewModelSources()
            .substringAfter("fun startCanMonitor(").substringBefore("fun discardCanMonitor(")
        val failure = model.substringAfter("} catch (error: Exception) {\n                finishPreview()")
        val record = failure.indexOf("recordConsoleEvents(trailingEvents + failureEvent,journalToken)")
        val cleanup = failure.indexOf("reportConnectionLoss(error)")
        assertTrue(record >= 0)
        assertTrue(cleanup > record)
    }

    @Test fun fullCanExportDisclosesSelectedProfileWithoutClaimingOldEventsMatch() {
        val model = viewModelSources()
            .substringAfter("fun exportCanCapture(").substringBefore("fun exportModuleInventory(")
        assertTrue(model.contains("R.string.can_console_export_active_profile"))
        assertTrue(model.contains("snapshot.bitrate, if (snapshot.monitorCan29Bit) 29 else 11"))
        assertTrue(model.contains("snapshot.receivedFrameCount"))
        for (locale in listOf("values", "values-fr")) {
            val strings = File("src/main/res/$locale/strings.xml").readText()
            val profile = strings.lineSequence().single { it.contains("name=\"can_console_export_active_profile\"") }
            assertTrue(profile.contains("%1\$d") && profile.contains("%2\$d") && profile.contains("%3\$d"))
        }
    }

    @Test fun ecuInventoryExportsCanNegotiationWithoutClaimingEcuDiscovery() {
        val model = viewModelSources()
            .substringAfter("fun exportModuleInventory(")
            .substringBefore("fun exportFullObdScan(")
        assertTrue(model.contains("put(\"adapterCanNegotiation\", JSONObject().apply"))
        assertTrue(model.contains("put(\"physicalObdChannelAvailable\", commandChannel)"))
        assertTrue(model.contains("put(\"canHeadersAccepted\", adapter.supportsCanHeaders)"))
        assertTrue(model.contains("put(\"passiveMonitorCandidates\", JSONArray(passiveCandidates))"))
        assertTrue(model.contains("put(\"rawCanCaptureVerifiedByThisExport\", false)"))
        assertTrue(model.contains("adapter.rawProbeLog.take(32).map { it.take(384) }"))
        assertTrue(model.contains("put(\"completeVehicleCoverageVerified\", false)"))
        assertTrue(model.contains("put(\"oemIdentityVerified\", false)"))
        assertTrue(model.contains("beforePublish = { check(current()) }"))
        assertFalse(model.contains("captureCanMonitor("))
    }

    @Test fun failedArchiveCanExportRecentDiagnosticsWithoutClaimingCompleteness() {
        assertTrue(source.contains("onExportRecent != null && !canExportAvailable"))
        assertTrue(source.contains("!state.isCapturing && !state.isSendingRequest && !state.isDoIpActive"))
        val model = viewModelSources()
            .substringAfter("fun exportRecentCanDiagnostics(").substringBefore("fun exportCanCapture(")
        assertTrue(model.contains("put(\"completeCapture\", false)"))
        assertTrue(model.contains("put(\"scope\", \"bounded-recent-memory-window\")"))
        assertTrue(model.contains("state.consoleContextGeneration == snapshot.consoleContextGeneration"))
        assertTrue(model.contains("beforePublish = { check(current()) }"))
        assertTrue(model.contains("put(\"recentRawRx\", snapshot.rawText)"))
        assertTrue(model.contains("put(\"canIdBits\", if (snapshot.monitorCan29Bit) 29 else 11)"))
        assertTrue(model.contains("put(\"selectedCanProfile\", DiagnosticRouteSelector.rawCanProfile("))
        assertTrue(model.contains("put(\"decodedPhysicalRxFrames\", snapshot.receivedFrameCount)"))
        assertTrue(model.contains("put(\"captureArchiveRequired\", snapshot.captureArchiveRequired)"))
    }

    @Test fun disconnectedConsoleHasDirectAdapterRecoveryWithoutEnablingRawCommands() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val entry = ui.substringAfter("DiagTab.CAN_SNIFFER -> CanSnifferScreen(").substringBefore("DiagTab.DTCS ->")
        assertTrue(entry.contains("onOpenAdapter = { currentTab = DiagTab.ADAPTER }"))
        val recovery = source.substringAfter("if ((!canReadObdAvailable || !isAvailable ||").substringBefore("Text(\n")
        assertTrue(recovery.contains("!state.autoCanProfile && selectedMonitorProfile !in availableRawCanProfiles"))
        assertTrue(recovery.contains("onOpenAdapter != null"))
        assertTrue(recovery.contains("OutlinedButton(onClick = onOpenAdapter"))
        assertTrue(recovery.contains("enabled = !state.isCapturing && !state.isSendingRequest && !state.isDoIpActive"))
        assertFalse(recovery.contains("enabled = !externalBusy"))
        assertTrue(source.contains("enabled = !externalBusy && isAvailable && (if (state.autoCanProfile) !state.autoCanProfileLocked else selectedMonitorProfile in availableRawCanProfiles)"))
    }

    @Test fun profileAndObservedIdMenusCloseWhenConsoleContextChanges() {
        val reset = source.substringAfter("LaunchedEffect(state.consoleContextGeneration)")
            .substringBefore("// The menu describes CAN IDs")
        assertTrue(reset.contains("pendingRawFrameInput = null"))
        assertTrue(reset.contains("monitorFormatMenuExpanded = false"))
        assertTrue(reset.contains("observedEcuMenuExpanded = false"))
    }

    @Test fun disabledCanStartShowsActionableReasonBeforeAnyTransportCommand() {
        assertTrue(source.contains("monitorUnavailableReason: Int?"))
        assertTrue(source.contains("stringResource(monitorUnavailableReason ?: R.string.can_sniffer_unavailable)"))
        assertTrue(source.contains("R.string.can_monitor_profile_not_admitted"))
        assertTrue(source.contains("R.string.can_console_read_only_available"))
        val model = viewModelSources()
            .substringAfter("fun canMonitorUnavailableReason(): Int?")
            .substringBefore("fun canReadEnhancedUds(): Boolean")
        assertTrue(model.contains("!obdManager.isObdCommandChannelAvailable"))
        assertTrue(model.contains("!_adapter.value.supportsCanHeaders"))
        assertTrue(model.contains("availableMonitorCanProfiles().isEmpty()"))
    }

    @Test fun recentCaptureRefusalBelongsToCurrentCaptureNotCumulativeJournal() {
        val model = viewModelSources()
        val monitor = model.substringAfter("fun startCanMonitor(").substringBefore("fun discardCanMonitor(")
        assertTrue(monitor.contains("passiveMonitorCommandRejected = false"))
        assertTrue(monitor.contains("passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused"))
        assertTrue(model.contains("put(\"passiveMonitorCommandRejected\", snapshot.passiveMonitorCommandRejected)"))
        assertFalse(model.contains("put(\"passiveMonitorCommandRejected\", snapshot.consoleHistory.any"))
        assertTrue(model.contains("R.string.can_monitor_command_rejected"))
    }

    @Test fun monitorAdmissionExplainsPhysicalChannelHeaderAndProfileFailures() {
        val model = viewModelSources()
            .substringAfter("fun startCanMonitor(").substringBefore("fun stopCanMonitor(")
        assertTrue(model.contains("!obdManager.isObdCommandChannelAvailable"))
        assertTrue(model.contains("R.string.can_monitor_no_physical_channel"))
        assertTrue(model.contains("!_adapter.value.supportsCanHeaders"))
        assertTrue(model.contains("R.string.can_monitor_no_header_capability"))
        assertTrue(model.contains("R.string.can_monitor_profile_not_admitted"))
        assertTrue(model.contains("appendCanConsoleSystemEvent(unavailable, succeeded = false)"))
        for (locale in listOf("values", "values-fr")) {
            val resources = File("src/main/res/$locale/strings.xml").readText()
            for (name in listOf("can_monitor_no_physical_channel",
                "can_monitor_no_header_capability", "can_monitor_profile_not_admitted")) {
                assertTrue("$locale must contain $name", resources.contains("name=\"$name\""))
            }
        }
    }

    @Test fun rawPhysicalRxAppearsDuringExchangeWithoutDuplicatingTerminalRx() {
        val model = viewModelSources()
            .substringAfter("val rawRxStream = CanConsoleRawRxStream()")
            .substringBefore("fun sendSafeObdRequest(")
        val streaming = model.substringAfter("fun persistResponseBatch(")
            .substringBefore("fun drainResponseStream()")
        assertTrue(streaming.contains("recordConsoleEvents(arriving,journalToken)"))
        assertTrue(streaming.contains("_liveCanMonitorState.update { live ->"))
        assertTrue(streaming.contains("if (!ownsRequest(live)) live"))
        assertTrue(model.contains("confirmedConsoleGeneration==live.consoleContextGeneration"))
        assertTrue(model.contains("isCurrentAccountGeneration(confirmedAccountGeneration)"))
        assertTrue(model.contains("confirmedAdapterGeneration==connectionAttemptGeneration&&confirmedVehicle==_vehicle.value"))
        assertTrue(streaming.contains("consoleHistory = (live.consoleHistory + arriving).takeLast(300)"))
        assertTrue(streaming.contains("retainObservedCanIds(live.observedCanIds, records)"))
        assertEquals(3, Regex("val terminalEvents = if \\(rawRxStream\\.recordCount == 0L\\)")
            .findAll(model).count())
        assertFalse(model.contains("} + receivedEvents + errorEvent"))
        assertTrue(model.contains("recordConsoleEvents(terminalEvents+errorEvent,journalToken)"))
    }

    @Test fun rejectedCaptureStartsExposeReasonWithoutOpeningHistory() {
        val model = viewModelSources()
        val admission = model.substringAfter("fun startCanMonitor(")
            .substringBefore("// A cancelled-before-start session")
        val license = admission.substringAfter("if (!requirePremiumLicense())")
            .substringBefore("if (_liveCanMonitorState.value.isDoIpActive")
        assertTrue(license.contains("R.string.license_required_for_feature"))
        assertTrue(license.contains("_liveCanMonitorState.update { it.copy(message = message) }"))
        val locked = admission.substringAfter("if (automatic && _liveCanMonitorState.value.autoCanProfileLocked)")
            .substringBefore("val autoCandidates")
        assertTrue(locked.contains("R.string.can_auto_profile_failed"))
        assertTrue(locked.contains("appendCanConsoleSystemEvent(message, succeeded = false)"))
        assertTrue(locked.contains("_liveCanMonitorState.update { it.copy(message = message) }"))
        assertTrue(admission.contains("reportConsoleBusy()"))
    }

    @Test fun failedRequestsPublishErrorBeforeDisconnectCleanup() {
        val model = viewModelSources()
        val raw = model.substringAfter("val rawRxStream = CanConsoleRawRxStream()")
            .substringBefore("fun sendSafeObdRequest(")
            .substringAfter("} catch (error: Exception) {")
        val obd = model.substringAfter("fun sendSafeObdRequest(")
            .substringBefore("fun canExportCanCapture(")
            .substringAfter("} catch (error: Exception) {")
        for (failure in listOf(raw, obd)) {
            val record = failure.indexOf("recordConsoleEvents(")
            val state = failure.indexOf("_liveCanMonitorState.update{live->")
            val cleanup = failure.indexOf("reportConnectionLoss(error)")
            assertTrue(record >= 0)
            assertTrue(state > record)
            assertTrue(cleanup > state)
        }
    }

    @Test fun restoredCanProtocolIsCheckedBeforeReleasingAdapter() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
            .substringAfter("suspend fun captureCanMonitor(")
            .substringBefore("suspend fun sendRawCanFrameWithStatus(")
        val restore = manager.substringAfter("val commands = CanMonitorProtocolPolicy.restoreCommands(")
        val verify = restore.indexOf("boundCommand(\"ATDPN\", 1_500L)")
        val disconnect = restore.indexOf("disconnect()")
        assertTrue(verify >= 0 && disconnect > verify)
        assertTrue(restore.contains("originalProfile.protocol in 6..9"))
        assertTrue(restore.contains("CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol, reply)"))
        assertTrue(restore.contains("if (!restored)"))
    }

    @Test fun failedMonitorInterruptNeverSendsConfigurationIntoAnUnverifiedCommandMode() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
            .substringAfter("suspend fun captureCanMonitor(")
            .substringBefore("suspend fun sendRawCanFrameWithStatus(")
        val restore = manager.substringAfter("val interrupt = runCatching")
        val refusal = restore.indexOf("restored = interrupt.isSuccess")
        val skip = restore.indexOf("if (!restored) break")
        val command = restore.indexOf("val result = runCatching { boundCommand(command, 1_000L) }")
        val disconnect = restore.indexOf("disconnect()")
        assertTrue(refusal >= 0 && skip > refusal && command > skip && disconnect > command)
        assertTrue(restore.contains("OBD restoration skipped: monitor interrupt not acknowledged"))
        assertTrue(restore.contains("if (!accepted) restored = false"))
    }

    @Test fun monitorAdmissionIsBoundedAndDisconnectIsScopedToCurrentTransport() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
            .substringAfter("suspend fun captureCanMonitor(")
            .substringBefore("suspend fun sendRawCanFrameWithStatus(")
        assertTrue(manager.contains("withTimeoutOrNull(5_000L)"))
        assertTrue(manager.contains("commandSessionMutex.lock(monitorLockOwner)"))
        assertTrue(manager.contains("commandSessionMutex.holdsLock(monitorLockOwner)"))
        assertTrue(manager.contains("commandSessionMutex.unlock(monitorLockOwner)"))
        val restore = manager.substringAfter("if (!restored) {")
        val atomic = restore.indexOf("synchronized(adapterLifecycleLock)")
        val epoch = restore.indexOf("transportSessionEpoch.isCurrent(requestedEpoch)")
        val disconnect = restore.indexOf("disconnect()")
        assertTrue(atomic >= 0 && epoch > atomic && disconnect > epoch)
    }

    @Test fun captureAndHistoryWaitForCancelledTransportCleanup() {
        val model = viewModelSources()
        val admission = model.substringAfter("fun startCanMonitor(")
            .substringBefore("val unavailable = when")
        for (job in listOf("fullObdScanJob", "mileageAuditJob", "enhancedUdsJob",
            "functionalTestJob", "nativeFunctionalCleanup", "connectionAttemptJob")) {
            assertTrue(admission.contains("$job?.isCompleted == false"))
        }
        val request = model.substringAfter("fun sendSafeObdRequest(")
            .substringBefore("val txEvent")
        val clear = model.substringAfter("fun clearCanConsoleHistory()")
            .substringBefore("activeCanCaptureFile?.delete()")
        for (block in listOf(request, clear)) {
            assertTrue(block.contains("detachedCanMonitorJob?.isCompleted == false"))
            assertFalse(block.contains("detachedCanMonitorJob?.isActive == true"))
        }
    }

    @Test fun consoleTransmissionCannotOvertakeOtherDiagnosticCampaigns() {
        val model = viewModelSources()
        val coordinator = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val guard = coordinator.substringAfter("internal fun diagnosticCampaignPending()")
            .substringBefore("internal fun functionalCampaignBlocked()")
        for (job in listOf("fullObdScanJob", "mileageAuditJob", "enhancedUdsJob",
            "functionalTestJob", "nativeFunctionalCleanup", "connectionAttemptJob")) {
            assertTrue(job, guard.contains("$job?.isCompleted == false"))
        }
        val confirm = model.substringAfter("fun confirmRawCanConsoleFrame(")
            .substringBefore("fun sendRawCanConsoleFrame(")
        assertTrue(confirm.contains("busy = functionalCampaignBlocked()"))
        val raw = model.substringAfter("fun sendRawCanConsoleFrame(")
            .substringBefore("val txEvent")
        val obd = model.substringAfter("fun sendSafeObdRequest(")
            .substringBefore("val txEvent")
        for (path in listOf(raw, obd)) {
            assertTrue(path.contains("diagnosticCampaignPending()"))
            assertTrue(path.contains("reportConsoleBusy()"))
            assertTrue(path.contains("detachedCanMonitorJob?.isCompleted == false"))
        }
        assertTrue(obd.contains("if (!requirePremiumLicense()) return"))
        val profile = model.substringAfter("fun setCanConsoleMonitorProfile(")
            .substringBefore("activeCanCaptureFile?.delete()")
        assertTrue(profile.contains("canMonitorJob?.isCompleted == false"))
        assertTrue(profile.contains("canRequestJob?.isCompleted == false"))
    }

    @Test fun stoppingDuringSetupDoesNotCertifyAnEmptyArchive() {
        val model = viewModelSources()
            .substringAfter("fun startCanMonitor(").substringBefore("fun discardCanMonitor(")
        assertTrue(model.substringAfter("onMonitorAttempt = {").substringBefore("onMonitorFailure =").contains("monitorAttempted.set(true)"))
        val cancellation = model.substringAfter("catch (cancelled: CancellationException) {\n                finishPreview()")
            .substringBefore("catch (error: Exception)")
        assertTrue(cancellation.contains("captureArchive?.isComplete == true && monitorAttempted.get()"))
        assertTrue(cancellation.contains("!obdManager.passiveCanMonitorExplicitlyRefused"))
        assertTrue(cancellation.contains("rawArchiveFailed = archiveFailed"))
    }

    @Test fun capturePhasesAndRefusalSurviveCancellationUntilCleanupFinishes() {
        val model = viewModelSources()
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
            .substringAfter("suspend fun captureCanMonitor(")
            .substringBefore("suspend fun sendRawCanFrameWithStatus(")
        assertTrue(model.contains("capturePhase = CanCapturePhase.PREPARING"))
        assertTrue(model.contains("setCapturePhase(CanCapturePhase.MONITORING)"))
        assertTrue(model.contains("setCapturePhase(CanCapturePhase.RESTORING)"))
        assertTrue(model.contains("onRestoring = {"))
        assertTrue(model.contains("monitorSilenceNotice?.cancel()"))
        assertTrue(model.contains("!monitorFailed.get() && !obdManager.passiveCanMonitorExplicitlyRefused"))
        val cleanup = manager.substringAfter("withContext(NonCancellable)")
        assertTrue(cleanup.contains("refusedByReply || monitorErrors.explicitlyRefused"))
        assertTrue(cleanup.contains("passiveMonitorRefused = true"))
        assertTrue(cleanup.contains("onMonitorFailure()"))
        assertTrue(source.contains("R.string.can_capture_preparing"))
        assertTrue(source.contains("R.string.can_capture_restoring"))
        assertTrue(source.contains("state.capturePhase != CanCapturePhase.RESTORING"))
    }

    @Test fun silentBusNoticeKeepsPhysicalMonitorRunningAndLeavesStopAvailable() {
        val model=viewModelSources()
        val capture=model.substringAfter("fun startCanMonitor(")
            .substringBefore("fun discardCanMonitor(")
        val begin=capture.substringAfter("onMonitorAttempt = {")
            .substringBefore("onMonitorFailure = {")
        assertTrue(begin.contains("if (!automatic) monitorSilenceNotice = launch {"))
        assertTrue(begin.contains("delay(6_000L)"))
        assertTrue(begin.contains("!validatedRxSeen.get()"))
        assertTrue(begin.contains("live.capturePhase == CanCapturePhase.MONITORING"))
        assertTrue(begin.contains("R.string.can_monitor_silent_bus_notice"))
        assertTrue(begin.contains("publishCaptureDiagnostic(notice, false)"))
        val passiveNotice=begin.substringAfter("if (!automatic) monitorSilenceNotice = launch {")
            .substringBefore("if (automatic) autoProbeTimeout = launch {")
        assertFalse(passiveNotice.contains("monitorJob.cancel()")) // auto discovery has separate policy
        assertTrue(capture.contains("if (frames.any { it.direction == \"RX\" }) validatedRxSeen.set(true)"))
        assertTrue(capture.contains("monitorSilenceNotice?.cancel()"))
        assertFalse(begin.contains("sendRawCanFrame("))
        for (locale in listOf("values","values-fr")) {
            val strings=File("src/main/res/$locale/can_monitor_silent_notice.xml").readText()
            assertTrue(strings.contains("name=\"can_monitor_silent_bus_notice\""))
        }
    }

    @Test fun failedOrUnparsedMonitorCannotKeepProvisionalAutomaticConfirmation() {
        val model=viewModelSources()
        val probe=model.substringAfter("fun probeAutoCanCandidate(").substringBefore("fun startCanMonitor(")
        assertTrue(probe.contains("if(batch.discardedLines>0)monitorRejected=true"))
        assertTrue(probe.contains("observeBatch(framer.drainTrailing())"))
        val monitor=model.substringAfter("fun startCanMonitor(").substringBefore("fun discardCanMonitor(")
        assertTrue(monitor.contains("fun invalidateAutoConfirmation()"))
        assertTrue(monitor.contains("unparsedDlc.set(true)"))
        assertTrue(monitor.contains("monitorFailed.set(true)"))
        assertTrue(monitor.contains("val archiveFailed = !monitorAttempted.get() || monitorFailed.get()"))
        assertTrue(monitor.contains("succeeded = !archiveFailed && (!automatic || autoConfirmed)"))
        assertTrue(monitor.contains("succeeded = !archiveFailed && !(automatic && autoTimedOut.get())"))
        assertTrue(monitor.contains("rawArchiveFailed=archiveFailed"))
        assertTrue(monitor.contains("if (unparsedDlc.get() || archiveFailed) null"))
    }

    @Test fun automaticDiscoveryDoesNotShowAnUnrelatedManualProfileWarning() {
        assertTrue(source.contains("!state.autoCanProfile && selectedMonitorProfile !in availableRawCanProfiles"))
        for (locale in listOf("values", "values-fr")) {
            val strings = File("src/main/res/$locale/strings.xml").readText()
            assertTrue(strings.contains("name=\"can_capture_analysis_window\""))
        }
    }

    @Test fun emptyAutoCandidatesReportPhysicalRefusalRatherThanGenericFailure() {
        val vm = viewModelSources()
        val block = vm.substringAfter("if (automatic && autoCandidates.isEmpty()) {")
            .substringBefore("val captureExtended")
        assertTrue(block.contains("passiveCanMonitorExplicitlyRefused -> R.string.can_monitor_command_rejected"))
        assertTrue(block.contains("autoCanProfileLocked = false"))
        assertTrue(block.contains("passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused"))
        assertFalse(block.contains("disconnect("))
    }

    @Test fun clearingConsoleHistoryPreservesPhysicalMonitorRefusal() {
        val model = viewModelSources()
        val clear = model.substringAfter("fun clearCanConsoleHistory()").substringBefore("fun stopConsoleFromOtherScreen")
        assertTrue(clear.contains("passiveMonitorCommandRejected = obdManager.passiveCanMonitorExplicitlyRefused"))
        assertFalse(clear.contains("passiveMonitorCommandRejected = false"))
    }

    @Test fun startRejectsExistingPublishedCaptureOwnership() {
        val vm = viewModelSources()
        val admission = vm.substringAfter("fun startCanMonitor(").substringBefore("val autoCandidates")
        assertTrue(admission.contains("it.isDoIpActive || it.isCapturing || it.isSendingRequest"))
    }

    @Test fun consoleOwnsItsReservationsAndSharesOnlyParentSessionLifetime() {
        val console = File("src/main/java/com/camarodiag/gen5/ui/CanConsoleViewModel.kt").readText()
        val main = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        assertFalse(console.contains("with(host)"))
        assertTrue(console.contains("private val consoleScope get() = host.viewModelScope"))
        for (reservation in listOf("canMonitorJob", "canRequestJob", "detachedCanMonitorJob", "detachedCanRequestJob")) {
            assertTrue(console.contains("internal var $reservation: Job? = null\n        private set(value)"))
            assertTrue(main.contains("internal val $reservation get() = canConsoleViewModel.$reservation"))
        }
        assertTrue(console.contains("private var activeCanCaptureFile: File? = null"))
        assertFalse(main.contains("var activeCanCaptureFile"))
        assertTrue(main.indexOf("private val canConsoleViewModel =") in 0 until main.indexOf("    init {"))
        assertTrue(main.contains("canConsoleViewModel.takeJobsForShutdown()"))
    }

    @Test fun failedAutomaticProbeKeepsRefusalAndDisconnectedReasonsDistinct() {
        val vm = viewModelSources()
        val block = vm.substringAfter("val selected = detection.selected").substringBefore("selectedExtended = selected.extended")
        assertTrue(block.contains("val refused = obdManager.passiveCanMonitorExplicitlyRefused"))
        assertTrue(block.contains("refused -> R.string.can_monitor_command_rejected"))
        assertTrue(block.contains("disconnected -> R.string.can_monitor_no_physical_channel"))
        assertTrue(block.contains("detection.exhaustiveFailure && !refused && !disconnected"))
        assertTrue(block.contains("passiveMonitorCommandRejected = refused"))
    }

    @Test fun explicitPassiveMonitorRefusalDisablesCaptureWithoutRemovingObdOrManualRecovery() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/CanConsoleViewModel.kt").readText()
        val availability = model.substringAfter("fun canMonitorAvailable()")
            .substringBefore("fun canMonitorUnavailableReason()")
        assertTrue(availability.contains("!obdManager.passiveCanMonitorExplicitlyRefused"))
        val start = model.substringAfter("fun startCanMonitor(")
            .substringBefore("fun discardCanMonitor(")
        val refusal = start.substringAfter("if (obdManager.passiveCanMonitorExplicitlyRefused)")
        assertTrue(refusal.contains("R.string.can_monitor_command_rejected"))
        assertTrue(refusal.contains("passiveMonitorCommandRejected = true"))
        assertTrue(refusal.contains("return"))
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val menu = ui.substringAfter("DropdownMenu(expanded = monitorFormatMenuExpanded")
        assertTrue(menu.contains("enabled = isAvailable && !state.autoCanProfileLocked && availableRawCanProfiles.isNotEmpty()"))
        assertTrue(menu.contains("enabled = selected in selectableCanProfiles"))
    }
}
