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

    // Giữ tương thích nếu nơi khác gọi generate(...)
    fun generate(grade: Int, streakWrong: Int, cycleIndex: Int): MathProblem {
        val tier = ((grade - 7) * 2 + streakWrong + cycleIndex).coerceIn(0, 9)
        return nextProblem(stepIndex = tier, streakWrong = streakWrong, cycleIndex = cycleIndex)
    }

    private fun generateMathGrade7Advanced(typeIndex: Int): MathProblem {
        return when (typeIndex.coerceIn(0, 9)) {
            0 -> {
                // Dạng 1: Biểu thức số nguyên có ngoặc & thứ tự phép tính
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
                // Dạng 2: Cộng/trừ phân số cho kết quả thập phân gọn hoặc số nguyên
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
                    subject = "Toán 7",
                    topic = "Số hữu tỉ",
                    question = "[Toán 7 - Dạng 2] Tính (nhập số thập phân hoặc số nguyên): $num/$den +$extra",
                    answer = ans,
                    textAnswer = null,
                    displayAnswer = ansStr,
                    signature = "M2_${num}_${den}_${extra}"
                )
            }
            2 -> {
                // Dạng 3: Lũy thừa số hữu tỉ / nhân chia lũy thừa cùng cơ số
                val base = Random.nextInt(2, 6)
                val m = Random.nextInt(2, 5)
                val n = Random.nextInt(1, 4)
                val k = Random.nextInt(1, 3)
                val exp = (m + n - k).coerceAtLeast(1)
                val ans = Math.pow(base.toDouble(), exp.toDouble())
                MathProblem(
                    grade = 7,
                    subject = "Toán 7",
                    topic = "Lũy thừa",
                    question = "[Toán 7 - Dạng 3] Tính giá trị của $base^$m × $base^$n : $base^$k",
                    answer = ans,
                    textAnswer = null,
                    displayAnswer = ans.toLong().toString(),
                    signature = "M3_${base}_${m}_${n}_${k}"
                )
            }
            3 -> {
                // Dạng 4: Tìm x trong phương trình bậc nhất có ngoặc & số âm
                val x = Random.nextInt(-8, 10).let { if (it == 0) -4 else it }
                val a = Random.nextInt(2, 6)
                val b = Random.nextInt(-7, 8).let { if (it == 0) 3 else it }
                val rhs = a * (x + b)
                val bText = if (b >= 0) "+ $b" else "- ${abs(b)}"
                MathProblem(
                    grade = 7,
                    subject = "Toán 7",
                    topic = "Tìm x",
                    question = "[Toán 7 - Dạng 4] Tìm x biết: $a × (x $bText) =$rhs",
                    answer = x.toDouble(),
                    textAnswer = null,
                    displayAnswer = x.toString(),
                    signature = "M4_${a}_${b}_${rhs}"
                )
            }
            4 -> {
                // Dạng 5: Tỉ lệ thức (x + a) / b = c / d -> tìm x nguyên
                val d = Random.nextInt(2, 6)
                val b = Random.nextInt(2, 6)
                val c = Random.nextInt(2, 8)
                val a = Random.nextInt(-6, 7)
                val xVal = (c * b) / d - a
                val targetC = if ((c * b) % d == 0) c else c * d
                val expectedX = (targetC * b) / d - a
                val aText = if (a >= 0) "+ $a" else "- ${abs(a)}"
                MathProblem(
                    grade = 7,
                    subject = "Toán 7",
                    topic = "Tỉ lệ thức",
                    question = "[Toán 7 - Dạng 5] Tìm x biết: (x $aText) /$b = $targetC / $d",
                    answer = expectedX.toDouble(),
                    textAnswer = null,
                    displayAnswer = expectedX.toString(),
                    signature = "M5_${a}_${b}_${targetC}_${d}"
                )
            }
            5 -> {
                // Dạng 6: Giá trị tuyệt đối |ax + b| = val -> tìm nghiệm x lớn hơn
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
                    subject = "Toán 7",
                    topic = "Giá trị tuyệt đối",
                    question = "[Toán 7 - Dạng 6] Tìm nghiệm x lớn hơn của |${a}x $bText\vert{} =$rhs",
                    answer = largerRoot,
                    textAnswer = null,
                    displayAnswer = disp,
                    signature = "M6_${a}_${b}_${rhs}"
                )
            }
            6 -> {
                // Dạng 7: Tính giá trị đa thức bậc 2 tại x (có thể âm)
                val x = Random.nextInt(-4, 6).let { if (it == 0) -2 else it }
                val a = Random.nextInt(1, 5)
                val b = Random.nextInt(-6, 7)
                val c = Random.nextInt(-10, 12)
                val valP = (a * x * x + b * x + c).toDouble()
                val bStr = if (b >= 0) "+ ${b}x" else "- ${abs(b)}x"
                val cStr = if (c >= 0) "+ $c" else "- ${abs(c)}"
                MathProblem(
                    grade = 7,
                    subject = "Toán 7",
                    topic = "Giá trị đa thức",
                    question = "[Toán 7 - Dạng 7] Cho P(x) = ${a}x² $bStr $cStr. Tính P($x)",
                    answer = valP,
                    textAnswer = null,
                    displayAnswer = valP.toInt().toString(),
                    signature = "M7_${a}_${b}_${c}_${x}"
                )
            }
            7 -> {
                // Dạng 8: Dãy tỉ số bằng nhau x/a = y/b và x + y = S -> tìm x
                val a = Random.nextInt(2, 6)
                val b = Random.nextInt(2, 6).let { if (it == a) it + 1 else it }
                val k = Random.nextInt(2, 7)
                val xVal = a * k
                val yVal = b * k
                val sumXY = xVal + yVal
                MathProblem(
                    grade = 7,
                    subject = "Toán 7",
                    topic = "Dãy tỉ số bằng nhau",
                    question = "[Toán 7 - Dạng 8] Biết x/$a = y/$b và x + y = $sumXY. Tìm x",
                    answer = xVal.toDouble(),
                    textAnswer = null,
                    displayAnswer = xVal.toString(),
                    signature = "M8_${a}_${b}_${k}"
                )
            }
            8 -> {
                // Dạng 9 (Nâng cao): Tìm số nguyên x lớn nhất để (x + m) / (x + n) là số nguyên
                // (x + n + (m - n)) / (x + n) = 1 + (m - n)/(x + n) -> x + n là ước của (m - n)
                val n = Random.nextInt(-4, 5)
                val remVal = Random.nextInt(3, 9)
                val m = n + remVal
                // Ước dương lớn nhất của remVal là remVal -> x + n = remVal => x = remVal - n
                val maxX = remVal - n
                val mStr = if (m >= 0) "+ $m" else "- ${abs(m)}"
                val nStr = if (n >= 0) "+ $n" else "- ${abs(n)}"
                MathProblem(
                    grade = 7,
                    subject = "Toán 7 NC",
                    topic = "Số nguyên chia hết",
                    question = "[Toán 7 Nâng cao - Dạng 9] Tìm số nguyên x lớn nhất để (x $mStr) chia hết cho (x $nStr)",
                    answer = maxX.toDouble(),
                    textAnswer = null,
                    displayAnswer = maxX.toString(),
                    signature = "M9_${m}_${n}"
                )
            }
            else -> {
                // Dạng 10 (Nâng cao): Tổng dãy phân số quy luật 1/(1*2) + 1/(2*3) + ... + 1/(k*(k+1)) = k/(k+1)
                // Để kết quả là số thập phân gọn, chọn k sao cho k / (k + 1) dễ nhớ (VD k=1 -> 0.5, k=3 -> 0.75, k=4 -> 0.8, k=9 -> 0.9)
                val kOptions = listOf(1, 3, 4, 9)
                val k = kOptions[Random.nextInt(kOptions.size)]
                val ans = k.toDouble() / (k + 1).toDouble()
                val ansStr = ans.toString()
                MathProblem(
                    grade = 7,
                    subject = "Toán 7 NC",
                    topic = "Dãy phân số quy luật",
                    question = "[Toán 7 Nâng cao - Dạng 10] Tính S = 1/(1×2) + 1/(2×3) + ... + 1/($k×${k + 1}) (nhập số thập phân)",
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
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Present Simple",
                question = "[Anh 7] Complete: My brother usually ___ (play) football after school. (Nhập 1 từ)",
                answer = null,
                textAnswer = "plays",
                displayAnswer = "plays",
                signature = "E1_plays"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Past Simple",
                question = "[Anh 7] Complete: We ___ (visit) our grandparents in the countryside last Sunday. (Nhập 1 từ)",
                answer = null,
                textAnswer = "visited",
                displayAnswer = "visited",
                signature = "E2_visited"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Comparative",
                question = "[Anh 7] Complete: This math exercise is ___ (easy) than the previous one. (Nhập 1 từ)",
                answer = null,
                textAnswer = "easier",
                displayAnswer = "easier",
                signature = "E3_easier"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Modal Verb",
                question = "[Anh 7] Complete: Students ___ wear their uniform on Mondays. (should / must / can)",
                answer = null,
                textAnswer = "must",
                displayAnswer = "must",
                signature = "E4_must"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Preposition",
                question = "[Anh 7] Complete: The English class starts ___ 7:30 a.m. (in / on / at)",
                answer = null,
                textAnswer = "at",
                displayAnswer = "at",
                signature = "E5_at"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Past Simple Irregular",
                question = "[Anh 7] Past tense of 'go': Yesterday she ___ to the library. (Nhập 1 từ)",
                answer = null,
                textAnswer = "went",
                displayAnswer = "went",
                signature = "E6_went"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Future Simple",
                question = "[Anh 7] Complete: I think it ___ (rain) this afternoon. (will rain -> nhập 2 từ)",
                answer = null,
                textAnswer = "will rain",
                displayAnswer = "will rain",
                signature = "E7_will_rain"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Present Continuous",
                question = "[Anh 7] Complete: Listen! The birds ___ (sing) in the garden. (are singing -> nhập 2 từ)",
                answer = null,
                textAnswer = "are singing",
                displayAnswer = "are singing",
                signature = "E8_are_singing"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Comparative / Adjective",
                question = "[Anh 7] Complete: A car is ___ (expensive) than a motorbike. (more expensive -> nhập 2 từ)",
                answer = null,
                textAnswer = "more expensive",
                displayAnswer = "more expensive",
                signature = "E9_more_expensive"
            ),
            MathProblem(
                grade = 7,
                subject = "Anh 7",
                topic = "Preposition of Time",
                question = "[Anh 7] Complete: Our school trip is ___ Friday morning. (in / on / at)",
                answer = null,
                textAnswer = "on",
                displayAnswer = "on",
                signature = "E10_on"
            )
        )

        val idx = ((slotIndex + usedCountInSession) % pool.size + pool.size) % pool.size
        return pool[idx]
    }

    fun checkAnswer(problem: MathProblem, rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return false

        val expectedText = problem.textAnswer
        if (expectedText != null) {
            val normInput = trimmed.lowercase().replace(Regex("\\s+"), " ")
            val normExpected = expectedText.lowercase().replace(Regex("\\s+"), " ")
            return normInput == normExpected
        }

        val expectedNum = problem.answer ?: return false
        val cleaned = trimmed.replace(",", ".")
        val parsed = cleaned.toDoubleOrNull() ?: return false
        return abs(parsed - expectedNum) < 1e-3
    }
}