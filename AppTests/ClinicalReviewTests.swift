import XCTest
@testable import NomadPocket

final class ClinicalReviewTests: XCTestCase {
    func testBundledFileSaysNotYetReviewed() {
        let review = ClinicalReview.load(guidesRoot: GuideStore.root)
        XCTAssertFalse(review.reviewed)
        XCTAssertTrue(review.text.hasPrefix("Not yet reviewed by a licensed clinician."))
    }

    func testSignedReviewShowsTheChosenCredit() {
        let review = ClinicalReview.parse(Data(#"{"reviewed": true, "credit": "a Texas-licensed paramedic", "date": "2027-01-15"}"#.utf8))
        XCTAssertEqual(review.text, "The first-aid guides were reviewed by a Texas-licensed paramedic on 2027-01-15.")
    }

    func testReviewedWithoutACreditStillSaysNotYet() {
        let review = ClinicalReview.parse(Data(#"{"reviewed": true, "credit": null}"#.utf8))
        XCTAssertTrue(review.text.hasPrefix("Not yet reviewed"))
        XCTAssertEqual(ClinicalReview.parse(Data("junk".utf8)), .none)
    }

    func testLinesAreTranslated() throws {
        for lang in ["es", "fr"] {
            let b = try XCTUnwrap(Bundle(path: try XCTUnwrap(Bundle(for: MeshService.self).path(forResource: lang, ofType: "lproj"))))
            for key in ["Clinical review", "The first-aid guides were reviewed by %@ on %@.", "%@ d %@ h", "Orbit data %@", "All satellites (%@)"] {
                XCTAssertNotEqual(b.localizedString(forKey: key, value: "MISSING", table: nil), "MISSING", "\(lang): \(key)")
            }
        }
        XCTAssertEqual(SatellitesView.countdown(2 * 86_400 + 5 * 3600 + 60), "2 d 5 h")
    }
}
