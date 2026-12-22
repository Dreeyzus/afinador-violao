package com.afinador.violao

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Optimized YIN pitch detector with zero per-frame heap allocations.
 * Tuned specifically for 6-string guitar range (58 Hz - 440 Hz).
 */
class YinPitchDetector(
    private val sampleRate: Int,
    private val bufferSize: Int = 4096
) {
    private val halfSize = bufferSize / 2
    private val yinBuffer = FloatArray(halfSize)
    private val minTau = maxOf(2, floor(sampleRate / 440.0).toInt())
    private val maxTau = minOf(halfSize - 2, ceil(sampleRate / 58.0).toInt())

    // 5-frame median filter (zero allocation)
    private val medianWindow = FloatArray(5)
    private val sortScratch = FloatArray(5)
    private var medianCount = 0
    private var medianHead = 0

    fun resetFilter() {
        medianCount = 0
        medianHead = 0
    }

    fun detect(samples: FloatArray): Float {
        // 1. RMS noise gate
        var sumSq = 0.0
        for (i in 0 until bufferSize) {
            val v = samples[i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / bufferSize)
        if (rms < 0.010) return -1f

        // 2. Cumulative mean normalized difference function (CMNDF)
        yinBuffer[0] = 1f
        var runningSum = 0f
        for (tau in 1..maxTau) {
            var diff = 0f
            var i = 0
            while (i < halfSize) {
                val delta = samples[i] - samples[i + tau]
                diff += delta * delta
                i++
            }
            runningSum += diff
            yinBuffer[tau] = if (runningSum > 0f) (diff * tau) / runningSum else 1f
        }

        // 3. Absolute threshold search
        val threshold = 0.14f
        var tauEstimate = -1
        var tau = minTau
        while (tau < maxTau) {
            if (yinBuffer[tau] < threshold) {
                while (tau + 1 < maxTau && yinBuffer[tau + 1] < yinBuffer[tau]) {
                    tau++
                }
                tauEstimate = tau
                break
            }
            tau++
        }

        if (tauEstimate == -1) return -1f

        // 4. Parabolic interpolation for sub-sample precision
        val x0 = if (tauEstimate > 1) tauEstimate - 1 else tauEstimate
        val x2 = if (tauEstimate + 1 < maxTau) tauEstimate + 1 else tauEstimate
        var betterTau = tauEstimate.toFloat()

        if (x0 != tauEstimate && x2 != tauEstimate) {
            val s0 = yinBuffer[x0]
            val s1 = yinBuffer[tauEstimate]
            val s2 = yinBuffer[x2]
            val denom = 2f * (2f * s1 - s2 - s0)
            if (abs(denom) > 1e-6f) {
                betterTau = tauEstimate + (s2 - s0) / denom
            }
        }

        val freq = sampleRate / betterTau
        if (freq < 58f || freq > 440f) return -1f

        return pushMedian(freq)
    }

    private fun pushMedian(freq: Float): Float {
        medianWindow[medianHead] = freq
        medianHead = (medianHead + 1) % medianWindow.size
        if (medianCount < medianWindow.size) medianCount++

        for (i in 0 until medianCount) {
            sortScratch[i] = medianWindow[i]
        }
        // Insertion sort on <= 5 elements
        for (i in 1 until medianCount) {
            val key = sortScratch[i]
            var j = i - 1
            while (j >= 0 && sortScratch[j] > key) {
                sortScratch[j + 1] = sortScratch[j]
                j--
            }
            sortScratch[j + 1] = key
        }
        return sortScratch[medianCount / 2]
    }
}
