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

### 4.1 模板字符串导致 Lint 缺失翻译

- **根因**：默认资源目录保留了 4 个未被代码引用的英文模板字符串，但没有对应的 `values-zh-rCN` 翻译，产生 4 个 `MissingTranslation` error。
- **修复**：删除 `homepage_title`、`homepage_body_definition`、`homepage_body_use_case_1`、`homepage_body_use_case_2`；保留实际使用的 `app_name`，没有为废弃模板补造翻译。

### 4.2 SpatialUI 硬编码颜色与自绘内容边框

- **根因**：主面板和空间层直接使用 ARGB 文字色、填充色及状态色，绕过 SpatialUI 的主题角色；另有 6 处 `Modifier.border` 自绘内容边框，不符合内容表面规范。
- **修复**：文字、次级文字、弱化文字分别改用 `labelPrimary`、`labelSecondary`、`labelQuaternary`；交互强调使用 `interaction`；内容填充按场景使用 `fillTertiary`、`fillSecondary`、`fillPrimary`；危险操作使用 `error`；深色填充上的内容使用 `labelPrimaryLight`。
- **表面规范**：删除 `NotebookPage.kt` 的 4 处和 `MemoryStage.kt` 的 2 处内容边框，以间距、排版和单一填充表达层级。没有修改或覆盖原生 `PicoTheme` / `ColorScheme`，没有声明自定义设计色，也没有给窗口根节点叠加实色背景。
- **组件与交互**：沿用 `com.pico.spatial.ui.design` 的 `Button`、`Switch`、`Text`、`TextField`；未新增自定义 hover，容器与系统默认玻璃背景开关均未改动。
- **颜色配对**：`interaction` 按钮配 `labelPrimaryLight`，`fillPrimary` 深色语音/提示面板配 `labelPrimaryLight`，`fillSecondary` 记号面板配 `labelPrimary` / `labelSecondary`，禁用态保存按钮使用 `fillTertiary` 与 `interaction`。

### 4.3 新发现项验证

- `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`：全部通过；3 个单元测试通过，Lint 原先 4 个 `MissingTranslation` error 已消除，最新 APK 构建成功。
- `verify-design-style.sh app --no-design-colors`：**PASS，0 errors，3 warnings**。项目没有权威设计稿或自定义设计色，因此使用该参数；没有通过伪加 Figma 注释规避检查。
- 3 个 warning 已人工复核：主面板“最近”是有意保留的 28sp 页面主标题；另外两处是 `AppGraph` 应用级 StateFlow 的 `collectAsState()` 提示，并非 ViewModel 状态。本次不为消除提示而缩小标题或额外引入生命周期依赖。
- 最新 APK 已在 `emulator-5554` 安装成功，并通过 `.platform.LaunchActivity` 启动。此次新增项只完成模拟器安装/启动验证，未把该结果表述为真机配色、布局或交互视觉验收。

## 5. 第二轮：姿态、UI 重构与输入路由

更新：2026-11-16  
范围：用户第二轮反馈的记号位置/旋转、整体 UX/UI、ShareSpace/FullSpace 按键语义、手柄与眼手创建、文档与 3D 图标。

### 5.1 记号位置与旋转

| 问题 | 根因 | 修复 |
| --- | --- | --- |
| 正面墙浮空、背面墙嵌入 | 上一轮偏移沿世界法线施加，且 6 mm 量级在透视下几乎不可辨；面板本地 Z 与世界法线并非同一方向 | 偏移改为**面板本地 Z**：`rotation.rotateVector(Vector3(0f, 0f, SURFACE_OFFSET))`，数值提升到 `-0.08f`（80 mm），方向为面板法线内侧。平面短暂丢失时该偏移仍然生效 |
| 放下后仍随用户位置旋转 | 渲染期用当前相机位置重算姿态，覆盖创建时保存的朝向 | 朝向只在**创建瞬间**根据当时的相机位置计算并写入 `localPose` 旋转；渲染期只做 `localPose + anchorTransform`，不再读当前相机 |
| 天花板朝向与地板相同 | `surfaceUpHint` 对水平面统一返回同一方向 | 保留“创建时朝向用户”的推导，并对 `normal.y < 0`（天花板）整体取反，使天花板记号从下方可读 |

### 5.2 UX / UI 重构

- **导航**：`TabBar` 仅显示图标，`supportContent` 在 Hover 后展开标签；主标签 `PicoIcons.Outlined.Article2`（最近），次标签 `Ellipsis`（设置），`followViewpoints` 限定正面/左侧。
- **页面结构**：`TitleBar` 居中标题 + 副标题；最近页使用 `ListItem` 列表（`ListItemDefaults.listItemColors` 选中态），支持行内完成/删除；设置页使用 `Switch` 与材质 `Option` 组。
- **材质**：新增 `PanelMaterialStyle`（`REGULAR` 默认 / `THIN` / `THICK` / `THICKEST`）持久化到 `SettingsStore`；根节点与所有 `AttachmentPanelComponent` 统一走 `clip(...) → backgroundMaterial(...)`，默认 `Material.Regular` 以保证可读性。`AndroidManifest.xml` 关闭系统固定玻璃（`materialbackground=0`），避免双背景叠加。
- **字体**：全部改用 `PicoTheme.typography` 的 Display/Headline/Title/Label/Body 五类样式，删除硬编码 `fontSize`。
- **记号面板**：删除首行“文字”类型标签；正文改用 `bodyLargeMultiline` 并限制高度可滚动；时间与“已贴面/空中”合并为 `labelMedium` 副行；底部保留“仅保存在本机”与完成/收起操作。
- **图标资源**：引入 Coil + `SvgDecoder`，`app/src/main/assets/icons/` 放置 9 个官方 SVG，用于列表与操作按钮。

### 5.3 输入与窗口语义

- **B/Y 键**：`LaunchActivity` 注册 `OnBackInvokedCallback`；Stage 激活时切换主面板可见性。ShareSpace 下消费 back、不关闭窗口；FullSpace 下可呼出/关闭窗口。
- **手柄单击/长按**：官方控制器射线点击是 `RayBasedPinch`，此前只接受 `Pointer`，且射线永远取眼动，导致永远打不中墙。现 `shouldStartRoomPress` 接受 `GazePinch` / `RayBasedPinch` / `Pointer`（Pointer 需真实扳机按下），并按 `kind` 选择眼动或控制器射线。
- **实体身份**：平面代理曾按固定周期重建，导致 down/up 落在不同实体上而无法成对触发。现 `updateSurfaceProxy` 复用实体，仅更新变换与尺寸。
- **眼手交互**：面板命中判定与 3D 记号共用同一 `hitOnTarget`，并将未在房间开始的 release 交还 Compose，保证 `clickable` 收到完整序列。

### 5.4 文档与 3D 图标

- `README.md` / `README.zh-CN.md` 新增一句话简介、应用简介、内容标签、特性标签四节。
- 三层图标资源已更新：`icon_3d_layer_0.png`（背景层）、`icon_3d_layer_1.png`（前景层）、`mipmap-xxxhdpi/ic_spatial_launcher.png`（1024×1024 启动图标）。
- **未完成（环境阻碍）**：官方 `App Identity Configurator` 在本机 Android Studio 会话中无法打开工具窗口（`idea.log` 无相关异常），因此没有重新生成 `icon_3d_sdf_0/1.png`。现有 SDF 仍是模板轮廓，**不会用其冒充新图标效果**；需要确认是否接受“仅三层 PNG + 现有 SDF 列表”或改用其他方式生成 SDF。

### 5.5 验证记录

| 检查 | 结果 |
| --- | --- |
| `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` | **BUILD SUCCESSFUL**（1m 12s），单元测试与 Lint 通过，`app-debug.apk` 生成 |
| `check_experimental_api_opt_in.py --target .` | **PASS**，未发现启用中的实验 API 标记 |
| `verify-design-style.sh app --no-design-colors` | **PASS**，0 errors / 3 warnings（页面标题使用 `titleLarge` 为有意强调；两处 `collectAsState()` 作用于应用级 `StateFlow`，非 ViewModel 状态） |
| 设备运行验证 | **未执行**。`pico-cli device list` 返回空列表，当前无已连接的模拟器或真机 |
| `pico-cli accessibility inventory` | 运行成功，但 **0 candidate / 1 unresolved**：`StageController.kt` 的语义 ID 由 `"mark.$id"`、`"surface.$uuid"` 计算得出，静态索引只认字面量与文件内 `const val`，因此无法证明覆盖；`project-audit` 还需要先手工编写 `.pico/accessibility/contract.json` |
| `pico-cli accessibility project-audit` | **FAILED**：`.pico/accessibility/contract.json` 不存在。这是契约文件缺失，不是代码编译错误 |

可访问性契约目前只做到“3D 实体都带 `AccessibilityComponent` + 发布语义动作”的运行时形态（`publishMark` / `publishHud` / `publishSurface`），静态门禁与 `runtime-audit` 未通过。补齐方式有两条，需要确认后再动：把计算型语义 ID 改成可静态解析的形式，或按官方流程先 `contract init` 再人工编写契约条目。`runtime-audit` 无论如何都需要先连上设备。

因此本轮结论仅覆盖静态检查与构建，**不含**真实眼动、手柄按键、材质观感与记号贴面位置的真机验收。需要设备就绪后复核：正面/背面墙贴合、天花板上看朝向、ShareSpace/FullSpace 下 B 键行为、手柄射线单击与长按创建、眼手操作记号面板。

## 6. 第三轮：评分对照、功能与排版改进

更新：2026-11-17  
范围：对照 PICO Space Program 评分维度（创新、界面视觉、交互体验、功能设计、完成度）补强功能、统一文字排版并更新文档。

### 6.1 功能改进

| 项 | 改动 |
| --- | --- |
| 最近页分组与统计 | 记号按“进行中 / 已完成”分组并显示数量；标题下方显示“N 条进行中 · M 条已完成”，无记号时显示“所有记号仅保存在本机” |
| 记号类型与位置标注 | 列表行以图标区分文字/语音，副行为“时间 · 文字或语音 · 贴在表面或空中”；空间内记号面板的时间行同样标注语音 |
| 清除已完成 | 新增 `MarkStore.removeCompleted()`；仅在存在已完成记号时显示“清除已完成”按钮，经 `AlertDialog` 确认后只删除已完成项，进行中的记号不受影响 |
| 使用引导 | 空状态与“设置 → 关于”共用 4 步使用说明（进入空间、注视并捏合/扣扳机、回到记号、B / Y 键呼出窗口） |

### 6.2 文字排版

- 最近页主标题由 `displaySmall` 加 Vibrant 硬编码色，改为 `headlineSmall` 加 `labelPrimary`，与副标题 `bodyMedium` 形成清晰层级。
- 设置侧栏标题、设置内容区标题统一为 `headlineSmall` / `titleLarge` 加主题色，删除 `FontWeight.Bold` 与 `Vibrant.UltraDark` 硬编码。
- 设置行标题 `bodyLarge`、说明 `bodyMedium`；字号滑块标题与数值同行，并补充一行用途说明。
- 材质选项由英文 Regular / Thin / Thick / Thickest 改为中文“标准 / 轻薄 / 厚实 / 最厚”，状态说明同步中文化。
- 草稿面板占位符由 `bodyMedium` 改为 `bodyLarge`，与输入文字字号一致；标题单行截断，避免窄面板换行抖动。

### 6.3 验证记录

| 检查 | 结果 |
| --- | --- |
| `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` | **BUILD SUCCESSFUL**；单元测试 11 个全部通过（新增 `recentSummary`、`markMeta` 两个测试），Lint 通过，APK 生成 |
| 设备运行验证 | **未执行**。`pico-cli device list` 返回 `No adb devices found.`，没有已连接的模拟器或真机，新界面的实际排版与观感尚未在设备上确认 |

### 6.4 待办与仍存在的差距

- 真机复核：本轮新增的分组列表、确认弹窗和排版调整需要在 PICO OS 6 设备或模拟器上看实际渲染效果。
- 连续运行 30 分钟无崩溃是评审准入门槛，目前没有任何设备上的长时间运行记录。
- 空缓存隔离构建（临时 `GRADLE_USER_HOME`、空 `maven.repo.local`、`--no-daemon --refresh-dependencies`）尚未执行，云打包可用性未证实。
- 仍保留的历史项：SDF 图标重新生成、可访问性契约文件、真实眼动与语音联网验收。

## 7. 第四轮：排版、贴墙、落点反馈、隐私与图标

更新：2026-11-17

| 项 | 改动 |
| --- | --- |
| 标题 | 「最近」「设置」标题恢复为 `displaySmall` |
| 关于 / 开源许可 | 共用 `DocumentPage` 骨架（统一边距、间距、字号）；开源许可由 `parseNotices` 解析为分节，网址变为可点击链接 |
| 记号嵌墙 | 渲染时用 `alignToSurface` 让面板与最新拟合平面严格平行，避免一侧边缘沉入墙体碰撞体；墙面代理碰撞体后移间隙 5 mm → 15 mm，与记号 10 mm 偏移之间留 25 mm 余量 |
| 落点反馈 | 平时不显示跟随视线的光标（PICO 不向应用提供注视悬停信息，且光标追着眼睛会打扰）；捏合或扣扳机后在落点显示光点，随长按进度变大，语音录制期间停留在原处。该光点无碰撞体，不会拦截输入 |
| 权限弹窗链接 | 系统弹窗里的《视线追踪隐私声明》《空间数据隐私声明》由 PICO 系统提供，应用无法修改。应用在权限说明对话框中新增「查看印象的隐私声明」，并提供 `docs/PRIVACY.zh-CN.md` |
| 备份 | 关闭 `allowBackup`，备份与设备迁移规则全部排除，与「仅保存在本机」的声明一致 |
| 图标 | 按分层图标规范从头设计：`icon_bg`（不透明背景）、`icon_fg2`（便签主体）、`icon_fg3`（定位点），前景无半透明像素；启动图标由三层合成 |

验证：`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 通过，13 个单元测试全部通过。

仍待办：
- 贴墙修复、光点反馈和新排版都需要真机确认；本轮没有连接设备。
- `icon_3d_sdf_0/1.png` 仍是旧模板轮廓，需要用 App Identity Configurator 重新生成；不会用旧 SDF 冒充新图标效果。
- 图标和海报是程序绘制的，上传前请人工目视确认；`assets/` 中的海报与详情页尚未换用新图标。

## 8. 记号展开动画抖动

更新：2026-11-15

- **根因**：`AnimatedContent` 在过渡期间同时测量收起与展开两套内容。记号 `AttachmentPanel` 的高度由内容驱动，原生面板会跟随这些中间测量结果反复调整高度；只删除 `SizeTransform` 和缩放动画并不能消除双布局测量。
- **修复**：改为只组合目标状态的单一 `Box`，使用 `Animatable + graphicsLayer` 做 180 ms 淡入。透明度动画不参与布局测量，也不再对面板尺寸或缩放做动画。
- **构建验证**：实验 API 检查、`testDebugUnitTest`、`lintDebug`、`assembleDebug` 均通过；APK 中 1 个 AssetBundle 条目确认为未压缩存储。
- **运行验证**：最新 APK 已在 `emulator-5554` 安装并通过 `.platform.LaunchActivity` 启动；崩溃缓冲区未见应用 Fatal 异常。空间面板无法通过普通屏幕坐标可靠自动操作，且当前可访问性契约基线不完整，因此**尚未完成展开过程的视觉验收**，需要在设备上收起并重新展开记号确认。

### 只读观察（本轮未修改）

- `LaunchActivity.onRequestPermissionsResult()` 未检查 `grantResults`，用户拒绝权限后仍会执行进入 Stage 的回调。后续应仅在所需权限全部授予后继续，并保留可理解的拒绝反馈。
- `MarkStore.persist()` 静默吞掉写入异常，且先删除旧文件再重命名临时文件；失败时可能丢失持久化数据。后续应改用可靠的原子替换策略，并向上层报告保存失败。
- 可访问性契约与零错误审计基线仍缺失，影响使用公开语义自动验证空间面板交互；本轮没有为通过验证而补造契约。
