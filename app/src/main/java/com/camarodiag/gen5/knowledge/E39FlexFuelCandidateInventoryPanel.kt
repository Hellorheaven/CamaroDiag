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
 * Shows past experimental research, not a feature activation or proposed
 * programming sequence. GDS2 labels / tool parameter IDs / file positions
 * are intentionally displayed as three unjoined evidence streams.
 */
@Composable
internal fun E39FlexFuelCandidateInventoryPanel(
    modelYear:Int, engineRpo:String, observedOsId:Long?, french:Boolean
) {
    val scope=E39FlexFuelCandidateInventory.scope(modelYear,engineRpo,observedOsId)
        ?:return
    var showPositions by remember(modelYear,engineRpo,observedOsId) {
        mutableStateOf(false)
    }
    fun tr(fr:String,en:String)=if(french)fr else en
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
        Text(tr("Paramètres connus des outils de calibration (sans appariement prouvé aux octets) : ",
                "Known tuning-tool labels (not proven matched to bytes): ")+
            E39FlexFuelCandidateInventory.tuningParameterLabels.joinToString(", "),
            fontSize=11.sp)
        Text(tr("Libellés diagnostiques GDS2 (distincts des paramètres de calibration) : ",
                "GDS2 diagnostic labels (separate from calibration fields): ")+
            E39FlexFuelCandidateInventory.gds2DiagnosticLabels.joinToString(", "),
            fontSize=11.sp)
        OutlinedButton(onClick={showPositions=!showPositions},
            modifier=Modifier.fillMaxWidth()){
            Text(stringResource(if(showPositions)R.string.flexfuel_candidate_hide_positions
                else R.string.flexfuel_candidate_show_positions))
        }
        if(showPositions) {
            for(field in E39FlexFuelCandidateInventory.fields) {
                val label=if(french)field.titleFr else field.titleEn
                val range=field.bytePositions
                val start="0x"+range.first().toString(16).uppercase(java.util.Locale.ROOT)
                val end=if(range.size>1)"..0x"+
                    range.last().toString(16).uppercase(java.util.Locale.ROOT) else ""
                Text("$label : $start$end",
                    fontSize=11.sp)
            }
            Text(stringResource(R.string.flexfuel_candidate_offsets_not_acts),
                fontSize=11.sp)
        }
    }
}
