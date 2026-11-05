import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
}

kotlin {
    // JVM — для быстрых тестов и для Android-приложения; iOS — для общей сборки.
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // Ядро без внешних зависимостей: свои даты и точная арифметика.
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
