package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class DpsConfigurationDocumentReviewTest {
    // Entirely synthetic document shapes, not a GM instance or valid CTS.
    private fun xml(body:String,version:String="01.02.02",root:String="ConfigurationModule") =
        """<$root ECU-CONFIG-SCHEMA-VERSION="$version">$body</$root>""".toByteArray()

    @Test fun exactLocalLiteralsRetainParentAndNotationWithoutInterpretingThem() {
        val bytes=xml("""
            <DidList>
              <Did><DidNo>0123</DidNo><DidLength>2</DidLength><Description>FlexFuel</Description></Did>
              <Did><DidNo>0x0123</DidNo><DidLength>04</DidLength></Did>
            </DidList>
            <DiagnosticAddress>0x7E0</DiagnosticAddress>
        """)
        val r=DpsConfigurationDocumentReview.inspect(bytes)!!
        assertEquals("01.02.02",r.schemaVersion)
        assertEquals(listOf("0123","2","0x0123","04","0x7E0"),r.numericFields.map{it.literal})
        assertEquals(r.numericFields[0].parentOrdinal,r.numericFields[1].parentOrdinal)
        assertNotEquals(r.numericFields[0].parentOrdinal,r.numericFields[2].parentOrdinal)
        assertTrue(r.numericFields.all{it.line>0&&it.elementOrdinal>0})
        assertEquals(1,r.matchingDocumentaryTextNodes)
        assertEquals(64,r.sourceSha256.length)
        assertFalse(r.schemaValidated)
        assertFalse(r.vehicleApplicabilityVerified)
        assertFalse(r.verifiedWriteService)
        assertFalse(r.permitsProgramming)
        val inspected=CalibrationFileInspector.inspect("renamed.bin",bytes)
        assertEquals(CalibrationFileFormat.EXTERNAL_DEFINITION,inspected.format)
        assertFalse(inspected.valid)
        assertEquals(r,inspected.gmDpsDocumentEvidence)
        assertTrue(inspected.addressRanges.isEmpty())
    }

    @Test fun recognizesConfigurationDocumentAfterAsciiWhitespacePrefix() {
        val document = "\\t\\r\\n" + xml("<DidNo>0123</DidNo>").toString(Charsets.UTF_8)
        val report = DpsConfigurationDocumentReview.inspect(document.toByteArray())
        assertNotNull(report)
        assertEquals(listOf("0123"), report!!.numericFields.map { it.literal })
    }

    @Test fun grammarNamespaceAndNestedNumericTextNeverBecomeDocumentLiterals() {
        val xsd="""<xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema"><xs:element name="ConfigurationModule"/></xs:schema>"""
        assertNull(DpsConfigurationDocumentReview.inspect(xsd.toByteArray()))
        assertNull(DpsConfigurationDocumentReview.inspect(xml("<DidNo>1234</DidNo>","99.00.00")))
        assertNull(DpsConfigurationDocumentReview.inspect(xml("<DidNo>1234</DidNo>",root="TemplateModule")))
        val report=DpsConfigurationDocumentReview.inspect(xml("""
            <DidList xmlns:n="urn:synthetic"><n:DidNo>1234</n:DidNo>
            <DidNo>12<Other/>34</DidNo><DidLength>2</DidLength></DidList>
        """))!!
        assertEquals(listOf("2"),report.numericFields.map{it.literal})
        val psa=DpsConfigurationDocumentReview.inspect(xml("<ReadConfigMessage/>","09.00.03","TemplateModule"))!!
        assertEquals(DpsConfigurationDocumentReview.Family.PSA_MARKED_SCHEMA_FAMILY,psa.family)
        assertFalse(psa.vehicleApplicabilityVerified)
    }

    @Test fun cooperativelyCancelsWhileScanningLongWhitespacePrefix() {
        val whitespace = ByteArray(64 * 1024) { 0x20 }
        var calls = 0
        try {
            DpsConfigurationDocumentReview.inspect(whitespace) {
                if (++calls == 2) throw CancellationException("Whitespace scan cancellation")
            }
            fail("Whitespace prefix scan must be cancellable")
        } catch (_: CancellationException) {
            assertEquals(2, calls)
        }
    }

    @Test fun refusesDtdDepthMalformedXmlAndCooperativelyCancels() {
        val dtd="""<!DOCTYPE ConfigurationModule [<!ENTITY x "1234">]><ConfigurationModule ECU-CONFIG-SCHEMA-VERSION="01.02.02"><DidNo>&x;</DidNo></ConfigurationModule>"""
        assertNull(DpsConfigurationDocumentReview.inspect(dtd.toByteArray()))
        assertNull(DpsConfigurationDocumentReview.inspect(xml("<DidNo>1234")))
        assertNull(DpsConfigurationDocumentReview.inspect(xml("<N>".repeat(65)+"<DidNo>1234</DidNo>"+"</N>".repeat(65))))
        val report=DpsConfigurationDocumentReview.inspect(xml("<DidNo>1234</DidNo>".repeat(1025)))!!
        assertEquals(1024,report.numericFields.size)
        assertTrue(report.numericFieldsTruncated)
        var calls=0
        try {
            DpsConfigurationDocumentReview.inspect(xml("<DidNo>1234</DidNo>".repeat(50))){
                if(++calls==5)throw CancellationException("Synthetic cancellation")
            }
            fail("Cancellation must propagate")
        } catch (_:CancellationException) {}
    }
}
