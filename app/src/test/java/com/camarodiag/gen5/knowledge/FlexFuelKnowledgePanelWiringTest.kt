package com.camarodiag.gen5.knowledge

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class FlexFuelKnowledgePanelWiringTest {
    @Test fun largeCatalogueOverviewRunsOffTheCompositionThreadAndResetsWithContext(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/FlexFuelKnowledgePanel.kt").readText()
        val block=source.substringAfter("var overview by remember").substringBefore("var coverage by remember")
        assertTrue(block.contains("LaunchedEffect(corpus,context,identity,observedOsId,overviewRetry)"))
        assertTrue(block.contains("withContext(Dispatchers.Default)"))
        assertTrue(block.contains("FlexFuelKnowledge.familyCoverage"))
        assertTrue(block.contains("FlexFuelTableEvidence.inspect"))
        assertTrue(block.contains("ensureActive()"))
        assertTrue(block.contains("catch(e:CancellationException){throw e}"))
        assertTrue(source.contains("else if(overview==null)"))
        assertFalse(source.contains("val donors=remember"))
        assertFalse(source.contains("val families=remember"))
    }
    @Test fun failedDocumentaryAndPidAnalysesCanBeRetriedIndependently(){
        val source=File("src/main/java/com/camarodiag/gen5/knowledge/FlexFuelKnowledgePanel.kt").readText()
        assertTrue(source.contains("remember(corpus,context,identity,observedOsId,overviewRetry)"))
        assertTrue(source.contains("LaunchedEffect(corpus,context,identity,observedOsId,overviewRetry)"))
        assertTrue(source.contains("onClick={overviewRetry++}"))
        assertTrue(source.contains("remember(corpus,context,reportedPids,coverageRetry)"))
        assertTrue(source.contains("LaunchedEffect(corpus,context,reportedPids,coverageRetry)"))
        assertTrue(source.contains("onClick={coverageRetry++}"))
        assertTrue(source.contains("coverage==null&&reportedPids.isNotEmpty()"))
    }
}
