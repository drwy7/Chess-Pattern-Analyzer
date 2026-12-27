package com.chesspattern.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Фон приложения: вертикальный градиент + три медленно дышащие «ауры»
 * (фиолетовая, мятная, золотая). Живёт за всеми экранами, создаёт глубину
 * и не мешает читать контент.
 */
@Composable
fun AppBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkPalette()
    val primary = scheme.primary
    val tertiary = scheme.tertiary
    val secondary = scheme.secondary

    val transition = rememberInfiniteTransition(label = "ambient")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "drift",
    )

    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height

            if (dark) {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF0C0719), Color(0xFF150C2E), Color(0xFF090513)),
                        start = Offset(0f, 0f),
                        end = Offset(0f, h),
                    ),
                )
            } else {
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(Color(0xFFF5EEFF), Color(0xFFFDFBFF), Color(0xFFEEF6FF)),
                        start = Offset(0f, 0f),
                        end = Offset(0f, h),
                    ),
                )
            }

            // Верхняя фиолетовая аура (медленно плывёт вправо-влево).
            val violetAlpha = if (dark) 0.36f else 0.30f
            val vx = w * (0.88f - 0.10f * drift)
            val vy = h * (0.05f + 0.03f * drift)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(primary.copy(alpha = violetAlpha), Color.Transparent),
                    center = Offset(vx, vy),
                    radius = w * 0.85f,
                ),
                radius = w * 0.85f,
                center = Offset(vx, vy),
            )

            // Мятная аура внизу слева.
            val mx = w * (0.02f + 0.12f * drift)
            val my = h * (0.86f - 0.05f * drift)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(tertiary.copy(alpha = if (dark) 0.20f else 0.22f), Color.Transparent),
                    center = Offset(mx, my),
                    radius = w * 0.80f,
                ),
                radius = w * 0.80f,
                center = Offset(mx, my),
            )

            // Золотой блик.
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(secondary.copy(alpha = if (dark) 0.20f else 0.15f), Color.Transparent),
                    center = Offset(w * 0.14f, h * 0.20f),
                    radius = w * 0.42f,
                ),
                radius = w * 0.42f,
                center = Offset(w * 0.14f, h * 0.20f),
            )
        }
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides scheme.onBackground,
        ) {
            content()
        }
    }
}
