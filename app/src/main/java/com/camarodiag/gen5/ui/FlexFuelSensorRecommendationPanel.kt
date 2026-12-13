package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelSensorRecommendationPanel(year: Int, engineRpo: String) {
    val french = LocalConfiguration.current.locales[0].language.equals("fr", ignoreCase = true)
    val fitment = FlexFuelSensorCatalog.find(year, engineRpo)
    val links = LocalUriHandler.current
    var linkFailed by androidx.compose.runtime.remember(year, engineRpo) { androidx.compose.runtime.mutableStateOf(false) }
    fun openLink(url: String) {
        linkFailed = runCatching { links.openUri(url) }.isFailure
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (french) "Capteur éthanol et matériel" else "Ethanol sensor and hardware",
                fontWeight = FontWeight.Bold)
            Text("Camaro $year · $engineRpo", color = TextPrimary)
            if (fitment == null) {
                Text(if (french) "Aucune référence suffisamment documentée pour ce profil. Ne pas acheter sur la seule base de l’année."
                    else "No sufficiently documented reference for this profile. Do not purchase based on model year alone.",
                    color = CamaroAmber, fontSize = 12.sp)
            } else {
                Text(if (french) "Kit spécifique au véhicule (compatibilité annoncée par le fournisseur)"
                    else "Vehicle-specific kit (supplier-stated fitment)", fontSize = 12.sp)
                Text(fitment.kitName, fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { openLink(fitment.kitUrl) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (french) "Voir le kit et vérifier la compatibilité" else "View kit and check fitment")
                }
                if (fitment.candidateGmPart != null) {
                    Text(if (french) "Capteur seul candidat : GM " + fitment.candidateGmPart + " / " + fitment.candidateSupplierPart
                        else "Standalone sensor candidate: GM " + fitment.candidateGmPart + " / " + fitment.candidateSupplierPart,
                        fontWeight = FontWeight.SemiBold)
                    Text(if (french) "Équivalence de références documentée ; montage sur cette Camaro et référence exacte du kit non confirmés."
                        else "Documented part cross-reference; fitment on this Camaro and exact kit sensor not confirmed.",
                        fontSize = 11.sp)
                    fitment.partSource?.let { url ->
                        TextButton(onClick = { openLink(url) }) {
                            Text(if (french) "Catalogue du fabricant" else "Manufacturer catalogue")
                        }
                    }
                } else {
                    Text(if (french) "Référence du capteur seul à confirmer auprès du fournisseur."
                        else "Standalone sensor part number must be confirmed with the supplier.", fontSize = 11.sp)
                }
            }
            if (linkFailed) Text(if (french) "Impossible d’ouvrir le lien. Vérifiez votre navigateur." else "Unable to open link. Check your browser.", color = CamaroAmber, fontSize = 11.sp)
            Text(if (french) "Avant achat : vérifier le calculateur, son entrée capteur, le faisceau et les raccords. La présence d’un kit ne valide pas l’activation dans CamaroDiag. Ne pas utiliser d’E85 sans calibration et circuit carburant validés."
                else "Before purchase: verify ECM, sensor input, harness and fittings. Kit availability does not validate activation in CamaroDiag. Do not use E85 without validated calibration and fuel system.",
                color = CamaroAmber, fontSize = 11.sp)
        }
    }
}
