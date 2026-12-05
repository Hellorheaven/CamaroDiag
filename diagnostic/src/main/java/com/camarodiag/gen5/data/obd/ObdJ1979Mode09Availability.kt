package com.camarodiag.gen5.data.obd

import java.util.Collections
import java.util.Locale

/**
 * Strict SAE J1979 classic CAN Mode 09 InfoType availability decoder.
 * It accepts ISO-TP reassembled application payloads, never CAN fragments or
 * responses pooled from different ECUs. No Mode 09 support bit authorizes a write.
 * The parser is intentionally independent of native or J2534 device drivers.
 */
object ObdJ1979Mode09Availability {
    data class Observation(
        val requestHex: String,
        val responseHex: String?,
        val status: String
    )

    data class Page(
        val baseInfoType: Int,
        val supportedInfoTypes: List<Int>,
        val hasNextPage: Boolean,
        val requestHex: String,
        val responseHex: String
    )

    data class Replay(
        val status: String,
        val reason: String?,
        val pages: List<Page>,
        val supportedInfoTypes: List<Int>
    ) {
        val physicalVehicleVerified: Boolean get() = false
        val ecuIdentityVerified: Boolean get() = false
        val permitsProgramming: Boolean get() = false
    }

    private fun <T> snapshot(values: Collection<T>): List<T> =
        Collections.unmodifiableList(ArrayList(values))

    private fun toBytes(value: String?, count: Int): List<Int>? {
        if (value == null || value.length != count * 2 ||
            value.any { it !in '0'..'9' && it !in 'A'..'F' && it !in 'a'..'f' })
            return null
        return value.chunked(2).map { it.toInt(16) }
    }

    private fun canonicalHex(values: List<Int>): String =
        values.joinToString("") { "%02X".format(Locale.ROOT, it) }

    fun supportedRequest(requestHex: String): Boolean {
        val request = toBytes(requestHex, 2) ?: return false
        return request[0] == 9 && request[1] in 0..0xE0 && request[1] % 32 == 0
    }

    /** Returns null for a negative reply, wrong page, overflow or malformed frame. */
    fun decode(requestHex: String, responseHex: String?): Page? {
        val request = toBytes(requestHex, 2) ?: return null
        val response = toBytes(responseHex, 6) ?: return null
        val base = request[1]
        if (request[0] != 9 || base > 0xE0 || base % 32 != 0 ||
            response[0] != 0x49 || response[1] != base)
            return null

        val infoTypes = ArrayList<Int>(32)
        for (bit in 0..31) {
            if ((response[2 + bit / 8] and (0x80 ushr (bit % 8))) == 0)
                continue
            val info = base + bit + 1
            if (info > 255) return null
            infoTypes += info
        }
        val next = base < 0xE0 && base + 32 in infoTypes
        return Page(base, snapshot(infoTypes), next, canonicalHex(request),
            canonicalHex(response))
    }

    /**
     * Replays one ECU's chronological Mode 09 page observations. A missing
     * continuation remains PARTIAL, never an invented empty availability page.
     * Mixed/duplicate/out-of-order page evidence is INVALID.
     */
    fun replay(observations: List<Observation>): Replay {
        val rows = observations.filter { supportedRequest(it.requestHex) }
        if (rows.isEmpty()) return Replay("NOT_TESTED", null, emptyList(), emptyList())
        if (rows.size > 8) return Replay("INVALID", "PAGE_LIMIT", emptyList(), emptyList())
        val pages = ArrayList<Page>(8)
        val values = ArrayList<Int>(256)
        for ((index, row) in rows.withIndex()) {
            val expectedBase = index * 32
            val request = toBytes(row.requestHex, 2)
            if (request == null || request[1] != expectedBase ||
                index > 0 && !pages.last().hasNextPage)
                return Replay("INVALID", "PAGE_ORDER_OR_DUPLICATE", snapshot(pages), snapshot(values))
            if (row.status != "PASSED") {
                // Acquisition stops at the first unavailable page. Subsequent
                // support requests cannot belong to this uninterrupted chain.
                if (index != rows.lastIndex)
                    return Replay("INVALID", "PAGE_AFTER_FAILED_CONTINUATION",
                        snapshot(pages), snapshot(values))
                return Replay(if (pages.isEmpty()) "UNAVAILABLE" else "PARTIAL",
                    "NO_POSITIVE_ECU_RESPONSE", snapshot(pages), snapshot(values))
            }
            val page = decode(row.requestHex, row.responseHex)
                ?: return Replay("INVALID", "MALFORMED_OR_UNCORRELATED_PAGE",
                    snapshot(pages), snapshot(values))
            pages += page
            values.addAll(page.supportedInfoTypes)
        }
        return Replay(
            if (pages.last().hasNextPage) "PARTIAL" else "COMPLETE",
            if (pages.last().hasNextPage) "CONTINUATION_NOT_OBSERVED" else null,
            snapshot(pages), snapshot(values)
        )
    }
}
