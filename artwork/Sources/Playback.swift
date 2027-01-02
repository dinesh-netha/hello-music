import AVFoundation
import MediaPlayer
import Combine
import UIKit

final class Playback: NSObject, ObservableObject, AVAudioPlayerDelegate {
    static let shared = Playback()
    @Published private(set) var songs: [URL] = []
    @Published private(set) var current: URL?
    @Published private(set) var artwork: UIImage?
    @Published private(set) var queue: [URL] = []
    @Published private(set) var shuffled = false
    @Published private(set) var repeatMode = MPRepeatType.off
    @Published private(set) var favorites = Set(UserDefaults.standard.stringArray(forKey: "favoriteFiles") ?? [])

    func toggleFavorite() {
        guard let key = current?.lastPathComponent else { return }
        if favorites.contains(key) { favorites.remove(key) } else { favorites.insert(key) }
        UserDefaults.standard.set(Array(favorites), forKey: "favoriteFiles")
        publish()
    }

    func toggleShuffle() {
        shuffled.toggle()
        queue = shuffled ? songs.shuffled() : songs
        if shuffled, let current {
            queue.removeAll { $0 == current }
            queue.insert(current, at: 0)
        }
        publish()
    }

    func cycleRepeat() {
        switch repeatMode {
        case .off: repeatMode = .all
        case .all: repeatMode = .one
        default: repeatMode = .off
        }
        publish()
    }

    func seek(to time: TimeInterval) {
        guard let player else { return }
        player.currentTime = max(0, min(time, player.duration))
        publish()
    }

    private var player: AVAudioPlayer?
    private var metadata: [String: Any] = [:]
    private var interrupted = false

    var playing: Bool { player?.isPlaying == true }
    var title: String {
        metadata[MPMediaItemPropertyTitle] as? String
            ?? current?.deletingPathExtension().lastPathComponent
            ?? "Nothing playing"
    }
    var artist: String? { metadata[MPMediaItemPropertyArtist] as? String }
    var album: String? { metadata[MPMediaItemPropertyAlbumTitle] as? String }
    var elapsed: TimeInterval { player?.currentTime ?? 0 }
    var duration: TimeInterval { player?.duration ?? 0 }
    var isFavorite: Bool { current.map { favorites.contains($0.lastPathComponent) } ?? false }
    var upcoming: ArraySlice<URL> {
        let index = current.flatMap { queue.firstIndex(of: $0) }
        return queue.dropFirst(index.map { $0 + 1 } ?? 0)
    }
    private let folder = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]

    override init() {
        super.init()
        reload()
        configureRemoteCommands()
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(interruption),
            name: AVAudioSession.interruptionNotification,
            object: nil
        )
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(routeChange),
            name: AVAudioSession.routeChangeNotification,
            object: nil
        )
    }

    private func configureRemoteCommands() {
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.addTarget { [weak self] _ in self?.play() ?? .commandFailed }
        commands.pauseCommand.addTarget { [weak self] _ in self?.pause() ?? .commandFailed }
        commands.nextTrackCommand.addTarget { [weak self] _ in self?.next() ?? .commandFailed }
        commands.previousTrackCommand.addTarget { [weak self] _ in self?.previous() ?? .commandFailed }
        commands.changePlaybackPositionCommand.isEnabled = true
        commands.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let self, let posEvent = event as? MPChangePlaybackPositionCommandEvent else {
                return .commandFailed
            }
            self.seek(to: posEvent.positionTime)
            return .success
        }
        commands.changeShuffleModeCommand.isEnabled = true
        commands.changeShuffleModeCommand.addTarget { [weak self] _ in
            self?.toggleShuffle()
            return .success
        }
        commands.changeRepeatModeCommand.isEnabled = true
        commands.changeRepeatModeCommand.addTarget { [weak self] _ in
            self?.cycleRepeat()
            return .success
        }
    }

    func reload() {
        songs = ((try? FileManager.default.contentsOfDirectory(
            at: folder,
            includingPropertiesForKeys: nil,
            options: .skipsHiddenFiles
        )) ?? []).sorted {
            $0.lastPathComponent.localizedStandardCompare($1.lastPathComponent) == .orderedAscending
        }
        queue = shuffled ? queue.filter(songs.contains) + songs.filter { !queue.contains($0) }.shuffled() : songs
    }

    func add(_ url: URL) throws {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        _ = try AVAudioPlayer(contentsOf: url)
        try FileManager.default.copyItem(at: url, to: folder.appendingPathComponent(url.lastPathComponent))
        reload()
    }

    func select(_ url: URL) throws {
        let loaded = try AVAudioPlayer(contentsOf: url)
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback, mode: .default, policy: .longFormAudio, options: [])
        try session.setActive(true)
        player?.stop()
        player = loaded
        loaded.delegate = self
        current = url
        metadata = [MPMediaItemPropertyTitle: url.deletingPathExtension().lastPathComponent]
        var trackArtwork: UIImage?
        for item in AVURLAsset(url: url).commonMetadata {
            switch item.commonKey {
            case .commonKeyTitle: metadata[MPMediaItemPropertyTitle] = item.stringValue
            case .commonKeyArtist: metadata[MPMediaItemPropertyArtist] = item.stringValue
            case .commonKeyAlbumName: metadata[MPMediaItemPropertyAlbumTitle] = item.stringValue
            case .commonKeyArtwork:
                if let data = item.dataValue, let image = UIImage(data: data) {
                    trackArtwork = image
                    metadata[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
                }
            default: break
            }
        }
        artwork = trackArtwork
        _ = play()
    }

    @objc func play() -> MPRemoteCommandHandlerStatus {
        guard let player else { return .noSuchContent }
        do { try AVAudioSession.sharedInstance().setActive(true) } catch { return .commandFailed }
        guard player.play() else { return .commandFailed }
        publish()
        return .success
    }

    @objc func pause() -> MPRemoteCommandHandlerStatus {
        interrupted = false
        player?.pause()
        publish()
        return .success
    }

    @objc func next() -> MPRemoteCommandHandlerStatus { move(1) }
    @objc func previous() -> MPRemoteCommandHandlerStatus { move(-1) }

    private func move(_ delta: Int) -> MPRemoteCommandHandlerStatus {
        guard let current, let i = queue.firstIndex(of: current) else { return .noSuchContent }
        let target = repeatMode == .all ? (i + delta + queue.count) % queue.count : i + delta
        guard queue.indices.contains(target) else { return .noSuchContent }
        do { try select(queue[target]); return .success } catch { return .commandFailed }
    }

    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        if flag && repeatMode == .one {
            player.currentTime = 0
            _ = play()
            return
        }
        if !flag || next() != .success { publish() }
    }

    private func publish() {
        guard let player else { return }
        var info = metadata
        info[MPMediaItemPropertyPlaybackDuration] = player.duration
        info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = player.currentTime
        info[MPNowPlayingInfoPropertyPlaybackRate] = playing ? 1.0 : 0.0
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        objectWillChange.send()
    }

    @objc private func interruption(_ note: Notification) {
        guard let kind = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt else { return }
        if kind == AVAudioSession.InterruptionType.began.rawValue {
            interrupted = (MPNowPlayingInfoCenter.default().nowPlayingInfo?[MPNowPlayingInfoPropertyPlaybackRate] as? Double) == 1
            player?.pause()
            publish()
        } else {
            let options = AVAudioSession.InterruptionOptions(rawValue: note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
            if interrupted && options.contains(.shouldResume) { _ = play() }
            interrupted = false
        }
    }

    @objc private func routeChange(_ note: Notification) {
        if note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
            _ = pause()
        }
    }
}
