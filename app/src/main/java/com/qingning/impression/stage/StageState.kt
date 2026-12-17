package com.qingning.impression.stage

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.qingning.impression.AppGraph
import kotlin.math.acos

internal enum class StageMode { IDLE, TEXT_INPUT, LISTENING, THINKING }

internal enum class HudSlot { DRAFT, VOICE, TOAST }

internal const val NOTEBOOK_RECALL_MAX_DISTANCE_METERS = 1.2f
internal const val NOTEBOOK_RECALL_MAX_ANGLE_DEGREES = 50f

internal enum class MainWindowShowAction {
    NO_OP,
    RESTORE_ONLY,
    RECALL_NEAR_USER,
    OPEN_NEW,
}

internal data class HeadPoseDelta(val distanceMeters: Float, val angleDegrees: Float?)

/** Computes translation distance and forward turn angle between two head poses. */
internal fun headPoseDelta(
    from: Pair<Vector3, Quat>,
    to: Pair<Vector3, Quat>,
): HeadPoseDelta {
    val distance = distanceBetween(from.first, to.first)
    val fromForward = from.second.rotateVector(Vector3.BACK).safeNormalized()
    val toForward = to.second.rotateVector(Vector3.BACK).safeNormalized()
    val angle = if (fromForward != null && toForward != null) {
        val dot = Vector3.dot(fromForward, toForward).coerceIn(-1f, 1f)
        Math.toDegrees(acos(dot.toDouble())).toFloat()
    } else {
        null
    }
    return HeadPoseDelta(distanceMeters = distance, angleDegrees = angle)
}

/**
 * Returns true when the user has moved (>= [maxDistanceMeters]) or turned (>= [maxAngleDegrees])
 * far enough from the head pose where the Notebook window was last visible that restoring it in
 * place would leave it out of sight.
 */
internal fun shouldRecallNotebookWindow(
    lastVisibleHeadPose: Pair<Vector3, Quat>?,
    currentHeadPose: Pair<Vector3, Quat>?,
    maxDistanceMeters: Float = NOTEBOOK_RECALL_MAX_DISTANCE_METERS,
    maxAngleDegrees: Float = NOTEBOOK_RECALL_MAX_ANGLE_DEGREES,
): Boolean {
    if (lastVisibleHeadPose == null || currentHeadPose == null) return false
    val delta = headPoseDelta(lastVisibleHeadPose, currentHeadPose)
    if (!delta.distanceMeters.isFinite() || delta.distanceMeters >= maxDistanceMeters) return true
    val angle = delta.angleDegrees ?: return false
    return angle >= maxAngleDegrees
}

/**
 * Decides how Full Space should bring back the single Notebook window without ever spawning a
 * duplicate alongside a live minimized DefaultWindowContainer.
 */
internal fun resolveMainWindowShowAction(
    isVisible: Boolean,
    hasLiveWindow: Boolean,
    allowCreate: Boolean,
    shouldRecall: Boolean = false,
): MainWindowShowAction = when {
    isVisible -> MainWindowShowAction.NO_OP
    hasLiveWindow && allowCreate && shouldRecall -> MainWindowShowAction.RECALL_NEAR_USER
    hasLiveWindow -> MainWindowShowAction.RESTORE_ONLY
    allowCreate -> MainWindowShowAction.OPEN_NEW
    else -> MainWindowShowAction.NO_OP
}

/**
 * Tracks the real observed lifecycle of the Notebook window alongside explicit open/close
 * commands from Full Space, distinguishing minimized (`onStop`) from closed (`onDestroy`) so
 * Stage transitions never spawn a duplicate LaunchActivity container.
 */
internal object MainPanelState {
    private val liveWindows = mutableSetOf<Int>()
    private val visibleWindows = mutableSetOf<Int>()

    var visible by mutableStateOf(false)
        private set

    var hasLiveWindow by mutableStateOf(false)
        private set

    var commandSeq by mutableIntStateOf(0)
        private set

    var commandOpen by mutableStateOf(false)
        private set

    private var pendingAutoHideOnEnter = false
    private var lastToggleAt = 0L

    /** Called by LaunchActivity.onCreate when a Notebook window container is instantiated. */
    fun reportWindowCreated(windowToken: Int) {
        liveWindows.add(windowToken)
        syncFlags()
    }

    /** Called by LaunchActivity.onDestroy when a Notebook window container is actually closed. */
    fun reportWindowDestroyed(windowToken: Int) {
        liveWindows.remove(windowToken)
        visibleWindows.remove(windowToken)
        syncFlags()
    }

    /** Called by LaunchActivity.onStart/onResume/onStop to track visible vs minimized state. */
    fun reportWindowVisible(windowToken: Int, open: Boolean) {
        if (open) {
            liveWindows.add(windowToken)
            visibleWindows.add(windowToken)
        } else {
            visibleWindows.remove(windowToken)
        }
        syncFlags()
    }

    /** Optimistically marks live Notebook windows hidden right after minimizeWindowContainer succeeds. */
    fun reportAllMinimized() {
        visibleWindows.clear()
        syncFlags()
    }

    /** Requests a one-shot auto-hide when entering Stage to locate a specific mark. */
    fun requestAutoHideOnStageEnter() {
        pendingAutoHideOnEnter = true
    }

    /** Consumes the one-shot locate-mark auto-hide flag inside MemoryStage startup. */
    fun consumeAutoHideOnStageEnter(): Boolean {
        val pending = pendingAutoHideOnEnter
        pendingAutoHideOnEnter = false
        return pending
    }

    /** Issues an explicit open/close request handled by MemoryStageScreen. */
    fun applyVisible(value: Boolean) {
        commandOpen = value
        commandSeq += 1
        AppGraph.diagnostics.record("Window", "request open=$value seq=$commandSeq")
    }

    /** Debounced toggle so rapid B/fist/right-click transitions never race each other. */
    fun toggle(nowMillis: Long = System.currentTimeMillis()) {
        if (nowMillis - lastToggleAt < TOGGLE_DEBOUNCE_MILLIS) return
        lastToggleAt = nowMillis
        applyVisible(!visible)
    }

    internal fun resetForTest() {
        liveWindows.clear()
        visibleWindows.clear()
        visible = false
        hasLiveWindow = false
        commandSeq = 0
        commandOpen = false
        pendingAutoHideOnEnter = false
        lastToggleAt = 0L
    }

    private fun syncFlags() {
        val nextLive = liveWindows.isNotEmpty()
        val nextVisible = visibleWindows.isNotEmpty()
        if (hasLiveWindow != nextLive || visible != nextVisible) {
            hasLiveWindow = nextLive
            visible = nextVisible
            AppGraph.diagnostics.record("Window", "observed live=$nextLive visible=$nextVisible")
        }
    }

    private const val TOGGLE_DEBOUNCE_MILLIS = 350L
}

/**
 * Tracks the active Full-Space Stage session with a monotonic token so delayed `ON_STOP` or
 * `onDispose` callbacks from a closing Stage never clobber a newly opened Stage.
 */
internal object StagePresence {
    private var nextToken = 0
    private var currentToken: Int? = null

    var active by mutableStateOf(false)
        private set

    var backgrounded by mutableStateOf(false)
        private set

    fun nextSessionToken(): Int = ++nextToken

    fun onEnter(token: Int) {
        currentToken = token
        active = true
        backgrounded = false
    }

    fun onActive(token: Int): Boolean {
        if (currentToken != token) return false
        active = true
        backgrounded = false
        return true
    }

    fun onBackgrounded(token: Int): Boolean {
        if (currentToken != token) return false
        active = false
        backgrounded = true
        return true
    }

    fun onDestroyed(token: Int): Boolean {
        if (currentToken != token) return false
        active = false
        backgrounded = false
        return true
    }

    fun onDisposed(token: Int): Boolean {
        if (currentToken != token) return false
        currentToken = null
        active = false
        backgrounded = false
        return true
    }

    fun markInactive() {
        active = false
    }

    fun clearBackgrounded() {
        backgrounded = false
    }

    internal fun resetForTest() {
        currentToken = null
        active = false
        backgrounded = false
    }
}

internal const val COLD_LOCATE_SETTLE_MILLIS = 1000L
internal const val MIN_LOCATE_POSITIONED_FRAMES = 2

/**
 * Decides whether a pending mark-locate cue (aqua glow + 3D spatial chime) may fire on this frame.
 *
 * Cold entries from Shared Space wait for ON_RESUME, a valid HMD pose, at least two positioned
 * frames (so the native ECS/audio scene graph commits the mark's real world transform instead of
 * (0,0,0)), and the OS space-transition fade-in window ([coldSettleMillis]). Warm entries already
 * inside Full Space only require a started Stage, valid HMD pose, and positioned entity.
 */
internal fun isLocateCueReady(
    coldEntry: Boolean,
    stageStarted: Boolean,
    stageResumed: Boolean,
    hasValidHmdPose: Boolean,
    positionedFrames: Int,
    resumedAtMillis: Long?,
    nowMillis: Long,
    coldSettleMillis: Long = COLD_LOCATE_SETTLE_MILLIS,
): Boolean {
    if (!hasValidHmdPose || positionedFrames < MIN_LOCATE_POSITIONED_FRAMES) return false
    if (!coldEntry) return stageStarted
    if (!stageResumed) return false
    val resumedAt = resumedAtMillis ?: return false
    return (nowMillis - resumedAt) >= coldSettleMillis
}

/**
 * Coordinates locating a mark from the Notebook to the 3D Stage without moving the mark entity.
 *
 * A locate request passes through two phases: pending ([pendingMarkId], [pendingColdEntry]) while
 * awaiting Stage readiness, then active ([highlightedMarkId], [highlightSeq]) once [StageController]
 * confirms the mark is placed at its real world coordinates so glow and 3D audio fire in lockstep.
 */
internal object MarkFocus {
    var pendingMarkId by mutableStateOf<String?>(null)
        private set

    var pendingColdEntry by mutableStateOf(false)
        private set

    var pendingSeq by mutableIntStateOf(0)
        private set

    var highlightedMarkId by mutableStateOf<String?>(null)
        private set

    var highlightSeq by mutableIntStateOf(0)
        private set

    /** Existing floating note waiting to be pinned onto a real wall or desk in Full Space. */
    var pendingPlaceMarkId by mutableStateOf<String?>(null)
        private set

    fun requestLocate(id: String, coldEntry: Boolean) {
        pendingPlaceMarkId = null
        if (coldEntry) highlightedMarkId = null
        pendingMarkId = id
        pendingColdEntry = coldEntry
        pendingSeq += 1
    }

    fun requestPlace(id: String) {
        pendingMarkId = null
        pendingColdEntry = false
        highlightedMarkId = null
        pendingPlaceMarkId = id
    }

    fun clearPlace(id: String? = null) {
        if (id == null || pendingPlaceMarkId == id) {
            pendingPlaceMarkId = null
        }
    }

    fun activatePending(id: String): Boolean {
        if (pendingMarkId != id) return false
        pendingMarkId = null
        pendingColdEntry = false
        highlightedMarkId = id
        highlightSeq += 1
        return true
    }

    fun clearHighlight(id: String) {
        if (highlightedMarkId == id) highlightedMarkId = null
    }

    fun clear(id: String) {
        if (pendingMarkId == id) {
            pendingMarkId = null
            pendingColdEntry = false
        }
        if (highlightedMarkId == id) highlightedMarkId = null
        if (pendingPlaceMarkId == id) pendingPlaceMarkId = null
    }

    /** Clears all transient locate/place targets when leaving Full Space or starting a plain entry. */
    fun clearAll() {
        pendingMarkId = null
        pendingColdEntry = false
        highlightedMarkId = null
        pendingPlaceMarkId = null
    }

    internal fun resetForTest() {
        pendingMarkId = null
        pendingColdEntry = false
        pendingSeq = 0
        highlightedMarkId = null
        highlightSeq = 0
        pendingPlaceMarkId = null
    }
}

internal class StageUiState {
    var mode by mutableStateOf(StageMode.IDLE)
    var draft by mutableStateOf("")
    var editingMarkId by mutableStateOf<String?>(null)
    var partial by mutableStateOf("")
    var toast by mutableStateOf<String?>(null)
    var savingText by mutableStateOf(false)
}
