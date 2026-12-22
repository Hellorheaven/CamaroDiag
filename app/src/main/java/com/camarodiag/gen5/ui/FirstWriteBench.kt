package com.camarodiag.gen5.ui

/**
 * Exercises the exact ELM/UDS fixture used by OwnerObdSimulator.
 * Every mutation is confined to the simulator's per-connection RAM scratch
 * DID F200; this is fictional lab data, not an OEM DID or vehicle command.
 */
internal object FirstWriteBench {
    fun run(): List<FunctionalTestCheck> {
        val ecu = OwnerElmFixture(
            diesel = false,
            bus = OwnerSimBus.AUTO,
            interfaceProfile = OwnerSimInterface.ELM327
        )
        fun command(value: String): String =
            ecu.exchange(value, OwnerSimParameters(labWriteAdmission = true)).substringBefore(">").split('\r').last { it.isNotBlank() }
        val setup = listOf("ATE0", "ATS0", "ATSP6", "ATSH7E0").map(::command)
        val setupOk = setup == listOf("OK", "OK", "OK", "OK")
        val before = command("22F200")
        val write = command("2EF20001")
        val afterWrite = command("22F200")
        val restore = command("2EF20000")
        val afterRestore = command("22F200")

        val unsupportedDid = command("2E123401")
        val unsupportedValue = command("2EF20002")
        val functionalAddressWrite = run {
            command("ATSH7DF")
            command("2EF20001")
        }
        val freshConnection = OwnerElmFixture(false, OwnerSimBus.AUTO, OwnerSimInterface.ELM327)
        freshConnection.exchange("ATE0")
        freshConnection.exchange("ATS0")
        freshConnection.exchange("ATSH7E0")
        val freshValue = freshConnection.exchange("22F200").substringBefore("\r")

        val applied = setupOk && before == "62F20000" &&
            write == "6EF200" && afterWrite == "62F20001"
        val restored = restore == "6EF200" && afterRestore == "62F20000"
        val volatileOnly = freshValue == "62F20000"
        val guarded = unsupportedDid == "NO DATA" && unsupportedValue == "NO DATA" &&
            functionalAddressWrite == "NO DATA"

        fun check(key: String, en: String, fr: String, passed: Boolean, detailEn: String, detailFr: String) =
            FunctionalTestCheck(
                key = "first-write-bench:$key",
                group = "first-write-bench",
                labelEn = en,
                labelFr = fr,
                outcome = if (passed) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
                detailEn = detailEn,
                detailFr = detailFr
            )

        return listOf(
            check(
                "uds-write-readback",
                "UDS 0x2E write and independent 0x22 readback",
                "Écriture UDS 0x2E et relecture indépendante 0x22",
                applied,
                "The simulator accepted only the fictional F200 scratch byte and returned the requested value on a separate read.",
                "Le simulateur a accepté uniquement l'octet fictif F200 et a renvoyé la valeur demandée lors d'une lecture distincte."
            ),
            check(
                "explicit-restore",
                "Explicit restore to initial volatile value",
                "Restauration explicite de la valeur volatile initiale",
                restored,
                "A second UDS write restored the captured initial byte; a separate read confirmed zero.",
                "Une seconde écriture UDS a restauré l'octet initial capturé ; une lecture distincte a confirmé zéro."
            ),
            check(
                "volatile-lifetime",
                "Scratch value is not persistent",
                "La valeur temporaire n'est pas persistante",
                volatileOnly,
                "A fresh simulator connection starts at zero; no non-volatile storage is used.",
                "Une nouvelle connexion au simulateur repart à zéro ; aucun stockage non volatil n'est utilisé."
            ),
            check(
                "write-allowlist",
                "Only the single synthetic DID and byte values are accepted",
                "Seuls le DID synthétique unique et les valeurs prévues sont acceptés",
                guarded,
                "Other DIDs, other byte values and functional addressing are refused.",
                "Les autres DID, les autres valeurs d'octet et l'adressage fonctionnel sont refusés."
            )
        )
    }
}
