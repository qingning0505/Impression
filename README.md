# Impression

English | [简体中文](README.zh-CN.md)

> **Leave memory where it lives.**

![Impression — Leave memory where it lives](docs/images/hero.jpg)

***

## Why Impression?

When you work in a headset beside virtual monitors, breaking flow rarely comes from the task itself:

- You step away for a quick message or a glass of water, sit back down, and **your train of thought is gone**—what was the next line or chart you meant to fix?
- You remind yourself *"grab the umbrella by the door"*, *"water this plant on Sunday"*, or *"leave the return parcel by the doorway"*—and forget the moment you turn around.
- Phone notes stay tucked behind a locked screen, and flat note windows get buried in your stack; yet leaving your workspace for an exclusive spatial view just to jot down a quick line interrupts the virtual monitors you put the headset on to use.

Impression originally started as a **Reality** note-anchoring app. Daily headset work quickly taught us a simpler lesson: **capturing a quick thought should never interrupt your flow.**

**That led to our Shared-Space-First, Reality-on-demand workflow.**\
While working in Shared Space, jot a quick note and pin it as a collapsible frosted-glass window right beside your virtual display—never interrupting your flow. When you step away from your desk, enter Reality on demand to anchor notes directly onto physical walls, tabletops, or doorways. Completely silent by default—**it answers softly only when you actively call for it.**

***

## What You Can Do With Impression

- **Stay in Shared Space while working: quick capture & floating card**\
  Tap **+** at the top right of the Notebook to jot down a text note, and hit **Save & Float** to open an independent frosted-glass card beside your virtual monitor. Floating cards share the exact expanded layout of Reality cards and fold with one tap into a single-line transparent mini pill flush above the caption bar (matching your Appearance width with ellipsis overflow), with live in-place editing and quiet particle dissolve on completion.
- **Step into Reality on demand: anchor onto physical walls & desks**\
  Tap **Pin to Reality** on any floating note—or tap **Reality** at the top right—to enter Mixed Reality. Look at any wall or tabletop, short-press to type or long-press to speak, and anchor the note right where it belongs.
- **Ergonomic 32° tabletop tilt & optional look-to-expand**\
  Horizontal tabletop notes automatically lift at a comfortable **32° tilt** facing you so they stay crisp from above. Distant or folded notes rest as minimal frosted circles; enable **Look to expand** in **Settings → Marks** to silently unfold them when you look briefly and fold them back when you look away.
- **Silent until you call for it**\
  Zero unsolicited alarms. Tap any room-anchored note in **Recent** to step into Reality: only then does the card pulse with an aqua glow, expand a **3D spatial halo ripple**, and answer with a gentle **3D spatial chime** from its exact corner of the room.

***

## Key Experience Highlights

- **Shared-Space-First dual-space synergy**: Floating window notes and room-anchored notes share one unified local store. Floating notes can stay pinned in Shared Space or be placed onto a physical surface in one tap; pinned windows auto-minimize when entering Reality and restore cleanly when you exit.
- **Drift-resistant physical-surface anchoring**: Pairs `WorldAnchor` persistence with a 15 mm depth deadband and plane axis lock so notes stay put across walls, desks, floors, and ceilings without recenter drift or 90° refit flips.
- **Natural multimodal controls**: Supports **Gaze-Pinch**, **controller ray**, **mouse**, optional speech-to-text, and **fist-then-open / right-click / controller B** to summon or hide the Notebook anytime while in Reality, paired with spring expand/collapse and particle dissolve on completion.
- **Live cross-space appearance sync & on-device privacy**: Adjust frosted-glass thickness, text size, and card width in **Settings → Appearance** with instant sync across Shared Space windows and Reality cards. No accounts, no custom servers—all notes stay local. Eye tracking, hand tracking, and spatial data (including raw camera images) are processed in real time on-device by PICO OS; Impression has no access to raw images. Speech-to-text is optional (powered by PICO's online speech service). See [Privacy Statement](docs/PRIVACY.md).

***

## Screenshots

|                    Steady Real-World Surface Anchoring                    |                         3D Spatial Audio & Pulse Locate                         |
| :-----------------------------------------------------------------------: | :-----------------------------------------------------------------------------: |
| ![Steady Real-World Surface Anchoring](docs/images/surface-anchoring.jpg) |        ![3D Spatial Audio & Pulse Locate](docs/images/spatial-locate.jpg)       |
|                     **Shared Space Notebook Overview**                    |                 **Live Cross-Space Appearance & Material Sync**                 |
|    ![Shared Space Notebook Overview](docs/images/notebook-overview.jpg)   | ![Live Cross-Space Appearance & Material Sync](docs/images/live-appearance.jpg) |

***

## Quick Start

| Action                             | How to do it                                                                                                            |
| ---------------------------------- | ----------------------------------------------------------------------------------------------------------------------- |
| **Create & float in Shared Space** | Tap **+** in the Notebook top bar to type a note, then tap **Save & Float** to open beside your virtual screen          |
| **Collapse floating card**         | Tap the **shrink icon** on a floating card to fold it into a bottom-anchored single-line mini pill; tap again to expand |
| **Pin a note to Reality**          | Tap the **pin icon (Pin to Reality)** on a floating note in **Recent**, then pinch while looking at a wall/desk         |
| **Anchor directly in Reality**     | Tap **Reality**, look at any wall or tabletop, **short-press** to type or **long-press** to speak                       |
| **Look to expand (optional)**      | Enable in **Settings → Marks**, then look briefly at a collapsed note dot to expand it silently                         |
| **Show / hide the Notebook**       | **Fist-then-open** hand gesture, **mouse right-click**, or **controller B** while in Reality                            |
| **Call to locate a room note**     | Tap any anchored room note in **Recent** to pulse it with a 3D halo ripple and gentle 3D spatial chime                  |

***

## For Developers & Building

### Engineering Highlights

- Built on **PICO Spatial SDK 6.3.4** (Android / Kotlin + Jetpack Compose SpatialUI)
- **Shared Space & Full Space synergy**: `DefaultWindowContainer` Notebook + tagged collapsible `PinnedMarkWindow` instances (`enableMaterialBackground = false` transparent glass base + right-hand relative `Placement`), synced live with Full Space `Stage` (`StageStyle.Mixed`)
- **Cleanly modular spatial pipeline**: `SurfaceTracker` + `WorldAnchorTracker` for drift-resistant surface anchoring, `SurfaceProxyPool` for surface hit proxies, pure-Kotlin `MarkDisplayState` + `GazeBloomTracker` for calm expand/collapse and dwell hysteresis, and `LocateRippleEffect` for the on-demand 3D locate halo (`locate_ripple.usdz`)
- **Dynamic tabletop tilt & 3D spatial audio**: Computes tabletop 32° lift from measured physical card height to prevent desk clipping; `ObjectAudioComponent` emits a real 3D positional chime from the target mark's `Entity` only when explicitly located
- **Cohesive visual system & reuse**: 3-layer Display P3 frosted-glass launcher icon (`icon_3d_layer_0~2` + SDFs), unified frosted-aqua theme (`ImpressionTheme`), built-in diagnostics export, and developer reuse guide in [EXTENDING.md](docs/EXTENDING.md)

### Requirements

| Item                      | Version                              |
| ------------------------- | ------------------------------------ |
| Android Studio            | 2025.1.x                             |
| PICO Spatial Plugin       | 6.1.1                                |
| PICO Spatial SDK          | 6.3.4 (`spatialBom`)                 |
| PICO Space Pro / Emulator | 6.3.x                                |
| JDK                       | 17 (Gradle); Java 11 bytecode target |
| minSdk / targetSdk        | 35 / 35                              |

### Build & Test

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install and run directly from Android Studio on a PICO Space Pro or Emulator.

### Project Layout

```text
app/            Application module (Compose SpatialUI, multi-window synergy, Stage ECS, WorldAnchor & Plane tracking)
design/         Layered 3D app icon artwork & procedural 3D locate ripple source
docs/           Screenshots, privacy statement, extending guide & third-party notices
gradle/         Version catalog and Gradle wrapper
```

***

## License & Contributing

- Licensed under the [Apache License 2.0](LICENSE).
- Third-party components and PICO SDK notices are listed in [THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md).
- Contributions are welcome! [Open an issue](https://github.com/qingning0505/Impression/issues) or submit a [pull request](https://github.com/qingning0505/Impression/pulls). See [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines.

## Co-Creation

> **[Join as a co-creator](CONTRIBUTING.md)**

Co-built by **QingNing** and **Gemini**, with all designs and changes human-reviewed and verified on physical PICO devices. The app itself runs locally without bundled LLM features; optional speech-to-text uses PICO's online speech service.
