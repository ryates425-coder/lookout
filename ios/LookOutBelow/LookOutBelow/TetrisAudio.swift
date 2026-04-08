import AudioToolbox
import AVFoundation
import Foundation

/// BGM: add `bgm.mp3` to the app bundle. SFX use short system sounds (Tetris-like; replace with assets if you prefer).
final class TetrisAudio {
    var soundEnabled = true

    private var bgmPlayer: AVAudioPlayer?

    init() {
        if let url = Bundle.main.url(forResource: "bgm", withExtension: "mp3") {
            bgmPlayer = try? AVAudioPlayer(contentsOf: url)
            bgmPlayer?.numberOfLoops = -1
            bgmPlayer?.volume = 0.35
            bgmPlayer?.prepareToPlay()
        }
    }

    func startBgm() { bgmPlayer?.play() }
    func stopBgm() {
        bgmPlayer?.stop()
        bgmPlayer?.currentTime = 0
    }

    func play(_ ev: GameSoundEvent) {
        guard soundEnabled else { return }
        switch ev {
        case .move:
            AudioServicesPlaySystemSound(1104)
        case .rotate:
            AudioServicesPlaySystemSound(1105)
        case .drop:
            AudioServicesPlaySystemSound(1520)
        case .lock:
            AudioServicesPlaySystemSound(1103)
        case .lineClear:
            AudioServicesPlaySystemSound(1322)
        case .tetris:
            AudioServicesPlaySystemSound(1322)
        case .gameOver:
            AudioServicesPlaySystemSound(1521)
        case .levelUp:
            AudioServicesPlaySystemSound(1025)
        case .undo:
            AudioServicesPlaySystemSound(1105)
        case .floodFill:
            AudioServicesPlaySystemSound(1104)
        case .rowStrip:
            AudioServicesPlaySystemSound(1322)
        }
    }

    deinit { stopBgm() }
}
