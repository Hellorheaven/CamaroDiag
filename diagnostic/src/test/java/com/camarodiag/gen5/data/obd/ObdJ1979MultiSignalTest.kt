package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdJ1979MultiSignalTest {
    private fun data(hex:String)=hex.chunked(2).map { it.toInt(16) }

    @Test fun laterEvapCatalystAndBatteryRecordsPreserveIndependentSignals() {
        val fixtures=listOf(
            Triple(0xCE,data("0F80007FFF0000FFFF"),listOf(-8.192,65.534,0.0,-0.002)),
            Triple(0xCF,data("0F00000190FFFF03E8"),listOf(-40.0,0.0,6513.5,60.0)),
            Triple(0xD0,data("07FFFF00640001"),listOf(65535.0,10.0,0.1)),
            Triple(0xD1,data("0064FFFF"),listOf(5.0,3276.75)),
            Triple(0xD2,data("03FF00"),listOf(100.0,0.0)),
            Triple(0xD4,data("FFF0BDC0"),listOf(-3.6)),
            Triple(0xD9,data("FFFFFFFF"),listOf(4294967.295)),
            Triple(0xDA,data("FFF0BDC0"),listOf(-3600.0))
        )
        val masks=mapOf(0xCE to 15,0xCF to 15,0xD0 to 7,0xD2 to 3)
        for((pid,raw,expected) in fixtures){
            val all=ObdJ1979MultiSignal.decodeData(pid,raw)!!
            assertEquals(expected.size,all.size)
            all.forEachIndexed { i,s -> assertEquals(expected[i],s.number,1e-8) }
            assertTrue(SafeObdRequestPolicy.acceptsMode01Data(pid,raw))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,raw.dropLast(1)))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,raw+0))
            masks[pid]?.let { allowed ->
                for(mask in 0..255){
                    val candidate=ObdJ1979MultiSignal.decodeData(pid,listOf(mask)+raw.drop(1))
                    if(mask and allowed.inv()!=0)assertNull(candidate)
                    else assertEquals(all.filterIndexed { i,_->mask and (1 shl i)!=0 },candidate)
                }
            }
        }
        assertEquals(4294967295L,ObdJ1979MultiSignal.decodeData(0xD9,data("FFFFFFFF"))!!.single().rawEncoded)
    }

    @Test fun laterEngineFuelCellDoserAndAecdRecords() {
        val fixtures=listOf(
            Triple(0xD3,data("FFFFFFFF"),listOf(429496729.5)),
            Triple(0xD5,data("0F006407D0006400002710"),listOf(5.0,1.0,7.2,3.6)),
            Triple(0xD6,data("FFFF"),listOf(65535.0)),
            Triple(0xD7,data("07C8FE2710"),listOf(100.0,3.0)),
            Triple(0xDC,data("1F000000010000000200000003000000040000000500000006000000070000000800000009FFFFFFFF"),listOf(1.0,2.0,3.0,4.0,5.0,6.0,7.0,8.0,9.0,4294967295.0))
        )
        for((pid,raw,expected) in fixtures){
            val all=ObdJ1979MultiSignal.decodeData(pid,raw)!!
            assertEquals(expected.size,all.size)
            all.forEachIndexed { i,s -> assertEquals(expected[i],s.number,1e-8) }
            assertTrue(SafeObdRequestPolicy.acceptsMode01Data(pid,raw))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,raw.dropLast(1)))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,raw+0))
            val allowed=when(pid){0xD5->15;0xD7->7;0xDC->31;else->0}
            if(allowed!=0)for(mask in 0..255){
                val decoded=ObdJ1979MultiSignal.decodeData(pid,listOf(mask)+raw.drop(1))
                if(mask and allowed.inv()!=0)assertNull(decoded)
                else assertEquals(all.filterIndexed { i,_ ->
                    mask and (1 shl when(pid){0xD7->2*i;0xDC->i/2;else->i})!=0 },decoded)
            }
        }
        assertEquals(4294967295L,ObdJ1979MultiSignal.decodeData(0xDC,fixtures.last().second)!!.last().rawEncoded)
    }

    @Test fun downstreamOxygenAndExhaustPressureHaveIndependentSupport() {
        // A=FF; four 16-bit concentration words then four lambda words.
        val raw=listOf(255)+listOf(65535,0,32768,65535,8192,16384,0,65535)
            .flatMap { listOf(it shr 8,it and 255) }
        val expected=listOf(100.0,0.0,32768.0*100/65535,100.0,1.0,2.0,0.0,65535.0/8192)
        val all=ObdJ1979MultiSignal.decodeData(0xC9,raw)!!
        assertEquals(8,all.size)
        all.forEachIndexed { i,s -> assertEquals(expected[i],s.number,1e-10) }
        for(mask in 0..255){
            val payload=listOf(mask)+raw.drop(1)
            assertEquals(all.filterIndexed { i,_->mask and (1 shl i)!=0 },
                ObdJ1979MultiSignal.decodeData(0xC9,payload))
            assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0xC9,payload))
        }
        val pressure=ObdJ1979MultiSignal.decodeData(0xCB,listOf(3,255,255,0,100))!!
        assertEquals(listOf(655.35,1.0),pressure.map { it.number })
        for(mask in 0..255){
            val payload=listOf(mask,255,255,0,100)
            val actual=ObdJ1979MultiSignal.decodeData(0xCB,payload)
            if(mask>3)assertNull(actual)
            else assertEquals(pressure.filterIndexed { i,_->mask and (1 shl i)!=0 },actual)
        }
        for((pid,payload) in listOf(0xC9 to raw,0xCB to listOf(3,255,255,0,100))){
            assertNull(ObdJ1979MultiSignal.decodeData(pid,payload.dropLast(1)))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,payload+0))
        }
    }

    @Test fun eightElectricMotorChannelsRespectSupportAndSignedValues() {
        val words=listOf(0x8000,0xffff,0,1,0x7fff,0xfffe,100,0x8001)
        val raw=words.flatMap { listOf(it shr 8,it and 255) }
        val expected=listOf(-32768.0,-1.0,0.0,1.0,32767.0,-2.0,100.0,-32767.0)
        for(pid in listOf(0xCC,0xCD)){
            assertEquals(17,ObdJ1979MultiSignal.width(pid))
            val unit=if(pid==0xCC)"rpm" else "N·m"
            val kind=if(pid==0xCC)"speed" else "torque"
            for(mask in 0..255){
                val payload=listOf(mask)+raw
                val signals=ObdJ1979MultiSignal.decodeData(pid,payload)!!
                val selected=(0..7).filter { mask and (1 shl it)!=0 }
                assertEquals(selected.map { "electric-motor-"+('a'+it)+"-"+kind },signals.map { it.name })
                assertEquals(selected.map { expected[it] },signals.map { it.number })
                assertEquals(selected.map { words[it].toLong() },signals.map { it.rawEncoded })
                assertTrue(signals.all { it.unit==unit })
                assertTrue(SafeObdRequestPolicy.acceptsMode01Data(pid,payload))
            }
            assertNull(ObdJ1979MultiSignal.decodeData(pid,listOf(255)+raw.dropLast(1)))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,listOf(255)+raw+0))
        }
    }

    @Test fun laterAftertreatmentPidsDecodeOnlySupportedChannels() {
        val fixtures=listOf(
            Triple(0x95,data("0F27104E207530FFFF"),listOf(1.0,2.0,3.0,6.5535)),
            Triple(0x96,data("0704B0FF0064"),listOf(1.0,100.0,10.0)),
            Triple(0x97,data("032710FFFF"),listOf(1.0,6.5535)))
        for((pid,raw,expected) in fixtures){
            val all=ObdJ1979MultiSignal.decodeData(pid,raw)!!
            assertEquals(expected.size,all.size)
            all.forEachIndexed { i,signal -> assertEquals(expected[i],signal.number,1e-9) }
            for(mask in 0..255){
                val payload=listOf(mask)+raw.drop(1)
                val decoded=ObdJ1979MultiSignal.decodeData(pid,payload)
                if(mask>raw[0])assertNull(decoded)
                else assertEquals(all.filterIndexed { i,_->mask and (1 shl i)!=0 },decoded)
            }
            assertNull(ObdJ1979MultiSignal.decodeData(pid,raw.dropLast(1)))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,raw+0))
            assertTrue(SafeObdRequestPolicy.acceptsMode01Data(pid,raw))
        }
    }

    @Test fun reflashDistanceAndWarningLampsUseTheirOwnDefinitions() {
        for(value in listOf(0,1,32768,65535)){
            val signal=ObdJ1979MultiSignal.decodeData(0xC7,listOf(value shr 8,value and 255))!!.single()
            assertEquals("distance-since-module-reflash-or-replacement",signal.name)
            assertEquals("km",signal.unit)
            assertEquals(value.toDouble(),signal.number,0.0)
        }
        val codes=listOf("OFF","ON","BLINK","NOT_USED")
        for(raw in 0..255){
            val states=ObdJ1979Status.decodeData(0xC8,listOf(raw))!!
            assertEquals(listOf(4,2,0).map { codes[(raw shr it) and 3] },states.map{it.code})
            assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0xC8,listOf(raw)))
        }
        for(n in listOf(0,1,3))assertNull(ObdJ1979MultiSignal.decodeData(0xC7,List(n){0}))
        for(n in listOf(0,2))assertNull(ObdJ1979Status.decodeData(0xC8,List(n){0}))
        assertTrue(SafeObdRequestPolicy.acceptsMode01Data(0xC7,listOf(255,255)))
    }

    @Test fun laterHybridAndNoxDefinitionsDistinguishUnavailableFromZero() {
        val hybrid=ObdJ1979MultiSignal.decodeData(0x9A,data("0F056400FFF6"))!!
        assertEquals(listOf(400.0,-1.0),hybrid.map { it.number })
        assertEquals(listOf("CHARGE_DEPLETING","CHARGE_INCREASING"),
            ObdJ1979Status.decodeData(0x9A,data("0F056400FFF6"))!!.map { it.code })
        assertEquals("UNKNOWN",ObdJ1979Status.decodeData(0x9A,data("080600000000"))!!.single().code)
        assertTrue(ObdJ1979MultiSignal.decodeData(0x9A,data("080600000000"))!!.isEmpty())
        assertNull(ObdJ1979MultiSignal.decodeData(0x9A,data("100000000000")))
        for(pid in listOf(0x83,0xA1,0xA7,0xA8)){
            for(bit in 0..3){
                val record=listOf(1 shl bit)+List(8){0}
                val signal=ObdJ1979MultiSignal.decodeData(pid,record)!!.single()
                assertEquals(0.0,signal.number,0.0)
                val noResult=listOf((1 shl bit) or (1 shl (bit+4)))+List(8){255}
                assertTrue(ObdJ1979MultiSignal.decodeData(pid,noResult)!!.isEmpty())
                assertEquals("NO_RESULT",ObdJ1979Status.decodeData(pid,noResult)!!.single().code)
                assertEquals("AVAILABLE",ObdJ1979Status.decodeData(pid,record)!!.single().code)
            }
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(8){0}))
        }
        assertEquals("nox-concentration-bank-2-sensor-4",
            ObdJ1979MultiSignal.decodeData(0xA7,data("08000000000000FFFF"))!!.single().name)
    }

    @Test fun noxAvailabilityMaskKeepsIndependentSensors() {
        for (mask in 0..255) {
            val payload = listOf(mask) + List(8) { 0 }
            val signals = ObdJ1979MultiSignal.decodeData(0x83, payload)!!
            val states = ObdJ1979Status.decodeData(0x83, payload)!!
            val supported = (0..3).filter { mask and (1 shl it) != 0 }
            val available = supported.filter { mask and (1 shl (it+4)) == 0 }
            assertEquals(available.size, signals.size)
            assertEquals(supported.size, states.size)
            assertEquals(supported.map { if(it in available) "AVAILABLE" else "NO_RESULT" }, states.map { it.code })
            assertTrue(signals.all { it.number == 0.0 })
        }
        assertNull(ObdJ1979Status.decodeData(0x83,List(8){0}))
        assertNull(ObdJ1979Status.decodeData(0x83,List(10){0}))
    }

    @Test fun alternativeFuelDoserAndAirFlowUseIndependentSupportBits() {
        val alt=data("1F0028280040FFFF80")
        val expected=listOf(1.25,0.0,8.0,65535.0,0.0)
        assertEquals(expected,ObdJ1979MultiSignal.decodeData(0xAB,alt)!!.map { it.number })
        for(bit in 0..4){
            val only=ObdJ1979MultiSignal.decodeData(0xAB,listOf(1 shl bit)+alt.drop(1))!!.single()
            assertEquals(expected[bit],only.number,0.0)
        }
        assertTrue(ObdJ1979MultiSignal.decodeData(0xAB,listOf(0)+alt.drop(1))!!.isEmpty())
        assertNull(ObdJ1979MultiSignal.decodeData(0xAB,listOf(32)+alt.drop(1)))
        for(mode in 0..255){
            val record=listOf(3,mode,0,100)
            val state=ObdJ1979Status.decodeData(0xAC,record)!!.single()
            assertEquals(mode,state.rawEncoded)
            assertEquals(when(mode){0->"OFF";254->"ERROR_NOT_DOSING";255->"UNAVAILABLE";else->"MANUFACTURER_SPECIFIC"},state.code)
            assertEquals(0.03,ObdJ1979MultiSignal.decodeData(0xAC,record)!!.single().number,1e-10)
            assertTrue(ObdJ1979MultiSignal.decodeData(0xAC,listOf(1,mode,0,100))!!.isEmpty())
            assertTrue(ObdJ1979Status.decodeData(0xAC,listOf(2,mode,0,100))!!.isEmpty())
        }
        assertNull(ObdJ1979Status.decodeData(0xAC,listOf(4,0,0,0)))
        assertNull(ObdJ1979MultiSignal.decodeData(0xAC,listOf(4,0,0,0)))
        assertEquals(3276.75,ObdJ1979MultiSignal.decodeData(0xAF,data("FFFF"))!!.single().number,0.0)
        for(pid in listOf(0xAB,0xAC,0xAF)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
    }

    @Test fun extendedBatteryRecordsPreservePackIdentityAndUnsignedCounters() {
        val fixtures=listOf(Triple(0xB3,2,1.0/20),Triple(0xBB,4,1.0/1),Triple(0xBC,4,1.0/1),Triple(0xBD,4,1.0/10),Triple(0xBE,1,2.0/5),Triple(0xBF,2,1.0/640),Triple(0xC1,2,1.0/640),Triple(0xC2,3,1.0/1000))
        for((pid,step,scale) in fixtures){
            val width=1+9*step
            assertEquals(width,ObdJ1979MultiSignal.width(pid))
            val maximum=(1L shl (8*step))-1
            for(bit in 0..7){
                val data=MutableList(width){255}
                data[0]=1 shl bit
                val values=ObdJ1979MultiSignal.decodeData(pid,data)!!
                assertEquals(2,values.size)
                assertEquals(maximum,values[0].rawEncoded)
                assertEquals(maximum,values[1].rawEncoded)
                assertEquals(maximum*scale,values[1].number,1e-6)
                assertTrue(values[1].name.contains("-pack-${"abcdefgh"[bit]}-"))
            }
            assertEquals(1,ObdJ1979MultiSignal.decodeData(pid,List(width){0})!!.size)
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
        val thermal=listOf(63,30,50,40,60,45,1)
        assertEquals(listOf(-10.0,10.0,0.0,20.0,5.0),ObdJ1979MultiSignal.decodeData(0xB7,thermal)!!.map{it.number})
        assertEquals("ACTIVE_COOLING",ObdJ1979Status.decodeData(0xB7,thermal)!!.single().code)
        assertEquals("UNKNOWN",ObdJ1979Status.decodeData(0xB7,listOf(32,0,0,0,0,0,255))!!.single().code)
        assertTrue(ObdJ1979Status.decodeData(0xB7,listOf(31)+thermal.drop(1))!!.isEmpty())
        assertNull(ObdJ1979MultiSignal.decodeData(0xB7,listOf(64)+thermal.drop(1)))
        assertNull(ObdJ1979Status.decodeData(0xB7,listOf(64)+thermal.drop(1)))
        assertEquals(65535.0,ObdJ1979MultiSignal.decodeData(0xB8,listOf(255,255))!!.single().number,0.0)
        assertEquals(listOf(3.2,4.2),ObdJ1979MultiSignal.decodeData(0xB9,listOf(12,128,16,104))!!.map{it.number})
    }

    @Test fun fuelLevelsAndParticulateCountersPreserveIndependentEvidence() {
        val levels=listOf(3,0,255)
        val both=ObdJ1979MultiSignal.decodeData(0xC3,levels)!!
        assertEquals(listOf(0.0,100.0),both.map{it.number})
        for(mask in 0..255){
            val values=ObdJ1979MultiSignal.decodeData(0xC3,listOf(mask)+levels.drop(1))
            if(mask>3)assertNull(values)
            else assertEquals(both.filterIndexed { i,_ -> mask and (1 shl i)!=0 },values)
        }
        val counts=ObdJ1979MultiSignal.decodeData(0xC4,listOf(128,0,0,0,255,255,255,255))!!
        assertEquals(listOf(2147483648L,4294967295L),counts.map{it.rawEncoded})
        assertEquals(listOf(2147483648.0,4294967295.0),counts.map{it.number})
        val c6=listOf(15,0x79,0,1,0,2,255,255)
        val hours=ObdJ1979MultiSignal.decodeData(0xC6,c6)!!
        assertEquals(listOf(1.0,2.0,65535.0),hours.map{it.number})
        assertEquals(listOf("ACTIVE","INACTIVE","UNSUPPORTED","UNSUPPORTED"),
            ObdJ1979Status.decodeData(0xC6,c6)!!.map{it.code})
        for(mask in 0..255){
            val data=listOf(mask)+c6.drop(1)
            val nums=ObdJ1979MultiSignal.decodeData(0xC6,data)
            val states=ObdJ1979Status.decodeData(0xC6,data)
            if(mask>15){assertNull(nums);assertNull(states)}
            else{
                assertEquals(hours.filterIndexed { i,_ -> mask and (1 shl (i+1))!=0 },nums)
                assertEquals(3+(mask and 1),states!!.size)
            }
        }
        for(state in 0..255){
            val data=listOf(15,state)+c6.drop(2)
            val nums=ObdJ1979MultiSignal.decodeData(0xC6,data)
            val states=ObdJ1979Status.decodeData(0xC6,data)
            if(state>=128){assertNull(nums);assertNull(states)}
            else {
                assertEquals(hours,nums)
                val codes=listOf("INACTIVE","ENABLED","ACTIVE","UNSUPPORTED")
                assertEquals(listOf(if(state and 1==1)"ACTIVE" else "INACTIVE")+
                    (1..3).map{codes[(state shr (2*it-1)) and 3]},states!!.map{it.code})
            }
        }
        for(pid in listOf(0xC3,0xC4,0xC6)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
    }

    @Test fun purgePressuresAndCompressionIgnitionTrimRespectSupport() {
        val ae=listOf(3,128,0,127,255)
        val pressure=ObdJ1979MultiSignal.decodeData(0xAE,ae)!!
        assertEquals(-8.192,pressure[0].number,1e-10)
        assertEquals(65.534,pressure[1].number,1e-10)
        for(mask in 0..255){
            val values=ObdJ1979MultiSignal.decodeData(0xAE,listOf(mask)+ae.drop(1))
            if(mask>3)assertNull(values)
            else assertEquals(pressure.filterIndexed { i,_ -> mask and (1 shl i)!=0 },values)
        }
        val b1=listOf(63,0x52,0,128,255,64)
        val trim=ObdJ1979MultiSignal.decodeData(0xB1,b1)!!
        assertEquals(listOf(-100.0,0.0,99.21875,-50.0),trim.map { it.number })
        for(mask in 0..255){
            val data=listOf(mask)+b1.drop(1)
            val nums=ObdJ1979MultiSignal.decodeData(0xB1,data)
            val states=ObdJ1979Status.decodeData(0xB1,data)
            if(mask>63){assertNull(nums);assertNull(states)}
            else{
                assertEquals(trim.filterIndexed { i,_ -> mask and (1 shl (i+2))!=0 },nums)
                assertEquals(3*Integer.bitCount(mask and 3),states!!.size)
            }
        }
        for(raw in 0..255){
            val data=listOf(3,raw,0,0,0,0)
            val states=ObdJ1979Status.decodeData(0xB1,data)!!
            assertEquals(listOf(0,1,2,4,5,6).map { if(raw and (1 shl it)!=0)"ACTIVE" else "INACTIVE" },states.map { it.code })
        }
        for(pid in listOf(0xAE,0xB1)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
    }

    @Test fun continuousCurrentLimitsAreSignedAndFuelPressuresIndependent() {
        val ba=ObdJ1979MultiSignal.decodeData(0xBA,listOf(255,128,0,127,255))!!
        assertEquals(listOf(100.0,-3276.8,3276.7),ba.map{it.number})
        assertEquals(listOf(255L,32768L,32767L),ba.map{it.rawEncoded})
        for(raw in listOf(0,1,32767,32768,65534,65535)){
            val record=listOf(0,raw shr 8,raw and 255,raw shr 8,raw and 255)
            val signed=if(raw>=32768)raw-65536 else raw
            val v=ObdJ1979MultiSignal.decodeData(0xBA,record)!!
            assertEquals(0.0,v[0].number,0.0)
            assertEquals(signed/10.0,v[1].number,1e-10)
            assertEquals(signed/10.0,v[2].number,1e-10)
        }
        val both=listOf(3,0,100,255,255)
        val pressure=ObdJ1979MultiSignal.decodeData(0xC5,both)!!
        assertEquals(7.9,pressure[0].number,1e-10)
        assertEquals(5177.265,pressure[1].number,1e-10)
        for(bit in 0..1){
            val single=ObdJ1979MultiSignal.decodeData(0xC5,listOf(1 shl bit)+both.drop(1))!!.single()
            assertEquals(pressure[bit],single)
        }
        assertTrue(ObdJ1979MultiSignal.decodeData(0xC5,listOf(0)+both.drop(1))!!.isEmpty())
        for(mask in 4..255)assertNull(ObdJ1979MultiSignal.decodeData(0xC5,listOf(mask)+both.drop(1)))
        for(pid in listOf(0xBA,0xC5)){
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(4){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(6){0}))
        }
    }

    @Test fun egrFlowAndBatteryHealthAndPackMeasurements() {
        val egr=listOf(3,0,20,255,255)
        assertEquals(listOf(1.0,3276.75),ObdJ1979MultiSignal.decodeData(0xB0,egr)!!.map { it.number })
        assertEquals(listOf(3276.75),ObdJ1979MultiSignal.decodeData(0xB0,listOf(2)+egr.drop(1))!!.map { it.number })
        assertTrue(ObdJ1979MultiSignal.decodeData(0xB0,listOf(0)+egr.drop(1))!!.isEmpty())
        assertNull(ObdJ1979MultiSignal.decodeData(0xB0,listOf(4)+egr.drop(1)))
        for(raw in 0..255)assertEquals(raw*100.0/255,ObdJ1979MultiSignal.decodeData(0xB2,listOf(raw))!!.single().number,1e-10)
        for(pid in listOf(0xB4,0xB5,0xB6)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            val step=if(pid==0xB4)1 else 2
            val zero=MutableList(width){0}
            if(pid==0xB4)zero[1]=40
            if(pid==0xB5){zero[1]=125;zero[2]=0}
            for(bit in 0..7){
                val row=zero.toMutableList()
                row[0]=1 shl bit
                val offset=1+step*(bit+1)
                row[offset]=if(pid==0xB4)65 else if(pid==0xB5)125 else 0
                if(step==2)row[offset+1]=20
                val signals=ObdJ1979MultiSignal.decodeData(pid,row)!!
                assertEquals(2,signals.size)
                assertEquals(0.0,signals[0].number,1e-10)
                assertTrue(signals[1].name.contains("-pack-${"abcdefgh"[bit]}-"))
                assertEquals(if(pid==0xB4)25.0 else 1.0,signals[1].number,1e-10)
            }
            assertEquals(1,ObdJ1979MultiSignal.decodeData(pid,zero)!!.size)
        }
        for(pid in listOf(0xB0,0xB2,0xB4,0xB5,0xB6)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
    }

    @Test fun defEvapAndSpeedLimitRespectWidthsAndSupport() {
        val def=ObdJ1979MultiSignal.decodeData(0x9B,data("3F8228FF"))!!
        assertEquals(listOf(32.5,0.0,100.0),def.map { it.number })
        assertEquals("PROPER_MIXTURE",ObdJ1979Status.decodeData(0x9B,data("3F8228FF"))!!.single().code)
        assertEquals("SENSOR_FAULT",ObdJ1979Status.decodeData(0x9B,data("E1000000"))!!.single().code)
        assertTrue(ObdJ1979MultiSignal.decodeData(0x9B,data("F0FFFFFF"))!!.isEmpty())
        assertTrue(ObdJ1979Status.decodeData(0x9B,data("F0FFFFFF"))!!.isEmpty())
        val evap=ObdJ1979MultiSignal.decodeData(0xA3,data("3F80007FFF0000FFFF"))!!
        assertEquals(listOf(-8.192,65.534,0.0,-0.002),evap.map { it.number })
        assertEquals("SEALED",ObdJ1979Status.decodeData(0xA3,data("3F80007FFF0000FFFF"))!!.single().code)
        assertTrue(ObdJ1979Status.decodeData(0xA3,data("200000000000000000"))!!.isEmpty())
        assertNull(ObdJ1979MultiSignal.decodeData(0xA3,data("400000000000000000")))
        assertNull(ObdJ1979Status.decodeData(0xA3,data("400000000000000000")))
        for(raw in 0..255)assertEquals(raw.toDouble(),ObdJ1979MultiSignal.decodeData(0xAA,listOf(raw))!!.single().number,0.0)
        for(pid in listOf(0x9B,0xA3,0xAA)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
    }

    @Test fun laterFuelExhaustGearAndDefDefinitions() {
        val mass=ObdJ1979MultiSignal.decodeData(0x9D,data("0032FFFF"))!!
        assertEquals(listOf("engine-fuel-mass-rate","vehicle-fuel-mass-rate"),mass.map { it.name })
        assertEquals(listOf(1.0,1310.7),mass.map { it.number })
        assertEquals(13107.0,ObdJ1979MultiSignal.decodeData(0x9E,data("FFFF"))!!.single().number,0.0)
        assertEquals(2047.96875,ObdJ1979MultiSignal.decodeData(0xA2,data("FFFF"))!!.single().number,0.0)
        for(bit in 0..7){
            val payload=listOf(1 shl bit)+List(8){255}
            val only=ObdJ1979MultiSignal.decodeData(0x9F,payload)!!.single()
            assertEquals("fuel-system-"+(if(bit%2==0)"a" else "b")+"-use-bank-"+(bit/2+1),only.name)
            assertEquals(100.0,only.number,0.0)
        }
        assertTrue(ObdJ1979MultiSignal.decodeData(0x9F,List(9){0})!!.isEmpty())
        val gear=ObdJ1979MultiSignal.decodeData(0xA4,data("03A003E8"))!!
        assertEquals(listOf(10.0,1.0),gear.map { it.number })
        assertEquals(10L,gear.first().rawEncoded)
        assertEquals("transmission-actual-gear-ratio",ObdJ1979MultiSignal.decodeData(0xA4,data("02FFFF00"))!!.single().name)
        val def=ObdJ1979MultiSignal.decodeData(0xA5,data("03FFFFFF"))!!
        assertEquals(listOf(127.5,32.7675),def.map { it.number })
        for(pid in listOf(0xA4,0xA5)){
            assertTrue(ObdJ1979MultiSignal.decodeData(pid,data("00FFFFFF"))!!.isEmpty())
            assertNull(ObdJ1979MultiSignal.decodeData(pid,data("04FFFFFF")))
        }
        for(pid in listOf(0x9D,0x9E,0x9F,0xA2,0xA4,0xA5)){
            val width=ObdJ1979MultiSignal.width(pid)!!
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width-1){0}))
            assertNull(ObdJ1979MultiSignal.decodeData(pid,List(width+1){0}))
        }
    }

    @Test fun frictionTorqueIsNonnegativeDespiteSignedOffsetEncoding() {
        for(raw in 0..255){
            val result=ObdJ1979MultiSignal.decodeData(0x8E,listOf(raw))
            if(raw<125)assertNull("PID 8E raw "+raw,result)
            else {
                assertEquals((raw-125).toDouble(),result!!.single().number,0.0)
                assertEquals(raw.toLong(),result.single().rawEncoded)
            }
        }
        assertNull(ObdJ1979MultiSignal.decodeData(0x8E,listOf(125,0)))
    }

    @Test fun noxCountersDoNotTurnUnavailableIntoHours() {
        val raw=data("3F73FFFF0000FFFE0001FFFF")
        val values=ObdJ1979MultiSignal.decodeData(0x94,raw)!!
        assertEquals(listOf("reagent-consumption-counter","reagent-dosing-counter","egr-valve-counter"),
            values.map { it.name })
        assertEquals(listOf(0.0,65534.0,1.0),values.map { it.number })
        assertNull(ObdJ1979MultiSignal.decodeData(0x94,listOf(0x3F,0x80)+raw.drop(2)))
        assertNull(ObdJ1979Status.decodeData(0x94,listOf(0x3F,0x80)+raw.drop(2)))
        val independent=ObdJ1979Status.decodeData(0x94,listOf(0,0x72)+List(10){255})!!
        assertEquals(listOf("inducement-level-1","inducement-level-2","inducement-level-3"),
            independent.map { it.name })
        assertEquals(listOf("ENABLED","ACTIVE","UNSUPPORTED"),independent.map { it.code })
        assertTrue(ObdJ1979MultiSignal.decodeData(0x93,data("00FFFF"))!!.isEmpty())
        assertEquals(65535.0,ObdJ1979MultiSignal.decodeData(0x93,data("01FFFF"))!!.single().number,0.0)
    }

    @Test fun wwhObdHoursAndSignedParticulateOutput() {
        val vehicle=ObdJ1979MultiSignal.decodeData(0x90,data("0CFFFF"))!!.single()
        assertEquals("wwh-vehicle-continuous-mi-hours",vehicle.name)
        assertEquals(65535.0,vehicle.number,0.0)
        val ecu=ObdJ1979MultiSignal.decodeData(0x91,data("030001FFFF"))!!
        assertEquals(listOf(1.0,65535.0),ecu.map { it.number })
        assertTrue(ecu.all { it.unit=="h" })
        assertNull(ObdJ1979MultiSignal.decodeData(0x90,data("800001")))
        assertNull(ObdJ1979MultiSignal.decodeData(0x91,data("100001FFFF")))
        val pm=ObdJ1979MultiSignal.decodeData(0x8F,data("0A008000007FFF"))!!
        assertEquals(listOf(-327.68,327.67),pm.map { it.number })
        assertEquals(listOf(32768L,32767L),pm.map { it.rawEncoded })
        assertEquals(-0.01,ObdJ1979MultiSignal.decodeData(0x8F,data("0200FFFF000000"))!!.single().number,0.0)
        assertNull(ObdJ1979MultiSignal.decodeData(0x8F,data("0204FFFF000000")))
    }

    @Test fun historicalScrHistoryDistancesAndFlagsAreIndependent() {
        val raw=data("8112840001000200030004FFFF")
        val numbers=ObdJ1979MultiSignal.decodeData(0x88,raw)!!
        assertEquals(listOf(1.0,2.0,3.0,4.0,65535.0),numbers.map { it.number })
        assertTrue(numbers.all { it.unit=="km" })
        val states=ObdJ1979Status.tryRecord("0188","41888112840001000200030004FFFF","RAW")!!.states
        assertEquals(21,states.size)
        assertEquals(listOf("scr-inducement-active","scr-current-low-reagent",
            "scr-history-1-incorrect-reagent","scr-history-2-low-reagent",
            "scr-history-3-consumption-deviation","scr-history-4-high-nox"),
            states.filter { it.code=="ACTIVE" }.map { it.name })
        for(first in listOf(1,0x90)) {
            val invalid=listOf(first)+raw.drop(1)
            assertNull(ObdJ1979MultiSignal.decodeData(0x88,invalid))
            assertNull(ObdJ1979Status.decodeData(0x88,invalid))
        }
        assertNull(ObdJ1979MultiSignal.decodeData(0x88,raw.dropLast(1)))
        assertNull(ObdJ1979Status.decodeData(0x88,raw+0))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(
            requireNotNull(SafeObdRequestPolicy.parse("0188")),"41888112840001000200030004FFFF"))
    }

    @Test fun historicalParticulateMassConcentrationUsesIndependentBanks() {
        for(mask in 0..3) {
            val result=requireNotNull(ObdJ1979MultiSignal.decodeData(0x86,
                listOf(mask,0,80,255,255)))
            assertEquals((0..1).filter { mask and (1 shl it)!=0 }.map { it+1 },
                result.map { if(it.name=="pm-mass-concentration-bank-1-sensor-1") 1 else 2 })
            result.forEach {
                assertEquals("mg/m3",it.unit)
                assertEquals(it.rawEncoded/80.0,it.number,1e-9)
            }
        }
        assertEquals(819.1875,ObdJ1979MultiSignal.decodeData(0x86,
            data("020050FFFF"))!!.single().number,0.0)
        assertNull(ObdJ1979MultiSignal.decodeData(0x86,data("040050FFFF")))
        assertNull(ObdJ1979MultiSignal.decodeData(0x86,data("030050FF")))
        assertNull(ObdJ1979MultiSignal.decodeData(0x86,data("030050FFFF00")))
        val request=requireNotNull(SafeObdRequestPolicy.parse("0186"))
        assertTrue(SafeObdRequestPolicy.hasPositiveResponse(request,"4186030050FFFF"))
        assertFalse(SafeObdRequestPolicy.hasPositiveResponse(request,"4186030050FF"))
    }

    @Test fun mixedRecordsShareReservedBitAdmission() {
        for ((pid,width,offset) in listOf(Triple(0x70,10,9),Triple(0x71,6,5),Triple(0x8B,7,1))) {
            for (statusByte in 0..255) {
                val payload=MutableList(width){0}
                payload[0]=if(pid==0x8B)0x7F else 0x3F
                payload[offset]=statusByte
                val numeric=ObdJ1979MultiSignal.decodeData(pid,payload)
                val categorical=ObdJ1979Status.decodeData(pid,payload)
                assertEquals(statusByte < 16,numeric!=null)
                assertEquals(categorical!=null,numeric!=null)
                if(numeric!=null)assertEquals(if(pid==0x8B)3 else 4,numeric.size)
            }
        }
    }

    @Test fun supportMasksAndWidthsAreStrict() {
        val maf=requireNotNull(ObdJ1979MultiSignal.decodeData(0x66,data("010400FFFF")))
        assertEquals(listOf("maf-a"),maf.map { it.name })
        assertEquals(32.0,maf.single().number,0.0)
        assertEquals(emptyList<ObdJ1979MultiSignal.Signal>(),ObdJ1979MultiSignal.decodeData(0x66,data("00FFFFFFFF")))
        assertNull(ObdJ1979MultiSignal.decodeData(0x66,data("040400FFFF")))
        assertNull(ObdJ1979MultiSignal.decodeData(0x66,data("010400FF")))
        assertNull(ObdJ1979MultiSignal.decodeData(0x66,data("010400FFFF00")))
        val coolant=requireNotNull(ObdJ1979MultiSignal.decodeData(0x67,data("035A28")))
        assertEquals(listOf(50.0,0.0),coolant.map { it.number })
    }
    @Test fun signedAndUnsignedValuesAreNotTruncated() {
        val dpf=requireNotNull(ObdJ1979MultiSignal.decodeData(0x7A,data("07FF9C006400C8")))
        assertEquals(listOf(-1.0,1.0,2.0),dpf.map { it.number })
        val runtime=requireNotNull(ObdJ1979MultiSignal.decodeData(0x7F,data("01FFFFFFFF0000000000000000")))
        assertEquals(4294967295L,runtime.single().rawEncoded)
        assertEquals(4294967295.0,runtime.single().number,0.0)
    }
    @Test fun oxygenSensorSentinelAndOrdinal() {
        val narrow=requireNotNull(ObdJ1979MultiSignal.decodeData(0x14,data("C8FF")))
        assertEquals(1,narrow.size)
        assertEquals("o2-sensor-1-voltage",narrow.single().name)
        assertEquals(1.0,narrow.single().number,0.0)
        val wide=requireNotNull(ObdJ1979MultiSignal.decodeData(0x34,data("80007F00")))
        assertEquals(listOf(1.0,-1.0),wide.map { it.number })
        assertEquals(listOf("ratio","mA"),wide.map { it.unit })
    }
    @Test fun responseCorrelationDoesNotPromoteRawStatus() {
        val raw="4167035A28"
        assertEquals(2,ObdJ1979MultiSignal.tryRecord("0167",raw,"RAW")?.signals?.size)
        assertNull(ObdJ1979MultiSignal.tryRecord("0168",raw,"RAW"))
        assertNull(ObdJ1979MultiSignal.tryRecord("0167",raw,"FAILED"))
        assertNull(ObdJ1979MultiSignal.tryRecord("0167",raw+"00","RAW"))
        assertNull(ObdJ1979MultiSignal.tryRecord("0167",raw.dropLast(2),"RAW"))
        assertNull(ObdJ1979MultiSignal.tryRecord("026700",raw,"RAW"))
        assertNull(ObdJ1979MultiSignal.decodeData(0xFF,listOf(0)))
    }
}
