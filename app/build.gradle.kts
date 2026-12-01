import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Push needs a Firebase project. Drop its google-services.json into app/ to turn it
// on; without one the app builds and runs with push registration skipped.
if (file("google-services.json").exists()) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

/// Local secrets (API keys), never committed: copy Secrets.example.json to
/// app/src/main/assets/Secrets.json and fill in real values. Read at runtime by
/// `Secrets`, and here for the keys the manifest needs.
val secrets: Map<*, *> = file("src/main/assets/Secrets.json")
    .takeIf { it.exists() }
    ?.let { JsonSlurper().parse(it) as? Map<*, *> }
    ?: emptyMap<String, String>()

/// Play rejects an upload whose versionCode isn't higher than the last one, so it
/// defaults to the number of commits on HEAD. That only goes up on main, so build
/// uploads from there: a branch can count higher than main does after a squash merge.
/// Pass -Pwravel.versionCode=… (and -Pwravel.versionName=…) to set either by hand.
val gitCommitCount: Int = providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
    .standardOutput.asText.get().trim().toInt()

/// The upload key that signs release builds for Play. Keep the keystore and these four
/// properties out of the repo, in ~/.gradle/gradle.properties:
///     wravel.signing.storeFile=/absolute/path/to/wravel-upload.jks
///     wravel.signing.storePassword=…
///     wravel.signing.keyAlias=upload
///     wravel.signing.keyPassword=…
/// Packaging a release without them fails: see `checkReleaseConfig`.
val signingProperties = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .associateWith { providers.gradleProperty("wravel.signing.$it").orNull }
val hasReleaseSigning = signingProperties.values.all { !it.isNullOrBlank() }

android {
    namespace = "app.wravel"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.wravel"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("wravel.versionCode").orNull?.toInt() ?: gitCommitCount
        versionName = providers.gradleProperty("wravel.versionName").orNull ?: "1.0"

        manifestPlaceholders["googleMapsApiKey"] = secrets["GoogleMapsAPIKey"] ?: secrets["GooglePlacesAPIKey"] ?: ""
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(signingProperties.getValue("storeFile")!!)
                storePassword = signingProperties.getValue("storePassword")
                keyAlias = signingProperties.getValue("keyAlias")
                keyPassword = signingProperties.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        // Debug builds talk to the local dev server when running on the emulator (which
        // reaches this machine at 10.0.2.2) and to production on a physical device;
        // release builds always use production. To point a debug build somewhere else on
        // both (another port, or this machine's LAN address for a phone), pass
        // -Pwravel.apiBaseUrl=http://… or set it in ~/.gradle/gradle.properties.
        debug {
            val override = providers.gradleProperty("wravel.apiBaseUrl").orNull
            buildConfigField("String", "API_BASE_URL", "\"${override ?: "https://api.wravel.app"}\"")
            buildConfigField("String", "EMULATOR_API_BASE_URL", "\"${override ?: "http://10.0.2.2:4830"}\"")
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"https://api.wravel.app\"")
            buildConfigField("String", "EMULATOR_API_BASE_URL", "\"https://api.wravel.app\"")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

/// Stops a release APK or bundle that would be unusable: one that's unsigned, or has no
/// Google key and so no maps or place search. Only packaging needs these, so lint and
/// unit tests still run without them.
val releaseConfigProblems: List<String> = buildList {
    val missing = signingProperties.filterValues { it.isNullOrBlank() }.keys
    if (missing.isNotEmpty()) {
        add("Set ${missing.joinToString { "wravel.signing.$it" }} in ~/.gradle/gradle.properties.")
    }
    signingProperties["storeFile"]?.takeIf { it.isNotBlank() && !file(it).isFile }?.let {
        add("wravel.signing.storeFile is not a file: $it (use an absolute path; ~ isn't expanded).")
    }
    if ((secrets["GooglePlacesAPIKey"] as? String).isNullOrBlank()) {
        add("Set GooglePlacesAPIKey in app/src/main/assets/Secrets.json (see Secrets.example.json).")
    }
}
val checkReleaseConfig by tasks.registering {
    val problems = releaseConfigProblems
    doLast {
        if (problems.isNotEmpty()) {
            throw GradleException("Can't package a release build:\n" + problems.joinToString("\n") { "  - $it" })
        }
    }
}
tasks.configureEach {
    when (name) {
        "packageRelease", "packageReleaseBundle" -> dependsOn(checkReleaseConfig)
        // Fail before compiling and minifying rather than after.
        "preReleaseBuild" -> mustRunAfter(checkReleaseConfig)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.billing.ktx)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.maps.compose)
    implementation(libs.play.services.maps)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
