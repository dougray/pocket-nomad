package org.nomadpocket.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nomadpocket.app.guides.GuidePage

/** Wide reference tables must stay readable on a small phone, the same way on both platforms. */
class ReaderTablesTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "App/Resources/Guides").isDirectory }
    private val tableRule = Regex("""^\s*(table|th|td|\.sizes)\b""")
    private fun tableRules(text: String) = text.lines().filter { tableRule.containsMatchIn(it) && it.contains("{") }.map { it.trim() }

    @Test fun firstColumnStaysPutWhileSwipingSideways() {
        val rules = tableRules(GuidePage.page("t", "", dark = true))
        assertTrue(rules.any { it.startsWith("th:first-child, td:first-child") && "position: sticky" in it && "left: 0" in it })
    }

    @Test fun pipeSizesDoNotWrap() {
        assertTrue(tableRules(GuidePage.page("t", "", dark = true)).any { it.startsWith(".sizes td:first-child") && "nowrap" in it })
        val page = File(repo, "App/Resources/Guides/reference/pipe-fittings.html").readText()
        assertEquals(2, Regex("""<table class="sizes">""").findAll(page).count())
    }

    @Test fun iosAndAndroidStyleTablesTheSame() {
        val ios = File(repo, "App/Sources/Web/NomadWebView.swift").readText()
        assertEquals(tableRules(ios), tableRules(GuidePage.page("t", "", dark = true)))
    }
}
