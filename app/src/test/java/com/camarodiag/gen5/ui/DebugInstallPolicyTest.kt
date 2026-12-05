package com.camarodiag.gen5.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugInstallPolicyTest {
    private val debug = "com.camarodiag.gen5.debug"
    private val cert = setOf("official-certificate")

    @Test fun onlyExpiredPrivateDebugTemporaryFilesAreCleanupCandidates() {
        val retention = 86400000L
        val now = retention * 3
        assertTrue(DebugInstallPolicy.isStaleTemporary("debug-123.apk", now-retention, now, retention))
        assertTrue(DebugInstallPolicy.isStaleTemporary("debug-123.zip", now-retention, now, retention))
        assertFalse(DebugInstallPolicy.isStaleTemporary("debug-123.apk", now-retention+1, now, retention))
        assertFalse(DebugInstallPolicy.isStaleTemporary("debug-123.apk", now+1, now, retention))
        assertFalse(DebugInstallPolicy.isStaleTemporary("debug-123.apk", 0, now, retention))
        assertFalse(DebugInstallPolicy.isStaleTemporary("CamaroDiag-release.apk", 1, now, retention))
        assertFalse(DebugInstallPolicy.isStaleTemporary("debug-user.apk", 1, now, retention))
        assertFalse(DebugInstallPolicy.isStaleTemporary("../debug-123.apk", 1, now, retention))
    }

    @Test fun firstInstallationRequiresTheDebugPackageAndSigner() {
        assertTrue(DebugInstallPolicy.accepts(debug, true, 65, cert, null, emptySet()))
        assertFalse(DebugInstallPolicy.accepts("com.camarodiag.gen5", true, 65, cert, null, emptySet()))
        assertFalse(DebugInstallPolicy.accepts(debug, false, 65, cert, null, emptySet()))
        assertFalse(DebugInstallPolicy.accepts(debug, true, 65, emptySet(), null, emptySet()))
        assertFalse(DebugInstallPolicy.accepts(debug, true, 0, cert, null, emptySet()))
    }

    @Test fun updateRequiresIdenticalSignerAndNoDowngrade() {
        assertTrue(DebugInstallPolicy.accepts(debug, true, 65, cert, 64, cert))
        assertTrue(DebugInstallPolicy.accepts(debug, true, 65, cert, 65, cert))
        assertFalse(DebugInstallPolicy.accepts(debug, true, 64, cert, 65, cert))
        assertFalse(DebugInstallPolicy.accepts(debug, true, 65, setOf("other"), 64, cert))
        assertFalse(DebugInstallPolicy.accepts(debug, true, 65, cert, 64, emptySet()))
        assertFalse(DebugInstallPolicy.accepts(debug, true, 65, cert + "extra", 64, cert))
    }
}
