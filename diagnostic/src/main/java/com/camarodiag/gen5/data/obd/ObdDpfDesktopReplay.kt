package com.camarodiag.gen5.data.obd

import java.util.Locale

/** Historical desktop CAN transcript replay, without a command channel.
 * Replays the acquisition sequence and application envelopes; only the FAP
 * projection is rederived, not unrelated presentation fields. */
object ObdDpfDesktopReplay {
    data class Exchange(val request:String,val response:String,val status:String)
    data class Projection(val snapshot:ObdMode08Definition.DpfComparisonSnapshot,
        val tx:String,val rx:String,val elmProtocol:Int?)
    private fun hex(bytes:List<Int>)=bytes.joinToString("") { "%02X".format(Locale.ROOT,it) }
    private fun bytes(value:String,max:Int):List<Int> {
        require(value.length in 2..(2*max)&&value.length%2==0&&value.all { it in "0123456789ABCDEF" })
        return value.chunked(2).map { it.toInt(16) }
    }
    fun replay(vin:String,txHex:String,rxHex:String,windowsProtocol:Int?,linux:Boolean,
        rows:List<Exchange>):Projection {
        require(vin.matches(Regex("[A-HJ-NPR-Z0-9]{17}"))&&rows.size in 2..2048)
        fun address(value:String):Int {
            require(value.matches(Regex("[0-9A-Fa-f]{1,8}")))
            return value.toLong(16).also { require(it<=0x1fffffffL) }.toInt()
        }
        val tx=address(txHex);val rx=address(rxHex)
        val extended=tx !in 0x7e0..0x7e7
        if(extended){
            require((tx and 0xffff00ff.toInt())==0x18da00f1)
            val ecu=(tx shr 8) and 255
            require(ecu !in setOf(0xf1,0xfe,0xff)&&rx==(0x18daf100 or ecu))
        }else require(rx==tx+8)
        val protocol=if(linux){
            require(windowsProtocol==null);null
        }else when(windowsProtocol){
            33->6;34->7;35->8;36->9
            else->error("Unsupported Windows CAN protocol")
        }
        require(protocol==null||extended==(protocol in setOf(7,9)))
        val format=if(extended)"%08X"else "%03X"
        val source=format.format(Locale.ROOT,rx)
        val requestId=format.format(Locale.ROOT,tx)
        val observations=mutableListOf<ObdMode08Definition.DpfObservation>()
        var index=0
        fun read(q:List<Int>):List<Int>{
            val row=rows.getOrNull(index++)?:error("Missing archive exchange")
            require(row.request==hex(q)&&row.status in setOf("PASSED","RAW"))
            val p=bytes(row.response,4095)
            require(p.first()==q[0]+0x40&&p.size>=q.size&&p.take(q.size).drop(1)==q.drop(1))
            if(q[0] in setOf(1,2)&&q[1]%32!=0){
                require(SafeObdRequestPolicy.acceptsMode01DataWidth(q[1],p.size-q.size))
                if(q[0]==1){
                    if(ObdJ1979Status.width(q[1])!=null)require(ObdJ1979Status.decodeResponse(q,p)!=null)
                    if(ObdJ1979MultiSignal.width(q[1])!=null)require(ObdJ1979MultiSignal.decodeData(q[1],p.drop(2))!=null)
                }
            }
            if(q[0] in setOf(3,7,10))require(ObdNumberedDtcRecords.validPositive(p,q[0]+0x40))
            if(q[0]==6&&q[1]%32!=0){
                // Archive rows are complete application PDUs for one
                // selected ECU, never anonymous adapter console messages.
                // Keep identical repeats, but reject contradictory values
                // for the same MID/TID/UASID as the physical scan does.
                require(ObdCanMonitorRecords.projectSelected(row.request,row.response,"PASSED").isNotEmpty())
            }
            if(q[0]==9&&q[1]%32!=0){
                require(p.size>2)
                // A positive header alone is not a valid known InfoType.
                // Match the native/Windows live admission contract while
                // retaining unidentified OEM records as raw observations.
                if(q[1] in ObdJ1979Mode09Data.canDataTypes)
                    require(ObdJ1979Mode09Data.decodeLive(row.request,row.response)!=null)
            }
            observations+=ObdMode08Definition.DpfObservation(q,p,true)
            return p
        }
        val vinRecord=listOf(0x49,2,1)+vin.map { it.code }
        require(read(listOf(9,2))==vinRecord)
        for(mode in listOf(3,7,10))read(listOf(mode))
        fun request(mode:Int,id:Int)=if(mode==2)listOf(2,id,0)else listOf(mode,id)
        fun inventory(mode:Int,members:Boolean,exclude:Set<Int> = emptySet()){
            val ids=sortedSetOf<Int>()
            var complete=false
            for(base in 0..0xe0 step 32){
                val q=request(mode,base)
                val p=read(q)
                require(p.size==q.size+4)
                val bitmap=p.drop(q.size)
                for(bit in 0 until 31)if(bitmap[bit/8] and (0x80 shr (bit%8))!=0)ids+=base+bit+1
                if(bitmap.last() and 1==0){complete=true;break}
            }
            require(complete)
            if(members)for(id in ids-exclude)read(request(mode,id))
        }
        inventory(1,true)
        val trigger=read(listOf(2,2,0))
        require(trigger.size==5)
        if(trigger.drop(3).any { it!=0 })inventory(2,true,if(linux)emptySet()else setOf(2))
        inventory(6,true)
        inventory(8,false)
        inventory(9,true,setOf(2))
        require(read(listOf(9,2))==vinRecord&&index==rows.size)
        val assessment=ObdMode08Definition.assessDpf(observations)
        return Projection(ObdMode08Definition.DpfComparisonSnapshot(vin,"PHYSICAL:$source",
            mapOf(source to assessment)),requestId,source,protocol)
    }
}
