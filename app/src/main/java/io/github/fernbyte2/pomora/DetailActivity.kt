package io.github.fernbyte2.pomora

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.theme.PomoraTheme
import io.github.fernbyte2.pomora.theme.ThemeMode
import io.github.fernbyte2.pomora.ui.glass.LocalBlurEnabled
import io.github.fernbyte2.pomora.ui.about.AboutScreen
import io.github.fernbyte2.pomora.ui.about.CreditsScreen
import io.github.fernbyte2.pomora.ui.about.DonateScreen
import io.github.fernbyte2.pomora.ui.about.LicenseDocument
import io.github.fernbyte2.pomora.ui.about.LicenseScreen
import io.github.fernbyte2.pomora.ui.about.LicenseTextScreen
import io.github.fernbyte2.pomora.ui.logs.LogsScreen
import io.github.fernbyte2.pomora.ui.settings.AlarmSettingsScreen
import io.github.fernbyte2.pomora.ui.settings.BackupScreen
import io.github.fernbyte2.pomora.ui.settings.LanguageScreen
import io.github.fernbyte2.pomora.ui.settings.ThemeScreen
import io.github.fernbyte2.pomora.ui.settings.TimerPlansScreen
import io.github.fernbyte2.pomora.ui.settings.TimerSettingsScreen
import io.github.fernbyte2.pomora.ui.stats.SessionHistoryScreen
import io.github.fernbyte2.pomora.ui.stats.StatsDetailScreen
import io.github.fernbyte2.pomora.ui.stats.StatsRange
import io.github.fernbyte2.pomora.util.ProvideAppLocale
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
        val app = application as PomoraApplication

        // 窗口在 Compose 第一帧之前就已经在播放滑入动画。先把窗口底色刷成主题背景色，
        // 否则深色模式下会有一瞬 Material.Light 的白底从滑入的内容后面透出来。
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.setBackgroundDrawable(
            (if (resolveDark()) BACKGROUND_DARK else BACKGROUND_LIGHT).toDrawable()
        )

        setContent {
            val themeMode by app.themeMode.collectAsStateWithLifecycle()
            val language by app.language.collectAsStateWithLifecycle()
            val blurEffectsEnabled by app.blurEffectsEnabled.collectAsStateWithLifecycle()
            ProvideAppLocale(language = language) {
                PomoraTheme(themeMode = themeMode) {
                    CompositionLocalProvider(LocalBlurEnabled provides blurEffectsEnabled) {
                        val onBack = { finishAfterTransition() }
                        // 根 Scaffold 提供弹窗宿主：备份页的 OverlayDialog（恢复确认）走
                        // `renderInRootScaffold = true`，注册到根 Scaffold 的 MiuixPopupHost。
                        // 这里和 PomoraApp 一样不传 `popupHost = {}`，用默认的 MiuixPopupHost；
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
                                    DetailDestination.TimerPlans -> TimerPlansScreen(onBack)
                                    DetailDestination.Alarm -> AlarmSettingsScreen(onBack)
                                    DetailDestination.Backup -> BackupScreen(onBack)
                                    DetailDestination.Language -> LanguageScreen(onBack)
                                    DetailDestination.About -> AboutScreen(onBack)
                                    DetailDestination.Logs -> LogsScreen(onBack)
                                    DetailDestination.StatsDetail -> StatsDetailScreen(range, onBack)
                                    DetailDestination.SessionHistory -> SessionHistoryScreen(onBack)
                                    DetailDestination.License -> LicenseScreen(onBack)
                                    DetailDestination.Credits -> CreditsScreen(onBack)
                                    DetailDestination.Donate -> DonateScreen(onBack)
                                    DetailDestination.LicenseText ->
                                        LicenseTextScreen(licenseDocument, onBack)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** 按 App 自己的主题模式（而非系统）解析明暗，和 [PomoraTheme] 的判定一致。 */
    private fun resolveDark(): Boolean = when ((application as PomoraApplication).themeMode.value) {
        ThemeMode.System ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    companion object {
        const val EXTRA_DESTINATION = "io.github.fernbyte2.pomora.detail_destination"
        const val EXTRA_RANGE = "io.github.fernbyte2.pomora.stats_range"
        const val EXTRA_LICENSE_DOCUMENT = "io.github.fernbyte2.pomora.license_document"

        /** 与 PomoraColors 的 surface/background 对齐：浅色 #F7F7F7 / 深色 #000000。 */
        private const val BACKGROUND_LIGHT = 0xFFF7F7F7.toInt()
        private const val BACKGROUND_DARK = 0xFF000000.toInt()
    }
}
