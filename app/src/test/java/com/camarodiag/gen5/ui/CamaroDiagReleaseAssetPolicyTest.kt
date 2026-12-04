package com.camarodiag.gen5.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CamaroDiagReleaseAssetPolicyTest {
    private val base = "https://github.com/Hellorheaven/CamaroDiag/releases/download/v1.2.3/"

    @Test fun onlyPublicReleaseAssetIsAccepted() {
        val release = "CamaroDiag-release.apk"
        val debug = "CamaroDiag-debug.apk"
        assertTrue(CamaroDiagReleaseAssetPolicy.accepts(base + release, release, "v1.2.3"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(base + debug, debug, "v1.2.3"))
    }

    @Test fun replacementMustBeNewerNonDebuggableAndHaveIdenticalSigners() {
        val policy = CamaroDiagReleaseAssetPolicy
        val pkg = "com.camarodiag.gen5"
        val cert = setOf("cert")
        fun accepts(name: String = pkg, installed: String = pkg, debug: Boolean = false,
                    code: Long = 65, expected: Long = 65, current: Long = 64,
                    signer: Set<String> = cert, previous: Set<String> = cert) =
            policy.acceptsReplacement(name, installed, debug, code, expected, current, signer, previous)
        assertTrue(accepts())
        assertFalse(accepts(name = "$pkg.debug"))
        assertFalse(accepts(installed = "$pkg.debug"))
        assertFalse(accepts(debug = true))
        assertFalse(accepts(code = 64))
        assertFalse(accepts(code = 66))
        assertFalse(accepts(current = 65))
        assertFalse(accepts(current = 66))
        assertFalse(accepts(signer = setOf("other")))
        assertFalse(accepts(signer = emptySet(), previous = emptySet()))
    }

    @Test fun minorVersionRolloverAcceptsOnlyMonotonicSigned210Replacement() {
        val policy=CamaroDiagReleaseAssetPolicy
        val pkg="com.camarodiag.gen5"
        val cert=setOf("same-published-cert")
        val name="CamaroDiag-release.apk"
        val url="https://github.com/Hellorheaven/CamaroDiag/releases/download/v2.1.0/$name"
        assertTrue(policy.accepts(url,name,"v2.1.0"))
        assertFalse(policy.accepts(url,name,"v2.0.49"))
        assertTrue(policy.acceptsReplacement(pkg,pkg,false,67,67,66,cert,cert))
        assertFalse(policy.acceptsReplacement(pkg,pkg,false,66,67,66,cert,cert))
        assertFalse(policy.acceptsReplacement(pkg,pkg,false,67,67,67,cert,cert))
        assertFalse(policy.acceptsReplacement(pkg,pkg,true,67,67,66,cert,cert))
        assertFalse(policy.acceptsReplacement(pkg,pkg,false,67,67,66,setOf("other"),cert))
    }

    @Test fun officialReleaseTagMustMatchTheApkAssetTag() {
        val name = "CamaroDiag-release.apk"
        assertTrue(CamaroDiagReleaseAssetPolicy.accepts(base + name, name, "v1.2.3"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(base + name, name, "v1.2.4"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(base + name, name, "../v1.2.3"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(base + name, name, ""))
    }

    @Test fun stagedApkCopyRequiresProgressAndHonorsConfiguredSizeLimit() {
        val source = byteArrayOf(1, 2, 3, 4)
        val copied = java.io.ByteArrayOutputStream()
        assertTrue(CamaroDiagReleaseAssetPolicy.copyBounded(
            source.inputStream(), copied, maxBytes = 4) == 4L)
        assertTrue(copied.toByteArray().contentEquals(source))
        val limited = java.io.ByteArrayOutputStream()
        assertTrue(runCatching {
            CamaroDiagReleaseAssetPolicy.copyBounded(source.inputStream(), limited, maxBytes = 3)
        }.isFailure)
        assertTrue(limited.size() == 0)
        assertTrue(runCatching {
            CamaroDiagReleaseAssetPolicy.copyBounded(byteArrayOf().inputStream(),
                java.io.ByteArrayOutputStream(), maxBytes = 8)
        }.isFailure)
    }
    @Test fun onlyOfficialRepositoryExactNameAndPlainTagAreAccepted() {
        val name = "CamaroDiag-release.apk"
        for (url in listOf(
            "https://github.com/attacker/CamaroDiag/releases/download/v1.2.3/$name",
            "https://github.com/Hellorheaven/CamaroDiagOther/releases/download/v1.2.3/$name",
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/../$name",
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/v1.2.3/other.apk",
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/v1.2.3/$name?redirect=x",
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/v1.2.3/$name#x",
            "https://github.com/Hellorheaven/CamaroDiag/releases/download/v1.2.3/$name/extra",
            "http://github.com/Hellorheaven/CamaroDiag/releases/download/v1.2.3/$name",
            "https://github.com.evil.example/Hellorheaven/CamaroDiag/releases/download/v1.2.3/$name"
        )) assertFalse(url, CamaroDiagReleaseAssetPolicy.accepts(url, name, "v1.2.3"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(null, name, "v1.2.3"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(base + name, "unknown.apk", "v1.2.3"))
        assertFalse(CamaroDiagReleaseAssetPolicy.accepts(base + name, "CamaroDiag-debug.apk", "v1.2.3"))
    }
}
