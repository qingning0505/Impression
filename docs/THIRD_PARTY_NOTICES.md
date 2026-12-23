# Third-Party Notices

English | [简体中文](THIRD_PARTY_NOTICES.zh-CN.md)

This file lists the third-party components used by Impression and their licenses. Update it whenever dependencies change and before every release.

## Components distributed with the app

| Component                               | License                                                                                          | Notes                                                                                             |
| --------------------------------------- | ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------- |
| PICO Spatial SDK (`com.pico.spatial.*`) | [PICO SDK License Terms](https://developer-cn.picoxr.com/document/distribute/sdk-license-terms/) | Runtime dependency; the SDK contains third-party open-source components whose licenses also apply |
| PICO PPS Speech Service SDK             | [PICO SDK License Terms](https://developer-cn.picoxr.com/document/distribute/sdk-license-terms/) | Online speech recognition; also see the files supplied with the SDK                               |
| AndroidX Annotation                     | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)                                |                                                                                                   |
| Kotlin Standard Library                 | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)                                |                                                                                                   |

## Test-only components (not distributed)

| Component                                                | License                                                                  |
| -------------------------------------------------------- | ------------------------------------------------------------------------ |
| JUnit 4                                                  | [Eclipse Public License 1.0](https://www.eclipse.org/legal/epl-v10.html) |
| Android JSON (`com.vaadin.external.google:android-json`) | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)        |

## Open-source components inside the PICO SDK

The PICO Spatial SDK and Spatial UI binaries may contain third-party open-source components. See the official notices:

- [Open Source Software Notices for PICO Spatial SDK](https://developer-cn.picoxr.com/document/spatial-sdk/open-source-software-notices-for-pico-spatial-sdk/)
- [Open Source Software Notices for Spatial UI](https://developer-cn.picoxr.com/document/spatial-sdk/open-source-software-notices-for-spatial-ui/)

The current notices cover:

| License      | Components                                                  |
| ------------ | ----------------------------------------------------------- |
| CC-BY-4.0    | glTF-Sample-Models                                          |
| BSD-3-Clause | protobuf-java, protobuf-javalite                            |
| Apache-2.0   | AndroidX libraries, gson, and more than 30 other components |

When shipping an APK, retain these notices for at least the components actually packaged. Because PICO distributes the SDK as opaque AARs, the safest approach is to ship both notices in full. Section 3 of the PICO SDK License Terms also requires stating PICO's rights in the application.

## In-app display

The app includes a third-party notices page under **Settings → Licenses**. It currently lists only selected direct dependencies and is not a complete license inventory. Before release, review transitive dependencies and provide all applicable notices; build-time tools can help collect them.
