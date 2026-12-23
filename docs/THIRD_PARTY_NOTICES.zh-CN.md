# 第三方软件声明

[English](THIRD_PARTY_NOTICES.md) | 简体中文

本文件列出「印象」使用的第三方组件及其许可证。依赖变更或发版前需要同步更新。

## 随应用分发的组件

| 组件                                     | 许可证                                                                                     | 说明                             |
| -------------------------------------- | --------------------------------------------------------------------------------------- | ------------------------------ |
| PICO Spatial SDK（`com.pico.spatial.*`） | [PICO SDK 许可条款](https://developer-cn.picoxr.com/document/distribute/sdk-license-terms/) | 运行时依赖；SDK 内含第三方开源组件，需同时遵守其开源许可 |
| PICO PPS 语音服务 SDK                      | [PICO SDK 许可条款](https://developer-cn.picoxr.com/document/distribute/sdk-license-terms/) | 在线语音识别；具体权利与组件声明同时以 SDK 包内文件为准 |
| AndroidX Annotation                    | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)                       |                                |
| Kotlin Standard Library                | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)                       |                                |

## 仅测试使用（不随应用分发）

| 组件                                                      | 许可证                                                                      |
| ------------------------------------------------------- | ------------------------------------------------------------------------ |
| JUnit 4                                                 | [Eclipse Public License 1.0](https://www.eclipse.org/legal/epl-v10.html) |
| Android JSON（`com.vaadin.external.google:android-json`） | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)        |

## PICO SDK 内含的开源组件

PICO Spatial SDK 与 Spatial UI 的二进制依赖中可能包含第三方开源组件。PICO 官方声明：

- [PICO Spatial SDK 开源软件声明](https://developer-cn.picoxr.com/document/spatial-sdk/open-source-software-notices-for-pico-spatial-sdk/)
- [Spatial UI 开源软件声明](https://developer-cn.picoxr.com/document/spatial-sdk/open-source-software-notices-for-spatial-ui/)

目前版本的声明涵盖：

| 许可证          | 组件                              |
| ------------ | ------------------------------- |
| CC-BY-4.0    | glTF-Sample-Models              |
| BSD-3-Clause | protobuf-java、protobuf-javalite |
| Apache-2.0   | AndroidX 系列、gson 等 30 余个组件      |

发布 APK 时，应至少为实际打包进应用的组件保留上述声明；由于 PICO 以 AAR 形式分发、无法逐项确认，建议将两份声明完整随应用提供。PICO SDK 许可条款第三条还要求在应用中标明 PICO 对 SDK 的权利声明。

## 应用内展示

应用内 **「设置 → 开源许可」** 提供第三方软件声明入口；目前仅列出部分直接依赖，并非完整许可清单。发布前须核对传递依赖并提供适用的完整声明，可使用构建期工具辅助汇总。
