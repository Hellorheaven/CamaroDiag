package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.CamaroUdsProtocol
import com.camarodiag.gen5.data.obd.ObdJ1979OperatingContext
import com.camarodiag.gen5.data.obd.ObdScanReport

/** A conservative comparison of retained diagnostic evidence, not proof of
 * repair, completed drive cycle, chronology, or permission to clear DTCs. */
internal object KnowledgeRepairReview {
    enum class Status { STILL_CONFIRMED, TARGET_PENDING_OR_PERMANENT, OTHER_CODES_OBSERVED,
        EVIDENCE_INCOMPLETE, MIL_OR_MONITORS_REQUIRE_REVIEW, TARGET_NOT_REOBSERVED }
    enum class Readiness { UNKNOWN, NO_SUPPORTED_MONITORS, INCOMPLETE, COMPLETE }
    data class MonitorState(val milOn:Boolean,val reportedDtcCount:Int,val readiness:Readiness)
    data class Row(val responder:String,val referenceCodes:Set<String>,
        val currentByMode:Map<Int,Set<String>>,val missingModes:Set<Int>,
        val targetByMode:Map<Int,Set<String>>,val otherCurrentCodes:Set<String>,
        val monitors:MonitorState?,val status:Status){
        val repairConfirmed get()=false
        val publicationAuthorized get()=false
    }
    private val modes=setOf(3,7,10)
    /** Reuse the scanner's raw PID validation, with exact responder, no
     * duplicate or anonymous functional reply, and the same ECU's support. */
    fun monitorState(report:ObdScanReport,responder:String):MonitorState? {
        if(1 !in report.supportedPidsByResponder[responder].orEmpty())return null
        val read=report.mode01Reads.singleOrNull{it.pid==1}?:return null
        val row=read.observations.filter{it.responder.equals(responder,true)}.singleOrNull()?:return null
        if(row.responder!=responder||!row.eligibleForDecode||row.wireRecordCount!=1||
            !ObdJ1979OperatingContext.validReadiness(row.bytes))return null
        val raw=CamaroUdsProtocol.parsePidObservations(read.rawResponse,"01")
        val addressed=raw.any{it.responder!=null}
        if(report.physicalCanResponder!=null&&(report.physicalCanResponder!=responder||
                raw.any{it.responder!=null&&it.responder!=responder}))return null
        val match=raw.filter{it.responder.equals(responder,true)||
            it.responder==null&&!addressed&&report.physicalCanResponder==responder}.singleOrNull()?:return null
        if(match.responder!=null&&match.responder!=responder||match.bytes!=row.bytes)return null
        val (a,b,c,d)=row.bytes
        val supportedContinuous=b and 7
        val incompleteContinuous=(b shr 4) and 7
        val readiness=when{
            incompleteContinuous and supportedContinuous.inv()!=0||d and c.inv()!=0->Readiness.UNKNOWN
            supportedContinuous==0&&c==0->Readiness.NO_SUPPORTED_MONITORS
            incompleteContinuous!=0||d!=0->Readiness.INCOMPLETE
            else->Readiness.COMPLETE
        }
        return MonitorState(a and 0x80!=0,a and 0x7f,readiness)
    }
    fun evaluate(reference:Map<KnowledgeScanComparison.Key,Set<String>>,
        current:Map<KnowledgeScanComparison.Key,Set<String>>,
        monitor:(String)->MonitorState?):List<Row> =
        reference.entries.filter{it.key.mode==3&&it.value.isNotEmpty()}
            .sortedBy{it.key.responder}.map{(key,targets)->
                val observed=modes.sorted().mapNotNull{mode->
                    current[KnowledgeScanComparison.Key(mode,key.responder)]?.let{mode to it.toSet()}
                }.toMap()
                val missing=modes-observed.keys
                val matching=observed.mapValues{(_,codes)->codes.intersect(targets)}
                val others=observed.values.flatten().toSet()-targets
                val statusMonitor=monitor(key.responder)
                val status=when{
                    matching[3].orEmpty().isNotEmpty()->Status.STILL_CONFIRMED
                    matching[7].orEmpty().isNotEmpty()||matching[10].orEmpty().isNotEmpty()->Status.TARGET_PENDING_OR_PERMANENT
                    others.isNotEmpty()->Status.OTHER_CODES_OBSERVED
                    missing.isNotEmpty()||statusMonitor==null->Status.EVIDENCE_INCOMPLETE
                    statusMonitor.milOn||statusMonitor.reportedDtcCount!=0||
                        statusMonitor.readiness!=Readiness.COMPLETE->Status.MIL_OR_MONITORS_REQUIRE_REVIEW
                    else->Status.TARGET_NOT_REOBSERVED
                }
                Row(key.responder,targets.toSet(),observed,missing,matching,others,statusMonitor,status)
            }
}
