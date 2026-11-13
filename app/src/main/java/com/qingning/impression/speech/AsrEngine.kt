package com.qingning.impression.speech

import android.app.Application
import android.util.Log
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

private enum class InitState { IDLE, PENDING, READY, FAILED }

/**
 * Thin wrapper over the PICO Platform Service speech-to-text engine.
 *
 * The engine owns the microphone, so a voice trace is always transcribed: there is no second
 * recorder running in parallel. Initialization is asynchronous, so a start request that arrives
 * before the engine is ready is queued instead of being sent too early.
 */
class AsrEngine(private val application: Application) {

    private val client = PicoSpeechClient.getSportClient(application)
    private var pendingFinal: CompletableDeferred<String>? = null
    private var initState = InitState.IDLE
    private var pendingStart = false

    var state by mutableStateOf(AsrState.IDLE)
        private set

    /** Live transcript while the user is still holding. */
    var partial by mutableStateOf("")
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    private val listener = object : SpeechListener {
        override fun onSpeechInitResult(result: Int, errMsg: String?) {
            Log.i(TAG, "init result=$result err=$errMsg")
            if (result == 0) {
                initState = InitState.READY
                if (pendingStart) {
                    pendingStart = false
                    doStart()
                }
            } else {
                initState = InitState.FAILED
                lastError = errMsg ?: "语音引擎初始化失败（$result）"
                pendingStart = false
                state = AsrState.IDLE
            }
        }

        override fun onSpeechMessage(result: SpeechAsrResult) {
            val text = result.getText().orEmpty()
            val isFinal = result.getFinal() == true
            Log.i(TAG, "message final=$isFinal len=${text.length} text=${text.take(24)}")
            if (isFinal) {
                partial = text
                pendingFinal?.complete(text)
                pendingFinal = null
                state = AsrState.IDLE
            } else if (text.isNotEmpty()) {
                partial = text
            }
        }

        override fun onSpeechError(error: SpeechAsrError) {
            val code = error.getCode()
            val message = error.getMessage()
            Log.e(TAG, "error code=$code msg=$message")
            lastError = message ?: "语音识别错误（$code）"
            pendingFinal?.complete(partial)
            pendingFinal = null
            state = AsrState.IDLE
        }
    }

    fun ensureInitialized() {
        if (initState != InitState.IDLE) return
        initState = InitState.PENDING
        client.setAsrResultCallback(listener)
        Log.i(TAG, "initAsrEngine")
        client.initAsrEngine(application)
    }

    fun start(): Boolean {
        ensureInitialized()
        partial = ""
        lastError = null
        return when (initState) {
            InitState.READY -> doStart()
            InitState.FAILED -> {
                lastError = lastError ?: "语音引擎初始化失败"
                false
            }

            else -> {
                // Still initializing: queue the start and show recording UI optimistically.
                pendingStart = true
                state = AsrState.LISTENING
                true
            }
        }
    }

    private fun doStart(): Boolean {
        val code = client.startAsr(false, MAX_SECONDS, true)
        Log.i(TAG, "startAsr code=$code")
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
        val code = client.stopAsr()
        Log.i(TAG, "stopAsr code=$code partial=${partial.length}")
        val finalText = withTimeoutOrNull(timeoutMillis) { deferred.await() }
        if (finalText == null) Log.w(TAG, "no final result in ${timeoutMillis}ms, using partial")
        pendingFinal = null
        state = AsrState.IDLE
        return (finalText ?: partial).trim()
    }

    fun cancel() {
        if (state != AsrState.IDLE) {
            val code = client.stopAsr()
            Log.i(TAG, "cancel stopAsr code=$code")
        }
        pendingFinal = null
        partial = ""
        state = AsrState.IDLE
    }

    private companion object {
        const val TAG = "QingNing.Asr"
        const val MAX_SECONDS = 60
    }
}
