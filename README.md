<div align="center">

# Pomora

<img src="./docs/screenshots/logo.png" width="120px" />

### "一个 HyperOS 风格的安卓番茄钟"

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-1.12.1-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-AGPL--3.0-orange)](./LICENSE)
[![Downloads](https://img.shields.io/github/downloads/fernbyte2/pomora/total?label=Downloads&logo=github&logoColor=green&cacheSeconds=3600)](https://github.com/fernbyte2/pomora/releases)
[![Stars](https://img.shields.io/github/stars/fernbyte2/pomora?label=Stars&logo=github&logoColor=yellow&cacheSeconds=3600)](https://github.com/fernbyte2/pomora/stargazers)

</div>

---

**简体中文** ｜ [English](./README.en.md)

## 简介

Pomora 是一个**番茄工作法计时器**，界面沿用了 Xiaomi HyperOS 的那套语言：整块白卡片、超大字重标题、胶囊形按钮，以及一条悬浮在内容之上、带磨砂和跟手动画的 Tab 栏。计时、任务、统计、设置四个页面可以左右滑动切换。

- **等按停的结束语义**：时间到了先响铃，铃声停了才算这一阶段结束；是否自动进入下一阶段由开关决定，而不是强制连跑
- **任务与计时绑定**：计时页轻点任务卡片即可切换、取消或快速新建任务，支持预计番茄数进度（如 `2/4`）与任务归档折叠；专注完成时自动累加番茄数，归档或删任务不丢历史
- **统计算到时段与任务**：今日 / 近 7 天 / 近 30 天 / 近 1 年、连续打卡（Streak）与自绘专注热力图之外，还能按任务维度查看专注时长与占比、24 小时时段分布，并在「专注记录明细」页回看与删除单条误记
- **玻璃是有厚度的**：Tab 栏与关于页卡片走真实 backdrop blur，胶囊镜片用 AGSL 着色器做折射；支持在主题页关闭毛玻璃与动态背景并自动遵循系统「减少动画」偏好，API < 33 统一降级成半透明实色，不崩不闪

> 非官方应用，与小米无关。本应用不联网、不上传任何数据，全部记录只存在你自己的手机里。

## 功能概览

- **计时**：专注 25 分钟 / 短休 5 分钟 / 长休 15 分钟三阶段，支持自定义多套计时方案（标准番茄、深度工作等预设模板，运行中切换在下一阶段平滑生效）；下方任务卡可直接切换或快速新建任务，通知栏支持「暂停 / 继续」与「跳过」快捷控制，设置页支持「计时期间保持屏幕常亮」
- **系统入口**：支持系统控制中心快捷设置磁贴（一键启停并实时显示阶段与倒计时）与轻量桌面小组件（展示今日专注与目标进度，运行中采用原生 `Chronometer` 零唤醒倒计时）
- **提醒**：阶段结束响铃 + 振动，铃声走独立音轨（跟着闹钟音量），耳机模式下自动切到媒体流避免外放；专注期间可自动进入勿扰
- **任务**：新建 / 编辑 / 归档 / 恢复 / 删除，支持预计番茄数目标与完成进度展示（如 `2/4`）；归档任务折叠收起且自动解绑当前计时，点卡片切换当前计时任务，再点一次取消
- **统计**：今日专注与休息时长、当前与历史最长连续打卡（Streak）、每日目标进度条、近 7 天 / 近 30 天 / 近 1 年柱状趋势（基于 `java.time` 处理自然日与夏令时边界）以及自绘日历热力图；点区间卡进详情页看总时长、日均、逐日柱状、时段分布、专注休息比与按任务维度专注分布；支持「专注记录明细」页按日查看与删除单条记录（同步扣减任务番茄数）
- **备份**：一键导出全部任务、历史会话、自定义计时方案与应用设置（schema v3）为 JSON，导入前先预览摘要并确认，同时向下兼容旧版 schema v1 / v2 备份文件；应用不使用系统云端自动备份，换手机、换包名统一由本地 JSON 备份掌控
- **外观**：跟随系统 / 浅色 / 深色三档，固定番茄红 `#E5484D` 强调色，不跟随壁纸取色；Android 13+ 支持毛玻璃与动态背景开关，并联动系统减少动画设置
- **语言**：简体中文 / English，可在应用内单独切换，不用改系统语言
- **其他**：应用内日志查看与导出、应用内阅读第三方许可证全文

> 功能仍在持续打磨中，实际可用功能会随版本产生变化。

## 兼容性与已知问题

- **最低 Android 8.0（API 26），targetSdk 37**。已在真机安装运行，并在 API 37 模拟器上完整验证
- **API < 33 无磨砂玻璃**：这些系统没有 `RuntimeShader`，玻璃会降级为半透明实色。功能不受影响，只是没有模糊
- **后台计时依赖前台服务**：部分国产 ROM 会清理后台，需要在系统设置里给本应用加白名单。`v1.1.0` 起计时状态会持久化：进程被系统回收或设备重启后重新打开应用，剩余时间会自动衔接；未到期阶段还会通过 `AlarmManager` 在息屏休眠中唤醒结算
- **精确提醒需要手动授权（Android 12+）**：`SCHEDULE_EXACT_ALARM` 属于特殊访问权限。不授权也能正常计时，只是深度休眠下提醒可能延迟几分钟；可在「设置 → 计时 → 精确提醒」自助授权
- **勿扰模式需要手动授权**：`ACCESS_NOTIFICATION_POLICY` 属于特殊权限，得在系统设置里单独给
- **不做云同步**：没有账号、没有服务器，数据只在本地，迁移请用 JSON 备份

<h2 align="center">软件界面预览</h2>

<p align="center"><em>截图取自 API 37 模拟器（1080×2400），不同机型、字体大小与主题下效果可能不同。</em></p>

<h3 align="center">计时</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/timer.png"><img src="docs/screenshots/timer.png" width="200px" alt="计时页"></a><br><sub><span style="color:#8a8a8a">待开始</span></sub></td>
    <td align="center"><a href="docs/screenshots/timer_running.png"><img src="docs/screenshots/timer_running.png" width="200px" alt="计时进行中"></a><br><sub><span style="color:#8a8a8a">进行中</span></sub></td>
    <td align="center"><a href="docs/screenshots/timer_dark.png"><img src="docs/screenshots/timer_dark.png" width="200px" alt="深色计时页"></a><br><sub><span style="color:#8a8a8a">深色模式</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">任务</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/tasks.png"><img src="docs/screenshots/tasks.png" width="200px" alt="任务列表"></a><br><sub><span style="color:#8a8a8a">任务列表</span></sub></td>
    <td align="center"><a href="docs/screenshots/tasks_dark.png"><img src="docs/screenshots/tasks_dark.png" width="200px" alt="任务列表深色"></a><br><sub><span style="color:#8a8a8a">深色模式</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">统计</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/stats.png"><img src="docs/screenshots/stats.png" width="200px" alt="统计页"></a><br><sub><span style="color:#8a8a8a">今日与趋势</span></sub></td>
    <td align="center"><a href="docs/screenshots/stats_detail.png"><img src="docs/screenshots/stats_detail.png" width="200px" alt="区间详情"></a><br><sub><span style="color:#8a8a8a">区间详情</span></sub></td>
    <td align="center"><a href="docs/screenshots/stats_dark.png"><img src="docs/screenshots/stats_dark.png" width="200px" alt="统计深色"></a><br><sub><span style="color:#8a8a8a">深色模式</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">设置与关于</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/settings.png"><img src="docs/screenshots/settings.png" width="200px" alt="设置页"></a><br><sub><span style="color:#8a8a8a">设置</span></sub></td>
    <td align="center"><a href="docs/screenshots/language.png"><img src="docs/screenshots/language.png" width="200px" alt="语言选择"></a><br><sub><span style="color:#8a8a8a">语言</span></sub></td>
    <td align="center"><a href="docs/screenshots/about.png"><img src="docs/screenshots/about.png" width="200px" alt="关于页"></a><br><sub><span style="color:#8a8a8a">关于</span></sub></td>
  </tr>
</table>
</div>

## 构建

需要 JDK 21 与 Android SDK（`compileSdk 37`、`build-tools 36.0.0`）。

```bash
git clone https://github.com/fernbyte2/pomora.git
cd pomora
./gradlew :app:assembleDebug
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。

```bash
# 单元测试（JVM，不需要设备）
./gradlew :app:testDebugUnitTest

# Room DAO 仪器化测试（需要模拟器或真机在线）
./gradlew :app:connectedDebugAndroidTest
```

> **关于 `gradle.properties` 里的两行**：本项目关闭了 AGP 内置 Kotlin（`android.builtInKotlin=false`，
> 配套 `android.newDsl=false`）。原因是 Miuix 0.9.4 由 Kotlin 2.4.x 编译，而 AGP 9.1 内置的只有 2.2.x，
> 直接读会报 `Class ... was compiled with an incompatible version of Kotlin`。
> 开箱即用，不需要额外配置。

## 项目结构

```
app/src/main/java/io/github/fernbyte2/pomora/
├── MainActivity.kt              # 入口：enableEdgeToEdge + PomoraTheme
├── DetailActivity.kt            # 二级页宿主（独立 Activity 走系统窗口转场）
├── PomoraApp.kt                 # Scaffold + Pager + 悬浮 Tab 栏
├── PomoraApplication.kt         # 手动 DI：数据库、仓库、日志初始化
├── data/
│   ├── model/                   # Task / PomoraSession / SessionPhase / SessionStatus
│   ├── db/                      # Room 实体、DAO、Migrations、schema
│   ├── repository/              # 对 UI 暴露 suspend / Flow API
│   └── backup/                  # JSON 全量备份与恢复
├── timer/                       # TimerController（应用级单例）+ TimerUiState
├── util/                        # TimerStateMachine（纯 Kotlin，可虚拟时钟测试）
├── service/                     # TimerService 前台服务、PhaseAlerter、DndController
├── settings/                    # DataStore 设置项
├── theme/                       # MiuixTheme + 番茄红配色
├── logger/                      # 日志门面与文件日志
└── ui/
    ├── timer/ tasks/ stats/     # 四个一级 Tab
    ├── settings/ about/ logs/   # 二级页
    ├── navigation/              # PomoraTabBar（跟手位移 + 速度拉伸 + 弹簧回弹）
    ├── glass/                   # backdrop blur 与 AGSL 胶囊折射
    └── effect/                  # OS3 动态渐变背景
```

## 架构上的几个选择

- **计时状态不放在 ViewModel 里**：`TimerController` 是挂在 `PomoraApplication` 上的单例，页面销毁、旋转、切 Activity 都不影响计时，回来读一次当前状态即可
- **状态机是纯 Kotlin**：`util/TimerStateMachine` 由调用方传入时间，所以能用虚拟时钟把暂停 / 跳过 / 阶段切换全部跑成 JVM 单测，不用真等 25 分钟
- **计时界面每 200ms 刷新、常驻通知每秒同步一次**：进度条更新频率高，因此通知渠道设为 `IMPORTANCE_LOW` 保持静音，阶段结束响铃另走独立 `Ringtone`，两者音量互不干扰
- **设置读的是单条 snapshot Flow**：约 20 个设置项如果各开一条协程，冷启动就会同时拉起 20 个 DataStore 读取；合并成一条后启动开销降下来
- **二级页是独立 Activity**：进/出用系统窗口转场，比 Compose 内部导航更跟手，代价是跨 Activity 的 ViewModel 作用域不重叠——所以详情页自己查一遍库

## 免责声明

本项目仅供学习、研究与个人使用。使用即表示你理解并接受：

- 计时提醒依赖系统通知与前台服务，不同 ROM 的后台策略不同，**请自行确认关键场景下能正常提醒**
- 建议自行备份数据。因误操作、系统清理或卸载造成的记录丢失，作者不承担责任
- 本项目不收集、不上传任何数据，也没有任何网络权限

## 许可证与第三方声明

本项目的自有代码以 **GNU Affero General Public License v3.0（AGPL-3.0）** 发布，全文见 [LICENSE](./LICENSE)。

之所以是 AGPL 而不是 MIT：本项目移植了 [HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) 的 OS3 动态渐变背景（AGPL-3.0）和 [HyperModifier](https://github.com/AritxOnly/HyperModifier) 的 AGSL 胶囊折射着色器（GPL-3.0）。按 copyleft 的要求，整体分发只能沿用上游里最严格的那一个，并且必须随二进制提供完整源码。

- 基于或改编自第三方项目的文件，仍保留其原有许可证与文件头声明，具体范围见 [NOTICE](./NOTICE)
- 第三方组件包括 AGPL-3.0（HyperMusicCover 派生的 OS3 背景文件）、GPL-3.0（HyperModifier 派生的折射着色器，以及 Tomato 的计时模型与统计口径参考）、Apache-2.0（HyperNavBar、Miuix、AndroidLiquidGlass，以及 AndroidX / Kotlin 全家桶）、LGPL-2.1（Deadliner 的玻璃配方量级）
- 按 AGPL-3.0 的要求，分发本项目或其修改版时，必须同时提供完整的对应源代码
- 应用内「关于 → 第三方许可证」列出了随包使用的全部开源项目与许可证文本，可离线阅读

## 开源致谢

这个应用是站在下面这些项目的肩膀上做出来的。完整名单见应用内「关于 → 致谢」。

- [HyperNavBar](https://github.com/HyperNavBar/HyperNavBar) — 顶栏渐进模糊、OS3 动态渐变背景、关于页滚动淡出与系统栏图标同步
- [Miuix](https://github.com/compose-miuix-ui/miuix) — 界面组件、图标、渐进模糊、悬浮 Tab 栏与返回手势
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) — 胶囊镜片的玻璃折射算法
- [HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) — HyperOS 风格参考：卡片排布、渐变背景与二级页转场
- [HyperModifier](https://github.com/AritxOnly/HyperModifier) — 胶囊镜片折射思路与动效手感
- [Tomato](https://github.com/nsh07/Tomato) — 计时状态机、阶段模型、统计口径与设置层级
- [Deadliner](https://github.com/AritxOnly/Deadliner) — 玻璃配方的原始量级

> 移植自其它仓库的源文件（OS3 背景、AGSL 折射着色器）在 [NOTICE](./NOTICE) 里按法律归属单独列明，与这份致谢名单是两回事。

<div align="center">
<a href="https://www.star-history.com/#fernbyte2/pomora&Date">

 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=fernbyte2/pomora&type=Date&theme=dark" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=fernbyte2/pomora&type=Date" />
   <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=fernbyte2/pomora&type=Date" />
 </picture>

</a>
</div>

---

<p align="center">Made with Jetpack Compose · Pomora</p>
