import Foundation
import CryptoKit
import Security

let fm = FileManager.default
let app = URL(fileURLWithPath: CommandLine.arguments[0]).resolvingSymlinksInPath()
    .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
let parent = app.deletingLastPathComponent()
let configFile = "Contents/Resources/desktop-channel.json"
let decoder = JSONDecoder()
struct Channel: Decodable {
    let enabled, isolated: Bool
    let version, source: String
    let publicKey: Data
}
struct Envelope: Decodable { let body, signature: Data }
struct Release: Codable, Equatable {
    let version, platform, arch, url, sha256: String
    let size: Int, yanked: Bool, signature: Data
}
struct Manifest: Codable {
    let product, channel, source: String
    let expires: Int, releases: [Release]
}
struct Result: Encodable { let origin: String, manifest: Manifest }
struct Failure: Error { let reason: String }
func require(_ ok: Bool, _ reason: String) throws {
    if !ok { throw Failure(reason: reason) }
}
func requireLocalStore(_ local: URL) throws {
    var info = stat()
    if lstat(local.path, &info) != 0 {
        try require(errno == ENOENT, "Cannot inspect local store")
        return
    }
    try require(local.resolvingSymlinksInPath().path == local.path && (info.st_mode & S_IFMT) == S_IFDIR,
                "Invalid local store directory")
}
func channel(_ bundle: URL) throws -> Channel {
    let config = try decoder.decode(Channel.self, from: Data(contentsOf: bundle.appendingPathComponent(configFile)))
    let info = try PropertyListSerialization.propertyList(from: Data(contentsOf: bundle.appendingPathComponent("Contents/Info.plist")), format: nil) as? [String: Any]
    try require(config.enabled && info?["CFBundleShortVersionString"] as? String == config.version &&
                info?["CFBundleIdentifier"] as? String == "com.zihao.my-agent-runner", "Wrong Desktop bundle")
    return config
}

@discardableResult
func run(_ executable: String, _ arguments: [String], timeout: Double = 120) throws -> Data {
    let task = Process(), done = DispatchSemaphore(value: 0), pipe = Pipe()
    task.executableURL = URL(fileURLWithPath: executable)
    task.arguments = arguments
    task.standardOutput = pipe
    task.standardInput = FileHandle.nullDevice
    task.terminationHandler = { _ in done.signal() }
    try task.run()
    if done.wait(timeout: .now() + timeout) == .timedOut {
        if task.isRunning { kill(task.processIdentifier, SIGKILL) }
        throw Failure(reason: "Timed out: \(executable)")
    }
    try require(task.terminationStatus == 0, "Failed: \(executable)")
    return pipe.fileHandleForReading.readDataToEndOfFile()
}

func verify(_ digest: Data, _ signature: Data, _ config: Channel) throws {
    let attributes = [kSecAttrKeyType: kSecAttrKeyTypeRSA, kSecAttrKeyClass: kSecAttrKeyClassPublic] as CFDictionary
    guard let key = SecKeyCreateWithData(config.publicKey as CFData, attributes, nil),
          SecKeyGetBlockSize(key) >= 384,
          SecKeyVerifySignature(key, .rsaSignatureDigestPKCS1v15SHA256, digest as CFData, signature as CFData, nil)
    else { throw Failure(reason: "Invalid Desktop signature") }
}

func check(_ config: Channel) throws -> Result {
    guard var url = URLComponents(string: config.source), url.host != nil, url.user == nil, url.password == nil,
          url.query == nil, url.fragment == nil, url.path.hasSuffix("/manifest.json"),
          url.scheme == "https" || (config.isolated && url.host == "127.0.0.1" && url.scheme == "http")
    else { throw Failure(reason: "Invalid channel") }
    url.path = ""
    let temp = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    defer { try? fm.removeItem(at: temp) }
    let status = try run("/usr/bin/curl", ["-q", "-fsS", "--max-time", "12", "--max-filesize", "1048576",
        "-H", "Cache-Control: no-cache, no-store", "-o", temp.path, "-w", "%{http_code}", "--", config.source], timeout: 15)
    try require(status == Data("200".utf8), "Unexpected channel response")
    let envelope = try decoder.decode(Envelope.self, from: Data(contentsOf: temp))
    try verify(Data(SHA256.hash(data: envelope.body)), envelope.signature, config)
    let body = try decoder.decode(Manifest.self, from: envelope.body)
    let now = Int(Date().timeIntervalSince1970)
    try require(body.product == "my-agent-desktop" && body.channel == "stable" && body.source == config.source &&
                body.expires > now && body.expires <= now + 31 * 86400, "Wrong or expired channel")
    var seen = Set<String>()
    for entry in body.releases {
        let name = "desktop-\(entry.version)-macos-arm64.zip"
        try require(entry.platform == "macos" && entry.arch == "arm64" && seen.insert(entry.version).inserted &&
                    entry.version.range(of: #"\A(0|[1-9][0-9]{0,3})(\.(0|[1-9][0-9]{0,3})){2}\z"#, options: .regularExpression) != nil &&
                    entry.url == String(config.source.dropLast("manifest.json".count)) + name &&
                    (1...1073741824).contains(entry.size), "Invalid release")
    }
    return Result(origin: url.string!, manifest: body)
}

func install(_ config: Channel, _ payload: URL, _ data: URL, _ lockPath: String) throws {
    let lock = open(lockPath, O_RDWR | O_NOFOLLOW | O_CLOEXEC)
    defer { if lock >= 0 { close(lock) } }
    try require(lock >= 0 && flock(lock, LOCK_EX | LOCK_NB) == 0, "Runner is active")
    let version = payload.deletingLastPathComponent().lastPathComponent
    guard let release = try check(config).manifest.releases.first(where: { $0.version == version && !$0.yanked }),
          version.compare(config.version, options: .numeric) == .orderedDescending
    else { throw Failure(reason: "Withdrawn or old release") }
    let stage = parent.appendingPathComponent(".desktop-\(UUID().uuidString)")
    try fm.createDirectory(at: stage, withIntermediateDirectories: false, attributes: [.posixPermissions: 0o700])
    defer { try? fm.removeItem(at: stage) }
    let zip = stage.appendingPathComponent("desktop.zip")
    let attrs = try fm.attributesOfItem(atPath: payload.path)
    try require(attrs[.type] as? FileAttributeType == .typeRegular && attrs[.size] as? Int == release.size, "Wrong ZIP size")
    try fm.copyItem(at: payload, to: zip)
    let digest = Data(SHA256.hash(data: try Data(contentsOf: zip, options: .mappedIfSafe)))
    try verify(digest, release.signature, config)
    try require(digest.map { String(format: "%02x", $0) }.joined() == release.sha256, "Wrong ZIP digest")
    try run("/usr/bin/ditto", ["-x", "-k", zip.path, stage.path])
    let candidate = stage.appendingPathComponent("My Agent Runner.app")
    try run("/usr/bin/codesign", ["--verify", "--deep", "--strict", candidate.path])
    if !config.isolated {
        var current: SecStaticCode?, replacement: SecStaticCode?, requirement: SecRequirement?
        guard SecStaticCodeCreateWithPath(app as CFURL, [], &current) == errSecSuccess, let current,
              SecStaticCodeCreateWithPath(candidate as CFURL, [], &replacement) == errSecSuccess, let replacement,
              SecCodeCopyDesignatedRequirement(current, [], &requirement) == errSecSuccess, let requirement,
              SecStaticCodeCheckValidity(replacement, [], requirement) == errSecSuccess
        else { throw Failure(reason: "Desktop signing identity changed") }
        try run("/usr/sbin/spctl", ["--assess", "--type", "execute", candidate.path])
    }
    let next = try channel(candidate)
    try require(next.version == version && next.source == config.source && next.publicKey == config.publicKey &&
                next.isolated == config.isolated, "Candidate channel mismatch")
    let trial = stage.appendingPathComponent("trial")
    let local = data.appendingPathComponent("local/server")
    try fm.createDirectory(at: trial.appendingPathComponent("local"), withIntermediateDirectories: true)
    var dbLock: Int32 = -1
    defer { if dbLock >= 0 { close(dbLock) } }
    if fm.fileExists(atPath: local.path) {
        dbLock = open(local.appendingPathComponent("desktop.lock").path, O_RDWR | O_CLOEXEC | O_NOFOLLOW)
        try require(dbLock >= 0 && lockf(dbLock, F_TLOCK, 0) == 0, "Server is active")
        try requireLocalStore(local)
        // Never follow a user link into live data during the trial.
        let links = try run("/usr/bin/find", [local.path, "-type", "l", "-print", "-quit"])
        try require(links.isEmpty && local.resolvingSymlinksInPath().path == local.path, "Symlink in local data")
        let snapshot = trial.appendingPathComponent("local/server")
        try fm.createDirectory(at: snapshot, withIntermediateDirectories: false)
        // Closing another descriptor on desktop.lock would release the process's POSIX lock.
        for item in try fm.contentsOfDirectory(atPath: local.path) where item != "desktop.lock" {
            try fm.copyItem(at: local.appendingPathComponent(item), to: snapshot.appendingPathComponent(item))
        }
        // Converted profiles keep their admission records outside server/. Never copy old backups.
        let records = local.appendingPathExtension("cutover")
        if fm.fileExists(atPath: records.path) {
            try requireLocalStore(records)
            let dest = snapshot.appendingPathExtension("cutover")
            try fm.createDirectory(at: dest, withIntermediateDirectories: false)
            let names = try fm.contentsOfDirectory(atPath: records.path)
            try require(!names.contains("pending.edn"), "Unfinished data conversion")
            for name in ["released.edn", "committed.edn"] {
                let file = records.appendingPathComponent(name)
                try require(file.resolvingSymlinksInPath().path == file.path, "Invalid admission record")
                try fm.copyItem(at: file, to: dest.appendingPathComponent(name))
            }
        }
    }
    try Data().write(to: trial.appendingPathComponent("desktop-update-probe.marker"))
    try run(candidate.appendingPathComponent("Contents/MacOS/my-agent-runner").path,
            ["--data-dir", trial.path, "--desktop-update-probe"], timeout: 630)
    let latest = try check(config)
    try require(latest.manifest.releases.contains(release), "Release changed during trial")
    try requireLocalStore(local)
    // RENAME_SWAP is the commit point. There is no interval without an installed app.
    try require(renamex_np(candidate.path, app.path, UInt32(RENAME_SWAP)) == 0, "Cannot exchange applications")
    let previous = parent.appendingPathComponent(".MyAgentDesktop.previous.app")
    if let old = try? channel(previous), old.publicKey == config.publicKey { try? fm.removeItem(at: previous) }
    try? fm.moveItem(at: candidate, to: previous)
    try? fm.removeItem(at: payload)
}

do {
    let config = try channel(app)
    let args = CommandLine.arguments
    if args.count == 2 && args[1] == "check" {
        FileHandle.standardOutput.write(try JSONEncoder().encode(check(config)))
    } else {
        guard args.count == 5, args[1] == "install", let pid = Int32(args[2]), pid > 1,
              parent.lastPathComponent == "Applications" else { throw Failure(reason: "Unmanaged installation") }
        let payload = URL(fileURLWithPath: args[3]).standardizedFileURL
        let cache = payload.deletingLastPathComponent().deletingLastPathComponent()
        let data = cache.deletingLastPathComponent()
        try require(payload.lastPathComponent == "payload.zip" && cache.lastPathComponent == "desktop-updates" &&
                    payload.resolvingSymlinksInPath() == payload, "Invalid update cache")
        _ = setsid()
        for _ in 0..<1800 {
            if kill(pid, 0) != 0 { break }
            usleep(100000)
        }
        try require(kill(pid, 0) == -1 && errno == ESRCH, "Desktop did not quit")
        defer {
            if (try? requireLocalStore(data.appendingPathComponent("local/server"))) != nil {
                let task = Process()
                task.executableURL = app.appendingPathComponent("Contents/MacOS/my-agent-runner")
                task.arguments = ["--data-dir", data.path]
                try? task.run()
            }
        }
        try install(config, payload, data, args[4])
    }
} catch {
    FileHandle.standardError.write(Data("Desktop update: \(error)\n".utf8))
    exit(1)
}
