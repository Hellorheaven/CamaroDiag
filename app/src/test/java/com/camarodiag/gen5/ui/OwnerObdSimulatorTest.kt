package com.camarodiag.gen5.ui

import org.junit.Assert.*
import org.junit.Test
import java.net.Socket
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

    @Test fun volatileScratchDidSupportsOneByteWriteReadbackAndRestoreOnlyOnPhysicalLabHeader(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0")
        assertEquals("NO DATA\\r>",e.exchange("22F200"))
        e.exchange("ATSH7E0")
        assertEquals("62F20000\\r>",e.exchange("22F200"))
        val admitted=OwnerSimParameters(labWriteAdmission=true)
        assertEquals("6EF200\\r>",e.exchange("2EF20001",admitted))
        assertEquals("62F20001\\r>",e.exchange("22F200"))
        assertEquals("6EF200\\r>",e.exchange("2EF20000",admitted))
        assertEquals("62F20000\\r>",e.exchange("22F200"))
        // No other DID, value, bus or addressing mode is admitted.
        for(cmd in listOf("2EF20002","2EF20101","2E123401","2EF2000100"))
            assertEquals("NO DATA\\r>",e.exchange(cmd))
        e.exchange("ATSH7DF")
        assertEquals("NO DATA\\r>",e.exchange("2EF20001"))
        e.exchange("ATSH7E0")
        assertEquals("62F20000\\r>",e.exchange("22F200"))
    }

    @Test fun volatileScratchWriteRequiresExplicitSimulatorAdmission(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATSH7E0")
        val denied=OwnerSimParameters(labWriteAdmission=false)
        assertEquals("7F2E22\\r>",e.exchange("2EF20001",denied))
        assertEquals("62F20000\\r>",e.exchange("22F200",denied))
        val admitted=OwnerSimParameters(labWriteAdmission=true)
        assertEquals("6EF200\\r>",e.exchange("2EF20001",admitted))
        assertEquals("62F20001\\r>",e.exchange("22F200"))
    }

    @Test fun syntheticWriteFaultNeverMutatesScratchValue(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATSP6");e.exchange("ATSH7E0")
        val admitted=OwnerSimParameters(labWriteAdmission=true)
        assertEquals("NO DATA\\r>",e.exchange("2EF20001",admitted.copy(fault=OwnerSimFault.NO_DATA)))
        assertEquals("BUS ERROR\\r>",e.exchange("2EF20001",admitted.copy(fault=OwnerSimFault.BUS_ERROR)))
        assertEquals("UNABLE TO CONNECT\\r>",e.exchange("2EF20001",admitted.copy(fault=OwnerSimFault.UNABLE_TO_CONNECT)))
        assertEquals("62F20000\\r>",e.exchange("22F200"))
        assertEquals("6EF200\\r>",e.exchange("2EF20001",admitted))
        assertEquals("62F20001\\r>",e.exchange("22F200"))
    }

    @Test fun syntheticWriteDefaultIsDeniedEvenWhenReadLabAdmissionIsEnabled(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATSP6");e.exchange("ATSH7E0")
        val readOnlyLab=OwnerSimParameters(labAdmission=true)
        assertEquals("62123601\\r>",e.exchange("221236",readOnlyLab))
        assertEquals("7F2E22\\r>",e.exchange("2EF20001",readOnlyLab))
        assertEquals("62F20000\\r>",e.exchange("22F200"))
    }

    @Test fun volatileScratchWriteIsRestrictedToClassicElevenBitFiveHundredKCan(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0")
        e.exchange("ATSP7")
        e.exchange("ATSH18DA10F1")
        assertEquals("NO DATA\\r>",e.exchange("2EF20001"))
        e.exchange("ATSP8")
        e.exchange("ATSH7E0")
        assertEquals("NO DATA\\r>",e.exchange("2EF20001"))
        e.exchange("ATSP6")
        e.exchange("ATSH7E0")
        assertEquals("7F2E22\\r>",e.exchange("2EF20001"))
        assertEquals("6EF200\\r>",e.exchange("2EF20001",OwnerSimParameters(labWriteAdmission=true)))
    }

    @Test fun volatileScratchDidIsPerFixtureAndNeverPersisted(){
        val first=OwnerElmFixture(false)
        first.exchange("ATE0");first.exchange("ATS0");first.exchange("ATSH7E0")
        assertEquals("7F2E22\\r>",first.exchange("2EF20001"))
        assertEquals("6EF200\\r>",first.exchange("2EF20001",OwnerSimParameters(labWriteAdmission=true)))
        assertEquals("62F20001\\r>",first.exchange("22F200"))

        val fresh=OwnerElmFixture(false)
        fresh.exchange("ATE0");fresh.exchange("ATS0");fresh.exchange("ATSH7E0")
        assertEquals("62F20000\\r>",fresh.exchange("22F200"))
    }

    @Test fun nativeLabFixtureReadsDoNotAuthorizeWrites(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0")
        assertEquals("NO DATA\r>",e.exchange("221234"))
        e.exchange("ATSH7E0")
        assertEquals("62123400\r>",e.exchange("221234"))
        assertEquals("62123500\r>",e.exchange("221235"))
        assertEquals("62123601\r>",e.exchange("221236"))
        val denied=OwnerSimParameters(labAdmission=false)
        assertEquals("62123600\r>",e.exchange("221236",denied))
        assertEquals("62123500\r>",e.exchange("221235",denied))
        for(cmd in listOf("3BA101","2E123401","AE6301"))
            assertEquals("NO DATA\r>",e.exchange(cmd,denied))
        assertEquals("62123400\r>",e.exchange("221234",denied))
        assertEquals("62123500\r>",e.exchange("221235",denied))
        assertEquals("62123601\r>",e.exchange("221236"))
        assertTrue(denied.evidence().contains("LAB_ADMISSION=false"))
        for(cmd in listOf("3BA101","2E123401","AE6301","AE00","20","2220A3","224D04"))
            assertEquals("NO DATA\r>",e.exchange(cmd))
        assertEquals("62123400\r>",e.exchange("221234"))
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

    @Test fun classicCanProtocolSelectionAndExtendedAddressing(){
        val e=OwnerElmFixture(true)
        val p=OwnerSimParameters(transmission=true,speed=60)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATH1")
        for(protocol in 6..9){
            val extended=protocol%2==1
            val engine=if(extended)"18DAF110" else "7E8"
            val tcm=if(extended)"18DAF111" else "7E9"
            assertEquals("OK\r>",e.exchange("ATSP$protocol",p))
            assertEquals("$protocol\r>",e.exchange("ATDPN",p))
            assertEquals("${engine}03410D3C\r${tcm}03410D3C\r>",e.exchange("010D",p))
            assertEquals("OK\r>",e.exchange("ATCRA$tcm",p))
            assertEquals("${tcm}03410D3C\r>",e.exchange("010D",p))
            assertEquals("NO DATA\r>",e.exchange("0902",p))
            assertEquals("OK\r>",e.exchange("ATCRA",p))
            assertTrue(e.exchange("0902",p).startsWith(engine+"1014490201"))
            assertEquals("NO DATA\r>",e.exchange("0803",p))
            assertEquals("?\r>",e.exchange(if(extended)"ATSH7E0" else "ATSH18DA10F1",p))
        }
        assertEquals("OK\r>",e.exchange("ATTPA7",p))
        assertEquals("A7\r>",e.exchange("ATDPN",p))
        assertEquals("OK\r>",e.exchange("ATSH18DA11F1",p))
        assertEquals("18DAF11103410D3C\r>",e.exchange("010D",p))
        assertEquals("OK\r>",e.exchange("ATCP18",p))
        assertEquals("OK\r>",e.exchange("ATSHDA10F1",p))
        assertEquals("18DAF11003410D3C\r>",e.exchange("010D",p))
        assertEquals("OK\r>",e.exchange("ATCP19",p))
        assertEquals("NO DATA\r>",e.exchange("010D",p))
        assertEquals("OK\r>",e.exchange("ATSP0",p))
        assertEquals("A6\r>",e.exchange("ATDPN",p))
        assertEquals("7E803410D3C\r7E903410D3C\r>",e.exchange("010D",p))
    }

    @Test fun legacyProtocolsHaveDistinctHeaderChecksumAndIdentityFraming(){
        val e=OwnerElmFixture(true)
        e.exchange("ATE0");e.exchange("ATS0")
        for(protocol in 1..5){
            assertEquals("OK\r>",e.exchange("ATSP$protocol"))
            assertEquals("$protocol\r>",e.exchange("ATDPN"))
            e.exchange("ATH0")
            assertEquals("410C0C80\r>",e.exchange("010C"))
            assertEquals("490105\r>",e.exchange("0901"))
            assertEquals("490001FEFE0000\r>",e.exchange("0900"))
            val vin=e.exchange("0902").removeSuffix("\r>").split("\r")
            assertEquals(5,vin.size)
            assertEquals("49020100000031",vin.first())
            assertEquals("1G1ZZZZZ0C0000001",vin.joinToString(""){it.drop(6)}
                .drop(6).chunked(2).map{it.toInt(16).toChar()}.joinToString(""))
            assertEquals("43030000000000\r>",e.exchange("03",OwnerSimParameters(engineDtc=true)))
            assertEquals("480000E0000000\r>",e.exchange("08000000000000"))
            assertEquals("NO DATA\r>",e.exchange("0803"))
            assertEquals("NO DATA\r>",e.exchange("04"))
            e.exchange("ATH1")
            val line=e.exchange("010C").removeSuffix("\r>")
            val b=line.chunked(2).map{it.toInt(16)}
            assertEquals(8,b.size)
            assertEquals(if(protocol==1)0x41 else if(protocol<=3)0x48 else 0x84,b.first())
            assertEquals(listOf(0x41,12,12,128),b.subList(3,b.lastIndex))
            val check=if(protocol>=3)b.dropLast(1).sum() and 255 else {
                var crc=255
                for(byte in b.dropLast(1)){crc=crc xor byte;repeat(8){crc=((crc shl 1) xor (if(crc and 128!=0)0x1D else 0)) and 255}}
                crc xor 255
            }
            assertEquals(check,b.last())
            assertEquals("?\r>",e.exchange("ATSH7E0"))
        }
        assertEquals("OK\r>",e.exchange("ATSP0"))
        assertTrue(e.exchange("010C").startsWith("7E8"))
    }

    @Test fun historicalAndCanMonitoringAndFreezeFramesAreDistinct(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0")
        for(protocol in 1..9){
            e.exchange("ATSP$protocol")
            val p=OwnerSimParameters(engineDtc=true,rpm=2000,coolant=120,speed=100)
            assertEquals("4202000300\r>",e.exchange("020200",p))
            assertEquals("42000048180000\r>",e.exchange("020000",p))
            assertEquals("42050082\r>",e.exchange("020500",p))
            assertEquals("420C000C80\r>",e.exchange("020C00",p))
            assertEquals("420D0000\r>",e.exchange("020D00",p))
            assertEquals("NO DATA\r>",e.exchange("020501",p))
            assertEquals("NO DATA\r>",e.exchange("020500",p.copy(engineDtc=false)))
            assertEquals("411301\r>",e.exchange("0113",p))
            if(protocol<=5){
                assertEquals("45000188000000\r>",e.exchange("050001",p))
                assertEquals("4501015A\r>",e.exchange("050101",p))
                assertEquals("450501283264\r>",e.exchange("050501",p))
                assertEquals("46008000000000\r>",e.exchange("0600",p))
                assertEquals("46010100010002\r>",e.exchange("0601",p))
            }else{
                assertEquals("NO DATA\r>",e.exchange("050001",p))
                assertEquals("460080000000\r>",e.exchange("0600",p))
                assertEquals("00A\r0: 460101240064\r1: 000000C8\r>",e.exchange("0601",p))
            }
        }
        val diesel=OwnerElmFixture(true)
        diesel.exchange("ATE0");diesel.exchange("ATS0");diesel.exchange("ATSP3")
        assertEquals("NO DATA\r>",diesel.exchange("0113"))
        assertEquals("NO DATA\r>",diesel.exchange("050001"))
    }

    @Test fun summaryCountsOnlyExplicitPrefixesNotInferredRoutines(){
        var s=OwnerSimCommandSummary()
        for(raw in listOf("08 00","08001","0802","0803","08030000000000","0801","0820","",
            "3101E003","ATSH7E0","080Z","  ","080"))s=s.observe(raw)
        assertEquals(13,s.commands)
        assertEquals(2,s.repeats)
        assertEquals(2,s.inventory)
        assertEquals(1,s.tid01)
        assertEquals(1,s.tid02)
        assertEquals(2,s.tid03)
        assertEquals(1,s.other08)
        s=s.reply("0802\rNO DATA\r>").reply("?\r>").reply("4800E0000000\r>")
        assertEquals(2,s.unhandledResponses)
    }

    @Test fun unsupportedInterfaceAndBusCannotStartOrReplaceCapture(){
        val simulator=OwnerObdSimulator(0)
        try{
            for(mode in OwnerSimTransportMode.entries){
                assertTrue(OwnerSimInterface.ELM327.permits(mode,OwnerSimBus.KLINE_ISO9141))
                for(profile in OwnerSimInterface.entries.filter{!it.implemented}){
                    assertFalse(profile.permits(mode,OwnerSimBus.CAN11_500))
                    assertFalse(simulator.prepare(false,{true},interfaceProfile=profile))
                }
                for(bus in OwnerSimBus.entries.filter{!it.implemented}){
                    assertFalse(OwnerSimInterface.ELM327.permits(mode,bus))
                    assertFalse(simulator.prepare(false,{true},bus=bus))
                }
            }
            assertTrue(simulator.prepare(false,{true},bus=OwnerSimBus.KLINE_KWP_FAST))
            assertEquals(OwnerSimBus.KLINE_KWP_FAST,simulator.state.value.bus)
            assertTrue(simulator.startPrepared(false){true})
            await{simulator.state.value.status==OwnerObdSimulator.Status.LISTENING}
            assertTrue(requireNotNull(simulator.exportText{true}).contains("INTERFACE=ELM327\tBUS=KLINE_KWP_FAST"))
            simulator.stop()
            val id=simulator.state.value.captureId
            assertFalse(simulator.prepare(false,{true},interfaceProfile=OwnerSimInterface.J2534,bus=OwnerSimBus.SW_CAN))
            assertEquals(id,simulator.state.value.captureId)
        }finally{simulator.stop(clear=true)}
    }

    @Test fun fixedBusSurvivesAdapterResetAndRejectsOtherProtocolSelections(){
        for(bus in OwnerSimBus.entries.filter{it.elmProtocol!=null}){
            val fixture=OwnerElmFixture(false,bus)
            fixture.exchange("ATE0")
            assertEquals("A"+bus.initialProtocol+"\r>",fixture.exchange("ATDPN"))
            for(number in 1..9)assertEquals(if(bus.accepts(number))"OK\r>" else "?\r>",fixture.exchange("ATSP$number"))
            assertEquals("OK\r>",fixture.exchange("ATSP0"))
            assertEquals("A"+bus.initialProtocol+"\r>",fixture.exchange("ATDPN"))
            fixture.exchange("ATZ");fixture.exchange("ATE0")
            assertEquals("A"+bus.initialProtocol+"\r>",fixture.exchange("ATDPN"))
        }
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
            assertEquals(300,state.commandSummary.commands)
            assertTrue(saved.contains("COMMANDS=300;"))
            assertEquals(state.recordCount,saved.lineSequence().count{it.matches(Regex("[0-9]+\\t.*"))})
            assertTrue(server.start(false,allowed::get))
            assertNotEquals(id,server.state.value.captureId)
            assertNull(server.exportText(id,allowed::get))
        }finally{server.stop(clear=true)}
    }

    @Test fun privateWifiPolicyRejectsPublicLoopbackAndDifferentSubnets(){
        fun ip(s:String)=InetAddress.getByName(s)
        val local=ip("192.168.10.5")
        assertTrue(OwnerSimIpv4.admits(local,ip("192.168.10.200"),24))
        assertFalse(OwnerSimIpv4.admits(local,ip("192.168.11.1"),24))
        assertTrue(OwnerSimIpv4.admits(local,ip("192.168.11.1"),23))
        for(s in listOf("127.0.0.1","8.8.8.8","169.254.1.1","100.64.1.1","172.32.0.1","::1"))
            assertFalse(OwnerSimIpv4.privateAddress(ip(s)))
        for(s in listOf("10.0.0.1","172.16.0.1","172.31.255.254","192.168.1.1"))
            assertTrue(OwnerSimIpv4.privateAddress(ip(s)))
        assertFalse(OwnerSimIpv4.sameSubnet(local,local,0))
        assertFalse(OwnerSimIpv4.sameSubnet(local,local,33))
    }

    @Test fun selectedTransportLossClosesBlockingAcceptAndKeepsCapture(){
        val simulator=OwnerObdSimulator(0)
        val available=AtomicBoolean(true)
        val entered=CountDownLatch(1)
        val closed=CountDownLatch(1)
        val transport=object:OwnerSimTransport{
            override val mode=OwnerSimTransportMode.BLUETOOTH
            override val address="SPP"
            override fun available()=available.get()
            override fun open(port:Int)=object:OwnerSimListener{
                override val port=0
                override fun close(){closed.countDown()}
                override fun accept():OwnerSimClient?{
                    entered.countDown()
                    closed.await(3,TimeUnit.SECONDS)
                    throw java.io.IOException("closed")
                }
            }
        }
        try{
            assertTrue(simulator.prepare(true,{true},transport))
            assertTrue(simulator.startPrepared(true){true})
            assertTrue(entered.await(3,TimeUnit.SECONDS))
            assertEquals(OwnerSimTransportMode.BLUETOOTH,simulator.state.value.transportMode)
            assertEquals(0,simulator.state.value.port)
            simulator.transportUnavailable(OwnerSimTcpTransport.loopback())
            assertTrue(simulator.state.value.active)
            available.set(false)
            simulator.transportUnavailable(transport)
            assertEquals(OwnerObdSimulator.Status.ERROR,simulator.state.value.status)
            assertTrue(closed.await(1,TimeUnit.SECONDS))
            assertTrue(requireNotNull(simulator.exportText{true}).contains("TRANSPORT=BLUETOOTH"))
            assertFalse(simulator.prepare(true,{true},transport))
            assertTrue(simulator.start(false){true})
            await{simulator.state.value.status==OwnerObdSimulator.Status.LISTENING}
            simulator.transportUnavailable(transport)
            assertTrue(simulator.state.value.active)
        }finally{simulator.stop(clear=true)}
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

    @Test fun streamCompletionAndClientDisconnectHaveSeparateEvidence(){
        val server=OwnerObdSimulator(0)
        try{
            assertTrue(server.start(false){true})
            await{server.state.value.status==OwnerObdSimulator.Status.LISTENING}
            Socket("127.0.0.1",server.state.value.port).use{client->
                client.soTimeout=2000
                client.getOutputStream().write("ATI\r".toByteArray())
                val input=client.getInputStream()
                var b:Int
                do{b=input.read();assertTrue(b>=0)}while(b!='>'.code)
                client.getOutputStream().write("010".toByteArray())
                client.shutdownOutput()
            }
            await{server.state.value.rows.any{it.contains("\tCLIENT_DISCONNECTED\t")}}
            val saved=requireNotNull(server.exportText{true})
            assertTrue(saved.contains("SCHEMA=6"))
            val names=saved.lineSequence().filter{it.firstOrNull()?.isDigit()==true}
                .map{it.split('\t')[3]}.toList()
            assertEquals(listOf("FIXTURE_INITIAL","CLIENT_CONNECTED","RX_COMMAND","TX_INTENT",
                "TX_STREAM_WRITTEN","RX_INCOMPLETE","CLIENT_DISCONNECTED"),names)
            assertTrue(saved.contains("\tRX_INCOMPLETE\t303130"))
        }finally{server.stop(clear=true)}
    }

    @Test fun failedStreamWriteIsNotReportedAsCompletionAndListenerSurvives(){
        val simulator=OwnerObdSimulator(0)
        val accepted=AtomicBoolean(false)
        val transport=object:OwnerSimTransport{
            override val mode=OwnerSimTransportMode.BLUETOOTH
            override val address="SPP"
            override fun available()=true
            override fun open(port:Int)=object:OwnerSimListener{
                override val port=0
                override fun close(){}
                override fun accept():OwnerSimClient?{
                    if(!accepted.compareAndSet(false,true)){Thread.sleep(10);return null}
                    return object:OwnerSimClient{
                        override val input=java.io.ByteArrayInputStream("ATI\r".toByteArray())
                        override val output=object:java.io.OutputStream(){
                            override fun write(b:Int){throw java.io.IOException("fixture write failure")}
                        }
                        override fun close(){}
                    }
                }
            }
        }
        try{
            assertTrue(simulator.prepare(false,{true},transport))
            assertTrue(simulator.startPrepared(false){true})
            await{simulator.state.value.status==OwnerObdSimulator.Status.LISTENING&&
                simulator.state.value.rows.any{it.contains("\tCLIENT_DISCONNECTED\t")}}
            val saved=requireNotNull(simulator.exportText{true})
            assertTrue(saved.contains("\tTX_INTENT\t"))
            assertTrue(saved.contains("\tTX_STREAM_ERROR\t"))
            assertFalse(saved.contains("\tTX_STREAM_WRITTEN\t"))
        }finally{simulator.stop(clear=true)}
    }


    @Test fun canMode09NamesAreAdvertisedAndAttributedToTheCorrectSyntheticEcu(){
        val e=OwnerElmFixture(false)
        val p=OwnerSimParameters(transmission=true)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATH1")
        for(protocol in 6..9){
            e.exchange("ATSP$protocol")
            val engine=if(protocol%2==0)"7E8" else "18DAF110"
            val tcm=if(protocol%2==0)"7E9" else "18DAF111"
            assertEquals(engine+"064900554BC000\r"+tcm+"06490000400000\r>",e.exchange("0900",p))
            val engineRows=listOf("1017490A0145434D","21312D53494D554C","2241544544204543","234D0000")
            val tcmRows=listOf("1017490A0154434D","21312D53494D554C","2241544544205443","234D0000")
            val engineText=engineRows.joinToString("\r"){engine+it}
            val tcmText=tcmRows.joinToString("\r"){tcm+it}
            assertEquals(engineText+"\r"+tcmText+"\r>",e.exchange("090A",p))
            assertEquals(engineText+"\r>",e.exchange("090A",p.copy(transmission=false)))
            e.exchange("ATCRA$tcm")
            assertEquals(tcmText+"\r>",e.exchange("090A",p))
            assertEquals("?\r>",e.exchange("090A1",p))
        }
        e.exchange("ATSP3");e.exchange("ATH0")
        assertEquals("490001FFDE0000\r>",e.exchange("0900",p))
        assertEquals("490A0145434D31\r490A022D53494D\r490A03554C4154\r490A0445442045\r490A05434D0000\r>",e.exchange("090A",p))
    }


    @Test fun performanceFixturesExerciseRealMode09DecoderAcrossCanAndLegacy(){
        for(diesel in listOf(false,true)){
            val e=OwnerElmFixture(diesel)
            e.exchange("ATE0");e.exchange("ATS0")
            val type=if(diesel)11 else 8
            val request=if(diesel)"090B" else "0908"
            val other=if(diesel)"0908" else "090B"
            val count=if(diesel)18 else 16
            val decoder=com.camarodiag.gen5.data.obd.ObdJ1979ExtendedVehicleInfo
            for(protocol in 1..9){
                assertEquals("OK\r>",e.exchange("ATSP$protocol"))
                val response=e.exchange(request).removeSuffix("\r>").split("\r")
                val actual=if(protocol<=5){
                    assertEquals(if(diesel)"490709\r>" else "490708\r>",e.exchange("0907"))
                    decoder.legacy(type,count/2,response.map{row->row.chunked(2).map{it.toInt(16)}})
                }else{
                    assertEquals(if(diesel)"4900546BC000\r>" else "4900554BC000\r>",e.exchange("0900"))
                    val hex=response.drop(1).joinToString(""){it.substringAfter(": ")}
                    assertEquals(3+count*2,response.first().toInt(16))
                    decoder.can(type,hex.chunked(2).map{it.toInt(16)})
                }
                val record=requireNotNull(actual)
                assertEquals(count,record.counterCount)
                assertEquals(40000,record.generalDenominator)
                assertEquals(120,record.ignitionCycles)
                assertEquals(2.0,requireNotNull(record.monitors.first().ratio),0.0)
                assertNull(record.monitors[1].ratio)
                assertEquals("NO DATA\r>",e.exchange(other))
            }
        }
    }


    @Test fun wildcardReceiveFilterAndAutoReceiveResetKeepPhysicalRouting(){
        val e=OwnerElmFixture(false)
        val p=OwnerSimParameters(transmission=true,speed=60)
        e.exchange("ATE0");e.exchange("ATS0");e.exchange("ATH1")
        for(protocol in 6..9){
            val extended=protocol%2==1
            val engine=if(extended)"18DAF110" else "7E8"
            val tcm=if(extended)"18DAF111" else "7E9"
            e.exchange("ATSP$protocol")
            val wildcard=if(extended)"18DAF11X" else "7EX"
            assertEquals("T:00 R:00\r>",e.exchange("ATCS"))
            assertEquals("OK\r>",e.exchange("ATCRA$wildcard"))
            assertEquals(engine+"03410D3C\r"+tcm+"03410D3C\r>",e.exchange("010D",p))
            assertEquals("OK\r>",e.exchange("ATCRA$tcm"))
            assertEquals(tcm+"03410D3C\r>",e.exchange("010D",p))
            assertEquals("?\r>",e.exchange(if(extended)"ATCRA28DAF11X" else "ATCRA8EX"))
            assertEquals(tcm+"03410D3C\r>",e.exchange("010D",p))
            assertEquals("OK\r>",e.exchange("ATAR"))
            assertEquals(engine+"03410D3C\r"+tcm+"03410D3C\r>",e.exchange("010D",p))
            e.exchange("ATSH"+(if(extended)"18DA10F1" else "7E0"))
            assertEquals("OK\r>",e.exchange("ATCRA$wildcard"))
            assertEquals(engine+"03410D3C\r>",e.exchange("010D",p))
        }
        e.exchange("ATSP3")
        assertEquals("?\r>",e.exchange("ATCS"))
        assertEquals("?\r>",e.exchange("ATCRA7EX"))
        assertEquals("OK\r>",e.exchange("ATAR"))
    }

    @Test fun oversizePrefixIsRecordedExactlyOnceAndListenerRemainsUsable(){
        val simulator=OwnerObdSimulator(0)
        try{
            assertTrue(simulator.start(false){true})
            await{simulator.state.value.status==OwnerObdSimulator.Status.LISTENING}
            Socket("127.0.0.1",simulator.state.value.port).use{client->
                client.soTimeout=2000
                client.getOutputStream().write("A".repeat(513).toByteArray())
                assertEquals(-1,client.getInputStream().read())
            }
            await{simulator.state.value.status==OwnerObdSimulator.Status.LISTENING&&
                simulator.state.value.rows.any{it.contains("\tCLIENT_DISCONNECTED\t")}}
            val saved=requireNotNull(simulator.exportText{true})
            val rows=saved.lineSequence().filter{it.contains("\tRX_OVERSIZE_PREFIX\t")}.toList()
            assertEquals(1,rows.size)
            assertEquals("41".repeat(513),rows.single().substringAfterLast('\t'))
            assertFalse(saved.contains("\tRX_INCOMPLETE\t"))
            assertFalse(saved.contains("\tTX_INTENT\t"))
            Socket("127.0.0.1",simulator.state.value.port).use{client->
                client.soTimeout=2000
                client.getOutputStream().write("ATI\r".toByteArray())
                val received=StringBuilder()
                while(!received.endsWith(">")){
                    val b=client.getInputStream().read();assertTrue(b>=0);received.append(b.toChar())
                }
                assertTrue(received.contains("ELM327"))
            }
        }finally{simulator.stop(clear=true)}
    }


    @Test fun injectedFaultsAreReversibleAndDoNotAlterAdapterConfiguration(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0")
        for(protocol in 1..9){
            assertEquals("OK\r>",e.exchange("ATSP$protocol"))
            for(fault in OwnerSimFault.entries.filter{it!=OwnerSimFault.NONE}){
                val p=OwnerSimParameters(rpm=1500,transmission=true,fault=fault)
                assertEquals(fault.response+"\r>",e.exchange("010C",p))
                assertEquals(fault.response+"\r>",e.exchange("",p))
                assertEquals(fault.response+"\r>",e.exchange("0802",p))
                assertEquals("$protocol\r>",e.exchange("ATDPN",p))
                assertEquals("?\r>",e.exchange("INVALID",p))
                assertEquals("410C1770\r>",e.exchange("010C",p.copy(fault=OwnerSimFault.NONE)))
                assertEquals("NO DATA\r>",e.exchange("0802",p.copy(fault=OwnerSimFault.NONE)))
            }
        }
        var summary=OwnerSimCommandSummary()
        for(fault in OwnerSimFault.entries.filter{it!=OwnerSimFault.NONE}){
            summary=summary.reply(fault.response+"\r>")
        }
        assertEquals(4,summary.unhandledResponses)
    }

    @Test fun liveSyntheticAdmissionChangesAreCapturedAndNeverEnableMutation(){
        val sim=OwnerObdSimulator(0)
        try{
            assertTrue(sim.start(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            val id=sim.state.value.captureId
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                fun request(command:String):String{
                    socket.getOutputStream().write((command+"\r").toByteArray())
                    val out=StringBuilder()
                    while(!out.endsWith(">")){
                        val b=socket.getInputStream().read();assertTrue(b>=0);out.append(b.toChar())
                    }
                    return out.toString()
                }
                request("ATE0");request("ATS0");request("ATSH7E0")
                assertEquals("62123601\r>",request("221236"))
                assertFalse(sim.updateParameters(OwnerSimParameters(labAdmission=false)){false})
                assertTrue(sim.state.value.parameters.labAdmission)
                assertTrue(sim.updateParameters(OwnerSimParameters(labAdmission=false)){true})
                assertEquals("62123600\r>",request("221236"))
                assertEquals("NO DATA\r>",request("3BA101"))
                assertEquals("NO DATA\r>",request("2E123401"))
                assertEquals("NO DATA\r>",request("AE6301"))
                assertEquals("62123400\r>",request("221234"))
                assertEquals("62123500\r>",request("221235"))
                assertTrue(sim.updateParameters(OwnerSimParameters()){true})
                assertEquals("62123601\r>",request("221236"))
                assertEquals(id,sim.state.value.captureId)
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            val changes=capture.lineSequence().filter{it.contains("\tFIXTURE_CHANGE\t")}
                .map{it.substringAfterLast('\t').chunked(2).map{b->b.toInt(16).toChar()}.joinToString("")}.toList()
            assertEquals(2,changes.size)
            assertTrue(changes[0].endsWith(";LAB_ADMISSION=false"))
            assertTrue(changes[1].endsWith(";LAB_ADMISSION=true"))
        }finally{sim.stop(clear=true)}
    }

    @Test fun liveFaultSelectionIsRecordedWithoutRestartingListener(){
        val sim=OwnerObdSimulator(0)
        try{
            assertTrue(sim.start(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            val id=sim.state.value.captureId
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                fun request(command:String):String{
                    socket.getOutputStream().write((command+"\r").toByteArray())
                    val out=StringBuilder()
                    while(!out.endsWith(">")){
                        val b=socket.getInputStream().read();assertTrue(b>=0);out.append(b.toChar())
                    }
                    return out.toString()
                }
                assertEquals("ATE0\rOK\r>",request("ATE0"))
                assertEquals("OK\r>",request("ATS0"))
                assertTrue(sim.updateParameters(OwnerSimParameters(fault=OwnerSimFault.BUS_ERROR)){true})
                assertEquals("BUS ERROR\r>",request("010C"))
                assertTrue(sim.updateParameters(OwnerSimParameters()){true})
                assertEquals("410C0C80\r>",request("010C"))
                assertEquals(id,sim.state.value.captureId)
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            val changes=capture.lineSequence().filter{it.contains("\tFIXTURE_CHANGE\t")}
                .map{it.substringAfterLast('\t').chunked(2).map{b->b.toInt(16).toChar()}.joinToString("")}.toList()
            assertEquals(2,changes.size)
            assertTrue(changes[0].contains(";FAULT=BUS_ERROR;"))
            assertTrue(changes[1].contains(";FAULT=NONE;"))
        }finally{sim.stop(clear=true)}
    }


    @Test fun stnSubsetIsDistinctFromElmAndRespectsFixedBus(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0")
        for(command in listOf("STI","STDI","STMFR","STP33","STPR","STPBRR"))
            assertEquals("?\r>",e.exchange(command))
        val s=OwnerElmFixture(false,interfaceProfile=OwnerSimInterface.STN)
        s.exchange("ATE0");s.exchange("ATS0")
        assertEquals("STN SIMULATION ONLY\r>",s.exchange("STI"))
        assertEquals("CamaroDiag virtual STN interface\r>",s.exchange("STDI"))
        assertEquals("CamaroDiag\r>",s.exchange("STMFR"))
        assertEquals("?\r>",s.exchange("STPBRR"))
        val presets=listOf(11,12,22,24,25,33,34,35,36)
        val rates=listOf(41600,10400,10400,10400,10400,500000,500000,250000,250000)
        for((i,preset) in presets.withIndex()){
            assertEquals("OK\r>",s.exchange("STP$preset"))
            assertEquals("$preset\r>",s.exchange("STPR"))
            assertEquals("${rates[i]}\r>",s.exchange("STPBRR"))
            assertEquals("${i+1}\r>",s.exchange("ATDPN"))
            assertEquals("410C0C80\r>",s.exchange("010C"))
            for(cmd in listOf("STP31","STP32","STP51","STP63","STPBR125000","STSN","STSDI TEST","STPX","STSLX")){
                assertEquals("?\r>",s.exchange(cmd))
                assertEquals("$preset\r>",s.exchange("STPR"))
            }
            assertEquals("NO DATA\r>",s.exchange("0803"))
        }
        val fixed=OwnerElmFixture(false,OwnerSimBus.CAN29_500,OwnerSimInterface.STN)
        fixed.exchange("ATE0")
        assertEquals("?\r>",fixed.exchange("STP33"))
        assertEquals("OK\r>",fixed.exchange("STP34"))
        assertEquals("34\r>",fixed.exchange("STPR"))
        fixed.exchange("ATZ");fixed.exchange("ATE0")
        assertEquals("?\r>",fixed.exchange("STP35"))
        assertEquals("A7\r>",fixed.exchange("ATDPN"))
    }

    @Test fun selectedStnInterfaceReachesNetworkSessionAndCapture(){
        val sim=OwnerObdSimulator(0)
        try{
            assertTrue(sim.prepare(false,{true},interfaceProfile=OwnerSimInterface.STN))
            assertTrue(sim.startPrepared(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                socket.getOutputStream().write("STI\r".toByteArray())
                val out=StringBuilder()
                while(!out.endsWith(">")){
                    val b=socket.getInputStream().read();assertTrue(b>=0);out.append(b.toChar())
                }
                assertEquals("STI\rSTN SIMULATION ONLY\r>",out.toString())
            }
            sim.stop()
            assertTrue(requireNotNull(sim.exportText{true}).contains("INTERFACE=STN\t"))
        }finally{sim.stop(clear=true)}
    }


    private fun readPrompt(socket:Socket):String{
        val out=StringBuilder()
        while(!out.endsWith(">")){
            val b=socket.getInputStream().read();assertTrue(b>=0);out.append(b.toChar())
        }
        return out.toString()
    }

    @Test fun delayedRepliesUseCapturedParametersAndPreserveRequestOrder(){
        val sim=OwnerObdSimulator(0)
        try{
            assertTrue(sim.start(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            assertFalse(sim.updateParameters(OwnerSimParameters(delayMs=-1)){true})
            assertFalse(sim.updateParameters(OwnerSimParameters(delayMs=10001)){true})
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=4000
                socket.getOutputStream().write("ATE0\rATS0\r".toByteArray())
                assertEquals("ATE0\rOK\r>",readPrompt(socket))
                assertEquals("OK\r>",readPrompt(socket))
                assertTrue(sim.updateParameters(OwnerSimParameters(rpm=1500,delayMs=600)){true})
                val start=System.nanoTime()
                socket.getOutputStream().write("010C\r".toByteArray())
                await{sim.state.value.rows.any{it.contains("\tTX_DELAY_MS\t")}}
                assertTrue(sim.updateParameters(OwnerSimParameters(rpm=2000)){true})
                socket.getOutputStream().write("010C\r".toByteArray())
                assertEquals("410C1770\r>",readPrompt(socket))
                assertTrue((System.nanoTime()-start)/1_000_000L>=550)
                assertEquals("410C1F40\r>",readPrompt(socket))
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            assertTrue(capture.contains("\tTX_DELAY_MS\t363030"))
        }finally{sim.stop(clear=true)}
    }

    @Test fun silenceDropsBeforeDispatchAndDisconnectAllowsFreshSession(){
        val sim=OwnerObdSimulator(0)
        try{
            assertTrue(sim.start(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            val port=sim.state.value.port
            val id=sim.state.value.captureId
            Socket("127.0.0.1",port).use{socket->
                socket.soTimeout=200
                assertTrue(sim.updateParameters(OwnerSimParameters(linkFault=OwnerSimLinkFault.SILENT)){true})
                socket.getOutputStream().write("ATE0\r".toByteArray())
                await{sim.state.value.rows.any{it.contains("\tRX_DROPPED\t")}}
                try{socket.getInputStream().read();fail("silence emitted bytes")}
                catch(_:java.net.SocketTimeoutException){}
                assertTrue(sim.updateParameters(OwnerSimParameters()){true})
                socket.soTimeout=3000
                socket.getOutputStream().write("ATI\r".toByteArray())
                assertEquals("ATI\rELM327 v1.5\r>",readPrompt(socket))
                assertTrue(sim.updateParameters(OwnerSimParameters(linkFault=OwnerSimLinkFault.DISCONNECT)){true})
                socket.getOutputStream().write("010C\r".toByteArray())
                assertEquals(-1,socket.getInputStream().read())
            }
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            assertEquals(id,sim.state.value.captureId)
            assertTrue(sim.updateParameters(OwnerSimParameters()){true})
            Socket("127.0.0.1",port).use{socket->
                socket.soTimeout=3000
                socket.getOutputStream().write("ATI\r".toByteArray())
                assertEquals("ATI\rELM327 v1.5\r>",readPrompt(socket))
            }
            sim.stop()
            val capture=requireNotNull(sim.exportText{true})
            assertTrue(capture.contains("\tCLIENT_DISCONNECT_INJECTED\t"))
            assertTrue(capture.contains("\tRX_DROPPED\t"))
            assertTrue(capture.contains("DROPPED_REQUESTS=1;INJECTED_DISCONNECTS=1"))
            assertEquals(1,sim.state.value.commandSummary.droppedRequests)
            assertEquals(1,sim.state.value.commandSummary.injectedDisconnects)
            assertEquals(0,sim.state.value.commandSummary.unhandledResponses)
        }finally{sim.stop(clear=true)}
    }

    @Test fun stopCancelsDelayedReplyAndDoesNotContaminateNewSession(){
        val sim=OwnerObdSimulator(0)
        try{
            assertTrue(sim.start(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            assertTrue(sim.updateParameters(OwnerSimParameters(delayMs=10000)){true})
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                socket.getOutputStream().write("ATI\r".toByteArray())
                await{sim.state.value.rows.any{it.contains("\tTX_DELAY_MS\t")}}
                sim.stop()
                assertEquals(-1,socket.getInputStream().read())
            }
            assertFalse(requireNotNull(sim.exportText{true}).contains("\tTX_STREAM_WRITTEN\t"))
            assertTrue(sim.start(false){true})
            await{sim.state.value.status==OwnerObdSimulator.Status.LISTENING}
            Socket("127.0.0.1",sim.state.value.port).use{socket->
                socket.soTimeout=2000
                socket.getOutputStream().write("ATI\r".toByteArray())
                assertEquals("ATI\rELM327 v1.5\r>",readPrompt(socket))
            }
        }finally{sim.stop(clear=true)}
    }


    @Test fun remainingVehicleInfoFixturesExerciseActualDecoder(){
        val e=OwnerElmFixture(false)
        e.exchange("ATE0");e.exchange("ATS0")
        val decoder=com.camarodiag.gen5.data.obd.ObdJ1979ExtendedVehicleInfo
        for(protocol in 1..9){
            assertEquals("OK\r>",e.exchange("ATSP$protocol"))
            for((type,expected) in listOf(13 to "SIM-ECU-0001",15 to "SIM-REG-0001")){
                val command="09%02X".format(type)
                val response=e.exchange(command).removeSuffix("\r>").split("\r")
                val actual=if(protocol<=5){
                    assertEquals("49%02X05\r>".format(type-1),e.exchange("09%02X".format(type-1)))
                    decoder.legacy(type,5,response.map{row->row.chunked(2).map{it.toInt(16)}})
                }else{
                    assertEquals("014",response.first())
                    decoder.can(type,response.drop(1).joinToString(""){it.substringAfter(": ")}.chunked(2).map{it.toInt(16)})
                }
                assertEquals(listOf(expected),actual?.values)
            }
            for((type,expected) in listOf(16 to "2",17 to "GTR_001.002",18 to "2390")){
                val raw=e.exchange("09%02X".format(type)).removeSuffix("\r>")
                if(protocol<=5){assertEquals("NO DATA",raw);continue}
                val hex=if(raw.contains(": "))raw.split("\r").drop(1).joinToString(""){it.substringAfter(": ")} else raw
                assertEquals(listOf(expected),decoder.can(type,hex.chunked(2).map{it.toInt(16)})?.values)
            }
        }
    }


    @Test fun lostTransportDuringReplyDelayClosesClientBeforeSending(){
        val simulator=OwnerObdSimulator(0)
        val available=AtomicBoolean(true)
        val accepted=AtomicBoolean(false)
        val received=java.io.ByteArrayOutputStream()
        val configured=CountDownLatch(1)
        val transport=object:OwnerSimTransport{
            override val mode=OwnerSimTransportMode.BLUETOOTH
            override val address="SPP"
            override fun available()=available.get()
            override fun open(port:Int)=object:OwnerSimListener{
                override val port=0
                override fun close(){}
                override fun accept():OwnerSimClient?{
                    if(!accepted.compareAndSet(false,true)){Thread.sleep(10);return null}
                    // Give the test time to configure the existing reply delay.
                    check(configured.await(3,TimeUnit.SECONDS))
                    return object:OwnerSimClient{
                        override val input=java.io.ByteArrayInputStream("ATI\r".toByteArray())
                        override val output:java.io.OutputStream=received
                        override fun close(){}
                    }
                }
            }
        }
        try{
            assertTrue(simulator.prepare(false,{true},transport))
            assertTrue(simulator.startPrepared(false){true})
            await{simulator.state.value.status==OwnerObdSimulator.Status.LISTENING}
            assertTrue(simulator.updateParameters(OwnerSimParameters(delayMs=1000)){true})
            configured.countDown()
            await{simulator.state.value.rows.any{it.contains("\tTX_DELAY_MS\t")}}
            available.set(false)
            await{simulator.state.value.status==OwnerObdSimulator.Status.ERROR}
            assertEquals(0,received.size())
            val report=requireNotNull(simulator.exportText{true})
            assertTrue(report.contains("\tTX_INTENT\t"))
            assertFalse(report.contains("\tTX_STREAM_WRITTEN\t"))
        }finally{simulator.stop(clear=true)}
    }
}
