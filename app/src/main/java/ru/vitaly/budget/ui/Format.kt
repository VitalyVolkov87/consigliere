package ru.vitaly.budget.ui

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val ru = Locale("ru")

fun money(v: Long): String {
    val s = abs(v).toString().reversed().chunked(3).joinToString(" ").reversed()
    return if (v < 0) "−$s" else s
}
fun rub(v: Long) = money(v) + " ₽"
fun signed(v: Long) = if (v > 0) "+" + money(v) else money(v)
fun mln(v: Long): String = String.format(ru, "%.2f млн", v / 1_000_000.0)
fun thousands(v: Long): String = if (abs(v) >= 1_000_000) mln(v) else money((v + 500) / 1000) + " тыс"

private val dm = DateTimeFormatter.ofPattern("dd.MM", ru)
private val dmy = DateTimeFormatter.ofPattern("dd.MM.yyyy", ru)
private val mY = DateTimeFormatter.ofPattern("LLLL yyyy", ru)
private val mYs = DateTimeFormatter.ofPattern("LLL yy", ru)
fun d(date: LocalDate) = date.format(dm)
fun dy(date: LocalDate) = date.format(dmy)
fun monthName(ym: YearMonth) = ym.format(mY).replaceFirstChar { it.uppercase() }
fun monthShort(ym: YearMonth) = ym.format(mYs).replace(".", "")
fun dayWord(n: Int): String {
    val a = n % 100; val b = n % 10
    return when {
        a in 11..14 -> "дней"; b == 1 -> "день"; b in 2..4 -> "дня"; else -> "дней"
    }
}
fun parseMoney(s: String): Long? = s.replace(" ", "").replace(" ", "").replace(",", ".").toDoubleOrNull()?.let { Math.round(it) }
