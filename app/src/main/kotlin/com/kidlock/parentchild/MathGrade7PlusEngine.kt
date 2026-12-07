package com.kidlock.parentchild

import kotlin.math.abs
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
    private const val TOTAL_SESSION_QUESTIONS = 10
    private val usedSignaturesInSession = LinkedHashSet<String>()

    fun resetSession() {
        usedSignaturesInSession.clear()
    }

    fun nextProblem(
        stepIndex: Int,
        streakWrong: Int,
        cycleIndex: Int
    ): MathProblem {
        if (usedSignaturesInSession.size >= TOTAL_SESSION_QUESTIONS) {
            usedSignaturesInSession.clear()
        }

        val normalizedStep = (stepIndex.coerceAtLeast(0)) % TOTAL_SESSION_QUESTIONS
        val isEnglishSlot = normalizedStep % 2 == 1

        var attempt = 0
        while (attempt < 40) {
            val candidate = if (isEnglishSlot) {
                generateEnglishGrade7(normalizedStep, usedSignaturesInSession.size)
            } else {
                val mathTier = ((normalizedStep / 2) * 2 + (streakWrong / 2) + (cycleIndex / 2))
                    .coerceIn(0, 9)
                generateMathGrade7Advanced(mathTier)
            }

            if (candidate.signature !in usedSignaturesInSession) {
                usedSignaturesInSession.add(candidate.signature)
                return candidate
            }
            attempt += 1
        }

        val fallback = generateMathGrade7Advanced(normalizedStep % 10)
        usedSignaturesInSession.add(fallback.signature)
        return fallback
    }

    fun generate(grade: Int, streakWrong: Int, cycleIndex: Int): MathProblem {
        val tier = ((grade - 7) * 2 + streakWrong + cycleIndex).coerceIn(0, 9)
        return nextProblem(stepIndex = tier, streakWrong = streakWrong, cycleIndex = cycleIndex)
    }

    private fun generateMathGrade7Advanced(typeIndex: Int): MathProblem {
        return when (typeIndex.coerceIn(0, 9)) {
            0 -> {
                val a = Random.nextInt(4, 15)
                val b = Random.nextInt(2, 9)
                val c = Random.nextInt(3, 12)
                val d = Random.nextInt(2, 7)
                val ans = (a * b - (c + d) * 2).toDouble()
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Bieu thuc so nguyen",
                    question = "[Toan 7 - Dang 1] Tinh: $a * $b - 2 * ($c + $d)",
                    answer = ans,
                    textAnswer = null,
                    displayAnswer = ans.toInt().toString(),
                    signature = "M1_${a}_${b}_${c}_${d}"
                )
            }
            1 -> {
                val halfPairs = listOf(
                    Triple(1, 2, 1.5),
                    Triple(3, 2, 2.5),
                    Triple(5, 2, 3.5),
                    Triple(7, 4, 2.25),
                    Triple(9, 4, 2.75),
                    Triple(11, 4, 3.25)
                )
                val (num, den, baseVal) = halfPairs[Random.nextInt(halfPairs.size)]
                val extra = Random.nextInt(1, 6)
                val ans = baseVal + extra
                val ansStr = if (ans % 1.0 == 0.0) ans.toInt().toString() else ans.toString()
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "So huu ti",
                    question = "[Toan 7 - Dang 2] Tinh (nhap so thap phan hoac nguyen): $num/$den + $extra",
                    answer = ans,
                    textAnswer = null,
                    displayAnswer = ansStr,
                    signature = "M2_${num}_${den}_${extra}"
                )
            }
            2 -> {
                val base = Random.nextInt(2, 6)
                val m = Random.nextInt(2, 5)
                val n = Random.nextInt(1, 4)
                val k = Random.nextInt(1, 3)
                val exp = (m + n - k).coerceAtLeast(1)
                val ans = Math.pow(base.toDouble(), exp.toDouble())
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Luy thua",
                    question = "[Toan 7 - Dang 3] Tinh gia tri: $base^$m * $base^$n : $base^$k",
                    answer = ans,
                    textAnswer = null,
                    displayAnswer = ans.toLong().toString(),
                    signature = "M3_${base}_${m}_${n}_${k}"
                )
            }
            3 -> {
                val x = Random.nextInt(-8, 10).let { if (it == 0) -4 else it }
                val a = Random.nextInt(2, 6)
                val b = Random.nextInt(-7, 8).let { if (it == 0) 3 else it }
                val rhs = a * (x + b)
                val bText = if (b >= 0) "+ $b" else "- ${abs(b)}"
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Tim x",
                    question = "[Toan 7 - Dang 4] Tim x biet: $a * (x $bText) = $rhs",
                    answer = x.toDouble(),
                    textAnswer = null,
                    displayAnswer = x.toString(),
                    signature = "M4_${a}_${b}_${rhs}"
                )
            }
            4 -> {
                val d = Random.nextInt(2, 6)
                val b = Random.nextInt(2, 6)
                val c = Random.nextInt(2, 8)
                val a = Random.nextInt(-6, 7)
                val targetC = if ((c * b) % d == 0) c else c * d
                val expectedX = (targetC * b) / d - a
                val aText = if (a >= 0) "+ $a" else "- ${abs(a)}"
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Ti le thuc",
                    question = "[Toan 7 - Dang 5] Tim x biet: (x $aText) / $b = $targetC / $d",
                    answer = expectedX.toDouble(),
                    textAnswer = null,
                    displayAnswer = expectedX.toString(),
                    signature = "M5_${a}_${b}_${targetC}_${d}"
                )
            }
            5 -> {
                val a = Random.nextInt(2, 5)
                val b = Random.nextInt(-6, 7).let { if (it == 0) 2 else it }
                val k = Random.nextInt(2, 8)
                val rhs = a * k
                val x1 = (rhs - b).toDouble() / a
                val x2 = (-rhs - b).toDouble() / a
                val largerRoot = maxOf(x1, x2)
                val bText = if (b >= 0) "+ $b" else "- ${abs(b)}"
                val disp = if (largerRoot % 1.0 == 0.0) largerRoot.toInt().toString() else largerRoot.toString()
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Gia tri tuyet doi",
                    question = "[Toan 7 - Dang 6] Tim nghiem x lon hon cua |${a}x $bText| = $rhs",
                    answer = largerRoot,
                    textAnswer = null,
                    displayAnswer = disp,
                    signature = "M6_${a}_${b}_${rhs}"
                )
            }
            6 -> {
                val x = Random.nextInt(-4, 6).let { if (it == 0) -2 else it }
                val a = Random.nextInt(1, 5)
                val b = Random.nextInt(-6, 7)
                val c = Random.nextInt(-10, 12)
                val valP = (a * x * x + b * x + c).toDouble()
                val bStr = if (b >= 0) "+ ${b}x" else "- ${abs(b)}x"
                val cStr = if (c >= 0) "+ $c" else "- ${abs(c)}"
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Gia tri da thuc",
                    question = "[Toan 7 - Dang 7] Cho P(x) = ${a}x^2 $bStr $cStr. Tinh P($x)",
                    answer = valP,
                    textAnswer = null,
                    displayAnswer = valP.toInt().toString(),
                    signature = "M7_${a}_${b}_${c}_${x}"
                )
            }
            7 -> {
                val a = Random.nextInt(2, 6)
                val b = Random.nextInt(2, 6).let { if (it == a) it + 1 else it }
                val k = Random.nextInt(2, 7)
                val xVal = a * k
                val yVal = b * k
                val sumXY = xVal + yVal
                MathProblem(
                    grade = 7,
                    subject = "Toan 7",
                    topic = "Day ti so bang nhau",
                    question = "[Toan 7 - Dang 8] Biet x/$a = y/$b va x + y = $sumXY. Tim x",
                    answer = xVal.toDouble(),
                    textAnswer = null,
                    displayAnswer = xVal.toString(),
                    signature = "M8_${a}_${b}_${k}"
                )
            }
            8 -> {
                val n = Random.nextInt(-4, 5)
                val remVal = Random.nextInt(3, 9)
                val m = n + remVal
                val maxX = remVal - n
                val mStr = if (m >= 0) "+ $m" else "- ${abs(m)}"
                val nStr = if (n >= 0) "+ $n" else "- ${abs(n)}"
                MathProblem(
                    grade = 7,
                    subject = "Toan 7 NC",
                    topic = "So nguyen chia het",
                    question = "[Toan 7 Nang cao - Dang 9] Tim so nguyen x lon nhat de (x $mStr) chia het cho (x $nStr)",
                    answer = maxX.toDouble(),
                    textAnswer = null,
                    displayAnswer = maxX.toString(),
                    signature = "M9_${m}_${n}"
                )
            }
            else -> {
                val kOptions = listOf(1, 3, 4, 9)
                val k = kOptions[Random.nextInt(kOptions.size)]
                val ans = k.toDouble() / (k + 1).toDouble()
                val ansStr = ans.toString()
                MathProblem(
                    grade = 7,
                    subject = "Toan 7 NC",
                    topic = "Day phan so quy luat",
                    question = "[Toan 7 Nang cao - Dang 10] Tinh S = 1/(1*2) + 1/(2*3) + ... + 1/($k*${k + 1}) (so thap phan)",
                    answer = ans,
                    textAnswer = null,
                    displayAnswer = ansStr,
                    signature = "M10_$k"
                )
            }
        }
    }

    private fun generateEnglishGrade7(slotIndex: Int, usedCountInSession: Int): MathProblem {
        val pool = listOf(
            MathProblem(7, "Anh 7", "Present Simple", "[Anh 7] My brother usually ___ (play) football after school. (1 tu)", null, "plays", "plays", "E1_plays"),
            MathProblem(7, "Anh 7", "Past Simple", "[Anh 7] We ___ (visit) our grandparents last Sunday. (1 tu)", null, "visited", "visited", "E2_visited"),
            MathProblem(7, "Anh 7", "Comparative", "[Anh 7] This math test is ___ (easy) than the last one. (1 tu)", null, "easier", "easier", "E3_easier"),
            MathProblem(7, "Anh 7", "Modal Verb", "[Anh 7] Students ___ wear uniforms on Mondays. (should / must / can)", null, "must", "must", "E4_must"),
            MathProblem(7, "Anh 7", "Preposition", "[Anh 7] English class starts ___ 7:30 a.m. (in / on / at)", null, "at", "at", "E5_at"),
            MathProblem(7, "Anh 7", "Past Simple", "[Anh 7] Past tense of 'go': Yesterday she ___ to school. (1 tu)", null, "went", "went", "E6_went"),
            MathProblem(7, "Anh 7", "Future Simple", "[Anh 7] I think it ___ (rain) this afternoon. (will rain -> 2 tu)", null, "will rain", "will rain", "E7_will_rain"),
            MathProblem(7, "Anh 7", "Present Continuous", "[Anh 7] Listen! Birds ___ (sing) outside. (are singing -> 2 tu)", null, "are singing", "are singing", "E8_are_singing"),
            MathProblem(7, "Anh 7", "Comparative", "[Anh 7] A car is ___ (expensive) than a bike. (more expensive -> 2 tu)", null, "more expensive", "more expensive", "E9_more_expensive"),
            MathProblem(7, "Anh 7", "Preposition", "[Anh 7] Our trip is ___ Friday morning. (in / on / at)", null, "on", "on", "E10_on")
        )

        val idx = ((slotIndex + usedCountInSession) % pool.size + pool.size) % pool.size
        return pool[idx]
    }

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
        return abs(parsed - expectedNum) < 1e-3
    }
}
