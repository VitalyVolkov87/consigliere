package com.wolfpaw.consigliere3.ui.screens.data

import androidx.compose.runtime.Composable
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.ui.kit.KitChip
import com.wolfpaw.consigliere3.ui.kit.KitChipFlow

/**
 * Ряд чипов выбора: вид пенсии, вид дохода, счёт, схема налога, вид главного экрана.
 *
 * Один компонент на все листы «Данных»: второе исполнение чипа разошлось бы с первым по цвету и кеглю.
 * Чипы переносятся строками ([KitChipFlow]), поэтому крупный шрифт не режет подписи
 * и не уводит последний вариант за край. Метку [tag] ставит [KitChip]: по ней чип находят тест
 * и проверка вида.
 */
@Composable
internal fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    tag: (T) -> String,
    onPick: (T) -> Unit,
) {
    KitChipFlow {
        options.forEach { option ->
            KitChip(label(option), option == selected, tag = tag(option)) { onPick(option) }
        }
    }
}

/** Название счёта по номеру: в модели счёт хранится ссылкой, а человеку нужно имя. */
internal fun accountName(accounts: List<Account>, id: AccountId): String =
    accounts.firstOrNull { it.id == id }?.name ?: id.v
