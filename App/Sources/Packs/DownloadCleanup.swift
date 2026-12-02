import Foundation

/// Housekeeping for background downloads.
///
/// When a background download fails part way (Wi-Fi drops, the phone sleeps too long), iOS keeps the partial file in
/// `Library/Caches/com.apple.nsurlsessiond/Downloads/<bundle id>/CFNetworkDownload_*.tmp` and hands the app a small
/// "resume data" blob that points at it. Before this existed the app dropped that blob, so every failed attempt left
/// a dead multi-GB partial file behind (37 GB on one phone, Nov 2026). Now the blob is kept so a retry continues where
/// it stopped, and any partial file nothing points at is deleted.
enum DownloadCleanup {
    /// Partial downloads nobody resumes within this long are given up on.
    static let maxResumeAge: TimeInterval = 14 * 24 * 3600

    /// Where iOS keeps this app's in-progress background downloads.
    static func tempDirectory(bundleID: String = Bundle.main.bundleIdentifier ?? "org.nomadpocket.NomadPocket") -> URL {
        URL.cachesDirectory.appending(path: "com.apple.nsurlsessiond/Downloads/\(bundleID)", directoryHint: .isDirectory)
    }

    /// Where the app keeps resume data, one file per pack: `<pack file name>.resume`.
    static var resumeDirectory: URL {
        URL.applicationSupportDirectory.appending(path: "download-resume", directoryHint: .isDirectory)
    }

    static func resumeFile(for fileName: String, in dir: URL = resumeDirectory) -> URL {
        dir.appending(path: fileName + ".resume")
    }

    /// The partial file a resume-data blob points at (`CFNetworkDownload_XXXX.tmp`), whatever plist layout iOS used.
    static func tempFileName(fromResumeData data: Data) -> String? {
        guard let plist = try? PropertyListSerialization.propertyList(from: data, format: nil) else { return nil }
        return firstTempName(in: plist)
    }

    private static func firstTempName(in value: Any) -> String? {
        switch value {
        case let s as String:
            let name = (s as NSString).lastPathComponent
            return name.hasPrefix("CFNetworkDownload_") && name.hasSuffix(".tmp") ? name : nil
        case let d as [String: Any]:
            if let s = d["NSURLSessionResumeInfoTempFileName"] as? String { return s }
            for v in d.values { if let n = firstTempName(in: v) { return n } }
            return nil
        case let a as [Any]:
            for v in a { if let n = firstTempName(in: v) { return n } }
            return nil
        default:
            return nil
        }
    }

    /// Deletes resume data older than `maxResumeAge`, then every partial file no remaining resume data points at.
    /// Only call this when the background session has no live tasks: a running task's partial file is not referenced
    /// by any resume data yet. Returns the bytes freed.
    @discardableResult
    static func sweep(tempDir: URL = tempDirectory(), resumeDir: URL = resumeDirectory, now: Date = .now) -> Int64 {
        let fm = FileManager.default
        var keep = Set<String>()
        let resumes = (try? fm.contentsOfDirectory(at: resumeDir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
        for url in resumes where url.pathExtension == "resume" {
            let modified = (try? url.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate ?? now
            guard now.timeIntervalSince(modified) < maxResumeAge, let data = try? Data(contentsOf: url),
                  let name = tempFileName(fromResumeData: data) else {
                try? fm.removeItem(at: url)
                continue
            }
            keep.insert(name)
        }
        var freed: Int64 = 0
        let temps = (try? fm.contentsOfDirectory(at: tempDir, includingPropertiesForKeys: [.fileSizeKey])) ?? []
        for url in temps where url.lastPathComponent.hasPrefix("CFNetworkDownload_") && !keep.contains(url.lastPathComponent) {
            let size = Int64((try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize ?? 0)
            if (try? fm.removeItem(at: url)) != nil { freed += size }
        }
        return freed
    }

    /// Saved resume data for a pack, if its partial file still exists. Stale data is deleted.
    static func usableResumeData(for fileName: String, tempDir: URL = tempDirectory(), resumeDir: URL = resumeDirectory) -> Data? {
        let file = resumeFile(for: fileName, in: resumeDir)
        guard let data = try? Data(contentsOf: file) else { return nil }
        if let name = tempFileName(fromResumeData: data),
           FileManager.default.fileExists(atPath: tempDir.appending(path: name).path) {
            return data
        }
        try? FileManager.default.removeItem(at: file)
        return nil
    }

    static func saveResumeData(_ data: Data, for fileName: String, resumeDir: URL = resumeDirectory) {
        try? FileManager.default.createDirectory(at: resumeDir, withIntermediateDirectories: true)
        try? data.write(to: resumeFile(for: fileName, in: resumeDir), options: .atomic)
    }

    static func discardResumeData(for fileName: String, resumeDir: URL = resumeDirectory) {
        try? FileManager.default.removeItem(at: resumeFile(for: fileName, in: resumeDir))
    }
}
