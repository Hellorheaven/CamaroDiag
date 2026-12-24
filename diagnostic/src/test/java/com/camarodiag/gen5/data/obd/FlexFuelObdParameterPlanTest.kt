package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class FlexFuelObdParameterPlanTest {
    private fun identity() = FlexFuelObdParameterPlan.Evidence(
        modelYear = 2012, engineRpo = "LFX", ecuFamily = "E39",
        operatingSystemId = "12648907", vinCorroborated = true,
        hardwarePartNumber = "12681234",
        calibrationId = "12648907",
        calibrationVerificationNumber = "AB12"
    )

    @Test fun missingRequirementsReportsEveryOutstandingGateInOrder() {
        val plan = FlexFuelObdParameterPlan
        assertEquals(
            listOf(
                FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
                FlexFuelObdParameterPlan.Status.MISSING_SERVICE_DEFINITION,
                FlexFuelObdParameterPlan.Status.MISSING_READBACK_DEFINITION,
                FlexFuelObdParameterPlan.Status.MISSING_BACKUP_AND_RECOVERY,
                FlexFuelObdParameterPlan.Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION
            ),
            plan.missingRequirements(identity().copy(vinCorroborated = false))
        )

        val complete = identity().copy(
            service = FlexFuelObdParameterPlan.ServiceFamily.VERIFIED_OEM_PARAMETER,
            parameterIdentifierVerified = true,
            targetedWriteVerified = true,
            readbackVerified = true,
            originalValueBackupVerified = true,
            recoveryProcedureVerified = true,
            noActuationOrPersistentSideEffectsVerified = true,
            independentReadbackVerified = true
        )
        assertTrue(plan.missingRequirements(complete).isEmpty())
        assertEquals(FlexFuelObdParameterPlan.Status.READY_FOR_QUALIFIED_REVIEW,
            plan.assess(complete))
    }

    @Test fun calibrationAreaRouteIsReportedSeparatelyFromTargetedParameterService() {
        val candidate = identity().copy(
            service = FlexFuelObdParameterPlan.ServiceFamily.DOCUMENTED_CALIBRATION_AREA_OBD
        )
        assertEquals(
            FlexFuelObdParameterPlan.Status.MISSING_CALIBRATION_PROGRAMMING_PROFILE,
            FlexFuelObdParameterPlan.missingRequirements(candidate).first()
        )
    }

    @Test fun identifiedEcuAndFirmwareOffsetsDoNotAuthorizeAnObdWrite() {
        val plan = FlexFuelObdParameterPlan
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_SERVICE_DEFINITION, plan.assess(identity()))
        assertFalse(plan.implementsEcuWrite)
        assertFalse(plan.requiresFullFirmwareReflash)
        assertFalse(plan.firmwareFileOffsetsAreDiagnosticIdentifiers)
    }

    @Test fun vendorReportedObdCalibrationAreaIsNotAnAuthorizedParameterWrite() {
        val plan = FlexFuelObdParameterPlan
        val documentary = identity().copy(
            service = FlexFuelObdParameterPlan.ServiceFamily.DOCUMENTED_CALIBRATION_AREA_OBD,
            // Even falsely supplied positive flags must not authorize the
            // calibration route without a separate executable OEM profile.
            parameterIdentifierVerified = true,
            targetedWriteVerified = true,
            readbackVerified = true,
            originalValueBackupVerified = true,
            recoveryProcedureVerified = true
        )
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_CALIBRATION_PROGRAMMING_PROFILE,
            plan.assess(documentary))
        assertFalse(plan.implementsEcuWrite)
    }

    @Test fun validatedServiceStillRequiresActualReadbackAndBackup() {
        val plan = FlexFuelObdParameterPlan
        val candidate = identity().copy(
            service = FlexFuelObdParameterPlan.ServiceFamily.VERIFIED_OEM_PARAMETER,
            parameterIdentifierVerified = true, targetedWriteVerified = true
        )
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_READBACK_DEFINITION, plan.assess(candidate))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_BACKUP_AND_RECOVERY,
            plan.assess(candidate.copy(readbackVerified = true)))
        val backedUp = candidate.copy(readbackVerified = true,
            originalValueBackupVerified = true, recoveryProcedureVerified = true)
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION,
            plan.assess(backedUp))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION,
            plan.assess(backedUp.copy(independentReadbackVerified = true)))
        assertEquals(FlexFuelObdParameterPlan.Status.READY_FOR_QUALIFIED_REVIEW,
            plan.assess(backedUp.copy(
                noActuationOrPersistentSideEffectsVerified = true,
                independentReadbackVerified = true)))
    }


    @Test fun firstWriteRequiresEvidenceOfNoSideEffectsAndIndependentReadback() {
        val candidate = identity().copy(
            service = FlexFuelObdParameterPlan.ServiceFamily.VERIFIED_OEM_PARAMETER,
            parameterIdentifierVerified = true,
            targetedWriteVerified = true,
            readbackVerified = true,
            originalValueBackupVerified = true,
            recoveryProcedureVerified = true,
            noActuationOrPersistentSideEffectsVerified = true
        )
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION,
            FlexFuelObdParameterPlan.assess(candidate))
        assertEquals(FlexFuelObdParameterPlan.Status.READY_FOR_QUALIFIED_REVIEW,
            FlexFuelObdParameterPlan.assess(candidate.copy(independentReadbackVerified = true)))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION,
            FlexFuelObdParameterPlan.assess(candidate.copy(noActuationOrPersistentSideEffectsVerified = false,
                independentReadbackVerified = true)))
    }

    @Test fun physicalIdentityTokensMustMatchTransactionCanonicalForm() {
        val canonical = identity().copy(engineRpo = " lfx ")
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_SERVICE_DEFINITION,
            FlexFuelObdParameterPlan.assess(canonical))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(canonical.copy(ecuFamily = " e39a ")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(canonical.copy(ecuFamily = "e39a")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(canonical.copy(operatingSystemId = " 12648907 ")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(canonical.copy(operatingSystemId = "1264890")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(canonical.copy(operatingSystemId = "12648907x")))
    }


    @Test fun missingIdentityFieldsAreReportedIndividuallyAndInStableOrder() {
        val complete = identity()
        assertTrue(FlexFuelObdParameterPlan.missingIdentityFields(complete).isEmpty())
        assertEquals(
            listOf(
                FlexFuelObdParameterPlan.IdentityField.ECU_FAMILY,
                FlexFuelObdParameterPlan.IdentityField.OPERATING_SYSTEM_ID,
                FlexFuelObdParameterPlan.IdentityField.VIN_CORROBORATION,
                FlexFuelObdParameterPlan.IdentityField.HARDWARE_PART_NUMBER,
                FlexFuelObdParameterPlan.IdentityField.CALIBRATION_ID,
                FlexFuelObdParameterPlan.IdentityField.CALIBRATION_VERIFICATION_NUMBER
            ),
            FlexFuelObdParameterPlan.missingIdentityFields(complete.copy(
                ecuFamily = "ECM",
                operatingSystemId = null,
                vinCorroborated = false,
                hardwarePartNumber = null,
                calibrationId = null,
                calibrationVerificationNumber = null
            ))
        )
        assertEquals(
            listOf(FlexFuelObdParameterPlan.IdentityField.HARDWARE_PART_NUMBER),
            FlexFuelObdParameterPlan.missingIdentityFields(complete.copy(hardwarePartNumber = " "))
        )
        assertEquals(
            listOf(FlexFuelObdParameterPlan.IdentityField.OPERATING_SYSTEM_ID),
            FlexFuelObdParameterPlan.missingIdentityFields(complete.copy(operatingSystemId = " 12648907 "))
        )
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(complete.copy(modelYear = 2013)))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            FlexFuelObdParameterPlan.assess(complete.copy(engineRpo = "LLT")))
    }

    @Test fun physicalIdentityRequiresHardwareCalibrationAndCvnOnTheSameProfile() {
        val plan = FlexFuelObdParameterPlan
        val complete = identity()
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_SERVICE_DEFINITION,
            plan.assess(complete))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(hardwarePartNumber = null)))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(hardwarePartNumber = "  ")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(calibrationId = null)))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(calibrationVerificationNumber = null)))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(calibrationVerificationNumber = " ")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(hardwarePartNumber = " HW-TEST")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(calibrationId = "CAL-TEST ")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY,
            plan.assess(complete.copy(calibrationVerificationNumber = " AB12")))
    }

    @Test fun unknownEcuAndAnotherEngineAreNotTreatedAsCompatible() {
        val plan = FlexFuelObdParameterPlan
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY, plan.assess(identity().copy(ecuFamily = null)))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY, plan.assess(identity().copy(engineRpo = "LS3")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY, plan.assess(identity().copy(operatingSystemId = "UNKNOWN")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY, plan.assess(identity().copy(operatingSystemId = "0x48328")))
        assertEquals(FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY, plan.assess(identity().copy(operatingSystemId = "00000000")))
    }
}
