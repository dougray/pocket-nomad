package org.nomadpocket.wear

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import org.nomadpocket.core.ChecklistDef
import org.nomadpocket.core.Checklists

/** The bundled checklists and this watch's ticks (kept on the watch; see core Checklists). */
object WatchChecklists {
    private const val PREFS = "checklists"
    private const val KEY = "ticks"
    @Volatile private var lists: List<ChecklistDef>? = null
    var ticks by mutableStateOf<Map<String, Set<String>>>(emptyMap())
        private set
    private var loaded = false

    fun lists(context: Context): List<ChecklistDef> = lists ?: Checklists.parse(
        runCatching { context.assets.open("Guides/checklists.json").bufferedReader().use { it.readText() } }.getOrDefault("[]")
    ).also { lists = it }

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        ticks = Checklists.decode(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    }

    fun toggle(context: Context, list: String, item: String) {
        ticks = Checklists.toggle(ticks, list, item)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, Checklists.encode(ticks)).apply()
    }
}

@Composable
fun ChecklistListScreen(lists: List<ChecklistDef>, onOpen: (String) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val ticks = WatchChecklists.ticks
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { ListHeader { Text("Checklists") } }
            lists.forEach { list ->
                item {
                    val (done, total) = Checklists.progress(list, ticks)
                    Button(
                        onClick = { onOpen(list.id) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        label = { Text(list.title, fontWeight = FontWeight.SemiBold, maxLines = 2) },
                        secondaryLabel = {
                            Text("$done/$total", color = if (total > 0 && done == total) WearBrand.ok else WearBrand.secondaryText)
                        },
                    )
                }
            }
            item {
                Text("Ticks stay on this watch.", Modifier.fillMaxWidth(), color = WearBrand.secondaryText, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun ChecklistDetailScreen(list: ChecklistDef?, onToggle: (String) -> Unit) {
    val state = rememberTransformingLazyColumnState()
    val ticked = list?.let { WatchChecklists.ticks[it.id] }.orEmpty()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { ListHeader { Text(list?.title ?: "Checklist") } }
            list?.items?.forEach { item ->
                item {
                    val on = item in ticked
                    Button(
                        onClick = { onToggle(item) },
                        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (on) "Checked" else "Not checked" },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        icon = {
                            if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = WearBrand.ok)
                            else Text("○", color = WearBrand.secondaryText, fontSize = 20.sp)
                        },
                        label = {
                            Text(item, fontSize = 13.sp, color = if (on) WearBrand.secondaryText else Color.Unspecified,
                                textDecoration = if (on) TextDecoration.LineThrough else null)
                        },
                    )
                }
            }
        }
    }
}
