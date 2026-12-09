package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class CanTraceJ1979ReplayTest {
    private fun analyze(vararg rows:String)=CanTraceAnalyzer.analyze(rows.joinToString("\n"),"j1979.asc")

    @Test fun countedDtcRecordsDoNotTreatCountAsCodeByte(){
        val report=analyze(
            "0.100 1 7E8 Rx d 8 06 43 02 03 00 C1 23 00",
            "0.200 1 7E8 Rx d 8 04 47 01 04 56 00 00 00",
            "0.300 1 7E8 Rx d 8 02 4A 00 00 00 00 00 00"
        )
        assertEquals(listOf("P0300","U0123","P0456"),report.dtcObservations.map { it.code })
        assertEquals(listOf(3,3,7),report.dtcObservations.map { it.service })
        assertEquals(listOf(0xc1,0x23),report.dtcObservations[1].rawBytes)
    }

    @Test fun invalidCountsAndZeroSlotsRemainRaw(){
        val report=analyze(
            "0.100 1 7E8 Rx d 8 04 43 02 03 00 00 00 00",
            "0.200 1 7E8 Rx d 8 06 47 01 04 56 00 00 00",
            "0.300 1 7E8 Rx d 8 04 4A 01 00 00 00 00 00"
        )
        assertTrue(report.dtcObservations.isEmpty())
        assertEquals(3,report.messages.size)
        assertEquals(3,report.frames.size)
    }

    @Test fun segmentedDtcRecordPreservesEveryPair(){
        val report=analyze(
            "0.100 1 7E8 Rx d 8 10 08 43 03 03 00 01 00",
            "0.200 1 7E8 Rx d 3 21 C1 23"
        )
        assertEquals(listOf("P0300","P0100","U0123"),report.dtcObservations.map { it.code })
    }

    @Test fun derivedTraceObservationsPreserveCaptureBus(){
        val report=analyze(
            "0.100 1 7E8 Rx d 8 03 41 0D 0A 00 00 00 00",
            "0.200 2 7E8 Rx d 8 03 41 0D 14 00 00 00 00",
            "0.300 2 7E8 Rx d 8 04 43 01 03 00 00 00 00",
            "0.400 3 7E8 Rx d 8 04 62 F1 90 41 00 00 00",
            "0.500 4 7E0 Tx d 8 30 00 00 00 00 00 00 00"
        )
        assertEquals(listOf("1","2"),report.pidObservations.map { it.busChannel })
        assertEquals(listOf(10.0,20.0),report.pidObservations.map { it.value })
        assertEquals("2",report.dtcObservations.single().busChannel)
        assertEquals("3",report.didObservations.single().busChannel)
        assertEquals("4",report.flowControlObservations.single().busChannel)
        val old=CanTraceAnalyzer.analyze("7E8 8 03 41 0D 0A 00 00 00 00","trace.log")
        assertNull(old.pidObservations.single().busChannel)
    }

    @Test fun freezeFrameExchangeRequiresEchoedFrameAsWellAsPid(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 03 02 0C 00 00 00 00 00",
            "0.200 1 7E0 Tx d 8 03 02 0C 01 00 00 00 00",
            "0.300 1 7E8 Rx d 8 05 42 0C 01 10 00 00 00",
            "0.400 1 7E8 Rx d 8 05 42 0C 02 20 00 00 00",
            "0.500 1 7E8 Rx d 8 05 42 0C 00 30 00 00 00"
        )
        assertEquals(2,report.exchanges.size)
        assertEquals(listOf(0,1),report.exchanges.map { it.request.payload[2] })
        assertEquals(listOf(0,1),report.exchanges.map { it.responses.single().payload[2] })
        assertTrue(report.exchanges.all { it.status==UdsExchangeStatus.COMPLETED })
        assertEquals(5,report.messages.size)
    }

    @Test fun malformedNrcCannotTerminateMode09Request(){
        val report=analyze(
            "0.100 1 7E0 Tx d 8 02 09 06 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 03 7F 09 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 04 7F 09 22 AA 00 00 00",
            "0.400 1 7E8 Rx d 8 03 7F 09 78 00 00 00 00",
            "0.500 1 7E8 Rx d 8 03 7F 09 31 00 00 00 00"
        )
        assertEquals(listOf(0x78,0x31),report.exchanges.single().responses.map { it.negativeResponseCode })
        assertEquals(UdsExchangeStatus.COMPLETED,report.exchanges.single().status)
        assertEquals(5,report.messages.size)
    }

    @Test fun functionalPeerCannotCompleteAnotherEcusPendingResponse(){
        val rows=arrayOf(
            "0.100 1 7DF Tx d 8 02 09 06 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 03 7F 09 78 00 00 00 00",
            "0.300 1 7E9 Rx d 8 03 7F 09 22 00 00 00 00"
        )
        assertEquals(UdsExchangeStatus.RESPONSE_PENDING,analyze(*rows).exchanges.single().status)
        val finished=analyze(*rows,"0.400 1 7E8 Rx d 8 03 7F 09 31 00 00 00 00")
        assertEquals(UdsExchangeStatus.COMPLETED,finished.exchanges.single().status)
    }

    @Test fun malformedKnownPositiveCannotCompleteAnExchange(){
        for((request,bad,good) in listOf(
            Triple("02 01 0C","03 41 0C 1A","04 41 0C 1A F8"),
            Triple("02 09 06","04 49 06 01 12","07 49 06 01 12 34 56 78"),
            Triple("01 03","04 43 02 03 00","04 43 01 03 00"),
            Triple("01 04","02 44 AA","01 44")
        )){
            fun row(time:String,id:String,direction:String,data:String):String {
                val padded=data.split(" ").let { it+List(8-it.size){"00"} }.joinToString(" ")
                return "$time 1 $id $direction d 8 $padded"
            }
            val tx=row("0.100","7E0","Tx",request)
            val invalid=row("0.200","7E8","Rx",bad)
            val valid=row("0.300","7E8","Rx",good)
            val incomplete=analyze(tx,invalid)
            assertEquals(UdsExchangeStatus.UNANSWERED,incomplete.exchanges.single().status)
            assertEquals(2,incomplete.messages.size)
            val completed=analyze(tx,invalid,valid)
            assertEquals(UdsExchangeStatus.COMPLETED,completed.exchanges.single().status)
            assertEquals(0.3,completed.exchanges.single().responses.single().timestampSeconds!!,0.0)
        }
    }

    @Test fun freezeAndMonitorResponsesMustHaveCompleteApplicationData(){
        val freeze=analyze(
            "0.100 1 7E0 Tx d 8 03 02 0C 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 04 42 0C 00 1A 00 00 00",
            "0.300 1 7E8 Rx d 8 05 42 0C 00 1A F8 00 00")
        assertEquals(0.3,freeze.exchanges.single().responses.single().timestampSeconds!!,0.0)
        val monitor=analyze(
            "0.100 1 7E0 Tx d 8 02 06 A2 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 06 46 A2 0B 24 00 01 00",
            "0.300 1 7E8 Rx d 8 10 0A 46 A2 0B 24 00 01",
            "0.400 1 7E8 Rx d 5 21 00 00 00 05")
        assertEquals(UdsExchangeStatus.COMPLETED,monitor.exchanges.single().status)
        assertEquals(10,monitor.exchanges.single().responses.single().payload.size)
        assertEquals(0.3,monitor.exchanges.single().responses.single().timestampSeconds!!,0.0)
        val invalid=analyze(
            "0.100 1 7E0 Tx d 8 02 08 00 00 00 00 00 00",
            "0.200 1 7E8 Rx d 8 03 48 00 80 00 00 00 00")
        assertEquals(UdsExchangeStatus.UNANSWERED,invalid.exchanges.single().status)
    }

    @Test fun extendedFunctionalCanAggregatesOnlyCorrectTesterAndBus(){
        val report=analyze(
            "0.100 1 18DB33F1x Tx d 8 02 09 06 00 00 00 00 00",
            "0.200 1 18DAF110x Rx d 8 03 7F 09 78 00 00 00 00",
            "0.300 1 18DAF118x Rx d 8 03 7F 09 22 00 00 00 00",
            "0.400 2 18DAF110x Rx d 8 03 7F 09 31 00 00 00 00",
            "0.500 1 18DAF210x Rx d 8 03 7F 09 31 00 00 00 00",
            "0.600 1 18DAF1FFx Rx d 8 03 7F 09 31 00 00 00 00",
            "0.700 1 18DAF110x Rx d 8 07 49 06 01 12 34 56 78"
        )
        val exchange=report.exchanges.single()
        assertEquals(UdsExchangeStatus.COMPLETED,exchange.status)
        assertEquals(listOf(0x18DAF110,0x18DAF118,0x18DAF110),exchange.responses.map { it.canId })
    }

    @Test fun reversedDirectionsAndBackwardPendingTimestampRemainUnpaired(){
        val reversed=analyze(
            "0.100 1 7E0 Rx d 8 02 09 06 00 00 00 00 00",
            "0.200 1 7E8 Tx d 8 03 7F 09 22 00 00 00 00")
        assertTrue(reversed.exchanges.isEmpty())
        val pending=analyze(
            "0.100 1 7E0 Tx d 8 02 09 06 00 00 00 00 00",
            "0.300 1 7E8 Rx d 8 03 7F 09 78 00 00 00 00",
            "0.200 1 7E8 Rx d 8 03 7F 09 22 00 00 00 00")
        assertEquals(UdsExchangeStatus.RESPONSE_PENDING,pending.exchanges.single().status)
        assertEquals(1,pending.exchanges.single().responses.size)
    }

    @Test fun scalarTraceMatchesLiveScalingAndRequiresExactWidth(){
        val report=analyze(
            "0.100 1 7E8 Rx d 8 04 41 43 01 FE 00 00 00",
            "0.200 1 7E8 Rx d 8 04 41 44 80 00 00 00 00",
            "0.300 1 7E8 Rx d 8 05 41 0C 1A F8 FF 00 00",
            "0.400 1 7E8 Rx d 8 03 41 0C 1A 00 00 00 00"
        )
        assertEquals(listOf(0x43,0x44),report.pidObservations.map { it.pid })
        assertEquals(200.0,report.pidObservations[0].value,0.0)
        assertEquals(1.0,report.pidObservations[1].value,0.0)
        assertEquals(4,report.messages.size)
    }
}
