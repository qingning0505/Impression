package com.qingning.impression.stage

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.controller.ControllerActionData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.qingning.impression.AppGraph
import com.qingning.impression.data.Mark
import com.qingning.impression.data.MarkKind
import com.qingning.impression.data.PlanePose
import com.qingning.impression.data.Pose3
import com.qingning.impression.platform.hasSpatialDataPermission
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class StageMode { IDLE, TEXT_INPUT, LISTENING, THINKING }

internal enum class HudSlot { DRAFT, VOICE, TOAST }

/** The one panel that follows the user in both the shared window and the full-space Stage. */
internal object MainPanelState {
    private var lastToggleAt = 0L

    var visible by mutableStateOf(false)
        private set

    val isVisible: Boolean get() = visible

    fun applyVisible(value: Boolean) {
        visible = value
    }

    /** Both the Android key event and the controller listener may report B; collapse duplicates. */
    fun toggle() {
        val now = SystemClock.uptimeMillis()
        if (now - lastToggleAt < 250L) return
        lastToggleAt = now
        visible = !visible
    }
}

/** True while the memory Stage is on screen, so the shared window can label its own action. */
internal object StagePresence {
    var active by mutableStateOf(false)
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
 * Owns the 3D half of the Stage: camera-relative panels, the gaze reticle and every trace entity.
 * The composable only creates panels; all spatial maths happens here.
 */
internal class StageController(
    private val context: Context,
    private val scope: CoroutineScope,
    val ui: StageUiState,
) {
    private var content: SpatialViewContent? = null
    private var worldRoot: Entity? = null
    private var reticle: Entity? = null
    private var reticleMaterial: UnlitMaterial? = null
    private var cursor: Entity? = null
    private var cursorMaterial: UnlitMaterial? = null
    private val tracker = SurfaceTracker(scope)
    private val hmd = HMDTrackingProvider()
    private val controller = ControllerTrackingProvider()
    private var bPressed = false
    private var triggerPressed = false
    private val controllerActions =
        ControllerTrackingProvider.ControllerActionListener { data: ControllerActionData ->
            val trigger = data.right.triggerPressed || data.left.triggerPressed
            if (trigger != triggerPressed) {
                triggerPressed = trigger
                scope.launch { if (trigger) onPressDown(null) else onPressUp() }
            }
            val pressed = data.right.bButtonPressed || data.left.yButtonPressed
            if (pressed != bPressed) {
                bPressed = pressed
                if (pressed) scope.launch { MainPanelState.toggle() }
            }
        }
    private val hud = mutableMapOf<HudSlot, Entity>()
    private val markEntities = mutableMapOf<String, Entity>()
    private val markGeoLogged = mutableSetOf<String>()
    private val pendingEntities = mutableListOf<Entity>()
    private val surfaceProxies = LinkedHashMap<String, Entity>()
    private var proxiedSurfaceVersion = -1
    private var proxyBuiltAt = 0L
    private var headPoseLogged = false
    private var noPoseLogged = false
    private var poseLogAt = 0L
    private var lastMainPanelVisible = false
    private var floorProbeDone = false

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

        reticle = buildReticle()?.also {
            it.enabled = false
            spatialContent.addEntity(it)
        }
        cursor = buildCursor()?.also {
            it.enabled = false
            spatialContent.addEntity(it)
        }

        pendingEntities.forEach { spatialContent.addEntity(it) }
        pendingEntities.clear()

        runCatching {
            val result = hmd.start()
            Log.i(TAG, "hmd start result=$result support=${hmd.supportState}")
        }.onFailure { Log.e(TAG, "hmd start failed", it) }

        runCatching {
            controller.start()
            controller.addControllerActionListener(controllerActions)
        }.onFailure { Log.e(TAG, "controller start failed", it) }

        if (context.hasSpatialDataPermission()) {
            tracker.start()
        } else {
            ui.needsPermission = true
        }
    }

    /**
     * Room gestures arrive either on a surface proxy (gaze, hand or controller ray hitting a
     * measured plane) or with no entity target at all (ray pointing into empty space). Panel hits
     * are handled by the panels themselves.
     */
    fun ownsPointerTarget(entity: Entity?): Boolean =
        entity == null || surfaceProxies.values.any { it === entity }

    fun onPermissionGranted() {
        if (!ui.needsPermission) return
        ui.needsPermission = false
        tracker.start()
    }

    fun dispose() {
        tracker.stop()
        runCatching {
            controller.removeControllerActionListener(controllerActions)
            controller.stop()
        }
        runCatching { hmd.stop() }
        AppGraph.asr.cancel()
    }

    fun attachHud(slot: HudSlot, entity: Entity) {
        hud[slot] = entity
        attach(entity)
    }

    fun detach(entity: Entity) {
        content?.removeEntity(entity)
        hud.values.removeAll { it === entity }
        pendingEntities.removeAll { it === entity }
    }

    fun attachMark(id: String, entity: Entity) {
        markEntities[id]?.let { content?.removeEntity(it) }
        markEntities[id] = entity
        decorateMark(entity)
        attach(entity)
    }

    /** Official hover feedback: interactive + collider + HoverEffectComponent. */
    private fun decorateMark(entity: Entity) {
        if (entity.components[InteractableComponent::class.java] == null) {
            entity.components.set(InteractableComponent())
        }
        if (entity.components[CollisionComponent::class.java] == null) {
            entity.components.set(
                CollisionComponent(
                    collisionShape = listOf(ShapeResource.createBox(Vector3(0.26f, 0.14f, 0.012f))),
                    physicsMaterial = PhysicsMaterialResource(),
                ),
            )
        }
        entity.components.set(HoverEffectComponent())
    }

    fun detachMark(id: String, entity: Entity) {
        if (markEntities[id] === entity) {
            markEntities.remove(id)
            content?.removeEntity(entity)
        }
        pendingEntities.removeAll { it === entity }
    }

    private fun attach(entity: Entity) {
        val current = content
        if (current == null) {
            pendingEntities.add(entity)
        } else {
            current.addEntity(entity)
        }
    }

    private fun buildReticle(): Entity? = runCatching {
        val material = UnlitMaterial.create().apply {
            setBaseColor(Color4.fromLinearHex("#FFD08A"))
            setDepthWrite(false)
            setOpacity(0.92f)
        }
        reticleMaterial = material
        ModelEntity(MeshResource.createTorus(0.034f, 0.026f), material)
    }.getOrNull()

    /**
     * Soft radial cursor: opaque amber in the middle, fully transparent at the rim. A plain
     * rounded quad reads as a solid block that follows the gaze, which is uncomfortable.
     */
    private fun buildCursor(): Entity? = runCatching {
        val size = 128
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val radius = size / 2f
        for (y in 0 until size) {
            for (x in 0 until size) {
                val dx = (x + 0.5f - radius) / radius
                val dy = (y + 0.5f - radius) / radius
                val d = sqrt(dx * dx + dy * dy)
                val alpha = if (d >= 1f) 0f else (1f - d) * (1f - d) * 0.55f
                bitmap.setPixel(
                    x,
                    y,
                    android.graphics.Color.argb((alpha * 255f).toInt(), 255, 196, 128),
                )
            }
        }
        val material = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4.WHITE)
            setBaseColorTexture(TextureResource.create(bitmap))
            setDepthWrite(false)
            setOpacity(0.85f)
        }
        cursorMaterial = material
        ModelEntity(MeshResource.createPlane(0.11f, 0.11f, 0f), material)
    }.getOrNull()

    // ---------------------------------------------------------------- gestures

    fun onPressDown(targetedEntity: Entity? = null) {
        if (ui.mode != StageMode.IDLE) return
        if (pressActive) return
        val current = hit ?: hitOnTarget(targetedEntity) ?: airHit()
        if (current == null) {
            toast("还没有拿到头部位姿，请重新进入空间层")
            return
        }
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
            openTextInput(pendingHit ?: hit ?: airHit())
        } else {
            pendingHit = null
        }
    }

    /**
     * When eye gaze and the head ray diverge, the system may report a surface the head ray just
     * missed. Fall back to that surface so a deliberate press is never answered with "no plane".
     */
    private fun hitOnTarget(entity: Entity?): SurfaceHit? {
        val uuid = entity?.let { target ->
            surfaceProxies.entries.firstOrNull { it.value === target }?.key
        } ?: return null
        val surface = tracker.surface(uuid) ?: return null
        val (position, rotation) = currentHeadPose() ?: return null
        return tracker.hitOn(
            surface = surface,
            origin = position,
            direction = rotation.rotateVector(Vector3.BACK),
            cameraPosition = position,
            maxDistance = GAZE_MAX_DISTANCE,
        )
    }

    /**
     * Nothing measured in front of the user: keep working by dropping the trace in the air along
     * the gaze instead of refusing the press.
     */
    private fun airHit(): SurfaceHit? {
        val (position, rotation) = currentHeadPose() ?: return null
        val direction = rotation.rotateVector(Vector3.BACK)
        val point = position + direction * AIR_DISTANCE
        val normal = -direction
        return SurfaceHit(
            surface = null,
            point = point,
            normal = normal,
            distance = AIR_DISTANCE,
            rotation = facingQuat(normal, Vector3.UP),
        )
    }

    fun openTextInput(target: SurfaceHit?) {
        if (target == null) {
            toast("还没有拿到头部位姿，请重新进入空间层")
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
                delay(100)
            }
        }
    }

    private fun finishVoice() {
        if (ui.mode != StageMode.LISTENING) return
        ui.mode = StageMode.THINKING
        scope.launch {
            val text = AppGraph.asr.stopAndAwait()
            val target = voiceHit ?: pendingHit
            if (target != null && text.isNotEmpty()) {
                createMark(text, MarkKind.VOICE, target)
            } else {
                toast("没有听清，已取消")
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
                val point = target.point + target.normal * SURFACE_OFFSET
                val localPosition =
                    surface.anchorRotation.conjugate().rotateVector(point - surface.anchorPosition)
                val localRotation = surface.anchorRotation.conjugate() * target.rotation
                val delta = point - surface.center
                val planePose = PlanePose(
                    u = Vector3.dot(delta, surface.axisU),
                    v = Vector3.dot(delta, surface.axisV),
                    offset = SURFACE_OFFSET,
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
        AppGraph.marks.add(mark)
        Log.i(
            TAG,
            "mark placed surface=${surface?.uuid?.take(8) ?: "air"} at=(${fmt(target.point)})",
        )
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
        val forward = cameraRotation.rotateVector(Vector3.BACK)

        syncSurfaceProxies(cameraPosition)

        if (!pressActive && ui.mode == StageMode.IDLE) {
            hit = tracker.findHit(cameraPosition, forward, cameraPosition, GAZE_MAX_DISTANCE)
        }

        ui.mainPanelVisible = MainPanelState.visible
        if (ui.mainPanelVisible != lastMainPanelVisible) {
            lastMainPanelVisible = ui.mainPanelVisible
            Log.i(TAG, "main panel visible=${ui.mainPanelVisible}")
        }
        val activeHit = if (pressActive || ui.mode != StageMode.IDLE) pendingHit ?: hit else hit
        positionHud(cameraPosition, cameraRotation)
        updateReticle(activeHit)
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
        surfaceProxies.values.forEach { currentContent.removeEntity(it) }
        surfaceProxies.clear()
        for (surface in tracker.all()) {
            if (surface.halfWidth < 0.03f || surface.halfHeight < 0.03f) continue
            val normal = tracker.normalFor(surface, cameraPosition) ?: continue
            val proxy = buildSurfaceProxy(surface, normal) ?: continue
            currentContent.addEntity(proxy)
            surfaceProxies[surface.uuid] = proxy
        }
        Log.i(TAG, "surface proxies=${surfaceProxies.size} planes=${tracker.surfaceCount}")
    }

    private fun buildSurfaceProxy(surface: PlaneSurface, normal: Vector3): Entity? = runCatching {
        val width = surface.halfWidth * 2f
        val height = surface.halfHeight * 2f
        Entity().apply {
            components[TransformComponent::class.java]?.let { transform ->
                // Sits just behind the measured plane so reticle and mark panels stay in front.
                transform.setPosition(surface.center - normal * (PROXY_THICKNESS * 0.5f + PROXY_GAP))
                transform.setQuaternion(facingQuat(normal, surface.axisV))
            }
            components.set(InteractableComponent())
            components.set(
                CollisionComponent(
                    collisionShape = listOf(ShapeResource.createBox(Vector3(width, height, PROXY_THICKNESS))),
                    physicsMaterial = PhysicsMaterialResource(),
                ),
            )
        }
    }.getOrNull()

    private fun positionHud(cameraPosition: Vector3, cameraRotation: Quat) {
        val pose = cameraPosition to cameraRotation
        putHud(HudSlot.VOICE, pose, 0f, -0.1f, -0.62f)
        putHud(HudSlot.TOAST, pose, 0f, 0.17f, -0.6f)

        hud[HudSlot.VOICE]?.enabled = ui.mode == StageMode.LISTENING || ui.mode == StageMode.THINKING
        hud[HudSlot.TOAST]?.enabled = ui.toast != null
        positionDraft()
    }

    /** The editor is a note-sized panel pinned to the spot the user picked, not a screen. */
    private fun positionDraft() {
        val entity = hud[HudSlot.DRAFT] ?: return
        val target = pendingHit
        val transform = entity.components[TransformComponent::class.java] ?: return
        val editing = ui.mode == StageMode.TEXT_INPUT && target != null
        entity.enabled = editing
        if (!editing || target == null) return
        transform.setPosition(target.point + target.normal * DRAFT_OFFSET)
        transform.setQuaternion(target.rotation)
    }

    private fun putHud(slot: HudSlot, pose: Pair<Vector3, Quat>, x: Float, y: Float, z: Float) {
        val entity = hud[slot] ?: return
        val transform = entity.components[TransformComponent::class.java] ?: return
        transform.setPosition(pose.first + pose.second.rotateVector(Vector3(x, y, z)))
        transform.setQuaternion(pose.second)
    }

    private fun updateReticle(activeHit: SurfaceHit?) {
        val entity = reticle
        if (entity == null) return
        if (activeHit == null) {
            entity.enabled = false
            cursor?.enabled = false
            return
        }
        val transform = entity.components[TransformComponent::class.java] ?: return
        entity.enabled = true
        transform.setPosition(activeHit.point + activeHit.normal * RETICLE_OFFSET)
        transform.setQuaternion(activeHit.rotation)
        val pulse = 1f + 0.07f * sin(SystemClock.uptimeMillis() / 1000f * 7f)
        val scale = if (pressActive) 0.82f else pulse
        transform.setScaleVector(Vector3(scale, scale, scale))
        reticleMaterial?.setBaseColor(
            Color4.fromLinearHex(if (pressActive) "#FF8A4C" else "#FFD08A"),
        )
        reticleMaterial?.setOpacity(if (pressActive) 1f else 0.9f)

        val glow = cursor ?: return
        val glowTransform = glow.components[TransformComponent::class.java] ?: return
        glow.enabled = true
        glowTransform.setPosition(activeHit.point + activeHit.normal * HIGHLIGHT_OFFSET)
        glowTransform.setQuaternion(activeHit.rotation)
        val glowScale = if (pressActive) 0.86f else pulse
        glowTransform.setScaleVector(Vector3(glowScale, glowScale, glowScale))
        cursorMaterial?.setOpacity(if (pressActive) 1f else 0.85f)
    }

    private fun updateMarkEntities(marks: List<Mark>, cameraPosition: Vector3) {
        val now = System.currentTimeMillis()
        markEntities.forEach { (id, entity) ->
            val mark = marks.firstOrNull { it.id == id } ?: return@forEach
            if (mark.done) {
                entity.enabled = false
                return@forEach
            }
            val (position, rotation) = resolvePose(mark, cameraPosition)
            val transform = entity.components[TransformComponent::class.java] ?: return@forEach
            transform.setPosition(position)
            transform.setQuaternion(rotation)
            if (markGeoLogged.add(id)) logMarkGeometry(mark, position, rotation, cameraPosition)
            val age = (now - mark.createdAt).coerceAtLeast(0L)
            val pop = if (age < POP_MILLIS) 0.72f + 0.28f * (age / POP_MILLIS.toFloat()) else 1f
            val distance = distanceBetween(cameraPosition, position)
            // Past 5 m a trace recedes instead of competing with what is right in front of you.
            val near = ((MARK_FADE_END - distance) / (MARK_FADE_END - MARK_FULL_DISTANCE))
                .coerceIn(0f, 1f)
            val scale = pop * (0.62f + 0.38f * near)
            transform.setScaleVector(Vector3(scale, scale, scale))
            entity.enabled = distance <= MARK_FADE_END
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

    private fun resolvePose(mark: Mark, cameraPosition: Vector3): Pair<Vector3, Quat> {
        val surface = mark.surfaceUuid?.let { tracker.surface(it) }
        val plane = mark.planePose
        if (surface != null && plane != null) {
            tracker.poseOn(surface, plane.u, plane.v, plane.offset, cameraPosition)?.let { return it }
        }
        val local = mark.localPose
        return if (surface != null && local != null) {
            val position =
                surface.anchorPosition + surface.anchorRotation.rotateVector(local.position)
            position to (surface.anchorRotation * local.rotation)
        } else {
            mark.worldPose.position to mark.worldPose.rotation
        }
    }

    private fun currentHeadPose(): Pair<Vector3, Quat>? {
        val data = runCatching { hmd.latestData }.getOrNull() ?: return null
        val pose = data.hmdPose
        if (!headPoseLogged) {
            headPoseLogged = true
            Log.i(TAG, "hmd pose=(${fmt(pose.position)})")
        }
        return pose.position to pose.rotation
    }

    private fun fmt(v: Vector3): String =
        String.format(java.util.Locale.US, "%.2f,%.2f,%.2f", v.x, v.y, v.z)

    private companion object {
        const val TAG = "QingNing.Stage"
        const val LONG_PRESS_MILLIS = 420L
        const val GAZE_MAX_DISTANCE = 6.0f
        const val AIR_DISTANCE = 1.4f
        const val MARK_FULL_DISTANCE = 5.0f
        const val MARK_FADE_END = 7.0f
        const val SURFACE_OFFSET = 0.006f
        const val DRAFT_OFFSET = 0.02f
        const val RETICLE_OFFSET = 0.004f
        const val HIGHLIGHT_OFFSET = 0.003f
        const val POP_MILLIS = 320L
        const val PROXY_THICKNESS = 0.02f
        const val PROXY_GAP = 0.005f
        const val PROXY_REBUILD_MILLIS = 700L
    }
}
