
package com.camarodiag.gen5.mileageaudit

import com.camarodiag.gen5.domain.model.ConfidenceLevel
import com.camarodiag.gen5.domain.model.MileageAuditReport
import com.camarodiag.gen5.domain.model.MileageSourceReading

/**
 * Analyses only values explicitly returned by a vehicle ECU. It never invents an odometer value.
 * BCM and IPC readings count as independent only when their ECU identity and raw response have
 * actually been verified by a vehicle-specific diagnostic profile.
 */
object MileageAuditEngine {
    private val independentModuleIds = setOf("BCM", "IPC", "ECM_TOTAL_ODO")

    /** Reference routes for Gen5 Global A, NOT a VIN-specific verified profile.
     * Do not grant automatic probing, programming or independent mileage claims
     * merely because a reference address exists. SW-CAN needs separate hardware.
     * Source: public GM ECU ID tables (DPS) and 2012 Camaro data communications SI. */
    enum class Bus { HS_CAN_500K, SW_CAN_33K }
    enum class Route(val tx:Int,val rx:Int,val bus:Bus) {
        ECM(0x7E0,0x7E8,Bus.HS_CAN_500K),
        TCM(0x7E2,0x7EA,Bus.HS_CAN_500K),
        BCM(0x241,0x641,Bus.HS_CAN_500K),
        IPC(0x24C,0x64C,Bus.SW_CAN_33K),
        EBCM(0x243,0x643,Bus.HS_CAN_500K),
        SDM(0x247,0x647,Bus.SW_CAN_33K);
        val stnProtocol get()=if(bus==Bus.HS_CAN_500K)33 else 63
    }

    /** Imported observation from an explicitly addressed diagnostic read.
     * The VIN field is the operator's vehicle context, not proof that the ECU
     * itself returned that VIN. These inputs can only generate candidates. */
    data class ParameterObservation(val route:Route,val bus:Bus,val requestId:Int,
        val responseId:Int,val did:Int,val responseHex:String)
    data class OdometerCapture(val vin:String,val timestampMs:Long,val displayedKm:Double,
        val observations:List<ParameterObservation>)
    enum class CandidateScale(val kmPerCount:Double) {
        KM(1.0), TENTH_KM(0.1), HUNDREDTH_KM(0.01), KM_DIV_64(1.0/64),
        MILES(1.609344), TENTH_MILE(0.1609344), HUNDREDTH_MILE(0.01609344)
    }
    data class Candidate(val route:Route,val did:Int,val width:Int,val scale:CandidateScale,
        val beforeRaw:Long,val afterRaw:Long,val beforeKm:Double,val afterKm:Double,
        val displayDeltaKm:Double,val decodedDeltaKm:Double,val maxAbsoluteErrorKm:Double) {
        // Correlation is not a manufacturer definition, nor proof of physical
        // origin or independent nonvolatile storage. Never promote to HIGH.
        val independentStorageVerified get()=false
        val confidence get()=ConfidenceLevel.MODERATE
    }
    private data class Key(val route:Route,val did:Int)
    private data class RawCounter(val value:Long,val width:Int)

    private fun decodeCandidate(row:ParameterObservation):RawCounter? {
        if(row.bus!=row.route.bus||row.requestId!=row.route.tx||row.responseId!=row.route.rx||
            row.did !in 0..0xFFFF)return null
        val hex=row.responseHex
        // Exact positive 62 + DID + 3 or 4 data octets, no unframed bytes,
        // mixed response, negative response, padding or other ECU accepted.
        if(hex.length !in setOf(12,14)||!hex.matches(Regex("[0-9A-Fa-f]+")))return null
        val expected="62"+row.did.toString(16).padStart(4,'0')
        if(!hex.startsWith(expected,ignoreCase=true))return null
        val width=(hex.length-6)/2
        val raw=hex.substring(6).toLongOrNull(16)?:return null
        if(raw==(if(width==3)0xFFFFFFL else 0xFFFFFFFFL))return null
        return RawCounter(raw,width)
    }

    /** Compare two stationary captures taken around a measured drive.
     * Never issues a bus request and never guesses a DID to transmit.
     * Bounds protect imported logs and avoid unbounded duplicate processing. */
    fun correlateOdometer(before:OdometerCapture,after:OdometerCapture,
        toleranceKm:Double=1.0):List<Candidate> {
        require(before.vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))&&before.vin==after.vin)
        require(before.timestampMs>=0&&after.timestampMs>before.timestampMs)
        require(before.displayedKm.isFinite()&&after.displayedKm.isFinite()&&
            before.displayedKm>=0&&after.displayedKm>=0)
        require(toleranceKm.isFinite()&&toleranceKm in 0.05..2.0)
        require(before.observations.size<=4096&&after.observations.size<=4096)
        val delta=after.displayedKm-before.displayedKm
        // Distinguish a real counter increment from unchanged values and
        // rounding uncertainty. Capture a longer drive if display is coarse.
        if(delta<maxOf(2.0,2*toleranceKm))return emptyList()
        fun unique(capture:OdometerCapture):Map<Key,RawCounter> =
            capture.observations.groupBy { Key(it.route,it.did) }.mapNotNull { (key,rows)->
                if(rows.size!=1)null else decodeCandidate(rows.single())?.let { key to it }
            }.toMap()
        val left=unique(before)
        val right=unique(after)
        return left.flatMap { (key,a)->
            val b=right[key]
            if(b==null||a.width!=b.width||b.value<=a.value)emptyList()
            else CandidateScale.entries.mapNotNull { scale->
                val x=a.value*scale.kmPerCount
                val y=b.value*scale.kmPerCount
                val change=(b.value-a.value)*scale.kmPerCount
                val error=maxOf(kotlin.math.abs(x-before.displayedKm),
                    kotlin.math.abs(y-after.displayedKm))
                if(error>toleranceKm||kotlin.math.abs(change-delta)>toleranceKm)null
                else Candidate(key.route,key.did,a.width,scale,a.value,b.value,x,y,delta,change,error)
            }
        }.sortedWith(compareBy<Candidate> { it.maxAbsoluteErrorKm }.thenBy { it.route.ordinal }
            .thenBy { it.did }.thenBy { it.scale.ordinal })
    }

    fun evaluate(vin: String, readings: List<MileageSourceReading>): MileageAuditReport {
        val valid = readings.filter { reading ->
            reading.kmValue?.let { it.isFinite() && it >= 0.0 } == true
        }

        val independent = valid.filter {
            !it.profileEvidenceReference.isNullOrBlank() &&
                it.confidence == ConfidenceLevel.HIGH &&
                it.moduleId.uppercase() in independentModuleIds
        }.distinctBy { it.moduleId.uppercase() }

        val independentValues = independent.mapNotNull { it.kmValue }

        val independentDelta = if (independentValues.size >= 2)
            independentValues.maxOrNull()!! - independentValues.minOrNull()!! else 0.0

        val allValues = valid.mapNotNull { it.kmValue }

        val observedDelta = if (allValues.size >= 2)
            allValues.maxOrNull()!! - allValues.minOrNull()!! else 0.0

        val discrepancy = independentValues.size >= 2 && independentDelta > 15.0

        val fr = when {
            discrepancy -> "Écart de ${"%.1f".format(independentDelta)} km entre sources indépendantes vérifiées. Contrôler remplacement/reprogrammation des modules et historique. Indice à investiguer, pas preuve isolée de fraude."
            independentValues.size >= 2 -> "Les sources indépendantes vérifiées concordent à ${"%.1f".format(independentDelta)} km près. Cela ne garantit pas l'authenticité de l'historique."
            valid.isEmpty() -> "Aucune valeur totale fiable n'a été lue. BCM et IPC restent non vérifiés ; aucune valeur n'est simulée."
            else -> "Seulement ${valid.size} lecture(s) kilométrique(s) exploitable(s), représentant ${independentValues.size} calculateur(s) indépendant(s) vérifié(s) à haute confiance. Comparaison insuffisante pour conclure."
        }

        val en = when {
            discrepancy -> "${"%.1f".format(independentDelta)} km difference between verified independent sources. Check module replacement/reprogramming and service history. This is an investigation flag, not proof of tampering."
            independentValues.size >= 2 -> "Verified independent sources agree within ${"%.1f".format(independentDelta)} km. This does not guarantee an authentic mileage history."
            valid.isEmpty() -> "No reliable total-odometer value was read. BCM and IPC remain unverified; no value is simulated."
            else -> "Only ${valid.size} usable mileage reading(s), representing ${independentValues.size} high-confidence verified independent ECU(s). Insufficient comparison to conclude."
        }

        return MileageAuditReport(
            timestamp = System.currentTimeMillis(),
            vin = vin,
            readings = readings,
            maxDeltaKm = if (independentValues.size >= 2) independentDelta else observedDelta,
            hasDiscrepancy = discrepancy,
            summaryEn = en,
            summaryFr = fr
        )
    }
}
