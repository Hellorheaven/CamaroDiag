package com.camarodiag.gen5.ui

private val autoCanRecord = Regex("CAN ID=([0-9A-Fa-f]{3}|[0-9A-Fa-f]{8}) DLC=([0-8]) DATA=(\\(empty\\)|[0-9A-Fa-f]{2}(?: [0-9A-Fa-f]{2}){0,7})")

/** Only a validated RX record with the requested identifier width confirms a passive CAN profile. */
internal fun isMatchingAutoCanFrame(direction: String, succeeded: Boolean, content: String, extended: Boolean): Boolean {
    if (direction != "RX" || !succeeded || !content.startsWith("CAN ID=")) return false
    val record = autoCanRecord.matchEntire(content) ?: return false
    val (identifier, dlcText, payload) = record.destructured
    if (identifier.length != if (extended) 8 else 3) return false
    val numeric = identifier.toLongOrNull(16) ?: return false
    if (numeric !in 0L..(if (extended) 0x1FFFFFFFL else 0x7FFL)) return false
    val dlc = dlcText.toInt()
    return if (dlc == 0) payload == "(empty)" else
        payload != "(empty)" && payload.split(' ').size == dlc
}

/** Shared automatic discovery policy for the real console and its functional
 * campaign. Only admitted CAN candidates may be tried; a positive
 * frame, not AT acceptance or a configured bitrate, is necessary. */
internal object AutoCanProbePolicy {
    private val supportedProtocols = setOf(6, 7, 8, 9, 61, 62)
    data class Candidate(val protocol:Int) {
        init { require(protocol in supportedProtocols) }
        val extended get()=protocol in setOf(7,9,62)
        val bitrate get()=when(protocol) {
            8,9 -> 250_000
            61,62 -> com.camarodiag.gen5.data.obd.DiagnosticRouteSelector.SW_CAN_BITRATE
            else -> 500_000
        }
    }
    data class Observation(val candidate:Candidate,val matchingFrame:Boolean,
        val dlcVerified:Boolean,val monitorRejected:Boolean,val explicitRefusal:Boolean,
        val matchingRecord:String?=null) {
        val confirmed get()=matchingFrame&&dlcVerified&&!monitorRejected&&!explicitRefusal&&
            matchingRecord?.let { isMatchingAutoCanFrame("RX",true,it,candidate.extended) }==true
    }
    data class Result(val selected:Candidate?,val observations:List<Observation>,val exhaustiveFailure:Boolean=false)

    fun candidates(negotiated:Int?,admitted:Set<Int>):List<Candidate> =
        (listOfNotNull(negotiated)+listOf(6,7,8,9,61,62)).distinct()
            .filter { it in supportedProtocols && it in admitted }.map(::Candidate)

    suspend fun detect(candidates:List<Candidate>,admitted:()->Set<Int>,
        guard:()->Unit,probe:suspend (Candidate)->Observation):Result {
        val observations=mutableListOf<Observation>()
        val requested=candidates.distinct()
        for(candidate in requested) {
            guard()
            if(candidate.protocol !in admitted())continue
            val observation=probe(candidate)
            guard()
            require(observation.candidate==candidate)
            observations+=observation
            if(observation.explicitRefusal)break
            if(observation.confirmed && candidate.protocol in admitted())return Result(candidate,observations.toList())
        }
        guard()
        // A transport refusal may end the search early, and admission can
        // change while probing. Neither is proof that every profile failed.
        val attempted=observations.map{it.candidate.protocol}.toSet()
        val exhausted=requested.isNotEmpty()&&requested.all{it.protocol in attempted}&&
            admitted().filter{it in supportedProtocols}.all{it in attempted}&&
            observations.none{it.confirmed||it.explicitRefusal}
        return Result(null,observations.toList(),exhausted)
    }
}
