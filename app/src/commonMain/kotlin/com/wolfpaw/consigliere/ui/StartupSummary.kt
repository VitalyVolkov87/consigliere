package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.screens.money.moneyViewOf
import com.wolfpaw.consigliere.ui.screens.money.spendableOn

/** Один расчёт на холодный запуск. Вызывать только в фоне.
 * Виджет и напоминания по-прежнему проверяют сохранённые данные самостоятельно. */
internal class StartupBook(
    private val id: String,
    private val profile: Profile,
    private val date: Date,
) {
    private val book by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { FinanceBook.calculate(profile, date) }

    fun matching(key: String, input: Profile, day: Date): FinanceBook? =
        if (key.isNotBlank() && key == id && day == date && input == profile) book else null
}

/** Только для чтения во время запуска. В расчёт и черновики эта сводка не попадает. */
internal data class StartupSummary(val date: Date, val left: Kop, val available: Kop?) {
    fun encode(): String = listOf(date.toString(), left.v.toString(), available?.v?.toString().orEmpty()).joinToString("|")

    companion object {
        fun decode(raw: String?, today: Date): StartupSummary? = runCatching {
            val fields = requireNotNull(raw).split('|')
            require(fields.size == 3)
            val date = Date.parse(fields[0])
            require(date <= today && date.toString() == fields[0])
            StartupSummary(date, Kop(fields[1].toLong()), fields[2].takeIf { it.isNotEmpty() }?.let { Kop(it.toLong()) })
        }.getOrNull()

        fun of(p: Profile, snapshot: FinanceSnapshot): StartupSummary? {
            if (snapshot.blocked) return null
            val date = snapshot.asOf
            val view = moneyViewOf(snapshot, p, date, date.ym) ?: return null
            val spendable = spendableOn(snapshot, p, date)
            return StartupSummary(date, view.monthLeft,
                spendable?.let { if (it.isBorrowing) it.amount else it.totalForPurchases })
        }
    }
}

internal interface SummaryStore {
    fun read(id: String): String?
    fun write(id: String, value: String?)
}

internal fun AppState.summaryKey(): String? {
    if (profile == null || demoMode || backupSource != null || loadError != null) return null
    return profileId.ifBlank { store.currentProfileId() }.takeIf { it.isNotBlank() }
}

/** Фиксируем завершённые месяцы по одному, от ближайшего к ранним. */
internal suspend fun AppState.archivePast(id: String) {
    val archive = localHistory ?: return
    val p = profile ?: return
    var ym = asOf.ym.prev()
    while (ym >= p.startMonth && summaryKey() == id) {
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (archive.month(id, ym) == null) {
                    val snapshot = com.wolfpaw.consigliere.core.finance.FinanceBook.history(p, ym)
                    val record = com.wolfpaw.consigliere.data.RecordedMonth.from(snapshot, ym, asOf)
                    if (record != null && summaryKey() == id) archive.freeze(id, record)
                }
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            archiveNotice = "Не удалось прочитать или сохранить часть истории."
            return
        }
        ym = ym.prev()
        kotlinx.coroutines.delay(100)
    }
}
