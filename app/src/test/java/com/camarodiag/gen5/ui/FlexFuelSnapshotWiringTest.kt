package com.camarodiag.gen5.ui

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class FlexFuelSnapshotWiringTest {
    @Test fun gmlanIdentityExportPreservesTheTransportThatProducedIt() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val acquisition = model.substringAfter("fun readGmlanIdentification()")
            .substringBefore("private fun canStartCalibrationIdentityRead()")
        assertTrue(acquisition.contains("GmlanIdentityTransport.J2534_BRIDGE"))
        assertTrue(acquisition.contains("GmlanIdentityTransport.BLUETOOTH_OBD"))
        assertTrue(acquisition.contains("gmlanIdentityTransport = identityTransport"))
        val export = model.substringAfter("fun exportEcuIdentification(fileName: String)")
            .substringBefore("Reads and decodes one read-only Camaro signal")
        assertTrue(export.contains("observation.gmlanIdentityTransport"))
        assertTrue(export.contains("GMLAN-1A-physical-BLUETOOTH-OBD"))
        assertTrue(export.contains("GMLAN-1A-physical-J2534"))
        assertTrue(export.contains("UNKNOWN_NOT_RECORDED"))
        assertFalse(export.contains("put(\"source\", \"GMLAN-1A-physical-J2534\")"))
        val invalidation = model.substringAfter("fun invalidateGmlanIdentity()")
            .substringBefore("fun clearFuelAcquisition()")
        assertTrue(invalidation.contains("gmlanIdentityTransport = null"))
        val mode09 = model.substringAfter("fun readCalibrationIdentification()")
            .substringBefore("fun pinFlexFuelIdentityBaseline()")
        assertTrue(mode09.contains("gmlanIdentityTransport = null"))
    }

    @Test fun flexFuelIdentificationSequencesCurrentMode09AndGmlanWithoutReusingOldOs() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val flow = model.substringAfter("fun readFlexFuelIdentification()")
            .substringBefore("fun readCalibrationIdentification()")
        assertTrue(flow.indexOf("readCalibrationIdentification()") < flow.indexOf("job.join()"))
        val fallback = flow.substring(flow.indexOf("if (!Lfx2012FuelReadOnly.isTargetProfile"))
            .substringBefore("val account = accountSessionGeneration")
        assertTrue(fallback.contains("!obdManager.isPhysicalFuelSurveyAvailable()"))
        assertTrue(fallback.contains("!Lfx2012FuelReadOnly.isTargetProfile"))
        assertTrue(fallback.contains("readCalibrationIdentification()"))
        assertFalse(fallback.contains("readGmlanIdentification()"))
        assertTrue(fallback.contains("return"))
        assertTrue(flow.indexOf("job.join()") < flow.indexOf("readGmlanIdentification()"))
        for (guard in listOf("request != calibrationIdentityGeneration", "connection != connectionAttemptGeneration",
            "isCurrentAccountGeneration(account)", "selected != _vehicle.value", "job.isCancelled",
            "state.ecuVinResponse != expectedVin", "state.vinComparison?.matches != true",
            "canReadGmlanIdentification()", "hasMatchingPhysicalCamaro()"))
            assertTrue(guard, flow.contains(guard))
        val fresh = model.substringAfter("fun readCalibrationIdentification()")
            .substringBefore("fun pinFlexFuelIdentityBaseline()")
        assertTrue(fresh.contains("fuelOsIdentityCurrent = null"))
        assertFalse(fresh.contains("fuelOsIdentityBaseline = null"))
        val screen = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        assertTrue(screen.contains("if (!fuelBusy) viewModel.readFlexFuelIdentification()"))
    }

    @Test fun physicalFlexFuelIdentityReadsNeverEnterWriteConsentFlow() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val identification = model.substringAfter("fun readFlexFuelIdentification()")
            .substringBefore("fun readCalibrationIdentification()")
        val calibrationRead = model.substringAfter("fun readCalibrationIdentification()")
            .substringBefore("fun pinFlexFuelIdentityBaseline()")
        assertFalse(identification.contains("EcuWriteConsentFlow"))
        assertFalse(identification.contains("Approval"))
        assertFalse(calibrationRead.contains("EcuWriteConsentFlow"))
        assertFalse(calibrationRead.contains("Approval"))
        assertTrue(calibrationRead.contains("obdManager.readLfx2012CalibrationIdentity(expectedVin, ::guard)"))
        assertTrue(calibrationRead.contains("obdManager.readCalibrationIdentification(::guard)"))

        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val physicalRead = manager.substringAfter("suspend fun readLfx2012CalibrationIdentity(")
            .substringBefore("suspend fun readGmlanIdentification(")
        assertFalse(physicalRead.contains("EcuWriteConsentFlow"))
        assertFalse(physicalRead.contains("approval"))
        assertTrue(physicalRead.contains("commandSessionMutex.withLock"))
        assertTrue(physicalRead.contains("transportSessionEpoch.requireQueuedCurrent(epoch)"))
        assertTrue(physicalRead.contains("bridge.readCalibrationIdentification(::guard)"))
    }

    @Test fun FlexFuelCopyExplainsFreeReadsAndConfirmedWritesInBothLocales() {
        val english = File("src/main/res/values/strings.xml").readText()
        val french = File("src/main/res/values-fr/strings.xml").readText()
        assertTrue(english.contains("read the OEM parameter without a consent prompt"))
        assertTrue(english.contains("Diagnostic reads require no consent"))
        assertTrue(english.contains("explicit confirmation are required before any write"))
        assertTrue(french.contains("lire le paramètre constructeur librement"))
        assertTrue(french.contains("La lecture diagnostique ne demande aucun consentement"))
        assertTrue(french.contains("confirmation explicite sont exigés avant toute écriture"))
        assertTrue(english.contains("FlexFuel writing is disabled"))
        assertTrue(french.contains("Écriture FlexFuel désactivée"))
    }

    @Test fun FlexFuelIdentityAuditCopyUsesPairedFrenchAndEnglishResources() {
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        val english = File("src/main/res/values/flexfuel_identity_audit_strings.xml").readText() +
            File("src/main/res/values/strings.xml").readText()
        val french = File("src/main/res/values-fr/flexfuel_identity_audit_strings.xml").readText() +
            File("src/main/res/values-fr/strings.xml").readText()
        val keys = Regex("""R\.string\.(flexfuel_identity_[A-Za-z0-9_]+)""")
            .findAll(panel).map { it.groupValues[1] }.toSet()
        assertTrue("The audit panel must reference localized identity resources", keys.isNotEmpty())
        fun placeholders(xml: String, key: String): List<String> {
            val body = Regex("""<string name="$key"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .find(xml)?.groupValues?.get(1) ?: error("Missing resource body: $key")
            return Regex("""%(?:\d+\$)?[0-9]*[sdifX]""").findAll(body)
                .map { it.value }.toList().sorted()
        }
        for (key in keys) {
            assertTrue("Missing English resource: $key", english.contains("name=\"$key\""))
            assertTrue("Missing French resource: $key", french.contains("name=\"$key\""))
            assertEquals("Placeholder mismatch: $key", placeholders(english,key), placeholders(french,key))
        }
        for (literal in listOf(
            "Native GM ECU read through the selected physical interface",
            "Lecture GM native via l'interface physique sélectionnée",
            "Check FlexFuel candidates on ECM (read only)",
            "Vérifier les candidats FlexFuel sur l’ECM (lecture seule)",
            "Pending or malformed reply: transport disconnected for safety",
            "Réponse en attente ou mal formée : transport déconnecté par sécurité",
            "CAL ID and CVN inventories match the corpus",
            "Inventaires CAL ID et CVN concordants avec le corpus"
        )) assertFalse("Hard-coded UI copy remains: $literal", panel.contains(literal))
    }

    @Test fun FlexFuelSensorAndOperatingContextCopyUsesPairedResources() {
        val sensor = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelSensorRecommendationPanel.kt").readText()
        val context = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelOperatingContextPanel.kt").readText()
        val english = File("src/main/res/values/flexfuel_sensor_strings.xml").readText()
        val french = File("src/main/res/values-fr/flexfuel_sensor_strings.xml").readText()
        val keys = Regex("""R\.string\.(flexfuel_sensor_[A-Za-z0-9_]+|flexfuel_context_row)""")
            .findAll(sensor + context).map { it.groupValues[1] }.toSet()
        assertEquals(12, keys.size)
        fun placeholders(xml: String, key: String): List<String> {
            val body = Regex("""<string name="$key"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .find(xml)?.groupValues?.get(1) ?: error("Missing resource body: $key")
            return Regex("""%(?:\d+\$)?[0-9]*[sdifX]""").findAll(body)
                .map { it.value }.toList().sorted()
        }
        for (key in keys) {
            assertTrue("Missing English resource: $key", english.contains("name=\"$key\""))
            assertTrue("Missing French resource: $key", french.contains("name=\"$key\""))
            assertEquals("Placeholder mismatch: $key", placeholders(english,key), placeholders(french,key))
        }
        assertFalse(sensor.contains("Ethanol sensor and hardware"))
        assertFalse(sensor.contains("Capteur éthanol et matériel"))
        assertFalse(sensor.contains("Before purchase: verify the ECM"))
        assertFalse(sensor.contains("Avant achat : vérifier le calculateur"))
        assertFalse(context.contains("Text(\"\\$title: \\$label\""))
    }

    @Test fun FlexFuelLocalizedPanelsContainNoHardCodedProseOrDuplicateKeys() {
        val panelPaths = listOf(
            "src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt",
            "src/main/java/com/camarodiag/gen5/ui/FlexFuelSensorRecommendationPanel.kt",
            "src/main/java/com/camarodiag/gen5/ui/FlexFuelOperatingContextPanel.kt"
        )
        for (path in panelPaths) {
            val source = File(path).readText()
            val technicalTerms = setOf("LFX", "CALID", "CVN", "NRC", "ECM", "CAN",
                "DID", "OSID", "VIN", "GMLAN", "SERV", "E39", "E39A")
            val prose = Regex(""""([^"]+)"""").findAll(source)
                .map { it.groupValues[1] }
                .filter { literal ->
                    Regex("""[A-Za-zÀ-ÿ]{3,}""").findAll(literal)
                        .map { it.value.uppercase(java.util.Locale.ROOT) }
                        .any { it !in technicalTerms }
                }.toList()
            assertTrue("Hard-coded UI prose remains in $path: $prose", prose.isEmpty())
        }
        for (path in listOf(
            "src/main/res/values/flexfuel_identity_audit_strings.xml",
            "src/main/res/values-fr/flexfuel_identity_audit_strings.xml",
            "src/main/res/values/flexfuel_sensor_strings.xml",
            "src/main/res/values-fr/flexfuel_sensor_strings.xml"
        )) {
            val source = File(path).readText()
            val keys = Regex("""<string name="([^"]+)">""").findAll(source)
                .map { it.groupValues[1] }.toList()
            assertEquals("Duplicate resource key in $path", keys.size, keys.toSet().size)
        }
    }

    @Test fun identityBaselineActionsRequirePhysicalMatchingTarget() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        for ((start, end) in listOf(
            "fun pinFlexFuelIdentityBaseline()" to "fun clearFlexFuelIdentityBaseline()",
            "fun pinFlexFuelOperatingSystemBaseline()" to "fun clearFlexFuelOperatingSystemBaseline()"
        )) {
            assertTrue(model.contains(start))
            assertTrue(model.contains(end))
            val action = model.substringAfter(start).substringBefore(end)
            assertTrue(action.contains("requirePremiumLicense()"))
            assertTrue(action.contains("state.ecuIdentityFromSimulation"))
            assertTrue(action.contains("!hasMatchingPhysicalCamaro()"))
            assertTrue(action.contains("state.vinComparison?.matches != true"))
            assertTrue(action.contains("state.isFuelSnapshotReading"))
            assertTrue(action.contains("state.isJ2534MemoryCapturing"))
            assertTrue(action.contains(if (start.contains("OperatingSystem")) 
                "!obdManager.isJ2534BridgeConnected()" else "!obdManager.isPhysicalFuelSurveyAvailable()"))
            assertTrue(action.contains("obdManager.isSimulationActive"))
            assertTrue(action.contains("obdManager.isDemoMode"))
            assertTrue(action.contains("Lfx2012FuelReadOnly.isTargetProfile("))
            assertTrue(action.contains("selected.vin.trim().uppercase(java.util.Locale.ROOT)"))
            assertTrue(action.indexOf("isTargetProfile(") < action.indexOf("_calibrationWorkspace.update"))
        }
    }

    @Test fun identityAuditScopesBothBaselinesAndCurrentCapturesToSelectedVin() {
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        for (capture in listOf("fuelIdentityCurrent", "fuelIdentityBaseline")) {
            assertTrue(panel.contains("state.$capture?.takeIf { it.vin == selected }"))
        }
        for (capture in listOf("fuelOsIdentityCurrent", "fuelOsIdentityBaseline")) {
            assertTrue(panel.contains("state.$capture?.takeIf { it.identity.vin == selected }"))
        }
        assertTrue(panel.contains("val canPin = physicalMatch && !acquisitionBusy"))
        assertTrue(panel.contains("enabled = canPin && current != baseline"))
        assertTrue(panel.contains("enabled = canPin && gmlanPhysicalRouteAvailable && it != osBaseline"))
    }

    @Test fun cancellationRetainsOnlyThePreviousScopedObservationAndNotAFailedNewRead() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val acquisition = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText().substringAfter("fun readLfx2012FuelSnapshot()")
            .substringBefore("fun stopLfx2012FuelSnapshot()")
        assertTrue(acquisition.contains("it.verifiedVin == expectedVin && it.verifiedResponder != null"))
        val cancelled = acquisition.substringAfter("catch (cancelled: CancellationException)")
            .substringBefore("catch (error: Exception)")
        assertTrue(cancelled.contains("if (current())"))
        assertTrue(cancelled.contains("fuelReadOnlySnapshot = previousSnapshot"))
        assertTrue(cancelled.contains("R.string.flexfuel_lfx2012_cancelled"))
        val failed = acquisition.substringAfter("catch (error: Exception)")
        assertTrue(failed.contains("fuelReadOnlySnapshot = null"))
        assertFalse(failed.contains("fuelReadOnlySnapshot = previousSnapshot"))
        assertTrue(model.substringAfter("private fun invalidateFuelHistoryForConnectionChange()")
            .substringBefore("private fun clearVehicleEvidence(").contains("fuelReadOnlySnapshot = null"))
        val screen = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
            .substringAfter("internal fun Lfx2012FlexFuelCard(")
        assertTrue(screen.contains("R.string.flexfuel_lfx2012_retained_sample"))
        assertTrue(screen.contains("fuelSnapshot.observedAtUtcMillis"))
    }

    @Test fun allDisplayedFuelEvidenceUsesTheSameVehicleAndResponderScope() {
        val card = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
            .substringAfter("internal fun Lfx2012FlexFuelCard(")
            .substringBefore("private fun LfxFuelEndpointComparison(")
        val scope = card.substringAfter("val history = state.fuelHistorySummary?.takeIf")
            .substringBefore("val ethanolHistory")
        for (guard in listOf("profileMatches", "it.session.vin == vehicle.vin",
            "sample.verifiedVin == history.session.vin", "sample.verifiedResponder == history.session.responder",
            "sample.observedAtUtcMillis == history.endedAtUtcMillis", "sample.source == history.session.source",
            "isConnected && fuelSurveyAvailable", "!state.isFuelSnapshotReading", "state.fuelSnapshotError.isBlank()")) {
            assertTrue(guard, scope.contains(guard))
        }
        assertTrue(card.contains("val ethanolHistory = history?.readings"))
        assertTrue(card.contains("history?.readings"))
        assertTrue(card.contains("history?.pairedEvidence"))
        assertTrue(card.contains("if (history != null && history.count > 0)"))
        assertTrue(card.contains("ethanolHistory.currentSnapshotPercent == null || freshSample == null"))
        assertTrue(card.contains("FlexFuelEvidencePanel(evidence, current = freshSample != null)"))
        assertTrue(card.contains("R.string.flexfuel_paired_not_current"))
    }

    @Test fun existingReleaseFuelSurveyIncludesOperatingContextAndEthanolCoverage(){
        val source=java.io.File("src/main/java/com/camarodiag/gen5/ui/FunctionalTestsViewModel.kt").readText()
        val check=source.substringAfter("checkRead(\"release:flex-fuel\"").substringBefore("checkRead(\"release:bcm\"")
        org.junit.Assert.assertTrue(check.contains("sample.operatingContext.joinToString"))
        org.junit.Assert.assertTrue(check.contains("survey.firstUnresolvedPid"))
        org.junit.Assert.assertTrue(check.contains("requestedInventoryComplete="))
        org.junit.Assert.assertTrue(check.contains("requestedSupportPages=00/20/40"))
        org.junit.Assert.assertTrue(check.contains("evidence.ethanolEvidence"))
        org.junit.Assert.assertTrue(check.contains("activationVerified=false"))
    }

    @Test fun j2534FuelSurveyRetainsPartialInventoryAndFinalVinCheck() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val path = manager.substringAfter("suspend fun readPhysicalFuelSurvey(")
            .substringBefore("return withScopedObdCommandSession(::guard)")
        assertTrue(path.contains("bridge.discoverPartialStandardObdSupport(::guard,lastPage=0x40)"))
        assertTrue(path.contains("firstUnresolvedPid = support.firstUnresolvedPid?.plus(1)"))
        assertTrue(path.contains("if (pid in supported)"))
        assertTrue(path.contains("stableOdometerVin(before, after) == expectedVin"))
        assertFalse(path.contains("bridge.discoverStandardObdPids("))
    }

    @Test fun preProgrammingAuditUsesOnlyAttributedPrimaryIdentity(){
        val screen=File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
            .substringAfter("internal fun Lfx2012FlexFuelCard(")
            .substringBefore("private fun LfxFuelEndpointComparison(")
        assertTrue(screen.contains("val primaryCapture=state.fuelIdentityCurrent?.takeIf"))
        assertTrue(screen.contains("it.vin==expectedVin"))
        assertTrue(screen.contains("!state.ecuIdentityFromSimulation"))
        assertTrue(screen.contains("Lfx2012ProgrammingAudit.reviewPrimaryIdentity(primaryCapture,expectedVin)"))
        assertFalse(screen.contains("communicationConfirmed = state.respondingEcuAddresses.isNotEmpty()"))
        assertFalse(screen.contains("capturedAtUtcMillis = 0L"))
    }

    @Test fun connectionRevisionClearsBothAttributedAndAggregatedCurrentIdentityBeforeReconnect(){
        val model=File("src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt").readText()
        val transition=model.substringAfter("internal fun nextConnectionGeneration(): Long")
            .substringBefore("private fun connectWithResult(")
        for (field in listOf("fuelIdentityCurrent = null","fuelOsIdentityCurrent = null",
            "ecuVinResponse = \"\"","ecuNameResponse = \"\"","calibrationIdResponse = \"\"",
            "cvnResponse = \"\"","respondingEcuAddresses = emptyList()","vinComparison = null")){
            assertTrue(field,transition.contains(field))
        }
        assertFalse(transition.contains("fuelIdentityBaseline = null"))
        assertFalse(transition.contains("fuelOsIdentityBaseline = null"))
        assertTrue(transition.indexOf("ecuVinResponse =") < transition.indexOf("_connectionGeneration.value = next"))
    }

    @Test fun vatReportPreservesPhysicalAdapterTransportAndSessionProvenance() {
        val report = File("../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt").readText()
        for (field in listOf("adapterKind: String?", "adapterHardwareId: String?",
            "transportKind: String?", "transportSessionEpoch: Long?",
            "acquisitionStartedAtEpochMillis: Long")) assertTrue(field, report.contains(field))
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val acquisition = manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(")
            .substringBefore("private suspend fun <T> withElmUdsReadSession(")
        for (field in listOf("adapterKind=selectedAdapterKind", "adapterHardwareId=selectedAdapterHardwareId",
            "transportKind=selectedTransportKind", "transportSessionEpoch=epoch",
            "acquisitionStartedAtEpochMillis=checkNotNull(acquisitionStartedAtEpochMillis)"))
            assertTrue(field, acquisition.contains(field))
        assertTrue(acquisition.indexOf("sessionEntered = true") <
            acquisition.indexOf("acquisitionStartedAtEpochMillis = System.currentTimeMillis()"))
        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        assertTrue(csv.contains("transport_provenance"))
        assertTrue(csv.contains("adapter_hardware_id="))
        assertTrue(csv.contains("transport_session_epoch="))
        assertFalse(csv.contains("session_id=NOT_CAPTURED_IN_REPORT"))
        val noReport = csv.substringAfter("fun encodeAttemptWithoutReport(")
        assertTrue(noReport.contains("row(\"identity_scope\", vin, osid, \"\", \"\", responseCanId"))
        for (row in listOf("schema", "qualification_scope", "acquisition", "report")) {
            val rowSource = noReport.substringAfter("row(\"$row\",").substringBefore(")")
            assertFalse("$row must not reuse prior identity", rowSource.contains("responseCanId"))
            if (row != "identity_scope") assertFalse("$row must not reuse prior VIN/OSID",
                rowSource.contains("vin") || rowSource.contains("osid"))
        }
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("flexfuel_identity_vat_transport"))
        val en = File("src/main/res/values/flexfuel_identity_audit_strings.xml").readText()
        val fr = File("src/main/res/values-fr/flexfuel_identity_audit_strings.xml").readText()
        assertTrue(en.contains("No calibration BIN memory windows are read"))
        assertTrue(fr.contains("Aucune fenêtre mémoire de calibration BIN n’est lue"))
        assertFalse(en.contains("seven GM memory windows"))
        assertFalse(fr.contains("sept fenêtres de lecture mémoire GM"))
    }

    @Test fun unresolvedE39CandidateReadKeepsPartialEvidenceAfterRetiringTransport() {
        val manager=File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val acquisition=manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(")
            .substringBefore("private suspend fun <T> withElmUdsReadSession(")
        assertTrue(acquisition.contains("disconnectIfCurrent(epoch)"))
        assertTrue(acquisition.contains("FlexFuelCandidateReadIncompleteException(observed)"))
        assertFalse(acquisition.contains("VAT candidate response unresolved; reconnect required"))
        val model=File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val flow=model.substringAfter("fun readFlexFuelVatCandidates()")
            .substringBefore("fun readGmlanIdentification()")
        val retained=flow.substringAfter("catch (incomplete: com.camarodiag.gen5.data.obd.FlexFuelCandidateReadIncompleteException)")
            .substringBefore("catch (_: kotlinx.coroutines.TimeoutCancellationException)")
        assertTrue(retained.contains("flexFuelVatRead=incomplete.report"))
        assertTrue(retained.contains("flexFuelVatReadFailed=true"))
        assertFalse(retained.contains("reportConnectionLoss"))
    }

    @Test fun typedE39PartialReportSurvivesEpochRetirementAcrossPhysicalTransports() {
        val manager=File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val elm=manager.substringAfter("private suspend fun <T> withElmUdsReadSession(")
            .substringBefore("suspend fun <T> withJ2534BridgeUdsSession(")
        val j2534=manager.substringAfter("private suspend fun <T> withJ2534BridgeUdsSessionAtEpoch(")
            .substringBefore("suspend fun captureAndExportJ2534Memory(")
        val stn=manager.substringAfter("private suspend fun <T> withStnUdsSessionAtEpoch(")
            .substringBefore("fun createStnUdsClient(")
        for ((name, source) in listOf("ELM" to elm, "J2534" to j2534, "STN" to stn)) {
            assertTrue(name, source.contains("catch (incomplete: FlexFuelCandidateReadIncompleteException)"))
            assertTrue(name, source.contains("throw incomplete"))
        }
        val acquisition=manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(")
            .substringBefore("private suspend fun <T> withElmUdsReadSession(")
        assertTrue(acquisition.indexOf("disconnectIfCurrent(epoch)") < acquisition.indexOf("throw FlexFuelCandidateReadIncompleteException(observed)"))
    }

    @Test fun synchronizedE39TimeoutFallbackDoesNotRetireJ2534OrReportLinkLoss() {
        val manager=File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val acquisition=manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(")
            .substringBefore("private suspend fun <T> withElmUdsReadSession(")
        val timeout=acquisition.substringAfter("catch (timeout: DiagnosticObservationTimeoutException)")
            .substringBefore("catch (e: Exception)")
        assertTrue(timeout.contains("complete,"))
        assertTrue(timeout.contains("synchronized"))
        assertFalse(timeout.contains("disconnectIfCurrent"))
        val model=File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val flow=model.substringAfter("fun readFlexFuelVatCandidates()")
            .substringBefore("fun readGmlanIdentification()")
        val handled=flow.substringAfter("catch (_: com.camarodiag.gen5.data.obd.DiagnosticObservationTimeoutException)")
            .substringBefore("catch (_: kotlinx.coroutines.TimeoutCancellationException)")
        assertTrue(handled.contains("flexFuelVatReadFailed = true"))
        assertFalse(handled.contains("reportConnectionLoss"))
        assertFalse(handled.contains("markAdapterDisconnectedAfterFlexFuelVatTransportRetirement"))
    }

    @Test fun finalE39IdentityFailureIsClearlyMarkedAsPartialEvidence() {
        val panel=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("R.string.flexfuel_identity_vat_identity_unconfirmed"))
        val en=File("src/main/res/values/flexfuel_identity_audit_strings.xml").readText()
        val fr=File("src/main/res/values-fr/flexfuel_identity_audit_strings.xml").readText()
        assertTrue(en.contains("Final identity unconfirmed"))
        assertTrue(fr.contains("Identité finale non confirmée"))
        val source=File("../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt").readText()
        assertTrue(source.contains("FinalIdentityStatus.UNCONFIRMED"))
        assertTrue(source.contains("return report(false,true,FinalIdentityStatus.UNCONFIRMED)"))
    }

    @Test fun retainedE39EvidenceDisplaysItsAcquisitionTime() {
        val panel=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("report.capturedAtEpochMillis"))
        assertTrue(panel.contains("DateFormat.getDateTimeInstance()"))
        assertTrue(panel.contains("report.requestCanId"))
        assertTrue(panel.contains("report.responseCanId"))
        assertTrue(panel.contains("report.protocolNumber"))
    }

    @Test fun storedE39EvidenceRemainsVisibleAfterTransportDisconnect() {
        val panel=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("enabled = canPin && vatReadAvailable"))
        assertTrue(panel.contains("state.flexFuelVatRead?.takeIf { it.vin==selected }"))
        assertFalse(panel.contains("state.flexFuelVatRead?.takeIf { physicalMatch && it.vin==selected }"))
        assertTrue(panel.contains("R.string.flexfuel_identity_vat_history"))
        val en=File("src/main/res/values/flexfuel_identity_audit_strings.xml").readText()
        val fr=File("src/main/res/values-fr/flexfuel_identity_audit_strings.xml").readText()
        assertTrue(en.contains("Historical evidence"))
        assertTrue(fr.contains("Preuve historique"))
    }

    @Test fun unresolvedE39CandidateReportExplainsTransportRetirementAndReconnect() {
        val panel=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("FlexFuelVatFailureReason.UNRESOLVED_RESPONSE"))
        assertTrue(panel.contains("R.string.flexfuel_identity_vat_pending"))
        val model=File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        assertTrue(model.contains("FlexFuelVatFailureReason.UNRESOLVED_RESPONSE"))
        assertTrue(model.contains("R.string.flexfuel_identity_vat_unresolved_detail"))
        val manager=File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val acquisition=manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(")
            .substringBefore("private suspend fun <T> withElmUdsReadSession(")
        assertTrue(acquisition.contains("!observed.transportSynchronizedAfterObservationTimeout"))
        assertTrue(acquisition.contains("throw FlexFuelCandidateReadIncompleteException(observed)"))
        val en=File("src/main/res/values/flexfuel_identity_audit_strings.xml").readText()
        val fr=File("src/main/res/values-fr/flexfuel_identity_audit_strings.xml").readText()
        assertTrue(en.contains("transport disconnected for safety. Reconnect before retrying."))
        assertTrue(fr.contains("transport déconnecté par sécurité. Reconnecter avant un nouvel essai."))
    }

    @Test fun e39CandidateDidAuditDisplaysExactReadOnlyExchanges() {
        val panel=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("observation.requestHex"))
        assertTrue(panel.contains("observation.responseHex"))
        val source=File("../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt").readText()
        assertTrue(source.contains("classify(did,request,reply)"))
        assertTrue(source.contains("request.fill(0);reply.fill(0)"))
    }

    @Test fun e39BootPartAuditDisplaysBothReadOnlyExchanges() {
        val panel=File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("report.bootPartBefore?.let"))
        assertTrue(panel.contains("report.bootPartAfter?.let"))
        assertTrue(panel.contains("row.requestHex"))
        assertTrue(panel.contains("row.responseHex"))
        val source=File("../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt").readText()
        assertTrue(source.contains("requestHex=\"1AC0\"") || source.contains("val requestHex=\"1AC0\""))
        assertTrue(source.contains("responseHex=responseHex"))
    }

    @Test fun e39CandidateReadNeverTreatsBinOffsetsAsRuntimeMemoryAddresses() {
        val source = File("../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/GmlanFlexFuelCandidateRead.kt").readText()
        assertTrue(source.contains("NOT_ATTEMPTED_NO_VERIFIED_ECU_ADDRESS_MAP"))
        assertFalse(source.contains("E39CalibrationReadTrace"))
        assertFalse(source.contains("observeE39CalibrationRead"))
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("R.string.flexfuel_identity_vat_memory_not_qualified"))
        assertFalse(panel.contains("report.memoryObservations"))
        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        assertTrue(csv.contains("calibration_memory_read_disposition="))
        assertFalse(csv.contains("report.memoryObservations"))
        val transports = listOf(
            "../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/UdsClient.kt",
            "../diagnostic/src/main/java/com/camarodiag/gen5/data/obd/ReadOnlyUdsDiagnostics.kt",
            "../communication/src/main/java/com/camarodiag/gen5/data/obd/ElmUdsPayloadTransport.kt",
            "../communication/src/main/java/com/camarodiag/gen5/data/obd/StnUdsPayloadTransport.kt",
            "../communication/src/main/java/com/camarodiag/gen5/data/obd/J2534BridgeTransport.kt"
        )
        for (path in transports) {
            val transport = File(path).readText()
            assertFalse("$path retains the unqualified service-23 API",
                transport.contains("observeE39CalibrationRead") ||
                    transport.contains("supportsE39CalibrationRead"))
        }
    }

    @Test fun vatAcquisitionGenerationsRemainBoundToReportsAndNoReportFailureExports() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val acquisition = manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(")
            .substringBefore("private suspend fun <T> withElmUdsReadSession(")
        assertTrue(acquisition.contains("connectionGeneration=connectionGeneration"))
        assertTrue(acquisition.contains("acquisitionGeneration=acquisitionGeneration"))
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val flow = model.substringAfter("fun readFlexFuelVatCandidates()")
            .substringBefore("fun readGmlanIdentification()")
        assertTrue(flow.contains("connection, generation)"))
        assertTrue(flow.contains("flexFuelVatAttemptConnectionGeneration = connection"))
        assertTrue(flow.contains("flexFuelVatAttemptAcquisitionGeneration = generation"))
        assertTrue(flow.contains("flexFuelVatAttemptContext = attemptContext"))
        assertTrue(flow.contains("selectedVehicleVin = vehicle.vin.trim().uppercase"))
        assertTrue(flow.contains("startedAtEpochMillis = System.currentTimeMillis()"))
        val workspace = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        assertTrue(workspace.contains("data class FlexFuelVatAttemptContext"))
        assertTrue(workspace.contains("selectedVehicleVin: String"))
        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        val reportExport = csv.substringAfter("fun encode(").substringBefore("fun encodeAttemptWithoutReport(")
        val failedExport = csv.substringAfter("fun encodeAttemptWithoutReport(")
            .substringBefore("private fun StringBuilder.appendBinCalibrationEvidence()")
        assertTrue(reportExport.contains("report.connectionGeneration"))
        assertTrue(reportExport.contains("report.acquisitionGeneration"))
        assertTrue(failedExport.contains("attempt_vehicle_context"))
        assertTrue(failedExport.contains("selected_vehicle_profile"))
        assertTrue(failedExport.contains("not_an_ecu_identity_observation"))
        assertTrue(failedExport.contains("NOT_OBSERVED"))
        assertTrue(failedExport.contains("attemptContext.startedAtEpochMillis"))
        assertTrue(failedExport.contains("attemptContext.selectedVehicleVin"))
        assertTrue(failedExport.contains("identityContext != null"))
        assertTrue(failedExport.contains("identityContext.operatingSystemId"))
        assertTrue(failedExport.contains("GMLAN_IDENTITY_CONTEXT_AT_ATTEMPT_START"))
        assertTrue(failedExport.contains("connection_generation="))
        assertTrue(failedExport.contains("acquisition_generation="))
        assertTrue(failedExport.contains("NOT_CAPTURED_NO_REPORT"))
        assertTrue(failedExport.contains("transport_provenance"))
        assertTrue(failedExport.contains("transport_session_epoch=NOT_CAPTURED_NO_REPORT"))
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("state.flexFuelVatAttemptContext"))
        assertTrue(panel.contains("identity-unresolved"))
        assertTrue(panel.contains("identityContext = failedIdentity"))
    }

    @Test fun binCalibrationEvidenceKeepsIndependentHistoricalProvenance() {
        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        val helper = csv.substringAfter("private fun StringBuilder.appendBinCalibrationEvidence()")
            .substringBefore("    private fun canId(")
        assertTrue(helper.contains("qualifiedBinCalibrationParameters.forEach"))
        assertTrue(helper.contains("GmlanFlexFuelCandidateRead.REFERENCE_OS"))
        assertTrue(helper.contains("vin_not_attributed;no_ecu_session"))
        assertTrue(helper.contains("not_an_ecu_memory_address"))
        assertTrue(helper.contains("crossParameterObservation"))
        assertTrue(helper.contains('row("bin_calibration_parameter", "", referenceOsid, "", "", "", "", "",'))
        assertTrue(helper.contains('row("bin_calibration_cross_observation", "", referenceOsid, "", "", "", "", "",'))
        val reportExport = csv.substringAfter("fun encode(").substringBefore("fun encodeAttemptWithoutReport(")
        val failedExport = csv.substringAfter("fun encodeAttemptWithoutReport(")
            .substringBefore("private fun StringBuilder.appendBinCalibrationEvidence()")
        assertTrue(reportExport.contains("appendBinCalibrationEvidence()"))
        assertTrue(failedExport.contains("appendBinCalibrationEvidence()"))
        assertTrue(failedExport.contains("no_observation_report_published"))
    }


    @Test fun flexFuelVatReadUsesTheEpochCapturedBeforeItsAdmissionGuard() {
        val manager = File("../communication/src/main/java/com/camarodiag/gen5/data/obd/BluetoothObdManager.kt").readText()
        val acquisition = manager.substringAfter("suspend fun readSelectedFlexFuelVatCandidates(\n        expectedVin: String,\n        requireCurrent: () -> Unit,\n        connectionGeneration")
            .substringBefore("private suspend fun <T> withElmUdsReadSession")
        assertTrue(acquisition.contains("val epoch = transportSessionEpoch.capture()"))
        assertTrue(acquisition.contains("transportSessionEpoch.requireQueuedCurrent(epoch)"))
        assertTrue(acquisition.contains("withSelectedUdsReadSessionAtEpoch(epoch, 0x7E0,0x7E8,33"))
        assertFalse(acquisition.contains("withSelectedUdsReadSession(0x7E0,0x7E8,33"))

        val selected = manager.substringAfter("private suspend fun <T> withSelectedUdsReadSessionAtEpoch(")
            .substringBefore("Opens a VIN/profile-bound identity capture")
        assertTrue(selected.contains("transportSessionEpoch.requireCurrent(epoch)"))
        assertTrue(selected.contains("withJ2534BridgeUdsSessionAtEpoch(epoch"))
        assertTrue(selected.contains("withStnUdsSessionAtEpoch(epoch"))
        assertTrue(selected.contains("withElmUdsReadSession(epoch"))
    }

    @Test fun adapterDisconnectRetainsVatAttemptGenerationsAsHistoricalFailureContext() {
        val connection = File("src/main/java/com/camarodiag/gen5/ui/ConnectionViewModel.kt").readText()
        val disconnect = connection.substringAfter("internal fun markAdapterDisconnected(")
            .substringBefore("/** Shared revision")
        assertTrue(disconnect.contains("val retainedVatAttemptConnectionGeneration = vatBeforeDisconnect.flexFuelVatAttemptConnectionGeneration"))
        assertTrue(disconnect.contains("val retainedVatAttemptAcquisitionGeneration = vatBeforeDisconnect.flexFuelVatAttemptAcquisitionGeneration"))
        assertTrue(disconnect.contains("val retainedVatAttemptContext = vatBeforeDisconnect.flexFuelVatAttemptContext"))
        assertTrue(disconnect.contains("flexFuelVatAttemptContext = retainedVatAttemptContext"))
        assertTrue(disconnect.contains("if (vatWasReading || retainedVatReport != null || retainedVatReadFailed)"))
        assertTrue(disconnect.contains("flexFuelVatAttemptConnectionGeneration = retainedVatAttemptConnectionGeneration"))
        assertTrue(disconnect.contains("flexFuelVatAttemptAcquisitionGeneration = retainedVatAttemptAcquisitionGeneration"))

        val calibration = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val invalidation = calibration.substringAfter("fun invalidateGmlanIdentity()")
            .substringBefore("fun clearFuelAcquisition()")
        assertTrue(invalidation.contains("flexFuelVatAttemptConnectionGeneration = null"))
        assertTrue(invalidation.contains("flexFuelVatAttemptAcquisitionGeneration = null"))
        assertTrue(invalidation.contains("flexFuelVatAttemptContext = null"))

        // A connection-generation transition invalidates live identity but keeps
        // the retained VAT report's own attempt provenance for historical export.
        val transition = connection.substringAfter("internal fun nextConnectionGeneration(): Long")
            .substringBefore("private fun connectWithResult(")
        assertTrue(transition.contains("val retainedVatAttemptConnectionGeneration = vatBeforeTransition.flexFuelVatAttemptConnectionGeneration"))
        assertTrue(transition.contains("val retainedVatAttemptAcquisitionGeneration = vatBeforeTransition.flexFuelVatAttemptAcquisitionGeneration"))
        assertTrue(transition.contains("val retainedVatAttemptContext = vatBeforeTransition.flexFuelVatAttemptContext"))
        assertTrue(transition.contains("flexFuelVatAttemptContext = retainedVatAttemptContext"))
        assertTrue(transition.contains("flexFuelVatAttemptConnectionGeneration = retainedVatAttemptConnectionGeneration"))
        assertTrue(transition.contains("flexFuelVatAttemptAcquisitionGeneration = retainedVatAttemptAcquisitionGeneration"))

        val main = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val loss = main.substringAfter("internal fun reportConnectionLoss(error: Throwable)")
            .substringBefore("// Observe the actual coroutine reservation")
        assertTrue(loss.contains("val retainedVatAttemptContext = vatBeforeLoss.flexFuelVatAttemptContext"))
        assertTrue(loss.contains("retainedVatAttemptContext != null"))
        assertTrue(loss.contains("flexFuelVatAttemptContext = retainedVatAttemptContext"))
    }


    @Test fun historicalVatReportIsNotExportedAsANoReportFailureForItsOwnAttempt() {
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        assertTrue(panel.contains("val latestVatAttemptHasReport = state.flexFuelVatRead?.let { report ->"))
        assertTrue(panel.contains("state.flexFuelVatAttemptConnectionGeneration != null"))
        assertTrue(panel.contains("report.connectionGeneration == state.flexFuelVatAttemptConnectionGeneration"))
        assertTrue(panel.contains("report.acquisitionGeneration == state.flexFuelVatAttemptAcquisitionGeneration"))
        assertEquals(3, Regex("latestAttemptConnectionGeneration = state.flexFuelVatAttemptConnectionGeneration")
            .findAll(panel).count())
        assertTrue(panel.contains("!latestVatAttemptHasReport"))
        assertEquals(3, Regex("latestAttemptAcquisitionGeneration = state.flexFuelVatAttemptAcquisitionGeneration")
            .findAll(panel).count())

        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        assertTrue(csv.contains("report.acquisitionGeneration == latestAttemptAcquisitionGeneration"))
        assertTrue(csv.contains("report.connectionGeneration == latestAttemptConnectionGeneration"))
        assertTrue(csv.contains("latest_attempt_connection_generation="))
        assertTrue(csv.contains("val reportIsCurrentAttempt = isLatestAttempt && reportBelongsToLatestAttempt"))
        assertTrue(csv.contains("LATEST_ATTEMPT_REPORT_RETAINED_AS_HISTORICAL"))
        assertTrue(csv.contains("report_matches_latest_attempt="))
    }

    @Test fun ecuIdentityExportPreservesPinnedOsidBaselineAsSeparateHistoricalEvidence() {
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val export = model.substringAfter("fun exportEcuIdentification(fileName: String)")
            .substringBefore("Reads and decodes one read-only Camaro signal")
        val workspace = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        assertTrue(workspace.contains("fuelOsIdentityBaseline != null"))
        assertTrue(model.contains("state.fuelOsIdentityBaseline?.identity?.vin == selectedVin"))
        assertTrue(export.contains("val baselineOsCapture = observation.fuelOsIdentityBaseline?.takeIf"))
        assertTrue(export.contains("it.identity.vin == expectedVin"))
        assertTrue(export.contains("latest.fuelOsIdentityBaseline == observation.fuelOsIdentityBaseline"))
        assertTrue(export.contains("latest.fuelOsIdentityCurrent == observation.fuelOsIdentityCurrent"))
        assertTrue(export.contains("gmlanOperatingSystemEvidence"))
        assertTrue(export.contains("PINNED_HISTORICAL_BASELINE"))
        assertTrue(export.contains("CURRENT_CAPTURE"))
        assertTrue(export.contains("compareOperatingSystem("))
        assertTrue(export.contains("val retainedOsCapture"))
        assertTrue(export.contains("hasCurrentFlexFuelOperatingSystemRoute(it)"))
        assertTrue(export.contains("val historicalOsCapture"))
        assertTrue(export.contains("historicalCapture"))
        assertTrue(export.contains("CURRENT_ROUTE_MATCHED"))
        assertTrue(export.contains("BASELINE_AND_CURRENT_SAME_CAPTURE"))
        assertTrue(export.contains("currentOsCapture == null || hasCurrentFlexFuelOperatingSystemRoute(currentOsCapture)"))
        assertTrue(export.contains("latest.fuelOsIdentityBaseline == observation.fuelOsIdentityBaseline &&"))
        for (field in listOf(
            "capturedAtUtcMillis", "connectionGeneration", "acquisitionGeneration",
            "transportSessionEpoch", "adapterHardwareId", "protocolNumber",
            "requestCanId", "responseCanId", "extendedCanId"
        )) assertTrue("Missing OSID capture provenance: $field", export.contains(field))
        assertTrue(export.contains("comparisonScope"))
        assertTrue(export.contains("OSID_ONLY"))
        assertTrue(export.contains("activationVerified"))
        assertTrue(export.contains("firmwareCompatibilityValidated"))
    }

    @Test fun noReportVatExportKeepsPriorIdentityOnlyWithMatchingCaptureProvenance() {
        val screen = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val panel = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelIdentityAuditPanel.kt").readText()
        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        assertTrue(screen.contains("identityCaptureAtAttemptStart: Lfx2012IdentityComparison.OperatingSystemCapture? = null"))
        assertTrue(screen.contains("identityObservationPresentAtAttemptStart: Boolean = false"))
        val acquisition = model.substringAfter("fun readFlexFuelVatCandidates()")
            .substringBefore("fun readGmlanIdentification()")
        assertTrue(acquisition.contains("beforeRead.fuelOsIdentityCurrent?.takeIf"))
        assertTrue(acquisition.contains("capture.identity == beforeRead.gmlanIdentity"))
        assertTrue(acquisition.contains("capture.connectionGeneration == connection"))
        assertTrue(acquisition.contains("capture.routeMetadata == routeMetadataAtAttemptStart"))
        assertTrue(acquisition.contains("identityCaptureAtAttemptStart = identityCaptureAtAttemptStart"))
        assertTrue(acquisition.contains("identityObservationPresentAtAttemptStart = identityObservationPresentAtAttemptStart"))
        assertTrue(acquisition.contains("identityObservationPresentAtAttemptStart = beforeRead.gmlanIdentity != null"))
        assertTrue(panel.contains("attemptContext.identityCaptureAtAttemptStart"))
        assertFalse(panel.contains("identityContext = failedIdentity"))
        val failedExport = csv.substringAfter("fun encodeAttemptWithoutReport(")
            .substringBefore("private fun StringBuilder.appendBinCalibrationEvidence()")
        assertTrue(failedExport.contains("PARTIAL_IDENTITY_NOT_BOUND_TO_ATTEMPT_ROUTE"))
        assertTrue(failedExport.contains("GMLAN_OSID_CAPTURE_AT_ATTEMPT_START"))
        for (field in listOf(
            "capturedAtUtcMillis", "connectionGeneration", "acquisitionGeneration",
            "transportSessionEpoch", "adapterHardwareId", "protocolNumber",
            "requestCanId", "responseCanId", "extendedCanId"
        )) assertTrue("Missing prior GMLAN capture provenance: $field", failedExport.contains(field))
        assertTrue(failedExport.contains("not a VAT response, complete ECU fingerprint"))
    }

    @Test fun noReportVatExportLabelsAttemptStartRouteWithoutClaimingSessionAdmission() {
        val screen = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
        val model = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val csv = File("src/main/java/com/camarodiag/gen5/ui/FlexFuelVatCandidateCsv.kt").readText()
        assertTrue(screen.contains("routeMetadataAtAttemptStart: GmlanIdentityRouteMetadata? = null"))
        val acquisition = model.substringAfter("fun readFlexFuelVatCandidates()")
            .substringBefore("fun readGmlanIdentification()")
        assertTrue(acquisition.contains("captureGmlanIdentityRouteMetadata("))
        assertTrue(acquisition.contains("routeMetadataAtAttemptStart = routeMetadataAtAttemptStart"))
        val failedExport = csv.substringAfter("fun encodeAttemptWithoutReport(")
            .substringBefore("private fun StringBuilder.appendBinCalibrationEvidence()")
        assertTrue(failedExport.contains("attemptContext.routeMetadataAtAttemptStart?.let"))
        assertTrue(failedExport.contains("ATTEMPT_START_SNAPSHOT"))
        assertTrue(failedExport.contains("session_admission=NOT_CONFIRMED"))
        assertTrue(failedExport.contains("configured_request_can_id"))
        assertTrue(failedExport.contains("configured_response_can_id"))
        assertTrue(failedExport.contains("transport_session_epoch=NOT_CAPTURED_NO_REPORT"))
        assertTrue(failedExport.contains("does not prove session admission or ECU request transmission"))
    }


    @Test fun flexFuelEvidenceIsInvalidatedOnEveryLicenseTierOrProfileChange() {
        val main = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val access = main.substringAfter("fun setLicenseLevel(")
            .substringBefore("internal fun hasPremiumLicense()")
        val transition = access.substringAfter("else if (previous.profile != next.profile || previous.level != next.level)")
        assertTrue(access.contains("previous.level != next.level"))
        assertTrue(access.contains("previous.profile != next.profile || previous.level != next.level"))
        assertTrue(transition.contains("calibrationViewModel.invalidateCalibrationIdentity()"))
        assertTrue(transition.contains("calibrationViewModel.invalidateGmlanIdentity()"))
        assertTrue(transition.contains("invalidateFuelHistoryForConnectionChange()"))
        assertTrue(transition.contains("accessContextCleanupJobs"))
        assertTrue(transition.contains("accessContextConnectionGeneration"))
    }


    @Test fun operatingSystemBaselinePinRequiresTheSameLiveIdentityAndPhysicalRoute() {
        val source = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val helper = source.substringAfter("private fun hasCurrentFlexFuelOperatingSystemRoute(")
            .substringBefore("fun canPinFlexFuelOperatingSystemBaseline()")
        val canPin = source.substringAfter("fun canPinFlexFuelOperatingSystemBaseline()")
            .substringBefore("fun pinFlexFuelOperatingSystemBaseline()")
        val pin = source.substringAfter("fun pinFlexFuelOperatingSystemBaseline()")
            .substringBefore("fun canClearFlexFuelOperatingSystemBaseline()")
        assertTrue(helper.contains("capture.connectionGeneration != connectionAttemptGeneration"))
        assertTrue(helper.contains("captureGmlanIdentityRouteMetadata("))
        assertTrue(helper.contains(") == route"))
        assertTrue(canPin.contains("state.gmlanIdentity == current.identity"))
        assertTrue(canPin.contains("hasCurrentFlexFuelOperatingSystemRoute(current)"))
        assertTrue(pin.contains("latest.gmlanIdentity == captured.identity"))
        assertTrue(pin.contains("hasCurrentFlexFuelOperatingSystemRoute(captured)"))
    }
}
