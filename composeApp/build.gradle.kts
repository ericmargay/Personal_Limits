import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    jvm("desktop")

    // Compose Multiplatform 1.12 ya no publica artefactos para iosX64.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        val desktopMain by getting
        val desktopTest by getting

        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            // CIO en vez de OkHttp: okhttp 5.5 exige compileSdk 37 y AGP 9.
            implementation(libs.ktor.client.cio)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.ktor.client.cio)
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.ktor.client.mock)
        }
    }
}

android {
    namespace = "com.ericmargay.limits"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ericmargay.personallimits"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
}

/** Capturas fuera de pantalla de las tres pantallas, para revisión visual. */
tasks.register<JavaExec>("renderShots") {
    group = "verification"
    description = "Renderiza build/screens/{dashboard,history,settings}.png"
    val desktop = kotlin.targets.getByName("desktop")
    val main = desktop.compilations.getByName("main")
    dependsOn(main.compileTaskProvider)
    classpath = main.output.allOutputs + (main.runtimeDependencyFiles ?: files())
    mainClass.set("com.ericmargay.limits.RenderShotsKt")
    systemProperty("java.awt.headless", "true")
    systemProperty("skiko.renderApi", "SOFTWARE")
    args(layout.buildDirectory.dir("screens").get().asFile.absolutePath)
}

compose.desktop {
    application {
        mainClass = "com.ericmargay.limits.DesktopMainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "Limites"
            packageVersion = "1.0.0"
        }
    }
}
