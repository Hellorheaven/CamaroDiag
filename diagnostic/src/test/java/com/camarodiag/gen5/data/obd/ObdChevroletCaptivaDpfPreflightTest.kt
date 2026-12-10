package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class ObdChevroletCaptivaDpfPreflightTest {
    private val good=ObdChevroletCaptivaDpfPreflight.Evidence(true,true,true,true,true,true,true,4.99)
    @Test fun exactProfileDocumentaryChecksNeverAuthorize(){
        val d=ObdChevroletCaptivaDpfPreflight
        val result=d.assess(good)
        assertTrue(result.diagnosticChecksSatisfied)
        assertFalse(result.allChecksSatisfied)
        assertFalse(result.activationAuthorized)
        assertFalse(result.mode08BindingVerified)
        assertFalse(d.assess(good.copy(applicabilityConfirmed=false)).diagnosticChecksSatisfied)
        for(e in listOf(
            good.copy(diagnosticSystemChecked=false),good.copy(diagnosticSystemChecked=null),
            good.copy(coolantLevelCorrect=false),good.copy(coolantLevelCorrect=null),
            good.copy(dtcCheckClear=false),good.copy(dtcCheckClear=null),
            good.copy(mechanicalConditionClear=false),good.copy(mechanicalConditionClear=null),
            good.copy(dpfNoSootLeak=false),good.copy(dpfNoSootLeak=null),
            good.copy(workshopSafety=false),good.copy(workshopSafety=null),
            good.copy(sootMassGrams=null),good.copy(sootMassGrams=5.0),good.copy(sootMassGrams=-1.0),
            good.copy(sootMassGrams=Double.NaN),good.copy(sootMassGrams=Double.POSITIVE_INFINITY))){
            assertFalse(d.assess(e).diagnosticChecksSatisfied)
            assertFalse(d.assess(e).allChecksSatisfied)
            assertFalse(d.assess(e).activationAuthorized)
        }
        assertTrue(d.assess(good.copy(sootMassGrams=0.0)).diagnosticChecksSatisfied)
        assertFalse(d.assess(good.copy(sootMassGrams=51.0)).activationAuthorized)
        assertFalse(d.assess(good.copy(sootMassGrams=51.0)).allChecksSatisfied)
    }
}
