# Extending & Reusing Impression

English | [简体中文](EXTENDING.zh-CN.md)

Impression is open-sourced under the **Apache License 2.0**. Its core spatial systems are deliberately layered as pure Kotlin state machines paired with thin SpatialUI / ECS hosts so other PICO Spatial SDK developers can inspect, extend, or lift individual modules cleanly.

---

## 1. Reusable Architecture Map

| Module / Files | Responsibility & Reuse Value |
| :--- | :--- |
| `Main.kt` + `content/PinnedMarkWindow.kt` | **Shared-Space multi-window & shared `MarkCard` pattern**: registers a tagged `WindowContainer` (`enableMaterialBackground = false`, `CaptionBarType.AutomaticHide`, right-hand `Placement`, reactive `PinnedWindowsState`) hosting the exact expanded `MarkCard` and folding into a bottom-anchored single-line mini pill matching Appearance width. |
| `stage/SpatialMath.kt` + `stage/SurfaceTracker.kt` + `stage/WorldAnchorTracker.kt` | **Anti-drift real-surface anchoring stack**: 4-tier pose fallback (`WorldAnchor` → plane-local → surface world pose → air world pose), 15 mm depth deadband, 90° OBB axis lock, and height-aware ergonomic 32° tabletop tilt (`resolvePanelDisplayPose`). |
| `stage/SurfaceProxyPool.kt` + `stage/MarkDisplayState.kt` | **Testable Stage interaction & visibility layer**: `SurfaceProxyPool` reuses transparent plane hit proxies while pure-Kotlin `MarkDisplayState` coordinates distance auto-collapse, manual overrides, locate highlights, and Gaze-Bloom. |
| `stage/LocateRippleEffect.kt` + `design/assets/3d-anchors/` | **On-demand 3D locate halo ripple**: loads a low-poly USDZ mesh once via `Entity.loadSuspend("asset://models/locate_ripple.usdz")`, pins its shared PBR material with `toGlobal()` (and explicit `close()` on dispose), and expands smoothly for 3s only when the user locates a note. |
| `stage/GazeBloomTracker.kt` | **Calm Gaze-Bloom state machine**: pure Kotlin math (zero Android deps, fully unit-tested) with separate enter (8.1°) and reading hysteresis (13.1°) cones plus manual-collapse cooldown. |
| `stage/HandGestureDetector.kt` | **Fist-then-open summon detector**: proportion-based palm-to-tip classifier resilient to brief tracking drops, reusable as a buttonless menu trigger in any spatial app. |
| `data/Mark.kt` + `data/MarkStore.kt` | **Dual-space data model & crash-safe storage**: uses nullable `worldPose: Pose3?` and `SurfaceKind.WINDOW` to separate floating windows from room-anchored notes cleanly; serialized single-thread IO queue + `fsync` atomic `.new` swap + `.corrupt` backup never stalls VR frames. |

---

## 2. Quick Extension Recipes

### Reuse the Shared-Space Floating Card Pattern
See `PINNED_MARK_WINDOW_ID` in `Main.kt` and `PinnedMarkWindow.kt`:
- Pair `enableMaterialBackground = false` with `CaptionBarType.AutomaticHide`, let the shared `MarkCard` render the frosted glass surface, and let PICO OS system chrome handle closing.
- Open per-item windows via `navigator.openWindowContainer(id, tag = itemId, bundle = ...)` and track open tags via `DisposableEffect(itemId)`.
- Keep the outer `Box` at `fillMaxSize()` with `Alignment.BottomCenter` so both the expanded card and the collapsed 64dp single-line mini pill sit flush above the system caption bar with full passthrough above.

### Swap or Customize the 3D Locate Ripple Mesh
1. Reproducible procedural MeshSpec JSON plus `.usd` / `.usdz` / `.glb` exports and SHA-256 receipts live under `design/assets/3d-anchors/`.
2. Coordinate convention: meters, right-handed Y-up, origin `[0, 0, 0]` centered on the surface plane with outward growth along `+Z`.
3. Replace `app/src/main/assets/models/locate_ripple.usdz` and `LocateRippleEffect` automatically binds the shared aqua PBR material and animates expansion during active locate.

### Reuse the Floating-to-Real-Space Promotion Flow
See `Mark.createFloating(...)`, `Mark.withSpatialPlacement(...)`, and `MarkFocus.pendingPlaceMarkId`:
- Floating notes persist `surfaceKind = SurfaceKind.WINDOW` and `worldPose = null`; the Stage skips any mark where `!mark.hasSpatialPose` so unplaced notes never stack at `(0, 0, 0)`.
- Calling `MarkFocus.requestPlace(id)` enters `Stage` in placement mode; aiming at a plane and pinching promotes the note in place to a world-anchored spatial card.

---

## 3. Fast Local Verification

All spatial math, height-aware tabletop lift, Gaze-Bloom hysteresis, gesture detection, display-state coordination, stale-ASR filtering, floating-to-room promotion, and crash-safe storage flows run locally in seconds:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
