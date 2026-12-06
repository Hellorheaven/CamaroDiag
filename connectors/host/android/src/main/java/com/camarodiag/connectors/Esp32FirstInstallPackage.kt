package com.camarodiag.connectors

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

/** CDFI1MAN package: 252 canonical bytes, LE u16 signature length,
 * detached RSA signature, four exact components in manifest order.
 * Parsing is not permission to flash. No archive paths or embedded trust roots. */
object Esp32FirstInstallPackage {
    private const val HEADER = 252
    private fun check(ok:Boolean, message:String) { if(!ok) throw IOException(message) }
    private fun InputStream.exact(n:Int):ByteArray {
        check(n>=0 && n<=Esp32FirstInstallPolicy.MAX_FLASH,"Package component bounds")
        val b=ByteArray(n)
        var off=0
        while(off<n){
            val read=read(b,off,n-off)
            check(read>0,"Truncated first-install package")
            off+=read
        }
        return b
    }
    data class Details(val boardHex:String,val version:Int,val revision:Int,val flashBytes:Int,
        val issued:Long,val expires:Long,val componentBytes:List<Int>)
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
    class Package internal constructor(private val permit:Esp32FirstInstallPolicy.Permit,private val proof:ByteArray) {
        /** Read-only metadata, not an authenticated board or an installation permit. */
        fun details():Details=Details(hex(permit.board),permit.version,permit.revision,permit.flashBytes,
            permit.issued,permit.expires,permit.segments.map{it.data.size})
        /** The independently provisioned publisher key and current owner are mandatory. */
        fun verify(key:RSAPublicKey,device:Esp32FirstInstallPolicy.Device,now:Long,owner:()->Boolean)=
            Esp32FirstInstallPolicy.verify(permit,proof,key,device,now,owner)
        fun verifyPinned(key:RSAPublicKey,publisherPin:ByteArray,device:Esp32FirstInstallPolicy.Device,
                         now:Long,owner:()->Boolean):Esp32FirstInstallPolicy.Verified {
            val encoded=key.encoded ?: throw IOException("Publisher public key encoding unavailable")
            check(publisherPin.size==32&&MessageDigest.isEqual(publisherPin,
                MessageDigest.getInstance("SHA-256").digest(encoded)),"Untrusted first-install publisher")
            return verify(key,device,now,owner)
        }

        /** Production-facing entry: trusted pin is independent of the package.
         * QualifiedRomLink must retain the physical admission, including isolation.
         * The ROM engine rechecks the permit, blank flash and owner before writes. */
        fun install(link:Esp32FirstInstallRom.QualifiedRomLink,key:RSAPublicKey,publisherPin:ByteArray,
                    now:()->Long,owner:()->Boolean,consumeNonce:(ByteArray)->Boolean,confirm:()->Boolean,
                    progress:(Int,Int)->Unit={_,_->}):ConnectorFirmwareUpdate.Identity {
            try{
                check(owner()&&link.current(),"Owner or qualified USB admission lost")
                verifyPinned(key,publisherPin,link.inspection(),now(),owner)
                check(owner()&&link.current(),"Owner or qualified USB admission lost")
            }catch(failure:Throwable){link.close();throw failure}
            return Esp32FirstInstallRom.install(link,permit,proof,key,now,owner,consumeNonce,confirm,progress)
        }
    }
    fun read(input:InputStream):Package {
        val canonical=input.exact(HEADER)
        val b=ByteBuffer.wrap(canonical).order(ByteOrder.LITTLE_ENDIAN)
        check(canonical.copyOfRange(0,8).contentEquals("CDFI1MAN".toByteArray(Charsets.US_ASCII)) &&
            b.getInt(56)==9 && b.getInt(88)==4,"Unsupported first-install package")
        val cap=b.getInt(64)
        check(cap in setOf(4194304,8388608,16777216),"Unsupported flash capacity")
        val offsets=intArrayOf(0,0x8000,0xe000,0x10000)
        val limits=intArrayOf(0x8000,0x1000,0x2000,cap-0x10000)
        val lengths=IntArray(4){i->
            val at=92+40*i
            val n=b.getInt(at+4)
            check(b.getInt(at)==offsets[i]&&n in 1..limits[i],"Invalid package component region")
            n
        }
        val length=ByteBuffer.wrap(input.exact(2)).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xffff
        check(length in 256..512,"Invalid signature size")
        val sig=input.exact(length)
        val segments=offsets.indices.map{i->
            val data=input.exact(lengths[i])
            val at=100+40*i
            check(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(data),
                canonical.copyOfRange(at,at+32)),"Package component digest mismatch")
            Esp32FirstInstallPolicy.Segment(offsets[i],data)
        }
        check(input.read()==-1,"Trailing package bytes")
        val p=Esp32FirstInstallPolicy.Permit(canonical.copyOfRange(8,24),canonical.copyOfRange(24,56),
            b.getInt(60),cap,b.getInt(68),b.getLong(72),b.getLong(80),segments)
        check(MessageDigest.isEqual(Esp32FirstInstallPolicy.signingBytes(p),canonical),"Noncanonical package")
        return Package(p,sig)
    }
}
