package com.camarodiag.gen5.data.obd

/**
 * CamaroDiag 2.1.2 FlexFuel: the operator-facing path is a targeted OEM
 * parameter transaction through the vehicle diagnostic connector, NOT a
 * complete firmware/BIN rewrite. Merely having a BIN offset or tuner label
 * never proves that an ECU exposes a writable diagnostic parameter.
 *
 * The protocol and identifiers must come from an ECU/OS-specific verified
 * definition, not an inferred UDS 0x2E or guessed GM command.
 */
object FlexFuelObdParameterPlan {
    enum class ServiceFamily {
        VERIFIED_OEM_PARAMETER,
        // Commercial E39/E39A tools advertise calibration-area CAN/OBD
        // writes, NOT a validated single-parameter service on OS 12648907.
        DOCUMENTED_CALIBRATION_AREA_OBD,
        UNKNOWN
    }

    enum class Status {
        MISSING_ECU_IDENTITY,
        MISSING_SERVICE_DEFINITION,
        MISSING_CALIBRATION_PROGRAMMING_PROFILE,
        MISSING_READBACK_DEFINITION,
        MISSING_BACKUP_AND_RECOVERY,
        MISSING_FIRST_WRITE_SAFETY_QUALIFICATION,
        READY_FOR_QUALIFIED_REVIEW
    }

    data class Evidence(
        val modelYear: Int,
        val engineRpo: String,
        val ecuFamily: String?,
        val operatingSystemId: String?,
        val vinCorroborated: Boolean,
        // Physical identity must match the transaction engine's exact ECU
        // fingerprint; family + OS ID + VIN alone are not sufficient.
        val hardwarePartNumber: String? = null,
        val calibrationId: String? = null,
        val calibrationVerificationNumber: String? = null,
        val service: ServiceFamily = ServiceFamily.UNKNOWN,
        val parameterIdentifierVerified: Boolean = false,
        val readbackVerified: Boolean = false,
        val targetedWriteVerified: Boolean = false,
        val originalValueBackupVerified: Boolean = false,
        val recoveryProcedureVerified: Boolean = false,
        val noActuationOrPersistentSideEffectsVerified: Boolean = false,
        val independentReadbackVerified: Boolean = false
    )

    private fun hasCanonicalIdentityToken(value: String?): Boolean =
        value != null && value.isNotBlank() && value == value.trim()

    /**
     * Returns every outstanding qualification prerequisite in operator order.
     * This is a documentary checklist only: it never sends bytes or grants permission.
     * Reporting all blockers avoids hiding later work behind the first failed gate.
     */
    fun missingRequirements(evidence: Evidence): List<Status> {
        val missing = mutableListOf<Status>()
        // Match the transaction engine's exact physical identity contract:
        // it does not normalize ECU family or OS ID before binding a write profile.
        val family = evidence.ecuFamily
        val osId = evidence.operatingSystemId
        val identityValid = evidence.modelYear == 2012 &&
            evidence.engineRpo.trim().equals("LFX", ignoreCase = true) &&
            family in setOf("E39", "E39A") &&
            // The currently supported documentary identity reports an eight-digit GM OS ID.
            osId?.matches(Regex("[0-9]{8}")) == true &&
            osId != "00000000" && evidence.vinCorroborated &&
            hasCanonicalIdentityToken(evidence.hardwarePartNumber) &&
            hasCanonicalIdentityToken(evidence.calibrationId) &&
            hasCanonicalIdentityToken(evidence.calibrationVerificationNumber)
        if (!identityValid) missing += Status.MISSING_ECU_IDENTITY

        when {
            evidence.service == ServiceFamily.DOCUMENTED_CALIBRATION_AREA_OBD ->
                missing += Status.MISSING_CALIBRATION_PROGRAMMING_PROFILE
            evidence.service != ServiceFamily.VERIFIED_OEM_PARAMETER ||
                !evidence.parameterIdentifierVerified || !evidence.targetedWriteVerified ->
                missing += Status.MISSING_SERVICE_DEFINITION
        }
        if (!evidence.readbackVerified) missing += Status.MISSING_READBACK_DEFINITION
        if (!evidence.originalValueBackupVerified || !evidence.recoveryProcedureVerified)
            missing += Status.MISSING_BACKUP_AND_RECOVERY
        if (!evidence.noActuationOrPersistentSideEffectsVerified ||
            !evidence.independentReadbackVerified
        ) missing += Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION
        return missing
    }

    /** Documentation-only gate; READY still means review, never write authorization. */
    fun assess(evidence: Evidence): Status =
        missingRequirements(evidence).firstOrNull() ?: Status.READY_FOR_QUALIFIED_REVIEW

    // Only a plan; the ECU write needs its own separately qualified,
    // account/session/vehicle-bound transport operation and consent.
    val implementsEcuWrite: Boolean get() = false
    val requiresFullFirmwareReflash: Boolean get() = false
    val firmwareFileOffsetsAreDiagnosticIdentifiers: Boolean get() = false
}
