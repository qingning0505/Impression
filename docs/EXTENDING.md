# Extending & Reusing Impression

English | [简体中文](EXTENDING.zh-CN.md)

Impression is open-sourced under the **Apache License 2.0**. Its core spatial systems are deliberately layered as pure Kotlin state machines paired with thin SpatialUI / ECS hosts so other PICO Spatial SDK developers can inspect, extend, or lift individual modules cleanly.

---

## 1. Reusable Architecture Map

| Module / Files | Responsibility & Reuse Value |
| :--- | :--- |
| `Main.kt` + `content/PinnedMarkWindow.kt` | **Shared-Space multi-window pattern**: registers a tagged `WindowContainer` with `CaptionBarType.AutomaticHide`, relative right-hand `Placement`, and reactive `PinnedWindowsState` tracking. |
| `stage/SpatialMath.kt` + `stage/SurfaceTracker.kt` + `stage/WorldAnchorTracker.kt` | **Anti-drift real-surface anchoring stack**: 5-tier pose fallback (`WorldAnchor` → plane-local → legacy plane UV → world pose), 15 mm depth deadband, 90° OBB axis lock, and ergonomic 32° tabletop tilt (`resolvePanelDisplayPose`). |
| `stage/SpatialAnchorPool.kt` + `design/assets/3d-anchors/` | **Lightweight OpenUSD 3D anchor pool**: loads low-poly USDZ templates once via `Entity.loadSuspend("asset://models/...")`, clones with shared PBR materials for 90 fps dewdrop anchors and silent 3D locate ripples. |
| `stage/GazeBloomTracker.kt` | **Calm Gaze-Bloom state machine**: pure Kotlin math (zero Android deps, fully unit-tested) with separate enter (8.1°) and reading hysteresis (13.1°) cones plus manual-collapse cooldown. |
| `stage/HandGestureDetector.kt` | **Fist-then-open summon detector**: proportion-based palm-to-tip classifier resilient to brief tracking drops, reusable as a buttonless menu trigger in any spatial app. |
| `data/Mark.kt` + `data/MarkStore.kt` | **Crash-safe local persistence**: serialized single-thread IO queue, `fsync` + atomic `.new` replacement, and `.corrupt` backup recovery that never stalls VR frames. |

---

## 2. Quick Extension Recipes

### Add a Silent Time-Patina Preset
Add the duration in milliseconds to `SILENT_TIMER_PRESETS_MILLIS` in `data/Mark.kt`, map its label in `silentTimerPresetLabelRes` (`content/PinnedMarkWindow.kt`), and add strings to `values/strings.xml` and `values-zh-rCN/strings.xml`. Both Full Space cards and Shared Space pinned windows pick it up automatically.

### Swap or Customize the 3D Anchor Mesh
1. Reproducible procedural MeshSpec JSONs plus `.usd` / `.usdz` / `.glb` exports and SHA-256 receipts live under `design/assets/3d-anchors/`.
2. Coordinate convention: meters, right-handed Y-up, origin `[0, 0, 0]` flush on the surface contact plane with geometry rising along `+Z` (outward surface normal).
3. Replace `app/src/main/assets/models/dewdrop_anchor.usdz` and `SpatialAnchorPool` binds shared aqua/amber PBR materials automatically across walls, tables, floors, and ceilings.

### Reuse the Multi-Window Pinning Pattern
See `PINNED_MARK_WINDOW_ID` in `Main.kt` and `PinnedMarkWindow.kt`:
- Open per-item windows via `navigator.openWindowContainer(id, tag = itemId, bundle = ...)`.
- Track open tags with `DisposableEffect(itemId)` so system-chrome closes stay in sync, and call `navigator.closeWindowContainer()` automatically when the backing item is completed or removed.

---

## 3. Fast Local Verification

All spatial math, Gaze-Bloom dwell/release hysteresis, gesture detection, multi-window state, silent timer patina, and crash-safe storage flows run locally in seconds:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
