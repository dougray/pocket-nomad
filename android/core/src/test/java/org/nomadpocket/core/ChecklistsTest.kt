package org.nomadpocket.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChecklistsTest {
    private val bundled: String = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "App/Resources/Guides/checklists.json") }.first { it.exists() }.readText()

    @Test fun parsesTheBundledLists() {
        val lists = Checklists.parse(bundled)
        assertEquals(8, lists.size)
        assertTrue(lists.all { it.items.isNotEmpty() && it.title.isNotBlank() })
        assertEquals(emptyList<ChecklistDef>(), Checklists.parse("not json"))
    }

    @Test fun toggleProgressAndSave() {
        val list = ChecklistDef("go-bag", "Go-Bag", listOf("Water", "Food", "Radio"))
        var ticks = Checklists.toggle(emptyMap(), "go-bag", "Water")
        ticks = Checklists.toggle(ticks, "go-bag", "Food")
        ticks = Checklists.toggle(ticks, "go-bag", "Food")
        assertEquals(setOf("Water"), ticks["go-bag"])
        assertEquals(1 to 3, Checklists.progress(list, ticks + ("go-bag" to setOf("Water", "Gone"))))
        assertEquals(ticks, Checklists.decode(Checklists.encode(ticks)))
        assertEquals(emptyMap<String, Set<String>>(), Checklists.decode(null))
        assertEquals(emptyMap<String, Set<String>>(), Checklists.decode("{bad"))
    }
}
