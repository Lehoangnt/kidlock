package com.kidlock.parentchild

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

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

private data class EnTemplate(
    val topic: String,
    val question: String,
    val answer: String
)

object MathGrade7PlusEngine {
    const val TOTAL_SESSION_QUESTIONS = 20
    const val ENGLISH_QUESTIONS_PER_SESSION = 10
    const val VIETNAMESE_QUESTIONS_PER_SESSION = 10

    const val DEFAULT_REMOTE_URL =
        "https://raw.githubusercontent.com/Lehoangnt/kidlock/refs/heads/main/kidlock_questions.json"

    private const val PREFS_NAME = "kidlock_question_bank_prefs"
    private const val KEY_USED_SIGNATURES = "used_signatures_all_time"
    private const val KEY_CACHED_JSON = "cached_remote_questions_json"
    private const val MAX_STORED_SIGNATURES = 2000

    private val usedSignaturesHistory = LinkedHashSet<String>()
    private var lastSessionSignatures: Set<String> = emptySet()
    private var remoteEnglishPool: List<MathProblem> = emptyList()
    private var remoteVietnamesePool: List<MathProblem> = emptyList()
    private var sessionDeck: List<MathProblem> = emptyList()
    private var deckCursor: Int = 0
    private var initialized: Boolean = false
    private var fallbackSeq: Int = 0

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
        sessionUsed: MutableSet<String>,
        isEnglish: Boolean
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

        var guard = 0
        while (picked.size < count && guard < 300) {
            guard++
            val generated = if (isEnglish) generateDiverseEnglish() else generateDiverseMath()
            if (generated.signature !in usedSignaturesHistory &&
                generated.signature !in sessionUsed &&
                generated.signature !in lastSessionSignatures
            ) {
                picked.add(generated)
                sessionUsed.add(generated.signature)
            }
        }

        while (picked.size < count) {
            val generated = if (isEnglish) generateDiverseEnglish() else generateDiverseMath()
            if (generated.signature !in sessionUsed) {
                picked.add(generated)
                sessionUsed.add(generated.signature)
            }
        }

        return picked
    }

    private fun generateDiverseEnglish(): MathProblem {
        fallbackSeq++
        val tpl: EnTemplate = when (Random.nextInt(8)) {
            0 -> {
                val list = listOf(
                    EnTemplate("Present Simple", "[Anh] My brother usually ___ (play) football after school. (1 từ)", "plays"),
                    EnTemplate("Present Simple", "[Anh] She always ___ (drink) milk in the morning. (1 từ)", "drinks"),
                    EnTemplate("Present Simple", "[Anh] Tom often ___ (read) books before bedtime. (1 từ)", "reads"),
                    EnTemplate("Present Simple", "[Anh] Lan usually ___ (ride) her bike to school. (1 từ)", "rides"),
                    EnTemplate("Present Simple", "[Anh] He always ___ (wash) his hands before meals. (1 từ)", "washes")
                )
                list[Random.nextInt(list.size)]
            }
            1 -> {
                val list = listOf(
                    EnTemplate("Present Simple (-)", "[Anh] They ___ (not go) to fast food stalls on weekdays. (2 từ)", "don't go"),
                    EnTemplate("Present Simple (-)", "[Anh] He ___ (not like) bitter coffee. (2 từ)", "doesn't like"),
                    EnTemplate("Present Simple (-)", "[Anh] She ___ (not eat) candy at night. (2 từ)", "doesn't eat"),
                    EnTemplate("Present Simple (-)", "[Anh] We ___ (not watch) TV during study time. (2 từ)", "don't watch")
                )
                list[Random.nextInt(list.size)]
            }
            2 -> {
                val list = listOf(
                    EnTemplate("Past Simple", "[Anh] We ___ (go) to the library yesterday. (1 từ)", "went"),
                    EnTemplate("Past Simple", "[Anh] They ___ (visit) their grandparents last Sunday. (1 từ)", "visited"),
                    EnTemplate("Past Simple", "[Anh] She ___ (buy) a new notebook two days ago. (1 từ)", "bought"),
                    EnTemplate("Past Simple", "[Anh] He ___ (see) a big dog last night. (1 từ)", "saw"),
                    EnTemplate("Past Simple", "[Anh] I ___ (write) a letter yesterday morning. (1 từ)", "wrote")
                )
                list[Random.nextInt(list.size)]
            }
            3 -> {
                val list = listOf(
                    EnTemplate("Comparative", "[Anh] This task is ___ (easy) than the last one. (1 từ)", "easier"),
                    EnTemplate("Comparative", "[Anh] A train is ___ (fast) than a bicycle. (1 từ)", "faster"),
                    EnTemplate("Comparative", "[Anh] Minh is ___ (tall) than Nam. (1 từ)", "taller"),
                    EnTemplate("Comparative", "[Anh] This box is ___ (big) than that box. (1 từ)", "bigger"),
                    EnTemplate("Comparative", "[Anh] This bag is ___ (expensive) than that one. (2 từ)", "more expensive"),
                    EnTemplate("Comparative", "[Anh] Math is ___ (interesting) than this game. (2 từ)", "more interesting")
                )
                list[Random.nextInt(list.size)]
            }
            4 -> {
                val list = listOf(
                    EnTemplate("Preposition", "[Anh] Our class starts ___ 7:30 a.m. (in / on / at)", "at"),
                    EnTemplate("Preposition", "[Anh] Our exam is ___ Monday morning. (in / on / at)", "on"),
                    EnTemplate("Preposition", "[Anh] We go on vacation ___ July. (in / on / at)", "in"),
                    EnTemplate("Preposition", "[Anh] Lunch break begins ___ noon. (in / on / at)", "at"),
                    EnTemplate("Preposition", "[Anh] There is no school ___ Sunday. (in / on / at)", "on"),
                    EnTemplate("Preposition", "[Anh] It is cold ___ winter. (in / on / at)", "in")
                )
                list[Random.nextInt(list.size)]
            }
            5 -> {
                val list = listOf(
                    EnTemplate("Present Continuous", "[Anh] Look! The birds ___ (fly) in the sky right now. (2 từ)", "are flying"),
                    EnTemplate("Present Continuous", "[Anh] Listen! The baby ___ (cry) in the room. (2 từ)", "is crying"),
                    EnTemplate("Present Continuous", "[Anh] Be quiet! They ___ (study) for the test. (2 từ)", "are studying"),
                    EnTemplate("Present Continuous", "[Anh] Look! The dog ___ (run) in the yard. (2 từ)", "is running")
                )
                list[Random.nextInt(list.size)]
            }
            6 -> {
                val list = listOf(
                    EnTemplate("Future Simple", "[Anh] I think it ___ (rain) tomorrow afternoon. (2 từ)", "will rain"),
                    EnTemplate("Future Simple", "[Anh] She promises she ___ (help) us tomorrow. (2 từ)", "will help"),
                    EnTemplate("Future Simple", "[Anh] We hope we ___ (win) the match tomorrow. (2 từ)", "will win"),
                    EnTemplate("Future Simple", "[Anh] He says he ___ (come) early tomorrow. (2 từ)", "will come")
                )
                list[Random.nextInt(list.size)]
            }
            else -> {
                val list = listOf(
                    EnTemplate("Vocabulary", "[Anh] Opposite of 'hot': ___", "cold"),
                    EnTemplate("Vocabulary", "[Anh] Opposite of 'big': ___", "small"),
                    EnTemplate("Vocabulary", "[Anh] Opposite of 'fast': ___", "slow"),
                    EnTemplate("Vocabulary", "[Anh] Opposite of 'happy': ___", "sad"),
                    EnTemplate("Vocabulary", "[Anh] Opposite of 'early': ___", "late")
                )
                list[Random.nextInt(list.size)]
            }
        }

        val sig = "EN_DIV_${fallbackSeq}_${tpl.question.hashCode()}"
        return MathProblem(
            grade = 7,
            subject = "Tiếng Anh",
            topic = tpl.topic,
            question = tpl.question,
            answer = null,
            textAnswer = tpl.answer,
            displayAnswer = tpl.answer,
            signature = sig
        )
    }

    private fun generateDiverseMath(): MathProblem {
        fallbackSeq++
        return when (Random.nextInt(6)) {
            0 -> {
                val a = Random.nextInt(20, 120)
                val b = Random.nextInt(3, 18)
                val c = Random.nextInt(2, 12)
                val ans = a + b * c
                val q = "[Toán] Tính giá trị: $a + $b x $c = ?"
                MathProblem(7, "Toán", "Biểu thức", q, ans.toDouble(), ans.toString(), ans.toString(), "MATH_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            1 -> {
                val a = Random.nextInt(2, 12)
                val x = Random.nextInt(3, 30)
                val b = Random.nextInt(5, 40)
                val total = a * x + b
                val q = "[Toán] Tìm x biết: ${a}x + $b = $total"
                MathProblem(7, "Toán", "Tìm x", q, x.toDouble(), x.toString(), x.toString(), "MATH_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            2 -> {
                val pct = listOf(10, 15, 20, 25, 40, 50)[Random.nextInt(6)]
                val base = listOf(60, 80, 100, 120, 160, 200, 250, 400)[Random.nextInt(8)]
                val ans = (pct * base) / 100
                val q = "[Toán] Tính $pct% của $base"
                MathProblem(7, "Toán", "Phần trăm", q, ans.toDouble(), ans.toString(), ans.toString(), "MATH_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            3 -> {
                val base = Random.nextInt(2, 6)
                val e1 = Random.nextInt(2, 4)
                val e2 = Random.nextInt(1, 3)
                val ans = Math.pow(base.toDouble(), (e1 + e2).toDouble()).toInt()
                val q = "[Toán] Tính: $base^$e1 x $base^$e2 = ?"
                MathProblem(7, "Toán", "Lũy thừa", q, ans.toDouble(), ans.toString(), ans.toString(), "MATH_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            4 -> {
                val start = Random.nextInt(5, 50)
                val step = Random.nextInt(3, 15)
                val n1 = start
                val n2 = start + step
                val n3 = start + 2 * step
                val ans = start + 3 * step
                val q = "[Toán] Số tiếp theo của dãy: $n1, $n2, $n3, ?"
                MathProblem(7, "Toán", "Dãy số", q, ans.toDouble(), ans.toString(), ans.toString(), "MATH_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            else -> {
                val w = Random.nextInt(4, 15)
                val h = Random.nextInt(w + 2, w + 15)
                val ans = w * h
                val q = "[Toán] Diện tích hình chữ nhật dài $h, rộng $w là:"
                MathProblem(7, "Toán", "Hình học", q, ans.toDouble(), ans.toString(), ans.toString(), "MATH_DIV_${fallbackSeq}_${q.hashCode()}")
            }
        }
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
        val selectedEn = pickUniqueQuestions(enPool, ENGLISH_QUESTIONS_PER_SESSION, sessionUsed, isEnglish = true)
        val selectedMath = pickUniqueQuestions(mathPool, VIETNAMESE_QUESTIONS_PER_SESSION, sessionUsed, isEnglish = false)

        usedSignaturesHistory.addAll(sessionUsed)
        while (usedSignaturesHistory.size > MAX_STORED_SIGNATURES) {
            val oldest = usedSignaturesHistory.firstOrNull() ?: break
            usedSignaturesHistory.remove(oldest)
        }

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
