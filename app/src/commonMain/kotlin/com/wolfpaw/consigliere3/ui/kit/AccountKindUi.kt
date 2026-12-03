package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.ui.graphics.Color
import com.wolfpaw.consigliere3.core.model.Account

/**
 * Названия и значки видов счёта: одно место, чтобы лист счетов, сверка и мастер не расходились.
 *
 * Вид счёта говорит только, где лежат деньги. Накопления это галочка счёта ([Account.savings]),
 * поэтому в подписях видов слова «копилка» нет.
 */
val Account.Kind.title: String
    get() = when (this) {
        Account.Kind.CASH -> "Наличные"
        Account.Kind.ACCOUNT -> "Расчётный счёт"
        Account.Kind.DEPOSIT -> "Вклад"
        Account.Kind.DEBIT_CARD -> "Дебетовая карта"
        Account.Kind.CREDIT_CARD -> "Кредитная карта"
        Account.Kind.WALLET -> "Кошелёк"
        Account.Kind.BROKER -> "Брокерский счёт"
    }

/**
 * Значок вида из готового набора [KitIcon]. У кредитной карты своя карта с точкой долга:
 * дебетовая и кредитная различаются на глаз, а не только подписью (решение владельца 01.12, `B-218`).
 */
val Account.Kind.icon: KitIcon
    get() = when (this) {
        Account.Kind.CASH -> KitIcon.CASH
        Account.Kind.ACCOUNT -> KitIcon.BARS
        Account.Kind.DEPOSIT -> KitIcon.TARGET
        Account.Kind.DEBIT_CARD -> KitIcon.CARD
        Account.Kind.CREDIT_CARD -> KitIcon.CARD_CREDIT
        Account.Kind.WALLET -> KitIcon.WALLET
        Account.Kind.BROKER -> KitIcon.UP
    }

/**
 * Цвет вида счёта: значок в плитке счёта красится как значок категории (решение владельца 01.12,
 * `B-218`). Серых нет: серый читается как невыбранное. Кредитка красная, накопления и вклад
 * зелёные и фиолетовые, карта и счёт синие, кошелёк тёмно-зелёный, брокерский светлый.
 */
fun accountTint(kind: Account.Kind): Color = when (kind) {
    Account.Kind.CASH -> Kit.Green
    Account.Kind.ACCOUNT -> Kit.Accent
    Account.Kind.DEPOSIT -> Kit.Violet
    Account.Kind.DEBIT_CARD -> Kit.Cobalt
    Account.Kind.CREDIT_CARD -> Kit.Warn
    Account.Kind.WALLET -> Kit.GreenDeep
    Account.Kind.BROKER -> Kit.Soft
}

/** Виды в порядке выбора: от наличных к брокерскому счёту, как в модели. */
val accountKinds: List<Account.Kind> get() = Account.Kind.entries
