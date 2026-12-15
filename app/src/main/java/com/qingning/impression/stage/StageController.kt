package com.qingning.impression.stage

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.controller.ControllerActionData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.clearAccessibilityActions
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.qingning.impression.AppGraph
import com.qingning.impression.R
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.PlanePose
import com.qingning.impression.data.Pose3
import com.qingning.impression.data.SILENT_TIMER_PRESETS_MILLIS
import com.qingning.impression.platform.hasAudioPermission
import com.qingning.impression.platform.hasEyeTrackingPermission
import com.qingning.impression.platform.hasHandTrackingPermission
import com.qingning.impression.platform.hasSpatialDataPermission
import com.qingning.impression.speech.AsrState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the 3D half of the Stage: camera-relative panels and every trace entity.
 * The composable only creates panels; all spatial maths happens here.
 */
internal class StageController(
    private val context: Context,
    private val scope: CoroutineScope,
    val ui: StageUiState,
) {
    private var content: SpatialViewContent? = null
    private var worldRoot: Entity? = null
    private val tracker = SurfaceTracker(scope)
    private val worldAnchors = WorldAnchorTracker(scope) {
        tracker.onRecenterDetected()
    }
    private val hmd = HMDTrackingProvider()
    private val eye = EyeTrackingProvider()
    private val hand = HandTrackingProvider()
    private val controller = ControllerTrackingProvider()
    private val fistOpenDetector = FistOpenGestureDetector()
    private val gazeBloomTracker = GazeBloomTracker()
    private val anchorPool = SpatialAnchorPool(scope)

    @Volatile
    var triggerPressed = false
        private set

    @Volatile
    var controllerNonTriggerPressed = false
        private set

    @Volatile
    private var bPressed = false

    private val controllerActions =
        ControllerTrackingProvider.ControllerActionListener { data: ControllerActionData ->
            triggerPressed = data.right.triggerPressed || data.left.triggerPressed
            controllerNonTriggerPressed =
                data.right.aButtonPressed || data.right.bButtonPressed ||
                data.right.gripPressed || data.right.thumbstickPressed ||
                data.left.xButtonPressed || data.left.yButtonPressed ||
                data.left.gripPressed || data.left.thumbstickPressed
            val pressed = data.right.bButtonPressed
            if (pressed && !bPressed) {
                scope.launch {
                    if (StagePresence.active) MainPanelState.toggle()
                }
            }
            bPressed = pressed
        }
    private val hud = mutableMapOf<HudSlot, Entity>()
    private val markEntities = mutableMapOf<String, Entity>()
    private val markPositionedFrames = mutableMapOf<String, Int>()
    private val lastMarkPositions = mutableMapOf<String, Vector3>()
    private val lastJumpLogAt = mutableMapOf<String, Long>()
    private val distantMarks = mutableStateMapOf<String, Boolean>()
    private val manualExpandedMarks = mutableStateMapOf<String, Boolean>()
    private val autoCollapsedByDistance = mutableSetOf<String>()
    private val gazeBloomedMarks = mutableStateMapOf<String, Boolean>()
    private val latestSurfacePoses = LinkedHashMap<String, Pair<Vector3, Quat>>()
    private val newlyCreatedMarks = mutableSetOf<String>()
    private val pendingCreateMarkIds = mutableSetOf<String>()
    private val markGeoLogged = mutableSetOf<String>()
    private var lastPrunedMarks: List<Mark>? = null
    private val pendingEntities = mutableListOf<Entity>()
    private data class SurfaceProxyState(
        val entity: Entity,
        var center: Vector3,
        var normal: Vector3,
        var axisV: Vector3,
        var halfWidth: Float,
        var halfHeight: Float,
    )

    private val surfaceProxies = LinkedHashMap<String, SurfaceProxyState>()
    private val locateAudio = LocateAudioPlayer(scope)
    private var stageStarted = false
    private var stageResumed = false
    private var stageResumedAtMillis: Long? = null
    private var latestHeadPose: Pair<Vector3, Quat>? = null
    private var lastNotebookVisibleHeadPose: Pair<Vector3, Quat>? = null
    private var proxiedSurfaceVersion = -1
    private var proxyBuiltAt = 0L
    private var headPoseLogged = false
    private var eyePoseLogged = false
    private var eyeStarted = false
    private var handStarted = false
    private var noPoseLogged = false
    private var poseLogAt = 0L
    private var needsPermission = false
    private var notInFullSpaceSince = 0L

    // Dirty-check cache for the Draft editor panel so idle frames never mutate its transform
    // (preventing TextSelector / selection popup flicker while typing).
    private var lastDraftEnabled: Boolean? = null
    private var lastDraftPos: Vector3? = null
    private var lastDraftRot: Quat? = null
    private var lastDraftText: String? = null

    // Dirty-check cache for the surface-anchored Voice transcription capsule.
    private var lastVoiceEnabled: Boolean? = null
    private var lastVoicePos: Vector3? = null
    private var lastVoiceRot: Quat? = null
    private var lastVoiceText: String? = null

    /** Landing dot shown only after a pinch begins; never a gaze-following cursor. */
    private var placementMarker: Entity? = null

    private var pendingHit: SurfaceHit? = null
    private var voiceHit: SurfaceHit? = null
    private var pressActive = false
    private var longPressFired = false
    private var pressStart = 0L
    private var longPressJob: Job? = null
    private var voicePollJob: Job? = null
    private var finishVoiceJob: Job? = null
    private var confirmTextJob: Job? = null
    private var toastJob: Job? = null

    fun onContentReady(spatialContent: SpatialViewContent) {
        content = spatialContent
        val root = Entity()
        spatialContent.addEntity(root)
        worldRoot = root
        tracker.attachTo(root)
        worldAnchors.attachTo(root)
        anchorPool.attach(spatialContent)
        placementMarker = buildPlacementMarker()?.also {
            it.enabled = false
            spatialContent.addEntity(it)
        }
        locateAudio.preload(AppGraph.settings.locateSound)

        pendingEntities.forEach { spatialContent.addEntity(it) }
        pendingEntities.clear()
        markEntities.forEach { (id, entity) -> publishMark(id, entity) }
        hud.forEach { (slot, entity) -> publishHud(slot, entity) }
        surfaceProxies.forEach { (uuid, proxy) -> publishSurface(uuid, proxy.entity) }

        runCatching {
            val result = hmd.start()
            Log.i(TAG, "hmd start result=$result support=${hmd.supportState}")
        }.onFailure { Log.e(TAG, "hmd start failed", it) }
        startEyeTracking()
        startHandTracking()

        runCatching {
            controller.addControllerActionListener(controllerActions)
            controller.start()
        }.onFailure { Log.e(TAG, "controller start failed", it) }

        if (context.hasSpatialDataPermission()) {
            tracker.start()
            worldAnchors.start()
        } else {
            needsPermission = true
        }
    }

    private fun startEyeTracking() {
        if (eyeStarted || !context.hasEyeTrackingPermission()) return
        runCatching {
            val result = eye.start()
            eyeStarted = true
            Log.i(TAG, "eye start result=$result support=${eye.supportState}")
        }.onFailure { Log.e(TAG, "eye start failed", it) }
    }

    private fun startHandTracking() {
        if (handStarted || !context.hasHandTrackingPermission()) return
        runCatching {
            val result = hand.start()
            handStarted = true
            Log.i(TAG, "hand start result=$result support=${hand.supportState}")
            AppGraph.diagnostics.record("Hand", "started result=$result")
        }.onFailure { Log.e(TAG, "hand start failed", it) }
    }

    /** Only a measured surface belongs to the room; null and panel targets stay with Compose. */
    fun ownsPointerTarget(entity: Entity?): Boolean =
        surfaceProxies.values.any { it.entity === entity }

    val hasActivePress: Boolean get() = pressActive

    fun onPermissionGranted() {
        startEyeTracking()
        startHandTracking()
        if (!needsPermission || !context.hasSpatialDataPermission()) return
        needsPermission = false
        tracker.start()
        worldAnchors.start()
    }

    fun onStageLifecycle(started: Boolean, resumed: Boolean) {
        stageStarted = started
        val becomingResumed = resumed && !stageResumed
        stageResumed = resumed
        if (becomingResumed) {
            stageResumedAtMillis = SystemClock.uptimeMillis()
        } else if (!started) {
            stageResumedAtMillis = null
            cancelActiveInteractions()
        }
    }

    /** Stops in-flight presses, microphone capture, and locate audio when Stage backgrounds. */
    private fun cancelActiveInteractions() {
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
        pendingHit = null
        voiceHit = null
        if (ui.mode != StageMode.IDLE) {
            ui.mode = StageMode.IDLE
            ui.draft = ""
            ui.draftTimerMillis = 0L
            ui.editingMarkId = null
            ui.partial = ""
        }
        ui.savingText = false
        locateAudio.stopActive()
        fistOpenDetector.reset()
        gazeBloomTracker.reset()
        gazeBloomedMarks.clear()
        AppGraph.asr.cancel()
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
                AppGraph.asr.cancel()
                ui.mode = StageMode.IDLE
                ui.partial = ""
            }
        }
        pendingHit = null
        voiceHit = null
    }

    fun showSaveFailedToast() {
        toast(context.getString(R.string.save_failed_body))
    }

    fun shouldRecallNotebook(): Boolean =
        shouldRecallNotebookWindow(lastNotebookVisibleHeadPose, latestHeadPose ?: currentHeadPose())

    fun recordNotebookShownAtCurrentHead() {
        (latestHeadPose ?: currentHeadPose())?.let { lastNotebookVisibleHeadPose = it }
    }

    fun describeNotebookRecallDelta(): String {
        val last = lastNotebookVisibleHeadPose ?: return "no-anchor"
        val cur = latestHeadPose ?: currentHeadPose() ?: return "no-head"
        val delta = headPoseDelta(last, cur)
        return String.format(
            java.util.Locale.US,
            "dist=%.2fm angle=%.0fdeg",
            delta.distanceMeters,
            delta.angleDegrees ?: 0f,
        )
    }

    fun dispose() {
        placementMarker = null
        pressActive = false
        stageStarted = false
        stageResumed = false
        stageResumedAtMillis = null
        latestHeadPose = null
        lastNotebookVisibleHeadPose = null
        lastPrunedMarks = null
        markPositionedFrames.clear()
        lastMarkPositions.clear()
        lastJumpLogAt.clear()
        markGeoLogged.clear()
        newlyCreatedMarks.clear()
        pendingCreateMarkIds.clear()
        distantMarks.clear()
        manualExpandedMarks.clear()
        autoCollapsedByDistance.clear()
        gazeBloomedMarks.clear()
        latestSurfacePoses.clear()
        gazeBloomTracker.reset()
        anchorPool.dispose()
        surfaceProxies.clear()
        hud.clear()
        markEntities.clear()
        pendingEntities.clear()
        longPressJob?.cancel()
        voicePollJob?.cancel()
        finishVoiceJob?.cancel()
        confirmTextJob?.cancel()
        toastJob?.cancel()
        locateAudio.dispose()
        tracker.stop()
        worldAnchors.stop()
        runCatching {
            controller.removeControllerActionListener(controllerActions)
            controller.stop()
        }
        runCatching { hmd.stop() }
        if (eyeStarted) {
            runCatching { eye.stop() }
            eyeStarted = false
        }
        if (handStarted) {
            runCatching { hand.stop() }
            handStarted = false
            fistOpenDetector.reset()
        }
        AppGraph.asr.cancel()
    }

    fun attachHud(slot: HudSlot, entity: Entity) {
        hud[slot] = entity
        if (slot == HudSlot.DRAFT) {
            entity.enabled = false
            lastDraftEnabled = null
            lastDraftPos = null
            lastDraftRot = null
            lastDraftText = null
        } else if (slot == HudSlot.VOICE) {
            entity.enabled = false
            lastVoiceEnabled = null
            lastVoicePos = null
            lastVoiceRot = null
            lastVoiceText = null
        }
        entity.components.set(
            AccessibilityComponent(
                label = context.getString(
                    when (slot) {
                        HudSlot.DRAFT -> R.string.a11y_hud_draft
                        HudSlot.VOICE -> R.string.a11y_hud_voice
                        HudSlot.TOAST -> R.string.a11y_hud_toast
                    },
                ),
                value = "",
            ).apply { isAccessibilityElement = true },
        )
        publishHud(slot, entity)
        attach(entity)
    }

    fun detach(entity: Entity) {
        if (hud[HudSlot.DRAFT] === entity) {
            lastDraftEnabled = null
            lastDraftPos = null
            lastDraftRot = null
            lastDraftText = null
        }
        if (hud[HudSlot.VOICE] === entity) {
            lastVoiceEnabled = null
            lastVoicePos = null
            lastVoiceRot = null
            lastVoiceText = null
        }
        hud.values.removeAll { it === entity }
        pendingEntities.removeAll { it === entity }
        releaseEntity(entity)
    }

    fun attachMark(mark: Mark, entity: Entity) {
        markEntities[mark.id]?.let { old -> if (old !== entity) releaseEntity(old) }
        markEntities[mark.id] = entity
        markPositionedFrames.remove(mark.id)
        entity.enabled = false
        entity.components.set(
            AccessibilityComponent(
                label = context.getString(R.string.a11y_mark_label),
                value = mark.text,
            ).apply {
                isAccessibilityElement = true
            },
        )
        publishMark(mark.id, entity)
        attach(entity)
    }

    fun detachMark(id: String, entity: Entity) {
        if (markEntities[id] === entity) {
            markEntities.remove(id)
        }
        markPositionedFrames.remove(id)
        if (AppGraph.marks.find(id)?.done != false) newlyCreatedMarks.remove(id)
        pendingEntities.removeAll { it === entity }
        releaseEntity(entity)
    }

    private fun releaseEntity(entity: Entity) {
        entity.enabled = false
        runCatching { content?.clearAccessibilityActions(entity) }
        runCatching { content?.removeEntity(entity) }
        runCatching { entity.destroy() }
    }

    fun isMarkDistant(id: String): Boolean = distantMarks[id] == true

    /** Effective display expansion combining user intent, distant auto-collapse, gaze-bloom, and locate highlight. */
    fun isMarkExpanded(id: String): Boolean {
        if (MarkFocus.highlightedMarkId == id) return true
        if (gazeBloomedMarks[id] == true) return true
        val manual = manualExpandedMarks[id]
        if (manual != null) return manual
        return distantMarks[id] != true
    }

    /** Applies explicit user expand/collapse intent and suppresses accidental immediate gaze re-bloom. */
    fun setMarkManualExpanded(id: String, expanded: Boolean) {
        autoCollapsedByDistance.remove(id)
        manualExpandedMarks[id] = expanded
        if (expanded) {
            gazeBloomTracker.clearMark(id)
            gazeBloomedMarks.remove(id)
        } else {
            gazeBloomTracker.suppressMark(id, MANUAL_COLLAPSE_GAZE_COOLDOWN_MILLIS, SystemClock.uptimeMillis())
            gazeBloomedMarks.remove(id)
        }
    }

    /** Opens the surface-anchored Draft editor pre-populated to edit an existing mark in place. */
    fun openEditMark(mark: Mark) {
        if (ui.savingText) return
        val (surfacePos, surfaceRot) = latestSurfacePoses[mark.id] ?: resolvePose(mark)
        val normal = surfaceRot.rotateVector(Vector3.FORWARD)
        val contact = surfacePos - normal * SURFACE_OFFSET
        val displayPose = resolvePanelDisplayPose(surfacePos, surfaceRot, expanded = true)
        val displayNormal = displayPose.second.rotateVector(Vector3.FORWARD)
        val editorTarget = SurfaceHit(
            surface = mark.surfaceUuid?.let(tracker::surface),
            point = if (isHorizontalUpwardRotation(surfaceRot)) displayPose.first else contact,
            normal = if (isHorizontalUpwardRotation(surfaceRot)) displayNormal else normal,
            distance = 1f,
            rotation = displayPose.second,
        )
        pressActive = false
        longPressFired = false
        longPressJob?.cancel()
        longPressJob = null
        pendingHit = editorTarget
        ui.editingMarkId = mark.id
        ui.draft = mark.text
        ui.draftTimerMillis = mark.timerDurationMillis
            ?.takeIf { it in SILENT_TIMER_PRESETS_MILLIS }
            ?: 0L
        ui.mode = StageMode.TEXT_INPUT
    }

    /** Plays the selected locate chime in true 3D spatial audio directly from the target mark's Entity. */
    fun playMarkLocateSound(markId: String) {
        val sound = AppGraph.settings.locateSound
        val entity = markEntities[markId] ?: return
        locateAudio.play(markId, entity, sound)
    }

    private fun attach(entity: Entity) {
        val current = content
        if (current == null) {
            pendingEntities.add(entity)
        } else {
            current.addEntity(entity)
        }
    }

    // ---------------------------------------------------------------- gestures

    fun onPressDown(
        targetedEntity: Entity?,
        kind: InteractionKind,
        pointerPosition: Vector3? = null,
    ): Boolean {
        if (ui.mode != StageMode.IDLE || pressActive || !ownsPointerTarget(targetedEntity)) return false
        val rawHit = pointerPosition?.let { hitAtPointer(targetedEntity, it) }
            ?: hitOnTarget(targetedEntity, kind)
        if (rawHit == null) {
            toast(
                if (kind == InteractionKind.GazePinch) gazeUnavailableMessage()
                else context.getString(R.string.toast_aim_surface_retry),
            )
            return false
        }
        val headRotation = currentHeadPose()?.second
        val current = if (rawHit.normal.y > 0.7f && headRotation != null) {
            val up = floorUpFromHead(
                normal = rawHit.normal,
                headForward = headRotation.rotateVector(Vector3.BACK),
                headUp = headRotation.rotateVector(Vector3.UP),
                fallback = rawHit.rotation.rotateVector(Vector3.UP),
            )
            rawHit.copy(rotation = facingQuat(rawHit.normal, up))
        } else {
            rawHit
        }
        Log.i(TAG, "press begin kind=$kind surface=${current.surface?.uuid?.take(8)}")
        pressActive = true
        longPressFired = false
        pressStart = SystemClock.uptimeMillis()
        pendingHit = current
        longPressJob = scope.launch {
            delay(LONG_PRESS_MILLIS)
            if (pressActive && !longPressFired) {
                longPressFired = true
                if (AppGraph.settings.longPressVoice) beginVoice(current) else openTextInput(current)
            }
        }
        return true
    }

    private fun hitAtPointer(entity: Entity?, viewPosition: Vector3): SurfaceHit? {
        val currentContent = content ?: return null
        val uuid = surfaceProxies.entries.firstOrNull { it.value.entity === entity }?.key ?: return null
        val surface = tracker.surface(uuid) ?: return null
        val cameraPosition = currentHeadPose()?.first ?: return null
        val point = runCatching {
            currentContent.convertPosition(
                viewPosition,
                ViewCoordinateSpace.Local,
                currentContent.localSpatialCoordinateSpace,
            )
        }.getOrNull() ?: return null
        return tracker.hitAt(surface, point, cameraPosition)
    }

    fun onPressUp() {
        if (!pressActive) return
        pressActive = false
        longPressJob?.cancel()
        longPressJob = null
        fistOpenDetector.suppressFor(PRESS_GESTURE_COOLDOWN_MILLIS, SystemClock.uptimeMillis())
        if (longPressFired) {
            longPressFired = false
            if (ui.mode == StageMode.LISTENING) finishVoice()
            return
        }
        openTextInput(pendingHit)
    }

    /** Uses the same ray family as the SDK event instead of routing controllers through the eyes. */
    private fun hitOnTarget(
        entity: Entity?,
        kind: InteractionKind,
    ): SurfaceHit? {
        val uuid = entity?.let { target ->
            surfaceProxies.entries.firstOrNull { it.value.entity === target }?.key
        } ?: return null
        val surface = tracker.surface(uuid) ?: return null
        val poses = when (kind) {
            InteractionKind.GazePinch ->
                listOfNotNull(currentEyePose())
            InteractionKind.RayBasedPinch ->
                currentControllerPoses()
            InteractionKind.Pointer ->
                currentControllerPoses().ifEmpty { listOfNotNull(currentEyePose()) }
            else -> emptyList()
        }
        return poses.mapNotNull { (position, rotation) ->
            tracker.hitOn(
                surface = surface,
                origin = position,
                direction = rotation.rotateVector(Vector3.BACK),
                cameraPosition = currentHeadPose()?.first ?: position,
                maxDistance = GAZE_MAX_DISTANCE,
            )
        }.minByOrNull { it.distance }
    }

    private fun gazeUnavailableMessage(): String = context.getString(
        when (runCatching { eye.supportState }.getOrNull()) {
            DataProvider.SupportState.WITHOUT_PERMISSION -> R.string.toast_gaze_need_permission
            DataProvider.SupportState.NOT_IN_FULL_SPACE -> R.string.toast_gaze_full_space_only
            DataProvider.SupportState.DEVICE_NOT_SUPPORTED -> R.string.toast_gaze_unsupported
            else -> R.string.toast_gaze_no_hit_retry
        },
    )

    fun openTextInput(target: SurfaceHit?) {
        pressActive = false
        longPressFired = false
        longPressJob?.cancel()
        longPressJob = null
        if (target == null) {
            toast(context.getString(R.string.toast_gaze_no_hit_relook))
            return
        }
        pendingHit = target
        ui.editingMarkId = null
        ui.draft = ""
        ui.draftTimerMillis = 0L
        ui.mode = StageMode.TEXT_INPUT
    }

    fun confirmText() {
        if (ui.savingText) return
        val target = pendingHit ?: return
        val text = ui.draft.trim()
        if (text.isEmpty()) return
        val editingId = ui.editingMarkId
        val selectedTimerMillis = ui.draftTimerMillis
        ui.savingText = true
        confirmTextJob?.cancel()
        confirmTextJob = scope.launch {
            val saved = try {
                if (editingId != null) {
                    val now = System.currentTimeMillis()
                    val nextDue = if (selectedTimerMillis > 0L) now + selectedTimerMillis else null
                    val updated = AppGraph.marks.updateById(editingId) { latest ->
                        latest.withEdited(
                            text = text,
                            dueAtMillis = nextDue,
                            timerDurationMillis = if (nextDue != null) selectedTimerMillis else null,
                        )
                    }
                    if (!updated) showSaveFailedToast()
                    updated
                } else {
                    createMark(text, MarkKind.TEXT, target, timerDurationMillis = selectedTimerMillis)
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
        ui.draftTimerMillis = 0L
        ui.editingMarkId = null
        pendingHit = null
        fistOpenDetector.suppressFor(PRESS_GESTURE_COOLDOWN_MILLIS, SystemClock.uptimeMillis())
    }

    private fun beginVoice(target: SurfaceHit) {
        if (!context.hasAudioPermission()) {
            toast(context.getString(R.string.toast_mic_missing_fallback_text))
            openTextInput(target)
            return
        }
        pendingHit = target
        voiceHit = target
        if (!AppGraph.asr.start()) {
            toast(AppGraph.asr.lastError ?: context.getString(R.string.toast_voice_unavailable))
            pendingHit = null
            voiceHit = null
            return
        }
        ui.partial = ""
        ui.mode = StageMode.LISTENING
        voicePollJob?.cancel()
        voicePollJob = scope.launch {
            while (ui.mode == StageMode.LISTENING) {
                ui.partial = AppGraph.asr.partial
                val error = AppGraph.asr.lastError
                if (AppGraph.asr.state == AsrState.IDLE && error != null) {
                    pendingHit = null
                    voiceHit = null
                    ui.mode = StageMode.IDLE
                    toast(error)
                    break
                }
                delay(100)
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
            val text = AppGraph.asr.stopAndAwait()
            val error = AppGraph.asr.lastError
            if (target != null && text.isNotEmpty() && error == null) {
                createMark(text, MarkKind.VOICE, target)
            } else {
                toast(error ?: context.getString(R.string.toast_voice_not_heard))
            }
            if (ui.mode == StageMode.THINKING) {
                pendingHit = null
                voiceHit = null
                ui.mode = StageMode.IDLE
                fistOpenDetector.suppressFor(PRESS_GESTURE_COOLDOWN_MILLIS, SystemClock.uptimeMillis())
            }
        }
    }

    private suspend fun createMark(
        text: String,
        kind: MarkKind,
        target: SurfaceHit,
        timerDurationMillis: Long = 0L,
    ): Boolean {
        val surface = target.surface
        val surfaceKind = classifySurfaceKind(surface, target.normal)
        val now = System.currentTimeMillis()
        val dueAtMillis = if (timerDurationMillis > 0L) now + timerDurationMillis else null
        val storedTimerDuration = if (dueAtMillis != null) timerDurationMillis else null
        val mark =
            if (surface == null) {
                Mark.create(
                    text = text,
                    kind = kind,
                    surfaceUuid = null,
                    localPose = null,
                    worldPose = Pose3(target.point, target.rotation),
                    surfaceKind = surfaceKind,
                    dueAtMillis = dueAtMillis,
                    timerDurationMillis = storedTimerDuration,
                    now = now,
                )
            } else {
                // Persist the contact pose, not a camera-relative offset. Rendering applies one
                // explicit panel-local Z bias to both new and previously saved marks.
                val point = target.point
                val localPosition =
                    surface.anchorRotation.conjugate().rotateVector(point - surface.anchorPosition)
                val localRotation = surface.anchorRotation.conjugate() * target.rotation
                val delta = point - surface.center
                val planePose = PlanePose(
                    u = Vector3.dot(delta, surface.axisU),
                    v = Vector3.dot(delta, surface.axisV),
                    offset = 0f,
                )
                Mark.create(
                    text = text,
                    kind = kind,
                    surfaceUuid = surface.uuid,
                    localPose = Pose3(localPosition, localRotation),
                    worldPose = Pose3(point, target.rotation),
                    planePose = planePose,
                    surfaceKind = surfaceKind,
                    dueAtMillis = dueAtMillis,
                    timerDurationMillis = storedTimerDuration,
                    now = now,
                )
            }
        // Register as newly created BEFORE awaiting MarkStore.add() because persist() publishes
        // _marks.value on the IO thread before resuming this coroutine on Main.
        pendingCreateMarkIds.add(mark.id)
        newlyCreatedMarks.add(mark.id)
        val saved = try {
            AppGraph.marks.add(mark)
        } finally {
            pendingCreateMarkIds.remove(mark.id)
        }
        if (!saved) {
            newlyCreatedMarks.remove(mark.id)
            showSaveFailedToast()
            return false
        }
        AppGraph.diagnostics.record(
            "Mark",
            "created ${mark.id.take(8)} surface=${surface?.uuid?.take(8) ?: "air"} at=(${fmt(target.point)})",
        )
        // Asynchronously pin a true 6-DoF WorldAnchor so the mark stays fixed across view recentering.
        scope.launch {
            val anchorUuid = worldAnchors.createForMark(
                worldRootPosition = target.point,
                worldRootRotation = target.rotation,
                name = "mark-${mark.id.take(8)}",
            )
            if (anchorUuid != null) {
                try {
                    val bound = AppGraph.marks.updateById(mark.id) { latest ->
                        if (latest.done) null else latest.copy(worldAnchorUuid = anchorUuid)
                    }
                    if (!bound) {
                        worldAnchors.remove(anchorUuid)
                    }
                } finally {
                    worldAnchors.markAnchorBound(anchorUuid)
                }
            }
        }
        Log.i(
            TAG,
            "mark placed surface=${surface?.uuid?.take(8) ?: "air"} at=(${fmt(target.point)}) localZ=$SURFACE_OFFSET",
        )
        return true
    }

    fun releaseMarkAnchor(anchorUuid: String?) {
        anchorUuid?.let { worldAnchors.remove(it) }
    }

    /**
     * Marks a 3D note complete and releases its OS WorldAnchor inside [NonCancellable] so
     * composition teardown (when `_marks` removes the completed card) cannot skip anchor cleanup.
     */
    suspend fun completeMark(markId: String): Boolean = withContext(NonCancellable) {
        var anchorToRelease: String? = null
        val saved = AppGraph.marks.updateById(markId) { latest ->
            if (latest.done) return@updateById null
            anchorToRelease = latest.worldAnchorUuid
            latest.withDone(true)
        }
        if (saved) {
            MarkFocus.clear(markId)
            gazeBloomTracker.clearMark(markId)
            gazeBloomedMarks.remove(markId)
            manualExpandedMarks.remove(markId)
            autoCollapsedByDistance.remove(markId)
            releaseMarkAnchor(anchorToRelease)
            true
        } else {
            val current = AppGraph.marks.find(markId)
            if (current != null && !current.done) {
                showSaveFailedToast()
                false
            } else {
                true
            }
        }
    }

    private fun toast(message: String) {
        ui.toast = message
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(1600)
            if (ui.toast == message) ui.toast = null
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        ui.toast = null
    }

    // ------------------------------------------------------------------ frames

    fun onFrame(marks: List<Mark>) {
        if (eyeStarted) {
            val state = runCatching { eye.supportState }.getOrNull()
            if (state == DataProvider.SupportState.NOT_IN_FULL_SPACE) {
                val nowUptime = SystemClock.uptimeMillis()
                if (notInFullSpaceSince == 0L) {
                    notInFullSpaceSince = nowUptime
                } else if (nowUptime - notInFullSpaceSince >= 1500L && StagePresence.active) {
                    // Only treat sustained NOT_IN_FULL_SPACE as an external Stage close;
                    // brief transitions when Notebook takes focus must not flip StagePresence.
                    StagePresence.active = false
                    AppGraph.diagnostics.record("Stage", "sustained NOT_IN_FULL_SPACE")
                }
            } else {
                notInFullSpaceSince = 0L
            }
        }
        val pose = currentHeadPose()
        if (pose == null) {
            if (!noPoseLogged) {
                noPoseLogged = true
                Log.w(TAG, "no hmd pose yet support=${runCatching { hmd.supportState }.getOrNull()}")
            }
            return
        }
        noPoseLogged = false
        val (cameraPosition, cameraRotation) = pose
        latestHeadPose = pose
        if (MainPanelState.visible || lastNotebookVisibleHeadPose == null) {
            lastNotebookVisibleHeadPose = pose
        }

        syncSurfaceProxies(cameraPosition)
        checkHandFistOpenGesture()
        positionHud(cameraPosition, cameraRotation)
        updatePlacementMarker()
        updateMarkEntities(marks, cameraPosition)
        processPendingLocate(marks, SystemClock.uptimeMillis())

        val now = SystemClock.uptimeMillis()
        if (now - poseLogAt >= 5000L) {
            poseLogAt = now
            Log.i(TAG, "head=(${fmt(cameraPosition)}) planes=${tracker.surfaceCount}")
        }
    }

    /**
     * The runtime only routes gaze, hand and controller presses to entities that carry a collider
     * and an interactable component. Bare walls have neither, so every measured plane gets a thin
     * invisible collider that acts as the pointer target for that surface.
     */
    private fun syncSurfaceProxies(cameraPosition: Vector3) {
        val currentContent = content ?: return
        if (tracker.version == proxiedSurfaceVersion) return
        val now = SystemClock.uptimeMillis()
        if (now - proxyBuiltAt < PROXY_REBUILD_MILLIS) return
        proxyBuiltAt = now
        proxiedSurfaceVersion = tracker.version

        val surfaces = tracker.all().filter { it.halfWidth >= 0.03f && it.halfHeight >= 0.03f }
        val activeIds = surfaces.mapTo(mutableSetOf()) { it.uuid }
        surfaceProxies.entries.removeAll { (uuid, state) ->
            (uuid !in activeIds).also { stale ->
                if (stale) releaseEntity(state.entity)
            }
        }
        for (surface in surfaces) {
            val normal = tracker.normalFor(surface, cameraPosition) ?: continue
            val existing = surfaceProxies[surface.uuid]
            if (existing != null) {
                updateSurfaceProxyIfChanged(existing, surface, normal)
                continue
            }
            val proxy = Entity().apply { components.set(InteractableComponent()) }
            val state = SurfaceProxyState(
                entity = proxy,
                center = surface.center,
                normal = normal,
                axisV = surface.axisV,
                halfWidth = surface.halfWidth,
                halfHeight = surface.halfHeight,
            )
            applySurfaceProxyTransform(proxy, surface, normal)
            applySurfaceProxyCollider(proxy, surface)
            currentContent.addEntity(proxy)
            surfaceProxies[surface.uuid] = state
            proxy.components.set(
                AccessibilityComponent(
                    label = context.getString(R.string.a11y_surface_label),
                    value = context.getString(R.string.a11y_surface_hint),
                ).apply { isAccessibilityElement = true },
            )
            publishSurface(surface.uuid, proxy)
        }
        Log.i(TAG, "surface proxies=${surfaceProxies.size} planes=${tracker.surfaceCount}")
    }

    /** Keep entity identity stable and rebuild physics colliders only when extents actually change. */
    private fun updateSurfaceProxyIfChanged(
        state: SurfaceProxyState,
        surface: PlaneSurface,
        normal: Vector3,
    ) {
        val poseChanged = distanceBetween(state.center, surface.center) > PROXY_EPSILON ||
            distanceBetween(state.normal, normal) > PROXY_EPSILON ||
            distanceBetween(state.axisV, surface.axisV) > PROXY_EPSILON
        val sizeChanged = kotlin.math.abs(state.halfWidth - surface.halfWidth) > PROXY_EPSILON ||
            kotlin.math.abs(state.halfHeight - surface.halfHeight) > PROXY_EPSILON
        if (!poseChanged && !sizeChanged) return
        if (poseChanged) {
            applySurfaceProxyTransform(state.entity, surface, normal)
            state.center = surface.center
            state.normal = normal
            state.axisV = surface.axisV
        }
        if (sizeChanged) {
            applySurfaceProxyCollider(state.entity, surface)
            state.halfWidth = surface.halfWidth
            state.halfHeight = surface.halfHeight
        }
    }

    private fun applySurfaceProxyTransform(entity: Entity, surface: PlaneSurface, normal: Vector3) {
        entity.components[TransformComponent::class.java]?.let { transform ->
            transform.setPosition(surface.center - normal * (PROXY_THICKNESS * 0.5f + PROXY_GAP))
            transform.setQuaternion(facingQuat(normal, surface.axisV))
        }
    }

    private fun applySurfaceProxyCollider(entity: Entity, surface: PlaneSurface) {
        entity.components.set(
            CollisionComponent(
                collisionShape = listOf(
                    ShapeResource.createBox(
                        Vector3(surface.halfWidth * 2f, surface.halfHeight * 2f, PROXY_THICKNESS),
                    ),
                ),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
    }

    private fun checkHandFistOpenGesture() {
        if (!handStarted) return
        if (ui.mode != StageMode.IDLE || pressActive) {
            fistOpenDetector.reset()
            return
        }
        val data = runCatching { hand.latestData }.getOrNull() ?: return
        if (fistOpenDetector.update(data, SystemClock.uptimeMillis())) {
            AppGraph.diagnostics.record("Hand", "fist-open -> toggle Notebook")
            MainPanelState.toggle()
        }
    }

    private fun positionHud(cameraPosition: Vector3, cameraRotation: Quat) {
        val pose = cameraPosition to cameraRotation
        // Keep brief status toasts in lower peripheral FOV; draft and voice capsules anchor to the surface.
        putHud(HudSlot.TOAST, pose, 0f, -0.24f, -1.12f)
        hud[HudSlot.TOAST]?.enabled = ui.toast != null
        hud[HudSlot.TOAST]?.components?.get(AccessibilityComponent::class.java)?.value =
            ui.toast.orEmpty()
        positionVoice()
        positionDraft()
    }

    /**
     * Anchors the voice transcription capsule directly at the landing point on the target
     * wall/table so captions appear right where the mark will land and stay fixed in world space
     * when the user turns their head.
     */
    private fun positionVoice() {
        val entity = hud[HudSlot.VOICE] ?: return
        val target = voiceHit ?: pendingHit
        val active = (ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING) && target != null
        if (lastVoiceEnabled != active) {
            entity.enabled = active
            lastVoiceEnabled = active
        }
        val a11yText = if (active) {
            ui.partial.ifEmpty {
                context.getString(
                    if (ui.mode == StageMode.THINKING) R.string.a11y_voice_thinking
                    else R.string.a11y_voice_listening,
                )
            }
        } else {
            ""
        }
        if (lastVoiceText != a11yText) {
            entity.components[AccessibilityComponent::class.java]?.value = a11yText
            lastVoiceText = a11yText
        }
        if (!active) {
            lastVoicePos = null
            lastVoiceRot = null
            return
        }
        val (desiredPos, desiredRot) = voicePanelPose(target.point, target.normal, target.rotation)
        if (lastVoicePos != desiredPos || lastVoiceRot != desiredRot) {
            val transform = entity.components[TransformComponent::class.java] ?: return
            transform.setPosition(desiredPos)
            transform.setQuaternion(desiredRot)
            lastVoicePos = desiredPos
            lastVoiceRot = desiredRot
        }
    }

    /**
     * The editor is a note-sized panel pinned to the spot the user picked, not a screen.
     * Dirty-checking prevents per-frame transform/component writes that otherwise dismiss and
     * re-show Android's floating TextSelector toolbar on every frame.
     */
    private fun positionDraft() {
        val entity = hud[HudSlot.DRAFT] ?: return
        val target = pendingHit
        val editing = ui.mode == StageMode.TEXT_INPUT && target != null
        if (lastDraftEnabled != editing) {
            entity.enabled = editing
            lastDraftEnabled = editing
        }
        if (lastDraftText != ui.draft) {
            entity.components[AccessibilityComponent::class.java]?.value = ui.draft
            lastDraftText = ui.draft
        }
        if (!editing) {
            lastDraftPos = null
            lastDraftRot = null
            return
        }
        val desiredPos = target.point + target.normal * DRAFT_OFFSET
        val desiredRot = target.rotation
        if (lastDraftPos != desiredPos || lastDraftRot != desiredRot) {
            val transform = entity.components[TransformComponent::class.java] ?: return
            transform.setPosition(desiredPos)
            transform.setQuaternion(desiredRot)
            lastDraftPos = desiredPos
            lastDraftRot = desiredRot
        }
    }

    /**
     * Soft radial dot: bright centre, fully transparent rim, no ring. It has no collider or
     * InteractableComponent, so it can never intercept gaze or a press.
     */
    private fun buildPlacementMarker(): Entity? = runCatching {
        val size = 128
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val radius = size / 2f
        for (y in 0 until size) {
            for (x in 0 until size) {
                val dx = (x + 0.5f - radius) / radius
                val dy = (y + 0.5f - radius) / radius
                val d = kotlin.math.sqrt(dx * dx + dy * dy)
                val alpha = if (d >= 1f) 0f else (1f - d) * (1f - d) * 0.8f
                bitmap.setPixel(x, y, android.graphics.Color.argb((alpha * 255f).toInt(), 255, 255, 255))
            }
        }
        val material = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4.WHITE)
            setBaseColorTexture(TextureResource.create(bitmap))
            setDepthWrite(false)
            setOpacity(0.9f)
        }
        ModelEntity(MeshResource.createPlane(MARKER_SIZE, MARKER_SIZE, 0f), material)
    }.onFailure { Log.e(TAG, "placement marker unavailable", it) }.getOrNull()

    /**
     * Shows where the mark will land, but only once the user has committed with a pinch or trigger:
     * it grows toward the long-press threshold (release = text, keep holding = voice) and stays on
     * the spot while recording. In idle it is hidden: PICO keeps gaze hover private and a cursor
     * chasing the eyes is distracting, so the app never draws one.
     */
    private fun updatePlacementMarker() {
        val entity = placementMarker ?: return
        val target = when {
            pressActive -> pendingHit
            ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING -> voiceHit
            else -> null
        }
        val transform = entity.components[TransformComponent::class.java]
        if (target == null || transform == null) {
            entity.enabled = false
            return
        }
        transform.setPosition(target.point + target.normal * MARKER_OFFSET)
        transform.setQuaternion(target.rotation)
        val scale = if (pressActive) {
            val progress = ((SystemClock.uptimeMillis() - pressStart) / LONG_PRESS_MILLIS.toFloat())
                .coerceIn(0f, 1f)
            0.55f + 0.45f * progress
        } else {
            1f + 0.08f * kotlin.math.sin(SystemClock.uptimeMillis() / 1000f * 6f)
        }
        transform.setScaleVector(Vector3(scale, scale, scale))
        entity.enabled = true
    }

    private fun putHud(slot: HudSlot, pose: Pair<Vector3, Quat>, x: Float, y: Float, z: Float) {
        val entity = hud[slot] ?: return
        val transform = entity.components[TransformComponent::class.java] ?: return
        transform.setPosition(pose.first + pose.second.rotateVector(Vector3(x, y, z)))
        transform.setQuaternion(pose.second)
    }

    private fun updateMarkEntities(marks: List<Mark>, cameraPosition: Vector3) {
        val now = System.currentTimeMillis()
        val nowUptime = SystemClock.uptimeMillis()
        if (marks !== lastPrunedMarks) {
            lastPrunedMarks = marks
            val activeIds = marks.asSequence().filterNot { it.done }.mapTo(mutableSetOf()) { it.id }
            distantMarks.keys.retainAll(activeIds)
            manualExpandedMarks.keys.retainAll(activeIds)
            autoCollapsedByDistance.retainAll(activeIds)
            gazeBloomedMarks.keys.retainAll(activeIds)
            latestSurfacePoses.keys.retainAll(activeIds)
            markPositionedFrames.keys.retainAll(activeIds)
            lastMarkPositions.keys.retainAll(activeIds)
            lastJumpLogAt.keys.retainAll(activeIds)
            markGeoLogged.retainAll(activeIds)
            newlyCreatedMarks.retainAll { it in activeIds || it in pendingCreateMarkIds }
        }

        // First pass: resolve surface poses, distance auto-collapse, and collect gaze-bloom candidates.
        val anchorPositions = LinkedHashMap<String, Vector3>(marks.size)
        val bloomCandidates = HashSet<String>()
        for (mark in marks) {
            val id = mark.id
            if (mark.done) {
                markEntities[id]?.enabled = false
                markPositionedFrames.remove(id)
                latestSurfacePoses.remove(id)
                continue
            }
            val surfacePose = resolvePose(mark)
            latestSurfacePoses[id] = surfacePose
            val (surfacePos, surfaceRot) = surfacePose
            val (anchorBasePos, _) = resolveAnchorBasePose(surfacePos, surfaceRot)
            anchorPositions[id] = anchorBasePos

            val distance = distanceBetween(cameraPosition, surfacePos)
            if (!shouldCollapseMark(distance)) newlyCreatedMarks.remove(id)
            val distant = shouldAutoCollapseMark(distance, id in newlyCreatedMarks)
            val wasDistant = distantMarks[id] == true
            if (wasDistant != distant) {
                distantMarks[id] = distant
                if (distant) {
                    if (manualExpandedMarks[id] != false) {
                        autoCollapsedByDistance.add(id)
                        manualExpandedMarks[id] = false
                    }
                } else if (id in autoCollapsedByDistance) {
                    autoCollapsedByDistance.remove(id)
                    manualExpandedMarks[id] = true
                }
            }

            // Collapsed marks (and marks currently bloomed by gaze) participate in calm Gaze-Bloom.
            val isManuallyExpanded = (manualExpandedMarks[id] ?: !distant) || MarkFocus.highlightedMarkId == id
            if (!isManuallyExpanded || gazeBloomedMarks[id] == true) {
                bloomCandidates.add(id)
            }
        }

        // Silent Gaze-Bloom: resting gaze on a collapsed 3D anchor blooms it without pinching or sound.
        if (AppGraph.settings.gazeBloomEnabled && ui.mode == StageMode.IDLE && bloomCandidates.isNotEmpty()) {
            val eyePose = currentEyePose()
            val gazeDir = eyePose?.second?.rotateVector(Vector3.BACK)
            val bloomedNow = gazeBloomTracker.update(
                gazeOrigin = eyePose?.first,
                gazeDirection = gazeDir,
                markPositions = anchorPositions,
                candidateIds = bloomCandidates,
                nowMillis = nowUptime,
            )
            gazeBloomedMarks.keys.retainAll(bloomedNow)
            for (id in bloomedNow) {
                if (gazeBloomedMarks[id] != true) gazeBloomedMarks[id] = true
            }
        } else if (gazeBloomedMarks.isNotEmpty()) {
            gazeBloomTracker.reset()
            gazeBloomedMarks.clear()
        }

        // Second pass: place AttachmentPanels (applying tabletop 32-deg tilt or collapsed halo offset)
        // and sync the 3D Dewdrop Anchors + Locate Ripple in lockstep.
        val effectiveExpandedMap = LinkedHashMap<String, Boolean>(marks.size)
        for (mark in marks) {
            if (mark.done) continue
            val id = mark.id
            val entity = markEntities[id] ?: continue
            val (surfacePos, surfaceRot) = latestSurfacePoses[id] ?: continue
            val expanded = isMarkExpanded(id)
            effectiveExpandedMap[id] = expanded

            val (displayPos, displayRot) = resolvePanelDisplayPose(surfacePos, surfaceRot, expanded)
            val prevPos = lastMarkPositions.put(id, surfacePos)
            if (prevPos != null) {
                val jump = distanceBetween(prevPos, surfacePos)
                if (jump > 0.008f && nowUptime - (lastJumpLogAt[id] ?: 0L) > 500L) {
                    lastJumpLogAt[id] = nowUptime
                    AppGraph.diagnostics.record(
                        "MarkJump",
                        "id=${id.take(8)} d=${"%.4f".format(jump)} anchor=${mark.worldAnchorUuid?.take(8) ?: "none"} surf=${mark.surfaceUuid?.take(8) ?: "air"}",
                    )
                }
            }
            val transform = entity.components[TransformComponent::class.java] ?: continue
            transform.setPosition(displayPos)
            transform.setQuaternion(displayRot)
            if (markGeoLogged.add(id)) logMarkGeometry(mark, surfacePos, surfaceRot, cameraPosition)
            val age = (now - mark.createdAt).coerceAtLeast(0L)
            val pop = if (age < POP_MILLIS) 0.72f + 0.28f * (age / POP_MILLIS.toFloat()) else 1f
            transform.setScaleVector(Vector3(pop, pop, pop))
            entity.enabled = true
            markPositionedFrames[id] = (markPositionedFrames[id] ?: 0) + 1
        }

        anchorPool.updateFrame(
            marks = marks,
            resolvedSurfacePoses = latestSurfacePoses,
            expandedById = effectiveExpandedMap,
            nowMillis = now,
            uptimeMillis = nowUptime,
        )
    }

    private fun processPendingLocate(marks: List<Mark>, nowUptime: Long) {
        val pendingId = MarkFocus.pendingMarkId ?: return
        val mark = marks.firstOrNull { it.id == pendingId }
        if (mark == null || mark.done) {
            MarkFocus.clear(pendingId)
            return
        }
        val wasCold = MarkFocus.pendingColdEntry
        val positionedFrames = markPositionedFrames[pendingId] ?: 0
        if (!isLocateCueReady(
                coldEntry = wasCold,
                stageStarted = stageStarted,
                stageResumed = stageResumed,
                hasValidHmdPose = true,
                positionedFrames = positionedFrames,
                resumedAtMillis = stageResumedAtMillis,
                nowMillis = nowUptime,
            )
        ) {
            return
        }
        if (MarkFocus.activatePending(pendingId)) {
            manualExpandedMarks[pendingId] = true
            autoCollapsedByDistance.remove(pendingId)
            AppGraph.diagnostics.record(
                "Locate",
                "fire id=${pendingId.take(8)} cold=$wasCold frames=$positionedFrames",
            )
            latestSurfacePoses[pendingId]?.let { (surfacePos, surfaceRot) ->
                anchorPool.triggerLocateRipple(surfacePos, surfaceRot, nowUptime)
            }
            playMarkLocateSound(pendingId)
        }
    }

    /** One-shot geometry dump: proves whether a trace sits on its plane and how the panel faces. */
    private fun logMarkGeometry(mark: Mark, position: Vector3, rotation: Quat, camera: Vector3) {
        val surface = mark.surfaceUuid?.let { tracker.surface(it) }
        if (surface == null) {
            Log.i(TAG, "mark ${mark.id.take(8)} air pos=(${fmt(position)})")
            return
        }
        val normal = tracker.normalFor(surface, camera) ?: surface.normal
        val signed = Vector3.dot(position - surface.center, normal)
        val panelZ = rotation.rotateVector(Vector3.FORWARD)
        val panelY = rotation.rotateVector(Vector3.UP)
        Log.i(
            TAG,
            "mark ${mark.id.take(8)} orient=${surface.orientation} signed=" + "%.4f".format(signed) +
                    " panelZ.n=" + "%.3f".format(Vector3.dot(panelZ, normal)) +
                    " panelY.up=" + "%.3f".format(Vector3.dot(panelY, Vector3.UP)) +
                    " n=(${fmt(normal)}) pos=(${fmt(position)}) center=(${fmt(surface.center)})",
        )
    }

    private fun resolvePose(mark: Mark): Pair<Vector3, Quat> = resolveMarkPose(
        mark = mark,
        surface = mark.surfaceUuid?.let(tracker::surface),
        anchorPose = mark.worldAnchorUuid?.let(worldAnchors::pose),
    )

    private fun currentHeadPose(): Pair<Vector3, Quat>? {
        val root = worldRoot ?: return null
        val data = runCatching { hmd.latestData }.getOrNull() ?: return null
        val pose = data.hmdPose
        val position = root.convertPositionFrom(pose.position, null)
        val rotation = root.convertRotationFrom(pose.rotation, null)
        if (!headPoseLogged) {
            headPoseLogged = true
            Log.i(TAG, "hmd pose=(${fmt(position)})")
        }
        return position to rotation
    }

    private fun currentEyePose(): Pair<Vector3, Quat>? {
        val root = worldRoot ?: return null
        if (!context.hasEyeTrackingPermission()) return null
        val data = runCatching { eye.latestData }.getOrNull() ?: return null
        val pose = data.eyePose
        val position = root.convertPositionFrom(pose.position, null)
        val rotation = root.convertRotationFrom(pose.rotation, null)
        if (!eyePoseLogged) {
            eyePoseLogged = true
            Log.i(TAG, "eye pose=(${fmt(position)}) support=${eye.supportState}")
        }
        return position to rotation
    }

    private fun publishMark(id: String, entity: Entity) {
        content?.setAccessibilityActions(entity, "mark.$id") { }
    }

    private fun publishHud(slot: HudSlot, entity: Entity) {
        val semanticId = when (slot) {
            HudSlot.DRAFT -> "hud.draft"
            HudSlot.VOICE -> "hud.voice"
            HudSlot.TOAST -> "hud.toast"
        }
        content?.setAccessibilityActions(entity, semanticId) { }
    }

    private fun publishSurface(uuid: String, entity: Entity) {
        content?.setAccessibilityActions(entity, "surface.$uuid") {
            onClick(label = context.getString(R.string.a11y_surface_create_action)) {
                onPressDown(entity, InteractionKind.GazePinch)
                val handled = hasActivePress
                if (handled) onPressUp()
                handled
            }
        }
    }

    private fun currentControllerPoses(): List<Pair<Vector3, Quat>> {
        val root = worldRoot ?: return emptyList()
        val data = runCatching { controller.latestData }.getOrNull() ?: return emptyList()
        return listOfNotNull(data.right, data.left).map { pose ->
            root.convertPositionFrom(pose.position, null) to
                    root.convertRotationFrom(pose.rotation, null)
        }
    }

    private fun fmt(v: Vector3): String =
        String.format(java.util.Locale.US, "%.2f,%.2f,%.2f", v.x, v.y, v.z)

    private companion object {
        const val TAG = "QingNing.Stage"
        const val LONG_PRESS_MILLIS = 420L
        const val GAZE_MAX_DISTANCE = 6.0f
        const val DRAFT_OFFSET = 0.02f
        const val POP_MILLIS = 320L
        const val MARKER_SIZE = 0.07f
        const val MARKER_OFFSET = 0.012f
        const val PROXY_THICKNESS = 0.02f
        /**
         * The wall collider is invisible, so it can sit well behind the measured plane. Its front
         * face is 15 mm behind the plane and a mark panel 10 mm in front: 25 mm of clearance for
         * plane-fit noise before gaze could hit the wall instead of the mark.
         */
        const val PROXY_GAP = 0.015f
        const val PROXY_EPSILON = 1e-4f
        const val PROXY_REBUILD_MILLIS = 700L
        const val PRESS_GESTURE_COOLDOWN_MILLIS = 450L
        const val MANUAL_COLLAPSE_GAZE_COOLDOWN_MILLIS = 2500L
    }
}
