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
}
