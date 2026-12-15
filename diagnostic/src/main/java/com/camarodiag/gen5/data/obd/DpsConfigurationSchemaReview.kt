package com.camarodiag.gen5.data.obd

import java.io.ByteArrayInputStream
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
        val declaresPsaEcorePackage: Boolean
    ) {
        val applicableEcuVerified get() = false
        val verifiedReadService get() = false
        val verifiedWriteService get() = false
        val permitsProgramming get() = false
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
        return Report(
            version,
            if (isPsaFamily) Family.PSA_MARKED_MESSAGE_CONFIGURATION
                else Family.GM_DID_CONFIGURATION,
            topLevel, hasTemplate, hasSecurityTableNo, didWriteScopes.size,
            "FCP only" in didWriteScopes, hasWaitAfter, hasNotFound,
            sourceChoices.size, packageName == "Psa"
        )
    }
}
