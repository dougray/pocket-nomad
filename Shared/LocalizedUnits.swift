import Foundation

/// Short words that are built from numbers at run time ("3 h ago", "SW"), sent through the
/// Localizable tables so Spanish and French screens don't fall back to English. Targets with no
/// table (the watch) and the English app show the English text unchanged.
enum LocalizedUnits {
    static func text(_ english: String) -> String { NSLocalizedString(english, comment: "") }

    /// "just now", "12 min ago", "3 h ago", "2 d ago".
    static func age(seconds: Double) -> String {
        let s = max(0, seconds)
        if s < 90 { return text("just now") }
        if s < 3600 { return String(format: text("%@ min ago"), "\(Int(s / 60))") }
        if s < 86_400 { return String(format: text("%@ h ago"), "\(Int(s / 3600))") }
        return String(format: text("%@ d ago"), "\(Int(s / 86_400))")
    }

    /// A compass point such as "SW", in the reader's language ("SO" in Spanish and French).
    static func compass(_ english: String) -> String { text(english) }
}
