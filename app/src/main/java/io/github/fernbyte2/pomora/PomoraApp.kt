package io.github.fernbyte2.pomora

import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.ui.glass.GlassBackground
import io.github.fernbyte2.pomora.ui.glass.LocalBlurEnabled
import io.github.fernbyte2.pomora.ui.glass.LocalGlassBackdrop
import io.github.fernbyte2.pomora.ui.navigation.LocalBottomBarInset
import io.github.fernbyte2.pomora.ui.navigation.PomoraTabBar
import io.github.fernbyte2.pomora.ui.navigation.PomoraTabBarDefaults
import io.github.fernbyte2.pomora.ui.navigation.PomoraTabItem
import io.github.fernbyte2.pomora.ui.navigation.StatsBarIcon
import io.github.fernbyte2.pomora.ui.settings.SettingsScreen
import io.github.fernbyte2.pomora.ui.stats.StatsScreen
import io.github.fernbyte2.pomora.ui.tasks.TasksScreen
import io.github.fernbyte2.pomora.ui.timer.TimerScreen
import io.github.fernbyte2.pomora.ui.util.HmcStyleTokens
import io.github.fernbyte2.pomora.ui.util.PagerNavigationSpringSpec
import io.github.fernbyte2.pomora.ui.util.rememberBlurBackdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tasks
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * App 顶层脚手架：背景层 + Miuix Scaffold + 悬浮模糊导航栏 + 4 个一级页面 Pager。
 *
 * 对齐 HyperMusicCover `MainActivity.MainScreen` 的图层结构：
 * - 模糊开启且系统支持时才创建并挂载 `layerBackdrop`，关闭模糊时不录制离屏层；
 * - 悬浮底栏外边距对齐 Miuix `FloatingNavigationBar`（手势导航条下留 24dp 净距，水平留 36dp 外距）；
 * - 保留预组合两拍展开、弹簧切页与 `pageFraction` 跟手联动。
 */
@Composable
fun PomoraApp(
    isBlurEnabled: Boolean = LocalBlurEnabled.current,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? PomoraApplication
    val pages = TopLevelDestination.entries
    val pagerState = rememberPagerState(pageCount = { pages.size })

    var beyondCount by remember { mutableIntStateOf(1) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var isNavigating by remember { mutableStateOf(false) }
    // 非 Compose 状态引用：取消/替换切页协程不需要触发顶层重组。
    val navJobHolder = remember { arrayOfNulls<Job>(1) }
    val scope = rememberCoroutineScope()

    val view = LocalView.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        beyondCount = 2
        withFrameNanos { }
        withFrameNanos { }
        beyondCount = 3
        // 短上限等待 DataStore、统计预热与计时快照恢复在启动图撤掉前合流，
        // 避免首帧刚显示就闪过默认 25:00 空闲态或撞上数据回流重组造成掉帧。
        withTimeoutOrNull(INITIAL_WARMUP_WAIT_MS) {
            app?.awaitInitialWarmup()
            app?.timerController?.awaitRecovered()
        }
        withFrameNanos { }
        withFrameNanos { }
        (view.context as? MainActivity)?.markUiReady()
    }

    val backdrop = rememberBlurBackdrop(isBlurEnabled)
    val resources = LocalResources.current
    val tabItems = remember(pages, resources) {
        pages.map { destination ->
            PomoraTabItem(
                key = destination.route,
                label = resources.getString(destination.labelRes),
                icon = destination.icon(),
            )
        }
    }

    val goToPage: (Int) -> Unit = remember(pagerState, scope) {
        { index: Int ->
            if (index != selectedIndex) {
                navJobHolder[0]?.cancel()
                selectedIndex = index
                isNavigating = true
                navJobHolder[0] = scope.launch {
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
                                animationSpec = PagerNavigationSpringSpec,
                            ) { currentValue, _ ->
                                previousValue += scrollBy(currentValue - previousValue)
                            }
                        }
                        if (pagerState.currentPage != index) {
                            pagerState.scrollToPage(index)
                        }
                    } finally {
                        if (navJobHolder[0] == myJob) {
                            isNavigating = false
                            if (pagerState.currentPage != index) {
                                selectedIndex = pagerState.currentPage
                            }
                        }
                    }
                }
            }
        }
    }

    // 通过 snapshotFlow 监听页码变化，避免在 PomoraApp 组合阶段读取 pagerState.currentPage，
    // 防止一次跨页弹簧动画（0→1→2）在半途中反复触发顶层重组。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (!isNavigating && selectedIndex != page) {
                selectedIndex = page
            }
        }
    }

    PagerBackHandler(
        selectedIndexProvider = { selectedIndex },
        onBackToHome = { goToPage(0) },
    )

    val onTabSelected: (PomoraTabItem) -> Unit = remember(pages, goToPage) {
        { item ->
            val index = pages.indexOfFirst { it.route == item.key }
            if (index >= 0) goToPage(index)
        }
    }
    val pageFractionProvider: () -> Float? = remember(pagerState) {
        {
            if (isNavigating) null
            else pagerState.currentPage + pagerState.currentPageOffsetFraction
        }
    }
    val onOpenRange: (io.github.fernbyte2.pomora.ui.stats.StatsRange) -> Unit = remember(context) {
        { range -> context.openDetail(DetailDestination.StatsDetail, range) }
    }
    val onOpenHistory = remember(context) { { context.openDetail(DetailDestination.SessionHistory) } }
    val onOpenTheme = remember(context) { { context.openDetail(DetailDestination.Theme) } }
    val onOpenTimer = remember(context) { { context.openDetail(DetailDestination.TimerSettings) } }
    val onOpenAlarm = remember(context) { { context.openDetail(DetailDestination.Alarm) } }
    val onOpenBackup = remember(context) { { context.openDetail(DetailDestination.Backup) } }
    val onOpenLanguage = remember(context) { { context.openDetail(DetailDestination.Language) } }
    val onOpenLogs = remember(context) { { context.openDetail(DetailDestination.Logs) } }
    val onOpenAbout = remember(context) { { context.openDetail(DetailDestination.About) } }

    // 与 Miuix FloatingNavigationBar 的底部留白策略对齐：手势条 <= 16dp 时取 24dp，三键导航 >= 32dp 时贴系统高度 + 8dp
    val systemBottom = WindowInsets.navigationBars
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()
    val navBottomMargin = when {
        systemBottom <= 16.dp -> 24.dp
        systemBottom >= 32.dp -> systemBottom + 8.dp
        else -> 12.dp + systemBottom
    }
    val bottomContentClearance = PomoraTabBarDefaults.Height + navBottomMargin + 16.dp

    CompositionLocalProvider(
        LocalBlurEnabled provides isBlurEnabled,
        LocalGlassBackdrop provides backdrop,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                bottomBar = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.displayCutout
                                    .union(WindowInsets.navigationBars)
                                    .only(WindowInsetsSides.Horizontal)
                            )
                            .padding(
                                start = PomoraTabBarDefaults.HorizontalOutsidePadding,
                                end = PomoraTabBarDefaults.HorizontalOutsidePadding,
                                top = 8.dp,
                                bottom = navBottomMargin,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        PomoraTabBar(
                            items = tabItems,
                            selectedKey = pages[selectedIndex].route,
                            backdrop = backdrop,
                            isBlurEnabled = isBlurEnabled,
                            onItemSelected = onTabSelected,
                            pageFraction = pageFractionProvider,
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface)
                        .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
                ) {
                    GlassBackground(modifier = Modifier.matchParentSize())
                    CompositionLocalProvider(
                        LocalBottomBarInset provides maxOf(
                            bottomContentClearance,
                            HmcStyleTokens.BottomNavContentClearance,
                        )
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = beyondCount,
                            overscrollEffect = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
                                    end = innerPadding.calculateEndPadding(LocalLayoutDirection.current),
                                ),
                        ) { page ->
                            // 每页挂独立 RenderNode 图层（CompositingStrategy.Auto，不分配离屏位图），
                            // 横向弹簧切页时仅平移硬件显示列表，避免每帧重录子页 Canvas / Card 绘制指令。
                            Box(modifier = Modifier.fillMaxSize().graphicsLayer {}) {
                                when (pages[page]) {
                                    TopLevelDestination.Timer -> TimerScreen(
                                        isCurrent = { pagerState.currentPage == page },
                                    )
                                    TopLevelDestination.Tasks -> TasksScreen()
                                    TopLevelDestination.Stats -> StatsScreen(
                                        // 等切页动画完全停稳再决定是否按需刷新，避免动画中途抢占主线程。
                                        isCurrent = {
                                            pagerState.settledPage == page && !pagerState.isScrollInProgress
                                        },
                                        onOpenRange = onOpenRange,
                                        onOpenHistory = onOpenHistory,
                                    )
                                    TopLevelDestination.Settings -> SettingsScreen(
                                        onOpenTheme = onOpenTheme,
                                        onOpenTimer = onOpenTimer,
                                        onOpenAlarm = onOpenAlarm,
                                        onOpenBackup = onOpenBackup,
                                        onOpenLanguage = onOpenLanguage,
                                        onOpenLogs = onOpenLogs,
                                        onOpenAbout = onOpenAbout,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 把 BackHandler 隔离到独立重组作用域，切换 Tab 时不牵连外层 PomoraApp / HorizontalPager。 */
@Composable
private fun PagerBackHandler(
    selectedIndexProvider: () -> Int,
    onBackToHome: () -> Unit,
) {
    BackHandler(enabled = selectedIndexProvider() != 0, onBack = onBackToHome)
}

/** 启动图撤掉前等待 DataStore 与统计预热合流的上限（正常 <50ms，超时立即放行）。 */
private const val INITIAL_WARMUP_WAIT_MS = 250L

/** 底部导航的 4 个一级页面。顺序即 pager 的页序，也是导航栏展示顺序。 */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
) {
    Timer("timer", R.string.tab_timer),
    Tasks("tasks", R.string.tab_tasks),
    Stats("stats", R.string.tab_stats),
    Settings("settings", R.string.tab_settings);

    fun icon(): ImageVector = when (this) {
        Timer -> MiuixIcons.Timer
        Tasks -> MiuixIcons.Tasks
        Stats -> StatsBarIcon
        Settings -> MiuixIcons.Settings
    }
}
