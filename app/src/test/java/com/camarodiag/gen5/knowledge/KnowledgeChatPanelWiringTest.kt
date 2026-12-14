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

    @Test fun automaticDtcLookupDoesNotWaitForOptionalModelAvailability(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/KnowledgeChatPanel.kt").readText()
        assertTrue(source.contains("if(initialPending||busy)deferredModelProbe=true else checkModel()"))
        assertTrue(source.contains("if(deferredModelProbe&&!initialPending&&!busy&&!checkingModel"))
        assertTrue(source.contains("if(question==initialQuestion&&exchanges.isEmpty()&&!modelEnabled)send()"))
    }
}
