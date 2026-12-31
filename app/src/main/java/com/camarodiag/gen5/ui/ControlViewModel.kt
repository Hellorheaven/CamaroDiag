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

/** Pilotage owns its body-probe entry points and eligibility checks. Shared diagnostic state remains with its owner. */
internal class ControlViewModel(private val host: MainViewModel) : ViewModel() {
    fun probePilotageBody(confirmedConnection: Long, confirmedVehicle: VehicleProfile): String? {
        return with(this@ControlViewModel.host) {
        if (!requirePremiumLicense()) {
            _mileageExploreMessage.value = _connectionMessage.value.orEmpty().ifBlank {
                localizedContext.getString(R.string.license_required_for_feature)
            }
            return _mileageExploreMessage.value
        }
        if (confirmedConnection != connectionAttemptGeneration || confirmedVehicle != _vehicle.value ||
            confirmedVehicle.modelYear != 2012 ||
            !VehicleVinMatcher.isCamaroCandidate(confirmedVehicle.vin) ||
            VehicleVinMatcher.modelYearFromVin(confirmedVehicle.vin) != 2012) {
            _mileageExploreMessage.value = localizedContext.getString(R.string.control_body_profile_mismatch)
            return _mileageExploreMessage.value
        }
        if (functionalCampaignBlocked()) {
            _mileageExploreMessage.value = localizedContext.getString(R.string.can_sniffer_busy)
            return _mileageExploreMessage.value
        }
        if (mileageRouteAvailability(MileageAuditEngine.Route.BCM) != MileageAuditEngine.RouteAvailability.AVAILABLE) {
            _mileageExploreMessage.value = localizedContext.getString(R.string.control_body_route_unavailable)
            return _mileageExploreMessage.value
        }
        return runMileageExploration(MileageAuditEngine.Route.BCM,"","","","100",true,false,true)
    
        }
    }

    fun stopPilotageBodyProbe(confirmedConnection:Long,confirmedVehicle:VehicleProfile) {
        return with(this@ControlViewModel.host) {
        if(confirmedConnection!=connectionAttemptGeneration||confirmedVehicle!=_vehicle.value||
            !_mileageExploreBusy.value)return
        val plan=_mileageExploration.value?.plan?:return
        if(!plan.identityOnly||plan.route!=MileageAuditEngine.Route.BCM||
            plan.vin!=confirmedVehicle.vin.trim().uppercase(java.util.Locale.ROOT))return
        stopMileageExploration()
    
        }
    }

    fun canRunPilotageEvap(): Boolean = with(this@ControlViewModel.host) { authenticatedAccountUid?.let(::confirmFunctionalTestOwner) == true &&
            obdManager.isElmEvapCandidate && !_isBusy.value && !_isObdScanning.value &&
            functionalTestJob?.isCompleted != false && nativeFunctionalCleanup?.isCompleted != false &&
            fullObdScanJob?.isCompleted != false && mileageAuditJob?.isCompleted != false &&
            enhancedUdsJob?.isCompleted != false && fuelSnapshotJob?.isCompleted != false && calibrationIdentityJob?.isCompleted != false && gmlanIdentityJob?.isCompleted != false && memoryCaptureJob?.isCompleted != false &&
            connectionAttemptJob?.isCompleted != false &&
            canMonitorJob?.isCompleted != false && canRequestJob?.isCompleted != false &&
            detachedCanMonitorJob?.isCompleted != false && detachedCanRequestJob?.isCompleted != false &&
            !_liveCanMonitorState.value.isCapturing && !_liveCanMonitorState.value.isSendingRequest &&
            !_liveCanMonitorState.value.isDoIpActive &&
            !obdManager.isSimulationActive && !obdManager.isDemoMode }
}
