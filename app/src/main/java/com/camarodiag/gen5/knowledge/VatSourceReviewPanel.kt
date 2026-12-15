package com.camarodiag.gen5.knowledge

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.VatStringTableReview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** User-selected local ZIP only; no cloud, corpus publication or ECU access. */
@Composable
internal fun VatSourceReviewPanel(enabled: Boolean, onExplain: (KnowledgeAssetChatEvidence) -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<VatStringTableReview.Report?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        report = null
        failed = false
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    report = withContext(Dispatchers.IO) {
                        val io = currentCoroutineContext()
                        context.contentResolver.openInputStream(uri)?.use {
                            VatStringTableReview.inspectPackage(it) { io.ensureActive() }
                        } ?: error("VAT source unavailable")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    OutlinedButton(enabled = enabled && !busy, onClick = {
        report = null
        failed = false
        picker.launch(arrayOf("application/zip", "application/octet-stream"))
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(if (busy) R.string.vat_review_busy else R.string.vat_review_open))
    }
    if (failed) Text(stringResource(R.string.vat_review_failed), fontSize = 12.sp)
    report?.let { r ->
        Text(stringResource(R.string.vat_review_summary, r.groups, r.records, r.tableBytes), fontSize = 12.sp)
        VatStringTableReview.Topic.entries.forEach { topic ->
            val label = when (topic) {
                VatStringTableReview.Topic.SENSOR -> R.string.vat_topic_sensor
                VatStringTableReview.Topic.LEARN -> R.string.vat_topic_learn
                VatStringTableReview.Topic.RESET -> R.string.vat_topic_reset
                VatStringTableReview.Topic.ETHANOL -> R.string.vat_topic_ethanol
                VatStringTableReview.Topic.ODOMETER -> R.string.vat_topic_odometer
                VatStringTableReview.Topic.HISTORY -> R.string.vat_topic_history
                VatStringTableReview.Topic.LFX_2012_RULE -> R.string.vat_topic_lfx
            }
            val count = r.topics.getValue(topic)
            Text(stringResource(R.string.vat_review_row, stringResource(label), count.groups, count.frenchGroups), fontSize = 12.sp)
        }
        r.dtc?.let { d ->
            Text(stringResource(R.string.vat_dtc_summary, d.lists, d.references, d.uniqueRecords, d.frenchDescriptions), fontSize = 12.sp)
            Text(stringResource(R.string.vat_dtc_mismatch, d.fiveCharMismatches, d.fiveCharCodes,
                d.sevenCharMismatches, d.sevenCharCodes, d.otherCodeShapes), fontSize = 12.sp)
        }
        Text(stringResource(R.string.vat_review_warning), fontSize = 12.sp)
        OutlinedButton(enabled = enabled && !busy, onClick = {
            onExplain(KnowledgeAssetChatEvidence.vatSource(r))
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.vat_review_explain)) }
    }
}
