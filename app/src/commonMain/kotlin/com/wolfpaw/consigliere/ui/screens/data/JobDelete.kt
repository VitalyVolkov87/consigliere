package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Удаление работы (4.02, раздел 5 «Данных»): работа с выплатами в будущем или с записями не удаляется,
 * её закрывают датой. Отсутствие даты окончания само по себе не запрет: если работа уже ничего не платит,
 * удалить её можно.
 *
 * Здесь нет своей арифметики: будущие выплаты берутся из того же снимка, что лента «Денег»,
 * и проверяются только строки с деньгами. Нулевая выплата деньгами не считается.
 */
internal fun hasFuturePayout(snapshot: FinanceSnapshot?, job: Job): Boolean {
    // Без расчёта удаление не разрешаем: молча потерять будущие выплаты хуже, чем попросить подождать.
    if (snapshot == null) return true
    // Неполный снимок не доказывает, что выплат нет: тоже просим подождать.
    if (snapshot.blocked) return true
    return snapshot.salaryPayments.any {
        it.jobId == job.id.v && it.date > snapshot.asOf && it.amount.v > 0L
    }
}

/**
 * Ссылка выплаты относится к работе: `salary:<работа>:2026-11`, `advance:<работа>:2026-11`,
 * `vacation:<работа>:2026-11-23`, `sick:<работа>:2026-11-10`, `bonus:<работа>:2026-12-20:<премия>`.
 */
internal fun refOfJob(ref: String, job: JobId): Boolean {
    val parts = ref.split(":")
    if (parts.size < 2) return false
    if (parts[1] != job.v) return false
    return parts[0] == "salary" || parts[0] == "advance" || parts[0] == "vacation" ||
        parts[0] == "sick" || parts[0] == "bonus"
}

/** Записи работы: выплаты, отпуска и больничные, отмеченные фактом. Их нельзя стереть вместе с работой. */
internal fun jobRecordCount(profile: Profile, job: Job): Int =
    profile.facts.count { refOfJob(it.ref, job.id) }

/**
 * Причина, по которой работу нельзя удалить, или null: тогда показывается вопрос об удалении.
 * [futurePayout] считается [hasFuturePayout] по тому же расчёту, что план.
 */
internal fun jobDeleteBlocker(profile: Profile, job: Job, futurePayout: Boolean): String? {
    val records = jobRecordCount(profile, job)
    if (records > 0) {
        return "У работы «" + job.name + "» есть записи: " + records +
            ". Удалять их вместе с работой нельзя: поставьте дату окончания, и записи останутся."
    }
    if (futurePayout) {
        return "У работы «" + job.name + "» есть выплаты в будущем. Удалять её нельзя: поставьте дату окончания, " +
            "и план перестанет её считать, а прошлые выплаты останутся."
    }
    return null
}
