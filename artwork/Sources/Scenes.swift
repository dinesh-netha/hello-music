import AVKit
import CarPlay
import SwiftUI
import UniformTypeIdentifiers
import Combine

@main final class AppDelegate: UIResponder, UIApplicationDelegate {}

final class PhoneScene: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: scene)
        window.rootViewController = UIHostingController(rootView: PhoneLibrary())
        self.window = window
        window.makeKeyAndVisible()
    }
}

struct AirPlayRouteButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.prioritizesVideoDevices = false
        view.tintColor = .label
        view.activeTintColor = .systemPink
        return view
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}

struct PhoneLibrary: View {
    @ObservedObject var playback = Playback.shared
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var importing = false
    @State private var message = ""

    var body: some View {
        Group {
            if horizontalSizeClass == .regular {
                NavigationSplitView {
                    libraryList
                } detail: {
                    nowPlayingPane
                }
            } else {
                NavigationStack {
                    libraryList
                        .safeAreaInset(edge: .bottom) {
                            if playback.current != nil {
                                compactNowPlayingBar
                            }
                        }
                }
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.audio]) { result in
            do {
                try playback.add(result.get())
                message = ""
            } catch {
                message = error.localizedDescription
            }
        }
    }

    private var libraryList: some View {
        List {
            Button("Import audio") { importing = true }
                .accessibilityLabel("Import audio file")
            if !message.isEmpty {
                Text(message)
                    .foregroundStyle(.red)
            }
            ForEach(playback.songs, id: \.self) { url in
                Button {
                    do {
                        try playback.select(url)
                    } catch {
                        message = error.localizedDescription
                    }
                } label: {
                    HStack {
                        Text(url.deletingPathExtension().lastPathComponent)
                        Spacer()
                        if playback.current == url {
                            Image(systemName: playback.playing ? "speaker.wave.2.fill" : "pause.fill")
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("Hello Music")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                AirPlayRouteButton()
                    .frame(width: 32, height: 32)
                    .accessibilityLabel("AirPlay output")
            }
        }
    }

    private var compactNowPlayingBar: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(playback.title)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                if let artist = playback.artist {
                    Text(artist)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            Spacer()
            Button {
                _ = playback.playing ? playback.pause() : playback.play()
            } label: {
                Image(systemName: playback.playing ? "pause.fill" : "play.fill")
                    .font(.title3)
            }
            .accessibilityLabel(playback.playing ? "Pause" : "Play")
            Button {
                _ = playback.next()
            } label: {
                Image(systemName: "forward.fill")
                    .font(.title3)
            }
            .accessibilityLabel("Next track")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .padding(.horizontal, 12)
        .padding(.bottom, 8)
    }

    private var nowPlayingPane: some View {
        VStack(spacing: 20) {
            if let artwork = playback.artwork {
                Image(uiImage: artwork)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: 320, maxHeight: 320)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            } else {
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(.quaternary)
                    .frame(width: 260, height: 260)
                    .overlay {
                        Image(systemName: "music.note")
                            .font(.system(size: 54))
                            .foregroundStyle(.secondary)
                    }
            }

            VStack(spacing: 4) {
                Text(playback.title)
                    .font(.title2.weight(.bold))
                    .multilineTextAlignment(.center)
                if let artist = playback.artist {
                    Text(artist)
                        .font(.body)
                        .foregroundStyle(.secondary)
                }
            }

            HStack(spacing: 28) {
                Button { _ = playback.previous() } label: {
                    Image(systemName: "backward.fill").font(.title2)
                }
                .accessibilityLabel("Previous track")

                Button { _ = playback.playing ? playback.pause() : playback.play() } label: {
                    Image(systemName: playback.playing ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 52))
                }
                .accessibilityLabel(playback.playing ? "Pause" : "Play")

                Button { _ = playback.next() } label: {
                    Image(systemName: "forward.fill").font(.title2)
                }
                .accessibilityLabel("Next track")

                AirPlayRouteButton()
                    .frame(width: 36, height: 36)
                    .accessibilityLabel("AirPlay output")
            }
            .disabled(playback.current == nil)
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

final class CarScene: UIResponder, CPTemplateApplicationSceneDelegate, CPNowPlayingTemplateObserver {
    private var controller: CPInterfaceController?
    private var subscription: AnyCancellable?

    func templateApplicationScene(_ scene: CPTemplateApplicationScene, didConnect interfaceController: CPInterfaceController) {
        controller = interfaceController
        let list = CPListTemplate(title: "Songs", sections: [])
        interfaceController.setRootTemplate(list, animated: false, completion: nil)
        subscription = Playback.shared.$songs.receive(on: DispatchQueue.main).sink { [weak self, weak list] songs in
            list?.updateSections([CPListSection(items: self?.rows(songs) ?? [])])
        }
        CPNowPlayingTemplate.shared.isUpNextButtonEnabled = true
        CPNowPlayingTemplate.shared.updateNowPlayingButtons([
            CPNowPlayingShuffleButton { _ in Playback.shared.toggleShuffle() },
            CPNowPlayingRepeatButton { _ in Playback.shared.cycleRepeat() },
            CPNowPlayingImageButton(image: UIImage(systemName: "heart")!) { _ in Playback.shared.toggleFavorite() },
        ])
        CPNowPlayingTemplate.shared.add(self)
    }

    private func rows(_ songs: [URL]) -> [CPListItem] {
        songs.prefix(CPListTemplate.maximumItemCount).map { url in
            let item = CPListItem(text: url.deletingPathExtension().lastPathComponent, detailText: nil)
            item.handler = { [weak self, weak item] _, done in
                defer { done() }
                do {
                    try Playback.shared.select(url)
                    self?.controller?.pushTemplate(CPNowPlayingTemplate.shared, animated: true, completion: nil)
                } catch {
                    item?.setDetailText(error.localizedDescription)
                }
            }
            return item
        }
    }

    func nowPlayingTemplateUpNextButtonTapped(_ nowPlayingTemplate: CPNowPlayingTemplate) {
        let player = Playback.shared
        let queue = CPListTemplate(title: "Playing Next", sections: [CPListSection(items: rows(Array(player.upcoming)))])
        controller?.pushTemplate(queue, animated: true, completion: nil)
    }

    func templateApplicationScene(_ scene: CPTemplateApplicationScene, didDisconnectInterfaceController interfaceController: CPInterfaceController) {
        CPNowPlayingTemplate.shared.remove(self)
        subscription = nil
        controller = nil
    }
}
