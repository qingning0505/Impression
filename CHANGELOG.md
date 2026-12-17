# Changelog / 更新日志

All notable changes to **Impression (印象)** are documented in this file.

---

## [v1.2.0] - 2026-12-17

### 简体中文

#### 核心体验升级（Shared-Space-First 双空间协同）
- **共享空间直接新建与悬浮便签**：在「印记册」右上角新增 **「+」图标按钮**（位于「真实空间」右侧），无需离开共享空间即可打字或语音记录，一键 **「保存并悬浮」** 在虚拟显示器旁展开独立透明浮窗，全程不打断办公工作流。
- **共享浮窗与真实空间卡片完全统一**：共享空间浮窗复用与独占空间完全一致的 `MarkCard` 尺寸、排版、外观同步、原地编辑与 420ms 水蓝粒子消散动效；点缩小图标即可弹簧收折为 64dp 毛玻璃圆点，窗口关闭由 PICO 系统标题栏原生承接。
- **双空间无缝互通**：浮窗记号支持在「最近」列表一键 **「贴到真实空间」** 切入混合现实并锚定到物理墙面或桌面，未放置浮窗不会堆叠在原点 `(0, 0, 0)`；进出全空间时共享浮窗自动收隐与原样恢复。
- **聚焦与克制**：精简冗余的静默计时、装饰性 3D 露珠与「经典」提示音，保留 4 款辨识度更高的 3D 方位提示音（柔弦默认 / 空谷 / 清铃 / 清鸣）及按需触发的 3D 寻回光波涟漪。

#### 稳定性、交互与性能修复
- **真实空间体验**：水平桌面 32° 微倾按卡片实测物理高度动态抬升，防止长文本穿模；支持目光轻停无声展开（Gaze-Bloom）与移开自动收起。
- **资源与生命周期安全**：为共享 3D 材质与 `AudioResource` 显式调用 `toGlobal()` / `close()`；`StageController.dispose()` 完整释放实体与临时位图；妥善处理 `OpenStageResult` 拒绝与异常回滚；防止全空间内误开共享浮窗。
- **语音与存储健壮性**：`AsrEngine` 按会话 ID 过滤迟到回调，杜绝跨会话串音；浮窗原地编辑写入失败时给出行内提示而不丢失内容；移除未上线前遗留的兼容性代码，简化为清晰四级空间位姿回退栈。
- **渲染与 CI 优化**：每帧复用热路径集合、跳过空闲帧冗余 `TransformComponent` 写入、`SettingsStore` 整型状态消除装箱；GitHub Actions 仅在 push 后的独立发布任务授予 `contents: write` 权限。

### English

#### Shared-Space-First Workflow
- **Create & float notes in Shared Space**: Added a **`+` IconButton** to the right of **Real Space** in the Notebook top bar. Type or tap-to-dictate directly in Shared Space and choose **Save & Float** to open an independent translucent note card right beside your virtual monitor without leaving your workflow.
- **Unified `MarkCard` across both spaces**: `PinnedMarkWindow` now shares the exact same `MarkCard` sizing, typography, live Appearance sync, in-place editing, 420ms aqua particle dissolve, and spring collapse to a 64dp frosted circle—relying on native PICO OS window chrome for closing.
- **Seamless two-space promotion**: Floating notes (`SurfaceKind.WINDOW`) stay excluded from Full Space until promoted in one tap via **Place in real space** onto a physical wall or desk. Pinned floating windows automatically hide when entering Full Space and restore cleanly on exit.
- **Focused, calm scope**: Removed redundant silent timers, decorative 3D dewdrop meshes, and the `Classic` chime, keeping 4 distinct spatial chimes (`Warm` default / `Echo` / `Bell` / `Rise`) and the on-demand 3D locate halo ripple.

#### Reliability, Interaction & Performance Fixes
- **Ergonomic Real Space reading**: Dynamically computes tabletop 32° tilt lift from measured physical card height to prevent desk clipping, alongside hands-free Gaze-Bloom expand/collapse.
- **Lifecycle & resource safety**: Pinned shared 3D `Material` and `AudioResource` via `toGlobal()` with explicit disposal; released `StageController` entities and temporary `Bitmap` on dispose; handled `OpenStageResult` rejections/errors cleanly; prevented pinned windows from leaking into Full Space.
- **Speech & state hardening**: Filtered stale ASR callbacks by session ID; surfaced inline edit-save errors in floating windows; stripped pre-release compatibility shims for a clean 4-tier spatial pose fallback stack.
- **Frame & CI hygiene**: Reused per-frame collections, skipped idle `TransformComponent` writes, switched integer settings to `mutableIntStateOf`, and scoped `contents: write` to the push-only release job in CI.

---

## [v1.1.0] - 2026-12-13

- Initial pre-release with Full Space Mixed Reality surface anchoring (`WorldAnchor` + plane stabilization + 15 mm depth deadband), Gaze-Pinch / controller / mouse / optional voice input, fist-then-open Notebook summon, 3D spatial locate audio, live Appearance customization, 3-layer Display P3 spatial launcher icon, full EN/ZH localization, and automated signed release CI.
