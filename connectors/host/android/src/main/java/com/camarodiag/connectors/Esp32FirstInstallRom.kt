package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/** ROM first installation, restricted to a verified blank ESP32-S3 profile.
 * No generic write-address API, RAM stub, eFuse access, or ECU transport. */
object Esp32FirstInstallRom {
    private const val BLOCK=1024
    interface QualifiedRomLink:Esp32S3RomProbe.UsbRomLink {
        fun inspection():Esp32FirstInstallPolicy.Device
        fun current():Boolean
        fun rebootAndVerify(timeoutMs:Int):ConnectorFirmwareUpdate.Identity
    }
    private fun requireIo(ok:Boolean,why:String){if(!ok)throw IOException(why)}
    private fun words(vararg n:Int)=ByteBuffer.allocate(n.size*4).order(ByteOrder.LITTLE_ENDIAN)
        .apply {n.forEach{putInt(it)}}.array()
    private fun encode(op:Int,data:ByteArray,checksum:Int):ByteArray{
        requireIo(op in setOf(8,0x14,0x0d,0x0b,0x13,9,10,2,3,4)&&data.size<=16+BLOCK,"Invalid ROM command")
        val raw=ByteBuffer.allocate(8+data.size).order(ByteOrder.LITTLE_ENDIAN).put(0.toByte())
            .put(op.toByte()).putShort(data.size.toShort()).putInt(checksum).put(data).array()
        val out=ArrayList<Byte>(raw.size+2)
        out.add(0xc0.toByte())
        for(b in raw)when(b.toInt() and 255){
            0xc0->{out.add(0xdb.toByte());out.add(0xdc.toByte())}
            0xdb->{out.add(0xdb.toByte());out.add(0xdd.toByte())}
            else->out.add(b)
        }
        out.add(0xc0.toByte());return out.toByteArray()
    }
    private class Protocol(val link:Esp32S3RomProbe.UsbRomLink,val check:()->Unit){
        private val decoder=Esp32S3RomProbe.Decoder()
        private var responseValue=0
        fun command(op:Int,data:ByteArray,expected:Int,timeoutMs:Int,checksum:Int=0,skipSync:Boolean=false):ByteArray{
            check();link.write(encode(op,data,checksum),1000)
            val deadline=System.nanoTime()+timeoutMs*1_000_000L
            repeat(if(skipSync)8 else 1){
                var packet:ByteArray?=null
                while(packet==null){
                    check()
                    val remaining=(deadline-System.nanoTime())/1_000_000
                    requireIo(remaining>0,"ROM timeout")
                    packet=decoder.feed(link.readByte(remaining.toInt()))
                }
                if(skipSync&&packet.size>1&&packet[1]==8.toByte())Esp32S3RomProbe.response(packet,8,0)
                else {
                    val b=Esp32S3RomProbe.response(packet,op,expected)
                    responseValue=ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
                    check();return b
                }
            }
            throw IOException("ROM command response missing")
        }
        fun identify():Esp32S3RomProbe.SecurityInfo{
            val sync=ByteArray(36){0x55}.apply{this[0]=7;this[1]=7;this[2]=0x12;this[3]=0x20}
            command(8,sync,0,3000)
            val b=ByteBuffer.wrap(command(0x14,ByteArray(0),20,3000,skipSync=true)).order(ByteOrder.LITTLE_ENDIAN)
            val info=Esp32S3RomProbe.SecurityInfo(b.int.toLong() and 0xffffffffL,b.get().toInt() and 255,
                List(7){b.get().toInt() and 255},b.int.toLong() and 0xffffffffL,b.int.toLong() and 0xffffffffL)
            requireIo(info.chipId==9L,"Unexpected ROM chip");return info
        }
        /** ESP32-S3 JEDEC RDID via SPI1, as defined by Espressif ROM. */
        fun flashCapacity():Int{
            command(0x0d,words(0,0),0,3000)
            val base=0x60002000;val usr=base+0x18;val usr2=base+0x20
            val miso=base+0x28;val w0=base+0x58;val trigger=1 shl 18
            fun read(address:Int):Int{command(10,words(address),0,3000);return responseValue}
            fun write(address:Int,value:Int){command(9,words(address,value,-1,0),0,3000)}
            val oldUsr=read(usr);val oldUsr2=read(usr2);val oldMiso=read(miso);val oldW0=read(w0)
            write(miso,23);write(usr,Int.MIN_VALUE or (1 shl 28));write(usr2,(7 shl 28) or 0x9f)
            write(w0,0);write(base,trigger)
            var done=false
            for(i in 0 until 10){if(read(base) and trigger==0){done=true;break}}
            requireIo(done,"SPI flash identification timeout")
            val id=read(w0)
            write(usr,oldUsr);write(usr2,oldUsr2);write(miso,oldMiso);write(w0,oldW0)
            val manufacturer=id and 255;val kind=(id ushr 8) and 255;val capacity=(id ushr 16) and 255
            requireIo(manufacturer in 1..254&&kind in 1..254&&capacity in 22..24,"Unsupported JEDEC flash capacity")
            return 1 shl capacity
        }
        fun attach(capacity:Int){
            command(0x0d,words(0,0),0,3000)
            command(0x0b,words(0,capacity,65536,4096,256,0xffff),0,3000)
        }
        fun md5(address:Int,size:Int):String{
            val hash=command(0x13,words(address,size,0,0),32,120000).toString(Charsets.US_ASCII)
            requireIo(hash.matches(Regex("[0-9a-fA-F]{32}")),"Invalid ROM readback hash")
            return hash.lowercase(java.util.Locale.ROOT)
        }
        fun segment(s:Esp32FirstInstallPolicy.Segment,progress:(Int)->Unit){
            val size=s.data.size;val count=(size+BLOCK-1)/BLOCK
            command(2,words(count*BLOCK,count,BLOCK,s.address,0),0,120000)
            repeat(count){seq->
                val off=seq*BLOCK;val n=minOf(BLOCK,size-off)
                val payload=ByteArray(16+BLOCK){0xff.toByte()}
                words(BLOCK,seq,0,0).copyInto(payload)
                s.data.copyInto(payload,16,off,off+n)
                var checksum=0xef
                for(i in 16 until payload.size)checksum=checksum xor (payload[i].toInt() and 255)
                command(3,payload,0,10000,checksum);progress(n)
            }
        }
        fun finish(){command(4,words(1),0,3000)}
    }
    private fun hex(b:ByteArray)=b.joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
    private fun md5(data:ByteArray)=hex(MessageDigest.getInstance("MD5").digest(data))
    private fun blank(size:Int):String{
        val hash=MessageDigest.getInstance("MD5")
        val bytes=ByteArray(4096){0xff.toByte()};var left=size
        while(left>0){val n=minOf(left,bytes.size);hash.update(bytes,0,n);left-=n}
        return hex(hash.digest())
    }
    // Expected entire flash after programming a previously blank board.
    // Include all unwritten gaps, erase padding and remaining sectors.
    internal fun expectedFlashMd5(size:Int,segments:List<Esp32FirstInstallPolicy.Segment>):String{
        val hash=MessageDigest.getInstance("MD5")
        val blank=ByteArray(4096){0xff.toByte()}
        var at=0
        fun gap(until:Int){
            requireIo(until in at..size,"Invalid flash verification region")
            while(at<until){val n=minOf(until-at,blank.size);hash.update(blank,0,n);at+=n}
        }
        for(s in segments.sortedBy{it.address}){
            gap(s.address)
            requireIo(s.data.size in 1..(size-at),"Invalid flash verification segment")
            hash.update(s.data);at+=s.data.size
        }
        gap(size)
        return hex(hash.digest())
    }
    data class IntegrityImage(val segment:Esp32FirstInstallPolicy.Segment,val expectedSha256:ByteArray)
    /** Keyless ROM install; expected digests come from the official release.
     * Caller must retain live owner admission and independently measure capacity. */
    fun installIntegrity(link:Esp32S3RomProbe.UsbRomLink,measuredCapacity:Int,
        images:List<IntegrityImage>,current:()->Boolean,confirm:()->Boolean,
        progress:(Int,Int)->Unit={_,_->})=link.use{
        requireIo(current()&&images.size==4,"Owner admission or image set unavailable")
        val segments=images.map{image->
            requireIo(image.segment.data.size in 1..Esp32FirstInstallPolicy.MAX_FLASH,"Invalid image size")
            val data=image.segment.data.copyOf()
            requireIo(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(data),
                image.expectedSha256),"Downloaded firmware SHA-256 mismatch")
            Esp32FirstInstallPolicy.Segment(image.segment.address,data)
        }
        Esp32FirstInstallPolicy.imageLayout(measuredCapacity,segments)
        val check={requireIo(current(),"Owner or exclusive USB admission lost")}
        val protocol=Protocol(link,check)
        val info=protocol.identify()
        requireIo(info.flags==0L&&info.flashCryptCount==0,"Unsupported ROM security profile")
        requireIo(protocol.flashCapacity()==measuredCapacity,"Detected flash capacity does not match image profile")
        protocol.attach(measuredCapacity)
        requireIo(protocol.md5(0,measuredCapacity)==blank(measuredCapacity),"Flash is not blank")
        requireIo(confirm(),"First install cancelled");check()
        val total=segments.sumOf{it.data.size};var done=0
        for(index in listOf(1,2,3,0)){
            check();val segment=segments[index]
            protocol.segment(segment){n->done+=n;progress(done,total)}
            requireIo(protocol.md5(segment.address,segment.data.size)==md5(segment.data),
                "ROM flash readback mismatch; do not boot")
        }
        requireIo(protocol.md5(0,measuredCapacity)==expectedFlashMd5(measuredCapacity,segments),
            "Unexpected bytes in flash; recovery required")
        protocol.finish();check()
        // Verified readback only. The operator may reboot manually.
    }
    fun install(link:QualifiedRomLink,permit:Esp32FirstInstallPolicy.Permit,signature:ByteArray,
        publisher:RSAPublicKey,now:()->Long,owner:()->Boolean,consumeNonce:(ByteArray)->Boolean,
        confirm:()->Boolean,progress:(Int,Int)->Unit={_,_->}):ConnectorFirmwareUpdate.Identity=link.use{
        val d=link.inspection()
        val verified=Esp32FirstInstallPolicy.verify(permit,signature,publisher,d,now(),owner)
        val check={
            requireIo(now() in permit.issued until permit.expires&&owner()&&link.current(),"Owner or USB admission lost")
        }
        val protocol=Protocol(link,check)
        val info=protocol.identify()
        requireIo(info.ecoVersion==d.revision.toLong()&&info.flashCryptCount==0&&info.flags==0L,"Unsupported blank ROM security profile")
        protocol.attach(d.flashBytes)
        requireIo(protocol.md5(0,d.flashBytes)==blank(d.flashBytes),"Flash is not blank")
        requireIo(confirm(),"First install cancelled")
        val segments=verified.consume(now(),owner,{link.inspection()},consumeNonce)
        val digest=MessageDigest.getInstance("SHA-256").digest(segments[3].data)
        val total=segments.sumOf{it.data.size};var done=0
        for(index in listOf(1,2,3,0)){
            check()
            val segment=segments[index]
            protocol.segment(segment){n->done+=n;progress(done,total)}
            requireIo(protocol.md5(segment.address,segment.data.size)==md5(segment.data),"ROM readback mismatch")
        }
        // Recheck all flash, not just the four payloads, before allowing boot.
        requireIo(protocol.md5(0,d.flashBytes)==expectedFlashMd5(d.flashBytes,segments),
            "Unexpected bytes outside signed firmware regions; recovery required")
        protocol.finish();check()
        val fresh=link.rebootAndVerify(60000)
        requireIo(fresh.board.contentEquals(d.board)&&fresh.version==permit.version&&MessageDigest.isEqual(fresh.digest,digest),
            "First-install post-reboot identity mismatch")
        fresh
    }
}
