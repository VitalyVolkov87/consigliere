package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceUnbound
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.data.UNBOUND_TITLE
import com.wolfpaw.consigliere.ui.screens.data.unboundHint
import com.wolfpaw.consigliere.ui.screens.data.unboundKindsLine
import kotlinx.coroutines.launch

/**
 * Предупреждения месяца лентой (решение владельца 02.12, пункт 6).
 *
 * `[СЛОВА]` «Предупреждение сделай лентой, красный блок с первым сообщением и указанием обзего
 * количества, который свайпается. В каждое можно провалится и выбрать одно из действий».
 *
 * До волны 128 это была одна строка 56 dp с числом: человек видел, сколько дел, но не видел,
 * о чём они. Лента показывает само сообщение, свайп ведёт к следующему, касание открывает
 * страницу дела с действиями.
 *
 * Цвет: сплошная заливка `DangerDeep` и светлый текст. Белый на `Danger` тёмной темы даёт 2,77
 * при пороге 4,5 и не годится, `DangerDeep` даёт 4,59 в тёмной и 7,97 в светлой.
 */

/**
 * Предупреждает только минус, которого не покрывают свои деньги.
 *
 * `[СЛОВА]` владелец 13.12 (`B-527`, вариант Б): «не показывать красное предупреждение, когда свои
 * деньги на счетах покрывают отложенное», красное только когда своих денег меньше отложенного.
 * Свои деньги это остатки свободных счетов и наличных без накоплений и кредитного лимита
 * ([MoneyView.ownMoney]): с защищённого счёта взять нельзя, и покрытием он не считается.
 * Ровно столько же это не «меньше»: красного нет.
 */
internal fun setAsideWarns(setAside: Kop, ownMoney: Kop): Boolean =
    setAside.v < 0L && ownMoney.v < -setAside.v

/**
 * Сколько предупреждений: минус отложенного, не покрытый своими деньгами, одно; каждый счёт
 * с нехваткой своё; записи без счёта ещё одно на все (решение владельца 30.11, `B-156`).
 */
internal fun warnCount(setAside: Kop, ownMoney: Kop, shorts: List<AccountShort>, unbound: FinanceUnbound): Int =
    (if (setAsideWarns(setAside, ownMoney)) 1 else 0) + shorts.size + (if (unbound.empty) 0 else 1)

/** Есть ли о чём предупреждать. */
internal fun warnsExist(setAside: Kop, ownMoney: Kop, shorts: List<AccountShort>, unbound: FinanceUnbound): Boolean =
    warnCount(setAside, ownMoney, shorts, unbound) > 0

/** Название блока: число стоит справа числом, а не словом в названии (решение 01.12, `B-213`). */
internal const val WARN_TITLE: String = "Предупреждения"

/**
 * Блок предупреждений на главном: лента дел или спокойная строка «Доход, нужно, отложено»,
 * когда дел нет. Строка остаётся на месте, меняется только её вид.
 */
@Composable
internal fun MonthWarnBlock(
    cards: List<WarnCard>,
    plan: List<MonthBudget>,
    ym: YearMonth,
    onCard: (WarnCard) -> Unit,
    onSetAside: () -> Unit,
) {
    if (cards.isEmpty()) {
        val view = remember(plan, ym) { setAsideView(plan, ym) }
        if (view != null) SetAsideLine(plan, ym, onSetAside)
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("money-warnings")) {
        val cardWidth = maxWidth
        val state = rememberLazyListState()
        val fling = rememberSnapFlingBehavior(lazyListState = state)
        val scope = rememberCoroutineScope()
        // Карточка занимает всю ширину списка: она показывает одно дело целиком, а не обрывок.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LazyRow(
                state = state,
                flingBehavior = fling,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(cards) { index, card ->
                    WarnCardView(card, index + 1, cards.size, cardWidth, onCard)
                }
            }
            if (cards.size > 1) {
                // Точки это и подсказка «есть ещё», и путь без свайпа: с экранным диктором свайп
                // забирает себе он, а касание точки работает всегда.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(cards.size) { i ->
                        val on = i == state.firstVisibleItemIndex
                        // Точки это указатель, а не кнопки: переключение свайпом, он же работает
                        // и с экранным диктором (двумя пальцами). Кнопка в 6 dp пальцем не попадается,
                        // а зона в 48 dp на каждую точку съедала полосу под лентой впустую.
                        Box(
                            Modifier
                                .padding(4.dp)
                                .size(if (on) 8.dp else 6.dp)
                                .background(if (on) Kit.Accent else Kit.Muted, CircleShape)
                                .testTag("warn-dot-$i"),
                        )
                    }
                }
            }
        }
    }
}

/** Одно дело: значок, название, число, «N из M» и тёмная подложка тревоги. */
@Composable
private fun WarnCardView(card: WarnCard, index: Int, total: Int, width: Dp, onCard: (WarnCard) -> Unit) {
    Column(
        Modifier
            .width(width)
            .background(Kit.DangerDeep, RoundedCornerShape(Kit.Radius))
            .testTag("warn-card-$index")
            .accessibleClick(onClick = { onCard(card) }, description = card.talk + ". Открыть")
            .padding(Kit.Space12),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitIconView(KitIcon.WARN, Kit.OnCobalt, 18.dp)
            KitText(
                card.title,
                Modifier.weight(1f),
                color = Kit.OnCobalt,
                size = KitType.Emphasis,
                weight = FontWeight.Bold,
            )
            if (total > 1) {
                KitText(index.toString() + " из " + total, color = Kit.OnCobalt, size = KitType.Small)
            }
        }
        KitText(card.value, color = Kit.OnCobalt, size = KitType.Body)
    }
}

/**
 * Страница одного дела: причина, числа и действия. Открывается касанием карточки.
 *
 * Действий не больше двух и они разные по весу: первое решает дело, второе объясняет.
 */
@Composable
internal fun WarnPage(
    card: WarnCard,
    plan: List<MonthBudget>,
    ym: YearMonth,
    onTransfer: (AccountShort) -> Unit,
    onSetAside: () -> Unit,
    onAttach: () -> Unit,
    onCardMinPaid: (CardMinConsent) -> Unit = {},
    onCardMinAgree: (CardMinConsent) -> Unit = {},
    onCardMinOpen: (CardMinConsent) -> Unit = {},
    onClose: () -> Unit,
) {
    when (card) {
        is WarnCard.Short -> ExplainSheet(accountShortTitle(card.short), onClose) {
            KitLabel(ACCOUNT_SHORT_WHY)
            AccountShortCardView(card.short, onTransfer)
            KitLabel(ACCOUNT_SHORT_NOTE)
        }
        is WarnCard.NoIncome -> ExplainSheet(card.title, onClose) {
            KitLabel(
                "С этих счетов уходят платежи, а денег на них не поступает: ни дохода, ни переводов. " +
                    "Настройте перевод с другого счёта, и приложение учтёт его в плане: проверка нехватки " +
                    "станет точной.",
            )
            // Каждый счёт со своим месячным платежом и своей кнопкой: перевод настраивается
            // по одному счёту, и список говорит, на какие именно (слова владельца 10.12).
            card.parts.forEach { (short, monthly) ->
                Row(
                    Modifier.fillMaxWidth().testTag("warn-transfer-row-" + short.account.v),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        KitText(short.name, size = KitType.Body, weight = FontWeight.Medium)
                        KitText(
                            if (monthly.v > 0L) rubText(monthly) + " ₽ в месяц"
                            else "не хватает " + rubText(short.missing) + " ₽ к " + shortDay(short.date),
                            color = Kit.Muted,
                            size = KitType.Label,
                        )
                    }
                    KitQuietButton(
                        "Перевод",
                        Modifier.testTag("warn-transfer-setup-" + short.account.v),
                        description = "Настроить перевод на счёт " + short.name,
                    ) {
                        // Сумма перевода та же, что стоит в строке: месячный платёж счёта.
                        // Нехватка это разовое покрытие минуса, а человек настраивает регулярный перевод.
                        onTransfer(if (monthly.v > 0L) short.copy(missing = monthly) else short)
                    }
                }
            }
            KitLabel(
                if (card.parts.size == 1) "Откроется новая запись с готовым переводом: счёт, сумма и дата."
                else "У каждого счёта своя кнопка: откроется новая запись с готовым переводом.",
            )
        }
        is WarnCard.SetAside -> ExplainSheet("Отложенное в минусе", onClose) {
            KitLabel(
                "Обязательные платежи и желаемое отложить больше, чем есть: не хватает " +
                    rubText(Kop(-card.need.v)) + "\u00A0₽.",
            )
            SetAsideLine(plan, ym) { }
            KitButton(
                "Открыть расчёт",
                Modifier.fillMaxWidth().testTag("warn-set-aside-open"),
                fullWidth = true,
            ) { onSetAside() }
        }
        is WarnCard.BelowMin -> ExplainSheet(card.title, onClose) {
            KitLabel(
                monthTitle(card.item.ym.m) + ": свободные траты " + rubText(card.item.life) + " ₽, это ниже " +
                    "минимального остатка на жизнь " + rubText(card.item.min) + " ₽. Не хватает " +
                    rubText(Kop(card.item.min.v - card.item.life.v)) + " ₽. План не перекраивается: " +
                    "уменьшите траты этого месяца, оформите покупку целью или перенесите её.",
            )
        }
        is WarnCard.CardMin -> ExplainSheet(card.title, onClose) {
            KitLabel(
                card.value + ". Если минимум уже погашен в этом месяце, отметьте «Уже оплатил»: платёж " +
                    "снимется из плана. Если платёж нужен, согласитесь на списание или откройте его: там " +
                    "дата переносится, а сумма 0 отменяет платёж месяца.",
            )
            card.item.sourceName?.let { source ->
                KitLabel("Счёт списания: " + source)
            }
            KitButton(
                "Уже оплатил",
                Modifier.fillMaxWidth().testTag("warn-cardmin-paid"),
                fullWidth = true,
            ) {
                onCardMinPaid(card.item)
                onClose()
            }
            KitButton(
                "Согласен",
                Modifier.fillMaxWidth().testTag("warn-cardmin-agree"),
                secondary = true,
                fullWidth = true,
            ) {
                onCardMinAgree(card.item)
                onClose()
            }
            KitButton(
                "Открыть платёж",
                Modifier.fillMaxWidth().testTag("warn-cardmin-open"),
                secondary = true,
                fullWidth = true,
            ) {
                onCardMinOpen(card.item)
                onClose()
            }
        }
        is WarnCard.Grace -> ExplainSheet(card.title, onClose) {
            KitLabel(card.value + ". После этой даты на долг начнут начисляться проценты по ставке карты.")
        }
        is WarnCard.Unbound -> ExplainSheet(UNBOUND_TITLE, onClose) {
            KitLabel(unboundHint())
            KitLabel(unboundKindsLine(card.info.parts))
            KitButton(
                "Привязать",
                Modifier.fillMaxWidth().testTag("warn-attach-open"),
                fullWidth = true,
            ) { onAttach() }
        }
    }
}
