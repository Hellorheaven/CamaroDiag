package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979NetworkDiscovery
import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkFrame
import com.camarodiag.gen5.data.obd.J1979NetworkInventory
import com.camarodiag.gen5.data.obd.J1979NetworkPlan
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import com.camarodiag.gen5.data.obd.J1979NetworkResponder
import com.camarodiag.gen5.data.obd.J1979NetworkStep
import org.junit.Assert.*
import org.junit.Test

class J1979Mode06CanEvidenceExportTest {
    private val vin="1G1FA1RXXR0123456"
    private val plan=J1979NetworkPlan(6,vin,listOf(0x7E8))
    private val responder=J1979NetworkResponder(0x7E0,0x7E8,
        "PASSED",null,listOf(1,32),true,null,emptyList<J1979NetworkFrame>())
    private val discovery=J1979NetworkDiscovery(6,6,"6",null,true,true,
        null,listOf(responder),emptyList(),0)
    private fun step(q:String,r:String,status:String)=
        J1979NetworkStep(q,r,null,status,null,2,null)
    private fun identity()=step("0902",
        "490201"+vin.toByteArray(Charsets.US_ASCII).joinToString("") { "%02X".format(it.toInt() and 255) },
        "PASSED")
    private fun ecu():J1979NetworkEcu=J1979NetworkEcu(
        0x7E0,0x7E8,vin,"PASSED",null,true,
        listOf(
            identity(),
            step("0900","490080000000","PASSED"),
            step("0600","460080000001","PASSED"),
            step("0620","462080000000","PASSED"),
            step("0621","462180240064000000C8","RAW"),
            identity()
        ),
        listOf(J1979NetworkInventory(6,"COMPLETE",listOf(1,32,33),2))
    )
    private fun report(ecu:J1979NetworkEcu)=
        J1979NetworkReport(plan,discovery,listOf(ecu),true,null,300)

    @Test fun oneEcuOneAdvertisedMidReplayAndCrossPlatformSchema() {
        val ecu=ecu()
        val bytes=requireNotNull(J1979Mode06CanEvidenceExport.encode(
            report(ecu),ecu,"ANDROID_ELM327",33))
        val reviewed=J1979Mode06PortableReview.review(
            (bytes.toString()+"\n").toByteArray(Charsets.UTF_8))
        assertEquals("ELM327_PHYSICAL_CAN_LINK",reviewed.source)
        assertEquals(33,reviewed.mid)
        assertEquals(1,reviewed.recordCount)
        assertEquals(2,reviewed.availabilityPages)
        assertEquals(2016L,reviewed.requestCanId)
        assertEquals(2024L,reviewed.responseCanId)
        assertFalse(bytes.getBoolean("physical_vehicle_verified"))
        assertTrue(bytes.isNull("monitor_verdict"))
    }

    @Test fun inventoryIsIndependentOfMode09AndSelectedMonitor() {
        val e=ecu()
        val onlyPages=e.copy(steps=e.steps.filter { it.requestHex in setOf("0902","0600","0620") })
        val inventory=requireNotNull(J1979Mode06CanEvidenceExport.encodeInventory(
            report(onlyPages),onlyPages,"ANDROID_ELM327"))
        val review=J1979Mode06PortableReview.review(inventory.toString().toByteArray(Charsets.UTF_8))
        assertTrue(review.inventoryOnly)
        assertEquals(listOf(1,32,33),review.supportedMids)
        assertEquals(2,review.availabilityPages)
        assertFalse(inventory.has("selected_mid"))
        assertFalse(inventory.has("records"))
        assertNull(J1979Mode06CanEvidenceExport.encode(report(onlyPages),onlyPages,"ELM",33))
        val duplicate=onlyPages.copy(steps=onlyPages.steps.dropLast(1)+
            onlyPages.steps[1].copy(status="FAILED")+identity())
        assertNull(J1979Mode06CanEvidenceExport.encodeInventory(report(duplicate),duplicate,"ELM"))
        val reversed=onlyPages.copy(steps=listOf(onlyPages.steps.first(),
            onlyPages.steps[2],onlyPages.steps[1],onlyPages.steps.last()))
        assertNull(J1979Mode06CanEvidenceExport.encodeInventory(report(reversed),reversed,"ELM"))
        val surplus=onlyPages.copy(steps=onlyPages.steps.dropLast(1)+
            step("0640","464000000000","PASSED")+identity())
        assertNull(J1979Mode06CanEvidenceExport.encodeInventory(report(surplus),surplus,"ELM"))
        val partial=onlyPages.copy(steps=onlyPages.steps.filterNot { it.requestHex=="0620" })
        assertNull(J1979Mode06CanEvidenceExport.encodeInventory(report(partial),partial,"ELM"))
        assertNull(J1979Mode06CanEvidenceExport.encodeInventory(
            report(onlyPages),onlyPages,"ELM327:profile=9"))
    }

    @Test fun rejectsIncompleteWrongEcuAndUnadvertisedMonitor() {
        val ecu=ecu()
        assertNull(J1979Mode06CanEvidenceExport.encode(report(ecu),ecu,"ELM",34))
        assertNull(J1979Mode06CanEvidenceExport.encode(report(ecu),ecu,"ELM",32))
        assertNull(J1979Mode06CanEvidenceExport.encode(report(ecu),ecu,"",33))
        assertNull(J1979Mode06CanEvidenceExport.encode(
            report(ecu).copy(completed=false),ecu,"ELM",33))
        val badVin=ecu.copy(observedVin="1G1FAKE0000000000")
        assertNull(J1979Mode06CanEvidenceExport.encode(report(badVin),badVin,"ELM",33))
        val badEcu=ecu.copy(responseId=0x7E9)
        assertNull(J1979Mode06CanEvidenceExport.encode(report(badEcu),badEcu,"ELM",33))
        val badInv=ecu.copy(inventories=listOf(
            J1979NetworkInventory(6,"PARTIAL",listOf(1,32,33),2)))
        assertNull(J1979Mode06CanEvidenceExport.encode(report(badInv),badInv,"ELM",33))
    }

    @Test fun refusesModifiedApplicationBytesAndAmbiguousObservations() {
        val e=ecu()
        val wrong=e.copy(steps=e.steps.map {
            if(it.requestHex=="0621")it.copy(responseHex="462180240065000000C8")
            else it
        })
        // This is a new real observation, not tampering: the replay must
        // encode 101, never preserve the old 100 in the engineering record.
        val changed=J1979Mode06CanEvidenceExport.encode(report(wrong),wrong,"ELM",33)
        assertEquals(101,changed?.getJSONArray("records")?.getJSONObject(0)
            ?.getInt("value_encoded"))
        val duplicate=e.copy(steps=e.steps.dropLast(1)+e.steps[e.steps.lastIndex-1]+identity())
        assertNull(J1979Mode06CanEvidenceExport.encode(
            report(duplicate),duplicate,"ELM",33))
        val invalidSupport=e.copy(steps=e.steps.map {
            if(it.requestHex=="0620")it.copy(responseHex="462000000000")else it
        })
        assertNull(J1979Mode06CanEvidenceExport.encode(
            report(invalidSupport),invalidSupport,"ELM",33))
        val forged=e.copy(steps=e.steps+
            step("04","44","PASSED"))
        assertNull(J1979Mode06CanEvidenceExport.encode(report(forged),forged,"ELM",33))
    }
}
