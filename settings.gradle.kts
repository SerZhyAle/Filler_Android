pluginManagement {
    val conventionsMavenDir = settingsDir.resolve("maven-repo")
    val conventionsPinFile = settingsDir.resolve("gradle/android-conventions.sha256")
    if (!conventionsPinFile.isFile) {
        throw org.gradle.api.GradleException(
            "Missing SHA-256 pin file: ${conventionsPinFile.path}",
        )
    }
    val pinLines = conventionsPinFile.readLines(Charsets.UTF_8)
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
    if (pinLines.isEmpty()) {
        throw org.gradle.api.GradleException(
            "SHA-256 pin file is empty: ${conventionsPinFile.path}",
        )
    }
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    for (line in pinLines) {
        val parts = line.split(Regex("\\s+"), limit = 2)
        if (parts.size != 2 || !parts[0].matches(Regex("^[0-9a-fA-F]{64}$"))) {
            throw org.gradle.api.GradleException(
                "Malformed line in ${conventionsPinFile.path}: $line",
            )
        }
        val expectedHash = parts[0].lowercase()
        val relPath = parts[1]
        val artifactFile = conventionsMavenDir.resolve(relPath)
        if (!artifactFile.isFile) {
            throw org.gradle.api.GradleException(
                "Missing pinned artifact for android-conventions: $relPath",
            )
        }
        digest.reset()
        val actualHash = digest.digest(artifactFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (actualHash != expectedHash) {
            throw org.gradle.api.GradleException(
                "SHA-256 mismatch for $relPath (expected $expectedHash, actual $actualHash)",
            )
        }
    }
    repositories {
        maven {
            name = "szaAndroidConventionsLocal"
            url = uri(conventionsMavenDir)
            content {
                includeGroup("com.sza.build")
                includeGroup("com.sza.build.android-conventions")
            }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

val szaCoreLocalProps = java.util.Properties().apply {
    val localPropertiesFile = settingsDir.resolve("local.properties")
    if (localPropertiesFile.isFile) {
        localPropertiesFile.inputStream().use(::load)
    }
}

val szaCoreMavenDir = providers.gradleProperty("SZA_ANDROID_CORE_MAVEN_DIR")
    .orElse(providers.environmentVariable("SZA_ANDROID_CORE_MAVEN_DIR"))
    .orNull
    ?.takeIf { it.isNotBlank() }
    ?: szaCoreLocalProps.getProperty("sza.android.core.maven.dir")?.takeIf { it.isNotBlank() }
    ?: settingsDir.resolve("maven-repo").takeIf { it.isDirectory }?.path
    ?: settingsDir.parentFile.resolve("sza-android-core/maven-repo").path

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven {
            name = "szaAndroidCoreLocal"
            url = uri(java.io.File(szaCoreMavenDir))
            content {
                includeGroup("com.sza.core")
                includeGroup("com.sza.ui")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "Filler"

include(":phone")
include(":wear")
include(":filler-core")

// FILLER-0260, FILLER-0262: OFF-by-default opt-in local composite build for iterating on sza-android-core
// (ANDROID-WEAR-UI-KIT 0.1 rule 5, ANDROID-CORE-ENGINE rule 19). The guard reads the resolved task graph so
// aggregate tasks (build, assemble, bundle) cannot bypass it, and matches release packaging tasks with a word
// between release and bundle/apk/aar (e.g. packageStoreReleaseUniversalApk, SZACOR-0016).
val useSzaCoreLocal = providers.gradleProperty("szaCoreLocal")
    .orElse("false")
    .get()
    .equals("true", ignoreCase = true)

if (useSzaCoreLocal) {
    val releaseTaskPattern = Regex("(?i)^(assemble|bundle|package)[a-z0-9]*release([a-z0-9]*(bundle|apk|aar))?$")
    gradle.taskGraph.whenReady {
        val releaseTasks = allTasks.filter { releaseTaskPattern.matches(it.name) }.map { it.path }
        if (releaseTasks.isNotEmpty()) {
            throw GradleException(
                "Release packaging tasks (${releaseTasks.joinToString()}) refuse -PszaCoreLocal=true. " +
                    "Remove -PszaCoreLocal=true and consume pinned com.sza.core / com.sza.ui artifacts from Maven " +
                    "(ANDROID-CORE-ENGINE rule 19).",
            )
        }
    }

    val szaCoreRepoDir = providers.gradleProperty("szaCoreRepoDir")
        .orElse(providers.environmentVariable("SZA_ANDROID_CORE_REPO_DIR"))
        .orNull
        ?.takeIf { it.isNotBlank() }
        ?: szaCoreLocalProps.getProperty("sza.android.core.repo.dir")?.takeIf { it.isNotBlank() }
        ?: settingsDir.parentFile.resolve("sza-android-core").path

    includeBuild(szaCoreRepoDir) {
        dependencySubstitution {
            substitute(module("com.sza.core:core-diagnostics")).using(project(":core-diagnostics"))
            substitute(module("com.sza.ui:wear-kit-core")).using(project(":wear-kit-core"))
            substitute(module("com.sza.ui:wear-kit-backdrop")).using(project(":wear-kit-backdrop"))
        }
    }
}
