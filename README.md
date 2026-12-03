# Pomodoro（番茄钟）

Android 番茄钟 App，UI 基于 [Miuix](https://github.com/compose-miuix-ui/miuix) 0.9.4（Xiaomi HyperOS 风格），
Kotlin + Jetpack Compose + Room。

当前进度：**阶段 1-5 完成 + 视觉改版**。

- 阶段 1：空壳可运行、Miuix 主题、底部悬浮导航、真实图标
- 阶段 2：Room 数据层（Task / PomodoroSession / DAO / Repository）
- 阶段 3：番茄钟核心（状态机 + 计时页 + 前台服务通知 + 完成入库 + 自动切换）
- 阶段 4：任务管理（列表 / 新建 / 编辑 / 删除 / 关联计时）
- 阶段 5：玻璃效果（导航栏/卡片背景模糊 + API<33 降级）
- 视觉改版：HyperOS 白/黑配色（固定番茄红强调色）、设置内主题模式、统一页头

导航为 4 个一级 Tab（计时 / 任务 / 统计 / 设置），日志页作为二级页面从「设置 → 开发者 → 日志」进入。
已在 Android 17 (API 37) 模拟器上验证。截图见 `screenshots/`，交接记录见 `HANDOFF.md`。

## 环境要求

| 组件 | 版本 |
|------|------|
| JDK | 21 |
| Android SDK | compileSdk 37（`platforms;android-37.0`）、build-tools 36.0.0 |
| Gradle | 9.3.1（wrapper） |
| AGP | 9.1.0 |
| Kotlin | 2.4.21（必须，见下） |

环境变量：

```powershell
$env:JAVA_HOME='D:\Work\jdk\jdk-21.0.2'
$env:ANDROID_HOME='D:\Work\android-sdk'
$env:GRADLE_USER_HOME='D:\Work\.gradle'
```

## 构建

```powershell
.\gradlew.bat :app:assembleDebug --no-daemon --console=plain
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

安装到设备：

```powershell
D:\Work\android-sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
D:\Work\android-sdk\platform-tools\adb.exe shell am start -n com.david.pomodoro/.MainActivity
```

## 模拟器

SDK 里已装好 `emulator` 37.3.5 与 `system-images;android-37.0;default;x86_64`，AVD 名为 `pomodoro_api37`。

一键启动 + 装 App + 打开（会弹出模拟器窗口）：

```powershell
.\tools\test_on_emulator.cmd
```

等价的手动命令：

```powershell
$env:ANDROID_HOME='D:\Work\android-sdk'
$env:ANDROID_SDK_ROOT='D:\Work\android-sdk'
$env:ANDROID_AVD_HOME='D:\Work\.android\avd'
& D:\Work\android-sdk\emulator\emulator.exe -avd pomodoro_api37 -no-audio `
    -no-boot-anim -no-snapshot -gpu swiftshader_indirect
```

## 真机安装

APK 在 `app/build/outputs/apk/debug/app-debug.apk`（debug 签名，可直接装）。

```powershell
# USB（手机需开启 开发者选项 → USB 调试）
adb devices                       # 确认设备已授权
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.david.pomodoro/.MainActivity

# 无线调试（Android 11+：开发者选项 → 无线调试）
adb pair <手机IP>:<配对端口>
adb connect <手机IP>:<调试端口>
```

或者直接把 APK 传到手机（微信文件传输/数据线/网盘），在手机上点击安装并允许「未知来源应用」。

## 计时实现（阶段 3）

- `util/TimerStateMachine`：纯 Kotlin 状态机（IDLE / RUNNING / PAUSED / COMPLETED），时间由调用方传入，方便单测。
- `timer/TimerController`：应用级单例（挂在 `PomodoroApplication`），200ms ticker + 完成入库 + 自动切换；
  页面销毁/旋转不丢计时。
- `service/TimerService`：前台服务常驻通知（每秒刷新、暂停态、进度条），点击回 App。
- 完成专注 → 写一条 `COMPLETED` 会话 + 累加任务番茄数；重置/跳过超过 1 分钟 → 写 `CANCELLED`。
- 阶段 4 接入任务选择时调用 `timerController.attachTask(taskId, title)`。

**调试**：设置 → 开发者 → 快速计时（仅 debug 包可见），把 25/5/15 分钟换成 5/3/5 秒，方便验证通知与入库。

## 任务管理（阶段 4）

- 任务列表：标题、描述、已完成番茄数；点击卡片切换「当前计时任务」，再点一次取消。
- 新建/编辑：Miuix `OverlayDialog` + `TextField`；删除有二次确认。
- 选中任务后计时页与通知显示任务名；专注完成时自动 `tasks.completed_pomodoros + 1`。
- 删除任务时历史会话通过 `ON DELETE SET NULL` 保留。
- ⚠️ `androidx.activity:activity-compose` 必须 ≥ 1.13.0（Miuix `OverlayDialog` 需要
  `NavigationEventDispatcherOwner`，低版本会崩）。

## 底部 Tab 栏（视觉改版）

`ui/navigation/PomodoroTabBar.kt`，尺寸与交互对齐 HyperModifier 的 `MiuixFloatingTabBar`：

- 栏高 54dp、胶囊形、内容 padding 6dp/3dp、最大宽度 380dp（每项按 80dp）
- **Stacked 布局**：26dp 图标在上，10sp 文字在下；选中 SemiBold
- 选中指示器：胶囊背景（浅色 Black 7.5% / 深色 White 13%）
- 动效：跟手位移 + 速度拉伸（最大 18%）+ 松手弹簧回弹
- 手势：在指示器上左右拖动可切换 Tab；点击也可切换
- 磨砂：`Modifier.glassBackdrop`（`drawBackdrop` + `onDrawSurface`），底色 alpha 0.45 + 模糊半径 24dp；页面内容会滚到栏下方

## 主题（视觉改版）

参考 HyperModifier 的做法，不再用 Monet 动态取色：

- 固定番茄红 `#E5484D`（深色 `#FF5A5F`）+ HyperOS 中性色
- 浅色：背景 `#F3F3F3`、卡片白；深色：纯黑背景、卡片 `#1C1C1C`
- 设置 → 外观：跟随系统 / 浅色 / 深色，DataStore 持久化
- 页面统一 `SmallTopAppBar` 标题（计时页保持沉浸式）
- 强调按钮用 `ButtonDefaults.buttonColorsPrimary()`（Miuix 默认 Button 是灰色）

## 玻璃效果（阶段 5）

- `ui/glass/Glass.kt`：`GlassBackground`（番茄色渐变 + 光晕）、`Modifier.glassBlur(...)`。
- 背景通过 `Modifier.layerBackdrop(...)` 记录成 `LayerBackdrop`，导航栏与计时卡片用
  `textureBlur` 采样，得到 backdrop blur 效果。
- 导航栏是自绘玻璃容器（模糊层 → 半透明底色 → 导航项），`FloatingNavigationBar` 本身透明。
- **API < 33 没有 RuntimeShader**：`glassBlur` 直接返回原 Modifier，靠半透明底色降级。
- 由于 `miuix-blur` 的 AAR 要求 minSdk 33，Manifest 里用 `tools:overrideLibrary` 绕过清单合并；
  运行时由 `Glass.supportsBlur` 严格兜底。
- 调试：设置 → 开发者 → 「棋盘背景（调试）」，用 64px 棋盘检查模糊是否生效。

## 测试

```powershell
# JVM 单元测试
.\gradlew.bat :app:testDebugUnitTest

# Room DAO 仪器化测试（需模拟器/真机在线）
.\tools\test_on_emulator.ps1 -Headless -NoInstall
.\gradlew.bat :app:connectedDebugAndroidTest
```

## 数据层

- `data/model/Task`：id / title / description / created_at / completed_pomodoros / is_active
- `data/model/PomodoroSession`：id / task_id / start_time / duration_minutes / status / completed_at
  （`SessionStatus.COMPLETED` / `CANCELLED`，外键 `ON DELETE SET NULL`）
- `data/db/TaskDao`、`SessionDao`、`AppDatabase`（version 1，导出 schema 到 `app/schemas/`）
- `data/repository/*Repository`：对 UI 暴露 suspend / Flow API
- `PomodoroApplication` 内部按需构造数据库与仓库（手动 DI）

## 目录结构
```
app/src/main/java/com/david/pomodoro/
├── MainActivity.kt          # 入口：enableEdgeToEdge + PomodoroTheme
├── PomodoroApp.kt           # Scaffold + FloatingNavigationBar + NavHost
├── PomodoroApplication.kt   # FileLogger 初始化
├── theme/Theme.kt           # MiuixTheme（Monet + 番茄红种子色）
├── ui/…                     # timer / tasks / stats / settings 四个 Tab + logs 二级页
├── data/…                   # Room 实体、DAO、数据库、Repository
├── logger/…                 # 日志门面 + 文件日志
├── service/TimerService.kt  # 前台服务（阶段 3 实现）
└── util/DateTimeUtils.kt
```

## 为什么用 Kotlin 2.4.21 + 关闭 AGP 内置 Kotlin

Miuix 0.9.4 由 Kotlin 2.4.x 编译（metadata 2.4.0），而 AGP 9.1 内置的 Kotlin 只有 2.2.x，会报
`Class ... was compiled with an incompatible version of Kotlin`。因此在 `gradle.properties` 中：

```properties
android.builtInKotlin=false
android.newDsl=false
```

并在根 `build.gradle.kts` 显式声明 `org.jetbrains.kotlin.android` 2.4.21。

## 图标

`tools/generate_icons.py` 生成各密度 `ic_launcher*.webp`；自适应图标在
`res/mipmap-anydpi-v26/ic_launcher.xml`（背景 `@color/ic_launcher_background` + 前景矢量）。
