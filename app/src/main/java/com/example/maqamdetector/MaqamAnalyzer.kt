package com.example.maqamdetector

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

class MaqamAnalyzer {

    data class Family(val name: String, val intervals: IntArray, val tonic: Pair<Int, Int>, val priority: Int)
    data class SubMaqam(val family: String, val name: String, val intervals: IntArray, val tonic: Pair<Int, Int>, val priority: Int)
    data class Result(val maqam: String, val tonic: String, val score: Int, val song: String)

    private val pcNames = arrayOf(
        "C","C+","C#","C#+","D","D+","D#","D#+",
        "E","E+","F","F+","F#","F#+","G","G+",
        "G#","G#+","A","A+","A#","A#+","B","B+"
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

    /** يحول التردد Hz إلى مؤشر ربع نغمة (24 خطوة/أوكتاف) انطلاقاً من C2=65.41 */
    fun freqToNoteIndex(freq: Float): Int {
        val steps = 24.0 * log2(freq / 65.41)
        return steps.roundToInt().coerceAtLeast(0)
    }

    fun notePc(index: Int): Int = ((index % 24) + 24) % 24

    fun pcName(index: Int): String = pcNames[notePc(index)]

    private data class Match(val score: Int, val tonicPc: Int)

    fun analyzeSequence(seq: List<Int>): Result {
        val pcs = ArrayList<Int>()
        for (raw in seq) {
            val pc = notePc(raw)
            if (pcs.isEmpty() || pcs.last() != pc) pcs.add(pc)
        }
        if (pcs.size < 3) {
            return Result("جمع نغمات...", "—", 999, "")
        }
        val recent = if (pcs.size > 10) pcs.takeLast(10) else pcs

        var bestScore = Int.MAX_VALUE
        var bestName = "غير معروف"
        var bestTonic = "—"
        var bestFamily = ""

        fun consider(name: String, family: String, intervals: IntArray) {
            val m = matchScale(recent, intervals)
            if (m.score < bestScore) {
                bestScore = m.score
                bestName = name
                bestFamily = family
                bestTonic = pcNames[m.tonicPc]
            }
        }

        families.forEach { consider(it.name, it.name, it.intervals) }
        subMaqams.forEach { consider("${it.family} - ${it.name}", it.family, it.intervals) }

        if (bestScore > 7 * recent.size) {
            return Result("غير معروف", "—", bestScore, "")
        }

        return Result(bestName, bestTonic, bestScore, songs[bestFamily] ?: "")
    }

    private fun matchScale(pcs: List<Int>, intervals: IntArray): Match {
        val scale = intervals.map { notePc(it) }
        val degrees = scale.take(7)

        var bestScore = Int.MAX_VALUE
        var bestTonic = pcs[0]

        val directions = listOf(pcs, pcs.reversed())
        for ((dirIndex, seq) in directions.withIndex()) {
            val rel = seq.map { ((it - seq[0]) % 24 + 24) % 24 }
            for (shift in 0 until 7) {
                var sum = 0
                for (i in rel.indices) {
                    val deg = (shift + i) % 7
                    val exp = ((degrees[deg] - degrees[shift]) % 24 + 24) % 24
                    var d = abs(rel[i] - exp)
                    d = minOf(d, 24 - d)
                    sum += d
                }
                if (dirIndex == 1) sum += 1 // أفضلية طفيفة للاتجاه الصاعد
                if (sum < bestScore) {
                    bestScore = sum
                    bestTonic = ((seq[0] - degrees[shift]) % 24 + 24) % 24
                }
            }
        }
        return Match(bestScore, bestTonic)
    }
}
