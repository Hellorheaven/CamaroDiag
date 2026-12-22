package com.camarodiag.gen5.data.obd

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/**
 * Local documentary inventory of concrete configuration-shaped XML.
 * Recognition is not schema validation. Never interpret a security method,
 * write scope, parameter value or message as an executable instruction.
 * Neither a document name nor a version attribute proves applicability.
 */
object DpsConfigurationDocumentReview {
    private const val MAX_BYTES = 512 * 1024
    private const val MAX_DEPTH = 64
    private const val MAX_ELEMENTS = 20_000
    private const val MAX_ATTRIBUTES = 32
    private const val MAX_TEXT = 4096
    private const val MAX_NUMERIC_FIELDS = 1024
    private val numericNames = setOf("DidNo", "DidLength", "DiagnosticAddress")
    // Preserve the literal notation. A bare 1234 might be decimal or hex.
    private val numericLiteral = Regex("(?:0[xX][0-9A-Fa-f]{1,8}|[0-9A-Fa-f]{1,8})")
    private val versions = setOf("01.02.00", "01.02.01", "01.02.02", "09.00.01", "09.00.03")
    private val documentaryNames = setOf("DidList","DidNo","DidLength","ReadSection","WriteSection",
        "DiagnosticAddress","ModelDesignator","RpoList","ReadConfigMessage","WriteConfigMessage",
        "SecurityAccessMethod","UnlockAlgo","SecurityAlgoTableNo","Checksum","TranslationTable",
        "TxMessage","WaitAfter","NotFound")
    private val topicPattern = Regex(
        """(?i)(?<![A-Za-z0-9])(?:flex[\s_-]*fuel|fuel[\s_-]+composition|fuel[\s_-]+alcohol|ethanol|e39a?|lfx|camaro)(?![A-Za-z0-9])"""
    )
    enum class Root { CONFIGURATION_MODULE, TEMPLATE_MODULE }
    enum class Family { GM_DID_CONFIGURATION, PSA_MARKED_SCHEMA_FAMILY }
    enum class Section { READ_SECTION, WRITE_SECTION, READ_MESSAGE, WRITE_MESSAGE }
    data class SectionReference(val kind: Section, val ordinal: Int)
    data class NumericField(val element: String, val literal: String, val line: Int,
        val elementOrdinal: Int, val parentOrdinal: Int?,
        val sections: List<SectionReference> = emptyList())
    data class Report(
        val schemaVersion: String,
        val root: Root,
        val family: Family,
        val sourceSha256: String,
        val sourceBytes: Int,
        val elements: Int,
        val declarations: Map<String, Int>,
        val matchingDocumentaryTextNodes: Int,
        val matchingDocumentaryAttributes: Int,
        val numericFields: List<NumericField>,
        val numericFieldsTruncated: Boolean
    ) {
        val schemaValidated get() = false
        val manufacturerAuthenticityVerified get() = false
        val vehicleApplicabilityVerified get() = false
        val verifiedReadService get() = false
        val verifiedWriteService get() = false
        val permitsProgramming get() = false
    }

    private data class Frame(val ordinal: Int, val parentOrdinal: Int?, val name: String,
        val line: Int, val section: Section? = null,
        val value: StringBuilder = StringBuilder(), var hasChild: Boolean = false)

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return try {
            digest.joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 255) }
        } finally {
            digest.fill(0)
        }
    }

    fun inspect(source: ByteArray, guard: () -> Unit = {}): Report? {
        if (source.size !in 1..MAX_BYTES) return null
        // Do not hand arbitrary firmware or ZIP payloads to an XML parser.
        // UTF-8/ASCII and UTF-16 BOMs are recognized without decoding a copy.
        var first = -1
        for (index in source.indices) {
            if ((index and 0xFFF) == 0) guard()
            val value = source[index].toInt() and 255
            if (value != 9 && value != 10 && value != 13 && value != 32) {
                first = index
                break
            }
        }
        val xmlPrefix = first >= 0 && (source[first] == '<'.code.toByte() ||
            (first == 0 && source.size >= 3 && source[0] == 0xEF.toByte() &&
                source[1] == 0xBB.toByte() && source[2] == 0xBF.toByte()) ||
            (first == 0 && source.size >= 2 &&
                ((source[0] == 0xFF.toByte() && source[1] == 0xFE.toByte()) ||
                    (source[0] == 0xFE.toByte() && source[1] == 0xFF.toByte()))))
        if (!xmlPrefix) return null
        guard()
        val handler = object : DefaultHandler() {
            var root: Root? = null
            var version: String? = null
            var elements = 0
            var depth = 0
            var textMatches = 0
            var attributeMatches = 0
            val declarations = linkedMapOf<String, Int>()
            val numericFields = mutableListOf<NumericField>()
            var numericFieldsTruncated = false
            private var locator: org.xml.sax.Locator? = null
            private val stack = mutableListOf<Frame>()
            override fun setDocumentLocator(locator: org.xml.sax.Locator) { this.locator = locator }
            private val text = StringBuilder()
            private fun flushText() {
                if (text.isNotEmpty() && topicPattern.containsMatchIn(text)) textMatches++
                text.setLength(0)
            }
            override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
                guard()
                flushText()
                if (++depth > MAX_DEPTH || ++elements > MAX_ELEMENTS || attributes.length > MAX_ATTRIBUTES)
                    throw SAXException("Configuration shape limit")
                // Do not confuse an XSD grammar with a concrete document.
                if (depth == 1) {
                    if (uri.isNotEmpty()) throw SAXException("Unsupported root namespace")
                    root = when (localName) {
                        "ConfigurationModule" -> Root.CONFIGURATION_MODULE
                        "TemplateModule" -> Root.TEMPLATE_MODULE
                        else -> throw SAXException("Unsupported document root")
                    }
                    version = attributes.getValue("", "ECU-CONFIG-SCHEMA-VERSION")
                    if (version !in versions || (root == Root.TEMPLATE_MODULE && version?.startsWith("09.") != true))
                        throw SAXException("Unsupported configuration version")
                }
                stack.lastOrNull()?.hasChild = true
                val section = if (uri.isEmpty()) when (localName) {
                    "ReadSection" -> Section.READ_SECTION
                    "WriteSection" -> Section.WRITE_SECTION
                    "ReadConfigMessage" -> Section.READ_MESSAGE
                    "WriteConfigMessage" -> Section.WRITE_MESSAGE
                    else -> null
                } else null
                stack.add(Frame(elements, stack.lastOrNull()?.ordinal,
                    if (uri.isEmpty() && localName in numericNames) localName else "",
                    locator?.lineNumber ?: -1, section))
                if (uri.isEmpty() && localName in documentaryNames)
                    declarations[localName] = (declarations[localName] ?: 0) + 1
                for (i in 0 until attributes.length) {
                    val value = attributes.getValue(i)
                    if (value.length > MAX_TEXT) throw SAXException("Attribute size limit")
                    if (topicPattern.containsMatchIn(value)) attributeMatches++
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                guard()
                if (length > MAX_TEXT - text.length) throw SAXException("Text size limit")
                text.append(ch, start, length)
                stack.lastOrNull()?.let { frame ->
                    if (frame.name.isNotEmpty()) {
                        if (length > MAX_TEXT - frame.value.length) throw SAXException("Numeric text size limit")
                        frame.value.append(ch, start, length)
                    }
                }
            }
            override fun endElement(uri: String, localName: String, qName: String) {
                guard()
                flushText()
                val frame = stack.removeAt(stack.lastIndex)
                if (!frame.hasChild && frame.name.isNotEmpty()) {
                    val literal = frame.value.toString().trim()
                    if (numericLiteral.matches(literal)) {
                        if (numericFields.size < MAX_NUMERIC_FIELDS)
                            numericFields += NumericField(frame.name, literal, frame.line, frame.ordinal, frame.parentOrdinal,
                                stack.mapNotNull { ancestor -> ancestor.section?.let { SectionReference(it,ancestor.ordinal) } })
                        else numericFieldsTruncated = true
                    }
                }
                depth--
            }
            override fun endDocument() { flushText() }
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                throw SAXException("External entity prohibited")
            override fun error(e: org.xml.sax.SAXParseException) { throw e }
            override fun fatalError(e: org.xml.sax.SAXParseException) { throw e }
        }
        try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = true
            factory.isValidating = false
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            val reader = factory.newSAXParser().xmlReader
            reader.contentHandler = handler
            reader.entityResolver = handler
            reader.errorHandler = handler
            reader.parse(InputSource(ByteArrayInputStream(source)))
        } catch (_: SAXException) {
            return null
        } catch (_: javax.xml.parsers.ParserConfigurationException) {
            return null
        } catch (_: java.io.IOException) {
            return null
        }
        guard()
        val version = handler.version ?: return null
        val root = handler.root ?: return null
        // A bare versioned root is not meaningful documentary evidence.
        if (handler.depth != 0 || handler.elements < 2 || handler.declarations.isEmpty()) return null
        return Report(version, root,
            if (version.startsWith("01.")) Family.GM_DID_CONFIGURATION else Family.PSA_MARKED_SCHEMA_FAMILY,
            sha256(source), source.size, handler.elements, handler.declarations.toMap(),
            handler.textMatches, handler.attributeMatches, handler.numericFields.toList(),
            handler.numericFieldsTruncated)
    }
}
