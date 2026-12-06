package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdJ1979OperatingContextTest {
    private val c=ObdJ1979OperatingContext
    @Test fun legacyPythonProjectionNeverBorrowsAnonymousOrForeignLayout() {
        fun row(q:String,source:String?,vararg records:String)=
            ObdJ1979OperatingContext.LegacyObservation(q,source,records.toList(),"PASSED")
        val steps=listOf(row("0106","10","41068090"),row("011D","12","411D30"),
            row("011D",null,"411D30"),row("0101","10","410180070100"),
            row("0141","10","414100110101"))
        val isolated=c.legacyProject(steps,"10")
        assertNull(isolated.fuelTrims.single().signals[1].number)
        assertTrue(isolated.driveCycle!!.supportVerified)
        val selected=steps+row("011D","10","411D30")
        assertEquals(12.5,c.legacyProject(selected,"10").fuelTrims.single().signals[1].number!!,0.0)
        assertNull(c.legacyProject(selected+row("011D","10","411D30"),"10").fuelTrims.single().signals[1].number)
        assertTrue(c.legacyProject(selected,null).fuelTrims.isEmpty())
        assertNull(c.legacyProject(selected,null).driveCycle)
        assertNull(c.legacyProject(steps+row("011D","10","411D30","411D30"),"10")
            .fuelTrims.single().signals[1].number)
    }

    @Test fun physicalScanOperatingContextNeverBorrowsAnotherEcusBankLayout() {
        fun read(pid:Int,raw:String,vararg rows:Pair<String,List<Int>>) =
            ObdMode01Read(pid,raw,rows.map { (source,bytes) ->
                ObdMode01Observation(source,bytes,true,1)
            })
        val scan=listOf(
            read(0x01,"7E8 06 41 01 80 07 01 00\r7E9 06 41 01 80 00 00 00",
                "7E8" to listOf(128,7,1,0), "7E9" to listOf(128,0,0,0)),
            read(0x1D,"7E8 03 41 1D 30\r7E9 03 41 1D 30",
                "7E8" to listOf(48), "7E9" to listOf(48)),
            read(0x41,"7E8 06 41 41 00 11 01 01\r7E9 06 41 41 00 00 01 00",
                "7E8" to listOf(0,17,1,1), "7E9" to listOf(0,0,1,0)),
            read(0x06,"7E8 04 41 06 80 90\r7E9 04 41 06 A0 B0",
                "7E8" to listOf(128,144), "7E9" to listOf(160,176))
        )
        val support=mapOf(
            "7E8" to setOf(0x01,0x1D,0x41,0x06),
            "7E9" to setOf(0x01,0x41,0x06)
        )
        val result=c.projectByResponder(scan,support)
        assertEquals(setOf("7E8","7E9"),result.keys)
        assertEquals(true,result.getValue("7E8").driveCycle?.supportVerified)
        assertEquals(true,result.getValue("7E8").driveCycle?.monitors?.first { it.name=="misfire" }?.enabled)
        assertEquals(12.5,result.getValue("7E8").fuelTrims.single().signals[1].number!!,0.0)
        // PID 1D was returned by 7E9 but not advertised by 7E9.
        assertNull(result.getValue("7E9").fuelTrims.single().signals[1].number)
        assertNull(result.getValue("7E9").fuelTrims.single().layout1d)
        assertEquals(25.0,result.getValue("7E9").fuelTrims.single().signals[0].number!!,0.0)
        assertEquals(emptyMap<String,ObdJ1979OperatingContext.Projection>(),
            c.projectByResponder(scan,emptyMap()))
    }

    @Test fun duplicateUncorrelatedAndUnverifiedScanRowsAreNotProjected() {
        val duplicate=ObdMode01Read(0x1D,"7E8 03 41 1D 30\r7E8 03 41 1D 30",
            listOf(ObdMode01Observation("7E8",listOf(48),true,1)))
        val trim=ObdMode01Read(0x06,"7E8 04 41 06 80 90",
            listOf(ObdMode01Observation("7E8",listOf(128,144),true,1)))
        val anonymous=ObdMode01Read(0x01,"41 01 80 07 01 00",
            listOf(ObdMode01Observation(null,listOf(128,7,1,0),true,0)))
        val support=mapOf("7E8" to setOf(0x01,0x1D,0x06))
        val result=c.projectByResponder(listOf(duplicate,trim,anonymous),support)
        assertEquals(setOf("7E8"),result.keys)
        assertNull(result.getValue("7E8").fuelTrims.single().signals[1].number)
        assertNull(result.getValue("7E8").driveCycle)
        val ineligible=trim.copy(observations=listOf(ObdMode01Observation(
            "7E8",listOf(128,144),false,0
        )))
        assertTrue(c.projectByResponder(listOf(ineligible),support).isEmpty())
    }

    @Test fun explicitlySelectedPhysicalConnectorCanUseHeaderlessNativeRecords() {
        // The channel is already pinned to 7E8 by the physical transport;
        // the application must not require an additional ELM CAN header.
        val support=mapOf("7E8" to setOf(0x01,0x1D,0x41,0x06))
        fun row(pid:Int,raw:String,bytes:List<Int>)=ObdMode01Read(pid,raw,
            listOf(ObdMode01Observation("7E8",bytes,true,1)))
        val rows=listOf(
            row(0x01,"410180070100",listOf(128,7,1,0)),
            row(0x1D,"411D30",listOf(48)),
            row(0x41,"414100110101",listOf(0,17,1,1)),
            row(0x06,"41068090",listOf(128,144))
        )
        assertTrue(c.projectByResponder(rows,support).isEmpty())
        val pinned=c.projectByResponder(rows,support,physicallySelectedResponder="7E8")
        assertEquals(setOf("7E8"),pinned.keys)
        assertEquals(true,pinned.getValue("7E8").driveCycle?.supportVerified)
        assertEquals(12.5,pinned.getValue("7E8").fuelTrims.single().signals[1].number!!,0.0)

        // A contradictory physical header invalidates that entire observation;
        // no row or payload may be borrowed from an unrelated ECU.
        val conflicted=rows.dropLast(1)+row(0x06,
            "7E9 04 41 06 80 90",listOf(128,144))
        val checked=c.projectByResponder(conflicted,support,physicallySelectedResponder="7E8")
        assertTrue(checked.getValue("7E8").fuelTrims.isEmpty())
        val mixed=rows.dropLast(1)+row(0x06,
            "41068090\r7E9 04 41 06 80 90",listOf(128,144))
        val mixedResult=c.projectByResponder(mixed,support,physicallySelectedResponder="7E8")
        assertTrue(mixedResult.getValue("7E8").fuelTrims.isEmpty())
    }

    @Test fun trimBanksAndFrameIdentity(){
        for(pid in (6..9).toList()+(0x55..0x58)){
            val bank=if(pid in setOf(6,7,0x55,0x56))1 else 2
            for(mode in 1..2){
                val request=if(mode==1)listOf(mode,pid)else listOf(mode,pid,0)
                val trim=c.decodeTrim(request,listOf(0,255),255)!!
                assertEquals(listOf(bank,bank+2),trim.signals.map { it.bank })
                assertEquals(-100.0,trim.signals[0].number!!,0.0)
                assertEquals(99.21875,trim.signals[1].number!!,0.0)
                assertEquals(true,trim.upperBankVerified)
            }
        }
        assertNull(c.decodeTrim(listOf(2,6,1),listOf(128),255))
        assertNull(c.decodeTrim(listOf(1,6,0),listOf(128),255))
        assertNull(c.decodeTrim(listOf(1,6),listOf(128,144,160),255))
    }
    @Test fun noUpperBankInference(){
        for(layout in listOf(null,0,15)){
            val trim=c.decodeTrim(listOf(1,6),listOf(128,144),layout)!!
            assertEquals(0.0,trim.signals[0].number!!,0.0)
            assertNull(trim.signals[1].number)
            assertEquals(144,trim.signals[1].rawEncoded)
            assertEquals(false,trim.upperBankVerified)
        }
        assertEquals(12.5,c.decodeTrim(listOf(1,6),listOf(128,144),48)!!.signals[1].number!!,0.0)
        assertNull(c.decodeTrim(listOf(1,8),listOf(128,144),48)!!.signals[1].number)
    }
    @Test fun cycleSupportAndEnableAreIndependent(){
        val cycle=c.decodeCycle(listOf(0,17,1,1),listOf(128,7,1,0))!!
        val monitors=cycle.monitors.associateBy { it.name }
        assertEquals(true,monitors.getValue("misfire").enabled)
        assertEquals(false,monitors.getValue("misfire").complete)
        assertEquals(false,monitors.getValue("fuel-system").enabled)
        assertEquals(true,monitors.getValue("fuel-system").complete)
        assertEquals(false,monitors.getValue("heated-catalyst").supported)
        assertNull(monitors.getValue("heated-catalyst").complete)
        assertTrue(cycle.consistent)
        assertFalse(c.decodeCycle(listOf(0,0,2,0),listOf(0,0,1,0))!!.consistent)
        for(data in listOf(listOf(1,0,0,0),listOf(0,128,0,0),listOf(0,8,4,0)))
            assertNull(c.decodeCycle(data,null))
        val unknown=c.decodeCycle(listOf(0,1,1,0),null)!!
        assertFalse(unknown.supportVerified)
        assertTrue(unknown.monitors.all { it.supported==null&&it.complete==null })
    }
    @Test fun malformedBaselineAndAmbiguousContext(){
        for(baseline in listOf(listOf(0,128,1,0),listOf(0,0,17,0),listOf(0,1,1,16),
            listOf(0,8,4,0),listOf(0,8,0,4))){
            val cycle=c.decodeCycle(listOf(0,baseline[1] and 8,1,0),baseline)!!
            assertFalse(cycle.supportVerified)
            assertTrue(cycle.monitors.all { it.supported==null })
        }
        val projection=c.project(listOf(ObdJ1979OperatingContext.Observation("0101","410100010100","PASSED"),
            ObdJ1979OperatingContext.Observation("0101","410100","RAW"),ObdJ1979OperatingContext.Observation("0141","414100010100","PASSED"),
            ObdJ1979OperatingContext.Observation("011D","411D30","PASSED"),ObdJ1979OperatingContext.Observation("011D","411D3030","RAW"),
            ObdJ1979OperatingContext.Observation("0106","41068090","PASSED")))
        assertFalse(projection.driveCycle!!.supportVerified)
        assertNull(projection.fuelTrims.single().signals[1].number)
    }
    @Test fun layoutAdmissionRequiresAdvertisedAndUniqueResponse(){
        val page=ObdJ1979OperatingContext.Observation("0100","410004000008","PASSED")
        val layout=ObdJ1979OperatingContext.Observation("011D","411D30","PASSED")
        assertEquals(ObdJ1979OperatingContext.Layout("VERIFIED",48),c.resolveLayout(listOf(page,layout)))
        assertEquals(ObdJ1979OperatingContext.Layout("UNVERIFIED",null),c.resolveLayout(listOf(page,layout,layout)))
        assertEquals(ObdJ1979OperatingContext.Layout("UNVERIFIED",null),c.resolveLayout(listOf(page)))
        val absent=page.copy(responseHex="410004000000")
        assertEquals(ObdJ1979OperatingContext.Layout("NOT_ADVERTISED_BY_SELECTED_ECU",null),c.resolveLayout(listOf(absent)))
    }
}
