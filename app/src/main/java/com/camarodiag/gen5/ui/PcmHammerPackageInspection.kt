package com.camarodiag.gen5.ui

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Independent read-only implementation of the documented PCM Hammer PHZ v1
 * container format. No PCM Hammer source code, kernels, extraction to disk,
 * programming or resolving external references.
 * Schema: https://github.com/PcmHammer/PcmHammer/blob/develop/Docs/pcmhammer-file-format.md
 */
internal object PcmHammerPackageInspection {
    private const val MAX_COMPRESSED = 32 * 1024 * 1024
    private const val MAX_UNCOMPRESSED = 128L * 1024 * 1024
    private const val MAX_TEXT = 256 * 1024
    private const val MAX_ENTRIES = 256
    private const val MAX_IMAGES = 128
    private val imagePath = Regex("[1-9][0-9]{0,8}/[A-Za-z0-9_.-]{1,100}")
    private val dirPath = Regex("[1-9][0-9]{0,8}/")
    private val hashPattern = Regex("[A-Fa-f0-9]{64}")

    data class Image(
        val controllerId: Long,
        val moduleType: String?,
        val target: String,
        val file: String,
        val size: Long?,
        val sha256: String?,
        val osid: Long?,
        val partNumber: Long?
    ) {
        val embedded: Boolean get() = sha256 != null
    }

    data class Report(val declaredVin: String?, val images: List<Image>, val verifiedBytes: Long) {
        val embeddedCount: Int get() = images.count { it.embedded }
        val unresolvedReferences: Int get() = images.size - embeddedCount
        val hardwareProvenanceVerified: Boolean get() = false
        val restoreAuthorized: Boolean get() = false
    }

    private data class Member(val length: Long, val hash: String)
    private fun ByteArray.hex() = joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
    private fun text(obj: JSONObject, field: String, max: Int): String? {
        val value = obj.opt(field)
        if (value == null || value === JSONObject.NULL) return null
        require(value is String && value.length in 1..max && value.none(Char::isISOControl))
        return value
    }
    private fun number(obj: JSONObject, field: String, min: Long, max: Long): Long? {
        val value = obj.opt(field)
        if (value == null || value === JSONObject.NULL) return null
        require(value is Int || value is Long)
        return (value as Number).toLong().also { require(it in min..max) }
    }
    private fun array(obj: JSONObject, field: String): JSONArray =
        requireNotNull(obj.optJSONArray(field))

    fun inspect(bytes: ByteArray, guard: () -> Unit = {}): Report {
        require(bytes.size in 4..MAX_COMPRESSED)
        val members = linkedMapOf<String, Member>()
        val names = hashSetOf<String>()
        val directories = hashSetOf<String>()
        var manifest: ByteArray? = null
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val buffer = ByteArray(8192)
            while (true) {
                guard()
                val entry = zip.nextEntry ?: break
                val name = entry.name
                require(names.size < MAX_ENTRIES && names.add(name.lowercase(Locale.ROOT))) {
                    "Duplicate or excessive PHZ members"
                }
                if (entry.isDirectory) {
                    require(dirPath.matches(name))
                    require(zip.read() == -1) { "Unexpected directory payload" }
                    directories += name
                    zip.closeEntry()
                    continue
                }
                require(name == "manifest.json" || name == "readme.txt" ||
                    (imagePath.matches(name) && name.substringAfter('/') !in setOf(".", ".."))) {
                    "Unexpected PHZ member"
                }
                val isText = name == "manifest.json" || name == "readme.txt"
                val limit = if (isText) MAX_TEXT.toLong() else MAX_COMPRESSED.toLong()
                val digest = MessageDigest.getInstance("SHA-256")
                val capture = if (name == "manifest.json") ByteArrayOutputStream() else null
                var count = 0L
                while (true) {
                    guard()
                    val n = zip.read(buffer)
                    if (n < 0) break
                    require(n > 0)
                    count += n
                    total += n
                    require(count <= limit && total <= MAX_UNCOMPRESSED) { "PHZ size limit exceeded" }
                    digest.update(buffer, 0, n)
                    capture?.write(buffer, 0, n)
                }
                zip.closeEntry()
                if (capture != null) manifest = capture.toByteArray()
                else if (name != "readme.txt") members[name] = Member(count, digest.digest().hex())
            }
        }
        guard()
        val decoded = Charsets.UTF_8.newDecoder()
            .decode(java.nio.ByteBuffer.wrap(requireNotNull(manifest))).toString()
        val tokener = JSONTokener(decoded)
        val root = tokener.nextValue() as? JSONObject ?: error("Invalid PHZ manifest")
        require(tokener.nextClean() == '\u0000')
        require(text(root, "format", 64) == "pcmhammer/package" &&
            number(root, "formatVersion", 1, 1) == 1L) { "Unsupported PHZ format" }
        val declaredVin = root.optJSONObject("vehicle")?.let { text(it, "vin", 17) }
        require(declaredVin == null || declaredVin.matches(Regex("[A-HJ-NPR-Z0-9]{17}")))
        val controllers = array(root, "controllers")
        require(controllers.length() in 1..MAX_IMAGES)
        val ids = hashSetOf<Long>()
        val declared = hashSetOf<String>()
        val consumed = hashSetOf<String>()
        val images = mutableListOf<Image>()
        for (i in 0 until controllers.length()) {
            guard()
            val controller = controllers.getJSONObject(i)
            val id = requireNotNull(number(controller, "id", 1, 999999999))
            require(ids.add(id))
            val module = text(controller, "moduleType", 40)
            val items = array(controller, "images")
            require(items.length() in 1..MAX_IMAGES && images.size <= MAX_IMAGES - items.length())
            for (j in 0 until items.length()) {
                guard()
                val row = items.getJSONObject(j)
                val target = requireNotNull(text(row, "target", 80))
                val file = requireNotNull(text(row, "file", 100))
                val path = "$id/$file"
                require(imagePath.matches(path) && file !in setOf(".", "..") &&
                    declared.add(path.lowercase(Locale.ROOT)))
                val size = number(row, "size", 1, MAX_COMPRESSED.toLong())
                val hash = text(row, "sha256", 64)
                val osid = number(row, "osid", 1, 0xFFFFFFFEL)
                val part = number(row, "partNumber", 1, 0xFFFFFFFEL)
                val member = members[path]
                if (member == null) {
                    require(size == null && hash == null) { "Missing embedded PHZ image" }
                } else {
                    require(size == member.length && hash != null && hashPattern.matches(hash) &&
                        hash.equals(member.hash, true)) { "PHZ image size or hash mismatch" }
                    consumed += path
                }
                images += Image(id, module, target, file, size, hash?.lowercase(Locale.ROOT), osid, part)
            }
        }
        require(consumed == members.keys && directories.all { it.removeSuffix("/").toLong() in ids }) {
            "Unlisted PHZ member"
        }
        guard()
        return Report(declaredVin, images.toList(), members.values.sumOf { it.length })
    }
}
