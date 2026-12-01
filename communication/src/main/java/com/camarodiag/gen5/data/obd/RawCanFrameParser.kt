package com.camarodiag.gen5.data.obd

/** A validated single Classical CAN data frame entered in the unified console. */
data class RawCanFrame(
    val canId: Long,
    val isExtended: Boolean,
    val data: ByteArray
)

/**
 * Parses console input in the form "7E0 02 01 0C" or
 * "18DAF110 03 22 F1 90". Whitespace and optional 0x prefixes are accepted.
 */
object RawCanFrameParser {
    fun parseReceivedFrames(adapterOutput: String): List<RawCanFrame> =
        adapterOutput.lineSequence()
            .mapNotNull(::parseAdapterFrameLine)
            .toList()

    /**
     * ELM raw-CAN output includes a DLC after the arbitration ID. ELM/STN
     * adapters may print that hexadecimal nibble as either "8" or "08".
     * Validate it and remove it: DLC is framing metadata, not ECU payload.
     * Lines such as SEARCHING, OK, NO DATA and the ELM prompt are ignored.
     */
    private fun parseAdapterFrameLine(line: String): RawCanFrame? {
        val tokens = line.trim().removeSuffix(">").trim()
            .split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size >= 2 && tokens[1].length in 1..2 &&
            tokens[1].all { it.digitToIntOrNull(16) != null }) {
            val dlc = tokens[1].toInt(16)
            if (dlc in 0..8) {
                val frame = when {
                    dlc == 0 && tokens.size == 2 ->
                        parse(tokens.first() + " 00")?.copy(data = byteArrayOf())
                    dlc > 0 && tokens.size >= 3 ->
                        parse(tokens.first() + " " + tokens.drop(2).joinToString(" "))
                    else -> null
                }
                if (frame != null && frame.data.size == dlc) return frame
            }
        }
        // Some ELM/STN adapters split a 29-bit CAN identifier into four
        // separate hexadecimal byte tokens. Recognize that documented
        // representation explicitly, and still require an exact DLC.
        if (tokens.size >= 5 && tokens.take(4).all {
                it.length == 2 && it.all { ch -> ch.digitToIntOrNull(16) != null }
            }) {
            val header = tokens.take(4).joinToString("")
            val dlcToken = tokens[4]
            if (dlcToken.length !in 1..2 || dlcToken.any { it.digitToIntOrNull(16) == null })
                return null
            val dlc = dlcToken.toInt(16)
            if (dlc !in 0..8 || tokens.size != 5 + dlc) return null
            if (dlc == 0) return parse("$header 00")?.copy(data = byteArrayOf())
            val frame = parse(header + " " + tokens.drop(5).joinToString(" ")) ?: return null
            return frame.takeIf { it.isExtended && it.data.size == dlc }
        }
        // Some real ELM clones acknowledge ATS1 but return compact ATH1 CAN
        // records without whitespace. Recover only a *single complete token*;
        // joining malformed spaced lines could fabricate plausible CAN RX.
        if (tokens.size != 1) return null
        val compact = tokens.single().uppercase(java.util.Locale.ROOT)
        if (compact.any { it !in "0123456789ABCDEF" }) return null
        for (idWidth in listOf(8, 3)) {
            if (compact.length <= idWidth) continue
            val idText = compact.take(idWidth)
            val canId = idText.toLongOrNull(16) ?: continue
            val extended = idWidth == 8
            if (canId > (if (extended) 0x1FFFFFFFL else 0x7FFL)) continue
            val remainder = compact.drop(idWidth)
            val dlcWidth = if (remainder.length % 2 == 0) 2 else 1
            if (remainder.length < dlcWidth) continue
            val dlc = remainder.take(dlcWidth).toIntOrNull(16) ?: continue
            if (dlc !in 0..8 || remainder.length != dlcWidth + dlc * 2) continue
            val data = remainder.drop(dlcWidth).chunked(2)
                .map { it.toInt(16).toByte() }.toByteArray()
            return RawCanFrame(canId, extended, data)
        }
        return null
    }

    fun parse(input: String): RawCanFrame? {
        val tokens = input.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size < 2) return null
        val idToken = tokens.first().removePrefix("0x").removePrefix("0X")
        if (idToken.length !in setOf(3, 8) || !idToken.all { it.digitToIntOrNull(16) != null }) return null
        val id = idToken.toLongOrNull(16) ?: return null
        val extended = idToken.length > 3
        if ((!extended && id > 0x7FFL) || (extended && id > 0x1FFFFFFFL)) return null
        val byteTokens = tokens.drop(1)
        if (byteTokens.size !in 1..8 || byteTokens.any {
            val token = it.removePrefix("0x").removePrefix("0X")
            token.length != 2 || !token.all { char -> char.digitToIntOrNull(16) != null }
        }) return null
        val bytes = byteTokens.map { it.removePrefix("0x").removePrefix("0X").toInt(16).toByte() }.toByteArray()
        return RawCanFrame(id, extended, bytes)
    }
}
