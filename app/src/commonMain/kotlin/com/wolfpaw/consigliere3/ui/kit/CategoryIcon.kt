package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Значки категорий трат. Рисуются кодом в том же стиле, что и [KitIconView]:
 * штрих 2, скруглённые концы и углы линий. Библиотека иконок потянула бы новую зависимость,
 * а нужных форм немного.
 *
 * Название формы живёт в самом значке: значок называет свою форму, а категорию подписывает вызывающий
 * ([CategoryIcon] с подписью). Формы повторяются у близких категорий: «Кафе» и «Обеды на работе»
 * рисуют чашку, и человек слышит правильное название категории, а не форму.
 */
enum class CategoryGlyph(val title: String) {
    BASKET("корзина"),
    CUP("чашка"),
    BUS("автобус"),
    HEART("сердце"),
    HOUSE("дом"),
    FLAT("многоэтажный дом"),
    STROLLER("коляска"),
    TSHIRT("футболка"),
    SIGNAL("сигнал сети"),
    BULB("лампа"),
    GIFT("подарок"),
    KEY("ключ"),
    BAG("сумка"),
    FLOWER("цветок"),
    DUMBBELL("гантель"),
    PAW("след лапы"),
    BOOK("книга"),
    PLANE("самолёт"),
    BOX("коробка"),
    WRENCH("инструмент"),
    WIFI("волны сети"),
    CLOUD("облако"),
    CAR("машина"),
    FUEL("топливная колонка"),
    PARKING("стоянка"),
    PILL("капсула"),
    DOC("лист бумаги"),
    PERCENT("проценты"),
    NONE("Без категории"),
}

/** Штрих значков категорий: тот же, что у значков набора [KitIconView]. */
private val CategoryStroke = 2.dp

/**
 * Значок категории: корзина, чашка, автобус и прочие формы из [CategoryGlyph].
 *
 * [label] это название категории для чтения вслух: «категория Такси». Форма и название разведены,
 * потому что одна форма служит двум категориям, а человеку нужно услышать свою. Без подписи
 * произносится название формы.
 */
@Composable
fun CategoryIcon(icon: CategoryGlyph, color: Color, size: Dp = 16.dp, label: String = "") {
    Canvas(
        Modifier
            .size(size)
            .semantics { contentDescription = "категория " + (label.ifBlank { icon.title }) },
    ) {
        val w = this.size.width
        val s = CategoryStroke.toPx()
        val st = Stroke(s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
            color, Offset(w * x1, w * y1), Offset(w * x2, w * y2), s, StrokeCap.Round,
        )
        when (icon) {
            // Корзина продуктов: ручка сверху, сужающееся тело, три прутика.
            CategoryGlyph.BASKET -> {
                drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.3f, w * 0.14f),
                    size = Size(w * 0.4f, w * 0.4f),
                    style = st,
                )
                val body = Path().apply {
                    moveTo(w * 0.14f, w * 0.42f)
                    lineTo(w * 0.86f, w * 0.42f)
                    lineTo(w * 0.76f, w * 0.88f)
                    lineTo(w * 0.24f, w * 0.88f)
                    close()
                }
                drawPath(body, color, style = st)
                line(0.4f, 0.56f, 0.38f, 0.77f)
                line(0.6f, 0.56f, 0.62f, 0.77f)
            }
            // Чашка кафе: тело, ручка справа, блюдце, две нитки пара.
            CategoryGlyph.CUP -> {
                val cup = Path().apply {
                    moveTo(w * 0.14f, w * 0.34f)
                    lineTo(w * 0.62f, w * 0.34f)
                    lineTo(w * 0.59f, w * 0.68f)
                    lineTo(w * 0.17f, w * 0.68f)
                    close()
                }
                drawPath(cup, color, style = st)
                drawArc(
                    color = color,
                    startAngle = -70f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.42f, w * 0.34f),
                    size = Size(w * 0.36f, w * 0.36f),
                    style = st,
                )
                line(0.1f, 0.84f, 0.7f, 0.84f)
                line(0.3f, 0.24f, 0.3f, 0.12f)
                line(0.46f, 0.24f, 0.46f, 0.12f)
            }
            // Автобус: кузов, окно, два колеса.
            CategoryGlyph.BUS -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.08f, w * 0.16f),
                    size = Size(w * 0.84f, w * 0.54f),
                    cornerRadius = CornerRadius(w * 0.14f),
                    style = st,
                )
                line(0.08f, 0.4f, 0.92f, 0.4f)
                drawCircle(color, radius = w * 0.1f, center = Offset(w * 0.28f, w * 0.8f), style = st)
                drawCircle(color, radius = w * 0.1f, center = Offset(w * 0.72f, w * 0.8f), style = st)
            }
            // Сердце здоровья: две доли и остриё внизу.
            CategoryGlyph.HEART -> {
                val heart = Path().apply {
                    moveTo(w * 0.5f, w * 0.86f)
                    cubicTo(w * 0.1f, w * 0.58f, w * 0.14f, w * 0.14f, w * 0.36f, w * 0.14f)
                    cubicTo(w * 0.45f, w * 0.14f, w * 0.5f, w * 0.22f, w * 0.5f, w * 0.3f)
                    cubicTo(w * 0.5f, w * 0.22f, w * 0.55f, w * 0.14f, w * 0.64f, w * 0.14f)
                    cubicTo(w * 0.86f, w * 0.14f, w * 0.9f, w * 0.58f, w * 0.5f, w * 0.86f)
                    close()
                }
                drawPath(heart, color, style = st)
            }
            // Дом: крыша, стены, дверь.
            CategoryGlyph.HOUSE -> {
                line(0.1f, 0.48f, 0.5f, 0.14f)
                line(0.5f, 0.14f, 0.9f, 0.48f)
                line(0.2f, 0.42f, 0.2f, 0.86f)
                line(0.8f, 0.42f, 0.8f, 0.86f)
                line(0.2f, 0.86f, 0.8f, 0.86f)
                line(0.44f, 0.86f, 0.44f, 0.64f)
                line(0.44f, 0.64f, 0.56f, 0.64f)
                line(0.56f, 0.64f, 0.56f, 0.86f)
            }
            // Жильё: два дома разной высоты, чтобы не путать с одним домом.
            CategoryGlyph.FLAT -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.08f, w * 0.44f),
                    size = Size(w * 0.36f, w * 0.46f),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = st,
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.52f, w * 0.14f),
                    size = Size(w * 0.38f, w * 0.76f),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = st,
                )
            }
            // Дети: коляска, капюшон, ручка и два колеса.
            CategoryGlyph.STROLLER -> {
                drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, w * 0.16f),
                    size = Size(w * 0.56f, w * 0.6f),
                    style = st,
                )
                line(0.14f, 0.46f, 0.18f, 0.68f)
                line(0.18f, 0.68f, 0.66f, 0.68f)
                line(0.66f, 0.68f, 0.7f, 0.46f)
                line(0.7f, 0.46f, 0.9f, 0.3f)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.28f, w * 0.8f), style = st)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.58f, w * 0.8f), style = st)
            }
            // Одежда: футболка с рукавами.
            CategoryGlyph.TSHIRT -> {
                val shirt = Path().apply {
                    moveTo(w * 0.34f, w * 0.16f)
                    lineTo(w * 0.16f, w * 0.28f)
                    lineTo(w * 0.26f, w * 0.46f)
                    lineTo(w * 0.34f, w * 0.4f)
                    lineTo(w * 0.34f, w * 0.86f)
                    lineTo(w * 0.66f, w * 0.86f)
                    lineTo(w * 0.66f, w * 0.4f)
                    lineTo(w * 0.74f, w * 0.46f)
                    lineTo(w * 0.84f, w * 0.28f)
                    lineTo(w * 0.66f, w * 0.16f)
                    lineTo(w * 0.58f, w * 0.22f)
                    lineTo(w * 0.5f, w * 0.3f)
                    lineTo(w * 0.42f, w * 0.22f)
                    close()
                }
                drawPath(shirt, color, style = st)
            }
            // Связь: точка и два расходящихся луча, как у значка сети.
            CategoryGlyph.SIGNAL -> {
                drawCircle(color, radius = s * 0.7f, center = Offset(w * 0.5f, w * 0.72f))
                drawArc(
                    color = color,
                    startAngle = 225f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.32f, w * 0.54f),
                    size = Size(w * 0.36f, w * 0.36f),
                    style = st,
                )
                drawArc(
                    color = color,
                    startAngle = 225f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, w * 0.4f),
                    size = Size(w * 0.64f, w * 0.64f),
                    style = st,
                )
            }
            // Развлечения: лампочка, стекло, лучи и цоколь.
            CategoryGlyph.BULB -> {
                drawCircle(color, radius = w * 0.24f, center = Offset(w * 0.5f, w * 0.4f), style = st)
                line(0.44f, 0.6f, 0.44f, 0.76f)
                line(0.56f, 0.6f, 0.56f, 0.76f)
                line(0.44f, 0.76f, 0.56f, 0.76f)
                line(0.16f, 0.16f, 0.24f, 0.24f)
                line(0.84f, 0.16f, 0.76f, 0.24f)
            }
            // Подарки: коробка, крышка, лента и бант.
            CategoryGlyph.GIFT -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.16f, w * 0.44f),
                    size = Size(w * 0.68f, w * 0.42f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = st,
                )
                line(0.08f, 0.44f, 0.92f, 0.44f)
                line(0.5f, 0.44f, 0.5f, 0.86f)
                line(0.5f, 0.32f, 0.34f, 0.16f)
                line(0.5f, 0.32f, 0.66f, 0.16f)
                line(0.5f, 0.32f, 0.5f, 0.44f)
            }
            // Прочее: ключ, кольцо, стержень и два зуба.
            CategoryGlyph.KEY -> {
                drawCircle(color, radius = w * 0.16f, center = Offset(w * 0.28f, w * 0.5f), style = st)
                line(0.44f, 0.5f, 0.9f, 0.5f)
                line(0.72f, 0.5f, 0.72f, 0.68f)
                line(0.86f, 0.5f, 0.86f, 0.64f)
            }
            // Покупки: сумка с ручкой.
            CategoryGlyph.BAG -> {
                drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.3f, w * 0.08f),
                    size = Size(w * 0.4f, w * 0.4f),
                    style = st,
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, w * 0.3f),
                    size = Size(w * 0.76f, w * 0.56f),
                    cornerRadius = CornerRadius(w * 0.12f),
                    style = st,
                )
            }
            // Красота: цветок, пять лепестков вокруг середины.
            CategoryGlyph.FLOWER -> {
                val cx = w * 0.5f
                val cy = w * 0.5f
                for (k in 0 until 5) {
                    val a = (-90f + k * 72f) * kotlin.math.PI.toFloat() / 180f
                    val px = cx + w * 0.24f * kotlin.math.cos(a)
                    val py = cy + w * 0.24f * kotlin.math.sin(a)
                    drawCircle(color, radius = w * 0.13f, center = Offset(px, py), style = st)
                }
                drawCircle(color, radius = w * 0.08f, center = Offset(cx, cy), style = st)
            }
            // Спорт: штанга, гриф и два блина.
            CategoryGlyph.DUMBBELL -> {
                line(0.24f, 0.5f, 0.76f, 0.5f)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.1f, w * 0.3f),
                    size = Size(w * 0.14f, w * 0.4f),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = st,
                )
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.76f, w * 0.3f),
                    size = Size(w * 0.14f, w * 0.4f),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = st,
                )
            }
            // Питомцы: след лапы, четыре пальца и подушечка.
            CategoryGlyph.PAW -> {
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.26f, w * 0.28f), style = st)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.44f, w * 0.2f), style = st)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.62f, w * 0.2f), style = st)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.8f, w * 0.28f), style = st)
                drawArc(
                    color = color,
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.3f, w * 0.42f),
                    size = Size(w * 0.42f, w * 0.42f),
                    style = st,
                )
            }
            // Образование: раскрытая книга, две страницы и корешок.
            CategoryGlyph.BOOK -> {
                line(0.5f, 0.28f, 0.5f, 0.82f)
                val left = Path().apply {
                    moveTo(w * 0.5f, w * 0.3f)
                    lineTo(w * 0.16f, w * 0.22f)
                    lineTo(w * 0.16f, w * 0.74f)
                    lineTo(w * 0.5f, w * 0.82f)
                }
                val right = Path().apply {
                    moveTo(w * 0.5f, w * 0.3f)
                    lineTo(w * 0.84f, w * 0.22f)
                    lineTo(w * 0.84f, w * 0.74f)
                    lineTo(w * 0.5f, w * 0.82f)
                }
                drawPath(left, color, style = st)
                drawPath(right, color, style = st)
            }
            // Путешествия: бумажный самолётик.
            CategoryGlyph.PLANE -> {
                val body = Path().apply {
                    moveTo(w * 0.12f, w * 0.46f)
                    lineTo(w * 0.88f, w * 0.16f)
                    lineTo(w * 0.58f, w * 0.86f)
                    lineTo(w * 0.46f, w * 0.58f)
                    close()
                }
                drawPath(body, color, style = st)
                line(0.46f, 0.58f, 0.88f, 0.16f)
            }
            // Доставка: коробка с крышкой и лентой посередине.
            CategoryGlyph.BOX -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.14f, w * 0.34f),
                    size = Size(w * 0.72f, w * 0.52f),
                    cornerRadius = CornerRadius(w * 0.06f),
                    style = st,
                )
                line(0.14f, 0.5f, 0.86f, 0.5f)
                line(0.5f, 0.34f, 0.5f, 0.5f)
            }
            // Ремонт и сервис: открытая головка инструмента и ручка вниз влево.
            CategoryGlyph.WRENCH -> {
                drawArc(
                    color = color,
                    startAngle = 45f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(w * 0.5f, w * 0.1f),
                    size = Size(w * 0.38f, w * 0.38f),
                    style = st,
                )
                line(0.56f, 0.46f, 0.2f, 0.82f)
            }
            // Интернет: две дуги и точка, как значок сети.
            CategoryGlyph.WIFI -> {
                drawArc(
                    color = color,
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(w * 0.1f, w * 0.4f),
                    size = Size(w * 0.8f, w * 0.8f),
                    style = st,
                )
                drawArc(
                    color = color,
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(w * 0.24f, w * 0.54f),
                    size = Size(w * 0.52f, w * 0.52f),
                    style = st,
                )
                drawCircle(color, radius = w * 0.06f, center = Offset(w * 0.5f, w * 0.8f), style = st)
            }
            // Сервисы: три кружка и нижняя полка, читается как облако.
            CategoryGlyph.CLOUD -> {
                drawCircle(color, radius = w * 0.16f, center = Offset(w * 0.32f, w * 0.56f), style = st)
                drawCircle(color, radius = w * 0.22f, center = Offset(w * 0.56f, w * 0.42f), style = st)
                drawCircle(color, radius = w * 0.14f, center = Offset(w * 0.76f, w * 0.58f), style = st)
                line(0.2f, 0.78f, 0.82f, 0.78f)
            }
            // Такси: кузов, крыша и два колеса.
            CategoryGlyph.CAR -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.08f, w * 0.46f),
                    size = Size(w * 0.84f, w * 0.26f),
                    cornerRadius = CornerRadius(w * 0.06f),
                    style = st,
                )
                val roof = Path().apply {
                    moveTo(w * 0.28f, w * 0.46f)
                    lineTo(w * 0.38f, w * 0.26f)
                    lineTo(w * 0.62f, w * 0.26f)
                    lineTo(w * 0.72f, w * 0.46f)
                }
                drawPath(roof, color, style = st)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.28f, w * 0.74f), style = st)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.72f, w * 0.74f), style = st)
            }
            // Бензин: колонка с окошком и шлангом справа.
            CategoryGlyph.FUEL -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.16f, w * 0.12f),
                    size = Size(w * 0.4f, w * 0.76f),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = st,
                )
                line(0.16f, 0.34f, 0.56f, 0.34f)
                line(0.56f, 0.46f, 0.8f, 0.46f)
                line(0.8f, 0.46f, 0.8f, 0.74f)
                line(0.62f, 0.86f, 0.88f, 0.86f)
            }
            // Парковка: квадрат и буква P внутри.
            CategoryGlyph.PARKING -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.14f, w * 0.14f),
                    size = Size(w * 0.72f, w * 0.72f),
                    cornerRadius = CornerRadius(w * 0.16f),
                    style = st,
                )
                line(0.4f, 0.7f, 0.4f, 0.3f)
                drawArc(
                    color = color,
                    startAngle = 270f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.4f, w * 0.3f),
                    size = Size(w * 0.28f, w * 0.28f),
                    style = st,
                )
            }
            // Аптека: капсула из двух половин.
            CategoryGlyph.PILL -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(w * 0.18f, w * 0.36f),
                    size = Size(w * 0.64f, w * 0.28f),
                    cornerRadius = CornerRadius(w * 0.14f),
                    style = st,
                )
                line(0.5f, 0.36f, 0.5f, 0.64f)
            }
            // Налоги: лист с загнутым углом и двумя строками.
            CategoryGlyph.DOC -> {
                val sheet = Path().apply {
                    moveTo(w * 0.24f, w * 0.1f)
                    lineTo(w * 0.6f, w * 0.1f)
                    lineTo(w * 0.78f, w * 0.28f)
                    lineTo(w * 0.78f, w * 0.9f)
                    lineTo(w * 0.24f, w * 0.9f)
                    close()
                }
                drawPath(sheet, color, style = st)
                line(0.6f, 0.1f, 0.6f, 0.28f)
                line(0.6f, 0.28f, 0.78f, 0.28f)
                line(0.36f, 0.52f, 0.66f, 0.52f)
                line(0.36f, 0.68f, 0.66f, 0.68f)
            }
            // Комиссии: два кружка и черта между ними.
            CategoryGlyph.PERCENT -> {
                drawCircle(color, radius = w * 0.1f, center = Offset(w * 0.3f, w * 0.3f), style = st)
                drawCircle(color, radius = w * 0.1f, center = Offset(w * 0.7f, w * 0.7f), style = st)
                line(0.78f, 0.2f, 0.22f, 0.8f)
            }
            // Без категории: пустое кольцо с чертой. Это нормальное состояние траты, не ошибка.
            CategoryGlyph.NONE -> {
                drawCircle(color, radius = w * 0.38f, center = Offset(w / 2, w / 2), style = st)
                line(0.3f, 0.5f, 0.7f, 0.5f)
            }
        }
    }
}
