package com.wolfpaw.consigliere.ui

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject

/**
 * Резервная копия через системный выбор файла iOS (Омерта: приложение само ничего не отправляет).
 * Приложение видит только тот файл, который человек выбрал или создал: выбор идёт с asCopy = true.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosBackup : Backup {
    // Делегат у выбора файла слабая ссылка, поэтому держим его сами, пока выбор открыт.
    private var delegate: PickerDelegate? = null

    override fun save(fileName: String, text: String, mime: String, done: (Boolean) -> Unit) {
        val host = topController()
        if (host == null || delegate != null) return done(false)
        // Сначала файл во временной папке, затем системный диалог «Сохранить в Файлы» копирует его туда, куда укажет человек.
        val path = NSTemporaryDirectory() + fileName
        val written = NSString.create(string = text).writeToFile(path, true, NSUTF8StringEncoding, null)
        if (!written) return done(false)
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(path)), asCopy = true)
        val d = PickerDelegate { urls ->
            delegate = null
            NSFileManager.defaultManager.removeItemAtPath(path, null)
            done(urls != null)
        }
        delegate = d
        picker.delegate = d
        host.presentViewController(picker, true, null)
    }

    override fun open(done: (String?) -> Unit) {
        val host = topController()
        if (host == null || delegate != null) return done(null)
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeJSON, UTTypePlainText, UTTypeData), asCopy = true)
        val d = PickerDelegate { urls ->
            delegate = null
            val path = (urls?.firstOrNull() as? NSURL)?.path
            // Файл, который не читается как текст, для модели то же, что отмена: она ответит «не копия» только на прочитанный текст.
            done(path?.let { NSString.stringWithContentsOfFile(it, NSUTF8StringEncoding, null) })
        }
        delegate = d
        picker.delegate = d
        picker.allowsMultipleSelection = false
        host.presentViewController(picker, true, null)
    }

    /** Верхний экран, поверх которого можно показать выбор файла. */
    @Suppress("DEPRECATION")
    private fun topController(): UIViewController? {
        var top: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (true) {
            val next = top?.presentedViewController ?: break
            top = next
        }
        return top
    }

    /** [onResult]: список выбранных адресов или null, если человек передумал. */
    private class PickerDelegate(private val onResult: (List<*>?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = onResult(didPickDocumentsAtURLs)
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onResult(null)
    }
}
