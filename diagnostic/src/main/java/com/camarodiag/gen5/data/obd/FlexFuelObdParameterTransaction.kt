package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.CancellationException

/**
 * One targeted FlexFuel parameter transaction, without a firmware download,
 * erase, memory write or automatic retry. A definition must originate from
 * an independently qualified exact ECU profile, never a BIN offset or tuner
 * editor identifier. No production definitions are installed by this engine.
 */
object FlexFuelObdParameterTransaction {
    enum class WriteService { GMLAN_ONE_BYTE, UDS_TWO_BYTES }

    /**
     * A future OEM-qualified default-session write contract. This is not a
     * generic security bypass: profiles that need session transition or
     * SecurityAccess must use a separately qualified implementation.
     * The identity decoder is part of the reviewed source profile, not a
     * value typed into the UI.
     */
    class DefaultSessionPhysicalRoute internal constructor(
        identityReadDids: Set<Int>,
        private val defaultSessionNoSecurityVerified: Boolean,
        private val identityReader: suspend (UdsClient) -> UdsEcuIdentity?
    ) {
        val identityReadDids: Set<Int> = java.util.Collections.unmodifiableSet(LinkedHashSet(identityReadDids))
        init {
            require(defaultSessionNoSecurityVerified)
            require(this.identityReadDids.size in 1..64 && this.identityReadDids.all { it in 0..0xFFFF })
        }
        suspend fun readIdentity(client: UdsClient): UdsEcuIdentity? = identityReader(client)
    }

    /**
     * Evidence required before a parameter can be considered for a first
     * physical write. These are explicit claims from an exact OEM/OS profile,
     * not values inferred from a BIN offset or tuner label.
     */
    data class FirstWriteQualification internal constructor(
        val noActuationOrPersistentSideEffectsVerified: Boolean,
        val reversibleWithVerifiedRestore: Boolean,
        val oemWriteMethodVerified: Boolean,
        val independentReadbackVerified: Boolean,
        val recoveryProcedureVerified: Boolean,
        val evidenceReference: String,
        /** Qualification is bound to one exact ECU identity and one exact parameter route. */
        val qualifiedIdentity: UdsEcuIdentity,
        val qualifiedEditorNumber: Int,
        val qualifiedReadDid: Int,
        val qualifiedWriteDid: Int,
        val qualifiedService: WriteService,
        val procedureRevision: String
    ) {
        fun isCompleteFor(definition: Definition): Boolean =
            noActuationOrPersistentSideEffectsVerified &&
            reversibleWithVerifiedRestore &&
            oemWriteMethodVerified &&
            independentReadbackVerified &&
            recoveryProcedureVerified &&
            evidenceReference.isNotBlank() &&
            evidenceReference == definition.evidenceReference &&
            procedureRevision.isNotBlank() &&
            definition.procedureRevision == procedureRevision &&
            qualifiedIdentity == definition.identity &&
            qualifiedEditorNumber == definition.editorNumber &&
            qualifiedReadDid == definition.readDid &&
            qualifiedWriteDid == definition.writeDid &&
            qualifiedService == definition.service
    }

    class Definition internal constructor(
        val editorNumber: Int,
        val identity: UdsEcuIdentity,
        val readDid: Int,
        val writeDid: Int,
        val service: WriteService,
        val byteCount: Int,
        permittedValues: List<ByteArray>,
        val evidenceReference: String,
        /** Exact revision of the OEM procedure bound to the first-write qualification. */
        val procedureRevision: String? = null,
        val physicalRoute: DefaultSessionPhysicalRoute? = null,
        val firstWriteQualification: FirstWriteQualification? = null
    ) {
        private val values = permittedValues.map { it.copyOf() }

        init {
            require(editorNumber in setOf(201, 20220, 330, 3145, 3146, 3147, 3148))
            require(firstWriteQualification == null ||
                FlexFuelObdParameterPlan.hasCanonicalIdentityToken(procedureRevision)) {
                "A qualified write definition must pin an exact procedure revision."
            }
            require(identity.controllerFamily in setOf("E39", "E39A"))
            require(identity.operatingSystemId?.matches(Regex("[0-9]{8}")) == true &&
                identity.operatingSystemId != "00000000")
            require(identity.vin?.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) == true)
            require(listOf(identity.hardwarePartNumber, identity.calibrationId,
                identity.calibrationVerificationNumber).all { value ->
                FlexFuelObdParameterPlan.hasCanonicalIdentityToken(value)
            }) { "ECU identity contains an empty, placeholder or non-canonical fingerprint token." }
            require(readDid in 0..0xFFFF)
            require(writeDid in (if (service == WriteService.GMLAN_ONE_BYTE) 0..0xFF else 0..0xFFFF))
            require(byteCount in 1..64 && values.size in 1..256 && values.all { it.size == byteCount })
            require(FlexFuelObdParameterPlan.hasCanonicalIdentityToken(evidenceReference)) {
                "A traceable, non-placeholder evidence reference is required."
            }
        }

        internal fun permits(value: ByteArray): Boolean =
            value.size == byteCount && values.any { it.contentEquals(value) }

        /** Exact requested value and service, not a general write permission. */
        fun matchesWritePdu(request: ByteArray, requested: ByteArray): Boolean {
            if (!permits(requested)) return false
            val header = when(service) {
                WriteService.GMLAN_ONE_BYTE -> byteArrayOf(0x3B,writeDid.toByte())
                WriteService.UDS_TWO_BYTES -> byteArrayOf(0x2E,(writeDid ushr 8).toByte(),writeDid.toByte())
            }
            return request.size == header.size+requested.size &&
                header.indices.all { request[it]==header[it] } &&
                requested.indices.all { request[header.size+it]==requested[it] }
        }
    }

    /**
     * Implementation must bind client, identity reads and authorization to
     * the same physical endpoint and hold its existing operation reservation
     * for the whole callback. It must not grant a raw diagnostic write route.
     */
    interface PhysicalSession {
        val client: UdsClient
        suspend fun <T> exclusive(block: suspend () -> T): T
        fun samePhysicalConnection(): Boolean
        fun authorizedOwnerAndStationary(): Boolean
        suspend fun readIdentity(): UdsEcuIdentity?
        /** Return true only after a recoverable, independently verified local backup. */
        suspend fun persistOriginal(definition: Definition, bytes: ByteArray): Boolean
    }

    enum class Outcome {
        REFUSED, READ_FAILED, ORIGINAL_CHANGED, NO_CHANGE, BACKUP_FAILED,
        WRITE_UNCONFIRMED, WRITE_OUTCOME_UNKNOWN, READBACK_UNCONFIRMED, READBACK_MISMATCH, REQUESTED_VALUE_OBSERVED
    }

    /** Distinguishes a first application from an operator-requested restoration in evidence. */
    enum class Operation { APPLY, RESTORE }

    /**
     * Cancellation after the write boundary is not evidence that the ECU did
     * not receive the command. Preserve coroutine cancellation while carrying
     * an explicit, non-success transaction result to the caller.
     */
    class WriteInterruptedException(
        val transactionResult: Result,
        cause: CancellationException
    ) : CancellationException("ECU write outcome is unknown; do not retry automatically.") {
        init { initCause(cause) }
    }

    data class Result(
        val outcome: Outcome,
        val writeAttempted: Boolean = false,
        val writeAcknowledged: Boolean = false,
        val originalBackupPersisted: Boolean = false,
        val readback: FlexFuelObdReadbackReview.Outcome? = null,
        val operation: Operation = Operation.APPLY
    ) {
        // A matched parameter is not a vehicle E85 validation.
        val parameterReadbackVerified get() = outcome == Outcome.REQUESTED_VALUE_OBSERVED
        val physicalFlexFuelActivationVerified get() = false
    }

    private fun sameEndpointIdentity(expected: UdsEcuIdentity, observed: UdsEcuIdentity?): Boolean =
        observed != null && expected.vin == observed.vin &&
            expected.controllerFamily == observed.controllerFamily &&
            expected.hardwarePartNumber == observed.hardwarePartNumber &&
            expected.operatingSystemId == observed.operatingSystemId &&
            expected.calibrationId == observed.calibrationId

    suspend fun execute(definition: Definition, reviewedOriginal: ByteArray, requested: ByteArray,
        approval: EcuWriteConsentFlow.Approval?, session: PhysicalSession): Result {
        if (approval == null || definition.firstWriteQualification?.isCompleteFor(definition) != true ||
            reviewedOriginal.size != definition.byteCount ||
            requested.size != definition.byteCount || !session.authorizedOwnerAndStationary())
            return Result(Outcome.REFUSED)
        val expected = reviewedOriginal.copyOf()
        val target = requested.copyOf()
        try {
            // The original value must be restorable through this exact
            // profile too. Never perform a forward write whose pre-image is
            // outside the same allowlist used by the explicit restore path.
            if (!definition.permits(expected) || !definition.permits(target))
                return Result(Outcome.REFUSED)
            // Consume the operator's separate YES exactly once, after the exact
            // profile/value checks but before acquiring the physical session or
            // performing the first ECU read. A reused approval can never start
            // a second transaction.
            if (!approval.claimForOperation()) return Result(Outcome.REFUSED)
            return session.exclusive {
                val client = session.client
                fun current() = session.samePhysicalConnection() && session.authorizedOwnerAndStationary() &&
                    session.client === client
                suspend fun identityMatches(): Boolean {
                    if (!current()) return false
                    return try {
                        session.readIdentity() == definition.identity && current()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                }
                if (!identityMatches()) return@exclusive Result(Outcome.REFUSED)

                val original = try {
                    client.readDataByIdentifier(definition.readDid)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return@exclusive Result(if (current()) Outcome.READ_FAILED else Outcome.REFUSED)
                }

                try {
                    // The initial parameter read can outlive a reconnect or ECU swap.
                    // Re-identify the endpoint before treating those bytes as the
                    // reviewed original or persisting them as a recovery backup.
                    if (!identityMatches()) return@exclusive Result(Outcome.REFUSED)
                    if (original.size != definition.byteCount)
                        return@exclusive Result(Outcome.READ_FAILED)
                    if (!original.contentEquals(expected))
                        return@exclusive Result(Outcome.ORIGINAL_CHANGED)
                    if (original.contentEquals(target))
                        return@exclusive Result(Outcome.NO_CHANGE)

                    val backup = original.copyOf()
                    val persisted = try {
                        session.persistOriginal(definition, backup)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    } finally {
                        backup.fill(0)
                    }
                    if (!persisted) return@exclusive Result(Outcome.BACKUP_FAILED)
                    if (!identityMatches())
                        return@exclusive Result(Outcome.REFUSED, originalBackupPersisted = true)

                    // Re-read after the potentially slow backup/identity operation.
                    val beforeWrite = try {
                        client.readDataByIdentifier(definition.readDid)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        return@exclusive Result(if (current()) Outcome.READ_FAILED else Outcome.REFUSED,
                            originalBackupPersisted = true)
                    }
                    try {
                        if (!current()) return@exclusive Result(Outcome.REFUSED, originalBackupPersisted = true)
                        if (!beforeWrite.contentEquals(original))
                            return@exclusive Result(Outcome.ORIGINAL_CHANGED, originalBackupPersisted = true)
                    } finally {
                        beforeWrite.fill(0)
                    }

                    // The value read itself can take time. Revalidate the ECU
                    // identity and the explicit warning + separate YES approval
                    // immediately before sending any write.
                    if (!identityMatches()) return@exclusive Result(Outcome.REFUSED, originalBackupPersisted = true)
                    val consentCurrent = runCatching {
                        EcuWriteConsentFlow.requireCurrentForTransmit(approval) { current() }
                    }.isSuccess
                    if (!consentCurrent) return@exclusive Result(Outcome.REFUSED, originalBackupPersisted = true)
                    var writeAcknowledged = false
                    try {
                        // Exactly one parameter write, no automatic retry or rollback.
                        val acknowledged = try {
                            when (definition.service) {
                                WriteService.GMLAN_ONE_BYTE -> client.writeGmlanDataByIdentifier(definition.writeDid, target)
                                WriteService.UDS_TWO_BYTES -> client.writeDataByIdentifier(definition.writeDid, target)
                            }
                            true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            false
                        }
                        writeAcknowledged = acknowledged
                        if (!current()) return@exclusive Result(Outcome.READBACK_UNCONFIRMED, true, acknowledged, true)
    
                        suspend fun readbackIdentityMatches(): Boolean =
                            current() && sameEndpointIdentity(definition.identity, session.readIdentity()) && current()
                        val observed = try {
                            // CVN may legitimately change. Check the endpoint on
                            // both sides of the read so a mid-read ECU change
                            // cannot be reported as a verified parameter value.
                            if (readbackIdentityMatches()) {
                                val value = client.readDataByIdentifier(definition.readDid)
                                try {
                                    if (readbackIdentityMatches()) value.copyOf() else null
                                } finally {
                                    value.fill(0)
                                }
                            } else null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                        val review = try {
                            FlexFuelObdReadbackReview.compare(original, target, observed, current())
                        } finally {
                            observed?.fill(0)
                        }
                        val outcome = when {
                            !acknowledged -> Outcome.WRITE_UNCONFIRMED
                            review.outcome == FlexFuelObdReadbackReview.Outcome.REQUESTED_VALUE_OBSERVED ->
                                Outcome.REQUESTED_VALUE_OBSERVED
                            review.outcome in setOf(FlexFuelObdReadbackReview.Outcome.ORIGINAL_VALUE_OBSERVED,
                                FlexFuelObdReadbackReview.Outcome.OTHER_VALUE_OBSERVED) -> Outcome.READBACK_MISMATCH
                            else -> Outcome.READBACK_UNCONFIRMED
                        }
                        Result(outcome, true, acknowledged, true, review.outcome)
                    } catch (cancelled: CancellationException) {
                        // The command may have reached the ECU even when the
                        // transport/coroutine reports cancellation. Never retry
                        // or report a clean cancellation as "not written".
                        throw WriteInterruptedException(
                            Result(Outcome.WRITE_OUTCOME_UNKNOWN, true, writeAcknowledged, true),
                            cancelled
                        )
                    }
                } finally {
                    original.fill(0)
                }
            }
        } finally {
            expected.fill(0)
            target.fill(0)
        }
    }

    /**
     * Explicit, separately approved restoration of a previously captured value.
     * This is not an automatic rollback: it re-runs the complete identity,
     * current-value, durable-backup, consent and readback checks as a new
     * transaction. The original value must be in the exact profile allow-list.
     */
    suspend fun restore(definition: Definition, reviewedCurrent: ByteArray, originalValue: ByteArray,
        approval: EcuWriteConsentFlow.Approval?, session: PhysicalSession): Result {
        if (!definition.permits(originalValue))
            return Result(Outcome.REFUSED, operation = Operation.RESTORE)
        return try {
            execute(definition, reviewedCurrent, originalValue, approval, session)
                .copy(operation = Operation.RESTORE)
        } catch (interrupted: WriteInterruptedException) {
            throw WriteInterruptedException(
                interrupted.transactionResult.copy(operation = Operation.RESTORE), interrupted
            )
        }
    }

    // Exact OEM CTS definitions are still absent. Neither this engine nor
    // a synthetic test profile is a production parameter catalog.
    val qualifiedEditorNumbers: Set<Int> = emptySet()
}
