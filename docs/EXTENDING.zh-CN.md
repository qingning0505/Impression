# 二次开发与空间模块复用指南

[English](EXTENDING.md) | 简体中文

「印象（Impression）」基于 **Apache License 2.0** 开源，所有核心空间能力均按「纯逻辑状态机 + SpatialUI / ECS 宿主」分层解耦，方便其他 PICO Spatial SDK 开发者直接阅读、修改或抽离复用。

---

## 一、核心模块地图

| 模块 / 文件 | 职责与可复用价值 |
| :--- | :--- |
| `Main.kt` + `content/PinnedMarkWindow.kt` | **共享空间多窗口协同范式**：在 `SpatialAppScope` 中注册带 `tag` 的独立 `WindowContainer`（自动隐藏标题栏 + 相对主窗右侧自动排布 + 双向生命周期追踪 `PinnedWindowsState`）。 |
| `stage/SpatialMath.kt` + `stage/SurfaceTracker.kt` + `stage/WorldAnchorTracker.kt` | **防漂移真实表面锚定栈**：五级容错位姿解算（`WorldAnchor` → 平面局部坐标 → 旧版平面 UV → 世界坐标），内置 15 mm 深度死区滤波、平面 OBB 90° 主轴锁，以及水平桌面 32° 舒适倾角解算（`resolvePanelDisplayPose`）。 |
| `stage/SpatialAnchorPool.kt` + `design/assets/3d-anchors/` | **轻量 OpenUSD 3D 实体池**：通过 `Entity.loadSuspend("asset://models/...")` 一次性加载低面数 USDZ 模板，借助 `Entity.clone` 与共享 PBR 材质在 90 fps 下稳定渲染多枚 3D 露珠锚点与静默 3D 寻回涟漪环。 |
| `stage/GazeBloomTracker.kt` | **无打扰目光轻停唤醒状态机**：纯 Kotlin 数学实现（零 Android 依赖、完整 JUnit 覆盖），区分进入锥角（8.1°）与阅读滞回锥角（13.1°），支持手动收起冷却保护。 |
| `stage/HandGestureDetector.kt` | **「握拳再放开」自然呼出检测器**：基于指尖/指根相对掌心的比例判定，抗单帧追踪抖动，可独立复用于任意空间应用的无按钮菜单呼出。 |
| `data/Mark.kt` + `data/MarkStore.kt` | **离线原子持久化层**：单线程序列化协程队列 + `.new` `fsync` 原子替换 + `.corrupt` 损坏备份恢复，不阻塞 VR 渲染线程。 |

---

## 二、5 分钟扩展实战示例

### 1. 新增一种静默时效档位
在 `app/src/main/java/com/qingning/impression/data/Mark.kt` 中修改 `SILENT_TIMER_PRESETS_MILLIS`，并在 `content/PinnedMarkWindow.kt` 的 `silentTimerPresetLabelRes` 及 `strings.xml` 中补充对应文案即可，全空间卡片与共享空间小窗自动同步。

### 2. 替换或定制 3D 锚点模型
1. 原始 MeshSpec 参数文件与多格式产物（`.usd` / `.usdz` / `.glb` / `.receipt.json`）均保存在 `design/assets/3d-anchors/`。
2. 约定坐标系：米制、Y-up 右手系、原点 `[0, 0, 0]` 紧贴表面接触面、几何体沿 `+Z` 朝表面法线外侧生长。
3. 替换 `app/src/main/assets/models/dewdrop_anchor.usdz` 后，`SpatialAnchorPool` 会自动完成加载、按子网格名绑定共享材质并贴合所有墙面与桌面。

### 3. 在你自己的项目中复用多窗口钉出模式
直接参考 `Main.kt` 中 `PINNED_MARK_WINDOW_ID` 的 DSL 声明与 `PinnedMarkWindow.kt`：
- 通过 `navigator.openWindowContainer(id, tag = itemId, bundle = ...)` 为每个数据条目创建/聚焦唯一窗口实例；
- 在窗口内部用 `DisposableEffect(itemId)` 维护进程内活跃集合，并在源数据被删除或完成时调用 `navigator.closeWindowContainer()` 自动收尾。

---

## 三、运行全套单元验证

所有核心数学与状态机（表面防抖、桌面倾角、目光唤醒、手势识别、多窗状态、静默时效与持久化容错）均可在主机端秒级运行：

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
