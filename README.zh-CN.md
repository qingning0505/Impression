# 印象（Impression）

[English](README.md) | 简体中文

> 让记忆，留在它发生的空间。

## 应用简介

印象是一款顺应真实空间秩序的 PICO 混合现实笔记应用。在共享空间的「印记册」中整理与回顾思绪；进入全空间后，通过眼手交互、手柄射线或鼠标点击，把文字与语音记号直接锚定在墙面、桌面、地面和天花板上——让每一条提醒自然停留在它真正发生的地方。

语音转文字为可选能力，仅在启用语音功能时按需请求麦克风权限（依赖 PICO 在线语音服务）；所有记号数据仅保存在本机。

## 内容标签

`空间笔记` `混合现实` `效率工具` `个人备忘` `本地存储`

## 特性标签

`眼手交互` `手柄射线` `鼠标指针` `世界锚点` `平面吸附` `语音转文字` `可调毛玻璃` `共享空间与全空间`

## 核心特性

- **PICO Spatial SDK 6.2.8**：共享空间「印记册」与全空间 Stage 复用同一个主窗口（`minimizeWindowContainer` / `restoreWindowContainer` + `tag` 防重复），支持系统关闭同步与「进入空间时自动收起印记册」开关
- **顺应物理直觉的全模态交互**：眼手捏合（Gaze-Pinch）、手柄射线扳机与鼠标左键均可创建记号；**手势握拳再放开**、**鼠标右键**或**手柄 B 键**随时呼出/收起主界面，画面纯净无多余浮钮
- **稳固的空间锚定**：结合 `WorldAnchor`（视野重置不漂移）与平面主轴锁 + 15 mm 深度死区抑制，有效解决墙面记号 90° 偶发旋转与前后微抖问题
- **丝滑空间卡片体验**：弹簧展开/收起动效、字号与每行字数实时无闪烁自适应缩放（无需滚动），在「最近」中点按记号进入空间自动以水漾蓝脉冲高亮定位目标卡片
- **统一外观与最小权限**：在「设置 → 外观」一屏分组卡片实时预览材质、字号与每行字数；进入全空间仅需空间数据与视线追踪，手部追踪与麦克风均为可选，授权麦克风后无需重启立即生效
- **内置空间诊断导出**：设置页「反馈与日志」一键导出或复制平面/锚点/重定位与输入诊断日志，便于真机排查
- **Pantone 2027「A Place in Space」全套视觉语言**：从三层居中立体空间图标（`icon_3d_layer_0~2` + SDF）到主界面交互主题色（`ImpressionTheme`：水漾蓝、对流层蓝灰、银河蓝、宇宙天蓝）内外统一
- 修复记录与待办：[docs/BACKLOG.zh-CN.md](docs/BACKLOG.zh-CN.md)

## 环境要求

| 项                            | 版本                          |
| ---------------------------- | --------------------------- |
| Android Studio               | 2025.1.x                    |
| PICO Spatial Plugin          | 6.1.1                       |
| PICO Spatial SDK             | 6.2.8（`spatialBom`）         |
| PICO OS 模拟器 / Spatial Editor | 6.2.x                       |
| JDK                          | 17（运行 Gradle）；字节码目标 Java 11 |
| minSdk / targetSdk           | 35 / 35                     |

模拟器和 Spatial Editor 应与 SDK 保持同一 6.2 版本线。

## 构建

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。也可以在 Android Studio 中选择 PICO OS 6.2 模拟器或真机直接运行。

## 项目结构

```text
app/            应用模块（Compose SpatialUI、Stage ECS、WorldAnchor 与平面追踪）
design/         三层 3D 应用图标设计稿与预览
gradle/         版本目录与 Wrapper
```

## 许可证

本项目使用 [Apache License 2.0](LICENSE)。

第三方组件与 PICO SDK 的声明见 [THIRD_PARTY_NOTICES.zh-CN.md](THIRD_PARTY_NOTICES.zh-CN.md)。

## 参与贡献

欢迎帮助改进印象！你可以[提交 Issue](https://github.com/qingning0505/Impression/issues) 报告错误或建议功能，也可以[提交 Pull request](https://github.com/qingning0505/Impression/pulls) 改进代码或文档。

详见 [CONTRIBUTING.zh-CN.md](CONTRIBUTING.zh-CN.md)。

## 共创与 AI 署名

本项目由 **清宁（QingNing）** 与 **Gemini**（基于 Antigravity）以双子星共创方式协作完成，涵盖空间交互架构、SpatialUI 界面与主题规范、Pantone 2027 三层空间图标设计、空间锚点诊断及文档编写；所有改动均由项目作者审阅并在 PICO 真机上验收。应用本体不含大语言模型功能，全部数据本地保存，语音转文字使用 PICO 在线语音服务。
