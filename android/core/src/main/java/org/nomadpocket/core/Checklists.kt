package org.nomadpocket.core

import org.json.JSONArray
import org.json.JSONObject

/** One bundled checklist (Guides/checklists.json, the same file the phones ship). */
data class ChecklistDef(val id: String, val title: String, val items: List<String>)

/**
 * Checklist ticks for the Wear OS watch. The watch keeps its own ticks: syncing with the phone
 * needs a phone link, and the only ready-made one (the Wearable Data Layer) is part of Google
 * Play Services, which the Android app avoids so it can go on F-Droid. Ticks are keyed by item
 * text, like on the phones.
 */
object Checklists {
    fun parse(json: String): List<ChecklistDef> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val items = o.getJSONArray("items")
            ChecklistDef(o.getString("id"), o.getString("title"), (0 until items.length()).map { items.getString(it) })
        }
    }.getOrDefault(emptyList())

    fun toggle(ticks: Map<String, Set<String>>, list: String, item: String): Map<String, Set<String>> {
        val set = ticks[list].orEmpty()
        return ticks + (list to if (item in set) set - item else set + item)
    }

    /** Done and total, counting only ticks for items that still exist. */
    fun progress(list: ChecklistDef, ticks: Map<String, Set<String>>): Pair<Int, Int> {
        val ticked = ticks[list.id].orEmpty()
        return list.items.count { it in ticked } to list.items.size
    }

    fun encode(ticks: Map<String, Set<String>>): String =
        JSONObject().apply { ticks.forEach { (k, v) -> put(k, JSONArray(v.sorted())) } }.toString()

    fun decode(json: String?): Map<String, Set<String>> = runCatching {
        val o = JSONObject(json ?: return emptyMap())
        o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } }
    }.getOrDefault(emptyMap())
}
