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
        assertEquals("410C0C80\r>",e.exchange("01 0C 1"))
        assertEquals("410582\r>",e.exchange("0105F"))
        assertEquals("4800E0000000\r>",e.exchange("08001"))
        for(cmd in listOf("010C0","09021","08021","08031","3101E0031"))assertEquals("?\r>",e.exchange(cmd))
        for(cmd in listOf("0801","0802","0803","04","2701","3101E003","340000","3600"))
            assertEquals("NO DATA\r>",e.exchange(cmd))
        assertEquals("OK\r>",e.exchange("ATH1"))
        assertEquals("7E804410C0C80\r>",e.exchange("010C"))
        assertEquals("OK\r>",e.exchange("ATSH7E1"))
        assertEquals("NO DATA\r>",e.exchange("010C"))
        assertEquals("?\r>",e.exchange("ATCAF0"))
        assertEquals("?\r>",e.exchange("A".repeat(513)))
    }

    @Test fun liveValuesAndTwoFictionalResponders(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATH1")
        val p=OwnerSimParameters(rpm=1200,coolant=100,speed=60,engineDtc=true,transmission=true)
        assertEquals("7E804410C12C0\r>",e.exchange("010C",p))
        assertEquals("7E80341058C\r>",e.exchange("0105",p))
        assertEquals("7E803410D3C\r7E903410D3C\r>",e.exchange("010D",p))
        assertEquals("7E803410D3C\r>",e.exchange("010D1",p))
        assertEquals("7E80443010300\r7E9024300\r>",e.exchange("03",p))
        assertEquals("7E806410181000000\r7E906410100000000\r>",e.exchange("0101",p))
        assertEquals("OK\r>",e.exchange("ATCRA7E9",p))
        assertEquals("7E903410D3C\r>",e.exchange("010D",p))
        assertEquals("NO DATA\r>",e.exchange("010C",p))
        assertEquals("NO DATA\r>",e.exchange("0803",p))
        e.exchange("ATCRA",p);e.exchange("ATSH7E1",p)
        assertEquals("7E903410D3C\r>",e.exchange("010D",p))
        assertEquals("NO DATA\r>",e.exchange("010D",p.copy(transmission=false)))
        assertEquals("?\r>",e.exchange("010D",p.copy(speed=256)))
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

    @Test fun longCaptureKeepsAllRecordedEventsAndRejectsStaleId(){
        val server=OwnerObdSimulator(0)
        val allowed=AtomicBoolean(true)
        try{
            assertTrue(server.start(true,allowed::get))
            await{server.state.value.status==OwnerObdSimulator.Status.LISTENING}
            val id=requireNotNull(server.state.value.captureId)
            assertFalse(server.updateParameters(OwnerSimParameters(rpm=-1),allowed::get))
            assertFalse(server.updateParameters(OwnerSimParameters(rpm=1500)){false})
            assertTrue(server.updateParameters(OwnerSimParameters(rpm=1500),allowed::get))
            Socket("127.0.0.1",server.state.value.port).use{client->
                client.soTimeout=3000
                val out=client.getOutputStream()
                val input=client.getInputStream()
                repeat(300){
                    out.write("010C1\r".toByteArray())
                    var b:Int
                    do{b=input.read();assertTrue(b>=0)}while(b!='>'.code)
                }
            }
            await{server.state.value.recordCount>=601}
            server.stop()
            val state=server.state.value
            assertTrue(state.recordCount>512)
            assertEquals(40,state.rows.size)
            assertNull(server.exportText("different",allowed::get))
            val saved=requireNotNull(server.exportText(id,allowed::get))
            assertTrue(saved.contains("RECORDED_EVENTS="+state.recordCount))
            assertTrue(saved.contains("FIXTURE_INITIAL"))
            assertTrue(saved.contains("FIXTURE_CHANGE"))
            assertEquals(state.recordCount,saved.lineSequence().count{it.matches(Regex("[0-9]+\\t.*"))})
            assertTrue(server.start(false,allowed::get))
            assertNotEquals(id,server.state.value.captureId)
            assertNull(server.exportText(id,allowed::get))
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
                assertNotNull(server.exportText(allowed=allowed::get))
                allowed.set(false)
                await{server.state.value.status==OwnerObdSimulator.Status.STOPPED}
                assertTrue(server.state.value.rows.isEmpty())
                assertNull(server.exportText(allowed=allowed::get))
                assertEquals(-1,client.getInputStream().read())
            }
        }finally{server.stop(clear=true)}
    }
}
