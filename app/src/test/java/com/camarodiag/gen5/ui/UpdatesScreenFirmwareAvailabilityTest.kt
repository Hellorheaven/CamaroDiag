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
        assertTrue(navigation.contains("AboutUpdateCard(ownerTestsAllowed)"))
        assertTrue(navigation.contains("FirmwareUpdateCard("))
        assertTrue(navigation.contains("DiagTab.ABOUT -> LazyColumn"))
    }
    @Test fun romProbeIsSeparateAndOwnerOnly() {
        val rom = File("src/main/java/com/camarodiag/gen5/ui/FirmwareRomInspectionCard.kt").readText()
        assertTrue(navigation.contains("if (ownerTestsAllowed) item {\n                        FirmwareRomInspectionCard("))
        assertTrue(rom.contains("0x303a"))
        assertTrue(rom.contains("0x1001"))
        assertTrue(rom.contains("firmware_rom_isolated"))
        assertTrue(rom.contains("hasPermission"))
        assertFalse(rom.contains("Esp32FirstInstallRom.install"))
        assertTrue(rom.contains("ACTION_USB_DEVICE_ATTACHED"))
        assertTrue(rom.contains("selectionGeneration==generation"))
        assertTrue(rom.contains("latestAccount==owner"))
        assertTrue(rom.contains("probeJob?.cancel()"))
        assertTrue(rom.contains("LaunchedEffect(accountUid)"))

    }

    @Test fun packageInspectionIsOwnerOnlyAndNeverStartsAFlash() {
        val review = File("src/main/java/com/camarodiag/gen5/ui/FirmwarePackageInspectionCard.kt").readText()
        assertTrue(navigation.contains("if (ownerTestsAllowed) item { FirmwarePackageInspectionCard(accountUid) }"))
        assertTrue(review.contains("currentDebugOwnerUid()==owner"))
        assertTrue(review.contains("generation==admittedGeneration"))
        assertTrue(review.contains("job?.cancel()"))
        assertTrue(review.contains("operation.ensureActive()"))
        assertTrue(review.contains("CDFI1MAN"))
        assertTrue(review.contains("CDU1-MAN"))
        assertTrue(review.contains("firmware_package_not_authorized"))
        assertFalse(review.contains(".install("))
        assertFalse(review.contains("UsbManager"))
    }

    @Test fun benchArtifactActionsRequireFreshOwnerAuthorization() {
        val firmware = updateScreen.substringAfter("fun FirmwareUpdateCard(")
            .substringBefore("fun AboutUpdateCard(")
        assertTrue(firmware.contains("if (ownerTestsAllowed)"))
        assertTrue(firmware.contains("currentDebugOwnerUid() == owner"))
        assertTrue(firmware.contains("liveAccountUid == owner"))
        assertTrue(firmware.contains("check(authorizeBench(owner))"))
        assertTrue(firmware.contains("benchJob?.cancel()"))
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
