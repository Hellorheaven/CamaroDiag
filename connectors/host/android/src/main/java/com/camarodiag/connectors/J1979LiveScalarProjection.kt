package com.camarodiag.connectors

import java.util.Locale
import java.io.ByteArrayInputStream
import java.security.MessageDigest

/**
 * Separate engineering projection of an independently replayed CL/1 archive.
 * CL/1 remains an immutable raw recording. It does not contain dedicated
 * configuration or layout admissions, so no context-dependent scale is assumed.
 */
object J1979LiveScalarProjection {
    data class Sample(val cycle:Int,val pid:Int,val elapsedMs:Long,val sourceStatus:String,
        val responseHex:String?,val interpretation:String,val name:String?,val unit:String?,val number:Double?)
    data class Channel(val pid:Int,val name:String?,val unit:String?,val requested:Int,val attempted:Int,
        val count:Int,val missing:Int,val minimum:Double?,val maximum:Double?,val mean:Double?,
        val lastVerifiedValue:Double?,val lastVerifiedElapsedMs:Long?,val outcomes:Map<String,Int>)
    data class Projection(val vin:String,val tx:Int,val rx:Int,val identityRechecked:Boolean,
        val sourceCompleted:Boolean,val numericProjectionComplete:Boolean,val samples:List<Sample>,
        val channels:List<Channel>) {
        fun report():Map<String,Any?> = linkedMapOf(
            "schema" to "camarodiag-j1979-cl1-scalar-projection-v1",
            "vin" to vin,"tx" to tx,"rx" to rx,"identity_rechecked" to identityRechecked,
            "source_completed" to sourceCompleted,"numeric_projection_complete" to numericProjectionComplete,
            "physical_vehicle_verified" to false,"authenticated" to false,"permits_programming" to false,
            "samples" to samples.map { s -> linkedMapOf(
                "cycle" to s.cycle,"pid" to s.pid,"elapsed_ms" to s.elapsedMs,"source_status" to s.sourceStatus,
                "response_hex" to s.responseHex,"interpretation" to s.interpretation,
                "name" to s.name,"unit" to s.unit,"number" to s.number) },
            "channels" to channels.map { c -> linkedMapOf(
                "pid" to c.pid,"name" to c.name,"unit" to c.unit,"requested" to c.requested,
                "attempted" to c.attempted,"count" to c.count,"missing" to c.missing,"minimum" to c.minimum,
                "maximum" to c.maximum,"mean" to c.mean,"last_verified_value" to c.lastVerifiedValue,
                "last_verified_elapsed_ms" to c.lastVerifiedElapsedMs,"outcomes" to c.outcomes) })
    }
    private val contextual = setOf(0x0B,0x10,0x44,0x4F,0x50)+
        (6..9)+(0x24..0x2B)+(0x34..0x3B)+(0x55..0x58)
    private fun hex(pid:Int)=pid.toString(16).uppercase(Locale.ROOT).padStart(2,'0')
    private fun integer(value:Any?,min:Long,max:Long):Long {
        val n=when(value){is Int->value.toLong();is Long->value;else->error("Invalid replay integer")}
        require(n in min..max)
        return n
    }
    private class Accumulator(val pid:Int,val requested:Int) {
        var attempted=0
        var count=0
        var name:String?=null
        var unit:String?=null
        var min:Double?=null
        var max:Double?=null
        var mean:Double?=null
        var last:Double?=null
        var elapsed:Long?=null
        val outcomes=linkedMapOf<String,Int>()
        fun add(s:Sample) {
            attempted++
            outcomes[s.interpretation]=(outcomes[s.interpretation]?:0)+1
            val number=s.number?:return
            require(number.isFinite()&&s.name!=null&&s.unit!=null)
            require(name==null||name==s.name&&unit==s.unit)
            name=s.name;unit=s.unit
            count++
            min=min?.let { minOf(it,number) }?:number
            max=max?.let { maxOf(it,number) }?:number
            mean=mean?.let { it+(number-it)/count }?:number
            last=number;elapsed=s.elapsedMs
        }
        fun result():Channel {
            require(count<=attempted&&attempted<=requested)
            return Channel(pid,name,unit,requested,attempted,count,requested-count,min,max,mean,last,elapsed,outcomes.toMap())
        }
    }
    fun project(replay:J1979LiveNativeReplay.Result,expectedVin:String):Projection {
        require(replay.captureIntegrityVerified&&!replay.cancelled)
        val profile=requireNotNull(replay.profile)
        require(CuWire.validVin(expectedVin)&&profile.vin==expectedVin)
        val summary=requireNotNull(replay.summary)
        val result=requireNotNull(replay.result)
        require(result["declared_vin"]==expectedVin&&result["raw_only"]==true&&result["verified"]==true)
        val identity=summary["initial_identity_verified"]==true&&summary["final_identity_verified"]==true
        val rows=result["samples"] as? List<*>?:error("Missing CL/1 samples")
        require(rows.size<=J1979LiveNativeReplay.MAX_SAMPLES)
        val selected=profile.pids().toList()
        val stats=selected.associateWith { Accumulator(it,profile.cycles) }
        val samples=ArrayList<Sample>(rows.size)
        var previous=-1L
        for((index,item) in rows.withIndex()) {
            val row=item as? Map<*,*>?:error("Invalid CL/1 sample")
            val cycle=integer(row["cycle"],1,profile.cycles.toLong()).toInt()
            val pid=integer(row["pid"],1,255).toInt()
            require(cycle==index/selected.size+1&&pid==selected[index%selected.size])
            val elapsed=integer(row["elapsed_ms"],0,604000)
            require(elapsed>=previous);previous=elapsed
            val status=row["status"] as? String?:error("Missing CL/1 status")
            require(status in setOf("RAW","NEGATIVE","TIMEOUT"))
            val response=row["response_hex"] as? String
            require(response==null||response.length in 6..8190&&response.length%2==0&&
                response.all { it in "0123456789ABCDEF" })
            require((response==null)==(status=="TIMEOUT"))
            if(status=="RAW")require(response?.startsWith("41"+hex(pid))==true)
            if(status=="NEGATIVE")require(response?.length==6&&response.startsWith("7F01")&&
                response.takeLast(2) !in setOf("00","78"))
            val decoded=if(identity&&status=="RAW"&&pid !in contextual)
                J1979CampaignSemantics.decodePositive("01"+hex(pid),response)?.measurement() else null
            val meaning=when {
                status!="RAW"->status
                !identity->"IDENTITY_UNVERIFIED"
                pid in contextual->"CONTEXT_REQUIRED"
                decoded==null->"RAW_UNINTERPRETED"
                else->"DOCUMENTED_SCALAR"
            }
            val sample=Sample(cycle,pid,elapsed,status,response,meaning,decoded?.name,decoded?.unit,decoded?.number)
            stats.getValue(pid).add(sample);samples.add(sample)
        }
        val channels=selected.map { stats.getValue(it).result() }
        val complete=replay.completed()
        return Projection(expectedVin,profile.tx,profile.rx,identity,complete,
            complete&&identity&&channels.all { it.count==it.requested },samples.toList(),channels)
    }
    /** UTF-8, stable numeric formatting and explicit missing values. */
    fun csv(p:Projection,captureSha256:String):ByteArray {
        require(captureSha256.matches(Regex("[0-9a-f]{64}")))
        val out=StringBuilder("cycle,pid_hex,elapsed_ms,source_status,interpretation,name,number,unit,response_hex,vin,tx_can_id,rx_can_id,capture_sha256\r\n")
        fun quote(s:String?)=s?.let { "\""+it.replace("\"","\"\"")+"\"" }.orEmpty()
        for(s in p.samples) {
            out.append(s.cycle).append(',').append(hex(s.pid)).append(',').append(s.elapsedMs).append(',')
                .append(s.sourceStatus).append(',').append(s.interpretation).append(',').append(quote(s.name)).append(',')
                .append(s.number?.toString().orEmpty()).append(',').append(quote(s.unit)).append(',')
                .append(s.responseHex.orEmpty()).append(',').append(p.vin).append(',')
                .append(p.tx.toString(16).uppercase(Locale.ROOT)).append(',')
                .append(p.rx.toString(16).uppercase(Locale.ROOT)).append(',').append(captureSha256).append("\r\n")
            require(out.length<=40*1024*1024)
        }
        return out.toString().toByteArray(Charsets.UTF_8)
    }
}


/** Compare verified original CL/1 recordings, not editable report values.
 * Scalar definitions are intentionally context-free; missing values stay null.
 * No temporal alignment, ECU authentication, or mechanical verdict is claimed. */
object J1979ScalarComparison {
    const val MAX_TOTAL_BYTES=64*1024*1024
    private data class Recording(val hash:String,val identityRechecked:Boolean,val sourceCompleted:Boolean,
        val numericProjectionComplete:Boolean,val channels:List<J1979LiveScalarProjection.Channel>)
    data class Result(val vin:String,val tx:Int,val rx:Int,val extended:Boolean,val hashes:List<String>,
        val allNumericComplete:Boolean,val document:Map<String,Any?>) {
        fun report():Map<String,Any?> = document
    }
    fun validPair(tx:Int,rx:Int,extended:Boolean):Boolean =
        if(extended) rx in 0x18DAF100..0x18DAF1EF&&rx and 255!=0xF1&&tx==(0x18DA00F1 or ((rx and 255) shl 8))
        else rx in 0x7E8..0x7EF&&tx==rx-8

    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }
    private fun channel(c:J1979LiveScalarProjection.Channel):Map<String,Any?> = linkedMapOf(
        "requested" to c.requested,"attempted" to c.attempted,"count" to c.count,"missing" to c.missing,
        "minimum" to c.minimum,"maximum" to c.maximum,"mean" to c.mean,
        "last_verified_value" to c.lastVerifiedValue,"last_verified_elapsed_ms" to c.lastVerifiedElapsedMs,
        "outcomes" to c.outcomes.toSortedMap()
    )
    fun compare(originals:List<ByteArray>,vin:String,tx:Int,rx:Int,extended:Boolean,
        current:()->Unit={}):Result {
        require(CuWire.validVin(vin)&&validPair(tx,rx,extended)&&originals.size in 2..16)
        var total=0
        val hashes=HashSet<String>()
        val recordings=ArrayList<Recording>()
        for(original in originals) {
            current()
            require(original.isNotEmpty()&&original.size<=J1979LiveNativeReplay.MAX_CAPTURE&&original.size<=MAX_TOTAL_BYTES-total)
            total+=original.size
            val bytes=original.copyOf()
            val hash=sha(bytes)
            require(hashes.add(hash)) { "Duplicate original CL/1 capture" }
            val replay=J1979LiveNativeReplay.decode(ByteArrayInputStream(bytes),null)
            val profile=requireNotNull(replay.profile)
            require(profile.tx==tx&&profile.rx==rx&&profile.extended==extended) { "CL/1 physical pair differs" }
            val projected=J1979LiveScalarProjection.project(replay,vin)
            recordings.add(Recording(hash,projected.identityRechecked,projected.sourceCompleted,
                projected.numericProjectionComplete,projected.channels))
        }
        val indexed=recordings.map { run->run.channels.associateBy { it.pid } }
        val union=indexed.flatMap { it.keys }.toSortedSet()
        val shared=union.filter { pid->indexed.all { it.containsKey(pid) } }
        val identity=recordings.all { it.identityRechecked }
        val sourceComplete=recordings.all { it.sourceCompleted }
        val numericComplete=recordings.all { it.numericProjectionComplete }
        val comparison=union.map { pid->
            current()
            val selected=indexed.map { it[pid] }
            val usable=selected.filterNotNull().filter { it.count>0 }
            val definitions=usable.map { it.name to it.unit }.distinct()
            val comparable=identity&&usable.size==recordings.size&&definitions.size==1
            val means=if(comparable)usable.map { requireNotNull(it.mean) } else emptyList()
            val range=if(comparable)means.maxOrNull()!!-means.minOrNull()!! else null
            require(range==null||range.isFinite())
            linkedMapOf<String,Any?>(
                "pid" to pid,"name" to definitions.singleOrNull()?.first,"unit" to definitions.singleOrNull()?.second,
                "recordings" to selected.map { it?.let(::channel) },
                "recordings_with_numeric_values" to usable.size,
                "comparable" to comparable,"mean_range" to range
            )
        }
        val orderedHashes=recordings.map { it.hash }
        val document=linkedMapOf<String,Any?>(
            "schema" to "camarodiag-j1979-cl1-scalar-comparison-v1",
            "vin" to vin,"tx" to tx,"rx" to rx,"extended" to extended,
            "recordings" to recordings.map { r->linkedMapOf(
                "capture_sha256" to r.hash,"original_capture_replayed" to true,
                "identity_rechecked" to r.identityRechecked,"source_completed" to r.sourceCompleted,
                "numeric_projection_complete" to r.numericProjectionComplete,
                "selected_pids" to r.channels.map { it.pid }) },
            "shared_pids" to shared,"channel_comparison" to comparison,
            "all_identities_rechecked" to identity,"all_recordings_complete" to sourceComplete,
            "all_numeric_complete" to numericComplete,"scope_independently_supplied" to true,
            "time_aligned" to false,"diagnostic_verdict" to null,"physical_vehicle_verified" to false,
            "authenticated" to false,"permits_programming" to false
        )
        current()
        return Result(vin,tx,rx,extended,orderedHashes,numericComplete,document)
    }
}
