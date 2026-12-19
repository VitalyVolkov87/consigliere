package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.model.MainChange
import com.wolfpaw.consigliere.ui.kit.rubText

/** Строка журнала главного числа: «Было 10 000 ₽, стало 9 000 ₽: трата» (B-609). */
internal fun mainChangeLine(change: MainChange): String =
    "Было " + rubText(change.was) + "\u00A0₽, стало " + rubText(change.became) +
        "\u00A0₽: " + change.reason
