package com.camarodiag.gen5.knowledge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KnowledgeRepairModelPacketTest {
    private val source="7E8"
    private val key=KnowledgeScanComparison.Key(3,source)
    private val target="P0300"
    private val monitor=KnowledgeMonitorMeasurement(1,2,3,"Monitor","Test",10.0,0.0,20.0,"unit","WITHIN")

    @Test fun packetRetainsVerifiedEvidenceAndNeverDisclosesResponderOrModelInstructions(){
        val repair=KnowledgeRepairReview.evaluate(mapOf(key to setOf(target)),
            mapOf(key to emptySet(),KnowledgeScanComparison.Key(7,source) to emptySet())){
            KnowledgeRepairReview.MonitorState(false,0,KnowledgeRepairReview.Readiness.INCOMPLETE)
        }
        val comparisons=KnowledgeMonitorComparison.compare(source,KnowledgeMonitorContext(listOf(monitor)),
            KnowledgeMonitorContext(listOf(monitor.copy(value=11.0))))
        val result=KnowledgeScanComparison.Result(
            listOf(KnowledgeScanComparison.Change(key,emptySet(),emptySet(),setOf(target))),
            emptySet(),repairReview=repair,monitorChanges=comparisons)
        val packet=requireNotNull(KnowledgeScanModel.prepareComparison(result))
        assertFalse(packet.payload.contains(source))
        val root=JSONObject(packet.payload)
        val row=root.getJSONArray("postIntervention").getJSONObject(0)
        assertEquals("S1",row.getString("source"))
        assertEquals(10,row.getJSONArray("missingModes").getInt(0))
        assertEquals("EVIDENCE_INCOMPLETE",row.getString("status"))
        assertEquals("INCOMPLETE",row.getString("readiness"))
        val monitorRow=root.getJSONArray("monitorChanges").getJSONObject(0)
        assertEquals("S1",monitorRow.getString("source"))
        assertEquals(10.0,monitorRow.getDouble("reference"),0.0)
        assertEquals(11.0,monitorRow.getDouble("current"),0.0)
        assertFalse(monitorRow.has("test"))
        assertFalse(monitorRow.has("monitor"))
        assertTrue(KnowledgeScanModel.Check.MONITOR_RESULTS in packet.checks)
        assertTrue(KnowledgeScanModel.Check.MISSING_MEASUREMENTS in packet.checks)
    }

    @Test fun changedBoundsAreStatusOnlyAndNoUnverifiedMeasurementBecomesZero(){
        val row=KnowledgeMonitorComparison.compare(source,KnowledgeMonitorContext(listOf(monitor)),
            KnowledgeMonitorContext(listOf(monitor.copy(maximum=30.0)))).single()
        val result=KnowledgeScanComparison.Result(
            listOf(KnowledgeScanComparison.Change(key,setOf(target),emptySet(),emptySet())),
            emptySet(),monitorChanges=listOf(row))
        val packet=requireNotNull(KnowledgeScanModel.prepareComparison(result))
        val data=JSONObject(packet.payload).getJSONArray("monitorChanges").getJSONObject(0)
        assertEquals("LIMITS_CHANGED",data.getString("status"))
        assertFalse(data.has("reference"))
        assertFalse(data.has("current"))
        assertTrue(KnowledgeScanModel.Check.MISSING_MEASUREMENTS in packet.checks)
    }
}
