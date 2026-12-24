package com.camarodiag.gen5.ui

import com.camarodiag.gen5.domain.model.CamaroEngine
import com.camarodiag.gen5.domain.model.CamaroGeneration
import com.camarodiag.gen5.domain.model.VehicleProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlexFuelVatCandidateReadPolicyTest {
    private val vin = "1G1FA1RXXR0123456"
    private val vehicle = VehicleProfile(
        modelYear = 2012,
        generation = CamaroGeneration.GEN5,
        engine = CamaroEngine.LFX,
        vin = vin
    )

    private fun validInput() = FlexFuelVatCandidateReadPolicy.Input(
        vehicle = vehicle,
        matchingPhysicalCamaro = true,
        demoMode = false,
        simulationActive = false,
        identityFromSimulation = false,
        physicalEcmVinMode09Matched = true,
        mode09Vin = vin,
        mode09VinMatches = true,
        gmlanIdentity = FlexFuelVatCandidateReadPolicy.GmlanObservation(
            vin = vin,
            operatingSystemId = 12648907L,
            responseCanId = "7E8"
        ),
        gmlanIdentityFailed = false,
        availableUdsReadProfiles = setOf(33)
    )

    @Test fun admitsOnlyTheFullyCorroborated2012LfxPhysicalCandidateRoute() {
        assertTrue(FlexFuelVatCandidateReadPolicy.allows(validInput()))
    }

    @Test fun rejectsOtherVehicleYearsAndEngineFamilies() {
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(validInput().copy(
            vehicle = vehicle.copy(modelYear = 2013)
        )))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(validInput().copy(
            vehicle = vehicle.copy(engine = CamaroEngine.LLT)
        )))
    }

    @Test fun rejectsDemoSimulationAndUnmatchedPhysicalVehicleContexts() {
        val input = validInput()
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(demoMode = true)))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(simulationActive = true)))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(identityFromSimulation = true)))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(matchingPhysicalCamaro = false)))
    }

    @Test fun requiresTheMode09VinToBeAttributedAndMatchedToTheSelectedVehicle() {
        val input = validInput()
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(
            input.copy(physicalEcmVinMode09Matched = false)
        ))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(mode09Vin = "1G1FA1RXXR0123457")))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(mode09VinMatches = false)))
    }

    @Test fun requiresTheExpectedGmlanIdentityAndPhysicalEcmResponder() {
        val input = validInput()
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(gmlanIdentity = null)))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(gmlanIdentityFailed = true)))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(
            gmlanIdentity = input.gmlanIdentity!!.copy(operatingSystemId = 12648908L)
        )))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(
            gmlanIdentity = input.gmlanIdentity!!.copy(responseCanId = "7E9")
        )))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(input.copy(
            gmlanIdentity = input.gmlanIdentity!!.copy(vin = "1G1FA1RXXR0123457")
        )))
    }

    @Test fun transportCapabilityMustIncludeTheSupportedStandardCanProfile() {
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(
            validInput().copy(availableUdsReadProfiles = emptySet())
        ))
        assertFalse(FlexFuelVatCandidateReadPolicy.allows(
            validInput().copy(availableUdsReadProfiles = setOf(34))
        ))
    }
}
