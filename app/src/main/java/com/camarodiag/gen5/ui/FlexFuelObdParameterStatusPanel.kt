package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.FlexFuelObdParameterPlan
import com.camarodiag.gen5.data.obd.FlexFuelObdParameterTransaction
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import java.util.Locale

/**
 * No ECU write is offered here. Physical OBD access is the intended route
 * for future qualified individual FlexFuel parameters, not a BIN/flash upload.
 * A named controller in a scan is a candidate identity, never write consent.
 */
@Composable
internal fun FlexFuelObdParameterStatusPanel(
    state: CalibrationWorkspaceState,
    selectedVin: String,
    modelYear: Int = 2012
) {
    val vin = selectedVin.trim().uppercase(Locale.ROOT)
    val physicallyCorroborated = !state.ecuIdentityFromSimulation &&
        state.physicalEcmVinMode09Matched &&
        state.ecuVinResponse.trim().uppercase(Locale.ROOT) == vin && state.vinComparison?.matches == true &&
        modelYear in FlexFuelObdParameterPlan.supportedModelYears &&
        state.vinModelYear == modelYear
    // Use the current Mode 09 ECM name only when its VIN is attributed
    // to the physical ECM responder. The LFX 2012 fuel-history capture is
    // intentionally not a prerequisite for the 2013-2015 identity-only card.
    val reportedFamilyCandidate = state.ecuNameResponse.trim().uppercase(Locale.ROOT)
        .takeIf { physicallyCorroborated && (it == "E39" || it == "E39A") }
    // Tie the GMLAN OSID to the exact responder already observed during
    // the current physical Mode 09 identification. fuelIdentityCurrent is
    // populated only by the special 2012 fuel-history path and must not be a
    // prerequisite for 2013–2015 LFX identity-only qualification.
    val observedResponderIds = state.respondingEcuAddresses.mapNotNull { address ->
        address.trim().removePrefix("0x").removePrefix("0X")
            .takeIf(String::isNotEmpty)?.toIntOrNull(16)
    }.toSet()
    val osId = state.gmlanIdentity?.takeIf { identity ->
        val gmlanResponderId = identity.responseCanId.toIntOrNull(16)
        physicallyCorroborated && !state.gmlanIdentityFailed && identity.vin.trim().uppercase(Locale.ROOT) == vin &&
            // The physical VIN admission is specifically attributed to the
            // Camaro ECM's 7E8 responder; do not accept another observed ECU.
            identity.responseCanId.length == 3 &&
            gmlanResponderId != null && gmlanResponderId == 0x7E8 &&
            gmlanResponderId in observedResponderIds
    }?.operatingSystemId

    // There is currently no verified GM targeted FlexFuel service for this
    // ECU/OS. Never infer one from GDS2 labels, HPT names or firmware offsets.
    // The model year is taken only from the ECU VIN already corroborated
    // against the selected vehicle VIN and decoded to the selected year.
    // Never silently treat an unknown or unsupported VIN year as 2012.
    val corroboratedModelYear = modelYear.takeIf {
        physicallyCorroborated &&
            modelYear in FlexFuelObdParameterPlan.supportedModelYears &&
            state.vinModelYear == modelYear
    } ?: 0
    val evidence = FlexFuelObdParameterPlan.Evidence(
        modelYear = corroboratedModelYear,
        engineRpo = "LFX",
        // Mode 09 ECU name is a reported label, not a profile-validated
        // controller-family field. Keep it visible as a candidate only.
        ecuFamily = null,
        operatingSystemId = osId?.toString(),
        vinCorroborated = physicallyCorroborated,
        // The current UI does not yet receive a single ProfiledUdsReadSession
        // capture containing the complete six-field identity fingerprint. Keep them
        // explicitly absent; never borrow Mode 09 or another screen's values.
        hardwarePartNumber = null,
        calibrationId = null,
        calibrationVerificationNumber = null,
        // The requested route is a single parameter, never silently
        // substituted with a vendor's calibration-area programming method.
        service = FlexFuelObdParameterPlan.ServiceFamily.UNKNOWN
    )
    // The current Mode 09 adapter API returns CALID/CVN lists without a
    // per-responder mapping. Preserve them as observations for the operator,
    // but never promote them into the E39/E39A profile evidence above.
    val observedCalids = state.calibrationIdResponse.lineSequence()
        .map(String::trim).filter(String::isNotEmpty).take(6).joinToString(" · ")
    val observedCvns = state.cvnResponse.lineSequence()
        .map(String::trim).filter(String::isNotEmpty).take(6).joinToString(" · ")
    val status = FlexFuelObdParameterPlan.assess(evidence)
    val missingRequirements = FlexFuelObdParameterPlan.missingRequirements(evidence)
    val missingIdentityFields = FlexFuelObdParameterPlan.missingIdentityFields(evidence)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.flexfuel_obd_parameters_title),
            color = CamaroAmber, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.flexfuel_obd_parameters_route),
            color = TextMuted, fontSize = 12.sp)
        Text(stringResource(R.string.flexfuel_obd_parameters_profile_unavailable),
            color = CamaroAmber, fontSize = 11.sp)
        Text(stringResource(R.string.flexfuel_obd_parameters_observed_identity,
            reportedFamilyCandidate ?: "—", osId?.toString() ?: "—",
            stringResource(if (physicallyCorroborated) R.string.flexfuel_obd_vin_match_verified
                else R.string.flexfuel_obd_vin_match_unverified)),
            color = TextMuted, fontSize = 11.sp)
        Text(stringResource(R.string.flexfuel_obd_parameters_candidate_note),
            color = TextMuted, fontSize = 11.sp)
        if (observedCalids.isNotEmpty()) {
            Text(stringResource(R.string.flexfuel_obd_parameters_mode09_calid, observedCalids),
                color = TextMuted, fontSize = 11.sp)
        }
        if (observedCvns.isNotEmpty()) {
            Text(stringResource(R.string.flexfuel_obd_parameters_mode09_cvn, observedCvns),
                color = TextMuted, fontSize = 11.sp)
        }
        if (observedCalids.isNotEmpty() || observedCvns.isNotEmpty()) {
            Text(stringResource(R.string.flexfuel_obd_parameters_mode09_provenance),
                color = TextMuted, fontSize = 11.sp)
        }
        if (modelYear == 2012) {
            Text(stringResource(R.string.flexfuel_bin_parameter_qualification_title),
                color = CamaroAmber, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(stringResource(R.string.flexfuel_bin_parameter_qualification_summary),
                color = TextMuted, fontSize = 11.sp)
            FlexFuelObdParameterPlan.qualifiedBinCalibrationParameters.forEach { parameter ->
                Text(stringResource(
                    R.string.flexfuel_bin_parameter_qualification_row,
                    parameter.editorNumber,
                    parameter.binOffset,
                    parameter.observedComparisons.joinToString(" · ")
                ), color = TextMuted, fontSize = 11.sp)
            }
            Text(stringResource(R.string.flexfuel_bin_parameter_cross_observation),
                color = TextMuted, fontSize = 11.sp)
        }
        if (missingIdentityFields.isNotEmpty()) {
            Text(stringResource(R.string.flexfuel_obd_identity_fields_missing),
                color = CamaroAmber, fontSize = 12.sp)
            missingIdentityFields.forEach { field ->
                val label = when (field) {
                    FlexFuelObdParameterPlan.IdentityField.ECU_FAMILY -> R.string.flexfuel_obd_identity_field_family
                    FlexFuelObdParameterPlan.IdentityField.OPERATING_SYSTEM_ID -> R.string.flexfuel_obd_identity_field_osid
                    FlexFuelObdParameterPlan.IdentityField.VIN_CORROBORATION -> R.string.flexfuel_obd_identity_field_vin
                    FlexFuelObdParameterPlan.IdentityField.HARDWARE_PART_NUMBER -> R.string.flexfuel_obd_identity_field_hardware
                    FlexFuelObdParameterPlan.IdentityField.CALIBRATION_ID -> R.string.flexfuel_obd_identity_field_calibration
                    FlexFuelObdParameterPlan.IdentityField.CALIBRATION_VERIFICATION_NUMBER -> R.string.flexfuel_obd_identity_field_cvn
                }
                Text("• " + stringResource(label), color = TextMuted, fontSize = 11.sp)
            }
        }
        if (status == FlexFuelObdParameterPlan.Status.READY_FOR_QUALIFIED_REVIEW && missingRequirements.isEmpty()) {
            Text(stringResource(R.string.flexfuel_obd_parameters_review),
                color = CamaroAmber, fontSize = 12.sp)
        } else {
            missingRequirements
                .filterNot { it == FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY &&
                    missingIdentityFields.isNotEmpty() }
                .forEach { requirement ->
                val message = when (requirement) {
                    FlexFuelObdParameterPlan.Status.MISSING_ECU_IDENTITY ->
                        R.string.flexfuel_obd_parameters_identity
                    FlexFuelObdParameterPlan.Status.MISSING_SERVICE_DEFINITION ->
                        R.string.flexfuel_obd_parameters_service
                    FlexFuelObdParameterPlan.Status.MISSING_CALIBRATION_PROGRAMMING_PROFILE ->
                        R.string.flexfuel_obd_parameters_calibration_programming_profile
                    FlexFuelObdParameterPlan.Status.MISSING_READBACK_DEFINITION ->
                        R.string.flexfuel_obd_parameters_readback
                    FlexFuelObdParameterPlan.Status.MISSING_BACKUP_AND_RECOVERY ->
                        R.string.flexfuel_obd_parameters_backup
                    FlexFuelObdParameterPlan.Status.MISSING_FIRST_WRITE_SAFETY_QUALIFICATION ->
                        R.string.flexfuel_obd_parameters_first_write_safety
                    FlexFuelObdParameterPlan.Status.READY_FOR_QUALIFIED_REVIEW -> null
                }
                message?.let {
                    Text(stringResource(it), color = CamaroAmber, fontSize = 12.sp)
                }
            }
        }
        Text(stringResource(R.string.flexfuel_targeted_transaction_status,
            FlexFuelObdParameterTransaction.qualifiedEditorNumbers.size),
            color = TextMuted, fontSize = 12.sp)
        Text(stringResource(R.string.flexfuel_obd_parameters_disabled),
            color = TextMuted, fontSize = 11.sp)
    }
}
