import XCTest
@testable import NomadPocket

/// Until the Meshtastic project allows its name, the app says "LoRa mesh" instead. MeshCore has
/// given permission, so its name stays. Addresses and file names are never touched.
final class RadioNamingTests: XCTestCase {
    func testScrubSaysLoRaMeshAndKeepsMeshCoreAndAddresses() {
        let cases = [
            "Tap to find your Meshtastic or MeshCore radio.": "Tap to find your LoRa mesh or MeshCore radio.",
            "Most Meshtastic radios use Long Fast.": "Most LoRa mesh radios use Long Fast.",
            "<h1>Meshtastic and LoRa Mesh</h1>": "<h1>LoRa Mesh Radios</h1>",
            "Turn it on in the Meshtastic app if you need to send.": "Turn it on in the radio's setup app if you need to send.",
            "This radio's firmware is too old or not Meshtastic.": "This radio's firmware is too old or not supported.",
            "See meshtastic.org and map.meshcore.io.": "See meshtastic.org and map.meshcore.io.",
            "Flash MeshCore.": "Flash MeshCore.",
        ]
        for (input, expected) in cases {
            XCTAssertEqual(RadioNaming.scrub(input), expected)
        }
    }

    func testThisBuildLeavesTheMeshtasticNameOut() {
        // Config/Shared.xcconfig: NEUTRAL_RADIO_NAMES = YES. Set it to NO once permission arrives.
        XCTAssertTrue(RadioNaming.neutral)
        XCTAssertEqual(MeshFirmware.meshtastic.displayName, "LoRa mesh")
        XCTAssertEqual(MeshFirmware.meshcore.displayName, "MeshCore")
        XCTAssertEqual(WatchRelay.networkName("meshtastic", neutral: true), "LoRa mesh")
        XCTAssertEqual(WatchRelay.networkName("meshtastic", neutral: false), "Meshtastic")
        XCTAssertEqual(WatchRelay.networkName("meshcore", neutral: true), "MeshCore")
    }

    /// Every bundled guide, title and checklist, read the way the app shows it.
    func testNoBundledGuideTextStillNamesMeshtastic() throws {
        var texts = GuideStore.allGuides.map { ($0.file, GuideStore.html(for: $0)) }
        texts.append(("titles", GuideStore.allGuides.map(\.title).joined(separator: "\n")))
        texts.append(("checklists", GuideStore.checklists.flatMap { [$0.title] + $0.items }.joined(separator: "\n")))
        for (name, text) in texts {
            // Addresses such as meshtastic.org are lower case and stay.
            XCTAssertFalse(text.contains("Meshtastic"), name)
            for clumsy in ["radio radio", "radio LoRa", "radio node", "LoRa mesh LoRa", "a LoRa mesh is"] {
                XCTAssertFalse(text.localizedCaseInsensitiveContains(clumsy), "\(name): \(clumsy)")
            }
        }
    }
}
