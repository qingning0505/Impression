package com.qingning.impression.stage

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.qingning.impression.AppGraph
import com.qingning.impression.data.LocateSound
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Owns the cached 3D spatial chime resource and single active playback on a mark Entity. */
internal class LocateAudioPlayer(private val scope: CoroutineScope) {

    private var resource: AudioResource? = null
    private var loadedSound: LocateSound? = null
    private var activePlayer: AudioPlayerController? = null
    private var activeMarkId: String? = null
    private var cleanupJob: Job? = null

    fun preload(sound: LocateSound) {
        ensureResource(sound)
    }

    fun play(markId: String, entity: Entity, sound: LocateSound) {
        if (sound == LocateSound.NONE) {
            stopActive()
            AppGraph.diagnostics.record("Audio", "3D locate chime=none mark=${markId.take(8)}")
            return
        }
        val audio = ensureResource(sound) ?: return
        stopActive()
        runCatching {
            if (entity.components[ObjectAudioComponent::class.java] == null) {
                entity.components.set(
                    ObjectAudioComponent(
                        volume = 1.0f,
                        distanceAttenuationMode = DistanceAttenuationMode.INVERSE_SQUARED,
                        reverbVolume = 0.65f,
                    ),
                )
            }
            val player = entity.prepareAudio(audio)
            activePlayer = player
            activeMarkId = markId
            player.setLoop(false)
            player.setVolume(1.0f)
            player.play()
            AppGraph.diagnostics.record(
                "Audio",
                "3D locate chime=${sound.name.lowercase(Locale.US)} mark=${markId.take(8)}",
            )
            cleanupJob = scope.launch {
                delay(sound.durationMillis + LOCATE_AUDIO_TAIL_MILLIS)
                if (activePlayer === player) {
                    stopActive()
                }
            }
        }.onFailure { err ->
            stopActive()
            Log.w(TAG, "3D locate audio play failed", err)
            AppGraph.diagnostics.record("Audio", "failed=${err.javaClass.simpleName}")
        }
    }

    fun stopForMark(markId: String) {
        if (activeMarkId == markId) stopActive()
    }

    fun stopActive() {
        cleanupJob?.cancel()
        cleanupJob = null
        activeMarkId = null
        val player = activePlayer ?: return
        activePlayer = null
        runCatching { player.stop() }
        runCatching { player.close() }
    }

    fun dispose() {
        stopActive()
        runCatching { resource?.close() }
        resource = null
        loadedSound = null
    }

    private fun ensureResource(sound: LocateSound): AudioResource? {
        val assetFileName = sound.assetFileName
        if (assetFileName == null) {
            dispose()
            loadedSound = LocateSound.NONE
            return null
        }
        if (loadedSound == sound && resource?.valid == true) {
            return resource
        }
        dispose()
        val loaded = runCatching {
            AudioResource.load(
                name = "mark_locate_${sound.name.lowercase(Locale.US)}",
                path = "asset://audio/$assetFileName",
                loadType = LoadType.FROM_ASSETS,
            ).apply {
                // Keep resource valid even if the first located mark entity is later destroyed.
                toGlobal()
            }
        }.onFailure {
            Log.w(TAG, "locate spatial audio unavailable ($assetFileName)", it)
        }.getOrNull()
        if (loaded != null) {
            resource = loaded
            loadedSound = sound
        }
        return loaded
    }

    private companion object {
        const val TAG = "QingNing.LocateAudio"
        const val LOCATE_AUDIO_TAIL_MILLIS = 600L
    }
}
