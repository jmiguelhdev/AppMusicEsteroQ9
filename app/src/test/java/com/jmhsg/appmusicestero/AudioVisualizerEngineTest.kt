package com.jmhsg.appmusicestero

import com.jmhsg.appmusicestero.data.AudioVisualizerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioVisualizerEngineTest {

    @Test
    fun downsampleWaveform_silenceCentersAtZero() {
        val silentPcm = ByteArray(1024) { 128.toByte() }
        val points = AudioVisualizerEngine.downsampleWaveform(silentPcm, targetPoints = 48)
        assertEquals(48, points.size)
        assertTrue(points.all { kotlin.math.abs(it) < 0.001f })
    }

    @Test
    fun downsampleWaveform_extremesNormalizeWithinMinusOneToOne() {
        val raw = ByteArray(96) { idx ->
            if (idx < 48) 255.toByte() else 0.toByte()
        }
        val points = AudioVisualizerEngine.downsampleWaveform(raw, targetPoints = 48)
        assertEquals(48, points.size)
        assertTrue(points.take(24).all { it > 0.9f })
        assertTrue(points.drop(24).all { it <= -0.99f })
    }

    @Test
    fun extractFftBands_silenceReturnsZeroBands() {
        val silentFft = ByteArray(1024) { 0 }
        val bands = AudioVisualizerEngine.extractFftBands(silentFft, bandCount = 15)
        assertEquals(15, bands.size)
        assertTrue(bands.all { it == 0f })
    }

    @Test
    fun extractFftBands_bassEnergyDominatesLowBands() {
        val fft = ByteArray(1024) { 0 }
        // Populate low-frequency bin k=2 (re=100, im=60)
        fft[4] = 100
        fft[5] = 60

        val bands = AudioVisualizerEngine.extractFftBands(fft, bandCount = 15)
        assertTrue("Expected low band energy > 0.3, was ${bands[1]}", bands[1] > 0.3f)
        assertEquals(0f, bands[14], 0.001f)
    }
}
