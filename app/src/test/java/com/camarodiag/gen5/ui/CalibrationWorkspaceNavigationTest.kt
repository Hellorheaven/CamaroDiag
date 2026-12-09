package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationWorkspaceNavigationTest {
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
        val source = java.io.File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val mapActions = source.substringAfter("fun importCalibrationDefinitions(")
            .substringBefore("fun clearCalibrationFile(")
        assertTrue(mapActions.contains("if (current.mapDirty) return"))
        assertTrue(mapActions.contains("fileGeneration == calibrationFileImportGeneration"))
        assertTrue(mapActions.contains("_vehicle.value == profile"))
        assertTrue(mapActions.contains("_calibrationWorkspace.compareAndSet(current, next)"))
        assertTrue(mapActions.contains("discardEdits = true"))
        assertTrue(mapActions.indexOf("compareAndSet(current, next)") >= 0)
        val apply = mapActions.substringAfter("fun applyCalibrationTableEdits(")
        assertTrue(apply.indexOf("compareAndSet(current, next)") < apply.indexOf("source.delete()"))
        assertTrue(apply.contains("createdFile?.let"))
        val ui = java.io.File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        assertTrue(ui.contains("onClick = onClearFile, enabled = !state.mapDirty"))
        assertTrue(ui.contains("onClick = onImportFile, enabled = !state.mapDirty"))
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
}
