package com.camarodiag.gen5.knowledge

/** Deterministic local interpretation of detached aggregate file evidence.
 * No bytes, offsets, identifiers, compatibility assertions or model calls. */
internal object KnowledgeAssetInsights {
    enum class Status { IDENTICAL, SAME_LENGTH_DIFFERENT, DIFFERENT_LENGTH }
    enum class Distribution { NO_CHANGES, UNCLASSIFIED, PARTIALLY_CLASSIFIED, CLASSIFIED_REFERENCE_POSITIONS }
    data class Coverage(val classifiedBytes:Int,val totalBytes:Int,val classifiedChangedBytes:Int,val unclassifiedChangedBytes:Int)
    data class TableCounts(val alignedChanged:Int,val alignedUnchanged:Int,val axesUnaligned:Int,val invalidNumeric:Int)
    data class Report(val status:Status,val commonBytes:Int,val appendedBytes:Int,val missingBytes:Int,
        val changedBytes:Int,val changedRanges:Int,val distribution:Distribution,val coverage:Coverage?,
        val affectedRegions:List<String>,val tableStatus:KnowledgeTableComparison.Status,val tables:TableCounts){
        val differencePercent:Double get()=100.0*changedBytes/commonBytes
        val compatibilityConfirmed get()=false
        val executionAuthorized get()=false
        val publicationAuthorized get()=false
    }
    fun analyze(e:KnowledgeAssetChatEvidence.Comparison):Report{
        require(e.referenceSize in 1..KnowledgeAssetCrypto.MAX&&e.localSize in 1..KnowledgeAssetCrypto.MAX)
        val common=minOf(e.referenceSize,e.localSize)
        val appended=maxOf(0,e.localSize-e.referenceSize)
        val missing=maxOf(0,e.referenceSize-e.localSize)
        require(e.changedBytes in 0..common&&e.changedRanges in 0..minOf(e.changedBytes,common-e.changedBytes+1))
        require((e.changedBytes==0)==(e.changedRanges==0))
        require(e.identical==(e.changedBytes==0&&appended==0&&missing==0))
        val status=when{
            appended>0||missing>0->Status.DIFFERENT_LENGTH
            e.identical->Status.IDENTICAL
            else->Status.SAME_LENGTH_DIFFERENT
        }
        e.privateDistribution?.let{d->
            val blockSize=com.camarodiag.gen5.data.obd.CalibrationDifferenceDistribution.BLOCK_BYTES
            require(d.comparedBlocks==(common-1)/blockSize+1)
            require(d.changedBlocks in 0..minOf(d.comparedBlocks,e.changedBytes))
            require(d.longestChangedRun in 0L..e.changedBytes.toLong())
            require(d.maxChangedBytesInBlock in 0..minOf(blockSize,e.changedBytes))
            require((e.changedBytes==0)==(d.changedBlocks==0))
            require((e.changedBytes==0)==(d.longestChangedRun==0L))
            require((e.changedBytes==0)==(d.maxChangedBytesInBlock==0))
            require(d.changedBlocks.toLong()*d.maxChangedBytesInBlock>=e.changedBytes.toLong())
            require(d.longestChangedRun*e.changedRanges>=e.changedBytes.toLong())
        }
        val r=e.regions
        var coverage:Coverage?=null
        // Distribution describes only the compared bytes, not missing or appended bytes.
        var distribution=if(e.changedBytes==0)Distribution.NO_CHANGES else Distribution.UNCLASSIFIED
        var affected=emptyList<String>()
        if(r.status==KnowledgeAssetAnalysis.RegionStatus.REFERENCE_REGIONS_ONLY){
            require(status!=Status.DIFFERENT_LENGTH&&r.regions.size in 1..5)
            val unclassified=r.unclassifiedComparedBytes?:error("Missing coverage")
            val unclassifiedChanged=r.unclassifiedChangedBytes?:error("Missing differences")
            require(unclassified in 0..common&&unclassifiedChanged in 0..unclassified)
            require(r.regions.map{it.kind}.distinct().size==r.regions.size)
            for(row in r.regions){
                require(row.kind in setOf("program","calibration","metadata","padding","other"))
                require(row.regionCount in 1..256&&row.comparedBytes in 1..common&&row.changedBytes in 0..row.comparedBytes)
            }
            val covered=r.regions.sumOf{it.comparedBytes}
            val changed=r.regions.sumOf{it.changedBytes}
            require(covered+unclassified==common&&changed+unclassifiedChanged==e.changedBytes)
            coverage=Coverage(covered,common,changed,unclassifiedChanged)
            affected=r.regions.filter{it.changedBytes>0}.map{it.kind}.sorted()
            distribution=when{
                e.changedBytes==0->Distribution.NO_CHANGES
                unclassifiedChanged==e.changedBytes->Distribution.UNCLASSIFIED
                unclassifiedChanged>0->Distribution.PARTIALLY_CLASSIFIED
                else->Distribution.CLASSIFIED_REFERENCE_POSITIONS
            }
        }else{
            require(r.regions.isEmpty()&&r.unclassifiedComparedBytes==null&&r.unclassifiedChangedBytes==null)
            require(r.status!=KnowledgeAssetAnalysis.RegionStatus.DIFFERENT_LENGTH||status==Status.DIFFERENT_LENGTH)
        }
        val t=e.tables
        require(t.tables.size<=128&&(t.status==KnowledgeTableComparison.Status.REVIEWED_PAIR||t.tables.isEmpty()))
        require(t.tables.map{it.id}.distinct().size==t.tables.size)
        e.tableIdentity?.let{identity->
            require(t.status==KnowledgeTableComparison.Status.UNKNOWN_CANDIDATE)
            KnowledgeTableIdentity.validateReport(identity,e.referenceSize,e.localSize)
        }
        var changedTables=0;var unchangedTables=0;var unaligned=0;var invalid=0
        for(row in t.tables)when(row.status){
            KnowledgeTableComparison.TableStatus.ALIGNED->{
                // Use the same numerical admission rules as the detailed
                // FlexFuel comparison and the targeted chat answer. An
                // inconsistent aligned report is never counted as unchanged.
                when(FlexFuelComparisonSummary.state(row)){
                    FlexFuelComparisonSummary.State.CHANGED->changedTables++
                    FlexFuelComparisonSummary.State.UNCHANGED->unchangedTables++
                    FlexFuelComparisonSummary.State.NOT_COMPARABLE->invalid++
                }
            }
            KnowledgeTableComparison.TableStatus.AXES_UNALIGNED->unaligned++
            KnowledgeTableComparison.TableStatus.INVALID_NUMERIC_DATA->invalid++
        }
        return Report(status,common,appended,missing,e.changedBytes,e.changedRanges,distribution,coverage,affected,
            t.status,TableCounts(changedTables,unchangedTables,unaligned,invalid))
    }
}
