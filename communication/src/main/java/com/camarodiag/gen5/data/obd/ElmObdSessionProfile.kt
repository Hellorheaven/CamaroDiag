package com.camarodiag.gen5.data.obd

/** Functional OBD baseline for a physical ELM session, never an ECU address guess. */
internal data class ElmObdSessionProfile(val protocol: Int) {
    init { require(protocol in 0..10) }

    /** Read-only CAN capture candidates; never use for TX authorization. */
    fun passiveMonitorProfiles(accepted: Set<Int>): Set<Int> =
        accepted + setOf(protocol).intersect(setOf(6, 7, 8, 9))

    /** Read-only addressed diagnostics may use the positively negotiated
     * classical CAN network even when an optional ATTP trial was rejected.
     * The diagnostic transport still verifies ATSP, ATDPN and ECU replies.
     * This is not authorization for raw transmission or active tests. */
    fun addressedReadProfiles(accepted: Set<Int>): Set<Int> =
        (accepted + protocol).intersect(setOf(6, 7, 8, 9))

    fun restoreCommands(): List<String> = buildList {
        // Unknown or non-CAN protocol: reset custom CAN headers/settings before
        // restoring automatic or the selected legacy protocol. Never send a
        // CAN functional header on that channel.
        if (protocol !in 6..9) add("ATD")
        add("ATSP" + protocol.toString(16).uppercase(java.util.Locale.ROOT))
        when (protocol) {
            6, 8 -> add("ATSH 7DF")
            7, 9 -> add("ATSH 18DB33F1")
        }
        addAll(listOf("ATE0", "ATL0", "ATH1", "ATS0"))
        if (protocol in 6..9) add("ATCAF1")
    }

    companion object {
        val AUTO = ElmObdSessionProfile(0)

        /** Only a definitive standalone unknown-command reply disables passive
         * monitor admission. Silence, timeout, STOPPED or bus errors do not. */
        fun monitorCommandExplicitlyRejected(raw: String, command: String): Boolean {
            val expected = command.trim().uppercase(java.util.Locale.ROOT)
            if (expected !in setOf("ATMA", "STM")) return false
            // A prompt is only meaningful at the end of this reply.
            // A second prompt or a trailing/repeated echo can indicate
            // residual output from a different adapter exchange.
            val reply = raw.trim().removeSuffix(">").trim()
            if ('>' in reply) return false
            val lines = reply.lineSequence().map { it.trim() }
                .filter { it.isNotEmpty() }.toList()
            return lines == listOf("?") ||
                (lines.size == 2 && lines[0].equals(expected, ignoreCase = true) &&
                    lines[1] == "?")
        }

        /** ATDPN returns one protocol number, optionally prefixed by A (auto). */
        fun parseProtocolNumber(raw: String): Int? {
            val lines = raw.lineSequence().map { it.trim().removeSuffix(">").trim().uppercase(java.util.Locale.ROOT) }
                .filter { it.isNotEmpty() && it != "ATDPN" }.toList()
            val token = lines.singleOrNull() ?: return null
            if (!token.matches(Regex("A?[0-9A]"))) return null
            return token.last().digitToInt(16).takeIf { it in 1..10 }
        }

        /** Do not freeze an automatically selected protocol without ECU evidence. */
        fun fromObservation(reported: Int?, positivePid00: Boolean): ElmObdSessionProfile =
            // Positive Mode 01/PID 00 is evidence of a functional vehicle
            // response on the adapter-selected protocol. Preserve the actual
            // observed ELM 1..A, including J1850, ISO9141, KWP and J1939.
            // No CAN header may be inferred for non-CAN protocols.
            if (positivePid00 && reported != null && reported in 1..10)
                ElmObdSessionProfile(reported) else AUTO
    }
}
