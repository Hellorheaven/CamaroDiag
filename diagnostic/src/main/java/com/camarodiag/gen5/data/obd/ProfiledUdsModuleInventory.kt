package com.camarodiag.gen5.data.obd

import com.camarodiag.gen5.domain.model.VehicleProfile
import com.camarodiag.gen5.domain.model.TransmissionType
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.CancellationException

/**
 * Raised when the physical connector/session is no longer trustworthy.
 * Unlike an ECU identity mismatch, this aborts the whole inventory so that
 * later modules are not queried through a replaced or unrestored session.
 */
class ProfiledUdsInventoryAbortedException(
    val moduleId: String,
    cause: Throwable
) : IllegalStateException(
    "Physical UDS session for module $moduleId was lost; module inventory stopped.",
    cause
)

/**
 * Read-only module inventory with no guessed GM addresses or service DIDs.
 *
 * Each ECU must have exactly one VIN- and calibration-bound profile before its
 * transport is even opened. Missing, conflicting or unresponsive modules are
 * NEVER marked accessible. This is not an actuator, security-access or flash API.
 * The caller remains responsible for the transport's lifecycle.
 */
object ProfiledUdsModuleInventory {
    val CORE_CAMARO_MODULES: List<String> =
        listOf("ECM", "TCM", "BCM", "IPC", "EBCM", "SDM")

    enum class Status {
        IDENTIFIED_READ_ONLY,
        NOT_EQUIPPED,
        PROFILE_REQUIRED,
        IDENTITY_UNVERIFIED
    }

    data class Result(
        val moduleId: String,
        val status: Status,
        val identity: UdsEcuIdentity? = null,
        val detail: String,
        val identityCapture: ProfiledUdsIdentityCapture? = null
    ) {
        val hardwareConfirmed: Boolean get() = false
        val programmingAuthorized: Boolean get() = false
    }

    /**
     * Already-reserved physical-session path. The caller owns connector
     * admission, adapter restoration and session epochs; this inventory only
     * consumes the verified read-only identity capture supplied per module.
     */
    suspend fun scanSessions(
        vehicle: VehicleProfile,
        profiles: List<DocumentedUdsReadProfile>,
        sessionFor: suspend (DocumentedUdsReadProfile) -> ProfiledUdsReadSession,
        moduleIds: List<String> = CORE_CAMARO_MODULES,
        timeoutMs: Long = 3000L
    ): List<Result> = scanWithSession(vehicle, profiles, moduleIds, timeoutMs, sessionFor)

    /**
     * Raw Classical CAN inventory path. The adapter callback is invoked only
     * after the module has exactly one compatible, documented profile.
     */
    suspend fun scan(
        vehicle: VehicleProfile,
        profiles: List<DocumentedUdsReadProfile>,
        transportFor: suspend (DocumentedUdsReadProfile) -> RawCanFrameTransport,
        moduleIds: List<String> = CORE_CAMARO_MODULES,
        timeoutMs: Long = 3000L
    ): List<Result> = scanWithSession(vehicle, profiles, moduleIds, timeoutMs) { profile ->
        val channel = transportFor(profile)
        ProfiledUdsReadSession.open(channel, vehicle, profile, timeoutMs)
    }

    /**
     * Complete-payload transport path for connectors that provide ISO-TP/UDS
     * payloads themselves. It shares the same VIN/profile admission and result
     * classification as the raw-CAN path; physical endpoint metadata is still
     * mandatory and checked by ProfiledUdsReadSession before the first read.
     */
    suspend fun scanPayloads(
        vehicle: VehicleProfile,
        profiles: List<DocumentedUdsReadProfile>,
        payloadTransportFor: suspend (DocumentedUdsReadProfile) -> UdsPayloadTransport,
        moduleIds: List<String> = CORE_CAMARO_MODULES,
        timeoutMs: Long = 3000L
    ): List<Result> = scanWithSession(vehicle, profiles, moduleIds, timeoutMs) { profile ->
        val payloadTransport = payloadTransportFor(profile)
        ProfiledUdsReadSession.open(payloadTransport, vehicle, profile, timeoutMs)
    }

    /**
     * Generic raw-CAN and payload providers do not share the Android
     * connector failure policy. Preserve the same boundary here: a real I/O
     * failure aborts the inventory, while an isolated socket/prompt timeout
     * remains an incomplete ECU response and does not imply link loss.
     */
    private fun isTransportFailure(error: Throwable): Boolean {
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = error
        var hasIoFailure = false
        var hasSocketTimeout = false
        while (current != null && visited.add(current)) {
            if (current is IOException) hasIoFailure = true
            if (current is SocketTimeoutException) hasSocketTimeout = true
            current = current.cause
        }
        return hasIoFailure && !hasSocketTimeout
    }

    private suspend fun scanWithSession(
        vehicle: VehicleProfile,
        profiles: List<DocumentedUdsReadProfile>,
        moduleIds: List<String>,
        timeoutMs: Long,
        openSession: suspend (DocumentedUdsReadProfile) -> ProfiledUdsReadSession
    ): List<Result> {
        require(timeoutMs in 1..30_000L) { "Module identification deadline out of range." }
        val requestedModules = moduleIds.toList()
        require(requestedModules.size <= 32 && requestedModules.all(String::isNotBlank) &&
            requestedModules.map { it.uppercase(Locale.ROOT) }.distinct().size == requestedModules.size) {
            "Module inventory requires unique nonblank module identifiers."
        }
        // Snapshot caller-owned collections; a profile-pack edit during a
        // suspending ECU exchange cannot add or reorder targets in this run.
        val approvedProfiles = profiles.map {
            it.copy(
                readableDids = it.readableDids.toSet(),
                identityDids = it.identityDids.toList()
            )
        }
        return requestedModules.map { moduleId ->
            val candidates = approvedProfiles.filter {
                it.moduleId.equals(moduleId, ignoreCase = true)
            }
            val profile = candidates.singleOrNull()
            if (moduleId.equals("TCM", ignoreCase = true) &&
                vehicle.transmission == TransmissionType.MANUAL) {
                Result(
                    moduleId, Status.NOT_EQUIPPED,
                    detail = "Manual transmission: no separate automatic TCM expected."
                )
            } else if (profile == null) {
                Result(
                    moduleId, Status.PROFILE_REQUIRED,
                    detail = "Missing or ambiguous VIN-specific ECU profile."
                )
            } else {
                val problems = profile.compatibilityDefinitionIssues(vehicle)
                if (problems.isNotEmpty()) {
                    Result(
                        moduleId, Status.PROFILE_REQUIRED,
                        detail = "Profile is incompatible with the selected vehicle."
                    )
                } else {
                    try {
                        val session = openSession(profile)
                        require(session.profile == profile) {
                            "Reserved identity session does not match the exact approved module profile."
                        }
                        Result(
                            moduleId,
                            Status.IDENTIFIED_READ_ONLY,
                            identity = session.identity,
                            identityCapture = session.identityCapture,
                            detail = "Exact ECU identity DIDs observed. Read-only; no flash qualification."
                        )
                    } catch (aborted: ProfiledUdsInventoryAbortedException) {
                        throw aborted
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (isTransportFailure(error)) {
                            throw ProfiledUdsInventoryAbortedException(moduleId, error)
                        }
                        Result(
                            moduleId, Status.IDENTITY_UNVERIFIED,
                            detail = "No complete matching ECU identity could be verified."
                        )
                    }
                }
            }
        }
    }
}
