package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class OwnerObdSimulatorTest {
    @Test fun fixtureIsSyntheticAndRefusesEveryActiveCommand(){
        val e=OwnerElmFixture(true)
        assertEquals("ATE0\rOK\r>",e.exchange("ATE0"))
        assertEquals("OK\r>",e.exchange("ATS0"))
        assertEquals("4800E0000000\r>",e.exchange("0800"))
        assertEquals("410C0C80\r>",e.exchange("010C"))
        for(cmd in listOf("0801","0802","0803","04","2701","3101E003","340000","3600"))
            assertEquals("NO DATA\r>",e.exchange(cmd))
        assertEquals("OK\r>",e.exchange("ATH1"))
        assertEquals("7E804410C0C80\r>",e.exchange("010C"))
        assertEquals("OK\r>",e.exchange("ATSH7E1"))
        assertEquals("NO DATA\r>",e.exchange("010C"))
        assertEquals("?\r>",e.exchange("ATCAF0"))
        assertEquals("?\r>",e.exchange("A".repeat(513)))
    }

    private fun await(condition:()->Boolean){
        val deadline=System.nanoTime()+3_000_000_000L
        while(!condition()&&System.nanoTime()<deadline)Thread.sleep(10)
        assertTrue(condition())
    }

    @Test fun cancelledForegroundTicketCannotStart(){
        val server=OwnerObdSimulator(0)
        val allowed=AtomicBoolean(true)
        try{
            assertTrue(server.prepare(true,allowed::get))
            assertTrue(server.isPrepared())
            assertEquals(OwnerObdSimulator.Status.STARTING,server.state.value.status)
            assertFalse(server.prepare(true,allowed::get))
            server.stop()
            assertFalse(server.startPrepared(true,allowed::get))
            assertTrue(server.prepare(false,allowed::get))
            allowed.set(false)
            assertFalse(server.startPrepared(false,allowed::get))
            server.stop(clear=true)
            allowed.set(true)
            assertTrue(server.prepare(false,allowed::get))
            server.serviceStartFailed()
            assertEquals(OwnerObdSimulator.Status.ERROR,server.state.value.status)
            assertFalse(server.startPrepared(false,allowed::get))
            assertTrue(server.prepare(false,allowed::get))
            assertTrue(server.startPrepared(false,allowed::get))
            assertFalse(server.startPrepared(false,allowed::get))
            await{server.state.value.status==OwnerObdSimulator.Status.LISTENING}
        }finally{server.stop(clear=true)}
    }

    @Test fun loopbackRequiresOwnerAndRevokesIdleClient(){
        val allowed=AtomicBoolean(false)
        val server=OwnerObdSimulator(0)
        try{
            assertFalse(server.start(true,allowed::get))
            allowed.set(true)
            assertTrue(server.start(true,allowed::get))
            await{server.state.value.status==OwnerObdSimulator.Status.LISTENING}
            Socket("127.0.0.1",server.state.value.port).use{client->
                client.soTimeout=2000
                client.getOutputStream().write("ATI\r".toByteArray())
                val received=StringBuilder()
                while(!received.endsWith(">")){
                    val b=client.getInputStream().read();assertTrue(b>=0);received.append(b.toChar())
                }
                assertTrue(received.contains("ELM327"))
                assertNotNull(server.exportText(allowed::get))
                allowed.set(false)
                await{server.state.value.status==OwnerObdSimulator.Status.STOPPED}
                assertTrue(server.state.value.rows.isEmpty())
                assertNull(server.exportText(allowed::get))
                assertEquals(-1,client.getInputStream().read())
            }
        }finally{server.stop(clear=true)}
    }
}
