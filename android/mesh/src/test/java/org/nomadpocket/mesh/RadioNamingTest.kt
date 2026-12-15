// Until the Meshtastic project allows its name, the app says "LoRa mesh" instead (same as iOS).
// MeshCore has given permission, so its name stays. Addresses and file names are never touched.
package org.nomadpocket.mesh

import org.junit.Assert.assertEquals
import org.junit.Test
import org.nomadpocket.i18n.Language

class RadioNamingTest {
    @Test fun scrubSaysLoRaMeshAndKeepsMeshCoreAndAddresses() {
        val cases = mapOf(
            "Tap to find your Meshtastic or MeshCore radio." to "Tap to find your LoRa mesh or MeshCore radio.",
            "Most Meshtastic radios use Long Fast." to "Most LoRa mesh radios use Long Fast.",
            "<h1>Meshtastic and LoRa Mesh</h1>" to "<h1>LoRa Mesh Radios</h1>",
            "Turn it on in the Meshtastic app if you need to send." to "Turn it on in the radio's setup app if you need to send.",
            "This radio's firmware is too old or not Meshtastic." to "This radio's firmware is too old or not supported.",
            "See meshtastic.org and map.meshcore.io." to "See meshtastic.org and map.meshcore.io.",
            "Flash MeshCore." to "Flash MeshCore.",
        )
        for ((input, expected) in cases) assertEquals(expected, RadioNaming.scrub(input))
    }

    @Test fun thisBuildLeavesTheMeshtasticNameOut() {
        assertEquals("LoRa mesh", Firmware.MESHTASTIC.displayName)
        assertEquals("MeshCore", Firmware.MESHCORE.displayName)
    }

    @Test fun translatedInterfaceTextIsScrubbedToo() {
        assertEquals("Most LoRa mesh radios use Long Fast. Everyone in your group needs the same preset.",
            Language.translate("Most Meshtastic radios use Long Fast. Everyone in your group needs the same preset."))
    }
}
