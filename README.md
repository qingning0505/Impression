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

- **Recover your flow after interruptions**\
  Pin a quick status note right above your desk (*"Paused at section 3 — double-check chart figures next"*). When you return, one glance reconnects your train of thought immediately.
- **Anchor reminders to real objects and places**\
  Place *"Drink water every hour"* flat on your desk beside your mug, *"Spare USB-C cable in drawer 2"* by your cabinet, or *"Keys & badge"* near the doorway—reminders appear naturally when you are right there.
- **Capture thoughts without breaking focus**\
  Look at any wall or tabletop—short-press to type, or long-press to speak and release. Your note lands directly on the surface in front of you.
- **Find any note in your room instantly**\
  Browse active and completed notes in the Shared Space Notebook. Tap any active note to step into Full Space—the target card pulses with a soft aqua glow and chimes with 3D spatial audio from its exact spot in your room.

***

## Key Experience Highlights

- **Steady real-world surface attachment**: Pins cleanly onto walls, desks, floors, and ceilings and stays put across view recentering and sessions. Distant notes automatically collapse into minimal frosted-glass dots so your room stays uncluttered, expanding smoothly when tapped.
- **Natural multi-modal input**: Create notes with **eye-hand Gaze-Pinch**, **controller ray trigger**, or **mouse left-click**. Summon or dismiss the Notebook anytime in Full Space with a **fist-then-open hand gesture**, **mouse right-click**, or **controller B**—no floating clutter buttons.
- **Thoughtful motion & live appearance controls**: Enjoy spring expand/collapse transitions and a subtle particle dissolve when completing a note. Adjust frosted-glass thickness, font size, and card width in **Settings → Appearance** with a flicker-free live preview—every note in your room resizes cleanly in place without scrollbars.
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
| **Create a text note**         | Look at any wall or desk, **short-press** (Gaze-Pinch / controller trigger / mouse left-click), type, and save |
| **Create a voice note**        | Enable voice in **Settings → Marks**, look at a surface, **long-press** to speak, and release                  |
| **Show / hide the Notebook**   | **Fist-then-open** hand gesture, **mouse right-click**, or **controller B**                                    |
| **Locate a note in your room** | Tap any active note in **Recent** to highlight it with 3D spatial audio                                        |

***

## For Developers & Building

### Engineering Highlights

- Built on **PICO Spatial SDK 6.3.4** (Android / Kotlin + Jetpack Compose SpatialUI)
- Shared Space `WindowContainer` + Full Space `Stage` (`StageStyle.Mixed`) sharing one reused Notebook window with bidirectional lifecycle sync
- `WorldAnchor` persistence paired with plane axis locking and depth-jitter deadband filtering to prevent recenter drift and 90° plane refit flips
- True 3D spatial audio chime (`ObjectAudioComponent`) emitted directly from the target mark's `Entity`
- 3-layer Display P3 frosted-glass launcher icon (`icon_3d_layer_0~2` + SDFs) and unified frosted-aqua UI theme (`ImpressionTheme`)
- Built-in **Settings → Feedback & Logs** diagnostics export for real-headset troubleshooting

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
