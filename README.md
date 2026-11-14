# Impression

English | [简体中文](README.zh-CN.md)

Impression ("印象") is a PICO Spatial application for leaving markers on real-world surfaces. A notebook lives in Shared Space and a full-space Stage pins the same list of traces to detected walls, tables and floors.

## Status

- PICO Spatial SDK 6.2.8, Shared Space window + full-space Stage
- Place traces on detected planes (mesh-fitted geometry) with official eye tracking and Gaze-Pinch by default
- Text and voice traces, stored locally; controller creation uses the trigger only
- Fix log and remaining work: [docs/BACKLOG.zh-CN.md](docs/BACKLOG.zh-CN.md)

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
