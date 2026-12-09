# Impression

English | [简体中文](README.zh-CN.md)

> Leave memory where it lives.

## About the app

Impression is a PICO mixed-reality spatial notebook crafted around the natural order of real space. Organize and review traces in a Shared Space notebook, then step into Full Space to anchor text or voice notes directly onto walls, tables, floors, and ceilings — right where you will need them next.

Supports eye-hand Gaze-Pinch, controller ray (`RayBasedPinch`), and mouse input — every modality uses its own natural physical trigger to summon or dismiss the single Notebook window (hand **fist-then-open**, **mouse right-click**, or **controller B**). Speech-to-text is optional (microphone permission is requested only when you enable voice and takes effect immediately without restarting) and uses PICO's online speech service; all marks stay strictly on-device.

## Content tags

`Spatial notes` `Mixed reality` `Productivity` `Personal reminders` `Local storage`

## Feature tags

`Gaze-Pinch` `Controller ray` `Mouse & Pointer` `WorldAnchor stability` `Surface attachment` `Speech to text` `Adjustable glass` `Shared and Full Space`

## Highlights

- **PICO Spatial SDK 6.3.4**: Shared Space window + Full Space Stage sharing ONE reused Notebook window (`minimizeWindowContainer` / `restoreWindowContainer` + tagged reuse), with optional auto-hide on entering Full Space and system close sync.
- **Physical-first multi-modal input**: Gaze-Pinch, controller ray trigger (`RayBasedPinch`), and mouse left-click to anchor marks; **fist-then-open hand gesture**, **mouse right-click**, or **controller B** to summon/dismiss the Notebook.
- **Rock-solid spatial anchoring**: `WorldAnchor` persistence across view recentering combined with plane OBB orientation lock and 15 mm depth deadband to eliminate wall jitter and 90° plane refit flips.
- **Spring mark transitions & focus-locate glow**: Spring expand/collapse animation on spatial marks, live flicker-free resizing without scroll clipping when adjusting font size or characters per line, and an Aqua Splash highlight pulse when tapping a mark in Shared Space to locate it in your room.
- **Privacy-first permissions**: Full Space requires only spatial data and eye tracking; hand tracking and microphone are optional, and granting microphone activates voice immediately without restarting.
- **Built-in spatial diagnostics**: Export or copy recent plane/anchor/recenter/input event logs from **Settings → Feedback & Logs** for rapid real-device troubleshooting.
- **Pantone 2027 "A Place in Space" visual identity**: Unified across both the 3-layer spatial launcher icon (`icon_3d_layer_0~2` + SDFs) and the main UI theme (`ImpressionTheme`: Aqua Splash, Troposphere, Galaxy Blue, Cosmic Sky).
- Fix log and backlog (Chinese): [docs/BACKLOG.zh-CN.md](docs/BACKLOG.zh-CN.md)

## Requirements

| Item                              | Version                              |
| --------------------------------- | ------------------------------------ |
| Android Studio                    | 2025.1.x                             |
| PICO Spatial Plugin               | 6.1.1                                |
| PICO Spatial SDK                  | 6.3.4 (`spatialBom`)                 |
| PICO OS emulator / Spatial Editor | 6.3.x                                |
| JDK                               | 17 (Gradle); Java 11 bytecode target |
| minSdk / targetSdk                | 35 / 35                              |

Keep the emulator and Spatial Editor on the same 6.3 line as the SDK.

## Build

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Run it from Android Studio on a PICO OS 6.3 emulator or headset.

## Project layout

```text
app/            Application module (Compose SpatialUI, Stage ECS, WorldAnchor & Plane tracking)
design/         Layered 3D app icon artwork & previews
gradle/         Version catalog and wrapper
```

## License

Licensed under the [Apache License 2.0](LICENSE).

Third-party components and PICO SDK notices are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Contributing

We'd love your help with Impression! [Open an issue](https://github.com/qingning0505/Impression/issues) to report a bug or suggest a feature, or [send a pull request](https://github.com/qingning0505/Impression/pulls) to improve the code or docs.

See [CONTRIBUTING.md](CONTRIBUTING.md) for details.

## Co-Creation & AI Assistance

Crafted in close human-AI co-creation by **QingNing** & **Gemini** (Antigravity) across spatial interaction architecture, SpatialUI design, 3D layered icon artwork, diagnostics, and documentation. All changes are reviewed and verified on real PICO hardware by the project author. The app itself runs locally without bundled LLM features; optional speech-to-text uses PICO's online speech service.
