// MeshNodes.kt
// Pocket Nomad - Mesh module
// SPDX-License-Identifier: Apache-2.0
//
// Radios the connected node has heard, most recent first, and the blocked list.
// Port of MeshNodeListView.swift. Long-press a radio to block it, or to hide
// it from the map when it is one of your own.

package org.nomadpocket.mesh.ui

import org.nomadpocket.i18n.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import org.nomadpocket.mesh.HealthStatus
import org.nomadpocket.mesh.NodeHealth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.nomadpocket.mesh.Mesh
import org.nomadpocket.mesh.MeshNode
import org.nomadpocket.mesh.MeshSOS
import org.nomadpocket.mesh.MeshService
import org.nomadpocket.mesh.Firmware
import org.nomadpocket.mesh.rawValue
import java.util.Locale

@Composable
fun MeshNodeListScreen(onMessage: (Firmware, Long) -> Unit) {
    val radios = Mesh.radios
    val inUse = rememberRadiosInUse(radios)
    val two = inUse.size > 1
    for (link in radios.links.values) {
        val nodes by link.nodesFlow.collectAsStateWithLifecycle()
        val blocked by link.blockedFlow.collectAsStateWithLifecycle()
        val radio by link.radioFlow.collectAsStateWithLifecycle()
        remember(nodes, blocked, radio.myNodeNum) { 0 }
    }
    // Both networks in one list, most recently heard first; each row says which network.
    val sorted = radios.sortedNodes
    val blockedNodes = radios.links.flatMap { (fw, link) -> link.blockedNodes.map { fw to it } }
    val anyConnected = inUse.any { it.second.connection.isConnected }
    var blocking by remember { mutableStateOf<Pair<Firmware, MeshNode>?>(null) }
    var menuFor by remember { mutableStateOf<Pair<Firmware, Long>?>(null) }
    val hidden by radios.hidden.flow.collectAsStateWithLifecycle()
    val health = NodeHealth.current
    val watched by health.watched.collectAsStateWithLifecycle()
    val healthSamples by health.samples.collectAsStateWithLifecycle()
    val quietAfter by health.quietAfterMinutes.collectAsStateWithLifecycle()
    val lowAt by health.lowBatteryPercent.collectAsStateWithLifecycle()
    var healthNode by remember { mutableStateOf<MeshNode?>(null) }
    val askNotify = rememberPermissionRequest { }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val setWatch: (Long, Boolean) -> Unit = { num, on ->
        health.setWatched(num, on)
        if (on && android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            askNotify(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS))
    }
    remember(healthSamples, quietAfter, lowAt) { 0 }

    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (sorted.isEmpty()) item {
            MeshInfoCard(Icons.Filled.Groups, "No other radios yet",
                if (anyConnected) "Your radio has not heard anyone. Radios announce themselves every few hours, so leave it on, get higher up, or ask a friend to send a message."
                else "Connect your radio to see who is around.")
        }
        val watching = sorted.filter { (_, n) -> n.num in watched }
        if (watching.isNotEmpty()) {
            item { Text(tr("Watching"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp) }
            items(watching, key = { "w${it.first.rawValue}${it.second.num}" }) { (_, node) ->
                val status = health.status(node)
                MeshCard(onClick = { healthNode = node }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(node.displayName, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                            Text(healthSummary(status, node), fontSize = 14.sp, color = healthColor(status))
                        }
                    }
                }
            }
        }
        items(sorted, key = { "${it.first.rawValue}${it.second.num}" }) { (fw, node) ->
            val isHidden = hidden.any { it.firmware == fw && it.num == node.num }
            Box {
                MeshCard(onClick = { onMessage(fw, node.num) }, onLongClick = { menuFor = fw to node.num }) {
                    MeshNodeRow(node, if (two) fw else null)
                }
                DropdownMenu(expanded = menuFor == fw to node.num, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(
                        text = { Text(if (isHidden) "Show on map" else "Mine: hide from map") },
                        leadingIcon = { Icon(if (isHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, null) },
                        onClick = {
                            menuFor = null
                            if (isHidden) radios.unhide(node.num, fw) else radios.hide(node.num, fw, node.displayName)
                        })
                    if (fw == Firmware.MESHTASTIC) DropdownMenuItem(
                        text = { Text(tr("Power and health")) },
                        leadingIcon = { Icon(Icons.Filled.BatteryStd, null) },
                        onClick = { menuFor = null; healthNode = node })
                    DropdownMenuItem(
                        text = { Text(if (node.num in watched) tr("Stop watching") else tr("Watch this radio")) },
                        leadingIcon = { Icon(Icons.Filled.Visibility, null) },
                        onClick = { menuFor = null; setWatch(node.num, node.num !in watched) })
                    DropdownMenuItem(
                        text = { Text(tr("Block"), color = MeshColors.danger) },
                        leadingIcon = { Icon(Icons.Filled.Block, null, tint = MeshColors.danger) },
                        onClick = { menuFor = null; blocking = fw to node })
                }
            }
        }
        if (sorted.isNotEmpty()) item {
            Text(tr("Touch and hold a radio to block it, or to hide it from the map if it is yours."), fontSize = 13.sp, color = MeshColors.secondary)
        }
        if (blockedNodes.isNotEmpty()) {
            item { Text(tr("Blocked"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.padding(top = 12.dp)) }
            items(blockedNodes, key = { "b${it.first.rawValue}${it.second.num}" }) { (fw, node) ->
                MeshCard {
                    Row(Modifier.padding(horizontal = 14.dp).heightIn(min = MeshUI.minTap), verticalAlignment = Alignment.CenterVertically) {
                        Text(node.displayName, color = MeshColors.secondary, modifier = Modifier.weight(1f))
                        if (two) FirmwareBadge(fw, compact = true)
                        TextButton(onClick = { radios.link(fw).unblock(node.num) }) { Text(tr("Unblock")) }
                    }
                }
            }
        }
    }
    healthNode?.let { n -> NodeHealthDialog(sorted.firstOrNull { it.second.num == n.num }?.second ?: n, setWatch) { healthNode = null } }
    blocking.let { b -> BlockConfirmation(b?.second, b?.let { radios.link(it.first) } ?: Mesh.service) { blocking = null } }
}

@Composable
fun MeshNodeRow(node: MeshNode, firmware: Firmware? = null) {
    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
        MeshNodeBadge(node, 52)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(node.displayName, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                firmware?.let { FirmwareBadge(it, compact = true) }
            }
            Text(node.hexID, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = MeshColors.secondary)
            val bits = buildList {
                add(node.lastHeardMillis?.let { "Heard ${meshRelative(it)}" } ?: "Not heard")
                node.snr?.let { add(String.format(Locale.ROOT, "%.1f dB", it)) }
                node.hopsAway?.let { add(if (it == 0L) "Direct" else "$it hop${if (it == 1L) "" else "s"}") }
                node.batteryLevel?.let { add(if (it > 100) "Plugged in" else "Battery $it%" + (node.voltage?.let { v -> String.format(Locale.ROOT, " · %.2f V", v) } ?: "")) }
            }
            Text(bits.joinToString(" · "), fontSize = 15.sp, color = MeshColors.secondary)
            val lat = node.latitude
            val lon = node.longitude
            if (lat != null && lon != null) {
                SelectionContainer {
                    Text("${MeshSOS.format(lat)}, ${MeshSOS.format(lon)}", fontSize = 15.sp, fontFamily = FontFamily.Monospace, color = MeshColors.secondary)
                }
            }
        }
        Icon(Icons.AutoMirrored.Filled.Chat, "Message", tint = MeshColors.accent, modifier = Modifier.padding(10.dp))
    }
}

private fun healthColor(s: HealthStatus): Color = when (s) {
    HealthStatus.Ok -> Color(0xFF34C759); is HealthStatus.LowBattery -> Color(0xFFFF9500); is HealthStatus.Quiet -> Color(0xFFFF3B30); HealthStatus.Unknown -> Color.Gray
}

private fun quietText(m: Int) = if (m < 120) "$m min" else "${m / 60} h"

private fun healthSummary(s: HealthStatus, n: MeshNode): String {
    val battery = n.batteryLevel?.let { if (it > 100) "plugged in" else "battery $it%" } ?: "no battery reading"
    return when (s) {
        HealthStatus.Ok -> "Working, $battery"
        is HealthStatus.LowBattery -> "Battery low: ${s.percent}%"
        is HealthStatus.Quiet -> "Not heard for ${quietText(s.minutes)}; $battery"
        HealthStatus.Unknown -> "Not heard yet"
    }
}

/** Battery, voltage and uptime of one radio over time, with a watch switch. For a solar repeater: charging in the day, draining at night. */
@Composable
fun NodeHealthDialog(node: MeshNode, setWatch: (Long, Boolean) -> Unit, onDismiss: () -> Unit) {
    val health = NodeHealth.current
    val samples by health.samples.collectAsStateWithLifecycle()
    val watched by health.watched.collectAsStateWithLifecycle()
    val quietAfter by health.quietAfterMinutes.collectAsStateWithLifecycle()
    val lowAt by health.lowBatteryPercent.collectAsStateWithLifecycle()
    val history = samples[node.num].orEmpty()
    val battery = history.mapNotNull { s -> s.battery?.let { s.dateMillis to it.coerceAtMost(100).toDouble() } }
    val volts = history.mapNotNull { s -> s.voltage?.let { s.dateMillis to it.toDouble() } }
    val status = health.status(node)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done")) } },
        title = { Text(node.displayName) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(healthSummary(status, node), color = healthColor(status), fontWeight = FontWeight.SemiBold)
                node.lastHeardMillis?.let { Text("${tr("Last heard")}: ${meshRelative(it)}") }
                node.voltage?.let { Text("${tr("Voltage")}: ${String.format(Locale.ROOT, "%.2f V", it)}") }
                node.uptimeSeconds?.let { u -> Text("${tr("Up for")}: " + if (u >= 86400) "${u / 86400} d ${u % 86400 / 3600} h" else if (u >= 3600) "${u / 3600} h ${u % 3600 / 60} min" else "${u / 60} min") }
                node.channelUtilization?.let { Text("${tr("Channel busy")}: ${String.format(Locale.ROOT, "%.0f%%", it)}") }
                node.airUtilTx?.let { Text("${tr("Transmitting")}: ${String.format(Locale.ROOT, "%.1f%%", it)}") }
                if (battery.size >= 2) {
                    Text(tr("Battery over time"), fontWeight = FontWeight.SemiBold)
                    HealthChart(battery, 0.0, 100.0)
                    health.lowestBattery(node.num)?.let { Text("${tr("Lowest seen")}: $it%") }
                    health.batteryChange(node.num)?.let { c -> Text("${tr("Last 6 hours")}: " + if (c == 0) tr("No change") else if (c > 0) "${tr("Up")} $c%" else "${tr("Down")} ${-c}%") }
                } else {
                    Text(tr("No battery history yet. A radio announces its battery about every 30 minutes; keep your phone connected and it fills in."), color = MeshColors.secondary)
                }
                if (volts.size >= 2) {
                    Text(tr("Voltage over time"), fontWeight = FontWeight.SemiBold)
                    HealthChart(volts, volts.minOf { it.second } - 0.05, volts.maxOf { it.second } + 0.05)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Watch this radio"), Modifier.weight(1f))
                    Switch(node.num in watched, { setWatch(node.num, it) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${tr("Quiet after")} $quietAfter min", Modifier.weight(1f))
                    TextButton(onClick = { health.setQuietAfter((quietAfter - 30).coerceAtLeast(30)) }) { Text("−") }
                    TextButton(onClick = { health.setQuietAfter((quietAfter + 30).coerceAtMost(720)) }) { Text("+") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${tr("Low battery at")} $lowAt%", Modifier.weight(1f))
                    TextButton(onClick = { health.setLowBattery((lowAt - 5).coerceAtLeast(5)) }) { Text("−") }
                    TextButton(onClick = { health.setLowBattery((lowAt + 5).coerceAtMost(50)) }) { Text("+") }
                }
                Text(tr("A watched radio shows at the top of the Nodes list and says when it has gone quiet or run low. A solar radio should climb by day and fall at night; if each night dips lower than the last, it needs more panel or battery."),
                    fontSize = 13.sp, color = MeshColors.secondary)
                OutlinedButton(onClick = { health.forget(node.num) }) { Text(tr("Forget this history"), color = MeshColors.danger) }
            }
        },
    )
}

@Composable
private fun HealthChart(points: List<Pair<Long, Double>>, lo: Double, hi: Double) {
    val line = MeshColors.accent
    Canvas(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 140.dp)) {
        val t0 = points.first().first.toDouble(); val t1 = points.last().first.toDouble().coerceAtLeast(t0 + 1)
        val path = Path()
        points.forEachIndexed { i, (t, v) ->
            val x = (size.width * (t - t0) / (t1 - t0)).toFloat()
            val y = (size.height * (1 - (v - lo) / (hi - lo).coerceAtLeast(1e-6))).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawLine(Color.Gray.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        drawPath(path, line, style = Stroke(width = 3f))
    }
}
