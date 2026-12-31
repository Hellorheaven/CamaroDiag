package com.camarodiag.gen5.data.obd

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.camarodiag.gen5.domain.model.*
import com.camarodiag.gen5.data.obd.Obd2FeatureEngine
import com.camarodiag.gen5.data.obd.ObdCommandChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** A functional Mode 04 ACK is distinct from the subsequent observed DTC state. */
/** Native GM read exceeded its session budget after cleanup; no ECU write occurred. */
class GmlanIdentityReadTimeoutException :
    IllegalStateException("GM ECU identity read timed out after adapter restoration.")

/** A bounded candidate read stopped on an unresolved PDU; the transport is retired,
 * but its sanitized TX/RX evidence remains available for the operator audit. */
class FlexFuelCandidateReadIncompleteException(
    val report: GmlanFlexFuelCandidateRead.Report
) : IllegalStateException("FlexFuel candidate response unresolved; reconnect required.")

class ObdStationaryEvidenceRequiredException :
    IllegalStateException("Stop the vehicle and engine; fresh zero speed and RPM evidence required.")

data class StandardObdClearResult(
    val rawResponse: String,
    val snapshot: PhysicalObdDtcSnapshot?
)

class BluetoothObdManager(context: Context) {

    // Do not query the Bluetooth service while constructing the startup ViewModel.
    private val bluetoothContext = context.applicationContext
    private val bluetoothAdapter: BluetoothAdapter?
        get() = (bluetoothContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    private var outputStream: OutputStream? = null
    private val commandMutex = Mutex()
    private val commandSessionMutex = Mutex()
    // A superseded Wi-Fi handshake may finish after a new adapter selection.
    // Serialize teardown with epoch-based cleanup and state publication.
    private val adapterLifecycleLock = Any()

    private fun beginAdapterConnection(): Long = synchronized(adapterLifecycleLock) {
        disconnect()
        transportSessionEpoch.capture()
    }

    private fun disconnectIfCurrent(expectedEpoch: Long) {
        synchronized(adapterLifecycleLock) {
            if (transportSessionEpoch.isCurrent(expectedEpoch)) disconnect()
        }
    }

    /** A failed restoration retires only the transport that was modified.
     * Report the same typed failure to the UI for ELM and STN sessions. */
    private fun failUnrestorableSession(expectedEpoch:Long):Nothing {
        val kind=synchronized(adapterLifecycleLock) {
            if (!transportSessionEpoch.isCurrent(expectedEpoch))
                throw ObdSupersededSessionException(CanAdapterRestorationException())
            activeTransport.also { disconnect() }
        }
        throw CanAdapterRestorationException(kind)
    }

    private val supportedMode01PidsMutex = Mutex()
    private val mode01SupportCache = ObdPidSupportCache()
    private val usbTransport = ElmUsbTransport(context)
    private val connectorUsbContext = context.applicationContext
    private val connectorDiscoveryMutex = Mutex()
    private val wifiTransport = ElmWifiTransport()
    private val bleTransport = OBDLinkBleTransport(context)
    private var j2534BridgeTransport: J2534BridgeTransport? = null
    private var j2534BridgeRequestCanId: Int? = null
    private var j2534BridgeResponseCanId: Int? = null
    private var j2534BridgeProtocolNumber: Int? = null
    private var j2534BridgeCan29Bit: Boolean? = null
    @Volatile private var activeTransport: String = "BLUETOOTH"
    /** Atomic, testable identity for transport work across disconnect/reconnect. */
    private val transportSessionEpoch = ObdTransportSessionEpoch()
    private var activeAdapterCapabilities: AdapterCapabilities? = null
    @Volatile private var standardElmProfile = ElmObdSessionProfile.AUTO
    /** Definitive command rejection is scoped to this adapter connection, not
     * to the negotiated CAN route or active diagnostic capability. */
    @Volatile private var passiveMonitorRefused = false
    val passiveCanMonitorExplicitlyRefused: Boolean get() = passiveMonitorRefused

    /** Capture the active transport before disconnect() resets its identity. */
    val currentTransportKind: String
        get() = activeTransport

    /**
     * Snapshot the exact physical route metadata used by a GMLAN identity read.
     * Call before and after the read and retain it only when both snapshots match;
     * a reconnect or adapter replacement must never relabel the ECU observation.
     */
    fun captureGmlanIdentityRouteMetadata(
        requestCanId: Int? = null,
        responseCanId: Int? = null,
        protocolNumber: Int? = null
    ): GmlanIdentityRouteMetadata? = synchronized(adapterLifecycleLock) {
        val epoch = transportSessionEpoch.capture()
        if (isDemoMode || isSimulationActive) return@synchronized null
        if (activeTransport == "J2534_BRIDGE") {
            if (!isJ2534BridgeConnected()) return@synchronized null
            val request = j2534BridgeRequestCanId ?: return@synchronized null
            val response = j2534BridgeResponseCanId ?: return@synchronized null
            val protocol = j2534BridgeProtocolNumber ?: return@synchronized null
            val extended = j2534BridgeCan29Bit ?: return@synchronized null
            if ((requestCanId != null && requestCanId != request) ||
                (responseCanId != null && responseCanId != response) ||
                (protocolNumber != null && protocolNumber != protocol)) return@synchronized null
            return@synchronized runCatching {
                GmlanIdentityRouteMetadata(
                    transportKind = "J2534_BRIDGE",
                    adapterKind = "J2534_BRIDGE",
                    adapterHardwareId = null,
                    transportSessionEpoch = epoch,
                    protocolNumber = protocol,
                    requestCanId = request,
                    responseCanId = response,
                    extendedCanId = extended
                )
            }.getOrNull()
        }

        val request = requestCanId ?: return@synchronized null
        val response = responseCanId ?: return@synchronized null
        val protocol = protocolNumber ?: return@synchronized null
        val capabilities = activeAdapterCapabilities ?: return@synchronized null
        if (!isObdCommandChannelAvailable ||
            protocol !in availableUdsReadProfiles(request, response)) return@synchronized null
        val adapterKind = when {
            StnUdsSessionAdmission.allowsReadCandidate(
                capabilities, isObdCommandChannelAvailable, protocol
            ) -> "STN"
            isElmUdsReadCandidate -> "ELM_COMPATIBLE"
            else -> return@synchronized null
        }
        runCatching {
            GmlanIdentityRouteMetadata(
                transportKind = activeTransport,
                adapterKind = adapterKind,
                adapterHardwareId = capabilities.hardwareId?.takeIf(String::isNotBlank),
                transportSessionEpoch = epoch,
                protocolNumber = protocol,
                requestCanId = request,
                responseCanId = response,
                extendedCanId = request > 0x7FF || response > 0x7FF
            )
        }.getOrNull()
    }

    /**
     * Snapshot automatic J2534 profile discovery only while the exact bridge
     * session that owns the evidence is still the active physical transport.
     * Manual profiles intentionally return null: they have no discovery proof.
     */
    fun captureJ2534ProfileDiscoveryEvidence(): J2534ProfileDiscoveryEvidence? =
        synchronized(adapterLifecycleLock) {
            if (activeTransport != "J2534_BRIDGE" || isDemoMode || isSimulationActive ||
                !isJ2534BridgeConnected()) return@synchronized null
            val bridge = j2534BridgeTransport ?: return@synchronized null
            val evidence = bridge.negotiatedProfileEvidence ?: return@synchronized null
            val protocol = j2534BridgeProtocolNumber ?: return@synchronized null
            val request = j2534BridgeRequestCanId ?: return@synchronized null
            val response = j2534BridgeResponseCanId ?: return@synchronized null
            val extended = j2534BridgeCan29Bit ?: return@synchronized null
            val expectedWidth = if (extended) 8 else 3
            val expectedRequest = request.toString(16).uppercase(java.util.Locale.ROOT)
                .padStart(expectedWidth, '0')
            val expectedResponse = response.toString(16).uppercase(java.util.Locale.ROOT)
                .padStart(expectedWidth, '0')
            evidence.takeIf {
                it.protocolNumber == protocol && it.requestCanId == expectedRequest &&
                    it.responseCanId == expectedResponse &&
                    protocol in if (extended) setOf(34, 36) else setOf(33, 35)
            }
        }

    /** Actual read-only UDS availability for the currently connected STN hardware. */
    val isStnUdsReadAvailable: Boolean
        get() = StnUdsSessionAdmission.allowsRead(
            activeAdapterCapabilities, isObdCommandChannelAvailable
        )

    /** ELM command capability is a candidate, not proof of target UDS support.
     * Configuration acknowledgements and the correlated ECU reply are mandatory.
     */
    val isElmUdsReadCandidate: Boolean
        get() = isObdCommandChannelAvailable &&
            activeAdapterCapabilities?.let {
                it.supportsCanHeaders
            } == true

    val isElmEvapCandidate: Boolean
        get() = !isDemoMode && !isSimulationActive && !isJ2534BridgeConnected() &&
            isElmUdsReadCandidate && standardElmProfile.protocol in 6..9 &&
            standardElmProfile.protocol in availableRawCanProfiles()

    /** Accepted physical configurations for the implemented classical CAN console.
     * Other adapter capabilities are not silently converted to classical CAN. */
    fun availableRawCanProfiles(): Set<Int> {
        val adapter = activeAdapterCapabilities ?: return emptySet()
        if (!isObdCommandChannelAvailable || !adapter.supportsCanHeaders) return emptySet()
        val classical = adapter.acceptedElmProtocols.intersect(setOf(6, 7, 8, 9))
        val singleWire = if (adapter.supportsSwCan && adapter.tier == AdapterTier.PRO_STN &&
            StnUdsPayloadTransport.hardwareModel(adapter.hardwareId) in setOf("MX", "MX+"))
            adapter.acceptedStnProtocols.intersect(setOf(61, 62)) else emptySet()
        return classical + singleWire
    }

    /** Passive capture can retry the positively negotiated CAN route even when
     * an ELM clone rejects the optional ATTP trial command. Actual ATSP and
     * monitor setup acknowledgements are still required. TX admission does
     * not use this fallback. */
    fun availableMonitorCanProfiles(): Set<Int> {
        val adapter = activeAdapterCapabilities ?: return emptySet()
        if (!isObdCommandChannelAvailable || !adapter.supportsCanHeaders ||
            isDemoMode || isSimulationActive || passiveMonitorRefused) return emptySet()
        return standardElmProfile.passiveMonitorProfiles(availableRawCanProfiles())
    }

    /** Reuse only a CAN protocol established by the physical OBD handshake.
     * Accepted AT trial profiles alone are not evidence of vehicle traffic.
     * No new diagnostic request or adapter configuration is issued here. */
    fun negotiatedMonitorCanProfile(): Int? =
        standardElmProfile.protocol.takeIf { it in 6..9 && it in availableMonitorCanProfiles() }


    /** A candidate is a configured software path, not proof of ECU response. */
    fun availableUdsReadProfiles(request: Int? = null, response: Int? = null): Set<Int> {
        if (request != null && response != null && request == response) return emptySet()
        val possible = if (isJ2534BridgeConnected()) {
            if ((request != null && request != j2534BridgeRequestCanId) ||
                (response != null && response != j2534BridgeResponseCanId)) return emptySet()
            setOfNotNull(j2534BridgeProtocolNumber)
        } else {
            val adapter = activeAdapterCapabilities ?: return emptySet()
            if (!isObdCommandChannelAvailable) return emptySet()
            setOf(33, 34, 35, 36, 63, 64).filterTo(linkedSetOf()) { profile ->
                if (StnUdsSessionAdmission.allowsReadCandidate(adapter, true, profile)) true
                else if (isElmUdsReadCandidate && profile in setOf(33, 34, 35, 36)) {
                    val elm = DiagnosticRouteSelector.elmCanProtocol(profile in setOf(34, 36),
                        if (profile in setOf(35, 36)) 250_000 else 500_000)
                    elm in standardElmProfile.addressedReadProfiles(adapter.acceptedElmProtocols)
                } else false
            }
        }
        return possible.filterTo(linkedSetOf()) { profile ->
            val maximum = if (profile in setOf(34, 36, 64)) 0x1FFFFFFF else 0x7FF
            (request == null || request in 0..maximum) &&
                (response == null || response in 0..maximum)
        }
    }

    val isEnhancedUdsReadAvailable: Boolean
        get() = availableUdsReadProfiles().isNotEmpty()

    fun getUsbDevices(): List<String> = usbTransport.availableDevices()

    var isDemoMode: Boolean = true
        private set

    /** True only after the user explicitly selects a simulated adapter profile. */
    var isSimulationActive: Boolean = false
        private set

    /** True only when the active transport accepts ELM/SAE J1979 command traffic. */
    val isObdCommandChannelAvailable: Boolean
        get() = ObdTransportConnectionState.isCommandChannelAvailable(
            isDemoMode = isDemoMode,
            isSimulationActive = isSimulationActive,
            activeTransport = activeTransport,
            classicSocketConnected = socket?.isConnected == true,
            classicSocketClosed = socket?.isConnected != true,
            bleConnected = bleTransport.isConnected,
            usbConnected = usbTransport.isConnected,
            wifiConnected = wifiTransport.isConnected
        )

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<Pair<String, String>> {
        return try {
            bluetoothAdapter?.bondedDevices
                ?.map { (it.name ?: "Unknown OBD Device") to it.address }
                ?.sortedByDescending { it.first.contains("OBD", true) || it.first.contains("ELM", true) || it.first.contains("vLinker", true) }
                ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /** Scans nearby BLE OBD adapters, including unpaired OBDLink CX devices. */
    @SuppressLint("MissingPermission")
    suspend fun scanNearbyBleDevices(scanDurationMs: Long = 5000L): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val scanner = bluetoothAdapter?.bluetoothLeScanner ?: return@withContext emptyList()
        val found = java.util.concurrent.ConcurrentHashMap<String, String>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.device.name ?: result.scanRecord?.deviceName ?: return
                if (name.contains("OBD", true) || name.contains("ELM", true) || name.contains("vLinker", true)) {
                    found[result.device.address] = name
                }
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }
        }
        try {
            scanner.startScan(callback)
            delay(scanDurationMs)
        } catch (_: SecurityException) {
        } finally {
            try { scanner.stopScan(callback) } catch (_: Exception) { }
        }
        found.entries.map { it.value to it.key }.sortedBy { it.first }
    }

    @SuppressLint("MissingPermission")
    suspend fun connectAndProbe(macAddress: String): Result<AdapterCapabilities> = withContext(Dispatchers.IO) {
        val epoch = beginAdapterConnection()
        var ownClassicSocket: BluetoothSocket? = null
        try {
            val adapter = bluetoothAdapter
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth adapter unavailable"))
            val device: BluetoothDevice = adapter.getRemoteDevice(macAddress)

            adapter.cancelDiscovery()
            val useBle = device.type == BluetoothDevice.DEVICE_TYPE_LE ||
                (device.name ?: "").contains("OBDLink CX", ignoreCase = true)
            if (useBle) {
                val bleResult = bleTransport.connect(device)
                if (bleResult.isFailure) {
                    disconnectIfCurrent(epoch)
                    return@withContext Result.failure(bleResult.exceptionOrNull()!!)
                }
                synchronized(adapterLifecycleLock) {
                    transportSessionEpoch.requireQueuedCurrent(epoch)
                    activeTransport = "BLE"
                }
            } else {
                val btSocket = device.createRfcommSocketToServiceRecord(sppUuid)
                ownClassicSocket = btSocket
                // A pending RFCOMM connect must be owned by its exact epoch;
                // disconnect() can then close the pending handshake on a switch.
                synchronized(adapterLifecycleLock) {
                    transportSessionEpoch.requireQueuedCurrent(epoch)
                    socket = btSocket
                }
                BoundedBluetoothConnect.open(
                    connect = { btSocket.connect() },
                    close = { btSocket.close() }
                )
                val connectedInput = btSocket.inputStream
                val connectedOutput = btSocket.outputStream
                synchronized(adapterLifecycleLock) {
                    transportSessionEpoch.requireQueuedCurrent(epoch)
                    activeTransport = "BLUETOOTH"
                    inputStream = connectedInput
                    outputStream = connectedOutput
                }
            }
            probeConnectedAdapter(device.name ?: "Bluetooth OBD-II", macAddress, epoch)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            runCatching { ownClassicSocket?.close() }
            disconnectIfCurrent(epoch)
            throw cancelled
        } catch (error: Exception) {
            runCatching { ownClassicSocket?.close() }
            disconnectIfCurrent(epoch)
            Result.failure(error)
        }
    }

    suspend fun connectWifi(host: String, port: Int = 35000): Result<AdapterCapabilities> = withContext(Dispatchers.IO) {
        // Invalid manual input must not tear down an otherwise working adapter.
        try {
            ElmWifiConnectionPolicy.validate(host, port, 4000)
        } catch (invalid: IllegalArgumentException) {
            return@withContext Result.failure(invalid)
        }
        val epoch = beginAdapterConnection()
        try {
            val connected = wifiTransport.connect(host, port)
            if (connected.isFailure) {
                disconnectIfCurrent(epoch)
                return@withContext Result.failure(connected.exceptionOrNull()!!)
            }
            synchronized(adapterLifecycleLock) {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                activeTransport = "WIFI"
            }
            probeConnectedAdapter("ELM327 Wi-Fi ($host:$port)", host, epoch)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // An older connection's cancellation cannot tear down a successor.
            disconnectIfCurrent(epoch)
            throw cancelled
        } catch (error: Exception) {
            disconnectIfCurrent(epoch)
            Result.failure(error)
        }
    }

    /** Discovery only. Close the probe before returning: never expose an ELM channel. */
    suspend fun discoverCamaroDiagConnector(deviceId: Int, binary: Boolean = false): Result<AdapterCapabilities> =
        isolatedConnectorUsb(deviceId, binary) { channel, ensureCurrent ->
            val report = if (binary) {
                CamaroDiagConnectorBinaryDiscovery.inspect(channel, ensureCurrent)
            } else {
                CamaroDiagConnectorDiscovery.inspect(channel, ensureCurrent)
            }
            report.toAdapterCapabilities()
        }

    /** Offline CDJ inspection remains; physical USB checkpoint capture is deferred to C5. */
    suspend fun captureConnectorCheckpoint(deviceId: Int, isolatedConfirmed: Boolean): Result<ByteArray?> {
        if (!isolatedConfirmed) return Result.failure(IllegalArgumentException("Isolated board confirmation required"))
        // Do not reference the removed experimental CDJ/USB physical reader or
        // mistake an offline checkpoint for a verified board acquisition.
        return Result.failure(UnsupportedOperationException(
            "Physical CDJ/USB checkpoint capture on device $deviceId is deferred to C5."
        ))
    }

    private suspend fun <T> isolatedConnectorUsb(
        deviceId: Int,
        requireCdc: Boolean,
        inspect: (CamaroDiagConnectorDiscovery.Channel, () -> Unit) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
            connectorDiscoveryMutex.withLock {
                // This manager boundary is entered only after the ViewModel
                // selected a new adapter and cleared the previous UI session.
                // Keep physical teardown in step with that state transition.
                disconnect()
                val epoch = transportSessionEpoch.capture()
                val probe = ElmUsbTransport(connectorUsbContext)
                try {
                    val enumerated = probe.availableDevices()
                    if (!CamaroDiagConnectorDiscovery.allowsDedicatedUsbDiscovery(deviceId, enumerated)) {
                        return@withLock Result.failure(IllegalStateException(
                            "USB connector discovery requires a named non-KKL CamaroDiagConnectors device"
                        ))
                    }
                    // A dedicated probe never shares the old ELM channel.
                    probe.connect(
                        deviceId, CamaroDiagConnectorDiscovery.BAUD_RATE,
                        discoveryOnly = true, requireCdc = requireCdc
                    ).getOrThrow()
                    val context = currentCoroutineContext()
                    val ensureCurrent = {
                        context.ensureActive()
                        transportSessionEpoch.requireQueuedCurrent(epoch)
                    }
                    val channel = object : CamaroDiagConnectorDiscovery.Channel {
                        override fun write(bytes: ByteArray) {
                            ensureCurrent()
                            probe.write(bytes)
                        }
                        override fun read(buffer: ByteArray, timeoutMs: Int): Int {
                            ensureCurrent()
                            return probe.read(buffer, timeoutMs)
                        }
                    }
                    val result = inspect(channel, ensureCurrent)
                    ensureCurrent()
                    Result.success(result)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                } finally {
                    probe.close()
                }
            }
        }

    suspend fun connectUsb(deviceId: Int, baudRate: Int = 38400): Result<AdapterCapabilities> = withContext(Dispatchers.IO) {
        try {
            UsbAdapterConnectParameters.requireValid(deviceId, baudRate)
        } catch (invalid: IllegalArgumentException) {
            return@withContext Result.failure(invalid)
        }
        val epoch = beginAdapterConnection()
        // Wait until a retired dedicated USB owner has closed its handle.
        connectorDiscoveryMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            try {
                // Re-check the currently enumerated USB device at the manager boundary.
                // Neither a legacy UI entry nor a saved ELM profile may bypass discovery.
                val labels = usbTransport.availableDevices()
                if (CamaroDiagConnectorDiscovery.requiresLegacyKklIsolation(deviceId, labels)) {
                    return@withContext Result.failure(IllegalStateException("KKL requires its own qualified transport"))
                }
                if (CamaroDiagConnectorDiscovery.requiresDedicatedUsbDiscovery(deviceId, labels)) {
                    return@withContext Result.failure(IllegalStateException("CamaroDiagConnectors requires dedicated USB discovery"))
                }
                val connected = usbTransport.connect(deviceId, baudRate)
                if (connected.isFailure) {
                    disconnectIfCurrent(epoch)
                    return@withContext Result.failure(connected.exceptionOrNull()!!)
                }
                synchronized(adapterLifecycleLock) {
                    transportSessionEpoch.requireQueuedCurrent(epoch)
                    activeTransport = "USB"
                }
                probeConnectedAdapter("ELM327 USB #$deviceId", "USB:$deviceId", epoch)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                disconnectIfCurrent(epoch)
                throw cancelled
            } catch (error: Exception) {
                disconnectIfCurrent(epoch)
                Result.failure(error)
            }
        }
    }

    private suspend fun probeConnectedAdapter(
        deviceName: String,
        address: String,
        expectedEpoch: Long = transportSessionEpoch.capture()
    ): Result<AdapterCapabilities> {
        // Every probe request is tied to the original adapter generation,
        // including the last 0100. A newer selection must never receive the
        // remaining AT commands of the cancelled probe.
        suspend fun probeCommand(command: String, timeoutMs: Long = 1200L): String {
            transportSessionEpoch.requireQueuedCurrent(expectedEpoch)
            return sendAtCommandInternal(command, timeoutMs, expectedEpoch = expectedEpoch, preserveLines = true)
        }
        return try {
            // Keep all adapter configuration in one exclusive session. No
            // telemetry or console operation may interleave ATTP/ATSP setup.
            val capabilities = withTimeoutOrNull(45_000L) {
                commandSessionMutex.withLock {
                    transportSessionEpoch.requireQueuedCurrent(expectedEpoch)
                    probeConnectedAdapterLocked(deviceName, address, expectedEpoch, ::probeCommand)
                }
            } ?: throw java.net.SocketTimeoutException("ELM adapter initialization timed out")
            currentCoroutineContext().ensureActive()
            synchronized(adapterLifecycleLock) {
                transportSessionEpoch.requireQueuedCurrent(expectedEpoch)
                standardElmProfile = capabilities.profile
                activeAdapterCapabilities = capabilities.capabilities
                isDemoMode = false
            }
            Result.success(capabilities.capabilities)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            disconnectIfCurrent(expectedEpoch)
            throw cancelled
        } catch (error: Exception) {
            disconnectIfCurrent(expectedEpoch)
            Result.failure(error)
        }
    }

    private data class ProbeResult(val capabilities: AdapterCapabilities, val profile: ElmObdSessionProfile)

    private suspend fun probeConnectedAdapterLocked(
        deviceName: String, address: String, expectedEpoch: Long,
        command: suspend (String, Long) -> String
    ): ProbeResult {
        suspend fun probeCommand(value: String, timeoutMs: Long = 1200L) = command(value, timeoutMs)
        if (activeTransport == "BLUETOOTH") {
            val ownedSocket = checkNotNull(socket)
            val input = checkNotNull(inputStream)
            val output = checkNotNull(outputStream)
            val context = currentCoroutineContext()
            ElmStartupSynchronization.synchronize(
                available = { input.available() },
                read = { size ->
                    val buffer = ByteArray(size)
                    val count = input.read(buffer)
                    if (count <= 0) ByteArray(0) else buffer.copyOf(count)
                },
                interrupt = {
                    BoundedBluetoothConnect.write(1500L, write = {
                        context.ensureActive()
                        transportSessionEpoch.requireQueuedCurrent(expectedEpoch)
                        if (socket !== ownedSocket || !ownedSocket.isConnected)
                            throw ObdTransportDisconnectedException("Bluetooth startup socket was replaced")
                        output.write(ElmResponseCompletion.wireBytes("\u001B"))
                        output.flush()
                    }, close = { ownedSocket.close() })
                },
                ensureCurrent = {
                    context.ensureActive()
                    transportSessionEpoch.requireQueuedCurrent(expectedEpoch)
                    if (socket !== ownedSocket || !ownedSocket.isConnected)
                        throw ObdTransportDisconnectedException("Bluetooth startup socket was replaced")
                }
            )
        }
        val atz = probeCommand("ATZ", 3500L)
        probeCommand("ATE0")
        probeCommand("ATL0")
        val headersResp = probeCommand("ATH1")
        val sti = probeCommand("STI")
        val hardware = probeCommand("STDI")
        val atal = probeCommand("ATAL")
        val stp61 = probeCommand("STP 61")
        val stp62 = probeCommand("STP 62")
        // ATTP selects a trial configuration without sending a vehicle request.
        // Keep acceptance separate from physical wiring and ECU evidence.
        val protocolProbe = linkedMapOf<Int, String>()
        for (number in 1..10) {
            protocolProbe[number] = probeCommand("ATTP" + number.toString(16).uppercase(java.util.Locale.ROOT))
        }
        // Let the adapter discover the vehicle protocol instead of assuming HS-CAN.
        val protocolResp = probeCommand("ATSP 0")
        check(CanConsoleAdapterRestorationPolicy.accepted(protocolResp)) {
            "The adapter did not accept automatic OBD protocol selection."
        }
        val transmitProbeResp = probeCommand("0100", 12_000L)
        val protocolNumberResponse = probeCommand("ATDPN")
        val reportedProtocol = ElmObdSessionProfile.parseProtocolNumber(protocolNumberResponse)
        val positivePid00 = if (reportedProtocol != null && reportedProtocol in 1..5) {
            // Headered legacy replies carry a three-byte network header and
            // checksum, not CAN framing. Verify before retaining the route.
            runCatching {
                ElmLegacyResponseFrames.decode(reportedProtocol,"0100",transmitProbeResp)
                    .any { it.payload.size == 6 && it.payload.take(2) == listOf(0x41,0) }
            }.getOrDefault(false)
        } else CamaroUdsProtocol.parsePidBytes(transmitProbeResp,"00")?.size == 4
        val selectedProfile = ElmObdSessionProfile.fromObservation(reportedProtocol,positivePid00)

        val capabilities = CamaroUdsProtocol.evaluateAdapterProbe(
            deviceName = deviceName,
            macAddress = address,
            atzResp = atz,
            stiResp = sti,
            atalResp = atal,
            stp61Resp = stp61,
            headersResp = headersResp,
            protocolResp = protocolResp,
            transmitProbeResp = transmitProbeResp,
            hardwareResp = hardware,
            elmProtocolProbe = protocolProbe,
            stnProtocolProbe = mapOf(61 to stp61, 62 to stp62),
            selectedElmProtocol = 0,
            reportedElmProtocol = reportedProtocol,
            protocolNumberResponse = protocolNumberResponse
        )
        return ProbeResult(capabilities, selectedProfile)
    }

    suspend fun activateSimulatedAdapter(preset: String): AdapterCapabilities = withContext(Dispatchers.Default) {
        val epoch = synchronized(adapterLifecycleLock) {
            disconnect()
            isDemoMode = true
            isSimulationActive = true
            transportSessionEpoch.capture()
        }
        delay(350)
        // A pending demo animation cannot report its simulated adapter as
        // current after USB/BLE/Wi-Fi/J2534 was selected instead.
        transportSessionEpoch.requireQueuedCurrent(epoch)
        when (preset) {
            "MX_PLUS" -> CamaroUdsProtocol.evaluateAdapterProbe(
                deviceName = "OBDLink MX+ (Simulated)",
                macAddress = "00:04:3E:8A:12:9F",
                atzResp = "ELM327 v1.4b",
                stiResp = "STN2255 v5.6.5",
                hardwareResp = "OBDLink MX+",
                atalResp = "OK",
                stp61Resp = "OK"
            )
            "ELM_15" -> CamaroUdsProtocol.evaluateAdapterProbe(
                deviceName = "Genuine ELM327 v1.5 (Simulated)",
                macAddress = "00:1D:A5:01:44:2B",
                atzResp = "ELM327 v1.5",
                stiResp = "?",
                atalResp = "OK",
                stp61Resp = "?"
            )
            else -> CamaroUdsProtocol.evaluateAdapterProbe(
                deviceName = "Generic ELM327 v2.1 Clone (Simulated)",
                macAddress = "AA:BB:CC:11:22:33",
                atzResp = "ELM327 v2.1",
                stiResp = "?",
                atalResp = "?",
                stp61Resp = "?"
            )
        }
    }

    /**
     * Runs a multi-command OBD transaction without allowing live telemetry or
     * another diagnostic action to interleave adapter setup and response parsing.
     */
    suspend fun <T> withObdCommandSession(block: suspend (Obd2FeatureEngine) -> T): T =
        withGuardedObdCommandSession({}) { engine, _ -> block(engine) }

    /** Keep scope checks at the diagnostic transmit boundary, but allow
     * the engine's non-cancellable AT formatting restoration after cancellation. */
    suspend fun <T> withScopedObdCommandSession(requireCurrent:()->Unit,
        block:suspend (Obd2FeatureEngine)->T):T {
        requireCurrent()
        return withGuardedObdCommandSession({command->
            if(!command.startsWith("AT",ignoreCase=true))requireCurrent()
        }){engine,_->
            requireCurrent()
            block(engine).also { requireCurrent() }
        }
    }

    private suspend fun <T> withGuardedObdCommandSession(
        beforeCommand: (String) -> Unit,
        block: suspend (Obd2FeatureEngine, ObdCommandChannel) -> T
    ): T {
        val requestedEpoch = transportSessionEpoch.capture()
        check(isObdCommandChannelAvailable) {
            "No ELM/OBD-II command channel is available on the active transport."
        }
        commandSessionMutex.lock()
        try {
            transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
            check(isObdCommandChannelAvailable) {
                "OBD command channel disconnected while waiting for the previous operation."
            }
            val channel = ObdCommandChannel { command, timeoutMs ->
                sendAtCommandInternal(command, timeoutMs, expectedEpoch = requestedEpoch, preserveLines = true,
                    beforeTransmit = { beforeCommand(command) })
            }
            val engine = Obd2FeatureEngine(channel, physicalElmHeaders = true)
            return try {
                block(engine, channel)
            } catch (_: ObdElmFormattingException) {
                failUnrestorableSession(requestedEpoch)
            }
        } finally {
            commandSessionMutex.unlock()
        }
    }

    /**
     * Reads a Mode 01 PID only after discovering that the connected ECU advertises it.
     * The support bitmap is cached for the lifetime of the current adapter connection.
     */
    suspend fun readMode01PidIfSupported(pid: Int): String? {
        if (isJ2534StandardObdAvailable()) return readJ2534PidIfSupported(pid)
        return readElmPidWithInventory(pid) { response, _ -> response }
    }

    /** Live telemetry must respect the responder's own advertised bitmap,
     * not merely the union of every ECU's supported PIDs. The validation
     * and parsing run inside the same transport/cache generation as the read. */
    suspend fun readMode01PidObservationsIfSupported(pid: Int): List<CamaroUdsProtocol.PidObservation> {
        require(pid in 1..255)
        val pidHex = "%02X".format(java.util.Locale.ROOT, pid)
        if (isJ2534StandardObdAvailable()) {
            val raw = readJ2534PidIfSupported(pid) ?: return emptyList()
            return CamaroUdsProtocol.parsePidObservations(raw, pidHex)
        }
        return readElmPidWithInventory(pid) { response, inventory ->
            if (response.equals("NO_SOCKET", ignoreCase = true) ||
                response.contains("UNABLE TO CONNECT", ignoreCase = true)) {
                throw ObdTransportDisconnectedException("Live OBD transport is disconnected")
            }
            inventory.accept(pid, CamaroUdsProtocol.parsePidObservations(response, pidHex))
        }.orEmpty()
    }

    private suspend fun <T> readElmPidWithInventory(pid: Int,
        decode: (String, ObdPidSupportCache.Inventory) -> T): T? {
        require(pid in 1..255)
        check(isObdCommandChannelAvailable) {
            "No ELM/OBD-II command channel is available on the active transport."
        }
        val epoch = transportSessionEpoch.capture()
        val generation = mode01SupportCache.generation()
        return supportedMode01PidsMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            mode01SupportCache.requireCurrent(generation)
            withObdCommandSession { engine ->
                transportSessionEpoch.requireQueuedCurrent(epoch)
                mode01SupportCache.requireCurrent(generation)
                val inventory = mode01SupportCache.getInventory(generation, android.os.SystemClock.elapsedRealtime())
                    ?: engine.discoverPidAvailability().let { discovery ->
                        transportSessionEpoch.requireQueuedCurrent(epoch)
                        mode01SupportCache.publish(generation, discovery.supported,
                            discovery.firstUnresolvedPid == null && !discovery.attributionIncomplete,
                            android.os.SystemClock.elapsedRealtime(), discovery.byResponder)
                        checkNotNull(mode01SupportCache.getInventory(generation, android.os.SystemClock.elapsedRealtime()))
                    }
                mode01SupportCache.requireCurrent(generation)
                val response = engine.readMode01PidIfSupported(pid, inventory.pids)
                transportSessionEpoch.requireQueuedCurrent(epoch)
                mode01SupportCache.requireCurrent(generation)
                response?.let { decode(it, inventory) }
            }
        }
    }

    /**
     * One physical, read-only Mode 01 survey of the fuel-composition and trim
     * PIDs on the same connection epoch. An unsupported PID is NOT read.
     * No ELM fallback while a J2534 bridge is selected, and no simulator.
     */
    fun isPhysicalFuelSurveyAvailable(): Boolean = Lfx2012FuelReadOnly.admitsPhysicalChannel(
        simulated = isSimulationActive, demo = isDemoMode,
        bridgeSelected = activeTransport == "J2534_BRIDGE", elmAvailable = isObdCommandChannelAvailable,
        bridgeStandardAvailable = isJ2534StandardObdAvailable(), request = j2534BridgeRequestCanId,
        response = j2534BridgeResponseCanId, protocol = j2534BridgeProtocolNumber
    )

    suspend fun readPhysicalFuelSurvey(expectedVin: String, requireCurrent: () -> Unit = {}): Lfx2012FuelReadOnly.Survey {
        require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        check(!isDemoMode && !isSimulationActive) {
            "FlexFuel observations require a physical ECU connection, never demo data."
        }
        val epoch = transportSessionEpoch.capture()
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            requireCurrent()
        }
        guard()
        if (activeTransport == "J2534_BRIDGE") {
            check(isJ2534BridgeConnected()) {
                "The selected J2534 physical fuel channel disconnected; no ELM fallback."
            }
            return commandSessionMutex.withLock {
                guard()
                val requestId = checkNotNull(j2534BridgeRequestCanId)
                val responseId = checkNotNull(j2534BridgeResponseCanId)
                val protocol = checkNotNull(j2534BridgeProtocolNumber)
                check(isJ2534StandardObdAvailable() && J2534StandardObd.supportsPrimaryChannel(
                    requestId, responseId, protocol)) {
                    "The connected J2534 channel is not the primary powertrain fuel channel."
                }
                val responder = responseId.toString(16).uppercase(java.util.Locale.ROOT)
                    .padStart(if (protocol in setOf(34, 36)) 8 else 3, '0')
                val bridge = checkNotNull(j2534BridgeTransport)
                val before = bridge.readStandardObdVin(::guard)
                guard()
                check(before == expectedVin) { "Primary ECU VIN could not be matched before fuel acquisition." }
                // A failed continuation must not discard the previously
                // observed fuel/engine support pages or imply non-support.
                val support = bridge.discoverPartialStandardObdSupport(::guard,lastPage=0x40)
                val supported = support.supported
                val replies = linkedMapOf<Int, String?>()
                val verified = linkedMapOf<Int, Int>()
                for (pid in Lfx2012FuelReadOnly.PIDS) {
                    guard()
                    val raw = if (pid in supported) bridge.readFuelSurveyPid(pid, ::guard) else null
                    guard()
                    replies[pid] = raw
                    if (raw != null) CamaroUdsProtocol.parseLfxFuelPidBytes(raw, pid)
                        ?.singleOrNull()?.let { verified[pid] = it }
                }
                val fuelTypePid = Lfx2012FuelReadOnly.FUEL_TYPE
                guard()
                val fuelTypeRaw = if (fuelTypePid in supported) bridge.readFuelSurveyPid(fuelTypePid, ::guard) else null
                guard()
                val fuelTypeByte = fuelTypeRaw?.let {
                    CamaroUdsProtocol.parseLfxFuelPidBytes(it, fuelTypePid)?.singleOrNull()
                }
                val contextReplies=linkedMapOf<Int,String?>()
                val contextVerified=linkedMapOf<Int,List<Int>>()
                for(pid in LfxFuelOperatingContext.PIDS){
                    guard()
                    val raw=if(pid in supported)bridge.readFuelSurveyPid(pid,::guard)else null
                    guard()
                    contextReplies[pid]=raw
                    if(raw!=null)LfxFuelOperatingContext.parsePinnedReply(pid,raw)?.let{contextVerified[pid]=it}
                }
                val after = bridge.readStandardObdVin(::guard)
                guard()
                check(J2534StandardObd.stableOdometerVin(before, after) == expectedVin) {
                    "Primary ECU VIN could not be matched after fuel acquisition."
                }
                Lfx2012FuelReadOnly.Survey(
                    Lfx2012FuelReadOnly.Source.J2534, supported, replies,
                    firstUnresolvedPid = support.firstUnresolvedPid?.plus(1),
                    verifiedVin = expectedVin, verifiedResponder = responder, verifiedBytes = verified,
                    fuelTypeRequested = true, fuelTypeResponse = fuelTypeRaw, verifiedFuelTypeByte = fuelTypeByte,
                    contextRequested=true,contextResponses=contextReplies,verifiedContextBytes=contextVerified
                )
            }
        }
        check(isObdCommandChannelAvailable) {
            "No physical ELM/STN OBD channel is connected for the fuel survey."
        }
        return withScopedObdCommandSession(::guard) { engine ->
            guard()
            val before = checkNotNull(engine.readPrimaryFuelIdentity(::guard)) {
                "Primary ECU VIN/address could not be verified before fuel acquisition."
            }
            check(before.vin == expectedVin) { "Primary ECU VIN does not match the selected Camaro." }
            val discovery = engine.discoverFuelPidAvailability(::guard)
            guard()
            val supported = discovery.byResponder[before.responder].orEmpty()
            // If a primary responder could not even establish its bitmap,
            // absence is unknown rather than proof of unsupported PIDs.
            val unresolved = if (before.responder !in discovery.byResponder ||
                discovery.byResponder.keys.any { it != before.responder }) 1
                else discovery.firstUnresolvedPid ?: if (discovery.attributionIncomplete) 1 else null
            val replies = linkedMapOf<Int, String?>()
            val verified = linkedMapOf<Int, Int>()
            for (pid in Lfx2012FuelReadOnly.PIDS) {
                guard()
                val raw = engine.readMode01PidIfSupported(pid, supported)
                guard()
                replies[pid] = raw
                if (raw != null) engine.verifiedFuelPidByte(raw, pid, before)
                    ?.let { verified[pid] = it }
            }
            val fuelTypePid = Lfx2012FuelReadOnly.FUEL_TYPE
            guard()
            val fuelTypeRaw = engine.readMode01PidIfSupported(fuelTypePid, supported)
            guard()
            val fuelTypeByte = fuelTypeRaw?.let { engine.verifiedFuelPidByte(it, fuelTypePid, before) }
            val contextReplies=linkedMapOf<Int,String?>()
            val contextVerified=linkedMapOf<Int,List<Int>>()
            for(pid in LfxFuelOperatingContext.PIDS){
                guard()
                val raw=engine.readMode01PidIfSupported(pid,supported)
                guard()
                contextReplies[pid]=raw
                if(raw!=null)engine.verifiedFuelContextBytes(raw,pid,before)?.let{contextVerified[pid]=it}
            }
            val after = engine.readPrimaryFuelIdentity(::guard)
            guard()
            check(after == before) { "Primary ECU VIN/address could not be matched after fuel acquisition." }
            Lfx2012FuelReadOnly.Survey(
                Lfx2012FuelReadOnly.Source.ELM, supported, replies, unresolved,
                verifiedVin = before.vin, verifiedResponder = before.responder, verifiedBytes = verified,
                fuelTypeRequested = true, fuelTypeResponse = fuelTypeRaw, verifiedFuelTypeByte = fuelTypeByte,
                    contextRequested=true,contextResponses=contextReplies,verifiedContextBytes=contextVerified
            )
        }
    }

    /**
     * Console operator read, using the active real transport without silently
     * falling back from J2534 to an ELM adapter or to simulation.
     */
    suspend fun sendReadOnlyConsoleCommand(request: SafeObdRequest): String {
        require(SafeObdRequestPolicy.parse(request.elmCommand) == request) {
            "Invalid operator OBD read command."
        }
        if (!isJ2534BridgeConnected()) {
            check(isObdCommandChannelAvailable) { "No connected OBD read channel." }
            val epoch = transportSessionEpoch.capture()
            return withObdCommandSession { engine ->
                transportSessionEpoch.requireQueuedCurrent(epoch)
                engine.readConsoleRequest(request).also {
                    transportSessionEpoch.requireQueuedCurrent(epoch)
                }
            }
        }
        val epoch = transportSessionEpoch.capture()
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534StandardObdAvailable()) { "Physical J2534 OBD reading unavailable." }
            val result = checkNotNull(j2534BridgeTransport).readOnlyConsoleRequest(request)
            transportSessionEpoch.requireQueuedCurrent(epoch)
            result
        }
    }

    /** The standard OBD capability is not an ELM/AT command channel. */
    fun isJ2534StandardObdAvailable(): Boolean =
        isJ2534BridgeConnected() && j2534BridgeTransport?.isStandardObdPhysicalReadEnabled == true

    fun isStandardObdReadAvailable(): Boolean =
        isObdCommandChannelAvailable || isJ2534StandardObdAvailable()

    /** Only a correlated physical J2534 channel has a known single responder.
     * Headerless functional ELM DTC records cannot be assigned to an ECM. */
    fun standardObdDtcModule(): String {
        if (isSimulationActive) return "ECM"
        if (!isJ2534StandardObdAvailable()) return "OBD"
        val address = j2534BridgeResponseCanId ?: return "OBD"
        val width = if (j2534BridgeProtocolNumber in setOf(34,36)) 8 else 3
        return "OBD 0x" + address.toString(16).uppercase(java.util.Locale.ROOT).padStart(width, '0')
    }

    private suspend fun readJ2534PidIfSupported(pid: Int): String? {
        require(pid in 1..255)
        val epoch = transportSessionEpoch.capture()
        val generation = mode01SupportCache.generation()
        return supportedMode01PidsMutex.withLock {
            commandSessionMutex.withLock session@{
                transportSessionEpoch.requireQueuedCurrent(epoch)
                mode01SupportCache.requireCurrent(generation)
                check(isJ2534StandardObdAvailable())
                val bridge = checkNotNull(j2534BridgeTransport)
                val supported = mode01SupportCache.get(generation, android.os.SystemClock.elapsedRealtime())
                    ?: bridge.discoverStandardObdPids().also {
                        transportSessionEpoch.requireQueuedCurrent(epoch)
                        mode01SupportCache.publish(generation, it, true, android.os.SystemClock.elapsedRealtime())
                    }
                mode01SupportCache.requireCurrent(generation)
                if (pid !in supported) return@session null
                val result = bridge.readStandardObdPid(pid)
                transportSessionEpoch.requireQueuedCurrent(epoch)
                mode01SupportCache.requireCurrent(generation)
                val responseId = checkNotNull(j2534BridgeResponseCanId)
                val width = if (checkNotNull(j2534BridgeProtocolNumber) in setOf(34, 36)) 8 else 3
                // The bridge already validated the physical responder; expose
                // its exact configured ID to the shared live source selector.
                responseId.toString(16).uppercase(java.util.Locale.ROOT).padStart(width, '0') + " " + result
            }
        }
    }

    data class J2534OdometerObservation(val a6: String?, val d3: String?, val verifiedVin: String?,
        val responder: String? = null, val supportedPids: Set<Int> = emptySet(),
        val inventoryComplete:Boolean=false,val firstUnresolvedPid:Int?=null,
        val rawPidAttempts: Map<Int,List<String>> = emptyMap(),
        val invalidPidReplies: Set<Int> = emptySet())

    /** Compatibility accessor; acquisition also verifies the physical VIN. */
    suspend fun readJ2534OdometerPids(): Pair<String?, String?> =
        readJ2534OdometerObservation().let { it.a6 to it.d3 }

    /** The VIN and odometer values use one negotiated channel and manager lock. */
    suspend fun readJ2534OdometerObservation(requireCurrent: () -> Unit = {}): J2534OdometerObservation {
        val epoch = transportSessionEpoch.capture()
        return commandSessionMutex.withLock {
            fun guard() {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                requireCurrent()
            }
            guard()
            check(isJ2534StandardObdAvailable())
            val bridge = checkNotNull(j2534BridgeTransport)
            val before = bridge.readStandardObdVin(::guard)
            guard()
            val support = bridge.discoverOdometerSupport(::guard)
            val supported = support.supported
            guard()
            val rawAttempts = linkedMapOf<Int,List<String>>()
            val invalidReplies = linkedSetOf<Int>()
            suspend fun read(pid: Int): String? {
                guard()
                if (pid !in supported) return null
                val reply = bridge.observeOdometerPidEvidence(pid, ::guard)
                guard()
                rawAttempts[pid] = listOf(reply.rawHex)
                if (!reply.accepted) invalidReplies.add(pid)
                return reply.rawHex.takeIf { reply.accepted }
            }
            val a6 = read(0xA6)
            val d3 = read(0xD3)
            guard()
            val after = bridge.readStandardObdVin(::guard)
            guard()
            val responseId = checkNotNull(j2534BridgeResponseCanId)
            val width = if (checkNotNull(j2534BridgeProtocolNumber) in setOf(34, 36)) 8 else 3
            val responder = responseId.toString(16).uppercase(java.util.Locale.ROOT).padStart(width, '0')
            J2534OdometerObservation(a6, d3, J2534StandardObd.stableOdometerVin(before, after), responder, supported,
                support.inventoryComplete,support.firstUnresolvedPid,rawAttempts.toMap(),invalidReplies.toSet())
        }
    }

    suspend fun readJ2534StandardDtcs(): PhysicalObdDtcSnapshot {
        val epoch = transportSessionEpoch.capture()
        check(isJ2534StandardObdAvailable())
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534StandardObdAvailable())
            val result = checkNotNull(j2534BridgeTransport).readStandardObdDtcs()
            transportSessionEpoch.requireQueuedCurrent(epoch)
            result
        }
    }

    /** Independent, fresh physical capability probe for the owner test suite. */
    suspend fun probeJ2534StandardPids(): Set<Int> {
        val epoch = transportSessionEpoch.capture()
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534StandardObdAvailable())
            val pids = checkNotNull(j2534BridgeTransport).discoverStandardObdPids()
            transportSessionEpoch.requireQueuedCurrent(epoch)
            pids
        }
    }

    suspend fun probeJ2534StandardReadiness(): ByteArray {
        val epoch = transportSessionEpoch.capture()
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534StandardObdAvailable())
            val response = checkNotNull(j2534BridgeTransport).exchange(byteArrayOf(1,1), 1800)
            val data = J2534StandardObd.pidData(1,response)
            require(data.size == 4) { "Invalid physical readiness payload." }
            transportSessionEpoch.requireQueuedCurrent(epoch)
            data
        }
    }

    suspend fun fullJ2534StandardObdScan(requireCurrent:()->Unit={}): ObdScanReport {
        val epoch = transportSessionEpoch.capture()
        fun guard(){
            transportSessionEpoch.requireQueuedCurrent(epoch)
            requireCurrent()
            check(isJ2534StandardObdAvailable())
        }
        guard()
        return commandSessionMutex.withLock {
            guard()
            checkNotNull(j2534BridgeTransport).fullStandardObdScan(::guard).also { guard() }
        }
    }

    fun isJ2534StandardObdClearAvailable(): Boolean =
        isJ2534StandardObdAvailable() && j2534BridgeTransport?.isStandardObdClearEnabled == true

    suspend fun clearJ2534StandardDtcs(
        approval: EcuWriteConsentFlow.Approval,
        beforeTransmit: () -> Unit
    ): PhysicalObdDtcSnapshot {
        require(approval.warningAcknowledged && approval.confirmedYes) {
            "Risk notice OK and separate YES are required before clearing ECU DTCs."
        }
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }
        val epoch = transportSessionEpoch.capture()
        check(isJ2534StandardObdClearAvailable())
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534StandardObdClearAvailable())
            val bridge = checkNotNull(j2534BridgeTransport)
            bridge.clearStandardObdDtcs(approval) {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                beforeTransmit()
            }
            readAfterAcknowledgedDtcClear {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                beforeTransmit()
                val snapshot = bridge.readStandardObdDtcs()
                transportSessionEpoch.requireQueuedCurrent(epoch)
                check(snapshot.hasReadbackEvidence) { "No DTC mode returned a valid readback." }
                snapshot
            }
        }
    }

    /** Mode 04 is never retried. The ACK and fresh DTC reads use one reserved
     * adapter session; only the actual command boundary consumes consent. */
    suspend fun clearElmStandardDtcs(
        approval: EcuWriteConsentFlow.Approval,
        requireCurrent: () -> Unit
    ): StandardObdClearResult {
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }

        var acknowledged = false
        return try {
            withGuardedObdCommandSession({ command ->
                // Adapter restoration must still run after cancellation or a
                // changed profile. Only the mutation needs live operator consent.
                if (command == "04") requireCurrent()
            }) { engine, channel ->
                requireCurrent()
                if (!engine.hasFreshStationaryEvidence())
                    throw ObdStationaryEvidenceRequiredException()
                requireCurrent()
                val raw = channel.command("04", 2500L)
                if (!StandardObdClearEvidence.acknowledged(raw)) {
                    StandardObdClearResult(raw, null)
                } else {
                    acknowledged = true
                    requireCurrent()
                    val modes = engine.readDtcModeEvidence()
                    val snapshot = PhysicalObdDtcSnapshot(modes[3], modes[7], modes[10])
                    check(snapshot.hasReadbackEvidence) { "No DTC mode returned a valid readback." }
                    StandardObdClearResult(raw, snapshot)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // The session has already attempted adapter restoration. Preserve
            // the acknowledged outcome even if that restoration or reread failed.
            if (acknowledged) throw com.camarodiag.gen5.data.obd.ObdClearReadbackException(error)
            throw error
        }
    }

    /** Dedicated EVAP recipe only, using the negotiated CAN profile and
     * explicitly pinned primary ECM. No functional addressing or fallback. */
    suspend fun runElmEvapTest(expectedVin: String, approval: EcuWriteConsentFlow.Approval,
        isCurrent: () -> Boolean): ObdEvapResult =
        withPrimaryObdMutationSession(expectedVin, approval, isCurrent, "0801") { protocol, guard, exchange ->
            ElmJ1979EvapTest.run(protocol, expectedVin, guard, exchange)
        }

    suspend fun runElmClearRecipe(expectedVin: String, approval: EcuWriteConsentFlow.Approval,
        isCurrent: () -> Boolean, saveBaseline: suspend (ObdClearRecipeResult) -> Unit): ObdClearRecipeResult =
        withPrimaryObdMutationSession(expectedVin, approval, isCurrent, "04") { protocol, guard, exchange ->
            ElmJ1979ClearRecipe.run(protocol, expectedVin, guard, saveBaseline, exchange)
        }

    val legacyMutationProtocol: Int?
        get() = standardElmProfile.protocol.takeIf { it in 1..5 &&
            isObdCommandChannelAvailable && !isDemoMode && !isSimulationActive && !isJ2534BridgeConnected() }
        // A verified legacy PID00 profile does not require a CAN-capable adapter.
        // ATH1 and the checksum-verified legacy records are checked in the
        // exclusive recipe before any potentially modifying command.

    /** Dedicated USB port of the historical J1979 legacy receipt workflow.
     * The caller explicitly selects a USB device and confirms that the adapter
     * is dedicated to this campaign. Never reset an active shared ELM channel.
     * No activity screen, simulated reply or implicit ECU selection is needed. */
    suspend fun runDedicatedElmLegacyUsb(
        deviceId: Int, protocol: Int, baud: Int, output: java.nio.file.Path,
        budgetMs: Long, source: Int?, discovery: Boolean, expectedVin: String?,
        version: String, dedicatedConfirmed: Boolean, isCurrent: () -> Boolean
    ): org.json.JSONObject {
        require(dedicatedConfirmed) { "Dedicated adapter confirmation required" }
        UsbAdapterConnectParameters.requireValid(deviceId, baud)
        val options=ElmJ1979LegacyRead.PortableOptions("USB:$deviceId",baud,protocol,
            output,budgetMs,source,discovery,expectedVin)
        val epoch=transportSessionEpoch.capture()
        val context=currentCoroutineContext()
        fun guard(){
            context.ensureActive()
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()) { "Legacy USB campaign context changed" }
            check(!isObdCommandChannelAvailable&&!usbTransport.isConnected) {
                "Disconnect the active diagnostic channel before a dedicated USB campaign"
            }
        }
        return connectorDiscoveryMutex.withLock {
            commandSessionMutex.withLock {
                guard()
                // Permission and device-family admission are checked before
                // the report path is reserved. No device is opened by preflight.
                usbTransport.requireDedicatedLegacyUsb(deviceId)
                // Keep opening, ownership, receipt persistence and closing
                // inside one IO context. Never return an unowned handle
                // across a cancellable dispatcher boundary.
                withContext(Dispatchers.IO) {
                    ElmJ1979LegacyRead.executePortable(options,version,open={ scope ->
                        guard()
                        usbTransport.openDedicatedLegacyUsb(deviceId,scope.protocol,scope.baud,
                            scope.headered,current={guard();true})
                    },requireCurrent=::guard)
                }
            }
        }
    }

    /** Read-only discovery of legacy emissions sources. Does not select an
     * engine ECU or establish exhaustive vehicle coverage. */
    suspend fun discoverElmLegacySources(protocol: Int, isCurrent: () -> Boolean): LegacySourceDiscovery {
        require(protocol in 1..5)
        val epoch = transportSessionEpoch.capture()
        val original = standardElmProfile
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()) { "Legacy discovery context changed." }
        }
        return commandSessionMutex.withLock {
            guard()
            check(legacyMutationProtocol == protocol && standardElmProfile == original)
            try {
                val header = when (protocol) {
                    1 -> "616AF1"
                    4,5 -> "C033F1"
                    else -> "686AF1"
                }
                for (command in listOf("ATSP$protocol","ATE0","ATL0","ATH1","ATS1","ATSH $header")) {
                    val response = sendAtCommandInternal(command,1500L,expectedEpoch=epoch,
                        preserveLines=true,beforeTransmit=::guard)
                    check(CanConsoleAdapterRestorationPolicy.accepted(response))
                }
                val raw = sendAtCommandInternal("0100",4000L,expectedEpoch=epoch,
                    preserveLines=true,beforeTransmit=::guard)
                val observed = sendAtCommandInternal("ATDPN",1500L,expectedEpoch=epoch,
                    preserveLines=true,beforeTransmit=::guard)
                guard()
                ElmLegacyResponseFrames.discover(protocol,raw,observed)
            } finally {
                withContext(NonCancellable) {
                    if (transportSessionEpoch.isCurrent(epoch)) {
                        var restored = true
                        for (command in original.restoreCommands()) {
                            val reply = runCatching {
                                sendAtCommandInternal(command,1500L,expectedEpoch=epoch)
                            }.getOrNull()
                            if (reply == null || !CanConsoleAdapterRestorationPolicy.accepted(reply))
                                restored = false
                        }
                        if (!restored) {
                            disconnectIfCurrent(epoch)
                            throw CanAdapterRestorationException(activeTransport)
                        }
                    }
                }
            }
        }
    }

    /** Exclusive, header-verified read-only legacy session. Restore the
     * original negotiated ELM configuration even when the owner cancels. */
    suspend fun runElmLegacyRead(target: LegacyReadTarget, isCurrent: () -> Boolean): LegacyReadReport {
        require(target.valid)
        val epoch=transportSessionEpoch.capture()
        val original=standardElmProfile
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()) { "Legacy read context changed." }
        }
        return commandSessionMutex.withLock {
            guard()
            check(legacyMutationProtocol==target.protocol && standardElmProfile==original)
            try {
                val header=when(target.protocol) { 1 -> "616AF1"; 4,5 -> "C033F1"; else -> "686AF1" }
                for(command in listOf("ATSP${target.protocol}","ATE0","ATL0","ATH1","ATS1","ATSH $header")) {
                    guard()
                    val reply=sendAtCommandInternal(command,1500L,expectedEpoch=epoch,
                        preserveLines=true,beforeTransmit=::guard)
                    check(CanConsoleAdapterRestorationPolicy.accepted(reply))
                }
                ElmJ1979LegacyRead.run(target,
                    exchange={command,timeout ->
                        check(ElmJ1979LegacyRead.allowsRead(command))
                        sendAtCommandInternal(command,timeout,expectedEpoch=epoch,
                            preserveLines=true,beforeTransmit=::guard)
                    },
                    protocolCheck={timeout ->
                        sendAtCommandInternal("ATDPN",timeout,expectedEpoch=epoch,
                            preserveLines=true,beforeTransmit=::guard)
                    },requireCurrent=::guard)
            } finally {
                withContext(NonCancellable) {
                    if(transportSessionEpoch.isCurrent(epoch)) {
                        var restored=true
                        for(command in original.restoreCommands()) {
                            val response=runCatching {
                                sendAtCommandInternal(command,1500L,expectedEpoch=epoch)
                            }.getOrNull()
                            if(response==null || !CanConsoleAdapterRestorationPolicy.accepted(response)) restored=false
                        }
                        if(!restored) {
                            disconnectIfCurrent(epoch)
                            throw CanAdapterRestorationException(activeTransport)
                        }
                    }
                }
            }
        }
    }

    suspend fun runElmLegacyMutation(target: LegacyMutationTarget, expectedVin: String,
        approval: EcuWriteConsentFlow.Approval, isCurrent: () -> Boolean,
        saveBaseline: suspend (LegacyMutationResult) -> Unit): LegacyMutationResult {
        require(target.valid) { "Legacy mutation target is not qualified." }
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }

        require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        val epoch = transportSessionEpoch.capture()
        val original = standardElmProfile
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            EcuWriteConsentFlow.requireCurrentForTransmit(approval,isCurrent)
        }
        return commandSessionMutex.withLock {
            guard()
            check(legacyMutationProtocol == target.protocol && standardElmProfile == original)
            try {
                val header = when (target.protocol) {
                    1 -> "616AF1"
                    4,5 -> "C033F1"
                    else -> "686AF1"
                }
                for (command in listOf("ATSP${target.protocol}", "ATE0", "ATL0", "ATH1", "ATS1", "ATSH $header")) {
                    guard()
                    val response = sendAtCommandInternal(command,1500L,expectedEpoch=epoch,
                        preserveLines=true,beforeTransmit=::guard)
                    check(CanConsoleAdapterRestorationPolicy.accepted(response)) {
                        "ELM rejected legacy header configuration."
                    }
                }
                suspend fun exchange(command: String): String {
                    guard()
                    return sendAtCommandInternal(command,4000L,expectedEpoch=epoch,
                        preserveLines=true,beforeTransmit=::guard)
                }
                var attempted = false
                ElmJ1979LegacyMutation.run(target,expectedVin,::guard,
                    read = { command ->
                        check(command in setOf("0100","0901","0902","03","07","0A","0101",
                            "010D","010C","08000000000000"))
                        exchange(command)
                    },
                    observedProtocol = { ElmLegacyResponseFrames.fixedProtocol(exchange("ATDPN")) },
                    transmit = {
                        check(!attempted)
                        attempted = true
                        exchange(if (target.clear) "04" else "08010000000000")
                    },
                    saveBaseline = saveBaseline)
            } finally {
                withContext(NonCancellable) {
                    if (transportSessionEpoch.isCurrent(epoch)) {
                        var restored = true
                        for (command in original.restoreCommands()) {
                            val response = runCatching {
                                sendAtCommandInternal(command,1500L,expectedEpoch=epoch)
                            }.getOrNull()
                            if (response == null || !CanConsoleAdapterRestorationPolicy.accepted(response))
                                restored = false
                        }
                        if (!restored) {
                            disconnectIfCurrent(epoch)
                            throw CanAdapterRestorationException(activeTransport)
                        }
                    }
                }
            }
        }
    }

    val j1979LiveProtocol: Int? get() = legacyMutationProtocol ?: standardElmProfile.protocol.takeIf { isElmEvapCandidate }

    suspend fun runJ1979Network(plan:J1979NetworkPlan,isCurrent:()->Boolean,
        retain:(J1979NetworkReport)->Unit):J1979NetworkReport {
        require(plan.valid)
        val epoch=transportSessionEpoch.capture()
        val original=standardElmProfile
        fun guard(){
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()){"Network campaign context changed."}
        }
        return commandSessionMutex.withLock {
            guard()
            check(isElmEvapCandidate&&j1979LiveProtocol==plan.protocol&&standardElmProfile==original)
            suspend fun command(value:String,timeout:Long)=sendAtCommandInternal(value,timeout,
                expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
            suspend fun configure(values:List<String>,budget:Long){
                val start=System.nanoTime()/1000000
                for(value in values){
                    guard()
                    val remaining=budget-(System.nanoTime()/1000000-start)
                    check(remaining>0){"Network setup budget exhausted."}
                    check(CanConsoleAdapterRestorationPolicy.accepted(command(value,minOf(1500,remaining))))
                }
            }
            try {
                J1979NetworkCampaign.run(plan,discover={timeout->
                    val start=System.nanoTime()/1000000
                    val header=if(plan.extended)"18DB33F1"else "7DF"
                    // Disable automatic flow control for the single functional
                    // support bitmap. Only physical sessions below enable FC.
                    configure(listOf("ATSP${plan.protocol}","ATE0","ATL0","ATH1","ATS1","ATD0",
                        "ATCAF0","ATFCSM0","ATCFC0","ATCRA","ATSH $header"),timeout)
                    fun remaining()=timeout-(System.nanoTime()/1000000-start)
                    check(remaining()>0)
                    val raw=command("020100CCCCCCCC",remaining())
                    check(remaining()>0)
                    val protocol=command("ATDPN",minOf(1500,remaining()))
                    J1979NetworkCampaign.DiscoveryReply(raw,protocol)
                },open={target,budget->
                    val tx=target.idHex(requireNotNull(target.requestId))
                    val rx=target.idHex(target.responseId)
                    configure(listOf("ATSH $tx","ATCRA $rx","ATFCSH $tx","ATFCSD 30 00 00",
                        "ATFCSM1","ATCFC1"),budget)
                },exchange={target,payload,timeout->
                    check(J1979NetworkCampaign.allowed(payload))
                    val raw=command(ElmJ1979EvapTest.hex(byteArrayOf(payload.size.toByte())+payload),timeout)
                    val lines=raw.replace('>','\n').lineSequence().map { it.trim().uppercase(java.util.Locale.ROOT) }
                        .filter { it.isNotEmpty() }.toList()
                    val data=if(lines==listOf("NO DATA"))null else
                        ElmUdsPayloadTransport.decode(raw,target.responseId,target.extended)
                    J1979LiveRecorder.Reply(data,raw)
                },requireCurrent=::guard).also(retain)
            }finally {
                withContext(NonCancellable){
                    if(transportSessionEpoch.isCurrent(epoch)){
                        var restored=true
                        for(value in ElmUdsPayloadTransport.restoreCommandsFor(original.protocol)){
                            val response=runCatching { sendAtCommandInternal(value,1500L,expectedEpoch=epoch) }.getOrNull()
                            if(response==null||!CanConsoleAdapterRestorationPolicy.accepted(response))restored=false
                        }
                        if(!restored){
                            disconnectIfCurrent(epoch)
                            throw CanAdapterRestorationException(activeTransport)
                        }
                    }
                }
            }
        }
    }

    /** Direct physical SAE J1979 read recipe, without a functional broadcast.
     * Reuses the ported Python plan and existing ELM ISO-TP decoder. The
     * application requires a selected VIN and rechecks it before completion.
     * No actuator command or implicit alternate ECU is permitted. */
    suspend fun runJ1979PhysicalScan(target:J1979LiveTarget,budgetMs:Long,
        physicalChannelConfirmed:Boolean,isCurrent:()->Boolean,
        retain:(J1979PhysicalScanResult)->Unit={}):J1979PhysicalScanResult {
        require(physicalChannelConfirmed&&target.valid&&!target.legacy&&budgetMs in 1..600000)
        val tx=requireNotNull(target.requestId)
        val rx=target.responseId
        val epoch=transportSessionEpoch.capture()
        val original=standardElmProfile
        fun guard(){
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()){"Physical scan context changed"}
        }
        return commandSessionMutex.withLock {
            guard()
            check(isElmEvapCandidate&&j1979LiveProtocol==target.protocol&&standardElmProfile==original)
            val start=System.nanoTime()/1000000
            fun remaining()=budgetMs-(System.nanoTime()/1000000-start)
            suspend fun command(value:String,timeout:Long):String {
                guard()
                val left=remaining()
                if(left<=0)throw java.util.concurrent.TimeoutException("Physical scan budget exhausted")
                return sendAtCommandInternal(value,minOf(timeout,left),expectedEpoch=epoch,
                    preserveLines=true,beforeTransmit=::guard)
            }
            try{
                for(value in listOf("ATSP${target.protocol}","ATE0","ATL0","ATH1","ATS1","ATD0",
                    "ATCAF0","ATSH ${target.idHex(tx)}","ATCRA ${target.idHex(rx)}",
                    "ATFCSH ${target.idHex(tx)}","ATFCSD 30 00 00","ATFCSM1","ATCFC1"))
                    check(CanConsoleAdapterRestorationPolicy.accepted(command(value,1500L)))
                fun fixed(raw:String)=raw.replace('>','\n').lineSequence()
                    .map { it.trim().uppercase(java.util.Locale.ROOT) }
                    .filter { it.isNotEmpty()&&it!="ATDPN" }.singleOrNull()==target.protocol.toString()
                check(fixed(command("ATDPN",1500L))){"Physical CAN profile unverified"}
                val recipeBudget=remaining()
                check(recipeBudget>0){"Physical scan budget exhausted"}
                var report=J1979NetworkCampaign.runPhysicalRecipe(tx,rx,target.vin,
                    exchange={payload,timeout ->
                        check(J1979NetworkCampaign.allowed(payload))
                        val raw=command(ElmJ1979EvapTest.hex(byteArrayOf(payload.size.toByte())+payload),timeout)
                        val lines=raw.replace('>','\n').lineSequence()
                            .map { it.trim().uppercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }.toList()
                        if(lines==listOf("NO DATA"))throw java.util.concurrent.TimeoutException("No ECU response")
                        val response=try{ElmUdsPayloadTransport.decode(raw,rx,target.extended)}
                            catch(e:IllegalStateException){throw java.io.IOException("Invalid selected ECU transport response",e)}
                        // Let the scan engine retain a correlated pending PDU
                        // and terminate the recipe before any further request.
                        // A mismatched service is rejected by its decoder.
                        response
                    },requireCurrent=::guard,budgetMs=recipeBudget,requireFinalIdentity=true)
                if(report.completed){
                    try{
                        if(!fixed(command("ATDPN",1500L)))
                            report=report.copy(completed=false,stopReason="FINAL_PROTOCOL_UNVERIFIED")
                        if(remaining()<=0&&report.completed)
                            report=report.copy(completed=false,stopReason="BUDGET_EXHAUSTED")
                        guard()
                    }catch(e:Exception){
                        report=report.copy(completed=false,stopReason=if(e is CancellationException)
                            "CANCELLED"else "FINAL_PROTOCOL_UNVERIFIED")
                    }
                }
                report.also(retain)
            }finally{
                withContext(NonCancellable){
                    if(transportSessionEpoch.isCurrent(epoch)){
                        var restored=true
                        for(value in ElmUdsPayloadTransport.restoreCommandsFor(original.protocol)){
                            val response=runCatching { sendAtCommandInternal(value,1500L,expectedEpoch=epoch) }.getOrNull()
                            if(response==null||!CanConsoleAdapterRestorationPolicy.accepted(response))restored=false
                        }
                        if(!restored){
                            disconnectIfCurrent(epoch)
                            throw CanAdapterRestorationException(activeTransport)
                        }
                    }
                }
            }
        }
    }

    /** Persist the native scan receipt before returning it to application callers.
     * The output must be a new private file. No document-provider overwrite. */
    suspend fun runJ1979PhysicalScanToFile(target:J1979LiveTarget,budgetMs:Long,
        physicalChannelConfirmed:Boolean,output:java.nio.file.Path,version:String,
        isCurrent:()->Boolean):org.json.JSONObject {
        require(physicalChannelConfirmed&&target.valid&&!target.legacy&&budgetMs in 1..600000)
        return withContext(Dispatchers.IO){
            J1979NetworkCampaign.persistPhysicalScan(target,output,version) { retain->
                runJ1979PhysicalScan(target,budgetMs,physicalChannelConfirmed,isCurrent,retain)
            }
        }
    }

    /** Hold the same exclusive lock as the console and other ELM sessions.
     * Only the recorder's exact Mode 01/09 allowlist may cross this boundary. */
    suspend fun runJ1979Live(plan: J1979LivePlan,isCurrent: ()->Boolean,
        onSample: (J1979LiveObservation)->Unit,retain: (J1979LiveReport)->Unit): J1979LiveReport {
        require(plan.valid)
        val epoch=transportSessionEpoch.capture()
        val original=standardElmProfile
        val target=plan.target
        val tx=target.requestId?.let(target::idHex)
        val rx=target.idHex(target.responseId)
        fun guard(){
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()) { "Live recording context changed." }
        }
        return commandSessionMutex.withLock {
            guard()
            check(j1979LiveProtocol==target.protocol&&standardElmProfile==original)
            try {
                val config=if(target.legacy){
                    val header=when(target.protocol){1->"616AF1";4,5->"C033F1";else->"686AF1"}
                    listOf("ATSP${target.protocol}","ATE0","ATL0","ATH1","ATS1","ATSH $header")
                }else listOf("ATSP${target.protocol}","ATE0","ATL0","ATH1","ATS1","ATD0",
                    "ATCAF0","ATSH $tx","ATCRA $rx","ATFCSH $tx","ATFCSD 30 00 00","ATFCSM1","ATCFC1")
                for(command in config){
                    guard()
                    check(CanConsoleAdapterRestorationPolicy.accepted(sendAtCommandInternal(command,1500L,
                        expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)))
                }
                if(target.legacy){
                    val link=ElmLegacyLiveLink(target,exchange={command,timeout ->
                        check(ElmJ1979LegacyRead.allowsRead(command))
                        sendAtCommandInternal(command,timeout,expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                    },probe={timeout ->
                        sendAtCommandInternal("ATDPN",timeout,expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                    },requireCurrent=::guard,rawPlan=plan.takeIf { it.rawOnly })
                    J1979LiveRecorder.run(plan,link::query,link::protocolResponse,::guard,onSample,
                        requestTimeout={if(it[0]==9.toByte())20000 else 4000})
                        .copy(legacyExchanges=link.traces).also(retain)
                }else J1979LiveRecorder.run(plan,exchange={ payload,timeout ->
                    check(J1979LiveRecorder.allowed(payload,plan))
                    val frame=byteArrayOf(payload.size.toByte())+payload
                    val raw=sendAtCommandInternal(ElmJ1979EvapTest.hex(frame),timeout,
                        expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                    val lines=raw.replace('>','\n').lineSequence().map { it.trim().uppercase(java.util.Locale.ROOT) }
                        .filter { it.isNotEmpty() }.toList()
                    val data=if(lines==listOf("NO DATA"))null else
                        ElmUdsPayloadTransport.decode(raw,target.responseId,target.extended)
                    J1979LiveRecorder.Reply(data,raw)
                },verifyProtocol={ timeout ->
                    sendAtCommandInternal("ATDPN",timeout,expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                },requireCurrent=::guard,onSample=onSample).also(retain)
            }finally {
                withContext(NonCancellable){
                    if(transportSessionEpoch.isCurrent(epoch)){
                        var restored=true
                        val restore=if(target.legacy)original.restoreCommands() else
                            ElmUdsPayloadTransport.restoreCommandsFor(original.protocol)
                        for(command in restore){
                            val response=runCatching {
                                sendAtCommandInternal(command,1500L,expectedEpoch=epoch)
                            }.getOrNull()
                            if(response==null||!CanConsoleAdapterRestorationPolicy.accepted(response))restored=false
                        }
                        if(!restored){
                            disconnectIfCurrent(epoch)
                            throw CanAdapterRestorationException(activeTransport)
                        }
                    }
                }
            }
        }
    }

    /** Physical Mode 02 read campaign; do not widen the ordinary live or
     * network request allowlist. Retain the selected adapter's protocol
     * response and restore its original profile before leaving the lock. */
    suspend fun runJ1979Freeze(requested: J1979FreezePlan,isCurrent: () -> Boolean,
        retain: (J1979FreezeReport) -> Unit): J1979FreezeReport {
        val plan = requested.pinned()
        val epoch = transportSessionEpoch.capture()
        val original = standardElmProfile
        val target = plan.target
        val tx = target.requestId?.let(target::idHex)
        val rx = target.idHex(target.responseId)
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isCurrent()) { "Freeze frame context changed." }
        }
        return commandSessionMutex.withLock {
            guard()
            check(j1979LiveProtocol == target.protocol && standardElmProfile == original)
            val started = System.currentTimeMillis()
            var rawProtocol: String? = null
            var observedProtocol: Int? = null
            var result: J1979FreezeResult? = null
            var failure: String? = null
            var legacyExchanges=emptyList<LegacyLiveExchange>()
            try {
                val config=if(target.legacy){
                    val header=when(target.protocol){1->"616AF1";4,5->"C033F1";else->"686AF1"}
                    listOf("ATSP${target.protocol}","ATE0","ATL0","ATH1","ATS1","ATSH $header")
                } else listOf("ATSP${target.protocol}","ATE0","ATL0","ATH1","ATS1","ATD0",
                    "ATCAF0","ATSH $tx","ATCRA $rx","ATFCSH $tx","ATFCSD 30 00 00","ATFCSM1","ATCFC1")
                for (command in config) {
                    guard()
                    check(CanConsoleAdapterRestorationPolicy.accepted(sendAtCommandInternal(command,1500L,
                        expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)))
                }
                if(target.legacy) {
                    val link=ElmLegacyLiveLink(target,exchange={command,timeout ->
                        val allowed=command in setOf("0100","0900","0901","0902") ||
                            command.matches(Regex("02[0-9A-F]{4}")) &&
                            command.takeLast(2).toInt(16) in plan.frames &&
                            command.substring(2,4).toInt(16).let { pid ->
                                pid%32==0||pid==2||plan.selectedPids.isEmpty()||pid in plan.selectedPids
                            }
                        check(allowed)
                        guard()
                        sendAtCommandInternal(command,timeout,expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                    },probe={ timeout ->
                        sendAtCommandInternal("ATDPN",timeout,expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                    },requireCurrent=::guard,freeze=plan)
                    try {
                        result=J1979FreezeCampaign.run(plan,link::query,::guard,
                            requestTimeout={if(it[0]==9.toByte())20000L else 4000L})
                    } finally {
                        legacyExchanges=link.traces
                        rawProtocol=legacyExchanges.lastOrNull { it.requestHex=="ATDPN" }?.rawResponse
                        observedProtocol=rawProtocol?.let(ElmLegacyResponseFrames::fixedProtocol)
                    }
                } else {
                val protocolReply = sendAtCommandInternal("ATDPN",1500L,expectedEpoch=epoch,
                    preserveLines=true,beforeTransmit=::guard)
                check(protocolReply.length <= J1979FreezeCampaign.MAX_RAW)
                rawProtocol = protocolReply
                observedProtocol = J1979FreezeCampaign.fixedProtocol(protocolReply)
                check(observedProtocol == target.protocol) { "ELM fixed CAN protocol unverified." }
                var rawBudget = 16L * 1024 * 1024
                result = J1979FreezeCampaign.run(plan,exchange={ payload,timeout ->
                    check(J1979FreezeCampaign.allowed(payload,plan.frames))
                    guard()
                    val raw = sendAtCommandInternal(ElmJ1979EvapTest.hex(byteArrayOf(payload.size.toByte())+payload),
                        timeout,expectedEpoch=epoch,preserveLines=true,beforeTransmit=::guard)
                    rawBudget -= raw.length
                    check(rawBudget >= 0 && raw.length <= J1979FreezeCampaign.MAX_RAW)
                    val lines = raw.replace('>','\n').lineSequence()
                        .map { it.trim().uppercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }.toList()
                    val response = if (lines == listOf("NO DATA")) null else try {
                        ElmUdsPayloadTransport.decode(raw,target.responseId,target.extended)
                    } catch (error: Exception) {
                        throw J1979FreezeCampaign.AdapterReplyError(raw,error)
                    }
                    J1979LiveRecorder.Reply(response,raw)
                },guard=::guard)
                }
            } catch (_: CancellationException) {
                failure = "CANCELLED"
            } catch (_: Exception) {
                failure = "TRANSPORT_ERROR"
            } finally {
                withContext(NonCancellable) {
                    if (transportSessionEpoch.isCurrent(epoch)) {
                        var restored = true
                        val restore=if(target.legacy)original.restoreCommands() else
                            ElmUdsPayloadTransport.restoreCommandsFor(original.protocol)
                        for (command in restore) {
                            val response = runCatching { sendAtCommandInternal(command,1500L,expectedEpoch=epoch) }.getOrNull()
                            if (response == null || !CanConsoleAdapterRestorationPolicy.accepted(response)) restored = false
                        }
                        if (!restored) {
                            failure = "TRANSPORT_ERROR"
                            disconnectIfCurrent(epoch)
                        }
                    }
                }
            }
            val retained = result ?: J1979FreezeCampaign.execute(plan,observe={
                J1979FreezeCampaign.Read(if (failure == "CANCELLED") "CANCELLED" else "CONTEXT_CHANGED",
                    null,0,false)
            })
            J1979FreezeReport(retained,started,System.currentTimeMillis(),rawProtocol,observedProtocol,failure,legacyExchanges).also(retain)
        }
    }

    private suspend fun <T> withPrimaryObdMutationSession(expectedVin: String,
        approval: EcuWriteConsentFlow.Approval, isCurrent: () -> Boolean, mutation: String,
        recipe: suspend (Int, () -> Unit, suspend (ByteArray) -> ByteArray) -> T): T {
        require(mutation == "04" || mutation == "0801")
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }

        require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        val epoch = transportSessionEpoch.capture()
        val original = standardElmProfile
        val protocol = original.protocol
        val (tx, rx) = ElmJ1979EvapTest.addresses(protocol)
        val extended = protocol in setOf(7, 9)
        val width = if (extended) 8 else 3
        val txHex = ElmJ1979EvapTest.hex(tx, width)
        val rxHex = ElmJ1979EvapTest.hex(rx, width)
        fun requireCurrent() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            EcuWriteConsentFlow.requireCurrentForTransmit(approval, isCurrent)
        }
        return commandSessionMutex.withLock {
            requireCurrent()
            check(!isDemoMode && !isSimulationActive && isElmUdsReadCandidate &&
                !isJ2534BridgeConnected() && protocol in availableRawCanProfiles() &&
                standardElmProfile == original)
            try {
                for (command in listOf("ATSP$protocol", "ATH1", "ATS1", "ATD0",
                    "ATCAF0", "ATSH $txHex", "ATCRA $rxHex",
                    "ATFCSH $txHex", "ATFCSD 30 00 00", "ATFCSM1", "ATCFC1")) {
                    requireCurrent()
                    val response = sendAtCommandInternal(command, 1500L, expectedEpoch = epoch,
                        preserveLines = true)
                    check(CanConsoleAdapterRestorationPolicy.accepted(response)) {
                        "ELM rejected physical diagnostic configuration."
                    }
                }
                requireCurrent()
                val selected = sendAtCommandInternal("ATDPN", 1500L, expectedEpoch = epoch)
                check(CanMonitorProtocolPolicy.verifiedElmProtocol(protocol, selected)) {
                    "Physical diagnostic protocol does not match the selected profile."
                }
                requireCurrent()
                var mutationAttempted = false
                recipe(protocol, ::requireCurrent) { payload ->
                    val request = ElmJ1979EvapTest.hex(payload)
                    if (request == mutation) {
                        check(!mutationAttempted) { "A mutating command cannot be retried." }
                        mutationAttempted = true
                    } else {
                        check(request in setOf("0902", "0800", "010D", "010C", "0101", "03", "07", "0A")) {
                            "Unsupported request in dedicated mutation recipe."
                        }
                    }
                    val frame = byteArrayOf(payload.size.toByte()) + payload
                    val response = sendAtCommandInternal(ElmJ1979EvapTest.hex(frame), 2500L,
                        expectedEpoch = epoch, preserveLines = true,
                        beforeTransmit = { requireCurrent() })
                    ElmUdsPayloadTransport.decode(response, rx, extended)
                }
            } finally {
                withContext(NonCancellable) {
                    if (transportSessionEpoch.isCurrent(epoch)) {
                        var restored = true
                        for (command in ElmUdsPayloadTransport.restoreCommandsFor(original.protocol)) {
                            val reply = runCatching {
                                sendAtCommandInternal(command, 1500L, expectedEpoch = epoch)
                            }.getOrNull()
                            if (reply == null || !CanConsoleAdapterRestorationPolicy.accepted(reply))
                                restored = false
                        }
                        if (restored) {
                            val observed = runCatching {
                                sendAtCommandInternal("ATDPN", 1500L, expectedEpoch = epoch)
                            }.getOrNull()
                            restored = observed != null &&
                                CanMonitorProtocolPolicy.verifiedElmProtocol(original.protocol, observed)
                        }
                        if (!restored) failUnrestorableSession(epoch)
                    }
                }
            }
        }
    }

    /** Invalidates ECU-specific support data after a vehicle identity/profile change. */
    fun invalidateObdPidSupportCache() {
        mode01SupportCache.invalidate()
    }

    /**
     * Captures passive CAN traffic from a real, header-capable ELM/STN adapter.
     * The command session stays exclusively locked for the whole capture so live
     * PID polling or another diagnostic request cannot corrupt the monitor stream.
     */
    suspend fun captureCanMonitor(
        durationMs: Long = Long.MAX_VALUE,
        can29Bit: Boolean = false,
        bitrate: Int = 500_000,
        onChunk: (String) -> Unit
    ): String = captureCanMonitor(durationMs, can29Bit, bitrate, { _, _ -> }, onChunk = onChunk)

    /** Setup diagnostics are separate from physical RX frames and their archive. */
    suspend fun captureCanMonitor(
        durationMs: Long,
        can29Bit: Boolean,
        bitrate: Int,
        onDiagnostic: (String, Boolean) -> Unit,
        onUnparsedMonitor: () -> Unit = {},
        onMonitorAttempt: () -> Unit = {},
        onMonitorFailure: () -> Unit = {},
        onRestoring: () -> Unit = {},
        onChunk: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val requestedEpoch = transportSessionEpoch.capture()
        check(isObdCommandChannelAvailable && !isDemoMode && !isSimulationActive) {
            "Live CAN monitoring requires a connected physical OBD command adapter."
        }
        val capabilities = activeAdapterCapabilities
            ?: error("The connected adapter has not been identified.")
        check(capabilities.supportsCanHeaders) {
            "The connected adapter does not report CAN header support."
        }
        require(DiagnosticRouteSelector.rawCanProfile(can29Bit, bitrate) in availableMonitorCanProfiles()) {
            "Selected CAN capture profile was not accepted by the connected adapter."
        }
        require(durationMs >= 1_000L) {
            "CAN monitor duration must be at least one second."
        }

        // Bound admission even when a previous diagnostic still holds the session.
        // A unique mutex owner makes timeout/cancellation at the lock boundary safe.
        val monitorLockOwner = Any()
        try {
            check(withTimeoutOrNull(5_000L) {
                commandSessionMutex.lock(monitorLockOwner)
                true
            } == true) { "CAN monitor could not acquire the diagnostic session within 5 seconds." }
            transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
            check(DiagnosticRouteSelector.rawCanProfile(can29Bit, bitrate) in availableMonitorCanProfiles()) {
                "CAN monitor profile changed while waiting."
            }
            suspend fun boundCommand(command: String, timeoutMs: Long,
                beforeTransmit: () -> Unit = {}, onPrompt: () -> Unit = {},
                stopReading: () -> Boolean = { false },
                onChunk: ((String) -> Unit)? = null): String =
                sendAtCommandInternal(command, timeoutMs, expectedEpoch = requestedEpoch, onChunk = onChunk,
                    beforeTransmit = beforeTransmit, onPrompt = onPrompt, stopReading = stopReading)
            val isStnAdapter = capabilities.tier == AdapterTier.PRO_STN
            val originalProfile = standardElmProfile
            // STMA emits ISO-15765 OBD messages on STN devices; STM is required for raw CAN frames.
            // STM uses the current filter table, so clear it for this session and restore
            // automatic OBD filtering after the capture.
            val monitorCommand = if (isStnAdapter) "STM" else "ATMA"
            val captured = CanCaptureTextBuffer()
            val monitorErrors = CanMonitorErrorTracker(monitorCommand)
            val earlyRefusal = ElmMonitorEarlyRefusal(monitorCommand)
            var refusedWithoutPrompt = false
            var monitorMayBeStreaming = false
            var refusedByReply = false
            var dlcConfirmed = false
            try {
                // Configure one physical CAN format and clear STN receive filters.
                // All steps require explicit adapter acknowledgement before streaming.
                for (command in CanMonitorProtocolPolicy.setupCommands(can29Bit, isStnAdapter, bitrate)) {
                    val timeout = if (command.startsWith("ATSP")) 1_500L else 1_000L
                    onDiagnostic("> $command", true)
                    val answer = boundCommand(command, timeout)
                    val accepted = CanConsoleAdapterRestorationPolicy.accepted(answer)
                    onDiagnostic("< $command: ${answer.trim().take(256)}", accepted)
                    if (!accepted && CanConsoleDlcPolicy.mayCaptureUnparsed(command, isStnAdapter)) {
                        // Some ELM clones reject DLC display. Receive raw text only;
                        // the caller must not parse, count or export inferred CAN RX.
                        onUnparsedMonitor()
                        continue
                    }
                    check(accepted) {
                        "The connected adapter rejected CAN monitor setup: $command"
                    }
                    if (command == CanConsoleDlcPolicy.SHOW) dlcConfirmed = true
                }
                if (bitrate != DiagnosticRouteSelector.SW_CAN_BITRATE) {
                    // A clone may answer OK to ATSP without switching buses.
                    // Query the actual ELM selection before entering an
                    // unterminated monitor where recovery is more difficult.
                    val expected = DiagnosticRouteSelector.elmCanProtocol(can29Bit, bitrate)
                    onDiagnostic("> ATDPN (verify CAN profile)", true)
                    val selected = boundCommand("ATDPN", 1_500L)
                    val matched = CanMonitorProtocolPolicy.verifiedElmProtocol(expected, selected)
                    onDiagnostic("< ATDPN: ${selected.trim().take(256)}", matched)
                    check(matched) { "ELM CAN monitor protocol mismatch: expected $expected" }
                }
                onDiagnostic("> $monitorCommand", true)
                val monitorResponse = boundCommand(monitorCommand, durationMs,
                    beforeTransmit = {
                        monitorMayBeStreaming = true
                        onMonitorAttempt()
                    },
                    onPrompt = { monitorMayBeStreaming = false },
                    stopReading = { refusedWithoutPrompt || monitorErrors.hasFailure() }) { chunk ->
                    captured.append(chunk)
                    monitorErrors.append(chunk)
                    // All four ELM transports deliver partial chunks immediately.
                    // A bare refusal must end the read even without CR/LF or a prompt.
                    if (earlyRefusal.append(chunk)) refusedWithoutPrompt = true
                    onChunk(chunk)
                }
                refusedByReply = ElmObdSessionProfile.monitorCommandExplicitlyRejected(monitorResponse, monitorCommand)
                check(CanMonitorCompletionPolicy.accepted(monitorResponse) &&
                    !refusedWithoutPrompt && !monitorErrors.hasFailureAtEnd()) {
                    "The connected adapter failed or rejected CAN monitor command: $monitorCommand"
                }
            } finally {
                // ELM/STN monitor mode has no normal prompt; ESC returns the adapter
                // to command mode even when the caller cancels the capture.
                withContext(NonCancellable) {
                    // Refusals/errors may arrive just before Stop cancels the command.
                    // Preserve them even when the normal return path never runs.
                    val refused = refusedByReply || monitorErrors.explicitlyRefused || refusedWithoutPrompt
                    if (refused || monitorErrors.hasFailureAtEnd()) onMonitorFailure()
                    if (refused) {
                        synchronized(adapterLifecycleLock) {
                            if (transportSessionEpoch.isCurrent(requestedEpoch)) passiveMonitorRefused = true
                        }
                        onDiagnostic("Passive CAN monitor refused ($monitorCommand: ?); OBD restoration pending", false)
                    }
                    onRestoring()
                    // Interrupt only a monitor that may still be streaming. A rejected
                    // setup or a monitor that already returned its prompt needs no ESC.
                    // A failed necessary interrupt still requires fail-closed restoration.
                    var restored = true
                    if (monitorMayBeStreaming) {
                        onDiagnostic("> ESC (stop CAN monitor)", true)
                        val interrupt = runCatching { boundCommand("\u001B", 1_000L) }
                        restored = interrupt.isSuccess
                        onDiagnostic(if (restored) "< ESC: adapter prompt received"
                            else "< ESC: ${interrupt.exceptionOrNull()?.message.orEmpty().take(256)}", restored)
                    }
                    val commands = CanMonitorProtocolPolicy.restoreCommands(
                        isStnAdapter, originalProfile.protocol, dlcWasEnabled = dlcConfirmed
                    )
                    // If ESC never returned a prompt, the adapter may still
                    // be streaming. Do not send configuration commands into
                    // an unverified command mode or extend the failed cleanup.
                    if (!restored) onDiagnostic("OBD restoration skipped: monitor interrupt not acknowledged", false)
                    // Stop at the first failed configuration exchange. The
                    // original session is disconnected below, never reused.
                    for (command in commands) {
                        if (!restored) break
                        onDiagnostic("> $command (restore OBD)", true)
                        val result = runCatching { boundCommand(command, 1_000L) }
                        val answer = result.getOrNull()
                        val accepted = answer != null && CanConsoleAdapterRestorationPolicy.accepted(answer)
                        onDiagnostic("< $command: " + (answer ?: result.exceptionOrNull()?.message.orEmpty()).trim().take(256), accepted)
                        if (!accepted) restored = false
                    }
                    // ATSP OK does not prove that a clone restored its previous bus.
                    // Independently verify the previously observed classical CAN profile
                    // before making the ordinary OBD command channel available again.
                    if (restored && originalProfile.protocol in 6..9) {
                        onDiagnostic("> ATDPN (verify restored OBD profile)", true)
                        val result = runCatching { boundCommand("ATDPN", 1_500L) }
                        val reply = result.getOrNull()
                        restored = reply != null && CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol, reply)
                        onDiagnostic("< ATDPN: " + (reply ?: result.exceptionOrNull()?.message.orEmpty()).trim().take(256), restored)
                    }
                    // ATSP/ATDPN prove adapter configuration, not that the vehicle's
                    // powertrain ECU is reachable again. Confirm one complete, correlated
                    // Mode 01 PID 00 response before releasing the restored OBD session.
                    if (restored && originalProfile.protocol in 6..9) {
                        onDiagnostic("> 0100 (verify restored ECU response)", true)
                        val result = runCatching { boundCommand("0100", 1_500L) }
                        val reply = result.getOrNull()
                        val observations = reply?.let {
                            CamaroUdsProtocol.parsePidObservations(it, "00", primaryPowertrainResponderOnly = true)
                        }.orEmpty()
                        restored = observations.any { it.responder != null && it.bytes.size == 4 }
                        onDiagnostic("< 0100: " +
                            (reply ?: result.exceptionOrNull()?.message.orEmpty()).trim().take(256), restored)
                    }
                    if (!restored) {
                        // An old operation cannot tear down a replacement adapter.
                        val transportKind = synchronized(adapterLifecycleLock) {
                            if (!transportSessionEpoch.isCurrent(requestedEpoch))
                                throw ObdSupersededSessionException(CanAdapterRestorationException())
                            activeTransport.also { disconnect() }
                        }
                        throw CanAdapterRestorationException(transportKind)
                    }
                    // Do not announce a recovered OBD channel before every
                    // restoration acknowledgement and applicable protocol check.
                    transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
                    if (refused) onDiagnostic("OBD adapter configuration restored after passive monitor refusal", true)
                }
            }
            captured.snapshot()
        } finally {
            if (commandSessionMutex.holdsLock(monitorLockOwner))
                commandSessionMutex.unlock(monitorLockOwner)
        }
    }

    /**
     * Transmits one explicitly addressed Classical CAN frame through a physical ELM/STN
     * adapter. Receive/header support is checked separately from simulation state; this
     * path never routes through the demo adapter or the ISO-TP-only J2534 bridge.
     */
    suspend fun sendRawCanFrameWithStatus(
        frame: RawCanFrame,
        approval: EcuWriteConsentFlow.Approval,
        // Passive read-only observation, never an alternative TX permission.
        // The console stores all physical RX chunks before the matcher drops
        // older events from its deliberately bounded recent-record window.
        onPhysicalResponseChunk: (String, Long) -> Unit = { _, _ -> },
        bitrate: Int = 500_000,
        isOperatorContextCurrent: () -> Boolean
    ): CanConsoleRawTransmissionResult =
        run {
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }

        withContext(Dispatchers.IO) {
        val requestedEpoch = transportSessionEpoch.capture()
        // The raw payload may be a mutating ECU command. No public no-approval
        // convenience entrypoint may bypass the two independent UI actions.
        EcuWriteConsentFlow.requireCurrentForTransmit(approval, isOperatorContextCurrent)
        check(isObdCommandChannelAvailable && !isDemoMode && !isSimulationActive) {
            "Raw CAN transmission requires a connected physical adapter."
        }
        val capabilities = activeAdapterCapabilities
            ?: error("The connected adapter has not been identified.")
        check(capabilities.supportsCanHeaders) {
            "The connected adapter has not confirmed CAN header support."
        }
        check(capabilities.supportsCanTransmit) {
            "CAN transmission is disabled: no real ECU response to the read-only 0100 capability probe was observed."
        }
        check(activeTransport in setOf("BLUETOOTH", "BLE", "USB", "WIFI")) {
            "Raw CAN transmission is not available on this transport."
        }
        require(bitrate in setOf(250_000, 500_000)) { "SW-CAN raw console is receive-only until its TX path is qualified." }
        require(frame.data.size in 1..8) { "Classical CAN payloads must contain 1 to 8 bytes." }
        require(if (frame.isExtended) frame.canId in 0..0x1FFFFFFFL else frame.canId in 0..0x7FFL) {
            "CAN identifier is outside the selected 11-bit/29-bit range."
        }
        require(SafeRawCanTransmitPolicy.allows(frame)) {
            "The raw CAN console refused an unsafe or unqualified diagnostic request."
        }

        commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
            check(DiagnosticRouteSelector.elmCanProtocol(frame.isExtended, bitrate) in availableRawCanProfiles()) {
                "CAN transmission profile is unavailable on the current adapter."
            }
            suspend fun boundCommand(
                command: String,
                timeoutMs: Long,
                onChunk: ((String) -> Unit)? = null,
                beforeTransmit: () -> Unit = {}
            ): String = sendAtCommandInternal(
                command, timeoutMs, expectedEpoch = requestedEpoch,
                onChunk = onChunk, beforeTransmit = beforeTransmit
            )
            val protocol = DiagnosticRouteSelector.elmCanProtocol(frame.isExtended, bitrate).toString()
            val header = if (frame.isExtended) {
                frame.canId.toString(16).uppercase().padStart(8, '0')
            } else {
                frame.canId.toString(16).uppercase().padStart(3, '0')
            }
            val originalProfile = standardElmProfile
            val timedCorrelation = CanConsoleLiveDiagnosticCorrelation(
                frame, requireExplicitStart = true
            )
            try {
                val protocolResponse = boundCommand("ATSP$protocol", 1_500L)
                check(CanConsoleAdapterRestorationPolicy.accepted(protocolResponse)) {
                    "The adapter rejected the selected CAN protocol."
                }
                // Refuse TX if ATSP was acknowledged without actual CAN
                // protocol selection. No payload/ISO-TP activity occurs first.
                val observedProtocol = boundCommand("ATDPN", 1_500L)
                check(CanMonitorProtocolPolicy.verifiedElmProtocol(protocol.toInt(), observedProtocol)) {
                    "ELM CAN TX protocol mismatch: expected $protocol"
                }
                val formattingResponse = boundCommand("ATCAF0", 1_500L)
                check(CanConsoleAdapterRestorationPolicy.accepted(formattingResponse)) {
                    "The adapter cannot enter raw CAN formatting mode."
                }
                // CAF0 controls formatting, not automatic ISO-TP Flow Control.
                // Reset any previous user-defined FC header/bytes to mode 0,
                // then require CFC1 on the actual physical adapter.
                for (command in CanConsoleIsotpFlowControlPolicy.setupCommands()) {
                    val flowControlResponse = boundCommand(command, 1_500L)
                    check(CanConsoleIsotpFlowControlPolicy.adapterConfirmed(flowControlResponse)) {
                        "The adapter did not confirm ISO-TP automatic flow control."
                    }
                }
                val headerResponse = boundCommand("ATSH $header", 1_500L)
                check(CanConsoleAdapterRestorationPolicy.accepted(headerResponse)) {
                    "The adapter rejected CAN header $header."
                }
                val headersResponse = boundCommand("ATH1", 1_000L)
                val spacesResponse = boundCommand("ATS1", 1_000L)
                val dlcResponse = boundCommand(CanConsoleDlcPolicy.SHOW, 1_000L)
                check(CanConsoleAdapterRestorationPolicy.accepted(headersResponse) &&
                    CanConsoleAdapterRestorationPolicy.accepted(spacesResponse) &&
                    CanConsoleAdapterRestorationPolicy.accepted(dlcResponse)) {
                    "The adapter cannot expose received CAN identifiers and explicit DLC."
                }
                val payload = frame.data.joinToString(" ") {
                    "%02X".format(java.util.Locale.ROOT, it.toInt() and 0xFF)
                }
                timedCorrelation.beginRequest(System.nanoTime() / 1_000_000L)
                // AT configuration may be queued, but the ECU payload itself
                // must still belong to the originally confirmed account,
                // vehicle and adapter at the exact physical TX boundary.
                val frameResponse = boundCommand(
                    payload, 4_000L,
                    onChunk = { chunk ->
                        val receivedAtWallClock = System.currentTimeMillis()
                        timedCorrelation.append(
                            chunk, System.nanoTime() / 1_000_000L, receivedAtWallClock
                        )
                        // This callback gets the actual adapter RX chunks,
                        // including records beyond the 300-item diagnostic window.
                        onPhysicalResponseChunk(chunk, receivedAtWallClock)
                    },
                    beforeTransmit = {
                        transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
                        EcuWriteConsentFlow.requireCurrentForTransmit(
                            approval, isOperatorContextCurrent
                        )
                    }
                )
                val diagnosticStatus = timedCorrelation.complete(
                    System.nanoTime() / 1_000_000L, System.currentTimeMillis()
                )
                // An explicit adapter OK establishes TX only. A correlated ECU
                // reply may also establish completion, but unmatched bus traffic
                // and late ISO-TP continuations never do.
                check(CanConsolePhysicalTransmissionPolicy.confirmed(
                    adapterOutput = frameResponse,
                    diagnosticStatus = diagnosticStatus,
                    hasExplicitAck = timedCorrelation.hasExplicitAdapterAck(),
                    hasAdapterError = timedCorrelation.hasAdapterError()
                )) {
                    "The adapter did not confirm the raw CAN transmission."
                }
                CanConsoleRawTransmissionResult(
                    frameResponse, diagnosticStatus, timedCorrelation.recentReceivedRecords()
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // A complete CAN line may be missing only its CR/LF when the
                // stream was cancelled. Drain it for the history, not for TX success.
                timedCorrelation.complete(
                    System.nanoTime() / 1_000_000L, System.currentTimeMillis()
                )
                throw CanConsolePhysicalExchangeCancelled(
                    timedCorrelation.recentReceivedRecords(), cancelled
                )
            } catch (superseded: ObdSupersededSessionException) {
                throw superseded
            } catch (error: Exception) {
                // An adapter error/timeout does not erase already observed RX.
                timedCorrelation.complete(
                    System.nanoTime() / 1_000_000L, System.currentTimeMillis()
                )
                throw CanConsolePhysicalExchangeException(
                    timedCorrelation.recentReceivedRecords(), error
                )
            } finally {
                // Restore the original negotiated functional OBD profile.
                withContext(NonCancellable) {
                    // A successful TX is not permission to keep using an adapter whose
                    // CAN protocol/header could not be restored. Try every cleanup step,
                    // then close the physical session if *any* step was unconfirmed.
                    var restored = true
                    for (command in listOf(
                        // Raw TX uses ATD1 so that RX can be parsed exactly.
                        // Restore the ordinary OBD presentation on cleanup.
                        CanConsoleDlcPolicy.HIDE,
                        CanConsoleIsotpFlowControlPolicy.RESTORE_AUTOMATIC_MODE,
                        CanConsoleIsotpFlowControlPolicy.ENABLE_AUTOMATIC
                    ) + originalProfile.restoreCommands()) {
                        val timeout = 1_500L
                        val answer = runCatching { boundCommand(command, timeout) }.getOrNull()
                        if (answer == null || !CanConsoleAdapterRestorationPolicy.accepted(answer))
                            restored = false
                    }
                    if (!restored) {
                        // An old operation cannot tear down a replacement adapter.
                        if (!transportSessionEpoch.isCurrent(requestedEpoch))
                            throw ObdSupersededSessionException(CanAdapterRestorationException())
                        val transportKind = activeTransport
                        disconnect()
                        throw CanConsolePhysicalExchangeException(
                            timedCorrelation.recentReceivedRecords(),
                            CanAdapterRestorationException(transportKind)
                        )
                    }
                }
            }
        }
        }
    }

    suspend fun sendAtCommand(
        command: String,
        timeoutMs: Long = 1200L,
        beforeTransmit: () -> Unit = {}
    ): String {
        // This public helper is strictly for ELM/STN adapter configuration.
        // ECU payloads, including OBD/UDS reads and every mutation, must use
        // their typed transport entry point so policy and consent cannot be bypassed.
        val adapterCommand = AdapterAtCommandPolicy.validate(command)
        val requestedEpoch = transportSessionEpoch.capture()
        return withContext(Dispatchers.IO) {
            commandSessionMutex.withLock {
                transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
                // Adapter setup may run before capability detection has cleared
                // demo mode. The epoch check is valid here; a channel-available
                // check would incorrectly reject the initial ATZ/ATI handshake.
                sendAtCommandInternal(
                    adapterCommand, timeoutMs, expectedEpoch = requestedEpoch,
                    beforeTransmit = beforeTransmit
                )
            }
        }
    }

    private suspend fun sendAtCommandInternal(
        command: String,
        timeoutMs: Long,
        expectedEpoch: Long? = null,
        onChunk: ((String) -> Unit)? = null,
        beforeTransmit: () -> Unit = {},
        preserveLines: Boolean = false,
        onPrompt: () -> Unit = {},
        stopReading: () -> Boolean = { false }
    ): String = withContext(Dispatchers.IO) {
        commandMutex.withLock {
            // The operation may have waited on the command mutex across a reconnect.
            if (expectedEpoch != null) transportSessionEpoch.requireQueuedCurrent(expectedEpoch)
            val sessionEpoch = expectedEpoch ?: transportSessionEpoch.capture()
            val sessionTransport = activeTransport
            val commandContext = currentCoroutineContext()
            fun ensureSameSession() {
                commandContext.ensureActive()
                transportSessionEpoch.requireCurrent(sessionEpoch)
                if (activeTransport != sessionTransport) {
                    throw ObdTransportDisconnectedException("OBD connection changed during command")
                }
            }
            val payload = ElmResponseCompletion.wireBytes(command)
            val interruptingMonitor = ElmResponseCompletion.isMonitorInterrupt(command)
            ensureSameSession()
            // Check the operator's account, vehicle and connection consent
            // at the physical command boundary, not only at queue admission.
            // Read-only commands use the default no-op callback.
            // RFCOMM performs the actual boundary check in its bounded write
            // worker, after any residual stream drain. Do not mark monitor TX
            // as attempted twice or before a byte can reach that socket.
            if(sessionTransport != "BLUETOOTH") beforeTransmit()
            ensureSameSession()
            try {
            if (sessionTransport == "USB") {
                usbTransport.write(payload)
                val buffer = StringBuilder(); val bytes = ByteArray(256); val budget = ElmCommandReadBudget(timeoutMs)
                var promptReceived = false
                while (budget.remainingMs() > 0 && !stopReading()) {
                    ensureSameSession()
                    val n = usbTransport.read(bytes, budget.pollTimeoutMs(100) ?: break)
                    ensureSameSession()
                    if (n > 0) {
                        val chunk = String(bytes, 0, n, Charsets.US_ASCII)
                        val payloadChunk = chunk.substringBefore('>')
                        if (!interruptingMonitor && (buffer.length < 1024 || onChunk == null)) {
                            buffer.append(if (onChunk == null) payloadChunk else payloadChunk.take(1024 - buffer.length))
                        }
                        if (payloadChunk.isNotEmpty()) onChunk?.invoke(payloadChunk)
                        if (chunk.contains('>')) { promptReceived = true; onPrompt(); break }
                    } else if (n < 0) {
                        throw java.io.EOFException("USB OBD adapter disconnected while reading")
                    } else delay(minOf(10L, budget.remainingMs()))
                }
                ensureSameSession()
                ElmResponseCompletion.requirePrompt(
                    command,
                    streaming = ElmResponseCompletion.isUnterminatedMonitorCommand(command, onChunk != null),
                    promptReceived = promptReceived
                )
                ensureSameSession()
                normalizeElmReply(buffer.toString(), command, preserveLines)
            } else if (sessionTransport == "BLE") {
                bleTransport.write(payload)
                val buffer = StringBuilder(); val bytes = ByteArray(512); val budget = ElmCommandReadBudget(timeoutMs)
                var promptReceived = false
                while (budget.remainingMs() > 0 && !stopReading()) {
                    ensureSameSession()
                    val n = bleTransport.read(bytes, budget.pollTimeoutMs(100) ?: break)
                    ensureSameSession()
                    if (n > 0) {
                        val chunk = String(bytes, 0, n, Charsets.US_ASCII)
                        val payloadChunk = chunk.substringBefore('>')
                        if (!interruptingMonitor && (buffer.length < 1024 || onChunk == null)) {
                            buffer.append(if (onChunk == null) payloadChunk else payloadChunk.take(1024 - buffer.length))
                        }
                        if (payloadChunk.isNotEmpty()) onChunk?.invoke(payloadChunk)
                        if (chunk.contains('>')) { promptReceived = true; onPrompt(); break }
                    } else delay(minOf(10L, budget.remainingMs()))
                }
                ensureSameSession()
                ElmResponseCompletion.requirePrompt(
                    command,
                    streaming = ElmResponseCompletion.isUnterminatedMonitorCommand(command, onChunk != null),
                    promptReceived = promptReceived
                )
                ensureSameSession()
                normalizeElmReply(buffer.toString(), command, preserveLines)
            } else if (sessionTransport == "WIFI") {
                wifiTransport.write(payload)
                val buffer = StringBuilder(); val bytes = ByteArray(256); val budget = ElmCommandReadBudget(timeoutMs)
                var promptReceived = false
                while (budget.remainingMs() > 0 && !stopReading()) {
                    ensureSameSession()
                    try {
                        val n = wifiTransport.read(bytes, budget.pollTimeoutMs(100) ?: break)
                        ensureSameSession()
                        if (n > 0) {
                            val chunk = String(bytes, 0, n, Charsets.US_ASCII)
                            val payloadChunk = chunk.substringBefore('>')
                            if (!interruptingMonitor && (buffer.length < 1024 || onChunk == null)) {
                            buffer.append(if (onChunk == null) payloadChunk else payloadChunk.take(1024 - buffer.length))
                        }
                            if (payloadChunk.isNotEmpty()) onChunk?.invoke(payloadChunk)
                            if (chunk.contains('>')) { promptReceived = true; onPrompt(); break }
                        } else if (n < 0) {
                            throw java.io.EOFException("Wi-Fi OBD adapter closed the connection")
                        }
                    } catch (_: java.net.SocketTimeoutException) { }
                    delay(minOf(10L, budget.remainingMs()))
                }
                ensureSameSession()
                ElmResponseCompletion.requirePrompt(
                    command,
                    streaming = ElmResponseCompletion.isUnterminatedMonitorCommand(command, onChunk != null),
                    promptReceived = promptReceived
                )
                ensureSameSession()
                normalizeElmReply(buffer.toString(), command, preserveLines)
            } else {
                check(sessionTransport == "BLUETOOTH") {
                    "An ELM command cannot be sent through the selected transport."
                }
                val out = outputStream; val inp = inputStream; val ownedSocket = socket
                if (out == null || inp == null || ownedSocket?.isConnected != true) {
                    throw ObdTransportDisconnectedException("Bluetooth OBD adapter is not connected")
                }
                // Bound the drain if the adapter was left streaming CAN.
                val drainStart = android.os.SystemClock.elapsedRealtime()
                var drained = 0
                while (!interruptingMonitor && inp.available() > 0) {
                    ensureSameSession()
                    if (drained >= 8192 || android.os.SystemClock.elapsedRealtime() - drainStart >= 500L) {
                        throw java.net.SocketTimeoutException("Bluetooth adapter continuously streaming; reconnect after stopping monitor")
                    }
                    if (inp.read() < 0) throw java.io.EOFException("Bluetooth OBD adapter disconnected")
                    drained++
                }
                ensureSameSession()
                BoundedBluetoothConnect.write(timeoutMs.coerceIn(1L, 4000L), write = {
                    ensureSameSession()
                    if (socket !== ownedSocket || !ownedSocket.isConnected)
                        throw ObdTransportDisconnectedException("Bluetooth command socket was replaced")
                    // Recheck approval after drain and worker dispatch, just
                    // before sending bytes on this exact socket.
                    beforeTransmit()
                    ensureSameSession()
                    out.write(payload)
                    out.flush()
                }, close = { ownedSocket.close() })
                val buffer = StringBuilder()
                val budget = ElmCommandReadBudget(timeoutMs)
                val bytes=ByteArray(256)
                var promptReceived = false
                while (budget.remainingMs() > 0 && !stopReading()) {
                    ensureSameSession()
                    val queued=inp.available()
                    if(queued>0) {
                        // Read at most the bytes already reported ready. This
                        // avoids one available()/read() call per CAN character.
                        val n=inp.read(bytes,0,minOf(queued,bytes.size))
                        ensureSameSession()
                        if(n<0)throw java.io.EOFException("Bluetooth OBD adapter disconnected")
                        if(n==0){delay(minOf(10L,budget.remainingMs()));continue}
                        val chunk=String(bytes,0,n,Charsets.US_ASCII)
                        val payloadChunk=chunk.substringBefore('>')
                        if(!interruptingMonitor && (buffer.length<1024 || onChunk==null)) {
                            buffer.append(if(onChunk==null)payloadChunk else payloadChunk.take(1024-buffer.length))
                        }
                        // Preserve the actual chunk, including incomplete lines.
                        // The caller's bounded framer handles arbitrary splits.
                        if(payloadChunk.isNotEmpty())onChunk?.invoke(payloadChunk)
                        if(chunk.contains('>')){promptReceived=true;onPrompt();break}
                    } else delay(minOf(15L,budget.remainingMs()))
                }
                ensureSameSession()
                ElmResponseCompletion.requirePrompt(
                    command,
                    streaming = ElmResponseCompletion.isUnterminatedMonitorCommand(command, onChunk != null),
                    promptReceived = promptReceived
                )
                ensureSameSession()
                normalizeElmReply(buffer.toString(), command, preserveLines)
            }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A failing read from a replaced socket must not cause the ViewModel
                // to disconnect the successor session after a fast reconnect.
                if (!transportSessionEpoch.isCurrent(sessionEpoch)) {
                    throw ObdSupersededSessionException(error)
                }
                throw error
            }
        }
    }

    /**
     * Connects to the Windows J2534 bridge. The selected PC driver performs ISO-TP;
     * the Android side exchanges complete UDS payloads only.
     */
    suspend fun connectJ2534Bridge(
        host: String,
        port: Int,
        pairingToken: String,
        requestCanId: Int,
        responseCanId: Int,
        can29Bit: Boolean,
        protocolNumber: Int = 33
    ): Result<String> = withContext(Dispatchers.IO) {
        // A malformed token, public host or incompatible CAN profile must
        // never tear down an already working Bluetooth/USB/Wi-Fi adapter.
        try {
            J2534BridgeConnectionPreflight.requireValid(
                host, port, pairingToken, requestCanId, responseCanId,
                can29Bit, protocolNumber
            )
        } catch (invalid: IllegalArgumentException) {
            return@withContext Result.failure(invalid)
        }
        val epoch = beginAdapterConnection()
        val bridge = J2534BridgeTransport(host, port, pairingToken)
        try {
            val info = bridge.connect(requestCanId, responseCanId, can29Bit, protocolNumber)
            // The TLS handshake can finish after a different adapter has been
            // selected. Never publish a stale bridge over the replacement.
            synchronized(adapterLifecycleLock) {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                j2534BridgeTransport = bridge
                j2534BridgeRequestCanId = requestCanId
                j2534BridgeResponseCanId = responseCanId
                j2534BridgeProtocolNumber = bridge.negotiatedProtocolNumber
                    ?: error("The J2534 bridge did not publish its admitted physical profile.")
                j2534BridgeCan29Bit = can29Bit
                activeTransport = "J2534_BRIDGE"
                isDemoMode = false
                isSimulationActive = false
            }
            Result.success(info)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            bridge.close()
            throw cancelled
        } catch (error: Exception) {
            bridge.close()
            Result.failure(error)
        }
    }

    fun createJ2534BridgeUdsClient(
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int,
        policy: UdsAccessPolicy = UdsAccessPolicy.readOnly(),
        timeoutMs: Long = 5000L
    ): UdsClient {
        val transport = j2534BridgeTransport
            ?: error("The Windows J2534 bridge is not connected.")
        require(requestCanId == j2534BridgeRequestCanId && responseCanId == j2534BridgeResponseCanId &&
            protocolNumber == j2534BridgeProtocolNumber) {
            "The J2534 bridge is configured for CAN IDs 0x${j2534BridgeRequestCanId?.toString(16)?.uppercase()} → 0x${j2534BridgeResponseCanId?.toString(16)?.uppercase()}. Disconnect and reconnect after changing the ECU CAN IDs or CAN profile."
        }
        check(activeTransport == "J2534_BRIDGE" && !isDemoMode && !isSimulationActive) {
            "J2534 UDS is disabled when no real PC bridge is connected."
        }
        return UdsClient(transport, policy, timeoutMs)
    }

    /**
     * Runs one real J2534 read-only UDS operation under the same transaction
     * lock used by ECU memory backups, identification and OBD command sessions.
     * Prevents DID/DTC reads from interrupting a two-pass physical backup.
     *
     * Both the queued session and the completed result are tied to the current
     * connection epoch, so reconnects cannot reuse an obsolete bridge.
     */
    suspend fun <T> withSelectedUdsReadSession(
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int,
        timeoutMs: Long = 5000L,
        readDids: Set<Int> = emptySet(),
        block: suspend (UdsClient) -> T
    ): T = withSelectedUdsReadSessionAtEpoch(
        epoch = transportSessionEpoch.capture(),
        requestCanId = requestCanId,
        responseCanId = responseCanId,
        protocolNumber = protocolNumber,
        timeoutMs = timeoutMs,
        readDids = readDids,
        block = block
    )

    /**
     * Opens the selected physical route using the caller's already captured
     * transport epoch. Long-running acquisitions must not capture a replacement
     * epoch after their own admission guard: otherwise a reconnect in that gap
     * could let stale work enter (and potentially retire) the replacement link.
     */
    private suspend fun <T> withSelectedUdsReadSessionAtEpoch(
        epoch: Long,
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int,
        timeoutMs: Long,
        readDids: Set<Int>,
        block: suspend (UdsClient) -> T
    ): T {
        // Route once per operation, never retry on a different ECU or adapter.
        val extended = protocolNumber in setOf(34, 36, 64)
        require(protocolNumber in setOf(33, 34, 35, 36, 63, 64))
        val maxId = if (extended) 0x1FFFFFFF else 0x7FF
        require(requestCanId in 0..maxId && responseCanId in 0..maxId &&
            requestCanId != responseCanId)
        transportSessionEpoch.requireCurrent(epoch)
        require(protocolNumber in availableUdsReadProfiles(requestCanId, responseCanId)) {
            "The selected connector and ECU address pair do not admit this UDS profile."
        }
        val result = when {
            isJ2534BridgeConnected() -> withJ2534BridgeUdsSessionAtEpoch(epoch,
                requestCanId, responseCanId, protocolNumber, timeoutMs, readDids, block)
            StnUdsSessionAdmission.allowsReadCandidate(activeAdapterCapabilities,
                isObdCommandChannelAvailable, protocolNumber) ->
                withStnUdsSessionAtEpoch(epoch, requestCanId, responseCanId, protocolNumber,
                    timeoutMs, readDids, null, block, readCandidate = true)
            isElmUdsReadCandidate && protocolNumber in setOf(33, 34, 35, 36) ->
                withElmUdsReadSession(epoch, requestCanId, responseCanId, protocolNumber,
                    timeoutMs, readDids, block)
            else -> error("No compatible implemented UDS transport on the current adapter.")
        }
        transportSessionEpoch.requireCurrent(epoch)
        return result
    }

    /**
     * Opens a VIN/profile-bound identity capture inside the already selected
     * physical UDS session. The existing transport mutex, connection epoch,
     * STN restoration and J2534/ELM session ownership remain authoritative.
     */
    suspend fun <T> withSelectedProfiledUdsReadSession(
        vehicle: VehicleProfile,
        profile: DocumentedUdsReadProfile,
        protocolNumber: Int,
        timeoutMs: Long = 5000L,
        block: suspend (ProfiledUdsReadSession) -> T
    ): T {
        require(timeoutMs in 1..30_000L) {
            "Profiled UDS session timeout must be between 1 and 30000 ms."
        }
        require(protocolNumber in setOf(33, 34, 35, 36, 63, 64))
        val protocolUsesExtendedIds = protocolNumber in setOf(34, 36, 64)
        require(profile.extendedCanId == protocolUsesExtendedIds) {
            "The documented profile CAN identifier format does not match the selected connector protocol."
        }
        val profileIssues = profile.compatibilityDefinitionIssues(vehicle)
        require(profileIssues.isEmpty()) {
            "UDS read profile rejected before connector admission: " + profileIssues.joinToString("; ")
        }
        return withSelectedUdsReadSession(
            requestCanId = profile.requestCanId,
            responseCanId = profile.responseCanId,
            protocolNumber = protocolNumber,
            timeoutMs = timeoutMs,
            readDids = profile.readableDids
        ) { client ->
            val session = ProfiledUdsReadSession.open(
                client = client,
                vehicle = vehicle,
                profile = profile,
                timeoutMs = timeoutMs
            )
            block(session)
        }
    }

    /**
     * Sequential, read-only module inventory using the same reserved connector
     * session path as single-module identity capture. Modules without exactly
     * one compatible documented profile are reported without opening the
     * adapter; each admitted module gets its own bounded session and cleanup.
     */
    suspend fun scanSelectedProfiledUdsModules(
        vehicle: VehicleProfile,
        profiles: List<DocumentedUdsReadProfile>,
        protocolNumber: Int,
        timeoutMs: Long = 5000L,
        moduleIds: List<String> = ProfiledUdsModuleInventory.CORE_CAMARO_MODULES
    ): List<ProfiledUdsModuleInventory.Result> =
        ProfiledUdsModuleInventory.scanSessions(
            vehicle = vehicle,
            profiles = profiles,
            moduleIds = moduleIds,
            timeoutMs = timeoutMs
        ) { profile ->
            try {
                withSelectedProfiledUdsReadSession(
                    vehicle = vehicle,
                    profile = profile,
                    protocolNumber = protocolNumber,
                    timeoutMs = timeoutMs
                ) { session -> session }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A stale session must abort this inventory even though it
                // must not disconnect the newer adapter. Actual transport or
                // restoration failures also abort; ECU-level identity errors
                // remain classifiable as IDENTITY_UNVERIFIED by the inventory.
                if (error is ObdSupersededSessionException ||
                    ObdTransportFailurePolicy.isConnectionLoss(error)
                ) {
                    throw ProfiledUdsInventoryAbortedException(profile.moduleId, error)
                }
                throw error
            }
        }

    /**
     * Native GM identity read for an explicitly selected physical ECU path.
     * Android ELM/STN and the CamaroDiag-owned J2534 bridge keep their existing
     * session mutex, adapter restoration and epoch checks. GDS2 is not invoked.
     * No default address or transmission profile is fabricated here.
     */
    suspend fun readSelectedGmlanIdentity(
        expectedVin: String,
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int,
        requireCurrent: () -> Unit = {}
    ): GmlanIdentityEvidence {
        requireCurrent()
        check(!isDemoMode && !isSimulationActive) {
            "GM ECU identity requires a real connected diagnostic interface."
        }
        // Four to six physical ISO-TP exchanges and adapter negotiation share
        // one bounded admission. A timeout is a failed identity observation,
        // not an indefinitely busy UI or an automatic ECU retransmission.
        // withSelectedUdsReadSession owns all necessary non-cancellable
        // adapter restoration before withTimeout can finish.
        val observed = try {
            withTimeout(45_000L) {
                withSelectedUdsReadSession(
                    requestCanId, responseCanId, protocolNumber,
                    timeoutMs = 5_000L
                ) { client ->
                    GmlanReadOnlyIdentity.readStable(client, expectedVin, requireCurrent)
                }
            }
        } catch (_: TimeoutCancellationException) {
            throw GmlanIdentityReadTimeoutException()
        }
        requireCurrent()
        val extended = protocolNumber in setOf(34, 36, 64)
        val address = String.format(java.util.Locale.ROOT,
            if (extended) "%08X" else "%03X", responseCanId)
        return GmlanIdentityEvidence.validate(
            observed.vin, observed.osid, observed.osDid, address, address,
            physicalRead = true, readOnly = true, flashQualified = false
        )
    }

    /**
     * Physical binding for a qualified OEM action, not an arbitrary payload
     * console. No production profile is installed yet. Callbacks receive only
     * the same endpoint's read client; they must not reacquire this mutex.
     */
    suspend fun executeQualifiedGmlanControl(
        action: com.camarodiag.gen5.control.GmlanDeviceControl.VerifiedAction,
        admission: com.camarodiag.gen5.control.GmlanDeviceControl.Admission,
        approval: EcuWriteConsentFlow.Approval,
        isContextCurrent: () -> Boolean,
        refreshAdmission: suspend (UdsClient) -> com.camarodiag.gen5.control.GmlanDeviceControl.Admission?,
        observeEffect: suspend (UdsClient) -> Boolean?
    ): com.camarodiag.gen5.control.GmlanDeviceControl.Result {
        val route = action.physicalRoute ?: return com.camarodiag.gen5.control.GmlanDeviceControl.Result(
            com.camarodiag.gen5.control.GmlanDeviceControl.Outcome.REFUSED,false,false,false,"No qualified physical route")
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }
        val epoch = transportSessionEpoch.capture()
        val bridge = j2534BridgeTransport.takeIf { isJ2534BridgeConnected() }
        val originalKind = activeTransport
        fun physical(): Boolean = transportSessionEpoch.isCurrent(epoch) && !isDemoMode && !isSimulationActive &&
            activeTransport == originalKind && if (bridge != null) {
                isJ2534BridgeConnected() && j2534BridgeTransport === bridge &&
                    j2534BridgeRequestCanId == route.requestCanId && j2534BridgeResponseCanId == route.responseCanId &&
                    j2534BridgeProtocolNumber == route.protocolNumber
            } else {
                StnUdsSessionAdmission.allowsRead(activeAdapterCapabilities,isObdCommandChannelAvailable) &&
                    StnUdsSessionAdmission.allowsReadCandidate(activeAdapterCapabilities,isObdCommandChannelAvailable,route.protocolNumber)
            }
        fun requirePhysical() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(physical()) { "Qualified controller transport changed" }
        }
        fun requireConsent() {
            requirePhysical()
            EcuWriteConsentFlow.requireCurrentForTransmit(approval,isContextCurrent)
        }
        if (!physical() || !isContextCurrent()) return com.camarodiag.gen5.control.GmlanDeviceControl.Result(
            com.camarodiag.gen5.control.GmlanDeviceControl.Outcome.REFUSED,false,false,false,"No current qualified STN/J2534 route")
        var readClient: UdsClient? = null
        var stn: StnUdsPayloadTransport? = null
        var activationAttempted = false
        var activationInProgress = false
        var cancelConfirmed = false
        var normalConfirmed = false
        var entered = false
        val transport = object : com.camarodiag.gen5.control.GmlanDeviceControl.Transport {
            override fun samePhysicalConnection() = entered && physical()
            override suspend fun <T> exclusive(block: suspend () -> T): T = commandSessionMutex.withLock {
                requireConsent()
                val originalProfile = standardElmProfile
                entered = true
                try {
                    if (bridge == null) stn = StnUdsPayloadTransport(
                        route.requestCanId,route.responseCanId,route.protocolNumber
                    ) { command,timeout ->
                        requirePhysical()
                        // Recheck the consent after adapter setup, immediately before
                        // the STPX which actually carries the actuator command.
                        if (activationInProgress && command.startsWith("STPX ",true)) requireConsent()
                        sendAtCommandInternal(command,timeout,expectedEpoch=epoch,preserveLines=true)
                    }
                    val readTransport = object : UdsPayloadTransport {
                        override suspend fun exchange(payload: ByteArray,timeoutMs: Long): ByteArray {
                            requireConsent()
                            require(isGmlanIdentityRead(payload) || (payload.size==3 &&
                                payload[0]==0x22.toByte() &&
                                (((payload[1].toInt() and 255) shl 8) or (payload[2].toInt() and 255)) in route.readbackDids))
                            val response=bridge?.exchange(payload,timeoutMs) ?: checkNotNull(stn).exchange(payload,timeoutMs)
                            requireConsent()
                            return response
                        }
                        override suspend fun sendOnly(payload:ByteArray,timeoutMs:Long) =
                            error("Qualified actuator readback client cannot send unacknowledged services")
                    }
                    readClient=UdsClient(readTransport,UdsAccessPolicy.readOnly(route.readbackDids),3000L)
                    block()
                } finally {
                    readClient=null
                    entered=false
                    withContext(NonCancellable) {
                        if (transportSessionEpoch.isCurrent(epoch)) {
                            if (activationAttempted && !(cancelConfirmed && normalConfirmed)) {
                                // Uncertain restoration: retire only the original connection.
                                disconnectIfCurrent(epoch)
                            } else if (bridge==null && stn!=null) {
                                val restore=StnUdsAdapterRestoration.restore(originalProfile.protocol) { command ->
                                    sendAtCommandInternal(command,1500L,expectedEpoch=epoch)
                                }
                                var restored=restore.succeeded
                                if (restored && originalProfile.protocol in 6..9) {
                                    val observed=runCatching {
                                        sendAtCommandInternal("ATDPN",1500L,expectedEpoch=epoch)
                                    }.getOrNull()
                                    restored=observed!=null &&
                                        CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol,observed)
                                }
                                if (!restored) failUnrestorableSession(epoch)
                            }
                        }
                    }
                    stn=null
                }
            }
            override suspend fun exchange(request:ByteArray):ByteArray {
                requirePhysical()
                check(entered)
                val activate=action.matchesActivationPdu(request)
                val cancel=request.contentEquals(byteArrayOf(0xAE.toByte(),0))
                val normal=request.contentEquals(byteArrayOf(0x20))
                check((activate && !activationAttempted) || (cancel && activationAttempted && !cancelConfirmed) ||
                    (normal && activationAttempted && !normalConfirmed)) { "Out-of-scope actuator request" }
                if (activate) {
                    requireConsent()
                    activationAttempted=true
                    activationInProgress=true
                }
                val reply=try {
                    if (bridge != null) bridge.exchangeOperatorUds(request,3000L,approval) {
                        requirePhysical()
                        if (activate) requireConsent()
                    } else checkNotNull(stn).exchangeOperator(
                        request, 3000L, approval
                    ) { physical() && isContextCurrent() }
                } finally { activationInProgress=false }
                requirePhysical()
                if (cancel) cancelConfirmed=reply.contentEquals(byteArrayOf(0xEE.toByte(),0))
                if (normal) normalConfirmed=reply.contentEquals(byteArrayOf(0x60))
                return reply
            }
        }
        return com.camarodiag.gen5.control.GmlanDeviceControl.executeWithFreshAdmission(
            action,admission,transport,refreshAdmission={
                requireConsent()
                val client=checkNotNull(readClient)
                val identity=GmlanReadOnlyIdentity.readStable(client,action.expectedVin,::requireConsent)
                if (identity.osid!=action.expectedControllerOs) null
                else refreshAdmission(client)?.takeIf { physical() && isContextCurrent() }
            },observedPhysicalEffect={
                if (!physical() || !isContextCurrent()) null
                else observeEffect(checkNotNull(readClient))
            })
    }

    /**
     * Targeted physical ECM write for a reviewed OEM default-session contract.
     * No production contract is installed: the seven HPT editor numbers and
     * BIN offsets are not write IDs. Other session/security contracts require
     * their own reviewed implementation. Never enter the raw console UI.
     */
    suspend fun executeQualifiedFlexFuelParameter(
        definition: FlexFuelObdParameterTransaction.Definition,
        reviewedOriginal: ByteArray,
        requested: ByteArray,
        approval: EcuWriteConsentFlow.Approval,
        isOwnerAndStationaryContextCurrent: () -> Boolean
    ): FlexFuelObdParameterTransaction.Result {
        fun refused() = FlexFuelObdParameterTransaction.Result(
            FlexFuelObdParameterTransaction.Outcome.REFUSED
        )
        val route = definition.physicalRoute ?: return refused()
        if (!approval.claimForOperation()) return refused()
        val epoch = transportSessionEpoch.capture()
        val bridge = j2534BridgeTransport.takeIf { isJ2534BridgeConnected() }
        val originalKind=activeTransport
        fun physical() = transportSessionEpoch.isCurrent(epoch) && !isDemoMode && !isSimulationActive &&
            activeTransport==originalKind && if (bridge!=null) {
                isJ2534BridgeConnected() && j2534BridgeTransport===bridge &&
                    j2534BridgeRequestCanId==0x7E0 && j2534BridgeResponseCanId==0x7E8 &&
                    j2534BridgeProtocolNumber==33
            } else {
                StnUdsSessionAdmission.allowsRead(activeAdapterCapabilities,isObdCommandChannelAvailable) &&
                    StnUdsSessionAdmission.allowsReadCandidate(activeAdapterCapabilities,isObdCommandChannelAvailable,33)
            }
        fun requirePhysical() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(physical()) { "Qualified ECM transport changed" }
        }
        fun requireConsent() {
            requirePhysical()
            EcuWriteConsentFlow.requireCurrentForTransmit(approval,isOwnerAndStationaryContextCurrent)
        }
        if (!physical() || !isOwnerAndStationaryContextCurrent()) return refused()
        val expectedBytes=reviewedOriginal.copyOf()
        val targetBytes=requested.copyOf()
        try {
            return commandSessionMutex.withLock {
                requirePhysical()
                val originalProfile=standardElmProfile
                var writeAttempted=false
                var writeInProgress=false
                var verifiedReadback=false
                val stn=if(bridge==null) StnUdsPayloadTransport(0x7E0,0x7E8,33) { command,timeout ->
                    requirePhysical()
                    if(writeInProgress && command.startsWith("STPX ",true)) requireConsent()
                    sendAtCommandInternal(command,timeout,expectedEpoch=epoch,preserveLines=true)
                } else null
                fun allowedRead(payload:ByteArray):Boolean =
                    isGmlanIdentityRead(payload) || (payload.size==3 && payload[0]==0x22.toByte() &&
                        (((payload[1].toInt() and 255) shl 8) or (payload[2].toInt() and 255)) in
                            (route.identityReadDids + definition.readDid))
                suspend fun read(payload:ByteArray,timeout:Long):ByteArray {
                    requirePhysical()
                    require(allowedRead(payload))
                    val reply=bridge?.exchange(payload,timeout) ?: checkNotNull(stn).exchange(payload,timeout)
                    requirePhysical()
                    return reply
                }
                val readTransport=object:UdsPayloadTransport {
                    override suspend fun exchange(payload:ByteArray,timeoutMs:Long)=read(payload,timeoutMs)
                    override suspend fun sendOnly(payload:ByteArray,timeoutMs:Long)=
                        error("Read-only identity cannot send unacknowledged services")
                }
                val readClient=UdsClient(readTransport,UdsAccessPolicy.readOnly(route.identityReadDids),5000L)
                suspend fun acquireIdentity():UdsEcuIdentity? {
                    requirePhysical()
                    val expected=definition.identity
                    val gm=GmlanReadOnlyIdentity.readStable(readClient,checkNotNull(expected.vin),::requirePhysical)
                    if (gm.osid.toString()!=expected.operatingSystemId) return null
                    val observed=route.readIdentity(readClient)
                    requirePhysical()
                    return observed?.takeIf { it.vin==gm.vin && it.operatingSystemId==gm.osid.toString() }
                }
                try {
                    val identity=acquireIdentity() ?: return@withLock refused()
                    if(identity!=definition.identity) return@withLock refused()
                    val policy=UdsAccessPolicy.verified(
                        vehicleVin=checkNotNull(identity.vin),identity=identity,
                        expectedVin=checkNotNull(definition.identity.vin),
                        expectedCalId=checkNotNull(definition.identity.calibrationId),
                        expectedCvn=checkNotNull(definition.identity.calibrationVerificationNumber),
                        expectedControllerFamily=checkNotNull(definition.identity.controllerFamily),
                        expectedHardwarePartNumber=checkNotNull(definition.identity.hardwarePartNumber),
                        expectedOperatingSystemId=checkNotNull(definition.identity.operatingSystemId),
                        readDids=setOf(definition.readDid),
                        writeDids=if(definition.service==FlexFuelObdParameterTransaction.WriteService.UDS_TWO_BYTES)
                            setOf(definition.writeDid) else emptySet(),
                        allowedSessions=setOf(1),routineControlPermissions=emptyMap(),
                        readableMemoryRegions=emptyList(),writableMemoryRegions=emptyList(),
                        maxTransferBytes=0,requireSecurityAccess=false,evidenceReference=definition.evidenceReference,
                        gmlanWriteLengths=if(definition.service==FlexFuelObdParameterTransaction.WriteService.GMLAN_ONE_BYTE)
                            mapOf(definition.writeDid to definition.byteCount) else emptyMap())
                    // The UI's current-context callback cannot establish physical
                    // motion by itself. Read the selected ECM immediately before
                    // transmission, after the backup and identity checks.
                    suspend fun requireFreshStopped() {
                        requirePhysical()
                        if (bridge != null) {
                            val supported = bridge.discoverStandardObdPids(::requirePhysical)
                            requirePhysical()
                            check(0x0C in supported && 0x0D in supported) {
                                "Physical RPM and speed PIDs are not advertised"
                            }
                            val speed = bridge.readStandardObdPid(0x0D, ::requirePhysical)
                            requirePhysical()
                            val rpm = bridge.readStandardObdPid(0x0C, ::requirePhysical)
                            requirePhysical()
                            check(ObdStationaryEvidence.provesZero(0x0D, speed) &&
                                ObdStationaryEvidence.provesZero(0x0C, rpm)) {
                                "Physical stopped state not confirmed"
                            }
                        } else {
                            val physicalTransport = checkNotNull(stn)
                            requirePhysical()
                            val support = physicalTransport.exchange(byteArrayOf(1, 0), 1800L)
                            requirePhysical()
                            check(ObdStationaryEvidence.supportsStoppedRead(support)) {
                                "Physical RPM and speed PIDs are not advertised"
                            }
                            requirePhysical()
                            val speed = physicalTransport.exchange(byteArrayOf(1, 0x0D), 1800L)
                            requirePhysical()
                            val rpm = physicalTransport.exchange(byteArrayOf(1, 0x0C), 1800L)
                            requirePhysical()
                            check(ObdStationaryEvidence.provesStoppedPayload(0x0D, speed) &&
                                ObdStationaryEvidence.provesStoppedPayload(0x0C, rpm)) {
                                "Physical stopped state not confirmed"
                            }
                        }
                    }
                    val parameterTransport=object:UdsPayloadTransport {
                        override suspend fun exchange(payload:ByteArray,timeoutMs:Long):ByteArray {
                            if(allowedRead(payload))return read(payload,timeoutMs)
                            requireConsent()
                            check(!writeAttempted && definition.matchesWritePdu(payload,targetBytes)) {
                                "Out-of-scope targeted write"
                            }
                            requireFreshStopped()
                            requireConsent()
                            writeAttempted=true
                            writeInProgress=true
                            val reply=try {
                                if(bridge!=null)bridge.exchangeOperatorUds(payload,timeoutMs,approval,::requireConsent)
                                else checkNotNull(stn).exchangeOperator(
                                    payload, timeoutMs, approval
                                ) { physical() && isOwnerAndStationaryContextCurrent() }
                            } finally { writeInProgress=false }
                            requirePhysical()
                            return reply
                        }
                        override suspend fun sendOnly(payload:ByteArray,timeoutMs:Long)=
                            error("Targeted parameter writes require a correlated response")
                    }
                    val parameterClient=UdsClient(parameterTransport,policy,5000L)
                    val session=object:FlexFuelObdParameterTransaction.PhysicalSession {
                        override val client=parameterClient
                        private var entered=false
                        override suspend fun <T> exclusive(block:suspend ()->T):T {
                            check(!entered)
                            requirePhysical()
                            entered=true
                            return try { block() } finally { entered=false }
                        }
                        override fun samePhysicalConnection()=entered && physical()
                        override fun authorizedOwnerAndStationary()=physical() && isOwnerAndStationaryContextCurrent()
                        override suspend fun readIdentity():UdsEcuIdentity? {
                            check(entered)
                            return acquireIdentity()
                        }
                        override suspend fun persistOriginal(definition:FlexFuelObdParameterTransaction.Definition,
                            bytes:ByteArray):Boolean {
                            check(entered)
                            requirePhysical()
                            return withContext(Dispatchers.IO) {
                                FlexFuelParameterPrivateBackup.persist(
                                    java.io.File(bluetoothContext.noBackupFilesDir,"flexfuel-originals"),definition,bytes)
                            }
                        }
                    }
                    val result=FlexFuelObdParameterTransaction.execute(
                        definition,expectedBytes,targetBytes,approval,session)
                    verifiedReadback=result.parameterReadbackVerified
                    result
                } finally {
                    withContext(NonCancellable) {
                        if(transportSessionEpoch.isCurrent(epoch)){
                            if(writeAttempted && !verifiedReadback) disconnectIfCurrent(epoch)
                            else if(stn!=null){
                                val restore=StnUdsAdapterRestoration.restore(originalProfile.protocol){command->
                                    sendAtCommandInternal(command,1500L,expectedEpoch=epoch)
                                }
                                var restored=restore.succeeded
                                if(restored && originalProfile.protocol in 6..9){
                                    val observed=runCatching {
                                        sendAtCommandInternal("ATDPN",1500L,expectedEpoch=epoch)
                                    }.getOrNull()
                                    restored=observed!=null &&
                                        CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol,observed)
                                }
                                if(!restored)failUnrestorableSession(epoch)
                            }
                        }
                    }
                }
            }
        } finally {
            expectedBytes.fill(0);targetBytes.fill(0)
        }
    }

    /** Separate opt-in read qualification: never called by normal identity
     * discovery. Only the already selected physical ECM route may be used. */
    suspend fun readSelectedFlexFuelVatCandidates(
        expectedVin: String,
        requireCurrent: () -> Unit,
        onProgress: (GmlanFlexFuelCandidateRead.Report) -> Unit = {}
    ): GmlanFlexFuelCandidateRead.Report =
        readSelectedFlexFuelVatCandidates(expectedVin, requireCurrent, null, null, onProgress)

    suspend fun readSelectedFlexFuelVatCandidates(
        expectedVin: String,
        requireCurrent: () -> Unit,
        connectionGeneration: Long?,
        acquisitionGeneration: Long?,
        onProgress: (GmlanFlexFuelCandidateRead.Report) -> Unit
    ): GmlanFlexFuelCandidateRead.Report {
        val epoch = transportSessionEpoch.capture()
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            requireCurrent()
            check(!isDemoMode && !isSimulationActive)
            check(33 in availableUdsReadProfiles(0x7E0,0x7E8))
        }
        guard()
        // Snapshot the selected physical connector after the admission guard.
        // The same transport epoch is checked before, during and after the read,
        // so a reconnect cannot relabel evidence from a replacement adapter.
        var acquisitionStartedAtEpochMillis: Long? = null
        val selectedTransportKind = currentTransportKind
        val selectedAdapterKind = when {
            selectedTransportKind == "J2534_BRIDGE" -> "J2534_BRIDGE"
            StnUdsSessionAdmission.allowsReadCandidate(
                activeAdapterCapabilities, isObdCommandChannelAvailable, 33
            ) -> "STN"
            isElmUdsReadCandidate && 33 in availableUdsReadProfiles(0x7E0, 0x7E8) -> "ELM_COMPATIBLE"
            else -> "UNKNOWN"
        }
        val selectedAdapterHardwareId = activeAdapterCapabilities?.hardwareId
            ?.takeIf { it.isNotBlank() }
        // The global acquisition budget also includes time waiting for the
        // shared diagnostic mutex. A timeout before admission must not tear
        // down a transport currently owned by another operation.
        var sessionEntered = false
        return try {
            withTimeout(90_000L) {
                fun bindPhysicalRoute(report:GmlanFlexFuelCandidateRead.Report) = report.copy(
                    requestCanId=0x7E0,responseCanId=0x7E8,protocolNumber=33,
                    adapterKind=selectedAdapterKind,
                    adapterHardwareId=selectedAdapterHardwareId,
                    transportKind=selectedTransportKind,
                    transportSessionEpoch=epoch,
                    acquisitionStartedAtEpochMillis=checkNotNull(acquisitionStartedAtEpochMillis),
                    connectionGeneration=connectionGeneration,
                    acquisitionGeneration=acquisitionGeneration)
                val report = withSelectedUdsReadSessionAtEpoch(epoch, 0x7E0,0x7E8,33,
                    timeoutMs=5_000L,readDids=GmlanFlexFuelCandidateRead.readDids) { client ->
                    sessionEntered = true
                    acquisitionStartedAtEpochMillis = System.currentTimeMillis()
                    val observed = try {
                        bindPhysicalRoute(GmlanFlexFuelCandidateRead.acquire(
                            client,expectedVin,::guard) { progress ->
                            // Publish each bounded snapshot immediately so cancellation
                            // and timeout retain the latest real partial evidence.
                            onProgress(bindPhysicalRoute(progress))
                        })
                    } catch (budget: J2534ObservationBudgetExhaustedException) {
                        // The deadline expired before the next request was sent:
                        // no late PDU can contaminate the shared transport.
                        throw budget
                    } catch (timeout: DiagnosticObservationTimeoutException) {
                        // This typed timeout is returned only with a complete,
                        // non-terminal bridge envelope. The JSON-lines stream is
                        // synchronized even when the timeout occurs during the
                        // initial VIN/OSID pass, before acquire() can build a report.
                        // Preserve the live bridge; the caller records an interrupted
                        // attempt without treating it as a physical link loss.
                        throw timeout
                    } catch (e: Exception) {
                        // An admitted request may still produce a late PDU.
                        disconnectIfCurrent(epoch)
                        throw e
                    }
                    if (observed.stoppedOnUnresolvedResponse &&
                        !observed.transportSynchronizedAfterObservationTimeout) {
                        // Retire unresolved sessions where a late PDU may still contaminate
                        // the next exchange. A complete non-terminal timeout envelope is
                        // explicitly synchronized and must remain connected.
                        disconnectIfCurrent(epoch)
                        throw FlexFuelCandidateReadIncompleteException(observed)
                    }
                    observed
                }
                guard()
                // Retire the channel after a changed C0 while retaining the partial report.
                if (report.bootPartChanged) disconnectIfCurrent(epoch)
                report
            }
        } catch (timeout: TimeoutCancellationException) {
            // Distinguish this operation's global budget from parent cancellation.
            currentCoroutineContext().ensureActive()
            // Only this operation's admitted session can have an outstanding
            // PDU. A queued timeout leaves the current owner's transport alone.
            if (sessionEntered) disconnectIfCurrent(epoch)
            throw timeout
        }
    }

    private suspend fun <T> withElmUdsReadSession(
        epoch: Long,
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int,
        timeoutMs: Long,
        readDids: Set<Int>,
        block: suspend (UdsClient) -> T
    ): T = commandSessionMutex.withLock {
        transportSessionEpoch.requireQueuedCurrent(epoch)
        check(isElmUdsReadCandidate && protocolNumber in
            availableUdsReadProfiles(requestCanId, responseCanId))
        val originalProfile = standardElmProfile
        val transport = ElmUdsPayloadTransport(requestCanId, responseCanId, protocolNumber) { command, timeout ->
            sendAtCommandInternal(command, timeout, expectedEpoch = epoch, preserveLines = true)
        }
        val result = try {
            block(UdsClient(transport, UdsAccessPolicy.readOnly(readDids), timeoutMs))
        } catch (incomplete: FlexFuelCandidateReadIncompleteException) {
            // The read path deliberately retired this epoch while holding the
            // session lock. Preserve its typed partial report instead of
            // replacing it with the generic stale-epoch failure below.
            throw incomplete
        } catch (uncorrelated: ObdUdsResponseUncorrelatedException) {
            // Do not run ELM restoration commands over a malformed or unrelated PDU.
            disconnectIfCurrent(epoch)
            throw uncorrelated
        } catch (correlation: UdsResponseCorrelationException) {
            disconnectIfCurrent(epoch)
            throw ObdTransportDisconnectedException(
                "The ELM UDS response did not match the outstanding request.", correlation
            )
        } catch (pending: ObdUdsResponsePendingException) {
            // A terminal NRC 0x78 was observed but no final PDU was correlated.
            // Retire this exact transport before finally can send restoration AT commands.
            disconnectIfCurrent(epoch)
            throw pending
        } catch (cancelled: CancellationException) {
            // A cancelled UDS request may still have an ECU response buffered
            // by the ELM adapter. Do not send restoration commands into that
            // uncertain stream: retire this exact connection epoch first.
            // The finally block will skip restoration for the stale epoch.
            disconnectIfCurrent(epoch)
            throw cancelled
        } finally {
            withContext(NonCancellable) {
                if (transportSessionEpoch.isCurrent(epoch)) {
                    var restored = true
                    for (command in ElmUdsPayloadTransport.restoreCommandsFor(originalProfile.protocol)) {
                        val response = runCatching {
                            sendAtCommandInternal(command, 1_500L, expectedEpoch = epoch)
                        }.getOrNull()
                        if (response == null || !CanConsoleAdapterRestorationPolicy.accepted(response))
                            restored = false
                    }
                    if (restored && originalProfile.protocol in 6..9) {
                        val observed=runCatching {
                            sendAtCommandInternal("ATDPN",1_500L,expectedEpoch=epoch)
                        }.getOrNull()
                        restored=observed!=null &&
                            CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol,observed)
                    }
                    if (!restored) failUnrestorableSession(epoch)
                }
            }
        }
        transportSessionEpoch.requireCurrent(epoch)
        result
    }

    suspend fun <T> withJ2534BridgeUdsSession(
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int,
        timeoutMs: Long = 5000L,
        readDids: Set<Int> = emptySet(),
        block: suspend (UdsClient) -> T
    ): T = withJ2534BridgeUdsSessionAtEpoch(transportSessionEpoch.capture(),
        requestCanId, responseCanId, protocolNumber, timeoutMs, readDids, block)

    private suspend fun <T> withJ2534BridgeUdsSessionAtEpoch(
        epoch: Long, requestCanId: Int, responseCanId: Int, protocolNumber: Int,
        timeoutMs: Long, readDids: Set<Int>, block: suspend (UdsClient) -> T
    ): T {
        transportSessionEpoch.requireCurrent(epoch)
        check(isJ2534BridgeConnected()) { "A real connected J2534 bridge is required." }
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534BridgeConnected()) { "J2534 bridge disconnected while waiting for UDS." }
            val client = createJ2534BridgeUdsClient(
                requestCanId, responseCanId, protocolNumber,
                UdsAccessPolicy.readOnly(readDids), timeoutMs
            )
            val result = try {
                block(client)
            } catch (incomplete: FlexFuelCandidateReadIncompleteException) {
                // A bounded E39 read can retire this bridge epoch from inside
                // the reserved session and still return its partial evidence.
                throw incomplete
            } catch (correlation: UdsResponseCorrelationException) {
                // The bridge may remain open, but this PDU cannot be reused by the next request.
                disconnectIfCurrent(epoch)
                throw ObdTransportDisconnectedException(
                    "The J2534 UDS response did not match the outstanding request.", correlation
                )
            } catch (cancelled: CancellationException) {
                // A cancelled read may leave a response pending on the TLS
                // JSON-lines stream. Retire this exact bridge epoch before
                // releasing the command reservation, so a late PDU cannot be
                // mistaken for the next command's response. Cancellation
                // while waiting for commandSessionMutex never reaches here.
                disconnectIfCurrent(epoch)
                throw cancelled
            } catch (error: Exception) {
                // J2534BridgeTransport closes its socket when TLS/JSON framing,
                // the bridge session, or a socket read deadline fails. A plain
                // SocketTimeoutException is intentionally not a global link-loss
                // signal because ELM prompt timeouts can leave that adapter live;
                // once J2534 has closed its socket, however, the UI must be told
                // that the physical bridge is gone.
                val failure = synchronized(adapterLifecycleLock) {
                    when {
                        !transportSessionEpoch.isCurrent(epoch) ->
                            ObdSupersededSessionException(error)
                        isJ2534BridgeConnected() -> error
                        else -> {
                            // Check the epoch and retire under the same lifecycle
                            // lock so a stale read can never close a replacement.
                            disconnect()
                            if (error is ObdTransportDisconnectedException) error
                            else ObdTransportDisconnectedException(
                                "The J2534 bridge transport was retired during the UDS exchange.", error
                            )
                        }
                    }
                }
                throw failure
            }
            transportSessionEpoch.requireCurrent(epoch)
            result
        }
    }

    /**
     * Physically acquire and archive a documented ECU memory region via the
     * connected Windows J2534 adapter. The Windows bridge independently
     * enforces its VIN-bound address allowlist; this API cannot flash an ECU.
     */
    suspend fun captureAndExportJ2534Memory(
        request: J2534LiveMemoryBackup.Request,
        output: OutputStream,
        progress: (J2534LiveMemoryBackup.CaptureProgress) -> Unit = {}
    ): J2534LiveMemoryBackup.CaptureResult {
        val epoch = transportSessionEpoch.capture()
        check(isJ2534MemoryReadAvailable()) {
            "Connect a real Windows J2534 bridge with an approved VIN-bound memory read profile."
        }
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            val bridge = j2534BridgeTransport
                ?: error("The J2534 bridge was disconnected.")
            check(isJ2534BridgeConnected() && bridge.isScopedMemoryReadEnabled) {
                "The J2534 bridge has no approved physical ECU memory read scope."
            }
            // Never allow the UI to relabel a Windows-approved address span,
            // session or region when exporting the physical acquisition.
            bridge.requireApprovedMemoryReadScope(request)
            // GM GMLAN OSID is optional: other ECUs may support scoped 0x23
            // memory reads but not legacy 0x1A identity. Never infer an OSID
            // from the VIN, adapter name, model year or an imported calibration.
            val identityBefore = try {
                bridge.readGmlanIdentification()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (unavailable: GmlanIdentityUnavailableException) {
                // A genuinely unsupported legacy identity is optional, but
                // malformed, denied or mismatched evidence is never optional.
                transportSessionEpoch.requireQueuedCurrent(epoch)
                check(bridge.isConnected && bridge.isScopedMemoryReadEnabled) {
                    "Physical J2534 bridge disconnected during GM identity discovery."
                }
                null
            }
            if (identityBefore != null) {
                require(identityBefore.vin == request.expectedVin) {
                    "Physical GM identity VIN differs from the memory-read scope."
                }
            }
            val result = try {
                J2534LiveMemoryBackup.capture(bridge, request, progress)
            } finally {
                // A reconnect can use the same VIN with a different adapter.
                transportSessionEpoch.requireQueuedCurrent(epoch)
            }
            val firmwareEvidence = identityBefore?.let { before ->
                // A second physical identity read is mandatory if the first
                // succeeded. Any OSID, VIN or responder change fails closed.
                val after = bridge.readGmlanIdentification()
                J2534LiveMemoryBackup.verifiedStableFirmware(
                    before, after, request.expectedVin
                )
            }
            // Bind the physical acquisition to the selected CAN channel and
            // approved read session. The ZIP may be opened on another device,
            // so these observations must travel with the bytes and VIN.
            val channel = EcuBackupManifest.Channel(
                requestCanId = checkNotNull(j2534BridgeRequestCanId),
                responseCanId = checkNotNull(j2534BridgeResponseCanId),
                protocolNumber = checkNotNull(j2534BridgeProtocolNumber),
                diagnosticSession = request.diagnosticSession
            )
            transportSessionEpoch.requireQueuedCurrent(epoch)
            val bound = result.copy(
                manifest = result.manifest.copy(
                    channel = channel,
                    firmwareEvidence = firmwareEvidence
                )
            )
            check(EcuBackupIntegrity.verify(
                bound.manifest, listOf(bound.capture), emptySet()
            ).consistent) {
                "Physical ECU backup evidence became inconsistent before export."
            }
            bound.export(output)
            transportSessionEpoch.requireQueuedCurrent(epoch)
            bound
        }
    }

    /** Explicit low-level ECU UDS over a paired Windows J2534 adapter.
     *  The operator selects CAN addressing and payload; no extra CamaroDiag
     *  key, license or invented service-level write filter is inserted here.
     *  App feature entitlements remain enforced by its presentation layer.
     */
    suspend fun exchangeJ2534OperatorUds(
        payload: ByteArray,
        approval: EcuWriteConsentFlow.Approval,
        timeoutMs: Long = 3000L,
        isOperatorContextCurrent: () -> Boolean
    ): ByteArray {
        val epoch = transportSessionEpoch.capture()
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534BridgeConnected()) { "Connect a physical Windows J2534 bridge." }
            val reply = checkNotNull(j2534BridgeTransport).exchangeOperatorUds(
                payload, timeoutMs, approval
            ) {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                EcuWriteConsentFlow.requireCurrentForTransmit(approval, isOperatorContextCurrent)
            }
            transportSessionEpoch.requireCurrent(epoch)
            reply
        }
    }

    suspend fun sendJ2534OperatorUdsOnly(
        payload: ByteArray,
        approval: EcuWriteConsentFlow.Approval,
        isOperatorContextCurrent: () -> Boolean
    ) {
        val epoch = transportSessionEpoch.capture()
        check(approval.claimForOperation()) { "A fresh confirmation is required for each ECU mutation." }
        commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            check(isJ2534BridgeConnected()) { "Connect a physical Windows J2534 bridge." }
            checkNotNull(j2534BridgeTransport).sendOperatorUdsOnly(payload, approval) {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                EcuWriteConsentFlow.requireCurrentForTransmit(approval, isOperatorContextCurrent)
            }
            transportSessionEpoch.requireCurrent(epoch)
        }
    }

    suspend fun readCalibrationIdentification(requireCurrent: () -> Unit = {}): ObdEcuIdentification {
        requireCurrent()
        if (!isJ2534BridgeConnected()) return withScopedObdCommandSession(requireCurrent) { it.readEcuIdentification() }
        val epoch = transportSessionEpoch.capture()
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            requireCurrent()
            val bridge = checkNotNull(j2534BridgeTransport)
            val identity = bridge.readCalibrationIdentification {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                requireCurrent()
            }
            transportSessionEpoch.requireQueuedCurrent(epoch)
            requireCurrent()
            identity
        }
    }

    /** LFX identity baseline: keep the generic observation even if VIN
     * corroboration is incomplete, but admit no reference fingerprint.
     * All three reads share one exclusive, epoch-guarded transport session. */
    suspend fun readLfx2012CalibrationIdentity(expectedVin: String,
        requireCurrent: () -> Unit): Lfx2012IdentityComparison.Acquisition {
        require(Lfx2012FuelReadOnly.isTargetProfile(2012, "LFX", expectedVin))
        check(isPhysicalFuelSurveyAvailable())
        val epoch = transportSessionEpoch.capture()
        fun guard() {
            transportSessionEpoch.requireQueuedCurrent(epoch)
            requireCurrent()
        }
        fun result(identity: ObdEcuIdentification, source: Lfx2012IdentityComparison.Source,
            beforeVin: String?, beforeResponder: String?, afterVin: String?, afterResponder: String?):
            Lfx2012IdentityComparison.Acquisition {
            guard()
            val candidate = Lfx2012IdentityComparison.capture(identity, expectedVin, source,
                isDemoMode || isSimulationActive, System.currentTimeMillis())
            return Lfx2012IdentityComparison.Acquisition(identity,
                Lfx2012IdentityComparison.confirmStableCapture(candidate,
                    beforeVin, beforeResponder, afterVin, afterResponder))
        }
        if (activeTransport == "J2534_BRIDGE") {
            return commandSessionMutex.withLock {
                guard()
                check(isPhysicalFuelSurveyAvailable() && isJ2534BridgeConnected())
                val bridge = checkNotNull(j2534BridgeTransport)
                val responseId = checkNotNull(j2534BridgeResponseCanId)
                val protocol = checkNotNull(j2534BridgeProtocolNumber)
                val responder = responseId.toString(16).uppercase(java.util.Locale.ROOT)
                    .padStart(if (protocol in setOf(34, 36)) 8 else 3, '0')
                val before = bridge.readStandardObdVin(::guard)
                guard()
                val identity = bridge.readCalibrationIdentification(::guard)
                guard()
                val after = bridge.readStandardObdVin(::guard)
                result(identity, Lfx2012IdentityComparison.Source.J2534,
                    before, responder, after, responder)
            }
        }
        return withScopedObdCommandSession(::guard) { engine ->
            guard()
            val before = engine.readPrimaryFuelIdentity(::guard)
            guard()
            val identity = engine.readEcuIdentification()
            guard()
            val after = engine.readPrimaryFuelIdentity(::guard)
            result(identity, Lfx2012IdentityComparison.Source.ELM,
                before?.vin, before?.responder, after?.vin, after?.responder)
        }
    }

    /** Read GM legacy VIN/OSID on the exact active physical J2534 channel. */
    suspend fun readGmlanIdentification(requireCurrent: () -> Unit = {}): GmlanIdentityEvidence {
        requireCurrent()
        val epoch = transportSessionEpoch.capture()
        check(isJ2534BridgeConnected())
        return commandSessionMutex.withLock {
            fun guard() {
                transportSessionEpoch.requireQueuedCurrent(epoch)
                requireCurrent()
                check(isJ2534BridgeConnected())
            }
            guard()
            val bridge = checkNotNull(j2534BridgeTransport)
            val identity = bridge.readGmlanIdentification(::guard)
            guard()
            identity
        }
    }

    fun isJ2534MemoryReadAvailable(): Boolean =
        isJ2534BridgeConnected() &&
            j2534BridgeTransport?.isScopedMemoryReadEnabled == true

    fun isJ2534BridgeConnected(): Boolean =
        activeTransport == "J2534_BRIDGE" &&
            !isDemoMode && !isSimulationActive &&
            j2534BridgeTransport?.isConnected == true

    /**
     * UDS transaction over a physically connected OBDLink STN adapter.
     * STPX's hardware identification (STI + STDI) is still checked by the transport.
     *
     * Keep the adapter configuration and all UDS requests under one exclusive
     * command session. This prevents telemetry, a CAN console or a queued OBD
     * command from changing STP/filters between ISO-TP request and response.
     * A target-specific UdsAccessPolicy enables exactly the ECU operations
     * the operator's profile describes. Do not impose a global read-only
     * command filter or an additional CamaroDiag key requirement.
     * Unconfigured callers retain a non-destructive default.
     */
    suspend fun <T> withStnUdsSession(
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int = 33,
        timeoutMs: Long = 3000L,
        readDids: Set<Int> = emptySet(),
        policy: UdsAccessPolicy? = null,
        block: suspend (UdsClient) -> T
    ): T = withStnUdsSessionAtEpoch(transportSessionEpoch.capture(),
        requestCanId, responseCanId, protocolNumber, timeoutMs, readDids, policy, block)

    private suspend fun <T> withStnUdsSessionAtEpoch(
        requestedEpoch: Long, requestCanId: Int, responseCanId: Int,
        protocolNumber: Int, timeoutMs: Long, readDids: Set<Int>,
        policy: UdsAccessPolicy?, block: suspend (UdsClient) -> T,
        readCandidate: Boolean = false
    ): T {
        transportSessionEpoch.requireCurrent(requestedEpoch)
        require(!readCandidate || policy == null)
        fun admitted() = if (readCandidate) StnUdsSessionAdmission.allowsReadCandidate(
            activeAdapterCapabilities, isObdCommandChannelAvailable, protocolNumber
        ) else StnUdsSessionAdmission.allowsRead(activeAdapterCapabilities, isObdCommandChannelAvailable)
        check(admitted()) { "A connected physical OBDLink STN adapter with verified CAN transmit is required." }
        return commandSessionMutex.withLock {
            transportSessionEpoch.requireQueuedCurrent(requestedEpoch)
            check(admitted()) { "The physical STN adapter disconnected while waiting for the UDS session." }
            val originalProfile = standardElmProfile
            val transport = StnUdsPayloadTransport(
                requestCanId = requestCanId,
                responseCanId = responseCanId,
                protocolNumber = protocolNumber
            ) { command, commandTimeout ->
                sendAtCommandInternal(command, commandTimeout, expectedEpoch = requestedEpoch, preserveLines = true)
            }
            val result = try {
                block(UdsClient(transport, policy ?: UdsAccessPolicy.readOnly(readDids), timeoutMs))
            } catch (incomplete: FlexFuelCandidateReadIncompleteException) {
                // Preserve the bounded E39 report after its deliberate
                // disconnect; do not overwrite it with an epoch mismatch.
                throw incomplete
            } catch (uncorrelated: ObdUdsResponseUncorrelatedException) {
                // Do not restore STN configuration over a malformed or unrelated PDU.
                disconnectIfCurrent(requestedEpoch)
                throw uncorrelated
            } catch (correlation: UdsResponseCorrelationException) {
                disconnectIfCurrent(requestedEpoch)
                throw ObdTransportDisconnectedException(
                    "The STN UDS response did not match the outstanding request.", correlation
                )
            } catch (pending: ObdUdsResponsePendingException) {
                // Do not restore STN configuration while a previous ECU PDU
                // may still arrive on the adapter's monitor stream.
                disconnectIfCurrent(requestedEpoch)
                throw pending
            } catch (cancelled: CancellationException) {
                // STN restoration must not race a late ECU PDU after an
                // in-flight UDS request is cancelled. Retire only the captured
                // connection; finally then skips restoration for this epoch.
                disconnectIfCurrent(requestedEpoch)
                throw cancelled
            } finally {
                // STPX changes the adapter's CAN filter, protocol and ISO-TP
                // segmentation settings. Always restore functional OBD mode
                // before releasing the mutex to telemetry or other diagnostics.
                // A replaced connection must NEVER be touched by old cleanup.
                withContext(NonCancellable) {
                    if (transportSessionEpoch.isCurrent(requestedEpoch)) {
                        val restore = StnUdsAdapterRestoration.restore(originalProfile.protocol) { command ->
                            sendAtCommandInternal(command, 1_500L, expectedEpoch = requestedEpoch)
                        }
                        var restored=restore.succeeded
                        if (restored && originalProfile.protocol in 6..9) {
                            val observed=runCatching {
                                sendAtCommandInternal("ATDPN",1_500L,expectedEpoch=requestedEpoch)
                            }.getOrNull()
                            restored=observed!=null &&
                                CanMonitorProtocolPolicy.verifiedElmProtocol(originalProfile.protocol,observed)
                        }
                        if (!restored) failUnrestorableSession(requestedEpoch)
                    }
                }
            }
            // A connection replaced during cleanup must not have its old
            // diagnostic bytes shown as a result of the successor session.
            transportSessionEpoch.requireCurrent(requestedEpoch)
            result
        }
    }

    /**
     * Legacy single-operation STN client; callers requiring more than one
     * exchange should use withStnUdsSession to prevent interleaved adapter setup.
     * Actual STDI validation still occurs before the first UDS command.
     */
    fun createStnUdsClient(
        requestCanId: Int,
        responseCanId: Int,
        protocolNumber: Int = 33,
        policy: UdsAccessPolicy = UdsAccessPolicy.readOnly(),
        timeoutMs: Long = 3000L
    ): UdsClient {
        check(StnUdsSessionAdmission.allowsRead(
            activeAdapterCapabilities, isObdCommandChannelAvailable
        )) { "A connected physical OBDLink STN adapter with verified CAN transmit is required." }
        val transport = StnUdsPayloadTransport(
            requestCanId = requestCanId,
            responseCanId = responseCanId,
            protocolNumber = protocolNumber
        ) { command, commandTimeout -> sendAtCommand(command, commandTimeout) }
        return UdsClient(transport, policy, timeoutMs)
    }

    /** Creates the standards-based read-only OBD-II engine over the currently connected ELM transport. */
    fun createObd2FeatureEngine(): Obd2FeatureEngine {
        check(isObdCommandChannelAvailable) {
            "No ELM/OBD-II command channel is available on the active transport."
        }
        return Obd2FeatureEngine(
            ObdCommandChannel { command, timeoutMs -> sendAtCommand(command, timeoutMs) }
        )
    }

    /** Creates a deterministic, clearly synthetic OBD-II channel for offline UI testing. */
    fun createSimulatedObd2FeatureEngine(): Obd2FeatureEngine =
        CamaroLfxObdSimulator.createEngine()

    fun disconnect() {
        synchronized(adapterLifecycleLock) {
            // Publish teardown before sockets are closed: in-flight commands must not
            // attach their remaining read/write steps to the next adapter session.
            transportSessionEpoch.invalidate()
            // Close every transport independently: one failing close must not leak the others.
            runCatching { usbTransport.close() }
            runCatching { wifiTransport.close() }
            runCatching { bleTransport.close() }
            runCatching { j2534BridgeTransport?.close() }
            j2534BridgeTransport = null
            j2534BridgeRequestCanId = null
            j2534BridgeResponseCanId = null
            j2534BridgeProtocolNumber = null
            j2534BridgeCan29Bit = null
            // Closing RFCOMM first interrupts pending native reads/writes.
            runCatching { socket?.close() }
            runCatching { inputStream?.close() }
            runCatching { outputStream?.close() }

            inputStream = null
            outputStream = null
            socket = null
            activeTransport = "BLUETOOTH"
            mode01SupportCache.invalidate()
            isDemoMode = true
            isSimulationActive = false
            activeAdapterCapabilities = null
            passiveMonitorRefused = false
            standardElmProfile = ElmObdSessionProfile.AUTO
        }
    }
}

/** Strip the adapter's echo only when it occupies the first nonempty line. */
internal fun normalizeElmReply(raw: String, command: String, preserveLines: Boolean = false): String {
    val lines = raw.trim().lineSequence().iterator()
    if (!lines.hasNext()) return ""
    val first = lines.next().trim()
    return buildList {
        if (!first.equals(command.trim(), ignoreCase = true)) add(first)
        for (line in lines) if (line.isNotBlank()) add(line.trim())
    }.joinToString(if (preserveLines) "\n" else " ")
}
