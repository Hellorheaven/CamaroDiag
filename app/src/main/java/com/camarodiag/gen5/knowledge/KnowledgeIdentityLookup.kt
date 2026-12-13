package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import com.camarodiag.gen5.data.obd.Lfx2012OperatingSystemReferences
import java.util.Locale

/** Detached technical observation only. The physical VIN is checked at the
 * host boundary and deliberately not carried into the chat or shared corpus. */
internal data class KnowledgeIdentityObservation private constructor(
    val familyHint:String?,val calIds:List<String>,val cvns:List<String>,val source:String,
    val reportedFamilies:Set<String>
) {
    companion object {
        fun fromCapture(capture:Lfx2012IdentityComparison.Capture?,selectedVin:String,
            physicallyCurrent:Boolean):KnowledgeIdentityObservation? {
            if(!physicallyCurrent||capture==null||capture.vin!=selectedVin.trim().uppercase(Locale.ROOT))return null
            val families=Lfx2012ControllerReferences.candidateFamilyLabels(capture.ecuName)
            val family=families.singleOrNull()
            if(capture.calibrationIds.isEmpty()||capture.cvns.isEmpty())return null
            return KnowledgeIdentityObservation(family,capture.calibrationIds.toList(),capture.cvns.toList(),capture.source.name,families)
        }
    }
}

/** Mode 09 inventories are independently attributed, not paired by index.
 * A matching inventory cannot establish the binary or authorize programming. */
internal object KnowledgeIdentityLookup {
    data class Lead(val reference:AssetReference,val matchingCalIds:Int,val matchingCvns:Int,
        val sameIndependentInventories:Boolean) {
        val pairedIdentityVerified get()=false
        val binaryIdentical get()=false
        val flashAuthorized get()=false
    }
    /** Detached, physically read OSID only. No VIN leaves the host boundary. */
    fun currentOsId(capture:Lfx2012IdentityComparison.OperatingSystemCapture?,
        selectedVin:String,physicallyCurrent:Boolean):Long? =
        capture?.identity?.takeIf{physicallyCurrent&&it.vin==selectedVin.trim().uppercase(Locale.ROOT)&&
            !it.flashQualified}?.operatingSystemId

    internal fun numericOs(value:String?):Long? {
        val s=value?.trim().orEmpty()
        val number=when{
            s.matches(Regex("(?i)0x[0-9a-f]{1,8}"))->s.drop(2).toLongOrNull(16)
            s.matches(Regex("[0-9]{1,10}"))->s.toLongOrNull()
            else->null
        }
        return number?.takeIf{it in 1L..0xFFFFFFFEL}
    }
    data class OsFamilyLead(val family:String,val referenceCount:Int)
    /** Compare OS fields only, never CALIDs or service numbers. Keep conflicting
     * families visible and never present a catalogue match as hardware proof. */
    fun osFamilies(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,osId:Long):List<OsFamilyLead>{
        val year=context.year?:return emptyList()
        if(osId !in 1L..0xFFFFFFFEL||context.make.isBlank()||context.model.isBlank()||context.engine.isBlank())return emptyList()
        fun eq(a:String,b:String)=a.trim().equals(b.trim(),ignoreCase=true)
        return catalog.references.filter{r->
            r.kind in setOf("firmware","calibration")&&eq(r.manufacturer,"GM")&&eq(r.module,"ECM")&&
                r.family.trim().uppercase(Locale.ROOT) in setOf("E39","E39A")&&r.sourceIds.isNotEmpty()&&
                numericOs(r.os)==osId&&r.variants.any{v->
                    !v.scopeRestricted&&eq(v.make,context.make)&&eq(v.model,context.model)&&year in v.from..v.to&&
                        v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.any{eq(it,context.engine)}
                }
        }.groupBy{it.family.trim().uppercase(Locale.ROOT)}.map{(family,refs)->
            OsFamilyLead(family,refs.map{it.id}.distinct().size)
        }.sortedBy{it.family}
    }
    /** Separate evidence channels; even agreement is a documentary candidate,
     * not proof of hardware identity or permission to program. */
    data class FamilyEvidence(val family:String,val reportedByEcu:Boolean,
        val osReferences:Int,val inventoryReferences:Int)
    data class FamilyAssessment(val rows:List<FamilyEvidence>,val sourceIds:List<String> = emptyList(),
        val publicOsReferences:List<Lfx2012OperatingSystemReferences.Reference> = emptyList()) {
        val candidates get()=(rows.filter{it.reportedByEcu||it.osReferences>0||it.inventoryReferences>0}
            .map{it.family}+publicOsReferences.map{it.family}).distinct().sorted()
        val ambiguous get()=candidates.size>1
        val hardwareConfirmed get()=false
    }
    fun assessFamilies(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,
        observation:KnowledgeIdentityObservation?,osId:Long?):FamilyAssessment {
        val os=osId?.let{osFamilies(catalog,context,it)}.orEmpty().associateBy{it.family}
        val year=context.year
        fun eq(a:String,b:String)=a.trim().equals(b.trim(),ignoreCase=true)
        val eligible=if(year==null||context.make.isBlank()||context.model.isBlank()||context.engine.isBlank())
            emptyList() else catalog.references.filter{r->
                eq(r.manufacturer,"GM")&&eq(r.module,"ECM")&&r.kind in setOf("firmware","calibration")&&
                    r.sourceIds.isNotEmpty()&&r.variants.any{v->
                        !v.scopeRestricted&&eq(v.make,context.make)&&eq(v.model,context.model)&&year in v.from..v.to&&
                            v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.any{eq(it,context.engine)}
                    }
            }
        // Do not filter by the reported name: doing so would hide contradictory
        // catalogue evidence. Partial matches and positional pairing are excluded.
        val inventory=if(observation==null)emptyList() else eligible.filter{r->
            val ids=r.calibrations.map{it.first}
            val cvns=r.calibrations.mapNotNull{it.second?.uppercase(Locale.ROOT)}
            ids.isNotEmpty()&&ids.size==cvns.size&&counts(ids)==counts(observation.calIds)&&
                counts(cvns)==counts(observation.cvns.map{it.uppercase(Locale.ROOT)})
        }
        val relevant=eligible.filter{r->
            r.family.trim().uppercase(Locale.ROOT) in setOf("E39","E39A")&&
                (r in inventory||(osId!=null&&numericOs(r.os)==osId))
        }
        return FamilyAssessment(listOf("E39","E39A").map{family->
            FamilyEvidence(family,family in observation?.reportedFamilies.orEmpty(),
                os[family]?.referenceCount?:0,inventory.filter{eq(it.family,family)}.map{it.id}.distinct().size)
        },relevant.flatMap{it.sourceIds}.distinct().sorted().take(64),
            osId?.let{Lfx2012OperatingSystemReferences.lookup(it).references}.orEmpty())
    }

    private fun counts(values:List<String>)=values.groupingBy{it}.eachCount()
    private fun overlap(a:List<String>,b:List<String>):Int {
        val x=counts(a);val y=counts(b)
        return x.entries.sumOf { (key,n)->minOf(n,y[key]?:0) }
    }
    fun find(corpus:KnowledgeCorpus,context:KnowledgeContext,observation:KnowledgeIdentityObservation):List<Lead> {
        val year=context.year?:return emptyList()
        if(context.make.isBlank()||context.model.isBlank()||context.engine.isBlank())return emptyList()
        fun eq(a:String,b:String)=a.equals(b,ignoreCase=true)
        val cvns=observation.cvns.map{it.uppercase(Locale.ROOT)}
        return corpus.assets.references.asSequence().filter { r->
            r.kind in setOf("firmware","calibration")&&
                (observation.familyHint==null||eq(r.family,observation.familyHint))&&
                r.variants.any { v->eq(v.make,context.make)&&eq(v.model,context.model)&&year in v.from..v.to&&
                    v.engine!=null&&eq(v.engine,context.engine) }
        }.mapNotNull{r->
            val cal=r.calibrations.map{it.first}
            val refCvns=r.calibrations.mapNotNull{it.second?.uppercase(Locale.ROOT)}
            val idMatches=overlap(observation.calIds,cal)
            val cvnMatches=overlap(cvns,refCvns)
            if(idMatches==0&&cvnMatches==0)null
            else Lead(r,idMatches,cvnMatches,cal.isNotEmpty()&&refCvns.size==cal.size&&
                counts(observation.calIds)==counts(cal)&&counts(cvns)==counts(refCvns))
        }.sortedWith(compareByDescending<Lead>{it.sameIndependentInventories}
            .thenByDescending{it.matchingCalIds+it.matchingCvns}.thenBy{it.reference.id}).take(30).toList()
    }
}
