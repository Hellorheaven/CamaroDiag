package com.camarodiag.gen5.data.obd

import java.util.Locale

/**
 * The bridge returned a complete, explicitly non-terminal observation-timeout
 * envelope. The JSON-lines stream is synchronized and the J2534 session remains
 * open; callers may retain earlier observations and stop this acquisition.
 */
class DiagnosticObservationTimeoutException(message: String) :
    java.util.concurrent.TimeoutException(message)

/** Exact request shapes; no session change, broadcast, clearing or writes. */
fun isMileageContextRead(payload:ByteArray):Boolean {
    if(payload.size<2)return false
    val sid=payload[0].toInt() and 255
    val sub=payload[1].toInt() and 255
    return when(sid){
        0x1A -> payload.size==2&&sub==0x90
        0x12 -> (sub==1&&payload.size==2)||(sub==2&&payload.size==6)
        0x19 -> (sub==2&&payload.size==3&&payload[2]==0xFF.toByte())||
            (sub==3&&payload.size==2)||(sub in setOf(4,6)&&payload.size==6)
        else -> false
    }
}

/** Exact, read-only GM legacy identity requests; no history, memory or control DID. */
fun isGmlanIdentityRead(payload: ByteArray): Boolean =
    payload.size == 2 &&
        (payload[0].toInt() and 0xFF) == 0x1A &&
        (payload[1].toInt() and 0xFF) in setOf(0x90, 0xC1, 0xC9)

/**
 * Explicit UDS permissions. The default policy is read-only.
 *
 * For a documented write service, callers supply the actual ECU profile and
 * observed identity. No CamaroDiag signing authority or mandatory seed/key
 * is inserted when the ECU protocol does not require one. In the absence
 * of any verified write profile the default remains diagnostic read-only.
 */
@ConsistentCopyVisibility
data class UdsAccessPolicy internal constructor(
    val readDids: Set<Int>,
    val writeDids: Set<Int>,
    val allowedSessions: Set<Int>,
    val routineControlPermissions: Map<Int, Set<Int>>,
    val ioControlPermissions: Map<Int, Set<Int>>,
    val allowedSecurityLevels: Set<Int>,
    val allowedCommunicationControls: Set<Pair<Int, Int>>,
    val allowedDtcSettingTypes: Set<Int>,
    val allowedDtcGroups: Set<Int>,
    val allowedEcuResetTypes: Set<Int>,
    val readableMemoryRegions: List<UdsMemoryRegion>,
    val writableMemoryRegions: List<UdsMemoryRegion>,
    val maxTransferBytes: Int,
    val requireSecurityAccess: Boolean,
    val evidenceReference: String,
    // Legacy GM 0x3B uses an independent one-byte identifier and exact length.
    val gmlanWriteLengths: Map<Int, Int> = emptyMap()
) {
    companion object {
        // All published policy collections must be immutable, even when the
        // caller retains a mutable source set/map or casts a returned Set.
        // Authorization is checked against these snapshots, never live UI data.
        private fun <T> frozenSet(items: Collection<T>): Set<T> =
            java.util.Collections.unmodifiableSet(LinkedHashSet(items))

        private fun <T> frozenList(items: Collection<T>): List<T> =
            java.util.Collections.unmodifiableList(ArrayList(items))

        private fun <K, V> frozenMapOfSets(items: Map<K, Set<V>>): Map<K, Set<V>> =
            java.util.Collections.unmodifiableMap(
                items.mapValues { (_, allowed) -> frozenSet(allowed) }
            )

        private fun validEcuIdentifier(value: String?): Boolean {
            // Hardware identification comes from printable ECU bytes, not
            // Unicode lookalikes or line-control characters in a profile.
            if (value == null || value.any { it.code !in 0x20..0x7E }) return false
            val normalized = value.trim().uppercase(Locale.ROOT)
            if (normalized.isBlank() || normalized in setOf(
                    "UNKNOWN", "NONE", "N/A", "NULL", "PENDING", "TBD",
                    "NO DATA", "NO RESPONSE", "INVALID", "ERROR", "TEST",
                    "SIMULATED", "NOT SUPPORTED"
                )) return false
            val compact = normalized.removePrefix("0X").filter(Char::isLetterOrDigit)
            return compact.isNotEmpty() && !compact.all { it == '0' } &&
                !compact.all { it == 'F' }
        }

        fun readOnly(readDids: Set<Int> = emptySet()) = UdsAccessPolicy(
            readDids = frozenSet(readDids),
            writeDids = emptySet(),
            allowedSessions = setOf(0x01),
            routineControlPermissions = emptyMap(),
            ioControlPermissions = emptyMap(),
            allowedSecurityLevels = emptySet(),
            allowedCommunicationControls = emptySet(),
            allowedDtcSettingTypes = emptySet(),
            allowedDtcGroups = emptySet(),
            allowedEcuResetTypes = emptySet(),
            readableMemoryRegions = emptyList(),
            writableMemoryRegions = emptyList(),
            maxTransferBytes = 0,
            requireSecurityAccess = true,
            evidenceReference = "Built-in read-only policy"
        )

        fun verified(
            vehicleVin: String,
            identity: UdsEcuIdentity,
            expectedVin: String,
            expectedCalId: String,
            expectedCvn: String,
            expectedControllerFamily: String,
            expectedHardwarePartNumber: String,
            expectedOperatingSystemId: String,
            readDids: Set<Int>,
            writeDids: Set<Int>,
            allowedSessions: Set<Int>,
            routineControlPermissions: Map<Int, Set<Int>>,
            ioControlPermissions: Map<Int, Set<Int>> = emptyMap(),
            allowedSecurityLevels: Set<Int> = emptySet(),
            allowedCommunicationControls: Set<Pair<Int, Int>> = emptySet(),
            allowedDtcSettingTypes: Set<Int> = emptySet(),
            allowedDtcGroups: Set<Int> = emptySet(),
            allowedEcuResetTypes: Set<Int> = emptySet(),
            readableMemoryRegions: List<UdsMemoryRegion>,
            writableMemoryRegions: List<UdsMemoryRegion>,
            maxTransferBytes: Int,
            requireSecurityAccess: Boolean,
            evidenceReference: String,
            gmlanWriteLengths: Map<Int, Int> = emptyMap()
        ): UdsAccessPolicy {
            require(vehicleVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
                vehicleVin.equals(expectedVin, true) &&
                identity.vin.equals(expectedVin, true)) { "VIN verification failed." }
            require(identity.calibrationId.equals(expectedCalId, true)) { "CAL ID verification failed." }
            require(identity.calibrationVerificationNumber.equals(expectedCvn, true)) { "CVN verification failed." }
            require(identity.controllerFamily.equals(expectedControllerFamily, true)) { "Controller family verification failed." }
            require(identity.hardwarePartNumber.equals(expectedHardwarePartNumber, true)) { "Hardware part number verification failed." }
            require(identity.operatingSystemId.equals(expectedOperatingSystemId, true)) { "Operating-system verification failed." }
            require(listOf(expectedCalId, expectedCvn, expectedControllerFamily,
                    expectedHardwarePartNumber, expectedOperatingSystemId,
                    identity.calibrationId, identity.calibrationVerificationNumber,
                    identity.controllerFamily, identity.hardwarePartNumber,
                    identity.operatingSystemId).all(::validEcuIdentifier)) {
                "Placeholder or invalid ECU identity cannot authorize programming."
            }
            // A free-text document reference is useful for diagnostics, but
            // it is not a manufacturer unlock mechanism or a condition of the
            // on-wire UDS protocol. Do not turn it into another authorization key.
            // Freeze *before* validating: source collections may be mutable and
            // must not be able to widen later, even via their nested map sets.
            val safeReadDids = frozenSet(readDids)
            val safeWriteDids = frozenSet(writeDids)
            val safeGmlanWriteLengths = java.util.Collections.unmodifiableMap(LinkedHashMap(gmlanWriteLengths))
            val safeSessions = frozenSet(allowedSessions)
            val safeRoutineControls = frozenMapOfSets(routineControlPermissions)
            val safeIoControls = frozenMapOfSets(ioControlPermissions)
            val safeSecurityLevels = frozenSet(allowedSecurityLevels)
            val safeCommunicationControls = frozenSet(allowedCommunicationControls)
            val safeDtcSettings = frozenSet(allowedDtcSettingTypes)
            val safeDtcGroups = frozenSet(allowedDtcGroups)
            val safeEcuResets = frozenSet(allowedEcuResetTypes)
            val safeReadableRegions = frozenList(readableMemoryRegions)
            val safeWritableRegions = frozenList(writableMemoryRegions)
            require(safeReadDids.all { it in 0..0xFFFF } &&
                safeWriteDids.all { it in 0..0xFFFF })
            require(safeGmlanWriteLengths.all { (did, size) -> did in 0..0xFF && size in 1..64 })
            require(safeSessions.isNotEmpty() && safeSessions.all { it in 1..0x7F })
            require(safeRoutineControls.all { (id, types) -> id in 0..0xFFFF && types.isNotEmpty() && types.all { it in 1..3 } })
            require(safeIoControls.all { (id, types) -> id in 0..0xFFFF && types.isNotEmpty() && types.all { it in 0..0xFF } })
            require(safeSecurityLevels.all { it in 1..0x7D && it % 2 == 1 })
            require(safeCommunicationControls.all { (type, communication) -> type in 0..3 && communication in 0..0xFF })
            require(safeDtcSettings.all { it in 1..2 })
            require(safeDtcGroups.all { it in 0..0xFFFFFF })
            require(safeEcuResets.all { it in 1..0x7F })
            require(maxTransferBytes >= 0)
            val mutatingCapabilitiesGranted = safeWriteDids.isNotEmpty() || safeGmlanWriteLengths.isNotEmpty() ||
                safeWritableRegions.isNotEmpty() || safeRoutineControls.isNotEmpty() ||
                safeIoControls.isNotEmpty() || safeCommunicationControls.isNotEmpty() ||
                safeDtcSettings.isNotEmpty() || safeDtcGroups.isNotEmpty() ||
                safeEcuResets.isNotEmpty()
            // OEM-dependent: only require a seed/key when this ECU's actual
            // protocol demands SecurityAccess. Do not manufacture a universal
            // CamaroDiag key requirement for every state-changing operation.
            require(!mutatingCapabilitiesGranted || !requireSecurityAccess ||
                safeSecurityLevels.isNotEmpty()) {
                "This ECU requires SecurityAccess, but no supported seed/key level is configured."
            }
            return UdsAccessPolicy(
                safeReadDids, safeWriteDids, safeSessions, safeRoutineControls, safeIoControls,
                safeSecurityLevels, safeCommunicationControls, safeDtcSettings,
                safeDtcGroups, safeEcuResets, safeReadableRegions, safeWritableRegions,
                maxTransferBytes, requireSecurityAccess, evidenceReference, safeGmlanWriteLengths
            )
        }
    }
}

data class UdsMemoryRegion(val startAddress: Long, val length: Long) {
    init {
        require(startAddress >= 0 && length > 0 && startAddress <= 0xFFFFFFFFL)
        require(length <= 0x1_0000_0000L - startAddress)
    }

    fun contains(address: Long, size: Long): Boolean =
        address >= startAddress && size > 0 && address <= startAddress + length - size
}

data class UdsDtcRecord(
    val dtc: Int,
    val status: Int,
    val raw: ByteArray
)

/**
 * ISO 14229-1 client over ISO 15765-2 / Classical CAN.
 * Read services are available by default. Any state-changing service requires an
 * explicit, identity-bound policy; no seed/key algorithm or GM address is guessed.
 */
class UdsClient private constructor(
    private val channel: UdsPayloadTransport,
    private val policy: UdsAccessPolicy,
    private val timeoutMs: Long,
    @Suppress("UNUSED_PARAMETER") marker: Boolean
) {
    constructor(
        transport: RawCanFrameTransport,
        requestCanId: Int,
        responseCanId: Int,
        extendedCanId: Boolean = false,
        policy: UdsAccessPolicy = UdsAccessPolicy.readOnly(),
        timeoutMs: Long = 3000L
    ) : this(IsoTpUdsPayloadTransport(transport, requestCanId, responseCanId, extendedCanId), policy, timeoutMs, true)

    constructor(
        payloadTransport: UdsPayloadTransport,
        policy: UdsAccessPolicy = UdsAccessPolicy.readOnly(),
        timeoutMs: Long = 3000L
    ) : this(payloadTransport, policy, timeoutMs, true)

    init {
        require(timeoutMs in 1..30_000L) { "UDS timeout must be between 1 and 30000 ms." }
    }

    internal val physicalRequestCanId: Int? get() = channel.physicalRequestCanId
    internal val maxRequestTimeoutMs: Long get() = timeoutMs
    internal val physicalResponseCanId: Int? get() = channel.physicalResponseCanId
    internal val physicalCanIdExtended: Boolean? get() = channel.physicalCanIdExtended

    private var activeSession = 0x01
    private val requestedSecuritySeeds = mutableSetOf<Int>()
    private var securityUnlocked = false
    private var downloadMaxBlockLength = 0
    private var transferSequence = 1
    private var downloadActive = false
    private var transferredBytes = 0
    private var expectedTransferBytes = 0L
    private var uploadActive = false

    suspend fun diagnosticSessionControl(session: Int): ByteArray {
        require(session in policy.allowedSessions) { "Diagnostic session is not allowed by the verified ECU profile." }
        val response = request(0x10, byteArrayOf(session.toByte()))
        // ISO 14229 positive session response: SID + echoed subfunction,
        // optionally followed by the complete four-byte P2/P2* timing tuple.
        // A partial timing tuple cannot authorize later security/write calls.
        if (response.size != 2 && response.size != 6) {
            throw UdsResponseCorrelationException(
                "ECU returned a truncated or overlong diagnostic session acknowledgement."
            )
        }
        if ((response[1].toInt() and 0xFF) != session) {
            throw UdsResponseCorrelationException("ECU did not echo the requested diagnostic session.")
        }
        activeSession = session
        securityUnlocked = false
        requestedSecuritySeeds.clear()
        return response.copyOfRange(2, response.size)
    }

    suspend fun testerPresent(suppressPositiveResponse: Boolean = false) {
        val subFunction = if (suppressPositiveResponse) 0x80 else 0x00
        if (suppressPositiveResponse) {
            channel.sendOnly(byteArrayOf(0x3E, subFunction.toByte()), timeoutMs)
        } else {
            val response = request(0x3E, byteArrayOf(subFunction.toByte()))
            if (response.size < 2 || (response[1].toInt() and 0x7F) != 0) {
                throw UdsResponseCorrelationException("ECU did not echo TesterPresent.")
            }
        }
    }

    /** Raw application reply for a bounded read-only DID exploration. Unlike
     * readDataByIdentifier this retains a correlated terminal negative reply.
     * Pending responses must be resolved by the selected transport; the caller
     * must stop the channel if it cannot continue waiting safely. */
    suspend fun observeDataByIdentifier(did:Int,attemptTimeoutMs:Long):ByteArray {
        require(did in 0..0xFFFF && did in policy.readDids) {
            "Exploration requires an explicit DID allowlist."
        }
        require(attemptTimeoutMs in 1..timeoutMs)
        val response=channel.observeRead(byteArrayOf(0x22,(did shr 8).toByte(),did.toByte()),attemptTimeoutMs)
        // The mileage engine owns application-level classification; retain
        // short malformed PDUs as evidence instead of converting them into
        // transport exceptions. The channel still owns ISO-TP framing.
        return boundedMileageReply(response)
    }

    internal val supportsE39CalibrationRead get() = channel.supportsE39CalibrationRead

    /** Only the identity-scoped FlexFuel qualification uses this legacy
     * request. It is not generic UDS ReadMemoryByAddressAndLength. */
    internal suspend fun observeE39CalibrationRead(field: E39CalibrationReadTrace.Field,
        expectedVin: String, attemptTimeoutMs: Long): ByteArray {
        require(activeSession==0x01 && supportsE39CalibrationRead && attemptTimeoutMs in 1..timeoutMs)
        require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        val request=E39CalibrationReadTrace.requestPayload(field)
        return boundedMileageReply(channel.observeE39CalibrationRead(request,expectedVin,attemptTimeoutMs))
    }

    internal val supportsE39BootPartRead get() = channel.supportsE39BootPartRead
    internal suspend fun observeE39BootPartRead(expectedVin:String,attemptTimeoutMs:Long):ByteArray {
        require(activeSession==0x01 && supportsE39BootPartRead && attemptTimeoutMs in 1..timeoutMs)
        require(expectedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        return boundedMileageReply(channel.observeE39BootPartRead(expectedVin,attemptTimeoutMs))
    }

    /** Strictly response-bearing identity and diagnostic-history reads. */
    suspend fun observeMileageContext(payload:ByteArray,attemptTimeoutMs:Long):ByteArray {
        val request=payload.copyOf()
        require(isMileageContextRead(request)&&attemptTimeoutMs in 1..timeoutMs)
        // Do not discard malformed application bytes before the history
        // engine can classify and record the actual response.
        return boundedMileageReply(channel.observeRead(request,attemptTimeoutMs))
    }

    // Preserve every byte within the classic ISO-TP application limit. A
    // bounded oversize marker remains invalid to the mileage classifier;
    // never turn a truncated oversize PDU into a valid positive response.
    private fun boundedMileageReply(response:ByteArray):ByteArray =
        response.copyOf(minOf(response.size,4096))

    /**
     * GM legacy diagnostic ReadDataByIdentifier (0x1A/0x5A) on the caller's
     * already selected physical transport. Only the three independently
     * documented read-only identity identifiers are admitted here.
     * Unsupported services are not a matching positive ECU observation.
     */
    suspend fun readGmlanIdentityIdentifier(did: Int): ByteArray? {
        require(did in setOf(0x90, 0xC1, 0xC9)) {
            "Only documented GM VIN and operating-system identity DIDs are allowed."
        }
        val response = try {
            request(0x1A, byteArrayOf(did.toByte()))
        } catch (error: UdsNegativeResponseException) {
            if (error.requestedService == 0x1A &&
                error.negativeResponseCode in setOf(0x11, 0x12, 0x31)) return null
            throw error
        }
        val expectedBodyLength = if (did == 0x90) 17 else 4
        if (response.size != expectedBodyLength + 2 ||
            (response[1].toInt() and 0xFF) != did) {
            throw UdsResponseCorrelationException(
                "GM ECU returned an incorrect identity identifier or field length."
            )
        }
        return response.copyOfRange(2, response.size)
    }

    suspend fun readDataByIdentifier(did: Int): ByteArray = readDataByIdentifier(did, timeoutMs)

    /** Read one allowlisted DID with the caller's bounded session deadline. */
    internal suspend fun readDataByIdentifier(did: Int, attemptTimeoutMs: Long): ByteArray {
        require(did in 0..0xFFFF)
        require(attemptTimeoutMs in 1..timeoutMs) { "DID read timeout exceeds the UDS client budget." }
        require(policy.readDids.isEmpty() || did in policy.readDids) { "DID is not in the read allowlist." }
        val response = request(0x22, byteArrayOf((did shr 8).toByte(), did.toByte()), attemptTimeoutMs)
        if (response.size < 3 || readU16(response, 1) != did) {
            throw UdsResponseCorrelationException("ECU returned a different or incomplete DID.")
        }
        return response.copyOfRange(3, response.size)
    }

    suspend fun writeDataByIdentifier(did: Int, data: ByteArray) {
        require(did in policy.writeDids) { "DID write is not allowed by the verified ECU profile." }
        require(data.isNotEmpty() && data.size <= 0x0FFF - 3)
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val response = request(0x2E, byteArrayOf((did shr 8).toByte(), did.toByte()) + data)
        if (response.size != 3 || readU16(response, 1) != did) {
            throw UdsResponseCorrelationException("ECU did not confirm the exact written DID.")
        }
    }

    /**
     * GM GMW3110 legacy WriteDataByIdentifier: distinct from UDS 0x2E.
     * The exact one-byte identifier and payload width must be allowlisted
     * independently by an identity-bound ECU CTS profile. The generic
     * UDS write DID set cannot authorize this service.
     */
    suspend fun writeGmlanDataByIdentifier(did: Int, data: ByteArray) {
        require(did in 0..0xFF && policy.gmlanWriteLengths[did] == data.size && data.isNotEmpty()) {
            "GM parameter identifier or payload width is not allowed by the verified ECU profile."
        }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val payload = byteArrayOf(did.toByte()) + data
        try {
            val response = request(0x3B, payload)
            if (response.size != 2 || (response[1].toInt() and 0xFF) != did) {
                throw UdsResponseCorrelationException("ECU did not confirm the requested GM parameter identifier.")
            }
        } finally {
            payload.fill(0)
        }
    }

    suspend fun readDtcInformation(subFunction: Int, parameters: ByteArray = byteArrayOf()): ByteArray =
        readDtcInformation(subFunction, parameters, timeoutMs)

    internal suspend fun readDtcInformation(
        subFunction: Int, parameters: ByteArray, attemptTimeoutMs: Long
    ): ByteArray {
        require(subFunction in 0..0x7F)
        require(attemptTimeoutMs in 1..timeoutMs) { "DTC read timeout exceeds the UDS client budget." }
        val response = request(0x19, byteArrayOf(subFunction.toByte()) + parameters, attemptTimeoutMs)
        if (response.size < 2 || (response[1].toInt() and 0x7F) != subFunction) {
            throw UdsResponseCorrelationException("ECU did not echo the requested DTC subfunction.")
        }
        return response.copyOfRange(2, response.size)
    }

    suspend fun readDtcReport(statusMask: Int = 0xFF): UdsDtcReport {
        require(statusMask in 0..0xFF)
        val data = readDtcInformation(0x02, byteArrayOf(statusMask.toByte()))
        return UdsDtcDecoder.decodeStatusMaskReport(data, statusMask)
    }

    suspend fun readDtcByStatusMask(statusMask: Int = 0xFF): List<UdsDtcRecord> {
        val report = readDtcReport(statusMask)
        return report.records.map { record ->
            val rawBytes = byteArrayOf(
                record.rawDtc.ushr(16).toByte(),
                record.rawDtc.ushr(8).toByte(),
                record.rawDtc.toByte(),
                record.statusByte.toByte()
            )
            UdsDtcRecord(
                dtc = record.rawDtc,
                status = record.statusByte,
                raw = byteArrayOf(report.statusAvailabilityMask.toByte()) + rawBytes
            )
        }
    }

    suspend fun clearDiagnosticInformation(groupOfDtc: Int = 0xFFFFFF) {
        require(groupOfDtc in policy.allowedDtcGroups) { "DTC group is not allowlisted for this ECU." }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        request(0x14, byteArrayOf(
            (groupOfDtc shr 16).toByte(), (groupOfDtc shr 8).toByte(), groupOfDtc.toByte()
        ))
    }

    suspend fun ecuReset(resetType: Int) {
        require(resetType in policy.allowedEcuResetTypes) { "ECU reset type is not allowlisted for this ECU." }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val response = request(0x11, byteArrayOf(resetType.toByte()))
        if (response.size < 2 || (response[1].toInt() and 0x7F) != resetType) {
            throw UdsResponseCorrelationException("ECU did not echo reset type.")
        }
        activeSession = 0x01
        securityUnlocked = false
        downloadActive = false
    }

    /** Requests a seed. The app deliberately does not implement or guess OEM key algorithms. */
    suspend fun requestSecuritySeed(level: Int): ByteArray {
        require(level in policy.allowedSecurityLevels) { "Security level is not allowlisted for this ECU." }
        require(level in 1..0x7D && level % 2 == 1)
        require(activeSession in policy.allowedSessions) {
            "SecurityAccess is not available in the configured ECU session."
        }
        val response = request(0x27, byteArrayOf(level.toByte()))
        if (response.size < 2 || (response[1].toInt() and 0x7F) != level) {
            throw UdsResponseCorrelationException("ECU did not echo the requested SecurityAccess seed level.")
        }
        requestedSecuritySeeds += level
        return response.copyOfRange(2, response.size)
    }

    /** Sends a key generated by an authorized OEM algorithm supplied outside this project. */
    suspend fun submitSecurityKey(level: Int, key: ByteArray) {
        require(level in 2..0x7E && level % 2 == 0 && level - 1 in policy.allowedSecurityLevels)
        require(level - 1 in requestedSecuritySeeds) { "A matching security seed has not been requested." }
        require(key.isNotEmpty() && key.size <= 0x0FFF - 2)
        val response = request(0x27, byteArrayOf(level.toByte()) + key)
        if (response.size < 2 || (response[1].toInt() and 0x7F) != level) {
            throw UdsResponseCorrelationException("ECU did not echo the requested SecurityAccess key level.")
        }
        securityUnlocked = true
        requestedSecuritySeeds.remove(level - 1)
    }

    suspend fun routineControl(controlType: Int, routineId: Int, parameters: ByteArray = byteArrayOf()): ByteArray {
        require(controlType in 1..3)
        require(controlType in policy.routineControlPermissions[routineId].orEmpty()) {
            "Routine/control-type pair is not allowlisted for this ECU."
        }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val requestData = byteArrayOf(
            controlType.toByte(), (routineId shr 8).toByte(), routineId.toByte()
        ) + parameters
        val response = request(0x31, requestData)
        if (response.size < 4 || (response[1].toInt() and 0x7F) != controlType ||
            readU16(response, 2) != routineId) {
            throw UdsResponseCorrelationException("ECU did not echo the requested routine control and identifier.")
        }
        return response.copyOfRange(4, response.size)
    }

    suspend fun readMemoryByAddressAndLength(address: Long, size: Int, addressLength: Int = 4, sizeLength: Int = 2): ByteArray {
        requireAllowedMemory(address, size.toLong(), policy.readableMemoryRegions)
        requireProgrammingSession()
        requireSecurityIfConfigured()
        require(size in 1..4092 && size <= policy.maxTransferBytes) {
            "Memory read length exceeds the verified profile limit."
        }
        // ISO 14229 ALFI: upper nibble = memory size width, lower nibble = address width.
        val format = sizeLength shl 4 or addressLength
        val requestData = byteArrayOf(format.toByte()) + encodeUnsigned(address, addressLength) + encodeUnsigned(size.toLong(), sizeLength)
        val response = request(0x23, requestData)
        if (response.size != size + 1) {
            throw UdsResponseCorrelationException("ECU memory read is incomplete or longer than requested.")
        }
        return response.copyOfRange(1, response.size)
    }

    suspend fun writeMemoryByAddressAndLength(address: Long, data: ByteArray, addressLength: Int = 4, sizeLength: Int = 2) {
        requireAllowedMemory(address, data.size.toLong(), policy.writableMemoryRegions)
        require(data.isNotEmpty() && data.size <= policy.maxTransferBytes &&
            data.size + 2 + addressLength + sizeLength <= 4095)
        requireProgrammingSession()
        requireSecurityIfConfigured()
        // ISO 14229 ALFI: upper nibble = memory size width, lower nibble = address width.
        val format = sizeLength shl 4 or addressLength
        val addressAndLength = byteArrayOf(format.toByte()) +
            encodeUnsigned(address, addressLength) +
            encodeUnsigned(data.size.toLong(), sizeLength)
        val response = request(0x3D, addressAndLength + data)
        // ISO 14229 WriteMemoryByAddress (0x3D) requires the ECU to echo
        // ALFID, the exact memory address, and the exact memory size.
        // An uncorrelated 0x7D alone cannot prove this request was accepted.
        if (response.size != addressAndLength.size + 1 ||
            !response.copyOfRange(1, response.size).contentEquals(addressAndLength)) {
            throw UdsResponseCorrelationException("ECU did not acknowledge the requested memory address and size.")
        }
    }

    suspend fun requestDownload(address: Long, size: Long, dataFormatIdentifier: Int = 0, addressLength: Int = 4, sizeLength: Int = 4) {
        require(!downloadActive && !uploadActive) { "A data transfer is already active." }
        requireAllowedMemory(address, size, policy.writableMemoryRegions)
        require(size <= policy.maxTransferBytes.toLong()) { "Transfer exceeds the verified profile limit." }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        require(dataFormatIdentifier in 0..0xFF)
        // ISO 14229 ALFI: upper nibble = memory size width, lower nibble = address width.
        val format = sizeLength shl 4 or addressLength
        val response = request(
            0x34,
            byteArrayOf(dataFormatIdentifier.toByte(), format.toByte()) +
                encodeUnsigned(address, addressLength) + encodeUnsigned(size, sizeLength)
        )
        if (response.size < 3) throw UdsResponseCorrelationException("Incomplete RequestDownload response.")
        val lengthFormat = response[1].toInt() and 0xFF
        // ISO 14229 lengthFormatIdentifier: upper nibble declares block-length bytes.
        val lengthBytes = lengthFormat ushr 4
        if (lengthFormat and 0x0F != 0) throw UdsResponseCorrelationException("Reserved LFI bits in transfer response.")
        if (lengthBytes !in 1..4 || response.size != 2 + lengthBytes) {
            throw UdsResponseCorrelationException("ECU transfer block length response is truncated or contains unexpected bytes.")
        }
        val maxBlockLength = readUnsigned(response, 2, lengthBytes)
        require(maxBlockLength in 3L..4095L) { "ECU block length exceeds supported UDS framing." }
        downloadMaxBlockLength = maxBlockLength.toInt()
        require(downloadMaxBlockLength > 2) { "ECU returned an invalid maximum block length." }
        transferSequence = 1
        transferredBytes = 0
        expectedTransferBytes = size
        downloadActive = true
    }

    suspend fun transferData(block: ByteArray) {
        require(downloadActive) { "No RequestDownload is active." }
        require(block.isNotEmpty() && block.size <= downloadMaxBlockLength - 2)
        require(transferredBytes.toLong() + block.size <= expectedTransferBytes) { "Transfer exceeds the requested ECU range length." }
        require(transferredBytes.toLong() + block.size <= policy.maxTransferBytes.toLong())
        val response = request(0x36, byteArrayOf(transferSequence.toByte()) + block)
        if (response.size < 2 || (response[1].toInt() and 0xFF) != transferSequence) {
            throw UdsResponseCorrelationException("ECU did not acknowledge the transfer block sequence.")
        }
        transferredBytes += block.size
        transferSequence = (transferSequence + 1) and 0xFF
    }

    suspend fun requestUpload(address: Long, size: Long, dataFormatIdentifier: Int = 0, addressLength: Int = 4, sizeLength: Int = 4) {
        require(!downloadActive && !uploadActive) { "A data transfer is already active." }
        requireAllowedMemory(address, size, policy.readableMemoryRegions)
        require(size <= policy.maxTransferBytes.toLong()) { "Transfer exceeds the verified profile limit." }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        require(dataFormatIdentifier in 0..0xFF)
        // ISO 14229 ALFI: upper nibble = memory size width, lower nibble = address width.
        val format = sizeLength shl 4 or addressLength
        val response = request(0x35, byteArrayOf(dataFormatIdentifier.toByte(), format.toByte()) +
            encodeUnsigned(address, addressLength) + encodeUnsigned(size, sizeLength))
        if (response.size < 3) throw UdsResponseCorrelationException("Incomplete RequestUpload response.")
        val lengthFormat = response[1].toInt() and 0xFF
        val lengthBytes = lengthFormat ushr 4
        if (lengthFormat and 0x0F != 0) throw UdsResponseCorrelationException("Reserved LFI bits in transfer response.")
        if (lengthBytes !in 1..4 || response.size != 2 + lengthBytes) {
            throw UdsResponseCorrelationException("ECU transfer block length response is truncated or contains unexpected bytes.")
        }
        val maxBlockLength = readUnsigned(response, 2, lengthBytes)
        require(maxBlockLength in 3L..4095L) { "ECU block length exceeds supported UDS framing." }
        downloadMaxBlockLength = maxBlockLength.toInt()
        require(downloadMaxBlockLength > 2) { "ECU returned an invalid maximum upload block length." }
        transferSequence = 1
        transferredBytes = 0
        expectedTransferBytes = size
        uploadActive = true
    }

    suspend fun requestUploadData(): ByteArray {
        require(uploadActive) { "No RequestUpload is active." }
        require(transferredBytes.toLong() < expectedTransferBytes) { "The requested upload range is already complete." }
        val response = request(0x36, byteArrayOf(transferSequence.toByte()))
        if (response.size < 2 || (response[1].toInt() and 0xFF) != transferSequence) {
            throw UdsResponseCorrelationException("ECU did not acknowledge the upload block sequence.")
        }
        val data = response.copyOfRange(2, response.size)
        require(data.isNotEmpty() && data.size <= downloadMaxBlockLength - 2)
        require(transferredBytes.toLong() + data.size <= expectedTransferBytes)
        transferredBytes += data.size
        transferSequence = (transferSequence + 1) and 0xFF
        return data
    }

    suspend fun inputOutputControlByIdentifier(did: Int, controlParameter: Int, data: ByteArray = byteArrayOf()): ByteArray {
        require(controlParameter in policy.ioControlPermissions[did].orEmpty()) {
            "I/O control DID/parameter pair is not allowlisted for this ECU."
        }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val response = request(0x2F, byteArrayOf((did shr 8).toByte(), did.toByte(), controlParameter.toByte()) + data)
        if (response.size < 4 || readU16(response, 1) != did ||
            (response[3].toInt() and 0xFF) != controlParameter) {
            throw UdsResponseCorrelationException("ECU did not confirm I/O control.")
        }
        return response.copyOfRange(4, response.size)
    }

    suspend fun communicationControl(controlType: Int, communicationType: Int) {
        require((controlType to communicationType) in policy.allowedCommunicationControls) {
            "Communication control type is not allowlisted for this ECU."
        }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val response = request(0x28, byteArrayOf(controlType.toByte(), communicationType.toByte()))
        if (response.size < 3 || (response[1].toInt() and 0x7F) != controlType ||
            (response[2].toInt() and 0xFF) != communicationType) {
            throw UdsResponseCorrelationException("ECU did not echo the requested communication-control settings.")
        }
    }

    suspend fun controlDtcSetting(settingType: Int, record: ByteArray = byteArrayOf()) {
        require(settingType in policy.allowedDtcSettingTypes) { "DTC setting type is not allowlisted for this ECU." }
        requireProgrammingSession()
        requireSecurityIfConfigured()
        val response = request(0x85, byteArrayOf(settingType.toByte()) + record)
        if (response.size < 2 || (response[1].toInt() and 0x7F) != settingType) {
            throw UdsResponseCorrelationException("ECU did not echo the requested DTC setting type.")
        }
    }

    suspend fun requestTransferExit(parameters: ByteArray = byteArrayOf()) {
        require(downloadActive || uploadActive) { "No data transfer is active." }
        if (downloadActive) require(transferredBytes.toLong() == expectedTransferBytes) { "Transferred byte count does not match the requested download length." }
        if (uploadActive) require(transferredBytes.toLong() == expectedTransferBytes) { "Uploaded byte count does not match the requested upload length." }
        request(0x37, parameters)
        downloadActive = false
        uploadActive = false
        downloadMaxBlockLength = 0
        expectedTransferBytes = 0
    }

    fun isDownloadActive(): Boolean = downloadActive
    fun isUploadActive(): Boolean = uploadActive
    fun isSecurityUnlocked(): Boolean = securityUnlocked
    fun activeDiagnosticSession(): Int = activeSession

    private suspend fun request(service: Int, data: ByteArray, attemptTimeoutMs: Long = timeoutMs): ByteArray {
        require(attemptTimeoutMs in 1..timeoutMs) { "UDS request timeout exceeds the client budget." }
        val response = channel.exchange(byteArrayOf(service.toByte()) + data, attemptTimeoutMs)
        if (response.isEmpty()) throw UdsResponseCorrelationException("ECU returned an empty UDS response.")
        val responseService = response[0].toInt() and 0xFF
        if (responseService == 0x7F) {
            if (response.size != 3 || (response[1].toInt() and 0xFF) != service ||
                (response[2].toInt() and 0xFF) == 0) {
                throw UdsResponseCorrelationException("Malformed or unrelated diagnostic negative response.")
            }
            // A correlated terminal NRC is an ECU refusal, not a link failure.
            throw UdsNegativeResponseException(service, response[2].toInt() and 0xFF)
        }
        if (responseService != service + 0x40) {
            throw UdsResponseCorrelationException(
                "Unexpected UDS response service 0x" + responseService.toString(16).uppercase(Locale.ROOT)
            )
        }
        return response
    }

    private fun requireProgrammingSession() {
        // Session 0x01 is valid for writes on some ECU implementations.
        // The target ECU itself decides which services its active session accepts.
        require(activeSession in policy.allowedSessions) {
            "The selected ECU session is not supported by this protocol profile."
        }
    }

    private fun requireSecurityIfConfigured() {
        if (policy.requireSecurityAccess) require(securityUnlocked) {
            "This operation requires an accepted SecurityAccess exchange."
        }
    }

    private fun requireAllowedMemory(address: Long, size: Long, regions: List<UdsMemoryRegion>) {
        require(regions.any { it.contains(address, size) }) {
            "Memory range is outside the verified ECU profile."
        }
    }

    private fun encodeUnsigned(value: Long, bytes: Int): ByteArray {
        require(bytes in 1..4 && value >= 0)
        val max = (1L shl (bytes * 8)) - 1L
        require(value <= max)
        return ByteArray(bytes) { index ->
            (value shr ((bytes - index - 1) * 8)).toByte()
        }
    }

    private fun readUnsigned(bytes: ByteArray, offset: Int, count: Int): Long {
        require(count in 1..4 && offset >= 0 && offset + count <= bytes.size)
        var result = 0L
        repeat(count) { result = (result shl 8) or (bytes[offset + it].toLong() and 0xFF) }
        return result
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
}
