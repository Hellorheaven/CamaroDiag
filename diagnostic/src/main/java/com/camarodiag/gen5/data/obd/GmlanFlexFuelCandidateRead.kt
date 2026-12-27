package com.camarodiag.gen5.data.obd

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Explicit, bounded physical qualification of two documentary VAT read
 * candidates and, on an admitted transport, seven legacy GM memory windows. A positive 0x62 echo establishes only support for that request
 * on the observed endpoint; it does not identify a calibration field, prove
 * the label, or authorize a write. No automatic sweep or fallback service.
 */
object GmlanFlexFuelCandidateRead {
    const val REFERENCE_OS = 12648907L
    val readDids: Set<Int> get() = setOf(0x20A3, 0x4D04)
    // The fingerprinted reference BIN has a single-byte 20A3 handler.
    // 4D04 is absent from that static table. Preserve its explicit VAT
    // observation separately, without assigning a source width or unit.
    private const val TABLE_DID = 0x20A3
    enum class Status { POSITIVE, NEGATIVE, MALFORMED, PENDING }
    enum class FinalIdentityStatus { MATCHED, UNCONFIRMED }
    data class Observation(val did: Int, val status: Status,
        val bytesHex: String? = null, val negativeCode: Int? = null,
        val requestHex:String?=null, val responseHex:String?=null)
    data class MemoryObservation(val field: E39CalibrationReadTrace.Field, val status: Status,
        val unsignedRaw: Long? = null, val negativeCode: Int? = null,
        val requestHex:String?=null, val responseHex:String?=null)
    data class BootPartObservation(val status:Status,val partNumber:Long?=null,val negativeCode:Int?=null,
        val requestHex:String?=null,val responseHex:String?=null)
    data class Report(val vin: String, val osid: Long, val observations: List<Observation>,
        val finalIdentityMatched: Boolean, val stoppedOnUnresolvedResponse: Boolean,
        val memoryTransportAvailable: Boolean = false,
        val memoryObservations: List<MemoryObservation> = emptyList(),
        val bootPartTransportAvailable:Boolean=false,
        val bootPartBefore:BootPartObservation?=null,
        val bootPartAfter:BootPartObservation?=null,
        val capturedAtEpochMillis:Long=System.currentTimeMillis(),
        val requestCanId:Int?=null,
        val responseCanId:Int?=null,
        val extendedCanId:Boolean?=null,
        val protocolNumber:Int?=null,
        val finalIdentityStatus:FinalIdentityStatus=if(finalIdentityMatched)
            FinalIdentityStatus.MATCHED else FinalIdentityStatus.UNCONFIRMED,
        /** The bridge returned a complete non-terminal timeout envelope; its receive queue can be safely reused. */
        val transportSynchronizedAfterObservationTimeout:Boolean=false) {
        val bootPartStable get() = finalIdentityMatched && bootPartBefore?.status==Status.POSITIVE &&
            bootPartBefore==bootPartAfter
        val bootPartMatchesReference:Boolean? get() =
            if(bootPartStable) bootPartBefore?.partNumber==E39BootProgrammingTrace.REFERENCE_BOOT_PART else null
        val bootPartChanged get() = bootPartBefore!=null && bootPartAfter!=null &&
            bootPartBefore.status in setOf(Status.POSITIVE,Status.NEGATIVE) &&
            bootPartAfter.status in setOf(Status.POSITIVE,Status.NEGATIVE) && bootPartBefore!=bootPartAfter
        val parameterSemanticsVerified get() = false
        val permitsWriting get() = false
    }

    /**
     * File-based hypothesis for the reference image only. The handler
     * compresses a runtime halfword to min(255, floor(raw * 256 / 2040)).
     * Invert to the entire interval, including saturation. Never present
     * it as the default-frequency setting or as a physical measurement.
     */
    fun referenceSourceRange(report: Report): IntRange? {
        if (report.osid != REFERENCE_OS || !report.finalIdentityMatched ||
            report.stoppedOnUnresolvedResponse) return null
        // A contradictory or unconfirmed C0 cannot support the reference BIN projection.
        if (report.bootPartTransportAvailable && report.bootPartMatchesReference != true) return null
        val row = report.observations.singleOrNull { it.did == TABLE_DID } ?: return null
        if (row.status != Status.POSITIVE || row.negativeCode != null) return null
        val hex = row.bytesHex?.takeIf { it.matches(Regex("[0-9A-Fa-f]{2}")) } ?: return null
        return E39DidTrace.unsignedInput(hex.toInt(16), 2040)
    }

    private fun classify(did: Int, request: ByteArray, reply: ByteArray): Observation {
        fun hex(bytes:ByteArray)=bytes.joinToString("") {
            "%02X".format(java.util.Locale.ROOT,it.toInt() and 255)
        }
        val requestHex=hex(request)
        val responseHex=hex(reply)
        val sid=reply.firstOrNull()?.toInt()?.and(255)
        if (sid==0x7F && reply.size==3 && reply[1]==0x22.toByte()) {
            val nrc=reply[2].toInt() and 255
            if (nrc==0x78) return Observation(did,Status.PENDING,negativeCode=nrc,
                requestHex=requestHex,responseHex=responseHex)
            if (nrc!=0) return Observation(did,Status.NEGATIVE,negativeCode=nrc,
                requestHex=requestHex,responseHex=responseHex)
        }
        if (sid==0x62 && reply.size in 4..67 && (did != TABLE_DID || reply.size == 4) &&
            (reply[1].toInt() and 255)==did ushr 8 && (reply[2].toInt() and 255)==(did and 255)) {
            val dataHex=(3 until reply.size).joinToString("") {
                "%02X".format(java.util.Locale.ROOT,reply[it].toInt() and 255)
            }
            return Observation(did,Status.POSITIVE,dataHex,
                requestHex=requestHex,responseHex=responseHex)
        }
        return Observation(did,Status.MALFORMED,requestHex=requestHex,responseHex=responseHex)
    }

    private fun classifyMemory(field:E39CalibrationReadTrace.Field, reply:ByteArray):MemoryObservation {
        val request=E39CalibrationReadTrace.requestPayload(field)
        fun hex(bytes:ByteArray)=bytes.joinToString("") {
            "%02X".format(java.util.Locale.ROOT,it.toInt() and 255)
        }
        val requestHex=hex(request)
        val responseHex=hex(reply)
        if (reply.size==3 && reply[0]==0x7F.toByte() && reply[1]==0x23.toByte()) {
            val nrc=reply[2].toInt() and 255
            if (nrc!=0) return MemoryObservation(field,
                if(nrc==0x78) Status.PENDING else Status.NEGATIVE,
                negativeCode=nrc,requestHex=requestHex,responseHex=responseHex)
        }
        val projection=E39CalibrationReadTrace.compare(
            request.map{it.toInt() and 255}, reply.map{it.toInt() and 255})
        return if(projection==null) MemoryObservation(field,Status.MALFORMED,
            requestHex=requestHex,responseHex=responseHex)
        else MemoryObservation(field,Status.POSITIVE,unsignedRaw=projection.unsignedRaw,
            requestHex=requestHex,responseHex=responseHex)
    }

    private fun classifyBootPart(reply:ByteArray):BootPartObservation {
        val requestHex="1AC0"
        val responseHex=reply.joinToString("") {
            "%02X".format(java.util.Locale.ROOT,it.toInt() and 255)
        }
        if(reply.size==3 && reply[0]==0x7F.toByte() && reply[1]==0x1A.toByte()) {
            val nrc=reply[2].toInt() and 255
            if(nrc!=0)return BootPartObservation(
                if(nrc==0x78)Status.PENDING else Status.NEGATIVE,
                negativeCode=nrc,requestHex=requestHex,responseHex=responseHex)
        }
        val value=E39BootProgrammingTrace.bootPart(listOf(0x1A,0xC0),reply.map{it.toInt() and 255})
        return if(value==null)BootPartObservation(Status.MALFORMED,
            requestHex=requestHex,responseHex=responseHex)
        else BootPartObservation(Status.POSITIVE,value.partNumber,
            requestHex=requestHex,responseHex=responseHex)
    }

    suspend fun acquire(client:UdsClient, expectedVin:String, requireCurrent:()->Unit,
        onProgress:(Report)->Unit = {}):Report {
        val before=GmlanReadOnlyIdentity.readStable(client,expectedVin,requireCurrent)
        require(before.osid==REFERENCE_OS) { "This candidate read is scoped to OS 12648907." }
        fun hex(bytes:ByteArray)=bytes.joinToString("") {
            "%02X".format(java.util.Locale.ROOT,it.toInt() and 255)
        }
        val observations=ArrayList<Observation>(2)
        val memoryAvailable=client.supportsE39CalibrationRead
        val memory=ArrayList<MemoryObservation>(7)
        val bootAvailable=client.supportsE39BootPartRead
        var bootBefore:BootPartObservation?=null
        var bootAfter:BootPartObservation?=null
        fun report(matched:Boolean,stopped:Boolean,
            identityStatus:FinalIdentityStatus=if(matched) FinalIdentityStatus.MATCHED
                else FinalIdentityStatus.UNCONFIRMED,
            transportSynchronizedAfterObservationTimeout:Boolean=false)=Report(before.vin,before.osid,
            observations.toList(),matched,stopped,memoryAvailable,memory.toList(),bootAvailable,
            bootBefore,bootAfter,requestCanId=client.physicalRequestCanId,
            responseCanId=client.physicalResponseCanId,extendedCanId=client.physicalCanIdExtended,
            finalIdentityStatus=identityStatus,
            transportSynchronizedAfterObservationTimeout=transportSynchronizedAfterObservationTimeout)
        fun publishProgress() = onProgress(report(false,false,FinalIdentityStatus.UNCONFIRMED))
        suspend fun readBoot():BootPartObservation {
            requireCurrent()
            val reply=client.observeE39BootPartRead(before.vin,5_000)
            return try { requireCurrent();classifyBootPart(reply) } finally { reply.fill(0) }
        }
        fun unresolved(row:BootPartObservation)=row.status==Status.PENDING || row.status==Status.MALFORMED
        if(bootAvailable) {
            val row=try {
                readBoot()
            } catch (_:DiagnosticObservationTimeoutException) {
                // The bridge returned a complete non-terminal timeout envelope.
                // Its receive queue is synchronized; retain the partial report
                // without retiring this transport, and stop this scan.
                currentCoroutineContext().ensureActive()
                bootBefore=BootPartObservation(Status.PENDING,requestHex="1AC0")
                return report(false,true,
                    transportSynchronizedAfterObservationTimeout=true)
            } catch (_:java.io.IOException) {
                // Transport loss leaves this exchange unresolved. Preserve the
                // earlier report and let the manager keep the retired channel closed.
                currentCoroutineContext().ensureActive()
                bootBefore=BootPartObservation(Status.PENDING,requestHex="1AC0")
                return report(false,true)
            } catch (_:TimeoutCancellationException) {
                // A transport-level timeout can leave a late PDU. Preserve the
                // earlier evidence; the manager retires the admitted session.
                currentCoroutineContext().ensureActive()
                bootBefore=BootPartObservation(Status.PENDING,requestHex="1AC0")
                return report(false,true)
            }
            bootBefore=row
            publishProgress()
            if(unresolved(row))return report(false,true)
        }
        for(did in readDids.sorted()) {
            requireCurrent()
            val request=byteArrayOf(0x22, (did ushr 8).toByte(), did.toByte())
            val reply=try {
                client.observeDataByIdentifier(did,5_000)
            } catch (_:DiagnosticObservationTimeoutException) {
                // A complete non-terminal bridge envelope leaves the channel
                // synchronized. Keep this as a pending observation, not a
                // reason to retire the transport.
                currentCoroutineContext().ensureActive()
                observations.add(Observation(did,Status.PENDING,requestHex=hex(request)))
                request.fill(0)
                return report(false,true,
                    transportSynchronizedAfterObservationTimeout=true)
            } catch (_:java.io.IOException) {
                currentCoroutineContext().ensureActive()
                observations.add(Observation(did,Status.PENDING,requestHex=hex(request)))
                request.fill(0)
                return report(false,true)
            } catch (_:TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                observations.add(Observation(did,Status.PENDING,requestHex=hex(request)))
                request.fill(0)
                return report(false,true)
            }
            val result=try { requireCurrent();classify(did,request,reply) }
                finally { request.fill(0);reply.fill(0) }
            observations.add(result)
            publishProgress()
            // Do not start another exchange while a pending/invalid PDU
            // could still belong to the preceding request.
            if(result.status==Status.PENDING || result.status==Status.MALFORMED)
                return report(false,true)
        }
        // Same reserved physical ECM session and same explicit operator action.
        // Old transports never receive a trial request or generic 23 fallback.
        if(memoryAvailable) for(field in E39CalibrationReadTrace.referenceFields()) {
            requireCurrent()
            val reply=try {
                client.observeE39CalibrationRead(field,before.vin,5_000)
            } catch (_:DiagnosticObservationTimeoutException) {
                // The bridge completed the timeout envelope without terminating
                // its session. Preserve the pending window and keep the channel.
                currentCoroutineContext().ensureActive()
                val attempted=E39CalibrationReadTrace.requestPayload(field)
                memory.add(MemoryObservation(field,Status.PENDING,requestHex=hex(attempted)))
                attempted.fill(0)
                return report(false,true,
                    transportSynchronizedAfterObservationTimeout=true)
            } catch (_:java.io.IOException) {
                currentCoroutineContext().ensureActive()
                val attempted=E39CalibrationReadTrace.requestPayload(field)
                memory.add(MemoryObservation(field,Status.PENDING,requestHex=hex(attempted)))
                attempted.fill(0)
                return report(false,true)
            } catch (_:TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                val attempted=E39CalibrationReadTrace.requestPayload(field)
                memory.add(MemoryObservation(field,Status.PENDING,requestHex=hex(attempted)))
                attempted.fill(0)
                return report(false,true)
            }
            val result=try {
                requireCurrent()
                classifyMemory(field,reply)
            } finally { reply.fill(0) }
            memory.add(result)
            publishProgress()
            if(result.status==Status.PENDING || result.status==Status.MALFORMED)
                return report(false,true)
        }
        if(bootAvailable) {
            val row=try {
                readBoot()
            } catch (_:DiagnosticObservationTimeoutException) {
                // The bridge returned a synchronized, non-terminal timeout.
                currentCoroutineContext().ensureActive()
                bootAfter=BootPartObservation(Status.PENDING,requestHex="1AC0")
                return report(false,true,
                    transportSynchronizedAfterObservationTimeout=true)
            } catch (_:java.io.IOException) {
                currentCoroutineContext().ensureActive()
                bootAfter=BootPartObservation(Status.PENDING,requestHex="1AC0")
                return report(false,true)
            } catch (_:TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                bootAfter=BootPartObservation(Status.PENDING,requestHex="1AC0")
                return report(false,true)
            }
            bootAfter=row
            publishProgress()
            if(unresolved(row))return report(false,true)
            // Terminal but inconsistent boot part: stop and retain both values.
            if(bootBefore!=bootAfter)return report(false,false)
        }
        val after=try {
            GmlanReadOnlyIdentity.readStable(client,expectedVin,requireCurrent).also { requireCurrent() }
        } catch (_:TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            // The final identity recheck timed out after the candidate
            // observations. Keep those observations, but do not confirm the
            // capture or permit a documentary projection from it.
            return report(false,true,FinalIdentityStatus.UNCONFIRMED)
        } catch (cancelled:kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_:Exception) {
            // Keep already acquired TX/RX evidence when the final two-pass
            // identity check cannot be completed. The caller retires the
            // transport because this report is explicitly incomplete.
            return report(false,true,FinalIdentityStatus.UNCONFIRMED)
        }
        if(after!=before)
            return report(false,true,FinalIdentityStatus.UNCONFIRMED)
        return report(true,false)
    }
}
