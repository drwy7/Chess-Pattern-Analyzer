package com.chesspattern.data

/**
 * Ответы backend API. Поля nullable — backend опускает отсутствующие значения.
 */
data class GameSummary(
    val id: String,
    val white: String,
    val black: String,
    val result: String,
    val playedAt: String?,
    val accuracy: Double?,
    val blunders: Int?,
    val mistakes: Int?,
    val inaccuracies: Int?,
    val analysed: Boolean,
)

data class Evidence(
    val gameId: String,
    val ply: Int?,
    val san: String?,
    val detail: String?,
)

data class Pattern(
    val code: String,
    val title: String,
    val summary: String,
    val severity: Double,
    val confidence: Double,
    val evidence: List<Evidence>,
)

data class Insights(
    val player: String,
    val gamesAnalysed: Int,
    val patterns: List<Pattern>,
    val breakingPoint: BreakingSummary?,
    val rating: Int?,
)

data class BreakingSummary(
    val gamesWithBreakingPoint: Int,
    val medianPly: Double?,
    val dominantPhase: String?,
)

data class JobState(
    val id: String,
    val status: String,
    val processed: Int,
    val total: Int,
    val error: String?,
)

data class GameError(
    val ply: Int,
    val san: String,
    val cpLoss: Int,
    val phase: String,
    val severity: String,
    val clock: Double?,
)

/** Партия для экрана разбора: ходы, позиции (FEN) и кривая оценки. */
data class GameDetail(
    val id: String,
    val white: String,
    val black: String,
    val result: String,
    val accuracy: Double?,
    val errors: List<GameError>,
    val errorsTotal: Int,
    val moves: List<String>,
    val fens: List<String>,
    val evals: List<Int>,
)

class ApiException(message: String) : RuntimeException(message)

// ── Тренировки (M3) ──────────────────────────────────────────────────────────

data class TrainingTask(
    val id: String,
    val fen: String,
    val phase: String,
    val severity: String,
    val cpLoss: Int,
    val ply: Int,
    val promptPly: Int,
)

data class GeneratedTasks(
    val created: Int,
    val skippedExisting: Int,
    val totalTasks: Int,
    val note: String?,
)

data class TrainingAnswer(
    val correct: Boolean,
    val correctMoveSan: String,
    val correctMoveUci: String,
    val dueAt: String?,
    val intervalDays: Int,
    val reps: Int,
)

data class TrainingStats(
    val totalTasks: Int,
    val dueNow: Int,
    val attempts: Int,
    val correctAnswers: Int,
    val accuracy: Double,
)

data class ProgressWindow(val games: Int, val avgCpLoss: Double?)

data class TrainingProgress(
    val player: String,
    val targetPhase: String?,
    val before: ProgressWindow,
    val after: ProgressWindow,
    val deltaPercent: Double?,
    val note: String?,
)
