package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Host half of CDA/1, the mutually authenticated firmware-only USB channel.
 * The caller supplies a separately provisioned per-board credential. Neither a
 * Firebase ID token nor the public publisher signing key is a USB credential.
 * All failures poison the session; no frame scanning, retry or transport fallback.
 */
object Esp32FirmwareUsbAuth {
    private const val MAX_FRAME=1048
    private const val HEADER=12
    private const val TAG=32
    private const val IDENTITY=57
    private fun requireIo(ok:Boolean,why:String){if(!ok)throw IOException(why)}
    private fun nonzero(b:ByteArray)=b.any{it!=0.toByte()}
    private fun prefix(kind:Int)=byteArrayOf(0x43,0x44,0x41,kind.toByte())
    private fun little(b:ByteArray)=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun mac(key:ByteArray,bytes:ByteArray):ByteArray=
        Mac.getInstance("HmacSHA256").apply{init(SecretKeySpec(key,"HmacSHA256"))}.doFinal(bytes)
    private fun tagged(key:ByteArray,domain:Char,transcript:ByteArray)=
        mac(key,"CDA1MAC".toByteArray(Charsets.US_ASCII)+byteArrayOf(domain.code.toByte())+transcript)
    private fun checkPrefix(bytes:ByteArray,kind:Int)=bytes.size>=4&&
        bytes.copyOfRange(0,4).contentEquals(prefix(kind))
    private fun readExact(link:Esp32S3RomProbe.UsbRomLink,size:Int,deadline:Long,current:()->Boolean):ByteArray{
        requireIo(size in 1..(HEADER+MAX_FRAME+TAG),"USB authentication read bounds")
        return ByteArray(size){
            requireIo(current(),"USB authentication revoked")
            val left=(deadline-System.nanoTime())/1_000_000L
            requireIo(left>0,"USB authentication deadline")
            val b=link.readByte(minOf(left,120000).toInt())
            requireIo(b in 0..255,"USB authentication disconnected")
            b.toByte()
        }.also{requireIo(current(),"USB authentication revoked")}
    }
    private fun remainingMs(end:Long,current:()->Boolean):Int{
        requireIo(current(),"USB authentication revoked")
        val left=(end-System.nanoTime())/1_000_000L
        requireIo(left>0,"USB authentication deadline")
        return minOf(left,120000).toInt()
    }
    private fun deadline(timeoutMs:Int):Long{
        requireIo(timeoutMs in 1..120000,"USB authentication timeout bounds")
        return System.nanoTime()+timeoutMs*1_000_000L
    }
    private fun validFrame(frame:ByteArray,ack:Boolean):Boolean{
        if(frame.size !in 16..MAX_FRAME||frame[0]!=0x43.toByte()||frame[1]!=0x44.toByte()||
            frame[2]!=0x55.toByte()||frame[3]!=1.toByte()||frame[5]!=0.toByte())return false
        val op=frame[4].toInt() and 255
        val b=little(frame)
        val size=b.getShort(10).toInt() and 0xffff
        val crc=CRC32().apply{update(frame,0,frame.size-4)}.value.toInt()
        return (op and 0x7f) in 1..5 && ((op and 128)!=0)==ack &&
            b.getInt(6)!=0 && size<=1032 && frame.size==16+size && b.getInt(frame.size-4)==crc
    }
    class Session internal constructor(private val link:Esp32S3RomProbe.UsbRomLink,
        private val sessionKey:ByteArray,private val observed:ConnectorFirmwareUpdate.Admission,
        private val current:()->Boolean):AutoCloseable{
        private var sent=0L
        private var received=0L
        private var closed=false
        @Synchronized fun admission():ConnectorFirmwareUpdate.Admission{
            requireIo(!closed&&current(),"USB authentication revoked")
            return ConnectorFirmwareUpdate.Admission(
                observed.identity.copy(board=observed.identity.board.copyOf(),digest=observed.identity.digest.copyOf()),
                observed.nonce.copyOf(),observed.capacity)
        }
        @Synchronized fun exchange(frame:ByteArray,timeoutMs:Int):ByteArray{
            try{
                requireIo(!closed&&current()&&validFrame(frame,false)&&sent<0xffffffffL&&received<0xffffffffL,
                    "Invalid authenticated CDU request")
                val end=deadline(timeoutMs)
                val header=ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN)
                    .put(prefix(5)).put(1.toByte()).put(0.toByte()).putInt((sent+1).toInt())
                    .putShort(frame.size.toShort()).array()
                val authenticated=header+frame
                link.write(authenticated+mac(sessionKey,authenticated),remainingMs(end,current))
                sent++
                val incoming=readExact(link,HEADER,end,current)
                val b=little(incoming)
                val n=b.getShort(10).toInt() and 0xffff
                requireIo(checkPrefix(incoming,5)&&incoming[4]==2.toByte()&&incoming[5]==0.toByte()&&
                    (b.getInt(6).toLong() and 0xffffffffL)==received+1&&n in 16..MAX_FRAME,
                    "Invalid authenticated CDU response header")
                val response=readExact(link,n,end,current)
                val tag=readExact(link,TAG,end,current)
                requireIo(MessageDigest.isEqual(mac(sessionKey,incoming+response),tag)&&validFrame(response,true),
                    "Invalid authenticated CDU response")
                received++
                return response
            }catch(failure:Throwable){close();throw failure}
        }
        @Synchronized override fun close(){
            if(closed)return
            closed=true;sessionKey.fill(0)
            link.close()
        }
    }
    fun authenticate(link:Esp32S3RomProbe.UsbRomLink,credential:ByteArray,expectedBoard:ByteArray,
        current:()->Boolean,random:SecureRandom=SecureRandom(),timeoutMs:Int=10000):Session{
        val key=credential.copyOf()
        var sessionKey:ByteArray?=null
        try{
            val board=expectedBoard.copyOf()
            requireIo(key.size==32&&nonzero(key)&&board.size==16&&nonzero(board)&&current(),
                "Independent USB credential and expected board required")
            val hostNonce=ByteArray(32).also(random::nextBytes)
            requireIo(nonzero(hostNonce),"Invalid host challenge")
            val end=deadline(timeoutMs)
            link.write(prefix(1)+hostNonce,remainingMs(end,current))
            val challenge=readExact(link,4+IDENTITY+64,end,current)
            requireIo(checkPrefix(challenge,2),"Invalid device challenge")
            val identity=challenge.copyOfRange(4,4+IDENTITY)
            val peerNonce=challenge.copyOfRange(4+IDENTITY,4+IDENTITY+32)
            val observedBoard=identity.copyOfRange(0,16)
            val digest=identity.copyOfRange(20,52)
            val version=little(identity).getInt(16)
            val capacity=little(identity).getInt(52)
            requireIo(MessageDigest.isEqual(board,observedBoard)&&version>0&&nonzero(digest)&&
                capacity in 1..ConnectorFirmwareUpdate.MAX_IMAGE_BYTES&&identity[56]==1.toByte()&&
                nonzero(peerNonce)&&!MessageDigest.isEqual(hostNonce,peerNonce),"Invalid connector identity or challenge")
            val transcript=hostNonce+identity+peerNonce
            requireIo(MessageDigest.isEqual(tagged(key,'D',transcript),challenge.copyOfRange(challenge.size-TAG,challenge.size)),
                "Connector authentication failed")
            val derived=tagged(key,'K',transcript)
            sessionKey=derived
            requireIo(nonzero(derived),"Invalid USB session key")
            requireIo(current(),"USB authentication revoked")
            link.write(prefix(3)+tagged(key,'H',transcript),remainingMs(end,current))
            val ready=readExact(link,36,end,current)
            requireIo(checkPrefix(ready,4)&&MessageDigest.isEqual(tagged(derived,'R',transcript),ready.copyOfRange(4,36)),
                "Connector authentication confirmation failed")
            remainingMs(end,current)
            val admission=ConnectorFirmwareUpdate.Admission(
                ConnectorFirmwareUpdate.Identity(observedBoard,version,digest),peerNonce,capacity)
            return Session(link,derived,admission,current).also{sessionKey=null}
        }catch(failure:Throwable){link.close();throw failure}
        finally{key.fill(0);sessionKey?.fill(0)}
    }
}
