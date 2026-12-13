package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.data.obd.ObdScanReport
import java.util.Locale

/** Session-local comparison of two explicitly retained scans. Absence of a
 * verified response is unknown, not a cleared code. No chronology or repair
 * effectiveness is inferred from report ordering. */
internal object KnowledgeScanComparison {
    data class Key(val mode:Int,val responder:String)
    data class Change(val key:Key,val persistent:Set<String>,val newlyObserved:Set<String>,
        val noLongerObserved:Set<String>)
    data class MeasurementChange(val responder:String,val pid:Int,val label:KnowledgeText,
        val reference:Double,val current:Double,val unit:String){
        val delta:Double get()=current-reference
    }
    data class Result(val changes:List<Change>,val unavailable:Set<Key>,
        val measurements:List<MeasurementChange> = emptyList(),
        val repairReview:List<KnowledgeRepairReview.Row> = emptyList(),
        val monitorChanges:List<KnowledgeMonitorComparison.Row> = emptyList())
    data class ContributionDraft(val key:Key,val codes:List<String>,val observation:KnowledgeText)
    /** Pre-fill a technical observation only. Never infer a repair or combine
     * independent ECU inventories. The user must supply the actual resolution. */
    fun contributionDrafts(result:Result):List<ContributionDraft> =
        result.changes.filter{it.key.mode==3&&it.noLongerObserved.size in 1..8&&
            it.persistent.isEmpty()&&it.newlyObserved.isEmpty()&&
            it.noLongerObserved.all{code.matches(it)}&&
            result.unavailable.none{k->k.responder==it.key.responder}&&
            result.repairReview.singleOrNull{row->row.responder==it.key.responder}?.let{row->
                row.referenceCodes==it.noLongerObserved&&
                    row.status==KnowledgeRepairReview.Status.TARGET_NOT_REOBSERVED
            }==true}
            .map{change->
                val codes=change.noLongerObserved.sorted()
                ContributionDraft(change.key,codes,KnowledgeText(
                    "DTC confirmés observés dans le scan de référence et non retrouvés lors du second scan : "+codes.joinToString(", ")+".",
                    "Confirmed DTCs observed in the reference scan and not reobserved in the second scan: "+codes.joinToString(", ")+"."))
            }
    private val vinPattern=Regex("[A-HJ-NPR-Z0-9]{17}")
    private val address=Regex("(?:[0-7][0-9A-F]{2}|[01][0-9A-F]{7})")
    private val code=Regex("[PBCU][0-3][0-9A-F]{3}")
    private fun normalize(s:String?)=s?.trim()?.uppercase(Locale.ROOT)
    private fun sources(report:ObdScanReport,vin:String):Set<String>{
        val identity=report.mode09IdentityEvidence[2]?:return emptySet()
        if(identity.physicalAttributionIncomplete||identity.headerlessValues.any{normalize(it)!=vin})return emptySet()
        return identity.recordsByResponder.filter{(source,values)->
            address.matches(source)&&identity.unresolvedResponders.none{it.equals(source,true)}&&
                identity.recordsByResponder.keys.count{it.equals(source,true)}==1&&
                values.size==1&&normalize(values.single())==vin
        }.keys
    }
    private fun scope(report:ObdScanReport,vin:String):String? {
        if(!vinPattern.matches(vin)||normalize(report.vin)!=vin||
            report.nativeUsbEvidence!=null||
            report.adapterInfo["IDENTIFICATION"].orEmpty().contains("SIMULATED",true)||
            sources(report,vin).isEmpty())return null
        return report.physicalCanResponder?.takeIf{address.matches(it)&&it in sources(report,vin)}
            ?.let{"physical:"+it}
            ?: report.negotiatedElmProtocol?.takeIf{report.physicalCanResponder==null&&it in setOf(6,7,8,9)}?.let{"elm:"+it}
    }
    private fun inventory(report:ObdScanReport,vin:String):Map<Key,Set<String>> {
        val verified=report.verifiedDtcModes-report.unavailableDtcModes
        val identified=sources(report,vin).let{verified->
            // A physical scan can establish evidence only for its selected ECU.
            // Ignore peer traffic, even when that peer also reports the VIN.
            report.physicalCanResponder?.let{verified.intersect(setOf(it))}?:verified
        }
        val out=linkedMapOf<Key,Set<String>>()
        for((mode,reads) in report.dtcModeReads.groupBy{it.mode}.toSortedMap()){
            if(mode !in setOf(3,7,10)||mode !in verified)continue
            val read=reads.singleOrNull()?.takeIf{it.complete&&it.anonymousRecords==null}?:continue
            for((source,records) in read.recordsByResponder.toSortedMap()){
                if(source !in identified||read.unresolvedResponders.any{it.equals(source,true)}||
                    read.recordsByResponder.keys.count{it.equals(source,true)}!=1)continue
                val codes=records.map{it.code.uppercase(Locale.ROOT)}.toSet()
                if(codes.size<=32&&codes.all{code.matches(it)})out[Key(mode,source)]=codes
            }
        }
        return out
    }
    /** Shared admission for scan-driven help, repair reference and comparison.
     * A displayed VIN alone cannot authenticate a different responding ECU. */
    fun attributedInventory(report:ObdScanReport,selectedVin:String):Map<Key,Set<String>> {
        val vin=normalize(selectedVin)?:return emptyMap()
        if(scope(report,vin)==null)return emptyMap()
        return inventory(report,vin)
    }
    fun eligible(report:ObdScanReport,selectedVin:String):Boolean =
        attributedInventory(report,selectedVin).isNotEmpty()
    fun groups(report:ObdScanReport,selectedVin:String,focusedCode:String?=null):List<KnowledgeScanGroup> =
        attributedInventory(report,selectedVin).mapNotNull{(key,codes)->
            if(codes.isEmpty()||focusedCode!=null&&focusedCode !in codes)null
            else KnowledgeScanGroup(key.mode,key.responder,codes)
        }
    fun eligibleReferenceForFault(report:ObdScanReport,selectedVin:String,code:String,
        responder:String?=null):Boolean =
        groups(report,selectedVin,code).any{it.mode==3&&(responder==null||it.responder==responder)}
    fun compare(reference:ObdScanReport,current:ObdScanReport,selectedVin:String):Result?{
        if(reference===current)return null
        val vin=normalize(selectedVin)?:return null
        val firstScope=scope(reference,vin)?:return null
        if(firstScope!=scope(current,vin))return null
        val first=inventory(reference,vin);val second=inventory(current,vin)
        if(first.isEmpty()||second.isEmpty())return null
        val common=first.keys.intersect(second.keys)
        val changes=common.map{key->
            val before=first.getValue(key);val after=second.getValue(key)
            Change(key,before.intersect(after),after-before,before-after)
        }
        val measurements=common.map{it.responder}.distinct().sorted().flatMap{source->
            val old=KnowledgeScanEvidence.liveMeasurements(reference,source).associateBy{it.pid}
            val now=KnowledgeScanEvidence.liveMeasurements(current,source).associateBy{it.pid}
            old.keys.intersect(now.keys).sorted().mapNotNull{pid->
                val a=old.getValue(pid);val b=now.getValue(pid)
                if(a.encodingLimit||b.encodingLimit||a.unit!=b.unit||
                    !a.value.isFinite()||!b.value.isFinite())null
                else MeasurementChange(source,pid,a.label,a.value,b.value,a.unit)
            }
        }
        val repairReview=KnowledgeRepairReview.evaluate(first,second){source->
            KnowledgeRepairReview.monitorState(current,source)
        }
        val monitorChanges=common.map{it.responder}.distinct().sorted().flatMap{source->
            KnowledgeMonitorComparison.compare(source,KnowledgeScanEvidence.monitors(reference,source),
                KnowledgeScanEvidence.monitors(current,source))
        }
        return Result(changes,(first.keys+second.keys).toSet()-common,measurements,repairReview,monitorChanges)
    }
}
