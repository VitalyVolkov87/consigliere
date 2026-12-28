package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Блоки прежнего экрана «Деньги»: лента дней, отметка «сегодня», полоски заполнения, значки.
 * Значки рисуются кодом: библиотека иконок потянула бы новую зависимость, а нужных форм у нас немного.
 */
enum class KitIcon { LEFT, RIGHT, DOWN, UP, EYE, EYE_OFF, INFO, PLUS, CHECK, BOLT, CAL, WARN, DOT, PERSON, CLOCK, BARS, TARGET, CARD, CARD_CREDIT, LIGHT, CASH, WALLET, SLIDERS, SEARCH, BANK, LOCK }

/**
 * Круглая кнопка со значком: шаг назад или вперёд, стрелки месяца и даты.
 *
 * Круг 36 dp, касание 48 dp: знак «‹» текстом 16 sp в кнопке без отступов давал около
 * 10 на 25 точек и читался как точка (ревью 28.11, пункт 2).
 */
@Composable
fun KitIconButton(
    icon: KitIcon,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(Kit.Touch)
            .then(if (enabled) Modifier.accessibleClick(onClick, description) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(36.dp).background(Kit.SurfaceHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            KitIconView(icon, if (enabled) Kit.Accent else Kit.Muted.copy(alpha = 0.4f), 18.dp)
        }
    }
}

/**
 * Квадратная кнопка со значком: настройки плана в шапке (решение владельца 03.12, `B-285`).
 *
 * Отличается от [KitIconButton] только формой: там круг, здесь квадрат со скруглением кита.
 * Касание то же, 48 dp; значок 18 dp и цвет действия. Кнопка одна на экране, поэтому
 * отдельного имени роли не заводим.
 */
@Composable
fun KitIconSquare(
    icon: KitIcon,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(Kit.Touch)
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .then(if (enabled) Modifier.accessibleClick(onClick, description) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        KitIconView(icon, if (enabled) Kit.Accent else Kit.Muted.copy(alpha = 0.4f), 20.dp)
    }
}

/**
 * Тихая кнопка: действие с рамкой, но без заливки.
 *
 * Слова владельца 08.12: кнопки-ссылки ему не нравятся. До волны 217 это был текст цветом
 * действия без формы, и от ссылки его отличала только окраска. Теперь это кнопка: рамка 1 dp,
 * радиус кита, касание 48 dp, кегль [KitType.Emphasis], отступы 12 на 8. Цвет подписи задаёт
 * экран, рамка всегда тихая.
 */
@Composable
fun KitQuietButton(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Kit.Accent,
    description: String = text,
    /** Выключенная кнопка не нажимается и говорит диктору, что недоступна. */
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .heightIn(min = Kit.Touch)
            .border(1.dp, Kit.Line, RoundedCornerShape(Kit.RadiusSmall))
            .then(
                if (enabled) {
                    Modifier.accessibleClick(onClick, description)
                } else {
                    Modifier.semantics {
                        contentDescription = description
                        disabled()
                    }
                },
            )
            .padding(horizontal = Kit.Space12, vertical = Kit.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            color = if (enabled) color else Kit.Faint,
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * Полоса заполнения кита: серая дорожка во всю ширину и заливка на долю [permille] от 0 до 1000.
 *
 * Нужна там, где человек сравнивает число с пределом: доля категории в тратах периода и лимит
 * категории на месяц (`B-43`), израсходованный лимит внизу карточек «Денег» (03.12).
 * Цвет заливки выбирает экран: обычный [Kit.Accent] или [Kit.Danger], когда предел перейдён.
 * Дорожку тоже выбирает экран: на зелёной панели периода серая [Kit.Line] не видна, там
 * [Kit.PeriodLine]. Высоту и радиус задаёт кит, а не экран: правило вида держит `ViewRulesTest`.
 */
@Composable
fun KitBar(
    permille: Int,
    modifier: Modifier = Modifier,
    color: Color = Kit.Accent,
    track: Color = Kit.Line,
    description: String? = null,
) {
    val part = permille.coerceIn(0, 1000)
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(track, RoundedCornerShape(3.dp))
            .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description }),
    ) {
        if (part > 0) {
            Box(
                Modifier
                    .fillMaxWidth(part / 1000f)
                    .height(6.dp)
                    .background(color, RoundedCornerShape(3.dp)),
            )
        }
    }
}

/** Значок, нарисованный кодом. Формы простые: стрелка, галочка, глаз, информация, предупреждение, календарь. */
@Composable
fun KitIconView(icon: KitIcon, color: Color, size: Dp = 18.dp, stroke: Float = 2f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val s = stroke.dp.toPx()
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
            color, Offset(w * x1, w * y1), Offset(w * x2, w * y2), s, StrokeCap.Round,
        )
        when (icon) {
            KitIcon.LEFT -> { line(0.62f, 0.2f, 0.3f, 0.5f); line(0.3f, 0.5f, 0.62f, 0.8f) }
            KitIcon.RIGHT -> { line(0.38f, 0.2f, 0.7f, 0.5f); line(0.7f, 0.5f, 0.38f, 0.8f) }
            KitIcon.DOWN -> { line(0.2f, 0.38f, 0.5f, 0.7f); line(0.5f, 0.7f, 0.8f, 0.38f) }
            KitIcon.UP -> { line(0.2f, 0.62f, 0.5f, 0.3f); line(0.5f, 0.3f, 0.8f, 0.62f) }
            KitIcon.PLUS -> { line(0.5f, 0.15f, 0.5f, 0.85f); line(0.15f, 0.5f, 0.85f, 0.5f) }
            KitIcon.CHECK -> { line(0.2f, 0.52f, 0.42f, 0.74f); line(0.42f, 0.74f, 0.8f, 0.26f) }
            KitIcon.DOT -> drawCircle(color, radius = w * 0.18f, center = Offset(w / 2, w / 2))
            KitIcon.INFO -> {
                drawCircle(color, radius = w * 0.4f, center = Offset(w / 2, w / 2), style = Stroke(s))
                drawCircle(color, radius = s * 0.6f, center = Offset(w / 2, w * 0.33f))
                line(0.5f, 0.46f, 0.5f, 0.68f)
            }
            KitIcon.WARN -> {
                drawCircle(color, radius = w * 0.4f, center = Offset(w / 2, w / 2), style = Stroke(s))
                line(0.5f, 0.3f, 0.5f, 0.56f)
                drawCircle(color, radius = s * 0.6f, center = Offset(w / 2, w * 0.7f))
            }
            KitIcon.EYE, KitIcon.EYE_OFF -> {
                val path = Path().apply {
                    moveTo(w * 0.08f, w * 0.5f)
                    cubicTo(w * 0.3f, w * 0.2f, w * 0.7f, w * 0.2f, w * 0.92f, w * 0.5f)
                    cubicTo(w * 0.7f, w * 0.8f, w * 0.3f, w * 0.8f, w * 0.08f, w * 0.5f)
                    close()
                }
                drawPath(path, color, style = Stroke(s))
                drawCircle(color, radius = w * 0.13f, center = Offset(w / 2, w / 2))
                if (icon == KitIcon.EYE_OFF) line(0.15f, 0.85f, 0.85f, 0.15f)
            }
            KitIcon.BOLT -> {
                val path = Path().apply {
                    moveTo(w * 0.58f, w * 0.06f); lineTo(w * 0.2f, w * 0.56f); lineTo(w * 0.48f, w * 0.56f)
                    lineTo(w * 0.42f, w * 0.94f); lineTo(w * 0.8f, w * 0.42f); lineTo(w * 0.52f, w * 0.42f)
                    close()
                }
                drawPath(path, color)
            }
            KitIcon.PERSON -> {
                drawCircle(color, radius = w * 0.17f, center = Offset(w / 2, w * 0.3f), style = Stroke(s))
                drawArc(
                    color, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(w * 0.18f, w * 0.5f),
                    size = Size(w * 0.64f, w * 0.5f),
                    style = Stroke(s, cap = StrokeCap.Round),
                )
            }
            KitIcon.CLOCK -> {
                drawCircle(color, radius = w * 0.4f, center = Offset(w / 2, w / 2), style = Stroke(s))
                line(0.5f, 0.3f, 0.5f, 0.52f)
                line(0.5f, 0.52f, 0.64f, 0.62f)
            }
            KitIcon.BARS -> {
                line(0.1f, 0.86f, 0.9f, 0.86f)
                line(0.28f, 0.72f, 0.28f, 0.52f)
                line(0.5f, 0.72f, 0.5f, 0.32f)
                line(0.72f, 0.72f, 0.72f, 0.16f)
            }
            KitIcon.TARGET -> {
                drawCircle(color, radius = w * 0.4f, center = Offset(w / 2, w / 2), style = Stroke(s))
                drawCircle(color, radius = w * 0.22f, center = Offset(w / 2, w / 2), style = Stroke(s))
                drawCircle(color, radius = w * 0.06f, center = Offset(w / 2, w / 2))
            }
            KitIcon.LOCK -> {
                drawArc(color, 180f, 180f, false, topLeft = Offset(w * 0.29f, w * 0.08f),
                    size = Size(w * 0.42f, w * 0.5f), style = Stroke(s))
                line(0.29f, 0.33f, 0.29f, 0.42f)
                line(0.71f, 0.33f, 0.71f, 0.42f)
                drawRoundRect(color, topLeft = Offset(w * 0.16f, w * 0.42f),
                    size = Size(w * 0.68f, w * 0.49f), cornerRadius = CornerRadius(w * 0.1f), style = Stroke(s))
                line(0.5f, 0.62f, 0.5f, 0.71f)
            }
            KitIcon.BANK -> {
                // Банк: крыша, три колонны и основание. Значок уведомлений банка и счетов банка (`B-205`).
                line(0.08f, 0.36f, 0.5f, 0.1f)
                line(0.5f, 0.1f, 0.92f, 0.36f)
                line(0.14f, 0.42f, 0.86f, 0.42f)
                line(0.28f, 0.5f, 0.28f, 0.76f)
                line(0.5f, 0.5f, 0.5f, 0.76f)
                line(0.72f, 0.5f, 0.72f, 0.76f)
                line(0.1f, 0.86f, 0.9f, 0.86f)
            }
            KitIcon.LIGHT -> {
                drawCircle(color, radius = w * 0.24f, center = Offset(w / 2, w * 0.4f), style = Stroke(s))
                line(0.42f, 0.64f, 0.42f, 0.78f)
                line(0.58f, 0.64f, 0.58f, 0.78f)
                line(0.42f, 0.78f, 0.58f, 0.78f)
                line(0.5f, 0.12f, 0.5f, 0.04f)
                line(0.22f, 0.22f, 0.16f, 0.16f)
                line(0.78f, 0.22f, 0.84f, 0.16f)
            }
            KitIcon.CASH -> {
                // Банкнота: прямоугольник с кружком посередине. Свои деньги, а не карта.
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.06f, w * 0.3f),
                    size = Size(w * 0.88f, w * 0.4f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = Stroke(s),
                )
                drawCircle(color, radius = w * 0.1f, center = Offset(w / 2, w / 2), style = Stroke(s * 0.9f))
            }
            KitIcon.CARD -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.08f, w * 0.22f),
                    size = Size(w * 0.84f, w * 0.56f),
                    cornerRadius = CornerRadius(w * 0.1f),
                    style = Stroke(s),
                )
                line(0.08f, 0.4f, 0.92f, 0.4f)
            }
            // Кредитная карта это карта с точкой долга: дебетовая и кредитная различаются
            // на глаз, а не только подписью (решение владельца 01.12, `B-218`).
            KitIcon.CARD_CREDIT -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.08f, w * 0.22f),
                    size = Size(w * 0.84f, w * 0.56f),
                    cornerRadius = CornerRadius(w * 0.1f),
                    style = Stroke(s),
                )
                line(0.08f, 0.4f, 0.92f, 0.4f)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.74f, w * 0.66f))
            }
            KitIcon.CAL -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.12f, w * 0.2f),
                    size = Size(w * 0.76f, w * 0.66f),
                    cornerRadius = CornerRadius(w * 0.1f),
                    style = Stroke(s),
                )
                line(0.12f, 0.42f, 0.88f, 0.42f)
            }
            KitIcon.SEARCH -> {
                // Лупа: круг и ручка вправо-вниз. Поиск по записям.
                drawCircle(color, radius = w * 0.3f, center = Offset(w * 0.42f, w * 0.42f), style = Stroke(s))
                line(0.64f, 0.64f, 0.88f, 0.88f)
            }
            KitIcon.SLIDERS -> {
                // Три ползунка: так выглядит настройка на всех платформах. Прежняя шестерёнка
                // из круга и восьми лучей читалась как «яркость экрана», а не как настройки.
                for ((index, y) in listOf(0.28f, 0.5f, 0.72f).withIndex()) {
                    line(0.12f, y, 0.88f, y)
                    drawCircle(color, radius = w * 0.1f, center = Offset(w * (0.35f + 0.15f * index), w * y))
                }
            }
            KitIcon.WALLET -> {
                // Кошелёк с карманом справа: вкладка «Деньги», а не время и не отдельная карта.
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.06f, w * 0.28f),
                    size = Size(w * 0.88f, w * 0.54f),
                    cornerRadius = CornerRadius(w * 0.12f),
                    style = Stroke(s),
                )
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.58f, w * 0.44f),
                    size = Size(w * 0.36f, w * 0.22f),
                    cornerRadius = CornerRadius(w * 0.06f),
                    style = Stroke(s * 0.9f),
                )
                drawCircle(color, radius = w * 0.045f, center = Offset(w * 0.76f, w * 0.55f))
            }
        }
    }
}
