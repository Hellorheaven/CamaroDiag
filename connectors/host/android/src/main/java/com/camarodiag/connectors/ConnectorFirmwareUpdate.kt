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
