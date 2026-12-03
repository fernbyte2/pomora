# Pomodoro App 交接说明（阶段 1-15 完成）

> 更新时间：2026-10-30 23:40 (Asia/Shanghai)
> 项目路径：`D:\Work\pomodoro`
> 包名：`com.david.pomodoro`，版本 `1.4.1`（versionCode 22）

---

## 一、当前状态

| 阶段 | 状态 | 说明 |
|------|------|------|
| 1 项目初始化 | ✅ | 空壳、Miuix 主题、4 Tab 悬浮导航、图标 |
| 2 数据层 | ✅ | Room 实体/DAO/数据库/仓库 |
| 3 番茄钟核心 | ✅ | 状态机 + 计时页 + 前台服务通知 + 自动切换 |
| 4 任务管理 | ✅ | 列表 / 新建 / 编辑 / 删除 / 关联计时 |
| 5 玻璃效果 | ✅ | 磨砂导航栏（drawBackdrop 录内容层）+ 低版本降级 |
| 5.x 视觉/Tab/磨砂 | ✅ | 5 轮迭代（详见下文踩坑记录） |
| 6 统计与设置 | ✅ | 今日/本周/本月 + 近 7 天柱状图；时长/间隔/通知设置 + DataStore |
| 7 日志系统 | ✅ | 日志页（级别过滤/搜索/清空/导出）+ 关键路径埋点 |
| 8 收尾测试 | ✅ | 横屏适配 + ProGuard/R8 + Release 签名 APK + LeakCanary |
| 9 视觉对齐 HyperMusicCover | ✅ | 大标题页骨架 + miuix-preference 设置项 + 主题二级页 + 关于页（v1.1.0） |
| 10 滑动切页 / 横屏 / 渐变关于页 | ✅ | Pager 化 4 个一级页 + 宽屏居中收窄 + OS3 渐变背景（v1.2.0） |
| 11 借鉴 Tomato：统计升级 / 计时增强 / 目标 | ✅ | 时长与时段统计 + 本轮时间线 + 撤销重置 + 每日目标（v1.2.1） |
| 12 视觉缺陷修复：统计页间距 / 日志页筛选 | ✅ | 卡片不再黏连、TabRow 轨道不再「挖洞」、级别筛选等分不再竖排（v1.2.2） |
| 13 对标 Tomato：二级页 / 统计三段 / 响铃 / 备份 / 语言 | ✅ | 计时页抽二级 + 层叠转场 + 近7天/30天/1年详情页 + 响铃振动 + JSON 备份恢复 + 语言选择（v1.3.0） |
| 14 对标 Tomato：计时语义 / 响铃 / 统计交互 / 切页性能 | ✅ | 等按停 + 自动开始开关 + 耳机模式 + 振动可调 + 勿扰 + 整轮进度 + 折射玻璃 + 柱状图气泡 + 永久记录（v1.4.0） |
| 15 debug 小版本：统计图标 / 备份页宽度 / 流畅度 | ✅ | 自绘柱状图图标 + 提示卡 `fillMaxWidth` + 延迟分拍预组合（v1.4.1） |


阶段 8 验证（模拟器 Android 17 / API 37）：

| 项目 | 结果 |
|------|------|
| `:app:assembleDebug` | ✅ |
| `:app:assembleRelease` | ✅ R8 混淆 + v2 签名 |
| `:app:testDebugUnitTest` | ✅ 15/15（含 DateTimeUtils 4 个新增） |
| `:app:connectedDebugAndroidTest` | ✅ 20/20（含 SessionDao.countInRange） |
| `:app:lintDebug` | ✅ 0 errors / 10 warnings |
| 模糊生效（像素验证） | ✅ 棋盘格 64px 周期能量：导航栏 56835 → 1007、卡片 91901 → 4844 |
| 明暗主题 | ✅ 深色模式玻璃层正常 |
| 横屏 | ✅ 计时页圆环响应式缩放，文字/按钮不溢出 |
| Release 冒烟 | ✅ 模拟器安装启动无崩溃，UI 正常 |
| 崩溃 | ✅ `logcat -b crash` 为空 |

截图：`screenshots/p5_final_timer.png`、`p5_dark.png`、`p5_final_settings.png`、
`p5_pattern2.png`（棋盘格调试证明模糊生效）。

---

## 二、阶段 5 实现

### 2.1 依赖与 minSdk 处理（关键）

`miuix-blur-android:0.9.4` 的 AAR 清单写死 `minSdkVersion 33`，而项目 minSdk 26。处理方式：

1. `app/build.gradle.kts` 正常依赖 `miuix-blur-android:0.9.4`；
2. `AndroidManifest.xml` 加 `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur" />` 绕过合并检查；
3. 代码里统一走 `Glass.supportsBlur`（`SDK_INT >= 33`）判断，低版本不调用任何 blur API。

> `tools:overrideLibrary` 只绕过清单检查，**运行时必须保证 API<33 不触碰 blur 代码路径**，
> 否则会因 `android.graphics.RuntimeShader`（API 33）崩溃。当前 `Modifier.glassBlur` 已做前置 return。

### 2.2 氛围背景（ui/glass/Glass.kt）

- 阶段 10 起：`GlassBackground` **只画纯色 `background`**（+ 可选调试棋盘格），柔光已移除
- 原做法（阶段 5，已废弃）：番茄色竖向渐变 + 三团 radialGradient 光晕
- 通过 `Modifier.layerBackdrop(backdrop)` 把背景记录成 `LayerBackdrop`，供上层组件模糊采样
- `Scaffold(containerColor = Color.Transparent)` 让背景透出

### 2.3 导航栏玻璃

- 不直接给 `FloatingNavigationBar` 加 modifier（会被组件内部 `squircleBackground` 盖住，
  且绘制顺序不可控），改为外层自绘：
  ```
  Box(glassBlur → background(半透明) → clip) { FloatingNavigationBar(color = Transparent, ...) }
  ```
- API 33+：`textureBlur(backdrop, RoundedCornerShape(28.dp), blurRadius = 20f)` + 58% 不透明度底色
- API <33：不模糊，底色提高到 94% 保证可读性
- 用 `navigationBarsPadding()` 处理手势条区域，`FloatingNavigationBar` 关闭自带 insets padding

### 2.4 计时卡片玻璃

- 圆环外层 320dp 卡片：`glassBlur(shape = RoundedCornerShape(44.dp), blurRadius = 22f)`
- 底色 `surface` alpha 0.42（模糊开启）/ 0.86（降级），保证文字对比度

### 2.5 调试开关

设置 → 开发者 → **棋盘背景（调试）**（仅 debuggable 包）：

- 背景切换成 64px 黑白棋盘，用于肉眼/像素检查模糊是否生效
- 验证方法：截图后计算 64px 周期 FFT 能量，导航栏区域 56835 → 1007、卡片 91901 → 4844，
  证明模糊确实生效（而不是"看起来像"）

---

## 二·五、视觉改版（2026-10-28 晚，参考 HyperModifier）

原方案用 Monet 动态取色 + 番茄粉渐变背景，观感偏"粉、花"。参考 `D:\HyperModifier-master` 的做法重做：

### 配色（theme/Theme.kt）

- 取消动态取色，改为**固定番茄红** `#E5484D`（深色 `#FF5A5F`）+ HyperOS 中性色：
  - 浅色：背景 `#F3F3F3`、卡片 `#FFFFFF`、主文字 `#191919`、次文字 `#6F6F6F`、分割线 `#E2E2E2`
  - 深色：背景 `#000000`、卡片 `#1C1C1C`、主文字 `#F2F2F2`、次文字 `#A6A6A6`
- 通过 `ThemeController(colorSchemeMode = System, lightColors = ..., darkColors = ..., isDark = ...)` 注入，
  不修改 Miuix 库。

### 深色模式（设置 → 外观）

- 三个选项：跟随系统 / 浅色 / 深色，选中项显示 ✓
- 持久化用 DataStore（`settings/ThemePreferences.kt`），`PomodoroApplication.themeMode` 暴露 StateFlow
- `MainActivity` 收集后传给 `PomodoroTheme(themeMode = ...)`

### 背景与页头

- 背景改为纯色（不再渐变 + 光晕），玻璃层叠加时才干净
- 任务 / 统计 / 设置页统一加 `SmallTopAppBar` 标题；计时页保留沉浸式（无标题栏）
- 页面内容延伸到导航栏下方（NavHost 只消费 top/start/end insets，页面自己加底部留白），
  这样导航栏玻璃有真实内容可采样

### 计时页

- 去掉原来的"大玻璃卡片 + 环形"双层结构，改为：阶段标题（headline1）→ 轮次 → 300dp 圆环 → 任务名 → 按钮
- 主按钮改用 `ButtonDefaults.buttonColorsPrimary()`（Miuix 默认 Button 是灰色 secondary，不是强调色）

### 任务卡片

- 右侧改为「已完成数 + 编辑/删除图标」，标题/描述在左，去掉第三行说明文字

### 踩坑记录

1. `FloatingNavigationBar` 直接加 blur 会被其内部 `squircleBackground` 盖住 → 必须外层自绘玻璃容器。
2. 把 `layerBackdrop` 放进 `Scaffold` content 且与导航栏同层级时，会出现 HWUI RenderNode 递归
   → `SIGSEGV`（stack overflow）。最终方案：`layerBackdrop` 只挂在背景层（Scaffold 的兄弟节点），
   导航栏采样背景；纯色背景下模糊不可见，靠半透明底色 + 高光体现玻璃感。
3. Miuix `Button` 默认色是 `secondaryVariant`（浅灰），强调按钮必须显式 `buttonColorsPrimary()`。

---

## 二·六、底部 Tab 栏重做（2026-10-28 晚）

原 `FloatingNavigationBar` 只有图标、且自带 36dp 底部内边距，视觉上"一大坨"。
照抄 HyperModifier 的 `MiuixFloatingTabBar` 尺寸，自研 `ui/navigation/PomodoroTabBar.kt`：

| 参数 | 值（与 HyperModifier 一致） |
|------|------|
| 栏高 | 54dp |
| 容器 | 胶囊（`CircleShape`），内容 padding 6dp / 3dp |
| 每项 | 26dp 图标 + 5dp 间距 + 文字（水平排列） |
| 文字 | 12sp，选中 SemiBold / 未选 Medium |
| 指示器 | 选中项胶囊，浅色 Black 7.5% / 深色 White 13%，宽高动画切换 |
| 宽度 | 最大 380dp（超出时按屏宽/项数均分） |

实测（1080×2400 @420dpi）：栏高 **142px = 54dp**、宽度 **995px ≈ 379dp**、选中背景 231/231/231。

### 又一个编码坑

用 PowerShell `Get-Content | Set-Content` 批量改版本号时，中文被按 ANSI 解码写成乱码，
且换行丢失导致 `build.gradle.kts` 的注释与 `implementation(...)` 粘到一行、`SettingsScreen.kt`
多个字符串少了引号。**结论：改源码一律用 edit/write 工具，不要用 PowerShell 管道批量替换。**

---

## 二·七、Tab 栏交互升级（2026-10-28 晚，第 2 轮）

按反馈把 Tab 栏改成与 HyperModifier 一致：

| 项 | 改动 |
|----|------|
| 布局 | 水平排列 → **Stacked**：26dp 图标在上、10sp 文字在下 |
| 宽度 | 上限 380dp；每项按 80dp 计算（4 项 ≈ 320dp） |
| 指示器动效 | `Animatable` 跟手位移 + 速度拉伸（最大 18%，`TransformOrigin` 随方向偏移）+ 松手弹簧回弹（LowBouncy） |
| 滑动手势 | 在指示器上按下并左右拖动可切换 Tab，松手按 `roundToInt` 吸附最近项 |
| 点击 | 保留 `selectable`，点击后指示器弹簧动画到位 |

实现要点（对齐 `FloatingTabMotion.kt`）：

- `TabMotionState`：`position: Animatable` + `directPosition`（拖动中直接跟手）
- `floatingTabStretch` / `floatingTabTransformOriginX`：按速度计算拉伸与锚点
- `pendingCommittedIndex`：拖动提交后抑制 `LaunchedEffect` 的二次回弹
- 指示器 `offset` 用像素精度 `IntOffset`，避免 dp 取整抖动

### 修复：滑动后"指示器走了但页面没切"

`onItemSelected` 原来有 `if (currentRoute != item.key)` 保护，滑动时组合里的 `currentRoute`
还没更新，导致 `navigate` 被跳过，但指示器已经动画到新位置 → 状态不一致。
改为**无条件 navigate**（`launchSingleTop` + `popUpTo(saveState)` 本身幂等）。
实测左右滑动双向切换正常。

---

## 二·八、Tab 栏磨砂修复（2026-10-28 晚，第 3 轮）

反馈"模糊效果去哪了"。排查结论：**模糊一直在工作，但视觉上看不出来**，原因有三：

1. **采样源是纯色背景** → 模糊一个纯色块等于没糊。之前 `GlassBackground` 只有一层 `#F3F3F3`。
2. **页面内容停在栏上方** → 页面留了 96–112dp 底部 padding，卡片永远滚不到栏下面，玻璃没东西可采。
3. **底色太实** → `containerColor` alpha 0.55–0.96，把模糊层几乎完全盖住，看起来就是个白胶囊。

修复：
- `GlassBackground` 增加极淡的中性柔光层（顶部白色光晕 / 底部黑色压暗，随明暗切换），不是彩色渐变
- 页面底部 padding 降到 24dp，列表内容会滚到栏下方
- Tab 栏 `containerColor` alpha 降到 **0.45**，模糊半径 32dp
- 验证（1080×2400，像素统计）：浅色下栏区均值 225.7 / 页面 247.5，深色下 33.6 / 17.1；
  栏区标准差 43~45，说明有内容在下面透出并被柔化，而不是纯色块

### 排查过程中确认的两个事实

- `textureBlur` 在 swiftshader 与 host GPU 两种模拟器后端都能画（不是渲染后端问题）
- `matchParentSize()` + blur 的组合在只有该子节点时尺寸可能为 0，改用显式 `width/height` 更稳

---

## 二·九、真正磨砂：改用 drawBackdrop（2026-10-28 晚，第 4 轮）

第 3 轮虽然"有模糊"，但用户指出只透背景，不透后面的文字/开关。最终定位：
`textureBlur` + `background()` 的写法里，background 的绘制顺序会把模糊层盖住，导致只看到染色底。

参考 `D:\HyperMusicCover\app\src\main\java\com\os4\musiccover\ui\component\liquid\LiquidGlassNavigationBar.kt`：
- 用 `Modifier.drawBackdrop(backdrop, shape = { ... }, effects = { blur(radius) }, onDrawSurface = { drawRect(tint) })`
- `onDrawSurface` 在模糊**之后**绘制半透明底色，是"染色"而不是"遮盖"
- 新增 `Modifier.glassBackdrop(...)`（`ui/glass/Glass.kt`），Tab 栏直接用它，替代原来的 `glassBlur`
- `PomodoroTabBar` 参数由 `containerModifier` 改为 `backdrop: LayerBackdrop?`

验证：
- 棋盘格 64px 周期能量：页面 27271，栏空隙 10847/9287（降 60%+）；栏空隙 std 5.2/7.8，页面 91.9
- 正常页面：栏区 std 43–49，页面 4–18 → 栏后有内容透出并被柔化
- 设置页文字/开关也能透出

版本：`0.5.4`（versionCode 9）。

---

## 二·十、磨砂真正修复：backdrop 必须录内容层（2026-10-28 深夜，第 5 轮）

前几轮"透了寂寞"的根因：`GlassBackground`（含柔光/棋盘格）被我从渲染树移除后，`layerBackdrop`
挂在了 Scaffold 外层的背景 Box 上，采样到的只有纯色，永远糊不出文字。

对照 `D:\HyperMusicCover-main\...\ui\util\PageScaffold.kt`，正确接线（本版已照抄）：

```
val captureColor = MiuixTheme.colorScheme.background
val backdrop = rememberLayerBackdrop {
    drawRect(captureColor)   // 先铺底色
    drawContent()            // 再录内容 —— 内容才会进入被模糊的图层
}
Scaffold(...) { innerPadding ->
    Box(Modifier.fillMaxSize()
        .background(background)
        .layerBackdrop(backdrop)) {        // layerBackdrop 挂在「页面内容」上
        GlassBackground(Modifier.matchParentSize())
        NavHost(...)
    }
}
```

要点：
1. `rememberLayerBackdrop { drawRect(); drawContent() }` —— 默认 `rememberLayerBackdrop()` 只录内容、
   没铺底色；要同时铺底色否则透明区域模糊后是黑的。
2. `layerBackdrop` 挂在内容容器，`bottomBar` 是兄弟节点采样它。
3. `GlassBackground` 必须留在被录制的 Box 里（它既是底色，也承载 debug 棋盘格）。

验证（棋盘格 64px 周期能量）：

| 区域 | 能量 | 标准差 |
|------|------|--------|
| 页面（锐利棋盘） | 27271 | 91.9 |
| Tab 栏空隙 | 4455 / 7963 | 10.6 / 9.8 |

能量降 84%，标准差从 91.9 → ~10：棋盘真的被糊开。
设置页正常内容：栏区 std 43.7 vs 页面 13.4 —— 文字/开关透出并柔化。

版本：`0.5.5`（versionCode 10）。

---

## 二·十一、修复：计时页按钮被 Tab 栏挡住（2026-10-28 深夜）

磨砂改造把页面底部 padding 降到 24dp，导致计时页（静态布局）底部按钮压到 Tab 栏下面。

修法：新增 `LocalBottomBarInset`（`ui/navigation/PomodoroTabBar.kt`），`PomodoroApp` 里对一级页面提供 100dp，
各页面用它做底部留白（计时/统计/设置 `padding(bottom)`，任务页 `contentPadding.bottom`）。
滚动页内容仍会经过栏下（磨砂不变），静态按钮则回到栏上方。

版本：`0.5.6`（versionCode 11）。

---

## 二·十二、阶段 6：统计与设置（2026-10-29）

### 标题位置修复
`SmallTopAppBar` 内部**无条件** `windowInsetsPadding(systemBars.Top)`（见 Miuix 源码第 806 行），
而 NavHost 之前又统一加了 `top = statusBar`，导致双重状态栏高度，标题被压到 y154。
修法：NavHost 去掉 top padding，交给各页面自己处理；计时页（沉浸式无标题栏）手动 `statusBarsPadding()`。

### 设置持久化
- `settings/AppSettings.kt`（DataStore）：主题模式 + TimerConfig（工作/短休/长休分钟、长休间隔）+ 通知开关
- `PomodoroApplication` 暴露 `settings` / `themeMode` / `timerConfig` / `notificationsEnabled` StateFlow
- `ThemePreferences.kt` 已废弃（保留空文件避免旧 import 报错）
- 设置页「通用」分组：三个时长 Slider + 长休间隔 Slider + 计时通知 Switch

### 统计页
- `SessionRepository` 新增 `getWeekCount` / `getMonthCount` / `getDailyCounts(7)`
- `SessionDao` 新增 `countInRange(status, from, to)`
- `DateTimeUtils` 新增 `startOfWeek`（周一起）/ `startOfMonth`
- `StatsScreen`：今日/本周/本月三卡片 + 近 7 天 Canvas 柱状图
- **坑**：切 Tab 时 ViewModel 被 saveState 复用、`init` 不再跑，统计不刷新；改为 `LaunchedEffect(Unit) { refresh() }`

版本：`0.6.0`（versionCode 12）。

---

## 二·十三、阶段 7：日志系统（2026-10-29）

### 实现
- `logger/LogViewer.kt`：读取 FileLogger 日志文件 → 解析成 `LogEntry`（时间戳/级别/tag/消息），
  支持级别过滤 + 关键词搜索（忽略大小写）+ 清空 + 导出（纯文本拼装 + `ACTION_SEND`）
- `ui/logs/LogsScreen.kt`：搜索框 + 五个级别过滤 chip（全部/DEBUG/INFO/WARN/ERROR）+ 列表（倒序）+ 清空/导出按钮
- 关键路径埋点：`TimerController`（开始/暂停/继续/跳过/完成/关联任务）、
  `TimerService`（服务启动/停止）、`TimerSessionWriter`（写入完成/放弃记录）

### 验证
实测触发「开始计时→暂停」后，日志页正确展示（倒序）：
```
Timer 暂停计时
Service（前台服务启动）
Timer 开始计时：专注 1500s
```

版本：`0.7.0`（versionCode 13）。

---

## 二·十四、阶段 8：收尾与测试（2026-10-29）

### 实现
- **横屏适配**：`TimerScreen.kt` 用 `BoxWithConstraints` 计算 `ringSize = minOf(maxWidth, maxHeight)`，
  圆环尺寸与内部时间字号（`56f * ringSize.value / 300f`，夹在 32–56sp）随剩余空间缩放，
  按钮区改用固定 `Spacer` 取代 `Spacer(weight(1f))`，横屏不再溢出。
- **ProGuard / R8**：`isMinifyEnabled = true` + `isShrinkResources = true`；
  `proguard-rules.pro` 保留 `@Serializable` 实体（`com.david.pomodoro.data.model.**`）、
  `$$serializer`、`Companion`、`SourceFile/LineNumberTable`（保证崩溃堆栈可读）。
- **Release 签名**：`keystore/pomodoro-release.jks`（RSA 2048，别名 `pomodoro`）+ `keystore.properties`
  （不入库）；`app/build.gradle.kts` 读 `keystore.properties` 注册 `release` signingConfig，
  缺失时回退 debug 签名。
- **LeakCanary**：`debugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")`（仅 debug）。

### 验证
- `:app:assembleRelease` 成功，R8 混淆后 1.74 MB；apksigner 校验 v2 签名通过；
  aapt2 显示 `versionCode=15`、`versionName=1.0.0`。
- Release APK 在模拟器安装 → 启动 → 无崩溃，UI 正常（通知权限弹窗 → 计时页 25:00/专注/第 1/4 个番茄）。
- 横屏（1080x2400 → 2400x1080）计时页圆环/文字/按钮/底栏 bounds 正常，无溢出。

版本：`1.0.0`（versionCode 15）。8 个阶段全部完成。

---

## 二·十五、阶段 9：视觉对齐 HyperMusicCover（2026-10-29，v1.1.0）

按反馈参考 `D:\HyperMusicCover-main`：学它的**标题样式**、**设置项与开关的主题/配色**（Tab 栏不参考）、
设置页留下的**主题按钮**，以及**关于页**。版本保持 v1 前缀做小版本：`1.0.0` → `1.1.0`（versionCode 16）。

### 1. 页面骨架（`ui/util/PageScaffold.kt`，新建）

结构照 HMC 的 `PageScaffold`：

- 顶栏 `TopAppBar` + `MiuixScrollBehavior`：展开为大标题（title1，26dp 边距），上滑收起为 52dp 居中小标题
- 顶栏底用本页内容层做渐进模糊：`rememberLayerBackdrop { drawRect(surface); drawContent() }`
  + `progressiveTextureBlur`（`ProgressiveBlur.Top.copy(curve = 10f)`、15dp、surface 30%）
- API<33：`Glass.supportsBlur == false` → 不建 backdrop，栏退回实色 `surface`
- 列表 `LazyColumn(overscrollEffect = null)` + `scrollEndHaptic()` + `overScrollVertical()` + `nestedScroll`
  （miuix 阻尼回弹与 Compose 自带 overscroll 互斥）
- `contentPadding.top = innerPadding.top`：Scaffold 会把折叠中的栏高实时回填，内容始终贴着栏底
- 底部留白取 `max(LocalBottomBarInset, WindowInsets.navigationBars)`：一级页 100dp（含手势条），二级页靠系统 inset
- 间距 `firstCard()`（四周 12）/ `nextCard()`（左右 12 + 下 12），`SmallTitle` 自带 8dp 上下 —— miuix 示例的 12dp 栅格
- `popupHost = {}`：页面不再挂 host；`OverlayDialog` 的 `renderInRootScaffold = true` 由根 Scaffold 托管，
  `WindowDropdownPreference` 本身就是窗口级弹窗
- 任务 / 统计 / 设置 / 日志 / 主题 / 关于全部换用；计时页保留沉浸式（无标题栏）

### 2. 设置项与开关（`miuix-preference`）

- 依赖新增 `top.yukonga.miuix.kmp:miuix-preference-android:0.9.4`（独立制品，不在 `miuix-ui` 里）
- 设置页改用 `ArrowPreference`（主题/关于/日志）、`SwitchPreference`（通知/开发者模式/日志记录/调试开关）、
  `SliderPreference`（四个时长）
- 开关颜色走 `SwitchDefaults.switchColors()`：选中轨道 = 主题 `primary`（番茄红）、thumb = `onPrimary`
- 新增 `ui/util/FoldUnder.kt`：主开关下的行用 `AnimatedVisibility` 展开/折叠（折叠而不是变灰），
  「开发者模式 → 日志/日志记录 → 调试项」两层嵌套
- 时长滑块 `onValueChange` 只改本地状态、`onValueChangeFinished` 才写 DataStore，避免拖动每帧落盘

### 3. 主题入口收成一行 + 二级页

- 设置页「界面」只剩 `ArrowPreference("主题", summary = themeMode.label)`
- 新增 `ui/settings/ThemeScreen.kt`：`WindowDropdownPreference` 三档（跟随系统 / 浅色 / 深色），
  选中即 `app.setThemeMode(...)`，DataStore 持久化、`MainActivity` 收集后重绘
- `ThemeMode` 增加 `label` 字段（枚举名仍用于持久化，排序/标签互不影响）

### 4. 关于页（占位）

- 设置页「关于」→ `ArrowPreference("关于番茄钟", summary = "版本 v1.1.0")`
- 新增 `ui/about/AboutScreen.kt`：88dp 圆角番茄红底 + `ic_launcher_foreground`、应用名 35sp Bold、
  `BuildConfig.VERSION_NAME`
- 四块卡片：检查更新 / 致谢 / 项目地址 + 反馈与建议 / 开源许可 + 第三方许可证；内容全为占位，
  点击 Toast「「xxx」内容待补充」，后续只改这一处即可
- 为此开启 `android.buildFeatures.buildConfig = true`

### 5. 路由与版本

- `AppRoutes` 增加 `THEME` / `ABOUT`，NavHost 增加两个 composable；二级页不显示 Tab 栏（沿用 `isTopLevel` 判断）
- `versionName 1.1.0` / `versionCode 16`

### 6. 验证

| 项目 | 结果 |
|------|------|
| `:app:assembleDebug` | ✅ |
| `:app:assembleRelease` | ✅ R8 后 2.03 MB |
| `:app:testDebugUnitTest` | ✅ |
| aapt2 校验 | ✅ release 包 `versionCode=16` / `versionName=1.1.0`，label「番茄钟」 |
| 运行态冒烟 | ⬜ 本次未跑（折叠标题 / 顶栏模糊 / 主题页下拉 / 关于页）待 `tools/test_on_emulator.ps1` 验证 |

### 7. 本次踩到的点

1. `miuix-preference` 不是 `miuix-ui` 的一部分，设置项组件要单独引依赖（Maven Central 有 0.9.4）。
2. 页面内 `Scaffold` 用 `popupHost = {}`，否则下拉/对话框会被内层 host 截走或重复托管。
3. 大标题折叠与阻尼回弹是配套的：列表必须 `overscrollEffect = null`，否则两套回弹打架、栏也不折叠。
4. 二级页没有 Tab 栏，底部要自己补 `WindowInsets.navigationBars`，否则最后一张卡片压在系统手势条下。
5. 顶栏模糊必须用本页自己的内容层做 backdrop（同阶段 5：先 `drawRect(surface)` 再 `drawContent()`）。

版本：`1.1.0`（versionCode 16）。

---

## 二·十六、阶段 10：滑动切页 / 横屏版式 / 渐变关于页（2026-10-29，v1.2.0）

按反馈做四项小版本更新，全部参考 `D:\HyperMusicCover-main`：`1.1.0` → `1.2.0`（versionCode 17）。

### 1. 标题带与内容区同色（`ui/glass/Glass.kt`）

问题：标题栏底色是纯 `background` `#F3F3F3`，而内容区因为叠了 `GlassBackground` 的两团
`radialGradient` 柔光，实测是 `(245,245,245) / (246,246,246) / (249,249,249)`，两者交界处有一条
横向色带，很突兀。

**做法：删掉 `GlassBackground` 里的两团柔光，只留 `background(colors.background)` 纯色**
（+ 可选调试棋盘格），让内容区退回与标题带完全相同的颜色。不去给标题带补柔光 —— 那样要做两套
inverse 渐变、还得跟着滚动位移变，成本高收益低。

- 删除后玻璃模糊照常工作：`drawBackdrop` 采样的是**滚动内容层**，不是背景层，柔光本来也贡献不到模糊里。
- 验证（`probe_bands.py` 沿列扫描）：竖屏计时页 x=32/540/1048 三列从 y=0 到 y=2399 **全部
  `(243,243,243)`**；深色模式整列全 `(0,0,0)`，两段色差彻底消失。

### 2. 横屏版式（`ui/util/WindowSize.kt` 新建 + `PageScaffold` / `TimerScreen`）

问题：横屏 2400×1080 下 `TopAppBar` bounds 是 `[0,63]-[2400,200]`、卡片是 `[42,305]-[2358,857]`，
内容拉满整个屏宽、左右只剩 24dp 内边距 —— 就是"缩进好丑"的来源。

- 新增 `ui/util/WindowSize.kt`：
  ```kotlin
  object PageLayout { val WideBreakpoint = 600.dp; val ContentMaxWidth = 680.dp }
  @Composable @ReadOnlyComposable fun isWideLayout(): Boolean  // LocalWindowInfo.containerSize.width.toDp() >= 600.dp
  ```
- `PageScaffold` 新增 `fun Modifier.centerPageWidth(): Modifier = widthIn(max = PageLayout.ContentMaxWidth).fillMaxWidth()`
  （顺序不能反），顶栏与列表都套上，外层 `Box(contentAlignment = Alignment.TopCenter)` 居中
- `TimerScreen` 按 `isWideLayout()` 分叉：竖屏 `TimerScreenPortrait`（原版式），
  横屏 `TimerScreenWide`（左圆环 + 右信息双栏，`ringSize = minOf(maxHeight * 0.82f, maxWidth * 0.46f)`，
  内容 `widthIn(max = 820.dp)`、按钮 `widthIn(max = 360.dp)`）
- 实测：各页横屏统一收窄居中到 `[308,0][2093,1080]`（680dp 居中）；计时页圆环 `25:00 [293,346][573,481]`
  在左、`专注 [847,218][935,282]` 与按钮行在右，双栏生效

### 3. 滑动切页（`PomodoroApp.kt` 重构 + `PagerNavigationSpring.kt` 新建）

`AppRoutes` 由 4 条一级路由改为 **1 条 `HOME` + `HorizontalPager`**（另保留 `THEME`/`ABOUT`/`LOGS` 三条二级页）：

```kotlin
object AppRoutes { const val HOME = "home"; const val LOGS = "logs"; const val THEME = "theme"; const val ABOUT = "about" }
val pagerState = rememberPagerState(pageCount = { TopLevelDestination.entries.size })  // 挂在 NavHost 外，进二级页再回来还停在原页
fun goToPage(index: Int) {   // 抄 HMC MainActivity.kt
    if (index == selectedIndex) return
    navJob?.cancel(); selectedIndex = index; isNavigating = true
    navJob = scope.launch {
        pagerState.scroll(MutatePriority.UserInput) {
            val pageSize = pagerState.layoutInfo.pageSize + pagerState.layoutInfo.pageSpacing
            val scrollPixels = (index - pagerState.currentPage - pagerState.currentPageOffsetFraction) * pageSize
            var previousValue = 0f
            animate(0f, scrollPixels, PagerNavigationSpringSpec) { v, _ -> previousValue += scrollBy(v - previousValue) }
        }
    }
}
BackHandler(enabled = isTopLevel && selectedIndex != 0) { goToPage(0) }   // 不在第一页时返回键先回计时页
```

- `PagerNavigationSpringSpec = spring(stiffness = 322.2f, dampingRatio = 32.31f / (2f * sqrt(322.2f)), visibilityThreshold = 0.5f)`
- `PomodoroTabBar` 新增 `pageFraction: () -> Float?`：返回 null 表示没在滑、指示器回到 `selectedKey` 格子；
  返回数字则指示器直接跟到 pager 的分数位置（与 `TabMotionState` 的拖动优先）
- `StatsScreen` 的刷新从 `LaunchedEffect(Unit)` 改为 `snapshotFlow { isCurrent() }.filter { it }.collect { refresh() }`
  —— pager 让页面常驻，`LaunchedEffect(Unit)` 复用后不会重跑
- 实测：竖屏 `swipe 900 1200 200 1200` 逐页滑、横屏双向滑都正常；慢速拖动时 Tab 指示器中心
  x = 918 → 946 → 970 逐帧跟手；任务页按返回键回到计时页而不是退出

### 4. 关于页 OS3 渐变背景（`ui/effect/` 新建 5 个文件 + `AboutScreen.kt` 重写）

照 HMC 的 `ui/component/effect/` 全套移植（GLSL 逐字照搬），新建：

| 文件 | 内容 |
|------|------|
| `Os3BgFrag.kt` | `const val OS3_BG_FRAG` —— GLSL：`rgb2hsv`/`hsv2rgb`/`hash`/`perlin`/`gradientNoise` + 4 点循环 smoothstep 混色 + perlin 去饱和提亮 + 抖动噪点 |
| `BgEffectConfig.kt` | `BgEffectConfig(points, colors1/2/3, colorInterpPeriod, lightOffset, saturateOffset, pointOffset)` + `PomodoroBgPreset.{Os3PhoneLight, Os3PhoneDark}` + `presetFor(isDark)` |
| `BgEffectPainter.kt` | `internal class BgEffectPainter`：`RuntimeShader` 懒加载、uniform 缓存去重、`updateColors` 在 colors1/3/2 间插值、`updatePointsAnim` 用 sin/cos 扰动 |
| `BgEffectModifier.kt` | `Modifier.bgEffectDraw(...)` + `BgEffectElement`/`BgEffectNode`：`withFrameNanos` 限 60fps，draw 顺序 `drawRect(surface)` → shader → `drawContent()` |
| `BgEffectBackground.kt` | 对外 `BgEffectBackground(isDark, dynamicBackground, modifier, bgModifier, isFullSize = true, effectBackground = true, alpha = { 1f }, content: @Composable BoxScope.() -> Unit)` |

用 miuix 的 `top.yukonga.miuix.kmp.blur.RuntimeShader`（`isRuntimeShaderSupported()` 即 `SDK_INT >= 33`），
**API 33 以下退化为纯色 Box**，不崩。

`AboutScreen` 相应重写（不再用 `PageScaffold`，自己管 `Scaffold`）：

- `scrollProgress` 由 `derivedStateOf` 从 `lazyListState.firstVisibleItemScrollOffset / logoSpacer.size` 算
- `BgEffectBackground(dynamicBackground = isCurrent(), alpha = { 1f - scrollProgress })` —— 只有本页在前台才跑 shader
- LazyColumn 首项是 `item(key = "logoSpacer")` 占位（`logoHeight + 72.dp`），Logo 区是悬浮 overlay，
  用 `graphicsLayer` 按 `scrollProgress` 淡出 + 缩放（0.05→0.60 区间，scale 最多减 8%）
- 顶栏 `SmallTopAppBar`：未折叠透明、折叠后 `colors.surface`；标题色 alpha 从 0.35 渐显到 1
- 卡片 `CardDefaults.defaultColors(cardColor, Color.Transparent)` + `Modifier.textureBlur(backdrop, RoundedCornerShape(16.dp), blurRadius = 60f, ...)`，
  低版本回退 `colors.surfaceContainer` 实色
- 四个占位卡片（检查更新 / 致谢 / 项目地址+反馈与建议 / 开源许可+第三方许可证）内容不变

验证（`probe_gradient.py` 5×7 网格采样 + distinct 计数）：
| 状态 | distinct | 结论 |
|------|---------|------|
| 横屏浅色 | 3591 | 网格全不相同 `(236,222,255)` … `(253,247,253)` |
| 竖屏浅色 | 12078 | 蓝色系渐变 |
| 深色 | 9873 | 深蓝紫 `(16,28,70)` ~ `(63,29,82)` |

同一页面两次截图颜色不同 → shader 在随时间动。关于页布局也居中到 `[308,0][2093,1080]`，与其他页对齐。

### 5. 本次踩到的点

1. `MutatePriority` 在 `androidx.compose.foundation` 包，**不是** `.gestures`；`pagerState.scroll { }` 是
   `ScrollableState` 的成员函数，**不需要 import `scroll`**。
2. `BoxWithConstraints` 的 `maxHeight`/`maxWidth` 进了 `Row` 的 lambda 会报
   `'val maxHeight: Dp' cannot be called in this context with an implicit receiver`（`RowScope` 抢了接收者）
   → 先取局部变量再进 `Row`。
3. 给 `LazyColumn` 加 `.align(Alignment.TopCenter)` **编译不过**（`Unresolved reference 'align'`），
   它不是 `BoxScope` 的直接子级 → 外面包一层 `Box(contentAlignment = Alignment.TopCenter)`。
   只加 `centerPageWidth()` 不加居中 Box 的话，横屏下列表会贴左（实测 `[0,0][1785,1080]`）。
4. `top.yukonga.miuix.kmp.squircle.SquircleKt` 在 miuix 0.9.4 里**不存在**，没有 `squircleClip`；
   圆角图标用 `graphicsLayer { clip = true; shape = RoundedCornerShape(28.dp) }`。

### 6. 验证

| 项目 | 结果 |
|------|------|
| `:app:assembleDebug` | ✅ |
| 标题带/内容区同色 | ✅ 三列全 `(243,243,243)`；深色全 `(0,0,0)` |
| 横屏双栏计时页 | ✅ 圆环在左、信息在右 |
| 横屏各页居中 | ✅ 统一 `[308,0][2093,1080]` |
| 左右滑动切页 | ✅ 竖屏/横屏双向 |
| Tab 指示器跟手 | ✅ 拖动三帧 x = 918 → 946 → 970 |
| 返回键回计时页 | ✅ |
| 关于页渐变（浅/深/横屏） | ✅ distinct 3591 / 9873 / 12078 |
| 关于页版本号 | ✅ `v1.2.0` |
| 崩溃 | ✅ `logcat -b crash` 为空 |

> 未验证：关于页列表的滚动 / logo 淡出无运行时证据 —— 竖屏 5 张卡片一屏就装下了（内容不溢出，
> 滑不动），横屏又因为开发者开关位置漂移点不到关于页。逻辑照抄 HMC、编译无误。

版本：`1.2.0`（versionCode 17）。

---

## 二·十七、阶段 11：借鉴 Tomato 的功能升级（2026-10-30，v1.2.1）

参考项目：`D:\Tomato-dev`（[nsh07/Tomato](https://github.com/nsh07/Tomato)，GPLv3，KMP）。
**只借鉴功能与交互，视觉仍保持小米澎湃（miuix）风格**——Tomato 的 Material 3 Expressive
外观（`SeededTheme` 动态取色、`CircularWavyProgressIndicator`、`ButtonGroup`、`SegmentedListItem`
等）一律没有搬过来。版本按用户要求继续 1.2.x 小版本递增，不发布 release。

从 Tomato 挑了三组功能：

| 借鉴点 | Tomato 的做法 | 本项目落地 |
|--------|--------------|-----------|
| 详细统计 | `Stat` 按「一天四时段」分桶存 `focusTimeQ1..Q4` + `breakTime` | 休息也落库（`phase` 列）+ 24 小时分桶查询，统计页出「最高产时段」 |
| 计时页增强 | 「UP NEXT」面板 + 撤销重置 Snackbar | 本轮时间线（8 段进度条）+「接下来」预告 + 撤销 |
| 每日专注目标 | `focusGoal` 滑块 | `daily_goal_minutes` + 统计页进度条 |

### 1. 数据层：休息也落库（`data/` 与 `util/`）

**动机**：原来只记专注，统计页只能数「几个番茄」，看不出「今天到底投入多久、休息多久」，
也无法算时段分布。Tomato 的 `Stat` 同时记 focus 与 break，这一条值得抄。

- 新建 `data/model/SessionPhase.kt`：`enum class SessionPhase { WORK, BREAK }`（短休长休不细分，
  统计上没差别）。
- `data/model/PomodoroSession.kt` 加列：
  `@ColumnInfo(name = "phase", defaultValue = "WORK") val phase: SessionPhase = SessionPhase.WORK`。
- 新建 `data/db/Migrations.kt`：`MIGRATION_1_2` 执行
  `ALTER TABLE sessions ADD COLUMN phase TEXT NOT NULL DEFAULT 'WORK'`；
  `AppDatabase` 的 `version` 改 2 并 `.addMigrations(Migrations.MIGRATION_1_2)`。
  `Converters` 补 `fromSessionPhase` / `toSessionPhase`（`runCatching { valueOf(value) }
  .getOrDefault(WORK)`，防脏数据崩）。
- `data/db/SessionDao.kt` 新增 4 个聚合查询（时长/时段统计的关键）：
  - `sumMinutes(status, phase, from, to)` / `sumMinutesAll(status, phase)`
  - `countAll(status, phase)`
  - `focusMinutesByHour(status, phase, from, to): List<HourBucket>` ——
    `CAST(strftime('%H', start_time / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour,
    SUM(duration_minutes) AS minutes ... GROUP BY hour ORDER BY hour`
    （时区/夏令时交给系统 SQLite，聚合下推到 SQL 侧，避免把整表读进内存）
  - 新建 `data/db/HourBucket.kt`：`data class HourBucket(val hour: Int, val minutes: Int)`
- `data/repository/SessionRepository.kt` 新增 `getDailyFocusMinutes(days)` /
  `getTodayMinutes(phase)` / `getMinutesInLastDays(phase, days)` / `getTotalFocusMinutes()` /
  `getTotalCount()` / `getFocusMinutesByHour(days)`。
  **`getFocusMinutesByHour` 固定返回 24 项、缺项补 0** —— 否则柱状图会整体左移（踩过）。
- `data/repository/TimerSessionWriter.kt` 新增 `recordCompletedBreak(startedAt, durationMillis,
  completedAt)`：`minutes < 1` 直接 return，`phase = BREAK`，**不累加任务的番茄数**
  （休息不该算进 `Task.completedPomodoros`）。常量 `MIN_BREAK_RECORD_MILLIS = 60_000L`。

> **⚠️ 连带缺陷（已修）**：休息落库后，原来的 `getTodayCount` / `countInRange` / `countAll`
> 会把「专注 + 休息」数成 2 个番茄。三个查询都补了 `phase` 参数，`SessionRepository` 的
> 四个计数方法一律传 `SessionPhase.WORK`。修前「今日 6 本周 12 累计 16」，修后与种子数据
> 完全吻合的 3 / 9 / 13。

### 2. 计时页增强（`util/TimerStateMachine.kt` + `timer/` + `ui/timer/`）

- `TimerStateMachine` 新增三个方法：
  - `upcomingPhase(): TimerPhase = nextPhase()`（预告下一阶段，`nextPhase` 原本是 private）
  - `roundTimeline(): List<TimerPhase>` —— `repeat(interval) { add(WORK); add(if (index ==
    interval - 1) LONG_BREAK else SHORT_BREAK) }`，即一整轮 focus/break 交替
  - `restore(phase, status, remainingMillis, now)` —— 撤销重置用；`COMPLETED` 按 `IDLE` 处理，
    `RUNNING` 时重算 `deadline = now + remainingMillis`
- `timer/TimerUiState.kt` 加 `upcomingPhase` / `upcomingMillis` / `roundPhases`，
  派生 `upcomingText`（`"短休 · 5 分钟"`）与 `currentPhaseIndex`（WORK→`round*2`，
  BREAK→`round*2+1`）。
- `timer/TimerController.kt`：
  - `reset(): Boolean` —— 已空闲（`status == IDLE && remainingMillis == totalMillis`）时返回
    `false`，不弹一个没意义的 Snackbar；否则存 `ResetSnapshot(phase, status, remainingMillis)`、
    记放弃、`machine.reset()`、返回 `true`
  - `undoReset(): Boolean` —— 取快照 `machine.restore(...)`，若恢复成 RUNNING 则
    `phaseStartedAt = System.currentTimeMillis() - machine.elapsedMillis`
  - `onPhaseCompleted` 重写：休息也走 `writer.recordCompletedBreak(...)`；
    `undoSnapshot = null`（阶段结束就不能再撤销上一段的 reset）
- `ui/timer/TimerScreen.kt`（约 420 行）：
  - 外层包 `Box(fillMaxSize)`，`SnackbarHost` 用
    `Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomBarInset.current + 96.dp)`
  - 「重置」按钮走 `onReset`：`viewModel.reset()` 返回 true 才
    `showSnackbar("已重置当前阶段", "撤销", false, SnackbarDuration.Long)`，
    `SnackbarResult.ActionPerformed` 时 `viewModel.undoReset()`
  - 新增 `RoundTimeline(state, modifier)`：`"本轮 N 个番茄"` + 一排等高段，
    `barHeight = if (WORK) 10.dp else 6.dp`，颜色 `current → primary` /
    `done → primary.copy(0.55f)` / `else → primary.copy(0.15f)`
  - 竖屏（圆环下、任务名下）与横屏（右栏）都插了 `RoundTimeline` 与
    `Text("接下来 ${state.upcomingText}")`

> **⚠️ Snackbar 遮挡（已修）**：最初 `bottom = LocalBottomBarInset.current + 16.dp`，
> 「撤销」按钮 bounds `[864,1969][942,2025]` 与「跳过」`[842,2007][930,2071]` **重叠 18px**，
> 点撤销会连带触发 skip 跳到短休。抬到 `+ 96.dp`（按钮行约 64dp + 间距）后
> 「撤销」变 `[864,1759][942,1815]`，不再重叠。同时 `SnackbarDuration.Short` → `.Long`
> （Short 约 4 秒，常没反应过来就消失）。

### 3. 每日专注目标（`settings/` + `ui/settings/` + `ui/stats/`）

- `settings/AppSettings.kt`：`dailyGoalMinutesKey = intPreferencesKey("daily_goal_minutes")`，
  Flow 默认 `DEFAULT_DAILY_GOAL_MINUTES = 200`，读时 `coerceIn(0, MAX_DAILY_GOAL_MINUTES = 720)`。
- `PomodoroApplication.kt`：`_dailyGoalMinutes` StateFlow + `setDailyGoalMinutes()`，
  `onCreate` 里 collect 回灌。
- `ui/settings/SettingsScreen.kt` 新增「目标」一节：`DurationSlider("每日专注目标",
  valueRange = 0f..480f, steps = 480 / 5 - 1)`，`valueText` 在 0 时显示「未设置」。
- 统计页目标卡只在 `dailyGoalMinutes > 0` 时出现，设为 0 就整块隐藏。

### 4. 统计页重写（`ui/stats/`）

新建 `ui/stats/StatsUiState.kt`：

```kotlin
enum class StatsRange(val label: String, val days: Int) { Week("近 7 天", 7), Month("近 30 天", 30) }
```

派生 `rangeFocusMinutes` / `rangeAverageMinutes` / `goalProgress` / `peakHour`
（并列时取较早的整点）。

`StatsScreen.kt`（137 → 约 400 行）五节：

1. **今天** —— 并排两张 `BigStatCard`（专注 accent / 休息）
2. **每日目标** —— `LinearProgressIndicator(progress = state.goalProgress)` + `X / Y`
3. **趋势** —— `TabRow` 切「近 7 天 / 近 30 天」+ 区间总时长 + 「共 N 天 · 日均 X」+ `BarChart`
   （`gap = if (barCount > 14) 3.dp else 8.dp`，空值留 3dp 底座）
4. **时段** —— `"最专注的时段：${hourLabel(peakHour)}"` + `HourChart`（24 根）+ `HourAxis`（标 0/6/12/18/24）
5. **累计** —— 今日/本周/累计三张小卡 + 累计专注时长与本月番茄数

`StatsViewModel.refresh()` 一次拉 9 个查询，`_state.update { it.copy(...) }` 一次性提交，
避免中间态闪烁；`setRange` 同值直接 return。

> 刷新时机沿用阶段 10 的 `snapshotFlow { current() }.filter { it }.collect { viewModel.refresh() }`
> —— pager 让页面常驻，`LaunchedEffect(Unit)` 只跑一次。

### 5. 调试开关的调整（`util/TimerState.kt`）

`TimerConfig.DebugFast` 的短休从 3 秒改成 **65 秒**、长休改成 70 秒（专注仍 5 秒）。
理由：`MIN_BREAK_RECORD_MILLIS` 会过滤不足 1 分钟的休息，休息若只配 3 秒，
这个调试开关**永远验证不到「休息落库」这条路径**——而它存在的意义正是验证数据写入。
设置页里该开关的 summary 也同步改成「专注 5 秒 / 短休 65 秒」。

### 6. 本次踩到的点

1. **休息落库会污染计数**：任何「数番茄」的查询都必须显式带 `phase = WORK`，否则一个番茄
   会被数成两个。这是本阶段最容易漏的一处。
2. **按时段聚合要返回定长 24 项**：`GROUP BY hour` 只返回有数据的整点，直接喂给柱状图会左移。
3. **Snackbar 与底部按钮行会重叠**：`LocalBottomBarInset`（100dp）只够 Tab 栏，Snackbar 还需
   再让出按钮行的高度，取 96dp 才完全错开。
4. **`SnackbarDuration.Short` 太短**：带 action 的提示用 `.Long`，否则用户来不及点「撤销」。
5. **撤销要判空操作**：已经空闲时再点重置不该弹 Snackbar，`reset()` 返回 `Boolean` 由调用方决定。

### 7. 验证

| 项目 | 结果 |
|------|------|
| `:app:assembleDebug` | ✅ |
| Room 迁移 1 → 2 | ✅ `pragma_user_version` 1→2，`phase TEXT NOT NULL DEFAULT 'WORK'` |
| 统计页时长 | ✅ 专注 1 小时 15 分钟 / 休息 15 分钟 / 目标 38% |
| 柱状图比例 | ✅ 前 5 天满高 384px、今天 126px，与种子数据一致 |
| 最高产时段 | ✅ 「上午 10 点」 |
| 计数口径修正 | ✅ 3 / 9 / 13（修前 6 / 12 / 16） |
| 撤销重置 | ✅ 重置 → 撤销 → 回到「24:54 进行中」，未误触跳过 |
| 本轮时间线 | ✅ 竖屏 8 段、横屏 8 段（专注 26px 高 / 休息 16px 高）交替 |
| 休息落库 | ✅ 快速计时全周期跑完，库中 `WORK\|1\|COMPLETED` + `BREAK\|1\|COMPLETED` |
| 每日目标 | ✅ 拖到最左「未设置」→ 目标卡整块隐藏 |
| 横屏 | ✅ 计时页双栏、统计/设置页内容区仍 `[308..2093]` |
| 深色模式 | ✅ 背景 `(0,0,0)`、卡片 `(28,28,28)`，图表正常 |
| 滑动切页 | ✅ 竖屏/横屏双向 |
| 关于页版本号 | ✅ `v1.2.1` |
| 崩溃 | ✅ `logcat -b crash` 为空 |

测试数据与调试开关在验收后已清理复位（`delete from sessions`，count = 0；
开发者模式 / 快速计时 / 棋盘背景全部关回 false）。

版本：`1.2.1`（versionCode 18）。

---

## 二·十八、阶段 12：统计页与日志页的视觉缺陷修复（2026-10-30，v1.2.2）

### 用户报的问题

> 「统计页乱七八糟了，方块之间黏在一起，还有日志页上方的按钮太大了，ERROR都竖着写了」

两个独立缺陷，都是阶段 11 新写/新改的界面带来的。

### 1. 统计页「方块黏在一起」（`ui/stats/StatsScreen.kt`）

两个原因叠加：

**(a) 章节标题与卡片间距只有 22px。** `SmallTitleDefaults.InsideMargin` 是
`PaddingValues(horizontal = 28.dp, vertical = 8.dp)`，纵向只有 8dp；而卡片用的
`Modifier.nextCard()` 只有 `padding(horizontal = 12.dp).padding(bottom = 12.dp)`，
**没有顶部留白**。两者相加仅 8dp，实测「今天」卡片底 y=666、「趋势」标题文字顶 y=688。

修法是新增一个本页专用的章节标题，把纵向间距放开：

```kotlin
/** 统计页的小标题：默认 insideMargin 只有 8dp 纵向，卡片会跟标题黏在一起，这里上下各放开一些。 */
@Composable
private fun SectionTitle(text: String) {
    SmallTitle(
        text = text,
        insideMargin = PaddingValues(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 10.dp)
    )
}
```

四处调用点全部替换：`SectionTitle("今天")` / `("趋势")` / `("时段")` / `("累计")`。

另外两个裸 `Row`（`item(key = "today")` 的两张 BigStatCard、`item(key = "total")` 的三张
StatCard）不走 `nextCard()`，原来只有 `.padding(horizontal = 12.dp)`，缺底部留白，
会让卡片直接贴住下一节标题 —— 一并改成 `start = 12.dp, end = 12.dp, bottom = 12.dp`。

**(b) TabRow 把卡片「挖了个洞」。** 这个更显眼：「趋势」卡片在截图里断成两截 ——
白块 `761..802` 与 `913..1622`，中间 `803..912`（110px ≈ 42dp）是页面背景色 `(243,243,243)`。

根因是 `TabRowDefaults.tabRowColors` 的默认轨道色取的是 `Colors.getSurface()`
（本项目浅色 `surface == background == #F3F3F3`），铺进白色卡片 `surfaceContainer` 上
就等于在卡片中间挖了一条背景色的槽；同时默认选中胶囊色是 `surfaceContainer`（白），
白胶囊压在灰轨道上也几乎看不见。修法是显式给四色：

```kotlin
colors = TabRowDefaults.tabRowColors(
    MiuixTheme.colorScheme.surfaceContainer,   // 轨道 = 卡片白，不再露出页面底色
    MiuixTheme.colorScheme.onSurfaceContainer,
    MiuixTheme.colorScheme.primary,            // 选中胶囊番茄红
    MiuixTheme.colorScheme.onPrimary
)
```

> `TabRow` 的 Modifier 参数名是 **`modifier`（单数）**，之前一度以为是 `modifiers`（复数）——
> 用 `javap -v` 读 Kotlin metadata 才能看到真实参数名
> （`C(TabRow)N(tabs,selectedTabIndex,onTabSelected,modifier,colors,minWidth,...)`）。

### 2. 日志页级别筛选按钮过大、ERROR 竖排（`ui/logs/LogsScreen.kt`）

原来 5 个按钮是不等宽的 `TextButton`，各自继承 `ButtonDefaults.MinWidth`：

```kotlin
Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    LogLevel.entries.forEach { lvl -> TextButton(text = lvl.label, ...) }
}
```

「全部 / DEBUG / INFO / WARN / ERROR」加起来的固有宽度超过 1016px 可用宽度，
最后那个 ERROR 拿到只剩 175px，被压成一根竖排
（实测 bounds `[905,536][1006,640]`，高 104px 而其他只有 52px）。

改成等分：

```kotlin
Row(
    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp)
) {
    LogLevel.entries.forEach { lvl ->
        TextButton(
            text = lvl.label,
            onClick = { level = lvl; refresh() },
            modifier = Modifier.weight(1f),
            colors = if (selected) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
            // 宽度由 weight 决定，把这几个自带的最小尺寸压到 0，
            // 否则 miuix 的默认 MinWidth 又会把行撑爆。
            minWidth = 0.dp,
            minHeight = 40.dp,
            cornerRadius = 12.dp,
            insideMargin = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
            textStyle = MiuixTheme.textStyles.footnote1
        )
    }
}
```

关键是 **`minWidth = 0.dp`**：只加 `weight(1f)` 不够，`TextButton` 的默认 `MinWidth`
仍会把子项撑到固有宽度，weight 只能分配「剩余空间」，反而更挤。

### 3. 验证

| 项目 | 结果 |
|------|------|
| `:app:assembleDebug` | ✅ |
| 统计页竖直色带（竖屏 x=540） | ✅ `867..1622` 一整条白，原先的 `803..912` 背景带消失 |
| 统计页章节间距 | ✅「今天」卡底 666 →「趋势」标题文字顶 789（原 688），约 123px ≈ 47dp |
| 统计页横屏 | ✅ 内容仍收窄居中，色带扫描无挖洞 |
| 统计页深色 | ✅ 背景 `(0,0,0)`、卡片 `(28,28,28)`，TabRow 轨道与卡同色 |
| 日志页按钮等分（竖屏） | ✅ 5 个 `clickable` 各 w=190/191、h=126，间隙 16px，右缘 1048 |
| 日志页 ERROR 不再竖排 | ✅ `ERROR` 文字 `[901,535][1006,575]`，高 40px 与其他一致（原 `[905,536][1006,640]` 高 104px） |
| 日志页横屏 | ✅ 5 个按钮各 w=331/332，右缘 2061 与内容区一致 |
| 日志页深色 | ✅ 选中胶囊 `(255,90,95)`、未选中 `(67,67,67)`（= 深色 `secondaryContainer`），文字不换行 |
| 关于页版本号 | ✅ `v1.2.2` |
| 崩溃 | ✅ `logcat -b crash` 为空 |

> 验收时临时开过开发者模式进日志页，测完已关回 false；`sessions` 表此前已清空，本轮无新增数据。

版本：`1.2.2`（versionCode 19）。

---

## 二·十九、阶段 13：对标 Tomato 的二级页 / 统计三段 / 响铃 / 备份 / 语言（2026-10-30，v1.3.0）

用户要求（原文要点）：把设置里的时长调整抽成「计时」二级页；二级页转场改「层叠、快」；删掉统计页下方的累计，全方位学习 Tomato 的统计设计（除主题），做近 7 天 / 近 30 天 / 近 1 年且柱状图可点进详情页；设置要有响铃设置、备份与恢复、语言选择（暂时只做简体中文）。

仍守阶段 11 定的边界：**只借功能与交互，视觉一律用 miuix**，不引入 Material 3 Expressive 组件。

### 1. 设置页拆出「计时」二级页

四个 `DurationSlider`（专注/短休/长休/间隔）从 `ui/settings/SettingsScreen.kt` 搬进新建的
`ui/settings/TimerSettingsScreen.kt`；设置主页只留一行 `ArrowPreference("计时", summary = "专注 25 分钟 · 短休 5 分钟 · 长休 15 分钟")`。
`DurationSlider` 从 SettingsScreen 的私有函数提到 `ui/settings/DurationSlider.kt`（`internal`），
两个页面共用，避免复制粘贴出两份不一致的滑块。

新的设置页分组：界面（主题）/ 通用（计时、响铃）/ 目标（每日专注目标）/ 数据（备份与恢复、语言）/
开发者（折叠）/ 关于。

### 2. 二级页「层叠 + 快速」转场

`PomodoroApp.kt` 的 `NavHost` 加四个转场参数，照抄 Tomato `ui/settingsScreen/SettingsScreen.kt:81-97` 的
不对称位移——新页整宽滑入、旧页只退 1/4 宽并淡出，这个「退得比进得少」就是层叠卡片的错觉来源：

```kotlin
enterTransition = { slideInHorizontally(initialOffsetX = { it }) + fadeIn() }
exitTransition = { slideOutHorizontally(targetOffsetX = { -it / 4 }) + fadeOut() }
popEnterTransition = { slideInHorizontally(initialOffsetX = { -it / 4 }) + fadeIn() }
popExitTransition = { slideOutHorizontally(targetOffsetX = { it }) + fadeOut() }
```

**不传 `animationSpec`**：Tomato 的「快」来自 Compose 默认 spring（`dampingRatio = 1.0`、
`stiffness = 400f`），显式写 `tween` 反而会变慢变钝。

### 3. 统计页：删累计、三段可点、详情页

- 删掉底部「累计」三张 `StatCard` 与 `total_time` 卡片，也删掉「趋势」里的 `TabRow` 切档器。
- `StatsRange` 从两档扩到三档：`Week("近 7 天", 7)` / `Month("近 30 天", 30)` / `Year("近 1 年", 365)`，每档带 `cardTitle`（本周 / 本月 / 今年）。
- 主页三个 `RangeCard`：标题 + 右侧「共 X」+ `ChevronForward`、大数字「每日平均专注」、`BarChart`（96dp）、轴标签；整卡 `clickable` 进详情页。
- `StatsDetailScreen.kt`（新建）四块：专注总计/每日平均双卡 → 柱状图（160dp）→ 时段分布（`HourChart` + 「最专注的时段」）→ 专注/休息比例。
- **区间按自然日算**，不是 Tomato 那种「最近 N 行有数据的日期」；`Year` 的柱状图按周合并（`focusBars` 里 `chunked(7).sum()`），否则 365 根柱在手机上没法看。
- 新增 `data/repository/DailyMinutes.kt` 与 `SessionRepository.getDailyMinutes(days)`：一次扫库同时累加专注与休息两个数组，比分别查两次省一半 IO。
- 三档区间在 `StatsViewModel.refresh()` 里用 `async` 并发读，总耗时约等于最慢那档。
- 图表抽到 `ui/stats/StatsCharts.kt`（`BarChart` / `HourChart` / `AxisLabels` / `HourAxis` / `hourLabel` / `FocusBreakRatio`），主页与详情页共用。

### 4. 响铃与振动（`service/PhaseAlerter.kt` 新建）

原来 `TimerController.onPhaseCompleted()` 里只有一个私有 `vibrate()`（400ms 单次振动），现在换成 `PhaseAlerter.alert(...)`，响铃与振动可分别开关：

- 铃声用一次性 `Ringtone`（`RingtoneManager.getRingtone`）+ `AudioAttributes(USAGE_ALARM)`，**不占用通知渠道**——计时通知是 `IMPORTANCE_LOW` 常驻静音渠道，改它的声音会连通知一起响。
- 音量单独走 `AudioManager.setStreamVolume(STREAM_ALARM, max * volume / 100, 0)`，这样「铃声音量」是应用自己的设置，不受媒体音量牵连。
- `resolveUri()` 优先级：用户选的 URI → `DEFAULT_ALARM_ALERT_URI` → `DEFAULT_NOTIFICATION_URI`。
- `ui/settings/AlarmSettingsScreen.kt`：两个开关（响铃 / 振动）+ 铃声选择（系统 `RingtoneManager.ACTION_RINGTONE_PICKER`）+ 试听 + 音量滑块（0–100%，5% 一档）。
- `AppSettings` 新增键：`ring_enabled`（默认 true）、`vibrate_enabled`（默认 true）、`ringtone_uri`（null = 系统默认闹钟）、`ring_volume`（默认 70，0–100）；`PomodoroApplication` 成对加 StateFlow / setter / onCreate collect。

### 5. 备份与恢复（`data/backup/BackupManager.kt` + `ui/settings/BackupScreen.kt`）

**没有抄 Tomato 的「整库 SQLite 文件直拷」**。它那套要先 `database.close()` → 删 `-wal`/`-shm` → 覆盖 db 文件 → **重启 App**，文件里没有任何版本字段、失败还静默。本项目改成 JSON：

```json
{ "schemaVersion": 1, "createdAt": 1793339674134, "tasks": [...], "sessions": [...] }
```

- 导出：`ActivityResultContracts.CreateDocument("application/json")`，默认文件名 `pomodoro-backup-yyyyMMdd-HHmm.json`。
- 导入：`ActivityResultContracts.OpenDocument()` 选文件 → **先弹确认对话框**（「恢复会覆盖当前全部任务与专注记录，且无法撤销」）→ 确认后才清库重写。
- 恢复后**不需要重启**：任务列表与统计页的 `observeAll` / `snapshotFlow { isCurrent() }` 刷新链路还在。

### 6. 语言选择（`ui/settings/LanguageScreen.kt`）

`AppLanguage` 枚举目前只有 `SimplifiedChinese("zh-CN", "简体中文")`，用 `CheckboxPreference` 单选 + 持久化到 DataStore（`language` 键）。**没有真的切 Locale**——那需要 `AppCompatDelegate.setApplicationLocales` 加每种语言一套 `values-*` 资源，现阶段只有一种语言，先只做选择与持久化，等第二种语言再加。

### 7. 本次踩到的点

1. **`MiuixTheme.colorScheme` 不能进 `Canvas` 的 `DrawScope`**：它是 `@Composable` 读的，在 `Canvas { }` 里用会报 `@Composable invocations can only happen from the context of a @Composable function`。要在 `Canvas` 外先把颜色取到局部变量。
2. **`ArrowPreference` 的 `endActions` 是非 null 的 `@Composable RowScope.() -> Unit`**，传 `null` 编译不过（`actual type is 'Nothing?'`）。不占位时给 `{}`。
3. **`ChevronForward` 在 `top.yukonga.miuix.kmp.icon.extended`**，不是 `.icons.core`；配套 `top.yukonga.miuix.kmp.icon.MiuixIcons` 与 `top.yukonga.miuix.kmp.basic.Icon`。
4. **详情页复用主页的 ViewModel**：`StatsDetailScreen` 与 `StatsScreen` 都调 `viewModel()` 且在同一 NavGraph 作用域，点进详情不会重新查库。

### 8. 验证

| 项目 | 结果 |
|------|------|
| `:app:compileDebugKotlin` / `:app:assembleDebug` | ✅ EXIT=0，APK 17891582 字节 |
| 设置页新结构 | ✅ 界面/通用(计时·响铃)/目标/数据(备份·语言)/开发者/关于 全部到位 |
| 计时二级页 | ✅ 专注时长 25 分钟、短休 5 分钟、长休 15 分钟、长休间隔 4 个番茄、计时通知 |
| 响铃二级页 | ✅ 两个开关 + 「当前：系统默认闹钟」+ 试听 + 铃声音量 70% |
| 语言二级页 | ✅ 简体中文（勾选）+「当前唯一提供的语言」+「更多语言 / 后续版本会补充」 |
| 备份页 | ✅ 导出/恢复两行 + 三条说明 |
| 统计页三段 | ✅ 本周 / 本月 / 今年三张卡，各带「共 X」与大数字；累计区已删 |
| 统计详情页 | ✅ 点「本周」进详情：专注总计 1 小时 15 分钟、每日平均 10 分钟、时段「上午 7 点」、比例 94%/6% |
| 备份导出实测 | ✅ 写出 `pomodoro-backup-20261030-1354.json`，含 1 个任务 + 3 条会话（含 phase 字段） |
| 备份恢复实测 | ✅ 清库后导入，`tasks=1 / sessions=3` 全部还原，统计页立即显示 25 分钟/5 分钟 |
| 响铃实测 | ✅ 快速计时跑完一个番茄，logcat 出现 `Ringtone: Successfully created local player` |
| 快速计时落库 | ✅ `WORK|1|COMPLETED` 正常写入 |
| 层叠转场 | ✅ `animator_duration_scale = 10` 慢放后连拍四帧，卡片白色块 x 区间从 `(40,1040)` → `(10,1010)` → `(0,950)`，旧页确实在向左退 1/4 宽并淡出 |
| 横屏 | ✅ 计时二级页与统计页内容区仍收窄居中（文字节点 x 382..1998，与 680dp 居中 + 28dp 标题缩进吻合） |
| 深色模式 | ✅ 背景 `(0,0,0)`、卡片 `(28,28,28)` |
| 关于页版本号 | ✅ `v1.3.0` |
| 崩溃 | ✅ `logcat -b crash` 为空 |

> 验收后已清空 `sessions` / `tasks`、删掉 `/sdcard/Download/pomodoro-backup-*.json`、关掉开发者模式与快速计时、`animator_duration_scale` 复位为 1。
> 真机 `bb5835d2` 在本轮构建时已断开，**v1.3.0 尚未装到真机**。

版本：`1.3.0`（versionCode 20）。

---

## 二·二十、阶段 14：对标 Tomato 的计时语义 / 响铃 / 统计交互 / 切页性能（2026-10-30，v1.4.0）

用户这次给了 12 条，原话：「我无非让你把tomato的功能搬过来到Miuix风格而已，有这么难吗？你不能好好完整学习tomato源码并完善好我的项目吗？」。
边界仍是**只借功能与交互，视觉一律 miuix**——所以图表还是自绘 Canvas，没有引入 Tomato 用的 Vico。

### 1. 切页卡顿（第 1 条）

先量了基线（`dumpsys gfxinfo`，模拟器 swiftshader）：滑页 65 帧 / Janky **90.77%** / 50th **105ms**；
`framestats` 显示组合+布局 30–45ms、`issueDrawCommands→SwapBuffers` 50–65ms，**GPU 只要 4–8ms，慢在 CPU 侧**。
页内滚动一样慢，所以不是 pager 曲线的问题。

真凶是 `PageScaffold`：每页**无条件**挂一层全屏 `progressiveTextureBlur`（顶栏），
外加整页 `layerBackdrop` 离屏录制；pager 里常驻两页，等于每帧多合成两屏。

改法（`ui/util/PageScaffold.kt`）：
```kotlin
val barOverlapsContent by remember(scrollBehavior) {
    derivedStateOf {
        val state = scrollBehavior.state
        state.heightOffsetLimit > 0f && state.heightOffset / state.heightOffsetLimit > 0f
    }
}
// topBar: BlurredPageBar(backdrop, enabled = barOverlapsContent) { ... }   // 不启用时铺 surface 实色
// body  : val contentLayer = if (backdrop != null && barOverlapsContent) backdrop else null
```
**一个布尔同时管模糊与录制**——只关一个是纯浪费；`derivedStateOf` 保证只有「开始收起/回到顶部」才重组。

结果：滑页 **289 帧 / Janky 8.65% / 50th 21ms**；Tab 点击导航 **168 帧 / Janky 9.52% / 50th 18ms**。

### 2. 计时结束等按停 + 自动开始开关（第 2 条）

学 Tomato 的 `expireIntervalIfDue()`：`advanceTimer(startNextInterval = false)` 后 `timerRunning = false`，
即**推进到下一阶段的显示、但倒计时停住等用户**。

- `TimerStateMachine.advance(now, autoStart: Boolean = false)` —— 默认值从 `true` 改成 `false`；
  `skip()` 显式传 `true`（跳过 = 继续跑）。
- `TimerController` 新增 `private var alarmRinging = false`（**不进状态机**，它是「有提醒等用户处理」的 UI 事实）；
  新增 `dismissAlarm(startNext = app.autoStartNext.value)`。
- `onPhaseCompleted()` 顺序：**先落库 → `advance(autoStart = false)` → `alarmRinging = true` → `alert()`**。
- 三处入口统一走 `dismissAlarm()`：全屏 `AlarmOverlay`、通知栏「停止闹钟」action、`toggle()`（按开始 = 我听见了）。
- 闹钟响着时 `afterStateChange()` 的 IDLE 分支**不能 `stopService()`**，否则锁屏后通知栏按钮消失。
- 设置：计时二级页新增「行为」分组 + `SwitchPreference("自动开始下一阶段")`，默认 **false**
  （对应 Tomato 的 `autostartNextSession`，存在 topic 表里、默认 false；**读取发生在按停那一刻**）。

### 3. 耳机模式（第 3 条）

与 Tomato 完全一致——**不做 AudioManager 路由**（全仓搜 `isSpeakerphoneOn` / `AudioDeviceInfo` / `BECOMING_NOISY` 零命中），
只是把 `AudioAttributes` 的 usage 在 `USAGE_ALARM` ↔ `USAGE_MEDIA` 之间换、音量目标流从 `STREAM_ALARM` 换到 `STREAM_MUSIC`。

实测（`adb shell dumpsys audio` 抓播放中的 MediaPlayer）：
- 关：`usage=USAGE_ALARM content=CONTENT_TYPE_SONIFICATION`（piid:103）
- 开：`usage=USAGE_MEDIA content=CONTENT_TYPE_SONIFICATION`（piid:119）

### 4. 振动可调（第 4 条）

`AppSettings` 新增 `vibration_on_millis` / `vibration_off_millis` / `vibration_amplitude`
（默认 1000 / 1000 / -1 = 系统默认；范围 10–5000ms、2–255）。
波形 `longArrayOf(0, on, off, on)` + `repeatCycles = -1`（一直震到按停）；
`amplitude < 0 || !hasAmplitudeControl()` 时走**不带 amplitudes 的重载**（否则部分 ROM 把 -1 当 0 直接静音）。
响铃页新增「振动」分组三个滑块 + 「试听振动」；强度滑块仅 `hasAmplitudeControl()` 时渲染，整块仅 `hasVibrator` 时渲染。

### 5. 每日目标每分钟可调（第 5 条）

`DurationSlider("每日专注目标", 0f..720f, steps = 0)` —— `steps = 0` 即连续拖动、每分钟可停；上限 480 → 720。
整块从设置主页搬进「计时」二级页（设置页删掉「目标」分组）。

### 6. TAB 栏折射闪烁（第 6 条）

根因：`glassBackdrop` 只有 `blur()`，没有内容混合策略——胶囊只是个糊掉的半透明色块，
背后滚动的文字在边缘留半清晰残影，就是用户说的「因折射而不断闪烁」。

学 HyperModifier 的 `glassOpticalBackdrop`，但 miuix 0.9.4 **没有 `kmp/glass` 包**（只有 anim/basic/color/icon/interfaces/layout/overlay/theme/utils/window），
所以手搓：
- 新建 `ui/glass/GlassRefractionShader.kt`：AGSL 全文照搬（SDF → 法线 → 折射位移 + 色散 + rim 高光 + 方向光 + 噪点），
  只改了 key 名（`pomodoro_glass_capsule_lens_v1`，避免与 HyperModifier 的 `deadliner_glass_capsule_lens_v4` 撞名）。
- `Glass.kt` 的 `glassBackdrop(..., refraction: Boolean = false)`：`effects { blur(...); if (refraction) applyRefraction() else noiseDither(0.08f) }`。
- `applyRefraction()` 里 **`content_origin` 必须读 `blur()` 回写的 `padding`**，所以必须放在 `blur()` 之后调用。
- 只有 Tab 栏传 `refraction = true`（页面顶栏是全宽矩形，加折射反而怪）。

实测：开开发者「棋盘背景」后截 Tab 栏，胶囊边缘出现清晰折射轮廓与方向性高光，棋盘格在边缘被透镜推开、中间被彻底糊掉。

### 7. 勿扰模式（第 7 条）

新建 `service/DndController.kt`：`hasAccess` / `openAccessSettings` / `setEnabled` / `restoreIfApplied`。
- 用 `INTERRUPTION_FILTER_PRIORITY`（**不是 TOTAL_SILENCE**，与 Tomato 一致，避免吞掉来电）。
- `TimerController.applyDnd()`：只在「专注 + RUNNING」时拦消息，休息/暂停立即恢复。
- `restoreIfApplied` 记 `appliedByUs`，**不擅自关用户自己开的勿扰**。
- 未授权时点开关 → **直接跳系统授权页且不写设置**（避免「开关开着但功能没生效」）。
- Manifest 加 `ACCESS_NOTIFICATION_POLICY`。

实测：授权前 `settings get global zen_mode` = 0，授权后开始计时 → 1；日志页有 `勿扰 -> true` / `勿扰 -> false`。
（`cmd notification allow_dnd` 与 `appops set ... ACCESS_NOTIFICATION_POLICY` 在 API 37 都报错，只能手点授权。）

### 8. 通知整轮进度 + 简化进度开关（第 8 条）

`TimerStateMachine.roundProgress()` 新增（整轮 = 本轮所有专注+休息的累计进度，返回 `elapsed to total`）。
`TimerController.notificationState()` 的 `progressPercent` 由 `app.simplifiedProgress.value ? progress : roundProgress` 决定，
**默认走整轮**（对应 Tomato 的 `SINGLE_PROGRESS_BAR` 默认 false）。计时设置新增「简化进度显示」开关。

实测：`dumpsys notification` 的 `android.progress` 默认 `Integer (2)`（整轮），打开开关后 `Integer (14)`（当前阶段）。

### 9. 关于页分段淡出（第 9 条）

照 HyperMusicCover `AboutPage.kt` 拆成三段**互不重叠**的区间，上滑时「版本先消失 → 标题再消失 → 图标最后消失」：
- 版本号：`((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)` → alpha
- 标题：`((scrollProgress() - 0.20f) / 0.15f)` → alpha + `scale = 1f - p * 0.05f`
- 图标：`((scrollProgress() - 0.35f) / 0.15f)` → alpha + scale，**裁剪与淡出合并在同一个 `graphicsLayer` 里**（少一次离屏合成）

（原来是整块 Column 一个 `((scrollProgress() - 0.05f) / 0.55f)`，三者一起淡出。）

实测：竖屏 1080x2400 下关于页刚好一屏滑不动，用 `adb shell wm size 1080x1500` 压小屏后连拍，
`stage1` 时版本已消失、标题变淡、图标仍在；再滚图标也消失。测完 `wm size reset` + `wm density reset`。

### 10. 柱状图点击显示分钟（第 10 条）

`BarChart` / `HourChart` 加 `pointerInput { detectTapGestures }` + 自己算命中：
`step = barWidth + gapPx`、`index = (offset.x / step).toInt().coerceIn(0, barCount - 1)`（`HourChart` 用 `slot = chartWidth / 24f`）。
气泡 `BarTooltip`：`surfaceContainerHighest` + 8dp 圆角，x 按柱中心对齐并夹在图表边界内。

**刻意与 Tomato 相反**：Tomato 的 Vico `ShowOnPressMarkerController` 是按下即显、抬手即消失；
本项目做成「点一下保持显示、再点同一根才收起」（用户要的是「按一下能看见多少分钟」）。
为此 `RangeCard` **不再整卡 clickable**，只有标题行可点——两个点击区叠着会抢事件。

### 11. 主页时间加粗显大（第 11 条）

`FontWeight.Light` → `SemiBold`，上限 56sp → 64sp，并加 `fontFeatureSettings = "tnum"` 等宽数字防跳。
**注意 miuix `Text` 没有 `fontFeatureSettings` 参数**，必须走 `TextStyle`。

### 12. 统计页永久记录卡（第 12 条）

新增 `LifetimeCard`（`SessionRepository.getTotalFocusMinutes()` + `getTotalCount()`），
与 Tomato 的 Lifetime 卡一致**不可点击**：标题「永久记录」+ `headline1` 大数字 + 「累计专注」+ 「共完成 N 个番茄」。

### 13. 顺带修掉的既有 bug：快速计时开关无效

`PomodoroApplication.onCreate` 里 `settings.timerConfig.collect { _timerConfig.value = it }`
在**任何**设置写入时都会重发（值是从 prefs 读出来的 25/5/15），于是用户一改别的开关就把内存里的
`TimerConfig.DebugFast` 冲掉。
修法：加 `_fastTimerEnabled: MutableStateFlow<Boolean>` + `private var persistedTimerConfig`；
collect 里 `persistedTimerConfig = config; if (!_fastTimerEnabled.value) _timerConfig.value = config`；
`setTimerConfig` 先 `persistedTimerConfig = config; _fastTimerEnabled.value = false`；
`SettingsScreen` 的 `fastTimer` 从本地 `remember` 改成 `app.isFastTimerEnabled.collectAsStateWithLifecycle()`。

### 14. 验证

| 项目 | 结果 |
|------|------|
| `:app:compileDebugKotlin` / `:app:assembleDebug` | ✅ 全程 EXIT=0（改了 8 轮，每轮都过） |
| 切页性能（滑页） | ✅ 65 帧/90.77%/50th 105ms → **289 帧/8.65%/50th 21ms**（v1.4.0 定版重测 117 帧/13.68%/50th 27ms，仍在 15% 以内） |
| 切页性能（Tab 点击导航） | ✅ **168 帧/9.52%/50th 18ms** |
| 等按停（第 2 条） | ✅ 快速计时 5 秒跑完 → 全屏「计时结束」浮层停住；点一下才进短休 |
| 自动开始开关 | ✅ 开着：按停即进短休（`01:02 进行中`）；关掉：浮层文案变「停止后将自动开始长休」，按停后停在起点（`已暂停`） |
| 耳机模式 | ✅ `dumpsys audio` 的 `usage` 随开关在 `USAGE_ALARM` ↔ `USAGE_MEDIA` 切换 |
| 振动设置 | ✅ 时长/间隔/强度三滑块 + 试听；模拟器有 `AMPLITUDE_CONTROL` 所以强度滑块渲染，试听不崩 |
| 每日目标 | ✅ 拖到 661 分钟（连续值，不再 5 分钟一档） |
| 勿扰 | ✅ 未授权时跳系统 Modes access 页；授权后开始计时 `zen_mode` 0 → 1；暂停恢复 |
| 通知整轮进度 | ✅ `android.progress` 默认 2（整轮），开「简化进度显示」后 14（当前阶段） |
| 关于页三段淡出 | ✅ `wm size 1080x1500` 后连拍：版本先消失 → 标题变淡 → 图标最后消失 |
| Tab 栏折射 | ✅ 棋盘背景下可见折射轮廓与方向性高光 |
| 柱状图气泡 | ✅ 点「本周」最右实柱 → 气泡「今天 / 3 分钟」并保持显示 |
| 永久记录卡 | ✅ 「3 分钟 累计专注」+「共完成 3 个番茄」，卡片撑满宽度 |
| 崩溃 | ✅ `logcat -b crash` 为空 |

> 测试环境：模拟器 `pomodoro_api37`（Android 17 / API 37，1080x2400 @420dpi，swiftshader 软渲染）。
> 真机仍未接入，**v1.4.0 尚未装到真机**。

版本：`1.4.0`（versionCode 21）→ 本轮升到 `1.4.1`（versionCode 22），详见下一节。

---

## 二·二十一、debug 小版本：统计图标 / 备份页宽度 / 流畅度（2026-10-30 深夜，v1.4.1）

三个用户反馈的小问题，全部改完并逐项量化验收。

### 1. 统计页图标：购物袋 → 柱状图

原 `TopLevelDestination.Stats` 用的是 `MiuixIcons.Store`（购物袋）。把 `miuix-icons-android:0.9.4` 的
`top.yukonga.miuix.kmp.icon.extended` 里 132 个图标全列出来逐个排查过，**没有任何柱状图 / 折线趋势图标**
（Report / Weeks / Months / Years / Sort / Layers / AppRecording / MindMap / GridView / ListView / Tune / Sidebar
都不是）。也试过从 class 字节码的常量池里抠 pathData 字符串来自动比形状 —— 失败：miuix 用
`PathNode$MoveTo/LineTo/QuadTo/Close` 逐条 `new`，坐标全是 `ldc float` 立即数，常量池里没有可读路径。

所以自绘了一个 `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\navigation\StatsBarIcon.kt`：
24×24 viewport 的 `ImageVector`，三根等宽递增圆角柱（`BAR_WIDTH = 4.8f`，left = 3.2 / 9.6 / 16.0，
top = 13.2 / 8.8 / 4.4，底边统一 19.6，圆角半径 1.4，用 `arcTo(..., isPositiveArc = true)` 倒角）。
接入点 `PomodoroApp.kt` 的 `TopLevelDestination.icon()`：`Stats -> StatsBarIcon`。

**验收（像素分析，模型不能读图，走 `screencap` + PIL 逐列找墨迹）**：统计图标区域裁 `(555,2240)-(730,2315)`，
按连续列合并成段得到 **3 段，高 19 / 31 / 44px、各宽 14px、底边都对齐 y=71** —— 正是三根递增柱。
脚本：workspace 的 `_pix.py`。

### 2. 备份与恢复页：下方提示框右边少一截

实测（`uiautomator dump` 的 bounds）修复前：

| 卡片 | bounds | 宽度 |
|------|--------|------|
| 导出备份 | `[32,426][1048,626]` | 1016 |
| 从备份恢复 | `[32,752][1048,952]` | 1016 |
| 提示文字 | `[32,984][930,1256]` | **898（右边少 118px）** |

根因就是「Card 里没有 `fillMaxWidth()` 的子元素 → miuix Card 收缩到内容宽度」这条老坑（同
`LifetimeCard`）。`BackupScreen.kt` 的 `item(key = "hint")` 改成
`Card(modifier = Modifier.nextCard().fillMaxWidth())`。

**验收**：修复后提示卡 bounds `[32,984][1048,1256]`，宽 1016，与上面两张完全一致。

### 3. 流畅度：冷启动 + 快速切页

两个独立问题，分开治。

**(a) 快速切页卡顿 —— 真凶是「滑到哪页才组合哪页」**

一开始怀疑是 App 内容层的全屏 `layerBackdrop`（每帧离屏录制）。**实测推翻了**：去掉它 janky
13.04% / 11.76% / 13.74%，与基线 12.7% 无差别 —— 早先「67%→46%」的对比是被 gfxinfo 的 legacy 口径污染的假象。
（顺带修了 `_bench_switch.ps1` 的过滤正则：原来只匹配到 `Janky frames (legacy)`，漏掉现代口径
`Janky frames: N (x%)`，**两个口径必须区分，对比一律用现代口径或 50th**。）

atrace 剖析（`atrace -t 7 -b 32768 -a com.david.pomodoro gfx view sched freq`，注意 `E|` 事件不带名字要无条件
出栈配对、线程归属按 TGID 而非任务名）显示每个动画帧的结构都是
`animation → Recomposer:animation → AndroidOwner:measureAndLayout`，其中夹着目标页的首次
`Compose:recompose` + `applyChanges`。三组 A/B：

| `beyondViewportPageCount` | janky | 50th | 90th | Missed Vsync | 冷启动 |
|---|---|---|---|---|---|
| 0 | 23.3% | 28ms | 81ms | 11 | — |
| 1（原值） | 12.7% | 21–26ms | 48ms | 4–7 | 1330ms |
| 3（全常驻） | **4.8%** | 26ms | **32ms** | **0** | 1710ms（+380ms）|

`beyond = 3` 切页极好但冷启动崩。**最终方案：延迟 + 分拍预组合。**

```kotlin
var beyondCount by remember { mutableIntStateOf(1) }
LaunchedEffect(Unit) {
    withFrameNanos { }
    withFrameNanos { }
    delay(800)          // 等用户已经在看静止的计时页
    beyondCount = 2
    withFrameNanos { }
    withFrameNanos { }  // 分两拍，否则「组合相邻两页」全挤进同一帧（实测那一帧 223ms）
    beyondCount = 3
}
```

**结果：切页 janky 12.7% → 4.8%，90th 48ms → 34ms，Missed Vsync 0；冷启动只 +45~85ms。**

**(b) 冷启动**

先合并了设置流：`PomodoroApplication.onCreate` 原本开 **19 条** `appScope.launch { settings.xxx.collect {} }`
（`AppSettings` 里每条设置都是独立的 `data.map {}`，各建一次上游订阅），改成
`AppSettings` 新增一条 `val snapshot: Flow<AppSettingsSnapshot>` 一次读出全部字段 + `onCreate` 里只开 1 条协程分发。
冷启动 1401/1479 → 1359/1379/1431ms，**改善很小 —— 说明冷启动主因不在设置流**。

atrace 看首帧（约 790ms）的构成：`Compose:initializeView 77ms` + `Compose:recompose 43ms` +
`measure/AndroidOwner:onMeasure 206ms` + `layout 58ms` + `draw 35ms`。另外还有一帧纯
`postAndWait ~510ms` —— 那是 swiftshader 软件渲染等 GPU 栅栏的固有代价，**真机上不存在**。

首帧之后约 0.8s 还有一个 200–224ms 的长帧（结构固定：`Recomposer:recompose ~102ms` 里的 7–8 次
recompose + `measureAndLayout ~97ms`）。已排除：无限动画（全项目 0 处 `rememberInfiniteTransition`）、
Tab 指示器（index 不变直接 return）、`FoldUnder`、`BgEffectBackground` 的颜色动画；关掉系统动画缩放后它
只从 222ms 降到 138ms，**不是动画时钟问题**。热启动（TotalTime 53ms、1 帧）无此现象，是冷启动专属。

**（2026-10-31 补：真凶找到了 —— `NavHost` 给起始页也播了进入转场）**

`PomodoroApp.kt` 的 `NavHost` 里 `enterTransition` 写的是
`slideInHorizontally(initialOffsetX = { it }) + fadeIn()`，**无条件生效 —— 包括冷启动进 HOME 那一次**。
于是一进应用，整棵内容树就在一场"从右侧滑入 + 淡入"的转场里，动画每一帧
`animation → Recomposer:animation → AndroidOwner:measureAndLayout` 都要重新测量全部内容
（实测 306–411ms）。**用户看不到任何滑动**（HOME 是初始页，没有可对比的上一页），只感觉"刚进应用卡一下"。

修法（`PomodoroApp.kt:248-258`）：起始页不播进入转场。

```kotlin
enterTransition = {
    if (initialState.destination.route == AppRoutes.HOME) {
        EnterTransition.None
    } else {
        slideInHorizontally(initialOffsetX = { it }) + fadeIn()
    }
},
```

`exitTransition` / `popEnterTransition` / `popExitTransition` 一律不动 —— 二级页转场照旧。

修后同一会话实测：

| 指标 | 修前 | 修后 |
|------|------|------|
| 冷启动 TotalTime（6 次 median） | 3118ms | **2096ms**（约 −35%） |
| 首帧 | 1698.90ms | **1381.18ms** |
| 首帧后第二帧 | 636.22ms | **254.90ms** |
| 第二帧里的 `measureAndLayout` | 328–411ms | **131ms** |

顺带确认：这段时间**冷启动的绝对数字会漂**（同一 APK 同一会话从 2763 一路漂到 3118–3500ms，
重装/重启模拟器后又回到低值），所以 `am start -W` 的绝对值只能**同会话内 A/B 对比**，
跨时段比较要看 atrace 的逐帧结构。

**同一轮被证伪的假设（别重试）**：
- `beyondViewportPageCount` 启动值改 0（只组合首页）→ 冷启动反而更差（3068 vs 2798 同会话），
  切页 janky 也从 4.76% 退到 12.43%。`1 → 延迟放到 3` 已是最优。
- `settings.snapshot` 首次发射触发重组 → 在 collect 前插 `delay(4000)`，那个 666ms 帧照样出现。
- 预组合代码自身 → `delay(800)` 改 `delay(2500)`，678ms 帧仍在。
- `BgEffectBackground` / `BgEffectModifier`（确实每帧 `withFrameNanos` + `invalidateDraw`，
  但全项目只被 `AboutScreen.kt:142` 用，与启动无关）。


### 本轮实测汇总

| 指标 | 改前 | 改后 |
|------|------|------|
| 切页 janky（现代口径） | 12.7% | **4.8%** |
| 切页 90th | 48ms | **34ms** |
| 切页 Missed Vsync | 4–7 | **0** |
| 冷启动 TotalTime | 1330–1479ms | **1375–1452ms**，10-31 修掉 HOME 进入转场后再降到 median 2096ms（同会话起点 3118ms） |
| 备份提示卡宽度 | 898px | **1016px** |
| 统计图标 | 购物袋 | **三根递增柱** |

> 所有数字都是 swiftshader 软件渲染的模拟器（`emulator-5554`，Android 37，1080×2400@420dpi，60Hz），
> 绝对值不代表真机；其中约 510ms 的 `postAndWait` 真机上没有。**真机仍未接入。**

### 4. 顺带修掉的两条遗留单测

`TimerStateMachineTest` 有 2 个用例从阶段 14 起就是红的 —— 阶段 14 给
`TimerStateMachine.advance(now)` 加了 `autoStart: Boolean = false` 参数（到点不再自动开跑，
要等用户按停），但测试还按老语义调用，于是 `advance_afterCompletion_autoStartsShortBreak`
期望 `RUNNING` 拿到 `IDLE`、`fourthWorkSession_leadsToLongBreak` 在 `TimerStateMachineTest.kt:113`
的 `assertTrue` 挂掉。

修法：测试里显式传 `autoStart = true`，另补一个 `advance_withoutAutoStart_staysIdle` 锁住新语义
（默认停在 `IDLE` + 阶段已切换）。现在 **16/16 全绿**。

---

## 二·二十二、体验反馈第二轮：关于页 / 启动图 / 二级页转场（2026-10-31，v1.4.2）

用户真机体验后提了四条（原文见下），本轮逐条处理。前一轮（二·二十一）已经验收的
统计图标与备份页宽度**本轮复查仍然正常**（备份页三张卡实测均为 1016px）。

> 用户原话（2026-10-31）：
> 1. 刚进应用还是会卡一下（时间很短）才出现 TAB，不像我之前提的 hypercovermusic 和
>    hypermodifier 可以快速加载，这是为什么？设计不同吗？
> 2. 当加载出 TAB 的一瞬间按 TAB 的按钮切换页面会卡一下（也是时间很短），后面就不卡了（加载完成？）
> 3. 切换页面的动作还是很不自然，而且很卡（举例，在统计页打开详情的动画和设置页点击计时选项），
>    不像 hypercovermusic 和 hypermodifier 它们丝滑动画，学习一下？还是说设计不一样，移植不了？
> 4. 关于页上方的图标、APP 名称和版本号会悬浮在页面上方，下方文字和选项往下滑时，
>    图标、APP 名称和版本号还是会悬浮在文字和选项上方，学习 hypermodifier，
>    直接随着下滑渐变消失并切换背景吧。

### 1. 关于页头部不消失（问题 4）

**根因不是淡出代码写错，而是页面根本没有滚动空间。** `AboutScreen.kt` 的三段淡出
（图标 / 标题 / 版本号）靠 `scrollProgress` 驱动，而 `scrollProgress` 来自
`LazyColumn` 的 `firstVisibleItemScrollOffset`。关于页内容总高约 754dp，短于屏幕可用高度，
`LazyColumn` 压根不滚 → `scrollProgress` 恒为 0 → 淡出永远不触发，视觉上就是「一直悬浮」。

实测证据：`uiautomator dump` 里 `scrollable` 计数为 **0**；滑动前后「番茄钟」
`[404,610][677,742]` 与 `v1.4.1` `[492,764][589,807]` 的 bounds 完全不变。
把窗口压矮（`adb shell wm size 1080x1500`）制造溢出后 `scrollable` 变 1，滑动后
「番茄钟」与头部 `v1.4.1` **从 dump 里彻底消失**（alpha=0）—— 证明淡出逻辑本身是对的。

修法：
- 在 `license` 卡之后补两张卡：`build`（版本 / 版本号 / 包名）与 `tech`
  （界面 Jetpack Compose + Miuix / 数据 Room + DataStore / 最低版本 Android 8.0（API 26）），
  新增 `InfoRow(label, value)`。这几行本身就是反馈问题时最常被问到的信息，
  副作用才是让页面能滚、淡出真的发生。
- 顶栏背景从 `if (collapsed) surface else Transparent` 的硬切改成
  `surface.copy(alpha = (scrollProgress / 0.35f).coerceIn(0f, 1f))` 渐入，
  删掉不再使用的 `val collapsed`。

### 2. 冷启动：启动图留到内容就绪（问题 1）

照 HyperMusicCover 的 `holdSplashUntilContentIsReady` 移植：

`MainActivity.kt`
- `@Volatile private var uiReady = false`；
- `onCreate` 里 `enableEdgeToEdge()` → `requestNotificationPermissionIfNeeded()` →
  `holdSplashUntilContentIsReady(splashIsShowing = savedInstanceState == null)` → `setContent`；
- `holdSplashUntilContentIsReady` 用 `findViewById<View>(android.R.id.content).viewTreeObserver
  .addOnPreDrawListener { if (!uiReady) return false; ...removeListener; return true }`
  —— **拒绝绘制**，系统启动图就一直挂着，于是启动路径从「启动图 → 空白 → UI」变成
  「启动图 → UI」；
- `splashIsShowing = savedInstanceState == null`：配置变更（旋转 / 深色切换）时没有启动图可留，
  拦下来只会多一帧黑屏；
- `fun markUiReady()` 由 `PomodoroApp` 在首个 `LaunchedEffect` 里调用
  （`(LocalView.current.context as? MainActivity)?.markUiReady()`，用 LocalView 而不是
  Activity 强转，预览/测试里没有 MainActivity）。

**`SPLASH_HOLD_MAX_MS` 必须大于预组合耗时**：原来是 1500ms，实测它会**先于** `markUiReady`
触发，等于把启动图提前撤掉 —— 而 `beyondViewportPageCount` 从 1 放到 3 的那一帧
在 +1.75s 才开始、耗时 1277ms，正好暴露在用户眼前。**这就是「刚进应用卡一下才出现 TAB」的真身。**
现在给到 4000ms（纯逃生舱），并把 `beyondCount` 改成 1 → 2 → 3 分两拍放开，
把单帧 1277ms 拆成两半。这两拍都藏在启动图后面。

### 3. TAB 刚出现就点会卡（问题 2）

同一根因：早先的折中是「先 1，等 800ms 再分两拍放到 3」，那两拍（实测 121ms + 141ms）
恰好落在用户刚看到 TAB、手指按下去的瞬间。现在改成启动图还盖着的时候就放完，
TAB 露出来时四页已经全在内存里。

`_bench_early_tap.ps1`（`am start -W` 后立刻连点 4 次 Tab）实测：
**107–109 帧 / janky 3.74%–4.67% / 50th 25ms / 90th 32–34ms**，与稳态切页的 4.76% 持平。

### 4. 二级页转场不自然且卡（问题 3）—— 本轮最大的发现

**测量方法先踩了一个坑**：`_bench_nav.ps1` 用固定坐标点二级页入口。中途几次改动
（空 topBar、空 HOME）后页面布局变了，点击落空、导航根本没发生，帧数从 127 掉到 54–61，
看起来像「大幅改善」，其实是假象。**所以后来重写了 `_bench_nav3.ps1`，每轮都用
`uiautomator dump` + `_has.py` 验证「确实到了目标页」，`navigated=True` 才采信数字。**

可信基线（单次导航，已验证导航发生）：`frames 11–15 / p50 28–32ms / p90 113–200ms`。
280ms 的动画只画出 14 帧（应约 17 帧），每帧 30ms 起。

atrace 长帧调用树固定是：
```
Choreographer#doFrame
  + animation → Recomposer:recompose  ~15ms
  + traversal → draw-VRI → Record View#draw()
      → AndroidOwner:measureAndLayout  140–312ms   ← 真凶
          Compose:recompose 只占 9–20ms，剩下全是纯 measure/layout
```

**试过但全部无效的六组 A/B（别重试）**：只留 fade、完全无转场（`Enter/ExitTransition.None`）、
二级页期间保留 bottomBar 槽位、二级页不挂 `layerBackdrop`、`PageScaffold` 的
`rememberPageBackdrop()` 返回 null、`sizeTransform = null`、tween 替代 spring、
只留 enter 转场。结果全部落在 20%–50% 区间，没有一组改善。

**真正的根因**：`NavHost` 的 `slideInHorizontally` 底层是 `Modifier.offset { }` ——
**布局阶段**修饰符，动画期间每帧都要重新 place，而 place 会连带触发
`AndroidOwner:measureAndLayout`（整棵页面树重测）。

**修法：把滑动搬到绘制阶段。** 新增 `ui/util/SlideInPage.kt`：
```kotlin
@Composable
fun SlideInPage(modifier: Modifier = Modifier, durationMillis: Int = 280, content: @Composable () -> Unit) {
    val offset = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        offset.animateTo(0f, tween(durationMillis = durationMillis, easing = FastOutSlowInEasing))
    }
    Box(modifier.fillMaxSize().graphicsLayer { translationX = offset.value * size.width }) { content() }
}
```
所有二级页（THEME / TIMER_SETTINGS / ALARM / BACKUP / LANGUAGE / STATS_DETAIL / ABOUT / LOGS）
的 `composable {}` 内容都包进 `SlideInPage`，同时把 `NavHost` 的
`enterTransition` / `exitTransition` / `popEnterTransition` 设为 `None`，
只保留 `popExitTransition`（返回时页面被销毁，没法再靠页面内部自己动，只能由 NavHost 带出去）。

`graphicsLayer { translationX }` 只改渲染节点属性，不碰布局 —— 页面在最终位置只测一次。

**效果**（`_bench_nav3.ps1`，均验证 `navigated=True`）：

| 指标 | 改前 | 改后 |
|------|------|------|
| 进入二级页 帧数 | 14 | **18–19** |
| 进入二级页 p50 | 31ms | **13–18ms** |
| 返回 帧数 | 11 | **11–12** |
| 返回 p50 | 32ms | **20–30ms** |
| 切页 janky（回归） | 4.76% | **4.76%**（Missed Vsync 0，无回归）|

p90 仍有 109–150ms，那是新页面**首次组合**的固有成本（`Compose:recompose` + 首帧文字排版），
不是转场机制的问题；要再压只能减少二级页首屏的组合量。

> 顺带回答用户的「设计不一样吗、移植不了吗」：HyperMusicCover 的二级页是**独立 Activity**
> （`LicenseActivity` / `CreditsActivity` / `ThemeActivity`），走系统 250ms 的窗口转场，
> 完全不消耗 Compose 的组合帧预算。本项目是单 Activity + NavHost + Compose 转场，
> 两者确实是两套机制 —— 但把滑动从布局阶段搬到绘制阶段后，
> 已经能在同一架构下拿到接近的手感，不需要为转场去改 Activity 结构。

### 本轮实测汇总（swiftshader 模拟器，Android 37，1080×2400@420dpi，60Hz）

| 指标 | 数值 |
|------|------|
| 进入二级页 | 18–19 帧 / p50 13–18ms / p90 109–133ms |
| 返回 | 11–12 帧 / p50 20–30ms / p90 150ms |
| 切页 janky（8 次 Tab 连点） | **4.76%**，90th 32ms，Missed Vsync **0** |
| TAB 刚出现即点（4 次连点） | 3.74%–4.67%，90th 32–34ms |
| 冷启动 `am start -W` TotalTime | 2877–2944ms（本轮基线本身就在 2800+，**只能同会话 A/B**） |
| 备份提示卡宽度（回归） | 1016px（与上方两张卡一致） |
| 单测 | 16/16 绿 |

> ⚠️ 冷启动的 `TotalTime` 在加了启动图保持后**必然变大**（`Displayed` 被推迟到内容真的画好），
> 这是设计意图，不是退化 —— 用户看到的是「启动图 → UI」，中间不再有空白和长帧。
> 另外 `am start -W` 的绝对值在本环境会随时间漂（同一 APK 从 1400 漂到 2900+），
> 跨时段比较只能看 atrace 的逐帧结构。

---

## 二·二十三、二级页返回残影（2026-10-31，v1.4.3）

### 用户反馈

> 用户原话（2026-10-31）：
> 在设置里进一个选项，然后返回，会出现刚才的页面的卡片及文字悬浮在返回后的页面上方停留 1 秒，动画有 bug

### 根因：两个问题叠在一起

**问题一：`SlideInPage` 没有自己的底色。**

`PageScaffold` 里的 `Scaffold` 是 `containerColor = Color.Transparent`，二级页从来没有
过自己的底色，一直靠 `PomodoroApp` 内容层那个 `Box(...).background(background)` 兜着
（`PomodoroApp.kt:248` 一带）。入场时没问题 —— 页面从右边滑进来，左边那半是底下那页
的底色，看着正常。但**返回时这一页一旦不透明就会漏出底下的设置页**。

**问题二：`popExitTransition` 里的 `fadeOut`。**

原来的写法是 `slideOutHorizontally(...) + fadeOut(PageFadeSpec)`。`fadeOut` 让整页变成
半透明：卡片和文字还在原位，但已经没有底色托着 —— 叠在设置页上就是一片碎片浮在半空。
这正是用户说的「卡片及文字悬浮在返回后的页面上方」。

两个问题必须一起修：只去 `fadeOut`，页面仍然没有底色（`SlideInPage` 的 `Box` 只有
`fillMaxSize()`）；只加底色，`fadeOut` 还是会把它一起淡掉。

### 修法

**1. `SlideInPage` 加不透明底，并且必须挂在 `graphicsLayer` **里面****（`ui\util\SlideInPage.kt`）

```kotlin
Box(
    modifier = modifier
        .fillMaxSize()
        .graphicsLayer { translationX = offset.value * size.width }
        .background(MiuixTheme.colorScheme.background)
) { content() }
```

修饰符链是从外到内。**第一版把 `.background()` 写在了 `.graphicsLayer {}` 之前**，
结果底色留在原地不动、只有卡片和文字在滑，等于又变回「卡片飘在半空」。
写在 `graphicsLayer` 之后，底色跟整页一起平移才算对。

**2. `popExitTransition` 去掉 `fadeOut`**（`PomodoroApp.kt:278`）

```kotlin
popExitTransition = {
    slideOutHorizontally(
        animationSpec = PageTransitionSpec,
        targetOffsetX = { it }
    )
}
```

层叠感靠的是「旧页整屏退出去」这个位移，不需要透明度。`PageFadeSpec` 与
`import androidx.compose.animation.fadeOut` 都已删除（无使用者）。

### 实测验收（像素级，scale=10 逐帧采样）

自然速度下**采不到**残影：on-device `screencap` 单张约 150ms，加上 `input keyevent`
与 shell 调度，第一张落点已在 300ms 之后，280ms 的转场早跑完了。所以把三个
animation scale 设成 10（转场拉长到 2.8s）再采样。

判定「离场页是否还保持不透明」用 `_ghost_opaque.py`，看离场页与设置页的
`maxdiff_to_settings`：

| 帧 | 修前（tag=h） | 修后（tag=k / final） |
|----|------|------|
| 1 | 765（参考基准） | 765 |
| 2–5 | — | 690 / 690 / 690 / 690 |
| 6 | **537** | 690 |
| 7 | **342** | 690 |
| 8 | **201** | 690 |
| 9 | **117** | 690 |
| 10 | 页面消失 | 690 |
| 11 | — | 402（滑出中） |
| 12 | — | page gone |

修前那串 537 → 342 → 201 → 117 就是页面在逐渐变透明、透出底下的设置页 ——
残影的物理证据。修后全程稳定 690，到帧 12 整页移出屏幕才消失。

轨迹（`_ghost_an9.py`，dist 相对设置页）单调递减：41.93 → 36.71 → 29.27 → 23.74
→ 18.00 → 8.69 → 2.22 → 0.10 → 0.01，帧 12 起归零。横向剖面（`_ghost_an10.py`）
显示差异先在 col 1–4（卡片区）、后移到 col 6–9、再 col 9，即整页向右滑出，
不是原地淡出。

### 功能回归

`_nav_regress.ps1` 依次打开主题 / 计时 / 闹钟 / 备份 / 语言 / 关于六个二级页再返回，
全部 `opened=1 returned=1`。

### 性能回归（同一会话 A/B）

| 项目 | v1.4.2 记录 | v1.4.3 复测 |
|------|------|------|
| Tab 切页 janky | 4.76% / p50 24ms | 5.58% / p50 30ms / 90th 40ms / **Missed Vsync 0** |
| 纯滚动（对照） | 8.22% / 90th 31ms | 8.85% / p50 27ms |
| 二级页进入 | frames 18 / p50 14–18ms | frames 17–18 / p50 21–32ms |
| 二级页返回 | frames 11 / p50 20–30ms | frames 9–11 / p50 36–44ms |

进入/返回的 p50 比 v1.4.2 记录高一些。做过一次 A/B：把 `SlideInPage` 的
`.background()` 临时去掉，进入 p50 21/29ms、返回 40/36ms —— **与带着背景基本一致**，
所以这点差异不是底色造成的，属于本环境测量漂移（见下）。

> ⚠️ **模拟器会「降级」，性能数字必须同会话 A/B 才可信。**
> 本轮中途出现过 tab 切页 44–52% / p50 46–48ms 的读数，而 tab 代码根本没动过
> （`SlideInPage` 只出现在 8 个二级页的 `composable {}` 里，`popExitTransition` 只有一处，
> **pager 切页完全不经过它们**）。同一时刻纯滚动也测到 40.41% / p50 44ms，
> 空闲 5s 却是 0 帧、设备 `top` 显示 392% idle —— 说明不是应用侧的后台动画。
> 真正的元凶是模拟器里 **launcher3 / systemui 的 ANR 对话框**（
> `mCurrentFocus=Window{... Application Not Responding: com.android.launcher3}`）
> 盖在最上层，每一帧都要多合成一个对话框。`adb emu kill` 后干净重启即恢复
> （纯滚动回到 8.85%）。
>
> 排查顺序：先 `dumpsys window | grep mCurrentFocus` 确认没有 ANR 弹窗，
> 再跑基准；否则读到的全是废数据。

### 本轮踩到的新坑

- **`adb exec-out screencap -p > x.png` 在 pwsh 重定向下会写坏文件**：
  头字节变成 `b'\xff\xfe\xfd\xffP\x00N\x00G\x00\r\x00\n\x00'` —— PowerShell 把字节流
  当文本按 UTF-16 重编码，`PIL.Image.open` 直接 `UnidentifiedImageError`。
  **改用 `adb shell screencap /sdcard/x.raw` 出裸 RGBA 再 `adb pull`**
  （恒为 10368016 字节 = 1080×2400×4 + 16 字节头）。一条 `adb shell` 里可以连拍
  （`for i in 1..N; do screencap /sdcard/x$i.raw; done`），12 张约 2s。
- **参照帧（truth）必须在动画 scale 复位为 1 且页面已画出来时才拍**。先设 scale=10
  再启动的话，`truth` 拍到的是纯白（brightness 245.6），后面所有差值全部作废。
- **`settled` 帧也可能因为屏幕变暗而失真**（实测 `truth vs settled` 差 530），
  采信前先看 brightness。

---

## 二·二十四、夜间 Tab 栏马赛克修复（2026-11-21）

问题：深色主题下，悬浮 Tab 栏的柔光玻璃上覆盖着一层彩色颗粒（马赛克）

根因：`glassBackdrop` 的折射路径通过 `GlassRefractionShader` 以 `0.08` 强度逐像素给 RGB 三通道加随机噪声；普通模糊路径也调用了 `noiseDither(0.08f)`。噪声在纯黑背景上尤其明显。

修复：对照 `D:\HyperModifier-master` 的悬浮 Tab 材质结构，保留 `LayerBackdrop` 内容采样、`drawBackdrop` 模糊、半透明 Tint、胶囊折射和边缘高光；彻底移除普通路径的 `noiseDither` 与折射 Shader 的噪声 uniform/random/RGB 加噪代码。Shader key 升为 `pomodoro_glass_capsule_lens_v2_no_noise`。Tab 尺寸、布局、指示器和手势不变。

验证：`:app:assembleDebug` 与 `:app:testDebugUnitTest` 均通过；玻璃源码中已无 `noiseDither` / `noise_coefficient` / `GlassNoiseCoefficient`。本轮无已连接 Android 设备，夜间实机视觉效果待设备确认。

---

## 二·二十五、关于页重做：夜间卡片透白修复（2026-11-21）

问题：夜间主题下关于页卡片透白、发糊，文字像蒙了一层雾。

根因：`ui/about/AboutScreen.kt` 给每张卡片叠加了 `0xB3FFFFFF`（70% 白色）混合层，再用 `textureBlur` 做背景模糊；深色底上等于给卡片糊了一层白纱。

修复（完全对照 `D:\HyperModifier-master` 的 `AboutSettingsPage`）：

- 头部 404dp 总高、180dp 顶部留白、96dp 图标 + 应用名 + 版本号，随正文自然滚走；
- 分组卡片 24dp 圆角 + `MiuixTheme.colorScheme.surfaceContainer` 半透明实色，**不做任何 backdrop 模糊、不叠白色混合层**。
- 背景：三团缓慢漂移的径向柔光（7.5s / 5.6s / 6.4s 往复），随 320px 滚动 `alpha = 1f - progress` 淡出。
- 卡片不透明度 `0.5f + progress * 0.5f`，滚动到位后回到满不透明的实色卡片；
- 顶栏：保留 `BlurredPageBar` 渐进模糊，另叠一层 112dp 渐变遮罩（上 64dp 到 95% 实底，向下 48dp 淡出）。该遮罩必须画在 `layerBackdrop` 录制层的**后面**（同一 Box 内、Column 之后），否则会被录制层盖住；这样即使设备不支持运行时模糊，正文也不会裸露在返回键下方。
- 浅色主题柔光强度 ×0.55：参考项目取 Material 的 primary/secondary/tertiary 三个色相，本项目只有番茄红，三团同色叠加会整屏泛粉。

验证：API 37 模拟器实测深色 / 浅色顶部与滚动、返回均正常，卡片为清晰实色、无透白模糊。`:app:assembleDebug`、`:app:testDebugUnitTest` 通过。

---

## 三、⚠️ 踩过的坑（重要）

1. **`androidx.activity:activity-compose` 必须 ≥ 1.13.0**（Miuix `OverlayDialog` 需要
   `NavigationEventDispatcherOwner`，1.10.1 会崩）。
2. **给 `FloatingNavigationBar` 直接加 blur modifier 不生效**：它的 `squircleBackground`
   与 modifier 的绘制顺序会把模糊压在背景下。正确做法是外面包一层自绘玻璃容器，
   组件本身 `color = Color.Transparent`。
3. **`textureBlur` 需要 `LayerBackdrop` 已完成坐标记录**，backdrop 必须挂在「背景内容」节点上
   （本项目的 `GlassBackground`），不能挂在包含导航栏的整个 Scaffold 上，否则会自模糊/坐标错位。
4. **`dumpsys gfxinfo` 在 swiftshader 模拟器上返回 0 帧**，性能数据不可用；
   模糊开销需在真机验证（阶段 8）。
5. **`miuix-preference` 是独立制品**：`ArrowPreference` / `SwitchPreference` / `SliderPreference` /
   `WindowDropdownPreference` 都不在 `miuix-ui` 里。
6. **页面内 `Scaffold` 用 `popupHost = {}`**：下拉是窗口级弹窗，对话框由根 Scaffold 托管
   （`OverlayDialog` 默认 `renderInRootScaffold = true`）。
7. **大标题折叠 + 阻尼回弹必须成套用**：`LazyColumn(overscrollEffect = null)` +
   `overScrollVertical()` + `scrollEndHaptic()` + `nestedScroll(behavior.nestedScrollConnection)`。
8. **二级页底部 inset 要自己补**：`LocalBottomBarInset` 只有在 Tab 栏存在时才是 100dp，
   二级页要取 `WindowInsets.navigationBars`，否则内容压到系统手势条。
9. **`MutatePriority` 在 `androidx.compose.foundation` 包**（不是 `.gestures`）；
   `pagerState.scroll { }` 是 `ScrollableState` 成员函数，不需要 import。
10. **`BoxWithConstraints` 的 `maxHeight` 进不了子 scope 的 lambda**：`Row`/`Column` 的 lambda 有
    `RowScope`/`ColumnScope` 接收者，`maxHeight` 会报 `cannot be called in this context with an
    implicit receiver` → 先取局部变量。
11. **`LazyColumn` 不能直接 `.align(...)`**：它不是 `BoxScope` 的直接子级，居中要外包一层
    `Box(contentAlignment = Alignment.TopCenter)`。
12. **`squircleClip` 在 miuix 0.9.4 里不存在**（`top.yukonga.miuix.kmp.squircle.SquircleKt` 找不到），
    圆角图片用 `graphicsLayer { clip = true; shape = RoundedCornerShape(...) }`。
13. **pager 让页面常驻**：原来靠 `LaunchedEffect(Unit)` 做的「进入页面刷新」不再触发，
    要改成 `snapshotFlow { isCurrent() }.filter { it }.collect { refresh() }`。
14. **休息落库会污染「数番茄」的计数**：`SessionDao` 里任何计数的查询都必须显式带
    `phase = :phase` 并传 `WORK`，否则一个番茄会被数成两个（专注 + 休息）。
15. **按时段聚合要返回定长 24 项**：`GROUP BY hour` 只返回有数据的整点，
    直接喂给 24 柱图表会整体左移，仓库层必须补 0 到 24 项。
16. **Snackbar 会盖住底部按钮行**：`LocalBottomBarInset`（100dp）只够让开 Tab 栏，
    带 action 的 Snackbar 还要再让出按钮行高度（本项目取 `+ 96.dp`），否则「撤销」与
    「跳过」的点击区域重叠。
17. **带 action 的 Snackbar 用 `SnackbarDuration.Long`**：`.Short` 约 4 秒，
    用户来不及点「撤销」。
18. **`TabRowDefaults.tabRowColors` 的默认轨道色是 `surface`**，本项目浅色下
    `surface == background == #F3F3F3`，铺进白色卡片就等于在卡片中间挖一条背景色的槽，
    卡片会视觉上断成两截。放进 `Card` 里的 TabRow 必须显式给 `colors`。
19. **`TextButton` 的 `weight(1f)` 不生效除非同时 `minWidth = 0.dp`**：默认 `MinWidth`
    会先按固有宽度占位，weight 只能分剩余空间，一行多个按钮时最后一个会被挤到换行。
20. **miuix 的参数名要读 Kotlin metadata**：`javap` 默认只显示 `-aPxkGAE` 这类混淆后的
    方法名，参数名要 `javap -v` 看 `C(TabRow)N(...)` 那段；`TabRow` 的 Modifier 参数名是
    **`modifier`（单数）**，曾误判成 `modifiers`（复数）。
21. **抓转场中间帧要慢放**：`adb shell settings put global animator_duration_scale 10` 把动画
    放大 10 倍后再连拍（同一 `adb shell` 会话里 `input tap` + 多次 `screencap`），否则
    spring 转场 200–300ms 就结束了，`screencap` 本身的耗时根本拍不到中间态。
22. **`ActivityResultContracts.CreateDocument` 的返回 URI 要判空**，用户取消选择时为 null；
    导出/导入都要走 `runCatching` 包住 IO，失败给 UI 一个可感知的反馈（备份页用 summary 文案切换）。
23. **`Ringtone` 要设 `AudioAttributes(USAGE_ALARM)` 才走闹钟音量**：不设的话 `setStreamVolume`
    调的是闹钟流，播放却挂在别的流上，「铃声音量」设置会失灵。
24. **备份用 JSON 而不是整库直拷的原因**：整库直拷必须 `database.close()` 后覆盖文件再重启 App，
    无版本号、失败静默；JSON 带 `schemaVersion`，恢复走 Room 正常插入路径，不用重启。

---

## 四、工具链（勿降级）

| 组件 | 版本 |
|------|------|
| AGP / Gradle | 9.1.0 / 9.3.1 |
| Kotlin | 2.4.21 |
| KSP | 2.3.12 |
| Compose BOM | 2026.09.00 |
| Room | 2.7.1 |
| activity-compose | 1.13.0 |
| miuix | 0.9.4（ui/icons/nav/blur/preference） |
| compileSdk / targetSdk / minSdk | 37 / 37 / 26 |

```properties
android.suppressUnsupportedCompileSdk=37.0
android.builtInKotlin=false
android.newDsl=false
```

> 阶段 9 起 `app/build.gradle.kts` 打开 `buildFeatures { buildConfig = true }`（关于页显示版本号）。

> 阶段 10 起用到 `androidx.compose.foundation.pager`（`HorizontalPager` / `rememberPagerState`），
> 随 Compose BOM 2026.09.00 自带，无需额外依赖；渲染渐变用的 `RuntimeShader` 来自
> `miuix-shader-android:0.9.4`（由 `miuix-blur-android` 传递依赖，`top.yukonga.miuix.kmp.blur.RuntimeShader`）。

> 阶段 11 没有引入任何新依赖：统计聚合全部走 SQLite 的 `strftime` / `SUM`，
> 时段柱状图与趋势图仍是自绘 Canvas（没有引入 Vico）。

> 阶段 13 也没有引入任何新依赖：备份 JSON 用已有的 `kotlinx-serialization-json`，
> 响铃用系统 `RingtoneManager`，文件选择用 activity-compose 自带的
> `ActivityResultContracts.CreateDocument` / `OpenDocument`（SAF），不需要 `FileKit` 之类的库。

---

## 五、测试与运行

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\tools\test_on_emulator.ps1 -Headless -NoInstall
.\gradlew.bat :app:connectedDebugAndroidTest
.\tools\test_on_emulator.ps1            # 带窗口手动体验
```

手动检查玻璃：设置 → 开发者 → 开「棋盘背景」，回计时页，棋盘在导航栏/卡片里应明显变糊；
关闭后恢复纯色背景。

阶段 9 新增的手动检查：
- 统计/任务/设置页顶部应为**大标题**，上滑收起为居中小标题，内容从栏下穿过并被渐进模糊
- 设置 → 主题 → 下拉三档，切换后整个应用（含当前页面）立即换色
- 设置 → 关于番茄钟 → 图标 + 版本号（当前 `v1.2.2`），点任意占位行弹出「内容待补充」

阶段 10 新增的手动检查：
- 左右滑动任意一级页面，Tab 栏指示器应跟着手指走（不是先动页面再跳指示器）
- 不在计时页时按返回键，应回到计时页而不是退出 App
- 横屏（`adb shell settings put system user_rotation 1`）：计时页左圆环右信息双栏，
  其余页面内容收窄居中到 680dp，两侧留白对称
- 设置 → 关于番茄钟：背景是随时间慢慢变色的彩色渐变（浅色偏蓝粉、深色偏深蓝紫），
  上下滚动时 Logo 会随滚动淡出缩小

阶段 11 新增的手动检查：
- 计时页圆环下方应有「本轮 N 个番茄」一排进度段：当前段满色、已完成段半透明、未开始段很淡；
  专注段比休息段高一点
- 点「开始」跑一会儿再点「重置」，底部弹出「已重置当前阶段 / 撤销」，
  点「撤销」应回到重置前的状态且**不会**误触「跳过」
- 统计页：今天应显示专注与休息两个时长；设了每日目标后出现进度条，
  把目标拖到「未设置」时该卡片整块消失
- 统计页「趋势」切「近 7 天 / 近 30 天」，柱数与日均应随之变化
- 统计页「时段」应给出「最专注的时段：上午/下午/晚上 N 点」，横轴标 0/6/12/18/24
- 开发者 → 开「快速计时」：专注 5 秒后应自动进短休并**在 65 秒后写入一条休息记录**
  （用 `run-as com.david.pomodoro sqlite3 databases/pomodoro.db 'select phase,status from sessions;'` 核对）

阶段 12 新增的手动检查：
- 统计页：「今天」卡片与「趋势」标题之间应明显留白（约 47dp），不再贴在一起
- 统计页「趋势」卡片应是**一整块连续的白**，切换「近 7 天 / 近 30 天」的胶囊轨道也是白的，
  中间不应出现页面底色的横条
- 日志页级别筛选是 5 个等宽按钮，`ERROR` 单行显示、不与 `WARN` 挤在一起
- 上述两项在横屏与深色模式下同样成立

阶段 13 新增的手动检查：
- 设置 → 通用 → 计时：进入「计时」页应从右侧滑入（层叠卡片效果），返回时反向滑出；
  转场要快（约 200–300ms 的默认 spring，不能有慢吞吞的 tween）
- 设置 → 通用 → 响铃：开关、铃声选择（系统选择器）、试听、音量滑块都可用；
  跑完一个番茄应有铃声/振动
- 统计页：只有「今天 + 目标 + 本周/本月/今年 + 」四段，底部没有「累计」；
  点三张趋势卡分别进入对应详情页，每页有总计/日均/柱状图/时段分布/专注休息比例
- 设置 → 数据 → 备份与恢复：导出会弹出系统文件选择器，文件可在「下载」里找到；
  清空数据后用该文件恢复，任务与统计应立即回来，不用重启
- 设置 → 数据 → 语言：只有「简体中文」可勾选
- （辅助验收手段）`adb shell settings put global animator_duration_scale 10` 慢放转场，
  确认层叠效果后记得改回 `1`

阶段 14 新增的手动检查：
- 开发者 → 开「快速计时」，跑完一个 5 秒专注：**必须停在「计时结束」全屏浮层上等你去点**，
  不能自己溜进下一阶段；点任意位置才进短休
- 计时 → 行为 → 「自动开始下一阶段」开着时，按停后立刻进下一阶段；关掉后按停应停在下一阶段**起点**
  （按钮显示「开始专注」、状态「准备开始」），且浮层第三行文案要跟着开关变
- 响铃 → 开「耳机模式」：`adb shell dumpsys audio | grep AudioAttributes` 里 usage 应从
  `USAGE_ALARM` 变成 `USAGE_MEDIA`；关掉再试听应切回来
- 响铃 → 「振动」分组：时长/间隔/强度三个滑块（强度滑块只在设备支持 `AMPLITUDE_CONTROL` 时才出现），
  点「试听振动」应只振一轮
- 计时 → 目标：每日专注目标滑块应能**每分钟**停住（拖到 661 这种奇数分钟），上限 720
- 计时 → 勿扰：没有授权时点开关应**跳到系统「Modes access」页且开关不打开**；授权后开始计时，
  `adb shell settings get global zen_mode` 应为 `1`，暂停后回到 `0`
- 计时 → 通知 → 「简化进度显示」关着时，`adb shell dumpsys notification | grep progress`
  应是整轮进度（约等于本轮所有阶段的累计）；打开后变成当前阶段的进度
- 统计页点任意一根柱子：应弹出「今天 / X 分钟」气泡并**保持显示**，再点同一根才收起；
  点卡片标题行才进详情页（两个点击区不能互相抢）
- 统计页滚到底应有「永久记录」卡（大数字 + 「累计专注」+ 「共完成 N 个番茄」），且卡片撑满宽度
- 设置 → 关于番茄钟，用 `adb shell wm size 1080x1500` 压小屏幕后上滑连拍：
  版本号先消失 → 标题变淡消失 → 图标最后消失（三段区间 0.05–0.20 / 0.20–0.35 / 0.35–0.50）；
  测完 `wm size reset` + `wm density reset`
- Tab 栏（配合开发者「棋盘背景」）：胶囊边缘应有清晰折射轮廓与方向性高光，
  背后棋盘格在边缘被透镜推开、中间彻底糊掉，**不能看到文字残影**
- 切页流畅度：`adb shell dumpsys gfxinfo com.david.pomodoro reset` 后连滑 4 次再读，
  Janky 应低于 15%（v1.3.0 时是 90.77%）

---

## 六、已知限制

1. 低版本（API 26–32）只做半透明降级，没有真模糊；未在 API 26–32 设备上实机验证。
2. 模拟器是 swiftshader 软件渲染，模糊性能（帧率）未测；需真机确认。
   阶段 14 的切页优化数据（90.77% → 8.65%）也是在 swiftshader 下测的，真机数字会更低但不代表同样比例。
3. 模糊半径为经验值（导航栏 20、页面顶栏 15、卡片 22），如需更强的"液态玻璃"可调大，但性能开销上升。
4. **边缘高光只做了 Tab 栏的 shader 版**（`GlassRefractionShader` 里的 rim + 方向光）；
   miuix 自带的 `Highlight` / `BloomStroke` 仍未用在页面顶栏与卡片上。
5. **关于页已落地**（版本 1.4.5）：致谢、使用的库、开源许可、第三方许可证全部接上真实内容，
   均为独立 `DetailActivity` 页（`DetailDestination.Credits` / `License` / `LicenseText`），
   沿用参考项目的「转场走系统窗口动画」做法。仍保留 Toast 占位的只有
   检查更新 / 项目地址 / 反馈与建议三项（用户决定，见 §关于页）。
   - 数据表在 `ui/about/AboutData.kt`：库版本取 `releaseRuntimeClasspath` 解析结果，
     不是 `build.gradle.kts` 里的声明值（BOM 与传递升级会改写实际版本）。
   - 许可全文打进 `app/src/main/assets/licenses/`（`AGPL-3.0.txt` 34523 B、`Apache-2.0.txt` 11358 B），
     `LicenseTextScreen` 离线读取；按空行切段 + 折叠硬换行，避免三万字一次排版掉帧。
6. ~~关于页的滚动淡出未做运行态验证~~ → **阶段 14 已实测**（压小屏幕后连拍，三段区间顺序成立）。
7. **横屏「缩进」的解法是收窄而不是分栏**：所有一级页统一收到 680dp 居中，只有计时页做了真正的
   左右双栏。列表页在横屏下仍是单列（680dp 宽），没有做平板式的双栏布局。
8. **OS3 渐变背景只在 API 33+ 生效**（依赖 `RuntimeShader`）；API 26–32 关于页退化为纯色
   `colors.background`，进度条式淡出仍在。
9. **没有「方案 / 标签」概念**：Tomato 的 `Topic` 是「一整套计时方案」（时长 + 轮数 + 自动开始 +
   勿扰 + 颜色），本项目仍是单一全局 `TimerConfig`。设置页只有一套参数，切换方案要等后续阶段。
10. **每日目标只统计专注时长**，不含休息；且没有「连续达成天数」「周目标」这类维度。
11. **时段统计按会话开始时间归属整段时长**：一个 25 分钟的番茄从 23:50 开始会整段记在 23 点，
    没有按分钟切分到两个整点。对番茄钟场景够用，但和「精确到分钟」的统计会有偏差。
12. **累计与今日时长不区分任务**：Tomato 能按 topicId 拆开看，本项目没有任务维度的时长聚合。
13. **统计页的章节间距靠每页自己写**：`SectionTitle` 是 `StatsScreen.kt` 私有组合函数，
    其他页仍用 miuix 默认的 `SmallTitle`（纵向只有 8dp）。若后续觉得别的页面也偏紧，
    把 `SectionTitle` 提到 `ui/util/` 里共用即可，不必每页各写一份。
14. **语言选择目前只是持久化**：`AppLanguage` 只有一个 `SimplifiedChinese`，切换不改运行时
    Locale；要支持多语言需引入 `AppCompatDelegate.setApplicationLocales` + 每种语言的
    `values-*` 资源，并为 App 启用 per-app locale。
15. **备份文件不包含设置项**：`BackupManager` 只导出 `tasks` 与 `sessions`，主题/时长/铃声
    等 DataStore 设置不在备份里。Tomato 的整库直拷连设置一起带走，这是行为差异，要不要
    扩展由后续决定（需要在 JSON 里加 `settings` 字段）。
16. ~~响铃只在阶段结束响一次~~ → **阶段 14 已改**：到点会全屏浮层 + 铃声循环（`isLooping = true`）直到用户按停，
    并且「按停」是唯一出口（浮层 / 通知栏 / 按开始都走 `dismissAlarm()`）。
    但**没有抄 Tomato 的 60 秒自动停**——本项目一直响到用户按停（图书馆场景更合理，也更符合用户第 2 条的原话）。
17. **转场动画只作用于二级页**：`NavHost` 的四个转场参数对全部 `composable` 生效，
    但一级页之间是 `HorizontalPager` 滑动，不经过 NavHost 转场；list-detail 宽屏分栏
    不存在，所以不存在 Tomato 那种「>840dp 时层叠不播放」的问题。
18. **自动开始开关是全局的，不是「每个方案一个」**：Tomato 把它存在 topic 表里（每个 Topic 独立），
    本项目只有一个 `TimerConfig`，所以是单一全局开关。
19. **耳机模式只是换 `AudioAttributes.usage`，没有真正的路由控制**：与 Tomato 一致——
    没有用 `AudioManager.setSpeakerphoneOn` / `AudioDeviceInfo` 做「强制走耳机」。
    实际效果是「音量跟随媒体流」，耳机插着就走耳机、拔了就走外放（媒体音量），
    **不能做到「没耳机就静音」**。要真做需要 `AudioRouting` + `BECOMING_NOISY` 广播，成本高。
20. **勿扰用的是 `INTERRUPTION_FILTER_PRIORITY` 而不是 `TOTAL_SILENCE`**：与 Tomato 一致，
    来电与「优先」联系人的消息仍会响。用户若想要「完全静音」，得改成 `TOTAL_SILENCE`（一行的事，但要确认）。
21. **振动强度滑块的 `-1` 是「系统默认」而不是一个具体数值**：滑块上显示的是 `255`（满格），
    因为 miuix `SliderPreference` 不支持「空档」；实际存的仍是 `-1`，只有在 `hasAmplitudeControl()` 的
    设备上才有意义。
22. **`roundProgress()` 的「整轮」按 `longBreakInterval` 现算**：用户中途改间隔会让正在跑的这一轮进度跳变
    （状态机 `applyConfig` 只在 IDLE 生效，但 `roundTimeline()` 每次现算）。改动间隔建议在 IDLE 时做。
23. **柱状图气泡是「点选」不是「拖动」**：Tomato 的 Vico 支持手指拖过一串柱子连续预览，本项目只做单击；
    连续拖动要看更多柱子需要自己加 `detectDragGestures`。
24. **`LifetimeCard` 的「累计专注」只算 WORK 阶段**（`getTotalFocusMinutes()` 带 `phase = WORK`），
    休息时长不进这个数字，与 Tomato 的 Lifetime 卡口径一致。
25. **快速计时开关与真实时长是两套状态**：`_fastTimerEnabled` 为 true 时 `_timerConfig` 是 `DebugFast`，
    但 `persistedTimerConfig` 仍记着用户设的 25/5/15；**改任何时长滑块都会自动关掉快速计时**
    （`setTimerConfig` 里显式复位），这是刻意的，避免「以为在快速计时、其实写进了真实设置」。
26. **`beyondViewportPageCount` 是延迟到 3 的，不是一开始就 3**：`PomodoroApp.kt` 里首帧后
    `delay(800)` 再分两拍升到 3。如果改成一次性 3，冷启动会多 380ms 且中间夹一个 223ms 的长帧；
    改成 1 则切页 janky 回到 12.7%。这三个数字都实测过，改动前先看「二·二十一」的表格。
27. **`NavHost` 的 `enterTransition` 必须跳过起始页 HOME**（2026-10-31 定位并修掉，这是「刚进应用卡一下」的真正原因）：
    原来无条件 `slideInHorizontally + fadeIn`，冷启动进 HOME 也照样播，导致转场每帧都
    `measureAndLayout` 重测整棵内容树（实测 306–411ms）。改成 `if (initialState.destination.route == AppRoutes.HOME)
    EnterTransition.None else ...` 后，同会话冷启动 median 3118ms → 2096ms（−35%），首帧后第二帧
    636ms → 255ms。**`exitTransition` / `popEnterTransition` / `popExitTransition` 不要跟着改**，
    二级页转场是好的。以后再加 NAV 起始页也要记得跳过。
28. **冷启动的绝对数字会漂，不能跨时段比较**：同一 APK 同一会话从 2763ms 一路漂到 3118–3500ms，
    重装/重启模拟器后又回到低值。`am start -W` 只能**同会话内 A/B**；跨时段判断只能看 atrace 的
    逐帧结构（脚本 `_trace_launch.ps1` + `_tr.py`）。曾在 `_tr8` 上白测一整轮，就是因为在旧 APK 上跑。
29. **构建必须先确认 `exit=0` 再 install**：`gradlew` 失败后脚本仍会继续跑 `adb install`，
    于是后面所有 trace/benchmark 都是在旧 APK 上测的、完全无效（这一段踩过两次）。
30. **模拟器数字里约 510ms 是假的**：冷启动里有一帧纯 `postAndWait ~500ms`，是 swiftshader
    软件渲染等 GPU 栅栏的固有代价，**真机上不存在**。估真机冷启动时要把这 510ms 去掉再估。

---

## 七、下一阶段

阶段 1–15 已完成。后续可选打磨：

1. **多套计时方案（对标 Tomato 的 Topic）**：给 `TimerConfig` 加名字与颜色，`Room` 建 `timer_plan`
   表，设置页顶部用一排 chip 切换；计时页顶栏显示当前方案名。这是 Tomato 最核心的差异点，
   但要动数据层与 `AppSettings`，建议单独一个阶段做。阶段 14 的「自动开始下一阶段」目前是全局开关，
   做成多方案后要跟着 Topic 走（Tomato 就是存在 `topic` 表里的）。
2. 统计再加两个维度：按任务的时长聚合（`sessions.task_id` 已存在，只需加一个 GROUP BY）、
   连续达成目标的天数（streak）；详情页可以再加 Tomato 的「专注历史日历 / 热力图」。
3. ~~关于页文案与链接落地（更新检查、致谢、仓库/反馈地址、许可说明）~~ → **1.4.4 已完成**：
   致谢 / 使用的库 / 开源许可 / 第三方许可证 / 许可全文全部接上；更新检查与仓库、反馈地址
   按用户决定仍是 Toast 占位（未上架 GitHub）。
4. 横屏列表页做双栏（如设置页左侧分组导航 + 右侧内容），当前只是收窄居中
5. 主题页可再加外观开关（如关于页渐变开关），若引入需在 `AppSettings` 增加键
6. 备份带设置项（`settings` 字段）、导出到用户选定目录（`OpenDocumentTree`）、自动定期备份
7. TTS 语音播报、多语言资源（第二门语言 + per-app locale）
8. 导航栏/顶栏边缘高光（miuix 的 `Highlight` / `BloomStroke` 现成可用，阶段 14 只在 Tab 栏手搓了 shader 版）、
   真机磨砂帧率实测；**v1.4.0 / v1.4.1 都还没装真机**（`bb5835d2` 掉线）
9. **耳机模式的真路由**：目前只换 `AudioAttributes.usage`（跟随媒体音量），
   要做到「没耳机就不响」需要 `AudioManager` 的设备回调 + `ACTION_AUDIO_BECOMING_NOISY`
10. **柱状图支持拖动连续预览**（Tomato 的 Vico marker 支持，本项目只有单击）

---

## 八、参考文件

- 计划文档（可编辑副本）：`C:\Users\JohnClick\Desktop\pomodoro_app_plan_20261025.md`
- 交付说明：`C:\Users\JohnClick\.qclaw\workspace\pomodoro_pomodoro_phase5_20261028.md`
- 构建日志：`D:\Work\pomodoro\build.log`
- Release 构建日志：`D:\Work\pomodoro\build-release.log`
- 模拟器脚本：`D:\Work\pomodoro\tools\test_on_emulator.ps1`
- 阶段 9 参考（HMC）：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\`
  `ui\screen\settings\SettingsPage.kt`、`ThemePage.kt`、`ui\screen\about\AboutPage.kt`、
  `ui\util\PageScaffold.kt`、`CardSpacing.kt`、`FoldUnder.kt`
- 阶段 10 参考（HMC）：
  - 滑动切页：`MainActivity.kt`（`HorizontalPager` + `goToPage`）、`ui\component\PagerNavigationSpring.kt`
  - 渐变背景：`ui\component\effect\{BgEffectBackground, BgEffectModifier, BgEffectPainter, BgEffectConfig, OS3BgFrag}.kt`
  - 关于页：`ui\screen\about\AboutPage.kt`（logo spacer + scrollProgress + textureBlur 卡片）
- 阶段 11 参考（Tomato）：`D:\Tomato-dev\shared\src\commonMain\kotlin\org\nsh07\pomodoro\`
  - 统计分桶模型：`data\Stat.kt`（`focusTimeQ1..Q4` + `breakTime` + `MERGED_TOPIC_ID`）
  - 方案模型：`data\Topic.kt`（一整套计时参数 + 颜色 + 形状，尚未借鉴）
  - 计时页交互：`ui\timerScreen\TimerMainPane.kt`、`viewModel\TimerState.kt`（`sessionActive` 判定）
  - 即将开始面板：`ui\timerScreen\TimerSupportingPane.kt`
  - 统计页版式：`ui\statsScreen\StatsMainScreen.kt`、`components\FocusBreakdownChart.kt`
  - 设置页骨架：`ui\settingsScreen\SettingsMainScreen.kt`、`TimerSettings.kt`
- 阶段 13 参考（Tomato）：
  - 层叠转场：`ui\settingsScreen\SettingsScreen.kt:81-97`（`transitionSpec` / `popTransitionSpec` 的不对称位移）
  - 统计详情页结构：`ui\statsScreen\LastWeekScreen.kt`、`LastMonthScreen.kt`、`LastYearScreen.kt`、
    `components\{TimeColumnChart, HorizontalStackedBar, FocusBreakRatioVisualization, HeatmapWithWeekLabels}.kt`
  - 响铃设置：`ui\settingsScreen\AlarmSettings.kt`、`model\SettingsKey.kt`（键名与默认值）
  - 备份恢复（看了但没抄）：`ui\settingsScreen\BackupRestoreScreen.kt`、`backupRestore\BackupRestoreManager.kt`
  - 语言：`ui\settingsScreen\LocaleBottomSheet.kt`（本项目只有一种语言，未实现切换）
- 阶段 14 参考（Tomato 计时/响铃语义）：`D:\Tomato-dev\shared\src\commonMain\kotlin\org\nsh07\pomodoro\`
  - 到期不停机：`service\TimerManager.kt:319-350`（`expireIntervalIfDue`）、`:414-442`（`advanceTimer`）
  - 全屏闹钟浮层：`ui\timerScreen\AlarmDialog.kt`
  - 按停逻辑：`androidApp\...\service\TimerService.kt:419-471`（`stopAlarm`）
  - 自动开始下一计时器：`data\Topic.kt:34-69`（`autostartNextSession`，默认 false）
  - 耳机模式 / 振动 / 简化进度 / 勿扰：`model\SettingsKey.kt` + `TimerService.kt:488-516`
  - 永久记录卡：`ui\statsScreen\StatsMainScreen.kt:569-607`、`data\StatDao.kt:189-190`
- 阶段 14 参考（折射玻璃）：`D:\HyperModifier-master\app\src\main\java\com\aritxonly\deadliner\ui\material\glass\`
  - 效果链：`GlassMaterialModifier.kt:211-313`（`glassOpticalBackdrop`）
  - AGSL：`GlassRefractionShader.kt`（本项目 `ui\glass\GlassRefractionShader.kt` 照搬，只改 key 名）
  - 参数预设：`GlassMaterialSpec.kt`
- 阶段 14 参考（关于页分段淡出）：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\about\AboutPage.kt`
