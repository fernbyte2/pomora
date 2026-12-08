package io.github.fernbyte2.pomora.ui.about

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.fernbyte2.pomora.R
import io.github.fernbyte2.pomora.ui.util.PageScaffold
import io.github.fernbyte2.pomora.ui.util.firstCard
import io.github.fernbyte2.pomora.ui.util.nextCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 捐赠支持页（关于 → 捐赠支持）。
 *
 * 结构对齐 HyperMusicCover `DonatePage`：
 * - 首张「感谢你的支持」说明卡；
 * - 微信 / 支付宝切换的 [TabRow]，默认选中支付宝（作者主要通过支付宝收款，
 *   选中项要是需要先挪一下才能用的那个，方向就指错了；tab 顺序本身仍按微信在前）；
 * - 二维码卡：C 码固定高度、宽度按海报原始宽高比换算，`Crossfade` 切换时不会跳高矮；
 * - 「保存到相册」按钮：走 MediaStore，minSdk 26 不需要任何存储权限。
 */
@Composable
fun DonateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val channels = remember {
        listOf(
            DonateChannel(
                nameRes = R.string.donate_wechat,
                image = R.drawable.donate_wechat,
                fileName = "Pomora-WeChat",
                aspect = 840f / 1144f,
                isDefault = false,
            ),
            DonateChannel(
                nameRes = R.string.donate_alipay,
                image = R.drawable.donate_alipay,
                fileName = "Pomora-Alipay",
                aspect = 840f / 1260f,
                isDefault = true,
            ),
        )
    }
    // 默认选中支付宝：作者的收款主要走支付宝，选中项要是那个「要先挪一下才能用」的，
    // 方向就指错了；tab 顺序本身仍按微信在前（与国内习惯一致）。
    var selected by remember { mutableIntStateOf(channels.indexOfFirst { it.isDefault }) }
    val channel = channels[selected]

    // 码图高度跟着窗口走：小屏别把「保存到相册」挤出屏外，大屏也别让二维码占满半页。
    val windowHeight = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }
    val codeHeight = (windowHeight - 560.dp).coerceIn(200.dp, 360.dp)

    var saveResult by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(saveResult) {
        if (saveResult != null) {
            delay(2000)
            saveResult = null
        }
    }

    PageScaffold(title = stringResource(R.string.donate_title), onBack = onBack) {
        item(key = "thanks") {
            Card(modifier = Modifier.firstCard().fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.donate_thanks_title),
                        style = MiuixTheme.textStyles.headline1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.donate_thanks_summary),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }

        item(key = "tabs") {
            TabRow(
                tabs = channels.map { stringResource(it.nameRes) },
                selectedTabIndex = selected,
                onTabSelected = { selected = it },
                modifier = Modifier.nextCard(),
            )
        }

        item(key = "code") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Crossfade(
                        modifier = Modifier.size(
                            width = codeHeight * channel.aspect,
                            height = codeHeight,
                        ),
                        targetState = channel,
                        label = "donateCode",
                    ) { shown ->
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .aspectRatio(shown.aspect)
                                    .squircleClip(cornerRadius = 16.dp),
                                painter = painterResource(shown.image),
                                contentDescription = stringResource(shown.nameRes),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.donate_scan_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        text = when (saveResult) {
                            true -> stringResource(R.string.donate_saved)
                            false -> stringResource(R.string.donate_save_failed)
                            null -> stringResource(R.string.donate_save)
                        },
                        onClick = {
                            scope.launch {
                                saveResult = withContext(Dispatchers.IO) {
                                    saveToAlbum(context, channel)
                                }
                            }
                        },
                    )
                }
            }
        }

        item(key = "xiaoaiTip") {
            Card(modifier = Modifier.nextCard().fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.donate_xiaoai_tip),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 一个收款渠道。
 *
 * [aspect] 是海报原图的宽高比，页面上按它把码图缩放到固定高度，
 * 两张图比例不同（微信比支付宝略宽一些），切换时才不会一高一跳。
 */
private data class DonateChannel(
    val nameRes: Int,
    @DrawableRes val image: Int,
    val fileName: String,
    val aspect: Float,
    val isDefault: Boolean = false,
)

/**
 * 把二维码海报写进系统相册的 `Pictures/Pomora`。
 *
 * 全程走 MediaStore，`IS_PENDING` 两段式写入：先占位、写完再置 0，
 * 这样相册 App 不会看到写了一半的图片。minSdk 26，不需要任何存储权限。
 */
private fun saveToAlbum(context: Context, channel: DonateChannel): Boolean = try {
    // 追加时间戳：保存两次不会互相覆盖（MediaStore 同名会自动加 (1)，但那样文件名不好认）。
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "${channel.fileName}-$stamp.webp")
        put(MediaStore.Images.Media.MIME_TYPE, "image/webp")
        put(
            MediaStore.Images.Media.RELATIVE_PATH,
            "${Environment.DIRECTORY_PICTURES}/Pomora",
        )
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    if (uri == null) {
        false
    } else {
        // 按 `android.resource://` 直接流式复制原字节：解码再重编码会把 webp 掉一档质量。
        val source = "android.resource://${context.packageName}/${channel.image}".toUri()
        val written = resolver.openOutputStream(uri)?.use { output ->
            resolver.openInputStream(source)?.use { input ->
                input.copyTo(output)
            }
            true
        } ?: false
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        written
    }
} catch (e: Exception) {
    false
}
