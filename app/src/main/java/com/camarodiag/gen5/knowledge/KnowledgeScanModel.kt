package com.camarodiag.gen5.knowledge

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** On-device prioritization of existing diagnostic checks. No VIN, ECU
 * address, raw capture, account, source text or community record in the packet. */
internal object KnowledgeScanModel {
    enum class Check {
        DOCUMENTATION, OPERATING_CONDITIONS, SENSOR_PLAUSIBILITY,
        FREEZE_FRAME, FUEL_TRIMS, MISSING_MEASUREMENTS, MONITOR_RESULTS
    }
    data class Packet(val payload:String,val checks:List<Check>){
        fun prompt()="Prioritize the supplied read-only diagnostic review categories using the observed DTCs and measurements. "+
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
