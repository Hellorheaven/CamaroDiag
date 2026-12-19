package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class FlexFuelObdParameterPlanTest {
    private fun identity() = FlexFuelObdParameterPlan.Evidence(
        modelYear = 2012, engineRpo = "LFX", ecuFamily = "E39",
        operatingSystemId = "12648907", vinCorroborated = true
    )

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
        assertEquals(FlexFuelObdParameterPlan.Status.READY_FOR_QUALIFIED_REVIEW,
            plan.assess(candidate.copy(readbackVerified = true,
                originalValueBackupVerified = true, recoveryProcedureVerified = true)))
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
