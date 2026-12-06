package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton

/**
 * Блокировка входа по коду из четырёх цифр.
 *
 * Код хранит платформа в своём хранилище (соль и хеш, без открытого текста). Общий код только спрашивает
 * код и показывает экран; проверку делает [AppLock.verify], подставленная платформой. Если проверки нет,
 * блокировка просто не включается: молча пускать или молча запирать нельзя.
 *
 * Забыли код: данные остаются на устройстве, вернуть доступ можно только переустановкой и копией файла.
 * Экран об этом честно предупреждает.
 */
object AppLock {
    /** Блокировка включена: спрашиваем код при запуске. */
    var enabled: Boolean by mutableStateOf(false)

    /** В этом запуске код уже введён. */
    var unlocked: Boolean by mutableStateOf(true)

    /** Проверка кода платформой: true, если код верный. */
    var verify: ((String) -> Boolean)? = null

    /** Задать или снять код платформой: true, если получилось. */
    var setCode: ((String) -> Boolean)? = null
    var clearCode: (() -> Boolean)? = null

    /** Закрыть приложение: данные остаются, но экран блокируется снова. */
    fun lock() {
        if (enabled) unlocked = false
    }

    /** Сколько можно отсутствовать, прежде чем вернуться к экрану кода. */
    const val RETURN_LOCK_MS = 30_000L

    /**
     * Вернулись в приложение после отсутствия [awayMs] миллисекунд. Уходили меньше порога, человек
     * просто переключился на сообщение и вернулся, код не спрашиваем. Уходили дольше, запираем снова,
     * но только если блокировка включена и код в этом запуске уже вводили.
     *
     * Ровно [RETURN_LOCK_MS] не запирает: порог отсекает только то, что строго больше 30 секунд
     * (30.11, A20: 30 секунд не блокируют, 31 блокирует).
     */
    fun onReturn(awayMs: Long) {
        if (enabled && unlocked && awayMs > RETURN_LOCK_MS) unlocked = false
    }
}

/** Экран ввода кода: четыре цифры, одна кнопка, без подсказок про забытый код на первом плане. */
@Composable
fun LockScreen() {
    var code by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    Column(
        Modifier
            .fillMaxSize()
            .background(Kit.Bg)
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Консильери", color = Kit.Text, fontSize = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Text("Введите код из четырёх цифр", color = Kit.Muted, fontSize = KitType.Label.sp, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))

        KitTextInput(
            value = code,
            onValueChange = { text ->
                code = text.filter { it.isDigit() }.take(4)
                error = null
            },
            textStyle = TextStyle(
                color = Kit.Text, fontSize = 28.sp, textAlign = TextAlign.Center,
            ),
            numeric = true,
            modifier = Modifier
                .fillMaxWidth()
                .background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
                .padding(vertical = 12.dp)
                .testTag("lock-code")
                .semantics { contentDescription = "Код из четырёх цифр" },
        )

        error?.let {
            Text(
                it,
                Modifier.fillMaxWidth().padding(top = 10.dp).testTag("lock-error"),
                color = Kit.Danger,
                fontSize = KitType.Label.sp,
                textAlign = TextAlign.Center,
            )
        }

        KitButton("Открыть", Modifier.fillMaxWidth().padding(top = 16.dp).testTag("lock-open"), fullWidth = true) {
            if (code.length != 4) {
                error = "Нужны четыре цифры"
            } else if (AppLock.verify?.invoke(code) == true) {
                AppLock.unlocked = true
                code = ""
            } else {
                error = "Код не подошёл"
            }
        }

        Text(
            "Код хранится на телефоне. Если забыли, вернуть доступ можно переустановкой и копией файла профиля.",
            Modifier.fillMaxWidth().padding(top = 20.dp),
            color = Kit.Faint,
            fontSize = KitType.Caption.sp,
            textAlign = TextAlign.Center,
            lineHeight = 15.sp,
        )
    }
}
