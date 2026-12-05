package com.camarodiag.gen5.ui

import com.camarodiag.connectors.J1979LiveNativeReplay
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.time.Instant

/** A verified terminal is not necessarily a successful campaign.
 * Host credential declarations remain declarations, never offline authentication. */
internal object J1979LiveCompleteVerification {
    private val metadata=setOf("version","declared_connector","declared_ecu",
        "connection_generation","started_at_utc","finished_at_utc","observed_vin",
        "raw_capture_name","client_proof_sent","cancelled","host_elapsed_ms")
    private val utc=Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,9})?(?:Z|\\+00:00)")
    private fun text(value:Any?,max:Int):String {
        val s=value as? String?:error("Invalid host text")
        require(s.isNotEmpty()&&s.length<=max&&s.none { it.code<32||it.code==127 })
        return s
    }
    private fun instant(value:Any?):Instant {
        val s=text(value,64)
        require(utc.matches(s)&&s.take(4)!="0000"&&s.substring(11,13).toInt()<24&&
            s.substring(14,16).toInt()<60&&s.substring(17,19).toInt()<60)
        return Instant.parse(s)
    }
    private fun integer(value:Any?,minimum:Long) {
        require(value is BigInteger&&value>=BigInteger.valueOf(minimum)&&value<=BigInteger.valueOf(Long.MAX_VALUE))
    }
    fun verify(original:ByteArray,candidate:ByteArray,vin:String):J1979ScalarVerification.Verified {
        require(J1979CatalogueProjection.validVin(vin))
        require(original.isNotEmpty()&&original.size<=J1979LiveNativeReplay.MAX_CAPTURE)
        require(candidate.isNotEmpty()&&candidate.size<=J1979NativePrefixFiles.MAX_LIVE_PREFIX_REPORT)
        val captureHash=J1979DocumentedCatalogue.sha(original)
        val reportHash=J1979DocumentedCatalogue.sha(candidate)
        require(captureHash!=reportHash)
        val replay=J1979LiveNativeReplay.decode(ByteArrayInputStream(original),null)
        require(replay.captureIntegrityVerified&&!replay.cancelled&&replay.profile?.vin==vin)
        val summary=requireNotNull(replay.summary)
        val expected=replay.report().toMutableMap().apply { put("capture_sha256",captureHash) }
        val actual=J1979CatalogueJson.obj(J1979CatalogueJson.parse(candidate,J1979NativePrefixFiles.MAX_LIVE_PREFIX_REPORT))
        val source=actual["source"]
        val live=source=="LIVE_USB_CU3"
        require(live||source=="OFFLINE_CL1")
        fun flag(key:String,required:Boolean=false):Boolean {
            if(key !in actual) { require(!required);return false }
            return actual[key] as? Boolean?:error("Invalid CL/1 declaration")
        }
        val declared=flag("device_credential_authenticated",true)
        val sent=flag("client_proof_sent",live)
        val cancelled=flag("cancelled",live)
        val claimed=flag("capture_integrity_verified",true)
        require(!sent||declared) { "A client proof requires a declared server credential" }
        require("error" in actual)
        val hostError=actual["error"]
        if(!live)require(claimed&&!declared&&!sent&&!cancelled&&hostError==null)
        else if(claimed)require(declared&&sent&&!cancelled&&hostError==null)
        else {
            require(actual["summary"]==null&&actual["result"]==null&&(cancelled||hostError!=null))
            if(hostError!=null)text(hostError,8192)
        }
        for(key in listOf("version","declared_connector","declared_ecu"))
            if(key in actual)text(actual[key],1024)
        if("connection_generation" in actual)integer(actual["connection_generation"],1)
        if("host_elapsed_ms" in actual)integer(actual["host_elapsed_ms"],0)
        if(actual["raw_capture_name"]!=null)text(actual["raw_capture_name"],1024)
        if("observed_vin" in actual)require(actual["observed_vin"]==
            (if(claimed&&summary["initial_identity_verified"]==true)vin else null))
        val start=if("started_at_utc" in actual)instant(actual["started_at_utc"]) else null
        val end=if("finished_at_utc" in actual)instant(actual["finished_at_utc"]) else null
        require(start==null||end==null||!end.isBefore(start))
        val normalized=actual.filterKeys { it !in metadata }.toMutableMap()
        normalized["source"]="OFFLINE_CL1"
        normalized["device_credential_authenticated"]=false
        val normalizedReplay=expected.toMutableMap()
        if(!claimed) {
            normalizedReplay["capture_integrity_verified"]=false
            normalizedReplay["summary"]=null
            normalizedReplay["result"]=null
            normalizedReplay["error"]=hostError
        }
        require(J1979ScalarVerification.matches(normalizedReplay,normalized)) {
            "CL/1 host report differs from independent replay or its declared failure"
        }
        val proof=linkedMapOf<String,Any?>(
            "schema" to "camarodiag-j1979-native-live-verification-v1","consistent" to true,"verified" to claimed,
            "execution_completed" to (claimed&&replay.completed()),
            "original_terminal_completed" to replay.completed(),
            "host_failure_declared" to (live&&!claimed),"host_cancellation_declared" to (live&&cancelled),
            "capture_sha256" to captureHash,"report_sha256" to reportHash,
            "expected_vin_independently_supplied" to true,"declared_live_credential_authenticated" to (live&&declared),
            "credential_independently_verified" to false,"physical_vehicle_verified" to false,
            "hardware_provenance_verified" to false,"permits_programming" to false,"replayed" to expected)
        return J1979ScalarVerification.Verified(J1979CatalogueJson.encodeLivePrefix(proof),captureHash,reportHash,
            consistent=true,hostVerified=claimed,originalTerminalCompleted=replay.completed())
    }
}
