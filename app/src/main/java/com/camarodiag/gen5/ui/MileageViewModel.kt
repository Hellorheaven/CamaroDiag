package com.camarodiag.gen5.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.core.content.edit
import com.camarodiag.gen5.R
import androidx.lifecycle.viewModelScope
import com.camarodiag.gen5.data.db.DiagnosticDatabase
import com.camarodiag.gen5.data.db.SavedSessionEntity
import com.camarodiag.gen5.data.obd.BluetoothObdManager
import com.camarodiag.gen5.data.obd.DoIpDirectRead
import com.camarodiag.gen5.data.obd.DoIpMemoryBackup
import com.google.firebase.auth.FirebaseAuth
import com.camarodiag.gen5.auth.AccountAccessSnapshot
import com.camarodiag.gen5.auth.LicenseLevel
import com.camarodiag.gen5.auth.LicenseRolloutConfig
import com.camarodiag.gen5.auth.AccountStorageKeys
import com.camarodiag.gen5.data.obd.CamaroUdsProtocol
import com.camarodiag.gen5.data.obd.Obd2FeatureEngine
import com.camarodiag.gen5.data.obd.EcuBackupCoverage
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012FuelSessionHistory
import com.camarodiag.gen5.data.obd.EcuBenchExpertPlan
import com.camarodiag.gen5.data.obd.J2534LiveMemoryBackup
import com.camarodiag.gen5.data.obd.ObdbCamaroSignalSet
import com.camarodiag.gen5.data.obd.CamaroSignalCatalog
import com.camarodiag.gen5.data.obd.ObdDtc
import com.camarodiag.gen5.data.obd.ObdScanReport
import com.camarodiag.gen5.data.obd.ObdTransportFailurePolicy
import com.camarodiag.gen5.data.obd.ObdSupersededSessionException
import com.camarodiag.gen5.data.obd.EcuWriteConsentFlow
import com.camarodiag.gen5.data.obd.DoIpClientCertificateSelection
import com.camarodiag.gen5.data.obd.CanAdapterRestorationException
import com.camarodiag.gen5.data.obd.J2534BridgeConnectionForm
import com.camarodiag.gen5.data.obd.AdapterEndpointPreflight
import com.camarodiag.gen5.data.obd.AdapterConnectionFailurePolicy
import com.camarodiag.gen5.data.obd.UsbPermissionResultBus
import com.camarodiag.gen5.data.obd.UsbPermissionReconnectPolicy
import com.camarodiag.gen5.data.obd.CanConsolePhysicalExchangeException
import com.camarodiag.gen5.data.obd.CanConsoleExportPolicy
import com.camarodiag.gen5.mileageaudit.MileageAuditEngine
import com.camarodiag.gen5.mileageaudit.MileageHistoryCodec
import com.camarodiag.gen5.domain.model.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random
import java.security.MessageDigest
import kotlin.coroutines.resume
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import androidx.lifecycle.ViewModel

/** Stable selected-vehicle profile key; VIN is stored and checked separately. */
private fun mileageVehicleContext(vehicle: VehicleProfile): String =
    listOf(vehicle.modelYear.toString(),vehicle.engine.name,vehicle.transmission.name,vehicle.market.name)
        .joinToString("|")

/** Owns mileage audit, exploration and local history. */
internal class MileageViewModel(application: Application, private val host: MainViewModel) : ViewModel() {
    internal val _mileageReport = MutableStateFlow<MileageAuditReport?>(null)
    val mileageReport: StateFlow<MileageAuditReport?> = _mileageReport.asStateFlow()
    // One dated observation in the same live context, separate from a
    // failed/current audit. Never used as the current result or export.
    internal val _lastVerifiedMileageReport=MutableStateFlow<MileageAuditReport?>(null)
    val lastVerifiedMileageReport=_lastVerifiedMileageReport.asStateFlow()
    internal val _mileageAuditBusy=MutableStateFlow(false)
    val mileageAuditBusy=_mileageAuditBusy.asStateFlow()
    internal val _mileageAuditMessage = MutableStateFlow<String?>(null)
    val mileageAuditMessage = _mileageAuditMessage.asStateFlow()
    @Volatile internal var mileageAuditJob: Job? = null
        set(value) {
            if(field===value)return
            field=value
            host.admissionChanged(value)
        }
    @Volatile internal var mileageAuditGeneration=0L
    internal val _mileageExploration=MutableStateFlow<MileageAuditEngine.Exploration?>(null)
    val mileageExploration=_mileageExploration.asStateFlow()
    internal val _mileageExploreBusy=MutableStateFlow(false)
    val mileageExploreBusy=_mileageExploreBusy.asStateFlow()
    internal val _mileageExploreMessage=MutableStateFlow("")
    val mileageExploreMessage=_mileageExploreMessage.asStateFlow()
    internal val _mileageExploreHistory=MutableStateFlow<List<MileageAuditEngine.Exploration>>(emptyList())
    val mileageExploreHistory=_mileageExploreHistory.asStateFlow()
    // Bounded to one lightweight status per route in the current session.
    // No-reply attempts are not stored as historical physical evidence.
    internal var mileageRouteAttempts=emptyMap<MileageAuditEngine.Route,MileageAuditEngine.RouteAttemptSummary>()
    internal val mileageHistoryStore=MileageHistoryStore(application)
    internal var mileageHistoryRestoreJob:Job?=null
    internal val _mileageCandidates=MutableStateFlow<List<MileageAuditEngine.Candidate>>(emptyList())
    val mileageCandidates=_mileageCandidates.asStateFlow()

    internal fun localizedMileageSummaryForStorage(report: com.camarodiag.gen5.domain.model.MileageAuditReport): String {
        return with(host) {
        // Preserve the exact engine verdict, including exclusions for
        // conflicting or unverified readings. Do not recalculate it here.
        return if (localizedContext.resources.configuration.locales[0].language == "fr")
            report.summaryFr else report.summaryEn
    
        }
    }

    internal fun mileageRouteAvailability(route:MileageAuditEngine.Route):MileageAuditEngine.RouteAvailability {
        return with(host) {
        return when {
            obdManager.isSimulationActive->MileageAuditEngine.RouteAvailability.SIMULATION
            obdManager.isDemoMode||!(obdManager.isObdCommandChannelAvailable||obdManager.isJ2534BridgeConnected())->
                MileageAuditEngine.RouteAvailability.DISCONNECTED
            route.stnProtocol in obdManager.availableUdsReadProfiles(route.tx,route.rx)->
                MileageAuditEngine.RouteAvailability.AVAILABLE
            obdManager.isJ2534BridgeConnected()->MileageAuditEngine.RouteAvailability.RECONFIGURE_BRIDGE
            else->MileageAuditEngine.RouteAvailability.HARDWARE_UNSUPPORTED
        }
    
        }
    }

    fun mileageRouteInventory():List<MileageAuditEngine.RouteInventoryEntry> {
        return with(host) {
        val vin=_vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        val context=mileageVehicleContext(_vehicle.value)
        val observations=(listOfNotNull(_mileageExploration.value)+_mileageExploreHistory.value)
            .filter { it.plan.vehicleContext==context }
            .distinctBy { it.startedAtMs to it.plan.route }
        return MileageAuditEngine.routeInventory(vin,observations,
            MileageAuditEngine.Route.entries.associateWith(::mileageRouteAvailability),mileageRouteAttempts)
    
        }
    }

    fun probeMileageRoute(route:MileageAuditEngine.Route,confirmed:Boolean) {
        return with(host) {
        runMileageExploration(route,"","","","100",confirmed,false,true)
    
        }
    }

    fun exploreMileageDids(route:MileageAuditEngine.Route,didText:String,
        displayedKm:String,notes:String,intervalText:String,confirmed:Boolean,
        includeFaultHistory:Boolean=true) {
        return with(host) {
        runMileageExploration(route,didText,displayedKm,notes,intervalText,confirmed,includeFaultHistory,false)
    
        }
    }

    internal fun runMileageExploration(route:MileageAuditEngine.Route,didText:String,
        displayedKm:String,notes:String,intervalText:String,confirmed:Boolean,
        includeFaultHistory:Boolean,identityOnly:Boolean):String? {
        return with(host) {
        fun rejected(message:String):String {
            _mileageExploreMessage.value=message
            return message
        }
        if(!requirePremiumLicense())return rejected(_connectionMessage.value.orEmpty().ifBlank{
            localizedContext.getString(R.string.control_body_route_unavailable)
        })
        if(!confirmed)return rejected(localizedContext.getString(R.string.control_body_route_unavailable))
        if (fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || _mileageExploreBusy.value || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            fullObdScanJob?.isCompleted == false || nativeFunctionalCleanup?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false || canMonitorJob?.isCompleted == false ||
            canRequestJob?.isCompleted == false || detachedCanMonitorJob?.isCompleted == false ||
            detachedCanRequestJob?.isCompleted == false || _liveCanMonitorState.value.isDoIpActive) {
            return rejected(localizedContext.getString(R.string.can_sniffer_busy))
        }
        val selected=_vehicle.value
        // Model-year selection alone does not establish that the entered VIN
        // belongs to the Camaro 2012 route table. Same scope as Pilotage.
        if (selected.modelYear != 2012 || !VehicleVinMatcher.isCamaroCandidate(selected.vin) ||
            VehicleVinMatcher.modelYearFromVin(selected.vin) != 2012)
            return rejected(localizedContext.getString(R.string.control_body_profile_mismatch))
        val plan=runCatching {
            MileageAuditEngine.ExplorePlan(selected.vin.trim().uppercase(),route,
                if(identityOnly)emptyList()else MileageAuditEngine.parseDidList(didText),
                if(identityOnly)0.0 else displayedKm.trim().replace(',','.').toDouble(),notes.take(256),
                intervalText.toLong(),includeFaultHistory=includeFaultHistory,identityOnly=identityOnly,
                vehicleContext=mileageVehicleContext(selected))
                .also { require(it.valid&&selected.modelYear==2012) }
        }.getOrElse {
            return rejected("INVALID_PLAN (Camaro 2012 / VIN / DID / km / interval)")
        }
        val owner=authenticatedAccountUid?:return rejected(localizedContext.getString(R.string.control_body_route_unavailable))
        mileageHistoryRestoreJob?.cancel()
        val admitted=launchEnhancedUdsRead { current->
            _mileageExploreBusy.value=true
            _mileageExploreMessage.value=""
            _mileageExploration.value=null
            _mileageCandidates.value=emptyList()
            beginBusyOperation()
            fun guard(){if(!current())throw CancellationException("Diagnostic context changed")}
            val started=System.currentTimeMillis()
            var contextRows=emptyList<MileageAuditEngine.ContextObservation>()
            var connectionFailure: Exception? = null
            fun retain(report:MileageAuditEngine.Exploration,running:Boolean=true){
                if(current()){
                    val scoped=report.copy(plan=plan,context=contextRows,startedAtMs=started)
                    mileageRouteAttempts=mileageRouteAttempts+
                        (route to MileageAuditEngine.summarizeRouteAttempt(scoped,running))
                    _mileageExploration.value=scoped
                }
            }
            retain(MileageAuditEngine.Exploration(plan,started,emptyList(),false,null))
            val deadline=System.nanoTime()/1000000+plan.budgetMs
            fun remainingPlan():MileageAuditEngine.ExplorePlan? {
                val left=deadline-System.nanoTime()/1000000
                return if(left<1000)null else plan.copy(budgetMs=minOf(plan.budgetMs,left))
            }
            suspend fun pass(available:Boolean,
                unavailable:MileageAuditEngine.ReplyStatus=MileageAuditEngine.ReplyStatus.HW_UNSUPPORTED,
                read:suspend (Int,Long)->ByteArray):MileageAuditEngine.Exploration {
                val scoped=if(available)remainingPlan() else plan
                if(scoped==null)return MileageAuditEngine.Exploration(plan,started,emptyList(),false,"BUDGET_EXHAUSTED")
                return MileageAuditEngine.explore(scoped,available,read,wait={delay(it)},requireCurrent=::guard,
                    clock={System.nanoTime()/1000000},wallClock={System.currentTimeMillis()},
                    onUpdate={retain(it)},unavailableStatus=unavailable)
            }
            try{
                guard()
                // Recover a stationary before-drive baseline even if the
                // connector was disconnected or Android restarted meanwhile.
                val previous=try {
                    withContext(Dispatchers.IO) { mileageHistoryStore.load(owner,plan.vin) }
                } catch(cancelled:CancellationException){throw cancelled}
                catch(_:Exception){emptyList()}
                guard()
                val retained=_mileageExploreHistory.value.filter { it.plan.vin==plan.vin }
                _mileageExploreHistory.value=MileageHistoryCodec.merge(plan.vin,retained,previous)
                val availability=mileageRouteAvailability(route)
                val available=availability==MileageAuditEngine.RouteAvailability.AVAILABLE
                val unavailable=when(availability) {
                    MileageAuditEngine.RouteAvailability.DISCONNECTED,MileageAuditEngine.RouteAvailability.SIMULATION->
                        MileageAuditEngine.ReplyStatus.NO_PHYSICAL_CONNECTION
                    MileageAuditEngine.RouteAvailability.RECONFIGURE_BRIDGE->
                        MileageAuditEngine.ReplyStatus.ROUTE_RECONFIGURATION_REQUIRED
                    else->MileageAuditEngine.ReplyStatus.HW_UNSUPPORTED
                }
                val result=if(!available)pass(false,unavailable){_,_->error("No physical route")}
                else obdManager.withSelectedUdsReadSession(route.tx,route.rx,route.stnProtocol,
                    plan.timeoutMs,plan.dids.toSet()+0xF190) { client->
                    val initialPlan=remainingPlan()
                        ?:return@withSelectedUdsReadSession MileageAuditEngine.Exploration(plan,started,emptyList(),false,"BUDGET_EXHAUSTED")
                    val context=MileageAuditEngine.collectContext(initialPlan,true,
                        exchange={payload,timeout->
                            guard()
                            kotlinx.coroutines.withTimeoutOrNull(timeout){
                                if(payload.contentEquals(byteArrayOf(0x22,0xF1.toByte(),0x90.toByte())))
                                    client.observeDataByIdentifier(0xF190,timeout)
                                else client.observeMileageContext(payload,timeout)
                            }?:throw java.util.concurrent.TimeoutException("Context exchange deadline")
                        },wait={delay(it)},guard=::guard,clock={System.nanoTime()/1000000},
                        wallClock={System.currentTimeMillis()},onUpdate={rows->
                            contextRows=rows
                            retain(MileageAuditEngine.Exploration(plan,started,emptyList(),false,null))
                        })
                    contextRows=context.rows
                    if(context.stopReason!=null){
                        MileageAuditEngine.Exploration(plan,started,emptyList(),false,context.stopReason,contextRows)
                    }else{
                    guard()
                    delay(plan.intervalMs)
                    pass(true){did,timeout->
                        // A timeout may leave a late response in the adapter.
                        // Cancel this pass, never proceed to a different DID.
                        kotlinx.coroutines.withTimeoutOrNull(timeout){client.observeDataByIdentifier(did,timeout)}
                            ?:throw java.util.concurrent.TimeoutException("DID exchange deadline")
                    }.copy(context=contextRows,startedAtMs=started).also { scan ->
                        // Completion is not publishable until the final VIN exchange finishes.
                        retain(if(scan.completed)scan.copy(completed=false) else scan)
                    }.let { scan->
                        if(!scan.completed)scan else {
                            guard()
                            delay(plan.intervalMs)
                            val initialRows=contextRows
                            val finalPlan=remainingPlan()
                                ?:return@withSelectedUdsReadSession scan.copy(completed=false,stopReason="BUDGET_EXHAUSTED")
                            val final=MileageAuditEngine.collectContext(finalPlan,false,
                                exchange={payload,timeout->
                                    guard()
                                    kotlinx.coroutines.withTimeoutOrNull(timeout){
                                        if(payload.contentEquals(byteArrayOf(0x22,0xF1.toByte(),0x90.toByte())))
                                            client.observeDataByIdentifier(0xF190,timeout)
                                        else client.observeMileageContext(payload,timeout)
                                    }?:throw java.util.concurrent.TimeoutException("Final VIN deadline")
                                },wait={delay(it)},guard=::guard,clock={System.nanoTime()/1000000},
                                wallClock={System.currentTimeMillis()},onUpdate={rows->
                                    contextRows=initialRows+rows.map { it.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN) }
                                    retain(scan.copy(completed=false))
                                })
                            contextRows=initialRows+final.rows.map { it.copy(kind=MileageAuditEngine.ContextKind.FINAL_VIN) }
                            val reason=final.stopReason?.let { "FINAL_"+it }?:
                                if(final.rows.none { it.vin==plan.vin&&it.status=="POSITIVE" })
                                    "FINAL_VIN_UNVERIFIED" else if(scan.initialVin!=plan.vin)
                                    "INITIAL_VIN_UNVERIFIED" else null
                            scan.copy(context=contextRows,completed=reason==null,stopReason=reason)
                        }
                    }
                    }
                }
                guard()
                retain(result,running=false)
                _mileageExploreMessage.value=result.stopReason?:"COMPLETE"
            }catch(cancelled:CancellationException){
                if(current()){
                    val prefix=_mileageExploration.value
                    val reason=if(cancelled is kotlinx.coroutines.TimeoutCancellationException)"TIMEOUT"else "CANCELLED"
                    retain(prefix?.copy(completed=false,stopReason=reason)
                        ?:MileageAuditEngine.Exploration(plan,started,emptyList(),false,reason),running=false)
                    _mileageExploreMessage.value=reason
                }
                throw cancelled
            }catch(error:Exception){
                if(current()){
                    val prefix=_mileageExploration.value
                    retain(prefix?.copy(completed=false,stopReason=prefix.stopReason?:"TRANSPORT_ERROR")
                        ?:MileageAuditEngine.Exploration(plan,started,emptyList(),false,"TRANSPORT_ERROR"),running=false)
                    _mileageExploreMessage.value=error.javaClass.simpleName
                    // Save already captured wire evidence before connection-loss
                    // cleanup invalidates the session and clears live reports.
                    if (ObdTransportFailurePolicy.isConnectionLoss(error))
                        connectionFailure = error
                }
            }finally{
                try {
                    if(current())_mileageExploration.value?.let { report->
                        val history=_mileageExploreHistory.value.filter { it.plan.vin==report.plan.vin }
                        _mileageCandidates.value=emptyList()
                        fun publishCandidates(retained:List<MileageAuditEngine.Exploration>){
                            _mileageCandidates.value=runCatching {
                                MileageAuditEngine.correlateHistory(retained.filter {
                                    it.startedAtMs<report.startedAtMs && it.plan.vehicleContext==report.plan.vehicleContext
                                },report)
                            }.getOrDefault(emptyList())
                        }
                        // Do not fill the history with attempts made without any
                        // physical exchange. Store actual raw or wire evidence,
                        // including incomplete/cancelled passes.
                        val observed=report.context.any { it.responseHex!=null || it.wireEvidence!=null } ||
                            report.attempts.any { it.rawHex!=null || it.wireEvidence!=null }
                        if(observed) {
                            val next=MileageHistoryCodec.append(report.plan.vin,history,report)
                            _mileageExploreHistory.value=next
                            publishCandidates(next)
                            val stored=withContext(kotlinx.coroutines.NonCancellable) {
                                withContext(Dispatchers.IO) {
                                    mileageHistoryStore.append(owner,report,next,::guard)
                                }
                            }
                            if(current()){
                                _mileageExploreHistory.value=stored
                                publishCandidates(stored)
                            }
                        }
                    }
                } catch(error:Exception) {
                    if(current())_mileageExploreMessage.value=localizedContext.getString(
                        R.string.mileage_history_save_failed,error.javaClass.simpleName)
                } finally {
                    if(current())_mileageExploreBusy.value=false
                    endBusyOperation()
                    connectionFailure?.let { failure ->
                        if (current()) {
                            val message = _mileageExploreMessage.value
                            reportConnectionLoss(failure)
                            // Retain the diagnostic explanation, not a stale live
                            // measurement. Saved captures are recoverable as history.
                            if (authenticatedAccountUid == owner && _vehicle.value == selected)
                                _mileageExploreMessage.value = message
                        }
                    }
                }
            }
        }
        return if(admitted)null else rejected(localizedContext.getString(R.string.can_sniffer_busy))
    
        }
    }

    fun stopMileageExploration() {
        return with(host) {
        if(_mileageExploreBusy.value)enhancedUdsJob?.cancel()
    
        }
    }

    fun restoreMileageExploration() {
        return with(host) {
        if(!hasPremiumLicense() || _mileageExploreBusy.value ||
            // Cancellation is not completion: keep the restore slot reserved
            // until its IO read and coroutine cleanup have actually finished.
            mileageHistoryRestoreJob?.isCompleted==false)return
        val owner=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val selectedVehicle=_vehicle.value
        val vin=selectedVehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        if(!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))) {
            _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_vin_required)
            return
        }
        val original=_mileageExploration.value
        val profile=currentSimulationProfile
        val connection=connectionAttemptGeneration
        fun current()=canResumeExport(generation,owner)&&hasPremiumLicense()&&
            connection==connectionAttemptGeneration&&
            profile==currentSimulationProfile&&!_mileageExploreBusy.value&&
            selectedVehicle==_vehicle.value&&
            _vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)==vin&&
            _mileageExploration.value===original
        mileageHistoryRestoreJob=viewModelScope.launch {
            try {
                val reports=withContext(Dispatchers.IO){mileageHistoryStore.load(owner,vin)}
                if(!current())return@launch
                val retained=_mileageExploreHistory.value.filter { it.plan.vin==vin }
                val merged=MileageHistoryCodec.merge(vin,retained,reports)
                val latest=merged.lastOrNull()
                if(latest==null) {
                    _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_empty)
                    return@launch
                }
                _mileageExploreHistory.value=merged
                _mileageCandidates.value=MileageAuditEngine.correlateHistory(merged.dropLast(1),latest)
                _mileageExploration.value=latest
                _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_restored,merged.size)
            } catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){
                if(current())_mileageExploreMessage.value=localizedContext.getString(
                    R.string.mileage_history_load_failed,error.javaClass.simpleName)
            }
        }
    
        }
    }

    fun selectMileageHistoryCapture(startedAtMs:Long,route:MileageAuditEngine.Route) {
        return with(host) {
        if(!requirePremiumLicense()||_mileageExploreBusy.value)return
        val vin=_vehicle.value.vin.trim().uppercase(java.util.Locale.ROOT)
        val history=_mileageExploreHistory.value.filter { it.plan.vin==vin }
        val report=history.singleOrNull { it.startedAtMs==startedAtMs&&it.plan.route==route }?:return
        mileageHistoryRestoreJob?.cancel()
        _mileageCandidates.value=MileageAuditEngine.correlateHistory(
            history.filter { it.startedAtMs<report.startedAtMs &&
                it.plan.vehicleContext==report.plan.vehicleContext },report)
        _mileageExploration.value=report
        _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_selected)
    
        }
    }

    fun exportMileageRouteInventory() {
        return with(host) {
        if(!requirePremiumLicense()||_mileageExploreBusy.value||_mileageAuditBusy.value)return
        val owner=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        val connection=connectionAttemptGeneration
        val selected=_vehicle.value
        val profile=currentSimulationProfile
        val vin=selected.vin.trim().uppercase(java.util.Locale.ROOT)
        if(!vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))||selected.modelYear!=2012){
            _mileageExploreMessage.value=localizedContext.getString(R.string.mileage_history_vin_required)
            return
        }
        val stamp=System.currentTimeMillis()
        val snapshot=mileageRouteInventory()
        fun current()=canResumeExport(generation,owner)&&hasPremiumLicense()&&
            profile==currentSimulationProfile&&connection==connectionAttemptGeneration&&selected==_vehicle.value&&
            !_mileageExploreBusy.value&&!_mileageAuditBusy.value
        viewModelScope.launch(Dispatchers.IO){
            try{
                check(current())
                val encoded=MileageAuditEngine.routeInventoryJson(vin,stamp,snapshot,
                    mileageVehicleContext(selected))
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_Mileage_Routes_$stamp.json","application/json",
                    category=CamaroDiagExportStorage.Category.REPORTS,beforePublish={check(current())}){
                    it.write(encoded.toByteArray(Charsets.UTF_8))
                }
                if(current())_mileageExploreMessage.value=path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){if(current())_mileageExploreMessage.value=error.javaClass.simpleName}
        }
    
        }
    }

    fun exportMileageExploration(jsonl:Boolean=false) {
        return with(host) {
        if(!requirePremiumLicense()||_mileageExploreBusy.value)return
        val report=_mileageExploration.value?:return
        val reports=(listOf(report)+_mileageExploreHistory.value.filter {
            it.plan.vin==report.plan.vin && it.plan.vehicleContext==report.plan.vehicleContext
        }).distinctBy { it.startedAtMs to it.plan.route }.sortedBy { it.startedAtMs }
        val owner=authenticatedAccountUid?:return
        val generation=accountSessionGeneration
        // Bind this export to the complete UI context captured with the
        // selected report. A same-VIN profile/connection replacement must
        // not let an in-flight export publish under a different context.
        val selectedVehicle=_vehicle.value
        val connection=connectionAttemptGeneration
        val profile=currentSimulationProfile
        val normalizedVin=selectedVehicle.vin.trim().uppercase(java.util.Locale.ROOT)
        fun current()=canResumeExport(generation,owner)&&hasPremiumLicense()&&
            selectedVehicle==_vehicle.value&&connection==connectionAttemptGeneration&&
            profile==currentSimulationProfile&&!_mileageExploreBusy.value&&!_mileageAuditBusy.value&&
            _mileageExploration.value===report&&normalizedVin==report.plan.vin
        viewModelScope.launch(Dispatchers.IO){
            try{
                check(current())
                val path=CamaroDiagExportStorage.write(getApplication<Application>(),
                    "CamaroDiag_DID_${report.startedAtMs}."+(if(jsonl)"jsonl"else "csv"),
                    if(jsonl)"application/x-ndjson"else "text/csv",
                    category=CamaroDiagExportStorage.Category.REPORTS,beforePublish={check(current())}){
                    val encoded=if(jsonl)MileageAuditEngine.explorationsJsonl(reports)
                        else MileageAuditEngine.explorationsCsv(reports)
                    it.write(encoded.toByteArray(Charsets.UTF_8))
                }
                if(current())_mileageExploreMessage.value=path
            }catch(cancelled:CancellationException){throw cancelled}
            catch(error:Exception){if(current())_mileageExploreMessage.value=error.javaClass.simpleName}
        }
    
        }
    }

    fun stopMileageAudit() {
        return with(host) {
        if (_mileageAuditBusy.value) mileageAuditJob?.cancel()
    
        }
    }

    fun runMileageAudit(): Boolean {
        return with(host) {
        if (!requirePremiumLicense()) {
            // A refused fresh audit must not leave the previous report on
            // screen as current. Verified history is retained independently.
            _mileageReport.value = null
            // The odometer page owns its error presentation. Do not leave it
            // empty when account rights are still loading or unavailable.
            _mileageAuditMessage.value = _connectionMessage.value
                ?.takeIf { it.isNotBlank() }
                ?: localizedContext.getString(R.string.license_required_for_feature)
            return false
        }
        if (fuelSnapshotJob?.isCompleted == false || calibrationIdentityJob?.isCompleted == false || gmlanIdentityJob?.isCompleted == false || memoryCaptureJob?.isCompleted == false || mileageAuditJob?.isCompleted == false ||
            enhancedUdsJob?.isCompleted == false || functionalTestJob?.isCompleted == false ||
            fullObdScanJob?.isCompleted==false || nativeFunctionalCleanup?.isCompleted == false ||
            connectionAttemptJob?.isCompleted == false || canMonitorJob?.isCompleted == false ||
            canRequestJob?.isCompleted == false || detachedCanMonitorJob?.isCompleted == false ||
            detachedCanRequestJob?.isCompleted == false ||
            _liveCanMonitorState.value.let { it.isDoIpActive || it.isCapturing || it.isSendingRequest }) {
            // No current result was acquired: keep only separately dated
            // verified history instead of displaying an old report as fresh.
            _mileageReport.value = null
            _mileageAuditMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return false
        }
        val generation=++mileageAuditGeneration
        val startedGeneration = accountSessionGeneration
        val connection = connectionAttemptGeneration
        val selectedVehicle = _vehicle.value
        val selectedVin = selectedVehicle.vin
        val startedProfile = currentSimulationProfile
        fun current() = generation==mileageAuditGeneration &&
            isCurrentAccountGeneration(startedGeneration) && hasPremiumLicense() &&
            startedProfile == currentSimulationProfile &&
            connection == connectionAttemptGeneration && selectedVehicle == _vehicle.value
        fun guard() {
            if (!current()) throw CancellationException("Mileage audit context changed")
        }
        mileageAuditJob=viewModelScope.launch {
            if (!current()) return@launch
            _mileageAuditBusy.value=true
            _mileageAuditMessage.value=null
            beginBusyOperation()
            _mileageReport.value = null
            val readings = mutableListOf<MileageSourceReading>()
            var auditVin: String? = null
            try {
                val unavailable = MileageAuditEngine.unavailableStandardReading(
                    obdManager.isSimulationActive, obdManager.isStandardObdReadAvailable(),
                    obdManager.isJ2534BridgeConnected())
                if (unavailable != null) {
                    readings += unavailable
                } else {
                    guard()
                    val observation = if (obdManager.isJ2534StandardObdAvailable()) {
                        val physical = obdManager.readJ2534OdometerObservation(::guard)
                        val km = physical.a6?.let { CamaroUdsProtocol.parseOdometerPidA6(it) }
                            ?.takeIf { physical.verifiedVin != null && physical.responder != null }
                        Obd2FeatureEngine.StandardOdometerObservation(
                            physical.a6, physical.d3, physical.verifiedVin, km,
                            if (km != null) setOfNotNull(physical.responder) else emptySet(),
                            physical.supportedPids, inventoryComplete = physical.inventoryComplete,
                            a6Status=when {
                                km!=null -> Obd2FeatureEngine.OdometerEvidenceStatus.VERIFIED
                                0xA6 !in physical.supportedPids -> if(physical.inventoryComplete)
                                    Obd2FeatureEngine.OdometerEvidenceStatus.NOT_ADVERTISED
                                    else Obd2FeatureEngine.OdometerEvidenceStatus.INVENTORY_INCOMPLETE
                                0xA6 in physical.invalidPidReplies -> Obd2FeatureEngine.OdometerEvidenceStatus.INCOMPLETE_RESPONSE
                                physical.verifiedVin==null -> Obd2FeatureEngine.OdometerEvidenceStatus.VIN_UNVERIFIED
                                else -> Obd2FeatureEngine.OdometerEvidenceStatus.NO_VALID_RESPONSE
                            },advertisedA6Responders=if(0xA6 in physical.supportedPids) setOfNotNull(physical.responder) else emptySet(),
                            firstUnresolvedPid=physical.firstUnresolvedPid,rawPidAttempts=physical.rawPidAttempts)
                    } else obdManager.withScopedObdCommandSession(::guard) { engine ->
                        engine.readStandardOdometerObservation(::guard)
                    }
                    guard()
                    auditVin = observation.verifiedVin
                    val vinMatchesSelection = MileageAuditEngine.standardVinStatus(selectedVin, auditVin) ==
                        MileageAuditEngine.StandardVinStatus.MATCHED
                    val a6Km = observation.a6Km
                    val responderText = observation.a6Responders.sorted().joinToString(", ")
                    // Keep the reason for an empty row distinct from a
                    // supported PID with a missing response or incomplete inventory.
                    fun pidDetail(pid: Int, raw: String?): String {
                        val attempts = observation.rawPidAttempts[pid].orEmpty()
                        if (attempts.size > 1) return attempts.mapIndexed { index, reply ->
                            "${index + 1}: $reply"
                        }.joinToString("\n")
                        return raw ?: attempts.singleOrNull() ?: when {
                            observation.notAdvertised(pid) -> "not advertised by ECU"
                            pid in observation.supportedPids -> "advertised PID without response"
                            else -> "PID inventory incomplete"
                        }
                    }
                    val evidenceReason=when {
                        a6Km!=null && !vinMatchesSelection ->
                            "The physically read VIN does not match the selected valid VIN." to
                            "Le VIN lu ne correspond pas au VIN valide du véhicule sélectionné."
                        else -> when(observation.a6Status) {
                            Obd2FeatureEngine.OdometerEvidenceStatus.VERIFIED ->
                                "ECU-reported value from VIN-corroborated, PID-advertising responder(s). Not an independent cross-module check." to
                                "Valeur déclarée par le ou les répondants ayant annoncé le PID et corroboré le VIN. Pas de comparaison intermodules indépendante."
                            Obd2FeatureEngine.OdometerEvidenceStatus.NOT_ADVERTISED ->
                                "The completed standard PID inventory does not advertise A6. No unadvertised PID was queried." to
                                "L’inventaire complet des PID standard n’annonce pas A6. Aucun PID non annoncé n’a été interrogé."
                            Obd2FeatureEngine.OdometerEvidenceStatus.INVENTORY_INCOMPLETE ->
                                "Incomplete PID inventory; A6 support could not be established." to
                                "Inventaire des PID incomplet ; prise en charge d’A6 non établie."
                            Obd2FeatureEngine.OdometerEvidenceStatus.VIN_UNVERIFIED ->
                                "The VIN could not be corroborated before and after the read." to
                                "Le VIN n’a pas pu être corroboré avant et après la lecture."
                            Obd2FeatureEngine.OdometerEvidenceStatus.OTHER_RESPONDER ->
                                "A6 was advertised by a different responder from the VIN-corroborated ECU." to
                                "A6 a été annoncé par un autre répondant que le calculateur ayant corroboré le VIN."
                            Obd2FeatureEngine.OdometerEvidenceStatus.INCOMPLETE_RESPONSE ->
                                "The A6 exchange was incomplete or contained unresolved responder evidence." to
                                "L’échange A6 est incomplet ou contient des réponses dont la provenance reste incertaine."
                            Obd2FeatureEngine.OdometerEvidenceStatus.CONFLICTING_VALUES ->
                                "Corroborated A6 replies contain conflicting mileage values." to
                                "Les réponses A6 corroborées contiennent des valeurs kilométriques contradictoires."
                            Obd2FeatureEngine.OdometerEvidenceStatus.NO_VALID_RESPONSE ->
                                "No valid A6 response could be decoded. Raw replies are retained." to
                                "Aucune réponse A6 valide n’a pu être décodée. Les réponses brutes sont conservées."
                        }
                    }
                    val advertising=observation.advertisedA6Responders.sorted().joinToString(", ")
                    val unresolved=observation.firstUnresolvedPid?.let { "%02X".format(java.util.Locale.ROOT,it) }
                    readings += MileageSourceReading(
                        "OBD_A6", "OBD odometer (PID A6)", "Odomètre OBD (PID A6)",
                        "Mode 01 PID A6 • ${pidDetail(0xA6, observation.a6)}" +
                            (if (responderText.isNotEmpty()) " • CAN $responderText" else "") +
                            (if (advertising.isNotEmpty()) " • A6 support CAN $advertising" else "") +
                            (unresolved?.let { " • PID $it ?" } ?: ""),
                        a6Km,
                        if (a6Km != null && vinMatchesSelection) ConfidenceLevel.MODERATE else ConfidenceLevel.UNAVAILABLE,
                        evidenceReason.first,evidenceReason.second
                    )
                    // A four-byte D3 response alone does not establish a GM
                    // lifetime odometer definition or its scaling for this VIN.
                    readings += MileageSourceReading(
                        "OBD_D3", "PID D3 (raw observation)", "PID D3 (observation brute)",
                        "Mode 01 PID D3 • ${pidDetail(0xD3, observation.d3)}", null, ConfidenceLevel.UNAVAILABLE,
                        "Raw response only; no verified vehicle-specific lifetime odometer definition and scale.",
                        "Réponse brute uniquement ; définition et échelle kilométriques constructeur non vérifiées pour ce véhicule."
                    )
                    // Explicitly report unavailable module sources instead of implying they were read.
                    readings += MileageSourceReading(
                        "BCM", "Body Control Module", "Calculateur habitacle (BCM)",
                        "Non lu : adressage/DID GM validé requis", null, ConfidenceLevel.UNAVAILABLE,
                        "BCM odometer data was not queried: no verified VIN-specific address/DID profile is installed.",
                        "Donnée BCM non interrogée : aucun profil VIN avec adresse/DID vérifié n'est installé."
                    )
                    readings += MileageSourceReading(
                        "IPC", "Instrument Panel Cluster", "Combiné d'instruments (IPC)",
                        "Non lu : adressage/DID GM validé requis", null, ConfidenceLevel.UNAVAILABLE,
                        "IPC odometer data was not queried: no verified VIN-specific address/DID profile is installed.",
                        "Donnée IPC non interrogée : aucun profil VIN avec adresse/DID vérifié n'est installé."
                    )
                }
                if (!current()) return@launch
                val evaluated=MileageAuditEngine.evaluate(auditVin.orEmpty(),readings)
                _mileageReport.value=evaluated
                if(!obdManager.isSimulationActive&&
                    MileageAuditEngine.standardVinStatus(selectedVin,evaluated.vin)==MileageAuditEngine.StandardVinStatus.MATCHED&&
                    evaluated.readings.any{it.moduleId=="OBD_A6"&&it.usableKmValue!=null})
                    _lastVerifiedMileageReport.value=evaluated
                auditVin?.let { vin ->
                    _observedStandardVin.value = vin
                    // A different Camaro VIN is a conflict too. Do not retain
                    // the earlier ECM Mode09 proof merely because the WMI/model fits.
                    if (!VehicleVinMatcher.admitsCamaroSpecificRead(selectedVin, vin)) {
                        _modules.value = emptyList()
                        _calibrationWorkspace.update { it.copy(ecuVinResponse = vin,
                            physicalEcmVinMode09Matched = false,
                            ecuIdentityFromSimulation = false,
                            vinComparison = VehicleVinMatcher.compare(selectedVin, vin),
                            vinModelYear = VehicleVinMatcher.modelYearFromVin(vin)) }
                    }
                }
                _connectionMessage.value = null
            } catch (cancelled: CancellationException) {
                // Keep the separately dated last verified observation, not
                // a stale report presented as the current audit.
                if(current()){
                    _mileageReport.value=null
                    _mileageAuditMessage.value=localizedContext.getString(R.string.mileage_attempt_cancelled)
                }
                throw cancelled
            } catch (error: Exception) {
                if (current()) {
                    reportConnectionLoss(error)
                    // Connection-loss cleanup invalidates this generation and clears
                    // evidence. Never publish an old report into that replacement context.
                    if (!current()) {
                        if (isCurrentAccountGeneration(startedGeneration) && selectedVehicle == _vehicle.value)
                            _mileageAuditMessage.value = localizedContext.getString(R.string.msg_mileage_audit_failed)
                        return@launch
                    }
                    if (readings.isEmpty()) readings += MileageSourceReading(
                        "AUDIT_FAILED", "Odometer read failed", "Lecture kilométrique en échec",
                        "No verified odometer observation", null, ConfidenceLevel.UNAVAILABLE,
                        "The diagnostic exchange failed before a mileage result could be established. Check the adapter and try again.",
                        "L'échange diagnostique a échoué avant l'établissement d'une valeur kilométrique. Vérifiez l'adaptateur puis relancez la lecture."
                    )
                    _mileageReport.value = MileageAuditEngine.evaluate(auditVin.orEmpty(), readings)
                    _mileageAuditMessage.value = localizedContext.getString(R.string.msg_mileage_audit_failed)
                    _connectionMessage.value = _mileageAuditMessage.value
                }
            } finally {
                if(generation==mileageAuditGeneration)_mileageAuditBusy.value=false
                endBusyOperation()
            }
        }
        return true
    
        }
    }
}
