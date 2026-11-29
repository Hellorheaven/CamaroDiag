package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class UpdatesScreenFirmwareAvailabilityTest {
    private val updateScreen = File("src/main/java/com/camarodiag/gen5/ui/UpdateManager.kt").readText()
    private val navigation = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
    @Test fun appAndFirmwareUpdatesShareTheSameScreen() {
        assertTrue(navigation.contains("DiagTab.UPDATES -> LazyColumn"))
        assertTrue(navigation.contains("item { AboutUpdateCard() }"))
        assertTrue(navigation.contains("FirmwareUpdateCard("))
        assertTrue(navigation.contains("DiagTab.ABOUT -> LazyColumn"))
    }
    @Test fun firmwareFlashRemainsDisabledUntilDeviceProtocolSupportsIt() {
        val firmware = updateScreen.substringAfter("fun FirmwareUpdateCard(")
            .substringBefore("@Composable\nfun AboutUpdateCard()")
        assertTrue(firmware.contains("enabled = false"))
        assertTrue(firmware.contains("firmware_update_unavailable"))
        assertTrue(firmware.contains("isConnectorUsbLabel"))
        assertFalse(firmware.contains("onFlash"))
    }
}
