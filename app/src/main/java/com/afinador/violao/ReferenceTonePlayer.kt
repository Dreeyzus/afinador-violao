package com.afinador.violao

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Synthesizes a clean, acoustic-like plucked reference tone without external audio assets.
 */
class ReferenceTonePlayer {
    private val sampleRate = 44100
    private val durationSamples = (sampleRate * 1.35f).toInt()
    private val pcmBuffer = ShortArray(durationSamples)
    private val lock = Any()
    private var currentTrack: AudioTrack? = null

    fun play(frequency: Float) {
        Thread({
            synchronized(lock) {
                stopLocked()
                synthesizePluck(frequency)
                try {
                    val track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(pcmBuffer.size * 2)
                        .build()

                    track.write(pcmBuffer, 0, pcmBuffer.size)
                    track.play()
                    currentTrack = track
                } catch (_: Throwable) {
                    // Fail silently if audio output is unavailable
                }
            }
        }, "TunerToneThread").apply {
            isDaemon = true
            start()
        }
    }

    fun release() {
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        val track = currentTrack ?: return
        currentTrack = null
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            track.release()
        } catch (_: Throwable) {
        }
    }

    private fun synthesizePluck(freq: Float) {
        val twoPi = 2.0 * PI
        val attackSamples = (sampleRate * 0.012).toInt()
        val invSampleRate = 1.0 / sampleRate

        for (i in 0 until durationSamples) {
            val t = i * invSampleRate
            val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
            // Natural guitar harmonic decay: upper partials fade faster than fundamental
            val h1 = sin(twoPi * freq * t) * exp(-2.4 * t)
            val h2 = 0.42 * sin(twoPi * freq * 2.0 * t) * exp(-4.8 * t)
            val h3 = 0.16 * sin(twoPi * freq * 3.0 * t) * exp(-8.0 * t)
            val sample = (h1 + h2 + h3) * attack * 0.48
            val clamped = sample.coerceIn(-1.0, 1.0)
            pcmBuffer[i] = (clamped * 32767.0).toInt().toShort()
        }
    }
}
