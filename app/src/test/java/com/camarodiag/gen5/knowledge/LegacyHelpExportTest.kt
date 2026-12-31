package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.domain.model.CamaroDtcCatalog
import com.camarodiag.gen5.domain.model.CamaroEngine
import com.camarodiag.gen5.domain.model.DtcCatalogRegistry
import com.camarodiag.gen5.domain.model.GmEngineMonitorCatalog
import com.camarodiag.gen5.domain.model.VehicleProfile
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.LinkOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Locale

/** Explicit maintainer export, not an ordinary CI side effect. No network,
 * credentials, customer vehicle, or publication approval. */
class LegacyHelpExportTest {
    private fun text(fr:String,en:String)=JSONObject().put("fr",fr).put("en",en)
    private fun codes():Sequence<String> = sequence {
        for(prefix in "PBCU") for(value in 0..0x3fff)
            yield(prefix+String.format(Locale.ROOT,"%04X",value))
    }

    private fun rows():Sequence<JSONObject> = sequence {
        val all=codes().toList()
        for(code in all) DtcCatalogRegistry.genericDescription(code)?.let { description ->
            yield(JSONObject().put("kind","generic").put("code",code)
                .put("meaning",text(description.second,description.first)))
        }
        for(engine in CamaroEngine.entries.sortedBy{it.rpo}) for(year in engine.years){
            val vehicle=VehicleProfile(modelYear=year,engine=engine)
            val label=GmEngineMonitorCatalog.sourceLabel(vehicle)
            fun row(kind:String,code:String)=JSONObject().put("kind",kind).put("code",code)
                .put("scope",JSONObject().put("make","Chevrolet").put("model","Camaro")
                    .put("engine",engine.rpo).put("year_from",year).put("year_to",year).put("module","ECM"))
            for(code in all){
                CamaroDtcCatalog.find(code,vehicle)?.let{help->
                    yield(row("explanation",code)
                        .put("meaning",text(help.meaningFr,help.meaningEn))
                        .put("severity",text(help.severityFr,help.severityEn))
                        .put("causes",JSONObject().put("fr",JSONArray(help.causesFr)).put("en",JSONArray(help.causesEn)))
                        .put("checks",JSONObject().put("fr",JSONArray(help.checksFr)).put("en",JSONArray(help.checksEn)))
                        .put("applicability",text(help.applicabilityFr.orEmpty(),help.applicabilityEn.orEmpty())))
                }
                CamaroDtcCatalog.applicabilityNotice(code,vehicle)?.let{notice->
                    yield(row("applicability",code).put("meaning",text(notice.first,notice.second)))
                }
                GmEngineMonitorCatalog.find(code,vehicle)?.let{monitor->
                    yield(row("monitor",code).put("source_label",requireNotNull(label))
                        .put("source_page",monitor.sourcePage)
                        .put("component",text(monitor.componentFr,monitor.componentEn))
                        .put("strategy",text(monitor.strategyFr,monitor.strategyEn))
                        .put("malfunction_criteria",text(monitor.malfunctionCriteriaFr,monitor.malfunctionCriteriaEn))
                        .put("enable_conditions",text(monitor.enableConditionsFr,monitor.enableConditionsEn))
                        .put("failure_criteria",text(monitor.failureCriteriaFr,monitor.failureCriteriaEn))
                        .put("mil_classification",monitor.milClassification))
                }
            }
        }
    }

    @Test fun exportToPrivateDirectory(){
        val output=System.getenv("CAMARODIAG_LEGACY_HELP_OUTPUT")
        assumeTrue("Explicit maintainer export only",!output.isNullOrBlank())
        val revision=requireNotNull(System.getenv("CAMARODIAG_LEGACY_HELP_REVISION"))
        require(revision.matches(Regex("[a-f0-9]{40}")))
        val target=Path.of(requireNotNull(output))
        require(target.isAbsolute&&!Files.exists(target,LinkOption.NOFOLLOW_LINKS))
        val parent=target.parent.toRealPath()
        require(parent==target.parent&&Files.isDirectory(parent,LinkOption.NOFOLLOW_LINKS))
        require(Files.getPosixFilePermissions(parent)==PosixFilePermissions.fromString("rwx------"))
        var ancestor:Path?=parent
        while(ancestor!=null){
            require(!Files.exists(ancestor.resolve(".git"),LinkOption.NOFOLLOW_LINKS))
            ancestor=ancestor.parent
        }
        val records=JSONArray()
        val ids=hashSetOf<String>()
        val counts=sortedMapOf<String,Int>()
        for(row in rows()){
            val scope=row.optJSONObject("scope")
            val key=listOf(row.getString("kind"),row.getString("code"),
                scope?.optString("engine").orEmpty(),scope?.optInt("year_from")?.toString().orEmpty()).joinToString(":")
            check(ids.add(key)){"Duplicate help record"}
            records.put(row)
            val kind=row.getString("kind")
            counts[kind]=(counts[kind]?:0)+1
        }
        assertTrue(counts.getOrDefault("generic",0)>0)
        assertTrue(counts.getOrDefault("explanation",0)>0)
        assertTrue(counts.getOrDefault("monitor",0)>0)
        assertTrue(counts.getOrDefault("applicability",0)>0)
        val document=JSONObject().put("schema","camarodiag-legacy-help-candidates-v1")
            .put("source_revision",revision).put("review_status","awaiting_review")
            .put("publication_authorized",false).put("counts",JSONObject(counts)).put("records",records)
        val file=Files.createFile(target,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        try{Files.write(file,document.toString().toByteArray(Charsets.UTF_8))}
        catch(error:Exception){Files.deleteIfExists(file);throw error}
        println("Legacy help candidates: "+counts.entries.joinToString{it.key+"="+it.value})
    }

    @Test fun catalogueEnumerationIncludesEveryStandardDtcNamespace(){
        val all=codes().toList()
        assertEquals(65536,all.size)
        assertEquals(all.size,all.toSet().size)
        assertTrue(listOf("P0000","P3FFF","B1234","C0001","U3FFF").all{it in all})
    }
}
