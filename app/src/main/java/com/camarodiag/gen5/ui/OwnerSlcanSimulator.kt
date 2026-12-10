package com.camarodiag.gen5.ui

import java.util.Locale

/**
 * Synthetic LAWICEL ASCII subset. No USB, serial device, real CAN, RTR,
 * hardware identity or physical ISO-TP timing. Only bounded OBD reads.
 */
internal class OwnerSlcanSimulator(private val diesel:Boolean,private val bus:OwnerSimBus){
    private data class Frame(val extended:Boolean,val id:String,val bytes:List<Int>)
    private data class Pending(val source:String,val bytes:List<Int>,val expires:Long)
    private var rate=0
    private var opened=false
    private val pending=mutableMapOf<String,Pending>()
    init{require(bus==OwnerSimBus.AUTO||bus.elmProtocol?.let{it in 6..9}==true)}
    private val bell="\u0007"
    private fun ack(extended:Boolean)=if(extended)"Z\r" else "z\r"
    private fun hex(bytes:List<Int>)=bytes.joinToString(""){"%02X".format(Locale.ROOT,it)}
    private fun render(source:String,bytes:List<Int>,extended:Boolean)=
        (if(extended)"T" else "t")+(if(extended)source else source.takeLast(3))+bytes.size.toString()+hex(bytes)+"\r"
    private fun protocol(extended:Boolean)=when(rate){
        250000->if(extended)9 else 8
        500000->if(extended)7 else 6
        else->0
    }
    private fun frame(raw:String):Frame?{
        val extended=raw.startsWith("T")
        if(!extended&&!raw.startsWith("t"))return null
        val width=if(extended)8 else 3
        if(raw.length<width+2)return null
        val id=raw.substring(1,1+width)
        if(!id.matches(Regex("[0-9A-Fa-f]+")))return null
        if(id.toLong(16)>(if(extended)0x1FFFFFFFL else 0x7FFL))return null
        val dlc=raw[width+1].digitToIntOrNull()?:return null
        if(dlc !in 1..8||raw.length!=width+2+dlc*2)return null
        val data=raw.substring(width+2)
        if(!data.matches(Regex("[0-9A-Fa-f]+")))return null
        return Frame(extended,id.uppercase(Locale.ROOT).padStart(8,'0'),data.chunked(2).map{it.toInt(16)})
    }
    private fun flowKey(source:String)=when(source){
        "000007E8"->"000007E0";"000007E9"->"000007E1"
        "18DAF110"->"18DA10F1";"18DAF111"->"18DA11F1"
        else->error("unexpected synthetic source")
    }
    private fun transfer(f:Frame,p:OwnerSimParameters):String{
        val selected=protocol(f.extended)
        if(!bus.accepts(selected))return bell
        val now=System.nanoTime()
        pending.entries.removeAll{now-it.value.expires>=0}
        if(f.bytes.first()==0x30){
            // Deliberately only CTS, BS=0, STmin=0. Other flow control is
            // rejected instead of pretending to model physical timing.
            if(f.bytes.size<3||f.bytes[1]!=0||f.bytes[2]!=0)return bell
            val record=pending.remove(f.id)?:return bell
            if(p.fault!=OwnerSimFault.NONE)return bell
            return ack(f.extended)+record.bytes.chunked(7).mapIndexed{i,chunk->
                render(record.source,listOf(0x20 or ((i+1) and 15))+chunk,f.extended)
            }.joinToString("")
        }
        if(pending.isNotEmpty())return bell
        val length=f.bytes.first()
        if(length !in 1..7||length>=f.bytes.size)return bell
        val pdu=hex(f.bytes.subList(1,1+length))
        val cdpt=OwnerJ2534Simulator(diesel,OwnerSimBus.entries.single{it.elmProtocol==selected})
        fun cmd(s:String)=cdpt.exchange(s,p).removeSuffix("\r>")
        val ecm=if(f.extended)"18DAF110" else "000007E8"
        val tcm=if(f.extended)"18DAF111" else "000007E9"
        for(command in listOf("OPEN","CONNECT 6 "+(if(f.extended)29 else 11)+" "+rate,"FILTER "+ecm,"FILTER "+tcm"))
            if(cmd(command)!="OK")return bell
        if(cmd("WRITE "+f.id+" "+pdu)!="OK")return bell
        val response=StringBuilder(ack(f.extended))
        repeat(2){
            val result=cmd("READ")
            if(result=="ERR_BUFFER_EMPTY")return response.toString()
            val parts=result.split(' ')
            if(parts.size!=3||parts[0]!="OK"||parts[1] !in setOf(ecm,tcm))return bell
            val bytes=parts[2].chunked(2).map{it.toInt(16)}
            if(bytes.size<=7)response.append(render(parts[1],listOf(bytes.size)+bytes,f.extended))
            else{
                response.append(render(parts[1],listOf(0x10 or (bytes.size shr 8),bytes.size and 255)+bytes.take(6),f.extended))
                pending[flowKey(parts[1])]=Pending(parts[1],bytes.drop(6),now+5_000_000_000L)
            }
        }
        return response.toString()
    }
    fun exchange(raw:String,p:OwnerSimParameters):String{
        if(raw.length !in 1..26||raw.any{it.code !in 32..126}||!p.valid())return bell
        when(raw){
            "V"->return "V0000\r" // explicitly synthetic zero version
            "F"->return if(opened)"F00\r" else bell // no hardware status measurement
            "C"->{if(!opened)return bell;opened=false;pending.clear();return "\r"}
            "S5","S6"->{
                if(opened)return bell
                val candidate=if(raw=="S5")250000 else 500000
                if(bus.elmProtocol?.let{(it in 6..7)!=(candidate==500000)}==true)return bell
                rate=candidate;return "\r"
            }
            "O"->{if(opened||rate==0)return bell;opened=true;return "\r"}
        }
        if(!opened)return bell
        return frame(raw)?.let{transfer(it,p)}?:bell
    }
    companion object{
        // Observations only, including unsupported active request prefixes.
        fun observedPdu(raw:String):String?{
            val width=when(raw.firstOrNull()){'t'->3;'T'->8;else->return null}
            if(raw.length<width+4)return null
            val dlc=raw[width+1].digitToIntOrNull()?:return null
            if(dlc !in 2..8||raw.length!=width+2+dlc*2)return null
            val id=raw.substring(1,width+1)
            val data=raw.substring(width+2)
            if(!id.matches(Regex("[0-9A-Fa-f]+"))||!data.matches(Regex("[0-9A-Fa-f]+")))return null
            if(id.toLong(16)>(if(width==8)0x1FFFFFFFL else 0x7FFL))return null
            val length=data.take(2).toInt(16)
            if(length !in 1..7||length>=dlc)return null
            return data.substring(2,2+length*2).uppercase(Locale.ROOT)
        }
    }
}
