package io.github.fernbyte2.pomora.ui.about

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.firstCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 许可证全文页（关于 → 开源许可 / 第三方许可证 → 许可证全文）。
 *
 * 文本从 `assets/licenses/` 读，不联网：HyperMusicCover 的 AGPL 那一行直接开官网链接，
 * 断网就什么都看不到；HyperModifier 把 MIT/Apache 文本打进包里却从不读取。
 * 这里把文本打进包，并且在应用内原地渲染 —— 附录级别的许可证文本本来就该离线可查。
 *
 * 渲染分两步，两步都是为了首帧不掉帧、手机上也不难看：
 *
 * 1. 按空行切成段落，每段一个 LazyColumn item。AGPL 全文三万多字符，塞进单个 `Text`
 *    会一次性排版整段文本，进页那一帧必然掉帧；切段后首帧只排可见的几段。
 * 2. 段内的硬换行折叠成空格。原文是按约 70 列一刀切的，而手机竖屏一行只放得下约
 *    20 个汉字/40 个字母 —— 70 列的断句在手机上会先自然折一次、再撞上原文的换行，
 *    正文变成参差错落的短行。折叠换行只改空白、不改字符，内容与官方文本逐字一致，
 *    这也正是 GNU 自己 AGPL 网页版的做法：流式重排，而不是保留 70 列硬换行。
 *    末尾「怎么把这些条款用到你的程序里」的声明模板同样重排 —— 那是给人复制到源文件
 *    头部的说明文字，不是代码，段落之间的空行已经把它和正文分开了。
 */
@Composable
fun LicenseTextScreen(document: LicenseDocument, onBack: () -> Unit) {
    val context = LocalContext.current
    var paragraphs by remember(document) { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(document) {
        paragraphs = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(document.asset)
                    .bufferedReader()
                    .use { it.readText() }
                    .toDisplayParagraphs()
            }.getOrNull()
        }
    }

    PageScaffold(title = document.title, onBack = onBack) {
        val blocks = paragraphs
        if (blocks == null) {
            item(key = "loading") {
                Card(modifier = Modifier.firstCard().fillMaxWidth()) {
                    BasicComponent(summary = stringResource(R.string.license_loading))
                }
            }
        } else {
            item(key = "head") {
                Spacer(modifier = Modifier.height(8.dp))
            }
            items(blocks.size, key = { "p$it" }) { index ->
                SelectionContainer {
                    Text(
                        text = blocks[index],
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                }
            }
            item(key = "tail") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

/**
 * 把许可证原文切成「可直接排版的段落」。
 *
 * 空行是段落边界，段内所有换行折叠成单个空格、连续空格也压成一个。纯空白变换，
 * **不删改任何字符**，所以内容仍然与官方文本逐字一致。
 *
 * 不做「保留模板块换行」的特殊处理：原文的换行位置来自 70 列排版，而手机竖屏远窄于
 * 70 列，保留换行只会让每一行先自然折一次、再额外断一次，正文反而更碎（实测截图确认）。
 */
internal fun String.toDisplayParagraphs(): List<String> =
    split(Regex("\\n\\s*\\n"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { block ->
            block.lines()
                .joinToString(" ") { it.trim() }
                .replace(Regex(" {2,}"), " ")
        }
