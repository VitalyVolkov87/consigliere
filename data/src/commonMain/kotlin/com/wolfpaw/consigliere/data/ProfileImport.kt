package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.model.Profile

/**
 * Замена профиля из файла. Перед заменой текущий профиль уходит в копию, чтобы импорт не был
 * необратимым. Пустой или повреждённый текущий профиль замену не отменяет: после удаления
 * приложения загружать просто нечего, а человек уже выбрал файл. [savedAt] пустой значит
 * «поставить текущее время»: метка вида `import` не проходит проверку даты при следующем чтении.
 */
fun replaceProfileFromImport(
    store: ProfileStore,
    incoming: Profile,
    savedAt: String = "",
    profileId: String = "",
    profileName: String = "",
): String? =
    when (val outcome = replaceProfileFromImportOutcome(store, incoming, savedAt, profileId, profileName)) {
        is SaveOutcome.Failed -> outcome.message
        else -> null
    }

/**
 * Замена профиля из файла с исходом записи (`B-710`): замечание о дневной копии это успех,
 * а не отказ. Профиль уже лежит на диске, поэтому вызывающий обязан перечитать его.
 */
fun replaceProfileFromImportOutcome(
    store: ProfileStore,
    incoming: Profile,
    savedAt: String = "",
    profileId: String = "",
    profileName: String = "",
): SaveOutcome {
    (store.load() as? LoadResult.Ok)?.let { store.save(it.profile, savedAt) }
    // Имя и номер из экспортированного файла переносим после резервной копии текущего профиля:
    // иначе adopt подменил бы ими ещё старый профиль (`B-658`).
    if (profileId.isNotBlank() || profileName.isNotBlank()) {
        store.adopt(profileId, profileName.ifBlank { MAIN_PROFILE })
    }
    return store.saveOutcome(incoming, savedAt)
}
