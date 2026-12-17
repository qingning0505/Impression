# 二次开发与空间模块复用指南

[English](EXTENDING.md) | 简体中文

「印象（Impression）」基于 **Apache License 2.0** 开源，所有核心空间能力均按「纯逻辑状态机 + SpatialUI / ECS 宿主」分层解耦，方便其他 PICO Spatial SDK 开发者直接阅读、修改或抽离复用。

---

## 一、核心模块地图

| 模块 / 文件 | 职责与可复用价值 |
| :--- | :--- |
| `Main.kt` + `content/PinnedMarkWindow.kt` | **共享空间多窗口与卡片复用范式**：在 `SpatialAppScope` 中注册带 `tag` 的独立 `WindowContainer`（透明基底 `enableMaterialBackground = false` + 自动隐藏标题栏 + 相对主窗右侧自动排布 + 双向生命周期追踪 `PinnedWindowsState`），展开态直接复用 `MarkCard`，收折为紧贴系统底栏的单行透明迷你胶囊（宽度与外观设置同步）。 |
| `stage/SpatialMath.kt` + `stage/SurfaceTracker.kt` + `stage/WorldAnchorTracker.kt` | **防漂移真实表面锚定栈**：四级容错位姿解算（`WorldAnchor` → 平面局部坐标 → 表面世界坐标 → 悬空世界坐标），内置 15 mm 深度死区滤波、平面 OBB 90° 主轴锁，以及按卡片实测物理高度动态抬升的水平桌面 32° 舒适倾角解算（`resolvePanelDisplayPose`）。 |
| `stage/SurfaceProxyPool.kt` + `stage/MarkDisplayState.kt` | **可测的舞台交互与显隐协调层**：`SurfaceProxyPool` 复用平面透明代理实体，`MarkDisplayState` 以纯 Kotlin 统一协调远距自动收起、手动覆盖、3 秒寻回高亮与目光唤醒。 |
| `stage/LocateRippleEffect.kt` + `design/assets/3d-anchors/` | **按需 3D 寻回涟漪环**：通过 `Entity.loadSuspend("asset://models/locate_ripple.usdz")` 加载低面数 USDZ 模板，使用 `Material.toGlobal()` 管理跨实体生命周期，并在用户主动寻回时从目标原位平滑扩散 3 秒。 |
| `stage/GazeBloomTracker.kt` | **无打扰目光轻停唤醒状态机**：纯 Kotlin 数学实现（零 Android 依赖、完整 JUnit 覆盖），区分进入锥角（8.1°）与阅读滞回锥角（13.1°），支持手动收起冷却保护。 |
| `stage/HandGestureDetector.kt` | **「握拳再放开」自然呼出检测器**：基于指尖/指根相对掌心的比例判定，抗单帧追踪抖动，可独立复用于任意空间应用的无按钮菜单呼出。 |
| `data/Mark.kt` + `data/MarkStore.kt` | **双空间模型与离线原子持久化层**：以可空 `worldPose: Pose3?` 和 `SurfaceKind.WINDOW` 无缝区分共享空间浮窗与真实空间锚点；单线程序列化协程队列 + `.new` `fsync` 原子替换 + `.corrupt` 损坏备份恢复，不阻塞 VR 渲染线程。 |

---

## 二、5 分钟扩展实战示例

### 1. 在你自己的项目中复用「共享空间浮窗」模式
直接参考 `Main.kt` 中 `PINNED_MARK_WINDOW_ID` 的 DSL 声明与 `PinnedMarkWindow.kt`：
- 将 `enableMaterialBackground = false` 与 `CaptionBarType.AutomaticHide` 组合使用，由 Compose 内层 `MarkCard` 控制毛玻璃背景，窗口关闭交由系统标题栏原生处理；
- 通过 `navigator.openWindowContainer(id, tag = itemId, bundle = ...)` 为每个条目创建/聚焦唯一窗口实例，并在窗口内部用 `DisposableEffect(itemId)` 同步活跃集合；
- 根 `Box` 使用 `fillMaxSize()` + `Alignment.BottomCenter`，确保展开卡片与收起后的 64dp 单行透明迷你胶囊均紧贴系统底部拖拽栏，上方保持全透视且无窗口跳动。

### 2. 替换或定制 3D 寻回涟漪模型
1. 原始 MeshSpec 参数文件与多格式产物（`.usd` / `.usdz` / `.glb` / `.receipt.json`）均保存在 `design/assets/3d-anchors/`。
2. 约定坐标系：米制、Y-up 右手系、原点 `[0, 0, 0]` 位于表面接触平面中心、几何体沿 `+Z`（外法线方向）展开。
3. 替换 `app/src/main/assets/models/locate_ripple.usdz` 后，`LocateRippleEffect` 会自动加载模型、通过 `toGlobal()` 绑定共享材质，并在寻回高亮期间播放扩散动画。

### 3. 复用「共享空间浮窗 → 真实空间锚定」升级流
参考 `data/Mark.kt` 中的 `Mark.createFloating(...)` 与 `Mark.withSpatialPlacement(...)` 以及 `MarkFocus.pendingPlaceMarkId`：
- 浮窗条目保存 `surfaceKind = SurfaceKind.WINDOW` 与 `worldPose = null`，Stage 渲染管线按 `mark.hasSpatialPose` 自动过滤，避免未放置条目堆叠在 `(0, 0, 0)`；
- 用户触发放置时设置 `MarkFocus.requestPlace(id)` 并进入 `Stage`，射线/眼动落点确认后调用 `withSpatialPlacement(...)` 原地升级为世界锚定条目。

---

## 三、运行全套单元验证

所有核心数学与状态机（表面防抖、桌面倾角抬升、目光唤醒、手势识别、显隐协调、ASR 会话防串音、双空间放置流与持久化容错）均可在主机端秒级运行：

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
