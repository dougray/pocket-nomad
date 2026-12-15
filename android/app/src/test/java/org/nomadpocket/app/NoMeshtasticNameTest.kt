package org.nomadpocket.app

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.nomadpocket.app.guides.GuideLibrary
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Until the Meshtastic project allows its name, no bundled guide, title or checklist shows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NoMeshtasticNameTest {
    @Test fun noBundledGuideTextStillNamesMeshtastic() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val library = GuideLibrary.get(context)
        val texts = library.allGuides.map { it.file to GuideLibrary.html(context, it) } +
            ("titles" to library.allGuides.joinToString("\n") { it.title }) +
            ("checklists" to library.checklists.joinToString("\n") { c -> (listOf(c.title) + c.items.map { it.toString() }).joinToString("\n") })
        for ((name, text) in texts) {
            // Addresses such as meshtastic.org are lower case and stay.
            assertFalse(name, text.contains("Meshtastic"))
            for (clumsy in listOf("radio radio", "radio LoRa", "radio node", "LoRa mesh LoRa", "a LoRa mesh is"))
                assertFalse("$name: $clumsy", text.contains(clumsy, ignoreCase = true))
        }
    }
}
