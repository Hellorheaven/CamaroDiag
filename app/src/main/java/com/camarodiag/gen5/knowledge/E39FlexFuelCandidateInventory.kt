package com.camarodiag.gen5.knowledge

/**
 * Documentary bridge across the already-reviewed 2012 LFX E39 OS 12648907
 * candidate byte windows, separately labelled GDS2 functions and
 * EFILive/HP Tuners parameter names.
 *
 * The three sources have NOT been joined by an independently corroborated
 * before/after calibration change. File offsets are NOT ECU memory addresses,
 * diagnostic identifiers or programming commands. This inventory never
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

    /** Label references reported in the earlier external-tuning research;
     * a label is not an ECU DID or a proven link to any candidate field. */
    val tuningParameterLabels = listOf("B0178", "B0184", "B0185", "B0186")

    /**
     * The user supplied individual HP Tuners files for these ECM editor
     * parameters on 2026-12-13. These editor identifiers are NOT UDS DIDs,
     * ECU memory addresses or a validated match to the candidate BIN offsets.
     * The user has also referred to "301"; earlier documented captures call
     * the enable parameter "201", so treat 301 as unresolved, not an alias.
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
