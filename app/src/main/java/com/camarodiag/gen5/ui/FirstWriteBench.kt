package com.camarodiag.gen5.ui

/**
 * Runs a complete write-path rehearsal against the app's own ELM/UDS fixture.
 * F200 is a fictional, per-instance RAM byte: never an OEM DID or vehicle command.
 */
internal object FirstWriteBench {
    fun run(): List<FunctionalTestCheck> {
        fun fixture() = OwnerElmFixture(
            diesel = false,
            bus = OwnerSimBus.AUTO,
            interfaceProfile = OwnerSimInterface.ELM327
        )
        fun command(
            ecu: OwnerElmFixture,
            value: String,
            parameters: OwnerSimParameters = OwnerSimParameters(labWriteAdmission = true)
        ): String = ecu.exchange(value, parameters)
            .substringBefore(">")
            .split('\\r')
            .last { it.isNotBlank() }

        val ecu = fixture()
        val setup = listOf("ATE0", "ATS0", "ATSP6", "ATSH7E0").map { command(ecu, it) }
        val setupOk = setup == listOf("OK", "OK", "OK", "OK")
        val before = command(ecu, "22F200")
        val write = command(ecu, "2EF20001")
        val afterWrite = command(ecu, "22F200")
        val restore = command(ecu, "2EF20000")
        val afterRestore = command(ecu, "22F200")
        val applied = setupOk && before == "62F20000" &&
            write == "6EF200" && afterWrite == "62F20001"
        val restored = restore == "6EF200" && afterRestore == "62F20000"

        val guardedEcu = fixture()
        listOf("ATE0", "ATS0", "ATSP6", "ATSH7E0").forEach { command(guardedEcu, it) }
        val unsupportedDid = command(guardedEcu, "2E123401")
        val unsupportedValue = command(guardedEcu, "2EF20002")
        command(guardedEcu, "ATSH7DF")
        val functionalAddressWrite = command(guardedEcu, "2EF20001")
        command(guardedEcu, "ATSH7E0")
        command(guardedEcu, "ATSP7")
        command(guardedEcu, "ATSH18DA10F1")
        val extendedCanWrite = command(guardedEcu, "2EF20001")
        command(guardedEcu, "ATSP8")
        command(guardedEcu, "ATSH7E0")
        val unsupportedBusWrite = command(guardedEcu, "2EF20001")
        val guarded = unsupportedDid == "NO DATA" && unsupportedValue == "NO DATA" &&
            functionalAddressWrite == "NO DATA" && extendedCanWrite == "NO DATA" &&
            unsupportedBusWrite == "NO DATA"

        val deniedEcu = fixture()
        listOf("ATE0", "ATS0", "ATSP6", "ATSH7E0").forEach { command(deniedEcu, it) }
        val defaultDenied = command(
            deniedEcu, "2EF20001", OwnerSimParameters(labWriteAdmission = false)
        )
        val deniedReadback = command(deniedEcu, "22F200")
        val defaultDeny = defaultDenied == "7F2E22" && deniedReadback == "62F20000"

        val faultEcu = fixture()
        listOf("ATE0", "ATS0", "ATSP6", "ATSH7E0").forEach { command(faultEcu, it) }
        val noData = command(faultEcu, "2EF20001",
            OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.NO_DATA))
        val busError = command(faultEcu, "2EF20001",
            OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.BUS_ERROR))
        val unavailable = command(faultEcu, "2EF20001",
            OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.UNABLE_TO_CONNECT))
        val unchanged = command(faultEcu, "22F200")
        val failureSafe = noData == "NO DATA" && busError == "BUS ERROR" &&
            unavailable == "UNABLE TO CONNECT" && unchanged == "62F20000"

        val freshConnection = fixture()
        listOf("ATE0", "ATS0", "ATSP6", "ATSH7E0").forEach { command(freshConnection, it) }
        val freshValue = command(freshConnection, "22F200")
        val volatileOnly = freshValue == "62F20000"

        fun check(
            key: String, en: String, fr: String, passed: Boolean,
            detailEn: String, detailFr: String
        ) = FunctionalTestCheck(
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
                "The simulator accepted the fictional F200 scratch byte and a separate read returned the requested value.",
                "Le simulateur a accepté l'octet fictif F200 et une lecture distincte a renvoyé la valeur demandée."
            ),
            check(
                "explicit-restore",
                "Explicit restore to initial volatile value",
                "Restauration explicite de la valeur volatile initiale",
                restored,
                "A second UDS write restored the captured initial byte; a separate read confirmed zero.",
                "Une seconde écriture UDS a restauré l'octet initial ; une lecture distincte a confirmé zéro."
            ),
            check(
                "default-deny",
                "Write admission is denied by default",
                "L'autorisation d'écriture est refusée par défaut",
                defaultDeny,
                "Without the explicit lab-write admission flag, the simulator returned NRC 0x22 and the value remained unchanged.",
                "Sans indicateur explicite d'autorisation du banc, le simulateur a renvoyé NRC 0x22 et la valeur est restée inchangée."
            ),
            check(
                "failure-isolation",
                "Communication failures never mutate the scratch value",
                "Les erreurs de communication ne modifient jamais la valeur temporaire",
                failureSafe,
                "NO DATA, BUS ERROR and UNABLE TO CONNECT were injected; an independent read confirmed the original value.",
                "NO DATA, BUS ERROR et UNABLE TO CONNECT ont été injectés ; une lecture indépendante a confirmé la valeur initiale."
            ),
            check(
                "write-allowlist",
                "Only the exact synthetic DID, values and CAN addressing are accepted",
                "Seuls le DID fictif, les valeurs et l'adressage CAN exacts sont acceptés",
                guarded,
                "Unknown DIDs, other values, functional addressing and extended CAN are refused.",
                "Les DID inconnus, autres valeurs, l'adressage fonctionnel et le CAN étendu sont refusés."
            ),
            check(
                "volatile-lifetime",
                "Scratch value is not persistent",
                "La valeur temporaire n'est pas persistante",
                volatileOnly,
                "A fresh simulator instance starts at zero; no non-volatile storage is used.",
                "Une nouvelle instance du simulateur repart à zéro ; aucun stockage non volatil n'est utilisé."
            )
        )
    }
}
