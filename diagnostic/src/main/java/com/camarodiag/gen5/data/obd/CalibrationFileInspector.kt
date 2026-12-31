package com.camarodiag.gen5.data.obd

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import java.util.Locale
import java.util.concurrent.CancellationException

enum class CalibrationFileFormat(val label: String) {
    RAW_BINARY("BIN / raw binary"),
    INTEL_HEX("Intel HEX"),
    MOTOROLA_S_RECORD("Motorola S-record"),
    ZIP_ARCHIVE("Archive de cartographie (ZIP)"),
    GM_DPS_UTILITY("GM DPS - utilitaire de maintenance (non exécutable)"),
    GM_DPS_CONFIG_SCHEMA("GM DPS - schéma de configuration ECU XSD (non exécutable)"),
    EXTERNAL_DEFINITION("Définition de tables externe"),
    EXTERNAL_TUNE_PROJECT("Projet de cartographie externe (conservé tel quel)"),
    UNKNOWN("Fichier externe non reconnu")
}

data class CalibrationAddressRange(val start: Long, val endInclusive: Long) {
    val length: Long get() = endInclusive - start + 1
}

data class CalibrationFileInspection(
    val format: CalibrationFileFormat,
    val valid: Boolean,
    val summary: String,
    val payloadBytes: Long,
    val recordCount: Int,
    val addressRanges: List<CalibrationAddressRange>,
    val checksumValidation: String,
    val warnings: List<String>,
    val maintenanceUtilityNotCalibration: Boolean = false,
    val gmDpsArchiveEvidence: DpsUtilityArchiveReview.Report? = null,
    val gmDpsTemplateEvidence: DpsArchiveTemplateReview.Report? = null,
    val gmDpsTemplateBundleEvidence: DpsSpatTemplateBundleReview.Report? = null,
    val gmDpsSchemaEvidence: DpsConfigurationSchemaReview.Report? = null,
    val gmDpsStandaloneBinaryFraming: DpsUtilityArchiveReview.UtilityFraming? = null,
    val gmDpsDocumentEvidence: DpsConfigurationDocumentReview.Report? = null
)

/**
 * Read-only structural inspection for common calibration dump formats.
 *
 * This class never changes a file, infers ECU compatibility, fixes checksums or
 * creates a flash image. CRC32/SHA-256 are file-integrity hashes, not GM ECU
 * calibration checksums.
 */
object CalibrationFileInspector {

    private const val MAX_RECORDS = 2_000_000
    // Intel HEX permits at most 255 data bytes (521 encoded characters
    // including ':'); S-record's maximum is 514. One shared ceiling is safe.
    private const val MAX_TEXT_RECORD_CHARS = 521

    private data class BoundedTextLine(val text: String, val exceedsLimit: Boolean)

    /**
     * Splits ASCII record files directly from their byte array. A hostile
     * multi-megabyte line cannot force a second multi-megabyte String, and
     * cancellation is checked while scanning even a single long line.
     * ASCII whitespace at line edges is ignored, matching the former trim().
     */
    private fun boundedAsciiLines(
        content: ByteArray,
        guard: () -> Unit
    ): Sequence<BoundedTextLine> = sequence {
        var index = 0
        var line = StringBuilder()
        var pendingWhitespace = 0
        var exceedsLimit = false

        fun appendCharacter(character: Char) {
            if (line.length < MAX_TEXT_RECORD_CHARS + 1) line.append(character)
            if (line.length > MAX_TEXT_RECORD_CHARS) exceedsLimit = true
        }

        while (index < content.size) {
            if ((index and 0xFFF) == 0) guard()
            val value = content[index].toInt() and 0xFF
            if (value == 0x0A || value == 0x0D) {
                yield(BoundedTextLine(line.toString(), exceedsLimit))
                line = StringBuilder()
                pendingWhitespace = 0
                exceedsLimit = false
                if (value == 0x0D && index + 1 < content.size &&
                    content[index + 1] == 0x0A.toByte()) index++
            } else if (value == 0x20 || value in 0x09..0x0C) {
                if (line.isNotEmpty()) pendingWhitespace++
            } else {
                if (pendingWhitespace > 0) {
                    repeat(minOf(pendingWhitespace, MAX_TEXT_RECORD_CHARS + 1)) {
                        appendCharacter(' ')
                    }
                    pendingWhitespace = 0
                    if (exceedsLimit) {
                        yield(BoundedTextLine(line.toString(), true))
                        return@sequence
                    }
                }
                appendCharacter(value.toChar())
                if (exceedsLimit) {
                    yield(BoundedTextLine(line.toString(), true))
                    return@sequence
                }
            }
            index++
        }
        if (line.isNotEmpty() || exceedsLimit) yield(BoundedTextLine(line.toString(), exceedsLimit))
    }
    private const val MAX_ADDRESS_SPAN = 64L * 1024L * 1024L
    private const val MAX_ARCHIVE_ENTRIES = 1_000
    private const val MAX_ARCHIVE_UNCOMPRESSED_BYTES = 128L * 1024L * 1024L
    private const val MAX_ARCHIVE_DISPLAY_ENTRIES = 30
    /** Names are solely a fail-closed classification signal, never proof that
     * an archive belongs to GM or is applicable to a physical controller. */
    private fun isKnownUtilityName(name: String): Boolean {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        return Regex("""calfil[0-9]{2}\.DTM""", RegexOption.IGNORE_CASE).matches(base) ||
            base.startsWith("Set_MEC_to_zero_", ignoreCase = true) ||
            base.startsWith("UDS_SetMecToZero_", ignoreCase = true) ||
            base.startsWith("SetMecToZero_", ignoreCase = true) ||
            base.startsWith("ClearSBAT_DID_", ignoreCase = true) ||
            base.endsWith("_MecToZero.bin", ignoreCase = true)
    }

    private fun utilityNotCalibration(bytes: Long, count: Int,
        evidence: DpsUtilityArchiveReview.Report? = null,
        templateEvidence: DpsArchiveTemplateReview.Report? = null,
        bundleEvidence: DpsSpatTemplateBundleReview.Report? = null,
        standaloneFraming: DpsUtilityArchiveReview.UtilityFraming? = null
    ): CalibrationFileInspection =
        CalibrationFileInspection(
            CalibrationFileFormat.GM_DPS_UTILITY, valid = false,
            summary = "Archive ou fichier utilitaire DPS/MEC/SBAT : ce n'est pas une cartographie ECU importable.",
            payloadBytes = bytes, recordCount = count, addressRanges = emptyList(),
            checksumValidation = "Authenticité constructeur et compatibilité ECU non vérifiées",
            warnings = listOf(
                "Ne pas interpréter ce fichier comme un firmware, un compteur kilométrique ou une cartographie FlexFuel.",
                "Les utilitaires de programmation et d'antidémarrage ne sont pas exécutés par CamaroDiag."
            ),
            maintenanceUtilityNotCalibration = true,
            gmDpsArchiveEvidence = evidence,
            gmDpsTemplateEvidence = templateEvidence,
            gmDpsTemplateBundleEvidence = bundleEvidence,
            gmDpsStandaloneBinaryFraming = standaloneFraming
        )

    private val externalTuneProjectExtensions = setOf(
        "ctz", "coz", "ols", "olsx", "ptm", "ptx", "xpr", "7z", "rar"
    )

    fun inspect(fileName: String, content: ByteArray): CalibrationFileInspection =
        inspect(fileName, content) {}

    fun inspect(fileName: String, content: ByteArray, guard: () -> Unit): CalibrationFileInspection {
        guard()
        if (content.isEmpty()) return invalid(CalibrationFileFormat.UNKNOWN, "Fichier vide.", "Empty file.")
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension == "xsd") {
            val schema = DpsConfigurationSchemaReview.inspect(fileName, content)
            if (schema != null) return CalibrationFileInspection(
                format = CalibrationFileFormat.GM_DPS_CONFIG_SCHEMA,
                valid = false,
                summary = "Schéma XSD de configuration ECU GM DPS, sans données ECU et sans exécution.",
                payloadBytes = content.size.toLong(),
                recordCount = schema.topLevelElementCount,
                addressRanges = emptyList(),
                checksumValidation = "Schéma XML identifié, compatibilité ECU non vérifiée",
                warnings = listOf("Un XSD spécifie la structure de documents, pas un service ou une commande ECU."),
                gmDpsSchemaEvidence = schema
            )
        }
        // Recognize configuration-shaped XML by content, not the extension.
        // A recognized renamed configuration document is not a raw calibration.
        val document = DpsConfigurationDocumentReview.inspect(content, guard)
        if (document != null) return CalibrationFileInspection(
            format = CalibrationFileFormat.EXTERNAL_DEFINITION,
            valid = false,
            summary = "Document XML de configuration DPS candidat, non validé par le schéma et non exécutable.",
            payloadBytes = content.size.toLong(),
            recordCount = document.elements,
            addressRanges = emptyList(),
            checksumValidation = "Empreinte documentaire seulement ; origine et applicabilité non vérifiées",
            warnings = listOf("Les champs DID/adresse restent des littéraux documentaires, sans service ni autorisation validés."),
            gmDpsDocumentEvidence = document
        )
        if (isKnownUtilityName(fileName) && !isZipArchive(content)) {
            return utilityNotCalibration(content.size.toLong(), 0,
                templateEvidence = DpsArchiveTemplateReview.inspect(fileName, content),
                standaloneFraming = if (extension == "bin")
                    DpsUtilityArchiveReview.inspectBinaryFraming(content) else null)
        }
        // A 143-byte DPS Utility File does not become an ECU firmware image
        // merely because someone renamed it to an ordinary .bin filename.
        // Fail closed on the observed 24+7*16+7 byte layout: metadata only.
        if (extension == "bin") {
            val framing = DpsUtilityArchiveReview.inspectBinaryFraming(content)
            if (framing != null) return utilityNotCalibration(
                content.size.toLong(), 0, standaloneFraming = framing)
        }
        return when {
            isZipArchive(content) -> inspectZipArchive(content, fileName, guard)
            extension in externalTuneProjectExtensions -> externalTuneProjectInspection(content.size.toLong(), extension)
            extension in setOf("xdf", "a2l", "xml", "mapdef", "dam", "dcm") -> externalDefinitionInspection(content.size.toLong(), extension)
            extension in setOf("hex", "ihx") -> inspectIntelHex(content, guard)
            extension in setOf("s19", "srec", "s28", "s37", "mot") -> inspectSRecord(content, guard)
            extension in setOf("bin", "rom", "ori", "mod", "cal", "img") ->
                CalibrationFileInspection(
                    CalibrationFileFormat.RAW_BINARY, true,
                    "Fichier binaire brut : structure interne non interprétée.",
                    content.size.toLong(), 0, emptyList(), "Sans checksum de format",
                    listOf("Le SHA-256/CRC32 ne valide ni la compatibilité ECU ni le checksum GM.")
                )
            else -> {
                // Inspect only the first non-whitespace ASCII bytes. Decoding the
                // entire unknown binary as a String duplicates potentially huge
                // firmware images just to identify a two-character text prefix.
                val prefixOffset = firstNonWhitespaceAsciiOffset(content, guard)
                val hasIntelHexPrefix = prefixOffset < content.size &&
                    content[prefixOffset] == ':'.code.toByte()
                val hasSRecordPrefix = prefixOffset < content.size - 1 &&
                    content[prefixOffset] == 'S'.code.toByte() &&
                    content[prefixOffset + 1] in byteArrayOf(
                        '0'.code.toByte(), '1'.code.toByte(), '2'.code.toByte(), '3'.code.toByte()
                    )
                when {
                    hasIntelHexPrefix -> inspectIntelHex(content, guard)
                    hasSRecordPrefix -> inspectSRecord(content, guard)
                    else -> CalibrationFileInspection(
                        CalibrationFileFormat.UNKNOWN, false,
                        "Format de fichier non reconnu ; données conservées sans interprétation.",
                        content.size.toLong(), 0, emptyList(), "Non vérifié",
                        listOf("Importer un BIN, Intel HEX (.hex) ou Motorola S-record (.s19/.srec) pour une inspection structurelle.")
                    )
                }
            }
        }
    }

    /**
     * Returns the first non-ASCII-whitespace byte without materializing a
     * String proportional to the input image. The guard keeps pathological
     * whitespace-only inputs cancellable as well.
     */
    private fun firstNonWhitespaceAsciiOffset(content: ByteArray, guard: () -> Unit): Int {
        for (index in content.indices) {
            if (index % 4096 == 0) guard()
            val value = content[index].toInt() and 0xFF
            if (value != 0x20 && value !in 0x09..0x0D) return index
        }
        return content.size
    }

    private fun isZipArchive(content: ByteArray): Boolean =
        content.size >= 4 &&
            content[0] == 0x50.toByte() &&
            content[1] == 0x4B.toByte() &&
            (
                (content[2] == 0x03.toByte() && content[3] == 0x04.toByte()) ||
                (content[2] == 0x05.toByte() && content[3] == 0x06.toByte()) ||
                (content[2] == 0x07.toByte() && content[3] == 0x08.toByte())
            )

    /**
     * Archives are imported byte-for-byte. Inspection lists a bounded set of
     * members but does not extract or decode vendor-specific binary payloads.
     */
    private fun inspectZipArchive(content: ByteArray, fileName: String, guard: () -> Unit): CalibrationFileInspection {
        val entries = mutableListOf<String>()
        val suffixes = linkedSetOf<String>()
        var entryCount = 0
        var uncompressedBytes = 0L
        var utilityMemberSeen = false
        return try {
            ZipInputStream(ByteArrayInputStream(content)).use { zip ->
                val buffer = ByteArray(8192)
                while (true) {
                    guard()
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) {
                        entryCount++
                        if (entryCount > MAX_ARCHIVE_ENTRIES) {
                            return CalibrationFileInspection(
                                CalibrationFileFormat.ZIP_ARCHIVE, false,
                                "Archive détectée, mais nombre de fichiers internes supérieur à la limite d'inspection.",
                                content.size.toLong(), entryCount, emptyList(), "Inspection interrompue",
                                listOf("L'archive originale reste importée sans extraction.")
                            )
                        }
                        val name = entry.name.replace('\\', '/')
                        if (isKnownUtilityName(name)) utilityMemberSeen = true
                        if (entries.size < MAX_ARCHIVE_DISPLAY_ENTRIES) entries += name.take(160)
                        name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                            .takeIf(String::isNotBlank)?.let(suffixes::add)
                        while (true) {
                            guard()
                            val read = zip.read(buffer)
                            if (read < 0) break
                            uncompressedBytes += read
                            if (uncompressedBytes > MAX_ARCHIVE_UNCOMPRESSED_BYTES) {
                                return CalibrationFileInspection(
                                    CalibrationFileFormat.ZIP_ARCHIVE, false,
                                    "Archive détectée ; limite de décompression d'inspection atteinte.",
                                    content.size.toLong(), entryCount, emptyList(), "Inspection interrompue",
                                    listOf("Archive conservée telle quelle ; aucun fichier interne n'a été extrait.")
                                )
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
            guard()
            // The same small ZIPs used for DPS programming utilities contain
            // .bin files, but are not calibration dumps. Recognize before the
            // generic "importable calibration archive" branch, including when
            // the enclosing ZIP has been renamed.
            if (isKnownUtilityName(fileName) || utilityMemberSeen) {
                // Source identification is deliberately separate from parser
                // acceptance. An invalid DPS archive stays non-calibration,
                // but cannot obtain structural evidence by filename alone.
                val evidence = runCatching {
                    DpsUtilityArchiveReview.inspectPackage(ByteArrayInputStream(content))
                }.getOrNull()
                val bundle = runCatching {
                    DpsSpatTemplateBundleReview.inspectPackage(content)
                }.getOrNull()
                return utilityNotCalibration(uncompressedBytes, entryCount,
                    evidence = evidence, bundleEvidence = bundle)
            }
            val details = buildList {
                add("Archive conservée telle quelle ; aucune cartographie interne n'est extraite ou décodée automatiquement.")
                if (entries.isNotEmpty()) add("Fichiers détectés : " + entries.joinToString(", "))
                if (entryCount > entries.size) add("${entryCount - entries.size} autre(s) entrée(s) non affichée(s).")
                if (suffixes.isNotEmpty()) add("Extensions internes : " + suffixes.take(20).joinToString(", "))
            }
            CalibrationFileInspection(
                CalibrationFileFormat.ZIP_ARCHIVE,
                valid = entryCount > 0,
                summary = "Archive de cartographie importable : $entryCount fichier(s), $uncompressedBytes octets décompressés inspectés.",
                payloadBytes = uncompressedBytes,
                recordCount = entryCount,
                addressRanges = emptyList(),
                checksumValidation = "Conteneur ZIP lisible ; contenu ECU non vérifié",
                warnings = details
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CalibrationFileInspection(
                CalibrationFileFormat.ZIP_ARCHIVE, false,
                "Archive reconnue mais impossible à inspecter entièrement : ${error.localizedMessage ?: "contenu protégé ou invalide"}.",
                content.size.toLong(), entryCount, emptyList(), "Non vérifié",
                listOf("Le fichier original est conservé sans extraction ni interprétation.")
            )
        }
    }

    private fun externalTuneProjectInspection(size: Long, extension: String) =
        CalibrationFileInspection(
            CalibrationFileFormat.EXTERNAL_TUNE_PROJECT,
            valid = false,
            summary = "Projet de cartographie externe détecté (.$extension) ; format interne non décodé.",
            payloadBytes = size,
            recordCount = 0,
            addressRanges = emptyList(),
            checksumValidation = "Non vérifié",
            warnings = listOf(
                "Le fichier original est conservé octet par octet et peut être exporté.",
                "Pour éditer les tables dans CamaroDiag, exporte depuis le logiciel source une image BIN/ORI/MOD brute et importe une définition de tables vérifiée pour le CAL ID et l'OS exacts.",
                "La détection du conteneur ne valide ni son contenu, ni sa compatibilité ECU, ni sa possibilité de programmation."
            )
        )

    private fun externalDefinitionInspection(size: Long, extension: String) =
        CalibrationFileInspection(
            CalibrationFileFormat.EXTERNAL_DEFINITION, false,
            "Fichier de définition externe .$extension importable et conservé, mais non encore converti en tables CamaroDiag.",
            size, 0, emptyList(), "Non vérifié",
            listOf(
                "Le contenu est conservé à l'identique mais ses adresses, axes, types numériques et facteurs d'échelle ne sont pas appliqués.",
                "Pour modifier les tables hors ligne, convertir la définition vers le modèle TSV documenté puis vérifier chaque offset et chaque facteur sur le CAL ID/OS exact."
            )
        )

    private fun inspectIntelHex(content: ByteArray, guard: () -> Unit): CalibrationFileInspection {
        // Parse bounded lines directly from bytes; never duplicate the whole image as text.
        val lines = boundedAsciiLines(content, guard)
        var baseAddress = 0L
        var recordCount = 0
        var dataBytes = 0L
        var minAddress = Long.MAX_VALUE
        var maxAddress = -1L
        var eofSeen = false
        var startAddressSeen = false
        val ranges = mutableListOf<CalibrationAddressRange>()
        val warnings = mutableListOf<String>()

        for ((rawLineIndex, boundedLine) in lines.withIndex()) {
            if ((rawLineIndex and 0xFF) == 0) guard()
            if (boundedLine.exceedsLimit) return invalid(CalibrationFileFormat.INTEL_HEX, "Enregistrement HEX supérieur à la longueur maximale.", "Intel HEX record exceeds the maximum encoded length.")
            val line = boundedLine.text
            if (line.isEmpty()) continue
            if (recordCount >= MAX_RECORDS) return invalid(CalibrationFileFormat.INTEL_HEX, "Nombre d'enregistrements supérieur à la limite.", "Record count exceeds inspection limit.")
            val lineIndex = recordCount
            if (eofSeen) return invalid(CalibrationFileFormat.INTEL_HEX, "Donnée présente après l'enregistrement EOF.", "Data found after EOF record.")
            if (!line.startsWith(":")) return invalid(CalibrationFileFormat.INTEL_HEX, "Ligne HEX invalide à la ligne ${lineIndex + 1}.", "Invalid HEX line ${lineIndex + 1}.")
            val encoded = line.substring(1)
            if (encoded.length < 10 || encoded.length % 2 != 0) {
                return invalid(CalibrationFileFormat.INTEL_HEX, "Longueur d'enregistrement invalide à la ligne ${lineIndex + 1}.", "Invalid record length at line ${lineIndex + 1}.")
            }
            val record = decodeHex(encoded) ?: return invalid(CalibrationFileFormat.INTEL_HEX, "Caractère HEX invalide à la ligne ${lineIndex + 1}.", "Invalid HEX character at line ${lineIndex + 1}.")
            val count = record[0]
            if (record.size != count + 5) {
                return invalid(CalibrationFileFormat.INTEL_HEX, "Longueur incohérente à la ligne ${lineIndex + 1}.", "Record byte count mismatch at line ${lineIndex + 1}.")
            }
            if ((record.sum() and 0xFF) != 0) {
                return invalid(CalibrationFileFormat.INTEL_HEX, "Checksum Intel HEX incorrect à la ligne ${lineIndex + 1}.", "Intel HEX checksum mismatch at line ${lineIndex + 1}.")
            }
            val address = (record[1] shl 8) or record[2]
            val type = record[3]
            val data = record.copyOfRange(4, 4 + count)
            recordCount++

            when (type) {
                0x00 -> if (count > 0) {
                    if (address + count > 0x10000) {
                        return invalid(CalibrationFileFormat.INTEL_HEX, "Un enregistrement de données traverse une frontière de 64 Kio.", "Intel HEX data record crosses a 64 KiB boundary.")
                    }
                    val start = baseAddress + address
                    val end = start + count - 1
                    if (end < start || end > 0xFFFFFFFFL || end - start > MAX_ADDRESS_SPAN) {
                        return invalid(CalibrationFileFormat.INTEL_HEX, "Adresse hors limite.", "Address is out of range.")
                    }
                    ranges += CalibrationAddressRange(start, end)
                    minAddress = minOf(minAddress, start)
                    maxAddress = maxOf(maxAddress, end)
                    dataBytes += count
                }
                0x01 -> {
                    if (count != 0 || address != 0) return invalid(CalibrationFileFormat.INTEL_HEX, "Enregistrement EOF invalide.", "Invalid EOF record.")
                    eofSeen = true
                }
                0x02 -> {
                    if (count != 2 || address != 0) return invalid(CalibrationFileFormat.INTEL_HEX, "Enregistrement segment étendu invalide.", "Invalid extended segment record.")
                    baseAddress = ((data[0] shl 8) or data[1]).toLong() shl 4
                }
                0x04 -> {
                    if (count != 2 || address != 0) return invalid(CalibrationFileFormat.INTEL_HEX, "Enregistrement adresse linéaire étendue invalide.", "Invalid extended linear address record.")
                    baseAddress = ((data[0] shl 8) or data[1]).toLong() shl 16
                }
                0x03, 0x05 -> {
                    if (count != 4 || address != 0) {
                        return invalid(CalibrationFileFormat.INTEL_HEX, "Enregistrement d'adresse de départ invalide.", "Invalid start-address record.")
                    }
                    if (startAddressSeen) {
                        return invalid(CalibrationFileFormat.INTEL_HEX, "Plusieurs enregistrements d'adresse de départ Intel HEX.", "Multiple Intel HEX start-address records.")
                    }
                    startAddressSeen = true
                }
                else -> return invalid(CalibrationFileFormat.INTEL_HEX, "Type d'enregistrement Intel HEX inconnu : $type.", "Unknown Intel HEX record type: $type.")
            }
        }
        guard()
        if (!eofSeen) return invalid(CalibrationFileFormat.INTEL_HEX, "Enregistrement EOF absent.", "Missing EOF record.")
        if (ranges.isEmpty()) return invalid(CalibrationFileFormat.INTEL_HEX, "Aucune donnée dans le fichier HEX.", "No data records in HEX file.")
        val sorted = ranges.sortedBy { it.start }
        for (i in 1 until sorted.size) {
            if (sorted[i].start <= sorted[i - 1].endInclusive) {
                return invalid(CalibrationFileFormat.INTEL_HEX, "Chevauchement d'adresses dans les enregistrements.", "Overlapping data addresses in records.")
            }
        }
        if (maxAddress - minAddress > MAX_ADDRESS_SPAN) warnings += "Plage d'adresses très étendue ; aucune image mémoire dense n'est construite."
        return CalibrationFileInspection(
            CalibrationFileFormat.INTEL_HEX, true,
            "Intel HEX valide : $recordCount enregistrements, $dataBytes octets de données.",
            dataBytes, recordCount, sorted, "Tous les checksums d'enregistrement sont valides", warnings
        )
    }

    private fun inspectSRecord(content: ByteArray, guard: () -> Unit): CalibrationFileInspection {
        // Parse bounded lines directly from bytes; never duplicate the whole image as text.
        val lines = boundedAsciiLines(content, guard)
        var dataBytes = 0L
        var recordCount = 0
        var terminationSeen = false
        var dataRecordCount = 0
        var countRecordSeen = false
        var dataRecordType: Int? = null
        var headerRecordSeen = false
        val ranges = mutableListOf<CalibrationAddressRange>()
        val warnings = mutableListOf<String>()
        for ((rawLineIndex, boundedLine) in lines.withIndex()) {
            if ((rawLineIndex and 0xFF) == 0) guard()
            if (boundedLine.exceedsLimit) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Enregistrement S-record supérieur à la longueur maximale.", "S-record exceeds the maximum encoded length.")
            val line = boundedLine.text
            if (line.isEmpty()) continue
            if (recordCount >= MAX_RECORDS) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Nombre d'enregistrements supérieur à la limite.", "Record count exceeds inspection limit.")
            val lineIndex = recordCount
            if (terminationSeen) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Donnée après enregistrement de terminaison.", "Data after termination record.")
            if (line.length < 4 || line[0] != 'S' || line[1] !in '0'..'9') {
                return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Enregistrement S invalide à la ligne ${lineIndex + 1}.", "Invalid S-record at line ${lineIndex + 1}.")
            }
            val type = line[1].digitToInt()
            val encoded = line.substring(2)
            if (encoded.length % 2 != 0) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Longueur HEX invalide à la ligne ${lineIndex + 1}.", "Odd HEX length at line ${lineIndex + 1}.")
            val bytes = decodeHex(encoded) ?: return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Caractère HEX invalide à la ligne ${lineIndex + 1}.", "Invalid HEX character at line ${lineIndex + 1}.")
            if (bytes.isEmpty() || bytes.size != bytes[0] + 1) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Champ count incohérent à la ligne ${lineIndex + 1}.", "Count field mismatch at line ${lineIndex + 1}.")
            if ((bytes.sum() and 0xFF) != 0xFF) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Checksum S-record incorrect à la ligne ${lineIndex + 1}.", "S-record checksum mismatch at line ${lineIndex + 1}.")
            val addressWidth = when (type) {
                0, 1, 5, 9 -> 2
                2, 6, 8 -> 3
                3, 7 -> 4
                4 -> return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Type S4 réservé.", "S4 record type is reserved.")
                else -> return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Type S-record inconnu : S$type.", "Unknown S-record type: S$type.")
            }
            val count = bytes[0]
            if (count < addressWidth + 1) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Enregistrement trop court à la ligne ${lineIndex + 1}.", "Record too short at line ${lineIndex + 1}.")
            var address = 0L
            for (i in 0 until addressWidth) address = (address shl 8) or bytes[1 + i].toLong()
            val dataLength = count - addressWidth - 1
            recordCount++
            if (type == 0) {
                if (lineIndex != 0 || headerRecordSeen || address != 0L) {
                    return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Enregistrement d'en-tête S0 dupliqué, déplacé ou avec adresse non nulle.", "Duplicate, misplaced or non-zero-address S0 header record.")
                }
                headerRecordSeen = true
            }
            if (type == 5 || type == 6) {
                if (countRecordSeen || dataLength != 0 || address != dataRecordCount.toLong()) {
                    return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Enregistrement de comptage S5/S6 incohérent.", "Inconsistent S5/S6 record count.")
                }
                countRecordSeen = true
            }
            if (type in 1..3) {
                if (dataLength == 0) {
                    return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Un enregistrement de données S$type doit contenir au moins un octet.", "S$type data record must contain at least one data byte.")
                }
                if (countRecordSeen) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Données présentes après l'enregistrement de comptage S5/S6.", "Data found after S5/S6 count record.")
                if (dataRecordType != null && dataRecordType != type) {
                    return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Types d'enregistrements de données S1/S2/S3 mélangés.", "Mixed S1/S2/S3 data record types.")
                }
                dataRecordType = type
                dataRecordCount++
                val end = address + dataLength - 1
                val maxAddress = (1L shl (addressWidth * 8)) - 1L
                if (end < address || end > maxAddress) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Adresse S-record hors limite.", "S-record address out of range.")
                ranges += CalibrationAddressRange(address, end)
                dataBytes += dataLength
            }
            if (type in setOf(7, 8, 9)) {
                if (dataLength != 0) {
                    return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Un enregistrement de terminaison S$type ne doit pas contenir de données.", "S$type termination record must not contain data.")
                }
                val expectedTermination = when (dataRecordType) {
                    1 -> 9
                    2 -> 8
                    3 -> 7
                    else -> null
                }
                if (expectedTermination == null || type != expectedTermination) {
                    return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Type de terminaison S$type incompatible avec les enregistrements de données.", "S$type termination type does not match data record type.")
                }
                terminationSeen = true
            }
        }
        guard()
        if (!terminationSeen) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Enregistrement de terminaison absent.", "Missing termination record.")
        if (ranges.isEmpty()) return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Aucune donnée dans le fichier S-record.", "No data records in S-record file.")
        val sorted = ranges.sortedBy { it.start }
        for (i in 1 until sorted.size) {
            if (sorted[i].start <= sorted[i - 1].endInclusive) {
                return invalid(CalibrationFileFormat.MOTOROLA_S_RECORD, "Chevauchement d'adresses dans les enregistrements.", "Overlapping data addresses in records.")
            }
        }
        return CalibrationFileInspection(
            CalibrationFileFormat.MOTOROLA_S_RECORD, true,
            "Motorola S-record valide : $recordCount enregistrements, $dataBytes octets de données.",
            dataBytes, recordCount, sorted, "Tous les checksums d'enregistrement sont valides", warnings
        )
    }

    private fun decodeHex(value: String): IntArray? {
        if (value.length % 2 != 0) return null
        return runCatching { value.chunked(2).map { it.toInt(16) }.toIntArray() }.getOrNull()
    }

    private fun invalid(format: CalibrationFileFormat, fr: String, en: String) =
        CalibrationFileInspection(format, false, fr, 0, 0, emptyList(), en, listOf(en))
}
