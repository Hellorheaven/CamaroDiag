package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.CanTraceAnalysisReport
import com.camarodiag.gen5.data.obd.CanTraceControlEvidence
import com.camarodiag.gen5.ui.theme.CamaroAmber
import com.camarodiag.gen5.ui.theme.TextMuted
import com.camarodiag.gen5.ui.theme.TextPrimary
import java.util.Locale

@Composable
internal fun CanTraceControlEvidencePanel(report: CanTraceAnalysisReport) {
    var expanded by remember(report) { mutableStateOf(false) }
    val observations = remember(report) { CanTraceControlEvidence.inspect(report) }
    OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.control_trace_results, observations.size))
    }
    if (!expanded) return
    fun hex(value: Int, digits: Int) = value.toString(16).uppercase(Locale.ROOT).padStart(digits, '0')
    fun raw(bytes: List<Int>): String =
        bytes.take(32).joinToString(" ") { hex(it, 2) } + if (bytes.size > 32) " …" else ""
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(report.sourceName, color = TextPrimary, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.control_trace_warning), color = CamaroAmber, fontSize = 12.sp)
        if (observations.isEmpty()) Text(stringResource(R.string.control_trace_empty), color = TextMuted)
        observations.take(30).forEach { item ->
            val request = item.request
            val label = when (item.outcome) {
                CanTraceControlEvidence.Outcome.ECHO_OBSERVED -> R.string.control_trace_echo
                CanTraceControlEvidence.Outcome.NEGATIVE -> R.string.control_trace_negative
                CanTraceControlEvidence.Outcome.PENDING -> R.string.control_trace_pending
                CanTraceControlEvidence.Outcome.UNANSWERED -> R.string.control_trace_unanswered
                CanTraceControlEvidence.Outcome.UNQUALIFIED -> R.string.control_trace_unqualified
            }
            Text("CAN ${hex(request.canId, if (request.extendedId == true) 8 else 3)} • " +
                "SID ${hex(request.responseService ?: 0, 2)} • " +
                (if (request.responseService == 0x2F) "DID " else "RID ") +
                (item.identifier?.let { hex(it, 4) } ?: "—") + " • " +
                stringResource(label), color = TextPrimary, fontSize = 12.sp)
            Text("TX • ${raw(request.payload)}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextMuted)
            item.responses.takeLast(1).forEach { response ->
                Text("RX ${hex(response.canId, if (response.extendedId == true) 8 else 3)} • ${raw(response.payload)}",
                    fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextMuted)
            }
            if (item.responses.size > 1)
                Text(stringResource(R.string.control_trace_responses, item.responses.size), color = TextMuted, fontSize = 11.sp)
            if (item.restorationRequested)
                Text(stringResource(R.string.control_trace_stop_observed), color = CamaroAmber, fontSize = 11.sp)
        }
        if (observations.size > 30)
            Text(stringResource(R.string.control_trace_more, observations.size - 30), color = TextMuted)
    }
}
