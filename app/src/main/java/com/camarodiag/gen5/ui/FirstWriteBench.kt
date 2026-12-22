package com.camarodiag.gen5.ui

import java.net.Socket

/**
 * End-to-end write-path rehearsal through the app's real loopback TCP server.
 * F200 is a fictional, per-instance RAM byte: never an OEM DID or vehicle command.
 */
internal object FirstWriteBench {
    private data class Session(
        val simulator: OwnerObdSimulator,
        val socket: Socket,
        val captureId: String
    ) : AutoCloseable {
        fun command(value: String): String {
            val bytes = (value + "\r").toByteArray(Charsets.US_ASCII)
            socket.getOutputStream().write(bytes)
            socket.getOutputStream().flush()
            val response = StringBuilder()
            while (!response.endsWith(">")) {
                val next = socket.getInputStream().read()
                check(next >= 0) { "Simulator socket closed before prompt for $value" }
                response.append(next.toChar())
            }
            return response.toString().substringBefore(">")
                .split('\r').last { it.isNotBlank() }
        }

        fun configure(parameters: OwnerSimParameters) {
            check(simulator.updateParameters(parameters) { true }) {
                "Simulator rejected local bench parameter update"
            }
        }

        fun evidence(): String =
            simulator.exportText(captureId) { true }
                ?: error("Simulator capture unavailable")

        override fun close() {
            runCatching { socket.close() }
            simulator.stop()
        }
    }

    private fun awaitState(simulator: OwnerObdSimulator, predicate: (OwnerObdSimulator.State) -> Boolean) {
        val deadline = System.nanoTime() + 3_000_000_000L
        while (System.nanoTime() < deadline) {
            if (predicate(simulator.state.value)) return
            Thread.sleep(10)
        }
        error("Loopback simulator state timeout: ${simulator.state.value.status}")
    }

    private fun openSession(): Session {
        val simulator = OwnerObdSimulator(0)
        var socket: Socket? = null
        check(simulator.start(false) { true }) { "Could not start isolated loopback simulator" }
        try {
            awaitState(simulator) { it.status == OwnerObdSimulator.Status.LISTENING }
            val captureId = requireNotNull(simulator.state.value.captureId)
            val connectedSocket = Socket("127.0.0.1", simulator.state.value.port)
            socket = connectedSocket
            connectedSocket.soTimeout = 2_000
            awaitState(simulator) { it.status == OwnerObdSimulator.Status.CONNECTED }
            val session = Session(simulator, connectedSocket, captureId)
            check(session.command("ATE0") == "OK")
            check(session.command("ATS0") == "OK")
            check(session.command("ATSP6") == "OK")
            check(session.command("ATSH7E0") == "OK")
            return session
        } catch (failure: Throwable) {
            runCatching { socket?.close() }
            simulator.stop(clear = true)
            throw failure
        }
    }

    private fun check(
        key: String, en: String, fr: String, passed: Boolean,
        detailEn: String, detailFr: String
    ) = FunctionalTestCheck(
        key = "first-write-bench:$key",
        group = "first-write-bench",
        labelEn = en,
        labelFr = fr,
        outcome = if (passed) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
        detailEn = if (passed) detailEn else
            "Expected loopback response or capture evidence was missing. The check did not pass; no physical transport was used.",
        detailFr = if (passed) detailFr else
            "Une réponse locale ou une preuve de capture attendue manque. Le contrôle échoue ; aucun transport physique n'a été utilisé."
    )

    fun run(): List<FunctionalTestCheck> {
        var applied = false
        var restored = false
        var happyEvidence = ""
        runCatching {
            openSession().use { session ->
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val before = session.command("22F200")
                val write = session.command("2EF20001")
                val afterWrite = session.command("22F200")
                val restore = session.command("2EF20000")
                val afterRestore = session.command("22F200")
                applied = before == "62F20000" && write == "6EF200" &&
                    afterWrite == "62F20001"
                restored = restore == "6EF200" && afterRestore == "62F20000"
                happyEvidence = session.evidence()
            }
        }

        var defaultDeny = false
        var deniedEvidence = ""
        runCatching {
            openSession().use { session ->
                val denied = session.command("2EF20001")
                val unchanged = session.command("22F200")
                defaultDeny = denied == "7F2E22" && unchanged == "62F20000"
                deniedEvidence = session.evidence()
            }
        }

        var failureSafe = false
        var faultEvidence = ""
        runCatching {
            openSession().use { session ->
                session.configure(OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.NO_DATA))
                val noData = session.command("2EF20001")
                session.configure(OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.BUS_ERROR))
                val busError = session.command("2EF20001")
                session.configure(OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.UNABLE_TO_CONNECT))
                val unavailable = session.command("2EF20001")
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val unchanged = session.command("22F200")
                failureSafe = noData == "NO DATA" && busError == "BUS ERROR" &&
                    unavailable == "UNABLE TO CONNECT" && unchanged == "62F20000"
                faultEvidence = session.evidence()
            }
        }

        var guarded = false
        runCatching {
            openSession().use { session ->
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val unknownDid = session.command("2E123401")
                val unsupportedValue = session.command("2EF20002")
                session.command("ATSH7DF")
                val functional = session.command("2EF20001")
                session.command("ATSH7E0")
                session.command("ATSP7")
                session.command("ATSH18DA10F1")
                val extended = session.command("2EF20001")
                session.command("ATSP8")
                session.command("ATSH7E0")
                val unsupportedBus = session.command("2EF20001")
                guarded = unknownDid == "NO DATA" && unsupportedValue == "NO DATA" &&
                    functional == "NO DATA" && extended == "NO DATA" && unsupportedBus == "NO DATA"
            }
        }

        var volatileOnly = false
        runCatching {
            openSession().use { session ->
                val value = session.command("22F200")
                volatileOnly = value == "62F20000"
            }
        }

        val evidenceComplete = happyEvidence.contains("SYNTHETIC_LOOPBACK_ONLY") &&
            happyEvidence.contains("RX_COMMAND") && happyEvidence.contains("TX_INTENT") &&
            happyEvidence.contains("3245463230303031") && happyEvidence.contains("3245463230303030")
        val evidenceDefaultDenied = deniedEvidence.contains("4C41425F57524954455F41444D495353494F4E3D66616C7365") &&
            deniedEvidence.contains("374632453232")
        val evidenceFaults = faultEvidence.contains("4E4F2044415441") &&
            faultEvidence.contains("425553204552524F52") &&
            faultEvidence.contains("554E41424C4520544F20434F4E4E454354")

        return listOf(
            check(
                "uds-write-readback",
                "Loopback UDS write and independent 0x22 readback",
                "Écriture UDS en boucle locale et relecture indépendante 0x22",
                applied && evidenceComplete,
                "The app's TCP loopback server processed 0x2E; a separate 0x22 read confirmed the volatile byte. TX/RX evidence was captured.",
                "Le serveur TCP local de l'application a traité 0x2E ; une lecture 0x22 distincte a confirmé l'octet volatil. Les échanges TX/RX ont été enregistrés."
            ),
            check(
                "explicit-restore",
                "Explicit restore and independent readback",
                "Restauration explicite et relecture indépendante",
                restored,
                "The loopback session restored the initial byte through 0x2E and verified zero through 0x22.",
                "La session locale a restauré l'octet initial par 0x2E et vérifié zéro par 0x22."
            ),
            check(
                "default-deny",
                "Write admission is denied by default",
                "L'autorisation d'écriture est refusée par défaut",
                defaultDeny && evidenceDefaultDenied,
                "Without explicit lab-write admission, the server returned NRC 0x22 and retained the original value; the capture records the denied setting.",
                "Sans autorisation explicite du banc, le serveur a renvoyé NRC 0x22 et conservé la valeur initiale ; la capture enregistre ce réglage refusé."
            ),
            check(
                "failure-isolation",
                "Transport failures never mutate the scratch value",
                "Les erreurs de transport ne modifient jamais la valeur temporaire",
                failureSafe && evidenceFaults,
                "NO DATA, BUS ERROR and UNABLE TO CONNECT were injected through the server; readback confirmed no mutation and the capture retained fault evidence.",
                "NO DATA, BUS ERROR et UNABLE TO CONNECT ont été injectés via le serveur ; la relecture confirme l'absence de modification et la capture conserve les preuves d'erreur."
            ),
            check(
                "write-allowlist",
                "Only the exact synthetic DID, values and CAN addressing are accepted",
                "Seuls le DID fictif, les valeurs et l'adressage CAN exacts sont acceptés",
                guarded,
                "The loopback server refused unknown DIDs, other values, functional addressing, extended CAN and unsupported CAN rates.",
                "Le serveur local a refusé les DID inconnus, les autres valeurs, l'adressage fonctionnel, le CAN étendu et les débits CAN non pris en charge."
            ),
            check(
                "volatile-lifetime",
                "Scratch value is isolated to one simulator instance",
                "La valeur temporaire est isolée à une instance du simulateur",
                volatileOnly,
                "A fresh TCP simulator instance starts at zero; no non-volatile storage or vehicle transport is involved.",
                "Une nouvelle instance TCP du simulateur repart à zéro ; aucun stockage non volatil ni transport véhicule n'intervient."
            )
        )
    }
}
