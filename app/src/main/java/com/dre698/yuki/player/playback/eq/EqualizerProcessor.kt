package com.dre698.yuki.player.playback.eq

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Seven-band equalizer as a Media3 audio processor (16-bit PCM, any channel count).
 *
 * Each band is a trapezoidal state-variable filter: frequency and Q stay independent, and the internal state stays
 * bounded while a gain is being dragged, so moving a slider does not click. Every change is a target the
 * coefficients glide towards in small steps, which turns a preset switch into a short, inaudible glide. A flat,
 * settled curve is copied through untouched.
 *
 * The curve only takes back half of its own boost ([EqCurve.preampDb]), so [PeakLimiter] catches the odd over.
 */
class EqualizerProcessor : BaseAudioProcessor() {

    @Volatile
    private var target: EqCurve = EqCurve.FLAT

    private var channelCount = 0
    private var sampleRate = 0

    private val currentGainDb = FloatArray(EqLayout.COUNT)
    private var currentPreampDb = 0f

    private val coeffA1 = FloatArray(EqLayout.COUNT)
    private val coeffA2 = FloatArray(EqLayout.COUNT)
    private val coeffA3 = FloatArray(EqLayout.COUNT)
    private val mixInput = FloatArray(EqLayout.COUNT)
    private val mixBand = FloatArray(EqLayout.COUNT)
    private val mixLow = FloatArray(EqLayout.COUNT)

    private val activeSlots = IntArray(EqLayout.COUNT)
    private val running = BooleanArray(EqLayout.COUNT)

    /** Two integrator states per band, per channel. */
    private var state = FloatArray(0)
    private var frame = FloatArray(0)
    private var preampGain = 1f

    private val limiter = PeakLimiter()

    /** Aims the equalizer. Called off the audio thread; picked up at the next sub-block. Off glides down to flat. */
    fun setTuning(enabled: Boolean, curve: EqCurve) {
        target = if (enabled) curve else EqCurve.FLAT
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount < 1) {
            Log.w(TAG, "Equalizer inactive: encoding=${inputAudioFormat.encoding} is not 16-bit PCM")
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        state = FloatArray(channelCount * EqLayout.COUNT * 2)
        frame = FloatArray(channelCount)
        running.fill(false)
        limiter.configure(sampleRate)
        snapToTarget()
        return inputAudioFormat
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onFlush() {
        state.fill(0f)
        running.fill(false)
        limiter.reset()
        snapToTarget()
    }

    override fun onReset() {
        state = FloatArray(0)
        frame = FloatArray(0)
        running.fill(false)
        limiter.reset()
        channelCount = 0
        sampleRate = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytesPerFrame = BYTES_PER_SAMPLE * channelCount
        if (bytesPerFrame == 0) return
        val size = inputBuffer.remaining()
        val frameCount = size / bytesPerFrame
        if (frameCount == 0) return
        val out = replaceOutputBuffer(size)

        val tuning = target
        if (isFlat(tuning) && isSettled(tuning)) {
            limiter.reset()
            out.put(inputBuffer)
            out.flip()
            return
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        out.order(ByteOrder.nativeOrder())

        var remaining = frameCount
        while (remaining > 0) {
            val block = min(remaining, GLIDE_FRAMES)
            glideTowards(tuning)
            val active = prepareSections()
            preampGain = 10f.pow(currentPreampDb / 20f)

            repeat(block) {
                var peak = 0f
                for (channel in 0 until channelCount) {
                    var sample = inputBuffer.short.toFloat() * INV_SCALE
                    for (index in 0 until active) {
                        sample = section(activeSlots[index], channel, sample)
                    }
                    sample *= preampGain
                    frame[channel] = sample
                    if (abs(sample) > peak) peak = abs(sample)
                }
                val gain = limiter.gainFor(peak)
                for (channel in 0 until channelCount) {
                    out.putShort(toPcm16(frame[channel] * gain))
                }
            }
            flushDenormals(active)
            remaining -= block
        }
        out.flip()
    }

    private fun toPcm16(v: Float): Short = (v * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()

    // ---- Gliding -----------------------------------------------------------

    private fun snapToTarget() {
        val tuning = target
        tuning.gainsDb.copyInto(currentGainDb)
        currentPreampDb = tuning.preampDb
    }

    private fun glideTowards(tuning: EqCurve) {
        for (slot in 0 until EqLayout.COUNT) {
            currentGainDb[slot] += (tuning.gainsDb[slot] - currentGainDb[slot]) * GLIDE_RATE
        }
        currentPreampDb += (tuning.preampDb - currentPreampDb) * GLIDE_RATE
    }

    private fun isFlat(tuning: EqCurve): Boolean =
        abs(tuning.preampDb) < SETTLED_DB && tuning.gainsDb.all { abs(it) < SETTLED_DB }

    private fun isSettled(tuning: EqCurve): Boolean {
        if (abs(currentPreampDb - tuning.preampDb) >= SETTLED_DB) return false
        for (slot in 0 until EqLayout.COUNT) {
            if (abs(currentGainDb[slot] - tuning.gainsDb[slot]) >= SETTLED_DB) return false
        }
        return true
    }

    // ---- Coefficients ------------------------------------------------------

    private fun prepareSections(): Int {
        var active = 0
        for (slot in 0 until EqLayout.COUNT) {
            if (abs(currentGainDb[slot]) >= SETTLED_DB) {
                updateCoefficients(slot)
                activeSlots[active++] = slot
                running[slot] = true
            } else if (running[slot]) {
                clearState(slot)
                running[slot] = false
            }
        }
        return active
    }

    private fun updateCoefficients(slot: Int) {
        if (sampleRate <= 0) return
        val spec = EqLayout.slots[slot]
        val a = 10f.pow(currentGainDb[slot] / 40f)
        val q = EqLayout.Q
        val hz = spec.frequencyHz.coerceIn(MIN_HZ, sampleRate * MAX_FREQUENCY_FRACTION)
        val base = tan(Math.PI * hz / sampleRate).toFloat()
        val g: Float
        val k: Float
        when (spec.kind) {
            FilterKind.BELL -> {
                g = base
                k = 1f / (q * a)
                mixInput[slot] = 1f
                mixBand[slot] = k * (a * a - 1f)
                mixLow[slot] = 0f
            }
            FilterKind.LOW_SHELF -> {
                g = base / sqrt(a)
                k = 1f / q
                mixInput[slot] = 1f
                mixBand[slot] = k * (a - 1f)
                mixLow[slot] = a * a - 1f
            }
            FilterKind.HIGH_SHELF -> {
                g = base * sqrt(a)
                k = 1f / q
                mixInput[slot] = a * a
                mixBand[slot] = k * (1f - a) * a
                mixLow[slot] = 1f - a * a
            }
        }
        val d = 1f / (1f + g * (g + k))
        coeffA1[slot] = d
        coeffA2[slot] = g * d
        coeffA3[slot] = g * (g * d)
    }

    // ---- Filter ------------------------------------------------------------

    private fun section(slot: Int, channel: Int, input: Float): Float {
        val i = (channel * EqLayout.COUNT + slot) * 2
        val ic1 = state[i]
        val ic2 = state[i + 1]
        val v3 = input - ic2
        val v1 = coeffA1[slot] * ic1 + coeffA2[slot] * v3
        val v2 = ic2 + coeffA2[slot] * ic1 + coeffA3[slot] * v3
        state[i] = 2f * v1 - ic1
        state[i + 1] = 2f * v2 - ic2
        return mixInput[slot] * input + mixBand[slot] * v1 + mixLow[slot] * v2
    }

    private fun clearState(slot: Int) {
        for (channel in 0 until channelCount) {
            val i = (channel * EqLayout.COUNT + slot) * 2
            state[i] = 0f
            state[i + 1] = 0f
        }
    }

    private fun flushDenormals(active: Int) {
        for (index in 0 until active) {
            val slot = activeSlots[index]
            for (channel in 0 until channelCount) {
                val i = (channel * EqLayout.COUNT + slot) * 2
                if (abs(state[i]) < DENORMAL_FLOOR) state[i] = 0f
                if (abs(state[i + 1]) < DENORMAL_FLOOR) state[i + 1] = 0f
            }
        }
    }

    private companion object {
        const val TAG = "YukiEqualizer"
        const val BYTES_PER_SAMPLE = 2
        const val INV_SCALE = 1.0f / 32768.0f

        /** Frames between coefficient updates, about 1.5 ms at 44.1 kHz. */
        const val GLIDE_FRAMES = 64

        /** Glide fraction per sub-block, about an 18 ms time constant. */
        const val GLIDE_RATE = 0.08f
        const val SETTLED_DB = 0.01f
        const val MIN_HZ = 10f

        /** Keeps `tan` away from its pole at Nyquist. */
        const val MAX_FREQUENCY_FRACTION = 0.45f
        const val DENORMAL_FLOOR = 1e-12f
    }
}

/**
 * Catches the overs the equalizer's partial make-up lets through. Instant attack, smooth release, linked across
 * channels so a peak on one side never pulls the stereo image over, no lookahead. Audio thread only.
 */
internal class PeakLimiter {
    private var releaseCoef = 1f
    private var reduction = 1f

    fun configure(sampleRate: Int) {
        releaseCoef = if (sampleRate <= 0) 1f else (1.0 - exp(-1.0 / (RELEASE_SECONDS * sampleRate))).toFloat()
        reduction = 1f
    }

    fun reset() {
        reduction = 1f
    }

    /** What to multiply a frame by, given the magnitude of its loudest channel. */
    fun gainFor(peak: Float): Float {
        val wanted = if (peak > CEILING) CEILING / peak else 1f
        reduction = if (wanted < reduction) wanted else reduction + (wanted - reduction) * releaseCoef
        return reduction
    }

    private companion object {
        const val CEILING = 0.985f

        /** An EQ boost is usually bass; a faster release is heard as grit. */
        const val RELEASE_SECONDS = 0.1
    }
}
