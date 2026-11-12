# Impression

English | [简体中文](README.zh-CN.md)

Impression ("印象") is a PICO Spatial application for leaving markers on real-world surfaces. This repository currently contains the project scaffold generated from the PICO Spatial SDK template; the product features have not been implemented yet.

## Status

- PICO Spatial SDK 6.2.8 project scaffold
- Template demo only (`PlanarWindowContainer`), no product features
- Planned: start in Shared Space with a window, switch to Full Space, and place a label on a detected wall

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
