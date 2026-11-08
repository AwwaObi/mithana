import AVFoundation
import Foundation

struct BuiltinSound: Identifiable {
    let key: String
    let title: String
    let file: String
    let ext: String
    /// A complete adhan, so it can be played short (to the second «الله أكبر») or long.
    let whole: Bool
    var id: String { key }
}

/// A sound the user added from their phone (kept in the app only).
struct MySound: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    let ext: String
}

/// Every sound the alerts can use, and the notification-ready copies made from them.
///
/// Sound keys stored in settings: "builtin:<key>", "mine:<id>", "system" (the phone's tone),
/// "silent", and "same" (Fajr only: like the other prayers).
///
/// iOS plays a notification sound only if it is at most 30 seconds long and stored in
/// Library/Sounds in a plain format, so each sound is converted once: a short copy that stops
/// after the opening takbirs, and a long copy of the first 29.5 seconds.
enum SoundLibrary {
    // Recordings supplied by the app's owner for personal use; remove before any public release.
    static let adhans: [BuiltinSound] = [
        BuiltinSound(key: "makkah", title: "أذان الحرم المكي", file: "adhan_makkah", ext: "mp3", whole: true),
        BuiltinSound(key: "madina", title: "أذان المسجد النبوي", file: "adhan_madina", ext: "mp3", whole: true),
        BuiltinSound(key: "aqsa", title: "أذان المسجد الأقصى", file: "adhan_aqsa", ext: "mp3", whole: true),
        BuiltinSound(key: "afasy", title: "مشاري العفاسي", file: "adhan_afasy", ext: "mp3", whole: true),
        BuiltinSound(key: "abdelbaset", title: "عبد الباسط عبد الصمد", file: "adhan_abdelbaset", ext: "mp3", whole: true),
        BuiltinSound(key: "minshawi", title: "محمد صديق المنشاوي", file: "adhan_minshawi", ext: "mp3", whole: true),
        BuiltinSound(key: "maghribi", title: "الأذان المغربي", file: "adhan_maghribi", ext: "mp3", whole: true),
    ]
    static let takbir = BuiltinSound(key: "takbir", title: "تكبيرة واحدة", file: "adhan_takbir", ext: "mp3", whole: false)
    /// One soft bell strike (see art/make_tones.py); also used for reminders and iqama.
    static let chime = BuiltinSound(key: "chime", title: "صوت الإشعار", file: "chime_soft", ext: "wav", whole: false)
    static var builtins: [BuiltinSound] { adhans + [takbir, chime] }

    static let defaultKey = "builtin:makkah"
    static let chimeKey = "builtin:chime"

    // MARK: - Lookup

    static func builtin(_ key: String) -> BuiltinSound? {
        guard key.hasPrefix("builtin:") else { return nil }
        let k = String(key.dropFirst("builtin:".count))
        return builtins.first { $0.key == k }
    }

    static func mine(_ key: String) -> MySound? {
        guard key.hasPrefix("mine:") else { return nil }
        let id = String(key.dropFirst("mine:".count))
        return mySounds.first { $0.id == id }
    }

    static func title(for key: String) -> String {
        switch key {
        case "same": return "مثل باقي الصلوات"
        case "system": return "صوت الجوال الافتراضي"
        case "silent": return "بدون صوت"
        default: return builtin(key)?.title ?? mine(key)?.name ?? "أذان الحرم المكي"
        }
    }

    /// Whether the sound offers short / long.
    static func hasLength(_ key: String) -> Bool {
        if let b = builtin(key) { return b.whole }
        return mine(key) != nil
    }

    /// The original recording (played in full inside the app).
    static func sourceURL(for key: String) -> URL? {
        if let b = builtin(key) { return resource(b.file, b.ext) }
        if let m = mine(key) { return mineDir.appendingPathComponent("\(m.id).\(m.ext)") }
        return nil
    }

    /// File name in Library/Sounds for a notification.
    static func notificationFile(for key: String, long: Bool) -> String? {
        let base: String
        if let b = builtin(key) {
            base = "v1_\(b.key)"
        } else if let m = mine(key) {
            base = "v1_mine_\(m.id)"
        } else {
            return nil
        }
        guard hasLength(key) else { return base + ".caf" }
        return base + (long ? "_long.caf" : "_short.caf")
    }

    /// The notification-ready copy, if it has been made.
    static func preparedURL(for key: String, long: Bool) -> URL? {
        guard let name = notificationFile(for: key, long: long) else { return nil }
        let url = soundsDir.appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    // MARK: - Folders

    static var soundsDir: URL {
        let url = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Sounds", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static var mineDir: URL {
        let url = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("MySounds", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    /// Bundled files, wherever Xcode placed them in the app.
    private static func resource(_ name: String, _ ext: String) -> URL? {
        Bundle.main.url(forResource: name, withExtension: ext)
            ?? Bundle.main.url(forResource: name, withExtension: ext, subdirectory: "Sounds")
    }

    // MARK: - My sounds

    static var mySounds: [MySound] {
        get { Store.decode([MySound].self, "mySounds") ?? [] }
        set { Store.encode(newValue, "mySounds") }
    }

    /// Copies the picked files into the app and prepares them. Runs off the main thread.
    static func importFiles(_ urls: [URL]) -> (added: [MySound], failed: Int) {
        var added: [MySound] = []
        var failed = 0
        for (n, url) in urls.enumerated() {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let id = "\(Int(Date().timeIntervalSince1970 * 1000))_\(n)"
            let ext = url.pathExtension.isEmpty ? "audio" : url.pathExtension.lowercased()
            let target = mineDir.appendingPathComponent("\(id).\(ext)")
            do {
                try FileManager.default.copyItem(at: url, to: target)
                _ = try AVAudioFile(forReading: target)  // must be playable
                let sound = MySound(id: id, name: url.deletingPathExtension().lastPathComponent, ext: ext)
                mySounds.append(sound)
                prepare("mine:\(id)")
                added.append(sound)
            } catch {
                try? FileManager.default.removeItem(at: target)
                failed += 1
            }
        }
        return (added, failed)
    }

    static func delete(_ sound: MySound) {
        for long in [false, true] {
            if let name = notificationFile(for: "mine:\(sound.id)", long: long) {
                try? FileManager.default.removeItem(at: soundsDir.appendingPathComponent(name))
            }
        }
        try? FileManager.default.removeItem(at: mineDir.appendingPathComponent("\(sound.id).\(sound.ext)"))
        mySounds.removeAll { $0.id == sound.id }
    }

    // MARK: - Preparing notification copies

    private static let queue = DispatchQueue(label: "athan.sounds", qos: .utility)

    /// Makes any missing copies in the background (first launch takes a few seconds), then
    /// calls `done` on the main thread.
    static func prepareAll(then done: (() -> Void)? = nil) {
        let keys = builtins.map { "builtin:\($0.key)" } + mySounds.map { "mine:\($0.id)" }
        queue.async {
            for key in keys { prepare(key) }
            DispatchQueue.main.async { done?() }
        }
    }

    static func prepare(_ key: String) {
        guard let source = sourceURL(for: key) else { return }
        for long in hasLength(key) ? [false, true] : [false] {
            guard let name = notificationFile(for: key, long: long) else { continue }
            let target = soundsDir.appendingPathComponent(name)
            if FileManager.default.fileExists(atPath: target.path) { continue }
            var seconds = SoundPrep.maxSeconds
            if hasLength(key) && !long, let cut = SoundPrep.takbirCut(source) {
                seconds = min(cut, SoundPrep.maxSeconds)
            }
            try? SoundPrep.export(source, to: target, seconds: seconds)
        }
    }
}

/// Audio conversion for notification sounds.
enum SoundPrep {
    /// iOS ignores notification sounds longer than 30 seconds.
    static let maxSeconds = 29.5

    /// Writes the first `seconds` of `source` as 16-bit PCM (.caf), fading out the last 0.4 s.
    static func export(_ source: URL, to target: URL, seconds: Double) throws {
        let tmp = target.deletingLastPathComponent().appendingPathComponent(UUID().uuidString + ".caf")
        try write(source, to: tmp, seconds: seconds)  // the file is closed once write() returns
        try? FileManager.default.removeItem(at: target)
        try FileManager.default.moveItem(at: tmp, to: target)
    }

    private static func write(_ source: URL, to target: URL, seconds: Double) throws {
        let input = try AVAudioFile(forReading: source)
        let format = input.processingFormat
        let rate = format.sampleRate
        let channels = Int(format.channelCount)
        let total = AVAudioFramePosition(min(Double(input.length), seconds * rate))
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: rate,
            AVNumberOfChannelsKey: format.channelCount,
            AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false,
        ]
        let output = try AVAudioFile(
            forWriting: target, settings: settings, commonFormat: .pcmFormatFloat32, interleaved: false
        )
        let chunk: AVAudioFrameCount = 8192
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: chunk) else { return }
        let fade = AVAudioFramePosition(0.4 * rate)
        var done: AVAudioFramePosition = 0
        while done < total {
            let want = AVAudioFrameCount(min(AVAudioFramePosition(chunk), total - done))
            try input.read(into: buffer, frameCount: want)
            let n = Int(buffer.frameLength)
            if n == 0 { break }
            if let data = buffer.floatChannelData {
                for i in 0..<n {
                    let left = total - (done + AVAudioFramePosition(i))
                    guard left < fade else { continue }
                    let gain = Float(left) / Float(fade)
                    for c in 0..<channels { data[c][i] *= gain }
                }
            }
            try output.write(from: buffer)
            done += AVAudioFramePosition(n)
        }
    }

    /// Where a short adhan should stop: right after the opening «الله أكبر، الله أكبر».
    ///
    /// The muezzin breathes between phrases, so loudness shows voiced stretches separated by
    /// quiet gaps. Stretches are kept until about 7 seconds of voice have passed (some muezzins
    /// sing both takbirs in one breath, others split them), then it stops at the end of that
    /// stretch. Same rules as the Android app's TakbirDetector.
    static func takbirCut(_ url: URL) -> Double? {
        guard let file = try? AVAudioFile(forReading: url) else { return nil }
        let format = file.processingFormat
        let rate = format.sampleRate
        let channels = Int(format.channelCount)
        let window = max(1, Int(rate * windowSeconds))
        let limit = AVAudioFramePosition(min(Double(file.length), 45 * rate))
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 8192) else { return nil }

        var envelope: [Double] = []
        var acc = 0.0
        var count = 0
        var read: AVAudioFramePosition = 0
        while read < limit {
            let want = AVAudioFrameCount(min(AVAudioFramePosition(8192), limit - read))
            do { try file.read(into: buffer, frameCount: want) } catch { break }
            let n = Int(buffer.frameLength)
            guard n > 0, let data = buffer.floatChannelData else { break }
            for i in 0..<n {
                var sum: Float = 0
                for c in 0..<channels { sum += data[c][i] }
                let v = Double(sum) / Double(channels)
                acc += v * v
                count += 1
                if count == window {
                    envelope.append((acc / Double(count)).squareRoot())
                    acc = 0
                    count = 0
                }
            }
            read += AVAudioFramePosition(n)
        }
        return detect(envelope)
    }

    private static let windowSeconds = 0.05
    private static let relThreshold = 0.18   // of the 90th-percentile loudness
    private static let minGap = 0.30         // shorter quiet bits are inside a phrase
    private static let minSegment = 0.5
    private static let twoTakbirs = 7.0
    private static let tail = 0.3

    private static func detect(_ env: [Double]) -> Double? {
        guard !env.isEmpty else { return nil }
        let ref = env.sorted()[min(Int(Double(env.count) * 0.9), env.count - 1)]
        guard ref > 0 else { return nil }
        var segments: [(start: Int, end: Int)] = []
        var start = -1
        for i in 0...env.count {
            let on = i < env.count && env[i] > relThreshold * ref
            if on && start < 0 { start = i }
            if !on && start >= 0 {
                if let last = segments.last, Double(start - last.end) * windowSeconds < minGap {
                    segments[segments.count - 1].end = i
                } else {
                    segments.append((start, i))
                }
                start = -1
            }
        }
        var voiced = 0.0
        for s in segments {
            let length = Double(s.end - s.start) * windowSeconds
            if length < minSegment { continue }
            voiced += length
            if voiced >= twoTakbirs {
                // Reaching the end of what was analysed means the pause was never seen.
                return s.end >= env.count ? nil : Double(s.end) * windowSeconds + tail
            }
        }
        return nil  // a short sound: play it all
    }
}
