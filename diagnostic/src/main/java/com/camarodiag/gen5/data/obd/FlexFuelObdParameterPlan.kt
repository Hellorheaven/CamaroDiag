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
        UNKNOWN
    }

    enum class Status {
        MISSING_ECU_IDENTITY,
        MISSING_SERVICE_DEFINITION,
        MISSING_READBACK_DEFINITION,
        MISSING_BACKUP_AND_RECOVERY,
        READY_FOR_QUALIFIED_REVIEW
    }

    data class Evidence(
        val modelYear: Int,
        val engineRpo: String,
        val ecuFamily: String?,
        val operatingSystemId: String?,
        val vinCorroborated: Boolean,
        val service: ServiceFamily = ServiceFamily.UNKNOWN,
        val parameterIdentifierVerified: Boolean = false,
        val readbackVerified: Boolean = false,
        val targetedWriteVerified: Boolean = false,
        val originalValueBackupVerified: Boolean = false,
        val recoveryProcedureVerified: Boolean = false
    )

    /** Documentation-only gate; never sends bytes or grants permission. */
    fun assess(evidence: Evidence): Status {
        if (evidence.modelYear != 2012 ||
            !evidence.engineRpo.equals("LFX", ignoreCase = true) ||
            evidence.ecuFamily !in setOf("E39", "E39A") ||
            // The currently supported 2012 E39/E39A documentary identity
            // reports an eight-digit GM OS ID. Placeholders and BIN offsets
            // are not physical ECU identity evidence.
            evidence.operatingSystemId?.matches(Regex("[0-9]{8}")) != true ||
            evidence.operatingSystemId == "00000000" ||
            !evidence.vinCorroborated
        ) return Status.MISSING_ECU_IDENTITY
        if (evidence.service != ServiceFamily.VERIFIED_OEM_PARAMETER ||
            !evidence.parameterIdentifierVerified || !evidence.targetedWriteVerified
        ) return Status.MISSING_SERVICE_DEFINITION
        if (!evidence.readbackVerified) return Status.MISSING_READBACK_DEFINITION
        if (!evidence.originalValueBackupVerified || !evidence.recoveryProcedureVerified)
            return Status.MISSING_BACKUP_AND_RECOVERY
        return Status.READY_FOR_QUALIFIED_REVIEW
    }

    // Only a plan; the ECU write needs its own separately qualified,
    // account/session/vehicle-bound transport operation and consent.
    val implementsEcuWrite: Boolean get() = false
    val requiresFullFirmwareReflash: Boolean get() = false
    val firmwareFileOffsetsAreDiagnosticIdentifiers: Boolean get() = false
}
