package com.camarodiag.gen5.data.obd

/**
 * Deterministic, in-memory rehearsal of the first FlexFuel parameter write.
 *
 * This sandbox deliberately has no UdsClient, adapter, socket, CAN identifier,
 * DID, service, firmware access or dependency-injection seam. It cannot reach
 * a vehicle. Its synthetic boolean is not an OEM parameter and its results
 * must never be reported as ECU evidence.
 */
object FlexFuelWriteSandbox {
    enum class Value { DISABLED, ENABLED }
    enum class Outcome { APPLIED_AND_READ_BACK, RESTORED_AND_READ_BACK, NO_CHANGE, REFUSED }

    data class Snapshot(
        val value: Value,
        val writeCount: Int,
        val audit: List<String>
    )

    class Session private constructor(initial: Value) {
        private var value = initial
        private var writes = 0
        private val events = mutableListOf("SANDBOX_CREATED")

        @Synchronized
        fun snapshot(): Snapshot = Snapshot(value, writes, events.toList())

        /**
         * One in-memory state transition. The caller must supply the reviewed
         * pre-image; mismatches and same-value requests do not mutate state.
         */
        @Synchronized
        fun apply(reviewedOriginal: Value, requested: Value): Outcome {
            if (value != reviewedOriginal) {
                events += "APPLY_REFUSED_PREIMAGE_MISMATCH"
                return Outcome.REFUSED
            }
            if (requested == value) {
                events += "APPLY_NO_CHANGE"
                return Outcome.NO_CHANGE
            }
            value = requested
            writes++
            events += "SYNTHETIC_WRITE"
            val readback = value
            return if (readback == requested) {
                events += "APPLY_READBACK_MATCH"
                Outcome.APPLIED_AND_READ_BACK
            } else {
                events += "APPLY_READBACK_MISMATCH"
                Outcome.REFUSED
            }
        }

        /** Explicit restoration is a second, visible synthetic write. */
        @Synchronized
        fun restore(reviewedCurrent: Value, original: Value): Outcome {
            if (value != reviewedCurrent) {
                events += "RESTORE_REFUSED_PREIMAGE_MISMATCH"
                return Outcome.REFUSED
            }
            if (value == original) {
                events += "RESTORE_NO_CHANGE"
                return Outcome.NO_CHANGE
            }
            value = original
            writes++
            events += "SYNTHETIC_RESTORE"
            val readback = value
            return if (readback == original) {
                events += "RESTORE_READBACK_MATCH"
                Outcome.RESTORED_AND_READ_BACK
            } else {
                events += "RESTORE_READBACK_MISMATCH"
                Outcome.REFUSED
            }
        }

        companion object {
            fun create(initial: Value = Value.DISABLED): Session = Session(initial)
        }
    }
}
