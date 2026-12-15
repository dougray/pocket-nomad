import SwiftUI

/// Four shop and field sums. The math is in Shared/PocketMath.swift.
struct PocketCalculatorsView: View {
    var body: some View {
        List {
            NavigationLink { UnitConverterView() } label: { Label("Unit Converter", systemImage: "arrow.left.arrow.right") }
            NavigationLink { VoltageDropView() } label: { Label("Voltage Drop", systemImage: "bolt.fill") }
            NavigationLink { ShapeVolumeView() } label: { Label("Area & Volume", systemImage: "cube") }
            NavigationLink { RopeLoadView() } label: { Label("Rope Working Load", systemImage: "scalemass") }
        }
        .navigationTitle("Pocket Calculators")
    }
}

/// The separator the keypad types, which follows the phone's region rather than the app language.
private var commaIsDecimal: Bool { Locale.current.decimalSeparator == "," }
private func number(_ text: String) -> Double? { PocketMath.parse(text, commaIsDecimal: commaIsDecimal) }
private func positive(_ text: String) -> Double? { number(text).flatMap { $0 > 0 ? $0 : nil } }
private func show(_ value: Double) -> String { PocketMath.show(value, commaIsDecimal: commaIsDecimal) }

private struct NumberField: View {
    let title: LocalizedStringKey
    @Binding var text: String
    var signed = false

    var body: some View {
        LabeledContent(title) {
            TextField("0", text: $text)
                .keyboardType(signed ? .numbersAndPunctuation : .decimalPad)
                .multilineTextAlignment(.trailing)
        }
    }
}

private enum LengthUnit: String, CaseIterable, Identifiable {
    case ft, m
    var id: Self { self }
    func metres(_ value: Double) -> Double { self == .m ? value : value * 0.3048 }
}

private struct LengthUnitPicker: View {
    @Binding var unit: LengthUnit

    var body: some View {
        Picker("Unit", selection: $unit) { ForEach(LengthUnit.allCases) { Text(verbatim: $0.rawValue).tag($0) } }
            .pickerStyle(.segmented)
    }
}

private extension PocketMath.Unit {
    var symbol: String {
        switch self {
        case .inch: "in"
        case .foot: "ft"
        case .yard: "yd"
        case .mile: "mi"
        case .millimetre: "mm"
        case .metre: "m"
        case .kilometre: "km"
        case .ounce: "oz"
        case .pound: "lb"
        case .gram: "g"
        case .kilogram: "kg"
        case .usQuart: "qt (US)"
        case .usGallon: "gal (US)"
        case .litre: "L"
        case .celsius: "°C"
        case .fahrenheit: "°F"
        case .kelvin: "K"
        case .psi: "psi"
        case .kilopascal: "kPa"
        case .bar: "bar"
        case .atmosphere: "atm"
        case .mph: "mph"
        case .kmh: "km/h"
        case .knot: "kn"
        case .metresPerSecond: "m/s"
        }
    }
}

private extension PocketMath.Dimension {
    var title: LocalizedStringKey {
        switch self {
        case .length: "Length"
        case .weight: "Weight"
        case .volume: "Volume"
        case .temperature: "Temperature"
        case .pressure: "Pressure"
        case .speed: "Speed"
        }
    }

    var units: [PocketMath.Unit] { PocketMath.Unit.allCases.filter { $0.dimension == self } }
}

struct UnitConverterView: View {
    @State private var dimension = PocketMath.Dimension.length
    @State private var from = PocketMath.Unit.foot
    @State private var to = PocketMath.Unit.metre
    @State private var text = "1"

    var body: some View {
        Form {
            Section {
                Picker("Measure", selection: $dimension) { ForEach(PocketMath.Dimension.allCases, id: \.self) { Text($0.title).tag($0) } }
                NumberField(title: "Value", text: $text, signed: true)
                Picker("From", selection: $from) { ForEach(dimension.units, id: \.self) { Text(verbatim: $0.symbol).tag($0) } }
                Picker("To", selection: $to) { ForEach(dimension.units, id: \.self) { Text(verbatim: $0.symbol).tag($0) } }
            }
            Section("Result") {
                if let value = number(text), let result = PocketMath.convert(value, from: from, to: to) {
                    Text(verbatim: "\(show(result)) \(to.symbol)").font(.title.bold()).textSelection(.enabled)
                } else {
                    Text("Enter a number.").foregroundStyle(.secondary)
                }
            }
        }
        .scrollDismissesKeyboard(.immediately)
        .navigationTitle("Unit Converter")
        .onChange(of: dimension) {
            let units = dimension.units
            from = units[0]
            to = units.count > 1 ? units[1] : units[0]
        }
    }
}

struct VoltageDropView: View {
    @State private var length = ""
    @State private var unit = LengthUnit.ft
    @State private var amps = ""
    @State private var volts = "12"
    @State private var awg = 12
    @State private var percent = 3

    var body: some View {
        Form {
            Section {
                NumberField(title: "One-way length", text: $length)
                LengthUnitPicker(unit: $unit)
                NumberField(title: "Current (A)", text: $amps)
                NumberField(title: "Supply voltage (V)", text: $volts)
                Picker("Wire gauge (AWG)", selection: $awg) { ForEach(Array(PocketMath.gauges), id: \.self) { Text(verbatim: PocketMath.gaugeName($0)).tag($0) } }
                Picker("Largest drop allowed", selection: $percent) { ForEach([1, 2, 3, 5, 10], id: \.self) { Text(verbatim: "\($0)%").tag($0) } }
            }
            Section {
                if let l = positive(length), let a = positive(amps), let v = positive(volts),
                   let drop = PocketMath.voltageDrop(oneWayMetres: unit.metres(l), amps: a, awg: awg) {
                    LabeledContent("Drop") { Text(verbatim: "\(show(drop)) V  ·  \(show(drop / v * 100))%").bold() }
                    if let best = PocketMath.smallestGauge(oneWayMetres: unit.metres(l), amps: a, volts: v, maxPercent: Double(percent)) {
                        Text(verbatim: String(format: tr("Thinnest wire within %@ (voltage drop only): AWG %@"), "\(percent)%", PocketMath.gaugeName(best)))
                    } else {
                        Text("No gauge up to 4/0 meets that.")
                    }
                } else {
                    Text("Enter a number above zero.").foregroundStyle(.secondary)
                }
            } footer: {
                Text("Solid copper at 20 °C. This does not say the wire can safely carry the current.")
            }
        }
        .scrollDismissesKeyboard(.immediately)
        .navigationTitle("Voltage Drop")
    }
}

struct ShapeVolumeView: View {
    private enum Shape: CaseIterable { case box, cylinder, circle
        var title: LocalizedStringKey { switch self { case .box: "Box"; case .cylinder: "Cylinder"; case .circle: "Circle" } }
    }

    @State private var shape = Shape.box
    @State private var unit = LengthUnit.ft
    @State private var length = ""
    @State private var width = ""
    @State private var height = ""
    @State private var diameter = ""

    private func metres(_ text: String) -> Double? { positive(text).map(unit.metres) }

    private var volume: Double? {
        switch shape {
        case .box:
            guard let l = metres(length), let w = metres(width), let h = metres(height) else { return nil }
            return PocketMath.boxVolume(length: l, width: w, height: h)
        case .cylinder:
            guard let d = metres(diameter), let h = metres(height) else { return nil }
            return PocketMath.cylinderVolume(diameter: d, height: h)
        case .circle:
            return nil
        }
    }

    var body: some View {
        Form {
            Section {
                Picker("Shape", selection: $shape) { ForEach(Shape.allCases, id: \.self) { Text($0.title).tag($0) } }
                    .pickerStyle(.segmented)
                LengthUnitPicker(unit: $unit)
                if shape == .box {
                    NumberField(title: "Length", text: $length)
                    NumberField(title: "Width", text: $width)
                } else {
                    NumberField(title: "Diameter", text: $diameter)
                }
                if shape != .circle { NumberField(title: "Height", text: $height) }
            }
            Section("Result") {
                if shape == .circle, let area = metres(diameter).flatMap(PocketMath.circleArea) {
                    LabeledContent("Area") { Text(verbatim: "\(show(area)) m²  ·  \(show(area / (0.3048 * 0.3048))) ft²") }
                } else if let v = volume {
                    LabeledContent("Volume") { Text(verbatim: "\(show(v)) m³  ·  \(show(v / (0.3048 * 0.3048 * 0.3048))) ft³") }
                    LabeledContent("US gallons") { Text(verbatim: show(v * 1000 / 3.785411784)) }
                    LabeledContent("Litres") { Text(verbatim: show(v * 1000)) }
                    // Water at about 1000 kg per cubic metre.
                    LabeledContent("Water weight") { Text(verbatim: "\(show(v * 1000)) kg  ·  \(show(v * 1000 / 0.45359237)) lb") }
                } else {
                    Text("Enter a number above zero.").foregroundStyle(.secondary)
                }
            }
        }
        .scrollDismissesKeyboard(.immediately)
        .navigationTitle("Area & Volume")
    }
}

struct RopeLoadView: View {
    @State private var breaking = ""
    @State private var factor = 10
    @State private var knotted = false

    var body: some View {
        Form {
            Section {
                NumberField(title: "Breaking strength", text: $breaking)
                Picker("Safety factor", selection: $factor) { ForEach([5, 10, 15], id: \.self) { Text(verbatim: "\($0)").tag($0) } }
                Toggle("Knotted", isOn: $knotted)
            }
            Section {
                if let b = positive(breaking),
                   let load = PocketMath.workingLoad(breaking: b, safetyFactor: Double(factor), knotted: knotted) {
                    LabeledContent("Working load") { Text(verbatim: show(load)).font(.title.bold()) }
                } else {
                    Text("Enter a number above zero.").foregroundStyle(.secondary)
                }
                Label("Not for lifting or holding people.", systemImage: "exclamationmark.triangle.fill").foregroundStyle(Theme.danger)
            } footer: {
                Text("Use the breaking strength on the rope's label; the result is in the same unit. A knot is taken to halve the rope's strength.")
            }
        }
        .scrollDismissesKeyboard(.immediately)
        .navigationTitle("Rope Working Load")
    }
}
