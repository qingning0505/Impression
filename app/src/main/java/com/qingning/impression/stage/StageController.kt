package com.qingning.impression.stage

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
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
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.PlanePose
import com.qingning.impression.data.Pose3
import com.qingning.impression.platform.hasAudioPermission
import com.qingning.impression.platform.hasEyeTrackingPermission
import com.qingning.impression.platform.hasHandTrackingPermission
import com.qingning.impression.platform.hasSpatialDataPermission
import com.qingning.impression.speech.AsrState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class StageMode { IDLE, TEXT_INPUT, LISTENING, THINKING }

internal enum class HudSlot { DRAFT, VOICE, TOAST }

/**
 * Tracks the real observed lifecycle of the Notebook window alongside explicit open/close
 * commands from Full Space, so closing the window via the system X button stays in sync with
 * controller B and the spatial launcher pill.
 */
internal object MainPanelState {
    var visible by mutableStateOf(false)
        private set

    var commandSeq by mutableStateOf(0)
        private set

    var commandOpen by mutableStateOf(false)
        private set

    private var lastToggleAt = 0L

    val isVisible: Boolean get() = visible

    /** Called by NotebookPage lifecycle/DisposableEffect to report real window presence. */
    fun reportWindowOpen(open: Boolean) {
        if (visible != open) {
            visible = open
            AppGraph.diagnostics.record("Window", "observed open=$open")
        }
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

    private const val TOGGLE_DEBOUNCE_MILLIS = 350L
}

/** True while the memory Stage is visible in Full Space; [backgrounded] tracks system Home exit. */
internal object StagePresence {
    var active by mutableStateOf(false)
    var backgrounded by mutableStateOf(false)
}

/** The notebook and the Stage share one requested expansion & highlight without moving the mark entity. */
internal object MarkFocus {
    var expandedMarkId by mutableStateOf<String?>(null)
        private set

    var highlightedMarkId by mutableStateOf<String?>(null)
        private set

    var highlightSeq by mutableStateOf(0)
        private set

    fun request(id: String) {
        expandedMarkId = id
    }

    fun highlight(id: String) {
        expandedMarkId = id
        highlightedMarkId = id
        highlightSeq += 1
    }

    fun clearHighlight(id: String) {
        if (highlightedMarkId == id) highlightedMarkId = null
    }

    fun clear(id: String) {
        if (expandedMarkId == id) expandedMarkId = null
        if (highlightedMarkId == id) highlightedMarkId = null
    }
}

internal class StageUiState {
    var mode by mutableStateOf(StageMode.IDLE)
    var pressed by mutableStateOf(false)
    var draft by mutableStateOf("")
    var partial by mutableStateOf("")
    var toast by mutableStateOf<String?>(null)
    var mainPanelVisible by mutableStateOf(false)
    var needsPermission by mutableStateOf(false)
}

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
    private val lastMarkPositions = mutableMapOf<String, Vector3>()
    private val lastJumpLogAt = mutableMapOf<String, Long>()
    private val distantMarks = mutableStateMapOf<String, Boolean>()
    private val newlyCreatedMarks = mutableSetOf<String>()
    private val markGeoLogged = mutableSetOf<String>()
    private val pendingEntities = mutableListOf<Entity>()
    private val surfaceProxies = LinkedHashMap<String, Entity>()
    private val virtualCanvasProxies = mutableListOf<Entity>()
    private var virtualCanvasCenter: Vector3? = null
    private var locateAudioResource: AudioResource? = null
    private var activeLocateAudio: AudioPlayerController? = null
    private var locateAudioCleanupJob: Job? = null
    private var proxiedSurfaceVersion = -1
    private var proxyBuiltAt = 0L
    private var headPoseLogged = false
    private var eyePoseLogged = false
    private var eyeStarted = false
    private var handStarted = false
    private var noPoseLogged = false
    private var poseLogAt = 0L
    private var lastMainPanelVisible = false
    private var floorProbeDone = false
    private var notInFullSpaceSince = 0L

    // Dirty-check cache for the Draft editor panel so idle frames never mutate its transform
    // (preventing TextSelector / selection popup flicker while typing).
    private var lastDraftEnabled: Boolean? = null
    private var lastDraftPos: Vector3? = null
    private var lastDraftRot: Quat? = null
    private var lastDraftText: String? = null

    /** Landing dot shown only after a pinch begins; never a gaze-following cursor. */
    private var placementMarker: Entity? = null

    private var hit: SurfaceHit? = null
    private var pendingHit: SurfaceHit? = null
    private var voiceHit: SurfaceHit? = null
    private var pressActive = false
    private var longPressFired = false
    private var pressStart = 0L
    private var longPressJob: Job? = null
    private var toastJob: Job? = null

    fun onContentReady(spatialContent: SpatialViewContent) {
        content = spatialContent
        val root = Entity()
        spatialContent.addEntity(root)
        worldRoot = root
        tracker.attachTo(root)
        worldAnchors.attachTo(root)
        placementMarker = buildPlacementMarker()?.also {
            it.enabled = false
            spatialContent.addEntity(it)
        }
        buildVirtualCanvas(spatialContent)
        locateAudioResource = runCatching {
            AudioResource.load(
                name = "mark_locate",
                path = "asset://audio/mark_locate.wav",
                loadType = LoadType.FROM_ASSETS,
            )
        }.onFailure { Log.w(TAG, "locate spatial audio unavailable", it) }.getOrNull()

        pendingEntities.forEach { spatialContent.addEntity(it) }
        pendingEntities.clear()
        markEntities.forEach { (id, entity) -> publishMark(id, entity) }
        hud.forEach { (slot, entity) -> publishHud(slot, entity) }
        surfaceProxies.forEach { (uuid, entity) -> publishSurface(uuid, entity) }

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
            ui.needsPermission = true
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

    /** Measured surfaces and the far virtual-space backdrop belong to the room; panels stay with Compose. */
    fun ownsPointerTarget(entity: Entity?): Boolean =
        surfaceProxies.values.any { it === entity } ||
            virtualCanvasProxies.any { it === entity }

    private fun isVirtualCanvasTarget(entity: Entity?): Boolean =
        virtualCanvasProxies.any { it === entity }

    val hasActivePress: Boolean get() = pressActive

    fun onPermissionGranted() {
        startEyeTracking()
        startHandTracking()
        if (!ui.needsPermission) return
        ui.needsPermission = false
        tracker.start()
        worldAnchors.start()
    }

    fun dispose() {
        placementMarker = null
        pressActive = false
        ui.pressed = false
        longPressJob?.cancel()
        toastJob?.cancel()
        locateAudioCleanupJob?.cancel()
        runCatching { activeLocateAudio?.stop(); activeLocateAudio?.close() }
        activeLocateAudio = null
        runCatching { locateAudioResource?.close() }
        locateAudioResource = null
        virtualCanvasProxies.forEach { content?.removeEntity(it) }
        virtualCanvasProxies.clear()
        virtualCanvasCenter = null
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
        entity.components.set(
            AccessibilityComponent(
                label = when (slot) {
                    HudSlot.DRAFT -> "文字记号编辑器"
                    HudSlot.VOICE -> "语音识别"
                    HudSlot.TOAST -> "记号提示"
                },
                value = "",
            ).apply { isAccessibilityElement = true },
        )
        publishHud(slot, entity)
        attach(entity)
    }

    fun detach(entity: Entity) {
        content?.removeEntity(entity)
        hud.values.removeAll { it === entity }
        pendingEntities.removeAll { it === entity }
    }

    fun attachMark(mark: Mark, entity: Entity) {
        markEntities[mark.id]?.let { content?.removeEntity(it) }
        markEntities[mark.id] = entity
        entity.components.set(
            AccessibilityComponent(label = "记号", value = mark.text).apply {
                isAccessibilityElement = true
            },
        )
        publishMark(mark.id, entity)
        attach(entity)
    }

    fun detachMark(id: String, entity: Entity) {
        if (markEntities[id] === entity) {
            markEntities.remove(id)
            content?.removeEntity(entity)
        }
        if (AppGraph.marks.find(id)?.done != false) newlyCreatedMarks.remove(id)
        pendingEntities.removeAll { it === entity }
    }

    fun isMarkDistant(id: String): Boolean = distantMarks[id] == true

    /** Plays the locate chime in true 3D spatial audio directly from the target mark's Entity. */
    fun playMarkLocateSound(markId: String) {
        val entity = markEntities[markId] ?: return
        val resource = locateAudioResource ?: return
        locateAudioCleanupJob?.cancel()
        runCatching { activeLocateAudio?.stop(); activeLocateAudio?.close() }
        activeLocateAudio = null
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
            val player = entity.prepareAudio(resource)
            player.setLoop(false)
            player.setVolume(1.0f)
            player.play()
            activeLocateAudio = player
            AppGraph.diagnostics.record("Audio", "3D locate chime on mark=${markId.take(8)}")
            locateAudioCleanupJob = scope.launch {
                delay(1200)
                if (activeLocateAudio === player) {
                    runCatching { player.stop(); player.close() }
                    activeLocateAudio = null
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "3D locate audio play failed", err)
            AppGraph.diagnostics.record("Audio", "failed=${err.javaClass.simpleName}")
        }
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
        val rawHit = if (isVirtualCanvasTarget(targetedEntity)) {
            hitInVirtualSpace(kind, pointerPosition)
        } else {
            pointerPosition?.let { hitAtPointer(targetedEntity, it) }
                ?: hitOnTarget(targetedEntity, kind)
        }
        if (rawHit == null) {
            toast(
                if (kind == InteractionKind.GazePinch) gazeUnavailableMessage()
                else "请将射线对准空间或墙面后重试",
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
        ui.pressed = true
        longPressJob = scope.launch {
            delay(LONG_PRESS_MILLIS)
            if (pressActive && !longPressFired) {
                longPressFired = true
                if (AppGraph.settings.longPressVoice) beginVoice(current) else openTextInput(current)
            }
        }
        return true
    }

    /** Places a floating spatial mark at a comfortable 1.55m reading depth inside virtual space. */
    private fun hitInVirtualSpace(kind: InteractionKind, viewPosition: Vector3?): SurfaceHit? {
        val head = currentHeadPose() ?: return null
        val (headPos, headRot) = head
        val worldPoint = viewPosition?.let { vp ->
            val currentContent = content ?: return@let null
            runCatching {
                currentContent.convertPosition(
                    vp,
                    ViewCoordinateSpace.Local,
                    currentContent.localSpatialCoordinateSpace,
                )
            }.getOrNull()
        }
        val rayDir = when {
            worldPoint != null -> (worldPoint - headPos).safeNormalized()
            kind == InteractionKind.GazePinch -> currentEyePose()?.second?.rotateVector(Vector3.BACK)
            kind == InteractionKind.RayBasedPinch -> currentControllerPoses().firstOrNull()?.second?.rotateVector(Vector3.BACK)
            else -> headRot.rotateVector(Vector3.BACK)
        } ?: headRot.rotateVector(Vector3.BACK)
        val point = headPos + rayDir * VIRTUAL_MARK_DISTANCE
        val faceNormal = Vector3(-rayDir.x, 0f, -rayDir.z).safeNormalized()
            ?: (headPos - point).safeNormalized()
            ?: Vector3.FORWARD
        return SurfaceHit(
            surface = null,
            point = point,
            normal = faceNormal,
            rotation = facingQuat(faceNormal, Vector3.UP),
            distance = VIRTUAL_MARK_DISTANCE,
        )
    }

    private fun hitAtPointer(entity: Entity?, viewPosition: Vector3): SurfaceHit? {
        val currentContent = content ?: return null
        val uuid = surfaceProxies.entries.firstOrNull { it.value === entity }?.key ?: return null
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
        ui.pressed = false
        longPressJob?.cancel()
        if (longPressFired) {
            longPressFired = false
            if (AppGraph.settings.longPressVoice) finishVoice()
            return
        }
        val duration = SystemClock.uptimeMillis() - pressStart
        if (duration < LONG_PRESS_MILLIS) {
            openTextInput(pendingHit)
        } else {
            pendingHit = null
        }
    }

    /** Uses the same ray family as the SDK event instead of routing controllers through the eyes. */
    private fun hitOnTarget(
        entity: Entity?,
        kind: InteractionKind,
    ): SurfaceHit? {
        val uuid = entity?.let { target ->
            surfaceProxies.entries.firstOrNull { it.value === target }?.key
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

    private fun gazeUnavailableMessage(): String = when (
        runCatching { eye.supportState }.getOrNull()
    ) {
        DataProvider.SupportState.WITHOUT_PERMISSION -> "请允许眼动追踪权限后再创建记号"
        DataProvider.SupportState.NOT_IN_FULL_SPACE -> "眼手交互只在全空间可用"
        DataProvider.SupportState.DEVICE_NOT_SUPPORTED -> "当前设备不支持眼动追踪"
        else -> "还没有有效的眼动落点，请看向墙面后重试"
    }

    fun openTextInput(target: SurfaceHit?) {
        if (target == null) {
            toast("还没有有效的眼动落点，请重新看向墙面")
            return
        }
        pendingHit = target
        ui.draft = ""
        ui.mode = StageMode.TEXT_INPUT
    }

    fun confirmText() {
        val target = pendingHit ?: return
        val text = ui.draft.trim()
        if (text.isEmpty()) return
        createMark(text, MarkKind.TEXT, target)
        closeInput()
    }

    fun closeInput() {
        ui.mode = StageMode.IDLE
        ui.draft = ""
        pendingHit = null
    }

    private fun beginVoice(target: SurfaceHit) {
        if (!context.hasAudioPermission()) {
            toast("未开启麦克风权限，已切换为文字输入")
            openTextInput(target)
            return
        }
        pendingHit = target
        voiceHit = target
        if (!AppGraph.asr.start()) {
            toast(AppGraph.asr.lastError ?: "语音暂时不可用")
            pendingHit = null
            voiceHit = null
            return
        }
        ui.partial = ""
        ui.mode = StageMode.LISTENING
        scope.launch {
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
        ui.mode = StageMode.THINKING
        scope.launch {
            val text = AppGraph.asr.stopAndAwait()
            val error = AppGraph.asr.lastError
            val target = voiceHit ?: pendingHit
            if (target != null && text.isNotEmpty() && error == null) {
                createMark(text, MarkKind.VOICE, target)
            } else {
                toast(error ?: "没有听清，已取消")
            }
            pendingHit = null
            voiceHit = null
            ui.mode = StageMode.IDLE
        }
    }

    private fun createMark(text: String, kind: MarkKind, target: SurfaceHit) {
        val surface = target.surface
        val mark =
            if (surface == null) {
                Mark.create(
                    text = text,
                    kind = kind,
                    surfaceUuid = null,
                    localPose = null,
                    worldPose = Pose3(target.point, target.rotation),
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
                )
            }
        newlyCreatedMarks.add(mark.id)
        AppGraph.marks.add(mark)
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
                val latest = AppGraph.marks.find(mark.id)
                if (latest != null && !latest.done) {
                    AppGraph.marks.update(latest.copy(worldAnchorUuid = anchorUuid))
                } else {
                    worldAnchors.remove(anchorUuid)
                }
            }
        }
        Log.i(
            TAG,
            "mark placed surface=${surface?.uuid?.take(8) ?: "air"} at=(${fmt(target.point)}) localZ=$SURFACE_OFFSET",
        )
    }

    fun releaseMarkAnchor(mark: Mark) {
        mark.worldAnchorUuid?.let { worldAnchors.remove(it) }
    }

    private fun toast(message: String) {
        ui.toast = message
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(1800)
            if (ui.toast == message) ui.toast = null
        }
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
        ui.mainPanelVisible = MainPanelState.visible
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

        syncVirtualCanvas(cameraPosition)
        syncSurfaceProxies(cameraPosition)

        if (!pressActive && ui.mode == StageMode.IDLE) {
            hit = currentEyePose()?.let { (eyePosition, eyeRotation) ->
                tracker.findHit(
                    origin = eyePosition,
                    direction = eyeRotation.rotateVector(Vector3.BACK),
                    cameraPosition = eyePosition,
                    maxDistance = GAZE_MAX_DISTANCE,
                )
            }
        }

        if (ui.mainPanelVisible != lastMainPanelVisible) {
            lastMainPanelVisible = ui.mainPanelVisible
            Log.i(TAG, "main panel visible=${ui.mainPanelVisible}")
        }
        checkHandFistOpenGesture()
        positionHud(cameraPosition, cameraRotation)
        updatePlacementMarker()
        updateMarkEntities(marks, cameraPosition)

        if (!floorProbeDone && tracker.surfaceCount > 0) {
            floorProbeDone = true
            val down = tracker.findHit(cameraPosition, Vector3.DOWN, cameraPosition, GAZE_MAX_DISTANCE)
            Log.i(TAG, "floor probe hit=${down?.let { fmt(it.point) } ?: "none"} d=${down?.distance}")
        }

        val now = SystemClock.uptimeMillis()
        if (now - poseLogAt >= 5000L) {
            poseLogAt = now
            val where = hit?.let { "surface=${it.surface?.uuid?.take(8)} d=${"%.2f".format(it.distance)}" }
                ?: "no hit"
            Log.i(TAG, "head=(${fmt(cameraPosition)}) $where planes=${tracker.surfaceCount}")
        }
    }

    /**
     * Far hollow 6-wall collider shell (5 m away, strictly behind all real room surfaces and mark
     * panels) so users in a virtual environment or unscanned open space can still create floating
     * marks naturally without interfering with real-wall snapping.
     */
    private fun buildVirtualCanvas(spatialContent: SpatialViewContent) {
        val faces = listOf(
            Vector3(0f, 0f, -VIRTUAL_CANVAS_RADIUS) to Vector3(VIRTUAL_CANVAS_SPAN, VIRTUAL_CANVAS_SPAN, 0.04f),
            Vector3(0f, 0f, VIRTUAL_CANVAS_RADIUS) to Vector3(VIRTUAL_CANVAS_SPAN, VIRTUAL_CANVAS_SPAN, 0.04f),
            Vector3(-VIRTUAL_CANVAS_RADIUS, 0f, 0f) to Vector3(0.04f, VIRTUAL_CANVAS_SPAN, VIRTUAL_CANVAS_SPAN),
            Vector3(VIRTUAL_CANVAS_RADIUS, 0f, 0f) to Vector3(0.04f, VIRTUAL_CANVAS_SPAN, VIRTUAL_CANVAS_SPAN),
            Vector3(0f, VIRTUAL_CANVAS_RADIUS, 0f) to Vector3(VIRTUAL_CANVAS_SPAN, 0.04f, VIRTUAL_CANVAS_SPAN),
            Vector3(0f, -VIRTUAL_CANVAS_RADIUS, 0f) to Vector3(VIRTUAL_CANVAS_SPAN, 0.04f, VIRTUAL_CANVAS_SPAN),
        )
        faces.forEach { (offset, boxSize) ->
            val wall = Entity().apply {
                components.set(InteractableComponent())
                components[TransformComponent::class.java]?.setPosition(offset)
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(ShapeResource.createBox(boxSize)),
                        physicsMaterial = PhysicsMaterialResource(),
                    ),
                )
            }
            spatialContent.addEntity(wall)
            virtualCanvasProxies.add(wall)
        }
    }

    private fun syncVirtualCanvas(cameraPosition: Vector3) {
        if (virtualCanvasProxies.size != 6) return
        val prev = virtualCanvasCenter
        if (prev != null && distanceBetween(prev, cameraPosition) < 2.0f) return
        virtualCanvasCenter = cameraPosition
        val offsets = listOf(
            Vector3(0f, 0f, -VIRTUAL_CANVAS_RADIUS),
            Vector3(0f, 0f, VIRTUAL_CANVAS_RADIUS),
            Vector3(-VIRTUAL_CANVAS_RADIUS, 0f, 0f),
            Vector3(VIRTUAL_CANVAS_RADIUS, 0f, 0f),
            Vector3(0f, VIRTUAL_CANVAS_RADIUS, 0f),
            Vector3(0f, -VIRTUAL_CANVAS_RADIUS, 0f),
        )
        virtualCanvasProxies.forEachIndexed { idx, entity ->
            entity.components[TransformComponent::class.java]?.setPosition(cameraPosition + offsets[idx])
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
        surfaceProxies.entries.removeAll { (uuid, proxy) ->
            (uuid !in activeIds).also { stale ->
                if (stale) currentContent.removeEntity(proxy)
            }
        }
        for (surface in surfaces) {
            val normal = tracker.normalFor(surface, cameraPosition) ?: continue
            val existing = surfaceProxies[surface.uuid]
            if (existing != null) {
                updateSurfaceProxy(existing, surface, normal)
                continue
            }
            val proxy = Entity().apply { components.set(InteractableComponent()) }
            updateSurfaceProxy(proxy, surface, normal)
            currentContent.addEntity(proxy)
            surfaceProxies[surface.uuid] = proxy
            proxy.components.set(
                AccessibilityComponent(
                    label = "可创建记号的表面",
                    value = "轻点创建文字，长按使用语音",
                ).apply { isAccessibilityElement = true },
            )
            publishSurface(surface.uuid, proxy)
        }
        Log.i(TAG, "surface proxies=${surfaceProxies.size} planes=${tracker.surfaceCount}")
    }

    /** Keep entity identity stable across plane updates so a down/up pair is not split by a rebuild. */
    private fun updateSurfaceProxy(entity: Entity, surface: PlaneSurface, normal: Vector3) {
        entity.components[TransformComponent::class.java]?.let { transform ->
            transform.setPosition(surface.center - normal * (PROXY_THICKNESS * 0.5f + PROXY_GAP))
            transform.setQuaternion(facingQuat(normal, surface.axisV))
        }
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
        putHud(HudSlot.VOICE, pose, 0f, -0.1f, -0.62f)
        putHud(HudSlot.TOAST, pose, 0f, 0.17f, -0.6f)

        hud[HudSlot.VOICE]?.enabled = ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING
        hud[HudSlot.TOAST]?.enabled = ui.toast != null
        hud[HudSlot.VOICE]?.components?.get(AccessibilityComponent::class.java)?.value =
            ui.partial.ifEmpty { if (ui.mode == StageMode.THINKING) "正在整理" else "正在听" }
        hud[HudSlot.TOAST]?.components?.get(AccessibilityComponent::class.java)?.value =
            ui.toast.orEmpty()
        positionDraft()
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
        val activeIds = marks.mapTo(mutableSetOf()) { it.id }
        distantMarks.keys.retainAll(activeIds)
        markEntities.forEach { (id, entity) ->
            val mark = marks.firstOrNull { it.id == id } ?: return@forEach
            if (mark.done) {
                entity.enabled = false
                return@forEach
            }
            val (position, rotation) = resolvePose(mark)
            val prevPos = lastMarkPositions.put(id, position)
            if (prevPos != null) {
                val jump = distanceBetween(prevPos, position)
                val nowUptime = SystemClock.uptimeMillis()
                if (jump > 0.008f && nowUptime - (lastJumpLogAt[id] ?: 0L) > 500L) {
                    lastJumpLogAt[id] = nowUptime
                    AppGraph.diagnostics.record(
                        "MarkJump",
                        "id=${id.take(8)} d=${"%.4f".format(jump)} anchor=${mark.worldAnchorUuid?.take(8) ?: "none"} surf=${mark.surfaceUuid?.take(8) ?: "air"}",
                    )
                }
            }
            val transform = entity.components[TransformComponent::class.java] ?: return@forEach
            transform.setPosition(position)
            transform.setQuaternion(rotation)
            if (markGeoLogged.add(id)) logMarkGeometry(mark, position, rotation, cameraPosition)
            val age = (now - mark.createdAt).coerceAtLeast(0L)
            val pop = if (age < POP_MILLIS) 0.72f + 0.28f * (age / POP_MILLIS.toFloat()) else 1f
            val distance = distanceBetween(cameraPosition, position)
            if (!shouldCollapseMark(distance)) newlyCreatedMarks.remove(id)
            val distant = shouldAutoCollapseMark(distance, id in newlyCreatedMarks)
            if (distantMarks[id] != distant) distantMarks[id] = distant
            transform.setScaleVector(Vector3(pop, pop, pop))
            entity.enabled = true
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

    private fun resolvePose(mark: Mark): Pair<Vector3, Quat> {
        val surface = mark.surfaceUuid?.let { tracker.surface(it) }
        // Priority 1: True 6-DoF WorldAnchor keeps the mark fixed in physical space across recenter.
        val anchorPose = mark.worldAnchorUuid?.let { worldAnchors.pose(it) }
        if (anchorPose != null) {
            val nearSurface = surface != null &&
                kotlin.math.abs(Vector3.dot(anchorPose.position - surface.anchorPosition, surface.normal)) < 0.12f
            val rotation = if (nearSurface) {
                alignToSurface(anchorPose.rotation, surface.normal)
            } else {
                alignToSurface(anchorPose.rotation, anchorPose.rotation.rotateVector(Vector3.FORWARD))
            }
            val contact = if (nearSurface &&
                kotlin.math.abs(Vector3.dot(anchorPose.position - surface.anchorPosition, surface.normal)) < 0.04f
            ) {
                projectOntoPlane(anchorPose.position, surface.anchorPosition, surface.normal)
            } else {
                anchorPose.position
            }
            return (contact + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))) to rotation
        }
        val local = mark.localPose
        if (surface != null && local != null) {
            val savedRotation = surface.anchorRotation * local.rotation
            val legacyOffset = mark.planePose?.offset ?: 0f
            val savedPosition =
                surface.anchorPosition + surface.anchorRotation.rotateVector(local.position)
            val savedContact = savedPosition - savedRotation.rotateVector(Vector3(0f, 0f, legacyOffset))
            // Project onto the deadbanded stabilized plane reference (surface.anchorPosition)
            // rather than raw noisy mesh center so wall depth jitter does not oscillate the mark.
            val contact = projectOntoPlane(savedContact, surface.anchorPosition, surface.normal)
            val rotation = alignToSurface(savedRotation, surface.normal)
            val position = contact + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))
            return position to rotation
        }
        val plane = mark.planePose
        if (surface != null && plane != null) {
            // Legacy recovery uses the rotation saved at creation, never the current camera pose.
            val rotation = alignToSurface(mark.worldPose.rotation, surface.normal)
            val contact = tracker.positionOn(surface, plane.u, plane.v)
            return (contact + rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))) to rotation
        }
        if (mark.surfaceUuid != null) {
            val legacyOffset = mark.planePose?.offset ?: 0f
            val rotation = alignToSurface(mark.worldPose.rotation, mark.worldPose.rotation.rotateVector(Vector3.FORWARD))
            val position = mark.worldPose.position -
                mark.worldPose.rotation.rotateVector(Vector3(0f, 0f, legacyOffset)) +
                rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))
            return position to rotation
        }
        return mark.worldPose.position to mark.worldPose.rotation
    }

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
            onClick(label = "创建文字记号") {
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
        const val PROXY_REBUILD_MILLIS = 700L
        const val VIRTUAL_CANVAS_RADIUS = 5.0f
        const val VIRTUAL_CANVAS_SPAN = 10.2f
        const val VIRTUAL_MARK_DISTANCE = 1.55f
    }
}
