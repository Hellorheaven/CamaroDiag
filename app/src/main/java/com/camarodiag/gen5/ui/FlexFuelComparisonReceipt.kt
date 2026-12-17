package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.CalibrationDifferenceDistribution
import com.camarodiag.gen5.data.obd.CalibrationCohortComparer
import com.camarodiag.gen5.knowledge.E39FlexFuelBinaryEvidence
import org.json.JSONArray
import org.json.JSONObject

/** Reproducible local byte-comparison report, not a table definition or flash
 * permission. No VIN, account, original filename, path or binary payload. */
internal object FlexFuelComparisonReceipt {
    /** Include the existing offline parameter observations in the report,
     * not just the raw byte totals. Layout markers are candidate evidence,
     * not proof of actual controller identity or checksum certification. */
    private fun experimental(report:E39FlexFuelBinaryEvidence.Comparison?,size:Long,changed:Long):Any {
        if(report==null)return JSONObject.NULL
        val prefix=report.candidateMissingPrefixBytes
        require(prefix==0||prefix==E39FlexFuelBinaryEvidence.CANDIDATE_MISSING_PREFIX)
        require(size==(E39FlexFuelBinaryEvidence.SIZE-prefix).toLong())
        require(report.unexpectedChangeCount>=0 &&
            report.parameterChanges.size<=15 && report.controlChanges.size<=8)
        val deltas=report.parameterChanges+report.controlChanges
        require(deltas.map{it.offset}.distinct().size==deltas.size &&
            deltas.all{it.offset in 0 until size.toInt() &&
                it.before in 0..255 && it.after in 0..255 && it.before!=it.after})
        require(deltas.size.toLong()+report.unexpectedChangeCount==changed)
        require(report.additiveRegions.map{it.region}==listOf(1,2))
        require(report.additiveChecksumsValid==report.additiveRegions.all{it.originalMatches&&it.candidateMatches})
        fun snapshot(s:E39FlexFuelBinaryEvidence.Snapshot):JSONObject {
            require(s.defaultFrequencyHz.isFinite()&&s.defaultFrequencyHz in 0.0..8191.875 &&
                s.compositionThresholdPercent.isFinite()&&s.compositionThresholdPercent>=0.0&&
                s.compositionThresholdPercent<100.0 &&
                listOf(s.delayVolumeLiters,s.transitionVolumeLiters).all{it.isFinite()&&it>=0.0&&it<1024.0})
            return JSONObject().put("activationParameter",s.activation.name)
                .put("sensorParameter",s.sensor.name).put("diagnosticParameter",s.diagnostic.name)
                .put("defaultFrequencyHz",s.defaultFrequencyHz)
                .put("compositionThresholdPercent",s.compositionThresholdPercent)
                .put("delayVolumeLiters",s.delayVolumeLiters).put("transitionVolumeLiters",s.transitionVolumeLiters)
        }
        return JSONObject().put("scope","EXPERIMENTAL_FILE_LAYOUT_ONLY")
            .put("candidateFamily","E39").put("candidateOsId",E39FlexFuelBinaryEvidence.OS)
            .put("candidateMissingPrefixBytes",prefix)
            .put("comparedPresentFileBytes",size)
            .put("missingPrefixCompared",false)
            .put("referenceParameters",snapshot(report.before)).put("candidateParameters",snapshot(report.after))
            .put("changedParameterBytes",report.parameterChanges.size)
            .put("changedControlBytes",report.controlChanges.size)
            .put("otherChangedBytes",report.unexpectedChangeCount)
            .put("expectedOffsetsOnly",report.expectedOffsetsOnly)
            .put("additiveRegions",JSONArray().apply{
                report.additiveRegions.forEach{row->put(JSONObject().put("region",row.region)
                    .put("referenceMatches",row.originalMatches).put("candidateMatches",row.candidateMatches))}
            }).put("bothAdditiveRegionsMatchInBothFiles",report.additiveChecksumsValid)
            .put("physicalIdentityVerified",false).put("checksumVerified",false)
            .put("activationVerified",false).put("programmingAuthorized",false)
    }

    private fun alignedLfx2012(comparison: FlexFuelArchiveStore.Compared): Any {
        val report = comparison.alignedLfx2012 ?: return JSONObject.NULL
        require(report.referenceSize.toLong() == comparison.reference.size &&
            report.candidateSize.toLong() == comparison.candidate.size &&
            comparison.experimentalLayout == null)
        val checked = com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence
            .crossLengthSegmentComparison(report).report
        return JSONObject().put("scope", "ALIGNED_COMMON_SOURCE_BYTES_ONLY")
            .put("referenceMissingPrefixBytes", checked.referenceMissingPrefixBytes)
            .put("candidateMissingPrefixBytes", checked.candidateMissingPrefixBytes)
            .put("commonLogicalStart", checked.commonLogicalStart)
            .put("comparedLogicalBytes", checked.comparedLogicalBytes)
            .put("referenceVariant", checked.referenceVariant)
            .put("candidateVariant", checked.candidateVariant)
            .put("precalibrationDifferentBytes", checked.precalibrationDifferentBytes)
            .put("namedSegments", JSONArray().apply {
                checked.namedSegments.forEach { put(JSONObject().put("name", it.segment)
                    .put("changedBytes", it.changedBytes)) }
            })
            .put("experimentalWindowComparedBytes", checked.experimentalWindowComparedBytes)
            .put("experimentalWindowDifferentBytes", checked.experimentalWindowDifferentBytes)
            .put("missingBytesReconstructed", false).put("rawFilesIdentical", false)
            .put("activationVerified", false).put("programmingAuthorized", false)
    }

    private fun sameLengthLfx2012(comparison: FlexFuelArchiveStore.Compared): Any {
        val report = comparison.sameLengthLfx2012 ?: return JSONObject.NULL
        require(comparison.reference.size == comparison.candidate.size &&
            report.fileSize.toLong() == comparison.reference.size && comparison.alignedLfx2012 == null)
        val checked = com.camarodiag.gen5.knowledge.KnowledgeAssetChatEvidence.segmentComparison(report).report
        require(checked.precalibrationDifferentBytes.toLong() +
            checked.namedSegments.sumOf { it.changedBytes } == comparison.result.changedBytes)
        require(checked.rawFilesIdentical == comparison.result.identical)
        val experimental = requireNotNull(comparison.experimentalLayout)
        require(checked.experimentalWindowDifferentBytes == experimental.parameterChanges.size &&
            checked.sourcePrefixMissingBytes == experimental.candidateMissingPrefixBytes)
        return JSONObject().put("scope", "RECOGNIZED_SAME_SIZE_SOURCE_BYTES_ONLY")
            .put("comparedFileBytes", checked.fileSize)
            .put("sourcePrefixMissingBytes", checked.sourcePrefixMissingBytes)
            .put("referenceVariant", checked.sourceVariantA)
            .put("candidateVariant", checked.sourceVariantB)
            .put("precalibrationDifferentBytes", checked.precalibrationDifferentBytes)
            .put("namedSegments", JSONArray().apply {
                checked.namedSegments.forEach { put(JSONObject().put("name", it.segment)
                    .put("changedBytes", it.changedBytes)) }
            })
            .put("experimentalWindowComparedBytes", checked.experimentalWindowComparedBytes)
            .put("experimentalWindowDifferentBytes", checked.experimentalWindowDifferentBytes)
            .put("namedRegionsIdentical", checked.namedRegionsIdentical)
            .put("rawFilesIdentical", checked.rawFilesIdentical)
            .put("missingBytesReconstructed", false)
            .put("activationVerified", false).put("programmingAuthorized", false)
    }

    private fun crossOsFlexFuel(comparison: FlexFuelArchiveStore.Compared): Any {
        val report = comparison.crossOsFlexFuel ?: return JSONObject.NULL
        require(report.candidateOs in setOf(12655008L, 12644447L, 12654753L))
        require(comparison.experimentalLayout == null && comparison.alignedLfx2012 == null &&
            comparison.sameLengthLfx2012 == null)
        require(report.windows.map { it.region } == listOf("Engine", "EngineDiag"))
        val targetSize = (if (report.referenceIsFirst) comparison.candidate else comparison.reference).size
        return JSONObject().put("scope", "CROSS_OS_STRUCTURAL_ANCHORS_ONLY")
            .put("referenceOsId", E39FlexFuelBinaryEvidence.OS)
            .put("candidateOsId", report.candidateOs)
            .put("referenceIsFirstFile", report.referenceIsFirst)
            .put("matchedFieldCount", report.matchedFieldCount)
            .put("windows", JSONArray().apply {
                for (window in report.windows) {
                    require(window.matchCounts.size == 3 && window.matchCounts.all { it >= 0 })
                    val expected = if (window.region == "Engine") 26 else 1
                    require(window.windowBytes == expected)
                    val offset = window.candidateWindowOffset
                    if (offset == null) {
                        require(window.equalWindowBytes == null && window.fields.isEmpty())
                    } else {
                        require(window.matchCounts.all { it == 1 } && offset >= 0 &&
                            offset.toLong() + expected <= targetSize)
                        require(window.equalWindowBytes != null && window.equalWindowBytes in 0..expected)
                        require(window.fields.size == if (window.region == "Engine") 6 else 1)
                        require(window.fields.map { it.key }.distinct().size == window.fields.size)
                        require(window.fields.all { it.length in 1..4 && it.equalBytes in 0..it.length &&
                            it.candidateFileOffset >= offset &&
                            it.candidateFileOffset.toLong() + it.length <= offset.toLong() + expected })
                    }
                    put(JSONObject().put("region", window.region)
                        .put("flankBytes", JSONArray(listOf(16, 32, 64)))
                        .put("matchCounts", JSONArray(window.matchCounts))
                        .put("candidateFileOffset", offset ?: JSONObject.NULL)
                        .put("equalWindowBytes", window.equalWindowBytes ?: JSONObject.NULL)
                        .put("windowBytes", expected)
                        .put("fields", JSONArray().apply {
                            window.fields.forEach { field ->
                                put(JSONObject().put("key", field.key)
                                    .put("candidateFileOffset", field.candidateFileOffset)
                                    .put("equalBytes", field.equalBytes).put("length", field.length))
                            }
                        }))
                }
            })
            .put("semanticIdentityVerified", false).put("obdIdentifierVerified", false)
            .put("programmingAuthorized", false)
    }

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
            .put("comparisonCoordinates","EQUAL_PHYSICAL_FILE_OFFSETS")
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
            .put("experimentalE39Layout",experimental(comparison.experimentalLayout,
                if(a.size==b.size)a.size else 0L,r.changedBytes))
            .put("alignedLfx2012", alignedLfx2012(comparison))
            .put("sameLengthLfx2012", sameLengthLfx2012(comparison))
            .put("crossOsFlexFuel", crossOsFlexFuel(comparison))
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
                candidates.forEachIndexed{index,e->put(file(e).put("changedBytes",r.candidateChangedBytes[index])
                    .put("experimentalE39Layout",experimental(comparison.experimentalLayouts[index],
                        e.size,r.candidateChangedBytes[index].toLong())))}
            }).put("changedByExactly",JSONArray(r.changedByExactly))
            .put("unchangedBytes",r.unchangedBytes).put("anyChangedBytes",r.anyChangedBytes)
            .put("partialChangedBytes",r.partialChangedBytes).put("allChangedBytes",r.allChangedBytes)
            .put("unanimousChangedBytes",r.unanimousChangedBytes)
            .put("conflictingChangedBytes",r.conflictingChangedBytes)
            .put("tableDefinitionsVerified",false).put("compatibilityConfirmed",false)
            .put("activationVerified",false).put("programmingAuthorized",false)
    }
}
