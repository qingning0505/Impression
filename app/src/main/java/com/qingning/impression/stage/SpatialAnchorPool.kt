package com.qingning.impression.stage

import android.util.Log
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.qingning.impression.data.Mark
import com.qingning.impression.data.SilentTimerPhase
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Owns code-managed 3D Entities in the Mixed-Reality Stage:
 * 1. A sculptural translucent 3D crystal dewdrop anchor (`dewdrop_anchor.usdz`) per active mark,
 *    visible whenever the mark is collapsed or acting as a tabletop pedestal beneath a tilted card.
 * 2. A quiet expanding 3D halo ripple (`locate_ripple.usdz`) played from a located mark's physical
 *    coordinates so finding notes works effortlessly even in 100% muted mode.
 *
 * All meshes and PBR materials are loaded/created once per Stage lifetime and shared across clones
 * to keep 90 fps performance rock-solid with zero per-frame allocations.
 */
internal class SpatialAnchorPool(private val scope: CoroutineScope) {

    private data class AnchorInstance(
        val root: Entity,
        val crystalModel: ModelComponent?,
        var amberApplied: Boolean = false,
    )

    private var content: SpatialViewContent? = null
    private var anchorTemplate: Entity? = null
    private var rippleEntity: Entity? = null
    private var rippleMaterial: UnlitMaterial? = null

    private var baseRingMaterial: PhysicallyBasedMaterial? = null
    private var aquaCrystalMaterial: PhysicallyBasedMaterial? = null
    private var amberCrystalMaterial: PhysicallyBasedMaterial? = null

    private val instances = LinkedHashMap<String, AnchorInstance>()
    private var disposed = false

    private var rippleStartUptime: Long = -1L
    private var rippleBasePos: Vector3? = null
    private var rippleBaseRot: Quat? = null

    fun attach(spatialContent: SpatialViewContent) {
        content = spatialContent
        disposed = false
        createSharedMaterials()
        scope.launch {
            loadTemplates(spatialContent)
        }
    }

    private fun createSharedMaterials() {
        runCatching {
            baseRingMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.76f, 0.84f, 0.88f, 1f))
                setEmissiveColor(Color4(0.28f, 0.35f, 0.40f, 1f))
                setRoughness(0.26f)
                setMetallic(0.32f)
                setCullingMode(MaterialCullingMode.BACK)
            }
            aquaCrystalMaterial = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.52f, 0.81f, 0.82f, 0.92f))
                setEmissiveColor(Color4(0.24f, 0.56f, 0.60f, 1f))
                setRoughness(0.14f)
                setMetallic(0.06f)
                setOpacity(0.92f)
                setCullingMode(MaterialCullingMode.BACK)
            }
            amberCrystalMaterial = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.91f, 0.70f, 0.42f, 0.94f))
                setEmissiveColor(Color4(0.66f, 0.44f, 0.16f, 1f))
                setRoughness(0.16f)
                setMetallic(0.05f)
                setOpacity(0.94f)
                setCullingMode(MaterialCullingMode.BACK)
            }
            rippleMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.52f, 0.81f, 0.82f, 1f))
                setDepthWrite(false)
                setOpacity(0f)
            }
        }.onFailure {
            Log.e(TAG, "Failed to create shared 3D anchor materials", it)
        }
    }

    private suspend fun loadTemplates(spatialContent: SpatialViewContent) {
        val loadedAnchor = runCatching {
            Entity.loadSuspend(ASSET_DEWDROP_ANCHOR)
        }.onFailure {
            Log.w(TAG, "USDZ anchor load failed; using procedural sphere fallback", it)
        }.getOrNull() ?: runCatching {
            val mat = aquaCrystalMaterial ?: return@runCatching null
            ModelEntity(MeshResource.createSphere(0.014f), mat)
        }.getOrNull()

        val loadedRipple = runCatching {
            Entity.loadSuspend(ASSET_LOCATE_RIPPLE)
        }.onFailure {
            Log.w(TAG, "USDZ ripple load failed", it)
        }.getOrNull()

        if (disposed || content !== spatialContent) {
            runCatching { loadedAnchor?.destroy() }
            runCatching { loadedRipple?.destroy() }
            return
        }

        if (loadedAnchor != null) {
            loadedAnchor.enabled = false
            applyAnchorMaterials(loadedAnchor, isAmber = false)
            anchorTemplate = loadedAnchor
            Log.i(TAG, "3D dewdrop anchor template ready")
        }

        if (loadedRipple != null) {
            val mat = rippleMaterial
            if (mat != null) applyMaterialToAllModels(loadedRipple, mat)
            loadedRipple.enabled = false
            spatialContent.addEntity(loadedRipple)
            rippleEntity = loadedRipple
            Log.i(TAG, "3D locate ripple ready")
        }
    }

    /** Triggers a calm, silent expanding 3D aqua ripple ring at the located mark's anchor pose. */
    fun triggerLocateRipple(surfacePosition: Vector3, surfaceRotation: Quat, uptimeMillis: Long) {
        val (basePos, baseRot) = resolveAnchorBasePose(surfacePosition, surfaceRotation)
        rippleBasePos = basePos
        rippleBaseRot = baseRot
        rippleStartUptime = uptimeMillis
    }

    fun updateFrame(
        marks: List<Mark>,
        resolvedSurfacePoses: Map<String, Pair<Vector3, Quat>>,
        expandedById: Map<String, Boolean>,
        nowMillis: Long,
        uptimeMillis: Long,
    ) {
        val spatialContent = content ?: return
        val template = anchorTemplate

        // Prune removed or completed mark anchors.
        val activeIds = marks.asSequence().filterNot { it.done }.mapTo(mutableSetOf()) { it.id }
        val iter = instances.entries.iterator()
        while (iter.hasNext()) {
            val (id, inst) = iter.next()
            if (id !in activeIds) {
                releaseEntity(spatialContent, inst.root)
                iter.remove()
            }
        }

        if (template != null) {
            val seconds = uptimeMillis / 1000f
            for (mark in marks) {
                if (mark.done) continue
                val surfacePose = resolvedSurfacePoses[mark.id] ?: continue
                val (surfacePos, surfaceRot) = surfacePose
                val expanded = expandedById[mark.id] ?: true
                val isTabletop = isHorizontalUpwardRotation(surfaceRot)
                val showAnchor = !expanded || isTabletop

                val instance = instances[mark.id] ?: spawnAnchorInstance(spatialContent, template)?.also {
                    instances[mark.id] = it
                } ?: continue

                if (!showAnchor) {
                    if (instance.root.selfEnabled) instance.root.enabled = false
                    continue
                }

                val isAmber = mark.silentTimerStatus(nowMillis).phase == SilentTimerPhase.READY
                if (instance.amberApplied != isAmber) {
                    val mat = if (isAmber) amberCrystalMaterial else aquaCrystalMaterial
                    if (mat != null) {
                        val crystal = instance.crystalModel
                        if (crystal != null && crystal.materials.size > 0) {
                            crystal.materials[0] = mat
                        } else {
                            applyAnchorMaterials(instance.root, isAmber = isAmber)
                        }
                    }
                    instance.amberApplied = isAmber
                }

                val (basePos, baseRot) = resolveAnchorBasePose(surfacePos, surfaceRot)
                val phaseOffset = (mark.id.hashCode() and 0xFF) * 0.025f
                val breath = if (isAmber) {
                    1f + 0.06f * sin(seconds * 2.0f + phaseOffset)
                } else {
                    1f + 0.035f * sin(seconds * 1.4f + phaseOffset)
                }
                val baseScale = if (expanded) 0.68f else 0.82f
                val finalScale = baseScale * breath

                // Gentle slow spin around local +Z (surface normal) lets crystal facets catch light calmly.
                val spinHalf = ((seconds * 0.22f + phaseOffset) * 0.5f).toDouble()
                val spinZ = Quat(0f, 0f, sin(spinHalf).toFloat(), cos(spinHalf).toFloat())

                val transform = instance.root.components[TransformComponent::class.java]
                if (transform != null) {
                    transform.setPosition(basePos)
                    transform.setQuaternion((baseRot * spinZ).safeNormalized())
                    transform.setScaleVector(Vector3(finalScale, finalScale, finalScale))
                }
                if (!instance.root.selfEnabled) instance.root.enabled = true
            }
        }

        updateLocateRipple(uptimeMillis)
    }

    private fun updateLocateRipple(uptimeMillis: Long) {
        val ring = rippleEntity ?: return
        val mat = rippleMaterial ?: return
        val start = rippleStartUptime
        val basePos = rippleBasePos
        val baseRot = rippleBaseRot
        if (start < 0L || basePos == null || baseRot == null) {
            if (ring.selfEnabled) ring.enabled = false
            return
        }
        val elapsed = uptimeMillis - start
        if (elapsed < 0L || elapsed >= RIPPLE_TOTAL_MILLIS) {
            rippleStartUptime = -1L
            ring.enabled = false
            return
        }
        val cycleT = ((elapsed % RIPPLE_CYCLE_MILLIS).toFloat() / RIPPLE_CYCLE_MILLIS.toFloat()).coerceIn(0f, 1f)
        // Smooth ease-out expansion from 1.1x to 4.8x along surface plane with gentle normal lift.
        val eased = 1f - (1f - cycleT) * (1f - cycleT)
        val scaleXY = 1.1f + 3.7f * eased
        val opacity = (1f - eased) * 0.85f
        val normal = baseRot.rotateVector(Vector3.FORWARD)
        val lift = 0.004f + 0.022f * eased

        val transform = ring.components[TransformComponent::class.java]
        if (transform != null) {
            transform.setPosition(basePos + normal * lift)
            transform.setQuaternion(baseRot)
            transform.setScaleVector(Vector3(scaleXY, scaleXY, 1f))
        }
        mat.setOpacity(opacity)
        if (!ring.selfEnabled) ring.enabled = true
    }

    private fun spawnAnchorInstance(
        spatialContent: SpatialViewContent,
        template: Entity,
    ): AnchorInstance? {
        val cloned = runCatching {
            template.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))
        }.onFailure {
            Log.w(TAG, "Failed to clone dewdrop anchor", it)
        }.getOrNull() ?: return null

        cloned.enabled = false
        val crystalModel = findCrystalModelComponent(cloned)
        spatialContent.addEntity(cloned)
        return AnchorInstance(root = cloned, crystalModel = crystalModel, amberApplied = false)
    }

    private fun applyAnchorMaterials(root: Entity, isAmber: Boolean) {
        val collarMat = baseRingMaterial
        val crystalMat = if (isAmber) amberCrystalMaterial else aquaCrystalMaterial
        walkEntities(root) { entity ->
            val model = entity.components[ModelComponent::class.java] ?: return@walkEntities
            if (model.materials.size == 0) return@walkEntities
            val name = entity.getName()
            when {
                name.contains("BaseCollar", ignoreCase = true) && collarMat != null -> {
                    model.materials[0] = collarMat
                }
                crystalMat != null -> {
                    model.materials[0] = crystalMat
                }
            }
        }
    }

    private fun findCrystalModelComponent(root: Entity): ModelComponent? {
        var fallback: ModelComponent? = null
        var matched: ModelComponent? = null
        walkEntities(root) { entity ->
            val model = entity.components[ModelComponent::class.java] ?: return@walkEntities
            if (entity.getName().contains("Crystal", ignoreCase = true)) {
                matched = model
            } else if (fallback == null) {
                fallback = model
            }
        }
        return matched ?: fallback
    }

    private fun applyMaterialToAllModels(root: Entity, material: Material) {
        walkEntities(root) { entity ->
            val model = entity.components[ModelComponent::class.java] ?: return@walkEntities
            for (i in 0 until model.materials.size) {
                model.materials[i] = material
            }
        }
    }

    private fun walkEntities(root: Entity, visitor: (Entity) -> Unit) {
        visitor(root)
        val children = runCatching { root.getChildren() }.getOrNull() ?: return
        for (child in children) {
            walkEntities(child, visitor)
        }
    }

    fun dispose() {
        disposed = true
        val spatialContent = content
        instances.values.forEach { inst -> releaseEntity(spatialContent, inst.root) }
        instances.clear()
        rippleEntity?.let { releaseEntity(spatialContent, it) }
        rippleEntity = null
        runCatching { anchorTemplate?.destroy() }
        anchorTemplate = null
        rippleStartUptime = -1L
        rippleBasePos = null
        rippleBaseRot = null
        baseRingMaterial = null
        aquaCrystalMaterial = null
        amberCrystalMaterial = null
        rippleMaterial = null
        content = null
    }

    private fun releaseEntity(spatialContent: SpatialViewContent?, entity: Entity) {
        runCatching { entity.enabled = false }
        runCatching { spatialContent?.removeEntity(entity) }
        runCatching { entity.destroy() }
    }

    private companion object {
        const val TAG = "QingNing.Anchor3D"
        const val ASSET_DEWDROP_ANCHOR = "asset://models/dewdrop_anchor.usdz"
        const val ASSET_LOCATE_RIPPLE = "asset://models/locate_ripple.usdz"
        const val RIPPLE_CYCLE_MILLIS = 1050L
        const val RIPPLE_TOTAL_MILLIS = 3150L
    }
}
