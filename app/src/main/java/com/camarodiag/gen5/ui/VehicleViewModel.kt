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

/** Owns the selected vehicle and local garage. */
internal class VehicleViewModel(private val host: MainViewModel) : ViewModel() {
    internal val mutableVehicle by lazy { MutableStateFlow(loadVehicleProfile()) }
    val vehicle by lazy { mutableVehicle.asStateFlow() }
    internal val mutableSavedVehicles by lazy { MutableStateFlow(loadSavedVehicleProfiles()) }
    val savedVehicles by lazy { mutableSavedVehicles.asStateFlow() }
    internal val mutableSelectedId by lazy { MutableStateFlow(selectedVehiclePreference()) }
    val selectedId by lazy { mutableSelectedId.asStateFlow() }
    internal val mutableLegacyImportAvailable by lazy { MutableStateFlow(canImportLegacyVehicles()) }
    val legacyImportAvailable by lazy { mutableLegacyImportAvailable.asStateFlow() }
    internal var legacyImportInProgress = false

    internal fun accountVehiclePreferences(
        ownerUid: String? = host.authenticatedAccountUid
    ): android.content.SharedPreferences = with(host) { getApplication<Application>().getSharedPreferences(
            AccountStorageKeys.garageName(ownerUid),
            Context.MODE_PRIVATE
        ) }

    internal fun selectedVehiclePreference(): String? = with(host) { accountVehiclePreferences().getString("selected_vehicle_id", null) }

    internal fun canImportLegacyVehicles(): Boolean {
        return with(host) {
        if (authenticatedAccountUid == null) return false
        if (settingsPreferences.contains("legacy_vehicles_claimed_uid")) return false
        return loadSavedVehicleProfiles(
            settingsPreferences.getString("saved_vehicle_profiles", "[]").orEmpty()
        ).isNotEmpty() ||
            settingsPreferences.contains("vehicle_vin") ||
            settingsPreferences.contains("vehicle_year")
    
        }
    }

    internal fun refreshLegacyImportAvailability() {
        return with(host) {
        val uid = authenticatedAccountUid ?: return
        viewModelScope.launch {
            val hasHistory = runCatching { sessionDao.countUnassignedSessions() > 0 }.getOrDefault(false)
            if (authenticatedAccountUid == uid &&
                !settingsPreferences.contains("legacy_vehicles_claimed_uid")
            ) {
                _legacyVehicleImportAvailable.value = canImportLegacyVehicles() || hasHistory
            }
        }
    
        }
    }

    fun importLegacyVehicles() {
        return with(host) {
        val uid = authenticatedAccountUid ?: return
        val importGeneration = accountSessionGeneration
        if (legacyImportInProgress || settingsPreferences.contains("legacy_vehicles_claimed_uid")) return
        legacyImportInProgress = true
        _legacyVehicleImportAvailable.value = false
        val legacy = loadSavedVehicleProfiles(
            settingsPreferences.getString("saved_vehicle_profiles", "[]").orEmpty()
        )
        viewModelScope.launch {
            try {
                val historyCount = sessionDao.countUnassignedSessions()
                // A sign-out or account switch while Room is loading must not
                // assign unclaimed legacy data to a stale identity.
                if (authenticatedAccountUid != uid ||
                    accountSessionGeneration != importGeneration
                ) return@launch
                val hasLegacyCurrentVehicle = settingsPreferences.contains("vehicle_vin") ||
                    settingsPreferences.contains("vehicle_year")
                if (legacy.isEmpty() && historyCount == 0 && !hasLegacyCurrentVehicle) return@launch
                // Keep retries idempotent: a partial import must never create
                // duplicate vehicles when Room or settings persistence fails.
                val existing = loadSavedVehicleProfiles(
                    accountVehiclePreferences(uid).getString("saved_vehicle_profiles", "[]").orEmpty()
                )
                val ids = existing.mapTo(mutableSetOf()) { it.id }
                val imported = legacy.filter { profile -> ids.add(profile.id) }
                val oldCurrent = if (hasLegacyCurrentVehicle) {
                    loadVehicleProfile(settingsPreferences)
                } else null
                val missingCurrent = oldCurrent?.takeUnless { vehicle ->
                    val stableId = UUID.nameUUIDFromBytes(
                        "legacy-current:$uid:${vehicle.modelYear}:${vehicle.engine}:${vehicle.transmission}:${vehicle.market}:${vehicle.vin}".toByteArray(Charsets.UTF_8)
                    ).toString()
                    (existing + imported).any { it.id == stableId ||
                        (vehicle.vin.isNotBlank() && it.vehicle.vin.equals(vehicle.vin, ignoreCase = true)) }
                }
                val currentProfile = missingCurrent?.let { vehicle ->
                    SavedVehicleProfile(
                        id = UUID.nameUUIDFromBytes(
                            "legacy-current:$uid:${vehicle.modelYear}:${vehicle.engine}:${vehicle.transmission}:${vehicle.market}:${vehicle.vin}".toByteArray(Charsets.UTF_8)
                        ).toString(),
                        name = localizedContext.getString(R.string.saved_vehicle_legacy_default_name),
                        vehicle = vehicle,
                        requiresReview = true
                    )
                }
                val merged = existing + imported + listOfNotNull(currentProfile)
                if (!persistSavedVehicleProfiles(merged, ownerUid = uid, durable = true)) {
                    throw IllegalStateException("Unable to persist imported garage")
                }
                // Claim the historical Room rows only after the destination garage
                // is persisted; a failure remains retryable without duplicates.
                // Do not claim history if the account changed during preparation.
                if (authenticatedAccountUid != uid ||
                    accountSessionGeneration != importGeneration
                ) return@launch
                sessionDao.claimUnassignedSessions(uid)
                settingsPreferences.edit(commit = true) { putString("legacy_vehicles_claimed_uid", uid) }
                if (authenticatedAccountUid == uid) {
                    _savedVehicles.value = merged
                    _legacyVehicleImportAvailable.value = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _connectionMessage.value =
                    localizedContext.getString(R.string.msg_session_save_failed)
            } finally {
                legacyImportInProgress = false
                if (authenticatedAccountUid == uid &&
                    !settingsPreferences.contains("legacy_vehicles_claimed_uid")
                ) {
                    refreshLegacyImportAvailability()
                }
            }
        }
    
        }
    }

    internal fun loadVehicleProfile(
        settingsPreferences: android.content.SharedPreferences = accountVehiclePreferences()
    ): VehicleProfile {
        return with(host) {
        val year = settingsPreferences.getInt("vehicle_year", 2012).coerceIn(2010, 2024)
        val savedEngine = runCatching {
            CamaroEngine.valueOf(settingsPreferences.getString("vehicle_engine", CamaroEngine.LFX.name)!!)
        }.getOrDefault(CamaroEngine.LFX)
        val engine = if (year in savedEngine.years) savedEngine else CamaroEngine.entries.first { year in it.years }
        val transmission = runCatching {
            TransmissionType.valueOf(settingsPreferences.getString("vehicle_transmission", TransmissionType.MANUAL.name)!!)
        }.getOrDefault(TransmissionType.MANUAL)
        val market = runCatching {
            MarketRegion.valueOf(settingsPreferences.getString("vehicle_market", MarketRegion.EU_ECE.name)!!)
        }.getOrDefault(MarketRegion.EU_ECE)
        val vin = settingsPreferences.getString("vehicle_vin", "").orEmpty()
            .uppercase().filter { it.isLetterOrDigit() }.take(17)
        return VehicleProfile(year, engine, transmission, market, vin)
    
        }
    }

    internal fun persistVehicleProfile(profile: VehicleProfile) {
        return with(host) {
        accountVehiclePreferences().edit {
            putInt("vehicle_year", profile.modelYear)
            putString("vehicle_engine", profile.engine.name)
            putString("vehicle_transmission", profile.transmission.name)
            putString("vehicle_market", profile.market.name)
            putString("vehicle_vin", profile.vin)
        }
    
        }
    }

    internal fun loadSavedVehicleProfiles(
        source: String = accountVehiclePreferences().getString("saved_vehicle_profiles", "[]").orEmpty()
    ): List<SavedVehicleProfile> = with(host) { runCatching {
        val array = JSONArray(source)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = item.optString("name").takeIf { it.isNotBlank() } ?: continue
                val year = item.optInt("year", 2012).coerceIn(2010, 2024)
                val storedEngine = runCatching {
                    CamaroEngine.valueOf(item.optString("engine", CamaroEngine.LFX.name))
                }.getOrDefault(CamaroEngine.LFX)
                val engine = if (year in storedEngine.years) storedEngine
                    else CamaroEngine.entries.first { year in it.years }
                val transmission = runCatching {
                    TransmissionType.valueOf(item.optString("transmission", TransmissionType.MANUAL.name))
                }.getOrDefault(TransmissionType.MANUAL)
                val market = runCatching {
                    MarketRegion.valueOf(item.optString("market", MarketRegion.EU_ECE.name))
                }.getOrDefault(MarketRegion.EU_ECE)
                val vin = item.optString("vin").uppercase().filter { it.isLetterOrDigit() }.take(17)
                add(
                    SavedVehicleProfile(
                        id = id,
                        name = name,
                        vehicle = VehicleProfile(year, engine, transmission, market, vin),
                        requiresReview = item.optBoolean("requiresReview", false)
                    )
                )
            }
        }
    }.getOrDefault(emptyList()) }

    internal fun persistSavedVehicleProfiles(
        profiles: List<SavedVehicleProfile>,
        ownerUid: String? = host.authenticatedAccountUid,
        durable: Boolean = false
    ): Boolean {
        return with(host) {
        val array = JSONArray()
        profiles.forEach { saved ->
            array.put(
                JSONObject().apply {
                    put("id", saved.id)
                    put("name", saved.name)
                    put("year", saved.vehicle.modelYear)
                    put("engine", saved.vehicle.engine.name)
                    put("transmission", saved.vehicle.transmission.name)
                    put("market", saved.vehicle.market.name)
                    put("vin", saved.vehicle.vin)
                    put("requiresReview", saved.requiresReview)
                }
            )
        }
        if (durable) {
            accountVehiclePreferences(ownerUid).edit(commit = true) {
                putString("saved_vehicle_profiles", array.toString())
            }
        } else {
            accountVehiclePreferences(ownerUid).edit {
                putString("saved_vehicle_profiles", array.toString())
            }
        }
        return true
    
        }
    }

    fun saveCurrentVehicle(name: String) {
        return with(host) {
        val cleanName = name.trim().take(60)
        if (cleanName.isBlank()) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_profile_name_required)
            return
        }
        val current = _vehicle.value
        val existingId = _selectedSavedVehicleId.value
            ?.takeIf { id -> _savedVehicles.value.any { it.id == id } }
            ?: current.vin.takeIf { it.isNotBlank() }?.let { vin ->
                _savedVehicles.value.firstOrNull { it.vehicle.vin.equals(vin, ignoreCase = true) }?.id
            }
        val profile = SavedVehicleProfile(
            id = existingId ?: UUID.randomUUID().toString(),
            name = cleanName,
            vehicle = current,
            requiresReview = false
        )
        val updated = if (_savedVehicles.value.any { it.id == profile.id }) {
            _savedVehicles.value.map { if (it.id == profile.id) profile else it }
        } else {
            _savedVehicles.value + profile
        }
        _savedVehicles.value = updated
        persistSavedVehicleProfiles(updated)
        _selectedSavedVehicleId.value = profile.id
        accountVehiclePreferences().edit { putString("selected_vehicle_id", profile.id) }
        _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_profile_saved)
    
        }
    }

    fun selectSavedVehicle(id: String) {
        return with(host) {
        val saved = _savedVehicles.value.firstOrNull { it.id == id } ?: return
        updateVehicle(
            year = saved.vehicle.modelYear,
            engine = saved.vehicle.engine,
            transmission = saved.vehicle.transmission,
            market = saved.vehicle.market
        )
        updateVin(saved.vehicle.vin)
        _selectedSavedVehicleId.value = saved.id
        accountVehiclePreferences().edit { putString("selected_vehicle_id", saved.id) }
        _connectionMessage.value = if (saved.requiresReview) {
            localizedContext.getString(R.string.msg_vehicle_profile_review_required)
        } else {
            localizedContext.getString(R.string.msg_vehicle_profile_loaded, saved.name)
        }
    
        }
    }

    fun deleteSavedVehicle(id: String) {
        return with(host) {
        val updated = _savedVehicles.value.filterNot { it.id == id }
        if (updated.size == _savedVehicles.value.size) return
        _savedVehicles.value = updated
        persistSavedVehicleProfiles(updated)
        if (_selectedSavedVehicleId.value == id) {
            _selectedSavedVehicleId.value = null
            accountVehiclePreferences().edit { remove("selected_vehicle_id") }
        }
    
        }
    }

    fun syncVehicleVinFromEcu(ecuVin: String) {
        return with(host) {
        val normalizedVin = VehicleVinMatcher.normalize(ecuVin)
        if (normalizedVin == null) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_ecu_vin_invalid)
            return
        }
        if (!VehicleVinMatcher.isCamaroCandidate(normalizedVin)) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_non_camaro_vin)
            return
        }
        val selectedId = _selectedSavedVehicleId.value
        updateVin(normalizedVin)
        if (selectedId != null) {
            val updated = _savedVehicles.value.map { saved ->
                if (saved.id == selectedId) saved.copy(vehicle = _vehicle.value) else saved
            }
            _savedVehicles.value = updated
            persistSavedVehicleProfiles(updated)
            _selectedSavedVehicleId.value = selectedId
            accountVehiclePreferences().edit { putString("selected_vehicle_id", selectedId) }
        }
    
        }
    }

    fun createVehicleFromEcuVin(ecuVin: String) {
        return with(host) {
        val normalizedVin = VehicleVinMatcher.normalize(ecuVin)
        if (normalizedVin == null) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_ecu_vin_invalid)
            return
        }
        if (!VehicleVinMatcher.isCamaroCandidate(normalizedVin)) {
            _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_non_camaro_vin)
            return
        }
        val vehicleFromEcu = _vehicle.value.copy(vin = normalizedVin)
        val suffix = normalizedVin.takeLast(6)
        val saved = SavedVehicleProfile(
            id = UUID.randomUUID().toString(),
            name = localizedContext.getString(R.string.saved_vehicle_ecu_default_name, suffix),
            vehicle = vehicleFromEcu,
            requiresReview = true
        )
        val updated = _savedVehicles.value + saved
        _savedVehicles.value = updated
        persistSavedVehicleProfiles(updated)
        updateVin(normalizedVin)
        _selectedSavedVehicleId.value = saved.id
        accountVehiclePreferences().edit { putString("selected_vehicle_id", saved.id) }
        _connectionMessage.value = localizedContext.getString(R.string.msg_vehicle_profile_review_required)
    
        }
    }

    internal fun markSavedVehicleSelectionDirty() {
        return with(host) {
        if (_selectedSavedVehicleId.value == null) return
        _selectedSavedVehicleId.value = null
        accountVehiclePreferences().edit { remove("selected_vehicle_id") }
    
        }
    }

    fun updateVehicle(
        year: Int = host._vehicle.value.modelYear,
        engine: CamaroEngine = host._vehicle.value.engine,
        transmission: TransmissionType = host._vehicle.value.transmission,
        market: MarketRegion = host._vehicle.value.market
    ) {
        return with(host) {
        val compatibleEngines = CamaroEngine.entries.filter { year in it.years }
        val safeEngine = if (engine in compatibleEngines) engine else compatibleEngines.first()
        val updated = _vehicle.value.copy(
            modelYear = year,
            engine = safeEngine,
            transmission = transmission,
            market = market
        )
        if (updated == _vehicle.value) return
        markSavedVehicleSelectionDirty()
        _vehicle.value = updated
        persistVehicleProfile(updated)
        invalidateLiveRecordingForVehicleChange()
        clearVehicleEvidence()
        refreshTopologyAndDefaults()
        refreshObdbSignalYear()
        refreshNativeSignalYear()
    
        }
    }

    fun updateVin(vin: String) {
        return with(host) {
        val normalizedVin = vin.uppercase().filter { it.isLetterOrDigit() }.take(17)
        if (normalizedVin == _vehicle.value.vin) return
        markSavedVehicleSelectionDirty()
        _vehicle.value = _vehicle.value.copy(vin = normalizedVin)
        accountVehiclePreferences().edit { putString("vehicle_vin", normalizedVin) }
        invalidateLiveRecordingForVehicleChange()
        clearVehicleEvidence()
    
        }
    }
}
