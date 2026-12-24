package com.qingning.impression.speech

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.pps.sdk.speech.ISpeechClient
import com.pico.pps.sdk.speech.PicoSpeechClient
import com.pico.pps.sdk.speech.listener.SpeechListener
import com.pico.pps.sdk.speech.model.SpeechAsrError
import com.pico.pps.sdk.speech.model.SpeechAsrResult
import com.qingning.impression.R
import com.qingning.impression.platform.hasAudioPermission
import java.util.ArrayDeque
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
class AsrEngine internal constructor(
    private val application: Application?,
    private val client: ISpeechClient,
    private val hasMicPermission: () -> Boolean,
    private val formatString: (Int, Array<out Any>) -> String,
    private val postToMain: (() -> Unit) -> Unit,
) {

    constructor(application: Application) : this(
        application = application,
        client = PicoSpeechClient.getSportClient(application),
        hasMicPermission = { application.hasAudioPermission() },
        formatString = { resId, args ->
            if (args.isEmpty()) application.getString(resId)
            else application.getString(resId, *args)
        },
        postToMain = defaultMainPoster(),
    )

    private var pendingFinal: CompletableDeferred<String>? = null
    private var initState = InitState.IDLE
    private var pendingStart = false
    private var activeSessionId: String? = null
    private val staleSessionIds = ArrayDeque<String>(MAX_STALE_SESSIONS)

    var state by mutableStateOf(AsrState.IDLE)
        private set

    /** Live transcript while the user is still holding. */
    var partial by mutableStateOf("")
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    private val listener = object : SpeechListener {
        override fun onSpeechInitResult(result: Int, errMsg: String?) {
            postToMain { handleInitResult(result, errMsg) }
        }

        override fun onSpeechMessage(result: SpeechAsrResult) {
            val text = result.getText().orEmpty()
            val isFinal = result.getFinal() == true
            val sessionId = result.getSessionId()
            postToMain { handleSpeechMessage(text, isFinal, sessionId) }
        }

        override fun onSpeechError(error: SpeechAsrError) {
            val code = error.getCode()
            val message = error.getMessage()
            val sessionId = error.getSessionId()
            postToMain { handleSpeechError(code, message, sessionId) }
        }
    }

    private fun handleInitResult(result: Int, errMsg: String?) {
        Log.i(TAG, "init result=$result err=$errMsg")
        if (result == 0) {
            initState = InitState.READY
            if (pendingStart) {
                pendingStart = false
                doStart()
            }
        } else {
            initState = InitState.FAILED
            lastError = errorMessage(R.string.asr_error_init_failed, result, errMsg)
            pendingStart = false
            pendingFinal?.complete("")
            pendingFinal = null
            state = AsrState.IDLE
        }
    }

    private fun handleSpeechMessage(text: String, isFinal: Boolean, sessionId: String?) {
        if (state == AsrState.IDLE) return
        if (isStaleSession(sessionId)) {
            Log.w(TAG, "ignoring stale message session=$sessionId final=$isFinal")
            return
        }
        if (activeSessionId == null && !sessionId.isNullOrEmpty()) {
            activeSessionId = sessionId
        }
        Log.i(TAG, "message final=$isFinal len=${text.length}")
        if (isFinal) {
            val resolved = text.ifBlank { partial }
            partial = resolved
            activeSessionId = null
            pendingFinal?.complete(resolved)
            pendingFinal = null
            state = AsrState.IDLE
        } else if (text.isNotEmpty()) {
            partial = text
        }
    }

    private fun handleSpeechError(code: Int, message: String?, sessionId: String?) {
        if (state == AsrState.IDLE && !pendingStart) return
        if (isStaleSession(sessionId)) {
            Log.w(TAG, "ignoring stale error session=$sessionId code=$code")
            return
        }
        Log.e(TAG, "error code=$code msg=$message")
        lastError = errorMessage(R.string.asr_error_recognition_failed, code, message)
        if (code == ENGINE_STATE_ERROR) {
            val resetCode = runCatching { client.stopAsr() }.getOrElse {
                Log.e(TAG, "stopAsr reset threw", it)
                Int.MIN_VALUE
            }
            Log.w(TAG, "engine state reset stopAsr code=$resetCode")
            if (resetCode != 0) {
                lastError = getString(
                    R.string.asr_error_reset_failed_suffix,
                    lastError.orEmpty(),
                    resetCode,
                )
            }
        }
        activeSessionId = null
        pendingStart = false
        pendingFinal?.complete("")
        pendingFinal = null
        state = AsrState.IDLE
    }

    private fun isStaleSession(sessionId: String?): Boolean {
        if (sessionId.isNullOrEmpty()) return false
        if (staleSessionIds.contains(sessionId)) return true
        val active = activeSessionId
        return active != null && active != sessionId
    }

    private fun markCurrentSessionStale() {
        val current = activeSessionId ?: return
        activeSessionId = null
        if (!staleSessionIds.contains(current)) {
            if (staleSessionIds.size >= MAX_STALE_SESSIONS) staleSessionIds.removeFirst()
            staleSessionIds.addLast(current)
        }
    }

    fun ensureInitialized() {
        if (initState != InitState.IDLE) return
        if (!hasMicPermission()) return
        initState = InitState.PENDING
        runCatching {
            // PPS 1.0.0's actual ISpeechClient method is setAsrResultCallback.
            client.setAsrResultCallback(listener)
            Log.i(TAG, "initAsrEngine")
            client.initAsrEngine(application)
        }.onFailure {
            Log.e(TAG, "initAsrEngine threw", it)
            initState = InitState.FAILED
            lastError = getString(
                R.string.asr_error_init_exception,
                it.message ?: it.javaClass.simpleName,
            )
            pendingStart = false
            state = AsrState.IDLE
        }
    }

    /** Re-initializes the speech engine immediately after runtime RECORD_AUDIO permission is granted. */
    fun reinitialize() {
        if (!hasMicPermission()) return
        if (initState == InitState.PENDING) return
        if (initState == InitState.READY) {
            lastError = null
            return
        }
        initState = InitState.IDLE
        lastError = null
        ensureInitialized()
    }

    fun start(): Boolean {
        partial = ""
        activeSessionId = null
        if (!hasMicPermission()) {
            lastError = getString(R.string.asr_error_mic_permission_missing)
            return false
        }
        if (initState == InitState.FAILED) {
            initState = InitState.IDLE
        }
        lastError = null
        ensureInitialized()
        return when (initState) {
            InitState.READY -> doStart()
            InitState.FAILED -> false
            else -> {
                // Queue only while the user is still holding; stopAndAwait/cancel revoke this.
                pendingStart = true
                state = AsrState.LISTENING
                true
            }
        }
    }

    private fun doStart(): Boolean {
        val code = runCatching { client.startAsr(false, MAX_SECONDS, true) }.getOrElse {
            Log.e(TAG, "startAsr threw", it)
            lastError = getString(
                R.string.asr_error_start_exception,
                it.message ?: it.javaClass.simpleName,
            )
            state = AsrState.IDLE
            return false
        }
        Log.i(TAG, "startAsr code=$code")
        if (code == 0) {
            state = AsrState.LISTENING
            return true
        }
        lastError = errorMessage(
            R.string.asr_error_start_failed,
            code,
            getString(R.string.asr_error_start_check_hint),
        )
        state = AsrState.IDLE
        return false
    }

    /**
     * Stops the microphone and waits for the final transcript. If the service does not deliver a
     * final result in time, the last partial result is used instead.
     */
    suspend fun stopAndAwait(timeoutMillis: Long = 2600L): String {
        if (pendingStart) {
            pendingStart = false
            state = AsrState.IDLE
            Log.i(TAG, "start cancelled while ASR initialization is pending")
            return ""
        }
        if (state != AsrState.LISTENING) return if (lastError == null) partial.trim() else ""
        state = AsrState.WAITING_FINAL
        val deferred = CompletableDeferred<String>()
        pendingFinal = deferred
        val code = runCatching { client.stopAsr() }.getOrElse {
            Log.e(TAG, "stopAsr threw", it)
            lastError = getString(
                R.string.asr_error_stop_exception,
                it.message ?: it.javaClass.simpleName,
            )
            pendingFinal = null
            state = AsrState.IDLE
            return ""
        }
        Log.i(TAG, "stopAsr code=$code partial=${partial.length}")
        if (code != 0) {
            lastError = errorMessage(R.string.asr_error_stop_failed, code, null)
            pendingFinal = null
            state = AsrState.IDLE
            return ""
        }
        val finalText = try {
            withTimeoutOrNull(timeoutMillis) { deferred.await() }
        } finally {
            if (pendingFinal === deferred) {
                pendingFinal = null
                markCurrentSessionStale()
                if (state == AsrState.WAITING_FINAL) state = AsrState.IDLE
            }
        }
        if (finalText == null) Log.w(TAG, "no final result in ${timeoutMillis}ms, using partial")
        return if (lastError == null) (finalText ?: partial).trim() else ""
    }

    fun cancel() {
        val wasPending = pendingStart
        pendingStart = false
        markCurrentSessionStale()
        if (state != AsrState.IDLE && !wasPending) {
            val code = runCatching { client.stopAsr() }.getOrNull()
            Log.i(TAG, "cancel stopAsr code=$code")
        }
        pendingFinal?.complete("")
        pendingFinal = null
        partial = ""
        state = AsrState.IDLE
    }

    private fun getString(@StringRes resId: Int, vararg args: Any): String = formatString(resId, args)

    private fun errorMessage(@StringRes prefixRes: Int, code: Int, detail: String?): String {
        val prefix = getString(prefixRes)
        val cleanDetail = detail?.takeIf { it.isNotBlank() }
        return if (cleanDetail != null) {
            getString(R.string.asr_error_with_code_and_detail, prefix, code, cleanDetail)
        } else {
            getString(R.string.asr_error_with_code, prefix, code)
        }
    }

    private companion object {
        const val TAG = "QingNing.Asr"
        const val MAX_SECONDS = 60
        const val ENGINE_STATE_ERROR = -1000
        const val MAX_STALE_SESSIONS = 8

        fun defaultMainPoster(): (() -> Unit) -> Unit {
            val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
            val mainHandler = mainLooper?.let(::Handler)
            return { block ->
                if (mainHandler == null || Looper.myLooper() === mainLooper) {
                    block()
                } else {
                    mainHandler.post(block)
                }
            }
        }
    }
}
