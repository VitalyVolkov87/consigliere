package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Цвета знака из `assets/branding`. Кобальт знака `#1B3B6F` и кобальт кнопок `#2A4FC2`
 * это два разных цвета, и оба остаются как есть (решение владельца 28.11, `B-77`).
 *
 * Знак рисуется кодом из своих путей, а не картинкой: один и тот же вид на всех целях,
 * ничего не грузится из сети, и в круге нет углов квадратной подложки.
 */
object Brand {
    /** Фон знака: глубокий кобальт принятого комплекта. */
    val Sign = Color(0xFF1B3B6F)

    /** Три столбца диаграммы за силуэтом. */
    val Bar = Color(0xFFE3EAF9)

    /** Четвёртый столбец: он выделен светлее остальных. */
    val BarAccent = Color(0xFF5F9FFE)

    /** Силуэт: тёмная фигура за лицом. */
    val Body = Color(0xFF000000)

    /** Шляпа и её тень. */
    val Hat = Color(0xFF051C50)

    /** Лицо и воротник: один и тот же цвет во всех цветных версиях. */
    val Face = Color(0xFFF3F3F3)

    /** Тень под воротником. */
    val Shadow = Color(0xFF97999B)

    /** Галстук. */
    val Tie = Color(0xFF1D2129)
}

/** Слой знака: путь и его заливка. */
private class MarkLayer(val color: Color, val path: Path)

/** Путь из строки разметки SVG. Обводки в знаке нет, заливка по правилу evenodd, как в исходнике. */
private fun markPath(data: String): Path =
    PathParser().parsePathString(data).toPath().also { it.fillType = PathFillType.EvenOdd }

/**
 * Слои маскота в порядке исходника. Разбор путей идёт один раз за запуск: строки большие,
 * а рисуются они каждый кадр.
 */
private val markLayers: List<MarkLayer> by lazy {
    listOf(
        MarkLayer(Brand.Bar, markPath(BrandPaths.BAR_1)),
        MarkLayer(Brand.Bar, markPath(BrandPaths.BAR_2)),
        MarkLayer(Brand.Bar, markPath(BrandPaths.BAR_3)),
        MarkLayer(Brand.BarAccent, markPath(BrandPaths.BAR_4)),
        MarkLayer(Brand.Bar, markPath(BrandPaths.BASELINE)),
        MarkLayer(Brand.Body, markPath(BrandPaths.BODY)),
        MarkLayer(Brand.Hat, markPath(BrandPaths.HAT)),
        MarkLayer(Brand.Face, markPath(BrandPaths.FACE)),
        MarkLayer(Brand.Face, markPath(BrandPaths.SHIRT)),
        MarkLayer(Brand.Shadow, markPath(BrandPaths.SHADOW)),
        MarkLayer(Brand.Tie, markPath(BrandPaths.TIE)),
    )
}

/** Шляпа малого знака: единственный путь в квадрате 24. */
private val hatPath: Path by lazy { markPath(BrandPaths.HAT_ONLY) }

/**
 * Знак приложения: маскот в кобальтовом круге. Размер задаёт вызывающий, форма всегда круглая.
 *
 * [talk] это подпись для озвучивания: знак несёт название приложения, а не украшает экран,
 * поэтому без подписи он не остаётся.
 */
@Composable
fun BrandMark(
    size: Dp = 176.dp,
    modifier: Modifier = Modifier,
    talk: String = "Консильери, знак приложения",
) {
    Canvas(modifier.size(size).semantics { contentDescription = talk }) {
        val side = this.size.minDimension
        drawCircle(Brand.Sign, radius = side / 2f, center = center)
        val k = side / BrandPaths.MARK_BOX
        withTransform({ scale(k, k, pivot = Offset.Zero) }) {
            markLayers.forEach { layer -> drawPath(layer.path, layer.color) }
        }
    }
}

/**
 * Шляпа из `assets/branding/svg/small-mark.svg`: знак для пустых состояний.
 *
 * Та же шляпа стоит в уведомлениях и в строке состояния, поэтому пустой экран узнаётся
 * как часть приложения, а не как сломанная страница.
 */
@Composable
fun BrandHat(size: Dp = 44.dp, modifier: Modifier = Modifier, color: Color = Kit.Faint) {
    Canvas(modifier.size(size)) {
        val side = this.size.minDimension
        val k = side / BrandPaths.HAT_BOX
        withTransform({ scale(k, k, pivot = Offset.Zero) }) {
            drawPath(hatPath, color)
        }
    }
}
