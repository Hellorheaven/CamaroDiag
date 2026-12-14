package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject

/** Existing account session only. Knowledge metadata and keys never transit
 * Firebase Functions, Firestore, Firebase Storage or Firebase secrets. */
internal class IndependentKnowledgeReleaseAccess(private val uid:String,
    private val origin:String=BuildConfig.COMMUNITY_ORIGIN):KnowledgeReleaseAccess {
    private val transport by lazy { KnowledgeServiceTransport(origin,uid) }
    override fun assertAccount() {
        check(FirebaseAuth.getInstance().currentUser?.uid==uid)
    }
    private fun call(path:String,data:JSONObject):Map<String,Any> {
        assertAccount()
        check(origin.isNotBlank()) { "Independent Knowledge service not configured" }
        val response=transport.request(path,data)
        assertAccount()
        return response.keys().asSequence().associateWith { response.get(it) }
    }
    override fun readHead():KnowledgeRelease =
        KnowledgeReleaseVerifier.parseHead(call("/v1/knowledge/head",JSONObject()))
    override fun readKey(head:KnowledgeRelease):ByteArray =
        KnowledgeReleaseKeyResponse.decode(head,call("/v1/knowledge/key",
            JSONObject().put("sequence",head.sequence).put("contentKeyId",head.keyId)))
}
