package com.afinador.violao

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Low-latency, zero-leak native audio capture loop.
 * Uses sliding window reads (1024-sample hop over 4096-sample YIN window)
 * for ~43 Hz pitch updates with stable low-E (82.4 Hz) detection.
 */
class AudioPitchEngine(
    private val onPitch: (Float) -> Unit,
    private val onSilence: () -> Unit,
    private val onError: () -> Unit
) {
    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return

        workerThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runCaptureLoop()
        }, "TunerAudioThread").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        val thread = workerThread
        workerThread = null
        try {
            thread?.join(350)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(): Pair<AudioRecord, Int>? {
        val sampleRates = intArrayOf(44100, 48000)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.MIC
        )

        for (rate in sampleRates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufBytes = maxOf(minBuf * 2, 4096 * 2)

            for (source in sources) {
                var rec: AudioRecord? = null
                try {
                    rec = AudioRecord(
                        source,
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufBytes
                    )
                    if (rec.state == AudioRecord.STATE_INITIALIZED) {
                        return Pair(rec, rate)
                    } else {
                        rec.release()
                    }
                } catch (_: Throwable) {
                    try {
                        rec?.release()
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        return null
    }

    private fun runCaptureLoop() {
        val pair = createAudioRecord()
        if (pair == null) {
            running.set(false)
            onError()
            return
        }

        val recorder = pair.first
        val sampleRate = pair.second

        val windowSize = 4096
        val hopSize = 1024
        val readShorts = ShortArray(hopSize)
        val floatWindow = FloatArray(windowSize)
        val detector = YinPitchDetector(sampleRate, windowSize)
        var filled = 0
        var silentFrames = 0

        try {
            recorder.startRecording()

            while (running.get()) {
                val read = recorder.read(readShorts, 0, hopSize)
                if (read <= 0) {
                    if (read < 0) break
                    continue
                }

                // Slide existing samples left and append new hop
                if (read < windowSize) {
                    System.arraycopy(floatWindow, read, floatWindow, 0, windowSize - read)
                }
                val startIdx = maxOf(0, windowSize - read)
                val srcOffset = maxOf(0, read - windowSize)
                val count = minOf(read, windowSize)
                for (i in 0 until count) {
                    floatWindow[startIdx + i] = readShorts[srcOffset + i] / 32768f
                }

                if (filled < windowSize) {
                    filled += read
                    if (filled < windowSize) continue
                }

                val freq = detector.detect(floatWindow)
                if (freq > 0f) {
                    silentFrames = 0
                    onPitch(freq)
                } else {
                    silentFrames++
                    // ~38 frames at 43Hz ≈ 900ms silence timeout
                    if (silentFrames == 38) {
                        detector.resetFilter()
                        onSilence()
                    }
                }
            }
        } catch (_: Throwable) {
            if (running.get()) onError()
        } finally {
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } catch (_: Throwable) {
            }
            try {
                recorder.release()
            } catch (_: Throwable) {
            }
        }
    }
}
