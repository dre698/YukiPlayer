package com.dre698.yuki.player.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Applies one gain to the whole stream (16-bit PCM or float PCM, any channel count).
 *
 * The gain is the ReplayGain of the song that is playing, as a linear factor; 1 means unchanged. A new gain is a
 * target the processor glides towards over about 50 ms, so a change at a song boundary does not click. It sits
 * in the sink's chain, not on the player's volume, so it does not fight the sleep timer's fade or the song fade.
 */
class ReplayGainProcessor : BaseAudioProcessor() {

    @Volatile
    private var target = 1f

    private var current = 1f
    private var encoding = C.ENCODING_INVALID
    private var channelCount = 0
    private var rate = 0f

    /** Called off the audio thread; picked up with the next buffer. */
    fun setGain(linear: Float) {
        target = linear.coerceIn(0f, 4f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supported || inputAudioFormat.channelCount < 1) return AudioProcessor.AudioFormat.NOT_SET
        encoding = inputAudioFormat.encoding
        channelCount = inputAudioFormat.channelCount
        rate = 1f - exp(-1f / (inputAudioFormat.sampleRate * GLIDE_SECONDS))
        current = target
        return inputAudioFormat
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onFlush() {
        // A seek or a new queue: start at the right level, do not glide from the old one.
        current = target
    }

    override fun onReset() {
        encoding = C.ENCODING_INVALID
        channelCount = 0
        rate = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val goal = target
        if (current == goal && goal == 1f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        out.order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frames = size / (bytesPerSample * channelCount)
        repeat(frames) {
            current += (goal - current) * rate
            if (abs(goal - current) < SETTLED) current = goal
            repeat(channelCount) {
                if (bytesPerSample == 2) {
                    val v = (inputBuffer.short * current).roundToInt().coerceIn(-32768, 32767)
                    out.putShort(v.toShort())
                } else {
                    out.putFloat(inputBuffer.float * current)
                }
            }
        }
        if (inputBuffer.hasRemaining()) out.put(inputBuffer)
        out.flip()
    }

    private companion object {
        const val GLIDE_SECONDS = 0.05f
        const val SETTLED = 0.0005f
    }
}
