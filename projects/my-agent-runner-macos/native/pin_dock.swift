import Foundation

let bundleIdentifier = "com.zihao.my-agent-runner"
let appURL = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
let defaults = UserDefaults(suiteName: "com.apple.dock")!
var apps = defaults.array(forKey: "persistent-apps") as? [[String: Any]] ?? []

func bundleIdentifier(in tile: [String: Any]) -> String? {
  (tile["tile-data"] as? [String: Any])?["bundle-identifier"] as? String
}

func appURL(in tile: [String: Any]) -> String? {
  let tileData = tile["tile-data"] as? [String: Any]
  let fileData = tileData?["file-data"] as? [String: Any]
  return fileData?["_CFURLString"] as? String
}

if let existing = apps.first(where: { bundleIdentifier(in: $0) == bundleIdentifier }),
   appURL(in: existing) == appURL.absoluteString {
  print("unchanged")
  exit(0)
}

apps.removeAll { bundleIdentifier(in: $0) == bundleIdentifier }
let bookmark = try appURL.bookmarkData(options: .suitableForBookmarkFile,
                                       includingResourceValuesForKeys: nil,
                                       relativeTo: nil)
apps.append([
  "GUID": Int.random(in: 1...Int(Int32.max)),
  "tile-data": [
    "book": bookmark,
    "bundle-identifier": bundleIdentifier,
    "dock-extra": 0,
    "file-data": [
      "_CFURLString": appURL.absoluteString,
      "_CFURLStringType": 15
    ],
    "file-label": "My Agent Runner",
    "file-type": 1,
    "is-beta": 0
  ],
  "tile-type": "file-tile"
])
defaults.set(apps, forKey: "persistent-apps")
guard defaults.synchronize() else {
  fatalError("Failed to persist Dock preferences")
}
print("updated")
