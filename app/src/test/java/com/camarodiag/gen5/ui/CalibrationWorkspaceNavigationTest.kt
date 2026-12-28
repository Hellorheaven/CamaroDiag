package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationWorkspaceNavigationTest {
    @Test fun flexFuelExpertActionsRequireRealCallbacksAndViewModelDelegates() {
        val directory = java.io.File("src/main/java/com/camarodiag/gen5/ui")
        val screen = directory.resolve("CalibrationWorkspaceScreen.kt").readText()
        val app = directory.resolve("CamaroDiagApp.kt").readText()
        val host = directory.resolve("MainViewModel.kt").readText()
        val signature = screen.substringAfter("fun CalibrationWorkspaceScreen(")
            .substringBefore(") {")
        val callbacks = listOf(
            "onReadFlexFuelVatCandidates",
            "onCancelFlexFuelVatCandidates",
            "onPinFlexFuelIdentityBaseline",
            "onClearFlexFuelIdentityBaseline",
            "onPinFlexFuelOperatingSystemBaseline",
            "onClearFlexFuelOperatingSystemBaseline"
        )
        for (callback in callbacks) {
            assertTrue(signature.contains("$callback:"))
            assertTrue(!signature.contains("$callback: () -> Unit = {}"))
            assertTrue(app.contains("$callback = viewModel::"))
        }
        for (capability in listOf(
            "canReadFlexFuelVatCandidates",
            "canPinFlexFuelIdentityBaseline",
            "canClearFlexFuelIdentityBaseline",
            "canPinFlexFuelOperatingSystemBaseline",
            "canClearFlexFuelOperatingSystemBaseline"
        )) {
            assertTrue(signature.contains("$capability: Boolean"))
            assertTrue(app.contains("$capability = viewModel."))
        }
        for (action in listOf(
            "readFlexFuelVatCandidates",
            "cancelFlexFuelVatCandidates",
            "pinFlexFuelIdentityBaseline",
            "clearFlexFuelIdentityBaseline",
            "pinFlexFuelOperatingSystemBaseline",
            "clearFlexFuelOperatingSystemBaseline"
        )) {
            assertTrue(host.contains("calibrationViewModel.$action("))
        }
        assertTrue(screen.contains("onReadVatCandidates = onReadFlexFuelVatCandidates"))
        assertTrue(screen.contains("onCancelVatCandidates = onCancelFlexFuelVatCandidates"))
    }

    @Test fun flexFuelOperatingSystemCaptureKeepsItsOwnSessionProvenance() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val panel = java.io.File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        val export = source.substringAfter("fun exportEcuIdentification")
        assertTrue(source.contains("connectionGeneration = connection"))
        assertTrue(source.contains("acquisitionGeneration = generation"))
        assertTrue(source.contains("captureGmlanIdentityRouteMetadata"))
        assertTrue(source.contains("val stableRouteMetadata = routeBefore?.takeIf { it == routeAfter }"))
        assertTrue(source.contains("stableRouteMetadata != null"))
        assertTrue(source.contains("OperatingSystemTransport.J2534_BRIDGE"))
        assertTrue(source.contains("OperatingSystemTransport.BLUETOOTH_OBD"))
        assertTrue(export.contains("put(\"connectionGeneration\", capture.connectionGeneration)"))
        assertTrue(export.contains("put(\"acquisitionGeneration\", capture.acquisitionGeneration)"))
        assertTrue(export.contains("put(\"capturedAtUtcMillis\", capture.capturedAtUtcMillis)"))
        assertTrue(export.contains("capture.routeMetadata.transportSessionEpoch"))
        assertTrue(export.contains("capture.routeMetadata.adapterHardwareId"))
        assertTrue(export.contains("capture.routeMetadata.protocolNumber"))
        assertTrue(export.contains("capture.routeMetadata.requestCanId"))
        assertTrue(panel.contains("capture.connectionGeneration"))
        assertTrue(panel.contains("capture.acquisitionGeneration"))
        assertTrue(panel.contains("capture.transport.name"))
        assertTrue(panel.contains("capture.routeMetadata"))
    }

    @Test fun localMapWorkflowKeepsWriteOperationsOutOfQuickActions() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
            .substringAfter("item(key = \"workspace\")").substringBefore("if (showDoIp) item")
        assertTrue(source.contains("cal_workflow_local_only"))
        assertTrue(source.contains("onClick = onImportFile"))
        assertTrue(source.contains("onClick = onImportDefinitions"))
        assertTrue(source.contains("jump(\"maps\")"))
        assertTrue(source.contains("state.mapDirty"))
        assertTrue(source.contains("onClick = onExportFile"))
        assertTrue(source.contains("state.inspectionFormat != \"RAW_BINARY\""))
    }

    @Test fun mapEditsCannotBeReplacedByStaleFileWork() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val mapActions = source.substringAfter("fun importCalibrationDefinitions(")
            .substringBefore("fun clearCalibrationFile(")
        assertTrue(mapActions.contains("if (current.mapDirty) return"))
        assertTrue(mapActions.contains("fileGeneration == calibrationFileImportGeneration"))
        assertTrue(mapActions.contains("_vehicle.value == profile"))
        assertTrue(mapActions.contains("_calibrationWorkspace.compareAndSet(current, next)"))
        assertTrue(mapActions.contains("discardEdits = true"))
        assertTrue(mapActions.indexOf("compareAndSet(current, next)") >= 0)
        val apply = mapActions.substringAfter("fun applyCalibrationTableEdits(")
        assertTrue(apply.contains("val operationGeneration = invalidateCalibrationMapOperation()"))
        assertTrue(apply.contains("operationGeneration == calibrationMapOperationGeneration"))
        val codecOutput = apply.indexOf("modifiedBytes = editedBytes")
        val tempWrite = apply.indexOf("createdFile!!.writeBytes(editedBytes)")
        assertTrue(codecOutput >= 0 && apply.indexOf("check(stillCurrent())", codecOutput) > codecOutput)
        assertTrue(tempWrite >= 0 && apply.indexOf("check(stillCurrent())", tempWrite) > tempWrite)
        assertTrue(apply.indexOf("compareAndSet(current, next)") < apply.indexOf("source.delete()"))
        assertTrue(apply.contains("createdFile?.let"))
        val ui = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        assertTrue(ui.contains("onClick = onClearFile, enabled = !state.mapDirty"))
        assertTrue(ui.contains("onClick = onImportFile, enabled = !state.mapDirty"))
    }

    @Test fun menuOwnerControlsLocalAndPhysicalReservations() {
        val directory = java.io.File("src/main/java/com/camarodiag/gen5/ui")
        val host = directory.resolve("MainViewModel.kt").readText()
        val owner = directory.resolve("CalibrationViewModel.kt").readText()
        assertTrue(owner.contains("MutableStateFlow(CalibrationWorkspaceState())"))
        assertTrue(!host.contains("MutableStateFlow(CalibrationWorkspaceState())"))
        assertTrue(host.indexOf("private val calibrationViewModel =") < host.indexOf("    init {"))
        assertTrue(owner.contains("private var calibrationFileImportGeneration"))
        assertTrue(!host.contains("var calibrationFileImportGeneration"))
        assertTrue(owner.contains("private var traceAnalysisJob"))
        assertTrue(host.contains("calibrationViewModel.cancelTraceAnalysis()"))
        assertTrue(!owner.contains("with(host)"))
        for (reservation in listOf("calibrationIdentityJob", "gmlanIdentityJob", "fuelSnapshotJob", "flexFuelArchiveJob", "memoryCaptureJob")) {
            assertTrue(owner.contains("var " + reservation + ": Job? = null"))
            assertTrue(!host.contains("var " + reservation + ": Job? = null"))
        }
        assertTrue(owner.contains("host.admissionChanged(value)"))
        assertTrue(owner.contains("private val calibrationScope get() = host.viewModelScope"))
        assertTrue(host.contains("calibrationViewModel.clearFuelAcquisition()"))
        assertTrue(host.contains("calibrationViewModel.invalidateCalibrationIdentity()"))
        assertTrue(host.contains("calibrationViewModel.invalidateGmlanIdentity()"))
    }

    @Test fun physicalCalibrationActionsReuseSharedTransportAdmissionAndJournal() {
        val directory = java.io.File("src/main/java/com/camarodiag/gen5/ui")
        val host = directory.resolve("MainViewModel.kt").readText()
        val menu = directory.resolve("CalibrationViewModel.kt").readText()
        for (action in listOf("captureJ2534Memory", "readUdsDid", "readUdsDtcs", "readObdbSignal",
            "exportEcuIdentification", "inspectDirectDoIpGateway", "importDoIpBackupProfile",
            "verifyDirectDoIpBackup", "captureDirectDoIpBackup", "exportDoIpMonitoring",
            "confirmDirectDoIpCommand", "readDirectDoIp")) {
            assertTrue(host.contains("calibrationViewModel." + action + "("))
            assertTrue(menu.contains("fun " + action + "("))
        }
        assertTrue(menu.contains("host.launchEnhancedUdsRead(journalDoIp = journalDoIp, block = block)"))
        assertTrue(menu.contains("host.journalDoIpTrace(target, trace, current)"))
        assertTrue(menu.contains("host.replaceScopedUdsDtcs(moduleId, mappedDtcs, current)"))
        assertTrue(menu.contains("commands == null || approval == null"))
        assertTrue(menu.contains("command.generation != _liveCanMonitorState.value.consoleContextGeneration"))
        assertTrue(menu.contains("Staged ECU backup ZIP differs from the verified physical acquisition."))
        assertTrue(host.contains("calibrationViewModel.invalidateMemoryCapture()"))
    }

    @Test fun cellValidationUsesTheSameEncodingAsLocalFileSave() {
        val type = com.camarodiag.gen5.data.obd.CalibrationValueType.U8
        val endian = com.camarodiag.gen5.data.obd.CalibrationEndian.LITTLE
        val codec = com.camarodiag.gen5.data.obd.CalibrationTableCodec
        val definition = com.camarodiag.gen5.data.obd.CalibrationMapDefinition(
            "test", "Test map", 0L, 1, 1, type, endian, 0.5, 0.0, "unit", 0.0, 100.0)
        for (text in listOf("0", "12,5", "100")) {
            assertTrue(codec.acceptsCellValue(definition, text))
            val value = text.replace(',', '.').toDouble()
            assertEquals(1, codec.applyEdits(byteArrayOf(0), definition, listOf(listOf(value))).size)
        }
        for (text in listOf("", "-", "NaN", "Infinity", "-1", "101", "200"))
            org.junit.Assert.assertFalse(codec.acceptsCellValue(definition, text))
        org.junit.Assert.assertFalse(codec.acceptsCellValue(definition.copy(maximum = null), "128"))
        val ui = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        assertTrue(ui.contains("invalidCells.isEmpty()"))
        assertTrue(ui.contains("selectedCell = invalidCells.first()"))
    }

    @Test fun sectionOrderMatchesOptionalPanels() {
        for (doip in listOf(false, true)) for (lfx in listOf(false, true)) {
            val keys = CalibrationWorkspaceNavigation.keys(doip, lfx)
            assertEquals(keys.size, keys.toSet().size)
            assertEquals(if (doip) 1 else -1, keys.indexOf("doip"))
            assertEquals(1 + if (doip) 1 else 0, keys.indexOf("vehicle"))
            assertEquals(if (lfx) keys.indexOf("vehicle") + 1 else -1, keys.indexOf("lfx"))
            assertTrue(keys.indexOf("identity") < keys.indexOf("files"))
            assertEquals(keys.indexOf("files") + 1, keys.indexOf("maps"))
            assertEquals(keys.indexOf("maps") + 1, keys.indexOf("memory"))
        }
    }

    @Test fun partialWritePreviewPublishesOnlyForItsCapturedRequestAndWorkspace() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        assertTrue(source.contains("@Volatile private var partialWritePreviewGeneration"))
        assertTrue(source.contains("@Volatile private var partialWritePreviewJob"))
        val preview = source.substringAfter("fun previewPartialCalibrationWrite(")
            .substringBefore("fun exportCalibrationDefinitionTemplate(")
        assertTrue(preview.indexOf("val snapshot = _calibrationWorkspace.value") <
            preview.indexOf("calibrationScope.launch(Dispatchers.IO)"))
        assertTrue(preview.contains("val previewGeneration = ++partialWritePreviewGeneration"))
        assertTrue(preview.contains("partialWritePreviewJob?.cancel()"))
        for (guard in listOf(
            "previewGeneration == partialWritePreviewGeneration",
            "isCurrentAccountGeneration(ownerGeneration)",
            "hasPremiumLicense()",
            "_vehicle.value == profile",
            "fileGeneration == calibrationFileImportGeneration",
            "workspaceMatches(latest)"
        )) assertTrue("Missing preview publication guard: $guard", preview.contains(guard))
        assertTrue(preview.contains("if (current(latest)) latest.copy("))
        assertTrue(preview.contains("compareAndSet(latest, updated)"))
        assertTrue(preview.contains("mapVerifiedForTargetEcu = false"))
    }
    @Test fun definitionTemplateExportDoesNotPublishIntoAReplacedAccountWorkspace() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val export = source.substringAfter("fun exportCalibrationDefinitionTemplate(")
            .substringBefore("fun importCalibrationDefinitions(")
        assertTrue(export.contains("fun current() = isCurrentAccountGeneration(exportGeneration) && hasPremiumLicense()"))
        assertTrue(export.contains("beforePublish = { check(current()) }"))
        assertEquals(2, Regex("if \\(current\\(\\)\\) state\\.copy\\(").findAll(export).count())
        assertTrue(export.contains("msg_cal_template_exported"))
        assertTrue(export.contains("msg_cal_template_export_failed"))
    }
    @Test fun calibrationFileExportRemainsBoundToItsCapturedWorkspace() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val export = source.substringAfter("fun exportCalibrationFile(")
            .substringBefore("// Enhanced UDS operations reuse the parent’s single transport admission slot.")
        for (guard in listOf(
            "val workspace = _calibrationWorkspace.value",
            "val fileGeneration = calibrationFileImportGeneration",
            "fileGeneration == calibrationFileImportGeneration",
            "latest.importedFilePath == workspace.importedFilePath",
            "latest.activeFilePath == workspace.activeFilePath",
            "!latest.mapDirty",
            "(latest.activeFilePath ?: latest.importedFilePath) == selectedPath",
            "beforePublish = { check(current()) }"
        )) assertTrue("Missing calibration export context guard: $guard", export.contains(guard))
        assertEquals(0, "if (current()) _calibrationWorkspace.update".toRegex().findAll(export).count())
        assertEquals(2, "if (current(latest)) latest.copy".toRegex().findAll(export).count())
        assertTrue(export.contains("fun current(latest: CalibrationWorkspaceState = _calibrationWorkspace.value): Boolean"))
    }

    @Test fun expertBinaryActionsRejectPendingEditsAndSupersededImports() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val preview = source.substringAfter("fun previewPartialCalibrationWrite(")
            .substringBefore("fun exportCalibrationDefinitionTemplate(")
        assertTrue(preview.contains("latest.mapDirty == snapshot.mapDirty"))
        assertTrue(preview.contains("!snapshot.mapDirty"))
        assertTrue(preview.contains("fileGeneration == calibrationFileImportGeneration"))
        val export = source.substringAfter("fun exportExternalDumpPair(")
            .substringBefore("fun exportCalibrationFile(")
        for (guard in listOf(
            "val fileGeneration = calibrationFileImportGeneration",
            "fileGeneration == calibrationFileImportGeneration",
            "snapshot.comparisonIdentical != true || snapshot.mapDirty",
            "latest.comparisonIdentical == true && !latest.mapDirty",
            "beforePublish = { check(current()) }"
        )) assertTrue("Missing external dump export context guard: $guard", export.contains(guard))
        assertTrue(export.contains("fun current(latest: CalibrationWorkspaceState = _calibrationWorkspace.value): Boolean"))
        assertEquals(2, "if (current(latest)) latest.copy".toRegex().findAll(export).count())
        assertEquals(0, "if (current()) _calibrationWorkspace.update".toRegex().findAll(export).count())
        val screen = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        assertTrue(screen.contains("state.comparisonFilePath != null && !state.mapDirty"))
        assertTrue(screen.contains("!state.mapDirty && expertAccessMethod.permitsRegion(expertMemoryRegion)"))
    }

    @Test fun calibrationMapDecodesAreLatestRequestWins() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        assertTrue(source.contains("@Volatile private var calibrationMapOperationGeneration"))
        assertTrue(source.contains("@Volatile private var calibrationMapOperationJob"))
        val definitions = source.substringAfter("fun importCalibrationDefinitions(")
            .substringBefore("fun selectCalibrationMap(")
        val selection = source.substringAfter("private fun loadCalibrationMap(")
            .substringBefore("fun updateCalibrationCell(")
        for ((name, block) in listOf("definition import" to definitions, "map selection" to selection)) {
            assertTrue("$name lacks a request generation", block.contains("val operationGeneration = invalidateCalibrationMapOperation()"))
            assertTrue("$name does not guard publication by request generation", block.contains("operationGeneration == calibrationMapOperationGeneration"))
            assertTrue("$name does not clear only its own completed job", block.contains("if (calibrationMapOperationJob === job) calibrationMapOperationJob = null"))
        }
        val edit = source.substringAfter("fun updateCalibrationCell(")
            .substringBefore("fun discardCalibrationTableChanges(")
        assertTrue(edit.contains("invalidateCalibrationMapOperation()"))
    }
    @Test fun rejectedDirtyMapActionsDoNotCancelTheCurrentTableOperation() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val definitions = source.substringAfter("fun importCalibrationDefinitions(").substringBefore("fun selectCalibrationMap(")
        val selection = source.substringAfter("private fun loadCalibrationMap(").substringBefore("fun updateCalibrationCell(")
        assertTrue(definitions.indexOf("if (current.mapDirty) return") < definitions.indexOf("invalidateCalibrationMapOperation()"))
        assertTrue(selection.indexOf("if (current.mapDirty && (!discardEdits || mapId != current.selectedMapId)) return") < selection.indexOf("invalidateCalibrationMapOperation()"))
    }

    @Test fun tableApplyIsOwnedAndCancelledByWorkspaceReplacement() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val helper = source.substringAfter("private fun invalidateCalibrationMapOperation(): Long").substringBefore("fun importCalibrationFile(")
        assertTrue(helper.contains("++calibrationMapOperationGeneration"))
        assertTrue(helper.contains("calibrationMapOperationJob?.cancel()"))
        val apply = source.substringAfter("fun applyCalibrationTableEdits(").substringBefore("fun clearCalibrationFile(")
        assertTrue(apply.contains("val job = calibrationScope.launch(Dispatchers.IO)"))
        assertTrue(apply.contains("calibrationMapOperationJob = job"))
        assertTrue(apply.contains("if (calibrationMapOperationJob === job) calibrationMapOperationJob = null"))
        val clear = source.substringAfter("fun clearCalibrationFile(").substringBefore("fun exportExternalDumpPair(")
        assertTrue(clear.contains("invalidateCalibrationMapOperation()"))
        val import = source.substringAfter("fun importCalibrationFile(").substringBefore("fun importComparisonCalibrationFile(")
        assertTrue(import.contains("invalidateCalibrationMapOperation()"))
    }

    @Test fun importedDumpPairDoesNotInferControllerIdentityFromSelectedVehicle() {
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val export = source.substringAfter("fun exportExternalDumpPair(")
            .substringBefore("fun exportCalibrationFile(")
        assertTrue(export.contains("Imported files and the selected vehicle profile do not attest"))
        assertTrue(!export.contains("controllerLabel = profile.engine.ecmType"))
        assertTrue(!export.contains("controllerLabel ="))
        assertTrue(export.contains("EcuExternalDumpPair.export("))
    }

}
