package com.wolfpaw.consigliere.core.plan

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.pct

/** Что уменьшать, когда денег не хватает. Переключатель доступен в любой момент (решение владельца). */
enum class ShortagePolicy {
    /** Сначала уменьшается жизнь; досрочка сокращается, только если не хватает даже при нулевой жизни. По умолчанию. */
    CUT_LIFE,

    /** Жизнь защищается, первой уменьшается досрочка. */
    CUT_PREPAY,
}

/** Почему уровень изменился: чтобы человек видел причину, а не просто новое число. */
enum class LevelChange {
    /** Установлен впервые. */
    SET,
    /** Оставлен прежним: колебания меньше порога. */
    KEPT,
    /** Ёмкость выросла: ступенька после узкого месяца. */
    RAISED,
    /** Ёмкость упала: нужно решение человека. */
    LOWERED,
}

/** Решение об уровне на месяц. */
data class LevelDecision(val level: Kop, val change: LevelChange, val capacity: Kop) {
    /** Понижение всегда требует подтверждения человека: молча сумма не уменьшается. */
    val needsConsent: Boolean get() = change == LevelChange.LOWERED
}

/**
 * Порог, ниже которого уровень не двигается: большее из 500 ₽ и 1% уровня.
 * Дрожание суммы на десятки рублей человек читает как ошибку расчёта, а не как изменение плана.
 */
fun levelTolerance(level: Kop): Kop {
    val onePercent = pct(level, 100)
    return if (onePercent.v > 50_000L) onePercent else Kop(50_000)
}

/**
 * Следующий уровень по ёмкости. Уровень не понижается сам: если ёмкость упала, возвращается LOWERED
 * и человек решает, что уменьшать (FIN-LEVEL, FIN-SHORTAGE).
 * [previous] - null при первой установке.
 */
fun nextLevel(previous: Kop?, capacity: Kop): LevelDecision {
    if (previous == null) return LevelDecision(capacity, LevelChange.SET, capacity)
    val tolerance = levelTolerance(previous)
    val diff = capacity.v - previous.v
    return when {
        diff > tolerance.v -> LevelDecision(capacity, LevelChange.RAISED, capacity)
        diff < -tolerance.v -> LevelDecision(capacity, LevelChange.LOWERED, capacity)
        else -> LevelDecision(previous, LevelChange.KEPT, capacity)
    }
}

