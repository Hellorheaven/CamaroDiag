package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test

class OwnerVciSimulatorTest {
    private val p=OwnerSimParameters(rpm=1500,speed=60,transmission=true)
    @Test fun handshakeAndChannelLifecycle(){
        for(bus in listOf(OwnerSimBus.CAN11_500,OwnerSimBus.CAN29_500,OwnerSimBus.CAN11_250,OwnerSimBus.CAN29_250)){
            val s=OwnerVciSimulator(false,bus)
            fun cmd(c:String)=s.exchange(c,p).removeSuffix("\r>")
            val n=requireNotNull(bus.elmProtocol)
            val ext=n%2==1
            val bits=if(ext)29 else 11
            val rate=if(n<=7)500000 else 250000
            val dest=if(ext)"T18DB33F1" else "t7DF"
            val ecm=if(ext)"T18DAF110" else "t7E8"
            val tcm=if(ext)"T18DAF111" else "t7E9"
            assertEquals("ERR_HELLO_REQUIRED",cmd("OPEN $bits $rate"))
            assertEquals("OK CDVCI/1 SYNTHETIC CAN",cmd("HELLO"))
            assertEquals("OK CLASSIC_CAN ISO_TP_READ FRAME_BATCH NO_HARDWARE",cmd("CAPS"))
            assertEquals("OK CLOSED SEQUENCE=0",cmd("STATUS"))
            assertEquals("ERR_CHANNEL_NOT_OPEN",cmd("FRAME "+dest+"302010D"))
            assertEquals("ERR_INVALID_CONFIGURATION",cmd("OPEN "+(if(ext)11 else 29)+" "+rate))
            assertEquals("OK",cmd("OPEN $bits $rate"))
            assertEquals("ERR_CHANNEL_IN_USE",cmd("OPEN $bits $rate"))
            assertEquals("OK FRAME 1 1 "+ecm+"504410C1770",cmd("FRAME "+dest+"302010C"))
            assertEquals("OK FRAME 2 2 "+ecm+"403410D3C "+tcm+"403410D3C",cmd("FRAME "+dest+"302010D"))
            assertEquals("ERR_FRAME_REFUSED",cmd("FRAME "+dest+"3020802"))
            assertEquals("OK OPEN SEQUENCE=3",cmd("STATUS"))
            assertEquals("OK",cmd("CLOSE"))
            assertEquals("ERR_CHANNEL_NOT_OPEN",cmd("CLOSE"))
            assertEquals("OK CLOSED SEQUENCE=3",cmd("STATUS"))
        }
    }

    @Test fun isoTpStateAndFaultsRemainSynthetic(){
        val s=OwnerVciSimulator(false,OwnerSimBus.AUTO)
        fun cmd(c:String,p:OwnerSimParameters=this.p)=s.exchange(c,p).removeSuffix("\r>")
        assertEquals("OK CDVCI/1 SYNTHETIC CAN",cmd("HELLO"))
        assertEquals("OK",cmd("OPEN 11 500000"))
        assertTrue(cmd("FRAME t7DF3020902").startsWith("OK FRAME 1 1 t7E881014490201"))
        assertEquals("ERR_FRAME_REFUSED",cmd("FRAME t7DF302010C"))
        assertEquals("ERR_FRAME_REFUSED",cmd("FRAME t7E13300000"))
        assertTrue(cmd("FRAME t7E03300000").startsWith("OK FRAME 4 2 t7E8821"))
        assertEquals("OK FRAME 5 0",cmd("FRAME t7DF302010C",p.copy(fault=OwnerSimFault.NO_DATA)))
        assertEquals("ERR_FRAME_REFUSED",cmd("FRAME t7DF302010C",p.copy(fault=OwnerSimFault.BUS_ERROR)))
        assertEquals("ERR_INVALID_COMMAND",cmd("FRAME t7DF302010C EXTRA"))
        assertEquals("ERR_FRAME_REFUSED",cmd("FRAME t7DF3020803"))
        assertEquals("0803",OwnerVciSimulator.observedPdu("FRAME t7DF3020803"))
        assertNull(OwnerVciSimulator.observedPdu("FRAME t7DF302080"))
        assertNull(OwnerVciSimulator.observedPdu("STATUS"))
    }

    @Test fun selectedVciServiceHasIndependentSessionAndCapture(){
        val sim=OwnerObdSimulator(0)
        try{
            assertFalse(sim.prepare(false,{true},interfaceProfile=OwnerSimInterface.VCI,bus=OwnerSimBus.KLINE_ISO9141))
            assertTrue(sim.prepare(false,{true},interfaceProfile=OwnerSimInterface.VCI,bus=OwnerSimBus.CAN11_500))
            assertTrue(sim.startPrepared(false){true})
            val deadline=System.nanoTime()+3_000_000_000L
            while(sim.state.value.status!=OwnerObdSimulator.Status.LISTENING&&System.nanoTime()<deadline)Thread.sleep(10)
            assertEquals(OwnerObdSimulator.Status.LISTENING,sim.state.value.status)
            java.net.Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                fun cmd(c:String):String{
                    socket.getOutputStream().write((c+"\r").toByteArray())
                    val result=StringBuilder()
                    while(!result.endsWith(">")){
                        val b=socket.getInputStream().read();assertTrue(b>=0);result.append(b.toChar())
                    }
                    return result.toString()
                }
                assertEquals("ERR_HELLO_REQUIRED\r>",cmd("OPEN 11 500000"))
                assertEquals("OK CDVCI/1 SYNTHETIC CAN\r>",cmd("HELLO"))
                assertEquals("OK\r>",cmd("OPEN 11 500000"))
                assertEquals("OK FRAME 1 1 t7E8504410C0C80\r>",cmd("FRAME t7DF302010C"))
                assertEquals("ERR_FRAME_REFUSED\r>",cmd("FRAME t7DF3020802"))
                assertEquals("ERR_FRAME_REFUSED\r>",cmd("FRAME t7DF3020803"))
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            assertTrue(capture.contains("INTERFACE=VCI"))
            assertTrue(capture.contains("TID02_PREFIX=1;TID03_PREFIX=1"))
        }finally{sim.stop(clear=true)}
    }

}
