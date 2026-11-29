// NodeHealth.kt
// Pocket Nomad - Mesh module
// SPDX-License-Identifier: Apache-2.0
//
// How a radio you care about (a solar repeater on a pole, say) is doing: battery and voltage over time from the telemetry it
// announces about itself, and a watch that says when it has gone quiet or run low. Meshtastic only: MeshCore radios do not
// announce telemetry on their own. Kept on this phone only. A port of App/Sources/Mesh/NodeHealth.swift.

package org.nomadpocket.mesh

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HealthSample(val dateMillis: Long, val battery: Int?, val voltage: Float?)

sealed class HealthStatus {
    object Unknown : HealthStatus()
    object Ok : HealthStatus()
    data class LowBattery(val percent: Int) : HealthStatus()
    data class Quiet(val minutes: Int) : HealthStatus()
}

/** Where the numbers live: in memory for tests, in a file and preferences on the phone. */
class NodeHealthStore(private val file: File?, private val prefs: android.content.SharedPreferences?, private val now: () -> Long = System::currentTimeMillis) {
    companion object { const val MAX_SAMPLES = 350 }

    private val _samples = MutableStateFlow<Map<Long, List<HealthSample>>>(emptyMap())
    val samples: StateFlow<Map<Long, List<HealthSample>>> = _samples
    private val _watched = MutableStateFlow<Set<Long>>(emptySet())
    val watched: StateFlow<Set<Long>> = _watched
    private val _quiet = MutableStateFlow(90)
    val quietAfterMinutes: StateFlow<Int> = _quiet
    private val _low = MutableStateFlow(20)
    val lowBatteryPercent: StateFlow<Int> = _low

    init {
        prefs?.let { p ->
            _watched.value = (p.getString("watched", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }.toSet()
            _quiet.value = p.getInt("quiet", 90); _low.value = p.getInt("low", 20)
        }
        val f = file
        if (f != null && f.exists()) runCatching {
            val o = JSONObject(f.readText())
            _samples.value = o.keys().asSequence().associate { k ->
                val a = o.getJSONArray(k)
                k.toLong() to (0 until a.length()).map { i -> a.getJSONObject(i).let { HealthSample(it.getLong("t"), if (it.has("b")) it.getInt("b") else null, if (it.has("v")) it.getDouble("v").toFloat() else null) } }
            }
        }
    }

    /** Adds a reading. Readings less than a minute after the last one are ignored. */
    fun record(node: Long, battery: Int?, voltage: Float?, at: Long? = null) {
        if (battery == null && voltage == null) return
        val whenMs = at ?: now()
        val list = _samples.value[node].orEmpty()
        if (list.isNotEmpty() && Math.abs(whenMs - list.last().dateMillis) < 60_000) return
        _samples.value = _samples.value + (node to (list + HealthSample(whenMs, battery, voltage)).takeLast(MAX_SAMPLES))
        save()
    }

    fun history(node: Long): List<HealthSample> = _samples.value[node].orEmpty()
    fun isWatched(node: Long) = node in _watched.value
    fun setWatched(node: Long, on: Boolean) {
        _watched.value = if (on) _watched.value + node else _watched.value - node
        prefs?.edit()?.putString("watched", _watched.value.joinToString(","))?.apply()
    }
    fun setQuietAfter(minutes: Int) { _quiet.value = minutes; prefs?.edit()?.putInt("quiet", minutes)?.apply() }
    fun setLowBattery(percent: Int) { _low.value = percent; prefs?.edit()?.putInt("low", percent)?.apply() }
    fun forget(node: Long) { _samples.value = _samples.value - node; setWatched(node, false); save() }

    fun status(node: MeshNode): HealthStatus {
        val heard = node.lastHeardMillis ?: return HealthStatus.Unknown
        val quiet = ((now() - heard) / 60_000).toInt()
        if (quiet >= _quiet.value) return HealthStatus.Quiet(quiet)
        val b = node.batteryLevel
        if (b != null && b <= 100 && b.toInt() <= _low.value) return HealthStatus.LowBattery(b.toInt())
        return HealthStatus.Ok
    }

    /** Battery change over the last [hours] hours (positive means charging), or null without two readings that far apart. */
    fun batteryChange(node: Long, hours: Double = 6.0): Int? {
        val list = history(node).filter { it.battery != null }
        val last = list.lastOrNull() ?: return null
        val cutoff = last.dateMillis - (hours * 3_600_000).toLong()
        val first = list.firstOrNull { it.dateMillis >= cutoff } ?: return null
        if (first.dateMillis >= last.dateMillis - 1_800_000) return null
        return last.battery!! - first.battery!!
    }

    private val lastAlert = HashMap<Long, String>()

    /** Checks every watched radio and calls [notify] once when one goes quiet or runs low (and again if it recovers and fails again). */
    fun checkAlerts(nodes: Collection<MeshNode>, notify: (id: Int, title: String, body: String) -> Unit) {
        for (num in _watched.value) {
            val node = nodes.firstOrNull { it.num == num } ?: continue
            val key: String; val body: String
            when (val s = status(node)) {
                is HealthStatus.Quiet -> { key = "quiet"; body = "Not heard for " + (if (s.minutes < 120) "${s.minutes} minutes" else "${s.minutes / 60} hours") + "." }
                is HealthStatus.LowBattery -> { key = "low"; body = "Battery is down to ${s.percent}%." }
                else -> { lastAlert.remove(num); continue }
            }
            if (lastAlert[num] == key) continue
            lastAlert[num] = key
            notify((num and 0x7FFFFFF).toInt(), node.displayName, body)
        }
        lastAlert.keys.retainAll(_watched.value)
    }

    fun lowestBattery(node: Long): Int? = history(node).mapNotNull { it.battery }.minOrNull()

    private fun save() {
        val f = file ?: return
        runCatching {
            val o = JSONObject()
            _samples.value.forEach { (k, v) -> o.put(k.toString(), JSONArray().apply { v.forEach { s -> put(JSONObject().apply { put("t", s.dateMillis); s.battery?.let { put("b", it) }; s.voltage?.let { put("v", it.toDouble()) } }) } }) }
            f.writeText(o.toString())
        }
    }
}

/** The app-wide store. [init] is called from Mesh.init; before that, readings are kept in memory only. */
object NodeHealth {
    @Volatile private var store: NodeHealthStore = NodeHealthStore(null, null)
    val current: NodeHealthStore get() = store
    fun init(context: Context) {
        val dir = File(context.applicationContext.noBackupFilesDir, "mesh").apply { mkdirs() }
        store = NodeHealthStore(File(dir, "health.json"), context.applicationContext.getSharedPreferences("nodehealth", Context.MODE_PRIVATE))
    }
    fun record(node: Long, battery: Int?, voltage: Float?) = store.record(node, battery, voltage)

    private const val CHANNEL = "watched_radios"

    /** Shows a notification for a watched radio. Needs the notification permission on Android 13 and up; without it nothing shows. */
    fun notify(context: Context, id: Int, title: String, body: String) {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Watched radios", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val n = androidx.core.app.NotificationCompat.Builder(context, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title).setContentText(body).setAutoCancel(true).build()
        runCatching { nm.notify(id, n) }
    }
}
