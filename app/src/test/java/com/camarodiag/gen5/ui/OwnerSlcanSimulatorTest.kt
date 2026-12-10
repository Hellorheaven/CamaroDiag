package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class OwnerSlcanSimulatorTest {
    private val p=OwnerSimParameters(rpm=1500,speed=60,transmission=true)
    private val bell="\u0007"

    @Test fun classicCanProfilesAndSingleFrameResponses(){
        for(bus in listOf(OwnerSimBus.CAN11_500,OwnerSimBus.CAN29_500,OwnerSimBus.CAN11_250,OwnerSimBus.CAN29_250)){
            val s=OwnerSlcanSimulator(false,bus)
            val protocol=requireNotNull(bus.elmProtocol)
            val extended=protocol%2==1
            val speed=if(protocol<=7)"S6" else "S5"
            val other=if(speed=="S6")"S5" else "S6"
            val request=if(extended)"T18DB33F1" else "t7DF"
            val ecm=if(extended)"T18DAF110" else "t7E8"
            val tcm=if(extended)"T18DAF111" else "t7E9"
            val ack=if(extended)"Z\r" else "z\r"
            fun cmd(c:String)=s.exchange(c,p)
            assertEquals("V0000\r",cmd("V"))
            assertEquals(bell,cmd("O"))
            assertEquals(bell,cmd("F"))
            assertEquals(bell,cmd("C"))
            assertEquals(bell,cmd(other))
            assertEquals("\r",cmd(speed))
            assertEquals("\r",cmd("O"))
            assertEquals("F00\r",cmd("F"))
            assertEquals(bell,cmd(speed))
            assertEquals(ack+ecm+"504410C1770\r",cmd(request+"302010C"))
            assertEquals(ack+ecm+"403410D3C\r"+tcm+"403410D3C\r",cmd(request+"802010D0000000000"))
            assertEquals(bell,cmd(if(extended)"t7DF302010C" else "T18DB33F1302010C"))
            assertEquals(bell,cmd(request+"3020802"))
            assertEquals(bell,cmd(request+"3020803"))
            assertEquals(bell,cmd(request+"20104"))
            assertEquals(bell,cmd(request+"302010"))
            assertEquals("\r",cmd("C"))
            assertEquals(bell,cmd(request+"302010C"))
        }
    }

    @Test fun vinWaitsForCorrectFlowControlAndCloseDiscardsPendingResponse(){
        val s=OwnerSlcanSimulator(false,OwnerSimBus.AUTO)
        fun cmd(c:String)=s.exchange(c,p)
        assertEquals("\r",cmd("S6"))
        assertEquals("\r",cmd("O"))
        val first=cmd("t7DF3020902")
        assertTrue(first.startsWith("z\rt7E881014490201"))
        assertEquals(bell,cmd("t7DF302010C"))
        assertEquals(bell,cmd("t7E13300000"))
        assertEquals(bell,cmd("t7E03300100"))
        val rest=cmd("t7E03300000")
        assertTrue(rest.startsWith("z\rt7E8821"))
        assertTrue(rest.contains("\rt7E8822"))
        val records=(first+rest).split('\r').filter{it.startsWith("t7E8")}
        val joined=records.first().drop(9)+records.drop(1).joinToString(""){it.drop(7)}
        assertEquals(40,joined.length)
        assertTrue(joined.startsWith("490201"))
        assertEquals(bell,cmd("t7E03300000"))
        assertTrue(cmd("t7DF3020902").startsWith("z\rt7E881014"))
        assertEquals("\r",cmd("C"))
        assertEquals("\r",cmd("O"))
        assertEquals(bell,cmd("t7E03300000"))
        assertTrue(cmd("t7DF302010C").startsWith("z\rt7E8"))
    }

    @Test fun faultsAndPrefixObservationDoNotInventPositiveResponses(){
        val s=OwnerSlcanSimulator(true,OwnerSimBus.AUTO)
        s.exchange("S5",p);s.exchange("O",p)
        assertEquals("z\r",s.exchange("t7DF302010C",p.copy(fault=OwnerSimFault.NO_DATA)))
        assertEquals(bell,s.exchange("t7DF302010C",p.copy(fault=OwnerSimFault.BUS_ERROR)))
        assertEquals("0802",OwnerSlcanSimulator.observedPdu("t7df80208020000000000"))
        assertEquals("0803",OwnerSlcanSimulator.observedPdu("T18DB33F13020803"))
        assertNull(OwnerSlcanSimulator.observedPdu("t7E03300000"))
        assertNull(OwnerSlcanSimulator.observedPdu("t7DF302080"))
        assertNull(OwnerSlcanSimulator.observedPdu("tFFF3020802"))
        assertEquals(bell,s.exchange("t7DF3020802",p))
    }

    @Test fun selectedSlcanServiceCapturesExplicitPrefixesWithoutElmPrompt(){
        val sim=OwnerObdSimulator(0)
        try{
            assertFalse(sim.prepare(false,{true},interfaceProfile=OwnerSimInterface.SLCAN,bus=OwnerSimBus.KLINE_ISO9141))
            assertTrue(sim.prepare(false,{true},interfaceProfile=OwnerSimInterface.SLCAN,bus=OwnerSimBus.CAN11_500))
            assertTrue(sim.startPrepared(false){true})
            val deadline=System.nanoTime()+3_000_000_000L
            while(sim.state.value.status!=OwnerObdSimulator.Status.LISTENING&&System.nanoTime()<deadline)Thread.sleep(10)
            assertEquals(OwnerObdSimulator.Status.LISTENING,sim.state.value.status)
            java.net.Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                val expected="\r\rz\rt7E8504410C0C80\r\u0007\u0007"
                socket.getOutputStream().write("S6\rO\rt7DF302010C\rt7DF3020802\rt7DF3020803\r".toByteArray())
                val data=ByteArray(expected.length)
                java.io.DataInputStream(socket.getInputStream()).readFully(data)
                assertEquals(expected,data.toString(Charsets.US_ASCII))
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            assertTrue(capture.contains("INTERFACE=SLCAN"))
            assertTrue(capture.contains("TID02_PREFIX=1;TID03_PREFIX=1"))
            assertEquals(2,sim.state.value.commandSummary.unhandledResponses)
        }finally{sim.stop(clear=true)}
    }

}
