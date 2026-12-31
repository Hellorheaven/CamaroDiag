package com.camarodiag.gen5.knowledge

import org.junit.Assert.*
import org.junit.Test

class FlexFuelComparisonSummaryTest {
    private fun field(count:Int,changed:Int)=KnowledgeTableComparison.FieldReport("unit",count,changed,
        1.0,if(count==1)1.0 else 2.0,if(changed==count)2.0 else 1.0,
        (if(count==1)1.0 else 2.0)+(if(changed>0)1.0 else 0.0),
        if(changed==count)1.0 else 0.0,if(changed==0)0.0 else 1.0)
    private fun table(id:String,name:String,changed:Int?,status:KnowledgeTableComparison.TableStatus=
        KnowledgeTableComparison.TableStatus.ALIGNED)=KnowledgeTableComparison.TableReport(
        id,KnowledgeText(name,name),1,1,status,null,null,changed?.let{field(1,it)})
    private fun reviewed(vararg tables:KnowledgeTableComparison.TableReport)=
        KnowledgeTableComparison.Report(KnowledgeTableComparison.Status.REVIEWED_PAIR,tables.toList())
    @Test fun distinguishesFuelAndTorqueChangesWithoutClaimingCompleteStockPreservation(){
        val report=requireNotNull(FlexFuelComparisonSummary.inspect(reviewed(
            table("enable","FlexFuel activation",1),table("sensor","Ethanol sensor",0),
            table("ethanol-torque","Ethanol torque",1),table("gasoline-torque","Gasoline torque",0),
            table("gasoline","Gasoline",null,KnowledgeTableComparison.TableStatus.AXES_UNALIGNED),
            table("unknown","Unlabeled",0))))
        val rows=report.rows.associateBy{it.group}
        assertEquals(6,report.tableCount)
        assertEquals(1,rows.getValue(FlexFuelComparisonSummary.Group.ACTIVATION).changed)
        assertEquals(1,rows.getValue(FlexFuelComparisonSummary.Group.SENSOR).unchanged)
        assertEquals(1,rows.getValue(FlexFuelComparisonSummary.Group.ETHANOL).changed)
        val gasoline=rows.getValue(FlexFuelComparisonSummary.Group.GASOLINE)
        assertEquals(1,gasoline.unchanged);assertEquals(1,gasoline.notComparable)
        val torque=rows.getValue(FlexFuelComparisonSummary.Group.TORQUE_POWER)
        assertEquals(1,torque.changed);assertEquals(1,torque.unchanged)
        assertEquals(1,rows.getValue(FlexFuelComparisonSummary.Group.GASOLINE_TORQUE_POWER).unchanged)
        assertEquals(1,rows.getValue(FlexFuelComparisonSummary.Group.ETHANOL_TORQUE_POWER).changed)
        assertTrue(report.gasolineTablesDocumented)
        assertTrue(report.gasolineTorquePowerDocumented)
        assertEquals(1,rows.getValue(FlexFuelComparisonSummary.Group.UNCLASSIFIED).unchanged)
        assertFalse(report.fullStockPreservationProven);assertFalse(report.activationProven)
    }
    @Test fun torqueWithoutFuelLabelsRemainsVisibleWithoutProvingGasolineCoverage(){
        val report=requireNotNull(FlexFuelComparisonSummary.inspect(reviewed(table("torque","Torque",0))))
        assertEquals(1,report.rows.single{it.group==FlexFuelComparisonSummary.Group.OTHER_TORQUE_POWER}.unchanged)
        assertFalse(report.gasolineTablesDocumented)
        assertFalse(report.gasolineTorquePowerDocumented)
        assertFalse(report.fullStockPreservationProven)
        assertNull(FlexFuelComparisonSummary.inspect(reviewed(table("other","Unlabeled",0))))
        assertNull(FlexFuelComparisonSummary.inspect(KnowledgeTableComparison.Report(
            KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE)))
    }
    @Test fun malformedNumericReportsAndDuplicateTablesCannotProveEquality(){
        val nominal=table("gasoline","Gasoline",0)
        val values=requireNotNull(nominal.values)
        for(bad in listOf(values.copy(maxDelta=1.0),values.copy(referenceMin=Double.NaN),
            values.copy(candidateMin=0.0),values.copy(minDelta=2.0,maxDelta=1.0),
            values.copy(candidateMax=Double.POSITIVE_INFINITY),values.copy(unit=""))){
            val report=requireNotNull(FlexFuelComparisonSummary.inspect(reviewed(nominal.copy(values=bad))))
            assertEquals(1,report.rows.single().notComparable)
            assertEquals(0,report.rows.single().unchanged)
        }
        val axis=values.copy(count=2,maxDelta=1.0)
        val map=nominal.copy(columns=2,values=field(2,0),xAxis=axis)
        assertEquals(1,requireNotNull(FlexFuelComparisonSummary.inspect(reviewed(map))).rows.single().notComparable)
        assertNull(FlexFuelComparisonSummary.inspect(reviewed(nominal,nominal)))
    }
    @Test fun incompleteAxesAndMalformedCountsNeverCountAsEqual(){
        val t=table("gasoline","Gasoline",0).copy(rows=2,values=field(2,0))
        val bad=table("e85","E85",2)
        val report=requireNotNull(FlexFuelComparisonSummary.inspect(reviewed(t,bad)))
        assertTrue(report.rows.all{it.notComparable==1&&it.unchanged==0})
    }
    @Test fun comparisonDisplayShowsChangesBeforeEqualTablesAndFiltersWithoutDroppingUnreviewedRows(){
        val equal=table("equal","Gasoline",0)
        val changed=table("changed","Ethanol",1)
        val unknown=table("unknown","Torque",null,KnowledgeTableComparison.TableStatus.AXES_UNALIGNED)
        val report=reviewed(equal,unknown,changed)
        assertEquals(listOf(changed,unknown,equal),FlexFuelComparisonSummary.orderedTables(report))
        assertEquals(listOf(changed),FlexFuelComparisonSummary.orderedTables(report,FlexFuelComparisonSummary.State.CHANGED))
        assertEquals(listOf(equal),FlexFuelComparisonSummary.orderedTables(report,FlexFuelComparisonSummary.State.UNCHANGED))
        assertEquals(listOf(unknown),FlexFuelComparisonSummary.orderedTables(report,FlexFuelComparisonSummary.State.NOT_COMPARABLE))
        assertTrue(FlexFuelComparisonSummary.orderedTables(KnowledgeTableComparison.Report(
            KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE)).isEmpty())
    }

    @Test fun impossibleNumericRangesDoNotQualifyAsChangedTables(){
        val scalar=table("enable","FlexFuel activation",1)
        val v=requireNotNull(scalar.values)
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,FlexFuelComparisonSummary.state(scalar))
        for(bad in listOf(v.copy(minDelta=0.0,maxDelta=0.0),v.copy(referenceMax=2.0),v.copy(minDelta=0.0))){
            assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,FlexFuelComparisonSummary.state(scalar.copy(values=bad)))
        }
        val map=scalar.copy(columns=2,xAxis=field(2,0),values=field(2,1))
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,FlexFuelComparisonSummary.state(map))
        assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,
            FlexFuelComparisonSummary.state(map.copy(values=requireNotNull(map.values).copy(minDelta=1.0))))
    }


    @Test fun deltaMustBePossibleGivenBothImagesAndExactForScalar(){
        val scalar=table("enable","FlexFuel activation",1)
        val v=requireNotNull(scalar.values)
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,FlexFuelComparisonSummary.state(scalar))
        val badScalar=scalar.copy(values=v.copy(minDelta=2.0,maxDelta=2.0))
        assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,FlexFuelComparisonSummary.state(badScalar))
        val map=scalar.copy(columns=2,xAxis=field(2,0),values=field(2,1))
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,FlexFuelComparisonSummary.state(map))
        for (invalid in listOf(requireNotNull(map.values).copy(maxDelta=100.0),
            requireNotNull(map.values).copy(minDelta=-100.0))) {
            assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,
                FlexFuelComparisonSummary.state(map.copy(values=invalid)))
        }
    }

    @Test fun extremaAndSingleChangedCellMustAgreeWithDeltaBounds(){
        val map=table("gasoline","Gasoline",1).copy(columns=2,xAxis=field(2,0),values=field(2,1))
        val values=requireNotNull(map.values)
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,FlexFuelComparisonSummary.state(map))
        for(invalid in listOf(
            values.copy(candidateMax=4.0),
            values.copy(candidateMin=0.0),
            values.copy(minDelta=-1.0)
        )){
            assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,
                FlexFuelComparisonSummary.state(map.copy(values=invalid)))
        }
        // Opposite deltas are possible when two cells really changed.
        val swapped=values.copy(changedCount=2,candidateMin=1.0,candidateMax=2.0,minDelta=-1.0,maxDelta=1.0)
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,
            FlexFuelComparisonSummary.state(map.copy(values=swapped)))
    }

    @Test fun duplicateDefinitionsCannotAppearAsIndependentDisplayEvidence(){
        val same=table("gasoline","Gasoline",0)
        val duplicate=reviewed(same,same.copy(name=KnowledgeText("Essence","Gasoline")))
        assertTrue(FlexFuelComparisonSummary.orderedTables(duplicate).isEmpty())
        assertNull(FlexFuelComparisonSummary.inspect(duplicate))
        assertNull(FlexFuelComparisonSummary.focus(duplicate,FlexFuelComparisonSummary.Focus.ALL))
    }

    @Test fun specificTableFocusDoesNotCountUnrelatedOrAmbiguousDefinitions(){
        val report=reviewed(table("gas","Gasoline torque",0),table("eth","Ethanol power",1),
            table("mixed","Gasoline and ethanol",1),table("unknown","Unlabeled",0),
            table("power","Power",null,KnowledgeTableComparison.TableStatus.AXES_UNALIGNED))
        val gas=requireNotNull(FlexFuelComparisonSummary.focus(report,FlexFuelComparisonSummary.Focus.GASOLINE))
        assertEquals(1,gas.documented)
        assertEquals(1,gas.unchanged)
        assertEquals(FlexFuelComparisonSummary.State.UNCHANGED,gas.details.single().state)
        assertFalse(gas.completeCalibrationVerified)
        val gasolineTorque=requireNotNull(FlexFuelComparisonSummary.focus(report,FlexFuelComparisonSummary.Focus.GASOLINE_TORQUE))
        assertEquals(1,gasolineTorque.documented)
        assertEquals(1,gasolineTorque.unchanged)
        val ethanolTorque=requireNotNull(FlexFuelComparisonSummary.focus(report,FlexFuelComparisonSummary.Focus.ETHANOL_TORQUE))
        assertEquals(0,ethanolTorque.documented)
        assertTrue(ethanolTorque.details.isEmpty())
        val power=requireNotNull(FlexFuelComparisonSummary.focus(report,FlexFuelComparisonSummary.Focus.POWER))
        assertEquals(2,power.documented)
        assertEquals(1,power.changed)
        assertEquals(1,power.notComparable)
        assertEquals(1,requireNotNull(FlexFuelComparisonSummary.focus(report,FlexFuelComparisonSummary.Focus.TORQUE)).documented)
        assertNull(FlexFuelComparisonSummary.focus(KnowledgeTableComparison.Report(
            KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE),FlexFuelComparisonSummary.Focus.ALL))
    }

    @Test fun allChangedCellsCannotIncludeZeroDeltaAndAxesCannotBeConstant(){
        val scalar=table("gasoline","Gasoline",1)
        val nominal=scalar.copy(columns=2,xAxis=field(2,0),values=field(2,2))
        val values=requireNotNull(nominal.values)
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,FlexFuelComparisonSummary.state(nominal))
        assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,
            FlexFuelComparisonSummary.state(nominal.copy(values=values.copy(minDelta=0.0))))
        val axis=requireNotNull(nominal.xAxis).copy(referenceMax=1.0,candidateMax=1.0)
        assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,
            FlexFuelComparisonSummary.state(nominal.copy(xAxis=axis)))
        assertEquals(FlexFuelComparisonSummary.State.NOT_COMPARABLE,
            FlexFuelComparisonSummary.state(nominal.copy(columns=1,rows=2,xAxis=null,yAxis=axis)))
        // Two changed cells can still have opposite, nonzero deltas.
        val swapped=values.copy(candidateMin=1.0,candidateMax=2.0,minDelta=-1.0,maxDelta=1.0)
        assertEquals(FlexFuelComparisonSummary.State.CHANGED,
            FlexFuelComparisonSummary.state(nominal.copy(values=swapped)))
    }
}
