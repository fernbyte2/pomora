package io.github.fernbyte2.pomora.ui.about

import androidx.annotation.StringRes
import io.github.fernbyte2.pomora.R

/**
 * 关于页、第三方许可证页与致谢页共用的数据表。
 *
 * 只列真正进入构建的东西 —— HyperMusicCover 的 `CreditsPage` 把这条写成规矩：
 * 「Every project here is one whose code, design or data is in the build」。
 * 所以这里不写「参考过但没用上」的项目，每一条都能在依赖树或源码注释里查到。
 */

/**
 * 随应用分发的一个第三方组件。
 *
 * [featured] 为 true 的会直接列在关于页「使用的库」里，全部组件只在
 * [LicenseScreen] 里列一次 —— 两处读的是同一张表，版本号不会各写一份。
 */
data class LibraryInfo(
    val name: String,
    val version: String,
    val license: String,
    val website: String,
    val featured: Boolean = false,
    val debugOnly: Boolean = false,
)

/** 致谢页的一行：取了什么 + 上游地址，两者都必须能核对。 */
data class Credit(
    val name: String,
    @StringRes val summaryRes: Int,
    val url: String,
)

/** 致谢页的一个分组，对应一个 `SmallTitle` + 一张 `Card`。 */
data class CreditGroup(
    val key: String,
    @StringRes val headingRes: Int,
    val credits: List<Credit>,
)

/**
 * 随应用打包的许可证全文。
 *
 * [asset] 是 `app/src/main/assets/` 下的相对路径 —— 参考项目里 HyperMusicCover 把 AGPL
 * 指向官网链接、HyperModifier 把 MIT/Apache 文本打进包里却从不读取；这里取两者之间的做法：
 * 文本打进包里，并且在应用内就能读，不依赖网络。
 */
enum class LicenseDocument(val title: String, val asset: String) {
    ApplicationAgpl("GNU AGPL v3.0", "licenses/AGPL-3.0.txt"),
    Apache2("Apache License 2.0", "licenses/Apache-2.0.txt"),
    ;

    companion object {
        fun fromName(name: String?): LicenseDocument? = entries.firstOrNull { it.name == name }
    }
}

internal object AboutData {

    /**
     * 应用自身的许可证：AGPL-3.0。
     *
     * 这不是随手选的 —— 应用里移植了 HyperMusicCover 的 AGSL 背景（AGPL-3.0）与
     * HyperModifier 的折射着色器（GPL-3.0），按 copyleft 的要求，整体分发只能沿用
     * 这些上游里最严的那一个，也就是 AGPL-3.0，并且必须随二进制提供对应源码。
     */
    val applicationLicenseTitle: String = LicenseDocument.ApplicationAgpl.title
    @StringRes val applicationLicenseSummaryRes: Int = R.string.about_license_summary

    /**
     * 版本取 `:app:dependencies` 的 releaseRuntimeClasspath 解析结果，不是 build.gradle.kts
     * 里写的版本 —— BOM、`->` 升级和传递依赖都会把实际版本改掉，写声明值会对外报错版本号。
     */
    val libraries: List<LibraryInfo> = listOf(
        LibraryInfo(
            name = "MIUIX Compose",
            version = "0.9.4",
            license = "Apache-2.0",
            website = "https://github.com/compose-miuix-ui/miuix",
            featured = true,
        ),
        LibraryInfo(
            name = "Jetpack Compose",
            version = "1.12.1",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/compose",
            featured = true,
        ),
        LibraryInfo(
            name = "Kotlin",
            version = "2.4.21",
            license = "Apache-2.0",
            website = "https://kotlinlang.org/",
            featured = true,
        ),
        LibraryInfo(
            name = "Kotlin Coroutines",
            version = "1.9.0",
            license = "Apache-2.0",
            website = "https://github.com/Kotlin/kotlinx.coroutines",
        ),
        LibraryInfo(
            name = "Room",
            version = "2.7.1",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/room",
            featured = true,
        ),
        LibraryInfo(
            name = "DataStore",
            version = "1.1.6",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/datastore",
            featured = true,
        ),
        LibraryInfo(
            name = "kotlinx.serialization",
            version = "1.11.0",
            license = "Apache-2.0",
            website = "https://github.com/Kotlin/kotlinx.serialization",
            featured = true,
        ),
        LibraryInfo(
            name = "AndroidX Core",
            version = "1.18.0",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/core",
        ),
        LibraryInfo(
            name = "AndroidX Activity",
            version = "1.13.0",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/activity",
        ),
        LibraryInfo(
            name = "AndroidX Lifecycle",
            version = "2.11.0",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/lifecycle",
        ),
        LibraryInfo(
            name = "Material 3",
            version = "1.5.0-alpha22",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/compose-material3",
        ),
        LibraryInfo(
            name = "LeakCanary",
            version = "2.14",
            license = "Apache-2.0",
            website = "https://github.com/square/leakcanary",
            debugOnly = true,
        ),
    )

    val featuredLibraries: List<LibraryInfo> = libraries.filter { it.featured }

    /**
     * 致谢只列「代码、设计或数据真的进了构建」的项目。
     *
     * 每条都写明取了什么：只写「感谢 X」读者既无法判断轻重，也无法核对，
     * 这是 HyperMusicCover `CreditsPage` 的注释原话，照做。
     */
    val creditGroups: List<CreditGroup> = listOf(
        CreditGroup(
            key = "ui_effects",
            headingRes = R.string.credits_group_ui,
            credits = listOf(
                Credit(
                    name = "HyperNavBar",
                    summaryRes = R.string.credit_hnb_summary,
                    url = "https://github.com/HyperNavBar/HyperNavBar",
                ),
                Credit(
                    name = "MIUIX Compose",
                    summaryRes = R.string.credit_miuix_summary,
                    url = "https://github.com/compose-miuix-ui/miuix",
                ),
                Credit(
                    name = "AndroidLiquidGlass",
                    summaryRes = R.string.credit_alg_summary,
                    url = "https://github.com/Kyant0/AndroidLiquidGlass",
                ),
                Credit(
                    name = "HyperMusicCover",
                    summaryRes = R.string.credit_hmc_credit_summary,
                    url = "https://github.com/zyl6932/HyperMusicCover",
                ),
                Credit(
                    name = "HyperModifier",
                    summaryRes = R.string.credit_hm_credit_summary,
                    url = "https://github.com/AritxOnly/HyperModifier",
                ),
            ),
        ),
        CreditGroup(
            key = "timer_design",
            headingRes = R.string.credits_group_timer,
            credits = listOf(
                Credit(
                    name = "Tomato",
                    summaryRes = R.string.credit_tomato_summary,
                    url = "https://github.com/nsh07/Tomato",
                ),
                Credit(
                    name = "Deadliner",
                    summaryRes = R.string.credit_deadliner_summary,
                    url = "https://github.com/AritxOnly/Deadliner",
                ),
            ),
        ),
    )
}
