import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
    id("com.android.library")
}

kotlin {
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    iosArm64()
    iosSimulatorArm64()

    // Шаблон иерархии Kotlin 2.x: без него Gradle предупреждает, что общие наборы исходников
    // собираются вручную. Своя папка javaMain остаётся: java.io общий у jvm и android.
    applyDefaultHierarchyTemplate()

    sourceSets {
        // Файловая работа одна и та же на телефоне и на компьютере: java.io есть в обоих.
        val javaMain by creating { dependsOn(commonMain.get()) }
        jvmMain.get().dependsOn(javaMain)
        androidMain.get().dependsOn(javaMain)
        commonMain.dependencies {
            api(project(":core"))
            // Только здесь: ядро о формате файла не знает.
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        val jvmTest by getting { dependencies { implementation(kotlin("test")) } }
    }
}

android {
    namespace = "com.wolfpaw.consigliere3.data"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
