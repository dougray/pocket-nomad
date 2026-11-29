import XCTest
@testable import NomadPocket

@MainActor
final class NodeHealthTests: XCTestCase {
    private func store(now: @escaping () -> Date = Date.init) -> NodeHealth {
        let d = UserDefaults(suiteName: "nodehealth-\(UUID().uuidString)")!
        return NodeHealth(defaults: d, file: nil, now: now)
    }

    func testTelemetryPacketDecodes() throws {
        var w = MeshProtoWriter()
        var m = MeshPBDeviceMetrics()
        m.batteryLevel = 87; m.voltage = 4.05; m.channelUtilization = 6.5; m.airUtilTx = 1.25; m.uptimeSeconds = 90_000
        w.writeFixed32IfNonZero(1, 1_793_975_400)
        w.writeBytes(2, m.encode())
        let t = try MeshPBTelemetry.decode(w.data)
        XCTAssertEqual(t.time, 1_793_975_400)
        XCTAssertEqual(t.deviceMetrics?.batteryLevel, 87)
        XCTAssertEqual(t.deviceMetrics?.voltage ?? 0, 4.05, accuracy: 0.001)
        XCTAssertEqual(t.deviceMetrics?.channelUtilization ?? 0, 6.5, accuracy: 0.001)
        XCTAssertEqual(t.deviceMetrics?.airUtilTx ?? 0, 1.25, accuracy: 0.001)
        XCTAssertEqual(t.deviceMetrics?.uptimeSeconds, 90_000)
        XCTAssertEqual(MeshPort(rawValue: 67), .telemetry)
    }

    func testHistoryDedupesCapsAndTracksTrend() {
        var clock = Date(timeIntervalSince1970: 1_000_000)
        let h = store { clock }
        h.record(node: 7, battery: 50, voltage: 3.9)
        h.record(node: 7, battery: 51, voltage: 3.9, at: clock.addingTimeInterval(30))   // under a minute later: ignored
        XCTAssertEqual(h.history(7).count, 1)
        for i in 1...400 { h.record(node: 7, battery: 50 + i % 10, voltage: nil, at: clock.addingTimeInterval(Double(i) * 1800)) }
        XCTAssertEqual(h.history(7).count, NodeHealth.maxSamples)
        h.record(node: 9, battery: nil, voltage: nil)
        XCTAssertTrue(h.history(9).isEmpty)
        // a night's drain, then a day's charge
        let t = store { clock }
        let base = clock
        for (i, b) in [80, 70, 60, 50, 40, 45, 60, 80].enumerated() { t.record(node: 3, battery: b, voltage: nil, at: base.addingTimeInterval(Double(i) * 3600 * 2)) }
        XCTAssertEqual(t.lowestBattery(3), 40)
        XCTAssertEqual(t.batteryChange(3, hours: 6), 40)   // the reading 6 h before the last one was 40, now 80
    }

    func testStatusQuietAndLowBattery() {
        var clock = Date(timeIntervalSince1970: 2_000_000)
        let h = store { clock }
        var n = MeshNode(num: 5)
        XCTAssertEqual(h.status(of: n), .unknown)
        n.lastHeard = clock.addingTimeInterval(-10 * 60); n.batteryLevel = 80
        XCTAssertEqual(h.status(of: n), .ok)
        n.batteryLevel = 15
        XCTAssertEqual(h.status(of: n), .lowBattery(percent: 15))
        n.batteryLevel = 101   // plugged in
        XCTAssertEqual(h.status(of: n), .ok)
        clock = clock.addingTimeInterval(3 * 3600)
        if case .quiet(let m) = h.status(of: n) { XCTAssertEqual(m, 190) } else { XCTFail("should be quiet") }
    }

    func testAlertsFireOnceThenResetOnRecovery() {
        var clock = Date(timeIntervalSince1970: 3_000_000)
        let h = store { clock }
        var sent: [(String, String)] = []
        h.notify = { _, title, body in sent.append((title, body)) }
        var n = MeshNode(num: 8); n.longName = "POLE-1"; n.lastHeard = clock; n.batteryLevel = 80
        h.setWatched(8, true)
        h.checkAlerts(nodes: [n])
        XCTAssertTrue(sent.isEmpty)
        n.batteryLevel = 12
        h.checkAlerts(nodes: [n]); h.checkAlerts(nodes: [n])
        XCTAssertEqual(sent.count, 1); XCTAssertEqual(sent[0].0, "POLE-1"); XCTAssertTrue(sent[0].1.contains("12%"))
        n.batteryLevel = 70
        h.checkAlerts(nodes: [n])                       // recovered: reset
        clock = clock.addingTimeInterval(3 * 3600)
        h.checkAlerts(nodes: [n])                       // now quiet
        XCTAssertEqual(sent.count, 2); XCTAssertTrue(sent[1].1.contains("hours"))
        h.checkAlerts(nodes: [n])
        XCTAssertEqual(sent.count, 2)
        var other = MeshNode(num: 99); other.lastHeard = Date(timeIntervalSince1970: 0)
        h.checkAlerts(nodes: [n, other])                // a radio you do not watch never alerts
        XCTAssertEqual(sent.count, 2)
    }

    func testWatchListIsKept() {
        let d = UserDefaults(suiteName: "nodehealth-\(UUID().uuidString)")!
        let h = NodeHealth(defaults: d, file: nil)
        h.setWatched(42, true); h.setWatched(43, true); h.setWatched(43, false)
        XCTAssertTrue(h.isWatched(42)); XCTAssertFalse(h.isWatched(43))
        XCTAssertTrue(NodeHealth(defaults: d, file: nil).isWatched(42))
    }
}
