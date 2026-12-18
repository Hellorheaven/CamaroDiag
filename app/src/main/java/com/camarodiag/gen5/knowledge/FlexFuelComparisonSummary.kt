package com.camarodiag.gen5.knowledge

import java.text.Normalizer
import java.util.Locale

/** Numerical summary of an already reviewed pair, never a firmware patch or
 * proof that all stock engine maps are unchanged. Labels are documentary. */
internal object FlexFuelComparisonSummary {
    enum class Group { ACTIVATION, SENSOR, ETHANOL, GASOLINE, AMBIGUOUS, UNCLASSIFIED, TORQUE_POWER,
        GASOLINE_TORQUE_POWER, ETHANOL_TORQUE_POWER, OTHER_TORQUE_POWER }
    enum class State { CHANGED, UNCHANGED, NOT_COMPARABLE }
    enum class Focus { ALL, GASOLINE, ETHANOL, TORQUE, POWER, GASOLINE_TORQUE, ETHANOL_TORQUE, GASOLINE_POWER, ETHANOL_POWER }
    data class FocusRow(val name:KnowledgeText,val state:State)
    data class FocusReport(val focus:Focus,val documented:Int,val changed:Int,val unchanged:Int,
        val notComparable:Int,val details:List<FocusRow>){
        val completeCalibrationVerified get()=false
    }
    data class Row(val group:Group,val changed:Int,val unchanged:Int,val notComparable:Int){
        val total get()=changed+unchanged+notComparable
    }
    data class Report(val tableCount:Int,val rows:List<Row>){
        val gasolineTablesDocumented get()=rows.any{it.group==Group.GASOLINE}
        val gasolineTorquePowerDocumented get()=rows.any{it.group==Group.GASOLINE_TORQUE_POWER}
        val fullStockPreservationProven get()=false
        val activationProven get()=false
    }
    private val torquePower=Regex("""\b(torque|couple|power|puissance|driver demand|demande conducteur)\b""")
    private fun group(t:KnowledgeTableComparison.TableReport):Group =
        when(FlexFuelTableEvidence.classify(t.id,t.name,t.rows,t.columns,t.xAxis!=null||t.yAxis!=null)){
            FlexFuelTableEvidence.Category.ACTIVATION_SCALAR->Group.ACTIVATION
            FlexFuelTableEvidence.Category.SENSOR_PARAMETER->Group.SENSOR
            FlexFuelTableEvidence.Category.ETHANOL_TABLE->Group.ETHANOL
            FlexFuelTableEvidence.Category.GASOLINE_TABLE->Group.GASOLINE
            FlexFuelTableEvidence.Category.AMBIGUOUS_FUEL_TABLE->Group.AMBIGUOUS
            null->Group.UNCLASSIFIED
        }
    private fun normalizedLabel(t:KnowledgeTableComparison.TableReport):String=
        Normalizer.normalize(t.id+" "+t.name.fr+" "+t.name.en,Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+")," ")
    private fun isTorquePower(t:KnowledgeTableComparison.TableReport):Boolean=
        torquePower.containsMatchIn(normalizedLabel(t))

    /** Answer only the requested category of already reviewed definitions.
     * An absent table is not an unchanged table. Torque and power are distinct
     * lexical categories, even when a definition mentions both. */
    fun focus(comparison:KnowledgeTableComparison.Report,focus:Focus):FocusReport? {
        if(comparison.status!=KnowledgeTableComparison.Status.REVIEWED_PAIR||
            comparison.tables.map{it.id}.distinct().size!=comparison.tables.size)return null
        val torque=Regex("""\b(torque|couple)\b""")
        val power=Regex("""\b(power|puissance)\b""")
        val rows=orderedTables(comparison).filter{t->
            val fuel=group(t)
            val label=normalizedLabel(t)
            val isTorque=torque.containsMatchIn(label)
            val isPower=power.containsMatchIn(label)
            when(focus){
                Focus.ALL->true
                Focus.GASOLINE->fuel==Group.GASOLINE
                Focus.ETHANOL->fuel==Group.ETHANOL
                Focus.TORQUE->isTorque
                Focus.POWER->isPower
                Focus.GASOLINE_TORQUE->fuel==Group.GASOLINE&&isTorque
                Focus.ETHANOL_TORQUE->fuel==Group.ETHANOL&&isTorque
                Focus.GASOLINE_POWER->fuel==Group.GASOLINE&&isPower
                Focus.ETHANOL_POWER->fuel==Group.ETHANOL&&isPower
            }
        }.map{FocusRow(it.name,state(it))}
        return FocusReport(focus,rows.size,rows.count{it.state==State.CHANGED},
            rows.count{it.state==State.UNCHANGED},rows.count{it.state==State.NOT_COMPARABLE},
            rows.take(20))
    }
    private fun validField(f:KnowledgeTableComparison.FieldReport):Boolean =
        f.count>0 && f.changedCount in 0..f.count && f.unit.isNotBlank() &&
            listOf(f.referenceMin,f.referenceMax,f.candidateMin,f.candidateMax,f.minDelta,f.maxDelta).all{it.isFinite()} &&
            f.referenceMin<=f.referenceMax && f.candidateMin<=f.candidateMax && f.minDelta<=f.maxDelta &&
            (if(f.changedCount==0)f.referenceMin==f.candidateMin && f.referenceMax==f.candidateMax &&
                f.minDelta==0.0 && f.maxDelta==0.0
             else f.minDelta!=0.0 || f.maxDelta!=0.0) &&
            // No cell delta can lie outside the extrema of the two images.
            // A scalar has one exact delta, not merely two equal bounds.
            f.minDelta >= f.candidateMin-f.referenceMax &&
            f.maxDelta <= f.candidateMax-f.referenceMin &&
            // The minima and maxima of each image must be reachable within
            // the reported delta interval, regardless of cell ordering.
            f.candidateMin-f.referenceMin in f.minDelta..f.maxDelta &&
            f.candidateMax-f.referenceMax in f.minDelta..f.maxDelta &&
            // One changed cell cannot produce both positive and negative deltas.
            (f.changedCount!=1 || f.minDelta>=0.0 || f.maxDelta<=0.0) &&
            (f.count!=1 || (f.referenceMin==f.referenceMax && f.candidateMin==f.candidateMax &&
                f.minDelta==f.maxDelta && f.minDelta==f.candidateMin-f.referenceMin)) &&
            (if(f.changedCount==f.count)f.minDelta!=0.0 && f.maxDelta!=0.0
             else f.minDelta<=0.0 && f.maxDelta>=0.0)
    fun state(t:KnowledgeTableComparison.TableReport):State {
        val v=t.values?:return State.NOT_COMPARABLE
        if(t.status!=KnowledgeTableComparison.TableStatus.ALIGNED||
            t.rows !in 1..256||t.columns !in 1..256||v.count!=t.rows*t.columns||v.count>4096||
            !validField(v)||
            t.columns>1&&t.xAxis==null||t.rows>1&&t.yAxis==null||
            t.xAxis?.let{it.count!=t.columns||it.changedCount!=0||!validField(it)||
                it.count>1&&it.referenceMin==it.referenceMax}==true||
            t.yAxis?.let{it.count!=t.rows||it.changedCount!=0||!validField(it)||
                it.count>1&&it.referenceMin==it.referenceMax}==true)return State.NOT_COMPARABLE
        return if(v.changedCount==0)State.UNCHANGED else State.CHANGED
    }
    /** Put actionable differences first; an unavailable comparison is never
     * hidden behind a large list of identical values. */
    fun orderedTables(comparison:KnowledgeTableComparison.Report,filter:State?=null):List<KnowledgeTableComparison.TableReport> {
        if(comparison.status!=KnowledgeTableComparison.Status.REVIEWED_PAIR||
            comparison.tables.map{it.id}.distinct().size!=comparison.tables.size)return emptyList()
        return comparison.tables.filter{filter==null||state(it)==filter}.sortedBy{
            when(state(it)){State.CHANGED->0;State.NOT_COMPARABLE->1;State.UNCHANGED->2}
        }
    }
    fun inspect(comparison:KnowledgeTableComparison.Report):Report?{
        if(comparison.status!=KnowledgeTableComparison.Status.REVIEWED_PAIR||comparison.tables.isEmpty()||
            comparison.tables.map{it.id}.distinct().size!=comparison.tables.size)return null
        val classified=comparison.tables.map{it to group(it)}
        if(classified.none{it.second!=Group.UNCLASSIFIED||isTorquePower(it.first)})return null
        val counts=linkedMapOf<Group,IntArray>()
        fun add(group:Group,state:State){counts.getOrPut(group){IntArray(State.entries.size)}[state.ordinal]++}
        for((table,group) in classified){
            val state=state(table)
            add(group,state)
            // Independent overlay: an ethanol torque map belongs to both
            // categories. Do not sum this overlay with the primary groups.
            if(isTorquePower(table)){
                add(Group.TORQUE_POWER,state)
                add(when(group){
                    Group.GASOLINE->Group.GASOLINE_TORQUE_POWER
                    Group.ETHANOL->Group.ETHANOL_TORQUE_POWER
                    else->Group.OTHER_TORQUE_POWER
                },state)
            }
        }
        return Report(comparison.tables.size,Group.entries.mapNotNull{g->counts[g]?.let{
            Row(g,it[State.CHANGED.ordinal],it[State.UNCHANGED.ordinal],it[State.NOT_COMPARABLE.ordinal])
        }})
    }
}
