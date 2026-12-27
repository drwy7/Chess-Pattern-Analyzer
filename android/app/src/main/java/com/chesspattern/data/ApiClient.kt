package com.chesspattern.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTP-клиент backend-а.
 *
 * Импорт асинхронный: `startImport` возвращает id задания, приложение опрашивает
 * `job(id)` и рисует прогресс. Сознательно на `HttpURLConnection` + `org.json`:
 * для M2 не тянем Retrofit и Hilt.
 */
class ApiClient(private val baseUrl: String = BASE_URL) {

    fun startImport(player: String, limit: Int = 10, perfType: String = "rapid"): String {
        val body = JSONObject()
            .put("platform", "lichess")
            .put("username", player)
            .put("limit", limit)
            .put("perfType", perfType)
            .toString()
        val json = request("/api/v1/import", method = "POST", body = body)
        return JSONObject(json).getString("jobId")
    }

    fun job(id: String): JobState {
        val item = JSONObject(request("/api/v1/jobs/$id"))
        return JobState(
            id = item.getString("id"),
            status = item.getString("status"),
            processed = item.optInt("processedGames", 0),
            total = item.optInt("totalGames", 0),
            error = item.optString("error").takeIf { it.isNotBlank() },
        )
    }

    fun games(player: String, limit: Int = 10): List<GameSummary> {
        val json = request("/api/v1/games?player=${encode(player)}&limit=$limit")
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            GameSummary(
                id = item.getString("id"),
                white = item.optString("white"),
                black = item.optString("black"),
                result = item.optString("result"),
                playedAt = item.optStringOrNull("playedAt"),
                accuracy = item.optDoubleOrNull("accuracy"),
                blunders = item.optIntOrNull("blunders"),
                mistakes = item.optIntOrNull("mistakes"),
                inaccuracies = item.optIntOrNull("inaccuracies"),
                analysed = item.optBoolean("analysed", false),
            )
        }
    }

    fun gameDetail(id: String): GameDetail {
        val root = JSONObject(request("/api/v1/games/${encode(id)}?size=100"))
        val errorsJson = root.optJSONArray("errors") ?: JSONArray()
        return GameDetail(
            id = root.getString("id"),
            white = root.optString("white"),
            black = root.optString("black"),
            result = root.optString("result"),
            accuracy = root.optDoubleOrNull("accuracy"),
            errors = (0 until errorsJson.length()).map { index ->
                val item = errorsJson.getJSONObject(index)
                GameError(
                    ply = item.optInt("ply"),
                    san = item.optString("san"),
                    cpLoss = item.optInt("cpLoss"),
                    phase = item.optString("phase"),
                    severity = item.optString("severity"),
                    clock = item.optDoubleOrNull("clock"),
                )
            },
            errorsTotal = root.optInt("errorsTotal", 0),
            moves = root.optStringList("moves"),
            fens = root.optStringList("fens"),
            evals = (root.optJSONArray("evals") ?: JSONArray()).let { array ->
                (0 until array.length()).map { array.optInt(it) }
            },
        )
    }

    fun insights(player: String): Insights {
        val json = request("/api/v1/insights?player=${encode(player)}")
        val root = JSONObject(json)
        val patternsJson = root.optJSONArray("patterns") ?: JSONArray()
        val patterns = (0 until patternsJson.length()).map { index ->
            val item = patternsJson.getJSONObject(index)
            val evidenceJson = item.optJSONArray("evidence") ?: JSONArray()
            Pattern(
                code = item.optString("code"),
                title = item.optString("title"),
                summary = item.optString("summary"),
                severity = item.optDouble("severity", 0.0),
                confidence = item.optDouble("confidence", 0.0),
                evidence = (0 until evidenceJson.length()).map { evidenceIndex ->
                    val evidence = evidenceJson.getJSONObject(evidenceIndex)
                    Evidence(
                        gameId = evidence.optString("gameId"),
                        ply = evidence.optIntOrNull("ply"),
                        san = evidence.optString("san").takeIf { it.isNotBlank() },
                        detail = evidence.optString("detail").takeIf { it.isNotBlank() },
                    )
                },
            )
        }

        val breaking = root.optJSONObject("breakingPoint")?.let {
            BreakingSummary(
                gamesWithBreakingPoint = it.optInt("gamesWithBreakingPoint", 0),
                medianPly = it.optDoubleOrNull("medianPly"),
                dominantPhase = it.optString("dominantPhase").takeIf { phase -> phase.isNotBlank() },
            )
        }

        return Insights(
            player = root.optString("player", player),
            gamesAnalysed = root.optInt("gamesAnalysed", 0),
            patterns = patterns.sortedByDescending { it.severity * it.confidence },
            breakingPoint = breaking,
            rating = root.optIntOrNull("rating"),
        )
    }

    /** Задачи «найди лучший ход» из собственных ошибок (ML пересчитывает разбор). */
    fun trainingGenerate(player: String, count: Int = 10): GeneratedTasks {
        val body = JSONObject().put("player", player).put("count", count).toString()
        val root = JSONObject(request("/api/v1/training/generate", method = "POST", body = body))
        return GeneratedTasks(
            created = root.optInt("created"),
            skippedExisting = root.optInt("skippedExisting"),
            totalTasks = root.optInt("totalTasks"),
            note = root.optStringOrNull("note"),
        )
    }

    /** Ближайшая задача; null — если повторять нечего (204). */
    fun trainingNext(player: String): TrainingTask? {
        val text = request("/api/v1/training/next?player=${encode(player)}")
        if (text.isBlank()) return null
        val item = JSONObject(text)
        return TrainingTask(
            id = item.getString("id"),
            fen = item.optString("fen"),
            phase = item.optString("phase"),
            severity = item.optString("severity"),
            cpLoss = item.optInt("cpLoss"),
            ply = item.optInt("ply"),
            promptPly = item.optInt("promptPly"),
        )
    }

    fun trainingAnswer(player: String, taskId: String, move: String, durationMs: Int): TrainingAnswer {
        val body = JSONObject()
            .put("player", player)
            .put("taskId", taskId)
            .put("move", move)
            .put("durationMs", durationMs)
            .toString()
        val root = JSONObject(request("/api/v1/training/answer", method = "POST", body = body))
        return TrainingAnswer(
            correct = root.optBoolean("correct"),
            correctMoveSan = root.optString("correctMoveSan"),
            correctMoveUci = root.optString("correctMoveUci"),
            dueAt = root.optStringOrNull("dueAt"),
            intervalDays = root.optInt("intervalDays"),
            reps = root.optInt("reps"),
        )
    }

    fun trainingStats(player: String): TrainingStats {
        val root = JSONObject(request("/api/v1/training/stats?player=${encode(player)}"))
        return TrainingStats(
            totalTasks = root.optInt("totalTasks"),
            dueNow = root.optInt("dueNow"),
            attempts = root.optInt("attempts"),
            correctAnswers = root.optInt("correctAnswers"),
            accuracy = root.optDouble("accuracy", 0.0),
        )
    }

    fun trainingProgress(player: String): TrainingProgress {
        val root = JSONObject(request("/api/v1/training/progress?player=${encode(player)}"))
        fun window(node: JSONObject?): ProgressWindow = ProgressWindow(
            games = node?.optInt("games") ?: 0,
            avgCpLoss = node?.optDoubleOrNull("avgCpLoss"),
        )
        return TrainingProgress(
            player = root.optString("player", player),
            targetPhase = root.optStringOrNull("targetPhase"),
            before = window(root.optJSONObject("before")),
            after = window(root.optJSONObject("after")),
            deltaPercent = root.optDoubleOrNull("deltaPercent"),
            note = root.optStringOrNull("note"),
        )
    }

    private fun request(path: String, method: String = "GET", body: String? = null): String {
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            // Один запрос — короткий; долгий импорт живёт в очереди и опрашивается отдельно.
            readTimeout = 120_000
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }

        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw ApiException(readError(text, code))
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun readError(text: String, code: Int): String =
        runCatching { JSONObject(text).optString("error") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Сервис ответил $code"

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key) else null

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

    private fun JSONObject.optStringList(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { array.optString(it) }
    }

    companion object {
        /** 10.0.2.2 — localhost машины из Android-эмулятора. */
        const val BASE_URL = "http://10.0.2.2:8080"
    }
}
