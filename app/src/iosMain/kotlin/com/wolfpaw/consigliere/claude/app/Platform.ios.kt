package com.wolfpaw.consigliere.claude.app

import androidx.compose.runtime.Composable
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
}

/** Данные в папке Documents приложения. Запись атомарная средствами iOS (atomically = true). */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosStorage : Storage {
    private val dir = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String
    private val path = "$dir/consigliere.json"

    override fun read(): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

    override fun write(text: String) {
        check(NSString.create(string = text).writeToFile(path, true, NSUTF8StringEncoding, null)) { "Не удалось сохранить данные" }
    }

    override fun keepCorrupt(text: String) {
        NSString.create(string = text).writeToFile("$dir/consigliere-unreadable.json", true, NSUTF8StringEncoding, null)
    }
}
