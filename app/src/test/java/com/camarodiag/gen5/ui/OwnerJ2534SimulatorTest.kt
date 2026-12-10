package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test
import java.net.Socket

class OwnerJ2534SimulatorTest {
    private val fixture=OwnerSimParameters(transmission=true,speed=60)
    @Test fun lifecycleAndFiltersForAllFourIso15765Buses(){
        for(bus in OwnerSimBus.entries.filter{it.elmProtocol?.let{n->n in 6..9}==true}){
            val protocol=requireNotNull(bus.elmProtocol)
            val extended=protocol%2==1
            val bits=if(extended)29 else 11
            val rate=if(protocol<=7)500000 else 250000
            val functional=if(extended)"18DB33F1" else "000007DF"
            val ecm=if(extended)"18DAF110" else "000007E8"
            val tcm=if(extended)"18DAF111" else "000007E9"
            val physical=if(extended)"18DA11F1" else "000007E1"
            val s=OwnerJ2534Simulator(false,bus)
            fun cmd(command:String)=s.exchange(command,fixture).removeSuffix("\r>")
            assertEquals("OK CDPT/1 SYNTHETIC ISO15765",cmd("HELLO"))
            assertEquals("ERR_DEVICE_NOT_OPEN",cmd("CONNECT 6 $bits $rate"))
            assertEquals("OK",cmd("OPEN"))
            assertEquals("ERR_DEVICE_IN_USE",cmd("OPEN"))
            assertEquals("ERR_NOT_SUPPORTED",cmd("CONNECT 5 $bits $rate"))
            assertEquals("ERR_INVALID_CONFIGURATION",cmd("CONNECT 6 $bits 125000"))
            assertEquals("OK",cmd("CONNECT 6 $bits $rate"))
            assertEquals("ERR_CHANNEL_IN_USE",cmd("CONNECT 6 $bits $rate"))
            assertEquals("ERR_NO_FLOW_CONTROL",cmd("WRITE $functional 010D"))
            assertEquals("ERR_INVALID_FILTER",cmd("FILTER 000007EA"))
            assertEquals("OK",cmd("FILTER $ecm"))
            assertEquals("OK",cmd("WRITE $functional 010D"))
            assertEquals("OK $ecm 410D3C",cmd("READ"))
            assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
            assertEquals("OK",cmd("FILTER $tcm"))
            assertEquals("OK",cmd("WRITE $functional 010D"))
            assertEquals("OK $ecm 410D3C",cmd("READ"))
            assertEquals("OK $tcm 410D3C",cmd("READ"))
            assertEquals("OK",cmd("WRITE $physical 010D"))
            assertEquals("OK $tcm 410D3C",cmd("READ"))
            assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
            for(request in listOf("04","0801","0802","0803","2701","3101","340000","3600","ATZ","010C1"))
                assertEquals("ERR_NOT_SUPPORTED",cmd("WRITE $functional $request"))
            assertEquals("ERR_INVALID_ADDRESS",cmd("WRITE 000007EA 010C"))
            assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
            assertEquals("OK",cmd("WRITE $functional 0902"))
            val response=cmd("READ")
            assertTrue(response.startsWith("OK $ecm 490201"))
            assertEquals(20*2,response.substringAfterLast(' ').length)
            assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
            assertEquals("OK",cmd("WRITE $functional 010D"))
            assertEquals("OK",cmd("DISCONNECT"))
            assertEquals("ERR_CHANNEL_NOT_OPEN",cmd("READ"))
            assertEquals("OK",cmd("CONNECT 6 $bits $rate"))
            assertEquals("ERR_NO_FLOW_CONTROL",cmd("WRITE $functional 010D"))
            assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
            assertEquals("OK",cmd("CLOSE"))
            assertEquals("ERR_DEVICE_NOT_OPEN",cmd("READ"))
        }
    }
    @Test fun queueCapacityIsAtomicAndFaultsDoNotInventReplies(){
        val s=OwnerJ2534Simulator(false,OwnerSimBus.AUTO)
        fun cmd(c:String,p:OwnerSimParameters=fixture)=s.exchange(c,p).removeSuffix("\r>")
        for(c in listOf("OPEN","CONNECT 6 11 500000","FILTER 000007E8","FILTER 000007E9"))
            assertEquals("OK",cmd(c))
        repeat(15){assertEquals("OK",cmd("WRITE 000007DF 010D"))}
        assertEquals("OK",cmd("WRITE 000007E0 010D"))
        assertEquals("ERR_BUFFER_FULL",cmd("WRITE 000007DF 010D"))
        repeat(31){assertTrue(cmd("READ").startsWith("OK "))}
        assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
        assertEquals("OK",cmd("WRITE 000007DF 010D",fixture.copy(fault=OwnerSimFault.NO_DATA)))
        assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
        assertEquals("ERR_FAILED",cmd("WRITE 000007DF 010D",fixture.copy(fault=OwnerSimFault.BUS_ERROR)))
        assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
        assertEquals("OK",cmd("WRITE 000007DF 010D"))
        assertEquals("OK",cmd("CLEAR"))
        assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
    }
    @Test fun clearFiltersIsAtomicAndDoesNotDiscardPreviouslyQueuedRecords(){
        val s=OwnerJ2534Simulator(false,OwnerSimBus.AUTO)
        fun cmd(c:String)=s.exchange(c,fixture).removeSuffix("\r>")
        for(c in listOf("OPEN","CONNECT 6 11 500000","FILTER 000007E8","FILTER 000007E9","WRITE 000007DF 010D"))
            assertEquals("OK",cmd(c))
        assertEquals("ERR_INVALID_COMMAND",cmd("CLEAR_FILTERS EXTRA"))
        assertEquals("OK",cmd("CLEAR_FILTERS"))
        assertEquals("ERR_NO_FLOW_CONTROL",cmd("WRITE 000007DF 010D"))
        assertEquals("OK 000007E8 410D3C",cmd("READ"))
        assertEquals("OK 000007E9 410D3C",cmd("READ"))
        assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
        assertEquals("OK",cmd("FILTER 000007E9"))
        assertEquals("OK",cmd("WRITE 000007DF 010D"))
        assertEquals("OK 000007E9 410D3C",cmd("READ"))
        assertEquals("ERR_BUFFER_EMPTY",cmd("READ"))
    }
    @Test fun selectedProfileWorksOverLocalSocketAndCapturesMode08Prefix(){
        val sim=OwnerObdSimulator(0)
        try{
            assertFalse(sim.prepare(false,{true},interfaceProfile=OwnerSimInterface.J2534,bus=OwnerSimBus.J1850_PWM))
            assertTrue(sim.prepare(true,{true},interfaceProfile=OwnerSimInterface.J2534))
            assertTrue(sim.startPrepared(true){true})
            val deadline=System.nanoTime()+3_000_000_000L
            while(sim.state.value.status!=OwnerObdSimulator.Status.LISTENING&&System.nanoTime()<deadline)Thread.sleep(10)
            assertEquals(OwnerObdSimulator.Status.LISTENING,sim.state.value.status)
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                fun cmd(c:String):String{
                    socket.getOutputStream().write((c+"\r").toByteArray())
                    val out=StringBuilder()
                    while(!out.endsWith(">")){
                        val b=socket.getInputStream().read();assertTrue(b>=0);out.append(b.toChar())
                    }
                    return out.toString()
                }
                assertEquals("OK CDPT/1 SYNTHETIC ISO15765\r>",cmd("HELLO"))
                for(c in listOf("OPEN","CONNECT 6 11 500000","FILTER 000007E8","WRITE 000007DF 0800"))
                    assertEquals("OK\r>",cmd(c))
                assertEquals("OK 000007E8 4800E0000000\r>",cmd("READ"))
                assertEquals("ERR_NOT_SUPPORTED\r>",cmd("WRITE 000007DF 0802"))
                assertEquals("ERR_NOT_SUPPORTED\r>",cmd("WRITE 000007DF 0803"))
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            assertTrue(capture.contains("INTERFACE=J2534"))
            assertTrue(capture.contains("TID02_PREFIX=1;TID03_PREFIX=1"))
        }finally{sim.stop(clear=true)}
    }
}
