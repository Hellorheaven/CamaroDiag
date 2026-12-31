package com.camarodiag.gen5.ui

import com.camarodiag.gen5.knowledge.*
import com.camarodiag.gen5.auth.LicenseLevel
import com.camarodiag.gen5.auth.LicenseRolloutConfig

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.core.content.edit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.camarodiag.gen5.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.camarodiag.gen5.domain.model.*
import com.camarodiag.gen5.mileageaudit.MileageAuditEngine
import com.camarodiag.gen5.control.VehicleControlCatalog
import com.camarodiag.gen5.control.ControlAvailability
import com.camarodiag.gen5.control.RemoteStartSafetyGate
import com.camarodiag.gen5.control.RemoteStartConditions
import com.camarodiag.gen5.control.VehicleGear
import com.camarodiag.gen5.control.VehicleSignal
import com.camarodiag.gen5.control.VehicleControlId
import com.camarodiag.gen5.control.VehicleControlGroup
import com.camarodiag.gen5.control.VehicleControlTarget
import com.camarodiag.gen5.data.obd.VxdiagProfiles
import com.camarodiag.gen5.data.obd.CanConsoleCapabilityPolicy
import com.camarodiag.gen5.data.obd.CanConsoleDisplayFilter
import com.camarodiag.gen5.data.obd.CanConsoleExportPolicy
import com.camarodiag.gen5.data.obd.ObservedCanId
import com.camarodiag.gen5.data.obd.ParsedCanConsoleRecord
import com.camarodiag.gen5.data.obd.CanTraceFilter
import com.camarodiag.gen5.data.obd.RawCanFrameParser
import com.camarodiag.gen5.data.obd.SafeRawCanTransmitPolicy
import com.camarodiag.gen5.data.obd.EcuWriteConsentFlow
import com.camarodiag.gen5.data.obd.CanTraceDirection
import com.camarodiag.gen5.data.obd.filterCanTrace
import com.camarodiag.gen5.data.obd.UdsNegativeResponse
import com.camarodiag.gen5.data.obd.J2534LiveMemoryBackup
import com.camarodiag.gen5.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@Composable
private fun canTracePidDisplayName(pid: Int, fallback: String): String = when (pid) {
    0x1F -> stringResource(R.string.can_trace_pid_1f)
    0x21 -> stringResource(R.string.can_trace_pid_21)
    0x2F -> stringResource(R.string.can_trace_pid_2f)
    0x31 -> stringResource(R.string.can_trace_pid_31)
    0x33 -> stringResource(R.string.can_trace_pid_33)
    0x3C -> stringResource(R.string.can_trace_pid_3c)
    0x3D -> stringResource(R.string.can_trace_pid_3d)
    0x3E -> stringResource(R.string.can_trace_pid_3e)
    0x3F -> stringResource(R.string.can_trace_pid_3f)
    0x47 -> stringResource(R.string.can_trace_pid_47)
    0x48 -> stringResource(R.string.can_trace_pid_48)
    0x49 -> stringResource(R.string.can_trace_pid_49)
    0x4A -> stringResource(R.string.can_trace_pid_4a)
    0x4B -> stringResource(R.string.can_trace_pid_4b)
    0x4D -> stringResource(R.string.can_trace_pid_4d)
    0x4E -> stringResource(R.string.can_trace_pid_4e)
    0x5A -> stringResource(R.string.can_trace_pid_5a)
    0x5C -> stringResource(R.string.can_trace_pid_5c)
    0x5D -> stringResource(R.string.can_trace_pid_5d)
    0x5E -> stringResource(R.string.can_trace_pid_5e)
    0x61 -> stringResource(R.string.can_trace_pid_61)
    0x62 -> stringResource(R.string.can_trace_pid_62)
    0x63 -> stringResource(R.string.can_trace_pid_63)
    else -> fallback
}

enum class DiagTab(val labelEn: String, val labelFr: String, val labelResourceId: Int) {
    SETUP("Vehicle", "Véhicule", R.string.tab_vehicle),
    ADAPTER("Adapter", "Interface", R.string.tab_connect),
    MODULES("Modules", "Modules", R.string.tab_modules),
    LIVE("Live", "Direct", R.string.tab_live),
    CAN_SNIFFER("CAN / OBD Console", "Console CAN / OBD", R.string.tab_can_sniffer),
    DTCS("DTCs", "Défauts", R.string.tab_dtcs),
    MILEAGE("Mileage", "Odomètre", R.string.tab_mileage),
    CALIBRATION("ECU / Maps", "ECU / Cartographie", R.string.tab_calibration),
    FLEXFUEL("FlexFuel", "FlexFuel", R.string.tab_flexfuel),
    OBD_SCAN("Full OBD Scan", "Scan OBD complet", R.string.tab_obd_scan),
    FUNCTIONAL_TESTS("Functional Tests", "Tests fonctionnels", R.string.tab_functional_tests),
    FIREBASE_TESTS("Firebase tests", "Tests Firebase", R.string.tab_firebase_tests),
    OBD_SIMULATOR("OBD Simulator", "Simulateur OBD", R.string.tab_obd_simulator),
    DEBUG_DOWNLOADS("Debug Builds", "Versions Debug", R.string.tab_debug_builds),
    LICENSE("License", "Licence", R.string.tab_license),
    UPDATES("Updates", "Mises à jour", R.string.tab_updates),
    GUIDE("Guide", "Guide", R.string.tab_guide),
    CONTROL("Controls", "Pilotage", R.string.tab_controls),
    ABOUT("About", "À propos", R.string.about_title),
    SETTINGS("Settings", "Réglages", R.string.tab_settings)
}

/** Documentary context only: never grants access to a protected screen or operation. */
internal fun screenHelpResource(tab:DiagTab,ownerAllowed:Boolean):Int? = when(tab){
    DiagTab.SETUP -> R.string.guide_vehicle_step_body
    DiagTab.ADAPTER -> R.string.guide_connect_step_body
    DiagTab.MODULES -> R.string.guide_modules_body
    DiagTab.LIVE -> R.string.guide_live_body
    DiagTab.CAN_SNIFFER -> R.string.guide_can_body
    DiagTab.DTCS -> R.string.guide_codes_body
    DiagTab.MILEAGE -> R.string.guide_mileage_body
    DiagTab.CALIBRATION -> R.string.guide_maps_body
    DiagTab.FLEXFUEL -> R.string.flexfuel_knowledge_notice
    DiagTab.OBD_SCAN -> R.string.guide_scan_step_body
    DiagTab.FUNCTIONAL_TESTS -> if(ownerAllowed)R.string.guide_tests_body else null
    DiagTab.CONTROL -> R.string.control_gm_body_notice
    DiagTab.UPDATES -> R.string.guide_updates_body
    DiagTab.ABOUT -> R.string.guide_about_body
    else -> null
}

/** Navigation grouped by task rather than the order in which features were added. */
internal data class ActionMenuSection(val titleRes: Int, val tabs: List<DiagTab>)

internal fun actionMenuSections(ownerTestsAllowed: Boolean, licenseEnabled: Boolean): List<ActionMenuSection> =
    listOf(
        ActionMenuSection(R.string.menu_group_diagnostic,
            listOf(DiagTab.OBD_SCAN, DiagTab.MODULES, DiagTab.MILEAGE)),
        ActionMenuSection(R.string.menu_group_tools,
            listOf(DiagTab.CAN_SNIFFER, DiagTab.CALIBRATION, DiagTab.FLEXFUEL, DiagTab.CONTROL)),
        ActionMenuSection(R.string.menu_group_owner,
            if (ownerTestsAllowed) listOf(DiagTab.FUNCTIONAL_TESTS, DiagTab.FIREBASE_TESTS, DiagTab.OBD_SIMULATOR) else emptyList()),
        ActionMenuSection(R.string.menu_group_information,
            listOf(DiagTab.GUIDE, DiagTab.UPDATES) +
                (if (licenseEnabled) listOf(DiagTab.LICENSE) else emptyList()) +
                listOf(DiagTab.ABOUT))
    ).filter { it.tabs.isNotEmpty() }


@Composable
internal fun localizedGenerationName(generation: CamaroGeneration): String =
    stringResource(R.string.vehicle_generation_label, if (generation == CamaroGeneration.GEN5) 5 else 6)

@Composable
private fun localizedEngineName(engine: CamaroEngine): String = when (engine) {
    CamaroEngine.LLT -> stringResource(R.string.engine_llt)
    CamaroEngine.LFX -> stringResource(R.string.engine_lfx)
    CamaroEngine.LS3 -> stringResource(R.string.engine_ls3)
    CamaroEngine.L99 -> stringResource(R.string.engine_l99)
    CamaroEngine.LSA -> stringResource(R.string.engine_lsa)
    CamaroEngine.LS7 -> stringResource(R.string.engine_ls7)
    CamaroEngine.LTG -> stringResource(R.string.engine_ltg)
    CamaroEngine.LGX -> stringResource(R.string.engine_lgx)
    CamaroEngine.LT1 -> stringResource(R.string.engine_lt1)
    CamaroEngine.LT4 -> stringResource(R.string.engine_lt4)
}

@Composable
private fun localizedTransmissionName(transmission: TransmissionType): String = when (transmission) {
    TransmissionType.MANUAL -> stringResource(R.string.transmission_manual)
    TransmissionType.AUTOMATIC -> stringResource(R.string.transmission_automatic)
}

@Composable
private fun localizedMarketName(market: MarketRegion): String = when (market) {
    MarketRegion.US_CA -> stringResource(R.string.market_us_ca)
    MarketRegion.EU_ECE -> stringResource(R.string.market_eu_ece)
}

@Composable
private fun localizedAdapterTierName(tier: AdapterTier): String = when (tier) {
    AdapterTier.PRO_STN -> stringResource(R.string.adapter_tier_pro_stn)
    AdapterTier.GENUINE_ELM -> stringResource(R.string.adapter_tier_genuine_elm)
    AdapterTier.CLONE_ELM -> stringResource(R.string.adapter_tier_clone_elm)
    AdapterTier.DISCONNECTED -> stringResource(R.string.adapter_tier_disconnected)
}

@Composable
private fun localizedBusName(bus: CanBusType): String = when (bus) {
    CanBusType.HS_CAN -> stringResource(R.string.module_bus_hscan)
    CanBusType.SW_CAN -> stringResource(R.string.module_bus_swcan)
    CanBusType.UNKNOWN -> stringResource(R.string.module_bus_unknown)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CamaroDiagApp(
    viewModel: MainViewModel, systemLocale: Locale, onOpenAccount: () -> Unit,
    licenseLevel: LicenseLevel,
    onRefreshLicense: () -> Unit,
    simulationProfile: com.camarodiag.gen5.auth.AccountSimulationProfile =
        com.camarodiag.gen5.auth.AccountSimulationProfile.REAL,
    licenseConfirmed: Boolean? = true
) {
    val simulationActive = simulationProfile != com.camarodiag.gen5.auth.AccountSimulationProfile.REAL
    val restrictionsEnabled = com.camarodiag.gen5.auth.AccountSimulationPolicy.restrictionsEnabled(
        simulationProfile, LicenseRolloutConfig.ENABLED)
    val ownerTestsAllowed = !simulationActive && licenseLevel == LicenseLevel.OWNER
    val premiumAllowed = !restrictionsEnabled || licenseLevel != LicenseLevel.FREE
    val premiumTabs = remember {
        setOf(
            DiagTab.MODULES, DiagTab.CAN_SNIFFER, DiagTab.MILEAGE,
            DiagTab.CALIBRATION, DiagTab.FLEXFUEL, DiagTab.OBD_SCAN, DiagTab.CONTROL
        )
    }
    val lang by viewModel.language.collectAsState()
    val followSystemLanguage by viewModel.followSystemLanguage.collectAsState()
    val units by viewModel.unitSystem.collectAsState()
    val vehicle by viewModel.vehicle.collectAsState()
    val savedVehicles by viewModel.savedVehicles.collectAsState()
    val accountUid by viewModel.activeAccountUid.collectAsState()
    val dtcDetailsAllowed = com.camarodiag.gen5.auth.DtcDetailAccessPolicy.permits(
        licenseLevel, licenseConfirmed, accountUid, simulationActive
    )
    val privateKnowledge = if (ownerTestsAllowed && licenseConfirmed == true && !accountUid.isNullOrBlank()) {
        key(accountUid) { rememberPrivateKnowledge(accountUid.orEmpty()) }
    } else null
    val legacyVehicleImportAvailable by viewModel.legacyVehicleImportAvailable.collectAsState()
    val selectedSavedVehicleId by viewModel.selectedSavedVehicleId.collectAsState()
    val adapter by viewModel.adapter.collectAsState()
    val connectionGeneration by viewModel.connectionGeneration.collectAsState()
    val lastConnectionProfile by viewModel.lastConnectionProfile.collectAsState()
    val pairedDevices by viewModel.pairedDevices.collectAsState()
    val usbDevices by viewModel.usbDevices.collectAsState()
    val connError by viewModel.connectionMessage.collectAsState()
    val connectionLossMessage by viewModel.connectionLossMessage.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val modules by viewModel.modules.collectAsState()
    val dtcs by viewModel.dtcs.collectAsState()
    val livePids by viewModel.livePids.collectAsState()
    val detectedLiveSensors by viewModel.detectedLiveSensors.collectAsState()
    val dtcScanNotice by viewModel.dtcScanNotice.collectAsState()
    val isStreaming by viewModel.isStreamingLive.collectAsState()
    val liveRecording by viewModel.liveRecordingState.collectAsState()
    val liveTelemetryMessage by viewModel.liveTelemetryMessage.collectAsState()
    val mileageReport by viewModel.mileageReport.collectAsState()
    val lastVerifiedMileageReport by viewModel.lastVerifiedMileageReport.collectAsState()
    val mileageAuditBusy by viewModel.mileageAuditBusy.collectAsState()
    val mileageAuditMessage by viewModel.mileageAuditMessage.collectAsState()
    val mileageExploration by viewModel.mileageExploration.collectAsState()
    val mileageHistory by viewModel.mileageExploreHistory.collectAsState()
    val mileageExploreBusy by viewModel.mileageExploreBusy.collectAsState()
    val mileageExploreMessage by viewModel.mileageExploreMessage.collectAsState()
    val mileageCandidates by viewModel.mileageCandidates.collectAsState()
    val observedStandardVin by viewModel.observedStandardVin.collectAsState()
    val observedObdResponders by viewModel.observedObdResponders.collectAsState()
    val savedSessions by viewModel.savedSessions.collectAsState()
    val calibrationWorkspace by viewModel.calibrationWorkspace.collectAsState()
    val liveCanMonitorState by viewModel.liveCanMonitorState.collectAsState()
    val diagnosticAdmissionRevision by viewModel.diagnosticAdmissionRevision.collectAsState()
    val stopBlockingConsole: (() -> Unit)? = if(liveCanMonitorState.isDoIpActive ||
        liveCanMonitorState.isCapturing && liveCanMonitorState.capturePhase!=CanCapturePhase.RESTORING) {
        val expectedGeneration=liveCanMonitorState.consoleContextGeneration
        ({ viewModel.stopConsoleFromOtherScreen(expectedGeneration) })
    } else null
    val diagnosticAdmissionBlocked = remember(diagnosticAdmissionRevision,liveCanMonitorState.isCapturing,
        liveCanMonitorState.isSendingRequest,liveCanMonitorState.isDoIpActive) {
        viewModel.diagnosticAdmissionBlocked()
    }
    val obdScanReport by viewModel.obdScanReport.collectAsState()
    // Keep an explicitly selected physical baseline while navigating other
    // diagnostic screens, but never across account, profile or simulation changes.
    var repairReference by remember(accountUid,selectedSavedVehicleId,vehicle,simulationActive){
        mutableStateOf<com.camarodiag.gen5.data.obd.ObdScanReport?>(null,referentialEqualityPolicy())
    }
    val obdScanMessage by viewModel.obdScanMessage.collectAsState()
    val isObdScanning by viewModel.isObdScanning.collectAsState()
    val functionalTests by viewModel.functionalTestState.collectAsState()

    var currentTab by remember { mutableStateOf(DiagTab.SETUP) }
    val dtcCorpus = if (dtcDetailsAllowed) {
        if (licenseLevel == LicenseLevel.PREMIUM && currentTab in setOf(DiagTab.DTCS, DiagTab.OBD_SCAN)) {
            val uid = accountUid.orEmpty()
            key(uid) {
                rememberLicensedDtcKnowledge(uid) {
                    LicensedDtcKnowledgePolicy.permits(viewModel.currentAccess(), uid)
                }
            }
        } else privateKnowledge?.corpus
    } else null

    var premiumPreviewTab by remember { mutableStateOf<DiagTab?>(null) }
    var moreExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(licenseLevel, ownerTestsAllowed, restrictionsEnabled) {
        if (!restrictionsEnabled && currentTab == DiagTab.LICENSE)
            currentTab = DiagTab.SETUP
        if (!ownerTestsAllowed &&
            currentTab in setOf(DiagTab.FUNCTIONAL_TESTS, DiagTab.FIREBASE_TESTS, DiagTab.DEBUG_DOWNLOADS, DiagTab.OBD_SIMULATOR)
        ) currentTab = if (restrictionsEnabled) DiagTab.LICENSE else DiagTab.SETUP
        if (!premiumAllowed && currentTab in premiumTabs) currentTab = DiagTab.LICENSE
    }
    val permissionContext = LocalContext.current
    val exportScope = rememberCoroutineScope()
    var pendingExport by remember { mutableStateOf<(() -> Unit)?>(null) }
    val exportFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val action = pendingExport
        pendingExport = null
        if (uri != null) {
            if (CamaroDiagExportStorage.authorize(permissionContext, uri)) {
                action?.invoke()
            } else {
                Toast.makeText(permissionContext, R.string.export_folder_instruction, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun withExportFolder(action: () -> Unit) {
        if (pendingExport != null) return
        val owner = viewModel.activeAccountUid.value ?: return
        val generation = viewModel.exportAccountGeneration()
        val selectedProfile = viewModel.vehicle.value
        val guardedAction: () -> Unit = {
            if (viewModel.canResumeExport(generation, owner) &&
                viewModel.vehicle.value == selectedProfile) action()
        }
        pendingExport = guardedAction
        exportScope.launch {
            try {
                if (CamaroDiagExportStorage.availableTree(permissionContext) != null) {
                    pendingExport = null
                    guardedAction()
                } else if (viewModel.canResumeExport(generation, owner) &&
                    viewModel.vehicle.value == selectedProfile) {
                    Toast.makeText(permissionContext, R.string.export_folder_instruction, Toast.LENGTH_LONG).show()
                    exportFolderPicker.launch(CamaroDiagExportStorage.initialPickerUri())
                } else {
                    pendingExport = null
                }
            } catch (cancelled: CancellationException) {
                pendingExport = null
                throw cancelled
            } catch (_: Exception) {
                pendingExport = null
                Toast.makeText(permissionContext, R.string.export_folder_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
    var pendingBluetoothMac by remember { mutableStateOf<String?>(null) }
    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            val selected = pendingBluetoothMac
            if (selected == null) viewModel.refreshPairedDevices()
            else viewModel.connectRealBluetooth(selected)
        }
        pendingBluetoothMac = null
    }

    val bleLocationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val selected = pendingBluetoothMac
            if (selected == null) viewModel.refreshPairedDevices()
            else viewModel.connectRealBluetooth(selected)
        }
        pendingBluetoothMac = null
    }

    // Bluetooth permissions are requested ONLY after the user explicitly
    // refreshes paired devices or selects a Bluetooth adapter, never at app launch.
    fun withBluetoothPermission(mac: String? = null) {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (required.all {
            ContextCompat.checkSelfPermission(permissionContext, it) == PackageManager.PERMISSION_GRANTED
        }) {
            if (mac == null) viewModel.refreshPairedDevices()
            else viewModel.connectRealBluetooth(mac)
        } else {
            pendingBluetoothMac = mac
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                btPermLauncher.launch(required)
            } else {
                bleLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
    }

    val vinPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap == null) {
            Toast.makeText(viewModel.getApplication(), R.string.vin_photo_cancelled, Toast.LENGTH_SHORT).show()
        } else {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { result ->
                    val normalizedText = result.text.uppercase().replace(Regex("[^A-Z0-9]"), "")
                    val detectedVin = Regex("[A-HJ-NPR-Z0-9]{17}")
                        .find(normalizedText)?.value
                    if (detectedVin != null) {
                        viewModel.updateVin(detectedVin)
                        Toast.makeText(viewModel.getApplication(), R.string.vin_photo_success, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(viewModel.getApplication(), R.string.vin_photo_not_found, Toast.LENGTH_LONG).show()
                    }
                    recognizer.close()
                }
                .addOnFailureListener {
                    recognizer.close()
                    Toast.makeText(viewModel.getApplication(), R.string.vin_photo_error, Toast.LENGTH_LONG).show()
                }
        }
    }

    val calibrationFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importCalibrationFile(it) }
    }

    var pendingDoIpProfile by remember { mutableStateOf<Triple<String, Long, VehicleProfile>?>(null) }
    val doIpProfilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val context = pendingDoIpProfile
        pendingDoIpProfile = null
        if (uri != null && context != null && viewModel.canResumeExport(context.second, context.first) &&
            viewModel.vehicle.value == context.third) viewModel.importDoIpBackupProfile(uri)
    }

    var pendingDoIpArchive by remember {
        mutableStateOf<Pair<Triple<String, Long, VehicleProfile>, com.camarodiag.gen5.data.obd.DoIpMemoryBackup.Scope>?>(null)
    }
    val doIpArchivePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pending = pendingDoIpArchive
        pendingDoIpArchive = null
        if (uri != null && pending != null && viewModel.canResumeExport(pending.first.second, pending.first.first) &&
            viewModel.vehicle.value == pending.first.third)
            viewModel.verifyDirectDoIpBackup(uri, pending.second)
    }

    var pendingPhysicalRecovery by remember {
        mutableStateOf<Pair<Pair<String, Long>, PhysicalRecoveryIdentity>?>(null)
    }
    val physicalRecoveryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val pending = pendingPhysicalRecovery
        pendingPhysicalRecovery = null
        if (uri != null && pending != null && viewModel.canResumeExport(pending.first.second, pending.first.first)) {
            viewModel.inspectPhysicalRecoveryFolder(uri, pending.second)
        }
    }

    val ecuBackupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::verifyEcuBackup)
    }

    val canTracePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.analyzeCanTrace(it) }
    }

    val calibrationComparisonPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importComparisonCalibrationFile(it) }
    }

    val calibrationDefinitionsPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importCalibrationDefinitions(it) }
    }

    val premiumPreview = premiumPreviewTab
    if (premiumPreview != null) {
        val frenchPreview = LocalConfiguration.current.locales[0].language == "fr"
        val summary = when (premiumPreview) {
            DiagTab.MODULES -> if (frenchPreview) "Explorer les calculateurs et consulter leurs informations détaillées." else "Explore ECU modules and inspect detailed module information."
            DiagTab.CAN_SNIFFER -> if (frenchPreview) "Analyser les trames CAN, filtrer les échanges et utiliser les outils de diagnostic bus autorisés." else "Inspect and filter CAN traffic with supported bus diagnostics."
            DiagTab.MILEAGE -> if (frenchPreview) "Comparer les informations kilométriques disponibles et générer un rapport d'analyse." else "Compare available mileage information and generate an analysis report."
            DiagTab.CALIBRATION -> if (frenchPreview) "Consulter et gérer les fonctions ECU, sauvegardes et cartographies selon la compatibilité du calculateur." else "Access supported ECU, backup and calibration workflows."
            DiagTab.OBD_SCAN -> if (frenchPreview) "Effectuer un scan complet des modules et centraliser les résultats." else "Run a full module scan and review combined results."
            DiagTab.CONTROL -> if (frenchPreview) "Consulter les fonctions de pilotage et les contrôles réellement qualifiés. Les huit commandes carrosserie non implémentées restent désactivées." else "Review Pilotage functions and qualified controls. The eight unimplemented body commands remain disabled."
            else -> if (frenchPreview) "Fonctionnalité avancée de diagnostic CamaroDiag." else "Advanced CamaroDiag diagnostic feature."
        }
        AlertDialog(
            onDismissRequest = { premiumPreviewTab = null },
            title = { Text(stringResource(premiumPreview.labelResourceId)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(summary)
                    Text(
                        when (licenseConfirmed) {
                            null -> stringResource(R.string.license_status_checking)
                            false -> stringResource(R.string.license_status_unavailable)
                            true -> if (frenchPreview) "Cette fonction nécessite une licence CamaroDiag. Les données temps réel et les codes défauts restent gratuits."
                                else "This feature requires a CamaroDiag license. Live data and trouble codes remain free."
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { premiumPreviewTab = null }) {
                    Text(if (frenchPreview) "Compris" else "Got it")
                }
            }
        )
    }

     Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark),
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp,
                            color = CamaroAmber,
                            letterSpacing = 1.6.sp
                        )
                        Text(
                            text = when {
                                observedStandardVin != null && !VehicleVinMatcher.isCamaroCandidate(observedStandardVin!!) ->
                                    stringResource(R.string.obd_connected_other_vehicle, observedStandardVin!!)
                                observedStandardVin == null && adapter.tier != AdapterTier.DISCONNECTED &&
                                    !adapter.deviceName.contains("Demo", ignoreCase = true) &&
                                    !adapter.deviceName.contains("Simulated", ignoreCase = true) ->
                                    stringResource(R.string.obd_connected_identity_unverified)
                                else -> "${localizedGenerationName(vehicle.generation)} • ${vehicle.modelYear} • ${vehicle.engine.rpo} • ${vehicle.market.code}"
                            },
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenAccount) {
                        Icon(Icons.Default.AccountCircle,
                            contentDescription = stringResource(R.string.app_account_action))
                    }
                    when {
                        adapter.deviceName.contains("Demo", ignoreCase = true) ||
                            adapter.deviceName.contains("Simulated", ignoreCase = true) -> {
                            Text("DEMO", color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        calibrationWorkspace.isJ2534BridgeConnected -> {
                            Text("PC J2534", color = OkGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        adapter.tier != AdapterTier.DISCONNECTED -> {
                            Text("OBD", color = OkGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                        else -> {
                            Text(stringResource(R.string.status_obd_disconnected), color = TextMuted, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            )
        },

        bottomBar = {
            NavigationBar(
                containerColor = SurfaceDark,
                contentColor = TextPrimary
            ) {
                NavigationBarItem(
                    selected = currentTab == DiagTab.LIVE,
                    onClick = { currentTab = DiagTab.LIVE },
                    icon = { Icon(Icons.Default.Info, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_live)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = BgDark,
                        selectedTextColor = CamaroAmber,
                        indicatorColor = CamaroAmber
                    )
                )

                NavigationBarItem(
                    selected = currentTab == DiagTab.DTCS,
                    onClick = { currentTab = DiagTab.DTCS },
                    icon = { Icon(Icons.Default.Build, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_dtcs)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = BgDark,
                        selectedTextColor = CamaroAmber,
                        indicatorColor = CamaroAmber
                    )
                )

                NavigationBarItem(
                    selected = currentTab == DiagTab.SETTINGS,
                    onClick = { currentTab = DiagTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = BgDark,
                        selectedTextColor = CamaroAmber,
                        indicatorColor = CamaroAmber
                    )
                )

                NavigationBarItem(
                    selected = currentTab in setOf(
                        DiagTab.MODULES,
                        DiagTab.MILEAGE,
                        DiagTab.CAN_SNIFFER,
                        DiagTab.CALIBRATION,
                        DiagTab.FLEXFUEL,
                        DiagTab.OBD_SCAN,
                        DiagTab.FUNCTIONAL_TESTS,
                        DiagTab.FIREBASE_TESTS,
                        DiagTab.OBD_SIMULATOR,
                        DiagTab.DEBUG_DOWNLOADS,
                        DiagTab.LICENSE,
                        DiagTab.UPDATES,
                        DiagTab.GUIDE,
                        DiagTab.CONTROL,
                        DiagTab.ABOUT,
                        DiagTab.SETUP,
                        DiagTab.ADAPTER
                    ),
                    onClick = { moreExpanded = true },
                    icon = { Icon(Icons.Default.MoreVert, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_more)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = BgDark,
                        selectedTextColor = CamaroAmber,
                        indicatorColor = CamaroAmber
                    )
                )

                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { moreExpanded = false }
                ) {
                    actionMenuSections(ownerTestsAllowed, restrictionsEnabled)
                        .forEachIndexed { index, section ->
                            if (index > 0) HorizontalDivider(color = TextMuted.copy(alpha = 0.25f))
                            Text(
                                stringResource(section.titleRes),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted
                            )
                            section.tabs.forEach { tab ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    (if (!premiumAllowed && tab in premiumTabs) "🔒 " else "") +
                                        stringResource(tab.labelResourceId),
                                    color = if (!premiumAllowed && tab in premiumTabs) TextMuted else TextPrimary
                                )
                            },
                            onClick = {
                                if (!premiumAllowed && tab in premiumTabs) {
                                    premiumPreviewTab = tab
                                } else {
                                    currentTab = tab
                                }
                                moreExpanded = false
                            }
                        )
                            }
                        }
                }
            }
        }
   
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .padding(padding)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            connectionLossMessage?.let { message ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF4A2020)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, WarnRed)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = WarnRed)
                        Text(message, modifier = Modifier.weight(1f), color = TextPrimary)
                        IconButton(onClick = { viewModel.dismissConnectionLoss() }) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = TextPrimary)
                        }
                    }
                }
            }
            calibrationWorkspace.vinComparison
                ?.takeIf { it.matches == false }
                ?.let { comparison ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A2020)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, WarnRed)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                stringResource(
                                    R.string.cal_vin_mismatch_detected,
                                    comparison.selectedVehicleVin ?: "—",
                                    comparison.ecuVin
                                ),
                                color = Color(0xFFFFB4AB),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                stringResource(R.string.cal_vin_mismatch_confirmation,
                                    comparison.selectedVehicleVin ?: "—",
                                    comparison.ecuVin
                                ),
                                color = TextPrimary,
                                fontSize = 12.sp
                            )
                            TextButton(onClick = { currentTab = DiagTab.CALIBRATION }) {
                                Text(stringResource(R.string.cal_vin_mismatch_title), color = CamaroAmber)
                            }
                        }
                    }
                }
            val effectiveTab=if(!premiumAllowed&&currentTab in premiumTabs)DiagTab.LICENSE else currentTab
            screenHelpResource(effectiveTab,ownerTestsAllowed)?.let{helpResource->
                key(effectiveTab,accountUid,connectionGeneration,vehicle){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
                        KnowledgeGuideAssistant(privateKnowledge?.corpus,knowledgeContext(vehicle),
                            LocalConfiguration.current.locales[0].language=="fr",ownerTestsAllowed,
                            signed=privateKnowledge?.remoteActive==true,accountUid=accountUid,resourceId=helpResource)
                    }
                }
            }
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
            when (effectiveTab) {
                DiagTab.SETUP -> VehicleSetupScreen(
                    vehicle = vehicle,
                    savedVehicles = savedVehicles,
                    legacyVehicleImportAvailable = legacyVehicleImportAvailable,
                    selectedSavedVehicleId = selectedSavedVehicleId,
                    onChange = { y, e, tr, m -> viewModel.updateVehicle(y, e, tr, m) },
                    onVinChange = { viewModel.updateVin(it) },
                    onCaptureVinPhoto = { vinPhotoLauncher.launch(null) },
                    onSaveVehicle = { viewModel.saveCurrentVehicle(it) },
                    onImportLegacyVehicles = { viewModel.importLegacyVehicles() },
                    onLoadSavedVehicle = { viewModel.selectSavedVehicle(it) },
                    onDeleteSavedVehicle = { viewModel.deleteSavedVehicle(it) }
                )
                DiagTab.ADAPTER -> AdapterScreen(
                    adapter = adapter,
                    isJ2534BridgeConnected = calibrationWorkspace.isJ2534BridgeConnected,
                    isBusy = isBusy || isObdScanning || calibrationWorkspace.isReading,
                    pairedDevices = pairedDevices,
                    errorMsg = connError,
                    onRefreshDevices = { withBluetoothPermission() },
                    onConnectMac = { mac -> withBluetoothPermission(mac) },
                    onSelectSim = { viewModel.selectSimulatedAdapter(it) },
                    usbDevices = usbDevices,
                    onRefreshUsb = { viewModel.refreshUsbDevices() },
                    onConnectUsb = { viewModel.connectUsb(it) },
                    onDisconnectAdapter = { viewModel.disconnectSelectedAdapter() },
                    onDiscoverConnector = { viewModel.discoverCamaroDiagConnector(it) },
                    onDiscoverBinaryConnector = { viewModel.discoverCamaroDiagConnector(it, binary = true) },
                    // Physical CDJ/USB checkpoint capture is not implemented (C5): never enable it as a working export.
                    onConnectWifi = { host, port -> viewModel.connectWifi(host, port) }
                )
                DiagTab.MODULES -> ModulesScreen(
                    modules, obdScanReport, isObdScanning, { viewModel.runFullObdScan() },
                    FunctionalTestPlanner.currentResponders(functionalTests, connectionGeneration, vehicle.vin),
                    obdScanMessage, observedObdResponders,
                    onExport = {
                        val epoch = connectionGeneration
                        val snapshot = obdScanReport
                        val topology = modules
                        val responders = (snapshot?.respondingEcuAddresses ?: (observedObdResponders +
                            FunctionalTestPlanner.currentResponders(functionalTests, epoch, vehicle.vin))).distinct().sorted()
                        withExportFolder { viewModel.exportModuleInventory(epoch, snapshot, topology, responders) }
                    }
                )
                DiagTab.LICENSE -> {
                    if (restrictionsEnabled) {
                        LicenseScreen(licenseLevel, onRefreshLicense, simulation = simulationActive,
                            confirmed = licenseConfirmed)
                    } else {
                        HardwareGuideScreen()
                    }
                }
                DiagTab.DEBUG_DOWNLOADS -> {
                    LaunchedEffect(Unit) { currentTab = DiagTab.ABOUT }
                }
                DiagTab.OBD_SIMULATOR -> {
                    if (ownerTestsAllowed) key(accountUid) { OwnerObdSimulatorScreen(viewModel) }
                }
                DiagTab.FIREBASE_TESTS -> {
                    if (ownerTestsAllowed) {
                        key(accountUid) {
                            FirebaseTestsScreen(accountUid, viewModel::canRunFirebaseTests)
                        }
                    }
                }
                DiagTab.FUNCTIONAL_TESTS -> {
                    if (ownerTestsAllowed) FunctionalTestsScreen(
                        state = functionalTests,
                        vehicle = vehicle,
                        connectionGeneration = connectionGeneration,
                        evapAvailable = adapter.tier != AdapterTier.DISCONNECTED &&
                            !calibrationWorkspace.isJ2534BridgeConnected && viewModel.canRunFunctionalEvapTest(),
                        onRunEvap = { approval, epoch, profile ->
                            viewModel.runFunctionalEvapTest(approval, epoch, profile)
                        },
                        onRunClear = { approval, epoch, profile ->
                            viewModel.runFunctionalClearTest(approval, epoch, profile)
                        },
                        legacyAvailableProtocol = viewModel.functionalLegacyMutationProtocol(),
                        onRunLegacy = { target, approval, epoch, profile ->
                            viewModel.runFunctionalLegacyMutation(target, approval, epoch, profile)
                        },
                        onRunLegacyRead = { target, epoch, profile ->
                            viewModel.runFunctionalLegacyRead(target,epoch,profile)
                        },
                        liveProtocol = viewModel.functionalLiveProtocol(),
                        standardReadAvailable = viewModel.canConsoleReadObd(),
                        onRunLive = { plan,epoch,profile -> viewModel.runFunctionalLive(plan,epoch,profile) },
                        onExportLiveCsv = { withExportFolder { viewModel.exportFunctionalLiveCsv() } },
                        onExportNativeScalar = { csv -> withExportFolder { viewModel.exportFunctionalNativeScalar(csv) } },
                        onInspectNativeMaintenancePrefix = { source,epoch,profile ->
                            withExportFolder { viewModel.inspectFunctionalNativeMaintenancePrefix(source,epoch,profile) }
                        },
                        onInspectNativeMaintenance = { source,epoch,profile ->
                            withExportFolder { viewModel.inspectFunctionalNativeMaintenance(source,epoch,profile) }
                        },
                        onInspectNativePrefix = { source,epoch,profile ->
                            withExportFolder { viewModel.inspectFunctionalNativeLivePrefix(source,epoch,profile) }
                        },
                        onInspectNativeLiveComplete = { source,epoch,profile ->
                            withExportFolder { viewModel.inspectFunctionalNativeLiveComplete(source,epoch,profile) }
                        },
                        onVerifyNativeLivePrefix = { capture,report,epoch,profile,prefix ->
                            withExportFolder { viewModel.verifyFunctionalNativeLivePrefix(capture,report,epoch,profile,prefix) }
                        },
                        onInspectNativeFreezePrefix = { source,epoch,profile ->
                            withExportFolder { viewModel.inspectFunctionalNativeFreezePrefix(source,epoch,profile) }
                        },
                        onVerifyNativeFreezePrefix = { capture,report,epoch,profile ->
                            withExportFolder { viewModel.verifyFunctionalNativeFreezePrefix(capture,report,epoch,profile) }
                        },
                        onVerifyNativeScalar = { capture,report,epoch,profile ->
                            withExportFolder { viewModel.verifyFunctionalNativeScalar(capture,report,epoch,profile) }
                        },
                        onCompareNativeScalar = { captures,tx,rx,extended,epoch,profile,candidate ->
                            withExportFolder { viewModel.compareFunctionalNativeScalar(captures,tx,rx,extended,epoch,profile,candidate) }
                        },
                        onVerifyNativeScalarCsv = { capture,report,epoch,profile ->
                            withExportFolder { viewModel.verifyFunctionalNativeScalar(capture,report,epoch,profile,csv=true) }
                        },
                        onVerifyNativeRawCsv = { capture,report,epoch,profile ->
                            withExportFolder { viewModel.verifyFunctionalNativeScalar(capture,report,epoch,profile,raw=true) }
                        },
                        onVerifyNativeMaintenance = { capture,report,epoch,profile,prefix ->
                            withExportFolder { viewModel.verifyFunctionalNativeMaintenance(capture,report,epoch,profile,prefix) }
                        },
                        onProjectCatalogue = { catalogue,reference,report,pin,epoch,profile,csv ->
                            withExportFolder { viewModel.projectFunctionalCatalogue(catalogue,reference,report,pin,epoch,profile,csv=csv) }
                        },
                        onVerifyCatalogue = { catalogue,reference,report,projection,pin,epoch,profile,csv ->
                            withExportFolder { viewModel.projectFunctionalCatalogue(catalogue,reference,report,pin,epoch,profile,projection,csv) }
                        },
                        onRunFreeze = { plan,epoch,profile -> viewModel.runFunctionalFreeze(plan,epoch,profile) },
                        onRunNetwork = { plan,epoch,profile -> viewModel.runFunctionalNetwork(plan,epoch,profile) },
                        onRunPhysicalScan = { target,budget,epoch,profile -> viewModel.runFunctionalPhysicalScan(target,budget,epoch,profile) },
                        nativeUsbEnabled = adapter.tier == AdapterTier.DISCONNECTED && !calibrationWorkspace.isJ2534BridgeConnected,
                        onRunNativeUsb = viewModel::runNativeUsbFunctionalTest,
                        onRunNativeFreeze = viewModel::runNativeFreezeFunctionalTest,
                        onRunNativeMaintenance = viewModel::runNativeMaintenanceFunctionalTest,
                        onRunNativeLive = viewModel::runNativeLiveFunctionalTest,
                        onRunAll = { viewModel.runFunctionalTests() },
                        onRunFirstWriteBench = viewModel::runFirstWriteBench,
                        onRunAccountChecks = viewModel::runLocalAccountChecks,
                        onRunProtocol = { protocol, target -> viewModel.runFunctionalTests(protocol, target) },
                        onStop = { viewModel.cancelFunctionalTests() },
                        onExport = {
                            withExportFolder {
                                viewModel.exportFunctionalTests("CamaroDiag_functional_tests_" + System.currentTimeMillis() + ".json")
                            }
                        }
                    )
                }
                DiagTab.LIVE -> LiveDataScreen(
                    pids = livePids,
                    units = units,
                    isStreaming = isStreaming,
                    recording = liveRecording,
                    telemetryMessage = liveTelemetryMessage,
                    accountUid = accountUid,
                    vehicleIdentity = observedStandardVin?.let { observed ->
                        if (VehicleVinMatcher.normalize(vehicle.vin) == observed && selectedSavedVehicleId != null)
                            "garage_$selectedSavedVehicleId" else "vin_$observed"
                    },
                    detectedSensors = detectedLiveSensors,
                    pidAssistant = { resourceId ->
                        KnowledgeGuideAssistant(privateKnowledge?.corpus,knowledgeContext(vehicle),
                            LocalConfiguration.current.locales[0].language=="fr",ownerTestsAllowed,
                            signed=privateKnowledge?.remoteActive==true,accountUid=accountUid,resourceId=resourceId)
                    },
                    connectionGeneration = connectionGeneration,
                    onToggleStream = { viewModel.toggleLiveStream() },
                    onToggleUnits = {
                        viewModel.setUnitSystem(if (units == UnitSystem.METRIC) UnitSystem.IMPERIAL else UnitSystem.METRIC)
                    },
                    onToggleRecording = {
                        if (premiumAllowed) viewModel.toggleLiveRecording()
                        else currentTab = DiagTab.LICENSE
                    },
                    onExportRecording = {
                        if (!premiumAllowed) currentTab = DiagTab.LICENSE
                        else withExportFolder { viewModel.exportLiveRecording("CamaroDiag_live_${System.currentTimeMillis()}.csv") }
                    }
                )
                DiagTab.CAN_SNIFFER -> CanSnifferScreen(
                    state = liveCanMonitorState,
                    isAvailable = viewModel.canMonitorAvailable(),
                    monitorUnavailableReason = viewModel.canMonitorUnavailableReason(),
                    availableRawCanProfiles = viewModel.availableMonitorCanProfiles(),
                    transmitRawCanProfiles = viewModel.availableRawCanProfiles(),
                    canReadObdAvailable = viewModel.canConsoleReadObd(),
                    canTransmitAvailable = adapter.supportsCanTransmit,
                    canExportAvailable = viewModel.canExportCanCapture(),
                    knownModules = modules,
                    externalBusy = diagnosticAdmissionBlocked,
                    onStart = { viewModel.startSelectedCanMonitor() },
                    onInspectConnection = { viewModel.inspectCanConsoleConnection() },
                    onOpenAdapter = { currentTab = DiagTab.ADAPTER },
                    onProfileChange = viewModel::setCanConsoleMonitorProfile,
                    onAutomaticProfile = viewModel::selectAutomaticCanProfile,
                    onStop = { if (liveCanMonitorState.isDoIpActive) viewModel.cancelDirectDoIp() else viewModel.stopCanMonitor() },
                    onSendRequest = { viewModel.sendCanConsoleInput(it) },
                    onConfirmRawFrame = { frame, epoch, approval ->
                        viewModel.confirmRawCanConsoleFrame(frame, epoch, approval)
                    },
                    onClearHistory = { viewModel.clearCanConsoleHistory() },
                    onExport = { withExportFolder { viewModel.exportCanCapture("CamaroDiag_CAN_${System.currentTimeMillis()}.txt") } },
                    onExportRecent = {
                        val snapshot = liveCanMonitorState
                        val epoch = connectionGeneration
                        withExportFolder { viewModel.exportRecentCanDiagnostics(snapshot, epoch) }
                    }
                )
                DiagTab.DTCS -> DtcScreen(dtcs, vehicle, calibrationWorkspace.vinComparison, connectionGeneration, dtcScanNotice, { viewModel.scanDtcs() }, { approval, epoch, confirmedVehicle -> viewModel.clearDtcs(approval, epoch, confirmedVehicle) }, privateKnowledge,
                    com.camarodiag.gen5.knowledge.KnowledgeIdentityObservation.fromCapture(
                        calibrationWorkspace.fuelIdentityCurrent,vehicle.vin,
                        !calibrationWorkspace.isReading && !calibrationWorkspace.ecuIdentityFromSimulation &&
                            !simulationActive && viewModel.canReadPhysicalFuelSurvey()), knowledgeAccountUid=accountUid, detailsAllowed=dtcDetailsAllowed, dtcCorpus=dtcCorpus,
                    retainedObdScan=obdScanReport.takeUnless{simulationActive||isObdScanning},
                    referenceReport=repairReference,
                    onRetainReference=if(simulationActive||isObdScanning)null else { candidate ->
                        if(candidate===obdScanReport&&KnowledgeScanComparison.eligible(candidate,vehicle.vin))
                            repairReference=candidate
                    })
                DiagTab.MILEAGE -> {
                    // Entering the odometer screen performs one read-only audit
                    // when the current session has no result. If standard OBD is
                    // unavailable, the audit still publishes an explicit unavailable
                    // status without querying the ECU; it never starts a GM DID scan.
                    val readAvailable = viewModel.canConsoleReadObd()
                    val auditBlocked = diagnosticAdmissionBlocked || isBusy || mileageAuditBusy || isObdScanning ||
                        functionalTests.running || mileageExploreBusy || liveCanMonitorState.isCapturing ||
                        liveCanMonitorState.isSendingRequest || liveCanMonitorState.isDoIpActive
                    var autoAuditRequested by remember(accountUid, connectionGeneration, vehicle, licenseLevel, licenseConfirmed, simulationProfile) {
                        mutableStateOf(false)
                    }
                    LaunchedEffect(accountUid, connectionGeneration, vehicle, licenseLevel, licenseConfirmed,
                        simulationProfile, diagnosticAdmissionRevision, mileageExploreBusy) {
                        if (!mileageExploreBusy && mileageHistory.isEmpty() && mileageExploration == null)
                            viewModel.restoreMileageExploration()
                    }
                    // Rights can resolve asynchronously while the screen stays open.
                    // A previously denied audit must be reconsidered when they change.
                    LaunchedEffect(accountUid, connectionGeneration, vehicle, readAvailable, auditBlocked,
                        diagnosticAdmissionRevision, licenseLevel, licenseConfirmed, simulationProfile) {
                        if (!autoAuditRequested && mileageReport == null && !auditBlocked) {
                            autoAuditRequested = viewModel.runMileageAudit()
                        }
                    }
                    MileageScreen(mileageReport,
                    { viewModel.runMileageAudit() }, { withExportFolder { viewModel.saveCurrentSession() } },
                    mileageExploration,mileageExploreBusy,mileageExploreMessage,mileageCandidates,
                    viewModel::exploreMileageDids,viewModel::stopMileageExploration,
                    { jsonl -> withExportFolder { viewModel.exportMileageExploration(jsonl) } },
                    viewModel::restoreMileageExploration,mileageHistory,viewModel::selectMileageHistoryCapture,
                    mileageAuditBusy,
                    // Recompute from the observed adapter and history at composition,
                    // never from a saved topology alone.
                    viewModel.mileageRouteInventory(),
                    vehicle.modelYear==2012,viewModel::probeMileageRoute,
                    { withExportFolder { viewModel.exportMileageRouteInventory() } },
                    onStopAudit = viewModel::stopMileageAudit,
                    externalBusy = auditBlocked && !mileageAuditBusy && !mileageExploreBusy,
                    standardReadAvailable = readAvailable,
                    selectedVin = vehicle.vin,
                    connectionGeneration = connectionGeneration,
                    auditMessage = mileageAuditMessage,
                    retainedVerifiedReport=lastVerifiedMileageReport,
                    onStopBlockingConsole=stopBlockingConsole,
                    onOpenAdapter={currentTab=DiagTab.ADAPTER},
                    onOpenVehicle={currentTab=DiagTab.SETUP})
                }
                DiagTab.UPDATES -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!com.camarodiag.gen5.BuildConfig.DEBUG || ownerTestsAllowed) item {
                        AboutUpdateCard(ownerTestsAllowed)
                    }
                    item {
                        FirmwareUsbUpdateCard(
                            available = adapter.tier == AdapterTier.DISCONNECTED && !isBusy &&
                                !calibrationWorkspace.isJ2534BridgeConnected,
                            ownerTestsAllowed = ownerTestsAllowed,
                            viewModel = viewModel,
                            romInspection = {
                                FirmwareRomInspectionCard(
                                    available = adapter.tier == AdapterTier.DISCONNECTED && !isBusy &&
                                        !calibrationWorkspace.isJ2534BridgeConnected,
                                    accountUid = accountUid,
                                    connectionGeneration = connectionGeneration,
                                    onInspect = { device, control, data ->
                                        viewModel.inspectConnectorRom(device, control, data)
                                    }
                                )
                            }
                        )
                    }
                    if (ownerTestsAllowed) item { DebugDownloadsScreen() }
                }
                DiagTab.ABOUT -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { AboutAppCard() }
                }
                DiagTab.OBD_SCAN -> ObdScanScreen(
                    report = obdScanReport,
                    isScanning = isObdScanning,
                    message = obdScanMessage,
                    isConnected = adapter.tier != AdapterTier.DISCONNECTED &&
                        !adapter.deviceName.contains("Demo", ignoreCase = true),
                    vehicle = vehicle,
                    accountUid = accountUid,
                    savedVehicleId = selectedSavedVehicleId,
                    referenceReport=repairReference,
                    onReferenceChange={repairReference=it},
                    comparisonAllowed=!simulationActive,
                    onRunScan = { viewModel.runFullObdScan() },
                    onExport = { report -> withExportFolder { viewModel.exportFullObdScan(report) } },
                    nativeUsbPanel = if(ownerTestsAllowed && adapter.tier==AdapterTier.DISCONNECTED &&
                        !calibrationWorkspace.isJ2534BridgeConnected) {
                        { NativeUsbFunctionalPanel(!isBusy&&!isObdScanning&&!functionalTests.running,connectionGeneration,
                            vehicle,viewModel::runNativeUsbObdScan,asScan=true) }
                    } else null,
                    onStopNativeScan = if(functionalTests.running && isObdScanning &&
                        functionalTests.context?.transport=="NATIVE_USB_CU1") viewModel::cancelFunctionalTests else null,
                    onStopStandardScan = if (viewModel.canStopFullObdScan()) viewModel::stopFullObdScan else null,
                    knowledgeAssistant = { report ->
                        val base=remember(privateKnowledge?.corpus){privateKnowledge?.corpus?:KnowledgeCorpus(0,emptyList())}
                        KnowledgeScanAssistant(base,report,vehicle,LocalConfiguration.current.locales[0].language=="fr",
                            signed=privateKnowledge?.remoteActive==true,accountUid=accountUid)
                    },
                    knowledgeModelAllowed = privateKnowledge?.remoteActive == true,
                    pidAssistant = { resourceId ->
                        KnowledgeGuideAssistant(privateKnowledge?.corpus,knowledgeContext(vehicle),
                            LocalConfiguration.current.locales[0].language=="fr",ownerTestsAllowed,
                            signed=privateKnowledge?.remoteActive==true,accountUid=accountUid,resourceId=resourceId)
                    },
                    dtcDetailsAllowed = dtcDetailsAllowed,
                    dtcCorpus = dtcCorpus,
                    dtcAssistant = { dtc, confirmed ->
                        KnowledgeDtcAssistant(dtcCorpus,vehicle,if(confirmed)"ECM" else "",dtc.code,confirmed,
                            LocalConfiguration.current.locales[0].language=="fr",signed=dtcDetailsAllowed,
                            accountUid=accountUid,scanReport=obdScanReport.takeUnless{simulationActive},
                            referenceReport=repairReference,
                            onRetainReference=if(simulationActive||isObdScanning)null else { candidate ->
                                if(candidate===obdScanReport&&KnowledgeScanComparison.eligible(candidate,vehicle.vin))
                                    repairReference=candidate
                            })
                    },
                    knowledgeContribution = if(privateKnowledge?.remoteActive==true&&privateKnowledge.corpus!=null&&
                        accountUid!=null&&com.camarodiag.gen5.BuildConfig.COMMUNITY_ORIGIN.isNotBlank()){
                        { codes,observation,close ->
                            val client=androidx.compose.runtime.remember(accountUid){
                                CommunityContributionClient(com.camarodiag.gen5.BuildConfig.COMMUNITY_ORIGIN,accountUid.orEmpty())
                            }
                            CommunityContributionPanel(client,privateKnowledge.corpus,knowledgeContext(vehicle),
                                LocalConfiguration.current.locales[0].language=="fr",codes,observation,close=close)
                        }
                    }else null
                )
                DiagTab.FLEXFUEL -> key(accountUid, connectionGeneration, vehicle) {
                    val fuelBusy = diagnosticAdmissionBlocked || isBusy || isObdScanning || functionalTests.running || mileageAuditBusy ||
                        mileageExploreBusy || liveCanMonitorState.isCapturing || liveCanMonitorState.isSendingRequest ||
                        liveCanMonitorState.isDoIpActive || calibrationWorkspace.isUdsReading || calibrationWorkspace.doIpReading ||
                        calibrationWorkspace.isReading || calibrationWorkspace.isGmlanReading ||
                        calibrationWorkspace.isFuelSnapshotReading || calibrationWorkspace.isJ2534BridgeConnecting ||
                        calibrationWorkspace.isJ2534MemoryCapturing || calibrationWorkspace.doIpGatewayReading ||
                        calibrationWorkspace.isObdbSignalReading
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            SectionTitle(stringResource(R.string.tab_flexfuel))
                            Text(stringResource(R.string.flexfuel_status_indeterminate), color = CamaroAmber,
                                fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.flexfuel_status_unqualified), color = TextMuted, fontSize = 12.sp)
                            if (fuelBusy) Text(stringResource(R.string.can_sniffer_busy), color = TextMuted)
                            stopBlockingConsole?.let { stop ->
                                OutlinedButton(onClick=stop,modifier=Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.can_stop_blocking_capture))
                                }
                            }
                        }
                        item { FlexFuelSensorRecommendationPanel(vehicle.modelYear, vehicle.engine.rpo) }
                        if (vehicle.modelYear == 2012 && vehicle.engine.rpo == "LFX") item {
                            Lfx2012FlexFuelCard(calibrationWorkspace, vehicle,
                                isConnected = viewModel.canConsoleReadObd(),
                                canReadIdentification = viewModel.canReadFlexFuelIdentification(),
                                canExportEcuIdentity = viewModel.canExportEcuIdentification(),
                                fuelSurveyAvailable = viewModel.canReadPhysicalFuelSurvey(),
                                canExportFuelHistory = viewModel.canExportLfx2012FuelHistory(),
                                canExportFuelComparison = viewModel.canExportLfx2012FuelHistory(pinnedComparison = true),
                                canPinFuelReference = viewModel.canPinLfx2012FuelReference(),
                                canClearFuelReference = viewModel.canClearLfx2012FuelReference(),
                                busy = fuelBusy,
                                onReadIdentification = { if (!fuelBusy) viewModel.readFlexFuelIdentification() },
                                onExportIdentification = { withExportFolder {
                                    viewModel.exportEcuIdentification("CamaroDiag_ECU_identity_${System.currentTimeMillis()}.json")
                                } },
                                onReadLfx2012FuelSnapshot = { if (!fuelBusy) viewModel.readLfx2012FuelSnapshot() },
                                onStopLfx2012FuelSnapshot = viewModel::stopLfx2012FuelSnapshot,
                                onPinFuelReference=viewModel::pinLfx2012FuelReference,
                                onClearFuelReference=viewModel::clearLfx2012FuelReference,
                                fuelModelAccountUid=accountUid.takeIf { !simulationActive },
                                onExportFuelComparison={withExportFolder{
                                    viewModel.exportLfx2012FuelHistory("CamaroDiag_LFX_comparison_${System.currentTimeMillis()}.csv",pinnedComparison=true)
                                }},
                                onExportLfx2012FuelHistory = { withExportFolder {
                                    viewModel.exportLfx2012FuelHistory("CamaroDiag_LFX_fuel_${System.currentTimeMillis()}.csv")
                                } })
                        } else if (vehicle.modelYear in 2013..2015 && vehicle.engine.rpo == "LFX") item {
                            LfxFuelSurveyCard(
                                state = calibrationWorkspace,
                                vehicle = vehicle,
                                isConnected = viewModel.canConsoleReadObd(),
                                canReadSurvey = viewModel.canReadLfxFuelSurvey(),
                                fuelSurveyAvailable = viewModel.canReadPhysicalFuelSurvey(),
                                canExportFuelHistory = viewModel.canExportLfx2012FuelHistory(),
                                busy = fuelBusy,
                                onRead = { if (!fuelBusy) viewModel.readLfx2012FuelSnapshot() },
                                onStop = viewModel::stopLfx2012FuelSnapshot,
                                onExport = { withExportFolder {
                                    viewModel.exportLfx2012FuelHistory("CamaroDiag_LFX_fuel_${System.currentTimeMillis()}.csv")
                                } }
                            )
                        } else if (!(vehicle.modelYear in 2013..2015 && vehicle.engine.rpo == "LFX")) item {
                            Text(stringResource(R.string.flexfuel_vehicle_not_qualified), color = TextMuted)
                        }
                        if (vehicle.modelYear in 2012..2015 && vehicle.engine.rpo == "LFX") {
                            item {
                                FlexFuelIdentityAuditPanel(calibrationWorkspace, selectedVin = vehicle.vin,
                                    modelYear = vehicle.modelYear,
                                    busy = fuelBusy,
                                    gmlanPhysicalRouteAvailable = viewModel.canReadGmlanIdentification(),
                                    onReadGmlan = viewModel::readGmlanIdentification,
                                    onPin = viewModel::pinFlexFuelIdentityBaseline,
                                    onClear = viewModel::clearFlexFuelIdentityBaseline,
                                    onPinOs = viewModel::pinFlexFuelOperatingSystemBaseline,
                                    onClearOs = viewModel::clearFlexFuelOperatingSystemBaseline,
                                    osBaselinePinAvailable = viewModel.canPinFlexFuelOperatingSystemBaseline(),
                                    osBaselineClearAvailable = viewModel.canClearFlexFuelOperatingSystemBaseline(),
                                    identityBaselinePinAvailable = viewModel.canPinFlexFuelIdentityBaseline(),
                                    identityBaselineClearAvailable = viewModel.canClearFlexFuelIdentityBaseline(),
                                    vatReadAvailable = vehicle.modelYear == 2012 && viewModel.canReadFlexFuelVatCandidates(),
                                    onReadVatCandidates = if (vehicle.modelYear == 2012) viewModel::readFlexFuelVatCandidates else null,
                                    onCancelVatCandidates = viewModel::cancelFlexFuelVatCandidates)
                            }
                        }
                        if (vehicle.modelYear == 2012 && vehicle.engine.rpo == "LFX") {
                            item { FlexFuelArchivePanel(viewModel, viewModel.flexFuelArchiveContext(), ::withExportFolder,
                                corpus=privateKnowledge?.corpus,
                                french=LocalConfiguration.current.locales[0].language.equals("fr",ignoreCase=true),
                                signedCorpus=privateKnowledge?.remoteActive==true,
                                identity=com.camarodiag.gen5.knowledge.KnowledgeIdentityObservation.fromCapture(
                                    calibrationWorkspace.fuelIdentityCurrent,vehicle.vin,
                                    !calibrationWorkspace.isReading&&!calibrationWorkspace.ecuIdentityFromSimulation&&
                                        !simulationActive&&viewModel.canReadPhysicalFuelSurvey()),
                                observedOsId=com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.currentOsId(
                                    calibrationWorkspace.fuelOsIdentityCurrent,vehicle.vin,
                                    !calibrationWorkspace.isReading&&!calibrationWorkspace.isGmlanReading&&
                                        !calibrationWorkspace.gmlanIdentityFailed&&!calibrationWorkspace.ecuIdentityFromSimulation&&
                                        !simulationActive&&viewModel.canReadPhysicalFuelSurvey())) }
                            if(privateKnowledge!=null) item {
                                // Only current, verified physical PID availability enters the local
                                // documentary panel, never values, raw responses or personal identity.
                                val currentFuel=calibrationWorkspace.fuelReadOnlySnapshot?.takeIf{sample->
                                    !fuelBusy && !simulationActive && viewModel.canReadPhysicalFuelSurvey() &&
                                        !calibrationWorkspace.isFuelSnapshotReading && calibrationWorkspace.fuelSnapshotError.isBlank() &&
                                        sample.verifiedVin==vehicle.vin.trim().uppercase(java.util.Locale.ROOT) &&
                                        sample.verifiedResponder!=null
                                }
                                val reportedFuelPids=buildSet<Int>{
                                    currentFuel?.readings?.filter{it.raw!=null}?.forEach{add(it.pid)}
                                    currentFuel?.operatingContext?.filter{it.raw!=null}?.forEach{add(it.pid)}
                                    if(currentFuel?.fuelType?.raw!=null)add(0x51)
                                }
                                com.camarodiag.gen5.knowledge.FlexFuelKnowledgePanel(privateKnowledge,vehicle,
                                    LocalConfiguration.current.locales[0].language.equals("fr",ignoreCase=true),
                                    com.camarodiag.gen5.knowledge.KnowledgeIdentityObservation.fromCapture(
                                        calibrationWorkspace.fuelIdentityCurrent,vehicle.vin,
                                        !calibrationWorkspace.isReading && !calibrationWorkspace.ecuIdentityFromSimulation &&
                                        !simulationActive && viewModel.canReadPhysicalFuelSurvey()),
                                    reportedPids=reportedFuelPids,
                                    observedOsId=com.camarodiag.gen5.knowledge.KnowledgeIdentityLookup.currentOsId(
                                        calibrationWorkspace.fuelOsIdentityCurrent,vehicle.vin,
                                        !calibrationWorkspace.isReading&&!calibrationWorkspace.isGmlanReading&&
                                        !calibrationWorkspace.gmlanIdentityFailed&&!calibrationWorkspace.ecuIdentityFromSimulation&&
                                        !simulationActive&&viewModel.canReadPhysicalFuelSurvey()))
                            }
                        }
                        item {
                            if (calibrationWorkspace.message.isNotBlank())
                                Text(calibrationWorkspace.message, color = CamaroAmber, fontSize = 12.sp)
                            OutlinedButton(onClick = { currentTab = DiagTab.CALIBRATION },
                                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tab_calibration)) }
                            OutlinedButton(onClick = { currentTab = DiagTab.ADAPTER },
                                modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tab_connect)) }
                        }
                    }
                }
                DiagTab.CALIBRATION -> CalibrationWorkspaceScreen(
                    state = calibrationWorkspace,
                    consoleBusy = liveCanMonitorState.isCapturing || liveCanMonitorState.isSendingRequest,
                    canReadEnhancedUds = viewModel.canReadEnhancedUds(),
                    availableUdsReadProfiles = viewModel::availableUdsReadProfiles,
                    vehicleLabel = "${vehicle.modelYear} Camaro ${vehicle.engine.rpo} • ${localizedGenerationName(vehicle.generation)}",
                    ecmType = vehicle.engine.ecmType,
                    fuelSurveyAvailable = viewModel.canReadPhysicalFuelSurvey(),
                    canExportFuelHistory = viewModel.canExportLfx2012FuelHistory(),
                    canExportFuelComparison = viewModel.canExportLfx2012FuelHistory(pinnedComparison = true),
                    isConnected = !adapter.deviceName.contains("Demo", ignoreCase = true) &&
                        !adapter.deviceName.contains("Simulated", ignoreCase = true) &&
                        adapter.tier != AdapterTier.DISCONNECTED,
                    canReadIdentification = viewModel.canReadCalibrationIdentification(),
                    canReadGmlanIdentification = viewModel.canReadGmlanIdentification(),
                    canExportEcuIdentity = viewModel.canExportEcuIdentification(),
                    vehicle = vehicle,
                    onReadIdentification = { viewModel.readCalibrationIdentification() },
                    onReadGmlanIdentification = { viewModel.readGmlanIdentification() },
                    onReadLfx2012FuelSnapshot = { viewModel.readLfx2012FuelSnapshot() },
                    onStopLfx2012FuelSnapshot = viewModel::stopLfx2012FuelSnapshot,
                    onPinFuelReference=viewModel::pinLfx2012FuelReference,
                    onClearFuelReference=viewModel::clearLfx2012FuelReference,
                     canPinFuelReference=viewModel.canPinLfx2012FuelReference(),
                     canClearFuelReference=viewModel.canClearLfx2012FuelReference(),
                    fuelModelAccountUid=accountUid.takeIf { !simulationActive },
                    onExportFuelComparison={withExportFolder{
                        viewModel.exportLfx2012FuelHistory("CamaroDiag_LFX_comparison_${System.currentTimeMillis()}.csv",pinnedComparison=true)
                    }},
                    onExportLfx2012FuelHistory = {
                        withExportFolder {
                            viewModel.exportLfx2012FuelHistory("CamaroDiag_LFX_fuel_${System.currentTimeMillis()}.csv")
                        }
                    },
                    onExportIdentification = {
                        withExportFolder {
                            viewModel.exportEcuIdentification("CamaroDiag_ECU_identity_${System.currentTimeMillis()}.json")
                        }
                    },
                    onCreateVehicleFromEcuVin = { viewModel.createVehicleFromEcuVin(it) },
                    onSyncVehicleVinFromEcu = { viewModel.syncVehicleVinFromEcu(it) },
                    onReadUdsDid = { requestId, responseId, did, protocol -> viewModel.readUdsDid(requestId, responseId, did, protocol) },
                    onReadUdsDtcs = { requestId, responseId, protocol -> viewModel.readUdsDtcs(requestId, responseId, protocol) },
                    onReadDirectDoIp = { host, tester, ecu, did, tls, operation, certificate, options ->
                        viewModel.readDirectDoIp(host, tester, ecu, did, tls, operation, certificate = certificate, options = options)
                    },
                    doIpAccountUid = accountUid,
                    doIpContextGeneration = liveCanMonitorState.consoleContextGeneration,
                    onConfirmDoIpCommand = viewModel::confirmDirectDoIpCommand,
                    onMonitorDirectDoIp = { host, tester, ecu, did, tls, samples, interval, operation, certificate, options ->
                        viewModel.readDirectDoIp(host, tester, ecu, did, tls,
                            operation, samples, interval, certificate = certificate, options = options)
                    },
                    onCancelDirectDoIp = viewModel::cancelDirectDoIp,
                    onInspectDoIpGateway = viewModel::inspectDirectDoIpGateway,
                    onExportDoIpMonitoring = { report -> withExportFolder { viewModel.exportDoIpMonitoring(report) } },
                    onImportDoIpBackupProfile = {
                        viewModel.activeAccountUid.value?.let { owner ->
                            pendingDoIpProfile = Triple(owner, viewModel.exportAccountGeneration(), viewModel.vehicle.value)
                            doIpProfilePicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        }
                    },
                    onVerifyDoIpBackup = { scope ->
                        viewModel.activeAccountUid.value?.let { owner ->
                            pendingDoIpArchive = Triple(owner, viewModel.exportAccountGeneration(), viewModel.vehicle.value) to scope
                            doIpArchivePicker.launch(arrayOf("application/zip", "application/octet-stream"))
                        }
                    },
                    onCaptureDoIpBackup = { host, tester, ecu, tls, scope, certificate, options ->
                        withExportFolder { viewModel.captureDirectDoIpBackup(host, tester, ecu, tls, scope, certificate, options) }
                    },
                    onConnectJ2534Bridge = { host, port, token, requestId, responseId, baud ->
                        viewModel.connectJ2534Bridge(host, port, token, requestId, responseId, baud)
                    },
                    onDisconnectJ2534Bridge = { viewModel.disconnectJ2534Bridge() },
                    onCaptureJ2534Memory = { addressText, lengthText, session, region ->
                        val address = addressText.toLongOrNull(16)
                        val bytes = lengthText.toIntOrNull()
                        if (address != null && bytes != null && bytes in 1..(4 * 1024 * 1024) &&
                            address in 0L..0xFFFFFFFFL &&
                            address + bytes <= 0x1_0000_0000L &&
                            vehicle.vin.uppercase().matches(Regex("[A-HJ-NPR-Z0-9]{17}"))
                        ) {
                            val request = J2534LiveMemoryBackup.Request(
                                expectedVin = vehicle.vin.uppercase(),
                                region = region,
                                address = address,
                                lengthBytes = bytes,
                                diagnosticSession = session,
                                // The selected engine profile is not an observed
                                // ECU controller / firmware identity.
                                controllerLabel = null
                            )
                            withExportFolder {
                                viewModel.captureJ2534Memory("CamaroDiag_ECU_memory_${System.currentTimeMillis()}.zip", request)
                            }
                        }
                    },
                    onReadObdbSignal = { signalId, profile -> viewModel.readObdbSignal(signalId, profile) },
                    onExportPhysicalRecovery = { identity, report ->
                        withExportFolder { viewModel.exportPhysicalRecoveryInspection(identity, report) }
                    },
                    onInspectPhysicalRecoveryHistory = { identity, trees ->
                        viewModel.inspectPhysicalRecoveryHistory(identity, trees)
                    },
                    onExportPhysicalRecoveryHistory = { report ->
                        withExportFolder { viewModel.exportPhysicalRecoveryHistory(report) }
                    },
                    onInspectPhysicalRecovery = { identity ->
                        viewModel.activeAccountUid.value?.let { owner ->
                            pendingPhysicalRecovery = (owner to viewModel.exportAccountGeneration()) to identity
                            physicalRecoveryPicker.launch(null)
                        }
                    },
                    onVerifyEcuBackup = { ecuBackupPicker.launch(arrayOf("application/zip", "application/octet-stream")) },
                    onImportFile = { calibrationFilePicker.launch(arrayOf("*/*")) },
                    onImportTrace = { canTracePicker.launch(arrayOf("text/*", "text/csv", "application/vnd.ms-excel", "*/*")) },
                    onImportComparisonFile = { calibrationComparisonPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                    onPreviewPartialWrite = { start, eraseBytes, programBytes ->
                        viewModel.previewPartialCalibrationWrite(start, eraseBytes, programBytes)
                    },
                    onExportExternalDumpPair = { method, region, address ->
                        val firstPath = calibrationWorkspace.importedFilePath
                        val secondPath = calibrationWorkspace.comparisonFilePath
                        if (firstPath != null && secondPath != null) {
                            withExportFolder {
                                viewModel.exportExternalDumpPair(method, region, address, firstPath, secondPath)
                            }
                        }
                    },
                    onImportDefinitions = {
                        calibrationDefinitionsPicker.launch(arrayOf("text/*", "text/csv", "text/tab-separated-values", "*/*"))
                    },
                    onExportDefinitionTemplate = {
                        withExportFolder { viewModel.exportCalibrationDefinitionTemplate("CamaroDiag_calibration_tables_template.tsv") }
                    },
                    onSelectMap = { viewModel.selectCalibrationMap(it) },
                    onCellChange = { row, column, value -> viewModel.updateCalibrationCell(row, column, value) },
                    onApplyMap = { viewModel.applyCalibrationTableEdits() },
                    onDiscardMap = { viewModel.discardCalibrationTableChanges() },
                    onExportFile = {
                        calibrationWorkspace.importedFileName?.let { fileName ->
                            withExportFolder { viewModel.exportCalibrationFile(fileName) }
                        }
                    },
                    onClearFile = { viewModel.clearCalibrationFile() },
                    onReadFlexFuelVatCandidates = viewModel::readFlexFuelVatCandidates,
                    onCancelFlexFuelVatCandidates = viewModel::cancelFlexFuelVatCandidates,
                    canReadFlexFuelVatCandidates = viewModel.canReadFlexFuelVatCandidates(),
                    onPinFlexFuelIdentityBaseline = viewModel::pinFlexFuelIdentityBaseline,
                    onClearFlexFuelIdentityBaseline = viewModel::clearFlexFuelIdentityBaseline,
                    onPinFlexFuelOperatingSystemBaseline = viewModel::pinFlexFuelOperatingSystemBaseline,
                    onClearFlexFuelOperatingSystemBaseline = viewModel::clearFlexFuelOperatingSystemBaseline,
                    canPinFlexFuelIdentityBaseline = viewModel.canPinFlexFuelIdentityBaseline(),
                    canClearFlexFuelIdentityBaseline = viewModel.canClearFlexFuelIdentityBaseline(),
                    canPinFlexFuelOperatingSystemBaseline = viewModel.canPinFlexFuelOperatingSystemBaseline(),
                    canClearFlexFuelOperatingSystemBaseline = viewModel.canClearFlexFuelOperatingSystemBaseline()
                )
                DiagTab.GUIDE -> HardwareGuideScreen(ownerTestsAllowed,guideAssistant={
                    KnowledgeGuideAssistant(privateKnowledge?.corpus,knowledgeContext(vehicle),
                        LocalConfiguration.current.locales[0].language=="fr",ownerTestsAllowed,
                        signed=privateKnowledge?.remoteActive==true,accountUid=accountUid)
                }) { target ->
                    if (target !in setOf(DiagTab.FUNCTIONAL_TESTS, DiagTab.FIREBASE_TESTS, DiagTab.OBD_SIMULATOR) || ownerTestsAllowed) {
                        currentTab = if (!premiumAllowed && target in premiumTabs) DiagTab.LICENSE else target
                    }
                }
                DiagTab.CONTROL -> key(accountUid) {
                    // Pilotage also consumes locally retained BCM observations.
                    // Restore them independently of a visit to the odometer tab,
                    // without starting any communication or bypassing account rights.
                    LaunchedEffect(accountUid, connectionGeneration, vehicle, licenseLevel, licenseConfirmed,
                        simulationProfile, diagnosticAdmissionRevision, mileageExploreBusy) {
                        if (!mileageExploreBusy && mileageHistory.isEmpty() && mileageExploration == null)
                            viewModel.restoreMileageExploration()
                    }
                    val controlBusy = diagnosticAdmissionBlocked || isBusy || isObdScanning || functionalTests.running ||
                        mileageExploreBusy || mileageAuditBusy || liveCanMonitorState.isCapturing ||
                        liveCanMonitorState.isSendingRequest || liveCanMonitorState.isDoIpActive
                    val bodyVin=vehicle.vin.trim().uppercase(java.util.Locale.ROOT)
                    fun matchesBody(probe:MileageAuditEngine.Exploration)=
                        probe.plan.vin==bodyVin&&probe.plan.route==MileageAuditEngine.Route.BCM&&probe.plan.identityOnly
                    val activeBody=mileageExploration?.takeIf(::matchesBody)
                    val retainedBody=activeBody?:mileageHistory.filter(::matchesBody).maxByOrNull{it.startedAtMs}
                    VehicleControlsScreen(
                        vehicle = vehicle,
                        connectionGeneration = connectionGeneration,
                        busy = controlBusy,
                        standardReadAvailable = viewModel.canConsoleReadObd(),
                        ownerAllowed = ownerTestsAllowed,
                        gdsLocalAiAccountUid = if (ownerTestsAllowed && licenseConfirmed == true) accountUid else null,
                        evapAvailable = viewModel.canRunPilotageEvap(),
                        testState = functionalTests,
                        bodyRoute = viewModel.mileageRouteInventory().firstOrNull {
                            it.route == MileageAuditEngine.Route.BCM
                        },
                        bodyProbe = retainedBody,
                        bodyProbeBusy = mileageExploreBusy&&activeBody!=null,
                        // The exploration status belongs to its current route, not
                        // to a retained BCM observation from an unrelated audit.
                        bodyProbeMessage = if(activeBody!=null)mileageExploreMessage else "",
                        onStopBodyProbe = { viewModel.stopPilotageBodyProbe(connectionGeneration, vehicle) },
                        onStopBlockingConsole=stopBlockingConsole,
                        onOpenAdapter = { currentTab = DiagTab.ADAPTER },
                        onOpenVehicle = { currentTab = DiagTab.SETUP },
                        onOpenModules = { currentTab = DiagTab.MODULES },
                        onOpenScan = { currentTab = DiagTab.OBD_SCAN },
                        onOpenFunctionalTests = { currentTab = DiagTab.FUNCTIONAL_TESTS },
                        onScan = viewModel::runFullObdScan,
                        scanReport = obdScanReport,
                        scanMessage = obdScanMessage,
                        scanRunning = isObdScanning,
                        onStopScan = when {
                            functionalTests.running && isObdScanning &&
                                functionalTests.context?.transport == "NATIVE_USB_CU1" -> viewModel::cancelFunctionalTests
                            viewModel.canStopFullObdScan() -> viewModel::stopFullObdScan
                            else -> null
                        },
                        onOpenDtcs = { currentTab = DiagTab.DTCS },
                        controlTraceReport = calibrationWorkspace.canTraceReport,
                        controlTraceBusy = calibrationWorkspace.isTraceAnalyzing,
                        controlTraceMessage = calibrationWorkspace.traceMessage,
                        onImportControlTrace = { canTracePicker.launch(arrayOf("text/*", "text/csv", "application/vnd.ms-excel", "*/*")) },
                        onProbeBody = viewModel::probePilotageBody,
                        onRunEvap = viewModel::runFunctionalEvapTest,
                        onStopEvap = viewModel::cancelFunctionalTests,
                        onExportTest = { withExportFolder { viewModel.exportFunctionalTests("CamaroDiag_pilotage_" + System.currentTimeMillis() + ".json") } }
                    )
                }
                DiagTab.SETTINGS -> SettingsScreen(
                    lang = lang,
                    units = units,
                    vehicle = vehicle,
                    adapter = adapter,
                    lastConnectionProfile = lastConnectionProfile,
                    sessions = savedSessions,
                    onLang = { viewModel.setLanguage(it) },
                    followSystemLanguage = followSystemLanguage,
                    onFollowSystemLanguage = { viewModel.setFollowSystemLanguage(systemLocale) },
                    onUnits = { viewModel.setUnitSystem(it) },
                    onDeleteSession = { viewModel.deleteSavedSession(it) },
                    onOpenVehicle = { currentTab = DiagTab.SETUP },
                    onOpenAdapter = { currentTab = DiagTab.ADAPTER }
                )
            }
            }
        }
    }
}

@Composable
fun VehicleSetupScreen(
    vehicle: VehicleProfile,
    savedVehicles: List<SavedVehicleProfile>,
    legacyVehicleImportAvailable: Boolean,
    selectedSavedVehicleId: String?,
    onChange: (Int, CamaroEngine, TransmissionType, MarketRegion) -> Unit,
    onVinChange: (String) -> Unit,
    onCaptureVinPhoto: () -> Unit,
    onSaveVehicle: (String) -> Unit,
    onImportLegacyVehicles: () -> Unit,
    onLoadSavedVehicle: (String) -> Unit,
    onDeleteSavedVehicle: (String) -> Unit
) {
    var savedVehicleName by remember { mutableStateOf("") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            SectionTitle(stringResource(R.string.vehicle_setup_header))
            Text("CHEVROLET CAMARO • ${localizedGenerationName(vehicle.generation).uppercase()} • ${vehicle.modelYear}", color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.vehicle_generation), color = TextMuted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CamaroGeneration.entries.forEach { gen ->
                            FilterChip(selected = vehicle.generation == gen, onClick = {
                                val year = if (gen == CamaroGeneration.GEN5) 2015 else 2016
                                onChange(year, vehicle.engine, vehicle.transmission, vehicle.market)
                            }, label = { Text(stringResource(R.string.vehicle_generation_label, if (gen == CamaroGeneration.GEN5) 5 else 6)) })
                        }
                    }
                    Text(stringResource(R.string.vehicle_model_year), color = TextMuted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        (2010..2024).forEach { yr ->
                            FilterChip(
                                selected = vehicle.modelYear == yr,
                                onClick = { onChange(yr, vehicle.engine, vehicle.transmission, vehicle.market) },
                                label = { Text("$yr") }
                            )
                        }
                    }

                    Text(stringResource(R.string.vehicle_engine), color = TextMuted, fontSize = 13.sp)
                    CamaroEngine.entries.filter { vehicle.modelYear in it.years }.forEach { eng ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChange(vehicle.modelYear, eng, vehicle.transmission, vehicle.market) }
                                .background(if (vehicle.engine == eng) SurfaceElevated else Color.Transparent, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("${eng.rpo} — ${localizedEngineName(eng)}", fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.vehicle_ecm_label, eng.ecmType), fontSize = 12.sp, color = CamaroBlue)
                            }
                            if (vehicle.engine == eng) Icon(Icons.Default.CheckCircle, null, tint = CamaroAmber)
                        }
                    }

                    Text(stringResource(R.string.vehicle_transmission), color = TextMuted, fontSize = 13.sp)
                    TransmissionType.entries.forEach { tr ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChange(vehicle.modelYear, vehicle.engine, tr, vehicle.market) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = vehicle.transmission == tr, onClick = { onChange(vehicle.modelYear, vehicle.engine, tr, vehicle.market) })
                            Text(localizedTransmissionName(tr))
                        }
                    }

                    Text(stringResource(R.string.vehicle_market_region), color = TextMuted, fontSize = 13.sp)
                    MarketRegion.entries.forEach { mk ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onChange(vehicle.modelYear, vehicle.engine, vehicle.transmission, mk) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = vehicle.market == mk, onClick = { onChange(vehicle.modelYear, vehicle.engine, vehicle.transmission, mk) })
                            Text(localizedMarketName(mk))
                        }
                    }
                    Text(stringResource(R.string.vehicle_vin), color = TextMuted, fontSize = 13.sp)
                    OutlinedTextField(
                        value = vehicle.vin,
                        onValueChange = onVinChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.vehicle_vin_placeholder)) },
                        supportingText = { Text(stringResource(R.string.vehicle_vin_hint)) }
                    )
                    OutlinedButton(
                        onClick = onCaptureVinPhoto,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.vin_photo_capture))
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.saved_vehicle_profiles_title), color = CamaroAmber, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = savedVehicleName,
                        onValueChange = { savedVehicleName = it.take(60) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.saved_vehicle_name_label)) },
                        placeholder = { Text(stringResource(R.string.saved_vehicle_name_placeholder)) }
                    )
                    Button(
                        onClick = {
                            val defaultName = "${vehicle.modelYear} Camaro ${vehicle.engine.rpo}"
                            onSaveVehicle(savedVehicleName.ifBlank { defaultName })
                            savedVehicleName = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.saved_vehicle_save_current))
                    }
                    if (legacyVehicleImportAvailable) {
                        OutlinedButton(onClick = onImportLegacyVehicles, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.saved_vehicle_import_legacy))
                        }
                    }
                    if (savedVehicles.isEmpty()) {
                        Text(stringResource(R.string.saved_vehicle_empty), color = TextMuted, fontSize = 12.sp)
                    } else {
                        savedVehicles.forEach { saved ->
                            HorizontalDivider(color = TextMuted.copy(alpha = .2f))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        saved.name,
                                        color = if (saved.id == selectedSavedVehicleId) CamaroAmber else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (saved.id == selectedSavedVehicleId) {
                                        Text(stringResource(R.string.saved_vehicle_current), color = OkGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(
                                    "${saved.vehicle.modelYear} • ${saved.vehicle.engine.rpo} • ${saved.vehicle.transmission.code} • ${saved.vehicle.market.code}",
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                                Text(
                                    stringResource(R.string.session_vin_label, saved.vehicle.vin.ifBlank { "—" }),
                                    color = TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                                if (saved.requiresReview) {
                                    Text(stringResource(R.string.saved_vehicle_requires_review), color = CamaroAmber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { onLoadSavedVehicle(saved.id) }, modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.saved_vehicle_load))
                                    }
                                    TextButton(onClick = { onDeleteSavedVehicle(saved.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = null, tint = WarnRed)
                                        Text(stringResource(R.string.saved_vehicle_delete), color = WarnRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdapterScreen(
    adapter: AdapterCapabilities,
    isJ2534BridgeConnected: Boolean,
    isBusy: Boolean,
    pairedDevices: List<Pair<String, String>>,
    errorMsg: String?,
    onRefreshDevices: () -> Unit,
    onConnectMac: (String) -> Unit,
    onSelectSim: (String) -> Unit,
    usbDevices: List<String>,
    onRefreshUsb: () -> Unit,
    onConnectUsb: (String) -> Unit,
    onDisconnectAdapter: () -> Unit,
    onConnectWifi: (String, Int) -> Unit,
    onDiscoverConnector: ((String) -> Unit)? = null,
    onDiscoverBinaryConnector: ((String) -> Unit)? = null
) {
    var wifiHost by remember { mutableStateOf("192.168.0.10") }
    var wifiPort by remember { mutableStateOf("35000") }
    val vxdiagProfiles = remember { VxdiagProfiles.all() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionTitle(stringResource(R.string.adapter_section_title))
            if (isBusy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.connection_busy), color = TextMuted, fontSize = 12.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when {
                            isJ2534BridgeConnected -> stringResource(R.string.adapter_j2534_bridge_connected)
                            adapter.tier == AdapterTier.DISCONNECTED -> stringResource(R.string.adapter_tier_disconnected)
                            else -> adapter.deviceName
                        },
                        fontWeight = FontWeight.Bold, color = CamaroAmber, fontSize = 16.sp
                    )
                    if (!isJ2534BridgeConnected && adapter.tier != AdapterTier.DISCONNECTED) {
                        Text(localizedAdapterTierName(adapter.tier), fontSize = 13.sp)
                    }
                    if (isJ2534BridgeConnected || adapter.tier != AdapterTier.DISCONNECTED) {
                        OutlinedButton(
                            onClick = onDisconnectAdapter,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.adapter_disconnect_label))
                        }
                    }
                    if (isJ2534BridgeConnected) {
                        Text(
                            stringResource(R.string.adapter_j2534_capabilities_guidance),
                            fontSize = 12.sp, color = TextMuted
                        )
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AdapterCapabilityLine(stringResource(R.string.adapter_can_headers), adapter.supportsCanHeaders)
                            AdapterCapabilityLine(stringResource(R.string.adapter_can_tx_label), adapter.supportsCanTransmit)
                            AdapterCapabilityLine(stringResource(R.string.swcan_wiring_verified), adapter.supportsSwCan)
                            AdapterCapabilityLine(stringResource(R.string.long_response_mode), adapter.supportsLongFrames)
                        }
                    }
                    if (adapter.acceptedElmProtocols.isNotEmpty()) {
                        val names = adapter.acceptedElmProtocols.sorted().mapNotNull { number ->
                            when (number) {
                                1 -> "J1850 PWM"
                                2 -> "J1850 VPW"
                                3 -> "ISO 9141-2"
                                4 -> "KWP2000 5-baud"
                                5 -> "KWP2000 fast init"
                                6 -> "CAN 11-bit / 500k"
                                7 -> "CAN 29-bit / 500k"
                                8 -> "CAN 11-bit / 250k"
                                9 -> "CAN 29-bit / 250k"
                                10 -> "J1939"
                                else -> null
                            }
                        }
                        Text(stringResource(R.string.adapter_config_accepted, names.joinToString(", ")),
                            fontSize = 11.sp, color = TextMuted)
                    }
                    // if (adapter.rawProbeLog.isNotEmpty()) {
                    //     Spacer(Modifier.height(6.dp))
                    //     adapter.rawProbeLog.forEach { line ->
                    //         Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextMuted)
                    //     }
                    // }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.paired_bluetooth_devices), fontWeight = FontWeight.Bold)
                TextButton(onClick = onRefreshDevices, enabled = !isBusy) { Text(stringResource(R.string.common_refresh)) }
            }
            if (pairedDevices.isEmpty()) {
                Text(
                    stringResource(R.string.adapter_none_detected),
                    color = TextMuted, fontSize = 13.sp
                )
            } else {
                pairedDevices.forEach { (name, mac) ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(enabled = !isBusy) { onConnectMac(mac) },
                        colors = CardDefaults.cardColors(containerColor = SurfaceElevated)
                    ) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(name, fontWeight = FontWeight.SemiBold)
                                Text(mac, fontSize = 12.sp, color = TextMuted, fontFamily = FontFamily.Monospace)
                            }
                            Text(stringResource(R.string.common_connect), color = CamaroBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            errorMsg?.let { Text(it, color = WarnRed, fontSize = 12.sp) }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.usb_connection_title), fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.usb_devices_detected), modifier = Modifier.weight(1f))
                        TextButton(onClick = onRefreshUsb, enabled = !isBusy) { Text(stringResource(R.string.common_refresh)) }
                    }
                    if (usbDevices.isEmpty()) Text(stringResource(R.string.usb_none_detected), color = TextMuted)
                    usbDevices.forEach { label ->
                        val kklOnly = com.camarodiag.gen5.data.obd.CamaroDiagConnectorDiscovery.isLegacyKklUsbLabel(label)
                        if (kklOnly) {
                            Text(label, fontSize = 12.sp)
                            Text(stringResource(R.string.status_not_verified), fontSize = 11.sp, color = TextMuted)
                        }
                        if (!kklOnly && (!label.contains("CamaroDiagConnectors", ignoreCase = true) || onDiscoverConnector == null)) {
                            OutlinedButton(onClick = { onConnectUsb(label) }, enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.adapter_connect_label, label))
                            }
                        }
                        if (!kklOnly && label.contains("CamaroDiagConnectors", ignoreCase = true) && onDiscoverConnector != null) {
                            OutlinedButton(onClick = { onDiscoverConnector(label) }, enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    Text("CamaroDiagConnectors • USB ASCII")
                                    Text(label, fontSize = 11.sp)
                                    Text(stringResource(R.string.adapter_discovery_only), fontSize = 11.sp, color = TextMuted)
                                }
                            }
                        }
                        if (!kklOnly && label.contains("CamaroDiagConnectors", ignoreCase = true) && onDiscoverBinaryConnector != null) {
                            OutlinedButton(onClick = { onDiscoverBinaryConnector(label) }, enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth()) {
                                Column {
                                    Text("CamaroDiagConnectors • USB CD/1")
                                    Text(label, fontSize = 11.sp)
                                    Text(stringResource(R.string.adapter_discovery_only), fontSize = 11.sp, color = TextMuted)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = TextMuted.copy(alpha = .25f))
                    Text(stringResource(R.string.wifi_connection_title), fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = wifiHost, onValueChange = { wifiHost = it }, label = { Text(stringResource(R.string.adapter_ip_address)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = wifiPort, onValueChange = { wifiPort = it.filter(Char::isDigit).take(5) }, label = { Text(stringResource(R.string.adapter_tcp_port)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { onConnectWifi(wifiHost, wifiPort.toIntOrNull() ?: 35000) }, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.adapter_connect_wifi)) }
                    Text(stringResource(R.string.adapter_vxdiag_android_limit), color = TextMuted, fontSize = 12.sp)
                }
            }
        }
        item {
            Text(stringResource(R.string.adapter_vxdiag_profiles), fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.adapter_vxdiag_profiles_hint),
                color = TextMuted,
                fontSize = 11.sp
            )
            vxdiagProfiles.forEach { profile ->
                Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(profile.label, color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                stringResource(R.string.adapter_discovery_only),
                                color = WarnRed,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(profile.protocols.joinToString(" • ") { it.name }, color = TextMuted, fontSize = 10.sp)
                        Text(
                            stringResource(R.string.adapter_hardware_profile_only),
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.adapter_simulation_profiles), fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onSelectSim("MX_PLUS") }, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) { Text("OBDLink MX+") }
                OutlinedButton(onClick = { onSelectSim("ELM_15") }, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) { Text("ELM327 v1.5") }
                OutlinedButton(onClick = { onSelectSim("CLONE") }, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.adapter_tier_clone_elm)) }
            }
        }
    }
}


@Composable
private fun localizedVehicleControlTitle(id: VehicleControlId): String = when (id) {
    VehicleControlId.WINDOWS -> stringResource(R.string.control_windows_title)
    VehicleControlId.SUNROOF -> stringResource(R.string.control_sunroof_title)
    VehicleControlId.DOOR_LOCKS -> stringResource(R.string.control_door_locks_title)
    VehicleControlId.LIGHTS -> stringResource(R.string.control_lights_title)
    VehicleControlId.HORN -> stringResource(R.string.control_horn_title)
    VehicleControlId.MIRRORS -> stringResource(R.string.control_mirrors_title)
    VehicleControlId.TRUNK -> stringResource(R.string.control_trunk_title)
    VehicleControlId.REMOTE_START -> stringResource(R.string.control_remote_start_title)
    // Climate titles are provided by the versioned vehicle control catalog,
    // not by these legacy body-only string lookups.
    else -> id.name
}

@Composable
private fun localizedVehicleControlExplanation(id: VehicleControlId): String = when (id) {
    VehicleControlId.WINDOWS -> stringResource(R.string.control_windows_explanation)
    VehicleControlId.SUNROOF -> stringResource(R.string.control_sunroof_explanation)
    VehicleControlId.DOOR_LOCKS -> stringResource(R.string.control_door_locks_explanation)
    VehicleControlId.LIGHTS -> stringResource(R.string.control_lights_explanation)
    VehicleControlId.HORN -> stringResource(R.string.control_horn_explanation)
    VehicleControlId.MIRRORS -> stringResource(R.string.control_mirrors_explanation)
    VehicleControlId.TRUNK -> stringResource(R.string.control_trunk_explanation)
    VehicleControlId.REMOTE_START -> stringResource(R.string.control_remote_start_explanation)
    else -> id.name
}

@Composable
private fun localizedModuleName(module: EcuModule): String = when (module.id) {
    "ECM" -> stringResource(R.string.module_ecm_name)
    "TCM" -> stringResource(R.string.module_tcm_name)
    "BCM" -> stringResource(R.string.module_bcm_name)
    "IPC" -> stringResource(R.string.module_ipc_name)
    "EBCM" -> stringResource(R.string.module_ebcm_name)
    "SDM" -> stringResource(R.string.module_sdm_name)
    else -> module.shortName
}

@Composable
private fun localizedModuleNotes(module: EcuModule): String {
    val notes = module.notesEn
    return when (module.id) {
        "ECM" -> when {
            notes.startsWith("Observed 7E8") -> stringResource(R.string.module_note_ecm_obd_detected)
            notes.startsWith("No standard OBD 7E8") -> stringResource(R.string.module_note_ecm_obd_missing)
            else -> stringResource(R.string.module_note_ecm)
        }
        "TCM" -> if (notes.contains("not assumed from Gen 5")) stringResource(R.string.module_note_tcm_gen6) else stringResource(R.string.module_note_tcm_gen5)
        "BCM" -> when {
            notes.contains("020I") -> stringResource(R.string.module_note_bcm_gen5)
            notes.contains("020M") -> stringResource(R.string.module_note_bcm_gen6_to2018)
            else -> stringResource(R.string.module_note_bcm_2019)
        }
        "IPC" -> if (notes.startsWith("Secondary odometer")) stringResource(R.string.module_note_ipc_gen6) else stringResource(R.string.module_note_ipc_gen5)
        "EBCM" -> if (notes.startsWith("Enhanced module")) stringResource(R.string.module_note_ebcm_gen6) else stringResource(R.string.module_note_ebcm_gen5)
        "SDM" -> stringResource(R.string.module_note_sdm)
        else -> stringResource(R.string.module_note_unavailable)
    }
}

private fun remoteStartBlockerResourceId(index: Int): Int = when (index) {
    0 -> R.string.remote_start_blocker_gear
    1 -> R.string.remote_start_blocker_hood
    2 -> R.string.remote_start_blocker_locks
    3 -> R.string.remote_start_blocker_hazards
    4 -> R.string.remote_start_blocker_theft
    5 -> R.string.remote_start_blocker_faults
    6 -> R.string.remote_start_blocker_stationary
    7 -> R.string.remote_start_blocker_equipment
    else -> R.string.control_blocked
}

@Composable
fun VehicleControlsScreen(
    vehicle: VehicleProfile,
    connectionGeneration: Long,
    busy: Boolean,
    standardReadAvailable: Boolean,
    ownerAllowed: Boolean,
    gdsLocalAiAccountUid: String?,
    evapAvailable: Boolean,
    testState: FunctionalTestState,
    bodyRoute: MileageAuditEngine.RouteInventoryEntry?,
    bodyProbe: MileageAuditEngine.Exploration?,
    bodyProbeBusy: Boolean,
    bodyProbeMessage: String,
    onStopBodyProbe: () -> Unit,
    onOpenAdapter: () -> Unit,
    onOpenVehicle: () -> Unit,
    onOpenModules: () -> Unit,
    onOpenScan: () -> Unit,
    onOpenFunctionalTests: () -> Unit,
    onScan: () -> Unit,
    scanReport: com.camarodiag.gen5.data.obd.ObdScanReport?,
    scanMessage: String?,
    scanRunning: Boolean,
    onStopScan: (() -> Unit)?,
    onOpenDtcs: () -> Unit,
    onProbeBody: (Long, VehicleProfile) -> String?,
    onRunEvap: (EcuWriteConsentFlow.Approval, Long, VehicleProfile) -> Unit,
    onStopEvap: () -> Unit,
    onExportTest: () -> Unit,
    onStopBlockingConsole:(()->Unit)?=null,
    controlTraceReport: com.camarodiag.gen5.data.obd.CanTraceAnalysisReport? = null,
    controlTraceBusy: Boolean = false,
    controlTraceMessage: String = "",
    onImportControlTrace: (() -> Unit)? = null,
    // A real physical actuator callback is only supplied after a signed,
    // exact VIN/module/OS control profile, transport and restoration have
    // been validated. No candidate GDS2 label or imported trace grants it.
    onExecuteVehicleControl: ((VehicleControlId) -> Unit)? = null,
    qualifiedVehicleControlIds: Set<VehicleControlId> = emptySet()
) {
    val french = LocalConfiguration.current.locales[0].language == "fr"
    val validVin = vehicle.vin.trim().uppercase(java.util.Locale.ROOT).matches(Regex("[A-HJ-NPR-Z0-9]{17}"))
    val camaro2012Body = vehicle.modelYear == 2012 &&
        com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(vehicle.vin) &&
        com.camarodiag.gen5.domain.model.VehicleVinMatcher.modelYearFromVin(vehicle.vin) == 2012
    val bodyAvailable = camaro2012Body && validVin &&
        bodyRoute?.availability == MileageAuditEngine.RouteAvailability.AVAILABLE
    val admittedClimateActions = if (onExecuteVehicleControl != null && ownerAllowed && validVin && camaro2012Body)
        qualifiedVehicleControlIds else emptySet()
    val capabilities = remember(vehicle, admittedClimateActions) {
        VehicleControlCatalog().forVehicle(vehicle, admittedClimateActions)
    }
    var pendingClimateControl by remember(connectionGeneration, vehicle) {
        mutableStateOf<VehicleControlId?>(null)
    }
    var climateConfirmationStage by remember(connectionGeneration, vehicle) { mutableStateOf(0) }
    fun clearClimateConfirmation() {
        pendingClimateControl = null
        climateConfirmationStage = 0
    }
    var pendingBodyProbe by remember(connectionGeneration, vehicle) { mutableStateOf(false) }
    var bodyRequestedAt by remember(connectionGeneration, vehicle) { mutableStateOf<Long?>(null) }
    var bodyAdmissionError by remember(connectionGeneration, vehicle) { mutableStateOf<String?>(null) }
    var pendingEvap by remember(connectionGeneration, vehicle) {
        mutableStateOf<EcuWriteConsentFlow.Step?>(null)
    }
    LaunchedEffect(bodyAvailable, busy) {
        if (!bodyAvailable || busy) pendingBodyProbe = false
    }
    LaunchedEffect(evapAvailable, busy, ownerAllowed, validVin) {
        if (!evapAvailable || busy || !ownerAllowed || !validVin) pendingEvap = null
    }
    LaunchedEffect(busy, ownerAllowed, validVin, camaro2012Body, admittedClimateActions) {
        if (busy || !ownerAllowed || !validVin || !camaro2012Body ||
            pendingClimateControl !in admittedClimateActions) {
            clearClimateConfirmation()
        }
    }
    pendingClimateControl?.let { action ->
        val capability = capabilities.firstOrNull {
            it.id == action && it.group == VehicleControlGroup.CLIMATE
        }
        val allowed = capability?.availability == ControlAvailability.AVAILABLE &&
            action in qualifiedVehicleControlIds && onExecuteVehicleControl != null &&
            ownerAllowed && validVin && camaro2012Body && !busy
        AlertDialog(
            onDismissRequest = { clearClimateConfirmation() },
            title = { Text(if (french) "Commande physique de climatisation"
                else "Physical HVAC control") },
            text = { Text(if (climateConfirmationStage == 0) {
                if (french)
                    "Le véhicule doit être immobilisé. Confirmez le module, le mode de ventilation actuel et la sécurité de l'action."
                else
                    "The vehicle must be stationary. Confirm the module, current airflow mode and action safety."
            } else {
                (if (french) "Confirmer la commande réelle : " else "Confirm real actuator command: ") +
                    (if (french) capability?.titleFr else capability?.titleEn).orEmpty()
            }) },
            confirmButton = { TextButton(enabled = allowed, onClick = {
                if (!allowed) clearClimateConfirmation()
                else if (climateConfirmationStage == 0) climateConfirmationStage = 1
                else {
                    clearClimateConfirmation()
                    // The linked controller must independently recheck the
                    // physical identity, live state, permission and transport.
                    onExecuteVehicleControl?.invoke(action)
                }
            }) { Text(if (french) "Confirmer" else "Confirm") } },
            dismissButton = { TextButton(onClick = { clearClimateConfirmation() }) {
                Text(if (french) "Annuler" else "Cancel")
            } }
        )
    }
    if (pendingBodyProbe) {
        AlertDialog(
            onDismissRequest = { pendingBodyProbe = false },
            title = { Text(stringResource(R.string.control_bcm_probe)) },
            text = { Text(stringResource(R.string.control_bcm_confirm)) },
            confirmButton = { TextButton(onClick = {
                pendingBodyProbe = false
                if (bodyAvailable && !busy) {
                    bodyRequestedAt = System.currentTimeMillis()
                    bodyAdmissionError = onProbeBody(connectionGeneration, vehicle)
                    if (bodyAdmissionError != null) bodyRequestedAt = null
                }
            }) { Text(stringResource(R.string.functional_evap_ok)) } },
            dismissButton = { TextButton(onClick = { pendingBodyProbe = false }) {
                Text(stringResource(R.string.functional_evap_cancel))
            } }
        )
    }
    pendingEvap?.let { step ->
        val warning = step == EcuWriteConsentFlow.Step.WARNING
        AlertDialog(
            onDismissRequest = { pendingEvap = null },
            title = { Text(stringResource(R.string.functional_evap_run)) },
            text = { Text(if (warning) stringResource(R.string.functional_evap_warning)
                else stringResource(R.string.functional_evap_confirm, vehicle.vin)) },
            confirmButton = { TextButton(onClick = {
                if (!evapAvailable || busy || !ownerAllowed || !validVin) pendingEvap = null
                else if (warning) pendingEvap = EcuWriteConsentFlow.afterWarningOk(step)
                else {
                    pendingEvap = null
                    EcuWriteConsentFlow.approvalForContext(step, true, connectionGeneration,
                        connectionGeneration, true)?.let { onRunEvap(it, connectionGeneration, vehicle) }
                }
            }) { Text(stringResource(if (warning) R.string.functional_evap_ok else R.string.functional_evap_yes)) } },
            dismissButton = { TextButton(onClick = { pendingEvap = null }) {
                Text(stringResource(if (warning) R.string.functional_evap_cancel else R.string.functional_evap_no))
            } }
        )
    }
    val currentEvap = testState.takeIf { ownerAllowed && it.evapCampaign &&
        it.context?.let { context -> context.connectionGeneration == connectionGeneration &&
            context.selectedVin == vehicle.vin } == true }
    val currentBody = bodyProbe?.takeIf { probe ->
        probe.plan.vin == vehicle.vin.trim().uppercase(java.util.Locale.ROOT) && probe.plan.route == MileageAuditEngine.Route.BCM &&
            probe.plan.identityOnly
    }
    val remoteStartAssessment = remember(vehicle) {
        RemoteStartSafetyGate.assess(
            RemoteStartConditions(
                gear = VehicleGear.UNKNOWN,
                hoodClosed = VehicleSignal.UNKNOWN,
                doorsLocked = VehicleSignal.UNKNOWN,
                hazardsOff = VehicleSignal.UNKNOWN,
                theftSystemReady = VehicleSignal.UNKNOWN,
                criticalFaultsAbsent = VehicleSignal.UNKNOWN,
                vehicleStationary = VehicleSignal.UNKNOWN,
                oemRemoteStartEquipped = VehicleSignal.UNKNOWN
            )
        )
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            SectionTitle(stringResource(R.string.control_vehicle_title))
            Text(stringResource(R.string.control_vehicle_label, vehicle.modelYear, localizedGenerationName(vehicle.generation), vehicle.engine.rpo), color = CamaroAmber)
            Text(stringResource(R.string.control_gm_body_notice), color = TextMuted, fontSize = 12.sp)
            Text(stringResource(R.string.pilotage_gds2_definition_not_action),
                color = TextMuted, fontSize = 12.sp)
            if(busy) Text(stringResource(R.string.can_sniffer_busy),color=TextMuted,fontSize=12.sp)
            onStopBlockingConsole?.let { stop ->
                OutlinedButton(onClick=stop,modifier=Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.can_stop_blocking_capture))
                }
            }
        }
        if (onImportControlTrace != null) item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.control_trace_title), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.control_trace_warning), color = TextMuted, fontSize = 12.sp)
                    OutlinedButton(onClick = onImportControlTrace, enabled = !controlTraceBusy,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.control_trace_import)) }
                    if (controlTraceBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (controlTraceMessage.isNotBlank()) Text(controlTraceMessage, color = TextMuted, fontSize = 12.sp)
                    controlTraceReport?.takeUnless { controlTraceBusy }?.let {
                        CanTraceControlEvidencePanel(it)
                        GmlanTraceReviewPanel(it, localAiAccountUid = gdsLocalAiAccountUid)
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.control_diagnostics_title), fontWeight = FontWeight.Bold)
                    Text(stringResource(if (standardReadAvailable) R.string.control_read_channel_ready
                        else R.string.control_read_channel_missing), fontSize = 12.sp)
                    Button(onClick = onScan, enabled = standardReadAvailable && !busy,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.obd_run_full_scan))
                    }
                    if (scanRunning) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        if (onStopScan != null) OutlinedButton(onClick = onStopScan, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.can_sniffer_stop))
                        }
                    }
                    scanMessage?.let { Text(it, color = TextMuted, fontSize = 12.sp) }
                    scanReport?.takeUnless { scanRunning }?.let { report ->
                        val simulated = report.adapterInfo["IDENTIFICATION"].orEmpty().contains("SIMULATED", ignoreCase = true)
                        val scopeNotice = when {
                            simulated -> stringResource(R.string.obd_offline_simulation_notice)
                            report.nativeUsbEvidence != null -> stringResource(R.string.functional_native_usb_scan_scope)
                            report.physicalCanResponder != null -> stringResource(R.string.obd_physical_can_scope,
                                report.physicalCanResponder.orEmpty())
                            else -> stringResource(R.string.obd_real_scan_scope)
                        }
                        Text(scopeNotice, color = if (simulated) CamaroAmber else TextMuted, fontSize = 11.sp)
                        Text(stringResource(R.string.control_scan_responders,
                            report.respondingEcuAddresses.distinct().sorted().joinToString(", ").ifBlank { "—" }), fontSize = 12.sp)
                        Text(stringResource(R.string.control_scan_pids, report.supportedPids.size), fontSize = 12.sp)
                        if (report.pidInventoryComplete != true || report.pidAttributionIncomplete) {
                            Text(if (french) "Inventaire PID partiel ou attribution ECU incomplète : le nombre affiché est observé, pas exhaustif."
                                else "Partial PID inventory or incomplete ECU attribution: the displayed count is observed, not exhaustive.",
                                color = CamaroAmber, fontSize = 12.sp)
                        }
                        for ((mode, label, count) in listOf(
                            Triple(3, R.string.obd_confirmed, report.confirmedDtcs.size),
                            Triple(7, R.string.obd_pending, report.pendingDtcs.size),
                            Triple(10, R.string.obd_permanent, report.permanentDtcs.size))) {
                            val value = if (mode in report.unverifiedDtcModes)
                                stringResource(R.string.obd_not_available) else count.toString()
                            Text(stringResource(R.string.control_scan_dtc_count, stringResource(label), value), fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onOpenDtcs, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.tab_dtcs))
                        }
                    }
                    OutlinedButton(onClick = onOpenScan, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.control_open_scan))
                    }
                    OutlinedButton(onClick = onOpenAdapter, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.control_open_adapter))
                    }
                    OutlinedButton(onClick = onOpenModules, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.control_open_modules))
                    }
                    if (ownerAllowed) OutlinedButton(onClick = onOpenFunctionalTests,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.tab_functional_tests))
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.control_bcm_probe), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.control_bcm_probe_notice), fontSize = 12.sp, color = TextMuted)
                    if (vehicle.modelYear != 2012) Text(stringResource(R.string.mileage_route_2012_only), fontSize = 12.sp)
                    else if (bodyRoute == null) Text(stringResource(R.string.control_body_route_unavailable),
                        fontSize = 12.sp, color = CamaroAmber)
                    else {
                        Text(mileageRouteAvailabilityLabel(bodyRoute.availability), fontSize = 12.sp)
                        MileageRouteAttemptDetails(bodyRoute.lastAttempt)
                    }
                    if (!validVin) Text(stringResource(R.string.control_body_vin_required),
                        color = CamaroAmber, fontSize = 12.sp)
                    else if (!camaro2012Body) Text(stringResource(R.string.control_body_profile_mismatch),
                        color = CamaroAmber, fontSize = 12.sp)
                    if (!validVin || !camaro2012Body) OutlinedButton(onClick=onOpenVehicle,
                        modifier=Modifier.fillMaxWidth()) { Text(stringResource(R.string.tab_vehicle)) }
                    if (busy) Text(stringResource(R.string.can_sniffer_busy), color = TextMuted, fontSize = 12.sp)
                    Button(onClick = { pendingBodyProbe = true }, enabled = bodyAvailable && !busy,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.control_bcm_probe)) }
                    if (bodyProbeBusy) {
                        Text(stringResource(R.string.mileage_audit_running))
                        OutlinedButton(onClick = onStopBodyProbe, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.can_sniffer_stop))
                        }
                    }
                    val requestedBody=bodyRequestedAt?.let{requested->
                        currentBody?.startedAtMs?.let{it>=requested}==true
                    }==true
                    bodyAdmissionError?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = CamaroAmber, fontSize = 12.sp)
                    }
                    if ((bodyProbeBusy || requestedBody) && bodyProbeMessage.isNotBlank())
                        Text(bodyProbeMessage, color = TextMuted, fontSize = 12.sp)
                    if(bodyRequestedAt!=null&&!bodyProbeBusy&&!requestedBody)
                        Text(if(french)"Aucune nouvelle observation BCM disponible. Vérifiez la liaison et relancez le contrôle."
                            else "No new BCM observation available. Check the connection and retry the probe.",
                            color=TextMuted,fontSize=12.sp)
                    currentBody?.let { probe ->
                        if (!bodyProbeBusy && bodyRequestedAt?.let { probe.startedAtMs >= it } != true) {
                            Text(if (french) "Dernière observation conservée — pas une nouvelle lecture." else
                                "Last retained observation — not a new read.", color = TextMuted, fontSize = 12.sp)
                        }
                        Text(stringResource(if (probe.identityConflict) R.string.control_bcm_conflict
                            else if (probe.vinRechecked) R.string.control_bcm_identity_rechecked
                            else R.string.control_bcm_identity_unverified), fontSize = 12.sp)
                        Text(probe.stopReason ?: if (probe.completed) "COMPLETE"
                            else if (bodyProbeBusy) "RUNNING"
                            else if (french) "Observation interrompue / incomplète" else "Interrupted / incomplete observation",
                            fontSize = 12.sp)
                        probe.context.forEach { row ->
                            Text("${row.requestHex} · ${row.status} · ${row.responseHex.orEmpty().take(96)}",
                                fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        if (ownerAllowed) item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.functional_evap_run), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.control_evap_notice), fontSize = 12.sp, color = TextMuted)
                    if (!validVin) Text(stringResource(R.string.control_body_vin_required), color = CamaroAmber, fontSize = 12.sp)
                    if (!evapAvailable) Text(if (french) "Test indisponible : vérifiez la liaison compatible et l'absence d'une autre opération." else "Test unavailable: check the compatible connection and that no other operation is running.",
                        color = CamaroAmber, fontSize = 12.sp)
                    Button(onClick = { pendingEvap = EcuWriteConsentFlow.Step.WARNING },
                        enabled = evapAvailable && validVin && !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.functional_evap_run))
                    }
                    if (currentEvap?.running == true) {
                        CircularProgressIndicator()
                        OutlinedButton(onClick = onStopEvap, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.can_sniffer_stop))
                        }
                    }
                    currentEvap?.error?.let { Text(it, color = WarnRed, fontSize = 12.sp) }
                    currentEvap?.checks?.forEach { check ->
                        Text(if (french) check.labelFr else check.labelEn, fontWeight = FontWeight.SemiBold)
                        Text(if (french) check.detailFr else check.detailEn, fontSize = 12.sp)
                    }
                    if (currentEvap?.canExport == true) OutlinedButton(onClick = onExportTest,
                        modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.control_export_test)) }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (french) "Chauffage, climatisation et désembuage"
                        else "Heating, air conditioning and defogging",
                        fontWeight = FontWeight.Bold)
                    Text(if (french)
                        "Commandes physiques du module HVAC, du circuit de dégivrage arrière et des sièges chauffants si équipés. Les boutons ne transmettent rien tant que le profil constructeur et le retour à l'état normal ne sont pas qualifiés."
                        else
                        "Physical HVAC, rear-defogger and optional heated-seat controls. Buttons cannot transmit until the OEM actuator profile and return-to-normal are qualified.",
                        fontSize = 12.sp, color = TextMuted)
                    for (capability in capabilities.filter { it.group == VehicleControlGroup.CLIMATE }) {
                        val target = when(capability.target) {
                            VehicleControlTarget.HVAC -> "HVAC"
                            VehicleControlTarget.BCM -> "BCM"
                            VehicleControlTarget.REAR_DEFOG_CIRCUIT -> "HVAC / BCM ?"
                            VehicleControlTarget.SEAT_HEATING -> if (french) "Sièges" else "Seats"
                        }
                        val active = capability.availability == ControlAvailability.AVAILABLE &&
                            capability.id in qualifiedVehicleControlIds &&
                            onExecuteVehicleControl != null &&
                            ownerAllowed && validVin && camaro2012Body && !busy
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (french) capability.titleFr else capability.titleEn,
                                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(target, color = TextMuted, fontSize = 10.sp)
                                }
                                OutlinedButton(onClick = {
                                    if (active) {
                                        pendingClimateControl = capability.id
                                        climateConfirmationStage = 0
                                    }
                                }, enabled = active) {
                                    Text(if (french) "Piloter" else "Control")
                                }
                            }
                            if (!active) Text(if (french) capability.explanationFr else capability.explanationEn,
                                fontSize = 10.sp, color = TextMuted)
                        }
                    }
                    Text(if(french)
                        "En mode désembuage/dégivrage avant, le recyclage d'air n'est pas disponible sur la Camaro 2012."
                        else
                        "Recirculation is unavailable in front defog/defrost modes on the 2012 Camaro.",
                        fontSize = 11.sp, color = TextMuted)
                }
            }
        }
        items(capabilities.filter { it.group == VehicleControlGroup.BODY }) { capability ->
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(localizedVehicleControlTitle(capability.id), fontWeight = FontWeight.Bold)
                        Text(capability.vehicleContext, color = CamaroBlue, fontSize = 10.sp)
                        Text(localizedVehicleControlExplanation(capability.id), color = TextMuted, fontSize = 12.sp)
                        if (capability.id == VehicleControlId.REMOTE_START) {
                            Text(
                                stringResource(
                                    R.string.control_interlock_assessment,
                                    stringResource(if (remoteStartAssessment.allowedToRequestOemProcedure) R.string.control_conditions_confirmed else R.string.control_blocked)
                                ),
                                color = WarnRed,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                            remoteStartAssessment.blockersFr.forEachIndexed { index, _ ->
                                Text("• " + stringResource(remoteStartBlockerResourceId(index)), color = WarnRed, fontSize = 10.sp)
                            }
                        }
                    }
                    val availabilityLabel = when (capability.availability) {
                        ControlAvailability.NOT_IMPLEMENTED -> stringResource(R.string.status_not_implemented)
                        ControlAvailability.NOT_VERIFIED -> stringResource(R.string.status_not_verified)
                        ControlAvailability.AVAILABLE -> stringResource(R.string.status_available)
                        ControlAvailability.NOT_EQUIPPED -> stringResource(R.string.status_not_equipped)
                    }
                    val availabilityColor = when (capability.availability) {
                        ControlAvailability.NOT_IMPLEMENTED -> TextMuted
                        ControlAvailability.NOT_VERIFIED -> WarnRed
                        ControlAvailability.AVAILABLE -> OkGreen
                        ControlAvailability.NOT_EQUIPPED -> TextMuted
                    }
                    Text(availabilityLabel, color = availabilityColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Text(stringResource(R.string.control_no_actuation_notice), color = TextMuted, fontSize = 12.sp) }
    }
}

@Composable
fun ModulesScreen(
    modules: List<EcuModule>,
    report: com.camarodiag.gen5.data.obd.ObdScanReport? = null,
    scanning: Boolean = false,
    onScan: (() -> Unit)? = null,
    testedResponders: List<String> = emptyList(),
    scanMessage: String? = null,
    observedResponders: List<String> = emptyList(),
    onExport: (() -> Unit)? = null
) {
    val respondingAddresses = (report?.respondingEcuAddresses ?: (observedResponders + testedResponders)).distinct().sorted()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            SectionTitle(stringResource(R.string.modules_vehicle_title))
            if (onScan != null) {
                Button(onClick = onScan, enabled = !scanning, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.obd_run_full_scan))
                }
            }
            if (onExport != null) {
                OutlinedButton(onClick = onExport, enabled = !scanning && (modules.isNotEmpty() || respondingAddresses.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.modules_export_inventory))
                }
            }
            scanMessage?.let { Text(it, color = TextMuted, fontSize = 12.sp) }
            if (modules.isEmpty() && respondingAddresses.isEmpty()) {
                Text(stringResource(R.string.modules_no_observed_responders), color = TextMuted)
            }
        }
        if (respondingAddresses.isNotEmpty()) {
            item {
                SectionTitle(stringResource(R.string.modules_obd_responders))
                if (report?.adapterInfo?.get("IDENTIFICATION").orEmpty().contains("SIMULATED", ignoreCase = true)) {
                    Text(stringResource(R.string.obd_offline_simulation_notice), color = CamaroAmber)
                }
            }
            items(respondingAddresses) { address ->
                Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(address, color = CamaroBlue, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.modules_oem_identity_unknown), color = TextMuted)
                        report?.supportedPidsByResponder?.get(address)?.let { pids ->
                            Text(stringResource(R.string.obd_pid_count_by_ecu, address) + ": " + pids.size)
                        }
                    }
                }
            }
        }
        items(modules) { mod ->
            val statusColor = when (mod.status) {
                ModuleStatus.ACCESSIBLE -> OkGreen
                ModuleStatus.REQUIRES_SWCAN -> CamaroAmber
                ModuleStatus.UNSUPPORTED_BY_ADAPTER -> WarnRed
                ModuleStatus.NOT_EQUIPPED -> TextMuted
                ModuleStatus.DISCOVERY_REQUIRED -> CamaroAmber
            }
            val statusLabel = when (mod.status) {
                ModuleStatus.ACCESSIBLE -> stringResource(R.string.module_accessible)
                ModuleStatus.REQUIRES_SWCAN -> stringResource(R.string.module_requires_swcan)
                ModuleStatus.UNSUPPORTED_BY_ADAPTER -> stringResource(R.string.module_blocked_adapter)
                ModuleStatus.NOT_EQUIPPED -> stringResource(R.string.module_not_equipped)
                ModuleStatus.DISCOVERY_REQUIRED -> stringResource(R.string.module_discovery_required)
            }
            // Always show the complete ECU topology. Unsupported, unverified
            // and unequipped modules remain visible but visually disabled.
            val unavailable = mod.status != ModuleStatus.ACCESSIBLE
            Card(
                modifier = Modifier.alpha(if (unavailable) 0.48f else 1f),
                colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${mod.shortName} • ${localizedBusName(mod.bus)}", fontWeight = FontWeight.Bold, color = CamaroBlue)
                        Text(statusLabel, color = statusColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Text(localizedModuleName(mod), fontWeight = FontWeight.SemiBold)
                    if (mod.txHeader.isNotBlank() && mod.rxHeader.isNotBlank()) {
                        Text(stringResource(R.string.module_can_headers, mod.txHeader, mod.rxHeader, mod.bus.pinout), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextMuted)
                    }
                    Text(localizedModuleNotes(mod), fontSize = 12.sp, color = TextMuted)
                }
            }
        }
    }
}


@Composable
private fun localizedLivePidLabel(pid: LivePidValue): String {
    val demo = pid.labelEn.contains("(DEMO)", ignoreCase = true)
    return when (pid.id) {
        "RPM" -> stringResource(if (demo) R.string.live_pid_rpm_demo else R.string.live_pid_rpm)
        "ECT" -> stringResource(if (demo) R.string.live_pid_ect_demo else R.string.live_pid_ect)
        "OIL" -> stringResource(R.string.live_pid_oil_demo)
        "STFT" -> stringResource(if (demo) R.string.live_pid_stft_demo else R.string.live_pid_stft)
        "BAT" -> stringResource(if (demo) R.string.live_pid_bat_demo else R.string.live_pid_bat)
        "SPD" -> stringResource(R.string.live_pid_speed)
        "TPS" -> stringResource(R.string.live_pid_throttle)
        "LOAD" -> stringResource(R.string.live_pid_load)
        "MAP" -> stringResource(R.string.live_pid_map)
        "IAT" -> stringResource(R.string.live_pid_iat)
        "MAF" -> stringResource(R.string.live_pid_maf)
        "ETHANOL" -> stringResource(R.string.live_pid_ethanol)
        else -> stringResource(R.string.live_pid_generic, pid.id)
    }
}

@Composable
fun LiveDataScreen(
    pids: List<LivePidValue>,
    units: UnitSystem,
    isStreaming: Boolean,
    recording: LiveRecordingState,
    telemetryMessage: String?,
    vehicleIdentity: String?,
    accountUid: String?,
    detectedSensors: List<LiveSensorDefinition>,
    connectionGeneration: Long,
    onToggleStream: () -> Unit,
    onToggleUnits: () -> Unit,
    onToggleRecording: () -> Unit,
    onExportRecording: () -> Unit,
    pidAssistant:(@Composable (Int)->Unit)?=null
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("live_sensor_selection", android.content.Context.MODE_PRIVATE)
    }
    val storageKey = SensorSelectionScope.key(accountUid, vehicleIdentity)
    val storedSelection = remember(storageKey, preferences) {
        storageKey?.let { key ->
            preferences.getString(key, null)?.split(",")?.filter(String::isNotBlank)?.toSet()
        }
    }
    // Without a verified VIN, a selection belongs only to this connection.
    val transientConnection = connectionGeneration.takeIf { storageKey == null }
    var selectedPidIds by remember(storageKey, transientConnection) {
        mutableStateOf<Set<String>?>(storedSelection)
    }
    var choosingSensors by remember(storageKey, connectionGeneration) { mutableStateOf(false) }
    val liveCatalog = remember(detectedSensors) {
        LiveSensorCatalog.availableEntries(detectedSensors)
    }
    val allPidIds = liveCatalog.map { it.id }.toSet()
    val localeFrench = LocalConfiguration.current.locales[0].language.equals("fr", ignoreCase = true)
    // Android resources are authoritative for known signals. Legacy bilingual labels
    // remain a fallback only for signals discovered outside the known catalog.
    val sensorLabelResources = mapOf(
        "RPM" to R.string.live_pid_rpm,
        "ECT" to R.string.live_pid_ect,
        "STFT" to R.string.live_pid_stft,
        "LTFT" to R.string.live_pid_ltft,
        "BAT" to R.string.live_pid_bat,
        "HYBRID_BAT_LIFE" to R.string.live_pid_hybrid_bat_life,
        "ODOMETER" to R.string.live_pid_odometer,
        "SPD" to R.string.live_pid_speed,
        "TPS" to R.string.live_pid_throttle,
        "LOAD" to R.string.live_pid_load,
        "MAP" to R.string.live_pid_map,
        "IAT" to R.string.live_pid_iat,
        "MAF" to R.string.live_pid_maf,
        "ETHANOL" to R.string.live_pid_ethanol,
        "OIL" to R.string.live_pid_oil,
        "STFT_B2" to R.string.live_pid_stft_b2,
        "LTFT_B2" to R.string.live_pid_ltft_b2,
        "REL_TPS" to R.string.live_pid_rel_tps,
        "CMD_TPS" to R.string.live_pid_cmd_tps,
        "ABS_TPS_B" to R.string.live_pid_abs_tps_b,
        "ABS_TPS_C" to R.string.live_pid_abs_tps_c,
        "APP_D" to R.string.live_pid_app_d,
        "APP_E" to R.string.live_pid_app_e,
        "APP_F" to R.string.live_pid_app_f,
        "ABS_LOAD" to R.string.live_pid_abs_load,
        "AMBIENT" to R.string.live_pid_ambient,
        "FUEL_PRESS" to R.string.live_pid_fuel_press,
        "TIMING" to R.string.live_pid_timing,
        "EQ_RATIO" to R.string.live_pid_eq_ratio,
        "O2_B1S1" to R.string.live_pid_o2_b1s1,
        "O2_B1S2" to R.string.live_pid_o2_b1s2,
        "O2_B1S3" to R.string.live_pid_o2_b1s3,
        "O2_B1S4" to R.string.live_pid_o2_b1s4,
        "WBO2_B1S1" to R.string.live_pid_wbo2_b1s1,
        "WBO2_B1S2" to R.string.live_pid_wbo2_b1s2,
        "WBO2_B2S1" to R.string.live_pid_wbo2_b2s1,
        "WBO2_B2S2" to R.string.live_pid_wbo2_b2s2,
        "WBO2_I_B1S1" to R.string.live_pid_wbo2_i_b1s1,
        "WBO2_I_B1S2" to R.string.live_pid_wbo2_i_b1s2,
        "WBO2_I_B2S1" to R.string.live_pid_wbo2_i_b2s1,
        "WBO2_I_B2S2" to R.string.live_pid_wbo2_i_b2s2
    )
    val sensorContext = LocalContext.current
    val sensorLabels = liveCatalog.associate { signal ->
        signal.id to (sensorLabelResources[signal.id]?.let(sensorContext::getString)
            ?: if (localeFrench) signal.labelFr else signal.labelEn)
    }
    val activePidIds = (selectedPidIds ?: allPidIds).intersect(allPidIds)
    val visiblePids = pids.filter { it.id in activePidIds }

    LaunchedEffect(allPidIds) {
        if (allPidIds.isEmpty()) choosingSensors = false
    }
    if (choosingSensors && allPidIds.isNotEmpty()) {
        var sensorQuery by remember(storageKey, connectionGeneration, choosingSensors) { mutableStateOf("") }
        var pendingIds by remember(storageKey, connectionGeneration, choosingSensors) {
            // Do not discard saved choices simply because a slow adapter has
            // not rediscovered those signals in the current connection yet.
            mutableStateOf(selectedPidIds ?: allPidIds)
        }
        var presetMenu by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { choosingSensors = false },
            title = { Text(stringResource(R.string.obd_choose_sensors)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sensorQuery,
                        onValueChange = { sensorQuery = it.take(48) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.live_sensor_search)) },
                        singleLine = true
                    )
                    Box {
                        OutlinedButton(onClick={presetMenu=true}, modifier=Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.live_preset_title))
                        }
                        DropdownMenu(expanded=presetMenu,onDismissRequest={presetMenu=false}) {
                            DropdownMenuItem(text={Text(stringResource(R.string.live_preset_all))},
                                onClick={pendingIds=allPidIds;presetMenu=false})
                            LiveSensorPresets.groups.forEach { group ->
                                val ids=LiveSensorPresets.available(group,allPidIds)
                                val name=stringResource(when(group.kind){
                                    LiveSensorPresets.Kind.FUEL_INTAKE->R.string.live_preset_fuel_intake
                                    LiveSensorPresets.Kind.OXYGEN->R.string.live_preset_oxygen
                                    LiveSensorPresets.Kind.TEMPERATURE_SUPPLY->R.string.live_preset_temperature
                                    LiveSensorPresets.Kind.DRIVING_LOAD->R.string.live_preset_driving
                                })
                                DropdownMenuItem(text={Text(stringResource(R.string.live_preset_group_count,name,ids.size))},enabled=ids.isNotEmpty(),
                                    onClick={pendingIds=ids;presetMenu=false})
                            }
                        }
                    }
                    val waiting = pendingIds.count { it !in allPidIds }
                    if(waiting>0) Text(stringResource(R.string.live_preset_waiting,waiting),fontSize=11.sp,color=TextMuted)
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(
                            liveCatalog.filter { signal ->
                                sensorQuery.isBlank() || signal.id.contains(sensorQuery, true) ||
                                    sensorLabels[signal.id].orEmpty().contains(sensorQuery, true)
                            },
                            key = { it.id }
                        ) { signal ->
                            val updateChecked: (Boolean) -> Unit = { checked ->
                                pendingIds = if (checked) pendingIds + signal.id else pendingIds - signal.id
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = signal.id in pendingIds, onCheckedChange = updateChecked)
                                Column(Modifier.weight(1f).clickable { updateChecked(signal.id !in pendingIds) }) {
                                    Text(sensorLabels[signal.id] ?: signal.id)
                                    Text(signal.id, color = TextMuted, fontSize = 11.sp)
                                    // Only session-observed signals are listed; no disabled catalogue rows.
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val accepted = LiveSensorPresets.retainSelection(pendingIds, allPidIds, selectedPidIds.orEmpty())
                    selectedPidIds = accepted
                    storageKey?.let { key ->
                        preferences.edit { putString(key, accepted.sorted().joinToString(",")) }
                    }
                    choosingSensors = false
                }) { Text(stringResource(R.string.obd_sensor_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { choosingSensors = false }) {
                    Text(stringResource(R.string.obd_sensor_cancel))
                }
            }
        )
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Give the heading and actions independent width on small screens.
                SectionTitle(stringResource(R.string.live_engine_telemetry))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onToggleUnits, modifier = Modifier.weight(1f)) {
                        Text(if (units == UnitSystem.METRIC) stringResource(R.string.units_metric) else stringResource(R.string.units_imperial), color = CamaroBlue)
                    }
                    OutlinedButton(onClick = onToggleStream, modifier = Modifier.weight(1f)) {
                        Text(if (isStreaming) stringResource(R.string.live_pause) else stringResource(R.string.live_resume))
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onToggleRecording,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = if (recording.isRecording) WarnRed else CamaroAmber)
                            ) {
                                Text(
                                    if (recording.isRecording) {
                                        stringResource(R.string.live_stop_recording)
                                    } else {
                                        stringResource(R.string.live_record)
                                    },
                                    color = Color.Black
                                )
                            }
                            OutlinedButton(
                                onClick = onExportRecording,
                                enabled = recording.sampleCount > 0 && !recording.isRecording,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.can_sniffer_export_raw))
                            }
                        }
                        Text(
                            stringResource(
                                R.string.live_recording_status,
                                recording.sampleCount,
                                stringResource(if (recording.isRecording) R.string.live_recording_state_active else R.string.live_recording_state_stopped)
                            ),
                            color = if (recording.isRecording) CamaroAmber else TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        recording.message.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = TextMuted, fontSize = 11.sp)
                        }
                        telemetryMessage?.takeIf { it.isNotBlank() }?.let {
                            Text(it, color = WarnRed, fontSize = 11.sp)
                        }
                        // Text(
                            // stringResource(R.string.live_recording_notice),
                            // color = TextMuted, fontSize = 10.sp
                        // )
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.live_selected_sensors, activePidIds.size, allPidIds.size),
                        color = CamaroAmber,
                        fontWeight = FontWeight.Bold
                    )
                    Button(onClick = { choosingSensors = true }, enabled = liveCatalog.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.obd_choose_sensors))
                    }
                    TextButton(onClick = {
                        selectedPidIds = null
                        storageKey?.let { preferences.edit { remove(it) } }
                    }) {
                        Text(stringResource(R.string.live_sensor_show_all), color = CamaroBlue)
                    }
                }
            }
        }
        items(visiblePids) { pid ->
            val displayVal = if (units == UnitSystem.METRIC) pid.metricValue else pid.imperialValue
            val displayUnit = if (units == UnitSystem.METRIC) pid.metricUnit else pid.imperialUnit
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        val source = Regex("\\[([0-9A-F]{3}|[0-9A-F]{8})\\]$").find(pid.labelEn)?.groupValues?.get(1)
                        val label = if (pid.labelEn.contains("(DEMO)", ignoreCase = true))
                            localizedLivePidLabel(pid)
                        else sensorLabels[pid.id] ?: localizedLivePidLabel(pid)
                        Column(Modifier.weight(1f)) {
                            Text(label, color = TextMuted, fontSize = 13.sp)
                            if (pid.id in setOf("ECT", "IAT", "AMBIENT") &&
                                pid.labelEn.contains("(encoding limit)")) {
                                Text(stringResource(R.string.obd_temperature_encoding_limit,
                                    if (pid.metricValue == -40.0) "00" else "FF"),
                                    color = CamaroAmber, fontSize = 11.sp)
                            }
                            source?.let { Text(stringResource(R.string.obd_value_source, it),
                                color = TextMuted, fontSize = 11.sp) }
                        }
                        Text(
                            text = "${String.format(Locale.getDefault(), "%.1f", displayVal)} $displayUnit",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (pid.history.size > 2) {
                        Spacer(Modifier.height(8.dp))
                        Sparkline(pid.history, pid.minMetric, pid.maxMetric)
                    }
                    if(!pid.labelEn.contains("(DEMO)",ignoreCase=true)){
                        sensorLabelResources[pid.id]?.let{resourceId->
                            key(accountUid,connectionGeneration,vehicleIdentity,pid.id){
                                pidAssistant?.invoke(resourceId)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CanSnifferScreen(
    state: LiveCanMonitorState,
    isAvailable: Boolean,
    monitorUnavailableReason: Int?,
    availableRawCanProfiles: Set<Int>,
    transmitRawCanProfiles: Set<Int>,
    canReadObdAvailable: Boolean,
    canTransmitAvailable: Boolean,
    canExportAvailable: Boolean,
    knownModules: List<EcuModule>,
    onStart: () -> Unit,
    onInspectConnection: () -> Unit,
    onProfileChange: (Boolean, Int) -> Unit,
    onAutomaticProfile: () -> Unit,
    onStop: () -> Unit,
    onSendRequest: (String) -> Unit,
    onConfirmRawFrame: (String, Long, EcuWriteConsentFlow.Approval) -> Unit,
    onClearHistory: () -> Unit,
    onExport: () -> Unit,
    onExportRecent: (() -> Unit)? = null,
    externalBusy: Boolean = false,
    onOpenAdapter: (() -> Unit)? = null
) {
    var requestInput by remember { mutableStateOf("") }
    var showCaptureDetails by remember { mutableStateOf(false) }
    var showConsoleHistory by remember { mutableStateOf(true) }
    var showAdvancedFilters by remember { mutableStateOf(false) }
    var showDecodedObservations by remember { mutableStateOf(false) }
    val captureListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val captureScope = androidx.compose.runtime.rememberCoroutineScope()
    val consoleJournalState = androidx.compose.foundation.lazy.rememberLazyListState()
    var followConsole by remember { mutableStateOf(true) }
    val monitorCan29Bit = state.monitorCan29Bit
    var monitorFormatMenuExpanded by remember { mutableStateOf(false) }
    // var bitrateMenuExpanded by remember { mutableStateOf(false) }
    var pendingRawFrameInput by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var writeConsentStep by remember { mutableStateOf(EcuWriteConsentFlow.Step.WARNING) }
    var frameSearch by remember { mutableStateOf("") }
    var canIdFilter by remember { mutableStateOf("") }
    var dataPrefixFilter by remember { mutableStateOf("") }
    var directionFilter by remember { mutableStateOf("ALL") }
    var selectedBusChannel by remember(state.consoleContextGeneration) { mutableStateOf<String?>(null) }
    var busMenuExpanded by remember { mutableStateOf(false) }
    var selectedObservedCanId by remember { mutableStateOf<ObservedCanId?>(null) }
    var observedEcuMenuExpanded by remember { mutableStateOf(false) }
    var expandedFrameLine by remember { mutableStateOf<Int?>(null) }
    val report = state.report
    // A vehicle or adapter change invalidates even an already opened TX dialog.
    LaunchedEffect(state.consoleContextGeneration) {
        pendingRawFrameInput = null
        writeConsentStep = EcuWriteConsentFlow.Step.WARNING
        requestInput = ""
        selectedObservedCanId = null
        expandedFrameLine = null
        monitorFormatMenuExpanded = false
        observedEcuMenuExpanded = false
    }
    // The menu describes CAN IDs seen in this session, not assumed ECU identities.
    val observedCanIds = remember(state.observedCanIds, report) {
        // Old log entries remain visible in the global monitor, but cannot
        // advertise an ECU as present in a newly started physical capture.
        CanConsoleDisplayFilter.observedFrameIds(
            emptyList(),
            report?.frames.orEmpty(),
            state.observedCanIds
        )
    }
    // If capture/vehicle changes, do not retain a stale selected identifier.
    LaunchedEffect(observedCanIds) {
        if (selectedObservedCanId != null && selectedObservedCanId !in observedCanIds) {
            selectedObservedCanId = null
        }
    }
    // Only identify a module by name if its actual CAN responder was observed
    // during a verified physical scan, not from the predicted vehicle topology.
    val physicallyIdentifiedModules = remember(knownModules, observedCanIds, state.bitrate) {
        // A CAN ID on SW-CAN/250k is not the same physical responder as on HS-CAN 500k.
        knownModules.filter { module ->
            state.bitrate == 500_000 && module.status == ModuleStatus.ACCESSIBLE &&
                module.notesEn.startsWith("Observed ") &&
                observedCanIds.any { it.hex.equals(module.rxHeader, ignoreCase = true) }
        }.associateBy { module ->
            observedCanIds.first { it.hex.equals(module.rxHeader, ignoreCase = true) }
        }
    }
    val parsedRawFrame = remember(requestInput) { RawCanFrameParser.parse(requestInput) }
    val rawCanFrameInput = parsedRawFrame != null
    fun profile(extended: Boolean, bitrate: Int) =
        com.camarodiag.gen5.data.obd.DiagnosticRouteSelector.rawCanProfile(extended, bitrate)
    fun speedForProfile(selected: Int) = when (selected) {
        61, 62 -> 33_333
        8, 9 -> 250_000
        else -> 500_000
    }
    val selectedMonitorProfile = profile(monitorCan29Bit, state.bitrate)
    // Selection describes a network, not permission to start a passive monitor.
    val selectableCanProfiles = availableRawCanProfiles + transmitRawCanProfiles
    // This selector configures passive capture, not raw-frame transmission.
    // Offer only profiles explicitly admitted for passive monitoring by the
    // active adapter; transmit-only profiles belong to the separate TX gate.
    val listedCanProfiles = availableRawCanProfiles.intersect(setOf(6, 7, 8, 9, 61, 62))
    val rawProfileAvailable = (!state.autoCanProfile || state.autoCanProfileConfirmed) && state.bitrate != 33_333 && parsedRawFrame?.let {
        profile(it.isExtended, state.bitrate) in transmitRawCanProfiles
    } == true
    val unsafeRawCanInput = remember(requestInput) {
        RawCanFrameParser.parse(requestInput)?.let {
            !SafeRawCanTransmitPolicy.allows(it)
        } == true
    }
    val parsedCanId = remember(canIdFilter) {
        if (canIdFilter.isBlank()) null else CanTraceFilter.parseCanId(canIdFilter)
    }
    val observedBusChannels = remember(report) {
        report?.frames.orEmpty().mapNotNull { it.busChannel?.takeIf(String::isNotBlank) }.distinct().sorted()
    }
    LaunchedEffect(observedBusChannels) {
        if (selectedBusChannel != null && selectedBusChannel !in observedBusChannels) selectedBusChannel = null
    }
    val selectedIdWidth = remember(canIdFilter) { CanTraceFilter.identifierIsExtended(canIdFilter) }
    val parsedDataPrefix = remember(dataPrefixFilter) {
        CanTraceFilter.parseDataPrefix(dataPrefixFilter)
    }
    val filterInputValid = (canIdFilter.isBlank() || parsedCanId != null) &&
        parsedDataPrefix != null
    val traceFilter = remember(frameSearch, parsedCanId, selectedIdWidth, selectedBusChannel, parsedDataPrefix, directionFilter) {
        CanTraceFilter(
            canId = parsedCanId,
            extendedId = selectedIdWidth,
            busChannel = selectedBusChannel,
            direction = when (directionFilter) {
                "RX" -> CanTraceDirection.RX
                "TX" -> CanTraceDirection.TX
                else -> null
            },
            dataPrefix = parsedDataPrefix.orEmpty(),
            searchText = frameSearch
        )
    }
    val visibleFrames = remember(report, traceFilter, filterInputValid, selectedObservedCanId) {
        if (filterInputValid) {
            report?.frames.orEmpty().filterCanTrace(traceFilter)
                .filter { CanConsoleDisplayFilter.visibleTrace(it, selectedObservedCanId) }
                .asReversed()
        } else emptyList()
    }
    LazyColumn(state = captureListState, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(stringResource(R.string.can_sniffer_title))
                    // A refused passive monitor is not a failed standard OBD
                    // channel. Recovery navigation must remain available even
                    // when no raw profile can be selected.
                    if ((!canReadObdAvailable || !isAvailable || state.autoCanProfileFailed ||
                            state.passiveMonitorCommandRejected ||
                            (!state.autoCanProfile && selectedMonitorProfile !in availableRawCanProfiles)) &&
                        onOpenAdapter != null) {
                        // This only changes screens: it never opens or disconnects an
                        // adapter. Do not trap the operator after a refused ATMA when
                        // a separate session is finishing its bounded restoration.
                        OutlinedButton(onClick = onOpenAdapter,
                            enabled = !state.isCapturing && !state.isSendingRequest && !state.isDoIpActive,
                            modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.control_open_adapter))
                        }
                    }
                    Text(
                        stringResource(when {
                            !state.isCapturing -> R.string.can_capture_inactive
                            state.capturePhase == CanCapturePhase.PREPARING -> R.string.can_capture_preparing
                            state.capturePhase == CanCapturePhase.RESTORING -> R.string.can_capture_restoring
                            else -> R.string.can_capture_active
                        }),
                        color = when {
                            !state.isCapturing -> TextPrimary
                            state.capturePhase == CanCapturePhase.MONITORING -> OkGreen
                            else -> CamaroAmber
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (state.isDoIpActive) Text(stringResource(R.string.cal_doip_console_active), color = CamaroAmber, fontSize = 11.sp)
                    // Text(stringResource(R.string.can_sniffer_description), color = TextMuted, fontSize = 12.sp)
                    Text(stringResource(R.string.can_sniffer_safety), color = CamaroAmber, fontSize = 11.sp)
                    TextButton(onClick = { showCaptureDetails = !showCaptureDetails }) {
                        Text(stringResource(if (showCaptureDetails) R.string.can_hide_capture_details else R.string.can_show_capture_details))
                    }
                    if (showCaptureDetails) {
                        Text(stringResource(R.string.can_sniffer_bus_limit), color = TextMuted, fontSize = 11.sp)
                        Text(stringResource(R.string.can_sniffer_stn_filter_notice), color = TextMuted, fontSize = 11.sp)
                        Text(stringResource(R.string.can_monitor_format_notice), color = TextMuted, fontSize = 11.sp)
                    }
                    Box {
                        OutlinedButton(onClick = { monitorFormatMenuExpanded = true },
                            enabled = !externalBusy && !state.isDoIpActive && !state.isCapturing && !state.isSendingRequest,
                            modifier = Modifier.fillMaxWidth()) {
                            val profileLabel = if (state.bitrate == 33_333)
                                stringResource(R.string.can_console_swcan_profile, if (monitorCan29Bit) 29 else 11)
                            else stringResource(R.string.can_console_capture_profile, state.bitrate / 1000, if (monitorCan29Bit) 29 else 11)
                            val automaticLabel = stringResource(R.string.can_auto_profile)
                            Text(when {
                                state.autoCanProfile && state.autoCanProfileConfirmed && !state.autoCanProfileFailed ->
                                    "$automaticLabel — $profileLabel"
                                state.autoCanProfile -> automaticLabel
                                selectedMonitorProfile in selectableCanProfiles -> profileLabel
                                else -> stringResource(R.string.cal_choose_compatible_profile)
                            })
                        }
                        DropdownMenu(expanded = monitorFormatMenuExpanded,
                            onDismissRequest = { monitorFormatMenuExpanded = false }) {
                            // A refused ELM ATMA, or a connector with no admitted
                            // raw-monitor profile, cannot offer "Auto" as if
                            // the hardware could start passive CAN capture.
                            // Standard OBD access remains separate/available.
                            DropdownMenuItem(text = { Text(stringResource(R.string.can_auto_profile)) },
                                enabled = isAvailable && !state.autoCanProfileLocked && availableRawCanProfiles.isNotEmpty(),
                                onClick = {
                                    onAutomaticProfile()
                                    monitorFormatMenuExpanded = false
                                })
                            listedCanProfiles.sorted().forEach { selected ->
                                val extended = selected in setOf(7, 9, 62)
                                val speed = speedForProfile(selected)
                                DropdownMenuItem(text = {
                                    Text(if (speed == 33_333) stringResource(R.string.can_console_swcan_profile, if (extended) 29 else 11)
                                        else stringResource(R.string.can_console_capture_profile, speed / 1000, if (extended) 29 else 11))
                                }, enabled = selected in availableRawCanProfiles, onClick = {
                                    onProfileChange(extended, speed)
                                    monitorFormatMenuExpanded = false
                                })
                            }
                        }
                    }
                    if (state.autoCanProfile) {
                        val autoStatus = when {
                            state.autoCanProfileFailed -> R.string.can_auto_profile_failed
                            state.autoCanProfileConfirmed -> R.string.can_auto_profile_confirmed
                            state.isCapturing -> R.string.can_auto_profile_waiting
                            else -> null
                        }
                        if (autoStatus != null) Text(stringResource(autoStatus),
                            color = if (state.autoCanProfileConfirmed) OkGreen else CamaroAmber, fontSize = 12.sp)
                    }
                    Text(stringResource(R.string.can_capture_frame_summary, state.receivedFrameCount),
                        color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    if (report != null && report.frames.size.toLong() < state.receivedFrameCount) {
                        Text(stringResource(R.string.can_capture_analysis_window, report.frames.size),
                            color = TextMuted, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { captureScope.launch { captureListState.scrollToItem(3) } },
                        enabled = report?.frames?.isNotEmpty() == true, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.can_capture_open_frames))
                    }
                    if (state.bitrate == 33_333)
                        Text(stringResource(R.string.can_console_swcan_receive_only), color = CamaroAmber, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                showConsoleHistory = true
                                followConsole = true
                                selectedObservedCanId = null
                                // Keep Start/Stop and the adapter status in view during setup.
                                onStart()
                            },
                            enabled = !externalBusy && isAvailable && (if (state.autoCanProfile) !state.autoCanProfileLocked else selectedMonitorProfile in availableRawCanProfiles) && !state.isDoIpActive && !state.isCapturing && !state.isSendingRequest,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.can_sniffer_start))
                        }
                        OutlinedButton(
                            onClick = onStop,
                            enabled = state.isDoIpActive || (state.isCapturing && state.capturePhase != CanCapturePhase.RESTORING),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.can_sniffer_stop))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            showConsoleHistory = true
                            selectedObservedCanId = null
                            onInspectConnection()
                            captureScope.launch { captureListState.scrollToItem(2) }
                        },
                        enabled = !state.isDoIpActive && !state.isCapturing && !state.isSendingRequest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.can_console_inspect_connection))
                    }
                    if(externalBusy && !state.isCapturing && !state.isSendingRequest && !state.isDoIpActive)
                        Text(stringResource(R.string.can_sniffer_busy),color=TextMuted,fontSize=11.sp)
                    if (!isAvailable) {
                        Text(stringResource(monitorUnavailableReason ?: R.string.can_sniffer_unavailable),
                            color = WarnRed, fontSize = 11.sp)
                        if (canReadObdAvailable)
                            Text(stringResource(R.string.can_console_read_only_available),
                                color = TextMuted, fontSize = 11.sp)
                    } else if (!state.autoCanProfile && selectedMonitorProfile !in availableRawCanProfiles) {
                        Text(stringResource(R.string.can_monitor_profile_not_admitted),
                            color = WarnRed, fontSize = 11.sp)
                    } else if (!canReadObdAvailable) {
                        Text(stringResource(R.string.can_console_obd_unavailable),
                            color = TextMuted, fontSize = 11.sp)
                    }
                    state.message?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
        }
        // Send and receive are primary functions on the same CAN page.
        // Preserve the existing transmission capability and consent checks.
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.can_console_transmit_heading),
                        color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(stringResource(R.string.can_console_transmit_tip),
                        color = TextPrimary, fontSize = 13.sp)
                    OutlinedTextField(
                        value = requestInput,
                        onValueChange = { requestInput = it.take(48) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.can_console_input_label)) },
                        placeholder = { Text("7E0 02 01 0C  •  01 0C") },
                        enabled = !state.isDoIpActive && !state.isCapturing && !state.isSendingRequest
                    )
                    Text(stringResource(R.string.can_console_input_hint), color = TextMuted, fontSize = 11.sp)
                    if (rawCanFrameInput && !canTransmitAvailable) {
                        Text(stringResource(R.string.can_console_tx_unverified), color = WarnRed, fontSize = 11.sp)
                    } else if (rawCanFrameInput && !rawProfileAvailable) {
                        Text(stringResource(R.string.can_console_tx_profile_unavailable), color = WarnRed, fontSize = 11.sp)
                    }
                    if (unsafeRawCanInput) {
                        Text(stringResource(R.string.can_console_unsafe_can_payload),
                            color = WarnRed, fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            if (RawCanFrameParser.parse(requestInput) != null) {
                                writeConsentStep = EcuWriteConsentFlow.Step.WARNING
                                pendingRawFrameInput =
                                    requestInput.trim() to state.consoleContextGeneration
                            } else {
                                showConsoleHistory = true
                                selectedObservedCanId = null
                                onSendRequest(requestInput)
                                captureScope.launch { captureListState.scrollToItem(2) }
                            }
                        },
                        enabled = CanConsoleCapabilityPolicy.canSubmit(
                            rawCanFrame = rawCanFrameInput,
                            // TX qualification is independent of passive monitoring.
                            // The adapter and selected transmit profile must still be admitted.
                            monitorAvailable = rawProfileAvailable,
                            canTransmit = canTransmitAvailable,
                            readObdAvailable = canReadObdAvailable,
                            inputPresent = requestInput.isNotBlank() && !unsafeRawCanInput,
                            busy = externalBusy || state.isDoIpActive || state.isCapturing || state.isSendingRequest
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.can_sniffer_send))
                    }
                    if (state.isSendingRequest) {
                        Text(stringResource(R.string.can_console_sending), color = CamaroAmber, fontSize = 11.sp)
                    }
                    // The current capture status is already displayed above the transmit panel.
                    state.message?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.can_console_history), modifier = Modifier.fillMaxWidth(),
                        color = CamaroAmber, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = onExport, enabled = canExportAvailable,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.can_sniffer_export_raw))
                    }
                    OutlinedButton(
                        onClick = onClearHistory,
                        enabled = !externalBusy && !state.isDoIpActive && !state.isCapturing && !state.isSendingRequest &&
                            (state.consoleHistory.isNotEmpty() || state.rawText.isNotBlank()),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.can_console_clear))
                    }
                    if (onExportRecent != null && !canExportAvailable &&
                        !state.isCapturing && !state.isSendingRequest && !state.isDoIpActive &&
                        (state.consoleHistory.isNotEmpty() || state.rawText.isNotBlank())) {
                        OutlinedButton(onClick = onExportRecent, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.can_export_recent_diagnostics))
                        }
                        Text(stringResource(R.string.can_export_recent_notice), color = CamaroAmber, fontSize = 11.sp)
                    }
                    if (state.isCapturing || state.isDoIpActive) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.can_sniffer_stop))
                            }
                            TextButton(onClick = { captureScope.launch { captureListState.scrollToItem(0) } },
                                modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.can_capture_back_controls))
                            }
                        }
                    }
                    Box {
                        OutlinedButton(
                            onClick = { observedEcuMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (selectedObservedCanId == null)
                                    stringResource(R.string.can_console_filter_all_ecus)
                                else {
                                    val id = selectedObservedCanId!!
                                    val module = physicallyIdentifiedModules[id]
                                    if (module == null) stringResource(
                                        R.string.can_console_filter_observed_id,
                                        CanConsoleDisplayFilter.displayId(id)
                                    ) else stringResource(
                                        R.string.can_console_filter_verified_ecu,
                                        if (LocalConfiguration.current.locales[0].language == "fr")
                                            module.nameFr else module.nameEn,
                                        CanConsoleDisplayFilter.displayId(id)
                                    )
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = observedEcuMenuExpanded,
                            onDismissRequest = { observedEcuMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.can_console_filter_all_ecus)) },
                                onClick = {
                                    selectedObservedCanId = null
                                    observedEcuMenuExpanded = false
                                }
                            )
                            observedCanIds.forEach { id ->
                                DropdownMenuItem(
                                    text = {
                                        val module = physicallyIdentifiedModules[id]
                                        Text(
                                            if (module == null)
                                                stringResource(
                                                    R.string.can_console_filter_observed_id,
                                                    CanConsoleDisplayFilter.displayId(id)
                                                )
                                            else stringResource(
                                                R.string.can_console_filter_verified_ecu,
                                                if (LocalConfiguration.current.locales[0].language == "fr")
                                                    module.nameFr else module.nameEn,
                                                CanConsoleDisplayFilter.displayId(id)
                                            )
                                        )
                                    },
                                    onClick = {
                                        selectedObservedCanId = id
                                        observedEcuMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    // Text(
                        // stringResource(R.string.can_console_filter_observed_note),
                        // color = TextMuted, fontSize = 10.sp
                    // )
                    TextButton(onClick = { showConsoleHistory = !showConsoleHistory }) {
                        Text(stringResource(if (showConsoleHistory) R.string.can_hide_command_log else R.string.can_show_command_log))
                    }
                    if (showConsoleHistory || state.isCapturing || state.isSendingRequest) {
                    if (state.consoleHistory.isNotEmpty()) {
                        Text(
                            stringResource(R.string.can_console_history_recent_scope),
                            color = TextMuted, fontSize = 10.sp
                        )
                    }
                    val visibleConsoleHistory = state.consoleHistory.filter { entry ->
                        CanConsoleDisplayFilter.visible(
                            ParsedCanConsoleRecord(entry.direction, entry.content, entry.succeeded),
                            selectedObservedCanId
                        )
                    }
                    // Keep the journal bounded and lazy: a fast bus must not
                    // compose every retained row or restart a scroll on every RX chunk.
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=followConsole,onCheckedChange={followConsole=it})
                        Text(stringResource(R.string.can_console_follow_live),fontSize=12.sp)
                    }
                    val journalCount by rememberUpdatedState(visibleConsoleHistory.size)
                    val journalLastId by rememberUpdatedState(visibleConsoleHistory.lastOrNull()?.id)
                    LaunchedEffect(followConsole,state.consoleContextGeneration,consoleJournalState) {
                        if(followConsole) {
                            var followedId:Long?=null
                            while(true) {
                                val last=journalLastId
                                val count=journalCount
                                if(last!=null && last!=followedId && count>0 && !consoleJournalState.isScrollInProgress) {
                                    consoleJournalState.scrollToItem(count-1)
                                    followedId=last
                                }
                                kotlinx.coroutines.delay(250L)
                            }
                        }
                    }
                    val journalLocale=LocalConfiguration.current.locales[0]
                    val journalClock=remember(journalLocale) {
                        java.text.DateFormat.getTimeInstance(java.text.DateFormat.MEDIUM,journalLocale)
                    }
                    LazyColumn(
                        state=consoleJournalState,
                        modifier=Modifier.fillMaxWidth().height(320.dp),
                        verticalArrangement=Arrangement.spacedBy(6.dp)
                    ) {
                        if(visibleConsoleHistory.isEmpty()) item {
                            Text(stringResource(R.string.can_console_empty),color=TextMuted,fontSize=11.sp)
                        }
                        items(visibleConsoleHistory,key={it.id}) { entry ->
                            Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                val time=remember(entry.timestampMillis,journalClock) {
                                    journalClock.format(java.util.Date(entry.timestampMillis))
                                }
                                val direction=when(entry.direction) {
                                    "TX"->stringResource(R.string.can_console_tx)
                                    "RX"->stringResource(R.string.can_console_rx)
                                    else->stringResource(R.string.can_console_system)
                                }
                                Text("$time  $direction",color=when(entry.direction) {
                                    "TX"->CamaroBlue
                                    "RX"->CamaroAmber
                                    else->if(entry.succeeded)TextMuted else WarnRed
                                },fontSize=10.sp,fontWeight=FontWeight.Bold)
                                Text(entry.content.ifBlank{"—"},color=if(entry.succeeded)TextPrimary else WarnRed,
                                    fontFamily=FontFamily.Monospace,fontSize=11.sp)
                            }
                        }
                    }
                    // Raw adapter bytes are available during capture, even before a complete
                    // CAN record has been framed or the final trace report has been built.
                    if (state.isCapturing && state.rawText.isNotBlank()) {
                        Text(stringResource(R.string.can_capture_live_raw), color = CamaroBlue,
                            fontWeight = FontWeight.SemiBold)
                        Text(state.rawText.takeLast(1200), fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp, color = TextPrimary)
                    }
                    }
                }
            }
        }
        if (report == null || report.frames.isEmpty()) {
            item {
                Text(stringResource(if(state.isCapturing) R.string.can_capture_live_report_pending else R.string.can_sniffer_empty), color = TextMuted, fontSize = 12.sp)
            }
        } else {
            item {
                Text(stringResource(R.string.can_sniffer_frame_count, report.frames.size), color = CamaroAmber, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { captureScope.launch { captureListState.scrollToItem(0) } },
                        modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.can_capture_back_controls))
                    }
                    if (state.isCapturing) OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.can_sniffer_stop))
                    } else OutlinedButton(onClick = onExport, enabled = canExportAvailable, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.can_sniffer_export_raw))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = directionFilter == "ALL",
                        onClick = { directionFilter = "ALL" },
                        label = { Text(stringResource(R.string.can_sniffer_direction_all)) }
                    )
                    FilterChip(
                        selected = directionFilter == "RX",
                        onClick = { directionFilter = "RX" },
                        label = { Text(stringResource(R.string.can_sniffer_direction_rx)) }
                    )
                    FilterChip(
                        selected = directionFilter == "TX",
                        onClick = { directionFilter = "TX" },
                        label = { Text(stringResource(R.string.can_sniffer_direction_tx)) }
                    )
                }
                OutlinedTextField(
                    value = frameSearch,
                    onValueChange = { frameSearch = it.take(32) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.can_sniffer_search)) },
                    placeholder = { Text("7E8 or 41 0C") },
                )
                TextButton(onClick = { showAdvancedFilters = !showAdvancedFilters }) {
                    Text(stringResource(if (showAdvancedFilters) R.string.can_hide_advanced_filters else R.string.can_show_advanced_filters))
                }
                if (showAdvancedFilters) {
                if (observedBusChannels.isNotEmpty()) Box {
                    OutlinedButton(onClick = { busMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(selectedBusChannel ?: stringResource(R.string.can_trace_all_channels))
                    }
                    DropdownMenu(expanded = busMenuExpanded, onDismissRequest = { busMenuExpanded = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.can_trace_all_channels)) }, onClick = {
                            selectedBusChannel = null
                            busMenuExpanded = false
                        })
                        observedBusChannels.forEach { channel ->
                            DropdownMenuItem(text = { Text(channel) }, onClick = {
                                selectedBusChannel = channel
                                busMenuExpanded = false
                            })
                        }
                    }
                }
                OutlinedTextField(
                    value = canIdFilter,
                    onValueChange = { canIdFilter = it.take(10) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.can_trace_id_filter)) },
                    placeholder = { Text(stringResource(R.string.can_trace_id_hint)) },
                    isError = canIdFilter.isNotBlank() && parsedCanId == null
                )
                Text(stringResource(R.string.can_trace_id_width_hint), color = TextMuted, fontSize = 11.sp)
                OutlinedTextField(
                    value = dataPrefixFilter,
                    onValueChange = { dataPrefixFilter = it.take(48) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.can_trace_data_prefix)) },
                    placeholder = { Text(stringResource(R.string.can_trace_data_hint)) },
                    isError = parsedDataPrefix == null
                )
                }
                if (!filterInputValid) {
                    Text(stringResource(R.string.can_trace_filter_invalid), color = WarnRed, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = {
                        frameSearch = ""
                        canIdFilter = ""
                        dataPrefixFilter = ""
                        directionFilter = "ALL"
                        selectedBusChannel = null
                        selectedObservedCanId = null
                    },
                    enabled = frameSearch.isNotBlank() || canIdFilter.isNotBlank() ||
                        dataPrefixFilter.isNotBlank() || directionFilter != "ALL" || selectedBusChannel != null || selectedObservedCanId != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.can_trace_clear_filters))
                }
                Text(
                    stringResource(R.string.can_sniffer_filtered_count, visibleFrames.size, report.frames.size),
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            if (visibleFrames.isEmpty() && filterInputValid) item {
                Text(stringResource(R.string.can_capture_no_matching_frames), color = TextMuted)
            }
            items(visibleFrames, key = { it.lineNumber }) { frame ->
                val expanded = expandedFrameLine == frame.lineNumber
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        expandedFrameLine = if (expanded) null else frame.lineNumber
                    },
                    colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            "#${frame.lineNumber} • ${frame.direction.name} • 0x${String.format(Locale.ROOT, if (frame.extendedId == true || frame.canId > 0x7FF) "%08X" else "%03X", frame.canId)} • DLC ${frame.data.size}",
                            color = CamaroAmber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        frame.busChannel?.let { Text(it, color = TextMuted, fontSize = 11.sp) }
                        Text(
                            frame.data.joinToString(" ") { String.format(Locale.ROOT, "%02X", it) },
                            color = TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                        if (expanded) {
                            Text(
                                stringResource(R.string.can_frame_timestamp,
                                    frame.timestampSeconds?.let { String.format(Locale.ROOT, "%.6f s", it) }
                                        ?: stringResource(R.string.obd_not_available)),
                                color = TextMuted,
                                fontSize = 10.sp
                            )
                            frame.data.forEachIndexed { index, byte ->
                                Text(
                                    stringResource(R.string.can_frame_byte, index.toString().padStart(2, '0')) +
                                        "  •  0x${String.format(Locale.ROOT, "%02X", byte)}  •  ${byte.toString().padStart(3, '0')}  •  ${byte.toString(2).padStart(8, '0')}",
                                    color = TextMuted,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { showDecodedObservations = !showDecodedObservations }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (showDecodedObservations) R.string.can_capture_hide_decoded else R.string.can_capture_show_decoded))
                }
            }
            if (showDecodedObservations) {
            if (report.incompleteIsoTpMessages > 0) {
                item {
                    Text(
                        stringResource(
                            R.string.can_trace_iso_tp_incomplete_count,
                            report.incompleteIsoTpMessages
                        ),
                        color = WarnRed,
                        fontSize = 11.sp
                    )
                }
            }
            if (report.dtcObservations.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.can_sniffer_dtc_heading), color = CamaroAmber, fontWeight = FontWeight.Bold)
                }
                items(report.dtcObservations.takeLast(30).asReversed()) { observation ->
                    Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                        Row(
                            Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(observation.code, color = TextPrimary, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text(
                                stringResource(R.string.can_sniffer_dtc_service, observation.service),
                                color = TextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
            if (report.pidObservations.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.can_sniffer_pid_heading), color = CamaroAmber, fontWeight = FontWeight.Bold)
                }
                items(report.pidObservations.takeLast(30).asReversed()) { observation ->
                    Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                        Row(
                            Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(canTracePidDisplayName(observation.pid, observation.name), fontSize = 12.sp, color = TextMuted)
                                Text("PID 0x${String.format(Locale.ROOT, "%02X", observation.pid)} • CAN 0x${String.format(Locale.ROOT, "%03X", observation.canId)}", fontSize = 10.sp, color = TextMuted)
                            }
                            Text(
                                "${String.format(Locale.ROOT, "%.1f", observation.value)} ${observation.unit}",
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
            if (report.messages.isNotEmpty()) {
                item {
                    val services = report.udsServices.joinToString { "0x" + it.toString(16).uppercase().padStart(2, '0') }
                    Text(stringResource(R.string.cal_trace_uds_services, services), color = CamaroAmber, fontWeight = FontWeight.Bold)
                }
                items(report.messages.takeLast(30).asReversed()) { message ->
                    Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            val didLabel = message.did?.let {
                                " • DID 0x${String.format(Locale.ROOT, "%04X", it)}"
                            }.orEmpty()
                            Text(
                                "${message.serviceName}$didLabel • CAN 0x${String.format(Locale.ROOT, "%03X", message.canId)}",
                                color = CamaroAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            message.negativeResponseCode?.let { nrc ->
                                val language = LocalConfiguration.current.locales[0].language
                                Text(
                                    stringResource(
                                        R.string.can_trace_nrc_detail,
                                        nrc,
                                        UdsNegativeResponse.description(nrc, language)
                                    ),
                                    color = WarnRed,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                message.payload.joinToString(" ") { String.format(Locale.ROOT, "%02X", it) },
                                color = TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
            if (report.mode08Observations.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.obd_mode08_trace_heading), color=CamaroAmber,fontWeight=FontWeight.Bold)
                    Text(stringResource(R.string.obd_mode08_trace_scope),color=TextMuted,fontSize=11.sp)
                }
                items(report.mode08Observations.takeLast(30).asReversed()) { row ->
                    Card(colors=CardDefaults.cardColors(containerColor=UpdateCardSurface)) {
                        Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text("TID %02X".format(Locale.ROOT,row.event.tid),
                                color=CamaroAmber,fontWeight=FontWeight.Bold,fontSize=11.sp)
                            Text(stringResource(if(row.wireFormatDocumented)R.string.obd_mode08_trace_wire_documented
                                else R.string.obd_mode08_trace_wire_unknown),color=TextMuted,fontSize=11.sp)
                            Text(stringResource(if(row.correlated)R.string.obd_mode08_trace_correlated
                                else R.string.obd_mode08_trace_not_correlated),color=TextMuted,fontSize=11.sp)
                            val reasonLabel = when (row.event.reason) {
                                "TID_02_ACKNOWLEDGED" -> stringResource(R.string.obd_mode08_reason_tid02_ack)
                                "TID_02_INVALID_WIRE_FORMAT" -> stringResource(R.string.obd_mode08_reason_tid02_bad_format)
                                "POSITIVE_ENVELOPE_OBSERVED" -> stringResource(R.string.obd_mode08_reason_positive_envelope)
                                "UNCORRELATED_RESPONSE" -> stringResource(R.string.obd_mode08_reason_uncorrelated)
                                "SUPERSEDED_BY_REQUEST" -> stringResource(R.string.obd_mode08_reason_superseded_request)
                                "SUPERSEDED_BY_BROADCAST" -> stringResource(R.string.obd_mode08_reason_superseded_broadcast)
                                "NO_FINAL_RESPONSE" -> stringResource(R.string.obd_mode08_reason_no_final)
                                "RESPONSE_PENDING" -> stringResource(R.string.obd_mode08_reason_pending)
                                "CONDITIONS_NOT_CORRECT" -> stringResource(R.string.obd_mode08_reason_conditions)
                                "SERVICE_NOT_SUPPORTED" -> stringResource(R.string.obd_mode08_reason_unsupported_service)
                                "SUBFUNCTION_NOT_SUPPORTED" -> stringResource(R.string.obd_mode08_reason_unsupported_subfunction)
                                "INVALID_LENGTH_OR_FORMAT" -> stringResource(R.string.obd_mode08_reason_invalid_format)
                                "REQUEST_OUT_OF_RANGE" -> stringResource(R.string.obd_mode08_reason_out_of_range)
                                "SECURITY_ACCESS_DENIED" -> stringResource(R.string.obd_mode08_reason_security)
                                "ECU_REFUSAL" -> stringResource(R.string.obd_mode08_reason_refusal)
                                "UNVERIFIED_RESPONSE" -> stringResource(R.string.obd_mode08_reason_unverified)
                                else -> row.event.reason
                            }
                            Text(reasonLabel,color=TextPrimary,fontSize=11.sp)
                            Text(row.event.status.name + (row.event.nrc?.let { " — NRC %02X".format(Locale.ROOT,it) } ?: ""),
                                color=TextMuted,fontSize=10.sp)
                            Text(stringResource(R.string.can_trace_exchange_request,
                                row.request.payload.joinToString(" ") { "%02X".format(Locale.ROOT,it) }),
                                color=TextMuted,fontFamily=FontFamily.Monospace,fontSize=10.sp)
                            row.response?.let { response ->
                                Text(stringResource(R.string.can_trace_exchange_response,response.canId,
                                    response.payload.joinToString(" ") { "%02X".format(Locale.ROOT,it) }),
                                    color=TextMuted,fontFamily=FontFamily.Monospace,fontSize=10.sp)
                            }
                            Text(stringResource(R.string.obd_mode08_trace_no_execution),color=TextMuted,fontSize=11.sp)
                        }
                    }
                }
            }
            if (report.exchanges.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.can_trace_exchange_heading), color = CamaroAmber, fontWeight = FontWeight.Bold)
                }
                items(report.exchanges.takeLast(30).asReversed()) { exchange ->
                    val request = exchange.request
                    val didLabel = request.did?.let { " • DID 0x${String.format(Locale.ROOT, "%04X", it)}" }.orEmpty()
                    val parameterLabel = request.parameterId?.let {
                        stringResource(R.string.can_trace_exchange_parameter_id, it)
                    }.orEmpty()
                    val statusLabel = when (exchange.status) {
                        com.camarodiag.gen5.data.obd.UdsExchangeStatus.COMPLETED -> stringResource(R.string.can_trace_exchange_completed)
                        com.camarodiag.gen5.data.obd.UdsExchangeStatus.RESPONSE_PENDING -> stringResource(R.string.can_trace_exchange_pending)
                        com.camarodiag.gen5.data.obd.UdsExchangeStatus.UNANSWERED -> stringResource(R.string.can_trace_exchange_unanswered)
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${request.serviceName}$didLabel$parameterLabel", color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Text(stringResource(R.string.can_trace_exchange_summary, request.direction.name, request.canId, statusLabel), color = TextPrimary, fontSize = 11.sp)
                            Text(stringResource(R.string.can_trace_exchange_request, request.payload.joinToString(" ") { String.format(Locale.ROOT, "%02X", it) }), color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            exchange.responses.forEach { response ->
                                Text(stringResource(R.string.can_trace_exchange_response, response.canId, response.payload.joinToString(" ") { String.format(Locale.ROOT, "%02X", it) }), color = TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            }
                            exchange.elapsedMilliseconds?.let { elapsed ->
                                Text(stringResource(R.string.can_trace_exchange_elapsed, elapsed), color = TextMuted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
            if (report.flowControlObservations.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.can_trace_flow_control_heading),
                        color = CamaroAmber,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(report.flowControlObservations.takeLast(30).asReversed()) { flow ->
                    val statusLabel = when (flow.status) {
                        com.camarodiag.gen5.data.obd.IsoTpFlowStatus.CONTINUE_TO_SEND ->
                            stringResource(R.string.can_trace_flow_status_cts)
                        com.camarodiag.gen5.data.obd.IsoTpFlowStatus.WAIT ->
                            stringResource(R.string.can_trace_flow_status_wait)
                        com.camarodiag.gen5.data.obd.IsoTpFlowStatus.OVERFLOW ->
                            stringResource(R.string.can_trace_flow_status_overflow)
                        com.camarodiag.gen5.data.obd.IsoTpFlowStatus.RESERVED ->
                            stringResource(R.string.can_trace_flow_status_reserved)
                    }
                    val stMin = flow.separationTimeMicros?.let { micros ->
                        if (micros % 1_000 == 0) {
                            stringResource(R.string.can_trace_flow_stmin_ms, micros / 1_000)
                        } else {
                            stringResource(R.string.can_trace_flow_stmin_us, micros)
                        }
                    } ?: stringResource(R.string.can_trace_flow_stmin_reserved, flow.separationTimeRaw)
                    Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                        Text(
                            stringResource(
                                R.string.can_trace_flow_control_detail,
                                String.format(Locale.ROOT, "%03X", flow.canId),
                                statusLabel,
                                flow.blockSize,
                                stMin
                            ),
                            modifier = Modifier.padding(10.dp),
                            color = TextPrimary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            }
        }
    }
    pendingRawFrameInput?.let { (frame, pendingEpoch) ->
        val canConfirm = CanConsoleCapabilityPolicy.canConfirmPhysicalTx(
            frame = RawCanFrameParser.parse(frame),
            pendingContextGeneration = pendingEpoch,
            currentContextGeneration = state.consoleContextGeneration,
            monitorAvailable = state.bitrate != 33_333 && RawCanFrameParser.parse(frame)?.let {
                profile(it.isExtended, state.bitrate) in transmitRawCanProfiles
            } == true,
            canTransmit = canTransmitAvailable,
            busy = externalBusy || state.isDoIpActive || state.isCapturing || state.isSendingRequest
        )
        AlertDialog(
            onDismissRequest = {
                pendingRawFrameInput = null
                writeConsentStep = EcuWriteConsentFlow.Step.WARNING
            },
            title = {
                Text(stringResource(
                    if (writeConsentStep == EcuWriteConsentFlow.Step.WARNING)
                        R.string.ecu_write_warning_title
                    else R.string.ecu_write_confirm_title
                ))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(frame, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    Text(stringResource(
                        if (writeConsentStep == EcuWriteConsentFlow.Step.WARNING)
                            R.string.ecu_write_warning_message
                        else R.string.ecu_write_confirm_message
                    ))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canConfirm,
                    onClick = {
                        if (writeConsentStep == EcuWriteConsentFlow.Step.WARNING) {
                            // OK only acknowledges the risk notice: it NEVER sends.
                            writeConsentStep = EcuWriteConsentFlow.afterWarningOk(writeConsentStep)
                        } else {
                            EcuWriteConsentFlow.approval(
                                writeConsentStep, confirmedYes = true,
                                sameConnection = canConfirm
                            )?.let { approval ->
                                showConsoleHistory = true
                                selectedObservedCanId = null
                                captureScope.launch { captureListState.scrollToItem(2) }
                                onConfirmRawFrame(frame, pendingEpoch, approval)
                            }
                            pendingRawFrameInput = null
                            writeConsentStep = EcuWriteConsentFlow.Step.WARNING
                        }
                    }
                ) {
                    Text(stringResource(
                        if (writeConsentStep == EcuWriteConsentFlow.Step.WARNING)
                            R.string.ecu_write_ok
                        else R.string.ecu_write_yes
                    ))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingRawFrameInput = null
                    writeConsentStep = EcuWriteConsentFlow.Step.WARNING
                }) {
                    Text(stringResource(
                        if (writeConsentStep == EcuWriteConsentFlow.Step.WARNING)
                            R.string.ecu_write_cancel
                        else R.string.ecu_write_no
                    ))
                }
            }
        )
    }
}

@Composable
fun Sparkline(values: List<Double>, minVal: Double, maxVal: Double) {
    Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
        val span = (maxVal - minVal).coerceAtLeast(1.0)
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * stepX
            val norm = ((v - minVal) / span).coerceIn(0.0, 1.0).toFloat()
            val y = size.height * (1f - norm)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = CamaroAmber, style = Stroke(width = 3f))
    }
}

@Composable
private fun localizedDtcStatus(dtc: DiagnosticDtc): String {
    val isFrench = LocalConfiguration.current.locales[0].language.equals("fr", ignoreCase = true)
    val rawStatus = dtc.statusEn.trim()
    // UDS ReadDTCInformation carries eight independent status bits. Preserve their
    // complete decoded summary instead of collapsing it to a single pending/confirmed badge.
    if (rawStatus.isNotBlank() &&
        !rawStatus.equals("Pending", ignoreCase = true) &&
        !rawStatus.equals("Confirmed", ignoreCase = true) &&
        !rawStatus.equals("Permanent", ignoreCase = true)
    ) {
        return (if (isFrench) dtc.statusFr else dtc.statusEn).ifBlank { rawStatus }
    }
    return when {
        dtc.isPending -> stringResource(R.string.obd_pending)
        dtc.statusEn.equals("Permanent", ignoreCase = true) -> stringResource(R.string.obd_permanent)
        else -> stringResource(R.string.obd_confirmed)
    }
}

@Composable
private fun localizedDtcDescription(dtc: DiagnosticDtc): String? {
    val code = dtc.code.substringBefore('-').uppercase()
    val translated = when (code) {
        "P0101" -> stringResource(R.string.dtc_desc_p0101)
        "P0102" -> stringResource(R.string.dtc_desc_p0102)
        "P0103" -> stringResource(R.string.dtc_desc_p0103)
        "P0113" -> stringResource(R.string.dtc_desc_p0113)
        "P0128" -> stringResource(R.string.dtc_desc_p0128)
        "P0171" -> stringResource(R.string.dtc_desc_p0171)
        "P0172" -> stringResource(R.string.dtc_desc_p0172)
        "P0174" -> stringResource(R.string.dtc_desc_p0174)
        "P0175" -> stringResource(R.string.dtc_desc_p0175)
        "P0300" -> stringResource(R.string.dtc_desc_p0300)
        "P0301" -> stringResource(R.string.dtc_desc_p0301)
        "P0302" -> stringResource(R.string.dtc_desc_p0302)
        "P0303" -> stringResource(R.string.dtc_desc_p0303)
        "P0304" -> stringResource(R.string.dtc_desc_p0304)
        "P0305" -> stringResource(R.string.dtc_desc_p0305)
        "P0306" -> stringResource(R.string.dtc_desc_p0306)
        "P0307" -> stringResource(R.string.dtc_desc_p0307)
        "P0308" -> stringResource(R.string.dtc_desc_p0308)
        "P0420" -> stringResource(R.string.dtc_desc_p0420)
        "P0430" -> stringResource(R.string.dtc_desc_p0430)
        "P0442" -> stringResource(R.string.dtc_desc_p0442)
        "P0455" -> stringResource(R.string.dtc_desc_p0455)
        "P0496" -> stringResource(R.string.dtc_desc_p0496)
        "P0507" -> stringResource(R.string.dtc_desc_p0507)
        "P06DD" -> stringResource(R.string.dtc_desc_p06dd)
        "P1101" -> stringResource(R.string.dtc_desc_p1101)
        "P0010" -> stringResource(R.string.dtc_desc_p0010)
        "P0011" -> stringResource(R.string.dtc_desc_p0011)
        "P0014" -> stringResource(R.string.dtc_desc_p0014)
        "P0016" -> stringResource(R.string.dtc_desc_p0016)
        "P0017" -> stringResource(R.string.dtc_desc_p0017)
        "P0018" -> stringResource(R.string.dtc_desc_p0018)
        "P0019" -> stringResource(R.string.dtc_desc_p0019)
        "P0087" -> stringResource(R.string.dtc_desc_p0087)
        "P0089" -> stringResource(R.string.dtc_desc_p0089)
        "P0191" -> stringResource(R.string.dtc_desc_p0191)
        "P0299" -> stringResource(R.string.dtc_desc_p0299)
        else -> ""
    }
    if (translated.isNotBlank()) return translated
    val isFrench = LocalConfiguration.current.locales[0].language.equals("fr", ignoreCase = true)
    DtcCatalogRegistry.genericDescription(code)?.let { return if (isFrench) it.second else it.first }
    return null
}

@Composable
internal fun DtcScreen(dtcs: List<DiagnosticDtc>, vehicle: VehicleProfile, ecuVinComparison: VehicleVinComparison?, connectionGeneration: Long, scanNotice: String?, onScan: () -> Unit, onClear: (EcuWriteConsentFlow.Approval, Long, VehicleProfile) -> Unit, privateKnowledge: PrivateKnowledgeUi? = null,
    knowledgeIdentity:com.camarodiag.gen5.knowledge.KnowledgeIdentityObservation?=null,
    knowledgeAccountUid:String?=null, detailsAllowed:Boolean=false, dtcCorpus:KnowledgeCorpus?=null,
    retainedObdScan:com.camarodiag.gen5.data.obd.ObdScanReport?=null,
    referenceReport:com.camarodiag.gen5.data.obd.ObdScanReport?=null,
    onRetainReference:((com.camarodiag.gen5.data.obd.ObdScanReport)->Unit)?=null) {
    var confirmClear by remember { mutableStateOf(false) }
    var pendingClearGeneration by remember { mutableStateOf<Long?>(null) }
    var pendingClearVehicle by remember { mutableStateOf<VehicleProfile?>(null) }
    var clearConsentStep by remember { mutableStateOf(EcuWriteConsentFlow.Step.WARNING) }
    LaunchedEffect(vehicle.vin, vehicle.modelYear, connectionGeneration) {
        confirmClear = false
        pendingClearGeneration = null
        pendingClearVehicle = null
        clearConsentStep = EcuWriteConsentFlow.Step.WARNING
    }
    var showDtcInformation by remember(vehicle) { mutableStateOf(false) }
    var showScanNotice by remember(scanNotice) { mutableStateOf(false) }
    val isFrench = LocalConfiguration.current.locales[0].language.equals("fr", ignoreCase = true)
    var selectedDtc by remember(vehicle,connectionGeneration,knowledgeAccountUid,detailsAllowed) { mutableStateOf<DiagnosticDtc?>(null) }
    if (detailsAllowed) selectedDtc?.let { selected ->
        val mayApply = DtcCatalogRegistry.mayApplyVehicleSpecificDefinitions(
            vehicle, selected.module, ecuVinComparison
        )
        val explanation = if (mayApply) {
            DtcCorpusDetails.explanation(dtcCorpus, vehicle, selected.module, selected.code)
                ?: CamaroDtcCatalog.find(selected.code.substringBefore('-'), vehicle)
        } else null
        // GM monitor details are shown only for an identified, matching vehicle/ECU.
        val gmMonitor = if (mayApply) {
            DtcCorpusDetails.monitor(dtcCorpus, vehicle, selected.module, selected.code)
                ?: GmEngineMonitorCatalog.find(selected.code.substringBefore('-'), vehicle)?.let {
                    KnowledgeDtcMonitor.from(it, GmEngineMonitorCatalog.sourceLabel(vehicle) ?: "GM")
                }
        } else null
        val gmSourceLabel = gmMonitor?.sourceLabel ?: "GM"
        AlertDialog(
            onDismissRequest = { selectedDtc = null },
            title = { Text(selected.code) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (explanation != null) {
                        Text(if (isFrench) explanation.meaningFr else explanation.meaningEn)
                        Text(stringResource(R.string.dtc_possible_causes), fontWeight = FontWeight.Bold)
                        (if (isFrench) explanation.causesFr else explanation.causesEn).forEach {
                            Text("• $it")
                        }
                        Text(stringResource(R.string.dtc_recommended_checks), fontWeight = FontWeight.Bold)
                        (if (isFrench) explanation.checksFr else explanation.checksEn).forEachIndexed { index, check ->
                            Text("${index + 1}. $check")
                        }
                        Text(stringResource(R.string.dtc_severity), fontWeight = FontWeight.Bold)
                        Text(if (isFrench) explanation.severityFr else explanation.severityEn)
                        val applicability = if (isFrench) explanation.applicabilityFr else explanation.applicabilityEn
                        if (!applicability.isNullOrBlank()) Text(applicability, color = WarnRed)
                    } else if (gmMonitor != null) {
                        // A scoped GM monitor already describes the detected condition.
                        // Show it even when no separate service explanation is loaded.
                        Text(if (isFrench) gmMonitor.componentFr else gmMonitor.componentEn,
                            fontWeight = FontWeight.SemiBold)
                        Text(if (isFrench) gmMonitor.strategyFr else gmMonitor.strategyEn)
                        Text(stringResource(R.string.dtc_gm_monitor_criteria,
                            if (isFrench) gmMonitor.malfunctionCriteriaFr else gmMonitor.malfunctionCriteriaEn))
                    } else {
                        Text(localizedDtcDescription(selected) ?: stringResource(R.string.dtc_description_unavailable))
                    }
                    val configurationNotice = if (mayApply) CamaroDtcCatalog.applicabilityNotice(
                        selected.code.substringBefore('-'), vehicle
                    ) else null
                    configurationNotice?.let {
                        Text(if (isFrench) it.first else it.second, color = CamaroAmber)
                    }
                    if (gmMonitor != null) {
                        var showMonitor by remember(selected, vehicle, connectionGeneration) { mutableStateOf(false) }
                        OutlinedButton(onClick = { showMonitor = !showMonitor }) {
                            Text(stringResource(R.string.dtc_gm_monitor_title, gmSourceLabel))
                        }
                        if (showMonitor) {
                            if (explanation != null) {
                                Text(if (isFrench) gmMonitor.componentFr else gmMonitor.componentEn, fontWeight = FontWeight.SemiBold)
                                Text(if (isFrench) gmMonitor.strategyFr else gmMonitor.strategyEn)
                                Text(stringResource(R.string.dtc_gm_monitor_criteria,
                                    if (isFrench) gmMonitor.malfunctionCriteriaFr else gmMonitor.malfunctionCriteriaEn))
                            }
                            Text(stringResource(R.string.dtc_gm_monitor_enable,
                                if (isFrench) gmMonitor.enableConditionsFr else gmMonitor.enableConditionsEn))
                            Text(stringResource(R.string.dtc_gm_monitor_failure,
                                if (isFrench) gmMonitor.failureCriteriaFr else gmMonitor.failureCriteriaEn))
                            Text(stringResource(R.string.dtc_gm_monitor_mil, gmMonitor.milClassification))
                            Text(stringResource(R.string.dtc_gm_monitor_source, gmSourceLabel, gmMonitor.sourcePage),
                                color = TextMuted, fontSize = 10.sp)
                        }
                    }
                    var showDocumentation by remember(selected, vehicle, connectionGeneration) { mutableStateOf(false) }
                    OutlinedButton(onClick = { showDocumentation = !showDocumentation }) {
                        Text(stringResource(R.string.dtc_documentation_assistant))
                    }
                    if (showDocumentation) {
                        KnowledgeDtcAssistant(dtcCorpus,vehicle,selected.module,selected.code,
                            mayApply,isFrench,signed=detailsAllowed,accountUid=knowledgeAccountUid,
                            // The independent OBD scan is not the selected enhanced DTC
                            // reading. Only associate it with the matching ECM and code.
                            scanReport=retainedObdScan?.takeIf{mayApply&&selected.module.equals("ECM",true)&&
                                KnowledgeScanComparison.groups(it,vehicle.vin,selected.code.substringBefore('-').uppercase(java.util.Locale.ROOT))
                                    .any{group->group.responder=="7E8"}},
                            referenceReport=referenceReport,onRetainReference=onRetainReference)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedDtc = null }) {
                    Text(stringResource(R.string.obd_dtc_help_close))
                }
            }
        )
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.dtc_title))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onScan) { Text(stringResource(R.string.dtc_scan)) }
                    Button(onClick = {
                        clearConsentStep = EcuWriteConsentFlow.Step.WARNING
                        pendingClearGeneration = connectionGeneration
                        pendingClearVehicle = vehicle
                        confirmClear = true
                    }, colors = ButtonDefaults.buttonColors(containerColor = WarnRed)) {
                        Text(stringResource(R.string.dtc_clear), color = Color.White)
                    }
                }
            }
        }
        if (scanNotice != null && scanNotice.isNotEmpty()) {
            item {
                Text(scanNotice, modifier = Modifier.clickable { showScanNotice = !showScanNotice },
                    color = CamaroAmber, maxLines = if (showScanNotice) Int.MAX_VALUE else 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        if (dtcs.isEmpty()) {
            item {
                if (scanNotice == "") Text(stringResource(R.string.dtc_none_returned), color = OkGreen)
                else if (scanNotice == null) Text(stringResource(R.string.obd_data_unavailable), color = CamaroAmber)
            }
        } else {
            items(dtcs) { dtc ->
                Card(modifier = if (detailsAllowed) Modifier.clickable { selectedDtc = dtc } else Modifier, colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(dtc.code, fontWeight = FontWeight.Bold,
                            color = if (dtc.isPending) CamaroAmber else WarnRed, fontSize = 24.sp)
                        Text(localizedDtcDescription(dtc) ?: stringResource(R.string.dtc_short_unavailable), fontSize = 15.sp)
                        Text("${dtc.module} · ${localizedDtcStatus(dtc)}", fontSize = 13.sp, color = TextMuted)
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = { showDtcInformation = !showDtcInformation }) {
                Text(stringResource(R.string.dtc_display_information))
            }
        }
        if (showDtcInformation) {
            item {
                Text(
                    stringResource(R.string.dtc_clear_warning),
                    color = TextMuted, fontSize = 11.sp
                )
            }
            item {
                val coverage = CamaroDtcCatalog.coverageNotice(vehicle)
                Text(
                    if (isFrench) coverage.first else coverage.second,
                    color = CamaroAmber,
                    fontSize = 11.sp
                )
                if (dtcs.any { DtcCatalogRegistry.mayApplyVehicleSpecificDefinitions(vehicle, it.module, ecuVinComparison) }) {
                    Text(
                        stringResource(R.string.dtc_gm_calibration_not_validated),
                        color = CamaroAmber,
                        fontSize = 11.sp
                    )
                }
            }
            if (privateKnowledge != null) item { KnowledgePanel(privateKnowledge, vehicle, isFrench,knowledgeIdentity) }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = {
                confirmClear = false
                pendingClearGeneration = null
                pendingClearVehicle = null
                clearConsentStep = EcuWriteConsentFlow.Step.WARNING
            },
            title = {
                Text(stringResource(
                    if (clearConsentStep == EcuWriteConsentFlow.Step.WARNING)
                        R.string.ecu_write_warning_title
                    else R.string.dtc_confirm_clear
                ))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(
                        if (clearConsentStep == EcuWriteConsentFlow.Step.WARNING)
                            R.string.ecu_write_warning_message
                        else R.string.dtc_clear_description
                    ))
                    if (clearConsentStep == EcuWriteConsentFlow.Step.CONFIRMATION) {
                        Text(stringResource(R.string.dtc_clear_warning), color = TextMuted, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (clearConsentStep == EcuWriteConsentFlow.Step.WARNING) {
                            // Acknowledging the warning never clears DTCs.
                            clearConsentStep = EcuWriteConsentFlow.afterWarningOk(clearConsentStep)
                        } else {
                            val expectedVehicle = pendingClearVehicle
                            val approval = EcuWriteConsentFlow.approvalForContext(
                                clearConsentStep, confirmedYes = true,
                                warningConnection = pendingClearGeneration,
                                currentConnection = connectionGeneration,
                                sameVehicle = expectedVehicle != null && expectedVehicle == vehicle
                            )
                            val epoch = pendingClearGeneration
                            confirmClear = false
                            pendingClearGeneration = null
                            pendingClearVehicle = null
                            clearConsentStep = EcuWriteConsentFlow.Step.WARNING
                            if (approval != null && epoch != null && expectedVehicle != null) {
                                onClear(approval, epoch, expectedVehicle)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WarnRed)
                ) {
                    Text(stringResource(
                        if (clearConsentStep == EcuWriteConsentFlow.Step.WARNING)
                            R.string.ecu_write_ok else R.string.ecu_write_yes
                    ))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmClear = false
                    pendingClearGeneration = null
                    pendingClearVehicle = null
                    clearConsentStep = EcuWriteConsentFlow.Step.WARNING
                }) {
                    Text(stringResource(
                        if (clearConsentStep == EcuWriteConsentFlow.Step.WARNING)
                            R.string.ecu_write_cancel else R.string.ecu_write_no
                    ))
                }
            }
        )
    }
}


@Composable
private fun localizedMileageSummary(report: MileageAuditReport): String {
    // Do not recompute independent ECU counts in the presentation layer.
    // The engine excludes contradictory and unverified observations.
    val french = LocalConfiguration.current.locales[0].language == "fr"
    return if (french) report.summaryFr else report.summaryEn
}

@Composable
private fun localizedMileageSourceName(item: MileageSourceReading): String = when (item.moduleId) {
    "AUDIT_FAILED" -> stringResource(R.string.msg_mileage_audit_failed)
    "J2534" -> stringResource(R.string.mileage_source_j2534)
    "DEMO" -> stringResource(R.string.mileage_source_demo)
    "ECM_A6", "OBD_A6" -> stringResource(R.string.mileage_source_ecm_a6)
    "ECM_D3" -> stringResource(R.string.mileage_source_ecm_d3)
    "OBD_D3" -> stringResource(R.string.mileage_source_obd_d3_raw)
    "NO_PHYSICAL_CONNECTION" -> stringResource(R.string.mileage_source_no_physical_connection)
    "BCM" -> stringResource(R.string.module_bcm_name)
    "IPC" -> stringResource(R.string.module_ipc_name)
    "ECM_TOTAL_ODO" -> stringResource(R.string.mileage_source_ecm_total)
    else -> stringResource(R.string.mileage_source_generic, item.moduleId)
}

@Composable
private fun localizedMileagePidDetail(item: MileageSourceReading): String {
    val detail = item.didInfo.substringAfter("•", item.didInfo).trim()
    val reason = detail.substringBefore("•").trim()
    val suffix = detail.substringAfter("•", "").trim()
    val localized = when (reason) {
        "not advertised by ECU" -> stringResource(R.string.mileage_pid_not_advertised)
        "advertised PID without response" -> stringResource(R.string.mileage_pid_no_response)
        "PID inventory incomplete" -> stringResource(R.string.mileage_pid_inventory_incomplete)
        else -> return detail
    }
    return if (suffix.isBlank()) localized else "$localized • $suffix"
}

@Composable
private fun localizedMileageDetails(item: MileageSourceReading): String = when (item.moduleId) {
    "J2534" -> stringResource(R.string.mileage_details_j2534)
    "DEMO" -> stringResource(R.string.mileage_details_demo)
    "ECM_A6", "OBD_A6" -> stringResource(
        R.string.mileage_details_pid,
        "A6",
        localizedMileagePidDetail(item)
    )
    "ECM_D3", "OBD_D3" -> stringResource(
        R.string.mileage_details_pid,
        "D3",
        localizedMileagePidDetail(item)
    )
    "BCM", "IPC" -> stringResource(R.string.mileage_details_module_not_read)
    else -> stringResource(R.string.mileage_details_unavailable)
}

@Composable
private fun localizedMileageConfidence(confidence: ConfidenceLevel): String = when (confidence) {
    ConfidenceLevel.HIGH -> stringResource(R.string.confidence_high)
    ConfidenceLevel.MODERATE -> stringResource(R.string.confidence_moderate)
    ConfidenceLevel.UNAVAILABLE -> stringResource(R.string.confidence_unavailable)
}

@Composable
private fun localizedMileageCaveat(item: MileageSourceReading): String = when (item.moduleId) {
    "AUDIT_FAILED" -> stringResource(R.string.msg_mileage_audit_failed)
    "J2534" -> stringResource(R.string.mileage_caveat_j2534)
    "DEMO" -> stringResource(R.string.mileage_caveat_demo)
    "ECM_A6" -> stringResource(if (item.usableKmValue != null) R.string.mileage_caveat_ecm_a6_valid else R.string.mileage_caveat_ecm_a6_missing)
    "OBD_A6" -> {
        // Preserve the actual acquisition outcome: not advertised, incomplete
        // inventory, uncertain VIN, conflicting replies or invalid response.
        // The generic fallback is only for legacy rows without a caveat.
        val french = LocalConfiguration.current.locales[0].language == "fr"
        (if (french) item.caveatFr else item.caveatEn).ifBlank {
            stringResource(if (item.usableKmValue != null)
                R.string.mileage_caveat_obd_a6_verified else R.string.mileage_caveat_obd_a6_unresolved)
        }
    }
    "OBD_D3" -> stringResource(R.string.mileage_caveat_obd_d3_raw)
    "NO_PHYSICAL_CONNECTION" -> stringResource(R.string.mileage_caveat_no_physical_connection)
    "ECM_D3" -> stringResource(if (item.usableKmValue != null) R.string.mileage_caveat_ecm_d3_valid else R.string.mileage_caveat_ecm_d3_missing)
    "BCM" -> stringResource(R.string.mileage_caveat_bcm)
    "IPC" -> stringResource(R.string.mileage_caveat_ipc)
    else -> stringResource(R.string.mileage_caveat_unavailable)
}

@Composable
private fun mileageRouteAvailabilityLabel(value:MileageAuditEngine.RouteAvailability):String = stringResource(when(value){
    MileageAuditEngine.RouteAvailability.AVAILABLE->R.string.mileage_route_available
    MileageAuditEngine.RouteAvailability.DISCONNECTED->R.string.mileage_route_disconnected
    MileageAuditEngine.RouteAvailability.SIMULATION->R.string.mileage_route_simulation
    MileageAuditEngine.RouteAvailability.HARDWARE_UNSUPPORTED->R.string.mileage_route_unsupported
    MileageAuditEngine.RouteAvailability.RECONFIGURE_BRIDGE->R.string.mileage_route_reconfigure
})

@Composable
private fun mileageRouteEvidenceLabel(value:MileageAuditEngine.RouteEvidence):String = stringResource(when(value){
    MileageAuditEngine.RouteEvidence.NOT_OBSERVED->R.string.mileage_route_not_observed
    MileageAuditEngine.RouteEvidence.RESPONSE_OBSERVED->R.string.mileage_route_response
    MileageAuditEngine.RouteEvidence.VIN_MATCHED->R.string.mileage_route_vin_matched
    MileageAuditEngine.RouteEvidence.VIN_RECHECKED->R.string.mileage_route_vin_rechecked
    MileageAuditEngine.RouteEvidence.IDENTITY_CONFLICT->R.string.mileage_route_conflict
})

@Composable
private fun mileageRouteAttemptLabel(value:MileageAuditEngine.RouteAttemptOutcome):String = stringResource(when(value){
    MileageAuditEngine.RouteAttemptOutcome.IN_PROGRESS->R.string.mileage_attempt_running
    MileageAuditEngine.RouteAttemptOutcome.COMPLETE->R.string.mileage_attempt_complete
    MileageAuditEngine.RouteAttemptOutcome.TIMEOUT->R.string.mileage_attempt_timeout
    MileageAuditEngine.RouteAttemptOutcome.UNAVAILABLE->R.string.mileage_attempt_unavailable
    MileageAuditEngine.RouteAttemptOutcome.IDENTITY_UNVERIFIED->R.string.mileage_attempt_identity_unverified
    MileageAuditEngine.RouteAttemptOutcome.IDENTITY_CONFLICT->R.string.mileage_route_conflict
    MileageAuditEngine.RouteAttemptOutcome.CANCELLED->R.string.mileage_attempt_cancelled
    MileageAuditEngine.RouteAttemptOutcome.TRANSPORT_ERROR->R.string.mileage_attempt_transport_error
    MileageAuditEngine.RouteAttemptOutcome.INCOMPLETE->R.string.mileage_attempt_incomplete
})

@Composable
private fun MileageRouteAttemptDetails(attempt:MileageAuditEngine.RouteAttemptSummary?) {
    if(attempt==null) {
        Text(stringResource(R.string.mileage_attempt_not_tested),fontSize=11.sp,color=TextMuted)
        return
    }
    val stamp=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
        java.text.DateFormat.SHORT).format(java.util.Date(attempt.startedAtMs))
    Text(stringResource(R.string.mileage_attempt_status,stamp,mileageRouteAttemptLabel(attempt.outcome)),
        fontSize=11.sp,color=if(attempt.outcome==MileageAuditEngine.RouteAttemptOutcome.IDENTITY_CONFLICT)WarnRed else TextMuted)
    if(attempt.identityOnly) Text(stringResource(R.string.mileage_route_probe_only),fontSize=10.sp,color=TextMuted)
    if(attempt.unsupportedDids>0) Text(stringResource(R.string.mileage_attempt_unsupported_dids,
        attempt.unsupportedDids),fontSize=10.sp,color=TextMuted)
    attempt.stopReason?.let { Text(it,fontSize=10.sp,color=TextMuted,fontFamily=FontFamily.Monospace) }
}

@Composable
private fun mileageComparisonLabel(value:MileageAuditEngine.ComparisonOutcome):String = stringResource(when(value){
    MileageAuditEngine.ComparisonOutcome.NO_BASELINE->R.string.mileage_comparison_no_baseline
    MileageAuditEngine.ComparisonOutcome.WIDTH_CHANGED->R.string.mileage_comparison_width_changed
    MileageAuditEngine.ComparisonOutcome.DISPLAY_DECREASED->R.string.mileage_comparison_display_decreased
    MileageAuditEngine.ComparisonOutcome.DISTANCE_TOO_SHORT->R.string.mileage_comparison_short
    MileageAuditEngine.ComparisonOutcome.COUNTER_UNCHANGED->R.string.mileage_comparison_unchanged
    MileageAuditEngine.ComparisonOutcome.COUNTER_DECREASED->R.string.mileage_comparison_decreased
    MileageAuditEngine.ComparisonOutcome.NO_MATCHING_SCALE->R.string.mileage_comparison_scale_mismatch
    MileageAuditEngine.ComparisonOutcome.CORRELATED->R.string.mileage_comparison_correlated
})

@Composable
fun MileageScreen(
    report: MileageAuditReport?,
    onRefreshAudit: () -> Unit,
    onSaveReport: () -> Unit,
    exploration:MileageAuditEngine.Exploration?=null,
    exploring:Boolean=false,
    explorationMessage:String="",
    candidates:List<MileageAuditEngine.Candidate> = emptyList(),
    onExplore:(MileageAuditEngine.Route,String,String,String,String,Boolean,Boolean)->Unit={_,_,_,_,_,_,_->},
    onStop:()->Unit={},
    onExportExploration:(Boolean)->Unit={},
    onRestoreExploration:()->Unit={},
    history:List<MileageAuditEngine.Exploration> = emptyList(),
    onSelectHistory:(Long,MileageAuditEngine.Route)->Unit={_,_->},
    standardAuditBusy:Boolean=false,
    routeInventory:List<MileageAuditEngine.RouteInventoryEntry> = emptyList(),
    supportedVehicle:Boolean=true,
    onProbeRoute:(MileageAuditEngine.Route,Boolean)->Unit={_,_->},
    onExportRouteInventory:()->Unit={},
    onStopAudit:()->Unit={},
    externalBusy:Boolean=false,
    standardReadAvailable:Boolean=true,
    selectedVin:String="",
    connectionGeneration:Long=0L,
    auditMessage:String?=null,
    retainedVerifiedReport:MileageAuditReport?=null,
    onStopBlockingConsole:(()->Unit)?=null,
    onOpenAdapter:(()->Unit)?=null,
    onOpenVehicle:(()->Unit)?=null
) {
    val selectedReport = report?.let { MileageAuditEngine.forSelectedVehicle(selectedVin, it) }
    val french=LocalConfiguration.current.locales[0].language=="fr"
    fun tr(fr:String,en:String)=if(french)fr else en
    // Never carry another vehicle's odometer baseline or exploratory plan
    // into the newly selected VIN. Reconnects for the same VIN retain inputs.
    var route by remember(selectedVin) { mutableStateOf(MileageAuditEngine.Route.BCM) }
    var menu by remember(selectedVin, connectionGeneration) { mutableStateOf(false) }
    var dids by remember(selectedVin) { mutableStateOf("") }
    var km by remember(selectedVin) { mutableStateOf("") }
    var notes by remember(selectedVin) { mutableStateOf("") }
    var interval by remember(selectedVin) { mutableStateOf("100") }
    var includeFaultHistory by remember(selectedVin) { mutableStateOf(true) }
    var historyMenu by remember(selectedVin, connectionGeneration) { mutableStateOf(false) }
    var confirmed by remember(selectedVin, supportedVehicle, connectionGeneration) { mutableStateOf(false) }
    val validRouteVin = selectedVin.trim().uppercase(java.util.Locale.ROOT).matches(Regex("[A-HJ-NPR-Z0-9]{17}"))
    val routeVinMatchesCamaro = com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(selectedVin) &&
        com.camarodiag.gen5.domain.model.VehicleVinMatcher.modelYearFromVin(selectedVin) == 2012
    val selectedAvailability=routeInventory.firstOrNull { it.route==route }?.availability
    LaunchedEffect(selectedAvailability, externalBusy, standardAuditBusy, exploring) {
        if (selectedAvailability != MileageAuditEngine.RouteAvailability.AVAILABLE ||
            externalBusy || standardAuditBusy || exploring) confirmed = false
    }
    val list=remember(dids){runCatching { MileageAuditEngine.parseDidList(dids) }.getOrNull()}
    val validKm=km.replace(',','.').toDoubleOrNull()?.let { it.isFinite()&&it in 0.0..10_000_000.0 }==true
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.mileage_consistency))
                if (externalBusy) Text(stringResource(R.string.can_sniffer_busy),
                    color = TextMuted, fontSize = 12.sp)
                if (selectedReport == null || selectedReport.readings.none { it.usableKmValue != null }) {
                    Text(stringResource(R.string.mileage_gds2_definition_not_live),
                        color = TextMuted, fontSize = 12.sp)
                }
                if (!standardReadAvailable) Text(stringResource(R.string.control_read_channel_missing),
                    color = CamaroAmber, fontSize = 12.sp)
                onStopBlockingConsole?.let { stop ->
                    OutlinedButton(onClick=stop,modifier=Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.can_stop_blocking_capture))
                    }
                }
                // Navigation is not a diagnostic command. When a rejected
                // passive monitor leaves the common admission busy, keep the
                // adapter recovery route visible even if standard OBD is supported.
                if ((!standardReadAvailable || externalBusy) && onOpenAdapter != null)
                    OutlinedButton(onClick = onOpenAdapter,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.control_open_adapter))
                    }
                val vehicleSelectionNeedsAttention = !validRouteVin ||
                    (supportedVehicle && !routeVinMatchesCamaro) ||
                    report?.let { MileageAuditEngine.standardVinStatus(selectedVin,it.vin) ==
                        MileageAuditEngine.StandardVinStatus.MISMATCH } == true
                if (vehicleSelectionNeedsAttention) {
                    if (!validRouteVin) Text(stringResource(R.string.mileage_audit_vin_selection_missing),
                        color=CamaroAmber,fontSize=12.sp)
                    if (validRouteVin && supportedVehicle && !routeVinMatchesCamaro)
                        Text(stringResource(R.string.control_body_profile_mismatch), color=CamaroAmber,fontSize=12.sp)
                    onOpenVehicle?.let { open ->
                        OutlinedButton(onClick=open,modifier=Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.tab_vehicle))
                        }
                    }
                }
                auditMessage?.let { Text(it, color = CamaroAmber, fontSize = 12.sp) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (standardAuditBusy) {
                        OutlinedButton(onClick = onStopAudit, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.can_sniffer_stop))
                        }
                    } else {
                        // Even if Mode 01 is unavailable (for example an enhanced-only
                        // J2534 bridge), refresh must produce an explicit
                        // unavailable result instead of trapping the odometer
                        // page in the generic "no result" state. The ViewModel
                        // checks transport admission and sends no unsupported PID.
                        OutlinedButton(onClick = onRefreshAudit,
                            enabled = !exploring && !externalBusy,
                            modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.mileage_reread))
                        }
                    }
                    Button(onClick = onSaveReport,enabled=report!=null&&!standardAuditBusy&&!exploring,
                        modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.common_save))
                    }
                }
            }
        }
        if (report == null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Aucun kilométrage vérifié disponible",
                            "No verified mileage available"), fontWeight = FontWeight.Bold)
                        Text(stringResource(if (standardAuditBusy) R.string.mileage_audit_running
                            else R.string.mileage_audit_no_result), color = TextMuted, fontSize = 13.sp)
                        Text(if (standardAuditBusy)
                            tr("Les valeurs ne s'afficheront qu'après une réponse valide du calculateur.",
                                "Values appear only after a valid ECU response.")
                            else tr("Appuyez sur Relire pour interroger les sources OBD disponibles. Certaines Camaro ne publient aucun odomètre par les PID standard ; la découverte de DID ne constitue pas une mesure.",
                                "Choose Reread to query available OBD sources. Some Camaros do not expose an odometer through standard PIDs; DID discovery is not a measurement."),
                            fontSize = 12.sp, color = TextMuted)
                    }
                }
            }
        }
        // A past value remains useful when the latest read is incomplete,
        // but must never become the current mileage or an exportable result.
        val retained=retainedVerifiedReport?.takeIf{past->
            MileageAuditEngine.standardVinStatus(selectedVin,past.vin)==MileageAuditEngine.StandardVinStatus.MATCHED&&
                past.readings.any{it.moduleId=="OBD_A6"&&it.usableKmValue!=null}&&
                selectedReport?.readings?.any{it.moduleId=="OBD_A6"&&it.usableKmValue!=null}!=true
        }
        if(retained!=null)item{
            Card(colors=CardDefaults.cardColors(containerColor=UpdateCardSurface)){
                Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(tr("Dernière mesure OBD vérifiée — historique de session",
                        "Last verified OBD reading — session history"),fontWeight=FontWeight.Bold,color=CamaroAmber)
                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(retained.timestamp)),
                        fontSize=11.sp,color=TextMuted)
                    for(row in retained.readings.filter{it.moduleId=="OBD_A6"}){
                        row.usableKmValue?.let{km->
                            Text(String.format(Locale.getDefault(),"%,.1f km",km),fontFamily=FontFamily.Monospace)
                        }
                    }
                    Text(tr("Valeur antérieure, pas une nouvelle lecture ni une vérification intercalculateurs.",
                        "Earlier reading, not a fresh measurement or cross-ECU verification."),fontSize=12.sp,color=TextMuted)
                }
            }
        }
        selectedReport?.let { rep ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = if (rep.hasDiscrepancy) Color(0xFF3B1518) else SurfaceElevated)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.mileage_engineering_summary,
                                rep.vin.ifBlank { stringResource(R.string.obd_not_available) }),
                            fontWeight = FontWeight.Bold,
                            color = if (rep.hasDiscrepancy) WarnRed else if (rep.readings.any { it.usableKmValue != null }) TextPrimary else CamaroAmber
                        )
                        Text(java.text.DateFormat.getDateTimeInstance(
                            java.text.DateFormat.SHORT, java.text.DateFormat.SHORT
                        ).format(java.util.Date(rep.timestamp)), fontSize = 11.sp, color = TextMuted)
                        // A missing VIN and a mismatched physical VIN require different
                        // recovery steps; do not hide them in a generic unavailable row.
                        if (rep.readings.any { it.moduleId == "OBD_A6" } ||
                            MileageAuditEngine.standardVinStatus(selectedVin, rep.vin) != MileageAuditEngine.StandardVinStatus.MATCHED) {
                            val vinWarning = when (MileageAuditEngine.standardVinStatus(selectedVin, rep.vin)) {
                                MileageAuditEngine.StandardVinStatus.SELECTION_MISSING -> R.string.mileage_audit_vin_selection_missing
                                MileageAuditEngine.StandardVinStatus.ECU_UNVERIFIED -> R.string.mileage_audit_vin_ecu_unverified
                                MileageAuditEngine.StandardVinStatus.MISMATCH -> R.string.mileage_audit_vin_mismatch
                                MileageAuditEngine.StandardVinStatus.MATCHED -> null
                            }
                            vinWarning?.let { Text(stringResource(it), color = CamaroAmber, fontSize = 12.sp) }
                        }
                        Text(localizedMileageSummary(rep), fontSize = 13.sp)
                    }
                }
            }
            // A successful A6 read must not hide a missing BCM/IPC or raw D3.
            // Every source in the exported report must remain visible here.
            items(rep.readings) { item ->
                val usableKm = item.usableKmValue
                val confColor = when (if (usableKm == null) ConfidenceLevel.UNAVAILABLE else item.confidence) {
                    ConfidenceLevel.HIGH -> OkGreen
                    ConfidenceLevel.MODERATE -> CamaroAmber
                    ConfidenceLevel.UNAVAILABLE -> TextMuted
                }
                Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(localizedMileageSourceName(item), fontWeight = FontWeight.Bold)
                            Text(
                                text = usableKm?.let { "${String.format(Locale.getDefault(), "%,.1f", it)} km" } ?: stringResource(R.string.obd_not_available),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (usableKm != null) CamaroBlue else TextMuted
                            )
                        }
                        Text(localizedMileageDetails(item), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = TextMuted)
                        Text(if (item.moduleId in setOf("ECM_A6", "OBD_A6") && usableKm != null)
                            stringResource(R.string.mileage_reported_odometer_confidence)
                        else localizedMileageConfidence(if (usableKm == null) ConfidenceLevel.UNAVAILABLE else item.confidence),
                            color = confColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        if (item.kmValue != null && usableKm == null) {
                            Text(tr("Valeur brute non vérifiée ; exclue du bilan.","Unverified raw value; excluded from summary."),
                                fontSize = 12.sp, color = TextMuted)
                        }
                        Text(localizedMileageCaveat(item), fontSize = 12.sp, color = TextMuted)
                    }
                }
            }
        }
        item {
            Card(colors=CardDefaults.cardColors(containerColor = UpdateCardSurface)){
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text(tr("Explorateur GMLAN 0x22 – Camaro 2012","GMLAN 0x22 explorer – 2012 Camaro"),fontWeight=FontWeight.Bold)
                    Text(tr("Lecture seule, véhicule immobilisé. Adresses candidates ; aucun DID kilométrique présumé.",
                        "Read only, vehicle stationary. Candidate routes; no assumed odometer DID."),fontSize=12.sp)
                    if(routeInventory.isNotEmpty()){
                        if(supportedVehicle) Text(stringResource(R.string.mileage_bcm_storage_reference),
                            color=TextMuted,fontSize=11.sp)
                        Text(stringResource(R.string.mileage_route_inventory_title),fontWeight=FontWeight.Bold)
                        Text(stringResource(R.string.mileage_route_inventory_hint),fontSize=11.sp,color=TextMuted)
                        routeInventory.forEach { entry ->
                            val available=entry.availability==MileageAuditEngine.RouteAvailability.AVAILABLE
                            OutlinedButton(onClick={
                                route=entry.route;confirmed=false
                            },enabled=!exploring&&!standardAuditBusy&&supportedVehicle,
                                modifier=Modifier.fillMaxWidth()){
                                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(3.dp)){
                                    Text("%s · %03X/%03X · %s".format(entry.route.name,entry.route.tx,entry.route.rx,entry.route.bus.name),
                                        fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                                    Text(mileageRouteAvailabilityLabel(entry.availability),fontSize=11.sp,
                                        color=if(available)OkGreen else TextMuted)
                                    Text(mileageRouteEvidenceLabel(entry.evidence),fontSize=11.sp,
                                        color=if(entry.evidence==MileageAuditEngine.RouteEvidence.IDENTITY_CONFLICT)WarnRed else TextMuted)
                                    val stampFormat=java.text.DateFormat.getDateTimeInstance(
                                        java.text.DateFormat.SHORT,java.text.DateFormat.SHORT)
                                    MileageRouteAttemptDetails(entry.lastAttempt)
                                    entry.captureStartedAtMs?.let { time ->
                                        Text(stringResource(R.string.mileage_route_evidence_time,
                                            stampFormat.format(java.util.Date(time))),fontSize=10.sp,color=TextMuted)
                                    }
                                    entry.measurementStartedAtMs?.let { time ->
                                        Text(stringResource(R.string.mileage_route_measurement_time,
                                            stampFormat.format(java.util.Date(time))),fontSize=10.sp,color=TextMuted)
                                        Text(stringResource(R.string.mileage_route_inventory_counts,
                                            entry.positiveDids,entry.candidateDids,entry.remainingDids),fontSize=10.sp)
                                    }
                                }
                            }
                        }
                    }
                    if(routeInventory.isNotEmpty()){
                        OutlinedButton(onClick=onExportRouteInventory,
                            enabled=!exploring&&!standardAuditBusy&&supportedVehicle,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.mileage_route_export))
                        }
                    }
                    if(!supportedVehicle)Text(stringResource(R.string.mileage_route_2012_only),fontSize=12.sp,color=CamaroAmber)
                    Box{
                        OutlinedButton(onClick={menu=true},enabled=!exploring&&!standardAuditBusy&&supportedVehicle){
                            Text("${route.name} • %03X / %03X • %s".format(route.tx,route.rx,route.bus.name))
                        }
                        DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                            MileageAuditEngine.Route.entries.forEach { target->
                                DropdownMenuItem(text={Text(target.name+" • "+target.bus.name)},onClick={
                                    route=target;menu=false;confirmed=false
                                })
                            }
                        }
                    }
                    selectedAvailability?.let {
                        Text(mileageRouteAvailabilityLabel(it),fontSize=12.sp,color=TextMuted)
                    }
                    OutlinedTextField(dids,{dids=it.take(4000);confirmed=false},enabled=!exploring,
                        label={Text(tr("DID hex : liste ou plage (max. 500)","Hex DIDs: list or range (max 500)"))},
                        supportingText={Text(tr("Ex. F190, F180. Aucun balayage automatique.","E.g. F190, F180. No automatic sweep."))},
                        modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(km,{km=it.take(16);confirmed=false},enabled=!exploring,singleLine=true,
                        label={Text(tr("Kilométrage affiché (km)","Displayed odometer (km)"))},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(notes,{notes=it.take(256)},enabled=!exploring,
                        label={Text(tr("Notes / avant ou après trajet","Notes / before or after drive"))},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(interval,{interval=it.filter(Char::isDigit).take(3)},enabled=!exploring,singleLine=true,
                        label={Text(tr("Intervalle (40–150 ms)","Interval (40–150 ms)"))},modifier=Modifier.fillMaxWidth())
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Checkbox(checked=includeFaultHistory,onCheckedChange={includeFaultHistory=it;confirmed=false},enabled=!exploring)
                        Column {
                            Text(stringResource(R.string.mileage_include_fault_history),fontSize=12.sp)
                            Text(stringResource(R.string.mileage_include_fault_history_hint),fontSize=11.sp,color=TextMuted)
                        }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Checkbox(checked=confirmed,onCheckedChange={confirmed=it},enabled=!exploring)
                        Text(tr("Je confirme le calculateur, le véhicule et le bus sélectionnés.",
                            "I confirm the selected ECU, vehicle and bus."),fontSize=12.sp)
                    }
                    if (!validRouteVin) Text(tr("Renseignez le VIN complet du véhicule dans sa configuration avant de sonder un calculateur.",
                        "Set the full vehicle VIN in vehicle setup before probing an ECU."), color=CamaroAmber,fontSize=12.sp)
                    if (supportedVehicle && validRouteVin && !routeVinMatchesCamaro)
                        Text(stringResource(R.string.control_body_profile_mismatch), color=CamaroAmber,fontSize=12.sp)
                    val canReadRoute=!exploring&&!standardAuditBusy&&!externalBusy&&supportedVehicle&&validRouteVin&&
                        routeVinMatchesCamaro && selectedAvailability==MileageAuditEngine.RouteAvailability.AVAILABLE
                    OutlinedButton(onClick={onProbeRoute(route,confirmed);confirmed=false},
                        enabled=canReadRoute&&confirmed,modifier=Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.mileage_route_probe))
                    }
                    Text(stringResource(R.string.mileage_route_probe_hint),fontSize=11.sp,color=TextMuted)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Button(onClick={onExplore(route,dids,km,notes,interval,confirmed,includeFaultHistory);confirmed=false},
                            enabled=canReadRoute&&confirmed&&list!=null&&validKm&&(interval.toIntOrNull()?:0) in 40..150){
                            Text(tr("Explorer","Explore"))
                        }
                        OutlinedButton(onClick=onStop,enabled=exploring){Text(tr("Arrêter","Stop"))}
                        OutlinedButton(onClick={onExportExploration(false)},enabled=!exploring&&exploration!=null){Text("CSV")}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        OutlinedButton(onClick={onExportExploration(true)},enabled=!exploring&&exploration!=null,
                            modifier=Modifier.weight(1f)){
                            Text("JSONL")
                        }
                        OutlinedButton(onClick=onRestoreExploration,enabled=!exploring,modifier=Modifier.weight(1f)){
                            Text(stringResource(R.string.mileage_history_restore))
                        }
                    }
                    Text(stringResource(R.string.mileage_history_hint),fontSize=11.sp,color=TextMuted)
                    if(history.isNotEmpty()) {
                        Box {
                            OutlinedButton(onClick={historyMenu=true},enabled=!exploring,
                                modifier=Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.mileage_history_select,history.size))
                            }
                            DropdownMenu(expanded=historyMenu,onDismissRequest={historyMenu=false}) {
                                history.asReversed().forEach { saved ->
                                    val stamp=java.text.DateFormat.getDateTimeInstance(
                                        java.text.DateFormat.SHORT,java.text.DateFormat.SHORT)
                                        .format(java.util.Date(saved.startedAtMs))
                                    DropdownMenuItem(text={
                                        Column {
                                            Text("${saved.plan.route.name} · $stamp")
                                            Text(if(saved.plan.identityOnly)stringResource(R.string.mileage_route_probe_only)
                                                else stringResource(R.string.mileage_history_entry,
                                                    saved.plan.displayedKm,saved.attempts.size),fontSize=11.sp)
                                            Text(stringResource(if(saved.vinRechecked)R.string.mileage_history_verified
                                                else R.string.mileage_history_unverified),fontSize=10.sp)
                                        }
                                    },onClick={
                                        historyMenu=false
                                        onSelectHistory(saved.startedAtMs,saved.plan.route)
                                    })
                                }
                            }
                        }
                    }
                    exploration?.let { pass->
                        Text("${pass.plan.route.name} · ${pass.attempts.size} · ${pass.stopReason?:if(pass.completed)"COMPLETE"else "RUNNING"}",
                            fontFamily=FontFamily.Monospace,fontSize=12.sp)
                        Text(stringResource(R.string.mileage_capture_timestamp,
                            java.text.DateFormat.getDateTimeInstance().format(java.util.Date(pass.startedAtMs))),
                            fontSize=11.sp,color=TextMuted)
                        Text(stringResource(when{
                            pass.plan.identityOnly->R.string.mileage_route_probe_only
                            pass.plan.includeFaultHistory->R.string.mileage_fault_history_requested
                            else->R.string.mileage_fault_history_skipped
                        }),fontSize=11.sp,color=TextMuted)
                        pass.observedVin?.let { Text("VIN ECU: $it",fontSize=12.sp) }
                        Text(when {
                            pass.identityConflict -> tr("Conflit d'identité : aucune hypothèse de kilométrage exploitable",
                                "Identity conflict: no usable mileage hypothesis")
                            pass.vinRechecked -> tr("VIN contrôlé avant/après","VIN checked before/after")
                            else -> tr("Identité non revérifiée","Identity not rechecked")
                        },fontSize=11.sp,color=if(pass.identityConflict)WarnRed else TextMuted)
                        if(pass.plan.vehicleContext==null) Text(
                            tr("Capture historique ancienne : profil véhicule non conservé. Les observations brutes restent consultables, mais aucune comparaison inter-captures n'est calculée.",
                                "Legacy capture: selected vehicle profile was not retained. Raw observations remain available, but cross-capture comparison is disabled."),
                            fontSize=11.sp,color=CamaroAmber)
                        if(pass.context.isNotEmpty()){
                            Text(tr("Identification / historiques de défauts (brut)",
                                "Identity / fault records (raw)"),fontWeight=FontWeight.Bold,fontSize=12.sp)
                            pass.context.takeLast(10).forEach { row->
                                Text(row.kind.name+" "+row.requestHex+" "+row.status+" "+
                                    row.responseHex.orEmpty().take(96),fontFamily=FontFamily.Monospace,fontSize=11.sp)
                                row.wireEvidence?.let { evidence->
                                    Text(tr("Réponse transport rejetée (voir export complet)","Rejected wire response (see full export)")+
                                        " · "+evidence.transport+" · "+evidence.originalCharacters,
                                        fontSize=11.sp,color=CamaroAmber)
                                }
                            }
                            Text(tr("Les données figées ne sont pas des odomètres décodés.",
                                "Frozen data are not decoded odometers."),fontSize=12.sp)
                        }
                        val compatibleDids=remember(pass,exploring){
                            if(exploring)emptyList()else MileageAuditEngine.distanceCompatibleDids(pass)
                        }
                        val reviews=remember(history,pass,exploring){
                            if(exploring)emptyList()else MileageAuditEngine.reviewHistory(history,pass)
                        }
                        val reviewByDid=remember(reviews){reviews.associateBy { it.did }}
                        var attemptFilter by remember(pass.startedAtMs,pass.plan.route){mutableStateOf("ALL")}
                        var attemptPage by remember(pass.startedAtMs,pass.plan.route,attemptFilter){mutableStateOf(0)}
                        val eligibleDids=remember(pass,exploring){
                            if(exploring)emptySet()else pass.capture.observations.map { it.did }.toSet()
                        }
                        val remainingDids=remember(pass,exploring){
                            if(exploring)emptyList()else pass.remainingDids
                        }
                        val filtered=remember(pass,attemptFilter,compatibleDids,reviewByDid,eligibleDids,remainingDids,exploring){
                            if(exploring)emptyList()else when(attemptFilter){
                                "COMPATIBLE"->pass.attempts.filter { it.did in compatibleDids &&
                                    it.did in eligibleDids && it.status==MileageAuditEngine.ReplyStatus.POSITIVE_62 }
                                "CORRELATED"->pass.attempts.filter { reviewByDid[it.did]?.outcome==
                                    MileageAuditEngine.ComparisonOutcome.CORRELATED &&
                                    it.did in eligibleDids && it.status==MileageAuditEngine.ReplyStatus.POSITIVE_62 }
                                "UNRESOLVED"->pass.attempts.filter { it.did in remainingDids }
                                else->pass.attempts
                            }
                        }
                        if(!exploring&&pass.attempts.isNotEmpty()){
                            Text(stringResource(R.string.mileage_review_title),fontWeight=FontWeight.Bold)
                            Text(stringResource(R.string.mileage_review_summary,compatibleDids.size,
                                reviews.count { it.outcome==MileageAuditEngine.ComparisonOutcome.CORRELATED }),
                                fontSize=12.sp,color=TextMuted)
                            var filterMenu by remember { mutableStateOf(false) }
                            Box {
                                val labels=mapOf("ALL" to R.string.mileage_review_all,
                                    "COMPATIBLE" to R.string.mileage_review_compatible,
                                    "CORRELATED" to R.string.mileage_review_correlated,
                                    "UNRESOLVED" to R.string.mileage_review_unresolved)
                                OutlinedButton(onClick={filterMenu=true}){
                                    Text(stringResource(labels.getValue(attemptFilter)))
                                }
                                DropdownMenu(expanded=filterMenu,onDismissRequest={filterMenu=false}){
                                    labels.forEach { (key,label)->
                                        DropdownMenuItem(text={Text(stringResource(label))},onClick={
                                            attemptFilter=key;filterMenu=false
                                        })
                                    }
                                }
                            }
                            if(filtered.isEmpty())Text(stringResource(R.string.mileage_review_no_rows),fontSize=12.sp)
                            else {
                                val pageCount=(filtered.size+19)/20
                                val page=attemptPage.coerceIn(0,pageCount-1)
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                                    verticalAlignment=Alignment.CenterVertically){
                                    OutlinedButton(onClick={attemptPage=page-1},enabled=page>0){Text("‹")}
                                    Text(stringResource(R.string.mileage_review_page,page+1,pageCount,filtered.size),fontSize=11.sp)
                                    OutlinedButton(onClick={attemptPage=page+1},enabled=page+1<pageCount){Text("›")}
                                }
                            }
                        }
                        val visible=if(exploring)pass.attempts.takeLast(10)else
                            filtered.drop(attemptPage.coerceIn(0,((filtered.size+19)/20-1).coerceAtLeast(0))*20).take(20)
                        visible.forEach { row->
                            Text("%04X %s %s".format(row.did,row.status.name,row.rawHex.orEmpty().take(96)),
                                fontFamily=FontFamily.Monospace,fontSize=11.sp)
                            row.wireEvidence?.let { evidence->
                                Text(tr("Réponse transport rejetée (voir export complet)","Rejected wire response (see full export)")+
                                    " · "+evidence.transport+" · "+evidence.originalCharacters,
                                    fontSize=11.sp,color=CamaroAmber)
                            }
                            val conversions=MileageAuditEngine.candidateConversions(pass,row)
                            if(conversions.isNotEmpty()){
                                reviewByDid[row.did]?.let { review->
                                    Text(mileageComparisonLabel(review.outcome),fontSize=11.sp,
                                        color=if(review.outcome==MileageAuditEngine.ComparisonOutcome.CORRELATED)CamaroAmber else TextMuted)
                                    review.beforeRaw?.let { before->
                                        Text(stringResource(R.string.mileage_review_raw_change,before,review.afterRaw),
                                            fontSize=10.sp,fontFamily=FontFamily.Monospace)
                                    }
                                }
                                Text(tr("Hypothèses de distance (non validées)","Unverified distance hypotheses")+
                                    ": "+conversions.entries.joinToString(" · ") { (scale,value)->
                                        "%s %.2f km".format(scale.name,value)
                                    },fontSize=10.sp,color=TextMuted)
                            }
                        }
                        Text(tr("Heures moteur cumulées : non identifiées. Heures du cycle : non identifiées.",
                            "Lifetime engine hours: unidentified. Current-cycle hours: unidentified."),fontSize=12.sp)
                        if(!exploring&&remainingDids.isNotEmpty()){
                            OutlinedButton(onClick={
                                route=pass.plan.route
                                dids=remainingDids.joinToString(","){it.toString(16).uppercase().padStart(4,'0')}
                                km=pass.plan.displayedKm.toString();includeFaultHistory=pass.plan.includeFaultHistory;confirmed=false
                            }){Text(tr("Charger les DID non terminés","Load remaining DIDs"))}
                        }
                        if(!exploring&&compatibleDids.isNotEmpty()){
                            OutlinedButton(onClick={
                                route=pass.plan.route
                                dids=compatibleDids.joinToString(","){it.toString(16).uppercase().padStart(4,'0')}
                                km="";includeFaultHistory=pass.plan.includeFaultHistory;confirmed=false
                            }){Text(stringResource(R.string.mileage_review_prepare_compatible,compatibleDids.size))}
                        }
                        if(!exploring&&eligibleDids.isNotEmpty()){
                            OutlinedButton(onClick={
                                route=pass.plan.route
                                dids=eligibleDids.joinToString(","){it.toString(16).uppercase().padStart(4,'0')}
                                km="";includeFaultHistory=pass.plan.includeFaultHistory;confirmed=false
                            }){Text(tr("Préparer le relevé après trajet","Prepare after-drive capture"))}
                        }
                    }
                    if(explorationMessage.isNotBlank())Text(explorationMessage,fontSize=12.sp,color=TextMuted)
                    candidates.take(30).forEach { c->
                        Text("%s %04X %s : %.1f → %.1f km".format(c.route.name,c.did,c.scale.name,c.beforeKm,c.afterKm),
                            color=CamaroAmber,fontSize=12.sp)
                        Text(if(c.vinRecheckedAtBothCaptures)
                            tr("VIN relu aux deux relevés","VIN rechecked at both captures")
                        else tr("VIN non revalidé aux deux relevés : hypothèse uniquement",
                            "VIN not rechecked at both captures: hypothesis only"),
                            color=if(c.vinRecheckedAtBothCaptures)TextMuted else CamaroAmber,fontSize=10.sp)
                        if(c.beforeTimestampMs!=null && c.afterTimestampMs!=null) {
                            val format=java.text.DateFormat.getDateTimeInstance(
                                java.text.DateFormat.SHORT,java.text.DateFormat.MEDIUM)
                            Text(tr("Relevés comparés : ","Compared captures: ")+
                                format.format(java.util.Date(c.beforeTimestampMs!!))+" → "+
                                format.format(java.util.Date(c.afterTimestampMs!!)),
                                color=TextMuted,fontSize=10.sp)
                        }
                    }
                    if(candidates.isNotEmpty())Text(tr("Corrélation seulement : stockage indépendant non vérifié.",
                        "Correlation only: independent storage not verified."),fontSize=12.sp)
                }
            }
        }

    }
}

@Composable
private fun GuideTopicCard(titleRes: Int, descriptionRes: Int, target: DiagTab? = null,
                           onOpen: (DiagTab) -> Unit = {}) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(titleRes),
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Text(
                stringResource(descriptionRes),
                color = TextPrimary,
                fontSize = 14.sp
            )
            if (target != null) {
                OutlinedButton(onClick = { onOpen(target) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.guide_open_screen, stringResource(target.labelResourceId)))
                }
            }
        }
    }
}

internal data class GuideTask(val title: Int, val body: Int, val destination: DiagTab)

internal fun guideTasks(ownerTestsAllowed: Boolean): List<GuideTask> = buildList {
    add(GuideTask(R.string.guide_codes_title, R.string.guide_codes_body, DiagTab.DTCS))
    add(GuideTask(R.string.guide_live_title, R.string.guide_live_body, DiagTab.LIVE))
    add(GuideTask(R.string.guide_can_title, R.string.guide_can_body, DiagTab.CAN_SNIFFER))
    add(GuideTask(R.string.guide_modules_title, R.string.guide_modules_body, DiagTab.MODULES))
    add(GuideTask(R.string.guide_mileage_title, R.string.guide_mileage_body, DiagTab.MILEAGE))
    add(GuideTask(R.string.guide_maps_title, R.string.guide_maps_body, DiagTab.CALIBRATION))
    if (ownerTestsAllowed) add(GuideTask(R.string.guide_tests_title, R.string.guide_tests_body, DiagTab.FUNCTIONAL_TESTS))
    add(GuideTask(R.string.guide_updates_title, R.string.guide_updates_body, DiagTab.UPDATES))
    add(GuideTask(R.string.guide_about_title, R.string.guide_about_body, DiagTab.ABOUT))
}

@Composable
fun HardwareGuideScreen(ownerTestsAllowed: Boolean = false,
    guideAssistant:(@Composable ()->Unit)?=null,onOpen: (DiagTab) -> Unit = {}) {
    var showAdapterDetails by remember { mutableStateOf(false) }
    var showLegacyGuide by remember(ownerTestsAllowed){mutableStateOf(false)}
    val french=LocalConfiguration.current.locales[0].language=="fr"
    var search by remember { mutableStateOf("") }
    val quickStart = listOf(
        GuideTask(R.string.guide_vehicle_step_title, R.string.guide_vehicle_step_body, DiagTab.SETUP),
        GuideTask(R.string.guide_connect_step_title, R.string.guide_connect_step_body, DiagTab.ADAPTER),
        GuideTask(R.string.guide_scan_step_title, R.string.guide_scan_step_body, DiagTab.OBD_SCAN)
    )
    val features = guideTasks(ownerTestsAllowed)
    // Resolve localized strings in composition before filtering, not inside a lazy builder.
    val visibleFeatures = features.filter { task ->
        val heading = stringResource(task.title)
        val body = stringResource(task.body)
        val tab = stringResource(task.destination.labelResourceId)
        search.isBlank() || listOf(heading, body, tab).any { it.contains(search.trim(), ignoreCase = true) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(stringResource(R.string.guide_title))
                Text(stringResource(R.string.guide_intro), color = TextPrimary, fontSize = 14.sp)
                if(guideAssistant!=null)guideAssistant()
                else KnowledgeGuideAssistant(null,KnowledgeContext(),french,ownerTestsAllowed)
                OutlinedButton(onClick={showLegacyGuide=!showLegacyGuide},modifier=Modifier.fillMaxWidth()){
                    Text(if(french) "Guide détaillé et raccourcis" else "Detailed guide and shortcuts")
                }
                if(showLegacyGuide) OutlinedTextField(value = search, onValueChange = { search = it.take(80) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.guide_search_tasks)) })
            }
        }
        if(showLegacyGuide){
        item {
            Text(
                stringResource(R.string.guide_quick_start),
                color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 17.sp
            )
        }
        items(quickStart, key = { "quick-" + it.destination.name }) { task -> GuideTopicCard(task.title, task.body, task.destination, onOpen) }
        item {
            Text(
                stringResource(R.string.guide_choose_task),
                color = CamaroAmber, fontWeight = FontWeight.Bold, fontSize = 17.sp
            )
        }
        if (visibleFeatures.isEmpty()) item {
            Text(stringResource(R.string.guide_no_matching_task), color = TextMuted)
            TextButton(onClick = { search = "" }) { Text(stringResource(R.string.guide_reset_search)) }
        }
        items(visibleFeatures, key = { "feature-" + it.destination.name }) { task -> GuideTopicCard(task.title, task.body, task.destination, onOpen) }
        item {
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { showAdapterDetails = !showAdapterDetails }
            ) {
                Text(stringResource(if (showAdapterDetails) R.string.guide_hide_adapters else R.string.guide_show_adapters))
            }
        }
        if (showAdapterDetails) {
            item { GuideTopicCard(R.string.guide_adapter_basic_title, R.string.guide_adapter_basic_body) }
            item { GuideTopicCard(R.string.guide_adapter_stn_title, R.string.guide_adapter_stn_body, DiagTab.ADAPTER, onOpen) }
            item { GuideTopicCard(R.string.guide_adapter_j2534_title, R.string.guide_adapter_j2534_body, DiagTab.ADAPTER, onOpen) }
            item { GuideTopicCard(R.string.guide_adapter_doip_title, R.string.guide_adapter_doip_body, DiagTab.CALIBRATION, onOpen) }
            item { GuideTopicCard(R.string.guide_adapter_native_title, R.string.guide_adapter_native_body, DiagTab.UPDATES, onOpen) }
            item { GuideTopicCard(R.string.guide_adapter_advanced_title, R.string.guide_adapter_advanced_body) }
        }
        }
        // Mandatory safety guidance is never hidden behind model availability.
        item { GuideTopicCard(R.string.guide_safety_title, R.string.guide_safety_body) }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun SettingsScreen(
    lang: AppLanguage,
    units: UnitSystem,
    vehicle: VehicleProfile,
    adapter: AdapterCapabilities,
    lastConnectionProfile: SavedObdConnectionProfile?,
    sessions: List<com.camarodiag.gen5.data.db.SavedSessionEntity>,
    onLang: (AppLanguage) -> Unit,
    followSystemLanguage: Boolean,
    onFollowSystemLanguage: () -> Unit,
    onUnits: (UnitSystem) -> Unit,
    onDeleteSession: (com.camarodiag.gen5.data.db.SavedSessionEntity) -> Unit,
    onOpenVehicle: () -> Unit,
    onOpenAdapter: () -> Unit
) {
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
    var languageExpanded by remember { mutableStateOf(false) }
    val languageFlags = mapOf(
        AppLanguage.EN to "🇬🇧", AppLanguage.FR to "🇫🇷", AppLanguage.DE to "🇩🇪",
        AppLanguage.IT to "🇮🇹", AppLanguage.ES to "🇪🇸", AppLanguage.HE to "🇮🇱",
        AppLanguage.RU to "🇷🇺", AppLanguage.ZH to "🇨🇳", AppLanguage.JA to "🇯🇵",
        AppLanguage.KO to "🇰🇷", AppLanguage.AR to "🇸🇦", AppLanguage.PT to "🇵🇹",
        AppLanguage.NL to "🇳🇱", AppLanguage.EL to "🇬🇷",
        AppLanguage.BG to "🇧🇬",
        AppLanguage.HR to "🇭🇷",
        AppLanguage.CS to "🇨🇿",
        AppLanguage.DA to "🇩🇰",
        AppLanguage.ET to "🇪🇪",
        AppLanguage.FI to "🇫🇮",
        AppLanguage.HU to "🇭🇺",
        AppLanguage.GA to "🇮🇪",
        AppLanguage.LV to "🇱🇻",
        AppLanguage.LT to "🇱🇹",
        AppLanguage.MT to "🇲🇹",
        AppLanguage.PL to "🇵🇱",
        AppLanguage.RO to "🇷🇴",
        AppLanguage.SK to "🇸🇰",
        AppLanguage.SL to "🇸🇮",
        AppLanguage.SV to "🇸🇪"
    )
    val selectedLanguageLabel = if (followSystemLanguage) {
        "📱 ${stringResource(R.string.system_language_follow_phone)}"
    } else {
        "${languageFlags[lang].orEmpty()} ${lang.label}"
    }
    val currentVehicle = "${localizedGenerationName(vehicle.generation)} • ${vehicle.modelYear} Camaro ${vehicle.engine.rpo} • ${vehicle.transmission.code} • ${vehicle.market.code} • ${vehicle.vin.ifBlank { "VIN —" }}"
    val currentAdapter = if (adapter.tier == AdapterTier.DISCONNECTED) {
        stringResource(R.string.settings_adapter_not_connected)
    } else {
        "${adapter.deviceName} • ${localizedAdapterTierName(adapter.tier)}"
    }
    val savedConnectionText = lastConnectionProfile?.let { profile ->
        val transportLabel = when (profile.transport) {
            "bluetooth" -> stringResource(R.string.settings_connection_bluetooth)
            "usb" -> stringResource(R.string.settings_connection_usb)
            "wifi" -> stringResource(R.string.settings_connection_wifi)
            else -> profile.transport
        }
        stringResource(R.string.settings_connection_details, transportLabel, profile.adapterName, profile.endpoint)
    } ?: stringResource(R.string.settings_no_last_connection)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionTitle(stringResource(R.string.settings_title))
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.vehicle_setup_header), fontWeight = FontWeight.Bold, color = CamaroAmber)
                    OutlinedButton(onClick = onOpenVehicle, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.tab_vehicle))
                    }
                    HorizontalDivider(color = TextMuted.copy(alpha = .25f))
                    Text(stringResource(R.string.adapter_section_title), fontWeight = FontWeight.Bold, color = CamaroAmber)
                    OutlinedButton(onClick = onOpenAdapter, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.tab_connect))
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.system_language_title), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.system_language_current, selectedLanguageLabel), color = CamaroAmber)
                    Box {
                        OutlinedButton(onClick = { languageExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedLanguageLabel)
                        }
                        DropdownMenu(
                            expanded = languageExpanded,
                            onDismissRequest = { languageExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("📱 ${stringResource(R.string.system_language_follow_phone)}") },
                                onClick = {
                                    onFollowSystemLanguage()
                                    languageExpanded = false
                                }
                            )
                            AppLanguage.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text("${languageFlags[option].orEmpty()} ${option.label}") },
                                    onClick = {
                                        onLang(option)
                                        languageExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    // Text(stringResource(R.string.system_language_hint), color = TextMuted, fontSize = 12.sp)
                    Text(stringResource(R.string.settings_current_vehicle), fontWeight = FontWeight.Bold)
                    Text(currentVehicle, color = TextMuted, fontSize = 12.sp)
                    Text(stringResource(R.string.settings_current_adapter), fontWeight = FontWeight.Bold)
                    Text(currentAdapter, color = if (adapter.tier == AdapterTier.DISCONNECTED) TextMuted else CamaroAmber, fontSize = 12.sp)
                    Text(stringResource(R.string.settings_last_connection), fontWeight = FontWeight.Bold)
                    Text(savedConnectionText, color = TextMuted, fontSize = 12.sp)
                    Text(stringResource(R.string.settings_unit_system), fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = units == UnitSystem.METRIC, onClick = { onUnits(UnitSystem.METRIC) }, label = { Text(stringResource(R.string.units_metric_details)) })
                        FilterChip(selected = units == UnitSystem.IMPERIAL, onClick = { onUnits(UnitSystem.IMPERIAL) }, label = { Text(stringResource(R.string.units_imperial_details)) })
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.settings_saved_sessions), fontWeight = FontWeight.Bold)
        }
        if (sessions.isEmpty()) {
            item {
                Text(stringResource(R.string.settings_no_sessions), color = TextMuted, fontSize = 13.sp)
            }
        } else {
            items(sessions) { s ->
                Card(colors = CardDefaults.cardColors(containerColor = UpdateCardSurface)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(s.vehicleLabel, fontWeight = FontWeight.Bold, color = CamaroAmber)
                            IconButton(onClick = { onDeleteSession(s) }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Delete, null, tint = WarnRed)
                            }
                        }
                        Text("${sdf.format(Date(s.timestamp))} • ${stringResource(R.string.session_vin_label, s.vin)}", fontSize = 11.sp, color = TextMuted)
                        Text(stringResource(R.string.session_dtcs_label, s.dtcSummary), fontSize = 12.sp, color = CamaroBlue)
                        Text(s.mileageSummary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
}

@Composable
private fun AdapterCapabilityLine(label: String, active: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(0.6f), fontSize = 13.sp)
        // Constrain the chip too, so translated status text cannot starve the label.
        Box(Modifier.weight(0.4f), contentAlignment = Alignment.CenterEnd) {
            BadgeChip(stringResource(if (active) R.string.adapter_capability_detected else R.string.adapter_capability_unverified), active)
        }
    }
}

@Composable
fun BadgeChip(label: String, active: Boolean) {
    Surface(
        color = if (active) OkGreen.copy(alpha = 0.2f) else WarnRed.copy(alpha = 0.2f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 11.sp,
            color = if (active) OkGreen else WarnRed,
            fontWeight = FontWeight.Bold
        )
    }
}
