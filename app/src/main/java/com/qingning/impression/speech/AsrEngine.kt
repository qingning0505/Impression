package com.qingning.impression.speech

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.pps.sdk.speech.PicoSpeechClient
import com.pico.pps.sdk.speech.listener.SpeechListener
import com.pico.pps.sdk.speech.model.SpeechAsrError
import com.pico.pps.sdk.speech.model.SpeechAsrResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

enum class AsrState { IDLE, LISTENING, WAITING_FINAL }

/**
 * Thin wrapper over the PICO Platform Service speech-to-text engine.
 *
 * The engine owns the microphone, so a voice trace is always transcribed: there is no second
 * recorder running in parallel.
 */
class AsrEngine(private val application: Application) {

    private val client = PicoSpeechClient.getSportClient(application)
    private var pendingFinal: CompletableDeferred<String>? = null
    private var callbackBound = false
    private var initRequested = false

    var state by mutableStateOf(AsrState.IDLE)
        private set

    /** Live transcript while the user is still holding. */
    var partial by mutableStateOf("")
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    private val listener = object : SpeechListener {
        override fun onSpeechInitResult(result: Int, errMsg: String?) {
            if (result != 0) lastError = errMsg ?: "语音引擎初始化失败（$result）"
        }

        override fun onSpeechMessage(result: SpeechAsrResult) {
            val text = result.getText().orEmpty()
            if (result.getFinal() == true) {
                partial = text
                pendingFinal?.complete(text)
                pendingFinal = null
                state = AsrState.IDLE
            } else if (text.isNotEmpty()) {
                partial = text
            }
        }

        override fun onSpeechError(error: SpeechAsrError) {
            lastError = error.getMessage() ?: "语音识别错误（${error.getCode()}）"
            pendingFinal?.complete(partial)
            pendingFinal = null
            state = AsrState.IDLE
        }
    }

    fun ensureInitialized() {
        if (callbackBound) return
        callbackBound = true
        client.setAsrResultCallback(listener)
        client.initAsrEngine(application)
    }

    fun start(): Boolean {
        ensureInitialized()
        partial = ""
        lastError = null
        val code = client.startAsr(false, MAX_SECONDS, true)
        if (code == 0) {
            state = AsrState.LISTENING
            return true
        }
        lastError = "无法开始录音（$code），请检查麦克风权限"
        state = AsrState.IDLE
        return false
    }

    /**
     * Stops the microphone and waits for the final transcript. If the service does not deliver a
     * final result in time, the last partial result is used instead.
     */
    suspend fun stopAndAwait(timeoutMillis: Long = 2600L): String {
        if (state != AsrState.LISTENING) return partial.trim()
        state = AsrState.WAITING_FINAL
        val deferred = CompletableDeferred<String>()
        pendingFinal = deferred
        client.stopAsr()
        val finalText = withTimeoutOrNull(timeoutMillis) { deferred.await() }
        pendingFinal = null
        state = AsrState.IDLE
        return (finalText ?: partial).trim()
    }

    fun cancel() {
        if (state != AsrState.IDLE) client.stopAsr()
        pendingFinal = null
        partial = ""
        state = AsrState.IDLE
    }

    private companion object {
        const val MAX_SECONDS = 60
    }
}
