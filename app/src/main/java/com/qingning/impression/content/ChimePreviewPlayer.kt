package com.qingning.impression.content

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.qingning.impression.data.LocateSound

/** Lifecycle-safe one-shot MediaPlayer for bundled audio chimes (locate preview & About easter egg). */
internal class ChimePreviewPlayer(private val context: Context) {
    private var activePlayer: MediaPlayer? = null

    fun play(sound: LocateSound, volume: Float = 1.0f) {
        stop()
        val assetFileName = sound.assetFileName ?: return
        var player: MediaPlayer? = null
        runCatching {
            context.assets.openFd("audio/$assetFileName").use { afd ->
                val created = MediaPlayer()
                player = created
                val clampedVolume = volume.coerceIn(0f, 1f)
                created.apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    setVolume(clampedVolume, clampedVolume)
                    setOnCompletionListener { mp ->
                        runCatching { mp.release() }
                        if (activePlayer === mp) activePlayer = null
                    }
                    setOnErrorListener { mp, _, _ ->
                        runCatching { mp.release() }
                        if (activePlayer === mp) activePlayer = null
                        true
                    }
                    prepare()
                    start()
                }
                activePlayer = created
            }
        }.onFailure {
            runCatching { player?.release() }
            if (activePlayer === player) activePlayer = null
        }
    }

    fun stop() {
        val current = activePlayer ?: return
        activePlayer = null
        runCatching { current.stop() }
        runCatching { current.release() }
    }
}

@Composable
internal fun rememberChimePreviewPlayer(): ChimePreviewPlayer {
    val appContext = LocalContext.current.applicationContext
    val player = remember(appContext) { ChimePreviewPlayer(appContext) }
    DisposableEffect(player) {
        onDispose { player.stop() }
    }
    return player
}
