package com.camarodiag.gen5.ui

/**
 * CDVCI/1 is an original synthetic CAN-frame RPC, not an OEM wire protocol.
 * Every request has one bounded response; no asynchronous bus traffic.
 */
internal class OwnerVciSimulator(private val diesel:Boolean,private val bus:OwnerSimBus){
    private var identified=false
    private var channel:OwnerSlcanSimulator?=null
    private var extended=false
    private var sequence=0L
    init{require(bus==OwnerSimBus.AUTO||bus.elmProtocol?.let{it in 6..9}==true)}

    private fun process(raw:String,p:OwnerSimParameters):String{
        if(raw=="HELLO"){
            identified=true
            return "OK CDVCI/1 SYNTHETIC CAN"
        }
        if(!identified)return "ERR_HELLO_REQUIRED"
        if(raw=="CAPS")return "OK CLASSIC_CAN ISO_TP_READ FRAME_BATCH NO_HARDWARE"
        if(raw=="STATUS")return "OK "+(if(channel==null)"CLOSED" else "OPEN")+" SEQUENCE=$sequence"
        if(raw=="CLOSE"){
            if(channel==null)return "ERR_CHANNEL_NOT_OPEN"
            channel=null
            return "OK"
        }
        val open=Regex("OPEN (11|29) (250000|500000)").matchEntire(raw)
        if(open!=null){
            if(channel!=null)return "ERR_CHANNEL_IN_USE"
            val bits=open.groupValues[1]=="29"
            val rate=open.groupValues[2]=="500000"
            val protocol=if(rate){if(bits)7 else 6}else{if(bits)9 else 8}
            if(!bus.accepts(protocol))return "ERR_INVALID_CONFIGURATION"
            val engine=OwnerSlcanSimulator(diesel,OwnerSimBus.entries.single{it.elmProtocol==protocol})
            if(engine.exchange(if(rate)"S6" else "S5",p)!="\r"||engine.exchange("O",p)!="\r")
                return "ERR_FAILED"
            extended=bits;channel=engine
            return "OK"
        }
        val frame=Regex("FRAME ([tT][0-9A-Fa-f]{5,25})").matchEntire(raw)?.groupValues?.get(1)
            ?:return "ERR_INVALID_COMMAND"
        val engine=channel?:return "ERR_CHANNEL_NOT_OPEN"
        if((frame[0]=='T')!=extended)return "ERR_INVALID_CONFIGURATION"
        val reply=engine.exchange(frame,p)
        sequence++
        if(reply=="\u0007")return "ERR_FRAME_REFUSED"
        val ack=if(extended)"Z\r" else "z\r"
        if(!reply.startsWith(ack)||!reply.endsWith("\r")){channel=null;return "ERR_FAILED"}
        val frames=reply.removePrefix(ack).split('\r').filter{it.isNotEmpty()}
        if(frames.size>64||frames.any{!it.matches(Regex("[tT][0-9A-F]{5,25}"))}){
            channel=null;return "ERR_FAILED"
        }
        return "OK FRAME "+sequence+" "+frames.size+(if(frames.isEmpty())"" else " "+frames.joinToString(" "))
    }
    fun exchange(raw:String,p:OwnerSimParameters):String{
        if(raw.length !in 1..512||raw.any{it.code !in 32..126}||!p.valid())return "ERR_INVALID_COMMAND\r>"
        return process(raw,p)+"\r>"
    }
    companion object{
        fun observedPdu(raw:String):String?{
            if(!raw.startsWith("FRAME "))return null
            return OwnerSlcanSimulator.observedPdu(raw.removePrefix("FRAME "))
        }
    }
}
