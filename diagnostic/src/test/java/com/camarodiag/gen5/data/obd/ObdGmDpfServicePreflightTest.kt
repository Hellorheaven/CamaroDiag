package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdGmDpfServicePreflightTest {
    private val good=ObdGmDpfServicePreflight.Evidence(
        applicabilityConfirmed=true,activeDtcs=setOf("P2463"),
        batteryVolts=12.5,rpm=800.0,egt1C=120.0,egt2C=130.0,ect1C=90.0,
        pedalsReleased=true,parkedWithBrake=true,fuelPercent=50.0,
        serviceProcedureIndicated=true,workshopSafetyVerified=true,fluidLevelsVerified=true)
    @Test fun documentaryChecklistNeverGrantsWireAuthorization(){
        val result=ObdGmDpfServicePreflight.assess(good)
        assertTrue(result.allChecksSatisfied)
        assertFalse(result.mode08BindingVerified)
        assertFalse(result.activationAuthorized)
        val unknown=ObdGmDpfServicePreflight.assess(good.copy(applicabilityConfirmed=false))
        assertFalse(unknown.allChecksSatisfied)
        assertEquals(setOf("profile_applicability"),unknown.checks.keys)
    }
    @Test fun missingOrOutOfRangeEvidencePreventsSatisfiedChecklist(){
        for(e in listOf(good.copy(activeDtcs=null),good.copy(activeDtcs=setOf("P0300")),
            good.copy(batteryVolts=10.0),good.copy(rpm=599.75),good.copy(rpm=1250.25),
            good.copy(egt1C=400.0),good.copy(egt2C=Double.NaN),
            good.copy(ect1C=69.0),good.copy(ect1C=116.0),good.copy(pedalsReleased=false),
            good.copy(parkedWithBrake=null),good.copy(fuelPercent=15.0),
            good.copy(fuelPercent=101.0),good.copy(serviceProcedureIndicated=false),
            good.copy(workshopSafetyVerified=null),good.copy(fluidLevelsVerified=false))){
            val result=ObdGmDpfServicePreflight.assess(e)
            assertFalse(result.allChecksSatisfied)
            assertFalse(result.activationAuthorized)
        }
    }

    @Test fun impossibleExhaustTemperaturesAreUnverified(){
        val d=ObdGmDpfServicePreflight
        for(value in listOf(-273.15,-1000.0,Double.NEGATIVE_INFINITY)) {
            for((e,key) in listOf(good.copy(egt1C=value) to "egt_sensor_1",
                good.copy(egt2C=value) to "egt_sensor_2")) {
                val result=d.assess(e)
                assertEquals(ObdGmDpfServicePreflight.State.UNVERIFIED,result.checks[key])
                assertFalse(result.allChecksSatisfied)
                assertFalse(result.activationAuthorized)
            }
        }
        assertTrue(d.assess(good.copy(egt1C=-20.0,egt2C=-20.0)).allChecksSatisfied)
    }

    @Test fun completionRequiresOneIncrementAndMatchingOrderedScope(){
        val d=ObdGmDpfServicePreflight
        val before=ObdGmDpfServicePreflight.CompletionSample("1G1FA1RXXR0123456","ECU-A","CAL-A",100,5)
        val after=before.copy(capturedAtMs=200_000,completedRegenerations=6)
        val complete=ObdGmDpfServicePreflight.CompletionEvidence(before,after,true,true,true,150,100_000,200,90_200)
        val result=d.assessCompletion(complete)
        assertEquals("INCREASED_BY_ONE",result.counterState)
        assertTrue(result.documentaryChecksSatisfied)
        assertFalse(result.physicalCompletionVerified)
        assertFalse(result.mode08BindingVerified)
        for((sample,expected) in listOf(
            after.copy(completedRegenerations=5) to "UNCHANGED",
            after.copy(completedRegenerations=4) to "COUNTER_DECREASED",
            after.copy(completedRegenerations=7) to "UNEXPECTED_INCREMENT",
            after.copy(completedRegenerations=null) to "UNVERIFIED",
            after.copy(calibrationId="CAL-B") to "SCOPE_MISMATCH",
            after.copy(ecuIdentity="ECU-B") to "SCOPE_MISMATCH",
            after.copy(vin="2G1FA1RXXR0123456") to "SCOPE_MISMATCH",
            after.copy(capturedAtMs=100) to "ORDER_UNVERIFIED"
        )){
            val checked=d.assessCompletion(complete.copy(after=sample))
            assertEquals(expected,checked.counterState)
            assertFalse(checked.documentaryChecksSatisfied)
        }
        assertFalse(d.assessCompletion(complete.copy(p2002VerificationPassed=null)).documentaryChecksSatisfied)
        for(e in listOf(complete.copy(regenerationCompletedAtMs=null),complete.copy(p2002CheckStartedAtMs=null),
            complete.copy(regenerationCompletedAtMs=100),complete.copy(p2002CheckStartedAtMs=149),
            complete.copy(p2002CheckStartedAtMs=200_001)))assertFalse(d.assessCompletion(e).documentaryChecksSatisfied)
        for(e in listOf(complete.copy(ignitionOffAtMs=null),complete.copy(ignitionOnAtMs=null),
            complete.copy(ignitionOffAtMs=149),complete.copy(ignitionOnAtMs=90_199),
            complete.copy(ignitionOnAtMs=100_001),complete.copy(ignitionOnAtMs=199)))
            assertFalse(d.assessCompletion(e).documentaryChecksSatisfied)
        assertEquals(ObdGmDpfServicePreflight.State.SATISFIED,result.checks["ignition_off_cycle"])
        val boundary=complete.copy(after=after.copy(capturedAtMs=700_000),p2002CheckStartedAtMs=600_150)
        assertTrue(d.assessCompletion(boundary).documentaryChecksSatisfied)
        assertFalse(d.assessCompletion(boundary.copy(p2002CheckStartedAtMs=600_151)).documentaryChecksSatisfied)
        assertFalse(d.assessCompletion(complete.copy(procedureCompleted=false)).documentaryChecksSatisfied)
        assertFalse(d.assessCompletion(complete.copy(postServiceFluidLevelsVerified=false)).documentaryChecksSatisfied)
    }
}
