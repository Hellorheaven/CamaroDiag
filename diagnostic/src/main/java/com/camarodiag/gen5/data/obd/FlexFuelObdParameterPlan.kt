package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.domain.model.CamaroGeneration
import com.camarodiag.gen5.domain.model.VehicleProfile
import java.util.Locale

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
    /** Supported Gen5 LFX model years for the current FlexFuel workstream. */
    val supportedModelYears: IntRange = 2012..2015

    /**
     * Calibration-level qualification from controlled individual HP Tuners
     * edits and original/modified BIN comparisons for Camaro 2012 LFX,
     * reference OSID 12648907. These are file offsets, not ECU addresses,
     * DIDs, or executable OBD write definitions.
     */
    data class QualifiedBinCalibrationParameter(
        val editorNumber: Int,
        val binOffset: Int,
        /** Exact original-to-modified observations from the controlled BIN comparisons. */
        val observedComparisons: List<String>
    )

    val qualifiedBinCalibrationParameters: List<QualifiedBinCalibrationParameter> =
        listOf(
            QualifiedBinCalibrationParameter(201, 0x48328, listOf("00 → 01")),
            QualifiedBinCalibrationParameter(20220, 0x48329, listOf("00 → 01")),
            QualifiedBinCalibrationParameter(330, 0x29B3E, listOf("00 → 01")),
            QualifiedBinCalibrationParameter(3145, 0x4831E, listOf(
                "90 Hz = 0x02D0", "100 Hz = 0x0320", "110 Hz = 0x0370", "raw/8"
            )),
            QualifiedBinCalibrationParameter(3146, 0x4831C, listOf(
                "2 % = 0x051E", "5 % = 0x0CCD"
            )),
            QualifiedBinCalibrationParameter(3147, 0x48310, listOf(
                "0.20 L = 000CCCCD", "1 L = 00400000"
            )),
            QualifiedBinCalibrationParameter(3148, 0x48314, listOf(
                "0.65 L = 0029999A", "2 L = 00800000"
            ))
        )

    /** A coupled byte change observed in the 3147 comparison; retained separately. */
    const val crossParameterObservation: String =
        "During a 3147 comparison, 3146 also changed from 0x051E to 0x051F."

    enum class ServiceFamily {
        VERIFIED_OEM_PARAMETER,
        // Commercial E39/E39A tools advertise calibration-area CAN/OBD
        // writes, NOT a validated single-parameter service on OS 12648907.
        DOCUMENTED_CALIBRATION_AREA_OBD,
        UNKNOWN
    }

    enum class IdentityField {
        ECU_FAMILY,
        OPERATING_SYSTEM_ID,
        VIN_CORROBORATION,
        HARDWARE_PART_NUMBER,
        CALIBRATION_ID,
        CALIBRATION_VERIFICATION_NUMBER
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

    internal fun hasCanonicalIdentityToken(value: String?): Boolean {
        if (value.isNullOrBlank() || value != value.trim()) return false
        val normalized = value.lowercase(Locale.ROOT)
        if (normalized in setOf(
                "unknown", "n/a", "na", "none", "null", "pending", "tbd",
                "test", "simulated", "invalid", "no data", "not available",
                "unavailable", "not supported", "-"
            )) return false
        val compact = normalized.removePrefix("0x")
            .replace(Regex("[\\s:_-]"), "")
        return compact.isNotEmpty() &&
            !compact.all { it == '0' } &&
            !compact.all { it == 'f' }
    }

    /**
     * Converts a single profile-validated UDS identity capture into FlexFuel
     * evidence. The caller must independently confirm that the session used a
     * physical adapter (simulation/replay is not sufficient).
     *
     * Returns null for another module/year/engine, a VIN or physical-endpoint
     * mismatch, or any non-canonical identity token. The LFX path is pinned to
     * the standard ECM 7E0 -> 7E8 channel used by the corroborating Mode 09
     * evidence. No values are borrowed from other captures.
     */
    fun evidenceFromProfiledUdsCapture(
        capture: ProfiledUdsIdentityCapture,
        vehicle: VehicleProfile,
        physicalSessionConfirmed: Boolean
    ): Evidence? {
        if (!physicalSessionConfirmed ||
            vehicle.generation != CamaroGeneration.GEN5 ||
            vehicle.modelYear !in supportedModelYears ||
            !vehicle.engine.rpo.trim().equals("LFX", ignoreCase = true) ||
            !capture.moduleId.equals("ECM", ignoreCase = true) ||
            capture.generation != CamaroGeneration.GEN5 ||
            vehicle.modelYear !in capture.modelYears ||
            !capture.engineRpo.trim().equals("LFX", ignoreCase = true) ||
            capture.requestCanId != 0x7E0 ||
            capture.responseCanId != 0x7E8 ||
            capture.extendedCanId ||
            !hasCanonicalIdentityToken(capture.evidenceReference)
        ) return null

        val identity = capture.identity
        val family = identity.controllerFamily
        val osId = identity.operatingSystemId
        val vinPattern = Regex("[A-HJ-NPR-Z0-9]{17}")
        val selectedVin = vehicle.vin.trim().uppercase(Locale.ROOT)
        if (!selectedVin.matches(vinPattern) ||
            com.camarodiag.gen5.domain.model.VehicleVinMatcher.modelYearFromVin(selectedVin) != vehicle.modelYear ||
            !com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(selectedVin) ||
            identity.vin?.matches(vinPattern) != true ||
            !capture.verifiedVin.trim().uppercase(Locale.ROOT).matches(vinPattern) ||
            family !in setOf("E39", "E39A") ||
            family != capture.controllerFamily ||
            family != capture.controllerFamily.uppercase(Locale.ROOT) ||
            osId?.matches(Regex("[0-9]{8}")) != true ||
            osId != osId.trim() || osId == "00000000" ||
            identity.hardwarePartNumber?.let(::hasCanonicalIdentityToken) != true ||
            identity.calibrationId?.let(::hasCanonicalIdentityToken) != true ||
            identity.calibrationVerificationNumber?.let(::hasCanonicalIdentityToken) != true ||
            identity.vin != selectedVin ||
            capture.verifiedVin.trim().uppercase(Locale.ROOT) != selectedVin
        ) return null

        return Evidence(
            modelYear = vehicle.modelYear,
            engineRpo = vehicle.engine.rpo,
            ecuFamily = family,
            operatingSystemId = osId,
            vinCorroborated = true,
            hardwarePartNumber = identity.hardwarePartNumber,
            calibrationId = identity.calibrationId,
            calibrationVerificationNumber = identity.calibrationVerificationNumber
        )
    }

    /**
     * Lists the exact missing physical identity fields. This is intentionally
     * independent of the UI so callers cannot collapse a partial fingerprint
     * into a generic "ECU not identified" message.
     */
    fun missingIdentityFields(evidence: Evidence): List<IdentityField> = buildList {
        if (evidence.ecuFamily !in setOf("E39", "E39A")) add(IdentityField.ECU_FAMILY)
        val osId = evidence.operatingSystemId
        if (osId?.matches(Regex("[0-9]{8}")) != true || osId == "00000000")
            add(IdentityField.OPERATING_SYSTEM_ID)
        if (!evidence.vinCorroborated) add(IdentityField.VIN_CORROBORATION)
        if (!hasCanonicalIdentityToken(evidence.hardwarePartNumber))
            add(IdentityField.HARDWARE_PART_NUMBER)
        if (!hasCanonicalIdentityToken(evidence.calibrationId))
            add(IdentityField.CALIBRATION_ID)
        if (!hasCanonicalIdentityToken(evidence.calibrationVerificationNumber))
            add(IdentityField.CALIBRATION_VERIFICATION_NUMBER)
    }

    /**
     * Returns every outstanding qualification prerequisite in operator order.
     * This is a documentary checklist only: it never sends bytes or grants permission.
     * Reporting all blockers avoids hiding later work behind the first failed gate.
     */
    fun missingRequirements(evidence: Evidence): List<Status> {
        val missing = mutableListOf<Status>()
        // Match the transaction engine's exact physical identity contract:
        // it does not normalize ECU family or OS ID before binding a write profile.
        val identityValid = evidence.modelYear in supportedModelYears &&
            evidence.engineRpo.trim().equals("LFX", ignoreCase = true) &&
            missingIdentityFields(evidence).isEmpty()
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
