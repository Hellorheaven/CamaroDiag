package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979CampaignSemantics
import com.camarodiag.gen5.data.obd.J1979NetworkDiscovery
import com.camarodiag.gen5.data.obd.J1979NetworkEcu
import com.camarodiag.gen5.data.obd.J1979NetworkPlan
import com.camarodiag.gen5.data.obd.J1979NetworkReport
import com.camarodiag.gen5.data.obd.J1979NetworkResponder
import com.camarodiag.gen5.data.obd.J1979NetworkStep
import com.camarodiag.gen5.data.obd.ObdJ1979Mode09Data
import org.junit.Assert.*
import org.junit.Test

class J1979Mode09DataEvidenceExportTest {
    private val vin = "1G1FA1RXXR0123456"
    private val plan = J1979NetworkPlan(6, vin, listOf(0x7E8))
    private val discovery = J1979NetworkDiscovery(
        protocol = 6, observedProtocol = 6, rawProtocol = "6",
        rawResponse = null, requestSent = true, completed = true,
        stopReason = null, responders = listOf(J1979NetworkResponder(
            0x7E0, 0x7E8, "PASSED", null, listOf(5), false, null, emptyList())),
        frames = emptyList(), ignoredFrames = 0
    )
    private fun record(request: String, response: String, status: String = "PASSED") =
        J1979NetworkStep(request, response, null, status, null, 1, null,
            mode09Data = ObdJ1979Mode09Data.decode(request, response))
    private val vinReply = "490201" + vin.toByteArray(Charsets.US_ASCII)
        .joinToString("") { "%02X".format(it.toInt() and 0xFF) }
    private val calReply = "490401" +
        "CALID-123".padEnd(16, '\u0000').toByteArray(Charsets.US_ASCII)
            .joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    private fun ecu(): J1979NetworkEcu = J1979NetworkEcu(
        0x7E0, 0x7E8, vin, "PASSED", null, true,
        listOf(
            record("0902", vinReply),
            record("0900", "490050000001"),
            record("0920", "492080000000"),
            record("0904", calReply, "RAW"),
            record("0902", vinReply)
        ), emptyList()
    )
    private fun report(ecu: J1979NetworkEcu) =
        J1979NetworkReport(plan, discovery, listOf(ecu), true, null, 350)

    @Test fun exportsPerEcuMode09DataWithCompleteSupportEvidence() {
        val ecu = ecu()
        val json = requireNotNull(J1979Mode09DataEvidenceExport.encode(
            report(ecu), ecu, "ELM327_LOCAL", 4))
        assertEquals(J1979Mode09DataEvidenceExport.SCHEMA, json.getString("schema"))
        assertEquals("ELM327_PHYSICAL_CAN_LINK", json.getString("source"))
        assertEquals("0904", json.getString("request_hex"))
        assertEquals(calReply, json.getString("response_hex"))
        assertEquals("CALID-123", json.getJSONArray("values").getString(0))
        assertEquals(2024L, json.getLong("ecu_rx_can_id"))
        assertEquals(2, json.getJSONObject("availability").getInt("page_count"))
        assertFalse(json.getBoolean("physical_vehicle_verified"))
        assertTrue(json.isNull("vin_observed"))
        val other = requireNotNull(J1979Mode09DataEvidenceExport.encode(
            report(ecu), ecu, "ELM327_LOCAL", 2))
        assertEquals(vin, other.getJSONArray("values").getString(0))
        assertEquals(2, other.getInt("info_type"))
    }

    @Test fun exportsExtendedIptWithIndependentEcuLocalSupport() {
        val spark=ByteArray(35)
        spark[0]=0x49; spark[1]=0x08; spark[2]=16
        spark[4]=10; spark[6]=20; spark[8]=3; spark[10]=6
        val raw=spark.joinToString("") { "%02X".format(it.toInt() and 255) }
        val old=ecu()
        val extended=old.copy(steps=old.steps.dropLast(1).map { step ->
            if(step.requestHex=="0900")step.copy(responseHex="490051000001")
            else step
        }+record("0908",raw,"RAW")+old.steps.last())
        val report=report(extended)
        val json=requireNotNull(J1979Mode09DataEvidenceExport.encode(
            report,extended,"ELM327_LOCAL",8))
        assertEquals(8,json.getInt("info_type"))
        assertEquals("general_denominator=10",json.getJSONArray("values").getString(0))
        assertEquals("catalyst-bank-1=3/6",json.getJSONArray("values").getString(2))
        val independent=J1979Mode09PhysicalDataPortableReview.review(
            (json.toString()+"\n").toByteArray(Charsets.UTF_8))
        assertEquals(8,independent.infoType)
        assertEquals(json.getJSONArray("values").length(),independent.values.size)
        assertEquals(2,independent.availabilityPages)
        assertEquals(2024L,independent.responseCanId)
        assertEquals(json.getJSONArray("values").getString(2),independent.values[2])
        val unadvertised=extended.copy(steps=extended.steps.map { step ->
            if(step.requestHex=="0900")step.copy(responseHex="490050000001")
            else step
        })
        assertNull(J1979Mode09DataEvidenceExport.encode(
            report(unadvertised),unadvertised,"ELM327_LOCAL",8))
        val tampered=extended.copy(steps=extended.steps.map { step ->
            if(step.requestHex=="0908")step.copy(mode09Data=
                step.mode09Data?.copy(values=listOf("MONITOR_PASSED"))) else step
        })
        assertNull(J1979Mode09DataEvidenceExport.encode(
            report(tampered),tampered,"ELM327_LOCAL",8))
    }

    @Test fun campaignContainsAllImplementedAndSeparatelyListsUnknown() {
        val e = ecu()
        val source = requireNotNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(e), e, "ELM"))
        val bytes = source.toString().toByteArray(Charsets.UTF_8)
        val reviewed = J1979Mode09CampaignPortableReview.review(bytes)
        assertEquals(listOf(2,4), reviewed.observedInfoTypes)
        assertEquals(listOf(33), reviewed.unimplementedInfoTypes)
        assertEquals(2, reviewed.pageCount)
        val extracted = J1979Mode09CampaignPortableReview.extract(bytes, 4)
        val data = J1979Mode09PhysicalDataPortableReview.review(extracted.toByteArray(Charsets.UTF_8))
        assertEquals(listOf("CALID-123"), data.values)
        val missing = e.copy(steps=e.steps.filter { it.requestHex!="0904" })
        assertNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(missing),missing,"ELM"))
        assertNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(e).copy(completed=false),e,"ELM"))
    }

    @Test fun exportsTerminalRefusalWithoutTreatingItAsPositiveData() {
        val original=ecu()
        for (nrc in listOf("11","22","31","33")) {
            val raw="7F09$nrc"
            val negative=J1979NetworkStep("0904",raw,null,"NEGATIVE","NRC_$nrc",1,
                requireNotNull(J1979CampaignSemantics.decodeObservation("0904",raw,"NEGATIVE")))
            val partial=original.copy(steps=original.steps.map { if(it.requestHex=="0904")negative else it })
            val source=requireNotNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(partial),partial,"ELM"))
            assertEquals(J1979Mode09CampaignPortableReview.SOURCE_SCHEMA_V3,source.getString("schema"))
            val proof=J1979Mode09CampaignPortableReview.review(source.toString().toByteArray())
            assertEquals(listOf(2),proof.observedInfoTypes)
            assertEquals(listOf(4),proof.refusedInfoTypes)
            assertEquals(listOf(33),proof.unimplementedInfoTypes)
            assertNull(J1979Mode09DataEvidenceExport.encode(report(partial),partial,"ELM",4))
            for (bad in listOf(negative.copy(application=null),
                negative.copy(responseHex="7F0978"),
                negative.copy(responseHex="7F0822"),
                negative.copy(status="TIMEOUT"),
                negative.copy(responseHex="7F0932"))) {
                val e=partial.copy(steps=partial.steps.map { if(it.requestHex=="0904")bad else it })
                assertNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(e),e,"ELM"))
            }
            val mixed=partial.copy(steps=partial.steps.dropLast(1)+
                original.steps.single { it.requestHex=="0904" }+partial.steps.last())
            assertNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(mixed),mixed,"ELM"))
        }
    }

    @Test fun failedOrInconsistentRepeatCannotBeHiddenByOnePositiveRecord() {
        val original=ecu()
        val positive=original.steps.single { it.requestHex=="0904" }
        for (repeat in listOf(
            positive.copy(status="TIMEOUT",responseHex=null,mode09Data=null),
            positive.copy(status="FAILED"),
            positive.copy(mode09Data=null),
            positive.copy(responseHex="490401")
        )){
            val conflicting=original.copy(steps=original.steps.dropLast(1)+repeat+original.steps.last())
            assertNull(J1979Mode09DataEvidenceExport.encode(report(conflicting),conflicting,"ELM",4))
            assertNull(J1979Mode09DataEvidenceExport.encodeCampaign(report(conflicting),conflicting,"ELM"))
        }
        val identical=original.copy(steps=original.steps.dropLast(1)+positive+original.steps.last())
        assertNotNull(J1979Mode09DataEvidenceExport.encode(report(identical),identical,"ELM",4))
    }

    @Test fun refusesUnadvertisedAndUncorrelatedData() {
        val e=ecu()
        assertNull(J1979Mode09DataEvidenceExport.encode(report(e), e, "ELM", 6))
        assertNull(J1979Mode09DataEvidenceExport.encode(report(e), e, "ELM", 8))
        assertNull(J1979Mode09DataEvidenceExport.encode(report(e), e, "", 4))
        val missing = e.copy(steps = e.steps.filter { it.requestHex != "0904" })
        assertNull(J1979Mode09DataEvidenceExport.encode(report(missing), missing, "ELM", 4))
        val partial = e.copy(steps = e.steps.filter { it.requestHex != "0920" })
        assertNull(J1979Mode09DataEvidenceExport.encode(report(partial), partial, "ELM", 4))
        val rejected = e.copy(steps = e.steps.map { step ->
            if (step.requestHex == "0904") step.copy(status="FAILED") else step
        })
        assertNull(J1979Mode09DataEvidenceExport.encode(report(rejected), rejected, "ELM", 4))
        val mismatch = e.copy(steps = e.steps.map { step ->
            if (step.requestHex == "0904") step.copy(responseHex="490401") else step
        })
        assertNull(J1979Mode09DataEvidenceExport.encode(report(mismatch), mismatch, "ELM", 4))
        val forged = e.copy(steps = e.steps.map { step ->
            if (step.requestHex == "0904") step.copy(mode09Data =
                step.mode09Data?.copy(values=listOf("INVENTED"))) else step
        })
        assertNull(J1979Mode09DataEvidenceExport.encode(report(forged), forged, "ELM", 4))
        val wrongVin = e.copy(observedVin="1G1FA1RXXR0123457")
        assertNull(J1979Mode09DataEvidenceExport.encode(report(wrongVin), wrongVin, "ELM", 4))
        val wrongEcu = e.copy(responseId=0x7E9)
        assertNull(J1979Mode09DataEvidenceExport.encode(report(wrongEcu), wrongEcu, "ELM", 4))
        val conflict = e.copy(steps=e.steps + record("0902",
            "490201" + "1G1FA1RXXR0123457".toByteArray(Charsets.US_ASCII)
                .joinToString("") { "%02X".format(it.toInt() and 0xFF) }))
        assertNull(J1979Mode09DataEvidenceExport.encode(report(conflict), conflict, "ELM", 2))
        assertNull(J1979Mode09DataEvidenceExport.encode(
            report(e).copy(completed=false), e, "ELM", 4))
    }
}
