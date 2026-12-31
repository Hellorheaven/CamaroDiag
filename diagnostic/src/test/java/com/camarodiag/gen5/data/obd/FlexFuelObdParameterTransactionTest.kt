package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.runBlocking
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

/** Synthetic wire definitions only; never install in a vehicle profile. */
class FlexFuelObdParameterTransactionTest {
    private val vin = "2G1FA1E3XC0000001"
    private val identity = UdsEcuIdentity("E39", "HW-TEST", "12648907", "CAL-TEST", "AB12", vin)
    private fun bytes(vararg values: Int) = values.map { it.toByte() }.toByteArray()
    private fun approval() = EcuWriteConsentFlow.approval(
        EcuWriteConsentFlow.afterWarningOk(EcuWriteConsentFlow.Step.WARNING),
        confirmedYes = true, sameConnection = true
    )!!

    private fun policy(legacy: Map<Int, Int> = mapOf(0xA1 to 1),
        uds: Set<Int> = emptySet()) = UdsAccessPolicy.verified(
        vehicleVin = vin, identity = identity, expectedVin = vin,
        expectedCalId = "CAL-TEST", expectedCvn = "AB12",
        expectedControllerFamily = "E39", expectedHardwarePartNumber = "HW-TEST",
        expectedOperatingSystemId = "12648907", readDids = setOf(0x1234),
        writeDids = uds, allowedSessions = setOf(1), routineControlPermissions = emptyMap(),
        readableMemoryRegions = emptyList(), writableMemoryRegions = emptyList(),
        maxTransferBytes = 0, requireSecurityAccess = false,
        evidenceReference = "Synthetic fixture only", gmlanWriteLengths = legacy
    )

    private fun definition() = FlexFuelObdParameterTransaction.Definition(
        201, identity, 0x1234, 0xA1, FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
        1, listOf(bytes(0), bytes(1)), "Synthetic fixture only",
        procedureRevision = "synthetic-v1",
        firstWriteQualification = FlexFuelObdParameterTransaction.FirstWriteQualification(
            noActuationOrPersistentSideEffectsVerified = true,
            reversibleWithVerifiedRestore = true,
            oemWriteMethodVerified = true,
            independentReadbackVerified = true,
            recoveryProcedureVerified = true,
            evidenceReference = "Synthetic fixture only",
            qualifiedIdentity = identity,
            qualifiedEditorNumber = 201,
            qualifiedReadDid = 0x1234,
            qualifiedWriteDid = 0xA1,
            qualifiedService = FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
            procedureRevision = "synthetic-v1"
        )
    )

    private fun udsDefinition() = FlexFuelObdParameterTransaction.Definition(
        201, identity, 0x1234, 0x1234, FlexFuelObdParameterTransaction.WriteService.UDS_TWO_BYTES,
        1, listOf(bytes(0), bytes(1)), "Synthetic fixture only",
        procedureRevision = "synthetic-v1",
        firstWriteQualification = FlexFuelObdParameterTransaction.FirstWriteQualification(
            noActuationOrPersistentSideEffectsVerified = true,
            reversibleWithVerifiedRestore = true,
            oemWriteMethodVerified = true,
            independentReadbackVerified = true,
            recoveryProcedureVerified = true,
            evidenceReference = "Synthetic fixture only",
            qualifiedIdentity = identity,
            qualifiedEditorNumber = 201,
            qualifiedReadDid = 0x1234,
            qualifiedWriteDid = 0x1234,
            qualifiedService = FlexFuelObdParameterTransaction.WriteService.UDS_TWO_BYTES,
            procedureRevision = "synthetic-v1"
        )
    )

    private inner class Wire : UdsPayloadTransport {
        val requests = mutableListOf<List<Int>>()
        var value = 0
        var returnWrongAck = false
        var onWrite: () -> Unit = {}
        var onRead: () -> Unit = {}
        override suspend fun exchange(payload: ByteArray, timeoutMs: Long): ByteArray {
            val pdu = payload.map { it.toInt() and 0xFF }
            requests.add(pdu)
            return when {
                pdu == listOf(0x22, 0x12, 0x34) -> { onRead(); bytes(0x62, 0x12, 0x34, value) }
                pdu.size == 3 && pdu[0] == 0x3B && pdu[1] == 0xA1 -> {
                    value = pdu[2]
                    onWrite()
                    bytes(0x7B, if (returnWrongAck) 0xA2 else 0xA1)
                }
                pdu.size == 4 && pdu[0] == 0x2E && pdu[1] == 0x12 && pdu[2] == 0x34 -> {
                    value = pdu[3]
                    onWrite()
                    bytes(0x6E, 0x12, if (returnWrongAck) 0x35 else 0x34)
                }
                else -> error("Unexpected synthetic request")
            }
        }
        override suspend fun sendOnly(payload: ByteArray, timeoutMs: Long) =
            error("No unconfirmed writes allowed")
    }

    private inner class Session(val wire: Wire = Wire()) : FlexFuelObdParameterTransaction.PhysicalSession {
        override var client = UdsClient(wire, policy(uds=setOf(0x1234)))
        var onBackup: () -> Unit = {}
        var attached = true
        var owner = true
        var persist = true
        var identityNow = identity
        var identityFailure = false
        var backup: ByteArray? = null
        var locked = false
        override suspend fun <T> exclusive(block: suspend () -> T): T {
            check(!locked)
            locked = true
            return try { block() } finally { locked = false }
        }
        override fun samePhysicalConnection() = attached
        override fun authorizedOwnerAndStationary() = owner
        override suspend fun readIdentity(): UdsEcuIdentity? {
            check(locked)
            if (identityFailure) error("Synthetic identity failure")
            return identityNow
        }
        override suspend fun persistOriginal(definition: FlexFuelObdParameterTransaction.Definition,
            bytes: ByteArray): Boolean {
            check(locked)
            if (persist) backup = bytes.copyOf()
            onBackup()
            return persist
        }
    }

    @Test fun definitionRejectsNonCanonicalHardwareAndCalibrationIdentityTokens() {
        fun create(candidate: UdsEcuIdentity) =
            FlexFuelObdParameterTransaction.Definition(
                editorNumber = 201,
                identity = candidate,
                readDid = 0x1234,
                writeDid = 0xA1,
                service = FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
                byteCount = 1,
                permittedValues = listOf(bytes(0), bytes(1)),
                evidenceReference = "Synthetic fixture only"
            )

        val invalidIdentities = listOf(
            identity.copy(hardwarePartNumber = null),
            identity.copy(hardwarePartNumber = " "),
            identity.copy(hardwarePartNumber = " HW-TEST"),
            identity.copy(hardwarePartNumber = "HW-TEST "),
            identity.copy(controllerFamily = " e39"),
            identity.copy(controllerFamily = "e39"),
            identity.copy(operatingSystemId = " 12648907 "),
            identity.copy(operatingSystemId = "00000000"),
            identity.copy(vin = "2G1FA1E3XC000000"),
            identity.copy(calibrationId = null),
            identity.copy(calibrationId = " "),
            identity.copy(calibrationId = " CAL-TEST"),
            identity.copy(calibrationId = "CAL-TEST "),
            identity.copy(calibrationVerificationNumber = null),
            identity.copy(calibrationVerificationNumber = " "),
            identity.copy(calibrationVerificationNumber = " AB12"),
            identity.copy(calibrationVerificationNumber = "AB12 ")
        )

        invalidIdentities.forEach { candidate ->
            assertThrows(IllegalArgumentException::class.java) { create(candidate) }
        }
        assertNotNull(create(identity))
    }

    @Test fun qualificationCannotBeReusedAcrossAnotherEvidenceOrReadRoute() {
        val d = definition()
        val base = d.firstWriteQualification!!
        assertFalse(base.copy(evidenceReference = "Other evidence").isCompleteFor(d))
        assertFalse(base.copy(qualifiedReadDid = 0x1235).isCompleteFor(d))
        assertFalse(base.copy(qualifiedWriteDid = 0xA2).isCompleteFor(d))
        assertFalse(base.copy(qualifiedEditorNumber = 20220).isCompleteFor(d))
        assertFalse(base.copy(qualifiedIdentity = identity.copy(operatingSystemId = "12648908"))
            .isCompleteFor(d))
        assertFalse(base.copy(procedureRevision = "synthetic-v2").isCompleteFor(d))
        assertTrue(base.isCompleteFor(d))
    }

    @Test fun missingFirstWriteSafetyQualificationRefusesBeforeAnyEcuIo() = runBlocking {
        val session = Session()
        val qualified = definition()
        val unqualified = FlexFuelObdParameterTransaction.Definition(
            qualified.editorNumber, identity, qualified.readDid, qualified.writeDid,
            qualified.service, qualified.byteCount, listOf(bytes(0), bytes(1)),
            "Synthetic fixture without safety qualification"
        )
        val result = FlexFuelObdParameterTransaction.execute(
            unqualified, bytes(0), bytes(1), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertFalse(result.writeAttempted)
        assertTrue(session.wire.requests.isEmpty())
        assertNull(session.backup)
    }

    @Test fun incompleteFirstWriteQualificationRefusesBeforeAnyEcuIo() = runBlocking {
        val session = Session()
        val incomplete = FlexFuelObdParameterTransaction.FirstWriteQualification(
            noActuationOrPersistentSideEffectsVerified = true,
            reversibleWithVerifiedRestore = true,
            oemWriteMethodVerified = true,
            independentReadbackVerified = true,
            recoveryProcedureVerified = false,
            evidenceReference = "Synthetic incomplete evidence",
            qualifiedIdentity = identity,
            qualifiedEditorNumber = 201,
            qualifiedReadDid = 0x1234,
            qualifiedWriteDid = 0xA1,
            qualifiedService = FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
            procedureRevision = "synthetic-v1"
        )
        val definition = FlexFuelObdParameterTransaction.Definition(
            201, identity, 0x1234, 0xA1,
            FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
            1, listOf(bytes(0), bytes(1)), "Synthetic fixture",
            procedureRevision = "synthetic-v1",
            firstWriteQualification = incomplete
        )
        val result = FlexFuelObdParameterTransaction.execute(
            definition, bytes(0), bytes(1), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertFalse(result.writeAttempted)
        assertTrue(session.wire.requests.isEmpty())
    }

    @Test fun qualificationForAnotherParameterCannotAuthorizeThisWrite() = runBlocking {
        val session = Session()
        val qualified = definition()
        val wrongTargetQualification = FlexFuelObdParameterTransaction.FirstWriteQualification(
            noActuationOrPersistentSideEffectsVerified = true,
            reversibleWithVerifiedRestore = true,
            oemWriteMethodVerified = true,
            independentReadbackVerified = true,
            recoveryProcedureVerified = true,
            evidenceReference = "Synthetic evidence for a different parameter",
            qualifiedIdentity = identity,
            qualifiedEditorNumber = 20220,
            qualifiedReadDid = 0x1234,
            qualifiedWriteDid = 0xA2,
            qualifiedService = FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
            procedureRevision = "synthetic-v1"
        )
        val mismatched = FlexFuelObdParameterTransaction.Definition(
            201, identity, 0x1234, 0xA1,
            FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE,
            1, listOf(bytes(0), bytes(1)), "Synthetic fixture",
            procedureRevision = "synthetic-v1",
            firstWriteQualification = wrongTargetQualification
        )
        val result = FlexFuelObdParameterTransaction.execute(
            mismatched, bytes(0), bytes(1), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertFalse(result.writeAttempted)
        assertTrue(session.wire.requests.isEmpty())
    }

    @Test fun originalValueOutsideRestoreAllowlistRefusesBeforeAnyEcuIo() = runBlocking {
        val session = Session()
        session.wire.value = 2
        val result = FlexFuelObdParameterTransaction.execute(
            definition(), bytes(2), bytes(1), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertFalse(result.writeAttempted)
        assertFalse(result.originalBackupPersisted)
        assertTrue(session.wire.requests.isEmpty())
        assertNull(session.backup)
        assertEquals(2, session.wire.value)
    }

    @Test fun oneOperatorApprovalCannotBeReusedForASecondTransaction() = runBlocking {
        val session = Session()
        val singleUseApproval = approval()
        val first = FlexFuelObdParameterTransaction.execute(
            definition(), bytes(0), bytes(1), singleUseApproval, session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REQUESTED_VALUE_OBSERVED, first.outcome)
        val requestsAfterFirst = session.wire.requests.size
        val second = FlexFuelObdParameterTransaction.execute(
            definition(), bytes(1), bytes(0), singleUseApproval, session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, second.outcome)
        assertFalse(second.writeAttempted)
        assertEquals(requestsAfterFirst, session.wire.requests.size)
        assertEquals(1, session.wire.requests.count { it.firstOrNull() == 0x3B })
    }

    @Test fun sameValuePreflightReturnsNoChangeWithoutBackupOrWrite() = runBlocking {
        val session = Session()
        val result = FlexFuelObdParameterTransaction.execute(
            definition(), bytes(0), bytes(0), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.NO_CHANGE, result.outcome)
        assertFalse(result.writeAttempted)
        assertFalse(result.writeAcknowledged)
        assertFalse(result.originalBackupPersisted)
        assertTrue(session.wire.requests.none { it.firstOrNull() == 0x3B || it.firstOrNull() == 0x2E })
        assertEquals(listOf(listOf(0x22,0x12,0x34)), session.wire.requests)
        assertNull(session.backup)
        assertEquals(0, session.wire.value)
    }

    @Test fun targetedGmlanWriteRequiresBackupAndReadbackAndNeverFlashes() = runBlocking {
        val session = Session()
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), session)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REQUESTED_VALUE_OBSERVED, result.outcome)
        assertTrue(result.parameterReadbackVerified)
        assertFalse(result.physicalFlexFuelActivationVerified)
        assertArrayEquals(bytes(0), session.backup)
        assertEquals(listOf(listOf(0x22,0x12,0x34), listOf(0x22,0x12,0x34),
            listOf(0x3B,0xA1,1), listOf(0x22,0x12,0x34)), session.wire.requests)
        assertTrue(FlexFuelObdParameterTransaction.qualifiedEditorNumbers.isEmpty())
    }

    @Test fun restorationIsASeparateApprovedTransactionWithItsOwnBackupAndReadback() = runBlocking {
        val session = Session()
        val first = FlexFuelObdParameterTransaction.execute(
            definition(), bytes(0), bytes(1), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REQUESTED_VALUE_OBSERVED, first.outcome)
        assertEquals(1, session.wire.value)

        // Restoration is explicit and separately approved; it is not an
        // automatic rollback hidden inside the first transaction.
        val restored = FlexFuelObdParameterTransaction.restore(
            definition(), bytes(1), bytes(0), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REQUESTED_VALUE_OBSERVED, restored.outcome)
        assertEquals(FlexFuelObdParameterTransaction.Operation.RESTORE, restored.operation)
        assertTrue(restored.writeAttempted)
        assertTrue(restored.originalBackupPersisted)
        assertEquals(0, session.wire.value)
        assertArrayEquals(bytes(1), session.backup)
        assertEquals(2, session.wire.requests.count { it.firstOrNull() == 0x3B })
    }

    @Test fun interruptedRestorationKeepsRestoreLabelAndUnknownOutcome() = runBlocking {
        val session = Session()
        session.wire.value = 1
        session.wire.onWrite = { throw CancellationException("synthetic transport interruption") }
        val interrupted = try {
            FlexFuelObdParameterTransaction.restore(
                definition(), bytes(1), bytes(0), approval(), session
            )
            fail("Expected interrupted restoration")
            null
        } catch (failure: FlexFuelObdParameterTransaction.WriteInterruptedException) {
            failure
        }
        assertNotNull(interrupted)
        assertEquals(FlexFuelObdParameterTransaction.Operation.RESTORE,
            interrupted!!.transactionResult.operation)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.WRITE_OUTCOME_UNKNOWN,
            interrupted.transactionResult.outcome)
        assertEquals(1, session.wire.requests.count { it.firstOrNull() == 0x3B })
        assertEquals(0, session.wire.value)
    }

    @Test fun restorationRejectsValuesOutsideTheExactProfileAllowListBeforeAnyReadOrWrite() = runBlocking {
        val session = Session()
        val result = FlexFuelObdParameterTransaction.restore(
            definition(), bytes(1), bytes(2), approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertEquals(FlexFuelObdParameterTransaction.Operation.RESTORE, result.operation)
        assertFalse(result.writeAttempted)
        assertTrue(session.wire.requests.isEmpty())
        assertNull(session.backup)
    }

    @Test fun cancellationAfterWriteBoundaryPreservesUnknownOutcomeAndNeverRetries() = runBlocking {
        val duringWrite = Session()
        duringWrite.wire.onWrite = { throw CancellationException("transport cancelled after ECU accepted bytes") }
        val writeFailure = try {
            FlexFuelObdParameterTransaction.execute(
                definition(), bytes(0), bytes(1), approval(), duringWrite
            )
            fail("Expected write interruption")
            null
        } catch (cancelled: FlexFuelObdParameterTransaction.WriteInterruptedException) {
            cancelled
        }
        assertNotNull(writeFailure)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.WRITE_OUTCOME_UNKNOWN,
            writeFailure!!.transactionResult.outcome)
        assertTrue(writeFailure.transactionResult.writeAttempted)
        assertFalse(writeFailure.transactionResult.writeAcknowledged)
        assertTrue(writeFailure.transactionResult.originalBackupPersisted)
        assertEquals(1, duringWrite.wire.value)
        assertEquals(1, duringWrite.wire.requests.count { it.firstOrNull() == 0x3B })

        val duringReadback = Session()
        duringReadback.wire.onRead = {
            if (duringReadback.wire.requests.size == 4)
                throw CancellationException("readback cancelled")
        }
        val readFailure = try {
            FlexFuelObdParameterTransaction.execute(
                definition(), bytes(0), bytes(1), approval(), duringReadback
            )
            fail("Expected readback interruption")
            null
        } catch (cancelled: FlexFuelObdParameterTransaction.WriteInterruptedException) {
            cancelled
        }
        assertNotNull(readFailure)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.WRITE_OUTCOME_UNKNOWN,
            readFailure!!.transactionResult.outcome)
        assertTrue(readFailure.transactionResult.writeAttempted)
        assertTrue(readFailure.transactionResult.writeAcknowledged)
        assertEquals(1, duringReadback.wire.value)
        assertEquals(1, duringReadback.wire.requests.count { it.firstOrNull() == 0x3B })
    }

    @Test fun transactionDoesNotWipeOrMutateCallerOwnedParameterBuffers() = runBlocking {
        val reviewedOriginal = bytes(0)
        val requested = bytes(1)
        val session = Session()
        val result = FlexFuelObdParameterTransaction.execute(
            definition(), reviewedOriginal, requested, approval(), session
        )
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REQUESTED_VALUE_OBSERVED, result.outcome)
        assertArrayEquals(bytes(0), reviewedOriginal)
        assertArrayEquals(bytes(1), requested)
        assertArrayEquals(bytes(0), session.backup)
    }

    @Test fun missingExplicitConfirmationAndUnlistedValueNeverStartPhysicalTransaction() = runBlocking {
        for (d in listOf(definition(), udsDefinition())) {
            val unconfirmed = Session()
            val refusedWithoutConfirmation = FlexFuelObdParameterTransaction.execute(
                d, bytes(0), bytes(1), null, unconfirmed
            )
            assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, refusedWithoutConfirmation.outcome)
            assertFalse(refusedWithoutConfirmation.writeAttempted)
            assertNull(unconfirmed.backup)
            assertTrue(unconfirmed.wire.requests.isEmpty())

            val unlisted = Session()
            val refusedUnlistedValue = FlexFuelObdParameterTransaction.execute(
                d, bytes(0), bytes(2), approval(), unlisted
            )
            assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, refusedUnlistedValue.outcome)
            assertFalse(refusedUnlistedValue.writeAttempted)
            assertNull(unlisted.backup)
            assertTrue(unlisted.wire.requests.isEmpty())
        }
    }

    @Test fun deniedAdmissionAndRevocationDuringBackupNeverSendEitherWriteDialect() = runBlocking {
        for (d in listOf(definition(), udsDefinition())) {
            val denied = Session().apply { owner = false }
            val refused = FlexFuelObdParameterTransaction.execute(d, bytes(0), bytes(1), approval(), denied)
            assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, refused.outcome)
            assertFalse(refused.writeAttempted)
            assertNull(denied.backup)
            assertTrue(denied.wire.requests.isEmpty())
            assertEquals(0, denied.wire.value)
            val revoked = Session()
            revoked.onBackup = { revoked.owner = false }
            val stopped = FlexFuelObdParameterTransaction.execute(d, bytes(0), bytes(1), approval(), revoked)
            assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, stopped.outcome)
            assertTrue(stopped.originalBackupPersisted)
            assertFalse(stopped.writeAttempted)
            assertEquals(listOf(listOf(0x22,0x12,0x34)),revoked.wire.requests)
            assertEquals(0, revoked.wire.value)
        }
    }

    @Test fun finalReadRevocationAndIdentityFailureAreRefusedWithoutMutation() = runBlocking {
        for (d in listOf(definition(), udsDefinition())) {
            val stopped = Session()
            stopped.wire.onRead = { if(stopped.wire.requests.size == 2) stopped.owner = false }
            val result = FlexFuelObdParameterTransaction.execute(d, bytes(0), bytes(1), approval(), stopped)
            assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
            assertTrue(result.originalBackupPersisted)
            assertFalse(result.writeAttempted)
            assertEquals(2,stopped.wire.requests.size)
            assertEquals(0,stopped.wire.value)
            val unavailable=Session().apply { identityFailure=true }
            val refused=FlexFuelObdParameterTransaction.execute(d,bytes(0),bytes(1),approval(),unavailable)
            assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED,refused.outcome)
            assertTrue(unavailable.wire.requests.isEmpty())
            assertNull(unavailable.backup)
        }
    }

    @Test fun identityChangeDuringInitialParameterReadCannotBePersistedAsOriginalBackup() = runBlocking {
        val session = Session()
        session.wire.onRead = {
            if (session.wire.requests.size == 1)
                session.identityNow = UdsEcuIdentity("E39", "HW-TEST", "12648908", "CAL-TEST", "AB12", vin)
        }
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), session)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertFalse(result.originalBackupPersisted)
        assertFalse(result.writeAttempted)
        assertNull(session.backup)
        assertEquals(1, session.wire.requests.size)
        assertEquals(0, session.wire.value)
    }

    @Test fun identityChangeDuringFinalOriginalReadRefusesWrite() = runBlocking {
        val session = Session()
        session.wire.onRead = {
            if (session.wire.requests.size == 2)
                session.identityNow = UdsEcuIdentity("E39", "HW-TEST", "12648908", "CAL-TEST", "AB12", vin)
        }
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), session)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertTrue(result.originalBackupPersisted)
        assertFalse(result.writeAttempted)
        assertEquals(2, session.wire.requests.size)
        assertEquals(0, session.wire.value)
    }

    @Test fun physicalFingerprintChangeDuringReadbackCannotVerifyWrite() = runBlocking {
        val changedFingerprints = listOf(
            identity.copy(operatingSystemId = "12648908"),
            identity.copy(hardwarePartNumber = "HW-OTHER"),
            identity.copy(calibrationId = "CAL-OTHER"),
            identity.copy(vin = "2G1FA1E3XC0000002"),
            identity.copy(controllerFamily = "E39A")
        )
        for (changedIdentity in changedFingerprints) {
            val session = Session()
            session.wire.onRead = {
                if (session.wire.requests.size == 4)
                    session.identityNow = changedIdentity
            }
            val result = FlexFuelObdParameterTransaction.execute(
                definition(), bytes(0), bytes(1), approval(), session
            )
            assertEquals(FlexFuelObdParameterTransaction.Outcome.READBACK_UNCONFIRMED, result.outcome)
            assertTrue(result.writeAttempted)
            assertTrue(result.writeAcknowledged)
            assertFalse(result.parameterReadbackVerified)
            assertEquals(1, session.wire.requests.count { it.first() == 0x3B })
        }
    }

    @Test fun changedCvnAfterWriteDoesNotInvalidateOtherwiseIdenticalEndpoint() = runBlocking {
        val session = Session()
        session.wire.onWrite = {
            session.identityNow = UdsEcuIdentity("E39", "HW-TEST", "12648907", "CAL-TEST", "CD34", vin)
        }
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), session)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REQUESTED_VALUE_OBSERVED, result.outcome)
    }

    @Test fun staleOriginalOrFailedBackupNeverSendsWrite() = runBlocking {
        val stale = Session()
        val changed = FlexFuelObdParameterTransaction.execute(definition(), bytes(1), bytes(0), approval(), stale)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.ORIGINAL_CHANGED, changed.outcome)
        assertEquals(1, stale.wire.requests.size)
        val failed = Session().apply { persist = false }
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), failed)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.BACKUP_FAILED, result.outcome)
        assertEquals(1, failed.wire.requests.size)
    }

    @Test fun wrongAckOrLostSessionIsNeverReportedAsSuccessOrRetried() = runBlocking {
        val wrong = Session().apply { wire.returnWrongAck = true }
        val unconfirmed = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), wrong)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.WRITE_UNCONFIRMED, unconfirmed.outcome)
        assertFalse(unconfirmed.parameterReadbackVerified)
        assertEquals(1, wrong.wire.requests.count { it.first() == 0x3B })
        val lost = Session()
        lost.wire.onWrite = { lost.attached = false }
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), lost)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.READBACK_UNCONFIRMED, result.outcome)
        assertEquals(3, lost.wire.requests.size)
    }

    @Test fun replacingTheClientDuringBackupRefusesTheWrite() = runBlocking {
        val session = Session()
        val replacement = Wire()
        session.onBackup = { session.client = UdsClient(replacement, policy()) }
        val result = FlexFuelObdParameterTransaction.execute(definition(), bytes(0), bytes(1), approval(), session)
        assertEquals(FlexFuelObdParameterTransaction.Outcome.REFUSED, result.outcome)
        assertTrue(result.originalBackupPersisted)
        assertFalse(result.writeAttempted)
        assertEquals(1, session.wire.requests.size)
        assertTrue(replacement.requests.isEmpty())
    }

    @Test fun exactWritePduCannotBeWidenedToAnotherParameterOrValue() {
        val d=definition()
        assertTrue(d.matchesWritePdu(bytes(0x3B,0xA1,1),bytes(1)))
        assertFalse(d.matchesWritePdu(bytes(0x3B,0xA2,1),bytes(1)))
        assertFalse(d.matchesWritePdu(bytes(0x3B,0xA1,2),bytes(2)))
        assertFalse(d.matchesWritePdu(bytes(0x3B,0xA1,0),bytes(1)))
        assertFalse(d.matchesWritePdu(bytes(0x2E,0,0xA1,1),bytes(1)))
        assertNull(d.physicalRoute)
        assertThrows(IllegalArgumentException::class.java) {
            FlexFuelObdParameterTransaction.DefaultSessionPhysicalRoute(setOf(0x1234),false) { identity }
        }
        val dids=mutableSetOf(0x1234)
        val route=FlexFuelObdParameterTransaction.DefaultSessionPhysicalRoute(dids,true) { identity }
        dids.add(0x1235)
        assertEquals(setOf(0x1234),route.identityReadDids)
    }

    @Test fun udsWriteAckMustEchoOnlyTheExactTwoByteIdentifier() = runBlocking {
        var reply=bytes(0x6E,0x12,0x34)
        var requests=0
        val transport=object:UdsPayloadTransport {
            override suspend fun exchange(payload:ByteArray,timeoutMs:Long):ByteArray {
                assertArrayEquals(bytes(0x2E,0x12,0x34,1),payload)
                requests++
                return reply
            }
            override suspend fun sendOnly(payload:ByteArray,timeoutMs:Long)=error("No unconfirmed writes")
        }
        val client=UdsClient(transport,policy(legacy=emptyMap(),uds=setOf(0x1234)))
        client.writeDataByIdentifier(0x1234,bytes(1))
        reply=bytes(0x6E,0x12,0x34,1)
        assertTrue(runCatching { client.writeDataByIdentifier(0x1234,bytes(1)) }.isFailure)
        reply=bytes(0x6E,0x12,0x35)
        assertTrue(runCatching { client.writeDataByIdentifier(0x1234,bytes(1)) }.isFailure)
        assertEquals(3,requests)
    }

    @Test fun legacyAndUdsPermissionsAreSeparateAndFrozen() = runBlocking {
        val wire = Wire()
        val onlyUds = UdsClient(wire, policy(legacy = emptyMap(), uds = setOf(0xA1)))
        assertTrue(runCatching { onlyUds.writeGmlanDataByIdentifier(0xA1, bytes(1)) }.isFailure)
        val onlyGm = UdsClient(wire, policy())
        assertTrue(runCatching { onlyGm.writeDataByIdentifier(0xA1, bytes(1)) }.isFailure)
        assertTrue(runCatching { onlyGm.writeGmlanDataByIdentifier(0xA1, bytes(1,2)) }.isFailure)
        val mutable = mutableMapOf(0xA1 to 1)
        val frozen = policy(legacy = mutable)
        mutable[0xA2] = 1
        assertEquals(mapOf(0xA1 to 1), frozen.gmlanWriteLengths)
        assertTrue(runCatching { UdsClient(wire, frozen).writeGmlanDataByIdentifier(0xA2, bytes(1)) }.isFailure)
        assertTrue(wire.requests.isEmpty())
    }
}
