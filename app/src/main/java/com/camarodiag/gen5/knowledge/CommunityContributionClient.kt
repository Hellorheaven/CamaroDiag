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
/** Same fail-closed projection as the native desktop community clients.
 * Only a technical review may be presented for user confirmation. */
internal object CommunityResponseContract {
    private const val MAX_REVISION=9007199254740991L
    private val statuses=setOf("pending_validation","auto_accepted","approval_required","publication_review","rejected","withdrawal_pending","withdrawn","published","documentary_resolved")
    private val routes=setOf("technical","documentary_table_review","independent_assessment","privacy_remediation","rights_review")
    private fun JSONObject.text(key:String)=get(key) as? String?:error("Invalid response text")
    private fun JSONObject.flag(key:String)=get(key) as? Boolean?:error("Invalid response flag")
    private fun JSONObject.integer(key:String,min:Long,max:Long=MAX_REVISION):Long {
        val n=get(key);require(n is Int||n is Long)
        return (n as Number).toLong().also{require(it in min..max)}
    }
    fun permission(obj:JSONObject):CommunityPermission {
        require(obj.text("noticeVersion")==CommunityContributionContract.NOTICE_VERSION)
        val enabled=obj.flag("enabled")
        val revision=obj.integer("revision",0)
        require(!enabled||revision>0)
        return CommunityPermission(enabled,revision,obj.integer("cancellationPending",0,10000).toInt())
    }
    fun review(obj:JSONObject):CommunityReview {
        val id=obj.text("id");val revision=obj.integer("revision",1)
        CommunityContributionContract.reviewKey(id,revision)
        val status=obj.text("status");require(status in statuses)
        val decision=if(obj.isNull("decision"))null else obj.getJSONObject("decision")
        val route=decision?.let{if(it.isNull("reviewRoute"))null else it.text("reviewRoute")}
        require(route==null||route in routes)
        if(decision!=null)require(!decision.flag("executionAuthorized"))
        val canConfirm=status=="approval_required"&&route=="technical"
        if(status=="approval_required"){
            require(decision!=null&&route!=null&&decision.text("decision")=="approval_required"&&
                decision.flag("userApprovalCanResolve")==canConfirm)
        }
        val resolved=status=="documentary_resolved"
        val count=if(resolved)requireNotNull(decision).integer("addedTableCount",1,128).toInt()else null
        val sequence=if(resolved)requireNotNull(decision).integer("sequence",1)else null
        if(resolved){val d=requireNotNull(decision);require(d.text("decision")=="documentary_resolved"&&
            d.text("evidenceStatus")=="documentary_coverage"&&route==null&&!d.flag("userApprovalCanResolve"))}
        return CommunityReview(id,revision,status,route,canConfirm,count,sequence)
    }
    fun page(obj:JSONObject,offset:Int,limit:Int):CommunityReviewPage {
        require(offset in 0..10000&&limit in 1..100&&obj.has("nextOffset"))
        val array=obj.getJSONArray("items");require(array.length()<=limit)
        val rows=(0 until array.length()).map{review(array.getJSONObject(it))}
        require(rows.map{it.id}.distinct().size==rows.size)
        val next=if(obj.isNull("nextOffset"))null else obj.integer("nextOffset",1,10000).toInt()
        require(next==null||rows.size==limit&&next==offset+rows.size)
        return CommunityReviewPage(rows,next)
    }
    fun technicalDetail(obj:JSONObject,expectedId:String):CommunityReviewDetail {
        val r=review(obj);require(r.id==expectedId&&r.canConfirm)
        val t=obj.getJSONObject("technical")
        require(t.keys().asSequence().toSet()==setOf("kind","vehicle","dtcs","referenceIds","observation","resolution"))
        require(t.text("kind") in setOf("diagnostic_observation","documentary_correction","usability_improvement","repair_confirmed","technical_improvement"))
        val v=t.getJSONObject("vehicle")
        require(v.keys().asSequence().toSet()==setOf("make","model","year","engine","market","module"))
        val context=KnowledgeContext(v.text("make"),v.text("model"),v.integer("year",1886,2100).toInt(),v.text("engine"),v.text("market"),v.text("module"))
        fun strings(key:String):List<String>{
            val values=t.getJSONArray(key);require(values.length()<=8)
            return (0 until values.length()).map{values.get(it) as? String?:error("Invalid response list")}
                .also{require(it==it.distinct().sorted())}
        }
        val codes=strings("dtcs");val refs=strings("referenceIds")
        val observation=t.text("observation");val resolution=t.text("resolution")
        // Validate the original text, not a truncated or rewritten copy.
        CommunityContributionContract.proposal(context,r.id,codes,refs,observation,resolution)
        return CommunityReviewDetail(r,observation,resolution,codes)
    }
    fun mutation(obj:JSONObject,id:String,revision:Long,confirm:Boolean):CommunityReview {
        val r=review(obj)
        require(r.id==id&&r.revision>=revision)
        if(confirm)require(r.revision>revision&&r.status=="pending_validation")
        else require(r.status in setOf("withdrawal_pending","withdrawn","published","documentary_resolved"))
        return r
    }
}
internal class CommunityServiceException(val code:String):IllegalStateException("Community service unavailable")

/** The sole remote address is the reviewed build-time HTTPS origin. Uses
 * existing Firebase authentication, not Firestore or a new Firebase function.
 * No automatic retries, logs, local persistence or background upload. */
internal class KnowledgeServiceTransport(origin:String,private val uid:String) {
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
    fun request(path:String,data:JSONObject):JSONObject {
        require(path in setOf("/v1/knowledge/head","/v1/knowledge/key",
            "/v1/community/participation","/v1/community/participation/change","/v1/community/submit",
            "/v1/community/reviews","/v1/community/review/detail","/v1/community/confirm","/v1/community/withdraw"))
        val token=credential()
        val bytes=data.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size in 2..16*1024)
        val url=base.resolve(path).toURL()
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
            require(connection.contentType?.substringBefore(';')?.trim()?.equals("application/json",ignoreCase=true)==true)
            val stream=if(status in 200..299)connection.inputStream else connection.errorStream
            val response=requireNotNull(stream).use{input->
                val result=KnowledgeAssetDownload.readBounded(input,256*1024,::assertCurrent)
                try{
                    require(connection.contentLengthLong==-1L||connection.contentLengthLong==result.size.toLong())
                    val parser=org.json.JSONTokener(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(result)).toString())
                    val parsed=parser.nextValue() as? JSONObject?:error("Invalid response")
                    require(parser.nextClean()=='\u0000')
                    parsed
                }finally{result.fill(0)}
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
}

/** Community and release distribution use the same reviewed independent host. */
internal class CommunityContributionClient(origin:String,uid:String) {
    private val transport=KnowledgeServiceTransport(origin,uid)
    private fun request(route:String,data:JSONObject)=transport.request("/v1/community/$route",data)
    private fun permission(obj:JSONObject)=CommunityResponseContract.permission(obj)
    private fun review(obj:JSONObject)=CommunityResponseContract.review(obj)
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
        return CommunityResponseContract.page(obj,offset,50)
    }
    fun detail(id:String):CommunityReviewDetail {
        val obj=request("review/detail",CommunityContributionContract.detailKey(id))
        return CommunityResponseContract.technicalDetail(obj,id)
    }
    fun confirm(id:String,revision:Long)=CommunityResponseContract.mutation(
        request("confirm",CommunityContributionContract.reviewKey(id,revision)),id,revision,true)
    fun withdraw(id:String,revision:Long)=CommunityResponseContract.mutation(
        request("withdraw",CommunityContributionContract.reviewKey(id,revision)),id,revision,false)
}
