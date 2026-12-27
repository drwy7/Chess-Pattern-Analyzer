package com.chesspattern.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chesspattern.ui.theme.GoldSoft
import com.chesspattern.ui.theme.MintSoft
import com.chesspattern.ui.theme.PieceBlack
import com.chesspattern.ui.theme.PieceWhite
import com.chesspattern.ui.theme.Violet
import com.chesspattern.ui.theme.VioletSoft
import kotlinx.coroutines.launch

/**
 * Логотип-слон и переключатель темы.
 *
 * Светлая тема — белый слон на фиолетовом медальоне. При нажатии чёрный слон
 * влетает справа, «съедает» белого (тот улетает вверх-влево и тает), медальон
 * становится золотым — тема переключается на тёмную. Обратно — та же сцена
 * наоборот. Всё на Compose-анимации, без Lottie и ассетов.
 */
@Composable
fun BishopLogo(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
) {
    var target by remember { mutableStateOf<Boolean?>(null) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    val badgeLight = Violet
    val badgeDark = GoldSoft
    val ringLight = GoldSoft
    val ringDark = MintSoft

    fun toggle() {
        if (target != null) return
        val next = !darkTheme
        target = next
        scope.launch {
            progress.snapTo(0f)
            var flipped = false
            progress.animateTo(1f, tween(durationMillis = 780, easing = LinearEasing)) {
                if (!flipped && value >= 0.5f) {
                    flipped = true
                    onToggleTheme()
                }
            }
            progress.snapTo(0f)
            target = null
        }
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Логотип-слон: переключить тему" }
            .clickable(onClick = ::toggle),
    ) {
        val r = this.size.minDimension / 2f
        val c = center
        val p = progress.value
        val incoming = target

        fun badgeFor(dark: Boolean) = if (dark) badgeDark else badgeLight
        fun ringFor(dark: Boolean) = if (dark) ringDark else ringLight

        val badgeColor = if (incoming == null) {
            badgeFor(darkTheme)
        } else {
            lerp(badgeFor(!incoming), badgeFor(incoming), p)
        }
        val ringColor = if (incoming == null) {
            ringFor(darkTheme)
        } else {
            lerp(ringFor(!incoming), ringFor(incoming), p)
        }

        // Медальон: круг, кольцо-обводка и тонкий внутренний кант.
        drawCircle(badgeColor, radius = r * 0.96f, center = c)
        drawCircle(ringColor, radius = r * 0.93f, center = c, style = Stroke(width = r * 0.07f))
        drawCircle(
            ringColor.copy(alpha = 0.25f),
            radius = r * 0.80f,
            center = c,
            style = Stroke(width = r * 0.016f),
        )

        val unit = r * 1.62f / 100f
        val clip = Path().apply { addOval(Rect(c.x - r * 0.93f, c.y - r * 0.93f, c.x + r * 0.93f, c.y + r * 0.93f)) }

        clipPath(clip) {
            if (incoming == null) {
                drawBishopGlyph(
                    fill = if (darkTheme) PieceBlack else PieceWhite,
                    cut = badgeColor,
                    center = c,
                    unit = unit,
                )
            } else {
                val q = (p / 0.5f).coerceAtMost(1f)
                // Улетающий «съеденный» слон: вверх-влево, с поворотом и растворением.
                drawBishopGlyph(
                    fill = if (incoming) PieceWhite else PieceBlack,
                    cut = badgeColor,
                    center = c,
                    unit = unit,
                    dx = -r * 1.0f * q,
                    dy = -r * 0.55f * q,
                    rotation = -32f * q,
                    alpha = (1f - q * q).coerceAtLeast(0f),
                )
                // Слон-победитель влетает справа и встаёт в центр.
                drawBishopGlyph(
                    fill = if (incoming) PieceBlack else PieceWhite,
                    cut = badgeColor,
                    center = c,
                    unit = unit,
                    dx = r * 1.9f * (1f - q),
                    dy = -r * 0.12f * (1f - q),
                    rotation = 14f * (1f - q),
                    alpha = 1f,
                )
            }
        }
    }
}

/** Силуэт слона в системе координат 100×100: шарик, голова с прорезью, тело, воротник, подставка. */
internal fun DrawScope.drawBishopGlyph(
    fill: Color,
    cut: Color,
    center: Offset,
    unit: Float,
    dx: Float = 0f,
    dy: Float = 0f,
    rotation: Float = 0f,
    alpha: Float = 1f,
) {
    withTransform({
        translate(center.x + dx, center.y + dy)
        rotate(rotation, pivot = Offset.Zero)
        scale(unit, unit, pivot = Offset.Zero)
        translate(-50f, -50f)
    }) {
        val glyph = fill.copy(alpha = fill.alpha * alpha)
        drawCircle(glyph, radius = 4.4f, center = Offset(50f, 13.4f))
        drawCircle(glyph, radius = 11.2f, center = Offset(50f, 27.6f))

        val body = Path().apply {
            moveTo(43f, 37.5f)
            cubicTo(42f, 49f, 33f, 61f, 30.5f, 72f)
            lineTo(69.5f, 72f)
            cubicTo(67f, 61f, 58f, 49f, 57f, 37.5f)
            close()
        }
        drawPath(body, glyph)
        drawRoundRect(
            color = glyph,
            topLeft = Offset(27f, 72f),
            size = Size(46f, 7.5f),
            cornerRadius = CornerRadius(3.6f, 3.6f),
        )
        drawRoundRect(
            color = glyph,
            topLeft = Offset(20f, 81.5f),
            size = Size(60f, 9f),
            cornerRadius = CornerRadius(4.5f, 4.5f),
        )

        // Прорезь на голове — «трещина» епископской митры.
        drawLine(
            color = cut.copy(alpha = cut.alpha * alpha),
            start = Offset(41.5f, 37f),
            end = Offset(58.5f, 17.6f),
            strokeWidth = 3.6f,
            cap = StrokeCap.Round,
        )
    }
}
