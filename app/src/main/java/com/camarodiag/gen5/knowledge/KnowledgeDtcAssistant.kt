package com.camarodiag.gen5.knowledge

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.domain.model.CamaroDtcCatalog
import com.camarodiag.gen5.domain.model.DtcCatalogRegistry
import com.camarodiag.gen5.domain.model.GmEngineMonitorCatalog
import com.camarodiag.gen5.domain.model.VehicleProfile
import java.util.Locale

/** Session-local projection of the existing compiled catalogues. Never persisted,
 * synchronized, published, or represented as a signed remote Knowledge record. */
internal object KnowledgeLegacyDtc {
    fun normalize(code:String):String? = code.substringBefore('-').trim().uppercase(Locale.ROOT)
        .takeIf { it.matches(Regex("[PBCU][0-3][0-9A-F]{3}")) }

    fun augment(base:KnowledgeCorpus?,vehicle:VehicleProfile,module:String,code:String,
        vehicleEcuIdentityConfirmed:Boolean):KnowledgeCorpus {
        val original=base?:KnowledgeCorpus(0,emptyList())
        val normalized=normalize(code)?:return original
        val entries=mutableListOf<KnowledgeEntry>()
        val context=knowledgeContext(vehicle,if(vehicleEcuIdentityConfirmed)module else "")
        val scope=mapOf("make" to context.make,"model" to context.model,
            "year_from" to vehicle.modelYear.toString(),"year_to" to vehicle.modelYear.toString(),
            "engine" to context.engine,"module" to module)
        val prefix="bundled-dtc."+normalized.lowercase(Locale.ROOT)
        val root="https://github.com/Hellorheaven/CamaroDiag/blob/main/core/src/main/java/com/camarodiag/gen5/domain/model/"
        fun add(suffix:String,summary:KnowledgeText,limits:KnowledgeText,ref:KnowledgeReference,
            scoped:Map<String,String>,checks:KnowledgeDocumentedChecks?=null) {
            val id=prefix+"."+suffix
            // A central, reviewed row for this exact profile takes precedence.
            // Never replace an offline fallback with an unreviewed candidate
            // or a similar DTC for a different engine/model year.
            val centralId="legacy-help."+(if(suffix=="generic")"generic"
                else vehicle.engine.rpo.lowercase(Locale.ROOT)+"."+vehicle.modelYear)+"."+
                normalized.lowercase(Locale.ROOT)+"."+suffix
            val central=original.entries.any{row->
                row.id==centralId&&row.topic=="dtc:"+normalized&&
                    row.recordVerification=="document_reviewed"&&
                    row.references.isNotEmpty()&&row.references.all{it.source.verification=="document_reviewed"&&it.locatorRecorded}&&
                    (checks==null||row.documentedChecks!=null)&&
                    (if(suffix=="generic")row.variants.all{variant->variant.keys.all{it=="unverified_scope"}}
                    else KnowledgeIndex.applicability(row,context)==KnowledgeApplicability.MATCH)
            }
            if(!central&&original.entries.none{it.id==id})entries+=KnowledgeEntry(id,"dtc:"+normalized,
                scoped,listOf(normalized),summary,limits,listOf(ref),recordVerification="bundled_catalog",documentedChecks=checks)
        }
        val generic=DtcCatalogRegistry.genericDescription(normalized)
        if(generic!=null)add("generic",KnowledgeText(generic.second,generic.first),
            KnowledgeText("Description générique, pas une cause confirmée.",
                "Generic description, not a confirmed cause."),
            KnowledgeReference(KnowledgeSource("bundled-dtc-registry","CamaroDiag","Embedded DTC registry",
                root+"DtcCatalogRegistry.kt"),normalized),emptyMap())
        if(vehicleEcuIdentityConfirmed&&module.equals("ECM",true)){
            CamaroDtcCatalog.applicabilityNotice(normalized,vehicle)?.let{notice->
                add("applicability",KnowledgeText(notice.first,notice.second),
                    KnowledgeText("Restriction d’architecture documentée ; ne pas assimiler à une panne confirmée.",
                        "Documented architecture restriction; not a confirmed fault."),
                    KnowledgeReference(KnowledgeSource("bundled-dtc-applicability","CamaroDiag","Embedded architecture applicability warnings",
                        root+"CamaroDtcCatalog.kt"),normalized),scope)
            }
            val specific=CamaroDtcCatalog.find(normalized,vehicle)
            if(specific!=null){
                // The optional model receives descriptive hypotheses only.
                // Keep legacy procedural checks in the documentary display,
                // outside the excerpt passed to Gemini Nano.
                fun format(meaning:String,severity:String,causes:List<String>,fr:Boolean)=
                    listOf(meaning,(if(fr)"Gravité : " else "Severity: ")+severity,
                        (if(fr)"Causes possibles : " else "Possible causes: ")+causes.joinToString(" ; ")).joinToString(" ")
                add("explanation",KnowledgeText(
                    format(specific.meaningFr,specific.severityFr,specific.causesFr,true),
                    format(specific.meaningEn,specific.severityEn,specific.causesEn,false)),
                    KnowledgeText(listOfNotNull(specific.applicabilityFr,"Fiche embarquée ; contrôler la procédure et les mesures avant intervention.",
                        "Contrôles documentés : "+specific.checksFr.joinToString(" ; ")).joinToString("\n"),
                        listOfNotNull(specific.applicabilityEn,"Embedded guidance; verify procedures and measurements before work.",
                        "Documented checks: "+specific.checksEn.joinToString(" ; ")).joinToString("\n")),
                    KnowledgeReference(KnowledgeSource("bundled-dtc-explanations","CamaroDiag","Embedded vehicle DTC guidance",
                        root+"CamaroDtcCatalog.kt"),normalized),scope,
                    KnowledgeDocumentedChecks(specific.checksFr.toList(),specific.checksEn.toList()))
            }
            val monitor=GmEngineMonitorCatalog.find(normalized,vehicle)
            if(monitor!=null){
                val label=GmEngineMonitorCatalog.sourceLabel(vehicle)?:"GM"
                add("monitor",KnowledgeText(
                    listOf(monitor.componentFr,monitor.strategyFr,monitor.malfunctionCriteriaFr,monitor.enableConditionsFr,
                        monitor.failureCriteriaFr,monitor.milClassification).joinToString("\n"),
                    listOf(monitor.componentEn,monitor.strategyEn,monitor.malfunctionCriteriaEn,monitor.enableConditionsEn,
                        monitor.failureCriteriaEn,monitor.milClassification).joinToString("\n")),
                    KnowledgeText("Critères du moniteur, pas un arbre de réparation ni une preuve de panne.",
                        "Monitor criteria, not a repair tree or proof of failure."),
                    KnowledgeReference(KnowledgeSource("bundled-dtc-gm-monitor-"+vehicle.engine.name.lowercase(Locale.ROOT),
                        "CamaroDiag / GM",label,root+"GmLltMonitorCatalog.kt"),"p. "+monitor.sourcePage),scope)
            }
        }
        if(entries.isEmpty())return original
        val sources=entries.flatMap{it.references}.associateBy{it.source.id}
        return original.copy(entries=original.entries+entries,sourceIndex=sources+original.sourceIndex)
    }
}

/** Same entry point for the DTC tab and full OBD scan. */
@Composable
internal fun KnowledgeDtcAssistant(corpus:KnowledgeCorpus?,vehicle:VehicleProfile,module:String,code:String,
    vehicleEcuIdentityConfirmed:Boolean,french:Boolean,signed:Boolean=false,accountUid:String?=null,
    scanReport:com.camarodiag.gen5.data.obd.ObdScanReport?=null){
    val normalized=KnowledgeLegacyDtc.normalize(code)?:return
    val context=remember(vehicle,module,vehicleEcuIdentityConfirmed){
        knowledgeContext(vehicle,if(vehicleEcuIdentityConfirmed)module else "")
    }
    val local=remember(corpus,vehicle,module,normalized,vehicleEcuIdentityConfirmed){
        KnowledgeLegacyDtc.augment(corpus,vehicle,module,normalized,vehicleEcuIdentityConfirmed)
    }
    var open by remember(local,context,normalized,accountUid,signed,vehicleEcuIdentityConfirmed){mutableStateOf(false)}
    HorizontalDivider()
    Text(if(french)"Assistant IA de diagnostic" else "AI diagnostic assistant",fontWeight=FontWeight.Bold)
    Text(if(french)"Réutilise les fiches embarquées et les références Knowledge disponibles. Les pistes restent à vérifier."
        else "Uses embedded guidance and available Knowledge references. Leads still require verification.",fontSize=12.sp)
    OutlinedButton(onClick={open=true}){
        Text(if(french)"Analyser ce défaut avec l’assistant" else "Analyze this fault with the assistant")
    }
    if(open)KnowledgeChatPanel(local,context,french,signed=signed&&corpus!=null,accountUid=accountUid,
        initialQuestion=normalized,autoSearchInitial=true,legacyDtcVehicle=vehicle){open=false}
    scanReport?.takeIf{it.nativeUsbEvidence==null&&
        !it.adapterInfo["IDENTIFICATION"].orEmpty().contains("SIMULATED",ignoreCase=true)}?.let{report->
        var review by remember(report,vehicle,normalized,accountUid){mutableStateOf(false)}
        OutlinedButton(onClick={review=!review}){
            Text(if(french)"Analyser les mesures et défauts associés" else "Review associated measurements and faults")
        }
        if(review)key(report,vehicle,normalized,accountUid){
            val base=remember(corpus){corpus?:KnowledgeCorpus(0,emptyList())}
            KnowledgeScanAssistant(base,report,vehicle,french,signed=signed&&corpus!=null,
                accountUid=accountUid,focusedCode=normalized)
        }
    }
}
