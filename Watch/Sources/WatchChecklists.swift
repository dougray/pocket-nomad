import SwiftUI
import Observation
import WatchConnectivity

/// The watch's copy of the checklist ticks. It works with the phone out of range: taps are
/// saved here and queued to the phone, which sends back its own copy when it has them.
@MainActor @Observable
final class WatchChecklists {
    static let shared = WatchChecklists()

    /// The lists as the phone last sent them, or the bundled ones before the first sync.
    var lists: [Checklist] { snapshot.lists ?? bundled }

    private let bundled: [Checklist] = {
        guard let url = Bundle.main.url(forResource: "Guides", withExtension: nil)?.appending(path: "checklists.json"),
              let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode([Checklist].self, from: data)) ?? []
    }()

    private(set) var snapshot = ChecklistSync.Snapshot()
    @ObservationIgnored private var phoneSnapshot = ChecklistSync.Snapshot()
    @ObservationIgnored private var pending: [ChecklistSync.Toggle] = []
    @ObservationIgnored private let defaults = UserDefaults.standard

    init() {
        phoneSnapshot = ChecklistSync.decode(ChecklistSync.Snapshot.self, defaults.data(forKey: "checklists.phone")) ?? .init()
        pending = ChecklistSync.decode([ChecklistSync.Toggle].self, defaults.data(forKey: "checklists.pending")) ?? []
        rebuild()
    }

    func isChecked(_ item: String, in list: Checklist) -> Bool {
        snapshot.checked[list.id]?.contains(item) ?? false
    }

    func toggle(_ item: String, in list: Checklist) {
        let t = ChecklistSync.Toggle(list: list.id, item: item, checked: !isChecked(item, in: list), at: Date())
        pending.append(t)
        rebuild()
        let session = WCSession.default
        if WCSession.isSupported(), session.activationState == .activated,
           let data = ChecklistSync.encode(t) {
            session.transferUserInfo([ChecklistSync.toggleKey: data])
        }
    }

    /// A snapshot from the phone's application context.
    func receive(_ snapshot: ChecklistSync.Snapshot) {
        guard snapshot.updated >= phoneSnapshot.updated else { return }
        phoneSnapshot = snapshot
        rebuild()
    }

    private func rebuild() {
        let (merged, waiting) = ChecklistSync.merge(phoneSnapshot, pending: pending)
        snapshot = merged
        pending = waiting
        defaults.set(ChecklistSync.encode(phoneSnapshot), forKey: "checklists.phone")
        defaults.set(ChecklistSync.encode(pending), forKey: "checklists.pending")
    }
}

struct ChecklistListView: View {
    @State private var store = WatchChecklists.shared

    var body: some View {
        List(store.lists) { list in
            NavigationLink {
                ChecklistDetailWatchView(list: list)
            } label: {
                let p = ChecklistSync.progress(list, in: store.snapshot)
                HStack {
                    Image(systemName: list.symbol).foregroundStyle(WatchTheme.brandGradient)
                    Text(list.title).font(.headline).lineLimit(2)
                    Spacer(minLength: 4)
                    Text("\(p.done)/\(p.total)").font(.footnote.monospacedDigit())
                        .foregroundStyle(p.total > 0 && p.done == p.total ? .green : .secondary)
                }
            }
            .listRowBackground(RoundedRectangle(cornerRadius: 14).fill(WatchTheme.card))
        }
        .navigationTitle("Checklists")
    }
}

struct ChecklistDetailWatchView: View {
    let list: Checklist
    @State private var store = WatchChecklists.shared

    var body: some View {
        List(ChecklistSync.items(list, in: store.snapshot), id: \.self) { item in
            let on = store.isChecked(item, in: list)
            Button { store.toggle(item, in: list) } label: {
                HStack(alignment: .top, spacing: 8) {
                    Image(systemName: on ? "checkmark.circle.fill" : "circle")
                        .foregroundStyle(on ? .green : .secondary)
                    Text(item).font(.footnote).foregroundStyle(on ? .secondary : .primary).strikethrough(on)
                }
            }
            .accessibilityValue(on ? Text("Checked") : Text("Not checked"))
        }
        .navigationTitle(list.title)
    }
}
