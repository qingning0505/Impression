# Impression

English | [简体中文](README.zh-CN.md)

> **Leave memory where it lives.**

![Impression — Leave memory where it lives](docs/images/hero.jpg)

***

## Why Impression?

Everyone knows that frustrating moment:

- You get interrupted mid-task—a quick message, a tap on the shoulder, a walk to refill your glass—and when you sit back down, **your train of thought is gone**. Figuring out where you left off often takes longer than the interruption itself.
- You tell yourself *"grab the keys before heading out"*, *"water the plant on Wednesday"*, or *"the spare cable is in the second drawer"*—and forget the moment you turn around.
- Phone notes live buried behind a locked screen. **You have to remember to open the app before it can ever remind you.**

**Impression puts your reminders back into the physical world.**\
Instead of hiding everything inside a flat list, you anchor short text or voice notes directly onto the desk, wall, or doorway where they belong. Walk back, look up, and your thought is right where you left it—ready for you to pick up without missing a beat.

***

## What You Can Do With Impression

- **Recover your flow silently across Shared & Full Space**\
  Pin any active note as a **floating translucent window** right beside your browser or docs in Shared Space, or anchor progress right above your real desk. No popups, no rings—one glance reconnects your train of thought immediately.
- **Replace noisy alarms with quiet visual light**\
  Attach a note beside your teapot (*"Steep herbal tea for 3 minutes"*) with an optional quiet timer (`3m / 15m / 1h`). Impression **never chimes unsolicited**—instead, a hairline aqua trace softens into a warm amber aura when ready, waiting quietly until you look back.
- **Capture and refine thoughts without breaking focus**\
  Look at any wall or tabletop—short-press to type, or long-press to speak and release. Tap edit anytime to update wording or silent timing right in place without losing your anchor.
- **Silent until you call for it**\
  Browse active and completed notes in the Shared Space Notebook. Tap any active note to step into Full Space—only when you actively ask does the card pulse with an aqua glow, expand a **3D spatial halo ripple**, and answer with a gentle 3D spatial chime from its corner of the room.

***

## Key Experience Highlights

- **3D Crystal Dewdrop anchors & ergonomic tabletop tilt**: Pins cleanly onto walls, desks, floors, and ceilings and stays put across view recentering. Collapsed notes rest as sculptural **3D translucent aqua crystal anchors** so your room stays uncluttered, while expanded tabletop notes lift smoothly at an ergonomic **32° tilt** above their 3D pedestal for effortless reading.
- **Zero-interruption Gaze-Bloom & multi-window synergy**: Pin one or more notes as independent auto-hiding floating windows in Shared Space with real-time sync. In Full Space, **Gaze-Bloom** silently unfolds a collapsed 3D anchor when your eyes rest on it briefly and folds it back when you look away—alongside **Gaze-Pinch**, **controller ray**, **mouse**, and **fist-then-open / right-click / controller B** Notebook summon.
- **Thoughtful motion & live appearance controls**: Enjoy spring expand/collapse transitions, in-place editing, silent amber time-patina glows, and a calm particle dissolve on completion. Adjust frosted-glass thickness, font size, and card width in **Settings → Appearance** with instant sync across your room and pinned windows.
- **Privacy stays on your device**: No accounts, no custom backend servers. All notes and preferences stay strictly local. Eye tracking, hand tracking, and spatial data (including raw camera images) are processed in real time on-device by PICO OS; Impression has no access to raw images. Speech-to-text is optional and requests microphone permission only when enabled (powered by PICO's online speech service). See [Privacy Statement](docs/PRIVACY.md).

***

## Screenshots

| Steady Real-World Surface Anchoring | 3D Spatial Audio & Pulse Locate |
| :---: | :---: |
| ![Steady Real-World Surface Anchoring](docs/images/surface-anchoring.jpg) | ![3D Spatial Audio & Pulse Locate](docs/images/spatial-locate.jpg) |
| **Shared Space Notebook Overview** | **Real-Time Appearance & Material Sync** |
| ![Shared Space Notebook Overview](docs/images/notebook-overview.jpg) | ![Real-Time Appearance & Material Sync](docs/images/live-appearance.jpg) |

***

## Quick Start

| Action                         | How to do it                                                                                                   |
| ------------------------------ | -------------------------------------------------------------------------------------------------------------- |
| **Enter Full Space**           | Tap **Enter Space** at the top-right of the Notebook                                                           |
| **Pin a Shared-Space window**  | Tap the **pin-window** button on any active note in **Recent** to float it beside your other apps              |
| **Create / edit a text note**  | Look at any wall or desk, **short-press** to type (with optional quiet glow timer); tap **Edit** to update in place |
| **Create a voice note**        | Enable voice in **Settings → Marks**, look at a surface, **long-press** to speak, and release                  |
| **Gaze-Bloom silently**        | Rest your gaze briefly on a collapsed **3D dewdrop anchor** to bloom it without hands or sound                 |
| **Show / hide the Notebook**   | **Fist-then-open** hand gesture, **mouse right-click**, or **controller B**                                    |
| **Call to locate a note**      | Tap any active note in **Recent** to pulse it with a 3D halo ripple and gentle 3D spatial chime                |

***

## For Developers & Building

### Engineering Highlights

- Built on **PICO Spatial SDK 6.3.4** (Android / Kotlin + Jetpack Compose SpatialUI)
- Multi-window Shared Space (`DefaultWindowContainer` Notebook + tagged floating `PinnedMarkWindow` instances) synced live with Full Space `Stage` (`StageStyle.Mixed`)
- Procedural OpenUSD low-poly **3D Crystal Dewdrop anchors** & **3D silent locate ripples** (`dewdrop_anchor.usdz` / `locate_ripple.usdz`), ergonomic 32° tabletop tilt math, and pure-Kotlin `GazeBloomTracker`
- `WorldAnchor` persistence paired with plane axis locking and depth-jitter deadband filtering to prevent recenter drift and 90° plane refit flips
- User-initiated 3D spatial audio chime (`ObjectAudioComponent`) emitted directly from the target mark's `Entity` only when explicitly located
- 3-layer Display P3 frosted-glass launcher icon (`icon_3d_layer_0~2` + SDFs) and unified frosted-aqua / warm-amber theme (`ImpressionTheme`)
- Built-in **Settings → Feedback & Logs** diagnostics export; developer reuse guide in [Extending Impression](docs/EXTENDING.md)

### Requirements

| Item                                        | Version                              |
| ------------------------------------------- | ------------------------------------ |
| Android Studio                              | 2025.1.x                             |
| PICO Spatial Plugin                         | 6.1.1                                |
| PICO Spatial SDK                            | 6.3.4 (`spatialBom`)                 |
| PICO OS emulator / Spatial Editor / Headset | 6.3.x                                |
| JDK                                         | 17 (Gradle); Java 11 bytecode target |
| minSdk / targetSdk                          | 35 / 35                              |

### Build & Test

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install and run directly from Android Studio on a PICO OS 6.3 headset or emulator.

### Project Layout

```text
app/            Application module (Compose SpatialUI, Stage ECS, WorldAnchor & Plane tracking)
design/         Layered 3D app icon artwork & previews
docs/           Screenshots, privacy statement & third-party notices
gradle/         Version catalog and Gradle wrapper
```

***

## License & Contributing

- Licensed under the [Apache License 2.0](LICENSE).
- Third-party libraries and PICO SDK notices are listed in [THIRD\_PARTY\_NOTICES.md](docs/THIRD_PARTY_NOTICES.md).
- Contributions are welcome! [Open an issue](https://github.com/qingning0505/Impression/issues) or submit a [pull request](https://github.com/qingning0505/Impression/pulls). See [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines.

## Co-Creation

Crafted in collaboration by **QingNing** & **Gemini** (Antigravity). All designs and changes are reviewed and verified on real PICO hardware by the author. The app itself runs locally without bundled LLM features; optional speech-to-text uses PICO's online speech service.
