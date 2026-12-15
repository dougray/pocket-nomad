import XCTest
@testable import NomadPocket

final class PocketMathTests: XCTestCase {
    func testParse() {
        XCTAssertEqual(PocketMath.parse("1,5", commaIsDecimal: true), 1.5)
        XCTAssertEqual(PocketMath.parse("1,000", commaIsDecimal: false), 1000)
        XCTAssertEqual(PocketMath.parse("1.5", commaIsDecimal: true), 1.5)
        XCTAssertNil(PocketMath.parse("1.000", commaIsDecimal: true))  // ambiguous: refuse
        XCTAssertEqual(PocketMath.parse(" 2.5 ", commaIsDecimal: false), 2.5)
        for bad in ["", "abc", "1,5", "1.2.3", "inf", "nan", "1e999"] {
            XCTAssertNil(PocketMath.parse(bad, commaIsDecimal: false), bad)
        }
    }

    func testConvert() {
        XCTAssertEqual(PocketMath.convert(1, from: .foot, to: .metre)!, 0.3048, accuracy: 1e-9)
        XCTAssertEqual(PocketMath.convert(100, from: .pound, to: .kilogram)!, 45.359237, accuracy: 1e-6)
        XCTAssertEqual(PocketMath.convert(1, from: .usGallon, to: .litre)!, 3.785411784, accuracy: 1e-9)
        XCTAssertEqual(PocketMath.convert(212, from: .fahrenheit, to: .celsius)!, 100, accuracy: 1e-9)
        XCTAssertEqual(PocketMath.convert(-40, from: .celsius, to: .fahrenheit)!, -40, accuracy: 1e-9)
        XCTAssertEqual(PocketMath.convert(100, from: .psi, to: .kilopascal)!, 689.4757, accuracy: 1e-3)
        XCTAssertEqual(PocketMath.convert(60, from: .mph, to: .kmh)!, 96.56064, accuracy: 1e-6)
        XCTAssertNil(PocketMath.convert(1, from: .foot, to: .pound))
        XCTAssertNil(PocketMath.convert(-273.16, from: .celsius, to: .kelvin))
    }

    func testWire() {
        XCTAssertEqual(PocketMath.ohmsPerMetre(awg: 12)!, 0.0052107, accuracy: 1e-6)
        XCTAssertEqual(PocketMath.voltageDrop(oneWayMetres: 30, amps: 10, awg: 12)!, 3.1264, accuracy: 1e-3)
        XCTAssertEqual(PocketMath.smallestGauge(oneWayMetres: 30, amps: 10, volts: 12, maxPercent: 3), 2)
        XCTAssertEqual(PocketMath.smallestGauge(oneWayMetres: 10, amps: 15, volts: 120, maxPercent: 3), 15)
        XCTAssertNil(PocketMath.smallestGauge(oneWayMetres: 5000, amps: 100, volts: 12, maxPercent: 3))
        XCTAssertNil(PocketMath.voltageDrop(oneWayMetres: 0, amps: 10, awg: 12))
        XCTAssertNil(PocketMath.ohmsPerMetre(awg: 31))
    }

    func testShapesAndRope() {
        XCTAssertEqual(PocketMath.boxVolume(length: 2, width: 3, height: 4), 24)
        XCTAssertEqual(PocketMath.cylinderVolume(diameter: 1, height: 1)!, Double.pi / 4, accuracy: 1e-9)
        XCTAssertEqual(PocketMath.circleArea(diameter: 2)!, Double.pi, accuracy: 1e-9)
        XCTAssertNil(PocketMath.boxVolume(length: -1, width: 3, height: 4))
        XCTAssertNil(PocketMath.boxVolume(length: 1e200, width: 1e200, height: 1))
        XCTAssertEqual(PocketMath.workingLoad(breaking: 5000, safetyFactor: 10, knotted: false), 500)
        XCTAssertEqual(PocketMath.workingLoad(breaking: 5000, safetyFactor: 10, knotted: true), 250)
        XCTAssertNil(PocketMath.workingLoad(breaking: 5000, safetyFactor: 0, knotted: false))
    }

    func testHowNumbersAndGaugesAreShown() {
        XCTAssertEqual(PocketMath.show(0.3048, commaIsDecimal: false), "0.3048")
        XCTAssertEqual(PocketMath.show(1.5, commaIsDecimal: true), "1,5")
        XCTAssertEqual(PocketMath.show(96.56064, commaIsDecimal: false), "96.5606")
        XCTAssertEqual(PocketMath.show(1234567, commaIsDecimal: false), "1234570")
        XCTAssertEqual(PocketMath.show(0, commaIsDecimal: false), "0")
        XCTAssertEqual(PocketMath.gaugeName(-3), "4/0")
        XCTAssertEqual(PocketMath.gaugeName(0), "1/0")
        XCTAssertEqual(PocketMath.gaugeName(12), "12")
    }

    func testCalculatorQuestions() {
        XCTAssertEqual(ToolKind.related(to: "what is the voltage drop over 100 feet"), .calculators)
        XCTAssertEqual(ToolKind.related(to: "convert feet to metres"), .calculators)
        XCTAssertEqual(ToolKind.related(to: "safe working load of this rope"), .calculators)
        XCTAssertEqual(ToolKind.related(to: "bleach per gallon of water"), .water)
    }

    func testGuideGroupsKeepIndexOrder() throws {
        let json = #"[{"id":"a","title":"A","summary":"","file":"a.html","group":"Math"},{"id":"b","title":"B","summary":"","file":"b.html","group":"Math"},{"id":"c","title":"C","summary":"","file":"c.html","group":"Wire"},{"id":"d","title":"D","summary":"","file":"d.html"}]"#
        let guides = try JSONDecoder().decode([Guide].self, from: Data(json.utf8))
        let grouped = Guide.grouped(guides).map { "\($0.name ?? "-"):\($0.guides.map(\.id).joined())" }
        XCTAssertEqual(grouped, ["Math:ab", "Wire:c", "-:d"])
    }

    func testEmergenciesBeatReferenceTables() async {
        await GuideStore.prepareIndex()
        for q in ["How do I stop severe bleeding?", "someone is choking", "electric shock from a wire", "rope burn",
                  "battery acid in my eye", "concrete burn", "stepped on a nail", "fell off the roof",
                  "trench collapsed on someone", "swallowed paint thinner", "burn from hot metal",
                  "metal shaving in my eye", "brake fluid in my eye",
                  "mixed bleach and ammonia and cannot breathe", "carbon monoxide poisoning headache",
                  "frostbite in the wind chill", "heat stroke on a hot humid day", "struck by lightning in a storm"] {
            // Guides only: whatever books the device has installed are not what this checks.
            let hits = await SearchService.shared.search(q, limit: 40).compactMap { hit -> (String, Double)? in
                if case .guide(let path) = hit.ref { return (path, hit.score) }
                return nil
            }
            guard let path = hits.first?.0 else { return XCTFail(q) }
            XCTAssertFalse(path.hasPrefix("reference/"), "\(q): \(hits.prefix(4))")
        }
    }

    func testPlainReferenceQuestionsStillFindTheTable() async {
        await GuideStore.prepareIndex()
        let hits = await SearchService.shared.search("tap drill size for 1/4-20", limit: 40)
        guard case .guide(let path)? = hits.first(where: { if case .guide = $0.ref { return true } else { return false } })?.ref else { return XCTFail() }
        XCTAssertEqual(path, "reference/drill-tap.html")
    }
}
