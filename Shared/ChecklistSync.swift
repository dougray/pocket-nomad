import Foundation

/// One bundled checklist (Guides/checklists.json). The phone and the watch both ship the file.
struct Checklist: Codable, Identifiable, Hashable, Sendable {
    let id: String
    let title: String
    let symbol: String
    let items: [String]
}

/// Keeps checklist ticks the same on the phone and the watch.
///
/// The phone owns the ticks. It sends a snapshot of them (and the user's own items) to the
/// watch in its application context. A tap on the watch changes the watch's copy at once and
/// queues a `Toggle` to the phone with `transferUserInfo`, which arrives even if the phone is
/// out of range at the time. Toggles stay pending on the watch until a snapshot at least as
/// new comes back, so an older snapshot can't undo a tap.
enum ChecklistSync {
    /// Key for the snapshot inside the phone's application context.
    static let contextKey = "checklists"
    /// Key for a toggle in a `transferUserInfo` dictionary.
    static let toggleKey = "checklistToggle"

    struct Snapshot: Codable, Equatable, Sendable {
        var checked: [String: Set<String>] = [:]
        var custom: [String: [String]] = [:]
        /// When the phone last changed anything.
        var updated: Date = .distantPast
        /// The lists as the phone shows them (item text is the tick key, and a store build may
        /// word one item differently), so the watch ticks the very same text.
        var lists: [Checklist]? = nil
    }

    struct Toggle: Codable, Equatable, Sendable {
        let list: String
        let item: String
        let checked: Bool
        let at: Date
    }

    static func apply(_ toggle: Toggle, to checked: inout [String: Set<String>]) {
        var set = checked[toggle.list] ?? []
        if toggle.checked { set.insert(toggle.item) } else { set.remove(toggle.item) }
        checked[toggle.list] = set
    }

    /// The watch's view: the phone's snapshot with any taps it hasn't confirmed yet on top.
    /// Returns the merged snapshot and the toggles still waiting.
    static func merge(_ snapshot: Snapshot, pending: [Toggle]) -> (Snapshot, [Toggle]) {
        let waiting = pending.filter { $0.at > snapshot.updated }
        var merged = snapshot
        for t in waiting { apply(t, to: &merged.checked) }
        return (merged, waiting)
    }

    /// Every item of a list: the bundled ones, then the user's own.
    static func items(_ list: Checklist, in snapshot: Snapshot) -> [String] {
        list.items + (snapshot.custom[list.id] ?? []).filter { !list.items.contains($0) }
    }

    /// "3/12" style progress, counting only items that still exist.
    static func progress(_ list: Checklist, in snapshot: Snapshot) -> (done: Int, total: Int) {
        let all = items(list, in: snapshot)
        let ticked = snapshot.checked[list.id] ?? []
        return (all.filter(ticked.contains).count, all.count)
    }

    static func encode<T: Encodable>(_ value: T) -> Data? { try? JSONEncoder().encode(value) }
    static func decode<T: Decodable>(_ type: T.Type, _ data: Any?) -> T? {
        guard let data = data as? Data else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }
}
