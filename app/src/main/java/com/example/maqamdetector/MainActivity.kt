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
import kotlin.math.roundToInt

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
    private lateinit var tvSpeedLabel: TextView
    private lateinit var sbSpeed: SeekBar
    private lateinit var tvHistory: TextView

    private lateinit var analyzer: MaqamAnalyzer
    private var dispatcher: AudioDispatcher? = null

    private val history = mutableListOf<String>()
    private val captured = mutableListOf<MaqamAnalyzer.Quantized>()
    private val lock = Any()

    private var noiseLevel = 2
    private var speedLevel = 6 // 0 = بطيء ودقيق جداً، 10 = سريع جداً

    private var rawPc = -1
    private var rawFrames = 0
    private var rawAccSum = 0

    private var lockedMaqam = ""
    private var lockedTonic = "—"
    private var lockedSong = ""
    private var lockedPercent = 0
    private var pendingMaqam = ""
    private var pendingCount = 0

    // دوال قراءة معايير السرعة
    private fun getStableFrames(): Int = (6 - speedLevel * 0.5).roundToInt().coerceIn(1, 6)

    private fun getMinNotes(): Int = when {
        speedLevel <= 2 -> 5
        speedLevel <= 4 -> 4
        speedLevel <= 7 -> 3
        else -> 2
    }

    private fun getConfirmCount(): Int = when {
        speedLevel <= 3 -> 3
        speedLevel <= 6 -> 2
        else -> 1
    }

    private fun getMinAvgAccuracy(): Int = (70 - speedLevel * 3).coerceIn(35, 75)

    private fun getWindowSize(): Int = when {
        speedLevel <= 3 -> 12
        speedLevel <= 7 -> 10
        else -> 8
    }

    private fun resetPendingState() {
        synchronized(lock) {
            rawPc = -1
            rawFrames = 0
            rawAccSum = 0
            pendingMaqam = ""
            pendingCount = 0
        }
    }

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
        tvSpeedLabel = findViewById(R.id.tvSpeedLabel)
        sbSpeed = findViewById(R.id.sbSpeed)
        tvHistory = findViewById(R.id.tvHistory)

        analyzer = MaqamAnalyzer()

        // منزلق إزالة التشويش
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

        // منزلق سرعة التعرف
        sbSpeed.max = 10
        sbSpeed.progress = speedLevel
        tvSpeedLabel.text = "سرعة التعرف: $speedLevel"
        sbSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                speedLevel = progress
                tvSpeedLabel.text = "سرعة التعرف: $speedLevel"
                resetPendingState()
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

            val minRms = if (noiseLevel == 0) 0.0010f else 0.0025f + noiseLevel * 0.0035f
            val baseProb = 0.40f - speedLevel * 0.015f
            val minProb = (baseProb + noiseLevel * 0.045f).coerceIn(0.20f, 0.90f)

            if (pitch in 65f..1300f && rms >= minRms && prob >= minProb) {
                val q = analyzer.quantize(pitch)

                val debug = String.format(
                    Locale.US,
                    "Hz: %.1f | Cents: %.0f | %s | دقة: %d%% | RMS: %.3f",
                    pitch, q.cents, q.name, q.accuracy, rms
                )
                runOnUiThread { tvDebug.text = debug }

                var committedNote: MaqamAnalyzer.Quantized? = null
                val stableFrames = getStableFrames()
                val minAvgAcc = getMinAvgAccuracy()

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

                    if (rawFrames >= stableFrames && avgAcc >= minAvgAcc) {
                        val committed = q.copy(accuracy = avgAcc)
                        if (captured.isEmpty() || captured.last().pc != committed.pc) {
                            captured.add(committed)
                            if (captured.size > 14) captured.removeAt(0)
                            committedNote = committed
                        }
                        rawFrames = 0
                        rawAccSum = 0
                    }
                }

                if (committedNote != null) {
                    val snapshot = synchronized(lock) { captured.toList() }
                    val minNotes = getMinNotes()
                    val windowSize = getWindowSize()
                    val res = analyzer.analyzeSequence(snapshot, minNotes, windowSize)
                    runOnUiThread { handleEvaluation(res, snapshot, minNotes) }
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

    private fun handleEvaluation(
        res: MaqamAnalyzer.Result,
        snapshot: List<MaqamAnalyzer.Quantized>,
        minNotes: Int
    ) {
        val notesText = snapshot.joinToString("  |  ") { "${it.name} ${it.accuracy}%" }
        tvCapturedNotes.text = "النغمات الملتقطة: ${notesText.ifEmpty { "—" }}"

        if (!res.isCandidate) {
            if (lockedMaqam.isEmpty()) {
                tvMaqam.text = "المقام: جمع الأبعاد... (${snapshot.size}/$minNotes)"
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
        val required = getConfirmCount()

        synchronized(lock) {
            if (candidate == lockedMaqam) {
                lockedPercent = res.matchPercent
                pendingMaqam = ""
                pendingCount = 0
            } else {
                if (candidate == pendingMaqam) {
                    pendingCount++
                } else {
                    pendingMaqam = candidate
                    pendingCount = 1
                }

                if (pendingCount >= required && res.matchPercent >= 40) {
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

        if (lockedMaqam.isNotEmpty()) {
            tvMaqam.text = "المقام: $lockedMaqam"
            tvMatchPercent.text = "$lockedPercent%"
            matchBar.progress = lockedPercent
            setBarColor(lockedPercent)
            tvTonic.text = "الطبقة (Tonic): $lockedTonic"
            tvSong.text = if (lockedSong.isNotEmpty()) "🎵 مثال: $lockedSong" else ""
        }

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
