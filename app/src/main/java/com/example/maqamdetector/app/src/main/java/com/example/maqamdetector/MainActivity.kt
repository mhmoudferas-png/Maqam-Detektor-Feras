package com.example.maqamdetector

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import be.tarsos.dsp.AudioDispatcher
import be.tarsos.dsp.AudioEvent
import be.tarsos.dsp.io.android.AudioDispatcherFactory
import be.tarsos.dsp.pitch.PitchDetectionHandler
import be.tarsos.dsp.pitch.PitchDetectionResult
import be.tarsos.dsp.pitch.PitchProcessor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvMaqam: TextView
    private lateinit var tvTonic: TextView
    private lateinit var tvHistory: TextView
    private lateinit var tvDebug: TextView

    private lateinit var analyzer: MaqamAnalyzer
    private var dispatcher: AudioDispatcher? = null

    private val history = mutableListOf<String>()
    private val melodyBuffer = mutableListOf<Int>()
    private val lock = Any()

    private var candidateNote = -1
    private var candidateStart = 0L
    private var lastStableNote = -1
    private var lastMaqam = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMaqam = findViewById(R.id.tvMaqam)
        tvTonic = findViewById(R.id.tvTonic)
        tvHistory = findViewById(R.id.tvHistory)
        tvDebug = findViewById(R.id.tvDebug)
        analyzer = MaqamAnalyzer()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        } else {
            startListening()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening()
        }
    }

    private fun startListening() {
        dispatcher = AudioDispatcherFactory.fromDefaultMicrophone(22050, 1024, 0)

        val handler = PitchDetectionHandler { result: PitchDetectionResult, _: AudioEvent ->
            val pitch = result.pitch
            if (pitch in 60f..1600f) {
                val idx = analyzer.freqToNoteIndex(pitch)
                val now = System.currentTimeMillis()
                var seqToAnalyze: List<Int>? = null

                synchronized(lock) {
                    if (idx != candidateNote) {
                        candidateNote = idx
                        candidateStart = now
                    } else if (now - candidateStart >= 180 && idx != lastStableNote) {
                        lastStableNote = idx
                        melodyBuffer.add(idx)
                        if (melodyBuffer.size > 12) melodyBuffer.removeAt(0)
                        if (melodyBuffer.size >= 4) {
                            seqToAnalyze = melodyBuffer.toList()
                        }
                    }
                }

                val debugText = String.format(
                    Locale.getDefault(),
                    "Hz: %.1f | idx: %d | pc: %s",
                    pitch, idx, analyzer.pcName(idx)
                )
                runOnUiThread { tvDebug.text = debugText }

                seqToAnalyze?.let { seq ->
                    val res = analyzer.analyzeSequence(seq)
                    runOnUiThread { updateUi(res) }
                }
            }
        }

        val processor = PitchProcessor(
            PitchProcessor.PitchEstimationAlgorithm.FFT_YIN,
            22050f, 1024, handler
        )
        dispatcher?.addAudioProcessor(processor)
        Thread(dispatcher).start()
    }

    private fun updateUi(res: MaqamAnalyzer.Result) {
        tvMaqam.text = "المقام: ${res.maqam}"
        val tonicLine = if (res.song.isNotEmpty())
            "الطبقة (Tonic): ${res.tonic}\n🎵 مثال: ${res.song}"
        else
            "الطبقة (Tonic): ${res.tonic}"
        tvTonic.text = tonicLine

        if (res.maqam != lastMaqam && res.maqam != "جمع نغمات...") {
            lastMaqam = res.maqam
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            history.add(0, "$time — ${res.maqam} (${res.tonic})")
            if (history.size > 20) history.removeAt(history.size - 1)
            tvHistory.text = history.joinToString("\n")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        dispatcher?.stop()
    }
}
