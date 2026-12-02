import XCTest
@testable import NomadPocket

final class DownloadCleanupTests: XCTestCase {
    private var root: URL!
    private var temp: URL { root.appending(path: "tmp") }
    private var resume: URL { root.appending(path: "resume") }

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appending(path: "dlclean-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: temp, withIntermediateDirectories: true)
        try FileManager.default.createDirectory(at: resume, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws { try? FileManager.default.removeItem(at: root) }

    private func partial(_ name: String, bytes: Int = 1000) throws {
        try Data(count: bytes).write(to: temp.appending(path: name))
    }

    private func resumeData(tempName: String) throws -> Data {
        try PropertyListSerialization.data(fromPropertyList: [
            "NSURLSessionDownloadURL": "https://example.org/pack.zim",
            "NSURLSessionResumeInfoTempFileName": tempName,
            "NSURLSessionResumeBytesReceived": 1000,
        ], format: .binary, options: 0)
    }

    private func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }

    func testReadsTheTempFileNameFromResumeData() throws {
        XCTAssertEqual(DownloadCleanup.tempFileName(fromResumeData: try resumeData(tempName: "CFNetworkDownload_ab12.tmp")),
                       "CFNetworkDownload_ab12.tmp")
    }

    func testReadsTheTempFileNameFromAKeyedArchiveLayout() throws {
        // Newer iOS archives resume data; the name then sits in the "$objects" array as a full path.
        let archived = try PropertyListSerialization.data(fromPropertyList: [
            "$archiver": "NSKeyedArchiver",
            "$objects": ["$null", "/private/var/.../CFNetworkDownload_zz99.tmp", 42],
        ], format: .binary, options: 0)
        XCTAssertEqual(DownloadCleanup.tempFileName(fromResumeData: archived), "CFNetworkDownload_zz99.tmp")
    }

    func testGarbageResumeDataHasNoTempName() {
        XCTAssertNil(DownloadCleanup.tempFileName(fromResumeData: Data("not a plist".utf8)))
    }

    func testSweepDeletesOrphansAndKeepsResumablePartials() throws {
        try partial("CFNetworkDownload_keep.tmp")
        try partial("CFNetworkDownload_orphan1.tmp", bytes: 3000)
        try partial("CFNetworkDownload_orphan2.tmp", bytes: 2000)
        try partial("unrelated.txt")
        DownloadCleanup.saveResumeData(try resumeData(tempName: "CFNetworkDownload_keep.tmp"), for: "wiki.zim", resumeDir: resume)

        let freed = DownloadCleanup.sweep(tempDir: temp, resumeDir: resume)

        XCTAssertEqual(freed, 5000)
        XCTAssertTrue(exists(temp.appending(path: "CFNetworkDownload_keep.tmp")))
        XCTAssertFalse(exists(temp.appending(path: "CFNetworkDownload_orphan1.tmp")))
        XCTAssertFalse(exists(temp.appending(path: "CFNetworkDownload_orphan2.tmp")))
        XCTAssertTrue(exists(temp.appending(path: "unrelated.txt")), "only CFNetwork partials are touched")
    }

    func testSweepGivesUpOnResumeDataOlderThanTwoWeeks() throws {
        try partial("CFNetworkDownload_old.tmp")
        DownloadCleanup.saveResumeData(try resumeData(tempName: "CFNetworkDownload_old.tmp"), for: "old.zim", resumeDir: resume)
        let later = Date.now.addingTimeInterval(DownloadCleanup.maxResumeAge + 60)

        DownloadCleanup.sweep(tempDir: temp, resumeDir: resume, now: later)

        XCTAssertFalse(exists(temp.appending(path: "CFNetworkDownload_old.tmp")))
        XCTAssertFalse(exists(DownloadCleanup.resumeFile(for: "old.zim", in: resume)))
    }

    func testResumeDataIsOnlyUsedWhileItsPartialFileExists() throws {
        DownloadCleanup.saveResumeData(try resumeData(tempName: "CFNetworkDownload_gone.tmp"), for: "a.zim", resumeDir: resume)
        XCTAssertNil(DownloadCleanup.usableResumeData(for: "a.zim", tempDir: temp, resumeDir: resume))
        XCTAssertFalse(exists(DownloadCleanup.resumeFile(for: "a.zim", in: resume)), "stale resume data is removed")

        try partial("CFNetworkDownload_here.tmp")
        DownloadCleanup.saveResumeData(try resumeData(tempName: "CFNetworkDownload_here.tmp"), for: "b.zim", resumeDir: resume)
        XCTAssertNotNil(DownloadCleanup.usableResumeData(for: "b.zim", tempDir: temp, resumeDir: resume))
    }

    func testSweepWithNothingThereIsHarmless() {
        let missing = root.appending(path: "nope")
        XCTAssertEqual(DownloadCleanup.sweep(tempDir: missing, resumeDir: missing), 0)
    }
}
