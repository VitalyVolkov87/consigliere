package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceRemainderReason
import com.wolfpaw.consigliere.core.finance.financeRemainderReason
import com.wolfpaw.consigliere.core.model.FixedSide
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.RemainderPolicy
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Слова политики остатка месяца (FIN-REMAINDER). Чисел здесь нет: остаток и долг считает ядро,
 * а это только подписи к готовым числам, поэтому второй расчёт не появляется.
 */

/** Строка настройки в «Данных»: что делать с остатком месяца. */
internal fun remainderPolicyLabel(policy: RemainderPolicy): String = when (policy) {
    RemainderPolicy.NONE -> "ничего"
    RemainderPolicy.PREPAY -> "в досрочку"
    RemainderPolicy.SAVINGS -> "в накопления"
}

/** Выбор в листе: название варианта без предлога «в». */
internal fun remainderChoiceLabel(policy: RemainderPolicy): String = when (policy) {
    RemainderPolicy.NONE -> "Ничего"
    RemainderPolicy.PREPAY -> "В досрочку"
    RemainderPolicy.SAVINGS -> "В накопления"
}

/** Что произойдёт словами: одна строка под настройкой. [prepayDay] это день регулярной досрочки из настроек. */
/**
 * Куда уходят накопления словами (решение владельца 01.12, `B-211`).
 *
 * Правило одно с расчётом: свой выбор сильнее, иначе зарплатная карта, иначе счёт с галочкой.
 * Подпись называет счёт, чтобы человек видел, куда именно уйдут деньги.
 */
internal fun savingsTargetHint(profile: com.wolfpaw.consigliere.core.model.Profile): String {
    val chosen = profile.savingsAccount?.let { id -> profile.accounts.firstOrNull { it.id == id } }
    if (chosen != null) return "Копим на «" + chosen.name + "»: выбрано вручную."
    val salary = profile.jobs.firstOrNull()?.account?.let { id -> profile.accounts.firstOrNull { it.id == id } }
    if (salary != null) return "По умолчанию копим на зарплатную карту «" + salary.name + "»."
    val sack = profile.accounts.firstOrNull { it.savings }
    if (sack != null) return "По умолчанию копим на счёт с галочкой накоплений «" + sack.name + "»."
    return "Счёт для накоплений можно выбрать ниже: по умолчанию копим на первый свободный."
}

internal fun remainderPolicyHint(policy: RemainderPolicy, prepayDay: Int = 20): String = when (policy) {
    RemainderPolicy.NONE -> "Остаток остаётся на счёте: его можно потратить или отложить самому."
    RemainderPolicy.PREPAY -> "Остаток каждого месяца уходит в досрочку " + prepayDayText(prepayDay) + ", по порядку долгов."
    RemainderPolicy.SAVINGS -> "Остаток каждого месяца переводится на счёт накоплений: оттуда деньги идут на подушку и цели."
}

/**
 * Что произойдёт с учётом фиксированной стороны. Слова владельца 04.12: важно не только куда,
 * но и что держится ровным. Если фиксирована досрочка, остатка на политику не остаётся,
 * и обещать «уйдёт в накопления» нельзя.
 */
internal fun remainderOutcomeHint(policy: RemainderPolicy, side: FixedSide, prepayDay: Int = 20): String =
    if (side == FixedSide.PREPAY && policy != RemainderPolicy.NONE) {
        when (policy) {
            RemainderPolicy.PREPAY ->
                "Досрочка идёт своей суммой, на жизнь остаётся всё остальное. Политика остатка не применяется."
            RemainderPolicy.SAVINGS ->
                "Досрочка идёт своей суммой, на жизнь остаётся всё остальное. В накопления остаток не уходит."
            RemainderPolicy.NONE -> remainderPolicyHint(policy, prepayDay)
        }
    } else {
        remainderPolicyHint(policy, prepayDay)
    }

/** Почему политика не работает. Причина называется словами, а не молчанием. */
internal fun remainderReasonText(reason: FinanceRemainderReason): String = when (reason) {
    FinanceRemainderReason.NO_LEVEL -> "Сначала задайте сумму на жизнь: от неё считается остаток."
    FinanceRemainderReason.NO_SAVINGS_ACCOUNT ->
        "Остатку нужно, куда идти: отметьте счёт накоплений в рублях."
    FinanceRemainderReason.NO_SOURCE_ACCOUNT -> "Отметьте свободный счёт в рублях: с него пойдёт перевод."
    FinanceRemainderReason.NO_DEBT -> "Долгов нет: досрочить нечего."
}

/**
 * Причина, которую лист остатка показывает для выбранного варианта: она относится только к
 * сохранённой политике профиля, а не к ещё не сохранённому выбору в листе. Правило то же,
 * что у чистого ядра, второй расчёт здесь не появляется.
 */
internal fun remainderSheetReason(profile: Profile, choice: RemainderPolicy): FinanceRemainderReason? =
    if (choice == profile.remainderPolicy) financeRemainderReason(profile) else null

/** Подпись под настройкой: причина, если политика не работает, иначе что она сделает. */
internal fun remainderHint(policy: RemainderPolicy, reason: FinanceRemainderReason?, prepayDay: Int = 20): String =
    if (reason != null) remainderReasonText(reason) else remainderPolicyHint(policy, prepayDay)

/**
 * Строка листа досрочки: «Чтобы сохранить на жизнь 50 000,00 ₽, в досрочку можно 30 000 ₽».
 *
 * [free] это остаток месяца по расчёту, [debt] остаток долга: больше долга досрочка не бывает.
 * Отрицательный или нулевой остаток говорит словами, что свободных денег нет: минус досрочкой не бывает.
 */
internal fun prepayRoomText(level: Kop, free: Kop, debt: Kop): String = when {
    debt.v <= 0L -> "Долгов нет: досрочить нечего."
    free.v <= 0L -> "Свободных денег на досрочку нет: сумма на жизнь и обязательства забирают всё."
    else -> "Чтобы сохранить на жизнь " + rubText(level) + "\u00A0₽, в досрочку можно " + rubText(Kop(minOf(free.v, debt.v))) + "\u00A0₽."
}

/**
 * Уточнение к строке досрочки, когда остаток уже занят настройкой: иначе человек прочитал бы
 * «можно 30 000» и отдал бы те же деньги второй раз.
 */
internal fun prepayRoomNote(policy: RemainderPolicy): String? = when (policy) {
    RemainderPolicy.SAVINGS -> "По настройке этот остаток уже уходит в накопления."
    RemainderPolicy.PREPAY -> "По настройке этот остаток уже уходит в досрочку."
    RemainderPolicy.NONE -> null
}
