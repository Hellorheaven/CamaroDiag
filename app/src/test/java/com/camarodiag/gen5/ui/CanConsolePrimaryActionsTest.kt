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

    @Test fun captureAndSendArePrimaryActionsNotHiddenUnderExpertTools() {
        val capture = source.indexOf("onStart(monitorCan29Bit)")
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
        assertTrue(source.contains("consoleScrollState.scrollTo(consoleScrollState.maxValue)"))
        assertTrue(source.contains("state.isCapturing && state.rawText.isNotBlank()"))
        assertTrue(source.contains("state.rawText.takeLast(1200)"))
        assertTrue(source.contains("profile(it.isExtended, state.bitrate) in transmitRawCanProfiles"))
        assertFalse(source.contains("profile(it.isExtended, state.bitrate) in availableRawCanProfiles"))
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
}
