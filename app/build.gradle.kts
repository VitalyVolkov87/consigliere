import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.application")
}

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    // Компьютер нужен только для снимков экранов; в выпуск не входит.
    jvm("desktop")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { t ->
        t.binaries.framework { baseName = "Consigliere"; isStatic = true }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core"))
            implementation(project(":data"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
        }
        androidMain.dependencies { implementation("androidx.activity:activity-compose:1.10.1") }
        // Тесты общие для всех целей: проверки категорий и знаков должны идти и на Android, и на компьютере.
        commonTest.dependencies { implementation(kotlin("test")) }
        val desktopTest by getting { dependencies { implementation(compose.desktop.currentOs); implementation(kotlin("test")) } }
    }
}

// Отладочный макет «Целей»: исходники только у debug-компиляции Android, в выпуск не входят.
kotlin.targets.getByName("android").compilations.configureEach {
    if (name == "debug") defaultSourceSet.kotlin.srcDir("src/androidDebug/kotlin")
}

// TextRulesTest читает документы и код проекта, а не только свои исходники. Без этих входов
// правка docs/ не перезапускала бы проверку длинных тире, и правило могло бы тихо разойтись.
tasks.withType<Test>().configureEach {
    // Замеры в тестах меряют сборку строк, а не работу сборщика мусора: на 512 МБ по умолчанию
    // стенд на 3 000 записей упирается в GC и замер уезжает со 100 до 135-154 мс.
    maxHeapSize = "2g"
    inputs.dir(rootProject.file("docs")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(project.file("src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("core/src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("data/src")).withPathSensitivity(PathSensitivity.RELATIVE)
}

android {
    namespace = "com.wolfpaw.consigliere"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.wolfpaw.consigliere"
        minSdk = 26
        targetSdk = 35
        // Ставится рядом с прежней версией: можно сравнить обе на одних данных.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.3.0"
    }
    // Ключ WolfPaw приходит из секретов GitHub: тем же ключом подписан прошлый выпуск,
    // поэтому телефон не считает приложение чужим. Без ключа сборка остаётся неподписанной.
    signingConfigs {
        create("release") {
            val ks = System.getenv("KEYSTORE_FILE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
            // Все три схемы: v1 нужна старым установщикам, v2 и v3 современным.
            // Без v1 часть телефонов отказывает в установке, хотя архив целый.
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            val release = signingConfigs.getByName("release")
            if (release.storeFile != null) signingConfig = release
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
