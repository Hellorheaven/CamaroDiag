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
}
