// Mesh.kt
// Pocket Nomad - Mesh module
// SPDX-License-Identifier: Apache-2.0
//
// Entry point for :app. Call Mesh.init(context) once from Application.onCreate
// (on the main thread) so the remembered radios reconnect at launch, as
// MeshService.shared.start() does on iOS. The map reads Mesh.repository,
// which merges both radios (one Meshtastic, one MeshCore) when two are connected.

package org.nomadpocket.mesh

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.io.File

// Holds only the application context (never an Activity), so no leak.
@SuppressLint("StaticFieldLeak")
object Mesh {
    private var scope: CoroutineScope? = null
    private var _radios: MeshRadios? = null
    private var _coverage: CoverageStore? = null
    private var _drive: DriveMode? = null
    private var _backup: CoverageAutoBackup? = null
    private var _location: MeshLocation? = null
    private var _transports: List<MeshBleTransport> = emptyList()
    internal var appContext: Context? = null
        private set

    val isInitialized: Boolean get() = _radios != null

    /** Both radio slots, scanning, and the merged views (SOS, nodes). */
    val radios: MeshRadios get() = _radios ?: notReady()
    /** For single-radio callers: the first radio in use, else the Meshtastic slot. */
    val service: MeshService get() = radios.inUse.firstOrNull()?.second ?: radios.link(Firmware.MESHTASTIC)
    /** Coverage recordings, pings and private zones. */
    val coverage: CoverageStore get() = _coverage ?: notReady()
    val drive: DriveMode get() = _drive ?: notReady()
    /** Coverage backups: the automatic one to a chosen folder, export and restore. */
    val backup: CoverageAutoBackup get() = _backup ?: notReady()
    val location: MeshLocation get() = _location ?: notReady()

    /** Map data. Exists before init (empty), so it is safe to collect at any time. */
    val repository: MeshRepository = MeshRepository()

    /**
     * MeshCore radios from the downloaded community map, with their settings,
     * for Radio settings' "Match radios near you" and the radio card's hint.
     * :app fills it from its known-radios store; empty until then.
     */
    val nearbyMeshCore = MutableStateFlow(NearbyMeshCore())

    /**
     * :app sets this: downloads the known radios around the phone (needs
     * internet once). Returns a plain-word problem, or null when it worked.
     */
    var downloadNearby: (suspend () -> String?)? = null

    private fun notReady(): Nothing = error("Call Mesh.init(context) from Application.onCreate first.")

    fun init(context: Context) {
        if (isInitialized) return
        val app = context.applicationContext
        appContext = app
        NodeHealth.init(app)
        kotlinx.coroutines.MainScope().launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                if (isInitialized) NodeHealth.current.checkAlerts(radios.sortedNodes.map { it.second }) { id, t, b -> NodeHealth.notify(app, id, t, b) }
            }
        }
        val scope = MainScope()
        this.scope = scope
        val prefs = SharedMeshPrefs(app.getSharedPreferences("mesh", Context.MODE_PRIVATE))
        val location = MeshLocation(app)
        // One transport per radio slot (each its own GATT connection) plus one that only scans.
        val scanner = MeshBleTransport(app)
        val slotTransports = Firmware.entries.associateWith { MeshBleTransport(app) }
        val dir = File(app.filesDir, "mesh")
        val radios = MeshRadios.create(prefs, dir, scope, scanner, { slotTransports.getValue(it) },
            location = { location.currentLocation() }, locationDenied = { !location.hasPermission() })
        val coverage = CoverageStore(prefs, File(dir, "coverage.json"), scope,
            location = { location.fix },
            nodeName = { radios.nodeName(it) },
            useLocation = { if (it) location.begin() else location.end() },
            isOwnRadio = { node, fw -> radios.isOwnRadio(node, fw) })
        val driveLog = DriveLog(File(dir, "drive-log.txt"))
        val backup = CoverageAutoBackup(app, prefs, scope, coverage, drive = { _drive })
        val drive = DriveMode({ radios.inUse }, coverage, prefs, scope, onActiveChanged = {
            if (it) DriveModeService.start(app)
            else {
                DriveModeService.stop(app)
                backup.backUp(CoverageBackup.Reason.DRIVE_STOPPED)
            }
        }, log = driveLog::note)
        _location = location; _transports = listOf(scanner) + slotTransports.values; _radios = radios
        _coverage = coverage; _drive = drive; _backup = backup

        // Both radios feed the coverage scanner at the same time; each MeshHeard carries its firmware.
        radios.links.values.forEach { it.onHeard = { heard -> coverage.record(heard) } }
        radios.start()
        coverage.start()
        drive.resumeIfNeeded()

        scope.launch {
            // Never draw the user's own radios, including one radio as heard by the other (MeshRadios.isOwnRadio).
            // Re-derived from the recordings each time, so older recordings follow today's rules.
            val perLink = radios.links.values.map { link -> combine(link.nodesFlow, link.blockedFlow, link.radioFlow) { _, _, _ -> } }
            // Hiding or showing a radio re-derives both layers.
            combine(combine(perLink) { }, coverage.samplesFlow, radios.hidden.flow) { _, samples, _ ->
                radios.heard(samples.filterNot { coverage.hidden(it) }, location.fix)
            }.collect {
                repository.heardState.value = it
                repository.nodesState.value = it.direct
            }
        }
        scope.launch {
            val perLink = radios.links.values.map { link -> combine(link.radioFlow, link.nodesFlow) { _, _ -> } }
            combine(combine(perLink) { }, radios.hidden.flow) { _, _ -> radios.ownRadios }.collect { repository.ownState.value = it }
        }
        scope.launch {
            // Samples credited to own or hidden radios are left out of the cells, so hiding one redraws them.
            combine(coverage.samplesFlow, coverage.pingsFlow, radios.hidden.flow) { samples, pings, _ ->
                CoverageData(
                    samples.filterNot { coverage.hidden(it) }
                        .map { CoverageSample(it.latitude, it.longitude, it.snr, it.firmware) },
                    pings.map { CoveragePing(it.latitude, it.longitude, it.outcome, it.firmware) },
                )
            }.collect { repository.coverageState.value = it }
        }
        (app as? Application)?.let {
            keepScreenOnDuringDrives(it, scope, drive)
            backUpWhenLeaving(it, backup)
        }
    }

    /** Backs coverage up (when a folder is chosen and something is new) as the app goes to the background. */
    private fun backUpWhenLeaving(app: Application, backup: CoverageAutoBackup) {
        var started = 0
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started++ }
            override fun onActivityStopped(activity: Activity) {
                started = maxOf(0, started - 1)
                if (started == 0 && !activity.isChangingConfigurations) backup.backUp(CoverageBackup.Reason.BACKGROUND)
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    /** Call after the user grants Bluetooth or location permission. */
    fun permissionsChanged() {
        _transports.forEach { it.updateAvailability() }
        _location?.refresh()
    }

    /** Drive mode's "Keep screen on", for whichever activity is showing. */
    private fun keepScreenOnDuringDrives(app: Application, scope: CoroutineScope, drive: DriveMode) {
        var resumed: Activity? = null
        var on = false
        fun apply() {
            val w = resumed?.window ?: return
            if (on) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { resumed = activity; apply() }
            override fun onActivityPaused(activity: Activity) { if (resumed === activity) resumed = null }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        scope.launch {
            combine(drive.stateFlow, drive.keepScreenOnFlow) { s, keep -> s.active && keep }.collect { on = it; apply() }
        }
    }
}

/** What the map shows from the mesh. */
class MeshRepository internal constructor() {
    internal val nodesState = MutableStateFlow<List<MapNode>>(emptyList())
    internal val heardState = MutableStateFlow(HeardRadios())
    internal val coverageState = MutableStateFlow(CoverageData(emptyList(), emptyList()))
    internal val ownState = MutableStateFlow(OwnRadios())

    /**
     * Radios with a position heard directly by either of your radios (the
     * "Heard directly" layer, HeardResolver), excluding your own and blocked
     * ones, most recently heard first. Each carries its network.
     */
    val nodes: StateFlow<List<MapNode>> = nodesState.asStateFlow()
    /** Both radio layers, plus unidentified repeaters (text only) and the coverage-only count. */
    val heard: StateFlow<HeardRadios> = heardState.asStateFlow()
    /** This phone's coverage recordings and drive-test pings from both radios, each tagged with its firmware (opted-out radios left out). */
    val coverage: StateFlow<CoverageData> = coverageState.asStateFlow()
    /** The user's own radios and the ones they hid, so the map can leave them off the community-map layer too. */
    val own: StateFlow<OwnRadios> = ownState.asStateFlow()
}

/** The user's own radios: node numbers on either network, and MeshCore public-key prefixes (lowercase hex). */
data class OwnRadios(val nodeNums: Set<Long> = emptySet(), val meshCoreKeyPrefixes: Set<String> = emptySet())

/** Downloaded MeshCore radios near the phone: one entry per radio, null when its settings are unknown. */
data class NearbyMeshCore(val downloaded: Boolean = false, val params: List<MeshCoreRadioParams?> = emptyList()) {
    val match: NearbyRadioMatch? by lazy { NearbyRadioParams.mostCommon(params) }
}

data class MapNode(
    val num: Long, val name: String, val firmware: Firmware, val latitude: Double, val longitude: Double, val lastHeardMillis: Long?,
    /** A MeshCore repeater or a Meshtastic router/repeater: ringed on the map. */
    val isRepeater: Boolean = false,
)

/** The one-line count of radios heard, for the map legend and Coverage settings. */
object RadiosHeard {
    /** "27 MeshCore repeaters and 3 Meshtastic radios heard"; null when none. */
    fun summary(nodes: List<MapNode>): String? {
        if (nodes.isEmpty()) return null
        val parts = Firmware.entries.flatMap { fw ->
            val mine = nodes.filter { it.firmware == fw }
            val repeaters = mine.count { it.isRepeater }
            val others = mine.size - repeaters
            listOfNotNull(
                repeaters.takeIf { it > 0 }?.let { "$it ${fw.displayName} repeater${if (it == 1) "" else "s"}" },
                others.takeIf { it > 0 }?.let { "$it ${fw.displayName} radio${if (it == 1) "" else "s"}" },
            )
        }.sortedByDescending { it.substringBefore(' ').toInt() }
        val joined = if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        return "$joined heard"
    }
}
enum class Firmware { MESHTASTIC, MESHCORE }
data class CoverageData(val samples: List<CoverageSample>, val pings: List<CoveragePing>)
data class CoverageSample(val latitude: Double, val longitude: Double, val snr: Float?, val firmware: Firmware)
data class CoveragePing(val latitude: Double, val longitude: Double, val outcome: PingOutcome, val firmware: Firmware)
/** Best first: a cell keeps the lowest ordinal it got. */
enum class PingOutcome { REACHED, RELAYED, NONE }

/** The node's network is the one of the radio that heard it. */
internal fun MeshNode.toMapNode(firmware: Firmware): MapNode? {
    val lat = latitude ?: return null
    val lon = longitude ?: return null
    return MapNode(num, displayName, firmware, lat, lon, lastHeardMillis, isRepeater)
}
