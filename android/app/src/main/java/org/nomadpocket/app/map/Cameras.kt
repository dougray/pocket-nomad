// Cameras.kt
// Pocket Nomad - Map module
// SPDX-License-Identifier: Apache-2.0
//
// Surveillance cameras that volunteers have mapped in OpenStreetMap (man_made=surveillance, which includes
// the licence-plate readers mapped by the DeFlock project). Downloaded through the same free Overpass
// service as the roads, saved in the same 0.05 degree squares, and used offline: as a map layer and as
// something a route can steer around. OSM is volunteer data and incomplete, so the app always says
// "mapped cameras", never "all cameras". Port of Cameras.swift.

package org.nomadpocket.app.map

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class MappedCamera(val id: Long, val lat: Double, val lon: Double, val alpr: Boolean,
                        val operatorName: String? = null, val direction: Double? = null) {
    val point get() = ShapePoint(lat, lon)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("lat", lat).put("lon", lon).put("alpr", alpr).apply {
        operatorName?.let { put("op", it) }; direction?.let { put("dir", it) }
    }

    companion object {
        fun fromJson(o: JSONObject) = MappedCamera(o.getLong("id"), o.getDouble("lat"), o.getDouble("lon"), o.optBoolean("alpr"),
            if (o.has("op")) o.getString("op") else null, if (o.has("dir")) o.getDouble("dir") else null)
    }
}

object CameraOverpass {
    /** Outdoor and public cameras. Indoor ones are left out: nobody routes around those. */
    fun query(south: Double, west: Double, north: Double, east: Double) =
        "[out:json][timeout:60];node[\"man_made\"=\"surveillance\"][\"surveillance\"!=\"indoor\"]($south,$west,$north,$east);out;"

    fun parse(json: String): List<MappedCamera> {
        val els = runCatching { JSONObject(json).getJSONArray("elements") }.getOrNull() ?: return emptyList()
        val out = ArrayList<MappedCamera>()
        for (i in 0 until els.length()) {
            val e = els.getJSONObject(i)
            if (e.optString("type") != "node" || !e.has("lat") || !e.has("lon")) continue
            val tags = e.optJSONObject("tags") ?: continue
            val type = tags.optString("surveillance:type").lowercase().ifEmpty { "camera" }
            if (type == "guard") continue // a human guard, not a camera
            val op = tags.optString("operator").ifEmpty { tags.optString("manufacturer") }.ifEmpty { null }
            val dir = (tags.optString("camera:direction").ifEmpty { tags.optString("direction") }).toDoubleOrNull()
            out += MappedCamera(e.getLong("id"), Math.round(e.getDouble("lat") * 1e6) / 1e6, Math.round(e.getDouble("lon") * 1e6) / 1e6,
                type == "alpr" || type == "anpr", op, dir)
        }
        return out
    }
}

/** Finds cameras near a road segment. A camera "sees" a road within [REACH] metres. */
class CameraIndex(val cameras: List<MappedCamera>) {
    private val grid = HashMap<Long, MutableList<Int>>()
    init { cameras.forEachIndexed { i, c -> grid.getOrPut(key(c.lat, c.lon)) { ArrayList() }.add(i) } }

    val isEmpty get() = cameras.isEmpty()

    /** Indexes of cameras within reach of the straight segment a to b. */
    fun near(a: ShapePoint, b: ShapePoint): List<Int> {
        if (cameras.isEmpty()) return emptyList()
        val pad = REACH / 111_000 * 1.6
        val la0 = cell(min(a.latitude, b.latitude) - pad, 90.0); val la1 = cell(max(a.latitude, b.latitude) + pad, 90.0)
        val lo0 = cell(min(a.longitude, b.longitude) - pad, 180.0); val lo1 = cell(max(a.longitude, b.longitude) + pad, 180.0)
        if ((la1 - la0 + 1) * (lo1 - lo0 + 1) >= 4000) return emptyList() // absurdly long segment: skip rather than stall
        val hits = ArrayList<Int>()
        for (la in la0..la1) for (lo in lo0..lo1) {
            for (i in grid[la * 1_000_000 + lo] ?: continue) {
                if (RouteGeometry.distance(cameras[i].point, listOf(a, b)) <= REACH) hits += i
            }
        }
        return hits
    }

    /** The distinct cameras a route passes. */
    fun passed(line: List<ShapePoint>): List<MappedCamera> {
        if (line.size < 2) return emptyList()
        val seen = sortedSetOf<Int>()
        for (k in 1 until line.size) seen.addAll(near(line[k - 1], line[k]))
        return seen.map { cameras[it] }
    }

    companion object {
        /** How close a road has to run for the camera to count (a plate reader watches one lane; a dome sees a block). */
        const val REACH = 30.0
        /** Extra routing cost for passing one camera: about a quarter of an hour. Soft, so a long detour is not forced. */
        const val PENALTY_SECONDS = 450.0

        // Cells are 0.001 degrees (about 110 m), so a 30 m reach never spans more than a neighbouring cell.
        private fun cell(v: Double, offset: Double): Long = floor((v + offset) * 1000).toLong()
        private fun key(lat: Double, lon: Double): Long = cell(lat, 90.0) * 1_000_000 + cell(lon, 180.0)
    }
}

/** Cameras saved on the phone, one file per road square. */
class CameraStore(context: Context) {
    private val folder = File(context.filesDir, "cameras")
    data class State(val cellCount: Int, val downloading: Boolean = false, val progress: Float = 0f, val message: String = "", val version: Int = 0)
    private val _state = MutableStateFlow(State(count()))
    val state: StateFlow<State> = _state
    private var cachedIndex: CameraIndex? = null

    private fun count() = folder.listFiles { f -> f.extension == "json" }?.size ?: 0
    val hasCameras get() = _state.value.cellCount > 0
    private fun file(la: Int, lo: Int) = File(folder, "${la}_$lo.json")
    private fun saved(c: Pair<Int, Int>) = file(c.first, c.second).exists()
    fun has(la: Int, lo: Int) = file(la, lo).exists()

    private fun changed(message: String? = null) {
        cachedIndex = null
        _state.value = _state.value.copy(cellCount = count(), version = _state.value.version + 1, message = message ?: _state.value.message)
    }

    /** Fetch one square if it is not saved yet. Returns false when the free service could not be reached. */
    suspend fun ensure(la: Int, lo: Int): Boolean = withContext(Dispatchers.IO) {
        val dest = file(la, lo)
        if (dest.exists()) return@withContext true
        folder.mkdirs()
        for (attempt in 0 until 3) {
            try {
                val c = URL(Overpass.ENDPOINT).openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 90000
                c.setRequestProperty("User-Agent", "PocketNomad/1.0 (+https://pocketnomad.us)")
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                val q = CameraOverpass.query(la / 20.0, lo / 20.0, (la + 1) / 20.0, (lo + 1) / 20.0)
                c.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
                if (c.responseCode != 200) throw java.io.IOException("HTTP ${c.responseCode}")
                val cams = CameraOverpass.parse(c.inputStream.bufferedReader().readText())
                val tmp = File(dest.path + ".part")
                tmp.writeText(JSONArray(cams.map { it.toJson() }).toString())
                tmp.renameTo(dest)
                changed()
                return@withContext true
            } catch (_: Exception) { delay(5000L * (attempt + 1)) }
        }
        false
    }

    private suspend fun fetch(cells: List<Pair<Int, Int>>, working: String, done: (Int) -> String) {
        if (_state.value.downloading) return
        _state.value = _state.value.copy(downloading = true, progress = 0f, message = working)
        var failures = 0
        cells.forEachIndexed { i, c ->
            val had = saved(c)
            if (!ensure(c.first, c.second)) failures++
            if (!had) delay(1000) // be gentle with a free public service
            _state.value = _state.value.copy(progress = (i + 1f) / max(1, cells.size))
        }
        _state.value = _state.value.copy(downloading = false, message = if (failures == 0) done(cells.size) else "$failures squares failed (the free service can be busy). Try again later.")
    }

    /** Fetch cameras for every square that already has saved roads (for people who downloaded roads before cameras existed). */
    suspend fun downloadForSavedRoads(roads: RoadStore) =
        fetch(roads.savedCells(), "Downloading mapped cameras…") { "Saved cameras for $it squares." }

    /** Fetch cameras for the squares around a point (the map's "Get mapped cameras near here"). */
    suspend fun downloadAround(lat: Double, lon: Double, radiusKm: Double) =
        fetch(RoadStore.cells(lat, lon, radiusKm), "Downloading mapped cameras…") { "Saved cameras for $it squares." }

    fun deleteAll() { folder.deleteRecursively(); _state.value = State(0, version = _state.value.version + 1); cachedIndex = null }

    /** Every saved camera (read off the main thread). */
    suspend fun all(): List<MappedCamera> = withContext(Dispatchers.IO) { loadAll() }

    private fun loadAll(): List<MappedCamera> {
        val seen = HashSet<Long>()
        return (folder.listFiles { f -> f.extension == "json" } ?: emptyArray()).flatMap { f ->
            runCatching { JSONArray(f.readText()).let { a -> (0 until a.length()).map { MappedCamera.fromJson(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
        }.filter { seen.add(it.id) }
    }

    /** Every saved camera, indexed and cached until the data changes. */
    @Synchronized
    fun index(): CameraIndex = cachedIndex ?: CameraIndex(loadAll()).also { cachedIndex = it }

    companion object {
        @Volatile private var shared: CameraStore? = null
        fun get(context: Context): CameraStore = shared ?: synchronized(this) { shared ?: CameraStore(context.applicationContext).also { shared = it } }
    }
}
