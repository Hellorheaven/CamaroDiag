package com.camarodiag.gen5.ui

import java.net.Socket
import java.net.SocketTimeoutException

/**
 * End-to-end write-path rehearsal through the app's real loopback TCP server.
 * F200 is a fictional, per-instance RAM byte: never an OEM DID or vehicle command.
 */
internal object FirstWriteLoopbackBench {
    private data class Session(
        val simulator: OwnerObdSimulator,
        val socket: Socket,
        val captureId: String
    ) : AutoCloseable {
        private fun readPrompt(commandLabel: String): String {
            val response = StringBuilder()
            while (!response.endsWith(">")) {
                val next = socket.getInputStream().read()
                check(next >= 0) { "Simulator socket closed before prompt for $commandLabel" }
                check(response.length < 4096) { "Simulator response exceeded 4096 characters for $commandLabel" }
                response.append(next.toChar())
            }
            return response.toString().substringBefore(">")
                .split('\r').lastOrNull { it.isNotBlank() }?.trim()
                ?: error("Simulator returned an empty response for $commandLabel")
        }

        fun command(value: String): String {
            require(value.matches(Regex("[A-Z0-9]+"))) { "Invalid bench command token" }
            val output = socket.getOutputStream()
            output.write((value + "\r").toByteArray(Charsets.US_ASCII))
            output.flush()
            return readPrompt(value)
        }

        /** Reads a delayed response left pending after the caller's first timeout. */
        fun readDelayedResponse(): String {
            // The first 2 s timeout is the condition under test. Allow a fresh
            // bounded window for the already-dispatched server response to arrive.
            socket.soTimeout = 5_000
            return readPrompt("delayed response")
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

    private data class Attempt(
        val passed: Boolean,
        val detail: String,
        val evidence: String = ""
    )

    private fun attempt(block: () -> Attempt): Attempt = try {
        block()
    } catch (failure: Exception) {
        Attempt(false, "${failure.javaClass.simpleName}: ${failure.message ?: "no diagnostic message"}")
    }

    /**
     * Correlates one exact ASCII ELM command with its response intent and the
     * server's completed local stream write. This deliberately does not claim
     * that the TCP peer received or acknowledged the bytes.
     */
    internal fun hasCompletedResponse(
        evidence: String,
        commandHex: String,
        responseHexPrefix: String
    ): Boolean {
        val events = evidence.lineSequence().mapNotNull { line ->
            val columns = line.split('\t')
            if (columns.size != 5 || columns[0].toLongOrNull() == null) null
            else columns[3] to columns[4]
        }.toList()
        val request = events.indexOfLast { (direction, hex) ->
            direction == "RX_COMMAND" && hex == commandHex+"0D"
        }
        if (request < 0) return false
        val intent = (request + 1 until events.size).firstOrNull { index ->
            val (direction, hex) = events[index]
            direction == "TX_INTENT" && hex.startsWith(responseHexPrefix)
        } ?: return false
        return events.drop(intent + 1).takeWhile { it.first != "RX_COMMAND" && it.first != "TX_INTENT" }
            .any { it.first == "TX_STREAM_WRITTEN" }
    }

    private fun lifecycleAttempt(): Pair<Attempt, Attempt> {
        var write = Attempt(false, "write scenario did not complete")
        var restore = Attempt(false, "restore scenario was not reached")
        try {
            openSession().use { session ->
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val before = session.command("22F200")
                val writeAck = session.command("2EF20001")
                val afterWrite = session.command("22F200")
                write = Attempt(
                    false,
                    "write(before=$before, ack=$writeAck, readback=$afterWrite); capture not yet checked"
                )
                val writeEvidence = session.evidence()
                val writeCapture = writeEvidence.contains("SYNTHETIC_LOOPBACK_ONLY") &&
                    hasCompletedResponse(writeEvidence, "3245463230303031", "364546323030")
                write = Attempt(
                    before == "62F20000" && writeAck == "6EF200" &&
                        afterWrite == "62F20001" && writeCapture,
                    "write(before=$before, ack=$writeAck, readback=$afterWrite); " +
                        "requestResponseStreamCompleted=$writeCapture"
                )

                val restoreAck = session.command("2EF20000")
                val afterRestore = session.command("22F200")
                restore = Attempt(
                    false,
                    "restore(ack=$restoreAck, readback=$afterRestore); capture not yet checked"
                )
                val restoreEvidence = session.evidence()
                val restoreCapture = hasCompletedResponse(
                    restoreEvidence, "3245463230303030", "364546323030"
                )
                restore = Attempt(
                    restoreAck == "6EF200" && afterRestore == "62F20000" && restoreCapture,
                    "restore(ack=$restoreAck, readback=$afterRestore); " +
                        "requestResponseStreamCompleted=$restoreCapture"
                )
            }
        } catch (failure: Exception) {
            val diagnostic = "${failure.javaClass.simpleName}: ${failure.message ?: "no diagnostic message"}"
            if (write.detail == "write scenario did not complete") write = Attempt(false, diagnostic)
            else if (!write.passed) write = write.copy(detail = "${write.detail}; session error: $diagnostic")
            if (restore.detail == "restore scenario was not reached") restore = Attempt(false, diagnostic)
            else if (!restore.passed) restore = restore.copy(detail = "${restore.detail}; session error: $diagnostic")
        }
        return write to restore
    }

    private fun awaitState(
        simulator: OwnerObdSimulator,
        predicate: (OwnerObdSimulator.State) -> Boolean
    ) {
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
            val captureId = requireNotNull(simulator.state.value.captureId) {
                "Simulator did not allocate a capture identifier"
            }
            val connectedSocket = Socket("127.0.0.1", simulator.state.value.port)
            socket = connectedSocket
            connectedSocket.soTimeout = 2_000
            awaitState(simulator) { it.status == OwnerObdSimulator.Status.CONNECTED }
            val session = Session(simulator, connectedSocket, captureId)
            check(session.command("ATE0") == "OK") { "ATE0 setup was rejected" }
            check(session.command("ATS0") == "OK") { "ATS0 setup was rejected" }
            check(session.command("ATSP6") == "OK") { "ATSP6 setup was rejected" }
            check(session.command("ATSH7E0") == "OK") { "ATSH7E0 setup was rejected" }
            return session
        } catch (failure: Throwable) {
            runCatching { socket?.close() }
            simulator.stop(clear = true)
            throw failure
        }
    }

    private fun row(
        key: String,
        en: String,
        fr: String,
        attempt: Attempt,
        successEn: String,
        successFr: String
    ) = FunctionalTestCheck(
        key = "first-write-bench:$key",
        group = "first-write-bench",
        labelEn = en,
        labelFr = fr,
        outcome = if (attempt.passed) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
        detailEn = if (attempt.passed) "$successEn\nObserved: ${attempt.detail}" else
            "FAILED — ${attempt.detail}. Synthetic loopback only; no physical transport was used.",
        detailFr = if (attempt.passed) "$successFr\nObservé : ${attempt.detail}" else
            "ÉCHEC — ${attempt.detail}. Boucle locale fictive uniquement ; aucun transport physique n'a été utilisé."
    )

    fun run(): List<FunctionalTestCheck> {
        val lifecycle = lifecycleAttempt()

        val defaultDeny = attempt {
            openSession().use { session ->
                val denied = session.command("2EF20001")
                val unchanged = session.command("22F200")
                val evidence = session.evidence()
                val evidenceOk = evidence.contains("4C41425F57524954455F41444D495353494F4E3D66616C7365") &&
                    hasCompletedResponse(evidence, "3245463230303031", "374632453232") &&
                    hasCompletedResponse(evidence, "323246323030", "3632463230303030")
                Attempt(
                    denied == "7F2E22" && unchanged == "62F20000" && evidenceOk,
                    "response=$denied; readback=$unchanged; denialAndReadbackStreamsCompleted=$evidenceOk",
                    evidence
                )
            }
        }

        val failureIsolation = attempt {
            openSession().use { session ->
                session.configure(OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.NO_DATA))
                val noData = session.command("2EF20001")
                session.configure(OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.BUS_ERROR))
                val busError = session.command("2EF20001")
                session.configure(OwnerSimParameters(labWriteAdmission = true, fault = OwnerSimFault.UNABLE_TO_CONNECT))
                val unavailable = session.command("2EF20001")
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val unchanged = session.command("22F200")
                val evidence = session.evidence()
                val evidenceOk = evidence.contains("4E4F2044415441") &&
                    evidence.contains("425553204552524F52") &&
                    evidence.contains("554E41424C4520544F20434F4E4E454354") &&
                    hasCompletedResponse(evidence, "323246323030", "3632463230303030")
                Attempt(
                    noData == "NO DATA" && busError == "BUS ERROR" &&
                        unavailable == "UNABLE TO CONNECT" && unchanged == "62F20000" && evidenceOk,
                    "NO DATA=$noData; BUS ERROR=$busError; UNABLE TO CONNECT=$unavailable; " +
                        "readback=$unchanged; faultCaptureAndReadbackStreamCompleted=$evidenceOk",
                    evidence
                )
            }
        }

        val silentLink = attempt {
            openSession().use { session ->
                session.configure(OwnerSimParameters(
                    labWriteAdmission = true,
                    linkFault = OwnerSimLinkFault.SILENT
                ))
                val timeout = runCatching { session.command("2EF20001") }.exceptionOrNull()
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val unchanged = session.command("22F200")
                val evidence = session.evidence()
                val droppedCapture = evidence.contains("RX_DROPPED") &&
                    evidence.contains("DROPPED_REQUESTS=1")
                Attempt(
                    timeout is SocketTimeoutException && unchanged == "62F20000" && droppedCapture,
                    "timeout=${timeout?.javaClass?.simpleName ?: "none"}; readback=$unchanged; " +
                        "droppedRequestCapture=$droppedCapture",
                    evidence
                )
            }
        }

        val disconnectLink = attempt {
            openSession().use { session ->
                session.configure(OwnerSimParameters(
                    labWriteAdmission = true,
                    linkFault = OwnerSimLinkFault.DISCONNECT
                ))
                val failure = runCatching { session.command("2EF20001") }.exceptionOrNull()
                val evidence = session.evidence()
                val commandCaptured = evidence.contains("3245463230303031")
                val disconnectCaptured = evidence.contains("CLIENT_DISCONNECT_INJECTED") &&
                    evidence.contains("INJECTED_DISCONNECTS=1")
                // A disconnect is injected before fixture dispatch. Therefore no
                // positive UDS write acknowledgement may appear in the capture.
                val noWriteAck = !evidence.contains("364546323030")
                Attempt(
                    failure is IllegalStateException && commandCaptured &&
                        disconnectCaptured && noWriteAck,
                    "clientFailure=${failure?.javaClass?.simpleName ?: "none"}; " +
                        "commandCaptured=$commandCaptured; disconnectCaptured=$disconnectCaptured; " +
                        "writeAckAbsent=$noWriteAck",
                    evidence
                )
            }
        }

        val delayedWriteOutcome = attempt {
            openSession().use { session ->
                session.configure(OwnerSimParameters(
                    labWriteAdmission = true,
                    delayMs = 2_500
                ))
                val timeout = runCatching { session.command("2EF20001") }.exceptionOrNull()
                val delayedAck = if (timeout is SocketTimeoutException) {
                    runCatching { session.readDelayedResponse() }.getOrNull()
                } else null
                session.configure(OwnerSimParameters(labWriteAdmission = true))
                val readback = session.command("22F200")
                val evidence = session.evidence()
                val delayedAckCaptured = evidence.contains("TX_DELAY_MS") &&
                    evidence.contains("364546323030")
                val ackStreamWritten = hasCompletedResponse(
                    evidence, "3245463230303031", "364546323030"
                )
                Attempt(
                    timeout is SocketTimeoutException && delayedAck == "6EF200" &&
                        readback == "62F20001" && delayedAckCaptured && ackStreamWritten,
                    "clientTimeout=${timeout?.javaClass?.simpleName ?: "none"}; " +
                        "delayedAck=$delayedAck; readback=$readback; " +
                        "delayedAckCaptured=$delayedAckCaptured; ackStreamWritten=$ackStreamWritten",
                    evidence
                )
            }
        }

        val allowlist = attempt {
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
                val passed = listOf(unknownDid, unsupportedValue, functional, extended, unsupportedBus)
                    .all { it == "NO DATA" }
                Attempt(
                    passed,
                    "unknownDID=$unknownDid; unsupportedValue=$unsupportedValue; " +
                        "functional=$functional; extended=$extended; unsupportedBus=$unsupportedBus"
                )
            }
        }

        val volatileLifetime = attempt {
            openSession().use { session ->
                val value = session.command("22F200")
                Attempt(value == "62F20000", "freshInstanceReadback=$value")
            }
        }

        return listOf(
            row(
                "uds-write-readback",
                "Loopback UDS write and independent 0x22 readback",
                "Écriture UDS en boucle locale et relecture indépendante 0x22",
                lifecycle.first,
                "The app TCP loopback server processed 0x2E; a separate 0x22 read confirmed the volatile byte. TX/RX capture was checked.",
                "Le serveur TCP local a traité 0x2E ; une lecture 0x22 distincte a confirmé l'octet volatil. La capture TX/RX a été contrôlée."
            ),
            row(
                "explicit-restore",
                "Explicit restore and independent readback",
                "Restauration explicite et relecture indépendante",
                lifecycle.second,
                "The loopback session restored the initial byte through 0x2E and verified zero through 0x22.",
                "La session locale a restauré l'octet initial par 0x2E et vérifié zéro par 0x22."
            ),
            row(
                "default-deny",
                "Write admission is denied by default",
                "L'autorisation d'écriture est refusée par défaut",
                defaultDeny,
                "Without explicit lab admission, the server returned NRC 0x22 and retained the original value; the capture records the denied setting.",
                "Sans autorisation explicite du banc, le serveur a renvoyé NRC 0x22 et conservé la valeur initiale ; la capture enregistre ce refus."
            ),
            row(
                "failure-isolation",
                "Transport failures never mutate the scratch value",
                "Les erreurs de transport ne modifient jamais la valeur temporaire",
                failureIsolation,
                "Injected NO DATA, BUS ERROR and UNABLE TO CONNECT responses left the value unchanged; the capture includes all three faults.",
                "Les réponses injectées NO DATA, BUS ERROR et UNABLE TO CONNECT ont laissé la valeur inchangée ; la capture contient les trois erreurs."
            ),
            row(
                "silent-link",
                "A silent link timeout leaves the scratch value unchanged",
                "Une absence de réponse laisse la valeur temporaire inchangée",
                silentLink,
                "The client timed out after a deliberately dropped request; the same session then read the original byte and the capture recorded RX_DROPPED.",
                "Le client a expiré après une requête volontairement abandonnée ; la même session a relu l'octet initial et la capture indique RX_DROPPED."
            ),
            row(
                "disconnect-link",
                "A forced disconnect happens before write dispatch",
                "Une déconnexion forcée intervient avant le traitement de l'écriture",
                disconnectLink,
                "The server captured the write request and injected disconnect, with no positive UDS write acknowledgement in the capture.",
                "Le serveur a capturé la requête d'écriture puis injecté la déconnexion, sans accusé positif UDS d'écriture dans la capture."
            ),
            row(
                "late-ack-timeout",
                "A client timeout can occur after the write was already applied",
                "Le délai côté client peut survenir après l'application de l'écriture",
                delayedWriteOutcome,
                "The client timed out, then received the delayed positive acknowledgement; an independent read showed the new value. The timeout was ambiguous, not proof of failure.",
                "Le client a expiré, puis reçu l'accusé positif retardé ; une lecture indépendante a montré la nouvelle valeur. Le timeout était ambigu, pas une preuve d'échec."
            ),
            row(
                "write-allowlist",
                "Only the exact synthetic DID, values and CAN addressing are accepted",
                "Seuls le DID fictif, les valeurs et l'adressage CAN exacts sont acceptés",
                allowlist,
                "The loopback server refused unknown DIDs, other values, functional addressing, extended CAN and unsupported CAN rates.",
                "Le serveur local a refusé les DID inconnus, les autres valeurs, l'adressage fonctionnel, le CAN étendu et les débits non pris en charge."
            ),
            row(
                "volatile-lifetime",
                "Scratch value is isolated to one simulator instance",
                "La valeur temporaire est isolée à une instance du simulateur",
                volatileLifetime,
                "A fresh TCP simulator instance starts at zero; no non-volatile storage or vehicle transport is involved.",
                "Une nouvelle instance TCP repart à zéro ; aucun stockage non volatil ni transport véhicule n'intervient."
            )
        )
    }
}
