package com.qingning.impression.stage

import com.qingning.impression.data.MarkKind
import com.qingning.impression.speech.AsrState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class StageMessage {
    NO_HIT_RELOOK,
    MIC_MISSING_FALLBACK_TEXT,
    VOICE_UNAVAILABLE,
    VOICE_NOT_HEARD,
    SAVE_FAILED,
}

/**
 * Pure-Kotlin state machine owning Full-Space press, long-press voice capture, text draft/edit,
 * floating-note placement dispatch, and toast timers so interaction transitions are unit-tested
 * independently of PICO tracking providers and ECS entities.
 */
internal class StageInteractionState(
    private val scope: CoroutineScope,
    val ui: StageUiState,
    private val longPressVoiceEnabled: () -> Boolean,
    private val hasAudioPermission: () -> Boolean,
    private val startAsr: () -> Boolean,
    private val stopAndAwaitAsr: suspend () -> String,
    private val cancelAsr: () -> Unit,
    private val asrState: () -> AsrState,
    private val asrPartial: () -> String,
    private val asrLastError: () -> String?,
    private val onCreateMark: suspend (text: String, kind: MarkKind, target: SurfaceHit) -> Boolean,
    private val onUpdateMarkText: suspend (markId: String, text: String) -> Boolean,
    private val onPlaceFloatingMark: (markId: String, target: SurfaceHit) -> Unit,
    private val onSuppressHandGesture: () -> Unit,
    private val textFor: (StageMessage) -> String,
    private val nowUptime: () -> Long,
    private val longPressMillis: Long = LONG_PRESS_MILLIS,
    private val toastDurationMillis: Long = TOAST_DURATION_MILLIS,
    private val voicePollIntervalMillis: Long = VOICE_POLL_MILLIS,
) {
    var pendingHit: SurfaceHit? = null
        private set

    var voiceHit: SurfaceHit? = null
        private set

    var pressActive: Boolean = false
        private set

    var pressStart: Long = 0L
        private set

    private var longPressFired = false
    private var longPressJob: Job? = null
    private var voicePollJob: Job? = null
    private var finishVoiceJob: Job? = null
    private var confirmTextJob: Job? = null
    private var toastJob: Job? = null

    fun beginPress(hit: SurfaceHit): Boolean {
        if (ui.mode != StageMode.IDLE || pressActive) return false
        pressActive = true
        longPressFired = false
        pressStart = nowUptime()
        pendingHit = hit
        // When placing an existing Shared-Space floating note, commit on release without long-press voice.
        if (MarkFocus.pendingPlaceMarkId == null) {
            longPressJob = scope.launch {
                delay(longPressMillis)
                if (pressActive && !longPressFired) {
                    longPressFired = true
                    if (longPressVoiceEnabled()) beginVoice(hit) else openTextInput(hit)
                }
            }
        }
        return true
    }

    fun endPress() {
        if (!pressActive) return
        pressActive = false
        longPressJob?.cancel()
        longPressJob = null
        onSuppressHandGesture()
        if (longPressFired) {
            longPressFired = false
            if (ui.mode == StageMode.LISTENING) finishVoice()
            return
        }
        val placeId = MarkFocus.pendingPlaceMarkId
        val target = pendingHit
        if (placeId != null && target != null) {
            pendingHit = null
            // Consume placement mode immediately before async disk fsync so a fast second pinch
            // cannot launch a concurrent placement or overwrite the mark's WorldAnchor.
            MarkFocus.clearPlace(placeId)
            onPlaceFloatingMark(placeId, target)
            return
        }
        openTextInput(target)
    }

    /** Clears an orphaned press if a pointer disappears without delivering an up event. */
    fun cancelActivePress() {
        if (!pressActive) return
        pressActive = false
        longPressJob?.cancel()
        longPressJob = null
        if (longPressFired) {
            longPressFired = false
            if (ui.mode == StageMode.LISTENING) {
                voicePollJob?.cancel()
                voicePollJob = null
                cancelAsr()
                ui.mode = StageMode.IDLE
                ui.partial = ""
            }
        }
        pendingHit = null
        voiceHit = null
    }

    /** Stops in-flight presses, editing jobs, and microphone capture when Stage stops or disposes. */
    fun cancelAll(clearToast: Boolean = false) {
        pressActive = false
        longPressFired = false
        longPressJob?.cancel()
        longPressJob = null
        voicePollJob?.cancel()
        voicePollJob = null
        finishVoiceJob?.cancel()
        finishVoiceJob = null
        confirmTextJob?.cancel()
        confirmTextJob = null
        if (clearToast) {
            toastJob?.cancel()
            toastJob = null
            ui.toast = null
        }
        pendingHit = null
        voiceHit = null
        if (ui.mode != StageMode.IDLE) {
            ui.mode = StageMode.IDLE
            ui.draft = ""
            ui.editingMarkId = null
            ui.partial = ""
        }
        ui.savingText = false
        cancelAsr()
    }

    /** Opens the Draft editor pre-populated for an existing mark; ignored during voice capture. */
    fun openEditMark(markId: String, initialText: String, target: SurfaceHit): Boolean {
        if (ui.savingText || ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING) {
            return false
        }
        pressActive = false
        longPressFired = false
        longPressJob?.cancel()
        longPressJob = null
        pendingHit = target
        ui.editingMarkId = markId
        ui.draft = initialText
        ui.mode = StageMode.TEXT_INPUT
        return true
    }

    fun openTextInput(target: SurfaceHit?) {
        pressActive = false
        longPressFired = false
        longPressJob?.cancel()
        longPressJob = null
        if (target == null) {
            toast(textFor(StageMessage.NO_HIT_RELOOK))
            return
        }
        pendingHit = target
        ui.editingMarkId = null
        ui.draft = ""
        ui.mode = StageMode.TEXT_INPUT
    }

    fun confirmText() {
        if (ui.savingText) return
        val target = pendingHit ?: return
        val text = ui.draft.trim()
        if (text.isEmpty()) return
        val editingId = ui.editingMarkId
        ui.savingText = true
        confirmTextJob?.cancel()
        confirmTextJob = scope.launch {
            val saved = try {
                if (editingId != null) {
                    val updated = onUpdateMarkText(editingId, text)
                    if (!updated) toast(textFor(StageMessage.SAVE_FAILED))
                    updated
                } else {
                    onCreateMark(text, MarkKind.TEXT, target)
                }
            } finally {
                ui.savingText = false
            }
            if (saved && pendingHit === target && ui.mode == StageMode.TEXT_INPUT) {
                closeInput()
            }
        }
    }

    fun closeInput() {
        if (ui.savingText) return
        pressActive = false
        longPressFired = false
        longPressJob?.cancel()
        longPressJob = null
        ui.mode = StageMode.IDLE
        ui.draft = ""
        ui.editingMarkId = null
        pendingHit = null
        onSuppressHandGesture()
    }

    fun toast(message: String) {
        ui.toast = message
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(toastDurationMillis)
            if (ui.toast == message) ui.toast = null
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        toastJob = null
        ui.toast = null
    }

    private fun beginVoice(target: SurfaceHit) {
        if (!hasAudioPermission()) {
            toast(textFor(StageMessage.MIC_MISSING_FALLBACK_TEXT))
            openTextInput(target)
            return
        }
        pendingHit = target
        voiceHit = target
        if (!startAsr()) {
            toast(asrLastError() ?: textFor(StageMessage.VOICE_UNAVAILABLE))
            pendingHit = null
            voiceHit = null
            return
        }
        ui.partial = ""
        ui.mode = StageMode.LISTENING
        voicePollJob?.cancel()
        voicePollJob = scope.launch {
            while (ui.mode == StageMode.LISTENING) {
                ui.partial = asrPartial()
                val error = asrLastError()
                if (asrState() == AsrState.IDLE && error != null) {
                    pendingHit = null
                    voiceHit = null
                    ui.mode = StageMode.IDLE
                    toast(error)
                    break
                }
                delay(voicePollIntervalMillis)
            }
        }
    }

    private fun finishVoice() {
        if (ui.mode != StageMode.LISTENING) return
        voicePollJob?.cancel()
        voicePollJob = null
        ui.mode = StageMode.THINKING
        val target = voiceHit ?: pendingHit
        finishVoiceJob?.cancel()
        finishVoiceJob = scope.launch {
            val text = stopAndAwaitAsr()
            val error = asrLastError()
            if (target != null && text.isNotEmpty() && error == null) {
                onCreateMark(text, MarkKind.VOICE, target)
            } else {
                toast(error ?: textFor(StageMessage.VOICE_NOT_HEARD))
            }
            if (ui.mode == StageMode.THINKING) {
                pendingHit = null
                voiceHit = null
                ui.mode = StageMode.IDLE
                onSuppressHandGesture()
            }
        }
    }

    companion object {
        const val LONG_PRESS_MILLIS = 420L
        const val TOAST_DURATION_MILLIS = 1600L
        const val VOICE_POLL_MILLIS = 100L
    }
}
