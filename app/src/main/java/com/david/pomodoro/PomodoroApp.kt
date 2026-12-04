package com.david.pomodoro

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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.david.pomodoro.ui.glass.GlassBackground
import com.david.pomodoro.ui.glass.LocalBlurEnabled
import com.david.pomodoro.ui.glass.LocalGlassBackdrop
import com.david.pomodoro.ui.navigation.LocalBottomBarInset
import com.david.pomodoro.ui.navigation.PomodoroTabBar
import com.david.pomodoro.ui.navigation.PomodoroTabBarDefaults
import com.david.pomodoro.ui.navigation.PomodoroTabItem
import com.david.pomodoro.ui.navigation.StatsBarIcon
import com.david.pomodoro.ui.settings.SettingsScreen
import com.david.pomodoro.ui.stats.StatsScreen
import com.david.pomodoro.ui.tasks.TasksScreen
import com.david.pomodoro.ui.timer.TimerScreen
import com.david.pomodoro.ui.util.HmcStyleTokens
import com.david.pomodoro.ui.util.PagerNavigationSpringSpec
import com.david.pomodoro.ui.util.rememberBlurBackdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
fun PomodoroApp(
    isBlurEnabled: Boolean = LocalBlurEnabled.current,
) {
    val context = LocalContext.current
    val pages = TopLevelDestination.entries
    val pagerState = rememberPagerState(pageCount = { pages.size })

    var beyondCount by remember { mutableIntStateOf(1) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var isNavigating by remember { mutableStateOf(false) }
    var navJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    val view = LocalView.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        beyondCount = 2
        withFrameNanos { }
        withFrameNanos { }
        beyondCount = 3
        withFrameNanos { }
        withFrameNanos { }
        (view.context as? MainActivity)?.markUiReady()
    }

    val backdrop = rememberBlurBackdrop(isBlurEnabled)
    val tabItems = remember(pages) {
        pages.map { destination ->
            PomodoroTabItem(
                key = destination.route,
                label = destination.label,
                icon = destination.icon(),
            )
        }
    }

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
                        animationSpec = PagerNavigationSpringSpec,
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

    LaunchedEffect(pagerState.currentPage) {
        if (!isNavigating && selectedIndex != pagerState.currentPage) {
            selectedIndex = pagerState.currentPage
        }
    }

    BackHandler(enabled = selectedIndex != 0) { goToPage(0) }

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
    val bottomContentClearance = PomodoroTabBarDefaults.Height + navBottomMargin + 16.dp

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
                                start = PomodoroTabBarDefaults.HorizontalOutsidePadding,
                                end = PomodoroTabBarDefaults.HorizontalOutsidePadding,
                                top = 8.dp,
                                bottom = navBottomMargin,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        PomodoroTabBar(
                            items = tabItems,
                            selectedKey = pages[selectedIndex].route,
                            backdrop = backdrop,
                            isBlurEnabled = isBlurEnabled,
                            onItemSelected = { item ->
                                val index = pages.indexOfFirst { it.route == item.key }
                                if (index >= 0) goToPage(index)
                            },
                            pageFraction = {
                                if (isNavigating) null
                                else pagerState.currentPage + pagerState.currentPageOffsetFraction
                            },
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
                            when (pages[page]) {
                                TopLevelDestination.Timer -> TimerScreen()
                                TopLevelDestination.Tasks -> TasksScreen()
                                TopLevelDestination.Stats -> StatsScreen(
                                    isCurrent = { pagerState.currentPage == page },
                                    onOpenRange = { range ->
                                        context.openDetail(DetailDestination.StatsDetail, range)
                                    },
                                )
                                TopLevelDestination.Settings -> SettingsScreen(
                                    onOpenTheme = { context.openDetail(DetailDestination.Theme) },
                                    onOpenTimer = { context.openDetail(DetailDestination.TimerSettings) },
                                    onOpenAlarm = { context.openDetail(DetailDestination.Alarm) },
                                    onOpenBackup = { context.openDetail(DetailDestination.Backup) },
                                    onOpenLanguage = { context.openDetail(DetailDestination.Language) },
                                    onOpenLogs = { context.openDetail(DetailDestination.Logs) },
                                    onOpenAbout = { context.openDetail(DetailDestination.About) },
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
    val label: String,
) {
    Timer("timer", "计时"),
    Tasks("tasks", "任务"),
    Stats("stats", "统计"),
    Settings("settings", "设置");

    fun icon(): ImageVector = when (this) {
        Timer -> MiuixIcons.Timer
        Tasks -> MiuixIcons.Tasks
        Stats -> StatsBarIcon
        Settings -> MiuixIcons.Settings
    }
}
