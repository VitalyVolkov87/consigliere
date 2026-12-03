import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

kotlin {
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // Разметка модели для файла: аннотации и формат, без платформенных зависимостей.
            api("org.jetbrains.kotlinx:kotlinx-serialization-core:1.7.3")
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
