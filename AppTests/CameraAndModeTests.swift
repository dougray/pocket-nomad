import UIKit
import XCTest
@testable import NomadPocket

final class CameraAndModeTests: XCTestCase {
    private func coord(_ lat: Double, _ lon: Double) -> MapShape.Coordinate { .init(latitude: lat, longitude: lon) }

    /// A way along the given points, node ids made from the coordinates so crossing ways share nodes.
    private func way(_ id: Int64, _ hw: String, _ pts: [(Double, Double)], name: String = "", oneway: Bool = false,
                     unpaved: Bool? = nil, wheelchair: String? = nil, incline: Double? = nil, smoothness: String? = nil, motorcycle: String? = nil) -> RoadWay {
        RoadWay(id: id, highway: hw, name: name.isEmpty ? "W\(id)" : name, oneway: oneway,
                nodes: pts.map { Int64(($0.0 * 1e5).rounded()) * 1_000_000 + Int64((-$0.1 * 1e5).rounded()) },
                lat: pts.map(\.0), lon: pts.map(\.1), unpaved: unpaved, wheelchair: wheelchair, incline: incline, smoothness: smoothness, motorcycle: motorcycle)
    }

    // MARK: cameras

    func testParseCameras() throws {
        let json = """
        {"elements":[
         {"type":"node","id":1,"lat":30.1,"lon":-97.1,"tags":{"man_made":"surveillance","surveillance:type":"ALPR","manufacturer":"Flock Safety","camera:direction":"90"}},
         {"type":"node","id":2,"lat":30.2,"lon":-97.2,"tags":{"man_made":"surveillance","surveillance":"public","camera:type":"dome","operator":"City of Example"}},
         {"type":"node","id":3,"lat":30.3,"lon":-97.3,"tags":{"man_made":"surveillance","surveillance:type":"guard"}},
         {"type":"way","id":4,"tags":{"man_made":"surveillance"}}]}
        """
        let cams = CameraOverpass.parse(Data(json.utf8))
        XCTAssertEqual(cams.map(\.id), [1, 2])
        XCTAssertEqual(cams[0].kind, .alpr)
        XCTAssertEqual(cams[0].direction, 90)
        XCTAssertEqual(cams[1].kind, .camera)
        XCTAssertEqual(cams[1].operatorName, "City of Example")
        XCTAssertTrue(CameraOverpass.query(south: 1, west: 2, north: 3, east: 4).contains("\"surveillance\"!=\"indoor\""))
    }

    func testIndexFindsCamerasWithinReach() {
        let near = MappedCamera(id: 1, lat: 30.00005, lon: -97.002, kind: .camera)     // about 5 m off the road
        let far = MappedCamera(id: 2, lat: 30.001, lon: -97.002, kind: .alpr)          // about 110 m off
        let idx = CameraIndex([near, far])
        XCTAssertEqual(idx.near(coord(30, -97), coord(30, -97.004)), [0])
        XCTAssertEqual(idx.passed(by: [coord(30, -97), coord(30, -97.002), coord(30, -97.004)]).map(\.id), [1], "counted once, not once per segment")
        XCTAssertTrue(CameraIndex([]).near(coord(0, 0), coord(1, 1)).isEmpty)
    }

    // Two roads from A to B: a short one past a camera and a longer one without.
    private func cameraWorld() -> (ways: [RoadWay], cams: CameraIndex) {
        let direct = way(1, "residential", [(30.0, -97.0), (30.0, -97.002), (30.0, -97.004)])
        let detour = way(2, "residential", [(30.0, -97.0), (30.001, -97.0), (30.001, -97.004), (30.0, -97.004)])
        return ([direct, detour], CameraIndex([MappedCamera(id: 9, lat: 30.00005, lon: -97.002, kind: .alpr)]))
    }

    func testAvoidCamerasTakesTheDetourAndCountsCameras() throws {
        let (ways, cams) = cameraWorld()
        let a = coord(30.0, -97.0), b = coord(30.0, -97.004)
        let plain = try XCTUnwrap(RoadGraph(ways: ways, mode: .car, cameras: cams).route(from: a, to: b))
        XCTAssertEqual(plain.cameras, 1, "counts the camera even when not avoiding")
        XCTAssertLessThan(plain.meters, 400)
        let avoid = try XCTUnwrap(RoadGraph(ways: ways, mode: .car, prefs: RoutePrefs(avoidCameras: true), cameras: cams).route(from: a, to: b))
        XCTAssertEqual(avoid.cameras, 0)
        XCTAssertGreaterThan(avoid.meters, plain.meters + 150)
        XCTAssertEqual(avoid.seconds, avoid.meters / 9, accuracy: 3, "the penalty steers the route but is never counted as trip time")
        XCTAssertNil(RoadGraph(ways: ways, mode: .car).route(from: a, to: b)?.cameras, "no camera data saved: no count")
    }

    func testAvoidCamerasIsSoftWhenThereIsNoOtherWay() throws {
        let direct = way(1, "residential", [(30.0, -97.0), (30.0, -97.002), (30.0, -97.004)])
        let cams = CameraIndex([MappedCamera(id: 9, lat: 30.00005, lon: -97.002, kind: .camera)])
        let r = try XCTUnwrap(RoadGraph(ways: [direct], mode: .foot, prefs: RoutePrefs(avoidCameras: true), cameras: cams).route(from: coord(30, -97), to: coord(30, -97.004)))
        XCTAssertEqual(r.cameras, 1)
    }

    // MARK: modes

    func testSymbolsExist() {
        for m in TravelMode.allCases { XCTAssertNotNil(UIImage(systemName: m.symbol), "\(m.rawValue): \(m.symbol)") }
    }

    func testWheelchairAvoidsStepsAndSteepAndRough() throws {
        let a = coord(30.0, -97.0), b = coord(30.0, -97.002)
        func route(_ w: RoadWay, mode: TravelMode = .wheelchair) -> Route? { RoadGraph(ways: [w], mode: mode).route(from: a, to: b) }
        let pts = [(30.0, -97.0), (30.0, -97.002)]
        XCTAssertNotNil(route(way(1, "footway", pts)))
        XCTAssertNotNil(route(way(1, "steps", pts), mode: .foot))
        XCTAssertNil(route(way(1, "steps", pts)))
        XCTAssertNil(route(way(1, "footway", pts, wheelchair: "no")))
        XCTAssertNil(route(way(1, "footway", pts, incline: 12)))
        XCTAssertNotNil(route(way(1, "footway", pts, incline: 5)))
        XCTAssertNil(route(way(1, "footway", pts, smoothness: "very_bad")))
        XCTAssertNil(route(way(1, "footway", pts, unpaved: true)))
        XCTAssertNil(route(way(1, "path", pts)), "an unmapped path is not assumed to suit wheels")
        XCTAssertNotNil(route(way(1, "path", pts, wheelchair: "yes")))
    }

    func testWheelchairTakesTheRampNotTheStairs() throws {
        let stairs = way(1, "steps", [(30.0, -97.0), (30.0, -97.002)])
        let ramp = way(2, "footway", [(30.0, -97.0), (30.001, -97.001), (30.0, -97.002)])
        let r = try XCTUnwrap(RoadGraph(ways: [stairs, ramp], mode: .wheelchair).route(from: coord(30, -97), to: coord(30, -97.002)))
        XCTAssertGreaterThan(r.meters, 230)
        let walk = try XCTUnwrap(RoadGraph(ways: [stairs, ramp], mode: .foot).route(from: coord(30, -97), to: coord(30, -97.002)))
        XCTAssertLessThan(walk.meters, 200)
    }

    func testHikePrefersTheTrailOverALongerRoad() throws {
        // Road is shorter, the trail a bit longer: a hiker takes the trail, a walker the road.
        let road = way(1, "residential", [(30.0, -97.0), (30.0, -97.004)])
        let trail = way(2, "path", [(30.0, -97.0), (30.0005, -97.002), (30.0, -97.004)])
        let a = coord(30, -97), b = coord(30, -97.004)
        let hike = try XCTUnwrap(RoadGraph(ways: [road, trail], mode: .hike).route(from: a, to: b))
        let walk = try XCTUnwrap(RoadGraph(ways: [road, trail], mode: .foot).route(from: a, to: b))
        XCTAssertGreaterThan(hike.meters, walk.meters)
        XCTAssertNil(RoadGraph(ways: [way(3, "motorway", [(30.0, -97.0), (30.0, -97.004)])], mode: .hike).route(from: a, to: b))
    }

    func testMotorcycleRulesAndOneways() throws {
        let a = coord(30, -97), b = coord(30, -97.002)
        let pts = [(30.0, -97.0), (30.0, -97.002)]
        func route(_ w: RoadWay, _ m: TravelMode) -> Route? { RoadGraph(ways: [w], mode: m).route(from: a, to: b) }
        XCTAssertNotNil(route(way(1, "tertiary", pts), .motorcycle))
        XCTAssertNil(route(way(1, "tertiary", pts, motorcycle: "no"), .motorcycle))
        XCTAssertNotNil(route(way(1, "tertiary", pts, motorcycle: "no"), .car))
        XCTAssertNil(route(way(1, "path", pts), .motorcycle))
        XCTAssertNotNil(route(way(1, "path", pts, motorcycle: "yes"), .motorcycle))
        XCTAssertNotNil(route(way(1, "track", pts), .motorcycle))
        // One-way streets bind motorcycles like cars, not hikers.
        let one = way(2, "residential", [(30.0, -97.002), (30.0, -97.0)], oneway: true)
        // (Against the one-way a motorcycle has nowhere to go: the points snap to the same corner, zero metres.)
        XCTAssertEqual(RoadGraph(ways: [one], mode: .motorcycle).route(from: a, to: b)?.meters ?? 0, 0)
        XCTAssertGreaterThan(RoadGraph(ways: [one], mode: .hike).route(from: a, to: b)?.meters ?? 0, 150)
    }

    func testAvoidHighwaysAppliesToMotorcycles() {
        let hw = way(1, "motorway", [(30.0, -97.0), (30.0, -97.004)], oneway: false)
        let a = coord(30, -97), b = coord(30, -97.004)
        XCTAssertNotNil(RoadGraph(ways: [hw], mode: .motorcycle).route(from: a, to: b))
        XCTAssertNil(RoadGraph(ways: [hw], mode: .motorcycle, prefs: RoutePrefs(avoidHighways: true)).route(from: a, to: b))
    }

    // MARK: tags and saved squares

    func testParseKeepsUnpavedAndAccessibilityTags() {
        let json = """
        {"elements":[{"type":"way","id":7,"nodes":[1,2],"geometry":[{"lat":30.0,"lon":-97.0},{"lat":30.0,"lon":-97.001}],
         "tags":{"highway":"service","surface":"gravel","wheelchair":"limited","incline":"6%","smoothness":"intermediate","motorcycle":"no"}}]}
        """
        let w = Overpass.parse(Data(json.utf8))
        XCTAssertEqual(w.count, 1)
        XCTAssertEqual(w[0].unpaved, true, "dirt and gravel used to be dropped on the way into the saved square")
        XCTAssertEqual(w[0].wheelchair, "limited")
        XCTAssertEqual(w[0].incline, 6)
        XCTAssertEqual(w[0].smoothness, "intermediate")
        XCTAssertEqual(w[0].motorcycle, "no")
        XCTAssertEqual(RoadWay.parseIncline("-10 %"), 10)
        XCTAssertNil(RoadWay.parseIncline("up"))
    }

    func testAvoidUnpavedNowSkipsGravel() {
        let gravel = way(1, "service", [(30.0, -97.0), (30.0, -97.002)], unpaved: true)
        let a = coord(30, -97), b = coord(30, -97.002)
        XCTAssertNotNil(RoadGraph(ways: [gravel], mode: .car).route(from: a, to: b))
        XCTAssertNil(RoadGraph(ways: [gravel], mode: .car, prefs: RoutePrefs(avoidUnpaved: true)).route(from: a, to: b))
    }

    func testSquaresSavedByOlderVersionsStillLoad() throws {
        let old = #"[{"id":1,"highway":"residential","name":"Main","oneway":false,"nodes":[1,2],"lat":[30.0,30.0],"lon":[-97.0,-97.001]}]"#
        let ways = try JSONDecoder().decode([RoadWay].self, from: Data(old.utf8))
        XCTAssertNil(ways[0].wheelchair)
        XCTAssertNil(ways[0].incline)
        let again = try JSONDecoder().decode([RoadWay].self, from: JSONEncoder().encode(ways))
        XCTAssertEqual(again, ways)
    }

    @MainActor func testCameraStoreSavesLoadsAndDeletes() async throws {
        let dir = FileManager.default.temporaryDirectory.appending(path: "cams-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: dir) }
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let cams = [MappedCamera(id: 1, lat: 30.01, lon: -97.01, kind: .alpr, operatorName: "X", direction: 10), MappedCamera(id: 2, lat: 30.02, lon: -97.02, kind: .camera)]
        try JSONEncoder().encode(cams).write(to: dir.appending(path: "600_-1941.json"))
        try JSONEncoder().encode([cams[0]]).write(to: dir.appending(path: "600_-1942.json")) // a camera on a square edge, saved twice
        let store = CameraStore(folder: dir)
        XCTAssertTrue(store.hasCameras)
        XCTAssertEqual(CameraStore.loadAll(dir).count, 2, "duplicates across squares are merged")
        let idx = await store.index()
        XCTAssertEqual(idx.cameras.count, 2)
        store.deleteAll()
        XCTAssertFalse(store.hasCameras)
        XCTAssertTrue(store.all.isEmpty)
    }
}
