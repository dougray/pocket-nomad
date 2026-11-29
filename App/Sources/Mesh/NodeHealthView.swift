// NodeHealthView.swift
// Pocket Nomad - Mesh module
// SPDX-License-Identifier: Apache-2.0

import Charts
import SwiftUI

/// Battery, voltage and uptime of one radio over time, with a watch switch. For a solar repeater: charging in the day, draining at night.
struct NodeHealthView: View {
    let node: MeshNode
    @State private var health = NodeHealth.shared
    @State private var mesh = MeshService.shared
    @Environment(\.dismiss) private var dismiss

    private var live: MeshNode { mesh.sortedNodes.first { $0.num == node.num && $0.firmware == node.firmware } ?? node }

    private func statusLabel(_ s: NodeHealth.Status) -> (text: LocalizedStringKey, symbol: String, color: Color) {
        switch s {
        case .unknown: ("Not heard yet", "questionmark.circle", .secondary)
        case .ok: ("Working", "checkmark.circle.fill", .green)
        case .lowBattery(let p): ("Battery low (\(p)%)", "battery.25", .orange)
        case .quiet(let m): ("Quiet for \(m < 120 ? "\(m) min" : "\(m / 60) h")", "wifi.slash", .red)
        }
    }

    var body: some View {
        let n = live
        let samples = health.history(n.num)
        let battery = samples.compactMap { s in s.battery.map { (s.date, $0) } }
        let volts = samples.compactMap { s in s.voltage.map { (s.date, Double($0)) } }
        NavigationStack {
            Form {
                Section {
                    let st = statusLabel(health.status(of: n))
                    Label(st.text, systemImage: st.symbol).foregroundStyle(st.color).font(.headline)
                    if let heard = n.lastHeard { LabeledContent("Last heard", value: heard.meshRelative) }
                    if let b = n.batteryLevel { LabeledContent("Battery", value: b > 100 ? "Plugged in" : "\(b)%") }
                    if let v = n.voltage { LabeledContent("Voltage", value: String(format: "%.2f V", v)) }
                    if let u = n.uptimeSeconds { LabeledContent("Up for", value: uptime(u)) }
                    if let c = n.channelUtilization { LabeledContent("Channel busy", value: String(format: "%.0f%%", c)) }
                    if let a = n.airUtilTx { LabeledContent("Transmitting", value: String(format: "%.1f%% of the time", a)) }
                } header: { Text(n.displayName) }

                if battery.count >= 2 {
                    Section("Battery over time") {
                        Chart(battery, id: \.0) { LineMark(x: .value("Time", $0.0), y: .value("Battery %", min($0.1, 100))).interpolationMethod(.monotone) }
                            .chartYScale(domain: 0...100)
                            .frame(height: 160)
                        if let low = health.lowestBattery(n.num) { LabeledContent("Lowest seen", value: "\(low)%") }
                        if let change = health.batteryChange(n.num) {
                            LabeledContent("Last 6 hours", value: change == 0 ? "No change" : (change > 0 ? "Up \(change)%" : "Down \(-change)%"))
                        }
                    }
                } else {
                    Section { Text("No battery history yet. A radio announces its battery about every 30 minutes; keep your phone connected and it fills in.").foregroundStyle(.secondary) }
                }
                if volts.count >= 2 {
                    Section("Voltage over time") {
                        Chart(volts, id: \.0) { LineMark(x: .value("Time", $0.0), y: .value("Volts", $0.1)).interpolationMethod(.monotone) }
                            .chartYScale(domain: .automatic(includesZero: false))
                            .frame(height: 140)
                    }
                }
                Section {
                    Toggle("Watch this radio", isOn: Binding(get: { health.isWatched(n.num) }, set: { health.setWatched(n.num, $0) }))
                    Stepper("Quiet after \(health.quietAfterMinutes) min", value: $health.quietAfterMinutes, in: 30...720, step: 30)
                    Stepper("Low battery at \(health.lowBatteryPercent)%", value: $health.lowBatteryPercent, in: 5...50, step: 5)
                } footer: {
                    Text("A watched radio shows at the top of the Nodes list and says when it has gone quiet or run low. A solar radio should climb by day and fall at night; if each night dips lower than the last, it needs more panel or battery.")
                }
                Section {
                    Button("Forget this history", role: .destructive) { health.forget(n.num) }
                }
            }
            .navigationTitle("Power and Health")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }

    private func uptime(_ seconds: UInt32) -> String {
        let d = seconds / 86400, h = (seconds % 86400) / 3600, m = (seconds % 3600) / 60
        return d > 0 ? "\(d) d \(h) h" : (h > 0 ? "\(h) h \(m) min" : "\(m) min")
    }
}

/// The watched radios, with how each is doing, at the top of the Nodes list.
struct WatchedNodesSection: View {
    let nodes: [MeshNode]
    var open: (MeshNode) -> Void
    @State private var health = NodeHealth.shared

    var body: some View {
        let watched = nodes.filter { health.isWatched($0.num) }
        if !watched.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text("Watching").font(.headline)
                ForEach(watched, id: \.listID) { node in
                    let status = health.status(of: node)
                    Button { open(node) } label: {
                        HStack {
                            Image(systemName: icon(status)).foregroundStyle(color(status))
                            VStack(alignment: .leading) {
                                Text(node.displayName).font(.body.weight(.semibold))
                                Text(describe(status, node)).font(.footnote).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(.secondary)
                        }
                        .padding(14)
                        .background(Theme.card, in: RoundedRectangle(cornerRadius: MeshUI.corner))
                    }
                    .buttonStyle(.plain)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func icon(_ s: NodeHealth.Status) -> String {
        switch s { case .ok: "checkmark.circle.fill"; case .lowBattery: "battery.25"; case .quiet: "wifi.slash"; case .unknown: "questionmark.circle" }
    }
    private func color(_ s: NodeHealth.Status) -> Color {
        switch s { case .ok: .green; case .lowBattery: .orange; case .quiet: .red; case .unknown: .secondary }
    }
    private func describe(_ s: NodeHealth.Status, _ n: MeshNode) -> String {
        let battery = n.batteryLevel.map { $0 > 100 ? "plugged in" : "battery \($0)%" } ?? "no battery reading"
        switch s {
        case .ok: return battery.capitalized(with: nil)
        case .lowBattery(let p): return "Battery low: \(p)%"
        case .quiet(let m): return "Not heard for \(m < 120 ? "\(m) min" : "\(m / 60) h"); \(battery)"
        case .unknown: return "Not heard yet"
        }
    }
}
