package com.chesspattern.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chesspattern.data.ApiClient
import com.chesspattern.data.TrainingAnswer
import com.chesspattern.data.TrainingProgress
import com.chesspattern.data.TrainingStats
import com.chesspattern.data.TrainingTask
import com.chesspattern.ui.theme.LossDark
import com.chesspattern.ui.theme.LossLight
import com.chesspattern.ui.theme.WinDark
import com.chesspattern.ui.theme.WinLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun squareName(index: Int): String {
    val col = index % 8
    val row = index / 8
    return "${'a' + col}${8 - row}"
}

private fun sideToMove(fen: String): String =
    if (fen.split(' ').getOrNull(1) == "b") "ход чёрных" else "ход белых"

private fun phaseRuTrain(phase: String?): String = when (phase) {
    "opening" -> "дебют"
    "middlegame" -> "миттельшпиль"
    "endgame" -> "эндшпиль"
    else -> "фаза"
}

// ── Тренировка ──────────────────────────────────────────────────────────────

@Composable
fun TrainingScreen(player: String, onBack: () -> Unit, onProgress: () -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()

    var attempt by remember { mutableIntStateOf(0) }
    // prepare | task | feedback | done | empty | error
    var phase by remember { mutableStateOf("prepare") }
    var error by remember { mutableStateOf<String?>(null) }
    var task by remember { mutableStateOf<TrainingTask?>(null) }
    var feedback by remember { mutableStateOf<TrainingAnswer?>(null) }
    var lastMove by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Int?>(null) }
    var answered by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var stats by remember { mutableStateOf<TrainingStats?>(null) }
    var startedAt by remember { mutableStateOf(System.currentTimeMillis()) }

    fun loadNext() {
        scope.launch {
            try {
                val next = withContext(Dispatchers.IO) { ApiClient().trainingNext(player) }
                if (next == null) {
                    stats = withContext(Dispatchers.IO) { ApiClient().trainingStats(player) }
                    phase = if (answered == 0) "empty" else "done"
                } else {
                    task = next
                    feedback = null
                    selected = null
                    lastMove = ""
                    startedAt = System.currentTimeMillis()
                    phase = "task"
                }
            } catch (t: Throwable) {
                error = t.message ?: "Не получилось загрузить задачу"
                phase = "error"
            }
        }
    }

    LaunchedEffect(player, attempt) {
        phase = "prepare"
        error = null
        try {
            withContext(Dispatchers.IO) { ApiClient().trainingGenerate(player, count = 10) }
            loadNext()
        } catch (t: Throwable) {
            error = t.message ?: "Не получилось подготовить задачи"
            phase = "error"
        }
    }

    fun submit(move: String) {
        val current = task ?: return
        val elapsed = (System.currentTimeMillis() - startedAt).toInt().coerceAtLeast(0)
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ApiClient().trainingAnswer(player, current.id, move, elapsed)
                }
                feedback = result
                lastMove = move
                answered += 1
                if (result.correct) correct += 1
                phase = "feedback"
            } catch (t: Throwable) {
                error = t.message ?: "Не получилось проверить ответ"
                phase = "error"
            }
        }
    }

    fun tapSquare(index: Int) {
        if (phase != "task") return
        val first = selected
        when {
            first == null -> selected = index
            first == index -> selected = null
            else -> {
                selected = null
                submit(squareName(first) + squareName(index))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton("←", onBack)
            Spacer(Modifier.width(12.dp))
            Text("Тренировка", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (answered > 0) {
                Pill("$correct / $answered")
            }
        }
        Spacer(Modifier.height(12.dp))

        when (phase) {
            "prepare" -> Column(
                modifier = Modifier.fillMaxWidth().padding(top = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(18.dp))
                Text("Готовим задачи…", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Stockfish ищет твои ошибки и превращает их в упражнения",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            "error" -> Column(
                modifier = Modifier.fillMaxWidth().padding(top = 60.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Не получилось", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    error ?: "Что-то пошло не так",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                GradientButton(text = "Повторить", onClick = { attempt += 1 }, modifier = Modifier.fillMaxWidth())
            }

            "task", "feedback" -> {
                val t = task
                if (t == null) {
                    Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("${phaseRuTrain(t.phase)} · −${t.cpLoss} cp")
                        Pill(sideToMove(t.fen))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Найди лучший ход", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (phase == "task") "Коснись фигуры, затем клетки, куда она пойдёт."
                        else "Позиция перед твоим промахом из партии.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                    ) {
                        ChessBoard(
                            fen = t.fen,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(4.dp),
                            selected = if (phase == "task") selected else null,
                            onSquareTap = if (phase == "task") ({ idx: Int -> tapSquare(idx) }) else null,
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    val fb = feedback
                    if (fb != null) {
                        val dark = isDarkPalette()
                        val okBg = if (dark) Color(0xFF163B2C) else Color(0xFFDCF4E6)
                        val okInk = if (dark) Color(0xFFB7F5D2) else Color(0xFF0B5D3B)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (fb.correct) okBg else MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(
                                    if (fb.correct) "Верно!" else "Не совсем",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (fb.correct) okInk else MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (fb.correct) "Лучший ход найден: ${fb.correctMoveSan}"
                                    else "Лучше было: ${fb.correctMoveSan}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (fb.correct) okInk else MaterialTheme.colorScheme.onErrorContainer,
                                )
                                if (!fb.correct) {
                                    Text(
                                        "Ты сыграл: ${lastMove.let { it.take(2) + "–" + it.drop(2) }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        GradientButton(
                            text = "Следующая задача  →",
                            onClick = { loadNext() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            if (selected == null) "Выбери фигуру на доске"
                            else "Клетка ${squareName(selected ?: 0)} выбрана — теперь клетка назначения",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            else -> {
                // done / empty
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (phase == "done") "✓" else "♞",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        if (phase == "done") "Тренировка завершена" else "На сегодня всё",
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (phase == "done") "Ты решил $answered задач · верно $correct"
                        else "Новые задачи появятся, когда придёт время повторения.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile("$answered", "решено", Modifier.weight(1f))
                        StatTile("$correct", "верно", Modifier.weight(1f))
                        StatTile(
                            if (answered == 0) "—" else "${(correct * 100.0 / answered).roundToInt()}%",
                            "точность",
                            Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                    GradientButton(
                        text = "Посмотреть прогресс  →",
                        onClick = onProgress,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "На главную",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onBack).padding(10.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier, shape = RoundedCornerShape(18.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Прогресс ────────────────────────────────────────────────────────────────

@Composable
fun ProgressScreen(player: String, onBack: () -> Unit, onTrain: () -> Unit) {
    BackHandler(onBack = onBack)
    var progress by remember { mutableStateOf<TrainingProgress?>(null) }
    var stats by remember { mutableStateOf<TrainingStats?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(player) {
        try {
            val pair = withContext(Dispatchers.IO) {
                val api = ApiClient()
                api.trainingProgress(player) to api.trainingStats(player)
            }
            progress = pair.first
            stats = pair.second
            loaded = true
        } catch (t: Throwable) {
            error = t.message ?: "Не получилось загрузить прогресс"
            loaded = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
    ) {
        TopBar(title = "Прогресс", onBack = onBack)
        Spacer(Modifier.height(8.dp))

        if (!loaded) {
            Box(Modifier.fillMaxWidth().padding(top = 80.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }
        val p = progress
        if (p == null) {
            Text(
                error ?: "Нет данных о прогрессе",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 40.dp),
            )
            return@Column
        }

        Text("Твоя игра\nв цифрах", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Средняя потеря оценки в целевой фазе — до и после тренировок.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(20.dp)) {
                SectionLabel("ЦЕЛЬ · ${phaseRuTrain(p.targetPhase).uppercase()}")
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("ДО", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatCp(p.before.avgCpLoss), style = MaterialTheme.typography.headlineMedium)
                        Text("${p.before.games} партий", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("ПОСЛЕ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatCp(p.after.avgCpLoss), style = MaterialTheme.typography.headlineMedium)
                        Text("${p.after.games} партий", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(14.dp))
                val max = maxOf(p.before.avgCpLoss ?: 0.0, p.after.avgCpLoss ?: 0.0, 1.0)
                LossBar(p.before.avgCpLoss, max, MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(8.dp))
                LossBar(p.after.avgCpLoss, max, MaterialTheme.colorScheme.primary)

                Spacer(Modifier.height(18.dp))
                val delta = p.deltaPercent
                if (delta != null) {
                    val improved = delta > 0
                    val dark = isDarkPalette()
                    val tone = if (improved) (if (dark) WinDark else WinLight) else (if (dark) LossDark else LossLight)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            (if (improved) "−" else "+") + String.format(Locale.US, "%.1f", abs(delta)) + "%",
                            style = MaterialTheme.typography.headlineLarge,
                            color = tone,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (improved) "меньше потерь" else "больше потерь",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                } else {
                    Text(
                        p.note ?: "Пока мало данных для сравнения.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Сравнение ориентировочное: партии до и после могли играться в разных контролях времени.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("ТРЕНИРОВКИ")
        Spacer(Modifier.height(8.dp))
        val s = stats
        if (s != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("${s.totalTasks}", "всего", Modifier.weight(1f))
                StatTile("${s.dueNow}", "ждут", Modifier.weight(1f))
                StatTile("${s.correctAnswers}/${s.attempts}", "верно", Modifier.weight(1f))
                StatTile("${(s.accuracy * 100).roundToInt()}%", "точность", Modifier.weight(1f))
            }
        } else {
            Text("Статистика появится после первой тренировки.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(22.dp))
        GradientButton(text = "Тренироваться  →", onClick = onTrain, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(26.dp))
    }
}

private fun formatCp(value: Double?): String {
    if (value == null) return "—"
    return String.format(Locale.US, "%.1f", value)
}

@Composable
private fun LossBar(value: Double?, maxValue: Double, color: Color) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val target = if (value == null || maxValue <= 0.0) 0f else (value / maxValue).toFloat().coerceIn(0.04f, 1f)
    val fraction by animateFloatAsState(
        targetValue = if (shown) target else 0f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "loss-bar",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction)
                .clip(RoundedCornerShape(7.dp))
                .background(color),
        )
    }
}
