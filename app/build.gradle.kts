import java.net.URI
import java.util.Properties
import java.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec
import com.android.build.gradle.internal.api.BaseVariantOutputImpl

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android") 
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services")
}

val appVersionProperties = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val appVersionPrefix = appVersionProperties.getProperty("VERSION_PREFIX")
    ?: error("VERSION_PREFIX is missing from version.properties")
val appVersionCodeBase = appVersionProperties.getProperty("VERSION_CODE_BASE")?.toIntOrNull()
    ?: error("VERSION_CODE_BASE is missing or invalid in version.properties")
val configuredReleasePatch = appVersionProperties.getProperty("VERSION_PATCH")?.toIntOrNull()
    ?: error("VERSION_PATCH is missing or invalid in version.properties")
val releasePatch = providers.gradleProperty("releasePatch").orElse(configuredReleasePatch.toString()).get().toIntOrNull()
    ?: error("releasePatch must be a non-negative integer")
require(releasePatch >= 0) { "releasePatch must be non-negative" }
require(releasePatch == configuredReleasePatch) {
    "releasePatch must match VERSION_PATCH in version.properties so every CamaroDiag product shares one version"
}

// Optional trusted service origin. Never accept a runtime/model-selected URL
// for a bearer-authenticated request. Empty means feature disabled.
val communityOrigin = providers.gradleProperty("communityOrigin").orElse("").get()
if (communityOrigin.isNotBlank()) {
    val origin = URI(communityOrigin)
    require(origin.scheme == "https" && !origin.host.isNullOrBlank() && origin.userInfo == null &&
        origin.rawQuery == null && origin.rawFragment == null && origin.rawPath in listOf("", "/") &&
        origin.port in listOf(-1, 443) && communityOrigin.matches(Regex("https://[A-Za-z0-9.-]+(?::443)?/?"))) {
        "communityOrigin must be a reviewed HTTPS origin"
    }
}


// The content key is supplied only by the release build environment.
// This is obfuscation of a distributable key, not an unextractable secret.
val knowledgeKeyId = System.getenv("KNOWLEDGE_CONTENT_KEY_ID").orEmpty()
val knowledgeKeyText = System.getenv("KNOWLEDGE_ENCRYPTION_KEY").orEmpty()
val knowledgeEnvelope = if (knowledgeKeyText.isEmpty() && knowledgeKeyId.isEmpty()) {
    "" to ""
} else {
    require(knowledgeKeyId.matches(Regex("[a-f0-9]{32}")) &&
        knowledgeKeyText.matches(Regex("[A-Za-z0-9+/]{43}="))) { "Invalid Knowledge build configuration" }
    val raw = Base64.getDecoder().decode(knowledgeKeyText)
    val wrapping = ByteArray(32)
    val nonce = ByteArray(12)
    try {
        require(raw.size == 32 && Base64.getEncoder().encodeToString(raw) == knowledgeKeyText)
        SecureRandom().apply { nextBytes(wrapping); nextBytes(nonce) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,
            SecretKeySpec(wrapping, "AES"),
            GCMParameterSpec(128, nonce))
        cipher.updateAAD(knowledgeKeyId.toByteArray(Charsets.UTF_8))
        Base64.getEncoder().encodeToString(wrapping) to
            Base64.getEncoder().encodeToString(nonce + cipher.doFinal(raw))
    } finally { raw.fill(0); wrapping.fill(0); nonce.fill(0) }
}

// The generated artwork is stored as base64 so the repository remains text-only;
// Gradle materializes the original WebP into the Android resource tree at build time.
val artworkSource = layout.projectDirectory.file("src/main/artwork/camarodiag_car.webp.b64")
val generatedArtworkRes = layout.buildDirectory.dir("generated/res/camarodiagArtwork")
val decodeCamaroArtwork by tasks.registering {
    inputs.file(artworkSource)
    outputs.file(generatedArtworkRes.map { it.file("drawable-nodpi/camarodiag_car.webp") })
    doLast {
        val encoded = artworkSource.asFile.readText().trim()
        val output = generatedArtworkRes.get().file("drawable-nodpi/camarodiag_car.webp").asFile
        output.parentFile.mkdirs()
        output.writeBytes(Base64.getDecoder().decode(encoded))
    }
}


android {
    // OSGi metadata from dependency JARs is unused by Android.
    packaging {
        resources.excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
    sourceSets.getByName("main").res.srcDir(generatedArtworkRes)

    namespace = "com.camarodiag.gen5"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.camarodiag.gen5"
        minSdk = 29
        targetSdk = 36
        versionCode = appVersionCodeBase + releasePatch
        versionName = "$appVersionPrefix.$releasePatch"
        buildConfigField("String", "COMMUNITY_ORIGIN", "\"$communityOrigin\"")
        buildConfigField("String", "KNOWLEDGE_KEY_ID", "\"$knowledgeKeyId\"")
        buildConfigField("String", "KNOWLEDGE_KEY_WRAP", "\"${knowledgeEnvelope.first}\"")
        buildConfigField("String", "KNOWLEDGE_KEY_ENVELOPE", "\"${knowledgeEnvelope.second}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            storeFile = file("release.jks")
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            // AGP disables optimization for debuggable variants even when requested.
            // Keep PR artifacts truly debuggable and remove misleading shrink flags.
            // Release remains minified with resource shrinking enabled above.
            isMinifyEnabled = false
            isShrinkResources = false
            if (file("release.jks").exists() && !System.getenv("SIGNING_STORE_PASSWORD").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // Same product name as the Windows bridge installer; channels remain distinct.
    applicationVariants.all {
        val apkName = "CamaroDiag-${name}.apk"
        outputs.all {
            (this as BaseVariantOutputImpl).outputFileName = apkName
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        // FR and EN are the maintained locales for this development phase.
        // Older bundled languages intentionally fall back to English for new keys.
        // CI separately verifies complete French/default resource key parity.
        disable += setOf("MissingTranslation", "ExtraTranslation")
    }

    // Allow Android Gradle Plugin to strip native debug symbols when supported.
    // Libraries that cannot be stripped are packaged unchanged.

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The app has an in-app language selector and bundles all 14 translations locally.
    // Keep every locale in the generated App Bundle instead of splitting languages.
    bundle {
        language {
            enableSplit = false
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(decodeCamaroArtwork)
}

dependencies {
    implementation(project(":core"))
    implementation(project(":diagnostic"))
    implementation(project(":communication"))
    implementation(project(":storage"))
    implementation(project(":control"))
    implementation(project(":mileageaudit"))
    implementation("androidx.core:core-ktx:1.16.0")
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    // Knowledge packages: bounded zstd + pinned Ed25519 on all supported Android API levels.
    implementation("com.github.luben:zstd-jni:1.5.7-10@aar")
    implementation("org.bouncycastle:bcprov-jdk18on:1.80")
    testImplementation("com.github.luben:zstd-jni:1.5.7-10")
    implementation("com.google.firebase:firebase-appcheck")
    debugImplementation("com.google.firebase:firebase-appcheck-debug")
    releaseImplementation("com.google.firebase:firebase-appcheck-playintegrity")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Optional on-device inference, no Firebase model or cloud fallback.
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.2")
    
    // Material Components remains compatible with the project Android Gradle Plugin baseline.
    implementation("com.google.android.material:material:1.14.0")

    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")


    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.05.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
