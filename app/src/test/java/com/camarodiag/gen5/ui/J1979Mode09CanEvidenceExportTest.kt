package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.J1979NetworkDiscovery
import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkFrame
import com.camarodiag.gen5.data.obd.J1979NetworkPlan
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import com.camarodiag.gen5.data.obd.J1979NetworkResponder
import com.camarodiag.gen5.data.obd.J1979NetworkStep
import org.junit.Assert.*
import org.junit.Test

class J1979Mode09CanEvidenceExportTest {
    private val vin = "1G1FA1RXXR0123456"
    private val plan = J1979NetworkPlan(
        protocol = 6, vin = vin, selectedResponseIds = listOf(0x7E8)
    )
    private val responder = J1979NetworkResponder(
        requestId = 0x7E0, responseId = 0x7E8, status = "PASSED",
        detail = null, supportedPids = listOf(1,32), nextPage = true,
        negativeCode = null, frames = emptyList<J1979NetworkFrame>()
    )
    private val discovery = J1979NetworkDiscovery(
        protocol = 6, observedProtocol = 6, rawProtocol = "6",
        rawResponse = null, requestSent = true, completed = true,
        stopReason = null, responders = listOf(responder),
        frames = emptyList(), ignoredFrames = 0
    )

    private fun identity() = J1979NetworkStep("0902",
        "490201"+vin.toByteArray(Charsets.US_ASCII).joinToString("") { "%02X".format(it.toInt() and 255) },
        null,"PASSED",null,2,null)

    private fun ecu(
        rx: Int = 0x7E8,
        actualVin: String? = vin,
        page2: String = "492080000000",
        success: Boolean = true
    ): J1979NetworkEcu {
        val observations = listOf(
            J1979NetworkStep("0900", "490080000001", null,
                "PASSED", null, 2, null),
            J1979NetworkStep("0920", page2, null,
                "PASSED", null, 2, null)
        )
        return J1979NetworkEcu(
            requestId = 0x7E0, responseId = rx, observedVin = actualVin,
            status = if (success) "PASSED" else "FAILED",
            stopReason = if (success) null else "ERROR",
            completed = success, steps = listOf(identity())+observations+identity(), inventories = emptyList()
        )
    }

    private fun report(ecu: J1979NetworkEcu, completed: Boolean = true) =
        J1979NetworkReport(plan, discovery, listOf(ecu), completed,
            if (completed) null else "CANCELLED", 250)

    @Test fun exportsEcuCorrelatedAndroidEvidenceToWindowsLinuxSchema() {
        val e = ecu()
        val document = requireNotNull(J1979Mode09CanEvidenceExport.encode(
            report(e), e, "ANDROID_ELM327"))
        assertEquals("ELM327_PHYSICAL_CAN_LINK", document.getString("source"))
        assertEquals(2, document.getJSONArray("exchanges").length())
        assertEquals(2024L, document.getLong("ecu_rx_can_id"))
        assertFalse(document.getBoolean("physical_vehicle_verified"))
        assertTrue(document.isNull("vin_observed"))
        val reviewed = J1979Mode09PortableReview.review(
            (document.toString() + "\n").toByteArray())
        assertEquals(listOf(1, 32, 33), reviewed.supportedInfoTypes)
        assertEquals(2, reviewed.pageCount)
        assertEquals(64, reviewed.sourceSha256.length)
    }

    @Test fun refusesPartialTamperedAndUnverifiedSourceContexts() {
        val e = ecu()
        assertNull(J1979Mode09CanEvidenceExport.encode(report(e, false), e, "ELM"))
        assertNull(J1979Mode09CanEvidenceExport.encode(report(e), e, ""))
        val wrongVin = e.copy(observedVin = "1G1FAKE0000000000")
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(wrongVin), wrongVin, "ELM"))
        val wrongId = e.copy(responseId = 0x7E9)
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(wrongId), wrongId, "ELM"))
        val truncated = e.copy(steps = listOf(e.steps.first()))
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(truncated), truncated, "ELM"))
        val duplicated = e.copy(steps = e.steps.dropLast(1) + e.steps[2] + identity())
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(duplicated), duplicated, "ELM"))
        val forgedMutation = e.copy(steps =
            e.steps + J1979NetworkStep("04", "44", null, "PASSED", null, 5, null))
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(forgedMutation), forgedMutation, "ELM"))

        // An empty but correlated final bitmap is a valid observation.
        val empty = ecu(page2 = "492000000000")
        val emptyDocument = requireNotNull(J1979Mode09CanEvidenceExport.encode(report(empty), empty, "ELM"))
        assertEquals(listOf(1, 32), J1979Mode09PortableReview.review(emptyDocument.toString().toByteArray()).supportedInfoTypes)
        val invalid = ecu(page2 = "494000000000")
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(invalid), invalid, "ELM"))
        val failed = ecu(success = false)
        assertNull(J1979Mode09CanEvidenceExport.encode(
            report(failed), failed, "ELM"))
    }


    @Test fun classicAndExtendedPhysicalEcuPathsShareThePortableSchema() {
        val extPlan = plan.copy(protocol = 7, selectedResponseIds = listOf(0x18DAF110))
        val extResponder = responder.copy(
            requestId = 0x18DA10F1, responseId = 0x18DAF110
        )
        val extDiscovery = discovery.copy(
            protocol = 7, observedProtocol = 7, responders = listOf(extResponder)
        )
        val extEcu = ecu().copy(requestId = 0x18DA10F1, responseId = 0x18DAF110)
        val extReport = J1979NetworkReport(
            extPlan, extDiscovery, listOf(extEcu), true, null, 250
        )
        val result = requireNotNull(J1979Mode09CanEvidenceExport.encode(
            extReport, extEcu, "ELM327_EXPLICIT_29BIT"
        ))
        assertEquals(0x18DA10F1L, result.getLong("ecu_tx_can_id"))
        assertEquals(0x18DAF110L, result.getLong("ecu_rx_can_id"))
        assertEquals(500000L, result.getLong("requested_baud"))
        assertEquals(2,J1979Mode09PortableReview.review(
            (result.toString() + "\n").toByteArray()
        ).pageCount)
        val unrelated = extEcu.copy(responseId = 0x18DAF111)
        assertNull(J1979Mode09CanEvidenceExport.encode(
            extReport.copy(ecus = listOf(unrelated)), unrelated, "ELM327"
        ))
    }

    @Test fun portablePidExportIsScopedToCompletePhysicalCampaign() {
        val base=ecu()
        val e=base.copy(steps=listOf(
            J1979NetworkStep("0100","410080000001",null,"PASSED",null,2,null),
            identity(),
            J1979NetworkStep("0120","412080000000",null,"PASSED",null,2,null),
            J1979NetworkStep("020000","42000080000000",null,"PASSED",null,2,null),
            identity()
        ),inventories=listOf(
            com.camarodiag.gen5.data.obd.J1979NetworkInventory(1,"COMPLETE",listOf(1,32,33),2),
            com.camarodiag.gen5.data.obd.J1979NetworkInventory(2,"COMPLETE",listOf(1),1)
        ))
        for(mode in listOf(1,2)){
            val data=requireNotNull(J1979PidPortableEvidence.export(report(e),e,"ANDROID_ELM327",mode))
            val replay=J1979PidPortableEvidence.review(data.toString().toByteArray())
            assertEquals(mode,replay.mode)
            assertEquals(if(mode==2)0 else null,replay.frame)
            assertEquals(if(mode==1)listOf(1,32,33)else listOf(1),replay.supported)
        }
        val reordered=e.copy(steps=listOf(e.steps[1],e.steps[2],e.steps[0],e.steps[3],e.steps[4]))
        assertNull(J1979PidPortableEvidence.export(report(reordered),reordered,"ELM",1))
        val surplus=e.copy(steps=e.steps.dropLast(1)+
            J1979NetworkStep("0140","414000000000",null,"PASSED",null,2,null)+identity())
        assertNull(J1979PidPortableEvidence.export(report(surplus),surplus,"ELM",1))
        val duplicates=e.copy(steps=e.steps.dropLast(1)+e.steps.first()+identity())
        assertNull(J1979PidPortableEvidence.export(report(duplicates),duplicates,"ELM",1))
        assertNull(J1979PidPortableEvidence.export(report(e,false),e,"ELM",1))
        val wrong=e.copy(steps=e.steps.map {
            if(it.requestHex=="020000")it.copy(responseHex="42000180000000")else it
        })
        assertNull(J1979PidPortableEvidence.export(report(wrong),wrong,"ELM",2))
    }

    @Test fun rawIdentityMustCorroborateTheDeclaredCompletedCampaign() {
        val e=ecu()
        val inconsistent=listOf(
            e.copy(steps=e.steps.filterNot { it.requestHex=="0902" }),
            e.copy(steps=e.steps.dropLast(1)),
            e.copy(steps=e.steps.drop(1)),
            e.copy(steps=e.steps.dropLast(1)+identity().copy(status="TIMEOUT",responseHex=null)),
            e.copy(steps=e.steps.dropLast(1)+identity().copy(responseHex=
                identity().responseHex!!.dropLast(2)+"37")),
            e.copy(steps=e.steps+e.steps[1])
        )
        for (invalid in inconsistent)
            assertNull(J1979Mode09CanEvidenceExport.encode(report(invalid),invalid,"ELM"))
        assertNotNull(J1979Mode09CanEvidenceExport.encode(report(e),e,"ELM"))
    }

    @Test fun rejectsMixedResponderOrForgedNetworkMembership() {
        val e = ecu()
        val absent = report(e).copy(ecus = emptyList())
        assertNull(J1979Mode09CanEvidenceExport.encode(absent,e,"ELM"))
        val incomplete = report(e).copy(discovery = discovery.copy(completed = false))
        assertNull(J1979Mode09CanEvidenceExport.encode(incomplete,e,"ELM"))
        val wrongProtocol = report(e).copy(discovery =
            discovery.copy(observedProtocol = 7))
        assertNull(J1979Mode09CanEvidenceExport.encode(wrongProtocol,e,"ELM"))
        val unknownEcu = report(e).copy(discovery =
            discovery.copy(responders = emptyList()))
        assertNull(J1979Mode09CanEvidenceExport.encode(unknownEcu,e,"ELM"))
        val duplicateDiscovery=report(e).copy(discovery=discovery.copy(responders=listOf(responder,responder)))
        assertNull(J1979Mode09CanEvidenceExport.encode(duplicateDiscovery,e,"ELM"))
        val duplicateResult=report(e).copy(ecus=listOf(e,e.copy()))
        assertNull(J1979Mode09CanEvidenceExport.encode(duplicateResult,e,"ELM"))
        val wrongRequest=report(e).copy(discovery=discovery.copy(responders=listOf(responder.copy(requestId=0x7E1))))
        assertNull(J1979Mode09CanEvidenceExport.encode(wrongRequest,e,"ELM"))
        val noProbe=report(e).copy(discovery=discovery.copy(requestSent=false))
        assertNull(J1979Mode09CanEvidenceExport.encode(noProbe,e,"ELM"))
    }
}
