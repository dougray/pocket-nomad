import Foundation

/// The clinician sign-off on the first-aid guides, from Guides/clinical-review.json (shared with
/// Android). Until someone signs, the About screen says so plainly.
struct ClinicalReview: Codable, Equatable, Sendable {
    var reviewed: Bool
    var credit: String?
    var date: String?

    static let none = ClinicalReview(reviewed: false, credit: nil, date: nil)

    static func parse(_ data: Data) -> ClinicalReview {
        (try? JSONDecoder().decode(ClinicalReview.self, from: data)) ?? .none
    }

    static func load(guidesRoot: URL) -> ClinicalReview {
        (try? Data(contentsOf: guidesRoot.appending(path: "clinical-review.json"))).map(parse) ?? .none
    }

    /// The About-screen line, in the reader's language.
    var text: String {
        if reviewed, let credit, !credit.isEmpty {
            return String(format: LocalizedUnits.text("The first-aid guides were reviewed by %@ on %@."), credit, date ?? "")
        }
        return LocalizedUnits.text("Not yet reviewed by a licensed clinician. The first-aid guides were checked against published guidelines (2024 American Heart Association and Red Cross first aid, 2025 CPR).")
    }
}
