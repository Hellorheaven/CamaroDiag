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
            val parser = DocumentBuilderFactory.newInstance().apply {
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setXIncludeAware(false)
                setExpandEntityReferences(false)
            }.newDocumentBuilder()
            val children = parser.parse(source).documentElement.childNodes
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
