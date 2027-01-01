package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.FinanceEngine
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.themeTitle
import com.wolfpaw.consigliere.ui.screens.data.ChoiceChips
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

// Теги для проверок: числа и кнопка названы отдельно, чтобы тест читал итог, а не весь текст экрана.
private const val TAG_ROOT = "wizard-result"
private const val TAG_TITLE = "wizard-result-title"
private const val TAG_LEFT_LABEL = "wizard-result-left-label"
private const val TAG_LEFT = "wizard-result-left"
private const val TAG_NEXT_INCOME = "wizard-result-next-income"
private const val TAG_NO_INCOME = "wizard-result-no-income"
private const val TAG_CARD_CLOSE = "wizard-result-card-close"
private const val TAG_THIN = "wizard-result-thin-month"
private const val TAG_LEVEL = "wizard-result-level"
private const val TAG_OBLIGATIONS = "wizard-result-obligations"
private const val TAG_SHORTAGE = "wizard-result-shortage"
private const val TAG_OVER = "wizard-result-over"
private const val TAG_GAPS = "wizard-result-gaps"
private const val TAG_TAIL = "wizard-result-tail"
private const val TAG_OPEN = "wizard-result-open"

/**
 * Итог мастера, экран 1.22 (`docs/spec/wizard.md` раздел 5).
 *
 * Пять чисел первого запуска: сколько можно потратить до конца текущей части, когда придут следующие деньги,
 * когда закроется кредитка, какой месяц тонкий, сколько в месяц на жизнь и сколько забирают обязательные платежи.
 *
 * Второго расчёта здесь нет: один снимок [FinanceEngine.calculate] по профилю и дате, а все числа и строки
 * итога приходят из [WizardResultModel]. Поэтому собранный мастер и открытые «Деньги» показывают одно и то же
 * до копейки: это и есть приёмка мастера. Превышение бюджета месяца показывается отдельно от нуля.
 *
 * Пустых строк и прочерков нет: если карты с долгом нет, строки про кредитку не будет; если нет узкого месяца,
 * не будет строки про тонкий. Нет доходов: вместо даты следующей выплаты стоит честная фраза, что план посчитан
 * по расходам (там же раздел 6, случай «Нет доходов»).
 *
 * Кнопка одна, «Открыть» (замечание 1.22): она пишет профиль, пояснений на ней нет.
 *
 * Вопрос о теме живёт здесь же, внутри итога, а не отдельным шагом (решение владельца 29.11, `B-142`):
 * вопрос виден один раз перед «Открыть», ответ попадает в черновик сразу, а в профиль по кнопке.
 * Тёмная стоит первой, потому что она по умолчанию у профиля без поля темы.
 */
@Composable
fun WizardResult(
    profile: Profile,
    asOf: Date,
    theme: ThemeKind,
    onTheme: (ThemeKind) -> Unit,
    alignMoney: Boolean,
    onAlignMoney: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    // Один снимок на экран: тот же FinanceEngine считает и «Деньги» после «Открыть».
    val snapshot = wizardSnapshot(profile, asOf) { FinanceBook.calculate(profile, asOf).overview }
    if (snapshot == null) return
    val model = remember(snapshot, asOf) { wizardResultModel(snapshot, asOf) }

    Column(Modifier.fillMaxSize().padding(horizontal = Kit.ScreenPad).testTag(TAG_ROOT)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (model != null) ReadyBadge()
            val headline = if (model != null) "Всё готово" else "Уточните данные"
            KitText(
                headline,
                Modifier.testTag(TAG_TITLE).semantics { contentDescription = headline },
                color = Kit.Text,
                size = KitType.Big,
                weight = FontWeight.ExtraBold,
            )

            if (model == null) {
                val issue = snapshot.gaps.firstOrNull { it.blocking }
                val link = issue?.let { com.wolfpaw.consigliere.ui.screens.data.issueLink(profile, it) }
                WizardNote(
                    (link?.let { it.label + ". " + it.hint } ?: "Проверьте суммы и даты.") + " Вернитесь на шаг назад. Введённые данные сохранятся.",
                    Modifier.testTag(TAG_GAPS),
                    color = Kit.Warn,
                )
            } else {
                // 1. Главная строка: сколько можно потратить до ближайшего прихода.
                val until = dayWords(model.until)
                val label = "До $until можно потратить"
                KitCard {
                    KitLabel(label, Modifier.testTag(TAG_LEFT_LABEL))
                    KitText(
                        rubText(model.spendable) + "\u00A0₽",
                        Modifier
                            .testTag(TAG_LEFT)
                            .semantics { contentDescription = "$label: " + rubText(model.spendable) + " рублей" },
                        color = if (model.over.v > 0L) Kit.Danger else Kit.Text,
                        size = KitType.Number,
                        weight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                    if (model.over.v > 0L) {
                        WizardNote(
                            "Превышение " + rubText(model.over) + "\u00A0₽",
                            Modifier.testTag(TAG_OVER),
                            color = Kit.Danger,
                        )
                    }
                }

                // 2, 3, 4: что будет дальше. Строка выводится только тогда, когда её есть чем заполнить.
                val closeText = model.cardClose?.let { monthTitle(it.m) + " " + it.y }
                val thinText = model.thinMonth?.let { monthTitle(it.ym.m) + " · откладываем заранее" }
                KitCard {
                    val next = model.nextMoney
                    if (next != null) {
                        ResultRow(
                            label = "Следующие деньги",
                            value = dayWords(next.date) + " · " +
                                next.title.replaceFirstChar { it.lowercase() } + " " +
                                rubText(next.amount) + "\u00A0₽",
                            tag = TAG_NEXT_INCOME,
                        )
                    } else {
                        WizardNote(
                            if (model.hasAnyIncome) {
                                "Доходов впереди нет: план посчитан по расходам."
                            } else {
                                "Доходов пока нет: план посчитан по расходам."
                            },
                            Modifier.testTag(TAG_NO_INCOME),
                        )
                    }
                    if (closeText != null) ResultRow("Кредитка закроется", closeText, TAG_CARD_CLOSE)
                    if (thinText != null) ResultRow("Тонкий месяц", thinText, TAG_THIN)
                }

                // 5: два числа месяца, в котором живёт человек. Свободные траты это остаток
                // бюджета месяца (row.left), обязательства это его платежи (row.payments).
                KitCard {
                    ResultRow("Свободные траты на месяц", rubText(model.monthLeft) + "\u00A0₽", TAG_LEVEL)
                    if (model.monthPayments.v > 0L) {
                        ResultRow(
                            "Уйдёт по обязательствам",
                            rubText(model.monthPayments) + "\u00A0₽",
                            TAG_OBLIGATIONS,
                            valueColor = Kit.Warn,
                        )
                    }
                    if (model.shortage.v > 0L) {
                        WizardNote(
                            "Не хватает " + rubText(model.shortage) +
                                "\u00A0₽: даже при нулевых тратах обязательные платежи не покрываются.",
                            Modifier.testTag(TAG_SHORTAGE),
                            color = Kit.Warn,
                        )
                    }
                }
            }

            KitLabel(
                "Остальное · цели, вложения, подушку · можно настроить потом во вкладке «Цели».",
                Modifier.testTag(TAG_TAIL),
            )

            // Выбор владельца 20.12 (B-677): выравнивать деньги по месяцам или тратить остаток месяца.
            // Ответ пишется в черновик сразу, поэтому итоговое число над карточкой меняется тут же.
            KitCard {
                KitTitle("Выравнивать деньги")
                WizardNote(
                    if (alignMoney) {
                        "Да: свободные траты одинаковые, жирный месяц откладывает запас на тонкие."
                    } else {
                        "Нет: каждый месяц тратит свой остаток после обязательных платежей, суммы следуют за доходом."
                    },
                )
                ChoiceChips(
                    options = listOf(true, false),
                    selected = alignMoney,
                    label = { if (it) "Да" else "Нет" },
                    tag = { if (it) "wizard-align-yes" else "wizard-align-no" },
                    onPick = onAlignMoney,
                )
            }

            // Вопрос о теме: тёмная стоит первой, она и по умолчанию (`B-142`). Ответ пишется сразу
            // в черновик, поэтому закрытый мастер и выбранная тема не разойдутся.
            KitCard {
                KitTitle("Тема")
                WizardNote("Приложение откроется в этой теме. Поменять можно потом в «Данных», карточка «Тема».")
                ChoiceChips(
                    options = wizardThemeChoices(),
                    selected = theme,
                    label = { themeTitle(it) },
                    tag = { "wizard-theme-" + it },
                    onPick = onTheme,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        // Ширину задаёт только fullWidth: модификатор вызывающего KitButton не растягивает.
        KitButton("Открыть", Modifier.testTag(TAG_OPEN), fullWidth = true, enabled = model != null, onClick = onOpen)
        Spacer(Modifier.height(12.dp))
    }
}

/** Знак готовности: круг с галочкой, как в макете. Числа не изображает, поэтому без тега. */
@Composable
private fun ReadyBadge() {
    Box(
        Modifier
            .size(56.dp)
            .background(Kit.Green.copy(alpha = 0.16f), CircleShape)
            .semantics { contentDescription = "Мастер пройден" },
        contentAlignment = Alignment.Center,
    ) {
        KitIconView(KitIcon.CHECK, Kit.Green, 30.dp, stroke = 2.6f)
    }
}

/**
 * Строка «подпись и значение» для итога: число справа, тег и озвучка на всей строке.
 *
 * Длинная пара встаёт в две строки: подпись сверху, значение под ней во всю ширину. Иначе значение
 * забирало всю ширину, и подпись «Следующие деньги» ломалась на три строки («Следующ / ие / деньги»,
 * снимок `w49-03`). При крупном шрифте в две строки встаёт всё: разорванное число не прочитать.
 */
@Composable
private fun ResultRow(label: String, value: String, tag: String, valueColor: Color = Kit.Text) {
    val big = fontStepOf(LocalDensity.current.fontScale).isBig
    val description = "$label: $value"
    val base = Modifier.fillMaxWidth().testTag(tag).semantics { contentDescription = description }
    if (big || resultRowStacks(label, value)) {
        Column(base.padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            KitLabel(label)
            KitText(value, color = valueColor, size = KitType.Title, weight = FontWeight.Medium, maxLines = 3)
        }
    } else {
        Row(base.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            KitLabel(label, Modifier.weight(1f))
            KitText(value, color = valueColor, size = KitType.Emphasis, weight = FontWeight.Medium, maxLines = 2)
        }
    }
}

/**
 * Помещается ли подпись и значение в одну строку. Считается по длине пары, а не по ширине экрана:
 * измерить текст в общем коде нечем, а ошибка видна глазами. 34 знака это строка итога на 411 dp
 * при шрифте 1,0 с запасом: «В месяц на жизнь» и «50 000 ₽» дают 23 знака и стоят в одну строку,
 * «Следующие деньги» и «10 декабря · зарплата за ноябрь 14 376 ₽» дают 55 и встают в две.
 */
internal fun resultRowStacks(label: String, value: String): Boolean = label.length + value.length > 34

/** Дата без года: «24 ноября». Часть месяца всегда внутри своего месяца, год в подписи лишний. */
private fun dayWords(d: Date): String = "${d.d} ${monthWord(d.m)}"

/** При смене исходных данных прежний результат нельзя даже на один кадр показать как новый. */
@Composable
internal fun wizardSnapshot(
    profile: Profile,
    asOf: Date,
    calculate: () -> com.wolfpaw.consigliere.core.finance.FinanceSnapshot,
): com.wolfpaw.consigliere.core.finance.FinanceSnapshot? = androidx.compose.runtime.key(profile, asOf) {
    val result = androidx.compose.runtime.produceState<Result<com.wolfpaw.consigliere.core.finance.FinanceSnapshot>?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { calculate() }
        }
    }.value
    if (result == null) WizardNote("Считаем план…")
    else if (result.isFailure) WizardNote("Проверьте даты и суммы на предыдущих шагах.")
    result?.getOrNull()
}
