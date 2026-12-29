package com.wolfpaw.consigliere

import android.app.Activity
import android.view.ViewTreeObserver
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.wolfpaw.consigliere.ui.App
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.BackAction
import com.wolfpaw.consigliere.ui.LocalKeyboardVisible
import com.wolfpaw.consigliere.ui.appTheme
import com.wolfpaw.consigliere.ui.backAction
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.wizard.WizardDraftStore

/**
 * Оболочка Android: одна системная кнопка «Назад» на всё приложение и системные полосы под тему.
 *
 * Обработчик живёт здесь, а не в общем коде, потому что [BackHandler] есть только в
 * `androidx.activity.compose`. Решение принимает чистая [backAction] по состоянию навигации в
 * [AppState]: нажатие снимает один уровень (лист, вложенный экран, вкладка) и только с главного
 * экрана уходит системе, а она закрывает приложение.
 *
 * Выбор файла это отдельное окно системы: пока оно открыто, приложение на паузе и кнопка до него
 * не доходит, поэтому лист импорта не закроется под выбором (ради этого и заведён `FileTransfer.busy`).
 */
@Composable
fun AppShell(state: AppState) {
    val action = backAction(state.navLevels())
    // «Назад» во время учебного обхода закрывает подсказки, а не приложение: иначе человек
    // вместо возврата к примеру попадал на рабочий стол (ревью 20.12, B-692).
    val tourOpen = state.tourStep >= 0
    BackHandler(enabled = tourOpen || action != BackAction.EXIT) {
        if (tourOpen) state.markTipsSeen() else state.back()
    }
    val keyboardVisible = rememberKeyboardVisible()
    CompositionLocalProvider(LocalKeyboardVisible provides keyboardVisible) {
        SystemBars(state)
        App(state)
    }
}

/**
 * Видимость системной клавиатуры по WindowInsets.
 *
 * Слушаем layout и читаем WindowInsetsCompat.Type.ime(): по одному фокусу поля нельзя решить,
 * закрыта ли клавиатура. Если человек спрятал её кнопкой «Назад», поле остаётся в фокусе,
 * и старый признак фокуса держал нижние вкладки скрытыми.
 */
@Composable
private fun rememberKeyboardVisible(): Boolean {
    val view = LocalView.current
    var visible by remember { mutableStateOf(false) }
    DisposableEffect(view) {
        fun update() {
            val insets = ViewCompat.getRootWindowInsets(view)
            val shown = insets?.isVisible(WindowInsetsCompat.Type.ime()) ?: false
            if (shown != visible) visible = shown
        }
        update()
        val observer = view.viewTreeObserver
        val listener = ViewTreeObserver.OnGlobalLayoutListener { update() }
        observer.addOnGlobalLayoutListener(listener)
        onDispose { observer.removeOnGlobalLayoutListener(listener) }
    }
    return visible
}

/**
 * Полосы телефона под текущую тему (`B-45`): в светлой теме значки времени и батареи тёмные,
 * в тёмной светлые, а цвет полос совпадает с фоном приложения.
 *
 * Тема считается здесь сама из того же правила [appTheme], что и в корне интерфейса, а не берётся у палитры кита.
 * Палитру ставит корень интерфейса во время своей сборки, и к этому месту она ещё может быть
 * прежней: замер 29.11 показал, что после холодного запуска в светлой теме значки остались белыми
 * на светлом фоне и их не было видно. Правило выбора одно на всё приложение,
 * поэтому расхождения между полосами и экраном быть не может, в том числе пока открыт мастер и вид
 * задаёт тема из его итога.
 *
 * Без этой покраски светлая тема выглядела бы светлым экраном в тёмной рамке: разметка окна задаёт
 * цвет полос один раз при запуске и о смене темы не знает. На Android 15 полосы прозрачные и цвет
 * за ними рисует само приложение, поэтому там остаются только значки.
 */
@Composable
@Suppress("DEPRECATION")
private fun SystemBars(state: AppState) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val dark = Kit.darkThemeOf(
        kind = appTheme(
            wizardOpen = state.wizardOpen,
            draftTheme = { WizardDraftStore.draft.theme },
            profileTheme = state.profile?.theme,
        ),
        systemDark = isSystemInDarkTheme(),
    )
    val bg = if (dark) Kit.Dark.bg else Kit.Light.bg
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        window.statusBarColor = bg.toArgb()
        window.navigationBarColor = bg.toArgb()
    }
}
