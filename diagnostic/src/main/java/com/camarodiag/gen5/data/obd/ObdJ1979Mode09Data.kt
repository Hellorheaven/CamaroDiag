package com.camarodiag.gen5.data.obd

import java.util.Collections
import java.util.Locale

/**
 * Strict transport-independent decoder of complete SAE J1979 CAN Mode 09
 * application responses 02/04/06/0A. No physical ECU identity, vehicle
 * qualification or write access is inferred from untrusted application bytes.
 */
object ObdJ1979Mode09Data {
    val canDataTypes: Set<Int> = setOf(2,4,6,10) + ObdJ1979ExtendedVehicleInfo.canExtendedTypes
    data class Record(
        val infoType: Int,
        val requestHex: String,
        val responseHex: String,
        val values: List<String>
    )

    private fun octets(hex: String, maximum: Int): List<Int>? {
        if (hex.isEmpty() || hex.length % 2 != 0 ||
            hex.length > maximum * 2 ||
            hex.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' })
            return null
        return hex.chunked(2).map { it.toInt(16) }
    }

    private fun canonical(bytes: List<Int>): String =
        bytes.joinToString("") { "%02X".format(Locale.ROOT, it) }

    private fun paddedAscii(bytes: List<Int>): String? {
        val count = bytes.indexOfLast { it != 0 } + 1
        if (count == 0 || bytes.take(count).any { it !in 32..126 })
            return null
        return bytes.take(count).map(Int::toChar).joinToString("")
    }

    private fun vinCharacter(c: Int): Boolean =
        c in 48..57 || (c in 65..90 && c !in listOf(73, 79, 81))

    /** Live admission is stricter than historical replay: a space-only
     * label conveys no identity. Keep full record counts and exact bytes. */
    fun decodeLive(requestHex:String,responseHex:String):Record? {
        val record=decode(requestHex,responseHex) ?: return null
        if(record.infoType !in canDataTypes)return null // Provisional offline layouts are not live-qualified.
        if(record.values.any { it.isBlank() }) return null
        if(record.infoType==10) {
            val raw=octets(record.responseHex,4095) ?: return null
            // The separator is at its defined offset; a hyphen inside an
            // acronym is not a second field boundary.
            if(raw.subList(3,7).none { it!=0 && it!=32 } ||
                raw.subList(8,23).none { it!=0 && it!=32 }) return null
        }
        return record
    }

    /** A terminal refusal is evidence of this request, not an identity value.
     * Historical positive-only decoding remains unchanged. */
    fun decodeRefusal(requestHex: String, responseHex: String): Record? {
        val request = octets(requestHex, 2) ?: return null
        val response = octets(responseHex, 3) ?: return null
        if (request.size != 2 || request[0] != 9 || request[1] !in canDataTypes ||
            response.size != 3 || response[0] != 0x7F || response[1] != 9 ||
            response[2] in setOf(0, 0x78)) return null
        return Record(request[1], canonical(request), canonical(response), emptyList())
    }

    /**
     * Evidence-based candidate projection of the public paired Ford capture.
     * Independent from the raw archive contract; not a normative/live decoder.
     * Fixed decimal strings preserve all unsigned 32-bit precision.
     */
    fun decodeType17Candidate(requestHex: String, responseHex: String): List<String>? {
        if (!requestHex.equals("0917",ignoreCase=true)) return null
        return decodeObfcmCandidate(requestHex,responseHex)
    }

    /** Candidate hybrid layout: named field order and aggregate sizes from
     * Au Group 2025, scale hypotheses from OBFCM literature. No live admission. */
    fun decodeObfcmCandidate(requestHex: String, responseHex: String): List<String>? {
        val record = decode(requestHex, responseHex) ?: return null
        val names = when(record.infoType) {
            0x17 -> listOf("recent_distance_km", "lifetime_distance_km", "recent_fuel_l", "lifetime_fuel_l")
            0x1A -> listOf("cd_engine_off_recent_distance_km", "cd_engine_off_lifetime_distance_km", "cd_engine_running_recent_distance_km", "cd_engine_running_lifetime_distance_km", "ci_recent_distance_km", "ci_lifetime_distance_km")
            0x1B -> listOf("cd_recent_fuel_l", "cd_lifetime_fuel_l", "ci_recent_fuel_l", "ci_lifetime_fuel_l")
            0x1C -> listOf("cd_engine_off_recent_grid_energy_kwh", "cd_engine_off_lifetime_grid_energy_kwh", "cd_engine_running_recent_grid_energy_kwh", "cd_engine_running_lifetime_grid_energy_kwh", "recent_grid_energy_into_battery_kwh", "lifetime_grid_energy_into_battery_kwh")
            else -> return null
        }
        val fields = names.mapIndexed { i, name ->
            val raw = record.responseHex.substring(6 + 8*i, 14 + 8*i).toLong(16)
            val scale = if (name.endsWith("_l")) 100 else 10
            val value = if (raw == 0xFFFFFFFFL) "UNAVAILABLE" else
                (raw / scale).toString() + "." + (raw % scale).toString().padStart(if (scale == 10) 1 else 2, '0')
            "$name=$value"
        }
        return Collections.unmodifiableList(listOf("layout_status=UNVERIFIED") + fields)
    }

    fun decode(requestHex: String, responseHex: String): Record? {
        val request = octets(requestHex, 2) ?: return null
        val response = octets(responseHex, 4095) ?: return null
        if (request.size != 2 || response.size < 3 ||
            request[0] != 9 || response[0] != 0x49 ||
            request[1] != response[1])
            return null
        val type = request[1]
        val count = response[2]
        val values = when (type) {
            2 -> {
                if (count != 1 || response.size != 20 ||
                    response.drop(3).any { !vinCharacter(it) })
                    return null
                listOf(response.drop(3).map(Int::toChar).joinToString(""))
            }
            4 -> {
                if (count !in 1..255 || response.size != 3 + count * 16)
                    return null
                (0 until count).map { index ->
                    paddedAscii(response.subList(3 + index * 16, 19 + index * 16))
                        ?: return null
                }
            }
            6 -> {
                if (count !in 1..255 || response.size != 3 + count * 4)
                    return null
                (0 until count).map { index ->
                    canonical(response.subList(3 + index * 4, 7 + index * 4))
                }
            }
            8, 11, 13, 15, 0x10, 0x11, 0x12, 0x14 -> {
                val record = ObdJ1979ExtendedVehicleInfo.can(type, response)
                    ?: return null
                if (record.counterCount == null) record.values
                else {
                    val general = record.generalDenominator ?: return null
                    val cycles = record.ignitionCycles ?: return null
                    listOf("general_denominator=$general", "ignition_cycles=$cycles") +
                        record.monitors.map { monitor ->
                            "${monitor.monitor}=${monitor.numerator}/${monitor.denominator}"
                        }
                }
            }
            // 2025 Au simulator table 4-13: 16 data bytes; a published
            // Ford capture shows count 01 and four 32-bit groups. Preserve
            // raw groups only: the universal field layout is not qualified.
            0x13, 0x15, 0x16, 0x18, 0x19 -> {
                // Known semantic identity, unknown wire layout. Preserve the
                // entire body, including the possible data-item count.
                val kind = when(type) {
                    0x13 -> "certification_test_group_or_engine_family"
                    0x15 -> "motorcycle_type_approval_category"
                    0x16 -> "ignition_counters_engine_run_idle_time"
                    0x18 -> "positive_kinetic_energy_engine_output_energy"
                    0x19 -> "propulsion_system_active_time"
                    else -> return null
                }
                listOf("layout_status=UNKNOWN", "semantic_type=$kind",
                    "raw_body_hex=${canonical(response.drop(2))}")
            }
            0x17 -> {
                if(count!=1||response.size!=19)return null
                listOf("layout_status=UNVERIFIED")+(0 until 4).map { index ->
                    "raw_word_${index+1}=${canonical(response.subList(3+4*index,7+4*index))}"
                }
            }
            // Au Group Rev B (2023), table 4-13: 24/16/24 data bytes.
            // Count=01 is a candidate envelope, not a normative assertion.
            0x1A, 0x1B, 0x1C -> {
                val words = if (type == 0x1B) 4 else 6
                if (count != 1 || response.size != 3 + 4 * words) return null
                listOf("layout_status=UNVERIFIED") + (0 until words).map { index ->
                    "raw_word_${index+1}=${canonical(response.subList(3+4*index,7+4*index))}"
                }
            }
            10 -> {
                if (count != 1 || response.size != 23 || response[7] != 45)
                    return null
                val acronym = paddedAscii(response.subList(3, 7)) ?: return null
                val description = paddedAscii(response.subList(8, 23)) ?: return null
                listOf("$acronym-$description")
            }
            else -> return null
        }
        return Record(type, canonical(request), canonical(response),
            Collections.unmodifiableList(ArrayList(values)))
    }
}
