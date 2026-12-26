package com.camarodiag.gen5.knowledge

/**
 * Documentary bridge across the already-reviewed 2012 LFX E39 OS 12648907
 * candidate byte windows, separately labelled GDS2 functions and
 * EFILive/HP Tuners parameter names.
 *
 * Individual Camaro LFX 2012 HPT/BIN comparisons reported on 2026-12-13
 * link editor labels with seven experimental file positions. The ten experiment BINs were re-opened on 2026-12-17;
 * file-level associations are corroborated, but OEM diagnostic access is not.
 * File offsets are NOT ECU memory addresses, diagnostic identifiers or
 * programming commands. This inventory never
 * builds or applies a patch and never asserts checksum/flash compatibility.
 * CamaroDiag's FlexFuel activation workflow is targeted OEM parameter access
 * via the physical OBD connector, NOT a full BIN overwrite. These file
 * positions do not establish an OBD write service or identifier.
 */
internal object E39FlexFuelCandidateInventory {
    const val REFERENCE_OS_ID = E39FlexFuelBinaryEvidence.OS

    data class CandidateField(
        val key:String,
        val titleFr:String,
        val titleEn:String,
        val fileStart:Int,
        val length:Int
    ) {
        init { require(fileStart >= 0 && length in 1..4) }
        val bytePositions:List<Int> get() = (fileStart until fileStart+length).toList()
        val relationshipToGds2Validated get()=false
        val relationshipToTuningLabelValidated get()=false
    }

    val fields:List<CandidateField> = listOf(
        CandidateField("activation", "Activation FlexFuel (candidate)", "Candidate FlexFuel activation", 0x48328, 1),
        CandidateField("sensor", "Type de capteur candidat", "Candidate sensor type", 0x48329, 1),
        CandidateField("diagnostic", "Diagnostic capteur candidat", "Candidate sensor diagnostic", 0x29B3E, 1),
        CandidateField("frequency", "Fréquence par défaut candidate", "Candidate default frequency", 0x4831E, 2),
        CandidateField("composition-threshold", "Seuil de composition candidat", "Candidate composition threshold", 0x4831C, 2),
        CandidateField("delay-volume", "Volume de retard candidat", "Candidate delay volume", 0x48310, 4),
        CandidateField("transition-volume", "Volume de transition candidat", "Candidate transition volume", 0x48314, 4)
    )

    // Reference BIN only, see WORKLOG_2026-12-18_E39_READ_TABLE.md.
    // Count exact-width numerical loads, never physical diagnostic reads.
    val referenceLoadCounts = mapOf(
        0x48328 to 8, 0x48329 to 9, 0x29B3E to 2, 0x4831E to 2,
        0x4831C to 1, 0x48310 to 1, 0x48314 to 1
    )

    /** Label references reported in the earlier external-tuning research;
     * a label is not an ECU DID or a proven link to any candidate field. */
    val tuningParameterLabels = listOf("B0178", "B0184", "B0185", "B0186")

    /**
     * The user supplied individual HP Tuners files for these ECM editor
     * parameters on 2026-12-13. These editor identifiers are NOT UDS DIDs,
     * ECU memory addresses or a validated match to the candidate BIN offsets.
     * The operator confirmed on 2026-12-16 that the earlier "301" mention
     * was a typing error: the FlexFuel enable editor parameter is ECM 201.
     */
    data class TuningEditorParameter(val ecmNumber: Int, val label: String)
    val hptLfx2012FlexFuelEditorParameters: List<TuningEditorParameter> = listOf(
        TuningEditorParameter(201, "Flex Fuel Enable/Disable"),
        TuningEditorParameter(20220, "Flex Fuel Sensor/Virtual"),
        TuningEditorParameter(330, "Flex Fuel Sensor Diagnostic"),
        TuningEditorParameter(3145, "Default Frequency"),
        TuningEditorParameter(3146, "Composition Change Threshold"),
        TuningEditorParameter(3147, "Composition Change Delay Volume"),
        TuningEditorParameter(3148, "Composition Change Transition Volume")
    )
    val hptEditorParametersAbsentFromStudiedLfx = listOf(3132, 3133)

    /**
     * Historical one-parameter-at-a-time Camaro 2012 LFX/E39/12648907
     * BIN experiments, separately reported on 2026-12-13. Unlike the three
     * factory-source Camaro dumps, these edits intentionally varied individual
     * HPT settings. Original experiment BIN byte pairs were re-opened on 2026-12-17.
     * Seven field associations are corroborated at file level; the delay-volume
     * experiment also changes one threshold byte, so is not strictly isolated.
     *
     * A mapping to a BIN *file* position is not a DID, an address on the wire,
     * a verified security/programming service, or ECU write authority.
     */
    enum class ExperimentalEvidenceStatus { REPORTED_NOT_SOURCE_RECHECKED, SOURCE_BIN_RECHECKED }
    data class ExperimentalParameterPair(
        val editorNumber: Int,
        val candidateKey: String,
        val oldValueReported: String,
        val newValueReported: String,
        val status: ExperimentalEvidenceStatus = ExperimentalEvidenceStatus.SOURCE_BIN_RECHECKED
    ) {
        val diagnosticWriteIdentifierKnown: Boolean get() = false
        val permitsEcuWrite: Boolean get() = false
    }

    val experimentalHptBinPairs: List<ExperimentalParameterPair> = listOf(
        ExperimentalParameterPair(201, "activation", "00", "01"),
        ExperimentalParameterPair(20220, "sensor", "00", "01"),
        ExperimentalParameterPair(330, "diagnostic", "00", "01"),
        ExperimentalParameterPair(3145, "frequency", "90 Hz", "100 / 110 Hz (two separate BINs)"),
        ExperimentalParameterPair(3146, "composition-threshold", "2 %", "5 %"),
        ExperimentalParameterPair(3147, "delay-volume", "0.20 L", "1 L (threshold also +1 raw count)"),
        ExperimentalParameterPair(3148, "transition-volume", "0.65 L", "2 L")
    ).also { pairs ->
        require(pairs.map { it.editorNumber }.distinct().size == pairs.size)
        require(pairs.map { it.candidateKey }.toSet() == fields.map { it.key }.toSet())
    }


    /**
     * GM GMW3110 (2010), section 8.14 defines a GMLAN WriteDataByIdentifier
     * request 0x3B with a one-byte ECU-specific DID and response 0x7B.
     * This is NOT ISO 14229 UDS 0x2E with its two-byte DID.
     * GM requires an ECU CTS / supplemental diagnostic definition for any
     * application-specific identifier. No FlexFuel DID has been found for
     * the 2012 E39 OS 12648907; no candidate HPT editor number is a DID.
     */
    data class GmlanWriteServiceEvidence(
        val service: Int = 0x3B,
        val positiveReply: Int = 0x7B,
        val diagnosticIdentifierBytes: Int = 1,
        val requiresEcuCtsDefinition: Boolean = true,
        val verifiedFlexFuelDid: Int? = null,
        val physicalServiceSupportVerified: Boolean = false,
        val permitsEcuWrite: Boolean = false
    )
    val gmlanWriteEvidence = GmlanWriteServiceEvidence()

    /** Independent boot/lower-code fingerprint matched in the ten original
     * experiment files, separately from the OS region. Offline evidence only. */
    data class BootProgrammingEvidence(
        val bootPartNumber: Long = 12632286L,
        val matchingOriginalImages: Int = 10,
        val bootHandlersObserved: Set<Int> = setOf(0x34,0x36),
        val separateRuntimeCallbacks: Boolean = true,
        val targetUtilityResolved: Boolean = false,
        val ecuProgrammingVerified: Boolean = false
    )
    val bootProgrammingEvidence=BootProgrammingEvidence()

    /**
     * Research-only mapping of seven already-identified BIN file windows to
     * the two named *file* calibration regions examined for OS 12648907.
     * These are NOT physical flash erase sectors or programming addresses:
     * even a calibration-only OBD operation may update more than these regions.
     *
     * External vendors document calibration-area writes over OBD/CAN for E39
     * and E39A (BitBox Gen1 FIDs 100/97; BitBox Gen2 E39A FID 129;
     * MD Flasher Gen1/2). No verified 12648907-specific service, RAM
     * loader, segment transfer, checksum or recovery is implemented here.
     */
    enum class CalibrationFileRegion(val startInclusive: Int, val endExclusive: Int) {
        ENGINE_DIAGNOSTICS(0x28000, 0x38000),
        ENGINE(0x38000, 0x80000)
    }

    data class WriteMethodEvidence(
        val candidateEditorIdsByRegion: Map<CalibrationFileRegion, Set<Int>>,
        val documentedExternalObdCalibrationAreaMethod: Boolean,
        val targetOsMatchesReference: Boolean?,
        val singleParameterObdWriteVerified: Boolean = false,
        val targetOsProgrammingTransportVerified: Boolean = false,
        val checksumAndRecoveryVerified: Boolean = false,
        val physicalEcuWriteEnabled: Boolean = false
    ) {
        val affectedFileRegions get() = candidateEditorIdsByRegion.keys
        // These are *file* regions, not a byte-accurate ECU erase/write plan.
        val isExecutableObdWritePlan: Boolean get() = false
    }

    fun writeMethodEvidence(modelYear: Int, engineRpo: String,
                            observedOsId: Long?): WriteMethodEvidence? {
        val scope = scope(modelYear, engineRpo, observedOsId) ?: return null
        val group = experimentalHptBinPairs.groupBy { pair ->
            val field = fields.single { it.key == pair.candidateKey }
            CalibrationFileRegion.entries.singleOrNull { region ->
                field.fileStart >= region.startInclusive &&
                    field.fileStart.toLong() + field.length <= region.endExclusive.toLong()
            } ?: error("Candidate FlexFuel BIN window crosses an unknown calibration file region.")
        }.mapValues { (_, pairs) -> pairs.map { it.editorNumber }.toSet() }
        require(group.values.sumOf { it.size } == 7)
        require(group.keys == CalibrationFileRegion.entries.toSet())
        return WriteMethodEvidence(
            candidateEditorIdsByRegion = group,
            documentedExternalObdCalibrationAreaMethod = true,
            targetOsMatchesReference = scope.physicalOsIdMatched
        )
    }

    /** These are catalogue labels observed in the GM Global VAT analysis;
     * not validated requests or measured live vehicle values. */
    val gds2DiagnosticLabels = listOf(
        "Fuel Composition Sensor",
        "Fuel Composition Learn",
        "Fuel Composition Reset",
        "Fuel Alcohol Content"
    )

    data class Scope(
        val referenceOsId:Long,
        val fieldCount:Int,
        val distinctCandidateBytePositions:Int,
        val physicalOsIdMatched:Boolean?,
        val namesToBytesCorroborated:Boolean=false,
        val checksumAndRecoveryVerified:Boolean=false,
        val ecuProgrammingAuthorized:Boolean=false
    )

    fun scope(modelYear:Int, engineRpo:String, observedOsId:Long?):Scope? {
        if(modelYear!=2012 || !engineRpo.equals("LFX",ignoreCase=true)) return null
        val positions=fields.flatMap(CandidateField::bytePositions)
        require(fields.size==7 && positions.distinct().size==15)
        return Scope(REFERENCE_OS_ID, fields.size, positions.distinct().size,
            observedOsId?.let{it==REFERENCE_OS_ID})
    }
}
