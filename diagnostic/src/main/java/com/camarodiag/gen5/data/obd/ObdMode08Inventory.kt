package com.camarodiag.gen5.data.obd

import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Supported control tests only, not evidence of a successful actuation. */
data class ObdMode08Page(val base: Int, val command: String, val rawResponse: String,
    val positiveRecords: List<List<Int>>, val recordsByResponder: Map<String, List<Int>> = emptyMap())
data class ObdMode08Inventory(val supportedTests: Set<Int>, val complete: Boolean,
    val pages: List<ObdMode08Page>, val physicalResponder: String? = null,
    val supportedTestsByResponder: Map<String, Set<Int>> = emptyMap())

/** SAE J1979-DA OCT2011 Annex F, table F1. Documentary names, not TX permissions. */
object ObdMode08Definition {
    const val REFERENCE = "SAE-J1979DA-2011-F1"
    fun key(tid: Int): String? = when(tid) {
        1 -> "evap-leak-test-preparation"
        2 -> "diesel-particulate-filter-regeneration-request"
        else -> null
    }
    data class Reply(val outcome: String, val reason: String? = null)

    /** Payload from an already correlated, single ECU exchange only.
     * ACK does not prove execution, completion or a safe vehicle state.
     * Never initiates a request, authorizes a TID, or schedules a retry.
     */
    fun classify(tid: Int, legacy: Boolean, payload: ByteArray): Reply {
        val uncertain = Reply("UNCERTAIN", "INVALID_OR_INCOMPLETE_RESPONSE")
        if (key(tid) == null) return uncertain
        val b = payload.map { it.toInt() and 255 }
        if (b.size == 3 && b[0] == 0x7F && b[1] == 8 && b[2] !in setOf(0,0x78))
            return Reply("REFUSED", "NRC_%02X".format(Locale.ROOT,b[2]))
        if (b.size != (if (legacy) 7 else 2) || b[0] != 0x48 || b[1] != tid)
            return uncertain
        if (!legacy) return Reply("ACKNOWLEDGED")
        if (b.drop(3).any { it != 0 }) return uncertain
        return if (b[2] == 0) Reply("ACKNOWLEDGED")
            else Reply("REFUSED", "LEGACY_DATA_A_%02X".format(Locale.ROOT,b[2]))
    }
}

/** ISO 15031-5:2006 sections 6.8.2.1/2 and 7.8.2.1/2.
 * Only bitmap queries are generated, never a control test request. */
internal object ObdMode08Discovery {
    suspend fun discover(legacy: Boolean, physicalResponder: String? = null,
        budgetMs: Long = 20_000L,
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
        requireAddressed: Boolean = false,
        request: suspend (String, Long) -> String): ObdMode08Inventory {
        require(budgetMs > 0)
        val start = clockMs()
        val supported = linkedSetOf<Int>()
        val supportedBySource = linkedMapOf<String, MutableSet<Int>>()
        val pages = mutableListOf<ObdMode08Page>()
        var complete = false
        var addressedInventory: Boolean? = null
        var expectedResponders: Set<String>? = null
        for (base in 0..0xE0 step 32) {
            currentCoroutineContext().ensureActive()
            val command = "08%02X".format(Locale.ROOT, base) + if (legacy) "0000000000" else ""
            val remaining = budgetMs - (clockMs() - start)
            if (remaining <= 0) break
            val raw = request(command, minOf(2500L, remaining))
            currentCoroutineContext().ensureActive()
            val clean = raw.lineSequence().filterNot {
                it.trim().removeSuffix(">").filterNot(Char::isWhitespace)
                    .equals(command, ignoreCase = true)
            }.joinToString("\n")
            val offset = if (legacy) 3 else 2
            fun valid(record: List<Int>): Boolean =
                record.size == offset + 4 && record[0] == 0x48 && record[1] == base &&
                    (!legacy || record[2] == 0) && (base != 0xE0 || record.last() and 1 == 0)
            val headers = !legacy && ObdNumberedIdentityFrames.hasPhysicalHeaders(clean)
            val addressed = !legacy && (headers || physicalResponder != null)
            var pageComplete = false
            var admittedBySource = emptyMap<String, List<Int>>()
            val records = when {
                SafeObdRequestPolicy.hasDiagnosticAdapterFailure(raw) ||
                    (requireAddressed && !headers && physicalResponder == null) ||
                    addressedInventory?.let { it != addressed } == true -> emptyList()
                addressed -> {
                    val groups = if (headers)
                        ObdNumberedIdentityFrames.parsePhysicalByResponder(clean)?.mapValues { (_, rows) ->
                            rows?.map { it.bytes }
                        }
                    else mapOf(requireNotNull(physicalResponder) to ObdNumberedIdentityFrames.parseAll(clean))
                    if (groups == null ||
                        (physicalResponder != null && groups.keys != setOf(physicalResponder))) emptyList()
                    else {
                        val admitted = groups.mapNotNull { (source, rows) ->
                            if (expectedResponders != null && source !in expectedResponders.orEmpty())
                                return@mapNotNull null
                            val record = rows?.distinct()?.singleOrNull() ?: return@mapNotNull null
                            if (!valid(record)) return@mapNotNull null
                            source to record
                        }.toMap()
                        pageComplete = admitted.isNotEmpty() && admitted.keys == groups.keys &&
                            (expectedResponders == null || admitted.keys == expectedResponders)
                        expectedResponders = admitted.filterValues { it.last() and 1 != 0 }.keys
                        admittedBySource = admitted
                        admitted.values.toList()
                    }
                }
                else -> {
                    val messages = ObdNumberedIdentityFrames.parseAll(clean).orEmpty()
                    val admitted = messages.filter(::valid)
                    pageComplete = admitted.isNotEmpty() && admitted.size == messages.size
                    admitted
                }
            }
            pages += ObdMode08Page(base, command, raw, records, admittedBySource)
            if (records.isEmpty()) break
            for ((source, record) in admittedBySource) {
                val tests = supportedBySource.getOrPut(source) { linkedSetOf() }
                for (bit in 0 until 31) {
                    if (record[offset + bit / 8] and (1 shl (7 - bit % 8)) != 0)
                        tests += base + bit + 1
                }
            }
            addressedInventory = addressed
            for (record in records) for (bit in 0 until 31) {
                if (record[offset + bit / 8] and (1 shl (7 - bit % 8)) != 0)
                    supported += base + bit + 1
            }
            if (!pageComplete) break
            if (records.none { it.last() and 1 != 0 }) {
                complete = true
                break
            }
        }
        return ObdMode08Inventory(supported, complete, pages, physicalResponder,
            supportedBySource.mapValues { it.value.toSet() })
    }
}
