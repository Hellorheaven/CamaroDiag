package com.camarodiag.gen5.data.obd

import java.util.Locale

/** Historical observation, not an authenticated vehicle or routine profile.
 * The original capture's frames (including PCI) remain in the trace report.
 * Here only complete reassembled application payloads are interpreted. */
data class CanTraceMode08Observation(
    val request: UdsTraceMessage,
    val response: UdsTraceMessage?,
    val event: ObdMode08Definition.TidEvent,
    val correlated: Boolean
) {
    val definitionStatus get() = ObdMode08Definition.TidStatus.PROVISIONAL_UNVERIFIED
    // Separate documentary CAN wire format from ECU support and authorization.
    val wireFormatDocumented get() = event.tid==2
    val executionAuthorized get() = false
}

internal object CanTraceMode08Replay {
    private data class Channel(val rx:Int,val extended:Boolean,val bus:String?)
    private data class Pending(val request:UdsTraceMessage,var lastTime:Double?,val ambiguous:Boolean) {
        val target get() = request.payload[1] in 2..3
    }
    private fun hex(bytes:List<Int>)=bytes.joinToString("") { "%02X".format(Locale.ROOT,it) }
    private fun source(id:Int,extended:Boolean)="%0${if(extended)8 else 3}X".format(Locale.ROOT,id)

    // Only the conventional physical OBD pairs; no functional broadcast,
    // undocumented GM address or mixed-addressing inference.
    private fun channel(tx:UdsTraceMessage):Channel? {
        val extended=tx.extendedId?:return null
        if(!extended)return if(tx.canId in 0x7e0..0x7e7)Channel(tx.canId+8,false,tx.busChannel)else null
        if(tx.canId and 0xffff00ff.toInt()!=0x18da00f1)return null
        val ecu=(tx.canId shr 8) and 255
        return if(ecu in setOf(0xf1,0xfe,0xff))null else Channel(0x18daf100 or ecu,true,tx.busChannel)
    }

    /** Inspect, never send. Only explicit directions and one outstanding
     * request per physical channel are admitted. A second request terminates
     * the older observation, even if the TID matches. Time is not proof of
     * a session: require ordered timestamps and keep other data unverified.
     */
    fun inspect(messages:List<UdsTraceMessage>):List<CanTraceMode08Observation>{
        val pending=linkedMapOf<Channel,Pending>()
        // An abandoned Mode 08 exchange can still produce a late NRC with
        // no TID. Without a trusted session boundary, do not restore unique
        // attribution merely because a later reply was seen.
        val ambiguousChannels=mutableSetOf<Channel>()
        val ambiguousBroadcasts=mutableSetOf<Pair<Boolean,String?>>()
        val rows=mutableListOf<CanTraceMode08Observation>()
        fun emit(p:Pending,response:UdsTraceMessage?,correlated:Boolean,reason:String?=null){
            if (!p.target) return // Other Mode 08 requests affect correlation only.
            val tid=p.request.payload[1]
            val raw=response?.payload?.let(::hex).orEmpty()
            val id=response?.extendedId?.let { source(response.canId,it) }
            val decoded=ObdMode08Definition.observeTid(tid,null,raw,response?.payload,id,correlated)
            val event=if(reason==null)decoded else decoded.copy(reason=reason)
            rows+=CanTraceMode08Observation(p.request,response,event,correlated)
        }
        for(message in messages){
            if(message.direction==CanTraceDirection.TX){
                // A broadcast may provoke an indistinguishable NRC from
                // the selected ECU. Do not assign it to an outstanding TID.
                val broadcast=(message.extendedId==false&&message.canId==0x7df)||
                    (message.extendedId==true&&message.canId==0x18db33f1)
                if(broadcast){
                    val affected=pending.keys.filter { it.extended==message.extendedId&&it.bus==message.busChannel }
                    for(key in affected)pending.remove(key)?.let {
                        ambiguousChannels.add(key)
                        emit(it,null,false,"SUPERSEDED_BY_BROADCAST")
                    }
                    if(message.payload.firstOrNull()==8)
                        ambiguousBroadcasts.add(requireNotNull(message.extendedId) to message.busChannel)
                    continue
                }
                val key=channel(message)?:continue
                val old=pending.remove(key)
                old?.let {
                    ambiguousChannels.add(key)
                    emit(it,null,false,"SUPERSEDED_BY_REQUEST")
                }
                val bytes=message.payload
                if(bytes.size in 2..4095&&bytes.all { it in 0..255 }&&
                    bytes[0]==8)
                    pending[key]=Pending(message,message.timestampSeconds,
                        key in ambiguousChannels || (key.extended to key.bus) in ambiguousBroadcasts)
            }else if(message.direction==CanTraceDirection.RX){
                val extended=message.extendedId?:continue
                val key=Channel(message.canId,extended,message.busChannel)
                val bytes=message.payload
                val p=pending[key]
                if(p==null){
                    // An unsolicited Mode 08 envelope can be a late reply or
                    // a trace that began mid-exchange. Neither establishes a
                    // fresh session boundary for a later physical request.
                    val physical=if(extended) message.canId and 0xffffff00.toInt()==0x18daf100 &&
                        (message.canId and 255) !in setOf(0xf1,0xfe,0xff)
                        else message.canId in 0x7e8..0x7ef
                    val mode08Envelope=bytes.firstOrNull()==0x48 ||
                        (bytes.firstOrNull()==0x7f&&bytes.getOrNull(1)==8)
                    if(physical&&mode08Envelope)ambiguousChannels.add(key)
                    continue
                }
                val time=message.timestampSeconds
                val previous=p.lastTime
                val ordered=time!=null&&previous!=null&&time.isFinite()&&previous.isFinite()&&previous>=0.0&&time>=previous
                val negative=bytes.size==3&&bytes[0]==0x7f&&bytes[1]==8&&bytes[2] in 1..255
                val positive=bytes.size in 2..4095&&bytes.all { it in 0..255 }&&
                    bytes[0]==0x48&&bytes[1]==p.request.payload[1]
                // A service-level NRC does not echo the TID. In particular,
                // an unanswered inventory or EVAP request may be its source.
                // A terminal response to an unrelated Mode 08 request clears
                // that request without creating a TID 02/03 observation.
                if(p.ambiguous||!ordered||(!negative&&!positive)){
                    emit(p,message,false,"UNCORRELATED_RESPONSE")
                    ambiguousChannels.add(key)
                    pending.remove(key)
                    continue
                }
                // The historical TID 02 CAN contract is documented. An
                // exact exchange can be acknowledged without claiming the
                // filter actually regenerated. TID 03 still has no verified
                // parameter layout, so preserve only its positive envelope.
                val reason = if (!positive || !p.target) null else if (p.request.payload[1] == 2) {
                    val result = ObdMode08Definition.classifyExchange(
                        p.request.payload.map(Int::toByte).toByteArray(), false,
                        bytes.map(Int::toByte).toByteArray())
                    if (result.outcome == "ACKNOWLEDGED") "TID_02_ACKNOWLEDGED"
                    else "TID_02_INVALID_WIRE_FORMAT"
                } else "POSITIVE_ENVELOPE_OBSERVED"
                emit(p,message,true,reason)
                if(negative&&bytes[2]==0x78)p.lastTime=time else pending.remove(key)
            }
        }
        pending.values.forEach { emit(it,null,false,"NO_FINAL_RESPONSE") }
        return rows
    }
}
