package com.camarodiag.gen5.data.obd

import org.junit.Assert.*
import org.junit.Test

class DpsConfigurationSchemaReviewTest {
    private fun schema(version: String): ByteArray {
        val psa = version.startsWith("09.")
        val sec = version != "01.02.00" && !psa
        val fcp = version == "01.02.02"
        val advanced = version == "09.00.03"
        val scope = if (fcp) listOf("All", "Service only", "Manufacturing only",
            "FCP only", "Service and Manufacturing only", "Service and FCP only",
            "Manufacturing and FCP only")
        else listOf("All", "Service only", "Manufacturing only")
        val b = StringBuilder()
        b.append("""<xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" """)
        if (psa) b.append("""xmlns:ecore="http://www.eclipse.org/emf/2002/Ecore" ecore:package="Psa" """)
        b.append(">")
        b.append("""<xs:element name="ConfigurationModule"/>""")
        b.append("<xs:complexType name=\"ConfigurationModuleType\"><xs:attribute name=\"ECU-CONFIG-SCHEMA-VERSION\" fixed=\"")
        b.append(version).append("\"/></xs:complexType>")
        if (psa) {
            b.append("""<xs:element name="TemplateModule"/><xs:element name="TxMessage"/>""")
            b.append("""<xs:complexType name="EcuType"><xs:simpleType><xs:restriction base="xs:string">""")
            b.append("""<xs:enumeration value="PSA"/><xs:enumeration value="GM"/>""")
            b.append("</xs:restriction></xs:simpleType></xs:complexType>")
            b.append("""<xs:complexType name="ParameterType"><xs:simpleType><xs:restriction base="xs:string">""")
            repeat(if (advanced) 14 else 12) { index ->
                b.append("""<xs:enumeration value="CHOICE_""")
                    .append(index).append("\"/>")
            }
            b.append("</xs:restriction></xs:simpleType></xs:complexType>")
            if (advanced) b.append("""<xs:element name="WaitAfter"/><xs:element name="NotFound"/>""")
        } else {
            b.append("""<xs:element name="DidList"/>""")
            if (sec) b.append("""<xs:element name="SecurityAlgoTableNo"/>""")
            b.append("""<xs:simpleType name="DidWriteScopeType"><xs:restriction base="xs:string">""")
            for (value in scope) b.append("<xs:enumeration value=\"")
                .append(value).append("\"/>")
            b.append("</xs:restriction></xs:simpleType>")
        }
        b.append("</xs:schema>")
        // Keep only the schema's actual top-level elements. Other declarations
        // are nested so the fixture matches the inspected structural contract.
        var xml = b.toString()
        for (name in listOf("DidList", "SecurityAlgoTableNo", "TxMessage", "WaitAfter", "NotFound")) {
            val declaration = """<xs:element name="$name"/>"""
            if (xml.contains(declaration)) {
                xml = xml.replace(declaration, "")
                xml = xml.replaceFirst("</xs:complexType>",
                    "<xs:sequence>$declaration</xs:sequence></xs:complexType>")
            }
        }
        return xml.toByteArray(Charsets.UTF_8)
    }

    @Test fun recognizesFiveVersionsWithoutPromotingAnyCommands() {
        for (version in listOf("01.02.00", "01.02.01", "01.02.02",
            "09.00.01", "09.00.03")) {
            val report = requireNotNull(DpsConfigurationSchemaReview.inspect(
                version + ".xsd", schema(version)))
            assertEquals(version,report.schemaVersion)
            // The synthetic XSD has the right shape/version but differs
            // from the original user's exact private XSD SHA-256.
            assertFalse(report.matchesSuppliedOriginalBytes)
            assertFalse(report.verifiedReadService)
            assertFalse(report.verifiedWriteService)
            assertFalse(report.grammar.concreteEcuRequestValidated)
            assertFalse(report.grammar.permitsProgramming)
            assertFalse(report.applicableEcuVerified)
            assertFalse(report.permitsProgramming)
            if (version.startsWith("09.")) {
                assertEquals(DpsConfigurationSchemaReview.Family.PSA_MARKED_MESSAGE_CONFIGURATION,
                    report.family)
                assertTrue(report.declaresPsaEcorePackage)
                assertTrue(report.declaresTemplateModule)
                assertEquals(if (version == "09.00.03") 14 else 12,
                    report.parameterSourceChoices)
            } else {
                assertEquals(DpsConfigurationSchemaReview.Family.GM_DID_CONFIGURATION,
                    report.family)
                assertEquals(if (version == "01.02.02") 7 else 3,
                    report.didWriteScopeChoices)
                assertEquals(version == "01.02.02", report.declaresFcpWriteScope)
                assertFalse(report.declaresPsaEcorePackage)
            }
        }
    }

    @Test fun grammarDeclarationsRemainOnlyDocumentaryOnModifiedSchemas() {
        fun withDeclarations(version: String, names: List<String>): ByteArray {
            val original = schema(version).toString(Charsets.UTF_8)
            val added = names.joinToString("") { name ->
                """<xs:element name="$name"/>"""
            }
            // Nest the added declarations inside the existing type, not
            // at xs:schema top level: its exact top-level element count is
            // part of the structural admission contract.
            val rootType = """<xs:complexType name="ConfigurationModuleType">"""
            return original.replace(rootType,
                rootType + "<xs:sequence>" + added + "</xs:sequence>")
                .toByteArray(Charsets.UTF_8)
        }
        val did = requireNotNull(DpsConfigurationSchemaReview.inspect("01.02.02.xsd",
            withDeclarations("01.02.02", listOf(
                "ReadSection","WriteSection","DiagnosticAddress",
                "RpoList","ModelDesignator"))))
        assertTrue(did.grammar.didReadSection)
        assertTrue(did.grammar.didWriteSection)
        assertTrue(did.grammar.diagnosticAddress)
        assertTrue(did.grammar.rpoList)
        assertTrue(did.grammar.modelDesignator)
        assertFalse(did.matchesSuppliedOriginalBytes)
        assertFalse(did.verifiedReadService)
        assertFalse(did.verifiedWriteService)

        val message = requireNotNull(DpsConfigurationSchemaReview.inspect("09.00.03.xsd",
            withDeclarations("09.00.03", listOf(
                "ReadConfigMessage","WriteConfigMessage",
                "SecurityAccessMethod","UnlockAlgo","Checksum","TranslationTable"))))
        assertTrue(message.grammar.readConfigMessage)
        assertTrue(message.grammar.writeConfigMessage)
        assertTrue(message.grammar.securityAccessMethod)
        assertTrue(message.grammar.unlockAlgorithm)
        assertTrue(message.grammar.checksum)
        assertTrue(message.grammar.translationTable)
        assertFalse(message.matchesSuppliedOriginalBytes)
        assertFalse(message.grammar.permitsProgramming)
    }

    @Test fun mismatchAndDoctypeMustNotBeRecognized() {
        assertNull(DpsConfigurationSchemaReview.inspect("01.02.02.xsd",schema("01.02.01")))
        assertNull(DpsConfigurationSchemaReview.inspect("09.00.02.xsd",schema("09.00.03")))
        assertNull(DpsConfigurationSchemaReview.inspect("09.00.01.xsd",
            schema("09.00.01").toString(Charsets.UTF_8)
                .replace("""ecore:package="Psa" ""","").toByteArray()))
        assertNull(DpsConfigurationSchemaReview.inspect("01.02.01.xsd",
            """<!DOCTYPE schema [<!ENTITY x SYSTEM "file:///etc/hosts">]>
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                &x;</xs:schema>""".toByteArray()))
        assertNull(DpsConfigurationSchemaReview.inspect("01.02.02.xsd",
            ByteArray(64 * 1024 + 1)))
    }
}
