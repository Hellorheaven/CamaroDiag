package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.CalibrationFileFormat
import com.camarodiag.gen5.data.obd.CalibrationFileInspector
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class GmDpsSourceChatEvidenceTest {
    private fun instructionShape():ByteArray = ByteArray(143).also { content ->
        repeat(7) { index -> content[24 + index * 16]=(index+1).toByte() }
    }

    private fun zipBinaryAndTable():ByteArray =
        ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun add(name:String,data:ByteArray){
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data)
                    zip.closeEntry()
                }
                add("SetMecToZero_ECM.bin",instructionShape())
                add("UDS_SetMecToZero_ECM.tbl",ByteArray(5206))
            }
        }.toByteArray()

    @Test fun configurationDocumentChatContainsOnlyCountsNotNumericLiteralsOrFingerprint() {
        val content="""<ConfigurationModule ECU-CONFIG-SCHEMA-VERSION="01.02.02"><DidList><DidNo>0xBEEF</DidNo><DidLength>2</DidLength><Description>FlexFuel</Description></DidList></ConfigurationModule>""".toByteArray()
        val inspection=CalibrationFileInspector.inspect("synthetic.xml",content)
        val local=inspection.gmDpsDocumentEvidence!!
        val evidence=KnowledgeAssetChatEvidence.gmDpsSource(inspection)
        assertEquals(KnowledgeAssetChatEvidence.GmDpsSource.Kind.CONFIGURATION_DOCUMENT,evidence.kind)
        assertEquals(2,evidence.configurationNumericFields)
        assertEquals(1,evidence.configurationTopicMatches)
        assertFalse(evidence.toString().contains("0xBEEF"))
        assertFalse(evidence.toString().contains(local.sourceSha256))
        assertFalse(evidence.toString().contains("synthetic.xml"))
        assertFalse(evidence.permitsProgramming)
        assertFalse(evidence.permitsEcuRead)
        assertFalse(evidence.provesFlexFuelActivation)
    }

    @Test fun physicalOperationsAreNeverAuthorizedByDpsDocumentaryChat() {
        val inspection=CalibrationFileInspector.inspect("renamed-sample.zip",zipBinaryAndTable())
        assertEquals(CalibrationFileFormat.GM_DPS_UTILITY,inspection.format)
        val evidence=KnowledgeAssetChatEvidence.gmDpsSource(inspection)
        assertEquals(KnowledgeAssetChatEvidence.GmDpsSource.Kind.UTILITY_ARCHIVE,evidence.kind)
        assertEquals(7,evidence.numberedInstructionRecords)
        assertTrue(evidence.sourceIds.isEmpty())
        assertNull(evidence.schemaVersion)
        assertFalse(evidence.permitsEcuRead)
        assertFalse(evidence.permitsProgramming)
        assertFalse(evidence.provesFlexFuelActivation)
        assertFalse(evidence.provesVehicleMileage)
        // No utility bytes, action fields, target labels, VIN, source SHA or
        // locally-selected file name occur in this detached evidence class.
        assertFalse(evidence.toString().contains("SetMecToZero"))
        assertFalse(evidence.toString().contains("ECM.bin"))
    }

    @Test fun renamedStandaloneScriptCarriesOnlyFramingCounts() {
        val inspection=CalibrationFileInspector.inspect("engine.bin",instructionShape())
        val evidence=KnowledgeAssetChatEvidence.gmDpsSource(inspection)
        assertEquals(KnowledgeAssetChatEvidence.GmDpsSource.Kind.UTILITY_BINARY,evidence.kind)
        assertEquals(7,evidence.numberedInstructionRecords)
        assertFalse(evidence.identicalToSuppliedSample)
        assertFalse(evidence.permitsProgramming)
    }

    @Test fun rejectsOrdinaryBinaryAndUnknownArchiveFromDocumentaryChat() {
        for ((filename,bytes) in listOf(
            "ECM.bin" to ByteArray(100),
            "unknown.bin" to ByteArray(143),
            "document.zip" to byteArrayOf(0x50,0x4b,0x03,0x04)
        )) {
            val inspection=CalibrationFileInspector.inspect(filename,bytes)
            try{
                KnowledgeAssetChatEvidence.gmDpsSource(inspection)
                fail("Unidentified source admitted: $filename")
            }catch(_:IllegalArgumentException){}
        }
    }

    @Test fun localPickerHasNoUploadOrRawModelArgument() {
        val panel=File("src/main/java/com/camarodiag/gen5/knowledge/GmDpsSourceReviewPanel.kt")
            .readText()
        val host=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeAssetPanel.kt")
            .readText()
        val answer=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt")
            .readText()
        assertTrue(host.contains("GmDpsSourceReviewPanel("))
        assertTrue(panel.contains("KnowledgeAssetChatEvidence.gmDpsSource(report)"))
        assertTrue(panel.contains("bytes.fill(0)"))
        assertTrue(panel.contains("OpenDocument()"))
        // Existing authentication checks bind the panel to the selected account;
        // forbid remote file storage, not that pre-existing identity guard.
        assertFalse(panel.contains("FirebaseStorage"))
        assertFalse(panel.contains("FirebaseFirestore"))
        assertFalse(panel.contains("FirebaseFunctions"))
        assertFalse(panel.contains("upload("))
        assertFalse(panel.contains("publish("))
        assertTrue(answer.contains("is KnowledgeAssetChatEvidence.GmDpsSource"))
        assertFalse(answer.contains("sendGmDpsScript("))
    }
}
