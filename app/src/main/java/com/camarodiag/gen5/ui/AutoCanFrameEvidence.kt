package com.camarodiag.gen5.ui

/** Only a validated RX record with the requested identifier width confirms a passive CAN profile. */
internal fun isMatchingAutoCanFrame(direction: String, succeeded: Boolean, content: String, extended: Boolean): Boolean {
    if (direction != "RX" || !succeeded || !content.startsWith("CAN ID=")) return false
    val identifier = content.substringAfter("CAN ID=").substringBefore(' ')
    if (identifier.length != if (extended) 8 else 3) return false
    val numeric = identifier.toLongOrNull(16) ?: return false
    return numeric in 0L..(if (extended) 0x1FFFFFFFL else 0x7FFL)
}

/** Shared automatic discovery policy for the real console and its functional
 * campaign. Only admitted classical CAN candidates may be tried; a positive
 * frame, not AT acceptance or a configured bitrate, is necessary. */
internal object AutoCanProbePolicy {
    data class Candidate(val protocol:Int) {
        init { require(protocol in 6..9) }
        val extended get()=protocol in setOf(7,9)
        val bitrate get()=if(protocol in setOf(8,9))250_000 else 500_000
    }
    data class Observation(val candidate:Candidate,val matchingFrame:Boolean,
        val dlcVerified:Boolean,val monitorRejected:Boolean,val explicitRefusal:Boolean,
        val matchingRecord:String?=null) {
        val confirmed get()=matchingFrame&&dlcVerified&&!monitorRejected&&!explicitRefusal&&
            matchingRecord?.let { isMatchingAutoCanFrame("RX",true,it,candidate.extended) }==true
    }
    data class Result(val selected:Candidate?,val observations:List<Observation>)

    fun candidates(negotiated:Int?,admitted:Set<Int>):List<Candidate> =
        (listOfNotNull(negotiated)+listOf(6,7,8,9)).distinct()
            .filter { it in 6..9 && it in admitted }.map(::Candidate)

    suspend fun detect(candidates:List<Candidate>,admitted:()->Set<Int>,
        guard:()->Unit,probe:suspend (Candidate)->Observation):Result {
        val observations=mutableListOf<Observation>()
        for(candidate in candidates.distinct()) {
            guard()
            if(candidate.protocol !in admitted())continue
            val observation=probe(candidate)
            guard()
            require(observation.candidate==candidate)
            observations+=observation
            if(observation.explicitRefusal)break
            if(observation.confirmed)return Result(candidate,observations.toList())
        }
        guard()
        return Result(null,observations.toList())
    }
}
