package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.camarodiag.gen5.R
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelSensorRecommendationPanel(year: Int, engineRpo: String) {
    val fitment = FlexFuelSensorCatalog.find(year, engineRpo)
    val links = LocalUriHandler.current
    var linkFailed by androidx.compose.runtime.remember(year, engineRpo) { androidx.compose.runtime.mutableStateOf(false) }
    fun openLink(url: String) {
        linkFailed = runCatching { links.openUri(url) }.isFailure
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.flexfuel_sensor_title),
                fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_sensor_vehicle,year,engineRpo), color = TextPrimary)
            if (fitment == null) {
                Text(stringResource(R.string.flexfuel_sensor_no_reference),
                    color = CamaroAmber, fontSize = 12.sp)
            } else {
                Text(stringResource(R.string.flexfuel_sensor_kit_scope), fontSize = 12.sp)
                Text(fitment.kitName, fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { openLink(fitment.kitUrl) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_sensor_view_kit))
                }
                if (fitment.candidateGmPart != null) {
                    Text(if (french) "Capteur seul candidat : GM " + fitment.candidateGmPart + " / " + fitment.candidateSupplierPart
                        else "Standalone sensor candidate: GM " + fitment.candidateGmPart + " / " + fitment.candidateSupplierPart,
                        fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.flexfuel_sensor_cross_reference_limit),
                        fontSize = 11.sp)
                    fitment.partSource?.let { url ->
                        TextButton(onClick = { openLink(url) }) {
                            Text(stringResource(R.string.flexfuel_sensor_manufacturer_catalogue))
                        }
                    }
                } else {
                    Text(stringResource(R.string.flexfuel_sensor_part_unconfirmed), fontSize = 11.sp)
                }
            }
            if (linkFailed) Text(stringResource(R.string.flexfuel_sensor_link_failed), color = CamaroAmber, fontSize = 11.sp)
            Text(stringResource(R.string.flexfuel_sensor_safety_notice),
                color = CamaroAmber, fontSize = 11.sp)
        }
    }
}
