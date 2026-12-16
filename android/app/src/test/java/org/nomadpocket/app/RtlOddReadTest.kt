package org.nomadpocket.app

import org.junit.Assert.*
import org.junit.Test
import org.nomadpocket.app.sdr.FmChannel
import org.nomadpocket.app.sdr.ModeS
import org.nomadpocket.app.sdr.RtlAprs
import java.util.Random

/**
 * A network read may end halfway through an I/Q pair, so every receiver must give the same result
 * however the bytes are split. (Losing that half pair corrupted packets on a busy machine.)
 */
class RtlOddReadTest {
    private val iq = ByteArray(40_000).also { Random(11).nextBytes(it) }
    private val oddSizes = listOf(1, 3, 999, 4097)

    private fun chunks(data: ByteArray, size: Int) =
        (0 until data.size step size).map { data.copyOfRange(it, minOf(data.size, it + size)) }

    private fun aprsAudio(parts: List<ByteArray>): List<Float> {
        val got = ArrayList<Float>()
        val fm = RtlAprs.FmAudio { a, n -> for (i in 0 until n) got += a[i] }
        parts.forEach { fm.feed(it, it.size) }
        return got
    }

    private fun aisAudio(parts: List<ByteArray>): List<Float> {
        val got = ArrayList<Float>()
        val fm = FmChannel(5) { a, n -> for (i in 0 until n) got += a[i] }
        parts.forEach { fm.feed(it, it.size) }
        return got
    }

    @Test fun aprsAudioIsTheSameHoweverTheBytesAreSplit() {
        val whole = aprsAudio(listOf(iq))
        for (size in oddSizes) assertEquals("reads of $size bytes", whole, aprsAudio(chunks(iq, size)))
    }

    @Test fun aisAudioIsTheSameHoweverTheBytesAreSplit() {
        val whole = aisAudio(listOf(iq))
        for (size in oddSizes) assertEquals("reads of $size bytes", whole, aisAudio(chunks(iq, size)))
    }

    @Test fun anAdsbMessageSurvivesAReadThatEndsInsideAPair() {
        val hex = "8D4840D6202CC371C32CE0576098"
        val stream = adsbSamples(hex, lead = 400, tail = 800)
        // every odd split point from before the message to after it
        for (cut in 799 until 1300 step 2) {
            val d = ModeS.Demodulator()
            val got = listOf(stream.copyOfRange(0, cut), stream.copyOfRange(cut, stream.size))
                .flatMap { d.feed(it, it.size) }
            assertEquals("cut at byte $cut", listOf("4840D6"), got.map { ModeS.icao(it) })
        }
    }

    /** Pulse-position modulation at 2 samples per microsecond, signal in I, quiet elsewhere. */
    private fun adsbSamples(hex: String, lead: Int, tail: Int): ByteArray {
        val m = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        val level = IntArray(lead + 16 + 224 + tail)
        listOf(0, 2, 7, 9).forEach { level[lead + it] = 90 }
        for (b in 0 until 112) {
            val bit = (m[b shr 3].toInt() shr (7 - (b and 7))) and 1
            level[lead + 16 + 2 * b + (if (bit == 1) 0 else 1)] = 90
        }
        return ByteArray(level.size * 2) { if (it % 2 == 0) (128 + level[it / 2]).toByte() else 128.toByte() }
    }
}
