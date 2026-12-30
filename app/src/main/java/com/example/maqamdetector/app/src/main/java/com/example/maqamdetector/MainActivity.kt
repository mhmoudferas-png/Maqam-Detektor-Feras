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
    private lateinit var analyzer: MaqamAnalyzer
    private var dispatcher: AudioDispatcher? = null

    private val history = mutableListOf<String>()
    private val noteBuffer = mutableListOf<Int>()
    private var lastMaqam = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMaqam = findViewById(R.id.tvMaqam)
        tvTonic = findViewById(R.id.tvTonic)
        tvHistory = findViewById(R.id.tvHistory)
        analyzer = MaqamAnalyzer()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        } else {
            startListening()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startListening()
        }
    }

    private fun startListening() {
        dispatcher = AudioDispatcherFactory.fromDefaultMicrophone(22050, 1024, 0)

        val handler = PitchDetectionHandler { result: PitchDetectionResult, _: AudioEvent ->
            val pitch = result.pitch
            if (pitch > 60f && pitch < 800f) {
                val noteIndex = analyzer.freqToNoteIndex(pitch)
                synchronized(noteBuffer) {
                    noteBuffer.add(noteIndex)
                    if (noteBuffer.size > 8) noteBuffer.removeAt(0)
                    if (noteBuffer.size == 8) {
                        val res = analyzer.analyze(noteBuffer.toIntArray())
                        runOnUiThread { updateUi(res) }
                    }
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
        tvTonic.text = "الطبقة (Tonic): ${res.tonic}"

        if (res.maqam != lastMaqam) {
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
