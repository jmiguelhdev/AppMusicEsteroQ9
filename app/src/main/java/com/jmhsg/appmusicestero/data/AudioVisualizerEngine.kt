package com.jmhsg.appmusicestero.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.jmhsg.appmusicestero.model.AudioVisualizerData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

/**
 * Captures real-time audio waveform & FFT spectrum from the system output mix (session 0)
 * using Android's [Visualizer] API so the offline waveform card moves to the beat of playing music.
 *
 * Automatically detects silent frames (e.g., when head-unit hardware routes A2DP outside AudioFlinger)
 * so the UI can fall back to procedural rhythm animation without freezing.
 */
class AudioVisualizerEngine(
    private val context: Context,
    private val onLog: (String) -> Unit = {}
) {
    private val _data = MutableStateFlow(AudioVisualizerData())
    val data: StateFlow<AudioVisualizerData> = _data.asStateFlow()

    private val lock = Any()
    private var visualizer: Visualizer? = null
    private var isRunning = false

    private val smoothedBands = FloatArray(BAND_COUNT)
    private val smoothedWaveform = FloatArray(WAVEFORM_POINTS)
    private var smoothedBass = 0f
    private var smoothedMid = 0f
    private var smoothedTreble = 0f
    private var rollingBass = 0f
    private var beatPulse = 0f
    private var lastSignalElapsedMs = 0L

    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun setActive(active: Boolean) {
        synchronized(lock) {
            if (active && !isRunning) {
                startLocked()
            } else if (!active && isRunning) {
                stopLocked()
            }
        }
    }

    private fun startLocked() {
        if (!hasPermission()) return
        try {
            val v = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = 1024.coerceIn(range[0], range[1])
            v.captureSize = captureSize
            try {
                v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
            } catch (_: Throwable) {
            }

            val rateMHz = Visualizer.getMaxCaptureRate().coerceIn(10_000, 20_000)
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (waveform != null && waveform.isNotEmpty()) {
                            processWaveform(waveform)
                        }
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (fft != null && fft.size >= 4) {
                            processFft(fft)
                        }
                    }
                },
                rateMHz,
                true,
                true
            )
            v.enabled = true
            visualizer = v
            isRunning = true
            onLog("Visualizador de ritmo activo (${captureSize} muestras)")
        } catch (t: Throwable) {
            stopLocked()
            onLog("Visualizador no disponible: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun stopLocked() {
        val v = visualizer
        visualizer = null
        isRunning = false
        if (v != null) {
            try {
                v.enabled = false
            } catch (_: Throwable) {
            }
            try {
                v.setDataCaptureListener(null, 0, false, false)
            } catch (_: Throwable) {
            }
            try {
                v.release()
            } catch (_: Throwable) {
            }
        }
        resetState()
    }

    private fun resetState() {
        smoothedBands.fill(0f)
        smoothedWaveform.fill(0f)
        smoothedBass = 0f
        smoothedMid = 0f
        smoothedTreble = 0f
        rollingBass = 0f
        beatPulse = 0f
        lastSignalElapsedMs = 0L
        _data.value = AudioVisualizerData()
    }

    private fun processWaveform(raw: ByteArray) {
        synchronized(lock) {
            if (!isRunning) return
            val downsampled = downsampleWaveform(raw, WAVEFORM_POINTS)
            var peak = 0f
            for (i in downsampled.indices) {
                val sample = downsampled[i]
                smoothedWaveform[i] = smoothedWaveform[i] * 0.35f + sample * 0.65f
                val absVal = abs(sample)
                if (absVal > peak) peak = absVal
            }
            val now = SystemClock.elapsedRealtime()
            if (peak > SILENCE_WAVE_THRESHOLD) {
                lastSignalElapsedMs = now
            }
            val isLive = lastSignalElapsedMs > 0L && (now - lastSignalElapsedMs) < SIGNAL_HOLD_MS
            _data.value = _data.value.copy(
                waveform = smoothedWaveform.toList(),
                isLiveSignal = isLive
            )
        }
    }

    private fun processFft(fft: ByteArray) {
        synchronized(lock) {
            if (!isRunning) return
            val rawBands = extractFftBands(fft, BAND_COUNT)
            var maxBand = 0f
            for (i in 0 until BAND_COUNT) {
                val target = rawBands[i]
                if (target > maxBand) maxBand = target
                val factor = if (target > smoothedBands[i]) 0.72f else 0.28f
                smoothedBands[i] = smoothedBands[i] + (target - smoothedBands[i]) * factor
            }

            val bass = (smoothedBands[0] + smoothedBands[1] + smoothedBands[2] + smoothedBands[3]) / 4f
            val mid = (smoothedBands[4] + smoothedBands[5] + smoothedBands[6] +
                smoothedBands[7] + smoothedBands[8] + smoothedBands[9]) / 6f
            val treble = (smoothedBands[10] + smoothedBands[11] + smoothedBands[12] +
                smoothedBands[13] + smoothedBands[14]) / 5f

            smoothedBass = smoothedBass * 0.45f + bass * 0.55f
            smoothedMid = smoothedMid * 0.50f + mid * 0.50f
            smoothedTreble = smoothedTreble * 0.55f + treble * 0.45f

            // Beat / kick detection via dynamic bass average
            rollingBass = rollingBass * 0.88f + bass * 0.12f
            beatPulse = if (bass > 0.16f && bass > rollingBass * 1.22f) {
                ((bass - rollingBass) * 2.6f).coerceIn(0.45f, 1f)
            } else {
                (beatPulse * 0.76f).let { if (it < 0.02f) 0f else it }
            }

            val now = SystemClock.elapsedRealtime()
            if (maxBand > SILENCE_FFT_THRESHOLD) {
                lastSignalElapsedMs = now
            }
            val isLive = lastSignalElapsedMs > 0L && (now - lastSignalElapsedMs) < SIGNAL_HOLD_MS

            _data.value = _data.value.copy(
                bands = smoothedBands.toList(),
                bassEnergy = smoothedBass,
                midEnergy = smoothedMid,
                trebleEnergy = smoothedTreble,
                beatPulse = beatPulse,
                isLiveSignal = isLive
            )
        }
    }

    companion object {
        const val BAND_COUNT = 15
        const val WAVEFORM_POINTS = 48
        private const val SILENCE_WAVE_THRESHOLD = 0.015f
        private const val SILENCE_FFT_THRESHOLD = 0.025f
        private const val SIGNAL_HOLD_MS = 1500L

        /**
         * Converts unsigned 8-bit PCM samples (centered at 128) into signed [-1f, 1f] points.
         */
        internal fun downsampleWaveform(raw: ByteArray, targetPoints: Int = WAVEFORM_POINTS): List<Float> {
            if (raw.isEmpty() || targetPoints <= 0) return emptyList()
            val result = ArrayList<Float>(targetPoints)
            val step = raw.size.toFloat() / targetPoints.toFloat()
            for (i in 0 until targetPoints) {
                val start = (i * step).toInt().coerceIn(0, raw.size - 1)
                val end = ((i + 1) * step).toInt().coerceIn(start + 1, raw.size)
                var sum = 0f
                for (idx in start until end) {
                    val unsigned = raw[idx].toInt() and 0xFF
                    sum += (unsigned - 128) / 128f
                }
                result.add((sum / (end - start)).coerceIn(-1f, 1f))
            }
            return result
        }

        /**
         * Groups Android [Visualizer] FFT bytes into [bandCount] logarithmically-spaced bands in [0f, 1f].
         */
        internal fun extractFftBands(fft: ByteArray, bandCount: Int = BAND_COUNT): FloatArray {
            val out = FloatArray(bandCount)
            val binCount = fft.size / 2
            if (binCount <= 2) return out

            val minBin = 1.0
            val maxBin = (binCount * 0.75).coerceAtLeast(bandCount + 1.0)
            for (b in 0 until bandCount) {
                val low = floor(minBin * (maxBin / minBin).pow(b.toDouble() / bandCount))
                    .toInt().coerceIn(1, binCount - 1)
                val high = ceil(minBin * (maxBin / minBin).pow((b + 1).toDouble() / bandCount))
                    .toInt().coerceIn(low, binCount - 1)
                var sum = 0f
                var count = 0
                for (k in low..high) {
                    val re = fft[2 * k].toFloat()
                    val im = fft[2 * k + 1].toFloat()
                    sum += hypot(re, im)
                    count++
                }
                val avg = if (count > 0) sum / count else 0f
                out[b] = (ln(1f + avg * 0.35f) / ln(1f + 38f)).coerceIn(0f, 1f)
            }
            return out
        }
    }
}
