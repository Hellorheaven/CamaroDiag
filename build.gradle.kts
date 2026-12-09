import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.GradleException
import org.w3c.dom.Element
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    id("com.android.application") version "8.10.1" apply false
    id("com.android.library") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}

// Treat Java compiler warnings as build failures across every module.
allprojects {
    tasks.withType<JavaCompile>().configureEach {
        options.compilerArgs.add("-Werror")
    }
}



// Shared JDK-only parser for CI-generated Android XML evidence.
fun parseCamaroXml(source: java.io.File): org.w3c.dom.Document {
    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setXIncludeAware(false)
        setExpandEntityReferences(false)
    }
    return factory.newDocumentBuilder().parse(source)
}

// Port of the former Python ElementTree translation-key check. Keep only
// immediate <string> children, matching ElementTree.findall("string").
// Use JDK XML APIs already on the Android Gradle build path.
tasks.register("verifyFrenchEnglishStrings") {
    group = "verification"
    description = "Require identical default and French string resource keys"
    val englishFile = file("app/src/main/res/values/strings.xml")
    val frenchFile = file("app/src/main/res/values-fr/strings.xml")
    inputs.files(englishFile, frenchFile)
    doLast {
        fun keys(source: java.io.File): Set<String> {
            val children = parseCamaroXml(source).documentElement.childNodes
            val result = mutableSetOf<String>()
            for (index in 0 until children.length) {
                val element = children.item(index) as? Element ?: continue
                if (element.tagName == "string") result.add(element.getAttribute("name"))
            }
            return result
        }
        val english = keys(englishFile)
        val french = keys(frenchFile)
        val missing = (english - french).sorted()
        val extra = (french - english).sorted()
        if (missing.isNotEmpty() || extra.isNotEmpty()) {
            throw GradleException(
                "Missing French strings: " + missing.joinToString(", ") + "\n" +
                    "Orphan French strings: " + extra.joinToString(", ")
            )
        }
        logger.lifecycle("FR/EN parity verified for " + english.size + " strings.")
    }
}


// Shared port of Python's ElementTree lint report checks. Explicitly
// inspect all seven modules and each variant, including missing reports.
// A failing report remains a hard build failure, never an empty success.
val camaroLintModules = listOf("app", "core", "diagnostic", "communication",
    "storage", "control", "mileageaudit")
val checkCamaroLintReports: (List<String>) -> Unit = { variants ->
    val failures = mutableListOf<String>()
    for (module in camaroLintModules) for (variant in variants) {
        val report = file(module + "/build/reports/lint-results-" + variant + ".xml")
        if (!report.isFile) {
            failures.add("Missing " + report.path)
            continue
        }
        val issues = parseCamaroXml(report).documentElement.childNodes
        for (index in 0 until issues.length) {
            val issue = issues.item(index) as? Element ?: continue
            if (issue.tagName != "issue") continue
            val severity = issue.getAttribute("severity").lowercase(java.util.Locale.ROOT)
            if (severity !in setOf("warning", "error", "fatal")) continue
            val locations = mutableListOf<String>()
            val children = issue.childNodes
            for (child in 0 until children.length) {
                val location = children.item(child) as? Element ?: continue
                if (location.tagName != "location") continue
                locations.add(listOf("file", "line", "column").joinToString(":") { key ->
                    location.getAttribute(key).ifEmpty { "?" }
                })
                if (locations.size == 3) break
            }
            failures.add(module + " (" + variant + "): " + issue.getAttribute("severity") +
                ": " + issue.getAttribute("id") + ": " + issue.getAttribute("message") +
                " @ " + locations.ifEmpty { listOf("no location") }.joinToString(", "))
        }
    }
    if (failures.isNotEmpty()) {
        failures.forEach { logger.error(it) }
        throw GradleException("Android lint rejected: " + failures.size +
            " missing report(s) or warning/error finding(s).")
    }
    logger.lifecycle("Android " + variants.joinToString("/") +
        " lint: zero warnings/errors in all seven modules.")
}
tasks.register("verifyAndroidLintDebugReports") {
    group = "verification"
    description = "Reject warnings and errors from seven Android debug lint reports"
    inputs.files(camaroLintModules.map { file(it + "/build/reports/lint-results-debug.xml") })
    doLast { checkCamaroLintReports(listOf("debug")) }
}
tasks.register("verifyAndroidLintReleaseAndDebugReports") {
    group = "verification"
    description = "Reject warnings/errors and missing reports in all Android Debug and Release modules"
    inputs.files(camaroLintModules.flatMap { module ->
        listOf("debug", "release").map { file(module + "/build/reports/lint-results-" + it + ".xml") }
    })
    doLast { checkCamaroLintReports(listOf("debug", "release")) }
}

// Preserve the Python zipfile listing contract using the JDK ZipFile API
// already available to Gradle. This task inspects a built APK, not a build
// prediction, and fails when there are zero or multiple release APKs.
tasks.register("reportReleaseApkContents") {
    group = "verification"
    description = "Require one release APK and report its 20 largest compressed entries"
    val releaseFolder = file("app/build/outputs/apk/release")
    inputs.dir(releaseFolder)
    doLast {
        val apks = releaseFolder.listFiles()?.filter {
            it.isFile && it.extension == "apk"
        }?.sortedBy { it.name }.orEmpty()
        if (apks.size != 1) {
            throw GradleException("Expected exactly one release APK, found " + apks.size)
        }
        val apk = apks.single()
        logger.lifecycle("Release APK: " + apk.name + " (" +
            String.format(java.util.Locale.ROOT, "%.2f", apk.length() / 1048576.0) + " MiB)")
        java.util.zip.ZipFile(apk).use { archive ->
            archive.entries().asSequence().toList().sortedByDescending { it.compressedSize }
                .take(20).forEach { entry ->
                    logger.lifecycle(String.format(java.util.Locale.ROOT,
                        "%.2f MiB  %s", entry.compressedSize / 1048576.0, entry.name))
                }
        }
    }
}
