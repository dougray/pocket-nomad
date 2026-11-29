// NodeHealth.swift
// Pocket Nomad - Mesh module
// SPDX-License-Identifier: Apache-2.0
//
// How a radio you care about (a solar repeater on a pole, say) is doing: battery and voltage over time from the telemetry it
// announces about itself, and a watch that says when it has gone quiet or run low. Meshtastic only: MeshCore radios do not
// announce telemetry on their own. Kept on this phone only.

import Foundation
import Observation
import UserNotifications

@MainActor
@Observable
final class NodeHealth {
    static let shared: NodeHealth = { let h = NodeHealth(); h.startMonitoring(); return h }()

    struct Sample: Codable, Equatable, Sendable {
        var date: Date
        var battery: Int?
        var voltage: Float?
    }

    enum Status: Equatable {
        case unknown
        case ok
        case lowBattery(percent: Int)
        case quiet(minutes: Int)
    }

    /// Newest last. About a week of 30 minute telemetry, per radio.
    static let maxSamples = 350

    private(set) var samples: [UInt32: [Sample]] = [:]
    private(set) var watched: Set<UInt32> = []
    /// A watched radio is "quiet" when nothing was heard from it for this long. Telemetry usually comes every 30 minutes.
    var quietAfterMinutes: Int { didSet { defaults.set(quietAfterMinutes, forKey: Keys.quiet) } }
    var lowBatteryPercent: Int { didSet { defaults.set(lowBatteryPercent, forKey: Keys.low) } }

    private enum Keys { static let watched = "nodehealth.watched"; static let quiet = "nodehealth.quiet"; static let low = "nodehealth.low" }
    private let defaults: UserDefaults
    private let file: URL?
    private let now: () -> Date
    /// How an alert is delivered: title and body. The app posts a local notification; tests catch it.
    var notify: (_ id: String, _ title: String, _ body: String) -> Void = NodeHealth.postNotification
    private var lastAlert: [UInt32: String] = [:]
    private var monitor: Task<Void, Never>?

    init(defaults: UserDefaults = .standard, file: URL? = NodeHealth.defaultFile, now: @escaping () -> Date = Date.init) {
        self.defaults = defaults
        self.file = file
        self.now = now
        watched = Set((defaults.array(forKey: Keys.watched) as? [Int] ?? []).map { UInt32($0) })
        quietAfterMinutes = defaults.object(forKey: Keys.quiet) as? Int ?? 90
        lowBatteryPercent = defaults.object(forKey: Keys.low) as? Int ?? 20
        if let file, let data = try? Data(contentsOf: file), let decoded = try? JSONDecoder().decode([String: [Sample]].self, from: data) {
            samples = Dictionary(uniqueKeysWithValues: decoded.compactMap { k, v in UInt32(k).map { ($0, v) } })
        }
    }

    static var defaultFile: URL? {
        guard let dir = try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true) else { return nil }
        let mesh = dir.appendingPathComponent("Mesh", isDirectory: true)
        try? FileManager.default.createDirectory(at: mesh, withIntermediateDirectories: true)
        return mesh.appendingPathComponent("health.json")
    }

    // MARK: recording

    /// Adds a reading. Readings less than a minute after the last one, or identical to it, are ignored.
    func record(node: UInt32, battery: Int?, voltage: Float?, at date: Date? = nil) {
        guard battery != nil || voltage != nil else { return }
        let when = date ?? now()
        var list = samples[node] ?? []
        if let last = list.last, abs(when.timeIntervalSince(last.date)) < 60 { return }
        list.append(Sample(date: when, battery: battery, voltage: voltage))
        if list.count > Self.maxSamples { list.removeFirst(list.count - Self.maxSamples) }
        samples[node] = list
        save()
    }

    func history(_ node: UInt32) -> [Sample] { samples[node] ?? [] }

    func forget(_ node: UInt32) { samples[node] = nil; watched.remove(node); persistWatched(); save() }

    // MARK: watching

    func isWatched(_ node: UInt32) -> Bool { watched.contains(node) }

    func setWatched(_ node: UInt32, _ on: Bool) {
        if on { watched.insert(node); requestNotificationPermission() } else { watched.remove(node) }
        persistWatched()
    }

    // MARK: alerts

    /// Checks every watched radio and tells you once when one goes quiet or runs low (and again if it recovers and fails again).
    /// Called each minute and whenever the radios report in, so it also works while the app is in the background with a radio connected.
    func checkAlerts(nodes: [MeshNode]) {
        for num in watched {
            guard let node = nodes.first(where: { $0.num == num }) else { continue }
            let key: String, body: String
            switch status(of: node) {
            case .quiet(let m): key = "quiet"; body = "Not heard for \(m < 120 ? "\(m) minutes" : "\(m / 60) hours")."
            case .lowBattery(let p): key = "low"; body = "Battery is down to \(p)%."
            default: lastAlert[num] = nil; continue
            }
            if lastAlert[num] == key { continue }
            lastAlert[num] = key
            notify("nodehealth.\(num)", node.displayName, body)
        }
        lastAlert = lastAlert.filter { watched.contains($0.key) }
    }

    func startMonitoring() {
        monitor?.cancel()
        monitor = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(60))
                guard let self else { return }
                self.checkAlerts(nodes: MeshService.shared.sortedNodes)
            }
        }
    }

    nonisolated static func postNotification(id: String, title: String, body: String) {
        let content = UNMutableNotificationContent()
        content.title = title; content.body = body; content.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: content, trigger: nil))
    }

    private func requestNotificationPermission() {
        guard Bundle.main.bundleIdentifier != nil, !Self.inTests else { return }
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }

    private static var inTests: Bool { ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil }

    private func persistWatched() { defaults.set(watched.map { Int($0) }.sorted(), forKey: Keys.watched) }

    func status(of node: MeshNode) -> Status {
        guard let heard = node.lastHeard else { return .unknown }
        let quiet = Int(now().timeIntervalSince(heard) / 60)
        if quiet >= quietAfterMinutes { return .quiet(minutes: quiet) }
        if let b = node.batteryLevel, b <= 100, Int(b) <= lowBatteryPercent { return .lowBattery(percent: Int(b)) }
        return .ok
    }

    // MARK: reading the trend

    /// Battery change over the last `hours` hours (positive means charging), or nil without two readings that far apart.
    func batteryChange(_ node: UInt32, hours: Double = 6) -> Int? {
        let list = history(node).filter { $0.battery != nil }
        guard let last = list.last, let lastB = last.battery else { return nil }
        let cutoff = last.date.addingTimeInterval(-hours * 3600)
        guard let first = list.first(where: { $0.date >= cutoff }), first.date < last.date.addingTimeInterval(-1800), let firstB = first.battery else { return nil }
        return lastB - firstB
    }

    /// The lowest battery reading in the history, so you can see how far a night drained it.
    func lowestBattery(_ node: UInt32) -> Int? { history(node).compactMap(\.battery).min() }

    private func save() {
        guard let file else { return }
        let encoded = Dictionary(uniqueKeysWithValues: samples.map { (String($0.key), $0.value) })
        if let data = try? JSONEncoder().encode(encoded) { try? data.write(to: file, options: [.atomic, .completeFileProtectionUnlessOpen]) }
    }
}
