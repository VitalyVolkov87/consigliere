package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle

/**
 * Профиль без единой цифры: денег на начало нет, работ, доходов, платежей, кредитов и счетов тоже.
 *
 * Человек мог пройти мастер, ничего не заполнив: приложение это разрешает. Тогда «Деньги» показывают
 * нули без объяснения, и непонятно, сломано ли что-то или просто нечего считать. Карточка говорит
 * словами, что всё в порядке, и ведёт в «Данные» одним нажатием.
 */
internal fun isBlankProfile(profile: Profile): Boolean =
    profile.startMoney.v == 0L &&
        profile.accounts.isEmpty() &&
        profile.jobs.isEmpty() &&
        profile.incomes.isEmpty() &&
        profile.pensions.isEmpty() &&
        profile.bills.isEmpty() &&
        profile.loans.isEmpty()

/** Карточка пустого профиля: объяснение и один путь дальше. */
@Composable
internal fun BlankStartCard(onFill: () -> Unit) {
    KitCard(
        modifier = Modifier.fillMaxWidth().testTag("money-blank"),
        onClick = onFill,
        talk = "Пока пусто. Заполнить данные",
    ) {
        KitTitle("Пока пусто")
        Text(
            "Плана пока нет: добавьте хотя бы сумму на счетах " +
                "или работу, и план посчитается.",
            Modifier.fillMaxWidth().padding(top = 2.dp),
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        KitButton("Заполнить данные", Modifier.fillMaxWidth().testTag("money-blank-fill"), fullWidth = true) { onFill() }
        KitLabel("Всё остальное вводится на вкладке «Данные»: там же настройки, копии и выгрузка.")
    }
}
