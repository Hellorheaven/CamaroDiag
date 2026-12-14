package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelIdentityAuditPanel(state: CalibrationWorkspaceState, selectedVin: String,
    busy: Boolean, onReadGmlan: () -> Unit, onPin: () -> Unit, onClear: () -> Unit,
    onPinOs: () -> Unit, onClearOs: () -> Unit) {
    val current = state.fuelIdentityCurrent
    val baseline = state.fuelIdentityBaseline
    Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.flexfuel_identity_audit_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.flexfuel_identity_audit_notice), color = TextMuted, fontSize = 12.sp)
            if (state.isJ2534BridgeConnected) {
                val physicalMatch = !state.ecuIdentityFromSimulation &&
                    state.ecuVinResponse == selectedVin.trim().uppercase(java.util.Locale.ROOT) &&
                    state.vinComparison?.matches == true
                OutlinedButton(onClick = onReadGmlan,
                    enabled = physicalMatch && !busy && !state.isGmlanReading && !state.isReading &&
                        !state.isFuelSnapshotReading && !state.isJ2534MemoryCapturing,
                    modifier = Modifier.fillMaxWidth()) {
                    if (state.isGmlanReading) CircularProgressIndicator()
                    else Text(stringResource(R.string.cal_gmlan_read_identity))
                }
                Text(stringResource(R.string.cal_gmlan_identity_notice), color = TextMuted, fontSize = 11.sp)
                Text(if (LocalConfiguration.current.locales[0].language == "fr")
                    "La lecture d’identification FlexFuel enchaîne automatiquement le relevé GM après vérification du VIN. Ce bouton permet de relancer uniquement le relevé GM."
                    else "FlexFuel identification automatically follows the VIN check with the GM read. This button retries only the GM read.",
                    color = TextMuted, fontSize = 11.sp)
                if (!physicalMatch) Text(stringResource(R.string.msg_gm_identity_required), color = TextMuted)
                if (state.gmlanIdentityFailed) Text(stringResource(R.string.cal_gmlan_identity_failed), color = WarnRed)
                state.gmlanIdentity?.takeIf { it.vin == selectedVin.trim().uppercase(java.util.Locale.ROOT) }?.let {
                    Text(stringResource(R.string.cal_gmlan_osid, it.operatingSystemId), color = CamaroAmber)
                    Text(stringResource(R.string.cal_gmlan_vin_can, it.vin, it.responseCanId), fontSize = 11.sp)
                }
            }
            val osBaseline = state.fuelOsIdentityBaseline
            val osCurrent = state.fuelOsIdentityCurrent
            if (osBaseline != null || osCurrent != null) {
                HorizontalDivider()
                Text(stringResource(R.string.flexfuel_os_audit_title), fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.flexfuel_os_audit_notice), color = TextMuted, fontSize = 12.sp)
                osBaseline?.let {
                    OperatingSystemDetails(stringResource(R.string.flexfuel_identity_baseline), it)
                    OutlinedButton(onClick = onClearOs, enabled = !busy && !state.isGmlanReading,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.flexfuel_identity_clear)) }
                }
                osCurrent?.let {
                    OperatingSystemDetails(stringResource(R.string.flexfuel_identity_latest), it)
                    OutlinedButton(onClick = onPinOs, enabled = !busy && !state.isGmlanReading && it != osBaseline,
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
            if (current != null && osCurrent != null &&
                current.vin == osCurrent.identity.vin &&
                current.responder == osCurrent.identity.responseCanId &&
                current.vin == selectedVin.trim().uppercase(java.util.Locale.ROOT)) {
                val family = Lfx2012ControllerReferences.assessFamily(
                    current.ecuName, operatingSystemId = osCurrent.identity.operatingSystemId)
                val french = LocalConfiguration.current.locales[0].language == "fr"
                val description = when (family.finding) {
                    Lfx2012ControllerReferences.FamilyFinding.NO_EVIDENCE ->
                        if (french) "Famille indéterminée" else "Unknown family"
                    Lfx2012ControllerReferences.FamilyFinding.E39_CANDIDATE -> "E39 (candidate)"
                    Lfx2012ControllerReferences.FamilyFinding.E39A_CANDIDATE -> "E39A (candidate)"
                    Lfx2012ControllerReferences.FamilyFinding.AMBIGUOUS ->
                        if (french) "Famille ambiguë" else "Ambiguous family"
                    Lfx2012ControllerReferences.FamilyFinding.CONFLICTING ->
                        if (french) "Sources contradictoires" else "Conflicting sources"
                    Lfx2012ControllerReferences.FamilyFinding.EXCLUDED_SERVICE_PART ->
                        if (french) "Référence exclue pour 2012" else "Service part excluded for 2012"
                }
                Text((if (french) "Rapprochement ECU / OS : " else "ECU / OS comparison: ") + description,
                    color = if (family.finding == Lfx2012ControllerReferences.FamilyFinding.E39_CANDIDATE)
                        CamaroAmber else WarnRed, fontWeight = FontWeight.SemiBold)
                Text(if (french) "Relevés distincts, datés ci-dessus et ci-dessous ; aucune preuve de matériel identique ni de compatibilité de programmation."
                    else "Separate dated captures above and below; no proof of identical hardware or programming compatibility.",
                    fontSize = 11.sp, color = TextMuted)
            }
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
