package com.camarodiag.gen5.data.obd

/**
 * Read-only SAE Mode 01 fuel observations for Camaro LFX 2012–2015 screens.
 * Neither an ECU-reported ethanol value nor a trim proves a fitted flex-fuel
 * sensor, a conversion, an enabled calibration or any programming capability.
 */
object Lfx2012FuelReadOnly {
    const val FUEL_TYPE = 0x51
    const val ETHANOL = 0x52
    const val STFT_BANK_1 = 0x06
    const val LTFT_BANK_1 = 0x07
    const val STFT_BANK_2 = 0x08
    const val LTFT_BANK_2 = 0x09
    val PIDS = listOf(ETHANOL, STFT_BANK_1, LTFT_BANK_1, STFT_BANK_2, LTFT_BANK_2)

    /** A selected LFX profile is only a survey target, not proof of fitted hardware,
     * ethanol sensor presence, FlexFuel activation or calibration compatibility. */
    fun isFuelSurveyProfile(modelYear: Int, engineCode: String, vin: String?): Boolean {
        val normalized = vin?.trim()?.uppercase(java.util.Locale.ROOT) ?: return false
        return modelYear in 2012..2015 && engineCode.equals("LFX", ignoreCase = true) &&
            normalized.matches(Regex("[A-HJ-NPR-Z0-9]{17}")) &&
            com.camarodiag.gen5.domain.model.VehicleVinMatcher.isCamaroCandidate(normalized) &&
            com.camarodiag.gen5.domain.model.VehicleVinMatcher.modelYearFromVin(normalized) == modelYear
    }

    /** The special calibration-identity follow-up remains restricted to the 2012 path. */
    fun isTargetProfile(modelYear: Int, engineCode: String, vin: String?): Boolean =
        modelYear == 2012 && isFuelSurveyProfile(modelYear, engineCode, vin)

    /** ELM is an identification candidate only; the acquisition verifies the
     * physical responder. J2534 must already select the primary OBD ECU. */
    fun admitsPhysicalChannel(simulated: Boolean, demo: Boolean, bridgeSelected: Boolean,
        elmAvailable: Boolean, bridgeStandardAvailable: Boolean, request: Int?,
        response: Int?, protocol: Int?): Boolean {
        if (simulated || demo) return false
        if (!bridgeSelected) return elmAvailable
        return bridgeStandardAvailable && request != null && response != null && protocol != null &&
            J2534StandardObd.supportsPrimaryChannel(request, response, protocol)
    }

    enum class Source { ELM, J2534 }
    enum class Availability { REPORTED, UNSUPPORTED, NO_VALID_RESPONSE }

    /** Raw OBD replies, sourced from one actual session, before decoding. */
    data class Survey(
        val source: Source,
        val supportedPids: Set<Int>,
        val responses: Map<Int, String?>,
        val firstUnresolvedPid: Int? = null,
        val verifiedVin: String? = null,
        val verifiedResponder: String? = null,
        val verifiedBytes: Map<Int, Int> = emptyMap(),
        val fuelTypeRequested: Boolean = false,
        val fuelTypeResponse: String? = null,
        val verifiedFuelTypeByte: Int? = null,
        val contextRequested:Boolean=false,
        val contextResponses:Map<Int,String?> = emptyMap(),
        val verifiedContextBytes:Map<Int,List<Int>> = emptyMap()
    ) {
        init {
            // The value is the first PID whose support bitmap is unresolved,
            // not a member of the fuel PID request list. 0x100 is the
            // exclusive end boundary after the final one-byte Mode 01 page.
            require(firstUnresolvedPid == null || firstUnresolvedPid in 1..0x100) {
                "An unresolved Mode 01 support boundary must be within 0x01..0x100."
            }
            require(supportedPids.all { it in 1..0xFF }) {
                "A Mode 01 support bitmap can only advertise one-byte PIDs 0x01..0xFF."
            }
            // J2534 discovery records a numeric first-unresolved PID boundary.
            // Unlike ELM attribution-incomplete state (which may use sentinel 1
            // while retaining other responders' pages), every J2534-advertised
            // PID must come strictly before that unresolved page.
            if (source == Source.J2534 && firstUnresolvedPid != null) {
                require(supportedPids.all { it < firstUnresolvedPid }) {
                    "A J2534 fuel survey cannot advertise PIDs at or beyond its unresolved support boundary."
                }
            }
            require(responses.keys == PIDS.toSet()) {
                "A fuel survey must name every requested PID, including unsupported ones."
            }
            require(responses.all { (pid, reply) -> pid in supportedPids || reply == null }) {
                "An unadvertised PID cannot be claimed as measured."
            }
            require((verifiedVin == null) == (verifiedResponder == null))
            require(verifiedVin == null || verifiedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
            require(verifiedResponder == null || verifiedResponder in setOf("7E8", "18DAF110"))
            require(verifiedBytes.isEmpty() || verifiedVin != null)
            require(verifiedBytes.all { (pid, value) ->
                pid in PIDS && pid in supportedPids && value in 0..255 &&
                    responses[pid]?.let { raw ->
                        CamaroUdsProtocol.parseLfxFuelPidBytes(raw, pid)?.singleOrNull() == value
                    } == true
            }) { "A verified fuel byte must be the exact value decoded from its retained raw response." }
            require(fuelTypeRequested || (fuelTypeResponse == null && verifiedFuelTypeByte == null))
            require(fuelTypeResponse == null || FUEL_TYPE in supportedPids)
            require(verifiedFuelTypeByte == null || (verifiedVin != null && fuelTypeRequested &&
                verifiedFuelTypeByte in 0..255 &&
                fuelTypeResponse?.let { raw ->
                    CamaroUdsProtocol.parseLfxFuelPidBytes(raw, FUEL_TYPE)?.singleOrNull() == verifiedFuelTypeByte
                } == true)) {
                "A verified fuel-type byte must match its retained raw response."
            }
            require(if(contextRequested) contextResponses.keys==LfxFuelOperatingContext.PIDS.toSet()
                else contextResponses.isEmpty()&&verifiedContextBytes.isEmpty())
            require(contextResponses.all{(pid,reply)->pid in supportedPids||reply==null})
            require(verifiedContextBytes.isEmpty()||verifiedVin!=null)
            require(verifiedContextBytes.all{(pid,data)->
                pid in supportedPids && LfxFuelOperatingContext.valid(pid,data) &&
                    contextResponses[pid]?.let { raw ->
                        LfxFuelOperatingContext.parsePinnedReply(pid, raw) == data
                    } == true
            }) { "Verified operating-context bytes must match their retained raw responses." }
        }
    }

    data class Reading(
        val pid: Int,
        val availability: Availability,
        val percent: Double? = null,
        val raw: Int? = null
    ) {
        init {
            require(pid in PIDS)
            val reported = availability == Availability.REPORTED
            require((percent != null) == reported && (raw != null) == reported)
            require(raw == null || raw in 0..255)
            if (reported) {
                val expected = decodePercentage(pid, requireNotNull(raw))
                require(requireNotNull(percent).isFinite() && kotlin.math.abs(percent - expected) <= 1e-9) {
                    "Decoded fuel value does not match the observed raw PID byte."
                }
            }
        }
    }

    private fun decodePercentage(pid:Int,raw:Int):Double =
        if(pid==ETHANOL) checkNotNull(EthanolContentPidDecoder.decode(byteArrayOf(0x41,0x52,raw.toByte())))
        else raw * 100.0 / 128.0 - 100.0

    /** SAE J1979-DA (2011) Table B62. Codes 0 and reserved values
     * are not a recognized fuel type, but the wire byte remains evidence. */
    data class FuelTypeReading(val availability: Availability, val raw: Int? = null) {
        init {
            require((availability == Availability.REPORTED) == (raw != null))
            require(raw == null || raw in 0..255)
        }
        val mnemonic: String? get() = raw?.let { code -> FUEL_TYPE_CODES.getOrNull(code) }
        /** Only explicit ethanol-capable SAE fuel classes support a FlexFuel-type inference. */
        val isEthanolBlend: Boolean get() = mnemonic?.let { it in setOf("ETH", "BI_ETH", "HYB_ETH") } == true
    }

    private val FUEL_TYPE_CODES = listOf(
        "NONE", "GAS", "METH", "ETH", "DSL", "LPG", "CNG", "PROP", "ELEC",
        "BI_GAS", "BI_METH", "BI_ETH", "BI_LPG", "BI_CNG", "BI_PROP", "BI_ELEC",
        "BI_MIX", "HYB_GAS", "HYB_ETH", "HYB_DSL", "HYB_ELEC", "HYB_MIX", "HYB_REG", "BI_DSL"
    )

    /** Raw context is stored as an immutable packed integer (one or two
     * bytes); numeric accessors do not invent unavailable measurements. */
    data class ContextReading(val pid:Int,val availability:Availability,val raw:Int?=null){
        init{
            val width=requireNotNull(LfxFuelOperatingContext.width(pid))
            require((availability==Availability.REPORTED)==(raw!=null))
            require(raw==null||raw in 0..(if(width==1)255 else 65535))
        }
        val value:Double? get()=raw?.let{v->when(pid){
            LfxFuelOperatingContext.LOAD->v*100.0/255
            LfxFuelOperatingContext.COOLANT->v-40.0
            LfxFuelOperatingContext.RPM->v/4.0
            else->null
        }}
        val fuelSystem1:LfxFuelOperatingContext.Loop? get()=
            raw?.takeIf{pid==LfxFuelOperatingContext.FUEL_SYSTEM}?.let{LfxFuelOperatingContext.loop(it shr 8)}
        val fuelSystem2:LfxFuelOperatingContext.Loop? get()=
            raw?.takeIf{pid==LfxFuelOperatingContext.FUEL_SYSTEM}?.let{LfxFuelOperatingContext.loop(it and 255)}
    }

    data class Snapshot(
        val source: Source,
        val observedAtUtcMillis: Long,
        val readings: List<Reading>,
        val verifiedVin: String? = null,
        val verifiedResponder: String? = null,
        val fuelType: FuelTypeReading? = null,
        val operatingContext:List<ContextReading> = emptyList(),
        /** Exact transport replies retained for provenance; never parsed again as a new measurement. */
        val rawResponses: Map<Int, String> = emptyMap(),
        val rawFuelTypeResponse: String? = null,
        val rawContextResponses: Map<Int, String> = emptyMap()
    ) {
        init {
            require(observedAtUtcMillis > 0L)
            require((verifiedVin == null) == (verifiedResponder == null))
            require(verifiedVin == null || verifiedVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
            require(verifiedResponder == null || verifiedResponder in setOf("7E8", "18DAF110"))
            require(operatingContext.isEmpty()||operatingContext.map{it.pid}==LfxFuelOperatingContext.PIDS)
            require(operatingContext.isEmpty()||verifiedVin!=null)
            require(rawResponses.isEmpty() || verifiedVin != null) {
                "Raw fuel transport replies require the same physically verified identity as the snapshot."
            }
            require(rawFuelTypeResponse == null || verifiedVin != null) {
                "A raw fuel-type reply cannot be detached from its physical ECU identity."
            }
            require(rawContextResponses.isEmpty() || verifiedVin != null) {
                "Raw operating-context replies require a physically verified ECU identity."
            }
            require(rawResponses.values.all { it.isNotBlank() }) {
                "An empty fuel reply is absence of transport data, not a retained raw observation."
            }
            require(rawFuelTypeResponse == null || rawFuelTypeResponse.isNotBlank()) {
                "An empty fuel-type reply cannot be retained as raw evidence."
            }
            require(rawContextResponses.values.all { it.isNotBlank() }) {
                "An empty operating-context reply is absence of transport data, not raw evidence."
            }
            require(rawResponses.keys.all { it in PIDS } && rawResponses.keys.all { it in readings.map(Reading::pid) })
            require(rawResponses.all { (pid, raw) ->
                val reading = readings.first { it.pid == pid }
                reading.availability != Availability.UNSUPPORTED &&
                    (reading.raw?.let { it == CamaroUdsProtocol.parseLfxFuelPidBytes(raw, pid)?.singleOrNull() } ?: true)
            }) { "A raw fuel reply cannot belong to an unsupported PID, and any qualified byte must match that reply." }
            require(rawFuelTypeResponse == null || fuelType != null) {
                "A retained fuel-type reply must belong to a requested fuel-type observation."
            }
            require(rawFuelTypeResponse == null || fuelType?.availability != Availability.UNSUPPORTED) {
                "A raw fuel-type reply cannot belong to an unsupported PID."
            }
            require(rawFuelTypeResponse == null || fuelType?.raw?.let { qualified ->
                CamaroUdsProtocol.parseLfxFuelPidBytes(rawFuelTypeResponse, FUEL_TYPE)?.singleOrNull() == qualified
            } != false)
            require(rawContextResponses.keys.all { pid -> LfxFuelOperatingContext.width(pid) != null })
            require(rawContextResponses.keys.all { pid -> operatingContext.any { it.pid == pid } }) {
                "A retained context reply must belong to a context observation in the same snapshot."
            }
            require(rawContextResponses.all { (pid, raw) ->
                val reading = operatingContext.firstOrNull { it.pid == pid }
                reading != null && reading.availability != Availability.UNSUPPORTED &&
                    (reading.raw?.let { qualified ->
                        LfxFuelOperatingContext.parsePinnedReply(pid, raw)
                            ?.fold(0) { acc, byte -> (acc shl 8) or byte } == qualified
                    } ?: true)
            }) { "A raw context reply cannot belong to an unsupported PID, and any qualified value must match that reply." }
            require(readings.map { it.pid } == PIDS) {
                "Missing or reordered physical fuel readings."
            }
        }
        fun reading(pid: Int): Reading = readings.first { it.pid == pid }
        val ethanolPercent: Double? get() = reading(ETHANOL).percent
        /** A fuel-type-only survey is useful evidence even without ethanol or trim data. */
        val hasReportedFuelData: Boolean get() = readings.any { it.availability == Availability.REPORTED } ||
            fuelType?.availability == Availability.REPORTED
        /** FlexFuel-specific evidence excludes fuel trims alone: PID 06-09 do not prove ethanol capability. */
        val hasReportedFlexFuelSignal: Boolean get() = ethanolPercent != null ||
            fuelType?.isEthanolBlend == true
        /** Always false: physical PID support is not evidence of FlexFuel activation. */
        val flexFuelCalibratedOrSensorVerified: Boolean get() = false
    }

    /** Production entrypoint: only bytes validated against a fresh, stable
     * primary VIN and the responder's own PID support bitmap are decoded. */
    fun inspectVerified(survey: Survey, expectedVin: String, observedAtUtcMillis: Long): Snapshot {
        require(survey.verifiedVin == expectedVin && survey.verifiedResponder != null) {
            "Physical primary ECU VIN was not verified for this fuel survey."
        }
        // An incomplete inventory cannot establish absence. It must not
        // erase a positive, independently responder-verified measurement.
        // Never promote unverified raw text or an unadvertised PID.
        fun missing(pid:Int):Availability = when {
            survey.firstUnresolvedPid?.let{pid>=it}==true -> Availability.NO_VALID_RESPONSE
            pid !in survey.supportedPids -> Availability.UNSUPPORTED
            else -> Availability.NO_VALID_RESPONSE
        }
        val readings=PIDS.map{pid->
            val raw=survey.verifiedBytes[pid]
            if(raw!=null&&pid in survey.supportedPids&&!survey.responses[pid].isNullOrBlank()&&raw in 0..255)
                Reading(pid,Availability.REPORTED,decodePercentage(pid,raw),raw)
            else Reading(pid,missing(pid))
        }
        val fuelType = if (survey.fuelTypeRequested) {
            val raw=survey.verifiedFuelTypeByte
            if(raw!=null&&FUEL_TYPE in survey.supportedPids&&!survey.fuelTypeResponse.isNullOrBlank()&&raw in 0..255)
                FuelTypeReading(Availability.REPORTED,raw)
            else FuelTypeReading(missing(FUEL_TYPE))
        } else null
        val context=if(survey.contextRequested)LfxFuelOperatingContext.PIDS.map{pid->
            val data=survey.verifiedContextBytes[pid]
            if(data!=null&&pid in survey.supportedPids&&!survey.contextResponses[pid].isNullOrBlank()&&
                LfxFuelOperatingContext.valid(pid,data))
                ContextReading(pid,Availability.REPORTED,data.fold(0){acc,v->(acc shl 8) or v})
            else ContextReading(pid,missing(pid))
        }else emptyList()
        return Snapshot(survey.source,observedAtUtcMillis,readings,survey.verifiedVin,survey.verifiedResponder,
            fuelType,context,
            survey.responses.filterValues { !it.isNullOrBlank() }.mapValues { requireNotNull(it.value) },
            survey.fuelTypeResponse?.takeIf { it.isNotBlank() },
            survey.contextResponses.filterValues { !it.isNullOrBlank() }.mapValues { requireNotNull(it.value) })
    }

    /** Invalid raw payload is explicitly unavailable, never 0%. */
    fun inspect(
        survey: Survey,
        rawData: Map<Int, IntArray?>,
        observedAtUtcMillis: Long
    ): Snapshot {
        require(rawData.keys == PIDS.toSet()) { "All fuel PIDs must have a decoding slot." }
        val readings = PIDS.map { pid ->
            // firstUnresolvedPid is the numeric Mode 01 support-page boundary,
            // not a transport interruption or a position in PIDS acquisition order.
            // Keep lower PIDs observable even when a higher support page is unresolved.
            if (survey.firstUnresolvedPid != null && pid >= survey.firstUnresolvedPid) {
                Reading(pid, Availability.NO_VALID_RESPONSE)
            } else if (pid !in survey.supportedPids) {
                Reading(pid, Availability.UNSUPPORTED)
            } else {
                val data = rawData[pid]
                if (survey.responses[pid].isNullOrBlank() ||
                    data == null || data.size != 1 || data[0] !in 0..255) {
                    Reading(pid, Availability.NO_VALID_RESPONSE)
                } else {
                    // Reuse the existing SAE PID 52 decoder, rather than
                    // introducing an independent ethanol conversion formula.
                    val value = decodePercentage(pid,data[0])
                    Reading(pid, Availability.REPORTED, value, data[0])
                }
            }
        }
        return Snapshot(survey.source, observedAtUtcMillis, readings)
    }
}
