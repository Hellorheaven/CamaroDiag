package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012CalibrationReferenceMatch
import com.camarodiag.gen5.knowledge.E39FlexFuelCandidateInventoryPanel
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelIdentityAuditPanel(state: CalibrationWorkspaceState, selectedVin: String,
    busy: Boolean, gmlanPhysicalRouteAvailable: Boolean, onReadGmlan: () -> Unit,
    onPin: () -> Unit, onClear: () -> Unit,
    onPinOs: () -> Unit, onClearOs: () -> Unit,
    vatReadAvailable: Boolean = false, onReadVatCandidates: (() -> Unit)? = null) {
    val selected = selectedVin.trim().uppercase(java.util.Locale.ROOT)
    val current = state.fuelIdentityCurrent?.takeIf { it.vin == selected }
    val baseline = state.fuelIdentityBaseline?.takeIf { it.vin == selected }
    val physicalMatch = !state.ecuIdentityFromSimulation &&
        state.ecuVinResponse == selected && state.vinComparison?.matches == true
    val acquisitionBusy = busy || state.isReading || state.isGmlanReading ||
        state.isFuelSnapshotReading || state.isJ2534MemoryCapturing
    val canPin = physicalMatch && !acquisitionBusy
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.flexfuel_identity_audit_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_identity_audit_notice), color = TextMuted, fontSize = 12.sp)
            FlexFuelObdParameterStatusPanel(state, selectedVin)
            // Always show the user's 2012 Camaro LFX HPT/BIN experiments,
            // even when the optional private/signed knowledge corpus is absent.
            // A GMLAN OS label is documentary matching evidence only; it is
            // never used to authorize an ECU write.
            E39FlexFuelCandidateInventoryPanel(
                modelYear = 2012,
                engineRpo = "LFX",
                observedOsId = state.gmlanIdentity
                    ?.takeIf { physicalMatch && !state.gmlanIdentityFailed && it.vin == selected }
                    ?.operatingSystemId,
                french = LocalConfiguration.current.locales[0].language == "fr"
            )
            HorizontalDivider()
            OutlinedButton(onClick = onReadGmlan,
                enabled = canPin && gmlanPhysicalRouteAvailable,
                modifier = Modifier.fillMaxWidth()) {
                if (state.isGmlanReading) CircularProgressIndicator()
                else Text(stringResource(R.string.cal_gmlan_read_identity))
            }
            Text(stringResource(R.string.cal_gmlan_identity_notice), color = TextMuted, fontSize = 11.sp)
            val frenchGmlan = LocalConfiguration.current.locales[0].language == "fr"
            Text(if (frenchGmlan)
                "Lecture GM native via l'interface physique sélectionnée, sans lancer GDS2. Le pont Windows reste réservé à CamaroDiag."
                else "Native GM ECU read through the selected physical interface, without launching GDS2. The Windows bridge remains for CamaroDiag only.",
                color = TextMuted, fontSize = 11.sp)
            if (!gmlanPhysicalRouteAvailable) Text(if (frenchGmlan)
                "Lecture GM non disponible : vérifier d'abord le VIN physique, le répondant ECM 7E8 et la prise en charge CAN du connecteur."
                else "GM read unavailable: verify the physical VIN, ECM responder 7E8 and the connector's CAN capability first.",
                color = CamaroAmber, fontSize = 11.sp)
            if (!physicalMatch) Text(stringResource(R.string.msg_gm_identity_required), color = TextMuted)
            if (state.gmlanIdentityFailed) Text(stringResource(R.string.cal_gmlan_identity_failed), color = WarnRed)
            state.gmlanIdentity?.takeIf { it.vin == selected }?.let {
                Text(stringResource(R.string.cal_gmlan_osid, it.operatingSystemId), color = CamaroAmber)
                Text(stringResource(R.string.cal_gmlan_vin_can, it.vin, it.responseCanId), fontSize = 11.sp)
            }
            if (onReadVatCandidates != null) {
                OutlinedButton(onClick = onReadVatCandidates,
                    enabled = canPin && vatReadAvailable, modifier = Modifier.fillMaxWidth()) {
                    Text(if (frenchGmlan) "Vérifier les candidats FlexFuel sur l’ECM (lecture seule)"
                        else "Check FlexFuel candidates on ECM (read only)")
                }
                Text(if (frenchGmlan)
                    "Sur le BIN de référence 12648907, le service 22 renvoie un octet pour 20A3. La table ne contient pas 4D04, qui reste une piste VAT. Le parcours inclut une double lecture du DID C0 (référence de démarrage) et sept fenêtres de lecture mémoire GM selon le transport. Ces lectures ne prouvent aucune activation."
                    else "In the 12648907 reference BIN, service 22 returns one byte for 20A3. The table does not list 4D04, which remains a VAT candidate. The pass includes two reads of DID C0 (boot software part) and seven GM memory windows when supported by the transport. No reading proves activation.",
                    fontSize=11.sp,color=TextMuted)
                if (state.flexFuelVatReadFailed) Text(
                    when {
                        state.flexFuelVatRead?.stoppedOnUnresolvedResponse == true ->
                            if (frenchGmlan) "Réponse en attente ou mal formée : transport déconnecté par sécurité. Reconnecter avant un nouvel essai."
                            else "Pending or malformed reply: transport disconnected for safety. Reconnect before retrying."
                        frenchGmlan -> "Lecture non confirmée ou interrompue."
                        else -> "Read unconfirmed or interrupted."
                    },color=WarnRed)
                // A retained report is historical evidence. Its visibility is
                // bound to its own VIN, not to the current transport/identity probe.
                state.flexFuelVatRead?.takeIf { it.vin==selected }?.let { report ->
                    Text(if(frenchGmlan) "Preuve historique · VIN ${report.vin} · OSID ${report.osid}"
                        else "Historical evidence · VIN ${report.vin} · OSID ${report.osid}",
                        fontSize=11.sp,color=TextMuted)
                    Text((if(frenchGmlan) "Observation acquise : " else "Observation captured: ")+
                        java.text.DateFormat.getDateTimeInstance().format(
                            java.util.Date(report.capturedAtEpochMillis)),
                        fontSize=11.sp,color=TextMuted)
                    if(report.requestCanId!=null && report.responseCanId!=null) {
                        val canFormat = when(report.extendedCanId) {
                            true -> "%08X → %08X".format(report.requestCanId,report.responseCanId)
                            false -> "%03X → %03X".format(report.requestCanId,report.responseCanId)
                            null -> "%X → %X".format(report.requestCanId,report.responseCanId)
                        }
                        val protocol = report.protocolNumber?.let { " · protocol $it" } ?: ""
                        Text("CAN $canFormat"+protocol,fontSize=11.sp,color=TextMuted)
                    }
                    Text(if (report.finalIdentityMatched) {
                        if (frenchGmlan) "Identité ECM confirmée avant et après lecture." else "ECM identity confirmed before and after read."
                    } else {
                        if (frenchGmlan) "Identité finale non confirmée (VIN/OSID non relu ou différent) ; résultat partiel uniquement."
                        else "Final identity unconfirmed (VIN/OSID not reread or changed); partial evidence only."
                    },fontSize=12.sp,color=if(report.finalIdentityMatched) TextMuted else WarnRed)
                    if(!report.bootPartTransportAvailable) Text(if(frenchGmlan)
                        "DID C0 indisponible sur ce transport ; aucun essai effectué."
                        else "DID C0 unavailable on this transport; no attempt made.",color=TextMuted,fontSize=11.sp)
                    else {
                        fun bootDetail(row:com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.BootPartObservation?):String =
                            row?.partNumber?.toString() ?: row?.negativeCode?.let { "NRC %02X".format(it) }
                                ?: row?.status?.name ?: "—"
                        Text("1A C0 · "+(if(frenchGmlan) "Avant : " else "Before: ")+bootDetail(report.bootPartBefore)+
                            (if(frenchGmlan) " / après : " else " / after: ")+bootDetail(report.bootPartAfter),
                            fontSize=12.sp)
                        report.bootPartBefore?.let { row ->
                            Text("TX "+(row.requestHex ?: "—")+"  /  RX "+(row.responseHex ?: "—"),
                                fontSize=10.sp,color=TextMuted)
                        }
                        report.bootPartAfter?.let { row ->
                            Text("TX "+(row.requestHex ?: "—")+"  /  RX "+(row.responseHex ?: "—"),
                                fontSize=10.sp,color=TextMuted)
                        }
                        Text(when {
                            report.bootPartChanged -> if(frenchGmlan) "Réponse C0 différente : lecture interrompue."
                                else "C0 reply changed: read stopped."
                            report.bootPartMatchesReference==true -> if(frenchGmlan) "Référence de démarrage 12632286 concordante."
                                else "Boot software part 12632286 matches."
                            report.bootPartMatchesReference==false -> if(frenchGmlan) "Référence de démarrage différente du BIN étudié."
                                else "Boot software part differs from the reference BIN."
                            else -> if(frenchGmlan) "Référence de démarrage non confirmée."
                                else "Boot software part unconfirmed."
                        },color=if(report.bootPartMatchesReference==true)TextMuted else WarnRed,fontSize=11.sp)
                        Text(if(frenchGmlan) "C0 ne prouve ni le mode de démarrage actif ni l’empreinte du firmware."
                            else "C0 proves neither active boot mode nor the firmware fingerprint.",color=TextMuted,fontSize=11.sp)
                    }
                    if(report.bootPartTransportAvailable && report.bootPartMatchesReference!=true &&
                        report.observations.any { it.did==0x20A3 &&
                            it.status==com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.POSITIVE })
                        Text(if(frenchGmlan)
                            "Projection 20A3 indisponible : la référence de démarrage ne concorde pas ou reste inconnue."
                            else "20A3 projection unavailable: boot software reference differs or is unconfirmed.",
                            color=WarnRed,fontSize=11.sp)
                    com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.referenceSourceRange(report)?.let { range ->
                        Text(if (frenchGmlan)
                            "20A3 · Valeur brute interne compatible avec le BIN de référence entre ${range.first} et ${range.last}. Unité non confirmée. La fréquence par défaut reste inconnue par OBD."
                        else
                            "20A3 · Possible internal raw value in the reference BIN from ${range.first} to ${range.last}. Unit unconfirmed. Default frequency remains unknown over OBD.",
                            fontSize=11.sp, color=TextMuted)
                    }
                    report.observations.forEach { observation ->
                        val status = when(observation.status) {
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.POSITIVE -> if(frenchGmlan) "Réponse positive" else "Positive reply"
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.NEGATIVE -> if(frenchGmlan) "Réponse négative" else "Negative reply"
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.MALFORMED -> if(frenchGmlan) "Réponse invalide" else "Malformed reply"
                            com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.PENDING -> if(frenchGmlan) "Réponse en attente" else "Pending reply"
                        }
                        val detail = observation.bytesHex ?: observation.negativeCode?.let { "NRC %02X".format(it) } ?: "—"
                        Text("0x%04X — %s : %s".format(observation.did,status,detail),fontSize=12.sp)
                        Text("TX "+(observation.requestHex ?: "—")+"  /  RX "+(observation.responseHex ?: "—"),
                            fontSize=10.sp,color=TextMuted)
                    }
                    if(!report.memoryTransportAvailable) Text(if(frenchGmlan)
                        "Lecture mémoire GM 23 indisponible sur ce transport ; aucun essai effectué."
                        else "GM memory read 23 unavailable on this transport; no attempt made.",
                        fontSize=11.sp,color=TextMuted)
                    else {
                        Text(if(frenchGmlan) "Sept fenêtres de calibration GM 23/63"
                            else "Seven GM 23/63 calibration windows", fontWeight=FontWeight.Bold,fontSize=12.sp)
                        report.memoryObservations.forEach { row ->
                            val detail=when(row.status) {
                                com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.POSITIVE ->
                                    (if(frenchGmlan) "brut " else "raw ")+row.unsignedRaw.toString()
                                com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.NEGATIVE ->
                                    "NRC %02X".format(row.negativeCode)
                                com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.PENDING ->
                                    if(frenchGmlan) "en attente" else "pending"
                                com.camarodiag.gen5.data.obd.GmlanFlexFuelCandidateRead.Status.MALFORMED ->
                                    if(frenchGmlan) "invalide" else "invalid"
                            }
                            Text("ECM "+row.field.editorNumber+" · 0x%05X · %d octet(s) · ".format(
                                row.field.address,row.field.width)+detail,fontSize=12.sp)
                            Text("TX "+(row.requestHex ?: "—")+
                                "  /  RX "+(row.responseHex ?: "—"),
                                fontSize=10.sp,color=TextMuted)
                        }
                        Text(if(frenchGmlan)
                            "Valeurs brutes et échos d’adresse uniquement : paramètres et unités à confirmer. Aucune écriture."
                            else "Raw values and address echoes only: parameters and units unconfirmed. No writing.",
                            fontSize=11.sp,color=TextMuted)
                    }
                }
            }
            val osBaseline = state.fuelOsIdentityBaseline?.takeIf { it.identity.vin == selected }
            val osCurrent = state.fuelOsIdentityCurrent?.takeIf { it.identity.vin == selected }
            if (osBaseline != null || osCurrent != null) {
                HorizontalDivider()
                Text(stringResource(R.string.flexfuel_os_audit_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.flexfuel_os_audit_notice), color = TextMuted, fontSize = 12.sp)
                osBaseline?.let {
                    OperatingSystemDetails(stringResource(R.string.flexfuel_identity_baseline), it)
                    OutlinedButton(onClick = onClearOs, enabled = !acquisitionBusy,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_identity_clear)) }
                }
                osCurrent?.let {
                    OperatingSystemDetails(stringResource(R.string.flexfuel_identity_latest), it)
                    OutlinedButton(onClick = onPinOs, enabled = canPin && gmlanPhysicalRouteAvailable && it != osBaseline,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_identity_pin)) }
                }
                if (osBaseline != null && osCurrent != null && osBaseline != osCurrent) {
                    val status = Lfx2012IdentityComparison.compareOperatingSystem(osBaseline, osCurrent)
                    Text(stringResource(when (status) {
                        Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS -> R.string.flexfuel_os_match
                        Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS -> R.string.flexfuel_os_changed
                        Lfx2012IdentityComparison.Status.INCOMPARABLE -> R.string.flexfuel_os_incomparable
                    }), color = CamaroAmber, fontWeight = FontWeight.Bold)
                } else if (osBaseline != null) {
                    Text(stringResource(R.string.flexfuel_os_read_again), color = TextMuted)
                }
                HorizontalDivider()
            }
            val frenchLabel = LocalConfiguration.current.locales[0].language == "fr"
            // This transcription is local to the panel and vehicle; it is not
            // persisted, shared with Knowledge, or treated as a verified physical read.
            val manualServiceNumber = remember(selectedVin) { mutableStateOf("") }
            OutlinedTextField(
                value = manualServiceNumber.value,
                onValueChange = { value ->
                    if (value.length <= 8 && value.all { it in '0'..'9' })
                        manualServiceNumber.value = value
                },
                label = { Text(if (frenchLabel) "Serv# GM relevé sur le boîtier" else "GM case label Serv#") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(if (frenchLabel)
                "Facultatif : saisir les huit chiffres après Serv#, pas le CAL ID, le VIN ni le numéro de série."
                else "Optional: enter the eight digits after Serv#, not the CAL ID, VIN or serial number.",
                color = TextMuted, fontSize = 11.sp)
            val namedCapture = current
            val osCapture = osCurrent?.takeIf { it.identity.vin == selected &&
                (namedCapture == null || namedCapture.responder == it.identity.responseCanId) }
            val service = manualServiceNumber.value.takeIf { it.length == 8 }
            if (namedCapture != null || osCapture != null || service != null) {
                val family = Lfx2012ControllerReferences.assessFamily(
                    namedCapture?.ecuName, service, osCapture?.identity?.operatingSystemId)
                val description = when (family.finding) {
                    Lfx2012ControllerReferences.FamilyFinding.NO_EVIDENCE ->
                        if (frenchLabel) "Famille indéterminée" else "Unknown family"
                    Lfx2012ControllerReferences.FamilyFinding.E39_CANDIDATE ->
                        if (frenchLabel) "E39 (candidat)" else "E39 (candidate)"
                    Lfx2012ControllerReferences.FamilyFinding.E39A_CANDIDATE ->
                        if (frenchLabel) "E39A (candidat)" else "E39A (candidate)"
                    Lfx2012ControllerReferences.FamilyFinding.AMBIGUOUS ->
                        if (frenchLabel) "Famille ambiguë" else "Ambiguous family"
                    Lfx2012ControllerReferences.FamilyFinding.CONFLICTING ->
                        if (frenchLabel) "Sources contradictoires" else "Conflicting sources"
                    Lfx2012ControllerReferences.FamilyFinding.EXCLUDED_SERVICE_PART ->
                        if (frenchLabel) "Référence exclue pour 2012 (GM PIC5696A)" else "Service part excluded for 2012 (GM PIC5696A)"
                }
                Text((if (frenchLabel) "Rapprochement ECU / OS / étiquette : " else "ECU / OS / label comparison: ") + description,
                    color = if (family.finding == Lfx2012ControllerReferences.FamilyFinding.E39_CANDIDATE)
                        CamaroAmber else WarnRed, fontWeight = FontWeight.SemiBold)
                if (family.catalogServiceGroups.isNotEmpty())
                    Text("Serv# GM: " + family.catalogServiceGroups.sorted().joinToString(), fontSize = 12.sp)
                if (service != null && family.catalogFamilies.isEmpty())
                    Text(if (frenchLabel) "Référence absente du catalogue embarqué." else "Service number absent from embedded catalogue.",
                        color = TextMuted, fontSize = 11.sp)
                Text(if (frenchLabel) "Étiquette saisie et relevés indépendants ; aucune preuve de matériel identique ni de compatibilité de programmation."
                    else "Manual label and independent captures; no proof of identical hardware or programming compatibility.",
                    fontSize = 11.sp, color = TextMuted)
            }
            if (current != null || osCurrent != null) {
                val match = Lfx2012CalibrationReferenceMatch.compare(
                    current.takeIf { physicalMatch && !state.gmlanIdentityFailed },
                    osCapture.takeIf { physicalMatch && !state.gmlanIdentityFailed }
                )
                val finding = when (match.finding) {
                    Lfx2012CalibrationReferenceMatch.Finding.IDENTITY_UNAVAILABLE_OR_DIFFERENT ->
                        if (frenchLabel) "Relevés CAL/CVN et OS concordants nécessaires." else "Matching CAL/CVN and OS observations required."
                    Lfx2012CalibrationReferenceMatch.Finding.OTHER_OS ->
                        if (frenchLabel) "OS différent de la référence 12648907." else "OS differs from reference 12648907."
                    Lfx2012CalibrationReferenceMatch.Finding.INCOMPLETE_OR_UNSUPPORTED_INVENTORY ->
                        if (frenchLabel) "Inventaire incomplet ou format non reconnu." else "Incomplete inventory or unrecognized format."
                    Lfx2012CalibrationReferenceMatch.Finding.UNKNOWN_CALIBRATION_SET ->
                        if (frenchLabel) "Jeu de CAL ID non répertorié." else "Uncatalogued CAL ID set."
                    Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_IDS_DIFFERENT_CVN_INVENTORY ->
                        if (frenchLabel) "CAL ID connus, inventaire CVN différent." else "Known CAL IDs, different CVN inventory."
                    Lfx2012CalibrationReferenceMatch.Finding.KNOWN_CAL_AND_CVN_INVENTORIES ->
                        if (frenchLabel) "Inventaires CAL ID et CVN concordants avec le corpus." else "CAL ID and CVN inventories match the corpus."
                }
                Text((if (frenchLabel) "Référence de calibration 2012 : " else "2012 calibration reference: ") + finding,
                    color = CamaroAmber, fontWeight = FontWeight.SemiBold)
                match.variant?.let { variant ->
                    Text((if (frenchLabel) "Jeu " else "Set ") + variant.name +
                        " — Engine " + match.engineCalId + " / EngineDiag " + match.engineDiagCalId,
                        fontSize = 12.sp)
                }
                Text(if (frenchLabel) "Comparaison documentaire de deux relevés distincts ; aucun appariement CAL/CVN individuel, aucune activation ni autorisation d'écriture."
                    else "Documentary comparison of separate observations; no individual CAL/CVN pairing, activation or write permission.",
                    color = TextMuted, fontSize = 11.sp)
            }
            if (baseline != null) {
                IdentityCaptureDetails(stringResource(R.string.flexfuel_identity_baseline), baseline)
                OutlinedButton(onClick = onClear, enabled = !acquisitionBusy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_identity_clear))
                }
            }
            if (current != null) {
                IdentityCaptureDetails(stringResource(R.string.flexfuel_identity_latest), current)
                OutlinedButton(onClick = onPin, enabled = canPin && current != baseline,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flexfuel_identity_pin))
                }
            } else {
                Text(stringResource(R.string.flexfuel_identity_missing), color = TextMuted)
                if (!state.isReading && state.hasMode09Identification)
                    Text(stringResource(R.string.flexfuel_identity_bracket_required),
                        color = CamaroAmber, fontSize = 12.sp)
            }
            if (baseline != null && current != null && baseline != current) {
                val report = Lfx2012IdentityComparison.compare(baseline, current)
                Text(stringResource(when (report.status) {
                    Lfx2012IdentityComparison.Status.MATCHED_IDENTIFIERS -> R.string.flexfuel_identity_match
                    Lfx2012IdentityComparison.Status.DIFFERENT_IDENTIFIERS -> if (report.inventoryOrderOnly)
                        R.string.flexfuel_identity_order_only else R.string.flexfuel_identity_changed
                    Lfx2012IdentityComparison.Status.INCOMPARABLE -> R.string.flexfuel_identity_incomparable
                }), color = CamaroAmber, fontWeight = FontWeight.Bold)
                report.calibrationDelta?.let { IdentityInventoryDelta("CALID", it) }
                report.cvnDelta?.let { IdentityInventoryDelta("CVN", it) }
                if (report.unchangedCalInventoryDifferentCvn) Text(
                    if (frenchLabel) "Inventaire CAL ID inchangé, valeurs CVN différentes. Le CAL ID seul ne suffit pas à identifier le contenu. Aucun segment ni aucune activation E85 ne sont déduits."
                    else "Unchanged CAL ID inventory, different CVN values. CAL ID alone cannot identify the contents. No segment or E85 activation is inferred.",
                    color = CamaroAmber, fontSize = 12.sp)
                if (report.ecuNameChanged == true) Text("ECU: " + stringResource(R.string.flexfuel_identity_value_changed))
                else if (report.status != Lfx2012IdentityComparison.Status.INCOMPARABLE &&
                    report.ecuNameChanged == null)
                    Text(stringResource(R.string.flexfuel_identity_name_unavailable), color = TextMuted, fontSize = 12.sp)
                if (report.calibrationDelta != null || report.cvnDelta != null)
                    Text(stringResource(R.string.flexfuel_identity_delta_notice), color = TextMuted, fontSize = 11.sp)
            } else if (baseline != null) {
                Text(stringResource(R.string.flexfuel_identity_wait_for_read), color = TextMuted)
            }
        }
    }
}

@Composable
private fun IdentityInventoryDelta(label: String, delta: Lfx2012IdentityComparison.InventoryDelta) {
    if (delta.orderOnly) Text("$label: " + stringResource(R.string.flexfuel_identity_order_only),
        color = CamaroAmber, fontSize = 12.sp)
    if (delta.added.isNotEmpty())
        Text("$label · " + stringResource(R.string.flexfuel_identity_added, delta.added.joinToString(", ")), fontSize = 12.sp)
    if (delta.removed.isNotEmpty())
        Text("$label · " + stringResource(R.string.flexfuel_identity_removed, delta.removed.joinToString(", ")), fontSize = 12.sp)
}

@Composable
private fun OperatingSystemDetails(title: String, capture: Lfx2012IdentityComparison.OperatingSystemCapture) {
    Text(title, fontWeight = FontWeight.SemiBold)
    val identity = capture.identity
    Text("OSID: ${identity.operatingSystemId} · DID %02X · CAN RX %s".format(
        java.util.Locale.ROOT, identity.osDid, identity.responseCanId), fontSize = 12.sp)
    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(capture.capturedAtUtcMillis)),
        color = TextMuted, fontSize = 11.sp)
    val french = LocalConfiguration.current.locales[0].language == "fr"
    val assessment = com.camarodiag.gen5.data.obd.Lfx2012OperatingSystemReferences.lookup(identity.operatingSystemId)
    Text(when(assessment.candidates.size){
        0 -> if(french) "OS absent du catalogue public embarqué." else "OS absent from embedded public catalogue."
        1 -> (if(french) "Famille documentaire : " else "Documented family: ") + assessment.candidates.single()
        else -> (if(french) "Sources contradictoires : " else "Conflicting sources: ") + assessment.candidates.joinToString()
    },color=CamaroAmber,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
    for(reference in assessment.references){
        Text(reference.family+" · EFILive "+reference.release+" · "+reference.url,fontSize=10.sp)
    }
    if(assessment.references.isNotEmpty())Text(if(french)
        "Référence OS publique uniquement ; matériel, véhicule et compatibilité non confirmés."
        else "Public OS reference only; hardware, vehicle and compatibility not confirmed.",fontSize=11.sp,color=TextMuted)
}

@Composable
private fun IdentityCaptureDetails(title: String, capture: Lfx2012IdentityComparison.Capture) {
    Text(title, fontWeight = FontWeight.SemiBold)
    Text("${capture.source.name} · CAN RX ${capture.responder} · " +
        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(capture.capturedAtUtcMillis)), fontSize = 11.sp)
    capture.ecuName?.let { Text("ECU: $it", fontSize = 12.sp) }
    val french = LocalConfiguration.current.locales[0].language == "fr"
    val families = Lfx2012ControllerReferences.candidateFamilyLabels(capture.ecuName)
    Text(when (families.size) {
        0 -> if (french) "Famille non indiquée dans le nom ECU." else "No family in reported ECU name."
        1 -> (if (french) "Famille indiquée : " else "Reported family: ") + families.single()
        else -> (if (french) "Nom ECU ambigu : " else "Ambiguous ECU name: ") + families.sorted().joinToString()
    }, fontSize = 12.sp, color = CamaroAmber)
    Text(if (french) "Information issue de ce relevé, pas une confirmation matérielle."
        else "Information from this capture, not hardware confirmation.", fontSize = 11.sp, color = TextMuted)
    Text("CALID: " + capture.calibrationIds.joinToString(", "), fontSize = 12.sp)
    Text("CVN: " + capture.cvns.joinToString(", "), fontSize = 12.sp)
}
