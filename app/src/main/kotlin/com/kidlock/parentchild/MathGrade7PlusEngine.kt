package com.kidlock.parentchild

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class MathProblem(
    val grade: Int,
    val subject: String,
    val topic: String,
    val question: String,
    val answer: Double?,
    val textAnswer: String?,
    val displayAnswer: String,
    val signature: String
)

object MathGrade7PlusEngine {
    const val TOTAL_SESSION_QUESTIONS = 20
    const val ENGLISH_QUESTIONS_PER_SESSION = 10
    const val VIETNAMESE_QUESTIONS_PER_SESSION = 10

    // Dán link Raw của kidlock_questions.json trên nhánh main vào đây
    // Ví dụ: https://raw.githubusercontent.com/<user>/<repo>/main/kidlock_questions.json
    const val DEFAULT_REMOTE_URL = "https://raw.githubusercontent.com/Lehoangnt/kidlock/refs/heads/main/kidlock_questions.json"

    private const val PREFS_NAME = "kidlock_question_bank_prefs"
    private const val KEY_USED_SIGNATURES = "used_signatures_all_time"
    private const val KEY_CACHED_JSON = "cached_remote_questions_json"

    private val usedSignaturesHistory = LinkedHashSet<String>()
    private var lastSessionSignatures: Set<String> = emptySet()
    private var remoteEnglishPool: List<MathProblem> = emptyList()
    private var remoteVietnamesePool: List<MathProblem> = emptyList()
    private var sessionDeck: List<MathProblem> = emptyList()
    private var deckCursor: Int = 0
    private var initialized: Boolean = false

    fun init(context: Context, remoteUrl: String = DEFAULT_REMOTE_URL) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!initialized) {
            val saved = prefs.getStringSet(KEY_USED_SIGNATURES, emptySet()).orEmpty()
            usedSignaturesHistory.clear()
            usedSignaturesHistory.addAll(saved)

            val cachedJson = prefs.getString(KEY_CACHED_JSON, null)
            if (!cachedJson.isNullOrBlank()) {
                parseRemoteJson(cachedJson)
            }
            initialized = true
        }

        if (remoteUrl.isNotBlank()) {
            Thread {
                refreshFromOnline(context, remoteUrl)
            }.start()
        }
    }

    fun onSessionCompleted(context: Context, remoteUrl: String = DEFAULT_REMOTE_URL) {
        lastSessionSignatures = sessionDeck.map { it.signature }.toSet()
        sessionDeck = emptyList()
        deckCursor = 0
        if (remoteUrl.isNotBlank()) {
            Thread {
                refreshFromOnline(context, remoteUrl)
            }.start()
        }
    }

    fun refreshFromOnline(context: Context, remoteUrl: String = DEFAULT_REMOTE_URL): Boolean {
        if (remoteUrl.isBlank()) return false
        return try {
            val conn = (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return false
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            if (parseRemoteJson(body)) {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CACHED_JSON, body)
                    .apply()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun parseRemoteJson(jsonText: String): Boolean {
        return try {
            val root = JSONObject(jsonText)
            val enArr = root.optJSONArray("english")
            val mathArr = root.optJSONArray("math") ?: root.optJSONArray("vietnamese")
            if (enArr == null || mathArr == null) return false

            val parsedEn = ArrayList<MathProblem>()
            for (i in 0 until enArr.length()) {
                val item = enArr.optJSONObject(i) ?: continue
                val q = item.optString("question").trim()
                val ans = item.optString("answer").trim()
                if (q.isEmpty() || ans.isEmpty()) continue
                val id = item.optString("id").trim().ifEmpty { "en_remote_$i" }
                val topic = item.optString("topic").trim().ifEmpty { "English" }
                parsedEn.add(
                    MathProblem(
                        grade = 7,
                        subject = "Tiếng Anh",
                        topic = topic,
                        question = q,
                        answer = ans.replace(",", ".").toDoubleOrNull(),
                        textAnswer = ans,
                        displayAnswer = ans,
                        signature = "EN_${id}_${q.hashCode()}"
                    )
                )
            }

            val parsedMath = ArrayList<MathProblem>()
            for (i in 0 until mathArr.length()) {
                val item = mathArr.optJSONObject(i) ?: continue
                val q = item.optString("question").trim()
                val ans = item.optString("answer").trim()
                if (q.isEmpty() || ans.isEmpty()) continue
                val id = item.optString("id").trim().ifEmpty { "math_remote_$i" }
                val topic = item.optString("topic").trim().ifEmpty { "Toán" }
                parsedMath.add(
                    MathProblem(
                        grade = 7,
                        subject = "Toán",
                        topic = topic,
                        question = q,
                        answer = ans.replace(",", ".").toDoubleOrNull(),
                        textAnswer = ans,
                        displayAnswer = ans,
                        signature = "MATH_${id}_${q.hashCode()}"
                    )
                )
            }

            if (parsedEn.size >= ENGLISH_QUESTIONS_PER_SESSION && parsedMath.size >= VIETNAMESE_QUESTIONS_PER_SESSION) {
                remoteEnglishPool = parsedEn
                remoteVietnamesePool = parsedMath
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun resetSession(context: Context? = null) {
        sessionDeck = buildTwentyQuestionDeck(context)
        deckCursor = 0
    }

    fun nextProblem(
        stepIndex: Int,
        streakWrong: Int,
        cycleIndex: Int,
        context: Context? = null
    ): MathProblem {
        if (sessionDeck.size != TOTAL_SESSION_QUESTIONS || deckCursor >= sessionDeck.size) {
            resetSession(context)
        }
        val targetIndex = if (stepIndex in 0 until sessionDeck.size && deckCursor == 0) {
            stepIndex
        } else {
            deckCursor
        }
        val chosen = sessionDeck[targetIndex]
        deckCursor = (targetIndex + 1).coerceAtMost(sessionDeck.size)
        return chosen
    }

    fun generate(grade: Int, streakWrong: Int, cycleIndex: Int): MathProblem {
        return nextProblem(stepIndex = deckCursor, streakWrong = streakWrong, cycleIndex = cycleIndex)
    }

    private fun pickUniqueQuestions(
        sourcePool: List<MathProblem>,
        count: Int,
        sessionUsed: MutableSet<String>
    ): List<MathProblem> {
        val shuffled = sourcePool.shuffled()
        val picked = ArrayList<MathProblem>(count)

        for (item in shuffled) {
            if (picked.size == count) break
            if (item.signature !in usedSignaturesHistory && item.signature !in sessionUsed) {
                picked.add(item)
                sessionUsed.add(item.signature)
            }
        }

        if (picked.size < count) {
            usedSignaturesHistory.clear()
            for (item in shuffled) {
                if (picked.size == count) break
                if (item.signature !in sessionUsed && item.signature !in lastSessionSignatures) {
                    picked.add(item)
                    sessionUsed.add(item.signature)
                }
            }
            for (item in shuffled) {
                if (picked.size == count) break
                if (item.signature !in sessionUsed) {
                    picked.add(item)
                    sessionUsed.add(item.signature)
                }
            }
        }

        return picked
    }

    private fun buildTwentyQuestionDeck(context: Context?): List<MathProblem> {
        val enPool = if (remoteEnglishPool.size >= ENGLISH_QUESTIONS_PER_SESSION) {
            remoteEnglishPool
        } else {
            defaultEnglishPool()
        }
        val mathPool = if (remoteVietnamesePool.size >= VIETNAMESE_QUESTIONS_PER_SESSION) {
            remoteVietnamesePool
        } else {
            defaultVietnamesePool()
        }

        val sessionUsed = LinkedHashSet<String>()
        val selectedEn = pickUniqueQuestions(enPool, ENGLISH_QUESTIONS_PER_SESSION, sessionUsed)
        val selectedMath = pickUniqueQuestions(mathPool, VIETNAMESE_QUESTIONS_PER_SESSION, sessionUsed)

        usedSignaturesHistory.addAll(sessionUsed)
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putStringSet(KEY_USED_SIGNATURES, usedSignaturesHistory.toSet())
            ?.apply()

        val merged = ArrayList<MathProblem>(TOTAL_SESSION_QUESTIONS)
        for (i in 0 until 10) {
            merged.add(selectedEn[i])
            merged.add(selectedMath[i])
        }
        return merged
    }

    private fun defaultEnglishPool(): List<MathProblem> = listOf(
        MathProblem(7, "Tiếng Anh", "Present Simple", "[Anh] My brother usually ___ (play) football after school. (1 từ)", null, "plays", "plays", "EN_DEF_1"),
        MathProblem(7, "Tiếng Anh", "Past Simple", "[Anh] Yesterday she ___ (go) to school by bike. (1 từ)", null, "went", "went", "EN_DEF_2"),
        MathProblem(7, "Tiếng Anh", "Comparative", "[Anh] This test is ___ (easy) than the last one. (1 từ)", null, "easier", "easier", "EN_DEF_3"),
        MathProblem(7, "Tiếng Anh", "Modal Verb", "[Anh] Students ___ wear uniforms on Mondays. (should / must)", null, "must", "must", "EN_DEF_4"),
        MathProblem(7, "Tiếng Anh", "Preposition", "[Anh] Class starts ___ 7:30 a.m. (in / on / at)", null, "at", "at", "EN_DEF_5"),
        MathProblem(7, "Tiếng Anh", "Preposition", "[Anh] Our trip is ___ Friday morning. (in / on / at)", null, "on", "on", "EN_DEF_6"),
        MathProblem(7, "Tiếng Anh", "Future Simple", "[Anh] I think it ___ (rain) this afternoon. (2 từ)", null, "will rain", "will rain", "EN_DEF_7"),
        MathProblem(7, "Tiếng Anh", "Present Continuous", "[Anh] Listen! The birds ___ (sing) outside. (2 từ)", null, "are singing", "are singing", "EN_DEF_8"),
        MathProblem(7, "Tiếng Anh", "Comparative", "[Anh] A car is ___ (expensive) than a bike. (2 từ)", null, "more expensive", "more expensive", "EN_DEF_9"),
        MathProblem(7, "Tiếng Anh", "Past Simple", "[Anh] We ___ (visit) our grandparents last Sunday. (1 từ)", null, "visited", "visited", "EN_DEF_10")
    )

    private fun defaultVietnamesePool(): List<MathProblem> = listOf(
        MathProblem(7, "Toán", "Tính toán", "[Toán] Tính giá trị: 25 + 12 x 3 = ?", 61.0, "61", "61", "MATH_DEF_1"),
        MathProblem(7, "Toán", "Tìm x", "[Toán] Tìm x biết: 2x + 10 = 24", 7.0, "7", "7", "MATH_DEF_2"),
        MathProblem(7, "Toán", "Phần trăm", "[Toán] Tính 20% của 150", 30.0, "30", "30", "MATH_DEF_3"),
        MathProblem(7, "Toán", "Lũy thừa", "[Toán] Tính: 2^3 x 2^2 = ?", 32.0, "32", "32", "MATH_DEF_4"),
        MathProblem(7, "Toán", "Tính toán", "[Toán] Tính giá trị: 80 - 6 x 5 = ?", 50.0, "50", "50", "MATH_DEF_5"),
        MathProblem(7, "Toán", "Tìm x", "[Toán] Tìm x biết: 3x + 6 = 21", 5.0, "5", "5", "MATH_DEF_6"),
        MathProblem(7, "Toán", "Phần trăm", "[Toán] Tính 50% của 200", 100.0, "100", "100", "MATH_DEF_7"),
        MathProblem(7, "Toán", "Lũy thừa", "[Toán] Tính: 3^2 x 3^1 = ?", 27.0, "27", "27", "MATH_DEF_8"),
        MathProblem(7, "Toán", "Tính toán", "[Toán] Tính giá trị: 45 + 8 x 4 = ?", 77.0, "77", "77", "MATH_DEF_9"),
        MathProblem(7, "Toán", "Tìm x", "[Toán] Tìm x biết: 4x + 12 = 32", 5.0, "5", "5", "MATH_DEF_10")
    )

    fun checkAnswer(problem: MathProblem, rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false

        val expectedNum = problem.answer
        if (expectedNum != null) {
            val cleaned = trimmed.replace(",", ".")
            val parsed = cleaned.toDoubleOrNull()
            if (parsed != null && kotlin.math.abs(parsed - expectedNum) < 1e-3) {
                return true
            }
        }

        val expectedText = problem.textAnswer ?: return false
        val normInput = trimmed.lowercase().replace(Regex("""\s+"""), " ")
        val normExpected = expectedText.lowercase().replace(Regex("""\s+"""), " ")
        return normInput == normExpected
    }
}
