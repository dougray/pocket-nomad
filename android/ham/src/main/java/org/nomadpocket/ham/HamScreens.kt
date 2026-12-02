// HamScreens.kt
// Pocket Nomad - Ham module
// SPDX-License-Identifier: Apache-2.0
//
// The Ham screens: home, TNC picker, APRS (stations, messages, bulletins),
// Winlink mail, packet terminal, monitor, settings and reference.
// Port of the iOS Ham views. A small route stack, like MeshScreen.

@file:OptIn(ExperimentalMaterial3Api::class)

package org.nomadpocket.ham

import org.nomadpocket.i18n.tr

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nomadpocket.mesh.ui.MeshCard
import org.nomadpocket.mesh.ui.MeshColors
import org.nomadpocket.mesh.ui.MeshPermissions
import org.nomadpocket.mesh.ui.MeshTheme
import org.nomadpocket.mesh.ui.rememberPermissionRequest
import java.text.DateFormat
import java.util.Date
import org.nomadpocket.i18n.LocalizedUnits

sealed class HamRoute {
    object Tnc : HamRoute()
    object Monitor : HamRoute()
    object Stations : HamRoute()
    data class Station(val id: String) : HamRoute()
    object Messages : HamRoute()
    data class Thread(val peer: String) : HamRoute()
    object Bulletins : HamRoute()
    object Mail : HamRoute()
    data class Folder(val folder: WinlinkFolder) : HamRoute()
    data class Message(val mid: String, val folder: WinlinkFolder) : HamRoute()
    data class Compose(val replyTo: String? = null) : HamRoute()
    object Winlink : HamRoute()
    object Terminal : HamRoute()
    object Settings : HamRoute()
    object Log : HamRoute()
    object Nvis : HamRoute()
    object Reference : HamRoute()
    object Satellites : HamRoute()
}

private fun time(t: Long) = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t))
private fun dateTime(t: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

@Composable
fun HamScreen(modifier: Modifier = Modifier, demo: Boolean = false, satellites: Boolean = false) {
    val context = LocalContext.current
    if (!Ham.isInitialized) Ham.init(context)
    val ham = Ham.service
    val stack = remember { mutableStateListOf<HamRoute>() }
    val open: (HamRoute) -> Unit = { stack.add(it) }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.isNotEmpty(), onBack = back)
    LaunchedEffect(Unit) {
        if (demo) ham.loadDemo()
        if (satellites) stack.add(HamRoute.Satellites)
        if (MeshPermissions.granted(context, MeshPermissions.bluetooth)) ham.reconnectLast()
    }
    MeshTheme {
        when (val r = stack.lastOrNull()) {
            null -> HamHome(open, modifier)
            HamRoute.Tnc -> TncPicker(back)
            HamRoute.Monitor -> MonitorScreen(back)
            HamRoute.Stations -> StationsScreen(back, open)
            is HamRoute.Station -> StationScreen(r.id, back, open)
            HamRoute.Messages -> ConversationsScreen(back, open)
            is HamRoute.Thread -> ThreadScreen(r.peer, back)
            HamRoute.Bulletins -> BulletinsScreen(back)
            HamRoute.Mail -> MailScreen(back, open)
            is HamRoute.Folder -> FolderScreen(r.folder, back, open)
            is HamRoute.Message -> MessageScreen(r.mid, r.folder, back, open)
            is HamRoute.Compose -> ComposeScreen(r.replyTo, back)
            HamRoute.Winlink -> WinlinkScreen(back)
            HamRoute.Terminal -> TerminalScreen(back)
            HamRoute.Settings -> SettingsScreen(back)
            HamRoute.Reference -> ReferenceScreen(back)
            HamRoute.Satellites -> SatellitesScreen(back)
            HamRoute.Log -> QsoLogScreen(back)
            HamRoute.Nvis -> NvisScreen(back)
        }
    }
}

@Composable
private fun HamScaffold(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier,
                        actions: @Composable () -> Unit = {}, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Scaffold(
        modifier = modifier,
        containerColor = MeshColors.background,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, fontWeight = FontWeight.Bold) },
                navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { actions() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MeshColors.background),
            )
        },
    ) { p -> Column(Modifier.padding(p).fillMaxSize()) { content() } }
}

@Composable
private fun Section(title: String? = null, footer: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        title?.let { Text(it.uppercase(), color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) }
        Column(Modifier.fillMaxWidth().background(MeshColors.card, RoundedCornerShape(16.dp)).padding(vertical = 4.dp)) { content() }
        footer?.let { Text(it, color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
    }
}

@Composable
private fun Row(title: String, detail: String? = null, badge: Int = 0, enabled: Boolean = true, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).let { if (onClick != null && enabled) it.clickable(onClick = onClick) else it }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = if (enabled) Color.White else MeshColors.secondary, modifier = Modifier.weight(1f))
        detail?.let { Text(it, color = MeshColors.secondary, fontSize = 14.sp) }
        if (badge > 0) {
            Box(Modifier.padding(start = 8.dp).background(MeshColors.accent, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("$badge", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (onClick != null) Text("  ›", color = MeshColors.secondary)
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, caps: Boolean = false, password: Boolean = false, singleLine: Boolean = true) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = singleLine,
        keyboardOptions = KeyboardOptions(capitalization = if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
}

// MARK: Home

@Composable
private fun HamHome(open: (HamRoute) -> Unit, modifier: Modifier) {
    val ham = Ham.service
    val s = ham.settings
    val context = LocalContext.current
    val request = rememberPermissionRequest { if (it.values.all { g -> g }) open(HamRoute.Tnc) }
    HamScaffold("Ham", null, modifier) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            MeshCard(Modifier.padding(16.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(when (val t = ham.tnc) {
                            is HamService.TncState.Idle -> tr("No TNC connected")
                            is HamService.TncState.Connecting -> tr("Connecting to %s…").format(t.name)
                            is HamService.TncState.Connected -> t.name
                            is HamService.TncState.Failed -> tr("TNC disconnected")
                        }, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(when (val t = ham.tnc) {
                            is HamService.TncState.Idle -> tr("Pair a Bluetooth KISS TNC or radio")
                            is HamService.TncState.Connecting -> tr("Turn on the radio's KISS/TNC mode")
                            is HamService.TncState.Connected -> tr("%d packets heard").format(ham.packetsHeard)
                            is HamService.TncState.Failed -> t.reason
                        }, color = MeshColors.secondary, fontSize = 14.sp)
                    }
                    Button(
                        onClick = {
                            if (ham.tncConnected) ham.disconnect()
                            else if (MeshPermissions.granted(context, MeshPermissions.bluetooth)) open(HamRoute.Tnc)
                            else request(MeshPermissions.bluetooth)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (ham.tncConnected) Color.Gray else MeshColors.accent, contentColor = Color.Black),
                    ) { Text(if (ham.tncConnected) "Disconnect" else "Connect") }
                }
            }
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (s.canTransmit) Icons.Filled.Verified else Icons.Filled.Hearing, null,
                    tint = if (s.canTransmit) MeshColors.ok else MeshColors.secondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (s.canTransmit) "Licensed station ${s.baseCall}: sending is on." else "Listen only. Add your callsign in Station settings to send.",
                    color = if (s.canTransmit) MeshColors.ok else MeshColors.secondary, fontSize = 13.sp)
            }
            ham.notice?.let { n ->
                Section {
                    Text(n, modifier = Modifier.padding(16.dp))
                    TextButton(onClick = { ham.notice = null }, modifier = Modifier.padding(start = 8.dp)) { Text(tr("Dismiss")) }
                }
            }
            Section("APRS") {
                Row(tr("Messages"), badge = ham.unreadTotal) { open(HamRoute.Messages) }
                Row(tr("Stations heard"), ham.stations.size.takeIf { it > 0 }?.toString()) { open(HamRoute.Stations) }
                Row(tr("Bulletins"), ham.bulletins.size.takeIf { it > 0 }?.toString()) { open(HamRoute.Bulletins) }
                if (s.canTransmit) Row(tr("Send my position"), ham.lastBeacon?.let { "last " + time(it) }, enabled = ham.tncConnected) { ham.beacon() }
            }
            Section(tr("Winlink email"), "Email over radio through a Winlink RMS packet gateway. No internet needed on your end.") {
                Row(tr("Mail"), if (ham.outbox.isEmpty()) null else "${ham.outbox.size} to send", ham.unreadMail) { open(HamRoute.Mail) }
                Row(tr("Connect to a gateway"), when (ham.winlink) {
                    is HamService.WinlinkState.Connecting -> "connecting…"; is HamService.WinlinkState.Exchanging -> "exchanging…"
                    is HamService.WinlinkState.Done -> "done"; is HamService.WinlinkState.Failed -> "failed"; else -> null
                }) { open(HamRoute.Winlink) }
            }
            val audioOn by RadioAudioListener.running.collectAsState()
            val audioLevel by RadioAudioListener.level.collectAsState()
            val audioFrames by RadioAudioListener.frames.collectAsState()
            val audioError by RadioAudioListener.error.collectAsState()
            val micRequest = rememberPermissionRequest { if (it.values.all { g -> g }) RadioAudioListener.start(context) }
            Section(tr("Radio audio"), tr("Plug the radio's speaker or headphone output into the phone's headset input with a cable made for it, and turn the radio's volume up until the bar is about half full. Receive only: nothing is sent and no sound is kept.")) {
                Row(tr("Listen to radio audio"), if (audioOn) "${tr("on")}: $audioFrames ${tr("packets")}" else null) {
                    if (audioOn) RadioAudioListener.stop()
                    else if (RadioAudioListener.hasPermission(context)) RadioAudioListener.start(context)
                    else micRequest(arrayOf(android.Manifest.permission.RECORD_AUDIO))
                }
                if (audioOn) androidx.compose.material3.LinearProgressIndicator(progress = { audioLevel.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                val ft8Lines by Ft8Heard.lines.collectAsState()
                if (ft8Lines.isNotEmpty()) {
                    Text("FT8 (${ft8Lines.size})", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    ft8Lines.take(12).forEach { l -> Text("${l.snr} dB  ${l.text}", fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp)) }
                }
                audioError?.let { Text(tr(it), color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            }
            Section(tr("HF")) {
                Row(tr("NVIS planner (short-range HF)")) { open(HamRoute.Nvis) }
            }
            Section(tr("Contacts")) {
                Row(tr("Contact log"), QsoLogStore.get(LocalContext.current).log.size.takeIf { it > 0 }?.toString()) { open(HamRoute.Log) }
            }
            Section(tr("BBS and nodes"), "Connect to a packet BBS, node or another station and type to it.") {
                Row(tr("Packet terminal"), ham.terminalPeer) { open(HamRoute.Terminal) }
            }
            Section {
                Row(tr("Packet monitor"), if (ham.packetsHeard > 0) "${ham.packetsHeard} heard" else null) { open(HamRoute.Monitor) }
                Row(tr("Satellite passes")) { open(HamRoute.Satellites) }
                Row(tr("Frequencies and reference")) { open(HamRoute.Reference) }
                Row(tr("Station settings")) { open(HamRoute.Settings) }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun TncPicker(back: () -> Unit) {
    val ham = Ham.service
    DisposableEffect(Unit) { ham.startScan(); onDispose { ham.stopScan() } }
    HamScaffold("Connect a TNC", back) {
        LazyColumn {
            item {
                Text(tr("Bluetooth LE KISS TNCs (Mobilinkd TNC3/TNC4; BTech UV-Pro, Vero VR-N76, Radioddity GA-5WB with KISS TNC turned on) appear as they're found. Classic-Bluetooth TNCs such as the Kenwood TH-D74/D75 show here once paired in Android's Bluetooth settings."),
                    color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Show all Bluetooth devices"))
                        Text(tr("If your radio isn't listed: tries any serial service it offers; the monitor lists what it found."), color = MeshColors.secondary, fontSize = 12.sp)
                    }
                    Switch(ham.showAllDevices, { ham.showAllDevices = it; ham.startScan() })
                }
            }
            if (ham.devices.isEmpty()) item { Text(tr("Looking for TNCs…"), modifier = Modifier.padding(16.dp)) }
            items(ham.devices, key = { it.address }) { d ->
                Row(d.name, if (d.classic) "classic (paired)" else if (d.rssi != 0) "${d.rssi} dBm" else null) { ham.connect(d); back() }
            }
        }
    }
}

// MARK: Monitor and APRS

@Composable
private fun MonitorScreen(back: () -> Unit) {
    val ham = Ham.service
    var filter by rememberSaveable { mutableStateOf(0) }
    HamScaffold("Monitor", back, actions = { TextButton(onClick = { ham.clearMonitor() }) { Text(tr("Clear")) } }) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            listOf("All", "APRS", "Mine").forEachIndexed { i, l ->
                SegmentedButton(selected = filter == i, onClick = { filter = i }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
            }
        }
        val rows = ham.monitor.reversed().filter { when (filter) { 1 -> it.kind != null; 2 -> it.outgoing; else -> true } }
        LazyColumn(Modifier.fillMaxSize()) {
            if (rows.isEmpty()) item {
                Text(if (ham.tncConnected) "Listening. Packets show here as the radio hears them." else "Connect a TNC to start listening.",
                    color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
            }
            items(rows, key = { it.id }) { e ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(time(e.time) + (if (e.outgoing) "  SENT" else "") + (e.kind?.let { "  " + it.name.lowercase() } ?: ""),
                        color = if (e.outgoing) MeshColors.accent else MeshColors.secondary, fontSize = 11.sp)
                    Text(e.line, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                }
            }
        }
    }
}

private fun stationSubtitle(s: HamStation) =
    listOfNotNull(s.weather, s.micEStatus, s.comment.ifEmpty { null }, s.status.ifEmpty { null }).joinToString(" · ")

private fun distance(s: HamStation, me: Pair<Double, Double>?): String? {
    if (me == null || s.latitude == null || s.longitude == null) return null
    val mi = HamGeo.distanceKm(me.first, me.second, s.latitude, s.longitude) * 0.621371
    val dir = LocalizedUnits.compass(listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((HamGeo.bearing(me.first, me.second, s.latitude, s.longitude) + 22.5) / 45).toInt() % 8])
    return if (mi < 10) "%.1f mi %s".format(mi, dir) else "%.0f mi %s".format(mi, dir)
}

@Composable
private fun StationsScreen(back: () -> Unit, open: (HamRoute) -> Unit) {
    val ham = Ham.service
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { ham.refreshPosition() }
    HamScaffold("Stations", back, actions = { TextButton(onClick = { ham.forgetStations() }) { Text(tr("Forget all")) } }) {
        Field(search, { search = it }, "Callsign", caps = true)
        LazyColumn {
            val list = ham.stations.filter { search.isEmpty() || it.id.contains(search, true) }
            if (list.isEmpty()) item { Text(tr("APRS stations, objects and weather reports appear here as they're heard."), color = MeshColors.secondary, modifier = Modifier.padding(16.dp)) }
            items(list, key = { it.id }) { s ->
                Row(Modifier.fillMaxWidth().clickable { open(HamRoute.Station(s.id)) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(s.id, fontWeight = FontWeight.Bold)
                            if (s.emergency) Text("  EMERGENCY", color = MeshColors.danger, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Text(stationSubtitle(s), color = MeshColors.secondary, fontSize = 14.sp, maxLines = 2)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        distance(s, ham.myPosition)?.let { Text(it, fontSize = 14.sp) }
                        Text(time(s.lastHeard), color = MeshColors.secondary, fontSize = 11.sp)
                    }
                }
                HorizontalDivider(color = MeshColors.card)
            }
        }
    }
}

@Composable
private fun StationScreen(id: String, back: () -> Unit, open: (HamRoute) -> Unit) {
    val ham = Ham.service
    val s = ham.stations.firstOrNull { it.id == id }
    HamScaffold(id, back) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (s == null) { Text(tr("Not heard yet."), modifier = Modifier.padding(16.dp)); return@Column }
            Section(tr("Details")) {
                @Composable fun kv(k: String, v: String) = Row(k, v)
                if (s.latitude != null && s.longitude != null) {
                    kv("Position", "%.5f, %.5f".format(s.latitude, s.longitude))
                    kv("Grid", HamGeo.maidenhead(s.latitude, s.longitude))
                }
                distance(s, ham.myPosition)?.let { kv("From you", it) }
                s.speedKnots?.takeIf { it > 0 }?.let { kv("Speed", "%.0f mph".format(it * 1.15078)) }
                s.courseDegrees?.let { kv("Course", "$it°") }
                s.altitudeFeet?.let { kv("Altitude", "%.0f ft".format(it)) }
                s.weather?.let { kv("Weather", it) }
                s.micEStatus?.let { kv("Status", it) }
                if (s.comment.isNotEmpty()) kv("Comment", s.comment)
                if (s.status.isNotEmpty()) kv("Status text", s.status)
                kv("Heard via", if (s.path.isEmpty()) "direct" else s.path.joinToString(", "))
                kv("Packets", s.packets.toString())
                kv("First heard", dateTime(s.firstHeard))
            }
            // Star and Go to come from the app (the Map module), through this hook.
            val place = HamPlaceHook.content
            if (place != null && s.latitude != null && s.longitude != null) {
                Section { Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { place(s.id, s.latitude, s.longitude) } }
            }
            if (!s.isObject) Section { Row("Message ${s.source}") { open(HamRoute.Thread(s.source)) } }
        }
    }
}

/** Lets the app show its own star / Go to / route buttons for a heard station (the ham module cannot see the Map module). */
object HamPlaceHook {
    var content: (@Composable (name: String, latitude: Double, longitude: Double) -> Unit)? = null
}

@Composable
private fun ConversationsScreen(back: () -> Unit, open: (HamRoute) -> Unit) {
    val ham = Ham.service
    var newPeer by remember { mutableStateOf<String?>(null) }
    HamScaffold("APRS messages", back, actions = {
        if (ham.settings.canTransmit) IconButton(onClick = { newPeer = "" }) { Icon(Icons.Filled.Edit, "New message") }
    }) {
        LazyColumn {
            if (ham.conversations.isEmpty()) item {
                Text(tr("APRS messages to and from your callsign appear here. Anyone in range (or through a digipeater or iGate) can reach you."),
                    color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
            }
            items(ham.conversations, key = { it.first }) { (peer, last) ->
                Row(peer, null, ham.unread[peer] ?: 0) { open(HamRoute.Thread(peer)) }
                Text(last.text, color = MeshColors.secondary, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            }
        }
    }
    newPeer?.let { p ->
        AlertDialog(onDismissRequest = { newPeer = null }, title = { Text(tr("New message")) },
            text = { OutlinedTextField(p, { newPeer = it.uppercase() }, label = { Text(tr("Callsign, e.g. KF0XYZ-7")) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { newPeer = null; if (p.isNotBlank()) open(HamRoute.Thread(p.trim())) }) { Text(tr("Write")) } },
            dismissButton = { TextButton(onClick = { newPeer = null }) { Text(tr("Cancel")) } })
    }
}

@Composable
private fun ThreadScreen(peer: String, back: () -> Unit) {
    val ham = Ham.service
    var draft by rememberSaveable { mutableStateOf("") }
    val msgs = ham.chats.filter { it.peer == peer }
    val list = rememberLazyListState()
    LaunchedEffect(peer) { ham.markPeerRead(peer) }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size - 1) }
    HamScaffold(peer, back) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(msgs, key = { it.id }) { c ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalAlignment = if (c.outgoing) Alignment.End else Alignment.Start) {
                    Text(c.text, color = if (c.outgoing) Color.Black else Color.White,
                        modifier = Modifier.background(if (c.outgoing) MeshColors.accent else MeshColors.card, RoundedCornerShape(14.dp)).padding(10.dp))
                    Text(time(c.time) + when (c.status) {
                        AprsChat.Status.SENDING -> " · sending (try ${c.tries} of 5)"; AprsChat.Status.ACKED -> " · delivered"
                        AprsChat.Status.FAILED -> " · no acknowledgement"; AprsChat.Status.REJECTED -> " · rejected"; else -> ""
                    }, color = if (c.status == AprsChat.Status.FAILED) MeshColors.danger else MeshColors.secondary, fontSize = 11.sp)
                }
            }
        }
        if (ham.settings.canTransmit) {
            Row(Modifier.fillMaxWidth().imePadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(draft, { draft = it }, placeholder = { Text(tr("Message (67 characters per packet)")) }, modifier = Modifier.weight(1f))
                IconButton(onClick = { ham.sendMessage(peer, draft); draft = "" }, enabled = draft.isNotBlank() && ham.tncConnected) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = MeshColors.accent)
                }
            }
        } else Text(tr("Listen only: add your callsign in Station settings to reply."), color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun BulletinsScreen(back: () -> Unit) {
    val ham = Ham.service
    HamScaffold("Bulletins", back) {
        LazyColumn {
            if (ham.bulletins.isEmpty()) item {
                Text(tr("Bulletins (BLN) and announcements heard on APRS: nets, weather alerts, emergency information."),
                    color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
            }
            items(ham.bulletins, key = { it.id }) { b ->
                Column(Modifier.padding(16.dp)) {
                    Text("${b.source}  ${b.addressee}  ${time(b.time)}", color = MeshColors.secondary, fontSize = 12.sp)
                    Text(b.text)
                }
            }
        }
    }
}

// MARK: Winlink

@Composable
private fun MailScreen(back: () -> Unit, open: (HamRoute) -> Unit) {
    val ham = Ham.service
    HamScaffold("Winlink mail", back, actions = {
        if (ham.settings.callsignValid) IconButton(onClick = { open(HamRoute.Compose()) }) { Icon(Icons.Filled.Edit, "New message") }
    }) {
        Section(footer = "Messages wait in the Outbox until you connect. Your address is ${if (ham.settings.callsignValid) ham.settings.baseCall else "YOURCALL"}@winlink.org.") {
            for (f in WinlinkFolder.entries) Row(f.title, ham.messages(f).size.toString()) { open(HamRoute.Folder(f)) }
            Row(tr("Connect to a gateway to send and receive")) { open(HamRoute.Winlink) }
        }
    }
}

@Composable
private fun FolderScreen(folder: WinlinkFolder, back: () -> Unit, open: (HamRoute) -> Unit) {
    val ham = Ham.service
    HamScaffold(folder.title, back) {
        val msgs = ham.messages(folder)
        LazyColumn {
            if (msgs.isEmpty()) item { Text(tr("Nothing here."), color = MeshColors.secondary, modifier = Modifier.padding(16.dp)) }
            items(msgs, key = { it.mid }) { m ->
                Column(Modifier.fillMaxWidth().clickable { open(HamRoute.Message(m.mid, folder)) }.padding(16.dp)) {
                    Row {
                        if (folder == WinlinkFolder.INBOX && m.mid !in ham.readMids) Box(Modifier.padding(top = 6.dp, end = 6.dp).size(8.dp).background(MeshColors.accent, CircleShape))
                        Text(if (folder == WinlinkFolder.INBOX) WinlinkMessage.displayAddress(m.from) else m.to.joinToString(", ") { WinlinkMessage.displayAddress(it) },
                            fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(dateTime(m.dateMillis), color = MeshColors.secondary, fontSize = 12.sp)
                    }
                    Text(m.subject, maxLines = 1)
                    Text(m.body, color = MeshColors.secondary, fontSize = 14.sp, maxLines = 2)
                }
                HorizontalDivider(color = MeshColors.card)
            }
        }
    }
}

@Composable
private fun MessageScreen(mid: String, folder: WinlinkFolder, back: () -> Unit, open: (HamRoute) -> Unit) {
    val ham = Ham.service
    val m = ham.messages(folder).firstOrNull { it.mid == mid }
    LaunchedEffect(mid) { if (folder == WinlinkFolder.INBOX) ham.markRead(mid) }
    HamScaffold(folder.title, back, actions = {
        if (m != null && folder == WinlinkFolder.INBOX && ham.settings.callsignValid) TextButton(onClick = { open(HamRoute.Compose(mid)) }) { Text(tr("Reply")) }
        if (m != null) TextButton(onClick = { ham.delete(m, folder); back() }) { Text(tr("Delete")) }
    }) {
        if (m == null) return@HamScaffold
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(m.subject, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("From: " + WinlinkMessage.displayAddress(m.from), color = MeshColors.secondary)
            Text("To: " + m.to.joinToString(", ") { WinlinkMessage.displayAddress(it) }, color = MeshColors.secondary)
            if (m.cc.isNotEmpty()) Text("Cc: " + m.cc.joinToString(", ") { WinlinkMessage.displayAddress(it) }, color = MeshColors.secondary)
            Text(dateTime(m.dateMillis), color = MeshColors.secondary)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text(m.body)
            for (a in m.attachments) Text("📎 ${a.name} (${a.data.size} bytes)", color = MeshColors.accent, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ComposeScreen(replyTo: String?, back: () -> Unit) {
    val ham = Ham.service
    val r = replyTo?.let { id -> ham.inbox.firstOrNull { it.mid == id } }
    var to by rememberSaveable { mutableStateOf(r?.let { WinlinkMessage.displayAddress(it.from) } ?: "") }
    var cc by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf(r?.let { if (it.subject.lowercase().startsWith("re:")) it.subject else "Re: " + it.subject } ?: "") }
    var body by rememberSaveable { mutableStateOf(r?.let { "\n\n--- ${WinlinkMessage.displayAddress(it.from)} wrote:\n" + it.body } ?: "") }
    fun split(s: String) = s.split(',', ';', ' ').filter { it.isNotBlank() }
    HamScaffold(if (r == null) "New message" else "Reply", back, actions = {
        TextButton(enabled = to.isNotBlank() && subject.isNotBlank(), onClick = { if (ham.compose(split(to), split(cc), subject, body)) back() }) { Text(tr("Outbox")) }
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
            Field(to, { to = it }, "To: callsign or email")
            Field(cc, { cc = it }, "Cc (optional)")
            Field(subject, { subject = it }, "Subject")
            OutlinedTextField(body, { body = it }, label = { Text(tr("Message")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(12.dp))
            Text(tr("Separate addresses with commas. Keep it short: packet is slow. No encryption or business use on amateur radio."),
                color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun WinlinkScreen(back: () -> Unit) {
    val ham = Ham.service
    val s = ham.settings
    var call by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    HamScaffold("Winlink gateway", back) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(tr("Session"), "${ham.outbox.size} message(s) in the Outbox." + if (s.hasWinlinkPassword) "" else " No Winlink password set: gateways that ask for it will refuse the login.") {
                Column(Modifier.padding(16.dp)) {
                    when (val w = ham.winlink) {
                        is HamService.WinlinkState.Idle -> Text(tr("Choose a gateway below."), color = MeshColors.secondary)
                        is HamService.WinlinkState.Connecting -> Text("Connecting to ${w.gw}…")
                        is HamService.WinlinkState.Exchanging -> {
                            Text("Exchanging mail with ${w.gw}")
                            ham.winlinkProgress?.let { p -> if (p.third > 0) { Text(p.first, fontSize = 12.sp); LinearProgressIndicator(progress = { p.second.toFloat() / p.third }, Modifier.fillMaxWidth()) } }
                        }
                        is HamService.WinlinkState.Done -> Text(w.summary, color = MeshColors.ok)
                        is HamService.WinlinkState.Failed -> Text(w.reason, color = MeshColors.danger)
                    }
                    if (ham.winlink.busy) OutlinedButton(onClick = { ham.abortWinlink() }) { Text(tr("Stop")) }
                }
            }
            Section(tr("Gateways"), "Find packet RMS gateways near you at winlink.org/RMSChannels (save the list before you need it). Tune the radio to the gateway's frequency first.") {
                for (g in s.gateways) {
                    Row(g.call, listOf(if (g.path.isEmpty()) "direct" else "via " + g.path, g.note).filter { it.isNotEmpty() }.joinToString(" · "),
                        enabled = !ham.winlink.busy && ham.tncConnected && s.canTransmit) { ham.connectWinlink(g) }
                }
                if (s.gateways.isNotEmpty()) TextButton(onClick = { s.gateways = emptyList(); s.save() }, modifier = Modifier.padding(start = 8.dp)) { Text(tr("Remove all gateways")) }
            }
            Section(tr("Add a gateway")) {
                Field(call, { call = it.uppercase() }, "Gateway callsign, e.g. KF0RMS-10", caps = true)
                Field(path, { path = it.uppercase() }, "Path (optional)", caps = true)
                Field(note, { note = it }, "Note, e.g. 145.010 MHz")
                TextButton(enabled = Ax25Address.parse(call) != null && Ax25Path.parse(path) != null, onClick = {
                    s.gateways = s.gateways + HamSavedStation(call = call, path = path, note = note); s.save(); call = ""; path = ""; note = ""
                }, modifier = Modifier.padding(start = 8.dp)) { Text(tr("Save gateway")) }
            }
            if (ham.winlinkLog.isNotEmpty()) Section(tr("Session log")) {
                Text(ham.winlinkLog.takeLast(60).joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

// MARK: Terminal

@Composable
private fun TerminalScreen(back: () -> Unit) {
    val ham = Ham.service
    val s = ham.settings
    var call by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf("") }
    var line by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(ham.terminalText.length) { scroll.animateScrollTo(scroll.maxValue) }
    HamScaffold(ham.terminalPeer ?: "Terminal", back, actions = {
        if (ham.terminalState == Ax25Link.State.CONNECTED || ham.terminalState == Ax25Link.State.CONNECTING) TextButton(onClick = { ham.disconnectTerminal() }) { Text(tr("Disconnect")) }
        TextButton(onClick = { ham.clearTerminal() }) { Text(tr("Clear")) }
    }) {
        if (ham.terminalState == Ax25Link.State.DISCONNECTED) {
            if (!s.canTransmit) Text(tr("Listen only: connecting transmits, so it needs your callsign and licence in Station settings."), color = MeshColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            Row {
                Box(Modifier.weight(1f)) { Field(call, { call = it.uppercase() }, "Callsign, e.g. KF0BBS-1", caps = true) }
                Box(Modifier.weight(1f)) { Field(path, { path = it.uppercase() }, "via (optional)", caps = true) }
            }
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = Ax25Address.parse(call) != null && ham.tncConnected && s.canTransmit, onClick = { ham.connectTerminal(call, path) },
                    colors = ButtonDefaults.buttonColors(containerColor = MeshColors.accent, contentColor = Color.Black)) { Text(tr("Connect")) }
                if (Ax25Address.parse(call) != null) TextButton(onClick = { s.nodes = s.nodes + HamSavedStation(call = call, path = path); s.save() }) { Text(tr("Save")) }
            }
            if (s.nodes.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                for (n in s.nodes) OutlinedButton(onClick = { call = n.call; path = n.path }, modifier = Modifier.padding(end = 6.dp)) {
                    Text(if (n.path.isEmpty()) n.call else "${n.call} via ${n.path}")
                }
            }
        }
        Text(ham.terminalText.ifEmpty { "Not connected." }, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0xFF0A0A0C)).verticalScroll(scroll).padding(10.dp))
        if (ham.terminalState == Ax25Link.State.CONNECTED) {
            Row(Modifier.imePadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(line, { line = it }, singleLine = true, placeholder = { Text(tr("Command")) }, modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { ham.sendTerminal(line); line = "" }))
                TextButton(onClick = { ham.sendTerminal(line); line = "" }) { Text(tr("Send")) }
            }
        }
    }
}

// MARK: Settings and reference

@Composable
private fun SettingsScreen(back: () -> Unit) {
    val ham = Ham.service
    val s = ham.settings
    var password by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { s.save() } }
    @Composable fun toggle(label: String, value: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) =
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f)); Switch(value, set, enabled = enabled)
        }
    @Composable fun stepper(label: String, value: Int, range: IntRange, step: Int, show: (Int) -> String, set: (Int) -> Unit) =
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$label ${show(value)}", Modifier.weight(1f))
            TextButton(onClick = { set((value - step).coerceIn(range)) }) { Text("−") }
            TextButton(onClick = { set((value + step).coerceIn(range)) }) { Text("+") }
        }
    HamScaffold("Station settings", back) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
            Section(tr("Licence"), "Listen only (no callsign) still decodes everything the radio hears: APRS stations, messages, bulletins, weather and the packet monitor. It never transmits.") {
                Text(tr("Sending on amateur radio bands needs an amateur radio licence. In the US that's an FCC licence, and the callsign is how you prove it. Winlink also needs a free account created with that callsign. Pocket Nomad doesn't check your licence: you are responsible for what your station sends."),
                    color = MeshColors.warn, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                Field(s.callsign, { s.callsign = it.uppercase(); if (!s.callsignValid) s.licensed = false }, "Callsign, e.g. KF0ABC", caps = true)
                if (s.callsign.isNotEmpty() && !s.callsignValid) Text(tr("That doesn't look like an amateur callsign."), color = MeshColors.danger, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp))
                toggle("I hold an amateur radio licence for this callsign", s.licensed, s.callsignValid) { s.licensed = it }
                Row(tr("Mode"), if (s.canTransmit) "Licensed: sending on" else "Listen only")
            }
            Section(tr("Winlink"), "The password is encrypted on this phone and only used to answer the gateway's login challenge; it is never sent in the clear.") {
                Field(password, { password = it }, if (s.hasWinlinkPassword) "Password saved (type to change)" else "Winlink password", password = true)
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TextButton(enabled = password.isNotEmpty(), onClick = { s.winlinkPassword = password; password = "" }) { Text(tr("Save password")) }
                    if (s.hasWinlinkPassword) TextButton(onClick = { s.winlinkPassword = null }) { Text(tr("Remove"), color = MeshColors.danger) }
                }
            }
            Section("APRS", "Path WIDE1-1,WIDE2-1 suits most areas; WIDE2-1 in busy cities; ARISS reaches the space station on 145.825 MHz. Position beacons share your location with everyone listening, and APRS-IS puts them on public websites.") {
                stepper("APRS SSID", s.aprsSsid, 0..15, 1, { "-$it" + mapOf(0 to " home", 7 to " handheld", 9 to " car", 5 to " phone", 13 to " weather")[it].orEmpty() }) { s.aprsSsid = it }
                val symbols = listOf("/[" to "Person", "/>" to "Car", "/b" to "Bicycle", "/-" to "House", "/;" to "Campsite", "/k" to "Truck", "/s" to "Boat", "/+" to "Red Cross", "\\!" to "Emergency")
                val si = symbols.indexOfFirst { it.first == s.symbol }.coerceAtLeast(0)
                stepper("Symbol", si, symbols.indices, 1, { symbols[it].second }) { s.symbol = symbols[it].first }
                Field(s.aprsPath, { s.aprsPath = it.uppercase() }, "Path", caps = true)
                Field(s.beaconComment, { s.beaconComment = it }, "Beacon comment")
                val intervals = listOf(0, 10, 20, 30, 60)
                stepper("Send position", intervals.indexOf(s.beaconMinutes).coerceAtLeast(0), intervals.indices, 1,
                    { if (intervals[it] == 0) "when I tap" else "every ${intervals[it]} min" }) { s.beaconMinutes = intervals[it] }
                toggle("Acknowledge messages to me", s.autoAck) { s.autoAck = it }
            }
            Section(footer = tr("Lets another station connect to your callsign and chat in the packet terminal.")) {
                toggle("Accept incoming connections", s.acceptIncoming) { s.acceptIncoming = it }
            }
            Section(tr("TNC and link (advanced)")) {
                stepper("TX delay", s.txDelay, 5..100, 5, { "${it * 10} ms" }) { s.txDelay = it }
                stepper("Persistence", s.persistence, 0..255, 16, { "$it" }) { s.persistence = it }
                stepper("Slot time", s.slotTime, 1..50, 1, { "${it * 10} ms" }) { s.slotTime = it }
                stepper("Window", s.window, 1..7, 1, { "$it frames" }) { s.window = it }
                stepper("Packet length", s.paclen, 32..256, 32, { "$it bytes" }) { s.paclen = it }
            }
            Section(footer = tr("Stations, APRS messages, bulletins and Winlink mail are stored only on this phone and are not backed up.")) {
                Row(tr("Delete all ham data on this phone")) { confirmDelete = true }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text(tr("Delete all stations, messages and mail?")) },
        confirmButton = { TextButton(onClick = { ham.deleteAllData(); confirmDelete = false }) { Text(tr("Delete"), color = MeshColors.danger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel")) } })
}

@Composable
private fun ReferenceScreen(back: () -> Unit) {
    val freqs = listOf(
        "144.390 MHz" to "APRS, North America", "144.800 MHz" to "APRS, Europe and Africa", "145.175 MHz" to "APRS, Australia",
        "145.825 MHz" to "Space station (ISS) packet digipeater, path ARISS", "145.010–145.090 MHz" to "Common 1200-baud packet, BBS and Winlink (US)",
        "146.520 MHz" to "2 m FM national simplex calling (US)", "446.000 MHz" to "70 cm FM national simplex calling (US)",
        "52.525 MHz" to "6 m FM simplex calling (US)", "14.300 MHz USB" to "Maritime Mobile Service Net (HF)", "14.325 MHz USB" to "Hurricane Watch Net (HF, when active)",
    )
    val q = listOf("QTH" to "Location", "QSL" to "I confirm / received", "QRZ" to "Who is calling me?", "QSY" to "Change frequency",
        "QRM" to "Interference from other stations", "QRN" to "Static / natural noise", "QRT" to "Stopping / closing down",
        "QRX" to "Wait / stand by", "QSO" to "A contact", "QRP" to "Low power")
    HamScaffold("Reference", back) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(tr("Frequencies"), "Local repeaters, nets and Winlink gateways vary: write yours down before an emergency. Band plans differ by country.") {
                for ((f, d) in freqs) Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { Text(f, fontWeight = FontWeight.Bold); Text(d, color = MeshColors.secondary, fontSize = 14.sp) }
            }
            Section(tr("JS8Call dial frequencies"), "JS8 sends free-text messages that relay between stations, even with 5 watts. The same dial frequencies are shared by everyone, so you can find each other.") {
                for ((f, b) in listOf("1.842" to "160 m", "3.578" to "80 m", "7.078" to "40 m", "10.130" to "30 m", "14.078" to "20 m", "18.104" to "17 m", "21.078" to "15 m", "28.078" to "10 m")) Row("$f MHz USB", "JS8Call, $b")
            }
            Section(tr("FT8 dial frequencies")) {
                for ((f, b) in listOf("1.840" to "160 m", "3.573" to "80 m", "5.357" to "60 m", "7.074" to "40 m", "10.136" to "30 m", "14.074" to "20 m", "18.100" to "17 m", "21.074" to "15 m", "28.074" to "10 m", "50.313" to "6 m")) Row("$f MHz USB", "FT8, $b")
            }
            Section(tr("NVIS: short-range HF")) { Text(tr("NVIS (short-range HF, about 0 to 300 miles) works best on 80 m or 40 m by day and 160 m or 80 m at night, with a horizontal wire hung low, a tenth to a quarter of a wavelength above ground. The NVIS planner (Ham tab) guesses the best band from the sun and the solar flux. 5 watts is enough for weak-signal digital modes such as JS8 and FT8."), modifier = Modifier.padding(16.dp)) }
            Section(tr("NOAA Weather Radio"), "Receive only; most handhelds hear this band. The Conditions screen (Survive tab) lists the nearest transmitters once you've updated it.") {
                for ((f, ch) in listOf("162.400" to "WX2", "162.425" to "WX4", "162.450" to "WX5", "162.475" to "WX3", "162.500" to "WX6", "162.525" to "WX7", "162.550" to "WX1"))
                    Row("$f MHz", "Channel $ch")
            }
            Section(tr("Getting on the air (US)")) {
                Text("The entry-level Technician licence covers every amateur band above 50 MHz, which includes 2 m and 70 cm where APRS and packet live. The exam is 35 multiple-choice questions, no Morse code, run by volunteer examiners; the FCC charges a small fee.\n\nIdentify with your callsign at least every 10 minutes during a contact and at the end. No encryption, no business traffic, no music.",
                    modifier = Modifier.padding(16.dp))
            }
            Section(tr("Q codes")) { for ((k, v) in q) Row(k, v) }
            Section(tr("Prosigns and shorthand")) {
                Row("CQ", "Calling anyone"); Row("DE", "From"); Row("73", "Best regards"); Row(tr("K / over"), "Your turn")
                Row(tr("SK / clear"), "End of contact"); Row(tr("Mayday"), "Life at risk: others stand by")
            }
            Section(tr("Phonetic alphabet")) {
                Text("Alfa · Bravo · Charlie · Delta · Echo · Foxtrot · Golf · Hotel · India · Juliett · Kilo · Lima · Mike · November · Oscar · Papa · Quebec · Romeo · Sierra · Tango · Uniform · Victor · Whiskey · X-ray · Yankee · Zulu",
                    modifier = Modifier.padding(16.dp))
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}


// MARK: Satellite passes

@Composable
private fun SatellitesScreen(back: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { SatelliteStore.init(context) }
    val s by SatelliteStore.state.collectAsState()
    val scope = rememberCoroutineScope()
    var search by rememberSaveable { mutableStateOf("") }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val askLocation = rememberPermissionRequest { scope.launch { SatelliteStore.updateObserver(); SatelliteStore.computePasses() } }
    suspend fun update() { SatelliteStore.refresh(); SatelliteStore.updateObserver(); SatelliteStore.computePasses() }
    LaunchedEffect(Unit) {
        SatelliteStore.updateObserver()
        if (SatelliteStore.state.value.satellites.isEmpty()) SatelliteStore.refresh()
        SatelliteStore.computePasses()
    }
    val now = System.currentTimeMillis()
    val dateFmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

    @Composable fun passRow(p: SatellitePass) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                val overhead = p.inProgress || p.startMillis <= now
                Text(if (overhead) tr("overhead now") else SatelliteMath.fill(tr("in %@"), SatelliteMath.countdown((p.startMillis - now) / 1000.0)), fontWeight = FontWeight.SemiBold,
                    color = if (overhead) MeshColors.ok else MeshColors.accent)
            }
            Text(SatelliteMath.fill(tr("%@ · %@ min · peaks %@°"), dateFmt.format(Date(p.startMillis)), "${(p.durationSeconds / 60).toInt()}", "${Math.round(p.maxElevation)}"), fontSize = 14.sp)
            Text(SatelliteMath.describe(p), fontSize = 12.sp, color = MeshColors.secondary)
        }
    }

    HamScaffold(tr("Satellite passes"), back) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (s.updating) tr("Updating…") else (s.fetchedAtMillis?.let { SatelliteMath.fill(tr("Orbit data %@"), SatelliteMath.age(it, now)) } ?: tr("No orbit data yet")), fontWeight = FontWeight.Bold)
                        val days = SatelliteStore.orbitAgeDays(s)
                        if (days != null && days > 10) Text(SatelliteMath.fill(tr("Over %@ days old: passes may be off by minutes. Update when you can."), "${days.toInt()}"), fontSize = 12.sp, color = MeshColors.warn)
                        else Text(tr("Needs a connection once; then it works with no signal."), fontSize = 12.sp, color = MeshColors.secondary)
                    }
                    Button(onClick = { scope.launch { update() } }, enabled = !s.updating,
                        colors = ButtonDefaults.buttonColors(containerColor = MeshColors.accent, contentColor = Color.Black)) { Text(tr("Update")) }
                }
                s.error?.let { Text(it, color = MeshColors.warn, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp)) }
                if (s.observer == null && s.satellites.isNotEmpty()) {
                    TextButton(onClick = { askLocation(org.nomadpocket.mesh.ui.MeshPermissions.location) }) { Text(tr("Allow location to work out passes where you are")) }
                }
            }
            if (s.iss != null) Section(tr("International Space Station")) {
                val next = s.passes.firstOrNull { it.noradId == SatelliteStore.ISS_ID }
                if (next != null) passRow(next)
                else if (SatelliteStore.ISS_ID in s.favorites) Text(if (s.computing) tr("Working it out…") else tr("No passes above 10° in the next 48 hours."), color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
                else TextButton(onClick = { SatelliteStore.toggleFavorite(SatelliteStore.ISS_ID); scope.launch { SatelliteStore.computePasses() } }) { Text(tr("Follow the space station")) }
                Column(Modifier.padding(16.dp)) {
                    Text(tr("Ham radio on the ISS"), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(tr("Packet and APRS digipeater: 145.825 MHz FM, path ARISS, 1200 baud. Voice contacts and school events: 145.800 MHz FM down. Tune a few kHz higher as it rises and lower as it sets (Doppler). Crew activities often switch the radio off."),
                        fontSize = 12.sp, color = MeshColors.secondary)
                }
            }
            Section(tr("Next passes")) {
                if (s.favorites.isEmpty()) Text(tr("Star satellites below to follow them."), color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
                else if (s.passes.isEmpty()) Text(if (s.computing) tr("Working it out…") else tr("No passes above 10° in the next 48 hours."), color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
                s.passes.take(20).forEach { passRow(it); HorizontalDivider(color = MeshColors.card) }
            }
            Section(footer = tr("Satellites in very high orbits (a day or more per orbit) aren't included.")) {
                Row(SatelliteMath.fill(tr("All satellites (%@)"), "${s.satellites.size}"), if (showAll) tr("hide") else tr("show")) { showAll = !showAll }
                if (showAll) {
                    Field(search, { search = it }, "Search")
                    s.satellites.filter { search.isEmpty() || it.name.contains(search, true) }.forEach { sat ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(sat.name, Modifier.weight(1f), fontSize = 14.sp)
                            TextButton(onClick = { SatelliteStore.toggleFavorite(sat.noradId); scope.launch { SatelliteStore.computePasses() } }) {
                                Text(if (sat.noradId in s.favorites) "★" else "☆", fontSize = 20.sp, color = MeshColors.accent)
                            }
                        }
                    }
                }
            }
            Text(tr("Orbit data from CelesTrak, free with no account. Passes are worked out on this phone from your location, which never leaves it. Times assume a clear horizon: hills and buildings shorten passes. Passes below about 10° are left out because they're too low to hear well."),
                color = MeshColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
            Spacer(Modifier.size(24.dp))
        }
    }
}


@Composable
private fun QsoLogScreen(back: () -> Unit) {
    val context = LocalContext.current
    val store = remember { QsoLogStore.get(context) }
    var version by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Qso?>(null) }
    var note by remember { mutableStateOf("") }
    val importer = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull()
            note = if (text == null) "Couldn't read that file." else store.merge(Adif.parse(text)).let { n -> if (n == 0) "No new contacts found in that file." else "Imported $n contact${if (n == 1) "" else "s"}." }
            version++
        }
    }
    fun share() {
        val dir = java.io.File(context.cacheDir, "drawings_export").apply { mkdirs() }
        val file = java.io.File(dir, "PocketNomad-log.adi").apply { writeText(store.exportAdif()) }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.mesh.files", file)
        context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(android.content.Intent.EXTRA_STREAM, uri); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share ADIF file"))
    }
    editing?.let { QsoEditorDialog(it) { editing = null; version++ } }
    HamScaffold("Contact log", back, actions = {
        IconButton(onClick = { editing = blankQso(myCall = Ham.service.settings.baseCall, myGrid = Ham.service.myPosition?.let { HamGeo.maidenhead(it.first, it.second) } ?: "") }) { Icon(Icons.Filled.Add, "New contact") }
        if (store.log.isNotEmpty()) TextButton(onClick = ::share) { Text(tr("Export")) }
        TextButton(onClick = { importer.launch("*/*") }) { Text(tr("Import")) }
    }) {
        val list = remember(version, search) { store.search(search) }
        androidx.compose.foundation.lazy.LazyColumn {
            item {
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(16.dp, 8.dp), singleLine = true, label = { Text(tr("Call, name, park or grid")) })
                if (store.log.isEmpty()) Text(tr("No contacts yet. Tap + after you make one. Everything stays on this phone; Export makes an ADIF file you can open in any logging program or upload to a logbook yourself."),
                    color = MeshColors.secondary, modifier = Modifier.padding(16.dp))
                if (note.isNotEmpty()) Text(note, color = MeshColors.secondary, modifier = Modifier.padding(horizontal = 16.dp))
            }
            items(list.size) { i ->
                val q = list[i]
                val f = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") } }
                Column(Modifier.fillMaxWidth().clickable { editing = q }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    androidx.compose.foundation.layout.Row { Text(q.call, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text("${q.band} ${q.mode}", color = MeshColors.secondary) }
                    Text("${f.format(java.util.Date(q.whenMillis))} UTC${if (q.sigInfo.isNotEmpty()) " · ${q.sig} ${q.sigInfo}" else ""}", color = MeshColors.secondary, fontSize = 13.sp)
                    qsoRangeLine(q)?.let { Text(it, color = MeshColors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}


/** "5 W · 84 mi · 16.8 mi per watt", when the power and both grids are known. */
internal fun qsoRangeLine(q: Qso): String? {
    val parts = ArrayList<String>()
    q.watts?.let { parts += if (it == Math.rint(it)) "${it.toInt()} W" else "%.1f W".format(it) }
    q.distanceKm?.let { parts += "%.0f mi".format(it / 1.609344) }
    q.milesPerWatt?.let { parts += "%.1f mi per watt".format(it) }
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}

@Composable
private fun NvisScreen(back: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("nvis", android.content.Context.MODE_PRIVATE) }
    var flux by remember { mutableStateOf(if (prefs.contains("flux")) prefs.getFloat("flux", 100f).toDouble() else null) }
    var fluxTime by remember { mutableStateOf(prefs.getLong("fluxTime", 0L)) }
    var manual by remember { mutableStateOf(prefs.getFloat("manual", 0f).toDouble()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showRing by remember { mutableStateOf(context.getSharedPreferences("map", android.content.Context.MODE_PRIVATE).getBoolean("showNvis", false)) }
    val scope = rememberCoroutineScope()
    val me = Ham.service.myPosition
    val sfi = if (manual > 0) manual else (flux ?: 100.0)
    val kp = org.nomadpocket.ham.HamNvisHooks.kp?.invoke() ?: 2.0
    val elevation = Nvis.sunElevation(me?.first ?: 30.0, me?.second ?: -97.0, System.currentTimeMillis())
    val advice = Nvis.advise(sfi, kp, elevation)
    HamScaffold("NVIS planner", back) {
        androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(tr("NVIS (near vertical incidence skywave) is HF radio aimed almost straight up, so the signal comes back down around you, roughly 0 to 300 miles. It keeps a region in touch when towers and internet are down, even with 5 watts and a wire."), color = MeshColors.secondary, fontSize = 13.sp)
                Text(tr("Right now"), color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text("Sun: ${if (elevation > 6) "Daytime" else if (elevation < -6) "Night" else "Dawn or dusk"}", color = Color.White)
                Text("Solar flux: ${if (flux == null && manual == 0.0) "100 (assumed)" else "%.0f".format(sfi)}", color = Color.White)
                Text("Geomagnetic Kp: ${if (org.nomadpocket.ham.HamNvisHooks.kp == null) "2 (assumed)" else "%.1f".format(kp)}", color = Color.White)
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = {
                        busy = true; error = null
                        scope.launch {
                            val v = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    val c = java.net.URL("https://services.swpc.noaa.gov/products/summary/10cm-flux.json").openConnection() as java.net.HttpURLConnection
                                    c.setRequestProperty("User-Agent", "PocketNomad/1.0 (+https://pocketnomad.us)"); c.connectTimeout = 15000; c.readTimeout = 20000
                                    Nvis.parseFlux(c.inputStream.bufferedReader().readText())
                                }.getOrNull()
                            }
                            if (v == null) error = "Couldn't reach NOAA. The last value is kept." else { flux = v; fluxTime = System.currentTimeMillis(); prefs.edit().putFloat("flux", v.toFloat()).putLong("fluxTime", fluxTime).apply() }
                            busy = false
                        }
                    }) { Text(if (busy) "Updating…" else "Update solar flux") }
                    OutlinedButton(onClick = { manual = if (manual > 0) 0.0 else sfi; prefs.edit().putFloat("manual", manual.toFloat()).apply() }) { Text(if (manual > 0) "Use NOAA flux" else "Type a flux") }
                }
                if (manual > 0) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Typed flux ${manual.toInt()}", color = Color.White, modifier = Modifier.weight(1f))
                        TextButton(onClick = { manual = maxOf(65.0, manual - 5); prefs.edit().putFloat("manual", manual.toFloat()).apply() }) { Text("−5") }
                        TextButton(onClick = { manual = minOf(300.0, manual + 5); prefs.edit().putFloat("manual", manual.toFloat()).apply() }) { Text("+5") }
                    }
                }
                error?.let { Text(it, color = Color(0xFFFF9500), fontSize = 13.sp) }
                Text(tr("Try this band"), color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text(advice.summary, color = Color.White, fontWeight = FontWeight.SemiBold)
                if (advice.stormed) Text(tr("A geomagnetic storm lowers the usable frequencies. Expect weaker or no NVIS."), color = Color(0xFFFF9500), fontSize = 13.sp)
                listOfNotNull(advice.best, advice.alternate).forEach { b ->
                    Text(b.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("JS8Call %.3f MHz · FT8 %.3f MHz (USB)".format(b.js8mhz, b.ft8mhz), color = MeshColors.secondary, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 13.sp)
                }
                Text("Estimated critical frequency %.1f MHz. Best band: highest one below %.1f MHz and above %.1f MHz.".format(advice.foF2, advice.fot, advice.luf), color = MeshColors.secondary, fontSize = 12.sp)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text(tr("Show the 300-mile ring on the map"), color = Color.White, modifier = Modifier.weight(1f))
                    Switch(showRing, { showRing = it; context.getSharedPreferences("map", android.content.Context.MODE_PRIVATE).edit().putBoolean("showNvis", it).apply() })
                }
                Text(tr("Wire for each band"), color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Nvis.bands.forEach { b ->
                    val a = Nvis.antenna(b)
                    Text(b.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Dipole %.0f ft (%.1f m) total, hung %.0f to %.0f ft up".format(a.dipoleFeet, a.dipoleMetres, a.heightMinMetres * 3.28084, a.heightMaxMetres * 3.28084), color = MeshColors.secondary, fontSize = 13.sp)
                }
                Text(tr("A half-wave dipole or an end-fed half-wave wire (the same length). Lay it horizontal and low: a tenth to a quarter of a wavelength above ground sends the signal up instead of out. Cut a little long and trim for the best match."), color = Color.White, fontSize = 13.sp)
                Text(tr("This is a rule of thumb, not a propagation forecast: it guesses from the time of day, the solar flux and the Kp index. Real conditions vary. If a band is quiet, try the neighbour, and always listen first."), color = MeshColors.secondary, fontSize = 12.sp)
            }
        }
    }
}

/** Lets the app tell the planner the current Kp (the ham module cannot see the Conditions module). */
object HamNvisHooks { var kp: (() -> Double)? = null }
