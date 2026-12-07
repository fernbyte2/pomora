package io.github.fernbyte2.pomora.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import top.yukonga.miuix.kmp.preference.SliderPreference

/**
 * 时长滑块：拖动期间只改本地值，松手才落盘，避免每一帧都写 DataStore。
 *
 * 抽到文件级是因为「计时」二级页和原来的设置页都要用，
 * 复制两份很容易在改动时只改一半。
 */
@Composable
internal fun DurationSlider(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueText: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    SliderPreference(
        value = local,
        onValueChange = { local = it },
        onValueChangeFinished = { onCommit(local) },
        title = title,
        valueText = valueText(local),
        valueRange = valueRange,
        steps = steps
    )
}
