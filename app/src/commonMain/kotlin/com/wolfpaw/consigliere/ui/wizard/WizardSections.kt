package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.data.draft.DraftJobKind
import com.wolfpaw.consigliere.data.draft.DraftPlace
import com.wolfpaw.consigliere.data.draft.WizardDraft

/**
 * Разделы мастера: три, как решил владелец 28.11 (`B-75`): «Доходы · Долги · Счета».
 *
 * Раздел это то, что «Пропустить» закрывает целиком. Шаги внутри раздела идут в прежнем порядке,
 * его меняет только владелец. Платежей в разделах нет: платёж задаётся Операцией.
 */
enum class WizardSection(val title: String) {
    INCOMES("Доходы"),
    DEBTS("Долги"),
    ACCOUNTS("Счета"),
}

/**
 * Главный маршрут мастера: список источников дохода, счета, долги и итог.
 *
 * Слова владельца 12.12 (`B-516`): каждая работа идёт своей веткой, после ветки человек возвращается
 * к списку источников. Поэтому графика, оклада, премий, дат выплат и листка в общем потоке больше нет:
 * они живут в ветке типа. Главный маршрут стал коротким, и «Пропустить» на списке закрывает доходы
 * целиком, а не пять пустых экранов.
 */
val MAIN_ROUTE: List<WizardStep> = listOf(
    WizardStep.INCOMES,
    WizardStep.ACCOUNTS,
    WizardStep.LOANS,
    WizardStep.RESULT,
)

/**
 * Ветка типа: шаги одной работы или одного источника дохода.
 *
 * Трудовой договор проходит свой табель целиком: график, оклад, премии, даты выплат и листок.
 * Почасовая не спрашивает оклад и премии, зато спрашивает ставку; расчётный листок у неё есть,
 * потому что часы и налог считаются так же. Сдельная, ГПХ, самозанятость, ИП, авторские, аренда
 * и пособие спрашивают сумму с днём и отдельным шагом ставку налога (`B-530`). Пенсия спрашивает
 * сумму, день, вид и счёт, налога у неё нет.
 *
 * Порядок шагов ветки задан здесь, а не в экране: по нему считает счётчик «Шаг 2 из 6», по нему
 * «Дальше» и «Назад» ходят, и по нему черновик помнит место.
 */
fun branchRoute(kind: DraftJobKind): List<WizardStep> = when (kind) {
    DraftJobKind.EMPLOYMENT -> listOf(
        WizardStep.KIND,
        WizardStep.SCHEDULE,
        WizardStep.SALARY,
        WizardStep.BONUSES,
        WizardStep.PAYDAYS,
        WizardStep.WITHHOLDINGS,
    )

    DraftJobKind.HOURLY -> listOf(
        WizardStep.KIND,
        WizardStep.RATE,
        WizardStep.SCHEDULE,
        WizardStep.PAYDAYS,
        WizardStep.WITHHOLDINGS,
    )

    DraftJobKind.PENSION -> listOf(WizardStep.KIND, WizardStep.PENSION)

    // Сдельная, ГПХ, самозанятость, ИП, авторские, аренда и пособие: тип, сумма с днём, ставка налога.
    // Ставка стоит своим шагом с подсказкой по виду (`B-530`, ответ владельца 13.12, вариант В).
    else -> listOf(WizardStep.KIND, WizardStep.INCOME, WizardStep.TAX)
}

/** Шаг принадлежит ветке, а не главному маршруту: по нему решается, куда ведёт «Готово». */
fun WizardStep.isBranchStep(): Boolean = this !in MAIN_ROUTE

/** Раздел шага; у итога раздела нет. Все шаги ветки спрашивают доход, поэтому стоят в «Доходах». */
fun WizardStep.section(): WizardSection? = when (this) {
    WizardStep.RESULT -> null
    WizardStep.LOANS -> WizardSection.DEBTS
    WizardStep.ACCOUNTS -> WizardSection.ACCOUNTS
    else -> WizardSection.INCOMES
}

/** Шаги раздела в главном маршруте: по ним считается место в черновике и полоса шагов. */
fun WizardSection.mainSteps(): List<WizardStep> = MAIN_ROUTE.filter { it.section() == this }

/**
 * Место в мастере одной строкой: «Шаг N из M».
 *
 * Считает шаги текущего маршрута, а не всего перечня: в главном маршруте три шага до итога,
 * в ветке трудового договора шесть. У итога счётчика нет.
 */
fun counterOf(route: List<WizardStep>, step: WizardStep): String? {
    if (step == WizardStep.RESULT) return null
    val index = route.indexOf(step)
    if (index < 0) return null
    val counted = route.count { it != WizardStep.RESULT }
    return "${index + 1} из $counted"
}

/** Приставка места внутри ветки: в черновике оно пишется «JOB<номер работы>». */
private const val BRANCH_PLACE_PREFIX = "JOB"

/**
 * Место в черновике по номеру шага текущего маршрута.
 *
 * В ветке пишется приставка и номер работы, в главном маршруте раздел и шаг внутри раздела: раздел
 * переживает перестановку шагов, а номер работы переживает добавление новой работы в список. У итога
 * раздела нет, поэтому он хранится плоским номером, как писали черновики первой схемы.
 */
fun placeOf(route: List<WizardStep>, index: Int, branchAt: Int?): DraftPlace {
    if (branchAt != null) return DraftPlace(BRANCH_PLACE_PREFIX + branchAt, index.coerceIn(0, route.lastIndex))
    val step = route.getOrElse(index) { WizardStep.RESULT }
    val section = step.section() ?: return DraftPlace(section = "", step = step.ordinal)
    return DraftPlace(section = section.name, step = section.mainSteps().indexOf(step).coerceAtLeast(0))
}

/** Номер работы, в ветке которой стоит человек; null значит главный маршрут. */
fun branchOfPlace(place: DraftPlace): Int? =
    place.section.removePrefix(BRANCH_PLACE_PREFIX).toIntOrNull()
        ?.takeIf { place.section.startsWith(BRANCH_PLACE_PREFIX) }

/** Место в мастере после чтения черновика: ветка и номер шага в ней. */
data class RestoredPlace(val branchAt: Int?, val step: Int)

/**
 * Где человек остановился: ветка работы и номер шага в её маршруте.
 *
 * Черновик 13 и старше писал место разделом и шагом внутри раздела, где шаги графика и оклада были
 * плоскими. Такой черновик продолжается в ветке первой работы с табелем на том же по смыслу шаге:
 * человек не теряет ввод и не начинает мастер заново. Номер работы и шаг за границей ветки
 * возвращают к списку источников, а незнакомый раздел начинает мастер сначала.
 */
fun restorePlace(place: DraftPlace, draft: WizardDraft): RestoredPlace {
    val branchAt = branchOfPlace(place)
    if (branchAt != null && branchAt in draft.jobs.indices) {
        val route = branchRoute(draft.jobs[branchAt].kind)
        return RestoredPlace(branchAt, place.step.coerceIn(0, route.lastIndex))
    }
    return mainPlaceOf(place, draft)
}

/**
 * Место в главном маршруте по месту черновика.
 *
 * Числа 1..9 в пустом разделе это плоские номера первой схемы: 0 список, 1..5 графика и оклад,
 * 6 счета, 7 подработка, 8 кредиты, 9 итог. Раздел «Платежи» был в черновиках до волны 175,
 * его место теперь у кредитов. Подработка стала списком источников: её карточки видны там же.
 * Если прежний шаг был шагом работы, черновик продолжается в ветке первой работы с табелем.
 */
private fun mainPlaceOf(place: DraftPlace, draft: WizardDraft): RestoredPlace {
    fun at(step: WizardStep): RestoredPlace = RestoredPlace(branchAt = null, step = MAIN_ROUTE.indexOf(step))
    if (place.section.isBlank()) {
        return when {
            place.step == WizardStep.RESULT.ordinal || place.step == 9 -> at(WizardStep.RESULT)
            place.step == 8 -> at(WizardStep.LOANS)
            place.step == 6 -> at(WizardStep.ACCOUNTS)
            place.step in 1..5 -> branchOfFirstTabled(draft, place.step) ?: at(WizardStep.INCOMES)
            else -> at(WizardStep.INCOMES)
        }
    }
    return when (place.section) {
        WizardSection.ACCOUNTS.name -> at(WizardStep.ACCOUNTS)
        WizardSection.DEBTS.name, "BILLS" -> at(WizardStep.LOANS)
        WizardSection.INCOMES.name -> when (place.step) {
            in 1..5 -> branchOfFirstTabled(draft, place.step) ?: at(WizardStep.INCOMES)
            else -> at(WizardStep.INCOMES)
        }
        else -> at(WizardStep.INCOMES)
    }
}

/** Ветка первой работы с табелем и номер шага в ней по прежнему плоскому номеру. */
private fun branchOfFirstTabled(draft: WizardDraft, oldStep: Int): RestoredPlace? {
    val flat = when (oldStep) {
        1 -> WizardStep.SCHEDULE
        2 -> WizardStep.SALARY
        3 -> WizardStep.BONUSES
        4 -> WizardStep.PAYDAYS
        5 -> WizardStep.WITHHOLDINGS
        else -> return null
    }
    val at = draft.jobs.indexOfFirst { it.kind.hasTable }
    if (at < 0) return null
    val route = branchRoute(draft.jobs[at].kind)
    val step = route.indexOf(flat)
    if (step < 0) return null
    return RestoredPlace(at, step)
}

/**
 * «Пропустить» в главном маршруте: следующий шаг маршрута, после кредитов итог.
 * В ветке пропуск закрывает ветку и ведёт к списку источников, им управляет мастер.
 */
fun skipTarget(step: WizardStep): WizardStep {
    val at = MAIN_ROUTE.indexOf(step)
    if (at < 0) return WizardStep.RESULT
    return MAIN_ROUTE.getOrNull(at + 1) ?: WizardStep.RESULT
}

/**
 * Полная формулировка «Пропустить»: в ветке закрывается ветка работы, в главном маршруте раздел.
 * Подпись на кнопке короткая (решение владельца 28.11, `B-85`).
 */
internal fun skipNote(step: WizardStep): String = when {
    step.isBranchStep() ->
        "«Пропустить» закроет ветку этого источника: введённое останется, вы вернётесь к списку источников дохода."

    step.section() == WizardSection.INCOMES ->
        "«Пропустить» закроет весь раздел «Доходы»: работы и доходы в план не попадут."

    else -> "«Пропустить» закроет раздел «" + (step.section()?.title.orEmpty()) + "»: в нём один шаг."
}

/**
 * Кнопка нижней панели мастера (`B-185`).
 *
 * В панели стоят только команды: подпись на кнопке короткая (решение владельца 28.11, `B-85`),
 * а полная формулировка и пояснения идут в потоке формы. «Готово» закрывает ветку и возвращает
 * к списку источников (слова владельца 12.12, `B-516`): на последнем шаге ветки второй кнопки нет,
 * потому что «Пропустить» и «Дальше» сделали бы то же самое.
 */
internal enum class WizardFooterButton(val label: String, val tag: String) {
    NEXT("Дальше", "wizard-next"),
    DONE("Готово", "wizard-done"),
    SKIP("Пропустить", "wizard-skip"),
}

/** Что стоит в нижней панели: у итога панели нет, у последнего шага ветки одна кнопка «Готово». */
internal fun wizardFooterButtons(step: WizardStep, lastInBranch: Boolean = false): List<WizardFooterButton> = when {
    step == WizardStep.RESULT -> emptyList()
    lastInBranch -> listOf(WizardFooterButton.DONE)
    else -> listOf(WizardFooterButton.NEXT, WizardFooterButton.SKIP)
}
