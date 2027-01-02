import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.zip.ZipFile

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
    if (providers.gradleProperty("extendedFuzz").orNull != "true") {
        exclude("**/ExtendedOperationsTest.class")
    }
    inputs.dir(rootProject.file("docs")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(project.file("src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("core/src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.file("data/src")).withPathSensitivity(PathSensitivity.RELATIVE)
}

// APK без главного класса собирается и ставится, но падает при запуске
// (NoClassDefFoundError: MainActivity$Companion, волна 282). Здесь читается таблица class_defs
// dex-файла: объявление класса, а не упоминание в лямбде. Задача висит на сборке APK (B-534).
fun dexDeclaresClass(bytes: ByteArray, descriptor: String): Boolean {
    if (bytes.size < 0x70) return false
    fun u4(off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)
    val stringIdsSize = u4(0x38)
    val stringIdsOff = u4(0x3C)
    val typeIdsSize = u4(0x40)
    val typeIdsOff = u4(0x44)
    val classDefsSize = u4(0x60)
    val classDefsOff = u4(0x64)
    fun stringAt(index: Int): String? {
        if (index < 0 || index >= stringIdsSize) return null
        var pos = u4(stringIdsOff + index * 4)
        if (pos < 0 || pos >= bytes.size) return null
        var shift = 0
        var length = 0
        while (pos < bytes.size) {
            val b = bytes[pos].toInt() and 0xFF
            pos += 1
            length = length or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 28) return null
        }
        if (length < 0 || pos + length > bytes.size) return null
        return String(bytes, pos, length, Charsets.UTF_8)
    }
    for (i in 0 until classDefsSize) {
        val typeIndex = u4(classDefsOff + i * 32)
        if (typeIndex < 0 || typeIndex >= typeIdsSize) continue
        val stringIndex = u4(typeIdsOff + typeIndex * 4)
        if (stringAt(stringIndex) == descriptor) return true
    }
    return false
}

fun checkAndroidEntryPoint(archive: java.io.File, bundle: Boolean = false) {
    check(archive.isFile) { "Не найден файл сборки ${archive.path}" }
    val descriptor = "Lcom/wolfpaw/consigliere/MainActivity;"
    val prefix = if (bundle) "base/dex/" else ""
    val pattern = Regex(prefix + "classes[0-9]*\\.dex")
    ZipFile(archive).use { zip ->
        if (bundle) {
            check(zip.getEntry("base/manifest/AndroidManifest.xml") != null) { "В AAB отсутствует манифест" }
            check(zip.getEntry("BundleConfig.pb") != null) { "В AAB отсутствует конфигурация" }
        }
        check(zip.entries().asSequence().filter { pattern.matches(it.name) }.any { entry ->
            zip.getInputStream(entry).use { dexDeclaresClass(it.readAllBytes(), descriptor) }
        }) { "В ${archive.name} нет объявления MainActivity. Проверьте сборку перед выпуском." }
    }
}

val verifyReleaseBundle by tasks.registering {
    group = "verification"
    description = "Проверяет манифест и точку входа основного модуля Android App Bundle"
    val bundle = layout.buildDirectory.file("outputs/bundle/release/app-release.aab")
    inputs.file(bundle)
    doLast { checkAndroidEntryPoint(bundle.get().asFile, bundle = true) }
}

val verifyDebugApk by tasks.registering {
    group = "verification"
    description = "Проверяет, что в отладочном APK объявлен MainActivity"
    val apk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    inputs.file(apk)
    doLast { checkAndroidEntryPoint(apk.get().asFile) }
}

val verifyReleaseApk by tasks.registering {
    group = "verification"
    description = "Проверяет, что в выпускном APK объявлен MainActivity"
    // Проверяем именно артефакт этого режима, даже если на диске остался APK другого режима.
    val name = if (android.buildTypes.getByName("release").signingConfig != null)
        "app-release.apk" else "app-release-unsigned.apk"
    val apk = layout.buildDirectory.file("outputs/apk/release/$name")
    inputs.file(apk)
    doLast { checkAndroidEntryPoint(apk.get().asFile) }
}

android {
    namespace = "com.wolfpaw.consigliere"
    compileSdk = 36
    buildFeatures { buildConfig = true }
    defaultConfig {
        applicationId = "com.wolfpaw.consigliere"
        minSdk = 26
        targetSdk = 36
        // В публичном выпуске код растёт вместе с номером сборки GitHub.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.0.78"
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

// Задачи сборки APK появляются вместе с блоком android: привязка идёт после него.
// Задачи AGP создаются после оценки скрипта: подписка идёт по имени, а не по готовому списку.
tasks.matching { it.name == "assembleDebug" }.configureEach { finalizedBy(verifyDebugApk) }
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(verifyReleaseApk) }
tasks.matching { it.name == "bundleRelease" }.configureEach { finalizedBy(verifyReleaseBundle) }
