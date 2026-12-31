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
        val originalValue: Value,
        val writeCount: Int,
        val restorationAvailable: Boolean,
        val completed: Boolean,
        val audit: List<String>
    )

    class Session private constructor(private val original: Value) {
        private var value = original
        private var writes = 0
        private var appliedValue: Value? = null
        private var completed = false
        private val events = mutableListOf("SANDBOX_CREATED")

        @Synchronized
        fun snapshot(): Snapshot = Snapshot(
            value = value,
            originalValue = original,
            writeCount = writes,
            restorationAvailable = appliedValue != null && !completed,
            completed = completed,
            audit = events.toList()
        )

        /**
         * Exactly one forward transition per session. A second attempt is
         * refused even after restoration; create a fresh sandbox to rehearse
         * another run. Same-value requests remain a no-op.
         */
        @Synchronized
        fun apply(reviewedOriginal: Value, requested: Value): Outcome {
            if (completed || writes != 0 || value != original || reviewedOriginal != original) {
                events += "APPLY_REFUSED_SESSION_OR_PREIMAGE"
                return Outcome.REFUSED
            }
            if (requested == value) {
                events += "APPLY_NO_CHANGE"
                return Outcome.NO_CHANGE
            }
            value = requested
            appliedValue = requested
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

        /**
         * Restore can only return to the immutable value captured at session
         * creation. Callers cannot nominate a different "original" value.
         */
        @Synchronized
        fun restore(reviewedCurrent: Value): Outcome {
            val applied = appliedValue
            if (completed || applied == null || value != reviewedCurrent || value != applied) {
                events += "RESTORE_REFUSED_PREIMAGE_OR_STATE"
                return Outcome.REFUSED
            }
            value = original
            writes++
            events += "SYNTHETIC_RESTORE"
            val readback = value
            return if (readback == original) {
                completed = true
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
