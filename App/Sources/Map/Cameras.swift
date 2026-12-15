// Cameras.swift
// Pocket Nomad - Map module
// SPDX-License-Identifier: Apache-2.0
//
// Surveillance cameras that volunteers have mapped in OpenStreetMap (man_made=surveillance, which includes
// the licence-plate readers mapped by the DeFlock project). They are downloaded through the same free
// Overpass service as the roads, saved in the same 0.05 degree squares, and used offline: as a map layer and
// as something a route can steer around. OSM is volunteer data and incomplete, so the app always says
// "mapped cameras", never "all cameras".

import CoreLocation
import Foundation
import Observation

struct MappedCamera: Codable, Equatable, Sendable, Identifiable {
    enum Kind: String, Codable, Sendable { case alpr, camera }
    var id: Int64
    var lat: Double
    var lon: Double
    var kind: Kind
    /// Who runs it, when OSM says (a city, a company). Never a person.
    var operatorName: String? = nil
    /// Compass direction it faces, when mapped.
    var direction: Double? = nil

    var coordinate: MapShape.Coordinate { .init(latitude: lat, longitude: lon) }
}

enum CameraOverpass {
    /// Outdoor and public cameras. Indoor ones are left out: nobody routes around those.
    static func query(south: Double, west: Double, north: Double, east: Double) -> String {
        "[out:json][timeout:60];node[\"man_made\"=\"surveillance\"][\"surveillance\"!=\"indoor\"](\(south),\(west),\(north),\(east));out;"
    }

    static func parse(_ data: Data) -> [MappedCamera] {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let els = root["elements"] as? [[String: Any]] else { return [] }
        return els.compactMap { e in
            guard e["type"] as? String == "node", let id = (e["id"] as? NSNumber)?.int64Value,
                  let lat = e["lat"] as? Double, let lon = e["lon"] as? Double,
                  let tags = e["tags"] as? [String: Any] else { return nil }
            let type = (tags["surveillance:type"] as? String)?.lowercased() ?? "camera"
            if type == "guard" { return nil } // a human guard, not a camera
            let alpr = type == "alpr" || type == "anpr"
            let op = (tags["operator"] as? String) ?? (tags["manufacturer"] as? String)
            let dir = (tags["camera:direction"] as? String).flatMap(Double.init) ?? (tags["direction"] as? String).flatMap(Double.init)
            return MappedCamera(id: id, lat: (lat * 1e6).rounded() / 1e6, lon: (lon * 1e6).rounded() / 1e6,
                                kind: alpr ? .alpr : .camera, operatorName: op, direction: dir)
        }
    }
}

/// Finds cameras near a road segment. A camera "sees" a road within `reach` metres.
struct CameraIndex: Sendable {
    /// How close a road has to run for the camera to count (a plate reader watches one lane; a dome sees a block).
    static let reach = 30.0
    /// Extra routing cost for passing one camera: about a quarter of an hour. Soft, so a long detour is not forced.
    static let penaltySeconds = 450.0

    let cameras: [MappedCamera]
    private var grid: [Int64: [Int]] = [:]

    init(_ cameras: [MappedCamera]) {
        self.cameras = cameras
        for (i, c) in cameras.enumerated() { grid[Self.key(c.lat, c.lon), default: []].append(i) }
    }

    var isEmpty: Bool { cameras.isEmpty }

    // Cells are 0.001 degrees (about 110 m), so a 30 m reach never spans more than a neighbouring cell.
    private static func cell(_ v: Double, offset: Double) -> Int64 { Int64(((v + offset) * 1000).rounded(.down)) }
    private static func key(_ lat: Double, _ lon: Double) -> Int64 { cell(lat, offset: 90) * 1_000_000 + cell(lon, offset: 180) }

    /// Indexes of cameras within `reach` of the straight segment a to b.
    func near(_ a: MapShape.Coordinate, _ b: MapShape.Coordinate) -> [Int] {
        guard !cameras.isEmpty else { return [] }
        let pad = Self.reach / 111_000 * 1.6
        let la0 = Self.cell(min(a.latitude, b.latitude) - pad, offset: 90), la1 = Self.cell(max(a.latitude, b.latitude) + pad, offset: 90)
        let lo0 = Self.cell(min(a.longitude, b.longitude) - pad, offset: 180), lo1 = Self.cell(max(a.longitude, b.longitude) + pad, offset: 180)
        guard (la1 - la0 + 1) * (lo1 - lo0 + 1) < 4000 else { return [] } // absurdly long segment: skip rather than stall
        var hits: [Int] = []
        for la in la0...la1 {
            for lo in lo0...lo1 {
                for i in grid[la * 1_000_000 + lo] ?? [] {
                    if RouteGeometry.distance(from: cameras[i].coordinate, toLine: [a, b]) <= Self.reach { hits.append(i) }
                }
            }
        }
        return hits
    }

    /// The distinct cameras a route passes.
    func passed(by line: [MapShape.Coordinate]) -> [MappedCamera] {
        guard line.count >= 2 else { return [] }
        var seen = Set<Int>()
        for k in 1..<line.count { near(line[k - 1], line[k]).forEach { seen.insert($0) } }
        return seen.sorted().map { cameras[$0] }
    }
}

/// Cameras saved on the phone, one file per road square.
@MainActor
@Observable
final class CameraStore {
    static let shared = CameraStore()
    let folder: URL
    private(set) var cellCount: Int
    private(set) var downloading = false
    private(set) var progress = 0.0
    private(set) var message = ""
    /// Bumps whenever the saved cameras change, so cached routes and layers know to refresh.
    private(set) var version = 0
    private var cachedIndex: CameraIndex?
    /// Every saved camera, for drawing on the map (loaded only while the layer is on).
    private(set) var all: [MappedCamera] = []

    init(folder: URL = URL.applicationSupportDirectory.appending(path: "cameras")) {
        self.folder = folder
        cellCount = Self.count(folder)
    }

    var hasCameras: Bool { cellCount > 0 }

    private static func count(_ folder: URL) -> Int {
        (try? FileManager.default.contentsOfDirectory(atPath: folder.path).filter { $0.hasSuffix(".json") }.count) ?? 0
    }

    private func file(_ c: (lat: Int, lon: Int)) -> URL { folder.appending(path: "\(c.lat)_\(c.lon).json") }

    /// Fetch one square if it is not saved yet. Returns false when the free service could not be reached.
    @discardableResult
    func ensure(cell c: (lat: Int, lon: Int)) async -> Bool {
        if FileManager.default.fileExists(atPath: file(c).path) { return true }
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for attempt in 0..<3 {
            do {
                var req = URLRequest(url: Overpass.endpoint); req.httpMethod = "POST"; req.timeoutInterval = 90
                req.setValue("PocketNomad/1.0 (+https://pocketnomad.us)", forHTTPHeaderField: "User-Agent")
                let q = CameraOverpass.query(south: Double(c.lat) / 20, west: Double(c.lon) / 20, north: Double(c.lat + 1) / 20, east: Double(c.lon + 1) / 20)
                req.httpBody = ("data=" + (q.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "")).data(using: .utf8)
                req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
                let (data, resp) = try await URLSession.shared.data(for: req)
                guard (resp as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
                try JSONEncoder().encode(CameraOverpass.parse(data)).write(to: file(c), options: .atomic)
                cellCount = Self.count(folder); version += 1; cachedIndex = nil
                return true
            } catch { try? await Task.sleep(for: .seconds(Double(5 * (attempt + 1)))) }
        }
        return false
    }

    /// Fetch cameras for every square that already has saved roads (for people who downloaded roads before cameras existed).
    func downloadForSavedRoads(roadsFolder: URL) async {
        guard !downloading else { return }
        downloading = true; progress = 0; message = "Downloading mapped cameras…"
        let names = ((try? FileManager.default.contentsOfDirectory(atPath: roadsFolder.path)) ?? []).filter { $0.hasSuffix(".json") }
        let cells: [(lat: Int, lon: Int)] = names.compactMap { n in
            let p = n.dropLast(5).split(separator: "_")
            guard p.count == 2, let la = Int(p[0]), let lo = Int(p[1]) else { return nil }
            return (la, lo)
        }
        var failures = 0
        for (i, c) in cells.enumerated() {
            let had = FileManager.default.fileExists(atPath: file(c).path)
            if !(await ensure(cell: c)) { failures += 1 }
            if !had { try? await Task.sleep(for: .seconds(1)) } // be gentle with a free public service
            progress = Double(i + 1) / Double(max(1, cells.count))
        }
        message = failures == 0 ? "Saved cameras for \(cells.count) squares." : "\(failures) squares failed (the free service can be busy). Try again later."
        downloading = false
    }

    /// Fetch cameras for the squares around a point (the map's "Get mapped cameras near here").
    func downloadAround(centre: CLLocationCoordinate2D, radiusKm: Double) async {
        guard !downloading else { return }
        downloading = true; progress = 0; message = ""
        let cells = RoadStore.cells(centre: centre, radiusKm: radiusKm)
        for (i, c) in cells.enumerated() {
            let had = FileManager.default.fileExists(atPath: file(c).path)
            await ensure(cell: c)
            if !had { try? await Task.sleep(for: .seconds(1)) }
            progress = Double(i + 1) / Double(max(1, cells.count))
        }
        downloading = false
    }

    func refreshAll() async {
        let folder = self.folder
        all = await Task.detached(priority: .utility) { Self.loadAll(folder) }.value
    }

    func deleteAll() {
        try? FileManager.default.removeItem(at: folder)
        cellCount = 0; version += 1; cachedIndex = nil; all = []; message = ""
    }

    nonisolated static func loadAll(_ folder: URL) -> [MappedCamera] {
        let files = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil).filter { $0.pathExtension == "json" }) ?? []
        var seen = Set<Int64>()
        return files.flatMap { (try? JSONDecoder().decode([MappedCamera].self, from: Data(contentsOf: $0))) ?? [] }.filter { seen.insert($0.id).inserted }
    }

    /// Every saved camera, indexed, built off the main thread and cached until the data changes.
    func index() async -> CameraIndex {
        if let cachedIndex { return cachedIndex }
        let folder = self.folder
        let built = await Task.detached(priority: .userInitiated) { CameraIndex(Self.loadAll(folder)) }.value
        cachedIndex = built
        return built
    }
}
