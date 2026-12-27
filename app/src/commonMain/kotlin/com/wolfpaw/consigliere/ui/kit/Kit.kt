package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.onLongClick as semanticsOnLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.fmtRub
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.ThemeKind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Палитра одного вида: все цвета приложения одним набором (решение владельца 28.11, `B-45`).
 *
 * Смысл цвета один и тот же в обоих видах: кобальт действие, зелёный «можно тратить»,
 * оранжевый внимание, красный перерасход. Меняются только оттенки, чтобы читалось на своей подложке.
 *
 * Числа контраста (WCAG, отношение к 1) посчитаны для светлой палитры на трёх главных подложках
 * [bg], [surface] и [surfaceHigh]: текст 14,9 и выше, тихий текст 5,4 и выше, синий призыв к действию
 * 5,3 и выше, зелёный 5,3, оранжевый 5,3, красный 5,1. Держит `ThemePaletteTest`.
 */
internal class KitPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val warn: Color,
    val danger: Color,
    val cobalt: Color,
    /** Подпись и значок на кобальтовой подложке: в темной он светлый, в светлой белый. */
    val onCobalt: Color,
    val line: Color,
    val selected: Color,
    val soft: Color,
    val faint: Color,
    val green: Color,
    val violet: Color,
    val greenSurface: Color,
    /**
     * Подложка карточки периода, выбранной владельцем 03.12: глубокая зелёная панель
     * (`tokens.json`, роль `hero`). Месяц рядом стоит на [surfaceHigh], период на ней.
     *
     * Это не [greenSurface]: тот бледный и остаётся подложкой правила повтора. Панель периода
     * тёмная в обеих темах, поэтому у неё свои роли текста: [periodText], [periodMuted],
     * [periodLine], [onPeriodGood].
     */
    val periodBg: Color,
    val periodText: Color,
    val periodMuted: Color,
    val periodLine: Color,
    val onPeriodGood: Color,
    val currentPeriodDanger: Color,
    val tipsBg: Color,
    val tipsText: Color,
    val errorBg: Color,
    val greenDeep: Color,
    val dangerDeep: Color,
    val scrim: Color,
    /**
     * Жёлтая полоса учебных данных. Цвет один в обеих темах: полоса стоит на всех вкладках
     * и должна читаться как предупреждение, а не как карточка темы.
     */
    val demoBg: Color,
    /** Текст и значки на жёлтой полосе: тёмные в обеих темах, иначе на жёлтом не читается. */
    val onDemo: Color,
)

/**
 * Палитра и типографика. Глубокий кобальт это цвет знака приложения, зелёный значит «можно тратить»,
 * песочный предупреждение, красный перерасход. Смысл цвета один и тот же на всех экранах.
 *
 * Цвета выдаются текущей палитрой, а не лежат константами с 29.11 (`B-45`): у приложения два вида,
 * и переключение темы перерисовывает всё само. Экран по-прежнему берёт цвет только здесь,
 * ни одно число цвета не живёт в экране (`ViewRulesTest`).
 */
object Kit {
    /**
     * Тёмный вид новой палитры (решение владельца 03.12, `B-285`): оттенки из `tokens.json`,
     * раздел `new.dark`. Слова владельца 09.12 (`B-398`): фон отдавал зелёным и был неприятен,
     * поэтому фон и подложки стали нейтральным графитом, а зелёный остался только смысловым:
     * «можно тратить», полоса в норме, панель текущего периода.
     */
    internal val Dark = KitPalette(
        isDark = true,
        bg = Color(0xFF0C161B),
        surface = Color(0xFF14232A),
        surfaceHigh = Color(0xFF1E323A),
        text = Color(0xFFF1F8F8),
        muted = Color(0xFFAEC2C7),
        accent = Color(0xFF7BE0C3),
        warn = Color(0xFFFFCA8B),
        danger = Color(0xFFFFA9B7),
        cobalt = Color(0xFF096853),
        onCobalt = Color(0xFFFFFFFF),
        line = Color(0xFF2A4148),
        selected = Color(0xFF19483F),
        soft = Color(0xFFCFE0E2),
        faint = Color(0xFF9CB6BD),
        green = Color(0xFF8CE0BD),
        violet = Color(0xFFC6AFFF),
        greenSurface = Color(0xFF213A32),
        periodBg = Color(0xFF103C3B),
        periodText = Color(0xFFF2FBF6),
        periodMuted = Color(0xFFBCD6C9),
        periodLine = Color(0xFF2E5748),
        onPeriodGood = Color(0xFF8FEBC2),
        currentPeriodDanger = Color(0xFFFFB1BE),
        tipsBg = Color(0xFF12241C),
        tipsText = Color(0xFFBDE8CF),
        errorBg = Color(0xFF3B2228),
        greenDeep = Color(0xFF23835C),
        dangerDeep = Color(0xFFC4444B),
        scrim = Color.Black.copy(alpha = 0.72f),
        demoBg = Color(0xFFFFD45C),
        onDemo = Color(0xFF2B2100),
    )

    /**
     * Светлый вид новой палитры: фон `#F2F4F7` (решение владельца 03.12), карточка белая,
     * подложка выше нейтральная `#E9EDF2`: зелёный сдвиг подложек убран 09.12 (`B-398`).
     * Текст и значки затемнены до контраста не ниже 4,5 на всех трёх подложках.
     */
    internal val Light = KitPalette(
        isDark = false,
        bg = Color(0xFFF1F6F5),
        surface = Color(0xFFFFFFFF),
        surfaceHigh = Color(0xFFE5EFED),
        text = Color(0xFF172521),
        muted = Color(0xFF4C5866),
        accent = Color(0xFF006458),
        warn = Color(0xFF824400),
        danger = Color(0xFFA82035),
        cobalt = Color(0xFF096853),
        onCobalt = Color(0xFFFFFFFF),
        line = Color(0xFFD3E3DF),
        selected = Color(0xFFD2F2E9),
        soft = Color(0xFF2C3644),
        faint = Color(0xFF5C6773),
        green = Color(0xFF096745),
        violet = Color(0xFF7250B2),
        greenSurface = Color(0xFFCFE9DA),
        periodBg = Color(0xFF103C3B),
        periodText = Color(0xFFF2FBF6),
        periodMuted = Color(0xFFBCD6C9),
        periodLine = Color(0xFF2E5748),
        onPeriodGood = Color(0xFF8FEBC2),
        currentPeriodDanger = Color(0xFFFFB1BE),
        tipsBg = Color(0xFFE4F3EA),
        tipsText = Color(0xFF14532D),
        errorBg = Color(0xFFFBE4E9),
        greenDeep = Color(0xFF084D2F),
        dangerDeep = Color(0xFF9E1B24),
        scrim = Color.Black.copy(alpha = 0.45f),
        demoBg = Color(0xFFFFD45C),
        onDemo = Color(0xFF2B2100),
    )

    private var palette: KitPalette by mutableStateOf(Dark)

    /**
     * Тёмная ли тема у выбранного вида: одно правило на палитру и на системные полосы.
     * `SYSTEM` значит «как на телефоне», остальные два вида телефон не слушают.
     */
    fun darkThemeOf(kind: ThemeKind, systemDark: Boolean): Boolean = when (kind) {
        ThemeKind.LIGHT -> false
        ThemeKind.DARK -> true
        ThemeKind.SYSTEM -> systemDark
    }

    /**
     * Выбрать палитру под тему профиля и настройку телефона. Зовётся один раз в корне интерфейса.
     * Пока выбор тот же, ничего не переписывается и лишней перерисовки нет.
     */
    fun useTheme(kind: ThemeKind, systemDark: Boolean) {
        val next = if (darkThemeOf(kind, systemDark)) Dark else Light
        if (next !== palette) palette = next
    }

    /** Тёмная ли тема сейчас: по ней красятся системные полосы телефона. */
    val dark: Boolean get() = palette.isDark

    val Bg: Color get() = palette.bg
    val Surface: Color get() = palette.surface
    val SurfaceHigh: Color get() = palette.surfaceHigh
    val Text: Color get() = palette.text
    val Muted: Color get() = palette.muted
    val Accent: Color get() = palette.accent
    val Warn: Color get() = palette.warn
    val Danger: Color get() = palette.danger
    val Cobalt: Color get() = palette.cobalt

    /** Подпись и значок на кобальтовой подложке: кнопка, выбранный чип, галочка, день календаря. */
    val OnCobalt: Color get() = palette.onCobalt

    /** Полоса-разделитель и подложка выбранного: из комплекта. */
    val Line: Color get() = palette.line
    val Selected: Color get() = palette.selected
    val Soft: Color get() = palette.soft

    /**
     * Тихий цвет для мелких подписей и разделительных заголовков: `#96A1B0` в тёмной теме,
     * `#5C6773` в светлой (решение владельца 09.12, `B-398`). Контраст на всех подложках держит
     * `ThemePaletteTest`.
     */
    val Faint: Color get() = palette.faint
    val Green: Color get() = palette.green
    val Violet: Color get() = palette.violet

    /**
     * Подложка периода, в котором человек находится сейчас: бледный приглушённый зелёный.
     * Не путать с [Green]: тот яркий и означает «можно тратить», а этот только выделяет текущий период.
     * Рамки нет, как и у синей подложки.
     */
    val GreenSurface: Color get() = palette.greenSurface

    /**
     * Подложка карточки периода: глубокая зелёная панель из выбранной палитры 03.12.
     * Месяц рядом стоит на [SurfaceHigh], поэтому две равные карточки различимы и без подписи.
     * Значки и суммы на панели берут цвета отсюда, а не [Text] и [Muted]: на тёмной
     * зелёной подложке обычный текст тёмной темы не читается в светлой.
     */
    val PeriodBg: Color get() = palette.periodBg
    val PeriodEnd: Color get() = Color(0xFF105B51)
    val PeriodText: Color get() = palette.periodText
    val PeriodMuted: Color get() = palette.periodMuted
    val PeriodLine: Color get() = palette.periodLine

    /** Полоса израсходованного лимита на зелёной панели: в норме и при перерасходе. */
    val OnPeriodGood: Color get() = palette.onPeriodGood
    val CurrentPeriodDanger: Color get() = palette.currentPeriodDanger

    /**
     * Затемнение под вопросом об опасном действии. Единственное затемнение в приложении:
     * разделы открываются экранами, а вопрос на миг ложится поверх того места, где его задали.
     * В светлой теме затемнение легче: 0,72 поверх белого не оставляет видно, где стоишь.
     */
    val Scrim: Color get() = palette.scrim

    /** Жёлтая полоса учебных данных: подложка и тёмный текст на ней. */
    val DemoBg: Color get() = palette.demoBg
    val OnDemo: Color get() = palette.onDemo

    /**
     * Оттенки, которые раньше задавались на месте: подложка совета, тёмная доля полосы,
     * тёмная доля перерасхода и полоса «не сохранено». Теперь у них одно имя на всё приложение.
     */
    val TipsBg: Color get() = palette.tipsBg
    val TipsText: Color get() = palette.tipsText
    val ErrorBg: Color get() = palette.errorBg
    val GreenDeep: Color get() = palette.greenDeep
    val DangerDeep: Color get() = palette.dangerDeep

    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space24 = 24.dp

    /** Поля экрана по спецификации § 12: 12 dp слева и справа, снизу до полосы вкладок. */
    val ScreenPad = Space12

    /**
     * Единственный просвет между блоками (`B-214`).
     *
     * Им же отделена полоса над содержимым (шапка месяца, наборы плана, части «Данных»)
     * от первого блока и он же стоит между блоками внутри листа: до 01.12 на одном экране
     * встречались 6, 10 и 12 dp, и блоки не вставали по одной линии.
     *
     * Меньшие числа 2, 4, 6, 8 остаются внутренними: строка карточки, подпись под числом,
     * плитки в ряду. Правило про них держит `KitSpacingTest`.
     */
    val BlockGap = 12.dp

    /** Область нажатия по спецификации § 12: меньше 48 dp не бывает. */
    val Touch = 48.dp
    val CompactButton = 36.dp

    /**
     * Высота ячейки быстрого выбора: две строки подписи 14 sp и поля по 8 dp.
     *
     * Число одно на все ряды выбора: пока высота шла от подписи, соседние кнопки в ряду
     * были разной высоты, и ряд выглядел нарисованным на глаз (слова владельца 08.12).
     * 56, а не 52: две строки по 18 sp и поля 16 dp дают 52 ровно, и на плотности 2,625
     * вторая строка не влезала в пиксель, подпись обрезалась многоточием (снимок s4).
     */
    val ChipCell = 56.dp
    val CategoryTileMin = 72.dp
    val CategoryTileIcon = 20.dp
    val SelectionStroke = 2.dp

    /** Скругления: малое поле, карточка, крупная карточка. */
    val RadiusSmall = 12.dp

    /** Чип и отметка: мелкое скругление внутри карточки. */
    val RadiusChip = 16.dp
    val RadiusTick = 6.dp
    val Radius = 18.dp
    val RadiusBig = 20.dp
}

/**
 * Подложки блоков листа записи (решение владельца 01.12, `B-221`).
 *
 * `[СЛОВА]` «почему все кнопки и блоки одинакового цвета: категории, +100 +500 +1000, с какого
 * счёта, периодичность». До волны 109 все группы стояли на `Kit.Surface`, и лист читался стеной
 * одинаковых плиток. Теперь у каждой группы своя подложка, и глаз отделяет вид записи от суммы,
 * счёта и правила повтора. Выбранная плитка по-прежнему залита действием: `Accent` у вида
 * и быстрых сумм, `Cobalt` у счёта.
 */
object KitSheet {
    /** Вид записи: трата, доход, перевод, погашение, досрочка, снятие. */
    val Kind = Kit.Surface

    /** Быстрые суммы: +100, +500, +1 000. */
    val Quick = Kit.SurfaceHigh

    /** Выбор счёта: откуда деньги. */
    val Account = Kit.Selected

    /** Периодичность: правило на будущее, а не разовая запись. */
    val Repeat = Kit.GreenSurface
}

/**
 * Подложка колонки на главном (решение владельца 03.12, `B-285`): месяц стоит на обычной
 * подложке выше [Kit.SurfaceHigh], текущий период на глубокой зелёной панели [Kit.PeriodBg],
 * выбранный прошлый или будущий остаётся синим, как было до 24.11.
 *
 * Две карточки перестали быть прозрачными: в выбранном виде месяц и период равны, и каждая
 * читается своей поверхностью. Прозрачного варианта больше нет.
 */
fun periodSurface(selected: Boolean, current: Boolean): Color = when {
    !selected -> Kit.SurfaceHigh
    current -> Kit.PeriodBg
    else -> Kit.Selected
}

/**
 * Нажатие, которое озвучивается одним узлом.
 *
 * Проверка деревом доступности показала: `clickable` и `semantics` на одном месте дают два узла.
 * Нажимаемый остаётся без подписи, подпись лежит рядом отдельным узлом, и озвучивание,
 * остановившись на нажимаемом, молчит. Поэтому здесь подпись и действие ставятся вместе:
 * `clearAndSetSemantics` убирает лишние узлы, а действие возвращается внутрь.
 *
 * Подпись обязательна: собирать её из трёх чисел карточки или двух строк ленты должен тот,
 * кто знает числа, а не озвучивание, читающее по одному слову.
 *
 * [selected] не null у плиток выбора: тогда у узла есть роль переключателя и состояние «выбрано»,
 * и диктор слышит, какой вариант выбран, а не только его название.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.accessibleClick(
    onClick: () -> Unit,
    description: String,
    role: Role = Role.Button,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean? = null,
): Modifier = this
    .then(
        if (onLongClick == null) {
            Modifier.clickable(onClick = onClick)
        } else {
            Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        },
    )
    .clearAndSetSemantics {
        contentDescription = description
        this.role = role
        if (selected != null) this.selected = selected
        semanticsOnClick(label = description) {
            onClick()
            true
        }
        if (onLongClick != null) {
            semanticsOnLongClick(label = description) {
                onLongClick()
                true
            }
        }
    }

/**
 * Нажатие с состоянием переключателя, которое озвучивается одним узлом.
 *
 * Обычная кнопка из [accessibleClick] сообщает только статичную подпись, поэтому диктор не слышит
 * состояние галочки и её изменения после нажатия. Здесь то же сворачивание лишних узлов, но
 * у узла есть [toggleableState] и роль [Role.Checkbox] или [Role.Switch] по умолчанию.
 * Для обычных кнопок этот модификатор не используется: их поведение остаётся прежним.
 *
 * Подпись по-прежнему обязательна и приходит из [description]; состояние диктор читает отдельно.
 */
fun Modifier.accessibleToggle(
    checked: Boolean,
    description: String,
    role: Role = Role.Checkbox,
    onToggle: () -> Unit,
): Modifier = this
    .toggleable(value = checked, role = role, onValueChange = { onToggle() })
    .clearAndSetSemantics {
        contentDescription = description
        this.role = role
        toggleableState = ToggleableState(checked)
        semanticsOnClick(label = description) {
            onToggle()
            true
        }
    }

/**
 * Закрытый слой под открытым листом (`B-171`, `B-189`).
 *
 * Лист рисуется поверх главного в той же композиции, а не отдельным окном. Поэтому без этого
 * правила в дереве доступности под открытой формой остаются шапка месяца, «Следующий месяц»,
 * лента и строки платежей: диктор читает команды экрана, которого человек не видит.
 *
 * [hidden] снимает с диктора всё поддерево: `hideFromAccessibility` помечает узел невидимым,
 * и обход доступности в него не заходит. Когда листа нет, правило выключено и модификатор
 * не добавляется: лишний узел семантики менял бы дерево главного и без листа.
 */
fun Modifier.behindSheet(hidden: Boolean): Modifier =
    if (hidden) {
        semantics { hideFromAccessibility() }
    } else {
        this
    }

/**
 * Шкала кеглей. Числа те же, что были в экранах, но теперь названы и меняются в одном месте.
 * Мелкий шаг 11-15 покрывает подписи и текст, дальше заголовок, крупное число и денежное число.
 */
object KitType {
    /** Самая мелкая подпись: даты под полосой, метки на графике. */
    const val Caption = 11f
    const val CaptionLine = 14f

    /** Подпись под числом и служебные строки. */
    const val Small = 12f

    /** Подпись поля и строка с пояснением. */
    const val Label = 13f

    /** Обычный текст и подписи строк. */
    const val Body = 14f

    /** Строка с числом и подписи кнопок. */
    const val Emphasis = 15f
    const val EmphasisLine = 20f

    /** Заголовок блока. */
    const val Title = 17f

    /** Заголовок экрана. */
    const val Big = 22f

    /** Денежное число блока. */
    const val Number = 30f

    /** Высота строки пояснения под полем: 13 sp текст, 18 sp строка. */
    const val NoteLine = 18f
}

/**
 * Кегль подписи, который не растёт без предела вместе с системным шрифтом.
 *
 * Нужен там, где на подпись отведена жёсткая доля ширины: четыре вкладки внизу, шесть столбцов
 * водопада, три плитки вида записи. При шрифте 2,0 «Данные», «Кредиты» и «Досрочка» иначе
 * рвутся посередине слова или теряют последние буквы. Физический размер держим около
 * `baseSp * fontScale`, но не меньше `minSp`, чтобы подпись оставалась читаемой.
 */
fun cappedTextSp(baseSp: Float, fontScale: Float, minSp: Float): Float =
    (baseSp / maxOf(1f, fontScale)).coerceAtLeast(minSp)

/**
 * Кегль денежного числа в блоке шириной в половину экрана: на экране число не растёт.
 *
 * Сумма «50 000,00 ₽» стоит там, где места мало, а копейки обязательны. Если число растёт
 * вместе с системным шрифтом, оно перестаёт влезать и знак ₽ уезжает на вторую строку.
 * Поэтому делим на масштаб: на экране число остаётся того же размера, что при обычном шрифте,
 * а подписи рядом растут как обычно. Решение владельца 28.11: сумма мельче, блоки рядом.
 *
 * При шрифте меньше обычного ничего не делим: число мельчает вместе со всем текстом.
 */
fun moneyAmountSp(baseSp: Float, fontScale: Float): Float = baseSp / maxOf(1f, fontScale)

/**
 * Ступень системного шрифта: одна таблица порогов на всё приложение (`B-30`).
 *
 * Системные ступени Android: 0,85 мелкий, 1,0 обычный, 1,15 крупный, 1,3 самый крупный
 * из обычных, 1,8 и 2,0 для слабого зрения. Порог 1,25 стоит на 0,05 ниже ступени 1,3:
 * 1,15 остаётся в две колонки, а 1,3 и любое своё число между ступенями уже получают столбец.
 *
 * До волны 38 пороги были разные и ничем не держались: 1,25 в двух файлах, 1,5 в четырёх,
 * а нижняя панель и плитки категорий считали по-своему. Человек со ступенью 1,3 видел
 * на главном строку в две колонки, хотя подпись уже не влезала. Числа держит `FontStepTest`,
 * а `ViewRulesTest` не даёт вернуть порог числом в экран.
 */
enum class FontStep {
    /** До 1,25: подпись слева, число справа, плитки категорий в четыре колонки. */
    NORMAL,

    /** От 1,25: подпись встаёт над числом, плитки категорий в три колонки. */
    BIG,

    /** От 1,8: плитки категорий в две колонки, подпись в треть ширины не влезает. */
    HUGE;

    /** Крупный ли шрифт: с этой ступени строка в две колонки не помещается. */
    val isBig: Boolean get() = this != NORMAL
}

/** Ступень по системному масштабу шрифта. Единственное место, где записаны пороги. */
fun fontStepOf(fontScale: Float): FontStep = when {
    fontScale >= 1.8f -> FontStep.HUGE
    fontScale >= 1.25f -> FontStep.BIG
    else -> FontStep.NORMAL
}

/** Заголовок экрана: крупно, без канцелярита. */
@Composable
fun KitTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = Kit.Text, fontSize = KitType.Big.sp, fontWeight = FontWeight.SemiBold)
}

/** Подпись: то, что человек читает перед числом. */
@Composable
fun KitLabel(text: String, modifier: Modifier = Modifier, color: Color = Kit.Muted) {
    Text(text, modifier = modifier, color = color, fontSize = KitType.Body.sp)
}

/**
 * Рубли с копейками, если они не нулевые. Округление только при показе (FIN-MONEY).
 * Знак берётся от всей суммы: −0,01 ₽ это минус одна копейка, а не плюс одна,
 * иначе январь в книге владельца показывался бы прибылью.
 */
fun rubText(k: Kop): String {
    val abs = kotlin.math.abs(k.v)
    val kop = abs % 100
    val rubles = abs / 100
    val tail = if (kop == 0L) "" else "," + kop.toString().padStart(2, '0')
    return (if (k.v < 0) "−" else "") + groupedRubles(rubles) + tail
}

/**
 * Рубли целым числом, без копеек. Округление половины от нуля, тем же правилом, что и в расчёте.
 *
 * Нужно там, где человек смотрит большие суммы и копейки не помогают: главный экран,
 * таблица плана на годы вперёд, капитал, виджет. Точные копейки остаются при вводе,
 * в ленте записей, в сверке и в отчётах. Решение владельца 28.11.
 *
 * Минус меньше рубля превращается в ноль без знака: «−0 ₽» читается как ошибка.
 */
fun rubRoundText(k: Kop): String = rublesText(rubRoundValue(k))

/** Рубли целым числом по тому же правилу, что [rubRoundText]: половина от нуля. */
fun rubRoundValue(k: Kop): Long = if (k.v >= 0) (k.v + 50) / 100 else -((-k.v + 50) / 100)

/** Печать рублей, уже округлённых до целого: разряды по три и минус впереди. */
fun rublesText(rubles: Long): String = (if (rubles < 0) "−" else "") + groupedRubles(kotlin.math.abs(rubles))

/** Разряды по три через узкий неразрывный пробел: 17\u202F327. */
private fun groupedRubles(rubles: Long): String =
    rubles.toString().reversed().chunked(3).joinToString("\u202F").reversed()

/** Ставка в процентах без потери десятых: 2790 б.п. это «27,9%». */
fun rateText(bp: Bp): String {
    val whole = bp.v / 100
    val tail = bp.v % 100
    return when {
        tail == 0 -> whole.toString() + "%"
        tail % 10 == 0 -> whole.toString() + "," + (tail / 10) + "%"
        else -> whole.toString() + "," + tail.toString().padStart(2, '0') + "%"
    }
}

/** Карточка-подложка: один смысловой блок на экране. */
@Composable
fun KitCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    /** Подпись карточки для озвучивания. Без неё нажимаемая карточка читается безымянной. */
    talk: String? = null,
    /** Как раскладывать содержимое по высоте. Нужно карточкам с заданной высотой. */
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    /**
     * Свой цвет подложки у плашек: совет, предупреждение, справка (слова владельца 09.12,
     * `B-400`). null значит обычная карточка.
     */
    tint: Color? = null,
    content: @Composable () -> Unit,
) {
    val press = when {
        onClick == null -> Modifier
        talk != null -> Modifier.accessibleClick(onClick, talk)
        else -> Modifier.clickable { onClick() }
    }
    val base = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(Kit.Radius))
        .background(tint ?: Kit.Surface)
        .then(press)
        .padding(16.dp)
    Column(base, verticalArrangement = verticalArrangement) { content() }
}

/**
 * Строка: подпись слева, число справа, чтобы взгляд шёл по одной вертикали.
 *
 * Нажимаемая строка получает стрелку справа. Это одна и та же стрелка, что у заголовка
 * карточки: так человек видит, что строка ведёт дальше, и не ищет слово «открыть» цветом
 * действия. Слова-ссылки вроде «открыть» и «сравнить» убраны (слова владельца 08.12).
 *
 * При системном шрифте от 1,5 число встаёт под подписью на всю ширину: в половине строки оно
 * иначе обрезается (например «7 кредитов · 130 171 ₽ в месяц»). Ни подпись, ни число
 * не сжимаются в ноль.
 */
@Composable
fun KitRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    valueColor: Color = Kit.Text,
    onClick: (() -> Unit)? = null,
    /**
     * Значение длиннее половины строки: название и значение идут друг под другом.
     *
     * Нужно там, где значение это фраза из полей: диапазон дохода с оценкой занимает две трети
     * ширины, и в двух колонках от названия остаётся одна буква в столбик (`w65-02`).
     */
    wide: Boolean = false,
    /** Строка раскрывает список на месте: стрелка вниз или вверх вместо стрелки перехода. */
    expanded: Boolean? = null,
    /** Стрелка справа. По умолчанию у нажимаемой строки: без неё строка не выглядит входом. */
    chevron: Boolean = onClick != null,
) {
    val stacked = wide || fontStepOf(androidx.compose.ui.platform.LocalDensity.current.fontScale).isBig
    val description = if (value == null) label else "$label: $value"
    val arrow = when (expanded) {
        true -> KitIcon.UP
        false -> KitIcon.DOWN
        null -> KitIcon.RIGHT
    }
    val base = modifier
        .fillMaxWidth()
        .heightIn(min = Kit.Touch)
        .then(
            if (onClick != null) {
                Modifier.accessibleClick(onClick, description)
            } else {
                Modifier.semantics(mergeDescendants = true) { contentDescription = description }
            },
        )
        .padding(vertical = 6.dp)
    if (stacked) {
        Row(base, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                KitLabel(label)
                if (value != null) {
                    Text(value, color = valueColor, fontSize = KitType.Title.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (chevron) KitChevron(arrow)
        }
    } else {
        Row(
            base,
            horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Подпись и число делят строку поровну: число больше не забирает ширину у подписи.
            // До 08.12 число мерилось первым во всю ширину, и «Ипотека ВТБ» ломалась на «Ипот»
            // и «ека» (снимок s16). Длинное число экран складывает в два этажа через `wide`.
            // Просвет 8 dp держит их врозь на 320 dp (`B-19`).
            KitLabel(label, Modifier.weight(0.5f))
            if (value != null) {
                Text(
                    value,
                    Modifier.weight(0.5f),
                    color = valueColor,
                    fontSize = KitType.Emphasis.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
            if (chevron) KitChevron(arrow)
        }
    }
}

/**
 * Стрелка перехода: один рисунок на строки, заголовки карточек и входы.
 *
 * До 08.12 заголовок карточки рисовал «›» текстом 20 sp, а строка не рисовала ничего:
 * стрелки были разного размера и весили по-разному. Теперь рисунок один и размер один.
 */
@Composable
fun KitChevron(icon: KitIcon = KitIcon.RIGHT, color: Color = Kit.Muted) {
    KitIconView(icon, color, 16.dp)
}

/**
 * Переключатель включено-выключено: одна форма на все экраны.
 *
 * До 08.12 в «Настройках» включённое состояние было словом «да» цветом действия, и оно читалось
 * как ссылка, а в «Плане» уже стоял этот переключатель. Теперь вид один: рамка 40 на 22 dp,
 * кружок 18 dp, выключенный серый, включённый на подложке действия.
 */
@Composable
fun KitSwitch(on: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier
            .width(40.dp)
            .height(22.dp)
            .background(if (on) Kit.Accent else Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (on) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .width(18.dp)
                .height(18.dp)
                .background(if (on) Kit.Bg else Kit.Muted, RoundedCornerShape(Kit.RadiusSmall)),
        )
    }
}

/** Строка с переключателем: подпись слева, сам переключатель справа. */
@Composable
fun KitSwitchRow(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    tag: String? = null,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .accessibleClick(
                { onChange(!checked) },
                label + if (checked) ", включено" else ", выключено",
                role = Role.Switch,
            )
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(vertical = Kit.Space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        Text(label, Modifier.weight(1f), color = Kit.Text, fontSize = KitType.Emphasis.sp)
        KitSwitch(checked)
    }
}

/**
 * Сколько строк занимает подпись кнопки или чипа при системном шрифте [fontScale].
 *
 * Решение владельца 05.12 (`B-315`): «Речь не про шрифт 2.0, а про 1.0». На обычном шрифте подпись
 * стоит одной строкой с многоточием, полное имя остаётся в озвучке; с 1,25 подпись переносится,
 * как раньше, потому что обрезать слово на крупном шрифте значит спрятать его от человека.
 */
internal fun labelMaxLines(fontScale: Float): Int = if (fontStepOf(fontScale).isBig) 2 else 1

/** Переносится ли подпись на вторую строку: только на крупном шрифте (`B-315`). */
internal fun labelWraps(fontScale: Float): Boolean = fontStepOf(fontScale).isBig

/**
 * Кнопка действия: одна на экран, заметная. Вторая кнопка рядом с ней делается вторичной,
 * иначе два кобальтовых прямоугольника спорят за внимание и непонятно, что главное.
 *
 * Геометрия задаётся здесь и только здесь: минимум 48 dp, горизонтальный отступ 16 dp. Малая кнопка
 * (`small`) это минимум 36 dp в высоту и 12 dp по бокам: так рисуются «+ Операция» и подобные.
 * Экран не имеет права рисовать кнопку сам: именно из-за этого «Дальше» в мастере
 * был плашкой 60 на 19 dp с текстом по краям (ревью 28.11, пункт 1).
 */
@Composable
fun KitButton(
    text: String,
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
    danger: Boolean = false,
    small: Boolean = false,
    icon: KitIcon? = null,
    enabled: Boolean = true,
    fullWidth: Boolean = false,
    description: String = text,
    // Растянуть фон на всю высоту, которую дал родитель (равные кнопки в паре).
    fillHeight: Boolean = false,
    onClick: () -> Unit,
) {
    val minHeight = if (small) Kit.CompactButton else Kit.Touch
    val pad = if (small) Kit.Space12 else Kit.Space16
    // Ширину задаёт только [fullWidth], а не модификатор вызывающего: иначе кнопка в паре
    // растягивается на весь остаток строки и вторая уезжает за экран.
    Box(
        (if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .then(modifier)
            .heightIn(min = Kit.Touch)
            .widthIn(min = Kit.Touch)
            .then(
                if (enabled) Modifier.accessibleClick(onClick, description)
                else Modifier.semantics { disabled() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            (if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier)
                .heightIn(min = minHeight)
                .widthIn(min = Kit.Touch)
                .background(
                    when {
                        !enabled -> Kit.SurfaceHigh.copy(alpha = 0.5f)
                        danger -> Kit.ErrorBg
                        secondary -> Kit.SurfaceHigh
                        else -> Kit.Cobalt
                    },
                    RoundedCornerShape(Kit.RadiusSmall),
                )
                .padding(horizontal = pad, vertical = Kit.Space8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (icon != null) {
                Arrangement.spacedBy(Kit.Space8, Alignment.CenterHorizontally)
            } else {
                Arrangement.Center
            },
        ) {
            if (icon != null) {
                KitIconView(icon, when {
                    !enabled -> Kit.Muted
                    secondary || danger -> Kit.Text
                    else -> Kit.OnCobalt
                }, if (small) 14.dp else 16.dp)
            }
            Text(
                text,
                color = when {
                    !enabled -> Kit.Muted
                    danger -> Kit.Danger
                    secondary -> Kit.Text
                    else -> Kit.OnCobalt
                },
                fontSize = (if (small) KitType.Label else KitType.Emphasis).sp,
                fontWeight = if (secondary) FontWeight.Medium else FontWeight.SemiBold,
                lineHeight = (if (small) KitType.NoteLine else KitType.EmphasisLine).sp,
                // Решение владельца 05.12 (`B-315`): на обычном шрифте подпись одна строка с
                // многоточием, полное имя читает диктор (оно в `description`). С 1,25 подпись
                // переносится, как с волны 104 (`B-201`): там обрезать слово нельзя.
                maxLines = labelMaxLines(androidx.compose.ui.platform.LocalDensity.current.fontScale),
                softWrap = labelWraps(androidx.compose.ui.platform.LocalDensity.current.fontScale),
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Для двух соседних команд с короткими подписями. */
@Composable
internal fun KitActionPair(
    modifier: Modifier = Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (stackActionPair(maxWidth.value, scale)) {
            Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                first(Modifier.weight(1f))
                second(Modifier.weight(1f))
            }
        }
    }
}

internal fun stackActionPair(widthDp: Float, fontScale: Float): Boolean =
    widthDp < 264f || fontStepOf(fontScale) != FontStep.NORMAL

/**
 * Размер ячейки быстрого выбора. Задаёт [KitChipFlow]; вне ряда чип меряется по подписи.
 */
internal data class ChipCell(val width: Dp, val height: Dp?)

/** Ячейка ряда быстрого выбора: одна на все чипы ряда. */
internal val LocalChipCell = compositionLocalOf<ChipCell?> { null }

/**
 * Сколько столбцов у быстрого выбора.
 *
 * Два на телефоне, три на планшете; один, когда места совсем мало или шрифт крупный.
 * Порог считается по ширине содержимого, а не экрана: на 360 dp внутри карточки остаётся
 * 304 dp, и две доли по 148 dp ещё читаются. Уже 280 dp две подписи в ряд не влезают.
 */
internal fun chipColumns(widthDp: Float, fontScale: Float): Int = when {
    fontStepOf(fontScale) != FontStep.NORMAL -> 1
    widthDp < 280f -> 1
    widthDp >= 600f -> 3
    else -> 2
}

/**
 * Чип выбора: один вид на все разделы (`B-19`).
 *
 * До волны 38 чип рисовали на месте семь разных файлов: в одном он был 22 dp в высоту с текстом
 * без отступов, в другом 38, в третьем 48; по цвету тоже расходились. Здесь одна геометрия:
 * высота касания 48 dp из кита, отступы 12 на 8, радиус 12 dp. Нажатие и озвучивание идут
 * одним узлом через [accessibleClick], поэтому диктор читает чип, а не отдельный текст рядом.
 *
 * В ряду [KitChipFlow] чип получает ширину и высоту ячейки: все варианты одного ряда
 * одного размера и стоят по сетке (слова владельца 08.12). Подпись тогда переносится на вторую
 * строку: обрезать вариант многоточием значит спрятать его от человека.
 */
@Composable
fun KitChip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    tag: String? = null,
    /** Подпись для озвучивания, если она длиннее текста на чипе. */
    talk: String? = null,
    onClick: () -> Unit,
) {
    val cell = LocalChipCell.current
    Box(
        modifier
            .then(if (cell != null) Modifier.width(cell.width) else Modifier)
            .then(if (cell?.height != null) Modifier.height(cell.height) else Modifier)
            .heightIn(min = Kit.Touch)
            .widthIn(min = Kit.Touch)
            .background(if (selected) Kit.Selected else Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onClick, (talk ?: text) + if (selected) ", выбрано" else "")
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = Kit.Space12, vertical = Kit.Space8),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) Kit.Accent else Kit.Text,
            fontSize = KitType.Body.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            // В сетке подпись переносится на вторую строку, вне сетки живёт прежнее правило:
            // одна строка с многоточием, полное имя читает диктор (`B-315`).
            maxLines = if (cell != null) 2 else if (labelWraps(androidx.compose.ui.platform.LocalDensity.current.fontScale)) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Сетка быстрого выбора: ряды равных ячеек, которые переносятся по ширине.
 *
 * До 08.12 ряд шёл по ширине подписи: в одном ряду «Нет», «Освободившиеся платежи»
 * и «После закрытия кредита» были тремя разными прямоугольниками, и сетки не было видно.
 * Теперь ширина ячейки считается от ширины ряда и числа столбцов, высота у всех одна.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KitChipFlow(
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val gap = Kit.Space8
        val columns = chipColumns(maxWidth.value, scale)
        // Считаем в точках экрана: две доли и просвет должны влезть в ширину без переноса
        // из-за округления. В dp остаток мог превысить ширину на одну точку.
        val cellPx = with(density) {
            (((maxWidth - gap * (columns - 1)).toPx() / columns).toInt()).coerceAtLeast(1)
        }
        val cell = ChipCell(
            width = with(density) { cellPx.toDp() },
            height = if (columns == 1) null else Kit.ChipCell,
        )
        CompositionLocalProvider(LocalChipCell provides cell) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
                content = content,
            )
        }
    }
}

/**
 * Слово при числе: 1 категория, 2 категории, 5 категорий.
 *
 * Одно правило на всё приложение: подписи со счётчиками стоят в нескольких разделах, и склонение
 * не должно зависеть от места. Числа с хвостом 11-14 всегда берут форму «many».
 */
fun countWord(n: Int, one: String, two: String, many: String): String {
    val tail = n % 100
    if (tail in 11..14) return many
    return when (n % 10) {
        1 -> one
        2, 3, 4 -> two
        else -> many
    }
}
