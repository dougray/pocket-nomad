// What the radio types are called on screen. Until the Meshtastic project allows its name, the
// app says "LoRa mesh" instead (the same wording as the iPhone app). MeshCore has given
// permission, so it keeps its name. Everything else works the same.
package org.nomadpocket.mesh

object RadioNaming {
    /** Name shown for the Meshtastic network. */
    const val MESH_NAME = "LoRa mesh"

    /**
     * Swaps the name in free text (guides, messages, translated interface text). Capitalized
     * only, so web addresses, file names and search keywords (meshtastic.org,
     * radio-comms/meshtastic.html) stay as they are.
     */
    fun scrub(text: String): String =
        if (!text.contains("Meshtastic")) text else replacements.fold(text) { t, (a, b) -> t.replace(a, b) }

    /** Whole phrases first, so the sentences still read well; the bare name last. */
    private val replacements = listOf(
        "Meshtastic and LoRa Mesh" to "LoRa Mesh Radios",
        "Meshtastic is free, open-source software for cheap LoRa radios." to
            "Many cheap LoRa mesh radios run free, open-source firmware.",
        "Charge your Meshtastic device" to "Charge your LoRa mesh radio",
        "the official Meshtastic app" to "the radio's official setup app",
        "the Meshtastic app" to "the radio's setup app",
        "Meshtastic Project documentation" to "Radio firmware documentation",
        "Meshtastic documentation" to "Radio firmware documentation",
        "Meshtastic node" to "LoRa mesh node",
        "Meshtastic LoRa devices" to "LoRa mesh radios",
        "Meshtastic (LoRa)" to "LoRa mesh radios",
        "with Meshtastic can" to "with a compatible radio can",
        "or Meshtastic first" to "or a LoRa mesh radio first",
        "<td>Meshtastic</td>" to "<td>LoRa mesh radio</td>",
        "not Meshtastic." to "not supported.",
        "Meshtastic" to MESH_NAME,
    )
}
