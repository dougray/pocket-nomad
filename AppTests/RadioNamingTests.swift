import XCTest
@testable import NomadPocket

/// The App Store fallback: "Mesh radio" and "Companion radio" instead of the projects' names.
final class RadioNamingTests: XCTestCase {
    func testScrubSwapsNamesButKeepsAddresses() {
        XCTAssertEqual(RadioNaming.scrub("Tap to find your Meshtastic or MeshCore radio."),
                       "Tap to find your Mesh radio or Companion radio.")
        XCTAssertEqual(RadioNaming.scrub("Most Meshtastic radios use Long Fast."), "Most Mesh radios use Long Fast.")
        XCTAssertEqual(RadioNaming.scrub("See meshtastic.org and map.meshcore.io."), "See meshtastic.org and map.meshcore.io.")
        XCTAssertEqual(RadioNaming.scrub("<a href=\"https://meshtastic.org/docs\">docs</a>"),
                       "<a href=\"https://meshtastic.org/docs\">docs</a>")
        XCTAssertEqual(RadioNaming.scrub("Flash MeshCore."), "Flash Companion radio.")
        XCTAssertEqual(RadioNaming.scrub("<h1>Meshtastic and LoRa Mesh</h1>"), "<h1>Mesh radio and LoRa Mesh</h1>")
    }

    func testThisBuildUsesTheProjectNames() {
        // Config/Shared.xcconfig ships NEUTRAL_RADIO_NAMES = NO; the App Store fallback branch flips it.
        XCTAssertFalse(RadioNaming.neutral)
        XCTAssertEqual(MeshFirmware.meshtastic.displayName, "Meshtastic")
        XCTAssertEqual(RadioNaming.pick("brand", "neutral"), "brand")
    }
}
