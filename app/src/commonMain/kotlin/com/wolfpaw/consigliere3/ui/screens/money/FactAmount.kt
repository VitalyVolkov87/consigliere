package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.FlowKind
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * Факт по плановой строке и его знак.
 *
 * Строка плана это сумма без знака: квартплата 9 177 и зарплата 9 177 записываются одинаково,
 * величиной. Знак это свойство показа, а не данных: доход показывается с плюсом, платёж с минусом.
 * Движок сам знает, что обязательство уменьшает деньги, а доход увеличивает, поэтому факт идёт
 * в профиль положительным числом. Отрицательный факт по платежу движок сложил бы как приход (K12).
 *
 * Функция чистая, без Compose и без профиля: её проверяет тест, а не экран.
 */
fun factAmount(kind: FlowKind, value: Kop): Kop = when (kind) {
    FlowKind.INCOME,
    FlowKind.PAYMENT,
    FlowKind.PREPAY,
    FlowKind.GOAL,
    FlowKind.SPEND,
    -> Kop(kotlin.math.abs(value.v))
}

/** Знак для показа: приход с плюсом, расход с минусом. */
fun factSign(kind: FlowKind): String = if (kind == FlowKind.INCOME) "+" else "−"

/** Готовая подпись суммы: «+9 177,50 ₽» у дохода, «−9 177,50 ₽» у платежа. */
fun factText(kind: FlowKind, value: Kop): String = factSign(kind) + rubText(factAmount(kind, value)) + "\u00A0₽"
