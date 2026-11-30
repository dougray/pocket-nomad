import XCTest
@testable import NomadPocket

/// Weather balloons from SondeHub (real responses, receiver callsigns and positions removed).
final class BalloonTests: XCTestCase {
    private func fixture(_ name: String) throws -> Data {
        try Data(contentsOf: XCTUnwrap(Bundle(for: BalloonTests.self).url(forResource: name, withExtension: nil), name))
    }

    func testParsesSondesAndLandings() throws {
        var list = try ConditionsParsers.parseSondes(fixture("sondehub-sondes.json"))
        XCTAssertEqual(Set(list.map(\.serial)), ["Y2222123", "Y2222045", "Y2134037"])
        let b = try XCTUnwrap(list.first { $0.serial == "Y2222123" })
        XCTAssertEqual(b.type, "RS41-NG")
        XCTAssertEqual(b.altitude, 2510.5, accuracy: 0.1)
        XCTAssertTrue(b.falling)
        XCTAssertFalse(b.onGround)
        XCTAssertEqual(b.frequencyMHz ?? 0, 401.0005, accuracy: 0.0001)
        XCTAssertEqual(b.heardAt.timeIntervalSince1970, ISO8601DateFormatter().date(from: "2026-11-29T14:03:11Z")!.timeIntervalSince1970 + 0.005, accuracy: 0.01)

        let landings = try ConditionsParsers.parseLandings(fixture("sondehub-predictions.json"))
        XCTAssertEqual(landings.count, 3)
        let land = try XCTUnwrap(landings["Y2222123"])
        XCTAssertEqual(land.latitude, 34.79834, accuracy: 0.0001)
        XCTAssertEqual(land.longitude, -95.70386, accuracy: 0.0001)
        XCTAssertEqual(land.time, Date(timeIntervalSince1970: 1_795_961_485))

        for i in list.indices { list[i].landing = landings[list[i].serial] }
        let near = ConditionsParsers.nearestBalloons(list, latitude: 30.27, longitude: -97.74)
        XCTAssertEqual(near.first?.0.serial, "Y2134037", "the one in east Texas is nearest Austin")
        XCTAssertLessThan(near[0].1, near[1].1)
    }

    func testWhereAndBadInput() throws {
        let text = ConditionsParsers.balloonWhere(31.27, -97.74, from: (30.27, -97.74)) { "\(Int($0.rounded())) km" }
        XCTAssertEqual(text, "111 km N")
        XCTAssertThrowsError(try ConditionsParsers.parseSondes(Data("[]".utf8)))
        XCTAssertEqual(try ConditionsParsers.parseSondes(Data("{}".utf8)), [])
    }

    /// The new strings reach Spanish and French (keys exactly as SwiftUI and String(localized:) look them up).
    func testNewStringsAreTranslated() throws {
        for (lang, want) in [("es", "La radio %@ no está conectada"), ("fr", "La radio %@ n'est pas connectée")] {
            let path = try XCTUnwrap(Bundle(for: MeshService.self).path(forResource: lang, ofType: "lproj"), lang)
            let b = try XCTUnwrap(Bundle(path: path))
            XCTAssertEqual(b.localizedString(forKey: "%@ radio isn't connected", value: "MISSING", table: nil), want)
            for key in ["Weather balloons", "Weather balloons (Conditions)", "Probably landed %@ from you, about %@",
                        "Predicted to land %@ from you, %@", "last heard at %@", "%@ up", "falling", "rising",
                        "landed ~%@", "lands %@", "Mesh radio", "Companion radio",
                        "None heard within %@ in the past 6 hours. Weather offices launch them about 6 AM and 6 PM local time."] {
                XCTAssertNotEqual(b.localizedString(forKey: key, value: "MISSING", table: nil), "MISSING", "\(lang): \(key)")
            }
        }
    }

    /// Relative ages and compass points have Spanish and French forms, and stay English here.
    func testAgesAndCompassPointsAreTranslated() throws {
        for (lang, ago, west) in [("es", "hace %@ h", "O"), ("fr", "il y a %@ h", "O")] {
            let path = try XCTUnwrap(Bundle(for: MeshService.self).path(forResource: lang, ofType: "lproj"), lang)
            let b = try XCTUnwrap(Bundle(path: path))
            XCTAssertEqual(b.localizedString(forKey: "%@ h ago", value: "MISSING", table: nil), ago)
            XCTAssertEqual(b.localizedString(forKey: "W", value: "MISSING", table: nil), west)
            for key in ["just now", "%@ min ago", "%@ d ago", "SSW", "SW", "WSW", "WNW", "NW", "NNW"] {
                XCTAssertNotEqual(b.localizedString(forKey: key, value: "MISSING", table: nil), "MISSING", "\(lang): \(key)")
            }
        }
        for (lang, rises) in [("es", "Sale por el %@, culmina a %@° hacia el %@, se pone por el %@"),
                              ("fr", "Se lève au %@, culmine à %@° vers le %@, se couche au %@")] {
            let path = try XCTUnwrap(Bundle(for: MeshService.self).path(forResource: lang, ofType: "lproj"), lang)
            let b = try XCTUnwrap(Bundle(path: path))
            XCTAssertEqual(b.localizedString(forKey: "Rises %@, peaks %@° to the %@, sets %@", value: "MISSING", table: nil), rises)
            for key in ["%@ · %@ min · peaks %@°", "overhead now", "in %@"] {
                XCTAssertNotEqual(b.localizedString(forKey: key, value: "MISSING", table: nil), "MISSING", "\(lang): \(key)")
            }
        }
        XCTAssertEqual(LocalizedUnits.age(seconds: 3 * 3600 + 5), "3 h ago")
        XCTAssertEqual(LocalizedUnits.age(seconds: 30), "just now")
        XCTAssertEqual(CoordinateFormat.cardinal(225), "SW")
    }

}
