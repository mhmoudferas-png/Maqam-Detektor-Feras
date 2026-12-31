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

    // حالة تثبيت النغمة (Debounce)
    private var rawPc = -1
    private var rawFrames = 0
    private var rawAccSum = 0
    private val STABLE_FRAMES = 4 // ~185ms

    // حالة تثبيت المقام المعروض (Hysteresis)
    private var lockedMaqam = ""
    private var lockedTonic = "—"
    private var lockedSong = ""
    private var lockedPercent = 0
    private var pendingMaqam = ""
    private var pendingCount = 0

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
            resetAnalysis()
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

    private fun resetAnalysis() {
        synchronized(lock) {
            captured.clear()
            rawPc = -1
            rawFrames = 0
            rawAccSum = 0
            lockedMaqam = ""
            lockedTonic = "—"
            lockedSong = ""
            lockedPercent = 0
            pendingMaqam = ""
            pendingCount = 0
        }
        tvCapturedNotes.text = "النغمات الملتقطة: —"
        tvMaqam.text = "المقام: جمع الأبعاد..."
        tvMatchPercent.text = "0%"
        matchBar.progress = 0
        tvTonic.text = "الطبقة (Tonic): —"
        tvSong.text = ""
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
            val rms = event.rms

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

                var committedNote: MaqamAnalyzer.Quantized? = null

                synchronized(lock) {
                    if (q.pc == rawPc) {
                        rawFrames++
                        rawAccSum += q.accuracy
                    } else {
                        rawPc = q.pc
                        rawFrames = 1
                        rawAccSum = q.accuracy
                    }

                    val avgAcc = if (rawFrames > 0) rawAccSum / rawFrames else 0

                    // نعتمد النغمة فقط إذا استقرت 4 إطارات وبدقة متوسطة مناسبة
                    if (rawFrames >= STABLE_FRAMES && avgAcc >= 55) {
                        val committed = q.copy(accuracy = avgAcc)
                        if (captured.isEmpty() || captured.last().pc != committed.pc) {
                            captured.add(committed)
                            if (captured.size > 12) captured.removeAt(0)
                            committedNote = committed
                        }
                        rawFrames = 0
                        rawAccSum = 0
                    }
                }

                if (committedNote != null) {
                    val snapshot = synchronized(lock) { captured.toList() }
                    val res = analyzer.analyzeSequence(snapshot)
                    runOnUiThread { handleEvaluation(res, snapshot) }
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

    private fun handleEvaluation(res: MaqamAnalyzer.Result, snapshot: List<MaqamAnalyzer.Quantized>) {
        // عرض النغمات الملتقطة دائماً
        val notesText = snapshot.joinToString("  |  ") { "${it.name} ${it.accuracy}%" }
        tvCapturedNotes.text = "النغمات الملتقطة: ${notesText.ifEmpty { "—" }}"

        if (!res.isCandidate) {
            // لم تكتمل الأبعاد بعد: إن لم يكن هناك مقام مثبت، اعرض جمع الأبعاد
            if (lockedMaqam.isEmpty()) {
                tvMaqam.text = "المقام: جمع الأبعاد... (${snapshot.size}/4)"
                tvMatchPercent.text = "${res.matchPercent}%"
                matchBar.progress = res.matchPercent
                setBarColor(res.matchPercent)
            }
            pendingMaqam = ""
            pendingCount = 0
            return
        }

        val candidate = res.maqam
        var confirmedSwitch = false

        synchronized(lock) {
            if (candidate == lockedMaqam) {
                // نفس المقام المثبت: حدّث نسبة التطابق فقط
                lockedPercent = res.matchPercent
                pendingMaqam = ""
                pendingCount = 0
            } else {
                // مقام مختلف: نتحقق من تكرار التأكيد عبر النغمات الجديدة
                if (candidate == pendingMaqam) {
                    pendingCount++
                } else {
                    pendingMaqam = candidate
                    pendingCount = 1
                }

                val required = if (lockedMaqam.isEmpty()) 2 else 2
                if (pendingCount >= required && res.matchPercent >= 45) {
                    lockedMaqam = candidate
                    lockedTonic = res.tonic
                    lockedSong = res.song
                    lockedPercent = res.matchPercent
                    pendingMaqam = ""
                    pendingCount = 0
                    confirmedSwitch = true
                }
            }
        }

        // تحديث الشاشة بناءً على المقام المثبت
        if (lockedMaqam.isNotEmpty()) {
            tvMaqam.text = "المقام: $lockedMaqam"
            tvMatchPercent.text = "$lockedPercent%"
            matchBar.progress = lockedPercent
            setBarColor(lockedPercent)
            tvTonic.text = "الطبقة (Tonic): $lockedTonic"
            tvSong.text = if (lockedSong.isNotEmpty()) "🎵 مثال: $lockedSong" else ""
        }

        // السجل: يُضاف فقط عند تغيير مؤكد للمقام
        if (confirmedSwitch) {
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            history.add(0, "$time — $lockedMaqam ($lockedTonic) [$lockedPercent%]")
            if (history.size > 25) history.removeAt(history.size - 1)
            tvHistory.text = history.joinToString("\n")
        }
    }

    private fun setBarColor(percent: Int) {
        val color = when {
            percent < 50 -> Color.rgb(239, 83, 80)
            percent < 75 -> Color.rgb(255, 193, 7)
            else -> Color.rgb(76, 175, 80)
        }
        matchBar.progressTintList = ColorStateList.valueOf(color)
    }

    override fun onDestroy() {
        super.onDestroy()
        dispatcher?.stop()
    }
}
