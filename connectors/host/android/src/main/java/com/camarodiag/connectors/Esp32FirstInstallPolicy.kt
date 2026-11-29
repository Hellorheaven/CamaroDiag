package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey

/** FIRST_INSTALL is a distinct publisher-signed, short-lived permit.
 * The trusted device inspection and live owner gate are not inferred from ROM chip ID. */
object Esp32FirstInstallPolicy {
    const val CHIP_ID = 9
    const val MAX_FLASH = 16 * 1024 * 1024
    const val MAX_TTL_SECONDS = 300L
    data class Device(val board: ByteArray, val nonce: ByteArray, val revision: Int,
                      val flashBytes: Int, val blankVerified: Boolean, val qualifiedUsb: Boolean)
    data class Segment(val address: Int, val data: ByteArray)
    data class Permit(val board: ByteArray, val nonce: ByteArray, val revision: Int, val flashBytes: Int,
                      val version: Int, val issued: Long, val expires: Long, val segments: List<Segment>)
    private fun requireValid(ok: Boolean, message: String) { if (!ok) throw IOException(message) }
    private fun nonzero(b: ByteArray) = b.any { it != 0.toByte() }

    /** The only currently defined layout is ESP32-S3 Arduino factory OTA bootstrap.
     * A different layout must be added as a separately qualified profile. */
    private fun layout(p: Permit) {
        requireValid(p.board.size == 16 && nonzero(p.board) && p.nonce.size == 32 && nonzero(p.nonce) &&
            p.revision >= 0 && p.flashBytes in setOf(4*1024*1024,8*1024*1024,MAX_FLASH) &&
            p.version > 0 && p.issued > 0 && p.expires > p.issued &&
            p.expires-p.issued <= MAX_TTL_SECONDS,"Invalid first-install permit")
        val offsets = listOf(0,0x8000,0xe000,0x10000)
        val limits = listOf(0x8000,0x1000,0x2000,p.flashBytes-0x10000)
        requireValid(p.segments.size == 4,"Incomplete first-install image set")
        p.segments.forEachIndexed { index, segment ->
            requireValid(segment.address == offsets[index] && segment.data.size in 1..limits[index],
                "Unexpected or overlapping image region")
        }
        for (index in listOf(0,3)) {
            val image=p.segments[index].data
            requireValid(image.size >= 24 && image[0] == 0xe9.toByte() &&
                (image[12].toInt() and 255) == CHIP_ID && image[13] == 0.toByte(),
                "Image header does not target ESP32-S3")
        }
        val table=p.segments[1].data
        requireValid(table.size>=32 && table[0]==0xaa.toByte() && table[1]==0x50.toByte(),
            "Invalid partition table header")
        // Locate the actual factory/OTA0 app partition; prevent the image
        // or sector erase rounding from reaching the adjacent partition.
        var appSize=0
        var index=0
        while(index+32<=table.size) {
            if(table[index]!=0xaa.toByte() || table[index+1]!=0x50.toByte())break
            val b=ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
            val address=b.getInt(index+4)
            val size=b.getInt(index+8)
            requireValid(address>=0x9000 && size>0 && address.toLong()+size<=p.flashBytes,
                "Partition outside flash")
            if(table[index+2]==0.toByte() && (table[index+3]==0.toByte() || table[index+3]==0x10.toByte()) &&
                address==0x10000) {
                requireValid(appSize==0,"Duplicate initial application partition")
                appSize=size
            }
            index+=32
        }
        requireValid(appSize>0 && ((p.segments[3].data.size.toLong()+4095)/4096)*4096 <= appSize,
            "Application image exceeds initial partition")
    }
    /** Domain plus fixed-width LE fields, sorted four segment entries.
     * Sign exact bytes, never JSON serialization or names from a downloaded archive. */
    fun signingBytes(p: Permit): ByteArray {
        layout(p)
        val b=ByteBuffer.allocate(8+16+32+4*4+8*2+4+4*40).order(ByteOrder.LITTLE_ENDIAN)
            .put("CDFI1MAN".toByteArray(Charsets.US_ASCII)).put(p.board).put(p.nonce)
            .putInt(CHIP_ID).putInt(p.revision).putInt(p.flashBytes).putInt(p.version)
            .putLong(p.issued).putLong(p.expires).putInt(p.segments.size)
        for (segment in p.segments) b.putInt(segment.address).putInt(segment.data.size)
            .put(MessageDigest.getInstance("SHA-256").digest(segment.data))
        return b.array()
    }
    /** Snapshot verified bytes; the caller must not receive a generic raw-write API.
     * A signed permit never substitutes for the live Firebase owner role. */
    class Verified internal constructor(internal val permit: Permit) {
        private var consumed=false
        @Synchronized fun consume(now: Long, currentOwner: () -> Boolean,
                                  currentDevice: () -> Device, consumeNonce: (ByteArray) -> Boolean): List<Segment> {
            requireValid(!consumed,"Permit already used")
            consumed=true
            val d=currentDevice()
            requireValid(currentOwner() && now in permit.issued until permit.expires && matches(permit,d),
                "First-install admission no longer valid")
            requireValid(consumeNonce(permit.nonce.copyOf()),"Nonce already consumed or unavailable")
            return permit.segments.map { Segment(it.address,it.data.copyOf()) }
        }
    }
    private fun matches(p: Permit,d: Device)=d.qualifiedUsb && d.blankVerified &&
        d.board.contentEquals(p.board) && d.nonce.contentEquals(p.nonce) &&
        d.revision==p.revision && d.flashBytes==p.flashBytes
    fun verify(p: Permit, signature: ByteArray, key: RSAPublicKey, d: Device,
               now: Long, currentOwner: () -> Boolean): Verified {
        requireValid(currentOwner() && matches(p,d) && now in p.issued until p.expires &&
            key.modulus.bitLength() in 2048..4096 && signature.size==(key.modulus.bitLength()+7)/8,
            "First-install admission denied")
        // Bound sizes before allocating a snapshot.
        layout(p)
        val copy=p.copy(board=p.board.copyOf(),nonce=p.nonce.copyOf(),
            segments=p.segments.map { Segment(it.address,it.data.copyOf()) })
        val canonical=signingBytes(copy)
        val verifier=Signature.getInstance("SHA256withRSA")
        verifier.initVerify(key);verifier.update(canonical)
        requireValid(verifier.verify(signature.copyOf()),"Invalid first-install publisher signature")
        return Verified(copy)
    }
}
