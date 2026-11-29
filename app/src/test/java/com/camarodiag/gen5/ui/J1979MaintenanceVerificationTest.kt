package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979MaintenanceJournal
import com.camarodiag.connectors.J1979MaintenanceUsb
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class J1979MaintenanceVerificationTest {
    private val vin="1G1FA1RXXR0123456"
    private fun opened():ByteArray {
        val profile=J1979MaintenanceUsb.Profile(1,0x7e0,0x7e8,false,vin,60000).encode()
        val frame=ByteBuffer.allocate(12+profile.size+4).order(ByteOrder.LITTLE_ENDIAN)
        frame.put('C'.code.toByte()).put('M'.code.toByte()).put(1).put(1)
            .put(0).put(0).putShort(0).putInt(profile.size).put(profile)
        val bytes=frame.array()
        frame.putInt(CRC32().also { it.update(bytes,0,bytes.size-4) }.value.toInt())
        return bytes
    }

    @Test fun independentTypedVerification()=runBlocking {
        for(prefix in listOf(false,true)) {
            val original=opened()
            val raw=if(prefix) original+byteArrayOf('C'.code.toByte()) else original
            val report=(if(prefix)J1979MaintenanceJournal.inspectPrefix(raw,vin)
                else J1979MaintenanceJournal.inspect(raw,vin)).toMutableMap()
            report["journal_sha256"]=J1979DocumentedCatalogue.sha(raw)
            val saved=J1979CatalogueJson.encode(report)
            val proof=J1979MaintenanceVerification.verify(raw,saved,vin,prefix)
            val document=J1979CatalogueJson.obj(
                J1979CatalogueJson.parse(proof.bytes,J1979MaintenanceVerification.MAX_REPORT_BYTES)
            )
            assertEquals(true,document["consistent"])
            assertEquals(true,document["recovery_required"])
            assertEquals(false,document["physical_vehicle_verified"])
            assertEquals(false,document["permits_automatic_retry"])
            assertEquals(J1979DocumentedCatalogue.sha(raw),proof.captureSha)
            assertEquals(J1979DocumentedCatalogue.sha(saved),proof.reportSha)
            val reordered=report.entries.reversed().associate { it.key to it.value }
            assertTrue(J1979MaintenanceVerification.verify(raw,J1979CatalogueJson.encode(reordered),vin,prefix).consistent)
            for(key in listOf("physical_vehicle_verified","permits_programming","operator_consent_verified","permits_automatic_retry")) {
                val altered=J1979CatalogueJson.encode(report+mapOf(key to true))
                assertTrue(runCatching { J1979MaintenanceVerification.verify(raw,altered,vin,prefix) }.isFailure)
            }
            val badHash=J1979CatalogueJson.encode(report+mapOf("journal_sha256" to "b".repeat(64)))
            assertTrue(runCatching { J1979MaintenanceVerification.verify(raw,badHash,vin,prefix) }.isFailure)
            val duplicate=saved.toString(Charsets.UTF_8).replaceFirst("{","{\"physical_vehicle_verified\":false,")
            assertTrue(runCatching { J1979MaintenanceVerification.verify(raw,duplicate.toByteArray(),vin,prefix) }.isFailure)
            assertTrue(runCatching { J1979MaintenanceVerification.verify(raw,saved,"1FA6P8TH0L5100000",prefix) }.isFailure)
            assertTrue(runCatching { J1979MaintenanceVerification.verify(raw,saved,vin,!prefix) }.isFailure)
        }
    }
}
