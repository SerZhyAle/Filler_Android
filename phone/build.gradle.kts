import com.sza.build.conventions.CodeRule
import com.sza.build.conventions.PackageFamilyRule
import com.sza.build.conventions.SigningLookupSpec
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.sza.android.conventions)
}

// Frozen anchor (owner, 2026-11-13): the Play application id, shared by the phone app and the watch app
// (one listing, one id, one signing key). Never a suffix, never a rename once a package ships.
val publishedApplicationId = "com.sza.filler"

// PACKAGE-VERSIONING, Android profile, via com.sza.build:android-conventions (FILLER-0261).
// A pinned pair (both properties or neither) wins over the clock (rule 5); an unpinned packaging
// invocation stamps itself from one BuildClockValueSource reading memoised on rootProject (rule 6).
// Non-packaging invocations fall back to the bootstrap sentinel (2611090000).
// S0023 G2: release packages are signed with the upload key from FILLER_KEYSTORE_PROPERTIES or
// gitignored keystore.properties at the root; uploadPrefix = "" loads Filler's single-key file.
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

val phoneFamily = PackageFamilyRule("phone", CodeRule.TEN_MIN)
val stamp = androidConventions.resolveVersion(project, phoneFamily)
logger.lifecycle("[filler] :phone ${stamp.name} (${stamp.code}) from ${stamp.source.name.lowercase()}")

val releaseKeys = androidConventions.resolveReleaseSigning(project)
androidConventions.signingResolvedOverride = { releaseKeys != null }
val uploadKey = releaseKeys?.appSigning

android {
    namespace = "com.sza.filler"
    compileSdk = libs.versions.compile.sdk.get().toInt()

    defaultConfig {
        applicationId = publishedApplicationId
        minSdk = libs.versions.min.sdk.get().toInt()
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
            // Side-by-side install alongside Google Play release (FILLER-0074); matches :wear debug id for Wear Data Layer.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
        }
        getByName("release") {
            // FILLER-0131 (Play code-optimization requirement, supersedes S0023 G7): R8 shrinks, optimizes and
            // obfuscates the release variant; the minified build is walked on a device before upload.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (uploadKey != null) signingConfig = signingConfigs.getByName("upload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // The schedules compute their slots with java.time, which the platform has from API 26 on (FILLER-0138).
        isCoreLibraryDesugaringEnabled = true
    }

    lint {
        // A call newer than minSdk compiles and then crashes on the oldest phones, so the release build refuses it, in
        // filler-core as well (FILLER-0138).
        fatal += "NewApi"
        checkDependencies = true
    }

    buildFeatures {
        // The ported screen reads its views through a generated binding, as the source does (S0005).
        viewBinding = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Robolectric runs the storage adapter test against a real Context, its files and the journal (S0004).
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
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.google.material)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.google.gms.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(project(":filler-core"))
    implementation(libs.sza.core.diagnostics)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
