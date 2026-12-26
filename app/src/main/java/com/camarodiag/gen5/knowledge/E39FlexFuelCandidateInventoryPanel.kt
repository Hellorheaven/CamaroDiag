package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R

/**
 * Shows the reported Camaro 2012 LFX single-setting HPT/BIN comparisons
 * separately from GDS2 diagnostic labels and executable GM service definitions.
 * The former are historical experimental matches, not independently rechecked
 * OEM parameter/DID definitions, validated calibration writes or write consent.
 */
@Composable
internal fun E39FlexFuelCandidateInventoryPanel(
    modelYear:Int, engineRpo:String, observedOsId:Long?
) {
    val scope=E39FlexFuelCandidateInventory.scope(modelYear,engineRpo,observedOsId)
        ?:return
    var showPositions by remember(modelYear,engineRpo,observedOsId) {
        mutableStateOf(false)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(5.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.flexfuel_candidate_research_title),
            fontWeight=FontWeight.SemiBold)
        Text(stringResource(R.string.flexfuel_candidate_research_summary,
            scope.referenceOsId,scope.fieldCount,scope.distinctCandidateBytePositions),
            fontSize=12.sp)
        Text(
            stringResource(when(scope.physicalOsIdMatched) {
                true -> R.string.flexfuel_candidate_os_matches
                false -> R.string.flexfuel_candidate_os_differs
                null -> R.string.flexfuel_candidate_os_unverified
            }),fontSize=12.sp)
        Text(stringResource(R.string.flexfuel_candidate_evidence_warning),fontSize=11.sp)
        val gmlan = E39FlexFuelCandidateInventory.gmlanWriteEvidence
        Text(stringResource(R.string.flexfuel_candidate_gmlan_route, gmlan.service), fontSize=11.sp)
        // The vendor-reported OBD method is calibration-area programming, not
        // a verified individual FlexFuel service for this physical OS. The
        // region grouping below is a BIN-file research aid, not erase sectors.
        E39FlexFuelCandidateInventory.writeMethodEvidence(modelYear,engineRpo,observedOsId)?.let { method ->
            Text(stringResource(R.string.flexfuel_candidate_write_method), fontSize=11.sp)
            val groupNames = method.candidateEditorIdsByRegion.entries.joinToString(" ; ") { (region, ids) ->
                "${region.name}: ECM ${ids.sorted().joinToString(", ")}"
            }
            Text(stringResource(R.string.flexfuel_candidate_regions_prefix, groupNames), fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_candidate_write_unqualified), fontSize=11.sp)
        }
        val boot=E39FlexFuelCandidateInventory.bootProgrammingEvidence
        Text(stringResource(R.string.flexfuel_candidate_boot_program,
            boot.bootPartNumber.toString(), boot.matchingOriginalImages), fontSize=11.sp)
        Text(stringResource(R.string.flexfuel_candidate_tuning_tools_prefix,
            E39FlexFuelCandidateInventory.tuningParameterLabels.joinToString(", ")), fontSize=11.sp)
        Text(stringResource(R.string.flexfuel_candidate_gds2_labels_prefix,
            E39FlexFuelCandidateInventory.gds2DiagnosticLabels.joinToString(", ")), fontSize=11.sp)
        OutlinedButton(onClick={showPositions=!showPositions},
            modifier=Modifier.fillMaxWidth()){
            Text(stringResource(if(showPositions)R.string.flexfuel_candidate_hide_positions
                else R.string.flexfuel_candidate_show_positions))
        }
        if(showPositions) {
            Text(stringResource(R.string.flexfuel_candidate_hpt_experiments_header),
                fontWeight=FontWeight.SemiBold, fontSize=11.sp)
            // HP Tuners editor numbers are labels, not GM diagnostic DIDs.
            // Never enable programming from an experimental file offset.
            for(pair in E39FlexFuelCandidateInventory.experimentalHptBinPairs) {
                val field = E39FlexFuelCandidateInventory.fields.single { it.key == pair.candidateKey }
                val start="0x"+field.fileStart.toString(16).uppercase(java.util.Locale.ROOT)
                val loads=E39FlexFuelCandidateInventory.referenceLoadCounts.getValue(field.fileStart)
                val titleResource = when (field.key) {
                    "activation" -> R.string.flexfuel_candidate_field_activation
                    "sensor" -> R.string.flexfuel_candidate_field_sensor
                    "diagnostic" -> R.string.flexfuel_candidate_field_diagnostic
                    "frequency" -> R.string.flexfuel_candidate_field_frequency
                    "composition-threshold" -> R.string.flexfuel_candidate_field_composition_threshold
                    "delay-volume" -> R.string.flexfuel_candidate_field_delay_volume
                    "transition-volume" -> R.string.flexfuel_candidate_field_transition_volume
                    else -> R.string.flexfuel_candidate_field_unknown
                }
                val range = if (field.length > 1)
                    stringResource(R.string.flexfuel_candidate_field_range, field.length - 1) else ""
                Text(
                    stringResource(R.string.flexfuel_candidate_hpt_pair,
                        pair.editorNumber, stringResource(titleResource), start, range,
                        pair.oldValueReported, pair.newValueReported) + "\n" +
                        stringResource(R.string.flexfuel_candidate_reference_load_sites, loads),
                    fontSize=11.sp
                )
            }
            Text(stringResource(R.string.flexfuel_candidate_experimental_mapping_warning), fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_candidate_reference_bin_reads_note), fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_candidate_ram_checksum_block_note), fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_candidate_gm_memory_read_note), fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_candidate_offsets_not_acts),
                fontSize=11.sp)
        }
    }
}
