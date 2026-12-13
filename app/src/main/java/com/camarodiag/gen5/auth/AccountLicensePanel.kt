package com.camarodiag.gen5.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.camarodiag.gen5.R
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.auth.FirebaseAuth

/**
 * Read-only license status is independent of the disabled paywall.
 * Never interpret an unavailable backend as an unlicensed account.
 */
/**
 * The account dialog only displays the license result already checked when
 * the app started. Opening the dialog never triggers another Firebase call.
 */
@Composable
internal fun AccountLicenseStatus(
    french: Boolean,
    level: LicenseLevel,
    confirmed: Boolean?,
    source: String?
) {
    val value = when {
        !LicenseRolloutConfig.ENABLED ->
            if (french) "Contrôle des licences non activé" else "License checks not enabled"
        LicensePresentationPolicy.resolve(level, confirmed) == LicensePresentation.OWNER ->
            if (french) "Oui (propriétaire)" else "Yes (owner)"
        confirmed == null -> stringResource(R.string.license_status_checking)
        confirmed == false -> stringResource(R.string.license_status_unavailable)
        level == LicenseLevel.FREE ->
            if (french) "Non" else "No"
        source == "purchase" ->
            if (french) "Oui (achat)" else "Yes (purchase)"
        source == "promotion" ->
            if (french) "Oui (offerte)" else "Yes (complimentary)"
        source == "administrative" ->
            if (french) "Oui (attribution administrative)" else "Yes (admin grant)"
        else ->
            if (french) "Oui" else "Yes"
    }
    Text(
        (if (french) "Licence : " else "License: ") + value,
        style = MaterialTheme.typography.bodyMedium
    )
    Text(
        if (french) "Statut contrôlé au démarrage ou après une reconnexion."
        else "Status checked at startup or after signing in again.",
        style = MaterialTheme.typography.bodySmall
    )
}

internal data class AdminAccountRow(
    val uid: String, val email: String, val admin: Boolean, val owner: Boolean,
    val disabled: Boolean, val verified: Boolean, val licensed: Boolean?,
    val passwordLinked: Boolean
)

internal fun parseAdminAccount(raw: Any?): AdminAccountRow? {
    val m = raw as? Map<*, *> ?: return null
    val uid = (m["uid"] as? String)?.takeIf { it.isNotBlank() } ?: return null
    // A missing role flag is not an ordinary account: never offer edits
    // on an incomplete or incompatible server response.
    val admin = m["administrator"] as? Boolean ?: return null
    val owner = m["functionalTests"] as? Boolean ?: return null
    val disabled = m["disabled"] as? Boolean ?: return null
    val verified = m["emailVerified"] as? Boolean ?: return null
    return AdminAccountRow(uid, m["email"] as? String ?: "", admin || owner, admin || owner, disabled, verified,
        (m["license"] as? Map<*, *>)?.get("licensed") as? Boolean,
        (m["providers"] as? List<*>)?.contains("password") == true)
}

internal data class AdminAccountPage(val rows:List<AdminAccountRow>,val nextPageToken:String?)
internal fun parseAdminAccountPage(raw:Any?,seenTokens:Set<String>):AdminAccountPage?{
    val envelope=raw as? Map<*,*>?:return null
    val entries=envelope["accounts"] as? List<*>?:return null
    if(entries.size>25||!envelope.containsKey("nextPageToken"))return null
    val rows=entries.map{parseAdminAccount(it)?:return null}
    if(rows.map{it.uid}.distinct().size!=rows.size)return null
    val value=envelope["nextPageToken"]
    val cursor=if(value==null)null else (value as? String)?.takeIf{
        it.isNotBlank()&&it.length<=4096&&it !in seenTokens&&rows.isNotEmpty()
    }?:return null
    return AdminAccountPage(rows,cursor)
}

private data class AdminChange(val row: AdminAccountRow, val action: String, val value: Boolean?)

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun AccountAdministrationDialog(french: Boolean, onClose: () -> Unit) {
    val functions = remember { FirebaseFunctions.getInstance("europe-west1") }
    val actorUser = FirebaseAuth.getInstance().currentUser
    val actor = actorUser?.uid
    var rows by remember(actorUser) { mutableStateOf<List<AdminAccountRow>>(emptyList()) }
    var next by remember(actorUser) { mutableStateOf<String?>(null) }
    var seenTokens by remember(actorUser){mutableStateOf<Set<String>>(emptySet())}
    var busy by remember(actorUser) { mutableStateOf(false) }
    var error by remember(actorUser) { mutableStateOf<String?>(null) }
    fun failure(exception: Throwable?,endpoint:String?=null): String {
        val code = (exception as? FirebaseFunctionsException)?.code
        return when (code) {
            FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                if (french) "Droits administrateur refusés par le serveur (PERMISSION_DENIED)."
                else "Server denied administrator permissions (PERMISSION_DENIED)."
            FirebaseFunctionsException.Code.UNAUTHENTICATED ->
                if (french) "Session Firebase non valide. Reconnectez-vous."
                else "Firebase session is invalid. Sign in again."
            FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                if (french) "Conditions de sécurité non satisfaites : une nouvelle authentification peut être nécessaire."
                else "Security prerequisites not met: signing in again may be necessary."
            FirebaseFunctionsException.Code.UNAVAILABLE, FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                if (french) "Serveur indisponible : vérifiez Internet. Ce n'est pas un refus de droits OBD."
                else "Server unavailable: check Internet access. This is not an OBD permission denial."
            FirebaseFunctionsException.Code.NOT_FOUND, FirebaseFunctionsException.Code.UNIMPLEMENTED -> {
                val project=com.google.firebase.FirebaseApp.getInstance().options.projectId.orEmpty()
                val target=listOfNotNull(project.takeIf{it.isNotBlank()},"europe-west1",endpoint).joinToString(" / ")
                if (french) "Service d'administration introuvable ($code). Vérifiez son déploiement : $target."
                else "Account administration service not found ($code). Check its deployment: $target."
            }
            null -> if (exception is com.google.firebase.FirebaseNetworkException)
                (if (french) "Internet indisponible. Les droits locaux restent distincts."
                else "Internet unavailable. Local permissions are separate.")
                else (if (french) "Réponse d'administration absente ou invalide."
                else "Missing or invalid administration response.")
            else -> if (french) "Échec du service d'administration ($code)."
                else "Account administration service failed ($code)."
        }
    }
    var pending by remember(actorUser) { mutableStateOf<AdminChange?>(null) }
    var selected by remember(actorUser) { mutableStateOf<AdminAccountRow?>(null) }
    var active by remember(actorUser) { mutableStateOf(true) }
    DisposableEffect(actorUser) { onDispose { active = false } }
    fun current() = active && actor != null &&
        FirebaseAuth.getInstance().currentUser === actorUser
    fun load(reset: Boolean) {
        if (busy || !current()) return
        val token = if (reset) null else next ?: return
        busy = true
        error = null
        if (reset) { rows = emptyList(); next = null; selected = null; seenTokens=emptySet() }
        val payload = if (token == null) emptyMap<String, String>() else mapOf("pageToken" to token)
        functions.getHttpsCallable("adminListAccounts")
            .withTimeout(20L, java.util.concurrent.TimeUnit.SECONDS).call(payload).addOnCompleteListener { task ->
            if (!current()) return@addOnCompleteListener
            busy = false
            val consumed=seenTokens+listOfNotNull(token)
            val page=if(task.isSuccessful)parseAdminAccountPage(task.result?.data,consumed)else null
            if(page==null){
                error=failure(task.exception,"adminListAccounts");return@addOnCompleteListener
            }
            seenTokens=consumed
            rows=(rows+page.rows).associateBy{it.uid}.values.toList()
            next=page.nextPageToken
        }
    }
    fun editable(row: AdminAccountRow) = row.uid != actor
    fun apply(change: AdminChange) {
        if (busy || !current() || !editable(change.row) || (change.action == "delete" && change.row.admin)) return
        busy = true
        error = null
        val data = mutableMapOf<String, Any>("uid" to change.row.uid, "action" to change.action)
        change.value?.let { data["value"] = it }
        functions.getHttpsCallable("adminUpdateAccount")
            .withTimeout(20L, java.util.concurrent.TimeUnit.SECONDS).call(data).addOnCompleteListener { task ->
            if (!current()) return@addOnCompleteListener
            busy = false
            val envelope = if (task.isSuccessful) task.result?.data as? Map<*, *> else null
            if (change.action == "delete") {
                if (envelope?.get("deletedUid") != change.row.uid) {
                    error = failure(task.exception,"adminUpdateAccount"); return@addOnCompleteListener
                }
                rows = rows.filterNot { it.uid == change.row.uid }
                if (selected?.uid == change.row.uid) selected = null
                return@addOnCompleteListener
            }
            val result = parseAdminAccount(envelope?.get("account"))
            if (result == null || result.uid != change.row.uid) {
                error = failure(task.exception,"adminUpdateAccount"); return@addOnCompleteListener
            }
            rows = rows.map { if (it.uid == result.uid) result else it }
            if (selected?.uid == result.uid) selected = result
        }
    }
    LaunchedEffect(actorUser) { load(true) }
    val yes = stringResource(R.string.admin_table_yes)
    val no = stringResource(R.string.admin_table_no)
    val unknown = stringResource(R.string.admin_table_unknown)
    fun status(v: Boolean?) = when(v) { true -> yes; false -> no; null -> unknown }
    Dialog(onDismissRequest = { if (!busy) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxWidth().padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.admin_table_title), style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { load(true) }, enabled = !busy) { Text(stringResource(R.string.admin_table_refresh)) }
                    TextButton(onClick = onClose, enabled = !busy) { Text(stringResource(R.string.admin_table_close)) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    Row {
                        Text(stringResource(R.string.admin_table_email), Modifier.width(240.dp))
                        Text(stringResource(R.string.admin_table_license), Modifier.width(100.dp))
                        Text(stringResource(R.string.admin_table_admin), Modifier.width(130.dp))
                        Text(stringResource(R.string.admin_table_active), Modifier.width(100.dp))
                        Text(stringResource(R.string.admin_table_verified), Modifier.width(100.dp))
                        Text(stringResource(R.string.admin_table_actions), Modifier.width(130.dp))
                    }
                    HorizontalDivider()
                    LazyColumn(Modifier.width(800.dp).heightIn(max = 440.dp)) {
                        items(rows, key = { it.uid }) { row ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { selected = row }, modifier = Modifier.width(240.dp)) {
                                    Text(row.email.ifBlank { row.uid })
                                }
                                TextButton(onClick = { pending = AdminChange(row, "license", row.licensed != true) },
                                    enabled = !busy && editable(row) && !row.admin && row.licensed != null && !row.disabled &&
                                        (row.licensed == true || row.verified), modifier = Modifier.width(100.dp)) { Text(status(row.licensed)) }
                                TextButton(onClick = { pending = AdminChange(row, "administrator", !row.admin) },
                                    enabled = !busy && editable(row) &&
                                        (row.admin || (row.verified && !row.disabled)), modifier = Modifier.width(130.dp)) {
                                    Text(status(row.admin))
                                }
                                TextButton(onClick = { pending = AdminChange(row, "disable", !row.disabled) },
                                    enabled = !busy && editable(row) && (!row.admin || row.disabled), modifier = Modifier.width(100.dp)) { Text(status(!row.disabled)) }
                                Text(status(row.verified), Modifier.width(100.dp))
                                TextButton(enabled = !busy && editable(row) && !row.admin,
                                    onClick = { pending = AdminChange(row, "delete", true) },
                                    modifier = Modifier.width(130.dp)) {
                                    Text(stringResource(R.string.admin_table_delete), color = if (!busy && editable(row) && !row.admin) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                if (next != null) OutlinedButton(enabled = !busy, onClick = { load(false) }) { Text(stringResource(R.string.admin_table_more)) }
                if (!busy && error == null && rows.isEmpty()) Text(stringResource(R.string.admin_table_empty))
            }
        }
    }
    selected?.let { row ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(row.email.ifBlank { row.uid }) },
            text = { Column {
                Text(status(row.verified))
                OutlinedButton(enabled = !busy && editable(row), onClick = { selected = null; pending = AdminChange(row, "revoke_sessions", null) }) {
                    Text(stringResource(R.string.admin_table_revoke))
                }
                if (row.passwordLinked && !row.disabled && row.email.isNotBlank()) {
                    OutlinedButton(enabled = !busy && editable(row), onClick = {
                        busy = true; error = null; selected = null
                        FirebaseAuth.getInstance().sendPasswordResetEmail(row.email).addOnCompleteListener {
                            if (current()) { busy = false; error = if (it.isSuccessful) null else failure(it.exception) }
                        }
                    }) { Text(stringResource(R.string.admin_table_reset)) }
                }
            } }, confirmButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.admin_table_close)) } })
    }
    pending?.let { change ->
        val permission = stringResource(when(change.action) {
            "delete" -> R.string.admin_table_delete
            "license" -> R.string.admin_table_license
            "administrator" -> R.string.admin_table_admin
            "disable" -> R.string.admin_table_active
            else -> R.string.admin_table_revoke
        })
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.admin_table_confirm)) },
            text = { if (change.action == "delete") Text(stringResource(R.string.admin_table_delete_warning, change.row.email.ifBlank { change.row.uid })) else Text(change.row.email.ifBlank { change.row.uid } + "\n" + permission +
                (change.value?.let { ": " + status(if (change.action == "disable") !it else it) } ?: "")) },
            confirmButton = { TextButton(onClick = { pending = null; apply(change) }) { Text(stringResource(R.string.admin_table_confirm)) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.admin_table_cancel)) } })
    }
}
