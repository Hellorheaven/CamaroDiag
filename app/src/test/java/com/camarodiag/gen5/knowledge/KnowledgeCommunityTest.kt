package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KnowledgeCommunityTest {
    private val context=KnowledgeContext("Chevrolet","Camaro",2012,"LFX")
    private fun fixture():JSONObject {
        val root=JSONObject("""{"schema":"camarodiag-knowledge-seed-v1","revision":2,
          "sources":[{"id":"fixture","url":"https://example.invalid/ref"}],
          "entries":[{"id":"fixture.entry","make":"Chevrolet","model":"Camaro","year":2012,
            "engine":"LFX","topic":"dtc:P0300","text":"Synthetic check","source_ids":["fixture"],
            "execution_authorized":false,"diagnostic_v2":{
              "schema":"camarodiag-diagnostic-record-v2","record_id":"fixture.entry",
              "evidence":{"execution_authorized":false},
              "applicability":{"requires_individual_verification":false,"variants":[{
                "make":"Chevrolet","model":"Camaro","scope_status":"documented_scope",
                "model_year":{"from":2012,"to":2012},"powertrain":{"engine_descriptor":"LFX"}
              }]}
            }}]}""")
        val variant=root.getJSONArray("entries").getJSONObject(0).getJSONObject("diagnostic_v2")
            .getJSONObject("applicability").getJSONArray("variants").getJSONObject(0)
        val variantId="variant."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(variant).toByteArray())
        val serialized="""{"schema":"camarodiag-shared-technical-v1","kind":"repair_confirmed","variantId":"$variantId","dtcs":["P0300","P0301"],"findingId":"fixture.finding","resolutionId":"fixture.resolution","referenceIds":["fixture"],"evidenceStatus":"community_observation","executionAuthorized":false}"""
        val row=JSONObject(serialized).put("id","community."+KnowledgeAssetCrypto.hash(serialized.toByteArray()))
        return root.put("community_entries",JSONArray().put(row))
    }
    private fun parse(root:JSONObject)=KnowledgeParser.parse(root.toString().toByteArray())
    private fun row(root:JSONObject)=root.getJSONArray("community_entries").getJSONObject(0)
    @Test fun exactScopeAndCompleteCodeCombinationOnly(){
        val c=parse(fixture())
        assertEquals(1,c.unresolvedCommunityCount)
        assertEquals("fixture",KnowledgeCommunity.leads(c,context,setOf("P0300","P0301")).single().references.single().id)
        assertTrue(KnowledgeCommunity.leads(c,context,setOf("P0300")).isEmpty())
        assertTrue(KnowledgeCommunity.leads(c,context.copy(year=2013),setOf("P0300","P0301")).isEmpty())
        assertTrue(KnowledgeCommunity.leads(c,context.copy(engine=""),setOf("P0300","P0301")).isEmpty())
        assertTrue(c.entries.none { it.id.startsWith("community.") })
    }
    @Test fun tamperedDigestPrivateFieldsOrSourceLinksRejectWholeCorpus(){
        for(root in listOf(
            fixture().also{row(it).put("uid","private")},
            fixture().also{row(it).put("id","community."+"0".repeat(64))},
            fixture().also{row(it).put("dtcs",JSONArray().put("P0301").put("P0300"))},
            fixture().also{row(it).put("referenceIds",JSONArray().put("missing"))},
            fixture().also{row(it).put("executionAuthorized",true)},
            fixture().also{it.getJSONArray("community_entries").put(row(it))}
        )) assertThrows(Exception::class.java){parse(root)}
    }
    @Test fun unresolvedVariantIsNotAnApplicableLead(){
        val root=fixture()
        val entry=root.getJSONArray("entries").getJSONObject(0)
        entry.getJSONObject("diagnostic_v2").getJSONObject("applicability")
            .getJSONArray("variants").getJSONObject(0).put("market","Europe")
        val c=parse(root)
        assertEquals(1,c.unresolvedCommunityCount)
        assertTrue(KnowledgeCommunity.leads(c,context,setOf("P0300","P0301")).isEmpty())
    }
    private fun resolvedFixture():JSONObject {
        val root=fixture()
        val old=row(root)
        fun definition(kind:String,fr:String,en:String):JSONObject {
            val d=JSONObject().put("schema","camarodiag-community-definition-v1").put("kind",kind)
                .put("variantId",old.getString("variantId")).put("dtcs",old.getJSONArray("dtcs"))
                .put("referenceIds",old.getJSONArray("referenceIds")).put("text",JSONObject().put("fr",fr).put("en",en))
                .put("executionAuthorized",false)
            return d.put("id",kind+"."+KnowledgeAssetCrypto.hash(KnowledgeAssetParser.canonical(d).toByteArray(Charsets.UTF_8)))
        }
        val f=definition("finding","Anomalie de contact","Contact fault")
        val r=definition("resolution","Connexion remise en état","Connection restored")
        val serialized="""{"schema":"camarodiag-shared-technical-v1","kind":"repair_confirmed","variantId":"${old.getString("variantId")}","dtcs":["P0300","P0301"],"findingId":"${f.getString("id")}","resolutionId":"${r.getString("id")}","referenceIds":["fixture"],"evidenceStatus":"community_observation","executionAuthorized":false}"""
        val row=JSONObject(serialized).put("id","community."+KnowledgeAssetCrypto.hash(serialized.toByteArray(Charsets.UTF_8)))
        return root.put("community_entries",JSONArray().put(row)).put("community_definitions",JSONArray().put(f).put(r))
    }
    @Test fun reviewedDefinitionsRemainSeparateFromDocumentaryHitsAndQuestionCodes(){
        val c=parse(resolvedFixture())
        assertEquals(0,c.unresolvedCommunityCount)
        val lead=KnowledgeCommunity.leads(c,context,setOf("P0300","P0301")).single()
        assertTrue(lead.definitionsResolved)
        assertEquals("Anomalie de contact",lead.finding!!.fr)
        assertEquals("Connection restored",lead.resolution!!.en)
        val answer=KnowledgeChat.answer(c,context,KnowledgeChat.parse("P0300 P0301"),null)
        assertEquals(listOf(lead),answer.communityQuestionLeads)
        assertTrue(answer.hits.all{it.matchedDtcs.isEmpty()&&!it.conditionMet})
        assertTrue(answer.sources.any{it.source.id=="fixture"})
        assertTrue(KnowledgeChat.answer(c,context,KnowledgeChat.parse("P0300"),null).communityQuestionLeads.isEmpty())
        assertTrue(KnowledgeChat.answer(c,context.copy(year=2013),KnowledgeChat.parse("P0300 P0301"),null).communityQuestionLeads.isEmpty())
    }
    @Test fun missingOrTamperedDefinitionsRejectEntireCorpus(){
        for(root in listOf(
            resolvedFixture().also{it.remove("community_definitions")},
            resolvedFixture().also{it.getJSONArray("community_definitions").remove(1)},
            resolvedFixture().also{it.getJSONArray("community_definitions").getJSONObject(0).getJSONObject("text").put("fr","Modified")},
            resolvedFixture().also{it.getJSONArray("community_definitions").getJSONObject(0).put("uid","private")},
            resolvedFixture().also{it.put("community_entries",JSONArray())}
        ))assertThrows(Exception::class.java){parse(root)}
    }
    @Test fun alternativeOutcomesAreFlaggedWithoutConflatingScopeOrDuplicateReferences(){
        val corpus=parse(resolvedFixture())
        val first=corpus.community.single()
        val alternative=first.copy(id="community.alternative",
            resolution=KnowledgeText("Connecteur remplacé","Connector replaced"))
        val duplicate=first.copy(id="community.duplicate")
        val unrelated=first.copy(id="community.other",
            variantId="variant."+"1".repeat(64),resolution=KnowledgeText("Autre résultat","Other outcome"))
        val differentFinding=first.copy(id="community.other-finding",
            finding=KnowledgeText("Autre constat","Other finding"),resolution=KnowledgeText("Autre résultat","Other outcome"))
        val leads=KnowledgeCommunity.leads(corpus.copy(community=listOf(first,alternative,duplicate,unrelated,differentFinding)),
            context,setOf("P0300","P0301"))
        assertEquals(setOf(first.id,alternative.id,duplicate.id),leads.filter{it.alternativeOutcome}.map{it.id}.toSet())
        assertFalse(KnowledgeCommunity.leads(corpus.copy(community=listOf(first,duplicate)),
            context,setOf("P0300","P0301")).any{it.alternativeOutcome})
        assertTrue(KnowledgeCommunity.leads(corpus.copy(community=listOf(first,alternative)),
            context.copy(year=2014),setOf("P0300","P0301")).isEmpty())
    }

}
