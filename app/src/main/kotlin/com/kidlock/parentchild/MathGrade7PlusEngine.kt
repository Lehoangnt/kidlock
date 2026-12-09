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
        return when (Random.nextInt(8)) {
            0 -> {
                val items = listOf(
                    Triple("My brother", "play football after school", "plays"),
                    Triple("She", "drink milk every morning", "drinks"),
                    Triple("Tom", "read books before bedtime", "reads"),
                    Triple("Lan", "ride her bike to school", "rides"),
                    Triple("He", "wash his hands before meals", "washes")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] ${x.first} usually ___ (${x.second.substringBefore(" ")}) every day. (1 từ)"
                MathProblem(7, "Tiếng Anh", "Present Simple", q, null, x.third, x.third, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            1 -> {
                val items = listOf(
                    Triple("They", "not go", "don't go"),
                    Triple("He", "not like", "doesn't like"),
                    Triple("She", "not eat", "doesn't eat"),
                    Triple("We", "not watch", "don't watch")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] ${x.first} ___ (${x.second}) fast food on weekdays. (2 từ)"
                MathProblem(7, "Tiếng Anh", "Present Simple (-)", q, null, x.third, x.third, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            2 -> {
                val items = listOf(
                    Triple("yesterday", "go", "went"),
                    Triple("last Sunday", "visit", "visited"),
                    Triple("two days ago", "buy", "bought"),
                    Triple("last night", "see", "saw"),
                    Triple("yesterday morning", "write", "wrote")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] We ___ (${x.second}) to the library ${x.first}. (1 từ)"
                MathProblem(7, "Tiếng Anh", "Past Simple", q, null, x.third, x.third, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            3 -> {
                val items = listOf(
                    Triple("easy", "easier"),
                    Triple("fast", "faster"),
                    Triple("tall", "taller"),
                    Triple("big", "bigger"),
                    Triple("expensive", "more expensive"),
                    Triple("interesting", "more interesting")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] This task is ___ (${x.first}) than the last one."
                MathProblem(7, "Tiếng Anh", "Comparative", q, null, x.second, x.second, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            4 -> {
                val items = listOf(
                    Pair("7:30 a.m.", "at"),
                    Pair("Monday morning", "on"),
                    Pair("July", "in"),
                    Pair("noon", "at"),
                    Pair("Friday", "on"),
                    Pair("winter", "in")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] Our class starts ___ ${x.first}. (in / on / at)"
                MathProblem(7, "Tiếng Anh", "Preposition", q, null, x.second, x.second, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            5 -> {
                val items = listOf(
                    Triple("Look! The birds", "fly", "are flying"),
                    Triple("Listen! The baby", "cry", "is crying"),
                    Triple("Be quiet! They", "study", "are studying"),
                    Triple("Look! The dog", "run", "is running")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] ${x.first} ___ (${x.second}) right now. (2 từ)"
                MathProblem(7, "Tiếng Anh", "Present Continuous", q, null, x.third, x.third, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            6 -> {
                val items = listOf(
                    Triple("I think it", "rain", "will rain"),
                    Triple("She promises she", "help", "will help"),
                    Triple("We hope we", "win", "will win"),
                    Triple("He says he", "come", "will come")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] ${x.first} ___ (${x.second}) tomorrow. (2 từ)"
                MathProblem(7, "Tiếng Anh", "Future Simple", q, null, x.third, x.third, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
            else -> {
                val items = listOf(
                    Pair("Opposite of 'hot'", "cold"),
                    Pair("Opposite of 'big'", "small"),
                    Pair("Opposite of 'fast'", "slow"),
                    Pair("Opposite of 'happy'", "sad"),
                    Pair("Opposite of 'early'", "late")
                )
                val x = items[Random.nextInt(items.size)]
                val q = "[Anh] ${x.first}: ___"
                MathProblem(7, "Tiếng Anh", "Vocabulary", q, null, x.second, x.second, "EN_DIV_${fallbackSeq}_${q.hashCode()}")
            }
        }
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
