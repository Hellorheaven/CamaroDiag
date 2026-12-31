package com.camarodiag.gen5.knowledge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KnowledgeParserTest {
    private fun fixture() = JSONObject("""
      {"schema":"camarodiag-knowledge-seed-v1","revision":2,
       "sources":[{"id":"fixture","publisher":"Test","title":"Synthetic source","url":"https://example.invalid/ref"}],
       "entries":[{"id":"fixture.entry","topic":"diagnostic",
         "scope":{"make":"Chevrolet","model":"Camaro","year_from":2012,"year_to":2012,"engine":"3.6L LFX"},
         "keywords":["P0300","pression"],"summary":{"fr":"Fiche fictive","en":"Synthetic record"},
         "limitations":{"fr":"Non qualifié","en":"Not qualified"},
         "references":[{"source_id":"fixture","locator":"Section 1"}],
         "evidence_status":"documented_reference","vehicle_verified":false,"execution_authorized":false}]}
    """.trimIndent())
    private fun parse(json: JSONObject) = KnowledgeParser.parse(json.toString().toByteArray(Charsets.UTF_8))
    private fun JSONObject.entry() = getJSONArray("entries").getJSONObject(0)
    @Test fun validBilingualRecordResolvesItsSource() {
        val c=parse(fixture())
        assertEquals(2,c.revision)
        assertEquals("Fiche fictive",c.entries.single().summary.fr)
        assertEquals("fixture",c.entries.single().references.single().source.id)
        assertEquals("2012",c.entries.single().scope["year_from"])
    }
    @Test fun standardizedNumericAndBooleanRestrictionsNeverBecomeConfirmedByOmission() {
        val root=JSONObject("""{"schema":"camarodiag-knowledge-seed-v1","revision":2,
          "sources":[{"id":"fixture","url":"https://example.invalid/ref"}],
          "entries":[{"id":"fixture.entry","make":"Chevrolet","model":"Camaro","year":2012,
            "engine":"LFX","topic":"dtc:P0300","text":"Synthetic check","source_ids":["fixture"],
            "execution_authorized":false,"diagnostic_v2":{
              "schema":"camarodiag-diagnostic-record-v2","record_id":"fixture.entry",
              "evidence":{"execution_authorized":false},
              "applicability":{"requires_individual_verification":false,"variants":[{
                "make":"Chevrolet","model":"Camaro","scope_status":"documented_scope",
                "model_year":{"from":2012,"to":2012},"powertrain":{
                  "engine_descriptor":"LFX","flex_fuel":false,"ethanol_max_percent":0,
                  "displacement_cm3":3600,"cylinders":6,"transmission_codes":["TEST"]
                }
              }]}
            }}]}""")
        val item=parse(root).entries.single()
        val variant=item.variants.single()
        assertEquals("false",variant["flex_fuel"])
        assertEquals("0",variant["ethanol_max_percent"])
        assertEquals("3600",variant["displacement_cm3"])
        assertEquals("6",variant["cylinders"])
        assertEquals("TEST",variant["transmission_codes"])
        assertEquals(KnowledgeApplicability.UNKNOWN,KnowledgeIndex.applicability(item,
            KnowledgeContext("Chevrolet","Camaro",2012,"LFX")))
    }
    @Test fun rejectsWrongSchemaAndUnsafeMetadata() {
        for (root in listOf(
            fixture().put("schema","camarodiag-knowledge-coverage-v1"),
            fixture().also{it.entry().put("execution_authorized",true)},
            fixture().also{it.entry().put("vehicle_verified",true)},
            fixture().also{it.entry().put("execution_authorized","false")},
            fixture().also{it.entry().getJSONObject("scope").put("year_from",2014)},
            fixture().also{it.entry().getJSONObject("scope").put("year_from","2012")},
            fixture().also{it.entry().getJSONArray("references").getJSONObject(0).put("source_id","missing")},
            fixture().also{it.getJSONArray("sources").getJSONObject(0).put("url","file:///private")},
            fixture().also{it.getJSONArray("entries").put(it.entry())},
            fixture().also{it.entry().getJSONObject("limitations").put("en","")}
        )) {
            assertThrows(Exception::class.java) { parse(root) }
        }
        assertThrows(Exception::class.java) { KnowledgeParser.parse(ByteArray(KnowledgeParser.MAX_BYTES+1)) }
        assertThrows(Exception::class.java) { KnowledgeParser.parse(byteArrayOf(0xc3.toByte(),0x28)) }
    }
    @Test fun traceabilitySeparatesReviewDeclarationsFromLocatorsAndVehicleVerification(){
        val root=fixture()
        val entry=root.entry()
        val source=root.getJSONArray("sources").getJSONObject(0)
        val unknown=parse(root).entries.single().traceability()
        assertEquals(1,unknown.uniqueSources)
        assertEquals(1,unknown.sourcesWithLocator)
        assertEquals(0,unknown.sourcesWithReviewDeclared)
        assertEquals("documented_reference",unknown.recordVerification)
        assertFalse(unknown.vehicleVerified)
        source.put("verification","document_reviewed")
        entry.getJSONArray("references").put(JSONObject().put("source_id","fixture").put("locator","Section 2"))
        val reviewed=parse(root).entries.single().traceability()
        assertEquals(1,reviewed.uniqueSources)
        assertEquals(1,reviewed.sourcesWithLocator)
        assertEquals(1,reviewed.sourcesWithReviewDeclared)
        assertFalse(reviewed.vehicleVerified)
        val legacy=JSONObject("""{"schema":"camarodiag-knowledge-seed-v1","revision":2,
          "sources":[{"id":"fixture","url":"https://example.invalid/ref","verification":"document_reviewed"}],
          "entries":[{"id":"fixture.entry","make":"Chevrolet","model":"Camaro","year":2012,
            "engine":"LFX","topic":"dtc:P0300","text":"Synthetic check","source_ids":["fixture"],
            "execution_authorized":false}]}""")
        val missing=parse(legacy).entries.single().traceability()
        assertEquals(0,missing.sourcesWithLocator)
        assertEquals(1,missing.sourcesWithReviewDeclared)
        assertNull(missing.recordVerification)
        assertFalse(missing.vehicleVerified)
    }

}
