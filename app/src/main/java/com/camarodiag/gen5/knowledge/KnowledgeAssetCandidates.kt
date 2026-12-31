package com.camarodiag.gen5.knowledge

import kotlinx.coroutines.CancellationException

/** Aggregate positional distance only; never grants compatibility or execution. */
internal object KnowledgeAssetCandidates {
    enum class UnavailableReason { MOBILE_SIZE_LIMIT, LOAD_FAILED, INVALID_COMPARISON }
    data class Row(val lead:KnowledgeAssetAnalysis.ComparisonCandidate,val comparison:AssetComparison?,
        val unavailableReason:UnavailableReason? = null)
    data class Group(val kind:String,val ranked:List<Row>,val closestCount:Int,val unranked:List<Row>)
    data class Report(val identification:KnowledgeAssetAnalysis.Identification,val groups:List<Group>) {
        val attemptedCount get()=groups.sumOf{it.ranked.size+it.unranked.size}
        val comparedCount get()=groups.sumOf{g->g.ranked.size+g.unranked.count{it.comparison!=null}}
    }
    /** Validate detached leads against the exact signed catalogue used to
     * resolve bytes. Same object in different kinds remains a separate group. */
    fun requireCatalogueCandidates(catalog:KnowledgeAssetCatalog,identification:KnowledgeAssetAnalysis.Identification){
        val leads=identification.comparisonCandidates
        require(identification.localSize in 1..KnowledgeAssetDownload.MOBILE_MAX&&
            leads.size<=12&&identification.comparisonCandidateCount>=leads.size)
        val seen=mutableSetOf<Pair<String,String>>()
        for(lead in leads){
            val binding=catalog.bindings.single{it.id==lead.bindingId}
            val reference=catalog.references.single{it.id==lead.referenceId}
            val obj=catalog.objectFor(binding.id)
            require(binding.kind in setOf("firmware","calibration")&&binding.format=="bin"&&
                reference.kind==binding.kind&&reference.id in binding.references&&lead.kind==binding.kind&&
                obj.size==lead.referenceSize&&lead.sameSize==(obj.size==identification.localSize)&&
                seen.add(binding.kind to obj.id))
        }
    }
    fun compare(identification:KnowledgeAssetAnalysis.Identification,guard:()->Unit,
        load:(KnowledgeAssetAnalysis.ComparisonCandidate)->AssetComparison):Report {
        guard()
        val leads=identification.comparisonCandidates.toList()
        require(identification.localSize in 1..KnowledgeAssetDownload.MOBILE_MAX &&
            leads.size<=12 && identification.comparisonCandidateCount>=leads.size)
        require(leads.all{it.kind in setOf("firmware","calibration") &&
            it.referenceSize>0 && it.sameSize==(it.referenceSize==identification.localSize)})
        require(leads.map{it.bindingId}.distinct().size==leads.size)
        val rows=leads.map{lead->
            guard()
            var failure:UnavailableReason?=null
            val loaded=if(lead.referenceSize>KnowledgeAssetDownload.MOBILE_MAX){
                failure=UnavailableReason.MOBILE_SIZE_LIMIT
                null
            }else try { load(lead) }
            catch(e:CancellationException){throw e}
            catch(_:Exception){guard();failure=UnavailableReason.LOAD_FAILED;null}
            guard()
            val comparison=loaded?.let{
                val common=minOf(it.referenceSize,it.observedSize)
                val valid=it.referenceSize==lead.referenceSize&&it.observedSize==identification.localSize&&
                    it.changedBytes in 0..common&&
                    it.changedRanges in 0..minOf(it.changedBytes,common-it.changedBytes+1)&&
                    (it.changedBytes==0)==(it.changedRanges==0)&&
                    it.identical==(it.referenceSize==it.observedSize&&it.changedBytes==0)
                if(valid) AssetComparison(it.referenceSize,it.observedSize,it.changedBytes,it.changedRanges,it.identical)
                else { failure=UnavailableReason.INVALID_COMPARISON;null }
            }
            guard()
            // Retain only detached numbers and a bounded failure category.
            Row(lead,comparison,failure)
        }
        val groups=listOf("firmware","calibration").map{kind->
            val candidates=rows.filter{it.lead.kind==kind}
            val ranked=candidates.filter{it.lead.sameSize&&it.comparison!=null}
                .sortedWith(compareBy<Row>{it.comparison!!.changedBytes}.thenBy{it.lead.bindingId})
            val minimum=ranked.firstOrNull()?.comparison?.changedBytes
            Group(kind,ranked,if(minimum==null)0 else ranked.count{it.comparison!!.changedBytes==minimum},
                candidates.filterNot{it.lead.sameSize&&it.comparison!=null})
        }
        guard()
        return Report(identification.copy(comparisonCandidates=leads),groups)
    }
}
