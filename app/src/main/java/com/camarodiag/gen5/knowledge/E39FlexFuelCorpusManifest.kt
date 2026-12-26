package com.camarodiag.gen5.knowledge

/**
 * Content-addressed index of the 2012 LFX / E39 / OS 12648907 experiment archive.
 * VINs and user/vehicle identifiers are deliberately excluded. The SHA-256 values
 * identify the binary content, not the vehicle or its owner.
 *
 * The 10 full-size BINs were byte-compared against stock-original. HPT raw bytes
 * are present in the archive for only the 3148 and 330 samples. Other HPT entries
 * below describe Library filename metadata only, not parsed HPT contents.
 */
internal object E39FlexFuelCorpusManifest {
    const val OS_ID = 12648907L
    const val BIN_BYTES = 0x300000
    const val ARCHIVE = "CamaroDiag_E39_12648907_FlexFuel_originaux_2026-12-17.zip"
    const val REFERENCE_ID = "stock-original"
    const val REFERENCE_SHA256 = "ea44da6299bd981df99e0664f6f72c0a3245c740c0b6f66d9c1373d0e915f854"

    data class BinSample(
        val id: String,
        val sha256: String,
        val changedOffsets: List<Int>,
        /** Original archive label with VIN deliberately redacted. */
        val sourceLabel: String
    )

    val bins = listOf(
        BinSample("201-enable", "91a6871de0a0dc926eeaadb7b55858c7e8101a6297f01dc8e7ea4ee5b0840e0f",
            listOf(0x38000, 0x38001, 0x38020, 0x38021, 0x48328),
            "2012 Chevy Camaro 3.6 201- 12648907 - [VIN].bin"),
        BinSample("20220-sensor", "644798ca104e7b786462092f723f129f6101c0f614a82537a76df84f7891e400",
            listOf(0x38000, 0x38001, 0x38020, 0x38021, 0x48329),
            "2012 Chevy Camaro 3.6 20220 - 12648907 - [VIN].bin"),
        BinSample("3146-threshold-5pct", "b75f9e246a408554cabdb1860306d3f76dafcfefba46ba6d2b46a67bdc3f4aa7",
            listOf(0x38000, 0x38001, 0x38020, 0x38021, 0x4831c, 0x4831d),
            "2012 Chevy Camaro 3.6 3146 a 5%- 12648907 - [VIN].bin"),
        BinSample("3147-delay-1l", "eef456b71fd9608f88ea678e83b2732a915f915972429cfce9bdce5e068aeed4",
            listOf(0x38000, 0x38020, 0x38021, 0x48311, 0x48312, 0x48313, 0x4831d),
            "2012 Chevy Camaro 3.6 3147 a 1L- 12648907 - [VIN].bin"),
        BinSample("3148-transition-2l", "e898b625eacc092e379614ef18e4e9e5c4fcc34bcea7baaa1579c4860a106938",
            listOf(0x38000, 0x38001, 0x38020, 0x38021, 0x48315, 0x48316, 0x48317),
            "2012 Chevy Camaro 3.6 3148 a 2L- 12648907 - [VIN].bin"),
        BinSample("330-diagnostic", "f06566f15e294885e7e02ebe9a5e836096f160ee2227c4d54b931321fd2840ce",
            listOf(0x28000, 0x28001, 0x28020, 0x28021, 0x29b3e),
            "2012 Chevy Camaro 3.6 330 - 12648907 - [VIN].bin"),
        BinSample("frequency-100hz", "f11ac17833984cb3a87b02546ad21bf723282620cf8ee20516ffccdbfbe4ee25",
            listOf(0x38000, 0x38001, 0x38020, 0x38021, 0x4831e, 0x4831f),
            "2012 Chevy Camaro 3.6 original 100hz- 12648907 - [VIN].bin"),
        BinSample("frequency-110hz", "ec5c8d82d869e4c19814300107f874a2ca9cf1e0faaec33935f1b04dc3f55abb",
            listOf(0x38000, 0x38001, 0x38020, 0x38021, 0x4831e, 0x4831f),
            "2012 Chevy Camaro 3.6 original 110hz- 12648907 - [VIN].bin"),
        BinSample(REFERENCE_ID, REFERENCE_SHA256, emptyList(),
            "2012 Chevy Camaro 3.6 original- 12648907 - [VIN].bin"),
        BinSample("with-flex-fuel", "f4898988e520ad4af82a9b83414cbd8933254bb75c8943da69e46bef49585ff4",
            listOf(0x28000, 0x28001, 0x28020, 0x28021, 0x29b3e,
                0x38000, 0x38001, 0x38020, 0x38021, 0x48328, 0x48329),
            "2012 Chevy Camaro 3.6 with Flex Fuel - 12648907 - [VIN].bin")
    )

    data class RawHptSample(val binSampleId: String, val sha256: String, val bytes: Int, val sourceLabel: String)
    val rawHpts = listOf(
        RawHptSample("3148-transition-2l",
            "c462a8d17b9486b8e35b5bac9733b2489cf09065e9dd979655a8d02b52b6c3b4", 1_331_144,
            "2012 Chevy Camaro 3.6 3148 a 2L- 12648907 - [VIN].hpt"),
        RawHptSample("330-diagnostic",
            "43e7335d3f1208e937506bb69b17d48f00bdafcf275486804e08801e29799198", 1_331_112,
            "2012 Chevy Camaro 3.6 330 - 12648907 - [VIN](1).hpt")
    )

    enum class HptEvidence { LIBRARY_FILENAME_ONLY, RAW_ARCHIVE_BYTES_VERIFIED, NO_EXACT_EDITOR_LABEL_FOUND }
    data class EditorHptInventory(val editorNumber: Int, val evidence: HptEvidence, val bytes: Int? = null)
    val editorHptInventory = listOf(
        EditorHptInventory(201, HptEvidence.LIBRARY_FILENAME_ONLY, 1_331_096),
        EditorHptInventory(20220, HptEvidence.LIBRARY_FILENAME_ONLY, 1_331_096),
        EditorHptInventory(330, HptEvidence.RAW_ARCHIVE_BYTES_VERIFIED, 1_331_112),
        EditorHptInventory(3145, HptEvidence.NO_EXACT_EDITOR_LABEL_FOUND),
        EditorHptInventory(3146, HptEvidence.NO_EXACT_EDITOR_LABEL_FOUND),
        EditorHptInventory(3147, HptEvidence.NO_EXACT_EDITOR_LABEL_FOUND),
        EditorHptInventory(3148, HptEvidence.RAW_ARCHIVE_BYTES_VERIFIED, 1_331_144)
    )

    /** The T43-labelled 2 MiB BIN/HPT pair is a separate Library candidate.
     * Raw bytes were unavailable for inspection; the filename does not prove TCM. */
    data class UnclassifiedLibraryPair(val label: String, val binBytes: Long, val hptBytes: Long,
        val classification: String)
    val t43Pair = UnclassifiedLibraryPair(
        "2012 Camaro 3.6 Flex Fuel T43", 2_097_152, 1_922_968,
        "UNCLASSIFIED_ECM_OR_TCM; T43 filename label is not sufficient evidence"
    )

    val modifiedBins get() = bins.filterNot { it.id == REFERENCE_ID }
    val distinctContentCount get() = bins.map { it.sha256 }.distinct().size
    val allChangesWithinKnownFields get() = bins.all { sample ->
        sample.changedOffsets.all { offset ->
            offset in setOf(0x28000, 0x28001, 0x28020, 0x28021,
                0x38000, 0x38001, 0x38020, 0x38021,
                0x29b3e, 0x4831c, 0x4831d, 0x4831e, 0x4831f,
                0x48328, 0x48329) || offset in 0x48310..0x48317
        }
    }
    /** Checksum repair bytes are identified as common metadata; their checksum
     * algorithm/range is not independently implemented or claimed as validated. */
    const val CHECKSUM_VALIDATION = "NOT_COMPUTED"
}
