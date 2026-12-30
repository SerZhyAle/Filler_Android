import com.sza.build.conventions.CodeRule
import com.sza.build.conventions.PackageFamilyRule
import com.sza.build.conventions.SigningLookupSpec
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.sza.android.conventions)
}

// Frozen anchor (owner, 2026-11-13; S0013 answer B, S0007): the watch app installs under the SAME application
// id as the phone app - one listing, one id, one signing key, and the Wear Data Layer routes by it. It must
// stay identical to `:phone`'s `publishedApplicationId`. Never a suffix, never a rename once a package ships.
val publishedApplicationId = "com.sza.filler"

// PACKAGE-VERSIONING, Android profile, via com.sza.build:android-conventions (FILLER-0261).
// Same configuration as `:phone` so combined debug builds share one clock reading (rule 6);
// this module renders the instant in the watch band (6..9, 15-minute slot).
androidConventions {
    family("phone", CodeRule.TEN_MIN)
    family("wear", CodeRule.FIFTEEN_MIN)
    pinVersionNameProperty = "filler.versionName"
    pinVersionCodeProperty = "filler.versionCode"
    stableVersionProperty = "filler.stableVersion"
    sentinelInstant = "2611090000"
    clockExtraKey = "filler.buildClockReading"
    signingLookup = SigningLookupSpec(
        fileEnvVar = "FILLER_KEYSTORE_PROPERTIES",
        rootFileName = "keystore.properties",
        uploadPrefix = "",
        allowRootFallback = true,
    )
    refuseUnsignedRelease = true
    requirePinnedVersion = true
}

val wearFamily = PackageFamilyRule("wear", CodeRule.FIFTEEN_MIN)
val stamp = androidConventions.resolveVersion(project, wearFamily)
logger.lifecycle("[filler] :wear ${stamp.name} (${stamp.code}) from ${stamp.source.name.lowercase()}")

val releaseKeys = androidConventions.resolveReleaseSigning(project)
androidConventions.signingResolvedOverride = { releaseKeys != null }
val uploadKey = releaseKeys?.appSigning

android {
    // The code namespace differs from the phone's: both modules generate an R class and must not collide.
    // Only the install identity (applicationId) has to match the phone.
    namespace = "com.sza.filler.wear"
    compileSdk = libs.versions.compile.sdk.get().toInt()

    defaultConfig {
        applicationId = publishedApplicationId
        minSdk = libs.versions.wear.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        versionCode = stamp.code
        versionName = stamp.name
    }

    signingConfigs {
        uploadKey?.let { key ->
            create("upload") {
                storeFile = key.storeFile
                storePassword = key.storePassword
                keyAlias = key.keyAlias
                keyPassword = key.keyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Side-by-side install alongside Google Play release (FILLER-0074); matches :phone debug id for Wear Data Layer.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
        }
        getByName("release") {
            // FILLER-0131 (Play code-optimization requirement, supersedes S0023 G7): R8, as `:phone`.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (uploadKey != null) signingConfig = signingConfigs.getByName("upload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Robolectric runs the adapter and controller tests against a real Context, its files and the journal (S0029).
            isIncludeAndroidResources = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    // The one place of the shared pure Filler logic (S0003, S0013 criterion 4): the engine, the session journal
    // and the estimator are consumed from here by `:phone` and `:wear` alike, never copied. The watch storage
    // adapter, the run host and the Compose for Wear OS screens over it are this module's own (S0019, FILLER-0088).
    implementation(project(":filler-core"))
    implementation(libs.sza.core.diagnostics)
    implementation(libs.sza.wear.kit.core)
    implementation(libs.sza.wear.kit.backdrop)

    val wearComposeBom = platform(libs.androidx.compose.bom)
    implementation(wearComposeBom)
    implementation(libs.androidx.wear.compose.material)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material.icons.core)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.activity.ktx)
    // play-services-wearable brings androidx.fragment 1.0.0, which cannot deliver the Activity Result API that
    // MainActivity uses for the notification permission; pin the catalog's fragment like the phone module does
    // (release lint InvalidFragmentVersionForActivityResult, FILLER-0095).
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.wear.input)
    implementation(libs.androidx.wear.ongoing)
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.watchface.complications.data.source.ktx)
    implementation(libs.androidx.protolayout)
    implementation(libs.androidx.protolayout.material)
    implementation(libs.androidx.protolayout.expression)
    implementation(libs.androidx.wear.remote.interactions)
    implementation(libs.androidx.concurrent.futures.ktx)
    implementation(libs.google.gms.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(wearComposeBom)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
