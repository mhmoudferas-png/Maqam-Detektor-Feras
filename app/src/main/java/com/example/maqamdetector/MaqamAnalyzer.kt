package com.example.maqamdetector

import kotlin.math.abs

class MaqamAnalyzer {

    private val musicalFreqs = floatArrayOf(
        65.41f, 66.94f, 69.30f, 71.73f, 73.42f, 75.04f, 77.78f, 79.63f, 82.41f, 84.35f, 87.31f, 89.37f,
        130.81f, 133.88f, 138.59f, 143.46f, 146.83f, 150.08f, 155.56f, 159.26f, 164.81f, 168.70f, 174.61f, 178.74f,
        261.63f, 267.76f, 277.18f, 286.92f, 293.66f, 300.16f, 311.13f, 318.52f, 329.63f, 337.40f, 349.23f, 357.48f,
        523.25f, 535.52f, 554.37f, 573.84f, 587.33f, 600.32f, 622.25f, 637.04f, 659.25f, 674.80f, 698.46f, 714.96f
    )

    data class Family(val name: String, val intervals: IntArray, val tonic: Pair<Int, Int>, val priority: Int)
    data class SubMaqam(val family: String, val name: String, val intervals: IntArray, val tonic: Pair<Int, Int>, val priority: Int)
    data class Result(val maqam: String, val tonic: String, val score: Int)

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

    fun freqToNoteIndex(freq: Float): Int {
        var best = 0
        var bestDiff = Float.MAX_VALUE
        for (i in musicalFreqs.indices) {
            val diff = abs(freq - musicalFreqs[i])
            if (diff < bestDiff) { bestDiff = diff; best = i }
        }
        return best
    }

    fun analyze(noteIndices: IntArray): Result {
        val base = noteIndices[0]
        val intervals = IntArray(noteIndices.size) { i -> noteIndices[i] - base }

        var bestScore = Int.MAX_VALUE
        var bestName = "غير معروف"
        var bestTonic = "—"

        families.forEach { f ->
            val score = scoreMatch(intervals, f.intervals)
            if (score < bestScore) {
                bestScore = score
                bestName = f.name
                bestTonic = tonicName(f.tonic)
            }
        }

        subMaqams.forEach { s ->
            val score = scoreMatch(intervals, s.intervals)
            if (score < bestScore) {
                bestScore = score
                bestName = "${s.family} - ${s.name}"
                bestTonic = tonicName(s.tonic)
            }
        }

        return Result(bestName, bestTonic, bestScore)
    }

    private fun scoreMatch(a: IntArray, b: IntArray): Int {
        var sum = 0
        val n = minOf(a.size, b.size)
        for (i in 0 until n) sum += abs(a[i] - b[i])
        return sum
    }

    private fun tonicName(tonic: Pair<Int, Int>): String {
        return "درجة ${tonic.first} (نصف تون ${tonic.second})"
    }
}
