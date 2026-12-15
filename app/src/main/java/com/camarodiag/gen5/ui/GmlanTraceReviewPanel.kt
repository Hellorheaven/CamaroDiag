package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.CanTraceAnalysisReport
import com.camarodiag.gen5.data.obd.GmlanTraceReview
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import com.camarodiag.gen5.ui.theme.TextPrimary
import java.util.Locale

@Composable
internal fun GmlanTraceReviewPanel(report: CanTraceAnalysisReport, localAiAccountUid: String? = null) {
    var expanded by remember(report) { mutableStateOf(false) }
    val observations = remember(report) { GmlanTraceReview.inspect(report) }
    var selectedKind by remember(report) { mutableStateOf<GmlanTraceReview.Kind?>(null) }
    var selectedEndpoint by remember(report) { mutableStateOf<GmlanTraceReview.Endpoint?>(null) }
    var selectedHistory by remember(report) { mutableStateOf<Int?>(null) }
    var page by remember(report, selectedKind, selectedEndpoint) { mutableStateOf(0) }
    var kindMenu by remember { mutableStateOf(false) }
    var endpointMenu by remember { mutableStateOf(false) }
    fun hex(value: Int, digits: Int) = value.toString(16).uppercase(Locale.ROOT).padStart(digits, '0')
    fun endpointLabel(endpoint: GmlanTraceReview.Endpoint) =
        "CAN " + hex(endpoint.canId, if (endpoint.extended == true) 8 else 3) +
            " • bus " + (endpoint.bus ?: "?") + " • " +
            (when (endpoint.extended) { true -> "29-bit"; false -> "11-bit"; null -> "?" })
    fun kindLabel(kind: GmlanTraceReview.Kind?): Int = when (kind) {
        null -> R.string.gm_trace_all
        GmlanTraceReview.Kind.READ_1A_REQUEST -> R.string.gm_trace_1a
        GmlanTraceReview.Kind.READ_5A_REPLY -> R.string.gm_trace_5a
        GmlanTraceReview.Kind.DTC_REQUEST -> R.string.gm_trace_a9
        GmlanTraceReview.Kind.DTC_REPLY_CANDIDATE -> R.string.gm_trace_e9
        GmlanTraceReview.Kind.CONTROL_AE_REQUEST -> R.string.gm_trace_ae
        GmlanTraceReview.Kind.CONTROL_EE_REPLY_CANDIDATE -> R.string.gm_trace_ee
        GmlanTraceReview.Kind.DYNAMIC_2C_REQUEST -> R.string.gm_trace_2c
        GmlanTraceReview.Kind.DYNAMIC_6C_REPLY_CANDIDATE -> R.string.gm_trace_6c
        GmlanTraceReview.Kind.FAILURE_INDEX_REQUEST -> R.string.gm_trace_failure_index_request
        GmlanTraceReview.Kind.FAILURE_RECORD_REQUEST -> R.string.gm_trace_failure_record_request
        GmlanTraceReview.Kind.FAILURE_INDEX_REPLY_CANDIDATE -> R.string.gm_trace_failure_index_reply
        GmlanTraceReview.Kind.FAILURE_RECORD_REPLY_CANDIDATE -> R.string.gm_trace_failure_record_reply
        GmlanTraceReview.Kind.NEGATIVE_REPLY -> R.string.gm_trace_negative
        GmlanTraceReview.Kind.HISTORY_BUFFER_CANDIDATE -> R.string.gm_trace_history
    }
    GmlanRawEndpointPanel(report, ::endpointLabel)
    OutlinedButton(onClick = {
        expanded = !expanded
        if (!expanded) selectedHistory = null
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.gm_trace_title, observations.size))
    }
    if (!expanded) return
    val endpoints = remember(observations) { observations.map { it.endpoint }.distinct() }
    val filtered = remember(observations, selectedKind, selectedEndpoint) {
        observations.withIndex().filter {
            (selectedKind == null || it.value.kind == selectedKind) &&
                (selectedEndpoint == null || it.value.endpoint == selectedEndpoint)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(report.sourceName, color = TextPrimary, fontSize = 12.sp)
        Text(stringResource(R.string.gm_trace_warning), color = CamaroAmber, fontSize = 12.sp)
        Text(stringResource(R.string.gm_trace_observed_kinds_title), color = TextPrimary, fontSize = 12.sp)
        val countsByKind = remember(observations) { observations.groupingBy { it.kind }.eachCount() }
        GmlanTraceReview.Kind.entries.forEach { kind ->
            val count = countsByKind[kind] ?: 0
            if (count > 0) Text(
                stringResource(R.string.gm_trace_observed_kind_row, stringResource(kindLabel(kind)), count),
                color = TextMuted, fontSize = 11.sp
            )
        }
        OutlinedButton(onClick = { kindMenu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(kindLabel(selectedKind)))
        }
        DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
            (listOf<GmlanTraceReview.Kind?>(null) + GmlanTraceReview.Kind.entries).forEach { kind ->
                DropdownMenuItem(text = { Text(stringResource(kindLabel(kind))) }, onClick = {
                    selectedKind = kind
                    selectedHistory = null
                    kindMenu = false
                })
            }
        }
        OutlinedButton(onClick = { endpointMenu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selectedEndpoint?.let(::endpointLabel) ?: stringResource(R.string.gm_trace_all_endpoints))
        }
        DropdownMenu(expanded = endpointMenu, onDismissRequest = { endpointMenu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.gm_trace_all_endpoints)) }, onClick = {
                selectedEndpoint = null
                selectedHistory = null
                endpointMenu = false
            })
            endpoints.forEach { endpoint ->
                DropdownMenuItem(text = { Text(endpointLabel(endpoint)) }, onClick = {
                    selectedEndpoint = endpoint
                    selectedHistory = null
                    endpointMenu = false
                })
            }
        }
        if (filtered.isEmpty()) Text(stringResource(R.string.gm_trace_empty), color = TextMuted)
        filtered.drop(page * 30).take(30).forEach { (index, item) ->
            val m = item.message
            val raw = m.payload.take(32).joinToString(" ") { hex(it, 2) } +
                if (m.payload.size > 32) " …" else ""
            Text("${m.direction.name} • ${endpointLabel(item.endpoint)} • " +
                stringResource(kindLabel(item.kind)), color = TextPrimary, fontSize = 12.sp)
            m.timestampSeconds?.let {
                Text(String.format(Locale.ROOT, "%.6f s", it), color = TextMuted, fontSize = 11.sp)
            }
            Text(raw, color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            if (item.kind == GmlanTraceReview.Kind.HISTORY_BUFFER_CANDIDATE) {
                val body = item.historyBody()
                if (body != null) {
                    OutlinedButton(onClick = { selectedHistory = if (selectedHistory == index) null else index },
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_preview)) }
                    if (selectedHistory == index) key(index) {
                        // Only the unique OTHER candidate from this exact
                        // captured bus/CAN ID/width may be offered. This is
                        // explicit offline prefill, not request/reply pairing.
                        val companion = remember(observations, index) {
                            GmlanTraceReview.uniqueOtherHistoryFromSameEndpoint(observations, index)
                        }
                        var useCompanion by remember(index) { mutableStateOf(false) }
                        if (companion != null) {
                            OutlinedButton(onClick = { useCompanion = !useCompanion },
                                modifier = Modifier.fillMaxWidth()) {
                                Text((if (useCompanion) "✓ " else "") +
                                    stringResource(R.string.gm_trace_prefill_same_endpoint))
                            }
                        }
                        GdsCalibrationHistoryPanel(
                            initialHex = body.joinToString("") { hex(it.toInt() and 0xFF, 2) },
                            initialComparisonHex = if (useCompanion) companion?.joinToString("") {
                                hex(it.toInt() and 0xFF, 2)
                            } else null,
                            localAiAccountUid = localAiAccountUid
                        )
                    }
                }
            }
        }
        if (filtered.size > 30) {
            val pages = (filtered.size - 1) / 30 + 1
            Text(stringResource(R.string.gm_trace_page, page + 1, pages), color = TextMuted, fontSize = 11.sp)
            OutlinedButton(onClick = { selectedHistory = null; page-- }, enabled = page > 0,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_previous)) }
            OutlinedButton(onClick = { selectedHistory = null; page++ }, enabled = page + 1 < pages,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_next)) }
        }
    }
}

/** Raw frames are not necessarily ISO-TP. Do not lose periodic candidates
 * simply because no reassembled diagnostic PDU could be decoded. */
@Composable
private fun GmlanRawEndpointPanel(
    report: CanTraceAnalysisReport,
    endpointLabel: (GmlanTraceReview.Endpoint) -> String
) {
    var expanded by remember(report) { mutableStateOf(false) }
    var page by remember(report) { mutableStateOf(0) }
    OutlinedButton(onClick = { expanded = !expanded; page = 0 },
        modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.gm_raw_frames_title, report.frames.size))
    }
    if (!expanded) return
    val inventory = remember(report) { GmlanTraceReview.rawEndpointInventory(report) }
    fun ms(value: Double) = String.format(Locale.ROOT, "%.3f", value)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.gm_raw_frames_warning), color = CamaroAmber, fontSize = 12.sp)
        if (inventory.isEmpty()) Text(stringResource(R.string.gm_raw_frames_empty), color = TextMuted)
        inventory.drop(page * 30).take(30).forEach { item ->
            Text("${item.direction.name} • ${endpointLabel(item.endpoint)}",
                color = TextPrimary, fontSize = 12.sp)
            Text(stringResource(R.string.gm_raw_frames_count, item.frameCount,
                item.timestampedFrameCount, item.dataLengths.joinToString()),
                color = TextMuted, fontSize = 11.sp)
            Text(stringResource(R.string.gm_raw_frames_outside_isotp_prefix,
                item.outsideIsoTpPciPrefixCount), color = TextMuted, fontSize = 11.sp)
            item.variabilityByLength.forEach { length ->
                val offsets = length.changedByteOffsets.takeIf { it.isNotEmpty() }
                    ?.joinToString(", ") ?: stringResource(R.string.gm_raw_frames_unchanged)
                Text(stringResource(R.string.gm_raw_frames_variability,
                    length.dataLength, length.frameCount, offsets),
                    color = TextMuted, fontSize = 11.sp)
                if (length.changedBitMasksByOffset.isNotEmpty()) {
                    val masks = length.changedBitMasksByOffset.entries.take(12)
                        .joinToString(", ") { (offset, mask) ->
                            "$offset:0x" + mask.toString(16).uppercase(Locale.ROOT).padStart(2, '0')
                        } + if (length.changedBitMasksByOffset.size > 12) ", …" else ""
                    Text(stringResource(R.string.gm_raw_frames_bit_masks, masks),
                        color = TextMuted, fontSize = 11.sp)
                }
                if (length.byteTransitionCountsByOffset.isNotEmpty()) {
                    val changes = length.byteTransitionCountsByOffset.entries.take(12)
                        .joinToString(", ") { (offset, transitions) -> "$offset:$transitions" } +
                        if (length.byteTransitionCountsByOffset.size > 12) ", …" else ""
                    Text(stringResource(R.string.gm_raw_frames_transitions, changes),
                        color = TextMuted, fontSize = 11.sp)
                }
            }
            val mean = item.meanIntervalMs
            val min = item.minIntervalMs
            val max = item.maxIntervalMs
            Text(if (mean != null && min != null && max != null)
                stringResource(R.string.gm_raw_frames_intervals, ms(mean), ms(min), ms(max))
                else stringResource(R.string.gm_raw_frames_timing_missing),
                color = TextMuted, fontSize = 11.sp)
        }
        if (inventory.size > 30) {
            val pages = (inventory.size - 1) / 30 + 1
            Text(stringResource(R.string.gm_trace_page, page + 1, pages), color = TextMuted)
            OutlinedButton(onClick = { page-- }, enabled = page > 0,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_previous)) }
            OutlinedButton(onClick = { page++ }, enabled = page + 1 < pages,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gm_trace_next)) }
        }
    }
}
