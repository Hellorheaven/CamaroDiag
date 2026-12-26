package com.camarodiag.gen5.data.obd

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Metadata-only review of the five ECU Configuration XSDs supplied with GM DPS.
 * An XSD describes the SHAPE of a configuration document. It cannot itself
 * prove a valid ECM/BCM command, target VIN, DID, write permission, calibration
 * data, security algorithm or an executable programming operation.
 *
 * In particular, 09.00.xx declares an Ecore 'Psa' package and includes
 * PSA controller choices. It must not be silently treated as Camaro-specific.
 */
object DpsConfigurationSchemaReview {
    enum class Family { GM_DID_CONFIGURATION, PSA_MARKED_MESSAGE_CONFIGURATION }

    /** Names of XML grammar declarations, NOT GM diagnostic commands.
     * Each field describes what a document *could* contain, not an actual
     * request frame, a valid target DID or authorized service. */
    data class GrammarDeclarations(
        val didReadSection: Boolean,
        val didWriteSection: Boolean,
        val diagnosticAddress: Boolean,
        val rpoList: Boolean,
        val modelDesignator: Boolean,
        val readConfigMessage: Boolean,
        val writeConfigMessage: Boolean,
        val securityAccessMethod: Boolean,
        val unlockAlgorithm: Boolean,
        val checksum: Boolean,
        val translationTable: Boolean
    ) {
        val concreteEcuRequestValidated get() = false
        val permitsProgramming get() = false
    }

    data class Report(
        val schemaVersion: String,
        val family: Family,
        val topLevelElementCount: Int,
        val declaresTemplateModule: Boolean,
        val declaresSecurityAlgorithmTableNumber: Boolean,
        val didWriteScopeChoices: Int,
        val declaresFcpWriteScope: Boolean,
        val declaresMessageWaitAfter: Boolean,
        val declaresNotFoundHandler: Boolean,
        val parameterSourceChoices: Int,
        val declaresPsaEcorePackage: Boolean,
        /** Byte equality to a private, user-supplied specimen, NOT OEM
         * signature verification, origin attestation or ECU compatibility. */
        val matchesSuppliedOriginalBytes: Boolean,
        val grammar: GrammarDeclarations
    ) {
        val applicableEcuVerified get() = false
        val verifiedReadService get() = false
        val verifiedWriteService get() = false
        val permitsProgramming get() = false
    }

    // Fingerprints of the exact five privately supplied schema files. Their
    // raw XSD bytes are never bundled in the app or published in Knowledge.
    // These are NOT authenticated GM certificates or authorized operations.
    private val sourceSha256ByVersion = mapOf(
        "01.02.00" to "244e2ee1773505e1f0adfe67d9c44e5b6dcb4c4f53537462006bfa62adbac775",
        "01.02.01" to "ee96789a1b176678176b2ecd7db3028fc43789b7b5bc19a16bc03d9578eff52d",
        "01.02.02" to "cdf6bb1730ac55de3c28202bf286b87ac7adb823e2556c0f28f9a7a91e927e89",
        "09.00.01" to "9e09447431d76758302aeef65ac09c2e1d298864c8f171b8b4d3d81e2f1d1c84",
        "09.00.03" to "db0dcd763c62e657a38e3f3ffef151f468115e7f7900107c9f2a13802e705ab7"
    )
    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return try {
            buildString(64) {
                for (byte in digest) {
                    val value = byte.toInt() and 0xff
                    append("0123456789abcdef"[value ushr 4])
                    append("0123456789abcdef"[value and 15])
                }
            }
        } finally {
            digest.fill(0)
        }
    }

    private const val XSD_NS = "http://www.w3.org/2001/XMLSchema"
    private const val ECORE_NS = "http://www.eclipse.org/emf/2002/Ecore"
    private const val MAX_XSD_BYTES = 64 * 1024
    private val sourceName = Regex(
        """(?:01\.02\.(?:00|01|02)|09\.00\.(?:01|03))\.xsd""",
        RegexOption.IGNORE_CASE
    )

    private fun elements(root: Element, localName: String): List<Element> {
        val nodes = root.getElementsByTagNameNS(XSD_NS, localName)
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun hasElement(root: Element, name: String): Boolean =
        elements(root, "element").any { it.getAttribute("name") == name }

    private fun enumerationValues(root: Element, namedType: String): List<String> {
        val target = (elements(root, "simpleType") + elements(root, "complexType"))
            .firstOrNull { it.getAttribute("name") == namedType } ?: return emptyList()
        return elements(target, "enumeration").map { it.getAttribute("value") }
    }

    private fun parseSafely(bytes: ByteArray): Document? = runCatching {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        factory.setXIncludeAware(false)
        factory.setExpandEntityReferences(false)
        factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }.getOrNull()

    fun inspect(fileName: String, source: ByteArray): Report? {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\')
        if (!sourceName.matches(base) || source.size !in 1..MAX_XSD_BYTES) return null
        val version = base.substringBeforeLast('.')
        val root = parseSafely(source)?.documentElement ?: return null
        if (root.namespaceURI != XSD_NS || root.localName != "schema") return null
        val fixedVersion = elements(root, "attribute").singleOrNull {
            it.getAttribute("name") == "ECU-CONFIG-SCHEMA-VERSION"
        }?.getAttribute("fixed")
        if (fixedVersion != version) return null

        val isPsaFamily = version.startsWith("09.")
        val packageName = root.getAttributeNS(ECORE_NS, "package")
        if (isPsaFamily && packageName != "Psa") return null
        if (!isPsaFamily && packageName.isNotEmpty()) return null

        val topLevel = (0 until root.childNodes.length)
            .mapNotNull { root.childNodes.item(it) as? Element }
            .count { it.namespaceURI == XSD_NS && it.localName == "element" }
        val hasTemplate = hasElement(root, "TemplateModule")
        val hasSecurityTableNo = hasElement(root, "SecurityAlgoTableNo")
        val didWriteScopes = enumerationValues(root, "DidWriteScopeType")
        val sourceChoices = enumerationValues(root, "ParameterType")
        val hasWaitAfter = hasElement(root, "WaitAfter")
        val hasNotFound = hasElement(root, "NotFound")
        if (isPsaFamily) {
            if (topLevel != 2 || !hasTemplate || !hasElement(root, "TxMessage") ||
                didWriteScopes.isNotEmpty() || hasSecurityTableNo ||
                enumerationValues(root, "EcuType").none { it == "GM" }) return null
            val newer = version == "09.00.03"
            if (hasWaitAfter != newer || hasNotFound != newer ||
                sourceChoices.size != (if (newer) 14 else 12)) return null
        } else {
            if (topLevel != 1 || hasTemplate || !hasElement(root, "DidList") ||
                hasWaitAfter || hasNotFound || sourceChoices.isNotEmpty()) return null
            val newer = version != "01.02.00"
            val fcp = version == "01.02.02"
            if (hasSecurityTableNo != newer ||
                didWriteScopes.size != (if (fcp) 7 else 3) ||
                ("FCP only" in didWriteScopes) != fcp) return null
        }
        val grammar = GrammarDeclarations(
            didReadSection = hasElement(root, "ReadSection"),
            didWriteSection = hasElement(root, "WriteSection"),
            diagnosticAddress = hasElement(root, "DiagnosticAddress"),
            rpoList = hasElement(root, "RpoList"),
            modelDesignator = hasElement(root, "ModelDesignator"),
            readConfigMessage = hasElement(root, "ReadConfigMessage"),
            writeConfigMessage = hasElement(root, "WriteConfigMessage"),
            securityAccessMethod = hasElement(root, "SecurityAccessMethod"),
            unlockAlgorithm = hasElement(root, "UnlockAlgo"),
            checksum = hasElement(root, "Checksum"),
            translationTable = hasElement(root, "TranslationTable")
        )
        return Report(
            version,
            if (isPsaFamily) Family.PSA_MARKED_MESSAGE_CONFIGURATION
                else Family.GM_DID_CONFIGURATION,
            topLevel, hasTemplate, hasSecurityTableNo, didWriteScopes.size,
            "FCP only" in didWriteScopes, hasWaitAfter, hasNotFound,
            sourceChoices.size, packageName == "Psa",
            sha256(source) == sourceSha256ByVersion[version],
            grammar
        )
    }
}
