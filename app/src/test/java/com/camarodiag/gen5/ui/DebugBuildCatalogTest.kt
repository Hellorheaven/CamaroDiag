package com.camarodiag.gen5.ui

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DebugBuildCatalogTest {
    private val now = Instant.parse("2026-11-21T12:00:00Z")
    private val currentPr = DebugBuildPullRequest(95, "chore/unified-ci")
    private val sha = "a".repeat(40)
    private val otherSha = "b".repeat(40)

    private fun artifact(
        platform: DebugBuildPlatform,
        shaInName: String = sha,
        runSha: String = sha,
        branch: String = "chore/unified-ci",
        expired: Boolean = false,
        expiresAt: String = "2026-12-21T12:00:00Z",
        createdAt: String = "2026-11-21T10:00:00Z",
        id: Long = 42L
    ): DebugBuildArtifact {
        val prefix = if (platform == DebugBuildPlatform.ANDROID)
            "CamaroDiag-debug-pr-95-" else "CamaroDiag-J2534-Bridge-debug-pr-95-"
        return DebugBuildArtifact(
            id, prefix + shaInName, 123L, branch, runSha, createdAt,
            expiresAt, expired, 42_000L
        )
    }

    @Test fun newestValidAndroidAndWindowsArtifactsAreFoundSeparately() {
        val old = artifact(DebugBuildPlatform.ANDROID, id = 2L,
            createdAt = "2026-11-21T09:00:00Z")
        val newer = artifact(DebugBuildPlatform.ANDROID, id = 5L,
            createdAt = "2026-11-21T11:00:00Z")
        val windows = artifact(DebugBuildPlatform.WINDOWS)
        assertEquals(5L, DebugBuildCatalog.choose(listOf(old, windows, newer),
            DebugBuildPlatform.ANDROID, currentPr, now)?.id)
        assertEquals(windows, DebugBuildCatalog.choose(listOf(old, windows, newer),
            DebugBuildPlatform.WINDOWS, currentPr, now))
    }

    @Test fun expiredWrongBranchAndWrongShaNeverAppear() {
        val items = listOf(
            artifact(DebugBuildPlatform.ANDROID, expired = true),
            artifact(DebugBuildPlatform.ANDROID, expiresAt = "2026-11-20T12:00:00Z"),
            artifact(DebugBuildPlatform.ANDROID, branch = "main"),
            artifact(DebugBuildPlatform.ANDROID, shaInName = otherSha),
            artifact(DebugBuildPlatform.ANDROID, id = 0),
            artifact(DebugBuildPlatform.ANDROID).copy(sizeBytes = 0),
            artifact(DebugBuildPlatform.WINDOWS)
        )
        assertNull(DebugBuildCatalog.choose(items, DebugBuildPlatform.ANDROID, currentPr, now))
    }

    @Test fun artifactsFromPreviousPullRequestsAreNeverSelected() {
        val older = artifact(DebugBuildPlatform.ANDROID)
            .copy(name = "CamaroDiag-debug-pr-70-$sha")
        assertNull(DebugBuildCatalog.choose(listOf(older),
            DebugBuildPlatform.ANDROID, currentPr, now))
        assertNull(DebugBuildCatalog.choose(listOf(artifact(DebugBuildPlatform.ANDROID)),
            DebugBuildPlatform.ANDROID, DebugBuildPullRequest(96, "chore/unified-ci"), now))
    }

    @Test fun creationDatesMustBeValidAndNewestUsesInstantThenId() {
        val invalid = artifact(DebugBuildPlatform.ANDROID, createdAt = "not-a-date")
        val future = artifact(DebugBuildPlatform.ANDROID, createdAt = "2026-11-22T00:00:00Z")
        val a = artifact(DebugBuildPlatform.ANDROID, id = 12, createdAt = "2026-11-21T10:30:00+01:00")
        val b = artifact(DebugBuildPlatform.ANDROID, id = 15, createdAt = "2026-11-21T09:30:00Z")
        val windows = artifact(DebugBuildPlatform.ANDROID, id = 99).copy(
            name = "CamaroDiag-J2534-Bridge-debug-x64-pr-95-$sha")
        val linux = artifact(DebugBuildPlatform.ANDROID, id = 100).copy(
            name = "CamaroDiag-Linux-desktop-debug-arm64-debian13-pr-95-$sha")
        assertEquals(b, DebugBuildCatalog.choose(listOf(invalid, future, a, b, windows, linux),
            DebugBuildPlatform.ANDROID, currentPr, now))
        assertNull(DebugBuildCatalog.choose(listOf(invalid, future, windows, linux),
            DebugBuildPlatform.ANDROID, currentPr, now))
    }

    @Test fun historyIncludesOlderCompatibleBuildsAndDeduplicatesAcrossPages() {
        val old = artifact(DebugBuildPlatform.ANDROID, id = 1, createdAt = "2026-11-20T10:00:00Z")
        val newest = artifact(DebugBuildPlatform.ANDROID, id = 3, createdAt = "2026-11-21T11:00:00Z")
        val invalid = artifact(DebugBuildPlatform.ANDROID, id = 4, expired = true)
        val windows = artifact(DebugBuildPlatform.WINDOWS, id = 5)
        assertEquals(listOf(newest, old), DebugBuildCatalog.compatibleHistory(
            listOf(old, invalid, newest, windows, old, newest),
            DebugBuildPlatform.ANDROID, currentPr, now))
    }

    @Test fun historyIsBoundedAndNewestSelectionRemainsConsistent() {
        val items = (1L..45L).map { artifact(DebugBuildPlatform.ANDROID, id = it) }
        val history = DebugBuildCatalog.compatibleHistory(items, DebugBuildPlatform.ANDROID, currentPr, now)
        assertEquals(30, history.size)
        assertEquals((45L downTo 16L).toList(), history.map { it.id })
        assertEquals(history.first(), DebugBuildCatalog.choose(items,
            DebugBuildPlatform.ANDROID, currentPr, now))
    }

    @Test fun partialScanIsNotAnAuthoritativeEmptyCatalogue() {
        val partial = DebugBuildListing(scanned = 1000, scanComplete = false)
        assertEquals(false, partial.scanComplete)
        assertEquals(emptyList<DebugBuildArtifact>(), partial.androidHistory)
        assertEquals(true, DebugBuildListing().scanComplete)
    }

    @Test fun generatedLinksStayOnPinnedGithubRepoAndNumericIds() {
        val result = artifact(DebugBuildPlatform.ANDROID, id = 345L)
        assertEquals(
            "https://github.com/Hellorheaven/CamaroDiag/actions/runs/123/artifacts/345",
            result.downloadPage()
        )
    }
}
