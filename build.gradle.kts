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


// Port of Android CI's direct-child ElementTree lint report gate. Do not
// downgrade warning, error, fatal, missing report or unparsable XML to pass.
tasks.register("verifyAndroidLintDebugReports") {
    group = "verification"
    description = "Reject warnings and errors from seven Android debug lint reports"
    val modules = listOf("app", "core", "diagnostic", "communication",
        "storage", "control", "mileageaudit")
    val reports = modules.map { name -> file(name + "/build/reports/lint-results-debug.xml") }
    inputs.files(reports)
    doLast {
        var findingCount = 0
        var missingCount = 0
        for ((module, report) in modules.zip(reports)) {
            if (!report.isFile) {
                logger.error("Missing Android lint report: " + report.path)
                missingCount++
                continue
            }
            val nodes = parseCamaroXml(report).documentElement.childNodes
            for (index in 0 until nodes.length) {
                val issue = nodes.item(index) as? Element ?: continue
                if (issue.tagName != "issue") continue
                if (issue.getAttribute("severity").lowercase(java.util.Locale.ROOT) !in
                    setOf("warning", "error", "fatal")) continue
                val locations = mutableListOf<String>()
                val elements = issue.childNodes
                for (j in 0 until elements.length) {
                    val location = elements.item(j) as? Element ?: continue
                    if (location.tagName != "location") continue
                    locations.add(listOf("file", "line", "column").joinToString(":") { key ->
                        location.getAttribute(key).ifEmpty { "?" }
                    })
                    if (locations.size == 3) break
                }
                logger.error(module + ": " + issue.getAttribute("severity") + ": " +
                    issue.getAttribute("id") + ": " + issue.getAttribute("message") +
                    " @ " + locations.ifEmpty { listOf("no location") }.joinToString(", "))
                findingCount++
            }
        }
        if (findingCount != 0 || missingCount != 0) {
            throw GradleException("Android lint rejected: " + findingCount +
                " finding(s), " + missingCount + " missing report(s).")
        }
        logger.lifecycle("All seven Android modules: zero lint warnings/errors.")
    }
}
