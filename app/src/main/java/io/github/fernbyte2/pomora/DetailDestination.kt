package io.github.fernbyte2.pomora

import android.content.Context
import android.content.Intent
import io.github.fernbyte2.pomora.ui.about.LicenseDocument
import io.github.fernbyte2.pomora.ui.stats.StatsRange

/**
 * 二级页目的地，与 HyperModifier 的 `SettingsDestination` 同构。
 *
 * 每个二级页是一个独立 Activity（见 [DetailActivity]），进/出走系统的窗口转场，
 * 而不是单 Activity 里 NavHost 的 Compose 转场 —— 后者无论怎么优化，目标页首次组合
 * 与测量的那一下总比原生窗口动画慢半拍。
 */
enum class DetailDestination(val key: String) {
    Theme("theme"),
    TimerSettings("timerSettings"),
    TimerPlans("timerPlans"),
    Alarm("alarm"),
    Backup("backup"),
    Language("language"),
    StatsDetail("statsDetail"),
    SessionHistory("sessionHistory"),
    About("about"),
    Logs("logs"),

    /**
     * 关于页下的三个二级页。它们仍是独立 Activity —— 从关于页点进去同样走系统窗口转场，
     * 和从设置主页点进关于页的手感一致；不需要为了层级深度再引入一层嵌套。
     */
    License("license"),
    Credits("credits"),
    LicenseText("licenseText"),

    /** 捐赠支持页（关于页第二行进入），二维码放在独立页而不是塞进关于页列表。 */
    Donate("donate");

    companion object {
        fun fromKey(key: String?): DetailDestination? = entries.firstOrNull { it.key == key }
    }
}

/** 从任意 Context 打开一个二级页（独立 Activity，走系统窗口转场）。 */
internal fun Context.openDetail(
    destination: DetailDestination,
    range: StatsRange? = null,
    licenseDocument: LicenseDocument? = null,
) {
    val intent = Intent(this, DetailActivity::class.java)
        .putExtra(DetailActivity.EXTRA_DESTINATION, destination.key)
    if (range != null) intent.putExtra(DetailActivity.EXTRA_RANGE, range.name)
    if (licenseDocument != null) {
        intent.putExtra(DetailActivity.EXTRA_LICENSE_DOCUMENT, licenseDocument.name)
    }
    startActivity(intent)
}

/** 打开许可证全文页。About 页与第三方许可证页都从这里进。 */
internal fun Context.openLicenseText(document: LicenseDocument) {
    openDetail(DetailDestination.LicenseText, licenseDocument = document)
}
