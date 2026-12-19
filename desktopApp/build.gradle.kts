import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.security.MessageDigest

val releaseVersion: String = providers.gradleProperty("ferocast.version").get()
val releaseVersionCode: String = providers.gradleProperty("ferocast.versionCode").get()
// jpackage requires numeric versions for MSI/DMG app metadata. Keep the full
// SemVer string in tags and asset names; use only the core MAJOR.MINOR.PATCH
// where numeric components are required.
val installerVersion = releaseVersion.substringBefore('-').substringBefore('+')
// jpackage's MacAppBundler rejects an app-version whose first number is 0, so
// a 0.x release cannot be passed to jpackage on macOS. Use a placeholder for
// the bundle; scripts/package-macos-dmg.sh patches CFBundleShortVersionString
// back to the real release version when assembling the DMG. Windows MSI and
// Linux AppImage keep the canonical numeric version.
val macOSBundleVersion = "1.0.0"

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)
    implementation(libs.compose.material3)
    implementation(libs.jna)
    implementation(libs.kotlinx.serializationJson)

    implementation(libs.compose.uiToolingPreview)

    testImplementation(libs.junit)
}

tasks.test {
    testLogging {
        events("failed")
        exceptionFormat = TestExceptionFormat.FULL
        showCauses = true
        showStackTraces = true
    }
}

// JDK used by jlink/jpackage. CI passes the arm64 JDK for one macOS app image
// and an x64 JDK for the other; local builds fall back to the daemon's JDK.
val packagingJdkHome = providers.gradleProperty("ferocast.packagingJdkHome")
val effectivePackagingJdkHome = packagingJdkHome.orElse(providers.systemProperty("java.home"))

// Optional native libmpv bundle: -Pferocast.nativeLibmpvDir=<dir with libmpv and its
// shared dependencies>. scripts/build-native-libmpv.sh produces it. The bundle is staged
// as classpath resources so the desktop app can extract it at runtime; without the
// property the app falls back to a system libmpv or FEROCAST_MPV_LIBRARY.
val nativeLibmpvDir = providers.gradleProperty("ferocast.nativeLibmpvDir")
val nativePlatform = providers.gradleProperty("ferocast.nativePlatform").orElse(
    providers.systemProperty("os.name").zip(providers.systemProperty("os.arch")) { os, arch ->
        val osPart = when {
            os.contains("win", ignoreCase = true) -> "windows"
            os.contains("mac", ignoreCase = true) || os.contains("darwin", ignoreCase = true) -> "macos"
            else -> "linux"
        }
        val archPart = when (arch.lowercase()) {
            "amd64", "x86_64", "x86-64" -> "x86_64"
            "aarch64", "arm64" -> "aarch64"
            else -> arch.lowercase()
        }
        "$osPart-$archPart"
    },
)
val nativeResourcesDir = layout.buildDirectory.dir("generated/nativeResources")
val nativePlatformName = nativePlatform.get()

/** Stages a platform native libmpv bundle as classpath resources with a hash manifest. */
abstract class StageNativeLibmpv : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: ConfigurableFileCollection

    @get:Input
    abstract val nativePlatform: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun stage() {
        val platformDir = outputDir.get().asFile.resolve("native/${nativePlatform.get()}")
        platformDir.deleteRecursively()
        platformDir.mkdirs()
        val files = source.files.filter { it.isFile }.sortedBy { it.name }
        files.forEach { file ->
            file.copyTo(platformDir.resolve(file.name), overwrite = true)
        }
        val library = files.firstOrNull { it.name.startsWith("libmpv") || it.name.startsWith("mpv-") }
            ?: files.firstOrNull() ?: return
        val lines = buildList {
            add("library=${library.name}")
            files.forEach { file ->
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(file.readBytes())
                    .joinToString("") { "%02x".format(it) }
                add("$digest ${file.name}")
            }
        }
        platformDir.resolve("manifest.txt").writeText(lines.joinToString("\n", postfix = "\n"))
    }
}

val stageNativeLibmpv = tasks.register<StageNativeLibmpv>("stageNativeLibmpv") {
    nativeLibmpvDir.orNull?.let { path -> source.from(fileTree(rootProject.file(path))) }
    nativePlatform.set(nativePlatformName)
    outputDir.set(nativeResourcesDir)
}

sourceSets.main {
    resources.srcDir(nativeResourcesDir)
}
tasks.named("processResources") {
    dependsOn(stageNativeLibmpv)
}

compose.desktop {
    application {
        mainClass = "io.github.loopthread.ferocastclient.MainKt"
        // jlink/jpackage default to the Gradle daemon's JDK, which gets pinned
        // by the configuration cache. CI passes the matching arm64/x64 JDK
        // explicitly so the two macOS app images contain the right slices.
        packagingJdkHome.orNull?.let { javaHome = it }

        nativeDistributions {
            // Stable desktop artifacts follow release-contract §8: DMG, MSI, and
            // AppImage (the Linux binary archive is the distributable, tarred in CI).
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.AppImage)
            packageName = "io.github.loopthread.ferocastclient"
            // The app-image, MSI, and DMG versions accept only numeric SemVer
            // core components; the canonical version stays in asset filenames
            // and DEB metadata.
            packageVersion = installerVersion

            windows {
                msiPackageVersion = installerVersion
                iconFile.set(project.file("src/main/resources/ferocast-icon.ico"))
            }
            macOS {
                // jpackage requires a positive leading component; the merged
                // app's Info.plist is patched to the real version later.
                packageVersion = macOSBundleVersion
                dmgPackageVersion = macOSBundleVersion
                pkgPackageVersion = macOSBundleVersion
                // CFBundleVersion must grow for every release to allow upgrades.
                packageBuildVersion = releaseVersionCode
                dmgPackageBuildVersion = releaseVersionCode
                pkgPackageBuildVersion = releaseVersionCode
                iconFile.set(project.file("src/main/resources/ferocast-icon.icns"))
            }
            linux {
                iconFile.set(project.file("src/main/resources/ferocast-icon.png"))
            }
        }
    }
}

// Compose Desktop marks the JDK behind jlink/jpackage as @Internal, so Gradle
// sees a runtime image produced with a different JDK as up to date. That makes
// the Intel macOS slice silently reuse the arm64 runtime image (and vice
// versa). Declare the JDK as a task input so every slice jlinks its own
// runtime; each macOS package must carry the runtime of its own architecture.
tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask>().configureEach {
    inputs.property("ferocastPackagingJdkHome", effectivePackagingJdkHome)
}
