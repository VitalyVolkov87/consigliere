package com.wolfpaw.consigliere.ui.screens.money

/**
 * Блоки главного экрана в порядке показа (решение владельца 02.12, пункт 2, ответ «А сейчас»).
 *
 * Пустой блок не попадает в список вообще. До этой правки блок оставался элементом `LazyColumn`
 * нулевой высоты, а `spacedBy` давал просвет и до него, и после: между уведомлениями и
 * предупреждениями человек видел 20 dp вместо 10, а между предупреждениями и лентой 32 вместо 10.
 *
 * Состав считается до списка, а не внутри композабла: так «пустой блок в списке» ловится тестом,
 * а не глазами на телефоне. Второго списка блоков нет: главный экран рисует ровно этот порядок.
 */
internal enum class MoneyBlock { METRICS, SPEND, WARN, TIPS, LEVEL, CONFIRM, FEED }

/**
 * Что видно на главном при таком состоянии месяца.
 *
 * [spend] значит «есть записанные траты периода»: карточка «Куда ушёл период» без строк это шум.
 * [tips] значит «есть о чём подсказать»: в демо и по событиям месяца.
 * [level] значит «жизнь выше расчёта и нехватки нет»: иначе предлагать понизить нечего.
 * [confirm] значит «есть сегодняшние плановые строки без подтверждения»: пустой блок не нужен.
 * [past] значит «прошлый месяц»: остаются только категории трат и лента, без сумм на счетах,
 * предупреждений и советов.
 *
 * Суммы и предупреждения стоят всегда: у них есть спокойный вид на случай нуля.
 */
internal fun moneyBlocks(
    spend: Boolean,
    tips: Boolean,
    level: Boolean,
    confirm: Boolean = false,
    past: Boolean = false,
): List<MoneyBlock> = buildList {
    if (past) {
        if (spend) add(MoneyBlock.SPEND)
        add(MoneyBlock.FEED)
        return@buildList
    }
    add(MoneyBlock.METRICS)
    add(MoneyBlock.WARN)
    if (tips) add(MoneyBlock.TIPS)
    if (level) add(MoneyBlock.LEVEL)
    if (confirm) add(MoneyBlock.CONFIRM)
    // «Категории трат» стоят прямо над лентой «Декабрь по дням» (слова владельца 09.12, `B-409`).
    if (spend) add(MoneyBlock.SPEND)
    add(MoneyBlock.FEED)
}
