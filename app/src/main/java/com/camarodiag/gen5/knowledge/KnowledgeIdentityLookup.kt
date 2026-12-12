package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.Lfx2012IdentityComparison
import com.camarodiag.gen5.data.obd.Lfx2012ControllerReferences
import java.util.Locale

/** Detached technical observation only. The physical VIN is checked at the
 * host boundary and deliberately not carried into the chat or shared corpus. */
internal data class KnowledgeIdentityObservation private constructor(
    val familyHint:String?,val calIds:List<String>,val cvns:List<String>,val source:String
) {
    companion object {
        fun fromCapture(capture:Lfx2012IdentityComparison.Capture?,selectedVin:String,
            physicallyCurrent:Boolean):KnowledgeIdentityObservation? {
            if(!physicallyCurrent||capture==null||capture.vin!=selectedVin.trim().uppercase(Locale.ROOT))return null
            val family=capture.ecuName?.takeIf{Lfx2012ControllerReferences.hasCandidateE39FamilyLabel(it)}
                ?.let{Regex("(?i)(?:^|[^A-Z0-9])(E39A?)(?:$|[^A-Z0-9])").find(it)?.groupValues?.get(1)}
                ?.uppercase(Locale.ROOT)
            if(capture.calibrationIds.isEmpty()||capture.cvns.isEmpty())return null
            return KnowledgeIdentityObservation(family,capture.calibrationIds.toList(),capture.cvns.toList(),capture.source.name)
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
