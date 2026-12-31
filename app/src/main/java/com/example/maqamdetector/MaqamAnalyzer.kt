package com.example.maqamdetector

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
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
    private lateinit var tvMatchPercent: TextView
    private lateinit var matchBar: ProgressBar
    private lateinit var tvTonic: TextView
    private lateinit var tvSong: TextView
    private lateinit var tvCapturedNotes: TextView
    private lateinit var tvDebug: TextView
    private lateinit var tvNoiseLabel: TextView
    private lateinit var sbNoise: SeekBar
    private lateinit var tvHistory: TextView

    private lateinit var analyzer: MaqamAnalyzer
    private var dispatcher: AudioDispatcher? = null

    private val history = mutableListOf<String>()
    private val captured = mutableListOf<MaqamAnalyzer.Quantized>()
    private val lock = Any()

    private var noiseLevel = 2
    private var lastMaqamLogged = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMaqam = findViewById(R.id.tvMaqam)
        tvMatchPercent = findViewById(R.id.tvMatchPercent)
        matchBar = findViewById(R.id.matchBar)
        tvTonic = findViewById(R.id.tvTonic)
        tvSong = findViewById(R.id.tvSong)
        tvCapturedNotes = findViewById(R.id.tvCapturedNotes)
        tvDebug = findViewById(R.id.tvDebug)
        tvNoiseLabel = findViewById(R.id.tvNoiseLabel)
        sbNoise = findViewById(R.id.sbNoise)
        tvHistory = findViewById(R.id.tvHistory)

        analyzer = MaqamAnalyzer()

        sbNoise.max = 10
        sbNoise.progress = noiseLevel
        tvNoiseLabel.text = "إزالة التشويش: $noiseLevel"
        sbNoise.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                noiseLevel = progress
                tvNoiseLabel.text = "إزالة التشويش: $noiseLevel"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            synchronized(lock) { captured.clear() }
            tvCapturedNotes.text = "النغمات الملتقطة: —"
            tvMaqam.text = "المقام: —"
            tvMatchPercent.text = "0%"
            matchBar.progress = 0
            tvTonic.text = "الطبقة (Tonic): —"
            tvSong.text = ""
        }

        findViewById<Button>(R.id.btnInfo).setOnClickListener {
            val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_info, null)
            val photo = dialogView.findViewById<ImageView>(R.id.ivDesignerPhoto)
            photo.setImageResource(R.drawable.designer_photo)
            AlertDialog.Builder(this)
                .setTitle("معلومات البرنامج")
                .setView(dialogView)
                .setPositiveButton("إغلاق", null)
                .show()
        }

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

        val handler = PitchDetectionHandler { result: PitchDetectionResult, event: AudioEvent ->
            val pitch = result.pitch
            val prob = result.probability

            // استخدام الخصائص الصحيحة من مكتبة TarsosDSP
            val rms = event.rms.toFloat() // أو event.getRMS()

            val minRms = if (noiseLevel == 0) 0.0015f else 0.003f + noiseLevel * 0.0035f
            val minProb = if (noiseLevel == 0) 0.35f else 0.40f + noiseLevel * 0.045f

            if (pitch in 65f..1300f && rms >= minRms && prob >= minProb) {
                val q = analyzer.quantize(pitch)

                val debug = String.format(
                    Locale.US,
                    "Hz: %.1f | Cents: %.0f | %s | دقة: %d%% | RMS: %.3f",
                    pitch, q.cents, q.name, q.accuracy, rms
                )
                runOnUiThread { tvDebug.text = debug }

                var changed = false
                synchronized(lock) {
                    if (captured.isEmpty() || captured.last().pc != q.pc) {
                        captured.add(q)
                        if (captured.size > 10) captured.removeAt(0)
                        changed = true
                    }
                }

                if (changed) {
                    val pcs = synchronized(lock) { captured.map { it.pc } }
                    val res = analyzer.analyzeDistinct(pcs)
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
        tvMatchPercent.text = "${res.matchPercent}%"
        matchBar.progress = res.matchPercent

        val color = when {
            res.matchPercent < 50 -> Color.rgb(239, 83, 80)
            res.matchPercent < 75 -> Color.rgb(255, 193, 7)
            else -> Color.rgb(76, 175, 80)
        }
        matchBar.progressTintList = ColorStateList.valueOf(color)

        tvTonic.text = "الطبقة (Tonic): ${res.tonic}"
        tvSong.text = if (res.song.isNotEmpty()) "🎵 مثال: ${res.song}" else ""

        val notesList = synchronized(lock) { captured.toList() }
        val notesText = notesList.joinToString("  |  ") { "${it.name} ${it.accuracy}%" }
        tvCapturedNotes.text = "النغمات الملتقطة: ${notesText.ifEmpty { "—" }}"

        if (res.maqam != lastMaqamLogged && res.matchPercent >= 45 && !res.maqam.startsWith("جمع")) {
            lastMaqamLogged = res.maqam
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            history.add(0, "$time — ${res.maqam} (${res.tonic}) [${res.matchPercent}%]")
            if (history.size > 25) history.removeAt(history.size - 1)
            tvHistory.text = history.joinToString("\n")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        dispatcher?.stop()
    }
}
