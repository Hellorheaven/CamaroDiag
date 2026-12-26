package com.camarodiag.gen5.auth

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class FirebaseProbePolicyTest {
    private val identity=FirebaseProbeIdentity("synthetic-owner","owner@example.invalid",true)
    private val ownerLicense=mapOf("licensed" to true,"verified" to true,"source" to "owner")
    private val account=mapOf("uid" to identity.uid,"email" to identity.email,"administrator" to true,"functionalTests" to true,
        "emailVerified" to true,"disabled" to false,"license" to ownerLicense)
    private fun reply(p: FirebaseProbe)=when(p) {
        FirebaseProbe.GET_ACCOUNT -> FirebaseProbeReply(mapOf("account" to account))
        FirebaseProbe.LIST_ACCOUNTS -> FirebaseProbeReply(mapOf("accounts" to listOf(account),"nextPageToken" to null))
        FirebaseProbe.LICENSE -> FirebaseProbeReply(ownerLicense)
        FirebaseProbe.UPDATE_GUARD -> FirebaseProbeReply(errorCode="INVALID_ARGUMENT")
        FirebaseProbe.FIRST_INSTALL -> FirebaseProbeReply(mapOf("ownerEligibilityVerified" to true,
            "firstInstallFlashAuthorized" to false,"reason" to "LOCAL_USB_AND_IMAGE_CHECKS_REQUIRED"))
        FirebaseProbe.AUTH -> error("Auth is separate")
    }
    @Test fun liveRoleAndSafePayloadsAreRequired()=runBlocking {
        val calls=mutableListOf<Pair<FirebaseProbe,Map<String,Any>>>()
        val results=mutableMapOf<FirebaseProbe,FirebaseProbeResult>()
        FirebaseProbePolicy.run(identity,{true},{p,payload->calls+=p to payload;reply(p)},{0L},{results[it.probe]=it})
        assertEquals(FirebaseProbe.entries.filter{it!=FirebaseProbe.AUTH}.toSet(),results.keys)
        assertEquals(FirebaseProbeStatus.EXPECTED_DENIAL,results.getValue(FirebaseProbe.UPDATE_GUARD).status)
        assertTrue(results.filterKeys{it!=FirebaseProbe.UPDATE_GUARD}.values.all{it.status==FirebaseProbeStatus.PASS})
        assertTrue(calls.filter{it.first!=FirebaseProbe.GET_ACCOUNT && it.first!=FirebaseProbe.LIST_ACCOUNTS}.all{it.second.isEmpty()})
        assertEquals(mapOf("verifyFirestore" to true),calls.single{it.first==FirebaseProbe.LIST_ACCOUNTS}.second)
        assertTrue(calls.filter{it.first==FirebaseProbe.GET_ACCOUNT}.all{it.second==mapOf("email" to identity.email)})
        val license=calls.indexOfFirst{it.first==FirebaseProbe.LICENSE}
        assertEquals(FirebaseProbe.GET_ACCOUNT,calls[license-1].first)
        assertFalse(results.toString().contains(identity.email))
        assertFalse(results.toString().contains(identity.uid))
    }
    @Test fun individualProbesRunOnlyTheirRequiredCalls()=runBlocking {
        for (selected in FirebaseProbe.entries) {
            val calls=mutableListOf<FirebaseProbe>()
            FirebaseProbePolicy.run(identity,{true},{p,payload->
                calls+=p
                if(p==FirebaseProbe.UPDATE_GUARD) assertTrue(payload.isEmpty())
                reply(p)
            },{0L},{},setOf(selected))
            val expected=when(selected) {
                FirebaseProbe.AUTH -> emptyList()
                FirebaseProbe.LICENSE -> listOf(FirebaseProbe.GET_ACCOUNT,FirebaseProbe.LICENSE)
                else -> listOf(selected)
            }
            assertEquals(expected,calls)
        }
    }

    @Test fun accountListDistinguishesReadCoverageAndRejectsMalformedLicense() {
        fun evaluate(vararg accounts: Map<String,Any?>)=FirebaseProbePolicy.evaluate(
            FirebaseProbe.LIST_ACCOUNTS,FirebaseProbeReply(mapOf("accounts" to accounts.toList(),
                "nextPageToken" to null)),identity)
        val ordinary=account + mapOf("uid" to "synthetic-standard", "administrator" to false,
            "functionalTests" to false, "license" to mapOf("source" to "none","licensed" to false,"verified" to true))
        val ownerOnly=evaluate(account)
        assertEquals(FirebaseProbeStatus.PASS,ownerOnly.status)
        assertTrue(ownerOnly.detailEn.contains("Firestore read not demonstrated"))
        val mixed=evaluate(account,ordinary)
        assertEquals(FirebaseProbeStatus.PASS,mixed.status)
        assertTrue(mixed.detailEn.contains("1 ordinary license lookup"))
        for(bad in listOf(
            ordinary+("license" to ownerLicense),
            ordinary+("license" to mapOf("licensed" to false,"verified" to true,"source" to "purchase")),
            ordinary+("license" to mapOf("source" to "none","verified" to true)),
            ordinary+("license" to mapOf("source" to "unavailable","licensed" to null,"verified" to false))
        )) assertEquals(FirebaseProbeStatus.FAIL,evaluate(account,bad).status)
    }

    @Test fun explicitFirestoreReadDoesNotPretendOrdinaryLicenseOrWriteWasTested() {
        for (verified in listOf(true,false)) {
            val result=FirebaseProbePolicy.evaluate(FirebaseProbe.LIST_ACCOUNTS,
                FirebaseProbeReply(mapOf("accounts" to listOf(account),"nextPageToken" to null,
                    "firestoreReadVerified" to verified)),identity)
            assertEquals(if(verified) FirebaseProbeStatus.PASS else FirebaseProbeStatus.FAIL,result.status)
            if(verified) assertTrue(result.detailEn.contains("no write; ordinary license not tested"))
        }
    }

    @Test fun incompatibleServerSkipsAutomaticLicenseLookup()=runBlocking {
        val calls=mutableListOf<FirebaseProbe>()
        val results=mutableMapOf<FirebaseProbe,FirebaseProbeResult>()
        FirebaseProbePolicy.run(identity,{true},{p,_->
            calls+=p
            if(p==FirebaseProbe.GET_ACCOUNT) FirebaseProbeReply(mapOf("account" to account+("functionalTests" to false)))
            else reply(p)
        },{0L},{results[it.probe]=it})
        assertFalse(FirebaseProbe.LICENSE in calls)
        assertEquals(FirebaseProbeStatus.SKIPPED,results.getValue(FirebaseProbe.LICENSE).status)
    }
    @Test fun roleLossDuringServerChecksSkipsLicenseAndNeverSendsMutation()=runBlocking {
        var selfReads=0
        val calls=mutableListOf<FirebaseProbe>()
        val results=mutableMapOf<FirebaseProbe,FirebaseProbeResult>()
        FirebaseProbePolicy.run(identity,{true},{p,payload->
            calls+=p
            if (p==FirebaseProbe.UPDATE_GUARD) assertTrue(payload.isEmpty())
            if (p==FirebaseProbe.GET_ACCOUNT && ++selfReads==2)
                FirebaseProbeReply(errorCode="PERMISSION_DENIED") else reply(p)
        },{0L},{results[it.probe]=it})
        assertEquals(2,selfReads)
        assertFalse(FirebaseProbe.LICENSE in calls)
        assertEquals(FirebaseProbeStatus.SKIPPED,results.getValue(FirebaseProbe.LICENSE).status)
        assertEquals(FirebaseProbeStatus.FAIL,results.getValue(FirebaseProbe.GET_ACCOUNT).status)
    }
    @Test fun scopeLossStopsFurtherCalls()=runBlocking {
        var current=true
        var calls=0
        try {
            FirebaseProbePolicy.run(identity,{current},{p,_->
                calls++;current=false;reply(p)
            },{0L},{fail("Stale result")})
            fail("Expected cancellation")
        } catch (_:CancellationException) {}
        assertEquals(1,calls)
    }
    @Test fun expectedRefusalIsNotAFlashSuccessOrDeploymentProof() {
        val denied=FirebaseProbeReply(errorCode="PERMISSION_DENIED")
        assertEquals(FirebaseProbeStatus.EXPECTED_DENIAL,FirebaseProbePolicy.evaluate(
            FirebaseProbe.FIRST_INSTALL,denied,identity.copy(firstInstallEligible=false)).status)
        assertEquals(FirebaseProbeStatus.FAIL,FirebaseProbePolicy.evaluate(
            FirebaseProbe.FIRST_INSTALL,denied,identity).status)
        assertEquals(FirebaseProbeStatus.FAIL,FirebaseProbePolicy.evaluate(
            FirebaseProbe.UPDATE_GUARD,FirebaseProbeReply(data=emptyMap<String,Any>()),identity).status)
        assertEquals(FirebaseProbeStatus.FAIL,FirebaseProbePolicy.evaluate(
            FirebaseProbe.FIRST_INSTALL,FirebaseProbeReply(errorCode="NOT_FOUND"),identity).status)
        assertEquals(FirebaseProbeStatus.FAIL,FirebaseProbePolicy.evaluate(
            FirebaseProbe.LIST_ACCOUNTS,FirebaseProbeReply(mapOf("accounts" to listOf(account+("functionalTests" to false)))),identity).status)
    }
    @Test fun bothRoleAliasesWorkButOrdinaryAndExpiredAccountsDoNot() {
        val now=1000L
        for(claim in listOf("admin_accounts","owner_functional_tests")) {
            val claims=mapOf("email_verified" to true,claim to true,"auth_time" to 900L,
                "firebase" to mapOf("sign_in_provider" to "google.com"))
            assertTrue(FirebaseProbePolicy.identity(identity.uid,identity.email,claims,listOf("google.com"),1100,now)!!.firstInstallEligible)
            assertFalse(FirebaseProbePolicy.identity(identity.uid,identity.email,claims,listOf("password"),1100,now)!!.firstInstallEligible)
            assertNull(FirebaseProbePolicy.identity(identity.uid,identity.email,claims,listOf("google.com"),1000,now))
        }
        assertNull(FirebaseProbePolicy.identity(identity.uid,identity.email,mapOf("email_verified" to true,"license_active" to true),listOf("password"),1100,now))
    }
}
