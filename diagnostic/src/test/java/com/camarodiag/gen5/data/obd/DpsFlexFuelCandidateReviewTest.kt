package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class DpsFlexFuelCandidateReviewTest {
    private fun xml(body: String, version: String = "01.02.02") =
        DpsConfigurationDocumentReview.inspect(
            """<ConfigurationModule ECU-CONFIG-SCHEMA-VERSION="$version">$body</ConfigurationModule>""".toByteArray())!!

    @Test fun recognizesOnlyTheExistingReadCandidatesWithOriginalNotationAndParent() {
        val document = xml("""
            <DidList>
              <Did><DidNo>0x20A3</DidNo><DidLength>2</DidLength><DidLength>04</DidLength></Did>
              <Did><DidNo>4d04</DidNo><DidLength>1</DidLength></Did>
              <Did><DidNo>8355</DidNo></Did>
              <Did><DidNo>19716</DidNo></Did>
              <Did><DidNo>201</DidNo><DidNo>20220</DidNo><DidNo>330</DidNo>
              <DidNo>3145</DidNo><DidNo>3146</DidNo><DidNo>3147</DidNo><DidNo>3148</DidNo></Did>
            </DidList>
            <DiagnosticAddress>0x20A3</DiagnosticAddress>
        """)
        val r = DpsFlexFuelCandidateReview.inspect(document)!!
        assertEquals(document.sourceSha256, r.sourceSha256)
        assertEquals(listOf(0x20A3,0x4D04,0x20A3,0x4D04),r.matches.map{it.candidateDid})
        assertEquals(listOf(DpsFlexFuelCandidateReview.Notation.EXPLICIT_HEX,
            DpsFlexFuelCandidateReview.Notation.BARE_HEX,
            DpsFlexFuelCandidateReview.Notation.POSSIBLE_DECIMAL,
            DpsFlexFuelCandidateReview.Notation.POSSIBLE_DECIMAL),r.matches.map{it.notation})
        assertEquals(listOf("2","04"),r.matches[0].sameParentLengths.map{it.literal})
        assertEquals(listOf("1"),r.matches[1].sameParentLengths.map{it.literal})
        assertTrue(r.matches[2].sameParentLengths.isEmpty())
        assertFalse(r.parameterSemanticsVerified)
        assertFalse(r.vehicleApplicabilityVerified)
        assertFalse(r.permitsTransmission)
    }

    @Test fun readWriteAndNestedMessageContextsNeverBorrowAddressLiterals() {
        val document = xml("""
            <DiagnosticAddress>0x111</DiagnosticAddress>
            <ReadSection>
                <DiagnosticAddress>0x222</DiagnosticAddress>
                <ReadConfigMessage><DidNo>20A3</DidNo><DiagnosticAddress>0x333</DiagnosticAddress></ReadConfigMessage>
                <ReadConfigMessage><DidNo>4D04</DidNo></ReadConfigMessage>
                <DidNo>20A3</DidNo>
            </ReadSection>
            <WriteSection><DidNo>20A3</DidNo><DiagnosticAddress>0x444</DiagnosticAddress></WriteSection>
            <ReadSection><DidNo>4D04</DidNo></ReadSection>
            <n:ReadSection xmlns:n="urn:fixture"><DidNo>20A3</DidNo><DiagnosticAddress>0x555</DiagnosticAddress></n:ReadSection>
        """)
        val r=DpsFlexFuelCandidateReview.inspect(document)!!
        assertEquals(6,r.matches.size)
        assertEquals(listOf(listOf("0x333"),emptyList(),listOf("0x222"),listOf("0x444"),emptyList(),emptyList()),
            r.matches.map { match -> match.sameSectionAddresses.map { it.literal } })
        assertEquals(listOf(DpsConfigurationDocumentReview.Section.READ_SECTION,
            DpsConfigurationDocumentReview.Section.READ_MESSAGE),r.matches[0].declaration.sections.map{it.kind})
        assertEquals(DpsConfigurationDocumentReview.Section.WRITE_SECTION,r.matches[3].declaration.sections.single().kind)
        assertTrue(r.matches[5].declaration.sections.isEmpty())
        assertFalse(r.permitsTransmission)
        val capped=DpsFlexFuelCandidateReview.inspect(xml("<ReadSection><DidNo>20A3</DidNo>"+
            "<DiagnosticAddress>123</DiagnosticAddress>".repeat(17)+"</ReadSection>"))!!
        assertEquals(16,capped.matches.single().sameSectionAddresses.size)
        assertTrue(capped.matches.single().addressLiteralsTruncated)
        assertTrue(capped.truncated)
    }

    @Test fun preservesTruncationAndDoesNotCompareThe09Family() {
        val capped = DpsFlexFuelCandidateReview.inspect(xml("<DidNo>20A3</DidNo>".repeat(129)))!!
        assertEquals(128,capped.matches.size)
        assertTrue(capped.truncated)
        val lengths = DpsFlexFuelCandidateReview.inspect(xml("<Did><DidNo>20A3</DidNo>"+
            "<DidLength>2</DidLength>".repeat(17)+"</Did>"))!!
        assertEquals(16,lengths.matches.single().sameParentLengths.size)
        assertTrue(lengths.matches.single().lengthLiteralsTruncated)
        assertTrue(lengths.truncated)
        val upstream = DpsFlexFuelCandidateReview.inspect(xml("<DidNo>20A3</DidNo>"+
            "<DidLength>2</DidLength>".repeat(1024)))!!
        assertTrue(upstream.truncated)
        assertTrue(upstream.matches.single().lengthLiteralsTruncated)
        assertNull(DpsFlexFuelCandidateReview.inspect(xml("<DidNo>20A3</DidNo>","09.00.03")))
    }
}
