# 印象 · 修复记录与待办

更新：2026-11-14  
范围：记号姿态、眼手交互、手柄输入、注视反馈、PPS 语音转文字及本轮审查发现的问题。

## 1. 用户反馈问题：根因与修复

| 问题 | 根因 | 修复 |
| --- | --- | --- |
| 正面墙记号浮空、背面墙记号嵌入 | 渲染时优先用 `planePose` 和当前用户位置重建姿态，覆盖创建时保存的锚点局部姿态，法线侧与旋转会随用户位置改变 | 优先通过 `localPose + surface.anchorPosition/anchorRotation` 恢复；创建侧保留 6 mm 法线偏移，不再盲目加大偏移 |
| 天花板记号相差 180° | 水平面的上方向由用户相对位置推导 | 墙面固定使用世界 `UP`，水平面固定使用世界 `BACK`；天花板相对旧默认朝向旋转 180° |
| 地板、天花板随用户移动旋转 | `upHintFor(normal, point, cameraPosition)` 每帧依赖用户位置 | 删除用户位置参与的方向推导；旧数据兼容路径也使用固定世界上方向 |
| 默认瞄准不是眼手交互 | 原实现以 HMD `forward` 充当注视射线，并提供固定中心准星 | 接入官方 `EyeTrackingProvider`、`eyePose` 和 `GazePinch`；按官方示例转换到 `worldRoot`，删除头部瞄准及 AimMode 设置 |
| 眼手无法操作记号面板 | 房间指针回调无条件消费抬起事件，面板 `clickable` 收不到完整按下/抬起序列 | 仅墙面代理实体可启动房间 press；仅消费已经在房间开始的 release，其余事件交还 Compose |
| 面板扳机误创建记号 | 原始手柄回调直接创建，且未区分 SDK 事件目标 | 原始回调只记录真实扳机状态；`Pointer` 必须同时命中墙面代理并处于真实扳机按下状态 |
| B 键关闭共享空间窗口 | Activity 和手柄回调存在自定义窗口快捷键 | 删除 `onKeyDown` 及 B/Y/MENU 切换逻辑；退出统一使用系统窗口按钮 |
| A 键残留创建 | 原始按钮事件可绕过目标与扳机门槛 | A 键不再拥有创建路径；手柄仅保留左右扳机，且必须经过 SDK 墙面事件路由 |
| 删除圆环 | 旧准星由环形和径向光斑实体组成 | 删除准星实体、材质、构建与逐帧更新代码；3D 记号保留官方 `HoverEffectComponent` |
| 语音不可用且无可见错误 | 缺少 PPS Core 初始化与日志桥；异步初始化、松手、错误回调之间存在竞态；错误前的 partial 可能被误保存 | 按官方流程调用 `PPSSdkCore.init()`、`enableLog()`；补齐权限前置检查、异步启动撤销、错误码展示/日志和 `-1000` 状态重置；有错误时不保存 partial |

## 2. PPS 文档与依赖接口差异

用户指定的《语音转文字服务》和《接入指南》均已核对。项目依赖 `com.pico.pps:platform-service-speech:1.0.0` 的真实接口是 `setAsrResultCallback`，而文档示例出现 `setOnAsrResultCallback`。本次以实际依赖源码和编译签名为准，没有凭文档名称盲改。

`PicoSpeechClient` 初始化仍为异步：只有 `onSpeechInitResult(0)` 后才允许真正 `startAsr()`。初始化、开始、停止及识别错误均保留 PPS 原始错误码；`-1000` 按文档额外调用 `stopAsr()` 重置引擎状态。

## 3. 验证记录

### 静态与构建

- `SpatialInteractionTest`：3 个测试通过，覆盖墙面偏移、水平面固定方向/天花板 180°、Gaze-Pinch/真实扳机/A 键与面板目标门槛。
- `:app:assembleDebug`：通过，生成 `app-debug.apk`。
- 其他审查发现及最终联合验证见第 4 节；新发现问题与主修复分开提交。

### 模拟器实测（`emulator-5554`）

- 最新 debug APK 安装、入口 Activity 启动成功。
- `EyeTrackingProvider`：`eye start result=SUCCESS support=SUPPORTED`，已取得并转换眼动位姿。
- 墙面记号：`signed=0.0060 panelZ.n=1.000 panelY.up=1.000`。
- 天花板记号：`signed=0.0060 panelZ.n=1.000`，创建侧与面板法线符合预期。
- 运行日志出现系统 `GAZE_PINCH` 输入，语音面板能够启动。
- ASR：`startAsr code=0`，随后返回 `4003`，底层信息为 `net::ERR_INTERNET_DISCONNECTED`。这证明调用和错误透传链路已执行，但模拟器断网不能用于判断在线识别成功率。

### 未完成的设备边界

本轮没有连接真机。真实眼动传感器、真实麦克风、设备 Matrix/PPS 服务开通与联网识别结果仍需在真机复核；不把模拟器结果表述为真机验证通过。空间窗口也无法用普通 2D `input tap` 可靠自动化，因此没有伪造面板点击或全键位的端到端结论。

## 4. 审查新发现与后续记录

新发现的问题在本节单独登记，并通过独立 Commit 交付，避免与用户主问题修复混在一起。
