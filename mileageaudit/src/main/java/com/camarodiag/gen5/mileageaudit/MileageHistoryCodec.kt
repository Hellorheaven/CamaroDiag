package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.DiagnosticWireEvidence
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream

/**
 * Versioned, bounded local history. This is not an import format or physical
 * qualification: all derived VIN/counter/candidate fields are reconstructed
 * by MileageAuditEngine from the original application and wire observations.
 */
object MileageHistoryCodec {
    const val MAX_MILEAGE_PASSES = 12
    const val MAX_IDENTITY_PASSES = 6
    const val MAX_PASSES = MAX_MILEAGE_PASSES + MAX_IDENTITY_PASSES
    const val MAX_BYTES = 32 * 1024 * 1024
    private const val MAGIC = 0x434D4849 // CMHI
    private const val VERSION = 3

    private class LimitedOutput : ByteArrayOutputStream() {
        override fun write(b: Int) {
            require(count < MAX_BYTES) { "Mileage history exceeds local storage budget" }
            super.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            require(len >= 0 && len <= MAX_BYTES - count) { "Mileage history exceeds local storage budget" }
            super.write(b, off, len)
        }
    }

    private fun DataOutputStream.text(value: String?, max: Int) {
        if (value == null) { writeInt(-1); return }
        require(value.length <= max)
        writeInt(value.length)
        // Preserve the exact bounded wire prefix, including UTF-16 code units.
        value.forEach { writeChar(it.code) }
    }

    private fun DataInputStream.text(max: Int): String? {
        val n = readInt()
        if (n == -1) return null
        require(n in 0..max && n <= available() / 2)
        return String(CharArray(n) { readChar() })
    }

    private fun DataOutputStream.intOrNull(value: Int?) {
        writeBoolean(value != null)
        if (value != null) writeInt(value)
    }

    private fun DataInputStream.intOrNull(): Int? = if (readBoolean()) readInt() else null

    private fun DataOutputStream.longOrNull(value: Long?) {
        writeBoolean(value != null)
        if (value != null) writeLong(value)
    }

    private fun DataInputStream.longOrNull(): Long? = if (readBoolean()) readLong() else null

    private fun DataOutputStream.wire(value: DiagnosticWireEvidence?) {
        writeBoolean(value != null)
        if (value != null) {
            text(value.transport, 128)
            text(value.text, DiagnosticWireEvidence.MAX_CHARACTERS)
            writeInt(value.originalCharacters)
        }
    }

    private fun DataInputStream.wire(): DiagnosticWireEvidence? {
        if (!readBoolean()) return null
        return DiagnosticWireEvidence.restore(requireNotNull(text(128)),
            requireNotNull(text(DiagnosticWireEvidence.MAX_CHARACTERS)), readInt())
    }

    private fun requireVin(vin: String) {
        require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
    }

    private fun validateScope(vin: String, reports: List<MileageAuditEngine.Exploration>) {
        requireVin(vin)
        require(reports.size <= MAX_PASSES)
        require(reports.count { !it.plan.identityOnly }<=MAX_MILEAGE_PASSES)
        val identities=reports.filter { it.plan.identityOnly }
        require(identities.size<=MAX_IDENTITY_PASSES &&
            identities.map { it.plan.route }.distinct().size==identities.size)
        require(reports.all {
            it.plan.valid && it.plan.vin == vin &&
                (it.plan.vehicleContext==null || it.plan.vehicleContext.length in 1..128) && it.startedAtMs >= 0 &&
                it.attempts.size <= 1000 && it.context.size <= 128 &&
                it.attempts.all { row -> row.timestampMs >= 0 && row.did in it.plan.dids } &&
                it.context.all { row -> row.timestampMs >= 0 }
        })
        require(reports.map { it.startedAtMs to it.plan.route }.distinct().size == reports.size)
        require(reports.zipWithNext().all { (a,b) -> a.startedAtMs <= b.startedAtMs })
    }

    /** Preserve twelve measurement baselines, plus the latest identity-only
     * probe per route. Repeated VIN probes must not evict before-drive data. */
    private fun retain(reports:List<MileageAuditEngine.Exploration>):List<MileageAuditEngine.Exploration> {
        val unique=reports.distinctBy { it.startedAtMs to it.plan.route }.sortedBy { it.startedAtMs }
        val measurements=unique.filterNot { it.plan.identityOnly }.takeLast(MAX_MILEAGE_PASSES)
        val identities=unique.filter { it.plan.identityOnly }.groupBy { it.plan.route }
            .values.map { it.last() }
        return (measurements+identities).sortedBy { it.startedAtMs }
    }

    /** Prefer the first collection on matching pass identity. */
    fun merge(vin:String,first:List<MileageAuditEngine.Exploration>,
        second:List<MileageAuditEngine.Exploration>):List<MileageAuditEngine.Exploration> {
        validateScope(vin,first)
        validateScope(vin,second)
        return retain(first+second).also { validateScope(vin,it) }
    }

    fun append(vin: String, previous: List<MileageAuditEngine.Exploration>,
        report: MileageAuditEngine.Exploration): List<MileageAuditEngine.Exploration> {
        validateScope(vin, previous)
        validateScope(vin, listOf(report))
        return retain(listOf(report)+previous).also { validateScope(vin,it) }
    }

    fun encode(vin: String, reports: List<MileageAuditEngine.Exploration>): ByteArray {
        validateScope(vin, reports)
        val buffer = LimitedOutput()
        val checksum = CRC32()
        DataOutputStream(CheckedOutputStream(buffer, checksum)).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.text(vin, 17)
            out.writeInt(reports.size)
            for (report in reports) out.writePass(report)
            // This is an accidental-corruption check, not an authenticity
            // claim or a signature over the physical vehicle's response.
            out.writeLong(checksum.value)
        }
        return buffer.toByteArray()
    }

    private fun DataOutputStream.writePass(report: MileageAuditEngine.Exploration) {
        val p = report.plan
        text(p.route.name, 16)
        writeInt(p.dids.size)
        p.dids.forEach { writeInt(it) }
        writeDouble(p.displayedKm)
        text(p.notes, 256)
        writeLong(p.intervalMs)
        writeLong(p.budgetMs)
        writeLong(p.timeoutMs)
        writeBoolean(p.includeFaultHistory)
        writeBoolean(p.identityOnly)
        text(p.vehicleContext,128)
        writeLong(report.startedAtMs)
        writeBoolean(report.completed)
        text(report.stopReason, 256)
        writeInt(report.attempts.size)
        for (row in report.attempts) {
            writeLong(row.timestampMs)
            writeInt(row.did)
            writeInt(row.attempt)
            text(row.status.name, 64)
            text(row.rawHex, 8190)
            intOrNull(row.nrc)
            intOrNull(row.byteLength)
            longOrNull(row.unsignedBe)
            text(row.detail, 512)
            wire(row.wireEvidence)
        }
        writeInt(report.context.size)
        for (row in report.context) {
            writeLong(row.timestampMs)
            text(row.kind.name, 64)
            text(row.requestHex, 32)
            text(row.responseHex, 8190)
            text(row.status, 64)
            text(row.vin, 17)
            text(row.detail, 512)
            wire(row.wireEvidence)
        }
    }

    fun decode(vin: String, encoded: ByteArray): List<MileageAuditEngine.Exploration> {
        requireVin(vin)
        require(encoded.size in 8..MAX_BYTES)
        val bodySize = encoded.size - 8
        val expected = DataInputStream(ByteArrayInputStream(encoded, bodySize, 8)).use { it.readLong() }
        val actual = CRC32().apply { update(encoded, 0, bodySize) }.value
        require(actual == expected) { "Mileage history checksum mismatch" }
        return DataInputStream(ByteArrayInputStream(encoded, 0, bodySize)).use { input ->
            require(input.readInt() == MAGIC)
            val version=input.readInt()
            require(version in 1..VERSION)
            require(input.text(17) == vin)
            val reports = List(input.count(MAX_PASSES)) { input.readPass(vin,version) }
            require(input.available() == 0) { "Unexpected trailing history bytes" }
            validateScope(vin, reports)
            reports
        }
    }

    private fun DataInputStream.count(max: Int): Int = readInt().also { require(it in 0..max) }

    private fun DataInputStream.readPass(vin: String,version:Int): MileageAuditEngine.Exploration {
        val route = MileageAuditEngine.Route.valueOf(requireNotNull(text(16)))
        val dids = List(count(500)) { readInt() }
        val plan = MileageAuditEngine.ExplorePlan(vin, route, dids, readDouble(),
            requireNotNull(text(256)), readLong(), readLong(), readLong(), readBoolean(),
            if(version>=2)readBoolean()else false,
            if(version>=3)text(128)else null)
        require(plan.valid)
        val started = readLong()
        val completed = readBoolean()
        val reason = text(256)
        val attempts = List(count(1000)) {
            MileageAuditEngine.Attempt(readLong(), readInt(), readInt(),
                MileageAuditEngine.ReplyStatus.valueOf(requireNotNull(text(64))),
                text(8190), intOrNull(), intOrNull(), longOrNull(), text(512), wire())
        }
        val context = List(count(128)) {
            MileageAuditEngine.ContextObservation(readLong(),
                MileageAuditEngine.ContextKind.valueOf(requireNotNull(text(64))),
                requireNotNull(text(32)), text(8190), requireNotNull(text(64)),
                text(17), text(512), wire())
        }
        return MileageAuditEngine.Exploration(plan, started, attempts, completed, reason, context)
    }
}
