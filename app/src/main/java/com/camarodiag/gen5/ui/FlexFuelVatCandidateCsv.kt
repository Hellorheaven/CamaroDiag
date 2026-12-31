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
        failureDetail: String?,
        latestAttemptConnectionGeneration: Long? = null,
        latestAttemptAcquisitionGeneration: Long? = null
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
                "calibration_id=NOT_CAPTURED;cvn=NOT_CAPTURED;" +
                "transport_session_epoch=" + (report.transportSessionEpoch?.toString() ?: "NOT_CAPTURED_IN_REPORT"),
            "VIN and OSID observations do not independently identify E39 versus E39A or supply missing ECU identifiers.")
        val reportBelongsToLatestAttempt = latestAttemptConnectionGeneration != null &&
            latestAttemptAcquisitionGeneration != null &&
            report.connectionGeneration == latestAttemptConnectionGeneration &&
            report.acquisitionGeneration == latestAttemptAcquisitionGeneration
        val reportIsCurrentAttempt = isLatestAttempt && reportBelongsToLatestAttempt
        val reportProvenance = if (reportIsCurrentAttempt) "LATEST_ATTEMPT" else "HISTORICAL"
        val latestAttemptStatus = when {
            isReading -> "IN_PROGRESS"
            !reportIsCurrentAttempt && reportBelongsToLatestAttempt ->
                "LATEST_ATTEMPT_REPORT_RETAINED_AS_HISTORICAL"
            !reportBelongsToLatestAttempt && readFailed ->
                "LATEST_ATTEMPT_FAILED_PRIOR_REPORT_RETAINED"
            !reportBelongsToLatestAttempt -> "NO_REPORT_FOR_LATEST_ATTEMPT"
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
        row("transport_provenance", report.vin, report.osid, report.acquisitionStartedAtEpochMillis,
            canId(report.requestCanId), canId(report.responseCanId), report.extendedCanId,
            report.protocolNumber, "", "", "PHYSICAL_READ_ONLY", "transport_context",
            "adapter_kind=" + (report.adapterKind ?: "UNKNOWN_NOT_RECORDED") +
                ";adapter_hardware_id=" + (report.adapterHardwareId ?: "UNKNOWN_NOT_RECORDED") +
                ";transport=" + (report.transportKind ?: "UNKNOWN_NOT_RECORDED") +
                ";transport_session_epoch=" + (report.transportSessionEpoch?.toString() ?: "UNKNOWN_NOT_RECORDED") +
                ";connection_generation=" + (report.connectionGeneration?.toString() ?: "UNKNOWN_NOT_RECORDED") +
                ";acquisition_generation=" + (report.acquisitionGeneration?.toString() ?: "UNKNOWN_NOT_RECORDED") +
                ";latest_attempt_connection_generation=" + (latestAttemptConnectionGeneration?.toString() ?: "UNKNOWN_NOT_RECORDED") +
                ";latest_attempt_acquisition_generation=" + (latestAttemptAcquisitionGeneration?.toString() ?: "UNKNOWN_NOT_RECORDED") +
                ";report_matches_latest_attempt=" + reportBelongsToLatestAttempt,
            "acquisition_started_at_epoch_ms=" + report.acquisitionStartedAtEpochMillis +
                ";report_captured_at_epoch_ms=" + report.capturedAtEpochMillis +
                ";simulated=false;source=selected_physical_uds_session")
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
                ";calibration_memory_read_disposition=" + report.memoryReadDisposition.name +
                ";boot_part_transport_available=" + report.bootPartTransportAvailable +
                ";boot_part_stable=" + report.bootPartStable +
                ";boot_part_changed=" + report.bootPartChanged +
                ";boot_part_matches_reference=" + report.bootPartMatchesReference +
                ";transport_synchronized_after_observation_timeout=" + report.transportSynchronizedAfterObservationTimeout +
                ";parameter_semantics_verified=" + report.parameterSemanticsVerified +
                ";permits_writing=" + report.permitsWriting)
        // Keep the historical calibration evidence in the same archive regardless
        // of whether this attempt produced a VAT report.
        appendBinCalibrationEvidence()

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
        report.bootPartAfter?.let { boot ->
            row("boot_part_after",report.vin,report.osid,report.capturedAtEpochMillis,
                canId(report.requestCanId),canId(report.responseCanId),report.extendedCanId,report.protocolNumber,
                boot.requestHex,boot.responseHex,boot.status.name,"0x1AC0",boot.partNumber,boot.negativeCode)
        }
    }

    /** Export a failed first attempt without promoting selected-vehicle data to ECU identity. */
    fun encodeAttemptWithoutReport(
        attemptContext: FlexFuelVatAttemptContext,
        failureReason: FlexFuelVatFailureReason?,
        failureDetail: String?,
    ): String = buildString {
        append('\uFEFF')
        appendLine("section,vin,osid,captured_at_epoch_ms,request_can_id,response_can_id,extended_can_id,protocol,request_hex,response_hex,status,identifier,value,detail")
        row("schema", "", "", "", "", "", "", "", "", "",
            "READ_ONLY_EVIDENCE", "schema", "camarodiag-flexfuel-vat-candidate-v2",
            "failure_export_only;no_observation_report;not_an_ethanol_measurement;not_activation_proof")
        row("qualification_scope", "", "", "", "", "", "", "", "", "",
            "NOT_QUALIFIED", "safety_flags",
            "observation_only=true;ethanol_measurement=false;flexfuel_activation_verified=false;" +
                "parameter_semantics_verified=false;permits_writing=false",
            "No observation report was published; this row records failure context only.")
        // Keep the selected VIN out of the CSV ECU-identity column.
        row("attempt_vehicle_context", "", "", attemptContext.startedAtEpochMillis,
            "", "", "", "", "", "", "SELECTED_VEHICLE_CONTEXT", "selected_vehicle_profile",
            "vin=" + attemptContext.selectedVehicleVin,
            "model_year=" + attemptContext.selectedModelYear +
                ";engine_rpo=" + attemptContext.selectedEngineRpo +
                ";source=selected_vehicle_profile;not_an_ecu_identity_observation")
        val identityCapture = attemptContext.identityCaptureAtAttemptStart
        when {
            identityCapture != null -> {
                val identity = identityCapture.identity
                val route = identityCapture.routeMetadata
                row("identity_scope", identity.vin, identity.operatingSystemId,
                    identityCapture.capturedAtUtcMillis, canId(route.requestCanId),
                    canId(route.responseCanId), route.extendedCanId, route.protocolNumber,
                    "", "", "GMLAN_OSID_CAPTURE_AT_ATTEMPT_START", "identity_basis",
                    "source=GMLAN_UDS_READ_ONLY;capture_scope=PARTIAL_OSID_ONLY;" +
                        "connection_generation=" + identityCapture.connectionGeneration +
                        ";identity_acquisition_generation=" + identityCapture.acquisitionGeneration +
                        ";transport=" + identityCapture.transport +
                        ";transport_kind=" + route.transportKind +
                        ";adapter_kind=" + route.adapterKind +
                        ";adapter_hardware_id=" + (route.adapterHardwareId ?: "NOT_RECORDED") +
                        ";transport_session_epoch=" + route.transportSessionEpoch +
                        ";protocol=" + route.protocolNumber +
                        ";request_can_id=" + canId(route.requestCanId) +
                        ";response_can_id=" + canId(route.responseCanId) +
                        ";extended_can_id=" + route.extendedCanId +
                        ";ecu_family=UNCONFIRMED;hardware_part_number=NOT_CAPTURED;" +
                        "calibration_id=NOT_CAPTURED;cvn=NOT_CAPTURED",
                    "Independent GMLAN OSID capture from the same route and connection generation as the attempt start; it is not a VAT response, complete ECU fingerprint, or write authorization.")
            }
            attemptContext.identityObservationPresentAtAttemptStart -> {
                row("identity_scope", "", "", "", "", "", "", "", "", "",
                    "PARTIAL_IDENTITY_NOT_BOUND_TO_ATTEMPT_ROUTE", "identity_basis",
                    "gmlan_identity_observation_present=true;vin_osid_not_exported_as_route_bound_evidence",
                    "A GMLAN identity observation existed, but no complete route-bound capture matching the attempt-start route was available. Its identity fields are deliberately not attributed.")
            }
            else -> {
                row("identity_scope", "", "", "", "", "", "", "", "", "",
                    "NOT_OBSERVED", "identity_basis",
                    "vin=NOT_OBSERVED;osid=NOT_OBSERVED;response_can_id=NOT_OBSERVED",
                    "No GMLAN identity observation is available for this failure export.")
            }
        }
        row("acquisition", "", "", attemptContext.startedAtEpochMillis, "", "", "", "", "", "",
            "NO_REPORT", "latest_attempt_status",
            failureReason?.name ?: "FAILED_WITHOUT_CLASSIFICATION",
            failureDetail?.take(180).orEmpty())
        row("transport_provenance", "", "", attemptContext.startedAtEpochMillis, "", "", "", "", "", "",
            "ATTEMPT_CONTEXT", "application_generations",
            "connection_generation=" + attemptContext.connectionGeneration +
                ";acquisition_generation=" + attemptContext.acquisitionGeneration +
                ";transport_session_epoch=NOT_CAPTURED_NO_REPORT;adapter=NOT_CAPTURED_NO_REPORT;transport=NOT_CAPTURED_NO_REPORT" +
                ";attempt_start_route_snapshot=" +
                if (attemptContext.routeMetadataAtAttemptStart != null) "CAPTURED" else "NOT_CAPTURED",
            "No physical UDS report/session provenance was published. A separate attempt-start route snapshot, if present, does not prove session admission or ECU request transmission.")
        attemptContext.routeMetadataAtAttemptStart?.let { route ->
            row("attempt_route_snapshot", "", "", attemptContext.startedAtEpochMillis, "", "", "", "", "", "",
                "ATTEMPT_START_SNAPSHOT", "configured_route",
                "transport_kind=" + route.transportKind +
                    ";adapter_kind=" + route.adapterKind +
                    ";adapter_hardware_id=" + (route.adapterHardwareId ?: "NOT_RECORDED") +
                    ";transport_session_epoch=" + route.transportSessionEpoch +
                    ";configured_protocol_number=" + route.protocolNumber +
                    ";configured_request_can_id=" + canId(route.requestCanId) +
                    ";configured_response_can_id=" + canId(route.responseCanId) +
                    ";configured_extended_can_id=" + route.extendedCanId +
                    ";session_admission=NOT_CONFIRMED",
                "Physical route metadata snapshot at the start of the user attempt only; it is not an ECU identity observation and does not prove any request was transmitted.")
        }
        row("report", "", "", "", "", "", "", "", "", "",
            "NO_REPORT", "", "", "no_observation_report_published")
        appendBinCalibrationEvidence()
    }

    /**
     * Historical BIN comparisons have their own provenance. Never copy the
     * VIN, timestamp, CAN endpoint or protocol of the current VAT attempt into
     * these rows: doing so would falsely attribute an offline file comparison
     * to the ECU/session being exported.
     */
    private fun StringBuilder.appendBinCalibrationEvidence() {
        val referenceOsid = GmlanFlexFuelCandidateRead.REFERENCE_OS
        FlexFuelObdParameterPlan.qualifiedBinCalibrationParameters.forEach { parameter ->
            row("bin_calibration_parameter", "", referenceOsid, "", "", "", "", "",
                "", "", "QUALIFIED_CALIBRATION_MAPPING",
                "HP_Tuners_" + parameter.editorNumber,
                "bin_file_offset=0x%X".format(Locale.ROOT, parameter.binOffset) +
                    ";observed_comparisons=" + parameter.observedComparisons.joinToString("|"),
                "historical_controlled_hp_tuners_bin_comparison;reference_osid=12648907;" +
                    "vin_not_attributed;no_ecu_session;not_an_ecu_memory_address;" +
                    "not_a_did;not_a_vat_parameter_mapping")
        }
        row("bin_calibration_cross_observation", "", referenceOsid, "", "", "", "", "",
            "", "", "HISTORICAL_CROSS_OBSERVATION",
            "HP_Tuners_3147_and_3146",
            FlexFuelObdParameterPlan.crossParameterObservation,
            "preserved_as_a_separate_observation;vin_not_attributed;no_ecu_session;" +
                "does_not_change_individual_parameter_qualification")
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
