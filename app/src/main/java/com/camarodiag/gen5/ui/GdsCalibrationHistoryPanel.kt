package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.GdsCalibrationHistoryPreview
import com.camarodiag.gen5.knowledge.GdsHistoryAiReviewPanel
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextPrimary
import com.camarodiag.gen5.ui.theme.TextMuted

/** No connection, transmission, persistence or automatic layout selection. */
@Composable
internal fun GdsCalibrationHistoryPanel(
    initialHex: String? = null,
    initialComparisonHex: String? = null,
    localAiAccountUid: String? = null
) {
    var expanded by remember(initialHex) { mutableStateOf(initialHex != null) }
    var hex by remember(initialHex) { mutableStateOf(initialHex.orEmpty()) }
    var layout by remember(initialHex) { mutableStateOf<GdsCalibrationHistoryPreview.Layout?>(null) }
    var order by remember(initialHex) { mutableStateOf<GdsCalibrationHistoryPreview.ByteOrder?>(null) }
    var preview by remember(initialHex) { mutableStateOf<GdsCalibrationHistoryPreview.Preview?>(null) }
    var invalid by remember(initialHex) { mutableStateOf(false) }
    // An explicitly selected companion in the same imported trace may prefill
    // this local field. Never infer a history order or decode automatically.
    var secondHex by remember(initialHex, initialComparisonHex) {
        mutableStateOf(initialComparisonHex.orEmpty())
    }
    var secondInvalid by remember(initialHex, initialComparisonHex) { mutableStateOf(false) }
    // Changing the optional companion must also invalidate the old result,
    // otherwise the UI could show a comparison of no-longer-displayed data.
    var comparison by remember(initialHex, initialComparisonHex) {
        mutableStateOf<GdsCalibrationHistoryPreview.Comparison?>(null)
    }

    OutlinedButton(onClick = {
        expanded = !expanded
        if (!expanded) {
            hex = ""
            layout = null
            order = null
            preview = null
            invalid = false
            secondHex = ""
            secondInvalid = false
            comparison = null
        } else if (initialHex != null) {
            hex = initialHex
            secondHex = initialComparisonHex.orEmpty()
        }
    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gds_history_title)) }
    if (!expanded) return

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.gds_history_warning), color = CamaroAmber, fontSize = 12.sp)
        OutlinedTextField(
            value = hex,
            readOnly = initialHex != null,
            onValueChange = {
                preview = null
                comparison = null
                if (it.length > GdsCalibrationHistoryPreview.MAX_INPUT_LENGTH) {
                    // Discard the oversized input; never decode an older value as
                    // though the rejected replacement had been accepted.
                    hex = ""
                    invalid = true
                } else {
                    hex = it
                    invalid = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.gds_history_payload)) },
            minLines = 3, maxLines = 6, isError = invalid
        )
        Text(stringResource(R.string.gds_history_layout), color = TextMuted, fontSize = 12.sp)
        GdsCalibrationHistoryPreview.Layout.entries.forEach { choice ->
            OutlinedButton(onClick = { layout = choice; preview = null; comparison = null },
                modifier = Modifier.fillMaxWidth()) {
                val label = when (choice) {
                    GdsCalibrationHistoryPreview.Layout.PER_SLOT_COUNTER -> R.string.gds_history_per_slot
                    GdsCalibrationHistoryPreview.Layout.GLOBAL_EVENT_COUNT -> R.string.gds_history_global_count
                }
                Text((if (layout == choice) "✓ " else "") + stringResource(label))
            }
        }
        Text(stringResource(R.string.gds_history_order), color = TextMuted, fontSize = 12.sp)
        GdsCalibrationHistoryPreview.ByteOrder.entries.forEach { choice ->
            OutlinedButton(onClick = { order = choice; preview = null; comparison = null },
                modifier = Modifier.fillMaxWidth()) {
                Text((if (order == choice) "✓ " else "") + choice.name)
            }
        }
        OutlinedButton(onClick = {
            val l = layout
            val o = order
            preview = if (l != null && o != null) GdsCalibrationHistoryPreview.decodeHex(hex, l, o) else null
            invalid = preview == null
            comparison = null
        }, enabled = layout != null && order != null && hex.isNotBlank(),
            modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gds_history_decode)) }
        if (invalid) Text(stringResource(R.string.gds_history_invalid), color = CamaroAmber)
        preview?.let { result ->
            Text(stringResource(R.string.gds_history_header, result.headerHex), color = TextPrimary)
            Text(stringResource(R.string.gds_history_fingerprint, result.payloadSha256),
                color = TextMuted, fontSize = 11.sp)
            result.eventCount?.let { Text(stringResource(R.string.gds_history_events, it), color = TextPrimary) }
            val repeated = GdsCalibrationHistoryPreview.repeatedReferences(result)
            if (repeated.isNotEmpty()) {
                Text(stringResource(R.string.gds_history_repeated_title), color = TextMuted, fontSize = 12.sp)
                repeated.forEach { group ->
                    Text(stringResource(R.string.gds_history_repeated_row,
                        group.calibrationNumber.toString(), group.slotIndices.joinToString(", "),
                        group.cvnsHex.joinToString(", ")), color = TextPrimary, fontSize = 12.sp)
                    if (group.hasDifferentRawCvns) {
                        Text(stringResource(R.string.gds_history_repeated_different),
                            color = CamaroAmber, fontSize = 11.sp)
                    }
                }
            }
            result.slots.forEach { slot ->
                Text(stringResource(R.string.gds_history_slot, slot.index, slot.calibrationNumber.toString(), slot.cvnHex),
                    color = TextPrimary, fontSize = 12.sp)
                Text(stringResource(R.string.gds_history_raw, slot.rawBytesHex, slot.trailingByte),
                    color = TextMuted, fontSize = 11.sp)
                slot.counter?.let { Text(stringResource(R.string.gds_history_counter, it), color = TextMuted, fontSize = 11.sp) }
            }
            Text(stringResource(R.string.gds_history_compare_warning), color = CamaroAmber, fontSize = 12.sp)
            OutlinedTextField(
                value = secondHex,
                onValueChange = { input ->
                    comparison = null
                    if (input.length > GdsCalibrationHistoryPreview.MAX_INPUT_LENGTH) {
                        secondHex = ""
                        secondInvalid = true
                    } else {
                        secondHex = input
                        secondInvalid = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.gds_history_compare_payload)) },
                minLines = 3, maxLines = 6, isError = secondInvalid
            )
            OutlinedButton(onClick = {
                val other = GdsCalibrationHistoryPreview.decodeHex(
                    secondHex, result.layout, result.byteOrder)
                comparison = other?.let { GdsCalibrationHistoryPreview.compare(result, it) }
                secondInvalid = comparison == null
            }, enabled = secondHex.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.gds_history_compare_button))
            }
            if (secondInvalid) Text(stringResource(R.string.gds_history_invalid), color = CamaroAmber)
            comparison?.let { diff ->
                val secondPreview = GdsCalibrationHistoryPreview.decodeHex(
                    secondHex, result.layout, result.byteOrder
                )
                if (secondPreview != null &&
                    secondPreview.payloadSha256 == diff.secondPayloadSha256 &&
                    result.payloadSha256 == diff.firstPayloadSha256) {
                    val shared = GdsCalibrationHistoryPreview.sharedReferences(result, secondPreview)
                    if (shared.isNotEmpty()) {
                        Text(stringResource(R.string.gds_history_shared_title),
                            color = CamaroAmber, fontSize = 12.sp)
                        shared.forEach { reference ->
                            Text(stringResource(R.string.gds_history_shared_row,
                                reference.calibrationNumber.toString(),
                                reference.firstSlotIndices.joinToString(", "),
                                reference.secondSlotIndices.joinToString(", ")),
                                color = TextPrimary, fontSize = 12.sp)
                            if (reference.rawCvnsDiffer) {
                                Text(stringResource(R.string.gds_history_shared_cvn_changed),
                                    color = CamaroAmber, fontSize = 11.sp)
                            }
                        }
                    }
                    GdsHistoryAiReviewPanel(
                        first = result,
                        second = secondPreview,
                        authorizedAccountUid = localAiAccountUid
                    )
                }
                Text(stringResource(R.string.gds_history_compare_fingerprints,
                    diff.firstPayloadSha256, diff.secondPayloadSha256),
                    color = TextMuted, fontSize = 11.sp)
                if(diff.reorderedRecordsOnly)
                    Text(stringResource(R.string.gds_history_compare_reordered), color = CamaroAmber, fontSize = 12.sp)
                fun positions(values: List<Int>): String = values.joinToString(", ").ifEmpty { "—" }
                Text(stringResource(R.string.gds_history_compare_result,
                    if (diff.headerChanged) stringResource(R.string.gds_history_compare_changed)
                    else stringResource(R.string.gds_history_compare_unchanged),
                    positions(diff.changedCalibrationSlots), positions(diff.changedCvnSlots),
                    positions(diff.changedTrailingSlots)), color = TextPrimary, fontSize = 12.sp)
            }
        }
    }
}
