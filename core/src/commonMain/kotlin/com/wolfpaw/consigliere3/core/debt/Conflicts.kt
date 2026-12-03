package com.wolfpaw.consigliere3.core.debt

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.fmtRub
import com.wolfpaw.consigliere3.core.model.Account

/**
 * Проверка долгов на противоречия ввода.
 *
 * Долг карты живёт в одном поле (`Account.debt`). Строки банка (`CardTerms.lines`) задают только сроки
 * и минимальные суммы: они не создают долг и не отменяют его. Поэтому строки, которые требуют больше денег,
 * чем долг, это ошибка ввода, и её надо показать человеку, а не тихо отбросить.
 *
 * Именно на этом первая версия потеряла 97 890 ₽: долг был введён строками, поле остатка оставлено нулём,
 * и долг исчез из плана, а сверка записала ту же сумму тратой (`docs/conflicts.md`, пункт 1).
 *
 * Возвращает готовые строки для человека; пустой список - противоречий нет. Ничего не исправляет:
 * решение принимает человек.
 */
fun debtConflicts(accounts: List<Account>): List<String> {
    val out = ArrayList<String>()
    for (a in accounts) {
        if (a.kind != Account.Kind.CREDIT_CARD) continue
        val t = a.card
        if (a.debt.v > 0L && t == null) {
            out += "Карта «${a.name}»: долг ${fmtRub(a.debt)}\u00A0₽, а условия льготы ещё не вписаны. " +
                "Минимальный платёж и проценты посчитать не из чего, долг останется висеть без графика."
        }
        if (t == null) continue
        if (a.debt.v > a.limit.v && a.limit.v > 0L) {
            out += "Карта «${a.name}»: долг ${fmtRub(a.debt)}\u00A0₽ больше лимита ${fmtRub(a.limit)}\u00A0₽ " +
                "на ${fmtRub(Kop(a.debt.v - a.limit.v))}\u00A0₽."
        }
        val lines = t.lines
        if (lines.isEmpty()) continue
        val at = t.linesAt
        if (at == null) {
            out += "Карта «${a.name}»: строки банка есть, а даты, на которую они верны, ещё нет."
        }
        for (l in lines) {
            if (l.amount.v <= 0L) {
                out += "Карта «${a.name}»: строка банка на ${l.until} с суммой ${fmtRub(l.amount)}\u00A0₽. Сумма должна быть больше нуля."
            }
            if (at != null && l.until <= at) {
                out += "Карта «${a.name}»: срок строки банка ${l.until} не позже даты, на которую она верна, $at. " +
                    "Такая строка уже просрочена и в план не попадёт."
            }
        }
        // Строки распределяют долг по срокам. Если они требуют больше, чем есть долга, разницу платить нечем:
        // именно здесь первая версия молча теряла долг карты.
        val need = Kop(lines.filter { !it.min }.sumOf { it.amount.v })
        if (need.v > a.debt.v) {
            out += "Карта «${a.name}»: строки банка требуют ${fmtRub(need)}\u00A0₽, а долг карты ${fmtRub(a.debt)}\u00A0₽. " +
                "Лишние ${fmtRub(Kop(need.v - a.debt.v))}\u00A0₽ ничем не подтверждены: долг вводится один раз, в поле «долг», " +
                "а строки банка только распределяют его по срокам."
        }
        val min = Kop(lines.filter { it.min }.sumOf { it.amount.v })
        if (min.v > a.debt.v && a.debt.v > 0L) {
            out += "Карта «${a.name}»: минимальный платёж по строкам банка ${fmtRub(min)}\u00A0₽ больше долга ${fmtRub(a.debt)}\u00A0₽."
        }
    }
    return out
}

/** Противоречий нет: удобно для проверки перед сохранением. */
fun debtsConsistent(accounts: List<Account>): Boolean = debtConflicts(accounts).isEmpty()
