package com.camarodiag.gen5.ui

import android.app.Application
import android.content.Context
import com.camarodiag.gen5.data.obd.DecodedUdsDtcRecord
import com.camarodiag.gen5.data.obd.UdsDtcCountReport
import com.camarodiag.gen5.data.obd.UdsDtcReport
import com.camarodiag.gen5.data.obd.EcuWriteConsentFlow
import com.camarodiag.gen5.data.obd.DoIpClientCertificateException
import com.camarodiag.gen5.data.obd.DoIpClientCertificateSelection
import com.camarodiag.gen5.data.obd.DoIpClientTls
import com.camarodiag.gen5.data.obd.DoIpMemoryBackup
import com.camarodiag.gen5.data.obd.DoIpDirectRead
import com.camarodiag.gen5.data.obd.UdsDtcFilter
import com.camarodiag.gen5.data.obd.toDiagnosticDtc
import org.json.JSONObject
import org.json.JSONArray
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import com.camarodiag.gen5.data.obd.EcuBackupManifest
import com.camarodiag.gen5.data.obd.J2534LiveMemoryBackup
import android.net.Uri
import android.provider.OpenableColumns
import com.camarodiag.gen5.R
import androidx.lifecycle.viewModelScope
import com.camarodiag.gen5.data.obd.CalibrationFileInspector
import com.camarodiag.gen5.data.obd.CalibrationFileFormat
import com.camarodiag.gen5.data.obd.CalibrationFileInspection
import com.camarodiag.gen5.data.obd.CalibrationBinaryComparer
import com.camarodiag.gen5.data.obd.EcuBackupArchive
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.data.obd.FlexFuelObdParameterPlan
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory
import com.camarodiag.gen5.data.obd.Lfx2012FuelHistoryWindow
import com.camarodiag.gen5.data.obd.Lfx2012FuelHistoryCsv
import com.camarodiag.gen5.data.obd.Lfx2012FuelHistoryExportPolicy
import com.camarodiag.gen5.data.obd.EcuExternalDumpPair
import com.camarodiag.gen5.data.obd.EcuBenchExpertPlan
import com.camarodiag.gen5.data.obd.EcuPartialWritePlanner
import com.camarodiag.gen5.data.obd.CalibrationTableCodec
import com.camarodiag.gen5.data.obd.CanTraceAnalyzer
import com.camarodiag.gen5.domain.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.io.File
import androidx.lifecycle.ViewModel

/** Byte staging buffer whose backing array can be explicitly erased after copying. */
private class WipingByteArrayOutputStream : java.io.ByteArrayOutputStream() {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}

/**
 * Reads a bounded local calibration image in cancellable chunks. The staging
 * buffer and read buffer are erased on success, failure and cancellation.
 */
internal fun readBoundedCalibrationFile(
    file: File,
    maxBytes: Long = 32L * 1024L * 1024L,
    guard: () -> Unit
): ByteArray {
    guard()
    require(maxBytes > 0 && file.isFile) { "Fichier BIN absent ou limite de lecture invalide." }
    val expectedLength = file.length()
    require(expectedLength in 1L..maxBytes) { "Image BIN vide ou supérieure à la limite locale de 32 Mio." }
    val output = WipingByteArrayOutputStream()
    val buffer = ByteArray(8192)
    try {
        var total = 0L
        file.inputStream().use { input ->
            while (true) {
                guard()
                val count = input.read(buffer)
                if (count < 0) break
                total += count.toLong()
                require(total <= maxBytes && total <= expectedLength) {
                    "Le fichier BIN a changé ou dépasse la limite de lecture."
                }
                output.write(buffer, 0, count)
            }
        }
        guard()
        require(total == expectedLength && file.length() == expectedLength) {
            "Le fichier BIN a changé pendant sa lecture."
        }
        return output.toByteArray()
    } finally {
        buffer.fill(0)
        output.wipe()
    }
}

/** Calibration menu state and operations. Shared vehicle and transport context comes from the façade. */
internal class CalibrationViewModel(archiveRoot: File, private val host: MainViewModel) : ViewModel() {
    internal val mutableWorkspace = MutableStateFlow(CalibrationWorkspaceState())
    val workspace = mutableWorkspace.asStateFlow()
    internal val mutableArchive = MutableStateFlow(FlexFuelArchiveState())
    val archive = mutableArchive.asStateFlow()

    private val _flexFuelArchive get() = mutableArchive
    private val obdManager get() = host.obdManager
    private val currentSimulationProfile get() = host.currentSimulationProfile
    private val connectionAttemptGeneration get() = host.connectionAttemptGeneration
    private val _connectionMessage get() = host._connectionMessage
    private val _modules get() = host._modules
    private val _observedStandardVin get() = host._observedStandardVin
    private fun reportConnectionLoss(error: Throwable) = host.reportConnectionLoss(error)
    private fun functionalCampaignBlocked(excludingJob: Job? = null) = host.functionalCampaignBlocked(excludingJob)
    private fun hasMatchingPhysicalCamaro() = host.hasMatchingPhysicalCamaro()
    private fun requireMatchingPhysicalCamaro() = host.requireMatchingPhysicalCamaro()
    internal val flexFuelArchiveStore = FlexFuelArchiveStore(File(archiveRoot, "flexfuel-archive-v1"))
    internal var flexFuelArchiveJob: Job? = null
        private set
    @Volatile private var flexFuelArchiveContextGeneration = 0L

    @Volatile internal var calibrationIdentityGeneration = 0L
        private set
    @Volatile internal var calibrationIdentityJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    @Volatile internal var gmlanIdentityGeneration = 0L
        private set
    @Volatile internal var gmlanIdentityJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    @Volatile internal var fuelSnapshotGeneration = 0L
        private set
    @Volatile internal var fuelSnapshotJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    private val fuelHistory = Lfx2012FuelHistoryWindow()

    fun invalidateCalibrationIdentity() {
        calibrationIdentityGeneration++
        calibrationIdentityJob?.cancel()
        // The cancelled job no longer owns the current generation, so its
        // finally block cannot be relied on to clear the physical identity.
        // Keep explicitly pinned comparison baselines, but discard every
        // observation that belonged to the invalidated transport session.
        _calibrationWorkspace.update { state ->
            state.copy(
                isReading = false,
                fuelIdentityCurrent = null,
                ecuVinResponse = "",
                physicalEcmVinMode09Matched = false,
                ecuIdentityFromSimulation = false,
                vinComparison = null,
                vinModelYear = null,
                ecuNameResponse = "",
                respondingEcuAddresses = emptyList(),
                calibrationIdResponse = "",
                cvnResponse = "",
                message = ""
            )
        }
    }
    fun invalidateGmlanIdentity() {
        gmlanIdentityGeneration++
        gmlanIdentityJob?.cancel()
        // Cancellation makes the old job's generation guard false, so its
        // finally block must not be relied on to release the busy flag or
        // clear observations tied to the invalidated physical session.
        _calibrationWorkspace.update { state ->
            state.copy(
                isGmlanReading = false,
                isFlexFuelVatReading = false,
                gmlanIdentity = null,
                gmlanIdentityTransport = null,
                flexFuelVatFailureIdentity = null,
                flexFuelVatRead = null,
                flexFuelVatAttemptConnectionGeneration = null,
                flexFuelVatAttemptAcquisitionGeneration = null,
                flexFuelVatAttemptContext = null,
                flexFuelVatReadFailed = false,
                flexFuelVatReadFromLatestAttempt = false,
                flexFuelVatFailureReason = null,
                flexFuelVatFailureDetail = null,
                gmlanIdentityFailed = false,
                fuelOsIdentityCurrent = null
            )
        }
    }
    /**
     * Invalidate the current LFX fuel acquisition as one owned state transition.
     * The cancelled job loses its generation and therefore cannot be trusted
     * to clear its own busy flag or observations from the invalidated session.
     */
    fun clearFuelAcquisition() {
        fuelSnapshotGeneration++
        fuelSnapshotJob?.cancel()
        fuelHistory.clear()
        _calibrationWorkspace.update { state ->
            state.copy(
                isFuelSnapshotReading = false,
                fuelReadOnlySnapshot = null,
                fuelHistoryCount = 0,
                fuelHistorySummary = null,
                fuelSnapshotError = "",
                fuelSnapshotCancelled = false
            )
        }
    }
    fun nextCalibrationIdentityGeneration(): Long = ++calibrationIdentityGeneration
    fun invalidateFlexFuelArchive() { flexFuelArchiveContextGeneration++; flexFuelArchiveJob?.cancel(); _flexFuelArchive.value = FlexFuelArchiveState() }
    fun cancelFlexFuelArchive() { flexFuelArchiveJob?.cancel() }

    internal fun flexFuelArchiveContext(): FlexFuelArchiveContext? {
        val owner = authenticatedAccountUid ?: return null
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (vehicle.modelYear != 2012 || vehicle.engine.rpo != "LFX" ||
            !vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) ||
            vin[9] != 'C' || !VehicleVinMatcher.isCamaroCandidate(vin)) return null
        val key = listOf(vin, vehicle.modelYear.toString(), vehicle.engine.rpo,
            vehicle.transmission.name, vehicle.market.code).joinToString("|")
        return FlexFuelArchiveContext(FlexFuelArchiveStore.Scope(owner, key), accountSessionGeneration, flexFuelArchiveContextGeneration, vehicle)
    }

    internal fun archiveContextCurrent(token: FlexFuelArchiveContext): Boolean = flexFuelArchiveContext() == token &&
            canResumeExport(token.accountGeneration, token.scope.owner) && hasPremiumLicense()

    internal fun runFlexFuelArchive(
        token: FlexFuelArchiveContext,
        cancellable: Boolean = false,
        action: suspend (FlexFuelArchiveStore.Scope, () -> Unit) -> FlexFuelArchiveOutcome?
    ) {
        if (!requirePremiumLicense() || !archiveContextCurrent(token)) return
        if (flexFuelArchiveJob?.isCompleted == false && _flexFuelArchive.value.context == token) return
        flexFuelArchiveJob?.cancel()
        val previous = _flexFuelArchive.value.takeIf { it.context == token }
        _flexFuelArchive.value = FlexFuelArchiveState(token, busy = true, entries = previous?.entries.orEmpty(),
            workingSelection = previous?.workingSelection, canCancel = cancellable)
        lateinit var job: Job
        fun guard() {
            // Cancellation and account/vehicle invalidation are independent.
            // A cancelled IO task must not publish files even if its token
            // still happens to describe the currently selected vehicle.
            job.ensureActive()
            if (!archiveContextCurrent(token)) throw CancellationException("Archive context changed")
        }
        job = calibrationScope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = withContext(Dispatchers.IO) {
                    guard()
                    val outcome = action(token.scope, ::guard)
                    guard()
                    FlexFuelArchiveState(token, entries = flexFuelArchiveStore.list(token.scope),
                        comparison = (outcome as? FlexFuelArchiveOutcome.Binary)?.comparison,
                        recovery = outcome as? FlexFuelArchiveOutcome.Recovery,
                        workingSelection = flexFuelArchiveStore.selected(token.scope, ::guard),
                        exportedPath = (outcome as? FlexFuelArchiveOutcome.Exported)?.path
                            ?: (outcome as? FlexFuelArchiveOutcome.Binary)?.receiptPath
                            ?: (outcome as? FlexFuelArchiveOutcome.Cohort)?.receiptPath,
                        integrityAudit = (outcome as? FlexFuelArchiveOutcome.Integrity)?.audit,
                        identification=outcome as? FlexFuelArchiveOutcome.Identification,
                        catalogueComparison=(outcome as? FlexFuelArchiveOutcome.CatalogueComparison)
                            ?: (outcome as? FlexFuelArchiveOutcome.CatalogueDetail)?.batch,
                        catalogueDetail=outcome as? FlexFuelArchiveOutcome.CatalogueDetail,
                        structure=outcome as? FlexFuelArchiveOutcome.Structure,
                        corroboration=outcome as? FlexFuelArchiveOutcome.Corroboration,
                        cohort=(outcome as? FlexFuelArchiveOutcome.Cohort)?.comparison)
                }
                if (flexFuelArchiveJob === job && archiveContextCurrent(token)) _flexFuelArchive.value = result
            } catch (cancelled: CancellationException) {
                // Keep the reservation until cleanup; never restore a result
                // to a replacement context. No successful export is claimed.
                if (flexFuelArchiveJob === job && archiveContextCurrent(token))
                    _flexFuelArchive.update { it.copy(busy = false, failed = !cancellable, cancelled = cancellable, canCancel = false) }
                throw cancelled
            } catch (_: Exception) {
                // A failed operation may have exposed a missing/changed file,
                // or completed a mutation before a later inventory read failed.
                // Re-read local inventory and verify selection rather than
                // republishing the previous snapshot as if still current.
                if (flexFuelArchiveJob === job && archiveContextCurrent(token)) {
                    val refreshed = try {
                        withContext(Dispatchers.IO) {
                            guard()
                            val entries=flexFuelArchiveStore.list(token.scope)
                            val selection=try {
                                flexFuelArchiveStore.selected(token.scope,::guard)
                            } catch (cancelled:CancellationException) { throw cancelled }
                            catch (_:Exception) { null }
                            guard()
                            entries to selection
                        }
                    } catch (cancelled:CancellationException) { throw cancelled }
                    catch (_:Exception) { null }
                    if (flexFuelArchiveJob === job && archiveContextCurrent(token))
                        _flexFuelArchive.value = FlexFuelArchiveState(token,
                            entries=refreshed?.first.orEmpty(),failed=true,
                            workingSelection=refreshed?.second)
                }
            } finally {
                if (flexFuelArchiveJob === job && archiveContextCurrent(token))
                    _flexFuelArchive.update { it.copy(busy = false, canCancel = false) }
            }
        }
        flexFuelArchiveJob = job
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException && flexFuelArchiveJob === job && archiveContextCurrent(token)) {
                _flexFuelArchive.update { state ->
                    if (state.context==token && state.busy) state.copy(busy=false,canCancel=false,
                        failed=!cancellable,cancelled=cancellable) else state
                }
            }
        }
        job.start()
    }

    internal fun refreshFlexFuelArchive(token: FlexFuelArchiveContext) = runFlexFuelArchive(token) { _, _ -> null }
    internal fun auditFlexFuelArchive(token: FlexFuelArchiveContext) = runFlexFuelArchive(token, cancellable = true) { scope, guard ->
            FlexFuelArchiveOutcome.Integrity(flexFuelArchiveStore.audit(scope,guard))
        }

    internal fun importFlexFuelArchive(token: FlexFuelArchiveContext, role: FlexFuelArchiveStore.Role, uri: Uri) {
        if (uri.scheme != "content") return
        runFlexFuelArchive(token) { scope, guard ->
            val resolver = host.getApplication<Application>().contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                ?: error("No binary filename")
            resolver.openInputStream(uri)?.use { input ->
                if (name.endsWith(".phz", ignoreCase = true)) {
                    flexFuelArchiveStore.importPhzMain(scope, role,
                        token.vehicle.vin.trim().uppercase(java.util.Locale.ROOT), input, guard)
                } else flexFuelArchiveStore.importBinary(scope, role, name, input, guard)
            } ?: error("Cannot open local binary or PHZ package")
            null
        }
    }

    internal fun selectFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry?) = runFlexFuelArchive(token) { scope, guard -> flexFuelArchiveStore.select(scope, entry, guard); null }
    internal fun exportFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry) = runFlexFuelArchive(token) { scope, guard ->
            val bytes = flexFuelArchiveStore.exportBytes(scope, entry, guard)
            try {
                val path = CamaroDiagExportStorage.write(host.getApplication<Application>(),
                    "CamaroDiag_local_${entry.id}.bin", "application/octet-stream",
                    category = CamaroDiagExportStorage.Category.CALIBRATIONS,
                    beforePublish = { guard() }) { target ->
                    guard()
                    target.write(bytes)
                    guard()
                }
                FlexFuelArchiveOutcome.Exported(path)
            } finally { bytes.fill(0) }
        }

    internal fun inspectFlexFuelStructure(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry) = runFlexFuelArchive(token,cancellable=true){scope,guard->
            FlexFuelArchiveOutcome.Structure(entry,flexFuelArchiveStore.inspectStructure(scope,entry,guard))
        }

    internal fun identifyFlexFuelArchive(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus) = runFlexFuelArchive(token,cancellable=true){scope,guard->
            val bytes=flexFuelArchiveStore.exportBytes(scope,entry,guard)
            try{
                val report=com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.identify(
                    corpus.assets,bytes,com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),guard)
                FlexFuelArchiveOutcome.Identification(entry,corpus,report)
            }finally{bytes.fill(0)}
        }

    internal fun compareFlexFuelCatalogue(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,family:String) {
        if(family !in setOf("E39","E39A"))return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val bytes=flexFuelArchiveStore.exportBytes(scope,entry,guard)
            try{
                require(bytes.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX)
                val report=com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.identify(
                    corpus.assets,bytes,com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),guard)
                val candidates=report.batch(family)
                require(candidates.comparisonCandidates.isNotEmpty())
                val client=com.camarodiag.gen5.knowledge.KnowledgeSyncClient(
                    com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(token.scope.owner),
                    com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(host.getApplication<Application>(),token.scope.owner))
                val compared=client.compareCandidates(corpus,candidates,bytes,guard)
                FlexFuelArchiveOutcome.CatalogueComparison(entry,corpus,family,compared)
            }finally{bytes.fill(0)}
        }
    }

    internal fun detailFlexFuelCatalogue(token:FlexFuelArchiveContext,
        batch:FlexFuelArchiveOutcome.CatalogueComparison,
        lead:com.camarodiag.gen5.knowledge.KnowledgeAssetAnalysis.ComparisonCandidate) {
        val current=_flexFuelArchive.value
        if(current.context!=token||current.catalogueComparison!==batch||current.busy)return
        val attempted=batch.report.groups.flatMap{it.ranked+it.unranked}
        if(attempted.none{it.lead==lead&&it.comparison!=null})return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val bytes=flexFuelArchiveStore.exportBytes(scope,batch.entry,guard)
            try{
                require(bytes.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX)
                val identified=com.camarodiag.gen5.knowledge.FlexFuelArchiveKnowledge.identify(
                    batch.corpus.assets,bytes,com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle),guard)
                require(identified.detailedCandidate(batch.family,lead.bindingId,lead.referenceId)==lead)
                val client=com.camarodiag.gen5.knowledge.KnowledgeSyncClient(
                    com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(token.scope.owner),
                    com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(host.getApplication<Application>(),token.scope.owner))
                val result=client.compareAssetDetailed(lead.bindingId,batch.corpus,bytes,guard)
                val previous=attempted.single{it.lead==lead}.comparison!!
                require(result.referenceSize==previous.referenceSize&&result.observedSize==previous.observedSize&&
                    result.changedBytes==previous.changedBytes&&result.changedRanges==previous.changedRanges&&
                    result.identical==previous.identical)
                val sources=batch.corpus.assets.references.single{it.id==lead.referenceId}.sourceIds
                val evidence=com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.comparison(result,sources)
                FlexFuelArchiveOutcome.CatalogueDetail(batch,lead,evidence)
            }finally{bytes.fill(0)}
        }
    }

    internal fun corroborateFlexFuelArchive(token:FlexFuelArchiveContext,entry:FlexFuelArchiveStore.Entry,
        corpus:com.camarodiag.gen5.knowledge.KnowledgeCorpus,
        selection:com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.Selection) = runFlexFuelArchive(token,cancellable=true){scope,guard->
            val context=com.camarodiag.gen5.knowledge.knowledgeContext(token.vehicle)
            require(selection in com.camarodiag.gen5.knowledge.KnowledgeTableCorroboration.selections(corpus.assets,context))
            val bytes=flexFuelArchiveStore.exportBytes(scope,entry,guard)
            try{
                require(bytes.size<=com.camarodiag.gen5.knowledge.KnowledgeAssetDownload.MOBILE_MAX)
                val client=com.camarodiag.gen5.knowledge.KnowledgeSyncClient(
                    com.camarodiag.gen5.knowledge.IndependentKnowledgeReleaseAccess(token.scope.owner),
                    com.camarodiag.gen5.knowledge.RemoteKnowledgeStore(host.getApplication<Application>(),token.scope.owner))
                val result=client.corroborateTablesForFamily(corpus,bytes,context,selection.fuel,selection.family,guard)
                FlexFuelArchiveOutcome.Corroboration(entry,corpus,selection,result)
            }finally{bytes.fill(0)}
        }

    internal fun compareFlexFuelCohort(token:FlexFuelArchiveContext,reference:FlexFuelArchiveStore.Entry,
        candidates:List<FlexFuelArchiveStore.Entry>) = runFlexFuelArchive(token,cancellable=true){scope,guard->
            FlexFuelArchiveOutcome.Cohort(flexFuelArchiveStore.compareCohort(scope,reference,candidates.toList(),guard))
        }

    internal fun compareFlexFuelArchive(token: FlexFuelArchiveContext,
        reference: FlexFuelArchiveStore.Entry, candidate: FlexFuelArchiveStore.Entry) = runFlexFuelArchive(token, cancellable = true) { scope, guard -> FlexFuelArchiveOutcome.Binary(flexFuelArchiveStore.compare(scope, reference, candidate, guard)) }
    internal fun exportFlexFuelComparison(token:FlexFuelArchiveContext,expected:FlexFuelArchiveStore.Compared) {
        val state=_flexFuelArchive.value
        if(state.context!=token||state.busy||state.failed||state.cancelled||state.comparison!==expected)return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val actual=flexFuelArchiveStore.compare(scope,expected.reference,expected.candidate,guard)
            check(actual.result==expected.result && actual.experimentalLayout==expected.experimentalLayout &&
                actual.alignedLfx2012==expected.alignedLfx2012 &&
                actual.sameLengthLfx2012==expected.sameLengthLfx2012 &&
                actual.crossOsFlexFuel==expected.crossOsFlexFuel)
            val receipt=FlexFuelComparisonReceipt.encode(actual,System.currentTimeMillis())
                .toString(2).toByteArray(Charsets.UTF_8)
            val path=CamaroDiagExportStorage.write(host.getApplication<Application>(),
                "CamaroDiag_FlexFuel_binary_comparison.json","application/json",
                category=CamaroDiagExportStorage.Category.REPORTS,beforePublish=guard){output->
                guard()
                output.write(receipt)
                guard()
            }
            FlexFuelArchiveOutcome.Binary(actual,path)
        }
    }

    internal fun exportFlexFuelCohort(token:FlexFuelArchiveContext,expected:FlexFuelArchiveStore.ComparedCohort) {
        val state=_flexFuelArchive.value
        if(state.context!=token||state.busy||state.failed||state.cancelled||state.cohort!==expected)return
        runFlexFuelArchive(token,cancellable=true){scope,guard->
            val actual=flexFuelArchiveStore.compareCohort(scope,expected.reference,expected.candidates,guard)
            check(actual.result==expected.result && actual.candidates==expected.candidates &&
                actual.experimentalLayouts==expected.experimentalLayouts)
            val receipt=FlexFuelComparisonReceipt.encodeCohort(actual,System.currentTimeMillis())
                .toString(2).toByteArray(Charsets.UTF_8)
            val path=CamaroDiagExportStorage.write(host.getApplication<Application>(),
                "CamaroDiag_FlexFuel_cohort_comparison.json","application/json",
                category=CamaroDiagExportStorage.Category.REPORTS,beforePublish=guard){output->
                guard()
                output.write(receipt)
                guard()
            }
            FlexFuelArchiveOutcome.Cohort(actual,path)
        }
    }

    internal fun cancelFlexFuelArchiveComparison(token: FlexFuelArchiveContext) {
        val current=_flexFuelArchive.value
        if(current.context==token && current.busy && current.canCancel && archiveContextCurrent(token)) {
            _flexFuelArchive.update { it.copy(canCancel=false) }
            flexFuelArchiveJob?.cancel()
        }
    }

    internal fun correlateFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry,
        baseAddress: Long, region: com.camarodiag.gen5.data.obd.EcuBackupCoverage.Region,
        expectedReceipt: FlexFuelArchiveOutcome.Recovery? = null) {
        if (expectedReceipt != null && (_flexFuelArchive.value.context != token ||
                _flexFuelArchive.value.recovery !== expectedReceipt ||
                expectedReceipt.entry != entry || expectedReceipt.result.baseAddress != baseAddress ||
                expectedReceipt.result.region != region)) return
        val state = _calibrationWorkspace.value
        val identity = state.physicalRecoveryIdentity ?: return
        val source = state.physicalRecoveryFolderUri ?: return
        val report = state.physicalRecoveryResult ?: return
        val vin = token.vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!report.verified || identity.vin != vin ||
            identity.family.uppercase(java.util.Locale.ROOT) !in setOf("E39", "E39A")) return
        fun evidenceCurrent(): Boolean {
            val current = _calibrationWorkspace.value
            return archiveContextCurrent(token) && current.physicalRecoveryIdentity == identity &&
                current.physicalRecoveryFolderUri == source && current.physicalRecoveryResult === report &&
                !current.physicalRecoveryReading
        }
        runFlexFuelArchive(token) { scope, guard ->
            guard()
            check(evidenceCurrent())
            val app = host.getApplication<Application>()
            val fresh = PhysicalRecoveryFolder.inspect(app.contentResolver, source, app.cacheDir, identity, ::evidenceCurrent)
            com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.requireSameVerifiedEvidence(report, fresh)
            fun verifyCurrent() { guard(); check(evidenceCurrent()) }
            val outcome = flexFuelArchiveStore.correlate(scope, entry, baseAddress, region, fresh, ::verifyCurrent)
            if (expectedReceipt == null) outcome else {
                // A delayed export dialog must not substitute newer evidence
                // for the report the operator originally selected.
                check(outcome.entry == expectedReceipt.entry && outcome.result == expectedReceipt.result)
                val bytes = FlexFuelRecoveryReceipt.encode(outcome, fresh, System.currentTimeMillis())
                    .toString(2).toByteArray(Charsets.UTF_8)
                val path = CamaroDiagExportStorage.write(app,
                    "CamaroDiag_FlexFuel_recovery_comparison.json", "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = ::verifyCurrent) { output ->
                    verifyCurrent()
                    output.write(bytes)
                    verifyCurrent()
                }
                outcome.copy(receiptPath = path)
            }
        }
    }

    internal fun deleteFlexFuelArchive(token: FlexFuelArchiveContext, entry: FlexFuelArchiveStore.Entry) = runFlexFuelArchive(token) { scope, guard -> flexFuelArchiveStore.delete(scope, entry, guard); null }
    fun canReadPhysicalFuelSurvey(): Boolean = obdManager.isPhysicalFuelSurveyAvailable()
    /** Live SAE fuel survey admission for the supported LFX 2012–2015 range.
     * This grants read-only PID acquisition only; it is not FlexFuel activation evidence. */
    fun canReadLfxFuelSurvey(): Boolean {
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        val state = _calibrationWorkspace.value
        return Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, vin) &&
            hasPremiumLicense() && !functionalCampaignBlocked() &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode &&
            obdManager.isPhysicalFuelSurveyAvailable() &&
            !state.isReading && !state.isGmlanReading && !state.isFuelSnapshotReading &&
            !hasPendingFuelSnapshotCleanup() && !state.isJ2534BridgeConnecting &&
            !state.isJ2534MemoryCapturing && !state.isUdsReading && !state.doIpReading &&
            !state.doIpGatewayReading && !state.isObdbSignalReading
    }

    /** A cancelled acquisition keeps the transport reserved until its coroutine has released it. */
    private fun hasPendingFuelSnapshotCleanup(): Boolean = fuelSnapshotJob?.isCompleted == false

    /** The export controls must mirror the same license and immutable-window policy as the action. */
    fun canExportLfx2012FuelHistory(pinnedComparison: Boolean = false): Boolean {
        val vehicle = _vehicle.value
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val generation = fuelSnapshotGeneration
        val profile = currentSimulationProfile
        if (!isCurrentAccountGeneration(account) || !hasPremiumLicense() ||
            functionalCampaignBlocked() || currentSimulationProfile != profile ||
            obdManager.isSimulationActive || obdManager.isDemoMode ||
            connectionAttemptGeneration != connection || fuelSnapshotGeneration != generation ||
            _vehicle.value != vehicle) return false
        val state = _calibrationWorkspace.value
        val exportSnapshot = fuelHistory.snapshotForExport(pinnedComparison)
        val captured = exportSnapshot.samples
        if (!Lfx2012FuelHistoryExportPolicy.canPublish(
                captured, captured, state.isFuelSnapshotReading
            ) || !fuelHistory.matchesExportSnapshot(exportSnapshot, pinnedComparison)) return false
        val expectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        val expectedSession = "account-$account-connection-$connection"
        return Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, expectedVin) &&
            expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            captured.all { it.identity.vin == expectedVin && it.identity.sessionId == expectedSession } &&
            isCurrentAccountGeneration(account) && currentSimulationProfile == profile &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode &&
            connectionAttemptGeneration == connection && fuelSnapshotGeneration == generation &&
            _vehicle.value == vehicle && hasPremiumLicense() &&
            !functionalCampaignBlocked()
    }

    fun readLfx2012FuelSnapshot() {
        if (!requirePremiumLicense()) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = _connectionMessage.value.orEmpty(), fuelSnapshotCancelled = false) }
            return
        }
        val vehicle = _vehicle.value
        val expectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, expectedVin)) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = localizedContext.getString(R.string.flexfuel_lfx2012_profile_required), fuelSnapshotCancelled = false) }
            return
        }
        val beforeRead = _calibrationWorkspace.value
        if (functionalCampaignBlocked() || beforeRead.isReading || beforeRead.isGmlanReading ||
            beforeRead.isJ2534BridgeConnecting || beforeRead.isJ2534MemoryCapturing ||
            beforeRead.isFuelSnapshotReading || hasPendingFuelSnapshotCleanup() ||
            beforeRead.isUdsReading || beforeRead.doIpReading ||
            beforeRead.doIpGatewayReading || beforeRead.isObdbSignalReading) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = localizedContext.getString(R.string.can_sniffer_busy), fuelSnapshotCancelled = false) }
            return
        }
        if (!canReadPhysicalFuelSurvey()) {
            _calibrationWorkspace.update { it.copy(fuelSnapshotError = localizedContext.getString(R.string.flexfuel_lfx2012_channel_required), fuelSnapshotCancelled = false) }
            return
        }
        if (_calibrationWorkspace.value.isFuelSnapshotReading) return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val generation = ++fuelSnapshotGeneration
        val profile = currentSimulationProfile
        fun contextCurrent() = isCurrentAccountGeneration(account) &&
            currentSimulationProfile == profile && !obdManager.isSimulationActive &&
            !obdManager.isDemoMode &&
            generation == fuelSnapshotGeneration &&
            connection == connectionAttemptGeneration &&
            _vehicle.value == vehicle && hasPremiumLicense()
        // Retain only the prior verified sample from this context for a
        // manual cancellation. Never publish it after identity or link loss.
        val previousSnapshot = _calibrationWorkspace.value.fuelReadOnlySnapshot
            ?.takeIf { it.verifiedVin == expectedVin && it.verifiedResponder != null }
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isFuelSnapshotReading = true, fuelReadOnlySnapshot = null,
            fuelSnapshotError = "", fuelSnapshotCancelled = false
        )
        fuelSnapshotJob = calibrationScope.launch {
            val ownJob = coroutineContext[Job]
            fun current() = contextCurrent() && !functionalCampaignBlocked(ownJob)
            try {
                if (!current()) return@launch
                check(canReadPhysicalFuelSurvey()) {
                    localizedContext.getString(R.string.flexfuel_lfx2012_channel_required)
                }
                fun guard() { if (!current()) throw CancellationException("Fuel acquisition context changed") }
                // Bind automatic J2534 discovery to the same transport epoch as this read.
                // A manual J2534 profile and every non-J2534 transport intentionally carry no auto proof.
                val j2534RouteAtStart = obdManager.captureGmlanIdentityRouteMetadata()
                    ?.takeIf { it.transportKind == "J2534_BRIDGE" }
                val j2534DiscoveryAtStart = j2534RouteAtStart?.let {
                    obdManager.captureJ2534ProfileDiscoveryEvidence()
                }
                val j2534DiscoveryEpoch = j2534DiscoveryAtStart?.let {
                    j2534RouteAtStart?.transportSessionEpoch
                }
                val survey = withContext(Dispatchers.IO) {
                    obdManager.readPhysicalFuelSurvey(expectedVin, ::guard)
                }
                guard()
                if (j2534RouteAtStart != null) {
                    check(obdManager.captureGmlanIdentityRouteMetadata() == j2534RouteAtStart &&
                        obdManager.captureJ2534ProfileDiscoveryEvidence() == j2534DiscoveryAtStart) {
                        "J2534 transport session changed during FlexFuel acquisition"
                    }
                }
                val captured = Lfx2012FuelReadOnly.inspectVerified(survey, expectedVin, System.currentTimeMillis())
                // Serialize publishing a completed physical read with vehicle/
                // connection changes on the UI dispatcher. Otherwise the VIN
                // could change between the IO-thread guard and history append.
                withContext(Dispatchers.Main) {
                    if (current() && captured.verifiedVin == expectedVin) {
                        _observedStandardVin.value = expectedVin
                        val validVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
                            .takeIf { it.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) }
                        val historySummary = if (validVin != null) {
                            fuelHistory.append(
                                Lfx2012FuelSessionHistory.SessionIdentity(
                                    validVin, "account-$account-connection-$connection",
                                    captured.source, captured.verifiedResponder,
                                    j2534DiscoveryAtStart.takeIf { captured.source == Lfx2012FuelReadOnly.Source.J2534 },
                                    j2534DiscoveryEpoch.takeIf { j2534DiscoveryAtStart != null &&
                                        captured.source == Lfx2012FuelReadOnly.Source.J2534 }
                                ), captured
                            )
                        } else null
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            isFuelSnapshotReading = false,
                            fuelReadOnlySnapshot = captured,
                            fuelHistoryCount = historySummary?.count ?: 0,
                            fuelHistorySummary = historySummary,
                            fuelSnapshotError = "", fuelSnapshotCancelled = false
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(fuelReadOnlySnapshot = previousSnapshot,
                        fuelSnapshotError = localizedContext.getString(R.string.flexfuel_lfx2012_cancelled), fuelSnapshotCancelled = true)
                }
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    if (current()) _calibrationWorkspace.value =
                        _calibrationWorkspace.value.copy(
                            isFuelSnapshotReading = false,
                            fuelReadOnlySnapshot = null,
                            fuelSnapshotError = error.message.orEmpty().trim()
                                .ifBlank { localizedContext.getString(R.string.flexfuel_lfx2012_read_error_unknown) }
                                .take(180),
                            fuelSnapshotCancelled = false
                        )
                }
            } finally {
                // Busy-state ownership is the acquisition generation, not the
                // full capability predicate: license expiry or a mode change
                // can invalidate publication without running session teardown.
                // A stale job must never clear a successor acquisition's flag.
                _calibrationWorkspace.update { latest ->
                    if (generation == fuelSnapshotGeneration && latest.isFuelSnapshotReading)
                        latest.copy(isFuelSnapshotReading = false)
                    else latest
                }
            }
        }
    }

    fun canPinLfx2012FuelReference(): Boolean {
        if (!hasPremiumLicense() || functionalCampaignBlocked() ||
            obdManager.isSimulationActive || obdManager.isDemoMode ||
            !canReadPhysicalFuelSurvey() || fuelSnapshotJob?.isCompleted == false) return false
        val state = _calibrationWorkspace.value
        if (state.isFuelSnapshotReading || state.fuelSnapshotError.isNotBlank() ||
            state.isReading || state.isGmlanReading || state.isJ2534BridgeConnecting ||
            state.isJ2534MemoryCapturing ||
            state.isUdsReading || state.doIpReading || state.doIpGatewayReading ||
            state.isObdbSignalReading) return false
        val sample = state.fuelReadOnlySnapshot ?: return false
        val history = state.fuelHistorySummary ?: return false
        val selected = _vehicle.value
        val vin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
        return Lfx2012FuelReadOnly.isFuelSurveyProfile(selected.modelYear, selected.engine.rpo, vin) &&
            sample.verifiedVin == vin && history.session.vin == vin &&
            history.session.sessionId == "account-$accountSessionGeneration-connection-$connectionAttemptGeneration" &&
            history.session.source == sample.source && history.session.responder == sample.verifiedResponder &&
            sample.hasReportedFuelData && history.pinnedReferenceAtUtcMillis != sample.observedAtUtcMillis
    }

    fun pinLfx2012FuelReference() {
        if (!canPinLfx2012FuelReference()) return
        val snapshot = _calibrationWorkspace.value
        val sample = snapshot.fuelReadOnlySnapshot ?: return
        val history = snapshot.fuelHistorySummary ?: return
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val expectedSession = "account-$account-connection-$connection"
        val generation = fuelSnapshotGeneration
        val profile = currentSimulationProfile
        fun contextCurrent(): Boolean {
            val latest = _calibrationWorkspace.value
            return account == accountSessionGeneration &&
                connection == connectionAttemptGeneration && generation == fuelSnapshotGeneration &&
                vehicle == _vehicle.value && profile == currentSimulationProfile &&
                hasPremiumLicense() && !functionalCampaignBlocked() &&
                !obdManager.isSimulationActive && !obdManager.isDemoMode &&
                // Pinning is allowed only while the same physical route is still
                // available; the initial UI predicate alone can become stale
                // between rendering and dispatching this action.
                canReadPhysicalFuelSurvey() && fuelSnapshotJob?.isCompleted != false &&
                Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, vin) &&
                sample.verifiedVin == vin && sample.hasReportedFuelData &&
                history.session.vin == vin && history.session.sessionId == expectedSession &&
                history.session.source == sample.source &&
                history.session.responder == sample.verifiedResponder &&
                latest.fuelReadOnlySnapshot == sample && latest.fuelHistorySummary == history &&
                latest.fuelSnapshotError.isBlank() &&
                !latest.isReading && !latest.isGmlanReading && !latest.isFuelSnapshotReading &&
                !latest.isJ2534BridgeConnecting && !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading
        }
        if (!contextCurrent()) return
        val pinned = fuelHistory.pinLatest(history.session, sample.observedAtUtcMillis) ?: return
        // A transport/account/vehicle invalidation may clear the history while
        // this action is being dispatched. Never republish its old summary.
        _calibrationWorkspace.update { latest ->
            if (contextCurrent() && latest.fuelReadOnlySnapshot == sample &&
                latest.fuelHistorySummary == history && !latest.isReading && !latest.isGmlanReading &&
                !latest.isFuelSnapshotReading &&
                !latest.isJ2534BridgeConnecting && !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading)
                latest.copy(fuelHistorySummary = pinned)
            else latest
        }
    }

    fun canClearLfx2012FuelReference(): Boolean {
        val state = _calibrationWorkspace.value
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        val sessionId = "account-$accountSessionGeneration-connection-$connectionAttemptGeneration"
        val history = state.fuelHistorySummary ?: return false
        // Clearing a pinned reference is a history operation, not a new ECU
        // read. A later negative/failed survey may clear the latest snapshot
        // while leaving the same verified session history and pin intact.
        return hasPremiumLicense() && !functionalCampaignBlocked() &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode &&
            fuelSnapshotJob?.isCompleted != false &&
            Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, vin) &&
            history.session.vin == vin && history.session.sessionId == sessionId &&
            history.pinnedReferenceAtUtcMillis != null && history.count > 0 &&
            !state.isFuelSnapshotReading && !state.isReading && !state.isGmlanReading &&
            !state.isJ2534BridgeConnecting && !state.isJ2534MemoryCapturing &&
            !state.isUdsReading && !state.doIpReading &&
            !state.doIpGatewayReading && !state.isObdbSignalReading
    }

    fun clearLfx2012FuelReference() {
        if (!canClearLfx2012FuelReference()) return
        val snapshot = _calibrationWorkspace.value
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val generation = fuelSnapshotGeneration
        val profile = currentSimulationProfile
        val previousSummary = snapshot.fuelHistorySummary ?: return
        val pinnedTimestamp = previousSummary.pinnedReferenceAtUtcMillis ?: return
        val expectedSession = "account-$account-connection-$connection"
        fun contextCurrent(): Boolean {
            val latest = _calibrationWorkspace.value
            return account == accountSessionGeneration &&
                connection == connectionAttemptGeneration && generation == fuelSnapshotGeneration &&
                vehicle == _vehicle.value && profile == currentSimulationProfile && hasPremiumLicense() &&
                !functionalCampaignBlocked() && !obdManager.isSimulationActive && !obdManager.isDemoMode &&
                fuelSnapshotJob?.isCompleted != false &&
                Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, vin) &&
                previousSummary.session.vin == vin &&
                previousSummary.session.sessionId == expectedSession &&
                previousSummary.pinnedReferenceAtUtcMillis == pinnedTimestamp &&
                previousSummary.count > 0 && latest.fuelHistorySummary == previousSummary &&
                !latest.isReading && !latest.isGmlanReading && !latest.isFuelSnapshotReading &&
                !latest.isJ2534BridgeConnecting && !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading
        }
        if (!contextCurrent()) return
        // The latest sample remains in the bounded history even when the
        // UI's current snapshot was cleared by a later failed survey. Match
        // that exact history endpoint so a stale action cannot clear a newer pin.
        val report = fuelHistory.clearReference(
            previousSummary.session, previousSummary.endedAtUtcMillis
        ) ?: return
        _calibrationWorkspace.update { latest ->
            if (contextCurrent() && latest.fuelHistorySummary == previousSummary &&
                !latest.isReading && !latest.isGmlanReading && !latest.isFuelSnapshotReading &&
                !latest.isJ2534BridgeConnecting && !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading)
                latest.copy(fuelHistorySummary = report)
            else latest
        }
    }

    fun stopLfx2012FuelSnapshot() {
        fuelSnapshotJob?.cancel()
    }

    fun exportLfx2012FuelHistory(fileName: String,pinnedComparison:Boolean=false) {
        if (!requirePremiumLicense()) return
        val vehicle = _vehicle.value
        val expectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!Lfx2012FuelReadOnly.isFuelSurveyProfile(vehicle.modelYear, vehicle.engine.rpo, expectedVin)) {
            _calibrationWorkspace.update {
                it.copy(message = localizedContext.getString(R.string.flexfuel_lfx2012_profile_required))
            }
            return
        }
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val generation = fuelSnapshotGeneration
        val profile = currentSimulationProfile
        // Capture the selected rows, aggregate evidence and pinned marker atomically.
        val exportSnapshot = fuelHistory.snapshotForExport(pinnedComparison)
        val observed = exportSnapshot.samples
        val evidenceSamples = exportSnapshot.evidenceSamples
        val pinnedReferenceAtUtcMillis = exportSnapshot.pinnedReferenceAtUtcMillis
        val decision = if (!fuelHistory.matchesExportSnapshot(exportSnapshot, pinnedComparison))
            Lfx2012FuelHistoryExportPolicy.Decision.CHANGED
        else Lfx2012FuelHistoryExportPolicy.evaluate(
            observed, observed, _calibrationWorkspace.value.isFuelSnapshotReading
        )
        if (decision != Lfx2012FuelHistoryExportPolicy.Decision.READY) {
            val message = when (decision) {
                Lfx2012FuelHistoryExportPolicy.Decision.READING -> R.string.fuel_history_export_reading
                Lfx2012FuelHistoryExportPolicy.Decision.EMPTY -> R.string.fuel_history_export_empty
                Lfx2012FuelHistoryExportPolicy.Decision.UNVERIFIED -> R.string.fuel_history_export_unverified
                Lfx2012FuelHistoryExportPolicy.Decision.CHANGED -> R.string.fuel_history_export_changed
                else -> R.string.flexfuel_lfx2012_history_failed
            }
            _calibrationWorkspace.update { it.copy(message = localizedContext.getString(message)) }
            return
        }
        val expectedSession = "account-$account-connection-$connection"
        fun current() = isCurrentAccountGeneration(account) &&
            currentSimulationProfile == profile && !obdManager.isSimulationActive &&
            !obdManager.isDemoMode && !functionalCampaignBlocked() &&
            connectionAttemptGeneration == connection && fuelSnapshotGeneration == generation &&
            _vehicle.value == vehicle && hasPremiumLicense() &&
            Lfx2012FuelReadOnly.isFuelSurveyProfile(
                vehicle.modelYear, vehicle.engine.rpo, expectedVin
            ) && expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            observed.all { it.identity.vin == expectedVin && it.identity.sessionId == expectedSession } &&
            evidenceSamples.all { it.identity.vin == expectedVin && it.identity.sessionId == expectedSession } &&
            fuelHistory.matchesExportSnapshot(exportSnapshot, pinnedComparison) &&
            Lfx2012FuelHistoryExportPolicy.canPublish(
                observed, observed,
                _calibrationWorkspace.value.isFuelSnapshotReading
            )
        calibrationScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                check(observed.isNotEmpty()) { "No fuel observations to export" }
                check(observed.all {
                    it.identity.vin == expectedVin &&
                        it.identity.sessionId == "account-$account-connection-$connection"
                }) { "Fuel history session no longer matches the selected vehicle" }
                val path = CamaroDiagExportStorage.write(
                    host.getApplication<Application>(), fileName, "text/csv",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = { check(current()) }
                ) { stream ->
                    java.io.OutputStreamWriter(stream, Charsets.UTF_8).apply {
                        // Every export retains raw OBD replies and decoded-byte provenance.
                        Lfx2012FuelHistoryCsv.exportDetailed(observed,this,pinnedReferenceAtUtcMillis,evidenceSamples)
                        flush()
                    }
                }
                withContext(Dispatchers.Main){
                    if(current())_calibrationWorkspace.update{it.copy(
                        message=host.getApplication<Application>().getString(R.string.flexfuel_lfx2012_history_saved)+"\n"+path)}
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                withContext(Dispatchers.Main){
                    if(current())_calibrationWorkspace.update{it.copy(
                        message=host.getApplication<Application>().getString(R.string.flexfuel_lfx2012_history_failed))}
                }
            }
        }
    }

    private fun isLfxFlexFuelIdentityVehicle(vehicle: VehicleProfile): Boolean =
        vehicle.generation == com.camarodiag.gen5.domain.model.CamaroGeneration.GEN5 &&
            vehicle.modelYear in FlexFuelObdParameterPlan.supportedModelYears &&
            vehicle.engine.rpo.trim().equals("LFX", ignoreCase = true) &&
            VehicleVinMatcher.isCamaroCandidate(vehicle.vin) &&
            VehicleVinMatcher.modelYearFromVin(vehicle.vin) == vehicle.modelYear

    fun canReadGmlanIdentification(): Boolean = canReadGmlanIdentification(allowOwnRead = false)

    private fun canReadGmlanIdentification(allowOwnRead: Boolean, excludingJob: Job? = null): Boolean {
        if (!hasPremiumLicense() || functionalCampaignBlocked(excludingJob) ||
            !hasMatchingPhysicalCamaro() || obdManager.isDemoMode ||
            obdManager.isSimulationActive) return false
        // J2534 is a transport capability, not proof that the selected physical
        // ECM has been attributed. Require the same fresh Mode 09 VIN/responder
        // evidence for every route before allowing the follow-up GMLAN read.
        val workspace = _calibrationWorkspace.value
        if (workspace.isReading || workspace.isGmlanReading != allowOwnRead || workspace.isFuelSnapshotReading ||
            hasPendingFuelSnapshotCleanup() ||
            workspace.isJ2534BridgeConnecting || workspace.isJ2534MemoryCapturing || workspace.isUdsReading || workspace.doIpReading ||
            workspace.doIpGatewayReading || workspace.isObdbSignalReading) return false
        val vehicle = _vehicle.value
        val vin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if (!isLfxFlexFuelIdentityVehicle(vehicle)) return false
        val physicalEcmVinAvailable = !workspace.ecuIdentityFromSimulation &&
            workspace.physicalEcmVinMode09Matched &&
            workspace.ecuVinResponse.trim().uppercase(java.util.Locale.ROOT) == vin &&
            workspace.vinComparison?.matches == true &&
            workspace.vinModelYear == vehicle.modelYear &&
            workspace.respondingEcuAddresses.any { address ->
                address.trim().removePrefix("0x").removePrefix("0X")
                    .equals("7E8",ignoreCase=true)
            }
        if (!physicalEcmVinAvailable) return false
        return obdManager.isJ2534BridgeConnected() ||
            33 in obdManager.availableUdsReadProfiles(0x7E0,0x7E8)
    }

    fun canReadFlexFuelVatCandidates(): Boolean =
        canReadFlexFuelVatCandidates(allowOwnRead = false)

    private fun canReadFlexFuelVatCandidates(allowOwnRead: Boolean, excludingJob: Job? = null): Boolean {
        // Keep the UI capability predicate aligned with the action's license and campaign gates.
        if (!hasPremiumLicense() || functionalCampaignBlocked(excludingJob)) return false
        val state = _calibrationWorkspace.value
        if (state.isReading || state.isGmlanReading != allowOwnRead || state.isFuelSnapshotReading ||
            hasPendingFuelSnapshotCleanup() ||
            state.isJ2534BridgeConnecting || state.isJ2534MemoryCapturing || state.isUdsReading || state.doIpReading ||
            state.doIpGatewayReading || state.isObdbSignalReading) return false
        val identity = state.gmlanIdentity
        return FlexFuelVatCandidateReadPolicy.allows(
            FlexFuelVatCandidateReadPolicy.Input(
                vehicle = _vehicle.value,
                matchingPhysicalCamaro = hasMatchingPhysicalCamaro(),
                demoMode = obdManager.isDemoMode,
                simulationActive = obdManager.isSimulationActive,
                identityFromSimulation = state.ecuIdentityFromSimulation,
                physicalEcmVinMode09Matched = state.physicalEcmVinMode09Matched,
                mode09Vin = state.ecuVinResponse,
                mode09VinMatches = state.vinComparison?.matches == true,
                gmlanIdentity = identity?.let {
                    FlexFuelVatCandidateReadPolicy.GmlanObservation(
                        vin = it.vin,
                        operatingSystemId = it.operatingSystemId,
                        responseCanId = it.responseCanId
                    )
                },
                gmlanIdentityFailed = state.gmlanIdentityFailed,
                availableUdsReadProfiles = obdManager.availableUdsReadProfiles(0x7E0, 0x7E8)
            )
        )
    }

    /** Stop only the active VAT observation; context invalidation remains a separate path. */
    fun cancelFlexFuelVatCandidates() {
        if (!_calibrationWorkspace.value.isFlexFuelVatReading) return
        val job = gmlanIdentityJob ?: return
        if (job.isActive) {
            job.cancel(CancellationException("FlexFuel VAT acquisition cancelled by user"))
        }
    }

    fun readFlexFuelVatCandidates() {
        val beforeRead = _calibrationWorkspace.value
        if (!requirePremiumLicense() || !requireMatchingPhysicalCamaro() ||
            functionalCampaignBlocked() || beforeRead.isGmlanReading || beforeRead.isReading ||
            beforeRead.isFuelSnapshotReading || hasPendingFuelSnapshotCleanup() || beforeRead.isJ2534BridgeConnecting ||
            beforeRead.isJ2534MemoryCapturing ||
            beforeRead.isUdsReading || beforeRead.doIpReading ||
            beforeRead.doIpGatewayReading || beforeRead.isObdbSignalReading ||
            !canReadFlexFuelVatCandidates()) return
        val account=accountSessionGeneration
        val connection=connectionAttemptGeneration
        val vehicle=_vehicle.value
        val simulationProfile=currentSimulationProfile
        // The VAT scan is admitted only after a fresh physical Mode 09 identity.
        // Tie its report to that identity generation as well as the transport;
        // a replacement identity read must invalidate an older scan's result.
        val physicalIdentityGeneration=calibrationIdentityGeneration
        val generation=++gmlanIdentityGeneration
        // This is a local snapshot of the selected physical route at the action boundary.
        // It is deliberately not treated as proof that the later UDS session was admitted.
        val routeMetadataAtAttemptStart = obdManager.captureGmlanIdentityRouteMetadata(
            requestCanId = 0x7E0, responseCanId = 0x7E8, protocolNumber = 33
        )
        val selectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        val identityCaptureAtAttemptStart = beforeRead.fuelOsIdentityCurrent?.takeIf { capture ->
            vehicle.modelYear in 2012..2015 && vehicle.engine.rpo.equals("LFX", ignoreCase = true) &&
                capture.identity == beforeRead.gmlanIdentity &&
                capture.identity.vin == selectedVin &&
                capture.connectionGeneration == connection &&
                routeMetadataAtAttemptStart != null &&
                capture.routeMetadata == routeMetadataAtAttemptStart
        }
        val identityObservationPresentAtAttemptStart = beforeRead.gmlanIdentity != null
        val attemptContext = FlexFuelVatAttemptContext(
            selectedVehicleVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT),
            selectedModelYear = vehicle.modelYear,
            selectedEngineRpo = vehicle.engine.rpo,
            startedAtEpochMillis = System.currentTimeMillis(),
            connectionGeneration = connection,
            acquisitionGeneration = generation,
            routeMetadataAtAttemptStart = routeMetadataAtAttemptStart,
            identityCaptureAtAttemptStart = identityCaptureAtAttemptStart,
            identityObservationPresentAtAttemptStart = identityObservationPresentAtAttemptStart
        )
        fun contextCurrent() = isCurrentAccountGeneration(account) &&
            connection==connectionAttemptGeneration && generation==gmlanIdentityGeneration &&
            physicalIdentityGeneration==calibrationIdentityGeneration &&
            vehicle==_vehicle.value && simulationProfile==currentSimulationProfile && hasPremiumLicense()
        _calibrationWorkspace.update { latest ->
            // Keep the last completed/partial report available until this new
            // acquisition produces its first progress snapshot. If admission
            // fails or the user cancels before any observation, the previous
            // evidence remains available and is still labelled historical.
            if (contextCurrent() && !functionalCampaignBlocked()) latest.copy(
                // This copy exists solely for a failure export if no VAT response
                // arrives before the channel is retired. It is not current identity.
                flexFuelVatFailureIdentity = latest.gmlanIdentity,
                flexFuelVatAttemptConnectionGeneration = connection,
                flexFuelVatAttemptAcquisitionGeneration = generation,
                flexFuelVatAttemptContext = attemptContext,
                isGmlanReading=true,
                isFlexFuelVatReading=true,
                flexFuelVatReadFailed=false,
                flexFuelVatReadFromLatestAttempt=false,
                flexFuelVatFailureReason=null,
                flexFuelVatFailureDetail=null
            ) else latest
        }
        gmlanIdentityJob=calibrationScope.launch {
            val ownJob = coroutineContext[Job]
            fun current() = contextCurrent() && !functionalCampaignBlocked(ownJob)
            try {
                if (!current()) return@launch
                fun guard() {
                    if(!current() || !canReadFlexFuelVatCandidates(allowOwnRead = true, excludingJob = ownJob))
                        throw CancellationException("FlexFuel candidate read context changed")
                }
                guard()
                val report=obdManager.readSelectedFlexFuelVatCandidates(
                    vehicle.vin.trim().uppercase(java.util.Locale.ROOT),::guard,
                    connection, generation) { progress ->
                    // Keep the latest bounded evidence visible while acquisition is in
                    // progress. A later operation-level timeout can then publish this
                    // snapshot as an interrupted report instead of losing it.
                    if (current()) _calibrationWorkspace.update { latest ->
                        if (current()) latest.copy(flexFuelVatRead=progress, flexFuelVatReadFromLatestAttempt=true) else latest
                    }
                }
                // A changed boot-part observation deliberately retires the transport
                // after the manager has completed the bounded capture. Requiring the
                // route to remain available here would discard the very report that
                // explains why the channel was retired. Recheck ownership/context only.
                if (!current()) throw CancellationException(
                    "FlexFuel candidate report context changed before publication")
                _calibrationWorkspace.update { latest ->
                    if (current()) latest.copy(
                        flexFuelVatRead=report,
                        flexFuelVatReadFailed=report.stoppedOnUnresolvedResponse,
                        flexFuelVatReadFromLatestAttempt=true,
                        flexFuelVatFailureReason=if (report.stoppedOnUnresolvedResponse)
                            FlexFuelVatFailureReason.INTERRUPTED else null,
                        flexFuelVatFailureDetail=if (report.stoppedOnUnresolvedResponse)
                            localizedContext.getString(R.string.flexfuel_identity_vat_timeout_detail) else null
                    ) else latest
                }
                // A boot-part mismatch is a completed, identity-unconfirmed
                // observation, but the manager has deliberately retired the
                // transport. Synchronize connection state without relabelling
                // this completed report as an interrupted acquisition.
                if (report.bootPartChanged && current()) {
                    host.markAdapterDisconnectedAfterFlexFuelVatCompletedTransportRetirement()
                }
            } catch (incomplete: com.camarodiag.gen5.data.obd.FlexFuelCandidateReadIncompleteException) {
                // The manager has already retired the unsafe transport. Keep the
                // bounded partial TX/RX report visible; do not misreport this
                // intentional disconnect as an ordinary connection failure.
                if(current()) _calibrationWorkspace.update { latest ->
                    if (current()) latest.copy(
                        flexFuelVatRead=incomplete.report, flexFuelVatReadFailed=true,
                        flexFuelVatReadFromLatestAttempt=true,
                        flexFuelVatFailureReason=FlexFuelVatFailureReason.UNRESOLVED_RESPONSE,
                        flexFuelVatFailureDetail=localizedContext.getString(
                            R.string.flexfuel_identity_vat_unresolved_detail
                        )
                    ) else latest
                }
                if (current()) host.markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()
            } catch (_: com.camarodiag.gen5.data.obd.DiagnosticObservationTimeoutException) {
                // A typed bridge observation timeout carries a complete,
                // non-terminal envelope: the receive stream remains synchronized.
                // No VAT report exists if this happened during the initial VIN/OSID
                // pass, so retain the previous report as historical evidence and
                // do not report a physical connection loss or disconnect the adapter.
                if (current()) _calibrationWorkspace.update { latest ->
                    if (current()) latest.copy(
                        flexFuelVatReadFailed = true,
                        flexFuelVatFailureReason = FlexFuelVatFailureReason.INTERRUPTED,
                        flexFuelVatFailureDetail = localizedContext.getString(
                            R.string.flexfuel_identity_vat_timeout_detail
                        )
                    ) else latest
                }
            } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                if(current()) _calibrationWorkspace.update { latest ->
                    if (current()) latest.copy(flexFuelVatReadFailed=true,
                        flexFuelVatFailureReason=FlexFuelVatFailureReason.INTERRUPTED,
                        flexFuelVatFailureDetail=localizedContext.getString(R.string.flexfuel_identity_vat_timeout_detail)) else latest
                }
                // The manager's global 90-second budget also covers waiting for
                // commandSessionMutex. A timeout before admission deliberately
                // leaves the other operation's transport alive; only synchronize
                // the adapter UI when this read actually retired its channel.
                if (current() && !obdManager.isObdCommandChannelAvailable &&
                    !obdManager.isJ2534BridgeConnected()) {
                    host.markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()
                }
            } catch (cancelled: CancellationException) {
                // A context invalidation advances the generation and must not
                // publish into the replacement session. If this acquisition
                // still owns the context, however, retain its partial evidence
                // and make the interruption explicit in the VAT status/export.
                if (current()) {
                    _calibrationWorkspace.update { latest ->
                        if (current()) latest.copy(
                            flexFuelVatReadFailed = true,
                            flexFuelVatFailureReason = FlexFuelVatFailureReason.INTERRUPTED,
                            flexFuelVatFailureDetail = localizedContext.getString(
                                R.string.flexfuel_identity_vat_cancelled_detail
                            )
                        ) else latest
                    }
                    // The manager retires an admitted transport when a PDU
                    // may still arrive. Cancellation while queued for the shared
                    // diagnostic mutex does not retire it; keep that live adapter
                    // and its UI state intact in that case.
                    if (!obdManager.isObdCommandChannelAvailable &&
                        !obdManager.isJ2534BridgeConnected()) {
                        host.markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                if(current()) {
                    reportConnectionLoss(error)
                    if(current()) _calibrationWorkspace.update { latest ->
                        if (current()) latest.copy(flexFuelVatReadFailed=true,
                        flexFuelVatFailureReason=FlexFuelVatFailureReason.INTERRUPTED,
                        flexFuelVatFailureDetail=error.message?.trim()?.take(180)?.takeIf { it.isNotEmpty() }
                            ?: localizedContext.getString(R.string.flexfuel_identity_vat_unknown_detail)) else latest
                    }
                    // If the manager retired the channel for a non-classified
                    // exception, synchronize adapter state while retaining VAT evidence.
                    if (current() && !obdManager.isObdCommandChannelAvailable &&
                        !obdManager.isJ2534BridgeConnected()) {
                        host.markAdapterDisconnectedAfterFlexFuelVatTransportRetirement()
                    }
                }
            } finally {
                // Release only the busy flag owned by this generation. The
                // publication guard may be false because the campaign or
                // account context changed while this job was in flight.
                if (generation == gmlanIdentityGeneration) {
                    _calibrationWorkspace.update { latest ->
                        if (generation == gmlanIdentityGeneration)
                            latest.copy(isGmlanReading=false, isFlexFuelVatReading=false) else latest
                    }
                }
            }
        }
    }

    fun readGmlanIdentification() {
        if (!requirePremiumLicense() || !requireMatchingPhysicalCamaro() ||
            !canReadGmlanIdentification()) return
        val beforeRead = _calibrationWorkspace.value
        if (functionalCampaignBlocked() || beforeRead.isGmlanReading || beforeRead.isReading ||
            beforeRead.isFuelSnapshotReading || hasPendingFuelSnapshotCleanup() || beforeRead.isJ2534BridgeConnecting ||
            beforeRead.isJ2534MemoryCapturing ||
            beforeRead.isUdsReading || beforeRead.doIpReading ||
            beforeRead.doIpGatewayReading || beforeRead.isObdbSignalReading) {
            _calibrationWorkspace.update { it.copy(message = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val vehicle = _vehicle.value
        val generation = ++gmlanIdentityGeneration
        fun contextCurrent(): Boolean =
            isCurrentAccountGeneration(account) &&
                generation == gmlanIdentityGeneration &&
                connection == connectionAttemptGeneration &&
                _vehicle.value == vehicle &&
                hasPremiumLicense()
        _calibrationWorkspace.update { latest ->
            if (contextCurrent() && !functionalCampaignBlocked()) latest.copy(
                isGmlanReading = true, isFlexFuelVatReading = false,
                // A fresh identity probe invalidates live identity, not an
                // already captured VAT report. Keep it VIN-scoped as history
                // until a new VAT acquisition publishes its first observation
                // or the selected vehicle/VIN actually changes.
                gmlanIdentity = null,
                gmlanIdentityTransport = null,
                flexFuelVatReadFromLatestAttempt = false,
                gmlanIdentityFailed = false,
                fuelOsIdentityCurrent = null
            ) else latest
        }
        gmlanIdentityJob = calibrationScope.launch {
            val ownJob = coroutineContext[Job]
            fun current() = contextCurrent() && !functionalCampaignBlocked(ownJob)
            try {
                if (!current()) return@launch
                check(canReadGmlanIdentification(allowOwnRead = true, excludingJob = ownJob))
                val guard = {
                    if (!current() || !canReadGmlanIdentification(allowOwnRead = true, excludingJob = ownJob))
                        throw CancellationException("GMLAN identity context changed")
                }
                // Capture route provenance on both sides of the physical read.
                // A reconnect, adapter replacement or CAN-profile change makes
                // the snapshots differ and prevents this read from being pinned.
                val identityTransport = if (obdManager.isJ2534BridgeConnected())
                    GmlanIdentityTransport.J2534_BRIDGE
                else GmlanIdentityTransport.BLUETOOTH_OBD
                val routeRequestCanId = if (identityTransport == GmlanIdentityTransport.J2534_BRIDGE) null else 0x7E0
                val routeResponseCanId = if (identityTransport == GmlanIdentityTransport.J2534_BRIDGE) null else 0x7E8
                val routeProtocolNumber = if (identityTransport == GmlanIdentityTransport.J2534_BRIDGE) null else 33
                guard()
                val routeBefore = obdManager.captureGmlanIdentityRouteMetadata(
                    routeRequestCanId, routeResponseCanId, routeProtocolNumber
                )
                val identity = if (identityTransport == GmlanIdentityTransport.J2534_BRIDGE) {
                    obdManager.readGmlanIdentification(guard)
                } else {
                    // The ECM route is pinned to a fresh physical Mode 09 7E8
                    // responder; it is never derived from model year alone.
                    obdManager.readSelectedGmlanIdentity(
                        vehicle.vin.trim().uppercase(java.util.Locale.ROOT),
                        0x7E0, 0x7E8, 33, guard
                    )
                }
                guard()
                val routeAfter = obdManager.captureGmlanIdentityRouteMetadata(
                    routeRequestCanId, routeResponseCanId, routeProtocolNumber
                )
                val stableRouteMetadata = routeBefore?.takeIf { it == routeAfter }
                if (current() && canReadGmlanIdentification(allowOwnRead = true, excludingJob = ownJob)) {
                    check(VehicleVinMatcher.admitsCamaroSpecificRead(vehicle.vin, identity.vin)) {
                        "GMLAN identity differs from selected physical Camaro."
                    }
                    val expectedVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
                    _calibrationWorkspace.update { latest ->
                        if (!current() || !canReadGmlanIdentification(allowOwnRead = true, excludingJob = ownJob)) {
                            latest
                        } else {
                            val physicalEcmIdentityMatched = !latest.ecuIdentityFromSimulation &&
                                latest.physicalEcmVinMode09Matched &&
                                latest.ecuVinResponse.trim().uppercase(java.util.Locale.ROOT) == expectedVin &&
                                latest.vinComparison?.matches == true &&
                                latest.vinModelYear == vehicle.modelYear &&
                                latest.respondingEcuAddresses.any { address ->
                                    address.trim().removePrefix("0x").removePrefix("0X")
                                        .equals("7E8", ignoreCase = true)
                                }
                            latest.copy(
                                isGmlanReading = false,
                                gmlanIdentity = identity,
                                gmlanIdentityTransport = identityTransport,
                                fuelOsIdentityCurrent = if (
                                    isLfxFlexFuelIdentityVehicle(vehicle) && physicalEcmIdentityMatched &&
                                    identity.responseCanId == "7E8" && stableRouteMetadata != null)
                                    Lfx2012IdentityComparison.captureOperatingSystem(
                                        evidence = identity,
                                        expectedVin = expectedVin,
                                        capturedAtUtcMillis = System.currentTimeMillis(),
                                        connectionGeneration = connection,
                                        acquisitionGeneration = generation,
                                        transport = when (identityTransport) {
                                            GmlanIdentityTransport.BLUETOOTH_OBD ->
                                                Lfx2012IdentityComparison.OperatingSystemTransport.BLUETOOTH_OBD
                                            GmlanIdentityTransport.J2534_BRIDGE ->
                                                Lfx2012IdentityComparison.OperatingSystemTransport.J2534_BRIDGE
                                        },
                                        routeMetadata = stableRouteMetadata,
                                        modelYear = vehicle.modelYear,
                                        engineRpo = vehicle.engine.rpo
                                    )
                                else null
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    _calibrationWorkspace.update { latest ->
                        if (current()) latest.copy(
                            isGmlanReading = false, isFlexFuelVatReading = false,
                            gmlanIdentity = null,
                            gmlanIdentityTransport = null,
                            // Identity-probe failure does not invalidate a
                            // previously captured VAT report or its provenance.
                            gmlanIdentityFailed = true
                        ) else latest
                    }
                }
            } finally {
                // A campaign transition invalidates publication, but this
                // generation still owns the busy flag until it exits.
                if (generation == gmlanIdentityGeneration) {
                    _calibrationWorkspace.update { latest ->
                        if (generation == gmlanIdentityGeneration && latest.isGmlanReading)
                            latest.copy(isGmlanReading = false) else latest
                    }
                }
            }
        }
    }

    private fun canStartCalibrationIdentityRead(): Boolean {
        val state = _calibrationWorkspace.value
        return hasPremiumLicense() && !functionalCampaignBlocked() &&
            !state.isReading && !state.isGmlanReading && !state.isFuelSnapshotReading &&
            !hasPendingFuelSnapshotCleanup() &&
            !state.isJ2534BridgeConnecting && !state.isJ2534MemoryCapturing &&
            !state.isUdsReading && !state.doIpReading &&
            !state.doIpGatewayReading && !state.isObdbSignalReading &&
            (obdManager.isObdCommandChannelAvailable || obdManager.isJ2534BridgeConnected())
    }

    fun canReadCalibrationIdentification(): Boolean = canStartCalibrationIdentityRead()

    fun canReadFlexFuelIdentification(): Boolean = canStartCalibrationIdentityRead()

    fun readFlexFuelIdentification() {
        val selected = _vehicle.value
        val expectedVin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
        val beforeRead = _calibrationWorkspace.value
        if (!requirePremiumLicense() || functionalCampaignBlocked() ||
            beforeRead.isReading || beforeRead.isGmlanReading ||
            beforeRead.isFuelSnapshotReading || hasPendingFuelSnapshotCleanup() || beforeRead.isJ2534BridgeConnecting ||
            beforeRead.isJ2534MemoryCapturing ||
            beforeRead.isUdsReading || beforeRead.doIpReading ||
            beforeRead.doIpGatewayReading || beforeRead.isObdbSignalReading) return
        // Start with standard physical Mode 09. The follow-up GM read is
        // admitted only after the actual VIN and ECM responder from that
        // acquisition are verified; ELM/STN and J2534 follow the same rule.
        if (!Lfx2012FuelReadOnly.isTargetProfile(selected.modelYear, selected.engine.rpo, expectedVin) ||
            !obdManager.isPhysicalFuelSurveyAvailable()) {
            readCalibrationIdentification()
            return
        }
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val before = calibrationIdentityGeneration
        readCalibrationIdentification()
        val request = calibrationIdentityGeneration
        val job = calibrationIdentityJob ?: return
        if (request == before) return
        calibrationScope.launch {
            job.join()
            if (!isCurrentAccountGeneration(account) || connection != connectionAttemptGeneration ||
                request != calibrationIdentityGeneration || calibrationIdentityJob !== job ||
                job.isCancelled || selected != _vehicle.value || !hasPremiumLicense() ||
                functionalCampaignBlocked() || !hasMatchingPhysicalCamaro() ||
                !canReadGmlanIdentification()) return@launch
            val state = _calibrationWorkspace.value
            if (state.isReading || state.isGmlanReading || state.ecuIdentityFromSimulation ||
                state.ecuVinResponse != expectedVin || state.vinComparison?.matches != true) return@launch
            readGmlanIdentification()
        }
    }

    fun readCalibrationIdentification() {
        if (!requirePremiumLicense()) return
        val beforeRead = _calibrationWorkspace.value
        if (functionalCampaignBlocked() || beforeRead.isReading || beforeRead.isGmlanReading ||
            beforeRead.isFuelSnapshotReading || hasPendingFuelSnapshotCleanup() || beforeRead.isJ2534BridgeConnecting ||
            beforeRead.isJ2534MemoryCapturing ||
            beforeRead.isUdsReading || beforeRead.doIpReading ||
            beforeRead.doIpGatewayReading || beforeRead.isObdbSignalReading) {
            _calibrationWorkspace.update { it.copy(message = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        // A fresh Mode 09 request must not reuse a previously observed OSID as
        // current evidence. Preserve the explicitly pinned comparison baseline.
        _calibrationWorkspace.update { it.copy(isFlexFuelVatReading = false, gmlanIdentity = null,
            gmlanIdentityTransport = null, flexFuelVatFailureIdentity = null, flexFuelVatRead = null,
            flexFuelVatAttemptConnectionGeneration = null,
            flexFuelVatAttemptAcquisitionGeneration = null,
            flexFuelVatAttemptContext = null,
            flexFuelVatReadFailed = false, flexFuelVatReadFromLatestAttempt = false,
            flexFuelVatFailureReason = null, flexFuelVatFailureDetail = null,
            gmlanIdentityFailed = false, fuelOsIdentityCurrent = null) }
        val startedGeneration = accountSessionGeneration
        val requestId = ++calibrationIdentityGeneration
        val startedConnection = connectionAttemptGeneration
        val selected = _vehicle.value
        fun contextCurrent() = isCurrentAccountGeneration(startedGeneration) && startedConnection == connectionAttemptGeneration &&
            requestId == calibrationIdentityGeneration && selected == _vehicle.value &&
            hasPremiumLicense()
        calibrationIdentityJob = calibrationScope.launch {
            val ownJob = coroutineContext[Job]
            fun current() = contextCurrent() && !functionalCampaignBlocked(ownJob)
            if (!current()) return@launch
            if (!obdManager.isObdCommandChannelAvailable && !obdManager.isJ2534BridgeConnected()) {
                _calibrationWorkspace.update { latest ->
                    if (current()) latest.copy(
                        isReading = false,
                        fuelIdentityCurrent = null,
                        ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                        ecuIdentityFromSimulation = false,
                        vinComparison = null,
                        vinModelYear = null,
                        ecuNameResponse = "",
                        respondingEcuAddresses = emptyList(),
                        calibrationIdResponse = "",
                        cvnResponse = "",
                        message = localizedContext.getString(R.string.vm_no_obd_data_read)
                    ) else latest
                }
                return@launch
            }
            _calibrationWorkspace.update { latest ->
                if (current()) latest.copy(
                    isReading = true,
                    fuelIdentityCurrent = null,
                    ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                    ecuIdentityFromSimulation = false,
                    vinComparison = null,
                    vinModelYear = null,
                    ecuNameResponse = "",
                    respondingEcuAddresses = emptyList(),
                    calibrationIdResponse = "",
                    cvnResponse = "",
                    message = ""
                ) else latest
            }
            if (!current()) return@launch
            try {
                val sourceWasSimulated = obdManager.isSimulationActive || obdManager.isDemoMode
                val expectedVin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
                fun guard() {
                    if (!current()) throw CancellationException("Calibration identity context changed")
                }
                val flexFuelObservation = if (Lfx2012FuelReadOnly.isTargetProfile(
                        selected.modelYear, selected.engine.rpo, expectedVin) &&
                    obdManager.isPhysicalFuelSurveyAvailable())
                    obdManager.readLfx2012CalibrationIdentity(expectedVin, ::guard)
                else null
                val identity = flexFuelObservation?.identity ?: obdManager.readCalibrationIdentification(::guard)
                if (!current()) return@launch
                val ecuVin = identity.vin
                if (!sourceWasSimulated && !obdManager.isSimulationActive && !obdManager.isDemoMode) {
                    _observedStandardVin.value = VehicleVinMatcher.normalize(ecuVin)
                    if (ecuVin != null && !VehicleVinMatcher.admitsCamaroSpecificRead(_vehicle.value.vin, ecuVin))
                        _modules.value = emptyList()
                }
                val validCal = identity.calibrationIds.isNotEmpty()
                val validCvn = identity.calibrationVerificationNumbers.isNotEmpty()
                val vinComparison = VehicleVinMatcher.compare(_vehicle.value.vin, ecuVin)
                // Only the bracketed physical path can publish a FlexFuel
                // fingerprint. Ordinary identification remains informational.
                val fingerprint = flexFuelObservation?.fingerprint
                _calibrationWorkspace.update { latest ->
                    if (!current()) latest else latest.copy(
                        isReading = false,
                        fuelIdentityCurrent = fingerprint,
                        ecuVinResponse = ecuVin.orEmpty(),
                        physicalEcmVinMode09Matched =
                            com.camarodiag.gen5.data.obd.GmlanMode09Admission.physicallyAttributedEcmVin(
                                identity, expectedVin,
                                !sourceWasSimulated && !obdManager.isDemoMode && !obdManager.isSimulationActive
                            ),
                        ecuIdentityFromSimulation = sourceWasSimulated ||
                            obdManager.isSimulationActive || obdManager.isDemoMode,
                        vinComparison = vinComparison,
                        vinModelYear = VehicleVinMatcher.modelYearFromVin(ecuVin),
                        ecuNameResponse = identity.ecuNames.joinToString("\n"),
                        respondingEcuAddresses = identity.respondingEcuAddresses,
                        calibrationIdResponse = identity.calibrationIds.joinToString("\n"),
                        cvnResponse = identity.calibrationVerificationNumbers.joinToString("\n"),
                        message = localizedContext.getString(
                            if (validCal || validCvn) R.string.msg_cal_identifiers_read
                            else R.string.msg_cal_identifiers_unavailable
                        )
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launch
                reportConnectionLoss(error)
                if (!current()) return@launch
                _calibrationWorkspace.update { latest ->
                    if (current()) latest.copy(
                        isReading = false,
                        fuelIdentityCurrent = null,
                        ecuVinResponse = "", physicalEcmVinMode09Matched = false,
                        ecuIdentityFromSimulation = false,
                        vinComparison = null,
                        vinModelYear = null,
                        ecuNameResponse = "",
                        respondingEcuAddresses = emptyList(),
                        calibrationIdResponse = "",
                        cvnResponse = "",
                        message = localizedContext.getString(R.string.msg_cal_identifiers_failed)
                    ) else latest
                }
            } finally {
                // Publication is invalidated by campaign/account/vehicle changes,
                // but the request generation still owns this busy flag until exit.
                if (requestId == calibrationIdentityGeneration) {
                    _calibrationWorkspace.update { latest ->
                        if (requestId == calibrationIdentityGeneration && latest.isReading)
                            latest.copy(isReading = false) else latest
                    }
                }
            }
        }
    }

    fun canPinFlexFuelIdentityBaseline(): Boolean {
        val selected = _vehicle.value
        val state = _calibrationWorkspace.value
        val current = state.fuelIdentityCurrent ?: return false
        return hasPremiumLicense() &&
            !state.isReading && !state.isGmlanReading && !state.isFuelSnapshotReading &&
            !state.isJ2534BridgeConnecting && !state.isJ2534MemoryCapturing &&
            !state.isUdsReading && !state.doIpReading &&
            !state.doIpGatewayReading && !state.isObdbSignalReading &&
            !state.ecuIdentityFromSimulation &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode &&
            obdManager.isPhysicalFuelSurveyAvailable() && hasMatchingPhysicalCamaro() &&
            state.physicalEcmVinMode09Matched && state.vinComparison?.matches == true &&
            state.vinModelYear == selected.modelYear &&
            state.ecuVinResponse.trim().uppercase(java.util.Locale.ROOT) == current.vin &&
            state.respondingEcuAddresses.any { address ->
                address.trim().removePrefix("0x").removePrefix("0X")
                    .equals("7E8", ignoreCase = true)
            } &&
            Lfx2012FuelReadOnly.isTargetProfile(selected.modelYear, selected.engine.rpo, selected.vin) &&
            current.vin == selected.vin.trim().uppercase(java.util.Locale.ROOT) &&
            current != state.fuelIdentityBaseline
    }

    fun pinFlexFuelIdentityBaseline() {
        if (!requirePremiumLicense()) return
        val selected = _vehicle.value
        val accountGeneration = accountSessionGeneration
        val connectionGeneration = connectionAttemptGeneration
        val snapshot = _calibrationWorkspace.value
        val captured = snapshot.fuelIdentityCurrent ?: return
        if (!canPinFlexFuelIdentityBaseline()) return
        val expectedVin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
        _calibrationWorkspace.update { latest ->
            val sameContext = _vehicle.value == selected &&
                accountSessionGeneration == accountGeneration &&
                connectionAttemptGeneration == connectionGeneration &&
                hasPremiumLicense()
            val idle = !latest.isReading && !latest.isGmlanReading &&
                !latest.isFuelSnapshotReading && !latest.isJ2534BridgeConnecting &&
                !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading
            val samePhysicalIdentity = latest.fuelIdentityCurrent == captured &&
                latest.fuelIdentityBaseline == snapshot.fuelIdentityBaseline &&
                !latest.ecuIdentityFromSimulation &&
                !obdManager.isSimulationActive && !obdManager.isDemoMode &&
                obdManager.isPhysicalFuelSurveyAvailable() && hasMatchingPhysicalCamaro() &&
                latest.physicalEcmVinMode09Matched && latest.vinComparison?.matches == true &&
                latest.vinModelYear == selected.modelYear &&
                latest.ecuVinResponse.trim().uppercase(java.util.Locale.ROOT) == captured.vin &&
                latest.respondingEcuAddresses.any { address ->
                    address.trim().removePrefix("0x").removePrefix("0X")
                        .equals("7E8", ignoreCase = true)
                } && Lfx2012FuelReadOnly.isTargetProfile(
                    selected.modelYear, selected.engine.rpo, expectedVin
                ) && captured.vin == expectedVin
            if (sameContext && idle && samePhysicalIdentity)
                latest.copy(fuelIdentityBaseline = captured)
            else latest
        }
    }

    fun canClearFlexFuelIdentityBaseline(): Boolean {
        val state = _calibrationWorkspace.value
        return state.fuelIdentityBaseline != null &&
            !state.isReading && !state.isGmlanReading &&
            !state.isFuelSnapshotReading && !state.isJ2534BridgeConnecting && !state.isJ2534MemoryCapturing &&
            !state.isUdsReading && !state.doIpReading && !state.doIpGatewayReading &&
            !state.isObdbSignalReading
    }

    fun clearFlexFuelIdentityBaseline() {
        val snapshot = _calibrationWorkspace.value
        val baseline = snapshot.fuelIdentityBaseline ?: return
        if (!canClearFlexFuelIdentityBaseline()) return
        _calibrationWorkspace.update { latest ->
            val idle = !latest.isReading && !latest.isGmlanReading &&
                !latest.isFuelSnapshotReading && !latest.isJ2534BridgeConnecting &&
                !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading
            if (idle && latest.fuelIdentityBaseline == baseline)
                latest.copy(fuelIdentityBaseline = null)
            else latest
        }
    }

    private fun hasCurrentFlexFuelOperatingSystemRoute(
        capture: Lfx2012IdentityComparison.OperatingSystemCapture
    ): Boolean {
        if (capture.connectionGeneration != connectionAttemptGeneration) return false
        val route = capture.routeMetadata
        return obdManager.captureGmlanIdentityRouteMetadata(
            requestCanId = route.requestCanId,
            responseCanId = route.responseCanId,
            protocolNumber = route.protocolNumber
        ) == route
    }

    fun canPinFlexFuelOperatingSystemBaseline(): Boolean {
        val selected = _vehicle.value
        val state = _calibrationWorkspace.value
        val current = state.fuelOsIdentityCurrent ?: return false
        return hasPremiumLicense() &&
            !state.isGmlanReading && !state.isReading && !state.isFuelSnapshotReading && !state.isJ2534BridgeConnecting &&
            !state.isJ2534MemoryCapturing && !state.isUdsReading && !state.doIpReading &&
            !state.doIpGatewayReading && !state.isObdbSignalReading &&
            !state.ecuIdentityFromSimulation &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode &&
            (obdManager.isJ2534BridgeConnected() ||
                33 in obdManager.availableUdsReadProfiles(0x7E0, 0x7E8)) &&
            hasMatchingPhysicalCamaro() &&
            state.physicalEcmVinMode09Matched && state.vinComparison?.matches == true &&
            state.ecuVinResponse.trim().equals(current.identity.vin, ignoreCase = true) &&
            state.gmlanIdentity == current.identity &&
            hasCurrentFlexFuelOperatingSystemRoute(current) &&
            current.identity.responseCanId == "7E8" &&
            isLfxFlexFuelIdentityVehicle(selected) &&
            state.vinModelYear == selected.modelYear &&
            current.identity.vin == selected.vin.trim().uppercase(java.util.Locale.ROOT)
    }

    fun pinFlexFuelOperatingSystemBaseline() {
        if (!requirePremiumLicense()) return
        val selected = _vehicle.value
        val accountGeneration = accountSessionGeneration
        val connectionGeneration = connectionAttemptGeneration
        val snapshot = _calibrationWorkspace.value
        val captured = snapshot.fuelOsIdentityCurrent ?: return
        if (!canPinFlexFuelOperatingSystemBaseline()) return
        val expectedVin = selected.vin.trim().uppercase(java.util.Locale.ROOT)
        _calibrationWorkspace.update { latest ->
            val sameContext = _vehicle.value == selected &&
                accountSessionGeneration == accountGeneration &&
                connectionAttemptGeneration == connectionGeneration &&
                hasPremiumLicense()
            val idle = !latest.isGmlanReading && !latest.isReading &&
                !latest.isFuelSnapshotReading && !latest.isJ2534BridgeConnecting &&
                !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading
            val samePhysicalIdentity = latest.fuelOsIdentityCurrent == captured &&
                latest.fuelOsIdentityBaseline == snapshot.fuelOsIdentityBaseline &&
                latest.gmlanIdentity == snapshot.gmlanIdentity &&
                latest.gmlanIdentity == captured.identity &&
                hasCurrentFlexFuelOperatingSystemRoute(captured) &&
                !latest.ecuIdentityFromSimulation &&
                !obdManager.isSimulationActive && !obdManager.isDemoMode &&
                (obdManager.isJ2534BridgeConnected() ||
                    33 in obdManager.availableUdsReadProfiles(0x7E0, 0x7E8)) &&
                hasMatchingPhysicalCamaro() &&
                latest.physicalEcmVinMode09Matched && latest.vinComparison?.matches == true &&
                latest.ecuVinResponse.trim().equals(captured.identity.vin, ignoreCase = true) &&
                latest.vinModelYear == selected.modelYear &&
                latest.respondingEcuAddresses.any { address ->
                    address.trim().removePrefix("0x").removePrefix("0X")
                        .equals("7E8", ignoreCase = true)
                } && captured.identity.responseCanId == "7E8" &&
                isLfxFlexFuelIdentityVehicle(selected) &&
                captured.identity.vin == expectedVin
            if (sameContext && idle && samePhysicalIdentity)
                latest.copy(fuelOsIdentityBaseline = captured)
            else latest
        }
    }

    fun canClearFlexFuelOperatingSystemBaseline(): Boolean {
        val state = _calibrationWorkspace.value
        return state.fuelOsIdentityBaseline != null &&
            !state.isGmlanReading && !state.isReading &&
            !state.isFuelSnapshotReading && !state.isJ2534BridgeConnecting && !state.isJ2534MemoryCapturing &&
            !state.isUdsReading && !state.doIpReading && !state.doIpGatewayReading &&
            !state.isObdbSignalReading
    }

    fun clearFlexFuelOperatingSystemBaseline() {
        val snapshot = _calibrationWorkspace.value
        val baseline = snapshot.fuelOsIdentityBaseline ?: return
        if (!canClearFlexFuelOperatingSystemBaseline()) return
        _calibrationWorkspace.update { latest ->
            val idle = !latest.isGmlanReading && !latest.isReading &&
                !latest.isFuelSnapshotReading && !latest.isJ2534BridgeConnecting &&
                !latest.isJ2534MemoryCapturing &&
                !latest.isUdsReading && !latest.doIpReading &&
                !latest.doIpGatewayReading && !latest.isObdbSignalReading
            if (idle && latest.fuelOsIdentityBaseline == baseline)
                latest.copy(fuelOsIdentityBaseline = null)
            else latest
        }
    }

    private val _calibrationWorkspace get() = mutableWorkspace
    private val authenticatedAccountUid get() = host.authenticatedAccountUid
    private val accountSessionGeneration get() = host.accountSessionGeneration
    private val _vehicle get() = host._vehicle
    private val localizedContext get() = host.localizedContext
    private val calibrationScope get() = host.viewModelScope
    private fun requirePremiumLicense() = host.requirePremiumLicense()
    private fun hasPremiumLicense() = host.hasPremiumLicense()
    private fun canResumeExport(started: Long, owner: String) = host.canResumeExport(started, owner)
    private fun isCurrentAccountGeneration(started: Long) = host.isCurrentAccountGeneration(started)
    private var traceAnalysisJob: Job? = null
    fun cancelTraceAnalysis() { traceAnalysisJob?.cancel() }

    /** Imports and analyzes a local Vector ASC or CSV CAN trace without connecting to a vehicle. */
    fun analyzeCanTrace(uri: Uri) {
        if (!requirePremiumLicense()) return
        traceAnalysisJob?.cancel()
        traceAnalysisJob = calibrationScope.launch {
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isTraceAnalyzing = true,
                canTraceReport = null,
                traceMessage = ""
            )
            try {
                val report = withContext(Dispatchers.IO) {
                    val resolver = host.getApplication<Application>().contentResolver
                    val displayName = resolver.query(
                        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: uri.lastPathSegment ?: "can-trace.asc"
                    val trace = resolver.openInputStream(uri)?.use { it.readCanTraceText(32 * 1024 * 1024) }
                        ?: throw CanTraceInputException(R.string.msg_trace_open_failed)
                    CanTraceAnalyzer.analyze(trace, displayName)
                }
                val localizedErrors = report.errors.map(::localizedCanTraceError)
                val localizedReport = report.copy(errors = localizedErrors)
                val summary = if (report.frames.isEmpty()) {
                    localizedContext.getString(R.string.vm_trace_no_frames)
                } else {
                    localizedContext.getString(
                        R.string.vm_trace_summary,
                        report.frames.size,
                        report.messages.size,
                        report.readDidCandidates.size,
                        report.incompleteIsoTpMessages,
                        report.errors.size
                    )
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isTraceAnalyzing = false,
                    canTraceReport = localizedReport,
                    traceMessage = summary
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                val message = when (error) {
                    is CanTraceInputException -> error.messageRes
                    is java.io.IOException, is SecurityException -> R.string.msg_trace_open_failed
                    else -> R.string.msg_trace_analysis_failed
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isTraceAnalyzing = false,
                    canTraceReport = null,
                    traceMessage = localizedContext.getString(message)
                )
            }
        }
    }

    private fun localizedCanTraceError(message: String): String {
        val app = localizedContext
        val lineMatch = Regex("^Line (\\d+): (.*)$").matchEntire(message)
        val line = lineMatch?.groupValues?.get(1)?.toIntOrNull()
        val detail = lineMatch?.groupValues?.get(2)
        if (line != null && detail != null) {
            if (detail.startsWith("ISO-TP sequence mismatch")) {
                val values = Regex("expected (\\d+), got (\\d+)").find(detail)
                if (values != null) return app.getString(
                    R.string.trace_error_sequence,
                    line,
                    values.groupValues[1].toInt(),
                    values.groupValues[2].toInt()
                )
            }
            if (detail.startsWith("unsupported ISO-TP PCI type 0x")) {
                val value = Regex("0x([0-9A-Fa-f]+)").find(detail)?.groupValues?.get(1).orEmpty()
                return app.getString(R.string.trace_error_pci, line, value)
            }
            return app.getString(R.string.trace_error_invalid_line, line)
        }
        return when {
            message.startsWith("No ELM327 header records") -> app.getString(R.string.trace_error_elm_no_records)
            message == "CSV trace is empty." -> app.getString(R.string.trace_error_csv_empty)
            message.startsWith("CSV needs a CAN ID column") -> app.getString(R.string.trace_error_csv_columns)
            else -> app.getString(R.string.trace_error_generic)
        }
    }

    /** Imports a local calibration file for inventory and integrity checks only. */
    private fun localizedInspectionFormat(format: CalibrationFileFormat): String {
        val resource = when (format) {
            CalibrationFileFormat.RAW_BINARY -> R.string.cal_format_raw_binary
            CalibrationFileFormat.INTEL_HEX -> R.string.cal_format_intel_hex
            CalibrationFileFormat.MOTOROLA_S_RECORD -> R.string.cal_format_motorola_srecord
            CalibrationFileFormat.ZIP_ARCHIVE -> R.string.cal_format_zip_archive
            CalibrationFileFormat.GM_DPS_UTILITY -> R.string.cal_format_gm_dps_utility
            CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA -> R.string.cal_format_gm_dps_xsd
            CalibrationFileFormat.EXTERNAL_DEFINITION -> R.string.cal_format_external_definition
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT -> R.string.cal_format_external_tune_project
            CalibrationFileFormat.UNKNOWN -> R.string.cal_format_unknown
        }
        return localizedContext.getString(resource)
    }

    private fun localizedInspectionSummary(inspection: CalibrationFileInspection, fileName: String): String {
        val context = localizedContext
        if (inspection.maintenanceUtilityNotCalibration)
            return context.getString(R.string.cal_summary_dps_utility)
        inspection.gmDpsSchemaEvidence?.let { schema ->
            return context.getString(R.string.cal_summary_gm_dps_xsd, schema.schemaVersion)
        }
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (!inspection.valid && inspection.format !in setOf(
                CalibrationFileFormat.EXTERNAL_TUNE_PROJECT,
                CalibrationFileFormat.EXTERNAL_DEFINITION,
                CalibrationFileFormat.UNKNOWN
            )
        ) return context.getString(R.string.cal_summary_invalid)
        return when (inspection.format) {
            CalibrationFileFormat.RAW_BINARY -> context.getString(R.string.cal_summary_raw_binary)
            CalibrationFileFormat.INTEL_HEX -> context.getString(R.string.cal_summary_intel_hex, inspection.recordCount, inspection.payloadBytes)
            CalibrationFileFormat.MOTOROLA_S_RECORD -> context.getString(R.string.cal_summary_motorola_srecord, inspection.recordCount, inspection.payloadBytes)
            CalibrationFileFormat.ZIP_ARCHIVE -> context.getString(R.string.cal_summary_zip_archive, inspection.recordCount, inspection.payloadBytes)
            CalibrationFileFormat.EXTERNAL_DEFINITION -> context.getString(R.string.cal_summary_external_definition, extension)
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT -> context.getString(R.string.cal_summary_external_tune, extension)
            CalibrationFileFormat.GM_DPS_UTILITY -> context.getString(R.string.cal_summary_dps_utility)
            CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA ->
                context.getString(R.string.cal_summary_gm_dps_xsd,
                    inspection.gmDpsSchemaEvidence?.schemaVersion ?: "?")
            CalibrationFileFormat.UNKNOWN -> context.getString(R.string.cal_summary_unknown)
        }
    }

    private fun localizedInspectionChecksum(inspection: CalibrationFileInspection): String {
        val resource = when {
            inspection.format == CalibrationFileFormat.RAW_BINARY -> R.string.cal_checksum_none
            inspection.format == CalibrationFileFormat.ZIP_ARCHIVE && inspection.valid -> R.string.cal_checksum_zip_readable
            inspection.valid && inspection.format in setOf(CalibrationFileFormat.INTEL_HEX, CalibrationFileFormat.MOTOROLA_S_RECORD) -> R.string.cal_checksum_records_valid
            inspection.format == CalibrationFileFormat.ZIP_ARCHIVE -> R.string.cal_checksum_interrupted
            else -> R.string.cal_checksum_not_verified
        }
        return localizedContext.getString(resource)
    }

    private fun localizedInspectionWarnings(inspection: CalibrationFileInspection): List<String> {
        val context = localizedContext
        inspection.gmDpsSchemaEvidence?.let { schema ->
            return listOf(
                context.getString(R.string.cal_warning_gm_dps_xsd),
                context.getString(if (schema.matchesSuppliedOriginalBytes)
                    R.string.cal_gm_dps_exact_source_match
                    else R.string.cal_gm_dps_known_layout_different_source),
                when (schema.family) {
                    com.camarodiag.gen5.data.obd.DpsConfigurationSchemaReview.Family.GM_DID_CONFIGURATION ->
                        context.getString(R.string.cal_gm_dps_schema_did,
                            schema.didWriteScopeChoices)
                    com.camarodiag.gen5.data.obd.DpsConfigurationSchemaReview.Family.PSA_MARKED_MESSAGE_CONFIGURATION ->
                        context.getString(R.string.cal_gm_dps_schema_psa,
                            schema.parameterSourceChoices)
                }
            ) + listOfNotNull(when {
                schema.grammar.didReadSection && schema.grammar.didWriteSection &&
                    schema.grammar.rpoList && schema.grammar.modelDesignator ->
                    context.getString(R.string.cal_gm_dps_grammar_did)
                schema.grammar.readConfigMessage && schema.grammar.writeConfigMessage &&
                    schema.grammar.securityAccessMethod && schema.grammar.checksum ->
                    context.getString(R.string.cal_gm_dps_grammar_messages)
                else -> null
            })
        }
        if (inspection.maintenanceUtilityNotCalibration) return buildList {
            add(context.getString(R.string.cal_warning_dps_utility))
            inspection.gmDpsArchiveEvidence?.let { evidence ->
                evidence.utilityFraming?.let { shape ->
                    add(context.getString(R.string.cal_gm_dps_archive_framing,
                        shape.headerBytes, shape.sequentialNumberedInstructions,
                        shape.bytesPerInstruction, shape.remainingUninterpretedBytes))
                }
                if (evidence.moduleNameMismatch) add(
                    context.getString(R.string.cal_gm_dps_archive_name_difference))
            }
            inspection.gmDpsStandaloneBinaryFraming?.let { shape ->
                add(context.getString(R.string.cal_gm_dps_archive_framing,
                    shape.headerBytes, shape.sequentialNumberedInstructions,
                    shape.bytesPerInstruction, shape.remainingUninterpretedBytes))
            }
            inspection.gmDpsTemplateEvidence?.let { template ->
                add(context.getString(R.string.cal_gm_dps_template_rows,
                    template.declaredArchiveEntries,template.utilityFileDescriptionCount,
                    template.calibrationDescriptionCount))
            }
            inspection.gmDpsTemplateBundleEvidence?.let { bundle ->
                add(context.getString(R.string.cal_gm_dps_template_bundle,
                    bundle.templates,bundle.minimumDeclaredItems,
                    bundle.maximumDeclaredItems,bundle.totalCalibrationDescriptions))
                add(context.getString(if (bundle.matchesSuppliedOriginalZipBytes)
                    R.string.cal_gm_dps_exact_source_match
                    else R.string.cal_gm_dps_known_layout_different_source))
            }
        }
        if (!inspection.valid && inspection.format in setOf(CalibrationFileFormat.INTEL_HEX, CalibrationFileFormat.MOTOROLA_S_RECORD)) {
            return listOf(context.getString(R.string.cal_warning_invalid_file))
        }
        return when (inspection.format) {
            CalibrationFileFormat.RAW_BINARY -> listOf(context.getString(R.string.cal_warning_binary_integrity))
            CalibrationFileFormat.UNKNOWN -> listOf(context.getString(R.string.cal_warning_unknown_format))
            CalibrationFileFormat.GM_DPS_UTILITY -> listOf(context.getString(R.string.cal_warning_dps_utility))
            CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA ->
                listOf(context.getString(R.string.cal_warning_gm_dps_xsd))
            CalibrationFileFormat.ZIP_ARCHIVE -> {
                if (!inspection.valid) {
                    val warning = inspection.warnings.firstOrNull().orEmpty()
                    listOf(context.getString(
                        if (warning.contains("limite", ignoreCase = true)) R.string.cal_warning_archive_limit
                        else R.string.cal_warning_original_file_preserved
                    ))
                } else {
                    buildList {
                        add(context.getString(R.string.cal_warning_archive_preserved))
                        inspection.warnings.firstOrNull { it.startsWith("Fichiers détectés :") }?.let {
                            add(context.getString(R.string.cal_warning_archive_files, it.substringAfter(':').trim()))
                        }
                    }
                }
            }
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT -> listOf(context.getString(R.string.cal_warning_external_project))
            CalibrationFileFormat.EXTERNAL_DEFINITION -> listOf(context.getString(R.string.cal_warning_external_definition))
            CalibrationFileFormat.INTEL_HEX -> if (inspection.warnings.isNotEmpty()) listOf(context.getString(R.string.cal_warning_address_span_large)) else emptyList()
            CalibrationFileFormat.MOTOROLA_S_RECORD -> emptyList()
        }
    }

    fun inspectPhysicalRecoveryFolder(uri: Uri, identity: PhysicalRecoveryIdentity) {
        if (!requirePremiumLicense() || !identity.valid) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        if (_calibrationWorkspace.value.physicalRecoveryReading || _calibrationWorkspace.value.physicalRecoveryExporting) return
        fun current() = canResumeExport(generation, owner) && hasPremiumLicense()
        _calibrationWorkspace.update { it.copy(physicalRecoveryReading = true, physicalRecoveryResult = null,
            physicalRecoveryFolderUri = null, physicalRecoveryIdentity = identity,
            physicalRecoveryFailed = false, physicalRecoveryExportMessage = null,
            physicalRecoveryHistory = null, physicalRecoveryHistoryUris = emptyList(),
            physicalRecoveryHistoryMessage = null) }
        calibrationScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val app = host.getApplication<Application>()
                    PhysicalRecoveryFolder.inspect(app.contentResolver, uri, app.cacheDir, identity, ::current)
                }
                if (current()) _calibrationWorkspace.update {
                    it.copy(physicalRecoveryResult = report,physicalRecoveryFolderUri = uri)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(physicalRecoveryFailed = true) }
            } finally {
                if (isCurrentAccountGeneration(generation))
                    _calibrationWorkspace.update { it.copy(physicalRecoveryReading = false) }
            }
        }
    }

    fun exportPhysicalRecoveryInspection(identity: PhysicalRecoveryIdentity,
        report: com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.Report) {
        if (!requirePremiumLicense() || !report.verified || report.snapshotSha256 == null ||
            report.journalSha256 == null) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val source = _calibrationWorkspace.value.physicalRecoveryFolderUri ?: return
        fun current(): Boolean {
            val state = _calibrationWorkspace.value
            return canResumeExport(generation, owner) && hasPremiumLicense() &&
                !state.physicalRecoveryReading && state.physicalRecoveryIdentity == identity &&
                state.physicalRecoveryResult === report && state.physicalRecoveryFolderUri == source
        }
        if (!current() || _calibrationWorkspace.value.physicalRecoveryExporting) return
        _calibrationWorkspace.update { it.copy(physicalRecoveryExporting = true,physicalRecoveryExportMessage = null) }
        calibrationScope.launch(Dispatchers.IO) {
            var evidenceChanged=false
            suspend fun requireSourceUnchanged() {
                check(current())
                try {
                    val app=host.getApplication<Application>()
                    val fresh=PhysicalRecoveryFolder.inspect(app.contentResolver,source,app.cacheDir,identity,::current)
                    com.camarodiag.gen5.data.obd.EcuPhysicalBackupInspection.requireSameVerifiedEvidence(report,fresh)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { evidenceChanged=true;throw error }
                check(current())
            }
            try {
                requireSourceUnchanged()
                val now=System.currentTimeMillis()
                val bytes=PhysicalRecoveryEvidenceJson.encode(identity,report,now,
                    com.camarodiag.gen5.BuildConfig.VERSION_NAME).toByteArray(Charsets.UTF_8)
                val path=CamaroDiagExportStorage.write(host.getApplication<Application>(),
                    "CamaroDiag_ECU_recovery_inspection_${now}.json","application/json",
                    category=CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish={check(current())},
                    verifyStaged={ input ->
                        PhysicalRecoveryEvidenceJson.requireExactJson(input,bytes)
                        // Source may have changed while the report was staged.
                        requireSourceUnchanged()
                    }) { it.write(bytes) }
                _calibrationWorkspace.update { state ->
                    if(current() && state.physicalRecoveryResult === report)
                        state.copy(physicalRecoveryExportMessage=localizedContext.getString(R.string.cal_recovery_export_success,path))
                    else state
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                _calibrationWorkspace.update { state ->
                    if(current() && state.physicalRecoveryResult === report) {
                        if(evidenceChanged) state.copy(physicalRecoveryResult=null,physicalRecoveryFolderUri=null,
                            physicalRecoveryFailed=true,physicalRecoveryExportMessage=localizedContext.getString(R.string.recovery_source_changed))
                        else state.copy(physicalRecoveryExportMessage=localizedContext.getString(R.string.cal_recovery_export_failed))
                    } else state
                }
            } finally {
                if(isCurrentAccountGeneration(generation))
                    _calibrationWorkspace.update { it.copy(physicalRecoveryExporting=false) }
            }
        }
    }

    fun inspectPhysicalRecoveryHistory(identity: PhysicalRecoveryIdentity, trees: List<Uri>) {
        if (!requirePremiumLicense() || !identity.valid ||
            trees.size !in 2..PhysicalRecoveryHistory.MAX_SNAPSHOTS) return
        val sources = trees.toList()
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        if (_calibrationWorkspace.value.physicalRecoveryReading ||
            _calibrationWorkspace.value.physicalRecoveryExporting) return
        fun current() = canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && _calibrationWorkspace.value.physicalRecoveryHistoryUris == sources
        _calibrationWorkspace.update { it.copy(
            physicalRecoveryReading = true,
            physicalRecoveryHistory = null,
            physicalRecoveryHistoryUris = sources,
            physicalRecoveryHistoryMessage = null,
            physicalRecoveryResult = null,
            physicalRecoveryFolderUri = null,
            physicalRecoveryIdentity = null,
            physicalRecoveryFailed = false,
            physicalRecoveryExportMessage = null) }
        calibrationScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val app = host.getApplication<Application>()
                    PhysicalRecoveryHistory.inspect(app.contentResolver, sources, app.cacheDir,
                        identity, ::current)
                }
                if (current()) _calibrationWorkspace.update { it.copy(physicalRecoveryHistory = report) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(
                    physicalRecoveryHistoryMessage = localizedContext.getString(R.string.cal_recovery_folder_failed)) }
            } finally {
                if (isCurrentAccountGeneration(generation)) _calibrationWorkspace.update {
                    it.copy(physicalRecoveryReading = false)
                }
            }
        }
    }

    fun exportPhysicalRecoveryHistory(report: PhysicalRecoveryHistory.Report) {
        if (!requirePremiumLicense() || !report.verified) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val sources = _calibrationWorkspace.value.physicalRecoveryHistoryUris.toList()
        fun current(): Boolean {
            val state = _calibrationWorkspace.value
            return canResumeExport(generation, owner) && hasPremiumLicense() &&
                _vehicle.value == profile && !state.physicalRecoveryReading &&
                state.physicalRecoveryHistory === report &&
                state.physicalRecoveryHistoryUris == sources
        }
        if (!current() || sources.size !in 2..PhysicalRecoveryHistory.MAX_SNAPSHOTS ||
            _calibrationWorkspace.value.physicalRecoveryExporting) return
        _calibrationWorkspace.update { it.copy(physicalRecoveryExporting = true,
            physicalRecoveryHistoryMessage = null) }
        calibrationScope.launch(Dispatchers.IO) {
            var evidenceChanged = false
            suspend fun requireSourceUnchanged() {
                check(current())
                try {
                    val app = host.getApplication<Application>()
                    val fresh = PhysicalRecoveryHistory.inspect(app.contentResolver, sources,
                        app.cacheDir, report.identity, ::current)
                    PhysicalRecoveryHistory.requireSameVerifiedEvidence(report, fresh)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    evidenceChanged = true
                    throw error
                }
                check(current())
            }
            try {
                requireSourceUnchanged()
                val bytes = PhysicalRecoveryHistoryJson.encode(report).toByteArray(Charsets.UTF_8)
                val now = System.currentTimeMillis()
                val path = CamaroDiagExportStorage.write(host.getApplication<Application>(),
                    "CamaroDiag_ECU_recovery_history_${now}.json", "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = { check(current()) },
                    verifyStaged = { input ->
                        PhysicalRecoveryEvidenceJson.requireExactJson(input, bytes)
                        requireSourceUnchanged()
                    }) { it.write(bytes) }
                _calibrationWorkspace.update { state ->
                    if (current()) state.copy(physicalRecoveryHistoryMessage =
                        localizedContext.getString(R.string.cal_recovery_export_success, path))
                    else state
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _calibrationWorkspace.update { state ->
                    if (!current()) state
                    else if (evidenceChanged) state.copy(physicalRecoveryHistory = null,
                        physicalRecoveryHistoryMessage = localizedContext.getString(R.string.recovery_source_changed))
                    else state.copy(physicalRecoveryHistoryMessage =
                        localizedContext.getString(R.string.cal_recovery_export_failed))
                }
            } finally {
                if (isCurrentAccountGeneration(generation)) _calibrationWorkspace.update {
                    it.copy(physicalRecoveryExporting = false)
                }
            }
        }
    }

    fun verifyEcuBackup(uri: Uri) {
        if (!requirePremiumLicense()) return
        if (_calibrationWorkspace.value.archiveVerification == ArchiveVerification.Reading) return
        val generation = accountSessionGeneration
        _calibrationWorkspace.update { it.copy(archiveVerification = ArchiveVerification.Reading) }
        calibrationScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val resolver = host.getApplication<Application>().contentResolver
                    val stream = requireNotNull(resolver.openInputStream(uri))
                    // The mobile importer keeps both reads in memory. The limit includes the manifest.
                    val manifest = stream.use {
                        EcuBackupArchive.import(
                            it, EcuBackupArchive.MAX_J2534_IMPORT_UNCOMPRESSED_BYTES
                        ).manifest
                    }
                    ArchiveVerification.Verified(manifest)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ArchiveVerification.Failed
            }
            if (generation == accountSessionGeneration) {
                _calibrationWorkspace.update { it.copy(archiveVerification = result) }
            }
        }
    }

    @Volatile private var calibrationFileImportGeneration = 0L
    @Volatile private var calibrationMapOperationGeneration = 0L
    @Volatile private var calibrationMapOperationJob: Job? = null
    @Volatile private var partialWritePreviewGeneration = 0L
    @Volatile private var partialWritePreviewJob: Job? = null

    /** Invalidates and cancels the latest table operation before its source workspace is replaced. */
    private fun invalidateCalibrationMapOperation(): Long {
        val generation = ++calibrationMapOperationGeneration
        calibrationMapOperationJob?.cancel()
        calibrationMapOperationJob = null
        return generation
    }

    fun importCalibrationFile(uri: Uri) {
        if (!requirePremiumLicense()) return
        if (_calibrationWorkspace.value.mapDirty) return
        val owner = authenticatedAccountUid ?: return
        val accountGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val importGeneration = ++calibrationFileImportGeneration
        invalidateCalibrationMapOperation()
        fun current() = canResumeExport(accountGeneration, owner) &&
            _vehicle.value == profile && importGeneration == calibrationFileImportGeneration &&
            hasPremiumLicense()
        calibrationScope.launch(Dispatchers.IO) {
            var staged: File? = null
            var importedBytes: ByteArray? = null
            try {
                if (!current()) return@launch
                val resolver = host.getApplication<Application>().contentResolver
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: uri.lastPathSegment ?: "calibration.bin"
                val selectedBytes = resolver.openInputStream(uri)?.use { input ->
                    val output = WipingByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    try {
                        var total = 0
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            check(current())
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 32 * 1024 * 1024) { "Fichier trop volumineux (limite locale : 32 Mio)." }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } finally {
                        buffer.fill(0)
                        output.wipe()
                    }
                } ?: error("Impossible d'ouvrir le fichier sélectionné.")
                importedBytes = selectedBytes
                require(selectedBytes.isNotEmpty()) { "Le fichier sélectionné est vide." }
                val digest = MessageDigest.getInstance("SHA-256").digest(selectedBytes)
                val sha256 = try {
                    digest.joinToString("") { "%02x".format(it) }
                } finally {
                    digest.fill(0)
                }
                val phz = if (displayName.endsWith(".phz", ignoreCase = true)) {
                    val context = currentCoroutineContext()
                    PcmHammerPackageInspection.inspect(selectedBytes) { context.ensureActive(); check(current()) }
                } else null
                val inspectionContext = currentCoroutineContext()
                val inspection = if (phz != null) CalibrationFileInspection(
                    CalibrationFileFormat.ZIP_ARCHIVE, true, "PHZ v1",
                    phz.verifiedBytes, phz.images.size, emptyList(), "SHA-256", emptyList()
                ) else CalibrationFileInspector.inspect(displayName, selectedBytes) {
                    inspectionContext.ensureActive()
                    check(current())
                }
                val phzWarnings = phz?.let { packageReport ->
                    buildList {
                        add(localizedContext.getString(R.string.cal_phz_notice))
                        add(localizedContext.getString(R.string.cal_phz_counts,
                            packageReport.embeddedCount, packageReport.unresolvedReferences))
                        packageReport.declaredVin?.let { vin ->
                            if (vin != profile.vin.trim().uppercase(java.util.Locale.ROOT))
                                add(localizedContext.getString(R.string.cal_phz_vin_unmatched))
                        }
                        packageReport.images.take(20).forEach { image ->
                            val detail = listOfNotNull(image.moduleType, image.target,
                                image.osid?.let { "OSID $it" }, image.partNumber?.let { "PN $it" },
                                image.size?.let { "$it B" }).joinToString(" · ")
                            add(detail + " · " + localizedContext.getString(
                                if (image.embedded) R.string.cal_phz_embedded else R.string.cal_phz_reference))
                        }
                        if (packageReport.images.size > 20)
                            add(localizedContext.getString(R.string.cal_phz_more, packageReport.images.size - 20))
                    }
                }
                val storageDir = File(host.getApplication<Application>().filesDir, "calibrations")
                check(storageDir.exists() || storageDir.mkdirs()) { "Impossible de créer le dossier local des cartographies." }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "calibration.bin" }
                val storedFile = File.createTempFile("original_", "_$safeName", storageDir)
                staged = storedFile
                storedFile.writeBytes(selectedBytes)
                // GM DPS utility opcodes/action bytes are not ECU maps and
                // must not appear in the calibration hex preview.
                val preview = if (inspection.maintenanceUtilityNotCalibration ||
                    inspection.gmDpsSchemaEvidence != null) ""
                    else selectedBytes.take(64).joinToString(" ") { "%02X".format(it) }
                withContext(Dispatchers.Main) {
                    if (!current()) return@withContext
                    val previousState = _calibrationWorkspace.value
                    if (previousState.mapDirty) return@withContext
                previousState.importedFilePath?.let { previousPath ->
                    if (previousPath != storedFile.absolutePath) runCatching { File(previousPath).delete() }
                }
                previousState.activeFilePath?.takeIf { it != previousState.importedFilePath }?.let { activePath ->
                    if (activePath != storedFile.absolutePath) runCatching { File(activePath).delete() }
                }
                _calibrationWorkspace.value.comparisonFilePath?.let { comparisonPath ->
                    runCatching { File(comparisonPath).delete() }
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    importedFileName = displayName,
                    importedFileSize = selectedBytes.size.toLong(),
                    importedFileSha256 = sha256,
                    importedFilePreview = preview,
                    importedFilePath = storedFile.absolutePath,
                    activeFilePath = storedFile.absolutePath,
                    mapDefinitions = emptyList(),
                    selectedMapId = null,
                    mapValues = emptyList(),
                    mapXAxisValues = emptyList(),
                    mapYAxisValues = emptyList(),
                    mapDefinitionsWarnings = emptyList(),
                    mapDirty = false,
                    mapError = null,
                    inspectionFormat = inspection.format.name,
                    inspectionSummary = if (phz != null) localizedContext.getString(R.string.cal_phz_summary)
                        else localizedInspectionSummary(inspection, displayName),
                    inspectionPayloadBytes = inspection.payloadBytes,
                    inspectionRecordCount = inspection.recordCount,
                    inspectionChecksumStatus = if (phz != null) localizedContext.getString(R.string.cal_phz_checksum)
                        else localizedInspectionChecksum(inspection),
                    inspectionAddressRanges = inspection.addressRanges.map { localizedContext.getString(R.string.cal_address_range, it.start.toString(16).uppercase(), it.endInclusive.toString(16).uppercase(), it.length) },
                    inspectionWarnings = phzWarnings ?: localizedInspectionWarnings(inspection),
                    comparisonFileName = null,
                    comparisonFilePath = null,
                    comparisonFileSize = null,
                    comparisonSummary = null,
                    comparisonChangedBytes = null,
                    comparisonAppendedBytes = null,
                    comparisonMissingBytes = null,
                    comparisonRanges = emptyList(),
                    comparisonIdentical = null,
                    partialWriteSummary = null,
                    partialWriteChangedBytes = null,
                    partialWriteSectorAddresses = emptyList(),
                    message = localizedContext.getString(R.string.msg_cal_file_imported)
                )
                    staged = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.msg_cal_file_import_failed))
                }
            } finally {
                importedBytes?.fill(0)
                staged?.let { runCatching { it.delete() } }
            }
        }
    }

    /** Imports a second raw BIN image and compares it byte-for-byte with the loaded reference. */
    fun importComparisonCalibrationFile(uri: Uri) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val accountGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val snapshot = _calibrationWorkspace.value
        val importGeneration = ++calibrationFileImportGeneration
        fun current() = canResumeExport(accountGeneration, owner) &&
            _vehicle.value == profile && importGeneration == calibrationFileImportGeneration &&
            hasPremiumLicense() && _calibrationWorkspace.value.importedFilePath == snapshot.importedFilePath &&
            _calibrationWorkspace.value.activeFilePath == snapshot.activeFilePath
        calibrationScope.launch(Dispatchers.IO) {
            var staged: File? = null
            var comparisonBytes: ByteArray? = null
            var referenceBytes: ByteArray? = null
            try {
                if (!current()) return@launch
                require(snapshot.importedFilePath != null && snapshot.inspectionFormat == "RAW_BINARY") {
                    "Charge d'abord une image de référence BIN brute."
                }
                val resolver = host.getApplication<Application>().contentResolver
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?: uri.lastPathSegment ?: "modified.bin"
                val selectedBytes = resolver.openInputStream(uri)?.use { input ->
                    val output = WipingByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    try {
                        var total = 0
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            check(current())
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 32 * 1024 * 1024) { "Fichier trop volumineux (limite locale : 32 Mio)." }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } finally {
                        buffer.fill(0)
                        output.wipe()
                    }
                } ?: error("Impossible d'ouvrir le second fichier.")
                comparisonBytes = selectedBytes
                require(selectedBytes.isNotEmpty()) { "Le fichier sélectionné est vide." }
                val inspectionContext = currentCoroutineContext()
                val inspection = CalibrationFileInspector.inspect(displayName, selectedBytes) {
                    inspectionContext.ensureActive()
                    check(current())
                }
                require(inspection.format.name == "RAW_BINARY") {
                    "La comparaison octet par octet nécessite un second fichier BIN brut."
                }
                val reference = File(snapshot.activeFilePath ?: snapshot.importedFilePath)
                check(reference.isFile && reference.exists()) { "Le fichier BIN de référence est introuvable." }
                val referenceReadContext = currentCoroutineContext()
                val referenceImage = readBoundedCalibrationFile(reference) {
                    referenceReadContext.ensureActive()
                    check(current())
                }
                referenceBytes = referenceImage
                val comparisonContext = currentCoroutineContext()
                val comparison = CalibrationBinaryComparer.compare(referenceImage, selectedBytes) {
                    comparisonContext.ensureActive()
                    check(current())
                }
                val storageDir = File(host.getApplication<Application>().filesDir, "calibrations")
                check(storageDir.exists() || storageDir.mkdirs()) { "Impossible de créer le dossier local des cartographies." }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "modified.bin" }
                val storedFile = File.createTempFile("comparison_", "_$safeName", storageDir)
                staged = storedFile
                storedFile.writeBytes(selectedBytes)
                val summary = when {
                    comparison.identical -> localizedContext.getString(R.string.cal_comparison_identical)
                    comparison.referenceSize != comparison.modifiedSize -> localizedContext.getString(
                        R.string.cal_comparison_size_diff, comparison.comparedBytes
                    )
                    else -> localizedContext.getString(
                        R.string.cal_comparison_different_ranges,
                        comparison.changedBytes,
                        comparison.changedRanges.size + comparison.omittedRangeCount
                    )
                }
                val ranges = comparison.changedRanges.take(25).map {
                    localizedContext.getString(
                        R.string.cal_comparison_range,
                        it.startOffset.toString(16).uppercase().padStart(8, '0'),
                        it.endOffsetInclusive.toString(16).uppercase().padStart(8, '0'),
                        it.changedBytes
                    )
                } + if (comparison.omittedRangeCount > 0) listOf(
                    localizedContext.getString(R.string.cal_comparison_more_ranges, comparison.omittedRangeCount)
                ) else emptyList()
                withContext(Dispatchers.Main) {
                    if (!current()) return@withContext
                    val previous = _calibrationWorkspace.value
                    _calibrationWorkspace.value = previous.copy(
                    comparisonFileName = displayName,
                    comparisonFilePath = storedFile.absolutePath,
                    comparisonFileSize = selectedBytes.size.toLong(),
                    comparisonSummary = summary,
                    comparisonChangedBytes = comparison.changedBytes,
                    comparisonAppendedBytes = comparison.appendedBytes,
                    comparisonMissingBytes = comparison.missingBytes,
                    comparisonRanges = ranges,
                    comparisonIdentical = comparison.identical,
                    partialWriteSummary = null,
                    partialWriteChangedBytes = null,
                    partialWriteSectorAddresses = emptyList(),
                    message = localizedContext.getString(R.string.msg_cal_comparison_complete)
                )
                    staged = null
                    previous.comparisonFilePath?.let { previousPath ->
                        if (previousPath != storedFile.absolutePath) runCatching { File(previousPath).delete() }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) _calibrationWorkspace.update {
                    it.copy(message = localizedContext.getString(R.string.msg_cal_comparison_failed))
                }
            } finally {
                comparisonBytes?.fill(0)
                referenceBytes?.fill(0)
                staged?.let { runCatching { it.delete() } }
            }
        }
    }

    /**
     * Calculates a read-only preview of physical erase-sector impact.
     * Geometry is user supplied and remains UNVERIFIED, even when the calculation succeeds.
     */
    fun previewPartialCalibrationWrite(
        regionStartAddress: Long,
        eraseBlockBytes: Int,
        programBlockBytes: Int
    ) {
        if (!requirePremiumLicense()) return
        // Capture every input on the caller thread. A queued IO coroutine must not
        // silently bind old geometry to a newer file or vehicle workspace.
        val previewGeneration = ++partialWritePreviewGeneration
        partialWritePreviewJob?.cancel()
        partialWritePreviewJob = null
        val ownerGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val snapshot = _calibrationWorkspace.value

        fun workspaceMatches(latest: CalibrationWorkspaceState) =
            latest.importedFilePath == snapshot.importedFilePath &&
                latest.activeFilePath == snapshot.activeFilePath &&
                latest.comparisonFilePath == snapshot.comparisonFilePath &&
                latest.inspectionFormat == snapshot.inspectionFormat &&
                latest.mapDirty == snapshot.mapDirty

        fun current(latest: CalibrationWorkspaceState = _calibrationWorkspace.value) =
            previewGeneration == partialWritePreviewGeneration &&
                isCurrentAccountGeneration(ownerGeneration) &&
                hasPremiumLicense() &&
                _vehicle.value == profile &&
                fileGeneration == calibrationFileImportGeneration &&
                workspaceMatches(latest)

        _calibrationWorkspace.update { latest ->
            if (current(latest)) latest.copy(
                partialWriteSummary = null,
                partialWriteChangedBytes = null,
                partialWriteSectorAddresses = emptyList()
            ) else latest
        }

        val job = calibrationScope.launch(Dispatchers.IO) {
            var originalBytes: ByteArray? = null
            var modifiedBytes: ByteArray? = null
            var sectorPlan: EcuPartialWritePlanner.Preview? = null
            try {
                if (!current()) return@launch
                require(snapshot.inspectionFormat == "RAW_BINARY" &&
                    snapshot.comparisonFilePath != null && !snapshot.mapDirty) {
                    "Apply or discard pending table edits before planning a binary write preview."
                }
                val original = File(
                    snapshot.activeFilePath ?: snapshot.importedFilePath
                    ?: error("No original image is available.")
                )
                val modified = File(snapshot.comparisonFilePath)
                require(original.isFile && modified.isFile &&
                    original.length() in 1..(32L * 1024 * 1024) &&
                    modified.length() in 1..(32L * 1024 * 1024)
                ) { "Unsupported or missing ECU image." }
                val planningContext = currentCoroutineContext()
                fun requirePlanningContextCurrent() {
                    planningContext.ensureActive()
                    if (!current()) throw CancellationException("Calibration preview context changed")
                }
                val originalImage = readBoundedCalibrationFile(original, guard = ::requirePlanningContextCurrent)
                originalBytes = originalImage
                val modifiedImage = readBoundedCalibrationFile(modified, guard = ::requirePlanningContextCurrent)
                modifiedBytes = modifiedImage
                val plan = EcuPartialWritePlanner.preview(
                    EcuPartialWritePlanner.Layout(
                        regionStartAddress = regionStartAddress,
                        regionSize = originalImage.size.toLong(),
                        eraseBlockBytes = eraseBlockBytes,
                        programBlockBytes = programBlockBytes,
                        mapVerifiedForTargetEcu = false
                    ),
                    originalImage,
                    modifiedImage
                ) {
                    requirePlanningContextCurrent()
                }
                sectorPlan = plan
                requirePlanningContextCurrent()
                val summary = localizedContext.getString(
                    R.string.cal_expert_patch_summary,
                    plan.changedBytes,
                    plan.affectedSectors.size
                )
                val addresses = plan.affectedSectors.take(16).map {
                    "0x" + it.absoluteAddress.toString(16).uppercase()
                }
                // Compare-and-set plus the request token prevents a slower,
                // superseded preview from replacing the newest result.
                while (true) {
                    val latest = _calibrationWorkspace.value
                    if (!current(latest)) throw CancellationException(
                        "Calibration preview was superseded before publication")
                    val updated = latest.copy(
                        partialWriteSummary = summary,
                        partialWriteChangedBytes = plan.changedBytes,
                        partialWriteSectorAddresses = addresses
                    )
                    if (_calibrationWorkspace.compareAndSet(latest, updated)) break
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _calibrationWorkspace.update { latest ->
                    if (current(latest)) latest.copy(
                        partialWriteSummary = host.getApplication<Application>()
                            .getString(R.string.cal_expert_patch_invalid),
                        partialWriteChangedBytes = null,
                        partialWriteSectorAddresses = emptyList()
                    ) else latest
                }
            } finally {
                sectorPlan?.affectedSectors?.forEach { sector ->
                    sector.originalBytes.fill(0)
                    sector.patchedBytes.fill(0)
                }
                originalBytes?.fill(0)
                modifiedBytes?.fill(0)
            }
        }
        partialWritePreviewJob = job
        job.invokeOnCompletion {
            if (partialWritePreviewJob === job) partialWritePreviewJob = null
        }
    }

    fun exportCalibrationDefinitionTemplate(fileName: String) {
        if (!requirePremiumLicense()) return
        val exportGeneration = accountSessionGeneration
        fun current() = isCurrentAccountGeneration(exportGeneration) && hasPremiumLicense()
        calibrationScope.launch {
            try {
                val savedPath = CamaroDiagExportStorage.write(host.getApplication<Application>(), fileName, "text/tab-separated-values",
                    category = CamaroDiagExportStorage.Category.CALIBRATIONS, beforePublish = { check(current()) }
                ) { it.write(CalibrationTableCodec.template.toByteArray(Charsets.UTF_8)) }
                _calibrationWorkspace.update { state ->
                    if (current()) state.copy(
                        message = localizedContext.getString(R.string.msg_cal_template_exported) + "\n" + savedPath
                    ) else state
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _calibrationWorkspace.update { state ->
                    if (current()) state.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_template_export_failed)
                    ) else state
                }
            }
        }
    }

    /** Imports a semicolon-separated table-definition file supplied for the exact calibration image. */
    fun importCalibrationDefinitions(uri: Uri) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val current = _calibrationWorkspace.value
        if (current.mapDirty) return
        val operationGeneration = invalidateCalibrationMapOperation()
        fun stillCurrent() = operationGeneration == calibrationMapOperationGeneration &&
            canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && fileGeneration == calibrationFileImportGeneration
        val job = calibrationScope.launch(Dispatchers.IO) {
            var binaryBytes: ByteArray? = null
            try {
                check(stillCurrent())
                require(current.importedFilePath != null && current.inspectionFormat == "RAW_BINARY") {
                    "Importe d'abord une image BIN brute."
                }
                val resolver = host.getApplication<Application>().contentResolver
                val text = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val result = StringBuilder()
                    val buffer = CharArray(4096)
                    try {
                        var total = 0
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            check(stillCurrent())
                            val count = reader.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= 1024 * 1024) { "Le fichier de définitions dépasse 1 Mio." }
                            result.append(buffer, 0, count)
                        }
                        result.toString()
                    } finally {
                        buffer.fill('\u0000')
                    }
                } ?: error("Impossible d'ouvrir le fichier de définitions.")
                val parsed = CalibrationTableCodec.parseDefinitions(text)
                val metadata = parsed.metadata
                    ?: error("Métadonnées obligatoires absentes : VIN, CAL ID, CVN, OS, matériel et SHA-256 source requis.")
                val workingFile = File(current.activeFilePath ?: current.importedFilePath!!)
                check(workingFile.isFile && workingFile.exists()) { "L'image BIN active est introuvable." }
                val imageReadContext = currentCoroutineContext()
                val imageBytes = readBoundedCalibrationFile(workingFile) {
                    imageReadContext.ensureActive()
                    check(stillCurrent())
                }
                binaryBytes = imageBytes
                val validationIssues = CalibrationTableCodec.validateMetadataForImage(
                    metadata = metadata,
                    selectedVin = profile.vin,
                    ecuVin = current.ecuVinResponse,
                    binary = imageBytes,
                    ecuCalibrationIds = current.calibrationIdResponse.lineSequence().toList(),
                    ecuCvns = current.cvnResponse.lineSequence().toList()
                )
                require(validationIssues.isEmpty()) {
                    "Définitions refusées : " + validationIssues.joinToString(" ")
                }
                val first = parsed.definitions.first()
                val decoded = CalibrationTableCodec.decode(imageBytes, first)
                val next = current.copy(
                    mapDefinitions = parsed.definitions,
                    selectedMapId = first.id,
                    mapValues = decoded.values.map { row -> row.map(CalibrationTableCodec::formatEngineeringValue) },
                    mapXAxisValues = decoded.xAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapYAxisValues = decoded.yAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapDefinitionsWarnings = parsed.warnings.map { warning ->
                        when {
                            warning.startsWith("Métadonnées de calibration absentes") ->
                                localizedContext.getString(R.string.cal_warning_metadata_missing)
                            warning.startsWith("OS et référence matérielle saisis") ->
                                localizedContext.getString(R.string.cal_warning_os_hardware_metadata)
                            warning.startsWith("Des zones de tables ou d'axes") ->
                                localizedContext.getString(R.string.cal_warning_overlapping_regions)
                            else -> localizedContext.getString(R.string.cal_warning_import_review)
                        }
                    } + localizedContext.getString(R.string.cal_warning_os_hardware_not_read),
                    mapDirty = false,
                    mapError = null,
                    message = localizedContext.getString(R.string.msg_cal_definitions_loaded, parsed.definitions.size)
                )
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, next)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, current.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_definitions_import_failed),
                        message = localizedContext.getString(R.string.msg_cal_definitions_import_failed)
                    ))
                }
            } finally {
                binaryBytes?.fill(0)
            }
        }
        calibrationMapOperationJob = job
        job.invokeOnCompletion {
            if (calibrationMapOperationJob === job) calibrationMapOperationJob = null
        }
    }

    fun selectCalibrationMap(mapId: String) = loadCalibrationMap(mapId, discardEdits = false)

    private fun loadCalibrationMap(mapId: String, discardEdits: Boolean) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val current = _calibrationWorkspace.value
        if (current.mapDirty && (!discardEdits || mapId != current.selectedMapId)) return
        val operationGeneration = invalidateCalibrationMapOperation()
        fun stillCurrent() = operationGeneration == calibrationMapOperationGeneration &&
            canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && fileGeneration == calibrationFileImportGeneration
        val job = calibrationScope.launch(Dispatchers.IO) {
            var binaryBytes: ByteArray? = null
            try {
            check(stillCurrent())
            val definition = current.mapDefinitions.firstOrNull { it.id == mapId }
                ?: error("Définition de table introuvable.")
            val path = current.activeFilePath ?: current.importedFilePath
                ?: error("Aucun fichier BIN chargé.")
            val file = File(path)
            check(file.isFile && file.exists()) { "Le fichier BIN actif est introuvable." }
            val imageReadContext = currentCoroutineContext()
            val imageBytes = readBoundedCalibrationFile(file) {
                imageReadContext.ensureActive()
                check(stillCurrent())
            }
            binaryBytes = imageBytes
            val decoded = CalibrationTableCodec.decode(imageBytes, definition)
            val next = current.copy(
                selectedMapId = mapId,
                mapValues = decoded.values.map { row -> row.map(CalibrationTableCodec::formatEngineeringValue) },
                mapXAxisValues = decoded.xAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                mapYAxisValues = decoded.yAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                mapDirty = false,
                mapError = null
            )
            withContext(Dispatchers.Main) {
                if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, next)
            }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, current.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_map_read_failed)
                    ))
                }
            } finally {
                binaryBytes?.fill(0)
            }
        }
        calibrationMapOperationJob = job
        job.invokeOnCompletion {
            if (calibrationMapOperationJob === job) calibrationMapOperationJob = null
        }
    }

    fun updateCalibrationCell(row: Int, column: Int, value: String) {
        if (!requirePremiumLicense()) return
        invalidateCalibrationMapOperation()
        val current = _calibrationWorkspace.value
        if (row !in current.mapValues.indices || column !in current.mapValues[row].indices) return
        val updated = current.mapValues.mapIndexed { rowIndex, cells ->
            if (rowIndex != row) cells else cells.mapIndexed { columnIndex, old ->
                if (columnIndex == column) value else old
            }
        }
        _calibrationWorkspace.value = current.copy(mapValues = updated, mapDirty = true, mapError = null)
    }

    fun discardCalibrationTableChanges() {
        _calibrationWorkspace.value.selectedMapId?.let { loadCalibrationMap(it, discardEdits = true) }
    }

    /** Saves edited cells to a new local BIN image. No ECU programming command is sent. */
    fun applyCalibrationTableEdits() {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val fileGeneration = calibrationFileImportGeneration
        val current = _calibrationWorkspace.value
        if (!current.mapDirty) return
        val operationGeneration = invalidateCalibrationMapOperation()
        fun stillCurrent() = operationGeneration == calibrationMapOperationGeneration &&
            canResumeExport(generation, owner) && hasPremiumLicense() &&
            _vehicle.value == profile && fileGeneration == calibrationFileImportGeneration
        val job = calibrationScope.launch(Dispatchers.IO) {
            var createdFile: File? = null
            var sourceBytes: ByteArray? = null
            var modifiedBytes: ByteArray? = null
            try {
                check(stillCurrent())
                val mapId = current.selectedMapId ?: error("Aucune table sélectionnée.")
                val definition = current.mapDefinitions.firstOrNull { it.id == mapId }
                    ?: error("Définition de table introuvable.")
                val activePath = current.activeFilePath ?: current.importedFilePath
                    ?: error("Aucun fichier BIN chargé.")
                val source = File(activePath)
                check(source.isFile && source.exists()) { "Fichier BIN actif introuvable." }
                val editedValues = current.mapValues.mapIndexed { row, cells ->
                    cells.mapIndexed { column, value ->
                        value.replace(',', '.').toDoubleOrNull()
                            ?: error("Valeur non numérique à la cellule ligne ${row + 1}, colonne ${column + 1}.")
                    }
                }
                val imageReadContext = currentCoroutineContext()
                val originalBytes = readBoundedCalibrationFile(source) {
                    imageReadContext.ensureActive()
                    check(stillCurrent())
                }
                sourceBytes = originalBytes
                val editedBytes = CalibrationTableCodec.applyEdits(
                    originalBytes, definition, editedValues, current.mapDefinitions
                )
                modifiedBytes = editedBytes
                check(stillCurrent())
                val directory = File(host.getApplication<Application>().filesDir, "calibrations")
                check(directory.exists() || directory.mkdirs()) { "Impossible de créer le dossier de cartographies." }
                val name = current.importedFileName.orEmpty().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "calibration.bin" }
                createdFile = File.createTempFile("edited_", "_${name.take(100)}", directory)
                createdFile!!.writeBytes(editedBytes)
                check(stillCurrent())
                val digest = MessageDigest.getInstance("SHA-256").digest(editedBytes)
                val hash = try {
                    digest.joinToString("") { "%02x".format(it) }
                } finally {
                    digest.fill(0)
                }
                val inspection = CalibrationFileInspector.inspect(current.importedFileName ?: "calibration.bin", editedBytes)
                val decoded = CalibrationTableCodec.decode(editedBytes, definition)
                check(stillCurrent())
                val next = current.copy(
                    activeFilePath = createdFile!!.absolutePath,
                    importedFileSize = editedBytes.size.toLong(),
                    importedFileSha256 = hash,
                    importedFilePreview = editedBytes.take(64).joinToString(" ") { "%02X".format(it) },
                    inspectionSummary = localizedInspectionSummary(inspection, current.importedFileName ?: "calibration.bin"),
                    inspectionPayloadBytes = inspection.payloadBytes,
                    inspectionRecordCount = inspection.recordCount,
                    inspectionChecksumStatus = localizedInspectionChecksum(inspection),
                    inspectionAddressRanges = inspection.addressRanges.map {
                        localizedContext.getString(R.string.cal_address_range, it.start.toString(16).uppercase(), it.endInclusive.toString(16).uppercase(), it.length)
                    },
                    inspectionWarnings = localizedInspectionWarnings(inspection),
                    mapValues = decoded.values.map { row -> row.map(CalibrationTableCodec::formatEngineeringValue) },
                    mapXAxisValues = decoded.xAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapYAxisValues = decoded.yAxisValues.map(CalibrationTableCodec::formatEngineeringValue),
                    mapDirty = false,
                    mapError = null,
                    message = localizedContext.getString(R.string.msg_cal_table_saved)
                )
                withContext(Dispatchers.Main) {
                    if (stillCurrent() && _calibrationWorkspace.compareAndSet(current, next)) {
                        createdFile = null
                        if (activePath != current.importedFilePath) runCatching { source.delete() }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                withContext(Dispatchers.Main) {
                    if (stillCurrent()) _calibrationWorkspace.compareAndSet(current, current.copy(
                        mapError = localizedContext.getString(R.string.msg_cal_table_edit_failed),
                        message = localizedContext.getString(R.string.msg_cal_table_edit_failed)
                    ))
                }
            } finally {
                // Both arrays contain a complete ECU image. The persisted
                // output file is intentional; the in-memory working copies are not.
                sourceBytes?.fill(0)
                modifiedBytes?.fill(0)
                createdFile?.let { runCatching { it.delete() } }
            }
        }
        calibrationMapOperationJob = job
        job.invokeOnCompletion {
            if (calibrationMapOperationJob === job) calibrationMapOperationJob = null
        }
    }

    fun clearCalibrationFile() {
        calibrationFileImportGeneration++
        invalidateCalibrationMapOperation()
        _calibrationWorkspace.value.importedFilePath?.let { path -> runCatching { File(path).delete() } }
        _calibrationWorkspace.value.activeFilePath?.takeIf { it != _calibrationWorkspace.value.importedFilePath }?.let { path ->
            runCatching { File(path).delete() }
        }
        _calibrationWorkspace.value.comparisonFilePath?.let { path -> runCatching { File(path).delete() } }
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            importedFileName = null,
            importedFileSize = null,
            importedFileSha256 = null,
            importedFilePreview = null,
            importedFilePath = null,
            activeFilePath = null,
            mapDefinitions = emptyList(),
            selectedMapId = null,
            mapValues = emptyList(),
            mapXAxisValues = emptyList(),
            mapYAxisValues = emptyList(),
            mapDefinitionsWarnings = emptyList(),
            mapDirty = false,
            mapError = null,
            inspectionFormat = null,
            inspectionSummary = null,
            inspectionPayloadBytes = null,
            inspectionRecordCount = null,
            inspectionChecksumStatus = null,
            inspectionAddressRanges = emptyList(),
            inspectionWarnings = emptyList(),
            comparisonFileName = null,
            comparisonFilePath = null,
            comparisonFileSize = null,
            comparisonSummary = null,
            comparisonChangedBytes = null,
            comparisonAppendedBytes = null,
            comparisonMissingBytes = null,
            comparisonRanges = emptyList(),
            comparisonIdentical = null,
            partialWriteSummary = null,
            partialWriteChangedBytes = null,
            partialWriteSectorAddresses = emptyList(),
            message = ""
        )
    }

    /** Exports the selected local calibration file through Android's Storage Access Framework. */
    fun exportExternalDumpPair(
        method: EcuBenchExpertPlan.AccessMethod,
        region: EcuBenchExpertPlan.MemoryRegion,
        startAddress: Long,
        originalPath: String,
        comparisonPath: String
    ) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val generation = accountSessionGeneration
        val profile = _vehicle.value
        val snapshot = _calibrationWorkspace.value
        val fileGeneration = calibrationFileImportGeneration
        if (snapshot.importedFilePath != originalPath ||
            snapshot.activeFilePath != originalPath ||
            snapshot.comparisonFilePath != comparisonPath ||
            snapshot.inspectionFormat != "RAW_BINARY" ||
            snapshot.comparisonIdentical != true || snapshot.mapDirty) return
        fun current(latest: CalibrationWorkspaceState = _calibrationWorkspace.value): Boolean {
            return canResumeExport(generation, owner) &&
                fileGeneration == calibrationFileImportGeneration &&
                _vehicle.value == profile && hasPremiumLicense() &&
                latest.importedFilePath == originalPath &&
                latest.activeFilePath == originalPath &&
                latest.comparisonFilePath == comparisonPath &&
                latest.inspectionFormat == snapshot.inspectionFormat &&
                latest.comparisonIdentical == true && !latest.mapDirty
        }
        calibrationScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                require(snapshot.inspectionFormat == "RAW_BINARY")
                val original = File(originalPath)
                val repeated = File(comparisonPath)
                require(original.isFile && repeated.isFile && original.canonicalFile != repeated.canonicalFile)
                val length = original.length()
                require(length in 1L..EcuExternalDumpPair.MAX_DUMP_BYTES.toLong() &&
                    repeated.length() == length)
                val savedPath = CamaroDiagExportStorage.write(host.getApplication<Application>(),
                    "CamaroDiag_ECU_import_${method.name}_${System.currentTimeMillis()}.zip",
                    "application/zip", category = CamaroDiagExportStorage.Category.ECU_BACKUPS, beforePublish = { check(current()) }
                ) { output ->
                    original.inputStream().use { first ->
                        repeated.inputStream().use { second ->
                            // Imported files and the selected vehicle profile do not attest
                            // which controller produced these bytes. Keep controllerLabel absent.
                            EcuExternalDumpPair.export(
                                output, first, second, method, region, startAddress, length.toInt()
                            )
                        }
                    }
                }
                _calibrationWorkspace.update { latest ->
                    if (current(latest)) latest.copy(
                        message = localizedContext.getString(R.string.export_folder_success) + "\n" + savedPath
                    ) else latest
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _calibrationWorkspace.update { latest ->
                    if (current(latest)) latest.copy(
                        message = localizedContext.getString(R.string.export_folder_failed)
                    ) else latest
                }
            }
        }
    }

    fun exportCalibrationFile(fileName: String) {
        if (!requirePremiumLicense()) return
        val owner = authenticatedAccountUid ?: return
        val exportGeneration = accountSessionGeneration
        val profile = _vehicle.value
        val workspace = _calibrationWorkspace.value
        if (workspace.mapDirty) return
        val fileGeneration = calibrationFileImportGeneration
        val selectedPath = workspace.activeFilePath ?: workspace.importedFilePath
        fun current(latest: CalibrationWorkspaceState = _calibrationWorkspace.value): Boolean {
            return canResumeExport(exportGeneration, owner) &&
                _vehicle.value == profile && hasPremiumLicense() &&
                fileGeneration == calibrationFileImportGeneration &&
                latest.importedFilePath == workspace.importedFilePath &&
                latest.activeFilePath == workspace.activeFilePath &&
                !latest.mapDirty &&
                (latest.activeFilePath ?: latest.importedFilePath) == selectedPath
        }
        calibrationScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                val sourcePath = selectedPath ?: error("Aucun fichier de calibration n'est chargé.")
                val source = File(sourcePath)
                check(source.isFile && source.exists()) { "Le fichier local de calibration est introuvable." }
                val savedPath = CamaroDiagExportStorage.write(host.getApplication<Application>(), fileName, "application/octet-stream",
                    category = CamaroDiagExportStorage.Category.CALIBRATIONS, beforePublish = { check(current()) }
                ) { target -> source.inputStream().use { it.copyTo(target) } }
                _calibrationWorkspace.update { latest ->
                    if (current(latest)) latest.copy(
                        message = localizedContext.getString(R.string.msg_cal_file_exported) + "\n" + savedPath
                    ) else latest
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _calibrationWorkspace.update { latest ->
                    if (current(latest)) latest.copy(
                        message = localizedContext.getString(R.string.msg_cal_file_export_failed)
                    ) else latest
                }
            }
        }
    }


    // Enhanced UDS operations reuse the parent’s single transport admission slot.
    private fun launchEnhancedUdsRead(journalDoIp: Boolean = false, block: suspend (() -> Boolean) -> Unit): Boolean =
        host.launchEnhancedUdsRead(journalDoIp = journalDoIp, block = block)

    /**
     * Runs two REAL ECU memory reads through a connected J2534 PC bridge, then
     * saves the resulting integrity-checked ZIP through Android SAF. The PC
     * must independently authorize the target VIN, channel and address map.
     */
    @Volatile private var memoryCaptureGeneration = 0L
    @Volatile internal var memoryCaptureJob: Job? = null
        private set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }

    fun captureJ2534Memory(fileName: String, request: J2534LiveMemoryBackup.Request) {
        if (!requirePremiumLicense()) return
        val beforeCapture = _calibrationWorkspace.value
        if (functionalCampaignBlocked() || beforeCapture.isJ2534MemoryCapturing ||
            beforeCapture.isReading || beforeCapture.isGmlanReading || beforeCapture.isFuelSnapshotReading ||
            beforeCapture.isUdsReading || beforeCapture.doIpReading || beforeCapture.isObdbSignalReading) {
            _calibrationWorkspace.update { it.copy(j2534MemoryCaptureMessage = localizedContext.getString(R.string.can_sniffer_busy)) }
            return
        }
        val captureGeneration = ++memoryCaptureGeneration
        val accountGeneration = accountSessionGeneration
        val connectionGeneration = connectionAttemptGeneration
        val selected = _vehicle.value
        fun current() = captureGeneration == memoryCaptureGeneration &&
            isCurrentAccountGeneration(accountGeneration) &&
            connectionGeneration == connectionAttemptGeneration &&
            _vehicle.value == selected && request.expectedVin == selected.vin.uppercase(java.util.Locale.ROOT) && hasPremiumLicense()
        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
            isJ2534MemoryCapturing = true,
            j2534MemoryCaptureBytesRead = 0L,
            j2534MemoryCaptureTotalBytes = request.lengthBytes.toLong() * 2,
            j2534MemoryCaptureMessage = ""
        )
        memoryCaptureJob = calibrationScope.launch(Dispatchers.IO) {
            try {
                check(current()) {
                    "Selected vehicle VIN has changed."
                }
                check(obdManager.isJ2534BridgeConnected()) {
                    "A real J2534 adapter must be connected."
                }
                var acquired: J2534LiveMemoryBackup.CaptureResult? = null
                val savedPath = CamaroDiagExportStorage.write(host.getApplication<Application>(), fileName, "application/zip",
                    category = CamaroDiagExportStorage.Category.ECU_BACKUPS,
                    beforePublish = { check(current()) },
                    verifyStaged = { staged ->
                        check(current()) { "ECU backup context changed before ZIP verification." }
                        val capture = checkNotNull(acquired) {
                            "No complete ECU acquisition was returned for this ZIP."
                        }
                        val restored = EcuBackupArchive.import(
                            staged, EcuBackupArchive.MAX_J2534_IMPORT_UNCOMPRESSED_BYTES
                        )
                        val original = capture.manifest.entries.single()
                        val entry = restored.manifest.entries.single()
                        check(restored.verification.consistent &&
                            restored.manifest.vehicleVin == request.expectedVin &&
                            restored.manifest.channel == capture.manifest.channel &&
                            restored.manifest.channel?.diagnosticSession == request.diagnosticSession &&
                            restored.manifest.firmwareEvidence == capture.manifest.firmwareEvidence &&
                            restored.manifest.createdAtUtcMillis == capture.manifest.createdAtUtcMillis &&
                            restored.manifest.controllerLabel == capture.manifest.controllerLabel &&
                            entry == original &&
                            entry.origin == EcuBackupManifest.Origin.REPORTED_HARDWARE_READ &&
                            entry.region == request.region &&
                            entry.startAddress == request.address &&
                            entry.expectedBytes == request.lengthBytes.toLong() &&
                            restored.manifest.coverage.status == EcuBackupCoverage.Status.PARTIAL &&
                            !restored.manifest.hardwareProvenanceVerified
                        ) { "Staged ECU backup ZIP differs from the verified physical acquisition." }
                    }
                ) { output ->
                    acquired = obdManager.captureAndExportJ2534Memory(request, output) { progress ->
                        check(current()) { "Vehicle or account changed while ECU memory was being read." }
                        _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                            j2534MemoryCaptureBytesRead = progress.totalBytesRead,
                            j2534MemoryCaptureTotalBytes = progress.requiredBytesRead
                        )
                    }
                }
                check(current()) {
                    "Vehicle or account changed during ECU capture."
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isJ2534MemoryCapturing = false,
                    j2534MemoryCaptureMessage =
                        localizedContext.getString(R.string.cal_live_memory_saved) + "\n" +
                            localizedContext.getString(R.string.cal_live_memory_partial_notice) + "\n" +
                            savedPath
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launch
                // A full folder/revoked grant is not an ECU disconnection.
                if (error !is CamaroDiagExportStorage.ExportStorageException) reportConnectionLoss(error)
                if (!current()) return@launch
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isJ2534MemoryCapturing = false,
                    j2534MemoryCaptureMessage =
                        localizedContext.getString(R.string.cal_live_memory_failed) +
                            " " + error.message.orEmpty().take(160)
                )
            } finally {
                // A disconnected capture must release its busy flag, without
                // allowing an old operation to clear a new account's capture.
                if (captureGeneration == memoryCaptureGeneration &&
                    isCurrentAccountGeneration(accountGeneration)) {
                    _calibrationWorkspace.update { it.copy(isJ2534MemoryCapturing = false) }
                }
            }
        }
    }

    fun invalidateMemoryCapture() { memoryCaptureGeneration++; memoryCaptureJob?.cancel() }

    /** Reads one UDS DID using the selected physical transport and service-data CAN IDs. */
    fun readUdsDid(requestCanIdHex: String, responseCanIdHex: String, didHex: String, protocolNumberText: String) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isUdsReading = true,
                udsDidResponse = "",
                udsMessage = ""
            )
            try {
                fun parseHex(value: String, maxDigits: Int): Int {
                    val normalized = value.trim().removePrefix("0x").removePrefix("0X")
                    require(normalized.isNotEmpty() && normalized.length <= maxDigits &&
                        normalized.all { it.digitToIntOrNull(16) != null }) { "Identifiant hexadécimal invalide : $value" }
                    return normalized.toInt(16)
                }
                val requestId = parseHex(requestCanIdHex, 8)
                val responseId = parseHex(responseCanIdHex, 8)
                val did = parseHex(didHex, 4)
                require(requestId != responseId) { "Les CAN ID de requête et de réponse doivent être différents." }
                val protocolNumber = protocolNumberText.toIntOrNull()
                    ?: error("Profil CAN invalide.")
                require(protocolNumber in setOf(33, 34, 35, 36, 63, 64)) { "Profil CAN non pris en charge." }
                val data = obdManager.withSelectedUdsReadSession(
                        requestCanId = requestId,
                        responseCanId = responseId,
                        protocolNumber = protocolNumber,
                        timeoutMs = 5000L,
                        readDids = setOf(did)
                    ) { client -> client.readDataByIdentifier(did) }
                if (!current()) return@launchEnhancedUdsRead
                val hex = data.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                val isVinDid = did == 0xF190
                val rendered = if (isVinDid) {
                    val ascii = data.toString(Charsets.US_ASCII).trim().trim('\u0000')
                    if (ascii.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) "$ascii\n$hex" else hex
                } else hex
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDidResponse = rendered,
                    udsMessage = localizedContext.getString(
                        R.string.vm_uds_response_received, responseId.toString(16).uppercase()
                    )
                )
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isUdsReading = false)
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launchEnhancedUdsRead
                reportConnectionLoss(error)
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDidResponse = "",
                    udsMessage = localizedContext.getString(R.string.msg_uds_read_failed)
                )
            }
        }
    }

    fun readUdsDtcs(requestCanIdHex: String, responseCanIdHex: String, protocolNumberText: String) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isUdsReading = true,
                udsDtcResponse = "",
                udsMessage = ""
            )
            try {
                fun parseHex(value: String): Int {
                    val normalized = value.trim().removePrefix("0x").removePrefix("0X")
                    require(normalized.isNotEmpty() && normalized.length <= 8 &&
                        normalized.all { it.digitToIntOrNull(16) != null }) { "CAN ID hexadécimal invalide : $value" }
                    return normalized.toInt(16)
                }
                val requestId = parseHex(requestCanIdHex)
                val responseId = parseHex(responseCanIdHex)
                require(requestId != responseId)
                val protocolNumber = protocolNumberText.toIntOrNull()
                    ?: error("Profil CAN invalide.")
                require(protocolNumber in setOf(33, 34, 35, 36, 63, 64)) { "Profil CAN non pris en charge." }
                val report = obdManager.withSelectedUdsReadSession(
                        requestCanId = requestId,
                        responseCanId = responseId,
                        protocolNumber = protocolNumber,
                        timeoutMs = 5000L
                    ) { client -> client.readDtcReport() }
                if (!current()) return@launchEnhancedUdsRead
                val moduleId = "ECU ${responseCanIdHex.uppercase()}"
                val mappedDtcs = report.records.map { record ->
                    val baseCode = record.code.substringBefore('-')
                    val standard = DtcCatalogRegistry.genericDescription(baseCode)
                    // A raw CAN response address is not an identified ECU family.
                    // Keep UDS results generic until module discovery confirms ECM identity.
                    val vehicleSpecific = if (moduleId == "ECM") {
                        CamaroDtcCatalog.find(baseCode, _vehicle.value)
                    } else {
                        null
                    }
                    val rawCode = "0x${record.rawDtc.toString(16).uppercase().padStart(6, '0')}"
                    record.toDiagnosticDtc(moduleId).copy(
                        descEn = vehicleSpecific?.meaningEn ?: standard?.first
                            ?: "Raw OEM DTC $rawCode; no verified definition is loaded for this ECU.",
                        descFr = vehicleSpecific?.meaningFr ?: standard?.second
                            ?: "DTC constructeur brut $rawCode ; aucune définition vérifiée n'est chargée pour ce calculateur."
                    )
                }
                if (UdsDtcFilter(255, report.statusAvailabilityMask).canReplaceInventory)
                    host.replaceScopedUdsDtcs(moduleId, mappedDtcs, current)
                val rendered = renderUdsDtcList(report, 255)
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDtcResponse = rendered,
                    udsMessage = localizedContext.getString(R.string.vm_uds_read_complete)
                )
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isUdsReading = false)
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launchEnhancedUdsRead
                reportConnectionLoss(error)
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isUdsReading = false,
                    udsDtcResponse = "",
                    udsMessage = localizedContext.getString(R.string.msg_uds_dtc_read_failed)
                )
            }
        }
    }

    /** Reads only standardized OBD Mode 09 calibration identifiers; this is not a binary map read. */
    /**
     * Export SAE Mode 09 identification only; this is explicitly NOT an ECU-memory
     * backup and never grants any permission to write calibrations.
     */

    fun canExportEcuIdentification(): Boolean {
        val owner = authenticatedAccountUid ?: return false
        val state = _calibrationWorkspace.value
        val selectedVin = _vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        val hasSelectedVehicleEvidence = state.hasMode09Identification || state.gmlanIdentity != null ||
            state.fuelOsIdentityBaseline?.identity?.vin == selectedVin
        return hasPremiumLicense() && canResumeExport(accountSessionGeneration, owner) &&
            state.canExportIdentification && hasSelectedVehicleEvidence
    }

    fun exportEcuIdentification(fileName: String) {
        if (!requirePremiumLicense() || authenticatedAccountUid.isNullOrBlank()) return
        val accountUid = authenticatedAccountUid ?: return
        val accountGeneration = accountSessionGeneration
        if (!canResumeExport(accountGeneration, accountUid)) return
        val profile = _vehicle.value
        val observation = _calibrationWorkspace.value
        val expectedVin = profile.vin.trim().uppercase(java.util.Locale.ROOT)
        // Discovery proves a physical J2534 profile responded; it does not identify
        // the ECU. Snapshot it separately and bind it to this transport epoch.
        val j2534DiscoveryRouteAtExport = obdManager.captureGmlanIdentityRouteMetadata()
            ?.takeIf { it.transportKind == "J2534_BRIDGE" }
        val j2534DiscoveryAtExport = obdManager.captureJ2534ProfileDiscoveryEvidence()
            ?.takeIf { j2534DiscoveryRouteAtExport != null }
        val connectionGeneration = connectionAttemptGeneration
        val baselineOsCapture = observation.fuelOsIdentityBaseline?.takeIf {
            it.identity.vin == expectedVin
        }
        val retainedOsCapture = observation.fuelOsIdentityCurrent?.takeIf {
            it.identity.vin == expectedVin && it.identity == observation.gmlanIdentity
        }
        val currentOsCapture = retainedOsCapture?.takeIf {
            it.connectionGeneration == connectionGeneration &&
                hasCurrentFlexFuelOperatingSystemRoute(it)
        }
        val historicalOsCapture = retainedOsCapture?.takeIf { it != currentOsCapture }
        val mode09Generation = calibrationIdentityGeneration
        val gmGeneration = gmlanIdentityGeneration
        fun current(): Boolean {
            val latest = _calibrationWorkspace.value
            return canResumeExport(accountGeneration, accountUid) &&
                connectionGeneration == connectionAttemptGeneration &&
                mode09Generation == calibrationIdentityGeneration &&
                gmGeneration == gmlanIdentityGeneration &&
                _vehicle.value == profile && hasPremiumLicense() &&
                latest.gmlanIdentity == observation.gmlanIdentity &&
                latest.fuelOsIdentityCurrent == observation.fuelOsIdentityCurrent &&
                (j2534DiscoveryRouteAtExport == null ||
                    obdManager.captureGmlanIdentityRouteMetadata() == j2534DiscoveryRouteAtExport) &&
                (j2534DiscoveryAtExport == null ||
                    obdManager.captureJ2534ProfileDiscoveryEvidence() == j2534DiscoveryAtExport) &&
                latest.fuelOsIdentityBaseline == observation.fuelOsIdentityBaseline &&
                (currentOsCapture == null || hasCurrentFlexFuelOperatingSystemRoute(currentOsCapture))
        }
        calibrationScope.launch(Dispatchers.IO) {
            try {
                if (!current()) return@launch
                require(observation.canExportIdentification &&
                    (observation.hasMode09Identification || observation.gmlanIdentity != null ||
                        baselineOsCapture != null)) {
                    "No current or pinned ECU identity evidence can be exported."
                }
                fun lines(value: String) = JSONArray(value.lines().map(String::trim).filter(String::isNotEmpty))
                fun encodeOperatingSystemCapture(
                    capture: Lfx2012IdentityComparison.OperatingSystemCapture,
                    role: String
                ) = JSONObject().apply {
                    put("role", role)
                    put("source", "GMLAN-1A-read-only")
                    put("identity", JSONObject().apply {
                        put("vin", capture.identity.vin)
                        put("operatingSystemId", capture.identity.operatingSystemId)
                        put("osDid", capture.identity.osDid)
                        put("responseCanId", capture.identity.responseCanId)
                        put("flashQualified", false)
                    })
                    put("acquisition", JSONObject().apply {
                        put("capturedAtUtcMillis", capture.capturedAtUtcMillis)
                        put("connectionGeneration", capture.connectionGeneration)
                        put("acquisitionGeneration", capture.acquisitionGeneration)
                        put("transport", capture.transport.name)
                        put("transportKind", capture.routeMetadata.transportKind)
                        put("transportSessionEpoch", capture.routeMetadata.transportSessionEpoch)
                        put("adapterKind", capture.routeMetadata.adapterKind)
                        put("adapterHardwareId", capture.routeMetadata.adapterHardwareId ?: JSONObject.NULL)
                        put("protocolNumber", capture.routeMetadata.protocolNumber)
                        put("requestCanId", "0x" + capture.routeMetadata.requestCanId.toString(16).uppercase(java.util.Locale.ROOT))
                        put("responseCanId", "0x" + capture.routeMetadata.responseCanId.toString(16).uppercase(java.util.Locale.ROOT))
                        put("extendedCanId", capture.routeMetadata.extendedCanId)
                    })
                    put("readOnly", true)
                }
                val osComparisonStatus = when {
                    baselineOsCapture != null && currentOsCapture != null && baselineOsCapture != currentOsCapture ->
                        Lfx2012IdentityComparison.compareOperatingSystem(baselineOsCapture, currentOsCapture).name
                    baselineOsCapture != null && currentOsCapture != null -> "BASELINE_AND_CURRENT_SAME_CAPTURE"
                    baselineOsCapture != null && historicalOsCapture == baselineOsCapture ->
                        "BASELINE_AND_HISTORICAL_SAME_CAPTURE"
                    baselineOsCapture != null && historicalOsCapture != null -> "BASELINE_AND_HISTORICAL_CAPTURE"
                    baselineOsCapture != null -> "BASELINE_ONLY"
                    currentOsCapture != null -> "CURRENT_ONLY"
                    historicalOsCapture != null -> "HISTORICAL_CAPTURE_ONLY"
                    else -> "NO_CAPTURE"
                }
                val report = JSONObject().apply {
                    put("format", "CamaroDiag-ecu-identity-v1")
                    put("source", when {
                        observation.hasMode09Identification -> "SAE-J1979-Mode09-read-only"
                        observation.gmlanIdentity != null -> "GMLAN-1A-read-only"
                        baselineOsCapture != null -> "GMLAN-1A-pinned-historical-baseline"
                        else -> "NO_IDENTITY_SOURCE"
                    })
                    put("sources", JSONArray(buildList {
                        if (observation.hasMode09Identification) add("SAE-J1979-Mode09-read-only")
                        if (observation.gmlanIdentity != null) add("GMLAN-1A-read-only")
                        if (baselineOsCapture != null) add("GMLAN-1A-pinned-historical-baseline")
                    }))
                    observation.gmlanIdentity?.let { identity ->
                        put("gmlanIdentity", JSONObject().apply {
                            val transport = observation.gmlanIdentityTransport
                            put("transport", transport?.name ?: "UNKNOWN_NOT_RECORDED")
                            put("source", when (transport) {
                                GmlanIdentityTransport.BLUETOOTH_OBD -> "GMLAN-1A-physical-BLUETOOTH-OBD"
                                GmlanIdentityTransport.J2534_BRIDGE -> "GMLAN-1A-physical-J2534"
                                null -> "GMLAN-1A-physical-transport-unrecorded"
                            })
                            put("vin", identity.vin)
                            put("operatingSystemId", identity.operatingSystemId)
                            put("osDid", identity.osDid)
                            put("responseCanId", identity.responseCanId)
                            put("observationStatus", if (currentOsCapture != null) "CURRENT_ROUTE_MATCHED" else "HISTORICAL_OR_UNROUTED")
                            retainedOsCapture?.let { capture ->
                                put("acquisition", JSONObject().apply {
                                    put("role", if (capture == currentOsCapture) "CURRENT_CAPTURE" else "HISTORICAL_CAPTURE")
                                    put("routeCurrent", capture == currentOsCapture)
                                    put("source", "GMLAN-1A-read-only")
                                    put("capturedAtUtcMillis", capture.capturedAtUtcMillis)
                                    put("connectionGeneration", capture.connectionGeneration)
                                    put("acquisitionGeneration", capture.acquisitionGeneration)
                                    put("transport", capture.transport.name)
                                    put("transportKind", capture.routeMetadata.transportKind)
                                    put("transportSessionEpoch", capture.routeMetadata.transportSessionEpoch)
                                    put("adapterKind", capture.routeMetadata.adapterKind)
                                    put("adapterHardwareId", capture.routeMetadata.adapterHardwareId ?: JSONObject.NULL)
                                    put("protocolNumber", capture.routeMetadata.protocolNumber)
                                    put("requestCanId", "0x" + capture.routeMetadata.requestCanId.toString(16).uppercase(java.util.Locale.ROOT))
                                    put("responseCanId", "0x" + capture.routeMetadata.responseCanId.toString(16).uppercase(java.util.Locale.ROOT))
                                    put("extendedCanId", capture.routeMetadata.extendedCanId)
                                })
                            }
                            put("physicalRead", true)
                            put("readOnly", true)
                            put("flashQualified", false)
                        })
                    }
                    put("gmlanOperatingSystemEvidence", JSONObject().apply {
                        put("comparisonStatus", osComparisonStatus)
                        put("comparisonScope", "OSID_ONLY")
                        put("activationVerified", false)
                        put("firmwareCompatibilityValidated", false)
                        put("baseline", baselineOsCapture?.let {
                            encodeOperatingSystemCapture(it, "PINNED_HISTORICAL_BASELINE")
                        } ?: JSONObject.NULL)
                        put("current", currentOsCapture?.let {
                            encodeOperatingSystemCapture(it, "CURRENT_CAPTURE")
                        } ?: JSONObject.NULL)
                        put("historicalCapture", historicalOsCapture?.let {
                            encodeOperatingSystemCapture(it, "HISTORICAL_CAPTURE")
                        } ?: JSONObject.NULL)
                        put("interpretation", "OSID comparison only; not proof of calibration contents, FlexFuel activation, firmware compatibility, or programming.")
                    })
                    put("exportedAtUtcMillis", System.currentTimeMillis())
                    put("vehicleYear", profile.modelYear)
                    put("vehicleEngine", profile.engine.rpo)
                    put("selectedVehicleVin", profile.vin)
                    put("observedEcuVin", observation.ecuVinResponse.trim().takeIf(String::isNotEmpty) ?: JSONObject.NULL)
                    put("ecuNames", lines(observation.ecuNameResponse))
                    put("calibrationIds", lines(observation.calibrationIdResponse))
                    put("calibrationVerificationNumbers", lines(observation.cvnResponse))
                    put("j2534ProfileDiscovery", j2534DiscoveryAtExport?.let { evidence ->
                        JSONObject().apply {
                            put("status", "CURRENT_CONNECTION_PROFILE_CONFIRMED")
                            put("source", "WINDOWS_J2534_READ_ONLY_MODE01_PID00")
                            put("requestCanId", evidence.requestCanId)
                            put("responseCanId", evidence.responseCanId)
                            put("protocolNumber", evidence.protocolNumber)
                            put("requestPayloadHex", evidence.requestPayloadHex)
                            put("responsePayloadHex", evidence.responsePayloadHex)
                            put("transportSessionEpoch", j2534DiscoveryRouteAtExport?.transportSessionEpoch)
                            put("readOnly", true)
                            put("ecuIdentityEstablished", false)
                        }
                    } ?: JSONObject().apply {
                        put("status", "NO_CURRENT_AUTOMATIC_DISCOVERY_EVIDENCE")
                        put("ecuIdentityEstablished", false)
                    })
                    put("respondingCanAddresses", JSONArray(observation.respondingEcuAddresses))
                    put("observationFromSimulation", observation.ecuIdentityFromSimulation)
                    put(
                        "responderAttribution",
                        Lfx2012ControllerReferences
                            .classifyResponderAttribution(observation.respondingEcuAddresses).name
                    )
                    // Mode 09 aggregated fields do not prove that each identifier
                    // was returned by the same ECU, even with one responder address.
                    put("calibrationIdCvnAttributionVerified", false)
                    // Separate attributed subset; flattened Mode 09 fields above
                    // remain unqualified, including positional CALID/CVN association.
                    observation.fuelIdentityCurrent?.takeIf {
                        !observation.ecuIdentityFromSimulation &&
                            observation.physicalEcmVinMode09Matched &&
                            observation.vinComparison?.matches == true &&
                            it.vin == profile.vin.trim().uppercase(java.util.Locale.ROOT) &&
                            it.responder == 0x7E8
                    }?.let { captured ->
                        put("primaryMode09Evidence", JSONObject().apply {
                            put("source", captured.source.name)
                            put("vin", captured.vin)
                            put("responseCanId", captured.responder)
                            put("capturedAtUtcMillis", captured.capturedAtUtcMillis)
                            put("calibrationIds", JSONArray(captured.calibrationIds))
                            put("calibrationVerificationNumbers", JSONArray(captured.cvns))
                            put("ecuName", captured.ecuName ?: JSONObject.NULL)
                            put("readOnly", true)
                            put("firmwareCompatibilityValidated", false)
                        })
                    }
                    put(
                        "observedFingerprintComplete",
                        Lfx2012ControllerReferences.hasCompleteReadOnlyFingerprint(
                            Lfx2012ControllerReferences.ObservedIdentity(
                                ecuName = observation.ecuNameResponse.trim().takeIf(String::isNotEmpty),
                                calibrationIds = observation.calibrationIdResponse.lines(),
                                calibrationVerificationNumbers = observation.cvnResponse.lines(),
                                simulated = observation.ecuIdentityFromSimulation
                            )
                        )
                    )
                    put("ecuMemoryBackedUp", false)
                    put("firmwareCompatibilityValidated", false)
                    put("calibrationWritingPermitted", false)
                }
                if (!current()) return@launch
                val savedPath = CamaroDiagExportStorage.write(host.getApplication<Application>(), fileName, "application/json",
                    category = CamaroDiagExportStorage.Category.REPORTS, beforePublish = { check(current() && hasPremiumLicense()) }
                ) { it.write(report.toString(2).toByteArray(Charsets.UTF_8)) }
                if (current()) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        message = host.getApplication<Application>()
                            .getString(R.string.flexfuel_lfx2012_export_success) + "\n" + savedPath
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                        message = host.getApplication<Application>()
                            .getString(R.string.flexfuel_lfx2012_export_failed)
                    )
                }
            }
        }
    }

    /** Reads and decodes one read-only Camaro signal from the imported OBDb signalset. */
    fun readObdbSignal(signalId: String, protocolNumberText: String) {
        if (!requirePremiumLicense() || !requireMatchingPhysicalCamaro()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                isObdbSignalReading = true,
                obdbSignalValue = "",
                obdbSignalMessage = ""
            )
            try {
                check(current() && hasMatchingPhysicalCamaro()) { "Physical Camaro identity required." }
                val catalog = host.resolveObdbSignalSet()
                val signal = catalog.find(signalId) ?: error("Signal OBDb inconnu : $signalId")
                require(signal.isAvailableForYear(_vehicle.value.modelYear)) {
                    "Cette définition n'est pas disponible pour l'année du véhicule sélectionné."
                }
                require(signal.hasSupportedPhysicalCanAddressing) {
                    "Adresse CAN non résolue dans la source OBDb : lecture désactivée pour éviter d'inventer une adresse."
                }
                require(signal.service == 0x22) { "Seuls les DID UDS 0x22 de ce catalogue sont actuellement pris en charge." }
                val requestId = signal.requestCanId!!
                val responseId = signal.responseCanId!!
                val did = signal.identifierHex.toInt(16)
                val protocolNumber = protocolNumberText.toIntOrNull()
                    ?: error("Profil CAN invalide.")
                // Imported OBDb headers currently describe normal 11-bit ISO 15765.
                // A different physical bus/format must not be inferred from the UI.
                require(protocolNumber in setOf(33, 35) &&
                    protocolNumber in obdManager.availableUdsReadProfiles(requestId, responseId)) {
                    "The selected profile is incompatible with this OBDb signal."
                }
                val raw = obdManager.withSelectedUdsReadSession(
                        requestCanId = requestId,
                        responseCanId = responseId,
                        protocolNumber = protocolNumber,
                        timeoutMs = 5000L,
                        readDids = setOf(did)
                    ) { client ->
                        check(current() && hasMatchingPhysicalCamaro()) { "Physical Camaro identity changed." }
                        client.readDataByIdentifier(did)
                    }
                if (!current() || !hasMatchingPhysicalCamaro()) return@launchEnhancedUdsRead
                val decoded = signal.decode(raw)
                val rendered = when {
                    decoded.unavailable -> localizedContext.getString(R.string.vm_sentinel_unavailable)
                    decoded.mappedLabel != null -> decoded.mappedLabel
                    decoded.value != null -> {
                        val number = java.text.DecimalFormat("0.###", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT))
                            .format(decoded.value)
                        "$number ${decoded.unit}"
                    }
                    else -> decoded.raw
                }
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isObdbSignalReading = false,
                    obdbSignalValue = "$rendered\nRAW_DEC=${decoded.raw} • DID=0x${signal.identifierHex}",
                    obdbSignalMessage = localizedContext.getString(
                        R.string.vm_obdb_signal_read, signal.name,
                        requestId.toString(16).uppercase(), responseId.toString(16).uppercase()
                    )
                )
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.value = _calibrationWorkspace.value.copy(isObdbSignalReading = false)
                throw cancelled
            } catch (error: Exception) {
                if (!current()) return@launchEnhancedUdsRead
                reportConnectionLoss(error)
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.value = _calibrationWorkspace.value.copy(
                    isObdbSignalReading = false,
                    obdbSignalValue = "",
                    obdbSignalMessage = localizedContext.getString(R.string.msg_obdb_signal_read_failed)
                )
            }
        }
    }

    private val _liveCanMonitorState get() = host._liveCanMonitorState
    private fun appendCanConsoleSystemEvent(message: String, succeeded: Boolean = true) =
        host.appendCanConsoleSystemEvent(message, succeeded)
    private fun journalDoIpTrace(target: DoIpDirectRead.Target, trace: DoIpDirectRead.Trace, current: () -> Boolean) =
        host.journalDoIpTrace(target, trace, current)
    private fun journalDoIpControlTrace(trace: DoIpDirectRead.ControlTrace, current: () -> Boolean) =
        host.journalDoIpControlTrace(trace, current)

    private fun renderUdsDtcStatus(status: Int, availability: Int): String {
        val keys = listOf(R.string.cal_uds_bit_failed, R.string.cal_uds_bit_failed_cycle,
            R.string.cal_uds_bit_pending, R.string.cal_uds_bit_confirmed,
            R.string.cal_uds_bit_incomplete_since_clear, R.string.cal_uds_bit_failed_since_clear,
            R.string.cal_uds_bit_incomplete_cycle, R.string.cal_uds_bit_warning)
        val labels = keys.mapIndexedNotNull { bit, key ->
            if ((status and availability and (1 shl bit)) != 0) localizedContext.getString(key) else null
        }
        return when {
            availability == 0 -> localizedContext.getString(R.string.cal_uds_status_unavailable)
            labels.isEmpty() -> localizedContext.getString(R.string.cal_uds_status_none_asserted)
            else -> labels.joinToString(", ")
        }
    }

    private fun renderUdsDtcRecord(record: DecodedUdsDtcRecord, availability: Int): String =
        "0x%06X — 0x%02X — %s".format(record.rawDtc, record.statusByte,
            renderUdsDtcStatus(record.statusByte, availability))

    private fun renderUdsDtcFilter(filter: UdsDtcFilter): String =
        "\n" + localizedContext.getString(R.string.cal_uds_effective_mask, filter.effectiveMask) +
            (if (filter.available) "" else "\n" + localizedContext.getString(R.string.cal_uds_filter_unavailable))

    private fun renderUdsDtcList(report: UdsDtcReport, requestedMask: Int): String =
        localizedContext.getString(R.string.cal_doip_filtered_dtc_result,
            report.records.size, requestedMask, report.statusAvailabilityMask) +
            renderUdsDtcFilter(UdsDtcFilter(requestedMask, report.statusAvailabilityMask)) +
            report.records.joinToString(separator = "", prefix = "") {
                "\n" + renderUdsDtcRecord(it, report.statusAvailabilityMask)
            }

    private fun renderUdsDtcCount(report: UdsDtcCountReport, requestedMask: Int): String =
        localizedContext.getString(R.string.cal_doip_count_result,
            report.count, requestedMask, report.availabilityMask, report.formatIdentifier) +
            renderUdsDtcFilter(UdsDtcFilter(requestedMask, report.availabilityMask))

    /** Reads UDS ReadDTCInformation (0x19/0x02) from the selected physical ECU. */
    fun inspectDirectDoIpGateway(host: String, operation: DoIpDirectRead.GatewayOperation, eid: String?) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead(journalDoIp = true) { current ->
            val snapshot = _calibrationWorkspace.value
            val selected = snapshot.doIpGatewayIdentity?.takeIf {
                operation in setOf(DoIpDirectRead.GatewayOperation.STATUS, DoIpDirectRead.GatewayOperation.POWER) &&
                    runCatching { DoIpDirectRead.sameHost(host, snapshot.doIpGatewayHost) }.getOrDefault(false)
            }
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpGatewayReading = true,
                doIpGatewayResult = "", doIpDiscoveredVin = "", doIpGatewayHost = host, doIpGatewayIdentity = selected) }
            try {
                val multicast = operation in setOf(DoIpDirectRead.GatewayOperation.DISCOVER_IPV6,
                    DoIpDirectRead.GatewayOperation.LISTEN_IPV6, DoIpDirectRead.GatewayOperation.LISTEN_IPV4)
                val lock = if (multicast) {
                    val wifi = this@CalibrationViewModel.host.getApplication<Application>().applicationContext
                        .getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                    wifi?.createMulticastLock("CamaroDiag-DoIP")?.apply { setReferenceCounted(false); acquire() }
                } else null
                val result = try {
                    DoIpDirectRead.inspectGateway(host, _vehicle.value.vin, operation, eid = eid,
                        selectedGateway = selected,
                        onControlTrace = { trace -> journalDoIpControlTrace(trace, current) })
                } finally { lock?.release() }
                if (!current()) return@launchEnhancedUdsRead
                val unavailable = localizedContext.getString(R.string.cal_status_unresolved)
                val identity = localizedContext.getString(R.string.cal_doip_gateway_identity,
                    "%04X".format(result.gateway.logicalAddress), "%02X".format(result.gateway.version),
                    result.gateway.vin ?: unavailable)
                val status = result.status?.let { observed ->
                    localizedContext.getString(R.string.cal_doip_gateway_status,
                        observed.nodeType, observed.currentSockets, observed.maxSockets,
                        observed.maxDataSize?.toString() ?: unavailable)
                }
                val power = result.power?.let { observed ->
                    localizedContext.getString(when (observed) {
                        0 -> R.string.cal_doip_power_not_ready
                        1 -> R.string.cal_doip_power_ready
                        else -> R.string.cal_doip_power_unsupported
                    })
                }
                _calibrationWorkspace.update { it.copy(doIpReading = false, doIpGatewayReading = false,
                    doIpGatewayHost = result.host ?: host,
                    doIpGatewayIdentity = result.gateway,
                    doIpDiscoveredVin = if (result.host != null) result.gateway.vin.orEmpty() else "",
                    doIpGatewayResult = listOfNotNull(identity,
                        localizedContext.getString(R.string.cal_doip_gateway_eid_gid, result.gateway.eid, result.gateway.gid),
                        localizedContext.getString(R.string.cal_doip_gateway_announcement_state,
                            "%02X".format(result.gateway.furtherAction), result.gateway.syncStatus?.let { "%02X".format(it) } ?: unavailable),
                        status, power).joinToString("\n")) }
                if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpGatewayReading = false) }
                throw cancelled
            } catch (error: Exception) {
                val message = doIpFailureMessage(error, R.string.cal_doip_failed)
                if (current()) appendCanConsoleSystemEvent(message, succeeded = false)
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpGatewayReading = false,
                    doIpGatewayResult = message) }
            }
        }
    }

    fun importDoIpBackupProfile(uri: Uri) {
        if (!requirePremiumLicense()) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpBackupScope = null,
                doIpResult = "", doIpTrace = emptyList(), doIpBackupBytes = 0) }
            try {
                val scope = withContext(Dispatchers.IO) {
                    val resolver = this@CalibrationViewModel.host.getApplication<Application>().contentResolver
                    requireNotNull(resolver.openInputStream(uri)).use(DoIpMemoryBackup::load)
                }
                if (!current()) return@launchEnhancedUdsRead
                require(scope.vin == _vehicle.value.vin.uppercase())
                _calibrationWorkspace.update { it.copy(doIpReading = false, doIpBackupScope = scope) }
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false) }
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_profile_failed)) }
            }
        }
    }

    fun verifyDirectDoIpBackup(uri: Uri, scope: DoIpMemoryBackup.Scope) {
        if (!requirePremiumLicense() || _calibrationWorkspace.value.doIpBackupScope != scope) return
        launchEnhancedUdsRead { current ->
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpResult = "",
                doIpBackupBytes = 0, doIpTrace = emptyList()) }
            try {
                require(scope.vin == _vehicle.value.vin.uppercase())
                val result = withContext(Dispatchers.IO) {
                    val resolver = this@CalibrationViewModel.host.getApplication<Application>().contentResolver
                    requireNotNull(resolver.openInputStream(uri)).use {
                        DoIpMemoryBackup.verify(it, scope)
                    }
                }
                if (!current() || _calibrationWorkspace.value.doIpBackupScope != scope)
                    return@launchEnhancedUdsRead
                _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_backup_verified,
                        result.scope.length, result.sha256)) }
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false) }
                throw cancelled
            } catch (_: Exception) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_verify_failed)) }
            }
        }
    }

    /** An observed endpoint is bound to the selected vehicle and numeric IP.
     * Explicit new endpoints remain available, but a prior selection cannot
     * silently be replaced on the same endpoint before routing activation. */
    private suspend fun resolveSelectedDoIpTarget(host: String, tester: String, ecu: String, vin: String,
        tls: Boolean, expectedGateway: Int? = null, onTrace: (DoIpDirectRead.ControlTrace) -> Unit): DoIpDirectRead.Target {
        val snapshot = _calibrationWorkspace.value
        val selected = snapshot.doIpGatewayIdentity?.takeIf {
            (it.vin == null || it.vin == vin.uppercase(java.util.Locale.ROOT)) &&
                host.isNotBlank() && snapshot.doIpGatewayHost.isNotBlank() &&
                runCatching { DoIpDirectRead.sameHost(host, snapshot.doIpGatewayHost) }.getOrDefault(false)
        }
        return if (selected != null)
            DoIpDirectRead.Target.parse(host, tester, ecu, vin, tls, expectedGateway, selected)
        else DoIpDirectRead.resolveTarget(host, tester, ecu, vin, tls, expectedGateway, onTrace)
    }

    fun captureDirectDoIpBackup(host: String, tester: String, ecu: String, tls: Boolean,
        scope: DoIpMemoryBackup.Scope, certificate: DoIpClientCertificateSelection? = null,
        options: DoIpDirectRead.SessionOptions = DoIpDirectRead.SessionOptions()) {
        if (!requirePremiumLicense() || _calibrationWorkspace.value.doIpBackupScope != scope) return
        launchEnhancedUdsRead(journalDoIp = true) { current ->
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpResult = "",
                doIpTrace = emptyList(), doIpBackupBytes = 0) }
            try {
                require(current() && _calibrationWorkspace.value.doIpBackupScope == scope)
                scope.validateCapture()
                val target = resolveSelectedDoIpTarget(host, tester, ecu, _vehicle.value.vin, tls,
                    expectedGateway = scope.gateway, onTrace = { trace -> journalDoIpControlTrace(trace, current) })
                check(current())
                require(scope.vin == target.expectedVin && scope.tester == target.tester && scope.ecu == target.ecu)
                val clientTls = certificate?.let { DoIpClientTls.open(this@CalibrationViewModel.host.getApplication<Application>(), it, target) }
                check(current())
                val result = DoIpDirectRead.read(target, DoIpDirectRead.Operation.BACKUP,
                    timeoutMs = options.timeoutMs, sessionOptions = options,
                    clientTls = clientTls, backupScope = scope,
                    isReadContextCurrent = { current() && _calibrationWorkspace.value.doIpBackupScope == scope },
                    onBackupProgress = { pass, offset ->
                        check(current())
                        _calibrationWorkspace.update { if (current()) it.copy(doIpBackupBytes = (pass - 1) * scope.length + offset) else it }
                    }, onTrace = { trace ->
                        journalDoIpTrace(target, trace, current)
                        check(current())
                        _calibrationWorkspace.update {
                            if (current()) it.copy(doIpTrace = (it.doIpTrace + doIpTraceLine(trace)).takeLast(128)) else it
                        }
                    }, onControlTrace = { trace -> journalDoIpControlTrace(trace, current) })
                if (!current()) return@launchEnhancedUdsRead
                val capture = checkNotNull(result.capture)
                val path = CamaroDiagExportStorage.write(this@CalibrationViewModel.host.getApplication<Application>(),
                    "CamaroDiag_DoIP_${scope.vin}_${System.currentTimeMillis()}.zip", "application/zip",
                    category = CamaroDiagExportStorage.Category.ECU_BACKUPS,
                    beforePublish = { check(current() && _calibrationWorkspace.value.doIpBackupScope == scope) },
                    verifyStaged = { input ->
                        check(current())
                        DoIpMemoryBackup.verifyStaged(input, capture)
                    }) { output ->
                    check(current())
                    DoIpMemoryBackup.write(output, capture)
                }
                if (!current()) return@launchEnhancedUdsRead
                _calibrationWorkspace.update { it.copy(doIpReading = false,
                    doIpResult = localizedContext.getString(R.string.cal_doip_backup_saved,
                        scope.length, capture.sha256, path),
                    doIpTrace = result.trace.map(::doIpTraceLine)) }
                if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpBackupBytes = 0) }
                throw cancelled
            } catch (error: Exception) {
                val message = doIpFailureMessage(error, R.string.cal_doip_backup_failed)
                if (current()) appendCanConsoleSystemEvent(message, succeeded = false)
                if (current()) _calibrationWorkspace.update { it.copy(doIpReading = false, doIpBackupBytes = 0,
                    doIpResult = message) }
            }
        }
    }

    private fun doIpFailureMessage(error: Exception, fallback: Int): String {
        val base = localizedContext.getString(when (error) {
            is DoIpClientCertificateException, is javax.net.ssl.SSLException -> R.string.cal_doip_tls_error
            is DoIpDirectRead.Refusal -> when (error.layer) {
                DoIpDirectRead.RefusalLayer.HEADER -> R.string.cal_doip_inventory_reason_header
                DoIpDirectRead.RefusalLayer.ROUTING -> R.string.cal_doip_inventory_reason_routing
                DoIpDirectRead.RefusalLayer.DIAGNOSTIC_ACK -> R.string.cal_doip_inventory_reason_ack
            }
            is com.camarodiag.gen5.data.obd.UdsNegativeResponseException -> R.string.cal_doip_inventory_reason_nrc
            is java.net.SocketTimeoutException -> R.string.cal_doip_inventory_reason_timeout
            else -> fallback
        })
        val code = when (error) {
            is DoIpDirectRead.Refusal -> error.code
            is com.camarodiag.gen5.data.obd.UdsNegativeResponseException -> error.negativeResponseCode
            else -> null
        }
        return base + (code?.let { " (0x%02X)".format(java.util.Locale.ROOT, it) } ?: "")
    }

    private fun doIpTraceLine(trace: DoIpDirectRead.Trace): String =
        "${trace.observedAtUtcMillis} ${if (trace.direction == "TX") "TX_REQUEST" else "RX"} ${trace.payloadHex}"

    private fun doIpSampleRow(sample: DoIpDirectRead.Sample) = DoIpMonitorRow(sample.index,
        sample.elapsedMs, sample.data.joinToString("") { "%02X".format(it.toInt() and 255) },
        sample.values.map { value -> DoIpMonitorValue(value.did,
            value.data.joinToString("") { "%02X".format(it.toInt() and 255) }) })

    fun exportDoIpMonitoring(report: DoIpMonitorReport) {
        if (!requirePremiumLicense() || _calibrationWorkspace.value.doIpMonitorReport !== report) return
        val owner = authenticatedAccountUid ?: return
        val account = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val vehicle = _vehicle.value
        fun current() = canResumeExport(account, owner) && hasPremiumLicense() &&
            connection == connectionAttemptGeneration && _vehicle.value == vehicle &&
            report.vin == vehicle.vin.uppercase() && !_calibrationWorkspace.value.doIpReading &&
            _calibrationWorkspace.value.doIpMonitorReport === report
        calibrationScope.launch(Dispatchers.IO) {
            try {
                check(current() && report.samples.isNotEmpty())
                val path = CamaroDiagExportStorage.write(this@CalibrationViewModel.host.getApplication<Application>(),
                    "CamaroDiag_DoIP_monitor_${report.completedAtUtcMillis}.csv", "text/csv",
                    category = CamaroDiagExportStorage.Category.REPORTS,
                    beforePublish = { check(current()) }) { output ->
                    val writer = output.bufferedWriter(Charsets.UTF_8)
                    writer.appendLine("vin,gateway_logical,tester_logical,ecu_logical,did,transport,completed_utc_ms,sample,elapsed_ms,payload_hex,service_protocol,capture_complete,requested_samples,verified_samples")
                    for (sample in report.samples) {
                        check(current())
                        val values = sample.values.ifEmpty { listOf(DoIpMonitorValue(report.did, sample.payloadHex)) }
                        for (value in values) {
                            check(current())
                            writer.appendLine(listOf(report.vin, "%04X".format(report.gateway),
                                "%04X".format(report.tester), "%04X".format(report.ecu),
                                "%04X".format(value.did), if (report.tls) "TLS" else "TCP",
                                report.completedAtUtcMillis, sample.index, sample.elapsedMs, value.payloadHex,
                                if (report.obdOnUds) "OBDonUDS" else "UDS", report.complete,
                                report.requestedSamples, report.samples.size).joinToString(","))
                        }
                    }
                    writer.flush()
                }
                _calibrationWorkspace.update { if (current()) it.copy(doIpResult =
                    localizedContext.getString(R.string.cal_doip_monitor_exported, path)) else it }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _calibrationWorkspace.update { if (current()) it.copy(doIpResult =
                    localizedContext.getString(R.string.cal_doip_monitor_export_failed)) else it }
            }
        }
    }

    fun confirmDirectDoIpCommand(command: DoIpConsoleCommand, approval: EcuWriteConsentFlow.Approval) {
        if (!requirePremiumLicense() || command.vehicle != _vehicle.value ||
            command.generation != _liveCanMonitorState.value.consoleContextGeneration) return
        val payload = runCatching { DoIpDirectRead.parseCommands(command.payload) }.getOrNull() ?: return
        readDirectDoIp(command.host, command.tester, command.ecu, "", command.tls,
            DoIpDirectRead.Operation.EXCHANGE, commands = payload, approval = approval,
            certificate = command.certificate, options = command.options)
    }

    fun readDirectDoIp(host: String, tester: String, ecu: String, didHex: String,
        tls: Boolean, operation: DoIpDirectRead.Operation, sampleCount: Int = 10, intervalMs: Int = 1000,
        commands: List<ByteArray>? = null, approval: EcuWriteConsentFlow.Approval? = null,
        certificate: DoIpClientCertificateSelection? = null,
        options: DoIpDirectRead.SessionOptions = DoIpDirectRead.SessionOptions()) {
        if (!requirePremiumLicense() || (operation == DoIpDirectRead.Operation.EXCHANGE &&
                (commands == null || approval == null))) return
        if (operation == DoIpDirectRead.Operation.EXCHANGE &&
            !requireNotNull(approval).claimForOperation()) return
        val fixedCommands = commands?.map { it.copyOf() }
        launchEnhancedUdsRead(journalDoIp = true) { current ->
            // Callback replies are provisional until the socket and the
            // entire command sequence have completed cleanly.
            val sequenceProgress = if (operation == DoIpDirectRead.Operation.EXCHANGE)
                DoIpCommandProgress(requireNotNull(fixedCommands).size) else null
            _calibrationWorkspace.update { it.copy(doIpReading = true, doIpResult = "", doIpTrace = emptyList(), doIpBackupBytes = 0,
                doIpMonitorReport = null, doIpLiveSamples = emptyList()) }
            try {
                val multiMonitor = operation in setOf(DoIpDirectRead.Operation.MULTI_MONITOR, DoIpDirectRead.Operation.OBD_MULTI_MONITOR)
                val multi = multiMonitor || operation in setOf(DoIpDirectRead.Operation.MULTI_DID, DoIpDirectRead.Operation.OBD_MULTI_DID)
                val layout = if (multi) com.camarodiag.gen5.data.obd.DoIpMultiDid.parse(didHex) else null
                if (multiMonitor) com.camarodiag.gen5.data.obd.DoIpMultiDid.validateMonitor(requireNotNull(layout))
                require(operation !in setOf(DoIpDirectRead.Operation.OBD_MULTI_DID, DoIpDirectRead.Operation.OBD_MULTI_MONITOR) ||
                    requireNotNull(layout).all { DoIpDirectRead.isObdDid(it.did) })
                val legacyFilter = operation in setOf(DoIpDirectRead.Operation.MIRROR_DTCS, DoIpDirectRead.Operation.MIRROR_COUNT,
                    DoIpDirectRead.Operation.LEGACY_EMISSIONS_COUNT, DoIpDirectRead.Operation.LEGACY_EMISSIONS_DTCS)
                val legacyDetail = operation == DoIpDirectRead.Operation.MIRROR_EXTENDED
                if (legacyFilter) require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                if (legacyDetail) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{8}")))
                    val selected = didHex.takeLast(2).toInt(16)
                    require(selected != 0 && selected !in 0xF0..0xFD)
                }
                val decodedStored = operation == DoIpDirectRead.Operation.DECODED_STORED_RECORD
                val storedParts = if (decodedStored) didHex.split('|').also { require(it.size == 2) } else emptyList()
                val storedRecord = if (decodedStored) {
                    require(storedParts[0].matches(Regex("[0-9A-Fa-f]{2}")))
                    storedParts[0].toInt(16).also { require(it in 0..254) }
                } else if (operation == DoIpDirectRead.Operation.STORED_RECORD) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                    didHex.toInt(16).also { require(it in 0..254) }
                } else null
                val decodedMemory = operation in setOf(DoIpDirectRead.Operation.MEMORY_DECODED_SNAPSHOT, DoIpDirectRead.Operation.MEMORY_DECODED_EXTENDED)
                val decodedSnapshot = operation in setOf(DoIpDirectRead.Operation.DECODED_SNAPSHOT, DoIpDirectRead.Operation.OBD_DECODED_SNAPSHOT, DoIpDirectRead.Operation.MEMORY_DECODED_SNAPSHOT)
                val decodedExtended = operation in setOf(DoIpDirectRead.Operation.DECODED_EXTENDED, DoIpDirectRead.Operation.OBD_DECODED_EXTENDED, DoIpDirectRead.Operation.MEMORY_DECODED_EXTENDED)
                val snapshotParts = if (decodedSnapshot || decodedExtended) didHex.split('|').also {
                    require(it.size == 2 && it[0].matches(Regex(if (decodedMemory) "[0-9A-Fa-f]{10}" else "[0-9A-Fa-f]{8}")))
                } else emptyList()
                val extendedCatalog = if (decodedExtended)
                    com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseExtendedRecordLengths(snapshotParts[1]).also {
                        com.camarodiag.gen5.data.obd.UdsDtcDecoder.extendedRecordsRequest(
                            snapshotParts[0].take(6).toInt(16), snapshotParts[0].substring(6, 8).toInt(16), it)
                    } else null
                val storedCatalog = when {
                    decodedStored -> com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseStoredDidLengths(storedParts[1])
                    decodedSnapshot -> com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseStoredDidLengths(snapshotParts[1])
                    operation == DoIpDirectRead.Operation.ALL_STORED_RECORDS ->
                        com.camarodiag.gen5.data.obd.UdsDtcDecoder.parseStoredDidLengths(didHex)
                    else -> null
                }
                val extendedSupport = operation == DoIpDirectRead.Operation.EXTENDED_RECORD_SUPPORT
                val extendedData = operation == DoIpDirectRead.Operation.EXTENDED_RECORD_DATA
                val extendedParts = if (extendedData) didHex.split(':') else listOf(didHex)
                val extendedRecordSize = if (extendedData) {
                    require(extendedParts.size == 2 && extendedParts[1].matches(Regex("[0-9]{1,4}")))
                    extendedParts[1].toInt().also { require(it in 1..4090) }
                } else null
                val extendedRecord = if (extendedSupport || extendedData) {
                    require(extendedParts[0].matches(Regex("[0-9A-Fa-f]{2}")))
                    extendedParts[0].toInt(16).also { require(it in 1..0xEF) }
                } else null
                val memoryList = operation == DoIpDirectRead.Operation.MEMORY_DTCS
                val memoryDetail = operation in setOf(DoIpDirectRead.Operation.MEMORY_SNAPSHOT, DoIpDirectRead.Operation.MEMORY_EXTENDED)
                if (memoryList || memoryDetail) require(didHex.matches(Regex(if (memoryList) "[0-9A-Fa-f]{4}" else "[0-9A-Fa-f]{10}")))
                val memory = if (decodedMemory) snapshotParts[0].takeLast(2).toInt(16) else if (memoryList || memoryDetail) didHex.takeLast(2).toInt(16) else null
                if (memoryDetail) {
                    val record = didHex.substring(6, 8).toInt(16)
                    require(record != 0 && (operation != DoIpDirectRead.Operation.MEMORY_EXTENDED || record !in 0xF0..0xFD))
                }
                val target = resolveSelectedDoIpTarget(host, tester, ecu, _vehicle.value.vin, tls,
                    onTrace = { trace -> journalDoIpControlTrace(trace, current) })
                check(current())
                val did = if (operation in setOf(DoIpDirectRead.Operation.DID, DoIpDirectRead.Operation.SCALING_DID, DoIpDirectRead.Operation.MONITOR, DoIpDirectRead.Operation.OBD_DID, DoIpDirectRead.Operation.OBD_MONITOR)) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{4}")))
                    didHex.toInt(16)
                } else 0xF190
                val mask = if (legacyFilter || operation in setOf(DoIpDirectRead.Operation.DTC, DoIpDirectRead.Operation.DTC_COUNT, DoIpDirectRead.Operation.OBD_DTC, DoIpDirectRead.Operation.OBD_DTC_COUNT)) {
                    require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                    didHex.toInt(16)
                } else 255
                val severityFilter = operation in setOf(DoIpDirectRead.Operation.SEVERITY_COUNT, DoIpDirectRead.Operation.SEVERITY_LIST)
                val severityInfo = operation == DoIpDirectRead.Operation.SEVERITY_INFO
                if (severityFilter) require(didHex.matches(Regex("[0-9A-Fa-f]{4}")))
                if (severityInfo) require(didHex.matches(Regex("[0-9A-Fa-f]{6}")))
                val wwhMask = operation == DoIpDirectRead.Operation.OBD_WWH_MASK
                val wwhReadiness = operation == DoIpDirectRead.Operation.OBD_WWH_READINESS
                if (wwhMask) require(didHex.matches(Regex("[0-9A-Fa-f]{4}")))
                if (wwhReadiness) require(didHex.matches(Regex("[0-9A-Fa-f]{2}")))
                val isDetail = operation in setOf(DoIpDirectRead.Operation.DTC_SNAPSHOT, DoIpDirectRead.Operation.DTC_EXTENDED, DoIpDirectRead.Operation.OBD_DTC_SNAPSHOT, DoIpDirectRead.Operation.OBD_DTC_EXTENDED)
                if (isDetail) require(didHex.matches(Regex("[0-9A-Fa-f]{8}")))
                val detailDtc = if (decodedSnapshot || decodedExtended) snapshotParts[0].take(6).toInt(16) else if (isDetail || severityInfo || memoryDetail || legacyDetail) didHex.take(6).toInt(16) else 0
                val detailRecord = if (decodedSnapshot || decodedExtended) snapshotParts[0].substring(6, 8).toInt(16) else if (memoryDetail) didHex.substring(6, 8).toInt(16) else if (isDetail || legacyDetail) didHex.takeLast(2).toInt(16) else 1
                val clientTls = certificate?.let { DoIpClientTls.open(this@CalibrationViewModel.host.getApplication<Application>(), it, target) }
                check(current())
                if (operation in setOf(DoIpDirectRead.Operation.INVENTORY, DoIpDirectRead.Operation.OBD_INVENTORY)) {
                    val addresses = DoIpDirectRead.parseInventoryAddresses(didHex)
                    fun renderInventory(rows: List<DoIpDirectRead.InventoryEntry>, total: Int, complete: Boolean): String {
                        val title = localizedContext.getString(
                            if (complete) R.string.cal_doip_inventory_result else R.string.cal_doip_inventory_progress,
                            rows.count { it.vin != null }, total)
                        return title + rows.joinToString("\n", prefix = "\n") { row ->
                            if (row.vin == null) {
                                val reason = when (row.failure) {
                                    DoIpDirectRead.InventoryFailure.VIN_MISMATCH -> R.string.cal_doip_inventory_reason_vin
                                    DoIpDirectRead.InventoryFailure.PROTOCOL_IDENTITY -> R.string.cal_doip_inventory_reason_protocol
                                    DoIpDirectRead.InventoryFailure.NEGATIVE_RESPONSE -> R.string.cal_doip_inventory_reason_nrc
                                    DoIpDirectRead.InventoryFailure.TIMEOUT -> R.string.cal_doip_inventory_reason_timeout
                                    DoIpDirectRead.InventoryFailure.HEADER_NACK -> R.string.cal_doip_inventory_reason_header
                                    DoIpDirectRead.InventoryFailure.ROUTING_DENIED -> R.string.cal_doip_inventory_reason_routing
                                    DoIpDirectRead.InventoryFailure.DIAGNOSTIC_NACK -> R.string.cal_doip_inventory_reason_ack
                                    DoIpDirectRead.InventoryFailure.COMMUNICATION, null -> R.string.cal_doip_inventory_reason_io
                                }
                                localizedContext.getString(R.string.cal_doip_inventory_unverified, row.ecu) +
                                    " — " + localizedContext.getString(reason) +
                                    (row.failureCode?.let { " (0x%02X)".format(java.util.Locale.ROOT, it) } ?: "")
                            } else localizedContext.getString(R.string.cal_doip_inventory_verified, row.ecu, row.vin) +
                                (row.protocolValue?.let { protocol -> "\n" + localizedContext.getString(
                                    if (protocol == 1) R.string.cal_doip_inventory_obd_supported else R.string.cal_doip_inventory_obd_unknown,
                                    row.ecu, protocol) } ?: "")
                        }
                    }
                    val rows = DoIpDirectRead.inventory(target, addresses, options, clientTls,
                        onTrace = { selected, trace ->
                            journalDoIpTrace(selected, trace, current)
                            check(current())
                            _calibrationWorkspace.update { state ->
                                if (current()) state.copy(doIpTrace = (state.doIpTrace +
                                    ("%04X ".format(selected.ecu) + doIpTraceLine(trace))).takeLast(128)) else state
                            }
                        }, onControlTrace = { trace -> journalDoIpControlTrace(trace, current) }, current = current,
                        obd = operation == DoIpDirectRead.Operation.OBD_INVENTORY,
                        onProgress = { observed, total ->
                            check(current())
                            val partial = renderInventory(observed, total, false)
                            _calibrationWorkspace.update { state ->
                                if (current()) state.copy(doIpResult = partial) else state
                            }
                        })
                    if (!current()) return@launchEnhancedUdsRead
                    val rendered = renderInventory(rows, addresses.size, true)
                    _calibrationWorkspace.update { state -> if (current())
                        state.copy(doIpReading = false, doIpResult = rendered) else state }
                    if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
                    return@launchEnhancedUdsRead
                }
                val result = DoIpDirectRead.read(target, operation, did, mask = if (memoryList) didHex.take(2).toInt(16) else if (wwhMask || severityFilter) didHex.takeLast(2).toInt(16) else mask,
                    memory = memory, extendedRecordSize = extendedRecordSize, storedDidLengths = storedCatalog, extendedRecordLengths = extendedCatalog,
                    severityMask = if (severityFilter) didHex.take(2).toInt(16) else 255,
                    wwhSeverity = if (wwhMask) didHex.take(2).toInt(16) else 255,
                    wwhReadinessGroup = if (wwhReadiness) didHex.toInt(16) else null, multiLayout = layout,
                    sampleCount = sampleCount, intervalMs = intervalMs,
                    timeoutMs = options.timeoutMs, sessionOptions = options, clientTls = clientTls,
                    onTrace = { trace ->
                        journalDoIpTrace(target, trace, current)
                        check(current())
                        _calibrationWorkspace.update {
                            if (current()) it.copy(doIpTrace = (it.doIpTrace + doIpTraceLine(trace)).takeLast(128))
                            else it
                        }
                    }, onSample = { sample ->
                        check(current())
                        _calibrationWorkspace.update {
                            if (!current()) it else {
                                val row = doIpSampleRow(sample)
                                val observedVin = requireNotNull(sample.verifiedVin)
                                val observedGateway = requireNotNull(sample.gatewayLogicalAddress)
                                require(observedVin == target.expectedVin)
                                val previous = it.doIpMonitorReport ?: DoIpMonitorReport(
                                    observedVin, observedGateway, target.tester, target.ecu, did, tls,
                                    System.currentTimeMillis(), emptyList(),
                                    obdOnUds = operation in setOf(DoIpDirectRead.Operation.OBD_MONITOR,
                                        DoIpDirectRead.Operation.OBD_MULTI_MONITOR),
                                    complete = false, requestedSamples = sampleCount)
                                val report = previous.appendVerified(row, observedVin, observedGateway,
                                    System.currentTimeMillis())
                                it.copy(doIpLiveSamples = report.samples, doIpMonitorReport = report)
                            }
                        }
                    }, onControlTrace = { trace -> journalDoIpControlTrace(trace, current) },
                    commands = fixedCommands, approval = approval, isContextCurrent = current,
                    isReadContextCurrent = current,
                    dtc = detailDtc, record = storedRecord ?: extendedRecord ?: detailRecord, onCommandReply = { index, reply ->
                        check(current())
                        requireNotNull(sequenceProgress).record(index, reply)
                        val line = localizedContext.getString(R.string.cal_doip_sequence_reply, index,
                            reply.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                        _calibrationWorkspace.update { if (current()) it.copy(doIpResult =
                            (it.doIpResult + "\n" + line).trimStart()) else it }
                    })
                if (!current()) return@launchEnhancedUdsRead
                if (operation == DoIpDirectRead.Operation.EXCHANGE) {
                    requireNotNull(sequenceProgress).requireComplete(result.commandReplies.size)
                }
                val module = "DoIP 0x" + ecu.uppercase()
                val report = result.dtcs
                // A filtered report is not a complete replacement of the ECU's DTC list.
                if (report != null && operation == DoIpDirectRead.Operation.DTC &&
                    UdsDtcFilter(mask, report.statusAvailabilityMask).canReplaceInventory) {
                    val mapped = report.records.map { it.toDiagnosticDtc(module) }
                    this@CalibrationViewModel.host.replaceScopedUdsDtcs(module, mapped, current)
                }
                val count = result.dtcCount
                val detail = result.dtcDetail
                val rendered = when {
                    operation == DoIpDirectRead.Operation.OBD_IDENTIFY -> localizedContext.getString(
                        if (result.obdProtocolValue == 1) R.string.cal_doip_obd_verified else R.string.cal_doip_obd_unknown,
                        result.obdProtocolValue ?: 0, result.vin.orEmpty())
                    operation == DoIpDirectRead.Operation.OBD_DID -> localizedContext.getString(R.string.cal_doip_obd_data,
                        did, result.data?.joinToString(" ") { "%02X".format(it.toInt() and 255) }.orEmpty())
                    operation == DoIpDirectRead.Operation.SCALING_DID -> localizedContext.getString(
                        R.string.cal_doip_scaling_result, did,
                        result.data?.joinToString(" ") { "%02X".format(it.toInt() and 255) }.orEmpty())
                    result.multiValues.isNotEmpty() -> result.multiValues.joinToString("\n") { row ->
                        localizedContext.getString(R.string.cal_doip_multi_result, row.did, row.data.size,
                            row.data.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    }
                    result.wwhReport != null -> requireNotNull(result.wwhReport).let { wwh ->
                        val unavailable = localizedContext.getString(R.string.cal_status_unresolved)
                        localizedContext.getString(R.string.cal_doip_wwh_result, wwh.kind.subfunction, wwh.records.size,
                            wwh.statusAvailability, wwh.format) + "\n" +
                            localizedContext.getString(R.string.cal_doip_wwh_metadata,
                                wwh.severityAvailability?.let { "%02X".format(it) } ?: unavailable,
                                wwh.readinessGroup?.let { "%02X".format(it) } ?: unavailable) +
                            (wwh.effectiveStatusMask?.let { effective ->
                                "\n" + localizedContext.getString(R.string.cal_doip_wwh_filters,
                                    requireNotNull(wwh.requestedStatusMask), effective,
                                    requireNotNull(wwh.requestedSeverityMask), requireNotNull(wwh.effectiveSeverityMask)) +
                                    (if (wwh.filterAvailable == false) "\n" +
                                        localizedContext.getString(R.string.cal_doip_wwh_filter_unavailable) else "")
                            } ?: "") +
                            wwh.records.joinToString(separator = "") { row ->
                                "\n" + localizedContext.getString(R.string.cal_doip_wwh_record, row.dtc, row.status,
                                    row.severity?.let { "%02X".format(it) } ?: unavailable) +
                                    " — " + renderUdsDtcStatus(row.status, wwh.statusAvailability)
                            }
                    }
                    result.commandReplies.isNotEmpty() ->
                        localizedContext.getString(R.string.cal_doip_sequence_complete,
                            requireNotNull(sequenceProgress).verified, requireNotNull(fixedCommands).size) + "\n" +
                            result.commandReplies.mapIndexed { index, reply ->
                                localizedContext.getString(R.string.cal_doip_sequence_reply, index + 1,
                                    reply.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            }.joinToString("\n")
                    result.decodedExtended != null -> requireNotNull(result.decodedExtended).let { report ->
                        val heading = (result.decodedMemory?.let { localizedContext.getString(R.string.cal_doip_decoded_memory, it) + "\n" } ?: "") +
                            localizedContext.getString(R.string.cal_doip_decoded_extended_result, report.dtc, report.status, report.records.size)
                        (listOf(heading) + report.records.map { row ->
                            localizedContext.getString(R.string.cal_doip_decoded_extended_record_row, row.number,
                                row.data.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                        }).joinToString("\n")
                    }
                    result.decodedSnapshot != null -> requireNotNull(result.decodedSnapshot).let { report ->
                        val heading = (result.decodedMemory?.let { localizedContext.getString(R.string.cal_doip_decoded_memory, it) + "\n" } ?: "") +
                            localizedContext.getString(R.string.cal_doip_decoded_snapshot_result, report.dtc, report.status, report.records.size)
                        (listOf(heading) + report.records.flatMap { row ->
                            listOf(localizedContext.getString(R.string.cal_doip_snapshot_record_result, row.record)) +
                                row.dids.map { item -> localizedContext.getString(R.string.cal_doip_multi_result,
                                    item.did, item.data.size, item.data.joinToString(" ") { "%02X".format(it.toInt() and 255) }) }
                        }).joinToString("\n")
                    }
                    result.allStoredReport != null -> requireNotNull(result.allStoredReport).let { report ->
                        val heading = (result.requestedStoredRecord?.takeIf { it != 255 }?.let {
                            localizedContext.getString(R.string.cal_doip_stored_record_result, it) + "\n"
                        } ?: "") + localizedContext.getString(R.string.cal_doip_all_stored_result, report.records.size)
                        (listOf(heading) + report.records.flatMap { row ->
                            listOf(localizedContext.getString(R.string.cal_doip_stored_record_result, row.record),
                                localizedContext.getString(R.string.cal_doip_detail_result, row.dtc, row.status,
                                    row.rawRecord.joinToString(" ") { "%02X".format(it.toInt() and 255) })) +
                                row.dids.map { item ->
                                    localizedContext.getString(R.string.cal_doip_multi_result, item.did, item.data.size,
                                        item.data.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                                }
                        }).joinToString("\n")
                    }
                    result.storedReport != null -> requireNotNull(result.storedReport).let { stored ->
                        val heading = localizedContext.getString(R.string.cal_doip_stored_record_result, stored.record)
                        val detail = stored.detail
                        heading + "\n" + if (detail == null) localizedContext.getString(R.string.cal_doip_stored_record_empty)
                        else localizedContext.getString(R.string.cal_doip_stored_record_count,
                            detail.records.first().toInt() and 255) + "\n" +
                            localizedContext.getString(R.string.cal_doip_detail_result, detail.dtc, detail.status,
                                detail.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    }
                    result.legacyReport != null -> requireNotNull(result.legacyReport).let { legacy ->
                        val heading = localizedContext.getString(if (legacy.subfunction in 0x0F..0x11)
                            R.string.cal_doip_legacy_mirror_result else R.string.cal_doip_legacy_emissions_result)
                        val list = legacy.list
                        val count = legacy.count
                        val detail = legacy.detail
                        heading + "\n" + when {
                            list != null -> renderUdsDtcList(list, mask)
                            count != null -> renderUdsDtcCount(count, mask)
                            detail != null -> localizedContext.getString(R.string.cal_doip_detail_result, detail.dtc, detail.status,
                                detail.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            else -> error("Missing legacy DTC result")
                        }
                    }
                    result.extendedRecordReport != null -> requireNotNull(result.extendedRecordReport).let { report ->
                        val heading = localizedContext.getString(R.string.cal_doip_extended_record_result, report.record, report.entries.size)
                        heading + (report.availability?.let { "\n" + localizedContext.getString(R.string.cal_doip_extended_record_mask, it) } ?: "") +
                            report.entries.joinToString("\n", prefix = "\n") { entry ->
                                if (report.availability != null) "0x%06X — 0x%02X".format(entry.dtc, entry.status)
                                else localizedContext.getString(R.string.cal_doip_detail_result, entry.dtc, entry.status,
                                    entry.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            }
                    }
                    result.memoryReport != null -> requireNotNull(result.memoryReport).let { memoryReport ->
                        val heading = localizedContext.getString(R.string.cal_doip_memory_result, memoryReport.memory)
                        val list = memoryReport.list
                        val memoryDetailResult = memoryReport.detail
                        heading + "\n" + when {
                            list != null -> renderUdsDtcList(list, didHex.take(2).toInt(16))
                            memoryDetailResult != null -> localizedContext.getString(R.string.cal_doip_detail_result,
                                memoryDetailResult.dtc, memoryDetailResult.status,
                                memoryDetailResult.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                            else -> error("Missing memory DTC result")
                        }
                    }
                    detail != null -> localizedContext.getString(R.string.cal_doip_detail_result,
                        detail.dtc, detail.status, detail.records.joinToString(" ") { "%02X".format(it.toInt() and 255) })
                    count != null -> renderUdsDtcCount(count, mask)
                    result.samples.isNotEmpty() -> localizedContext.getString(R.string.cal_doip_monitor_complete, result.samples.size)
                    operation in setOf(DoIpDirectRead.Operation.FIRST_FAILED_DTC, DoIpDirectRead.Operation.FIRST_CONFIRMED_DTC,
                        DoIpDirectRead.Operation.RECENT_FAILED_DTC, DoIpDirectRead.Operation.RECENT_CONFIRMED_DTC) && report != null -> {
                        val title = localizedContext.getString(when (operation) {
                            DoIpDirectRead.Operation.FIRST_FAILED_DTC -> R.string.cal_doip_first_failed
                            DoIpDirectRead.Operation.FIRST_CONFIRMED_DTC -> R.string.cal_doip_first_confirmed
                            DoIpDirectRead.Operation.RECENT_FAILED_DTC -> R.string.cal_doip_recent_failed
                            else -> R.string.cal_doip_recent_confirmed
                        })
                        title + ": " + (report.records.singleOrNull()?.let {
                            renderUdsDtcRecord(it, report.statusAvailabilityMask)
                        } ?: localizedContext.getString(R.string.cal_doip_no_historical_dtc))
                    }
                    operation in setOf(DoIpDirectRead.Operation.SUPPORTED_DTCS, DoIpDirectRead.Operation.PERMANENT_DTCS) && report != null ->
                        localizedContext.getString(if (operation == DoIpDirectRead.Operation.PERMANENT_DTCS)
                            R.string.cal_doip_permanent_result else R.string.cal_doip_supported_result,
                            report.records.size, report.statusAvailabilityMask) +
                            report.records.joinToString(separator = "\n", prefix = "\n") {
                                renderUdsDtcRecord(it, report.statusAvailabilityMask)
                            }
                    result.severityReport != null -> requireNotNull(result.severityReport).let { report ->
                        if (report.count != null)
                            localizedContext.getString(R.string.cal_doip_severity_count_result, report.count,
                                report.availabilityMask, report.formatIdentifier ?: 0)
                        else localizedContext.getString(R.string.cal_doip_severity_list_result, report.records.size, report.availabilityMask) +
                            report.records.joinToString(separator = "\n", prefix = "\n") { row ->
                                localizedContext.getString(R.string.cal_doip_severity_record, row.dtc, row.severity, row.functionalUnit, row.status)
                            }
                    }
                    result.faultCounters != null -> requireNotNull(result.faultCounters).let { rows ->
                        localizedContext.getString(R.string.cal_doip_fault_counters_result, rows.size) +
                            rows.joinToString(separator = "\n", prefix = "\n") {
                                "0x%06X — %d".format(it.dtc, it.counter)
                            }
                    }
                    result.snapshotIndex != null -> requireNotNull(result.snapshotIndex).let { rows ->
                        localizedContext.getString(R.string.cal_doip_snapshot_index_result, rows.size) +
                            rows.joinToString(separator = "\n", prefix = "\n") { "0x%06X — 0x%02X".format(it.dtc, it.record) }
                    }
                    report != null -> renderUdsDtcList(report, mask)
                    operation == DoIpDirectRead.Operation.VIN -> result.vin.orEmpty()
                    else -> result.data?.joinToString(" ") { "%02X".format(it.toInt() and 255) }.orEmpty()
                }
                val monitorReport = if (multiMonitor || operation in setOf(DoIpDirectRead.Operation.MONITOR, DoIpDirectRead.Operation.OBD_MONITOR))
                    DoIpMonitorReport(checkNotNull(result.vin), result.gateway.logicalAddress,
                        target.tester, target.ecu, did, tls, System.currentTimeMillis(),
                        result.samples.map(::doIpSampleRow), obdOnUds = operation in setOf(
                            DoIpDirectRead.Operation.OBD_MONITOR, DoIpDirectRead.Operation.OBD_MULTI_MONITOR),
                        complete = result.samples.size == sampleCount, requestedSamples = sampleCount) else null
                _calibrationWorkspace.update { if (current()) it.copy(doIpReading = false, doIpResult = rendered,
                    doIpTrace = result.trace.map(::doIpTraceLine), doIpMonitorReport = monitorReport) else it }
                if (current()) appendCanConsoleSystemEvent(localizedContext.getString(R.string.cal_doip_console_complete))
            } catch (cancelled: CancellationException) {
                if (current()) _calibrationWorkspace.update {
                    val summary = if (operation == DoIpDirectRead.Operation.EXCHANGE && fixedCommands != null)
                        localizedContext.getString(R.string.cal_doip_sequence_incomplete,
                            requireNotNull(sequenceProgress).verified, fixedCommands.size) else ""
                    it.copy(doIpReading = false, doIpResult =
                        (it.doIpResult + "\n" + summary).trim())
                }
                throw cancelled
            } catch (error: Exception) {
                val baseMessage = doIpFailureMessage(error, R.string.cal_doip_failed)
                val message = if (operation == DoIpDirectRead.Operation.EXCHANGE && fixedCommands != null)
                    localizedContext.getString(R.string.cal_doip_sequence_incomplete,
                        requireNotNull(sequenceProgress).verified, fixedCommands.size) + "\n" + baseMessage else baseMessage
                if (current()) appendCanConsoleSystemEvent(message, succeeded = false)
                if (current()) _calibrationWorkspace.update {
                    val error = message
                    it.copy(doIpReading = false, doIpResult =
                        if (operation in setOf(DoIpDirectRead.Operation.EXCHANGE,
                            DoIpDirectRead.Operation.INVENTORY, DoIpDirectRead.Operation.OBD_INVENTORY) &&
                            it.doIpResult.isNotBlank())
                            it.doIpResult + "\n" + error else error)
                }
            }
        }
    }

}
