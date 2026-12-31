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
        assertTrue(navigation.contains("FirmwareUsbUpdateCard("))
        assertTrue(navigation.contains("DiagTab.ABOUT -> LazyColumn"))
        val updates = navigation.substringAfter("DiagTab.UPDATES -> LazyColumn").substringBefore("DiagTab.ABOUT -> LazyColumn")
        val about = navigation.substringAfter("DiagTab.ABOUT -> LazyColumn").substringBefore("DiagTab.OBD_SCAN ->")
        assertTrue(updates.contains("DebugDownloadsScreen()"))
        assertTrue(updates.contains("romInspection = {"))
        assertFalse(updates.contains("FirmwareUpdateCard("))
        assertTrue(Regex("FirmwareUsbUpdateCard\\(").findAll(updates).count() == 1)
        assertFalse(about.contains("AboutUpdateCard("))
        assertFalse(about.contains("DebugDownloadsScreen()"))
        assertTrue(Regex("AboutUpdateCard\\(ownerTestsAllowed\\)").findAll(navigation).count() == 1)
    }
    @Test fun romProbeIsSeparateAndOwnerOnly() {
        val rom = File("src/main/java/com/camarodiag/gen5/ui/FirmwareRomInspectionCard.kt").readText()
        assertTrue(navigation.contains("FirmwareRomInspectionCard("))
        assertFalse(navigation.contains("if (showRomInspection) FirmwareRomInspectionCard("))
        val unified = rom.substringAfter("internal fun FirmwareUsbUpdateCard")
        assertTrue(unified.contains("if(ownerTestsAllowed && romInspection != null)"))
        assertTrue(unified.contains("if(showRomInspection && !running && !checking)romInspection()"))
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

    @Test fun firstInstallUsesExistingOwnerRoleAndUpdateDoesNotRequireIt() {
        val rom = File("src/main/java/com/camarodiag/gen5/ui/FirmwareRomInspectionCard.kt").readText()
        val vm = File("src/main/java/com/camarodiag/gen5/ui/FirmwareUpdatesViewModel.kt").readText()
        val card = rom.substringAfter("internal fun FirmwareUsbUpdateCard")
        assertTrue(navigation.contains("item {\n                        FirmwareUsbUpdateCard("))
        assertTrue(card.contains("if(ownerTestsAllowed)"))
        assertTrue(card.contains("viewModel.firstInstallConnectorFirmware("))
        assertTrue(card.contains("if(!selectFirstInstall){"))
        assertTrue(card.contains("if(selectFirstInstall){"))
        assertTrue(Regex("FirmwareUsbUpdateCard\\(").findAll(navigation).count() == 1)
        assertTrue(card.contains("viewModel.updateConnectorFirmwareFromGitHub("))
        assertTrue(card.contains("OpenDocumentTree()"))
        assertFalse(navigation.contains("FirmwarePackageInspectionCard(accountUid)"))
        val first = vm.substringAfter("internal suspend fun firstInstallConnectorFirmware(")
            .substringBefore("internal suspend fun updateConnectorFirmware(")
        assertTrue(first.contains("checkFirmwareOwnerEligibility(uid)"))
        assertTrue(first.contains("AndroidFirmwareIntegrityUsb.firstInstall("))
        val update = vm.substringAfter("internal suspend fun updateConnectorFirmware(")
            .substringBefore("fun discoverCamaroDiagConnector(")
        assertTrue(update.contains("Esp32FirmwareIntegrity.checksum("))
        assertTrue(update.contains("AndroidFirmwareIntegrityUsb.update("))
        assertFalse(update.contains("checkFirmwareOwnerEligibility"))
        assertFalse(update.contains("FirmwareTrustStore"))
    }

    @Test fun ordinaryFirmwareDownloadHasOnePublicEntryPoint() {
        assertFalse(updateScreen.contains("fun FirmwareUpdateCard("))
        assertFalse(updateScreen.contains("CamaroDiagConnectorDiscovery.isConnectorUsbLabel("))
        assertFalse(navigation.contains("FirmwareUpdateCard("))
        val rom = File("src/main/java/com/camarodiag/gen5/ui/FirmwareRomInspectionCard.kt").readText()
        val card = rom.substringAfter("internal fun FirmwareUsbUpdateCard")
        val publicUpdate = card.substringBefore("if(ownerTestsAllowed){")
        assertTrue(publicUpdate.contains("CamaroDiagFirmwareBenchDownloads.latestBenchImage("))
        assertTrue(publicUpdate.contains("CamaroDiagFirmwareBenchPolicy.BINARY_IMAGE"))
        assertTrue(publicUpdate.contains("viewModel.updateConnectorFirmwareFromGitHub("))
        assertTrue(publicUpdate.indexOf("latestBenchImage(") < publicUpdate.indexOf("viewModel.updateConnectorFirmwareFromGitHub("))
        assertTrue(Regex("viewModel\\.updateConnectorFirmwareFromGitHub\\(").findAll(publicUpdate).count() == 1)
        assertFalse(publicUpdate.contains("CamaroDiagFirmwareBenchPolicy.ASCII_IMAGE"))
        assertFalse(publicUpdate.contains("imagePicker"))
        assertFalse(publicUpdate.contains("checksumPicker"))
        assertFalse(publicUpdate.contains("viewModel.updateConnectorFirmware("))
        assertTrue(publicUpdate.contains("manager.deviceList[device.device.deviceName]==device.device"))
        assertTrue(publicUpdate.contains("target!=null&&granted&&isolated"))
        assertFalse(publicUpdate.contains("currentDebugOwnerUid"))
    }

    @Test fun legacyDiscoveryCardIsGoneAndCannotCreateASecondUpdatePath() {
        val rom = File("src/main/java/com/camarodiag/gen5/ui/FirmwareRomInspectionCard.kt").readText()
        assertFalse(updateScreen.contains("fun FirmwareUpdateCard("))
        assertTrue(navigation.contains("FirmwareUsbUpdateCard("))
        assertTrue(rom.contains("internal fun FirmwareUsbUpdateCard("))
        assertTrue(rom.contains("if(showRomInspection && !running && !checking)romInspection()"))
        assertFalse(navigation.contains("FirmwarePackageInspectionCard(accountUid)"))
    }
}
