import Foundation

/// The sums behind Pocket Calculators. Mirrored in android/.../tools/PocketMath.kt;
/// both are tested with the same values.
enum PocketMath {

    // MARK: Input

    /// A typed number, or nil when it is not one or could be read two ways.
    static func parse(_ text: String, commaIsDecimal: Bool) -> Double? {
        var s = text.trimmingCharacters(in: .whitespaces)
        func matches(_ pattern: String) -> Bool { s.range(of: pattern, options: .regularExpression) != nil }
        if commaIsDecimal {
            if matches(#"^-?[1-9]\d{0,2}\.\d{3}$"#) { return nil }  // 1.000: one, or a thousand?
            if s.contains(",") {
                if s.contains(".") { return nil }
                s = s.replacingOccurrences(of: ",", with: ".")
            }
        } else if matches(#"^-?\d{1,3}(,\d{3})+(\.\d*)?$"#) {
            s = s.replacingOccurrences(of: ",", with: "")
        }
        guard matches(#"^-?(\d+(\.\d*)?|\.\d+)$"#), let value = Double(s), value.isFinite else { return nil }
        return value
    }

    // MARK: Units

    enum Dimension: CaseIterable { case length, weight, volume, temperature, pressure, speed }

    enum Unit: CaseIterable {
        case inch, foot, yard, mile, millimetre, metre, kilometre
        case ounce, pound, gram, kilogram
        case usQuart, usGallon, litre
        case celsius, fahrenheit, kelvin
        case psi, kilopascal, bar, atmosphere
        case mph, kmh, knot, metresPerSecond

        var dimension: Dimension {
            switch self {
            case .inch, .foot, .yard, .mile, .millimetre, .metre, .kilometre: .length
            case .ounce, .pound, .gram, .kilogram: .weight
            case .usQuart, .usGallon, .litre: .volume
            case .celsius, .fahrenheit, .kelvin: .temperature
            case .psi, .kilopascal, .bar, .atmosphere: .pressure
            case .mph, .kmh, .knot, .metresPerSecond: .speed
            }
        }

        /// Size in metres, kilograms, litres, kilopascals or metres per second.
        fileprivate var factor: Double {
            switch self {
            case .inch: 0.0254
            case .foot: 0.3048
            case .yard: 0.9144
            case .mile: 1609.344
            case .millimetre: 0.001
            case .metre: 1
            case .kilometre: 1000
            case .ounce: 0.45359237 / 16
            case .pound: 0.45359237
            case .gram: 0.001
            case .kilogram: 1
            case .usQuart: 3.785411784 / 4
            case .usGallon: 3.785411784
            case .litre: 1
            case .celsius, .fahrenheit, .kelvin: 1  // handled apart: offsets, not factors
            case .psi: 6.894757293
            case .kilopascal: 1
            case .bar: 100
            case .atmosphere: 101.325
            case .mph: 0.44704
            case .kmh: 1 / 3.6
            case .knot: 1852.0 / 3600
            case .metresPerSecond: 1
            }
        }
    }

    static func convert(_ value: Double, from: Unit, to: Unit) -> Double? {
        guard value.isFinite, from.dimension == to.dimension else { return nil }
        guard from.dimension == .temperature else { return finite(value * from.factor / to.factor) }
        let kelvin: Double = switch from {
        case .celsius: value + 273.15
        case .fahrenheit: (value - 32) * 5 / 9 + 273.15
        default: value
        }
        guard kelvin >= -1e-9 else { return nil }  // below absolute zero
        return switch to {
        case .celsius: finite(kelvin - 273.15)
        case .fahrenheit: finite((kelvin - 273.15) * 9 / 5 + 32)
        default: finite(kelvin)
        }
    }

    // MARK: Wire

    /// AWG numbers from 4/0 (-3) to 30.
    static let gauges = -3...30

    /// Solid annealed copper at 20 °C.
    static func ohmsPerMetre(awg: Int) -> Double? {
        guard gauges.contains(awg) else { return nil }
        let millimetres = 0.127 * pow(92, Double(36 - awg) / 39)
        return 0.017241 / (Double.pi / 4 * millimetres * millimetres)
    }

    static func voltageDrop(oneWayMetres: Double, amps: Double, awg: Int) -> Double? {
        guard positive(oneWayMetres, amps), let ohms = ohmsPerMetre(awg: awg) else { return nil }
        return finite(2 * oneWayMetres * amps * ohms)  // out and back
    }

    /// The thinnest wire (highest AWG number) that keeps the drop within the limit.
    static func smallestGauge(oneWayMetres: Double, amps: Double, volts: Double, maxPercent: Double) -> Int? {
        guard positive(volts, maxPercent) else { return nil }
        return gauges.reversed().first { awg in
            guard let drop = voltageDrop(oneWayMetres: oneWayMetres, amps: amps, awg: awg) else { return false }
            return drop / volts * 100 <= maxPercent
        }
    }

    // MARK: Shapes and rope

    static func boxVolume(length: Double, width: Double, height: Double) -> Double? {
        positive(length, width, height) ? finite(length * width * height) : nil
    }

    static func circleArea(diameter: Double) -> Double? {
        positive(diameter) ? finite(Double.pi / 4 * diameter * diameter) : nil
    }

    static func cylinderVolume(diameter: Double, height: Double) -> Double? {
        guard positive(height), let area = circleArea(diameter: diameter) else { return nil }
        return finite(area * height)
    }

    /// A knot is taken to halve the rope's strength.
    static let knotFactor = 0.5

    static func workingLoad(breaking: Double, safetyFactor: Double, knotted: Bool) -> Double? {
        positive(breaking, safetyFactor) ? finite(breaking * (knotted ? knotFactor : 1) / safetyFactor) : nil
    }

    // MARK: Display

    /// Six significant digits, no grouping, so a result can be typed back in.
    static func show(_ value: Double, commaIsDecimal: Bool) -> String {
        let text = value.formatted(.number.precision(.significantDigits(1...6)).grouping(.never).locale(Locale(identifier: "en_US_POSIX")))
        return commaIsDecimal ? text.replacingOccurrences(of: ".", with: ",") : text
    }

    /// -3 is written 4/0, 0 is 1/0.
    static func gaugeName(_ awg: Int) -> String { awg <= 0 ? "\(1 - awg)/0" : "\(awg)" }

    private static func positive(_ values: Double...) -> Bool { values.allSatisfy { $0.isFinite && $0 > 0 } }
    private static func finite(_ value: Double) -> Double? { value.isFinite ? value : nil }
}
