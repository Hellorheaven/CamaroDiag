package com.camarodiag.gen5.data.obd

/** Equal-length positional comparison of a baseline and distinct candidate
 * files. No byte values, offsets or calibration semantics leave the engine. */
object CalibrationCohortComparer {
    const val MAX_FILE_BYTES=16*1024*1024
    const val MIN_CANDIDATES=2
    const val MAX_CANDIDATES=3
    data class Report(val commonBytes:Int,val candidateCount:Int,
        val changedByExactly:List<Int>,val candidateChangedBytes:List<Int>,
        val unanimousChangedBytes:Int,val conflictingChangedBytes:Int){
        val unchangedBytes get()=changedByExactly.first()
        val anyChangedBytes get()=commonBytes-unchangedBytes
        val allChangedBytes get()=changedByExactly.last()
        val partialChangedBytes get()=anyChangedBytes-allChangedBytes
        val tableDefinitionsVerified get()=false
        val compatibilityConfirmed get()=false
    }
    fun validate(report:Report):Report{
        val n=report.candidateCount
        val size=report.commonBytes
        require(n in MIN_CANDIDATES..MAX_CANDIDATES&&size in 1..MAX_FILE_BYTES)
        require(report.changedByExactly.size==n+1&&report.candidateChangedBytes.size==n)
        require(report.changedByExactly.all{it in 0..size}&&report.changedByExactly.sumOf{it.toLong()}==size.toLong())
        require(report.unanimousChangedBytes in 0..report.allChangedBytes&&
            report.conflictingChangedBytes==report.allChangedBytes-report.unanimousChangedBytes)
        require(report.candidateChangedBytes.all{it in report.allChangedBytes..report.anyChangedBytes})
        require(report.candidateChangedBytes.sumOf{it.toLong()}==
            report.changedByExactly.mapIndexed{index,count->index.toLong()*count}.sum())
        return report.copy(changedByExactly=report.changedByExactly.toList(),
            candidateChangedBytes=report.candidateChangedBytes.toList())
    }
    fun compare(reference:ByteArray,candidates:List<ByteArray>,guard:()->Unit={}):Report{
        guard()
        require(reference.size in 1..MAX_FILE_BYTES&&candidates.size in MIN_CANDIDATES..MAX_CANDIDATES)
        require(candidates.all{it.size==reference.size})
        // Duplicate content must never inflate agreement.
        for(i in candidates.indices){
            guard();require(!reference.contentEquals(candidates[i]))
            for(j in 0 until i){guard();require(!candidates[j].contentEquals(candidates[i]))}
        }
        val n=candidates.size
        val histogram=IntArray(n+1);val perCandidate=IntArray(n)
        var unanimous=0
        for(i in reference.indices){
            if(i%8192==0)guard()
            val original=reference[i]
            val first=candidates[0][i]
            var changed=0;var same=true
            for(j in candidates.indices){
                val value=candidates[j][i]
                if(value!=original){changed++;perCandidate[j]++}
                if(value!=first)same=false
            }
            histogram[changed]++
            if(changed==n&&same)unanimous++
        }
        guard()
        return validate(Report(reference.size,n,histogram.toList(),perCandidate.toList(),
            unanimous,histogram[n]-unanimous))
    }
}
