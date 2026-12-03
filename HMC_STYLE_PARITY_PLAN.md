# HyperMusicCover 界面风格还原执行计划

> 创建日期：2026-12-03  
> 当前项目：`D:\Work\pomodoro`  
> 风格参考：`D:\HyperMusicCover-main`  
> 本文范围：**只处理界面风格、布局骨架、材质与交互观感**  
> 不包含：计时可靠性、数据备份、包名、应用图标、命名、业务功能扩展

---

## 零、给下一位执行 AI 的交接入口

> 以下全部是本机绝对路径。开始执行前先按顺序读取，不要根据包名猜目录。  
> 若文件工具使用 Git Bash，可将 `D:\Work\pomodoro\...` 转为 `/d/Work/pomodoro/...`；不要改变目录大小写。

| 角色 | 根目录 |
|---|---|
| 当前番茄钟项目 | `D:\Work\pomodoro` |
| HyperMusicCover（视觉目标） | `D:\HyperMusicCover-main` |
| Miuix 源码与文档 | `D:\Work\interface\miuix-main` |
| HyperNavBar 参考源码 | `D:\Work\interface\HyperNavBar-main` |
| AndroidLiquidGlass 参考源码 | `D:\Work\interface\AndroidLiquidGlass-kmp` |
| github-markdown-css 素材 | `D:\Work\interface\github-markdown-css-main` |

建议读取顺序：

1. 本文件 `D:\Work\pomodoro\HMC_STYLE_PARITY_PLAN.md`
2. HMC 页面与公共组件：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\`
3. 当前项目对应页面：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\`
4. 两侧 Gradle 与许可证：见 2.0 与 2.2
5. Miuix 文档只在需要确认组件 API 时读取

参考项目是**只读资料**，不要把它们的 Gradle 工程直接 include 到番茄钟项目，也不要整体复制它们的 module。

---

## 一、目标定义

### 1.1 最终目标

让番茄钟在以下方面与 HyperMusicCover（下称 HMC）保持同一套视觉语言：

- Miuix 的组件、字号层级和行布局；
- 大标题顶栏、滚动折叠、渐进模糊；
- 半透明卡片、圆角、统一间距；
- 清晰的页面背景与玻璃层级关系；
- 轻量、跟手的 Pager 与悬浮导航栏；
- 关于页的图标头部、渐变背景、滚动淡出和分组卡片；
- 二级页的系统转场和一致页面骨架。

**目标不是复制 HMC 的功能内容，也不是逐像素复制它的每一页。** 番茄钟的数据、计时页结构、任务内容与品牌红继续保留。

### 1.2 已确定的设计取舍

| 项目 | 决定 |
|---|---|
| 主色 | 保留番茄红 `#E5484D`，不改成 HMC 的动态主色 |
| UI 组件库 | 继续使用 Miuix `0.9.4` 系列 |
| 默认导航 | 先还原 HMC 的悬浮模糊底栏 |
| 液态玻璃导航 | 作为第二阶段可选项，不阻塞主界面迁移 |
| 更新日志 Markdown | 本阶段不做 |
| 业务结构 | 不改 ViewModel、Room、计时状态机和设置存储 |

---

## 二、必须先知道的依赖事实

HMC 的「界面」致谢页不是依赖清单。实际检查 `D:\HyperMusicCover-main` 后确认：

| 名称 | HMC 中的实际角色 | 本项目是否安装 |
|---|---|---|
| **miuix** | 唯一 UI 运行时依赖，版本 `0.9.4-rc01` | 已使用 `0.9.4`，继续使用 |
| **HyperNavBar** | 没有 Gradle 依赖；HMC 改编其主题、导航、页面骨架等源码 | 不安装，仅参考 |
| **AndroidLiquidGlass** | 没有 Gradle 依赖；HMC 将相关实现改编进 `ui/component/liquid` | 不安装，仅参考 |
| **github-markdown-css** | 更新日志 WebView 的 CSS 资源 | 本阶段不安装、不接入 |

### 2.0 本地路径索引（给下一位执行者）

#### HyperMusicCover：视觉目标与页面样板

根目录：`D:\HyperMusicCover-main`

| 内容 | 绝对路径 |
|---|---|
| 版本与依赖 | `D:\HyperMusicCover-main\gradle\libs.versions.toml` |
| App 依赖 | `D:\HyperMusicCover-main\app\build.gradle.kts` |
| 主界面/Pager/导航切换 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\MainActivity.kt` |
| 页面骨架 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\util\PageScaffold.kt` |
| 顶栏模糊与滚动修饰符 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\util\BlurUtils.kt` |
| 卡片间距 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\util\CardSpacing.kt` |
| 主题 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\theme\Theme.kt` |
| 关于页 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\about\AboutPage.kt` |
| 致谢页（截图来源） | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\about\CreditsPage.kt` |
| 许可证页 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\about\LicensePage.kt` |
| 设置页 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\settings\SettingsPage.kt` |
| 首页卡片布局参考 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\home\HomePage.kt` |
| 液态玻璃组件目录 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\` |
| OS3 渐变背景目录 | `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\effect\` |
| HMC 许可证 | `D:\HyperMusicCover-main\LICENSE` |
| HMC 第三方声明 | `D:\HyperMusicCover-main\README.md` 的「许可证与第三方声明」 |

关键液态玻璃文件：

- `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\LiquidGlassNavigationBar.kt`
- `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\CombinedBackdrop.kt`
- `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\Lens.kt`
- `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\Vibrancy.kt`
- `D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\InnerShadow.kt`

#### Miuix：实际 UI 组件库

根目录：`D:\Work\interface\miuix-main`

| 内容 | 绝对路径 |
|---|---|
| 许可证 | `D:\Work\interface\miuix-main\LICENSE` |
| 组件文档总目录 | `D:\Work\interface\miuix-main\docs\zh_CN\` |
| 顶栏文档 | `D:\Work\interface\miuix-main\docs\zh_CN\components\basic\topappbar.md` |
| 卡片文档 | `D:\Work\interface\miuix-main\docs\zh_CN\components\basic\card.md` |
| SmallTitle 文档 | `D:\Work\interface\miuix-main\docs\zh_CN\components\basic\smalltitle.md` |
| 模糊指南 | `D:\Work\interface\miuix-main\docs\zh_CN\guide\blur.md` |
| UI 模块源码 | `D:\Work\interface\miuix-main\miuix-ui\` |
| Blur 模块源码 | `D:\Work\interface\miuix-main\miuix-blur\` |
| Squircle 模块源码 | `D:\Work\interface\miuix-main\miuix-squircle\` |
| Material / shader 相关源码（主线结构） | `D:\Work\interface\miuix-main\miuix-material\` |

注意：本地 `miuix-main` 是较新的主线源码，结构可能已经不同于 HMC 锁定的 `0.9.4-rc01`。不要根据主线的目录结构推断 `miuix-shader` 等发布物的 API；依赖坐标与版本以 HMC 的 `D:\HyperMusicCover-main\gradle\libs.versions.toml` 和实际 Gradle 解析结果为准。

本阶段不要读取 `miuix-main` 当前主分支的 Glass 组件来替换 HMC 材质；HMC 没有使用 `miuix-glass`。

#### HyperNavBar：只读页面骨架参考

根目录：`D:\Work\interface\HyperNavBar-main`

| 内容 | 绝对路径 |
|---|---|
| 页面骨架 | `D:\Work\interface\HyperNavBar-main\app\src\main\java\cn\ianzb\hypernavbar\ui\component\AppPageScaffold.kt` |
| 顶栏 | `D:\Work\interface\HyperNavBar-main\app\src\main\java\cn\ianzb\hypernavbar\ui\component\AppTopAppBar.kt` |
| 卡片分组/标题 | `D:\Work\interface\HyperNavBar-main\app\src\main\java\cn\ianzb\hypernavbar\ui\component\SectionTitle.kt` |
| 二级页骨架 | `D:\Work\interface\HyperNavBar-main\app\src\main\java\cn\ianzb\hypernavbar\ui\component\SubPageScaffold.kt` |
| 液态导航栏 | `D:\Work\interface\HyperNavBar-main\app\src\main\java\cn\ianzb\hypernavbar\ui\component\liquid\LiquidGlassNavigationBar.kt` |
| 关于页 | `D:\Work\interface\HyperNavBar-main\app\src\main\java\cn\ianzb\hypernavbar\ui\screen\about\AboutPage.kt` |
| 许可证 | `D:\Work\interface\HyperNavBar-main\LICENSE` |
| 开发规范 | `D:\Work\interface\HyperNavBar-main\docs\development.md` |

#### AndroidLiquidGlass：只读液态玻璃实现参考

根目录：`D:\Work\interface\AndroidLiquidGlass-kmp`

| 内容 | 绝对路径 |
|---|---|
| 核心库源码 | `D:\Work\interface\AndroidLiquidGlass-kmp\backdrop\src\commonMain\kotlin\com\kyant\backdrop\` |
| 底部导航示例 | `D:\Work\interface\AndroidLiquidGlass-kmp\app\src\commonMain\kotlin\com\kyant\backdrop\catalog\components\LiquidBottomTabs.kt` |
| 底部单项示例 | `D:\Work\interface\AndroidLiquidGlass-kmp\app\src\commonMain\kotlin\com\kyant\backdrop\catalog\components\LiquidBottomTab.kt` |
| 说明文档 | `D:\Work\interface\AndroidLiquidGlass-kmp\README.md` |
| 许可证 | `D:\Work\interface\AndroidLiquidGlass-kmp\LICENSE` |

#### github-markdown-css：本阶段不用

- 根目录：`D:\Work\interface\github-markdown-css-main`
- 许可证：`D:\Work\interface\github-markdown-css-main\license`
- 仅在未来实现更新日志时读取，本阶段不要加入依赖。

#### 当前番茄钟项目的关键文件

| 内容 | 绝对路径 |
|---|---|
| 依赖配置 | `D:\Work\pomodoro\app\build.gradle.kts` |
| 一级页外壳与 Pager | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\PomodoroApp.kt` |
| 页面骨架/顶栏模糊 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\util\PageScaffold.kt` |
| 悬浮 Tab 栏 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\navigation\PomodoroTabBar.kt` |
| 玻璃实现 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\glass\Glass.kt` |
| 折射 Shader | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\glass\GlassRefractionShader.kt` |
| 主题 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\theme\Theme.kt` |
| 设置页 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\settings\SettingsScreen.kt` |
| 关于页 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\about\AboutScreen.kt` |
| 计时页 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\timer\TimerScreen.kt` |
| 任务页 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\tasks\TasksScreen.kt` |
| 统计页 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\stats\StatsScreen.kt` |
| 二级页宿主 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\DetailActivity.kt` |
| 二级页目的地 | `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\DetailDestination.kt` |

### 2.1 依赖原则

- **不升级到 `miuix 0.9.5-beta`，也不引入 `miuix-glass`。** HMC 的界面不是用 `miuix-glass` 做的，混用会得到另一种材质体系。
- HMC 使用 `miuix core / ui / shader / blur / preference / icons / squircle`。
- 当前项目已有 `ui / preference / icons / blur / nav`；只有实际编译需要时才补 `miuix-shader`、`miuix-squircle`。
- 一次只增加一个依赖族，加完立即构建和记录原因，不做顺手升级。
- `AndroidLiquidGlass`、`HyperNavBar`、`github-markdown-css` 都不加入 `app/build.gradle.kts`。

### 2.2 许可证边界

- HMC 自有代码整体为 AGPL-3.0。
- HMC 中明确标注 “Adapted from HyperNavBar / AndroidLiquidGlass, Apache-2.0” 的文件，保留原文件头时才可按 Apache-2.0 使用。
- HMC 自己编写的页面逻辑、布局和交互不能直接整段复制到闭源项目。
- **默认策略：Miuix 公共 API + 独立实现；只有带明确 Apache 文件头的实现才允许改编。**
- 每次改编都要记录来源路径、原项目链接、许可证和修改内容。

---

## 三、当前基础与差距

当前项目并不是从零开始，很多地方已经吸收过 HMC/HyperNavBar 的结构：

| 区域 | 当前实现 | 与 HMC 的差距 |
|---|---|---|
| 一级页面 | `HorizontalPager` 四页 | 基本一致 |
| 页面骨架 | `ui/util/PageScaffold.kt` | 已接近；部分逻辑和底部 inset 处理不同 |
| 顶栏模糊 | 自写 `BlurredPageBar` | 应统一到 HMC 的 `BlurredBar` 结构与参数 |
| 卡片间距 | `nextCard()` 12dp | 已接近，但没有完整复刻 `firstCard` 规范 |
| 悬浮导航 | 自写 `PomodoroTabBar` | 交互更丰富，但材质/尺寸与 HMC 默认不同 |
| 关于页 | 自写动态柔光 + 固定图标 | HMC 是 OS3 渐变 + 100dp 图标 + 滚动淡出 + 玻璃卡片 |
| 设置页 | Miuix Card + SmallTitle | 已接近 HMC，需统一间距和顶栏 |
| 二级页 | 独立 `DetailActivity` | 转场机制可保留，仅统一页面内部骨架 |
| 玻璃 | 自写折射 Shader | 可保留；先对齐 HMC 的模糊和卡片材质 |

结论：这是一次**界面收敛和材质校准**，不是全量重写。

---

## 四、目标视觉契约

> 下文若出现相对路径，仅用于描述组件名；执行与交接时以 2.0 和第五节的绝对路径为准。

以下参数和结构是执行时的共同基准。

### 4.1 顶栏与背景

采用 HMC `ui/util/BlurUtils.kt` 的 `TopBarBlurConfig`：

| 参数 | 值 |
|---|---|
| 模糊半径 | `15dp` |
| 渐变曲线 | `10f` |
| 顶栏表面混合透明度 | `0.3f` |
| 滚动渐显距离 | `0dp` |
| 模糊最低版本 | API 33+，低版本使用不透明 surface |

要求：

- 一个页面只录制一张内容 backdrop。
- 顶栏采样页面内容层，不采样自身。
- 页面在列表顶部且顶栏尚未被内容顶住时，不挂全屏模糊层。
- 模糊关闭时，不录制无用背景层。
- 顶栏颜色与正文背景必须连续，不允许出现横向色带。

### 4.2 卡片与间距

采用 HMC `ui/util/CardSpacing.kt`：

```kotlin
firstCard() = padding(12.dp)
nextCard() = padding(horizontal = 12.dp).padding(bottom = 12.dp)
```

要求：

- 页面第一张卡四边 12dp。
- 后续卡片左右 12dp、底部 12dp。
- `SmallTitle` 自带纵向间距，卡前不再额外补顶部间距。
- 每页卡片圆角、卡片色来源必须统一，不能一页白卡、一页灰卡。
- 卡片内容必须有 `fillMaxWidth()` 的子元素，防止 Miuix Card 收缩。

### 4.3 页面骨架

每页统一结构：

```text
Scaffold(popupHost = {})
├── topBar: BlurredBar + TopAppBar
└── content: 单一 Backdrop Box
    └── LazyColumn(
          overscrollEffect = null,
          contentPadding = topBar inset + bottom inset + 额外底栏值,
          modifier = 滚动手感 + nestedScroll
        )
```

要求：

- 顶栏内容 inset 必须放进 `contentPadding`，不能加到列表外部 Modifier。
- `overscrollEffect = null` 与 Miuix `overScrollVertical()` 必须成套使用。
- 二级页没有悬浮底栏时，单独补系统底部 inset。
- 宽屏下仍沿用现有 `centerPageWidth()`；不要为了风格还原重新设计宽屏侧栏。

### 4.4 导航栏

第一阶段只还原 HMC 的**默认悬浮模糊导航栏**：

- 高度、外边距、圆角和背景以 HMC `FloatingNavigationBar` 分支为基准。
- 玻璃使用 `textureBlur` 或当前已验证的等效实现，模糊半径约 25dp。
- 深色使用 `Highlight.GlassStrokeMiddleDark`，浅色使用 `...Light`。
- 选中态、页面切换、手势和 Pager 联动不得退步。
- 当前自写 `PomodoroTabBar` 的 `pageFraction`、拖动切页、指示器跟手必须保留；如 HMC 组件不支持，只迁移外观，不直接替换交互核心。

第二阶段再评估 HMC 的液态玻璃导航：

- 目标是还原其 64dp 高度、透镜、内阴影、鲜艳度和按压拉伸。
- 只允许改编带 Apache 文件头的实现。
- 如果成本或性能不达标，可以停止在悬浮模糊导航，不影响主目标完成。

### 4.5 关于页

参考 HMC `ui/screen/about/AboutPage.kt`，只迁移视觉结构：

- 顶部 100dp 图标，squircle 裁切，圆角 28dp。
- 图标上方约 52dp 留白，随页面滚动淡出和轻微缩小。
- 背景为 OS3 风格动态渐变，只在本页处于前台时运行动画。
- 顶部 `logoSpacer` 驱动滚动进度，标题和图标使用分段淡出。
- 内容卡片使用 16dp 圆角、半透明 Miuix Card；支持模糊时叠加 `textureBlur`。
- 卡片在无模糊能力时退回不透明 `surfaceContainer`，不允许文字穿底。
- 关于页图标继续使用项目已定稿的 A 图标资源，不恢复旧番茄图标。

### 4.6 二级页

保留现有 `DetailActivity` 系统窗口转场：

- 页面内部统一使用新的页面骨架。
- 返回按钮使用 Miuix `Back` 图标，并处理 RTL 镜像。
- 转场动画不重新引入 NavHost 方案。
- 详细页、主题页、计时页、响铃页、备份页、语言页、日志页全部套用同一标题栏和内容边距。

---

## 五、文件改造映射

### 5.1 顶栏模糊与背景采样

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\util\BlurUtils.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\util\PageScaffold.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\glass\Glass.kt`
- 处理：对齐常量、backdrop 生命周期、滚动修饰符和关闭模糊时的回退。

### 5.2 页面骨架

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\util\PageScaffold.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\util\PageScaffold.kt`
- 处理：独立重构；保留当前项目二级页底部 inset 的处理，不复制 HMC 业务参数。

### 5.3 卡片间距

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\util\CardSpacing.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\util\CardSpacing.kt`（新建）
- 处理：抽出 `firstCard/nextCard`，替换 `PageScaffold.kt` 内的私有间距函数。

### 5.4 主导航与 Pager

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\MainActivity.kt`
- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\LiquidGlassNavigationBar.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\PomodoroApp.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\navigation\PomodoroTabBar.kt`
- 处理：先对齐默认悬浮材质；保留现有 `pageFraction`、拖动切页、速度拉伸和 Pager 同步。

### 5.5 关于页

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\about\AboutPage.kt`
- HMC 背景参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\effect\BgEffectBackground.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\about\AboutScreen.kt`
- 当前背景：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\effect\BgEffectBackground.kt`
- 处理：对齐头部、渐变、卡片和滚动阈值；图标继续使用项目 A 图标资源。

### 5.6 致谢页

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\about\CreditsPage.kt`
- 当前目标页面：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\about\CreditsScreen.kt`（新建）
- 当前目标路由：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\DetailDestination.kt`
- 当前目标宿主：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\DetailActivity.kt`
- 入口目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\about\AboutScreen.kt`
- 处理：新增「关于 → 致谢」入口、目的地 key、Activity 分支和分组卡片页面。

### 5.7 设置页

- HMC 参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\settings\SettingsPage.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\settings\SettingsScreen.kt`
- 处理：只统一 `SmallTitle + Card + firstCard/nextCard` 的结构与间距，不改设置项行为。

### 5.8 计时页

- HMC 布局参考：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\screen\home\HomePage.kt`
- 当前目标：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\timer\TimerScreen.kt`
- 处理：只借鉴页面节奏和卡片，不修改圆环、状态机或按钮语义。

### 5.9 任务页与统计页

- 当前任务页：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\tasks\TasksScreen.kt`
- 当前统计页：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\stats\StatsScreen.kt`
- 当前统计详情：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\stats\StatsDetailScreen.kt`
- 处理：统一卡片、间距、背景与底栏留白；不修改查询逻辑和统计数据。

### 5.10 液态玻璃（可选）

- HMC 参考目录：`D:\HyperMusicCover-main\app\src\main\java\com\os4\musiccover\ui\component\liquid\`
- AndroidLiquidGlass 核心：`D:\Work\interface\AndroidLiquidGlass-kmp\backdrop\src\commonMain\kotlin\com\kyant\backdrop\`
- AndroidLiquidGlass 底部栏示例：`D:\Work\interface\AndroidLiquidGlass-kmp\app\src\commonMain\kotlin\com\kyant\backdrop\catalog\components\LiquidBottomTabs.kt`
- 当前目标目录：`D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\glass\` 或新建 `D:\Work\pomodoro\app\src\main\java\com\david\pomodoro\ui\liquid\`
- 处理：第二阶段筛选 Apache 文件头后独立实现；不直接替换默认导航。

---

## 六、执行阶段

### P0：视觉基线与许可证

- [ ] 确认本项目的分发许可证；在未决定前，不复制 HMC 自有代码。
- [ ] 创建当前源码备份或 Git 提交，确保可回滚。
- [ ] 在参考设备上截取 HMC 的浅色/深色截图：设置、关于、致谢、二级页、默认悬浮导航。
- [ ] 在 `D:\Work\pomodoro\screenshots\hmc-parity\reference\` 保存 HMC 参考截图。
- [ ] 在当前 App 截取相同页面，固定 1080×2400、420dpi、默认字体。
- [ ] 在 `D:\Work\pomodoro\screenshots\hmc-parity\current\` 保存当前 App 截图。
- [ ] 在 `D:\Work\pomodoro\screenshots\hmc-parity\compare\` 保存并排对照图。
- [ ] 记录 HMC 参考源码路径与许可证状态到变更说明。

**完成条件：** 有一组可重复比较的基准图，且许可证边界明确。

### P1：依赖和设计基础

- [ ] 保持 Miuix `0.9.4`，不升级 `miuix-glass`。
- [ ] 检查当前依赖是否已包含 `squircleClip` 与所需 shader API。
- [ ] 如果确实缺失，只增加：
  - `top.yukonga.miuix.kmp:miuix-squircle-android:0.9.4`
  - `top.yukonga.miuix.kmp:miuix-shader-android:0.9.4`
- [ ] 增加后立即跑 `assembleDebug + testDebugUnitTest`。
- [ ] 建立统一视觉常量：顶栏模糊、卡片圆角、页面间距、导航高度。
- [ ] 保留番茄红色板，不切换到 HMC 的动态取色。

**完成条件：** 不靠大版本升级即可使用 HMC 所需 API，构建通过。

### P2：公共页面骨架与卡片规范

- [ ] 抽出 `ui/util/CardSpacing.kt`，把 `firstCard/nextCard` 作为唯一入口。
- [ ] 将 `PageScaffold` 的顶栏模糊统一为 HMC 参数。
- [ ] 确保每个页面只有一张 backdrop。
- [ ] 修正列表 inset：顶栏 inset 只进 `contentPadding`。
- [ ] 统一 `overscrollEffect = null`、越界回弹和 `nestedScroll` 的绑定方式。
- [ ] 统一二级页底部系统 inset。
- [ ] 统一返回按钮图标、RTL 镜像和无障碍描述。

**完成条件：** 任意一页都不出现顶栏色带、双重模糊、底部被遮挡或顶栏不折叠。

### P3：主导航与页面外壳

- [ ] 在不破坏 Pager 的前提下，对齐 HMC 默认悬浮导航的尺寸、外边距、圆角和模糊。
- [ ] 保留当前指示器跟手、拖动切换、速度拉伸和弹簧回位。
- [ ] 对齐 HMC 的导航图标尺寸、标签字号和选中透明度。
- [ ] 深色/浅色分别使用对应 Highlight。
- [ ] 关闭模糊时使用实色 `surfaceContainer`，禁止半透明残影。
- [ ] 验证四个 Tab 的点击、滑动、快速连点、返回键回首页。

**完成条件：** 外观接近 HMC 默认悬浮底栏，交互不弱于当前版本。

### P4：关于页与致谢页样板

- [ ] 关于页头部改为 100dp squircle 图标。
- [ ] 对齐约 52dp 顶部留白、标题、版本号的层级与间距。
- [ ] 接入 OS3 渐变背景；离屏时停止动画。
- [ ] 实现图标、标题、版本号的分段淡出，阈值对齐 HMC。
- [ ] 顶部栏随滚动渐显背景，避免内容穿到返回键下。
- [ ] 卡片改用 16dp 圆角 + HMC 卡间距。
- [ ] 支持模糊时使用 `textureBlur`，不支持时退回不透明卡片。
- [ ] 新增关于 → 致谢页，使用 HMC 相同的分组卡片和 ArrowPreference 行。
- [ ] 将现有占位 Toast 改为真实跳转或隐藏入口。

**完成条件：** 关于页成为整个项目的视觉样板，浅色/深色均通过对照检查。

### P5：设置页与全部二级页

- [ ] 设置主页统一 `SmallTitle + Card + firstCard/nextCard` 节奏。
- [ ] 所有二级页迁移到同一 `PageScaffold`。
- [ ] 统一卡片圆角、内边距、标题字号和底部间距。
- [ ] 统一弹窗、下拉、滑块和 Snackbar 的材质与圆角。
- [ ] 检查长标题、字体放大、横屏时不溢出。
- [ ] 保留现有页面内容和交互，不借机改业务逻辑。

**完成条件：** 设置与所有二级页在同一屏切换时没有明显骨架跳变。

### P6：计时、任务、统计页的视觉收口

- [ ] 计时页保留圆环和品牌识别，只统一背景、顶部留白、卡片和按钮材质。
- [ ] 任务页统一卡片、列表间距、空状态文字和新建弹窗。
- [ ] 统计页统一卡片、图表容器、标题和间距。
- [ ] 所有一级页共用同一背景层和底栏留白。
- [ ] 不修改统计口径、计时语义或数据模型。

**完成条件：** 四个一级页属于同一套设计系统，且核心功能回归通过。

### P7：液态玻璃导航（可选）

- [ ] 从 HMC 的 `ui/component/liquid` 中筛选带 Apache 文件头的实现。
- [ ] 保留版权头、来源和修改说明。
- [ ] 先做独立预览，不直接替换默认导航。
- [ ] 达到可接受手感后再作为导航样式选项。
- [ ] 若性能、折射或触控不达标，停止在 P6，不阻塞交付。

**完成条件：** 液态导航可以独立回退；不开启时不影响默认悬浮导航。

---

## 七、验收标准

### 7.1 视觉验收

- [ ] 顶栏、正文和背景色连续，无横向断层。
- [ ] 卡片外边距、圆角、颜色和分组节奏统一。
- [ ] 大标题折叠、小标题渐入与 HMC 一致。
- [ ] 背景模糊只作用于需要采样的内容，不出现双录层。
- [ ] 关于页头部、渐变、卡片和淡出顺序与 HMC 对照通过。
- [ ] 悬浮导航的尺寸、圆角、模糊、选中态和 HMC 对照通过。
- [ ] 浅色、深色、横屏三种状态都完成截图对照。
- [ ] 不残留 HMC 的音乐、歌词或更新日志文案。

### 7.2 功能回归

- [ ] 四个一级页左右滑动正常。
- [ ] 点击 Tab、快速连点、指示器跟手正常。
- [ ] 非计时页按返回先回计时页。
- [ ] 所有二级页进入、返回、预测性返回正常。
- [ ] 主题切换后页面材质和系统栏图标同步。
- [ ] 模糊关闭、API < 33 时使用实色回退，不崩溃。
- [ ] 计时、任务、统计、设置等原有功能不受影响。

### 7.3 性能与质量

- [ ] 同一设备、同一构建类型下，Tab 切页和二级页转场的帧率不低于改造前基线。
- [ ] 关于页离屏后停止动态背景。
- [ ] 模糊关闭时不录制背景层。
- [ ] 构建通过：`:app:assembleDebug`
- [ ] 单测通过：`:app:testDebugUnitTest`
- [ ] 不新增 Lint 错误。
- [ ] Release/R8 构建可完成，资源未被错误裁剪。

---

## 八、建议的实际开工顺序

不要一次改全项目，按下面顺序提交：

1. 基线截图与许可证记录。
2. 依赖审计，确认是否需要 `miuix-squircle` / `miuix-shader`。
3. 抽出 `CardSpacing.kt`，统一 `PageScaffold`。
4. 只改「关于页」，形成可对照的样板。
5. 用同一样板改「设置页」，确认不是关于页特例。
6. 改一个二级页，验证 `DetailActivity` 的页面骨架。
7. 再批量迁移其余二级页。
8. 对齐主导航材质。
9. 收口计时、任务、统计页。
10. 最后才评估液态玻璃导航。

每一步结束都要做一次截图对照和构建，避免到最后才发现整体骨架不兼容。

---

## 九、风险与对策

| 风险 | 后果 | 对策 |
|---|---|---|
| 直接复制 HMC 源码 | AGPL 传染或版权不清 | 优先独立实现；仅改编有 Apache 文件头的文件并保留声明 |
| 同时上 Miuix Glass 与 HMC 材质 | 两套模糊/折射互相覆盖 | 本阶段固定 Miuix 0.9.4 + blur，不引入 `miuix-glass` |
| 为外观替换自写 TabBar | Pager 跟手和拖动切页退化 | 先保留交互内核，只替换外观层 |
| 盲目全页面挂 backdrop | 内存、帧率和功耗上升 | 只在需要时录制；离屏停止动态效果 |
| 未固定截图基线 | 改完只凭感觉判断 | P0 必须先完成并排截图 |
| 页面迁移混入业务修改 | 问题难定位、回滚困难 | 风格 PR 不碰 Room、计时和设置逻辑 |

---

## 十、完成定义

本计划完成时，应当满足：

- 番茄钟具备与 HMC 相同的 Miuix 页面语言、顶栏模糊、卡片节奏和关于页结构；
- 默认悬浮导航的材质和动效达到参考水准，现有 Pager 交互没有退化；
- 所有页面共享一套 `PageScaffold`、间距和卡片规范；
- 不依赖 HyperNavBar、AndroidLiquidGlass 或 github-markdown-css 的运行时包；
- 没有新增许可证风险；
- 构建、单测、浅色/深色截图对照和核心功能回归全部通过。
