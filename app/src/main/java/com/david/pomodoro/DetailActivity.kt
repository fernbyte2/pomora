package com.david.pomodoro

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.david.pomodoro.theme.PomodoroTheme
import com.david.pomodoro.theme.ThemeMode
import com.david.pomodoro.ui.about.AboutScreen
import com.david.pomodoro.ui.about.CreditsScreen
import com.david.pomodoro.ui.about.LicenseDocument
import com.david.pomodoro.ui.about.LicenseScreen
import com.david.pomodoro.ui.about.LicenseTextScreen
import com.david.pomodoro.ui.logs.LogsScreen
import com.david.pomodoro.ui.settings.AlarmSettingsScreen
import com.david.pomodoro.ui.settings.BackupScreen
import com.david.pomodoro.ui.settings.LanguageScreen
import com.david.pomodoro.ui.settings.ThemeScreen
import com.david.pomodoro.ui.settings.TimerSettingsScreen
import com.david.pomodoro.ui.stats.StatsDetailScreen
import com.david.pomodoro.ui.stats.StatsRange
import top.yukonga.miuix.kmp.basic.Scaffold

/**
 * 二级页的宿主 Activity。
 *
 * 与 HyperModifier 的 `DetailSettingsActivity` 同构：把「设置里的一个选项」做成独立
 * Activity，进/出的转场交给系统窗口动画（约 250ms、GPU 合成、完全不占 Compose 重组与
 * 测量帧预算）。此前这些二级页挤在单 Activity + NavHost 里，即便把入场滑动从布局阶段
 * 挪到了 `graphicsLayer` 绘制阶段，目标页首次组合 + 首帧排版的那一下仍然比原生窗口转场
 * 慢半拍 —— 用户反馈的「点击选项、返回时不跟手」就是它。
 *
 * 进：`startActivity` 自带系统窗口转场；出：返回箭头和系统返回键都走 [finishAfterTransition]，
 * 反向播放同一段转场。
 */
class DetailActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val destination = DetailDestination.fromKey(intent.getStringExtra(EXTRA_DESTINATION))
        if (destination == null) {
            finish()
            return
        }
        val range = StatsRange.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_RANGE) }
            ?: StatsRange.Week
        val licenseDocument =
            LicenseDocument.fromName(intent.getStringExtra(EXTRA_LICENSE_DOCUMENT))
                ?: LicenseDocument.ApplicationAgpl
        val app = application as PomodoroApplication

        // 窗口在 Compose 第一帧之前就已经在播放滑入动画。先把窗口底色刷成主题背景色，
        // 否则深色模式下会有一瞬 Material.Light 的白底从滑入的内容后面透出来。
        enableEdgeToEdge()
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        window.setBackgroundDrawable(
            ColorDrawable(if (resolveDark()) BACKGROUND_DARK else BACKGROUND_LIGHT)
        )

        setContent {
            val themeMode by app.themeMode.collectAsStateWithLifecycle()
            PomodoroTheme(themeMode = themeMode) {
                val onBack = { finishAfterTransition() }
                // 根 Scaffold 提供弹窗宿主：备份页的 OverlayDialog（恢复确认）走
                // `renderInRootScaffold = true`，注册到根 Scaffold 的 MiuixPopupHost。
                // 这里和 PomodoroApp 一样不传 `popupHost = {}`，用默认的 MiuixPopupHost；
                // 否则恢复确认对话框会静默不渲染。insets 归零：页面（PageScaffold / AboutScreen）
                // 各自管自己的系统栏，根 Scaffold 只当宿主、不叠加任何内边距。
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        when (destination) {
                            DetailDestination.Theme -> ThemeScreen(onBack)
                            DetailDestination.TimerSettings -> TimerSettingsScreen(onBack)
                            DetailDestination.Alarm -> AlarmSettingsScreen(onBack)
                            DetailDestination.Backup -> BackupScreen(onBack)
                            DetailDestination.Language -> LanguageScreen(onBack)
                            DetailDestination.About -> AboutScreen(onBack)
                            DetailDestination.Logs -> LogsScreen(onBack)
                            DetailDestination.StatsDetail -> StatsDetailScreen(range, onBack)
                            DetailDestination.License -> LicenseScreen(onBack)
                            DetailDestination.Credits -> CreditsScreen(onBack)
                            DetailDestination.LicenseText ->
                                LicenseTextScreen(licenseDocument, onBack)
                        }
                    }
                }
            }
        }
    }

    /** 按 App 自己的主题模式（而非系统）解析明暗，和 [PomodoroTheme] 的判定一致。 */
    private fun resolveDark(): Boolean = when ((application as PomodoroApplication).themeMode.value) {
        ThemeMode.System ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    @Deprecated("Use the toolbar back action or the system back gesture instead.")
    @SuppressLint("MissingSuperCall")
    override fun onBackPressed() {
        finishAfterTransition()
    }

    companion object {
        const val EXTRA_DESTINATION = "com.david.pomodoro.detail_destination"
        const val EXTRA_RANGE = "com.david.pomodoro.stats_range"
        const val EXTRA_LICENSE_DOCUMENT = "com.david.pomodoro.license_document"

        /** 与 PomodoroColors 的 background 对齐：浅色 #F3F3F3 / 深色 #000000。 */
        private const val BACKGROUND_LIGHT = 0xFFF3F3F3.toInt()
        private const val BACKGROUND_DARK = 0xFF000000.toInt()
    }
}
