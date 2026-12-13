package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** On-device prioritization of existing diagnostic checks. No VIN, ECU
 * address, raw capture, account, source text or community record in the packet. */
internal object KnowledgeScanModel {
    enum class Check {
        DOCUMENTATION, OPERATING_CONDITIONS, SENSOR_PLAUSIBILITY,
        FREEZE_FRAME, FUEL_TRIMS, MISSING_MEASUREMENTS, MONITOR_RESULTS,
        PERSISTENT_CODES, NEW_CODES, NON_REOBSERVED_CODES, COMPARE_CONDITIONS
    }
    data class Packet(val payload:String,val checks:List<Check>,val comparison:Boolean=false){
        fun prompt()=if(comparison) "Prioritize review of two diagnostic snapshots. Missing responses are unknown, not cleared codes. "+
            "No chronology, equivalent operating conditions or repair outcome is established. Differences are descriptive only. "+
            "Return exactly one JSON object with checks, listing every allowed check exactly once in priority order. Data: "+payload
            else "Prioritize the supplied read-only diagnostic review categories using the observed DTCs and measurements. "+
            "Current readings are sequential, not necessarily simultaneous, and freeze-frame readings are historical. "+
            "Encoding limits do not establish sensor failure. Mode 06 numeric relations are not OEM pass/fail verdicts. No confirmed cause is supplied. "+
            "Return exactly one JSON object with checks, listing every allowed check exactly once in priority order. "+
            "Do not return repair instructions, prose or new categories. Data: "+payload
    }
    fun prepare(group:KnowledgeScanGroup,context:KnowledgeScanContext,hits:List<KnowledgeHit>):Packet?{
        if(group.mode !in setOf(3,7,10)||group.codes.size !in 1..32||
            group.codes.any{!Regex("[PBCU][0-3][0-9A-F]{3}").matches(it)}||
            hits.any{it.entry.safetyCritical})return null
        if(context.liveMeasurements.isEmpty()&&context.frozenMeasurements.isEmpty()&&
            context.fuelTrims.isEmpty()&&context.advertisedWithoutVerifiedMeasurement.isEmpty()&&
            context.monitors.measurements.isEmpty()&&context.monitors.missingAdvertisedMids.isEmpty())return null
        if(!context.freezeFrameMatched&&context.frozenMeasurements.isNotEmpty())return null
        fun measurements(rows:List<KnowledgeScanMeasurement>):JSONArray {
            require(rows.size<=13&&rows.map{it.pid}.distinct().size==rows.size)
            return JSONArray().apply{rows.forEach{
                require(it.value.isFinite()&&it.pid in 1..255)
                put(JSONObject().put("pid",it.pid).put("value",it.value).put("unit",it.unit)
                    .put("encodingLimit",it.encodingLimit))
            }}
        }
        val checks=buildList{
            add(Check.DOCUMENTATION)
            if(context.liveMeasurements.isNotEmpty())add(Check.OPERATING_CONDITIONS)
            if((context.liveMeasurements+context.frozenMeasurements).any{it.encodingLimit})add(Check.SENSOR_PLAUSIBILITY)
            if(context.freezeFrameMatched)add(Check.FREEZE_FRAME)
            if(context.fuelTrims.isNotEmpty())add(Check.FUEL_TRIMS)
            if(context.advertisedWithoutVerifiedMeasurement.isNotEmpty()||context.monitors.missingAdvertisedMids.isNotEmpty())add(Check.MISSING_MEASUREMENTS)
            if(context.monitors.measurements.isNotEmpty())add(Check.MONITOR_RESULTS)
        }
        val trims=JSONArray()
        require(context.fuelTrims.size<=16)
        for(t in context.fuelTrims){
            val value=requireNotNull(t.number)
            require(t.attribution=="DEFINED"&&value.isFinite()&&t.bank in 1..4)
            trims.put(JSONObject().put("bank",t.bank).put("signal",t.name).put("value",value)
                .put("encodingLimit",t.rawEncoded in setOf(0,255)))
        }
        val monitorRows=JSONArray()
        // Prioritize unusual numeric relationships in the bounded packet;
        // the complete count stays visible and the UI retains original data.
        for(m in context.monitors.measurements.sortedBy{if(it.numericRelation=="WITHIN")1 else 0}.take(16)){
            require(m.mid in 1..255&&m.tid in 0..255&&m.uasid in 0..255&&
                listOf(m.value,m.minimum,m.maximum).all{it.isFinite()}&&
                m.numericRelation in setOf("WITHIN","BELOW","ABOVE","INVERTED_LIMITS"))
            monitorRows.put(JSONObject().put("mid",m.mid).put("tid",m.tid).put("uasid",m.uasid)
                .put("monitor",m.monitor).put("test",m.test).put("value",m.value)
                .put("minimum",m.minimum).put("maximum",m.maximum).put("unit",m.unit)
                .put("numericRelation",m.numericRelation))
        }
        val payload=JSONObject().put("schema","camarodiag-local-scan-review-v1")
            .put("dtcMode",group.mode).put("dtcs",JSONArray(group.codes.sorted()))
            .put("live",measurements(context.liveMeasurements))
            .put("freezeFrameMatched",context.freezeFrameMatched)
            .put("frozen",measurements(context.frozenMeasurements)).put("fuelTrims",trims)
            .put("missingAdvertisedPids",JSONArray(context.advertisedWithoutVerifiedMeasurement.sorted()))
            .put("monitorResults",monitorRows)
            .put("monitorResultCount",context.monitors.measurements.size)
            .put("monitorInventoryComplete",context.monitors.inventoryComplete)
            .put("missingAdvertisedMids",JSONArray(context.monitors.missingAdvertisedMids.sorted()))
            .put("documentaryLeadCount",hits.size.coerceAtMost(30))
            .put("allowedChecks",JSONArray(checks.map{it.name}))
        return Packet(payload.toString(),checks)
    }
    fun prepareComparison(result:KnowledgeScanComparison.Result):Packet?{
        if(result.changes.isEmpty()&&result.repairReview.isEmpty())return null
        // Ephemeral aliases preserve same-source grouping without disclosing
        // CAN addresses, vehicle identifiers or account information.
        val sources=(result.changes.map{it.key.responder}+result.unavailable.map{it.responder}+
            result.repairReview.map{it.responder}+result.monitorChanges.map{it.responder}).distinct().sorted()
        if(sources.size>16||result.changes.size>48||result.measurements.size>208||result.repairReview.size>16)return null
        val aliases=sources.withIndex().associate{it.value to "S"+(it.index+1)}
        val code=Regex("[PBCU][0-3][0-9A-F]{3}")
        val changes=JSONArray()
        for(c in result.changes){
            val all=c.persistent+c.newlyObserved+c.noLongerObserved
            require(c.key.mode in setOf(3,7,10)&&all.size<=64&&all.all{code.matches(it)})
            changes.put(JSONObject().put("source",aliases.getValue(c.key.responder)).put("mode",c.key.mode)
                .put("persistent",JSONArray(c.persistent.sorted())).put("new",JSONArray(c.newlyObserved.sorted()))
                .put("notReobserved",JSONArray(c.noLongerObserved.sorted())))
        }
        val measurements=JSONArray()
        for(m in result.measurements.take(24)){
            require(m.reference.isFinite()&&m.current.isFinite()&&m.pid in 1..255)
            measurements.put(JSONObject().put("source",aliases.getValue(m.responder)).put("pid",m.pid)
                .put("reference",m.reference).put("current",m.current).put("unit",m.unit))
        }
        val missing=JSONArray()
        for(k in result.unavailable){
            require(k.mode in setOf(3,7,10))
            missing.put(JSONObject().put("source",aliases.getValue(k.responder)).put("mode",k.mode))
        }
        val repairRows=JSONArray()
        for(row in result.repairReview){
            require(row.referenceCodes.size<=32&&row.referenceCodes.all{code.matches(it)}&&row.missingModes.all{it in setOf(3,7,10)})
            val modes=JSONArray()
            for((mode,codes) in row.currentByMode.toSortedMap()){
                require(mode in setOf(3,7,10)&&codes.size<=32&&codes.all{code.matches(it)})
                modes.put(JSONObject().put("mode",mode).put("codes",JSONArray(codes.sorted())))
            }
            val item=JSONObject().put("source",aliases.getValue(row.responder))
                .put("status",row.status.name).put("referenceCodes",JSONArray(row.referenceCodes.sorted()))
                .put("currentByMode",modes).put("missingModes",JSONArray(row.missingModes.sorted()))
            row.monitors?.let{monitor->item.put("milOn",monitor.milOn).put("reportedDtcCount",monitor.reportedDtcCount)
                .put("readiness",monitor.readiness.name)}
            repairRows.put(item)
        }
        val monitorRows=JSONArray()
        for(row in result.monitorChanges.sortedBy{if(it.status==KnowledgeMonitorComparison.Status.COMPARABLE)1 else 0}.take(16)){
            val key=row.key
            require(key.mid in 1..255&&key.tid in 0..255&&key.uasid in 0..255)
            val item=JSONObject().put("source",aliases.getValue(row.responder)).put("mid",key.mid)
                .put("tid",key.tid).put("uasid",key.uasid).put("status",row.status.name)
            if(row.status==KnowledgeMonitorComparison.Status.COMPARABLE){
                val old=requireNotNull(row.before);val now=requireNotNull(row.after)
                require(listOf(old.value,now.value,old.minimum,old.maximum).all{it.isFinite()})
                item.put("reference",old.value).put("current",now.value).put("minimum",old.minimum).put("maximum",old.maximum)
            }
            monitorRows.put(item)
        }
        val checks=buildList{
            add(Check.DOCUMENTATION)
            if(result.changes.any{it.persistent.isNotEmpty()})add(Check.PERSISTENT_CODES)
            if(result.changes.any{it.newlyObserved.isNotEmpty()})add(Check.NEW_CODES)
            if(result.changes.any{it.noLongerObserved.isNotEmpty()})add(Check.NON_REOBSERVED_CODES)
            if(result.unavailable.isNotEmpty()||result.repairReview.any{it.missingModes.isNotEmpty()||it.monitors==null}||
                result.monitorChanges.any{it.status!=KnowledgeMonitorComparison.Status.COMPARABLE})add(Check.MISSING_MEASUREMENTS)
            if(result.measurements.isNotEmpty())add(Check.COMPARE_CONDITIONS)
            if(result.monitorChanges.isNotEmpty()||result.repairReview.any{it.monitors!=null})add(Check.MONITOR_RESULTS)
        }
        if(checks.size==1)return null
        val payload=JSONObject().put("schema","camarodiag-local-comparison-review-v1")
            .put("changes",changes).put("unavailable",missing).put("measurements",measurements)
            .put("measurementCount",result.measurements.size)
            .put("postIntervention",repairRows).put("monitorChanges",monitorRows)
            .put("monitorChangeCount",result.monitorChanges.size)
            .put("allowedChecks",JSONArray(checks.map{it.name}))
        return Packet(payload.toString(),checks,comparison=true)
    }
    fun validate(raw:String,packet:Packet):List<Check>{
        require(raw.length in 2..2048)
        val parser=JSONTokener(raw)
        val root=parser.nextValue() as? JSONObject?:error("Invalid scan review")
        require(parser.nextClean()=='\u0000'&&root.keys().asSequence().toSet()==setOf("checks"))
        val values=root.getJSONArray("checks")
        require(values.length()==packet.checks.size)
        val result=(0 until values.length()).map{index->
            val name=values.get(index) as? String?:error("Invalid check")
            packet.checks.single{it.name==name}
        }
        require(result.toSet()==packet.checks.toSet()&&result.distinct().size==result.size)
        return result
    }
}
