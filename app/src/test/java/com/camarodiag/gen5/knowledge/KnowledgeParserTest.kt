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
}
