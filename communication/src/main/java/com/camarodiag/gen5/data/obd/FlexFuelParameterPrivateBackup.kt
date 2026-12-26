package com.camarodiag.gen5.data.obd

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONObject

/**
 * Private, recoverable original parameter value. This is not a full ECM
 * recovery image. A durable backup must exist before a targeted write.
 * No cloud storage, shared folder, AI or public corpus receives the record.
 */
internal object FlexFuelParameterPrivateBackup {
    fun persist(directory: File, definition: FlexFuelObdParameterTransaction.Definition,
        original: ByteArray): Boolean {
        require(original.size==definition.byteCount)
        val created = !directory.isDirectory
        if (created && !directory.mkdirs()) return false
        if (!directory.isDirectory || Files.isSymbolicLink(directory.toPath())) return false
        fun syncDirectory(dir:File) {
            val fd=Os.open(dir.absolutePath,OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK,0)
            try {
                check((Os.fstat(fd).st_mode and OsConstants.S_IFMT)==OsConstants.S_IFDIR)
                Os.fsync(fd)
            } finally { Os.close(fd) }
        }
        // Persist the directory entry itself as well as the new file.
        // On unsupported storage fail closed instead of authorizing a write.
        if (created) syncDirectory(checkNotNull(directory.parentFile))
        val hex=original.joinToString("") { "%02X".format(java.util.Locale.ROOT,it.toInt() and 255) }
        val record=JSONObject()
            .put("schema","camarodiag-flexfuel-parameter-original-v1")
            .put("state","ORIGINAL_SAVED_WRITE_STATUS_UNKNOWN")
            .put("editorNumber",definition.editorNumber)
            .put("vin",definition.identity.vin)
            .put("controllerFamily",definition.identity.controllerFamily)
            .put("hardwarePartNumber",definition.identity.hardwarePartNumber)
            .put("operatingSystemId",definition.identity.operatingSystemId)
            .put("calibrationId",definition.identity.calibrationId)
            .put("calibrationVerificationNumber",definition.identity.calibrationVerificationNumber)
            .put("readDid",definition.readDid)
            .put("writeDid",definition.writeDid)
            .put("writeService",definition.service.name)
            .put("evidenceReference",definition.evidenceReference)
            .put("originalHex",hex)
            .put("originalSha256",MessageDigest.getInstance("SHA-256").digest(original)
                .joinToString("") { "%02x".format(java.util.Locale.ROOT,it.toInt() and 255) })
        val encoded=record.toString().toByteArray(Charsets.UTF_8)
        val finalFile=File(directory,"parameter-"+UUID.randomUUID()+".json")
        val temporary=File.createTempFile(".parameter-",".tmp",directory)
        fun matches(file:File):Boolean {
            if(file.length()!=encoded.size.toLong())return false
            val read=file.readBytes()
            return try { MessageDigest.isEqual(encoded,read) } finally { read.fill(0) }
        }
        try {
            FileOutputStream(temporary).use { output ->
                output.write(encoded);output.flush();output.fd.sync()
            }
            if (!matches(temporary) || finalFile.exists()) return false
            Files.move(temporary.toPath(),finalFile.toPath(),StandardCopyOption.ATOMIC_MOVE)
            syncDirectory(directory)
            return matches(finalFile)
        } finally {
            temporary.delete()
            encoded.fill(0)
        }
    }
}
