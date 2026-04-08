package com.lookoutbelow.tetris.audio

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import com.lookoutbelow.tetris.game.GameSoundEvent
import java.io.IOException

class TetrisAudio(context: Context) {
    @Volatile
    var soundEnabled: Boolean = true

    private val appContext = context.applicationContext
    private val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
    private var bgm: MediaPlayer? = null

    init {
        try {
            val afd = appContext.assets.openFd(BGM_ASSET_NAME)
            bgm =
                MediaPlayer().apply {
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                    isLooping = true
                    setVolume(0.35f, 0.35f)
                    prepare()
                }
        } catch (_: IOException) {
            bgm = null
        }
    }

    fun startBgm() {
        if (!soundEnabled) return
        try {
            bgm?.start()
        } catch (_: Exception) {
        }
    }

    fun stopBgm() {
        try {
            bgm?.pause()
            bgm?.seekTo(0)
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            bgm?.release()
        } catch (_: Exception) {
        }
        bgm = null
        tone.release()
    }

    fun play(event: GameSoundEvent) {
        if (!soundEnabled) return
        when (event) {
            GameSoundEvent.MOVE ->
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 35)
            GameSoundEvent.ROTATE ->
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 40)
            GameSoundEvent.DROP ->
                tone.startTone(ToneGenerator.TONE_DTMF_D, 45)
            GameSoundEvent.LOCK ->
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 50)
            GameSoundEvent.LINE_CLEAR ->
                tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 120)
            GameSoundEvent.TETRIS ->
                tone.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 180)
            GameSoundEvent.GAME_OVER ->
                tone.startTone(ToneGenerator.TONE_CDMA_LOW_L, 250)
            GameSoundEvent.UNDO ->
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
            GameSoundEvent.FLOOD_FILL ->
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 55)
            GameSoundEvent.ROW_STRIP ->
                tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 85)
            GameSoundEvent.LEVEL_UP ->
                tone.startTone(ToneGenerator.TONE_CDMA_HIGH_L, 220)
        }
    }

    companion object {
        /** Add your own royalty-free loop as `android/app/src/main/assets/bgm.mp3`. */
        const val BGM_ASSET_NAME = "bgm.mp3"
    }
}
