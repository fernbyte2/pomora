package com.david.pomodoro

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.david.pomodoro.ui.glass.Glass
import com.david.pomodoro.ui.glass.GlassBackground
import com.david.pomodoro.ui.glass.LocalGlassBackdrop
import com.david.pomodoro.ui.navigation.LocalBottomBarInset
import com.david.pomodoro.ui.navigation.PomodoroTabBar
import com.david.pomodoro.ui.navigation.PomodoroTabItem
import com.david.pomodoro.ui.navigation.StatsBarIcon
import com.david.pomodoro.ui.settings.SettingsScreen
import com.david.pomodoro.ui.stats.StatsScreen
import com.david.pomodoro.ui.tasks.TasksScreen
import com.david.pomodoro.ui.timer.TimerScreen
import com.david.pomodoro.ui.util.PagerNavigationSpringSpec
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tasks
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * App 顶层脚手架：背景层 + Miuix Scaffold + 悬浮玻璃导航栏 + 4 个一级页面。
 *
 * 一级页面（计时 / 任务 / 统计 / 设置）不再是 4 条独立路由，而是一个 [HorizontalPager]：
 * 手指可以直接左右滑，Tab 栏只负责驱动同一个 pager，两种入口的落点、动画、页面状态完全一致。
 * 这样也顺手解决了「滑到一半再从 Tab 点回去」这类路由式导航做不到的中间态。
 *
 * 二级页面（主题 / 计时 / 响铃 / 备份 / 语言 / 统计详情 / 关于 / 日志）不再压在 NavHost 上，
 * 而是各自打开一个独立 Activity（[DetailActivity]）—— 与 HyperMusicCover / HyperModifier 一致：
 * 进/出走系统窗口转场，完全不占 Compose 的组合与测量帧预算，点击和返回才会「跟手」。
 * 因为不再有二级路由，这里也不需要 NavHost，一级页就只剩一个 pager 壳。
 */
@Composable
fun PomodoroApp() {
    val context = LocalContext.current
    val pages = TopLevelDestination.entries
    // pagerState 直接挂在这里：MainActivity 不会因为进二级页被销毁（二级页是另一个 Activity），
    // 所以页面位置天然保留，回来还是停在原来那一页。
    val pagerState = rememberPagerState(pageCount = { pages.size })

    // 离屏页预先组合的页数。
    //
    // 两头的实测（swiftshader 模拟器，连点 8 次 Tab）：
    //   beyond = 1 → 掉帧 12.7%，冷启动 1330ms
    //   beyond = 3 → 掉帧  5.2%，冷启动 1710ms（首帧要多组三页）
    //   beyond = 0 → 掉帧 23.3%，比 1 还差（滑到的页必须当场组合）
    // beyond = 3 才能让切页不卡，但那三页的组合开销会把冷启动拖长 370ms。
    //
    // 早先的折中是「先 1，等 800ms 再分两拍放到 3」，结果是：那两拍（实测 121ms + 141ms 的长帧）
    // 恰好落在用户刚看到 TAB、手指按下去的瞬间 —— 反馈里的「刚出 TAB 就点会卡一下」就是它。
    // 现在改成在启动图还盖着的时候一次放到 3：组帧的开销藏在启动图后面，用户看不见，
    // 等 TAB 露出来时四页已经全在内存里，立刻点也不会撞上组合。
    var beyondCount by remember { mutableIntStateOf(1) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var isNavigating by remember { mutableStateOf(false) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    // 告诉 MainActivity「内容真的组合好了」，让它放行启动图（见 holdSplashUntilContentIsReady）。
    // 用 LocalView 拿窗口，而不是 Activity 强转：Compose 预览和测试里没有 MainActivity。
    val view = LocalView.current
    LaunchedEffect(Unit) {
        // 等首帧的组合/测量走完，再放开预组合。
        withFrameNanos { }
        // 分两拍放开（1 → 2 → 3），而不是一次跳到 3：
        // 一次跳 3 会把另外两页的组合全压进同一帧，实测那一帧 1277ms
        // （draw-VRI 374ms，其中 measureAndLayout 312ms）。拆成两拍后每帧只有一半。
        // 这两拍同样藏在启动图后面 —— 启动图要等下面 markUiReady 才撤。
        beyondCount = 2
        withFrameNanos { }
        withFrameNanos { }
        beyondCount = 3
        // 再等两帧，让相邻页的组合真的落到这一帧里，之后才允许揭开启动图。
        withFrameNanos { }
        withFrameNanos { }
        (view.context as? MainActivity)?.markUiReady()
    }

    // 背景图层：录制「页面内容」（先铺底色，再录内容），导航栏玻璃采样它 —— 照抄 HyperMusicCover。
    val captureColor = MiuixTheme.colorScheme.background
    val backdrop = rememberLayerBackdrop {
        drawRect(captureColor)
        drawContent()
    }
    val barColor = MiuixTheme.colorScheme.surfaceContainer.copy(
        alpha = if (Glass.supportsBlur) 0.45f else 0.96f
    )

    /** 抬手/点 Tab 都走这里，动画曲线与 HyperMusicCover 一致（弹簧，不是 Material 的 tween）。 */
    fun goToPage(index: Int) {
        if (index == selectedIndex) return
        navJob?.cancel()
        selectedIndex = index
        isNavigating = true
        navJob = scope.launch {
            val myJob = coroutineContext[Job]
            try {
                pagerState.scroll(MutatePriority.UserInput) {
                    val layoutInfo = pagerState.layoutInfo
                    val pageSize = layoutInfo.pageSize + layoutInfo.pageSpacing
                    val currentDistanceInPages =
                        index - pagerState.currentPage - pagerState.currentPageOffsetFraction
                    val scrollPixels = currentDistanceInPages * pageSize
                    var previousValue = 0f
                    animate(
                        initialValue = 0f,
                        targetValue = scrollPixels,
                        animationSpec = PagerNavigationSpringSpec
                    ) { currentValue, _ ->
                        previousValue += scrollBy(currentValue - previousValue)
                    }
                }
                if (pagerState.currentPage != index) {
                    pagerState.scrollToPage(index)
                }
            } finally {
                if (navJob == myJob) {
                    isNavigating = false
                    if (pagerState.currentPage != index) {
                        selectedIndex = pagerState.currentPage
                    }
                }
            }
        }
    }

    // 滑动落页后把选中态同步回 Tab 栏（点 Tab 触发的导航期间不抢）。
    LaunchedEffect(pagerState.currentPage) {
        if (!isNavigating && selectedIndex != pagerState.currentPage) {
            selectedIndex = pagerState.currentPage
        }
    }

    // 不在第一页时，返回键先回计时页，而不是直接退出 App。
    BackHandler(enabled = selectedIndex != 0) { goToPage(0) }

    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                bottomBar = {
                    // 紧凑胶囊 Tab 栏（54dp，图标上/文字下），玻璃底由 glassBackdrop 提供。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PomodoroTabBar(
                            items = pages.map { destination ->
                                PomodoroTabItem(
                                    key = destination.route,
                                    label = destination.label,
                                    icon = destination.icon()
                                )
                            },
                            selectedKey = pages[selectedIndex].route,
                            backdrop = backdrop,
                            onItemSelected = { item ->
                                val index = pages.indexOfFirst { it.route == item.key }
                                if (index >= 0) goToPage(index)
                            },
                            containerColor = barColor,
                            // 指示器跟手：滑动过程中按 pager 的分数位置实时移动，
                            // 读完即走布局回调，不会让整棵树跟着每帧重组。
                            pageFraction = {
                                if (isNavigating) null
                                else pagerState.currentPage + pagerState.currentPageOffsetFraction
                            }
                        )
                    }
                }
            ) { innerPadding ->
                // 只有页面内容层被录制，导航栏是兄弟节点（HyperMusicCover 的 PageScaffold 同构）。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.background)
                        .layerBackdrop(backdrop)
                ) {
                    GlassBackground(modifier = Modifier.matchParentSize())
                    CompositionLocalProvider(LocalBottomBarInset provides 100.dp) {
                        HorizontalPager(
                            state = pagerState,
                            // 相邻页预先组合：切换时目标页已经组好，
                            // 动画帧里不必再跑组合/测量。页数见 beyondCount 的注释。
                            beyondViewportPageCount = beyondCount,
                            overscrollEffect = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                                    end = innerPadding.calculateEndPadding(LocalLayoutDirection.current)
                                )
                        ) { page ->
                            when (pages[page]) {
                                TopLevelDestination.Timer -> TimerScreen()
                                TopLevelDestination.Tasks -> TasksScreen()
                                TopLevelDestination.Stats -> StatsScreen(
                                    // pager 会让页面常驻，LaunchedEffect(Unit) 只在首次组合时跑；
                                    // 传一个"我是当前页"的判断，每次滑回来才重新拉统计。
                                    isCurrent = { pagerState.currentPage == page },
                                    onOpenRange = { range ->
                                        context.openDetail(DetailDestination.StatsDetail, range)
                                    }
                                )
                                TopLevelDestination.Settings -> SettingsScreen(
                                    onOpenTheme = { context.openDetail(DetailDestination.Theme) },
                                    onOpenTimer = { context.openDetail(DetailDestination.TimerSettings) },
                                    onOpenAlarm = { context.openDetail(DetailDestination.Alarm) },
                                    onOpenBackup = { context.openDetail(DetailDestination.Backup) },
                                    onOpenLanguage = { context.openDetail(DetailDestination.Language) },
                                    onOpenLogs = { context.openDetail(DetailDestination.Logs) },
                                    onOpenAbout = { context.openDetail(DetailDestination.About) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 底部导航的 4 个一级页面。顺序即 pager 的页序，也是导航栏展示顺序。 */
enum class TopLevelDestination(
    val route: String,
    val label: String
) {
    Timer("timer", "计时"),
    Tasks("tasks", "任务"),
    Stats("stats", "统计"),
    Settings("settings", "设置");

    fun icon(): ImageVector = when (this) {
        Timer -> MiuixIcons.Timer
        Tasks -> MiuixIcons.Tasks
        // 统计用自绘的三根递增柱状图：miuix 图标库里没有柱状图/趋势图标，
        // 原来借用的 Store 是个购物袋，和「统计」毫无关系。
        Stats -> StatsBarIcon
        Settings -> MiuixIcons.Settings
    }
}
