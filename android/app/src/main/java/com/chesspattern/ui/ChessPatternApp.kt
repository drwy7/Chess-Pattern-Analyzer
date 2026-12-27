package com.chesspattern.ui

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.chesspattern.data.ApiClient
import com.chesspattern.data.ApiException
import com.chesspattern.data.Evidence
import com.chesspattern.data.GameDetail
import com.chesspattern.data.GameSummary
import com.chesspattern.data.Insights
import com.chesspattern.ui.theme.ChessPatternAnalyzerTheme
import com.chesspattern.ui.theme.LossDark
import com.chesspattern.ui.theme.LossLight
import com.chesspattern.ui.theme.WinDark
import com.chesspattern.ui.theme.WinLight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Корень приложения: тема (переключается слоном), ник, навигация и загрузка данных.
 * Экраны: Онбординг → Home → Диагноз → Разбор партии, плюс Тренировка и Прогресс.
 */
@Composable
fun ChessPatternApp() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("chess_pattern", Context.MODE_PRIVATE) }

    val systemDark = isSystemInDarkTheme()
    var darkTheme by rememberSaveable { mutableStateOf(systemDark) }
    var nickname by rememberSaveable { mutableStateOf(prefs.getString("nickname", "").orEmpty()) }
    var route by rememberSaveable { mutableStateOf(if (nickname.isBlank()) "onboarding" else "home") }
    var reviewGameId by rememberSaveable { mutableStateOf("") }

    var insights by remember { mutableStateOf<Insights?>(null) }
    var games by remember { mutableStateOf<List<GameSummary>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0 to 0) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh(nick: String) {
        if (importing) return
        importing = true
        error = null
        scope.launch {
            try {
                val api = ApiClient()
                val jobId = withContext(Dispatchers.IO) { api.startImport(nick, limit = 10) }
                var polls = 0
                while (polls++ < 240) {
                    val job = withContext(Dispatchers.IO) { api.job(jobId) }
                    progress = job.processed to job.total
                    if (job.status == "DONE") break
                    if (job.status == "FAILED") throw ApiException(job.error ?: "Импорт не удался")
                    delay(1500)
                }
                val loaded = withContext(Dispatchers.IO) { api.insights(nick) to api.games(nick, limit = 30) }
                insights = loaded.first
                games = loaded.second
            } catch (t: Throwable) {
                error = t.message ?: "Не получилось получить анализ"
            } finally {
                importing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (nickname.isNotBlank()) refresh(nickname)
    }

    ChessPatternAnalyzerTheme(darkTheme = darkTheme) {
        val view = LocalView.current
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }

        AppBackground {
            AnimatedContent(
                targetState = route,
                transitionSpec = {
                    (fadeIn(tween(320)) + slideInHorizontally(tween(320)) { it / 10 }) togetherWith fadeOut(tween(160))
                },
                label = "screens",
            ) { current ->
                when (current) {
                    "onboarding" -> OnboardingScreen(
                        darkTheme = darkTheme,
                        onToggleTheme = { darkTheme = !darkTheme },
                        onSubmit = { raw ->
                            val clean = raw.trim()
                            if (clean.isNotEmpty()) {
                                nickname = clean
                                prefs.edit().putString("nickname", clean).apply()
                                route = "home"
                                refresh(clean)
                            }
                        },
                    )

                    "diagnosis" -> DiagnosisScreen(
                        insights = insights,
                        onBack = { route = "home" },
                        onTrain = { route = "training" },
                    )

                    "review" -> ReviewScreen(
                        gameId = reviewGameId,
                        onBack = { route = "home" },
                    )

                    "training" -> TrainingScreen(
                        player = nickname,
                        onBack = { route = "home" },
                        onProgress = { route = "progress" },
                    )

                    "progress" -> ProgressScreen(
                        player = nickname,
                        onBack = { route = "home" },
                        onTrain = { route = "training" },
                    )

                    else -> HomeScreen(
                        darkTheme = darkTheme,
                        onToggleTheme = { darkTheme = !darkTheme },
                        nickname = nickname,
                        insights = insights,
                        games = games,
                        importing = importing,
                        progress = progress,
                        error = error,
                        onRetry = { refresh(nickname) },
                        onDetails = { route = "diagnosis" },
                        onTrain = { route = "training" },
                        onProgress = { route = "progress" },
                        onOpenGame = { id ->
                            reviewGameId = id
                            route = "review"
                        },
                        onForget = {
                            nickname = ""
                            insights = null
                            games = emptyList()
                            error = null
                            prefs.edit().remove("nickname").apply()
                            route = "onboarding"
                        },
                    )
                }
            }
        }
    }
}

// ── Общие элементы ───────────────────────────────────────────────────────────

/** Основная кнопка: градиент primary→tertiary, скруглённые углы. */
@Composable
internal fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(scheme.primary, scheme.tertiary))
    } else {
        Brush.horizontalGradient(listOf(scheme.outlineVariant, scheme.outlineVariant))
    }
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun RoundIconButton(glyph: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Pill(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
        )
    }
}

@Composable
internal fun SectionLabel(text: String, color: Color = MaterialTheme.colorScheme.secondary) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.fillMaxWidth())
}

/** Стеклянная карточка: полупрозрачная поверхность + тонкая рамка. */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    color: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val base = modifier
        .clip(shape)
        .background(color)
        .border(1.dp, borderColor, shape)
    val clickableModifier = if (onClick != null) base.clickable(onClick = onClick) else base
    Box(clickableModifier) { content() }
}

@Composable
internal fun TopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton("←", onBack)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

// ── Экран 1. Онбординг ───────────────────────────────────────────────────────

@Composable
private fun OnboardingScreen(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var nick by rememberSaveable { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // мягкое сияние вокруг медальона
            Canvas(Modifier.size(280.dp)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(scheme.primary.copy(alpha = 0.38f), Color.Transparent),
                        radius = size.minDimension / 2f,
                    ),
                    radius = size.minDimension / 2f,
                )
            }
            BishopLogo(darkTheme = darkTheme, onToggleTheme = onToggleTheme, size = 196.dp)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Chess Pattern",
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            "Analyzer",
            style = MaterialTheme.typography.headlineLarge,
            color = scheme.primary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Найдём ошибку, которая повторяется от партии к партии",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(30.dp))
        OutlinedTextField(
            value = nick,
            onValueChange = { nick = it },
            placeholder = { Text("ник на Lichess") },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onSubmit(nick) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        GradientButton(
            text = "Начать",
            onClick = { onSubmit(nick) },
            enabled = nick.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ── Экран 2. Home ────────────────────────────────────────────────────────────

@Composable
private fun HomeScreen(
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    nickname: String,
    insights: Insights?,
    games: List<GameSummary>,
    importing: Boolean,
    progress: Pair<Int, Int>,
    error: String?,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    onTrain: () -> Unit,
    onProgress: () -> Unit,
    onOpenGame: (String) -> Unit,
    onForget: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                BishopLogo(darkTheme = darkTheme, onToggleTheme = onToggleTheme, size = 72.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "РЕЙТИНГ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        insights?.rating?.toString() ?: "—",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        nickname,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Lichess",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (importing) {
            item(key = "progress") {
                GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val (done, total) = progress
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { done.toFloat() / total },
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                        Text(
                            if (total > 0) "Разбираем партии… $done из $total" else "Разбираем партии…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (error != null) {
            item(key = "error") {
                GlassCard(
                    Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                    borderColor = Color.Transparent,
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(shortError(error), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onRetry) { Text("Повторить") }
                    }
                }
            }
        }

        item(key = "insight") { InsightHero(insights, importing, onDetails) }

        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                ActionCard(
                    title = "Тренировка",
                    subtitle = "Задачи из ошибок",
                    glyph = "♞",
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = onTrain,
                    modifier = Modifier.weight(1f),
                )
                ActionCard(
                    title = "Прогресс",
                    subtitle = "До и после",
                    glyph = "↗",
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = onProgress,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item(key = "games_title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Последние партии", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(
                    "обновить ↻",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onRetry).padding(6.dp),
                )
            }
        }
        if (games.isEmpty() && !importing) {
            item(key = "games_empty") {
                Text(
                    "Партий пока нет — они появятся здесь после импорта.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(games, key = { it.id }) { game ->
            GameRow(game = game, nickname = nickname, onClick = { onOpenGame(game.id) })
        }

        item(key = "forget") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Другой ник",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onForget).padding(10.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    glyph: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassCard(modifier = modifier, shape = RoundedCornerShape(24.dp), onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Box(
                modifier = Modifier.size(42.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(glyph, style = MaterialTheme.typography.titleLarge, color = tint)
            }
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InsightHero(insights: Insights?, importing: Boolean, onDetails: () -> Unit) {
    val top = insights?.patterns?.firstOrNull()
    val shape = RoundedCornerShape(30.dp)
    val start = Color(0xFF4F27C9)
    val end = Color(0xFF8B5CFF)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(start, end))),
    ) {
        // Декоративный слон-водяной знак и блики.
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = 0.07f), radius = size.width * 0.55f, center = Offset(size.width * 1.02f, 0f))
            drawCircle(Color(0xFFFFC56E).copy(alpha = 0.16f), radius = size.width * 0.4f, center = Offset(size.width * 0.92f, size.height * 1.05f))
            drawBishopGlyph(
                fill = Color.White,
                cut = Color.Transparent,
                center = Offset(size.width * 0.86f, size.height * 0.52f),
                unit = size.height * 0.0072f,
                rotation = 8f,
                alpha = 0.10f,
            )
        }

        Column(Modifier.padding(24.dp)) {
            Text(
                "ТВОЯ ГЛАВНАЯ ПРОБЛЕМА",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
            )
            Spacer(Modifier.height(8.dp))
            when {
                top != null -> {
                    Text(top.title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        top.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroChip("сила ${(top.severity * 100).roundToInt()}%")
                        HeroChip("уверенность ${(top.confidence * 100).roundToInt()}%")
                    }
                    Spacer(Modifier.height(18.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .clickable(onClick = onDetails)
                            .padding(horizontal = 20.dp, vertical = 13.dp),
                    ) {
                        Text(
                            "Посмотреть детали  →",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF3A179E),
                        )
                    }
                }

                insights != null -> {
                    Text("Пока всё ровно", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Явного повторяющегося паттерна не нашлось. Сыграй ещё несколько партий.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                }

                importing -> {
                    Text("Считаем…", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Stockfish разбирает партии — это займёт до минуты.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                }

                else -> {
                    Text("Пока нет данных", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Проверь соединение с сервером и попробуй ещё раз.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(horizontal = 11.dp, vertical = 5.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.92f))
    }
}

@Composable
private fun outcomeOf(game: GameSummary, nickname: String): Pair<Color, String> {
    val dark = isDarkPalette()
    val whiteTurn = game.white.trim().equals(nickname.trim(), ignoreCase = true)
    return when {
        game.result == "1/2-1/2" -> MaterialTheme.colorScheme.secondary to "Н"
        (game.result == "1-0" && whiteTurn) || (game.result == "0-1" && !whiteTurn) ->
            (if (dark) WinDark else WinLight) to "В"
        else -> (if (dark) LossDark else LossLight) to "П"
    }
}

@Composable
private fun GameRow(game: GameSummary, nickname: String, onClick: () -> Unit) {
    val (color, letter) = outcomeOf(game, nickname)
    val playerIsWhite = game.white.trim().equals(nickname.trim(), ignoreCase = true)
    val opponent = if (playerIsWhite) game.black else game.white
    val date = formatPlayedAt(game.playedAt)
    val subtitle = listOfNotNull(date, game.accuracy?.let { "точность ${it.roundToInt()}%" }).joinToString(" · ")

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), onClick = onClick) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(letter, style = MaterialTheme.typography.titleMedium, color = color)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "vs $opponent",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                "›",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Любую ошибку показываем одной короткой строкой — без HTML и стектрейсов. */
internal fun shortError(raw: String): String = raw.lineSequence().first().take(160)

private fun formatPlayedAt(value: String?): String? {
    if (value.isNullOrBlank()) return null
    return runCatching {
        val date = Instant.parse(value).atZone(ZoneId.systemDefault()).toLocalDate()
        DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ru")).format(date)
    }.getOrNull()
}

// ── Экран 3. Диагноз ────────────────────────────────────────────────────────

@Composable
private fun DiagnosisScreen(insights: Insights?, onBack: () -> Unit, onTrain: () -> Unit) {
    BackHandler(onBack = onBack)
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopBar(title = "Диагноз", onBack = onBack)

        val top = insights?.patterns?.firstOrNull()
        if (top == null) {
            Spacer(Modifier.height(40.dp))
            Text(
                "Явного паттерна не нашлось",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Сыграй ещё несколько партий — и посмотрим снова.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            return@Column
        }

        Spacer(Modifier.height(18.dp))
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(300.dp)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(scheme.primary.copy(alpha = 0.20f), Color.Transparent),
                        radius = size.minDimension / 2f,
                    ),
                    radius = size.minDimension / 2f,
                )
            }
            RingChart(value = top.severity.toFloat(), modifier = Modifier.size(228.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(top.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            top.summary,
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("уверенность ${(top.confidence * 100).roundToInt()}%")
            Pill("сила ${(top.severity * 100).roundToInt()}%")
        }
        if (top.confidence < 0.3) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Данных пока мало — вывод осторожный.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(24.dp))
        SectionLabel("ПОЧЕМУ ЭТО ПРОИСХОДИТ")
        Spacer(Modifier.height(8.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text(
                patternExplanation(top.code),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(18.dp),
            )
        }

        patternAdvice(top.code)?.let { advice ->
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.primaryContainer.copy(alpha = 0.85f)),
            ) {
                Text(
                    advice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionLabel("ДОКАЗАТЕЛЬСТВА")
        Spacer(Modifier.height(8.dp))
        top.evidence.take(3).forEach { evidence -> EvidenceCard(evidence) }

        Spacer(Modifier.height(16.dp))
        GradientButton(
            text = "Тренировать этот навык  →",
            onClick = onTrain,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(26.dp))
    }
}

@Composable
private fun EvidenceCard(evidence: Evidence) {
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(50.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    evidence.san ?: "•",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    evidence.detail ?: "повторяющаяся ошибка",
                    style = MaterialTheme.typography.bodyMedium,
                )
                evidence.ply?.let {
                    Text(
                        "полуход $it",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Кольцевая диаграмма: дуга 270° растёт от нуля при появлении экрана. */
@Composable
private fun RingChart(value: Float, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val target = value.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = if (shown) target else 0f,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "ring",
    )
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val track = MaterialTheme.colorScheme.surfaceVariant

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.width * 0.085f
            val radius = (size.minDimension - stroke) / 2f - stroke * 0.4f
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)
            drawArc(
                color = track,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(primary, tertiary, primary)),
                startAngle = 135f,
                sweepAngle = 270f * animated,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(animated * 100).roundToInt()}%", style = MaterialTheme.typography.headlineLarge)
            Text(
                "сила паттерна",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun patternExplanation(code: String): String = when (code) {
    "conversion_collapse" ->
        "Когда перевес уже в кармане, внимание расслабляется: хочется просто «дожать». " +
            "Именно в этот момент легче всего сделать необдуманный размен или потерять фигуру — " +
            "мозг считает партию выигранной раньше, чем она закончилась."
    "time_trouble" ->
        "Ошибки приходят, когда тикают часы: вместо спокойного расчёта ты играешь первый " +
            "пришедший в голову ход. Цейтнот — это не про знания, а про запас времени и " +
            "привычку считать заранее."
    "opening_leak" ->
        "Дебютные потери связаны не со всей теорией, а с конкретными позициями, где ты " +
            "выходишь из знакомых вариантов без плана. Одна неточность — и дальше приходится догонять."
    "phase_gap" ->
        "В этой фазе партии ты теряешь больше всего. Обычно это значит, что к её началу " +
            "нет плана: приходится решать сложные задачи на ощупь."
    else ->
        "Повторяющаяся ошибка из партии в партию. Посмотри доказательства и попробуй " +
            "найти общий механизм."
}

private fun patternAdvice(code: String): String? = when (code) {
    "conversion_collapse" ->
        "Совет: в выигранной позиции трать 10 секунд на проверку всех шахов и разменов соперника."
    "time_trouble" ->
        "Совет: следи за часами — оставляй запас времени и считай на пару ходов вперёд."
    "opening_leak" ->
        "Совет: разбери дебют по вариантам и заранее реши, какой у тебя план в типовых позициях."
    "phase_gap" ->
        "Совет: перед каждым ходом спрашивай себя «какой у меня план?» — и не разменивай без причины."
    else -> null
}

// ── Экран 4. Разбор партии ──────────────────────────────────────────────────

@Composable
private fun ReviewScreen(gameId: String, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var detail by remember { mutableStateOf<GameDetail?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var ply by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(gameId) {
        try {
            detail = withContext(Dispatchers.IO) { ApiClient().gameDetail(gameId) }
            ply = 0
        } catch (t: Throwable) {
            loadError = t.message ?: "Не удалось загрузить партию"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        TopBar(title = "Разбор партии", onBack = onBack)
        Spacer(Modifier.height(8.dp))

        val d = detail
        if (d == null) {
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                if (loadError != null) {
                    Text(
                        loadError ?: "",
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    CircularProgressIndicator()
                }
            }
            return@Column
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                d.white,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    d.result,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Text(
                d.black,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(10.dp))

        val lastPly = d.moves.size
        val current = ply.coerceIn(0, lastPly)
        val fen = d.fens.getOrNull(current)
        if (fen != null) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
            ) {
                ChessBoard(fen = fen, modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(4.dp))
            }
        } else {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            ) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Для этой партии пока нет пошаговых данных — переразберите её.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (d.evals.size > 1) {
            EvalGraph(
                evals = d.evals,
                errorPlies = d.errors.map { it.ply }.toSet(),
                currentPly = current,
                onScrub = { ply = it },
                modifier = Modifier.fillMaxWidth().height(124.dp),
            )
            Spacer(Modifier.height(12.dp))
        }

        GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                RoundIconButton("⏮") { ply = 0 }
                RoundIconButton("◀") { ply = (current - 1).coerceAtLeast(0) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(moveLabel(d, current), style = MaterialTheme.typography.titleMedium)
                    Text(
                        evalLabel(d.evals, current),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RoundIconButton("▶") { ply = (current + 1).coerceAtMost(lastPly) }
                RoundIconButton("⏭") { ply = lastPly }
            }
        }

        val errorHere = d.errors.firstOrNull { it.ply == current }
        if (errorHere != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    "${severityRu(errorHere.severity)} · −${errorHere.cpLoss} cp · ${phaseRu(errorHere.phase)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun moveLabel(detail: GameDetail, ply: Int): String {
    if (ply <= 0 || detail.moves.isEmpty()) return "Начальная позиция"
    val san = detail.moves.getOrNull(ply - 1) ?: return "—"
    val moveNumber = (ply + 1) / 2
    return if (ply % 2 == 1) "$moveNumber. $san" else "$moveNumber… $san"
}

private fun evalLabel(evals: List<Int>, ply: Int): String {
    val cp = evals.getOrNull(ply) ?: return ""
    if (abs(cp) >= 900) return if (cp > 0) "белые близки к победе" else "чёрные близки к победе"
    val sign = if (cp >= 0) "+" else "−"
    return "оценка $sign${String.format(Locale.US, "%.1f", abs(cp) / 100.0)}"
}

private fun severityRu(severity: String): String = when (severity) {
    "blunder" -> "Зевок"
    "mistake" -> "Ошибка"
    "inaccuracy" -> "Неточность"
    else -> severity
}

private fun phaseRu(phase: String): String = when (phase) {
    "opening" -> "дебют"
    "middlegame" -> "миттельшпиль"
    "endgame" -> "эндшпиль"
    else -> phase
}
