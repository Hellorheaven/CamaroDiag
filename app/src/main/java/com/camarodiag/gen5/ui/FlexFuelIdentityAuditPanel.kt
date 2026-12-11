package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelIdentityAuditPanel(state: CalibrationWorkspaceState,
    onPin: () -> Unit, onClear: () -> Unit) {
    val current = state.fuelIdentityCurrent
    val baseline = state.fuelIdentityBaseline
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.flexfuel_identity_audit_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_identity_audit_notice), color = TextMuted, fontSize = 12.sp)
            if (baseline != null) {
                IdentityCaptureDetails(stringResource(R.string.flexfuel_identity_baseline), baseline)
                OutlinedButton(onClick = onClear, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_identity_clear))
                }
            }
            if (current != null) {
                IdentityCaptureDetails(stringResource(R.string.flexfuel_identity_latest), current)
                OutlinedButton(onClick = onPin, enabled = !state.isReading && current != baseline,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_identity_pin))
                }
            } else {
                Text(stringResource(R.string.flexfuel_identity_missing), color = TextMuted)
            }
            if (baseline != null && current != null && baseline != current) {
                val report = Lfx2012IdentityComparison.compare(baseline, current)
                Text(stringResource(when (report.status) {
                    Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS -> R.string.flexfuel_identity_match
                    Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS -> R.string.flexfuel_identity_changed
                    Lfx2012IdentityComparison.Status.INCOMPARABLE -> R.string.flexfuel_identity_incomparable
                }), color = CamaroAmber, fontWeight = FontWeight.Bold)
                if (report.calibrationIdsChanged == true) Text("CALID: " + stringResource(R.string.flexfuel_identity_value_changed))
                if (report.cvnsChanged == true) Text("CVN: " + stringResource(R.string.flexfuel_identity_value_changed))
                if (report.ecuNameChanged == true) Text("ECU: " + stringResource(R.string.flexfuel_identity_value_changed))
            } else if (baseline != null) {
                Text(stringResource(R.string.flexfuel_identity_wait_for_read), color = TextMuted)
            }
        }
    }
}

@Composable
private fun IdentityCaptureDetails(title: String, capture: Lfx2012IdentityComparison.Capture) {
    Text(title, fontWeight = FontWeight.SemiBold)
    Text("${capture.source.name} · CAN RX ${capture.responder} · " +
        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(capture.capturedAtUtcMillis)), fontSize = 11.sp)
    capture.ecuName?.let { Text("ECU: $it", fontSize = 12.sp) }
    Text("CALID: " + capture.calibrationIds.joinToString(", "), fontSize = 12.sp)
    Text("CVN: " + capture.cvns.joinToString(", "), fontSize = 12.sp)
}
