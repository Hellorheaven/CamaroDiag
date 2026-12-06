package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979LiveNativeReplay
import com.camarodiag.connectors.J1979LiveUsbAuth
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import org.junit.Assert.*
import org.junit.Test

/** Same independent wire fixture as the Linux and Windows CL/1 suites.
 * Original observation bytes, CRC and final-receipt boundary are explicit. */
class J1979LivePrefixVerificationTest {
    private val vin="1G1FA1RXXR0123456"
    private fun le(size:Int)=ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    private fun wire(kind:Int,seq:Int,body:ByteArray):ByteArray {
        val head=le(8).put('C'.code.toByte()).put('L'.code.toByte()).put(1.toByte()).put(kind.toByte())
            .putShort(seq.toShort()).putShort(body.size.toShort()).array()
        val crc=CRC32().apply { update(head);update(body) }
        return head+body+le(4).putInt(crc.value.toInt()).array()
    }
    private fun bytes(vararg data:Int)=ByteArray(data.size) { data[it].toByte() }
    private fun event(phase:Int,state:Int,cycle:Int,pid:Int,start:Int,request:ByteArray,response:ByteArray):ByteArray =
        le(26+response.size).put(phase.toByte()).put(state.toByte()).put(1.toByte()).put(0.toByte())
            .putShort(cycle.toShort()).put(pid.toByte()).put(0.toByte()).putInt(start).putInt(start+5)
            .putShort(100.toShort()).putShort(response.size.toShort()).putInt(5).put(request).put(response).array()
    private fun fixture():Pair<ByteArray,ByteArray> {
        val profile=J1979LiveUsbAuth.Profile(0x7e0,0x7e8,false,vin,intArrayOf(5,12),2,100,1000)
        val identity=bytes(0x49,2,1)+vin.toByteArray(Charsets.US_ASCII)
        val observations=listOf(
            event(1,1,0,0,0,bytes(9,2),identity),
            event(2,1,0,0,5,bytes(1,0),bytes(0x41,0,8,0x10,0,0)),
            event(4,2,1,5,10,bytes(1,5),bytes(0x41,5,0x50)),
            event(4,2,1,12,15,bytes(1,12),bytes(0x41,12,0x12,0x34)),
            event(4,2,2,5,110,bytes(1,5),bytes(0x41,5,0x51)),
            event(4,2,2,12,115,bytes(1,12),bytes(0x41,12,0x12,0x35)),
            event(5,1,0,0,120,bytes(9,2),identity)
        )
        var prefix=wire(1,0,profile.encode())
        observations.forEachIndexed { index,event -> prefix+=wire(2,index+1,event) }
        val terminal=le(128)
        terminal.put(0.toByte()).put(15.toByte()).putShort(2.toShort()).putInt(7).putInt(4)
            .putInt(4).putInt(0).putInt(0).putInt(125).putInt(60)
        terminal.array()[32]=32;terminal.array()[33]=16
        terminal.position(64);terminal.putShort(2.toShort()).putShort(2.toShort())
        return prefix to wire(3,8,terminal.array())
    }
    private fun report(raw:ByteArray):ByteArray {
        val projected=J1979LiveNativeReplay.inspectPrefix(raw,vin).toMutableMap()
        projected["capture_sha256"]=J1979DocumentedCatalogue.sha(raw)
        return J1979CatalogueJson.encodeLivePrefix(projected)
    }
    private fun reject(action:()->Unit) {
        assertTrue(runCatching(action).isFailure)
    }

    @Test fun originalPrefixAndTruncatedTailAreBound() {
        val (prefix,terminal)=fixture()
        val variants=listOf(prefix,prefix+terminal.copyOf(5),prefix+terminal.copyOf(terminal.size-1))
        val reasons=listOf("MISSING_TERMINAL","TRUNCATED_HEADER","TRUNCATED_RECORD")
        variants.forEachIndexed { i,raw ->
            val saved=report(raw)
            val result=J1979LivePrefixVerification.verify(raw,saved,vin)
            val proof=J1979CatalogueJson.parse(result.bytes,4096) as Map<*,*>
            assertEquals("camarodiag-j1979-native-live-prefix-verification-v1",proof["schema"])
            assertEquals(true,proof["consistent"])
            assertEquals(false,proof["execution_completed"])
            assertEquals(false,proof["terminal_present"])
            assertEquals(false,proof["permits_programming"])
            assertEquals(J1979DocumentedCatalogue.sha(raw),proof["capture_sha256"])
            assertEquals(J1979DocumentedCatalogue.sha(saved),proof["report_sha256"])
            assertEquals(reasons[i],J1979LiveNativeReplay.inspectPrefix(raw,vin)["interruption"])
            assertEquals(raw.size-prefix.size,(proof["discarded_tail_bytes"] as Number).toInt())
            assertEquals(8,(proof["complete_records"] as Number).toInt())
        }
        reject { J1979LivePrefixVerification.verify(variants[1],report(variants[0]),vin) }
        reject { J1979LivePrefixVerification.verify(prefix+terminal,report(prefix),vin) }
    }

    @Test fun fullReportVerifiesTerminalAndNotDeclaredCredentials() {
        val (prefix,terminal)=fixture()
        val raw=prefix+terminal
        val replay=J1979LiveNativeReplay.decode(java.io.ByteArrayInputStream(raw),null)
        val saved=replay.report().toMutableMap().apply {
            put("capture_sha256",J1979DocumentedCatalogue.sha(raw))
        }
        fun verify():Map<*,*> {
            val bytes=J1979CatalogueJson.encodeLivePrefix(saved)
            val proof=J1979LiveCompleteVerification.verify(raw,bytes,vin)
            return J1979CatalogueJson.parse(proof.bytes,1024*1024) as Map<*,*>
        }
        assertEquals(true,verify()["execution_completed"])
        saved["source"]="LIVE_USB_CU3"
        saved["device_credential_authenticated"]=true
        saved["client_proof_sent"]=true
        saved["cancelled"]=false
        saved["observed_vin"]=vin
        saved["started_at_utc"]="2026-11-28T10:00:00.100Z"
        saved["finished_at_utc"]="2026-11-28T10:00:00.2000000+00:00"
        val live=verify()
        assertEquals(true,live["declared_live_credential_authenticated"])
        assertEquals(false,live["credential_independently_verified"])
        val originalSummary=saved["summary"]
        val originalResult=saved["result"]
        val originalError=saved["error"]
        saved["capture_integrity_verified"]=false
        saved["summary"]=null
        saved["result"]=null
        saved["error"]="CU/3 cancelled after retaining the original terminal receipt"
        saved["client_proof_sent"]=false
        saved["cancelled"]=true
        saved["observed_vin"]=null
        val failed=verify()
        assertEquals(true,failed["consistent"])
        assertEquals(false,failed["verified"])
        assertEquals(false,failed["execution_completed"])
        assertEquals(true,failed["original_terminal_completed"])
        assertEquals(true,failed["host_failure_declared"])
        assertEquals(true,failed["host_cancellation_declared"])
        val replayed=failed["replayed"] as Map<*,*>
        assertEquals(true,(replayed["summary"] as Map<*,*>)["completed"])
        saved["cancelled"]=false
        val errored=verify()
        assertEquals(true,errored["host_failure_declared"])
        assertEquals(false,errored["host_cancellation_declared"])
        assertEquals(false,errored["execution_completed"])
        saved["error"]=null
        reject { verify() }
        saved["error"]="X".repeat(8193)
        reject { verify() }
        saved["error"]="CU/3 cancelled after retaining the original terminal receipt"
        saved["cancelled"]=true
        saved["summary"]=originalSummary
        reject { verify() }
        saved["summary"]=null
        saved["result"]=originalResult
        reject { verify() }
        saved["summary"]=originalSummary
        saved["result"]=originalResult
        saved["error"]=originalError
        saved["capture_integrity_verified"]=true
        saved["client_proof_sent"]=true
        saved["cancelled"]=false
        saved["observed_vin"]=vin
        saved["finished_at_utc"]="2026-11-28T10:00:00.010Z"
        reject { verify() }
        saved["finished_at_utc"]="2026-11-28T10:00:00.200Z"
        saved["client_proof_sent"]=false
        reject { verify() }
        saved["client_proof_sent"]=true
        saved["physical_vehicle_verified"]=true
        reject { verify() }
        saved["physical_vehicle_verified"]=false
        reject { J1979LiveCompleteVerification.verify(prefix,J1979CatalogueJson.encodeLivePrefix(saved),vin) }
    }

    @Test fun reportCannotChangeScopeObservationOrCompletion() {
        val (prefix,_)=fixture()
        val text=report(prefix).toString(Charsets.UTF_8)
        val changes=listOf(
            text.replace("\"execution_completed\":false","\"execution_completed\":true"),
            text.replace("\"complete_records\":8","\"complete_records\":8.0"),
            text.replace("\"response_hex\":\"410550\"","\"response_hex\":\"410551\""),
            text.replace("\"physical_vehicle_verified\":false","\"physical_vehicle_verified\":true"),
            text.replace("\"expected_vin\":\"$vin\"","\"expected_vin\":\"1FA6P8TH0L5100000\""),
            text.replaceFirst("{","{\"schema\":\"duplicate\",")
        )
        for(changed in changes) {
            assertNotEquals(text,changed)
            reject { J1979LivePrefixVerification.verify(prefix,changed.toByteArray(),vin) }
        }
        reject { J1979LivePrefixVerification.verify(prefix,text.toByteArray(),"1FA6P8TH0L5100000") }
        val corrupt=prefix.copyOf().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() }
        reject { J1979LivePrefixVerification.verify(corrupt,text.toByteArray(),vin) }
    }
}
