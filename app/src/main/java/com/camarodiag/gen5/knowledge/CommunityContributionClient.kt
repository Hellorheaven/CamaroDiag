package com.camarodiag.gen5.knowledge

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** Typed contribution contract. Neither raw diagnostic capture nor a model
 * answer can be passed as a payload; a user confirms the technical outcome. */
internal object CommunityContributionContract {
    const val NOTICE_VERSION="community-sharing-v1"
    private val id=Regex("[a-z0-9][a-z0-9.-]{0,159}")
    private val code=Regex("[PBCU][0-3][0-9A-F]{3}")
    private val uuid=Regex("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")
    private val suspect=Regex("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b|@|https?://|(?:[0-9A-F]{2}[:-]){5}[0-9A-F]{2}|\\b(?:bearer|password|token|secret)\\s*[:=]|[\\p{Cntrl}]")
    private fun safe(s:String,max:Int,optional:Boolean=false):String {
        require(s.length<=max&&(optional||s.isNotBlank())&&!suspect.containsMatchIn(s))
        return s.trim()
    }
    fun codes(input:String):List<String>{
        require(input.length<=80)
        val rows=input.trim().takeIf{it.isNotBlank()}?.split(Regex("[\\s,;]+"))
            ?.map{it.uppercase(Locale.ROOT)}?.distinct()?.sorted().orEmpty()
        require(rows.size<=8&&rows.all{code.matches(it)})
        return rows
    }
    fun proposal(context:KnowledgeContext,requestId:String,dtcs:List<String>,referenceIds:List<String>,
        observation:String,resolution:String):JSONObject {
        require(uuid.matches(requestId))
        val year=requireNotNull(context.year)
        require(year in 1886..2100&&dtcs.size<=8&&dtcs.all{code.matches(it)}&&referenceIds.size<=8&&
            referenceIds.all{id.matches(it)&&!suspect.containsMatchIn(it)})
        val vehicle=JSONObject().put("make",safe(context.make,60)).put("model",safe(context.model,80))
            .put("year",year).put("engine",safe(context.engine,80)).put("market",safe(context.market,60))
            .put("module",safe(context.module,60,true))
        return JSONObject().put("schema","camarodiag-contribution-v2").put("requestId",requestId)
            .put("kind","repair_confirmed").put("userConfirmed",true).put("vehicle",vehicle)
            .put("dtcs",JSONArray(dtcs.distinct().sorted())).put("referenceIds",JSONArray(referenceIds.distinct().sorted()))
            .put("observation",safe(observation,600)).put("resolution",safe(resolution,1000))
    }
    fun tableReview(requestId:String,referenceBindingId:String,candidateBindingId:String):JSONObject{
        val binding=Regex("asset-ref\\.[a-f0-9]{64}")
        require(uuid.matches(requestId)&&binding.matches(referenceBindingId)&&binding.matches(candidateBindingId)&&referenceBindingId!=candidateBindingId)
        val pair=listOf(referenceBindingId,candidateBindingId).sorted()
        return JSONObject().put("schema","camarodiag-table-review-request-v1").put("requestId",requestId)
            .put("kind","table_review_request").put("userConfirmed",true)
            .put("referenceBindingId",pair[0]).put("candidateBindingId",pair[1])
    }
    fun newRequestId()=UUID.randomUUID().toString()
    fun reviewKey(id:String,revision:Long):JSONObject{
        require(uuid.matches(id)&&revision in 1..9007199254740991L)
        return JSONObject().put("proposalId",id).put("revision",revision)
    }
    fun detailKey(id:String):JSONObject{
        require(uuid.matches(id));return JSONObject().put("proposalId",id)
    }
    fun origin(value:String):URI {
        val uri=URI(value)
        require(uri.scheme=="https"&&!uri.host.isNullOrBlank()&&uri.userInfo==null&&uri.rawQuery==null&&
            uri.rawFragment==null&&uri.rawPath in listOf("","/")&&uri.port in listOf(-1,443))
        return URI("https",null,uri.host,uri.port,null,null,null)
    }
    fun admissibleReference(idValue:String)=id.matches(idValue)&&!suspect.containsMatchIn(idValue)
}
internal data class CommunityPermission(val enabled:Boolean,val revision:Long,val cancellationPending:Int)
internal data class CommunityReview(val id:String,val revision:Long,val status:String,val route:String?,val canConfirm:Boolean,val addedTableCount:Int?=null,val coverageSequence:Long?=null)
internal data class CommunityReviewPage(val rows:List<CommunityReview>,val nextOffset:Int?)
internal data class CommunityReviewDetail(val review:CommunityReview,val observation:String,val resolution:String,val dtcs:List<String>)
internal class CommunityServiceException(val code:String):IllegalStateException("Community service unavailable")

/** The sole remote address is the reviewed build-time HTTPS origin. Uses
 * existing Firebase authentication, not Firestore or a new Firebase function.
 * No automatic retries, logs, local persistence or background upload. */
internal class CommunityContributionClient(origin:String,private val uid:String) {
    private val base=CommunityContributionContract.origin(origin)
    private fun assertCurrent(){check(FirebaseAuth.getInstance().currentUser?.uid==uid)}
    private fun credential():String {
        assertCurrent()
        val user=requireNotNull(FirebaseAuth.getInstance().currentUser)
        check(user.uid==uid)
        val token=Tasks.await(user.getIdToken(false),30,TimeUnit.SECONDS).token
        assertCurrent()
        return requireNotNull(token).also{require(it.length in 1..8192&&it.matches(Regex("[A-Za-z0-9._~+/=-]+")))}
    }
    private fun request(route:String,data:JSONObject):JSONObject {
        val token=credential()
        val bytes=data.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size in 2..16*1024)
        val url=base.resolve("/v1/community/$route").toURL()
        val connection=url.openConnection() as HttpsURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.useCaches=false
            connection.connectTimeout=10000;connection.readTimeout=60000
            connection.requestMethod="POST";connection.doOutput=true
            connection.setRequestProperty("Authorization","Bearer $token")
            connection.setRequestProperty("Content-Type","application/json")
            connection.setRequestProperty("Cache-Control","no-store")
            connection.setFixedLengthStreamingMode(bytes.size)
            assertCurrent()
            connection.outputStream.use{assertCurrent();it.write(bytes)}
            val status=connection.responseCode
            require(connection.contentLengthLong<=256*1024)
            require(connection.contentType?.startsWith("application/json",ignoreCase=true)==true)
            val stream=if(status in 200..299)connection.inputStream else connection.errorStream
            val response=requireNotNull(stream).use{input->
                val output=java.io.ByteArrayOutputStream()
                val buffer=ByteArray(8192)
                try{
                    while(true){
                        assertCurrent()
                        val n=input.read(buffer);if(n<0)break
                        check(n>0&&output.size()+n<=256*1024)
                        output.write(buffer,0,n)
                    }
                    val result=output.toByteArray()
                    try{JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(result)).toString())}
                    finally{result.fill(0)}
                }finally{buffer.fill(0)}
            }
            assertCurrent()
            if(status !in 200..299){
                val code=response.optString("error")
                val safe=setOf("not_authorized","participation_disabled","participation_not_admitted","invalid_or_private_text","rate_limit","idempotency_conflict","stale_private_record","stale_review","independent_review_required","not_found","table_review_unavailable","missing_table_reference","invalid_table_review")
                throw CommunityServiceException(if(code in safe)code else "service_unavailable")
            }
            require(response.keys().asSequence().toSet()==setOf("result"))
            return response.getJSONObject("result")
        }finally{bytes.fill(0);connection.disconnect()}
    }
    private fun permission(obj:JSONObject):CommunityPermission {
        require(obj.getString("noticeVersion")==CommunityContributionContract.NOTICE_VERSION)
        return CommunityPermission(obj.getBoolean("enabled"),obj.getLong("revision").also{require(it>=0)},
            obj.getInt("cancellationPending").also{require(it in 0..10000)})
    }
    private fun review(obj:JSONObject):CommunityReview {
        val id=obj.getString("id");val revision=obj.getLong("revision")
        CommunityContributionContract.reviewKey(id,revision)
        val status=obj.getString("status")
        require(status in setOf("pending_validation","auto_accepted","approval_required","publication_review","rejected","withdrawal_pending","withdrawn","published","documentary_resolved"))
        val decision=obj.optJSONObject("decision")
        val route=decision?.optString("reviewRoute")?.takeIf{it.isNotBlank()&&it!="null"}
        val resolved=status=="documentary_resolved"
        val count=if(resolved)requireNotNull(decision).getInt("addedTableCount").also{require(it in 1..128)}else null
        val sequence=if(resolved)requireNotNull(decision).getLong("sequence").also{require(it in 1..9007199254740991L)}else null
        if(resolved){val d=requireNotNull(decision);require(d.getString("decision")=="documentary_resolved"&&
            d.getString("evidenceStatus")=="documentary_coverage"&&d.getBoolean("executionAuthorized")==false&&
            d.getBoolean("userApprovalCanResolve")==false)}
        return CommunityReview(id,revision,status,route,status=="approval_required"&&route=="technical"&&
            decision?.optBoolean("userApprovalCanResolve",false)==true,count,sequence)
    }
    fun participation()=permission(request("participation",JSONObject()))
    fun setParticipation(enabled:Boolean)=permission(request("participation/change",JSONObject()
        .put("choice",if(enabled)"enable" else "disable").put("noticeVersion",CommunityContributionContract.NOTICE_VERSION)))
    fun submit(context:KnowledgeContext,requestId:String,dtcs:List<String>,references:List<String>,observation:String,resolution:String)=
        review(request("submit",CommunityContributionContract.proposal(context,requestId,dtcs,references,observation,resolution)))
    fun requestTableReview(requestId:String,referenceBindingId:String,candidateBindingId:String)=
        review(request("submit",CommunityContributionContract.tableReview(requestId,referenceBindingId,candidateBindingId)))
    fun reviews(offset:Int=0):CommunityReviewPage {
        require(offset in 0..10000)
        val obj=request("reviews",JSONObject().put("offset",offset).put("limit",50))
        val rows=obj.getJSONArray("items");require(rows.length()<=50)
        val next=if(obj.isNull("nextOffset"))null else obj.getInt("nextOffset").also{require(it>offset&&it<=10000)}
        return CommunityReviewPage((0 until rows.length()).map{review(rows.getJSONObject(it))},next)
    }
    fun detail(id:String):CommunityReviewDetail {
        val obj=request("review/detail",CommunityContributionContract.detailKey(id))
        val r=review(obj);require(r.id==id)
        val technical=obj.getJSONObject("technical")
        val codes=technical.getJSONArray("dtcs");require(codes.length()<=8)
        return CommunityReviewDetail(r,technical.getString("observation").take(600),
            technical.getString("resolution").take(1000),(0 until codes.length()).map{codes.getString(it)})
    }
    fun confirm(id:String,revision:Long)=review(request("confirm",CommunityContributionContract.reviewKey(id,revision)))
    fun withdraw(id:String,revision:Long)=review(request("withdraw",CommunityContributionContract.reviewKey(id,revision)))
}
