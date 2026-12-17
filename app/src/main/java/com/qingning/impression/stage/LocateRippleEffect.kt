package com.qingning.impression.stage

import android.util.Log
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Single reusable 3D halo ripple (`locate_ripple.usdz`) played from a located mark's physical
 * coordinates when the user explicitly locates it from Recent, so spatial finding works even when
 * locate sound is muted.
 */
internal class LocateRippleEffect(private val scope: CoroutineScope) {

    private var content: SpatialViewContent? = null
    private var rippleEntity: Entity? = null
    private var rippleMaterial: UnlitMaterial? = null
    private var disposed = false

    private var activeMarkId: String? = null
    private var startUptime: Long = -1L
    private var basePos: Vector3? = null
    private var baseRot: Quat? = null

    fun attach(spatialContent: SpatialViewContent) {
        if (content != null) dispose()
        content = spatialContent
        disposed = false
        rippleMaterial = runCatching {
            UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                // Keep manual ownership across Stage lifetime; released explicitly in dispose().
                toGlobal()
                setBaseColor(Color4(0.52f, 0.81f, 0.82f, 1f))
                setDepthWrite(false)
                setOpacity(0f)
            }
        }.onFailure {
            Log.e(TAG, "Failed to create locate ripple material", it)
        }.getOrNull()

        scope.launch {
            loadRipple(spatialContent)
        }
    }

    private suspend fun loadRipple(spatialContent: SpatialViewContent) {
        val loaded = runCatching {
            Entity.loadSuspend(ASSET_LOCATE_RIPPLE)
        }.onFailure {
            Log.w(TAG, "USDZ locate ripple load failed", it)
        }.getOrNull() ?: return

        if (disposed || content !== spatialContent) {
            runCatching { loaded.destroy() }
            return
        }

        rippleMaterial?.takeIf { it.valid }?.let { applyMaterialToAllModels(loaded, it) }
        loaded.enabled = false
        spatialContent.addEntity(loaded)
        rippleEntity = loaded
        Log.i(TAG, "3D locate ripple ready")
    }

    fun trigger(markId: String, surfacePosition: Vector3, surfaceRotation: Quat, uptimeMillis: Long) {
        val normal = surfaceRotation.rotateVector(Vector3.FORWARD)
        activeMarkId = markId
        basePos = surfacePosition - normal * SURFACE_OFFSET
        baseRot = surfaceRotation
        startUptime = uptimeMillis
    }

    fun stopForMark(markId: String) {
        if (activeMarkId == markId) stop()
    }

    fun stop() {
        activeMarkId = null
        startUptime = -1L
        basePos = null
        baseRot = null
        rippleEntity?.let { if (it.selfEnabled) it.enabled = false }
    }

    fun updateFrame(uptimeMillis: Long) {
        val ring = rippleEntity ?: return
        val mat = rippleMaterial?.takeIf { it.valid } ?: return
        val start = startUptime
        val pos = basePos
        val rot = baseRot
        if (start < 0L || pos == null || rot == null) {
            if (ring.selfEnabled) ring.enabled = false
            return
        }
        val elapsed = uptimeMillis - start
        if (elapsed < 0L || elapsed >= RIPPLE_TOTAL_MILLIS) {
            stop()
            return
        }
        val cycleT = ((elapsed % RIPPLE_CYCLE_MILLIS).toFloat() / RIPPLE_CYCLE_MILLIS.toFloat()).coerceIn(0f, 1f)
        val eased = 1f - (1f - cycleT) * (1f - cycleT)
        val scaleXY = 1.1f + 3.7f * eased
        val opacity = (1f - eased) * 0.85f
        val normal = rot.rotateVector(Vector3.FORWARD)
        val lift = 0.004f + 0.022f * eased

        ring.components[TransformComponent::class.java]?.let { transform ->
            transform.setPosition(pos + normal * lift)
            transform.setQuaternion(rot)
            transform.setScaleVector(Vector3(scaleXY, scaleXY, 1f))
        }
        mat.setOpacity(opacity)
        if (!ring.selfEnabled) ring.enabled = true
    }

    fun dispose() {
        disposed = true
        val spatialContent = content
        rippleEntity?.let { entity ->
            runCatching { entity.enabled = false }
            runCatching { spatialContent?.removeEntity(entity) }
            runCatching { entity.destroy() }
        }
        rippleEntity = null
        runCatching { rippleMaterial?.close() }
        rippleMaterial = null
        activeMarkId = null
        startUptime = -1L
        basePos = null
        baseRot = null
        content = null
    }

    private fun applyMaterialToAllModels(root: Entity, material: Material) {
        root.components[ModelComponent::class.java]?.let { model ->
            for (i in 0 until model.materials.size) {
                model.materials[i] = material
            }
        }
        val children = runCatching { root.getChildren() }.getOrNull() ?: return
        for (child in children) {
            applyMaterialToAllModels(child, material)
        }
    }

    private companion object {
        const val TAG = "QingNing.LocateRipple"
        const val ASSET_LOCATE_RIPPLE = "asset://models/locate_ripple.usdz"
        const val RIPPLE_CYCLE_MILLIS = 1050L
        const val RIPPLE_TOTAL_MILLIS = 3150L
    }
}
