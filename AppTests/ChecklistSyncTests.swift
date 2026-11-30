import XCTest
@testable import NomadPocket

final class ChecklistSyncTests: XCTestCase {
    private let t0 = Date(timeIntervalSince1970: 1_800_000_000)
    private let list = Checklist(id: "go-bag", title: "Go-Bag", symbol: "backpack.fill", items: ["Water", "Food", "Radio"])

    func testWatchTapShowsUntilThePhoneHasIt() {
        let tap = ChecklistSync.Toggle(list: "go-bag", item: "Water", checked: true, at: t0.addingTimeInterval(10))
        // The phone's copy is older than the tap: the tap still shows and stays pending.
        var phone = ChecklistSync.Snapshot(updated: t0)
        var (merged, waiting) = ChecklistSync.merge(phone, pending: [tap])
        XCTAssertEqual(merged.checked["go-bag"], ["Water"])
        XCTAssertEqual(waiting, [tap])
        // The phone applied it: its snapshot is at least as new, so nothing is pending.
        ChecklistSync.apply(tap, to: &phone.checked)
        phone.updated = tap.at
        (merged, waiting) = ChecklistSync.merge(phone, pending: [tap])
        XCTAssertEqual(merged.checked["go-bag"], ["Water"])
        XCTAssertTrue(waiting.isEmpty)
    }

    func testOlderSnapshotCannotUndoATap() {
        let on = ChecklistSync.Toggle(list: "go-bag", item: "Food", checked: true, at: t0.addingTimeInterval(5))
        let off = ChecklistSync.Toggle(list: "go-bag", item: "Food", checked: false, at: t0.addingTimeInterval(6))
        let (merged, waiting) = ChecklistSync.merge(.init(checked: ["go-bag": ["Food"]], updated: t0), pending: [on, off])
        XCTAssertEqual(merged.checked["go-bag"], [])
        XCTAssertEqual(waiting.count, 2)
    }

    func testProgressCountsCustomItemsAndIgnoresStaleTicks() {
        let snap = ChecklistSync.Snapshot(checked: ["go-bag": ["Water", "Knife", "Gone"]], custom: ["go-bag": ["Knife", "Water"]])
        XCTAssertEqual(ChecklistSync.items(list, in: snap), ["Water", "Food", "Radio", "Knife"])
        let p = ChecklistSync.progress(list, in: snap)
        XCTAssertEqual(p.done, 2)
        XCTAssertEqual(p.total, 4)
    }

    func testSnapshotAndToggleSurviveTheTrip() throws {
        let snap = ChecklistSync.Snapshot(checked: ["a": ["x"]], custom: ["a": ["y"]], updated: t0, lists: [list])
        XCTAssertEqual(ChecklistSync.decode(ChecklistSync.Snapshot.self, ChecklistSync.encode(snap)), snap)
        let tap = ChecklistSync.Toggle(list: "a", item: "x", checked: false, at: t0)
        let info: [String: Any] = [ChecklistSync.toggleKey: try XCTUnwrap(ChecklistSync.encode(tap))]
        XCTAssertEqual(ChecklistSync.decode(ChecklistSync.Toggle.self, info[ChecklistSync.toggleKey]), tap)
        XCTAssertNil(ChecklistSync.decode(ChecklistSync.Toggle.self, "not data"))
    }

    func testOldChecklistFileStillLoads() throws {
        let old = Data(#"{"checked":{"go-bag":["Water"]},"custom":{}}"#.utf8)
        let state = try JSONDecoder().decode(ChecklistState.self, from: old)
        XCTAssertNil(state.updated)
        XCTAssertEqual(state.snapshot.updated, .distantPast)
        XCTAssertEqual(state.snapshot.checked["go-bag"], ["Water"])
    }
}
