package com.camarodiag.gen5.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import com.camarodiag.gen5.data.obd.FlexFuelObdParameterPlan
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012CalibrationReferenceMatch
import com.camarodiag.gen5.knowledge.E39FlexFuelCandidateInventoryPanel
import com.camarodiag.gen5.domain.model.VehicleVinMatcher
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelIdentityAuditPanel(state: CalibrationWorkspaceState, selectedVin: String,
    modelYear: Int = 2012, busy: Boolean, gmlanPhysicalRouteAvailable: Boolean, onReadGmlan: () -> Unit,
    onPin: () -> Unit, onClear: () -> Unit,
    onPinOs: () -> Unit, onClearOs: () -> Unit,
    osBaselinePinAvailable: Boolean = false,
    osBaselineClearAvailable: Boolean = false,
    identityBaselinePinAvailable: Boolean = false,
    identityBaselineClearAvailable: Boolean = false,
    vatReadAvailable: Boolean = false, onReadVatCandidates: (() -> Unit)? = null,
    onCancelVatCandidates: (() -> Unit)? = null, showGmlanReadAction: Boolean = true) {
    val context = LocalContext.current
    // Keep the immutable export snapshot while the document picker is open, even if the selected VIN changes.
    var pendingVatCsv by rememberSaveable { mutableStateOf<String?>(null) }
    val saveVatCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val csv = pendingVatCsv
        pendingVatCsv = null
        if (uri != null) {
            val saved = csv != null && runCatching {
                val output = requireNotNull(context.contentResolver.openOutputStream(uri))
                output.bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
            }.isSuccess
            Toast.makeText(context, context.getString(
                if (saved) R.string.flexfuel_identity_vat_save_done
                else R.string.flexfuel_identity_vat_save_failed
            ), Toast.LENGTH_LONG).show()
        }
    }
    val selected = selectedVin.trim().uppercase(java.util.Locale.ROOT)
    // A disconnected report may be historical while still belonging to the latest VAT attempt.
    // Compare acquisition generations so that this is not exported again as a no-report failure.
    val latestVatAttemptHasReport = state.flexFuelVatRead?.let { report ->
        report.vin == selected && state.flexFuelVatAttemptConnectionGeneration != null &&
            report.connectionGeneration == state.flexFuelVatAttemptConnectionGeneration &&
            state.flexFuelVatAttemptAcquisitionGeneration != null &&
            report.acquisitionGeneration == state.flexFuelVatAttemptAcquisitionGeneration
    } == true
    val current = state.fuelIdentityCurrent?.takeIf { it.vin == selected }
    val baseline = state.fuelIdentityBaseline?.takeIf { it.vin == selected }
    // A generic VIN equality is insufficient: this flag is set only when
    // Mode 09 VIN attribution was physically tied to the ECM responder.
    val physicalMatch = !state.ecuIdentityFromSimulation &&
        state.physicalEcmVinMode09Matched &&
        state.ecuVinResponse.trim().equals(selected, ignoreCase = true) &&
        state.vinComparison?.matches == true &&
        modelYear in FlexFuelObdParameterPlan.supportedModelYears &&
        state.vinModelYear == modelYear &&
        VehicleVinMatcher.admitsCamaroSpecificRead(selected, state.ecuVinResponse) &&
        state.respondingEcuAddresses.any { address ->
            address.trim().removePrefix("0x").removePrefix("0X")
                .equals("7E8", ignoreCase = true)
        }
    // Documentary BIN/HPT filtering must use the OSID attributed to the same
    // physical ECM responder as Mode 09, never merely a VIN-matching GMLAN reply.
    val observedMode09Responders = state.respondingEcuAddresses.mapNotNull { address ->
        address.trim().removePrefix("0x").removePrefix("0X")
            .takeIf(String::isNotEmpty)?.toIntOrNull(16)
    }.toSet()
    val attributedEcmOsId = state.gmlanIdentity?.takeIf { identity ->
        val gmlanResponderId = identity.responseCanId.toIntOrNull(16)
        physicalMatch && !state.gmlanIdentityFailed && identity.vin.equals(selected, ignoreCase = true) &&
            identity.responseCanId.length == 3 &&
            gmlanResponderId != null && gmlanResponderId == 0x7E8 &&
            gmlanResponderId in observedMode09Responders
    }?.operatingSystemId
    val acquisitionBusy = busy || state.isReading || state.isGmlanReading ||
        state.isFuelSnapshotReading || state.isJ2534BridgeConnecting ||
        state.isJ2534MemoryCapturing || state.isUdsReading ||
        state.doIpReading || state.doIpGatewayReading || state.isObdbSignalReading
    val canStartPhysicalRead = physicalMatch && !acquisitionBusy
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.flexfuel_identity_audit_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_identity_audit_notice), color = TextMuted, fontSize = 12.sp)
            FlexFuelObdParameterStatusPanel(state, selectedVin, modelYear)
            // Show the historical 2012 LFX HPT/BIN experiments only when the
            // inventory confirms that exact model-year scope.
            // A GMLAN OS label is documentary matching evidence only; it is
            // never used to authorize an ECU write.
            E39FlexFuelCandidateInventoryPanel(
                modelYear = modelYear,
                engineRpo = "LFX",
                observedOsId = attributedEcmOsId,
            )
            HorizontalDivider()
            if (showGmlanReadAction) {
            OutlinedButton(onClick = onReadGmlan,
                enabled = canStartPhysicalRead && gmlanPhysicalRouteAvailable,
                modifier = Modifier.fillMaxWidth()) {
                if (state.isGmlanReading) CircularProgressIndicator()
                else Text(stringResource(R.string.cal_gmlan_read_identity))
            }
            Text(stringResource(R.string.cal_gmlan_identity_notice), color = TextMuted, fontSize = 11.sp)
            Text(stringResource(R.string.flexfuel_identity_gmlan_route_notice),
                color = TextMuted, fontSize = 11.sp)
            if (!gmlanPhysicalRouteAvailable) Text(stringResource(R.string.flexfuel_identity_gmlan_unavailable),
                color = CamaroAmber, fontSize = 11.sp)
            if (!physicalMatch) Text(stringResource(R.string.msg_gm_identity_required), color = TextMuted)
            if (state.gmlanIdentityFailed) Text(stringResource(R.string.cal_gmlan_identity_failed), color = WarnRed)
            state.gmlanIdentity?.takeIf { it.vin == selected }?.let {
                val attributedToSelectedEcm = attributedEcmOsId != null
                Text(stringResource(
                    if (attributedToSelectedEcm) R.string.cal_gmlan_osid
                    else R.string.cal_gmlan_osid_unattributed,
                    it.operatingSystemId
                ), color = if (attributedToSelectedEcm) CamaroAmber else TextMuted)
                Text(stringResource(R.string.cal_gmlan_vin_can, it.vin, it.responseCanId), fontSize = 11.sp)
            }
            }
            if (modelYear == 2012 && onReadVatCandidates != null) {
                OutlinedButton(onClick = onReadVatCandidates,
                    enabled = canStartPhysicalRead && vatReadAvailable, modifier = Modifier.fillMaxWidth()) {
                    if (state.isFlexFuelVatReading) {
                        CircularProgressIndicator()
                    } else {
                        Text(stringResource(R.string.flexfuel_identity_vat_read_button))
                    }
                }
                if (state.isFlexFuelVatReading && onCancelVatCandidates != null) {
                    OutlinedButton(onClick = onCancelVatCandidates, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_cancel_button))
                    }
                }
                Text(stringResource(R.string.flexfuel_identity_vat_read_notice),
                    fontSize=11.sp,color=TextMuted)
                if (state.flexFuelVatReadFailed) Text(
                    when (state.flexFuelVatFailureReason) {
                        FlexFuelVatFailureReason.UNRESOLVED_RESPONSE ->
                            stringResource(R.string.flexfuel_identity_vat_pending)
                        FlexFuelVatFailureReason.INTERRUPTED, null ->
                            stringResource(R.string.flexfuel_identity_vat_interrupted)
                    },color=WarnRed)
                state.flexFuelVatFailureDetail?.takeIf { state.flexFuelVatReadFailed && it.isNotBlank() }?.let { detail ->
                    Text(detail, color=TextMuted, fontSize=11.sp)
                }
                // A retained report is historical evidence. Its visibility is
                // bound to its own VIN, not to the current transport/identity probe.
                state.flexFuelVatRead?.takeIf { it.vin==selected }?.let { report ->
                    Text(stringResource(
                        if (state.flexFuelVatReadFromLatestAttempt) R.string.flexfuel_identity_vat_latest
                        else R.string.flexfuel_identity_vat_history,
                        report.vin, report.osid
                    ), fontSize=11.sp,color=TextMuted)
                    OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val copied = runCatching {
                            requireNotNull(clipboard).setPrimaryClip(ClipData.newPlainText(
                                "CamaroDiag FlexFuel VAT evidence",
                                FlexFuelVatCandidateCsv.encode(
                                    report,
                                    isLatestAttempt = state.flexFuelVatReadFromLatestAttempt,
                                    isReading = state.isFlexFuelVatReading,
                                    readFailed = state.flexFuelVatReadFailed,
                                    failureReason = state.flexFuelVatFailureReason,
                                    failureDetail = state.flexFuelVatFailureDetail,
                                    latestAttemptConnectionGeneration = state.flexFuelVatAttemptConnectionGeneration,
                                    latestAttemptAcquisitionGeneration = state.flexFuelVatAttemptAcquisitionGeneration
                                )
                            ))
                        }.isSuccess
                        Toast.makeText(context, context.getString(
                            if (copied) R.string.flexfuel_identity_vat_copy_done
                            else R.string.flexfuel_identity_vat_copy_failed
                        ), Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_copy_button))
                    }
                    OutlinedButton(onClick = {
                        pendingVatCsv = FlexFuelVatCandidateCsv.encode(
                                    report,
                                    isLatestAttempt = state.flexFuelVatReadFromLatestAttempt,
                                    isReading = state.isFlexFuelVatReading,
                                    readFailed = state.flexFuelVatReadFailed,
                                    failureReason = state.flexFuelVatFailureReason,
                                    failureDetail = state.flexFuelVatFailureDetail,
                                    latestAttemptConnectionGeneration = state.flexFuelVatAttemptConnectionGeneration,
                                    latestAttemptAcquisitionGeneration = state.flexFuelVatAttemptAcquisitionGeneration
                                )
                        val pickerOpened = runCatching {
                            saveVatCsv.launch("CamaroDiag_FlexFuel_VAT_${report.vin}_${report.osid}.csv")
                        }.isSuccess
                        if (!pickerOpened) {
                            pendingVatCsv = null
                            Toast.makeText(context,
                                context.getString(R.string.flexfuel_identity_vat_save_failed),
                                Toast.LENGTH_LONG).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_save_button))
                    }
                    OutlinedButton(onClick = {
                        val csv = FlexFuelVatCandidateCsv.encode(
                                    report,
                                    isLatestAttempt = state.flexFuelVatReadFromLatestAttempt,
                                    isReading = state.isFlexFuelVatReading,
                                    readFailed = state.flexFuelVatReadFailed,
                                    failureReason = state.flexFuelVatFailureReason,
                                    failureDetail = state.flexFuelVatFailureDetail,
                                    latestAttemptConnectionGeneration = state.flexFuelVatAttemptConnectionGeneration,
                                    latestAttemptAcquisitionGeneration = state.flexFuelVatAttemptAcquisitionGeneration
                                )
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT,
                                "CamaroDiag FlexFuel VAT · ${report.vin} · OSID ${report.osid}")
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        val shared = runCatching {
                            context.startActivity(Intent.createChooser(share,
                                context.getString(R.string.flexfuel_identity_vat_export_chooser)))
                        }.isSuccess
                        if (!shared) Toast.makeText(context,
                            context.getString(R.string.flexfuel_identity_vat_share_failed),
                            Toast.LENGTH_LONG).show()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_export_button))
                    }
                    Text(stringResource(R.string.flexfuel_identity_vat_observed,
                        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(report.capturedAtEpochMillis))),
                        fontSize=11.sp,color=TextMuted)
                    if(report.requestCanId!=null && report.responseCanId!=null) {
                        val canFormat = when(report.extendedCanId) {
                            true -> "%08X → %08X".format(report.requestCanId,report.responseCanId)
                            false -> "%03X → %03X".format(report.requestCanId,report.responseCanId)
                            null -> "%X → %X".format(report.requestCanId,report.responseCanId)
                        }
                        val protocol = report.protocolNumber?.let { stringResource(R.string.flexfuel_identity_vat_protocol,it) } ?: ""
                        Text(stringResource(R.string.flexfuel_identity_vat_can,canFormat,protocol),fontSize=11.sp,color=TextMuted)
                    }
                    Text(stringResource(
                        R.string.flexfuel_identity_vat_transport,
                        report.adapterHardwareId?.takeIf { it.isNotBlank() }
                            ?: report.adapterKind ?: "UNKNOWN_NOT_RECORDED",
                        report.transportKind ?: "UNKNOWN_NOT_RECORDED",
                        report.transportSessionEpoch?.toString() ?: "UNKNOWN_NOT_RECORDED"
                    ), fontSize=11.sp, color=TextMuted)
                    Text(if (report.finalIdentityMatched) {
                        stringResource(R.string.flexfuel_identity_vat_identity_matched)
                    } else {
                        stringResource(R.string.flexfuel_identity_vat_identity_unconfirmed)
                    },fontSize=12.sp,color=if(report.finalIdentityMatched) TextMuted else WarnRed)
                    Text(stringResource(R.string.flexfuel_identity_vat_raw_section),
                        fontWeight=FontWeight.Bold,fontSize=12.sp,color=CamaroAmber)
                    if(!report.bootPartTransportAvailable) Text(stringResource(R.string.flexfuel_identity_vat_c0_unavailable),color=TextMuted,fontSize=11.sp)
                    else {
                        fun bootDetail(row:com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.BootPartObservation?):String =
                            row?.partNumber?.toString() ?: row?.negativeCode?.let { context.getString(R.string.flexfuel_identity_vat_nrc,it) }
                                ?: row?.status?.name ?: "—"
                        Text(stringResource(R.string.flexfuel_identity_vat_c0_pair,bootDetail(report.bootPartBefore),bootDetail(report.bootPartAfter)),
                            fontSize=12.sp)
                        report.bootPartBefore?.let { row ->
                            Text("TX "+(row.requestHex ?: "—")+"  /  RX "+(row.responseHex ?: "—"),
                                fontSize=10.sp,color=TextMuted)
                        }
                        report.bootPartAfter?.let { row ->
                            Text("TX "+(row.requestHex ?: "—")+"  /  RX "+(row.responseHex ?: "—"),
                                fontSize=10.sp,color=TextMuted)
                        }
                        Text(when {
                            report.bootPartChanged -> stringResource(R.string.flexfuel_identity_vat_c0_changed)
                            report.bootPartMatchesReference==true -> stringResource(R.string.flexfuel_identity_vat_c0_match)
                            report.bootPartMatchesReference==false -> stringResource(R.string.flexfuel_identity_vat_c0_different)
                            else -> stringResource(R.string.flexfuel_identity_vat_c0_unknown)
                        },color=if(report.bootPartMatchesReference==true)TextMuted else WarnRed,fontSize=11.sp)
                        Text(stringResource(R.string.flexfuel_identity_vat_c0_limit),color=TextMuted,fontSize=11.sp)
                    }
                    Text(stringResource(R.string.flexfuel_identity_vat_documentary_section),
                        fontWeight=FontWeight.Bold,fontSize=12.sp,color=CamaroAmber)
                    val documentaryRange =
                        com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.referenceSourceRange(report)
                    if (documentaryRange != null) {
                        Text(stringResource(R.string.flexfuel_identity_vat_projection_range,
                            documentaryRange.first,documentaryRange.last),fontSize=11.sp,color=TextMuted)
                    } else {
                        Text(stringResource(R.string.flexfuel_identity_vat_projection_not_available),
                            fontSize=11.sp,color=TextMuted)
                    }
                    HorizontalDivider()
                    Text(stringResource(R.string.flexfuel_identity_vat_ecu_replies_section),
                        fontWeight=FontWeight.Bold,fontSize=12.sp,color=CamaroAmber)
                    report.observations.forEach { observation ->
                        val status = when(observation.status) {
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.POSITIVE -> stringResource(R.string.flexfuel_identity_vat_status_positive)
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.NEGATIVE -> stringResource(R.string.flexfuel_identity_vat_status_negative)
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.MALFORMED -> stringResource(R.string.flexfuel_identity_vat_status_malformed)
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.PENDING -> stringResource(R.string.flexfuel_identity_vat_status_pending)
                        }
                        val detail = observation.bytesHex ?: observation.negativeCode?.let { stringResource(R.string.flexfuel_identity_vat_nrc,it) } ?: "—"
                        Text("0x%04X — %s : %s".format(observation.did,status,detail),fontSize=12.sp)
                        Text("TX "+(observation.requestHex ?: "—")+"  /  RX "+(observation.responseHex ?: "—"),
                            fontSize=10.sp,color=TextMuted)
                    }
                    Text(stringResource(R.string.flexfuel_identity_vat_memory_not_qualified),
                        fontSize=11.sp,color=TextMuted)
                }
            }
            // A previous report may remain visible after a newer attempt fails
            // before its first response. Export that failure separately unless
            // the visible report was actually produced by the latest attempt.
            if ((!state.flexFuelVatReadFromLatestAttempt ||
                    state.flexFuelVatRead?.vin != selected) &&
                state.flexFuelVatReadFailed && !state.isFlexFuelVatReading &&
                !latestVatAttemptHasReport) {
                state.flexFuelVatAttemptContext
                    ?.takeIf { it.selectedVehicleVin == selected }?.let { attemptContext ->
                    val identityLabel = attemptContext.identityCaptureAtAttemptStart
                        ?.identity?.operatingSystemId?.toString() ?: "identity-unresolved"
                    val failedCsv = FlexFuelVatCandidateCsv.encodeAttemptWithoutReport(
                        attemptContext = attemptContext,
                        failureReason = state.flexFuelVatFailureReason,
                        failureDetail = state.flexFuelVatFailureDetail
                    )
                    Text(stringResource(R.string.flexfuel_identity_vat_attempt_context_notice),
                        color = TextMuted, fontSize = 11.sp)
                    OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val copied = runCatching {
                            requireNotNull(clipboard).setPrimaryClip(ClipData.newPlainText(
                                "CamaroDiag FlexFuel VAT failure", failedCsv
                            ))
                        }.isSuccess
                        Toast.makeText(context, context.getString(
                            if (copied) R.string.flexfuel_identity_vat_copy_done
                            else R.string.flexfuel_identity_vat_copy_failed
                        ), Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_copy_button))
                    }
                    OutlinedButton(onClick = {
                        pendingVatCsv = failedCsv
                        val pickerOpened = runCatching {
                            saveVatCsv.launch("CamaroDiag_FlexFuel_VAT_${selected}_${identityLabel}_failure.csv")
                        }.isSuccess
                        if (!pickerOpened) {
                            pendingVatCsv = null
                            Toast.makeText(context,
                                context.getString(R.string.flexfuel_identity_vat_save_failed),
                                Toast.LENGTH_LONG).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_save_button))
                    }
                    OutlinedButton(onClick = {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT,
                                "CamaroDiag FlexFuel VAT failure · $selected · ${identityLabel}")
                            putExtra(Intent.EXTRA_TEXT, failedCsv)
                        }
                        val shared = runCatching {
                            context.startActivity(Intent.createChooser(share,
                                context.getString(R.string.flexfuel_identity_vat_export_chooser)))
                        }.isSuccess
                        if (!shared) Toast.makeText(context,
                            context.getString(R.string.flexfuel_identity_vat_share_failed),
                            Toast.LENGTH_LONG).show()
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.flexfuel_identity_vat_export_button))
                    }
                }
            }
            if (modelYear in 2013..2015) Text(
                stringResource(R.string.flexfuel_identity_vat_2012_scope_notice),
                color = TextMuted, fontSize = 11.sp
            )
            val osBaseline = state.fuelOsIdentityBaseline?.takeIf { it.identity.vin == selected }
            val osCurrent = state.fuelOsIdentityCurrent?.takeIf { it.identity.vin == selected }
            if (osBaseline != null || osCurrent != null) {
                HorizontalDivider()
                Text(stringResource(R.string.flexfuel_os_audit_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.flexfuel_os_audit_notice), color = TextMuted, fontSize = 12.sp)
                osBaseline?.let {
                    OperatingSystemDetails(stringResource(R.string.flexfuel_identity_baseline), it)
                    OutlinedButton(onClick = onClearOs, enabled = !busy && osBaselineClearAvailable,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_identity_clear)) }
                }
                osCurrent?.let {
                    OperatingSystemDetails(stringResource(R.string.flexfuel_identity_latest), it)
                    OutlinedButton(onClick = onPinOs, enabled = !busy && canStartPhysicalRead && gmlanPhysicalRouteAvailable && osBaselinePinAvailable && it != osBaseline,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_identity_pin)) }
                }
                if (osBaseline != null && osCurrent != null && osBaseline != osCurrent) {
                    val status = Lfx2012IdentityComparison.compareOperatingSystem(osBaseline, osCurrent)
                    Text(stringResource(when (status) {
                        Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS -> R.string.flexfuel_os_match
                        Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS -> R.string.flexfuel_os_changed
                        Lfx2012IdentityComparison.Status.INCOMPARABLE -> R.string.flexfuel_os_incomparable
                    }), color = CamaroAmber, fontWeight = FontWeight.Bold)
                } else if (osBaseline != null) {
                    Text(stringResource(R.string.flexfuel_os_read_again), color = TextMuted)
                }
                HorizontalDivider()
            }
            if (modelYear == 2012) {
            // This transcription is local to the panel and vehicle; it is not
            // persisted, shared with Knowledge, or treated as a verified physical read.
            val manualServiceNumber = remember(selectedVin) { mutableStateOf("") }
            OutlinedTextField(
                value = manualServiceNumber.value,
                onValueChange = { value ->
                    if (value.length <= 8 && value.all { it in '0'..'9' })
                        manualServiceNumber.value = value
                },
                label = { Text(stringResource(R.string.flexfuel_identity_service_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.flexfuel_identity_service_help),
                color = TextMuted, fontSize = 11.sp)
            val namedCapture = current
            val osCapture = osCurrent?.takeIf { it.identity.vin == selected &&
                (namedCapture == null || namedCapture.responder == it.identity.responseCanId) }
            val service = manualServiceNumber.value.takeIf { it.length == 8 }
            if (namedCapture != null || osCapture != null || service != null) {
                val family = Lfx2012ControllerReferences.assessFamily(
                    namedCapture?.ecuName, service, osCapture?.identity?.operatingSystemId)
                val description = when (family.finding) {
                    Lfx2012ControllerReferences.FamilyFinding.NO_EVIDENCE ->
                        stringResource(R.string.flexfuel_identity_family_unknown)
                    Lfx2012ControllerReferences.FamilyFinding.E39_CANDIDATE ->
                        stringResource(R.string.flexfuel_identity_family_e39)
                    Lfx2012ControllerReferences.FamilyFinding.E39A_CANDIDATE ->
                        stringResource(R.string.flexfuel_identity_family_e39a)
                    Lfx2012ControllerReferences.FamilyFinding.AMBIGUOUS ->
                        stringResource(R.string.flexfuel_identity_family_ambiguous)
                    Lfx2012ControllerReferences.FamilyFinding.CONFLICTING ->
                        stringResource(R.string.flexfuel_identity_family_conflicting)
                    Lfx2012ControllerReferences.FamilyFinding.EXCLUDED_SERVICE_PART ->
                        stringResource(R.string.flexfuel_identity_family_excluded)
                }
                Text(stringResource(R.string.flexfuel_identity_family_assessment,description),
                    color = if (family.finding == Lfx2012ControllerReferences.FamilyFinding.E39_CANDIDATE)
                        CamaroAmber else WarnRed, fontWeight = FontWeight.SemiBold)
                if (family.catalogServiceGroups.isNotEmpty())
                    Text(stringResource(R.string.flexfuel_identity_service_groups,family.catalogServiceGroups.sorted().joinToString()), fontSize = 12.sp)
                if (service != null && family.catalogFamilies.isEmpty())
                    Text(stringResource(R.string.flexfuel_identity_service_missing),
                        color = TextMuted, fontSize = 11.sp)
                Text(stringResource(R.string.flexfuel_identity_service_limit),
                    fontSize = 11.sp, color = TextMuted)
            }
            if (current != null || osCurrent != null) {
                val match = Lfx2012CalibrationReferenceMatch.compare(
                    current.takeIf { physicalMatch && !state.gmlanIdentityFailed },
                    osCapture.takeIf { physicalMatch && !state.gmlanIdentityFailed }
                )
                val finding = when (match.finding) {
                    Lfx2012CalibrationReferenceMatch.Finding.IDENTITY_UNAVAILABLE_OR_DIFFERENT ->
                        stringResource(R.string.flexfuel_identity_cal_missing)
                    Lfx2012CalibrationReferenceMatch.Finding.OTHER_OS ->
                        stringResource(R.string.flexfuel_identity_cal_other_os)
                    Lfx2012CalibrationReferenceMatch.Finding.INCOMPLETE_OR_UNSUPPORTED_INVENTORY ->
                        stringResource(R.string.flexfuel_identity_cal_incomplete)
                    Lfx2012CalibrationReferenceMatch.Finding.UNKNOWN_CALIBRATION_SET ->
                        stringResource(R.string.flexfuel_identity_cal_unknown)
                    Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_IDS_DIFFERENT_CVN_INVENTORY ->
                        stringResource(R.string.flexfuel_identity_cal_cvn_diff)
                    Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_AND_CVN_INVENTORIES ->
                        stringResource(R.string.flexfuel_identity_cal_match)
                }
                Text(stringResource(R.string.flexfuel_identity_cal_assessment,finding),
                    color = CamaroAmber, fontWeight = FontWeight.SemiBold)
                match.variant?.let { variant ->
                    Text(stringResource(R.string.flexfuel_identity_cal_variant, variant.name, match.engineCalId ?: "—", match.engineDiagCalId ?: "—"),
                        fontSize = 12.sp)
                }
                Text(stringResource(R.string.flexfuel_identity_cal_limit),
                    color = TextMuted, fontSize = 11.sp)
            }
            if (baseline != null) {
                IdentityCaptureDetails(stringResource(R.string.flexfuel_identity_baseline), baseline)
                OutlinedButton(onClick = onClear, enabled = !busy && identityBaselineClearAvailable, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_identity_clear))
                }
            }
            if (current != null) {
                IdentityCaptureDetails(stringResource(R.string.flexfuel_identity_latest), current)
                OutlinedButton(onClick = onPin, enabled = !busy && identityBaselinePinAvailable && current != baseline,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_identity_pin))
                }
            } else {
                Text(stringResource(R.string.flexfuel_identity_missing), color = TextMuted)
                if (!state.isReading && state.hasMode09Identification)
                    Text(stringResource(R.string.flexfuel_identity_bracket_required),
                        color = CamaroAmber, fontSize = 12.sp)
            }
            if (baseline != null && current != null && baseline != current) {
                val report = Lfx2012IdentityComparison.compare(baseline, current)
                Text(stringResource(when (report.status) {
                    Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS -> R.string.flexfuel_identity_match
                    Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS -> if (report.inventoryOrderOnly)
                        R.string.flexfuel_identity_order_only else R.string.flexfuel_identity_changed
                    Lfx2012IdentityComparison.Status.INCOMPARABLE -> R.string.flexfuel_identity_incomparable
                }), color = CamaroAmber, fontWeight = FontWeight.Bold)
                report.calibrationDelta?.let { IdentityInventoryDelta("CALID", it) }
                report.cvnDelta?.let { IdentityInventoryDelta("CVN", it) }
                if (report.unchangedCalInventoryDifferentCvn) Text(
                    stringResource(R.string.flexfuel_identity_cal_cvn_limit),
                    color = CamaroAmber, fontSize = 12.sp)
                if (report.ecuNameChanged == true) Text(stringResource(R.string.flexfuel_identity_ecu_value_changed))
                else if (report.status != Lfx2012IdentityComparison.Status.INCOMPARABLE &&
                    report.ecuNameChanged == null)
                    Text(stringResource(R.string.flexfuel_identity_name_unavailable), color = TextMuted, fontSize = 12.sp)
                if (report.calibrationDelta != null || report.cvnDelta != null)
                    Text(stringResource(R.string.flexfuel_identity_delta_notice), color = TextMuted, fontSize = 11.sp)
            } else if (baseline != null) {
                Text(stringResource(R.string.flexfuel_identity_wait_for_read), color = TextMuted)
            }
            }
        }
    }
}

@Composable
private fun IdentityInventoryDelta(label: String, delta: Lfx2012IdentityComparison.InventoryDelta) {
    if (delta.orderOnly) Text(stringResource(R.string.flexfuel_identity_delta_order_only,label),
        color = CamaroAmber, fontSize = 12.sp)
    if (delta.added.isNotEmpty())
        Text(stringResource(R.string.flexfuel_identity_delta_added,label,delta.added.joinToString(", ")),fontSize=12.sp)
    if (delta.removed.isNotEmpty())
        Text(stringResource(R.string.flexfuel_identity_delta_removed,label,delta.removed.joinToString(", ")),fontSize=12.sp)
}

@Composable
private fun OperatingSystemDetails(title: String, capture: Lfx2012IdentityComparison.OperatingSystemCapture) {
    Text(title, fontWeight = FontWeight.SemiBold)
    val identity = capture.identity
    Text(stringResource(R.string.flexfuel_identity_os_details,identity.operatingSystemId,
        identity.osDid.toString(16).uppercase(java.util.Locale.ROOT),identity.responseCanId), fontSize = 12.sp)
    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(capture.capturedAtUtcMillis)),
        color = TextMuted, fontSize = 11.sp)
    Text(stringResource(R.string.flexfuel_identity_os_provenance,
        capture.transport.name, capture.connectionGeneration, capture.acquisitionGeneration),
        color = TextMuted, fontSize = 11.sp)
    val route = capture.routeMetadata
    Text(stringResource(R.string.flexfuel_identity_os_route_provenance,
        route.transportKind, route.adapterKind, route.adapterHardwareId ?: "—",
        route.protocolNumber,
        "0x" + route.requestCanId.toString(16).uppercase(java.util.Locale.ROOT),
        "0x" + route.responseCanId.toString(16).uppercase(java.util.Locale.ROOT),
        route.transportSessionEpoch),
        color = TextMuted, fontSize = 11.sp)
    val assessment = com.camarodiag.gen5.data.obd.Lfx2012OperatingSystemReferences.lookup(identity.operatingSystemId)
    Text(when(assessment.candidates.size){
        0 -> stringResource(R.string.flexfuel_identity_os_missing)
        1 -> stringResource(R.string.flexfuel_identity_os_family,assessment.candidates.single())
        else -> stringResource(R.string.flexfuel_identity_os_conflicts,assessment.candidates.joinToString())
    },color=CamaroAmber,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
    for(reference in assessment.references){
        Text(stringResource(R.string.flexfuel_identity_os_reference,reference.family,reference.release,reference.url),fontSize=10.sp)
    }
    if(assessment.references.isNotEmpty())Text(stringResource(R.string.flexfuel_identity_os_limit),fontSize=11.sp,color=TextMuted)
}

@Composable
private fun IdentityCaptureDetails(title: String, capture: Lfx2012IdentityComparison.Capture) {
    Text(title, fontWeight = FontWeight.SemiBold)
    Text(stringResource(R.string.flexfuel_identity_capture_details,capture.source.name,capture.responder,
        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(capture.capturedAtUtcMillis))), fontSize = 11.sp)
    capture.ecuName?.let { Text(stringResource(R.string.flexfuel_identity_ecu_name,it),fontSize=12.sp) }
    val families = Lfx2012ControllerReferences.candidateFamilyLabels(capture.ecuName)
    Text(when (families.size) {
        0 -> stringResource(R.string.flexfuel_identity_ecu_family_missing)
        1 -> stringResource(R.string.flexfuel_identity_ecu_family_reported,families.single())
        else -> stringResource(R.string.flexfuel_identity_ecu_family_ambiguous,families.sorted().joinToString())
    }, fontSize = 12.sp, color = CamaroAmber)
    Text(stringResource(R.string.flexfuel_identity_ecu_family_limit), fontSize = 11.sp, color = TextMuted)
    Text(stringResource(R.string.flexfuel_identity_calid_list,capture.calibrationIds.joinToString(", ")),fontSize=12.sp)
    Text(stringResource(R.string.flexfuel_identity_cvn_list,capture.cvns.joinToString(", ")),fontSize=12.sp)
}
