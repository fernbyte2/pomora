package io.github.fernbyte2.pomora.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import io.github.fernbyte2.pomora.PomoraApplication
import io.github.fernbyte2.pomora.settings.AppLanguage
import java.util.Locale

/**
 * 解析当前生效的 [Locale]：跟随系统时取设备系统首选语言，否则使用用户显式选择的语言。
 */
fun AppLanguage.resolveLocale(systemLocale: Locale = systemPrimaryLocale()): Locale = when (this) {
    AppLanguage.System -> systemLocale
    AppLanguage.SimplifiedChinese -> Locale.SIMPLIFIED_CHINESE
    AppLanguage.English -> Locale.ENGLISH
}

/**
 * 返回按 [language] 覆盖了 Locale 的派生 Context，供资源读取（string / plural）使用。
 *
 * 注意：仅用于读取 `resources` / `getString`，不要拿它替代 Activity Context 去调用 `startActivity`。
 */
fun Context.localizedContext(language: AppLanguage): Context {
    val targetLocale = language.resolveLocale()
    val config = Configuration(resources.configuration)
    config.setLocale(targetLocale)
    return createConfigurationContext(config)
}

/**
 * 供 Service / Manager 等非 Compose 代码获取按当前应用语言本地化的 Context。
 */
fun Context.appLocalizedContext(): Context {
    val app = applicationContext as? PomoraApplication ?: return this
    return localizedContext(app.language.value)
}

/**
 * 在 Compose 树根部注入本地化后的 [LocalResources] 与 [LocalConfiguration]，
 * 使语言切换与主题切换一样即时生效、无需重建 Activity，同时保持 [LocalContext] 仍为宿主 Activity。
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    val localized = remember(baseContext, baseConfiguration, language) {
        baseContext.localizedContext(language)
    }
    CompositionLocalProvider(
        LocalConfiguration provides localized.resources.configuration,
        LocalResources provides localized.resources,
    ) {
        content()
    }
}

private fun systemPrimaryLocale(): Locale =
    Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
