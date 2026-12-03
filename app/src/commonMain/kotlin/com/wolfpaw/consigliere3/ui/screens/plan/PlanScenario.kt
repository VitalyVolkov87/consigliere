package com.wolfpaw.consigliere3.ui.screens.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere3.ui.kit.KitEntryLine
import com.wolfpaw.consigliere3.core.engine.IncomeScenarioKind
import com.wolfpaw.consigliere3.ui.kit.KitIcon
import com.wolfpaw.consigliere3.ui.kit.countWord

/**
 * Вход сценария дохода на «Плане» (`B-123`, решение владельца 29.11): блок с заголовком и кнопкой,
 * а не строка-ссылка.
 *
 * До волны 52 сценарий открывался только из листа «Что будет, если» цветной строкой «Сценарий дохода»:
 * на «Плане» входа не было, а строка читалась как переход в другой раздел.
 *
 * С волны 80 блок это ровно одна строка (решение владельца 30.11, `B-197`): значок, название и кнопка.
 * Подпись «Потеря работы, снижение на время, повышение» с экрана ушла: виды сценария называет лист,
 * там же стоят чипы «Что проверяем». Без работы подпись остаётся, потому что кнопка ведёт
 * в другой раздел и человек должен знать почему.
 *
 * Своего расчёта у блока нет: он открывает лист
 * [com.wolfpaw.consigliere3.ui.screens.money.IncomeScenarioSheet], а тот считает сценарий
 * на копии профиля тем же движком. Второй математики не появляется.
 */
internal const val SCENARIO_TITLE = "Сценарии"

/**
 * Кнопка входа: то же слово, что у «Уведомлений банка» и предупреждений на «Деньгах».
 * Один вид у всех входов в лист (решение владельца 30.11: похожее выглядит одинаково, `B-207`).
 */
internal const val SCENARIO_BUTTON = "Открыть"

/** Кнопка без работы: ведёт в «Данные», где заводится работа. */
internal const val SCENARIO_SETUP_BUTTON = "Завести работу"

/**
 * Хвост строки: сколько видов сценария можно проверить. Раньше это называла подпись на две строки,
 * теперь одно слово рядом с названием, как счётчик у уведомлений и предупреждений.
 */
internal fun scenarioTail(count: Int): String =
    count.toString() + " " + countWord(count, "вид", "вида", "видов")

/**
 * Подпись блока без работы: что можно проверить или где взять работу.
 *
 * С работой подписи нет: виды сценария называет лист, а блок остаётся одной строкой.
 */
internal fun scenarioNote(): String = "Сценарий считается по работе. Работа заводится в «Данных»."

/**
 * Подпись под строкой входа: только без работы.
 *
 * С работой под блоком ничего нет (решение владельца 30.11, `B-197`). Без работы кнопка уводит
 * в «Данные», и одна строка объяснения там нужна.
 */
internal fun scenarioNoteInBlock(hasJob: Boolean): String? = if (hasJob) null else scenarioNote()

/** Что услышит диктор: с работой называем виды, без работы дорогу в «Данные». */
internal fun scenarioTalk(hasJob: Boolean): String = scenarioNoteInBlock(hasJob) ?: scenarioNoteForTalk()

/** Обещание сценария словами: те же три вида, что в листе, но без перечисления на экране. */
private fun scenarioNoteForTalk(): String =
    "Потеря работы, снижение на время, повышение. Профиль не меняется ни на копейку."

/**
 * Хвост строки, когда заданы проверки покупок: их число важнее числа видов сценария.
 * Число видно и при выключенном переключателе: иначе непонятно, что именно выключено.
 */
internal fun scenariosTail(checks: Int, kinds: Int): String =
    if (checks > 0) {
        "Проверок: " + checks
    } else {
        kinds.toString() + " " + countWord(kinds, "вид", "вида", "видов")
    }

/**
 * Блок входа: одна строка на «Плане», подпись только без работы.
 *
 * С волны 98 это единственный вход (решение владельца 01.12, `B-212`): проверки покупок и сценарии
 * дохода были двумя инструментами в двух вкладках, теперь один лист и один вход в «Плане».
 * Переключатель тот же, что был на «Деньгах»: им включаются заданные проверки в плане.
 */
@Composable
internal fun PlanScenarioBlock(
    hasJob: Boolean,
    checks: Int,
    checksEnabled: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onSetup: () -> Unit,
) {
    KitEntryLine(
        icon = KitIcon.BARS,
        title = SCENARIO_TITLE,
        button = if (hasJob) SCENARIO_BUTTON else SCENARIO_SETUP_BUTTON,
        onClick = if (hasJob) onOpen else onSetup,
        modifier = Modifier.testTag("plan-scenario"),
        buttonTag = "plan-scenario-open",
        tail = if (hasJob) scenariosTail(checks, IncomeScenarioKind.entries.size) else null,
        check = checksEnabled,
        onCheck = if (hasJob) onToggle else null,
        checkTag = "plan-scenario-check",
        note = scenarioNoteInBlock(hasJob),
        talk = SCENARIO_TITLE + ". " + scenarioTalk(hasJob),
    )
}
