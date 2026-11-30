package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.zip.CRC32

/** Simulated memory only. No hardware, Firebase or production secrets. */
object Esp32FirmwareIntegrityTest {
    private fun le(bytes:ByteArray)=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private fun digest(bytes:ByteArray,algorithm:String="SHA-256")=MessageDigest.getInstance(algorithm).digest(bytes)
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
    private fun reject(action:()->Unit){try{action();error("Expected rejection")}catch(_:IOException){}}
    private fun image(size:Int)=ByteArray(size){0x42}.apply{this[0]=0xe9.toByte();this[3]=0x20;this[12]=9;this[13]=0}
    private fun components():Map<String,ByteArray>{
        val table=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply{
            put(0xaa.toByte());put(0x50.toByte());put(0.toByte());put(0x10.toByte());putInt(0x10000);putInt(0x140000)
        }.array()
        val files=mapOf("bootloader.bin" to image(128),"partitions.bin" to table,
            "boot_app0.bin" to ByteArray(32),"firmware.bin" to image(1025))
        return files+files.map{(name,data)->"$name.sha256" to (hex(digest(data))+"  $name\n").toByteArray()}.toMap()
    }
    private class RomPeer(val wrongCapacity:Boolean=false,val corrupt:Boolean=false):Esp32S3RomProbe.UsbRomLink{
        private val memory=ByteArray(4194304){0xff.toByte()}
        private val registers=mutableMapOf<Int,Int>()
        private val rx=ArrayDeque<Int>()
        private var address=0;private var block=0;private var sequence=0
        var writes=0;private set
        var finished=false;private set
        var closed=false;private set
        private fun request(frame:ByteArray):ByteArray{
            check(frame.first()==0xc0.toByte()&&frame.last()==0xc0.toByte())
            val out=ArrayList<Byte>()
            var i=1
            while(i<frame.lastIndex){
                var b=frame[i++].toInt() and 255
                if(b==0xdb){
                    b=when(frame[i++].toInt() and 255){0xdc->0xc0;0xdd->0xdb;else->error("escape")}
                }
                out.add(b.toByte())
            }
            return out.toByteArray()
        }
        override fun write(bytes:ByteArray,timeoutMs:Int){
            check(!closed&&timeoutMs>0)
            val raw=request(bytes);val h=le(raw)
            val op=raw[1].toInt() and 255
            check(raw[0]==0.toByte()&&h.getShort(2).toInt()==raw.size-8)
            val data=le(raw.copyOfRange(8,raw.size))
            var value=0;var payload=ByteArray(0)
            when(op){
                8->check(raw.size==44)
                0x14->{payload=ByteArray(20);le(payload).putInt(12,9).putInt(16,3)}
                0x0d->check(data.remaining()==8)
                0x0b->check(data.getInt(4)==memory.size)
                9->{
                    val register=data.int;val v=data.int;check(data.int==-1&&data.int==0)
                    check(register in listOf(0x60002000,0x60002018,0x60002020,0x60002028,0x60002058))
                    registers[register]=v
                    if(register==0x60002000){
                        check(v==1 shl 18);registers[register]=0
                        registers[0x60002058]=if(wrongCapacity)0x1740ef else 0x1640ef
                    }
                }
                10->value=registers[data.int]?:0
                0x13->{
                    val start=data.int;val count=data.int
                    val hash=hex(digest(memory.copyOfRange(start,start+count),"MD5"))
                    payload=(if(corrupt&&writes>0)(if(hash[0]=='0')"1" else "0")+hash.substring(1) else hash).toByteArray()
                }
                2->{
                    val length=data.int;val blocks=data.int;block=data.int;address=data.int;sequence=0
                    check(length==blocks*block&&block==1024&&data.int==0)
                    memory.fill(0xff.toByte(),address,address+length);writes++
                }
                3->{
                    check(data.int==block&&data.int==sequence++&&data.int==0&&data.int==0)
                    val chunk=ByteArray(block);data.get(chunk)
                    var checksum=0xef;chunk.forEach{checksum=checksum xor (it.toInt() and 255)}
                    check(h.getInt(4)==checksum)
                    chunk.copyInto(memory,address+(sequence-1)*block);writes++
                }
                4->{check(data.int==1);finished=true}
                else->error("Unexpected ROM opcode $op")
            }
            val response=ByteArray(12+payload.size)
            response[0]=1;response[1]=op.toByte()
            le(response).putShort(2,(payload.size+4).toShort()).putInt(4,value)
            payload.copyInto(response,8)
            Esp32S3RomProbe.slip(response).forEach{rx.addLast(it.toInt() and 255)}
        }
        override fun readByte(timeoutMs:Int)=if(rx.isEmpty())-1 else rx.removeFirst()
        override fun close(){closed=true}
    }
    private class OtaPeer(val corrupt:Boolean=false,val badAck:Boolean=false):Esp32S3RomProbe.UsbRomLink{
        private val rx=ArrayDeque<Int>()
        private val flash=java.io.ByteArrayOutputStream()
        private var expected=ByteArray(0)
        private var size=0;private var sequence=0;private var phase=0;private var id=0
        var activated=false;private set
        var closed=false;private set
        var writes=0;private set
        override fun write(bytes:ByteArray,timeoutMs:Int){
            check(!closed&&timeoutMs>0&&bytes.copyOfRange(0,4).contentEquals(byteArrayOf(67,68,73,1)))
            val h=le(bytes);val op=bytes[4].toInt() and 255
            check(h.getInt(6)==++id&&h.getShort(10).toInt()==bytes.size-16)
            check(CRC32().apply{update(bytes,0,bytes.size-4)}.value.toInt()==h.getInt(bytes.size-4))
            val body=le(bytes.copyOfRange(12,bytes.size-4))
            var result=0;writes++
            when(op){
                1->{size=body.int;expected=ByteArray(32);body.get(expected);phase=1}
                2->{check(body.int==sequence++&&body.int==flash.size());val data=ByteArray(body.remaining());body.get(data);flash.write(data)}
                3->{
                    val data=flash.toByteArray()
                    if(corrupt)data[0]=(data[0].toInt() xor 1).toByte()
                    if(size==data.size&&digest(data).contentEquals(expected))phase=2 else{phase=5;result=12}
                }
                4->{check(phase==2);phase=3;activated=true}
                else->error("Unexpected CDI operation")
            }
            val ack=ByteArray(28);ack[0]=67;ack[1]=68;ack[2]=73;ack[3]=1;ack[4]=(op or 128).toByte()
            le(ack).putInt(6,id).putShort(10,12.toShort())
            ack[12]=result.toByte();ack[13]=phase.toByte()
            le(ack).putInt(16,sequence).putInt(20,flash.size()).putInt(24,CRC32().apply{update(ack,0,24)}.value.toInt())
            if(badAck)ack[27]=(ack[27].toInt() xor 1).toByte()
            ack.forEach{rx.addLast(it.toInt() and 255)}
        }
        override fun readByte(timeoutMs:Int)=if(rx.isEmpty())-1 else rx.removeFirst()
        override fun close(){closed=true}
    }
    @JvmStatic fun main(args:Array<String>){
        val files=components()
        val bundle=Esp32FirstInstallFiles.load{files.getValue(it).inputStream()}
        check(bundle.capacity==4194304&&bundle.images.size==4)
        fun install(peer:RomPeer,owner:Boolean=true,confirm:Boolean=true)=Esp32FirstInstallRom.installIntegrity(
            peer,bundle.capacity,bundle.images,{owner},{confirm})
        val good=RomPeer();install(good);check(good.closed&&good.finished&&good.writes>0)
        val wrong=RomPeer(wrongCapacity=true);reject{install(wrong)};check(wrong.closed&&wrong.writes==0)
        val denied=RomPeer();reject{install(denied,false)};check(denied.closed&&denied.writes==0)
        val cancelled=RomPeer();reject{install(cancelled,true,false)};check(cancelled.closed&&cancelled.writes==0)
        val corrupt=RomPeer(corrupt=true);reject{install(corrupt)};check(corrupt.closed&&!corrupt.finished)
        val image=image(1025);val hash=digest(image)
        val ota=OtaPeer();Esp32FirmwareIntegrity.update(ota,image,hash,{true});check(ota.closed&&ota.activated)
        val bad=OtaPeer(corrupt=true);reject{Esp32FirmwareIntegrity.update(bad,image,hash,{true})};check(bad.closed&&!bad.activated)
        val invalid=OtaPeer();reject{Esp32FirmwareIntegrity.update(invalid,image,ByteArray(32),{true})};check(invalid.closed&&invalid.writes==0)
        val ack=OtaPeer(badAck=true);reject{Esp32FirmwareIntegrity.update(ack,image,hash,{true})};check(ack.closed&&!ack.activated)
        println("Kotlin keyless ROM and OTA readback fixtures passed")
    }
}
