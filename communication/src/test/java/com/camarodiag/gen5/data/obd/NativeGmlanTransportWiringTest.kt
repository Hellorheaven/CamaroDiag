package com.camarodiag.gen5.data.obd

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Release suite contract; never performs an adapter or ECU operation. */
class NativeGmlanTransportWiringTest {
    private val source = File(
        "src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt"
    ).readText()

    @Test fun gmIdentityUsesOnlyAnAlreadySelectedReadOnlyPhysicalTransport() {
        val body = source.substringAfter("suspend fun readSelectedGmlanIdentity(")
            .substringBefore("suspend fun executeQualifiedGmlanControl(")
        assertTrue(body.contains("check(!isDemoMode && !isSimulationActive)"))
        assertTrue(body.contains("withSelectedUdsReadSession("))
        assertTrue(body.contains("GmlanReadOnlyIdentity.readStable(client, expectedVin, requireCurrent)"))
        assertTrue(body.contains("flashQualified = false"))
        assertFalse(body.contains("sendJ2534OperatorUdsOnly"))
        assertFalse(body.contains("exchangeJ2534OperatorUds"))
        assertFalse(body.contains("GdsCalibrationHistoryPreview"))
    }

    @Test fun fourToSixGmIdentityExchangesHaveABoundedWholeSession() {
        val body = source.substringAfter("suspend fun readSelectedGmlanIdentity(")
            .substringBefore("suspend fun executeQualifiedGmlanControl(")
        assertTrue(body.contains("withTimeout(45_000L)"))
        assertTrue(body.contains("catch (_: TimeoutCancellationException)"))
        assertTrue(body.contains("GmlanIdentityReadTimeoutException()"))
        assertTrue(body.contains("withSelectedUdsReadSession("))
        val timeout = source.substringAfter("class GmlanIdentityReadTimeoutException")
            .substringBefore("class ObdStationaryEvidenceRequiredException")
        assertFalse(timeout.contains("CanAdapterRestorationException"))
        assertFalse(timeout.contains("ObdTransportDisconnectedException"))
    }

    @Test fun qualifiedActuatorAndParameterBindingsHaveSeparateExactScopes() {
        val actuator=source.substringAfter("suspend fun executeQualifiedGmlanControl(")
            .substringBefore("suspend fun executeQualifiedFlexFuelParameter(")
        assertTrue(actuator.contains("action.physicalRoute ?: return"))
        assertTrue(actuator.contains("commandSessionMutex.withLock"))
        assertTrue(actuator.contains("action.matchesActivationPdu(request)"))
        assertTrue(actuator.contains("GmlanReadOnlyIdentity.readStable(client,action.expectedVin"))
        assertTrue(actuator.contains("executeWithFreshAdmission"))
        assertTrue(actuator.contains("if (activate) requireConsent()"))
        assertTrue(actuator.contains("cancelConfirmed && normalConfirmed"))
        val write=source.substringAfter("suspend fun executeQualifiedFlexFuelParameter(")
            .substringBefore("suspend fun readSelectedFlexFuelVatCandidates(")
        assertTrue(write.contains("definition.physicalRoute ?: return refused()"))
        assertTrue(write.contains("commandSessionMutex.withLock"))
        assertTrue(write.contains("identity!=definition.identity"))
        assertTrue(write.contains("definition.matchesWritePdu(payload,targetBytes)"))
        assertTrue(write.contains("FlexFuelParameterPrivateBackup.persist"))
        assertTrue(write.contains("noBackupFilesDir"))
        assertTrue(write.contains("if(writeAttempted && !verifiedReadback) disconnectIfCurrent(epoch)"))
        assertFalse(write.contains("requestDownload"))
        assertFalse(write.contains("writeMemory"))
    }

    @Test fun flexFuelReadsDoNotRequireWriteConsentButTargetedMutationDoes() {
        val standardRead = source.substringAfter("private suspend fun readJ2534PidIfSupported(")
            .substringBefore("data class J2534OdometerObservation")
        assertTrue(standardRead.contains("bridge.discoverStandardObdPids()"))
        assertFalse(standardRead.contains("requireConsent"))

        val write = source.substringAfter("suspend fun executeQualifiedFlexFuelParameter(")
            .substringBefore("suspend fun readSelectedFlexFuelVatCandidates(")
        val read = write.substringAfter("suspend fun read(payload:ByteArray,timeout:Long):ByteArray {")
            .substringBefore("val readTransport")
        assertTrue(read.contains("requirePhysical()"))
        assertFalse(read.contains("requireConsent()"))

        val identity = write.substringAfter("suspend fun acquireIdentity():UdsEcuIdentity?")
            .substringBefore("try {")
        assertTrue(identity.contains("::requirePhysical"))
        assertFalse(identity.contains("requireConsent()"))

        val stopped = write.substringAfter("suspend fun requireFreshStopped()")
            .substringBefore("val parameterTransport")
        assertTrue(stopped.contains("discoverStandardObdPids(::requirePhysical)"))
        assertTrue(stopped.contains("readStandardObdPid(0x0D, ::requirePhysical)"))
        assertTrue(stopped.contains("readStandardObdPid(0x0C, ::requirePhysical)"))
        assertFalse(stopped.contains("requireConsent()"))

        val mutation = write.substringAfter("val parameterTransport")
            .substringBefore("override suspend fun sendOnly")
        assertTrue(mutation.contains("definition.matchesWritePdu(payload,targetBytes)"))
        assertTrue(mutation.contains("requireConsent()"))
        assertTrue(mutation.indexOf("requireConsent()") < mutation.indexOf("writeAttempted=true"))
    }

    @Test fun selectedUdsSessionStillRestoresElmAndStnAndChecksConnectionEpoch() {
        val selected = source.substringAfter("suspend fun <T> withSelectedUdsReadSession(")
            .substringBefore("suspend fun readSelectedGmlanIdentity(")
        assertTrue(selected.contains("transportSessionEpoch.capture()"))
        assertTrue(selected.contains("availableUdsReadProfiles(requestCanId, responseCanId)"))
        assertTrue(selected.contains("withJ2534BridgeUdsSessionAtEpoch("))
        assertTrue(selected.contains("withStnUdsSessionAtEpoch("))
        assertTrue(selected.contains("withElmUdsReadSession("))
        assertTrue(selected.contains("transportSessionEpoch.requireCurrent(epoch)"))
        val elm = source.substringAfter("private suspend fun <T> withElmUdsReadSession(")
            .substringBefore("suspend fun <T> withJ2534BridgeUdsSession(")
        assertTrue(elm.contains("commandSessionMutex.withLock"))
        assertTrue(elm.contains("withContext(NonCancellable)"))
        assertTrue(elm.contains("ElmUdsPayloadTransport.restoreCommandsFor"))
        assertTrue(elm.contains("if (!restored) failUnrestorableSession(epoch)"))
        val stn = source.substringAfter("private suspend fun <T> withStnUdsSessionAtEpoch(")
            .substringBefore("fun createStnUdsClient(")
        assertTrue(stn.contains("commandSessionMutex.withLock"))
        assertTrue(stn.contains("withContext(NonCancellable)"))
        assertTrue(stn.contains("StnUdsAdapterRestoration.restore"))
        assertTrue(stn.contains("if (!restored) failUnrestorableSession(requestedEpoch)"))
    }
}
