import UIKit
import MediaPlayer

@MainActor final class SystemPlayer {
    private var cover: URL?
    private var image: MPMediaItemArtwork?
    func install(_ radio: Radio) {
        let c = MPRemoteCommandCenter.shared()
        c.playCommand.addTarget { [weak radio] _ in
            Task { @MainActor in if let r = radio, !r.playing && !r.loading { r.toggle() } }
            return .success
        }
        c.pauseCommand.addTarget { [weak radio] _ in
            Task { @MainActor in if let r = radio, r.playing || r.loading { r.toggle() } }
            return .success
        }
        c.togglePlayPauseCommand.addTarget { [weak radio] _ in
            Task { @MainActor in radio?.toggle() }; return .success
        }
        c.nextTrackCommand.addTarget { [weak radio] _ in
            Task { @MainActor in radio?.next() }; return .success
        }
        c.previousTrackCommand.addTarget { [weak radio] _ in
            Task { @MainActor in radio?.previous() }; return .success
        }
        c.changePlaybackPositionCommand.addTarget { [weak radio] event in
            guard let e = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let target = e.positionTime
            Task { @MainActor in radio?.seek(target) }; return .success
        }
    }

    func update(_ t: Track?, artwork: URL?, position: Double, duration: Double, rate: Double) {
        let center = MPNowPlayingInfoCenter.default()
        guard let t else { center.nowPlayingInfo = nil; return }
        if artwork != cover {
            cover = artwork
            image = nil
            if let artwork, let ui = UIImage(contentsOfFile:artwork.path) {
                image = MPMediaItemArtwork(boundsSize:ui.size) { _ in ui }
            }
        }
        var values: [String:Any] = [
            MPMediaItemPropertyTitle:t.title, MPMediaItemPropertyArtist:t.artist,
            MPMediaItemPropertyAlbumTitle:t.album, MPMediaItemPropertyPlaybackDuration:duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime:position, MPNowPlayingInfoPropertyPlaybackRate:rate,
            MPNowPlayingInfoPropertyExternalContentIdentifier:t.id
        ]
        let live = t.source == "radio"
        let remote = MPRemoteCommandCenter.shared()
        remote.changePlaybackPositionCommand.isEnabled = !live
        remote.previousTrackCommand.isEnabled = !live
        remote.nextTrackCommand.isEnabled = !live
        if live {
            values[MPNowPlayingInfoPropertyIsLiveStream] = true
            values.removeValue(forKey:MPMediaItemPropertyPlaybackDuration)
            values.removeValue(forKey:MPNowPlayingInfoPropertyElapsedPlaybackTime)
        }
        if let image { values[MPMediaItemPropertyArtwork] = image }
        center.nowPlayingInfo = values
    }
}
