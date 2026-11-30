package com.camarodiag.gen5.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** GitHub Actions metadata for the current open PR. ZIP downloads use the GitHub browser session. */
internal enum class DebugBuildPlatform { ANDROID, WINDOWS }

internal data class DebugBuildPullRequest(val number: Int, val branch: String)

internal data class DebugBuildArtifact(
    val id: Long,
    val name: String,
    val runId: Long,
    val headBranch: String,
    val headSha: String,
    val createdAt: String,
    val expiresAt: String,
    val expired: Boolean,
    val sizeBytes: Long,
    val digest: String? = null
) {
    val archiveSha256: String? get() = digest?.takeIf {
        it.matches(Regex("sha256:[0-9a-f]{64}"))
    }?.removePrefix("sha256:")
    fun downloadPage(): String =
        "https://github.com/Hellorheaven/CamaroDiag/actions/runs/" +
            runId + "/artifacts/" + id
}

internal data class DebugBuildListing(
    val android: DebugBuildArtifact? = null,
    val windows: DebugBuildArtifact? = null,
    val scanned: Int = 0,
    val androidHistory: List<DebugBuildArtifact> = emptyList(),
    val scanComplete: Boolean = true
)

internal object DebugBuildCatalog {
    private const val REPO_API = "https://api.github.com/repos/Hellorheaven/CamaroDiag"
    private const val API = "$REPO_API/actions/artifacts"
    private const val MAX_METADATA_BYTES = 4 * 1024 * 1024L
    internal const val MAX_PAGES = 10
    internal const val PAGE_SIZE = 100
    private const val MAX_DISPLAYED_BUILDS = 30

    private fun readMetadata(connection: HttpURLConnection): String {
        check(connection.contentLengthLong <= MAX_METADATA_BYTES) { "GitHub metadata exceeds limit" }
        return java.io.ByteArrayOutputStream().use { output ->
            connection.inputStream.use { input ->
                CamaroDiagReleaseAssetPolicy.copyBounded(input, output, MAX_METADATA_BYTES)
            }
            output.toString(Charsets.UTF_8.name())
        }
    }

    private fun openPullRequest(): DebugBuildPullRequest? {
        val connection = URL("$REPO_API/pulls?state=open&per_page=100")
            .openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 12_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "CamaroDiag-Debug-Builds")
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "GitHub pull requests HTTP " + connection.responseCode
            }
            val pulls = JSONArray(readMetadata(connection))
            check(pulls.length() < 100) { "Active pull request catalogue incomplete" }
            var active: DebugBuildPullRequest? = null
            for (index in 0 until pulls.length()) {
                val item = pulls.optJSONObject(index) ?: continue
                if (item.optJSONObject("base")?.optString("ref") != "main" ||
                    item.optJSONObject("head")?.optJSONObject("repo")?.optString("full_name") !=
                        "Hellorheaven/CamaroDiag"
                ) continue
                val number = item.optInt("number")
                val branch = item.optJSONObject("head")?.optString("ref").orEmpty()
                if (number <= 0 || branch.isBlank()) continue
                check(active == null) { "Multiple active CamaroDiag PRs" }
                active = DebugBuildPullRequest(number, branch)
            }
            return active
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Do not mix PRs or branches and never offer expired artifacts. The capture
     * SHA in the artifact name must match GitHub's workflow_run.head_sha.
     */
    fun choose(
        candidates: List<DebugBuildArtifact>,
        platform: DebugBuildPlatform,
        pr: DebugBuildPullRequest,
        now: Instant = Instant.now()
    ): DebugBuildArtifact? = compatibleHistory(candidates, platform, pr, now).firstOrNull()

    /** Sort by actual UTC instant, de-duplicate artifact IDs, and keep a bounded history. */
    fun compatibleHistory(
        candidates: List<DebugBuildArtifact>,
        platform: DebugBuildPlatform,
        pr: DebugBuildPullRequest,
        now: Instant = Instant.now()
    ): List<DebugBuildArtifact> {
        val prefix = when (platform) {
            DebugBuildPlatform.ANDROID -> "CamaroDiag-debug"
            DebugBuildPlatform.WINDOWS -> "CamaroDiag-J2534-Bridge-debug"
        }
        val namePattern = Regex("^$prefix-pr-${pr.number}-([a-f0-9]{40})$")
        return candidates.asSequence().mapNotNull { item ->
            val match = namePattern.matchEntire(item.name)
            if (item.id <= 0 || item.runId <= 0 || item.sizeBytes <= 0 || item.expired ||
                item.headBranch != pr.branch || match == null || match.groupValues[1] != item.headSha
            ) return@mapNotNull null
            val created = runCatching { Instant.parse(item.createdAt) }.getOrNull() ?: return@mapNotNull null
            val expires = runCatching { Instant.parse(item.expiresAt) }.getOrNull() ?: return@mapNotNull null
            if (created.isAfter(now) || !expires.isAfter(now) || !expires.isAfter(created)) return@mapNotNull null
            item to created
        }.sortedWith(compareByDescending<Pair<DebugBuildArtifact, Instant>> { it.second }
            .thenByDescending { it.first.id })
            .map { it.first }
            .distinctBy { it.id }
            .take(MAX_DISPLAYED_BUILDS)
            .toList()
    }

    suspend fun fetchLatest(platform: DebugBuildPlatform): DebugBuildListing = withContext(Dispatchers.IO) {
        val pr = openPullRequest() ?: return@withContext DebugBuildListing()
        val artifacts = mutableListOf<DebugBuildArtifact>()
        // Do not assume the most recent CI commit has a downloadable artifact:
        // some workflow runs intentionally skip builds (or have failed).
        var scanComplete = false
        for (page in 1..MAX_PAGES) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val connection = URL(API + "?per_page=" + PAGE_SIZE + "&page=" + page)
                .openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 12_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "CamaroDiag-Owner-Debug-Builds")
            try {
                check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                    "GitHub Actions HTTP " + connection.responseCode
                }
                val response = JSONObject(readMetadata(connection))
                val entries = response.optJSONArray("artifacts")
                    ?: error("GitHub artifact catalogue is malformed")
                check(entries.length() <= PAGE_SIZE) { "GitHub artifact page exceeds limit" }
                for (index in 0 until entries.length()) {
                    val item = entries.optJSONObject(index) ?: continue
                    val run = item.optJSONObject("workflow_run") ?: continue
                    artifacts += DebugBuildArtifact(
                        id = item.optLong("id"),
                        name = item.optString("name"),
                        runId = run.optLong("id"),
                        headBranch = run.optString("head_branch"),
                        headSha = run.optString("head_sha"),
                        createdAt = item.optString("created_at"),
                        expiresAt = item.optString("expires_at"),
                        expired = item.optBoolean("expired", true),
                        sizeBytes = item.optLong("size_in_bytes"),
                        digest = item.optString("digest").takeIf { it.isNotBlank() }
                    )
                }
                if (entries.length() < PAGE_SIZE) {
                    scanComplete = true
                    break
                }
                // Scan the bounded page range before choosing; do not assume
                // API page order or timestamp text order determines freshness.
            } finally {
                connection.disconnect()
            }
        }
        val history = compatibleHistory(artifacts, platform, pr)
        DebugBuildListing(
            android = if (platform == DebugBuildPlatform.ANDROID) history.firstOrNull() else null,
            windows = if (platform == DebugBuildPlatform.WINDOWS) history.firstOrNull() else null,
            scanned = artifacts.size,
            androidHistory = if (platform == DebugBuildPlatform.ANDROID) history else emptyList(),
            scanComplete = scanComplete
        )
    }
}
