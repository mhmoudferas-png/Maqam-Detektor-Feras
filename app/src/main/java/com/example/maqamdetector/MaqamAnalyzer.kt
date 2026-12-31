package com.example.maqamdetector

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

class MaqamAnalyzer {

    data class Family(val name: String, val intervals: IntArray, val tonic: Pair<Int, Int>, val priority: Int)
    data class SubMaqam(val family: String, val name: String, val intervals: IntArray, val tonic: Pair<Int, Int>, val priority: Int)

    data class Quantized(
        val pc: Int,
        val step: Int,
        val cents: Double,
        val accuracy: Int,
        val name: String
    )

    data class Result(
        val maqam: String,
        val tonic: String,
        val matchPercent: Int,
        val song: String,
        val isCandidate: Boolean
    )

    private val pcNames = arrayOf(
        "Do", "Do+½", "Do#", "Re-½", "Re", "Re+½", "Re#", "Mi-½",
        "Mi", "Mi+½", "Fa", "Fa+½", "Fa#", "Sol-½", "Sol", "Sol+½",
        "Sol#", "La-½", "La", "La+½", "La#", "Si-½", "Si", "Si+½"
    )

    private val songs = mapOf(
        "Rast" to "يا مسهرني — أم كلثوم / يا مال الشام — فيروز",
        "Bayat" to "أبعثلي جواب — صباح فخري / حب إيه — أم كلثوم",
        "Hijaz" to "الحلوة دي — سيد درويش / نور العين — عمرو دياب",
        "Sikah" to "علي طير وعلي — فيروز / أسابق الساعة — محمد عبده",
        "Ajam" to "شايف البحر — فيروز / زوروني كل سنة — سيد درويش",
        "Nahawand" to "ليلة وليلة — أم كلثوم / الناي — فيروز",
        "Kurd" to "أمل حياتي — أم كلثوم / توبة — عبد الحليم حافظ",
        "Saba" to "يا ليلة ما جاني الغالي — محمد رشدي / الأماكن — محمد عبده",
        "Nawa Athar" to "تقسيم نوى أثر — عود / موشح أندلسي"
    )

    private val families = listOf(
        Family("Rast", intArrayOf(0,4,7,10,14,18,21,24), 7 to 18, 12),
        Family("Bayat", intArrayOf(0,3,6,10,14,16,20,24), 3 to 16, 12),
        Family("Hijaz", intArrayOf(0,2,8,10,14,16,22,24), 2 to 14, 10),
        Family("Sikah", intArrayOf(0,3,7,10,14,16,20,24), 7 to 16, 10),
        Family("Ajam", intArrayOf(0,4,8,10,14,18,22,24), 8 to 10, 15),
        Family("Nahawand", intArrayOf(0,4,6,10,14,16,20,24), 6 to 10, 12),
        Family("Kurd", intArrayOf(0,3,6,10,14,17,20,24), 3 to 17, 10),
        Family("Saba", intArrayOf(0,2,5,10,14,18,22,24), 2 to 5, 10),
        Family("Nawa Athar", intArrayOf(0,4,7,12,14,17,22,24), 12 to 17, 6)
    )

    private val subMaqams = listOf(
        SubMaqam("Rast","Mahour", intArrayOf(0,4,8,10,14,18,22,24), 8 to 18, 7),
        SubMaqam("Rast","Nagriz", intArrayOf(0,4,7,10,14,16,21,24), 7 to 16, 5),
        SubMaqam("Rast","Nairuz", intArrayOf(0,4,7,11,14,18,22,24), 7 to 11, 4),
        SubMaqam("Rast","Arazbar", intArrayOf(0,4,7,10,14,17,21,24), 7 to 17, 3),
        SubMaqam("Bayat","Hoseni", intArrayOf(0,3,6,10,14,17,20,24), 3 to 17, 8),
        SubMaqam("Bayat","Oshak", intArrayOf(0,3,6,10,14,16,20,24), 3 to 16, 8),
        SubMaqam("Bayat","Asfahan", intArrayOf(0,3,6,10,14,17,20,24), 3 to 17, 6),
        SubMaqam("Hijaz","Hijazkar", intArrayOf(0,2,8,11,14,16,22,24), 2 to 11, 8),
        SubMaqam("Hijaz","Zanjaran", intArrayOf(0,2,8,10,14,16,22,24), 2 to 14, 5),
        SubMaqam("Hijaz","Shahnaz", intArrayOf(0,2,8,10,14,18,22,24), 2 to 14, 5),
        SubMaqam("Sikah","Huzam", intArrayOf(0,3,7,10,14,17,20,24), 7 to 17, 6),
        SubMaqam("Ajam","Jiharkah", intArrayOf(0,4,8,11,14,18,22,24), 8 to 11, 8),
        SubMaqam("Nahawand","Farahfaza", intArrayOf(0,4,6,10,14,16,20,24), 6 to 10, 6),
        SubMaqam("Kurd","Hisar", intArrayOf(0,3,6,10,14,17,20,24), 3 to 17, 4),
        SubMaqam("Saba","Isfahan", intArrayOf(0,2,6,10,14,16,22,24), 2 to 6, 5),
        SubMaqam("Nawa Athar","Athar Kurd", intArrayOf(0,3,7,12,14,17,22,24), 12 to 17, 4)
    )

    /** تحويل التردد إلى سنتات ثم تقريبه لأقرب ربع تون (50 سنت لكل خطوة) */
    fun quantize(freq: Float): Quantized {
        val cents = 1200.0 * log2((freq / 65.41).toDouble())
        val rawStep = cents / 50.0
        val step = rawStep.roundToInt().coerceAtLeast(0)
        val devCents = abs(rawStep - step) * 50.0
        val accuracy = ((25.0 - devCents) / 25.0 * 100.0).coerceIn(0.0, 100.0).roundToInt()
        val pc = step % 24
        return Quantized(pc, step, cents, accuracy, pcNames[pc])
    }

    private fun signedDiff(a: Int, b: Int): Int {
        var d = (b - a) % 24
        if (d > 12) d -= 24
        if (d < -12) d += 24
        return d
    }

    private fun cyclicDist(a: Int, b: Int): Int {
        var d = abs(a - b) % 24
        if (d > 12) d = 24 - d
        return d
    }

    /**
     * يقارن الأبعاد (بالربع تون/السنتات) بين النغمات الملتقطة المتميزة
     * وجداول المقامات. لا يعتبر النتيجة مقبولة قبل 4 نغمات مختلفة على الأقل.
     */
    fun analyzeSequence(notes: List<Quantized>): Result {
        // نأخذ النغمات المتميزة فقط (نتجاهل التكرار المتتالي)
        val distinct = mutableListOf<Quantized>()
        for (n in notes) {
            if (distinct.isEmpty() || distinct.last().pc != n.pc) {
                distinct.add(n)
            }
        }

        if (distinct.size < 4) {
            return Result("جمع الأبعاد...", "—", 0, "", false)
        }

        // نافذة آخر 10 نغمات متميزة
        val window = if (distinct.size > 10) distinct.takeLast(10) else distinct
        val steps = window.map { it.step }
        val pcs = window.map { it.pc }

        var bestPercent = -1
        var bestMaqam = "غير معروف"
        var bestFamily = ""
        var bestTonicPc = pcs[0]
        var bestIsSub = false

        fun evaluate(name: String, family: String, scale: IntArray, isSub: Boolean) {
            val (percent, tonicPc) = scoreSteps(steps, pcs, scale)
            val better = when {
                percent > bestPercent + 3 -> true
                percent > bestPercent && (!bestIsSub || isSub) -> true
                else -> false
            }
            if (better) {
                bestPercent = percent
                bestMaqam = name
                bestFamily = family
                bestTonicPc = tonicPc
                bestIsSub = isSub
            }
        }

        families.forEach { evaluate(it.name, it.name, it.intervals, false) }
        subMaqams.forEach { evaluate("${it.family} - ${it.name}", it.family, it.intervals, true) }

        val percentClamped = bestPercent.coerceIn(0, 100)
        val valid = percentClamped >= 45 && window.size >= 4
        val label = if (valid) bestMaqam else "غير معروف"
        val song = if (valid) (songs[bestFamily] ?: "") else ""

        return Result(label, pcNames[bestTonicPc], percentClamped, song, valid)
    }

    private fun scoreSteps(steps: List<Int>, pcs: List<Int>, scale: IntArray): Pair<Int, Int> {
        val degrees = scale.take(7)
        val n = steps.size

        var bestScore = -1.0
        var bestTonicPc = pcs[0]

        // تجربة كل درجة من درجات السلم كقرار (Tonic)
        for (d0 in 0..6) {
            val tonicStepOffset = degrees[d0]
            val tonicPc = ((pcs[0] - tonicStepOffset) % 24 + 24) % 24

            var sumErr = 0.0
            var prevDeg = d0
            var prevStep = steps[0]

            for (i in 0 until n) {
                // موقع النغمة نسبة إلى القرار بالربع تون
                val rel = ((steps[i] - steps[0] + tonicStepOffset) % 24 + 24) % 24
                var minErr = 99
                var nearestDeg = 0

                for (degIdx in 0..6) {
                    val e = cyclicDist(rel, degrees[degIdx])
                    if (e < minErr) {
                        minErr = e
                        nearestDeg = degIdx
                    }
                }
                sumErr += minErr

                if (i > 0) {
                    val actualMove = signedDiff(prevStep % 24, steps[i] % 24)
                    val expectedMove = signedDiff(degrees[prevDeg], degrees[nearestDeg])
                    sumErr += abs(actualMove - expectedMove) * 1.2
                }
                prevDeg = nearestDeg
                prevStep = steps[i]
            }

            val metrics = n + (n - 1) * 1.2
            val avgErr = sumErr / metrics
            var score = 100.0 - avgErr * 30.0
            if (d0 == 0) score += 3.0

            if (score > bestScore) {
                bestScore = score
                bestTonicPc = tonicPc
            }
        }

        // عقوبة بسيطة إذا كانت العينة قصيرة (4 نغمات) لتقليل التسرع
        if (n < 6) {
            bestScore -= (6 - n) * 3.0
        }

        return bestScore.coerceIn(0.0, 100.0).roundToInt() to bestTonicPc
    }
}
