package com.camarodiag.gen5.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.ui.theme.*

@Composable
private fun archiveRoleLabel(role: FlexFuelArchiveStore.Role): String = stringResource(when (role) {
    FlexFuelArchiveStore.Role.REFERENCE -> R.string.flexfuel_archive_reference
    FlexFuelArchiveStore.Role.GASOLINE -> R.string.flexfuel_archive_gasoline
    FlexFuelArchiveStore.Role.E85 -> R.string.flexfuel_archive_e85
    FlexFuelArchiveStore.Role.INTERMEDIATE -> R.string.flexfuel_archive_intermediate
    FlexFuelArchiveStore.Role.OTHER -> R.string.flexfuel_archive_other
})

/** Local file selection is deliberately distinct from active ECU calibration. */
@Composable
internal fun FlexFuelArchivePanel(viewModel: MainViewModel, token: FlexFuelArchiveContext?) {
    val observed by viewModel.flexFuelArchive.collectAsState()
    val state = observed.takeIf { it.context == token } ?: FlexFuelArchiveState()
    var role by remember(token) { mutableStateOf(FlexFuelArchiveStore.Role.REFERENCE) }
    var menu by remember(token) { mutableStateOf(false) }
    var reference by remember(token) { mutableStateOf<FlexFuelArchiveStore.Entry?>(null) }
    var candidate by remember(token) { mutableStateOf<FlexFuelArchiveStore.Entry?>(null) }
    var pendingDelete by remember(token) { mutableStateOf<FlexFuelArchiveStore.Entry?>(null) }
    // Preserve the actual originating account/vehicle, never rebind a returned URI.
    var pendingImport by remember { mutableStateOf<Pair<FlexFuelArchiveContext, FlexFuelArchiveStore.Role>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val request = pendingImport
        pendingImport = null
        if (uri != null && request != null && request.first == token)
            viewModel.importFlexFuelArchive(request.first, request.second, uri)
    }
    LaunchedEffect(token) {
        token?.let(viewModel::refreshFlexFuelArchive)
    }
    LaunchedEffect(state.entries) {
        if (reference !in state.entries) reference = null
        if (candidate !in state.entries) candidate = null
        if (pendingDelete !in state.entries) pendingDelete = null
    }
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.flexfuel_archive_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_archive_notice), color = TextMuted, fontSize = 12.sp)
            if (token == null) {
                Text(stringResource(R.string.flexfuel_archive_vin_required), color = CamaroAmber)
                return@Column
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.failed) Text(stringResource(R.string.flexfuel_archive_failed), color = WarnRed)
            Text(stringResource(R.string.flexfuel_archive_count, state.entries.size, FlexFuelArchiveStore.MAX_ENTRIES))
            Box {
                OutlinedButton(onClick = { menu = true }, enabled = !state.busy && pendingImport == null,
                    modifier = Modifier.fillMaxWidth()) { Text(archiveRoleLabel(role)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    FlexFuelArchiveStore.Role.entries.forEach { option ->
                        DropdownMenuItem(text = { Text(archiveRoleLabel(option)) },
                            onClick = { role = option; menu = false })
                    }
                }
            }
            Button(onClick = {
                pendingImport = token to role
                picker.launch(arrayOf("*/*"))
            }, enabled = !state.busy && pendingImport == null && state.entries.size < FlexFuelArchiveStore.MAX_ENTRIES,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.flexfuel_archive_import))
            }
            OutlinedButton(onClick = { viewModel.refreshFlexFuelArchive(token) }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_archive_refresh)) }
            for (entry in state.entries) {
                HorizontalDivider()
                Text(archiveRoleLabel(entry.role), fontWeight = FontWeight.SemiBold)
                Text("${entry.size} B", fontSize = 12.sp)
                Text("SHA-256: ${entry.sha256}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                if (!entry.validSize) Text(stringResource(R.string.flexfuel_archive_failed), color = WarnRed)
                FilterChip(selected = reference == entry, onClick = { reference = entry },
                    enabled = !state.busy && entry.validSize, label = { Text(stringResource(R.string.flexfuel_archive_select_reference)) })
                FilterChip(selected = candidate == entry, onClick = { candidate = entry },
                    enabled = !state.busy && entry.validSize, label = { Text(stringResource(R.string.flexfuel_archive_select_candidate)) })
                TextButton(onClick = { pendingDelete = entry }, enabled = !state.busy) {
                    Text(stringResource(R.string.flexfuel_archive_delete), color = WarnRed)
                }
            }
            val first = reference
            val second = candidate
            Button(onClick = {
                if (first != null && second != null && first != second)
                    viewModel.compareFlexFuelArchive(token, first, second)
            }, enabled = !state.busy && first != null && second != null && first != second,
                modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.flexfuel_archive_compare))
            }
            state.comparison?.takeIf { it.reference == first && it.candidate == second }?.let { comparison ->
                val result = comparison.result
                Text(stringResource(if (result.identical) R.string.cal_comparison_identical
                    else R.string.flexfuel_archive_difference), color = CamaroAmber)
                Text(stringResource(R.string.flexfuel_archive_counts, result.changedBytes,
                    result.appendedBytes, result.missingBytes))
                for (range in result.changedRanges.take(20)) {
                    Text("0x${range.startOffset.toString(16)} – 0x${range.endOffsetInclusive.toString(16)}",
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
                val more = result.omittedRangeCount + (result.changedRanges.size - 20).coerceAtLeast(0)
                if (more > 0) Text(stringResource(R.string.cal_comparison_more_ranges, more))
                Text(stringResource(R.string.flexfuel_archive_comparison_notice), color = TextMuted, fontSize = 12.sp)
            }
        }
    }
    pendingDelete?.let { entry ->
        if (token != null) AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.flexfuel_archive_delete)) },
            text = { Text(stringResource(R.string.flexfuel_archive_delete_confirm, entry.sha256.take(12))) },
            confirmButton = { TextButton(onClick = {
                pendingDelete = null
                viewModel.deleteFlexFuelArchive(token, entry)
            }, enabled = !state.busy) { Text(stringResource(R.string.flexfuel_archive_delete)) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) {
                Text(stringResource(R.string.functional_evap_cancel))
            } }
        )
    }
}
