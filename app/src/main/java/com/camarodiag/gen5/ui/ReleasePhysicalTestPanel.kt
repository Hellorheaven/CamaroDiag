package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** Release qualification is an operator workflow, not an ECU authorization. */
internal enum class ReleasePhysicalTest(val titleFr:String,val titleEn:String,
    val procedureFr:String,val procedureEn:String) {
    CAN_AUTO("CAN automatique et manuel","CAN automatic and manual",
        "Connecter un adaptateur réel ; lancer Auto, vérifier débit et format détectés, arrêter, essayer un profil manuel admissible, puis vérifier une lecture OBD après restauration.",
        "Connect a real adapter; start Auto, check detected bitrate and format, stop, try an admitted manual profile, then verify OBD reads after restoration."),
    ODOMETER("Odomètre","Odometer",
        "Lancer une lecture sur véhicule réel ; vérifier les valeurs ou motifs d'indisponibilité, puis exporter les résultats et les routes.",
        "Run a read on a real vehicle; check values or unavailable reasons, then export results and routes."),
    PILOTAGE("Pilotage / BCM","Controls / BCM",
        "Ouvrir Pilotage, vérifier accès aux fonctions, identification BCM si admissible et arrêt ; ne pas lancer d'actionnement non qualifié.",
        "Open Controls, check access, BCM identification if admitted and stop; do not run unqualified actuation."),
    FLEX_ID("FlexFuel — identification ECU","FlexFuel — ECU identity",
        "Camaro LFX 2012 : lire VIN, CALID, CVN, OS si disponible ; comparer l'étiquette physique et exporter l'identification.",
        "2012 LFX Camaro: read VIN, CALID, CVN, OS if available; compare the physical label and export identity."),
    FLEX_READ("FlexFuel — relevé carburant","FlexFuel — fuel observation",
        "LFX 2012 : relever les PID carburant et leur provenance, sans modifier la calibration ; exporter l'historique.",
        "2012 LFX: read fuel PIDs and provenance without modifying calibration; export history."),
    IA_SYNC("IA — synchronisation et diagnostic","AI — synchronization and diagnosis",
        "Vérifier la version du corpus signé, une recherche locale, la reconnexion et l'absence de données privées dans les contributions ; signaler les erreurs.",
        "Check signed corpus version, local search, reconnection and absence of private data in contributions; report errors."),
    ECU_RECOVERY("ECU — sauvegarde et récupération","ECU — backup and recovery",
        "Sur banc compatible uniquement : vérifier les preuves de sauvegarde et de récupération déjà disponibles. Ne pas écrire ni restaurer avec une procédure non qualifiée.",
        "On a compatible bench only: check available backup and recovery evidence. Do not write or restore using an unqualified procedure.")
}

internal enum class ReleaseOperatorOutcome(val fr:String,val en:String) {
    NOT_TESTED("Non testé","Not tested"), OBSERVED_OK("Observé OK","Observed OK"),
    OBSERVED_FAILURE("Échec observé","Observed failure"), UNAVAILABLE("Indisponible","Unavailable")
}

internal object ReleasePhysicalReceipt {
    fun encode(version:String, timestamp:Long, year:Int, engine:String, simulation:Boolean,
        outcomes:Map<ReleasePhysicalTest,ReleaseOperatorOutcome>):JSONObject = JSONObject()
        .put("schema","camarodiag-release-functional-receipt-v1")
        .put("appVersion",version).put("exportedAtMillis",timestamp)
        .put("vehicleYear",year).put("engine",engine).put("simulation",simulation)
        .put("operatorReported",true).put("physicalQualificationVerified",false)
        .put("executionAuthorized",false)
        .put("tests",JSONArray(ReleasePhysicalTest.entries.map { test ->
            JSONObject().put("id",test.name)
                .put("operatorOutcome",(outcomes[test]?:ReleaseOperatorOutcome.NOT_TESTED).name)
                .put("qualification","NOT_VERIFIED")
                .put("technicalEvidenceRequired",true)
        }))
}

@Composable
internal fun ReleasePhysicalTestPanel(french:Boolean, busy:Boolean, simulation:Boolean,
    outcomes:Map<ReleasePhysicalTest,ReleaseOperatorOutcome>,
    onOutcome:(ReleasePhysicalTest,ReleaseOperatorOutcome)->Unit,
    onOpen:(ReleasePhysicalTest)->Unit,
    onExport:(Map<ReleasePhysicalTest,ReleaseOperatorOutcome>)->Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(if(french) "Recette de release — véhicule / banc" else "Release acceptance — vehicle / bench",
                style=MaterialTheme.typography.titleMedium)
            Text(if(french) "Lancer les procédures réelles depuis les écrans associés et exporter leurs preuves. Ce bilan manuel ne certifie pas le matériel et ne bloque pas la livraison logicielle."
                else "Run real procedures from linked screens and export their evidence. This operator checklist neither certifies hardware nor blocks software delivery.",
                style=MaterialTheme.typography.bodySmall)
            if(simulation) Text(if(french) "Simulation active : aucune qualification physique." else "Simulation active: no physical qualification.",
                color=MaterialTheme.colorScheme.error)
            for(test in ReleasePhysicalTest.entries) {
                val outcome=outcomes[test]?:ReleaseOperatorOutcome.NOT_TESTED
                HorizontalDivider()
                Text(if(french)test.titleFr else test.titleEn,style=MaterialTheme.typography.titleSmall)
                Text(if(french)test.procedureFr else test.procedureEn,style=MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick={onOpen(test)}, enabled=!busy, modifier=Modifier.fillMaxWidth()) {
                    Text(if(french) "Ouvrir le test et ses exports" else "Open test and exports")
                }
                var expanded by remember(test){mutableStateOf(false)}
                Box {
                    OutlinedButton(onClick={expanded=true},enabled=!busy&&!simulation,modifier=Modifier.fillMaxWidth()){
                        Text(if(french)outcome.fr else outcome.en)
                    }
                    DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
                        for(choice in ReleaseOperatorOutcome.entries) DropdownMenuItem(
                            text={Text(if(french)choice.fr else choice.en)},
                            onClick={onOutcome(test,choice);expanded=false})
                    }
                }
            }
            Button(onClick={onExport(if(simulation)emptyMap() else outcomes.toMap())},
                enabled=!busy,modifier=Modifier.fillMaxWidth()){
                Text(if(french) "Exporter le bilan de recette JSON" else "Export release checklist JSON")
            }
            Text(if(french) "Joindre les fichiers techniques de chaque écran au bilan ; les essais non réalisés restent non testés."
                else "Attach technical files from each screen to the checklist; unrun tests remain untested.",
                style=MaterialTheme.typography.bodySmall)
        }
    }
}
