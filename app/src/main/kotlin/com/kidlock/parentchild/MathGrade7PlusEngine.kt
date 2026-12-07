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
                    subject = "Toán 7",
                    topic = "Biểu thức số nguyên",
                    question = "[Toán 7 - Dạng 1] Tính giá trị: $a × $b - 2 × ($c +$d)",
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
                    grade