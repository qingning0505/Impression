package com.qingning.impression.stage

import android.content.Context
import android.util.Log
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Vector3
import com.qingning.impression.R
import kotlin.math.abs

/**
 * Maintains one thin invisible collider entity per detected room plane so gaze, hand, and
 * controller rays hit real walls and tabletops cleanly behind mounted mark panels.
 */
internal class SurfaceProxyPool(
    private val context: Context,
    private val publishSurface: (uuid: String, entity: Entity) -> Unit,
    private val releaseEntity: (Entity) -> Unit,
) {
    private data class ProxyState(
        val entity: Entity,
        var center: Vector3,
        var normal: Vector3,
        var axisV: Vector3,
        var halfWidth: Float,
        var halfHeight: Float,
    )

    private val proxies = LinkedHashMap<String, ProxyState>()
    private var syncedVersion = -1
    private var lastBuiltAt = 0L

    fun owns(entity: Entity?): Boolean = proxies.values.any { it.entity === entity }

    fun uuidFor(entity: Entity?): String? =
        proxies.entries.firstOrNull { it.value.entity === entity }?.key

    fun publishAll() {
        proxies.forEach { (uuid, state) -> publishSurface(uuid, state.entity) }
    }

    fun sync(
        content: SpatialViewContent,
        tracker: SurfaceTracker,
        cameraPosition: Vector3,
        nowUptime: Long,
    ) {
        if (tracker.version == syncedVersion) return
        if (nowUptime - lastBuiltAt < REBUILD_MILLIS) return
        lastBuiltAt = nowUptime
        syncedVersion = tracker.version

        val surfaces = tracker.all().filter { it.halfWidth >= 0.03f && it.halfHeight >= 0.03f }
        val activeIds = surfaces.mapTo(mutableSetOf()) { it.uuid }
        proxies.entries.removeAll { (uuid, state) ->
            (uuid !in activeIds).also { stale ->
                if (stale) releaseEntity(state.entity)
            }
        }
        for (surface in surfaces) {
            val normal = tracker.normalFor(surface, cameraPosition) ?: continue
            val existing = proxies[surface.uuid]
            if (existing != null) {
                updateIfChanged(existing, surface, normal)
                continue
            }
            val proxy = Entity().apply { components.set(InteractableComponent()) }
            val state = ProxyState(
                entity = proxy,
                center = surface.center,
                normal = normal,
                axisV = surface.axisV,
                halfWidth = surface.halfWidth,
                halfHeight = surface.halfHeight,
            )
            applyTransform(proxy, surface, normal)
            applyCollider(proxy, surface)
            content.addEntity(proxy)
            proxies[surface.uuid] = state
            proxy.components.set(
                AccessibilityComponent(
                    label = context.getString(R.string.a11y_surface_label),
                    value = context.getString(R.string.a11y_surface_hint),
                ).apply { isAccessibilityElement = true },
            )
            publishSurface(surface.uuid, proxy)
        }
        Log.i(TAG, "surface proxies=${proxies.size} planes=${tracker.surfaceCount}")
    }

    fun dispose() {
        proxies.values.forEach { releaseEntity(it.entity) }
        proxies.clear()
        syncedVersion = -1
        lastBuiltAt = 0L
    }

    private fun updateIfChanged(state: ProxyState, surface: PlaneSurface, normal: Vector3) {
        val poseChanged = distanceBetween(state.center, surface.center) > EPSILON ||
            distanceBetween(state.normal, normal) > EPSILON ||
            distanceBetween(state.axisV, surface.axisV) > EPSILON
        val sizeChanged = abs(state.halfWidth - surface.halfWidth) > EPSILON ||
            abs(state.halfHeight - surface.halfHeight) > EPSILON
        if (!poseChanged && !sizeChanged) return
        if (poseChanged) {
            applyTransform(state.entity, surface, normal)
            state.center = surface.center
            state.normal = normal
            state.axisV = surface.axisV
        }
        if (sizeChanged) {
            applyCollider(state.entity, surface)
            state.halfWidth = surface.halfWidth
            state.halfHeight = surface.halfHeight
        }
    }

    private fun applyTransform(entity: Entity, surface: PlaneSurface, normal: Vector3) {
        entity.components[TransformComponent::class.java]?.let { transform ->
            transform.setPosition(surface.center - normal * (THICKNESS * 0.5f + GAP))
            transform.setQuaternion(facingQuat(normal, surface.axisV))
        }
    }

    private fun applyCollider(entity: Entity, surface: PlaneSurface) {
        entity.components.set(
            CollisionComponent(
                collisionShape = listOf(
                    ShapeResource.createBox(
                        Vector3(surface.halfWidth * 2f, surface.halfHeight * 2f, THICKNESS),
                    ),
                ),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
    }

    private companion object {
        const val TAG = "QingNing.Stage"
        const val THICKNESS = 0.02f
        // Front face sits 15 mm behind the plane and mark panels sit 10 mm in front (25 mm clearance).
        const val GAP = 0.015f
        const val EPSILON = 1e-4f
        const val REBUILD_MILLIS = 700L
    }
}
