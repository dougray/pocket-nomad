package org.nomadpocket.mesh

import org.junit.Assert.*
import org.junit.Test
import org.nomadpocket.mesh.proto.MeshPBDeviceMetrics
import org.nomadpocket.mesh.proto.MeshPBTelemetry
import org.nomadpocket.mesh.proto.MeshPort
import org.nomadpocket.mesh.proto.MeshProtoWriter

class NodeHealthTest {
    @Test fun telemetryPacketDecodes() {
        val m = MeshPBDeviceMetrics(batteryLevel = 87, voltage = 4.05f, channelUtilization = 6.5f, airUtilTx = 1.25f, uptimeSeconds = 90_000)
        val w = MeshProtoWriter()
        w.writeFixed32(1, 1_793_975_400)
        w.writeBytes(2, m.encode())
        val t = MeshPBTelemetry.decode(w.data)
        assertEquals(1_793_975_400L, t.time)
        assertEquals(87L, t.deviceMetrics?.batteryLevel)
        assertEquals(4.05f, t.deviceMetrics!!.voltage!!, 0.001f)
        assertEquals(6.5f, t.deviceMetrics!!.channelUtilization!!, 0.001f)
        assertEquals(1.25f, t.deviceMetrics!!.airUtilTx!!, 0.001f)
        assertEquals(90_000L, t.deviceMetrics!!.uptimeSeconds)
        assertEquals(67L, MeshPort.TELEMETRY)
    }

    @Test fun historyDedupesCapsAndTracksTrend() {
        val base = 1_000_000_000L
        val h = NodeHealthStore(null, null) { base }
        h.record(7, 50, 3.9f, at = base)
        h.record(7, 51, 3.9f, at = base + 30_000)   // under a minute later: ignored
        assertEquals(1, h.history(7).size)
        for (i in 1..400) h.record(7, 50 + i % 10, null, at = base + i * 1_800_000L)
        assertEquals(NodeHealthStore.MAX_SAMPLES, h.history(7).size)
        h.record(9, null, null)
        assertTrue(h.history(9).isEmpty())
        val t = NodeHealthStore(null, null) { base }
        listOf(80, 70, 60, 50, 40, 45, 60, 80).forEachIndexed { i, b -> t.record(3, b, null, at = base + i * 7_200_000L) }
        assertEquals(40, t.lowestBattery(3))
        assertEquals(40, t.batteryChange(3, 6.0))   // 6 h before the last reading it was 40, now 80
    }

    @Test fun statusQuietAndLowBattery() {
        var clock = 2_000_000_000L
        val h = NodeHealthStore(null, null) { clock }
        var n = MeshNode(num = 5)
        assertEquals(HealthStatus.Unknown, h.status(n))
        n = n.copy(lastHeardMillis = clock - 10 * 60_000, batteryLevel = 80)
        assertEquals(HealthStatus.Ok, h.status(n))
        assertEquals(HealthStatus.LowBattery(15), h.status(n.copy(batteryLevel = 15)))
        assertEquals(HealthStatus.Ok, h.status(n.copy(batteryLevel = 101)))   // plugged in
        clock += 3 * 3_600_000L
        assertEquals(HealthStatus.Quiet(190), h.status(n))
    }

    @Test fun watchListAndThresholdsAreKept() {
        val h = NodeHealthStore(null, null)
        h.setWatched(42, true); h.setWatched(43, true); h.setWatched(43, false)
        assertTrue(h.isWatched(42)); assertFalse(h.isWatched(43))
        h.setQuietAfter(120); h.setLowBattery(30)
        assertEquals(120, h.quietAfterMinutes.value); assertEquals(30, h.lowBatteryPercent.value)
    }

    @Test fun nodesKeepTheirPowerNumbersThroughTheSavedFile() {
        val n = MeshNode(num = 9, longName = "POLE-1", batteryLevel = 64, voltage = 3.98f, channelUtilization = 4.5f, airUtilTx = 0.8f, uptimeSeconds = 7200)
        val back = MeshStore.decode(MeshStore.encode(MeshSnapshot(nodes = listOf(n)))).nodes.single()
        assertEquals(3.98f, back.voltage!!, 0.001f); assertEquals(7200L, back.uptimeSeconds); assertEquals(4.5f, back.channelUtilization!!, 0.001f)
    }
}

class NodeHealthAlertsTest {
    @Test fun alertsFireOnceThenResetOnRecovery() {
        var clock = 3_000_000_000L
        val h = NodeHealthStore(null, null) { clock }
        val sent = ArrayList<Pair<String, String>>()
        val notify = { _: Int, title: String, body: String -> sent += title to body }
        var n = MeshNode(num = 8, longName = "POLE-1", lastHeardMillis = clock, batteryLevel = 80)
        h.setWatched(8, true)
        h.checkAlerts(listOf(n), notify)
        assertTrue(sent.isEmpty())
        n = n.copy(batteryLevel = 12)
        h.checkAlerts(listOf(n), notify); h.checkAlerts(listOf(n), notify)
        assertEquals(1, sent.size); assertEquals("POLE-1", sent[0].first); assertTrue(sent[0].second.contains("12%"))
        n = n.copy(batteryLevel = 70)
        h.checkAlerts(listOf(n), notify)
        clock += 3 * 3_600_000L
        h.checkAlerts(listOf(n), notify)
        assertEquals(2, sent.size); assertTrue(sent[1].second.contains("hours"))
        h.checkAlerts(listOf(n), notify)
        assertEquals(2, sent.size)
        h.checkAlerts(listOf(n, MeshNode(num = 99, lastHeardMillis = 0)), notify)   // a radio you do not watch never alerts
        assertEquals(2, sent.size)
    }
}
