package com.camarodiag.gen5.ui

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

internal object DpfDesktopArchiveFixture {
    const val vin="1G1FA1RXXR0123456"
    fun archive(linux:Boolean,active:Boolean,protocol:Int=33,tx:String="7E0",rx:String="7E8"):JSONObject {
        val identity="490201"+vin.map { "%02X".format(it.code) }.joinToString("")
        val steps=JSONArray()
        fun add(q:String,p:String,status:String="PASSED"){
            steps.put(JSONObject().put(if(linux)"request_hex" else "requestHex",q)
                .put(if(linux)"response_hex" else "responseHex",p)
                .put("status",status).put(if(linux)"duration_ms" else "durationMs",0))
        }
        add("0902",identity)
        add("03","4300");add("07","4700");add("0A","4A00")
        add("0100","410000000001");add("0120","412000000001")
        add("0140","414000008001");add("0160","416000000001")
        add("0180","418000200000")
        add("0151","415104")
        add("018B",if(active)"418B03030000000000" else "418B03020000000000","RAW")
        add("020200","4202000000")
        add("0600","460000000000");add("0800","480040000000")
        add("0900","490040000000");add("0902",identity)
        val root=JSONObject().put("schema",if(linux)"camarodiag-functional-j1979-can-linux-c-v1"
            else "camarodiag-functional-j1979-can-v1").put("protocol","SAE-J1979")
            .put(if(linux)"tx_can_id" else "requestCanId",tx)
            .put(if(linux)"rx_can_id" else "responseCanId",rx)
        val result=if(linux)root else JSONObject().also {
            root.put("result",it).put("protocolNumber",protocol)
        }
        result.put("completed",true).put("cancelled",false)
            .put(if(linux)"physical_vehicle_verified" else "physicalVehicleVerified",false)
            .put(if(linux)"stop_reason" else "stopReason",JSONObject.NULL)
            .put(if(linux)"final_vin_checked" else "finalVinChecked",true)
            .put(if(linux)"declared_vin" else "declaredVin",vin)
            .put(if(linux)"observed_vin" else "observedVin",vin)
            .put(if(linux)"final_vin" else "finalVin",vin)
            .put(if(linux)"duration_ms" else "durationMs",0)
            .put("steps",steps)
        if(linux)root.put("transport","LINUX_SOCKETCAN_ISOTP")
            .put("vin_match","MATCH").put("final_vin_match","MATCH")
        else result.put("nativeFinalIdentityRequired",true)
        return root
    }
}

class ObdDpfDesktopArchiveTest {
    private val vin=DpfDesktopArchiveFixture.vin
    private val codec=ObdDpfArchiveJson
    private fun archive(linux:Boolean,active:Boolean,protocol:Int=33,tx:String="7E0",rx:String="7E8")=
        DpfDesktopArchiveFixture.archive(linux,active,protocol,tx,rx)
    private fun replay(root:JSONObject)=codec.replay(root.toString().toByteArray(),vin)
    private fun rejects(block:()->Unit){
        var rejected=false
        try{block()}catch(_:Exception){rejected=true}
        assertTrue("Incompatible historical report should be rejected",rejected)
    }

    @Test fun desktopArchivesCompareInBothOrdersAndRetainOriginalScopes(){
        val windows=replay(archive(false,false))
        val linux=replay(archive(true,true))
        val result=codec.compare(windows,linux)
        assertEquals("OBSERVED_INACTIVE_TO_ACTIVE",result.changes["7E8"])
        assertEquals("OBSERVED_ACTIVE_TO_INACTIVE",codec.compare(linux,windows).changes["7E8"])
        val json=JSONObject(codec.encode(result))
        assertEquals(windows.sha256,json.getString("firstSha256"))
        assertEquals(linux.sha256,json.getString("secondSha256"))
        assertEquals("camarodiag-functional-j1979-can-v1",json.getString("firstSourceSchema"))
        assertEquals("camarodiag-functional-j1979-can-linux-c-v1",json.getString("secondSourceSchema"))
        assertEquals(6,json.getInt("firstDeclaredElmProtocol"))
        assertTrue(json.isNull("secondDeclaredElmProtocol"))
        assertFalse(json.getBoolean("canRateVerified"))
        assertFalse(json.getBoolean("activationAuthorized"))
        assertFalse(json.getBoolean("regenerationCompletionVerified"))
        assertFalse(json.getBoolean("serializedProjectionsVerified"))
        assertFalse(json.getBoolean("distinctPhysicalCapturesVerified"))
        rejects { codec.compare(windows,replay(archive(true,false))) }
        rejects { codec.compare(windows,replay(archive(false,true,35))) }
        rejects { codec.compare(windows,replay(archive(true,true,tx="7E1",rx="7E9"))) }
        val wide=replay(archive(false,true,34,"18DA10F1","18DAF110"))
        assertEquals("IN_PROGRESS",wide.snapshot.byResponder.getValue("18DAF110").regeneration)
        rejects { replay(archive(false,true,33,"18DA10F1","18DAF110")) }
        rejects { replay(archive(true,true,tx="18DAFFF1",rx="18DAF1FF")) }
    }

    @Test fun knownMode09MembersMustDecodeRatherThanOnlyEchoTheirType(){
        fun archiveWithInfo(linux:Boolean,type:Int,payload:String):JSONObject {
            val root=archive(linux,true)
            val result=if(linux)root else root.getJSONObject("result")
            val steps=result.getJSONArray("steps")
            val requestKey=if(linux)"request_hex" else "requestHex"
            val responseKey=if(linux)"response_hex" else "responseHex"
            val durationKey=if(linux)"duration_ms" else "durationMs"
            val vinIndex=steps.length()-1
            val finalVin=steps.getJSONObject(vinIndex)
            val bitmap=0x40000000L or (1L shl (32-type))
            steps.getJSONObject(vinIndex-1).put(responseKey,"4900%08X".format(bitmap))
            steps.put(vinIndex,JSONObject().put(requestKey,"09%02X".format(type))
                .put(responseKey,payload).put(durationKey,0).put("status","RAW"))
            steps.put(finalVin)
            return root
        }
        val calibration="490401"+"CALIBRATION".padEnd(16,' ').map { "%02X".format(it.code) }.joinToString("")
        for(linux in listOf(false,true)){
            assertEquals("IN_PROGRESS",replay(archiveWithInfo(linux,4,calibration))
                .snapshot.byResponder.getValue("7E8").regeneration)
            replay(archiveWithInfo(linux,6,"49060112345678"))
            for((type,invalid) in listOf(
                4 to "49040141",
                4 to ("490401"+"20".repeat(16)),
                6 to "49060212345678",
                10 to "490A0145434D"
            ))rejects { replay(archiveWithInfo(linux,type,invalid)) }
        }
    }

    @Test fun selectedMode06MembersRejectContradictoryRecords(){
        fun archiveWithMonitor(linux:Boolean,payload:String):JSONObject {
            val root=archive(linux,true)
            val result=if(linux)root else root.getJSONObject("result")
            val steps=result.getJSONArray("steps")
            val requestKey=if(linux)"request_hex" else "requestHex"
            val responseKey=if(linux)"response_hex" else "responseHex"
            val durationKey=if(linux)"duration_ms" else "durationMs"
            val page=(0 until steps.length()).single {
                steps.getJSONObject(it).getString(requestKey)=="0600"
            }
            steps.getJSONObject(page).put(responseKey,"460080000000")
            val next=page+1
            for(i in steps.length()-1 downTo next)steps.put(i+1,steps.getJSONObject(i))
            steps.put(next,JSONObject().put(requestKey,"0601")
                .put(responseKey,payload).put(durationKey,0).put("status","PASSED"))
            return root
        }
        val record="0101240064000000C8"
        for(linux in listOf(false,true)){
            replay(archiveWithMonitor(linux,"46"+record))
            replay(archiveWithMonitor(linux,"46"+record+record))
            replay(archiveWithMonitor(linux,"46"+record+"0102240065000000C8"))
            rejects { replay(archiveWithMonitor(linux,"46"+record+"0101240065000000C8")) }
            rejects { replay(archiveWithMonitor(linux,"46"+record+"0201240064000000C8")) }
            rejects { replay(archiveWithMonitor(linux,"46"+record.dropLast(2))) }
        }
    }

    @Test fun desktopReplayRejectsIncompleteMutatingOrContradictoryTranscripts(){
        for(linux in listOf(false,true)){
            fun change(edit:(JSONObject,JSONArray)->Unit):JSONObject {
                val root=archive(linux,true)
                val result=if(linux)root else root.getJSONObject("result")
                edit(result,result.getJSONArray("steps"))
                return root
            }
            rejects { replay(change { result,_ -> result.put("completed",false) }) }
            rejects { replay(change { result,_ -> result.put(if(linux)"final_vin_checked" else "finalVinChecked",false) }) }
            rejects { replay(change { _,steps -> steps.remove(steps.length()-1) }) }
            rejects { replay(change { _,steps -> steps.remove(6) }) }
            rejects { replay(change { _,steps ->
                steps.getJSONObject(13).put(if(linux)"request_hex" else "requestHex","0802")
            }) }
            rejects { replay(change { _,steps ->
                steps.getJSONObject(10).put(if(linux)"response_hex" else "responseHex","7F0111")
            }) }
            rejects { replay(change { _,steps ->
                steps.getJSONObject(10).put("status","NOT_TESTED")
            }) }
            rejects { replay(change { _,steps ->
                steps.getJSONObject(10).put(if(linux)"duration_ms" else "durationMs",1)
            }) }
            rejects { replay(change { _,steps ->
                steps.getJSONObject(steps.length()-1).put(if(linux)"response_hex" else "responseHex",
                    "490201"+"2G1FA1RXXR0123456".map { "%02X".format(it.code) }.joinToString(""))
            }) }
        }
    }
}
