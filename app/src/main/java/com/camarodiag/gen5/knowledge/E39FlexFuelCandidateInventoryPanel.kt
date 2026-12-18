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
        val gmlan = E39FlexFuelCandidateInventory.gmlanWriteEvidence
        Text(tr(
            "Autre voie étudiée : GMLAN 0x${gmlan.service.toString(16).uppercase(java.util.Locale.ROOT)} (DID constructeur sur 1 octet), DISTINCT du UDS 0x2E. Aucun DID FlexFuel du E39/OS 12648907 vérifié dans la définition ECU CTS ; commande désactivée.",
            "Other researched route: GMLAN 0x${gmlan.service.toString(16).uppercase(java.util.Locale.ROOT)} (1-byte OEM DID), DISTINCT from UDS 0x2E. No E39/OS 12648907 FlexFuel DID verified in the ECU CTS; no command enabled."
        ), fontSize=11.sp)
        // The vendor-reported OBD method is calibration-area programming, not
        // a verified individual FlexFuel service for this physical OS. The
        // region grouping below is a BIN-file research aid, not erase sectors.
        E39FlexFuelCandidateInventory.writeMethodEvidence(modelYear,engineRpo,observedOsId)?.let { method ->
            Text(tr(
                "Écriture trouvée chez des outils tiers : zone de calibration E39/E39A via CAN/OBD (BitBox, MD Flasher), sans firmware complet. Ceci ne prouve pas une écriture isolée par DID.",
                "Third-party writing method: E39/E39A calibration area over CAN/OBD (BitBox, MD Flasher), without full firmware. Individual DID write remains unproven."
            ), fontSize=11.sp)
            val groupNames = method.candidateEditorIdsByRegion.entries.joinToString(" ; ") { (region, ids) ->
                "${region.name}: ECM ${ids.sorted().joinToString(", ")}"
            }
            Text(tr(
                "Deux régions de fichier candidates (pas des secteurs ECU) : ",
                "Two candidate file regions (not ECU erase sectors): "
            ) + groupNames, fontSize=11.sp)
            Text(tr(
                "Protocole constructeur OS 12648907, sommes de contrôle et récupération non qualifiés ; écriture désactivée.",
                "OS 12648907 OEM protocol, checksums and recovery remain unqualified; ECU writing disabled."
            ), fontSize=11.sp)
        }
        val boot=E39FlexFuelCandidateInventory.bootProgrammingEvidence
        Text(tr(
            "Programme de démarrage ${boot.bootPartNumber} : identifié dans les ${boot.matchingOriginalImages} BIN, distinct de l’OS moteur. Services 34/36 présents dans ce programme. Analyse des acquittements capturés disponible ; utilitaire de programmation spécifique encore non identifié.",
            "Boot program ${boot.bootPartNumber}: identified in all ${boot.matchingOriginalImages} BINs, separate from the engine OS. Services 34/36 are present in this program. Captured acknowledgement analysis is available; the specific programming utility is not identified."
        ),fontSize=11.sp)
        Text(tr("Autres références d'outils de calibration (B0178/B0184 : pas des services OBD) : ",
                "Other tuning-tool references (B0178/B0184 are not OBD services): ")+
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
            Text(tr(
                "Comparaisons individuelles HPT + BIN Camaro 2012 LFX (10 BIN relus le 17/12, 120 contrôles SUM/CVN concordants) :",
                "Individual HPT + BIN Camaro 2012 LFX comparisons (10 BINs rechecked Dec 17, 120 matching SUM/CVN checks):"
            ), fontWeight=FontWeight.SemiBold, fontSize=11.sp)
            // HP Tuners editor numbers are labels, not GM diagnostic DIDs.
            // Never enable programming from an experimental file offset.
            for(pair in E39FlexFuelCandidateInventory.experimentalHptBinPairs) {
                val field = E39FlexFuelCandidateInventory.fields.single { it.key == pair.candidateKey }
                val start="0x"+field.fileStart.toString(16).uppercase(java.util.Locale.ROOT)
                val loads=E39FlexFuelCandidateInventory.referenceLoadCounts.getValue(field.fileStart)
                val range=if(field.length>1) " (+${field.length-1} ${tr("octet(s)","byte(s)")})" else ""
                Text(
                    "ECM ${pair.editorNumber} — ${if(french)field.titleFr else field.titleEn}: " +
                        "$start$range | ${pair.oldValueReported} → ${pair.newValueReported}\n" +
                        tr("Lectures candidates dans le BIN de référence · $loads",
                            "Candidate load sites in the reference BIN · $loads"),
                    fontSize=11.sp
                )
            }
            Text(tr(
                "Ces correspondances BIN sont expérimentales. Les numéros ECM ne sont pas des DID ; aucune écriture OBD FlexFuel qualifiée.",
                "These BIN matches are experimental. ECM editor IDs are not DIDs; no qualified FlexFuel OBD write."
            ), fontSize=11.sp)
            Text(tr(
                "BIN de référence 12648907 · Les 24 lectures repérées dans le programme restent hors des chemins directs étudiés pour les 964 entrées de lecture 22, les 71 entrées de lecture 1A et les 28 entrées d’écriture. Des appels indirects restent à vérifier.",
                "Reference BIN 12648907 · The 24 load sites fall outside the direct paths examined for 964 service 22 read entries, 71 service 1A read entries and 28 write entries. Indirect calls remain unresolved."
            ), fontSize=11.sp)
            Text(tr(
                "3B 3B : le programme modifie cinq variables d'un bloc RAM protégé par checksum. Une sauvegarde et une restauration de ce bloc sont présentes dans cet OS ; leur déclenchement par cette commande n'est pas démontré. Les lectures 1A 3B / 22 0052 utilisent un autre emplacement. Aucun des sept réglages n'est ainsi identifié.",
                "3B 3B: the program updates five variables in a checksum-protected RAM block. This OS contains a save and restore path for the block, but its activation by the command is unproven. Reads 1A 3B / 22 0052 use a different location. None of the seven calibration settings is identified by this evidence."
            ), fontSize=11.sp)
            Text(tr(
                "Lecture mémoire GM 23 : les sept positions candidates sont hors des exclusions d’adresse de l’OS étudié. Une comparaison de traces 23/63 avec écho exact est disponible ; aucun DID constructeur ni lecture physique n’est encore qualifié.",
                "GM memory read 23: the seven candidate positions are outside the studied OS address exclusions. Offline 23/63 trace comparison with exact echo is available; no OEM DID or physical read has been qualified."
            ),fontSize=11.sp)
            Text(stringResource(R.string.flexfuel_candidate_offsets_not_acts),
                fontSize=11.sp)
        }
    }
}
