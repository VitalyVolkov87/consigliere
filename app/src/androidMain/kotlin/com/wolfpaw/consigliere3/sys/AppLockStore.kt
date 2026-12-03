package com.wolfpaw.consigliere3.sys

import android.content.Context
import com.wolfpaw.consigliere3.ui.AppLock
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Хранение кода блокировки: соль и хеш в закрытых настройках приложения, открытый код не пишется никуда.
 *
 * Четыре цифры это защита от чужого взгляда, а не от подбора: поэтому хеш с солью, а не сам код.
 * Забытый код не восстановить: данные на телефоне остаются, доступ возвращает переустановка и файл профиля.
 */
object AppLockStore {
    private const val PREFS = "consigliere-lock"
    private const val SALT = "salt"
    private const val HASH = "hash"

    fun install(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        AppLock.enabled = prefs.contains(HASH)
        AppLock.unlocked = !AppLock.enabled
        AppLock.verify = { code -> matches(prefs.getString(HASH, null), prefs.getString(SALT, null), code) }
        AppLock.setCode = { code ->
            if (code.length != 4 || code.any { !it.isDigit() }) {
                false
            } else {
                val salt = newSalt()
                prefs.edit().putString(SALT, salt).putString(HASH, hash(salt, code)).apply()
                AppLock.enabled = true
                AppLock.unlocked = true
                true
            }
        }
        AppLock.clearCode = {
            prefs.edit().remove(SALT).remove(HASH).apply()
            AppLock.enabled = false
            AppLock.unlocked = true
            true
        }
    }

    private fun matches(hash: String?, salt: String?, code: String): Boolean =
        hash != null && salt != null && hash(salt, code) == hash

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hash(salt: String, code: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt.toByteArray())
        digest.update(code.toByteArray())
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
