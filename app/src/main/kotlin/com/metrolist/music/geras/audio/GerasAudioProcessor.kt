package com.metrolist.music.geras.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** Immutable snapshot the audio thread reads; swapped atomically by [GerasAudio]. */
data class DspParams(
    val eqEnabled: Boolean = false,
    val eqGainsDb: FloatArray = FloatArray(GerasEq.BANDS.size),
    val preampDb: Float = 0f,
    val bass: Float = 0f,
    val reverb: Float = 0f,
    val eightD: Float = 0f,
    /** Deep, spacious low end plus a wider stage, 0..1. */
    val surround: Float = 0f,
    /** "Through the wall": a low-pass that closes from ~16 kHz down to ~900 Hz, 0..1. */
    val muffle: Float = 0f,
) {
    val isNeutral: Boolean
        get() = (!eqEnabled || (eqGainsDb.all { abs(it) < 0.05f } && abs(preampDb) < 0.05f)) &&
            bass < 0.005f && reverb < 0.005f && eightD < 0.005f && surround < 0.005f && muffle < 0.005f
}

object GerasEq {
    val BANDS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)
    const val Q = 1.4f
    const val MIN_DB = -12f
    const val MAX_DB = 12f
}

/**
 * Graphic EQ + bass boost + 8D auto-pan + reverb, after Metrolist's own processors.
 * Handles 16-bit and float PCM, mono or stereo; passes audio through untouched when neutral.
 */
@UnstableApi
class GerasAudioProcessor : BaseAudioProcessor() {
    @Volatile
    var params: DspParams = DspParams()

    private var sampleRate = 44_100
    private var channels = 2
    private var isFloat = false

    private var appliedParams: DspParams? = null
    private val eqL = Array(GerasEq.BANDS.size) { Biquad() }
    private val eqR = Array(GerasEq.BANDS.size) { Biquad() }
    private val bassL = Biquad()
    private val bassR = Biquad()
    // Removes inaudible rumble below 20 Hz that only eats headroom when the lows are boosted.
    private val subL = Biquad()
    private val subR = Biquad()
    private var preamp = 1.0
    // Smooth peak limiter gain: boosts stay clean instead of clipping into distortion.
    private var limGain = 1.0
    private var limRelease = 0.0
    private var reverb: Freeverb? = null
    private var panPhase = 0.0

    // Smoothed mix amounts so moving a slider never clicks.
    private var reverbMix = 0.0
    private var eightDMix = 0.0
    private var surroundMix = 0.0
    private var haas = DoubleArray(1)
    private var haasIdx = 0
    private val decorrelate = Biquad()
    private val lowSplit = Biquad()
    private var lowRoom = DoubleArray(1)
    private var lowRoomIdx = 0
    private val bodyL = Biquad()
    private val bodyR = Biquad()
    private var bodyDb = Double.NaN
    private val muffleL = arrayOf(Biquad(), Biquad())
    private val muffleR = arrayOf(Biquad(), Biquad())
    private var muffleMix = 0.0
    private var muffleHz = Double.NaN

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if ((enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) || inputAudioFormat.channelCount > 2) {
            // Unsupported layout: stay inactive instead of failing playback.
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        isFloat = enc == C.ENCODING_PCM_FLOAT
        appliedParams = null
        reverb = Freeverb(sampleRate)
        haas = DoubleArray((sampleRate * 0.011).toInt().coerceAtLeast(1))
        haasIdx = 0
        lowRoom = DoubleArray((sampleRate * 0.04).toInt().coerceAtLeast(2))
        lowRoomIdx = 0
        lowSplit.setLowPass(sampleRate, 190.0)
        bodyDb = Double.NaN
        GerasPulse.release(this)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        analyze(inputBuffer)
        val p = params
        val out = replaceOutputBuffer(remaining)
        if (p.isNeutral && reverbMix < 1e-4 && eightDMix < 1e-4 && surroundMix < 1e-4 && muffleMix < 1e-4) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        if (appliedParams !== p) updateFilters(p)

        val frameBytes = (if (isFloat) 4 else 2) * channels
        val frames = remaining / frameBytes
        val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
        out.order(ByteOrder.nativeOrder())
        val rev = reverb
        val panStep = 2.0 * PI / (sampleRate * 7.5)
        val targetReverb = p.reverb.toDouble()
        val target8d = if (channels == 2) p.eightD.toDouble() else 0.0
        val targetSurround = if (channels == 2) p.surround.toDouble() else 0.0
        val smooth = 1.0 / (sampleRate * 0.05)

        repeat(frames) {
            var l = read(inBuf)
            var r = if (channels == 2) read(inBuf) else l

            // Preamp carries the headroom of every gain stage (EQ, bass, surround body), so it
            // applies whenever it is not unity, not only with the EQ on.
            if (preamp != 1.0 || subL.active) {
                l *= preamp
                r *= preamp
                if (subL.active) {
                    l = subL.process(l)
                    r = subR.process(r)
                }
            }
            if (p.eqEnabled) {
                for (i in eqL.indices) {
                    if (eqL[i].active) {
                        l = eqL[i].process(l)
                        r = eqR[i].process(r)
                    }
                }
            }
            if (bassL.active) {
                l = bassL.process(l)
                r = bassR.process(r)
            }

            eightDMix += (target8d - eightDMix) * smooth
            if (eightDMix > 1e-4) {
                panPhase += panStep
                if (panPhase > 2 * PI) panPhase -= 2 * PI
                val pan = sin(panPhase)
                val angle = (pan + 1.0) * PI / 4.0
                val mid = (l + r) * 0.5
                // The far ear also loses a little level, which reads as distance.
                val pl = mid * cos(angle) * sqrt(2.0)
                val pr = mid * sin(angle) * sqrt(2.0)
                l = l * (1 - eightDMix) + pl * eightDMix
                r = r * (1 - eightDMix) + pr * eightDMix
            }

            surroundMix += (targetSurround - surroundMix) * smooth
            if (surroundMix > 1e-4) {
                val w = surroundMix
                // Body: a warm low shelf that follows the slider.
                val db = Math.round(w * 20) / 20.0 * 6.0
                if (db != bodyDb) {
                    bodyL.setLowShelf(sampleRate, 110.0, db, true)
                    bodyR.setLowShelf(sampleRate, 110.0, db, true)
                    bodyDb = db
                }
                l = bodyL.process(l)
                r = bodyR.process(r)

                val mid = (l + r) * 0.5
                val side = (l - r) * 0.5

                // Spacious bass: the low band comes back to each ear from a different short
                // distance, so bass feels like it fills a room instead of sitting in the head.
                val low = lowSplit.process(mid)
                lowRoom[lowRoomIdx] = low
                val n = lowRoom.size
                val tapL = lowRoom[(lowRoomIdx - (n * 0.42).toInt() + n) % n]
                val tapR = lowRoom[(lowRoomIdx - (n * 0.71).toInt() + n) % n]
                if (++lowRoomIdx >= n) lowRoomIdx = 0

                // Width higher up: a short, high-passed echo pushed out of phase between the ears.
                val echo = decorrelate.process(haas[haasIdx])
                haas[haasIdx] = mid
                if (++haasIdx >= haas.size) haasIdx = 0

                val sd = side * (1 + 0.7 * w) + echo * 0.18 * w
                l = mid + sd + (tapL - low * 0.3) * 0.45 * w
                r = mid - sd + (tapR - low * 0.3) * 0.45 * w
            }

            // Muffle before the reverb, so the room still sounds open around a closed source.
            muffleMix += (p.muffle.toDouble() - muffleMix) * smooth
            if (muffleMix > 1e-4) {
                // Exponential sweep: small values already take off the air, large ones the presence.
                val hz = Math.round(16_000.0 * Math.pow(900.0 / 16_000.0, muffleMix) / 25.0) * 25.0
                if (hz != muffleHz) {
                    muffleL.forEach { it.setLowPass(sampleRate, hz, 0.707) }
                    muffleR.forEach { it.setLowPass(sampleRate, hz, 0.707) }
                    muffleHz = hz
                }
                l = muffleL[1].process(muffleL[0].process(l))
                r = muffleR[1].process(muffleR[0].process(r))
            }

            reverbMix += (targetReverb - reverbMix) * smooth
            if (rev != null && reverbMix > 1e-4) {
                rev.process(l, r)
                val wet = reverbMix * 0.9
                val dry = 1.0 - reverbMix * 0.35
                l = l * dry + rev.outL * wet
                r = r * dry + rev.outR * wet
            }

            // Peak limiter: instant attack, ~120 ms release; the soft clip after it only
            // catches what slips through between two samples.
            val peak = maxOf(abs(l), abs(r)) * limGain
            if (peak > LIMIT) limGain *= LIMIT / peak else limGain += (1.0 - limGain) * limRelease
            l *= limGain
            r *= limGain
            write(out, softClip(l))
            if (channels == 2) write(out, softClip(r))
        }
        out.flip()
    }

    /** Feeds the drop/kick listener a mono copy; the buffer itself is not consumed. */
    private fun analyze(input: ByteBuffer) {
        if (!GerasPulse.claim(this, sampleRate)) return
        val b = input.duplicate().order(ByteOrder.nativeOrder())
        val frameBytes = (if (isFloat) 4 else 2) * channels
        repeat(b.remaining() / frameBytes) {
            val l = read(b)
            val r = if (channels == 2) read(b) else l
            GerasPulse.sample((l + r) * 0.5)
        }
    }

    private fun read(buf: ByteBuffer): Double =
        if (isFloat) buf.getFloat().toDouble() else buf.getShort() / 32768.0

    private fun write(buf: ByteBuffer, v: Double) {
        if (isFloat) {
            buf.putFloat(v.toFloat())
        } else {
            buf.putShort((v * 32767.0).coerceIn(-32768.0, 32767.0).toInt().toShort())
        }
    }

    private companion object {
        const val LIMIT = 0.94
    }

    private fun softClip(x: Double): Double {
        val a = abs(x)
        if (a <= 0.92) return x
        val sign = if (x < 0) -1.0 else 1.0
        return sign * (0.92 + 0.08 * tanh((a - 0.92) / 0.08))
    }

    private fun updateFilters(p: DspParams) {
        val last = GerasEq.BANDS.lastIndex
        GerasEq.BANDS.forEachIndexed { i, f ->
            val g = p.eqGainsDb.getOrElse(i) { 0f }.toDouble()
            val active = abs(g) > 0.05 && f < sampleRate / 2f
            for (bq in arrayOf(eqL[i], eqR[i])) {
                when (i) {
                    // Lowest band is a shelf: deep, even sub-bass instead of a narrow 31 Hz hump.
                    0 -> bq.setLowShelf(sampleRate, 48.0, g, active)
                    // Top band is a shelf too: open "air" without a whistle at 16 kHz.
                    last -> bq.setHighShelf(sampleRate, 11_000.0, g, active)
                    // Bass bands a bit wider so neighbouring boosts blend into one smooth curve.
                    1, 2 -> bq.setPeaking(sampleRate, f.toDouble(), 1.0, g, active)
                    else -> bq.setPeaking(sampleRate, f.toDouble(), GerasEq.Q.toDouble(), g, active)
                }
            }
        }
        val bassDb = p.bass * 12.0
        bassL.setLowShelf(sampleRate, 80.0, bassDb, bassDb > 0.05)
        bassR.setLowShelf(sampleRate, 80.0, bassDb, bassDb > 0.05)
        val lowBoost = (p.eqEnabled && p.eqGainsDb.take(3).any { it > 0.5f }) || bassDb > 0.5
        subL.setHighPass(sampleRate, 20.0)
        subR.setHighPass(sampleRate, 20.0)
        if (!lowBoost) {
            subL.setPeaking(sampleRate, 1000.0, 1.0, 0.0, false)
            subR.setPeaking(sampleRate, 1000.0, 1.0, 0.0, false)
        }
        // Headroom from the real curve, not the biggest slider: neighbouring bass boosts add up
        // (+6, +5, +4 dB is about +9 dB at 45 Hz). Without it loud masters clipped and the bass
        // came out fuzzy instead of deep.
        var peakDb = 0.0
        var f = 20.0
        while (f < minOf(20_000.0, sampleRate * 0.45)) {
            var db = bassL.magnitudeDb(sampleRate, f)
            if (p.eqEnabled) for (bq in eqL) db += bq.magnitudeDb(sampleRate, f)
            if (db > peakDb) peakDb = db
            f *= 1.06
        }
        val headroom = (peakDb - 1.0).coerceAtLeast(0.0) + p.surround * 3.0
        val userPreamp = if (p.eqEnabled) p.preampDb.toDouble() else 0.0
        preamp = 10.0.pow((userPreamp - headroom) / 20.0)
        limRelease = 1.0 - kotlin.math.exp(-1.0 / (sampleRate * 0.12))
        decorrelate.setHighPass(sampleRate, 350.0)
        appliedParams = p
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        if (GerasPulse.claim(this, sampleRate)) GerasPulse.reset()
        subL.clear()
        subR.clear()
        muffleL.forEach { it.clear() }
        muffleR.forEach { it.clear() }
        limGain = 1.0
        eqL.forEach { it.clear() }
        eqR.forEach { it.clear() }
        bassL.clear()
        bassR.clear()
        reverb?.clear()
        haas.fill(0.0)
        decorrelate.clear()
        lowRoom.fill(0.0)
        lowSplit.clear()
        bodyL.clear()
        bodyR.clear()
    }

    override fun onReset() {
        GerasPulse.release(this)
        appliedParams = null
        reverb = null
    }
}

/** Direct form I biquad; coefficients can change without clearing the state (no clicks). */
internal class Biquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0
    var active = false
        private set

    fun setPeaking(fs: Int, f0: Double, q: Double, gainDb: Double, enabled: Boolean) {
        active = enabled
        if (!enabled) return
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2 * PI * f0 / fs
        val alpha = sin(w0) / (2 * q)
        val cw = cos(w0)
        val a0 = 1 + alpha / a
        b0 = (1 + alpha * a) / a0
        b1 = (-2 * cw) / a0
        b2 = (1 - alpha * a) / a0
        a1 = (-2 * cw) / a0
        a2 = (1 - alpha / a) / a0
    }

    fun setLowPass(fs: Int, f0: Double, q: Double) {
        active = true
        val w0 = 2 * PI * f0.coerceAtMost(fs * 0.45) / fs
        val alpha = sin(w0) / (2 * q)
        val cw = cos(w0)
        val a0 = 1 + alpha
        b0 = (1 - cw) / 2 / a0
        b1 = (1 - cw) / a0
        b2 = (1 - cw) / 2 / a0
        a1 = (-2 * cw) / a0
        a2 = (1 - alpha) / a0
    }

    fun setLowShelf(fs: Int, f0: Double, gainDb: Double, enabled: Boolean) {
        active = enabled
        if (!enabled) return
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2 * PI * f0 / fs
        val cw = cos(w0)
        val alpha = sin(w0) / 2 * sqrt(2.0)
        val sa = 2 * sqrt(a) * alpha
        val a0 = (a + 1) + (a - 1) * cw + sa
        b0 = a * ((a + 1) - (a - 1) * cw + sa) / a0
        b1 = 2 * a * ((a - 1) - (a + 1) * cw) / a0
        b2 = a * ((a + 1) - (a - 1) * cw - sa) / a0
        a1 = -2 * ((a - 1) + (a + 1) * cw) / a0
        a2 = ((a + 1) + (a - 1) * cw - sa) / a0
    }

    fun setHighShelf(fs: Int, f0: Double, gainDb: Double, enabled: Boolean) {
        active = enabled
        if (!enabled) return
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2 * PI * f0.coerceAtMost(fs * 0.45) / fs
        val cw = cos(w0)
        val alpha = sin(w0) / 2 * sqrt(2.0)
        val sa = 2 * sqrt(a) * alpha
        val a0 = (a + 1) - (a - 1) * cw + sa
        b0 = a * ((a + 1) + (a - 1) * cw + sa) / a0
        b1 = -2 * a * ((a - 1) + (a + 1) * cw) / a0
        b2 = a * ((a + 1) + (a - 1) * cw - sa) / a0
        a1 = 2 * ((a - 1) - (a + 1) * cw) / a0
        a2 = ((a + 1) - (a - 1) * cw - sa) / a0
    }

    /** Gain of this filter at [f] Hz, in dB (0 when inactive). */
    fun magnitudeDb(fs: Int, f: Double): Double {
        if (!active) return 0.0
        val w = 2 * PI * f / fs
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        val nr = b0 + b1 * c1 + b2 * c2; val ni = -(b1 * s1 + b2 * s2)
        val dr = 1 + a1 * c1 + a2 * c2; val di = -(a1 * s1 + a2 * s2)
        return 10 * kotlin.math.log10((nr * nr + ni * ni) / (dr * dr + di * di))
    }

    fun setLowPass(fs: Int, f0: Double) {
        active = true
        val w0 = 2 * PI * f0 / fs
        val alpha = sin(w0) / (2 * 0.707)
        val cw = cos(w0)
        val a0 = 1 + alpha
        b0 = (1 - cw) / 2 / a0
        b1 = (1 - cw) / a0
        b2 = (1 - cw) / 2 / a0
        a1 = -2 * cw / a0
        a2 = (1 - alpha) / a0
    }

    fun setHighPass(fs: Int, f0: Double) {
        active = true
        val w0 = 2 * PI * f0 / fs
        val alpha = sin(w0) / (2 * 0.707)
        val cw = cos(w0)
        val a0 = 1 + alpha
        b0 = (1 + cw) / 2 / a0
        b1 = -(1 + cw) / a0
        b2 = (1 + cw) / 2 / a0
        a1 = -2 * cw / a0
        a2 = (1 - alpha) / a0
    }

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = x
        y2 = y1
        y1 = y
        return y
    }

    fun clear() {
        x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
    }
}

/** Freeverb (Jezar's public-domain design), tuned for a soft "slowed + reverb" room. */
private class Freeverb(fs: Int) {
    private val scale = fs / 44_100.0
    private val combTunings = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val allpassTunings = intArrayOf(556, 441, 341, 225)
    private val spread = 23
    private val combL = combTunings.map { Comb((it * scale).toInt()) }
    private val combR = combTunings.map { Comb(((it + spread) * scale).toInt()) }
    private val apL = allpassTunings.map { Allpass((it * scale).toInt()) }
    private val apR = allpassTunings.map { Allpass(((it + spread) * scale).toInt()) }
    var outL = 0.0
        private set
    var outR = 0.0
        private set

    fun process(l: Double, r: Double) {
        val input = (l + r) * 0.015
        var ol = 0.0
        var or = 0.0
        for (i in combL.indices) {
            ol += combL[i].process(input)
            or += combR[i].process(input)
        }
        for (i in apL.indices) {
            ol = apL[i].process(ol)
            or = apR[i].process(or)
        }
        outL = ol
        outR = or
    }

    fun clear() {
        combL.forEach { it.clear() }
        combR.forEach { it.clear() }
        apL.forEach { it.clear() }
        apR.forEach { it.clear() }
    }

    private class Comb(size: Int) {
        private val buf = DoubleArray(size.coerceAtLeast(1))
        private var idx = 0
        private var store = 0.0
        private val feedback = 0.86
        private val damp = 0.32

        fun process(x: Double): Double {
            val out = buf[idx]
            store = out * (1 - damp) + store * damp
            buf[idx] = x + store * feedback
            if (++idx >= buf.size) idx = 0
            return out
        }

        fun clear() {
            buf.fill(0.0)
            store = 0.0
        }
    }

    private class Allpass(size: Int) {
        private val buf = DoubleArray(size.coerceAtLeast(1))
        private var idx = 0

        fun process(x: Double): Double {
            val b = buf[idx]
            val out = -x + b
            buf[idx] = x + b * 0.5
            if (++idx >= buf.size) idx = 0
            return out
        }

        fun clear() = buf.fill(0.0)
    }
}
