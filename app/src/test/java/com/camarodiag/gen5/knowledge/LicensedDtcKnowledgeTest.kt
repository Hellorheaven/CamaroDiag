package com.camarodiag.gen5.knowledge

import com.camarodiag.gen5.auth.AccountAccessSnapshot
import com.camarodiag.gen5.auth.AccountSimulationProfile
import com.camarodiag.gen5.auth.LicenseLevel
import org.junit.Assert.*
import org.junit.Test

class LicensedDtcKnowledgeTest {
    private fun access(level: LicenseLevel, confirmed: Boolean? = true,
        profile: AccountSimulationProfile = AccountSimulationProfile.REAL) =
        AccountAccessSnapshot.fromGate("account", level, profile, confirmed)

    @Test fun requiresCurrentConfirmedRealLicense() {
        assertTrue(LicensedDtcKnowledgePolicy.permits(access(LicenseLevel.PREMIUM), "account"))
        assertTrue(LicensedDtcKnowledgePolicy.permits(access(LicenseLevel.OWNER), "account"))
        assertFalse(LicensedDtcKnowledgePolicy.permits(access(LicenseLevel.FREE), "account"))
        assertFalse(LicensedDtcKnowledgePolicy.permits(access(LicenseLevel.PREMIUM, null), "account"))
        assertFalse(LicensedDtcKnowledgePolicy.permits(access(LicenseLevel.PREMIUM, false), "account"))
        assertFalse(LicensedDtcKnowledgePolicy.permits(access(LicenseLevel.PREMIUM), "other"))
        assertFalse(LicensedDtcKnowledgePolicy.permits(
            access(LicenseLevel.OWNER, true, AccountSimulationProfile.LICENSED), "account"))
    }

    @Test fun projectionExcludesOtherDocumentsAndIncompleteRecords() {
        val source = KnowledgeSource("camarodiag-dtc-catalog-v1", "CamaroDiag", "Catalog",
            "https://example.com/catalog")
        val text = KnowledgeText("Texte", "Text")
        val detail = KnowledgeDtcDetail(listOf("Cause"), listOf("Cause"), text, null)
        val row = KnowledgeEntry("dtc-detail.v1.lfx.2012.p0010.explanation", "dtc:P0010",
            emptyMap(), listOf("P0010"), text, text, listOf(KnowledgeReference(source, "P0010")),
            recordVerification = "bundled_catalog",
            documentedChecks = KnowledgeDocumentedChecks(listOf("Contrôle"), listOf("Check")),
            dtcDetail = detail)
        val input = KnowledgeCorpus(1, listOf(row, row.copy(id = "private.note"),
            row.copy(id = "dtc-detail.v1.lfx.2012.p0011.explanation", dtcDetail = null),
            row.copy(id = "dtc-detail.v1.lfx.2012.p0012.explanation", recordVerification = null)))
        assertEquals(listOf(row), LicensedDtcKnowledgePolicy.project(input)?.entries)
        assertNull(LicensedDtcKnowledgePolicy.project(KnowledgeCorpus(1, emptyList())))
    }
}
