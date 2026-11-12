# 印象（Impression）

[English](README.md) | 简体中文

印象是一款 PICO 空间应用：用户看向现实中的位置，留下一个标记。当前仓库是 PICO Spatial SDK 模板生成的项目骨架，产品功能尚未开始开发。

## 当前状态

- PICO Spatial SDK 6.2.8 项目骨架
- 仅含模板示例（`PlanarWindowContainer`），尚无产品功能
- 规划中：从 Shared Space 窗口启动，切换到 Full Space，在检测到的墙面上创建标签

## 环境要求

| 项 | 版本 |
| --- | --- |
| Android Studio | 2025.1.x |
| PICO Spatial Plugin | 6.1.1 |
| PICO Spatial SDK | 6.2.8（`spatialBom`） |
| PICO OS 模拟器 / Spatial Editor | 6.2.x |
| JDK | 17（运行 Gradle）；字节码目标 Java 11 |
| minSdk / targetSdk | 35 / 35 |

模拟器和 Spatial Editor 应与 SDK 保持同一 6.2 版本线。

## 构建

```bash
./gradlew assembleDebug
```

APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。也可以在 Android Studio 中选择 PICO OS 6.2 模拟器或真机直接运行。

## 项目结构

```text
app/            应用模块（Compose UI 与空间容器）
editor-asset/   PICO Spatial Editor 资源
gradle/         版本目录与 Wrapper
```

## 许可证

本项目使用 [Apache License 2.0](LICENSE)。

第三方组件与 PICO SDK 的声明见 [THIRD_PARTY_NOTICES.zh-CN.md](THIRD_PARTY_NOTICES.zh-CN.md)。

## 参与贡献

见 [CONTRIBUTING.zh-CN.md](CONTRIBUTING.zh-CN.md)。提交信息遵循 Conventional Commits。
