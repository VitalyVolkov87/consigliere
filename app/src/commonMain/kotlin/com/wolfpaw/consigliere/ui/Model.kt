package com.wolfpaw.consigliere.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Где лежат данные: файл в папке приложения. Омерта — никуда больше. */
interface Storage {
    fun read(): String?
    fun write(text: String)
    fun keepCorrupt(text: String)
}

/** Сегодня по часам телефона. Учебный пример живёт в своём дне — 18 ноября 2026. */
fun systemToday(): Date {
    val t = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return Date(t.year, t.monthNumber, t.dayOfMonth)
}

class AppModel(private val storage: Storage?, private val clock: () -> Date = ::systemToday) {
    var profile by mutableStateOf(load())
        private set

    val today: Date get() = if (profile.demo) Demo.today else clock()
    val engine: Engine get() = Engine(profile)
    fun now(): Now = engine.now(today)

    private fun load(): Profile {
        val text = storage?.read() ?: return Demo.profile
        return try { ProfileJson.read(text) } catch (e: Exception) { storage.keepCorrupt(text); Demo.profile }
    }

    private fun save(p: Profile) {
        profile = p
        storage?.write(ProfileJson.write(p))
    }

    private var seq = 0
    private fun newId(): String = "op-${today}-${profile.ops.size}-${seq++}"

    /** Трата: сумма и счёт обязательны, остальное — по желанию. */
    fun addSpend(amount: Kop, account: String, category: String, note: String, date: Date = today) {
        if (amount <= 0) return
        save(profile.copy(ops = profile.ops + Op(newId(), date, -amount, account, category, note.ifBlank { category })))
    }

    fun addIncome(amount: Kop, account: String, note: String, date: Date = today) {
        if (amount <= 0) return
        save(profile.copy(ops = profile.ops + Op(newId(), date, amount, account, "Доход", note.ifBlank { "Доход" })))
    }

    /**
     * Сверка остатков (FIN-RECONCILE, первая версия): разница со своим счётом — трата «Без категории»
     * в текущей части (если денег меньше) или доход (если больше). Накопления и кредитки — без влияния на жизнь.
     */
    fun reconcile(actual: Map<String, Kop>, now: Now) {
        val adds = ArrayList<Op>()
        for ((name, value) in actual) {
            val calc = now.accounts.firstOrNull { it.name == name }?.balance ?: continue
            val diff = value - calc
            if (diff == 0L) continue
            val own = now.accounts.first { it.name == name }.kind == Account.Kind.OWN
            val cat = if (!own) "Сверка" else if (diff < 0) "Без категории" else "Доход"
            adds += Op(newId(), today, diff, name, cat, "Разница при сверке")
        }
        save(profile.copy(ops = profile.ops + adds))
    }

    fun saveGoal(g: Goal) = save(profile.copy(goals = if (profile.goals.any { it.id == g.id }) profile.goals.map { if (it.id == g.id) g else it } else profile.goals + g))
    fun deleteGoal(id: String) = save(profile.copy(goals = profile.goals.filterNot { it.id == id }))

    fun tipSeen(id: String) = save(profile.copy(tipsSeen = profile.tipsSeen + id))

    fun deleteOp(id: String) = save(profile.copy(ops = profile.ops.filterNot { it.id == id }))

    fun resetToDemo() = save(Demo.profile)

    /** Свои данные из первого запуска: учебный пример заменяется. */
    fun startOwn(p: Profile) = save(p)

    val realToday: Date get() = clock()
}
