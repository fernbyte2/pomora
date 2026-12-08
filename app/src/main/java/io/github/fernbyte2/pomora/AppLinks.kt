package io.github.fernbyte2.pomora

/**
 * 对外链接常量。
 *
 * 目前只有关于页用到（获取更新、反馈与建议），但集中放一份更省事：
 * 仓库地址一旦变化，改这里一处即可，不必去 UI 代码里翻字符串。
 */
object AppLinks {
    /** 项目主页。 */
    const val REPOSITORY = "https://github.com/fernbyte2/pomora"

    /** Releases 页：关于页「获取更新」跳这里。 */
    const val RELEASES = "$REPOSITORY/releases"

    /** Issues 页：关于页「反馈与建议」跳这里。 */
    const val ISSUES = "$REPOSITORY/issues"
}
