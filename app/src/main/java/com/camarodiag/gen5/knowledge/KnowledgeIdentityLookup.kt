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
        val sameIndependentInventories:Boolean,val reportedFamilyConflict:Boolean=false) {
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
    private fun eligibleReferences(catalog:KnowledgeAssetCatalog,context:KnowledgeContext):List<AssetReference>{
        val year=context.year?:return emptyList()
        if(context.make.isBlank()||context.model.isBlank()||context.engine.isBlank())return emptyList()
        fun eq(a:String,b:String)=a.trim().equals(b.trim(),ignoreCase=true)
        return catalog.references.filter{r->
            r.kind in setOf("firmware","calibration")&&eq(r.manufacturer,"GM")&&eq(r.module,"ECM")&&
                r.family.trim().uppercase(Locale.ROOT) in setOf("E39","E39A")&&r.sourceIds.isNotEmpty()&&
                r.variants.any{v->!v.scopeRestricted&&eq(v.make,context.make)&&eq(v.model,context.model)&&
                    year in v.from..v.to&&v.engineCodes.ifEmpty{listOfNotNull(v.engine)}.any{eq(it,context.engine)}}
        }
    }

    data class OsFamilyLead(val family:String,val referenceCount:Int)
    /** Compare OS fields only, never CALIDs or service numbers. Keep conflicting
     * families visible and never present a catalogue match as hardware proof. */
    fun osFamilies(catalog:KnowledgeAssetCatalog,context:KnowledgeContext,osId:Long):List<OsFamilyLead>{
        if(osId !in 1L..0xFFFFFFFEL)return emptyList()
        return eligibleReferences(catalog,context).filter{numericOs(it.os)==osId}.groupBy{it.family.trim().uppercase(Locale.ROOT)}.map{(family,refs)->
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
        fun eq(a:String,b:String)=a.trim().equals(b.trim(),ignoreCase=true)
        val eligible=eligibleReferences(catalog,context)
        // One scoped catalogue scan. Reuse the same OS matches for counts
        // and provenance rather than scanning/parsing all references twice.
        val osMatches=if(osId!=null&&osId in 1L..0xFFFFFFFEL)
            eligible.filter{numericOs(it.os)==osId} else emptyList()
        val osCounts=osMatches.groupBy{it.family.trim().uppercase(Locale.ROOT)}
            .mapValues{(_,refs)->refs.map{it.id}.distinct().size}
        val observedIds=counts(observation?.calIds.orEmpty())
        val observedCvns=counts(observation?.cvns.orEmpty().map{it.uppercase(Locale.ROOT)})
        // Do not filter by the reported name: doing so would hide contradictory
        // catalogue evidence. Partial matches and positional pairing are excluded.
        val inventory=if(observation==null)emptyList() else eligible.filter{r->
            val ids=r.calibrations.map{it.first}
            val cvns=r.calibrations.mapNotNull{it.second?.uppercase(Locale.ROOT)}
            ids.isNotEmpty()&&ids.size==cvns.size&&counts(ids)==observedIds&&counts(cvns)==observedCvns
        }
        // Linear union rather than a nested membership scan through the
        // entire inventory; particularly important for large firmware sets.
        val relevant=(inventory+osMatches).distinctBy{it.id}
        return FamilyAssessment(listOf("E39","E39A").map{family->
            FamilyEvidence(family,family in observation?.reportedFamilies.orEmpty(),
                osCounts[family]?:0,inventory.filter{eq(it.family,family)}.map{it.id}.distinct().size)
        },relevant.flatMap{it.sourceIds}.distinct().sorted().take(64),
            osId?.let{Lfx2012OperatingSystemReferences.lookup(it).references}.orEmpty())
    }

    enum class Alignment { UNKNOWN, MATCH, PARTIAL, DIFFERENT, AMBIGUOUS }
    data class ReferenceAlignment(val family:Alignment,val os:Alignment,
        val calibrationIds:Alignment,val cvns:Alignment){
        val installedBinaryVerified get()=false
        val activationVerified get()=false
    }

    /** Compare independent current physical identifiers against one exact
     * digest association already selected by the local archive lookup.
     * Even full agreement does not establish that the archived file is installed. */
    fun alignArchiveReference(match:FlexFuelArchiveKnowledge.Match,observation:KnowledgeIdentityObservation?,
        physicalOs:Long?):ReferenceAlignment?{
        val r=match.reference
        if(match.scope!=FlexFuelArchiveKnowledge.Scope.ENGINE_MATCH||r.sourceIds.isEmpty()||
            observation==null&&physicalOs==null)return null
        val name=r.family.trim().uppercase(Locale.ROOT)
        val reported=observation?.reportedFamilies.orEmpty()
        val family=when{
            reported.isEmpty()->Alignment.UNKNOWN
            reported.size>1->Alignment.AMBIGUOUS
            name in reported->Alignment.MATCH
            else->Alignment.DIFFERENT
        }
        val referenceOs=numericOs(r.os)
        val os=when{
            physicalOs==null||physicalOs !in 1L..0xFFFFFFFEL||referenceOs==null->Alignment.UNKNOWN
            physicalOs==referenceOs->Alignment.MATCH
            else->Alignment.DIFFERENT
        }
        fun compareInventory(observed:List<String>,reference:List<String>,complete:Boolean):Alignment{
            if(observed.isEmpty()||reference.isEmpty())return Alignment.UNKNOWN
            val a=counts(observed);val b=counts(reference)
            if(complete&&a==b)return Alignment.MATCH
            if(overlap(a,b)>0)return Alignment.PARTIAL
            return if(complete)Alignment.DIFFERENT else Alignment.UNKNOWN
        }
        val validIds=r.calibrations.map{it.first}.filter{it.length in 1..16&&
            Lfx2012ControllerReferences.isMeaningfulIdentifier(it)}
        val validCvns=r.calibrations.mapNotNull{it.second?.uppercase(Locale.ROOT)}.filter{
            it.matches(Regex("[0-9A-F]{8}"))&&it!="00000000"&&it!="FFFFFFFF"
        }
        return ReferenceAlignment(family,os,
            compareInventory(observation?.calIds.orEmpty(),validIds,validIds.size==r.calibrations.size),
            compareInventory(observation?.cvns.orEmpty().map{it.uppercase(Locale.ROOT)},validCvns,
                validCvns.size==r.calibrations.size))
    }

    private fun counts(values:List<String>)=values.groupingBy{it}.eachCount()
    private fun overlap(a:Map<String,Int>,b:Map<String,Int>):Int =
        a.entries.sumOf { (key,n)->minOf(n,b[key]?:0) }
    fun find(corpus:KnowledgeCorpus,context:KnowledgeContext,observation:KnowledgeIdentityObservation):List<Lead> {
        val ids=counts(observation.calIds)
        val cvns=counts(observation.cvns.map{it.uppercase(Locale.ROOT)})
        return eligibleReferences(corpus.assets,context).asSequence().mapNotNull{r->
            val cal=r.calibrations.map{it.first}
            val refCvns=r.calibrations.mapNotNull{it.second?.uppercase(Locale.ROOT)}
            val referenceIds=counts(cal)
            val referenceCvns=counts(refCvns)
            val idMatches=overlap(ids,referenceIds)
            val cvnMatches=overlap(cvns,referenceCvns)
            val complete=cal.isNotEmpty()&&refCvns.size==cal.size&&
                ids==referenceIds&&cvns==referenceCvns
            val conflict=observation.familyHint?.let{!it.equals(r.family.trim(),ignoreCase=true)}==true
            // Partial overlap from another family is not sufficient evidence.
            // A complete contradictory inventory must remain visible for review.
            if(idMatches==0&&cvnMatches==0||conflict&&!complete)null
            else Lead(r,idMatches,cvnMatches,complete,conflict)
        }.distinctBy{it.reference.id}.sortedWith(compareByDescending<Lead>{it.sameIndependentInventories}
            .thenByDescending{it.matchingCalIds+it.matchingCvns}.thenBy{it.reference.id}).take(30).toList()
    }
}
