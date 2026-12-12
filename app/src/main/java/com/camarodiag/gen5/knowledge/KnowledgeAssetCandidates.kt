package com.camarodiag.gen5.knowledge

import kotlinx.coroutines.CancellationException

/** Aggregate positional distance only; never grants compatibility or execution. */
internal object KnowledgeAssetCandidates {
    data class Row(val lead:KnowledgeAssetAnalysis.ComparisonCandidate,val comparison:AssetComparison?)
    data class Group(val kind:String,val ranked:List<Row>,val closestCount:Int,val unranked:List<Row>)
    data class Report(val identification:KnowledgeAssetAnalysis.Identification,val groups:List<Group>) {
        val attemptedCount get()=groups.sumOf{it.ranked.size+it.unranked.size}
        val comparedCount get()=groups.sumOf{g->g.ranked.size+g.unranked.count{it.comparison!=null}}
    }
    fun compare(identification:KnowledgeAssetAnalysis.Identification,guard:()->Unit,
        load:(KnowledgeAssetAnalysis.ComparisonCandidate)->AssetComparison):Report {
        guard()
        require(identification.comparisonCandidates.size<=12)
        val rows=identification.comparisonCandidates.map{lead->
            guard()
            val comparison=if(lead.referenceSize>KnowledgeAssetDownload.MOBILE_MAX)null else try {
                load(lead).also{
                    require(it.referenceSize==lead.referenceSize&&it.observedSize==identification.localSize)
                    require(it.changedBytes in 0..minOf(it.referenceSize,it.observedSize))
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){guard();null}
            guard()
            // Only detached numeric summaries are retained in the batch.
            Row(lead,comparison?.let{AssetComparison(it.referenceSize,it.observedSize,it.changedBytes,it.changedRanges,it.identical)})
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
        return Report(identification,groups)
    }
}
