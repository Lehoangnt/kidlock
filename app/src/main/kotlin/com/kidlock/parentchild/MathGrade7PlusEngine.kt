package com.kidlock.parentchild

import kotlin.random.Random

data class MathProblem(
    val grade: Int,
    val question: String,
    val answer: Double,
    val displayAnswer: String
)

object MathGrade7PlusEngine {
    fun generate(grade: Int, streakWrong: Int, cycleIndex: Int): MathProblem {
        val effectiveGrade = (grade + (streakWrong / 2) + (cycleIndex / 3)).coerceIn(7, 10)
        return when (effectiveGrade) {
            7 -> grade7Problem()
            8 -> grade8Problem()
            9 -> grade9Problem()
            else -> grade10PlusProblem()
        }
    }

    private fun grade7Problem(): MathProblem {
        return when (Random.nextInt(3)) {
            0 -> {
                val a = Random.nextInt(2, 9)
                val b = Random.nextInt(3, 12)
                val c = Random.nextInt(5, 25)
                val ans = (a * b - c).toDouble()
                MathProblem(7, "Lớp 7: Tính giá trị biểu thức A = $a × $b - $c", ans, ans.toInt().toString())
            }
            1 -> {
                val x = Random.nextInt(-8, 15).let { if (it == 0) 6 else it }
                val a = Random.nextInt(2, 6)
                val b = Random.nextInt(3, 15)
                val rhs = a * x + b
                MathProblem(7, "Lớp 7: Tìm x biết ${a}x + $b = $rhs", x.toDouble(), x.toString())
            }
            else -> {
                val a = Random.nextInt(-12, 12)
                val b = Random.nextInt(2, 8)
                val c = Random.nextInt(1, 10)
                val ans = (a * b + c).toDouble()
                MathProblem(7, "Lớp 7: Tính ($a) × $b + $c", ans, ans.toInt().toString())
            }
        }
    }

    private fun grade8Problem(): MathProblem {
        return when (Random.nextInt(3)) {
            0 -> {
                val a = Random.nextInt(2, 8)
                val b = Random.nextInt(1, 7)
                val ans = ((a + b) * (a + b) - (a * a + b * b)).toDouble()
                MathProblem(8, "Lớp 8: Tính ($a + $b)² - ($a² + $b²)", ans, ans.toInt().toString())
            }
            1 -> {
                val a = Random.nextInt(2, 5)
                val coeffL = 2 * a + 1
                val constL = -3
                val coeffR = a + 1
                val constR = a + 5
                val targetX = (constR - constL) / (coeffL - coeffR)
                MathProblem(
                    8,
                    "Lớp 8: Giải phương trình ${coeffL}x ${if (constL >= 0) "+ $constL" else "- ${-constL}"} = ${coeffR}x + $constR",
                    targetX.toDouble(),
                    targetX.toString()
                )
            }
            else -> {
                val x = Random.nextInt(2, 9)
                val ans = (x * x - 4).toDouble()
                MathProblem(8, "Lớp 8: Tính giá trị x² - 4 tại x = $x", ans, ans.toInt().toString())
            }
        }
    }

    private fun grade9Problem(): MathProblem {
        return when (Random.nextInt(2)) {
            0 -> {
                val x = Random.nextInt(2, 10)
                val a = Random.nextInt(2, 6)
                val b = Random.nextInt(1, 12)
                val y = Random.nextInt(1, 8)
                val sum1 = a * x + b * y
                val sum2 = x + y
                MathProblem(
                    9,
                    "Lớp 9 (Hệ pt): Cho x + y = $sum2 và ${a}x + ${b}y = $sum1. Tìm giá trị của x",
                    x.toDouble(),
                    x.toString()
                )
            }
            else -> {
                val r1 = Random.nextInt(1, 7)
                val r2 = Random.nextInt(1, 7)
                val bCoeff = -(r1 + r2)
                val cCoeff = r1 * r2
                val maxRoot = maxOf(r1, r2)
                val bStr = if (bCoeff >= 0) "+ ${bCoeff}x" else "- ${-bCoeff}x"
                val cStr = if (cCoeff >= 0) "+ $cCoeff" else "- ${-cCoeff}"
                MathProblem(
                    9,
                    "Lớp 9: Tìm nghiệm lớn hơn của phương trình x² $bStr $cStr = 0",
                    maxRoot.toDouble(),
                    maxRoot.toString()
                )
            }
        }
    }

    private fun grade10PlusProblem(): MathProblem {
        val a = Random.nextInt(2, 6)
        val b = Random.nextInt(1, 9)
        val x0 = Random.nextInt(2, 7)
        val deriv = (2 * a * x0 + b).toDouble()
        return MathProblem(
            10,
            "Lớp 10+: Cho f(x) = ${a}x² + ${b}x. Tính đạo hàm f'($x0)",
            deriv,
            deriv.toInt().toString()
        )
    }

    fun checkAnswer(problem: MathProblem, rawInput: String): Boolean {
        val cleaned = rawInput.trim().replace(",", ".")
        val parsed = cleaned.toDoubleOrNull() ?: return false
        return kotlin.math.abs(parsed - problem.answer) < 1e-4
    }
}
