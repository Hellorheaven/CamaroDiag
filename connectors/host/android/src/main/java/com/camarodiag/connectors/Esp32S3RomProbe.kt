package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** ESP32-S3 ROM probe. Deliberately limited to SYNC and GET_SECURITY_INFO.
 * USB ownership and owner authorization are separate from ROM identification. */
object Esp32S3RomProbe {
    const val MAX_PACKET = 128
    const val CHIP_ID = 9
    data class SecurityInfo(val flags: Long, val flashCryptCount: Int,
                            val keyPurposes: List<Int>, val chipId: Long, val ecoVersion: Long)
    interface UsbRomLink : AutoCloseable {
        fun write(bytes: ByteArray, timeoutMs: Int)
        fun readByte(timeoutMs: Int): Int
    }
    private fun reject(message: String): Nothing = throw IOException(message)
    private fun le(bytes: ByteArray) = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    fun request(command: Int): ByteArray {
        val payload = when(command) {
            8 -> ByteArray(36) { 0x55 }.apply {
                this[0]=7;this[1]=7;this[2]=0x12;this[3]=0x20
            }
            0x14 -> ByteArray(0)
            else -> reject("ROM probe command not allowed")
        }
        return slip(ByteBuffer.allocate(8+payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(0.toByte()).put(command.toByte()).putShort(payload.size.toShort())
            .putInt(0).put(payload).array())
    }
    fun slip(raw: ByteArray): ByteArray {
        require(raw.size in 1..MAX_PACKET)
        val out=ArrayList<Byte>(raw.size+2)
        out.add(0xc0.toByte())
        for(b in raw) when(b.toInt() and 255){
            0xc0 -> {out.add(0xdb.toByte());out.add(0xdc.toByte())}
            0xdb -> {out.add(0xdb.toByte());out.add(0xdd.toByte())}
            else -> out.add(b)
        }
        out.add(0xc0.toByte())
        return out.toByteArray()
    }
    class Decoder {
        private var started=false
        private var escaped=false
        private var scanned=0
        private val packet=ArrayList<Byte>()
        fun feed(value:Int):ByteArray? {
            if(value !in 0..255 || ++scanned>2*MAX_PACKET+64) reject("Invalid or oversized ROM SLIP")
            if(value==0xc0){
                if(escaped) reject("Incomplete ROM escape")
                if(!started||packet.isEmpty()){started=true;return null}
                val result=packet.toByteArray()
                packet.clear();scanned=0
                return result
            }
            if(!started)return null
            if(escaped){
                packet.add(when(value){0xdc->0xc0.toByte();0xdd->0xdb.toByte();else->reject("Invalid ROM escape")})
                escaped=false
            }else if(value==0xdb)escaped=true else packet.add(value.toByte())
            if(packet.size>MAX_PACKET)reject("ROM packet too large")
            return null
        }
    }
    fun response(raw:ByteArray,command:Int,expectedData:Int):ByteArray{
        if(raw.size!=8+expectedData+4 || raw[0]!=1.toByte() || (raw[1].toInt() and 255)!=command ||
            le(raw).getShort(2).toInt()!=expectedData+4 ||
            raw[raw.size-4]!=0.toByte() || raw[raw.size-3]!=0.toByte()) reject("Invalid ROM response")
        return raw.copyOfRange(8,8+expectedData)
    }
    fun securityInfo(raw:ByteArray):SecurityInfo{
        val data=response(raw,0x14,20)
        val b=le(data)
        val info=SecurityInfo(b.int.toLong() and 0xffffffffL,b.get().toInt() and 255,
            List(7){b.get().toInt() and 255},b.int.toLong() and 0xffffffffL,b.int.toLong() and 0xffffffffL)
        if(info.chipId!=CHIP_ID.toLong()) reject("Not ESP32-S3")
        return info
    }
    fun probe(link:UsbRomLink):SecurityInfo=link.use{
        val decoder=Decoder()
        fun packet(deadline:Long):ByteArray{
            while(true){
                val remain=(deadline-System.nanoTime())/1_000_000
                if(remain<=0)reject("ROM response timeout")
                val value=link.readByte(minOf(remain,1000).toInt())
                if(value<0)reject("ROM disconnected")
                decoder.feed(value)?.let{return it}
            }
        }
        link.write(request(8),1000)
        val syncDeadline=System.nanoTime()+3_000_000_000L
        response(packet(syncDeadline),8,0)
        link.write(request(0x14),1000)
        val deadline=System.nanoTime()+3_000_000_000L
        repeat(8){
            val raw=packet(deadline)
            if(raw.size>1&&raw[1]==8.toByte())response(raw,8,0)
            else return@use securityInfo(raw)
        }
        reject("No ESP32-S3 security information")
    }
}
