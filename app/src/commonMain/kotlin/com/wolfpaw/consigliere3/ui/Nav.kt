package com.wolfpaw.consigliere3.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Системная кнопка «Назад»: что она снимает на текущем уровне.
 *
 * Один обработчик на всё приложение стоит в оболочке и смотрит на [NavLevels]. Уровни снимаются
 * по одному: лист, вложенный экран, вкладка, выход. Второго обработчика нет, поэтому одно нажатие
 * не закрывает два уровня.
 */
enum class BackAction {
    /** Закрыть верхний лист. */
    CLOSE_SHEET,

    /** Закрыть вложенный экран раздела «Данные» и вернуться к списку разделов. */
    CLOSE_SCREEN,

    /** Вернуться на главный экран, вкладку «Деньги». */
    SWITCH_TAB,

    /** Снимать больше нечего: приложение закрывает система. */
    EXIT,
}

/** Вид открытого уровня: лист поверх экрана или вложенный экран вкладки. */
enum class NavLevelKind { SHEET, SCREEN }

/**
 * То, что видит кнопка «Назад»: открытые уровни снизу вверх и выбранная вкладка.
 * Чистые данные: решение по ним не зависит от Compose и проверяется тестом.
 */
data class NavLevels(val levels: List<NavLevelKind> = emptyList(), val tab: Tab = Tab.MONEY) {
    /** Верхний уровень: он и снимается первым. */
    val top: NavLevelKind? get() = levels.lastOrNull()
}

/**
 * Решение кнопки «Назад»: одно нажатие снимает один уровень.
 *
 * Лист лежит выше вложенного экрана, вложенный экран выше вкладки, поэтому порядок такой:
 * лист, экран, вкладка «Деньги», выход. С главного экрана без открытых листов кнопка выходит
 * из приложения.
 */
fun backAction(nav: NavLevels): BackAction = when (nav.top) {
    NavLevelKind.SHEET -> BackAction.CLOSE_SHEET
    NavLevelKind.SCREEN -> BackAction.CLOSE_SCREEN
    null -> if (nav.tab == Tab.MONEY) BackAction.EXIT else BackAction.SWITCH_TAB
}

/** Один открытый уровень: чем он является и чем закрывается. */
class NavLevel internal constructor(val kind: NavLevelKind, private val close: () -> Unit) {
    internal fun dismiss() = close()
}

/**
 * Стек открытых уровней. Живёт в [AppState], наполняется сам: лист и вложенный экран встают на стек,
 * пока они на экране, и уходят с него, когда закрылись.
 *
 * Уровень снимается со стека до вызова закрытия. Поэтому одно нажатие не может закрыть его дважды,
 * даже если экран перерисуется не сразу.
 */
class NavStack {
    /** Открытые уровни снизу вверх: последний это верхний. */
    var levels: List<NavLevel> by mutableStateOf(emptyList())
        private set

    internal fun push(kind: NavLevelKind, close: () -> Unit): NavLevel {
        val level = NavLevel(kind, close)
        levels = levels + level
        return level
    }

    internal fun remove(level: NavLevel) {
        levels = levels - level
    }

    /** Снять верхний уровень: закрыть лист или вложенный экран. false значит, что снимать нечего. */
    fun popTop(): Boolean {
        val top: NavLevel = levels.lastOrNull() ?: return false
        levels = levels.dropLast(1)
        top.dismiss()
        return true
    }
}

/** Стек навигации приложения. null значит, что оболочки нет и уровни не считаются. */
val LocalNav = staticCompositionLocalOf<NavStack?> { null }

/**
 * Каким уровнем считается лист в этом месте дерева. По умолчанию это экран: раздел открывается
 * вместо вкладки целиком, с кнопкой «Назад» (решение владельца 28.11, `B-80`).
 * Окно поверх экрана с затемнением остаётся только у подтверждений (`B-83`).
 */
val LocalSheetLevel = staticCompositionLocalOf { NavLevelKind.SCREEN }

/**
 * Уровень навигации: пока он на экране, «Назад» закрывает его через [onClose].
 * Регистрация живёт ровно столько, сколько лист: закрыли нажатием мимо, уровень снят.
 */
@Composable
fun BackLevel(kind: NavLevelKind, onClose: () -> Unit) {
    val nav = LocalNav.current ?: return
    // Закрытие приходит новым лямбда-выражением на каждую перерисовку, а уровень встаёт один раз:
    // поэтому эффект держит ссылку, а не само выражение, иначе стек рос бы на каждом кадре.
    val close = rememberUpdatedState(onClose)
    DisposableEffect(nav) {
        val level = nav.push(kind) { close.value() }
        onDispose { nav.remove(level) }
    }
}

/**
 * Вложенный экран вкладки: раздел «Данных» открывается вместо списка разделов, а не поверх него.
 * Для кнопки «Назад» листы такого раздела это уровни экрана, а не листы поверх экрана.
 *
 * Своего уровня у обёртки нет: уровней столько же, сколько видимых листов. Форма счёта закрывается
 * первым нажатием, сам раздел вторым, а лишний уровень закрывал бы пустоту.
 */
@Composable
fun NestedScreen(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSheetLevel provides NavLevelKind.SCREEN) { content() }
}
