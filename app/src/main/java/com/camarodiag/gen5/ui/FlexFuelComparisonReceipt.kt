package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CalibrationDifferenceDistribution
import com.camarodiag.gen5.data.obd.CalibrationCohortComparer
import org.json.JSONArray
import org.json.JSONObject

/** Reproducible local byte-comparison report, not a table definition or flash
 * permission. No VIN, account, original filename, path or binary payload. */
internal object FlexFuelComparisonReceipt {
    fun encode(comparison:FlexFuelArchiveStore.Compared,observedAtMillis:Long):JSONObject {
        val a=comparison.reference
        val b=comparison.candidate
        val r=comparison.result
        require(observedAtMillis>0 && a.validSize && b.validSize)
        require(r.referenceSize==a.size && r.modifiedSize==b.size)
        require(r.comparedBytes==minOf(a.size,b.size) && r.changedBytes in 0L..r.comparedBytes)
        require(r.appendedBytes==b.size-r.comparedBytes && r.missingBytes==a.size-r.comparedBytes)
        require(r.changedRanges.size<=500 && r.omittedRangeCount>=0)
        // Apply the same aggregate admission rules as the local chat path.
        com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.privateArchive(r)
        require(r.omittedRangeCount==0 || r.changedRanges.size==500)
        var previousEnd=-2L
        var covered=0L
        for(range in r.changedRanges){
            require(range.startOffset>previousEnd+1 && range.endOffsetInclusive>=range.startOffset &&
                range.endOffsetInclusive<r.comparedBytes)
            covered+=range.changedBytes
            previousEnd=range.endOffsetInclusive
        }
        require(covered<=r.changedBytes && r.changedBytes-covered>=r.omittedRangeCount)
        require(r.omittedRangeCount!=0 || covered==r.changedBytes)
        require(r.changedBytes!=0L || r.changedRanges.isEmpty()&&r.omittedRangeCount==0)
        if(r.omittedRangeCount>0){
            // Omitted ranges occur strictly after the last visible range,
            // with at least one unchanged byte separating consecutive runs.
            require(r.changedBytes-covered+r.omittedRangeCount <= r.comparedBytes-previousEnd-1)
        }
        require((a.sha256==b.sha256)==r.identical)
        fun file(e:FlexFuelArchiveStore.Entry)=JSONObject()
            .put("sha256",e.sha256).put("sizeBytes",e.size)
            .put("declaredRole",e.role.name).put("importMethod",e.origin.name)
        return JSONObject().put("schema","camarodiag-flexfuel-binary-comparison-v1")
            .put("observedAtMillis",observedAtMillis)
            .put("reference",file(a)).put("candidate",file(b))
            .put("comparedBytes",r.comparedBytes).put("changedBytes",r.changedBytes)
            .put("appendedBytes",r.appendedBytes).put("missingBytes",r.missingBytes)
            .put("identical",r.identical).put("omittedRangeCount",r.omittedRangeCount)
            .put("changedRanges",JSONArray().apply{
                r.changedRanges.forEach{put(JSONObject().put("startOffset",it.startOffset)
                    .put("endOffsetInclusive",it.endOffsetInclusive))}
            }).put("distribution",r.distribution?.let{d->
                require(d.comparedBlocks.toLong()==(r.comparedBytes+CalibrationDifferenceDistribution.BLOCK_BYTES-1)/
                    CalibrationDifferenceDistribution.BLOCK_BYTES.toLong())
                val visibleLongest=r.changedRanges.maxOfOrNull{it.changedBytes}?:0L
                require(d.longestChangedRun>=visibleLongest)
                require(r.omittedRangeCount!=0 || d.longestChangedRun==visibleLongest)
                JSONObject().put("blockBytes",CalibrationDifferenceDistribution.BLOCK_BYTES)
                    .put("comparedBlocks",d.comparedBlocks).put("changedBlocks",d.changedBlocks)
                    .put("longestChangedRun",d.longestChangedRun)
                    .put("maxChangedBytesInBlock",d.maxChangedBytesInBlock)
            }?:JSONObject.NULL)
            .put("physicalOriginVerified",false).put("activationVerified",false).put("programmingAuthorized",false)
    }

    /** Candidate order is preserved in the per-file statistics. A unanimous
     * byte difference describes agreement only, not a validated table. */
    fun encodeCohort(comparison:FlexFuelArchiveStore.ComparedCohort,observedAtMillis:Long):JSONObject {
        val r=CalibrationCohortComparer.validate(comparison.result)
        val a=comparison.reference
        val candidates=comparison.candidates.toList()
        val files=listOf(a)+candidates
        require(observedAtMillis>0 && candidates.size==r.candidateCount)
        require(files.all{it.validSize&&it.size==r.commonBytes.toLong()})
        require(files.map{it.sha256}.distinct().size==files.size)
        fun file(e:FlexFuelArchiveStore.Entry)=JSONObject()
            .put("sha256",e.sha256).put("sizeBytes",e.size)
            .put("declaredRole",e.role.name).put("importMethod",e.origin.name)
        return JSONObject().put("schema","camarodiag-flexfuel-cohort-comparison-v1")
            .put("observedAtMillis",observedAtMillis)
            .put("reference",file(a)).put("commonBytes",r.commonBytes)
            .put("candidateCount",r.candidateCount)
            .put("candidates",JSONArray().apply{
                candidates.forEachIndexed{index,e->put(file(e).put("changedBytes",r.candidateChangedBytes[index]))}
            }).put("changedByExactly",JSONArray(r.changedByExactly))
            .put("unchangedBytes",r.unchangedBytes).put("anyChangedBytes",r.anyChangedBytes)
            .put("partialChangedBytes",r.partialChangedBytes).put("allChangedBytes",r.allChangedBytes)
            .put("unanimousChangedBytes",r.unanimousChangedBytes)
            .put("conflictingChangedBytes",r.conflictingChangedBytes)
            .put("tableDefinitionsVerified",false).put("compatibilityConfirmed",false)
            .put("activationVerified",false).put("programmingAuthorized",false)
    }
}
