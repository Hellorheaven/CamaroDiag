package com.camarodiag.gen5.data.obd

/** Standard read-only operating context accompanying a fuel survey.
 * These PIDs are optional and independently qualified by the physical
 * responder. Sequential reads are not a synchronized engine trace. */
object LfxFuelOperatingContext {
    const val FUEL_SYSTEM = 0x03
    const val LOAD = 0x04
    const val COOLANT = 0x05
    const val RPM = 0x0C
    val PIDS = listOf(FUEL_SYSTEM,LOAD,COOLANT,RPM)
    fun width(pid:Int):Int? = when(pid){
        FUEL_SYSTEM,RPM->2
        LOAD,COOLANT->1
        else->null
    }
    fun valid(pid:Int,bytes:List<Int>):Boolean =
        width(pid)==bytes.size && bytes.all{it in 0..255}
    /** A pinned J2534 channel returns one complete compact Mode 01 PDU.
     * Reject extra frames, padding, NRCs, malformed or wrong-PID payloads. */
    fun parsePinnedReply(pid:Int,raw:String):List<Int>? {
        val width=width(pid)?:return null
        if(raw.length!=2*(width+2)||!raw.matches(Regex("[0-9A-Fa-f]+")))return null
        val pdu=raw.chunked(2).map{it.toInt(16)}
        if(pdu[0]!=0x41||pdu[1]!=pid)return null
        return pdu.drop(2).takeIf{valid(pid,it)}
    }
    enum class Loop { NOT_REPORTED, OPEN_WARMUP, CLOSED_FEEDBACK,
        OPEN_LOAD_OR_DECELERATION, OPEN_SYSTEM_FAULT, CLOSED_FEEDBACK_FAULT, RESERVED }
    fun loop(raw:Int):Loop {
        require(raw in 0..255)
        return when(raw){
            0->Loop.NOT_REPORTED
            1->Loop.OPEN_WARMUP
            2->Loop.CLOSED_FEEDBACK
            4->Loop.OPEN_LOAD_OR_DECELERATION
            8->Loop.OPEN_SYSTEM_FAULT
            16->Loop.CLOSED_FEEDBACK_FAULT
            else->Loop.RESERVED
        }
    }
}
