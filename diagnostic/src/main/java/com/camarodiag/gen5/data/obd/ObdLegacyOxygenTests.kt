package com.camarodiag.gen5.data.obd

import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Raw SAE J1979 / ISO 15031-5:2006 service 05 evidence, not a measured
 * oxygen sensor value or proof that the on-board monitor completed. */
data class ObdMode05Read(
    val command: String,
    val rawResponse: String,
    val positiveRecords: List<List<Int>>
)

/** A Mode 05 TID/mask identifies an anonymous legacy response, not an
 * ECU address or a bank assignment. Retain the encoded octets exactly. */
data class ObdMode05Result(val tid: Int, val sensorMask: Int, val encodedData: List<Int>) {
    /** Historical Annex C scales, shared with the source-scoped legacy recipe.
     * Unknown TIDs retain their encoded data; numerical relations are not
     * an on-board monitor verdict. No ECU or bank attribution is inferred. */
    val decoded: ObdLegacyMonitorValues.Record? get() {
        if (tid !in 1..255 || sensorMask !in 1..255 || encodedData.any { it !in 0..255 }) return null
        val request = "05%02X%02X".format(Locale.ROOT,tid,sensorMask)
        val response = (listOf(0x45,tid,sensorMask) + encodedData)
            .joinToString("") { "%02X".format(Locale.ROOT,it) }
        return ObdLegacyMonitorValues.decode(request,response)
    }
}
data class ObdMode05SensorInventory(
    val sensorMask: Int,
    val advertisedTids: Set<Int>,
    val supportComplete: Boolean,
    val queriedTids: Set<Int>,
    val results: List<ObdMode05Result>,
    val incompleteResponseTids: Set<Int> = emptySet()
) {
    val unresolvedTids: Set<Int> get() = advertisedTids - results.map { it.tid }.toSet()
    val unqueriedTids: Set<Int> get() = advertisedTids - queriedTids
    val complete: Boolean get() = supportComplete && unresolvedTids.isEmpty() && incompleteResponseTids.isEmpty()
}

data class ObdMode05Report(
    val protocolNumber: Int,
    val complete: Boolean,
    val sensorMasks: Set<Int>,
    val reads: List<ObdMode05Read>,
    val presenceByPid: Map<Int, Set<Int>> = emptyMap(),
    val sensorInventories: List<ObdMode05SensorInventory> = emptyList()
) {
    val hasTestResults: Boolean get() = reads.any { read ->
        read.command.length == 6 && read.command.startsWith("05") &&
            read.command.substring(2, 4).toIntOrNull(16)?.let { it % 32 != 0 } == true &&
            read.positiveRecords.isNotEmpty()
    }
}

/** ELM legacy protocols 1..5 only. No guessed TIDs, no actuator commands.
 * Headerless functional replies are anonymous; a positive record is not
 * an attribution to a particular physical ECU. */
data class ObdLegacyMode06Read(val tid: Int, val rawResponse: String?,
    val positiveRecords: List<List<Int>>, val complete: Boolean) {
    val queried: Boolean get() = rawResponse != null
    val decoded: List<ObdLegacyMonitorValues.Record> get() =
        positiveRecords.mapNotNull { pdu ->
            ObdLegacyMonitorValues.decode("06%02X".format(Locale.ROOT,tid),
                pdu.joinToString("") { "%02X".format(Locale.ROOT,it) })
        }
}

data class ObdLegacyMode06Report(val supportedTids: Set<Int>, val supportComplete: Boolean,
    val pages: List<ObdLegacyMode06Read>, val reads: List<ObdLegacyMode06Read>,
    val summary: String?, val campaignDeadlineExpired: Boolean = false) {
    val complete: Boolean get() = !campaignDeadlineExpired && supportComplete && reads.all { it.complete }
    val unqueriedTids: Set<Int> get() = reads.filterNot { it.queried }.map { it.tid }.toSet()
}

internal object ObdLegacyOxygenTests {
    fun protocolNumber(raw: String): Int? {
        val tokens = raw.lineSequence()
            .map { it.trim().removeSuffix(">").trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it != "ATDPN" }.toList()
        val token = tokens.singleOrNull() ?: return null
        if (!token.matches(Regex("A?[1-9A]"))) return null
        return token.last().digitToInt(16)
    }

    private fun records(command: String, response: String): List<List<Int>>? {
        return ObdLegacyRecords.parse(command, response)
    }

    suspend fun scan(
        protocol: Int,
        request: suspend (String, Long) -> String,
        budgetMs: Long = 20_000L,
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
    ): ObdMode05Report {
        require(protocol in 1..5 && budgetMs > 0)
        val deadline = J1979ScanDeadline(budgetMs,clockMs)
        val reads = mutableListOf<ObdMode05Read>()
        val sensors = linkedSetOf<Int>()
        val presenceByPid = linkedMapOf<Int, Set<Int>>()
        val inventories = mutableListOf<ObdMode05SensorInventory>()
        var complete = true
        suspend fun read(command: String, valid: (List<Int>) -> Boolean): List<List<Int>> {
            currentCoroutineContext().ensureActive()
            val ticket = deadline.begin(1800L)
            if (ticket == null) {
                complete = false
                return emptyList()
            }
            val raw = request(command,ticket.timeoutMs)
            currentCoroutineContext().ensureActive()
            if (!deadline.finish(ticket)) {
                complete = false
                reads += ObdMode05Read(command,raw,emptyList())
                return emptyList()
            }
            val parsed = records(command, raw).orEmpty()
            val positive = parsed.filter(valid)
            if (positive.isEmpty() || positive.size != parsed.size) complete = false
            reads += ObdMode05Read(command, raw, positive)
            return positive
        }

        // Discover the standard oxygen sensor presence PIDs with legacy
        // headers disabled. Do not infer a sensor from a vehicle profile.
        val pids = read("0100") { it.size == 6 && it[0] == 0x41 && it[1] == 0 }
        for (pid in listOf(0x13, 0x1D)) {
            val bit = pid - 1
            if (pids.none { it[2 + bit / 8] and (1 shl (7 - bit % 8)) != 0 }) continue
            val locations = read("01%02X".format(Locale.ROOT, pid)) {
                it.size == 3 && it[0] == 0x41 && it[1] == pid
            }
            if (locations.isNotEmpty()) {
                val masks = linkedSetOf<Int>()
                for (record in locations) for (bitIndex in 0..7) {
                    val mask = 1 shl bitIndex
                    if (record[2] and mask != 0) masks += mask
                }
                presenceByPid[pid] = masks.toSet()
                sensors += masks
            }
        }
        for (sensor in sensors.sorted()) {
            val tids = linkedSetOf<Int>()
            val queried = linkedSetOf<Int>()
            val results = mutableListOf<ObdMode05Result>()
            val incompleteResponses = linkedSetOf<Int>()
            var supportComplete = false
            var supportMalformed = false
            for (base in 0..0xE0 step 32) {
                val pageCommand = "05%02X%02X".format(Locale.ROOT, base, sensor)
                val pages = read(pageCommand) {
                    it.size == 7 && it[0] == 0x45 && it[1] == base && it[2] == sensor &&
                        (base != 0xE0 || it.last() and 1 == 0)
                }
                if (pages.isEmpty()) break
                val rawPage = reads.lastOrNull()?.takeIf { it.command == pageCommand }
                val count = rawPage?.let { records(pageCommand,it.rawResponse)?.size } ?: 0
                val more = pages.any { it[6] and 1 != 0 }
                // Anonymous legacy responses cannot correlate multiple
                // responders across pages. Keep the first page as partial
                // observations; a mixed continuation is raw evidence only.
                val ambiguous = count > 1 && (base != 0 || more)
                if (count != pages.size || ambiguous) {
                    supportMalformed = true
                    complete = false
                }
                if (base != 0 && ambiguous) {
                    if (rawPage != null) reads[reads.lastIndex] = rawPage.copy(positiveRecords=emptyList())
                    break
                }
                for (page in pages) for (bit in 0 until 31) {
                    if (page[3 + bit / 8] and (1 shl (7 - bit % 8)) != 0)
                        tids += base + bit + 1
                }
                if (supportMalformed) break
                if (!more) {
                    supportComplete = true
                    break
                }
                if (base == 0xE0) complete = false
            }
            for (tid in tids.sorted()) {
                val before = reads.size
                val rows = read("05%02X%02X".format(Locale.ROOT, tid, sensor)) {
                    it.size == (if (tid in 1..4) 4 else 6) &&
                        it[0] == 0x45 && it[1] == tid && it[2] == sensor
                }
                if (reads.size > before) {
                    queried += tid
                    val read = reads.last()
                    if (rows.isEmpty() || records(read.command, read.rawResponse)?.size != rows.size)
                        incompleteResponses += tid
                } else {
                    // The deadline prevented dispatch. Remaining TIDs stay unqueried.
                    complete = false
                    break
                }
                results += rows.map { ObdMode05Result(tid, sensor, it.drop(3)) }
            }
            inventories += ObdMode05SensorInventory(sensor, tids.toSet(), supportComplete,
                queried.toSet(), results.toList(), incompleteResponses.toSet())
        }
        currentCoroutineContext().ensureActive()
        val result = ObdMode05Report(protocol, complete && inventories.all { it.complete }, sensors.toSet(),
            reads.toList(), presenceByPid.toMap(), inventories.toList())
        val withinBudget = deadline.checkComplete()
        return result.copy(complete = result.complete && withinBudget)
    }

    /** Legacy Mode 06 has TID, component/limit type and one limit per record.
     * It is not the CAN MID/TID/UASID record. Keep encoded words and do
     * not declare a component passed without monitor completion and OEM data. */
    suspend fun scanMode06(
        request: suspend (String, Long) -> String,
        budgetMs: Long = 20_000L,
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
    ): String? = scanMode06Evidence(request,budgetMs,clockMs).summary

    suspend fun scanMode06Evidence(
        request: suspend (String, Long) -> String,
        budgetMs: Long = 20_000L,
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
    ): ObdLegacyMode06Report {
        require(budgetMs > 0)
        val deadline = J1979ScanDeadline(budgetMs,clockMs)
        var partial = false
        var discovered = false
        var supportComplete = false
        val tids = linkedSetOf<Int>()
        val pages = mutableListOf<ObdLegacyMode06Read>()
        val reads = mutableListOf<ObdLegacyMode06Read>()
        suspend fun read(tid: Int, page: Boolean): ObdLegacyMode06Read {
            currentCoroutineContext().ensureActive()
            val ticket = deadline.begin(1800L) ?: return ObdLegacyMode06Read(tid,null,emptyList(),false)
            val command = "06%02X".format(Locale.ROOT, tid)
            val raw = request(command,ticket.timeoutMs)
            currentCoroutineContext().ensureActive()
            if (!deadline.finish(ticket)) return ObdLegacyMode06Read(tid,raw,emptyList(),false)
            val messages = records(command, raw).orEmpty()
            val matched = messages.filter {
                it.size == 7 && it[0] == 0x46 && it[1] == tid &&
                    (!page || it[2] == 0xFF && (tid != 0xE0 || it.last() and 1 == 0))
            }
            val ambiguous = page && messages.size > 1 &&
                (tid != 0 || matched.any { it.last() and 1 != 0 })
            val admitted = if (tid != 0 && ambiguous) emptyList() else matched
            return ObdLegacyMode06Read(tid,raw,admitted,
                admitted.isNotEmpty() && admitted.size == messages.size && !ambiguous)
        }
        for (base in 0..0xE0 step 32) {
            val page = read(base,true)
            pages += page
            if (page.positiveRecords.isEmpty()) {
                partial = true
                break
            }
            discovered = true
            if (!page.complete) partial = true
            for (pdu in page.positiveRecords) for (bit in 0 until 31) {
                if (pdu[3 + bit / 8] and (1 shl (7 - bit % 8)) != 0)
                    tids += base + bit + 1
            }
            if (!page.complete) break
            if (page.positiveRecords.none { it[6] and 1 != 0 }) {
                supportComplete = !partial
                break
            }
        }
        if (!discovered) return ObdLegacyMode06Report(emptySet(),false,pages.toList(),emptyList(),null,
            campaignDeadlineExpired = !deadline.checkComplete())
        val output = mutableListOf<String>()
        val requested = tids.sorted()
        var budgetExhausted = false
        for ((index, tid) in requested.withIndex()) {
            val row = if (budgetExhausted) ObdLegacyMode06Read(tid,null,emptyList(),false)
                else read(tid,false)
            reads += row
            if (!row.queried) {
                if (!budgetExhausted) output += "UNQUERIED_TIDS=" + requested.drop(index).joinToString(",") {
                    "%02X".format(Locale.ROOT, it)
                }
                partial = true
                budgetExhausted = true
                continue
            }
            if (!row.complete) partial = true
            if (row.positiveRecords.isEmpty()) output += "TID=%02X: N/A".format(Locale.ROOT, tid)
            for (record in row.decoded) {
                output += "TID=%02X CID=%02X LIMIT_TYPE=%s RAW=%04X LIMIT_RAW=%04X"
                    .format(Locale.ROOT, tid, record.componentId,
                        if (record.limitType == "MINIMUM") "MIN" else "MAX",
                        record.valueEncoded,record.limitEncoded)
            }
        }
        if (output.isEmpty()) output += "DISCOVERED_TIDS=0"
        if (partial || !supportComplete) output += "PARTIAL"
        currentCoroutineContext().ensureActive()
        val result = ObdLegacyMode06Report(tids.toSet(),supportComplete,pages.toList(),reads.toList(),
            output.joinToString("\n"))
        if (deadline.checkComplete()) return result
        val summary = result.summary?.let { if (it.endsWith("PARTIAL")) it else "$it\nPARTIAL" }
        return result.copy(summary = summary, campaignDeadlineExpired = true)
    }
}
