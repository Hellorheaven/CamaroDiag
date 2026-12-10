package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdJ1979ExtendedVehicleInfoTest {
    private fun can(type:Int, words:List<Int>) = listOf(0x49,type,words.size) +
        words.flatMap { listOf(it shr 8,it and 255) }
    private fun fragments(type:Int,data:List<Int>) = data.chunked(4).mapIndexed { i,chunk ->
        listOf(0x49,type,i+1)+chunk
    }
    @Test fun additionalCanInformationHasExactRecordCountAndWidth() {
        val records = listOf(
            Triple(0x10,listOf(2),"2"),
            Triple(0x11,"GTR_001.002".map(Char::code),"GTR_001.002"),
            Triple(0x12,listOf(0x09,0x56),"2390"),
            Triple(0x12,listOf(255,255),"65535")
        )
        for ((type,body,value) in records) {
            val pdu = listOf(0x49,type,1)+body
            assertEquals(listOf(value),ObdJ1979ExtendedVehicleInfo.can(type,pdu)?.values)
            assertNull(ObdJ1979ExtendedVehicleInfo.can(type,pdu.dropLast(1)))
            assertNull(ObdJ1979ExtendedVehicleInfo.can(type,pdu+0))
            assertNull(ObdJ1979ExtendedVehicleInfo.can(type,listOf(0x49,type,2)+body))
            assertNull(ObdJ1979ExtendedVehicleInfo.legacy(type,1,fragments(type,List(4){0})))
            val request = "09%02X".format(type)
            assertEquals(listOf(value),ObdJ1979Mode09Data.decode(request,pdu.joinToString(""){"%02X".format(it)})?.values)
        }
        assertNull(ObdJ1979ExtendedVehicleInfo.can(0x11,listOf(0x49,0x11,1)+"GTR_ABC.002".map(Char::code)))
    }
    @Test fun selectedUsbProjectionIsSeparateFromHistoricalReplay() {
        val records=listOf(Triple("0910","49100102","2"),
            Triple("0911","4911014754525F3030312E303032","GTR_001.002"),
            Triple("0912","4912010956","2390"))
        for((request,hex,value) in records) {
            assertEquals(listOf(value),ObdJ1979ExtendedVehicleInfo.trySelectedRaw(request,hex,"RAW")?.values)
            assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw(request,hex,"RAW"))
            assertNull(ObdJ1979ExtendedVehicleInfo.trySelectedRaw(request,hex,"PASSED"))
            assertNull(ObdJ1979ExtendedVehicleInfo.trySelectedRaw(request,hex.dropLast(2),"RAW"))
            assertNull(ObdJ1979ExtendedVehicleInfo.trySelectedRaw(request,hex+"00","RAW"))
            assertNull(ObdJ1979ExtendedVehicleInfo.trySelectedRaw("0913",hex,"RAW"))
        }
        assertNull(ObdJ1979ExtendedVehicleInfo.trySelectedRaw("0911","4911014754525F4142432E303032","RAW"))
    }
    @Test fun selectedProjectionRejectsBlankIdentificationWithoutRewritingHistory() {
        for (type in listOf(0x0d,0x0f)) {
            val request="09%02X".format(type)
            val prefix="49%02X01".format(type)
            for (blank in listOf("20".repeat(17),"00".repeat(16)+"20")) {
                val response=prefix+blank
                assertNotNull(ObdJ1979ExtendedVehicleInfo.tryRaw(request,response,"RAW"))
                assertNull(ObdJ1979ExtendedVehicleInfo.trySelectedRaw(request,response,"RAW"))
                assertNull(ObdJ1979Mode09Data.decodeLive(request,response))
            }
            val valid=prefix+"00".repeat(16)+"41"
            assertEquals(listOf("A"),ObdJ1979ExtendedVehicleInfo.trySelectedRaw(request,valid,"RAW")?.values)
        }
    }
    @Test fun modernSparkIptContainsFourAdditionalMonitorPairs() {
        val pdu=can(8,List(20){it}+listOf(21,22,23,24,25,26,65535,0))
        val r=requireNotNull(ObdJ1979ExtendedVehicleInfo.can(8,pdu))
        assertEquals(28,r.counterCount)
        assertEquals(13,r.monitors.size)
        assertEquals(listOf("afr-imbalance-bank-1","afr-imbalance-bank-2",
            "particulate-filter-bank-1","particulate-filter-bank-2"),r.monitors.takeLast(4).map { it.monitor })
        assertEquals(65535,r.monitors.last().numerator)
        assertNull(r.monitors.last().ratio)
        val hex=pdu.joinToString("") { "%02X".format(it) }
        assertEquals(r,ObdJ1979ExtendedVehicleInfo.trySelectedRaw("0908",hex,"RAW"))
        assertEquals("particulate-filter-bank-2=65535/0",ObdJ1979Mode09Data.decodeLive("0908",hex)?.values?.last())
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,pdu.dropLast(1)))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,pdu+0))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,can(8,List(26){0})))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(11,can(11,List(28){0})))
        assertNull(ObdJ1979ExtendedVehicleInfo.legacy(8,14,fragments(8,pdu.drop(3))))
    }
    @Test fun unsignedCountersAreDistinctFromCompliance() {
        val words=listOf(65535,40000,12,6,1,0)+List(10){0}
        val report=requireNotNull(ObdJ1979ExtendedVehicleInfo.can(8,can(8,words)))
        assertEquals(65535,report.generalDenominator)
        assertEquals(40000,report.ignitionCycles)
        assertEquals(16,report.counterCount)
        assertEquals("catalyst-bank-1",report.monitors.first().monitor)
        assertEquals(2.0,requireNotNull(report.monitors.first().ratio),0.0)
        assertNull(report.monitors[1].ratio)
        val modern=requireNotNull(ObdJ1979ExtendedVehicleInfo.can(8,can(8,words+List(4){0})))
        assertEquals("secondary-oxygen-bank-2",modern.monitors.last().monitor)
        val diesel=requireNotNull(ObdJ1979ExtendedVehicleInfo.can(11,can(11,words+listOf(1,2))))
        assertEquals("fuel-system",diesel.monitors.last().monitor)
        assertEquals(0.5,requireNotNull(diesel.monitors.last().ratio),0.0)
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,can(8,List(18){0})))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(11,can(11,List(20){0})))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,can(8,words).dropLast(1)))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(8,can(11,words)))
    }
    @Test fun sourceCannotDecodeContradictoryOrMalformedCounterVectors() {
        val first = can(8,List(16){it})
        val other = can(8,List(16){it+1})
        assertEquals(ObdJ1979ExtendedVehicleInfo.can(8,first),
            ObdJ1979ExtendedVehicleInfo.canFromSource(8,listOf(first,first)))
        assertNull(ObdJ1979ExtendedVehicleInfo.canFromSource(8,listOf(first,other)))
        assertNull(ObdJ1979ExtendedVehicleInfo.canFromSource(8,listOf(first,first.dropLast(1))))
        assertNull(ObdJ1979ExtendedVehicleInfo.canFromSource(8,emptyList()))
    }

    @Test fun nativeRawDoesNotPromoteStatusOrAcceptMismatchedPayload() {
        val hex=can(11,List(18){it}).joinToString("") { "%02X".format(it) }
        val decoded=ObdJ1979ExtendedVehicleInfo.tryRaw("090B",hex,"RAW")
        assertEquals(18,decoded?.counterCount)
        assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw("0908",hex,"RAW"))
        assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw("090B",hex,"PASSED"))
        assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw("090B",hex.dropLast(2),"RAW"))
        assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw("090B",hex+"00","RAW"))
        assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw("090B",null,"RAW"))
        assertNull(ObdJ1979ExtendedVehicleInfo.tryRaw("090B","49ZZ","RAW"))
    }
    @Test fun legacyRequiresExactNumberedRecordsFromSelectedSource() {
        val response=can(11,List(18){it})
        val rows=fragments(11,response.drop(3))
        val expected=ObdJ1979ExtendedVehicleInfo.can(11,response)
        assertNotNull(expected)
        assertEquals(expected,ObdJ1979ExtendedVehicleInfo.legacy(11,9,rows))
        assertNull(ObdJ1979ExtendedVehicleInfo.legacy(11,9,rows.reversed()))
        assertNull(ObdJ1979ExtendedVehicleInfo.legacy(11,9,rows.dropLast(1)))
        assertNull(ObdJ1979ExtendedVehicleInfo.legacy(11,9,listOf(rows.first())+rows.dropLast(1)))
        assertEquals(7,ObdJ1979ExtendedVehicleInfo.countType(11))
        assertFalse(11 in ObdJ1979ExtendedVehicleInfo.legacyCountTypes)
        assertTrue(12 in ObdJ1979ExtendedVehicleInfo.legacyCountTypes)
    }
    @Test fun identifiersHaveStrictPaddingAndTransportSpecificLength() {
        val serial=List(11){0}+"SER123".map(Char::code)
        val canReply=listOf(0x49,13,1)+serial
        val record=requireNotNull(ObdJ1979ExtendedVehicleInfo.can(13,canReply))
        assertEquals(listOf("SER123"),record.values)
        assertEquals(record,ObdJ1979ExtendedVehicleInfo.legacy(13,5,fragments(13,listOf(0,0,0)+serial)))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(13,canReply.dropLast(1)))
        assertNull(ObdJ1979ExtendedVehicleInfo.can(13,canReply.dropLast(1)+0))
        assertNull(ObdJ1979ExtendedVehicleInfo.legacy(13,5,fragments(13,listOf(0,1,0)+serial)))
        val name=listOf(69,67,77,0,45)+"Engine Control".map(Char::code)+0
        assertEquals(listOf("ECM-Engine Control"),ObdJ1979ExtendedVehicleInfo.legacy(10,5,fragments(10,name))?.values)
    }
}
