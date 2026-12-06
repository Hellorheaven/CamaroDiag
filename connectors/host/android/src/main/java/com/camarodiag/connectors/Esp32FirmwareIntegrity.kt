package com.camarodiag.connectors

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.CRC32

/** CDI/1: USB maintenance only, no private keys, signatures or account checks. */
object Esp32FirmwareIntegrity {
    const val MAX_IMAGE_BYTES=16*1024*1024
    private const val BLOCK=1024
    private fun checkIo(ok:Boolean,message:String){if(!ok)throw IOException(message)}
    private fun little(b:ByteArray)=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun crc(b:ByteArray,n:Int)=CRC32().apply{update(b,0,n)}.value.toInt()
    fun checksum(record:String,filename:String):ByteArray {
        val text=record.removeSuffix("\n").removeSuffix("\r")
        checkIo(text.length==66+filename.length&&text[64]==' '&&
            text[65] in listOf(' ','*')&&text.substring(66)==filename&&
            !text.contains('\r')&&!text.contains('\n'),"Invalid SHA-256 sidecar")
        return parseSha256(text.substring(0,64))
    }
    fun parseSha256(hex:String):ByteArray {
        checkIo(hex.matches(Regex("[0-9a-fA-F]{64}")),"Invalid SHA-256")
        return ByteArray(32){hex.substring(2*it,2*it+2).toInt(16).toByte()}
    }
    fun readBounded(input:InputStream,maximum:Int):ByteArray=input.use{
        require(maximum in 1..MAX_IMAGE_BYTES)
        val out=java.io.ByteArrayOutputStream()
        val buffer=ByteArray(8192)
        while(true){
            val n=input.read(buffer)
            if(n<0)break
            checkIo(n>0&&n<=maximum-out.size(),"Firmware file exceeds bounds")
            out.write(buffer,0,n)
        }
        out.toByteArray()
    }
    internal fun frame(op:Int,id:Int,payload:ByteArray):ByteArray {
        require(op in 1..5&&id>0&&payload.size<=1032)
        val bytes=ByteBuffer.allocate(16+payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(byteArrayOf(67,68,73,1,op.toByte(),0)).putInt(id)
            .putShort(payload.size.toShort()).put(payload).array()
        little(bytes).putInt(bytes.size-4,crc(bytes,bytes.size-4))
        return bytes
    }
    internal fun ack(bytes:ByteArray,op:Int,id:Int,phase:Int,seq:Int,accepted:Int){
        checkIo(bytes.size==28,"Invalid CDI acknowledgement size")
        val b=little(bytes)
        checkIo(bytes.copyOfRange(0,4).contentEquals(byteArrayOf(67,68,73,1))&&
            (bytes[4].toInt() and 255)==(op or 128)&&bytes[5]==0.toByte()&&
            b.getInt(6)==id&&b.getShort(10).toInt()==12&&bytes[12]==0.toByte()&&
            bytes[13].toInt()==phase&&bytes[14]==0.toByte()&&bytes[15]==0.toByte()&&
            b.getInt(16)==seq&&b.getInt(20)==accepted&&b.getInt(24)==crc(bytes,24),
            "Firmware rejected or readback mismatch; do not reboot")
    }
    fun update(link:Esp32S3RomProbe.UsbRomLink,image:ByteArray,expected:ByteArray,
        confirm:()->Boolean,progress:(Int,Int)->Unit={_,_->})=link.use{
        checkIo(image.size in 24..MAX_IMAGE_BYTES&&image[0]==0xe9.toByte()&&
            image[12]==9.toByte()&&image[13]==0.toByte(),"Not an ESP32-S3 application")
        val snapshot=image.copyOf()
        val digest=MessageDigest.getInstance("SHA-256").digest(snapshot)
        checkIo(MessageDigest.isEqual(digest,expected),"Downloaded firmware SHA-256 mismatch")
        checkIo(confirm(),"Firmware update cancelled")
        var id=0;var seq=0;var offset=0
        fun request(op:Int,payload:ByteArray,phase:Int,blocks:Int,accepted:Int,timeout:Int){
            val deadline=System.nanoTime()+timeout*1_000_000L
            link.write(frame(op,++id,payload),1000)
            val reply=ByteArray(28){
                val remaining=(deadline-System.nanoTime())/1_000_000
                checkIo(remaining>0,"Firmware response timeout")
                val v=link.readByte(remaining.toInt())
                checkIo(v in 0..255,"USB disconnected")
                v.toByte()
            }
            ack(reply,op,id,phase,blocks,accepted)
        }
        request(1,ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(snapshot.size).put(digest).array(),1,0,0,120000)
        while(offset<snapshot.size){
            val n=minOf(BLOCK,snapshot.size-offset)
            val payload=ByteBuffer.allocate(8+n).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(seq).putInt(offset).put(snapshot,offset,n).array()
            request(2,payload,1,seq+1,offset+n,10000)
            seq++;offset+=n;progress(offset,snapshot.size)
        }
        request(3,ByteArray(0),2,seq,offset,120000)
        request(4,ByteArray(0),3,seq,offset,10000)
        // Partition selected. Physical restart and functional test are separate.
    }
}
