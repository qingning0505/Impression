# 印象（Impression）

[English](README.md) | 简体中文

> **一句话简介**：把下一步留在真实空间中它发生的位置。

## 应用简介

印象是一款注重自然空间秩序的 PICO 混合现实笔记应用。共享空间中的印记册用于回顾和管理内容；进入全空间后，可以通过眼手交互或手柄射线，把文字与语音记号留在检测到的墙面、桌面、地面和天花板上。记号在创建时朝向用户，之后保持固定，所有内容仅保存在本机。

语音转文字使用 PICO 在线语音服务，需要网络连接；识别出的记号保存在本机。

## 内容标签

`空间笔记` `混合现实` `效率工具` `个人备忘` `本地存储`

## 特性标签

`眼手交互` `手柄射线` `平面吸附` `语音转文字` `可调毛玻璃` `共享空间与全空间`

## 当前状态

- PICO Spatial SDK 6.2.8，共享空间窗口 + 全空间 Stage
- 默认使用官方眼动追踪与 Gaze-Pinch，也支持控制器 `RayBasedPinch`
- 记号使用创建时姿态，提供 Regular / Thin / Thick / Thickest 面板材质设置
- 文字与语音记号全部存本机；创建仅使用扳机，A 键不承担创建
- 「最近」页按进行中 / 已完成分组，标题下显示统计，每条记号标注文字或语音、贴在表面或空中，并支持一键清除已完成（有确认）
- 设置页的「关于」提供使用步骤说明；材质选项改为中文标签（标准 / 轻薄 / 厚实 / 最厚）；字号与标题统一使用 SpatialUI 排版层级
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

## 大模型使用声明

本项目的设计、代码及文档开发使用过大语言模型辅助，内容由项目贡献者负责审阅和验证。应用不包含大语言模型功能；语音转文字使用 PICO 在线服务。