package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead
import com.camarodiag.gen5.data.obd.FlexFuelObdParameterPlan
import java.util.Locale

/** Lossless, fully quoted CSV export of the bounded read-only VAT observation. */
internal object FlexFuelVatCandidateCsv {
    fun encode(
        report: GmlanFlexFuelCandidateRead.Report,
        isLatestAttempt: Boolean,
        isReading: Boolean,
        readFailed: Boolean,
        failureReason: FlexFuelVatFailureReason?,
        failureDetail: String?
    ): String = buildString {
        // UTF-8 BOM helps spreadsheet applications preserve accents and detect UTF-8.
        append('\uFEFF')
        appendLine("section,vin,osid,captured_at_epoch_ms,request_can_id,response_can_id,extended_can_id,protocol,request_hex,response_hex,status,identifier,value,detail")
        row("schema", report.vin, report.osid, report.capturedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId), report.extendedCanId,
            report.protocolNumber, "", "", "READ_ONLY_EVIDENCE", "schema",
            "camarodiag-flexfuel-vat-candidate-v1",
            "bounded_observation_export;not_an_ethanol_measurement;not_activation_proof;no_write_authorization")
        row("qualification_scope", report.vin, report.osid, report.capturedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId), report.extendedCanId,
            report.protocolNumber, "", "", "NOT_QUALIFIED", "safety_flags",
            "observation_only=true;ethanol_measurement=false;flexfuel_activation_verified=false;" +
                "parameter_semantics_verified=false;permits_writing=false",
            "Positive responses establish only endpoint response support; no parameter meaning or ECU write route is qualified.")
        row("identity_scope", report.vin, report.osid, report.capturedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId), report.extendedCanId,
            report.protocolNumber, "", "", report.finalIdentityStatus.name, "identity_basis",
            "source=GMLAN_UDS_READ_ONLY;vin_osid_rechecked=" + report.finalIdentityMatched +
                ";ecu_family=UNCONFIRMED;hardware_part_number=NOT_CAPTURED;" +
                "calibration_id=NOT_CAPTURED;cvn=NOT_CAPTURED;session_id=NOT_CAPTURED_IN_REPORT",
            "VIN and OSID observations do not independently identify E39 versus E39A or supply missing ECU identifiers.")
        val reportProvenance = if (isLatestAttempt) "LATEST_ATTEMPT" else "HISTORICAL"
        val latestAttemptStatus = when {
            isReading -> "IN_PROGRESS"
            !isLatestAttempt && readFailed -> "LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED"
            !isLatestAttempt -> "NO_REPORT_FOR_LATEST_ATTEMPT"
            readFailed -> failureReason?.name ?: "FAILED_WITHOUT_CLASSIFICATION"
            report.stoppedOnUnresolvedResponse -> "STOPPED_UNRESOLVED_RESPONSE"
            !report.finalIdentityMatched -> "COMPLETED_IDENTITY_UNCONFIRMED"
            else -> "COMPLETED_IDENTITY_MATCHED"
        }
        row("acquisition", report.vin, report.osid, report.capturedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId), report.extendedCanId,
            report.protocolNumber, "", "", reportProvenance, "latest_attempt_status",
            latestAttemptStatus,
            if (readFailed) failureDetail?.take(180).orEmpty() else "")
        row("report", report.vin, report.osid, report.capturedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId),
            report.extendedCanId, report.protocolNumber, "", "",
            report.finalIdentityStatus.name, "", "",
            if (report.stoppedOnUnresolvedResponse) "stopped_on_unresolved_response" else "")
        row("qualification",report.vin,report.osid,report.capturedAtEpochMillis,
            canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
            "","",report.finalIdentityStatus.name,"",
            "final_identity_matched=" + report.finalIdentityMatched +
                ";stopped_on_unresolved_response=" + report.stoppedOnUnresolvedResponse +
                ";memory_transport_available=" + report.memoryTransportAvailable +
                ";boot_part_transport_available=" + report.bootPartTransportAvailable +
                ";boot_part_stable=" + report.bootPartStable +
                ";boot_part_changed=" + report.bootPartChanged +
                ";boot_part_matches_reference=" + report.bootPartMatchesReference +
                ";transport_synchronized_after_observation_timeout=" + report.transportSynchronizedAfterObservationTimeout +
                ";memory_observation_count=" + report.memoryObservations.size +
                ";memory_positive_count=" + report.memoryObservations.count { it.status == GmlanFlexFuelCandidateRead.Status.POSITIVE } +
                ";memory_negative_count=" + report.memoryObservations.count { it.status == GmlanFlexFuelCandidateRead.Status.NEGATIVE } +
                ";memory_pending_count=" + report.memoryObservations.count { it.status == GmlanFlexFuelCandidateRead.Status.PENDING } +
                ";memory_malformed_count=" + report.memoryObservations.count { it.status == GmlanFlexFuelCandidateRead.Status.MALFORMED } +
                ";memory_read_state=" + when {
                    !report.memoryTransportAvailable -> "UNAVAILABLE"
                    report.memoryObservations.isEmpty() && report.stoppedOnUnresolvedResponse ->
                        "NOT_ATTEMPTED_AFTER_UNRESOLVED_RESPONSE"
                    report.memoryObservations.isEmpty() -> "NO_OBSERVATIONS"
                    report.memoryObservations.size < 7 && report.stoppedOnUnresolvedResponse ->
                        "PARTIAL_STOPPED"
                    report.memoryObservations.size < 7 -> "PARTIAL"
                    else -> "ALL_FIELDS_ATTEMPTED"
                },
            "parameter_semantics_verified=" + report.parameterSemanticsVerified +
                ";permits_writing=" + report.permitsWriting)
        // Keep the historical calibration evidence in the same archive regardless
        // of whether this attempt produced a VAT report.
        appendBinCalibrationEvidence(
            report.vin, report.osid, report.capturedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId),
            report.extendedCanId, report.protocolNumber
        )

        val referenceObservation = report.observations.singleOrNull { it.did == 0x20A3 }
        val referenceRange = GmlanFlexFuelCandidateRead.referenceSourceRange(report)
        row("reference_bin_projection",report.vin,report.osid,report.capturedAtEpochMillis,
            canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
            referenceObservation?.requestHex,referenceObservation?.responseHex,
            if(referenceRange == null) "UNAVAILABLE" else "REFERENCE_HYPOTHESIS",
            "0x20A3",referenceRange?.let { it.first.toString() + ".." + it.last } ?: "",
            "derived_from_captured_did_response;unit_unconfirmed;not_a_live_fuel_measurement;not_write_authorization")
        report.bootPartBefore?.let { boot ->
            row("boot_part_before",report.vin,report.osid,report.capturedAtEpochMillis,
                canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
                boot.requestHex,boot.responseHex,boot.status.name,"0x1AC0",boot.partNumber,boot.negativeCode)
        }
        report.observations.forEach { item ->
            row("did",report.vin,report.osid,report.capturedAtEpochMillis,
                canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
                item.requestHex,item.responseHex,item.status.name,
                "0x%04X".format(Locale.ROOT,item.did),item.bytesHex,item.negativeCode)
        }
        report.memoryObservations.forEach { item ->
            row("memory",report.vin,report.osid,report.capturedAtEpochMillis,
                canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
                item.requestHex,item.responseHex,item.status.name,
                "0x%X".format(Locale.ROOT,item.field.address),
                "width=" + item.field.width + ";raw=" + item.unsignedRaw,item.negativeCode)
        }
        report.bootPartAfter?.let { boot ->
            row("boot_part_after",report.vin,report.osid,report.capturedAtEpochMillis,
                canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
                boot.requestHex,boot.responseHex,boot.status.name,"0x1AC0",boot.partNumber,boot.negativeCode)
        }
    }

    /** Export a failed first attempt when no observation report was ever published. */
    fun encodeAttemptWithoutReport(
        vin: String,
        osid: Long,
        responseCanId: String,
        failureReason: FlexFuelVatFailureReason?,
        failureDetail: String?
    ): String = buildString {
        append('\uFEFF')
        appendLine("section,vin,osid,captured_at_epoch_ms,request_can_id,response_can_id,extended_can_id,protocol,request_hex,response_hex,status,identifier,value,detail")
        row("schema", vin, osid, "", "", responseCanId, "", "", "", "",
            "READ_ONLY_EVIDENCE", "schema", "camarodiag-flexfuel-vat-candidate-v1",
            "failure_export_only;no_observation_report;not_an_ethanol_measurement;not_activation_proof")
        row("qualification_scope", vin, osid, "", "", responseCanId, "", "", "", "",
            "NOT_QUALIFIED", "safety_flags",
            "observation_only=true;ethanol_measurement=false;flexfuel_activation_verified=false;" +
                "parameter_semantics_verified=false;permits_writing=false",
            "No observation report was published; this row records failure context only.")
        row("identity_scope", vin, osid, "", "", responseCanId, "", "", "", "",
            "IDENTITY_CONTEXT_ONLY", "identity_basis",
            "source=GMLAN_UDS_READ_ONLY;vin_osid_from_prior_identity_observation;" +
                "ecu_family=UNCONFIRMED;hardware_part_number=NOT_CAPTURED;" +
                "calibration_id=NOT_CAPTURED;cvn=NOT_CAPTURED;session_id=NOT_CAPTURED_IN_REPORT",
            "No candidate report or final identity recheck is available in this failure export.")
        row("acquisition", vin, osid, "", "", responseCanId, "", "", "", "",
            "NO_REPORT", "latest_attempt_status",
            failureReason?.name ?: "FAILED_WITHOUT_CLASSIFICATION",
            failureDetail?.take(180).orEmpty())
        row("report", vin, osid, "", "", responseCanId, "", "", "", "",
            "NO_REPORT", "", "", "no_observation_report_published")
        // These are pre-existing, controlled BIN comparison facts, not
        // observations from the failed ECU acquisition. Keep capture/session
        // fields empty and retain their independent reference OSID in detail.
        appendBinCalibrationEvidence(vin, osid, "", "", responseCanId, "", "")
    }

    private fun StringBuilder.appendBinCalibrationEvidence(
        vin: String,
        osid: Any?,
        capturedAtEpochMillis: Any?,
        requestCanId: Any?,
        responseCanId: Any?,
        extendedCanId: Any?,
        protocolNumber: Any?
    ) {
        FlexFuelObdParameterPlan.qualifiedBinCalibrationParameters.forEach { parameter ->
            row("bin_calibration_parameter", vin, osid, capturedAtEpochMillis,
                requestCanId, responseCanId, extendedCanId, protocolNumber,
                "", "", "QUALIFIED_CALIBRATION_MAPPING",
                "HP_Tuners_" + parameter.editorNumber,
                "bin_file_offset=0x%X".format(Locale.ROOT, parameter.binOffset) +
                    ";observed_comparisons=" + parameter.observedComparisons.joinToString("|"),
                "historical_controlled_hp_tuners_bin_comparison;reference_osid=12648907;" +
                    "not_an_ecu_memory_address;not_a_did;not_a_vat_parameter_mapping")
        }
        row("bin_calibration_cross_observation", vin, osid, capturedAtEpochMillis,
            requestCanId, responseCanId, extendedCanId, protocolNumber,
            "", "", "HISTORICAL_CROSS_OBSERVATION",
            "HP_Tuners_3147_and_3146",
            FlexFuelObdParameterPlan.crossParameterObservation,
            "preserved_as_a_separate_observation;does_not_change_individual_parameter_qualification")
    }

    private fun canId(value: Int?): String? =
        value?.let { "0x%X".format(Locale.ROOT,it) }

    private fun StringBuilder.row(vararg values: Any?) {
        appendLine(values.joinToString(",") { value ->
            val text = value?.toString().orEmpty()
            "\"" + text.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\""
        })
    }
}
