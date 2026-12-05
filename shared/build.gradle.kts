import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

val appVersion = providers.gradleProperty("ferocast.version")
val generateJvmBuildConfig by tasks.registering(Copy::class) {
    from("src/jvmMain/templates/JvmBuildConfig.kt.template")
    into(layout.buildDirectory.dir("generated/jvmMain/kotlin/io/github/loopthread/ferocastclient/data/updater"))
    rename { "JvmBuildConfig.kt" }
    inputs.property("appVersion", appVersion)
    expand("appVersion" to appVersion.get())
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
            binaryOption("bundleId", "io.github.loopthread.ferocastclient.Shared")
        }
    }
    jvm()
    android {
        namespace = "io.github.loopthread.ferocastclient.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.ui)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.security.crypto) // One-time migration of legacy encrypted preferences.
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.ui)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.graphics)
            implementation(libs.compose.components.resources)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.kotlinx.coroutinesCore)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.ktor.client.logging)
            implementation("io.coil-kt.coil3:coil-compose:${libs.versions.coil.get()}") {
                exclude(group = "org.jetbrains.skiko")
            }
            implementation("io.coil-kt.coil3:coil-network-ktor3:${libs.versions.coil.get()}") {
                exclude(group = "org.jetbrains.skiko")
            }
        }
        jvmMain {
            kotlin.srcDir(generateJvmBuildConfig)
            dependencies {
                implementation(libs.ktor.client.cio)
                implementation(libs.kotlinx.coroutinesSwing)
            }
        }
        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.compose.ui.test)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.testRunner)
        }
    }
}

tasks.named<Test>("jvmTest") {
    val contract = rootProject.file("contract/openapi.json")
    inputs.file(contract)
    inputs.file(rootProject.file("contract/SOURCE.md"))
    systemProperty("ferocast.contract", contract.absolutePath)

    // The screenshot harness is a local design tool: opt in explicitly, keep CI unchanged.
    val uiScreenshots = providers.gradleProperty("ferocast.uiScreenshots").orNull?.toBoolean() == true ||
        providers.environmentVariable("FEROCAST_UI_SCREENSHOTS").orNull?.toBoolean() == true
    if (!uiScreenshots) {
        exclude("**/UiFlowScreenshotTest*")
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}