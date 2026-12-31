package com.camarodiag.gen5.ui

import com.camarodiag.gen5.domain.model.EcuModule
import com.camarodiag.gen5.domain.model.ModuleStatus
import com.camarodiag.gen5.domain.model.VehicleVinMatcher

enum class FunctionalTestOutcome { PASSED, FAILED, NOT_TESTED }

enum class FunctionalProtocol(val id: String, val title: String, val implemented: Boolean = false,
    val expectedLegacyElmProtocol: Int? = null) {
    J1979("SAE-J1979", "SAE J1979 — OBD-II", true),
    J1979_PWM("SAE-J1979-J1850-PWM", "SAE J1979 — J1850 PWM", true, 1),
    J1979_VPW("SAE-J1979-J1850-VPW", "SAE J1979 — J1850 VPW", true, 2),
    J1979_ISO9141("SAE-J1979-ISO9141-2", "SAE J1979 — ISO 9141-2", true, 3),
    J1979_KWP_SLOW("SAE-J1979-KWP-SLOW", "SAE J1979 — KWP slow init", true, 4),
    J1979_KWP_FAST("SAE-J1979-KWP-FAST", "SAE J1979 — KWP fast init", true, 5),
    DOIP("ISO-13400", "ISO 13400 — DoIP", true),
    J1979_2("SAE-J1979-2", "SAE J1979-2 — OBDonUDS"),
    UDS("ISO-14229", "ISO 14229 — UDS"),
    CAN("CAN-CLASSIC", "CAN 11/29 bit"),
    CAN_FD("CAN-FD", "CAN-FD"),
    ISOTP("ISO-15765-2-CAN", "ISO 15765-2 — CAN"),
    ISOTP_FD("ISO-15765-2-FD", "ISO 15765-2 — CAN-FD"),
    ISO9141("ISO-9141-2", "ISO 9141-2"),
    KWP("ISO-14230", "ISO 14230 — KWP2000"),
    VPW("SAE-J1850-VPW", "SAE J1850 VPW"),
    PWM("SAE-J1850-PWM", "SAE J1850 PWM"),
    SWCAN("SAE-J2411", "SAE J2411 — SW-CAN"),
    GMLAN("GM-GMLAN", "GM GMLAN"),
    CLASS2("GM-CLASS-2", "GM Class 2"),
    ALDL("GM-ALDL", "GM ALDL"),
    LIN("ISO-17987", "ISO 17987 — LIN"),
    J1939_21("SAE-J1939-21", "SAE J1939-21"),
    J1939_22("SAE-J1939-22", "SAE J1939-22"),
    J1939_81("SAE-J1939-81", "SAE J1939-81"),
    J1708("SAE-J1708", "SAE J1708"),
    J1587("SAE-J1587", "SAE J1587"),
    KWP1281("VAG-KWP1281", "VAG KWP1281"),
    TP20("VAG-TP2-0", "VAG TP2.0"),
    J2534_1("SAE-J2534-1", "SAE J2534-1"),
    J2534_2("SAE-J2534-2", "SAE J2534-2"),
    RP1210("SAE-RP1210", "SAE RP1210"),
    D_PDU("ISO-22900-2", "ISO 22900-2 — D-PDU API");

    val isJ1979Recipe: Boolean get() = this == J1979 || expectedLegacyElmProtocol != null
}

data class DoIpFunctionalTarget(
    val host: String, val tester: String, val ecu: String, val vin: String,
    val tls: Boolean, val physicalVehicleConfirmed: Boolean
) {
    val valid: Boolean get() = physicalVehicleConfirmed && host.isNotBlank() &&
        tester.matches(Regex("[0-9A-Fa-f]{4}")) && ecu.matches(Regex("[0-9A-Fa-f]{4}")) &&
        !tester.equals(ecu, true) && vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))
}

data class FunctionalTestCheck(
    val key: String,
    val group: String,
    val labelEn: String,
    val labelFr: String,
    val outcome: FunctionalTestOutcome,
    val detailEn: String,
    val detailFr: String
)

/** Immutable evidence context captured at the start of a physical run. */
data class FunctionalTestContext(
    val selectedVin: String,
    val adapterName: String,
    val transport: String,
    val connectionGeneration: Long,
    val observedVin: String? = null
)

data class FunctionalTestState(
    val running: Boolean = false,
    val startedAtMillis: Long? = null,
    val finishedAtMillis: Long? = null,
    val checks: List<FunctionalTestCheck> = emptyList(),
    val error: String? = null,
    val context: FunctionalTestContext? = null,
    val rawObdExchanges: List<String> = emptyList(),
    val protocol: FunctionalProtocol? = null,
    val obdScan: com.camarodiag.gen5.data.obd.ObdScanReport? = null,
    val doIpTarget: DoIpFunctionalTarget? = null,
    val evapCampaign: Boolean = false,
    val evapResult: com.camarodiag.gen5.data.obd.ObdEvapResult? = null,
    val clearCampaign: Boolean = false,
    val clearResult: com.camarodiag.gen5.data.obd.ObdClearRecipeResult? = null,
    val clearBaseline: com.camarodiag.gen5.data.obd.ObdClearRecipeResult? = null,
    val legacyTarget: com.camarodiag.gen5.data.obd.LegacyMutationTarget? = null,
    val legacyBaseline: com.camarodiag.gen5.data.obd.LegacyMutationResult? = null,
    val legacyResult: com.camarodiag.gen5.data.obd.LegacyMutationResult? = null,
    val legacyDiscovery: com.camarodiag.gen5.data.obd.LegacySourceDiscovery? = null,
    val legacyRead: com.camarodiag.gen5.data.obd.LegacyReadReport? = null,
    val livePlan: com.camarodiag.gen5.data.obd.J1979LivePlan? = null,
    val liveReport: com.camarodiag.gen5.data.obd.J1979LiveReport? = null,
    val liveRecent: List<com.camarodiag.gen5.data.obd.J1979LiveObservation> = emptyList(),
    val networkPlan: com.camarodiag.gen5.data.obd.J1979NetworkPlan? = null,
    val networkReport: com.camarodiag.gen5.data.obd.J1979NetworkReport? = null,
    val freezePlan: com.camarodiag.gen5.data.obd.J1979FreezePlan? = null,
    val freezeReport: com.camarodiag.gen5.data.obd.J1979FreezeReport? = null,
    val nativeFreezeTarget: com.camarodiag.gen5.data.obd.CamaroDiagConnectorFreezeCampaign.Target? = null,
    val nativeFreezeEvidence: com.camarodiag.gen5.data.obd.CamaroDiagConnectorFreezeCampaign.Evidence? = null,
    val nativeMaintenanceEvidence: com.camarodiag.gen5.data.obd.CamaroDiagConnectorMaintenanceCampaign.Evidence? = null,
    val nativeMaintenanceTarget: com.camarodiag.gen5.data.obd.CamaroDiagConnectorMaintenanceCampaign.Target? = null,
    val nativeLiveEvidence: com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.Evidence? = null,
    val nativeLiveTarget: com.camarodiag.gen5.data.obd.CamaroDiagConnectorLiveCampaign.Target? = null,
    val nativeUsbEvidence: String? = null,
    val physicalScanEvidence: String? = null
) {
    val canExport: Boolean get() = !running && finishedAtMillis != null && context != null && checks.isNotEmpty()
}

/** Enumerates all supported transports and topology candidates without inventing hardware results. */
object FunctionalTestPlanner {
    /** Actual local permission-policy checks, never evidence of server or ECU communication. */
    internal fun accountChecks(access: com.camarodiag.gen5.auth.AccountAccessSnapshot): List<FunctionalTestCheck> {
        val role = com.camarodiag.gen5.auth.LicenseLevel.OWNER
        val profile = com.camarodiag.gen5.auth.AccountSimulationProfile.REAL
        val uid = access.uid
        fun row(key: String, en: String, fr: String, passed: Boolean) = FunctionalTestCheck(
            "account:$key", "account", en, fr,
            if (passed) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
            if (passed) "Local policy verified; no network or ECU test." else "Local policy mismatch.",
            if (passed) "Règle locale vérifiée ; aucun essai réseau ou ECU." else "Incohérence de la règle locale.")
        if (!access.permitsOwnerTests()) return listOf(
            row("owner", "Current administrator / owner session",
                "Session administrateur / propriétaire actuelle", false))
        val standard = com.camarodiag.gen5.auth.AccountAccessSnapshot.fromGate(uid, role,
            com.camarodiag.gen5.auth.AccountSimulationProfile.STANDARD, true)
        val licensed = com.camarodiag.gen5.auth.AccountAccessSnapshot.fromGate(uid, role,
            com.camarodiag.gen5.auth.AccountSimulationProfile.LICENSED, true)
        val unauthorized = com.camarodiag.gen5.auth.AccountAccessSnapshot.fromGate(uid,
            com.camarodiag.gen5.auth.LicenseLevel.FREE,
            com.camarodiag.gen5.auth.AccountSimulationProfile.LICENSED, true)
        val verified = mapOf<String, Any?>("email_verified" to true)
        val equivalentRoles = listOf("admin_accounts", "owner_functional_tests").all { claim ->
            val claims = verified + (claim to true)
            com.camarodiag.gen5.auth.OwnerFunctionalTestPolicy.isLocalAllowed(claims) &&
                com.camarodiag.gen5.auth.AccountAdminAccessPolicy.isAllowed(claims)
        } && !com.camarodiag.gen5.auth.OwnerFunctionalTestPolicy.isLocalAllowed(
            verified + ("license_active" to true))
        return listOf(
            row("owner", "Current administrator / owner session", "Session administrateur / propriétaire actuelle",
                access.permitsOwnerTests() && access.permitsPremium(true)),
            row("standard", "Standard profile restrictions", "Restrictions du profil standard",
                standard.level == com.camarodiag.gen5.auth.LicenseLevel.FREE &&
                    !standard.permitsPremium(true) && !standard.permitsOwnerTests()),
            row("licensed", "Licensed profile restrictions", "Restrictions du profil licencié",
                licensed.level == com.camarodiag.gen5.auth.LicenseLevel.PREMIUM &&
                    licensed.permitsPremium(true) && !licensed.permitsOwnerTests()),
            row("isolation", "Preview and session isolation", "Isolation des profils et sessions",
                unauthorized.profile == profile && !unauthorized.permitsPremium(true) &&
                    !access.forAccount(uid, null).permitsOwnerTests()),
            row("role-aliases", "Administrator / owner role equivalence", "Équivalence administrateur / propriétaire",
                equivalentRoles)
        )
    }

    private val connectorKinds = listOf(
        Triple("BLUETOOTH", "Bluetooth Classic / ELM327", "Bluetooth classique / ELM327"),
        Triple("BLE", "Bluetooth LE / OBDLink", "Bluetooth LE / OBDLink"),
        Triple("USB", "USB OTG / ELM-STN", "USB OTG / ELM-STN"),
        Triple("WIFI", "Wi-Fi / ELM327", "Wi-Fi / ELM327"),
        Triple("J2534_BRIDGE", "Windows J2534 bridge", "Pont J2534 Windows")
    )

    fun initial(
        modules: List<EcuModule>, activeTransport: String, physicalConnection: Boolean
    ): List<FunctionalTestCheck> {
        val connectorRows = connectorKinds.map { (kind, en, fr) ->
            val present = physicalConnection && activeTransport == kind
            FunctionalTestCheck(
                key = "connector:" + kind, group = "connector", labelEn = en, labelFr = fr,
                outcome = if (present) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.NOT_TESTED,
                detailEn = if (present) "Physical transport connected and probed." else "Not connected; no physical test executed.",
                detailFr = if (present) "Interface physique connectée et vérifiée." else "Non connectée : aucun essai physique."
            )
        }
        val moduleRows = modules.map { ecu ->
            val absent = ecu.status == ModuleStatus.NOT_EQUIPPED
            FunctionalTestCheck(
                key = "module:" + ecu.id, group = "ecu",
                labelEn = ecu.shortName + " — " + ecu.nameEn,
                labelFr = ecu.shortName + " — " + ecu.nameFr,
                outcome = FunctionalTestOutcome.NOT_TESTED,
                detailEn = if (absent) "Not equipped on this vehicle profile." else
                    "Unverified: physical ECU address, protocol or equipment must be confirmed.",
                detailFr = if (absent) "Absent selon la configuration du véhicule." else
                    "Non vérifié : adresse physique, protocole ou présence à confirmer."
            )
        }
        val services = listOf(
            Triple("vin", "Read ECU / vehicle identification", "Lecture identification ECU / VIN"),
            Triple("pids", "OBD-II supported PIDs", "PID OBD-II pris en charge"),
            Triple("dtcs", "Read DTCs (no clearing)", "Lecture des défauts (sans effacement)"),
            Triple("readiness", "Emissions readiness", "Moniteurs antipollution")
        ).map { (kind, en, fr) ->
            FunctionalTestCheck(
                key = "service:" + kind, group = "service", labelEn = en, labelFr = fr,
                outcome = FunctionalTestOutcome.NOT_TESTED,
                detailEn = "Awaiting a compatible physical diagnostic channel.",
                detailFr = "En attente d'un canal de diagnostic physique compatible."
            )
        }
        return connectorRows + moduleRows + services
    }

    /** Included in the existing Run All report, even when hardware is absent. */
    fun releaseReadChecks(): List<FunctionalTestCheck> = listOf(
        Triple("odometer", "Physical odometer PID A6", "Odomètre physique PID A6"),
        Triple("flex-identity", "LFX 2012 physical Mode 09 fingerprint", "Empreinte physique Mode 09 LFX 2012"),
        Triple("flex-os", "LFX 2012 physical GMLAN OS identity", "Identification OS physique GMLAN LFX 2012"),
        Triple("flex-archive", "Local FlexFuel archive integrity", "Intégrité de l'archive FlexFuel locale"),
        Triple("flex-layout", "Experimental archived E39 layout observations", "Observations expérimentales des structures E39 archivées"),
        Triple("flex-targeted-parameter", "FlexFuel first-write safety qualification (no ECU write)", "Qualification de sécurité du premier essai FlexFuel (sans écriture ECU)"),
        Triple("flex-fuel", "LFX 2012 verified fuel survey", "Relevé carburant LFX 2012 vérifié"),
        Triple("flex-ethanol", "LFX ethanol content reply (PID 52)", "LFX : teneur en éthanol déclarée (PID 52)"),
        Triple("flex-fuel-type", "LFX recognized fuel type (PID 51)", "LFX : type de carburant reconnu (PID 51)"),
        Triple("flex-trims", "LFX all four fuel trim replies", "LFX : quatre corrections carburant"),
        Triple("flex-context", "LFX operating context replies", "LFX : paramètres de fonctionnement moteur"),
        Triple("can-passive", "CAN passive capture and restoration", "Capture CAN passive et restauration"),
        Triple("bcm", "Pilotage physical BCM identification", "Pilotage : identification physique BCM"),
        Triple("hvac-controls", "Physical HVAC controls and readback", "Pilotage HVAC physique et relecture"),
        Triple("backup-integrity", "Existing ECU backup evidence integrity", "Intégrité des preuves de sauvegarde ECU existantes"),
        Triple("recovery", "ECU write / recovery qualification", "Qualification écriture / récupération ECU"),
        Triple("ia-head", "AI signed release access", "IA : accès à la release signée"),
        Triple("ia-cache", "AI authenticated local cache", "IA : cache local authentifié"),
        Triple("ia-documentary", "AI documentary query (no observed DTC)", "IA : recherche documentaire (aucun DTC relevé)"),
        Triple("ia-model", "AI on-device model availability", "IA : disponibilité du modèle local"),
        Triple("ia-draft", "AI on-device documentary draft", "IA : synthèse documentaire locale"),
        Triple("ia-ranking", "AI on-device evidence ranking", "IA : classement local des pistes documentaires"),
        Triple("ia-community-access", "AI community service (read only)", "IA : accès au service communautaire (lecture seule)"),
        Triple("ia-community-reviews", "AI community review page", "IA : liste des contributions (lecture seule)")
    ).map { (id,en,fr) ->
        FunctionalTestCheck("release:$id","release",en,fr,FunctionalTestOutcome.NOT_TESTED,
            when (id) {
                "flex-targeted-parameter" -> "Qualification only: Run All never sends an ECU write. A same-value/no-op write is not presumed harmless. The first physical write remains blocked until an exact OEM/OS parameter and route prove no actuator command or unintended persistent effect, with verified restoration, independent readback and recovery."
                "hvac-controls" -> "HVAC buttons and command engine exist; exact OEM actuator profile and live transport not qualified."
                else -> "No verified result in this campaign; compatible hardware and safe procedure required."
            },
            when (id) {
                "flex-targeted-parameter" -> "Qualification uniquement : « Tout exécuter » n'envoie jamais d'écriture ECU. Une écriture de la valeur déjà présente (« no-op ») n'est pas présumée inoffensive. Le premier essai physique reste bloqué tant qu'un paramètre et une voie OEM/OS exacts ne prouvent pas l'absence de commande d'actionneur ou d'effet persistant indésirable, avec restauration vérifiée, relecture indépendante et procédure de récupération."
                "hvac-controls" -> "Boutons HVAC et moteur de commande présents ; profil OEM exact et transport physique non qualifiés."
                else -> "Aucun résultat vérifié dans cette campagne ; matériel compatible et procédure sûre requis."
            })
    }

    /** Independent results from the SAME physically attributed fuel survey.
     * No additional ECU requests; a partial survey cannot pass the other rows. */
    internal fun flexFuelSignalChecks(
        sample: com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.Snapshot,
        expectedVin: String
    ): List<FunctionalTestCheck> {
        val verified = sample.verifiedVin == expectedVin && sample.verifiedResponder != null
        val rows = releaseReadChecks().associateBy { it.key }
        fun result(id: String, valid: Boolean, en: String, fr: String): FunctionalTestCheck =
            rows.getValue("release:$id").copy(
                outcome = if (verified && valid) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.NOT_TESTED,
                detailEn = if (verified) en else "Physical VIN / responder not verified.",
                detailFr = if (verified) fr else "VIN / répondant physique non vérifié.")
        val ethanol = sample.reading(com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.ETHANOL)
        val type = sample.fuelType
        val trims = sample.readings.filter { it.pid != com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly.ETHANOL }
        val reportedTrims = trims.count { it.raw != null }
        val reportedContext = sample.operatingContext.count { it.raw != null }
        val contextSize = com.camarodiag.gen5.data.obd.LfxFuelOperatingContext.PIDS.size
        val typeRecognized = type?.isEthanolBlend == true
        val typeDetailEn = "PID 51: ${type?.availability ?: "NOT_REQUESTED"}, raw=${type?.raw}, code=${type?.mnemonic}, ethanol blend=${type?.isEthanolBlend == true}"
        val typeDetailFr = "PID 51 : ${type?.availability ?: "NON_DEMANDE"}, brut=${type?.raw}, code=${type?.mnemonic}, mélange éthanol=${type?.isEthanolBlend == true}"
        return listOf(
            result("flex-ethanol", ethanol.raw != null,
                "PID 52: ${ethanol.availability}, raw=${ethanol.raw}, percent=${ethanol.percent}; sensor not established.",
                "PID 52 : ${ethanol.availability}, brut=${ethanol.raw}, pourcentage=${ethanol.percent} ; capteur non confirmé."),
            result("flex-fuel-type", typeRecognized,
                "$typeDetailEn; activation not established.", "$typeDetailFr ; activation non confirmée."),
            result("flex-trims", reportedTrims == trims.size,
                "$reportedTrims/${trims.size} reported; ${trims.joinToString { "%02X=%s".format(java.util.Locale.ROOT,it.pid,it.availability) }}.",
                "$reportedTrims/${trims.size} relevées ; ${trims.joinToString { "%02X=%s".format(java.util.Locale.ROOT,it.pid,it.availability) }}."),
            result("flex-context", reportedContext == contextSize,
                "$reportedContext/$contextSize reported; sequential readings.",
                "$reportedContext/$contextSize relevés ; lectures successives.")
        )
    }

    fun doIpChecks(): List<FunctionalTestCheck> = listOf(
        Triple("discovery", "UDP gateway identification", "Identification passerelle UDP"),
        Triple("status", "Gateway status", "État de la passerelle"),
        Triple("power", "Diagnostic power mode", "Mode alimentation diagnostic"),
        Triple("vin", "TCP / TLS routing and ECU VIN", "Routage TCP / TLS et VIN ECU"),
        Triple("dtc_count", "UDS DTC count", "Nombre de défauts UDS"),
        Triple("dtcs", "UDS DTC read", "Lecture des défauts UDS"),
        Triple("write", "Write / recovery (separate test)", "Écriture / restauration (essai distinct)")
    ).map { (id, en, fr) ->
        FunctionalTestCheck("protocol:$id", "protocol", en, fr, FunctionalTestOutcome.NOT_TESTED,
            "No verified response in this campaign.", "Aucune réponse vérifiée dans cette campagne.")
    }

    fun legacyMutationChecks(): List<FunctionalTestCheck> = listOf(
        Triple("scope","Documented response scope and VIN","Sources documentées et VIN"),
        Triple("baseline","Durable initial evidence","Preuves initiales sauvegardées"),
        Triple("ack","Operation acknowledgment","Acquittement de la demande"),
        Triple("readback","Confirmed and pending DTC readback","Relecture défauts confirmés et en attente"),
        Triple("remaining","Absence of confirmed and pending DTC on documented sources","Absence de défauts confirmés et en attente sur les sources documentées"),
        Triple("evap","EVAP leak test completion","Fin du test de fuite EVAP")
    ).map { (key,en,fr) -> FunctionalTestCheck("legacy:$key","protocol",en,fr,
        FunctionalTestOutcome.NOT_TESTED,"No verified evidence.","Aucune preuve vérifiée.") }

    fun legacyMutationResults(state: FunctionalTestState,
        result: com.camarodiag.gen5.data.obd.LegacyMutationResult,
        baselineSaved: Boolean): FunctionalTestState {
        var checks = state.checks
        fun mark(key: String, status: FunctionalTestOutcome, en: String, fr: String) {
            checks = updated(checks,"legacy:$key",status,en,fr)
        }
        if (baselineSaved && result.observedVin != null)
            mark("scope",FunctionalTestOutcome.PASSED,"Documented scope and VIN checked; not exhaustive.",
                "Sources documentées et VIN contrôlés ; couverture non exhaustive.")
        if (baselineSaved) mark("baseline",FunctionalTestOutcome.PASSED,"Initial report stored locally.","Rapport initial enregistré localement.")
        if (result.outcome in setOf("ACKNOWLEDGED","ACKNOWLEDGED_READBACK","ACKNOWLEDGED_PARTIAL"))
            mark("ack",FunctionalTestOutcome.PASSED,"Expected acknowledgments observed.","Acquittements attendus observés.")
        else if (result.attempted) mark("ack",FunctionalTestOutcome.FAILED,
            "Missing or uncertain acknowledgment; no retry.","Acquittement manquant ou incertain ; aucune répétition.")
        val allRead = result.target.clear && result.after.isNotEmpty() &&
            result.after.values.all { it["03"] != null && it["07"] != null }
        if (allRead) {
            mark("readback",FunctionalTestOutcome.PASSED,"Both modes observed on documented sources.",
                "Les deux modes relus sur les sources documentées.")
            val empty = result.after.values.all { it["03"].orEmpty().isEmpty() && it["07"].orEmpty().isEmpty() }
            mark("remaining",if (empty) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
                if (empty) "No confirmed or pending DTC observed on documented sources." else "DTCs remain.",
                if (empty) "Aucun défaut confirmé ou en attente observé sur les sources documentées." else "Des défauts subsistent.")
        }
        return state.copy(checks=checks,legacyResult=result,
            context=state.context?.copy(observedVin=result.observedVin),
            rawObdExchanges=result.observations.map { "${it.stage} > ${it.request} -> ${it.response ?: "?"}" })
    }

    fun clearChecks(): List<FunctionalTestCheck> = listOf(
        Triple("baseline", "Confirmed DTC baseline", "Défauts confirmés avant effacement"),
        Triple("ack", "Mode 04 acknowledgment", "Acquittement Mode 04"),
        Triple("readback", "Confirmed and pending readback", "Relecture défauts confirmés et en attente"),
        Triple("remaining", "Confirmed and pending DTCs absent", "Absence de défauts confirmés et en attente"),
        Triple("permanent", "Permanent DTC readback", "Relecture des défauts permanents")
    ).map { (id, en, fr) -> FunctionalTestCheck("protocol:04-$id", "protocol", en, fr,
        FunctionalTestOutcome.NOT_TESTED, "No verified evidence.", "Aucune preuve vérifiée.") }

    fun clearResults(state: FunctionalTestState,
        result: com.camarodiag.gen5.data.obd.ObdClearRecipeResult): FunctionalTestState {
        var rows = state.checks
        fun mark(id: String, status: FunctionalTestOutcome, en: String, fr: String) {
            rows = updated(rows, "protocol:04-$id", status, en, fr)
        }
        fun observed(id: String, records: List<String>?) {
            if (records != null) mark(id, FunctionalTestOutcome.PASSED,
                "Verified records: ${records.size}.", "Défauts relus : ${records.size}.")
        }
        observed("baseline", result.beforeDtcs["03"])
        if (result.acknowledged) mark("ack", FunctionalTestOutcome.PASSED,
            "Exact Mode 04 acknowledgment.", "Acquittement exact Mode 04.")
        else if (result.attempted) mark("ack", FunctionalTestOutcome.FAILED,
            "Refused or uncertain; no automatic retry.", "Refus ou état incertain ; aucune répétition automatique.")
        val confirmed = result.afterDtcs["03"]
        val pending = result.afterDtcs["07"]
        if (result.acknowledged && confirmed != null && pending != null) {
            mark("readback", FunctionalTestOutcome.PASSED,
                "Both modes positively reread.", "Les deux modes ont été relus positivement.")
            val empty = confirmed.isEmpty() && pending.isEmpty()
            mark("remaining", if (empty) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
                if (empty) "No confirmed or pending DTC observed on selected ECU." else "DTCs remain present.",
                if (empty) "Aucun défaut confirmé ou en attente sur le calculateur sélectionné." else "Des défauts subsistent.")
        }
        observed("permanent", result.afterDtcs["0A"])
        return state.copy(clearResult = result, checks = rows,
            context = state.context?.copy(observedVin = result.observedVin),
            rawObdExchanges = result.observations.map {
                "${it.stage} > ${it.requestHex} -> ${it.responseHex ?: "?"}"
            })
    }

    fun evapChecks(): List<FunctionalTestCheck> = listOf(
        FunctionalTestCheck("protocol:08-evap-ack", "protocol",
            "EVAP request acknowledgment", "Acquittement de la demande EVAP",
            FunctionalTestOutcome.NOT_TESTED, "No verified acknowledgment.", "Aucun acquittement vérifié."),
        FunctionalTestCheck("protocol:08-evap-completion", "protocol",
            "EVAP monitor completion", "Fin du moniteur EVAP",
            FunctionalTestOutcome.NOT_TESTED, "Separate monitor evidence required.", "Preuve distincte du moniteur requise.")
    )

    fun evapResults(state: FunctionalTestState,
        result: com.camarodiag.gen5.data.obd.ObdEvapResult): FunctionalTestState {
        val status = when (result.outcome) {
            "ACKNOWLEDGED" -> FunctionalTestOutcome.PASSED
            "REFUSED", "UNCERTAIN" -> FunctionalTestOutcome.FAILED
            else -> FunctionalTestOutcome.NOT_TESTED
        }
        val (en, fr) = when (result.outcome) {
            "ACKNOWLEDGED" -> "ECU accepted the request; monitor completion not verified." to
                "Demande acquittée ; fin du moniteur non vérifiée."
            "REFUSED" -> "ECU refused the test request." to "Demande refusée par le calculateur."
            "UNCERTAIN" -> "Transmission or response uncertain; do not retry automatically." to
                "Transmission ou réponse incertaine ; ne pas relancer automatiquement."
            else -> "Preconditions not verified; no test command attempted." to
                "Conditions non vérifiées ; aucune commande de test tentée."
        }
        return state.copy(evapResult = result,
            context = state.context?.copy(observedVin = result.observedVin),
            checks = updated(state.checks, "protocol:08-evap-ack", status, en, fr),
            rawObdExchanges = result.exchanges.map { "> ${it.requestHex} -> ${it.responseHex ?: "?"}" })
    }

    fun j1979Checks(): List<FunctionalTestCheck> = listOf(
        Triple("transport", "Negotiated diagnostic transport", "Transport diagnostique négocié"),
        Triple("vin", "Mode 09 VIN", "Mode 09 VIN"),
        Triple("info", "Mode 09 supported information types", "Types d’informations mode 09"),
        Triple("pids", "Mode 01 PID inventory", "Inventaire PID mode 01"),
        Triple("live", "Mode 01 measurements", "Mesures mode 01"),
        Triple("readiness", "Mode 01 readiness", "Moniteurs mode 01"),
        Triple("freeze", "Mode 02 freeze frame", "Trame figée mode 02"),
        Triple("monitor-inventory", "Mode 06 monitor inventory", "Inventaire moniteurs mode 06"),
        Triple("monitor", "Mode 06 monitor results", "Résultats moniteurs mode 06"),
        Triple("05", "Mode 05 oxygen sensor tests", "Tests sondes mode 05"),
        Triple("08-inventory", "Mode 08 supported control tests", "Tests de commande annoncés mode 08"),
        Triple("08", "Mode 08 system control (separate test)", "Commande système mode 08 (essai distinct)"),
        Triple("04", "Mode 04 clear DTCs (separate test)", "Effacement DTC mode 04 (essai distinct)")
    ).map { (id, en, fr) ->
        FunctionalTestCheck("protocol:$id", "protocol", en, fr, FunctionalTestOutcome.NOT_TESTED,
            "No verified response in this campaign.", "Aucune réponse vérifiée dans cette campagne.")
    }

    internal fun monitorEvidence(raw: String?): Pair<Boolean, Boolean> {
        val monitor = raw.orEmpty()
        val complete = monitor.isNotBlank() && "PARTIAL" !in monitor && "N/A" !in monitor
        val hasResults = monitor.lineSequence().any {
            (it.startsWith("MID=") || it.startsWith("TID=")) && " RAW=" in it
        }
        val emptyInventory = monitor == "DISCOVERED_MIDS=0" || monitor == "DISCOVERED_TIDS=0"
        return (complete && (emptyInventory || hasResults)) to (complete && hasResults)
    }

    /** Merge the generic read evidence with the scan's original trace exactly once.
     * The scan report also retains its full trace separately for export. */
    fun combinedJ1979Results(state: FunctionalTestState, report: com.camarodiag.gen5.data.obd.ObdScanReport,
        priorEvidence: List<String>): FunctionalTestState =
        appendRawObdExchanges(j1979Results(state, report).copy(rawObdExchanges = priorEvidence), report.rawLog)

    fun j1979Results(state: FunctionalTestState, report: com.camarodiag.gen5.data.obd.ObdScanReport): FunctionalTestState {
        var rows = state.checks
        fun mark(key: String, ok: Boolean) {
            if (ok) rows = updated(rows, "protocol:$key", FunctionalTestOutcome.PASSED,
                "Verified positive diagnostic response.", "Réponse diagnostique positive vérifiée.")
        }
        val expected = state.protocol?.expectedLegacyElmProtocol
        val actual = report.negotiatedElmProtocol
        if (expected != null && actual != expected) {
            rows = updated(rows, "protocol:transport", FunctionalTestOutcome.FAILED,
                "Selected legacy protocol not verified.", "Protocole legacy sélectionné non vérifié.")
            return state.copy(checks = rows, obdScan = report, rawObdExchanges = report.rawLog)
        }
        // The preliminary probe in Run All may have missed a responder
        // later corroborated by the full functional PID inventory.
        if (actual != null && actual in 6..9 && report.physicalCanResponder == null) {
            val previous = rows.filter { it.group == "obd_responder" &&
                it.outcome == FunctionalTestOutcome.PASSED && it.key.startsWith("obd_responder:") }
                .map { it.key.substringAfter(':') }
            rows = withStandardResponders(rows,previous + report.respondingEcuAddresses)
        }
        mark("transport", report.pidInventoryComplete != null && report.firstUnresolvedPid != 1 &&
            (actual?.let { it in 1..9 } == true || report.physicalCanResponder != null))
        mark("vin", VehicleVinMatcher.normalize(report.vin) != null)
        mark("info", report.vehicleInfoSupportComplete == true)
        if (report.pidInventoryComplete == true && report.firstUnresolvedPid == null) {
            rows = updated(rows, "protocol:pids", FunctionalTestOutcome.PASSED,
                if (report.pidAttributionIncomplete) "Verified advertised PID union; ECU attribution incomplete."
                else "Verified PID inventory.",
                if (report.pidAttributionIncomplete) "Union des PID annoncés vérifiée ; attribution ECU incomplète."
                else "Inventaire PID vérifié.")
        }
        // Positive communication is not proof of complete interpretation.
        // Preserve the transport result and expose coverage separately in its detail.
        if (report.liveData.isNotEmpty()) {
            val undecoded = report.mode01Reads.filter { read ->
                read.observations.any { it.eligibleForDecode && it.decodedValueCount == 0 }
            }.map { "0x%02X".format(java.util.Locale.ROOT, it.pid) }.distinct()
            val limits = report.liveData.count { it.temperatureAtEncodingLimit }
            val undecodedText = undecoded.joinToString(", ").ifBlank { "—" }
            rows = updated(rows, "protocol:live", FunctionalTestOutcome.PASSED,
                "Positive measurements received; full decoding not certified. " +
                    "PIDs with observations without decoded values: $undecodedText; temperature encoding limits: $limits.",
                "Mesures reçues ; décodage intégral non certifié. " +
                    "PID avec observations sans valeur décodée : $undecodedText ; températures aux limites du codage : $limits.")
        }
        mark("readiness", !report.readiness.isNullOrBlank())
        mark("freeze", report.freezeFrameDtc != null && report.freezeFrameSupportComplete == true &&
            report.freezeFrameReads.isNotEmpty() && report.freezeFrameReads.all { it.verifiedBytes != null })
        // A complete MID/TID inventory is independent of whether every
        // subsequent test result was acquired. Prefer structured evidence;
        // the text summary is only a compatibility fallback for older reports.
        val canMonitor = report.canMode06
        val legacyMonitor = report.legacyMode06
        val (inventoryProved, resultsProved) = when {
            canMonitor != null -> canMonitor.supportComplete to (canMonitor.complete &&
                canMonitor.supportedMids.isNotEmpty() &&
                canMonitor.reads.map { it.mid }.toSet() == canMonitor.supportedMids &&
                canMonitor.reads.all { it.anonymousRecords.isNotEmpty() || it.recordsByResponder.values.any { records -> records.isNotEmpty() } })
            legacyMonitor != null -> legacyMonitor.supportComplete to (legacyMonitor.complete &&
                legacyMonitor.supportedTids.isNotEmpty() &&
                legacyMonitor.reads.map { it.tid }.toSet() == legacyMonitor.supportedTids &&
                legacyMonitor.reads.all { it.positiveRecords.isNotEmpty() })
            else -> monitorEvidence(report.monitorTestRaw)
        }
        mark("monitor-inventory", inventoryProved)
        mark("monitor", resultsProved)
        mark("05", report.mode05?.let { it.complete && it.hasTestResults } == true)
        mark("08-inventory", report.mode08?.complete == true)
        // Keep the existing exported outcome enum compatible, but explain why
        // a result is absent instead of treating every absence as a failure.
        fun explainUntested(key: String, en: String, fr: String) {
            if (rows.any { it.key == "protocol:$key" && it.outcome == FunctionalTestOutcome.NOT_TESTED })
                rows = updated(rows, "protocol:$key", FunctionalTestOutcome.NOT_TESTED, en, fr)
        }
        if (report.vin == null)
            explainUntested("vin", "No complete, unambiguous VIN response; identity not verified.",
                "Aucune réponse VIN complète et non ambiguë ; identité non vérifiée.")
        if (report.freezeFrameDtc == null)
            explainUntested("freeze", "No nonzero freeze-frame DTC verified; freeze-frame data not acquired.",
                "Aucun DTC de trame figée non nul vérifié ; données de trame figée non acquises.")
        val advertisedMonitors = canMonitor?.supportedMids?.size ?: legacyMonitor?.supportedTids?.size
        val availableMonitors = canMonitor?.reads?.count {
            it.anonymousRecords.isNotEmpty() || it.recordsByResponder.values.any { records -> records.isNotEmpty() }
        } ?: legacyMonitor?.reads?.count { it.positiveRecords.isNotEmpty() }
        if (!inventoryProved && advertisedMonitors != null && advertisedMonitors > 0)
            explainUntested("monitor-inventory",
                "Partial monitor inventory: $advertisedMonitors advertised identifiers verified; remaining coverage unconfirmed.",
                "Inventaire partiel : $advertisedMonitors identifiants annoncés vérifiés ; couverture restante non confirmée.")
        if (!resultsProved && advertisedMonitors != null && advertisedMonitors > 0)
            explainUntested("monitor",
                "Partial monitor acquisition: $availableMonitors/$advertisedMonitors advertised identifiers returned records; full coverage unconfirmed.",
                "Acquisition partielle : $availableMonitors/$advertisedMonitors identifiants annoncés ont fourni des résultats ; couverture complète non confirmée.")
        else if (inventoryProved && !resultsProved)
            explainUntested("monitor", "Verified empty monitor inventory; no advertised result to read.",
                "Inventaire des moniteurs vide et vérifié ; aucun résultat annoncé à lire.")
        if (actual?.let { it in 6..9 } == true || report.physicalCanResponder != null)
            explainUntested("05", "Legacy oxygen sensor test service does not apply to ISO 15765-4 CAN; use Mode 06.",
                "Service historique des sondes non applicable au CAN ISO 15765-4 ; utiliser le mode 06.")
        if (report.mode08?.let { it.complete && it.supportedTests.isEmpty() } == true)
            explainUntested("08", "Verified empty control-test inventory; no advertised control action.",
                "Inventaire des commandes vide et vérifié ; aucune action de commande annoncée.")
        else explainUntested("08", "Separate operator-authorized control test; not run in this read-only campaign.",
            "Essai de commande distinct avec accord opérateur ; non exécuté dans cette campagne de lecture.")
        explainUntested("04", "Separate operator-authorized DTC clear; not run in this read-only campaign.",
            "Effacement DTC distinct avec accord opérateur ; non exécuté dans cette campagne de lecture.")
        val counts = mapOf(3 to report.confirmedDtcs.size, 7 to report.pendingDtcs.size, 10 to report.permanentDtcs.size)
            .mapValues { (mode, count) -> count.takeIf {
                mode !in report.unverifiedDtcModes
            } }
        rows = withDtcModeEvidence(rows, counts)
        // The summary must not hide individual advertised PID reads or decoder gaps.
        // No additional vehicle command is generated by this evidence projection.
        rows = withJ1979PidEvidence(rows, report)
        return withObservedIdentity(state.copy(checks = rows, obdScan = report, rawObdExchanges = report.rawLog), report.vin)
    }

    internal fun withJ1979PidEvidence(rows: List<FunctionalTestCheck>,
        report: com.camarodiag.gen5.data.obd.ObdScanReport): List<FunctionalTestCheck> {
        val retained = rows.filterNot { it.group == "j1979_pid" }
        val reads = report.mode01Reads.groupBy { it.pid }
        return retained + (report.supportedPids + reads.keys).sorted().flatMap { pid ->
            val hex = "%02X".format(java.util.Locale.ROOT, pid)
            val observations = reads[pid].orEmpty().flatMap { it.observations }
            val valid = observations.filter { it.eligibleForDecode }
            val expected = report.supportedPidsByResponder.filterValues { pid in it }.keys
            val observed = valid.mapNotNull { it.responder }.toSet()
            val missing = expected - observed
            val responded = valid.isNotEmpty() && missing.isEmpty()
            val fullyDecoded = responded && valid.all { it.decodedValueCount > 0 }
            val missingText = missing.sorted().joinToString(", ")
            val coverageEn = if(missing.isEmpty()) "" else " Missing advertised responders: $missingText."
            val coverageFr = if(missing.isEmpty()) "" else " Répondants annoncés manquants : $missingText."
            val attempts = reads[pid].orEmpty().sumOf { it.rawAttempts.size }
            val attemptsEn = if(attempts > 1) " Attempts: $attempts." else ""
            val attemptsFr = if(attempts > 1) " Tentatives : $attempts." else ""
            listOf(
                FunctionalTestCheck("j1979_pid:$hex:response", "j1979_pid",
                    "Mode 01 PID $hex — response", "Mode 01 PID $hex — réponse",
                    if (responded) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.NOT_TESTED,
                    (if (valid.isNotEmpty()) "Positive payloads: ${valid.size}." else "No verified positive payload in this campaign.") + coverageEn + attemptsEn,
                    (if (valid.isNotEmpty()) "Réponses positives : ${valid.size}." else "Aucune réponse positive vérifiée dans cette campagne.") + coverageFr + attemptsFr),
                FunctionalTestCheck("j1979_pid:$hex:decode", "j1979_pid",
                    "Mode 01 PID $hex — decoding", "Mode 01 PID $hex — décodage",
                    if (fullyDecoded) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.NOT_TESTED,
                    "Payloads with decoded values: ${valid.count { it.decodedValueCount > 0 }}/${valid.size}. Value validity not certified." + coverageEn,
                    "Réponses avec valeurs décodées : ${valid.count { it.decodedValueCount > 0 }}/${valid.size}. Validité physique non certifiée." + coverageFr)
            )
        }
    }

    fun withLegacyDiscovery(state: FunctionalTestState,
        discovery: com.camarodiag.gen5.data.obd.LegacySourceDiscovery): FunctionalTestState {
        val rows = state.checks.filterNot { it.group == "legacy_responder" }
        val observations = discovery.sources.map { source ->
            val outcome = when (source.status) {
                "PASSED" -> FunctionalTestOutcome.PASSED
                "FAILED" -> FunctionalTestOutcome.FAILED
                else -> FunctionalTestOutcome.NOT_TESTED
            }
            FunctionalTestCheck("legacy-responder:${source.source}","legacy_responder",
                "Legacy emissions source ${source.source}","Source antipollution legacy ${source.source}",
                outcome,
                when (outcome) {
                    FunctionalTestOutcome.PASSED -> "Verified PID 00 response; OEM identity and whole-vehicle coverage not established."
                    FunctionalTestOutcome.FAILED -> "Conflicting or invalid application records; source not verified."
                    FunctionalTestOutcome.NOT_TESTED -> "Negative response; PID 00 support not verified."
                },
                when (outcome) {
                    FunctionalTestOutcome.PASSED -> "Réponse PID 00 vérifiée ; identité constructeur et couverture globale non établies."
                    FunctionalTestOutcome.FAILED -> "Réponses contradictoires ou invalides ; source non vérifiée."
                    FunctionalTestOutcome.NOT_TESTED -> "Réponse négative ; support PID 00 non vérifié."
                })
        }
        val discoveryCheck = FunctionalTestCheck("legacy-responder:discovery","legacy_responder",
            "Legacy responder discovery","Découverte des répondants legacy",
            if (discovery.error != null) FunctionalTestOutcome.FAILED
            else if (discovery.verifiedSources.isNotEmpty()) FunctionalTestOutcome.PASSED
            else FunctionalTestOutcome.NOT_TESTED,
            "Observed sources only; no automatic engine selection.",
            "Sources observées uniquement ; aucune sélection automatique du moteur.")
        return appendRawObdExchanges(state.copy(legacyDiscovery=discovery,checks=rows+discoveryCheck+observations),
            listOf("> 0100 -> ${discovery.rawResponse}", "> ATDPN -> ${discovery.rawProtocolResponse}"))
    }

    /** Bound owner-only diagnostic evidence, without creating synthetic replies. */
    fun appendRawObdExchanges(state: FunctionalTestState, actual: List<String>): FunctionalTestState =
        state.copy(rawObdExchanges = (state.rawObdExchanges + actual.map { it.take(8192) }).take(128))

    /** A physical VIN read and matching the selected profile are separate evidence. */
    fun withObservedIdentity(state: FunctionalTestState, observedVin: String?): FunctionalTestState {
        val matcher = VehicleVinMatcher
        val context = state.context ?: return state
        // A later scan may not return a complete VIN even though the same physical
        // connection already supplied one through the independent service:vin read.
        // Null means "no new VIN observation", not "invalidate the prior observation".
        // A new non-null VIN still replaces it, so a contradictory responder is visible.
        val effectiveObservedVin = observedVin ?: context.observedVin
        val comparison = matcher.compare(context.selectedVin, effectiveObservedVin)
        val compatible = comparison?.matches == true && matcher.isCamaroCandidate(comparison.ecuVin)
        val rows = state.checks.filterNot {
            it.key == "service:vin-profile-match" || (!compatible && it.group == "ecu")
        }
        val match = comparison?.matches
        val identity = if (matcher.normalize(context.selectedVin) != null) listOf(
            FunctionalTestCheck(
                "service:vin-profile-match", "service",
                "Selected vehicle matches physical VIN", "Véhicule sélectionné conforme au VIN physique",
                when (match) {
                    true -> FunctionalTestOutcome.PASSED
                    false -> FunctionalTestOutcome.FAILED
                    null -> FunctionalTestOutcome.NOT_TESTED
                },
                when (match) {
                    true -> "Physical VIN matches the selected profile."
                    false -> "Physical VIN differs from the selected profile; OEM topology omitted."
                    null -> "Physical VIN not verified; OEM topology omitted."
                },
                when (match) {
                    true -> "Le VIN physique correspond au profil sélectionné."
                    false -> "VIN physique différent du profil sélectionné ; topologie constructeur omise."
                    null -> "VIN physique non vérifié ; topologie constructeur omise."
                }
            )
        ) else emptyList()
        return state.copy(context = context.copy(observedVin = comparison?.ecuVin), checks = rows + identity)
    }

    /** An OBD response ID is not proof of a particular OEM ECU. */
    fun withStandardResponders(rows: List<FunctionalTestCheck>, addresses: Collection<String>): List<FunctionalTestCheck> =
        rows.filterNot { it.group == "obd_responder" } + addresses.distinct().sorted().map { address ->
            FunctionalTestCheck("obd_responder:$address", "obd_responder",
                "Standard OBD responder $address", "Répondant OBD standard $address",
                FunctionalTestOutcome.PASSED,
                "Physical response to Mode 01 PID 00; OEM ECU identity not established.",
                "Réponse physique au mode 01 PID 00 ; identité constructeur du calculateur non établie.")
        }

    /** Reuse physical test evidence only for the current vehicle/connection, never a previous adapter. */
    fun currentResponders(state: FunctionalTestState, connectionGeneration: Long, selectedVin: String): List<String> {
        val context = state.context ?: return emptyList()
        if (state.running || state.finishedAtMillis == null || state.error != null ||
            context.connectionGeneration != connectionGeneration || context.selectedVin != selectedVin) return emptyList()
        return state.checks.asSequence()
            .filter { it.group == "obd_responder" && it.key.startsWith("obd_responder:") &&
                it.outcome == FunctionalTestOutcome.PASSED }
            .map { it.key.substringAfter(':') }
            .filter { it.isNotBlank() }
            .distinct().sorted().toList()
    }

    fun withDtcModeEvidence(rows: List<FunctionalTestCheck>, counts: Map<Int, Int?>): List<FunctionalTestCheck> =
        rows.filterNot { it.key.startsWith("service:dtc-mode:") } + counts.entries.sortedBy { it.key }.map { (mode, count) ->
            val hex = "%02X".format(java.util.Locale.ROOT, mode)
            FunctionalTestCheck("service:dtc-mode:$hex", "service",
                "OBD DTC mode $hex", "Mode DTC OBD $hex",
                if (count == null) FunctionalTestOutcome.NOT_TESTED else FunctionalTestOutcome.PASSED,
                if (count == null) "No valid positive response; support unconfirmed." else "Positive physical response: $count codes.",
                if (count == null) "Aucune réponse positive valide ; prise en charge non confirmée." else "Réponse physique positive : $count défauts.")
        }

    fun updated(
        rows: List<FunctionalTestCheck>, key: String, outcome: FunctionalTestOutcome,
        detailEn: String, detailFr: String
    ): List<FunctionalTestCheck> =
        rows.map { if (it.key == key) it.copy(outcome = outcome, detailEn = detailEn, detailFr = detailFr) else it }
}
