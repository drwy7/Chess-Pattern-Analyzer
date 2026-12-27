package com.chesspattern.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chesspattern.ui.theme.BoardDarkSquare
import com.chesspattern.ui.theme.BoardDarkSquareDark
import com.chesspattern.ui.theme.BoardLightSquare
import com.chesspattern.ui.theme.BoardLightSquareDark
import com.chesspattern.ui.theme.PieceBlack
import com.chesspattern.ui.theme.PieceWhite
import kotlin.math.exp
import kotlin.math.roundToInt

/** Тёмная ли палитра сейчас (тема переключается внутри приложения, не по системе). */
@Composable
internal fun isDarkPalette(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** FEN → 64 клетки (null — пусто). Индексация: слева направо, сверху вниз (8-й ряд первым). */
internal fun parseFenBoard(fen: String): List<Char?> {
    val board = ArrayList<Char?>(64)
    val rows = fen.substringBefore(' ').split('/')
    for (row in rows) {
        for (ch in row) {
            if (ch.isDigit()) {
                repeat(ch.digitToInt().coerceAtMost(8)) { board.add(null) }
            } else {
                board.add(ch)
            }
        }
    }
    while (board.size < 64) board.add(null)
    return board.take(64)
}

private fun chessGlyph(piece: Char): String = when (piece.lowercaseChar()) {
    'k' -> "♚"
    'q' -> "♛"
    'r' -> "♜"
    'b' -> "♝"
    'n' -> "♞"
    else -> "♟"
}

/**
 * Шахматная доска из FEN: клетки, фигуры (Unicode-глифы с обводкой).
 * Если передан [onSquareTap] — доска интерактивная (тап по клетке возвращает
 * индекс 0..63, нумерация слева-направо сверху-вниз). [selected] подсвечивает клетку.
 */
@Composable
fun ChessBoard(
    fen: String,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onSquareTap: ((Int) -> Unit)? = null,
) {
    val dark = isDarkPalette()
    val lightSquare = if (dark) BoardLightSquareDark else BoardLightSquare
    val darkSquare = if (dark) BoardDarkSquareDark else BoardDarkSquare
    val pieces = remember(fen) { parseFenBoard(fen) }
    val measurer = rememberTextMeasurer()
    val highlight = MaterialTheme.colorScheme.primary

    Canvas(
        modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).then(
            if (onSquareTap != null) {
                Modifier.pointerInput(fen, onSquareTap) {
                    detectTapGestures { position ->
                        val side = size.width / 8f
                        val col = (position.x / side).toInt().coerceIn(0, 7)
                        val row = (position.y / side).toInt().coerceIn(0, 7)
                        onSquareTap(row * 8 + col)
                    }
                }
            } else {
                Modifier
            },
        ),
    ) {
        val s = size.width / 8f
        for (row in 0..7) {
            for (col in 0..7) {
                drawRect(
                    color = if ((row + col) % 2 == 0) lightSquare else darkSquare,
                    topLeft = Offset(col * s, row * s),
                    size = Size(s, s),
                )
            }
        }

        if (selected != null) {
            val row = selected / 8
            val col = selected % 8
            drawRect(
                color = highlight.copy(alpha = 0.42f),
                topLeft = Offset(col * s, row * s),
                size = Size(s, s),
            )
            drawRect(
                color = highlight,
                topLeft = Offset(col * s, row * s),
                size = Size(s, s),
                style = Stroke(width = 3.dp.toPx()),
            )
        }

        val style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = (s * 0.72f).toSp(),
        )
        for (index in 0..63) {
            val piece = pieces[index] ?: continue
            val row = index / 8
            val col = index % 8
            val layout = measurer.measure(AnnotatedString(chessGlyph(piece)), style = style)
            val x = col * s + (s - layout.size.width) / 2f
            val y = row * s + (s - layout.size.height) / 2f - s * 0.015f

            val whitePiece = piece.isUpperCase()
            val main = if (whitePiece) PieceWhite else PieceBlack
            val outline = if (whitePiece) Color(0xAA000000) else Color(0x99FFFFFF)
            val o = s * 0.022f
            for (shift in listOf(Offset(o, 0f), Offset(-o, 0f), Offset(0f, o), Offset(0f, -o))) {
                drawText(layout, color = outline, topLeft = Offset(x + shift.x, y + shift.y))
            }
            drawText(layout, color = main, topLeft = Offset(x, y))
        }
    }
}

/** cp (точка зрения белых) → вероятность победы белых, 0..100 (как в Lichess). */
internal fun winPercent(cp: Int): Float {
    val bounded = cp.coerceIn(-1000, 1000)
    val p = 50.0 + 50.0 * (2.0 / (1.0 + exp(-0.00368208 * bounded)) - 1.0)
    return p.toFloat()
}

/**
 * График оценки партии: линия win% по полуходам, красные точки — ошибки,
 * вертикальная черта — текущая позиция. Тап по графику перематывает партию.
 */
@Composable
fun EvalGraph(
    evals: List<Int>,
    errorPlies: Set<Int>,
    currentPly: Int,
    onScrub: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceVariant.copy(alpha = 0.55f)),
    ) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(evals) {
                detectTapGestures { position ->
                    if (evals.size > 1) {
                        val fraction = (position.x / size.width).coerceIn(0f, 1f)
                        onScrub((fraction * (evals.size - 1)).roundToInt().coerceIn(0, evals.lastIndex))
                    }
                }
            },
        ) {
            if (evals.isEmpty()) return@Canvas
            val n = evals.size
            val w = size.width
            val h = size.height
            val pad = 7.dp.toPx()
            val plotH = h - pad * 2

            fun yOf(cp: Int): Float = pad + plotH * (1f - winPercent(cp) / 100f)
            fun xOf(index: Int): Float = w * index / (n - 1f).coerceAtLeast(1f)

            drawLine(scheme.outline.copy(alpha = 0.35f), Offset(0f, h / 2f), Offset(w, h / 2f), strokeWidth = 1.dp.toPx())

            val fill = Path().apply {
                moveTo(xOf(0), h)
                for (i in 0 until n) lineTo(xOf(i), yOf(evals[i]))
                lineTo(xOf(n - 1), h)
                close()
            }
            drawPath(fill, scheme.primary.copy(alpha = 0.16f))

            val line = Path().apply {
                moveTo(xOf(0), yOf(evals[0]))
                for (i in 1 until n) lineTo(xOf(i), yOf(evals[i]))
            }
            drawPath(line, scheme.primary, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            for (ply in errorPlies) {
                if (ply in 0 until n) {
                    drawCircle(scheme.error, radius = 2.6.dp.toPx(), center = Offset(xOf(ply), yOf(evals[ply])))
                }
            }

            val index = currentPly.coerceIn(0, n - 1)
            drawLine(scheme.secondary, Offset(xOf(index), 0f), Offset(xOf(index), h), strokeWidth = 2.dp.toPx())
            drawCircle(scheme.secondary, radius = 4.5.dp.toPx(), center = Offset(xOf(index), yOf(evals[index])))
            drawCircle(scheme.surface, radius = 1.8.dp.toPx(), center = Offset(xOf(index), yOf(evals[index])))
        }
    }
}
