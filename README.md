# Impression

English | [简体中文](README.zh-CN.md)

> **In one sentence**: Leave the next step where it happens in your real space.

## About the app

Impression ("印象") is a PICO mixed-reality notebook designed to respect the natural order of physical space. Review and manage traces in a Shared Space notebook, then use Gaze-Pinch or a controller ray in Full Space to leave text and voice marks on detected walls, tables, floors and ceilings. A mark faces its creator when placed and stays fixed afterward. Everything is stored only on the device.

Speech-to-text uses PICO's online speech service and requires a network connection; resulting marks are stored on the device.

## Content tags

`Spatial notes` `Mixed reality` `Productivity` `Personal reminders` `Local storage`

## Feature tags

`Gaze-Pinch` `Controller ray` `Surface attachment` `Speech to text` `Adjustable glass` `Shared and Full Space`

## Status

- PICO Spatial SDK 6.2.8, Shared Space window + full-space Stage
- Official eye tracking and Gaze-Pinch by default, plus controller `RayBasedPinch`
- Creation-time mark orientation and Regular / Thin / Thick / Thickest panel materials
- Text and voice traces stored locally; creation uses the trigger only, never the A button
- The Recent page groups marks into In progress / Completed, shows counts under the title, labels each mark as text or voice and as attached or in mid-air, and offers a confirmed one-tap "clear completed"
- The About page in Settings includes step-by-step usage; panel material options use localized labels; type sizes and titles follow the SpatialUI typography scale
- Fix log and remaining work (Chinese): [docs/BACKLOG.zh-CN.md](docs/BACKLOG.zh-CN.md)

## Requirements

| Item | Version |
| --- | --- |
| Android Studio | 2025.1.x |
| PICO Spatial Plugin | 6.1.1 |
| PICO Spatial SDK | 6.2.8 (`spatialBom`) |
| PICO OS emulator / Spatial Editor | 6.2.x |
| JDK | 17 (Gradle); Java 11 bytecode target |
| minSdk / targetSdk | 35 / 35 |

Keep the emulator and Spatial Editor on the same 6.2 line as the SDK.

## Build

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Run it from Android Studio on a PICO OS 6.2 emulator or device.

## Project layout

```text
app/            Application module (Compose UI, spatial containers)
editor-asset/   PICO Spatial Editor assets
gradle/         Version catalog and wrapper
```

## License

Licensed under the [Apache License 2.0](LICENSE).

Third-party components and PICO SDK notices are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Commit messages follow Conventional Commits.

## AI Assistance

Large language models have assisted with this project's design, code, and documentation. Contributors remain responsible for reviewing and testing the work. The app does not include an LLM feature; speech recognition uses PICO's online service.