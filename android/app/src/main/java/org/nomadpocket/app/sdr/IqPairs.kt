// IqPairs.kt
// Pocket Nomad - SDR module
// SPDX-License-Identifier: Apache-2.0

package org.nomadpocket.app.sdr

/**
 * Walks a stream of unsigned 8-bit samples as I/Q pairs. A network read can end between the I and the Q byte,
 * so the odd byte is held for the next call; dropping it would shift every later pair by half a sample.
 * One instance per stream.
 */
internal class IqPairs {
    /** The I byte still waiting for its Q, or -1. */
    @PublishedApi internal var held = -1

    /** How many whole pairs the next [length] bytes will complete. */
    fun count(length: Int): Int = (length + if (held >= 0) 1 else 0) / 2

    /** Calls [pair] with each I and Q, both 0 to 255. */
    inline fun each(iq: ByteArray, length: Int, pair: (Int, Int) -> Unit) {
        var k = 0
        if (held >= 0 && length > 0) { pair(held, iq[0].toInt() and 0xFF); held = -1; k = 1 }
        while (k + 1 < length) { pair(iq[k].toInt() and 0xFF, iq[k + 1].toInt() and 0xFF); k += 2 }
        if (k < length) held = iq[k].toInt() and 0xFF
    }
}
