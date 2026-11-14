# 印象（Impression）

[English](README.md) | 简体中文

印象是一款 PICO 空间应用：共享空间里有一个印记册窗口，进入全空间后同一份列表会被钉在检测到的墙面、桌面和地面上。

## 当前状态

- PICO Spatial SDK 6.2.8，共享空间窗口 + 全空间 Stage
- 默认使用官方眼动追踪与 Gaze-Pinch，在检测到的平面（mesh 拟合几何）留下记号
- 文字与语音记号，全部存本机；手柄创建仅保留扳机
- 修复记录与待办：[docs/BACKLOG.zh-CN.md](docs/BACKLOG.zh-CN.md)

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
