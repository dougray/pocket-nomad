package org.nomadpocket.app

import java.io.DataInputStream
import java.net.Socket

/**
 * Ends a fake rtl_tcp session: signals end of stream, then records commands until the client hangs up.
 * Closing with commands still unread (or on the way) resets the connection and fails the client's read.
 */
fun finishFakeRtlTcp(s: Socket, inp: DataInputStream, cmds: MutableList<Pair<Int, Long>>) {
    s.shutdownOutput()
    while (true) {
        val c = inp.read()
        if (c < 0) break
        cmds += c to (inp.readInt().toLong() and 0xFFFFFFFFL)
    }
}
