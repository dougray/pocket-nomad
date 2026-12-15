package org.nomadpocket.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nomadpocket.app.guides.GuideLibrary
import org.nomadpocket.app.tools.PocketMath
import java.io.File

/** Loads the shared guides straight from the iOS app's resources, the one source for both apps. */
class GuideIndexTest {
    private val root = File("../../App/Resources/Guides").let { if (it.exists()) it else File("../App/Resources/Guides") }
    private val library = GuideLibrary(
        GuideLibrary.parseIndex(File(root, "index.json").readText()),
        GuideLibrary.parseChecklists(File(root, "checklists.json").readText()),
    )

    @Test fun guidesLoadAndFilesExist() {
        assertFalse(library.categories.isEmpty())
        assertFalse(library.urgent.isEmpty())
        assertEquals(106, library.allGuides.size)
        assertEquals(8, library.checklists.size)
        for (guide in library.allGuides) assertTrue(guide.file, File(root, guide.file).exists())
        assertTrue(library.checklists.all { it.items.isNotEmpty() })
    }

    @Test fun emergenciesAreUrgentFirstAidOnScreen() {
        val e = library.emergencies
        assertTrue(e.size in 1..10)
        assertTrue(e.all { it.urgent && library.categories.first().guides.contains(it) })
    }

    @Test fun searchMatchesKeywordsAndPutsUrgentFirst() {
        assertEquals("choking", library.search("heimlich").first().id)
        val bleeding = library.search("bleeding")
        assertTrue(bleeding.isNotEmpty())
        val firstNonUrgent = bleeding.indexOfFirst { !it.urgent }
        if (firstNonUrgent >= 0) assertTrue(bleeding.drop(firstNonUrgent).none { it.urgent })
        assertTrue(library.search("zzzz-not-a-word").isEmpty())
        assertTrue(library.search("   ").isEmpty())
        // Every word must match somewhere.
        assertTrue(library.search("cpr infant").all { g -> (g.title + g.summary + g.keywords.joinToString()).lowercase().let { "cpr" in it && "infant" in it } })
    }

    @Test fun referenceIsLastGroupedSourcedAndNeverUrgent() {
        val ref = library.categories.last()
        assertEquals("reference", ref.id)
        assertTrue(ref.guides.all { !it.urgent && !it.group.isNullOrBlank() })
        for (g in ref.guides) assertTrue(g.file, File(root, g.file).readText().contains("<h3>Sources</h3>"))
    }

    @Test fun wireTableAgreesWithTheVoltageDropCalculator() {
        val rows = Regex("<tr><td>(\\d+)</td><td>[\\d.]+</td><td>([\\d.]+)</td>")
            .findAll(File(root, "reference/wire-gauge.html").readText()).toList()
        assertEquals(21, rows.size)
        val names = mapOf("0000" to -3, "000" to -2, "00" to -1)
        for (row in rows) {
            val (name, ohmsPerThousandFeet) = row.destructured
            val computed = PocketMath.ohmsPerMetre(names[name] ?: name.toInt())!! * 304.8
            assertEquals(name, ohmsPerThousandFeet.toDouble(), computed, computed * 0.01)
        }
    }

    @Test fun drillTapRowsFollowThePrintedRule() {
        val text = File(root, "reference/drill-tap.html").readText()
        val inch = Regex("<tr><td>[\\d/]+-(\\d+)</td><td>([\\d.]+)</td><td>[^<]+</td><td>([\\d.]+)</td></tr>").findAll(text).toList()
        assertEquals(39, inch.size)
        for (row in inch) {
            val (threads, outside, drill) = row.destructured
            assertEquals(row.value, outside.toDouble() - 1.0 / threads.toInt(), drill.toDouble(), 0.011)
        }
        val metric = Regex("<tr><td>([\\d.]+) × ([\\d.]+)</td><td>[\\d.]+ mm</td><td>([\\d.]+)</td></tr>").findAll(text).toList()
        assertEquals(15, metric.size)
        for (row in metric) {
            val (diameter, pitch, drill) = row.destructured
            assertEquals(row.value, diameter.toDouble() - pitch.toDouble(), drill.toDouble() * 25.4, 0.31)
        }
    }

    @Test fun rafterTableIsPythagoras() {
        val rows = Regex("<tr><td>(\\d+) in 12</td><td>[\\d.]+°</td><td>([\\d.]+)</td></tr>")
            .findAll(File(root, "reference/roofing.html").readText()).toList()
        assertEquals(10, rows.size)
        for (row in rows) {
            val (rise, rafter) = row.destructured
            assertEquals(rise, Math.sqrt(144.0 + rise.toInt() * rise.toInt()), rafter.toDouble(), 0.005)
        }
    }

    @Test fun frictionTableIsHazenWilliams() {
        val text = File(root, "reference/friction-pumps.html").readText()
        val flows = listOf(2.0, 5.0, 10.0, 20.0, 50.0)
        val rows = Regex("<tr><td>[\\d/-]+ \\(([\\d.]+)\\)</td>((?:<td>[\\d.]+</td>){5})</tr>").findAll(text).toList()
        assertEquals(6, rows.size)
        for (row in rows) {
            val d = row.groupValues[1].toDouble() / 12
            val losses = Regex("[\\d.]+").findAll(row.groupValues[2].replace("<td>", " ").replace("</td>", " ")).map { it.value.toDouble() }.toList()
            for ((gpm, printed) in flows.zip(losses)) {
                val ft = 4.727 * Math.pow(120.0, -1.852) * Math.pow(d, -4.871) * 100 * Math.pow(gpm / 448.83, 1.852)
                assertEquals(row.value, ft, printed, maxOf(0.06, ft * 0.006))
            }
        }
    }

    @Test fun swellTableAgreesWithItsWeights() {
        val rows = Regex("<tr><td>[^<]+</td><td>(\\d+)</td><td>(\\d+)</td><td>(\\d+)%</td><td>([\\d.]+)</td></tr>")
            .findAll(File(root, "reference/earth-volumes.html").readText()).toList()
        assertEquals(23, rows.size)
        for (row in rows) {
            val (loose, bank, swell, factor) = row.destructured
            assertEquals(row.value, (bank.toDouble() / loose.toDouble() - 1) * 100, swell.toDouble(), 2.5)
            assertEquals(row.value, loose.toDouble() / bank.toDouble(), factor.toDouble(), 0.015)
        }
    }

    @Test fun everyGroupAppearsOnceInTheReferenceCategory() {
        val names = library.categories.single { it.id == "reference" }.guides.mapNotNull { it.group }
        val inOrder = names.fold(emptyList<String>()) { acc, n -> if (acc.lastOrNull() == n) acc else acc + n }
        assertEquals(inOrder.size, inOrder.toSet().size)
    }

    @Test fun groupsKeepIndexOrder() {
        val json = """{"categories":[{"id":"r","title":"R","guides":[
            {"id":"a","title":"A","file":"a.html","group":"Math"},
            {"id":"b","title":"B","file":"b.html","group":"Math"},
            {"id":"c","title":"C","file":"c.html","group":"Wire"},
            {"id":"d","title":"D","file":"d.html"}]}]}"""
        val guides = GuideLibrary.parseIndex(json).single().guides
        assertEquals(listOf("Math" to listOf("a", "b"), "Wire" to listOf("c"), null to listOf("d")),
            GuideLibrary.grouped(guides).map { (name, g) -> name to g.map { it.id } })
    }
}
