package com.camarodiag.gen5.auth

import kotlinx.coroutines.CancellationException

/** Explicit server diagnostics. No account IDs, emails, tokens or server
 * response bodies are retained in the report. No mutating action is sent. */
internal enum class FirebaseProbe(val endpoint: String) {
    AUTH("Firebase Authentication"),
    GET_ACCOUNT("adminGetAccount"),
    LIST_ACCOUNTS("adminListAccounts"),
    LICENSE("getMyLicenseStatus"),
    UPDATE_GUARD("adminUpdateAccount"),
    FIRST_INSTALL("checkConnectorFirstInstallOwner")
}

internal enum class FirebaseProbeStatus { PASS, FAIL, EXPECTED_DENIAL, SKIPPED }

internal data class FirebaseProbeResult(
    val probe: FirebaseProbe, val status: FirebaseProbeStatus,
    val detailFr: String, val detailEn: String, val code: String? = null,
    val elapsedMs: Long? = null
)

internal data class FirebaseProbeReply(val data: Any? = null, val errorCode: String? = null)

internal data class FirebaseProbeIdentity(
    val uid: String, val email: String, val firstInstallEligible: Boolean
)

internal object FirebaseProbePolicy {
    private fun result(probe: FirebaseProbe, status: FirebaseProbeStatus, fr: String,
        en: String, code: String? = null) = FirebaseProbeResult(probe,status,fr,en,code)
    private fun pass(probe: FirebaseProbe, fr: String, en: String) =
        result(probe,FirebaseProbeStatus.PASS,fr,en)
    private fun fail(probe: FirebaseProbe, fr: String, en: String, code: String? = null) =
        result(probe,FirebaseProbeStatus.FAIL,fr,en,code)
    fun skipped(probe: FirebaseProbe, fr: String, en: String) =
        result(probe,FirebaseProbeStatus.SKIPPED,fr,en)
    private fun map(value: Any?): Map<*, *>? = value as? Map<*, *>
    private fun ownerLicense(value: Any?): Boolean = map(value)?.let {
        it["licensed"] == true && it["verified"] == true && it["source"] == "owner"
    } == true

    private fun validAccountLicense(row: Map<*, *>): Boolean {
        val license = map(row["license"]) ?: return false
        val source = license["source"] as? String ?: return false
        val licensed = license["licensed"]
        val verified = license["verified"]
        if (!license.containsKey("licensed")) return false
        if (row["disabled"] == true)
            return source == "disabled" && licensed == false && verified == true
        if (row["emailVerified"] != true || (row["email"] as? String).isNullOrBlank())
            return source == "unverified" && licensed == false && verified == false
        if (source == "unavailable")
            return licensed == null && verified == false
        if (row["administrator"] == true) return ownerLicense(license)
        return OfflineSessionPolicy.acceptsOrdinaryLicenseResponse(licensed as? Boolean,source,verified == true)
    }

    fun identity(uid: String, email: String?, claims: Map<String, Any?>,
        providers: Collection<String>, expiration: Long, now: Long): FirebaseProbeIdentity? {
        if (uid.isBlank() || email.isNullOrBlank() || expiration <= now ||
            !OwnerFunctionalTestPolicy.isLocalAllowed(claims)) return null
        val authTime = (claims["auth_time"] as? Number)?.toLong()
        val recent = authTime != null && authTime in 1..now && now-authTime <= 300
        return FirebaseProbeIdentity(uid,email, recent && OwnerFunctionalTestPolicy.isAllowed(providers,claims))
    }

    private fun error(probe: FirebaseProbe, code: String): FirebaseProbeResult = when(code) {
        "NOT_FOUND", "UNIMPLEMENTED" -> fail(probe,
            "Fonction ou ressource introuvable ; vérifier le déploiement.",
            "Function or resource not found; check deployment.",code)
        "UNAUTHENTICATED" -> fail(probe,"Session non authentifiée.","Unauthenticated session.",code)
        "PERMISSION_DENIED" -> fail(probe,"Droits refusés côté serveur.","Server denied permissions.",code)
        "UNAVAILABLE", "DEADLINE_EXCEEDED", "NETWORK" -> fail(probe,
            "Serveur ou Internet indisponible.","Server or Internet unavailable.",code)
        else -> fail(probe,"Appel Firebase en échec.","Firebase call failed.",code)
    }

    fun evaluate(probe: FirebaseProbe, reply: FirebaseProbeReply,
        identity: FirebaseProbeIdentity): FirebaseProbeResult {
        val code = reply.errorCode
        if (probe == FirebaseProbe.UPDATE_GUARD && code == "INVALID_ARGUMENT")
            return result(probe,FirebaseProbeStatus.EXPECTED_DENIAL,
                "Requête vide correctement refusée ; aucune écriture testée.",
                "Empty request correctly rejected; no write tested.",code)
        if (probe == FirebaseProbe.FIRST_INSTALL && code == "PERMISSION_DENIED" &&
            !identity.firstInstallEligible)
            return result(probe,FirebaseProbeStatus.EXPECTED_DENIAL,
                "Refus attendu : connexion Google récente (5 min) requise. Succès du premier flash non testé.",
                "Expected denial: recent Google sign-in (5 min) required. First-install success not tested.",code)
        if (code != null) return error(probe,code)
        val data = map(reply.data)
        return when (probe) {
            FirebaseProbe.AUTH -> fail(probe,"Contrôle Auth distinct.","Separate Auth check.")
            FirebaseProbe.GET_ACCOUNT -> {
                val account = map(data?.get("account"))
                if (account != null && account["uid"] == identity.uid && account["administrator"] == true &&
                    account["functionalTests"] == true && account["emailVerified"] == true &&
                    account["disabled"] == false && ownerLicense(account["license"]))
                    pass(probe,"Compte réel confirmé ; rôle commun et accès complet.",
                        "Current account confirmed; common role and full access.")
                else fail(probe,"Compte, rôle commun ou licence propriétaire incohérents.",
                    "Account, common role or owner entitlement mismatch.")
            }
            FirebaseProbe.LIST_ACCOUNTS -> {
                val rows = data?.get("accounts") as? List<*>
                val accounts = rows?.mapNotNull { map(it) }
                val cursor = data?.get("nextPageToken")
                if (rows == null || accounts == null || rows.size != accounts.size ||
                    rows.size > 25 || (cursor != null && (cursor !is String || cursor.isBlank())) ||
                    accounts.any { row ->
                        val admin = row["administrator"] as? Boolean
                        val owner = row["functionalTests"] as? Boolean
                        (row["uid"] as? String).isNullOrBlank() ||
                            admin == null || owner == null || admin != owner ||
                            row["email"] !is String || row["emailVerified"] !is Boolean || row["disabled"] !is Boolean ||
                            !validAccountLicense(row)
                    } || accounts.map { it["uid"] }.distinct().size != accounts.size)
                    fail(probe,"Page de comptes invalide ou rôles non équivalents.",
                        "Invalid account page or unequal role flags.")
                else {
                    val firestoreRead = data?.get("firestoreReadVerified")
                    if (data?.containsKey("firestoreReadVerified") == true && firestoreRead != true)
                        return fail(probe,"Contrôle explicite de lecture Firestore en échec.",
                            "Explicit Firestore read check failed.")
                    val unavailable = accounts.count { map(it["license"])?.get("source") == "unavailable" }
                    if (unavailable > 0) fail(probe,
                        "Liste accessible : ${rows.size} compte(s), $unavailable licence(s) indisponible(s).",
                        "List accessible: ${rows.size} account(s), $unavailable license lookup(s) unavailable.")
                    else {
                        // Owner and disabled/unverified accounts bypass the ordinary
                        // Firestore lookup. Do not claim that Firestore was tested in that case.
                        val ordinary = accounts.count { row ->
                            map(row["license"])?.get("source") in
                                setOf("none","mismatch","administrative","purchase","promotion")
                        }
                        val fr = if (ordinary > 0) "$ordinary consultation(s) de licence ordinaire confirmée(s)."
                            else if (firestoreRead == true) "Lecture Firestore explicite confirmée, sans écriture ; licence ordinaire non testée."
                            else "Aucune licence ordinaire sur cette page : lecture Firestore non démontrée."
                        val en = if (ordinary > 0) "$ordinary ordinary license lookup(s) confirmed."
                            else if (firestoreRead == true) "Explicit Firestore read confirmed, no write; ordinary license not tested."
                            else "No ordinary license on this page: Firestore read not demonstrated."
                        pass(probe,"Première page : ${rows.size} compte(s), rôles cohérents. $fr",
                            "First page: ${rows.size} account(s), consistent roles. $en")
                    }
                }
            }
            FirebaseProbe.LICENSE -> if (ownerLicense(data))
                pass(probe,"Droits complets confirmés par le serveur.",
                    "Full entitlement confirmed by server.")
            else fail(probe,"Réponse de licence propriétaire incohérente.",
                "Unexpected owner entitlement response.")
            FirebaseProbe.UPDATE_GUARD -> fail(probe,
                "Requête vide acceptée à tort ; aucune action de modification envoyée.",
                "Empty request unexpectedly accepted; no mutation action was sent.")
            FirebaseProbe.FIRST_INSTALL -> if (identity.firstInstallEligible &&
                data != null && data["ownerEligibilityVerified"] == true && data["firstInstallFlashAuthorized"] == false &&
                data["reason"] == "LOCAL_USB_AND_IMAGE_CHECKS_REQUIRED")
                pass(probe,"Éligibilité confirmée ; aucun flash autorisé ou exécuté.",
                    "Eligibility confirmed; no flash authorized or performed.")
            else fail(probe,"Réponse ou prérequis premier flash incohérents.",
                "First-install response or prerequisites inconsistent.")
        }
    }

    /** Test license only after an authoritative self-read confirms owner
     * status. The existing license endpoint auto-provisions ordinary users,
     * so never probe it for a known non-owner or an unverified deployment.
     * The update probe sends no UID, action or value whatsoever. */
    suspend fun run(identity: FirebaseProbeIdentity, current: () -> Boolean,
        invoke: suspend (FirebaseProbe, Map<String, Any>) -> FirebaseProbeReply,
        monotonicMs: () -> Long, publish: (FirebaseProbeResult) -> Unit,
        selected: Set<FirebaseProbe> = FirebaseProbe.entries.toSet()) {
        suspend fun probe(p: FirebaseProbe, payload: Map<String, Any> = emptyMap()): FirebaseProbeResult {
            if (!current()) throw CancellationException("Account scope changed")
            val started = monotonicMs()
            val response = invoke(p,payload)
            if (!current()) throw CancellationException("Account scope changed")
            return evaluate(p,response,identity).copy(elapsedMs=(monotonicMs()-started).coerceAtLeast(0))
                .also(publish)
        }
        val self = if (FirebaseProbe.GET_ACCOUNT in selected)
            probe(FirebaseProbe.GET_ACCOUNT,mapOf("email" to identity.email)) else null
        if (FirebaseProbe.LIST_ACCOUNTS in selected) probe(FirebaseProbe.LIST_ACCOUNTS,mapOf("verifyFirestore" to true))
        if (FirebaseProbe.LICENSE in selected) {
            if (self == null || self.status == FirebaseProbeStatus.PASS) {
                // Even an individual license test must confirm the real server role
                // immediately before calling the auto-provisioning endpoint.
                val fresh = probe(FirebaseProbe.GET_ACCOUNT,mapOf("email" to identity.email))
                if (fresh.status == FirebaseProbeStatus.PASS) probe(FirebaseProbe.LICENSE)
                else publish(skipped(FirebaseProbe.LICENSE,"Rôle serveur non confirmé ; attribution automatique évitée.",
                    "Server role not confirmed; automatic grant avoided."))
            } else publish(skipped(FirebaseProbe.LICENSE,"Rôle serveur non confirmé ; attribution automatique évitée.",
                "Server role not confirmed; automatic grant avoided."))
        }
        if (FirebaseProbe.UPDATE_GUARD in selected) probe(FirebaseProbe.UPDATE_GUARD)
        if (FirebaseProbe.FIRST_INSTALL in selected) probe(FirebaseProbe.FIRST_INSTALL)
    }
}
