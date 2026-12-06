package io.github.fernbyte2.pomora

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.fernbyte2.pomora.theme.PomoraTheme
import io.github.fernbyte2.pomora.util.ProvideAppLocale

class MainActivity : ComponentActivity() {

    /**
     * Set once the first composition has run, so the splash can hand over to real content.
     *
     * 照 HyperMusicCover 的做法：Android 12+ 的系统启动画面会在「应用画出第一帧」时撤掉，
     * 而 Compose 的第一帧往往只是个空窗口 —— 于是用户看到「启动图 → 空白 → 卡一下 → UI 出现」。
     * 这里反过来，主动拒绝那第一帧的绘制，把启动图一直留到内容真的组合完成为止。
     */
    @Volatile
    private var uiReady = false

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* 结果不影响计时 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        requestNotificationPermissionIfNeeded()
        // 配置变更（旋转、深色切换）时没有启动图可留，硬等就是用户白等的延迟。
        holdSplashUntilContentIsReady(splashIsShowing = savedInstanceState == null)
        val app = application as PomoraApplication
        setContent {
            val themeMode by app.themeMode.collectAsStateWithLifecycle()
            val language by app.language.collectAsStateWithLifecycle()
            ProvideAppLocale(language = language) {
                PomoraTheme(themeMode = themeMode) {
                    PomoraApp()
                }
            }
        }
    }

    /**
     * Android 12+ 的启动画面在应用画出第一帧时就会被撤掉，而 Compose 的第一帧经常还是空窗口。
     * 拒绝这次绘制，启动图就会一直挂着，直到内容真的画好 —— 中间不再有空白帧，
     * 启动路径就变成「启动图 → UI」，而不是「启动图 → 空白 → UI」。
     *
     * 超时是逃生舱：组合再慢也不能让一次启动被它劫持，超时后窗口就带着现有的东西显示。
     */
    private fun holdSplashUntilContentIsReady(splashIsShowing: Boolean) {
        // 只有真的在冷启动（有启动图可留）时才拦截。旋转屏幕、切换深色模式等
        // 配置变更走的是同一个 onCreate，但那时没有启动图，拦下来只会多一帧黑屏。
        if (!splashIsShowing) return
        val content = findViewById<View>(android.R.id.content) ?: return
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    // 取消绘制会让 ViewRootImpl 自己排下一次 traversal，
                    // 所以这里不需要轮询 —— 它每帧都会重新问一遍，直到条件成立。
                    if (!uiReady) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            }
        )
        // 逃生舱：即便 uiReady 一直没置上，也在上限之后放行。
        content.postDelayed({ uiReady = true }, SPLASH_HOLD_MAX_MS)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /**
     * 内容组合好了 —— 放行启动图。
     *
     * 由 `PomoraApp` 在首个 `LaunchedEffect` 里调用。之所以不在这里自己判断，
     * 是因为「组合完成」这件事只有 Compose 自己知道，Activity 看不见。
     */
    fun markUiReady() {
        uiReady = true
    }

    private companion object {
        /**
         * 启动图最长挂这么久。Compose 在真机上通常 300–800ms 就绪，给到 1.5s 足够宽裕；
         * 真超过这个数，说明有异常，宁可露出半成品也不能让用户盯着启动图干等。
         *
         * 曾经是 1500ms —— 但那个值会**先于** markUiReady 触发，等于把启动图提前撤掉：
         * 实测冷启动时 PomoraApp 要把 beyondViewportPageCount 从 1 放到 3（四页全组合），
         * 那一帧在 +1.7s 才开始、耗时 1.2s。启动图在 1.5s 就被这个超时放走了，
         * 于是这一大帧正好暴露在用户眼前 —— 这就是「刚进应用卡一下才出现 TAB」的真身。
         * 现在给到 4s，让 markUiReady 正常接管，超时只当真正的逃生舱。
         */
        const val SPLASH_HOLD_MAX_MS = 4000L
    }
}