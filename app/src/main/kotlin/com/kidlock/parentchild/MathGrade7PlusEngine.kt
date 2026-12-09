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

    // Dán link Raw của kidlock_questions.json vào đây
    const val DEFAULT_REMOTE_URL = ""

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
            val viArr = root.optJSONArray("vietnamese")
            if (enArr == null || viArr == null) return false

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
                        answer = null,
                        textAnswer = ans,
                        displayAnswer = ans,
                        signature = "EN_${id}_${q.hashCode()}"
                    )
                )
            }

            val parsedVi = ArrayList<MathProblem>()
            for (i in 0 until viArr.length()) {
                val item = viArr.optJSONObject(i) ?: continue
                val q = item.optString("question").trim()
                val ans = item.optString("answer").trim()
                if (q.isEmpty() || ans.isEmpty()) continue
                val id = item.optString("id").trim().ifEmpty { "vi_remote_$i" }
                val topic = item.optString("topic").trim().ifEmpty { "Tiếng Việt" }
                parsedVi.add(
                    MathProblem(
                        grade = 7,
                        subject = "Tiếng Việt",
                        topic = topic,
                        question = q,
                        answer = null,
                        textAnswer = ans,
                        displayAnswer = ans,
                        signature = "VI_${id}_${q.hashCode()}"
                    )
                )
            }

            if (parsedEn.size >= ENGLISH_QUESTIONS_PER_SESSION && parsedVi.size >= VIETNAMESE_QUESTIONS_PER_SESSION) {
                remoteEnglishPool = parsedEn
                remoteVietnamesePool = parsedVi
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
        val viPool = if (remoteVietnamesePool.size >= VIETNAMESE_QUESTIONS_PER_SESSION) {
            remoteVietnamesePool
        } else {
            defaultVietnamesePool()
        }

        val sessionUsed = LinkedHashSet<String>()
        val selectedEn = pickUniqueQuestions(enPool, ENGLISH_QUESTIONS_PER_SESSION, sessionUsed)
        val selectedVi = pickUniqueQuestions(viPool, VIETNAMESE_QUESTIONS_PER_SESSION, sessionUsed)

        usedSignaturesHistory.addAll(sessionUsed)
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putStringSet(KEY_USED_SIGNATURES, usedSignaturesHistory.toSet())
            ?.apply()

        val merged = ArrayList<MathProblem>(TOTAL_SESSION_QUESTIONS)
        for (i in 0 until 10) {
            merged.add(selectedEn[i])
            merged.add(selectedVi[i])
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
        MathProblem(7, "Tiếng Việt", "Từ láy", "[Tiếng Việt] Điền từ láy tả dáng đi chậm rãi: bước đi ___.", null, "thong thả", "thong thả", "VI_DEF_1"),
        MathProblem(7, "Tiếng Việt", "Từ đồng nghĩa", "[Tiếng Việt] Từ đồng nghĩa với 'siêng năng' là gì? (2 từ)", null, "chăm chỉ", "chăm chỉ", "VI_DEF_2"),
        MathProblem(7, "Tiếng Việt", "Từ trái nghĩa", "[Tiếng Việt] Từ trái nghĩa với 'đoàn kết' là gì? (2 từ)", null, "chia rẽ", "chia rẽ", "VI_DEF_3"),
        MathProblem(7, "Tiếng Việt", "Chính tả", "[Tiếng Việt] Điền 's' hay 'x' vào chỗ trống: chim ___ẻo.", null, "s", "s", "VI_DEF_4"),
        MathProblem(7, "Tiếng Việt", "Chính tả", "[Tiếng Việt] Điền 'tr' hay 'ch' vào chỗ trống: ___ung thực.", null, "tr", "tr", "VI_DEF_5"),
        MathProblem(7, "Tiếng Việt", "Thành ngữ", "[Tiếng Việt] Hoàn thành thành ngữ: 'Ăn quả nhớ kẻ ___ cây'.", null, "trồng", "trồng", "VI_DEF_6"),
        MathProblem(7, "Tiếng Việt", "Thành ngữ", "[Tiếng Việt] Hoàn thành thành ngữ: 'Gần mực thì đen, gần đèn thì ___'.", null, "sáng", "sáng", "VI_DEF_7"),
        MathProblem(7, "Tiếng Việt", "Ngữ pháp", "[Tiếng Việt] Trong câu 'Mẹ đang nấu cơm', vị ngữ là gì? (3 từ)", null, "đang nấu cơm", "đang nấu cơm", "VI_DEF_8"),
        MathProblem(7, "Tiếng Việt", "Từ loại", "[Tiếng Việt] Từ 'nhanh nhẹn' thuộc từ loại nào? (2 từ)", null, "tính từ", "tính từ", "VI_DEF_9"),
        MathProblem(7, "Tiếng Việt", "Ca dao", "[Tiếng Việt] Điền từ còn thiếu: 'Công cha như núi Thái Sơn / Nghĩa mẹ như nước trong nguồn chảy ___'.", null, "ra", "ra", "VI_DEF_10")
    )

    fun checkAnswer(problem: MathProblem, rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false

        val expectedText = problem.textAnswer
        if (expectedText != null) {
            val normInput = trimmed.lowercase().replace(Regex("""\s+"""), " ")
            val normExpected = expectedText.lowercase().replace(Regex("""\s+"""), " ")
            return normInput == normExpected
        }

        val expectedNum = problem.answer ?: return false
        val cleaned = trimmed.replace(",", ".")
        val parsed = cleaned.toDoubleOrNull() ?: return false
        return kotlin.math.abs(parsed - expectedNum) < 1e-3
    }
}
