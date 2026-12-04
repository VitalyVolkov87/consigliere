package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.data.draft.DraftPlace

/**
 * Разделы мастера: четыре, как решил владелец 28.11 (`B-75`): «Доходы · Платежи · Долги · Счета».
 *
 * Раздел это то, что «Пропустить» закрывает целиком: пропуск на любом шаге доходов ведёт в платежи,
 * а не на следующий шаг того же раздела. Шаги внутри раздела идут в прежнем порядке, его меняет только
 * владелец.
 */
enum class WizardSection(val title: String, val steps: List<WizardStep>) {
    INCOMES(
        "Доходы",
        listOf(
            WizardStep.INCOMES,
            WizardStep.SCHEDULE,
            WizardStep.SALARY,
            WizardStep.BONUSES,
            WizardStep.PAYDAYS,
            WizardStep.WITHHOLDINGS,
            WizardStep.EXTRA,
        ),
    ),
    DEBTS("Долги", listOf(WizardStep.LOANS)),
    ACCOUNTS("Счета", listOf(WizardStep.ACCOUNTS)),
}

/**
 * Часть раздела, которую считает счётчик в шапке.
 *
 * В макете владельца у доходов две части: основная работа считается «1 из 6»… «6 из 6», а подработка
 * стоит отдельно и подписана «Самозанятость · 1 из 1» (`s1-p10`…`s1-p18`). Поэтому в разделе «Доходы»
 * семь шагов, а счётчик считает шесть и один, а не семь подряд: так на экране не появляется «1 из 7»,
 * которого владелец не просил.
 */
enum class WizardPart(val section: WizardSection, val steps: List<WizardStep>) {
    WORK(
        WizardSection.INCOMES,
        listOf(
            WizardStep.INCOMES,
            WizardStep.SCHEDULE,
            WizardStep.SALARY,
            WizardStep.BONUSES,
            WizardStep.PAYDAYS,
            WizardStep.WITHHOLDINGS,
        ),
    ),
    EXTRA(WizardSection.INCOMES, listOf(WizardStep.EXTRA)),
    DEBTS(WizardSection.DEBTS, listOf(WizardStep.LOANS)),
    ACCOUNTS(WizardSection.ACCOUNTS, listOf(WizardStep.ACCOUNTS)),
}

/** Раздел шага; у итога раздела нет. */
fun WizardStep.section(): WizardSection? =
    WizardSection.entries.firstOrNull { this in it.steps }

/** Часть раздела, которую считает счётчик; у итога её нет. */
fun WizardStep.part(): WizardPart? =
    WizardPart.entries.firstOrNull { this in it.steps }

/**
 * Счётчик шага в шапке: «4 из 10». Считает все шаги мастера подряд.
 *
 * Слова владельца 04.12: «десятый первый шаг, двадцатый первый шаг, у тебя нумерация ебанутая».
 * Прежний счётчик считал шаги внутри части и на каждом разделе начинал с «1 из 1».
 * У итога счётчика нет.
 */
fun WizardStep.counter(): String? {
    if (this == WizardStep.RESULT) return null
    val all = WizardStep.entries.filter { it != WizardStep.RESULT }
    return "${all.indexOf(this) + 1} из ${all.size}"
}

/** Сколько шагов в разделе: по нему рисуется полоса шагов. */
fun WizardSection.count(): Int = steps.size

/**
 * Место в черновике по шагу мастера: раздел по имени и шаг внутри него.
 *
 * Имя раздела, а не номер: перестановка разделов не уведёт человека в чужой. У итога раздела нет,
 * поэтому он хранится плоским номером шага, как писали черновики первой схемы.
 */
fun placeOf(stepIndex: Int): DraftPlace {
    val step = WizardStep.entries[stepIndex.coerceIn(0, WizardStep.entries.lastIndex)]
    val section = step.section() ?: return DraftPlace(section = "", step = step.ordinal)
    return DraftPlace(section = section.name, step = section.steps.indexOf(step))
}

/**
 * Шаг мастера по месту в черновике.
 *
 * Незнакомый раздел (черновик новее приложения или переименованный) начинает мастер сначала.
 * Номер шага больше, чем шагов в разделе, даёт последний шаг раздела: место остаётся в своём разделе.
 */
fun stepOfPlace(place: DraftPlace): Int {
    // Пустой раздел значит черновик первой схемы: там известен только плоский номер шага.
    if (place.section.isBlank()) return place.step.coerceIn(0, WizardStep.RESULT.ordinal)
    // Секция «Платежи» была в черновиках до волны 175. Платёж теперь задаётся Операцией,
    // поэтому старый черновик продолжает с шага кредитов, а не начинает мастер заново.
    if (place.section == "BILLS") return WizardStep.LOANS.ordinal
    val section = WizardSection.entries.firstOrNull { it.name == place.section } ?: return 0
    val step = section.steps.getOrNull(place.step) ?: section.steps.last()
    return step.ordinal
}

/** Шаг, на который ведёт «Пропустить»: первый шаг следующего раздела, а после последнего итог. */
fun skipTarget(step: WizardStep): WizardStep {
    val section = step.section() ?: return WizardStep.RESULT
    return WizardSection.entries.getOrNull(section.ordinal + 1)?.steps?.first() ?: WizardStep.RESULT
}

/**
 * Кнопка нижней панели мастера (`B-185`).
 *
 * В панели стоят только команды: подпись на кнопке короткая (решение владельца 28.11, `B-85`),
 * а полная формулировка и пояснения идут в потоке формы. На низком экране 320 на 640 при 2,0
 * панель с пояснениями занимала почти 240 dp, и «Добавить работу» уходила за границу.
 */
internal enum class WizardFooterButton(val label: String, val tag: String) {
    NEXT("Дальше", "wizard-next"),
    SKIP("Пропустить", "wizard-skip"),
}

/** Что стоит в нижней панели: у итога панели нет, там своя кнопка «Открыть». */
internal fun wizardFooterButtons(step: WizardStep): List<WizardFooterButton> =
    if (step == WizardStep.RESULT) emptyList() else listOf(WizardFooterButton.NEXT, WizardFooterButton.SKIP)

/** Что сделает «Пропустить»: закрывает раздел целиком, а не один шаг. */
internal fun skipNote(section: WizardSection): String = when (section) {
    WizardSection.INCOMES -> "«Пропустить» закроет весь раздел «Доходы», включая подработку."
    else -> "«Пропустить» закроет раздел «" + section.title + "»: в нём один шаг."
}
