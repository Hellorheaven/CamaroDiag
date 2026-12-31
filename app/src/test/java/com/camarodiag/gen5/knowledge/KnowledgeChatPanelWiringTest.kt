package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class KnowledgeChatPanelWiringTest {
    @Test fun resetRetainsHostFileAndDoesNotDisableAnAvailableModelStatus(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        val reset=source.substringAfter("dismissButton={TextButton(enabled=!locked")
            .substringBefore("private fun KnowledgeChatAnswer")
        assertTrue(reset.contains("attachedFile=fileEvidence"))
        assertTrue(reset.contains("if(fileEvidence!=null)"))
        assertTrue(reset.contains("lastEvidence=null"))
        assertTrue(reset.contains("modelEnabled=false"))
        assertFalse(reset.contains("modelStatus=null"))
    }
    @Test fun cancellationIsVisibleWithoutRemovingCompletedDocumentaryEvidence(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        val send=source.substringAfter("fun send()").substringBefore("var initialPending")
        assertTrue(send.contains("catch(e:CancellationException){cancelled=true;throw e}"))
        assertTrue(send.contains("exchanges=exchanges+Exchange"))
        assertTrue(source.contains("if(cancelled)Text("))
    }

    @Test fun comparisonShortcutsOnlyUseAnAttachedComparisonAndExistingQuestionFlow(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        val block=source.substringAfter("if(attachedFile is KnowledgeAssetChatEvidence.Comparison")
            .substringBefore("if(lastEvidence?.intent==KnowledgeChat.Intent.DIAGNOSE")
        for((question,focus) in listOf(
            "Les tables essence ont-elles changé ?" to FlexFuelComparisonSummary.Focus.GASOLINE,
            "Les tables éthanol ont-elles changé ?" to FlexFuelComparisonSummary.Focus.ETHANOL,
            "Les tables de couple ont-elles changé ?" to FlexFuelComparisonSummary.Focus.TORQUE,
            "Les tables de puissance ont-elles changé ?" to FlexFuelComparisonSummary.Focus.POWER)){
            assertTrue(block.contains(question))
            assertEquals(focus,KnowledgeChat.parse(question).tableFocus)
        }
        assertTrue(block.contains("enabled=!locked"))
        assertFalse(block.contains("send()"))
    }

    @Test fun automaticDtcLookupDoesNotWaitForOptionalModelAvailability(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        assertTrue(source.contains("if(initialPending||busy)deferredModelProbe=true else checkModel()"))
        assertTrue(source.contains("if(deferredModelProbe&&!initialPending&&!busy&&!checkingModel"))
        assertTrue(source.contains("if(question==initialQuestion&&exchanges.isEmpty()&&!modelEnabled)send()"))
    }
}
