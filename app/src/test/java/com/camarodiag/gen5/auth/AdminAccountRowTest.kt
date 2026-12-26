package com.camarodiag.gen5.auth

import org.junit.Assert.*
import org.junit.Test

class AdminAccountRowTest {
    private val valid = mapOf<String, Any?>(
        "uid" to "account", "email" to "account@example.test",
        "administrator" to false, "functionalTests" to false,
        "disabled" to false, "emailVerified" to true,
        "providers" to listOf("password"), "license" to mapOf("licensed" to true)
    )

    @Test fun adminPaginationRejectsMalformedPagesAndCursorCycles(){
        fun page(rows:List<Any?>,cursor:Any?)=mapOf("accounts" to rows,"nextPageToken" to cursor)
        val accepted=requireNotNull(parseAdminAccountPage(page(listOf(valid),"page-2"),emptySet()))
        assertEquals("page-2",accepted.nextPageToken)
        assertEquals("account",accepted.rows.single().uid)
        assertNull(parseAdminAccountPage(page(listOf(valid),"page-2"),setOf("page-2")))
        for(raw in listOf(page(listOf(valid),123),page(listOf(valid)," "),page(emptyList(),"page-3"),
            page(listOf(valid,valid),null),page(List(26){valid+("uid" to "account-$it")},null),
            mapOf("accounts" to listOf(valid)))){
            assertNull(parseAdminAccountPage(raw,emptySet()))
        }
        assertTrue(requireNotNull(parseAdminAccountPage(page(emptyList(),null),emptySet())).rows.isEmpty())
    }

    @Test fun adminTableNeverTreatsMissingRoleFlagsAsOrdinaryAccount() {
        for (field in listOf("administrator", "functionalTests", "disabled", "emailVerified")) {
            assertNull(parseAdminAccount(valid - field))
            assertNull(parseAdminAccount(valid + (field to "false")))
        }
        assertNull(parseAdminAccount(valid + ("uid" to "")))
    }

    @Test fun adminTablePreservesOwnerRoleAndUnknownLicenseSeparately() {
        val row = requireNotNull(parseAdminAccount(valid +
            ("functionalTests" to true) + ("license" to mapOf("licensed" to null))))
        assertTrue(row.owner)
        assertTrue(row.admin)
        val legacyAdmin = requireNotNull(parseAdminAccount(valid + ("administrator" to true)))
        assertTrue(legacyAdmin.owner)
        assertTrue(legacyAdmin.admin)
        assertNull(row.licensed)
        assertTrue(row.passwordLinked)
        assertEquals(true, parseAdminAccount(valid)?.licensed)
        assertEquals(false, parseAdminAccount(valid + ("license" to mapOf("licensed" to false)))?.licensed)
    }
}
