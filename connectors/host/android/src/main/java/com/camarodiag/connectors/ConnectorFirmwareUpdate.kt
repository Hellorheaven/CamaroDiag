package com.camarodiag.connectors

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.zip.CRC32

/** CDU/1 connector firmware transfer only. No ECU or network transport. */
object ConnectorFirmwareUpdate {
    const val BLOCK_BYTES = 1024
    const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
    data class Identity(val board: ByteArray, val version: Int, val digest: ByteArray)
    data class Admission(val identity: Identity, val nonce: ByteArray, val capacity: Int)
    interface AuthenticatedUsb : AutoCloseable {
        /** This interface must be implemented by an independently authenticated,
         * exclusive USB-C connection to an isolated connector. */
        fun admission(): Admission
        fun exchange(frame: ByteArray, timeoutMs: Int): ByteArray
        fun rebootAndReadAuthenticatedIdentity(timeoutMs: Int): Identity
    }
    data class Ack(val result: Int, val phase: Int, val sequence: Int, val accepted: Int)
    private fun little(bytes: ByteArray) = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private fun crc(bytes: ByteArray, length: Int) = CRC32().apply { update(bytes, 0, length) }.value.toInt()
    private fun checkIo(ok: Boolean, reason: String) { if (!ok) throw IOException(reason) }
    private fun nonzero(value: ByteArray) = value.any { it != 0.toByte() }
    fun signingBytes(board: ByteArray, version: Int, size: Int, digest: ByteArray, nonce: ByteArray): ByteArray {
        require(board.size == 16 && nonzero(board) && version > 0 && size in 1..MAX_IMAGE_BYTES &&
            digest.size == 32 && nonzero(digest) && nonce.size == 32 && nonzero(nonce))
        return ByteBuffer.allocate(96).order(ByteOrder.LITTLE_ENDIAN)
            .put("CDU1-MAN".toByteArray(Charsets.US_ASCII)).put(board).putInt(version)
            .putInt(size).put(digest).put(nonce).array()
    }
    fun frame(op: Int, id: Int, payload: ByteArray): ByteArray {
        require(op in 1..5 && id > 0 && payload.size <= 1032)
        val result = ByteBuffer.allocate(16 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("CDU".toByteArray(Charsets.US_ASCII)).put(1.toByte()).put(op.toByte()).put(0.toByte())
            .putInt(id).putShort(payload.size.toShort()).put(payload).array()
        little(result).putInt(result.size - 4, crc(result, result.size - 4))
        return result
    }
    fun ack(bytes: ByteArray, op: Int, id: Int): Ack {
        checkIo(bytes.size == 28, "Invalid CDU acknowledgement size")
        val b = little(bytes)
        checkIo(bytes.copyOfRange(0,3).contentEquals("CDU".toByteArray(Charsets.US_ASCII)) &&
            bytes[3] == 1.toByte() && (bytes[4].toInt() and 255) == (op or 128) &&
            bytes[5] == 0.toByte() && b.getInt(6) == id && b.getShort(10).toInt() == 12 &&
            bytes[14] == 0.toByte() && bytes[15] == 0.toByte() &&
            b.getInt(24) == crc(bytes,24), "Invalid CDU acknowledgement")
        val a = Ack(bytes[12].toInt() and 255, bytes[13].toInt() and 255, b.getInt(16), b.getInt(20))
        checkIo(a.result in 0..13 && a.phase in 0..6 && a.sequence in 0..16384 &&
            a.accepted in 0..MAX_IMAGE_BYTES, "Invalid CDU status fields")
        return a
    }
    /** publisherKey is supplied by trusted provisioning, never by the bundle.
     * The signed manifest must bind the current USB session nonce. A static
     * checksum-only GitHub prototype is not a signed manifest. */
    @Throws(IOException::class)
    fun update(link: AuthenticatedUsb, publisherKey: RSAPublicKey, image: ByteArray, board: ByteArray,
               version: Int, nonce: ByteArray, signature: ByteArray, confirmActivation: () -> Boolean,
               progress: (Int, Int) -> Unit = { _, _ -> }): Identity = link.use {
        require(image.size in 1..MAX_IMAGE_BYTES && publisherKey.modulus.bitLength() in 2048..4096 &&
            signature.size == (publisherKey.modulus.bitLength() + 7) / 8)
        val snapshot = image.copyOf()
        val target = board.copyOf()
        val challenge = nonce.copyOf()
        val proof = signature.copyOf()
        val digest = MessageDigest.getInstance("SHA-256").digest(snapshot)
        val signed = signingBytes(target, version, snapshot.size, digest, challenge)
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publisherKey)
        verifier.update(signed)
        checkIo(verifier.verify(proof), "Firmware publisher signature invalid")
        val admission = link.admission()
        val before = admission.identity
        checkIo(before.board.contentEquals(target) && before.version in 1 until version &&
            before.digest.size == 32 && nonzero(before.digest) &&
            admission.nonce.contentEquals(challenge) && admission.capacity >= snapshot.size,
            "Wrong connector, session, capacity or downgrade")
        var id = 0
        fun send(op: Int, payload: ByteArray): Ack = ack(link.exchange(frame(op, ++id, payload), 10000), op, id)
        fun request(op: Int, payload: ByteArray, phase: Int, sequence: Int, accepted: Int) {
            val a = send(op,payload)
            checkIo(a.result == 0 && a.phase == phase && a.sequence == sequence && a.accepted == accepted,
                "Firmware transfer rejected or inconsistent")
        }
        val begin = ByteBuffer.allocate(90 + proof.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(signed,8,88).putShort(proof.size.toShort()).put(proof).array()
        request(1, begin, 1, 0, 0)
        var offset = 0
        var seq = 0
        while (offset < snapshot.size) {
            val n = minOf(BLOCK_BYTES, snapshot.size-offset)
            val data = ByteBuffer.allocate(8+n).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(seq).putInt(offset).put(snapshot,offset,n).array()
            request(2,data,1,seq+1,offset+n)
            offset += n; seq++
            progress(offset,snapshot.size)
        }
        request(3,ByteArray(0),2,seq,offset)
        if (!confirmActivation()) {
            val cancelled = send(5,ByteArray(0))
            checkIo(cancelled.result == 8 && cancelled.phase == 5 && cancelled.sequence == seq &&
                cancelled.accepted == offset, "Firmware cancellation not acknowledged")
            throw IOException("Firmware activation cancelled")
        }
        request(4,ByteArray(0),3,seq,offset)
        val after = link.rebootAndReadAuthenticatedIdentity(60000)
        checkIo(after.board.contentEquals(target) && after.version == version &&
            MessageDigest.isEqual(after.digest,digest), "Post-reboot firmware identity mismatch")
        after
    }
}


/** Signed CDU1-MAN container: canonical 96 bytes, LE signature length, signature,
 * exact application image. Parsing performs no USB operation. The package
 * is specific to the authenticated device nonce, not a generic release image.
 */
object ConnectorFirmwarePackage {
    private fun requireIo(ok:Boolean,why:String){if(!ok)throw IOException(why)}
    private fun java.io.InputStream.exact(size:Int):ByteArray{
        requireIo(size in 1..ConnectorFirmwareUpdate.MAX_IMAGE_BYTES,"Firmware package bounds")
        val result=ByteArray(size)
        var offset=0
        while(offset<size){
            val n=read(result,offset,size-offset)
            requireIo(n>0,"Truncated firmware package")
            offset+=n
        }
        return result
    }
    data class Details(val boardHex:String,val version:Int,val size:Int,val imageSha256:String)
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
    class Package internal constructor(private val board:ByteArray,private val version:Int,
        private val nonce:ByteArray,private val image:ByteArray,private val signature:ByteArray,
        private val canonical:ByteArray){
        /** Structural inspection only, no signature or current USB admission implied. */
        fun details():Details=Details(hex(board),version,image.size,hex(canonical.copyOfRange(32,64)))
        fun verify(publisher:RSAPublicKey,admission:ConnectorFirmwareUpdate.Admission){
            requireIo(publisher.modulus.bitLength() in 2048..4096&&
                signature.size==(publisher.modulus.bitLength()+7)/8,"Invalid publisher key")
            requireIo(admission.identity.board.contentEquals(board)&&admission.nonce.contentEquals(nonce)&&
                admission.identity.version in 1 until version&&admission.capacity>=image.size&&
                admission.identity.digest.size==32&&admission.identity.digest.any{it!=0.toByte()},
                "Firmware package does not match current authenticated connector")
            val verifier=Signature.getInstance("SHA256withRSA")
            verifier.initVerify(publisher);verifier.update(canonical)
            requireIo(verifier.verify(signature),"Invalid firmware publisher signature")
        }
        fun install(link:ConnectorFirmwareUpdate.AuthenticatedUsb,publisher:RSAPublicKey,
            confirm:()->Boolean,progress:(Int,Int)->Unit={_,_->}):ConnectorFirmwareUpdate.Identity =
            ConnectorFirmwareUpdate.update(link,publisher,image,board,version,nonce,signature,confirm,progress)
    }
    fun read(input:java.io.InputStream):Package{
        val canonical=input.exact(96)
        requireIo(canonical.copyOfRange(0,8).contentEquals("CDU1-MAN".toByteArray(Charsets.US_ASCII)),
            "Not a connector update package")
        val b=ByteBuffer.wrap(canonical).order(ByteOrder.LITTLE_ENDIAN)
        val board=canonical.copyOfRange(8,24)
        val version=b.getInt(24);val size=b.getInt(28)
        val digest=canonical.copyOfRange(32,64);val nonce=canonical.copyOfRange(64,96)
        requireIo(version>0&&size in 1..ConnectorFirmwareUpdate.MAX_IMAGE_BYTES&&
            board.any{it!=0.toByte()}&&digest.any{it!=0.toByte()}&&nonce.any{it!=0.toByte()},
            "Invalid firmware manifest")
        val sigSize=ByteBuffer.wrap(input.exact(2)).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xffff
        requireIo(sigSize in 256..512,"Invalid publisher signature length")
        val signature=input.exact(sigSize)
        val image=input.exact(size)
        requireIo(input.read()==-1,"Trailing firmware package bytes")
        requireIo(MessageDigest.isEqual(digest,MessageDigest.getInstance("SHA-256").digest(image)),
            "Firmware package image digest mismatch")
        requireIo(MessageDigest.isEqual(canonical,ConnectorFirmwareUpdate.signingBytes(board,version,size,digest,nonce)),
            "Noncanonical firmware package")
        return Package(board,version,nonce,image,signature,canonical)
    }
}


/** One operator transaction on an already authenticated, isolated USB connection.
 * The challenge is available for the offline publisher while this exact session
 * remains open. No firmware command is sent until both package verification and
 * explicit transfer approval succeed. Closing, denial or failure is terminal.
 */
class ConnectorFirmwareTransaction(
    private val usb:ConnectorFirmwareUpdate.AuthenticatedUsb,
    private val admitted:()->Boolean
):AutoCloseable {
    enum class State { WAITING_PACKAGE, TRANSFERRING, COMPLETE, CLOSED }
    data class Challenge(val boardHex:String,val nonceHex:String,val installedVersion:Int,val capacity:Int)
    private var state=State.WAITING_PACKAGE
    private val released=java.util.concurrent.atomic.AtomicBoolean(false)
    private val cancelled=java.util.concurrent.atomic.AtomicBoolean(false)
    private fun checkCurrent(){
        if(cancelled.get()||!admitted())throw IOException("Firmware USB authorization lost")
    }
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(java.util.Locale.ROOT,it.toInt() and 255)}
    private val initial:ConnectorFirmwareUpdate.Admission=try{
        checkCurrent()
        val a=usb.admission()
        require(a.identity.board.size==16&&a.identity.board.any{it!=0.toByte()}&&
            a.identity.digest.size==32&&a.identity.digest.any{it!=0.toByte()}&&a.identity.version>0&&
            a.nonce.size==32&&a.nonce.any{it!=0.toByte()}&&a.capacity in 1..ConnectorFirmwareUpdate.MAX_IMAGE_BYTES)
        ConnectorFirmwareUpdate.Admission(a.identity.copy(board=a.identity.board.copyOf(),digest=a.identity.digest.copyOf()),
            a.nonce.copyOf(),a.capacity)
    }catch(failure:Throwable){usb.close();throw failure}
    @Synchronized fun status()=state
    @Synchronized fun challenge():Challenge{
        check(state==State.WAITING_PACKAGE)
        try{
            checkCurrent()
            val a=usb.admission()
            check(a.identity.board.contentEquals(initial.identity.board)&&a.identity.version==initial.identity.version&&
                a.identity.digest.contentEquals(initial.identity.digest)&&a.nonce.contentEquals(initial.nonce)&&
                a.capacity==initial.capacity){"USB session changed"}
            return Challenge(hex(initial.identity.board),hex(initial.nonce),initial.identity.version,initial.capacity)
        }catch(failure:Throwable){close();throw failure}
    }
    @Synchronized fun install(packageFile:ConnectorFirmwarePackage.Package,publisher:RSAPublicKey,
        publisherPin:ByteArray,confirmTransfer:()->Boolean,confirmActivation:()->Boolean,
        progress:(Int,Int)->Unit={_,_->}):ConnectorFirmwareUpdate.Identity {
        check(state==State.WAITING_PACKAGE)
        try{
            challenge()
            val encoded=publisher.encoded ?: throw IOException("Publisher public key encoding unavailable")
            if(publisherPin.size!=32||!MessageDigest.isEqual(publisherPin,
                MessageDigest.getInstance("SHA-256").digest(encoded)))throw IOException("Untrusted publisher key")
            packageFile.verify(publisher,initial)
            checkCurrent()
            if(!confirmTransfer())throw IOException("Firmware transfer cancelled before writing")
            challenge()
            state=State.TRANSFERRING
            val guarded=object:ConnectorFirmwareUpdate.AuthenticatedUsb{
                override fun admission():ConnectorFirmwareUpdate.Admission{checkCurrent();return usb.admission()}
                override fun exchange(frame:ByteArray,timeoutMs:Int):ByteArray{
                    checkCurrent()
                    return usb.exchange(frame,timeoutMs).also{checkCurrent()}
                }
                override fun rebootAndReadAuthenticatedIdentity(timeoutMs:Int):ConnectorFirmwareUpdate.Identity{
                    checkCurrent()
                    return usb.rebootAndReadAuthenticatedIdentity(timeoutMs).also{checkCurrent()}
                }
                override fun close()=release()
            }
            val result=packageFile.install(guarded,publisher,{checkCurrent();confirmActivation()},progress)
            state=State.COMPLETE
            return result
        }catch(failure:Throwable){close();throw failure}
        finally{release()}
    }
    private fun release(){
        if(released.compareAndSet(false,true))usb.close()
    }
    /** Signal cancellation without waiting for the transfer monitor. */
    fun cancel(){cancelled.set(true)}
    @Synchronized override fun close(){
        cancel()
        if(state!=State.COMPLETE)state=State.CLOSED
        release()
    }
}
