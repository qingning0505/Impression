# Changelog / 更新日志

All notable changes to **Impression (印象)** are documented in this file.

---

## [v1.2.1] - 2026-12-24

### 简体中文

#### 关于页、开源许可与文案打磨
- **全新改版「关于」与「开源许可」页**：关于页升级为 64dp 圆形图标、细分割线与标题栏对齐的悬浮胶囊按钮（支持凝视/射线水蓝悬浮过渡），并加入连点图标 5 次触发的静默水蓝涟漪与方位音彩蛋；开源许可页精简为两段式布局，补充 PICO SDK 许可条款与 AndroidX Apache 2.0 外链，页脚行内链接直达仓库《第三方软件声明》。
- **统一双语空间术语**：全应用及文档统一使用 **现实（Reality）** 与 **共享空间（Shared Space）** 表达，完善双语界面提示、隐私声明与贡献指南。

#### 稳定性、并发与语音修复
- **空间追踪主线程安全**：将平面与世界锚点 SDK 回调统一切回主线程 `Stage` 协程作用域，消除后台线程访问 ECS 坐标转换及退出现实销毁根节点时的并发竞态。
- **注视展开与世界锚点可靠性**：修复「注视自动展开」暂停或无候选时未重置凝视计时导致的恢复后 0ms 误展开；修复 `WorldAnchorTracker.loadAll()` 在挂起清理孤儿锚点期间复用过期快照可能误删新建锚点的问题，并保护停止态下的锚点创建。
- **不可取消清理与语音尾帧保护**：将删除记号、清空已完成与 3D 卡片完成时的世界锚点释放及共享浮窗关闭统一收口进 `NonCancellable`；修复在线语音识别回传空文本最终帧时覆盖已有实时草稿的问题，并补齐对应单元测试。

#### 打包规范、性能优化与代码清理
- **3D 资产不压缩打包**：在 Gradle 中配置 `androidResources.noCompress += listOf("usdz")`，确保 `locate_ripple.usdz` 在 APK 中保持原样存储。
- **热路径优化与废弃代码清理**：`updatePlacementMarker()` 空闲帧跳过 ECS 组件查表与重复开关写入，缓存 128×128 落点圆点像素数组以单次 `Bitmap.setPixels()` 上传；拆清 `InfoPages` / `LicensesPage` / `ChimePreviewPlayer` 职责、合并重复色值与浮窗工具、清理失效的许可单行解析分支、3D 回执绝对路径及空壳 ProGuard 模板。

### English

#### About, Open-Source Licenses & Copy Polish
- **Redesigned About & Licenses pages**: Updated About with a 64dp circular icon, hairline dividers, header-aligned spatial hover pills (`SettingsActionPill`), and a quiet 5-tap aqua ripple + chime easter egg; simplified Licenses into a two-section layout with `FlowRow` external link pills, PICO SDK license terms & AndroidX Apache 2.0 links, and an inline footer link to Third-Party Notices.
- **Unified spatial terminology**: Standardized **Reality** and **Shared Space** across EN/ZH UI copy, privacy statements, README, and developer docs.

#### Reliability, Concurrency & Voice Fixes
- **Main-thread ECS safety**: Dispatched plane and world anchor SDK callbacks onto the main-thread `Stage` scope to eliminate off-thread ECS coordinate conversions and teardown races against `worldRoot`.
- **Gaze-Bloom & WorldAnchor fixes**: Reset pending gaze-dwell timers whenever Look-to-Expand pauses or has no candidates so resuming never triggers a 0ms false bloom; partitioned `WorldAnchorTracker.loadAll()` synchronously before suspending orphan deletion and guarded stopped `createForMark()`.
- **Non-cancellable cleanup & ASR safety**: Kept `WorldAnchor` release and floating-window closing inside `NonCancellable` across delete, clear-completed, and 3D completion flows; preserved the latest partial transcript when ASR emits an empty final frame, backed by new unit tests.

#### Packaging, Performance & Cleanup
- **Uncompressed USDZ packaging**: Configured `androidResources.noCompress += listOf("usdz")` so `locate_ripple.usdz` is stored uncompressed in the APK.
- **Hot-path & dead-code cleanup**: Skipped idle ECS lookups/writes in `updatePlacementMarker()`, cached the 128×128 placement dot pixel buffer for single-call `Bitmap.setPixels()`, split `ChimePreviewPlayer` & `LicensesPage` out of `InfoPages.kt`, merged `PanelMaterial.kt` and duplicate UI tokens/helpers, and removed dead license parsing, local receipt paths, and the unused ProGuard template.

---

## [v1.2.0] - 2026-12-17

### 简体中文

#### 共享空间优先与双空间协同
- **共享空间直接新建与独立浮窗**：在「印记册」右上角（「现实」右侧）新增 **「+」图标按钮**，无需离开共享空间即可快速写下文字记号，并一键 **「保存并悬浮」** 在虚拟显示器旁展开独立透明浮窗，全程不打断办公工作流。
- **同款展开卡片 + 弹簧收折迷你胶囊**：共享空间浮窗展开态复用与现实卡片一致的 `MarkCard` 排版、字号、卡片宽度、原地编辑与 420ms 水蓝粒子消散动效；点缩小图标以弹簧动效一键收折为紧贴窗口底栏的单行透明迷你胶囊（宽度与外观设置同步，超长文本自动省略），窗口关闭由 PICO 系统标题栏原生承接。
- **双空间无缝互通**：浮窗记号支持在「最近」一键 **「贴到现实」** 切入混合现实并锚定到物理墙面或桌面，未放置浮窗不会出现在现实中；进出现实时共享浮窗自动收隐与原样恢复。

#### 现实锚定与交互升级
- **桌面 32° 动态舒适微倾**：水平桌面卡片自动以 32° 面向人眼，并按卡片实测物理高度动态抬升防止穿模。
- **可选注视自动展开**：在「设置 → 记号」中开启后（默认关闭），注视收起的记号圆点片刻即可无声展开，移开自动收起。
- **按需 3D 光波涟漪与方位提示音**：在「最近」主动点按房间记号寻回时，原位同步亮起脉冲光晕、扩散 3D 光波涟漪并播放真实 3D 方位提示音（提供柔弦默认 / 空谷 / 清铃 / 清鸣 4 款音效）。
- **原地编辑与完成消散**：卡片支持原地更新文案（光标自动位于文末，保留空间锚点），勾选完成触发水蓝粒子静默消散。

#### 稳定性与性能优化
- 修复共享 3D 材质与 `AudioResource` 生命周期管理、`StageController.dispose()` 实体与临时位图释放、`OpenStageResult` 异常处理及独占空间内防误开共享浮窗。
- 为语音引擎增加会话 ID 过滤以隔离迟到回调；浮窗原地编辑写入失败时给出行内提示而不丢失内容。
- 复用每帧热路径集合并跳过空闲帧冗余位姿写入，`SettingsStore` 整型状态消除装箱；GitHub Actions 仅在 push 后的独立发布任务授予 `contents: write` 权限。

### English

#### Shared-Space-First & Dual-Space Synergy
- **Quick capture & floating windows in Shared Space**: Added a **`+` IconButton** to the right of **Reality** in the Notebook top bar. Jot down a text note without leaving Shared Space and choose **Save & Float** to open an independent translucent floating card beside your virtual monitor.
- **Unified expanded card + spring-folded mini pill**: Floating cards share the exact expanded `MarkCard` layout, Appearance width/font sync, in-place editing, and 420ms aqua particle dissolve as Reality cards; tapping shrink folds the floating card with a spring transition into a single-line translucent mini pill anchored flush above the system caption bar (matching Appearance width with ellipsis overflow), while native PICO OS chrome handles closing.
- **Seamless cross-space promotion**: Promote any floating note onto a physical wall or desk in one tap via **Pin to Reality**; unplaced floating notes stay hidden while in Reality, and open floating windows automatically hide on entering Reality and restore on exit.

#### Reality Anchoring & Interaction Upgrades
- **Height-aware 32° tabletop tilt**: Horizontal desk cards tilt 32° toward the viewer with lift computed dynamically from measured card height to prevent desk clipping.
- **Optional Look-to-Expand**: Disabled by default and toggleable in **Settings → Marks**; look briefly at a collapsed room note circle to expand it silently and look away to fold it back.
- **On-demand 3D locate halo & spatial chimes**: Tapping a room note in **Recent** triggers an aqua pulse, an expanding 3D halo ripple, and a directional 3D chime (`Warm` default / `Echo` / `Bell` / `Rise`).
- **In-place editing & particle dissolve**: Edit anchored notes in place with the cursor positioned at the end of text without losing world anchors, paired with a quiet aqua particle dissolve upon completion.

#### Reliability & Performance
- Pinned shared 3D `Material` and `AudioResource` with `toGlobal()` / explicit disposal, released all Stage entities and temporary `Bitmap` on dispose, handled `OpenStageResult` rejections/errors cleanly, and kept floating windows out of Full Space.
- Filtered stale ASR callbacks by session ID and surfaced inline save-failure feedback when editing floating notes.
- Reused per-frame collections, skipped idle transform writes, switched integer settings to `mutableIntStateOf`, and scoped CI `contents: write` to the push-only release job.

---

## [v1.1.0] - 2026-12-13

- Initial pre-release with Full Space Mixed Reality surface anchoring (`WorldAnchor` + plane stabilization + 15 mm depth deadband), Gaze-Pinch / controller / mouse / optional voice input, fist-then-open Notebook summon, 3D spatial locate audio, live Appearance customization, 3-layer Display P3 spatial launcher icon, full EN/ZH localization, and automated signed release CI.
