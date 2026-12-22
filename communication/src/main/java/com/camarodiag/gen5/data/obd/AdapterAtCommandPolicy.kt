package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * Public adapter-console entry point is limited to ELM/STN AT commands.
 * ECU payloads must use typed OBD/UDS/CAN operations with their own policy.
 */
object AdapterAtCommandPolicy {
    fun validate(command: String): String {
        val normalized = command.trim().uppercase(Locale.ROOT)
        require(normalized.length in 3..64) { "Adapter AT command must contain 3 to 64 characters." }
        require(normalized.startsWith("AT")) { "Only adapter AT commands are accepted here; ECU payloads require a typed diagnostic route." }
        require(normalized.all {
            it in 'A'..'Z' || it in '0'..'9' || it == ' ' || it == '@'
        }) { "Adapter AT command contains unsupported characters." }
        require(normalized.drop(2).any { it.isLetterOrDigit() }) {
            "Adapter AT command is incomplete."
        }
        return normalized
    }
}
