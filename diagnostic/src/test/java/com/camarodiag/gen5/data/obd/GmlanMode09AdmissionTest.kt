package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class GmlanMode09AdmissionTest {
    private val vin = "1G1FA1RXXR0123456"
    private fun identity(
        vinValue: String = vin,
        vinEvidence: ObdMode09IdentityEvidence = ObdMode09IdentityEvidence()
    ) = ObdEcuIdentification(
        vinValue, emptyList(), emptyList(), emptyList(),
        listOf("7E8","7EB"), mapOf(0x02 to vinEvidence)
    )

    @Test fun physicalEcmVinIsNotProvenByUnrelatedResponderOrHeaderlessVin() {
        val alternate = identity(vinEvidence=ObdMode09IdentityEvidence(
            recordsByResponder=mapOf("7EB" to listOf(vin)),
            headerlessValues=listOf(vin)
        ))
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(alternate,vin,true))
        val anonymous=identity(vinEvidence=ObdMode09IdentityEvidence(
            headerlessValues=listOf(vin)
        ))
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(anonymous,vin,true))
    }

    @Test fun acceptsExplicitPhysicalEcmVinOnlyWithStableAttribution() {
        val matched=identity(vinEvidence=ObdMode09IdentityEvidence(
            recordsByResponder=mapOf("7E8" to listOf(vin), "7EB" to listOf(vin))
        ))
        assertTrue(GmlanMode09Admission.physicallyAttributedEcmVin(matched,vin,true))
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(matched,vin,false))
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(matched,"2G1FA1RXXR0123456",true))
        val unresolved=identity(vinEvidence=ObdMode09IdentityEvidence(
            recordsByResponder=mapOf("7E8" to listOf(vin)),
            unresolvedResponders=setOf("7E8")
        ))
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(unresolved,vin,true))
    }

    @Test fun contradictoryRecordsFromTheSamePhysicalEcmAreNotAdmissible() {
        val other = "2G1FA1RXXR0123456"
        for (records in listOf(
            mapOf("7E8" to listOf(vin, other)),
            mapOf("7E8" to listOf(vin, "")),
            mapOf("7E8" to listOf(vin), "7e8" to listOf(other))
        )) {
            val conflicting = identity(vinEvidence=ObdMode09IdentityEvidence(
                recordsByResponder=records))
            assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(conflicting,vin,true))
        }
        val repeated = identity(vinEvidence=ObdMode09IdentityEvidence(
            recordsByResponder=mapOf("7E8" to listOf(vin, vin), "7EB" to listOf(other))))
        assertTrue(GmlanMode09Admission.physicallyAttributedEcmVin(repeated,vin,true))
    }

    @Test fun mode09ResponderIsNotInferredFromMode01Inventory() {
        val empty=identity()
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(empty,vin,true))
        val wrongIdentity=identity(vinValue="2G1FA1RXXR0123456",
            vinEvidence=ObdMode09IdentityEvidence(recordsByResponder=mapOf("7E8" to listOf(vin))))
        assertFalse(GmlanMode09Admission.physicallyAttributedEcmVin(wrongIdentity,vin,true))
    }
}
