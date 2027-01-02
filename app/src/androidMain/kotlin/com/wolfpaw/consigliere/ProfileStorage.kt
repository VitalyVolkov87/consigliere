package com.wolfpaw.consigliere

import com.wolfpaw.consigliere.data.FileProfileStore
import java.io.File

/** Профиль, черновики и списки проверок лежат в одной папке, в разных файлах. */
internal fun profileDirectory(filesDir: File) = File(filesDir, "consigliere")

internal fun profileStore(filesDir: File) =
    FileProfileStore(profileDirectory(filesDir), BuildConfig.VERSION_NAME)
