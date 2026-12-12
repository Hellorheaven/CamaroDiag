package com.camarodiag.gen5.knowledge

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import java.util.concurrent.TimeUnit

/** Firebase controls account and release entitlement, never AI reasoning.
 * No general-purpose callable or diagnostic payload is exposed to the host. */
internal class FirebaseKnowledgeReleaseAccess(private val uid: String): KnowledgeReleaseAccess {
    override fun assertAccount() {
        check(FirebaseAuth.getInstance().currentUser?.uid == uid)
    }

    private fun call(name: String, data: Map<String,Any>): Map<*,*> {
        assertAccount()
        val result = Tasks.await(FirebaseFunctions.getInstance("europe-west1")
            .getHttpsCallable(name).call(data),35,TimeUnit.SECONDS)
        assertAccount()
        return result.data as? Map<*,*> ?: error("Invalid release response")
    }

    override fun readHead(): KnowledgeRelease =
        KnowledgeReleaseVerifier.parseHead(call("getKnowledgeHead",emptyMap()))

    override fun readKey(head: KnowledgeRelease): ByteArray =
        KnowledgeReleaseKeyResponse.decode(head,call("getKnowledgeReleaseKey",
            mapOf("sequence" to head.sequence,"contentKeyId" to head.keyId)))
}
