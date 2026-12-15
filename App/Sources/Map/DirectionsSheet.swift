// DirectionsSheet.swift
// Pocket Nomad - Map module
// SPDX-License-Identifier: Apache-2.0

import CoreLocation
import SwiftUI

/// Plan a route to a place on the roads saved on this phone.
struct DirectionsSheet: View {
    let name: String
    let latitude: Double
    let longitude: Double
    @State private var roads = RoadStore.shared
    @State private var compass = NavigationCompass.shared
    @AppStorage("map.travelMode") private var modeRaw = TravelMode.foot.rawValue
    @AppStorage("map.avoidHighways") private var avoidHighways = false
    @AppStorage("map.avoidUnpaved") private var avoidUnpaved = false
    @AppStorage("map.avoidCameras") private var avoidCameras = false
    @State private var cameras = CameraStore.shared
    @State private var route: Route?
    @State private var note = ""
    @State private var planning = false
    @State private var radiusKm = 10.0
    @Environment(\.dismiss) private var dismiss
    private let metric = ConditionsFormat.current.metric
    private var mode: TravelMode { TravelMode(rawValue: modeRaw) ?? .foot }
    private var prefs: RoutePrefs {
        RoutePrefs(avoidHighways: avoidHighways && mode.isMotor, avoidUnpaved: avoidUnpaved && mode.canAvoidUnpaved, avoidCameras: avoidCameras)
    }
    /// A line under the travel picker for the modes that rely on sparse OpenStreetMap tags.
    private var modeHint: LocalizedStringKey? {
        switch mode {
        case .wheelchair: "Avoids steps, steep slopes and rough ground where OpenStreetMap says so. Accessibility is thinly mapped, so check the route yourself. Roads saved before this version lack the details: delete and download them again for the best result."
        case .hike: "Prefers trails and paths, and uses roads only when it has to."
        case .motorcycle: "Drive roads, plus tracks. Respects \"no motorcycles\" where it is mapped."
        default: nil
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("To") { Label(name, systemImage: "mappin.circle.fill") }
                Section {
                    Picker("Travel", selection: $modeRaw) {
                        ForEach(TravelMode.allCases) { Label(LocalizedStringKey($0.label), systemImage: $0.symbol).tag($0.rawValue) }
                    }.pickerStyle(.menu)
                    .onChange(of: modeRaw) { _, _ in route = nil; note = "" }
                } footer: {
                    if let hint = modeHint { Text(hint) }
                }
                Section {
                    if mode.isMotor { Toggle("Avoid highways", isOn: $avoidHighways) }
                    if mode.canAvoidUnpaved { Toggle("Avoid dirt and gravel", isOn: $avoidUnpaved) }
                    Toggle("Avoid mapped cameras", isOn: $avoidCameras)
                } footer: {
                    Text(LocalizedUnits.text(cameras.hasCameras ? "Steers around surveillance cameras that volunteers have mapped in OpenStreetMap. Many cameras are not mapped, so this lowers the number you pass; it cannot promise none." : "Needs camera data: download it below. Only cameras mapped in OpenStreetMap are known, and many are not."))
                }
                .onChange(of: avoidHighways) { _, _ in route = nil }
                .onChange(of: avoidUnpaved) { _, _ in route = nil }
                .onChange(of: avoidCameras) { _, _ in route = nil }
                if !roads.hasRoads { downloadSection }
                else {
                    Section {
                        Button { Task { await plan() } } label: { Label(planning ? "Planning…" : "Plan route from where I am", systemImage: "arrow.triangle.turn.up.right.diamond") }
                            .disabled(planning || compass.location == nil)
                        if compass.location == nil { Text("Waiting for GPS…").font(.footnote).foregroundStyle(.secondary) }
                        if !note.isEmpty { Text(note).font(.footnote).foregroundStyle(.secondary) }
                    }
                }
                if let r = route {
                    Section("Route") {
                        HStack {
                            Text(ShapeMath.distanceText(r.meters, metric: metric)).font(.title3.bold())
                            Spacer()
                            Text(duration(r.seconds)).foregroundStyle(.secondary)
                        }
                        if let n = r.cameras {
                            Label(cameraCountText(n), systemImage: n == 0 ? "checkmark.shield" : "video.fill")
                                .foregroundStyle(n == 0 ? Color.green : Color.orange)
                        }
                        Button { NavigationState.shared.start(name: name, route: r, destination: (latitude, longitude), mode: mode, prefs: prefs); dismiss() } label: { Label("Start", systemImage: "location.north.line.fill") }
                    }
                    Section("Steps") {
                        ForEach(Array(r.steps.enumerated()), id: \.offset) { _, s in
                            HStack { Text(s.text); Spacer(); if s.meters > 0 { Text(ShapeMath.distanceText(s.meters, metric: metric)).foregroundStyle(.secondary) } }
                        }
                    }
                }
                if roads.hasRoads {
                    Section("Saved roads") {
                        Text("\(roads.cellCount) squares (each about 5 km) on this phone.").font(.footnote)
                        Button("Delete saved roads", role: .destructive) { roads.deleteAll(); route = nil }
                    }
                    Section("Mapped cameras") {
                        Text(cameras.hasCameras ? String(format: LocalizedUnits.text("Saved for %@ squares."), "\(cameras.cellCount)") : LocalizedUnits.text("Not saved yet.")).font(.footnote)
                        Button { Task { await cameras.downloadForSavedRoads(roadsFolder: roads.folder) } } label: { Label(LocalizedUnits.text(cameras.downloading ? "Downloading…" : (cameras.hasCameras ? "Update cameras for saved roads" : "Download cameras for saved roads")), systemImage: "video.badge.ellipsis") }
                            .disabled(cameras.downloading)
                        if cameras.downloading { ProgressView(value: cameras.progress) }
                        if !cameras.message.isEmpty { Text(cameras.message).font(.footnote).foregroundStyle(.secondary) }
                        if cameras.hasCameras { Button("Delete saved cameras", role: .destructive) { cameras.deleteAll(); route = nil } }
                    }
                }
                Section { Text("Roads and paths: OpenStreetMap contributors (ODbL), downloaded through the Overpass service. Routes are estimates: check conditions, closures and private land yourself.").font(.caption).foregroundStyle(.secondary) }
            }
            .navigationTitle("Directions")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .onAppear { NavigationCompass.shared.start() }
        }
    }

    private var downloadSection: some View {
        Section {
            Text("Directions work with no signal once the roads around you are saved. Download them while you have signal.").font(.footnote)
            if let c = compass.location?.coordinate {
                Picker("Radius", selection: $radiusKm) { Text("10 km").tag(10.0); Text("25 km").tag(25.0) }.pickerStyle(.segmented)
                Text("Up to about \(Int(roads.estimateMB(centre: c, radiusKm: radiusKm))) MB in a city, much less in the country. The free public service can be slow, so a big area may take several minutes.").font(.footnote).foregroundStyle(.secondary)
                Button { Task { await roads.download(centre: c, radiusKm: radiusKm) } } label: { Label(roads.downloading ? "Downloading…" : "Download roads around me", systemImage: "arrow.down.circle") }
                    .disabled(roads.downloading)
                if roads.downloading { ProgressView(value: roads.progress) }
                if !roads.message.isEmpty { Text(roads.message).font(.footnote).foregroundStyle(.secondary) }
            } else { Text("Waiting for GPS…").font(.footnote).foregroundStyle(.secondary) }
        }
    }

    private func plan() async {
        guard let here = compass.location?.coordinate else { return }
        planning = true; note = ""
        route = await roads.plan(mode: mode, prefs: prefs, from: .init(latitude: here.latitude, longitude: here.longitude), to: .init(latitude: latitude, longitude: longitude))
        if route == nil { note = LocalizedUnits.text("No route found. Either you or the place is outside the saved roads, or they aren't connected for this way of travelling.") }
        planning = false
    }

    private func cameraCountText(_ n: Int) -> String {
        n == 0 ? LocalizedUnits.text("Passes no mapped cameras") : n == 1 ? LocalizedUnits.text("Passes 1 mapped camera") : String(format: LocalizedUnits.text("Passes %@ mapped cameras"), "\(n)")
    }

    private func duration(_ s: Double) -> String {
        let m = Int((s / 60).rounded())
        return m < 60 ? "\(max(1, m)) min" : "\(m / 60) h \(m % 60) min"
    }
}
